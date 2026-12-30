// Copyright (c) 2026 SniperOfTDM. All rights reserved.
// See LICENSE at the repository root.

#pragma once

#include "../AudioProcessorNode.h"
#include "BiquadFilter.h"
#include <atomic>
#include <cstdint>

namespace arbiter {

class EqualizerNode : public AudioProcessorNode {
public:
    static constexpr int kNumBands = 5;

    EqualizerNode();

    void configure(int32_t sampleRate, int32_t channels) override;
    void process(float* buffer, int32_t numFrames, int32_t numChannels) override;
    void resetState() override { resetFilterStates(); }
    bool wantsProcessWhenBypassed() const override { return true; }

    // Lock-free update from JNI thread; coefficients recomputed once at top of next audio callback.
    void setBandGain(int bandIndex, float gainDb);

private:
    void resetFilterStates();

    BiquadFilter mLeftFilters[kNumBands];
    BiquadFilter mRightFilters[kNumBands];
    std::atomic<float> mPendingGains[kNumBands];
    float mCurrentGains[kNumBands] = {0.0f, 0.0f, 0.0f, 0.0f, 0.0f};
    std::atomic<uint32_t> mDirtyMask{0};
    int32_t mSampleRate = 48000;
    float mBypassMix = 1.0f;
    float mSmoothCoeff = 0.0014f;
    float mGainStepAlpha = 0.05f;
    bool mStatesCleared = true;
    bool mInitializedGains = false;
};

} // namespace arbiter
