#include "EqualizerNode.h"
#include <algorithm>
#include <cmath>

namespace arbiter {

EqualizerNode::EqualizerNode() {
    for (int i = 0; i < kNumBands; ++i) {
        mPendingGains[i].store(0.0f, std::memory_order_relaxed);
    }
    mDirtyMask.store((1u << kNumBands) - 1, std::memory_order_relaxed);
}

void EqualizerNode::resetFilterStates() {
    for (int b = 0; b < kNumBands; ++b) {
        mLeftFilters[b].reset();
        mRightFilters[b].reset();
    }
    mStatesCleared = true;
}

void EqualizerNode::configure(int32_t sampleRate, int32_t channels) {
    (void)channels;
    mSampleRate = std::max(8000, sampleRate);
    mSmoothCoeff = 1.0f - std::exp(-1.0f / (0.015f * static_cast<float>(mSampleRate)));
    mBypassMix = isEnabled() ? 1.0f : 0.0f;
    resetFilterStates();
    mDirtyMask.store((1u << kNumBands) - 1, std::memory_order_release);
}

void EqualizerNode::process(float* buffer, int32_t numFrames, int32_t numChannels) {
    const bool enabled = isEnabled();
    const float targetMix = enabled ? 1.0f : 0.0f;

    if (!enabled && mBypassMix < 1e-4f) {
        mBypassMix = 0.0f;
        if (!mStatesCleared) {
            resetFilterStates();
        }
        return;
    }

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
        mStatesCleared = false;
        const bool steadyFull = enabled && (mBypassMix > 0.9999f);
        if (steadyFull) {
            mBypassMix = 1.0f;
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
        } else {
            const float coeff = mSmoothCoeff;
            for (int32_t f = 0; f < numFrames; ++f) {
                mBypassMix += coeff * (targetMix - mBypassMix);
                const float dryL = buffer[f * 2];
                const float dryR = buffer[f * 2 + 1];
                float wetL = dryL;
                float wetR = dryR;
                for (int b = 0; b < kNumBands; ++b) {
                    wetL = mLeftFilters[b].process(wetL);
                    wetR = mRightFilters[b].process(wetR);
                }
                buffer[f * 2]     = dryL + mBypassMix * (wetL - dryL);
                buffer[f * 2 + 1] = dryR + mBypassMix * (wetR - dryR);
            }
        }
    }
}

void EqualizerNode::setBandGain(int bandIndex, float gainDb) {
    if (bandIndex < 0 || bandIndex >= kNumBands) return;
    mPendingGains[bandIndex].store(gainDb, std::memory_order_release);
    mDirtyMask.fetch_or(1u << bandIndex, std::memory_order_release);
}

} // namespace arbiter
