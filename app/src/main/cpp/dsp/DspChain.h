// Copyright (c) 2026 SniperOfTDM. All rights reserved.
// See LICENSE at the repository root.

#pragma once

#include "AudioProcessorNode.h"
#include <memory>
#include <vector>

namespace arbiter {

class DspChain {
public:
    void addNode(std::unique_ptr<AudioProcessorNode> node) {
        mNodes.push_back(std::move(node));
    }

    void configureAll(int32_t sampleRate, int32_t channels) {
        for (auto& node : mNodes) {
            node->configure(sampleRate, channels);
        }
    }

    void resetAll() {
        for (auto& node : mNodes) {
            node->resetState();
        }
    }

    void process(float* buffer, int32_t numFrames, int32_t numChannels) {
        for (auto& node : mNodes) {
            if (node->isEnabled() || node->wantsProcessWhenBypassed()) {
                node->process(buffer, numFrames, numChannels);
            }
        }
    }

private:
    std::vector<std::unique_ptr<AudioProcessorNode>> mNodes;
};

} // namespace arbiter
