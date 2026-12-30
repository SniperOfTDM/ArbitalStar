// Copyright (c) 2026 SniperOfTDM. All rights reserved.
// See LICENSE at the repository root.

#include "MediaCodecDecoder.h"
#include <android/log.h>
#include <chrono>
#include <cmath>
#include <cstring>
#include <sys/resource.h>
#include <vector>

#define LOGI(...) __android_log_print(ANDROID_LOG_INFO, "MediaCodecDecoder", __VA_ARGS__)
#define LOGE(...) __android_log_print(ANDROID_LOG_ERROR, "MediaCodecDecoder", __VA_ARGS__)

namespace arbiter {

MediaCodecDecoder::MediaCodecDecoder(int fd, int64_t offset, int64_t length, RingAudioBuffer* outputBuffer,
                                     int targetOutputSampleRate)
    : mFd(fd),
      mOffset(offset),
      mLength(length),
      mOutputBuffer(outputBuffer),
      mTargetOutputSampleRate(targetOutputSampleRate > 0 ? targetOutputSampleRate : 48000) {}

MediaCodecDecoder::~MediaCodecDecoder() {
    stop();
}

bool MediaCodecDecoder::setupExtractorAndCodec(int64_t startPositionMs) {
    cleanup();
    mTrackIndex = -1;
    mExtractor = AMediaExtractor_new();
    if (!mExtractor) {
        LOGE("Failed to allocate AMediaExtractor");
        return false;
    }
    if (AMediaExtractor_setDataSourceFd(mExtractor, mFd, mOffset, mLength) != AMEDIA_OK) {
        LOGE("Failed to set data source FD=%d", mFd);
        cleanup();
        return false;
    }

    size_t numTracks = AMediaExtractor_getTrackCount(mExtractor);
    for (size_t i = 0; i < numTracks; ++i) {
        AMediaFormat* format = AMediaExtractor_getTrackFormat(mExtractor, i);
        if (!format) continue;
        const char* mime = nullptr;
        if (AMediaFormat_getString(format, AMEDIAFORMAT_KEY_MIME, &mime) && mime != nullptr) {
            if (std::strncmp(mime, "audio/", 6) == 0) {
                mTrackIndex = static_cast<int>(i);
                mFormat = format;
                break;
            }
        }
        AMediaFormat_delete(format);
    }

    if (mTrackIndex < 0 || !mFormat) {
        LOGE("No audio track found");
        cleanup();
        return false;
    }

    AMediaExtractor_selectTrack(mExtractor, static_cast<size_t>(mTrackIndex));
    int32_t sr = 48000;
    AMediaFormat_getInt32(mFormat, AMEDIAFORMAT_KEY_SAMPLE_RATE, &sr);
    mSampleRate.store(sr > 0 ? sr : 48000, std::memory_order_release);
    AMediaFormat_getInt32(mFormat, AMEDIAFORMAT_KEY_CHANNEL_COUNT, &mChannelCount);
    AMediaFormat_getInt32(mFormat, "pcm-encoding", &mPcmEncoding);

    int64_t durationUs = 0;
    if (AMediaFormat_getInt64(mFormat, AMEDIAFORMAT_KEY_DURATION, &durationUs) && durationUs > 0) {
        mDurationMs = durationUs / 1000;
    }

    if (startPositionMs > 0) {
        AMediaExtractor_seekTo(mExtractor, startPositionMs * 1000, AMEDIAEXTRACTOR_SEEK_CLOSEST_SYNC);
    }

    const char* mime = nullptr;
    if (!AMediaFormat_getString(mFormat, AMEDIAFORMAT_KEY_MIME, &mime) || !mime) {
        LOGE("Missing MIME type in audio track format");
        cleanup();
        return false;
    }
    mCodec = AMediaCodec_createDecoderByType(mime);
    if (!mCodec) {
        LOGE("Failed to create codec for MIME: %s", mime ? mime : "null");
        cleanup();
        return false;
    }

    if (AMediaCodec_configure(mCodec, mFormat, nullptr, nullptr, 0) != AMEDIA_OK) {
        LOGE("Failed to configure codec");
        cleanup();
        return false;
    }

    if (AMediaCodec_start(mCodec) != AMEDIA_OK) {
        LOGE("Failed to start codec");
        cleanup();
        return false;
    }

    mSawInputEOS = false;
    mSawOutputEOS = false;
    mAwaitingPostSeekData.store(false, std::memory_order_release);
    mFinished.store(false, std::memory_order_release);
    mDecodedFrames.store(0, std::memory_order_release);
    mHadDecodeError.store(false, std::memory_order_release);
    LOGI("Decoder ready: %d Hz, %d ch, %lld ms", mSampleRate.load(std::memory_order_acquire), mChannelCount, static_cast<long long>(mDurationMs));
    return true;
}

void MediaCodecDecoder::start() {
    if (!mIsDecoding.exchange(true)) {
        mShouldStop.store(false, std::memory_order_release);
        mDecodeThread = std::thread(&MediaCodecDecoder::decodeLoop, this);
    }
}

void MediaCodecDecoder::stop() {
    if (mIsDecoding.exchange(false)) {
        mShouldStop.store(true, std::memory_order_release);
        if (mDecodeThread.joinable()) {
            mDecodeThread.join();
        }
    }
    cleanup();
}

void MediaCodecDecoder::seekTo(int64_t positionMs) {
    mSeekTargetMs.store(positionMs, std::memory_order_release);
    mAwaitingPostSeekData.store(true, std::memory_order_release);
    mSeekRequestedGen.fetch_add(1, std::memory_order_acq_rel);
}

void MediaCodecDecoder::cleanup() {
    if (mCodec) {
        AMediaCodec_stop(mCodec);
        AMediaCodec_delete(mCodec);
        mCodec = nullptr;
    }
    if (mExtractor) {
        AMediaExtractor_delete(mExtractor);
        mExtractor = nullptr;
    }
    if (mFormat) {
        AMediaFormat_delete(mFormat);
        mFormat = nullptr;
    }
}

void MediaCodecDecoder::decodeLoop() {
    if (!mCodec || !mExtractor) {
        return;
    }

    // Elevate decode thread priority so UI/GC work doesn't starve the audio ring buffer
    setpriority(PRIO_PROCESS, 0, -16);

    std::vector<float> stereoBuf;
    std::vector<float> resampledBuf;
    std::vector<float> wsolaBuf;
    AudioResampler resampler;
    WsolaTimeStretcher wsola;
    wsola.configure(mTargetOutputSampleRate);
    bool lastWsolaOn = false;
    int configuredSrcSr = mSampleRate.load(std::memory_order_acquire);
    resampler.configure(configuredSrcSr > 0 ? configuredSrcSr : 48000, mTargetOutputSampleRate);
    int consecutiveErrors = 0;
    constexpr int kMaxConsecutiveErrors = 12;

    uint64_t activeSeekGen = mSeekCompletedGen.load(std::memory_order_acquire);

    while (!mShouldStop.load(std::memory_order_acquire)) {
        const uint64_t reqGen = mSeekRequestedGen.load(std::memory_order_acquire);
        if (reqGen != activeSeekGen) {
            int64_t targetMs = mSeekTargetMs.load(std::memory_order_acquire);
            AMediaExtractor_seekTo(mExtractor, targetMs * 1000, AMEDIAEXTRACTOR_SEEK_CLOSEST_SYNC);
            AMediaCodec_flush(mCodec);
            resampler.reset();
            wsola.reset();
            mOutputBuffer->clear();
            mSawInputEOS = false;
            mSawOutputEOS = false;
            consecutiveErrors = 0;
            mFinished.store(false, std::memory_order_release);
            activeSeekGen = reqGen;
            mSeekCompletedGen.store(reqGen, std::memory_order_release);
            continue;
        }

        if (mSawOutputEOS) {
            mAwaitingPostSeekData.store(false, std::memory_order_release);
            mFinished.store(true, std::memory_order_release);
            // Stay alive so seekTo(0) (RepeatMode.ONE or replay-from-end) restarts cleanly
            std::this_thread::sleep_for(std::chrono::milliseconds(10));
            continue;
        }

        if (!mSawInputEOS) {
            ssize_t bufIdx = AMediaCodec_dequeueInputBuffer(mCodec, 2000);
            if (bufIdx >= 0) {
                size_t bufSize = 0;
                uint8_t* buf = AMediaCodec_getInputBuffer(mCodec, static_cast<size_t>(bufIdx), &bufSize);
                if (!buf || bufSize == 0) {
                    if (++consecutiveErrors >= kMaxConsecutiveErrors) {
                        LOGE("Aborting stream: null/empty codec input buffer");
                        mHadDecodeError.store(true, std::memory_order_release);
                        mSawInputEOS = true;
                        mSawOutputEOS = true;
                    }
                    continue;
                }
                ssize_t sampleSize = AMediaExtractor_readSampleData(mExtractor, buf, bufSize);
                if (sampleSize < 0) {
                    sampleSize = 0;
                    mSawInputEOS = true;
                }
                int64_t ptsUs = AMediaExtractor_getSampleTime(mExtractor);
                media_status_t qStatus = AMediaCodec_queueInputBuffer(
                    mCodec,
                    static_cast<size_t>(bufIdx),
                    0,
                    static_cast<size_t>(sampleSize),
                    static_cast<uint64_t>(ptsUs < 0 ? 0 : ptsUs),
                    mSawInputEOS ? AMEDIACODEC_BUFFER_FLAG_END_OF_STREAM : 0
                );
                if (qStatus != AMEDIA_OK) {
                    if (++consecutiveErrors >= kMaxConsecutiveErrors) {
                        LOGE("Aborting corrupt input stream: queueInputBuffer failed (%d)", static_cast<int>(qStatus));
                        mHadDecodeError.store(true, std::memory_order_release);
                        mSawInputEOS = true;
                        mSawOutputEOS = true;
                    }
                    continue;
                }
                if (!mSawInputEOS) {
                    AMediaExtractor_advance(mExtractor);
                }
            } else if (bufIdx < 0 && bufIdx != AMEDIACODEC_INFO_TRY_AGAIN_LATER) {
                if (++consecutiveErrors >= kMaxConsecutiveErrors) {
                    LOGE("Aborting corrupt input stream after %d codec errors (code=%zd)", consecutiveErrors, bufIdx);
                    mHadDecodeError.store(true, std::memory_order_release);
                    mSawInputEOS = true;
                    mSawOutputEOS = true;
                }
            }
        }

        if (!mSawOutputEOS) {
            AMediaCodecBufferInfo info;
            ssize_t status = AMediaCodec_dequeueOutputBuffer(mCodec, &info, 2000);
            if (status >= 0) {
                consecutiveErrors = 0;
                if (info.flags & AMEDIACODEC_BUFFER_FLAG_END_OF_STREAM) {
                    mSawOutputEOS = true;
                }
                if (info.size > 0) {
                    size_t bufSize = 0;
                    uint8_t* buf = AMediaCodec_getOutputBuffer(mCodec, static_cast<size_t>(status), &bufSize);
                    if (buf && info.offset >= 0 &&
                        static_cast<size_t>(info.offset) + static_cast<size_t>(info.size) <= bufSize) {
                    const uint8_t* raw = buf + info.offset;
                    int channels = mChannelCount > 0 ? mChannelCount : 2;
                    int numFrames = 0;

                    auto readSample = [&](const uint8_t* ptr, int sampleIndex) -> float {
                        switch (mPcmEncoding) {
                            case 4: { // ENCODING_PCM_FLOAT
                                float v = 0.0f;
                                std::memcpy(&v, ptr + sampleIndex * 4, 4);
                                return std::isfinite(v) ? v : 0.0f;
                            }
                            case 21: { // ENCODING_PCM_24BIT_PACKED (little-endian signed 24-bit, unsigned shift avoids UB)
                                const uint8_t* p = ptr + sampleIndex * 3;
                                uint32_t u = (static_cast<uint32_t>(p[0]) << 8) |
                                             (static_cast<uint32_t>(p[1]) << 16) |
                                             (static_cast<uint32_t>(p[2]) << 24);
                                return static_cast<float>(static_cast<int32_t>(u) >> 8) / 8388608.0f;
                            }
                            case 22: { // ENCODING_PCM_32BIT
                                int32_t s = 0;
                                std::memcpy(&s, ptr + sampleIndex * 4, 4);
                                return static_cast<float>(s) / 2147483648.0f;
                            }
                            default: { // ENCODING_PCM_16BIT
                                int16_t s = 0;
                                std::memcpy(&s, ptr + sampleIndex * 2, 2);
                                return static_cast<float>(s) / 32768.0f;
                            }
                        }
                    };

                    int bytesPerSample = (mPcmEncoding == 4 || mPcmEncoding == 22) ? 4
                                       : (mPcmEncoding == 21 ? 3 : 2);
                    int numSamples = info.size / bytesPerSample;
                    numFrames = numSamples / channels;

                    stereoBuf.resize(static_cast<size_t>(numFrames) * 2);
                    if (channels == 1) {
                        for (int i = 0; i < numFrames; ++i) {
                            float s = readSample(raw, i);
                            stereoBuf[i * 2] = s;
                            stereoBuf[i * 2 + 1] = s;
                        }
                    } else {
                        for (int i = 0; i < numFrames; ++i) {
                            stereoBuf[i * 2] = readSample(raw, i * channels);
                            stereoBuf[i * 2 + 1] = readSample(raw, i * channels + 1);
                        }
                    }

                    // Q3.2: High-quality Kaiser-windowed sinc SRC on producer thread (zero SRC on audio callback)
                    const int curSrcSr = mSampleRate.load(std::memory_order_acquire);
                    if (curSrcSr > 0 && curSrcSr != configuredSrcSr) {
                        configuredSrcSr = curSrcSr;
                        resampler.configure(configuredSrcSr, mTargetOutputSampleRate);
                    }

                    const float* writePtr = stereoBuf.data();
                    size_t framesToWrite = static_cast<size_t>(numFrames);
                    if (!resampler.isPassthrough()) {
                        resampler.process(stereoBuf.data(), static_cast<size_t>(numFrames), resampledBuf);
                        writePtr = resampledBuf.data();
                        framesToWrite = resampledBuf.size() / 2;
                    }

                    // Q7 Stage 4.4: Optional producer-thread formant-preserving WSOLA time-stretch
                    const bool wsolaOn = mWsolaEnabled.load(std::memory_order_relaxed);
                    const float wsolaTempo = mWsolaTempo.load(std::memory_order_relaxed);
                    if (wsolaOn != lastWsolaOn) {
                        wsola.reset();
                        lastWsolaOn = wsolaOn;
                    }
                    if (wsolaOn && std::fabs(wsolaTempo - 1.0f) > 1e-3f && framesToWrite > 0) {
                        wsola.pushAndProcessStereo(writePtr, static_cast<int>(framesToWrite), wsolaTempo, wsolaBuf);
                        writePtr = wsolaBuf.data();
                        framesToWrite = wsolaBuf.size() / 2;
                    }

                    size_t written = 0;
                    while (written < framesToWrite &&
                           !mShouldStop.load(std::memory_order_acquire) &&
                           mSeekRequestedGen.load(std::memory_order_acquire) == activeSeekGen) {
                        size_t chunk = mOutputBuffer->write(
                            writePtr + (written * 2),
                            framesToWrite - written,
                            2
                        );
                        written += chunk;
                        if (chunk > 0) {
                            mDecodedFrames.fetch_add(chunk, std::memory_order_release);
                            if (mSeekRequestedGen.load(std::memory_order_acquire) == activeSeekGen) {
                                mAwaitingPostSeekData.store(false, std::memory_order_release);
                            }
                        }
                        if (written < framesToWrite) {
                            std::this_thread::sleep_for(std::chrono::milliseconds(2));
                        }
                    }
                    }
                }
                AMediaCodec_releaseOutputBuffer(mCodec, static_cast<size_t>(status), false);
            } else if (status == AMEDIACODEC_INFO_OUTPUT_FORMAT_CHANGED) {
                AMediaFormat* format = AMediaCodec_getOutputFormat(mCodec);
                if (format) {
                    int32_t outSr = mSampleRate.load(std::memory_order_acquire);
                    AMediaFormat_getInt32(format, AMEDIAFORMAT_KEY_SAMPLE_RATE, &outSr);
                    if (outSr > 0) {
                        mSampleRate.store(outSr, std::memory_order_release);
                    }
                    int32_t outCh = mChannelCount;
                    AMediaFormat_getInt32(format, AMEDIAFORMAT_KEY_CHANNEL_COUNT, &outCh);
                    if (outCh > 0) {
                        mChannelCount = outCh;
                    }
                    AMediaFormat_getInt32(format, "pcm-encoding", &mPcmEncoding);
                    AMediaFormat_delete(format);
                    LOGI("Decoder output format changed: %d Hz, %d ch, pcm=%d",
                         mSampleRate.load(std::memory_order_acquire), mChannelCount, mPcmEncoding);
                }
            } else if (status < 0 &&
                       status != AMEDIACODEC_INFO_TRY_AGAIN_LATER &&
                       status != AMEDIACODEC_INFO_OUTPUT_BUFFERS_CHANGED) {
                if (++consecutiveErrors >= kMaxConsecutiveErrors) {
                    LOGE("Aborting corrupt output stream after %d codec errors (code=%zd)", consecutiveErrors, status);
                    mHadDecodeError.store(true, std::memory_order_release);
                    mSawInputEOS = true;
                    mSawOutputEOS = true;
                }
            }
        }
    }
}

} // namespace arbiter
