#include "SpatializerNode.h"
#include <algorithm>
#include <cmath>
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
constexpr float kRoomAmbienceWet = 0.13f;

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

SphericalCoord cartesianToSpherical(float x, float y, float z) {
    float distance = std::sqrt(x * x + y * y + z * z);
    float azimuth = std::atan2(x, -z) * (180.0f / static_cast<float>(M_PI));
    if (azimuth < 0.0f) azimuth += 360.0f;
    float elevation = (distance > 1e-6f)
        ? std::asin(std::clamp(y / distance, -1.0f, 1.0f)) * (180.0f / static_cast<float>(M_PI))
        : 0.0f;
    return {azimuth, elevation, distance};
}

SpatializerNode::SpatializerNode() {
    mRevIrActiveL[kIrLength - 1] = 1.0f;
    mRevIrActiveR[kIrLength - 1] = 1.0f;
    mRevIrTargetL[kIrLength - 1] = 1.0f;
    mRevIrTargetR[kIrLength - 1] = 1.0f;
    configureElevationFilters(48000);
}

void SpatializerNode::configureElevationFilters(int sampleRate) {
    float sr = static_cast<float>(std::max(8000, sampleRate));
    mOverheadBandL.configure(8000.0f, 1.15f, sr);
    mOverheadBandR.configure(8000.0f, 1.15f, sr);
    mChestBandL.configure(260.0f, 0.90f, sr);
    mChestBandR.configure(260.0f, 0.90f, sr);
    mElevSmoothCoeff = 1.0f - std::exp(-1.0f / (0.028f * sr));
    mSmoothedTapL = std::clamp(sr * 0.0115f, 64.0f, static_cast<float>(kRoomDelaySize - 4));
    mSmoothedTapR = std::clamp(sr * 0.0172f, 64.0f, static_cast<float>(kRoomDelaySize - 4));
    mSmoothedShoulderTap = std::clamp(sr * 0.00085f, 8.0f, static_cast<float>(kShoulderDelaySize - 4));
}

void SpatializerNode::resetFilterStates() {
    mMonoHistory.fill(0.0f);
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
    resetFilterStates();

    mCrossfadeFramesTotal = std::max(1, static_cast<int>(mSampleRate * (kCrossfadeTimeMs / 1000.0f)));
    mBypassCrossfadeFramesTotal = std::max(1, static_cast<int>(mSampleRate * (kBypassCrossfadeTimeMs / 1000.0f)));
    mLastAzimuth = -1000.0f;
    mLastElevation = -1000.0f;

    mHrtfLoaded.store(true, std::memory_order_release);
}

#ifdef __ANDROID__
bool SpatializerNode::init(AAssetManager* assetManager, int maxBlockSize, int sampleRate,
                           const char* assetPath, const char* secondaryAssetPath) {
    mDatasetLoaded[0] = mHrtfDbs[0].loadFromAsset(assetManager, assetPath);
    if (mDatasetLoaded[0]) {
        LOGI("Loaded primary HRTF database from assets: %s", assetPath);
    } else {
        LOGE("Failed to load primary HRTF database from assets: %s", assetPath);
    }
    if (secondaryAssetPath) {
        mDatasetLoaded[1] = mHrtfDbs[1].loadFromAsset(assetManager, secondaryAssetPath);
        if (mDatasetLoaded[1]) {
            LOGI("Loaded secondary HRTF database from assets: %s", secondaryAssetPath);
        } else {
            LOGE("Failed to load secondary HRTF database from assets: %s", secondaryAssetPath);
        }
    }
    if (!mDatasetLoaded[0] && !mDatasetLoaded[1]) {
        return false;
    }
    prepareBuffers(maxBlockSize, sampleRate);
    return true;
}
#endif

bool SpatializerNode::initFromFile(const char* path, int maxBlockSize, int sampleRate) {
    mDatasetLoaded[0] = mHrtfDbs[0].loadFromFile(path);
    if (!mDatasetLoaded[0]) {
        return false;
    }
    prepareBuffers(maxBlockSize, sampleRate);
    return true;
}

bool SpatializerNode::loadSecondaryFromFile(const char* path) {
    mDatasetLoaded[1] = mHrtfDbs[1].loadFromFile(path);
    return mDatasetLoaded[1];
}

void SpatializerNode::setPosition(float x, float y, float z) {
    mPosX.store(x, std::memory_order_relaxed);
    mPosY.store(y, std::memory_order_relaxed);
    mPosZ.store(z, std::memory_order_relaxed);
}

void SpatializerNode::setSphericalPosition(float azimuthDeg, float elevationDeg, float distance) {
    float clampedDist = std::max(distance, 0.01f);
    float clampedElev = std::clamp(elevationDeg, -90.0f, 90.0f);
    float azRad = azimuthDeg * (static_cast<float>(M_PI) / 180.0f);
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
    mPinnaScale.store(std::clamp(scale, 0.80f, 1.25f), std::memory_order_relaxed);
}

void SpatializerNode::setHrtfDataset(int datasetIndex) {
    mActiveDataset.store(std::clamp(datasetIndex, 0, kNumDatasets - 1), std::memory_order_relaxed);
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

void SpatializerNode::configure(int32_t sampleRate, int32_t channels) {
    (void)channels;
    int validSr = (sampleRate > 0) ? sampleRate : 48000;
    if (mSampleRate != validSr) {
        mSampleRate = validSr;
        configureElevationFilters(mSampleRate);
        mLastAzimuth = -1000.0f;
        mLastElevation = -1000.0f;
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

    if (!active && mBypassCrossfadeFramesLeft <= 0 && !mWasActive) {
        return;
    }

    if (numFrames <= 0) return;

    if (active && !mWasActive) {
        resetFilterStates();
        mBypassCrossfadeFramesLeft = mBypassCrossfadeFramesTotal;
        mLastAzimuth = -1000.0f;
        mLastElevation = -1000.0f;
        mSmoothPosInitialized = false;
    } else if (!active && mWasActive) {
        mBypassCrossfadeFramesLeft = mBypassCrossfadeFramesTotal;
    }
    mWasActive = active;

    // Slice large Bluetooth/A2DP bursts (e.g. 5130 frames = 116 ms) into 256-frame (~5.8 ms) sub-blocks
    // so HRIR crossfades & position slewing never stair-step.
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
    int ds = mActiveDataset.load(std::memory_order_relaxed);
    if (ds < 0 || ds >= kNumDatasets || !mDatasetLoaded[ds]) {
        ds = mDatasetLoaded[0] ? 0 : 1;
    }
    const bool datasetChanged = (ds != mLastDataset);

    if (active && (dAzim > kAngleThresholdDeg || dElev > kAngleThresholdDeg || pinnaChanged || datasetChanged)) {
        bool firstInit = (mLastAzimuth < -500.0f);
        mLastAzimuth = target.azimuthDeg;
        mLastElevation = target.elevationDeg;
        mLastPinnaScale = pinnaScale;
        mLastDataset = ds;

        mHrtfDbs[ds].getInterpolatedHrir(target.azimuthDeg, target.elevationDeg,
                                         mTempLeftIr.data(), mTempRightIr.data(),
                                         kIrLength, mSampleRate, pinnaScale);

        if (firstInit) {
            for (int k = 0; k < kIrLength; ++k) {
                int rev = kIrLength - 1 - k;
                mRevIrActiveL[k] = mTempLeftIr[rev];
                mRevIrActiveR[k] = mTempRightIr[rev];
                mRevIrTargetL[k] = mTempLeftIr[rev];
                mRevIrTargetR[k] = mTempRightIr[rev];
            }
            mCrossfadeFramesLeft = 0;
        } else {
            if (mCrossfadeFramesLeft > 0) {
                float t = 1.0f - static_cast<float>(mCrossfadeFramesLeft) /
                          static_cast<float>(std::max(1, mCrossfadeFramesTotal));
                float fadeIn = std::sin(t * static_cast<float>(M_PI) * 0.5f);
                float fadeOut = std::cos(t * static_cast<float>(M_PI) * 0.5f);
                for (int k = 0; k < kIrLength; ++k) {
                    mRevIrActiveL[k] = mRevIrActiveL[k] * fadeOut + mRevIrTargetL[k] * fadeIn;
                    mRevIrActiveR[k] = mRevIrActiveR[k] * fadeOut + mRevIrTargetR[k] * fadeIn;
                }
            } else {
                mRevIrActiveL = mRevIrTargetL;
                mRevIrActiveR = mRevIrTargetR;
            }
            for (int k = 0; k < kIrLength; ++k) {
                int rev = kIrLength - 1 - k;
                mRevIrTargetL[k] = mTempLeftIr[rev];
                mRevIrTargetR[k] = mTempRightIr[rev];
            }
            mCrossfadeFramesLeft = mCrossfadeFramesTotal;
        }
    }

    const float distGain = getDistanceGain(target.distance);
    const float distAlpha = getDistanceLowpassAlpha(target.distance);
    const float targetElevNorm = std::clamp(target.elevationDeg / 90.0f, -1.0f, 1.0f);
    const float targetEnhMix = mEnhancedElevation.load(std::memory_order_relaxed) ? 1.0f : 0.0f;

    float rearFactor = 0.0f;
    if (target.azimuthDeg > 90.0f && target.azimuthDeg < 270.0f) {
        rearFactor = 1.0f - std::abs(target.azimuthDeg - 180.0f) / 90.0f;
    }
    const float baseAlpha = std::clamp(distAlpha * (1.0f - rearFactor * 0.26f), 0.25f, 1.0f);

    const float distRoomMix = kRoomAmbienceWet * (0.65f + 0.35f * std::clamp(target.distance / 3.0f, 0.0f, 1.0f));
    const float sideScale = kStereoSideBlend * std::clamp(1.1f - target.distance * 0.12f, 0.5f, 1.0f);
    const float smoothCoeff = mElevSmoothCoeff;

    for (int32_t i = 0; i < numFrames; ++i) {
        // Per-sample smoothing of elevation, curve strength, and reflection tap times (zero zipper noise)
        mSmoothedElevNorm += smoothCoeff * (targetElevNorm - mSmoothedElevNorm);
        mSmoothedEnhMix += smoothCoeff * (targetEnhMix - mSmoothedEnhMix);

        const float upFactor = std::max(0.0f, mSmoothedElevNorm);
        const float downFactor = std::max(0.0f, -mSmoothedElevNorm);

        // Natural (+1.5 dB @ 8 kHz, +1.5 dB @ 260 Hz, 10% shoulder) vs Enhanced 3D (+2.8 dB, +2.5 dB, 14%)
        // Refined for Diffuse-Field Equalized HRTFs so overhead cues stay vivid without sibilant treble glare
        const float maxOverheadAdd = 0.190f + mSmoothedEnhMix * (0.380f - 0.190f);
        const float maxChestAdd = 0.188f + mSmoothedEnhMix * (0.333f - 0.188f);
        const float maxShoulderWet = 0.100f + mSmoothedEnhMix * (0.140f - 0.100f);
        const float maxTorsoShadow = 0.26f + mSmoothedEnhMix * (0.40f - 0.26f);

        const float overheadAdd = maxOverheadAdd * upFactor * std::sqrt(std::max(upFactor, 1e-6f));
        const float chestAdd = maxChestAdd * downFactor;
        const float shoulderWet = maxShoulderWet * upFactor;

        const float targetTapL = std::clamp(sr * (0.0115f - 0.0028f * upFactor + 0.0030f * downFactor), 64.0f, static_cast<float>(kRoomDelaySize - 4));
        const float targetTapR = std::clamp(sr * (0.0172f - 0.0032f * upFactor + 0.0034f * downFactor), 64.0f, static_cast<float>(kRoomDelaySize - 4));
        const float targetShoulderTap = std::clamp(sr * (0.00072f + 0.00023f * upFactor), 8.0f, static_cast<float>(kShoulderDelaySize - 4));
        mSmoothedTapL += smoothCoeff * (targetTapL - mSmoothedTapL);
        mSmoothedTapR += smoothCoeff * (targetTapR - mSmoothedTapR);
        mSmoothedShoulderTap += smoothCoeff * (targetShoulderTap - mSmoothedShoulderTap);

        float dryL = buffer[i * 2];
        float dryR = buffer[i * 2 + 1];
        float mid = (dryL + dryR) * 0.5f;
        float side = (dryL - dryR) * 0.5f;

        mHistIdx = (mHistIdx + 1) & (kIrLength - 1);
        mMonoHistory[mHistIdx] = mid;
        mMonoHistory[mHistIdx + kIrLength] = mid;
        const float* __restrict histPtr = &mMonoHistory[mHistIdx + 1];

        float outL = 0.0f;
        float outR = 0.0f;

        if (mCrossfadeFramesLeft > 0) {
            float aL = dot128(histPtr, mRevIrActiveL.data());
            float aR = dot128(histPtr, mRevIrActiveR.data());
            float bL = dot128(histPtr, mRevIrTargetL.data());
            float bR = dot128(histPtr, mRevIrTargetR.data());

            float t = 1.0f - static_cast<float>(mCrossfadeFramesLeft) /
                      static_cast<float>(std::max(1, mCrossfadeFramesTotal));
            float fadeIn = std::sin(t * static_cast<float>(M_PI) * 0.5f);
            float fadeOut = std::cos(t * static_cast<float>(M_PI) * 0.5f);
            outL = aL * fadeOut + bL * fadeIn;
            outR = aR * fadeOut + bR * fadeIn;
            mCrossfadeFramesLeft--;
            if (mCrossfadeFramesLeft == 0) {
                mRevIrActiveL = mRevIrTargetL;
                mRevIrActiveR = mRevIrTargetR;
            }
        } else {
            outL = dot128(histPtr, mRevIrTargetL.data());
            outR = dot128(histPtr, mRevIrTargetR.data());
        }

        // Distance + rear pinna + smooth below-head torso acoustic shadowing
        float combinedAlpha = std::clamp(baseAlpha * (1.0f - downFactor * maxTorsoShadow), 0.22f, 1.0f);
        mLowpassStateL = combinedAlpha * outL + (1.0f - combinedAlpha) * mLowpassStateL;
        mLowpassStateR = combinedAlpha * outR + (1.0f - combinedAlpha) * mLowpassStateR;
        outL = mLowpassStateL;
        outR = mLowpassStateR;

        // Click-free parallel fixed-pole elevation shelving (8 kHz overhead air + 260 Hz chest/floor body)
        float hiL = mOverheadBandL.process(outL);
        float hiR = mOverheadBandR.process(outR);
        float loL = mChestBandL.process(outL);
        float loR = mChestBandR.process(outR);
        outL += hiL * overheadAdd + loL * chestAdd;
        outR += hiR * overheadAdd + loR * chestAdd;

        // Soft low-pass-damped shoulder bounce (~0.85 ms, <15% wet) for natural overhead height cue
        mShoulderDelayL[mShoulderDelayIdx] = outL;
        mShoulderDelayR[mShoulderDelayIdx] = outR;
        float shRawL = readDelayFrac(mShoulderDelayL, mShoulderDelayIdx, mSmoothedShoulderTap);
        float shRawR = readDelayFrac(mShoulderDelayR, mShoulderDelayIdx, mSmoothedShoulderTap);
        mShoulderDelayIdx = (mShoulderDelayIdx + 1) & (kShoulderDelaySize - 1);

        mShoulderLpL = 0.36f * shRawL + 0.64f * mShoulderLpL;
        mShoulderLpR = 0.36f * shRawR + 0.64f * mShoulderLpR;
        outL += mShoulderLpL * shoulderWet;
        outR += mShoulderLpR * shoulderWet;

        // Protect output headroom so elevation boosts never clip loud mastered tracks
        float elevHeadroom = 1.0f / (1.0f + 0.28f * overheadAdd + 0.22f * chestAdd + 0.35f * shoulderWet);
        float spatialL = outL * distGain * kWetGainBoost * elevHeadroom;
        float spatialR = outR * distGain * kWetGainBoost * elevHeadroom;

        // Elevation-coupled cross-ear early reflections (linearly interpolated fractional taps)
        mRoomDelayL[mRoomDelayIdx] = spatialL;
        mRoomDelayR[mRoomDelayIdx] = spatialR;
        float reflL = readDelayFrac(mRoomDelayR, mRoomDelayIdx, mSmoothedTapL);
        float reflR = readDelayFrac(mRoomDelayL, mRoomDelayIdx, mSmoothedTapR);
        mRoomDelayIdx = (mRoomDelayIdx + 1) & (kRoomDelaySize - 1);

        mRoomLpL = 0.35f * reflL + 0.65f * mRoomLpL;
        mRoomLpR = 0.35f * reflR + 0.65f * mRoomLpR;

        float wetL = spatialL + (side * sideScale) + (mRoomLpL * distRoomMix);
        float wetR = spatialR - (side * sideScale) + (mRoomLpR * distRoomMix);

        if (mBypassCrossfadeFramesLeft > 0) {
            float t = 1.0f - static_cast<float>(mBypassCrossfadeFramesLeft) /
                      static_cast<float>(std::max(1, mBypassCrossfadeFramesTotal));
            float wetMix = active
                ? std::sin(t * static_cast<float>(M_PI) * 0.5f)
                : std::cos(t * static_cast<float>(M_PI) * 0.5f);
            float dryMix = active
                ? std::cos(t * static_cast<float>(M_PI) * 0.5f)
                : std::sin(t * static_cast<float>(M_PI) * 0.5f);
            buffer[i * 2]     = wetL * wetMix + dryL * dryMix;
            buffer[i * 2 + 1] = wetR * wetMix + dryR * dryMix;
            mBypassCrossfadeFramesLeft--;
        } else if (active) {
            buffer[i * 2]     = wetL;
            buffer[i * 2 + 1] = wetR;
        }
    }
}

} // namespace arbiter
