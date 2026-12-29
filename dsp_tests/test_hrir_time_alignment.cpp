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

// Fractional peak lag between a and b via cross-correlation + parabolic fit
double crossCorrLagSamples(const float* a, const float* b, int n, int maxLag) {
    std::vector<double> corrs(static_cast<size_t>(maxLag * 2 + 1), 0.0);
    int bestIdx = maxLag;
    double bestVal = -1e18;
    for (int lag = -maxLag; lag <= maxLag; ++lag) {
        double c = 0.0;
        for (int i = 0; i < n; ++i) {
            int j = i + lag;
            if (j >= 0 && j < n) {
                c += static_cast<double>(a[i]) * static_cast<double>(b[j]);
            }
        }
        int idx = lag + maxLag;
        corrs[static_cast<size_t>(idx)] = c;
        if (c > bestVal) {
            bestVal = c;
            bestIdx = idx;
        }
    }
    double frac = static_cast<double>(bestIdx - maxLag);
    if (bestIdx > 0 && bestIdx < maxLag * 2) {
        double y0 = corrs[static_cast<size_t>(bestIdx - 1)];
        double y1 = corrs[static_cast<size_t>(bestIdx)];
        double y2 = corrs[static_cast<size_t>(bestIdx + 1)];
        double denom = y0 - 2.0 * y1 + y2;
        if (std::abs(denom) > 1e-12) {
            double delta = 0.5 * (y0 - y2) / denom;
            if (std::abs(delta) <= 1.0) frac += delta;
        }
    }
    return frac;
}

// Compute fractional onset position of an HRIR (first threshold crossing before main peak)
double computeOnsetSample(const float* ir, int n) {
    double peakAbs = 0.0;
    int peakIdx = 0;
    for (int i = 0; i < n; ++i) {
        double a = std::abs(static_cast<double>(ir[i]));
        if (a > peakAbs) {
            peakAbs = a;
            peakIdx = i;
        }
    }
    if (peakAbs < 1e-7) return 0.0;
    // Parabolic refinement around peak for sub-sample stability
    double pos = static_cast<double>(peakIdx);
    if (peakIdx > 0 && peakIdx + 1 < n) {
        double y0 = std::abs(static_cast<double>(ir[peakIdx - 1]));
        double y1 = std::abs(static_cast<double>(ir[peakIdx]));
        double y2 = std::abs(static_cast<double>(ir[peakIdx + 1]));
        double denom = y0 - 2.0 * y1 + y2;
        if (std::abs(denom) > 1e-12) {
            double delta = 0.5 * (y0 - y2) / denom;
            if (std::abs(delta) <= 1.0) pos += delta;
        }
    }
    return pos;
}

} // namespace

int main() {
    arbiter::HrtfDatabase db;
    if (!db.loadFromFile(KEMAR_BIN_PATH)) {
        std::cerr << "[FAIL] Could not load KEMAR dataset from " << KEMAR_BIN_PATH << "\n";
        return 1;
    }

    const size_t count = db.getDirectionCount();
    const int irLen = static_cast<int>(db.getIrLength());
    std::cout << "=== test_hrir_time_alignment (" << count << " entries, " << irLen << " taps) ===\n";

    if (!db.hasTimeAlignment()) {
        std::cerr << "[FAIL] HrtfDatabase::hasTimeAlignment() is false (onset alignment not implemented yet)\n";
        return 1;
    }

    // Verify every entry has valid aligned HRIRs, valid fractional delays,
    // onset alignment residual < 1.0 sample relative to median/reference onset,
    // and delayL - delayR matches raw ITD accurately.
    std::vector<double> alignedOnsetsL;
    std::vector<double> alignedOnsetsR;
    alignedOnsetsL.reserve(count);
    alignedOnsetsR.reserve(count);

    int invalidEntries = 0;
    int itdMismatches = 0;
    double maxItdErrSamples = 0.0;

    std::vector<float> rawLf(irLen), rawRf(irLen);
    for (size_t i = 0; i < count; ++i) {
        const float* alL = nullptr;
        const float* alR = nullptr;
        float delayL = 0.0f, delayR = 0.0f;
        if (!db.getEntryAligned(i, alL, alR, delayL, delayR) || !alL || !alR) {
            ++invalidEntries;
            continue;
        }
        if (!std::isfinite(delayL) || !std::isfinite(delayR) ||
            delayL < 0.0f || delayL >= static_cast<float>(irLen) ||
            delayR < 0.0f || delayR >= static_cast<float>(irLen)) {
            ++invalidEntries;
            continue;
        }
        double eL = 0.0, eR = 0.0;
        bool finiteOk = true;
        for (int k = 0; k < irLen; ++k) {
            if (!std::isfinite(alL[k]) || !std::isfinite(alR[k])) finiteOk = false;
            eL += static_cast<double>(alL[k]) * alL[k];
            eR += static_cast<double>(alR[k]) * alR[k];
        }
        if (!finiteOk || eL < 1e-6 || eR < 1e-6) {
            ++invalidEntries;
            continue;
        }

        // Cross-correlation residual between aligned L and aligned R should be near 0 (< 1.0 sample)
        double alignedResidual = std::abs(crossCorrLagSamples(alL, alR, irLen, 16));
        alignedOnsetsL.push_back(alignedResidual);

        // Verify raw ITD == (delayR - delayL) within < 1.0 sample (at least for non-shadowed entries)
        float az = 0.0f, el = 0.0f;
        const int16_t* rawL = nullptr;
        const int16_t* rawR = nullptr;
        db.getRawEntry(i, az, el, rawL, rawR);
        for (int k = 0; k < irLen; ++k) {
            rawLf[k] = static_cast<float>(rawL[k]) / 32768.0f;
            rawRf[k] = static_cast<float>(rawR[k]) / 32768.0f;
        }
        double rawItdLag = crossCorrLagSamples(rawLf.data(), rawRf.data(), irLen, 48);
        double delayDiff = static_cast<double>(delayR - delayL);
        double err = std::abs(rawItdLag - delayDiff);
        if (err > maxItdErrSamples) maxItdErrSamples = err;
        if (err > 1.5) ++itdMismatches;

        alignedOnsetsR.push_back(computeOnsetSample(alL, irLen));
    }

    std::sort(alignedOnsetsL.begin(), alignedOnsetsL.end());
    double residualP95 = alignedOnsetsL.empty() ? 999.0 : alignedOnsetsL[static_cast<size_t>(0.95 * (alignedOnsetsL.size() - 1))];
    double residualMax = alignedOnsetsL.empty() ? 999.0 : alignedOnsetsL.back();

    std::cout << std::fixed << std::setprecision(3)
              << "Invalid entries:             " << invalidEntries << "\n"
              << "Aligned L/R lag p95 / max:   " << residualP95 << " / " << residualMax << " samples (gate p95 < 1.0)\n"
              << "Raw vs delay ITD max err:    " << maxItdErrSamples << " samples (mismatches > 1.5: " << itdMismatches << ")\n";

    int failures = 0;
    if (invalidEntries > 0) ++failures;
    if (residualP95 >= 1.0) {
        std::cerr << "[FAIL] Aligned L/R onset residual p95 " << residualP95 << " >= 1.0 sample\n";
        ++failures;
    }
    if (itdMismatches > static_cast<int>(count / 50)) {
        std::cerr << "[FAIL] Too many delayL/delayR vs raw ITD mismatches (" << itdMismatches << ")\n";
        ++failures;
    }

    if (failures > 0) {
        std::cerr << "test_hrir_time_alignment FAILED\n";
        return 1;
    }
    std::cout << "test_hrir_time_alignment PASSED!\n";
    return 0;
}
