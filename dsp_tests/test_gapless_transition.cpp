#include "player/GaplessCrossfader.h"

#include <cmath>
#include <iomanip>
#include <iostream>
#include <vector>

namespace {
constexpr double kPi = 3.14159265358979323846;
}

int main() {
    constexpr int kSr = 48000;

    // 1. Sample-accurate 0 ms gapless check:
    //    Split a continuous 1 kHz sine across 3 track boundaries (4 tracks total)
    //    Verify output matches the continuous analytical 1 kHz sine with zero phase jump!
    {
        arbiter::GaplessCrossfader xf;
        xf.configure(kSr);
        xf.setCrossfadeMs(0.0f);

        const int trackLens[4] = {11237, 8191, 13453, 9871};
        std::vector<std::vector<float>> tracks(4);
        int globalFrame = 0;
        for (int t = 0; t < 4; ++t) {
            tracks[static_cast<size_t>(t)].resize(static_cast<size_t>(trackLens[t]) * 2);
            for (int i = 0; i < trackLens[t]; ++i) {
                float s = static_cast<float>(std::sin(2.0 * kPi * 1000.0 * static_cast<double>(globalFrame) / static_cast<double>(kSr)));
                tracks[static_cast<size_t>(t)][static_cast<size_t>(i) * 2] = s;
                tracks[static_cast<size_t>(t)][static_cast<size_t>(i) * 2 + 1] = s;
                ++globalFrame;
            }
        }

        std::vector<float> out;
        xf.renderTrackSequence(tracks, out);
        const int outFrames = static_cast<int>(out.size() / 2);
        double maxErr = 0.0;
        for (int i = 0; i < outFrames; ++i) {
            double expected = std::sin(2.0 * kPi * 1000.0 * static_cast<double>(i) / static_cast<double>(kSr));
            double err = std::abs(static_cast<double>(out[static_cast<size_t>(i) * 2]) - expected);
            if (err > maxErr) maxErr = err;
        }
        std::cout << std::fixed << std::setprecision(7)
                  << "test_gapless_transition (0 ms across 3 boundaries): frames=" << outFrames
                  << " (exp " << globalFrame << "), maxErr=" << maxErr << " (gate < 1e-5)\n";
        if (outFrames != globalFrame || maxErr >= 1e-5) {
            std::cerr << "[FAIL] 0 ms gapless transition introduced phase discontinuity!\n";
            return 1;
        }
    }

    // 2. Configurable sample-level crossfade (5 ms default & 100 ms):
    //    Blend Track A (+0.5 DC) -> Track B (-0.5 DC) and verify smooth ramp with zero click / NaN
    for (float ms : {5.0f, 100.0f}) {
        arbiter::GaplessCrossfader xf;
        xf.configure(kSr);
        xf.setCrossfadeMs(ms);
        const int expectedFadeFrames = static_cast<int>(std::lround(ms * 0.001 * kSr));

        std::vector<std::vector<float>> tracks(2);
        tracks[0].assign(24000 * 2, 0.5f);
        tracks[1].assign(24000 * 2, -0.5f);
        std::vector<float> out;
        xf.renderTrackSequence(tracks, out);

        const int outFrames = static_cast<int>(out.size() / 2);
        double maxStep = 0.0;
        for (int i = 1; i < outFrames; ++i) {
            float a = out[static_cast<size_t>(i - 1) * 2];
            float b = out[static_cast<size_t>(i) * 2];
            if (!std::isfinite(a) || !std::isfinite(b)) {
                std::cerr << "[FAIL] Non-finite sample during crossfade!\n";
                return 1;
            }
            maxStep = std::max(maxStep, std::abs(static_cast<double>(b - a)));
        }
        // Analytical max step of raised-cosine from +0.5 to -0.5 over N frames is pi / (2*N)
        const double maxAllowedStep = (3.14159265 / (2.0 * std::max(1, expectedFadeFrames))) * 1.25;
        std::cout << std::fixed << std::setprecision(5)
                  << "test_gapless_transition (" << ms << " ms crossfade): fadeFrames=" << xf.getCrossfadeFrames()
                  << ", outFrames=" << outFrames << ", maxStep=" << maxStep
                  << " (gate < " << maxAllowedStep << ")\n";
        if (xf.getCrossfadeFrames() != expectedFadeFrames ||
            outFrames != (48000 - expectedFadeFrames) ||
            maxStep > maxAllowedStep) {
            std::cerr << "[FAIL] Crossfade transition smoothness check failed!\n";
            return 1;
        }
    }

    std::cout << "test_gapless_transition PASSED!\n";
    return 0;
}
