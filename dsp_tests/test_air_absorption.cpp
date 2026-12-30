#include "dsp/spatial/RoomEngine.h"

#include <cmath>
#include <iomanip>
#include <iostream>

namespace {
constexpr double kPi = 3.14159265358979323846;

double measureAirAttenuationDb(arbiter::RoomEngine& engine, double freqHz, int sr) {
    engine.reset();
    constexpr int kWarmup = 4096;
    constexpr int kMeas = 8192;
    double inSq = 0.0;
    double outSq = 0.0;
    for (int i = 0; i < kWarmup + kMeas; ++i) {
        float s = static_cast<float>(0.5 * std::sin(2.0 * kPi * freqHz * static_cast<double>(i) / static_cast<double>(sr)));
        float l = s, r = s;
        engine.processAirAbsorptionAudioThread(l, r);
        if (i >= kWarmup) {
            inSq += static_cast<double>(s) * s;
            outSq += static_cast<double>(l) * l;
        }
    }
    return 10.0 * std::log10(std::max(inSq, 1e-18) / std::max(outSq, 1e-18));
}
} // namespace

int main() {
    constexpr int kSr = 48000;
    arbiter::RoomEngine engine;
    engine.configure(kSr);

    arbiter::RoomParams p = arbiter::RoomEngine::presetParams(arbiter::RoomPreset::ConcertHall);
    p.hfAirAbsorption = 1.0f;
    // Place source at 30 m distance
    engine.recomputeAndPublishOffAudioThread(p, 0.0f, 0.0f, -30.0f, kSr, nullptr);
    engine.consumePublishedStateAudioThread();

    double att1k = measureAirAttenuationDb(engine, 1000.0, kSr);
    double att4k = measureAirAttenuationDb(engine, 4000.0, kSr);
    double att8k = measureAirAttenuationDb(engine, 8000.0, kSr);

    // Also verify hfAirAbsorption == 0 produces ~0 dB attenuation
    p.hfAirAbsorption = 0.0f;
    engine.recomputeAndPublishOffAudioThread(p, 0.0f, 0.0f, -30.0f, kSr, nullptr);
    engine.consumePublishedStateAudioThread();
    double attOff = measureAirAttenuationDb(engine, 8000.0, kSr);

    double ratio8kTo1k = att8k / std::max(att1k, 1e-6);
    std::cout << std::fixed << std::setprecision(4)
              << "test_air_absorption (30 m): att1k=" << att1k << " dB, att4k=" << att4k
              << " dB, att8k=" << att8k << " dB, ratio(8k/1k)=" << ratio8kTo1k
              << "x (gate >= 5.0x), off_8k=" << attOff << " dB\n";

    if (att8k < 5.0 * att1k || att4k <= att1k || att8k <= att4k || std::abs(attOff) > 0.05) {
        std::cerr << "[FAIL] Air absorption frequency curve failed gate!\n";
        return 1;
    }
    std::cout << "test_air_absorption PASSED!\n";
    return 0;
}
