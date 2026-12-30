// Copyright (c) 2026 SniperOfTDM. All rights reserved.
// See LICENSE at the repository root.

#pragma once

#include "../dsp/DspChain.h"
#include "../dsp/dynamics/GainNode.h"
#include "../dsp/dynamics/Limiter.h"
#include "../dsp/dynamics/NormalizerNode.h"
#include "../dsp/eq/DynamicLoudnessNode.h"
#include "../dsp/eq/EqualizerNode.h"
#include "../dsp/spatial/SpatializerNode.h"
#include "GaplessCrossfader.h"
#include "MediaCodecDecoder.h"
#include "RingAudioBuffer.h"
#include <atomic>
#include <cstdint>
#include <memory>
#include <mutex>
#include <oboe/Oboe.h>
#include <vector>

namespace arbiter {

class OboeAudioPlayer : public oboe::AudioStreamDataCallback, public oboe::AudioStreamErrorCallback {
public:
    OboeAudioPlayer();
    ~OboeAudioPlayer() override;

    bool load(int fd, int64_t offset, int64_t length, int64_t startPositionMs, bool autoPlay);
    bool preloadNext(int fd, int64_t offset, int64_t length);
    void clearPreloadedNext();
    void setGaplessEnabled(bool enabled);
    void setGaplessCrossfadeMs(float crossfadeMs); // 0 .. 200 ms (default 5 ms; 0 = pure gapless)
    bool consumeGaplessTransition();
    void start();
    void pause();
    void stop();
    void seekTo(int64_t positionMs);
    void setVolume(float volume);
    void setBalance(float balance);
    void setPlaybackSpeed(float speed);
    void setVarispeedMode(int mode); // 0 = simple_resample (default), 1 = wsola
    void setNormalizationEnabled(bool enabled);
    void setTargetLufs(float targetLufs); // -30 .. 0 LUFS (default -16)
    void setDynamicLoudnessEnabled(bool enabled);
    void setDynamicEqEnabled(bool enabled);
    void setDynamicEqParams(float freqHz, float thresholdDb, float ratio, float attackMs, float releaseMs, float q);
    void setAudioGlazeEnabled(bool enabled);
    void setEqEnabled(bool enabled);
    void setEqBandLevel(int bandIndex, float levelDb);
    void setNativeOutputSampleRate(int sampleRate);

    int64_t getCurrentPositionMs() const;
    int64_t getDurationMs() const;
    bool isPlaying() const { return mIsPlaying.load(std::memory_order_acquire); }
    bool isTrackFinished() const;
    int getAudioSessionId() const;

    void getOutputRms(float& outLeft, float& outRight) const;

    // Q0.1 - Q0.3: Lock-free audio callback jitter probe & stream telemetry
    struct CallbackProbe {
        static constexpr int kNumBuckets = 256;       // 50 us per bucket (0 .. 12,750+ us)
        static constexpr uint32_t kBucketWidthUs = 50;
        static constexpr uint32_t kSnapshotCadence = 256;

        struct Snapshot {
            uint32_t buckets[kNumBuckets]{};
            uint64_t totalCallbacks = 0;
            uint64_t overrunCount = 0;
            uint32_t maxUs = 0;
            uint32_t budgetUs = 5333;
        };

        Snapshot snapshots[2]{};
        std::atomic<int> publishedIndex{0};
        std::atomic<uint64_t> overrunCount{0};
        std::atomic<uint32_t> callbackBudgetUs{5333};

        // Audio-thread-only accumulator state (no locks, no allocations, no floats)
        uint32_t accBuckets[kNumBuckets]{};
        uint64_t accTotal = 0;
        uint32_t accMaxUs = 0;
        uint32_t cbSincePublish = 0;
        int writeIndex = 1;

        void reset(uint32_t budgetUs);
        void recordAudioThread(uint64_t durUs);
    };

    struct DspTelemetry {
        float cbP50Us = 0.0f;
        float cbP95Us = 0.0f;
        float cbP99Us = 0.0f;
        float cbP999Us = 0.0f;
        float cbMaxUs = 0.0f;
        uint64_t cbOverruns = 0;
        uint64_t hrirTotalRefreshes = 0;
        uint64_t hrirAudioThreadRefreshes = 0;
        uint64_t hrirWorkerRefreshes = 0;
        float hrirCrossfadeActivePct = 0.0f;
        int hrirActiveIrLength = 128;
        int hrirRefreshSource = 0;
        float streamLatencyMs = 0.0f;
        int32_t xRunCount = 0;
        int32_t streamSampleRate = 48000;
        int32_t framesPerCallback = 0;
        int32_t bufferSizeFrames = 0;
        int64_t outputLatencyNs = 0;
        float headSensorAgeMs = 0.0f;
        float headLatencyMs = 0.0f;
        float headPredictionOffsetMs = 0.0f;
        float headPredictionHorizonMs = 0.0f;
        bool headPredictionActive = false;
        float headMagnetometerCorrectionDeg = 0.0f;
        float loudnessIntegratedLufs = -70.0f;
        float loudnessTruePeakDbtp = -120.0f;
        float loudnessLraLu = 0.0f;
    };

    DspTelemetry getDspTelemetry() const;
    int64_t getOutputLatencyNs() const { return mOutputLatencyNs.load(std::memory_order_relaxed); }

    SpatializerNode* getSpatializerNode() { return mSpatializerNode; }

#ifdef __ANDROID__
    bool initSpatialAssets(AAssetManager* assetMgr);
#endif

    oboe::DataCallbackResult onAudioReady(oboe::AudioStream* audioStream,
                                          void* audioData,
                                          int32_t numFrames) override;
    void onErrorAfterClose(oboe::AudioStream* audioStream, oboe::Result error) override;

private:
    void renderAudioChunk(float* floatData, int32_t numFrames, int32_t numChannels);
    enum class SlotState : int {
        Empty = 0,
        Ready = 1,
        Active = 2,
        Retiring = 3
    };

    bool openStream(int sampleRate = 48000);
    void closeStream();
    void tuneBufferSizeIfNeeded();
    void waitForAudioCallbacksToDrain() const;
    void waitForErrorCallbacksToDrain() const;

    mutable std::mutex mStreamMutex;
    std::shared_ptr<oboe::AudioStream> mStream;
    std::atomic<bool> mIsPlaying{false};
    std::atomic<bool> mStopping{false};
    std::atomic<bool> mDestroying{false};
    std::atomic<int32_t> mCallbackDepth{0};
    std::atomic<int32_t> mErrorCallbackDepth{0};
    std::atomic<int> mSampleRate{48000};
    std::atomic<int> mNativeOutputSampleRate{48000};
    std::atomic<int> mDecoderSampleRate{48000};
    std::atomic<int64_t> mDurationMs{0};
    std::atomic<int64_t> mBasePositionMs{0};
    std::atomic<int64_t> mPlayedFrames{0};
    std::atomic<float> mRmsLeft{0.0f};
    std::atomic<float> mRmsRight{0.0f};
    std::atomic<int32_t> mUnderrunCount{0};
    int32_t mLastObservedXRuns = 0;
    int32_t mLastObservedUnderruns = 0;
    CallbackProbe mCallbackProbe;
    std::atomic<int64_t> mOutputLatencyNs{0};
    std::atomic<int32_t> mLastFramesPerCallback{0};
    std::atomic<int32_t> mLastBufferSizeFrames{0};
    std::atomic<int32_t> mLastXRunCount{0};
    void* mAdpfLib = nullptr;
    void* mAdpfSession = nullptr;
    void initAdpfSessionIfSupported(int64_t targetDurationNs);
    void closeAdpfSession();
    void updateStreamLatencyTelemetry();
    std::atomic<float> mPlaybackSpeed{1.0f};
    std::atomic<int> mVarispeedMode{0}; // 0 = simple_resample, 1 = wsola
    std::atomic<bool> mResetResampler{false};
    std::atomic<bool> mResetDspState{false};
    std::atomic<bool> mGaplessEnabled{true};
    std::atomic<int> mActiveSlot{0};
    std::atomic<bool> mNextReady{false};
    std::atomic<bool> mGaplessSwitched{false};
    std::atomic<int> mSlotState[2] = {0, 0};
    std::atomic<MediaCodecDecoder*> mLiveDecoders[2] = {nullptr, nullptr};
    std::atomic<int64_t> mSlotDurationMs[2] = {0, 0};
    std::atomic<int> mSlotSampleRate[2] = {48000, 48000};

    // Audio-thread-only pre-allocated stereo frame cache for varispeed & DAC rate resampling
    static constexpr int32_t kMaxChunkFrames = 2048;
    static constexpr size_t kResampleCapacityFrames = 16384;
    std::vector<float> mResampleBuf;
    std::vector<float> mStereoScratch;
    size_t mResampleCachedFrames = 0;
    double mResamplePhase = 0.0;

    std::unique_ptr<RingAudioBuffer> mBuffers[2];
    std::unique_ptr<MediaCodecDecoder> mDecoders[2];
    GaplessCrossfader mGaplessCrossfader;

    DspChain mDspChain;
    GainNode* mGainNode = nullptr;
    EqualizerNode* mEqualizerNode = nullptr;
    DynamicLoudnessNode* mDynamicLoudnessNode = nullptr;
    SpatializerNode* mSpatializerNode = nullptr;
    NormalizerNode* mNormalizerNode = nullptr;
    Limiter* mLimiterNode = nullptr;
};

} // namespace arbiter
