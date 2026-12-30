#include "dsp/DspChain.h"
#include "dsp/dynamics/Limiter.h"
#include "dsp/spatial/RoomEngine.h"
#include "dsp/spatial/SpatializerNode.h"

#include <algorithm>
#include <atomic>
#include <cmath>
#include <cstdlib>
#include <cstring>
#include <iomanip>
#include <iostream>
#include <memory>
#include <new>
#include <string>
#include <vector>

#ifndef KEMAR_BIN_PATH
#define KEMAR_BIN_PATH "app/src/main/assets/hrtf/kemar_full.bin"
#endif

#if !defined(__SANITIZE_ADDRESS__) && !defined(__SANITIZE_THREAD__)
namespace {
std::atomic<bool> gTrapRoomAllocs{false};
std::atomic<int> gRoomAllocCount{0};
} // namespace

void* operator new(std::size_t size) {
    if (gTrapRoomAllocs.load(std::memory_order_relaxed)) {
        gRoomAllocCount.fetch_add(1, std::memory_order_relaxed);
    }
    if (void* p = std::malloc(size == 0 ? 1 : size)) return p;
    throw std::bad_alloc();
}
void* operator new[](std::size_t size) {
    if (gTrapRoomAllocs.load(std::memory_order_relaxed)) {
        gRoomAllocCount.fetch_add(1, std::memory_order_relaxed);
    }
    if (void* p = std::malloc(size == 0 ? 1 : size)) return p;
    throw std::bad_alloc();
}
void operator delete(void* p) noexcept { std::free(p); }
void operator delete[](void* p) noexcept { std::free(p); }
void operator delete(void* p, std::size_t) noexcept { std::free(p); }
void operator delete[](void* p, std::size_t) noexcept { std::free(p); }
#endif

namespace {

constexpr double kPi = 3.14159265358979323846;

// Measure RT60 via Schroeder backward-integrated energy decay curve (ISO 3382 T30 extrapolation & T60)
double measureFdnRt60(float targetRt60Sec, int sampleRate, float wallDampingHigh, bool& outStable, float& outMaxAbs) {
    auto engine = std::make_unique<arbiter::RoomEngine>();
    engine->configure(sampleRate);
    arbiter::RoomParams params = arbiter::RoomEngine::presetParams(arbiter::RoomPreset::Studio);
    params.rt60Seconds = targetRt60Sec;
    params.wallDampingHigh = wallDampingHigh;
    engine->recomputeAndPublishOffAudioThread(params, 0.0f, 0.0f, -1.5f, sampleRate, nullptr);
    engine->consumePublishedStateAudioThread();

    // Run long enough to observe full -65 dB decay (at least 1.5 * targetRt60 + 0.5 s)
    const int totalSamples = static_cast<int>(std::ceil((static_cast<double>(targetRt60Sec) * 1.5 + 0.5) * sampleRate));
    std::vector<double> energy(static_cast<size_t>(totalSamples), 0.0);

    outStable = true;
    outMaxAbs = 0.0f;
    for (int n = 0; n < totalSamples; ++n) {
        const float in = (n == 0) ? 1.0f : 0.0f;
        float outL = 0.0f, outR = 0.0f;
        engine->processFdnOnlySample(in, in, outL, outR);
        if (!std::isfinite(outL) || !std::isfinite(outR)) {
            outStable = false;
            return 0.0;
        }
        outMaxAbs = std::max(outMaxAbs, std::max(std::fabs(outL), std::fabs(outR)));
        energy[static_cast<size_t>(n)] = static_cast<double>(outL) * outL + static_cast<double>(outR) * outR;
    }

    // Schroeder backward integration
    std::vector<double> edc(static_cast<size_t>(totalSamples), 0.0);
    double acc = 0.0;
    for (int n = totalSamples - 1; n >= 0; --n) {
        acc += energy[static_cast<size_t>(n)];
        edc[static_cast<size_t>(n)] = acc;
    }
    const double e0 = std::max(edc[0], 1e-30);
    double t5 = -1.0, t35 = -1.0;
    for (int n = 0; n < totalSamples; ++n) {
        const double db = 10.0 * std::log10(std::max(edc[static_cast<size_t>(n)] / e0, 1e-12));
        if (t5 < 0.0 && db <= -5.0) t5 = static_cast<double>(n) / static_cast<double>(sampleRate);
        if (t35 < 0.0 && db <= -35.0) {
            t35 = static_cast<double>(n) / static_cast<double>(sampleRate);
            break;
        }
    }
    if (t5 < 0.0 || t35 <= t5) return 0.0;
    return 2.0 * (t35 - t5); // T30 -> T60
}

uint64_t fnv1a(uint64_t h, const float* data, size_t n) {
    for (size_t i = 0; i < n; ++i) {
        uint32_t bits = 0;
        std::memcpy(&bits, &data[i], sizeof(uint32_t));
        if (bits == 0x80000000u) bits = 0u;
        h ^= static_cast<uint64_t>(bits);
        h *= 1099511628211ULL;
    }
    return h;
}

} // namespace

int main() {
    int failures = 0;
    auto expect = [&](bool cond, const std::string& msg) {
        if (!cond) {
            std::cerr << "[FAIL] " << msg << "\n";
            ++failures;
        }
    };

    constexpr int kSr = 48000;
    constexpr int kBlock = 256;

    // -------------------------------------------------------------------------
    // 1. FDN Stability test: 10,000 blocks (2,560,000 samples = 53.3 s), bounded, no NaN/Inf, RT60 within +/-20%
    // -------------------------------------------------------------------------
    {
        auto engine = std::make_unique<arbiter::RoomEngine>();
        engine->configure(kSr);
        arbiter::RoomParams p = arbiter::RoomEngine::presetParams(arbiter::RoomPreset::ConcertHall);
        p.rt60Seconds = 2.0f;
        p.wallDampingHigh = 0.15f;
        engine->recomputeAndPublishOffAudioThread(p, 0.0f, 0.0f, -2.0f, kSr, nullptr);
        engine->consumePublishedStateAudioThread();

        bool allFinite = true;
        float maxAbs = 0.0f;
        float tailPeak = 0.0f;
        constexpr int kBlocks = 10000;
        for (int b = 0; b < kBlocks; ++b) {
            for (int i = 0; i < kBlock; ++i) {
                const float in = (b == 0 && i == 0) ? 1.0f : 0.0f;
                float outL = 0.0f, outR = 0.0f;
                engine->processFdnOnlySample(in, in, outL, outR);
                if (!std::isfinite(outL) || !std::isfinite(outR)) {
                    allFinite = false;
                }
                const float a = std::max(std::fabs(outL), std::fabs(outR));
                maxAbs = std::max(maxAbs, a);
                if (b >= kBlocks - 10) {
                    tailPeak = std::max(tailPeak, a);
                }
            }
        }
        std::cout << std::fixed << std::setprecision(4)
                  << "1. FDN stability (10,000 blocks): finite=" << allFinite
                  << ", maxAbs=" << maxAbs << ", tailPeak=" << tailPeak << "\n";
        expect(allFinite, "FDN stability test produced NaN/Inf");
        expect(maxAbs > 0.01f && maxAbs < 4.0f, "FDN output unbounded or silent (maxAbs=" + std::to_string(maxAbs) + ")");
        expect(tailPeak < 1e-4f, "FDN did not decay after 53.3 s (tailPeak=" + std::to_string(tailPeak) + ")");
    }

    // -------------------------------------------------------------------------
    // 2. FDN RT60 accuracy: rt60 = {0.5, 1.0, 2.0, 4.0}, measured within +/-15% of target
    // -------------------------------------------------------------------------
    {
        const float targets[] = {0.5f, 1.0f, 2.0f, 4.0f};
        for (float target : targets) {
            bool stable = false;
            float maxAbs = 0.0f;
            // Test with realistic wallDampingHigh = 0.10 (and verify <= 15% broadband deviation)
            double measured = measureFdnRt60(target, kSr, 0.10f, stable, maxAbs);
            double relErrPct = 100.0 * std::abs(measured - static_cast<double>(target)) / static_cast<double>(target);
            std::cout << std::fixed << std::setprecision(3)
                      << "2. FDN RT60 target=" << target << " s -> measured=" << measured
                      << " s (err=" << std::setprecision(2) << relErrPct << "%, gate <= 15%)\n";
            expect(stable, "FDN RT60 test unstable for target " + std::to_string(target));
            expect(relErrPct <= 15.0, "FDN RT60 error > 15% for target " + std::to_string(target) +
                                          " (got " + std::to_string(measured) + " s)");
        }
    }

    // -------------------------------------------------------------------------
    // 3. 6-Wall Image-Source geometry: verify 6 tap delays match d_image / 343 * sr
    // -------------------------------------------------------------------------
    {
        auto engine = std::make_unique<arbiter::RoomEngine>();
        engine->configure(kSr);
        arbiter::RoomParams p = arbiter::RoomEngine::presetParams(arbiter::RoomPreset::Studio);
        p.roomSizeMeters = 10.0f;
        p.listenerOffsetX = 0.0f;
        p.listenerOffsetZ = 0.0f;
        const float sx = 1.0f, sy = 0.5f, sz = -2.0f;
        engine->recomputeAndPublishOffAudioThread(p, sx, sy, sz, kSr, nullptr);
        engine->consumePublishedStateAudioThread();

        float W = 0.0f, D = 0.0f, H = 0.0f;
        arbiter::RoomEngine::getRoomDimensions(10.0f, W, D, H);
        const float expectedImgs[6][3] = {
            {-W - sx, sy, sz},
            { W - sx, sy, sz},
            { sx, -H - sy, sz},
            { sx,  H - sy, sz},
            { sx, sy, -D - sz},
            { sx, sy,  D - sz}
        };
        const auto& st = engine->getActiveState();
        float maxDelayErrSamples = 0.0f;
        for (int w = 0; w < 6; ++w) {
            const float d = std::sqrt(expectedImgs[w][0] * expectedImgs[w][0] +
                                      expectedImgs[w][1] * expectedImgs[w][1] +
                                      expectedImgs[w][2] * expectedImgs[w][2]);
            const float expDelay = (d / 343.0f) * static_cast<float>(kSr);
            const float err = std::fabs(st.earlyTaps[w].delaySamples - expDelay);
            maxDelayErrSamples = std::max(maxDelayErrSamples, err);
        }
        std::cout << std::fixed << std::setprecision(4)
                  << "3. Image-source geometry (10 m room): maxDelayErr=" << maxDelayErrSamples << " samples\n";
        expect(maxDelayErrSamples < 0.05f, "Image-source tap delay mismatch (err=" + std::to_string(maxDelayErrSamples) + ")");
    }

    // -------------------------------------------------------------------------
    // 4. 3-band Wall Absorption: HF attenuated more than LF when wallDampingHigh > wallDampingLow
    //    (average over 5 frequencies per band to average out 6-wall geometric room-mode comb nulls)
    // -------------------------------------------------------------------------
    {
        auto measureEarlyBandRms = [&](const float* freqs, int count) {
            double totalEnergy = 0.0;
            for (int f = 0; f < count; ++f) {
                auto engine = std::make_unique<arbiter::RoomEngine>();
                engine->configure(kSr);
                arbiter::RoomParams p = arbiter::RoomEngine::presetParams(arbiter::RoomPreset::Studio);
                p.roomSizeMeters = 6.0f;
                p.wallDampingLow = 0.05f;
                p.wallDampingMid = 0.35f;
                p.wallDampingHigh = 0.85f;
                engine->recomputeAndPublishOffAudioThread(p, 0.0f, 0.0f, -1.5f, kSr, nullptr);
                engine->consumePublishedStateAudioThread();

                double sumSq = 0.0;
                int cnt = 0;
                const int total = 8192;
                for (int n = 0; n < total; ++n) {
                    const float s = 0.5f * std::sin(2.0f * static_cast<float>(kPi) * freqs[f] *
                                                    static_cast<float>(n) / static_cast<float>(kSr));
                    float outL = 0.0f, outR = 0.0f;
                    engine->processEarlyOnlySample(s, s, outL, outR);
                    if (n >= total / 2) {
                        sumSq += 0.5 * (static_cast<double>(outL) * outL + static_cast<double>(outR) * outR);
                        ++cnt;
                    }
                }
                totalEnergy += sumSq / std::max(1, cnt);
            }
            return std::sqrt(totalEnergy / count);
        };

        const float lfFreqs[5] = {80.0f, 110.0f, 140.0f, 175.0f, 210.0f};
        const float hfFreqs[5] = {4500.0f, 5500.0f, 6500.0f, 8000.0f, 10000.0f};
        double lfRms = measureEarlyBandRms(lfFreqs, 5);
        double hfRms = measureEarlyBandRms(hfFreqs, 5);
        double hfVsLfDb = 20.0 * std::log10(std::max(hfRms, 1e-9) / std::max(lfRms, 1e-9));
        std::cout << std::fixed << std::setprecision(2)
                  << "4. Wall absorption (low=0.05, high=0.85): HF band vs LF band = " << hfVsLfDb << " dB\n";
        expect(hfRms < lfRms && hfVsLfDb < -10.0, "HF early reflection not attenuated more than LF (" + std::to_string(hfVsLfDb) + " dB)");
    }

    // -------------------------------------------------------------------------
    // 5. Distance-coupled dry/wet: dryWet(d=1) < 0.1 and dryWet(d=15) > 0.7
    // -------------------------------------------------------------------------
    {
        arbiter::RoomParams p = arbiter::RoomEngine::presetParams(arbiter::RoomPreset::Studio);
        float dwNear = arbiter::RoomEngine::computeEffectiveDryWet(1.0f, p);
        float dwFar = arbiter::RoomEngine::computeEffectiveDryWet(15.0f, p);
        float rawNear = arbiter::RoomEngine::computeDistanceDryWet(1.0f);
        float rawFar = arbiter::RoomEngine::computeDistanceDryWet(15.0f);
        std::cout << std::fixed << std::setprecision(3)
                  << "5. Distance dry/wet: d=1m -> " << dwNear << " (raw " << rawNear
                  << "), d=15m -> " << dwFar << " (raw " << rawFar << ")\n";
        expect(dwNear < 0.10f && rawNear < 0.10f, "Near-field dry/wet >= 0.10");
        expect(dwFar > 0.70f && rawFar > 0.70f, "Far-field dry/wet <= 0.70");
    }

    // -------------------------------------------------------------------------
    // 6. Air absorption (ISO 9613-1): 8 kHz attenuated more than 1 kHz at 20 m
    // -------------------------------------------------------------------------
    {
        auto measureAirAttDb = [&](float freqHz, float distM) {
            auto engine = std::make_unique<arbiter::RoomEngine>();
            engine->configure(kSr);
            arbiter::RoomParams p = arbiter::RoomEngine::presetParams(arbiter::RoomPreset::ConcertHall);
            p.hfAirAbsorption = 1.0f;
            engine->recomputeAndPublishOffAudioThread(p, 0.0f, 0.0f, -distM, kSr, nullptr);
            engine->consumePublishedStateAudioThread();

            double inSq = 0.0, outSq = 0.0;
            const int total = 8192;
            for (int n = 0; n < total; ++n) {
                float l = 0.5f * std::sin(2.0f * static_cast<float>(kPi) * freqHz *
                                          static_cast<float>(n) / static_cast<float>(kSr));
                float r = l;
                const float ref = l;
                engine->processAirAbsorptionAudioThread(l, r);
                if (n >= total / 2) {
                    inSq += static_cast<double>(ref) * ref;
                    outSq += static_cast<double>(l) * l;
                }
            }
            return -10.0 * std::log10(std::max(outSq, 1e-12) / std::max(inSq, 1e-12));
        };

        double att1k = measureAirAttDb(1000.0f, 20.0f);
        double att8k = measureAirAttDb(8000.0f, 20.0f);
        std::cout << std::fixed << std::setprecision(3)
                  << "6. Air absorption @ 20 m: 1 kHz=" << att1k << " dB, 8 kHz=" << att8k << " dB\n";
        expect(att8k > att1k && att8k > 1.0, "8 kHz air absorption not greater than 1 kHz at 20 m");
    }

    // -------------------------------------------------------------------------
    // 7. Zero heap allocations across Room Engine + SpatializerNode callback & preset switches
    // -------------------------------------------------------------------------
    {
        arbiter::DspChain chain;
        auto spatial = std::make_unique<arbiter::SpatializerNode>();
        auto limiter = std::make_unique<arbiter::Limiter>();
        auto* spPtr = spatial.get();
        expect(spPtr->initFromFile(KEMAR_BIN_PATH, kBlock, kSr), "ZeroAlloc Room: KEMAR load failed");
        spPtr->setSpatializerEnabled(true);
        spPtr->setRoomPreset(arbiter::RoomPreset::ConcertHall);
        limiter->setAudioGlazeEnabled(true);
        chain.addNode(std::move(spatial));
        chain.addNode(std::move(limiter));
        chain.configureAll(kSr, 2);

        std::vector<float> buf(kBlock * 2, 0.0f);
        for (int b = 0; b < 8; ++b) chain.process(buf.data(), kBlock, 2);

#if !defined(__SANITIZE_ADDRESS__) && !defined(__SANITIZE_THREAD__)
        gRoomAllocCount.store(0, std::memory_order_relaxed);
        gTrapRoomAllocs.store(true, std::memory_order_release);
#endif
        for (int b = 0; b < 200; ++b) {
            if (b == 40) spPtr->setRoomPreset(arbiter::RoomPreset::Cathedral);
            if (b == 80) spPtr->setRoomPreset(arbiter::RoomPreset::DryStudio);
            if (b == 120) spPtr->setWallMaterial(arbiter::WallMaterial::Carpet);
            if (b == 160) spPtr->setEarlyReflectionHrtfEnabled(true);
            spPtr->setSphericalPosition(static_cast<float>((b * 5) % 360), 10.0f, 1.5f + 0.05f * (b % 20));
            for (int i = 0; i < kBlock; ++i) {
                float s = 0.25f * std::sin(2.0f * static_cast<float>(kPi) * 440.0f *
                                           static_cast<float>(b * kBlock + i) / static_cast<float>(kSr));
                buf[i * 2] = s;
                buf[i * 2 + 1] = -s;
            }
            chain.process(buf.data(), kBlock, 2);
        }
#if !defined(__SANITIZE_ADDRESS__) && !defined(__SANITIZE_THREAD__)
        gTrapRoomAllocs.store(false, std::memory_order_release);
        int allocs = gRoomAllocCount.load(std::memory_order_relaxed);
        auto tel = spPtr->getHrirTelemetry();
        std::cout << "7. Room Engine zero-alloc trap: heap_allocs=" << allocs
                  << ", audio_hrir_calls=" << tel.audioThreadRefreshCount << "\n";
        expect(allocs == 0, "Room Engine path performed " + std::to_string(allocs) + " heap allocation(s)!");
        expect(tel.audioThreadRefreshCount == 0, "Audio thread performed HRIR calls during Room Engine run!");
#endif
    }

    // -------------------------------------------------------------------------
    // 8. Bit-identical determinism (Run 1 vs Run 2 FNV-1a hash with Room Engine active)
    // -------------------------------------------------------------------------
    {
        auto runDeterministic = [&]() -> uint64_t {
            arbiter::SpatializerNode node;
            node.initFromFile(KEMAR_BIN_PATH, kBlock, kSr);
            node.configure(kSr, 2);
            node.setSpatializerEnabled(true);
            node.setRoomPreset(arbiter::RoomPreset::ConcertHall);
            node.setSphericalPosition(35.0f, 10.0f, 4.0f);
            node.waitForWorkerIdleForBench();

            std::vector<float> buf(kBlock * 2);
            uint64_t h = 14695981039346656037ULL;
            int sIdx = 0;
            for (int b = 0; b < 120; ++b) {
                node.setSphericalPosition(static_cast<float>((b * 3) % 360), 0.0f, 2.0f + 0.05f * b);
                node.waitForWorkerIdleForBench();
                for (int i = 0; i < kBlock; ++i) {
                    float s = 0.25f * std::sin(2.0f * static_cast<float>(kPi) * 440.0f *
                                               static_cast<float>(sIdx++) / static_cast<float>(kSr));
                    buf[i * 2] = s;
                    buf[i * 2 + 1] = s;
                }
                node.process(buf.data(), kBlock, 2);
                h = fnv1a(h, buf.data(), buf.size());
            }
            return h;
        };

        uint64_t h1 = runDeterministic();
        uint64_t h2 = runDeterministic();
        std::cout << "8. Determinism hash: Run1=0x" << std::hex << h1
                  << " Run2=0x" << h2 << std::dec << "\n";
        expect(h1 == h2, "Room Engine Run 1 vs Run 2 FNV-1a hash mismatch!");
    }

    if (failures > 0) {
        std::cerr << "test_room_engine FAILED (" << failures << ")\n";
        return 1;
    }
    std::cout << "test_room_engine PASSED!\n";
    return 0;
}
