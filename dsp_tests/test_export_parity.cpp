// Copyright (c) 2026 SniperOfTDM. All rights reserved.
// See LICENSE at the repository root.

#include "dsp/DspChain.h"
#include "dsp/dynamics/GainNode.h"
#include "dsp/dynamics/Limiter.h"
#include "dsp/dynamics/NormalizerNode.h"
#include "dsp/eq/DynamicLoudnessNode.h"
#include "dsp/eq/EqualizerNode.h"
#include "dsp/spatial/SpatializerNode.h"
#include "export/OfflineExportEngine.h"

#include <algorithm>
#include <chrono>
#include <cmath>
#include <cstdio>
#include <iostream>
#include <memory>
#include <vector>

#ifndef KEMAR_BIN_PATH
#define KEMAR_BIN_PATH "app/src/main/assets/hrtf/kemar_full.bin"
#endif

namespace {

constexpr double kPi = 3.14159265358979323846;

void fail(const char* msg) {
    std::cerr << "[FAIL] " << msg << "\n";
    std::exit(1);
}

// Reference live chain matching dsp_bench architecture (direct scalar FIR, synchronous worker wait)
std::vector<float> runLiveReferenceChain(const std::vector<float>& monoIn,
                                         int sr,
                                         const arbiter::OfflineExportConfig& cfg) {
    constexpr int kBlock = 256;
    const size_t frames = monoIn.size();
    std::vector<float> stereo(frames * 2);
    for (size_t i = 0; i < frames; ++i) {
        stereo[i * 2] = monoIn[i];
        stereo[i * 2 + 1] = monoIn[i];
    }

    arbiter::DspChain chain;
    auto gain = std::make_unique<arbiter::GainNode>();
    auto eq = std::make_unique<arbiter::EqualizerNode>();
    auto dyn = std::make_unique<arbiter::DynamicLoudnessNode>();
    auto spatial = std::make_unique<arbiter::SpatializerNode>();
    auto norm = std::make_unique<arbiter::NormalizerNode>();
    auto limiter = std::make_unique<arbiter::Limiter>();

    auto* spatialPtr = spatial.get();
    if (!spatialPtr->initFromFile(KEMAR_BIN_PATH, kBlock, sr)) {
        fail("Failed to load KEMAR in reference live chain");
    }
    eq->setEnabled(cfg.eqEnabled);
    dyn->setDynamicLoudnessEnabled(cfg.dynamicLoudnessEnabled);
    dyn->setDynamicEqEnabled(cfg.dynamicEqEnabled);
    spatialPtr->setSpatializerEnabled(cfg.spatializerEnabled);
    spatialPtr->setStereoSpreadDeg(cfg.stereoSpreadDeg);
    spatialPtr->setPinnaScale(cfg.pinnaScale);
    spatialPtr->setAudioGlazeEnabled(cfg.audioGlaze);
    spatialPtr->setRoomMode(cfg.roomMode);
    spatialPtr->setRoomParams(cfg.roomParams);
    spatialPtr->setNearFieldEnabled(cfg.nearFieldEnabled);
    spatialPtr->setPinnaNotchEnabled(cfg.pinnaNotchEnabled);
    spatialPtr->setSphericalPosition(cfg.initialAzimuthDeg, cfg.initialElevationDeg, cfg.initialDistanceM);
    norm->setTargetLufs(cfg.targetLufs);
    norm->setEnabled(cfg.lufsNormalizationEnabled);
    limiter->setAudioGlazeEnabled(cfg.audioGlaze);
    limiter->setEnabled(cfg.limiterEnabled);

    chain.addNode(std::move(gain));
    chain.addNode(std::move(eq));
    chain.addNode(std::move(dyn));
    chain.addNode(std::move(spatial));
    chain.addNode(std::move(norm));
    chain.addNode(std::move(limiter));
    chain.configureAll(sr, 2);
    spatialPtr->waitForWorkerIdleForBench();

    const size_t totalBlocks = (frames + kBlock - 1) / kBlock;
    for (size_t b = 0; b < totalBlocks; ++b) {
        const size_t off = b * kBlock;
        const int32_t n = static_cast<int32_t>(std::min<size_t>(kBlock, frames - off));
        if (cfg.motionPath != arbiter::ExportMotionPath::Static) {
            const double tSec = static_cast<double>(off) / static_cast<double>(sr);
            float az = 0.0f, el = 0.0f, dist = 1.5f;
            arbiter::OfflineExportEngine::evaluateMotionAt(cfg, tSec, az, el, dist);
            spatialPtr->setSphericalPosition(az, el, dist);
        }
        spatialPtr->waitForWorkerIdleForBench();
        chain.process(stereo.data() + off * 2, n, 2);
    }
    return stereo;
}

} // namespace

int main() {
    constexpr int kSr = 48000;

    // 1. Parity Gate: 10 s mono 1 kHz sine -> export driver (partitioned FFT) vs live DspChain -> max |delta| <= 1e-4
    {
        constexpr size_t kFrames = kSr * 10; // 10 seconds
        arbiter::DecodedAudioBuffer inBuf;
        inBuf.sampleRate = kSr;
        inBuf.channels = 1;
        inBuf.samples.resize(kFrames);
        for (size_t i = 0; i < kFrames; ++i) {
            inBuf.samples[i] = 0.25f * static_cast<float>(std::sin(2.0 * kPi * 1000.0 * static_cast<double>(i) / kSr));
        }

        arbiter::OfflineExportConfig cfg;
        cfg.presetId = "studio";
        cfg.presetName = "Studio";
        cfg.roomEnabled = true;
        cfg.roomMode = 1;
        cfg.roomParams.rt60Seconds = 0.4f;
        cfg.roomParams.roomSizeMeters = 4.0f;
        cfg.roomParams.mixTimeMs = 20.0f;
        cfg.roomParams.dryWetRatio = 0.15f;
        cfg.roomParams.hfAirAbsorption = 0.15f;
        cfg.nearFieldEnabled = true;
        cfg.pinnaNotchEnabled = true;
        cfg.initialAzimuthDeg = 35.0f;
        cfg.initialElevationDeg = 10.0f;
        cfg.initialDistanceM = 1.5f;
        cfg.monoTo3dEnabled = false;
        cfg.usePartitionedFft = true;
        cfg.strictLiveParityMode = true;

        std::vector<float> exported;
        auto res = arbiter::OfflineExportEngine::renderBuffer(inBuf, cfg, KEMAR_BIN_PATH, exported);
        if (!res.success || exported.size() != kFrames * 2) {
            fail("10 s static parity export failed");
        }

        std::vector<float> liveRef = runLiveReferenceChain(inBuf.samples, kSr, cfg);
        if (liveRef.size() != exported.size()) {
            fail("Size mismatch in static parity test");
        }

        float maxDelta = 0.0f;
        for (size_t i = 0; i < exported.size(); ++i) {
            maxDelta = std::max(maxDelta, std::fabs(exported[i] - liveRef[i]));
        }
        std::printf("[PASS] 10s Static Studio Parity (Partitioned FFT vs Live FIR): max |delta| = %.8f (gate <= 1e-4), elapsed = %.1f ms\n",
                    maxDelta, res.renderElapsedMs);
        if (maxDelta > 1e-4f) {
            fail("Static parity gate exceeded 1e-4");
        }
    }

    // 2. Moving 8D Orbit Parity (10 s @ 30 deg/s): Partitioned FFT overlap-save vs Live FIR
    {
        constexpr size_t kFrames = kSr * 10;
        arbiter::DecodedAudioBuffer inBuf;
        inBuf.sampleRate = kSr;
        inBuf.channels = 1;
        inBuf.samples.resize(kFrames);
        for (size_t i = 0; i < kFrames; ++i) {
            inBuf.samples[i] = 0.25f * static_cast<float>(std::sin(2.0 * kPi * 1000.0 * static_cast<double>(i) / kSr));
        }

        arbiter::OfflineExportConfig cfg;
        cfg.presetId = "orbit_8d";
        cfg.presetName = "8D Orbit";
        cfg.roomEnabled = true;
        cfg.roomMode = 1;
        cfg.roomParams.rt60Seconds = 1.2f;
        cfg.roomParams.roomSizeMeters = 10.0f;
        cfg.roomParams.mixTimeMs = 40.0f;
        cfg.roomParams.dryWetRatio = 0.40f;
        cfg.motionPath = arbiter::ExportMotionPath::Orbit;
        cfg.motionSpeedDegPerSec = 30.0f;
        cfg.elevationBobAmpDeg = 12.0f;
        cfg.monoTo3dEnabled = false;
        cfg.usePartitionedFft = true;
        cfg.strictLiveParityMode = true;

        std::vector<float> exported;
        auto res = arbiter::OfflineExportEngine::renderBuffer(inBuf, cfg, KEMAR_BIN_PATH, exported);
        if (!res.success || exported.size() != kFrames * 2) {
            fail("10 s moving orbit parity export failed");
        }

        std::vector<float> liveRef = runLiveReferenceChain(inBuf.samples, kSr, cfg);
        float maxDelta = 0.0f;
        for (size_t i = 0; i < exported.size(); ++i) {
            maxDelta = std::max(maxDelta, std::fabs(exported[i] - liveRef[i]));
        }
        std::printf("[PASS] 10s Moving 8D Orbit Parity (Partitioned FFT vs Live FIR): max |delta| = %.8f (gate <= 1e-4), elapsed = %.1f ms\n",
                    maxDelta, res.renderElapsedMs);
        if (maxDelta > 1e-4f) {
            fail("Moving orbit parity gate exceeded 1e-4");
        }
    }

    // 3. 3-Minute Track Render Speed Gate (<= 2.0 s desktop target)
    {
        constexpr size_t kFrames3Min = static_cast<size_t>(kSr) * 180; // 3 minutes = 8,640,000 frames
        arbiter::DecodedAudioBuffer inBuf;
        inBuf.sampleRate = kSr;
        inBuf.channels = 2;
        inBuf.samples.resize(kFrames3Min * 2);
        // Fast deterministic waveform generation (periodic LUT to keep test setup instant)
        std::vector<float> cycle(480);
        for (size_t i = 0; i < 480; ++i) {
            cycle[i] = 0.25f * static_cast<float>(std::sin(2.0 * kPi * static_cast<double>(i) / 48.0));
        }
        for (size_t i = 0; i < kFrames3Min; ++i) {
            const float s = cycle[i % 480];
            inBuf.samples[i * 2] = s;
            inBuf.samples[i * 2 + 1] = s * 0.9f;
        }

        arbiter::OfflineExportConfig cfg;
        cfg.presetId = "studio";
        cfg.presetName = "Studio";
        cfg.roomEnabled = true;
        cfg.roomMode = 1;
        cfg.roomParams.rt60Seconds = 0.4f;
        cfg.roomParams.roomSizeMeters = 4.0f;
        cfg.roomParams.mixTimeMs = 20.0f;
        cfg.roomParams.dryWetRatio = 0.15f;
        cfg.roomTailSeconds = 0.0f;
        cfg.lufsNormalizationEnabled = false;
        cfg.limiterEnabled = true;
        cfg.usePartitionedFft = true;

        std::vector<float> outBuf;
        auto res = arbiter::OfflineExportEngine::renderBuffer(inBuf, cfg, KEMAR_BIN_PATH, outBuf);
        if (!res.success || res.outputFrames != kFrames3Min) {
            fail("3-minute benchmark render failed");
        }
        const double sec = res.renderElapsedMs / 1000.0;
        std::printf("[PASS] 3-Minute Track Render Benchmark (48 kHz stereo, Partitioned FFT): %.3f s (gate <= 2.0 s, %.1fx realtime)\n",
                    sec, 180.0 / std::max(0.001, sec));
        if (sec > 2.0) {
            std::cerr << "[FAIL] 3-minute render time " << sec << " s exceeded 2.0 s desktop gate!\n";
            return 1;
        }
    }

    std::printf("ALL EXPORT PARITY & BENCHMARK TESTS PASSED\n");
    return 0;
}
