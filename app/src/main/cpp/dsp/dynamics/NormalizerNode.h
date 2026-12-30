// Copyright (c) 2026 SniperOfTDM. All rights reserved.
// See LICENSE at the repository root.

#pragma once

#include "../AudioProcessorNode.h"
#include "Limiter.h"
#include <algorithm>
#include <array>
#include <atomic>
#include <cmath>
#include <cstdint>

namespace arbiter {

/**
 * ITU-R BS.1770-4 / EBU R128 LUFS Loudness Meter & Real-Time Normalizer (Wave Q7 Stage 4.2):
 * - 2-stage K-weighting filter (Stage 1: +4 dB @ ~1.68 kHz high-shelf pre-filter,
 *   Stage 2: 38 Hz 2nd-order RLB high-pass), exact BS.1770-4 coefficients at 48 kHz
 *   and bilinear-warped for arbitrary sample rates in configure() (zero trig in process()).
 * - 400 ms gating blocks with 75% overlap (100 ms hop) for Momentary & Integrated LUFS.
 * - Dual gating: absolute gate (-70 LUFS) + relative gate (-10 LU below ungated loudness)
 *   with -0.691 offset, stored in fixed 1000-bin histograms (zero heap allocs for 24h+ sessions).
 * - Short-term (3.0 s) loudness & LRA (10th to 95th percentile, -70 LUFS abs / -20 LU rel gates).
 * - 4x oversampled True Peak max-hold (dBTP).
 * - Configurable normalization target slider (0 to -30 LUFS, default -16.0 LUFS), while preserving
 *   fast downward transient attenuation and noise-floor gating on near-silence.
 */
class NormalizerNode : public AudioProcessorNode {
public:
    static constexpr int kHistBins = 1000;          // -70.0 .. +30.0 LUFS @ 0.1 LU resolution
    static constexpr float kHistMinLufs = -70.0f;
    static constexpr float kHistStepLu = 0.1f;
    static constexpr int kMaxHops = 30;             // 30 x 100 ms = 3.0 s short-term window

    struct LoudnessTelemetry {
        float integratedLufs = -70.0f;
        float momentaryLufs = -70.0f;
        float shortTermLufs = -70.0f;
        float truePeakDbtp = -120.0f;
        float lraLu = 0.0f;
    };

    NormalizerNode() {
        setEnabled(false);
        configure(48000, 2);
    }

    void configure(int32_t sampleRate, int32_t channels) override {
        (void)channels;
        const double sr = static_cast<double>(std::max(8000, sampleRate));
        mSampleRate = static_cast<int32_t>(sr);
        mHopFrames = std::max(1, static_cast<int32_t>(std::lround(sr * 0.100))); // 100 ms hop (75% overlap on 400 ms)

        // Asymmetric envelope for fast real-time protection (quiet classical -> loud metal)
        mRmsAttackCoeff = static_cast<float>(std::exp(-1.0 / (0.032 * sr)));
        mRmsReleaseCoeff = static_cast<float>(std::exp(-1.0 / (0.380 * sr)));
        mGainAttackCoeff = static_cast<float>(std::exp(-1.0 / (0.028 * sr)));
        mGainReleaseCoeff = static_cast<float>(std::exp(-1.0 / (0.300 * sr)));

        computeKWeightingCoeffs(sr);
        initTruePeakKernel();
        reset();
    }

    void reset() {
        mMeanSquare = 0.0f;
        mCurrentGain = 1.0f;
        mK1L.reset(); mK1R.reset();
        mK2L.reset(); mK2R.reset();
        resetLoudnessMeters();
    }

    void resetLoudnessMeters() {
        mHopAccPower = 0.0;
        mHopSampleCount = 0;
        mHopPowerRing.fill(0.0);
        mHopWriteIdx = 0;
        mHopsFilled = 0;
        mAbsGatedPowerSum = 0.0;
        mAbsGatedCount = 0;
        mIntHist.fill(0);
        mShortTermHist.fill(0);
        mShortTermAbsSum = 0.0;
        mShortTermAbsCount = 0;
        mTpHistL.fill(0.0f);
        mTpHistR.fill(0.0f);
        mTpHistIdx = 0;
        mTruePeakHoldLinear = 0.0f;
        mIntegratedLufs.store(-70.0f, std::memory_order_relaxed);
        mMomentaryLufs.store(-70.0f, std::memory_order_relaxed);
        mShortTermLufs.store(-70.0f, std::memory_order_relaxed);
        mTruePeakDbtp.store(-120.0f, std::memory_order_relaxed);
        mLraLu.store(0.0f, std::memory_order_relaxed);
    }

    void resetState() override { reset(); }

    void setTargetLufs(float targetLufs) {
        if (!std::isfinite(targetLufs)) return;
        const float clamped = std::clamp(targetLufs, -30.0f, 0.0f);
        mTargetLufs.store(clamped, std::memory_order_relaxed);
        // Convert stereo BS.1770-4 LUFS target to per-channel K-weighted target RMS
        // L = -0.691 + 10*log10(2 * rms_k^2) => rms_k = sqrt(0.5 * 10^((L + 0.691) / 10))
        const float targetPowerPerCh = 0.5f * std::pow(10.0f, (clamped + 0.691f) * 0.1f);
        mTargetRmsLinear.store(std::sqrt(std::max(targetPowerPerCh, 1e-6f)), std::memory_order_relaxed);
    }

    float getTargetLufs() const {
        return mTargetLufs.load(std::memory_order_relaxed);
    }

    LoudnessTelemetry getLoudnessTelemetry() const {
        return {
            mIntegratedLufs.load(std::memory_order_relaxed),
            mMomentaryLufs.load(std::memory_order_relaxed),
            mShortTermLufs.load(std::memory_order_relaxed),
            mTruePeakDbtp.load(std::memory_order_relaxed),
            mLraLu.load(std::memory_order_relaxed)
        };
    }

    float getCurrentMomentaryLufs() const {
        return mMomentaryLufs.load(std::memory_order_relaxed);
    }

    // Called from audio thread on a gapless track flip so high makeup gain from a quiet track
    // never blasts the opening transient of a loud next track.
    void onTrackBoundary() {
        if (mCurrentGain > 1.0f) {
            mCurrentGain = 1.0f;
        }
        const float tRms = mTargetRmsLinear.load(std::memory_order_relaxed);
        mMeanSquare = std::max(mMeanSquare, tRms * tRms);
    }

    bool wantsProcessWhenBypassed() const override { return true; }

    void process(float* buffer, int32_t numFrames, int32_t numChannels) override {
        if (!buffer || numFrames <= 0 || numChannels <= 0) return;
        const bool enabled = isEnabled();
        const float targetRms = mTargetRmsLinear.load(std::memory_order_relaxed);
        const float* k0 = mTpPoly[0];
        const float* k1 = mTpPoly[1];
        const float* k2 = mTpPoly[2];

        for (int32_t i = 0; i < numFrames; ++i) {
            const float inL = std::isfinite(buffer[i * numChannels]) ? buffer[i * numChannels] : 0.0f;
            const float inR = (numChannels >= 2)
                ? (std::isfinite(buffer[i * numChannels + 1]) ? buffer[i * numChannels + 1] : 0.0f)
                : 0.0f;

            // 1. 4x oversampled True Peak meter (before gain)
            mTpHistL[mTpHistIdx] = inL;
            mTpHistR[mTpHistIdx] = inR;
            const int cIdx = (mTpHistIdx - 3) & 7;
            float tp = std::max(std::fabs(mTpHistL[cIdx]), std::fabs(mTpHistR[cIdx]));
            float sL0 = 0.0f, sL1 = 0.0f, sL2 = 0.0f;
            float sR0 = 0.0f, sR1 = 0.0f, sR2 = 0.0f;
            for (int t = 0; t < 8; ++t) {
                const int hIdx = (mTpHistIdx - t) & 7;
                const float hL = mTpHistL[hIdx];
                const float hR = mTpHistR[hIdx];
                sL0 += hL * k0[t]; sL1 += hL * k1[t]; sL2 += hL * k2[t];
                sR0 += hR * k0[t]; sR1 += hR * k1[t]; sR2 += hR * k2[t];
            }
            tp = std::max(tp, std::max(std::fabs(sL0), std::fabs(sR0)));
            tp = std::max(tp, std::max(std::fabs(sL1), std::fabs(sR1)));
            tp = std::max(tp, std::max(std::fabs(sL2), std::fabs(sR2)));
            mTpHistIdx = (mTpHistIdx + 1) & 7;
            if (tp > mTruePeakHoldLinear) {
                mTruePeakHoldLinear = tp;
            }

            // 2. 2-stage ITU-R BS.1770-4 K-weighting filter
            const float kwL = mK2L.process(mK1L.process(inL, mK1), mK2);
            const float kwR = (numChannels >= 2) ? mK2R.process(mK1R.process(inR, mK1), mK2) : 0.0f;
            const double sumPower = static_cast<double>(kwL) * kwL + static_cast<double>(kwR) * kwR;
            mHopAccPower += sumPower;
            ++mHopSampleCount;

            if (mHopSampleCount >= mHopFrames) {
                finalizeHop100ms();
            }

            // 3. Real-time loudness normalization gain (fast K-weighted RMS envelope + noise gate)
            if (enabled || std::fabs(mCurrentGain - 1.0f) >= 1e-4f) {
                const float chAvgSq = (numChannels >= 2)
                    ? static_cast<float>(0.5 * sumPower)
                    : static_cast<float>(sumPower);
                const float rmsCoeff = (chAvgSq > mMeanSquare) ? mRmsAttackCoeff : mRmsReleaseCoeff;
                mMeanSquare = rmsCoeff * mMeanSquare + (1.0f - rmsCoeff) * chAvgSq;
                if (mMeanSquare < 1e-12f || !std::isfinite(mMeanSquare)) {
                    mMeanSquare = 0.0f;
                }
                const float rms = std::sqrt(std::max(mMeanSquare, 1e-9f));

                float targetGain = 1.0f;
                if (enabled) {
                    if (rms > kNoiseGateLowRms) {
                        const float rawTarget = std::clamp(targetRms / rms, kMinGain, kMaxGain);
                        const float gateBlend = std::clamp(
                            (rms - kNoiseGateLowRms) / (kNoiseGateFullRms - kNoiseGateLowRms),
                            0.0f,
                            1.0f
                        );
                        targetGain = 1.0f + (rawTarget - 1.0f) * gateBlend;
                    } else {
                        targetGain = 1.0f;
                    }
                }
                const float coeff = (targetGain < mCurrentGain) ? mGainAttackCoeff : mGainReleaseCoeff;
                mCurrentGain = targetGain + coeff * (mCurrentGain - targetGain);
                if (!std::isfinite(mCurrentGain)) mCurrentGain = 1.0f;

                for (int32_t ch = 0; ch < numChannels; ++ch) {
                    buffer[i * numChannels + ch] *= mCurrentGain;
                }
            }
        }
    }

private:
    struct BqCoeffs {
        double b0 = 1.0, b1 = 0.0, b2 = 0.0, a1 = 0.0, a2 = 0.0;
    };

    struct BqState {
        double z1 = 0.0, z2 = 0.0;
        void reset() { z1 = 0.0; z2 = 0.0; }
        inline float process(float x, const BqCoeffs& c) {
            const double dx = static_cast<double>(x);
            const double y = c.b0 * dx + z1;
            z1 = c.b1 * dx - c.a1 * y + z2;
            z2 = c.b2 * dx - c.a2 * y;
            if (!std::isfinite(z1) || std::fabs(z1) < 1e-24) z1 = 0.0;
            if (!std::isfinite(z2) || std::fabs(z2) < 1e-24) z2 = 0.0;
            return static_cast<float>(y);
        }
    };

    void computeKWeightingCoeffs(double sr) {
        if (std::abs(sr - 48000.0) < 1.0) {
            // Exact ITU-R BS.1770-4 Table 1 & Table 2 coefficients @ 48 kHz
            mK1 = {1.53512485958697, -2.69169618940638, 1.19839281085285,
                   -1.69065929318241, 0.73248077421585};
            mK2 = {1.0, -2.0, 1.0,
                   -1.99004745483398, 0.99007225036621};
            return;
        }
        // Bilinear transform of ITU-R BS.1770-4 analog prototypes for arbitrary sample rates
        constexpr double kPi = 3.14159265358979323846;
        // Stage 1: high-shelf f0 = 1681.974450955533 Hz, G = +3.999843853973347 dB, Q = 0.7071752369554196
        {
            const double f0 = 1681.974450955533;
            const double G = 3.999843853973347;
            const double Q = 0.7071752369554196;
            const double K = std::tan(kPi * f0 / sr);
            const double Vh = std::pow(10.0, G / 20.0);
            const double Vb = std::pow(Vh, 0.4996667741545416);
            const double a0 = 1.0 + K / Q + K * K;
            mK1.b0 = (Vh + Vb * K / Q + K * K) / a0;
            mK1.b1 = 2.0 * (K * K - Vh) / a0;
            mK1.b2 = (Vh - Vb * K / Q + K * K) / a0;
            mK1.a1 = 2.0 * (K * K - 1.0) / a0;
            mK1.a2 = (1.0 - K / Q + K * K) / a0;
        }
        // Stage 2: RLB 2nd-order high-pass f0 = 38.13547087602444 Hz, Q = 0.5003270373238773
        {
            const double f0 = 38.13547087602444;
            const double Q = 0.5003270373238773;
            const double K = std::tan(kPi * f0 / sr);
            const double a0 = 1.0 + K / Q + K * K;
            mK2.b0 = 1.0;
            mK2.b1 = -2.0;
            mK2.b2 = 1.0;
            mK2.a1 = 2.0 * (K * K - 1.0) / a0;
            mK2.a2 = (1.0 - K / Q + K * K) / a0;
        }
    }

    void initTruePeakKernel() {
        constexpr double kPi = 3.14159265358979323846;
        constexpr double kBeta = 5.0;
        auto besselI0 = [](double x) {
            double s = 1.0, term = 1.0;
            const double h = 0.5 * x;
            for (int k = 1; k <= 18; ++k) {
                term *= (h / static_cast<double>(k));
                s += term * term;
            }
            return s;
        };
        const double invI0 = 1.0 / besselI0(kBeta);
        const double fracs[3] = {0.25, 0.50, 0.75};
        for (int p = 0; p < 3; ++p) {
            double sum = 0.0;
            for (int t = 0; t < 8; ++t) {
                const double x = static_cast<double>(t) - (3.0 + fracs[p]);
                const double sinc = (std::abs(x) > 1e-9) ? (std::sin(kPi * x) / (kPi * x)) : 1.0;
                const double r = x / 4.0;
                const double win = (std::abs(r) < 1.0)
                    ? besselI0(kBeta * std::sqrt(std::max(0.0, 1.0 - r * r))) * invI0
                    : 0.0;
                const double v = sinc * win;
                mTpPoly[p][t] = static_cast<float>(v);
                sum += v;
            }
            if (std::abs(sum) > 1e-9) {
                const float inv = static_cast<float>(1.0 / sum);
                for (int t = 0; t < 8; ++t) mTpPoly[p][t] *= inv;
            }
        }
        // Precompute histogram bin center powers: 10^((lufs + 0.691) / 10)
        for (int b = 0; b < kHistBins; ++b) {
            const double lufs = static_cast<double>(kHistMinLufs) + (static_cast<double>(b) + 0.5) * static_cast<double>(kHistStepLu);
            mHistBinPower[b] = std::pow(10.0, (lufs + 0.691) * 0.1);
        }
    }

    static int lufsToBin(double lufs) {
        const int bin = static_cast<int>(std::floor((lufs - static_cast<double>(kHistMinLufs)) / static_cast<double>(kHistStepLu)));
        return std::clamp(bin, 0, kHistBins - 1);
    }

    void finalizeHop100ms() {
        const double hopMean = mHopAccPower / static_cast<double>(std::max(1, mHopSampleCount));
        mHopAccPower = 0.0;
        mHopSampleCount = 0;

        mHopPowerRing[mHopWriteIdx] = hopMean;
        mHopWriteIdx = (mHopWriteIdx + 1) % kMaxHops;
        if (mHopsFilled < kMaxHops) ++mHopsFilled;

        // Publish True Peak (dBTP)
        const float tpDb = (mTruePeakHoldLinear > 1e-6f)
            ? static_cast<float>(20.0 * std::log10(static_cast<double>(mTruePeakHoldLinear)))
            : -120.0f;
        mTruePeakDbtp.store(tpDb, std::memory_order_relaxed);

        // Momentary 400 ms block (last 4 hops) -> Integrated LUFS
        if (mHopsFilled >= 4) {
            double p400 = 0.0;
            for (int k = 1; k <= 4; ++k) {
                p400 += mHopPowerRing[(mHopWriteIdx - k + kMaxHops) % kMaxHops];
            }
            p400 *= 0.25;
            const double lMom = (p400 > 1e-12) ? (-0.691 + 10.0 * std::log10(p400)) : -120.0;
            mMomentaryLufs.store(static_cast<float>(std::max(lMom, -70.0)), std::memory_order_relaxed);

            if (lMom > -70.0) {
                mAbsGatedPowerSum += p400;
                ++mAbsGatedCount;
                ++mIntHist[static_cast<size_t>(lufsToBin(lMom))];

                const double gammaA = -0.691 + 10.0 * std::log10(std::max(mAbsGatedPowerSum / static_cast<double>(mAbsGatedCount), 1e-12));
                const double gammaR = gammaA - 10.0;
                const int startBin = lufsToBin(gammaR);
                double relPowerSum = 0.0;
                uint64_t relCount = 0;
                for (int b = startBin; b < kHistBins; ++b) {
                    const uint32_t cnt = mIntHist[static_cast<size_t>(b)];
                    if (cnt > 0) {
                        relPowerSum += static_cast<double>(cnt) * mHistBinPower[static_cast<size_t>(b)];
                        relCount += cnt;
                    }
                }
                if (relCount > 0) {
                    const double lInt = -0.691 + 10.0 * std::log10(std::max(relPowerSum / static_cast<double>(relCount), 1e-12));
                    mIntegratedLufs.store(static_cast<float>(lInt), std::memory_order_relaxed);
                }
            }
        }

        // Short-term 3.0 s block (30 hops) -> Short-term LUFS & LRA (10th to 95th percentile)
        if (mHopsFilled >= kMaxHops) {
            double p3s = 0.0;
            for (int k = 0; k < kMaxHops; ++k) p3s += mHopPowerRing[static_cast<size_t>(k)];
            p3s /= static_cast<double>(kMaxHops);
            const double lSt = (p3s > 1e-12) ? (-0.691 + 10.0 * std::log10(p3s)) : -120.0;
            mShortTermLufs.store(static_cast<float>(std::max(lSt, -70.0)), std::memory_order_relaxed);

            if (lSt > -70.0) {
                mShortTermAbsSum += p3s;
                ++mShortTermAbsCount;
                ++mShortTermHist[static_cast<size_t>(lufsToBin(lSt))];

                const double gammaStA = -0.691 + 10.0 * std::log10(std::max(mShortTermAbsSum / static_cast<double>(mShortTermAbsCount), 1e-12));
                const double gammaStR = gammaStA - 20.0;
                const int startBin = lufsToBin(gammaStR);
                uint64_t total = 0;
                for (int b = startBin; b < kHistBins; ++b) total += mShortTermHist[static_cast<size_t>(b)];
                if (total >= 2) {
                    const uint64_t idx10 = static_cast<uint64_t>(std::ceil(0.10 * static_cast<double>(total)));
                    const uint64_t idx95 = static_cast<uint64_t>(std::ceil(0.95 * static_cast<double>(total)));
                    uint64_t acc = 0;
                    double l10 = -70.0, l95 = -70.0;
                    bool got10 = false, got95 = false;
                    for (int b = startBin; b < kHistBins; ++b) {
                        acc += mShortTermHist[static_cast<size_t>(b)];
                        const double lBin = static_cast<double>(kHistMinLufs) + (static_cast<double>(b) + 0.5) * static_cast<double>(kHistStepLu);
                        if (!got10 && acc >= idx10) { l10 = lBin; got10 = true; }
                        if (!got95 && acc >= idx95) { l95 = lBin; got95 = true; break; }
                    }
                    mLraLu.store(static_cast<float>(std::max(0.0, l95 - l10)), std::memory_order_relaxed);
                }
            }
        }
    }

    static constexpr float kNoiseGateLowRms = 0.012f;  // Below ~-38.4 dBFS: hold unity, never boost noise floor
    static constexpr float kNoiseGateFullRms = 0.042f; // Above ~-27.5 dBFS: full loudness tracking
    static constexpr float kMinGain = 0.35f;           // ~ -9.1 dB
    static constexpr float kMaxGain = 2.15f;           // ~ +6.6 dB

    int32_t mSampleRate = 48000;
    int32_t mHopFrames = 4800;
    std::atomic<float> mTargetLufs{-16.0f};
    std::atomic<float> mTargetRmsLinear{0.1214f}; // Matches -16.0 LUFS stereo K-weighted target

    float mRmsAttackCoeff = 0.9993f;
    float mRmsReleaseCoeff = 0.9999f;
    float mGainAttackCoeff = 0.9993f;
    float mGainReleaseCoeff = 0.9999f;
    float mMeanSquare = 0.0f;
    float mCurrentGain = 1.0f;

    BqCoeffs mK1{};
    BqCoeffs mK2{};
    BqState mK1L{}, mK1R{}, mK2L{}, mK2R{};

    double mHopAccPower = 0.0;
    int32_t mHopSampleCount = 0;
    std::array<double, kMaxHops> mHopPowerRing{};
    int mHopWriteIdx = 0;
    int mHopsFilled = 0;

    double mAbsGatedPowerSum = 0.0;
    uint64_t mAbsGatedCount = 0;
    std::array<uint32_t, kHistBins> mIntHist{};
    std::array<double, kHistBins> mHistBinPower{};

    double mShortTermAbsSum = 0.0;
    uint64_t mShortTermAbsCount = 0;
    std::array<uint32_t, kHistBins> mShortTermHist{};

    std::array<float, 8> mTpHistL{};
    std::array<float, 8> mTpHistR{};
    int mTpHistIdx = 0;
    float mTpPoly[3][8]{};
    float mTruePeakHoldLinear = 0.0f;

    std::atomic<float> mIntegratedLufs{-70.0f};
    std::atomic<float> mMomentaryLufs{-70.0f};
    std::atomic<float> mShortTermLufs{-70.0f};
    std::atomic<float> mTruePeakDbtp{-120.0f};
    std::atomic<float> mLraLu{0.0f};
};

} // namespace arbiter
