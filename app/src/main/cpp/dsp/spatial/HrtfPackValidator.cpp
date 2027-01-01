// Copyright (c) 2026 SniperOfTDM. All rights reserved.
// See LICENSE at the repository root.

#include "HrtfPackValidator.h"

#include <algorithm>
#include <cmath>
#include <vector>

namespace arbiter {

namespace {

constexpr double kPi = 3.14159265358979323846;

void fftRadix2(std::vector<double>& re, std::vector<double>& im, bool inverse) {
    const size_t n = re.size();
    for (size_t i = 1, j = 0; i < n; ++i) {
        size_t bit = n >> 1;
        for (; j & bit; bit >>= 1) j ^= bit;
        j ^= bit;
        if (i < j) {
            std::swap(re[i], re[j]);
            std::swap(im[i], im[j]);
        }
    }
    for (size_t len = 2; len <= n; len <<= 1) {
        const double ang = (inverse ? 2.0 : -2.0) * kPi / static_cast<double>(len);
        const double wRe = std::cos(ang);
        const double wIm = std::sin(ang);
        for (size_t i = 0; i < n; i += len) {
            double cRe = 1.0, cIm = 0.0;
            for (size_t j = 0; j < len / 2; ++j) {
                const size_t uIdx = i + j;
                const size_t vIdx = uIdx + len / 2;
                const double uRe = re[uIdx], uIm = im[uIdx];
                const double vRe = re[vIdx] * cRe - im[vIdx] * cIm;
                const double vIm = re[vIdx] * cIm + im[vIdx] * cRe;
                re[uIdx] = uRe + vRe;
                im[uIdx] = uIm + vIm;
                re[vIdx] = uRe - vRe;
                im[vIdx] = uIm - vIm;
                const double nextRe = cRe * wRe - cIm * wIm;
                cIm = cRe * wIm + cIm * wRe;
                cRe = nextRe;
            }
        }
    }
    if (inverse) {
        const double invN = 1.0 / static_cast<double>(n);
        for (size_t i = 0; i < n; ++i) {
            re[i] *= invN;
            im[i] *= invN;
        }
    }
}

double computeCrossCorrItdUs(const std::vector<float>& l, const std::vector<float>& r, int sr) {
    const int n = static_cast<int>(l.size());
    const int maxLag = std::min(48, n / 2);
    int bestLag = 0;
    double bestVal = -1e30;
    for (int lag = -maxLag; lag <= maxLag; ++lag) {
        double c = 0.0;
        for (int i = 0; i < n; ++i) {
            const int j = i + lag;
            if (j >= 0 && j < n) {
                c += static_cast<double>(l[i]) * static_cast<double>(r[j]);
            }
        }
        if (c > bestVal) {
            bestVal = c;
            bestLag = lag;
        }
    }
    return (static_cast<double>(bestLag) * 1e6) / static_cast<double>(std::max(8000, sr));
}

double computeIldDb(const std::vector<float>& l, const std::vector<float>& r) {
    double eL = 0.0, eR = 0.0;
    for (size_t i = 0; i < l.size(); ++i) {
        eL += static_cast<double>(l[i]) * l[i];
        eR += static_cast<double>(r[i]) * r[i];
    }
    return 10.0 * std::log10(std::max(eR, 1e-12) / std::max(eL, 1e-12));
}

double computeSpectralCentroidHz(const std::vector<float>& ir, int sr, size_t fftLen) {
    std::vector<double> re(fftLen, 0.0), im(fftLen, 0.0);
    const size_t copyN = std::min(ir.size(), fftLen);
    for (size_t i = 0; i < copyN; ++i) re[i] = static_cast<double>(ir[i]);
    fftRadix2(re, im, false);
    const size_t half = fftLen / 2;
    double num = 0.0, den = 0.0;
    for (size_t k = 1; k <= half; ++k) {
        const double freq = (static_cast<double>(k) * static_cast<double>(sr)) / static_cast<double>(fftLen);
        const double mag = std::sqrt(re[k] * re[k] + im[k] * im[k]);
        num += freq * mag;
        den += mag;
    }
    return (den > 1e-12) ? (num / den) : 0.0;
}

} // namespace

void HrtfPackValidator::computeDiffuseFieldSpectrum(const HrtfDatabase& db, size_t fftLen, std::vector<double>& outMagHalf) {
    const size_t half = fftLen / 2 + 1;
    outMagHalf.assign(half, 0.0);
    const size_t nDirs = db.getDirectionCount();
    if (nDirs == 0) return;

    const int irLen = static_cast<int>(db.getIrLength());
    const int sr = static_cast<int>(db.getSampleRate());
    std::vector<double> powerSum(half, 0.0);
    std::vector<double> re(fftLen, 0.0), im(fftLen, 0.0);
    double weightSum = 0.0;

    constexpr double kDegToRad = kPi / 180.0;
    constexpr double kScale = 1.0 / 32768.0;

    for (size_t d = 0; d < nDirs; ++d) {
        float az = 0.0f, el = 0.0f;
        const int16_t* rawL = nullptr;
        const int16_t* rawR = nullptr;
        if (!db.getRawEntry(d, az, el, rawL, rawR) || !rawL || !rawR) continue;
        // Solid-angle cosine(elevation) weighting for accurate spherical diffuse-field average
        const double w = std::max(0.05, std::cos(static_cast<double>(el) * kDegToRad));

        for (int ear = 0; ear < 2; ++ear) {
            const int16_t* src = (ear == 0) ? rawL : rawR;
            std::fill(re.begin(), re.end(), 0.0);
            std::fill(im.begin(), im.end(), 0.0);
            const int copyN = std::min(irLen, static_cast<int>(fftLen));
            for (int k = 0; k < copyN; ++k) re[static_cast<size_t>(k)] = static_cast<double>(src[k]) * kScale;
            fftRadix2(re, im, false);
            for (size_t b = 0; b < half; ++b) {
                powerSum[b] += w * (re[b] * re[b] + im[b] * im[b]);
            }
            weightSum += w;
        }
    }
    (void)sr;
    if (weightSum <= 0.0) return;
    for (size_t b = 0; b < half; ++b) {
        outMagHalf[b] = std::sqrt(std::max(powerSum[b] / weightSum, 1e-12));
    }
}

HrtfPackAuditReport HrtfPackValidator::auditPack(const HrtfDatabase& candidate, const HrtfDatabase& reference) {
    HrtfPackAuditReport rep;
    if (candidate.getDirectionCount() == 0 || reference.getDirectionCount() == 0) {
        rep.valid = false;
        return rep;
    }

    rep.valid = true;
    rep.directionCount = static_cast<uint32_t>(candidate.getDirectionCount());
    rep.irLength = candidate.getIrLength();
    rep.sampleRate = candidate.getSampleRate();

    constexpr size_t kFftLen = 512;
    std::vector<double> dfCand, dfRef;
    computeDiffuseFieldSpectrum(candidate, kFftLen, dfCand);
    computeDiffuseFieldSpectrum(reference, kFftLen, dfRef);

    // Normalize both diffuse-field curves at 1 kHz so overall pack gain doesn't skew spectral shape diff
    const int sr = static_cast<int>(candidate.getSampleRate());
    const int refSr = static_cast<int>(reference.getSampleRate());
    const size_t bin1kCand = std::clamp<size_t>(static_cast<size_t>(std::llround(1000.0 * kFftLen / std::max(8000, sr))), 1, kFftLen / 2 - 1);
    const size_t bin1kRef = std::clamp<size_t>(static_cast<size_t>(std::llround(1000.0 * kFftLen / std::max(8000, refSr))), 1, kFftLen / 2 - 1);
    const double normCand = std::max(dfCand[bin1kCand], 1e-9);
    const double normRef = std::max(dfRef[bin1kRef], 1e-9);

    // Compare diffuse-field magnitude across 500 Hz .. 8 kHz
    double maxDev = 0.0;
    double sumDev = 0.0;
    int bandBins = 0;
    for (int fHz = 500; fHz <= 8000; fHz += 125) {
        const size_t bC = std::clamp<size_t>(static_cast<size_t>(std::llround(static_cast<double>(fHz) * kFftLen / std::max(8000, sr))), 1, kFftLen / 2 - 1);
        const size_t bR = std::clamp<size_t>(static_cast<size_t>(std::llround(static_cast<double>(fHz) * kFftLen / std::max(8000, refSr))), 1, kFftLen / 2 - 1);
        const double dbC = 20.0 * std::log10(std::max(dfCand[bC] / normCand, 1e-6));
        const double dbR = 20.0 * std::log10(std::max(dfRef[bR] / normRef, 1e-6));
        const double dev = std::abs(dbC - dbR);
        maxDev = std::max(maxDev, dev);
        sumDev += dev;
        ++bandBins;
    }
    rep.dfEqMaxDevDb = static_cast<float>(maxDev);
    rep.dfEqMeanDevDb = static_cast<float>(sumDev / std::max(1, bandBins));
    rep.dfEqPass = (rep.dfEqMaxDevDb <= 3.0f);

    // Horizontal azimuth ITD & ILD sweep (every 15 deg from 0..345)
    const int evalIrLen = std::clamp(static_cast<int>(candidate.getIrLength()), 64, 256);
    const int refIrLen = std::clamp(static_cast<int>(reference.getIrLength()), 64, 256);
    std::vector<float> cL(evalIrLen), cR(evalIrLen), rL(refIrLen), rR(refIrLen);

    double sumAbsItd = 0.0, maxAbsItd = 0.0, refMaxAbsItd = 0.0;
    double sumAbsIld = 0.0, maxAbsIld = 0.0, refMaxAbsIld = 0.0;
    int azCount = 0;
    for (int az = 0; az < 360; az += 15) {
        candidate.getInterpolatedHrir(static_cast<float>(az), 0.0f, cL.data(), cR.data(), evalIrLen, 48000, 1.0f);
        reference.getInterpolatedHrir(static_cast<float>(az), 0.0f, rL.data(), rR.data(), refIrLen, 48000, 1.0f);
        const double cItd = std::abs(computeCrossCorrItdUs(cL, cR, 48000));
        const double rItd = std::abs(computeCrossCorrItdUs(rL, rR, 48000));
        const double cIld = std::abs(computeIldDb(cL, cR));
        const double rIld = std::abs(computeIldDb(rL, rR));
        sumAbsItd += cItd;
        maxAbsItd = std::max(maxAbsItd, cItd);
        refMaxAbsItd = std::max(refMaxAbsItd, rItd);
        sumAbsIld += cIld;
        maxAbsIld = std::max(maxAbsIld, cIld);
        refMaxAbsIld = std::max(refMaxAbsIld, rIld);
        ++azCount;
    }
    rep.meanItdUs = static_cast<float>(sumAbsItd / std::max(1, azCount));
    rep.maxItdUs = static_cast<float>(maxAbsItd);
    rep.refMaxItdUs = static_cast<float>(refMaxAbsItd);
    rep.itdPass = (rep.maxItdUs >= 200.0f && rep.maxItdUs <= 1200.0f);

    rep.meanIldDb = static_cast<float>(sumAbsIld / std::max(1, azCount));
    rep.maxIldDb = static_cast<float>(maxAbsIld);
    rep.refMaxIldDb = static_cast<float>(refMaxAbsIld);
    rep.ildPass = (rep.maxIldDb >= 3.0f && rep.maxIldDb <= 28.0f);

    // Spectral centroid per elevation (-30, 0, +60 deg at front azimuth 0)
    auto centroidAtEl = [&](float elDeg) {
        candidate.getInterpolatedHrir(0.0f, elDeg, cL.data(), cR.data(), evalIrLen, 48000, 1.0f);
        return static_cast<float>(0.5 * (computeSpectralCentroidHz(cL, 48000, kFftLen) +
                                         computeSpectralCentroidHz(cR, 48000, kFftLen)));
    };
    rep.centroidLowElHz = centroidAtEl(-30.0f);
    rep.centroidHorizHz = centroidAtEl(0.0f);
    rep.centroidHighElHz = centroidAtEl(60.0f);
    const float elSpanHz = std::max(std::abs(rep.centroidHighElHz - rep.centroidHorizHz),
                                    std::abs(rep.centroidLowElHz - rep.centroidHorizHz));
    rep.elevationPass = (elSpanHz >= 50.0f);
    return rep;
}

bool HrtfDatabase::normalizeDiffuseFieldEq(const HrtfDatabase* referenceDb) {
    if (mEntries.empty() || mIrLength < 32) return false;

    const size_t n = static_cast<size_t>(mIrLength);
    size_t fftLen = 256;
    while (fftLen < n * 4) fftLen <<= 1;
    const size_t half = fftLen / 2;

    std::vector<double> dfSelf;
    HrtfPackValidator::computeDiffuseFieldSpectrum(*this, fftLen, dfSelf);
    if (dfSelf.size() < half + 1) return false;

    std::vector<double> dfTarget(half + 1, 1.0);
    if (referenceDb && referenceDb->getDirectionCount() > 0) {
        HrtfPackValidator::computeDiffuseFieldSpectrum(*referenceDb, fftLen, dfTarget);
    } else {
        // Normalize to flat diffuse-field energy anchored at 1 kHz bin
        const size_t b1k = std::clamp<size_t>(static_cast<size_t>(std::llround(1000.0 * static_cast<double>(fftLen) / static_cast<double>(std::max<uint32_t>(8000, mSampleRate)))), 1, half - 1);
        const double refVal = std::max(dfSelf[b1k], 1e-6);
        std::fill(dfTarget.begin(), dfTarget.end(), refVal);
    }

    // Build minimum-phase inverse EQ filter H_eq(f) = clamp(dfTarget(f) / dfSelf(f), -18 dB .. +18 dB)
    const size_t b1kSelf = std::clamp<size_t>(static_cast<size_t>(std::llround(1000.0 * static_cast<double>(fftLen) / static_cast<double>(std::max<uint32_t>(8000, mSampleRate)))), 1, half - 1);
    const double scaleRatio = std::max(dfSelf[b1kSelf], 1e-6) / std::max(dfTarget[b1kSelf], 1e-6);

    std::vector<double> re(fftLen, 0.0), im(fftLen, 0.0);
    for (size_t k = 0; k <= half; ++k) {
        const double freq = (static_cast<double>(k) * static_cast<double>(mSampleRate)) / static_cast<double>(fftLen);
        double gain = 1.0;
        if (freq >= 150.0 && freq <= 16000.0) {
            const double rawRatio = (dfTarget[k] * scaleRatio) / std::max(dfSelf[k], 1e-6);
            gain = std::clamp(rawRatio, 0.125, 8.0); // +/- 18 dB guard
        }
        re[k] = std::log(std::max(gain, 1e-6));
    }
    for (size_t k = half + 1; k < fftLen; ++k) {
        re[k] = re[fftLen - k];
    }

    // Real cepstrum -> causal minimum-phase folding -> complex H_eq(f)
    fftRadix2(re, im, true);
    for (size_t k = 1; k < half; ++k) {
        re[k] *= 2.0;
        im[k] = 0.0;
    }
    im[0] = 0.0;
    im[half] = 0.0;
    for (size_t k = half + 1; k < fftLen; ++k) {
        re[k] = 0.0;
        im[k] = 0.0;
    }
    fftRadix2(re, im, false);
    std::vector<double> eqRe(fftLen), eqIm(fftLen);
    for (size_t k = 0; k < fftLen; ++k) {
        const double mag = std::exp(re[k]);
        eqRe[k] = mag * std::cos(im[k]);
        eqIm[k] = mag * std::sin(im[k]);
    }

    // Apply minimum-phase DF-EQ filter to every entry's L and R HRIRs
    std::vector<double> irRe(fftLen), irIm(fftLen);
    std::vector<std::vector<float>> newL(mEntries.size(), std::vector<float>(n));
    std::vector<std::vector<float>> newR(mEntries.size(), std::vector<float>(n));
    float globalPeak = 1e-6f;
    constexpr double kScale = 1.0 / 32768.0;

    for (size_t idx = 0; idx < mEntries.size(); ++idx) {
        for (int ear = 0; ear < 2; ++ear) {
            const auto& src = (ear == 0) ? mEntries[idx].leftIr : mEntries[idx].rightIr;
            std::fill(irRe.begin(), irRe.end(), 0.0);
            std::fill(irIm.begin(), irIm.end(), 0.0);
            for (size_t k = 0; k < n; ++k) irRe[k] = static_cast<double>(src[k]) * kScale;
            fftRadix2(irRe, irIm, false);
            for (size_t k = 0; k < fftLen; ++k) {
                const double r0 = irRe[k], i0 = irIm[k];
                irRe[k] = r0 * eqRe[k] - i0 * eqIm[k];
                irIm[k] = r0 * eqIm[k] + i0 * eqRe[k];
            }
            fftRadix2(irRe, irIm, true);
            auto& dst = (ear == 0) ? newL[idx] : newR[idx];
            for (size_t k = 0; k < n; ++k) {
                const float v = static_cast<float>(irRe[k]);
                dst[k] = v;
                globalPeak = std::max(globalPeak, std::fabs(v));
            }
        }
    }

    // Quantize back to int16 safely without clipping (keep headroom <= 0.95)
    const float packNorm = (globalPeak > 0.95f) ? (0.95f / globalPeak) : 1.0f;
    for (size_t idx = 0; idx < mEntries.size(); ++idx) {
        for (size_t k = 0; k < n; ++k) {
            mEntries[idx].leftIr[k] = static_cast<int16_t>(std::clamp(std::lround(newL[idx][k] * packNorm * 32767.0f), -32767L, 32767L));
            mEntries[idx].rightIr[k] = static_cast<int16_t>(std::clamp(std::lround(newR[idx][k] * packNorm * 32767.0f), -32767L, 32767L));
        }
    }

    // Rebuild views, aligned interpolator, and lookup grid
    mRawViews.resize(mEntries.size());
    for (size_t i = 0; i < mEntries.size(); ++i) {
        mRawViews[i] = {
            mEntries[i].ux, mEntries[i].uy, mEntries[i].uz,
            mEntries[i].leftIr.data(), mEntries[i].rightIr.data()
        };
    }
    mTimeAligned = mInterpolator.build(mRawViews, mIrLength, mSampleRate);
    buildLookupGrid();
    return mTimeAligned;
}

} // namespace arbiter
