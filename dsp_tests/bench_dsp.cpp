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

// Deterministic xorshift64 + Box-Muller Gaussian for reproducible Scenario B/C noise
struct DeterministicRng {
    uint64_t state = 0x9E3779B97F4A7C15ULL;
    uint64_t nextU64() {
        uint64_t x = state;
        x ^= x << 13;
        x ^= x >> 7;
        x ^= x << 17;
        state = x;
        return x;
    }
    double nextUniform01() {
        return (static_cast<double>(nextU64() >> 11) + 0.5) * (1.0 / 9007199254740992.0);
    }
    double nextGaussian() {
        double u1 = std::max(1e-12, nextUniform01());
        double u2 = nextUniform01();
        return std::sqrt(-2.0 * std::log(u1)) * std::cos(2.0 * kPi * u2);
    }
};

uint64_t fnv1aFloatBuffer(uint64_t hash, const float* data, size_t count) {
    for (size_t i = 0; i < count; ++i) {
        uint32_t bits = 0;
        std::memcpy(&bits, &data[i], sizeof(uint32_t));
        // Normalize -0.0f to +0.0f for deterministic hashing
        if (bits == 0x80000000u) bits = 0u;
        hash ^= static_cast<uint64_t>(bits);
        hash *= 1099511628211ULL;
    }
    return hash;
}

double percentileSorted(const std::vector<double>& sorted, double p) {
    if (sorted.empty()) return 0.0;
    size_t idx = static_cast<size_t>(std::min(
        static_cast<double>(sorted.size() - 1),
        std::floor(p * static_cast<double>(sorted.size() - 1))));
    return sorted[idx];
}

void runScenarioA360Orbit() {
    constexpr int kSr = 48000;
    constexpr int kBlock = 256;
    constexpr int kTotalSeconds = 10;
    constexpr int kBlocks = (kSr * kTotalSeconds) / kBlock; // 1875 blocks = 10.0 s
    const double budgetUs = (static_cast<double>(kBlock) * 1e6) / static_cast<double>(kSr);

    arbiter::DspChain chain;
    auto gain = std::make_unique<arbiter::GainNode>();
    auto eq = std::make_unique<arbiter::EqualizerNode>();
    auto spatial = std::make_unique<arbiter::SpatializerNode>();
    auto norm = std::make_unique<arbiter::NormalizerNode>();
    auto limiter = std::make_unique<arbiter::Limiter>();

    auto* spatialPtr = spatial.get();
    if (!spatialPtr->initFromFile(KEMAR_BIN_PATH, kBlock, kSr)) return;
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
    // Warmup
    for (int b = 0; b < 50; ++b) {
        for (int i = 0; i < kBlock; ++i) {
            float s = 0.25f * std::sin(2.0f * static_cast<float>(kPi) * 440.0f * static_cast<float>(i) / static_cast<float>(kSr));
            buf[i * 2] = s;
            buf[i * 2 + 1] = s;
        }
        spatialPtr->waitForWorkerIdleForBench();
        chain.process(buf.data(), kBlock, 2);
    }
    spatialPtr->waitForWorkerIdleForBench();
    spatialPtr->resetHrirTelemetry();

    std::vector<double> timesUs;
    timesUs.reserve(kBlocks);
    uint64_t hash = 14695981039346656037ULL;
    float prevL = 0.0f, prevR = 0.0f;
    float maxStep = 0.0f;
    int overruns = 0;
    int sampleIdx = 0;

    for (int b = 0; b < kBlocks; ++b) {
        double tSec = (static_cast<double>(b) * kBlock) / static_cast<double>(kSr);
        float az = static_cast<float>(std::fmod(tSec * 360.0, 360.0));
        spatialPtr->setSphericalPosition(az, 0.0f, 1.5f);

        for (int i = 0; i < kBlock; ++i) {
            float s = 0.25f * std::sin(2.0f * static_cast<float>(kPi) * 440.0f * static_cast<float>(sampleIdx++) / static_cast<float>(kSr));
            buf[i * 2] = s;
            buf[i * 2 + 1] = s;
        }

        // Let off-thread worker publish previous block's target before timing the audio callback
        // (simulates real-time 5.33 ms pacing and guarantees deterministic output hash run-to-run)
        spatialPtr->waitForWorkerIdleForBench();

        auto t0 = std::chrono::steady_clock::now();
        chain.process(buf.data(), kBlock, 2);
        auto t1 = std::chrono::steady_clock::now();

        double us = std::chrono::duration<double, std::micro>(t1 - t0).count();
        timesUs.push_back(us);
        if (us > budgetUs) ++overruns;

        hash = fnv1aFloatBuffer(hash, buf.data(), buf.size());
        for (int i = 0; i < kBlock; ++i) {
            if (b > 2) {
                maxStep = std::max(maxStep, std::max(std::abs(buf[i * 2] - prevL), std::abs(buf[i * 2 + 1] - prevR)));
            }
            prevL = buf[i * 2];
            prevR = buf[i * 2 + 1];
        }
    }

    std::sort(timesUs.begin(), timesUs.end());
    auto tel = spatialPtr->getHrirTelemetry();
    double cfPct = tel.totalSubBlocks > 0
        ? (100.0 * static_cast<double>(tel.crossfadeActiveSubBlocks) / static_cast<double>(tel.totalSubBlocks))
        : 0.0;
    double refreshPerSec = static_cast<double>(tel.totalRefreshCount) / static_cast<double>(kTotalSeconds);

    std::cout << "\n=== Scenario A: 360 deg/s Synthetic Orbit (10 s @ 48 kHz, 256-frame blocks) ===\n";
    std::cout << std::fixed << std::setprecision(2)
              << "Callback p50/p95/p99/p99.9/max (us): "
              << percentileSorted(timesUs, 0.50) << " / "
              << percentileSorted(timesUs, 0.95) << " / "
              << percentileSorted(timesUs, 0.99) << " / "
              << percentileSorted(timesUs, 0.999) << " / "
              << timesUs.back() << "\n"
              << "Overruns (>5333.3 us):    " << overruns << "\n"
              << "HRIR refreshes (total):   " << tel.totalRefreshCount << " (" << refreshPerSec << "/s)\n"
              << "HRIR audio-thread calls:  " << tel.audioThreadRefreshCount << "\n"
              << "HRIR worker calls:        " << tel.workerRefreshCount << "\n"
              << "Worker compute p99/max:   " << tel.workerP99Us << " / " << tel.workerMaxUs << " us\n"
              << "Crossfade active pct:     " << cfPct << "%\n"
              << "Active IR length:         " << tel.activeIrLength << " taps\n"
              << "Max sample step:          " << std::setprecision(5) << maxStep << "\n"
              << "Deterministic output hash: 0x" << std::hex << hash << std::dec << "\n";
}

void runScenarioGyroNoise(const char* label, double sensorHz) {
    constexpr int kSr = 48000;
    constexpr int kBlock = 256;
    constexpr int kTotalSeconds = 10;
    constexpr int kBlocks = (kSr * kTotalSeconds) / kBlock;
    constexpr double kNoiseRmsDeg = 2.0;
    constexpr double kYawRateDegPerSec = 90.0; // steady head rotation with 2 deg RMS sensor jitter

    arbiter::SpatializerNode spatial;
    if (!spatial.initFromFile(KEMAR_BIN_PATH, kBlock, kSr)) return;
    spatial.configure(kSr, 2);
    spatial.setSpatializerEnabled(true);
    spatial.setAudioGlazeEnabled(true);

    DeterministicRng rng;
    rng.state = (sensorHz > 100.0) ? 0xC0FFEE123456789BULL : 0xCAFEBABE12345678ULL;

    std::vector<float> buf(kBlock * 2);
    double nextSensorT = 0.0;
    const double sensorDt = 1.0 / sensorHz;
    double lastSensorAz = 0.0;
    double lastSensorEl = 0.0;
    double sqErrSum = 0.0;
    double maxErr = 0.0;
    int errSamples = 0;

    for (int b = 0; b < kBlocks; ++b) {
        double tSec = (static_cast<double>(b) * kBlock) / static_cast<double>(kSr);
        while (nextSensorT <= tSec) {
            double trueAz = std::fmod(nextSensorT * kYawRateDegPerSec, 360.0);
            lastSensorAz = std::fmod(trueAz + rng.nextGaussian() * kNoiseRmsDeg + 360.0, 360.0);
            lastSensorEl = std::clamp(rng.nextGaussian() * (kNoiseRmsDeg * 0.5), -60.0, 60.0);
            spatial.setSphericalPosition(static_cast<float>(lastSensorAz), static_cast<float>(lastSensorEl), 1.5f);
            nextSensorT += sensorDt;
        }
        for (int i = 0; i < kBlock; ++i) {
            float s = 0.20f * std::sin(2.0f * static_cast<float>(kPi) * 440.0f * static_cast<float>(i) / static_cast<float>(kSr));
            buf[i * 2] = s;
            buf[i * 2 + 1] = s;
        }
        spatial.process(buf.data(), kBlock, 2);

        if (b >= 20) {
            double trueAzNow = std::fmod(tSec * kYawRateDegPerSec, 360.0);
            float px = 0.0f, py = 0.0f, pz = -1.0f;
            spatial.getPosition(px, py, pz);
            auto sph = arbiter::cartesianToSpherical(px, py, pz);
            double diff = std::abs(static_cast<double>(sph.azimuthDeg) - trueAzNow);
            if (diff > 180.0) diff = 360.0 - diff;
            sqErrSum += diff * diff;
            if (diff > maxErr) maxErr = diff;
            ++errSamples;
        }
    }

    auto tel = spatial.getHrirTelemetry();
    double rmsErr = std::sqrt(sqErrSum / std::max(1, errSamples));
    std::cout << "\n=== " << label << " (" << static_cast<int>(sensorHz) << " Hz, 2 deg RMS noise, 90 deg/s) ===\n";
    std::cout << std::fixed << std::setprecision(2)
              << "Tracking RMS error:       " << rmsErr << " deg\n"
              << "Tracking max error:       " << maxErr << " deg\n"
              << "HRIR refreshes:           " << tel.totalRefreshCount
              << " (audio=" << tel.audioThreadRefreshCount
              << ", worker=" << tel.workerRefreshCount << ")\n";
}

} // namespace

int main() {
    std::cout << std::unitbuf;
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

    runScenarioA360Orbit();
    runScenarioGyroNoise("Scenario B: Gyro Noise 50 Hz", 50.0);
    runScenarioGyroNoise("Scenario C: Gyro Noise 200 Hz", 200.0);
    return 0;
}
