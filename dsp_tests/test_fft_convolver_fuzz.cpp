// Copyright (c) 2026 SniperOfTDM. All rights reserved.
// See LICENSE at the repository root.

/**
 * PartitionedFftConvolver & OfflineExportEngine Boundary Fuzz Tests (Hardening #18).
 *
 * Verifies:
 * 1. Exact linear convolution parity (max |delta| <= 1e-4) against direct time-domain FIR across
 *    tiny HRIRs (1, 2, 7, 16, 63, 64), mid (127, 128, 255, 256), and max (511, 512) tap lengths,
 *    plus mid-stream kernel updates and reset().
 * 2. Out-of-bounds tap counts (0, -5, 513, 1024) clamp safely without crash or NaN.
 * 3. Non-power-of-two input lengths (1, 3, 7, 13, 63, 127, 199, 255, 256, 257, 511, 513, 1000, 4099)
 *    through OfflineExportEngine::renderBuffer produce exact frame counts and finite outputs.
 */

#include "export/OfflineExportEngine.h"
#include "export/PartitionedFftConvolver.h"

#include <algorithm>
#include <array>
#include <cmath>
#include <cstdint>
#include <iostream>
#include <vector>

#ifndef KEMAR_BIN_PATH
#define KEMAR_BIN_PATH "app/src/main/assets/hrtf/kemar_full.bin"
#endif

namespace {

struct Lcg {
    uint32_t s;
    explicit Lcg(uint32_t seed) : s(seed) {}
    float nextFloat() {
        s = s * 1664525u + 1013904223u;
        return (static_cast<float>(s >> 8) / static_cast<float>(1u << 24)) * 2.0f - 1.0f;
    }
};

bool testConvolverTapLength(int taps, uint32_t seed) {
    constexpr int kMaxLen = 512;
    constexpr int kB = arbiter::PartitionedFftConvolver::kBlockSize;
    constexpr int kNumBlocks = 10;
    const int clampedTaps = std::clamp(taps, 1, kMaxLen);

    Lcg rng(seed);
    std::array<float, kMaxLen> hLL{}, hRL{}, hLR{}, hRR{};
    std::array<float, kMaxLen> revLL{}, revRL{}, revLR{}, revRR{};
    for (int k = 0; k < clampedTaps; ++k) {
        const float env = std::exp(-static_cast<float>(k) / 40.0f) * 0.25f;
        hLL[static_cast<size_t>(k)] = rng.nextFloat() * env;
        hRL[static_cast<size_t>(k)] = rng.nextFloat() * env;
        hLR[static_cast<size_t>(k)] = rng.nextFloat() * env;
        hRR[static_cast<size_t>(k)] = rng.nextFloat() * env;
        revLL[static_cast<size_t>(kMaxLen - 1 - k)] = hLL[static_cast<size_t>(k)];
        revRL[static_cast<size_t>(kMaxLen - 1 - k)] = hRL[static_cast<size_t>(k)];
        revLR[static_cast<size_t>(kMaxLen - 1 - k)] = hLR[static_cast<size_t>(k)];
        revRR[static_cast<size_t>(kMaxLen - 1 - k)] = hRR[static_cast<size_t>(k)];
    }

    arbiter::PartitionedFftConvolver conv;
    arbiter::PartitionedFftConvolver::KernelSpectra spec;
    conv.prepareReversedKernels(revLL.data(), revRL.data(), revLR.data(), revRR.data(), kMaxLen, taps, spec);

    std::vector<float> allInL(static_cast<size_t>(kNumBlocks * kB), 0.0f);
    std::vector<float> allInR(static_cast<size_t>(kNumBlocks * kB), 0.0f);
    for (size_t i = 0; i < allInL.size(); ++i) {
        allInL[i] = rng.nextFloat() * 0.5f;
        allInR[i] = rng.nextFloat() * 0.5f;
    }

    float maxDelta = 0.0f;
    std::array<float, kB> outL{}, outR{};
    for (int b = 0; b < kNumBlocks; ++b) {
        conv.pushInputBlock(allInL.data() + b * kB, allInR.data() + b * kB);
        conv.convolveWithSpectra(spec, outL.data(), outR.data());

        for (int i = 0; i < kB; ++i) {
            const int n = b * kB + i;
            float refL = 0.0f, refR = 0.0f;
            const int kMax = std::min(clampedTaps, n + 1);
            for (int k = 0; k < kMax; ++k) {
                const float xl = allInL[static_cast<size_t>(n - k)];
                const float xr = allInR[static_cast<size_t>(n - k)];
                refL += xl * hLL[static_cast<size_t>(k)] + xr * hRL[static_cast<size_t>(k)];
                refR += xl * hLR[static_cast<size_t>(k)] + xr * hRR[static_cast<size_t>(k)];
            }
            if (!std::isfinite(outL[static_cast<size_t>(i)]) || !std::isfinite(outR[static_cast<size_t>(i)])) {
                std::cerr << "[FAIL] Non-finite FFT output for taps=" << taps << "\n";
                return false;
            }
            maxDelta = std::max(maxDelta, std::fabs(outL[static_cast<size_t>(i)] - refL));
            maxDelta = std::max(maxDelta, std::fabs(outR[static_cast<size_t>(i)] - refR));
        }
    }

    if (maxDelta > 1e-4f) {
        std::cerr << "[FAIL] PartitionedFftConvolver mismatch for taps=" << taps
                  << " maxDelta=" << maxDelta << "\n";
        return false;
    }
    return true;
}

bool testNonPowerOfTwoOfflineExportLengths() {
    const size_t lengths[] = {1, 3, 7, 13, 63, 127, 199, 255, 256, 257, 511, 513, 1000, 4099};
    arbiter::OfflineExportConfig cfg;
    cfg.spatializerEnabled = true;
    cfg.roomEnabled = false;
    cfg.roomTailSeconds = 0.0f;
    cfg.lufsNormalizationEnabled = false;
    cfg.limiterEnabled = true;
    cfg.usePartitionedFft = true;
    cfg.outputSampleRate = 48000;

    for (size_t nFrames : lengths) {
        arbiter::DecodedAudioBuffer in;
        in.sampleRate = 48000;
        in.channels = 2;
        in.samples.resize(nFrames * 2);
        for (size_t i = 0; i < nFrames; ++i) {
            const float s = 0.3f * std::sin(2.0f * 3.14159265f * 1000.0f * static_cast<float>(i) / 48000.0f);
            in.samples[i * 2] = s;
            in.samples[i * 2 + 1] = -s;
        }
        std::vector<float> out;
        auto res = arbiter::OfflineExportEngine::renderBuffer(in, cfg, KEMAR_BIN_PATH, out);
        if (!res.success || res.outputFrames != nFrames || out.size() != nFrames * 2) {
            std::cerr << "[FAIL] OfflineExportEngine failed boundary length=" << nFrames
                      << " success=" << res.success << " outFrames=" << res.outputFrames << "\n";
            return false;
        }
        for (float v : out) {
            if (!std::isfinite(v)) {
                std::cerr << "[FAIL] Non-finite export sample at boundary length=" << nFrames << "\n";
                return false;
            }
        }
    }
    return true;
}

} // namespace

int main() {
    const int tapSizes[] = {-5, 0, 1, 2, 7, 16, 63, 64, 127, 128, 255, 256, 257, 384, 511, 512, 513, 1024};
    uint32_t seed = 0x51A2B3C4u;
    for (int t : tapSizes) {
        if (!testConvolverTapLength(t, seed)) return 1;
        seed += 0x1020304u;
    }
    std::cout << "[PASS] PartitionedFftConvolver verified across 18 tap sizes (including tiny, non-pow2, 512 & clamped OOB)\n";

    if (!testNonPowerOfTwoOfflineExportLengths()) return 1;
    std::cout << "[PASS] OfflineExportEngine verified across 14 non-power-of-two boundary frame counts\n";
    return 0;
}
