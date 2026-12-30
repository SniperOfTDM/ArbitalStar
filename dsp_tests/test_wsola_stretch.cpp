#include "dsp/WsolaTimeStretcher.h"

#include <cmath>
#include <complex>
#include <iomanip>
#include <iostream>
#include <vector>

namespace {
constexpr double kPi = 3.14159265358979323846;

double estimateDominantFreqHz(const std::vector<float>& interleaved, int sr, double fMin, double fMax, double stepHz) {
    const int nFrames = static_cast<int>(interleaved.size() / 2);
    const int start = nFrames / 4;
    const int len = std::min(8192, nFrames - start);
    double bestFreq = fMin;
    double bestMag = -1.0;
    for (double f = fMin; f <= fMax; f += stepHz) {
        std::complex<double> acc(0.0, 0.0);
        const double w = -2.0 * kPi * f / static_cast<double>(sr);
        for (int i = 0; i < len; ++i) {
            const double x = interleaved[static_cast<size_t>(start + i) * 2];
            acc += x * std::complex<double>(std::cos(w * i), std::sin(w * i));
        }
        const double m = std::abs(acc);
        if (m > bestMag) {
            bestMag = m;
            bestFreq = f;
        }
    }
    return bestFreq;
}
} // namespace

int main() {
    constexpr int kSr = 48000;
    constexpr int kInFrames = 48000; // 1.0 s of 1000 Hz stereo sine
    std::vector<float> in(static_cast<size_t>(kInFrames) * 2);
    for (int i = 0; i < kInFrames; ++i) {
        float s = 0.5f * static_cast<float>(std::sin(2.0 * kPi * 1000.0 * i / kSr));
        in[static_cast<size_t>(i) * 2] = s;
        in[static_cast<size_t>(i) * 2 + 1] = s;
    }

    arbiter::WsolaTimeStretcher wsola;
    wsola.configure(kSr);

    // 1. Stretch 2x slower (tempo = 0.5x -> ~2.0 s duration): pitch MUST stay at 1000 Hz!
    std::vector<float> outSlow;
    wsola.stretchStereo(in.data(), kInFrames, 0.5f, 1.0f, outSlow);
    const double durSlowRatio = static_cast<double>(outSlow.size() / 2) / static_cast<double>(kInFrames);
    const double freqSlow = estimateDominantFreqHz(outSlow, kSr, 400.0, 1600.0, 2.0);

    // 2. Stretch 2x faster (tempo = 2.0x -> ~0.5 s duration): pitch MUST stay at 1000 Hz!
    std::vector<float> outFast;
    wsola.stretchStereo(in.data(), kInFrames, 2.0f, 1.0f, outFast);
    const double durFastRatio = static_cast<double>(outFast.size() / 2) / static_cast<double>(kInFrames);
    const double freqFast = estimateDominantFreqHz(outFast, kSr, 400.0, 2200.0, 2.0);

    // 3. Compare with simple_resample at 0.5x -> pitch drops to 500 Hz
    std::vector<float> simpleSlow(static_cast<size_t>(kInFrames * 2) * 2);
    for (int i = 0; i < kInFrames * 2 - 2; ++i) {
        double pos = static_cast<double>(i) * 0.5;
        int i0 = static_cast<int>(pos);
        float frac = static_cast<float>(pos - i0);
        simpleSlow[static_cast<size_t>(i) * 2] = in[static_cast<size_t>(i0) * 2] * (1.0f - frac)
                                               + in[static_cast<size_t>(i0 + 1) * 2] * frac;
        simpleSlow[static_cast<size_t>(i) * 2 + 1] = simpleSlow[static_cast<size_t>(i) * 2];
    }
    const double freqSimple = estimateDominantFreqHz(simpleSlow, kSr, 400.0, 1200.0, 2.0);

    std::cout << std::fixed << std::setprecision(2)
              << "test_wsola_stretch: 0.5x WSOLA durRatio=" << durSlowRatio << "x freq=" << freqSlow
              << " Hz (expected 1000 Hz), 2.0x WSOLA durRatio=" << durFastRatio << "x freq=" << freqFast
              << " Hz (expected 1000 Hz), 0.5x simple_resample freq=" << freqSimple << " Hz (expected 500 Hz)\n";

    if (std::abs(freqSlow - 1000.0) > 15.0 || durSlowRatio < 1.85 || durSlowRatio > 2.15 ||
        std::abs(freqFast - 1000.0) > 15.0 || durFastRatio < 0.42 || durFastRatio > 0.58 ||
        std::abs(freqSimple - 500.0) > 15.0) {
        std::cerr << "[FAIL] WSOLA time-stretch pitch/tempo preservation failed!\n";
        return 1;
    }
    std::cout << "test_wsola_stretch PASSED!\n";
    return 0;
}
