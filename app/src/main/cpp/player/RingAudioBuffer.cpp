// Copyright (c) 2026 SniperOfTDM. All rights reserved.
// See LICENSE at the repository root.

#include "RingAudioBuffer.h"
#include <algorithm>
#include <cstring>

namespace arbiter {

size_t RingAudioBuffer::nextPowerOfTwo(size_t value) {
    size_t p = 1;
    size_t target = std::max<size_t>(1, value);
    while (p < target && p <= (SIZE_MAX >> 1)) {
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

size_t RingAudioBuffer::write(const float* data, size_t numFrames, int numChannels) {
    if (numChannels != mChannels || numFrames == 0) return 0;

    const uint64_t writePos = mWritePos.load(std::memory_order_relaxed);
    const uint64_t readPos = mReadPos.load(std::memory_order_acquire);
    const uint64_t used = (writePos > readPos) ? (writePos - readPos) : 0;
    const uint64_t freeSpace = (used < mCapacityFrames) ? (mCapacityFrames - used) : 0;
    if (freeSpace == 0) return 0;

    const size_t framesToWrite = static_cast<size_t>(std::min<uint64_t>(numFrames, freeSpace));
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

    mWritePos.store(writePos + framesToWrite, std::memory_order_release);
    return framesToWrite;
}

size_t RingAudioBuffer::read(float* data, size_t numFrames, int numChannels) {
    if (numChannels != mChannels || numFrames == 0) return 0;

    uint64_t readPos = mReadPos.load(std::memory_order_relaxed);
    const uint64_t discardUpTo = mDiscardUpTo.load(std::memory_order_acquire);
    if (readPos < discardUpTo) {
        // Fast-forward cleanly past pre-seek discarded audio without any SPSC race
        readPos = discardUpTo;
        mReadPos.store(readPos, std::memory_order_release);
    }

    const uint64_t writePos = mWritePos.load(std::memory_order_acquire);
    const uint64_t available = (writePos > readPos) ? (writePos - readPos) : 0;
    if (available == 0) return 0;

    const size_t framesToRead = static_cast<size_t>(std::min<uint64_t>(numFrames, available));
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

    mReadPos.store(readPos + framesToRead, std::memory_order_release);
    return framesToRead;
}

void RingAudioBuffer::clear() {
    // Producer-only atomic discard mark: consumer advances mReadPos on its next read()
    const uint64_t writePos = mWritePos.load(std::memory_order_relaxed);
    mDiscardUpTo.store(writePos, std::memory_order_release);
}

void RingAudioBuffer::reset() {
    mReadPos.store(0, std::memory_order_release);
    mWritePos.store(0, std::memory_order_release);
    mDiscardUpTo.store(0, std::memory_order_release);
}

void RingAudioBuffer::reconfigure(size_t capacityFrames) {
    mCapacityFrames = nextPowerOfTwo(capacityFrames);
    mCapacityMask = mCapacityFrames - 1;
    mBuffer.assign(mCapacityFrames * static_cast<size_t>(mChannels), 0.0f);
    reset();
}

size_t RingAudioBuffer::getAvailableFrames() const {
    const uint64_t writePos = mWritePos.load(std::memory_order_acquire);
    const uint64_t readPos = std::max(
        mReadPos.load(std::memory_order_acquire),
        mDiscardUpTo.load(std::memory_order_acquire)
    );
    return (writePos > readPos) ? static_cast<size_t>(writePos - readPos) : 0;
}

size_t RingAudioBuffer::getFreeFrames() const {
    const uint64_t writePos = mWritePos.load(std::memory_order_acquire);
    const uint64_t readPos = mReadPos.load(std::memory_order_acquire);
    const uint64_t used = (writePos > readPos) ? (writePos - readPos) : 0;
    return (used < mCapacityFrames) ? static_cast<size_t>(mCapacityFrames - used) : 0;
}

size_t RingAudioBuffer::getCapacityFrames() const {
    return mCapacityFrames;
}

} // namespace arbiter
