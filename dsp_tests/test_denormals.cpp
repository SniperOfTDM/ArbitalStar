// Copyright (c) 2026 SniperOfTDM. All rights reserved.
// See LICENSE at the repository root.

/**
 * Explicit Denormal / Subnormal Float Policy Verification (Hardening #8).
 *
 * Feeds extreme subnormal floats (denorm_min, 1e-40f, decaying impulse tails) through the
 * full spatializer + RoomEngine FDN + EQ + Normalizer + Limiter chain under ScopedFlushDenormals
 * and asserts:
 * 1. Zero NaN / Inf outputs.
 * 2. Zero subnormal output samples under hardware FTZ/DAZ.
 * 3. No denormal CPU stall (denormal block time stays comparable to normal-signal block time).
 */

#include "dsp/DenormalGuard.h"
#include "dsp/DspChain.h"
#include "dsp/dynamics/Limiter.h"
#include "dsp/dynamics/NormalizerNode.h"
#include "dsp/eq/EqualizerNode.h"
#include "dsp/spatial/SpatializerNode.h"

#include <chrono>
#include <cmath>
#include <iostream>
#include <limits>
#include <memory>
#include <vector>

#ifndef KEMAR_BIN_PATH
#define KEMAR_BIN_PATH "app/src/main/assets/hrtf/kemar_full.bin"
#endif

int main() {
    constexpr int kSr = 48000;
    constexpr int32_t kBlock = 256;

    arbiter::DspChain chain;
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
    eq->setBandGain(2, -2.0f);
    spatialPtr->setSpatializerEnabled(true);
    spatialPtr->setRoomMode(2); // Full 16-line Hadamard FDN (primary IIR denormal risk surface)
    arbiter::RoomParams rp{};
    rp.rt60Seconds = 1.8f;
    rp.roomSizeMeters = 14.0f;
    rp.dryWetRatio = 0.45f;
    rp.hfAirAbsorption = 0.40f;
    spatialPtr->setRoomParams(rp);
    spatialPtr->setBassAnchorEnabled(true);
    spatialPtr->setPinnaNotchEnabled(true);
    spatialPtr->setElevationEqEnabled(true);
    norm->setEnabled(true);
    limiter->setAudioGlazeEnabled(true);
    limiter->setEnabled(true);

    chain.addNode(std::move(eq));
    chain.addNode(std::move(spatial));
    chain.addNode(std::move(norm));
    chain.addNode(std::move(limiter));
    chain.configureAll(kSr, 2);
    spatialPtr->waitForWorkerIdleForBench();

    std::vector<float> buf(static_cast<size_t>(kBlock) * 2, 0.0f);

    double normalUs = 0.0;
    double denormUs = 0.0;
    int subnormalOutputs = 0;

    {
        arbiter::ScopedFlushDenormals flushDenormals;

        // Phase 1: Baseline normal audio (200 blocks)
        const auto t0 = std::chrono::steady_clock::now();
        for (int b = 0; b < 200; ++b) {
            for (int i = 0; i < kBlock; ++i) {
                const float s = 0.25f * std::sin(2.0f * 3.14159265f * 440.0f * static_cast<float>(b * kBlock + i) / static_cast<float>(kSr));
                buf[static_cast<size_t>(i) * 2] = s;
                buf[static_cast<size_t>(i) * 2 + 1] = -s;
            }
            chain.process(buf.data(), kBlock, 2);
        }
        const auto t1 = std::chrono::steady_clock::now();
        normalUs = std::chrono::duration<double, std::micro>(t1 - t0).count() / 200.0;

        // Phase 2: Explicit subnormal/denormal inputs + decaying tail (300 blocks)
        const float denormMin = std::numeric_limits<float>::denorm_min();
        const auto t2 = std::chrono::steady_clock::now();
        for (int b = 0; b < 300; ++b) {
            for (int i = 0; i < kBlock; ++i) {
                const float v = (b < 100)
                    ? ((i & 1) ? denormMin : -1e-40f)
                    : ((b < 105 && i == 0) ? 1e-35f : 0.0f);
                buf[static_cast<size_t>(i) * 2] = v;
                buf[static_cast<size_t>(i) * 2 + 1] = -v;
            }
            chain.process(buf.data(), kBlock, 2);

            for (float s : buf) {
                if (!std::isfinite(s)) {
                    std::cerr << "[FAIL] Non-finite sample produced under denormal input at block " << b << "\n";
                    return 1;
                }
                if (std::fpclassify(s) == FP_SUBNORMAL) {
                    ++subnormalOutputs;
                }
            }
        }
        const auto t3 = std::chrono::steady_clock::now();
        denormUs = std::chrono::duration<double, std::micro>(t3 - t2).count() / 300.0;
    }

    std::cout << "[INFO] test_denormals: normalAvg=" << normalUs << " us, denormAvg=" << denormUs
              << " us, subnormalOutputs=" << subnormalOutputs << "\n";

#if defined(__aarch64__) || defined(__x86_64__) || defined(__i386__) || defined(_M_X64) || defined(_M_IX86)
    if (subnormalOutputs != 0) {
        std::cerr << "[FAIL] Hardware FTZ/DAZ active yet " << subnormalOutputs << " subnormal sample(s) escaped!\n";
        return 1;
    }
#endif

    // Verify no catastrophic denormal stall (without FTZ, x86/ARM IIR filters slow down 10x-100x)
    if (denormUs > normalUs * 3.0 + 100.0) {
        std::cerr << "[FAIL] Possible denormal CPU stall detected: denormAvg=" << denormUs
                  << " us vs normalAvg=" << normalUs << " us\n";
        return 1;
    }

    std::cout << "[PASS] test_denormals: zero NaNs/Infs, zero subnormals, no FTZ slowdown\n";
    return 0;
}
