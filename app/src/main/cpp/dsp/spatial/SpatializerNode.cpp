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
constexpr float kWetGainBoost = 1.38f;
constexpr float kStereoSideBlend = 0.22f;
constexpr float kRoomAmbienceWet = 0.14f;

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
} // namespace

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
}

void SpatializerNode::resetFilterStates() {
    mMonoHistory.fill(0.0f);
    mHistIdx = 0;
    mRoomDelayL.fill(0.0f);
    mRoomDelayR.fill(0.0f);
    mRoomDelayIdx = 0;
    mLowpassStateL = 0.0f;
    mLowpassStateR = 0.0f;
    mRoomLpL = 0.0f;
    mRoomLpR = 0.0f;
    mCrossfadeFramesLeft = 0;
}

void SpatializerNode::prepareBuffers(int maxBlockSize, int sampleRate) {
    (void)maxBlockSize;
    mSampleRate = (sampleRate > 0) ? sampleRate : 48000;
    resetFilterStates();

    mCrossfadeFramesTotal = std::max(1, static_cast<int>(mSampleRate * (kCrossfadeTimeMs / 1000.0f)));
    mBypassCrossfadeFramesTotal = std::max(1, static_cast<int>(mSampleRate * (kBypassCrossfadeTimeMs / 1000.0f)));
    mLastAzimuth = -1000.0f;
    mLastElevation = -1000.0f;

    mHrtfLoaded.store(true, std::memory_order_release);
}

#ifdef __ANDROID__
bool SpatializerNode::init(AAssetManager* assetManager, int maxBlockSize, int sampleRate,
                           const char* assetPath) {
    if (!mHrtfDb.loadFromAsset(assetManager, assetPath)) {
        LOGE("Failed to load HRTF database from assets: %s", assetPath);
        return false;
    }
    LOGI("Loaded HRTF database from assets: %s", assetPath);
    prepareBuffers(maxBlockSize, sampleRate);
    return true;
}
#endif

bool SpatializerNode::initFromFile(const char* path, int maxBlockSize, int sampleRate) {
    if (!mHrtfDb.loadFromFile(path)) {
        return false;
    }
    prepareBuffers(maxBlockSize, sampleRate);
    return true;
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
        mLastAzimuth = -1000.0f;
        mLastElevation = -1000.0f;
    }
    mCrossfadeFramesTotal = std::max(1, static_cast<int>(mSampleRate * (kCrossfadeTimeMs / 1000.0f)));
    mBypassCrossfadeFramesTotal = std::max(1, static_cast<int>(mSampleRate * (kBypassCrossfadeTimeMs / 1000.0f)));
}

float SpatializerNode::getDistanceGain(float distance) const {
    // 1.8 m default orbit radius sits at unity (1.0f); close-in gives gentle +1.5 dB warmth;
    // far edge (3.0 m) drops naturally without disappearing.
    if (distance <= 1.8f) {
        float closeness = std::clamp((1.8f - distance) / 1.8f, 0.0f, 1.0f);
        return 1.0f + 0.18f * closeness;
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
    } else if (!active && mWasActive) {
        mBypassCrossfadeFramesLeft = mBypassCrossfadeFramesTotal;
    }
    mWasActive = active;

    SphericalCoord target = cartesianToSpherical(
        mPosX.load(std::memory_order_relaxed),
        mPosY.load(std::memory_order_relaxed),
        mPosZ.load(std::memory_order_relaxed)
    );

    float dAzim = std::abs(target.azimuthDeg - mLastAzimuth);
    if (dAzim > 180.0f) dAzim = 360.0f - dAzim;
    float dElev = std::abs(target.elevationDeg - mLastElevation);

    if (active && (dAzim > kAngleThresholdDeg || dElev > kAngleThresholdDeg)) {
        bool firstInit = (mLastAzimuth < -500.0f);
        mLastAzimuth = target.azimuthDeg;
        mLastElevation = target.elevationDeg;

        mHrtfDb.getInterpolatedHrir(target.azimuthDeg, target.elevationDeg,
                                    mTempLeftIr.data(), mTempRightIr.data(),
                                    kIrLength, mSampleRate);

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
            // Bake any mid-flight crossfade seamlessly into Active before setting new Target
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

    float distGain = getDistanceGain(target.distance);
    float alpha = getDistanceLowpassAlpha(target.distance);

    // Subtle pinna warmth for rear sources without muting high-end clarity
    float rearFactor = 0.0f;
    if (target.azimuthDeg > 90.0f && target.azimuthDeg < 270.0f) {
        rearFactor = 1.0f - std::abs(target.azimuthDeg - 180.0f) / 90.0f;
    }
    float combinedAlpha = std::clamp(alpha * (1.0f - rearFactor * 0.28f), 0.25f, 1.0f);

    // Room early-reflection tap offsets (~11.5 ms and ~17.2 ms scaled by sample rate)
    const int delayTapL = std::clamp(static_cast<int>(mSampleRate * 0.0115f), 64, kRoomDelaySize - 1);
    const int delayTapR = std::clamp(static_cast<int>(mSampleRate * 0.0172f), 64, kRoomDelaySize - 1);
    const float distRoomMix = kRoomAmbienceWet * (0.65f + 0.35f * std::clamp(target.distance / 3.0f, 0.0f, 1.0f));
    const float sideScale = kStereoSideBlend * std::clamp(1.1f - target.distance * 0.12f, 0.5f, 1.0f);

    for (int32_t i = 0; i < numFrames; ++i) {
        float dryL = buffer[i * 2];
        float dryR = buffer[i * 2 + 1];
        float mid = (dryL + dryR) * 0.5f;
        float side = (dryL - dryR) * 0.5f;

        // Push mono mid sample into doubled linear history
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

        // Distance + subtle rear pinna filter
        if (combinedAlpha < 0.995f) {
            mLowpassStateL = combinedAlpha * outL + (1.0f - combinedAlpha) * mLowpassStateL;
            mLowpassStateR = combinedAlpha * outR + (1.0f - combinedAlpha) * mLowpassStateR;
            outL = mLowpassStateL;
            outR = mLowpassStateR;
        }

        // Clean level matching without tanh saturation crushing ILD contrast
        float spatialL = outL * distGain * kWetGainBoost;
        float spatialR = outR * distGain * kWetGainBoost;

        // Cross-ear early reflection ambience for out-of-head acoustic stage
        mRoomDelayL[mRoomDelayIdx] = spatialL;
        mRoomDelayR[mRoomDelayIdx] = spatialR;
        float reflL = mRoomDelayR[(mRoomDelayIdx - delayTapL) & (kRoomDelaySize - 1)];
        float reflR = mRoomDelayL[(mRoomDelayIdx - delayTapR) & (kRoomDelaySize - 1)];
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
