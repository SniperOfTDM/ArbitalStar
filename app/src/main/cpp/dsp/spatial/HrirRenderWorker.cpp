// Copyright (c) 2026 SniperOfTDM. All rights reserved.
// See LICENSE at the repository root.

#include "HrirRenderWorker.h"

#include <algorithm>
#include <chrono>
#include <cmath>
#include <cstring>

#ifndef M_PI
#define M_PI 3.14159265358979323846
#endif

namespace arbiter {

namespace {
constexpr float kWideStereoGain = 0.62f;
// Normalized L2 HRIR distance above which SpatializerNode uses a 12 ms fade instead of 5.33 ms micro-fade (Q2.8)
constexpr float kLargeJumpL2Threshold = 0.65f;

inline float wrap360(float deg) {
    float r = std::fmod(deg, 360.0f);
    return (r < 0.0f) ? (r + 360.0f) : r;
}

// Worker-only biquad coefficient helpers (Stage 1.3, 1.5, 1.6 — zero audio-thread trig!)
RoomEngine::BiquadCoeffs makePeakingBiquad(float sr, float fc, float gainDb, float q) {
    RoomEngine::BiquadCoeffs c;
    if (std::fabs(gainDb) < 0.01f || fc <= 20.0f || fc >= sr * 0.45f) return c;
    const float A = std::pow(10.0f, gainDb / 40.0f);
    const float w0 = 2.0f * static_cast<float>(M_PI) * fc / sr;
    const float alpha = std::sin(w0) / (2.0f * std::max(0.2f, q));
    const float cosW = std::cos(w0);
    const float a0 = 1.0f + alpha / A;
    if (std::fabs(a0) < 1e-6f) return c;
    const float invA0 = 1.0f / a0;
    c.b0 = (1.0f + alpha * A) * invA0;
    c.b1 = (-2.0f * cosW) * invA0;
    c.b2 = (1.0f - alpha * A) * invA0;
    c.a1 = (-2.0f * cosW) * invA0;
    c.a2 = (1.0f - alpha / A) * invA0;
    return c;
}

RoomEngine::BiquadCoeffs makeLowShelfDb(float sr, float fc, float gainDb) {
    RoomEngine::BiquadCoeffs c;
    if (std::fabs(gainDb) < 0.01f || fc <= 20.0f || fc >= sr * 0.42f) return c;
    const float A = std::pow(10.0f, gainDb / 40.0f);
    const float w0 = 2.0f * static_cast<float>(M_PI) * fc / sr;
    const float cosW = std::cos(w0);
    const float sinW = std::sin(w0);
    const float alpha = sinW * 0.70710678f;
    const float twoSqrtAAlpha = 2.0f * std::sqrt(A) * alpha;
    const float a0 = (A + 1.0f) + (A - 1.0f) * cosW + twoSqrtAAlpha;
    if (std::fabs(a0) < 1e-6f) return c;
    const float invA0 = 1.0f / a0;
    c.b0 = (A * ((A + 1.0f) - (A - 1.0f) * cosW + twoSqrtAAlpha)) * invA0;
    c.b1 = (2.0f * A * ((A - 1.0f) - (A + 1.0f) * cosW)) * invA0;
    c.b2 = (A * ((A + 1.0f) - (A - 1.0f) * cosW - twoSqrtAAlpha)) * invA0;
    c.a1 = (-2.0f * ((A - 1.0f) + (A + 1.0f) * cosW)) * invA0;
    c.a2 = ((A + 1.0f) + (A - 1.0f) * cosW - twoSqrtAAlpha) * invA0;
    return c;
}

RoomEngine::BiquadCoeffs makeHighShelfDb(float sr, float fc, float gainDb) {
    RoomEngine::BiquadCoeffs c;
    if (std::fabs(gainDb) < 0.01f || fc <= 40.0f || fc >= sr * 0.44f) return c;
    const float A = std::pow(10.0f, gainDb / 40.0f);
    const float w0 = 2.0f * static_cast<float>(M_PI) * fc / sr;
    const float cosW = std::cos(w0);
    const float sinW = std::sin(w0);
    const float alpha = sinW * 0.70710678f;
    const float twoSqrtAAlpha = 2.0f * std::sqrt(A) * alpha;
    const float a0 = (A + 1.0f) - (A - 1.0f) * cosW + twoSqrtAAlpha;
    if (std::fabs(a0) < 1e-6f) return c;
    const float invA0 = 1.0f / a0;
    c.b0 = (A * ((A + 1.0f) + (A - 1.0f) * cosW + twoSqrtAAlpha)) * invA0;
    c.b1 = (-2.0f * A * ((A - 1.0f) + (A + 1.0f) * cosW)) * invA0;
    c.b2 = (A * ((A + 1.0f) + (A - 1.0f) * cosW - twoSqrtAAlpha)) * invA0;
    c.a1 = (2.0f * ((A - 1.0f) - (A + 1.0f) * cosW)) * invA0;
    c.a2 = ((A + 1.0f) - (A - 1.0f) * cosW - twoSqrtAAlpha) * invA0;
    return c;
}

// Stage 1.3: Parametric spherical-head near-field table at {0.10, 0.25, 0.50, 0.75, 1.00} m
// (documented approximation for sources < 1 m: parallax ITD growth, head-shadow ILD growth, proximity bass)
void sampleNearFieldTable(float distanceM, float& outExtraItdUs, float& outExtraIldDb, float& outBassBoostDb) {
    static constexpr float kDists[5] = {0.10f, 0.25f, 0.50f, 0.75f, 1.00f};
    static constexpr float kItdUs[5] = {260.0f, 180.0f, 95.0f, 40.0f, 0.0f};
    static constexpr float kIldDb[5] = {9.5f, 6.0f, 3.0f, 1.2f, 0.0f};
    static constexpr float kBassDb[5] = {6.5f, 4.5f, 2.5f, 1.0f, 0.0f};

    if (distanceM >= 1.00f) {
        outExtraItdUs = 0.0f;
        outExtraIldDb = 0.0f;
        outBassBoostDb = 0.0f;
        return;
    }
    const float d = std::clamp(distanceM, kDists[0], kDists[4]);
    int seg = 0;
    while (seg < 3 && d > kDists[seg + 1]) ++seg;
    const float t = (d - kDists[seg]) / std::max(1e-5f, kDists[seg + 1] - kDists[seg]);
    outExtraItdUs = kItdUs[seg] + t * (kItdUs[seg + 1] - kItdUs[seg]);
    outExtraIldDb = kIldDb[seg] + t * (kIldDb[seg + 1] - kIldDb[seg]);
    outBassBoostDb = kBassDb[seg] + t * (kBassDb[seg + 1] - kBassDb[seg]);
}

void applyNearFieldToHrir(float* irL, float* irR, int len,
                          float azDeg, float elDeg, float distanceM, int sampleRate) {
    float extraItdUs = 0.0f, extraIldDb = 0.0f, bassDb = 0.0f;
    sampleNearFieldTable(distanceM, extraItdUs, extraIldDb, bassDb);
    if (extraItdUs < 0.5f && extraIldDb < 0.02f) return;

    const float azRad = azDeg * (static_cast<float>(M_PI) / 180.0f);
    const float elRad = elDeg * (static_cast<float>(M_PI) / 180.0f);
    const float lateral = std::clamp(std::cos(elRad) * std::sin(azRad), -1.0f, 1.0f); // +1 right, -1 left

    const float extraItdSamples = (extraItdUs * 1e-6f) * static_cast<float>(sampleRate) * lateral;
    // Delay contralateral ear only (always causal >= 0 shift)
    const float shiftL = std::max(0.0f, extraItdSamples);
    const float shiftR = std::max(0.0f, -extraItdSamples);
    const float gainR = std::pow(10.0f, (0.5f * extraIldDb * lateral) / 20.0f);
    const float gainL = std::pow(10.0f, (-0.5f * extraIldDb * lateral) / 20.0f);

    float tmpL[HrirRenderWorker::kMaxIrLength];
    float tmpR[HrirRenderWorker::kMaxIrLength];
    const int n = std::min(len, HrirRenderWorker::kMaxIrLength);
    std::memcpy(tmpL, irL, static_cast<size_t>(n) * sizeof(float));
    std::memcpy(tmpR, irR, static_cast<size_t>(n) * sizeof(float));

    for (int i = 0; i < n; ++i) {
        irL[i] = HrirInterpolator::sampleSinc8(tmpL, n, static_cast<float>(i) - shiftL) * gainL;
        irR[i] = HrirInterpolator::sampleSinc8(tmpR, n, static_cast<float>(i) - shiftR) * gainR;
    }
}
} // namespace

HrirRenderWorker::HrirRenderWorker() {
    for (int i = 0; i < kSlotCount; ++i) {
        mSlots[i].revLL.fill(0.0f);
        mSlots[i].revLR.fill(0.0f);
        mSlots[i].revRL.fill(0.0f);
        mSlots[i].revRR.fill(0.0f);
        mSlots[i].revLL[kMaxIrLength - 1] = 1.0f;
        mSlots[i].revRR[kMaxIrLength - 1] = 1.0f;
        mSlots[i].taps = 128;
        mSlots[i].gen = 0;
    }
    resetStats();
}

HrirRenderWorker::~HrirRenderWorker() {
    stop();
}

void HrirRenderWorker::start(const HrtfDatabase* dbs,
                             const std::atomic<bool>* slotLoaded,
                             int numDbSlots,
                             std::mutex* dbMutex,
                             RoomEngine* roomEngine) {
    if (mRunning.load(std::memory_order_acquire)) {
        mRoomEngine = roomEngine;
        return;
    }
    mDbs = dbs;
    mSlotLoaded = slotLoaded;
    mNumDbSlots = numDbSlots;
    mDbMutex = dbMutex;
    mRoomEngine = roomEngine;
    mStopRequested.store(false, std::memory_order_release);
    mThreadStarted.store(false, std::memory_order_release);
    mRunning.store(true, std::memory_order_release);
    mThread = std::thread(&HrirRenderWorker::workerLoop, this);
    // Ensure OS has scheduled the worker thread before init() returns
    for (int i = 0; i < 100000 && !mThreadStarted.load(std::memory_order_acquire); ++i) {
        std::this_thread::yield();
    }
}

void HrirRenderWorker::stop() {
    if (!mRunning.exchange(false, std::memory_order_acq_rel)) {
        return;
    }
    mStopRequested.store(true, std::memory_order_release);
    {
        std::lock_guard<std::mutex> lock(mWakeMutex);
    }
    mWakeCv.notify_all();
    {
        std::lock_guard<std::mutex> lock(mIdleMutex);
    }
    mIdleCv.notify_all();
    if (mThread.joinable()) {
        mThread.join();
    }
}

void HrirRenderWorker::submitTargetAudioThread(const TargetParams& params) {
    // Seqlock write: odd seq = write in progress, even seq = consistent snapshot.
    // Single-writer on audio thread or serialized via atomic increment; zero mutex, zero alloc.
    uint64_t seq = mSeqLock.load(std::memory_order_relaxed);
    mSeqLock.store(seq + 1, std::memory_order_release);
    mTargetBox = params;
    mSeqLock.store(seq + 2, std::memory_order_release);
    mTargetGen.fetch_add(1, std::memory_order_release);
}

void HrirRenderWorker::wakeOffAudioThread() {
    mWakePending.store(true, std::memory_order_release);
    if (mWorkerSleeping.load(std::memory_order_acquire)) {
        {
            std::lock_guard<std::mutex> lock(mWakeMutex);
        }
        mWakeCv.notify_one();
    }
}

void HrirRenderWorker::submitTargetAndWake(const TargetParams& params) {
    submitTargetAudioThread(params);
    wakeOffAudioThread();
}

bool HrirRenderWorker::readLatestTarget(TargetParams& outParams, uint64_t& outGen) const {
    for (int attempt = 0; attempt < 16; ++attempt) {
        uint64_t s1 = mSeqLock.load(std::memory_order_acquire);
        if (s1 & 1ULL) {
            std::this_thread::yield();
            continue;
        }
        TargetParams copy = mTargetBox;
        uint64_t gen = mTargetGen.load(std::memory_order_acquire);
        std::atomic_thread_fence(std::memory_order_acquire);
        uint64_t s2 = mSeqLock.load(std::memory_order_acquire);
        if (s1 == s2) {
            outParams = copy;
            outGen = gen;
            return true;
        }
    }
    return false;
}

void HrirRenderWorker::renderImmediateOffAudioThread(const TargetParams& params) {
    std::lock_guard<std::mutex> serLock(mRenderSerializeMutex);
    // Advance mLastRenderedGen to current mTargetGen so any older queued target cannot overwrite
    // this newer synchronous dataset/config render when workerLoop wakes.
    const uint64_t curTargetGen = mTargetGen.load(std::memory_order_acquire);
    renderIntoSlot(params, mSlots[mWorkerSlot], false);
    if (params.updateHrir) {
        mSlots[mWorkerSlot].gen = curTargetGen;
        mWorkerSlot = mMailboxSlot.exchange(mWorkerSlot, std::memory_order_acq_rel);
        mMailboxFresh.store(true, std::memory_order_release);
    }
    if (curTargetGen > mLastRenderedGen.load(std::memory_order_acquire)) {
        mLastRenderedGen.store(curTargetGen, std::memory_order_release);
    }
}

void HrirRenderWorker::waitUntilIdleForBench() {
    const uint64_t target = mTargetGen.load(std::memory_order_acquire);
    if (mLastRenderedGen.load(std::memory_order_acquire) >= target) {
        return;
    }
    mIdleWaiters.fetch_add(1, std::memory_order_acq_rel);
    wakeOffAudioThread();
    {
        std::unique_lock<std::mutex> lock(mIdleMutex);
        mIdleCv.wait_for(lock, std::chrono::milliseconds(50), [&]() {
            return mLastRenderedGen.load(std::memory_order_acquire) >= target ||
                   !mRunning.load(std::memory_order_acquire);
        });
    }
    mIdleWaiters.fetch_sub(1, std::memory_order_acq_rel);
}

const HrirRenderWorker::HrirRenderSlot* HrirRenderWorker::tryAcquireLatestAudioThread(int& inOutAudioSlotIdx) {
    if (!mMailboxFresh.load(std::memory_order_acquire)) {
        return nullptr;
    }
    mMailboxFresh.store(false, std::memory_order_relaxed);
    inOutAudioSlotIdx = mMailboxSlot.exchange(inOutAudioSlotIdx, std::memory_order_acq_rel);
    return &mSlots[inOutAudioSlotIdx];
}

void HrirRenderWorker::renderIntoSlot(const TargetParams& params, HrirRenderSlot& slot, bool countAsWorker) {
    auto t0 = std::chrono::steady_clock::now();

    if (!mDbs || !mSlotLoaded || mNumDbSlots <= 0 || !mDbMutex) {
        return;
    }

    int useSlot = params.datasetSlot;
    uint16_t effTaps = 128;
    uint64_t hrirCalls = 0;

    {
        std::lock_guard<std::mutex> dbLock(*mDbMutex);
        if (useSlot < 0 || useSlot >= mNumDbSlots || !mSlotLoaded[useSlot].load(std::memory_order_acquire)) {
            useSlot = -1;
            for (int s = 0; s < mNumDbSlots; ++s) {
                if (mSlotLoaded[s].load(std::memory_order_acquire)) {
                    useSlot = s;
                    break;
                }
            }
        }
        if (useSlot < 0) return;

        const HrtfDatabase& db = mDbs[useSlot];
        const int sr = std::max(8000, params.sampleRate);

        // Q7 Stage 0: Off-thread RoomEngine state precompute (6-wall IS + 16-line FDN + ISO 9613-1 air abs)
        if (params.updateRoom && mRoomEngine) {
            const HrtfDatabase* wallDb = params.roomParams.earlyReflectionHrtf ? &db : nullptr;
            mRoomEngine->recomputeAndPublishOffAudioThread(
                params.roomParams, params.srcX, params.srcY, params.srcZ, sr, wallDb);
        }

        if (!params.updateHrir) {
            return;
        }

        const float pinnaScale = std::clamp(params.pinnaScale, 0.80f, 1.25f);
        const int dbIrLen = std::clamp(static_cast<int>(db.getIrLength()), 32, kMaxIrLength);
        const double dbSr = static_cast<double>(std::max<uint32_t>(8000, db.getSampleRate()));

        // Q3.3: Exact output tap count (no zero-padding beyond outTaps at 44.1 kHz, full 512 taps at 96 kHz)
        int outTaps = static_cast<int>(std::ceil(static_cast<double>(dbIrLen) * (static_cast<double>(sr) / dbSr) / static_cast<double>(pinnaScale)));
        outTaps = std::clamp(outTaps, 32, kMaxIrLength);
        effTaps = static_cast<uint16_t>(outTaps);

        const float spreadDeg = std::clamp(params.spreadDeg, 0.0f, 60.0f);
        const float wideFrac = std::clamp(spreadDeg / 12.0f, 0.0f, 1.0f);
        const bool wideStereo = (spreadDeg > 0.05f);

        // Zero unused lower region of the time-reversed buffer
        const int startIdx = kMaxIrLength - static_cast<int>(effTaps);
        if (startIdx > 0) {
            std::memset(slot.revLL.data(), 0, static_cast<size_t>(startIdx) * sizeof(float));
            std::memset(slot.revLR.data(), 0, static_cast<size_t>(startIdx) * sizeof(float));
            std::memset(slot.revRL.data(), 0, static_cast<size_t>(startIdx) * sizeof(float));
            std::memset(slot.revRR.data(), 0, static_cast<size_t>(startIdx) * sizeof(float));
        }

        const auto repMode = static_cast<HrirRepresentationMode>(params.hrirRepMode);
        const auto interpMode = static_cast<HrtfInterpolationMode>(params.hrtfInterpMode);
        const bool useNearField = (params.nearFieldEnabled != 0) && (params.sourceDistanceM < 0.995f);

        if (wideStereo) {
            const float dualGain = 0.50f + (kWideStereoGain - 0.50f) * wideFrac;
            const float elRad = params.elevationDeg * (static_cast<float>(M_PI) / 180.0f);
            const float effSpread = spreadDeg * std::max(0.0f, std::cos(elRad));
            const float azL = wrap360(params.azimuthDeg - effSpread);
            const float azR = wrap360(params.azimuthDeg + effSpread);

            db.getInterpolatedHrir(azL, params.elevationDeg, mTempL.data(), mTempR.data(), effTaps, sr, pinnaScale, repMode, interpMode);
            if (useNearField) {
                applyNearFieldToHrir(mTempL.data(), mTempR.data(), effTaps, azL, params.elevationDeg, params.sourceDistanceM, sr);
            }
            for (int k = 0; k < static_cast<int>(effTaps); ++k) {
                const int rev = static_cast<int>(effTaps) - 1 - k;
                slot.revLL[startIdx + k] = mTempL[rev] * dualGain;
                slot.revLR[startIdx + k] = mTempR[rev] * dualGain;
            }

            db.getInterpolatedHrir(azR, params.elevationDeg, mTempL.data(), mTempR.data(), effTaps, sr, pinnaScale, repMode, interpMode);
            if (useNearField) {
                applyNearFieldToHrir(mTempL.data(), mTempR.data(), effTaps, azR, params.elevationDeg, params.sourceDistanceM, sr);
            }
            for (int k = 0; k < static_cast<int>(effTaps); ++k) {
                const int rev = static_cast<int>(effTaps) - 1 - k;
                slot.revRL[startIdx + k] = mTempL[rev] * dualGain;
                slot.revRR[startIdx + k] = mTempR[rev] * dualGain;
            }
            hrirCalls = 2;
        } else {
            db.getInterpolatedHrir(params.azimuthDeg, params.elevationDeg, mTempL.data(), mTempR.data(), effTaps, sr, pinnaScale, repMode, interpMode);
            if (useNearField) {
                applyNearFieldToHrir(mTempL.data(), mTempR.data(), effTaps, params.azimuthDeg, params.elevationDeg, params.sourceDistanceM, sr);
            }
            for (int k = 0; k < static_cast<int>(effTaps); ++k) {
                const int rev = static_cast<int>(effTaps) - 1 - k;
                const float lTap = mTempL[rev] * 0.5f;
                const float rTap = mTempR[rev] * 0.5f;
                slot.revLL[startIdx + k] = lTap;
                slot.revRL[startIdx + k] = lTap;
                slot.revLR[startIdx + k] = rTap;
                slot.revRR[startIdx + k] = rTap;
            }
            hrirCalls = 1;
        }

        // Stage 1.3: Precompute near-field proximity bass low-shelf @ 260 Hz (zero audio-thread trig)
        if (useNearField) {
            float dummyItd = 0.0f, dummyIld = 0.0f, bassDb = 0.0f;
            sampleNearFieldTable(params.sourceDistanceM, dummyItd, dummyIld, bassDb);
            slot.nearFieldShelf = makeLowShelfDb(static_cast<float>(sr), 260.0f, bassDb);
            slot.nearFieldShelfActive = (bassDb > 0.05f) ? 1 : 0;
        } else {
            slot.nearFieldShelf = {};
            slot.nearFieldShelfActive = 0;
        }

        // Stage 1.5: Elevation-dependent pinna notch biquad (6 kHz @ 0 deg, 9 kHz @ +90 deg, 4.5 kHz @ -45 deg, Q=4.0)
        if (params.pinnaNotchEnabled != 0) {
            const float elNorm = std::clamp(params.elevationDeg / 90.0f, -1.0f, 1.0f);
            const float notchFreq = std::clamp(6000.0f + 3000.0f * elNorm, 2500.0f, static_cast<float>(sr) * 0.44f);
            const float notchDepthDb = std::clamp(3.0f + 5.0f * elNorm, 2.0f, 8.0f);
            slot.pinnaNotch = makePeakingBiquad(static_cast<float>(sr), notchFreq, -notchDepthDb, 4.0f);
            slot.pinnaNotchActive = 1;
        } else {
            slot.pinnaNotch = {};
            slot.pinnaNotchActive = 0;
        }

        // Stage 1.6: Elevation-aware HF shelf (+/- 2 dB @ 4 kHz) & rear-hemisphere micro-tilt (-1.5 dB @ 3 kHz)
        if (params.elevationEqEnabled != 0) {
            const float elNorm = std::clamp(params.elevationDeg / 90.0f, -1.0f, 1.0f);
            const float shelfDb = 2.0f * elNorm;
            slot.elevationEq = makeHighShelfDb(static_cast<float>(sr), 4000.0f, shelfDb);
            slot.elevationEqActive = (std::fabs(shelfDb) > 0.02f) ? 1 : 0;
        } else {
            slot.elevationEq = {};
            slot.elevationEqActive = 0;
        }

        if (params.frontBackEqEnabled != 0) {
            const float az = wrap360(params.azimuthDeg);
            float rear = 0.0f;
            if (az > 90.0f && az < 270.0f) {
                rear = 1.0f - std::fabs(az - 180.0f) / 90.0f;
            }
            const float rearDb = -1.5f * rear;
            slot.frontBackEq = makeHighShelfDb(static_cast<float>(sr), 3000.0f, rearDb);
            slot.frontBackEqActive = (std::fabs(rearDb) > 0.02f) ? 1 : 0;
        } else {
            slot.frontBackEq = {};
            slot.frontBackEqActive = 0;
        }
    }

    // Q7 Stage 5.2: Phase/ITD-align incoming pack's HRIR to outgoing pack on dataset hot-swap
    // so the 24 ms / 120 ms crossfade never produces mid-fade comb filtering from onset/ITD mismatch,
    // and retain the common onset shift for the active dataset generation so subsequent direction
    // updates remain phase-continuous without snapping back to an unaligned onset.
    if (mHasPrevRender) {
        const int maxLen = static_cast<int>(kMaxIrLength);
        const int curLen = static_cast<int>(effTaps);
        auto shiftSlotByLags = [&](float lagL, float lagR) {
            float curLL[kMaxIrLength]{}, curLR[kMaxIrLength]{};
            float curRL[kMaxIrLength]{}, curRR[kMaxIrLength]{};
            for (int k = 0; k < curLen; ++k) {
                curLL[k] = slot.revLL[maxLen - 1 - k];
                curLR[k] = slot.revLR[maxLen - 1 - k];
                curRL[k] = slot.revRL[maxLen - 1 - k];
                curRR[k] = slot.revRR[maxLen - 1 - k];
            }
            auto shiftReversed = [&](const float* fwdSrc, std::array<float, kMaxIrLength>& revDst, float lag) {
                for (int k = 0; k < curLen; ++k) {
                    revDst[maxLen - 1 - k] = HrirInterpolator::sampleSinc8(fwdSrc, curLen, static_cast<float>(k) + lag);
                }
            };
            if (std::fabs(lagL) > 0.05f && std::fabs(lagL) <= 64.0f) {
                shiftReversed(curLL, slot.revLL, lagL);
                shiftReversed(curRL, slot.revRL, lagL);
            }
            if (std::fabs(lagR) > 0.05f && std::fabs(lagR) <= 64.0f) {
                shiftReversed(curLR, slot.revLR, lagR);
                shiftReversed(curRR, slot.revRR, lagR);
            }
        };

        if (params.isDatasetSwap != 0 && params.datasetGen != mAlignedDatasetGen) {
            float prevL[kMaxIrLength]{}, prevR[kMaxIrLength]{};
            float curLL[kMaxIrLength]{}, curRR[kMaxIrLength]{};
            for (int k = 0; k < maxLen; ++k) {
                prevL[k] = mPrevRenderLL[maxLen - 1 - k];
                prevR[k] = mPrevRenderRR[maxLen - 1 - k];
            }
            for (int k = 0; k < curLen; ++k) {
                curLL[k] = slot.revLL[maxLen - 1 - k];
                curRR[k] = slot.revRR[maxLen - 1 - k];
            }
            const int cmpLen = std::min(maxLen, std::max(curLen, 256));
            const float lagL = estimateFractionalLag(prevL, curLL, cmpLen, 64);
            const float lagR = estimateFractionalLag(prevR, curRR, cmpLen, 64);
            mAlignedCommonLag = std::clamp(0.5f * (lagL + lagR), -64.0f, 64.0f);
            mAlignedDatasetGen = params.datasetGen;
            shiftSlotByLags(lagL, lagR);
        } else if (params.datasetGen == mAlignedDatasetGen && std::fabs(mAlignedCommonLag) > 0.05f) {
            shiftSlotByLags(mAlignedCommonLag, mAlignedCommonLag);
        }
    }

    // Q2.8: Detect large HRIR jumps (||new - old||_2 / ||old||_2 > threshold) for 12 ms smooth fade
    uint8_t largeJump = 0;
    if (mHasPrevRender) {
        double diffSq = 0.0;
        double refSq = 0.0;
        for (int k = kMaxIrLength - static_cast<int>(effTaps); k < kMaxIrLength; ++k) {
            double dl = static_cast<double>(slot.revLL[k] - mPrevRenderLL[k]);
            double dr = static_cast<double>(slot.revRR[k] - mPrevRenderRR[k]);
            diffSq += dl * dl + dr * dr;
            refSq += static_cast<double>(mPrevRenderLL[k]) * mPrevRenderLL[k]
                   + static_cast<double>(mPrevRenderRR[k]) * mPrevRenderRR[k];
        }
        if (refSq > 1e-8 && std::sqrt(diffSq / refSq) > static_cast<double>(kLargeJumpL2Threshold)) {
            largeJump = 1;
        }
    }
    mPrevRenderLL = slot.revLL;
    mPrevRenderRR = slot.revRR;
    mHasPrevRender = true;

    slot.taps = effTaps;
    slot.isDatasetSwap = params.isDatasetSwap;
    slot.isLargeJump = largeJump;
    slot.sampleRate = params.sampleRate;
    slot.datasetSlot = useSlot;
    slot.datasetGen = params.datasetGen;

    if (countAsWorker) {
        auto t1 = std::chrono::steady_clock::now();
        uint32_t us = static_cast<uint32_t>(
            std::chrono::duration_cast<std::chrono::microseconds>(t1 - t0).count());
        uint32_t bucket = std::min<uint32_t>(us / 10u, static_cast<uint32_t>(kHistBuckets - 1));
        mComputeHist[bucket].fetch_add(1, std::memory_order_relaxed);
        mTotalRenders.fetch_add(1, std::memory_order_relaxed);
        mTotalHrirCalls.fetch_add(hrirCalls, std::memory_order_relaxed);
        uint32_t prevMax = mMaxComputeUs.load(std::memory_order_relaxed);
        while (us > prevMax && !mMaxComputeUs.compare_exchange_weak(prevMax, us, std::memory_order_relaxed)) {}
    }
}

void HrirRenderWorker::workerLoop() {
    mThreadStarted.store(true, std::memory_order_release);
    uint64_t lastGen = mLastRenderedGen.load(std::memory_order_acquire);
    int idleSpins = 0;

    while (!mStopRequested.load(std::memory_order_acquire)) {
        const uint64_t curTargetGen = mTargetGen.load(std::memory_order_acquire);
        const uint64_t alreadyRendered = mLastRenderedGen.load(std::memory_order_acquire);
        if (alreadyRendered > lastGen) {
            lastGen = alreadyRendered;
        }
        if (curTargetGen > lastGen) {
            idleSpins = 0;
            mWakePending.store(false, std::memory_order_relaxed);
            TargetParams params;
            uint64_t readGen = curTargetGen;
            if (readLatestTarget(params, readGen)) {
                std::lock_guard<std::mutex> serLock(mRenderSerializeMutex);
                renderIntoSlot(params, mSlots[mWorkerSlot], true);
                if (params.updateHrir) {
                    mSlots[mWorkerSlot].gen = readGen;
                    mWorkerSlot = mMailboxSlot.exchange(mWorkerSlot, std::memory_order_acq_rel);
                    mMailboxFresh.store(true, std::memory_order_release);
                }
                lastGen = readGen;
                mLastRenderedGen.store(lastGen, std::memory_order_release);
                if (mIdleWaiters.load(std::memory_order_acquire) > 0) {
                    {
                        std::lock_guard<std::mutex> lock(mIdleMutex);
                    }
                    mIdleCv.notify_all();
                }
            }
            continue;
        }

        if (mWakePending.exchange(false, std::memory_order_acq_rel)) {
            idleSpins = 0;
            std::this_thread::yield();
            continue;
        }

        // Keep CPU overhead near zero: brief 4-yield window, then park cleanly on condvar
        if (++idleSpins < 4) {
            std::this_thread::yield();
        } else {
            std::unique_lock<std::mutex> lock(mWakeMutex);
            mWorkerSleeping.store(true, std::memory_order_release);
            mWakeCv.wait_for(lock, std::chrono::milliseconds(4), [&]() {
                return mStopRequested.load(std::memory_order_acquire) ||
                       mWakePending.load(std::memory_order_acquire) ||
                       mTargetGen.load(std::memory_order_acquire) != lastGen;
            });
            mWorkerSleeping.store(false, std::memory_order_release);
            if (mWakePending.exchange(false, std::memory_order_acq_rel)) {
                idleSpins = 0;
            }
        }
    }
}

HrirRenderWorker::WorkerStats HrirRenderWorker::getStats() const {
    WorkerStats s;
    s.totalRenders = mTotalRenders.load(std::memory_order_relaxed);
    s.totalHrirCalls = mTotalHrirCalls.load(std::memory_order_relaxed);
    s.maxComputeUs = static_cast<double>(mMaxComputeUs.load(std::memory_order_relaxed));
    if (s.totalRenders > 0) {
        const uint64_t targetRank = std::max<uint64_t>(
            1, static_cast<uint64_t>(std::ceil(0.99 * static_cast<double>(s.totalRenders))));
        uint64_t acc = 0;
        for (int i = 0; i < kHistBuckets; ++i) {
            acc += mComputeHist[i].load(std::memory_order_relaxed);
            if (acc >= targetRank) {
                s.p99ComputeUs = static_cast<double>(i * 10 + 5);
                break;
            }
        }
    }
    return s;
}

void HrirRenderWorker::resetStats() {
    for (int i = 0; i < kHistBuckets; ++i) {
        mComputeHist[i].store(0, std::memory_order_relaxed);
    }
    mTotalRenders.store(0, std::memory_order_relaxed);
    mTotalHrirCalls.store(0, std::memory_order_relaxed);
    mMaxComputeUs.store(0, std::memory_order_relaxed);
}

float HrirRenderWorker::estimateFractionalLag(const float* refIr, const float* targetIr, int len, int maxLag) {
    if (!refIr || !targetIr || len <= 4) return 0.0f;
    const int clampedMax = std::clamp(maxLag, 1, std::min(64, len - 2));
    double corrs[129]{};
    int bestIdx = clampedMax;
    double bestVal = -1e30;
    for (int lag = -clampedMax; lag <= clampedMax; ++lag) {
        double c = 0.0;
        const int iStart = std::max(0, -lag);
        const int iEnd = std::min(len, len - lag);
        for (int i = iStart; i < iEnd; ++i) {
            c += static_cast<double>(refIr[i]) * static_cast<double>(targetIr[i + lag]);
        }
        const int idx = lag + clampedMax;
        corrs[idx] = c;
        if (c > bestVal) {
            bestVal = c;
            bestIdx = idx;
        }
    }
    double fracLag = static_cast<double>(bestIdx - clampedMax);
    if (bestIdx > 0 && bestIdx < clampedMax * 2) {
        const double y0 = corrs[bestIdx - 1];
        const double y1 = corrs[bestIdx];
        const double y2 = corrs[bestIdx + 1];
        const double denom = y0 - 2.0 * y1 + y2;
        if (std::abs(denom) > 1e-12) {
            const double delta = 0.5 * (y0 - y2) / denom;
            if (std::abs(delta) <= 1.0) fracLag += delta;
        }
    }
    return static_cast<float>(fracLag);
}

void HrirRenderWorker::alignHrirPairToReference(const float* refL, const float* refR, int refLen,
                                                float* inOutL, float* inOutR, int len,
                                                float* outLagL, float* outLagR) {
    if (!refL || !refR || !inOutL || !inOutR || len <= 4 || refLen <= 4) return;
    const int n = std::min(len, static_cast<int>(kMaxIrLength));
    const int cmpLen = std::min(refLen, n);
    const float lagL = estimateFractionalLag(refL, inOutL, cmpLen, 64);
    const float lagR = estimateFractionalLag(refR, inOutR, cmpLen, 64);
    if (outLagL) *outLagL = lagL;
    if (outLagR) *outLagR = lagR;

    float tmpL[kMaxIrLength]{};
    float tmpR[kMaxIrLength]{};
    std::memcpy(tmpL, inOutL, static_cast<size_t>(n) * sizeof(float));
    std::memcpy(tmpR, inOutR, static_cast<size_t>(n) * sizeof(float));
    for (int i = 0; i < n; ++i) {
        inOutL[i] = HrirInterpolator::sampleSinc8(tmpL, n, static_cast<float>(i) + lagL);
        inOutR[i] = HrirInterpolator::sampleSinc8(tmpR, n, static_cast<float>(i) + lagR);
    }
}

} // namespace arbiter
