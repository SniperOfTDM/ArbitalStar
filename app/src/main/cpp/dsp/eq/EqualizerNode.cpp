// Copyright (c) 2026 SniperOfTDM. All rights reserved.
// See LICENSE at the repository root.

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
    // ~16 ms gain smoothing time constant evaluated per 32-frame sub-block (zero zipper noise on rapid preset swaps)
    mGainStepAlpha = 1.0f - std::exp(-32.0f / (0.016f * static_cast<float>(mSampleRate)));
    mBypassMix = isEnabled() ? 1.0f : 0.0f;
    resetFilterStates();
    mInitializedGains = false;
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

    if (numChannels != 2 || numFrames <= 0) return;

    static constexpr float kBandFreqs[kNumBands] = {60.0f, 230.0f, 910.0f, 3600.0f, 14000.0f};
    uint32_t dirty = mDirtyMask.exchange(0, std::memory_order_acquire);

    float targetGains[kNumBands];
    bool anySlewing = (dirty != 0);
    for (int b = 0; b < kNumBands; ++b) {
        float g = mPendingGains[b].load(std::memory_order_acquire);
        targetGains[b] = std::isfinite(g) ? std::clamp(g, -15.0f, 15.0f) : 0.0f;
        if (!mInitializedGains) {
            mCurrentGains[b] = targetGains[b];
            mLeftFilters[b].setPeakingEQ(static_cast<float>(mSampleRate), kBandFreqs[b], mCurrentGains[b], 1.0f);
            mRightFilters[b].setPeakingEQ(static_cast<float>(mSampleRate), kBandFreqs[b], mCurrentGains[b], 1.0f);
        } else if (std::fabs(targetGains[b] - mCurrentGains[b]) > 0.005f) {
            anySlewing = true;
        }
    }
    if (!mInitializedGains) {
        mInitializedGains = true;
        anySlewing = false;
    }

    mStatesCleared = false;
    constexpr int32_t kSlewBlock = 32;
    int32_t offset = 0;
    while (offset < numFrames) {
        int32_t chunk = anySlewing ? std::min(kSlewBlock, numFrames - offset) : (numFrames - offset);
        if (anySlewing) {
            bool stillSlewing = false;
            for (int b = 0; b < kNumBands; ++b) {
                float diff = targetGains[b] - mCurrentGains[b];
                if (std::fabs(diff) > 0.005f) {
                    mCurrentGains[b] += mGainStepAlpha * diff;
                    if (std::fabs(targetGains[b] - mCurrentGains[b]) <= 0.005f) {
                        mCurrentGains[b] = targetGains[b];
                    } else {
                        stillSlewing = true;
                    }
                    mLeftFilters[b].setPeakingEQ(static_cast<float>(mSampleRate), kBandFreqs[b], mCurrentGains[b], 1.0f);
                    mRightFilters[b].setPeakingEQ(static_cast<float>(mSampleRate), kBandFreqs[b], mCurrentGains[b], 1.0f);
                } else if (dirty & (1u << b)) {
                    mCurrentGains[b] = targetGains[b];
                    mLeftFilters[b].setPeakingEQ(static_cast<float>(mSampleRate), kBandFreqs[b], mCurrentGains[b], 1.0f);
                    mRightFilters[b].setPeakingEQ(static_cast<float>(mSampleRate), kBandFreqs[b], mCurrentGains[b], 1.0f);
                }
            }
            dirty = 0;
            anySlewing = stillSlewing;
        }

        float* sub = buffer + offset * 2;
        const bool steadyFull = enabled && (mBypassMix > 0.9999f);
        if (steadyFull) {
            mBypassMix = 1.0f;
            int32_t totalSamples = chunk * 2;
            for (int32_t i = 0; i < totalSamples; i += 2) {
                float left = sub[i];
                float right = sub[i + 1];

                for (int b = 0; b < kNumBands; ++b) {
                    left = mLeftFilters[b].process(left);
                    right = mRightFilters[b].process(right);
                }

                sub[i] = left;
                sub[i + 1] = right;
            }
        } else {
            const float coeff = mSmoothCoeff;
            for (int32_t f = 0; f < chunk; ++f) {
                mBypassMix += coeff * (targetMix - mBypassMix);
                const float dryL = sub[f * 2];
                const float dryR = sub[f * 2 + 1];
                float wetL = dryL;
                float wetR = dryR;
                for (int b = 0; b < kNumBands; ++b) {
                    wetL = mLeftFilters[b].process(wetL);
                    wetR = mRightFilters[b].process(wetR);
                }
                sub[f * 2]     = dryL + mBypassMix * (wetL - dryL);
                sub[f * 2 + 1] = dryR + mBypassMix * (wetR - dryR);
            }
        }
        offset += chunk;
    }
}

void EqualizerNode::setBandGain(int bandIndex, float gainDb) {
    if (bandIndex < 0 || bandIndex >= kNumBands) return;
    float safe = std::isfinite(gainDb) ? std::clamp(gainDb, -15.0f, 15.0f) : 0.0f;
    mPendingGains[bandIndex].store(safe, std::memory_order_release);
    mDirtyMask.fetch_or(1u << bandIndex, std::memory_order_release);
}

} // namespace arbiter
