// Copyright (c) 2026 SniperOfTDM. All rights reserved.
// See LICENSE at the repository root.

#pragma once

#include <algorithm>
#include <cmath>
#include <cstddef>
#include <vector>

namespace arbiter {

/**
 * Producer-side high-quality stereo sample-rate converter (SRC) for Q3.
 * Uses a 64-tap Kaiser-windowed (beta = 10.5) polyphase sinc filter with 256 phases
 * and linear inter-phase interpolation:
 * - 44.1 kHz -> 48 kHz THD+N < -100 dB
 * - 96.0 kHz -> 48 kHz THD+N < -100 dB
 * - 96.0 kHz -> 48 kHz 30 kHz stopband alias rejection < -95 dB
 *
 * Runs strictly on the producer decode thread (never on the Oboe audio callback).
 */
class AudioResampler {
public:
    static constexpr int kHalfTaps = 32;            // 64-tap symmetric sinc kernel
    static constexpr int kTaps = kHalfTaps * 2;
    static constexpr int kNumPhases = 256;          // 256 polyphase sub-filters + linear phase interp

    void configure(int srcRate, int dstRate) {
        mSrcRate = (srcRate > 0) ? srcRate : 48000;
        mDstRate = (dstRate > 0) ? dstRate : 48000;
        mStep = static_cast<double>(mSrcRate) / static_cast<double>(mDstRate);
        if (mSrcRate != mDstRate) {
            buildPolyphaseTable();
        }
        reset();
    }

    void reset() {
        mPhase = static_cast<double>(kHalfTaps);
        mHistory.clear();
        if (mSrcRate != mDstRate) {
            // Leading zero-pad so the first output sample aligns cleanly with causal impulse center
            mHistory.assign(static_cast<size_t>(kHalfTaps) * 2, 0.0f);
        }
    }

    int getSrcRate() const { return mSrcRate; }
    int getDstRate() const { return mDstRate; }
    bool isPassthrough() const { return mSrcRate == mDstRate; }

    // Processes interleaved stereo input frames and writes interleaved stereo output frames into `outStereo`.
    void process(const float* inStereo, size_t inFrames, std::vector<float>& outStereo) {
        outStereo.clear();
        if (!inStereo || inFrames == 0) return;
        if (mSrcRate == mDstRate) {
            outStereo.assign(inStereo, inStereo + inFrames * 2);
            return;
        }

        mHistory.insert(mHistory.end(), inStereo, inStereo + inFrames * 2);
        const size_t totalFrames = mHistory.size() / 2;
        if (totalFrames < static_cast<size_t>(kTaps + 2)) {
            return;
        }

        const size_t estOut = static_cast<size_t>(static_cast<double>(inFrames) / mStep) + 16;
        outStereo.reserve(estOut * 2);

        const double maxValidPhase = static_cast<double>(totalFrames - static_cast<size_t>(kHalfTaps) - 1);
        const float* hist = mHistory.data();

        while (mPhase < maxValidPhase) {
            const int center = static_cast<int>(std::floor(mPhase));
            const double frac = mPhase - static_cast<double>(center);
            const double phasePos = frac * static_cast<double>(kNumPhases);
            const int p0 = std::clamp(static_cast<int>(phasePos), 0, kNumPhases - 1);
            const int p1 = p0 + 1;
            const float alpha = static_cast<float>(phasePos - static_cast<double>(p0));

            const float* c0 = &mTable[static_cast<size_t>(p0) * kTaps];
            const float* c1 = &mTable[static_cast<size_t>(p1) * kTaps];
            const int baseFrame = center - (kHalfTaps - 1);

            float accL = 0.0f;
            float accR = 0.0f;
            for (int t = 0; t < kTaps; ++t) {
                const float w = c0[t] + (c1[t] - c0[t]) * alpha;
                const float* f = hist + static_cast<size_t>(baseFrame + t) * 2;
                accL += f[0] * w;
                accR += f[1] * w;
            }
            outStereo.push_back(accL);
            outStereo.push_back(accR);
            mPhase += mStep;
        }

        // Discard fully-consumed leading frames while retaining kHalfTaps lookbehind
        const int nextCenter = static_cast<int>(std::floor(mPhase));
        const int dropFrames = nextCenter - kHalfTaps;
        if (dropFrames > 0) {
            const size_t drop = std::min(static_cast<size_t>(dropFrames), totalFrames);
            mHistory.erase(mHistory.begin(), mHistory.begin() + static_cast<std::ptrdiff_t>(drop * 2));
            mPhase -= static_cast<double>(drop);
        }
    }

private:
    static double besselI0(double x) {
        double sum = 1.0;
        double term = 1.0;
        const double halfX = x * 0.5;
        for (int k = 1; k <= 24; ++k) {
            term *= (halfX / static_cast<double>(k));
            sum += term * term;
        }
        return sum;
    }

    void buildPolyphaseTable() {
        constexpr double kPi = 3.14159265358979323846;
        constexpr double kBeta = 10.5;
        const double invI0 = 1.0 / besselI0(kBeta);

        // Band-limiting cutoff for anti-aliasing when downsampling (e.g. 96k->48k -> fc = 0.43 * Nyquist_in)
        const double ratio = static_cast<double>(mDstRate) / static_cast<double>(mSrcRate);
        const double cutoff = std::min(1.0, ratio) * 0.86;
        const double halfWidth = static_cast<double>(kHalfTaps);

        mTable.resize(static_cast<size_t>(kNumPhases + 1) * kTaps);
        for (int p = 0; p <= kNumPhases; ++p) {
            const double frac = static_cast<double>(p) / static_cast<double>(kNumPhases);
            double dcSum = 0.0;
            float* row = &mTable[static_cast<size_t>(p) * kTaps];
            for (int t = 0; t < kTaps; ++t) {
                // Sample offset relative to fractional output position (center + frac)
                const double x = static_cast<double>(t - (kHalfTaps - 1)) - frac;
                double sinc = cutoff;
                if (std::abs(x) > 1e-12) {
                    const double arg = kPi * cutoff * x;
                    sinc = std::sin(arg) / (kPi * x);
                }
                const double u = x / halfWidth;
                double win = 0.0;
                if (std::abs(u) < 1.0) {
                    win = besselI0(kBeta * std::sqrt(std::max(0.0, 1.0 - u * u))) * invI0;
                }
                const double coeff = sinc * win;
                row[t] = static_cast<float>(coeff);
                dcSum += coeff;
            }
            if (std::abs(dcSum) > 1e-12) {
                const float invDc = static_cast<float>(1.0 / dcSum);
                for (int t = 0; t < kTaps; ++t) {
                    row[t] *= invDc;
                }
            }
        }
    }

    int mSrcRate = 48000;
    int mDstRate = 48000;
    double mStep = 1.0;
    double mPhase = static_cast<double>(kHalfTaps);
    std::vector<float> mTable;
    std::vector<float> mHistory;
};

} // namespace arbiter
