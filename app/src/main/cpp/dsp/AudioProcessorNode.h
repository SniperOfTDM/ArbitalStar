// Copyright (c) 2026 SniperOfTDM. All rights reserved.
// See LICENSE at the repository root.

#pragma once

#include <atomic>
#include <cstdint>

namespace arbiter {

class AudioProcessorNode {
public:
    virtual ~AudioProcessorNode() = default;

    // Processes an interleaved float buffer in-place on the audio thread.
    // Must be real-time safe: no allocation, no locks, no blocking calls.
    virtual void process(float* buffer, int32_t numFrames, int32_t numChannels) = 0;

    virtual void configure(int32_t sampleRate, int32_t channels) = 0;

    // Clears delay lines, convolution history, and IIR states on seek or track change.
    virtual void resetState() {}

    void setEnabled(bool enabled) { mEnabled.store(enabled, std::memory_order_relaxed); }
    bool isEnabled() const { return mEnabled.load(std::memory_order_relaxed); }

    // Nodes that perform click-free bypass crossfades can override this so DspChain
    // still lets them finish their fade-out after setEnabled(false).
    virtual bool wantsProcessWhenBypassed() const { return false; }

protected:
    std::atomic<bool> mEnabled{true};
};

} // namespace arbiter
