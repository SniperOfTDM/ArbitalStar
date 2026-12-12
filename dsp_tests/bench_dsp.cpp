#include "dsp/DspChain.h"
#include "dsp/dynamics/GainNode.h"
#include "dsp/dynamics/Limiter.h"
#include "dsp/dynamics/NormalizerNode.h"
#include "dsp/eq/EqualizerNode.h"
#include "dsp/spatial/HrtfDatabase.h"
#include "dsp/spatial/SpatializerNode.h"

#include <algorithm>
#include <chrono>
#include <cmath>
#include <iomanip>
#include <iostream>
#include <memory>
#include <vector>

#ifndef KEMAR_BIN_PATH
#define KEMAR_BIN_PATH "app/src/main/assets/hrtf/kemar_full.bin"
#endif

namespace {

constexpr double kPi = 3.14159265358979323846;

double computeEnergy(const std::vector<float>& ir) {
    double e = 0.0;
    for (float x : ir) e += static_cast<double>(x) * x;
    return e;
}

// Cross-correlation lag between Left and Right HRIRs in microseconds (positive = right ear leads)
double computeItdUs(const std::vector<float>& leftIr, const std::vector<float>& rightIr, int sr) {
    const int n = static_cast<int>(leftIr.size());
    constexpr int kMaxLag = 48; // +/- 1.0 ms @ 48 kHz
    int bestLag = 0;
    double bestCorr = -1e18;
    for (int lag = -kMaxLag; lag <= kMaxLag; ++lag) {
        double corr = 0.0;
        for (int i = 0; i < n; ++i) {
            int j = i + lag;
            if (j >= 0 && j < n) {
                corr += static_cast<double>(leftIr[i]) * static_cast<double>(rightIr[j]);
            }
        }
        if (corr > bestCorr) {
            bestCorr = corr;
            bestLag = lag;
        }
    }
    return (static_cast<double>(bestLag) * 1e6) / static_cast<double>(sr);
}

} // namespace

int main() {
    constexpr int kSr = 48000;
    constexpr int kIrLen = 128;

    arbiter::HrtfDatabase db;
    if (!db.loadFromFile(KEMAR_BIN_PATH)) {
        std::cerr << "Failed to load KEMAR dataset: " << KEMAR_BIN_PATH << "\n";
        return 1;
    }

    std::cout << "=== ArbitalStar KEMAR ITD / ILD Horizontal Sweep (el=0 deg, 48 kHz) ===\n";
    std::cout << "azimuth_deg,itd_us,ild_db\n";
    std::vector<float> irL(kIrLen), irR(kIrLen);
    for (int az = -180; az <= 180; az += 15) {
        float normAz = static_cast<float>((az % 360 + 360) % 360);
        db.getInterpolatedHrir(normAz, 0.0f, irL.data(), irR.data(), kIrLen, kSr);
        double eL = std::max(computeEnergy(irL), 1e-12);
        double eR = std::max(computeEnergy(irR), 1e-12);
        double ildDb = 10.0 * std::log10(eR / eL);
        double itdUs = computeItdUs(irL, irR, kSr);
        std::cout << az << "," << std::fixed << std::setprecision(1) << itdUs << "," << std::setprecision(2) << ildDb << "\n";
    }

    // Measure full 5-node DSP chain callback timing over 10,000 blocks of 256 frames (53.33 s of audio)
    constexpr int kBlock = 256;
    constexpr int kBlocks = 10000;
    const double budgetUs = (static_cast<double>(kBlock) * 1e6) / static_cast<double>(kSr); // 5333.3 us

    arbiter::DspChain chain;
    auto gain = std::make_unique<arbiter::GainNode>();
    auto eq = std::make_unique<arbiter::EqualizerNode>();
    auto spatial = std::make_unique<arbiter::SpatializerNode>();
    auto norm = std::make_unique<arbiter::NormalizerNode>();
    auto limiter = std::make_unique<arbiter::Limiter>();

    auto* spatialPtr = spatial.get();
    if (!spatialPtr->initFromFile(KEMAR_BIN_PATH, kBlock, kSr)) {
        std::cerr << "Failed to initialize SpatializerNode\n";
        return 1;
    }
    eq->setEnabled(true);
    eq->setBandGain(0, 3.0f);
    eq->setBandGain(2, -1.5f);
    eq->setBandGain(4, 2.5f);
    spatialPtr->setSpatializerEnabled(true);
    spatialPtr->setEnhancedElevationEnabled(true);
    norm->setEnabled(true);
    limiter->setAudioGlazeEnabled(true);

    chain.addNode(std::move(gain));
    chain.addNode(std::move(eq));
    chain.addNode(std::move(spatial));
    chain.addNode(std::move(norm));
    chain.addNode(std::move(limiter));
    chain.configureAll(kSr, 2);

    std::vector<float> buf(kBlock * 2);
    for (int i = 0; i < kBlock; ++i) {
        float s = 0.35f * std::sin(2.0f * static_cast<float>(kPi) * 440.0f * static_cast<float>(i) / static_cast<float>(kSr));
        buf[i * 2] = s;
        buf[i * 2 + 1] = -s;
    }

    // Warmup
    for (int b = 0; b < 200; ++b) {
        chain.process(buf.data(), kBlock, 2);
    }

    double sumUs = 0.0;
    double maxUs = 0.0;
    int overBudget = 0;
    for (int b = 0; b < kBlocks; ++b) {
        spatialPtr->setSphericalPosition(static_cast<float>((b * 3) % 360), 30.0f * std::sin(b * 0.05f), 1.4f);
        auto t0 = std::chrono::steady_clock::now();
        chain.process(buf.data(), kBlock, 2);
        auto t1 = std::chrono::steady_clock::now();
        double us = std::chrono::duration<double, std::micro>(t1 - t0).count();
        sumUs += us;
        if (us > maxUs) maxUs = us;
        if (us > budgetUs) ++overBudget;
    }

    double meanUs = sumUs / static_cast<double>(kBlocks);
    double budgetPct = (meanUs / budgetUs) * 100.0;
    std::cout << "\n=== Full 5-Node DSP Callback Benchmark (256 frames @ 48 kHz = 5333.3 us budget) ===\n";
    std::cout << std::fixed << std::setprecision(2)
              << "Blocks:      " << kBlocks << " (53.33 s continuous audio, live orbiting source)\n"
              << "Mean time:   " << meanUs << " us (" << budgetPct << "% of real-time budget)\n"
              << "Worst block: " << maxUs << " us\n"
              << "Overruns:    " << overBudget << "\n";
    return 0;
}
