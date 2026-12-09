#include "EqualizerNode.h"

namespace arbiter {

EqualizerNode::EqualizerNode() {
    for (int i = 0; i < kNumBands; ++i) {
        mPendingGains[i].store(0.0f, std::memory_order_relaxed);
    }
    mDirtyMask.store((1u << kNumBands) - 1, std::memory_order_relaxed);
}

void EqualizerNode::configure(int32_t sampleRate, int32_t channels) {
    (void)channels;
    mSampleRate = sampleRate;
    mDirtyMask.store((1u << kNumBands) - 1, std::memory_order_release);
}

void EqualizerNode::process(float* buffer, int32_t numFrames, int32_t numChannels) {
    uint32_t dirty = mDirtyMask.exchange(0, std::memory_order_acquire);
    if (dirty) {
        static constexpr float kBandFreqs[kNumBands] = {60.0f, 230.0f, 910.0f, 3600.0f, 14000.0f};
        for (int b = 0; b < kNumBands; ++b) {
            if (dirty & (1u << b)) {
                float gain = mPendingGains[b].load(std::memory_order_acquire);
                mLeftFilters[b].setPeakingEQ(static_cast<float>(mSampleRate), kBandFreqs[b], gain, 1.0f);
                mRightFilters[b].setPeakingEQ(static_cast<float>(mSampleRate), kBandFreqs[b], gain, 1.0f);
            }
        }
    }

    if (numChannels == 2) {
        int32_t totalSamples = numFrames * 2;
        for (int32_t i = 0; i < totalSamples; i += 2) {
            float left = buffer[i];
            float right = buffer[i + 1];

            for (int b = 0; b < kNumBands; ++b) {
                left = mLeftFilters[b].process(left);
                right = mRightFilters[b].process(right);
            }

            buffer[i] = left;
            buffer[i + 1] = right;
        }
    }
}

void EqualizerNode::setBandGain(int bandIndex, float gainDb) {
    if (bandIndex < 0 || bandIndex >= kNumBands) return;
    mPendingGains[bandIndex].store(gainDb, std::memory_order_release);
    mDirtyMask.fetch_or(1u << bandIndex, std::memory_order_release);
}

} // namespace arbiter
