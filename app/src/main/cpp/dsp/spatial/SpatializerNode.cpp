// Copyright (c) 2026 SniperOfTDM. All rights reserved.
// See LICENSE at the repository root.

#include "SpatializerNode.h"
#include "../../export/PartitionedFftConvolver.h"
#include <algorithm>
#include <chrono>
#include <cmath>
#include <cstring>
#include <thread>
#if defined(__aarch64__) || defined(__ARM_NEON)
#include <arm_neon.h>
#endif
#ifdef __ANDROID__
#include <time.h>
#endif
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
// Deliberate DSP thresholds — DO NOT alter casually; rationale & pinning CTests are documented
// in docs/adr/0001-dsp-thresholds.md (verified by dsp_unit_tests & test_determinism_hash):
constexpr float kBypassCrossfadeTimeMs = 50.0f; // Click-free Stereo<->HRTF fade (pinned: testRapidSpatialToggle50x)
constexpr float kAngleThresholdDeg = 0.85f;     // Below ~1 deg MAA; avoids gyro-noise worker churn (pinned: test_hrtf_continuity)
constexpr float kWetGainBoost = 1.24f;          // +1.87 dB DF-EQ loudness match vs stereo bypass (pinned: testSpatializerCrossfades)
constexpr float kStereoSideBlend = 0.24f;       // Preserves side width without ITD smear (pinned: testDualSourceStereoSeparation)

inline float wrap360(float deg) {
    float r = std::fmod(deg, 360.0f);
    return (r < 0.0f) ? (r + 360.0f) : r;
}

inline float dot128(const float* __restrict a, const float* __restrict b) {
#if defined(__aarch64__)
    float32x4_t acc0 = vdupq_n_f32(0.0f);
    float32x4_t acc1 = vdupq_n_f32(0.0f);
    float32x4_t acc2 = vdupq_n_f32(0.0f);
    float32x4_t acc3 = vdupq_n_f32(0.0f);
    for (int k = 0; k < 128; k += 16) {
        acc0 = vfmaq_f32(acc0, vld1q_f32(a + k),      vld1q_f32(b + k));
        acc1 = vfmaq_f32(acc1, vld1q_f32(a + k + 4),  vld1q_f32(b + k + 4));
        acc2 = vfmaq_f32(acc2, vld1q_f32(a + k + 8),  vld1q_f32(b + k + 8));
        acc3 = vfmaq_f32(acc3, vld1q_f32(a + k + 12), vld1q_f32(b + k + 12));
    }
    return vaddvq_f32(vaddq_f32(vaddq_f32(acc0, acc1), vaddq_f32(acc2, acc3)));
#elif defined(__ARM_NEON)
    float32x4_t acc0 = vdupq_n_f32(0.0f);
    float32x4_t acc1 = vdupq_n_f32(0.0f);
    float32x4_t acc2 = vdupq_n_f32(0.0f);
    float32x4_t acc3 = vdupq_n_f32(0.0f);
    for (int k = 0; k < 128; k += 16) {
        acc0 = vmlaq_f32(acc0, vld1q_f32(a + k),      vld1q_f32(b + k));
        acc1 = vmlaq_f32(acc1, vld1q_f32(a + k + 4),  vld1q_f32(b + k + 4));
        acc2 = vmlaq_f32(acc2, vld1q_f32(a + k + 8),  vld1q_f32(b + k + 8));
        acc3 = vmlaq_f32(acc3, vld1q_f32(a + k + 12), vld1q_f32(b + k + 12));
    }
    float32x4_t sum4 = vaddq_f32(vaddq_f32(acc0, acc1), vaddq_f32(acc2, acc3));
    float32x2_t sum2 = vadd_f32(vget_low_f32(sum4), vget_high_f32(sum4));
    return vget_lane_f32(vpadd_f32(sum2, sum2), 0);
#else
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
#endif
}

inline float dot256(const float* __restrict a, const float* __restrict b) {
#if defined(__aarch64__)
    float32x4_t acc0 = vdupq_n_f32(0.0f);
    float32x4_t acc1 = vdupq_n_f32(0.0f);
    float32x4_t acc2 = vdupq_n_f32(0.0f);
    float32x4_t acc3 = vdupq_n_f32(0.0f);
    for (int k = 0; k < 256; k += 16) {
        acc0 = vfmaq_f32(acc0, vld1q_f32(a + k),      vld1q_f32(b + k));
        acc1 = vfmaq_f32(acc1, vld1q_f32(a + k + 4),  vld1q_f32(b + k + 4));
        acc2 = vfmaq_f32(acc2, vld1q_f32(a + k + 8),  vld1q_f32(b + k + 8));
        acc3 = vfmaq_f32(acc3, vld1q_f32(a + k + 12), vld1q_f32(b + k + 12));
    }
    return vaddvq_f32(vaddq_f32(vaddq_f32(acc0, acc1), vaddq_f32(acc2, acc3)));
#elif defined(__ARM_NEON)
    float32x4_t acc0 = vdupq_n_f32(0.0f);
    float32x4_t acc1 = vdupq_n_f32(0.0f);
    float32x4_t acc2 = vdupq_n_f32(0.0f);
    float32x4_t acc3 = vdupq_n_f32(0.0f);
    for (int k = 0; k < 256; k += 16) {
        acc0 = vmlaq_f32(acc0, vld1q_f32(a + k),      vld1q_f32(b + k));
        acc1 = vmlaq_f32(acc1, vld1q_f32(a + k + 4),  vld1q_f32(b + k + 4));
        acc2 = vmlaq_f32(acc2, vld1q_f32(a + k + 8),  vld1q_f32(b + k + 8));
        acc3 = vmlaq_f32(acc3, vld1q_f32(a + k + 12), vld1q_f32(b + k + 12));
    }
    float32x4_t sum4 = vaddq_f32(vaddq_f32(acc0, acc1), vaddq_f32(acc2, acc3));
    float32x2_t sum2 = vadd_f32(vget_low_f32(sum4), vget_high_f32(sum4));
    return vget_lane_f32(vpadd_f32(sum2, sum2), 0);
#else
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
#endif
}

inline float dotN(const float* __restrict a, const float* __restrict b, int len) {
    int k = 0;
    float total = 0.0f;
#if defined(__aarch64__)
    float32x4_t acc0 = vdupq_n_f32(0.0f);
    float32x4_t acc1 = vdupq_n_f32(0.0f);
    for (; k + 7 < len; k += 8) {
        acc0 = vfmaq_f32(acc0, vld1q_f32(a + k),     vld1q_f32(b + k));
        acc1 = vfmaq_f32(acc1, vld1q_f32(a + k + 4), vld1q_f32(b + k + 4));
    }
    total = vaddvq_f32(vaddq_f32(acc0, acc1));
#elif defined(__ARM_NEON)
    float32x4_t acc0 = vdupq_n_f32(0.0f);
    float32x4_t acc1 = vdupq_n_f32(0.0f);
    for (; k + 7 < len; k += 8) {
        acc0 = vmlaq_f32(acc0, vld1q_f32(a + k),     vld1q_f32(b + k));
        acc1 = vmlaq_f32(acc1, vld1q_f32(a + k + 4), vld1q_f32(b + k + 4));
    }
    float32x4_t sum4 = vaddq_f32(acc0, acc1);
    float32x2_t sum2 = vadd_f32(vget_low_f32(sum4), vget_high_f32(sum4));
    total = vget_lane_f32(vpadd_f32(sum2, sum2), 0);
#else
    float sum0 = 0.0f;
    float sum1 = 0.0f;
    float sum2 = 0.0f;
    float sum3 = 0.0f;
    for (; k + 3 < len; k += 4) {
        sum0 += a[k]     * b[k];
        sum1 += a[k + 1] * b[k + 1];
        sum2 += a[k + 2] * b[k + 2];
        sum3 += a[k + 3] * b[k + 3];
    }
    total = (sum0 + sum1) + (sum2 + sum3);
#endif
    for (; k < len; ++k) {
        total += a[k] * b[k];
    }
    return total;
}

inline float convolveIr(const float* __restrict histEnd, const float* __restrict revIr, int maxLen, int taps) {
    if (taps <= 128) {
        const int off = maxLen - 128;
        return dot128(histEnd + off, revIr + off);
    }
    if (taps <= 256) {
        const int off = maxLen - 256;
        return dot256(histEnd + off, revIr + off);
    }
    const int clamped = std::min(taps, maxLen);
    const int off = maxLen - clamped;
    return dotN(histEnd + off, revIr + off, clamped);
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

void FixedHighpass::configure(float cutoffHz, float sampleRate) {
    float sr = std::max(8000.0f, sampleRate);
    float fc = std::clamp(cutoffHz, 20.0f, sr * 0.42f);
    float w0 = 2.0f * static_cast<float>(M_PI) * (fc / sr);
    float sinW = std::sin(w0);
    float cosW = std::cos(w0);
    // 2nd-order Butterworth Q = 1 / sqrt(2)
    float alpha = sinW / 1.41421356f;
    float invA0 = 1.0f / (1.0f + alpha);

    b0 = ((1.0f + cosW) * 0.5f) * invA0;
    b1 = -(1.0f + cosW) * invA0;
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
    float horiz = std::sqrt(x * x + z * z);
    float elevation = (distance > 1e-6f)
        ? std::atan2(y, horiz) * (180.0f / static_cast<float>(M_PI))
        : 0.0f;
    return {azimuth, elevation, distance};
}

struct SpatializerNode::OfflineFftState {
    PartitionedFftConvolver convolver;
    PartitionedFftConvolver::KernelSpectra currSpec;
    PartitionedFftConvolver::KernelSpectra prevSpec;
    bool currSpecDirty = true;
    bool prevSpecDirty = true;

    void reset() {
        convolver.reset();
        currSpec.valid = false;
        prevSpec.valid = false;
        currSpecDirty = true;
        prevSpecDirty = true;
    }
};

SpatializerNode::SpatializerNode() {
    mRoomEngine = std::make_unique<RoomEngine>();
    mPrevRevLL[kMaxIrLength - 1] = 1.0f;
    mPrevRevRR[kMaxIrLength - 1] = 1.0f;
    mAudioWorkerSlotIdx = mHrirWorker.getInitialAudioSlotIndex();
    mActiveSlotPtr = mHrirWorker.getSlot(mAudioWorkerSlotIdx);
    initFadeRamps();
    rebuildDistanceRolloffLut(1.0f);
    configureElevationFilters(48000);
}

SpatializerNode::~SpatializerNode() {
    mHrirWorker.stop();
}

void SpatializerNode::initFadeRamps() {
    // Precompute Hann / raised-cosine fade ramps once at init (zero sin/cos on audio thread)
    for (int i = 0; i < kMicroFadeLen; ++i) {
        float t = static_cast<float>(i + 1) / static_cast<float>(kMicroFadeLen);
        mMicroFadeRamp[i] = 0.5f - 0.5f * std::cos(t * static_cast<float>(M_PI));
    }
    for (int i = 0; i < kLongFadeLen; ++i) {
        float t = static_cast<float>(i + 1) / static_cast<float>(kLongFadeLen);
        mLongFadeRamp[i] = 0.5f - 0.5f * std::cos(t * static_cast<float>(M_PI));
    }
    for (int i = 0; i < kDatasetFadeLen; ++i) {
        float t = static_cast<float>(i + 1) / static_cast<float>(kDatasetFadeLen);
        float s = std::sin(t * static_cast<float>(M_PI) * 0.5f);
        mDatasetFadeRamp[i] = s * s; // squared-sine / raised-cosine 24 ms ramp
    }
    for (int i = 0; i < kDatasetLongFadeLen; ++i) {
        float t = static_cast<float>(i + 1) / static_cast<float>(kDatasetLongFadeLen);
        float s = std::sin(t * static_cast<float>(M_PI) * 0.5f);
        mDatasetLongFadeRamp[i] = s * s; // 120 ms A/B pack crossfade ramp
    }
    for (int i = 0; i < kBypassLutLen; ++i) {
        float t = static_cast<float>(i) / static_cast<float>(kBypassLutLen - 1);
        float angle = t * (static_cast<float>(M_PI) * 0.5f);
        mBypassSinLut[i] = std::sin(angle);
        mBypassCosLut[i] = std::cos(angle);
    }
}

void SpatializerNode::renderInitialSlotOffAudioThread(bool isDatasetSwap) {
    HrirRenderWorker::TargetParams p;
    const float px = mPosX.load(std::memory_order_relaxed);
    const float py = mPosY.load(std::memory_order_relaxed);
    const float pz = mPosZ.load(std::memory_order_relaxed);
    SphericalCoord sph = cartesianToSpherical(px, py, pz);
    p.azimuthDeg = sph.azimuthDeg;
    p.elevationDeg = sph.elevationDeg;
    p.pinnaScale = mPinnaScale.load(std::memory_order_relaxed);
    p.spreadDeg = mStereoSpreadDeg.load(std::memory_order_relaxed);
    p.sampleRate = mSampleRate;
    p.datasetSlot = mActiveSlot.load(std::memory_order_acquire);
    p.datasetGen = mDatasetGeneration.load(std::memory_order_acquire);
    p.isDatasetSwap = isDatasetSwap ? 1 : 0;
    p.updateHrir = 1;
    p.updateRoom = 1;
    p.hrirRepMode = static_cast<uint8_t>(mHrirRepMode.load(std::memory_order_relaxed));
    p.hrtfInterpMode = static_cast<uint8_t>(mHrtfInterpMode.load(std::memory_order_relaxed));
    p.nearFieldEnabled = mNearFieldEnabled.load(std::memory_order_relaxed) ? 1 : 0;
    p.pinnaNotchEnabled = mPinnaNotchEnabled.load(std::memory_order_relaxed) ? 1 : 0;
    p.elevationEqEnabled = mElevationEqEnabled.load(std::memory_order_relaxed) ? 1 : 0;
    p.frontBackEqEnabled = mFrontBackEqEnabled.load(std::memory_order_relaxed) ? 1 : 0;
    p.sourceDistanceM = sph.distance;
    p.srcX = px;
    p.srcY = py;
    p.srcZ = pz;
    p.roomParams = getRoomParams();
    mHrirWorker.renderImmediateOffAudioThread(p);
    // Sync active IR length immediately for callers that inspect getActiveIrLength() right after configure()
    if (p.datasetSlot >= 0 && p.datasetSlot < kNumSlots && mSlotLoaded[p.datasetSlot].load(std::memory_order_acquire)) {
        std::lock_guard<std::mutex> lock(mExtLoadMutex);
        const int dbIrLen = std::clamp(static_cast<int>(mHrtfDbs[p.datasetSlot].getIrLength()), 32, kMaxIrLength);
        const double dbSr = static_cast<double>(std::max<uint32_t>(8000, mHrtfDbs[p.datasetSlot].getSampleRate()));
        int outTaps = static_cast<int>(std::ceil(static_cast<double>(dbIrLen) * (static_cast<double>(std::max(8000, p.sampleRate)) / dbSr) / static_cast<double>(std::clamp(p.pinnaScale, 0.80f, 1.25f))));
        outTaps = std::clamp(outTaps, 32, kMaxIrLength);
        mActiveIrLength.store(outTaps, std::memory_order_relaxed);
    }
}

void SpatializerNode::notifyRoomParamsChanged() {
    mRoomParamGen.fetch_add(1, std::memory_order_acq_rel);
    if (!mAudioProcessActive.load(std::memory_order_acquire) && mRoomEngine) {
        const float px = mPosX.load(std::memory_order_relaxed);
        const float py = mPosY.load(std::memory_order_relaxed);
        const float pz = mPosZ.load(std::memory_order_relaxed);
        RoomParams rp = getRoomParams();
        if (rp.earlyReflectionHrtf && mHrtfLoaded.load(std::memory_order_acquire)) {
            int slot = mActiveSlot.load(std::memory_order_acquire);
            if (slot >= 0 && slot < kNumSlots && mSlotLoaded[slot].load(std::memory_order_acquire)) {
                std::lock_guard<std::mutex> lock(mExtLoadMutex);
                mRoomEngine->recomputeAndPublishOffAudioThread(rp, px, py, pz, mSampleRate, &mHrtfDbs[slot]);
                return;
            }
        }
        mRoomEngine->recomputeAndPublishOffAudioThread(rp, px, py, pz, mSampleRate, nullptr);
    } else {
        mHrirWorker.wakeOffAudioThread();
    }
}

void SpatializerNode::configureElevationFilters(int sampleRate) {
    float sr = static_cast<float>(std::max(8000, sampleRate));
    mOverheadBandL.configure(8000.0f, 1.15f, sr);
    mOverheadBandR.configure(8000.0f, 1.15f, sr);
    mChestBandL.configure(260.0f, 0.90f, sr);
    mChestBandR.configure(260.0f, 0.90f, sr);
    mPinnaBandL.configure(4800.0f, 1.05f, sr);
    mPinnaBandR.configure(4800.0f, 1.05f, sr);
    mSubXoL.configure(90.0f, sr);
    mSubXoR.configure(90.0f, sr);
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
    mSubXoL.reset();
    mSubXoR.reset();
    mNearFieldStateL.reset();
    mNearFieldStateR.reset();
    mPinnaNotchStateL.reset();
    mPinnaNotchStateR.reset();
    mElevEqStateL.reset();
    mElevEqStateR.reset();
    mFrontBackEqStateL.reset();
    mFrontBackEqStateR.reset();
    mLowpassStateL = 0.0f;
    mLowpassStateR = 0.0f;
    mRoomLpL = 0.0f;
    mRoomLpR = 0.0f;
    mShoulderLpL = 0.0f;
    mShoulderLpR = 0.0f;
    if (mRoomEngine) {
        mRoomEngine->reset();
    }
    if (mOfflineFft) {
        mOfflineFft->reset();
    }
    mFadeActive = false;
    mFadePos = 0;
}

void SpatializerNode::prepareBuffers(int maxBlockSize, int sampleRate) {
    (void)maxBlockSize;
    mSampleRate = (sampleRate > 0) ? sampleRate : 48000;
    configureElevationFilters(mSampleRate);
    mSmoothedShoulderTap = std::clamp(static_cast<float>(mSampleRate) * 0.00085f, 8.0f, static_cast<float>(kShoulderDelaySize - 4));
    resetFilterStates();

    mBypassCrossfadeFramesTotal = std::max(1, static_cast<int>(static_cast<float>(mSampleRate) * (kBypassCrossfadeTimeMs / 1000.0f)));
    mLastAzimuth = -1000.0f;
    mLastElevation = -1000.0f;
    mLastSlot = -1;
    mHrirsInitialized = false;
    mForceHrirRefresh.store(true, std::memory_order_release);

    mHrirWorker.start(mHrtfDbs, mSlotLoaded, kNumSlots, &mExtLoadMutex, mRoomEngine.get());
    if (mRoomEngine) {
        mRoomEngine->configure(mSampleRate);
    }
    renderInitialSlotOffAudioThread(false);

    mHrtfLoaded.store(true, std::memory_order_release);
}

SpatializerNode::HrtfDatasetKind SpatializerNode::classifyDataset(int slotIndex, const HrtfDatabase& db) {
    const uint32_t taps = db.getIrLength();
    const size_t dirs = db.getDirectionCount();
    if (dirs < 32) {
        return HrtfDatasetKind::Synthetic;
    }
    if (slotIndex == 0 && taps <= 128) {
        return HrtfDatasetKind::Kemar128;
    }
    if (taps >= 200) {
        return HrtfDatasetKind::Measured256;
    }
    return HrtfDatasetKind::ExternalMeasured128;
}

SpatializerNode::HrtfDatasetKind SpatializerNode::getActiveDatasetKind() const {
    int slot = mActiveSlot.load(std::memory_order_acquire);
    if (slot < 0 || slot >= kNumSlots) slot = 0;
    return static_cast<HrtfDatasetKind>(mSlotDatasetKind[slot].load(std::memory_order_relaxed));
}

#ifdef __ANDROID__
bool SpatializerNode::init(AAssetManager* assetManager, int maxBlockSize, int sampleRate,
                           const char* assetPath, const char* secondaryAssetPath) {
    bool ok0 = false;
    {
        std::lock_guard<std::mutex> lock(mExtLoadMutex);
        if (mHrtfLoaded.load(std::memory_order_acquire) && mSlotLoaded[0].load(std::memory_order_acquire)) {
            return true;
        }
        ok0 = mHrtfDbs[0].loadFromAsset(assetManager, assetPath);
        if (ok0) {
            mSlotDatasetKind[0].store(static_cast<int>(classifyDataset(0, mHrtfDbs[0])), std::memory_order_relaxed);
        }
        mSlotLoaded[0].store(ok0, std::memory_order_release);
        if (ok0) {
            LOGI("Loaded built-in HRTF database from assets: %s (%zu dirs, %u taps)",
                 assetPath, mHrtfDbs[0].getDirectionCount(), mHrtfDbs[0].getIrLength());
        } else {
            LOGE("Failed to load built-in HRTF database from assets: %s", assetPath);
        }
        if (secondaryAssetPath) {
            bool ok1 = mHrtfDbs[1].loadFromAsset(assetManager, secondaryAssetPath);
            if (ok1) {
                mSlotDatasetKind[1].store(static_cast<int>(classifyDataset(1, mHrtfDbs[1])), std::memory_order_relaxed);
            }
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
    }
    prepareBuffers(maxBlockSize, sampleRate);
    return true;
}
#endif

bool SpatializerNode::initFromFile(const char* path, int maxBlockSize, int sampleRate) {
    {
        std::lock_guard<std::mutex> lock(mExtLoadMutex);
        bool ok = mHrtfDbs[0].loadFromFile(path);
        if (ok) {
            mSlotDatasetKind[0].store(static_cast<int>(classifyDataset(0, mHrtfDbs[0])), std::memory_order_relaxed);
        }
        mSlotLoaded[0].store(ok, std::memory_order_release);
        if (!ok) {
            return false;
        }
        mActiveSlot.store(0, std::memory_order_release);
    }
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

    int standby = 1;
    bool needsPrepare = false;
    {
        // Synchronizes ONLY with HrirRenderWorker — audio thread never touches mHrtfDbs or mExtLoadMutex
        std::lock_guard<std::mutex> lock(mExtLoadMutex);
        const int currentActive = mActiveSlot.load(std::memory_order_acquire);
        standby = (currentActive == 1) ? 2 : 1;

        mSlotLoaded[standby].store(false, std::memory_order_release);
        mHrtfDbs[standby] = std::move(candidate);
        mSlotDatasetKind[standby].store(static_cast<int>(classifyDataset(standby, mHrtfDbs[standby])), std::memory_order_relaxed);
        mSlotLoaded[standby].store(true, std::memory_order_release);
        mLastExtSlot.store(standby, std::memory_order_release);
        mActiveSlot.store(standby, std::memory_order_release);
        mDatasetGeneration.fetch_add(1, std::memory_order_acq_rel);
        needsPrepare = !mHrtfLoaded.load(std::memory_order_acquire);
        LOGI("Hot-swapped external HRTF slot %d: %s (%zu dirs, %u taps)",
             standby, path, mHrtfDbs[standby].getDirectionCount(), mHrtfDbs[standby].getIrLength());
    }

    if (needsPrepare) {
        prepareBuffers(2048, mSampleRate);
    } else {
        renderInitialSlotOffAudioThread(true);
    }
    return true;
}

void SpatializerNode::useBuiltInHrtf() {
    bool switched = false;
    {
        std::lock_guard<std::mutex> lock(mExtLoadMutex);
        if (mSlotLoaded[0].load(std::memory_order_acquire)) {
            mActiveSlot.store(0, std::memory_order_release);
            mDatasetGeneration.fetch_add(1, std::memory_order_acq_rel);
            switched = true;
        }
    }
    if (switched && mHrtfLoaded.load(std::memory_order_acquire)) {
        renderInitialSlotOffAudioThread(true);
    }
}

void SpatializerNode::setPosition(float x, float y, float z) {
    if (!std::isfinite(x) || !std::isfinite(y) || !std::isfinite(z)) return;
    mPosX.store(x, std::memory_order_relaxed);
    mPosY.store(y, std::memory_order_relaxed);
    mPosZ.store(z, std::memory_order_relaxed);
    if (mDopplerEnabled.load(std::memory_order_relaxed)) {
        const int64_t nowNs = std::chrono::duration_cast<std::chrono::nanoseconds>(
            std::chrono::steady_clock::now().time_since_epoch()).count();
        const float dtSec = (mLastPosUpdateNs > 0 && nowNs > mLastPosUpdateNs)
            ? static_cast<float>(nowNs - mLastPosUpdateNs) * 1e-9f
            : 0.0f;
        mLastPosUpdateNs = nowNs;
        mDopplerScale.store(mDopplerEngine.updateFromPosition(x, y, z, dtSec, true), std::memory_order_relaxed);
    } else {
        mDopplerScale.store(1.0f, std::memory_order_relaxed);
    }
    if (!mAudioProcessActive.load(std::memory_order_acquire) &&
        mHrtfLoaded.load(std::memory_order_acquire)) {
        renderInitialSlotOffAudioThread(false);
    } else {
        mHrirWorker.wakeOffAudioThread();
    }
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
    mHrirWorker.wakeOffAudioThread();
}

void SpatializerNode::setHrtfDataset(int datasetIndex) {
    if (datasetIndex <= 0) {
        useBuiltInHrtf();
    } else {
        bool switched = false;
        {
            std::lock_guard<std::mutex> lock(mExtLoadMutex);
            int ext = mLastExtSlot.load(std::memory_order_acquire);
            if (ext >= 1 && ext < kNumSlots && mSlotLoaded[ext].load(std::memory_order_acquire)) {
                mActiveSlot.store(ext, std::memory_order_release);
                mDatasetGeneration.fetch_add(1, std::memory_order_acq_rel);
                switched = true;
            }
        }
        if (switched && mHrtfLoaded.load(std::memory_order_acquire)) {
            renderInitialSlotOffAudioThread(true);
        }
    }
}

void SpatializerNode::setWideStereoEnabled(bool enabled) {
    setStereoSpreadDeg(enabled ? 30.0f : 0.0f);
}

void SpatializerNode::setStereoSpreadDeg(float spreadDeg) {
    if (!std::isfinite(spreadDeg)) return;
    mStereoSpreadDeg.store(std::clamp(spreadDeg, 0.0f, 60.0f), std::memory_order_relaxed);
    if (!mAudioProcessActive.load(std::memory_order_acquire) &&
        mHrtfLoaded.load(std::memory_order_acquire)) {
        renderInitialSlotOffAudioThread(false);
    } else {
        mHrirWorker.wakeOffAudioThread();
    }
}

void SpatializerNode::setRoomMode(int mode) {
    int clamped = std::clamp(mode, 0, 2);
    mRoomMode.store(clamped, std::memory_order_relaxed);
    if (clamped == 0) {
        mRoomSizeScale.store(0.85f, std::memory_order_relaxed);
        mRoomDampingAlpha.store(0.38f, std::memory_order_relaxed);
        mRoomRt60.store(0.35f, std::memory_order_relaxed);
        mRoomSizeMeters.store(3.0f, std::memory_order_relaxed);
        mRoomMixTimeMs.store(18.0f, std::memory_order_relaxed);
        mRoomDampLow.store(0.15f, std::memory_order_relaxed);
        mRoomDampMid.store(0.25f, std::memory_order_relaxed);
        mRoomDampHigh.store(0.35f, std::memory_order_relaxed);
        mRoomDryWet.store(0.0f, std::memory_order_relaxed);
        mRoomHfAir.store(0.0f, std::memory_order_relaxed);
    } else if (clamped == 1) {
        mRoomSizeScale.store(1.00f, std::memory_order_relaxed);
        mRoomDampingAlpha.store(0.34f, std::memory_order_relaxed);
        mRoomRt60.store(0.80f, std::memory_order_relaxed);
        mRoomSizeMeters.store(5.5f, std::memory_order_relaxed);
        mRoomMixTimeMs.store(30.0f, std::memory_order_relaxed);
        mRoomDampLow.store(0.10f, std::memory_order_relaxed);
        mRoomDampMid.store(0.15f, std::memory_order_relaxed);
        mRoomDampHigh.store(0.20f, std::memory_order_relaxed);
        mRoomDryWet.store(0.24f, std::memory_order_relaxed);
        mRoomHfAir.store(0.0f, std::memory_order_relaxed);
    } else {
        mRoomSizeScale.store(1.85f, std::memory_order_relaxed);
        mRoomDampingAlpha.store(0.26f, std::memory_order_relaxed);
        mRoomRt60.store(2.20f, std::memory_order_relaxed);
        mRoomSizeMeters.store(20.0f, std::memory_order_relaxed);
        mRoomMixTimeMs.store(65.0f, std::memory_order_relaxed);
        mRoomDampLow.store(0.08f, std::memory_order_relaxed);
        mRoomDampMid.store(0.12f, std::memory_order_relaxed);
        mRoomDampHigh.store(0.18f, std::memory_order_relaxed);
        mRoomDryWet.store(0.42f, std::memory_order_relaxed);
        mRoomHfAir.store(0.25f, std::memory_order_relaxed);
    }
    notifyRoomParamsChanged();
}

void SpatializerNode::setRoomSize(float sizeScale) {
    if (!std::isfinite(sizeScale)) return;
    float clamped = std::clamp(sizeScale, 0.50f, 2.20f);
    mRoomSizeScale.store(clamped, std::memory_order_relaxed);
    mRoomSizeMeters.store(std::clamp(clamped * 5.5f, 2.0f, 40.0f), std::memory_order_relaxed);
    notifyRoomParamsChanged();
}

void SpatializerNode::setRoomDamping(float dampingAlpha) {
    if (!std::isfinite(dampingAlpha)) return;
    float clamped = std::clamp(dampingAlpha, 0.15f, 0.60f);
    mRoomDampingAlpha.store(clamped, std::memory_order_relaxed);
    // Legacy brightness knob: higher dampingAlpha = brighter walls = lower HF absorption
    float hfAbs = std::clamp(1.0f - (clamped / 0.65f), 0.05f, 0.80f);
    mRoomDampHigh.store(hfAbs, std::memory_order_relaxed);
    mRoomDampMid.store(hfAbs * 0.70f, std::memory_order_relaxed);
    mRoomDampLow.store(hfAbs * 0.45f, std::memory_order_relaxed);
    notifyRoomParamsChanged();
}

void SpatializerNode::setRoomParams(const RoomParams& params) {
    if (std::isfinite(params.rt60Seconds)) mRoomRt60.store(std::clamp(params.rt60Seconds, 0.2f, 8.0f), std::memory_order_relaxed);
    if (std::isfinite(params.roomSizeMeters)) mRoomSizeMeters.store(std::clamp(params.roomSizeMeters, 2.0f, 40.0f), std::memory_order_relaxed);
    if (std::isfinite(params.mixTimeMs)) mRoomMixTimeMs.store(std::clamp(params.mixTimeMs, 10.0f, 120.0f), std::memory_order_relaxed);
    if (std::isfinite(params.wallDampingLow)) mRoomDampLow.store(std::clamp(params.wallDampingLow, 0.0f, 1.0f), std::memory_order_relaxed);
    if (std::isfinite(params.wallDampingMid)) mRoomDampMid.store(std::clamp(params.wallDampingMid, 0.0f, 1.0f), std::memory_order_relaxed);
    if (std::isfinite(params.wallDampingHigh)) mRoomDampHigh.store(std::clamp(params.wallDampingHigh, 0.0f, 1.0f), std::memory_order_relaxed);
    if (std::isfinite(params.dryWetRatio)) mRoomDryWet.store(std::clamp(params.dryWetRatio, 0.0f, 1.0f), std::memory_order_relaxed);
    if (std::isfinite(params.hfAirAbsorption)) mRoomHfAir.store(std::clamp(params.hfAirAbsorption, 0.0f, 1.0f), std::memory_order_relaxed);
    if (std::isfinite(params.listenerOffsetX)) mRoomListenerOffX.store(std::clamp(params.listenerOffsetX, -0.4f, 0.4f), std::memory_order_relaxed);
    if (std::isfinite(params.listenerOffsetZ)) mRoomListenerOffZ.store(std::clamp(params.listenerOffsetZ, -0.4f, 0.4f), std::memory_order_relaxed);
    mRoomEarlyHrtf.store(params.earlyReflectionHrtf, std::memory_order_relaxed);
    mRoomDistCoupled.store(params.distanceCoupledDryWet, std::memory_order_relaxed);
    notifyRoomParamsChanged();
}

void SpatializerNode::setRoomPreset(RoomPreset preset) {
    if (preset == RoomPreset::Custom) return;
    setRoomParams(RoomEngine::presetParams(preset));
}

void SpatializerNode::setWallMaterial(WallMaterial material) {
    if (material == WallMaterial::Custom) return;
    float lo = 0.1f, mid = 0.15f, hi = 0.2f;
    RoomEngine::wallMaterialDamping(material, lo, mid, hi);
    setRoomWallDamping3Band(lo, mid, hi);
}

void SpatializerNode::setRoomRt60(float rt60Seconds) {
    if (!std::isfinite(rt60Seconds)) return;
    mRoomRt60.store(std::clamp(rt60Seconds, 0.2f, 8.0f), std::memory_order_relaxed);
    notifyRoomParamsChanged();
}

void SpatializerNode::setRoomSizeMeters(float sizeMeters) {
    if (!std::isfinite(sizeMeters)) return;
    mRoomSizeMeters.store(std::clamp(sizeMeters, 2.0f, 40.0f), std::memory_order_relaxed);
    notifyRoomParamsChanged();
}

void SpatializerNode::setRoomMixTimeMs(float mixTimeMs) {
    if (!std::isfinite(mixTimeMs)) return;
    mRoomMixTimeMs.store(std::clamp(mixTimeMs, 10.0f, 120.0f), std::memory_order_relaxed);
    notifyRoomParamsChanged();
}

void SpatializerNode::setRoomWallDamping3Band(float low, float mid, float high) {
    if (!std::isfinite(low) || !std::isfinite(mid) || !std::isfinite(high)) return;
    mRoomDampLow.store(std::clamp(low, 0.0f, 1.0f), std::memory_order_relaxed);
    mRoomDampMid.store(std::clamp(mid, 0.0f, 1.0f), std::memory_order_relaxed);
    mRoomDampHigh.store(std::clamp(high, 0.0f, 1.0f), std::memory_order_relaxed);
    notifyRoomParamsChanged();
}

void SpatializerNode::setRoomDryWet(float dryWetRatio) {
    if (!std::isfinite(dryWetRatio)) return;
    mRoomDryWet.store(std::clamp(dryWetRatio, 0.0f, 1.0f), std::memory_order_relaxed);
    notifyRoomParamsChanged();
}

void SpatializerNode::setRoomAirAbsorption(float hfAirAbsorption) {
    if (!std::isfinite(hfAirAbsorption)) return;
    mRoomHfAir.store(std::clamp(hfAirAbsorption, 0.0f, 1.0f), std::memory_order_relaxed);
    notifyRoomParamsChanged();
}

void SpatializerNode::setRoomListenerOffset(float offsetXNorm, float offsetZNorm) {
    if (!std::isfinite(offsetXNorm) || !std::isfinite(offsetZNorm)) return;
    mRoomListenerOffX.store(std::clamp(offsetXNorm, -0.4f, 0.4f), std::memory_order_relaxed);
    mRoomListenerOffZ.store(std::clamp(offsetZNorm, -0.4f, 0.4f), std::memory_order_relaxed);
    notifyRoomParamsChanged();
}

void SpatializerNode::setEarlyReflectionHrtfEnabled(bool enabled) {
    mRoomEarlyHrtf.store(enabled, std::memory_order_relaxed);
    notifyRoomParamsChanged();
}

RoomParams SpatializerNode::getRoomParams() const {
    RoomParams p;
    p.rt60Seconds = mRoomRt60.load(std::memory_order_relaxed);
    p.roomSizeMeters = mRoomSizeMeters.load(std::memory_order_relaxed);
    p.mixTimeMs = mRoomMixTimeMs.load(std::memory_order_relaxed);
    p.wallDampingLow = mRoomDampLow.load(std::memory_order_relaxed);
    p.wallDampingMid = mRoomDampMid.load(std::memory_order_relaxed);
    p.wallDampingHigh = mRoomDampHigh.load(std::memory_order_relaxed);
    p.dryWetRatio = mRoomDryWet.load(std::memory_order_relaxed);
    p.hfAirAbsorption = mRoomHfAir.load(std::memory_order_relaxed);
    p.listenerOffsetX = mRoomListenerOffX.load(std::memory_order_relaxed);
    p.listenerOffsetZ = mRoomListenerOffZ.load(std::memory_order_relaxed);
    p.earlyReflectionHrtf = mRoomEarlyHrtf.load(std::memory_order_relaxed);
    p.distanceCoupledDryWet = mRoomDistCoupled.load(std::memory_order_relaxed);
    return p;
}

void SpatializerNode::setBassAnchorEnabled(bool enabled) {
    mBassAnchor.store(enabled, std::memory_order_relaxed);
}

void SpatializerNode::setHrirRepresentationMode(HrirRepresentationMode mode) {
    mHrirRepMode.store(static_cast<int>(mode), std::memory_order_relaxed);
    mStage1ParamGen.fetch_add(1, std::memory_order_acq_rel);
    if (!mAudioProcessActive.load(std::memory_order_acquire) && mHrtfLoaded.load(std::memory_order_acquire)) {
        renderInitialSlotOffAudioThread(false);
    } else {
        mHrirWorker.wakeOffAudioThread();
    }
}

void SpatializerNode::setHrtfInterpolationMode(HrtfInterpolationMode mode) {
    mHrtfInterpMode.store(static_cast<int>(mode), std::memory_order_relaxed);
    mStage1ParamGen.fetch_add(1, std::memory_order_acq_rel);
    if (!mAudioProcessActive.load(std::memory_order_acquire) && mHrtfLoaded.load(std::memory_order_acquire)) {
        renderInitialSlotOffAudioThread(false);
    } else {
        mHrirWorker.wakeOffAudioThread();
    }
}

void SpatializerNode::setNearFieldEnabled(bool enabled) {
    mNearFieldEnabled.store(enabled, std::memory_order_relaxed);
    mStage1ParamGen.fetch_add(1, std::memory_order_acq_rel);
    if (!mAudioProcessActive.load(std::memory_order_acquire) && mHrtfLoaded.load(std::memory_order_acquire)) {
        renderInitialSlotOffAudioThread(false);
    } else {
        mHrirWorker.wakeOffAudioThread();
    }
}

void SpatializerNode::setPinnaNotchEnabled(bool enabled) {
    mPinnaNotchEnabled.store(enabled, std::memory_order_relaxed);
    mStage1ParamGen.fetch_add(1, std::memory_order_acq_rel);
    if (!mAudioProcessActive.load(std::memory_order_acquire) && mHrtfLoaded.load(std::memory_order_acquire)) {
        renderInitialSlotOffAudioThread(false);
    } else {
        mHrirWorker.wakeOffAudioThread();
    }
}

void SpatializerNode::setElevationEqEnabled(bool enabled) {
    mElevationEqEnabled.store(enabled, std::memory_order_relaxed);
    mStage1ParamGen.fetch_add(1, std::memory_order_acq_rel);
    if (!mAudioProcessActive.load(std::memory_order_acquire) && mHrtfLoaded.load(std::memory_order_acquire)) {
        renderInitialSlotOffAudioThread(false);
    } else {
        mHrirWorker.wakeOffAudioThread();
    }
}

void SpatializerNode::setFrontBackEqEnabled(bool enabled) {
    mFrontBackEqEnabled.store(enabled, std::memory_order_relaxed);
    mStage1ParamGen.fetch_add(1, std::memory_order_acq_rel);
    if (!mAudioProcessActive.load(std::memory_order_acquire) && mHrtfLoaded.load(std::memory_order_acquire)) {
        renderInitialSlotOffAudioThread(false);
    } else {
        mHrirWorker.wakeOffAudioThread();
    }
}

bool SpatializerNode::auditExternalHrtfPack(const char* path, HrtfPackAuditReport& outReport) {
    if (!path || path[0] == '\0') return false;
    HrtfDatabase candidate;
    if (!candidate.loadFromFile(path)) return false;
    std::lock_guard<std::mutex> lock(mExtLoadMutex);
    if (!mSlotLoaded[0].load(std::memory_order_acquire)) return false;
    outReport = HrtfPackValidator::auditPack(candidate, mHrtfDbs[0]);
    return outReport.valid;
}

bool SpatializerNode::normalizeActiveHrtfDiffuseFieldEq() {
    bool ok = false;
    {
        std::lock_guard<std::mutex> lock(mExtLoadMutex);
        int slot = mActiveSlot.load(std::memory_order_acquire);
        if (slot >= 0 && slot < kNumSlots && mSlotLoaded[slot].load(std::memory_order_acquire)) {
            const HrtfDatabase* ref = (slot != 0 && mSlotLoaded[0].load(std::memory_order_acquire)) ? &mHrtfDbs[0] : nullptr;
            ok = mHrtfDbs[slot].normalizeDiffuseFieldEq(ref);
            if (ok) {
                mDatasetGeneration.fetch_add(1, std::memory_order_acq_rel);
            }
        }
    }
    if (ok && mHrtfLoaded.load(std::memory_order_acquire)) {
        renderInitialSlotOffAudioThread(true);
    }
    return ok;
}

void SpatializerNode::notifyOutputDeviceType(int type) {
    mDeviceType.store(type, std::memory_order_relaxed);
    // OutputDeviceType.BLUETOOTH_A2DP == 2 -> disable audio-latency prediction on BT (Q4.3)
    mHeadTracker.setBluetoothActive(type == 2);
}

void SpatializerNode::setHeadTrackingEnabled(bool enabled) {
    mHeadTracker.setEnabled(enabled);
    if (enabled) {
        mHrirWorker.wakeOffAudioThread();
    }
}

void SpatializerNode::setHeadTrackingAnchor(float anchorAzDeg, float anchorElDeg, float distanceM) {
    mHeadTracker.setAnchorSpherical(anchorAzDeg, anchorElDeg, distanceM);
}

void SpatializerNode::submitHeadQuaternion(float qx, float qy, float qz, float qw, int64_t timestampNs) {
    mHeadTracker.submitQuaternion(qx, qy, qz, qw, timestampNs);
    mHrirWorker.wakeOffAudioThread();
}

void SpatializerNode::submitMagnetometerQuaternion(float qx, float qy, float qz, float qw, int64_t timestampNs) {
    mHeadTracker.submitMagnetometerQuaternion(qx, qy, qz, qw, timestampNs);
}

void SpatializerNode::setMagnetometerDriftCorrectionEnabled(bool enabled) {
    mHeadTracker.setMagnetometerDriftCorrectionEnabled(enabled);
}

void SpatializerNode::setSensorAgeHorizonCapEnabled(bool enabled) {
    mHeadTracker.setSensorAgeHorizonCapEnabled(enabled);
}

void SpatializerNode::recenterHeadTracking() {
    mHeadTracker.recenter();
}

void SpatializerNode::setOutputLatencyNs(int64_t latencyNs) {
    mHeadTracker.setOutputLatencyNs(latencyNs);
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
    auto ws = mHrirWorker.getStats();
    HrirTelemetry t;
    t.audioThreadRefreshCount = mAudioThreadHrirRefreshCount.load(std::memory_order_relaxed);
    t.workerRefreshCount = ws.totalHrirCalls;
    t.totalRefreshCount = t.audioThreadRefreshCount + t.workerRefreshCount;
    t.totalSubBlocks = mTotalSubBlocks.load(std::memory_order_relaxed);
    t.crossfadeActiveSubBlocks = mCrossfadeActiveSubBlocks.load(std::memory_order_relaxed);
    t.activeIrLength = mActiveIrLength.load(std::memory_order_relaxed);
    t.lastRefreshSource = mHrirRefreshSource.load(std::memory_order_relaxed);
    t.workerP99Us = ws.p99ComputeUs;
    t.workerMaxUs = ws.maxComputeUs;
    return t;
}

void SpatializerNode::resetHrirTelemetry() {
    mHrirRefreshCount.store(0, std::memory_order_relaxed);
    mAudioThreadHrirRefreshCount.store(0, std::memory_order_relaxed);
    mWorkerHrirRefreshCount.store(0, std::memory_order_relaxed);
    mTotalSubBlocks.store(0, std::memory_order_relaxed);
    mCrossfadeActiveSubBlocks.store(0, std::memory_order_relaxed);
    mHrirRefreshSource.store(static_cast<int>(HrirRefreshSource::None), std::memory_order_relaxed);
    mHrirWorker.resetStats();
}

void SpatializerNode::waitForWorkerIdleForBench() {
    mHrirWorker.waitUntilIdleForBench();
}

void SpatializerNode::setOfflineFftConvolutionEnabled(bool enabled) {
    mOfflineFftEnabled = enabled;
    if (enabled && !mOfflineFft) {
        mOfflineFft = std::make_unique<OfflineFftState>();
    } else if (mOfflineFft) {
        mOfflineFft->reset();
    }
}

void SpatializerNode::setOfflineSyncMode(bool enabled) {
    mOfflineSyncMode = enabled;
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
        if (mRoomEngine) {
            mRoomEngine->configure(mSampleRate);
        }
        mForceHrirRefresh.store(true, std::memory_order_release);
        if (mHrtfLoaded.load(std::memory_order_acquire)) {
            renderInitialSlotOffAudioThread(false);
        }
    }
    mBypassCrossfadeFramesTotal = std::max(1, static_cast<int>(static_cast<float>(mSampleRate) * (kBypassCrossfadeTimeMs / 1000.0f)));
}

void SpatializerNode::rebuildDistanceRolloffLut(float exponent) {
    const float expClamped = std::clamp(exponent, 0.5f, 2.0f);
    for (int i = 0; i < kRolloffLutSize; ++i) {
        const float t = static_cast<float>(i) / static_cast<float>(kRolloffLutSize - 1);
        const float d = 1.0f + t * (kRolloffMaxDist - 1.0f);
        mRolloffLut[static_cast<size_t>(i)] = std::pow(1.0f / d, expClamped);
    }
}

void SpatializerNode::setPhysicalDistanceRolloffEnabled(bool enabled) {
    mPhysicalDistanceRolloff.store(enabled, std::memory_order_relaxed);
}

void SpatializerNode::setDistanceRolloffExponent(float exponent) {
    if (!std::isfinite(exponent)) return;
    const float clamped = std::clamp(exponent, 0.5f, 2.0f);
    mDistanceRolloffExp.store(clamped, std::memory_order_relaxed);
    rebuildDistanceRolloffLut(clamped);
}

void SpatializerNode::setDopplerEnabled(bool enabled) {
    mDopplerEnabled.store(enabled, std::memory_order_relaxed);
    if (!enabled) {
        mDopplerEngine.reset();
        mDopplerScale.store(1.0f, std::memory_order_relaxed);
        mLastPosUpdateNs = 0;
    }
}

void SpatializerNode::setSourceVelocity(float vx, float vy, float vz) {
    if (!std::isfinite(vx) || !std::isfinite(vy) || !std::isfinite(vz)) return;
    const bool en = mDopplerEnabled.load(std::memory_order_relaxed);
    if (!en) {
        mDopplerScale.store(1.0f, std::memory_order_relaxed);
        return;
    }
    const float px = mPosX.load(std::memory_order_relaxed);
    const float py = mPosY.load(std::memory_order_relaxed);
    const float pz = mPosZ.load(std::memory_order_relaxed);
    mDopplerScale.store(mDopplerEngine.updateFromExplicitVelocity(px, py, pz, vx, vy, vz, true),
                        std::memory_order_relaxed);
}

float SpatializerNode::computePhysicalDistanceGain(float distance, float refDist, float exponent) {
    const float d = std::isfinite(distance) ? std::max(distance, refDist) : refDist;
    const float r = std::max(0.05f, refDist);
    const float e = std::clamp(exponent, 0.5f, 2.0f);
    return std::pow(r / std::max(d, r), e);
}

float SpatializerNode::getDistanceGain(float distance) const {
    if (mPhysicalDistanceRolloff.load(std::memory_order_relaxed)) {
        // Zero pow() on audio thread: exact algebraic fast paths for common exponents + LUT fallback
        const float d = std::max(1.0f, distance);
        const float expVal = mDistanceRolloffExp.load(std::memory_order_relaxed);
        if (std::fabs(expVal - 1.0f) < 1e-4f) {
            return 1.0f / d;
        }
        if (std::fabs(expVal - 0.5f) < 1e-4f) {
            return 1.0f / std::sqrt(d);
        }
        if (std::fabs(expVal - 2.0f) < 1e-4f) {
            return 1.0f / (d * d);
        }
        const float clampedD = std::clamp(d, 1.0f, kRolloffMaxDist);
        const float pos = ((clampedD - 1.0f) / (kRolloffMaxDist - 1.0f)) * static_cast<float>(kRolloffLutSize - 1);
        const int idx = std::min(kRolloffLutSize - 2, static_cast<int>(pos));
        const float frac = pos - static_cast<float>(idx);
        return mRolloffLut[static_cast<size_t>(idx)] * (1.0f - frac)
             + mRolloffLut[static_cast<size_t>(idx + 1)] * frac;
    }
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
    mAudioProcessActive.store(true, std::memory_order_release);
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

    SphericalCoord target{};
    bool usedHeadTracker = false;
    if (active && mHeadTracker.isEnabled()) {
        int64_t nowNs = 0;
#ifdef __ANDROID__
        struct timespec ts{};
        clock_gettime(CLOCK_MONOTONIC, &ts);
        nowNs = static_cast<int64_t>(ts.tv_sec) * 1000000000LL + static_cast<int64_t>(ts.tv_nsec);
#else
        nowNs = std::chrono::duration_cast<std::chrono::nanoseconds>(
            std::chrono::steady_clock::now().time_since_epoch()).count();
#endif
        float yawDeg = 0.0f, pitchDeg = 0.0f;
        if (mHeadTracker.evaluateAt(nowNs, yawDeg, pitchDeg)) {
            float az = 0.0f, el = 0.0f, dist = 1.8f;
            mHeadTracker.mapToAnchoredSpherical(yawDeg, pitchDeg, az, el, dist);
            target = {az, el, dist};
            usedHeadTracker = true;
        }
    }

    if (!usedHeadTracker) {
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

        target = cartesianToSpherical(mSmoothPosX, mSmoothPosY, mSmoothPosZ);
    }

    float dAzim = std::abs(target.azimuthDeg - mLastAzimuth);
    if (dAzim > 180.0f) dAzim = 360.0f - dAzim;
    float dElev = std::abs(target.elevationDeg - mLastElevation);
    const float pinnaScale = mPinnaScale.load(std::memory_order_relaxed);
    const bool pinnaChanged = std::abs(pinnaScale - mLastPinnaScale) > 0.005f;
    const float spreadDeg = std::clamp(mStereoSpreadDeg.load(std::memory_order_relaxed), 0.0f, 60.0f);
    const bool spreadChanged = std::abs(spreadDeg - mLastSpreadDeg) > 0.35f;
    // Continuous transition from Point 8D (0 deg) into Dual-Source Stereo (12..60 deg) with zero gain jump
    const float wideFrac = std::clamp(spreadDeg / 12.0f, 0.0f, 1.0f);

    int slot = mActiveSlot.load(std::memory_order_acquire);
    if (slot < 0 || slot >= kNumSlots || !mSlotLoaded[slot].load(std::memory_order_acquire)) {
        slot = mSlotLoaded[0].load(std::memory_order_acquire) ? 0 : (mSlotLoaded[1].load(std::memory_order_acquire) ? 1 : 2);
    }
    const uint32_t gen = mDatasetGeneration.load(std::memory_order_acquire);
    const bool datasetChanged = (slot != mLastSlot) || (gen != mLastGeneration);

    // Q1.3: Wait-free triple-buffer slot acquisition from worker FIRST (consume completed slot before submitting next)
    // Snapshot outgoing HRIR from our exclusively-owned slot BEFORE exchanging it back to the worker.
    if (mHrirWorker.hasLatestAudioThread()) {
        if (mHrirsInitialized && mActiveSlotPtr) {
            const auto* prevCurr = mActiveSlotPtr;
            const int prevTaps = static_cast<int>(prevCurr->taps);
            if (mFadeActive && mActiveFadeRamp && mFadePos < mFadeLen) {
                const float w = mActiveFadeRamp[mFadePos];
                const float invW = 1.0f - w;
                const int copyTaps = std::max(mPrevIrLength, prevTaps);
                const int off = kMaxIrLength - std::min(copyTaps, kMaxIrLength);
                for (int k = off; k < kMaxIrLength; ++k) {
                    mPrevRevLL[k] = mPrevRevLL[k] * invW + prevCurr->revLL[k] * w;
                    mPrevRevLR[k] = mPrevRevLR[k] * invW + prevCurr->revLR[k] * w;
                    mPrevRevRL[k] = mPrevRevRL[k] * invW + prevCurr->revRL[k] * w;
                    mPrevRevRR[k] = mPrevRevRR[k] * invW + prevCurr->revRR[k] * w;
                }
                mPrevIrLength = copyTaps;
            } else {
                const int clampedTaps = std::min(prevTaps, kMaxIrLength);
                const int off = kMaxIrLength - clampedTaps;
                std::memcpy(mPrevRevLL.data() + off, prevCurr->revLL.data() + off, static_cast<size_t>(clampedTaps) * sizeof(float));
                std::memcpy(mPrevRevLR.data() + off, prevCurr->revLR.data() + off, static_cast<size_t>(clampedTaps) * sizeof(float));
                std::memcpy(mPrevRevRL.data() + off, prevCurr->revRL.data() + off, static_cast<size_t>(clampedTaps) * sizeof(float));
                std::memcpy(mPrevRevRR.data() + off, prevCurr->revRR.data() + off, static_cast<size_t>(clampedTaps) * sizeof(float));
                mPrevIrLength = clampedTaps;
            }
            if (mOfflineFft) {
                mOfflineFft->prevSpecDirty = true;
            }
        }

        if (const auto* nextSlot = mHrirWorker.tryAcquireLatestAudioThread(mAudioWorkerSlotIdx)) {
            if (mOfflineFft) {
                mOfflineFft->currSpecDirty = true;
            }
            if (!mHrirsInitialized) {
                mActiveSlotPtr = nextSlot;
                mPrevIrLength = static_cast<int>(nextSlot->taps);
                mPrevRevLL = nextSlot->revLL;
                mPrevRevLR = nextSlot->revLR;
                mPrevRevRL = nextSlot->revRL;
                mPrevRevRR = nextSlot->revRR;
                mActiveIrLength.store(static_cast<int>(nextSlot->taps), std::memory_order_relaxed);
                mFadeActive = false;
                mFadePos = 0;
                mHrirsInitialized = true;
            } else {
                mActiveSlotPtr = nextSlot;
                mActiveIrLength.store(static_cast<int>(nextSlot->taps), std::memory_order_relaxed);
                mLastSlot = nextSlot->datasetSlot;
                mLastGeneration = nextSlot->datasetGen;
                if (nextSlot->isDatasetSwap) {
                    if (mDatasetCrossfadeLong.load(std::memory_order_relaxed)) {
                        mActiveFadeRamp = mDatasetLongFadeRamp.data();
                        mFadeLen = kDatasetLongFadeLen;
                    } else {
                        mActiveFadeRamp = mDatasetFadeRamp.data();
                        mFadeLen = kDatasetFadeLen;
                    }
                } else if (nextSlot->isLargeJump) {
                    mActiveFadeRamp = mLongFadeRamp.data();
                    mFadeLen = kLongFadeLen;
                } else {
                    mActiveFadeRamp = mMicroFadeRamp.data();
                    mFadeLen = kMicroFadeLen;
                }
                mFadePos = 0;
                mFadeActive = true;
            }
        }
    }

    // Q7 Stage 0: Wait-free RoomEngine triple-buffer claim (zero allocs, zero trig, zero locks)
    if (mRoomEngine) {
        mRoomEngine->consumePublishedStateAudioThread();
    }

    const uint32_t roomGen = mRoomParamGen.load(std::memory_order_acquire);
    const float roomDx = mSmoothPosX - mLastRoomSrcX;
    const float roomDy = mSmoothPosY - mLastRoomSrcY;
    const float roomDz = mSmoothPosZ - mLastRoomSrcZ;
    const float roomPosMovedSq = roomDx * roomDx + roomDy * roomDy + roomDz * roomDz;
    const bool roomChanged = (roomGen != mLastRoomParamGen) ||
                             (std::abs(target.distance - mLastRoomDist) > 0.12f) ||
                             (roomPosMovedSq > 0.25f); // ~0.50 m movement updates image sources

    const uint32_t stage1Gen = mStage1ParamGen.load(std::memory_order_acquire);
    const bool nearFieldOn = mNearFieldEnabled.load(std::memory_order_relaxed);
    const bool nearFieldDistChanged = nearFieldOn && (std::abs(target.distance - mLastNearFieldDist) > 0.03f);
    const bool stage1Changed = (stage1Gen != mLastStage1ParamGen) || nearFieldDistChanged;

    const bool forceRefresh = mForceHrirRefresh.load(std::memory_order_acquire);
    const bool hrirNeedsUpdate = forceRefresh || dAzim > kAngleThresholdDeg || dElev > kAngleThresholdDeg ||
                                 pinnaChanged || datasetChanged || spreadChanged || stage1Changed;
    if (active && (hrirNeedsUpdate || roomChanged)) {
        // Q1 + Q7: Lock-free target submission to off-thread HrirRenderWorker — ZERO HRIR/room compute on audio thread!
        if (hrirNeedsUpdate) {
            HrirRefreshSource src = HrirRefreshSource::DirectionChange;
            if (!mHrirsInitialized) {
                src = HrirRefreshSource::InitialLoad;
            } else if (datasetChanged) {
                src = HrirRefreshSource::DatasetSwap;
            } else if (pinnaChanged || spreadChanged || stage1Changed || forceRefresh) {
                src = HrirRefreshSource::ParamChange;
            }
            mHrirRefreshSource.store(static_cast<int>(src), std::memory_order_relaxed);
            mForceHrirRefresh.store(false, std::memory_order_release);
            mLastAzimuth = target.azimuthDeg;
            mLastElevation = target.elevationDeg;
            mLastPinnaScale = pinnaScale;
            mLastSpreadDeg = spreadDeg;
            mLastSlot = slot;
            mLastGeneration = gen;
            mLastStage1ParamGen = stage1Gen;
            mLastNearFieldDist = target.distance;
        }
        if (roomChanged || forceRefresh) {
            mLastRoomParamGen = roomGen;
            mLastRoomSrcX = mSmoothPosX;
            mLastRoomSrcY = mSmoothPosY;
            mLastRoomSrcZ = mSmoothPosZ;
            mLastRoomDist = target.distance;
        }

        HrirRenderWorker::TargetParams tp;
        tp.azimuthDeg = target.azimuthDeg;
        tp.elevationDeg = target.elevationDeg;
        tp.pinnaScale = pinnaScale;
        tp.spreadDeg = spreadDeg;
        tp.sampleRate = mSampleRate;
        tp.datasetSlot = slot;
        tp.datasetGen = gen;
        tp.isDatasetSwap = datasetChanged ? 1 : 0;
        tp.updateHrir = hrirNeedsUpdate ? 1 : 0;
        tp.updateRoom = (roomChanged || forceRefresh || datasetChanged) ? 1 : 0;
        tp.hrirRepMode = static_cast<uint8_t>(mHrirRepMode.load(std::memory_order_relaxed));
        tp.hrtfInterpMode = static_cast<uint8_t>(mHrtfInterpMode.load(std::memory_order_relaxed));
        tp.nearFieldEnabled = nearFieldOn ? 1 : 0;
        tp.pinnaNotchEnabled = mPinnaNotchEnabled.load(std::memory_order_relaxed) ? 1 : 0;
        tp.elevationEqEnabled = mElevationEqEnabled.load(std::memory_order_relaxed) ? 1 : 0;
        tp.frontBackEqEnabled = mFrontBackEqEnabled.load(std::memory_order_relaxed) ? 1 : 0;
        tp.sourceDistanceM = target.distance;
        tp.srcX = mSmoothPosX;
        tp.srcY = mSmoothPosY;
        tp.srcZ = mSmoothPosZ;
        tp.roomParams = getRoomParams();
        if (mOfflineSyncMode) {
            mHrirWorker.renderImmediateOffAudioThread(tp);
        } else {
            mHrirWorker.submitTargetAudioThread(tp);
        }
    }

    const float distGain = getDistanceGain(target.distance);
    const float distAlpha = getDistanceLowpassAlpha(target.distance);
    const float targetElevNorm = std::clamp(target.elevationDeg / 90.0f, -1.0f, 1.0f);
    const float targetEnhMix = mEnhancedElevation.load(std::memory_order_relaxed) ? 1.0f : 0.0f;
    const float targetSideMix = (1.0f - wideFrac) *
        (kStereoSideBlend * std::clamp(1.1f - target.distance * 0.12f, 0.5f, 1.0f));
    const float targetKemarChar = (slot == 0) ? 1.0f : 0.0f;
    // Q6.1: Dataset-aware pinna & elevation cue scaling (don't double-count pinna on measured 256-tap HRIRs)
    const auto datasetKind = static_cast<HrtfDatasetKind>(
        mSlotDatasetKind[(slot >= 0 && slot < kNumSlots) ? slot : 0].load(std::memory_order_relaxed));
    float targetPinnaEnhance = 0.25f;
    float targetElevEnhance = 0.85f;
    switch (datasetKind) {
        case HrtfDatasetKind::Measured256:
            targetPinnaEnhance = 0.15f;
            targetElevEnhance = 0.70f;
            break;
        case HrtfDatasetKind::ExternalMeasured128:
            targetPinnaEnhance = 0.25f;
            targetElevEnhance = 0.80f;
            break;
        case HrtfDatasetKind::Synthetic:
            targetPinnaEnhance = 1.00f;
            targetElevEnhance = 1.00f;
            break;
        case HrtfDatasetKind::Kemar128:
        default:
            targetPinnaEnhance = 0.28f;
            targetElevEnhance = 0.85f;
            break;
    }
    const float targetBassAnchor = mBassAnchor.load(std::memory_order_relaxed) ? 1.0f : 0.0f;

    float rearFactor = 0.0f;
    if (target.azimuthDeg > 90.0f && target.azimuthDeg < 270.0f) {
        rearFactor = 1.0f - std::abs(target.azimuthDeg - 180.0f) / 90.0f;
    }
    const float baseAlpha = std::clamp(distAlpha * (1.0f - rearFactor * 0.26f), 0.25f, 1.0f);
    const float smoothCoeff = mElevSmoothCoeff;
    const auto* currSlot = mActiveSlotPtr;
    const int currTaps = currSlot ? static_cast<int>(currSlot->taps) : 128;
    const int prevTaps = mPrevIrLength;
    mTotalSubBlocks.fetch_add(1, std::memory_order_relaxed);
    if (mFadeActive) {
        mCrossfadeActiveSubBlocks.fetch_add(1, std::memory_order_relaxed);
    }

    constexpr int32_t kMaxSubFrames = 256;
    float dryBufL[kMaxSubFrames];
    float dryBufR[kMaxSubFrames];
    float feedBufL[kMaxSubFrames];
    float feedBufR[kMaxSubFrames];
    float subBufL[kMaxSubFrames];
    float subBufR[kMaxSubFrames];
    float sideBuf[kMaxSubFrames];
    float anchorBuf[kMaxSubFrames];
    float distGainBuf[kMaxSubFrames];
    float sideMixBuf[kMaxSubFrames];
    float spatialBufL[kMaxSubFrames];
    float spatialBufR[kMaxSubFrames];
    float roomWetBufL[kMaxSubFrames];
    float roomWetBufR[kMaxSubFrames];

    // Stage 1: Dry input sanitization, LR4 Bass Anchor split & pre-HRTF ISO 9613-1 air absorption
    const bool skipBassXoOffline = mOfflineFftEnabled && (targetBassAnchor == 0.0f) && (mSmoothedBassAnchor < 1e-6f);
    for (int32_t i = 0; i < numFrames; ++i) {
        mSmoothedBassAnchor += smoothCoeff * (targetBassAnchor - mSmoothedBassAnchor);
        mSmoothedSideMix += smoothCoeff * (targetSideMix - mSmoothedSideMix);
        mSmoothedDistGain += smoothCoeff * (distGain - mSmoothedDistGain);

        const float dryL = std::isfinite(buffer[i * 2]) ? buffer[i * 2] : 0.0f;
        const float dryR = std::isfinite(buffer[i * 2 + 1]) ? buffer[i * 2 + 1] : 0.0f;
        dryBufL[i] = dryL;
        dryBufR[i] = dryR;

        if (skipBassXoOffline) {
            subBufL[i] = 0.0f;
            subBufR[i] = 0.0f;
            feedBufL[i] = dryL;
            feedBufR[i] = dryR;
            sideBuf[i] = (dryL - dryR) * 0.5f;
            anchorBuf[i] = 0.0f;
        } else {
            float subL = 0.0f, hiFeedL = dryL;
            float subR = 0.0f, hiFeedR = dryR;
            mSubXoL.process(dryL, subL, hiFeedL);
            mSubXoR.process(dryR, subR, hiFeedR);
            const float anchor = mSmoothedBassAnchor;
            const float feedL = dryL + anchor * (hiFeedL - dryL);
            const float feedR = dryR + anchor * (hiFeedR - dryR);

            subBufL[i] = subL;
            subBufR[i] = subR;
            feedBufL[i] = feedL;
            feedBufR[i] = feedR;
            sideBuf[i] = (feedL - feedR) * 0.5f;
            anchorBuf[i] = anchor;
        }
        distGainBuf[i] = mSmoothedDistGain;
        sideMixBuf[i] = mSmoothedSideMix;
    }

    if (mRoomEngine && mRoomEngine->isAirAbsorptionActive()) {
        mRoomEngine->processAirAbsorptionBlockAudioThread(feedBufL, feedBufR, numFrames);
    }

    // Q8 Stage 1.2: Optional uniformly-partitioned overlap-save FFT convolution for offline export
    // (mOfflineFftEnabled is strictly false on live playback; zero impact on live audio callback!)
    const bool useOfflineFft = mOfflineFftEnabled && mOfflineFft && currSlot && (numFrames == PartitionedFftConvolver::kBlockSize);
    float fftCurrL[kMaxSubFrames];
    float fftCurrR[kMaxSubFrames];
    float fftPrevL[kMaxSubFrames];
    float fftPrevR[kMaxSubFrames];
    if (useOfflineFft) {
        auto& st = *mOfflineFft;
        if (st.currSpecDirty || !st.currSpec.valid) {
            st.convolver.prepareReversedKernels(
                currSlot->revLL.data(), currSlot->revRL.data(),
                currSlot->revLR.data(), currSlot->revRR.data(),
                kMaxIrLength, currTaps, st.currSpec
            );
            st.currSpecDirty = false;
        }
        st.convolver.pushInputBlock(feedBufL, feedBufR);
        st.convolver.convolveWithSpectra(st.currSpec, fftCurrL, fftCurrR);
        if (mFadeActive && mActiveFadeRamp) {
            if (st.prevSpecDirty || !st.prevSpec.valid) {
                st.convolver.prepareReversedKernels(
                    mPrevRevLL.data(), mPrevRevRL.data(),
                    mPrevRevLR.data(), mPrevRevRR.data(),
                    kMaxIrLength, prevTaps, st.prevSpec
                );
                st.prevSpecDirty = false;
            }
            st.convolver.convolveWithSpectra(st.prevSpec, fftPrevL, fftPrevR);
        }
    }

    // Stage 2: Direct-path HRIR FIR convolution, elevation shelving & shoulder bounce
    const bool skipElevZeroOffline = useOfflineFft && (std::fabs(targetElevNorm) < 1e-6f) && (std::fabs(mSmoothedElevNorm) < 1e-6f);
    for (int32_t i = 0; i < numFrames; ++i) {
        mSmoothedElevNorm += smoothCoeff * (targetElevNorm - mSmoothedElevNorm);
        mSmoothedEnhMix += smoothCoeff * (targetEnhMix - mSmoothedEnhMix);
        mSmoothedKemarChar += smoothCoeff * (targetKemarChar - mSmoothedKemarChar);
        mSmoothedPinnaEnhance += smoothCoeff * (targetPinnaEnhance - mSmoothedPinnaEnhance);
        mSmoothedElevEnhance += smoothCoeff * (targetElevEnhance - mSmoothedElevEnhance);

        const float upFactor = skipElevZeroOffline ? 0.0f : std::max(0.0f, mSmoothedElevNorm);
        const float downFactor = skipElevZeroOffline ? 0.0f : std::max(0.0f, -mSmoothedElevNorm);

        const float maxOverheadAdd = (0.190f + mSmoothedEnhMix * (0.380f - 0.190f)) * mSmoothedElevEnhance;
        const float maxChestAdd = (0.188f + mSmoothedEnhMix * (0.333f - 0.188f)) * mSmoothedElevEnhance;
        const float maxShoulderWet = (0.100f + mSmoothedEnhMix * (0.140f - 0.100f)) * mSmoothedElevEnhance;
        const float maxTorsoShadow = (0.26f + mSmoothedEnhMix * (0.40f - 0.26f)) * mSmoothedElevEnhance;

        const float overheadAdd = (upFactor > 0.0f) ? (maxOverheadAdd * upFactor * std::sqrt(std::max(upFactor, 1e-6f))) : 0.0f;
        const float chestAdd = maxChestAdd * downFactor;
        const float shoulderWet = maxShoulderWet * upFactor;

        if (!skipElevZeroOffline) {
            const float targetShoulderTap = std::clamp(sr * (0.00072f + 0.00023f * upFactor), 8.0f, static_cast<float>(kShoulderDelaySize - 4));
            mSmoothedShoulderTap += smoothCoeff * (targetShoulderTap - mSmoothedShoulderTap);
        }

        float outL = 0.0f;
        float outR = 0.0f;

        if (useOfflineFft) {
            const float currL = fftCurrL[i];
            const float currR = fftCurrR[i];
            if (mFadeActive && mActiveFadeRamp) {
                const float w = mActiveFadeRamp[mFadePos];
                const float invW = 1.0f - w;
                outL = fftPrevL[i] * invW + currL * w;
                outR = fftPrevR[i] * invW + currR * w;
                if (++mFadePos >= mFadeLen) {
                    mFadeActive = false;
                    mFadePos = 0;
                }
            } else {
                outL = currL;
                outR = currR;
            }
        } else {
            const float feedL = feedBufL[i];
            const float feedR = feedBufR[i];

            mHistIdx = (mHistIdx + 1) & (kMaxIrLength - 1);
            mHistL[mHistIdx] = feedL;
            mHistL[mHistIdx + kMaxIrLength] = feedL;
            mHistR[mHistIdx] = feedR;
            mHistR[mHistIdx + kMaxIrLength] = feedR;
            const float* __restrict histPtrL = &mHistL[mHistIdx + 1];
            const float* __restrict histPtrR = &mHistR[mHistIdx + 1];

            if (currSlot) {
                const float currL = convolveIr(histPtrL, currSlot->revLL.data(), kMaxIrLength, currTaps)
                                  + convolveIr(histPtrR, currSlot->revRL.data(), kMaxIrLength, currTaps);
                const float currR = convolveIr(histPtrL, currSlot->revLR.data(), kMaxIrLength, currTaps)
                                  + convolveIr(histPtrR, currSlot->revRR.data(), kMaxIrLength, currTaps);

                if (mFadeActive && mActiveFadeRamp) {
                    const float prevL = convolveIr(histPtrL, mPrevRevLL.data(), kMaxIrLength, prevTaps)
                                      + convolveIr(histPtrR, mPrevRevRL.data(), kMaxIrLength, prevTaps);
                    const float prevR = convolveIr(histPtrL, mPrevRevLR.data(), kMaxIrLength, prevTaps)
                                      + convolveIr(histPtrR, mPrevRevRR.data(), kMaxIrLength, prevTaps);
                    const float w = mActiveFadeRamp[mFadePos];
                    const float invW = 1.0f - w;
                    outL = prevL * invW + currL * w;
                    outR = prevR * invW + currR * w;
                    if (++mFadePos >= mFadeLen) {
                        mFadeActive = false;
                        mFadePos = 0;
                    }
                } else {
                    outL = currL;
                    outR = currR;
                }
            }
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
        float pinL = mPinnaBandL.process(outL);
        float pinR = mPinnaBandR.process(outR);
        float pinnaAdd = 0.18f * mSmoothedPinnaEnhance;
        if (skipElevZeroOffline) {
            outL += pinL * pinnaAdd;
            outR += pinR * pinnaAdd;
        } else {
            float hiL = mOverheadBandL.process(outL);
            float hiR = mOverheadBandR.process(outR);
            float loL = mChestBandL.process(outL);
            float loR = mChestBandR.process(outR);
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
        }

        // Protect output headroom so elevation & pinna boosts never clip loud mastered tracks
        float elevHeadroom = 1.0f / (1.0f + 0.28f * overheadAdd + 0.22f * chestAdd + 0.35f * shoulderWet + 0.20f * pinnaAdd);
        spatialBufL[i] = outL * distGainBuf[i] * kWetGainBoost * elevHeadroom;
        spatialBufR[i] = outR * distGainBuf[i] * kWetGainBoost * elevHeadroom;
    }

    // Q7 Stage 1.3, 1.5, 1.6: Optional worker-precomputed near-field bass, pinna notch & elevation/front-back EQ
    // (0 flops when disabled — all toggles default OFF!)
    if (currSlot) {
        if (currSlot->nearFieldShelfActive) {
            const auto c = currSlot->nearFieldShelf;
            for (int32_t i = 0; i < numFrames; ++i) {
                spatialBufL[i] = mNearFieldStateL.processFast(spatialBufL[i], c);
                spatialBufR[i] = mNearFieldStateR.processFast(spatialBufR[i], c);
            }
            mNearFieldStateL.sanitize();
            mNearFieldStateR.sanitize();
        }
        if (currSlot->pinnaNotchActive) {
            const auto c = currSlot->pinnaNotch;
            for (int32_t i = 0; i < numFrames; ++i) {
                spatialBufL[i] = mPinnaNotchStateL.processFast(spatialBufL[i], c);
                spatialBufR[i] = mPinnaNotchStateR.processFast(spatialBufR[i], c);
            }
            mPinnaNotchStateL.sanitize();
            mPinnaNotchStateR.sanitize();
        }
        if (currSlot->elevationEqActive) {
            const auto c = currSlot->elevationEq;
            for (int32_t i = 0; i < numFrames; ++i) {
                spatialBufL[i] = mElevEqStateL.processFast(spatialBufL[i], c);
                spatialBufR[i] = mElevEqStateR.processFast(spatialBufR[i], c);
            }
            mElevEqStateL.sanitize();
            mElevEqStateR.sanitize();
        }
        if (currSlot->frontBackEqActive) {
            const auto c = currSlot->frontBackEq;
            for (int32_t i = 0; i < numFrames; ++i) {
                spatialBufL[i] = mFrontBackEqStateL.processFast(spatialBufL[i], c);
                spatialBufR[i] = mFrontBackEqStateR.processFast(spatialBufR[i], c);
            }
            mFrontBackEqStateL.sanitize();
            mFrontBackEqStateR.sanitize();
        }
    }

    // Stage 3: Block-processed Room Acoustics Engine (6-wall IS + 16-line Hadamard FDN, cache-friendly)
    float effRoomWet = 0.0f;
    if (mRoomEngine) {
        mRoomEngine->processRoomBlockAudioThread(spatialBufL, spatialBufR, roomWetBufL, roomWetBufR, numFrames);
        effRoomWet = mRoomEngine->getActiveState().effectiveWet;
    } else {
        std::memset(roomWetBufL, 0, static_cast<size_t>(numFrames) * sizeof(float));
        std::memset(roomWetBufR, 0, static_cast<size_t>(numFrames) * sizeof(float));
    }
    const float roomHeadroom = 1.0f / (1.0f + 0.28f * effRoomWet);

    // Stage 4: Final recombine (direct + side + room + Bass Anchor) & bypass crossfade
    const float targetBypassMix = active ? 1.0f : 0.0f;
    const float bypassStep = 1.0f / static_cast<float>(std::max(1, mBypassCrossfadeFramesTotal));
    for (int32_t i = 0; i < numFrames; ++i) {
        const float anchor = anchorBuf[i];
        const float anchorHeadroom = 1.0f / (1.0f + 0.08f * anchor);
        const float subRecombineL = subBufL[i] * anchor * distGainBuf[i] * roomHeadroom * anchorHeadroom;
        const float subRecombineR = subBufR[i] * anchor * distGainBuf[i] * roomHeadroom * anchorHeadroom;
        const float sideTerm = sideBuf[i] * sideMixBuf[i];
        const float wetL = (spatialBufL[i] + sideTerm + roomWetBufL[i]) * roomHeadroom * anchorHeadroom + subRecombineL;
        const float wetR = (spatialBufR[i] - sideTerm + roomWetBufR[i]) * roomHeadroom * anchorHeadroom + subRecombineR;

        if (mBypassMix != targetBypassMix) {
            if (mBypassMix < targetBypassMix) {
                mBypassMix = std::min(1.0f, mBypassMix + bypassStep);
            } else {
                mBypassMix = std::max(0.0f, mBypassMix - bypassStep);
            }
            const int lutIdx = std::clamp(
                static_cast<int>(mBypassMix * static_cast<float>(kBypassLutLen - 1) + 0.5f),
                0,
                kBypassLutLen - 1
            );
            const float wetMix = mBypassSinLut[lutIdx];
            const float dryMix = mBypassCosLut[lutIdx];
            buffer[i * 2]     = wetL * wetMix + dryBufL[i] * dryMix;
            buffer[i * 2 + 1] = wetR * wetMix + dryBufR[i] * dryMix;
        } else if (active) {
            buffer[i * 2]     = wetL;
            buffer[i * 2 + 1] = wetR;
        }
    }
}

} // namespace arbiter
