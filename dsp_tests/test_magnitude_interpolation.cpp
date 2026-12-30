#include "dsp/spatial/HrtfDatabase.h"

#include <algorithm>
#include <cmath>
#include <iomanip>
#include <iostream>
#include <vector>

#ifndef KEMAR_BIN_PATH
#define KEMAR_BIN_PATH "app/src/main/assets/hrtf/kemar_full.bin"
#endif

namespace {
constexpr double kPi = 3.14159265358979323846;
constexpr double kDegToRad = kPi / 180.0;

void dirToUnitVec(double azDeg, double elDeg, double& x, double& y, double& z) {
    double az = azDeg * kDegToRad;
    double el = elDeg * kDegToRad;
    double ce = std::cos(el);
    x = ce * std::sin(az);
    y = std::sin(el);
    z = -ce * std::cos(az);
}

double dftMag(const float* ir, int irLen, int k, int nFft) {
    double re = 0.0, im = 0.0;
    const double w = -2.0 * kPi * static_cast<double>(k) / static_cast<double>(nFft);
    for (int n = 0; n < irLen; ++n) {
        double a = w * static_cast<double>(n);
        re += static_cast<double>(ir[n]) * std::cos(a);
        im += static_cast<double>(ir[n]) * std::sin(a);
    }
    return std::sqrt(re * re + im * im);
}

// Identical 48-direction off-grid comb cancellation metric used by Q2 test_hrtf_continuity,
// parameterized by HrtfInterpolationMode so ComplexBarycentric and MagnitudeItdBarycentric
// are compared apples-to-apples against the same 3-nearest measured KEMAR magnitude reference.
double measureOffGridCombRippleDb(const arbiter::HrtfDatabase& db, arbiter::HrtfInterpolationMode mode) {
    constexpr int kSr = 48000;
    constexpr int kIrLen = 128;
    constexpr int kFft = 256;
    const size_t nEntries = db.getDirectionCount();

    struct EntryDir {
        double ux, uy, uz;
        std::vector<float> irL;
        std::vector<float> irR;
    };
    std::vector<EntryDir> entries(nEntries);
    for (size_t i = 0; i < nEntries; ++i) {
        float az = 0.0f, el = 0.0f;
        const int16_t* rawL = nullptr;
        const int16_t* rawR = nullptr;
        db.getRawEntry(i, az, el, rawL, rawR);
        dirToUnitVec(az, el, entries[i].ux, entries[i].uy, entries[i].uz);
        entries[i].irL.resize(kIrLen);
        entries[i].irR.resize(kIrLen);
        for (int t = 0; t < kIrLen; ++t) {
            entries[i].irL[t] = static_cast<float>(rawL[t]) / 32768.0f;
            entries[i].irR[t] = static_cast<float>(rawR[t]) / 32768.0f;
        }
    }

    std::vector<float> interpL(kIrLen), interpR(kIrLen);
    double sumSqRippleDb = 0.0;
    int binCount = 0;
    const int kBinMin = static_cast<int>(std::ceil(500.0 * kFft / kSr));
    const int kBinMax = static_cast<int>(std::floor(15000.0 * kFft / kSr));

    for (int i = 0; i < 48; ++i) {
        double az = 2.5 + i * 7.5;
        double el = ((i % 3) - 1) * 15.0 + 5.0;
        db.getInterpolatedHrir(static_cast<float>(az), static_cast<float>(el),
                               interpL.data(), interpR.data(), kIrLen, kSr, 1.0f,
                               arbiter::HrirRepresentationMode::Raw, mode);

        double tx, ty, tz;
        dirToUnitVec(az, el, tx, ty, tz);

        int bestIdx[3] = {0, 0, 0};
        double bestDist[3] = {1e9, 1e9, 1e9};
        for (size_t e = 0; e < nEntries; ++e) {
            double dx = entries[e].ux - tx;
            double dy = entries[e].uy - ty;
            double dz = entries[e].uz - tz;
            double d2 = dx * dx + dy * dy + dz * dz;
            for (int m = 0; m < 3; ++m) {
                if (d2 < bestDist[m]) {
                    for (int s = 2; s > m; --s) {
                        bestDist[s] = bestDist[s - 1];
                        bestIdx[s] = bestIdx[s - 1];
                    }
                    bestDist[m] = d2;
                    bestIdx[m] = static_cast<int>(e);
                    break;
                }
            }
        }
        double w[3] = {0.0, 0.0, 0.0};
        double wSum = 0.0;
        for (int m = 0; m < 3; ++m) {
            w[m] = 1.0 / std::max(bestDist[m], 1e-6);
            wSum += w[m];
        }
        for (int m = 0; m < 3; ++m) w[m] /= wSum;

        for (int k = kBinMin; k <= kBinMax; ++k) {
            double magInterp = dftMag(interpL.data(), kIrLen, k, kFft);
            double magRef = w[0] * dftMag(entries[bestIdx[0]].irL.data(), kIrLen, k, kFft)
                          + w[1] * dftMag(entries[bestIdx[1]].irL.data(), kIrLen, k, kFft)
                          + w[2] * dftMag(entries[bestIdx[2]].irL.data(), kIrLen, k, kFft);
            if (magRef > 0.05) {
                double dropDb = 20.0 * std::log10(std::max(magRef, 1e-9) / std::max(magInterp, 1e-9));
                if (dropDb > 0.0) {
                    sumSqRippleDb += dropDb * dropDb;
                }
                ++binCount;
            }
        }
    }
    return std::sqrt(sumSqRippleDb / std::max(1, binCount));
}
} // namespace

int main() {
    arbiter::HrtfDatabase db;
    if (!db.loadFromFile(KEMAR_BIN_PATH)) {
        std::cerr << "[FAIL] Failed to load KEMAR\n";
        return 1;
    }

    double rippleComplex = measureOffGridCombRippleDb(db, arbiter::HrtfInterpolationMode::ComplexBarycentric);
    double rippleMagItd = measureOffGridCombRippleDb(db, arbiter::HrtfInterpolationMode::MagnitudeItdBarycentric);

    std::cout << std::fixed << std::setprecision(4)
              << "test_magnitude_interpolation: complex_ripple=" << rippleComplex
              << " dB (gate < 1.0 dB), mag_itd_ripple=" << rippleMagItd << " dB (gate < 0.3 dB / < 0.5 dB)\n";

    if (rippleComplex >= 1.0 || rippleMagItd >= 0.5 || rippleMagItd >= rippleComplex) {
        std::cerr << "[FAIL] Comb ripple exceeded gate!\n";
        return 1;
    }
    std::cout << "test_magnitude_interpolation PASSED!\n";
    return 0;
}
