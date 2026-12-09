#pragma once

#include "../AudioProcessorNode.h"
#include <atomic>

namespace arbiter {

class GainNode : public AudioProcessorNode {
public:
    void configure(int32_t sampleRate, int32_t channels) override {
        (void)sampleRate;
        (void)channels;
    }

    void process(float* buffer, int32_t numFrames, int32_t numChannels) override {
        float gain = mVolume.load(std::memory_order_relaxed);
        if (gain == 1.0f) return;

        int32_t totalSamples = numFrames * numChannels;
        for (int32_t i = 0; i < totalSamples; ++i) {
            buffer[i] *= gain;
        }
    }

    void setVolume(float volume) {
        mVolume.store(volume, std::memory_order_relaxed);
    }

private:
    std::atomic<float> mVolume{1.0f};
};

} // namespace arbiter
