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
    renderIntoSlot(params, mSlots[mWorkerSlot], false);
    if (params.updateHrir) {
        mSlots[mWorkerSlot].gen = mLastRenderedGen.load(std::memory_order_acquire);
        mWorkerSlot = mMailboxSlot.exchange(mWorkerSlot, std::memory_order_acq_rel);
        mMailboxFresh.store(true, std::memory_order_release);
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

        if (wideStereo) {
            const float dualGain = 0.50f + (kWideStereoGain - 0.50f) * wideFrac;
            const float elRad = params.elevationDeg * (static_cast<float>(M_PI) / 180.0f);
            const float effSpread = spreadDeg * std::max(0.0f, std::cos(elRad));
            const float azL = wrap360(params.azimuthDeg - effSpread);
            const float azR = wrap360(params.azimuthDeg + effSpread);

            db.getInterpolatedHrir(azL, params.elevationDeg, mTempL.data(), mTempR.data(), effTaps, sr, pinnaScale);
            for (int k = 0; k < static_cast<int>(effTaps); ++k) {
                const int rev = static_cast<int>(effTaps) - 1 - k;
                slot.revLL[startIdx + k] = mTempL[rev] * dualGain;
                slot.revLR[startIdx + k] = mTempR[rev] * dualGain;
            }

            db.getInterpolatedHrir(azR, params.elevationDeg, mTempL.data(), mTempR.data(), effTaps, sr, pinnaScale);
            for (int k = 0; k < static_cast<int>(effTaps); ++k) {
                const int rev = static_cast<int>(effTaps) - 1 - k;
                slot.revRL[startIdx + k] = mTempL[rev] * dualGain;
                slot.revRR[startIdx + k] = mTempR[rev] * dualGain;
            }
            hrirCalls = 2;
        } else {
            db.getInterpolatedHrir(params.azimuthDeg, params.elevationDeg, mTempL.data(), mTempR.data(), effTaps, sr, pinnaScale);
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

} // namespace arbiter
