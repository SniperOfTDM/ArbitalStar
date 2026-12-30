#include "dsp/spatial/RoomEngine.h"

#include <cmath>
#include <iomanip>
#include <iostream>

namespace {
constexpr double kPi = 3.14159265358979323846;

double measureEarlyBandEnergy(arbiter::RoomEngine& engine, const double* freqs, int count, int sr) {
    double sum = 0.0;
    for (int f = 0; f < count; ++f) {
        engine.reset();
        constexpr int kWarmup = 2048;
        constexpr int kMeas = 4096;
        double e = 0.0;
        for (int i = 0; i < kWarmup + kMeas; ++i) {
            float s = static_cast<float>(0.5 * std::sin(2.0 * kPi * freqs[f] * i / sr));
            float outL = 0.0f, outR = 0.0f;
            engine.processEarlyOnlySample(s, s, outL, outR);
            if (i >= kWarmup) {
                e += static_cast<double>(outL) * outL + static_cast<double>(outR) * outR;
            }
        }
        sum += e / static_cast<double>(kMeas);
    }
    return sum / static_cast<double>(count);
}
} // namespace

int main() {
    constexpr int kSr = 48000;
    const double lfFreqs[] = {90.0, 125.0, 160.0, 195.0, 220.0};
    const double hfFreqs[] = {4500.0, 5800.0, 7100.0, 8400.0, 9600.0};

    // 1. Verify exact material damping tables match Stage 2.3 specification
    struct Expected {
        arbiter::WallMaterial mat;
        const char* name;
        float lo, mid, hi;
    };
    const Expected table[] = {
        {arbiter::WallMaterial::Plaster,  "Plaster",  0.05f, 0.10f, 0.15f},
        {arbiter::WallMaterial::Wood,     "Wood",     0.10f, 0.15f, 0.20f},
        {arbiter::WallMaterial::Glass,    "Glass",    0.02f, 0.05f, 0.10f},
        {arbiter::WallMaterial::Concrete, "Concrete", 0.03f, 0.05f, 0.08f},
        {arbiter::WallMaterial::Carpet,   "Carpet",   0.40f, 0.60f, 0.75f},
    };
    for (const auto& ex : table) {
        float lo = -1.0f, mid = -1.0f, hi = -1.0f;
        arbiter::RoomEngine::wallMaterialDamping(ex.mat, lo, mid, hi);
        if (std::abs(lo - ex.lo) > 1e-5f || std::abs(mid - ex.mid) > 1e-5f || std::abs(hi - ex.hi) > 1e-5f) {
            std::cerr << "[FAIL] Wall material mismatch for " << ex.name << "\n";
            return 1;
        }
    }

    // 2. Measure acoustic early reflection energy for Concrete (hard/reflective) vs Carpet (absorptive)
    arbiter::RoomEngine engine;
    engine.configure(kSr);

    arbiter::RoomParams pConcrete = arbiter::RoomEngine::presetParams(arbiter::RoomPreset::Studio);
    arbiter::RoomEngine::wallMaterialDamping(arbiter::WallMaterial::Concrete,
                                             pConcrete.wallDampingLow, pConcrete.wallDampingMid, pConcrete.wallDampingHigh);
    engine.recomputeAndPublishOffAudioThread(pConcrete, 0.5f, 0.0f, -1.5f, kSr, nullptr);
    engine.consumePublishedStateAudioThread();
    double concLf = measureEarlyBandEnergy(engine, lfFreqs, 5, kSr);
    double concHf = measureEarlyBandEnergy(engine, hfFreqs, 5, kSr);

    arbiter::RoomParams pCarpet = pConcrete;
    arbiter::RoomEngine::wallMaterialDamping(arbiter::WallMaterial::Carpet,
                                             pCarpet.wallDampingLow, pCarpet.wallDampingMid, pCarpet.wallDampingHigh);
    engine.recomputeAndPublishOffAudioThread(pCarpet, 0.5f, 0.0f, -1.5f, kSr, nullptr);
    engine.consumePublishedStateAudioThread();
    double carpLf = measureEarlyBandEnergy(engine, lfFreqs, 5, kSr);
    double carpHf = measureEarlyBandEnergy(engine, hfFreqs, 5, kSr);

    double carpVsConcHfDb = 10.0 * std::log10(std::max(carpHf, 1e-18) / std::max(concHf, 1e-18));
    double carpHfVsLfDb = 10.0 * std::log10(std::max(carpHf, 1e-18) / std::max(carpLf, 1e-18));

    std::cout << std::fixed << std::setprecision(2)
              << "test_wall_materials: Carpet vs Concrete HF=" << carpVsConcHfDb
              << " dB (must be < -6 dB), Carpet HF vs LF=" << carpHfVsLfDb
              << " dB (must be < -3 dB), Concrete LF=" << concLf << ", HF=" << concHf << "\n";

    if (carpVsConcHfDb > -6.0 || carpHfVsLfDb > -3.0) {
        std::cerr << "[FAIL] Wall material absorption ordering failed!\n";
        return 1;
    }
    std::cout << "test_wall_materials PASSED!\n";
    return 0;
}
