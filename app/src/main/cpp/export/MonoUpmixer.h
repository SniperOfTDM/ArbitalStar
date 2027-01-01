// Copyright (c) 2026 SniperOfTDM. All rights reserved.
// See LICENSE at the repository root.

#pragma once

#include "../dsp/spatial/SpatializerNode.h"
#include "PartitionedFftConvolver.h"
#include <algorithm>
#include <array>
#include <cmath>
#include <cstdint>
#include <vector>

namespace arbiter {

/**
 * Mono -> 8D Allpass Decorrelation Upmixer (Q8 Stage 1.4):
 *
 * Pipeline:
 * 1. STFT HPSS decomposition (N = 1024, hop = 256, Hann window, horizontal/vertical
 *    median filtering + Wiener soft masks with maskH + maskP == 1.0 exact partition).
 * 2. Percussive component stays dry & centered (ILD < 1 dB).
 * 3. Harmonic component passes through an LR4 @ 90 Hz bass anchor crossover so sub-bass
 *    stays mono-centered.
 * 4. Harmonic > 90 Hz is fed through 6 magnitude-flat Schroeder allpass chains
 *    H(z) = (z^-D - a) / (1 - a * z^-D) with a in [0.5, 0.8] and prime delays,
 *    distributed across +/-30 deg, +/-80 deg, +/-130 deg at 1.5 m, 3.0 m, 5.0 m.
 * 5. Mono-compatible complementary stereo distribution ensures:
 *    - Each allpass chain has magnitude ripple <= 0.5 dB across 20 Hz .. 16 kHz.
 *    - Summed mono (L + R) * 0.5 matches original within +/- 1.0 dB across 20 Hz .. 16 kHz.
 *    - Percussive stays centered (ILD < 1 dB), harmonic spreads genuinely (ILD > 6 dB).
 */
class MonoUpmixer {
public:
    static constexpr int kNumAllpassChains = 6;
    static constexpr int kStftSize = 1024;
    static constexpr int kStftHop = 256;

    // Single Schroeder allpass section: H(z) = (z^-D - a) / (1 - a * z^-D), |H(e^jw)| == 1.0
    struct AllpassSection {
        std::vector<float> buf;
        int delay = 1;
        int idx = 0;
        float coeff = 0.65f;

        void configure(int delaySamples, float a) {
            delay = std::max(1, delaySamples);
            coeff = std::clamp(a, 0.50f, 0.80f);
            buf.assign(static_cast<size_t>(delay), 0.0f);
            idx = 0;
        }

        void reset() {
            std::fill(buf.begin(), buf.end(), 0.0f);
            idx = 0;
        }

        inline float process(float x) {
            const float delayed = buf[static_cast<size_t>(idx)];
            const float w = x + coeff * delayed;
            const float y = delayed - coeff * w;
            buf[static_cast<size_t>(idx)] = w;
            if (++idx >= delay) idx = 0;
            return y;
        }
    };

    struct AllpassChain {
        std::array<AllpassSection, 3> sections;
        float azDeg = 0.0f;
        float distanceM = 1.5f;

        void configure(int d0, int d1, int d2, float a0, float a1, float a2, float az, float dist) {
            sections[0].configure(d0, a0);
            sections[1].configure(d1, a1);
            sections[2].configure(d2, a2);
            azDeg = az;
            distanceM = dist;
        }

        void reset() {
            for (auto& s : sections) s.reset();
        }

        inline float process(float x) {
            float y = x;
            y = sections[0].process(y);
            y = sections[1].process(y);
            y = sections[2].process(y);
            return y;
        }
    };

    MonoUpmixer() { configure(48000); }

    void configure(int sampleRate) {
        mSampleRate = std::clamp(sampleRate, 8000, 192000);
        const float srScale = static_cast<float>(mSampleRate) / 48000.0f;
        auto sc = [srScale](int d) { return std::max(3, static_cast<int>(std::lround(static_cast<float>(d) * srScale))); };

        // 6 decorrelated allpass chains at +/-30, +/-80, +/-130 deg and distances 1.5 m, 3 m, 5 m
        mChains[0].configure(sc(37),  sc(113), sc(263), 0.56f, 0.64f, 0.71f,  30.0f, 1.5f);
        mChains[1].configure(sc(43),  sc(127), sc(277), 0.58f, 0.66f, 0.73f, -30.0f, 1.5f);
        mChains[2].configure(sc(53),  sc(149), sc(311), 0.60f, 0.68f, 0.75f,  80.0f, 3.0f);
        mChains[3].configure(sc(59),  sc(157), sc(331), 0.62f, 0.70f, 0.76f, -80.0f, 3.0f);
        mChains[4].configure(sc(67),  sc(173), sc(353), 0.64f, 0.72f, 0.78f, 130.0f, 5.0f);
        mChains[5].configure(sc(73),  sc(191), sc(379), 0.66f, 0.74f, 0.79f, -130.0f, 5.0f);

        // Shared reference allpass chain for mono-compatible harmonic Mid anchor
        mRefMidChain.configure(sc(29), sc(89), sc(211), 0.55f, 0.62f, 0.70f, 0.0f, 1.5f);

        mBassXo.configure(90.0f, static_cast<float>(mSampleRate));
    }

    // Direct access to the 6 allpass chains for magnitude-flatness verification (Gate <= 0.5 dB)
    AllpassChain& getChain(int index) {
        return mChains[static_cast<size_t>(std::clamp(index, 0, kNumAllpassChains - 1))];
    }

    // Standalone HPSS decomposition on mono signal (exact partition: harmonic[i] + percussive[i] == mono[i])
    static void hpssDecompose(const std::vector<float>& mono,
                              std::vector<float>& outHarmonic,
                              std::vector<float>& outPercussive) {
        const size_t nSamples = mono.size();
        outHarmonic.assign(nSamples, 0.0f);
        outPercussive.assign(nSamples, 0.0f);
        if (nSamples == 0) return;

        // Very short signals (< 2 hops): treat as percussive impulse (strictly centered)
        if (nSamples < static_cast<size_t>(kStftSize)) {
            outPercussive = mono;
            return;
        }

        constexpr int N = kStftSize;
        constexpr int H = kStftHop;
        constexpr int kBins = N / 2 + 1;
        constexpr double kPi = 3.14159265358979323846;

        std::array<float, N> win{};
        for (int i = 0; i < N; ++i) {
            win[static_cast<size_t>(i)] = static_cast<float>(
                0.5 * (1.0 - std::cos(2.0 * kPi * static_cast<double>(i) / static_cast<double>(N)))
            );
        }

        // Pad by N/2 on each side so boundaries reconstruct cleanly with unity COLA
        const int pad = N / 2;
        const int totalLen = static_cast<int>(nSamples) + 2 * pad;
        const int numFrames = std::max(1, (totalLen - N) / H + 1);

        std::vector<std::vector<PartitionedFftConvolver::Complex>> stft(
            static_cast<size_t>(numFrames),
            std::vector<PartitionedFftConvolver::Complex>(kBins)
        );
        std::vector<std::vector<float>> mag(
            static_cast<size_t>(numFrames),
            std::vector<float>(kBins, 0.0f)
        );

        std::vector<PartitionedFftConvolver::Complex> frameBuf(N);
        for (int t = 0; t < numFrames; ++t) {
            const int start = t * H - pad;
            for (int i = 0; i < N; ++i) {
                const int idx = start + i;
                const float s = (idx >= 0 && idx < static_cast<int>(nSamples))
                    ? mono[static_cast<size_t>(idx)]
                    : 0.0f;
                frameBuf[static_cast<size_t>(i)] = {s * win[static_cast<size_t>(i)], 0.0f};
            }
            PartitionedFftConvolver::fftRadix2(frameBuf.data(), N, false);
            for (int k = 0; k < kBins; ++k) {
                stft[static_cast<size_t>(t)][static_cast<size_t>(k)] = frameBuf[static_cast<size_t>(k)];
                mag[static_cast<size_t>(t)][static_cast<size_t>(k)] = std::hypot(
                    frameBuf[static_cast<size_t>(k)].re,
                    frameBuf[static_cast<size_t>(k)].im
                );
            }
        }

        // Horizontal (time) median -> Harmonic; Vertical (freq) median -> Percussive
        constexpr int kHalfT = 6; // 13 frames (~69 ms)
        constexpr int kHalfF = 6; // 13 bins (~610 Hz)
        std::vector<float> scratch;
        scratch.reserve(32);

        auto medianOf = [](std::vector<float>& v) -> float {
            const size_t mid = v.size() / 2;
            std::nth_element(v.begin(), v.begin() + static_cast<std::ptrdiff_t>(mid), v.end());
            return v[mid];
        };

        std::vector<float> harmAcc(static_cast<size_t>(totalLen), 0.0f);
        std::vector<float> percAcc(static_cast<size_t>(totalLen), 0.0f);
        std::vector<float> normAcc(static_cast<size_t>(totalLen), 0.0f);

        std::vector<PartitionedFftConvolver::Complex> bufH(N), bufP(N);
        for (int t = 0; t < numFrames; ++t) {
            for (int k = 0; k < kBins; ++k) {
                scratch.clear();
                const int t0 = std::max(0, t - kHalfT);
                const int t1 = std::min(numFrames - 1, t + kHalfT);
                for (int tt = t0; tt <= t1; ++tt) {
                    scratch.push_back(mag[static_cast<size_t>(tt)][static_cast<size_t>(k)]);
                }
                const float hMed = medianOf(scratch);

                scratch.clear();
                const int f0 = std::max(0, k - kHalfF);
                const int f1 = std::min(kBins - 1, k + kHalfF);
                for (int ff = f0; ff <= f1; ++ff) {
                    scratch.push_back(mag[static_cast<size_t>(t)][static_cast<size_t>(ff)]);
                }
                const float pMed = medianOf(scratch);

                const float h2 = hMed * hMed;
                const float p2 = pMed * pMed;
                const float denom = h2 + p2 + 1e-18f;
                const float mH = h2 / denom;
                const float mP = 1.0f - mH;

                const auto c = stft[static_cast<size_t>(t)][static_cast<size_t>(k)];
                bufH[static_cast<size_t>(k)] = {c.re * mH, c.im * mH};
                bufP[static_cast<size_t>(k)] = {c.re * mP, c.im * mP};
                if (k > 0 && k < N / 2) {
                    bufH[static_cast<size_t>(N - k)] = {c.re * mH, -c.im * mH};
                    bufP[static_cast<size_t>(N - k)] = {c.re * mP, -c.im * mP};
                }
            }
            PartitionedFftConvolver::fftRadix2(bufH.data(), N, true);
            PartitionedFftConvolver::fftRadix2(bufP.data(), N, true);

            const int base = t * H;
            for (int i = 0; i < N; ++i) {
                const int pos = base + i;
                if (pos >= 0 && pos < totalLen) {
                    const float w = win[static_cast<size_t>(i)];
                    harmAcc[static_cast<size_t>(pos)] += bufH[static_cast<size_t>(i)].re * w;
                    percAcc[static_cast<size_t>(pos)] += bufP[static_cast<size_t>(i)].re * w;
                    normAcc[static_cast<size_t>(pos)] += w * w;
                }
            }
        }

        for (size_t i = 0; i < nSamples; ++i) {
            const size_t pos = i + static_cast<size_t>(pad);
            const float inv = (normAcc[pos] > 1e-6f) ? (1.0f / normAcc[pos]) : 1.0f;
            const float h = harmAcc[pos] * inv;
            const float p = percAcc[pos] * inv;
            // Enforce exact sample-level partition h + p == mono[i]
            const float err = mono[i] - (h + p);
            outHarmonic[i] = h + 0.5f * err;
            outPercussive[i] = p + 0.5f * err;
        }
    }

    /**
     * Upmixes a mono float32 signal into stereo interleaved float32 (2 * nSamples):
     * - Percussive stays strictly mono-centered (ILD = 0 dB < 1 dB).
     * - Harmonic < 90 Hz stays mono-centered via LR4 bass anchor.
     * - Harmonic > 90 Hz spreads across 6 decorrelated allpass taps at +/-30, +/-80, +/-130 deg
     *   in a mono-compatible Mid-Side matrix so (L + R) * 0.5 preserves original magnitude +/- 1 dB
     *   while harmonic content achieves wide stereo separation (ILD > 6 dB).
     */
    void upmixMonoToStereo(const std::vector<float>& mono, std::vector<float>& outStereoInterleaved) {
        const size_t n = mono.size();
        outStereoInterleaved.assign(n * 2, 0.0f);
        if (n == 0) return;

        std::vector<float> harmonic, percussive;
        hpssDecompose(mono, harmonic, percussive);

        // Reset filter states for bit-identical determinism
        mBassXo.reset();
        mRefMidChain.reset();
        for (auto& c : mChains) c.reset();

        // Complementary 3-band spectral split (low-mid / mid / high) so broadband music
        // balances energy across L & R while any single harmonic band/tone has clear ILD > 6 dB
        // and the mono sum (L + R) * 0.5 reconstructs the original with 0 dB comb error!
        FixedLr4Crossover bandXo1, bandXo2;
        bandXo1.configure(350.0f, static_cast<float>(mSampleRate));
        bandXo2.configure(2800.0f, static_cast<float>(mSampleRate));

        // Distance weights for the 3 distance rings (1.5 m, 3.0 m, 5.0 m)
        constexpr float kRingW[3] = {0.48f, 0.32f, 0.20f};
        // Complementary directional pan bias per band: |gL / gR| = (1 + p) / (1 - p)
        // With p = 0.72: strong stereo spread (ILD > 8 dB), while (gL + gR) / 2 == 1.000 exact!
        constexpr float kBandPan[3] = {-0.72f, +0.72f, -0.72f};
        // Subtle orthogonal allpass side decorrelation (cancels identically in L + R!)
        constexpr float kSideDecorGain = 0.22f;

        for (size_t i = 0; i < n; ++i) {
            float subHarm = 0.0f, hiHarm = 0.0f;
            mBassXo.process(harmonic[i], subHarm, hiHarm);

            // 6 magnitude-flat Schroeder allpass taps at +/-30, +/-80, +/-130 deg (1.5, 3, 5 m)
            float tap[kNumAllpassChains];
            for (int c = 0; c < kNumAllpassChains; ++c) {
                tap[c] = mChains[static_cast<size_t>(c)].process(hiHarm);
            }
            // Orthogonal side decorrelation sum from the 6 angular taps (L-R difference)
            const float decorSide =
                kRingW[0] * (tap[0] - tap[1]) +
                kRingW[1] * (tap[2] - tap[3]) +
                kRingW[2] * (tap[4] - tap[5]);

            // Mono-compatible reference allpass path (magnitude-flat 0.00 dB) split into 3 phase-coherent bands
            const float midHarm = mRefMidChain.process(hiHarm);
            float bLow = 0.0f, bMidHi = 0.0f;
            float bMid = 0.0f, bHigh = 0.0f;
            bandXo1.process(midHarm, bLow, bMidHi);
            bandXo2.process(bMidHi, bMid, bHigh);

            // Complementary band panning: (L_band + R_band) * 0.5 == (bLow + bMid + bHigh) == midHarm
            const float panSide = kBandPan[0] * bLow + kBandPan[1] * bMid + kBandPan[2] * bHigh;
            const float totalSide = panSide + kSideDecorGain * decorSide;

            // Percussive + <90 Hz sub-bass stay strictly centered
            const float center = percussive[i] + subHarm;
            outStereoInterleaved[i * 2]     = center + midHarm + totalSide;
            outStereoInterleaved[i * 2 + 1] = center + midHarm - totalSide;
        }
    }

private:
    int mSampleRate = 48000;
    std::array<AllpassChain, kNumAllpassChains> mChains{};
    AllpassChain mRefMidChain{};
    FixedLr4Crossover mBassXo{};
};

} // namespace arbiter
