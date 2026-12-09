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
constexpr float kCrossfadeTimeMs = 40.0f;
constexpr float kBypassCrossfadeTimeMs = 60.0f;
constexpr float kAngleThresholdDeg = 3.0f;
constexpr float kWetGainBoost = 3.5f;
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
    mPendingLeftIr.assign(kIrLength, 0.0f);
    mPendingRightIr.assign(kIrLength, 0.0f);
    mPendingLeftIr[0] = 1.0f;
    mPendingRightIr[0] = 1.0f;
}

void SpatializerNode::prepareBuffers(int maxBlockSize, int sampleRate) {
    mSampleRate = sampleRate;

    mConvolverL1.configure(maxBlockSize, kIrLength);
    mConvolverR1.configure(maxBlockSize, kIrLength);
    mConvolverL2.configure(maxBlockSize, kIrLength);
    mConvolverR2.configure(maxBlockSize, kIrLength);

    mConvolverL1.setImpulseResponse(mPendingLeftIr.data(), kIrLength);
    mConvolverR1.setImpulseResponse(mPendingRightIr.data(), kIrLength);

    mMonoInput.assign(static_cast<size_t>(maxBlockSize), 0.0f);
    mLeftOut1.assign(static_cast<size_t>(maxBlockSize), 0.0f);
    mRightOut1.assign(static_cast<size_t>(maxBlockSize), 0.0f);
    mLeftOut2.assign(static_cast<size_t>(maxBlockSize), 0.0f);
    mRightOut2.assign(static_cast<size_t>(maxBlockSize), 0.0f);
    mDryBuffer.assign(static_cast<size_t>(maxBlockSize) * 2, 0.0f);

    mCrossfadeFramesTotal = static_cast<int>(mSampleRate * (kCrossfadeTimeMs / 1000.0f));
    mBypassCrossfadeFramesTotal = static_cast<int>(mSampleRate * (kBypassCrossfadeTimeMs / 1000.0f));
    mCrossfadeFramesLeft = 0;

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
    mSampleRate = sampleRate;
    mCrossfadeFramesTotal = static_cast<int>(mSampleRate * (kCrossfadeTimeMs / 1000.0f));
    mBypassCrossfadeFramesTotal = static_cast<int>(mSampleRate * (kBypassCrossfadeTimeMs / 1000.0f));
}

float SpatializerNode::getDistanceGain(float distance) const {
    if (distance <= 1.5f) return 1.0f;
    float gain = 1.5f / std::max(1.5f, distance);
    return std::max(gain, 0.15f);
}

float SpatializerNode::getDistanceLowpassAlpha(float distance) const {
    if (distance <= 2.0f) return 1.0f;
    float alpha = 1.0f / (1.0f + 0.05f * (std::max(2.0f, distance) - 2.0f));
    return std::clamp(alpha, 0.15f, 1.0f);
}

void SpatializerNode::process(float* buffer, int32_t numFrames, int32_t numChannels) {
    bool active = mSpatializerEnabled.load(std::memory_order_relaxed)
               && mHrtfLoaded.load(std::memory_order_acquire)
               && numChannels == 2;

    if (!active && mBypassCrossfadeFramesLeft <= 0 && !mWasActive) {
        return;
    }

    if (active && !mWasActive) {
        mBypassCrossfadeFramesLeft = mBypassCrossfadeFramesTotal;
        mLastAzimuth = -1000.0f;
        mLastElevation = -1000.0f;
    } else if (!active && mWasActive) {
        mBypassCrossfadeFramesLeft = mBypassCrossfadeFramesTotal;
    }

    if (numFrames <= 0 || numFrames > static_cast<int32_t>(mMonoInput.size()) ||
        numFrames * 2 > static_cast<int32_t>(mDryBuffer.size())) {
        return;
    }
    mWasActive = active;

    int32_t totalSamples = numFrames * 2;
    for (int32_t i = 0; i < totalSamples; ++i) {
        mDryBuffer[i] = buffer[i];
    }

    SphericalCoord target = cartesianToSpherical(
        mPosX.load(std::memory_order_relaxed),
        mPosY.load(std::memory_order_relaxed),
        mPosZ.load(std::memory_order_relaxed)
    );

    for (int32_t i = 0; i < numFrames; ++i) {
        mMonoInput[i] = (buffer[i * 2] + buffer[i * 2 + 1]) * 0.5f;
    }

    float dAzim = std::abs(target.azimuthDeg - mLastAzimuth);
    if (dAzim > 180.0f) dAzim = 360.0f - dAzim;
    float dElev = std::abs(target.elevationDeg - mLastElevation);

    if (dAzim > kAngleThresholdDeg || dElev > kAngleThresholdDeg) {
        mLastAzimuth = target.azimuthDeg;
        mLastElevation = target.elevationDeg;

        mHrtfDb.getInterpolatedHrir(target.azimuthDeg, target.elevationDeg,
                                    mPendingLeftIr.data(), mPendingRightIr.data(), kIrLength);

        mUseSet1 = !mUseSet1;
        if (mUseSet1) {
            mConvolverL1.setImpulseResponse(mPendingLeftIr.data(), kIrLength);
            mConvolverR1.setImpulseResponse(mPendingRightIr.data(), kIrLength);
        } else {
            mConvolverL2.setImpulseResponse(mPendingLeftIr.data(), kIrLength);
            mConvolverR2.setImpulseResponse(mPendingRightIr.data(), kIrLength);
        }
        mCrossfadeFramesLeft = mCrossfadeFramesTotal;
    }

    float* leftOutActive = mUseSet1 ? mLeftOut1.data() : mLeftOut2.data();
    float* rightOutActive = mUseSet1 ? mRightOut1.data() : mRightOut2.data();

    if (mUseSet1) {
        mConvolverL1.process(mMonoInput.data(), leftOutActive, numFrames);
        mConvolverR1.process(mMonoInput.data(), rightOutActive, numFrames);
    } else {
        mConvolverL2.process(mMonoInput.data(), leftOutActive, numFrames);
        mConvolverR2.process(mMonoInput.data(), rightOutActive, numFrames);
    }

    if (mCrossfadeFramesLeft > 0) {
        float* leftOutFading = mUseSet1 ? mLeftOut2.data() : mLeftOut1.data();
        float* rightOutFading = mUseSet1 ? mRightOut2.data() : mRightOut1.data();

        if (mUseSet1) {
            mConvolverL2.process(mMonoInput.data(), leftOutFading, numFrames);
            mConvolverR2.process(mMonoInput.data(), rightOutFading, numFrames);
        } else {
            mConvolverL1.process(mMonoInput.data(), leftOutFading, numFrames);
            mConvolverR1.process(mMonoInput.data(), rightOutFading, numFrames);
        }

        for (int32_t i = 0; i < numFrames; ++i) {
            if (mCrossfadeFramesLeft > 0) {
                float t = 1.0f - static_cast<float>(mCrossfadeFramesLeft) /
                          static_cast<float>(std::max(1, mCrossfadeFramesTotal));
                float fadeIn = std::sin(t * static_cast<float>(M_PI) * 0.5f);
                float fadeOut = std::cos(t * static_cast<float>(M_PI) * 0.5f);
                leftOutActive[i] = leftOutFading[i] * fadeOut + leftOutActive[i] * fadeIn;
                rightOutActive[i] = rightOutFading[i] * fadeOut + rightOutActive[i] * fadeIn;
                mCrossfadeFramesLeft--;
            }
        }
    }

    float distGain = getDistanceGain(target.distance);
    float alpha = getDistanceLowpassAlpha(target.distance);

    // Pinna shadow attenuation for rear sources (enhances front/back localization)
    float rearFactor = 0.0f;
    if (target.azimuthDeg > 90.0f && target.azimuthDeg < 270.0f) {
        rearFactor = 1.0f - std::abs(target.azimuthDeg - 180.0f) / 90.0f;
    }
    float combinedAlpha = alpha * (1.0f - rearFactor * 0.65f);

    for (int32_t i = 0; i < numFrames; ++i) {
        if (combinedAlpha < 0.999f) {
            mLowpassStateL = combinedAlpha * leftOutActive[i] + (1.0f - combinedAlpha) * mLowpassStateL;
            mLowpassStateR = combinedAlpha * rightOutActive[i] + (1.0f - combinedAlpha) * mLowpassStateR;
            leftOutActive[i] = mLowpassStateL;
            rightOutActive[i] = mLowpassStateR;
        }
        leftOutActive[i] *= distGain * kWetGainBoost;
        rightOutActive[i] *= distGain * kWetGainBoost;
    }

    for (int32_t i = 0; i < numFrames; ++i) {
        buffer[i * 2] = std::tanh(leftOutActive[i]);
        buffer[i * 2 + 1] = std::tanh(rightOutActive[i]);
    }

    if (mBypassCrossfadeFramesLeft > 0) {
        for (int32_t i = 0; i < numFrames; ++i) {
            if (mBypassCrossfadeFramesLeft > 0) {
                float t = 1.0f - static_cast<float>(mBypassCrossfadeFramesLeft) /
                          static_cast<float>(std::max(1, mBypassCrossfadeFramesTotal));
                float wetGain = active
                    ? std::sin(t * static_cast<float>(M_PI) * 0.5f)
                    : std::cos(t * static_cast<float>(M_PI) * 0.5f);
                float dryGain = active
                    ? std::cos(t * static_cast<float>(M_PI) * 0.5f)
                    : std::sin(t * static_cast<float>(M_PI) * 0.5f);
                buffer[i * 2] = buffer[i * 2] * wetGain + mDryBuffer[i * 2] * dryGain;
                buffer[i * 2 + 1] = buffer[i * 2 + 1] * wetGain + mDryBuffer[i * 2 + 1] * dryGain;
                mBypassCrossfadeFramesLeft--;
            } else if (!active) {
                buffer[i * 2] = mDryBuffer[i * 2];
                buffer[i * 2 + 1] = mDryBuffer[i * 2 + 1];
            }
        }
    }
}

} // namespace arbiter
