// Copyright (c) 2026 SniperOfTDM. All rights reserved.
// See LICENSE at the repository root.

#pragma once

#include "../dsp/RtSafety.h"
#include <atomic>
#include <cstddef>
#include <cstdint>
#include <vector>

namespace arbiter {

/**
 * Wait-free single-producer single-consumer (SPSC) circular audio buffer
 * using wrap-safe modular 32-bit read/write positions and a consumer-safe discard marker.
 *
 * Why 32-bit modular indices (`RingIndex = uint32_t`):
 * - `std::atomic<uint32_t>::is_always_lock_free` is guaranteed `true` on EVERY shipped
 *   Android ABI (`arm64-v8a`, `armeabi-v7a`, `x86`, `x86_64`) as well as desktop hosts,
 *   whereas 64-bit atomics may fall back to a hidden libatomic mutex on 32-bit targets.
 * - Power-of-two capacity (`<= 2^24` frames) + unsigned subtraction (`writePos - readPos`)
 *   and signed half-space discard check (`int32_t(discardUpTo - readPos) > 0`) wrap cleanly
 *   across `UINT32_MAX -> 0` with zero discontinuities.
 *
 * Threading contract (TSan-safe):
 * - Producer thread only calls write() and clear() (producer-side discard).
 * - Consumer thread only calls read().
 * - reset() / reconfigure() must only be called while producer & consumer are stopped.
 */
class RingAudioBuffer {
public:
    using RingIndex = uint32_t;
    static_assert(std::atomic<RingIndex>::is_always_lock_free,
                  "RingAudioBuffer atomic index must be lock-free on every shipped ABI");
    static constexpr size_t kMaxCapacityFrames = (1u << 24); // ~349 s @ 48 kHz; keeps signed wrap-safe distance valid

    explicit RingAudioBuffer(size_t capacityFrames);

    size_t write(const float* data, size_t numFrames, int numChannels) ARBITER_NONBLOCKING;
    size_t read(float* data, size_t numFrames, int numChannels) ARBITER_NONBLOCKING;

    // Safe to call from the producer thread concurrently with consumer read() (e.g. during seek).
    void clear() ARBITER_NONBLOCKING;
    // Full index reset when both producer and consumer threads are stopped.
    void reset();
    void reconfigure(size_t capacityFrames);

    // Test-only helper for deterministic UINT32_MAX wraparound verification (stopped state only).
    void setPositionsForTest(RingIndex readPos, RingIndex writePos, RingIndex discardUpTo);

    size_t getAvailableFrames() const;
    size_t getFreeFrames() const;
    size_t getCapacityFrames() const;

private:
    static size_t nextPowerOfTwo(size_t value);

    std::vector<float> mBuffer;
    size_t mCapacityFrames;
    size_t mCapacityMask;
    int mChannels;

    std::atomic<RingIndex> mReadPos{0};     // Written only by consumer (and reset())
    std::atomic<RingIndex> mWritePos{0};    // Written only by producer (and reset())
    std::atomic<RingIndex> mDiscardUpTo{0}; // Written only by producer on clear() (and reset())
};

} // namespace arbiter
