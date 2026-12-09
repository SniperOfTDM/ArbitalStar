#include "RingAudioBuffer.h"

namespace arbiter {

RingAudioBuffer::RingAudioBuffer(size_t capacityFrames)
    : mCapacityFrames(capacityFrames + 1), mChannels(2) {
    mBuffer.assign(mCapacityFrames * static_cast<size_t>(mChannels), 0.0f);
}

size_t RingAudioBuffer::write(const float* data, size_t numFrames, int numChannels) {
    if (numChannels != mChannels || numFrames == 0) return 0;

    size_t freeSpace = getFreeFrames();
    if (freeSpace == 0) return 0;

    size_t framesToWrite = (numFrames < freeSpace) ? numFrames : freeSpace;
    size_t writeIdx = mWriteIndex.load(std::memory_order_relaxed);

    for (size_t i = 0; i < framesToWrite; ++i) {
        for (int ch = 0; ch < mChannels; ++ch) {
            mBuffer[(writeIdx * mChannels) + ch] = data[(i * mChannels) + ch];
        }
        writeIdx = (writeIdx + 1) % mCapacityFrames;
    }

    mWriteIndex.store(writeIdx, std::memory_order_release);
    return framesToWrite;
}

size_t RingAudioBuffer::read(float* data, size_t numFrames, int numChannels) {
    if (numChannels != mChannels || numFrames == 0) return 0;

    size_t available = getAvailableFrames();
    if (available == 0) return 0;

    size_t framesToRead = (numFrames < available) ? numFrames : available;
    size_t readIdx = mReadIndex.load(std::memory_order_relaxed);

    for (size_t i = 0; i < framesToRead; ++i) {
        for (int ch = 0; ch < mChannels; ++ch) {
            data[(i * mChannels) + ch] = mBuffer[(readIdx * mChannels) + ch];
        }
        readIdx = (readIdx + 1) % mCapacityFrames;
    }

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
