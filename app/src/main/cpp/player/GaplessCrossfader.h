// Copyright (c) 2026 SniperOfTDM. All rights reserved.
// See LICENSE at the repository root.

#pragma once

#include "RingAudioBuffer.h"
#include <algorithm>
#include <array>
#include <atomic>
#include <cmath>
#include <cstdint>
#include <vector>

namespace arbiter {

/**
 * Sample-Accurate Gapless Transition & Configurable Crossfader (Wave Q7 Stage 5.1):
 * - Crossfade duration: 0 .. 200 ms (default 5 ms).
 * - At 0 ms: pure sample-accurate gapless transition (zero dropped samples, zero repeated
 *   samples, zero phase discontinuity across arbitrary track boundaries).
 * - At > 0 ms: smooth raised-cosine sample-level crossfade mixing the outgoing track tail
 *   with the incoming track head (zero audio-thread trig, zero heap allocs).
 */
class GaplessCrossfader {
public:
    static constexpr int kMaxFadeFrames = 9600; // 200 ms @ 48 kHz

    GaplessCrossfader() {
        configure(48000);
    }

    void configure(int sampleRate) {
        mSampleRate = std::clamp(sampleRate, 8000, 192000);
        rebuildRamp(mCrossfadeMs.load(std::memory_order_relaxed));
        reset();
    }

    void reset() {
        mFadeActive = false;
        mFadePos = 0;
        mFadeTotal = 0;
    }

    void setCrossfadeMs(float ms) {
        if (!std::isfinite(ms)) return;
        const float clamped = std::clamp(ms, 0.0f, 200.0f);
        mCrossfadeMs.store(clamped, std::memory_order_relaxed);
        rebuildRamp(clamped);
    }

    float getCrossfadeMs() const {
        return mCrossfadeMs.load(std::memory_order_relaxed);
    }

    int getCrossfadeFrames() const {
        return mConfiguredFadeFrames.load(std::memory_order_relaxed);
    }

    bool isFading() const { return mFadeActive; }

    /**
     * Captures up to `fadeFrames` remaining stereo frames from outgoing track ring buffer
     * and arms a sample-level crossfade into the incoming track.
     * Returns true if crossfade was armed (caller should flip immediately to incoming track).
     */
    bool armCrossfadeFromTail(RingAudioBuffer* outgoingBuf) {
        const int targetFrames = mConfiguredFadeFrames.load(std::memory_order_relaxed);
        if (targetFrames <= 0 || !outgoingBuf) {
            mFadeActive = false;
            return false;
        }
        const size_t avail = outgoingBuf->getAvailableFrames();
        if (avail == 0 || avail > static_cast<size_t>(targetFrames)) {
            return false;
        }
        const size_t toRead = std::min(avail, static_cast<size_t>(kMaxFadeFrames));
        const size_t got = outgoingBuf->read(mTailBuf.data(), toRead, 2);
        if (got == 0) {
            mFadeActive = false;
            return false;
        }
        mFadeTotal = static_cast<int>(got);
        mFadePos = 0;
        mFadeActive = true;
        return true;
    }

    // Mixes captured outgoing tail into the freshly read incoming stereo block (zero allocs, zero trig)
    void applyToIncomingStereo(float* incomingStereo, int numFrames) {
        if (!mFadeActive || !incomingStereo || numFrames <= 0) return;
        const int total = mFadeTotal;
        const int rampLen = std::max(1, mRampLen.load(std::memory_order_acquire));
        for (int i = 0; i < numFrames && mFadePos < total; ++i) {
            // Map mFadePos / total onto precomputed raised-cosine LUT
            const int lutIdx = std::min(
                rampLen - 1,
                static_cast<int>((static_cast<int64_t>(mFadePos) * rampLen) / std::max(1, total))
            );
            const float wIn = mFadeRamp[static_cast<size_t>(lutIdx)];
            const float wOut = 1.0f - wIn;
            const size_t tailOff = static_cast<size_t>(mFadePos) * 2;
            const size_t dstOff = static_cast<size_t>(i) * 2;
            incomingStereo[dstOff] = mTailBuf[tailOff] * wOut + incomingStereo[dstOff] * wIn;
            incomingStereo[dstOff + 1] = mTailBuf[tailOff + 1] * wOut + incomingStereo[dstOff + 1] * wIn;
            ++mFadePos;
        }
        if (mFadePos >= total) {
            mFadeActive = false;
        }
    }

    /**
     * Deterministic multi-track renderer for host verification:
     * Stitches an arbitrary sequence of stereo interleaved tracks using the exact same
     * sample-accurate 0 ms gapless or > 0 ms raised-cosine crossfade logic.
     */
    void renderTrackSequence(const std::vector<std::vector<float>>& tracksStereo,
                             std::vector<float>& outStereo) {
        outStereo.clear();
        if (tracksStereo.empty()) return;
        const int fadeFrames = getCrossfadeFrames();

        for (size_t t = 0; t < tracksStereo.size(); ++t) {
            const auto& tr = tracksStereo[t];
            const int nFrames = static_cast<int>(tr.size() / 2);
            if (nFrames <= 0) continue;

            if (outStereo.empty() || fadeFrames <= 0) {
                // Pure sample-accurate gapless append (zero phase jump, zero dropped/repeated samples)
                outStereo.insert(outStereo.end(), tr.begin(), tr.end());
            } else {
                const int outFrames = static_cast<int>(outStereo.size() / 2);
                const int overlap = std::min({fadeFrames, outFrames, nFrames});
                const int baseFrame = outFrames - overlap;
                const int rampLen = std::max(1, mRampLen.load(std::memory_order_acquire));
                for (int i = 0; i < overlap; ++i) {
                    const int lutIdx = std::min(
                        rampLen - 1,
                        static_cast<int>((static_cast<int64_t>(i) * rampLen) / std::max(1, overlap))
                    );
                    const float wIn = mFadeRamp[static_cast<size_t>(lutIdx)];
                    const float wOut = 1.0f - wIn;
                    const size_t oIdx = static_cast<size_t>(baseFrame + i) * 2;
                    const size_t nIdx = static_cast<size_t>(i) * 2;
                    outStereo[oIdx] = outStereo[oIdx] * wOut + tr[nIdx] * wIn;
                    outStereo[oIdx + 1] = outStereo[oIdx + 1] * wOut + tr[nIdx + 1] * wIn;
                }
                if (nFrames > overlap) {
                    outStereo.insert(outStereo.end(),
                                     tr.begin() + static_cast<ptrdiff_t>(overlap) * 2,
                                     tr.end());
                }
            }
        }
    }

private:
    void rebuildRamp(float ms) {
        const int frames = std::clamp(
            static_cast<int>(std::lround((ms * 0.001f) * static_cast<float>(mSampleRate))),
            0,
            kMaxFadeFrames
        );
        mConfiguredFadeFrames.store(frames, std::memory_order_relaxed);
        const int len = std::max(1, frames);
        constexpr double kPi = 3.14159265358979323846;
        for (int i = 0; i < len; ++i) {
            const double t = static_cast<double>(i + 1) / static_cast<double>(len + 1);
            mFadeRamp[static_cast<size_t>(i)] = static_cast<float>(0.5 - 0.5 * std::cos(t * kPi));
        }
        mRampLen.store(len, std::memory_order_release);
    }

    int mSampleRate = 48000;
    std::atomic<float> mCrossfadeMs{5.0f}; // Default 5 ms (0 ms = pure gapless)
    std::atomic<int> mConfiguredFadeFrames{240};
    std::atomic<int> mRampLen{240};
    std::array<float, kMaxFadeFrames> mFadeRamp{};
    std::array<float, kMaxFadeFrames * 2> mTailBuf{};
    bool mFadeActive = false;
    int mFadePos = 0;
    int mFadeTotal = 0;
};

} // namespace arbiter
