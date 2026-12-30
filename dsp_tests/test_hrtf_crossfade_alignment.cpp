#include "dsp/spatial/HrirRenderWorker.h"
#include "dsp/spatial/HrtfDatabase.h"
#include "dsp/spatial/SpatializerNode.h"

#include <algorithm>
#include <cmath>
#include <complex>
#include <cstring>
#include <fstream>
#include <iomanip>
#include <iostream>
#include <vector>

#ifndef KEMAR_BIN_PATH
#define KEMAR_BIN_PATH "app/src/main/assets/hrtf/kemar_full.bin"
#endif

namespace {
constexpr double kPi = 3.14159265358979323846;

double dftMag(const float* ir, int len, double freqHz, int sr) {
    std::complex<double> acc(0.0, 0.0);
    const double w = -2.0 * kPi * freqHz / static_cast<double>(sr);
    for (int i = 0; i < len; ++i) {
        acc += static_cast<double>(ir[i]) * std::complex<double>(std::cos(w * i), std::sin(w * i));
    }
    return std::abs(acc);
}

// Writes a valid synthetic 256-tap HRTF pack whose impulses are shifted by +24 samples (0.5 ms @ 48 kHz)
// relative to KEMAR — exactly simulating swapping KEMAR (128-tap) <-> KU100/FABIAN (256-tap) with onset offset!
bool writeShifted256Pack(const arbiter::HrtfDatabase& kemar, const std::string& path, int extraDelaySamples) {
    const uint32_t numDirs = static_cast<uint32_t>(kemar.getDirectionCount());
    const uint32_t srcLen = kemar.getIrLength();
    const uint32_t dstLen = 256;
    const uint32_t sr = kemar.getSampleRate();

    std::ofstream f(path, std::ios::binary);
    if (!f) return false;
    f.write(reinterpret_cast<const char*>(&numDirs), 4);
    f.write(reinterpret_cast<const char*>(&dstLen), 4);
    f.write(reinterpret_cast<const char*>(&sr), 4);

    std::vector<int16_t> outL(dstLen, 0), outR(dstLen, 0);
    for (size_t i = 0; i < numDirs; ++i) {
        float az = 0.0f, el = 0.0f;
        const int16_t* rawL = nullptr;
        const int16_t* rawR = nullptr;
        kemar.getRawEntry(i, az, el, rawL, rawR);
        std::fill(outL.begin(), outL.end(), 0);
        std::fill(outR.begin(), outR.end(), 0);
        for (uint32_t k = 0; k < srcLen; ++k) {
            int dstIdx = static_cast<int>(k) + extraDelaySamples;
            if (dstIdx >= 0 && dstIdx < static_cast<int>(dstLen)) {
                outL[static_cast<size_t>(dstIdx)] = rawL[k];
                outR[static_cast<size_t>(dstIdx)] = rawR[k];
            }
        }
        f.write(reinterpret_cast<const char*>(&el), sizeof(float));
        f.write(reinterpret_cast<const char*>(&az), sizeof(float));
        f.write(reinterpret_cast<const char*>(outL.data()), static_cast<std::streamsize>(dstLen * sizeof(int16_t)));
        f.write(reinterpret_cast<const char*>(outR.data()), static_cast<std::streamsize>(dstLen * sizeof(int16_t)));
    }
    return f.good();
}
} // namespace

int main() {
    constexpr int kSr = 48000;
    arbiter::HrtfDatabase kemar;
    if (!kemar.loadFromFile(KEMAR_BIN_PATH)) {
        std::cerr << "[FAIL] Failed to load KEMAR\n";
        return 1;
    }

    // 1. Direct phase-alignment test: KEMAR @ 0 deg vs 24-sample (0.5 ms) delayed KU100-like HRIR
    //    At 1 kHz, 0.5 ms delay is EXACT 180 deg phase cancellation -> unaligned 50/50 crossfade cancels!
    std::vector<float> refL(256, 0.0f), refR(256, 0.0f);
    kemar.getInterpolatedHrir(0.0f, 0.0f, refL.data(), refR.data(), 128, kSr, 1.0f);
    std::vector<float> unalignedL(256, 0.0f), unalignedR(256, 0.0f);
    for (int i = 0; i < 128; ++i) {
        unalignedL[static_cast<size_t>(i + 24)] = refL[static_cast<size_t>(i)];
        unalignedR[static_cast<size_t>(i + 24)] = refR[static_cast<size_t>(i)];
    }

    // Measure 50/50 mid-crossfade comb notch at 1 kHz BEFORE alignment
    std::vector<float> mixUnaligned(256), mixAligned(256);
    for (int i = 0; i < 256; ++i) mixUnaligned[static_cast<size_t>(i)] = 0.5f * (refL[static_cast<size_t>(i)] + unalignedL[static_cast<size_t>(i)]);
    double refMag1k = dftMag(refL.data(), 256, 1000.0, kSr);
    double unalignedMixMag1k = dftMag(mixUnaligned.data(), 256, 1000.0, kSr);
    double unalignedDropDb = 20.0 * std::log10(std::max(refMag1k, 1e-9) / std::max(unalignedMixMag1k, 1e-9));

    // Align via HrirRenderWorker::alignHrirPairToReference
    std::vector<float> alignedL = unalignedL;
    std::vector<float> alignedR = unalignedR;
    float estLagL = 0.0f, estLagR = 0.0f;
    arbiter::HrirRenderWorker::alignHrirPairToReference(refL.data(), refR.data(), 256,
                                                        alignedL.data(), alignedR.data(), 256,
                                                        &estLagL, &estLagR);
    for (int i = 0; i < 256; ++i) mixAligned[static_cast<size_t>(i)] = 0.5f * (refL[static_cast<size_t>(i)] + alignedL[static_cast<size_t>(i)]);
    double alignedMixMag1k = dftMag(mixAligned.data(), 256, 1000.0, kSr);
    double alignedDropDb = 20.0 * std::log10(std::max(refMag1k, 1e-9) / std::max(alignedMixMag1k, 1e-9));

    // 2. End-to-end live SpatializerNode pack hot-swap during a 1 kHz sine @ 0 deg azimuth
    const std::string tmpPack = "tmp_shifted_256_hrtf.bin";
    if (!writeShifted256Pack(kemar, tmpPack, 24)) {
        std::cerr << "[FAIL] Failed to write synthetic 256-tap shifted pack\n";
        return 1;
    }

    arbiter::SpatializerNode node;
    if (!node.initFromFile(KEMAR_BIN_PATH, 256, kSr)) {
        std::cerr << "[FAIL] SpatializerNode init failed\n";
        return 1;
    }
    node.setSpatializerEnabled(true);
    node.setRoomMode(0);
    node.setStereoSpreadDeg(0.0f);
    node.setPosition(0.0f, 0.0f, -1.5f);
    node.setDatasetCrossfadeLongEnabled(false); // 24 ms default
    node.waitForWorkerIdleForBench();

    constexpr int kBlock = 256;
    std::vector<float> buf(kBlock * 2);
    int sampleIdx = 0;
    auto runSineBlock = [&]() -> double {
        for (int i = 0; i < kBlock; ++i) {
            float s = 0.4f * static_cast<float>(std::sin(2.0 * kPi * 1000.0 * static_cast<double>(sampleIdx++) / static_cast<double>(kSr)));
            buf[static_cast<size_t>(i) * 2] = s;
            buf[static_cast<size_t>(i) * 2 + 1] = s;
        }
        node.process(buf.data(), kBlock, 2);
        double sq = 0.0;
        for (int i = 0; i < kBlock; ++i) sq += static_cast<double>(buf[static_cast<size_t>(i) * 2]) * buf[static_cast<size_t>(i) * 2];
        return std::sqrt(sq / kBlock);
    };

    // Warm up KEMAR (skip bypass fade-in)
    double steadyRms = 0.0;
    for (int b = 0; b < 20; ++b) steadyRms = runSineBlock();

    // Hot-swap to the 24-sample-delayed 256-tap pack & track minimum RMS during the 24 ms crossfade
    if (!node.loadExternalHrtfFile(tmpPack.c_str())) {
        std::cerr << "[FAIL] loadExternalHrtfFile failed\n";
        return 1;
    }
    node.waitForWorkerIdleForBench();
    double minFadeRms = 1e9;
    for (int b = 0; b < 12; ++b) {
        double r = runSineBlock();
        if (r < minFadeRms) minFadeRms = r;
    }
    double liveDipDb = 20.0 * std::log10(std::max(steadyRms, 1e-9) / std::max(minFadeRms, 1e-9));

    // Also test 120 ms A/B crossfade toggle
    node.setDatasetCrossfadeLongEnabled(true);
    node.useBuiltInHrtf();
    node.waitForWorkerIdleForBench();
    double minLongFadeRms = 1e9;
    for (int b = 0; b < 30; ++b) {
        double r = runSineBlock();
        if (r < minLongFadeRms) minLongFadeRms = r;
    }
    double liveLongDipDb = 20.0 * std::log10(std::max(steadyRms, 1e-9) / std::max(minLongFadeRms, 1e-9));

    std::remove(tmpPack.c_str());

    std::cout << std::fixed << std::setprecision(3)
              << "test_hrtf_crossfade_alignment: estLag=(" << estLagL << ", " << estLagR
              << ") samples, unaligned 1kHz combDrop=" << unalignedDropDb
              << " dB -> aligned=" << alignedDropDb
              << " dB (gate < 0.5 dB), live 24ms swap dip=" << liveDipDb
              << " dB, live 120ms swap dip=" << liveLongDipDb << " dB (gate < 1.5 dB)\n";

    if (std::abs(estLagL - 24.0f) > 0.25f ||
        unalignedDropDb < 15.0 ||
        alignedDropDb >= 0.5 ||
        liveDipDb >= 1.5 ||
        liveLongDipDb >= 1.5) {
        std::cerr << "[FAIL] HRTF pack crossfade phase alignment failed gate!\n";
        return 1;
    }
    std::cout << "test_hrtf_crossfade_alignment PASSED!\n";
    return 0;
}
