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

    void setEnabled(bool enabled) { mEnabled.store(enabled, std::memory_order_relaxed); }
    bool isEnabled() const { return mEnabled.load(std::memory_order_relaxed); }

protected:
    std::atomic<bool> mEnabled{true};
};

} // namespace arbiter
