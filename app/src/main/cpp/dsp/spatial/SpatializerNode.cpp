#include "SpatializerNode.h"
#include <algorithm>
#include <chrono>
#include <cmath>
#include <thread>
#ifdef __ANDROID__
#include <android/log.h>
#define LOGI(...) __android_log_print(ANDROID_LOG_INFO, "SpatializerNode", __VA_ARGS__)
#define LOGE(...) __android_log_print(ANDROID_LOG_ERROR, "SpatializerNode", __VA_ARGS__)
#else
#define LOGI(...)
#define LOGE(...)
#endif

#ifndef M_PI
#define M_PI 3.14159265358979323846
#endif

namespace arbiter {

namespace {
constexpr float kCrossfadeTimeMs = 24.0f;
constexpr float kBypassCrossfadeTimeMs = 50.0f;
constexpr float kAngleThresholdDeg = 0.85f;
constexpr float kWetGainBoost = 1.24f;
constexpr float kStereoSideBlend = 0.24f;
constexpr float kWideStereoGain = 0.62f;

inline float wrap360(float deg) {
    float r = std::fmod(deg, 360.0f);
    return (r < 0.0f) ? (r + 360.0f) : r;
}

inline float dot128(const float* __restrict a, const float* __restrict b) {
    float sum0 = 0.0f;
    float sum1 = 0.0f;
    float sum2 = 0.0f;
    float sum3 = 0.0f;
    for (int k = 0; k < 128; k += 4) {
        sum0 += a[k]     * b[k];
        sum1 += a[k + 1] * b[k + 1];
        sum2 += a[k + 2] * b[k + 2];
        sum3 += a[k + 3] * b[k + 3];
    }
    return (sum0 + sum1) + (sum2 + sum3);
}

inline float dot256(const float* __restrict a, const float* __restrict b) {
    float sum0 = 0.0f;
    float sum1 = 0.0f;
    float sum2 = 0.0f;
    float sum3 = 0.0f;
    for (int k = 0; k < 256; k += 4) {
        sum0 += a[k]     * b[k];
        sum1 += a[k + 1] * b[k + 1];
        sum2 += a[k + 2] * b[k + 2];
        sum3 += a[k + 3] * b[k + 3];
    }
    return (sum0 + sum1) + (sum2 + sum3);
}

template <size_t N>
inline float readDelayFrac(const std::array<float, N>& ring, int writeIdx, float delaySamples) {
    constexpr int kMask = static_cast<int>(N) - 1;
    float clamped = std::clamp(delaySamples, 1.0f, static_cast<float>(N - 2));
    int d0 = static_cast<int>(clamped);
    float frac = clamped - static_cast<float>(d0);
    int idx0 = (writeIdx - d0) & kMask;
    int idx1 = (idx0 - 1) & kMask;
    return ring[idx0] + (ring[idx1] - ring[idx0]) * frac;
}
} // namespace

void FixedBandpass::configure(float centerHz, float q, float sampleRate) {
    float sr = std::max(8000.0f, sampleRate);
    float fc = std::clamp(centerHz, 40.0f, sr * 0.44f);
    float w0 = 2.0f * static_cast<float>(M_PI) * (fc / sr);
    float sinW = std::sin(w0);
    float cosW = std::cos(w0);
    float alpha = sinW / (2.0f * std::max(0.25f, q));
    float invA0 = 1.0f / (1.0f + alpha);

    // Constant 0 dB peak gain bandpass (Audio EQ Cookbook)
    b0 = alpha * invA0;
    b2 = -alpha * invA0;
    a1 = (-2.0f * cosW) * invA0;
    a2 = (1.0f - alpha) * invA0;
}

void FixedLowpass::configure(float cutoffHz, float sampleRate) {
    float sr = std::max(8000.0f, sampleRate);
    float fc = std::clamp(cutoffHz, 20.0f, sr * 0.42f);
    float w0 = 2.0f * static_cast<float>(M_PI) * (fc / sr);
    float sinW = std::sin(w0);
    float cosW = std::cos(w0);
    // 2nd-order Butterworth Q = 1 / sqrt(2)
    float alpha = sinW / 1.41421356f;
    float invA0 = 1.0f / (1.0f + alpha);

    b0 = ((1.0f - cosW) * 0.5f) * invA0;
    b1 = (1.0f - cosW) * invA0;
    b2 = b0;
    a1 = (-2.0f * cosW) * invA0;
    a2 = (1.0f - alpha) * invA0;
}

SphericalCoord cartesianToSpherical(float x, float y, float z) {
    if (!std::isfinite(x) || !std::isfinite(y) || !std::isfinite(z)) {
        return {0.0f, 0.0f, 1.0f};
    }
    float distance = std::sqrt(x * x + y * y + z * z);
    float azimuth = wrap360(std::atan2(x, -z) * (180.0f / static_cast<float>(M_PI)));
    float elevation = (distance > 1e-6f)
        ? std::asin(std::clamp(y / distance, -1.0f, 1.0f)) * (180.0f / static_cast<float>(M_PI))
        : 0.0f;
    return {azimuth, elevation, distance};
}

SpatializerNode::SpatializerNode() {
    mRevIrActiveLL[kMaxIrLength - 1] = 1.0f;
    mRevIrActiveRR[kMaxIrLength - 1] = 1.0f;
    mRevIrTargetLL[kMaxIrLength - 1] = 1.0f;
    mRevIrTargetRR[kMaxIrLength - 1] = 1.0f;
    mRevIrBlendLL[kMaxIrLength - 1] = 1.0f;
    mRevIrBlendRR[kMaxIrLength - 1] = 1.0f;
    configureElevationFilters(48000);
}

void SpatializerNode::configureElevationFilters(int sampleRate) {
    float sr = static_cast<float>(std::max(8000, sampleRate));
    mOverheadBandL.configure(8000.0f, 1.15f, sr);
    mOverheadBandR.configure(8000.0f, 1.15f, sr);
    mChestBandL.configure(260.0f, 0.90f, sr);
    mChestBandR.configure(260.0f, 0.90f, sr);
    mPinnaBandL.configure(4800.0f, 1.05f, sr);
    mPinnaBandR.configure(4800.0f, 1.05f, sr);
    mSubLpL.configure(100.0f, sr);
    mSubLpR.configure(100.0f, sr);
    mElevSmoothCoeff = 1.0f - std::exp(-1.0f / (0.028f * sr));
}

void SpatializerNode::resetFilterStates() {
    mHistL.fill(0.0f);
    mHistR.fill(0.0f);
    mHistIdx = 0;
    mRoomDelayL.fill(0.0f);
    mRoomDelayR.fill(0.0f);
    mRoomDelayIdx = 0;
    mShoulderDelayL.fill(0.0f);
    mShoulderDelayR.fill(0.0f);
    mShoulderDelayIdx = 0;
    mOverheadBandL.reset();
    mOverheadBandR.reset();
    mChestBandL.reset();
    mChestBandR.reset();
    mPinnaBandL.reset();
    mPinnaBandR.reset();
    mSubLpL.reset();
    mSubLpR.reset();
    mLowpassStateL = 0.0f;
    mLowpassStateR = 0.0f;
    mRoomLpL = 0.0f;
    mRoomLpR = 0.0f;
    mShoulderLpL = 0.0f;
    mShoulderLpR = 0.0f;
    mCrossfadeFramesLeft = 0;
}

void SpatializerNode::prepareBuffers(int maxBlockSize, int sampleRate) {
    (void)maxBlockSize;
    mSampleRate = (sampleRate > 0) ? sampleRate : 48000;
    configureElevationFilters(mSampleRate);
    mSmoothedShoulderTap = std::clamp(static_cast<float>(mSampleRate) * 0.00085f, 8.0f, static_cast<float>(kShoulderDelaySize - 4));
    resetFilterStates();

    mCrossfadeFramesTotal = std::max(1, static_cast<int>(mSampleRate * (kCrossfadeTimeMs / 1000.0f)));
    mBypassCrossfadeFramesTotal = std::max(1, static_cast<int>(mSampleRate * (kBypassCrossfadeTimeMs / 1000.0f)));
    mLastAzimuth = -1000.0f;
    mLastElevation = -1000.0f;
    mLastSlot = -1;
    mHrirsInitialized = false;
    mForceHrirRefresh.store(true, std::memory_order_release);

    mHrtfLoaded.store(true, std::memory_order_release);
}

#ifdef __ANDROID__
bool SpatializerNode::init(AAssetManager* assetManager, int maxBlockSize, int sampleRate,
                           const char* assetPath, const char* secondaryAssetPath) {
    std::lock_guard<std::mutex> lock(mExtLoadMutex);
    if (mHrtfLoaded.load(std::memory_order_acquire) && mSlotLoaded[0].load(std::memory_order_acquire)) {
        return true;
    }
    bool ok0 = mHrtfDbs[0].loadFromAsset(assetManager, assetPath);
    mSlotLoaded[0].store(ok0, std::memory_order_release);
    if (ok0) {
        LOGI("Loaded built-in HRTF database from assets: %s (%zu dirs, %u taps)",
             assetPath, mHrtfDbs[0].getDirectionCount(), mHrtfDbs[0].getIrLength());
    } else {
        LOGE("Failed to load built-in HRTF database from assets: %s", assetPath);
    }
    if (secondaryAssetPath) {
        bool ok1 = mHrtfDbs[1].loadFromAsset(assetManager, secondaryAssetPath);
        mSlotLoaded[1].store(ok1, std::memory_order_release);
        if (ok1) {
            mLastExtSlot.store(1, std::memory_order_release);
            LOGI("Loaded secondary HRTF asset: %s", secondaryAssetPath);
        }
    }
    if (!ok0 && !mSlotLoaded[1].load(std::memory_order_acquire)) {
        return false;
    }
    mActiveSlot.store(ok0 ? 0 : 1, std::memory_order_release);
    prepareBuffers(maxBlockSize, sampleRate);
    return true;
}
#endif

bool SpatializerNode::initFromFile(const char* path, int maxBlockSize, int sampleRate) {
    bool ok = mHrtfDbs[0].loadFromFile(path);
    mSlotLoaded[0].store(ok, std::memory_order_release);
    if (!ok) {
        return false;
    }
    mActiveSlot.store(0, std::memory_order_release);
    prepareBuffers(maxBlockSize, sampleRate);
    return true;
}

bool SpatializerNode::loadSecondaryFromFile(const char* path) {
    return loadExternalHrtfFile(path);
}

bool SpatializerNode::loadExternalHrtfFile(const char* path) {
    if (!path || path[0] == '\0') return false;

    // Parse & validate completely off-slot first so a corrupt/truncated pack never disturbs live slots
    HrtfDatabase candidate;
    if (!candidate.loadFromFile(path)) {
        LOGE("Failed to load external HRTF file: %s", path);
        return false;
    }

    std::lock_guard<std::mutex> lock(mExtLoadMutex);

    const int currentActive = mActiveSlot.load(std::memory_order_seq_cst);
    const int standby = (currentActive == 1) ? 2 : 1;

    // Mark standby unavailable before waiting on the audio thread's seq_cst acquisition handshake
    mSlotLoaded[standby].store(false, std::memory_order_seq_cst);

    bool standbyClear = false;
    for (int wait = 0; wait < 500; ++wait) {
        int reading = mAudioReadingSlot.load(std::memory_order_seq_cst);
        if (reading != standby && reading != kSlotAcquiring) {
            standbyClear = true;
            break;
        }
        std::this_thread::sleep_for(std::chrono::milliseconds(1));
    }
    if (!standbyClear) {
        LOGE("Timed out waiting for audio thread to release HRTF standby slot %d", standby);
        return false;
    }

    mHrtfDbs[standby] = std::move(candidate);
    mSlotLoaded[standby].store(true, std::memory_order_release);
    mLastExtSlot.store(standby, std::memory_order_release);
    mActiveSlot.store(standby, std::memory_order_seq_cst);
    mDatasetGeneration.fetch_add(1, std::memory_order_seq_cst);
    if (!mHrtfLoaded.load(std::memory_order_acquire)) {
        prepareBuffers(2048, mSampleRate);
    }
    LOGI("Hot-swapped external HRTF slot %d: %s (%zu dirs, %u taps)",
         standby, path, mHrtfDbs[standby].getDirectionCount(), mHrtfDbs[standby].getIrLength());
    return true;
}

void SpatializerNode::useBuiltInHrtf() {
    std::lock_guard<std::mutex> lock(mExtLoadMutex);
    if (mSlotLoaded[0].load(std::memory_order_acquire)) {
        mActiveSlot.store(0, std::memory_order_seq_cst);
        mDatasetGeneration.fetch_add(1, std::memory_order_seq_cst);
    }
}

void SpatializerNode::setPosition(float x, float y, float z) {
    if (!std::isfinite(x) || !std::isfinite(y) || !std::isfinite(z)) return;
    mPosX.store(x, std::memory_order_relaxed);
    mPosY.store(y, std::memory_order_relaxed);
    mPosZ.store(z, std::memory_order_relaxed);
}

void SpatializerNode::setSphericalPosition(float azimuthDeg, float elevationDeg, float distance) {
    if (!std::isfinite(azimuthDeg) || !std::isfinite(elevationDeg) || !std::isfinite(distance)) return;
    float clampedDist = std::clamp(distance, 0.01f, 100.0f);
    float clampedElev = std::clamp(elevationDeg, -90.0f, 90.0f);
    float normAzim = wrap360(azimuthDeg);
    float azRad = normAzim * (static_cast<float>(M_PI) / 180.0f);
    float elRad = clampedElev * (static_cast<float>(M_PI) / 180.0f);
    float cosEl = std::cos(elRad);

    float x = clampedDist * cosEl * std::sin(azRad);
    float y = clampedDist * std::sin(elRad);
    float z = -clampedDist * cosEl * std::cos(azRad);
    setPosition(x, y, z);
}

void SpatializerNode::setSpatializerEnabled(bool enabled) {
    mSpatializerEnabled.store(enabled, std::memory_order_relaxed);
}

void SpatializerNode::setEnhancedElevationEnabled(bool enhanced) {
    mEnhancedElevation.store(enhanced, std::memory_order_relaxed);
}

void SpatializerNode::setAudioGlazeEnabled(bool enabled) {
    mAudioGlaze.store(enabled, std::memory_order_relaxed);
}

void SpatializerNode::setPinnaScale(float scale) {
    if (!std::isfinite(scale)) return;
    mPinnaScale.store(std::clamp(scale, 0.80f, 1.25f), std::memory_order_relaxed);
}

void SpatializerNode::setHrtfDataset(int datasetIndex) {
    if (datasetIndex <= 0) {
        useBuiltInHrtf();
    } else {
        std::lock_guard<std::mutex> lock(mExtLoadMutex);
        int ext = mLastExtSlot.load(std::memory_order_acquire);
        if (ext >= 1 && ext < kNumSlots && mSlotLoaded[ext].load(std::memory_order_acquire)) {
            mActiveSlot.store(ext, std::memory_order_seq_cst);
            mDatasetGeneration.fetch_add(1, std::memory_order_seq_cst);
        }
    }
}

void SpatializerNode::setWideStereoEnabled(bool enabled) {
    setStereoSpreadDeg(enabled ? 30.0f : 0.0f);
}

void SpatializerNode::setStereoSpreadDeg(float spreadDeg) {
    if (!std::isfinite(spreadDeg)) return;
    mStereoSpreadDeg.store(std::clamp(spreadDeg, 0.0f, 60.0f), std::memory_order_relaxed);
}

void SpatializerNode::setRoomMode(int mode) {
    int clamped = std::clamp(mode, 0, 2);
    mRoomMode.store(clamped, std::memory_order_relaxed);
    if (clamped == 0) {
        mRoomSizeScale.store(0.85f, std::memory_order_relaxed);
        mRoomDampingAlpha.store(0.38f, std::memory_order_relaxed);
    } else if (clamped == 1) {
        mRoomSizeScale.store(1.00f, std::memory_order_relaxed);
        mRoomDampingAlpha.store(0.34f, std::memory_order_relaxed);
    } else {
        mRoomSizeScale.store(1.85f, std::memory_order_relaxed);
        mRoomDampingAlpha.store(0.26f, std::memory_order_relaxed);
    }
}

void SpatializerNode::setRoomSize(float sizeScale) {
    if (!std::isfinite(sizeScale)) return;
    mRoomSizeScale.store(std::clamp(sizeScale, 0.50f, 2.20f), std::memory_order_relaxed);
}

void SpatializerNode::setRoomDamping(float dampingAlpha) {
    if (!std::isfinite(dampingAlpha)) return;
    mRoomDampingAlpha.store(std::clamp(dampingAlpha, 0.15f, 0.60f), std::memory_order_relaxed);
}

void SpatializerNode::setBassAnchorEnabled(bool enabled) {
    mBassAnchor.store(enabled, std::memory_order_relaxed);
}

void SpatializerNode::notifyOutputDeviceType(int type) {
    mDeviceType.store(type, std::memory_order_relaxed);
}

void SpatializerNode::getPosition(float& x, float& y, float& z) const {
    x = mPosX.load(std::memory_order_relaxed);
    y = mPosY.load(std::memory_order_relaxed);
    z = mPosZ.load(std::memory_order_relaxed);
}

bool SpatializerNode::isHrtfLoaded() const {
    return mHrtfLoaded.load(std::memory_order_acquire);
}

SpatializerNode::HrirTelemetry SpatializerNode::getHrirTelemetry() const {
    HrirTelemetry t;
    t.totalRefreshCount = mHrirRefreshCount.load(std::memory_order_relaxed);
    t.audioThreadRefreshCount = mAudioThreadHrirRefreshCount.load(std::memory_order_relaxed);
    t.workerRefreshCount = mWorkerHrirRefreshCount.load(std::memory_order_relaxed);
    t.totalSubBlocks = mTotalSubBlocks.load(std::memory_order_relaxed);
    t.crossfadeActiveSubBlocks = mCrossfadeActiveSubBlocks.load(std::memory_order_relaxed);
    t.activeIrLength = mActiveIrLength.load(std::memory_order_relaxed);
    t.lastRefreshSource = mHrirRefreshSource.load(std::memory_order_relaxed);
    return t;
}

void SpatializerNode::resetHrirTelemetry() {
    mHrirRefreshCount.store(0, std::memory_order_relaxed);
    mAudioThreadHrirRefreshCount.store(0, std::memory_order_relaxed);
    mWorkerHrirRefreshCount.store(0, std::memory_order_relaxed);
    mTotalSubBlocks.store(0, std::memory_order_relaxed);
    mCrossfadeActiveSubBlocks.store(0, std::memory_order_relaxed);
    mHrirRefreshSource.store(static_cast<int>(HrirRefreshSource::None), std::memory_order_relaxed);
}

void SpatializerNode::configure(int32_t sampleRate, int32_t channels) {
    (void)channels;
    int validSr = (sampleRate > 0) ? sampleRate : 48000;
    if (mSampleRate != validSr) {
        mSampleRate = validSr;
        configureElevationFilters(mSampleRate);
        mSmoothedShoulderTap = std::clamp(
            static_cast<float>(mSampleRate) * 0.00085f,
            8.0f,
            static_cast<float>(kShoulderDelaySize - 4)
        );
        mForceHrirRefresh.store(true, std::memory_order_release);
    }
    mCrossfadeFramesTotal = std::max(1, static_cast<int>(mSampleRate * (kCrossfadeTimeMs / 1000.0f)));
    mBypassCrossfadeFramesTotal = std::max(1, static_cast<int>(mSampleRate * (kBypassCrossfadeTimeMs / 1000.0f)));
}

float SpatializerNode::getDistanceGain(float distance) const {
    if (distance <= 1.8f) {
        float closeness = std::clamp((1.8f - distance) / 1.8f, 0.0f, 1.0f);
        return 1.0f + 0.16f * closeness;
    }
    float gain = 1.8f / std::max(1.8f, distance);
    return std::max(gain, 0.42f);
}

float SpatializerNode::getDistanceLowpassAlpha(float distance) const {
    if (distance <= 2.0f) return 1.0f;
    float alpha = 1.0f / (1.0f + 0.06f * (distance - 2.0f));
    return std::clamp(alpha, 0.45f, 1.0f);
}

void SpatializerNode::process(float* buffer, int32_t numFrames, int32_t numChannels) {
    bool active = mSpatializerEnabled.load(std::memory_order_relaxed)
               && mHrtfLoaded.load(std::memory_order_acquire)
               && numChannels == 2;

    if (!active && mBypassMix <= 0.0f) {
        // Keep smoothed orb coordinates tracking live position even during Stereo A/B bypass
        // so releasing hold-to-compare resumes at the exact orb position with zero jump.
        mSmoothPosX = mPosX.load(std::memory_order_relaxed);
        mSmoothPosY = mPosY.load(std::memory_order_relaxed);
        mSmoothPosZ = mPosZ.load(std::memory_order_relaxed);
        mSmoothPosInitialized = true;
        return;
    }

    if (numFrames <= 0) return;

    // Only clear delay/filter state when fading up from complete bypass (mBypassMix == 0.0).
    // Mid-crossfade rapid toggles reverse smoothly without ever wiping wet history or popping.
    if (active && mBypassMix <= 0.0f) {
        resetFilterStates();
        mForceHrirRefresh.store(true, std::memory_order_release);
    }

    // Slice large Bluetooth/A2DP bursts into 256-frame (~5.3 ms) sub-blocks
    constexpr int32_t kSubBlockFrames = 256;
    int32_t offset = 0;
    while (offset < numFrames) {
        int32_t chunk = std::min(kSubBlockFrames, numFrames - offset);
        processSubBlock(buffer + offset * 2, chunk, active);
        offset += chunk;
    }
}

void SpatializerNode::processSubBlock(float* buffer, int32_t numFrames, bool active) {
    const float sr = static_cast<float>(std::max(8000, mSampleRate));
    const float rawX = mPosX.load(std::memory_order_relaxed);
    const float rawY = mPosY.load(std::memory_order_relaxed);
    const float rawZ = mPosZ.load(std::memory_order_relaxed);

    if (!mSmoothPosInitialized) {
        mSmoothPosX = rawX;
        mSmoothPosY = rawY;
        mSmoothPosZ = rawZ;
        mSmoothPosInitialized = true;
    } else {
        const bool glaze = mAudioGlaze.load(std::memory_order_relaxed);
        const float tauSec = glaze ? 0.038f : 0.014f;
        const float dtSec = static_cast<float>(numFrames) / sr;
        const float alphaPos = 1.0f - std::exp(-dtSec / tauSec);
        mSmoothPosX += alphaPos * (rawX - mSmoothPosX);
        mSmoothPosY += alphaPos * (rawY - mSmoothPosY);
        mSmoothPosZ += alphaPos * (rawZ - mSmoothPosZ);
    }

    SphericalCoord target = cartesianToSpherical(mSmoothPosX, mSmoothPosY, mSmoothPosZ);

    float dAzim = std::abs(target.azimuthDeg - mLastAzimuth);
    if (dAzim > 180.0f) dAzim = 360.0f - dAzim;
    float dElev = std::abs(target.elevationDeg - mLastElevation);
    const float pinnaScale = mPinnaScale.load(std::memory_order_relaxed);
    const bool pinnaChanged = std::abs(pinnaScale - mLastPinnaScale) > 0.005f;
    const float spreadDeg = std::clamp(mStereoSpreadDeg.load(std::memory_order_relaxed), 0.0f, 60.0f);
    const bool spreadChanged = std::abs(spreadDeg - mLastSpreadDeg) > 0.35f;
    // Continuous transition from Point 8D (0 deg) into Dual-Source Stereo (12..60 deg) with zero gain jump
    const float wideFrac = std::clamp(spreadDeg / 12.0f, 0.0f, 1.0f);
    const bool wideStereo = (spreadDeg > 0.05f);

    int slot = mActiveSlot.load(std::memory_order_acquire);
    if (slot < 0 || slot >= kNumSlots || !mSlotLoaded[slot].load(std::memory_order_acquire)) {
        slot = mSlotLoaded[0].load(std::memory_order_acquire) ? 0 : (mSlotLoaded[1].load(std::memory_order_acquire) ? 1 : 2);
    }
    const uint32_t gen = mDatasetGeneration.load(std::memory_order_acquire);
    const bool datasetChanged = (slot != mLastSlot) || (gen != mLastGeneration);

    const bool forceRefresh = mForceHrirRefresh.load(std::memory_order_acquire);
    if (active && (forceRefresh || dAzim > kAngleThresholdDeg || dElev > kAngleThresholdDeg || pinnaChanged || datasetChanged || spreadChanged)) {
        // Dekker-style seq_cst handshake: announce acquisition BEFORE re-reading mActiveSlot
        // so concurrent 128<->256-tap hot-swaps can never mutate a slot this audio callback is about to read.
        mAudioReadingSlot.store(kSlotAcquiring, std::memory_order_seq_cst);
        slot = mActiveSlot.load(std::memory_order_seq_cst);
        if (slot < 0 || slot >= kNumSlots || !mSlotLoaded[slot].load(std::memory_order_acquire)) {
            slot = mSlotLoaded[0].load(std::memory_order_acquire) ? 0
                 : (mSlotLoaded[1].load(std::memory_order_acquire) ? 1 : 2);
        }
        mAudioReadingSlot.store(slot, std::memory_order_seq_cst);
        const uint32_t activeGen = mDatasetGeneration.load(std::memory_order_acquire);

        if (slot >= 0 && slot < kNumSlots && mSlotLoaded[slot].load(std::memory_order_acquire)) {
            bool firstInit = !mHrirsInitialized;
            mHrirsInitialized = true;
            mForceHrirRefresh.store(false, std::memory_order_release);
            mLastAzimuth = target.azimuthDeg;
            mLastElevation = target.elevationDeg;
            mLastPinnaScale = pinnaScale;
            mLastSpreadDeg = spreadDeg;
            mLastSlot = slot;
            mLastGeneration = activeGen;

            const int dbIrLen = std::clamp(static_cast<int>(mHrtfDbs[slot].getIrLength()), 64, kMaxIrLength);
            const float dbSr = static_cast<float>(std::max<uint32_t>(8000, mHrtfDbs[slot].getSampleRate()));
            const float effRateRatio = (dbSr / sr) * std::clamp(pinnaScale, 0.80f, 1.25f);
            const int effTaps = static_cast<int>(std::ceil(static_cast<float>(dbIrLen) / std::max(effRateRatio, 0.25f)));
            mActiveIrLength.store((effTaps > 128) ? 256 : 128, std::memory_order_relaxed);

            // Q0.2: record HRIR work telemetry on audio thread
            HrirRefreshSource src = HrirRefreshSource::DirectionChange;
            if (firstInit) {
                src = HrirRefreshSource::InitialLoad;
            } else if (datasetChanged) {
                src = HrirRefreshSource::DatasetSwap;
            } else if (pinnaChanged || spreadChanged || forceRefresh) {
                src = HrirRefreshSource::ParamChange;
            }
            mHrirRefreshSource.store(static_cast<int>(src), std::memory_order_relaxed);
            const uint64_t callsThisRefresh = wideStereo ? 2ULL : 1ULL;
            mHrirRefreshCount.fetch_add(callsThisRefresh, std::memory_order_relaxed);
            mAudioThreadHrirRefreshCount.fetch_add(callsThisRefresh, std::memory_order_relaxed);

            if (!firstInit) {
                if (mCrossfadeFramesLeft > 0) {
                    float t = 1.0f - static_cast<float>(mCrossfadeFramesLeft) /
                              static_cast<float>(std::max(1, mCrossfadeFramesTotal));
                    float fadeIn = std::sin(t * static_cast<float>(M_PI) * 0.5f);
                    float fadeOut = std::cos(t * static_cast<float>(M_PI) * 0.5f);
                    for (int k = 0; k < kMaxIrLength; ++k) {
                        mRevIrActiveLL[k] = mRevIrActiveLL[k] * fadeOut + mRevIrTargetLL[k] * fadeIn;
                        mRevIrActiveLR[k] = mRevIrActiveLR[k] * fadeOut + mRevIrTargetLR[k] * fadeIn;
                        mRevIrActiveRL[k] = mRevIrActiveRL[k] * fadeOut + mRevIrTargetRL[k] * fadeIn;
                        mRevIrActiveRR[k] = mRevIrActiveRR[k] * fadeOut + mRevIrTargetRR[k] * fadeIn;
                    }
                } else {
                    mRevIrActiveLL = mRevIrTargetLL;
                    mRevIrActiveLR = mRevIrTargetLR;
                    mRevIrActiveRL = mRevIrTargetRL;
                    mRevIrActiveRR = mRevIrTargetRR;
                }
            }

            if (wideStereo) {
                // Smooth Dual-Source Stereo Binaural: virtual speakers at +/-spreadDeg * cos(el)
                // Gain smoothly interpolates from 0.50 (Point 8D at 0 deg) to kWideStereoGain (12..60 deg)
                const float dualGain = 0.50f + (kWideStereoGain - 0.50f) * wideFrac;
                float elRad = target.elevationDeg * (static_cast<float>(M_PI) / 180.0f);
                float effSpread = spreadDeg * std::max(0.0f, std::cos(elRad));
                float azL = wrap360(target.azimuthDeg - effSpread);
                float azR = wrap360(target.azimuthDeg + effSpread);

                mHrtfDbs[slot].getInterpolatedHrir(azL, target.elevationDeg,
                                                   mTempLeftIr.data(), mTempRightIr.data(),
                                                   kMaxIrLength, mSampleRate, pinnaScale);
                for (int k = 0; k < kMaxIrLength; ++k) {
                    int rev = kMaxIrLength - 1 - k;
                    mRevIrTargetLL[k] = mTempLeftIr[rev] * dualGain;
                    mRevIrTargetLR[k] = mTempRightIr[rev] * dualGain;
                }

                mHrtfDbs[slot].getInterpolatedHrir(azR, target.elevationDeg,
                                                   mTempLeftIr.data(), mTempRightIr.data(),
                                                   kMaxIrLength, mSampleRate, pinnaScale);
                for (int k = 0; k < kMaxIrLength; ++k) {
                    int rev = kMaxIrLength - 1 - k;
                    mRevIrTargetRL[k] = mTempLeftIr[rev] * dualGain;
                    mRevIrTargetRR[k] = mTempRightIr[rev] * dualGain;
                }
            } else {
                // Point 8D mode: tight single-point spatialized orb
                mHrtfDbs[slot].getInterpolatedHrir(target.azimuthDeg, target.elevationDeg,
                                                   mTempLeftIr.data(), mTempRightIr.data(),
                                                   kMaxIrLength, mSampleRate, pinnaScale);
                for (int k = 0; k < kMaxIrLength; ++k) {
                    int rev = kMaxIrLength - 1 - k;
                    float lTap = mTempLeftIr[rev] * 0.5f;
                    float rTap = mTempRightIr[rev] * 0.5f;
                    mRevIrTargetLL[k] = lTap;
                    mRevIrTargetRL[k] = lTap;
                    mRevIrTargetLR[k] = rTap;
                    mRevIrTargetRR[k] = rTap;
                }
            }

            if (firstInit) {
                mRevIrActiveLL = mRevIrTargetLL;
                mRevIrActiveLR = mRevIrTargetLR;
                mRevIrActiveRL = mRevIrTargetRL;
                mRevIrActiveRR = mRevIrTargetRR;
                mCrossfadeFramesLeft = 0;
            } else {
                mCrossfadeFramesLeft = mCrossfadeFramesTotal;
            }
        }
        mAudioReadingSlot.store(kSlotNone, std::memory_order_seq_cst);
    }

    const float distGain = getDistanceGain(target.distance);
    const float distAlpha = getDistanceLowpassAlpha(target.distance);
    const float targetElevNorm = std::clamp(target.elevationDeg / 90.0f, -1.0f, 1.0f);
    const float targetEnhMix = mEnhancedElevation.load(std::memory_order_relaxed) ? 1.0f : 0.0f;
    const float targetSideMix = (1.0f - wideFrac) *
        (kStereoSideBlend * std::clamp(1.1f - target.distance * 0.12f, 0.5f, 1.0f));
    const float targetKemarChar = (slot == 0) ? 1.0f : 0.0f;
    const float targetBassAnchor = mBassAnchor.load(std::memory_order_relaxed) ? 1.0f : 0.0f;

    const int roomMode = mRoomMode.load(std::memory_order_relaxed);
    float targetRoomWet = 0.24f;
    float targetRoomFb = 0.10f;
    if (roomMode == 0) {
        targetRoomWet = 0.03f;
        targetRoomFb = 0.00f;
    } else if (roomMode == 2) {
        targetRoomWet = 0.34f;
        targetRoomFb = 0.22f;
    }
    const float targetRoomScale = std::clamp(mRoomSizeScale.load(std::memory_order_relaxed), 0.50f, 2.20f);
    const float targetRoomDamp = std::clamp(mRoomDampingAlpha.load(std::memory_order_relaxed), 0.15f, 0.60f);

    float rearFactor = 0.0f;
    if (target.azimuthDeg > 90.0f && target.azimuthDeg < 270.0f) {
        rearFactor = 1.0f - std::abs(target.azimuthDeg - 180.0f) / 90.0f;
    }
    const float baseAlpha = std::clamp(distAlpha * (1.0f - rearFactor * 0.26f), 0.25f, 1.0f);
    const float distRoomScale = 0.72f + 0.28f * std::clamp(target.distance / 3.0f, 0.0f, 1.0f);
    const float smoothCoeff = mElevSmoothCoeff;
    const bool useFast128 = (mActiveIrLength.load(std::memory_order_relaxed) <= 128);
    mTotalSubBlocks.fetch_add(1, std::memory_order_relaxed);
    if (mCrossfadeFramesLeft > 0) {
        mCrossfadeActiveSubBlocks.fetch_add(1, std::memory_order_relaxed);
    }

    for (int32_t i = 0; i < numFrames; ++i) {
        mSmoothedElevNorm += smoothCoeff * (targetElevNorm - mSmoothedElevNorm);
        mSmoothedEnhMix += smoothCoeff * (targetEnhMix - mSmoothedEnhMix);
        mSmoothedRoomWet += smoothCoeff * (targetRoomWet - mSmoothedRoomWet);
        mSmoothedRoomFb += smoothCoeff * (targetRoomFb - mSmoothedRoomFb);
        mSmoothedRoomScale += smoothCoeff * (targetRoomScale - mSmoothedRoomScale);
        mSmoothedRoomDamp += smoothCoeff * (targetRoomDamp - mSmoothedRoomDamp);
        mSmoothedSideMix += smoothCoeff * (targetSideMix - mSmoothedSideMix);
        mSmoothedKemarChar += smoothCoeff * (targetKemarChar - mSmoothedKemarChar);
        mSmoothedBassAnchor += smoothCoeff * (targetBassAnchor - mSmoothedBassAnchor);
        mSmoothedDistGain += smoothCoeff * (distGain - mSmoothedDistGain);

        const float upFactor = std::max(0.0f, mSmoothedElevNorm);
        const float downFactor = std::max(0.0f, -mSmoothedElevNorm);

        const float maxOverheadAdd = 0.190f + mSmoothedEnhMix * (0.380f - 0.190f);
        const float maxChestAdd = 0.188f + mSmoothedEnhMix * (0.333f - 0.188f);
        const float maxShoulderWet = 0.100f + mSmoothedEnhMix * (0.140f - 0.100f);
        const float maxTorsoShadow = 0.26f + mSmoothedEnhMix * (0.40f - 0.26f);

        const float overheadAdd = maxOverheadAdd * upFactor * std::sqrt(std::max(upFactor, 1e-6f));
        const float chestAdd = maxChestAdd * downFactor;
        const float shoulderWet = maxShoulderWet * upFactor;

        const float targetShoulderTap = std::clamp(sr * (0.00072f + 0.00023f * upFactor), 8.0f, static_cast<float>(kShoulderDelaySize - 4));
        mSmoothedShoulderTap += smoothCoeff * (targetShoulderTap - mSmoothedShoulderTap);

        float dryL = std::isfinite(buffer[i * 2]) ? buffer[i * 2] : 0.0f;
        float dryR = std::isfinite(buffer[i * 2 + 1]) ? buffer[i * 2 + 1] : 0.0f;

        // Optional < 100 Hz Bass Anchor (OFF by default): keeps deep sub-bass solid & centered in stereo
        float subL = mSubLpL.process(dryL);
        float subR = mSubLpR.process(dryR);
        float anchor = mSmoothedBassAnchor;
        float feedL = dryL - subL * anchor;
        float feedR = dryR - subR * anchor;
        float side = (feedL - feedR) * 0.5f;

        mHistIdx = (mHistIdx + 1) & (kMaxIrLength - 1);
        mHistL[mHistIdx] = feedL;
        mHistL[mHistIdx + kMaxIrLength] = feedL;
        mHistR[mHistIdx] = feedR;
        mHistR[mHistIdx + kMaxIrLength] = feedR;
        const float* __restrict histPtrL = &mHistL[mHistIdx + 1];
        const float* __restrict histPtrR = &mHistR[mHistIdx + 1];

        float outL = 0.0f;
        float outR = 0.0f;

        if (mCrossfadeFramesLeft > 0) {
            // Re-blend the 2x2 HRIR matrix every 16 samples (~0.33 ms @ 48 kHz)
            if ((i & 15) == 0) {
                float t = 1.0f - static_cast<float>(mCrossfadeFramesLeft) /
                          static_cast<float>(std::max(1, mCrossfadeFramesTotal));
                float fadeIn = std::sin(t * static_cast<float>(M_PI) * 0.5f);
                float fadeOut = std::cos(t * static_cast<float>(M_PI) * 0.5f);
                for (int k = 0; k < kMaxIrLength; ++k) {
                    mRevIrBlendLL[k] = mRevIrActiveLL[k] * fadeOut + mRevIrTargetLL[k] * fadeIn;
                    mRevIrBlendLR[k] = mRevIrActiveLR[k] * fadeOut + mRevIrTargetLR[k] * fadeIn;
                    mRevIrBlendRL[k] = mRevIrActiveRL[k] * fadeOut + mRevIrTargetRL[k] * fadeIn;
                    mRevIrBlendRR[k] = mRevIrActiveRR[k] * fadeOut + mRevIrTargetRR[k] * fadeIn;
                }
            }
            outL = dot256(histPtrL, mRevIrBlendLL.data()) + dot256(histPtrR, mRevIrBlendRL.data());
            outR = dot256(histPtrL, mRevIrBlendLR.data()) + dot256(histPtrR, mRevIrBlendRR.data());
            mCrossfadeFramesLeft--;
            if (mCrossfadeFramesLeft == 0) {
                mRevIrActiveLL = mRevIrTargetLL;
                mRevIrActiveLR = mRevIrTargetLR;
                mRevIrActiveRL = mRevIrTargetRL;
                mRevIrActiveRR = mRevIrTargetRR;
            }
        } else if (useFast128) {
            // 128-tap datasets (MIT KEMAR / KU100) live in the upper [128..255] half for 2x faster steady-state FIR
            outL = dot128(histPtrL + 128, mRevIrTargetLL.data() + 128)
                 + dot128(histPtrR + 128, mRevIrTargetRL.data() + 128);
            outR = dot128(histPtrL + 128, mRevIrTargetLR.data() + 128)
                 + dot128(histPtrR + 128, mRevIrTargetRR.data() + 128);
        } else {
            // Full 256-tap datasets (FABIAN torso, B&K HATS, HUTUBS, SONICOM)
            outL = dot256(histPtrL, mRevIrTargetLL.data()) + dot256(histPtrR, mRevIrTargetRL.data());
            outR = dot256(histPtrL, mRevIrTargetLR.data()) + dot256(histPtrR, mRevIrTargetRR.data());
        }

        // Distance + rear pinna + smooth below-head torso acoustic shadowing
        float combinedAlpha = std::clamp(baseAlpha * (1.0f - downFactor * maxTorsoShadow), 0.22f, 1.0f);
        mLowpassStateL = combinedAlpha * outL + (1.0f - combinedAlpha) * mLowpassStateL;
        mLowpassStateR = combinedAlpha * outR + (1.0f - combinedAlpha) * mLowpassStateR;
        if (!std::isfinite(mLowpassStateL)) mLowpassStateL = 0.0f;
        if (!std::isfinite(mLowpassStateR)) mLowpassStateR = 0.0f;
        outL = mLowpassStateL;
        outR = mLowpassStateR;

        // Click-free parallel fixed-pole elevation shelving + crisp MIT KEMAR pinna voicing
        float hiL = mOverheadBandL.process(outL);
        float hiR = mOverheadBandR.process(outR);
        float loL = mChestBandL.process(outL);
        float loR = mChestBandR.process(outR);
        float pinL = mPinnaBandL.process(outL);
        float pinR = mPinnaBandR.process(outR);
        float pinnaAdd = 0.18f * mSmoothedKemarChar;
        outL += hiL * overheadAdd + loL * chestAdd + pinL * pinnaAdd;
        outR += hiR * overheadAdd + loR * chestAdd + pinR * pinnaAdd;

        // Soft low-pass-damped shoulder bounce (~0.85 ms, <15% wet) for overhead height cue
        mShoulderDelayL[mShoulderDelayIdx] = outL;
        mShoulderDelayR[mShoulderDelayIdx] = outR;
        float shRawL = readDelayFrac(mShoulderDelayL, mShoulderDelayIdx, mSmoothedShoulderTap);
        float shRawR = readDelayFrac(mShoulderDelayR, mShoulderDelayIdx, mSmoothedShoulderTap);
        mShoulderDelayIdx = (mShoulderDelayIdx + 1) & (kShoulderDelaySize - 1);

        mShoulderLpL = 0.36f * shRawL + 0.64f * mShoulderLpL;
        mShoulderLpR = 0.36f * shRawR + 0.64f * mShoulderLpR;
        if (!std::isfinite(mShoulderLpL)) mShoulderLpL = 0.0f;
        if (!std::isfinite(mShoulderLpR)) mShoulderLpR = 0.0f;
        outL += mShoulderLpL * shoulderWet;
        outR += mShoulderLpR * shoulderWet;

        // Protect output headroom so elevation & pinna boosts never clip loud mastered tracks
        float elevHeadroom = 1.0f / (1.0f + 0.28f * overheadAdd + 0.22f * chestAdd + 0.35f * shoulderWet + 0.20f * pinnaAdd);
        float spatialL = outL * mSmoothedDistGain * kWetGainBoost * elevHeadroom;
        float spatialR = outR * mSmoothedDistGain * kWetGainBoost * elevHeadroom;

        // 4-tap decorrelated early-reflection room externalizer (tunable size & wall damping)
        const float timeScale = mSmoothedRoomScale * (1.0f - 0.14f * upFactor + 0.16f * downFactor);
        const float rFeedL = std::clamp(spatialL + mRoomLpR * mSmoothedRoomFb, -4.0f, 4.0f);
        const float rFeedR = std::clamp(spatialR + mRoomLpL * mSmoothedRoomFb, -4.0f, 4.0f);
        mRoomDelayL[mRoomDelayIdx] = rFeedL;
        mRoomDelayR[mRoomDelayIdx] = rFeedR;

        float reflL = 0.34f * readDelayFrac(mRoomDelayR, mRoomDelayIdx, sr * 0.0074f * timeScale)
                    - 0.26f * readDelayFrac(mRoomDelayL, mRoomDelayIdx, sr * 0.0138f * timeScale)
                    + 0.22f * readDelayFrac(mRoomDelayR, mRoomDelayIdx, sr * 0.0196f * timeScale)
                    - 0.18f * readDelayFrac(mRoomDelayL, mRoomDelayIdx, sr * 0.0263f * timeScale);
        float reflR = 0.34f * readDelayFrac(mRoomDelayL, mRoomDelayIdx, sr * 0.0091f * timeScale)
                    - 0.26f * readDelayFrac(mRoomDelayR, mRoomDelayIdx, sr * 0.0159f * timeScale)
                    + 0.22f * readDelayFrac(mRoomDelayL, mRoomDelayIdx, sr * 0.0224f * timeScale)
                    - 0.18f * readDelayFrac(mRoomDelayR, mRoomDelayIdx, sr * 0.0298f * timeScale);
        mRoomDelayIdx = (mRoomDelayIdx + 1) & (kRoomDelaySize - 1);

        const float dampAlpha = mSmoothedRoomDamp;
        mRoomLpL = dampAlpha * reflL + (1.0f - dampAlpha) * mRoomLpL;
        mRoomLpR = dampAlpha * reflR + (1.0f - dampAlpha) * mRoomLpR;
        if (!std::isfinite(mRoomLpL)) mRoomLpL = 0.0f;
        if (!std::isfinite(mRoomLpR)) mRoomLpR = 0.0f;

        const float datasetRoomFactor = 1.04f - 0.18f * mSmoothedKemarChar;
        const float roomMix = mSmoothedRoomWet * distRoomScale * datasetRoomFactor;
        const float roomHeadroom = 1.0f / (1.0f + 0.22f * roomMix);

        // Recombine anchored stereo sub-bass (< 100 Hz) with matched headroom so extreme Bass Anchor + 60 deg spread + Hall never pumps the limiter
        const float anchorHeadroom = 1.0f / (1.0f + 0.08f * anchor);
        const float subRecombineL = subL * anchor * mSmoothedDistGain * roomHeadroom * anchorHeadroom;
        const float subRecombineR = subR * anchor * mSmoothedDistGain * roomHeadroom * anchorHeadroom;
        float wetL = (spatialL + (side * mSmoothedSideMix) + (mRoomLpL * roomMix)) * roomHeadroom * anchorHeadroom + subRecombineL;
        float wetR = (spatialR - (side * mSmoothedSideMix) + (mRoomLpR * roomMix)) * roomHeadroom * anchorHeadroom + subRecombineR;

        const float targetBypassMix = active ? 1.0f : 0.0f;
        const float bypassStep = 1.0f / static_cast<float>(std::max(1, mBypassCrossfadeFramesTotal));
        if (mBypassMix != targetBypassMix) {
            if (mBypassMix < targetBypassMix) {
                mBypassMix = std::min(1.0f, mBypassMix + bypassStep);
            } else {
                mBypassMix = std::max(0.0f, mBypassMix - bypassStep);
            }
            float angle = mBypassMix * (static_cast<float>(M_PI) * 0.5f);
            float wetMix = std::sin(angle);
            float dryMix = std::cos(angle);
            buffer[i * 2]     = wetL * wetMix + dryL * dryMix;
            buffer[i * 2 + 1] = wetR * wetMix + dryR * dryMix;
        } else if (active) {
            buffer[i * 2]     = wetL;
            buffer[i * 2 + 1] = wetR;
        }
    }
}

} // namespace arbiter
