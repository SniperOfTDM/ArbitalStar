// Copyright (c) 2026 SniperOfTDM. All rights reserved.
// See LICENSE at the repository root.

#pragma once

#include "../AudioProcessorNode.h"
#include <algorithm>
#include <array>
#include <atomic>
#include <cmath>
#include <cstdint>

namespace arbiter {

/**
 * 4x Oversampled True-Peak Lookahead Limiter (Wave Q7 Stage 4.1):
 * - 4x polyphase Kaiser-sinc upsampling on the peak-detector sidechain ONLY
 *   (audio signal itself is never oversampled; zero trig, zero allocs in process()).
 * - 32-sample lookahead @ 48 kHz (~0.67 ms, scaled with sample rate, fixed ring buffer).
 * - -1.0 dBTP true-peak ceiling (0.89125 linear), guaranteeing inter-sample peaks
 *   (e.g., Nyquist/2 0 dBFS sine with +3 dB inter-sample crest) stay <= -1.0 dBTP.
 * - Adaptive release: fast 20 ms for transients, slow 200 ms for sustained level.
 * - -3 dB soft knee below ceiling for transparent headroom on normal program material.
 * - Preserves the continuous 18 Hz DC/subsonic blocker when Audio Glaze is enabled.
 */
class Limiter : public AudioProcessorNode {
public:
    static constexpr float kCeilingDb = -1.0f;
    static constexpr float kCeilingLinear = 0.89125094f;     // 10^(-1.0 / 20.0)
    static constexpr float kKneeWidthDb = 3.0f;
    static constexpr float kKneeStartLinear = 0.63095734f;   // 10^(-4.0 / 20.0) (-3 dB below -1 dBTP)
    static constexpr int kMaxLookahead = 128;                // Power-of-two ring mask = 127
    static constexpr int kLookaheadMask = kMaxLookahead - 1;
    static constexpr int kTpTaps = 8;                        // 8-tap polyphase Kaiser-sinc for 4x TP

    Limiter() {
        initPolyphaseKernel();
        configure(48000, 2);
    }

    void configure(int32_t sampleRate, int32_t channels) override {
        (void)channels;
        const float sr = static_cast<float>(std::max(8000, sampleRate));
        mSampleRate = static_cast<int32_t>(sr);
        mLookaheadSamples = std::clamp(static_cast<int>(std::lround(32.0f * sr / 48000.0f)), 8, kMaxLookahead - 1);

        // Adaptive release coefficients: 20 ms transient, 200 ms sustained, 100 ms sustain tracker
        mShortReleaseCoeff = std::exp(-1.0f / (0.020f * sr));
        mLongReleaseCoeff = std::exp(-1.0f / (0.200f * sr));
        mSustainCoeff = std::exp(-1.0f / (0.100f * sr));
        mAttackCoeff = std::exp(-1.0f / (0.00015f * sr)); // ~0.15 ms fast envelope rise

        // Continuous 18 Hz high-pass DC blocker (Audio Glaze)
        mDcCoeff = std::exp(-2.0f * 3.14159265f * 18.0f / sr);
        mSmoothCoeff = 1.0f - std::exp(-1.0f / (0.025f * sr));

        if (!mConfiguredOnce) {
            reset();
            mConfiguredOnce = true;
        }
    }

    void reset() {
        mEnvelope = 0.0f;
        mSustainEnv = 0.0f;
        mGainSmooth = 1.0f;
        mDcPrevInL = 0.0f;
        mDcPrevOutL = 0.0f;
        mDcPrevInR = 0.0f;
        mDcPrevOutR = 0.0f;
        mDelayL.fill(0.0f);
        mDelayR.fill(0.0f);
        mPeakRing.fill(0.0f);
        mDelayWriteIdx = 0;
        mTpHistL.fill(0.0f);
        mTpHistR.fill(0.0f);
        mTpHistIdx = 0;
        mLastMeasuredTruePeak.store(0.0f, std::memory_order_relaxed);
    }

    void resetState() override { reset(); }

    void setAudioGlazeEnabled(bool enabled) {
        mAudioGlaze.store(enabled, std::memory_order_relaxed);
    }

    bool isAudioGlazeEnabled() const {
        return mAudioGlaze.load(std::memory_order_relaxed);
    }

    int getLookaheadSamples() const { return mLookaheadSamples; }

    float getLastTruePeakLinear() const {
        return mLastMeasuredTruePeak.load(std::memory_order_relaxed);
    }

    // Standalone 4x oversampled true-peak measurement helper (host-testable & used by BS.1770-4 meter)
    static float measureTruePeak4x(const float* buffer, int32_t numFrames, int32_t numChannels) {
        if (!buffer || numFrames <= 0 || numChannels <= 0) return 0.0f;
        const auto& phases = getSharedPolyphaseKernel();
        std::array<float, kTpTaps> hist[2]{};
        int idx = 0;
        float maxPeak = 0.0f;
        const int chCount = std::min<int>(numChannels, 2);
        for (int32_t i = 0; i < numFrames; ++i) {
            for (int c = 0; c < chCount; ++c) {
                const float x = std::isfinite(buffer[i * numChannels + c]) ? buffer[i * numChannels + c] : 0.0f;
                hist[c][idx] = x;
                // Sample-aligned center tap (offset 3 = integer phase 0)
                const float p0 = std::fabs(hist[c][(idx - 3) & 7]);
                if (p0 > maxPeak) maxPeak = p0;
                // 3 fractional phases (0.25, 0.50, 0.75)
                for (int ph = 0; ph < 3; ++ph) {
                    const float* k = phases[ph];
                    float sum = 0.0f;
                    for (int t = 0; t < kTpTaps; ++t) {
                        sum += hist[c][(idx - t) & 7] * k[t];
                    }
                    const float a = std::fabs(sum);
                    if (a > maxPeak) maxPeak = a;
                }
            }
            idx = (idx + 1) & 7;
        }
        return maxPeak;
    }

    void process(float* buffer, int32_t numFrames, int32_t numChannels) override {
        if (!buffer || numFrames <= 0 || numChannels <= 0) return;

        const float targetGlaze = mAudioGlaze.load(std::memory_order_relaxed) ? 1.0f : 0.0f;
        const float dcR = mDcCoeff;
        const int la = mLookaheadSamples;
        const float* k0 = mPolyphase[0];
        const float* k1 = mPolyphase[1];
        const float* k2 = mPolyphase[2];
        float blockMaxTp = 0.0f;

        for (int32_t i = 0; i < numFrames; ++i) {
            mGlazeMix += mSmoothCoeff * (targetGlaze - mGlazeMix);
            const float glaze = mGlazeMix;

            float inL = 0.0f;
            float inR = 0.0f;
            if (numChannels == 2) {
                float rawL = std::isfinite(buffer[i * 2]) ? buffer[i * 2] : 0.0f;
                float rawR = std::isfinite(buffer[i * 2 + 1]) ? buffer[i * 2 + 1] : 0.0f;
                float hpL = rawL - mDcPrevInL + dcR * mDcPrevOutL;
                float hpR = rawR - mDcPrevInR + dcR * mDcPrevOutR;
                if (std::fabs(hpL) < 1e-15f) hpL = 0.0f;
                if (std::fabs(hpR) < 1e-15f) hpR = 0.0f;
                mDcPrevInL = rawL;
                mDcPrevOutL = hpL;
                mDcPrevInR = rawR;
                mDcPrevOutR = hpR;
                if (glaze > 0.0005f) {
                    inL = rawL + glaze * (hpL - rawL);
                    inR = rawR + glaze * (hpR - rawR);
                } else {
                    inL = rawL;
                    inR = rawR;
                }
            } else {
                inL = std::isfinite(buffer[i * numChannels]) ? buffer[i * numChannels] : 0.0f;
                inR = inL;
            }

            // 1. 4x polyphase oversampled true-peak detection (sidechain only)
            mTpHistL[mTpHistIdx] = inL;
            mTpHistR[mTpHistIdx] = inR;
            const int cIdx = (mTpHistIdx - 3) & 7;
            float tp = std::max(std::fabs(mTpHistL[cIdx]), std::fabs(mTpHistR[cIdx]));
            // Unrolled 8-tap polyphase evaluation for phases 0.25, 0.50, 0.75
            float sL0 = 0.0f, sL1 = 0.0f, sL2 = 0.0f;
            float sR0 = 0.0f, sR1 = 0.0f, sR2 = 0.0f;
            for (int t = 0; t < kTpTaps; ++t) {
                const int hIdx = (mTpHistIdx - t) & 7;
                const float hL = mTpHistL[hIdx];
                const float hR = mTpHistR[hIdx];
                sL0 += hL * k0[t]; sL1 += hL * k1[t]; sL2 += hL * k2[t];
                sR0 += hR * k0[t]; sR1 += hR * k1[t]; sR2 += hR * k2[t];
            }
            tp = std::max(tp, std::max(std::fabs(sL0), std::fabs(sR0)));
            tp = std::max(tp, std::max(std::fabs(sL1), std::fabs(sR1)));
            tp = std::max(tp, std::max(std::fabs(sL2), std::fabs(sR2)));
            // Also include instantaneous input peak to guarantee zero overshoot even before 3-tap group delay
            tp = std::max(tp, std::max(std::fabs(inL), std::fabs(inR)));
            mTpHistIdx = (mTpHistIdx + 1) & 7;
            if (tp > blockMaxTp) blockMaxTp = tp;

            // 2. Write audio + detected true-peak into 32-sample lookahead ring
            mDelayL[mDelayWriteIdx] = inL;
            mDelayR[mDelayWriteIdx] = inR;
            mPeakRing[mDelayWriteIdx] = tp;

            // Scan lookahead window max true peak (32 samples -> ultra-fast linear scan, zero branches/allocs)
            float windowMaxTp = tp;
            for (int d = 1; d < la; ++d) {
                const float p = mPeakRing[(mDelayWriteIdx - d) & kLookaheadMask];
                if (p > windowMaxTp) windowMaxTp = p;
            }

            // Read lookahead-delayed audio sample
            const int readIdx = (mDelayWriteIdx - la) & kLookaheadMask;
            const float delL = mDelayL[readIdx];
            const float delR = mDelayR[readIdx];
            mDelayWriteIdx = (mDelayWriteIdx + 1) & kLookaheadMask;

            // 3. Adaptive release envelope (20 ms for sharp transients, 200 ms for sustained peaks)
            mSustainEnv = mSustainCoeff * mSustainEnv + (1.0f - mSustainCoeff) * windowMaxTp;
            const float sustainRatio = std::clamp(mSustainEnv / std::max(windowMaxTp, 1e-4f), 0.0f, 1.0f);
            const float releaseCoeff = mShortReleaseCoeff + sustainRatio * (mLongReleaseCoeff - mShortReleaseCoeff);

            if (windowMaxTp > mEnvelope) {
                // Instantaneous lookahead catch so zero inter-sample peak can slip past ceiling
                mEnvelope = windowMaxTp;
            } else {
                mEnvelope = windowMaxTp + releaseCoeff * (mEnvelope - windowMaxTp);
            }

            // 4. Soft-knee (-3 dB knee width) gain computer strictly capped at -1.0 dBTP (0.89125)
            float targetGain = 1.0f;
            if (mEnvelope > kKneeStartLinear) {
                const float hardGain = kCeilingLinear / std::max(mEnvelope, 1e-6f);
                if (mEnvelope < kCeilingLinear) {
                    // Smooth quadratic knee blend across [kKneeStartLinear, kCeilingLinear]
                    const float u = (mEnvelope - kKneeStartLinear) / (kCeilingLinear - kKneeStartLinear);
                    // Gentle soft-knee attenuation approaching ceiling without hard elbow
                    const float kneeGain = 1.0f - 0.12f * u * u;
                    targetGain = std::min(kneeGain, hardGain);
                } else {
                    targetGain = hardGain;
                }
            }
            // Extra hard safety check against the delayed sample & current window peak
            const float safeGain = (windowMaxTp > kCeilingLinear)
                ? (kCeilingLinear / windowMaxTp)
                : 1.0f;
            targetGain = std::min(targetGain, safeGain);

            // Fast attack on gain reduction (instant for lookahead safety), smooth adaptive release
            if (targetGain < mGainSmooth) {
                mGainSmooth = targetGain;
            } else {
                mGainSmooth = targetGain + releaseCoeff * (mGainSmooth - targetGain);
            }
            if (!std::isfinite(mGainSmooth)) mGainSmooth = 1.0f;

            // Apply gain + final -1.0 dBTP brickwall safety clamp
            float outL = std::clamp(delL * mGainSmooth, -kCeilingLinear, kCeilingLinear);
            float outR = std::clamp(delR * mGainSmooth, -kCeilingLinear, kCeilingLinear);

            if (numChannels == 2) {
                buffer[i * 2] = outL;
                buffer[i * 2 + 1] = outR;
            } else {
                buffer[i * numChannels] = outL;
                for (int32_t ch = 1; ch < numChannels; ++ch) {
                    buffer[i * numChannels + ch] = outR;
                }
            }
        }
        mLastMeasuredTruePeak.store(blockMaxTp, std::memory_order_relaxed);
    }

private:
    static double besselI0(double x) {
        double sum = 1.0, term = 1.0;
        const double h = 0.5 * x;
        for (int k = 1; k <= 18; ++k) {
            term *= (h / static_cast<double>(k));
            sum += term * term;
        }
        return sum;
    }

    static const std::array<float[kTpTaps], 3>& getSharedPolyphaseKernel() {
        static const struct KernelHolder {
            std::array<float[kTpTaps], 3> phases{};
            KernelHolder() {
                constexpr double kPi = 3.14159265358979323846;
                constexpr double kBeta = 5.0;
                const double invI0 = 1.0 / besselI0(kBeta);
                const double fracs[3] = {0.25, 0.50, 0.75};
                for (int p = 0; p < 3; ++p) {
                    double sum = 0.0;
                    for (int t = 0; t < kTpTaps; ++t) {
                        // Filter centered between tap 3 and tap 4
                        const double x = static_cast<double>(t) - (3.0 + fracs[p]);
                        double sinc = 1.0;
                        if (std::abs(x) > 1e-9) {
                            sinc = std::sin(kPi * x) / (kPi * x);
                        }
                        const double r = x / 4.0;
                        double win = (std::abs(r) < 1.0)
                            ? besselI0(kBeta * std::sqrt(std::max(0.0, 1.0 - r * r))) * invI0
                            : 0.0;
                        const double v = sinc * win;
                        phases[p][t] = static_cast<float>(v);
                        sum += v;
                    }
                    if (std::abs(sum) > 1e-9) {
                        const float inv = static_cast<float>(1.0 / sum);
                        for (int t = 0; t < kTpTaps; ++t) phases[p][t] *= inv;
                    }
                }
            }
        } holder;
        return holder.phases;
    }

    void initPolyphaseKernel() {
        const auto& shared = getSharedPolyphaseKernel();
        for (int p = 0; p < 3; ++p) {
            for (int t = 0; t < kTpTaps; ++t) {
                mPolyphase[p][t] = shared[p][t];
            }
        }
    }

    std::atomic<bool> mAudioGlaze{true};
    std::atomic<float> mLastMeasuredTruePeak{0.0f};
    int32_t mSampleRate = 48000;
    int mLookaheadSamples = 32;

    float mEnvelope = 0.0f;
    float mSustainEnv = 0.0f;
    float mGainSmooth = 1.0f;
    float mAttackCoeff = 0.0f;
    float mShortReleaseCoeff = 0.0f;
    float mLongReleaseCoeff = 0.0f;
    float mSustainCoeff = 0.0f;
    float mDcCoeff = 0.997f;
    float mSmoothCoeff = 0.0008f;
    float mGlazeMix = 1.0f;

    float mDcPrevInL = 0.0f;
    float mDcPrevOutL = 0.0f;
    float mDcPrevInR = 0.0f;
    float mDcPrevOutR = 0.0f;

    alignas(64) std::array<float, kMaxLookahead> mDelayL{};
    alignas(64) std::array<float, kMaxLookahead> mDelayR{};
    alignas(64) std::array<float, kMaxLookahead> mPeakRing{};
    int mDelayWriteIdx = 0;

    std::array<float, kTpTaps> mTpHistL{};
    std::array<float, kTpTaps> mTpHistR{};
    int mTpHistIdx = 0;
    float mPolyphase[3][kTpTaps]{};
    bool mConfiguredOnce = false;
};

} // namespace arbiter
