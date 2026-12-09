#include "PartitionedConvolver.h"
#include <algorithm>
#include <cstring>

namespace arbiter {

namespace {
int nextValidPffftSize(int minSize) {
    int n = 32;
    while (n < minSize) {
        n *= 2;
    }
    return n;
}
} // namespace

PartitionedConvolver::PartitionedConvolver() = default;

PartitionedConvolver::~PartitionedConvolver() {
    cleanup();
}

void PartitionedConvolver::cleanup() {
    if (mPffftSetup) pffft_destroy_setup(mPffftSetup);
    if (mTimeDomainIr) pffft_aligned_free(mTimeDomainIr);
    if (mFreqDomainIr) pffft_aligned_free(mFreqDomainIr);
    if (mTimeDomainInput) pffft_aligned_free(mTimeDomainInput);
    if (mFreqDomainInput) pffft_aligned_free(mFreqDomainInput);
    if (mFreqDomainOutput) pffft_aligned_free(mFreqDomainOutput);
    if (mTimeDomainOutput) pffft_aligned_free(mTimeDomainOutput);
    if (mWorkBuffer) pffft_aligned_free(mWorkBuffer);

    mPffftSetup = nullptr;
    mTimeDomainIr = nullptr;
    mFreqDomainIr = nullptr;
    mTimeDomainInput = nullptr;
    mFreqDomainInput = nullptr;
    mFreqDomainOutput = nullptr;
    mTimeDomainOutput = nullptr;
    mWorkBuffer = nullptr;
}

void PartitionedConvolver::configure(int blockSize, int irLength) {
    cleanup();
    mBlockSize = blockSize;
    mIrLength = irLength;
    mFftSize = nextValidPffftSize(blockSize + irLength - 1);

    mPffftSetup = pffft_new_setup(mFftSize, PFFFT_REAL);

    size_t bytes = static_cast<size_t>(mFftSize) * sizeof(float);
    mTimeDomainIr = static_cast<float*>(pffft_aligned_malloc(bytes));
    mFreqDomainIr = static_cast<float*>(pffft_aligned_malloc(bytes));
    mTimeDomainInput = static_cast<float*>(pffft_aligned_malloc(bytes));
    mFreqDomainInput = static_cast<float*>(pffft_aligned_malloc(bytes));
    mFreqDomainOutput = static_cast<float*>(pffft_aligned_malloc(bytes));
    mTimeDomainOutput = static_cast<float*>(pffft_aligned_malloc(bytes));
    mWorkBuffer = static_cast<float*>(pffft_aligned_malloc(bytes));

    std::memset(mTimeDomainIr, 0, bytes);
    std::memset(mFreqDomainIr, 0, bytes);
    std::memset(mTimeDomainInput, 0, bytes);
    std::memset(mFreqDomainInput, 0, bytes);
    std::memset(mFreqDomainOutput, 0, bytes);
    std::memset(mTimeDomainOutput, 0, bytes);

    mOverlapBuffer.assign(static_cast<size_t>(mFftSize), 0.0f);
}

void PartitionedConvolver::setImpulseResponse(const float* ir, int len) {
    if (!mPffftSetup) return;

    int copyLen = std::min(len, mFftSize);
    std::memcpy(mTimeDomainIr, ir, static_cast<size_t>(copyLen) * sizeof(float));
    if (copyLen < mFftSize) {
        std::memset(mTimeDomainIr + copyLen, 0, static_cast<size_t>(mFftSize - copyLen) * sizeof(float));
    }

    pffft_transform(mPffftSetup, mTimeDomainIr, mFreqDomainIr, mWorkBuffer, PFFFT_FORWARD);
}

void PartitionedConvolver::process(const float* input, float* output, int numFrames) {
    if (!mPffftSetup || numFrames <= 0 || numFrames > mBlockSize) return;

    std::memcpy(mTimeDomainInput, input, static_cast<size_t>(numFrames) * sizeof(float));
    std::memset(mTimeDomainInput + numFrames, 0, static_cast<size_t>(mFftSize - numFrames) * sizeof(float));

    pffft_transform(mPffftSetup, mTimeDomainInput, mFreqDomainInput, mWorkBuffer, PFFFT_FORWARD);

    std::memset(mFreqDomainOutput, 0, static_cast<size_t>(mFftSize) * sizeof(float));
    pffft_zconvolve_accumulate(mPffftSetup, mFreqDomainInput, mFreqDomainIr, mFreqDomainOutput, 1.0f);

    pffft_transform(mPffftSetup, mFreqDomainOutput, mTimeDomainOutput, mWorkBuffer, PFFFT_BACKWARD);

    float scale = 1.0f / static_cast<float>(mFftSize);

    for (int i = 0; i < numFrames; ++i) {
        output[i] = (mTimeDomainOutput[i] * scale) + mOverlapBuffer[i];
    }

    int remainingOverlap = mFftSize - numFrames;
    for (int i = 0; i < remainingOverlap; ++i) {
        mOverlapBuffer[i] = mOverlapBuffer[i + numFrames] + (mTimeDomainOutput[i + numFrames] * scale);
    }
    for (int i = remainingOverlap; i < mFftSize; ++i) {
        mOverlapBuffer[i] = 0.0f;
    }
}

} // namespace arbiter
