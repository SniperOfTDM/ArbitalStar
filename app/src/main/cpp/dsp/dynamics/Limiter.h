#pragma once

#include "../AudioProcessorNode.h"
#include <algorithm>
#include <cmath>

namespace arbiter {

class Limiter : public AudioProcessorNode {
public:
    void configure(int32_t sampleRate, int32_t channels) override {
        (void)channels;
        mSampleRate = sampleRate;
        mAttackCoeff = std::exp(-1.0f / (0.001f * sampleRate));
        mReleaseCoeff = std::exp(-1.0f / (0.050f * sampleRate));
    }

    void process(float* buffer, int32_t numFrames, int32_t numChannels) override {
        for (int32_t i = 0; i < numFrames; ++i) {
            float peak = 0.0f;
            for (int32_t ch = 0; ch < numChannels; ++ch) {
                peak = std::max(peak, std::fabs(buffer[i * numChannels + ch]));
            }

            float coeff = (peak > mEnvelope) ? mAttackCoeff : mReleaseCoeff;
            mEnvelope = peak + coeff * (mEnvelope - peak);

            float gain = 1.0f;
            if (mEnvelope > mThreshold) {
                float over = mEnvelope - mThreshold;
                float kneeRatio = std::min(over / mKneeWidth, 1.0f);
                float targetGain = mThreshold / mEnvelope;
                gain = 1.0f - kneeRatio * (1.0f - targetGain);
            }

            for (int32_t ch = 0; ch < numChannels; ++ch) {
                buffer[i * numChannels + ch] *= gain;
            }
        }
    }

private:
    int32_t mSampleRate = 48000;
    float mEnvelope = 0.0f;
    float mAttackCoeff = 0.0f;
    float mReleaseCoeff = 0.0f;
    float mThreshold = 0.891f; // ~ -1 dBFS
    float mKneeWidth = 0.109f;
};

} // namespace arbiter
