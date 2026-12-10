#include "OboeAudioPlayer.h"
#include <algorithm>
#include <android/log.h>
#include <chrono>
#include <cmath>
#include <thread>

#define LOGI(...) __android_log_print(ANDROID_LOG_INFO, "OboeAudioPlayer", __VA_ARGS__)
#define LOGW(...) __android_log_print(ANDROID_LOG_WARN, "OboeAudioPlayer", __VA_ARGS__)
#define LOGE(...) __android_log_print(ANDROID_LOG_ERROR, "OboeAudioPlayer", __VA_ARGS__)

namespace arbiter {

OboeAudioPlayer::OboeAudioPlayer() {
    mAudioBuffer = std::make_unique<RingAudioBuffer>(48000 * 2);

    auto gainNode = std::make_unique<GainNode>();
    mGainNode = gainNode.get();

    auto eqNode = std::make_unique<EqualizerNode>();
    eqNode->setEnabled(false);
    mEqualizerNode = eqNode.get();

    auto spatializerNode = std::make_unique<SpatializerNode>();
    mSpatializerNode = spatializerNode.get();

    auto limiterNode = std::make_unique<Limiter>();
    mLimiterNode = limiterNode.get();

    mDspChain.addNode(std::move(gainNode));
    mDspChain.addNode(std::move(eqNode));
    mDspChain.addNode(std::move(spatializerNode));
    mDspChain.addNode(std::move(limiterNode));
}

OboeAudioPlayer::~OboeAudioPlayer() {
    stop();
    closeStream();
}

bool OboeAudioPlayer::openStream(int sampleRate) {
    auto tryOpen = [&](oboe::PerformanceMode perfMode, oboe::SharingMode shareMode, int sr) -> oboe::Result {
        oboe::AudioStreamBuilder builder;
        builder.setDirection(oboe::Direction::Output)
               ->setPerformanceMode(perfMode)
               ->setSharingMode(shareMode)
               ->setFormat(oboe::AudioFormat::Float)
               ->setChannelCount(2)
               ->setSampleRateConversionQuality(oboe::SampleRateConversionQuality::Medium)
               ->setSessionId(oboe::SessionId::Allocate)
               ->setDataCallback(this)
               ->setErrorCallback(this);
        if (sr > 0) {
            builder.setSampleRate(sr);
        }
        return builder.openStream(mStream);
    };

    oboe::Result result = tryOpen(oboe::PerformanceMode::LowLatency, oboe::SharingMode::Exclusive, sampleRate);
    if (result != oboe::Result::OK) {
        LOGW("Exclusive LowLatency stream failed (%s); falling back to Shared LowLatency", oboe::convertToText(result));
        result = tryOpen(oboe::PerformanceMode::LowLatency, oboe::SharingMode::Shared, sampleRate);
    }
    if (result != oboe::Result::OK) {
        LOGW("Shared LowLatency stream failed (%s); falling back to Shared default performance", oboe::convertToText(result));
        result = tryOpen(oboe::PerformanceMode::None, oboe::SharingMode::Shared, sampleRate);
    }
    if (result != oboe::Result::OK || !mStream) {
        LOGE("Failed to open any Oboe stream: %s", oboe::convertToText(result));
        mStream.reset();
        return false;
    }

    int32_t actualSr = mStream->getSampleRate();
    int32_t burst = std::max(1, mStream->getFramesPerBurst());
    int32_t capacity = mStream->getBufferCapacityInFrames();
    int32_t targetBuffer = std::min(capacity, burst * 4);
    if (targetBuffer > 0) {
        mStream->setBufferSizeInFrames(targetBuffer);
    }

    mSampleRate.store(actualSr > 0 ? actualSr : sampleRate, std::memory_order_release);
    mDspChain.configureAll(mSampleRate.load(std::memory_order_acquire), 2);
    LOGI("Oboe stream opened: sr=%d burst=%d buf=%d/%d share=%d perf=%d",
         mSampleRate.load(std::memory_order_acquire),
         burst,
         mStream->getBufferSizeInFrames(),
         capacity,
         static_cast<int>(mStream->getSharingMode()),
         static_cast<int>(mStream->getPerformanceMode()));
    return true;
}

void OboeAudioPlayer::closeStream() {
    if (mStream) {
        if (mStream->getState() != oboe::StreamState::Closed) {
            mStream->stop();
            mStream->close();
        }
        mStream.reset();
    }
}

void OboeAudioPlayer::onErrorAfterClose(oboe::AudioStream* audioStream, oboe::Result error) {
    (void)audioStream;
    LOGW("Oboe stream error %s; attempting reopen", oboe::convertToText(error));
    if (error == oboe::Result::ErrorDisconnected) {
        int sampleRate = mDecoder ? mDecoder->getSampleRate() : mSampleRate.load(std::memory_order_acquire);
        openStream(sampleRate);
        if (mIsPlaying.load(std::memory_order_acquire) && mStream) {
            mStream->requestStart();
        }
    }
}

bool OboeAudioPlayer::load(int fd, int64_t offset, int64_t length, int64_t startPositionMs, bool autoPlay) {
    stop();

    auto decoder = std::make_unique<MediaCodecDecoder>(fd, offset, length, mAudioBuffer.get());
    if (!decoder->setupExtractorAndCodec(startPositionMs)) {
        return false;
    }

    int sampleRate = decoder->getSampleRate();
    int64_t durationMs = decoder->getDurationMs();
    int64_t clampedStart = (durationMs > 0) ? std::clamp(startPositionMs, int64_t{0}, durationMs) : std::max(int64_t{0}, startPositionMs);

    mDurationMs.store(durationMs, std::memory_order_release);
    mBasePositionMs.store(clampedStart, std::memory_order_release);
    mPlayedFrames.store(0, std::memory_order_release);
    mUnderrunCount.store(0, std::memory_order_relaxed);

    // 3 seconds of stereo float ring buffer headroom to absorb decode/GC jitter
    mAudioBuffer->reconfigure(static_cast<size_t>(std::max(sampleRate, 44100)) * 3);

    closeStream();

    mDecoder = std::move(decoder);
    mDecoder->start();

    // Brief pre-roll wait (up to 120 ms) so initial PCM is buffered and OUTPUT_FORMAT_CHANGED settles
    const size_t minPreroll = static_cast<size_t>(std::max(sampleRate, 44100)) / 12;
    for (int waitIter = 0; waitIter < 24; ++waitIter) {
        if (mAudioBuffer->getAvailableFrames() >= minPreroll || mDecoder->isFinished()) {
            break;
        }
        std::this_thread::sleep_for(std::chrono::milliseconds(5));
    }

    int finalSampleRate = mDecoder->getSampleRate();
    if (!openStream(finalSampleRate)) {
        stop();
        return false;
    }

    if (autoPlay && mStream) {
        mStream->requestStart();
        mIsPlaying.store(true, std::memory_order_release);
    }
    return true;
}

void OboeAudioPlayer::start() {
    if (mStream && mStream->getState() != oboe::StreamState::Started) {
        mStream->requestStart();
    }
    if (mDecoder) {
        mIsPlaying.store(true, std::memory_order_release);
    }
}

void OboeAudioPlayer::pause() {
    mIsPlaying.store(false, std::memory_order_release);
    if (mStream && mStream->getState() == oboe::StreamState::Started) {
        auto xruns = mStream->getXRunCount();
        LOGI("Pause stats: oboeXRuns=%d ringUnderruns=%d",
             xruns ? xruns.value() : -1,
             mUnderrunCount.load(std::memory_order_relaxed));
        mStream->requestPause();
    }
}

void OboeAudioPlayer::stop() {
    mIsPlaying.store(false, std::memory_order_release);
    if (mStream && mStream->getState() == oboe::StreamState::Started) {
        mStream->requestStop();
    }
    if (mDecoder) {
        mDecoder->stop();
        mDecoder.reset();
    }
    mAudioBuffer->clear();
    mBasePositionMs.store(0, std::memory_order_release);
    mPlayedFrames.store(0, std::memory_order_release);
    mRmsLeft.store(0.0f, std::memory_order_relaxed);
    mRmsRight.store(0.0f, std::memory_order_relaxed);
}

void OboeAudioPlayer::seekTo(int64_t positionMs) {
    int64_t duration = mDurationMs.load(std::memory_order_acquire);
    int64_t target = (duration > 0) ? std::clamp(positionMs, int64_t{0}, duration) : std::max(int64_t{0}, positionMs);
    mBasePositionMs.store(target, std::memory_order_release);
    mPlayedFrames.store(0, std::memory_order_release);
    if (mDecoder) {
        mDecoder->seekTo(target);
    }
}

void OboeAudioPlayer::setVolume(float volume) {
    if (mGainNode) {
        mGainNode->setVolume(volume);
    }
}

void OboeAudioPlayer::setEqEnabled(bool enabled) {
    if (mEqualizerNode) {
        mEqualizerNode->setEnabled(enabled);
    }
}

void OboeAudioPlayer::setEqBandLevel(int bandIndex, float levelDb) {
    if (mEqualizerNode) {
        mEqualizerNode->setBandGain(bandIndex, levelDb);
    }
}

int64_t OboeAudioPlayer::getCurrentPositionMs() const {
    int sr = mSampleRate.load(std::memory_order_acquire);
    if (sr <= 0) return mBasePositionMs.load(std::memory_order_acquire);

    int64_t playedMs = (mPlayedFrames.load(std::memory_order_acquire) * 1000LL) / sr;
    int64_t pos = mBasePositionMs.load(std::memory_order_acquire) + playedMs;
    int64_t duration = mDurationMs.load(std::memory_order_acquire);
    return (duration > 0) ? std::min(pos, duration) : pos;
}

int64_t OboeAudioPlayer::getDurationMs() const {
    return mDurationMs.load(std::memory_order_acquire);
}

bool OboeAudioPlayer::isTrackFinished() const {
    return mDecoder && mDecoder->isFinished() && mAudioBuffer->getAvailableFrames() == 0;
}

int OboeAudioPlayer::getAudioSessionId() const {
    return mStream ? static_cast<int>(mStream->getSessionId()) : 0;
}

void OboeAudioPlayer::getOutputRms(float& outLeft, float& outRight) const {
    outLeft = mRmsLeft.load(std::memory_order_relaxed);
    outRight = mRmsRight.load(std::memory_order_relaxed);
}

oboe::DataCallbackResult OboeAudioPlayer::onAudioReady(oboe::AudioStream* audioStream,
                                                       void* audioData,
                                                       int32_t numFrames) {
    auto* floatData = static_cast<float*>(audioData);
    int32_t numChannels = audioStream->getChannelCount();
    int32_t totalSamples = numFrames * numChannels;

    if (!mIsPlaying.load(std::memory_order_acquire) || !mDecoder) {
        std::fill(floatData, floatData + totalSamples, 0.0f);
        mRmsLeft.store(0.0f, std::memory_order_relaxed);
        mRmsRight.store(0.0f, std::memory_order_relaxed);
        return oboe::DataCallbackResult::Continue;
    }

    size_t framesRead = mAudioBuffer->read(floatData, static_cast<size_t>(numFrames), numChannels);
    mPlayedFrames.fetch_add(static_cast<int64_t>(framesRead), std::memory_order_relaxed);

    if (static_cast<int32_t>(framesRead) < numFrames) {
        if (!mDecoder->isFinished()) {
            mUnderrunCount.fetch_add(1, std::memory_order_relaxed);
        }
        std::fill(floatData + (framesRead * static_cast<size_t>(numChannels)),
                  floatData + totalSamples,
                  0.0f);
    }

    mDspChain.process(floatData, numFrames, numChannels);

    float sumSqL = 0.0f;
    float sumSqR = 0.0f;
    for (int32_t i = 0; i < numFrames; ++i) {
        float l = std::clamp(floatData[i * numChannels], -1.0f, 1.0f);
        float r = (numChannels > 1) ? std::clamp(floatData[i * numChannels + 1], -1.0f, 1.0f) : l;
        floatData[i * numChannels] = l;
        if (numChannels > 1) floatData[i * numChannels + 1] = r;
        sumSqL += l * l;
        sumSqR += r * r;
    }

    if (numFrames > 0) {
        float invN = 1.0f / static_cast<float>(numFrames);
        mRmsLeft.store(std::sqrt(sumSqL * invN), std::memory_order_relaxed);
        mRmsRight.store(std::sqrt(sumSqR * invN), std::memory_order_relaxed);
    }

    return oboe::DataCallbackResult::Continue;
}

#ifdef __ANDROID__
bool OboeAudioPlayer::initSpatialAssets(AAssetManager* assetMgr) {
    if (mSpatializerNode) {
        return mSpatializerNode->init(assetMgr, 2048, 48000);
    }
    return false;
}
#endif

} // namespace arbiter
