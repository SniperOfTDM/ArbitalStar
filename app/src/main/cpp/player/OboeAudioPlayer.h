#pragma once

#include "../dsp/DspChain.h"
#include "../dsp/dynamics/GainNode.h"
#include "../dsp/dynamics/Limiter.h"
#include "../dsp/dynamics/NormalizerNode.h"
#include "../dsp/eq/EqualizerNode.h"
#include "../dsp/spatial/SpatializerNode.h"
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
    bool consumeGaplessTransition();
    void start();
    void pause();
    void stop();
    void seekTo(int64_t positionMs);
    void setVolume(float volume);
    void setBalance(float balance);
    void setPlaybackSpeed(float speed);
    void setNormalizationEnabled(bool enabled);
    void setAudioGlazeEnabled(bool enabled);
    void setEqEnabled(bool enabled);
    void setEqBandLevel(int bandIndex, float levelDb);

    int64_t getCurrentPositionMs() const;
    int64_t getDurationMs() const;
    bool isPlaying() const { return mIsPlaying.load(std::memory_order_acquire); }
    bool isTrackFinished() const;
    int getAudioSessionId() const;

    void getOutputRms(float& outLeft, float& outRight) const;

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
    std::atomic<int> mDecoderSampleRate{48000};
    std::atomic<int64_t> mDurationMs{0};
    std::atomic<int64_t> mBasePositionMs{0};
    std::atomic<int64_t> mPlayedFrames{0};
    std::atomic<float> mRmsLeft{0.0f};
    std::atomic<float> mRmsRight{0.0f};
    std::atomic<int32_t> mUnderrunCount{0};
    int32_t mLastObservedXRuns = 0;
    int32_t mLastObservedUnderruns = 0;
    std::atomic<float> mPlaybackSpeed{1.0f};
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

    DspChain mDspChain;
    GainNode* mGainNode = nullptr;
    EqualizerNode* mEqualizerNode = nullptr;
    SpatializerNode* mSpatializerNode = nullptr;
    NormalizerNode* mNormalizerNode = nullptr;
    Limiter* mLimiterNode = nullptr;
};

} // namespace arbiter
