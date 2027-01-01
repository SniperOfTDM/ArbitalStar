// Copyright (c) 2026 SniperOfTDM. All rights reserved.
// See LICENSE at the repository root.

#include "RingAudioBuffer.h"
#include <algorithm>
#include <cstring>

namespace arbiter {

namespace {
inline bool isAheadOf(RingAudioBuffer::RingIndex a, RingAudioBuffer::RingIndex b) noexcept {
    return static_cast<int32_t>(a - b) > 0;
}
} // namespace

size_t RingAudioBuffer::nextPowerOfTwo(size_t value) {
    const size_t clamped = std::clamp<size_t>(value, 1, kMaxCapacityFrames);
    size_t p = 1;
    while (p < clamped && p < kMaxCapacityFrames) {
        p <<= 1;
    }
    return p;
}

RingAudioBuffer::RingAudioBuffer(size_t capacityFrames)
    : mCapacityFrames(nextPowerOfTwo(capacityFrames)),
      mCapacityMask(mCapacityFrames - 1),
      mChannels(2) {
    mBuffer.assign(mCapacityFrames * static_cast<size_t>(mChannels), 0.0f);
}

size_t RingAudioBuffer::write(const float* data, size_t numFrames, int numChannels) ARBITER_NONBLOCKING {
    if (numChannels != mChannels || numFrames == 0 || data == nullptr) return 0;

    const RingIndex writePos = mWritePos.load(std::memory_order_relaxed);
    const RingIndex readPos = mReadPos.load(std::memory_order_acquire);
    const RingIndex used = static_cast<RingIndex>(writePos - readPos);
    const size_t freeSpace = (static_cast<size_t>(used) < mCapacityFrames)
        ? (mCapacityFrames - static_cast<size_t>(used))
        : 0;
    if (freeSpace == 0) return 0;

    const size_t framesToWrite = std::min(numFrames, freeSpace);
    const size_t writeIdx = static_cast<size_t>(writePos) & mCapacityMask;
    const size_t ch = static_cast<size_t>(mChannels);

    const size_t firstPart = std::min(framesToWrite, mCapacityFrames - writeIdx);
    std::memcpy(
        mBuffer.data() + writeIdx * ch,
        data,
        firstPart * ch * sizeof(float)
    );
    const size_t secondPart = framesToWrite - firstPart;
    if (secondPart > 0) {
        std::memcpy(
            mBuffer.data(),
            data + firstPart * ch,
            secondPart * ch * sizeof(float)
        );
    }

    mWritePos.store(static_cast<RingIndex>(writePos + static_cast<RingIndex>(framesToWrite)), std::memory_order_release);
    return framesToWrite;
}

size_t RingAudioBuffer::read(float* data, size_t numFrames, int numChannels) ARBITER_NONBLOCKING {
    if (numChannels != mChannels || numFrames == 0 || data == nullptr) return 0;

    RingIndex readPos = mReadPos.load(std::memory_order_relaxed);
    const RingIndex discardUpTo = mDiscardUpTo.load(std::memory_order_acquire);
    if (isAheadOf(discardUpTo, readPos)) {
        // Wrap-safe fast-forward cleanly past pre-seek discarded audio without any SPSC race
        readPos = discardUpTo;
        mReadPos.store(readPos, std::memory_order_release);
    }

    const RingIndex writePos = mWritePos.load(std::memory_order_acquire);
    const RingIndex available = static_cast<RingIndex>(writePos - readPos);
    if (available == 0 || static_cast<size_t>(available) > mCapacityFrames) return 0;

    const size_t framesToRead = std::min(numFrames, static_cast<size_t>(available));
    const size_t readIdx = static_cast<size_t>(readPos) & mCapacityMask;
    const size_t ch = static_cast<size_t>(mChannels);

    const size_t firstPart = std::min(framesToRead, mCapacityFrames - readIdx);
    std::memcpy(
        data,
        mBuffer.data() + readIdx * ch,
        firstPart * ch * sizeof(float)
    );
    const size_t secondPart = framesToRead - firstPart;
    if (secondPart > 0) {
        std::memcpy(
            data + firstPart * ch,
            mBuffer.data(),
            secondPart * ch * sizeof(float)
        );
    }

    mReadPos.store(static_cast<RingIndex>(readPos + static_cast<RingIndex>(framesToRead)), std::memory_order_release);
    return framesToRead;
}

void RingAudioBuffer::clear() ARBITER_NONBLOCKING {
    // Producer-only atomic discard mark: consumer advances mReadPos on its next read()
    const RingIndex writePos = mWritePos.load(std::memory_order_relaxed);
    mDiscardUpTo.store(writePos, std::memory_order_release);
}

void RingAudioBuffer::reset() {
    mReadPos.store(0, std::memory_order_release);
    mWritePos.store(0, std::memory_order_release);
    mDiscardUpTo.store(0, std::memory_order_release);
}

void RingAudioBuffer::setPositionsForTest(RingIndex readPos, RingIndex writePos, RingIndex discardUpTo) {
    mReadPos.store(readPos, std::memory_order_release);
    mWritePos.store(writePos, std::memory_order_release);
    mDiscardUpTo.store(discardUpTo, std::memory_order_release);
}

void RingAudioBuffer::reconfigure(size_t capacityFrames) {
    mCapacityFrames = nextPowerOfTwo(capacityFrames);
    mCapacityMask = mCapacityFrames - 1;
    mBuffer.assign(mCapacityFrames * static_cast<size_t>(mChannels), 0.0f);
    reset();
}

size_t RingAudioBuffer::getAvailableFrames() const {
    const RingIndex writePos = mWritePos.load(std::memory_order_acquire);
    RingIndex readPos = mReadPos.load(std::memory_order_acquire);
    const RingIndex discardUpTo = mDiscardUpTo.load(std::memory_order_acquire);
    if (isAheadOf(discardUpTo, readPos)) {
        readPos = discardUpTo;
    }
    const RingIndex diff = static_cast<RingIndex>(writePos - readPos);
    return (static_cast<size_t>(diff) <= mCapacityFrames) ? static_cast<size_t>(diff) : 0;
}

size_t RingAudioBuffer::getFreeFrames() const {
    const RingIndex writePos = mWritePos.load(std::memory_order_acquire);
    const RingIndex readPos = mReadPos.load(std::memory_order_acquire);
    const RingIndex used = static_cast<RingIndex>(writePos - readPos);
    return (static_cast<size_t>(used) < mCapacityFrames) ? (mCapacityFrames - static_cast<size_t>(used)) : 0;
}

size_t RingAudioBuffer::getCapacityFrames() const {
    return mCapacityFrames;
}

} // namespace arbiter
