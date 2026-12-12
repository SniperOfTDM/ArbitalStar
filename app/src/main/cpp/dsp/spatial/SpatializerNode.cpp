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
constexpr float kWideStereoGain = 0.62f;
constexpr float kWideStereoSpreadDeg = 30.0f;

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
    mRevIrActiveLL[kIrLength - 1] = 1.0f;
    mRevIrActiveRR[kIrLength - 1] = 1.0f;
    mRevIrTargetLL[kIrLength - 1] = 1.0f;
    mRevIrTargetRR[kIrLength - 1] = 1.0f;
    mRevIrBlendLL[kIrLength - 1] = 1.0f;
    mRevIrBlendRR[kIrLength - 1] = 1.0f;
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
    mElevSmoothCoeff = 1.0f - std::exp(-1.0f / (0.028f * sr));
    mSmoothedShoulderTap = std::clamp(sr * 0.00085f, 8.0f, static_cast<float>(kShoulderDelaySize - 4));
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
    mLastDataset = -1;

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

void SpatializerNode::setWideStereoEnabled(bool enabled) {
    mWideStereo.store(enabled, std::memory_order_relaxed);
}

void SpatializerNode::setRoomMode(int mode) {
    mRoomMode.store(std::clamp(mode, 0, 2), std::memory_order_relaxed);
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
    const bool wideStereo = mWideStereo.load(std::memory_order_relaxed);
    const bool wideChanged = (wideStereo != mLastWideStereo);

    int ds = mActiveDataset.load(std::memory_order_relaxed);
    if (ds < 0 || ds >= kNumDatasets || !mDatasetLoaded[ds]) {
        ds = mDatasetLoaded[0] ? 0 : 1;
    }
    const bool datasetChanged = (ds != mLastDataset);

    if (active && (dAzim > kAngleThresholdDeg || dElev > kAngleThresholdDeg || pinnaChanged || datasetChanged || wideChanged)) {
        bool firstInit = (mLastAzimuth < -500.0f);
        mLastAzimuth = target.azimuthDeg;
        mLastElevation = target.elevationDeg;
        mLastPinnaScale = pinnaScale;
        mLastDataset = ds;
        mLastWideStereo = wideStereo;

        if (!firstInit) {
            if (mCrossfadeFramesLeft > 0) {
                float t = 1.0f - static_cast<float>(mCrossfadeFramesLeft) /
                          static_cast<float>(std::max(1, mCrossfadeFramesTotal));
                float fadeIn = std::sin(t * static_cast<float>(M_PI) * 0.5f);
                float fadeOut = std::cos(t * static_cast<float>(M_PI) * 0.5f);
                for (int k = 0; k < kIrLength; ++k) {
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
            // True Dual-Source Stereo Binaural: place L/R virtual monitors at +/-30 deg * cos(el)
            float elRad = target.elevationDeg * (static_cast<float>(M_PI) / 180.0f);
            float spread = kWideStereoSpreadDeg * std::max(0.0f, std::cos(elRad));
            float azL = wrap360(target.azimuthDeg - spread);
            float azR = wrap360(target.azimuthDeg + spread);

            mHrtfDbs[ds].getInterpolatedHrir(azL, target.elevationDeg,
                                             mTempLeftIr.data(), mTempRightIr.data(),
                                             kIrLength, mSampleRate, pinnaScale);
            for (int k = 0; k < kIrLength; ++k) {
                int rev = kIrLength - 1 - k;
                mRevIrTargetLL[k] = mTempLeftIr[rev] * kWideStereoGain;
                mRevIrTargetLR[k] = mTempRightIr[rev] * kWideStereoGain;
            }

            mHrtfDbs[ds].getInterpolatedHrir(azR, target.elevationDeg,
                                             mTempLeftIr.data(), mTempRightIr.data(),
                                             kIrLength, mSampleRate, pinnaScale);
            for (int k = 0; k < kIrLength; ++k) {
                int rev = kIrLength - 1 - k;
                mRevIrTargetRL[k] = mTempLeftIr[rev] * kWideStereoGain;
                mRevIrTargetRR[k] = mTempRightIr[rev] * kWideStereoGain;
            }
        } else {
            // Point 8D mode: tight single-point spatialized orb
            mHrtfDbs[ds].getInterpolatedHrir(target.azimuthDeg, target.elevationDeg,
                                             mTempLeftIr.data(), mTempRightIr.data(),
                                             kIrLength, mSampleRate, pinnaScale);
            for (int k = 0; k < kIrLength; ++k) {
                int rev = kIrLength - 1 - k;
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

    const float distGain = getDistanceGain(target.distance);
    const float distAlpha = getDistanceLowpassAlpha(target.distance);
    const float targetElevNorm = std::clamp(target.elevationDeg / 90.0f, -1.0f, 1.0f);
    const float targetEnhMix = mEnhancedElevation.load(std::memory_order_relaxed) ? 1.0f : 0.0f;
    const float targetSideMix = wideStereo
        ? 0.0f
        : (kStereoSideBlend * std::clamp(1.1f - target.distance * 0.12f, 0.5f, 1.0f));
    const float targetKemarChar = (ds == 0) ? 1.0f : 0.0f;

    const int roomMode = mRoomMode.load(std::memory_order_relaxed);
    float targetRoomWet = 0.24f;
    float targetRoomFb = 0.10f;
    float targetRoomScale = 1.0f;
    float roomLpAlpha = 0.34f;
    if (roomMode == 0) {
        targetRoomWet = 0.03f;
        targetRoomFb = 0.00f;
        targetRoomScale = 0.85f;
        roomLpAlpha = 0.38f;
    } else if (roomMode == 2) {
        targetRoomWet = 0.34f;
        targetRoomFb = 0.22f;
        targetRoomScale = 1.85f;
        roomLpAlpha = 0.26f;
    }

    float rearFactor = 0.0f;
    if (target.azimuthDeg > 90.0f && target.azimuthDeg < 270.0f) {
        rearFactor = 1.0f - std::abs(target.azimuthDeg - 180.0f) / 90.0f;
    }
    const float baseAlpha = std::clamp(distAlpha * (1.0f - rearFactor * 0.26f), 0.25f, 1.0f);
    const float distRoomScale = 0.72f + 0.28f * std::clamp(target.distance / 3.0f, 0.0f, 1.0f);
    const float smoothCoeff = mElevSmoothCoeff;

    for (int32_t i = 0; i < numFrames; ++i) {
        // Per-sample smoothing of elevation, room externalizer, and dataset voicing (zero zipper noise)
        mSmoothedElevNorm += smoothCoeff * (targetElevNorm - mSmoothedElevNorm);
        mSmoothedEnhMix += smoothCoeff * (targetEnhMix - mSmoothedEnhMix);
        mSmoothedRoomWet += smoothCoeff * (targetRoomWet - mSmoothedRoomWet);
        mSmoothedRoomFb += smoothCoeff * (targetRoomFb - mSmoothedRoomFb);
        mSmoothedRoomScale += smoothCoeff * (targetRoomScale - mSmoothedRoomScale);
        mSmoothedSideMix += smoothCoeff * (targetSideMix - mSmoothedSideMix);
        mSmoothedKemarChar += smoothCoeff * (targetKemarChar - mSmoothedKemarChar);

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

        float dryL = buffer[i * 2];
        float dryR = buffer[i * 2 + 1];
        float side = (dryL - dryR) * 0.5f;

        mHistIdx = (mHistIdx + 1) & (kIrLength - 1);
        mHistL[mHistIdx] = dryL;
        mHistL[mHistIdx + kIrLength] = dryL;
        mHistR[mHistIdx] = dryR;
        mHistR[mHistIdx + kIrLength] = dryR;
        const float* __restrict histPtrL = &mHistL[mHistIdx + 1];
        const float* __restrict histPtrR = &mHistR[mHistIdx + 1];

        float outL = 0.0f;
        float outR = 0.0f;

        if (mCrossfadeFramesLeft > 0) {
            // Re-blend the 2x2 HRIR matrix every 16 samples (~0.33 ms @ 48 kHz) so crossfades stay
            // completely smooth while capping CPU cost to 4 dot128 calls/sample even under live orbit.
            if ((i & 15) == 0) {
                float t = 1.0f - static_cast<float>(mCrossfadeFramesLeft) /
                          static_cast<float>(std::max(1, mCrossfadeFramesTotal));
                float fadeIn = std::sin(t * static_cast<float>(M_PI) * 0.5f);
                float fadeOut = std::cos(t * static_cast<float>(M_PI) * 0.5f);
                for (int k = 0; k < kIrLength; ++k) {
                    mRevIrBlendLL[k] = mRevIrActiveLL[k] * fadeOut + mRevIrTargetLL[k] * fadeIn;
                    mRevIrBlendLR[k] = mRevIrActiveLR[k] * fadeOut + mRevIrTargetLR[k] * fadeIn;
                    mRevIrBlendRL[k] = mRevIrActiveRL[k] * fadeOut + mRevIrTargetRL[k] * fadeIn;
                    mRevIrBlendRR[k] = mRevIrActiveRR[k] * fadeOut + mRevIrTargetRR[k] * fadeIn;
                }
            }
            outL = dot128(histPtrL, mRevIrBlendLL.data()) + dot128(histPtrR, mRevIrBlendRL.data());
            outR = dot128(histPtrL, mRevIrBlendLR.data()) + dot128(histPtrR, mRevIrBlendRR.data());
            mCrossfadeFramesLeft--;
            if (mCrossfadeFramesLeft == 0) {
                mRevIrActiveLL = mRevIrTargetLL;
                mRevIrActiveLR = mRevIrTargetLR;
                mRevIrActiveRL = mRevIrTargetRL;
                mRevIrActiveRR = mRevIrTargetRR;
            }
        } else {
            outL = dot128(histPtrL, mRevIrTargetLL.data()) + dot128(histPtrR, mRevIrTargetRL.data());
            outR = dot128(histPtrL, mRevIrTargetLR.data()) + dot128(histPtrR, mRevIrTargetRR.data());
        }

        // Distance + rear pinna + smooth below-head torso acoustic shadowing
        float combinedAlpha = std::clamp(baseAlpha * (1.0f - downFactor * maxTorsoShadow), 0.22f, 1.0f);
        mLowpassStateL = combinedAlpha * outL + (1.0f - combinedAlpha) * mLowpassStateL;
        mLowpassStateR = combinedAlpha * outR + (1.0f - combinedAlpha) * mLowpassStateR;
        outL = mLowpassStateL;
        outR = mLowpassStateR;

        // Click-free parallel fixed-pole elevation shelving + crisp MIT KEMAR pinna voicing
        float hiL = mOverheadBandL.process(outL);
        float hiR = mOverheadBandR.process(outR);
        float loL = mChestBandL.process(outL);
        float loR = mChestBandR.process(outR);
        float pinL = mPinnaBandL.process(outL);
        float pinR = mPinnaBandR.process(outR);
        float pinnaAdd = 0.20f * mSmoothedKemarChar;
        outL += hiL * overheadAdd + loL * chestAdd + pinL * pinnaAdd;
        outR += hiR * overheadAdd + loR * chestAdd + pinR * pinnaAdd;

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

        // Protect output headroom so elevation & pinna boosts never clip loud mastered tracks
        float elevHeadroom = 1.0f / (1.0f + 0.28f * overheadAdd + 0.22f * chestAdd + 0.35f * shoulderWet + 0.20f * pinnaAdd);
        float spatialL = outL * distGain * kWetGainBoost * elevHeadroom;
        float spatialR = outR * distGain * kWetGainBoost * elevHeadroom;

        // 4-tap decorrelated early-reflection room externalizer (Dry / Studio / Hall)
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

        mRoomLpL = roomLpAlpha * reflL + (1.0f - roomLpAlpha) * mRoomLpL;
        mRoomLpR = roomLpAlpha * reflR + (1.0f - roomLpAlpha) * mRoomLpR;

        // Neumann KU100 carries a slightly warmer studio room bloom; MIT KEMAR stays tighter & more focused
        const float datasetRoomFactor = 1.06f - 0.22f * mSmoothedKemarChar;
        const float roomMix = mSmoothedRoomWet * distRoomScale * datasetRoomFactor;
        const float roomHeadroom = 1.0f / (1.0f + 0.22f * roomMix);

        float wetL = (spatialL + (side * mSmoothedSideMix) + (mRoomLpL * roomMix)) * roomHeadroom;
        float wetR = (spatialR - (side * mSmoothedSideMix) + (mRoomLpR * roomMix)) * roomHeadroom;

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
