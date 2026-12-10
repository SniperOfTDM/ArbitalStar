#pragma once

#include "../dsp/DspChain.h"
#include "../dsp/dynamics/GainNode.h"
#include "../dsp/dynamics/Limiter.h"
#include "../dsp/eq/EqualizerNode.h"
#include "../dsp/spatial/SpatializerNode.h"
#include "MediaCodecDecoder.h"
#include "RingAudioBuffer.h"
#include <atomic>
#include <cstdint>
#include <memory>
#include <oboe/Oboe.h>

namespace arbiter {

class OboeAudioPlayer : public oboe::AudioStreamDataCallback, public oboe::AudioStreamErrorCallback {
public:
    OboeAudioPlayer();
    ~OboeAudioPlayer() override;

    bool load(int fd, int64_t offset, int64_t length, int64_t startPositionMs, bool autoPlay);
    void start();
    void pause();
    void stop();
    void seekTo(int64_t positionMs);
    void setVolume(float volume);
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
    bool openStream(int sampleRate = 48000);
    void closeStream();

    std::shared_ptr<oboe::AudioStream> mStream;
    std::atomic<bool> mIsPlaying{false};
    std::atomic<int> mSampleRate{48000};
    std::atomic<int64_t> mDurationMs{0};
    std::atomic<int64_t> mBasePositionMs{0};
    std::atomic<int64_t> mPlayedFrames{0};
    std::atomic<float> mRmsLeft{0.0f};
    std::atomic<float> mRmsRight{0.0f};
    std::atomic<int32_t> mUnderrunCount{0};

    std::unique_ptr<RingAudioBuffer> mAudioBuffer;
    std::unique_ptr<MediaCodecDecoder> mDecoder;

    DspChain mDspChain;
    GainNode* mGainNode = nullptr;
    EqualizerNode* mEqualizerNode = nullptr;
    SpatializerNode* mSpatializerNode = nullptr;
    Limiter* mLimiterNode = nullptr;
};

} // namespace arbiter
