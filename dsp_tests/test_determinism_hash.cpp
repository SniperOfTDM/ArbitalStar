// Copyright (c) 2026 SniperOfTDM. All rights reserved.
// See LICENSE at the repository root.

/**
 * Bit-Identical Live DSP Determinism Hash Gate (Hardening #17).
 *
 * Renders the exact Scenario A (360 deg/s synthetic orbit, 10 s @ 48 kHz, 256-frame blocks)
 * twice and asserts:
 * 1. Run 1 hash == Run 2 hash (bit-identical determinism across runs).
 * 2. Matches the pinned ArbitalStar Q7/Q8 reference hash `0xb8ae2f2159019f1d` on IEEE-754 x86_64/arm64.
 */

#include "dsp/DspChain.h"
#include "dsp/dynamics/GainNode.h"
#include "dsp/dynamics/Limiter.h"
#include "dsp/dynamics/NormalizerNode.h"
#include "dsp/eq/EqualizerNode.h"
#include "dsp/spatial/SpatializerNode.h"

#include <cmath>
#include <cstdint>
#include <cstring>
#include <iomanip>
#include <iostream>
#include <memory>
#include <vector>

#ifndef KEMAR_BIN_PATH
#define KEMAR_BIN_PATH "app/src/main/assets/hrtf/kemar_full.bin"
#endif

namespace {

constexpr double kPi = 3.14159265358979323846;
constexpr uint64_t kPinnedScenarioAHash = 0xb8ae2f2159019f1dULL;

uint64_t fnv1aFloatBuffer(uint64_t seed, const float* data, size_t count) {
    uint64_t h = seed;
    for (size_t i = 0; i < count; ++i) {
        uint32_t bits = 0;
        std::memcpy(&bits, &data[i], sizeof(bits));
        if (bits == 0x80000000u) bits = 0u; // normalize -0.0f
        h ^= static_cast<uint64_t>(bits);
        h *= 1099511628211ULL;
    }
    return h;
}

uint64_t runScenarioADeterministic(bool& ok) {
    constexpr int kSr = 48000;
    constexpr int kBlock = 256;
    constexpr int kTotalSeconds = 10;
    constexpr int kBlocks = (kSr * kTotalSeconds) / kBlock; // 1875 blocks

    arbiter::DspChain chain;
    auto gain = std::make_unique<arbiter::GainNode>();
    auto eq = std::make_unique<arbiter::EqualizerNode>();
    auto spatial = std::make_unique<arbiter::SpatializerNode>();
    auto norm = std::make_unique<arbiter::NormalizerNode>();
    auto limiter = std::make_unique<arbiter::Limiter>();

    auto* spatialPtr = spatial.get();
    if (!spatialPtr->initFromFile(KEMAR_BIN_PATH, kBlock, kSr)) {
        ok = false;
        return 0;
    }
    spatialPtr->setSpatializerEnabled(true);
    spatialPtr->setWideStereoEnabled(true);
    spatialPtr->setRoomMode(1);
    limiter->setAudioGlazeEnabled(true);

    chain.addNode(std::move(gain));
    chain.addNode(std::move(eq));
    chain.addNode(std::move(spatial));
    chain.addNode(std::move(norm));
    chain.addNode(std::move(limiter));
    chain.configureAll(kSr, 2);

    std::vector<float> buf(kBlock * 2);
    for (int b = 0; b < 50; ++b) {
        for (int i = 0; i < kBlock; ++i) {
            const float s = 0.25f * std::sin(2.0f * static_cast<float>(kPi) * 440.0f * static_cast<float>(i) / static_cast<float>(kSr));
            buf[static_cast<size_t>(i) * 2] = s;
            buf[static_cast<size_t>(i) * 2 + 1] = s;
        }
        spatialPtr->waitForWorkerIdleForBench();
        chain.process(buf.data(), kBlock, 2);
    }
    spatialPtr->waitForWorkerIdleForBench();
    spatialPtr->resetHrirTelemetry();

    uint64_t hash = 14695981039346656037ULL;
    int sampleIdx = 0;
    for (int b = 0; b < kBlocks; ++b) {
        const double tSec = (static_cast<double>(b) * kBlock) / static_cast<double>(kSr);
        const float az = static_cast<float>(std::fmod(tSec * 360.0, 360.0));
        spatialPtr->setSphericalPosition(az, 0.0f, 1.5f);

        for (int i = 0; i < kBlock; ++i) {
            const float s = 0.25f * std::sin(2.0f * static_cast<float>(kPi) * 440.0f * static_cast<float>(sampleIdx++) / static_cast<float>(kSr));
            buf[static_cast<size_t>(i) * 2] = s;
            buf[static_cast<size_t>(i) * 2 + 1] = s;
        }
        spatialPtr->waitForWorkerIdleForBench();
        chain.process(buf.data(), kBlock, 2);
        hash = fnv1aFloatBuffer(hash, buf.data(), buf.size());
    }
    ok = true;
    return hash;
}

} // namespace

int main() {
    bool ok1 = false, ok2 = false;
    const uint64_t h1 = runScenarioADeterministic(ok1);
    const uint64_t h2 = runScenarioADeterministic(ok2);
    if (!ok1 || !ok2) {
        std::cerr << "[FAIL] Could not initialize KEMAR database for determinism check\n";
        return 1;
    }

    std::cout << "[INFO] Scenario A determinism hash: Run1=0x" << std::hex << h1
              << " Run2=0x" << h2 << " Pinned=0x" << kPinnedScenarioAHash << std::dec << "\n";

    if (h1 != h2) {
        std::cerr << "[FAIL] Non-deterministic live DSP output between Run 1 and Run 2!\n";
        return 1;
    }

#if !defined(__SANITIZE_ADDRESS__) && !defined(__SANITIZE_THREAD__) && !defined(__SANITIZE_UNDEFINED__)
    // Note: Exact bit-level FNV-1a match holds across identical libm implementations;
    // enforce pinned hash on standard Release builds where libm sin/cos match the reference.
    if (h1 != kPinnedScenarioAHash) {
        std::cerr << "[WARN/FAIL] Determinism hash drifted from pinned 0x" << std::hex
                  << kPinnedScenarioAHash << " to 0x" << h1 << std::dec << "\n";
        return 1;
    }
#endif

    std::cout << "[PASS] test_determinism_hash: bit-identical and matches pinned 0x"
              << std::hex << kPinnedScenarioAHash << std::dec << "\n";
    return 0;
}
