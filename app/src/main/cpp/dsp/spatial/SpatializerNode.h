#pragma once

#include "../AudioProcessorNode.h"
#include "HrtfDatabase.h"
#include <array>
#include <atomic>
#include <vector>
#ifdef __ANDROID__
#include <android/asset_manager.h>
#endif

namespace arbiter {

struct SphericalCoord {
    float azimuthDeg;
    float elevationDeg;
    float distance;
};

SphericalCoord cartesianToSpherical(float x, float y, float z);

class SpatializerNode : public AudioProcessorNode {
public:
    SpatializerNode();
    ~SpatializerNode() override = default;

#ifdef __ANDROID__
    bool init(AAssetManager* assetManager, int maxBlockSize, int sampleRate,
              const char* assetPath = "hrtf/kemar_full.bin");
#endif
    bool initFromFile(const char* path, int maxBlockSize, int sampleRate);

    void process(float* buffer, int32_t numFrames, int32_t numChannels) override;
    void configure(int32_t sampleRate, int32_t channels) override;

    void setPosition(float x, float y, float z);
    void setSphericalPosition(float azimuthDeg, float elevationDeg, float distance);
    void setSpatializerEnabled(bool enabled);
    void notifyOutputDeviceType(int type);

    void getPosition(float& x, float& y, float& z) const;
    bool isHrtfLoaded() const;

    float getDistanceGain(float distance) const;
    float getDistanceLowpassAlpha(float distance) const;

private:
    void prepareBuffers(int maxBlockSize, int sampleRate);
    void resetFilterStates();

    HrtfDatabase mHrtfDb;

    static constexpr int kIrLength = 128;
    static constexpr int kRoomDelaySize = 2048; // power-of-two ring for early room reflections

    // Doubled contiguous mono history so 128-tap FIR convolution reads linearly without modulo
    std::array<float, kIrLength * 2> mMonoHistory{};
    int mHistIdx = 0;

    // Time-reversed active & target HRIR taps for SIMD-friendly dot product + C0 crossfade
    std::array<float, kIrLength> mRevIrActiveL{};
    std::array<float, kIrLength> mRevIrActiveR{};
    std::array<float, kIrLength> mRevIrTargetL{};
    std::array<float, kIrLength> mRevIrTargetR{};
    std::array<float, kIrLength> mTempLeftIr{};
    std::array<float, kIrLength> mTempRightIr{};

    // Early acoustic room reflection taps (gives out-of-head 3D spaciousness without mud)
    std::array<float, kRoomDelaySize> mRoomDelayL{};
    std::array<float, kRoomDelaySize> mRoomDelayR{};
    int mRoomDelayIdx = 0;

    int mCrossfadeFramesLeft = 0;
    int mCrossfadeFramesTotal = 0;

    std::atomic<float> mPosX{0.0f};
    std::atomic<float> mPosY{0.0f};
    std::atomic<float> mPosZ{-1.0f}; // Front center (azimuth 0, elevation 0, distance 1)
    std::atomic<bool> mSpatializerEnabled{false};
    std::atomic<int> mDeviceType{0};
    std::atomic<bool> mHrtfLoaded{false};

    float mLastAzimuth = -1000.0f;
    float mLastElevation = -1000.0f;

    float mLowpassStateL = 0.0f;
    float mLowpassStateR = 0.0f;
    float mRoomLpL = 0.0f;
    float mRoomLpR = 0.0f;

    bool mWasActive = false;
    int mBypassCrossfadeFramesLeft = 0;
    int mBypassCrossfadeFramesTotal = 0;

    int mSampleRate = 48000;
};

} // namespace arbiter
