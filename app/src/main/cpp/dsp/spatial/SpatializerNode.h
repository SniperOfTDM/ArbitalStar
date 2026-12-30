// Copyright (c) 2026 SniperOfTDM. All rights reserved.
// See LICENSE at the repository root.

#pragma once

#include "../AudioProcessorNode.h"
#include "DopplerEngine.h"
#include "HeadTracker.h"
#include "HrirRenderWorker.h"
#include "HrtfDatabase.h"
#include "HrtfPackValidator.h"
#include "RoomEngine.h"
#include <array>
#include <atomic>
#include <cmath>
#include <memory>
#include <mutex>
#ifdef __ANDROID__
#include <android/asset_manager.h>
#endif

namespace arbiter {

class PartitionedFftConvolver;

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
        if (!std::isfinite(x)) {
            reset();
            return 0.0f;
        }
        float y = b0 * x + z1;
        z1 = z2 - a1 * y;
        z2 = b2 * x - a2 * y;
        if (!std::isfinite(y) || !std::isfinite(z1) || !std::isfinite(z2)) {
            reset();
            return 0.0f;
        }
        if (std::fabs(z1) < 1e-18f) z1 = 0.0f;
        if (std::fabs(z2) < 1e-18f) z2 = 0.0f;
        return y;
    }
};

// 2nd-order Butterworth low-pass for click-free < 100 Hz Bass Anchor split
struct FixedLowpass {
    float b0 = 0.0f;
    float b1 = 0.0f;
    float b2 = 0.0f;
    float a1 = 0.0f;
    float a2 = 0.0f;
    float z1 = 0.0f;
    float z2 = 0.0f;

    void configure(float cutoffHz, float sampleRate);
    void reset() { z1 = 0.0f; z2 = 0.0f; }
    inline float process(float x) {
        if (!std::isfinite(x)) {
            reset();
            return 0.0f;
        }
        float y = b0 * x + z1;
        z1 = b1 * x - a1 * y + z2;
        z2 = b2 * x - a2 * y;
        if (!std::isfinite(y) || !std::isfinite(z1) || !std::isfinite(z2)) {
            reset();
            return 0.0f;
        }
        if (std::fabs(z1) < 1e-18f) z1 = 0.0f;
        if (std::fabs(z2) < 1e-18f) z2 = 0.0f;
        return y;
    }
};

// 2nd-order Butterworth high-pass used with FixedLowpass to form a phase-coherent LR4 crossover
struct FixedHighpass {
    float b0 = 0.0f;
    float b1 = 0.0f;
    float b2 = 0.0f;
    float a1 = 0.0f;
    float a2 = 0.0f;
    float z1 = 0.0f;
    float z2 = 0.0f;

    void configure(float cutoffHz, float sampleRate);
    void reset() { z1 = 0.0f; z2 = 0.0f; }
    inline float process(float x) {
        if (!std::isfinite(x)) {
            reset();
            return 0.0f;
        }
        float y = b0 * x + z1;
        z1 = b1 * x - a1 * y + z2;
        z2 = b2 * x - a2 * y;
        if (!std::isfinite(y) || !std::isfinite(z1) || !std::isfinite(z2)) {
            reset();
            return 0.0f;
        }
        if (std::fabs(z1) < 1e-18f) z1 = 0.0f;
        if (std::fabs(z2) < 1e-18f) z2 = 0.0f;
        return y;
    }
};

// Phase-coherent 4th-order Linkwitz-Riley (LR4) crossover: |LP + HP| == 1.000 at all frequencies (zero notch)
struct FixedLr4Crossover {
    FixedLowpass lp1;
    FixedLowpass lp2;
    FixedHighpass hp1;
    FixedHighpass hp2;

    void configure(float cutoffHz, float sampleRate) {
        lp1.configure(cutoffHz, sampleRate);
        lp2.configure(cutoffHz, sampleRate);
        hp1.configure(cutoffHz, sampleRate);
        hp2.configure(cutoffHz, sampleRate);
    }
    void reset() {
        lp1.reset(); lp2.reset();
        hp1.reset(); hp2.reset();
    }
    inline void process(float x, float& outSub, float& outHigh) {
        outSub = lp2.process(lp1.process(x));
        outHigh = hp2.process(hp1.process(x));
    }
};

class SpatializerNode : public AudioProcessorNode {
public:
    SpatializerNode();
    ~SpatializerNode() override;

#ifdef __ANDROID__
    bool init(AAssetManager* assetManager, int maxBlockSize, int sampleRate,
              const char* assetPath = "hrtf/kemar_full.bin",
              const char* secondaryAssetPath = nullptr);
#endif
    bool initFromFile(const char* path, int maxBlockSize, int sampleRate);
    bool loadSecondaryFromFile(const char* path);

    // Thread-safe, lock-free-on-audio-thread external .bin HRTF loader (supports 128 & 256 taps)
    bool loadExternalHrtfFile(const char* path);
    // Switches back to built-in MIT KEMAR (slot 0) with a smooth 24 ms crossfade
    void useBuiltInHrtf();

    void process(float* buffer, int32_t numFrames, int32_t numChannels) override;
    void configure(int32_t sampleRate, int32_t channels) override;
    void resetState() override { resetFilterStates(); }

    void setPosition(float x, float y, float z);
    void setSphericalPosition(float azimuthDeg, float elevationDeg, float distance);
    void setSpatializerEnabled(bool enabled);
    void setEnhancedElevationEnabled(bool enhanced);
    void setAudioGlazeEnabled(bool enabled);
    void setPinnaScale(float scale);
    // 0 = Built-in MIT KEMAR (DF-EQ), 1 = Active external pack (if loaded)
    void setHrtfDataset(int datasetIndex);
    // Convenience toggle: true = 30 deg Wide Stereo, false = 0 deg Point 8D
    void setWideStereoEnabled(bool enabled);
    // Continuous virtual speaker width: 0 deg (Point 8D) .. 60 deg (Wide Cinema)
    void setStereoSpreadDeg(float spreadDeg);
    // 0 = Dry (anechoic), 1 = Studio (4-tap externalizer, default), 2 = Hall (spacious diffused room)
    void setRoomMode(int mode);
    // Fine-tune legacy Room Externalizer delay scale (0.5x .. 2.2x) and wall brightness/damping (0.15 .. 0.60)
    void setRoomSize(float sizeScale);
    void setRoomDamping(float dampingAlpha);

    // Q7 Stage 0: Full acoustic Room Engine API (6-wall IS + 16-line Hadamard FDN + ISO 9613-1 air absorption)
    void setRoomParams(const RoomParams& params);
    void setRoomPreset(RoomPreset preset);
    void setWallMaterial(WallMaterial material);
    void setRoomRt60(float rt60Seconds);
    void setRoomSizeMeters(float sizeMeters);
    void setRoomMixTimeMs(float mixTimeMs);
    void setRoomWallDamping3Band(float low, float mid, float high);
    void setRoomDryWet(float dryWetRatio);
    void setRoomAirAbsorption(float hfAirAbsorption);
    void setRoomListenerOffset(float offsetXNorm, float offsetZNorm);
    void setEarlyReflectionHrtfEnabled(bool enabled);
    RoomParams getRoomParams() const;
    const RoomEngine* getRoomEngine() const { return mRoomEngine.get(); }

    // Q7 Stage 1: HRTF quality improvements (all default OFF / Raw / ComplexBarycentric)
    void setHrirRepresentationMode(HrirRepresentationMode mode);
    void setHrtfInterpolationMode(HrtfInterpolationMode mode);
    void setNearFieldEnabled(bool enabled);
    void setPinnaNotchEnabled(bool enabled);
    void setElevationEqEnabled(bool enabled);
    void setFrontBackEqEnabled(bool enabled);
    bool auditExternalHrtfPack(const char* path, HrtfPackAuditReport& outReport);
    bool normalizeActiveHrtfDiffuseFieldEq();

    // Q7 Stage 5.2: Optional 120 ms A/B HRTF pack crossfade (default false = 24 ms)
    void setDatasetCrossfadeLongEnabled(bool enabled) {
        mDatasetCrossfadeLong.store(enabled, std::memory_order_relaxed);
    }
    bool isDatasetCrossfadeLongEnabled() const {
        return mDatasetCrossfadeLong.load(std::memory_order_relaxed);
    }

    // Q7 Stage 2: Physical 1/r distance rolloff (default OFF) + Doppler shift (default OFF)
    void setPhysicalDistanceRolloffEnabled(bool enabled);
    void setDistanceRolloffExponent(float exponent); // 0.5 .. 2.0 (1.0 = inverse distance law)
    void setDopplerEnabled(bool enabled);
    void setSourceVelocity(float vx, float vy, float vz);
    float getDopplerScale() const { return mDopplerEnabled.load(std::memory_order_relaxed) ? mDopplerScale.load(std::memory_order_relaxed) : 1.0f; }
    static float computePhysicalDistanceGain(float distance, float refDist, float exponent);
    // Sub-bass (< 100 Hz) stereo anchor (OFF by default) so deep bass stays centered while >100 Hz orbits in 3D
    void setBassAnchorEnabled(bool enabled);
    void notifyOutputDeviceType(int type);

    // Q4: Native-side 100-200 Hz quaternion head tracking + audio-latency prediction
    void setHeadTrackingEnabled(bool enabled);
    void setHeadTrackingAnchor(float anchorAzDeg, float anchorElDeg, float distanceM);
    void submitHeadQuaternion(float qx, float qy, float qz, float qw, int64_t timestampNs);
    void submitMagnetometerQuaternion(float qx, float qy, float qz, float qw, int64_t timestampNs);
    void setMagnetometerDriftCorrectionEnabled(bool enabled);
    void setSensorAgeHorizonCapEnabled(bool enabled);
    void recenterHeadTracking();
    void setOutputLatencyNs(int64_t latencyNs);
    HeadTracker::Telemetry getHeadTrackingTelemetry() const { return mHeadTracker.getTelemetry(); }

    void getPosition(float& x, float& y, float& z) const;
    bool isHrtfLoaded() const;
    int getActiveIrLength() const { return mActiveIrLength.load(std::memory_order_relaxed); }

    // Q6.1: Dataset-aware elevation/pinna cue classification (avoid double-counting pinna on measured 256-tap HRIRs)
    enum class HrtfDatasetKind : int {
        Kemar128 = 0,
        Measured256 = 1,
        ExternalMeasured128 = 2,
        Synthetic = 3
    };
    HrtfDatasetKind getActiveDatasetKind() const;

    enum class HrirRefreshSource : int {
        None = 0,
        InitialLoad = 1,
        DirectionChange = 2,
        DatasetSwap = 3,
        ParamChange = 4
    };

    struct HrirTelemetry {
        uint64_t totalRefreshCount = 0;
        uint64_t audioThreadRefreshCount = 0;
        uint64_t workerRefreshCount = 0;
        uint64_t totalSubBlocks = 0;
        uint64_t crossfadeActiveSubBlocks = 0;
        int activeIrLength = 128;
        int lastRefreshSource = 0;
        double workerP99Us = 0.0;
        double workerMaxUs = 0.0;
    };

    HrirTelemetry getHrirTelemetry() const;
    void resetHrirTelemetry();

    // Non-audio-thread helper for deterministic host benchmarking (waits for worker to publish latest target)
    void waitForWorkerIdleForBench();

    // Q8 Stage 1: Opt-in offline export accelerators (default OFF; live playback path untouched)
    void setOfflineFftConvolutionEnabled(bool enabled);
    void setOfflineSyncMode(bool enabled);

    float getDistanceGain(float distance) const;
    float getDistanceLowpassAlpha(float distance) const;

private:
    void processSubBlock(float* buffer, int32_t numFrames, bool active);
    void prepareBuffers(int maxBlockSize, int sampleRate);
    void initFadeRamps();
    void renderInitialSlotOffAudioThread(bool isDatasetSwap);
    void notifyRoomParamsChanged();
    void rebuildDistanceRolloffLut(float exponent);
    void configureElevationFilters(int sampleRate);
    void resetFilterStates();

    static HrtfDatasetKind classifyDataset(int slotIndex, const HrtfDatabase& db);
    // Slot 0 = built-in MIT KEMAR; Slots 1 & 2 = double-buffered external packs for race-free hot-swap
    static constexpr int kNumSlots = 3;
    HrtfDatabase mHrtfDbs[kNumSlots];
    std::atomic<bool> mSlotLoaded[kNumSlots] = {false, false, false};
    std::atomic<int> mSlotDatasetKind[kNumSlots] = {0, 1, 1};
    std::mutex mExtLoadMutex; // Shared ONLY between loader thread and HrirRenderWorker (never audio thread)
    std::atomic<int> mLastExtSlot{1};
    std::atomic<uint32_t> mDatasetGeneration{0};

    // Off-thread HRIR synthesis worker + 3-slot atomic triple buffer (Q1)
    HrirRenderWorker mHrirWorker;
    HeadTracker mHeadTracker;
    std::unique_ptr<RoomEngine> mRoomEngine;
    int mAudioWorkerSlotIdx = 2;
    const HrirRenderWorker::HrirRenderSlot* mActiveSlotPtr = nullptr;

    static constexpr int kMaxIrLength = HrirRenderWorker::kMaxIrLength; // 512 taps
    static constexpr int kMicroFadeLen = 256;    // 5.33 ms @ 48 kHz
    static constexpr int kLongFadeLen = 576;     // 12.0 ms @ 48 kHz (large HRIR jump)
    static constexpr int kDatasetFadeLen = 1152; // 24.0 ms @ 48 kHz (dataset hot-swap, default)
    static constexpr int kDatasetLongFadeLen = 5760; // 120.0 ms @ 48 kHz (optional A/B pack swap)
    static constexpr int kBypassLutLen = 256;
    static constexpr int kRoomDelaySize = 8192;     // power-of-two ring (~85 ms @ 96 kHz, ~170 ms @ 48 kHz)
    static constexpr int kShoulderDelaySize = 512;  // power-of-two ring for ~0.85 ms shoulder bounce up to 192 kHz

    // Doubled contiguous stereo histories so 128/256/512-tap FIR convolution reads linearly without modulo
    alignas(64) std::array<float, kMaxIrLength * 2> mHistL{};
    alignas(64) std::array<float, kMaxIrLength * 2> mHistR{};
    int mHistIdx = 0;

    // Audio-thread-local previous HRIR snapshot used during output-rate micro-fades (zero locks, zero allocs)
    alignas(64) std::array<float, kMaxIrLength> mPrevRevLL{};
    alignas(64) std::array<float, kMaxIrLength> mPrevRevLR{};
    alignas(64) std::array<float, kMaxIrLength> mPrevRevRL{};
    alignas(64) std::array<float, kMaxIrLength> mPrevRevRR{};
    int mPrevIrLength = 128;

    // Precomputed fade ramps (zero sin/cos on audio thread)
    std::array<float, kMicroFadeLen> mMicroFadeRamp{};
    std::array<float, kLongFadeLen> mLongFadeRamp{};
    std::array<float, kDatasetFadeLen> mDatasetFadeRamp{};
    std::array<float, kDatasetLongFadeLen> mDatasetLongFadeRamp{};
    std::atomic<bool> mDatasetCrossfadeLong{false};
    std::array<float, kBypassLutLen> mBypassSinLut{};
    std::array<float, kBypassLutLen> mBypassCosLut{};

    const float* mActiveFadeRamp = nullptr;
    int mFadePos = 0;
    int mFadeLen = 0;
    bool mFadeActive = false;

    // Multi-tap early acoustic room reflection delay lines + subtle damped shoulder reflection
    std::array<float, kRoomDelaySize> mRoomDelayL{};
    std::array<float, kRoomDelaySize> mRoomDelayR{};
    int mRoomDelayIdx = 0;

    std::array<float, kShoulderDelaySize> mShoulderDelayL{};
    std::array<float, kShoulderDelaySize> mShoulderDelayR{};
    int mShoulderDelayIdx = 0;

    // Fixed-pole stereo bands (8 kHz overhead, 260 Hz chest, 4.8 kHz pinna, 100 Hz Bass Anchor LP)
    FixedBandpass mOverheadBandL;
    FixedBandpass mOverheadBandR;
    FixedBandpass mChestBandL;
    FixedBandpass mChestBandR;
    FixedBandpass mPinnaBandL;
    FixedBandpass mPinnaBandR;
    FixedLr4Crossover mSubXoL;
    FixedLr4Crossover mSubXoR;

    // Q7 Stage 1.3, 1.5, 1.6 audio-thread biquad states (coeffs precomputed off-thread in HrirRenderWorker)
    RoomEngine::BiquadState mNearFieldStateL{};
    RoomEngine::BiquadState mNearFieldStateR{};
    RoomEngine::BiquadState mPinnaNotchStateL{};
    RoomEngine::BiquadState mPinnaNotchStateR{};
    RoomEngine::BiquadState mElevEqStateL{};
    RoomEngine::BiquadState mElevEqStateR{};
    RoomEngine::BiquadState mFrontBackEqStateL{};
    RoomEngine::BiquadState mFrontBackEqStateR{};

    std::atomic<int> mActiveIrLength{128};

    // Lock-free HRIR work telemetry counters (Q0.2)
    std::atomic<uint64_t> mHrirRefreshCount{0};
    std::atomic<uint64_t> mAudioThreadHrirRefreshCount{0};
    std::atomic<uint64_t> mWorkerHrirRefreshCount{0};
    std::atomic<uint64_t> mTotalSubBlocks{0};
    std::atomic<uint64_t> mCrossfadeActiveSubBlocks{0};
    std::atomic<int> mHrirRefreshSource{0};

    std::atomic<float> mPosX{0.0f};
    std::atomic<float> mPosY{0.0f};
    std::atomic<float> mPosZ{-1.0f}; // Front center (azimuth 0, elevation 0, distance 1)
    std::atomic<bool> mSpatializerEnabled{false};
    std::atomic<bool> mEnhancedElevation{false};
    std::atomic<bool> mAudioGlaze{true};
    std::atomic<float> mPinnaScale{1.0f};
    std::atomic<int> mActiveSlot{0};
    std::atomic<float> mStereoSpreadDeg{30.0f};
    std::atomic<int> mRoomMode{1};
    std::atomic<float> mRoomSizeScale{1.0f};
    std::atomic<float> mRoomDampingAlpha{0.34f};
    std::atomic<float> mRoomRt60{0.8f};
    std::atomic<float> mRoomSizeMeters{5.5f};
    std::atomic<float> mRoomMixTimeMs{30.0f};
    std::atomic<float> mRoomDampLow{0.10f};
    std::atomic<float> mRoomDampMid{0.15f};
    std::atomic<float> mRoomDampHigh{0.20f};
    std::atomic<float> mRoomDryWet{0.24f};
    std::atomic<float> mRoomHfAir{0.0f};
    std::atomic<float> mRoomListenerOffX{0.0f};
    std::atomic<float> mRoomListenerOffZ{0.0f};
    std::atomic<bool> mRoomEarlyHrtf{false};
    std::atomic<bool> mRoomDistCoupled{true};
    std::atomic<uint32_t> mRoomParamGen{1};
    uint32_t mLastRoomParamGen = 0;
    float mLastRoomSrcX = 0.0f;
    float mLastRoomSrcY = 0.0f;
    float mLastRoomSrcZ = -1.5f;
    float mLastRoomDist = 1.5f;
    std::atomic<bool> mBassAnchor{false};
    // Q7 Stage 1 toggles (all default OFF / Raw / ComplexBarycentric)
    std::atomic<int> mHrirRepMode{0};
    std::atomic<int> mHrtfInterpMode{0};
    std::atomic<bool> mNearFieldEnabled{false};
    std::atomic<bool> mPinnaNotchEnabled{false};
    std::atomic<bool> mElevationEqEnabled{false};
    std::atomic<bool> mFrontBackEqEnabled{false};
    std::atomic<uint32_t> mStage1ParamGen{1};
    uint32_t mLastStage1ParamGen = 0;
    float mLastNearFieldDist = 1.5f;

    // Q7 Stage 2: Physical 1/r distance rolloff LUT (zero pow() on audio thread) & Doppler state
    static constexpr int kRolloffLutSize = 512;
    static constexpr float kRolloffMaxDist = 50.0f;
    std::atomic<bool> mPhysicalDistanceRolloff{false};
    std::atomic<float> mDistanceRolloffExp{1.0f};
    std::array<float, kRolloffLutSize> mRolloffLut{};
    std::atomic<bool> mDopplerEnabled{false};
    std::atomic<float> mDopplerScale{1.0f};
    DopplerEngine mDopplerEngine;
    int64_t mLastPosUpdateNs = 0;
    std::atomic<int> mDeviceType{0};
    std::atomic<bool> mHrtfLoaded{false};
    std::atomic<bool> mAudioProcessActive{false};

    // Smoothed 3D Cartesian position to prevent stair-stepping on large Bluetooth bursts
    float mSmoothPosX = 0.0f;
    float mSmoothPosY = 0.0f;
    float mSmoothPosZ = -1.0f;
    bool mSmoothPosInitialized = false;

    float mLastAzimuth = -1000.0f;
    float mLastElevation = -1000.0f;
    float mLastPinnaScale = 1.0f;
    float mLastSpreadDeg = 30.0f;
    int mLastSlot = -1;
    uint32_t mLastGeneration = 0;
    bool mHrirsInitialized = false;
    std::atomic<bool> mForceHrirRefresh{true};

    float mLowpassStateL = 0.0f;
    float mLowpassStateR = 0.0f;
    float mRoomLpL = 0.0f;
    float mRoomLpR = 0.0f;
    float mShoulderLpL = 0.0f;
    float mShoulderLpR = 0.0f;

    // Smooth per-sample state for click-free elevation, Bass Anchor & mode transitions
    float mElevSmoothCoeff = 0.0007f;
    float mSmoothedElevNorm = 0.0f;
    float mSmoothedEnhMix = 0.0f;
    float mSmoothedSideMix = 0.0f;
    float mSmoothedKemarChar = 1.0f;
    float mSmoothedPinnaEnhance = 0.25f;
    float mSmoothedElevEnhance = 0.85f;
    float mSmoothedBassAnchor = 0.0f;
    float mSmoothedShoulderTap = 40.0f;
    float mSmoothedDistGain = 1.0f;

    float mBypassMix = 0.0f;
    int mBypassCrossfadeFramesTotal = 0;

    // Q8 Stage 1: Opt-in offline export state (never allocated or touched on live playback)
    struct OfflineFftState;
    std::unique_ptr<OfflineFftState> mOfflineFft;
    bool mOfflineFftEnabled = false;
    bool mOfflineSyncMode = false;

    int mSampleRate = 48000;
};

} // namespace arbiter
