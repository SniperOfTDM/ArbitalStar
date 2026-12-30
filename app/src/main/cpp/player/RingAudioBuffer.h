// Copyright (c) 2026 SniperOfTDM. All rights reserved.
// See LICENSE at the repository root.

#pragma once

#include <atomic>
#include <cstddef>
#include <cstdint>
#include <vector>

namespace arbiter {

/**
 * Wait-free single-producer single-consumer (SPSC) circular audio buffer
 * using monotonic 64-bit read/write positions and a consumer-safe discard marker.
 *
 * Threading contract (TSan-safe):
 * - Producer thread only calls write() and clear() (producer-side discard).
 * - Consumer thread only calls read().
 * - reset() / reconfigure() must only be called while producer & consumer are stopped.
 */
class RingAudioBuffer {
public:
    explicit RingAudioBuffer(size_t capacityFrames);

    size_t write(const float* data, size_t numFrames, int numChannels);
    size_t read(float* data, size_t numFrames, int numChannels);

    // Safe to call from the producer thread concurrently with consumer read() (e.g. during seek).
    void clear();
    // Full index reset when both producer and consumer threads are stopped.
    void reset();
    void reconfigure(size_t capacityFrames);

    size_t getAvailableFrames() const;
    size_t getFreeFrames() const;
    size_t getCapacityFrames() const;

private:
    static size_t nextPowerOfTwo(size_t value);

    std::vector<float> mBuffer;
    size_t mCapacityFrames;
    size_t mCapacityMask;
    int mChannels;

    std::atomic<uint64_t> mReadPos{0};     // Written only by consumer (and reset())
    std::atomic<uint64_t> mWritePos{0};    // Written only by producer (and reset())
    std::atomic<uint64_t> mDiscardUpTo{0}; // Written only by producer on clear() (and reset())
};

} // namespace arbiter
