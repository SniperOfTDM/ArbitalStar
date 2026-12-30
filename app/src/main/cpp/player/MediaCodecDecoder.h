// Copyright (c) 2026 SniperOfTDM. All rights reserved.
// See LICENSE at the repository root.

#pragma once

#include "../dsp/WsolaTimeStretcher.h"
#include "AudioResampler.h"
#include "RingAudioBuffer.h"
#include <atomic>
#include <cstdint>
#include <media/NdkMediaCodec.h>
#include <media/NdkMediaExtractor.h>
#include <media/NdkMediaFormat.h>
#include <thread>

namespace arbiter {

class MediaCodecDecoder {
public:
    MediaCodecDecoder(int fd, int64_t offset, int64_t length, RingAudioBuffer* outputBuffer,
                      int targetOutputSampleRate = 48000);
    ~MediaCodecDecoder();

    bool setupExtractorAndCodec(int64_t startPositionMs = 0);
    void start();
    void stop();
    void seekTo(int64_t positionMs);
    void setWsolaParams(bool enabled, float tempoRatio) {
        mWsolaEnabled.store(enabled, std::memory_order_relaxed);
        mWsolaTempo.store(std::clamp(tempoRatio, 0.5f, 2.0f), std::memory_order_relaxed);
    }

    // Output sample rate delivered into RingAudioBuffer (48 kHz DSP domain after producer SRC)
    int getSampleRate() const { return mTargetOutputSampleRate; }
    // Original decoded stream sample rate reported by MediaCodec
    int getSourceSampleRate() const { return mSampleRate.load(std::memory_order_acquire); }
    int64_t getDurationMs() const { return mDurationMs; }
    bool isFinished() const { return mFinished.load(std::memory_order_acquire); }
    bool isSeekPending() const {
        return mSeekCompletedGen.load(std::memory_order_acquire) !=
               mSeekRequestedGen.load(std::memory_order_acquire) ||
               mAwaitingPostSeekData.load(std::memory_order_acquire);
    }
    uint64_t getDecodedFrames() const { return mDecodedFrames.load(std::memory_order_acquire); }
    bool hadDecodeError() const { return mHadDecodeError.load(std::memory_order_acquire); }

private:
    void decodeLoop();
    void cleanup();

    int mFd;
    int64_t mOffset;
    int64_t mLength;
    RingAudioBuffer* mOutputBuffer;

    std::thread mDecodeThread;
    std::atomic<bool> mIsDecoding{false};
    std::atomic<bool> mShouldStop{false};
    std::atomic<uint64_t> mSeekRequestedGen{0};
    std::atomic<uint64_t> mSeekCompletedGen{0};
    std::atomic<bool> mAwaitingPostSeekData{false};
    std::atomic<int64_t> mSeekTargetMs{0};
    std::atomic<bool> mFinished{false};
    std::atomic<uint64_t> mDecodedFrames{0};
    std::atomic<bool> mHadDecodeError{false};
    std::atomic<bool> mWsolaEnabled{false};
    std::atomic<float> mWsolaTempo{1.0f};

    AMediaExtractor* mExtractor{nullptr};
    AMediaCodec* mCodec{nullptr};
    AMediaFormat* mFormat{nullptr};
    int mTrackIndex{-1};
    int mTargetOutputSampleRate{48000};
    std::atomic<int> mSampleRate{48000};
    int mChannelCount{2};
    int mPcmEncoding{2}; // AudioFormat.ENCODING_PCM_16BIT
    int64_t mDurationMs{0};
    bool mSawInputEOS{false};
    bool mSawOutputEOS{false};
};

} // namespace arbiter
