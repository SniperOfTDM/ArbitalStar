#pragma once

#include <atomic>
#include <cstddef>
#include <vector>

namespace arbiter {

// Lock-free single-producer single-consumer circular audio buffer (interleaved stereo floats).
class RingAudioBuffer {
public:
    explicit RingAudioBuffer(size_t capacityFrames);

    size_t write(const float* data, size_t numFrames, int numChannels);
    size_t read(float* data, size_t numFrames, int numChannels);

    void clear();
    void reconfigure(size_t capacityFrames);
    size_t getAvailableFrames() const;
    size_t getFreeFrames() const;
    size_t getCapacityFrames() const;

private:
    std::vector<float> mBuffer;
    size_t mCapacityFrames;
    int mChannels;

    std::atomic<size_t> mReadIndex{0};
    std::atomic<size_t> mWriteIndex{0};
};

} // namespace arbiter
