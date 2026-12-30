// Copyright (c) 2026 SniperOfTDM. All rights reserved.
// See LICENSE at the repository root.

#include "OboeAudioPlayer.h"
#include <algorithm>
#include <android/log.h>
#include <chrono>
#include <cmath>
#include <cstring>
#include <dlfcn.h>
#include <thread>
#include <time.h>
#include <unistd.h>
#if defined(__x86_64__) || defined(__i386__)
#include <xmmintrin.h>
#endif

#define LOGI(...) __android_log_print(ANDROID_LOG_INFO, "OboeAudioPlayer", __VA_ARGS__)
#define LOGW(...) __android_log_print(ANDROID_LOG_WARN, "OboeAudioPlayer", __VA_ARGS__)
#define LOGE(...) __android_log_print(ANDROID_LOG_ERROR, "OboeAudioPlayer", __VA_ARGS__)

namespace arbiter {

namespace {
struct ScopedFlushDenormals {
#if defined(__aarch64__)
    uint64_t prevFpcr = 0;
    ScopedFlushDenormals() {
        uint64_t fpcr = 0;
        asm volatile("mrs %0, fpcr" : "=r"(fpcr));
        prevFpcr = fpcr;
        uint64_t next = fpcr | (1ULL << 24) | (1ULL << 25); // FZ | DN
        if (next != fpcr) {
            asm volatile("msr fpcr, %0" :: "r"(next));
        }
    }
    ~ScopedFlushDenormals() {
        asm volatile("msr fpcr, %0" :: "r"(prevFpcr));
    }
#elif defined(__x86_64__) || defined(__i386__)
    unsigned int prevCsr = 0;
    ScopedFlushDenormals() {
        prevCsr = _mm_getcsr();
        unsigned int next = prevCsr | 0x8040U; // FTZ (bit 15) | DAZ (bit 6)
        if (next != prevCsr) {
            _mm_setcsr(next);
        }
    }
    ~ScopedFlushDenormals() {
        _mm_setcsr(prevCsr);
    }
#elif defined(__arm__) && defined(__VFP_FP__) && !defined(__SOFTFP__)
    uint32_t prevFpscr = 0;
    ScopedFlushDenormals() {
        uint32_t fpscr = 0;
        asm volatile("vmrs %0, fpscr" : "=r"(fpscr));
        prevFpscr = fpscr;
        uint32_t next = fpscr | (1U << 24) | (1U << 25); // FZ | DN
        if (next != fpscr) {
            asm volatile("vmsr fpscr, %0" :: "r"(next));
        }
    }
    ~ScopedFlushDenormals() {
        asm volatile("vmsr fpscr, %0" :: "r"(prevFpscr));
    }
#else
    ScopedFlushDenormals() = default;
    ~ScopedFlushDenormals() = default;
#endif
};
} // namespace

namespace {
inline uint64_t monotonicRawNs() {
    struct timespec ts{};
    clock_gettime(CLOCK_MONOTONIC_RAW, &ts);
    return static_cast<uint64_t>(ts.tv_sec) * 1000000000ULL + static_cast<uint64_t>(ts.tv_nsec);
}

// Optional ADPF (API 31+) function signatures loaded via dlsym so minSdk 26 links cleanly
struct APerformanceHintManager;
struct APerformanceHintSession;
using FnGetManager = APerformanceHintManager* (*)();
using FnCreateSession = APerformanceHintSession* (*)(APerformanceHintManager*, const int32_t*, size_t, int64_t);
using FnCloseSession = void (*)(APerformanceHintSession*);

float percentileFromHistogram(const uint32_t* buckets, int numBuckets, uint64_t total, double pct, uint32_t bucketWidthUs) {
    if (total == 0) return 0.0f;
    const uint64_t targetRank = std::max<uint64_t>(1, static_cast<uint64_t>(std::ceil(pct * static_cast<double>(total))));
    uint64_t acc = 0;
    for (int i = 0; i < numBuckets; ++i) {
        acc += buckets[i];
        if (acc >= targetRank) {
            return static_cast<float>(static_cast<uint32_t>(i) * bucketWidthUs + (bucketWidthUs / 2));
        }
    }
    return static_cast<float>((numBuckets - 1) * bucketWidthUs);
}
} // namespace

void OboeAudioPlayer::CallbackProbe::reset(uint32_t budgetUs) {
    std::memset(accBuckets, 0, sizeof(accBuckets));
    accTotal = 0;
    accMaxUs = 0;
    cbSincePublish = 0;
    writeIndex = 1;
    overrunCount.store(0, std::memory_order_relaxed);
    callbackBudgetUs.store(budgetUs > 0 ? budgetUs : 5333u, std::memory_order_relaxed);
    std::memset(&snapshots[0], 0, sizeof(Snapshot));
    std::memset(&snapshots[1], 0, sizeof(Snapshot));
    snapshots[0].budgetUs = budgetUs > 0 ? budgetUs : 5333u;
    snapshots[1].budgetUs = snapshots[0].budgetUs;
    publishedIndex.store(0, std::memory_order_release);
}

void OboeAudioPlayer::CallbackProbe::recordAudioThread(uint64_t durUs) {
    const uint32_t dur32 = (durUs > 0xFFFFFFFFULL) ? 0xFFFFFFFFu : static_cast<uint32_t>(durUs);
    uint32_t bucket = dur32 / kBucketWidthUs;
    if (bucket >= static_cast<uint32_t>(kNumBuckets)) {
        bucket = static_cast<uint32_t>(kNumBuckets - 1);
    }
    ++accBuckets[bucket];
    ++accTotal;
    if (dur32 > accMaxUs) {
        accMaxUs = dur32;
    }
    const uint32_t budget = callbackBudgetUs.load(std::memory_order_relaxed);
    if (budget > 0 && dur32 > budget) {
        overrunCount.fetch_add(1, std::memory_order_relaxed);
    }
    ++cbSincePublish;
    if (cbSincePublish >= kSnapshotCadence || (accTotal <= 64 && (accTotal & 31) == 0)) {
        cbSincePublish = 0;
        Snapshot& dst = snapshots[writeIndex];
        std::memcpy(dst.buckets, accBuckets, sizeof(accBuckets));
        dst.totalCallbacks = accTotal;
        dst.overrunCount = overrunCount.load(std::memory_order_relaxed);
        dst.maxUs = accMaxUs;
        dst.budgetUs = budget;
        publishedIndex.store(writeIndex, std::memory_order_release);
        writeIndex ^= 1;
    }
}

void OboeAudioPlayer::initAdpfSessionIfSupported(int64_t targetDurationNs) {
    closeAdpfSession();
    if (targetDurationNs <= 0) return;
    void* lib = dlopen("libandroid.so", RTLD_NOW | RTLD_LOCAL);
    if (!lib) return;
    auto getMgr = reinterpret_cast<FnGetManager>(dlsym(lib, "APerformanceHint_getManager"));
    auto createSession = reinterpret_cast<FnCreateSession>(dlsym(lib, "APerformanceHint_createSession"));
    if (!getMgr || !createSession) {
        dlclose(lib);
        return;
    }
    APerformanceHintManager* mgr = getMgr();
    if (!mgr) {
        dlclose(lib);
        return;
    }
    int32_t tid = static_cast<int32_t>(gettid());
    APerformanceHintSession* session = createSession(mgr, &tid, 1, targetDurationNs);
    if (!session) {
        dlclose(lib);
        return;
    }
    mAdpfLib = lib;
    mAdpfSession = session;
}

void OboeAudioPlayer::closeAdpfSession() {
    if (mAdpfSession && mAdpfLib) {
        auto closeFn = reinterpret_cast<FnCloseSession>(dlsym(mAdpfLib, "APerformanceHint_closeSession"));
        if (closeFn) {
            closeFn(static_cast<APerformanceHintSession*>(mAdpfSession));
        }
    }
    mAdpfSession = nullptr;
    if (mAdpfLib) {
        dlclose(mAdpfLib);
        mAdpfLib = nullptr;
    }
}

void OboeAudioPlayer::updateStreamLatencyTelemetry() {
    std::unique_lock<std::mutex> lock(mStreamMutex, std::try_to_lock);
    if (!lock.owns_lock() || !mStream || mStream->getState() != oboe::StreamState::Started) {
        return;
    }
    auto latRes = mStream->calculateLatencyMillis();
    if (latRes && std::isfinite(latRes.value()) && latRes.value() > 0.0) {
        const int64_t latNs = static_cast<int64_t>(latRes.value() * 1e6);
        mOutputLatencyNs.store(latNs, std::memory_order_relaxed);
        if (mSpatializerNode) {
            mSpatializerNode->setOutputLatencyNs(latNs);
        }
    }
    auto xrunsRes = mStream->getXRunCount();
    if (xrunsRes) {
        mLastXRunCount.store(xrunsRes.value(), std::memory_order_relaxed);
    }
    mLastBufferSizeFrames.store(mStream->getBufferSizeInFrames(), std::memory_order_relaxed);
}

OboeAudioPlayer::DspTelemetry OboeAudioPlayer::getDspTelemetry() const {
    DspTelemetry t;
    const int idx = mCallbackProbe.publishedIndex.load(std::memory_order_acquire);
    const CallbackProbe::Snapshot& snap = mCallbackProbe.snapshots[idx];
    t.cbP50Us = percentileFromHistogram(snap.buckets, CallbackProbe::kNumBuckets, snap.totalCallbacks, 0.50, CallbackProbe::kBucketWidthUs);
    t.cbP95Us = percentileFromHistogram(snap.buckets, CallbackProbe::kNumBuckets, snap.totalCallbacks, 0.95, CallbackProbe::kBucketWidthUs);
    t.cbP99Us = percentileFromHistogram(snap.buckets, CallbackProbe::kNumBuckets, snap.totalCallbacks, 0.99, CallbackProbe::kBucketWidthUs);
    t.cbP999Us = percentileFromHistogram(snap.buckets, CallbackProbe::kNumBuckets, snap.totalCallbacks, 0.999, CallbackProbe::kBucketWidthUs);
    t.cbMaxUs = static_cast<float>(snap.maxUs);
    t.cbOverruns = mCallbackProbe.overrunCount.load(std::memory_order_relaxed);

    if (mSpatializerNode) {
        auto h = mSpatializerNode->getHrirTelemetry();
        t.hrirTotalRefreshes = h.totalRefreshCount;
        t.hrirAudioThreadRefreshes = h.audioThreadRefreshCount;
        t.hrirWorkerRefreshes = h.workerRefreshCount;
        t.hrirCrossfadeActivePct = (h.totalSubBlocks > 0)
            ? static_cast<float>((100.0 * static_cast<double>(h.crossfadeActiveSubBlocks)) / static_cast<double>(h.totalSubBlocks))
            : 0.0f;
        t.hrirActiveIrLength = h.activeIrLength;
        t.hrirRefreshSource = h.lastRefreshSource;
        auto ht = mSpatializerNode->getHeadTrackingTelemetry();
        t.headSensorAgeMs = ht.lastSensorAgeMs;
        t.headLatencyMs = ht.audioLatencyMs;
        t.headPredictionOffsetMs = ht.predictionOffsetMs;
        t.headPredictionHorizonMs = ht.predictionHorizonMs;
        t.headPredictionActive = ht.predictionEnabled;
        t.headMagnetometerCorrectionDeg = ht.magnetometerCorrectionDeg;
    }
    if (mNormalizerNode) {
        auto lt = mNormalizerNode->getLoudnessTelemetry();
        t.loudnessIntegratedLufs = lt.integratedLufs;
        t.loudnessTruePeakDbtp = lt.truePeakDbtp;
        t.loudnessLraLu = lt.lraLu;
    }

    const int64_t latNs = mOutputLatencyNs.load(std::memory_order_relaxed);
    t.outputLatencyNs = latNs;
    t.streamLatencyMs = static_cast<float>(static_cast<double>(latNs) / 1e6);
    t.xRunCount = mLastXRunCount.load(std::memory_order_relaxed);
    t.streamSampleRate = mSampleRate.load(std::memory_order_relaxed);
    t.framesPerCallback = mLastFramesPerCallback.load(std::memory_order_relaxed);
    t.bufferSizeFrames = mLastBufferSizeFrames.load(std::memory_order_relaxed);
    return t;
}

OboeAudioPlayer::OboeAudioPlayer() {
    // Pre-allocate dual 4-second @ 48 kHz (2-second @ 96 kHz) stereo ring buffers for zero-alloc gapless handoff
    mBuffers[0] = std::make_unique<RingAudioBuffer>(96000 * 2);
    mBuffers[1] = std::make_unique<RingAudioBuffer>(96000 * 2);
    mResampleBuf.resize(kResampleCapacityFrames * 2, 0.0f);
    mStereoScratch.resize(static_cast<size_t>(kMaxChunkFrames) * 2, 0.0f);

    auto gainNode = std::make_unique<GainNode>();
    mGainNode = gainNode.get();

    auto eqNode = std::make_unique<EqualizerNode>();
    eqNode->setEnabled(false);
    mEqualizerNode = eqNode.get();

    auto dynLoudNode = std::make_unique<DynamicLoudnessNode>();
    mDynamicLoudnessNode = dynLoudNode.get();

    auto spatializerNode = std::make_unique<SpatializerNode>();
    mSpatializerNode = spatializerNode.get();

    auto normalizerNode = std::make_unique<NormalizerNode>();
    normalizerNode->setEnabled(false);
    mNormalizerNode = normalizerNode.get();

    auto limiterNode = std::make_unique<Limiter>();
    mLimiterNode = limiterNode.get();

    mDspChain.addNode(std::move(gainNode));
    mDspChain.addNode(std::move(eqNode));
    mDspChain.addNode(std::move(dynLoudNode));
    mDspChain.addNode(std::move(spatializerNode));
    mDspChain.addNode(std::move(normalizerNode));
    mDspChain.addNode(std::move(limiterNode));
}

OboeAudioPlayer::~OboeAudioPlayer() {
    mDestroying.store(true, std::memory_order_release);
    stop();
    closeStream();
    closeAdpfSession();
    waitForErrorCallbacksToDrain();
}

void OboeAudioPlayer::waitForErrorCallbacksToDrain() const {
    for (int i = 0; i < 1000; ++i) {
        if (mErrorCallbackDepth.load(std::memory_order_acquire) <= 0) {
            return;
        }
        std::this_thread::sleep_for(std::chrono::milliseconds(1));
    }
    LOGW("Timed out waiting for in-flight error callback to exit (depth=%d)",
         mErrorCallbackDepth.load(std::memory_order_relaxed));
}

void OboeAudioPlayer::waitForAudioCallbacksToDrain() const {
    for (int i = 0; i < 500; ++i) {
        if (mCallbackDepth.load(std::memory_order_acquire) <= 0) {
            return;
        }
        std::this_thread::sleep_for(std::chrono::microseconds(200));
    }
    LOGW("Timed out waiting for in-flight audio callback to exit (depth=%d)",
         mCallbackDepth.load(std::memory_order_relaxed));
}

bool OboeAudioPlayer::openStream(int sampleRate) {
    // Q3.1: Open Oboe at device native output sample rate with SRC=None (zero Oboe callback SRC).
    // Producer decode thread resamples sources (44.1/96 kHz) to 48 kHz DSP domain via Kaiser sinc.
    const int nativeSr = mNativeOutputSampleRate.load(std::memory_order_acquire);
    const int targetStreamSr = (nativeSr > 0) ? nativeSr : (sampleRate > 0 ? sampleRate : 48000);

    auto tryOpen = [&](oboe::PerformanceMode perfMode, oboe::SharingMode shareMode, int sr) -> oboe::Result {
        oboe::AudioStreamBuilder builder;
        builder.setDirection(oboe::Direction::Output)
               ->setPerformanceMode(perfMode)
               ->setSharingMode(shareMode)
               ->setFormat(oboe::AudioFormat::Float)
               ->setChannelCount(2)
               ->setSampleRateConversionQuality(oboe::SampleRateConversionQuality::None)
               ->setSessionId(oboe::SessionId::Allocate)
               ->setDataCallback(this)
               ->setErrorCallback(this);
        if (sr > 0) {
            builder.setSampleRate(sr);
        }
        return builder.openStream(mStream);
    };

    oboe::Result result = tryOpen(oboe::PerformanceMode::LowLatency, oboe::SharingMode::Exclusive, targetStreamSr);
    if (result != oboe::Result::OK) {
        LOGW("Exclusive LowLatency stream failed (%s); falling back to Shared LowLatency", oboe::convertToText(result));
        result = tryOpen(oboe::PerformanceMode::LowLatency, oboe::SharingMode::Shared, targetStreamSr);
    }
    if (result != oboe::Result::OK) {
        LOGW("Shared LowLatency stream failed (%s); falling back to Shared default performance", oboe::convertToText(result));
        result = tryOpen(oboe::PerformanceMode::None, oboe::SharingMode::Shared, targetStreamSr);
    }
    if (result != oboe::Result::OK || !mStream) {
        LOGE("Failed to open any Oboe stream: %s", oboe::convertToText(result));
        mStream.reset();
        return false;
    }

    int32_t actualSr = mStream->getSampleRate();
    int32_t actualCh = std::max(1, mStream->getChannelCount());
    int32_t burst = std::max(1, mStream->getFramesPerBurst());
    int32_t capacity = mStream->getBufferCapacityInFrames();
    int32_t targetBuffer = std::min(capacity, burst * 4);
    if (targetBuffer > 0) {
        mStream->setBufferSizeInFrames(targetBuffer);
    }
    auto initialXRuns = mStream->getXRunCount();
    mLastObservedXRuns = initialXRuns ? initialXRuns.value() : 0;
    mLastXRunCount.store(mLastObservedXRuns, std::memory_order_relaxed);
    mLastObservedUnderruns = mUnderrunCount.load(std::memory_order_relaxed);

    const int32_t effSr = actualSr > 0 ? actualSr : (sampleRate > 0 ? sampleRate : 48000);
    const int32_t fpc = mStream->getFramesPerDataCallback() > 0 ? mStream->getFramesPerDataCallback() : burst;
    const uint32_t budgetUs = static_cast<uint32_t>((static_cast<uint64_t>(std::max(1, fpc)) * 1000000ULL) / static_cast<uint64_t>(effSr));
    mCallbackProbe.reset(budgetUs);
    mLastFramesPerCallback.store(fpc, std::memory_order_relaxed);
    mLastBufferSizeFrames.store(mStream->getBufferSizeInFrames(), std::memory_order_relaxed);
    initAdpfSessionIfSupported(static_cast<int64_t>(budgetUs) * 1000LL);

    mSampleRate.store(effSr, std::memory_order_release);
    mDspChain.configureAll(mSampleRate.load(std::memory_order_acquire), 2);
    LOGI("Oboe stream opened: sr=%d (nativeReq=%d, srcQuality=None) ch=%d burst=%d buf=%d/%d share=%d perf=%d",
         mSampleRate.load(std::memory_order_acquire),
         targetStreamSr,
         actualCh,
         burst,
         mStream->getBufferSizeInFrames(),
         capacity,
         static_cast<int>(mStream->getSharingMode()),
         static_cast<int>(mStream->getPerformanceMode()));
    return true;
}

void OboeAudioPlayer::closeStream() {
    std::lock_guard<std::mutex> lock(mStreamMutex);
    closeAdpfSession();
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
    struct ErrorDepthGuard {
        std::atomic<int32_t>& depth;
        explicit ErrorDepthGuard(std::atomic<int32_t>& d) : depth(d) {
            depth.fetch_add(1, std::memory_order_acq_rel);
        }
        ~ErrorDepthGuard() {
            depth.fetch_sub(1, std::memory_order_acq_rel);
        }
    } guard(mErrorCallbackDepth);

    if (mDestroying.load(std::memory_order_acquire) || mStopping.load(std::memory_order_acquire)) {
        return;
    }
    LOGW("Oboe stream error %s; attempting reopen", oboe::convertToText(error));
    if (error == oboe::Result::ErrorDisconnected) {
        for (int attempt = 0; attempt < 3; ++attempt) {
            if (attempt > 0) {
                // Sleep in short slices so ~OboeAudioPlayer() drains promptly on shutdown
                for (int s = 0; s < 12; ++s) {
                    if (mDestroying.load(std::memory_order_acquire) || mStopping.load(std::memory_order_acquire)) {
                        return;
                    }
                    std::this_thread::sleep_for(std::chrono::milliseconds(10));
                }
            }
            if (mDestroying.load(std::memory_order_acquire) || mStopping.load(std::memory_order_acquire)) {
                return;
            }
            std::lock_guard<std::mutex> lock(mStreamMutex);
            if (mDestroying.load(std::memory_order_acquire) || mStopping.load(std::memory_order_acquire)) {
                return;
            }
            mStream.reset();
            int slot = mActiveSlot.load(std::memory_order_acquire);
            int sampleRate = mDecoders[slot] ? mDecoders[slot]->getSampleRate() : mSampleRate.load(std::memory_order_acquire);
            if (openStream(sampleRate)) {
                if (mIsPlaying.load(std::memory_order_acquire) && mStream) {
                    mStream->requestStart();
                }
                return;
            }
        }
        LOGE("Oboe stream reopen failed after 3 retries");
    }
}

bool OboeAudioPlayer::load(int fd, int64_t offset, int64_t length, int64_t startPositionMs, bool autoPlay) {
    stop();

    mActiveSlot.store(0, std::memory_order_release);
    mNextReady.store(false, std::memory_order_release);
    mGaplessSwitched.store(false, std::memory_order_release);

    auto decoder = std::make_unique<MediaCodecDecoder>(fd, offset, length, mBuffers[0].get(), 48000);
    decoder->setWsolaParams(mVarispeedMode.load(std::memory_order_relaxed) == 1,
                            mPlaybackSpeed.load(std::memory_order_relaxed));
    if (!decoder->setupExtractorAndCodec(startPositionMs)) {
        return false;
    }

    int sampleRate = decoder->getSampleRate();
    int64_t durationMs = decoder->getDurationMs();
    int64_t clampedStart = (durationMs > 0) ? std::clamp(startPositionMs, int64_t{0}, durationMs) : std::max(int64_t{0}, startPositionMs);

    mDurationMs.store(durationMs, std::memory_order_release);
    mSlotDurationMs[0].store(durationMs, std::memory_order_release);
    mBasePositionMs.store(clampedStart, std::memory_order_release);
    mPlayedFrames.store(0, std::memory_order_release);
    mUnderrunCount.store(0, std::memory_order_relaxed);
    mResetResampler.store(true, std::memory_order_release);
    mResetDspState.store(true, std::memory_order_release);
    if (mNormalizerNode) {
        mNormalizerNode->reset();
    }

    closeStream();

    // Start decoding into slot 0 while keeping ownership local until preroll finishes so a concurrent
    // stop() can never null-dereference mDecoders[0] during the preroll wait.
    mBuffers[0]->reset();
    mBuffers[1]->reset();
    decoder->start();

    // Brief pre-roll wait (up to 120 ms) so initial PCM is buffered and OUTPUT_FORMAT_CHANGED settles
    const size_t minPreroll = static_cast<size_t>(std::max(sampleRate, 44100)) / 12;
    for (int waitIter = 0; waitIter < 24; ++waitIter) {
        if (mDestroying.load(std::memory_order_acquire) || mStopping.load(std::memory_order_acquire)) {
            decoder->stop();
            return false;
        }
        if (mBuffers[0]->getAvailableFrames() >= minPreroll || decoder->isFinished()) {
            break;
        }
        std::this_thread::sleep_for(std::chrono::milliseconds(5));
    }

    if (decoder->hadDecodeError() || (decoder->isFinished() && decoder->getDecodedFrames() == 0)) {
        LOGE("Rejecting corrupt/empty track during load preroll");
        decoder->stop();
        mBuffers[0]->reset();
        return false;
    }

    int finalSampleRate = decoder->getSampleRate();
    mDecoderSampleRate.store(finalSampleRate > 0 ? finalSampleRate : 48000, std::memory_order_release);
    mSlotSampleRate[0].store(finalSampleRate > 0 ? finalSampleRate : 48000, std::memory_order_release);
    bool opened = false;
    {
        std::lock_guard<std::mutex> lock(mStreamMutex);
        if (mDestroying.load(std::memory_order_acquire) || mStopping.load(std::memory_order_acquire)) {
            decoder->stop();
            return false;
        }
        mDecoders[0] = std::move(decoder);
        mLiveDecoders[0].store(mDecoders[0].get(), std::memory_order_release);
        mSlotState[0].store(static_cast<int>(SlotState::Active), std::memory_order_release);
        mSlotState[1].store(static_cast<int>(SlotState::Empty), std::memory_order_release);

        opened = openStream(finalSampleRate);
        if (opened && autoPlay && mStream) {
            mStream->requestStart();
            mIsPlaying.store(true, std::memory_order_release);
        }
    }
    if (!opened) {
        stop();
        return false;
    }
    return true;
}

bool OboeAudioPlayer::preloadNext(int fd, int64_t offset, int64_t length) {
    if (!mGaplessEnabled.load(std::memory_order_relaxed)) return false;
    if (mDestroying.load(std::memory_order_acquire) || mStopping.load(std::memory_order_acquire)) return false;

    std::lock_guard<std::mutex> lock(mStreamMutex);
    if (!mGaplessEnabled.load(std::memory_order_relaxed) ||
        mDestroying.load(std::memory_order_acquire) ||
        mStopping.load(std::memory_order_acquire)) {
        return false;
    }

    const int active = mActiveSlot.load(std::memory_order_acquire);
    const int standby = 1 - active;

    // Atomically claim the standby slot out of Ready -> Retiring so onAudioReady cannot flip into it
    // while we replace its decoder. If it already became Active (just flipped!), abort cleanly.
    int curState = mSlotState[standby].load(std::memory_order_acquire);
    if (curState == static_cast<int>(SlotState::Active)) {
        return false;
    }
    if (curState == static_cast<int>(SlotState::Ready)) {
        if (!mSlotState[standby].compare_exchange_strong(
                curState,
                static_cast<int>(SlotState::Retiring),
                std::memory_order_acq_rel)) {
            return false;
        }
    } else {
        mSlotState[standby].store(static_cast<int>(SlotState::Retiring), std::memory_order_release);
    }

    mNextReady.store(false, std::memory_order_release);
    mLiveDecoders[standby].store(nullptr, std::memory_order_release);
    if (mDecoders[standby]) {
        std::unique_ptr<MediaCodecDecoder> oldDecoder = std::move(mDecoders[standby]);
        waitForAudioCallbacksToDrain();
        oldDecoder->stop();
    }
    mBuffers[standby]->reset();

    auto decoder = std::make_unique<MediaCodecDecoder>(fd, offset, length, mBuffers[standby].get(), 48000);
    decoder->setWsolaParams(mVarispeedMode.load(std::memory_order_relaxed) == 1,
                            mPlaybackSpeed.load(std::memory_order_relaxed));
    if (!decoder->setupExtractorAndCodec(0)) {
        mSlotState[standby].store(static_cast<int>(SlotState::Empty), std::memory_order_release);
        return false;
    }

    int sr = decoder->getSampleRate();
    mSlotDurationMs[standby].store(decoder->getDurationMs(), std::memory_order_release);
    decoder->start();

    const size_t minPreroll = static_cast<size_t>(std::max(sr, 44100)) / 12;
    for (int waitIter = 0; waitIter < 20; ++waitIter) {
        if (!mGaplessEnabled.load(std::memory_order_relaxed) ||
            mDestroying.load(std::memory_order_acquire) ||
            mStopping.load(std::memory_order_acquire)) {
            decoder->stop();
            mBuffers[standby]->reset();
            mSlotState[standby].store(static_cast<int>(SlotState::Empty), std::memory_order_release);
            return false;
        }
        if (mBuffers[standby]->getAvailableFrames() >= minPreroll || decoder->isFinished()) {
            break;
        }
        std::this_thread::sleep_for(std::chrono::milliseconds(5));
    }

    if (decoder->hadDecodeError() || (decoder->isFinished() && decoder->getDecodedFrames() == 0)) {
        LOGW("Rejecting corrupt/empty track during gapless preload");
        decoder->stop();
        mBuffers[standby]->reset();
        mSlotState[standby].store(static_cast<int>(SlotState::Empty), std::memory_order_release);
        return false;
    }

    int finalSr = decoder->getSampleRate();
    mSlotSampleRate[standby].store(finalSr > 0 ? finalSr : 48000, std::memory_order_release);
    mDecoders[standby] = std::move(decoder);
    mLiveDecoders[standby].store(mDecoders[standby].get(), std::memory_order_release);
    mSlotState[standby].store(static_cast<int>(SlotState::Ready), std::memory_order_release);
    mNextReady.store(true, std::memory_order_release);
    LOGI("Preloaded gapless next track in slot %d (%d Hz, %lld ms)",
         standby, finalSr, static_cast<long long>(mSlotDurationMs[standby].load(std::memory_order_relaxed)));
    return true;
}

void OboeAudioPlayer::clearPreloadedNext() {
    std::lock_guard<std::mutex> lock(mStreamMutex);
    const int active = mActiveSlot.load(std::memory_order_acquire);
    const int standby = 1 - active;

    int curState = mSlotState[standby].load(std::memory_order_acquire);
    if (curState == static_cast<int>(SlotState::Active)) {
        return; // Audio thread already flipped to this slot; do not touch it.
    }
    if (curState == static_cast<int>(SlotState::Ready)) {
        if (!mSlotState[standby].compare_exchange_strong(
                curState,
                static_cast<int>(SlotState::Retiring),
                std::memory_order_acq_rel)) {
            return; // Lost race to onAudioReady flip; keep the live slot intact.
        }
    } else {
        mSlotState[standby].store(static_cast<int>(SlotState::Retiring), std::memory_order_release);
    }

    mNextReady.store(false, std::memory_order_release);
    mLiveDecoders[standby].store(nullptr, std::memory_order_release);
    if (mDecoders[standby]) {
        std::unique_ptr<MediaCodecDecoder> oldDecoder = std::move(mDecoders[standby]);
        waitForAudioCallbacksToDrain();
        oldDecoder->stop();
    }
    mBuffers[standby]->reset();
    mSlotState[standby].store(static_cast<int>(SlotState::Empty), std::memory_order_release);
}

void OboeAudioPlayer::setGaplessEnabled(bool enabled) {
    mGaplessEnabled.store(enabled, std::memory_order_relaxed);
    if (!enabled) {
        clearPreloadedNext();
    }
}

void OboeAudioPlayer::setGaplessCrossfadeMs(float crossfadeMs) {
    mGaplessCrossfader.setCrossfadeMs(crossfadeMs);
}

void OboeAudioPlayer::tuneBufferSizeIfNeeded() {
    updateStreamLatencyTelemetry();
    std::unique_lock<std::mutex> lock(mStreamMutex, std::try_to_lock);
    if (!lock.owns_lock() || !mStream || mStream->getState() != oboe::StreamState::Started) {
        return;
    }
    auto xrunsRes = mStream->getXRunCount();
    const int32_t curXRuns = xrunsRes ? xrunsRes.value() : mLastObservedXRuns;
    const int32_t curUnderruns = mUnderrunCount.load(std::memory_order_relaxed);
    if (curXRuns <= mLastObservedXRuns && curUnderruns <= mLastObservedUnderruns) {
        return;
    }
    mLastObservedXRuns = std::max(mLastObservedXRuns, curXRuns);
    mLastObservedUnderruns = std::max(mLastObservedUnderruns, curUnderruns);

    const int32_t burst = std::max(1, mStream->getFramesPerBurst());
    const int32_t capacity = mStream->getBufferCapacityInFrames();
    const int32_t curBuf = mStream->getBufferSizeInFrames();
    if (capacity > 0 && curBuf < capacity) {
        const int32_t nextBuf = std::min(capacity, curBuf + burst);
        auto res = mStream->setBufferSizeInFrames(nextBuf);
        if (res) {
            LOGW("Raised Oboe buffer size %d -> %d/%d after xruns=%d underruns=%d",
                 curBuf, res.value(), capacity, curXRuns, curUnderruns);
        }
    }
}

bool OboeAudioPlayer::consumeGaplessTransition() {
    tuneBufferSizeIfNeeded();
    if (!mGaplessSwitched.exchange(false, std::memory_order_acq_rel)) {
        return false;
    }
    // Safely tear down the old finished decoder in the now-inactive slot on non-audio thread
    std::lock_guard<std::mutex> lock(mStreamMutex);
    const int oldSlot = 1 - mActiveSlot.load(std::memory_order_acquire);
    int state = mSlotState[oldSlot].load(std::memory_order_acquire);
    if (state == static_cast<int>(SlotState::Retiring)) {
        mLiveDecoders[oldSlot].store(nullptr, std::memory_order_release);
        if (mDecoders[oldSlot]) {
            std::unique_ptr<MediaCodecDecoder> oldDecoder = std::move(mDecoders[oldSlot]);
            waitForAudioCallbacksToDrain();
            oldDecoder->stop();
        }
        mBuffers[oldSlot]->reset();
        mSlotState[oldSlot].store(static_cast<int>(SlotState::Empty), std::memory_order_release);
    }
    return true;
}

void OboeAudioPlayer::start() {
    std::lock_guard<std::mutex> lock(mStreamMutex);
    int slot = mActiveSlot.load(std::memory_order_acquire);
    if (!mStream && mDecoders[slot]) {
        openStream(mDecoders[slot]->getSampleRate());
    }
    if (mStream && mStream->getState() != oboe::StreamState::Started) {
        mStream->requestStart();
    }
    if (mDecoders[slot] && mStream) {
        mIsPlaying.store(true, std::memory_order_release);
    }
}

void OboeAudioPlayer::pause() {
    mIsPlaying.store(false, std::memory_order_release);
    std::lock_guard<std::mutex> lock(mStreamMutex);
    if (mStream && mStream->getState() == oboe::StreamState::Started) {
        auto xruns = mStream->getXRunCount();
        LOGI("Pause stats: oboeXRuns=%d ringUnderruns=%d",
             xruns ? xruns.value() : -1,
             mUnderrunCount.load(std::memory_order_relaxed));
        mStream->requestPause();
    }
}

void OboeAudioPlayer::stop() {
    mStopping.store(true, std::memory_order_release);
    mIsPlaying.store(false, std::memory_order_release);
    mNextReady.store(false, std::memory_order_release);
    mGaplessSwitched.store(false, std::memory_order_release);
    {
        std::lock_guard<std::mutex> lock(mStreamMutex);
        // Stop stream AND explicitly drain any in-flight onAudioReady() callback before freeing decoders,
        // closing the Pause -> Next/Stop use-after-free window even if Oboe was mid-Pausing.
        if (mStream && mStream->getState() != oboe::StreamState::Closed &&
            mStream->getState() != oboe::StreamState::Stopped) {
            mStream->stop();
        }
        for (int s = 0; s < 2; ++s) {
            mSlotState[s].store(static_cast<int>(SlotState::Retiring), std::memory_order_release);
            mLiveDecoders[s].store(nullptr, std::memory_order_release);
        }
        waitForAudioCallbacksToDrain();
        for (int s = 0; s < 2; ++s) {
            if (mDecoders[s]) {
                mDecoders[s]->stop();
                mDecoders[s].reset();
            }
            mBuffers[s]->reset();
            mSlotState[s].store(static_cast<int>(SlotState::Empty), std::memory_order_release);
        }
    }
    mResetResampler.store(true, std::memory_order_release);
    mResetDspState.store(true, std::memory_order_release);
    mBasePositionMs.store(0, std::memory_order_release);
    mPlayedFrames.store(0, std::memory_order_release);
    mRmsLeft.store(0.0f, std::memory_order_relaxed);
    mRmsRight.store(0.0f, std::memory_order_relaxed);
    mStopping.store(false, std::memory_order_release);
}

void OboeAudioPlayer::seekTo(int64_t positionMs) {
    int64_t duration = mDurationMs.load(std::memory_order_acquire);
    int64_t target = (duration > 0) ? std::clamp(positionMs, int64_t{0}, duration) : std::max(int64_t{0}, positionMs);
    std::lock_guard<std::mutex> lock(mStreamMutex);
    int slot = mActiveSlot.load(std::memory_order_acquire);
    if (mDecoders[slot]) {
        // Set mSeekRequested BEFORE zeroing played frames so onAudioReady immediately stops
        // reading pre-seek audio from the ring buffer and never skews the new position.
        mDecoders[slot]->seekTo(target);
    }
    mBasePositionMs.store(target, std::memory_order_release);
    mPlayedFrames.store(0, std::memory_order_release);
    mResetResampler.store(true, std::memory_order_release);
    mResetDspState.store(true, std::memory_order_release);
}

void OboeAudioPlayer::setVolume(float volume) {
    if (mGainNode) {
        mGainNode->setVolume(volume);
    }
}

void OboeAudioPlayer::setBalance(float balance) {
    if (mGainNode) {
        mGainNode->setBalance(balance);
    }
}

void OboeAudioPlayer::setPlaybackSpeed(float speed) {
    float safe = std::isfinite(speed) ? std::clamp(speed, 0.5f, 2.0f) : 1.0f;
    mPlaybackSpeed.store(safe, std::memory_order_relaxed);
    const bool wsolaOn = (mVarispeedMode.load(std::memory_order_relaxed) == 1);
    for (int s = 0; s < 2; ++s) {
        if (auto* dec = mLiveDecoders[s].load(std::memory_order_acquire)) {
            dec->setWsolaParams(wsolaOn, safe);
        }
    }
}

void OboeAudioPlayer::setVarispeedMode(int mode) {
    const int clamped = (mode == 1) ? 1 : 0;
    mVarispeedMode.store(clamped, std::memory_order_relaxed);
    const float spd = mPlaybackSpeed.load(std::memory_order_relaxed);
    for (int s = 0; s < 2; ++s) {
        if (auto* dec = mLiveDecoders[s].load(std::memory_order_acquire)) {
            dec->setWsolaParams(clamped == 1, spd);
        }
    }
}

void OboeAudioPlayer::setNormalizationEnabled(bool enabled) {
    if (mNormalizerNode) {
        mNormalizerNode->setEnabled(enabled);
    }
}

void OboeAudioPlayer::setTargetLufs(float targetLufs) {
    if (mNormalizerNode) {
        mNormalizerNode->setTargetLufs(targetLufs);
    }
}

void OboeAudioPlayer::setDynamicLoudnessEnabled(bool enabled) {
    if (mDynamicLoudnessNode) {
        mDynamicLoudnessNode->setDynamicLoudnessEnabled(enabled);
    }
}

void OboeAudioPlayer::setDynamicEqEnabled(bool enabled) {
    if (mDynamicLoudnessNode) {
        mDynamicLoudnessNode->setDynamicEqEnabled(enabled);
    }
}

void OboeAudioPlayer::setDynamicEqParams(float freqHz, float thresholdDb, float ratio,
                                         float attackMs, float releaseMs, float q) {
    if (mDynamicLoudnessNode) {
        DynamicLoudnessNode::DynamicEqParams p{freqHz, thresholdDb, ratio, attackMs, releaseMs, q};
        mDynamicLoudnessNode->setDynamicEqParams(p);
    }
}

void OboeAudioPlayer::setAudioGlazeEnabled(bool enabled) {
    if (mLimiterNode) {
        mLimiterNode->setAudioGlazeEnabled(enabled);
    }
    if (mSpatializerNode) {
        mSpatializerNode->setAudioGlazeEnabled(enabled);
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

void OboeAudioPlayer::setNativeOutputSampleRate(int sampleRate) {
    if (sampleRate >= 8000 && sampleRate <= 192000) {
        mNativeOutputSampleRate.store(sampleRate, std::memory_order_release);
    }
}

int64_t OboeAudioPlayer::getCurrentPositionMs() const {
    int sr = mDecoderSampleRate.load(std::memory_order_acquire);
    if (sr <= 0) sr = mSampleRate.load(std::memory_order_acquire);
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
    std::lock_guard<std::mutex> lock(mStreamMutex);
    int slot = mActiveSlot.load(std::memory_order_acquire);
    return mDecoders[slot] && mDecoders[slot]->isFinished() && mBuffers[slot]->getAvailableFrames() == 0;
}

int OboeAudioPlayer::getAudioSessionId() const {
    std::lock_guard<std::mutex> lock(mStreamMutex);
    return mStream ? static_cast<int>(mStream->getSessionId()) : 0;
}

void OboeAudioPlayer::getOutputRms(float& outLeft, float& outRight) const {
    outLeft = mRmsLeft.load(std::memory_order_relaxed);
    outRight = mRmsRight.load(std::memory_order_relaxed);
}

oboe::DataCallbackResult OboeAudioPlayer::onAudioReady(oboe::AudioStream* audioStream,
                                                       void* audioData,
                                                       int32_t numFrames) {
    if (!audioStream || !audioData || numFrames <= 0) {
        return oboe::DataCallbackResult::Continue;
    }

    const uint64_t probeStartNs = monotonicRawNs();
    mLastFramesPerCallback.store(numFrames, std::memory_order_relaxed);

    int32_t numChannels = audioStream->getChannelCount();
    if (numChannels <= 0) {
        return oboe::DataCallbackResult::Continue;
    }

    struct CallbackDepthGuard {
        std::atomic<int32_t>& depth;
        explicit CallbackDepthGuard(std::atomic<int32_t>& d) : depth(d) {
            depth.fetch_add(1, std::memory_order_acq_rel);
        }
        ~CallbackDepthGuard() {
            depth.fetch_sub(1, std::memory_order_acq_rel);
        }
    } depthGuard(mCallbackDepth);
    ScopedFlushDenormals ftzGuard;

    auto* floatData = static_cast<float*>(audioData);
    int32_t offset = 0;
    while (offset < numFrames) {
        int32_t chunk = std::min(kMaxChunkFrames, numFrames - offset);
        renderAudioChunk(floatData + static_cast<size_t>(offset) * static_cast<size_t>(numChannels), chunk, numChannels);
        offset += chunk;
    }

    const uint64_t probeEndNs = monotonicRawNs();
    const uint64_t durUs = (probeEndNs > probeStartNs) ? ((probeEndNs - probeStartNs) / 1000ULL) : 0ULL;
    mCallbackProbe.recordAudioThread(durUs);

    return oboe::DataCallbackResult::Continue;
}

void OboeAudioPlayer::renderAudioChunk(float* outData, int32_t numFrames, int32_t numChannels) {
    const int32_t totalOutSamples = numFrames * numChannels;
    float* floatData = (numChannels == 2) ? outData : mStereoScratch.data();
    const int32_t stereoSamples = numFrames * 2;

    if (mResetResampler.exchange(false, std::memory_order_acq_rel)) {
        mResampleCachedFrames = 0;
        mResamplePhase = 0.0;
    }
    if (mResetDspState.exchange(false, std::memory_order_acq_rel)) {
        mDspChain.resetAll();
        mGaplessCrossfader.reset();
    }

    int activeSlot = mActiveSlot.load(std::memory_order_acquire);
    MediaCodecDecoder* activeDecoder = mLiveDecoders[activeSlot].load(std::memory_order_acquire);
    auto* activeBuf = mBuffers[activeSlot].get();

    if (mStopping.load(std::memory_order_acquire) ||
        !mIsPlaying.load(std::memory_order_acquire) ||
        !activeDecoder ||
        activeDecoder->isSeekPending()) {
        if (activeDecoder && activeDecoder->isSeekPending()) {
            mResampleCachedFrames = 0;
            mResamplePhase = 0.0;
        }
        std::fill(outData, outData + totalOutSamples, 0.0f);
        mRmsLeft.store(0.0f, std::memory_order_relaxed);
        mRmsRight.store(0.0f, std::memory_order_relaxed);
        return;
    }

    // Sync dynamic decoder sample rate (e.g. HE-AAC / SBR reporting 24 kHz in header then 48 kHz after decode)
    const int liveDecSr = activeDecoder->getSampleRate();
    const int prevDecSr = mDecoderSampleRate.load(std::memory_order_relaxed);
    if (liveDecSr > 0 && liveDecSr != prevDecSr) {
        // Fold already-played frames into mBasePositionMs before changing sample rate so position never jumps
        if (prevDecSr > 0) {
            const int64_t played = mPlayedFrames.exchange(0, std::memory_order_acq_rel);
            if (played > 0) {
                const int64_t deltaMs = (played * 1000LL) / prevDecSr;
                mBasePositionMs.fetch_add(deltaMs, std::memory_order_acq_rel);
            }
        }
        mDecoderSampleRate.store(liveDecSr, std::memory_order_release);
    }

    const bool wsolaMode = (mVarispeedMode.load(std::memory_order_relaxed) == 1);
    const float baseSpeed = wsolaMode ? 1.0f : std::clamp(mPlaybackSpeed.load(std::memory_order_relaxed), 0.5f, 2.0f);
    const float dopplerScale = mSpatializerNode ? mSpatializerNode->getDopplerScale() : 1.0f;
    const float speed = std::clamp(baseSpeed * dopplerScale, 0.5f, 2.0f);
    const int decSr = mDecoderSampleRate.load(std::memory_order_relaxed);
    const int outSr = mSampleRate.load(std::memory_order_relaxed);
    const double srRatio = (decSr > 0 && outSr > 0)
        ? (static_cast<double>(decSr) / static_cast<double>(outSr))
        : 1.0;
    const double effectiveStep = static_cast<double>(speed) * srRatio;

    bool gaplessFlippedInBlock = false;
    bool gaplessRateChanged = false;
    int newTrackSr = decSr;
    size_t newTrackFramesRead = 0;

    // Helper: try flipping atomically from finished active slot to preloaded standby slot
    auto tryGaplessFlip = [&]() -> bool {
        if (!activeDecoder || !activeBuf) return false;
        const int fadeFrames = mGaplessCrossfader.getCrossfadeFrames();
        const size_t availFrames = activeBuf->getAvailableFrames();
        const bool readyToTrigger = activeDecoder->isFinished() &&
            (availFrames == 0 || (fadeFrames > 0 && availFrames <= static_cast<size_t>(fadeFrames)));
        if (!readyToTrigger) return false;
        if (!mGaplessEnabled.load(std::memory_order_relaxed)) return false;
        if (mStopping.load(std::memory_order_acquire)) return false;

        int nextSlot = 1 - activeSlot;
        int expected = static_cast<int>(SlotState::Ready);
        if (!mSlotState[nextSlot].compare_exchange_strong(
                expected,
                static_cast<int>(SlotState::Active),
                std::memory_order_acq_rel)) {
            return false;
        }
        MediaCodecDecoder* nextDec = mLiveDecoders[nextSlot].load(std::memory_order_acquire);
        if (!nextDec) {
            mSlotState[nextSlot].store(static_cast<int>(SlotState::Empty), std::memory_order_release);
            return false;
        }
        // Capture remaining outgoing tail into GaplessCrossfader before switching buffers (0 ms = pure gapless)
        if (fadeFrames > 0 && availFrames > 0) {
            mGaplessCrossfader.armCrossfadeFromTail(activeBuf);
        } else {
            mGaplessCrossfader.reset();
        }
        mNextReady.store(false, std::memory_order_release);
        int oldSlot = activeSlot;
        int nextSr = mSlotSampleRate[nextSlot].load(std::memory_order_acquire);
        int liveNextSr = nextDec->getSampleRate();
        if (liveNextSr > 0) nextSr = liveNextSr;
        if (nextSr <= 0) nextSr = 48000;

        mActiveSlot.store(nextSlot, std::memory_order_release);
        mSlotState[oldSlot].store(static_cast<int>(SlotState::Retiring), std::memory_order_release);
        activeSlot = nextSlot;
        activeDecoder = nextDec;
        activeBuf = mBuffers[activeSlot].get();
        mDurationMs.store(mSlotDurationMs[activeSlot].load(std::memory_order_acquire), std::memory_order_release);
        mDecoderSampleRate.store(nextSr, std::memory_order_release);
        mBasePositionMs.store(0, std::memory_order_release);
        mPlayedFrames.store(0, std::memory_order_release);
        mGaplessSwitched.store(true, std::memory_order_release);
        if (mNormalizerNode) {
            mNormalizerNode->onTrackBoundary();
        }
        gaplessFlippedInBlock = true;
        gaplessRateChanged = (nextSr != decSr);
        newTrackSr = nextSr;
        newTrackFramesRead = 0;
        return true;
    };

    // Helper: read stereo frames from active ring buffer, seamlessly flipping to preloaded next track on exact EOS sample
    auto readGaplessAware = [&](float* dst, size_t count, int32_t ch, bool allowSameBlockFill) -> size_t {
        // Trigger crossfade early when outgoing tail enters the configured crossfade window
        if (ch == 2 && mGaplessCrossfader.getCrossfadeFrames() > 0 && !mGaplessCrossfader.isFading()) {
            tryGaplessFlip();
        }
        size_t got = activeBuf->read(dst, count, ch);
        if (ch == 2 && got > 0 && mGaplessCrossfader.isFading()) {
            mGaplessCrossfader.applyToIncomingStereo(dst, static_cast<int>(got));
        }
        if (got < count && tryGaplessFlip()) {
            // Only stitch Track 2 samples directly into the same input buffer when sample rates match;
            // if rates differ (e.g. 44.1 kHz <-> 48 kHz or 96 kHz), caller renders the remainder at Track 2's exact ratio.
            if (allowSameBlockFill && activeBuf && !gaplessRateChanged) {
                size_t more = activeBuf->read(dst + got * static_cast<size_t>(ch), count - got, ch);
                if (ch == 2 && more > 0 && mGaplessCrossfader.isFading()) {
                    mGaplessCrossfader.applyToIncomingStereo(dst + got * 2, static_cast<int>(more));
                }
                newTrackFramesRead = more;
                got += more;
            }
        }
        return got;
    };

    // Helper: render `outCount` stereo frames from the newly-flipped Track 2 at its exact sample rate & speed,
    // ensuring zero silence frames or boundary clicks when crossing e.g. 44.1 kHz <-> 48 kHz <-> 96 kHz.
    auto renderFlippedTail = [&](float* outPtr, int32_t outCount) {
        if (outCount <= 0 || !activeBuf) return;
        const double tailRatio = (newTrackSr > 0 && outSr > 0)
            ? (static_cast<double>(newTrackSr) / static_cast<double>(outSr))
            : 1.0;
        const double tailStep = static_cast<double>(speed) * tailRatio;
        mResampleCachedFrames = 0;
        mResamplePhase = 0.0;

        if (std::fabs(tailStep - 1.0) < 1e-4) {
            size_t got = activeBuf->read(outPtr, static_cast<size_t>(outCount), 2);
            mPlayedFrames.store(static_cast<int64_t>(got), std::memory_order_release);
            if (static_cast<int32_t>(got) < outCount) {
                std::fill(outPtr + got * 2, outPtr + static_cast<size_t>(outCount) * 2, 0.0f);
            }
            return;
        }

        size_t need = static_cast<size_t>(std::ceil(static_cast<double>(outCount) * tailStep)) + 2;
        if (need > kResampleCapacityFrames) need = kResampleCapacityFrames;
        size_t got = activeBuf->read(mResampleBuf.data(), need, 2);
        mResampleCachedFrames = got;
        for (int32_t i = 0; i < outCount; ++i) {
            size_t idx = static_cast<size_t>(mResamplePhase);
            float frac = static_cast<float>(mResamplePhase - static_cast<double>(idx));
            float l = 0.0f;
            float r = 0.0f;
            if (idx + 1 < mResampleCachedFrames) {
                const float* p0 = &mResampleBuf[idx * 2];
                const float* p1 = &mResampleBuf[(idx + 1) * 2];
                l = p0[0] + (p1[0] - p0[0]) * frac;
                r = p0[1] + (p1[1] - p0[1]) * frac;
                mResamplePhase += tailStep;
            } else if (idx < mResampleCachedFrames) {
                l = mResampleBuf[idx * 2];
                r = mResampleBuf[idx * 2 + 1];
                mResamplePhase += tailStep;
            }
            outPtr[i * 2] = l;
            outPtr[i * 2 + 1] = r;
        }
        size_t consumed = std::min(static_cast<size_t>(mResamplePhase), mResampleCachedFrames);
        if (consumed > 0) {
            size_t remaining = mResampleCachedFrames - consumed;
            if (remaining > 0) {
                std::memmove(mResampleBuf.data(),
                             mResampleBuf.data() + consumed * 2,
                             remaining * 2 * sizeof(float));
            }
            mResampleCachedFrames = remaining;
            mResamplePhase -= static_cast<double>(consumed);
        }
        mPlayedFrames.store(static_cast<int64_t>(consumed), std::memory_order_release);
    };

    if (std::fabs(effectiveStep - 1.0) < 1e-4) {
        // Fast 1.0x path: flush any leftover cached resample frames first, then read directly
        size_t written = 0;
        if (mResampleCachedFrames > 0) {
            size_t take = std::min(mResampleCachedFrames, static_cast<size_t>(numFrames));
            std::memcpy(floatData, mResampleBuf.data(), take * 2 * sizeof(float));
            size_t rem = mResampleCachedFrames - take;
            if (rem > 0) {
                std::memmove(mResampleBuf.data(), mResampleBuf.data() + take * 2, rem * 2 * sizeof(float));
            }
            mResampleCachedFrames = rem;
            mResamplePhase = 0.0;
            written = take;
            mPlayedFrames.fetch_add(static_cast<int64_t>(take), std::memory_order_relaxed);
        }

        size_t need = static_cast<size_t>(numFrames) - written;
        size_t framesRead = (need > 0)
            ? readGaplessAware(floatData + written * 2, need, 2, true)
            : 0;
        size_t totalWritten = written + framesRead;

        if (gaplessFlippedInBlock && gaplessRateChanged &&
            static_cast<int32_t>(totalWritten) < numFrames) {
            // Immediately stitch Track 2 at its exact sample rate with zero silence gap
            renderFlippedTail(floatData + totalWritten * 2, numFrames - static_cast<int32_t>(totalWritten));
            totalWritten = static_cast<size_t>(numFrames);
        } else if (gaplessFlippedInBlock) {
            mPlayedFrames.store(static_cast<int64_t>(newTrackFramesRead), std::memory_order_release);
        } else {
            mPlayedFrames.fetch_add(static_cast<int64_t>(framesRead), std::memory_order_relaxed);
        }

        if (static_cast<int32_t>(totalWritten) < numFrames) {
            if (activeDecoder && !activeDecoder->isFinished()) {
                mUnderrunCount.fetch_add(1, std::memory_order_relaxed);
            }
            std::fill(floatData + (totalWritten * 2),
                      floatData + stereoSamples,
                      0.0f);
        }
    } else {
        // Zero-allocation linear resampler for both varispeed (0.5x-2.0x) and DAC/track sample-rate mismatch
        const double step = effectiveStep;
        size_t neededFrames = static_cast<size_t>(std::ceil(mResamplePhase + static_cast<double>(numFrames) * step)) + 2;
        if (neededFrames > kResampleCapacityFrames) {
            neededFrames = kResampleCapacityFrames;
        }
        const size_t prevCached = mResampleCachedFrames;
        if (mResampleCachedFrames < neededFrames) {
            size_t toRead = neededFrames - mResampleCachedFrames;
            // Avoid mixing Track 2 into Track 1's resample cache when sample rates differ
            size_t got = readGaplessAware(
                mResampleBuf.data() + mResampleCachedFrames * 2,
                toRead,
                2,
                prevCached == 0
            );
            mResampleCachedFrames += got;
            if (got < toRead && activeDecoder && !activeDecoder->isFinished()) {
                mUnderrunCount.fetch_add(1, std::memory_order_relaxed);
            }
        }

        bool tailRenderedInBlock = false;
        for (int32_t i = 0; i < numFrames; ++i) {
            size_t idx = static_cast<size_t>(mResamplePhase);
            float frac = static_cast<float>(mResamplePhase - static_cast<double>(idx));
            if (idx + 1 < mResampleCachedFrames) {
                const float* p0 = &mResampleBuf[idx * 2];
                const float* p1 = &mResampleBuf[(idx + 1) * 2];
                floatData[i * 2] = p0[0] + (p1[0] - p0[0]) * frac;
                floatData[i * 2 + 1] = p0[1] + (p1[1] - p0[1]) * frac;
                mResamplePhase += step;
            } else if (idx < mResampleCachedFrames) {
                floatData[i * 2] = mResampleBuf[idx * 2];
                floatData[i * 2 + 1] = mResampleBuf[idx * 2 + 1];
                mResamplePhase += step;
            } else {
                // Track 1 cache exhausted mid-block! If we flipped (or can flip now) to a different sample rate,
                // render the rest of this block directly from Track 2 at its exact step.
                if (gaplessFlippedInBlock || tryGaplessFlip()) {
                    renderFlippedTail(floatData + i * 2, numFrames - i);
                    tailRenderedInBlock = true;
                } else {
                    std::fill(floatData + i * 2, floatData + numFrames * 2, 0.0f);
                }
                break;
            }
        }

        if (!tailRenderedInBlock) {
            size_t consumed = std::min(static_cast<size_t>(mResamplePhase), mResampleCachedFrames);
            if (consumed > 0) {
                size_t remaining = mResampleCachedFrames - consumed;
                if (remaining > 0) {
                    std::memmove(mResampleBuf.data(),
                                 mResampleBuf.data() + consumed * 2,
                                 remaining * 2 * sizeof(float));
                }
                mResampleCachedFrames = remaining;
                mResamplePhase -= static_cast<double>(consumed);
            }
            if (gaplessFlippedInBlock && gaplessRateChanged) {
                // Track 1 finished filling this block using its remaining cached frames;
                // flush any tiny leftover sub-frame tail cleanly so Track 2 starts at 0:00 next block.
                if (mResampleCachedFrames <= 2) {
                    mResampleCachedFrames = 0;
                    mResamplePhase = 0.0;
                }
                mPlayedFrames.store(0, std::memory_order_release);
            } else if (gaplessFlippedInBlock) {
                // Only count Track 2 frames consumed, never Track 1's drained tail
                size_t newConsumed = (consumed > prevCached) ? std::min(consumed - prevCached, newTrackFramesRead) : 0;
                mPlayedFrames.store(static_cast<int64_t>(newConsumed), std::memory_order_release);
            } else if (consumed > 0) {
                mPlayedFrames.fetch_add(static_cast<int64_t>(consumed), std::memory_order_relaxed);
            }
        }
    }

    mDspChain.process(floatData, numFrames, 2);

    float sumSqL = 0.0f;
    float sumSqR = 0.0f;
    for (int32_t i = 0; i < numFrames; ++i) {
        float rawL = floatData[i * 2];
        float rawR = floatData[i * 2 + 1];
        float l = std::isfinite(rawL) ? std::clamp(rawL, -1.0f, 1.0f) : 0.0f;
        float r = std::isfinite(rawR) ? std::clamp(rawR, -1.0f, 1.0f) : 0.0f;
        sumSqL += l * l;
        sumSqR += r * r;

        if (numChannels == 2) {
            outData[i * 2] = l;
            outData[i * 2 + 1] = r;
        } else if (numChannels == 1) {
            outData[i] = 0.5f * (l + r);
        } else {
            float* frame = outData + i * numChannels;
            frame[0] = l;
            frame[1] = r;
            for (int32_t ch = 2; ch < numChannels; ++ch) {
                frame[ch] = 0.0f;
            }
        }
    }

    if (numFrames > 0) {
        float invN = 1.0f / static_cast<float>(numFrames);
        mRmsLeft.store(std::sqrt(sumSqL * invN), std::memory_order_relaxed);
        mRmsRight.store(std::sqrt(sumSqR * invN), std::memory_order_relaxed);
    }
}

#ifdef __ANDROID__
bool OboeAudioPlayer::initSpatialAssets(AAssetManager* assetMgr) {
    if (mSpatializerNode) {
        int sr = mSampleRate.load(std::memory_order_acquire);
        return mSpatializerNode->init(assetMgr, 2048, sr > 0 ? sr : 48000);
    }
    return false;
}
#endif

} // namespace arbiter
