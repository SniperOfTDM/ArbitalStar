#include "dsp/DspChain.h"
#include "dsp/dynamics/GainNode.h"
#include "dsp/dynamics/Limiter.h"
#include "dsp/dynamics/NormalizerNode.h"
#include "dsp/eq/EqualizerNode.h"
#include "dsp/spatial/SpatializerNode.h"

#include <atomic>
#include <cmath>
#include <cstdlib>
#include <iostream>
#include <memory>
#include <new>
#include <vector>

#ifndef KEMAR_BIN_PATH
#define KEMAR_BIN_PATH "app/src/main/assets/hrtf/kemar_full.bin"
#endif

#if !defined(__SANITIZE_ADDRESS__) && !defined(__SANITIZE_THREAD__)
namespace {
std::atomic<bool> gTrapAllocs{false};
std::atomic<int> gAllocCount{0};
} // namespace

void* operator new(std::size_t size) {
    if (gTrapAllocs.load(std::memory_order_relaxed)) {
        gAllocCount.fetch_add(1, std::memory_order_relaxed);
    }
    if (void* p = std::malloc(size == 0 ? 1 : size)) return p;
    throw std::bad_alloc();
}
void* operator new[](std::size_t size) {
    if (gTrapAllocs.load(std::memory_order_relaxed)) {
        gAllocCount.fetch_add(1, std::memory_order_relaxed);
    }
    if (void* p = std::malloc(size == 0 ? 1 : size)) return p;
    throw std::bad_alloc();
}
void operator delete(void* p) noexcept { std::free(p); }
void operator delete[](void* p) noexcept { std::free(p); }
void operator delete(void* p, std::size_t) noexcept { std::free(p); }
void operator delete[](void* p, std::size_t) noexcept { std::free(p); }
#endif

int main() {
    constexpr int kSr = 48000;
    constexpr int kBlock = 256;

    arbiter::DspChain chain;
    auto gain = std::make_unique<arbiter::GainNode>();
    auto eq = std::make_unique<arbiter::EqualizerNode>();
    auto spatial = std::make_unique<arbiter::SpatializerNode>();
    auto norm = std::make_unique<arbiter::NormalizerNode>();
    auto limiter = std::make_unique<arbiter::Limiter>();

    auto* spatialPtr = spatial.get();
    if (!spatialPtr->initFromFile(KEMAR_BIN_PATH, kBlock, kSr)) {
        std::cerr << "[FAIL] Could not load KEMAR dataset\n";
        return 1;
    }

    eq->setEnabled(true);
    eq->setBandGain(0, 3.0f);
    spatialPtr->setSpatializerEnabled(true);
    spatialPtr->setEnhancedElevationEnabled(true);
    spatialPtr->setBassAnchorEnabled(true);
    spatialPtr->setHeadTrackingEnabled(true);
    spatialPtr->setOutputLatencyNs(15000000LL);
    norm->setEnabled(true);
    limiter->setAudioGlazeEnabled(true);

    chain.addNode(std::move(gain));
    chain.addNode(std::move(eq));
    chain.addNode(std::move(spatial));
    chain.addNode(std::move(norm));
    chain.addNode(std::move(limiter));
    chain.configureAll(kSr, 2);

    std::vector<float> buf(kBlock * 2, 0.0f);

    // Warmup 10 blocks before arming trap
    for (int b = 0; b < 10; ++b) {
        chain.process(buf.data(), kBlock, 2);
    }

#if !defined(__SANITIZE_ADDRESS__) && !defined(__SANITIZE_THREAD__)
    gAllocCount.store(0, std::memory_order_relaxed);
    gTrapAllocs.store(true, std::memory_order_release);
#endif

    // Exercise full Q1-Q5 real-time path: worker publishes, micro-fades, large-jump 12ms fades,
    // head-tracking quaternion submissions + SLERP latency prediction, and full 5-node DSP chain!
    for (int b = 0; b < 600; ++b) {
        // Alternate smooth head tracking and abrupt 90-deg jumps to trigger both 5.33 ms and 12 ms fades
        if (b < 300) {
            double yaw = static_cast<double>(b) * 1.5;
            auto q = arbiter::HeadTracker::yawPitchDegToQuat(yaw, 10.0 * std::sin(b * 0.05));
            spatialPtr->submitHeadQuaternion(
                static_cast<float>(q.x), static_cast<float>(q.y),
                static_cast<float>(q.z), static_cast<float>(q.w),
                static_cast<int64_t>(b) * 5333333LL);
        } else {
            if (b == 300) spatialPtr->setHeadTrackingEnabled(false);
            float az = (b % 20 == 0) ? static_cast<float>((b * 90) % 360) : static_cast<float>((b * 4) % 360);
            spatialPtr->setSphericalPosition(az, 25.0f * std::sin(b * 0.07f), 1.4f);
        }
        for (int i = 0; i < kBlock; ++i) {
            float s = 0.25f * std::sin(2.0f * 3.14159265f * 440.0f * static_cast<float>(b * kBlock + i) / kSr);
            buf[i * 2] = s;
            buf[i * 2 + 1] = -s;
        }
        chain.process(buf.data(), kBlock, 2);
    }

#if !defined(__SANITIZE_ADDRESS__) && !defined(__SANITIZE_THREAD__)
    gTrapAllocs.store(false, std::memory_order_release);
    int allocs = gAllocCount.load(std::memory_order_relaxed);
    auto tel = spatialPtr->getHrirTelemetry();
    std::cout << "test_zero_alloc_worker_path: heap_allocs=" << allocs
              << ", audio_hrir_calls=" << tel.audioThreadRefreshCount
              << ", worker_hrir_calls=" << tel.workerRefreshCount << "\n";
    if (allocs != 0) {
        std::cerr << "[FAIL] Real-time worker/crossfade/head-tracking path performed " << allocs << " heap alloc(s)!\n";
        return 1;
    }
    if (tel.audioThreadRefreshCount != 0) {
        std::cerr << "[FAIL] Audio thread performed " << tel.audioThreadRefreshCount << " HRIR refresh(es)!\n";
        return 1;
    }
#endif
    std::cout << "test_zero_alloc_worker_path PASSED!\n";
    return 0;
}
