// Copyright (c) 2026 SniperOfTDM. All rights reserved.
// See LICENSE at the repository root.

#pragma once

#include "HrtfDatabase.h"
#include "RoomEngine.h"
#include <array>
#include <atomic>
#include <condition_variable>
#include <cstdint>
#include <mutex>
#include <thread>

namespace arbiter {

/**
 * Off-thread HRIR synthesis worker with a wait-free 3-slot triple buffer.
 *
 * Threading contract (100% wait-free & allocation-free on audio thread):
 * - Audio thread publishes target parameters via a lock-free seqlock mailbox (no mutex, no syscall).
 * - Audio thread claims the latest rendered slot via a single atomic exchange on `mMailboxSlot`
 *   and never waits, locks, allocates, or accesses `HrtfDatabase`.
 * - Worker thread owns `mWorkerSlot` exclusively while synthesizing the 2x2 time-reversed HRIR
 *   matrix, then publishes it via `mMailboxSlot.exchange(mWorkerSlot, acq_rel)`.
 * - Dataset hot-swaps synchronize ONLY with the worker thread via `mDbMutex` (never the audio thread).
 */
class HrirRenderWorker {
public:
    static constexpr int kSlotCount = 3;
    static constexpr int kMaxIrLength = 512;

    struct TargetParams {
        float azimuthDeg = 0.0f;
        float elevationDeg = 0.0f;
        float pinnaScale = 1.0f;
        float spreadDeg = 30.0f;
        int32_t sampleRate = 48000;
        int32_t datasetSlot = 0;
        uint32_t datasetGen = 0;
        uint8_t isDatasetSwap = 0;
        uint8_t updateHrir = 1;
        uint8_t updateRoom = 0;
        uint8_t hrirRepMode = 0;     // HrirRepresentationMode (0=Raw, 1=MinimumPhase)
        uint8_t hrtfInterpMode = 0;  // HrtfInterpolationMode (0=ComplexBarycentric, 1=MagnitudeItdBarycentric)
        uint8_t nearFieldEnabled = 0;
        uint8_t pinnaNotchEnabled = 0;
        uint8_t elevationEqEnabled = 0;
        uint8_t frontBackEqEnabled = 0;
        float sourceDistanceM = 1.5f;
        float srcX = 0.0f;
        float srcY = 0.0f;
        float srcZ = -1.5f;
        RoomParams roomParams{};
    };

    struct alignas(64) HrirRenderSlot {
        alignas(64) std::array<float, kMaxIrLength> revLL{};
        alignas(64) std::array<float, kMaxIrLength> revLR{};
        alignas(64) std::array<float, kMaxIrLength> revRL{};
        alignas(64) std::array<float, kMaxIrLength> revRR{};
        uint16_t taps = 128;
        uint8_t isDatasetSwap = 0;
        uint8_t isLargeJump = 0;
        // Stage 1.3, 1.5, 1.6 worker-precomputed biquads (zero audio-thread trig!)
        uint8_t nearFieldShelfActive = 0;
        uint8_t pinnaNotchActive = 0;
        uint8_t elevationEqActive = 0;
        uint8_t frontBackEqActive = 0;
        RoomEngine::BiquadCoeffs nearFieldShelf{};
        RoomEngine::BiquadCoeffs pinnaNotch{};
        RoomEngine::BiquadCoeffs elevationEq{};
        RoomEngine::BiquadCoeffs frontBackEq{};
        int32_t sampleRate = 48000;
        int32_t datasetSlot = 0;
        uint32_t datasetGen = 0;
        uint64_t gen = 0;
    };

    struct WorkerStats {
        uint64_t totalRenders = 0;
        uint64_t totalHrirCalls = 0;
        double p99ComputeUs = 0.0;
        double maxComputeUs = 0.0;
    };

    HrirRenderWorker();
    ~HrirRenderWorker();

    HrirRenderWorker(const HrirRenderWorker&) = delete;
    HrirRenderWorker& operator=(const HrirRenderWorker&) = delete;

    // Binds the worker to SpatializerNode's database slots and starts the background thread.
    void start(const HrtfDatabase* dbs,
               const std::atomic<bool>* slotLoaded,
               int numDbSlots,
               std::mutex* dbMutex,
               RoomEngine* roomEngine = nullptr);
    void stop();

    // Lock-free target submission callable from audio thread (never blocks, never allocates).
    void submitTargetAudioThread(const TargetParams& params);

    // Non-audio-thread fast wakeup (only locks mWakeMutex if worker is currently asleep; zero alloc)
    void wakeOffAudioThread();

    // Non-audio-thread submission that also wakes the worker immediately.
    void submitTargetAndWake(const TargetParams& params);

    // Synchronously renders `params` on the calling non-audio thread and publishes it into the
    // triple buffer (used at init / configure / dataset swap so block 0 has valid HRIRs immediately).
    void renderImmediateOffAudioThread(const TargetParams& params);

    // Blocks the calling non-audio thread (e.g. deterministic host benchmark) until the worker
    // finishes rendering the latest submitted target. Never call from the audio thread.
    void waitUntilIdleForBench();

    // Audio-thread wait-free check & slot claim.
    bool hasLatestAudioThread() const {
        return mMailboxFresh.load(std::memory_order_acquire);
    }
    const HrirRenderSlot* tryAcquireLatestAudioThread(int& inOutAudioSlotIdx);

    // Returns pointer to the audio thread's currently owned slot.
    const HrirRenderSlot* getSlot(int slotIdx) const {
        return &mSlots[(slotIdx >= 0 && slotIdx < kSlotCount) ? slotIdx : 0];
    }

    int getInitialAudioSlotIndex() const { return 2; }
    uint64_t getPublishedGen() const { return mLastRenderedGen.load(std::memory_order_acquire); }

    WorkerStats getStats() const;
    void resetStats();

    // Q7 Stage 5.2: Worker-side common ITD / onset phase alignment for comb-free HRTF pack crossfades
    static float estimateFractionalLag(const float* refIr, const float* targetIr, int len, int maxLag = 64);
    static void alignHrirPairToReference(const float* refL, const float* refR, int refLen,
                                         float* inOutL, float* inOutR, int len,
                                         float* outLagL = nullptr, float* outLagR = nullptr);

private:
    void workerLoop();
    void renderIntoSlot(const TargetParams& params, HrirRenderSlot& slot, bool countAsWorker);
    bool readLatestTarget(TargetParams& outParams, uint64_t& outGen) const;

    const HrtfDatabase* mDbs = nullptr;
    const std::atomic<bool>* mSlotLoaded = nullptr;
    int mNumDbSlots = 0;
    std::mutex* mDbMutex = nullptr;
    RoomEngine* mRoomEngine = nullptr;

    // Pre-allocated triple buffer: slot 0 = worker write, slot 1 = mailbox, slot 2 = audio read
    HrirRenderSlot mSlots[kSlotCount]{};
    int mWorkerSlot = 0;
    std::atomic<int> mMailboxSlot{1};
    std::atomic<bool> mMailboxFresh{false};

    // Lock-free seqlock target mailbox (audio thread / UI -> worker)
    mutable std::atomic<uint64_t> mSeqLock{0};
    TargetParams mTargetBox{};
    std::atomic<uint64_t> mTargetGen{0};
    std::atomic<uint64_t> mLastRenderedGen{0};

    // Pre-allocated worker-only scratch buffers (zero heap allocation in worker loop)
    std::array<float, kMaxIrLength> mTempL{};
    std::array<float, kMaxIrLength> mTempR{};
    std::array<float, kMaxIrLength> mPrevRenderLL{};
    std::array<float, kMaxIrLength> mPrevRenderRR{};
    bool mHasPrevRender = false;
    uint32_t mAlignedDatasetGen = 0;
    float mAlignedCommonLag = 0.0f;

    // Worker compute-time histogram (10 us buckets, 0..2550+ us)
    static constexpr int kHistBuckets = 256;
    std::atomic<uint32_t> mComputeHist[kHistBuckets]{};
    std::atomic<uint64_t> mTotalRenders{0};
    std::atomic<uint64_t> mTotalHrirCalls{0};
    std::atomic<uint32_t> mMaxComputeUs{0};

    std::thread mThread;
    std::atomic<bool> mRunning{false};
    std::atomic<bool> mThreadStarted{false};
    std::atomic<bool> mStopRequested{false};
    std::atomic<bool> mWorkerSleeping{false};
    std::atomic<bool> mWakePending{false};
    std::mutex mWakeMutex;
    std::condition_variable mWakeCv;
    std::mutex mIdleMutex;
    std::condition_variable mIdleCv;
    std::atomic<int> mIdleWaiters{0};
    std::mutex mRenderSerializeMutex; // Serializes immediate off-thread render vs worker thread only
};

} // namespace arbiter
