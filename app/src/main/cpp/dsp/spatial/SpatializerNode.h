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
    // True = Dual-Source Stereo Binaural (+/-30 deg virtual speakers), False = Point 8D single source
    void setWideStereoEnabled(bool enabled);
    // 0 = Dry (anechoic), 1 = Studio (4-tap externalizer, default), 2 = Hall (spacious diffused room)
    void setRoomMode(int mode);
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
    static constexpr int kRoomDelaySize = 4096;     // power-of-two ring (~85 ms @ 48 kHz) for 4-tap room
    static constexpr int kShoulderDelaySize = 256;  // power-of-two ring for ~0.85 ms shoulder bounce

    // Doubled contiguous stereo histories so 128-tap FIR convolution reads linearly without modulo
    std::array<float, kIrLength * 2> mHistL{};
    std::array<float, kIrLength * 2> mHistR{};
    int mHistIdx = 0;

    // 2x2 time-reversed HRIR matrix (L->L, L->R, R->L, R->R) for zero-alloc Dual-Source Stereo & Point 8D
    std::array<float, kIrLength> mRevIrActiveLL{};
    std::array<float, kIrLength> mRevIrActiveLR{};
    std::array<float, kIrLength> mRevIrActiveRL{};
    std::array<float, kIrLength> mRevIrActiveRR{};
    std::array<float, kIrLength> mRevIrTargetLL{};
    std::array<float, kIrLength> mRevIrTargetLR{};
    std::array<float, kIrLength> mRevIrTargetRL{};
    std::array<float, kIrLength> mRevIrTargetRR{};
    std::array<float, kIrLength> mRevIrBlendLL{};
    std::array<float, kIrLength> mRevIrBlendLR{};
    std::array<float, kIrLength> mRevIrBlendRL{};
    std::array<float, kIrLength> mRevIrBlendRR{};
    std::array<float, kIrLength> mTempLeftIr{};
    std::array<float, kIrLength> mTempRightIr{};

    // Multi-tap early acoustic room reflection delay lines + subtle damped shoulder reflection
    std::array<float, kRoomDelaySize> mRoomDelayL{};
    std::array<float, kRoomDelaySize> mRoomDelayR{};
    int mRoomDelayIdx = 0;

    std::array<float, kShoulderDelaySize> mShoulderDelayL{};
    std::array<float, kShoulderDelaySize> mShoulderDelayR{};
    int mShoulderDelayIdx = 0;

    // Fixed-pole stereo bands (8 kHz Blauert overhead, 260 Hz chest/floor, 4.8 kHz pinna presence)
    FixedBandpass mOverheadBandL;
    FixedBandpass mOverheadBandR;
    FixedBandpass mChestBandL;
    FixedBandpass mChestBandR;
    FixedBandpass mPinnaBandL;
    FixedBandpass mPinnaBandR;

    int mCrossfadeFramesLeft = 0;
    int mCrossfadeFramesTotal = 0;

    std::atomic<float> mPosX{0.0f};
    std::atomic<float> mPosY{0.0f};
    std::atomic<float> mPosZ{-1.0f}; // Front center (azimuth 0, elevation 0, distance 1)
    std::atomic<bool> mSpatializerEnabled{false};
    std::atomic<bool> mEnhancedElevation{false};
    std::atomic<bool> mAudioGlaze{true};
    std::atomic<float> mPinnaScale{1.0f};
    std::atomic<int> mActiveDataset{1};
    std::atomic<bool> mWideStereo{true};
    std::atomic<int> mRoomMode{1};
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
    int mLastDataset = -1;
    bool mLastWideStereo = true;

    float mLowpassStateL = 0.0f;
    float mLowpassStateR = 0.0f;
    float mRoomLpL = 0.0f;
    float mRoomLpR = 0.0f;
    float mShoulderLpL = 0.0f;
    float mShoulderLpR = 0.0f;

    // Smooth per-sample state for click-free elevation, room externalizer, and mode transitions
    float mElevSmoothCoeff = 0.0007f;
    float mSmoothedElevNorm = 0.0f;
    float mSmoothedEnhMix = 0.0f;
    float mSmoothedRoomWet = 0.24f;
    float mSmoothedRoomFb = 0.10f;
    float mSmoothedRoomScale = 1.0f;
    float mSmoothedSideMix = 0.0f;
    float mSmoothedKemarChar = 0.0f;
    float mSmoothedShoulderTap = 40.0f;

    bool mWasActive = false;
    int mBypassCrossfadeFramesLeft = 0;
    int mBypassCrossfadeFramesTotal = 0;

    int mSampleRate = 48000;
};

} // namespace arbiter
