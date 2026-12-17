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
        mRmsCoeff = std::exp(-1.0f / (0.350f * sr));
        mGainAttackCoeff = std::exp(-1.0f / (0.045f * sr));
        mGainReleaseCoeff = std::exp(-1.0f / (0.280f * sr));
        reset();
    }

    void reset() {
        mMeanSquare = 0.0f;
        mCurrentGain = 1.0f;
    }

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

            mMeanSquare = mRmsCoeff * mMeanSquare + (1.0f - mRmsCoeff) * frameSq;
            float rms = std::sqrt(std::max(mMeanSquare, 1e-9f));

            float targetGain = 1.0f;
            if (enabled) {
                if (rms > kNoiseGateLowRms) {
                    float rawTarget = std::clamp(kTargetRms / rms, kMinGain, kMaxGain);
                    // Soft-knee blend near the silence threshold so quiet intros never pump abruptly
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

            for (int32_t ch = 0; ch < numChannels; ++ch) {
                buffer[i * numChannels + ch] *= mCurrentGain;
            }
        }
    }

private:
    static constexpr float kTargetRms = 0.21f;         // ~ -13.5 dBFS RMS target
    static constexpr float kNoiseGateLowRms = 0.008f;  // Below ~-42 dBFS: hold unity, never boost noise floor
    static constexpr float kNoiseGateFullRms = 0.032f; // Above ~-30 dBFS: full ReplayGain tracking
    static constexpr float kMinGain = 0.45f;           // ~ -7 dB
    static constexpr float kMaxGain = 2.15f;           // ~ +6.6 dB

    float mRmsCoeff = 0.9999f;
    float mGainAttackCoeff = 0.9995f;
    float mGainReleaseCoeff = 0.9999f;
    float mMeanSquare = 0.0f;
    float mCurrentGain = 1.0f;
};

} // namespace arbiter
