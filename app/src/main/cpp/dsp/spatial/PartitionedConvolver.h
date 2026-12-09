#pragma once

#include "pffft.h"
#include <vector>

namespace arbiter {

class PartitionedConvolver {
public:
    PartitionedConvolver();
    ~PartitionedConvolver();

    void configure(int blockSize, int irLength);
    void setImpulseResponse(const float* ir, int len);
    void process(const float* input, float* output, int numFrames);

private:
    PFFFT_Setup* mPffftSetup = nullptr;
    int mBlockSize = 0;
    int mIrLength = 0;
    int mFftSize = 0;

    float* mTimeDomainIr = nullptr;
    float* mFreqDomainIr = nullptr;
    float* mTimeDomainInput = nullptr;
    float* mFreqDomainInput = nullptr;
    float* mFreqDomainOutput = nullptr;
    float* mTimeDomainOutput = nullptr;
    float* mWorkBuffer = nullptr;

    std::vector<float> mOverlapBuffer;

    void cleanup();
};

} // namespace arbiter
