#include "dsp/spatial/HrtfDatabase.h"

#include <algorithm>
#include <cmath>
#include <complex>
#include <iomanip>
#include <iostream>
#include <vector>

#ifndef KEMAR_BIN_PATH
#define KEMAR_BIN_PATH "app/src/main/assets/hrtf/kemar_full.bin"
#endif

namespace {
constexpr double kPi = 3.14159265358979323846;

double magDbAtFreq(const std::vector<float>& ir, int sr, double freqHz) {
    std::complex<double> sum(0.0, 0.0);
    const double w = -2.0 * kPi * freqHz / static_cast<double>(sr);
    for (size_t k = 0; k < ir.size(); ++k) {
        sum += static_cast<double>(ir[k]) * std::complex<double>(std::cos(w * k), std::sin(w * k));
    }
    return 20.0 * std::log10(std::max(std::abs(sum), 1e-7));
}

double crossCorrItdUs(const std::vector<float>& l, const std::vector<float>& r, int sr) {
    const int n = static_cast<int>(l.size());
    int bestLag = 0;
    double bestVal = -1e30;
    for (int lag = -48; lag <= 48; ++lag) {
        double c = 0.0;
        for (int i = 0; i < n; ++i) {
            int j = i + lag;
            if (j >= 0 && j < n) c += static_cast<double>(l[i]) * r[j];
        }
        if (c > bestVal) { bestVal = c; bestLag = lag; }
    }
    return (static_cast<double>(bestLag) * 1e6) / static_cast<double>(sr);
}
} // namespace

int main() {
    int failures = 0;
    auto expect = [&](bool cond, const char* msg) {
        if (!cond) { std::cerr << "[FAIL] " << msg << "\n"; ++failures; }
    };

    arbiter::HrtfDatabase db;
    expect(db.loadFromFile(KEMAR_BIN_PATH), "Failed to load KEMAR");
    if (failures) return 1;

    constexpr int kSr = 48000;
    constexpr int kLen = 128;
    std::vector<float> rawL(kLen), rawR(kLen), minL(kLen), minR(kLen);

    double maxMeanErrDb = 0.0;
    double maxItdErrUs = 0.0;
    const float testDirs[][2] = {{0.0f, 0.0f}, {30.0f, 0.0f}, {90.0f, 0.0f}, {180.0f, 0.0f}, {270.0f, 20.0f}, {45.0f, 40.0f}};
    for (const auto& d : testDirs) {
        db.getInterpolatedHrir(d[0], d[1], rawL.data(), rawR.data(), kLen, kSr, 1.0f,
                               arbiter::HrirRepresentationMode::Raw, arbiter::HrtfInterpolationMode::ComplexBarycentric);
        db.getInterpolatedHrir(d[0], d[1], minL.data(), minR.data(), kLen, kSr, 1.0f,
                               arbiter::HrirRepresentationMode::MinimumPhase, arbiter::HrtfInterpolationMode::ComplexBarycentric);

        double errSum = 0.0;
        int fCnt = 0;
        for (double f = 250.0; f <= 12000.0; f += 250.0) {
            errSum += std::abs(magDbAtFreq(minL, kSr, f) - magDbAtFreq(rawL, kSr, f));
            errSum += std::abs(magDbAtFreq(minR, kSr, f) - magDbAtFreq(rawR, kSr, f));
            fCnt += 2;
        }
        maxMeanErrDb = std::max(maxMeanErrDb, errSum / std::max(1, fCnt));
        double itdRaw = crossCorrItdUs(rawL, rawR, kSr);
        double itdMin = crossCorrItdUs(minL, minR, kSr);
        maxItdErrUs = std::max(maxItdErrUs, std::abs(itdMin - itdRaw));
    }

    std::cout << std::fixed << std::setprecision(3)
              << "test_min_phase_hrir: maxMeanMagErr=" << maxMeanErrDb
              << " dB (gate < 1.0 dB), maxItdErr=" << maxItdErrUs << " us\n";
    expect(maxMeanErrDb < 1.0, "Minimum-phase magnitude reconstruction error >= 1.0 dB");
    expect(maxItdErrUs < 65.0, "Minimum-phase ITD deviation too large");

    if (failures > 0) return 1;
    std::cout << "test_min_phase_hrir PASSED!\n";
    return 0;
}
