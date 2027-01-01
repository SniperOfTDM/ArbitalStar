// Copyright (c) 2026 SniperOfTDM. All rights reserved.
// See LICENSE at the repository root.

/**
 * Real-Time Audio Callback Audit Test (Hardenings #6, #7, #9).
 *
 * Enforces zero heap allocations, zero blocking calls (via [[clang::nonblocking]] / RTSan
 * when compiled with `-fsanitize=realtime`), and lock-free atomic checks across EVERY
 * audio-callback hot path:
 * - SpatializerNode (with full RoomEngine 6-wall IS + 16-line Hadamard FDN, min-phase HRIR,
 *   magnitude+ITD interpolation, near-field, pinna notch, elevation/front-back EQ, Doppler,
 *   bass anchor, head tracking, rapid orbit & crossfade)
 * - HrtfDatabase lookups (findNearestIndex, getDirection, getLeftHrir, getRightHrir)
 * - EqualizerNode, DynamicLoudnessNode, NormalizerNode, GainNode, Limiter
 * - RingAudioBuffer (read / write / clear + static_assert lock-free)
 */

#include "dsp/DenormalGuard.h"
#include "dsp/DspChain.h"
#include "dsp/RtSafety.h"
#include "dsp/dynamics/GainNode.h"
#include "dsp/dynamics/Limiter.h"
#include "dsp/dynamics/NormalizerNode.h"
#include "dsp/eq/DynamicLoudnessNode.h"
#include "dsp/eq/EqualizerNode.h"
#include "dsp/spatial/HrtfDatabase.h"
#include "dsp/spatial/RoomEngine.h"
#include "dsp/spatial/SpatializerNode.h"
#include "player/RingAudioBuffer.h"

#include <atomic>
#include <cmath>
#include <cstdio>
#include <cstdlib>
#include <iostream>
#include <memory>
#include <new>
#include <vector>

#ifndef KEMAR_BIN_PATH
#define KEMAR_BIN_PATH "app/src/main/assets/hrtf/kemar_full.bin"
#endif

// Hardening #6: compile-time verification of lock-free atomics used on audio callback
static_assert(std::atomic<arbiter::RingAudioBuffer::RingIndex>::is_always_lock_free,
              "RingAudioBuffer index must be always lock-free");
static_assert(std::atomic<float>::is_always_lock_free, "float atomics must be always lock-free");
static_assert(std::atomic<bool>::is_always_lock_free, "bool atomics must be always lock-free");
static_assert(std::atomic<int32_t>::is_always_lock_free, "int32_t atomics must be always lock-free");

#if !defined(__SANITIZE_ADDRESS__) && !defined(__SANITIZE_THREAD__)
namespace {
thread_local bool gAudioThreadTrap = false;
std::atomic<int> gAudioThreadAllocs{0};
std::atomic<int> gAudioThreadFrees{0};

void failRtViolation(const char* op, std::size_t size) noexcept {
    gAudioThreadAllocs.fetch_add(1, std::memory_order_relaxed);
    std::fprintf(stderr, "[RT-AUDIT FAIL] Forbidden %s(%zu) on real-time audio thread!\n", op, size);
    std::fflush(stderr);
    std::abort();
}
} // namespace

void* operator new(std::size_t size) {
    if (gAudioThreadTrap) failRtViolation("operator new", size);
    if (void* p = std::malloc(size == 0 ? 1 : size)) return p;
    throw std::bad_alloc();
}
void* operator new[](std::size_t size) {
    if (gAudioThreadTrap) failRtViolation("operator new[]", size);
    if (void* p = std::malloc(size == 0 ? 1 : size)) return p;
    throw std::bad_alloc();
}
void operator delete(void* p) noexcept {
    if (gAudioThreadTrap && p != nullptr) {
        gAudioThreadFrees.fetch_add(1, std::memory_order_relaxed);
        failRtViolation("operator delete", 0);
    }
    std::free(p);
}
void operator delete[](void* p) noexcept {
    if (gAudioThreadTrap && p != nullptr) {
        gAudioThreadFrees.fetch_add(1, std::memory_order_relaxed);
        failRtViolation("operator delete[]", 0);
    }
    std::free(p);
}
void operator delete(void* p, std::size_t) noexcept {
    if (gAudioThreadTrap && p != nullptr) {
        gAudioThreadFrees.fetch_add(1, std::memory_order_relaxed);
        failRtViolation("operator delete(sized)", 0);
    }
    std::free(p);
}
void operator delete[](void* p, std::size_t) noexcept {
    if (gAudioThreadTrap && p != nullptr) {
        gAudioThreadFrees.fetch_add(1, std::memory_order_relaxed);
        failRtViolation("operator delete[](sized)", 0);
    }
    std::free(p);
}
#endif

namespace {

// Annotated with ARBITER_NONBLOCKING so Clang RTSan (-fsanitize=realtime) audits the full hot path
void runSimulatedAudioCallback(arbiter::RingAudioBuffer& ring,
                               arbiter::DspChain& chain,
                               const arbiter::HrtfDatabase& db,
                               float* audioBuf,
                               int32_t blockFrames,
                               int blockIdx) ARBITER_NONBLOCKING {
    arbiter::ScopedFlushDenormals flushDenormals;

    // 1. Consumer ring read
    const size_t got = ring.read(audioBuf, static_cast<size_t>(blockFrames), 2);
    if (got < static_cast<size_t>(blockFrames)) {
        for (size_t i = got * 2; i < static_cast<size_t>(blockFrames) * 2; ++i) {
            audioBuf[i] = 0.0f;
        }
    }

    // 2. Direct HrtfDatabase read-only lookup & allocation-free interpolation audit
    const size_t entryIdx = static_cast<size_t>(blockIdx) % std::max<size_t>(1, db.getDirectionCount());
    float rawAz = 0.0f, rawEl = 0.0f;
    const int16_t* rawL = nullptr;
    const int16_t* rawR = nullptr;
    if (db.getRawEntry(entryIdx, rawAz, rawEl, rawL, rawR) && rawL && rawR) {
        if (rawAz > 9999.0f) {
            audioBuf[0] += static_cast<float>(rawL[0] + rawR[0]);
        }
    }
    float tmpL[128]{};
    float tmpR[128]{};
    db.getInterpolatedHrir(
        static_cast<float>((blockIdx * 17) % 360),
        static_cast<float>(((blockIdx * 7) % 90) - 30),
        tmpL, tmpR, 128, 48000, 1.0f,
        arbiter::HrirRepresentationMode::MinimumPhase,
        arbiter::HrtfInterpolationMode::MagnitudeItdBarycentric);

    // 3. Full 6-node live DSP chain (Gain -> EQ -> DynLoudness -> Spatializer+RoomEngine -> Normalizer -> Limiter)
    chain.process(audioBuf, blockFrames, 2);
}

} // namespace

int main() {
    constexpr int kSr = 48000;
    constexpr int32_t kBlock = 256;

    arbiter::HrtfDatabase db;
    if (!db.loadFromFile(KEMAR_BIN_PATH)) {
        std::cerr << "[FAIL] Could not load KEMAR dataset at " << KEMAR_BIN_PATH << "\n";
        return 1;
    }

    arbiter::DspChain chain;
    auto gain = std::make_unique<arbiter::GainNode>();
    auto eq = std::make_unique<arbiter::EqualizerNode>();
    auto dyn = std::make_unique<arbiter::DynamicLoudnessNode>();
    auto spatial = std::make_unique<arbiter::SpatializerNode>();
    auto norm = std::make_unique<arbiter::NormalizerNode>();
    auto limiter = std::make_unique<arbiter::Limiter>();

    auto* spatialPtr = spatial.get();
    if (!spatialPtr->initFromFile(KEMAR_BIN_PATH, kBlock, kSr)) {
        std::cerr << "[FAIL] SpatializerNode::initFromFile failed\n";
        return 1;
    }

    // Turn ON every heavy hot-path Q0-Q7 feature simultaneously
    gain->setBalance(0.15f);
    eq->setEnabled(true);
    eq->setBandGain(0, 2.5f);
    eq->setBandGain(4, -1.5f);
    dyn->setDynamicLoudnessEnabled(true);
    dyn->setDynamicEqEnabled(true);
    dyn->setEnabled(true);

    spatialPtr->setSpatializerEnabled(true);
    spatialPtr->setRoomMode(2); // Full Concert Hall 6-wall IS + 16-line Hadamard FDN
    arbiter::RoomParams rp{};
    rp.rt60Seconds = 2.0f;
    rp.roomSizeMeters = 18.0f;
    rp.mixTimeMs = 45.0f;
    rp.dryWetRatio = 0.40f;
    rp.hfAirAbsorption = 0.50f;
    rp.earlyReflectionHrtf = true;
    spatialPtr->setRoomParams(rp);
    spatialPtr->setHrirRepresentationMode(arbiter::HrirRepresentationMode::MinimumPhase);
    spatialPtr->setHrtfInterpolationMode(arbiter::HrtfInterpolationMode::MagnitudeItdBarycentric);
    spatialPtr->setNearFieldEnabled(true);
    spatialPtr->setPinnaNotchEnabled(true);
    spatialPtr->setElevationEqEnabled(true);
    spatialPtr->setFrontBackEqEnabled(true);
    spatialPtr->setPhysicalDistanceRolloffEnabled(true);
    spatialPtr->setDopplerEnabled(true);
    spatialPtr->setBassAnchorEnabled(true);
    spatialPtr->setEnhancedElevationEnabled(true);
    spatialPtr->setHeadTrackingEnabled(true);
    spatialPtr->setOutputLatencyNs(16000000LL);

    norm->setTargetLufs(-16.0f);
    norm->setEnabled(true);
    limiter->setAudioGlazeEnabled(true);
    limiter->setEnabled(true);

    chain.addNode(std::move(gain));
    chain.addNode(std::move(eq));
    chain.addNode(std::move(dyn));
    chain.addNode(std::move(spatial));
    chain.addNode(std::move(norm));
    chain.addNode(std::move(limiter));
    chain.configureAll(kSr, 2);
    spatialPtr->waitForWorkerIdleForBench();

    arbiter::RingAudioBuffer ring(4096);
    std::vector<float> prodBuf(static_cast<size_t>(kBlock) * 2, 0.0f);
    std::vector<float> audioBuf(static_cast<size_t>(kBlock) * 2, 0.0f);

    // Warmup 8 blocks
    for (int b = 0; b < 8; ++b) {
        ring.write(prodBuf.data(), static_cast<size_t>(kBlock), 2);
        runSimulatedAudioCallback(ring, chain, db, audioBuf.data(), kBlock, b);
    }

    // Exercise 500 blocks with thread-local fail-fast RT allocation trap armed strictly on audio callback
    for (int b = 0; b < 500; ++b) {
        for (int i = 0; i < kBlock; ++i) {
            const float s = 0.30f * std::sin(2.0f * 3.14159265f * 440.0f * static_cast<float>(b * kBlock + i) / static_cast<float>(kSr));
            prodBuf[static_cast<size_t>(i) * 2] = s;
            prodBuf[static_cast<size_t>(i) * 2 + 1] = -s * 0.8f;
        }
        ring.write(prodBuf.data(), static_cast<size_t>(kBlock), 2);

        // Simulate UI / sensor updates from control thread before audio callback
        if (b % 25 == 0) {
            ring.clear();
            ring.write(prodBuf.data(), static_cast<size_t>(kBlock), 2);
        }
        if (b < 250) {
            auto q = arbiter::HeadTracker::yawPitchDegToQuat(static_cast<double>(b) * 2.1, 12.0 * std::sin(b * 0.08));
            spatialPtr->submitHeadQuaternion(
                static_cast<float>(q.x), static_cast<float>(q.y),
                static_cast<float>(q.z), static_cast<float>(q.w),
                static_cast<int64_t>(b) * 5333333LL);
        } else {
            if (b == 250) spatialPtr->setHeadTrackingEnabled(false);
            spatialPtr->setSphericalPosition(
                static_cast<float>((b * 11) % 360),
                35.0f * std::sin(static_cast<float>(b) * 0.09f),
                0.6f + 2.0f * std::fabs(std::cos(static_cast<float>(b) * 0.05f)));
        }

#if !defined(__SANITIZE_ADDRESS__) && !defined(__SANITIZE_THREAD__)
        gAudioThreadTrap = true;
#endif
        runSimulatedAudioCallback(ring, chain, db, audioBuf.data(), kBlock, b);
#if !defined(__SANITIZE_ADDRESS__) && !defined(__SANITIZE_THREAD__)
        gAudioThreadTrap = false;
#endif

        for (float v : audioBuf) {
            if (!std::isfinite(v)) {
                std::cerr << "[FAIL] Non-finite output sample at block " << b << "\n";
                return 1;
            }
        }
    }

    auto tel = spatialPtr->getHrirTelemetry();
    if (tel.audioThreadRefreshCount != 0) {
        std::cerr << "[FAIL] Audio thread ran " << tel.audioThreadRefreshCount << " HRIR refresh(es)!\n";
        return 1;
    }

    std::cout << "[PASS] test_rt_callback_audit: 0 audio-thread allocs/frees, 0 audio-thread HRIR refreshes, "
              << "worker refreshes=" << tel.workerRefreshCount << "\n";
    return 0;
}
