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

// Fixed-pole 2nd-order constant-skirt bandpass used for click-free parallel elevation shelving
struct FixedBandpass {
    float b0 = 0.0f;
    float b2 = 0.0f;
    float a1 = 0.0f;
    float a2 = 0.0f;
    float z1 = 0.0f;
    float z2 = 0.0f;

    void configure(float centerHz, float q, float sampleRate);
    void reset() { z1 = 0.0f; z2 = 0.0f; }
    inline float process(float x) {
        float y = b0 * x + z1;
        z1 = z2 - a1 * y;
        z2 = b2 * x - a2 * y;
        return y;
    }
};

class SpatializerNode : public AudioProcessorNode {
public:
    SpatializerNode();
    ~SpatializerNode() override = default;

#ifdef __ANDROID__
    bool init(AAssetManager* assetManager, int maxBlockSize, int sampleRate,
              const char* assetPath = "hrtf/kemar_full.bin",
              const char* secondaryAssetPath = "hrtf/ku100_df.bin");
#endif
    bool initFromFile(const char* path, int maxBlockSize, int sampleRate);
    bool loadSecondaryFromFile(const char* path);

    void process(float* buffer, int32_t numFrames, int32_t numChannels) override;
    void configure(int32_t sampleRate, int32_t channels) override;

    void setPosition(float x, float y, float z);
    void setSphericalPosition(float azimuthDeg, float elevationDeg, float distance);
    void setSpatializerEnabled(bool enabled);
    void setEnhancedElevationEnabled(bool enhanced);
    void setAudioGlazeEnabled(bool enabled);
    void setPinnaScale(float scale);
    // 0 = MIT KEMAR (DF-EQ), 1 = Neumann KU100 (DF-EQ Studio)
    void setHrtfDataset(int datasetIndex);
    void notifyOutputDeviceType(int type);

    void getPosition(float& x, float& y, float& z) const;
    bool isHrtfLoaded() const;

    float getDistanceGain(float distance) const;
    float getDistanceLowpassAlpha(float distance) const;

private:
    void processSubBlock(float* buffer, int32_t numFrames, bool active);
    void prepareBuffers(int maxBlockSize, int sampleRate);
    void configureElevationFilters(int sampleRate);
    void resetFilterStates();

    static constexpr int kNumDatasets = 2;
    HrtfDatabase mHrtfDbs[kNumDatasets];
    bool mDatasetLoaded[kNumDatasets] = {false, false};

    static constexpr int kIrLength = 128;
    static constexpr int kRoomDelaySize = 2048;     // power-of-two ring for early room reflections
    static constexpr int kShoulderDelaySize = 256;  // power-of-two ring for ~0.85 ms shoulder bounce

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

    // Early acoustic room reflection taps + subtle damped shoulder reflection for overhead depth
    std::array<float, kRoomDelaySize> mRoomDelayL{};
    std::array<float, kRoomDelaySize> mRoomDelayR{};
    int mRoomDelayIdx = 0;

    std::array<float, kShoulderDelaySize> mShoulderDelayL{};
    std::array<float, kShoulderDelaySize> mShoulderDelayR{};
    int mShoulderDelayIdx = 0;

    // Fixed-pole stereo elevation bands (8 kHz Blauert overhead presence + 260 Hz chest/floor body)
    FixedBandpass mOverheadBandL;
    FixedBandpass mOverheadBandR;
    FixedBandpass mChestBandL;
    FixedBandpass mChestBandR;

    int mCrossfadeFramesLeft = 0;
    int mCrossfadeFramesTotal = 0;

    std::atomic<float> mPosX{0.0f};
    std::atomic<float> mPosY{0.0f};
    std::atomic<float> mPosZ{-1.0f}; // Front center (azimuth 0, elevation 0, distance 1)
    std::atomic<bool> mSpatializerEnabled{false};
    std::atomic<bool> mEnhancedElevation{false};
    std::atomic<bool> mAudioGlaze{true};
    std::atomic<float> mPinnaScale{1.0f};
    std::atomic<int> mActiveDataset{0};
    std::atomic<int> mDeviceType{0};
    std::atomic<bool> mHrtfLoaded{false};

    // Smoothed 3D Cartesian position to prevent stair-stepping on large Bluetooth bursts
    float mSmoothPosX = 0.0f;
    float mSmoothPosY = 0.0f;
    float mSmoothPosZ = -1.0f;
    bool mSmoothPosInitialized = false;

    float mLastAzimuth = -1000.0f;
    float mLastElevation = -1000.0f;
    float mLastPinnaScale = 1.0f;
    int mLastDataset = 0;

    float mLowpassStateL = 0.0f;
    float mLowpassStateR = 0.0f;
    float mRoomLpL = 0.0f;
    float mRoomLpR = 0.0f;
    float mShoulderLpL = 0.0f;
    float mShoulderLpR = 0.0f;

    // Smooth per-sample state for click-free elevation & reflection tap modulation
    float mElevSmoothCoeff = 0.0007f;
    float mSmoothedElevNorm = 0.0f;
    float mSmoothedEnhMix = 0.0f;
    float mSmoothedTapL = 552.0f;
    float mSmoothedTapR = 825.0f;
    float mSmoothedShoulderTap = 40.0f;

    bool mWasActive = false;
    int mBypassCrossfadeFramesLeft = 0;
    int mBypassCrossfadeFramesTotal = 0;

    int mSampleRate = 48000;
};

} // namespace arbiter
