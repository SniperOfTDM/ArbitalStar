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
 * ISO 226 Dynamic Loudness Compensation + 1-Band Dynamic EQ (Wave Q7 Stage 4.3):
 * 1. Dynamic Loudness (toggle dynamicLoudnessEnabled, default OFF):
 *    As program loudness drops below -20 LUFS, applies an ISO 226 equal-loudness
 *    low-shelf boost (< 100 Hz, up to +6.0 dB; +3.0 dB @ -40 LUFS; 0 dB @ >= -20 LUFS)
 *    and subtle HF air shelf (> 4 kHz, up to +2.0 dB).
 * 2. Dynamic EQ Band (toggle dynamicEqEnabled, default OFF):
 *    Single user-configurable dynamic peaking EQ band (freqHz, thresholdDb, ratio,
 *    attackMs, releaseMs, q) that dynamically attenuates when band RMS exceeds threshold.
 *
 * Threading contract:
 * - Zero heap allocations after construction.
 * - Zero trigonometry (sin/cos/pow) on the audio thread: all filter coefficients are
 *   precomputed into 65-step LUTs in configure() / setters (control thread).
 */
class DynamicLoudnessNode : public AudioProcessorNode {
public:
    static constexpr int kLutSteps = 65; // 0..64

    struct DynamicEqParams {
        float freqHz = 3000.0f;      // 40 .. 16000 Hz
        float thresholdDb = -18.0f;  // -48 .. 0 dBFS
        float ratio = 3.0f;          // 1.0 .. 10.0
        float attackMs = 15.0f;      // 1 .. 200 ms
        float releaseMs = 120.0f;    // 10 .. 1000 ms
        float q = 1.4f;              // 0.4 .. 8.0
    };

    DynamicLoudnessNode() {
        setEnabled(true); // Node stays in chain; individual features default OFF with 0-cost early return
        configure(48000, 2);
    }

    void configure(int32_t sampleRate, int32_t channels) override {
        (void)channels;
        mSampleRate = std::max(8000, sampleRate);
        const float sr = static_cast<float>(mSampleRate);
        mLevelSmoothCoeff = std::exp(-1.0f / (0.150f * sr));
        mGainSmoothCoeff = 1.0f - std::exp(-1.0f / (0.040f * sr));
        rebuildLoudnessLuts(sr);
        rebuildDynamicEqLut(sr, getDynamicEqParams());
        reset();
    }

    void reset() {
        mLowStateL.reset(); mLowStateR.reset();
        mHighStateL.reset(); mHighStateR.reset();
        mDynSideL.reset(); mDynSideR.reset();
        mDynPeakL.reset(); mDynPeakR.reset();
        mRmsSq = 0.0f;
        mDynSideSq = 0.0f;
        mDynEnvGainRedDb = 0.0f;
        mSmoothedLoudnessFactor = 0.0f;
    }

    void resetState() override { reset(); }

    void setDynamicLoudnessEnabled(bool enabled) {
        mDynamicLoudnessEnabled.store(enabled, std::memory_order_relaxed);
    }

    bool isDynamicLoudnessEnabled() const {
        return mDynamicLoudnessEnabled.load(std::memory_order_relaxed);
    }

    // Optional external LUFS override (e.g., from NormalizerNode or host test); NaN -> auto-measure RMS
    void setExternalLufs(float lufs) {
        mExternalLufs.store(lufs, std::memory_order_relaxed);
    }

    void clearExternalLufs() {
        mExternalLufs.store(100.0f, std::memory_order_relaxed); // > +50 sentinel = auto-measure
    }

    void setDynamicEqEnabled(bool enabled) {
        mDynamicEqEnabled.store(enabled, std::memory_order_relaxed);
    }

    bool isDynamicEqEnabled() const {
        return mDynamicEqEnabled.load(std::memory_order_relaxed);
    }

    void setDynamicEqParams(const DynamicEqParams& p) {
        DynamicEqParams safe;
        safe.freqHz = std::isfinite(p.freqHz) ? std::clamp(p.freqHz, 40.0f, 16000.0f) : 3000.0f;
        safe.thresholdDb = std::isfinite(p.thresholdDb) ? std::clamp(p.thresholdDb, -48.0f, 0.0f) : -18.0f;
        safe.ratio = std::isfinite(p.ratio) ? std::clamp(p.ratio, 1.0f, 10.0f) : 3.0f;
        safe.attackMs = std::isfinite(p.attackMs) ? std::clamp(p.attackMs, 1.0f, 200.0f) : 15.0f;
        safe.releaseMs = std::isfinite(p.releaseMs) ? std::clamp(p.releaseMs, 10.0f, 1000.0f) : 120.0f;
        safe.q = std::isfinite(p.q) ? std::clamp(p.q, 0.4f, 8.0f) : 1.4f;
        mDynFreqHz.store(safe.freqHz, std::memory_order_relaxed);
        mDynThreshDb.store(safe.thresholdDb, std::memory_order_relaxed);
        mDynRatio.store(safe.ratio, std::memory_order_relaxed);
        mDynAttackMs.store(safe.attackMs, std::memory_order_relaxed);
        mDynReleaseMs.store(safe.releaseMs, std::memory_order_relaxed);
        mDynQ.store(safe.q, std::memory_order_relaxed);
        rebuildDynamicEqLut(static_cast<float>(mSampleRate), safe);
    }

    DynamicEqParams getDynamicEqParams() const {
        return {
            mDynFreqHz.load(std::memory_order_relaxed),
            mDynThreshDb.load(std::memory_order_relaxed),
            mDynRatio.load(std::memory_order_relaxed),
            mDynAttackMs.load(std::memory_order_relaxed),
            mDynReleaseMs.load(std::memory_order_relaxed),
            mDynQ.load(std::memory_order_relaxed)
        };
    }

    // ISO 226 linear compensation curve: 0 dB at >= -20 LUFS, +3 dB at -40 LUFS, +6 dB at <= -60 LUFS
    static float computeBassBoostDb(float lufs) {
        if (!std::isfinite(lufs)) return 0.0f;
        const float factor = std::clamp((-20.0f - lufs) / 40.0f, 0.0f, 1.0f);
        return 6.0f * factor;
    }

    static float computeTrebleBoostDb(float lufs) {
        if (!std::isfinite(lufs)) return 0.0f;
        const float factor = std::clamp((-20.0f - lufs) / 40.0f, 0.0f, 1.0f);
        return 2.0f * factor;
    }

    void process(float* buffer, int32_t numFrames, int32_t numChannels) override {
        const bool dynLoudOn = mDynamicLoudnessEnabled.load(std::memory_order_relaxed);
        const bool dynEqOn = mDynamicEqEnabled.load(std::memory_order_relaxed);
        if ((!dynLoudOn && !dynEqOn) || !buffer || numFrames <= 0 || numChannels <= 0) {
            return;
        }

        const float extLufs = mExternalLufs.load(std::memory_order_relaxed);
        const bool useExtLufs = (extLufs <= 50.0f && std::isfinite(extLufs));

        // Snapshot dynamic EQ lut slot atomically
        const int eqSlot = mDynLutReadSlot.load(std::memory_order_acquire);
        const DynEqLut& eqLut = mDynLuts[eqSlot];

        for (int32_t i = 0; i < numFrames; ++i) {
            float l = std::isfinite(buffer[i * numChannels]) ? buffer[i * numChannels] : 0.0f;
            float r = (numChannels >= 2)
                ? (std::isfinite(buffer[i * numChannels + 1]) ? buffer[i * numChannels + 1] : 0.0f)
                : l;

            // 1. ISO 226 Dynamic Loudness Compensation
            if (dynLoudOn) {
                float curLufs = extLufs;
                if (!useExtLufs) {
                    const float pSq = 0.5f * (l * l + r * r);
                    mRmsSq = mLevelSmoothCoeff * mRmsSq + (1.0f - mLevelSmoothCoeff) * pSq;
                    // Fast log10 approximation or standard log10 (not trig)
                    const float rms = std::sqrt(std::max(mRmsSq, 1e-10f));
                    curLufs = 20.0f * std::log10(rms);
                }
                const float targetFactor = std::clamp((-20.0f - curLufs) / 40.0f, 0.0f, 1.0f);
                mSmoothedLoudnessFactor += mGainSmoothCoeff * (targetFactor - mSmoothedLoudnessFactor);

                const int idx = std::clamp(
                    static_cast<int>(mSmoothedLoudnessFactor * static_cast<float>(kLutSteps - 1) + 0.5f),
                    0, kLutSteps - 1
                );
                if (idx > 0) {
                    l = mLowStateL.process(l, mLowShelfLut[static_cast<size_t>(idx)]);
                    r = mLowStateR.process(r, mLowShelfLut[static_cast<size_t>(idx)]);
                    l = mHighStateL.process(l, mHighShelfLut[static_cast<size_t>(idx)]);
                    r = mHighStateR.process(r, mHighShelfLut[static_cast<size_t>(idx)]);
                }
            }

            // 2. Single-Band Dynamic EQ (sidechain bandpass -> dynamic peaking attenuation)
            if (dynEqOn) {
                const float scL = mDynSideL.process(l, eqLut.sidechainBp);
                const float scR = mDynSideR.process(r, eqLut.sidechainBp);
                const float scSq = 0.5f * (scL * scL + scR * scR);
                const float scCoeff = (scSq > mDynSideSq) ? eqLut.attackCoeff : eqLut.releaseCoeff;
                mDynSideSq = scCoeff * mDynSideSq + (1.0f - scCoeff) * scSq;
                const float bandDb = 10.0f * std::log10(std::max(mDynSideSq, 1e-12f));
                const float overDb = bandDb - eqLut.thresholdDb;
                float targetRedDb = 0.0f;
                if (overDb > 0.0f && eqLut.ratio > 1.01f) {
                    targetRedDb = std::clamp(overDb * (1.0f - 1.0f / eqLut.ratio), 0.0f, 18.0f);
                }
                const float envCoeff = (targetRedDb > mDynEnvGainRedDb) ? eqLut.attackCoeff : eqLut.releaseCoeff;
                mDynEnvGainRedDb = targetRedDb + envCoeff * (mDynEnvGainRedDb - targetRedDb);
                const int redIdx = std::clamp(
                    static_cast<int>((mDynEnvGainRedDb / 18.0f) * static_cast<float>(kLutSteps - 1) + 0.5f),
                    0, kLutSteps - 1
                );
                if (redIdx > 0) {
                    l = mDynPeakL.process(l, eqLut.peakCutLut[static_cast<size_t>(redIdx)]);
                    r = mDynPeakR.process(r, eqLut.peakCutLut[static_cast<size_t>(redIdx)]);
                }
            }

            buffer[i * numChannels] = l;
            if (numChannels >= 2) {
                buffer[i * numChannels + 1] = r;
            }
        }
    }

private:
    struct BqCoeffs {
        float b0 = 1.0f, b1 = 0.0f, b2 = 0.0f, a1 = 0.0f, a2 = 0.0f;
    };

    struct BqState {
        float z1 = 0.0f, z2 = 0.0f;
        void reset() { z1 = 0.0f; z2 = 0.0f; }
        inline float process(float x, const BqCoeffs& c) {
            const float y = c.b0 * x + z1;
            z1 = c.b1 * x - c.a1 * y + z2;
            z2 = c.b2 * x - c.a2 * y;
            if (!std::isfinite(z1) || std::fabs(z1) < 1e-18f) z1 = 0.0f;
            if (!std::isfinite(z2) || std::fabs(z2) < 1e-18f) z2 = 0.0f;
            return y;
        }
    };

    struct DynEqLut {
        BqCoeffs sidechainBp{};
        std::array<BqCoeffs, kLutSteps> peakCutLut{};
        float thresholdDb = -18.0f;
        float ratio = 3.0f;
        float attackCoeff = 0.99f;
        float releaseCoeff = 0.999f;
    };

    static BqCoeffs makeLowShelf(float sr, float freqHz, float gainDb) {
        BqCoeffs c;
        if (std::fabs(gainDb) < 1e-3f) return c;
        constexpr float kPi = 3.14159265358979323846f;
        const float A = std::pow(10.0f, gainDb / 40.0f);
        const float w0 = 2.0f * kPi * std::clamp(freqHz, 20.0f, sr * 0.42f) / sr;
        const float cosW = std::cos(w0);
        const float sinW = std::sin(w0);
        const float alpha = sinW * 0.70710678f;
        const float twoSqrtAAlpha = 2.0f * std::sqrt(A) * alpha;
        const float a0 = (A + 1.0f) + (A - 1.0f) * cosW + twoSqrtAAlpha;
        const float inv = 1.0f / a0;
        c.b0 = (A * ((A + 1.0f) - (A - 1.0f) * cosW + twoSqrtAAlpha)) * inv;
        c.b1 = (2.0f * A * ((A - 1.0f) - (A + 1.0f) * cosW)) * inv;
        c.b2 = (A * ((A + 1.0f) - (A - 1.0f) * cosW - twoSqrtAAlpha)) * inv;
        c.a1 = (-2.0f * ((A - 1.0f) + (A + 1.0f) * cosW)) * inv;
        c.a2 = ((A + 1.0f) + (A - 1.0f) * cosW - twoSqrtAAlpha) * inv;
        return c;
    }

    static BqCoeffs makeHighShelf(float sr, float freqHz, float gainDb) {
        BqCoeffs c;
        if (std::fabs(gainDb) < 1e-3f) return c;
        constexpr float kPi = 3.14159265358979323846f;
        const float A = std::pow(10.0f, gainDb / 40.0f);
        const float w0 = 2.0f * kPi * std::clamp(freqHz, 40.0f, sr * 0.44f) / sr;
        const float cosW = std::cos(w0);
        const float sinW = std::sin(w0);
        const float alpha = sinW * 0.70710678f;
        const float twoSqrtAAlpha = 2.0f * std::sqrt(A) * alpha;
        const float a0 = (A + 1.0f) - (A - 1.0f) * cosW + twoSqrtAAlpha;
        const float inv = 1.0f / a0;
        c.b0 = (A * ((A + 1.0f) + (A - 1.0f) * cosW + twoSqrtAAlpha)) * inv;
        c.b1 = (-2.0f * A * ((A - 1.0f) + (A + 1.0f) * cosW)) * inv;
        c.b2 = (A * ((A + 1.0f) + (A - 1.0f) * cosW - twoSqrtAAlpha)) * inv;
        c.a1 = (2.0f * ((A - 1.0f) - (A + 1.0f) * cosW)) * inv;
        c.a2 = ((A + 1.0f) - (A - 1.0f) * cosW - twoSqrtAAlpha) * inv;
        return c;
    }

    static BqCoeffs makePeakingEq(float sr, float freqHz, float gainDb, float q) {
        BqCoeffs c;
        if (std::fabs(gainDb) < 1e-3f) return c;
        constexpr float kPi = 3.14159265358979323846f;
        const float A = std::pow(10.0f, gainDb / 40.0f);
        const float w0 = 2.0f * kPi * std::clamp(freqHz, 30.0f, sr * 0.45f) / sr;
        const float cosW = std::cos(w0);
        const float sinW = std::sin(w0);
        const float alpha = sinW / (2.0f * std::max(0.2f, q));
        const float a0 = 1.0f + alpha / A;
        const float inv = 1.0f / a0;
        c.b0 = (1.0f + alpha * A) * inv;
        c.b1 = (-2.0f * cosW) * inv;
        c.b2 = (1.0f - alpha * A) * inv;
        c.a1 = (-2.0f * cosW) * inv;
        c.a2 = (1.0f - alpha / A) * inv;
        return c;
    }

    static BqCoeffs makeBandpass(float sr, float freqHz, float q) {
        BqCoeffs c;
        constexpr float kPi = 3.14159265358979323846f;
        const float w0 = 2.0f * kPi * std::clamp(freqHz, 30.0f, sr * 0.45f) / sr;
        const float cosW = std::cos(w0);
        const float sinW = std::sin(w0);
        const float alpha = sinW / (2.0f * std::max(0.2f, q));
        const float a0 = 1.0f + alpha;
        const float inv = 1.0f / a0;
        c.b0 = alpha * inv;
        c.b1 = 0.0f;
        c.b2 = -alpha * inv;
        c.a1 = (-2.0f * cosW) * inv;
        c.a2 = (1.0f - alpha) * inv;
        return c;
    }

    void rebuildLoudnessLuts(float sr) {
        for (int i = 0; i < kLutSteps; ++i) {
            const float f = static_cast<float>(i) / static_cast<float>(kLutSteps - 1);
            mLowShelfLut[static_cast<size_t>(i)] = makeLowShelf(sr, 100.0f, 6.0f * f);
            mHighShelfLut[static_cast<size_t>(i)] = makeHighShelf(sr, 4000.0f, 2.0f * f);
        }
    }

    void rebuildDynamicEqLut(float sr, const DynamicEqParams& p) {
        const int writeSlot = 1 - mDynLutReadSlot.load(std::memory_order_acquire);
        DynEqLut& dst = mDynLuts[writeSlot];
        dst.sidechainBp = makeBandpass(sr, p.freqHz, p.q);
        for (int i = 0; i < kLutSteps; ++i) {
            const float cutDb = -18.0f * (static_cast<float>(i) / static_cast<float>(kLutSteps - 1));
            dst.peakCutLut[static_cast<size_t>(i)] = makePeakingEq(sr, p.freqHz, cutDb, p.q);
        }
        dst.thresholdDb = p.thresholdDb;
        dst.ratio = p.ratio;
        dst.attackCoeff = std::exp(-1.0f / (std::max(0.001f, p.attackMs * 0.001f) * sr));
        dst.releaseCoeff = std::exp(-1.0f / (std::max(0.005f, p.releaseMs * 0.001f) * sr));
        mDynLutReadSlot.store(writeSlot, std::memory_order_release);
    }

    int32_t mSampleRate = 48000;
    std::atomic<bool> mDynamicLoudnessEnabled{false};
    std::atomic<bool> mDynamicEqEnabled{false};
    std::atomic<float> mExternalLufs{100.0f}; // > 50 = auto-measure

    std::atomic<float> mDynFreqHz{3000.0f};
    std::atomic<float> mDynThreshDb{-18.0f};
    std::atomic<float> mDynRatio{3.0f};
    std::atomic<float> mDynAttackMs{15.0f};
    std::atomic<float> mDynReleaseMs{120.0f};
    std::atomic<float> mDynQ{1.4f};

    std::array<BqCoeffs, kLutSteps> mLowShelfLut{};
    std::array<BqCoeffs, kLutSteps> mHighShelfLut{};
    DynEqLut mDynLuts[2]{};
    std::atomic<int> mDynLutReadSlot{0};

    BqState mLowStateL{}, mLowStateR{};
    BqState mHighStateL{}, mHighStateR{};
    BqState mDynSideL{}, mDynSideR{};
    BqState mDynPeakL{}, mDynPeakR{};

    float mLevelSmoothCoeff = 0.9998f;
    float mGainSmoothCoeff = 0.0005f;
    float mRmsSq = 0.0f;
    float mSmoothedLoudnessFactor = 0.0f;
    float mDynSideSq = 0.0f;
    float mDynEnvGainRedDb = 0.0f;
};

} // namespace arbiter
