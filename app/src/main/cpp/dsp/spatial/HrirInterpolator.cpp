// Copyright (c) 2026 SniperOfTDM. All rights reserved.
// See LICENSE at the repository root.

#include "HrirInterpolator.h"

#include <algorithm>
#include <array>
#include <cmath>
#include <cstring>
#include <limits>
#include <unordered_map>

namespace arbiter {

namespace {

constexpr double kPi = 3.14159265358979323846;
constexpr float kInt16Scale = 1.0f / 32768.0f;

// Modified Bessel function I0(x) for Kaiser window
double besselI0(double x) {
    double sum = 1.0;
    double term = 1.0;
    const double halfX = x * 0.5;
    for (int k = 1; k <= 20; ++k) {
        term *= (halfX / static_cast<double>(k));
        sum += term * term;
    }
    return sum;
}

// Precomputed 8-tap Kaiser-windowed sinc table (beta = 5.5, 256 fractional phases)
struct Sinc8Table {
    static constexpr int kPhases = 256;
    static constexpr int kTaps = 8; // offsets -3..+4 relative to floor(pos)
    float table[kPhases + 1][kTaps]{};

    Sinc8Table() {
        constexpr double kBeta = 5.5;
        const double invI0 = 1.0 / besselI0(kBeta);
        constexpr double kHalfWidth = 4.0;
        for (int p = 0; p <= kPhases; ++p) {
            const double frac = static_cast<double>(p) / static_cast<double>(kPhases);
            double sum = 0.0;
            for (int t = 0; t < kTaps; ++t) {
                const double x = static_cast<double>(t - 3) - frac;
                double sinc = 1.0;
                if (std::abs(x) > 1e-9) {
                    const double px = kPi * x;
                    sinc = std::sin(px) / px;
                }
                const double ratio = x / kHalfWidth;
                double win = 0.0;
                if (std::abs(ratio) < 1.0) {
                    win = besselI0(kBeta * std::sqrt(std::max(0.0, 1.0 - ratio * ratio))) * invI0;
                }
                const double v = sinc * win;
                table[p][t] = static_cast<float>(v);
                sum += v;
            }
            if (std::abs(sum) > 1e-9) {
                const float invSum = static_cast<float>(1.0 / sum);
                for (int t = 0; t < kTaps; ++t) {
                    table[p][t] *= invSum;
                }
            }
        }
    }
};

const Sinc8Table& getSinc8Table() {
    static const Sinc8Table kTable;
    return kTable;
}

// Zero-phase ~2.5 kHz low-pass filter (forward + backward 1-pole) to extract smooth direct-wavefront
// onset free from high-frequency pinna notches & polarity flips (Kulkarni & Colburn 1998).
void zeroPhaseLowpass(const float* in, float* out, int n, double sampleRate) {
    const double fc = 2500.0;
    const double alpha = 1.0 - std::exp(-2.0 * kPi * fc / std::max(8000.0, sampleRate));
    double s = 0.0;
    for (int i = 0; i < n; ++i) {
        s += alpha * (static_cast<double>(in[i]) - s);
        out[i] = static_cast<float>(s);
    }
    s = 0.0;
    for (int i = n - 1; i >= 0; --i) {
        s += alpha * (static_cast<double>(out[i]) - s);
        out[i] = static_cast<float>(s);
    }
}

// Constrained cross-correlation around expected Woodworth acoustic delay to prevent secondary-lobe jumps
double crossCorrLagWindowed(const float* a, const float* b, int n, int centerLag, int halfWindow, int absMaxLag) {
    const int lo = std::max(-absMaxLag, centerLag - halfWindow);
    const int hi = std::min(absMaxLag, centerLag + halfWindow);
    const int span = hi - lo + 1;
    std::vector<double> corrs(static_cast<size_t>(span), 0.0);
    int bestIdx = 0;
    double bestVal = -1e30;
    for (int lag = lo; lag <= hi; ++lag) {
        double c = 0.0;
        const int iStart = std::max(0, -lag);
        const int iEnd = std::min(n, n - lag);
        for (int i = iStart; i < iEnd; ++i) {
            c += static_cast<double>(a[i]) * static_cast<double>(b[i + lag]);
        }
        const int idx = lag - lo;
        corrs[static_cast<size_t>(idx)] = c;
        if (c > bestVal) {
            bestVal = c;
            bestIdx = idx;
        }
    }
    double fracLag = static_cast<double>(lo + bestIdx);
    if (bestIdx > 0 && bestIdx + 1 < span) {
        const double y0 = corrs[static_cast<size_t>(bestIdx - 1)];
        const double y1 = corrs[static_cast<size_t>(bestIdx)];
        const double y2 = corrs[static_cast<size_t>(bestIdx + 1)];
        const double denom = y0 - 2.0 * y1 + y2;
        if (std::abs(denom) > 1e-12) {
            const double delta = 0.5 * (y0 - y2) / denom;
            if (std::abs(delta) <= 1.0) {
                fracLag += delta;
            }
        }
    }
    return fracLag;
}

// Radix-2 complex FFT (in-place, zero heap allocation on raw arrays)
void radix2FftRaw(double* re, double* im, size_t n, bool inverse) {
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

void radix2Fft(std::vector<double>& re, std::vector<double>& im, bool inverse) {
    radix2FftRaw(re.data(), im.data(), re.size(), inverse);
}

// Reconstructs causal minimum-phase impulse response from half-spectrum log-magnitude (0..fftLen/2)
// using zero heap allocations (stack arrays, max fftLen = 512).
void reconstructMinPhaseFromLogMagStack(const float* logMagHalf, size_t fftLen, float* outIr, int outLen) {
    constexpr size_t kMaxFft = 512;
    const size_t n = std::min(fftLen, kMaxFft);
    const size_t half = n / 2;
    double re[kMaxFft];
    double im[kMaxFft];
    for (size_t k = 0; k <= half; ++k) {
        re[k] = static_cast<double>(logMagHalf[k]);
        im[k] = 0.0;
    }
    for (size_t k = half + 1; k < n; ++k) {
        re[k] = re[n - k];
        im[k] = 0.0;
    }
    // Real cepstrum via IFFT
    radix2FftRaw(re, im, n, true);
    // Causal minimum-phase folding
    for (size_t k = 1; k < half; ++k) {
        re[k] *= 2.0;
        im[k] = 0.0;
    }
    im[0] = 0.0;
    im[half] = 0.0;
    for (size_t k = half + 1; k < n; ++k) {
        re[k] = 0.0;
        im[k] = 0.0;
    }
    // Back to complex log spectrum -> exp -> IFFT
    radix2FftRaw(re, im, n, false);
    for (size_t k = 0; k < n; ++k) {
        const double mag = std::exp(std::clamp(re[k], -20.0, 20.0));
        const double ph = im[k];
        re[k] = mag * std::cos(ph);
        im[k] = mag * std::sin(ph);
    }
    radix2FftRaw(re, im, n, true);
    const int copyLen = std::min(outLen, static_cast<int>(n));
    for (int i = 0; i < copyLen; ++i) {
        outIr[i] = static_cast<float>(re[i]);
    }
    for (int i = copyLen; i < outLen; ++i) {
        outIr[i] = 0.0f;
    }
}

// Minimum-phase cepstral reconstruction (Kulkarni, Isabelle & Colburn 1999):
// Preserves |H(f)| identically across all frequencies while collapsing excess phase so every
// HRIR starts coherently at sample 0 with matched phase slope (eliminates comb filtering!).
void computeMinimumPhase(const float* in, float* out, int n) {
    size_t fftLen = 1;
    while (fftLen < static_cast<size_t>(n) * 4) fftLen <<= 1;

    std::vector<double> re(fftLen, 0.0), im(fftLen, 0.0);
    for (int i = 0; i < n; ++i) {
        re[static_cast<size_t>(i)] = static_cast<double>(in[i]);
    }
    radix2Fft(re, im, false);

    // Log-magnitude spectrum (with -100 dB floor to prevent log(0))
    for (size_t k = 0; k < fftLen; ++k) {
        const double mag = std::sqrt(re[k] * re[k] + im[k] * im[k]);
        re[k] = std::log(std::max(mag, 1e-6));
        im[k] = 0.0;
    }
    // Real cepstrum via IFFT
    radix2Fft(re, im, true);

    // Causal minimum-phase cepstral folding: c[0], 2*c[1..N/2-1], c[N/2], 0 for k > N/2
    for (size_t k = 1; k < fftLen / 2; ++k) {
        re[k] *= 2.0;
        im[k] = 0.0;
    }
    im[0] = 0.0;
    im[fftLen / 2] = 0.0;
    for (size_t k = fftLen / 2 + 1; k < fftLen; ++k) {
        re[k] = 0.0;
        im[k] = 0.0;
    }

    // Back to complex log-spectrum -> exp() -> IFFT to minimum-phase time-domain impulse
    radix2Fft(re, im, false);
    for (size_t k = 0; k < fftLen; ++k) {
        const double mag = std::exp(re[k]);
        const double ph = im[k];
        re[k] = mag * std::cos(ph);
        im[k] = mag * std::sin(ph);
    }
    radix2Fft(re, im, true);

    for (int i = 0; i < n; ++i) {
        out[i] = static_cast<float>(re[static_cast<size_t>(i)]);
    }
}

double findPeakSampleParabolic(const float* ir, int n) {
    double peakAbs = 0.0;
    int peakIdx = 0;
    for (int i = 0; i < n; ++i) {
        const double a = std::abs(static_cast<double>(ir[i]));
        if (a > peakAbs) {
            peakAbs = a;
            peakIdx = i;
        }
    }
    double pos = static_cast<double>(peakIdx);
    if (peakIdx > 0 && peakIdx + 1 < n) {
        const double y0 = std::abs(static_cast<double>(ir[peakIdx - 1]));
        const double y1 = std::abs(static_cast<double>(ir[peakIdx]));
        const double y2 = std::abs(static_cast<double>(ir[peakIdx + 1]));
        const double denom = y0 - 2.0 * y1 + y2;
        if (std::abs(denom) > 1e-12) {
            const double delta = 0.5 * (y0 - y2) / denom;
            if (std::abs(delta) <= 1.0) {
                pos += delta;
            }
        }
    }
    return pos;
}

struct Vec3d {
    double x, y, z;
    Vec3d operator-(const Vec3d& o) const { return {x - o.x, y - o.y, z - o.z}; }
    double dot(const Vec3d& o) const { return x * o.x + y * o.y + z * o.z; }
    Vec3d cross(const Vec3d& o) const {
        return {y * o.z - z * o.y, z * o.x - x * o.z, x * o.y - y * o.x};
    }
    double norm() const { return std::sqrt(x * x + y * y + z * z); }
};

} // namespace

float HrirInterpolator::sampleSinc8(const float* ir, int len, float pos) {
    if (pos <= -4.0f || pos >= static_cast<float>(len + 3)) {
        return 0.0f;
    }
    const int base = static_cast<int>(std::floor(pos));
    const float frac = pos - static_cast<float>(base);
    const int phase = std::clamp(
        static_cast<int>(frac * static_cast<float>(Sinc8Table::kPhases) + 0.5f),
        0,
        Sinc8Table::kPhases
    );
    const float* coeff = getSinc8Table().table[phase];

    float sum = 0.0f;
    const int start = base - 3;
    if (start >= 0 && start + 7 < len) {
        sum = ir[start]     * coeff[0]
            + ir[start + 1] * coeff[1]
            + ir[start + 2] * coeff[2]
            + ir[start + 3] * coeff[3]
            + ir[start + 4] * coeff[4]
            + ir[start + 5] * coeff[5]
            + ir[start + 6] * coeff[6]
            + ir[start + 7] * coeff[7];
    } else {
        for (int t = 0; t < 8; ++t) {
            const int idx = start + t;
            if (idx >= 0 && idx < len) {
                sum += ir[idx] * coeff[t];
            }
        }
    }
    return sum;
}

void HrirInterpolator::clear() {
    mReady = false;
    mIrLength = 0;
    mSampleRate = 48000;
    mAnchorSample = 8.0f;
    mAligned.clear();
    mTriangles.clear();
    mCellOffsets.clear();
    mCellTriangles.clear();
}

bool HrirInterpolator::build(const std::vector<RawEntryView>& entries, uint32_t irLength, uint32_t sampleRate) {
    clear();
    if (entries.empty() || irLength < 32) {
        return false;
    }

    mIrLength = irLength;
    mSampleRate = sampleRate > 0 ? sampleRate : 48000;
    const size_t nEntries = entries.size();
    const int n = static_cast<int>(irLength);

    // 1. Find front-center reference entry (closest to (0, 0, -1))
    size_t refIdx = 0;
    double bestRefDot = -2.0;
    for (size_t i = 0; i < nEntries; ++i) {
        const double d = -static_cast<double>(entries[i].uz);
        if (d > bestRefDot) {
            bestRefDot = d;
            refIdx = i;
        }
    }

    std::vector<float> refIr(static_cast<size_t>(n));
    for (int k = 0; k < n; ++k) {
        refIr[static_cast<size_t>(k)] = 0.5f * (static_cast<float>(entries[refIdx].leftIr[k]) +
                                                static_cast<float>(entries[refIdx].rightIr[k])) * kInt16Scale;
    }
    const double refPeak = findPeakSampleParabolic(refIr.data(), n);

    // 2. Estimate smooth, outlier-free sub-sample delays (delayL, delayR) via low-pass wavefront alignment
    //    guided by Woodworth acoustic head radius (~8.75 cm -> ~35 samples @ 48 kHz max ITD)
    const int maxLag = std::min(48, std::max(8, n / 2 - 2));
    const double maxEarShiftSamples = 0.00038 * static_cast<double>(mSampleRate); // ~18.2 samples per ear @ 48 kHz
    std::vector<double> rawDelayL(nEntries, 0.0);
    std::vector<double> rawDelayR(nEntries, 0.0);
    std::vector<float> tmpL(static_cast<size_t>(n));
    std::vector<float> tmpR(static_cast<size_t>(n));
    std::vector<float> lpL(static_cast<size_t>(n));
    std::vector<float> lpR(static_cast<size_t>(n));

    double minRawDelay = 1e9;
    for (size_t i = 0; i < nEntries; ++i) {
        for (int k = 0; k < n; ++k) {
            tmpL[static_cast<size_t>(k)] = static_cast<float>(entries[i].leftIr[k]) * kInt16Scale;
            tmpR[static_cast<size_t>(k)] = static_cast<float>(entries[i].rightIr[k]) * kInt16Scale;
        }
        zeroPhaseLowpass(tmpL.data(), lpL.data(), n, static_cast<double>(mSampleRate));
        zeroPhaseLowpass(tmpR.data(), lpR.data(), n, static_cast<double>(mSampleRate));

        // Expected Woodworth ear offset from lateral component ux (+1 right -> L delayed, R leads)
        const double ux = std::clamp(static_cast<double>(entries[i].ux), -1.0, 1.0);
        const int expItd = static_cast<int>(std::llround(-2.0 * ux * maxEarShiftSamples));

        const double lpItd = crossCorrLagWindowed(lpL.data(), lpR.data(), n, expItd, 10, maxLag);
        // Refine full-band ITD strictly within +/- 2 samples of low-pass wavefront ITD
        const double rawItd = crossCorrLagWindowed(tmpL.data(), tmpR.data(), n,
                                                   static_cast<int>(std::llround(lpItd)), 2, maxLag);

        // Constant common-mode propagation anchor removes MIT KEMAR boom-arm distance jitter
        // across elevation rings while preserving exact physical ITD (dR - dL == rawItd).
        const double mid = refPeak;
        double dL = mid - 0.5 * rawItd;
        double dR = mid + 0.5 * rawItd;

        rawDelayL[i] = dL;
        rawDelayR[i] = dR;
        minRawDelay = std::min(minRawDelay, std::min(dL, dR));
    }

    // Choose common anchor: minimum-phase cepstrum aligns onset at sample kMinPhasePad for dense measured
    // datasets (>= 32 directions), while sparse synthetic packs keep time-shift alignment to preserve reflection taps.
    const bool useMinPhase = (nEntries >= 32);
    constexpr double kMinPhasePad = 4.0;
    const double anchor = useMinPhase
        ? std::min(kMinPhasePad, std::max(0.0, std::floor(minRawDelay)))
        : std::clamp(std::floor(minRawDelay - 1.0), 0.0, 12.0);
    mAnchorSample = static_cast<float>(anchor);

    std::vector<float> minL(static_cast<size_t>(n));
    std::vector<float> minR(static_cast<size_t>(n));
    size_t magFft = 512;
    while (magFft < static_cast<size_t>(n) * 4 && magFft < 512) magFft <<= 1;
    mMagFftLen = static_cast<uint32_t>(magFft);
    const size_t magBins = magFft / 2 + 1;
    std::vector<double> fftRe(magFft, 0.0), fftIm(magFft, 0.0);

    mAligned.resize(nEntries);
    for (size_t i = 0; i < nEntries; ++i) {
        for (int k = 0; k < n; ++k) {
            tmpL[static_cast<size_t>(k)] = static_cast<float>(entries[i].leftIr[k]) * kInt16Scale;
            tmpR[static_cast<size_t>(k)] = static_cast<float>(entries[i].rightIr[k]) * kInt16Scale;
        }

        const float delL = static_cast<float>(std::clamp(rawDelayL[i] - anchor, 0.0, static_cast<double>(n - 2)));
        const float delR = static_cast<float>(std::clamp(rawDelayR[i] - anchor, 0.0, static_cast<double>(n - 2)));

        AlignedEntry& ae = mAligned[i];
        ae.ux = entries[i].ux;
        ae.uy = entries[i].uy;
        ae.uz = entries[i].uz;
        ae.delayL = delL;
        ae.delayR = delR;
        ae.itdSamples = delR - delL;
        ae.alignedL.resize(static_cast<size_t>(n));
        ae.alignedR.resize(static_cast<size_t>(n));
        ae.minPhaseL.resize(static_cast<size_t>(n));
        ae.minPhaseR.resize(static_cast<size_t>(n));
        ae.logMagL.resize(magBins);
        ae.logMagR.resize(magBins);

        // Stage 1.1: Always precompute minimum-phase HRIR for every entry
        computeMinimumPhase(tmpL.data(), minL.data(), n);
        computeMinimumPhase(tmpR.data(), minR.data(), n);
        ae.minPhaseL = minL;
        ae.minPhaseR = minR;

        // Stage 1.2: Precompute half-spectrum log-magnitude for magnitude+ITD interpolation
        std::fill(fftRe.begin(), fftRe.end(), 0.0);
        std::fill(fftIm.begin(), fftIm.end(), 0.0);
        for (int k = 0; k < n; ++k) fftRe[static_cast<size_t>(k)] = static_cast<double>(tmpL[static_cast<size_t>(k)]);
        radix2Fft(fftRe, fftIm, false);
        for (size_t k = 0; k < magBins; ++k) {
            const double mag = std::sqrt(fftRe[k] * fftRe[k] + fftIm[k] * fftIm[k]);
            ae.logMagL[k] = static_cast<float>(std::log(std::max(mag, 1e-6)));
        }

        std::fill(fftRe.begin(), fftRe.end(), 0.0);
        std::fill(fftIm.begin(), fftIm.end(), 0.0);
        for (int k = 0; k < n; ++k) fftRe[static_cast<size_t>(k)] = static_cast<double>(tmpR[static_cast<size_t>(k)]);
        radix2Fft(fftRe, fftIm, false);
        for (size_t k = 0; k < magBins; ++k) {
            const double mag = std::sqrt(fftRe[k] * fftRe[k] + fftIm[k] * fftIm[k]);
            ae.logMagR[k] = static_cast<float>(std::log(std::max(mag, 1e-6)));
        }

        if (useMinPhase) {
            // Sub-sample align minR's onset peak to minL (removes ~1-2 sample contralateral group-delay offset)
            const float resLag = static_cast<float>(crossCorrLagWindowed(minL.data(), minR.data(), n, 0, 6, 8));
            const float padF = static_cast<float>(anchor);
            for (int k = 0; k < n; ++k) {
                ae.alignedL[static_cast<size_t>(k)] = sampleSinc8(minL.data(), n, static_cast<float>(k) - padF);
                ae.alignedR[static_cast<size_t>(k)] = sampleSinc8(minR.data(), n, static_cast<float>(k) - padF + resLag);
            }
        } else {
            for (int k = 0; k < n; ++k) {
                ae.alignedL[static_cast<size_t>(k)] = sampleSinc8(tmpL.data(), n, static_cast<float>(k) + delL);
                ae.alignedR[static_cast<size_t>(k)] = sampleSinc8(tmpR.data(), n, static_cast<float>(k) + delR);
            }
        }
        double eL = 0.0, eR = 0.0;
        for (int k = 0; k < n; ++k) {
            eL += static_cast<double>(ae.alignedL[static_cast<size_t>(k)]) * ae.alignedL[static_cast<size_t>(k)];
            eR += static_cast<double>(ae.alignedR[static_cast<size_t>(k)]) * ae.alignedR[static_cast<size_t>(k)];
        }
        ae.energyL = static_cast<float>(eL);
        ae.energyR = static_cast<float>(eR);
    }

    // 3. Build Spherical Delaunay Triangulation (3D Convex Hull on unit sphere) & O(1) lookup grid
    buildConvexHullDelaunay(entries);
    if (!mTriangles.empty()) {
        buildTriangleGrid(entries);
    }

    mReady = true;
    return true;
}

void HrirInterpolator::buildConvexHullDelaunay(const std::vector<RawEntryView>& entries) {
    mTriangles.clear();
    const size_t n = entries.size();
    if (n < 4) return;

    // Deduplicate near-coincident points (e.g. duplicate zenith/nadir azimuths)
    std::vector<uint32_t> uniqIdx;
    std::vector<Vec3d> pts;
    uniqIdx.reserve(n);
    pts.reserve(n);
    for (size_t i = 0; i < n; ++i) {
        Vec3d p{entries[i].ux, entries[i].uy, entries[i].uz};
        const double len = p.norm();
        if (len < 1e-6) continue;
        p.x /= len; p.y /= len; p.z /= len;
        bool dup = false;
        for (const auto& q : pts) {
            if (p.dot(q) > 0.999999) {
                dup = true;
                break;
            }
        }
        if (!dup) {
            uniqIdx.push_back(static_cast<uint32_t>(i));
            pts.push_back(p);
        }
    }

    const size_t m = pts.size();
    if (m < 4) return;

    // Find 4 non-coplanar vertices to initialize the hull tetrahedron
    size_t i0 = 0, i1 = 1, i2 = 2, i3 = 3;
    double bestDist = -1.0;
    for (size_t i = 1; i < m; ++i) {
        double d = (pts[i] - pts[i0]).norm();
        if (d > bestDist) { bestDist = d; i1 = i; }
    }
    double bestArea = -1.0;
    for (size_t i = 0; i < m; ++i) {
        if (i == i0 || i == i1) continue;
        double a = (pts[i1] - pts[i0]).cross(pts[i] - pts[i0]).norm();
        if (a > bestArea) { bestArea = a; i2 = i; }
    }
    if (bestArea < 1e-9) return;

    Vec3d n012 = (pts[i1] - pts[i0]).cross(pts[i2] - pts[i0]);
    double bestVol = -1.0;
    for (size_t i = 0; i < m; ++i) {
        if (i == i0 || i == i1 || i == i2) continue;
        double v = std::abs(n012.dot(pts[i] - pts[i0]));
        if (v > bestVol) { bestVol = v; i3 = i; }
    }
    if (bestVol < 1e-9) return;

    struct HullFace {
        size_t a, b, c;
        Vec3d normal;
        double offset;
        bool alive;
    };

    const Vec3d centroid{
        0.25 * (pts[i0].x + pts[i1].x + pts[i2].x + pts[i3].x),
        0.25 * (pts[i0].y + pts[i1].y + pts[i2].y + pts[i3].y),
        0.25 * (pts[i0].z + pts[i1].z + pts[i2].z + pts[i3].z)
    };

    auto makeFace = [&](size_t a, size_t b, size_t c) -> HullFace {
        Vec3d norm = (pts[b] - pts[a]).cross(pts[c] - pts[a]);
        if (norm.dot(pts[a] - centroid) < 0.0) {
            std::swap(b, c);
            norm = (pts[b] - pts[a]).cross(pts[c] - pts[a]);
        }
        const double len = norm.norm();
        if (len > 1e-15) {
            norm.x /= len; norm.y /= len; norm.z /= len;
        }
        return HullFace{a, b, c, norm, norm.dot(pts[a]), true};
    };

    std::vector<HullFace> faces;
    faces.reserve(m * 3);
    faces.push_back(makeFace(i0, i1, i2));
    faces.push_back(makeFace(i0, i1, i3));
    faces.push_back(makeFace(i0, i2, i3));
    faces.push_back(makeFace(i1, i2, i3));

    std::vector<bool> used(m, false);
    used[i0] = used[i1] = used[i2] = used[i3] = true;

    std::vector<size_t> visibleFaces;
    visibleFaces.reserve(64);
    auto edgeKey = [](size_t u, size_t v) -> uint64_t {
        return (static_cast<uint64_t>(u) << 32) | static_cast<uint64_t>(v);
    };

    // Incremental 3D convex hull
    for (size_t p = 0; p < m; ++p) {
        if (used[p]) continue;
        visibleFaces.clear();
        for (size_t f = 0; f < faces.size(); ++f) {
            if (!faces[f].alive) continue;
            if (faces[f].normal.dot(pts[p]) - faces[f].offset > 1e-10) {
                visibleFaces.push_back(f);
            }
        }
        if (visibleFaces.empty()) continue;

        std::unordered_map<uint64_t, int> edgeCounts;
        edgeCounts.reserve(visibleFaces.size() * 3);
        for (size_t fIdx : visibleFaces) {
            const auto& fc = faces[fIdx];
            edgeCounts[edgeKey(fc.a, fc.b)]++;
            edgeCounts[edgeKey(fc.b, fc.c)]++;
            edgeCounts[edgeKey(fc.c, fc.a)]++;
            faces[fIdx].alive = false;
        }

        // Horizon edges are directed edges (u, v) whose reverse (v, u) was NOT on a visible face
        for (size_t fIdx : visibleFaces) {
            const auto& fc = faces[fIdx];
            const size_t edges[3][2] = {{fc.a, fc.b}, {fc.b, fc.c}, {fc.c, fc.a}};
            for (int e = 0; e < 3; ++e) {
                const size_t u = edges[e][0];
                const size_t v = edges[e][1];
                if (edgeCounts.find(edgeKey(v, u)) == edgeCounts.end()) {
                    faces.push_back(makeFace(u, v, p));
                }
            }
        }
    }

    // Export alive hull faces as outward-oriented spherical Delaunay triangles
    mTriangles.reserve(m * 2);
    for (const auto& fc : faces) {
        if (!fc.alive) continue;
        uint32_t v0 = uniqIdx[fc.a];
        uint32_t v1 = uniqIdx[fc.b];
        uint32_t v2 = uniqIdx[fc.c];
        Vec3d p0{entries[v0].ux, entries[v0].uy, entries[v0].uz};
        Vec3d p1{entries[v1].ux, entries[v1].uy, entries[v1].uz};
        Vec3d p2{entries[v2].ux, entries[v2].uy, entries[v2].uz};

        // Ensure positive determinant det(p0, p1, p2) > 0 for positive barycentric ray intersection
        double det = p0.dot(p1.cross(p2));
        if (det < 0.0) {
            std::swap(v1, v2);
            std::swap(p1, p2);
            det = -det;
        }
        if (det < 1e-12) continue;

        Vec3d c12 = p1.cross(p2);
        Vec3d c20 = p2.cross(p0);
        Vec3d c01 = p0.cross(p1);
        Triangle tri;
        tri.v0 = v0;
        tri.v1 = v1;
        tri.v2 = v2;
        tri.c12x = c12.x; tri.c12y = c12.y; tri.c12z = c12.z;
        tri.c20x = c20.x; tri.c20y = c20.y; tri.c20z = c20.z;
        tri.c01x = c01.x; tri.c01y = c01.y; tri.c01z = c01.z;
        mTriangles.push_back(tri);
    }
}

void HrirInterpolator::buildTriangleGrid(const std::vector<RawEntryView>& entries) {
    const int totalCells = kGridAzBins * kGridElBins;
    std::vector<std::vector<uint32_t>> buckets(static_cast<size_t>(totalCells));

    auto vecToAzEl = [](double x, double y, double z, double& azDeg, double& elDeg) {
        double az = std::atan2(x, -z) * (180.0 / kPi);
        if (az < 0.0) az += 360.0;
        double el = std::asin(std::clamp(y, -1.0, 1.0)) * (180.0 / kPi);
        azDeg = az;
        elDeg = el;
    };

    for (uint32_t tIdx = 0; tIdx < static_cast<uint32_t>(mTriangles.size()); ++tIdx) {
        const Triangle& tri = mTriangles[tIdx];
        const uint32_t vs[3] = {tri.v0, tri.v1, tri.v2};
        double azs[3], els[3];
        double minEl = 90.0, maxEl = -90.0;
        for (int k = 0; k < 3; ++k) {
            const auto& e = entries[vs[k]];
            vecToAzEl(e.ux, e.uy, e.uz, azs[k], els[k]);
            minEl = std::min(minEl, els[k]);
            maxEl = std::max(maxEl, els[k]);
        }

        // Check if triangle spans a pole (high/low elevation cap) or crosses azimuth 0/360 seam
        bool spansPole = (maxEl > 78.0 || minEl < -78.0);
        // Also check if triangle covers the bottom open cap of KEMAR (e.g. -40 deg ring across nadir)
        if (!spansPole) {
            const auto& e0 = entries[tri.v0];
            const auto& e1 = entries[tri.v1];
            const auto& e2 = entries[tri.v2];
            double mx = e0.ux + e1.ux + e2.ux;
            double my = e0.uy + e1.uy + e2.uy;
            double mz = e0.uz + e1.uz + e2.uz;
            double ml = std::sqrt(mx * mx + my * my + mz * mz);
            if (ml > 1e-6) {
                double midEl = std::asin(std::clamp(my / ml, -1.0, 1.0)) * (180.0 / kPi);
                if (midEl < -70.0 || midEl > 70.0) spansPole = true;
                minEl = std::min(minEl, midEl);
                maxEl = std::max(maxEl, midEl);
            }
        }

        int elBinMin = std::clamp(static_cast<int>(std::floor((minEl + 90.0) * 0.5)) - 1, 0, kGridElBins - 1);
        int elBinMax = std::clamp(static_cast<int>(std::ceil((maxEl + 90.0) * 0.5)) + 1, 0, kGridElBins - 1);
        if (spansPole) {
            if (maxEl > 0.0) elBinMax = kGridElBins - 1;
            if (minEl < 0.0) elBinMin = 0;
            for (int azBin = 0; azBin < kGridAzBins; ++azBin) {
                for (int elBin = elBinMin; elBin <= elBinMax; ++elBin) {
                    buckets[static_cast<size_t>(azBin * kGridElBins + elBin)].push_back(tIdx);
                }
            }
            continue;
        }

        // Unwrap azimuths around azs[0] to handle 355 -> 5 deg seam cleanly
        double minAz = azs[0], maxAz = azs[0];
        for (int k = 1; k < 3; ++k) {
            double d = azs[k] - azs[0];
            if (d > 180.0) d -= 360.0;
            if (d < -180.0) d += 360.0;
            double unwrapped = azs[0] + d;
            minAz = std::min(minAz, unwrapped);
            maxAz = std::max(maxAz, unwrapped);
        }

        if (maxAz - minAz >= 160.0) {
            for (int azBin = 0; azBin < kGridAzBins; ++azBin) {
                for (int elBin = elBinMin; elBin <= elBinMax; ++elBin) {
                    buckets[static_cast<size_t>(azBin * kGridElBins + elBin)].push_back(tIdx);
                }
            }
        } else {
            int azStart = static_cast<int>(std::floor(minAz * 0.5)) - 1;
            int azEnd = static_cast<int>(std::ceil(maxAz * 0.5)) + 1;
            for (int ab = azStart; ab <= azEnd; ++ab) {
                int wrapped = ((ab % kGridAzBins) + kGridAzBins) % kGridAzBins;
                for (int elBin = elBinMin; elBin <= elBinMax; ++elBin) {
                    buckets[static_cast<size_t>(wrapped * kGridElBins + elBin)].push_back(tIdx);
                }
            }
        }
    }

    // Flatten into CSR arrays for cache-friendly O(1) lookup
    mCellOffsets.resize(static_cast<size_t>(totalCells + 1), 0);
    size_t totalRefs = 0;
    for (int c = 0; c < totalCells; ++c) {
        mCellOffsets[static_cast<size_t>(c)] = static_cast<uint32_t>(totalRefs);
        totalRefs += buckets[static_cast<size_t>(c)].size();
    }
    mCellOffsets[static_cast<size_t>(totalCells)] = static_cast<uint32_t>(totalRefs);
    mCellTriangles.reserve(totalRefs);
    for (int c = 0; c < totalCells; ++c) {
        const auto& b = buckets[static_cast<size_t>(c)];
        mCellTriangles.insert(mCellTriangles.end(), b.begin(), b.end());
    }
}

bool HrirInterpolator::getAlignedEntry(size_t index, const float*& outAlignedL, const float*& outAlignedR,
                                       float& outDelayL, float& outDelayR) const {
    if (!mReady || index >= mAligned.size()) {
        outAlignedL = nullptr;
        outAlignedR = nullptr;
        outDelayL = 0.0f;
        outDelayR = 0.0f;
        return false;
    }
    outAlignedL = mAligned[index].alignedL.data();
    outAlignedR = mAligned[index].alignedR.data();
    outDelayL = mAligned[index].delayL;
    outDelayR = mAligned[index].delayR;
    return true;
}

int HrirInterpolator::queryWeights(float azimuthDeg, float elevationDeg,
                                   uint32_t outIndices[4], float outWeights[4]) const {
    for (int i = 0; i < 4; ++i) {
        outIndices[i] = 0;
        outWeights[i] = 0.0f;
    }
    if (!mReady || mAligned.empty()) return 0;

    const float clampedEl = std::clamp(elevationDeg, -90.0f, 90.0f);
    float normAz = std::fmod(azimuthDeg, 360.0f);
    if (normAz < 0.0f) normAz += 360.0f;
    const double elRad = static_cast<double>(clampedEl) * (kPi / 180.0);
    const double azRad = static_cast<double>(normAz) * (kPi / 180.0);
    const double cosEl = std::cos(elRad);
    const double qx = cosEl * std::sin(azRad);
    const double qy = std::sin(elRad);
    const double qz = -cosEl * std::cos(azRad);

    auto testTriangle = [&](const Triangle& tri) -> bool {
        const double u0 = qx * tri.c12x + qy * tri.c12y + qz * tri.c12z;
        if (u0 < -1e-7) return false;
        const double u1 = qx * tri.c20x + qy * tri.c20y + qz * tri.c20z;
        if (u1 < -1e-7) return false;
        const double u2 = qx * tri.c01x + qy * tri.c01y + qz * tri.c01z;
        if (u2 < -1e-7) return false;
        const double sum = u0 + u1 + u2;
        if (sum <= 1e-12) return false;
        const double inv = 1.0 / sum;
        outIndices[0] = tri.v0;
        outIndices[1] = tri.v1;
        outIndices[2] = tri.v2;
        outWeights[0] = static_cast<float>(std::max(0.0, u0) * inv);
        outWeights[1] = static_cast<float>(std::max(0.0, u1) * inv);
        outWeights[2] = static_cast<float>(std::max(0.0, u2) * inv);
        // Re-normalize after clamping tiny negative epsilon
        const float wSum = outWeights[0] + outWeights[1] + outWeights[2];
        if (wSum > 0.0f) {
            outWeights[0] /= wSum;
            outWeights[1] /= wSum;
            outWeights[2] /= wSum;
        }
        return true;
    };

    // 1. O(1) CSR spatial grid lookup into Spherical Delaunay triangles
    if (!mTriangles.empty() && mCellOffsets.size() == static_cast<size_t>(kGridAzBins * kGridElBins + 1)) {
        int azBin = static_cast<int>(normAz * 0.5f);
        if (azBin >= kGridAzBins) azBin = 0;
        int elBin = std::clamp(static_cast<int>(std::lround((clampedEl + 90.0f) * 0.5f)), 0, kGridElBins - 1);
        const size_t cell = static_cast<size_t>(azBin * kGridElBins + elBin);
        const uint32_t begin = mCellOffsets[cell];
        const uint32_t end = mCellOffsets[cell + 1];
        for (uint32_t k = begin; k < end; ++k) {
            if (testTriangle(mTriangles[mCellTriangles[k]])) {
                return 3;
            }
        }
        // Rare boundary fallback: linear scan over hull triangles
        for (const auto& tri : mTriangles) {
            if (testTriangle(tri)) {
                return 3;
            }
        }
    }

    // 2. Smooth Gaussian kernel fallback (sigma = 5 deg) over k=4 nearest entries
    constexpr double kSigmaRad = 5.0 * (kPi / 180.0);
    constexpr double kInvTwoSigmaSq = 1.0 / (2.0 * kSigmaRad * kSigmaRad);
    double bestAng[4] = {1e9, 1e9, 1e9, 1e9};
    uint32_t bestIdx[4] = {0, 0, 0, 0};
    int found = 0;

    for (size_t i = 0; i < mAligned.size(); ++i) {
        const double dot = std::clamp(
            qx * static_cast<double>(mAligned[i].ux) +
            qy * static_cast<double>(mAligned[i].uy) +
            qz * static_cast<double>(mAligned[i].uz),
            -1.0, 1.0);
        const double ang = std::acos(dot);
        if (ang < bestAng[3]) {
            int pos = 3;
            while (pos > 0 && ang < bestAng[pos - 1]) {
                bestAng[pos] = bestAng[pos - 1];
                bestIdx[pos] = bestIdx[pos - 1];
                --pos;
            }
            bestAng[pos] = ang;
            bestIdx[pos] = static_cast<uint32_t>(i);
            if (found < 4) ++found;
        }
    }

    if (found > 0 && bestAng[0] < 1e-4) {
        outIndices[0] = bestIdx[0];
        outWeights[0] = 1.0f;
        return 1;
    }

    double wSum = 0.0;
    for (int i = 0; i < found; ++i) {
        outIndices[i] = bestIdx[i];
        const double w = std::exp(-(bestAng[i] * bestAng[i]) * kInvTwoSigmaSq);
        outWeights[i] = static_cast<float>(w);
        wSum += w;
    }
    if (wSum > 1e-12) {
        const float inv = static_cast<float>(1.0 / wSum);
        for (int i = 0; i < found; ++i) outWeights[i] *= inv;
    } else if (found > 0) {
        outWeights[0] = 1.0f;
        found = 1;
    }
    return found;
}

bool HrirInterpolator::getMinPhaseEntry(size_t index, const float*& outMinL, const float*& outMinR,
                                        float& outItdSamples) const {
    if (!mReady || index >= mAligned.size()) {
        outMinL = nullptr;
        outMinR = nullptr;
        outItdSamples = 0.0f;
        return false;
    }
    outMinL = mAligned[index].minPhaseL.data();
    outMinR = mAligned[index].minPhaseR.data();
    outItdSamples = mAligned[index].itdSamples;
    return true;
}

void HrirInterpolator::synthesize(float azimuthDeg, float elevationDeg,
                                  const std::vector<RawEntryView>& rawEntries,
                                  float* outLeftIr, float* outRightIr, int outIrLength,
                                  int targetSampleRate, float pinnaScale,
                                  HrirRepresentationMode repMode,
                                  HrtfInterpolationMode interpMode) const {
    if (!outLeftIr || !outRightIr || outIrLength <= 0 || !mReady || mAligned.empty()) {
        if (outLeftIr && outIrLength > 0) std::memset(outLeftIr, 0, static_cast<size_t>(outIrLength) * sizeof(float));
        if (outRightIr && outIrLength > 0) std::memset(outRightIr, 0, static_cast<size_t>(outIrLength) * sizeof(float));
        return;
    }

    uint32_t indices[4] = {0, 0, 0, 0};
    float weights[4] = {0.0f, 0.0f, 0.0f, 0.0f};
    const int count = queryWeights(azimuthDeg, elevationDeg, indices, weights);
    if (count <= 0) {
        std::memset(outLeftIr, 0, static_cast<size_t>(outIrLength) * sizeof(float));
        std::memset(outRightIr, 0, static_cast<size_t>(outIrLength) * sizeof(float));
        return;
    }

    const float srcSr = static_cast<float>(mSampleRate > 0 ? mSampleRate : 48000);
    const float dstSr = static_cast<float>(targetSampleRate > 0 ? targetSampleRate : 48000);
    const float clampedPinna = std::clamp(pinnaScale, 0.80f, 1.25f);
    const float srRatio = srcSr / dstSr;
    const float rateRatio = srRatio * clampedPinna;
    const int srcLen = static_cast<int>(mIrLength);

    // Exact measured vertex fast-path in default Raw + ComplexBarycentric mode (preserves 0.0 error at measured points)
    int exactSlot = -1;
    for (int j = 0; j < count; ++j) {
        if (weights[j] > 0.99999f) {
            exactSlot = static_cast<int>(indices[j]);
            break;
        }
    }
    if (repMode == HrirRepresentationMode::Raw &&
        interpMode == HrtfInterpolationMode::ComplexBarycentric &&
        exactSlot >= 0 && std::abs(rateRatio - 1.0f) < 0.005f &&
        static_cast<size_t>(exactSlot) < rawEntries.size()) {
        const int copyLen = std::min(outIrLength, srcLen);
        const int16_t* rl = rawEntries[static_cast<size_t>(exactSlot)].leftIr;
        const int16_t* rr = rawEntries[static_cast<size_t>(exactSlot)].rightIr;
        for (int i = 0; i < copyLen; ++i) {
            outLeftIr[i] = static_cast<float>(rl[i]) * kInt16Scale;
            outRightIr[i] = static_cast<float>(rr[i]) * kInt16Scale;
        }
        if (copyLen < outIrLength) {
            std::memset(outLeftIr + copyLen, 0, static_cast<size_t>(outIrLength - copyLen) * sizeof(float));
            std::memset(outRightIr + copyLen, 0, static_cast<size_t>(outIrLength - copyLen) * sizeof(float));
        }
        return;
    }

    // Stack-allocated aligned scratch buffers (zero heap allocations; kMaxSrcLen = 512)
    constexpr int kMaxSrcLen = 512;
    const int safeSrcLen = std::min(srcLen, kMaxSrcLen);
    float blendedL[kMaxSrcLen];
    float blendedR[kMaxSrcLen];

    float interpDelayL = 0.0f;
    float interpDelayR = 0.0f;
    float interpItd = 0.0f;
    float targetEnergyL = 0.0f;
    float targetEnergyR = 0.0f;
    for (int j = 0; j < count; ++j) {
        interpDelayL += mAligned[indices[j]].delayL * weights[j];
        interpDelayR += mAligned[indices[j]].delayR * weights[j];
        interpItd += mAligned[indices[j]].itdSamples * weights[j];
        targetEnergyL += mAligned[indices[j]].energyL * weights[j];
        targetEnergyR += mAligned[indices[j]].energyR * weights[j];
    }

    float eqGainL = 1.0f;
    float eqGainR = 1.0f;
    float delayApplyL = interpDelayL;
    float delayApplyR = interpDelayR;

    if (interpMode == HrtfInterpolationMode::MagnitudeItdBarycentric) {
        // Stage 1.2: Interpolate magnitude per ear barycentrically (energy-preserving log-domain
        // minimum-phase cepstral reconstruction) + separate broadband fractional ITD -> zero comb cancellation
        const size_t magBins = static_cast<size_t>(mMagFftLen / 2 + 1);
        float interpLogMagL[257]{};
        float interpLogMagR[257]{};
        const size_t safeBins = std::min<size_t>(magBins, 257);
        for (size_t b = 0; b < safeBins; ++b) {
            float magL = 0.0f;
            float magR = 0.0f;
            for (int j = 0; j < count; ++j) {
                const float w = weights[j];
                magL += std::exp(mAligned[indices[j]].logMagL[b]) * w;
                magR += std::exp(mAligned[indices[j]].logMagR[b]) * w;
            }
            interpLogMagL[b] = std::log(std::max(magL, 1e-6f));
            interpLogMagR[b] = std::log(std::max(magR, 1e-6f));
        }
        reconstructMinPhaseFromLogMagStack(interpLogMagL, mMagFftLen, blendedL, safeSrcLen);
        reconstructMinPhaseFromLogMagStack(interpLogMagR, mMagFftLen, blendedR, safeSrcLen);
        float blendedEnergyL = 0.0f;
        float blendedEnergyR = 0.0f;
        for (int k = 0; k < safeSrcLen; ++k) {
            blendedEnergyL += blendedL[k] * blendedL[k];
            blendedEnergyR += blendedR[k] * blendedR[k];
        }
        eqGainL = (blendedEnergyL > 1e-10f && targetEnergyL > 1e-10f)
            ? std::clamp(std::sqrt(targetEnergyL / blendedEnergyL), 0.85f, 1.25f) : 1.0f;
        eqGainR = (blendedEnergyR > 1e-10f && targetEnergyR > 1e-10f)
            ? std::clamp(std::sqrt(targetEnergyR / blendedEnergyR), 0.85f, 1.25f) : 1.0f;
        // Causal pad + separate broadband ITD (minimum-phase starts at sample 0 -> pad by 4 samples so sinc never clips)
        constexpr float kCausalPad = 4.0f;
        delayApplyL = kCausalPad + std::max(0.0f, -interpItd);
        delayApplyR = kCausalPad + std::max(0.0f, interpItd);
    } else if (repMode == HrirRepresentationMode::MinimumPhase) {
        // Stage 1.1: Minimum-phase HRIR + separate broadband fractional ITD
        float blendedEnergyL = 0.0f;
        float blendedEnergyR = 0.0f;
        for (int k = 0; k < safeSrcLen; ++k) {
            float lSum = 0.0f;
            float rSum = 0.0f;
            for (int j = 0; j < count; ++j) {
                const float w = weights[j];
                lSum += mAligned[indices[j]].minPhaseL[static_cast<size_t>(k)] * w;
                rSum += mAligned[indices[j]].minPhaseR[static_cast<size_t>(k)] * w;
            }
            blendedL[k] = lSum;
            blendedR[k] = rSum;
            blendedEnergyL += lSum * lSum;
            blendedEnergyR += rSum * rSum;
        }
        eqGainL = (blendedEnergyL > 1e-10f && targetEnergyL > 1e-10f)
            ? std::clamp(std::sqrt(targetEnergyL / blendedEnergyL), 0.75f, 1.35f) : 1.0f;
        eqGainR = (blendedEnergyR > 1e-10f && targetEnergyR > 1e-10f)
            ? std::clamp(std::sqrt(targetEnergyR / blendedEnergyR), 0.75f, 1.35f) : 1.0f;
        constexpr float kCausalPad = 4.0f;
        delayApplyL = kCausalPad + std::max(0.0f, -interpItd);
        delayApplyR = kCausalPad + std::max(0.0f, interpItd);
    } else {
        // Default Q2 ComplexBarycentric path (unchanged behavior for 100% Q0-Q6 preservation)
        float blendedEnergyL = 0.0f;
        float blendedEnergyR = 0.0f;
        for (int k = 0; k < safeSrcLen; ++k) {
            float lSum = 0.0f;
            float rSum = 0.0f;
            for (int j = 0; j < count; ++j) {
                const float w = weights[j];
                lSum += mAligned[indices[j]].alignedL[static_cast<size_t>(k)] * w;
                rSum += mAligned[indices[j]].alignedR[static_cast<size_t>(k)] * w;
            }
            blendedL[k] = lSum;
            blendedR[k] = rSum;
            blendedEnergyL += lSum * lSum;
            blendedEnergyR += rSum * rSum;
        }
        eqGainL = (blendedEnergyL > 1e-10f && targetEnergyL > 1e-10f)
            ? std::clamp(std::sqrt(targetEnergyL / blendedEnergyL), 0.75f, 1.35f)
            : 1.0f;
        eqGainR = (blendedEnergyR > 1e-10f && targetEnergyR > 1e-10f)
            ? std::clamp(std::sqrt(targetEnergyR / blendedEnergyR), 0.75f, 1.35f)
            : 1.0f;
    }

    // 2. Re-apply fractional ear delays + sample-rate / pinna-scale resampling via 8-tap Kaiser sinc.
    // Exact valid tap count: ceil(srcLen / rateRatio), never truncating upsampled tails or zero-padding prematurely.
    const int validOutTaps = std::min(
        outIrLength,
        std::max(1, static_cast<int>(std::ceil(static_cast<double>(safeSrcLen) / static_cast<double>(rateRatio))))
    );
    const float gainNorm = (std::abs(rateRatio - 1.0f) < 0.005f)
        ? 1.0f
        : (srRatio * std::sqrt(clampedPinna));

    const float scaleL = gainNorm * eqGainL;
    const float scaleR = gainNorm * eqGainR;
    for (int i = 0; i < validOutTaps; ++i) {
        const float srcT = static_cast<float>(i) * rateRatio;
        outLeftIr[i] = sampleSinc8(blendedL, safeSrcLen, srcT - delayApplyL) * scaleL;
        outRightIr[i] = sampleSinc8(blendedR, safeSrcLen, srcT - delayApplyR) * scaleR;
    }
    if (validOutTaps < outIrLength) {
        std::memset(outLeftIr + validOutTaps, 0, static_cast<size_t>(outIrLength - validOutTaps) * sizeof(float));
        std::memset(outRightIr + validOutTaps, 0, static_cast<size_t>(outIrLength - validOutTaps) * sizeof(float));
    }
}

} // namespace arbiter
