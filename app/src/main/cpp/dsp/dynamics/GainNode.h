// Copyright (c) 2026 SniperOfTDM. All rights reserved.
// See LICENSE at the repository root.

#pragma once

#include "../AudioProcessorNode.h"
#include <algorithm>
#include <atomic>
#include <cmath>

namespace arbiter {

class GainNode : public AudioProcessorNode {
public:
    void configure(int32_t sampleRate, int32_t channels) override {
        (void)channels;
        float sr = static_cast<float>(std::max(8000, sampleRate));
        mSmoothCoeff = 1.0f - std::exp(-1.0f / (0.015f * sr));
    }

    void process(float* buffer, int32_t numFrames, int32_t numChannels) override {
        const float vol = std::clamp(mVolume.load(std::memory_order_relaxed), 0.0f, 2.0f);
        const float bal = std::clamp(mBalance.load(std::memory_order_relaxed), -1.0f, 1.0f);

        const float targetL = vol * (bal > 0.0f ? (1.0f - bal) : 1.0f);
        const float targetR = vol * (bal < 0.0f ? (1.0f + bal) : 1.0f);

        if (std::fabs(mCurrentL - targetL) < 1e-5f &&
            std::fabs(mCurrentR - targetR) < 1e-5f &&
            std::fabs(targetL - 1.0f) < 1e-5f &&
            std::fabs(targetR - 1.0f) < 1e-5f) {
            return;
        }

        const float coeff = mSmoothCoeff;
        if (numChannels == 2) {
            for (int32_t i = 0; i < numFrames; ++i) {
                mCurrentL += coeff * (targetL - mCurrentL);
                mCurrentR += coeff * (targetR - mCurrentR);
                buffer[i * 2] *= mCurrentL;
                buffer[i * 2 + 1] *= mCurrentR;
            }
        } else {
            for (int32_t i = 0; i < numFrames; ++i) {
                mCurrentL += coeff * (targetL - mCurrentL);
                for (int32_t ch = 0; ch < numChannels; ++ch) {
                    buffer[i * numChannels + ch] *= mCurrentL;
                }
            }
        }
    }

    void setVolume(float volume) {
        mVolume.store(std::clamp(volume, 0.0f, 2.0f), std::memory_order_relaxed);
    }

    // -1.0 = full left, 0.0 = center, +1.0 = full right
    void setBalance(float balance) {
        mBalance.store(std::clamp(balance, -1.0f, 1.0f), std::memory_order_relaxed);
    }

private:
    std::atomic<float> mVolume{1.0f};
    std::atomic<float> mBalance{0.0f};
    float mCurrentL = 1.0f;
    float mCurrentR = 1.0f;
    float mSmoothCoeff = 0.0014f;
};

} // namespace arbiter
