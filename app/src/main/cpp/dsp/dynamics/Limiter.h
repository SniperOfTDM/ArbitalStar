#pragma once

#include "../AudioProcessorNode.h"
#include <algorithm>
#include <atomic>
#include <cmath>

namespace arbiter {

/**
 * Zero-overshoot soft-knee output limiter with toggleable Audio Glaze smoother:
 * - Fast transient attack prevents leading-edge hard clipping on heavy bass hits.
 * - Audio Glaze adds a 18 Hz DC/subsonic blocker, silky smooth release envelope, and
 *   warm soft-knee tanh ceiling so heavy tracks stay velvety with zero crackle or jitter.
 */
class Limiter : public AudioProcessorNode {
public:
    void configure(int32_t sampleRate, int32_t channels) override {
        (void)channels;
        float sr = static_cast<float>(std::max(8000, sampleRate));
        mSampleRate = static_cast<int32_t>(sr);
        mFastAttackCoeff = std::exp(-1.0f / (0.00018f * sr)); // ~0.18 ms: catches sharp 808 attacks
        mBaseReleaseCoeff = std::exp(-1.0f / (0.090f * sr));
        mGlazeReleaseCoeff = std::exp(-1.0f / (0.175f * sr));
        // Gentle 18 Hz high-pass DC blocker to remove subsonic mud that wastes limiter headroom
        mDcCoeff = std::exp(-2.0f * 3.14159265f * 18.0f / sr);
        mSmoothCoeff = 1.0f - std::exp(-1.0f / (0.025f * sr));
        if (!mConfiguredOnce) {
            reset();
            mConfiguredOnce = true;
        }
    }

    void reset() {
        mEnvelope = 0.0f;
        mDcPrevInL = 0.0f;
        mDcPrevOutL = 0.0f;
        mDcPrevInR = 0.0f;
        mDcPrevOutR = 0.0f;
    }

    void resetState() override { reset(); }

    void setAudioGlazeEnabled(bool enabled) {
        mAudioGlaze.store(enabled, std::memory_order_relaxed);
    }

    bool isAudioGlazeEnabled() const {
        return mAudioGlaze.load(std::memory_order_relaxed);
    }

    void process(float* buffer, int32_t numFrames, int32_t numChannels) override {
        const float targetGlaze = mAudioGlaze.load(std::memory_order_relaxed) ? 1.0f : 0.0f;
        const float dcR = mDcCoeff;

        for (int32_t i = 0; i < numFrames; ++i) {
            mGlazeMix += mSmoothCoeff * (targetGlaze - mGlazeMix);
            const float glaze = mGlazeMix;

            // Keep 18 Hz DC blocker state hot continuously so toggling Audio Glaze ON/OFF under
            // heavy EQ + Spatial boost never injects a stale DC transient crackle.
            if (numChannels == 2) {
                float inL = std::isfinite(buffer[i * 2]) ? buffer[i * 2] : 0.0f;
                float inR = std::isfinite(buffer[i * 2 + 1]) ? buffer[i * 2 + 1] : 0.0f;
                float hpL = inL - mDcPrevInL + dcR * mDcPrevOutL;
                float hpR = inR - mDcPrevInR + dcR * mDcPrevOutR;
                if (std::fabs(hpL) < 1e-15f) hpL = 0.0f;
                if (std::fabs(hpR) < 1e-15f) hpR = 0.0f;
                mDcPrevInL = inL;
                mDcPrevOutL = hpL;
                mDcPrevInR = inR;
                mDcPrevOutR = hpR;
                if (glaze > 0.0005f) {
                    buffer[i * 2] = inL + glaze * (hpL - inL);
                    buffer[i * 2 + 1] = inR + glaze * (hpR - inR);
                } else {
                    buffer[i * 2] = inL;
                    buffer[i * 2 + 1] = inR;
                }
            }

            float peak = 0.0f;
            for (int32_t ch = 0; ch < numChannels; ++ch) {
                float s = buffer[i * numChannels + ch];
                if (!std::isfinite(s)) {
                    s = 0.0f;
                    buffer[i * numChannels + ch] = 0.0f;
                }
                peak = std::max(peak, std::fabs(s));
            }

            const float releaseCoeff = mBaseReleaseCoeff + glaze * (mGlazeReleaseCoeff - mBaseReleaseCoeff);
            const float coeff = (peak > mEnvelope) ? mFastAttackCoeff : releaseCoeff;
            mEnvelope = peak + coeff * (mEnvelope - peak);

            // Lower knee when Audio Glaze is active so loud hits round off silkily instead of snapping
            const float threshold = 0.88f - glaze * 0.10f; // 0.88 (-1.1 dBFS) -> 0.78 (-2.1 dBFS)
            const float kneeWidth = 0.12f + glaze * 0.10f;

            float gain = 1.0f;
            if (mEnvelope > threshold) {
                float over = mEnvelope - threshold;
                float kneeRatio = std::min(over / kneeWidth, 1.0f);
                float targetGain = threshold / std::max(mEnvelope, 1e-6f);
                gain = 1.0f - kneeRatio * (1.0f - targetGain);
            }

            // Soft-clip safety ceiling eliminates any residual leading-edge hard clipping
            const float softKneeStart = 0.92f - glaze * 0.07f; // 0.92 normal, 0.85 glazed
            const float ceilingRange = 0.985f - softKneeStart;

            for (int32_t ch = 0; ch < numChannels; ++ch) {
                float s = buffer[i * numChannels + ch] * gain;
                float mag = std::fabs(s);
                if (mag > softKneeStart) {
                    float excess = (mag - softKneeStart) / std::max(ceilingRange, 1e-4f);
                    float shaped = softKneeStart + ceilingRange * std::tanh(excess);
                    s = (s >= 0.0f) ? shaped : -shaped;
                }
                buffer[i * numChannels + ch] = s;
            }
        }
    }

private:
    std::atomic<bool> mAudioGlaze{true};
    int32_t mSampleRate = 48000;
    float mEnvelope = 0.0f;
    float mFastAttackCoeff = 0.0f;
    float mBaseReleaseCoeff = 0.0f;
    float mGlazeReleaseCoeff = 0.0f;
    float mDcCoeff = 0.997f;
    float mSmoothCoeff = 0.0008f;
    float mGlazeMix = 1.0f;

    float mDcPrevInL = 0.0f;
    float mDcPrevOutL = 0.0f;
    float mDcPrevInR = 0.0f;
    float mDcPrevOutR = 0.0f;
    bool mConfiguredOnce = false;
};

} // namespace arbiter
