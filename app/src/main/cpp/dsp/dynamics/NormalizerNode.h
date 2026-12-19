#pragma once

#include "../AudioProcessorNode.h"
#include <algorithm>
#include <atomic>
#include <cmath>

namespace arbiter {

/**
 * Real-time ReplayGain-style loudness normalizer using smoothed RMS envelope tracking
 * with bounded makeup/attenuation gain before the output soft limiter.
 */
class NormalizerNode : public AudioProcessorNode {
public:
    NormalizerNode() { setEnabled(false); }

    void configure(int32_t sampleRate, int32_t channels) override {
        (void)channels;
        float sr = static_cast<float>(std::max(8000, sampleRate));
        // Asymmetric RMS detector: fast upward attack (~32 ms) catches loud metal after quiet classical,
        // slow downward release (~380 ms) keeps dynamics musical without pumping.
        mRmsAttackCoeff = std::exp(-1.0f / (0.032f * sr));
        mRmsReleaseCoeff = std::exp(-1.0f / (0.380f * sr));
        mGainAttackCoeff = std::exp(-1.0f / (0.028f * sr));
        mGainReleaseCoeff = std::exp(-1.0f / (0.300f * sr));
        reset();
    }

    void reset() {
        mMeanSquare = 0.0f;
        mCurrentGain = 1.0f;
    }

    void resetState() override { reset(); }

    // Called from the audio thread on a gapless track flip so high makeup gain from a quiet track
    // never blasts the opening transient of a loud next track.
    void onTrackBoundary() {
        if (mCurrentGain > 1.0f) {
            mCurrentGain = 1.0f;
        }
        mMeanSquare = std::max(mMeanSquare, kTargetRms * kTargetRms);
    }

    bool wantsProcessWhenBypassed() const override { return true; }

    void process(float* buffer, int32_t numFrames, int32_t numChannels) override {
        const bool enabled = isEnabled();
        if (!enabled && std::fabs(mCurrentGain - 1.0f) < 1e-4f) {
            return;
        }

        const float invCh = (numChannels > 0) ? (1.0f / static_cast<float>(numChannels)) : 1.0f;
        for (int32_t i = 0; i < numFrames; ++i) {
            float frameSq = 0.0f;
            for (int32_t ch = 0; ch < numChannels; ++ch) {
                float s = buffer[i * numChannels + ch];
                frameSq += s * s;
            }
            frameSq *= invCh;

            const float rmsCoeff = (frameSq > mMeanSquare) ? mRmsAttackCoeff : mRmsReleaseCoeff;
            mMeanSquare = rmsCoeff * mMeanSquare + (1.0f - rmsCoeff) * frameSq;
            if (mMeanSquare < 1e-12f || !std::isfinite(mMeanSquare)) {
                mMeanSquare = 0.0f;
            }
            float rms = std::sqrt(std::max(mMeanSquare, 1e-9f));

            float targetGain = 1.0f;
            if (enabled) {
                if (rms > kNoiseGateLowRms) {
                    float rawTarget = std::clamp(kTargetRms / rms, kMinGain, kMaxGain);
                    // Soft-knee blend near the silence threshold so quiet intros & hidden tracks never pump
                    float gateBlend = std::clamp(
                        (rms - kNoiseGateLowRms) / (kNoiseGateFullRms - kNoiseGateLowRms),
                        0.0f,
                        1.0f
                    );
                    targetGain = 1.0f + (rawTarget - 1.0f) * gateBlend;
                } else {
                    targetGain = 1.0f;
                }
            }

            float coeff = (targetGain < mCurrentGain) ? mGainAttackCoeff : mGainReleaseCoeff;
            mCurrentGain = targetGain + coeff * (mCurrentGain - targetGain);
            if (!std::isfinite(mCurrentGain)) mCurrentGain = 1.0f;

            for (int32_t ch = 0; ch < numChannels; ++ch) {
                buffer[i * numChannels + ch] *= mCurrentGain;
            }
        }
    }

private:
    static constexpr float kTargetRms = 0.21f;         // ~ -13.5 dBFS RMS target
    static constexpr float kNoiseGateLowRms = 0.012f;  // Below ~-38.4 dBFS: hold unity, never boost noise floor
    static constexpr float kNoiseGateFullRms = 0.042f; // Above ~-27.5 dBFS: full ReplayGain tracking
    static constexpr float kMinGain = 0.45f;           // ~ -7 dB
    static constexpr float kMaxGain = 2.15f;           // ~ +6.6 dB

    float mRmsAttackCoeff = 0.9993f;
    float mRmsReleaseCoeff = 0.9999f;
    float mGainAttackCoeff = 0.9993f;
    float mGainReleaseCoeff = 0.9999f;
    float mMeanSquare = 0.0f;
    float mCurrentGain = 1.0f;
};

} // namespace arbiter
