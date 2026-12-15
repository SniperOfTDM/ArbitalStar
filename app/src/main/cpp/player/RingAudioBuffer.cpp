#include "RingAudioBuffer.h"
#include <algorithm>
#include <cstring>

namespace arbiter {

RingAudioBuffer::RingAudioBuffer(size_t capacityFrames)
    : mCapacityFrames(capacityFrames + 1), mChannels(2) {
    mBuffer.assign(mCapacityFrames * static_cast<size_t>(mChannels), 0.0f);
}

size_t RingAudioBuffer::write(const float* data, size_t numFrames, int numChannels) {
    if (numChannels != mChannels || numFrames == 0) return 0;

    size_t freeSpace = getFreeFrames();
    if (freeSpace == 0) return 0;

    size_t framesToWrite = std::min(numFrames, freeSpace);
    size_t writeIdx = mWriteIndex.load(std::memory_order_relaxed);
    const size_t ch = static_cast<size_t>(mChannels);

    size_t firstPart = std::min(framesToWrite, mCapacityFrames - writeIdx);
    std::memcpy(
        mBuffer.data() + writeIdx * ch,
        data,
        firstPart * ch * sizeof(float)
    );
    size_t secondPart = framesToWrite - firstPart;
    if (secondPart > 0) {
        std::memcpy(
            mBuffer.data(),
            data + firstPart * ch,
            secondPart * ch * sizeof(float)
        );
    }

    writeIdx = (writeIdx + framesToWrite) % mCapacityFrames;
    mWriteIndex.store(writeIdx, std::memory_order_release);
    return framesToWrite;
}

size_t RingAudioBuffer::read(float* data, size_t numFrames, int numChannels) {
    if (numChannels != mChannels || numFrames == 0) return 0;

    size_t available = getAvailableFrames();
    if (available == 0) return 0;

    size_t framesToRead = std::min(numFrames, available);
    size_t readIdx = mReadIndex.load(std::memory_order_relaxed);
    const size_t ch = static_cast<size_t>(mChannels);

    size_t firstPart = std::min(framesToRead, mCapacityFrames - readIdx);
    std::memcpy(
        data,
        mBuffer.data() + readIdx * ch,
        firstPart * ch * sizeof(float)
    );
    size_t secondPart = framesToRead - firstPart;
    if (secondPart > 0) {
        std::memcpy(
            data + firstPart * ch,
            mBuffer.data(),
            secondPart * ch * sizeof(float)
        );
    }

    readIdx = (readIdx + framesToRead) % mCapacityFrames;
    mReadIndex.store(readIdx, std::memory_order_release);
    return framesToRead;
}

void RingAudioBuffer::clear() {
    mReadIndex.store(0, std::memory_order_release);
    mWriteIndex.store(0, std::memory_order_release);
}

void RingAudioBuffer::reconfigure(size_t capacityFrames) {
    mCapacityFrames = capacityFrames + 1;
    mBuffer.assign(mCapacityFrames * static_cast<size_t>(mChannels), 0.0f);
    clear();
}

size_t RingAudioBuffer::getAvailableFrames() const {
    size_t writeIdx = mWriteIndex.load(std::memory_order_acquire);
    size_t readIdx = mReadIndex.load(std::memory_order_acquire);

    if (writeIdx >= readIdx) {
        return writeIdx - readIdx;
    }
    return mCapacityFrames - readIdx + writeIdx;
}

size_t RingAudioBuffer::getFreeFrames() const {
    // Keep 1 sentinel slot free so writeIdx == readIdx unambiguously means empty.
    return (mCapacityFrames - 1) - getAvailableFrames();
}

size_t RingAudioBuffer::getCapacityFrames() const {
    return mCapacityFrames - 1;
}

} // namespace arbiter
