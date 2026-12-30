#include "dsp/dynamics/Limiter.h"

#include <algorithm>
#include <cmath>
#include <iomanip>
#include <iostream>
#include <vector>

namespace {
constexpr double kPi = 3.14159265358979323846;
}

int main() {
    constexpr int kSr = 48000;
    constexpr int kFrames = 16384;

    // 1. Inter-sample true-peak test: Nyquist/2 (12 kHz) sine shifted by pi/4 has sample peaks = 1.0 (0 dBFS)
    //    Wait: sin(pi/2 * n + pi/4) has sample values +/- 0.7071, so scale by sqrt(2) -> samples +/- 1.0 (0 dBFS)
    //    while true continuous inter-sample peak between samples is sqrt(2) = 1.4142 (+3.01 dBTP)!
    std::vector<float> buf(static_cast<size_t>(kFrames) * 2);
    for (int i = 0; i < kFrames; ++i) {
        const double ang = 2.0 * kPi * (static_cast<double>(kSr) * 0.25) * static_cast<double>(i) / static_cast<double>(kSr) + (kPi * 0.25);
        const float s = static_cast<float>(std::sqrt(2.0) * std::sin(ang)); // samples hit +/- 1.0, inter-sample peak = +3.01 dBTP
        buf[static_cast<size_t>(i) * 2] = s;
        buf[static_cast<size_t>(i) * 2 + 1] = s;
    }

    const float inTp = arbiter::Limiter::measureTruePeak4x(buf.data(), kFrames, 2);
    const double inTpDb = 20.0 * std::log10(std::max<double>(inTp, 1e-9));

    arbiter::Limiter lim;
    lim.configure(kSr, 2);
    lim.setAudioGlazeEnabled(true);
    lim.process(buf.data(), kFrames, 2);

    // Measure 4x oversampled true peak of output after initial 64-sample lookahead warmup
    const float outTp = arbiter::Limiter::measureTruePeak4x(buf.data() + 64 * 2, kFrames - 64, 2);
    const double outTpDb = 20.0 * std::log10(std::max<double>(outTp, 1e-9));

    // 2. Verify transparent pass-through below knee (-12 dBFS sine -> gain ~ 1.000)
    std::vector<float> quiet(4096 * 2);
    for (int i = 0; i < 4096; ++i) {
        float s = 0.25f * static_cast<float>(std::sin(2.0 * kPi * 1000.0 * i / kSr));
        quiet[static_cast<size_t>(i) * 2] = s;
        quiet[static_cast<size_t>(i) * 2 + 1] = s;
    }
    lim.reset();
    lim.process(quiet.data(), 4096, 2);
    float quietPeak = arbiter::Limiter::measureTruePeak4x(quiet.data() + 128 * 2, 4096 - 128, 2);

    std::cout << std::fixed << std::setprecision(3)
              << "test_true_peak_limiter: inTP=" << inTpDb << " dBTP (" << inTp
              << "), outTP=" << outTpDb << " dBTP (gate <= -1.0 dBTP, lin=" << outTp
              << "), quietPeak=" << quietPeak << " (expected ~0.250), lookahead=" << lim.getLookaheadSamples() << "\n";

    if (inTpDb < 2.5 || outTpDb > -0.95 || std::abs(quietPeak - 0.25f) > 0.015f || lim.getLookaheadSamples() != 32) {
        std::cerr << "[FAIL] True-peak lookahead limiter failed gate!\n";
        return 1;
    }
    std::cout << "test_true_peak_limiter PASSED!\n";
    return 0;
}
