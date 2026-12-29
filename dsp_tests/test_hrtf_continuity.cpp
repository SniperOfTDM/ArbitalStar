#include "dsp/spatial/HrtfDatabase.h"

#include <algorithm>
#include <cmath>
#include <cstdint>
#include <iomanip>
#include <iostream>
#include <vector>

#ifndef KEMAR_BIN_PATH
#define KEMAR_BIN_PATH "app/src/main/assets/hrtf/kemar_full.bin"
#endif

namespace {

constexpr double kPi = 3.14159265358979323846;
constexpr double kDegToRad = kPi / 180.0;
constexpr double kRadToDeg = 180.0 / kPi;

// Quality Pass Gate Thresholds (immutable from Q0 through Q6)
constexpr double kMaxItdStepP99Us = 20.0;       // ITD step < 20 us per 0.5 deg (p99 over 10k dirs)
constexpr double kMaxIldStepP99Db = 0.5;        // ILD step < 0.5 dB per 0.5 deg (p99 over 10k dirs)
constexpr double kMaxCombRippleDb = 1.0;        // Off-grid spectral comb ripple < 1.0 dB (500 Hz - 15 kHz)
constexpr double kMaxVoronoiStepL2 = 0.08;      // Max normalized HRIR L2 jump per 0.1 deg micro-step (p99.5)

struct Rng64 {
    uint64_t state = 0x517CC1B727220A95ULL;
    uint64_t nextU64() {
        uint64_t x = state;
        x ^= x << 13;
        x ^= x >> 7;
        x ^= x << 17;
        state = x;
        return x;
    }
    double uniform01() {
        return (static_cast<double>(nextU64() >> 11) + 0.5) * (1.0 / 9007199254740992.0);
    }
};

double computeEnergy(const std::vector<float>& v) {
    double e = 0.0;
    for (float x : v) e += static_cast<double>(x) * x;
    return e;
}

// Fractional-sample cross-correlation ITD (parabolic peak interpolation) in microseconds
double computeFractionalItdUs(const std::vector<float>& l, const std::vector<float>& r, int sr) {
    const int n = static_cast<int>(l.size());
    constexpr int kMaxLag = 48;
    double corrs[kMaxLag * 2 + 1];
    int bestIdx = kMaxLag;
    double bestVal = -1e18;
    for (int lag = -kMaxLag; lag <= kMaxLag; ++lag) {
        double c = 0.0;
        for (int i = 0; i < n; ++i) {
            int j = i + lag;
            if (j >= 0 && j < n) {
                c += static_cast<double>(l[i]) * static_cast<double>(r[j]);
            }
        }
        int idx = lag + kMaxLag;
        corrs[idx] = c;
        if (c > bestVal) {
            bestVal = c;
            bestIdx = idx;
        }
    }
    double fracLag = static_cast<double>(bestIdx - kMaxLag);
    if (bestIdx > 0 && bestIdx < kMaxLag * 2) {
        double y0 = corrs[bestIdx - 1];
        double y1 = corrs[bestIdx];
        double y2 = corrs[bestIdx + 1];
        double denom = y0 - 2.0 * y1 + y2;
        if (std::abs(denom) > 1e-12) {
            double delta = 0.5 * (y0 - y2) / denom;
            if (std::abs(delta) <= 1.0) fracLag += delta;
        }
    }
    return (fracLag * 1e6) / static_cast<double>(sr);
}

void dirToUnitVec(double azDeg, double elDeg, double& x, double& y, double& z) {
    double az = azDeg * kDegToRad;
    double el = elDeg * kDegToRad;
    double ce = std::cos(el);
    x = ce * std::sin(az);
    y = std::sin(el);
    z = -ce * std::cos(az);
}

void unitVecToDir(double x, double y, double z, float& azDeg, float& elDeg) {
    double len = std::sqrt(x * x + y * y + z * z);
    if (len < 1e-12) {
        azDeg = 0.0f;
        elDeg = 0.0f;
        return;
    }
    x /= len;
    y /= len;
    z /= len;
    double az = std::atan2(x, -z) * kRadToDeg;
    if (az < 0.0) az += 360.0;
    double el = std::asin(std::clamp(y, -1.0, 1.0)) * kRadToDeg;
    azDeg = static_cast<float>(az);
    elDeg = static_cast<float>(el);
}

// Steps a direction by `stepDeg` along a random tangent vector on the unit sphere
void stepOnSphere(double azDeg, double elDeg, double tangentAngleRad, double stepDeg,
                  float& outAzDeg, float& outElDeg) {
    double vx, vy, vz;
    dirToUnitVec(azDeg, elDeg, vx, vy, vz);
    // Construct orthonormal basis (t1, t2) orthogonal to v
    double rx = (std::abs(vy) < 0.9) ? 0.0 : 1.0;
    double ry = (std::abs(vy) < 0.9) ? 1.0 : 0.0;
    double rz = 0.0;
    double t1x = ry * vz - rz * vy;
    double t1y = rz * vx - rx * vz;
    double t1z = rx * vy - ry * vx;
    double t1n = std::sqrt(t1x * t1x + t1y * t1y + t1z * t1z);
    t1x /= t1n; t1y /= t1n; t1z /= t1n;

    double t2x = vy * t1z - vz * t1y;
    double t2y = vz * t1x - vx * t1z;
    double t2z = vx * t1y - vy * t1x;

    double tx = std::cos(tangentAngleRad) * t1x + std::sin(tangentAngleRad) * t2x;
    double ty = std::cos(tangentAngleRad) * t1y + std::sin(tangentAngleRad) * t2y;
    double tz = std::cos(tangentAngleRad) * t1z + std::sin(tangentAngleRad) * t2z;

    double rad = stepDeg * kDegToRad;
    double cs = std::cos(rad);
    double sn = std::sin(rad);
    unitVecToDir(cs * vx + sn * tx, cs * vy + sn * ty, cs * vz + sn * tz, outAzDeg, outElDeg);
}

double percentile(std::vector<double>& v, double p) {
    if (v.empty()) return 0.0;
    std::sort(v.begin(), v.end());
    size_t idx = static_cast<size_t>(std::min(static_cast<double>(v.size() - 1),
                                              std::floor(p * static_cast<double>(v.size() - 1))));
    return v[idx];
}

// Compute magnitude spectrum |H(f)| at bin `k` of N-point DFT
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

// Measures comb-filtering cancellation notch depth between interpolated HRIR spectrum and
// the minimum-phase/magnitude-only average of its nearest measured KEMAR entries.
// Destructive ITD phase mismatch causes deep high-frequency comb notches (> 1-6 dB).
double measureOffGridCombRippleDb(const arbiter::HrtfDatabase& db) {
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

    // Evaluate 48 off-grid horizontal/elevated directions midway between measured grid points
    // (KEMAR horizontal grid is 5 deg spacing -> 2.5 deg offsets sit right in the middle)
    std::vector<float> interpL(kIrLen), interpR(kIrLen);
    double sumSqRippleDb = 0.0;
    int binCount = 0;
    const int kBinMin = static_cast<int>(std::ceil(500.0 * kFft / kSr));
    const int kBinMax = static_cast<int>(std::floor(15000.0 * kFft / kSr));

    for (int i = 0; i < 48; ++i) {
        double az = 2.5 + i * 7.5;
        double el = ((i % 3) - 1) * 15.0 + 5.0; // -10, +5, +20 deg off-grid
        db.getInterpolatedHrir(static_cast<float>(az), static_cast<float>(el),
                               interpL.data(), interpR.data(), kIrLen, kSr, 1.0f);

        double tx, ty, tz;
        dirToUnitVec(az, el, tx, ty, tz);

        // Find 3 nearest measured entries for magnitude reference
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

        // Compare interpolated |H_L(f)| against weighted magnitude envelope (loss = comb cancellation)
        for (int k = kBinMin; k <= kBinMax; ++k) {
            double magInterp = dftMag(interpL.data(), kIrLen, k, kFft);
            double magRef = w[0] * dftMag(entries[bestIdx[0]].irL.data(), kIrLen, k, kFft)
                          + w[1] * dftMag(entries[bestIdx[1]].irL.data(), kIrLen, k, kFft)
                          + w[2] * dftMag(entries[bestIdx[2]].irL.data(), kIrLen, k, kFft);
            if (magRef > 0.05) {
                // Only penalize comb cancellation (magInterp < magRef)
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
        std::cerr << "[FAIL] Could not load KEMAR dataset from " << KEMAR_BIN_PATH << "\n";
        return 1;
    }

    constexpr int kSr = 48000;
    constexpr int kIrLen = 128;
    constexpr int kNumSamples = 10000;

    Rng64 rng;
    std::vector<float> lA(kIrLen), rA(kIrLen), lB(kIrLen), rB(kIrLen);
    std::vector<double> itdStepsUs;
    std::vector<double> ildStepsDb;
    std::vector<double> voronoiL2Steps;
    itdStepsUs.reserve(kNumSamples);
    ildStepsDb.reserve(kNumSamples);
    voronoiL2Steps.reserve(kNumSamples);

    // 1. 10,000 random 0.5-deg steps for ITD & ILD continuity
    for (int i = 0; i < kNumSamples; ++i) {
        double azA = rng.uniform01() * 360.0;
        double elA = -35.0 + rng.uniform01() * 105.0; // [-35, +70] inside KEMAR coverage
        double tangent = rng.uniform01() * 2.0 * kPi;
        float azB = 0.0f, elB = 0.0f;
        stepOnSphere(azA, elA, tangent, 0.5, azB, elB);

        db.getInterpolatedHrir(static_cast<float>(azA), static_cast<float>(elA), lA.data(), rA.data(), kIrLen, kSr, 1.0f);
        db.getInterpolatedHrir(azB, elB, lB.data(), rB.data(), kIrLen, kSr, 1.0f);

        double itdA = computeFractionalItdUs(lA, rA, kSr);
        double itdB = computeFractionalItdUs(lB, rB, kSr);
        itdStepsUs.push_back(std::abs(itdB - itdA));

        double ildA = 10.0 * std::log10(std::max(computeEnergy(rA), 1e-12) / std::max(computeEnergy(lA), 1e-12));
        double ildB = 10.0 * std::log10(std::max(computeEnergy(rB), 1e-12) / std::max(computeEnergy(lB), 1e-12));
        ildStepsDb.push_back(std::abs(ildB - ildA));
    }

    // 2. 10,000 random 0.1-deg micro-steps for Voronoi boundary discontinuity check
    for (int i = 0; i < kNumSamples; ++i) {
        double azA = rng.uniform01() * 360.0;
        double elA = -35.0 + rng.uniform01() * 105.0;
        double tangent = rng.uniform01() * 2.0 * kPi;
        float azB = 0.0f, elB = 0.0f;
        stepOnSphere(azA, elA, tangent, 0.1, azB, elB);

        db.getInterpolatedHrir(static_cast<float>(azA), static_cast<float>(elA), lA.data(), rA.data(), kIrLen, kSr, 1.0f);
        db.getInterpolatedHrir(azB, elB, lB.data(), rB.data(), kIrLen, kSr, 1.0f);

        double diffSq = 0.0, refSq = 0.0;
        for (int k = 0; k < kIrLen; ++k) {
            double dl = static_cast<double>(lB[k] - lA[k]);
            double dr = static_cast<double>(rB[k] - rA[k]);
            diffSq += dl * dl + dr * dr;
            refSq += static_cast<double>(lA[k]) * lA[k] + static_cast<double>(rA[k]) * rA[k];
        }
        voronoiL2Steps.push_back(std::sqrt(diffSq / std::max(refSq, 1e-12)));
    }

    const double itdP50 = percentile(itdStepsUs, 0.50);
    const double itdP99 = percentile(itdStepsUs, 0.99);
    const double itdMax = itdStepsUs.back();

    const double ildP50 = percentile(ildStepsDb, 0.50);
    const double ildP99 = percentile(ildStepsDb, 0.99);
    const double ildMax = ildStepsDb.back();

    const double vorP995 = percentile(voronoiL2Steps, 0.995);
    const double vorMax = voronoiL2Steps.back();

    const double combRippleDb = measureOffGridCombRippleDb(db);

    std::cout << std::fixed << std::setprecision(3)
              << "=== test_hrtf_continuity (10,000 random directions on KEMAR) ===\n"
              << "ITD step (0.5 deg) p50 / p99 / max:   " << itdP50 << " / " << itdP99 << " / " << itdMax
              << " us  (gate p99 < " << kMaxItdStepP99Us << " us)\n"
              << "ILD step (0.5 deg) p50 / p99 / max:   " << ildP50 << " / " << ildP99 << " / " << ildMax
              << " dB  (gate p99 < " << kMaxIldStepP99Db << " dB)\n"
              << "Off-grid comb ripple (500Hz-15kHz):   " << combRippleDb
              << " dB  (gate < " << kMaxCombRippleDb << " dB)\n"
              << "Voronoi 0.1 deg L2 jump p99.5 / max:  " << vorP995 << " / " << vorMax
              << "     (gate p99.5 < " << kMaxVoronoiStepL2 << ")\n";

    int failures = 0;
    if (itdP99 >= kMaxItdStepP99Us) {
        std::cerr << "[FAIL] ITD p99 step " << itdP99 << " us >= " << kMaxItdStepP99Us << " us\n";
        ++failures;
    }
    if (ildP99 >= kMaxIldStepP99Db) {
        std::cerr << "[FAIL] ILD p99 step " << ildP99 << " dB >= " << kMaxIldStepP99Db << " dB\n";
        ++failures;
    }
    if (combRippleDb >= kMaxCombRippleDb) {
        std::cerr << "[FAIL] Off-grid comb ripple " << combRippleDb << " dB >= " << kMaxCombRippleDb << " dB\n";
        ++failures;
    }
    if (vorP995 >= kMaxVoronoiStepL2) {
        std::cerr << "[FAIL] Voronoi 0.1 deg L2 jump p99.5 " << vorP995 << " >= " << kMaxVoronoiStepL2 << "\n";
        ++failures;
    }

    if (failures > 0) {
        std::cerr << "test_hrtf_continuity FAILED (" << failures << " gate(s))\n";
        return 1;
    }
    std::cout << "test_hrtf_continuity PASSED!\n";
    return 0;
}
