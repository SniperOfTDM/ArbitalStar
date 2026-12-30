// Copyright (c) 2026 SniperOfTDM. All rights reserved.
// See LICENSE at the repository root.

#pragma once

#include <algorithm>
#include <array>
#include <cmath>
#include <cstdint>
#include <cstring>

namespace arbiter {

/**
 * Uniformly Partitioned Overlap-Save FFT Convolver for offline 8D HRTF export (Q8 Stage 1.2).
 *
 * - Block size B = 256 frames (matches SpatializerNode sub-block size)
 * - FFT size N = 512 (radix-2 iterative Cooley-Tukey, precomputed twiddle LUTs)
 * - Up to 2 partitions (2 x 256 = 512 taps max); uses 1 partition for <= 256-tap HRIRs
 * - Overlap-save layout: FDL slot p holds FFT([block[n - p - 1], block[n - p]]), so
 *   IFFT(sum_p X[n - p] * H_p)[256..511] equals exact linear convolution
 *   sum_{k=0}^{511} x[n*256 + i - k] * h[k] EVEN when kernels update every block!
 * - Zero heap allocations and zero trigonometry inside processStereoBlock().
 */
class PartitionedFftConvolver {
public:
    static constexpr int kBlockSize = 256;
    static constexpr int kFftSize = 512;
    static constexpr int kMaxPartitions = 2; // 2 * 256 = 512 taps max

    struct Complex {
        float re = 0.0f;
        float im = 0.0f;
    };

    struct KernelSpectra {
        std::array<std::array<Complex, kFftSize>, kMaxPartitions> hLL{};
        std::array<std::array<Complex, kFftSize>, kMaxPartitions> hRL{};
        std::array<std::array<Complex, kFftSize>, kMaxPartitions> hLR{};
        std::array<std::array<Complex, kFftSize>, kMaxPartitions> hRR{};
        int numPartitions = 1;
        bool valid = false;
    };

    PartitionedFftConvolver() {
        initTables();
        reset();
    }

    void reset() {
        mFdlIndex = 0;
        mPrevInL.fill(0.0f);
        mPrevInR.fill(0.0f);
        for (int p = 0; p < kMaxPartitions; ++p) {
            mFdlL[p].fill({0.0f, 0.0f});
            mFdlR[p].fill({0.0f, 0.0f});
        }
        mDefaultKernel.valid = false;
    }

    // Transforms 4 reversed HRIR arrays (matching HrirRenderWorker::HrirRenderSlot layout where
    // h[0] is at revIr[maxLen - 1], h[k] is at revIr[maxLen - 1 - k]) into frequency-domain partitions.
    void prepareReversedKernels(const float* revLL, const float* revRL,
                                const float* revLR, const float* revRR,
                                int maxLen, int taps,
                                KernelSpectra& outSpec) const {
        const int clampedTaps = std::clamp(taps, 1, kBlockSize * kMaxPartitions);
        outSpec.numPartitions = (clampedTaps <= kBlockSize) ? 1 : 2;
        loadSingleKernel(revLL, maxLen, clampedTaps, outSpec.numPartitions, outSpec.hLL);
        loadSingleKernel(revRL, maxLen, clampedTaps, outSpec.numPartitions, outSpec.hRL);
        loadSingleKernel(revLR, maxLen, clampedTaps, outSpec.numPartitions, outSpec.hLR);
        loadSingleKernel(revRR, maxLen, clampedTaps, outSpec.numPartitions, outSpec.hRR);
        outSpec.valid = true;
    }

    void setReversedKernels(const float* revLL, const float* revRL,
                            const float* revLR, const float* revRR,
                            int maxLen, int taps) {
        prepareReversedKernels(revLL, revRL, revLR, revRR, maxLen, taps, mDefaultKernel);
    }

    // Pushes a new 256-frame stereo block into the overlap-save FDL using a SINGLE
    // 512-pt complex FFT by packing z[n] = inL[n] + j * inR[n] and splitting via Hermitian symmetry.
    void pushInputBlock(const float* inL, const float* inR) {
        mFdlIndex = (mFdlIndex + 1) & (kMaxPartitions - 1);
        auto& xL = mFdlL[mFdlIndex];
        auto& xR = mFdlR[mFdlIndex];

        for (int i = 0; i < kBlockSize; ++i) {
            mPackedBuf[i] = {mPrevInL[i], mPrevInR[i]};
        }
        for (int i = 0; i < kBlockSize; ++i) {
            mPackedBuf[kBlockSize + i] = {inL[i], inR[i]};
            mPrevInL[i] = inL[i];
            mPrevInR[i] = inR[i];
        }
        fft(mPackedBuf.data(), false);

        // Unpack Hermitian-symmetric spectra:
        // X_L[k] = 0.5 * (Z[k] + conj(Z[N-k])), X_R[k] = -0.5j * (Z[k] - conj(Z[N-k]))
        xL[0] = {mPackedBuf[0].re, 0.0f};
        xR[0] = {mPackedBuf[0].im, 0.0f};
        xL[kFftSize / 2] = {mPackedBuf[kFftSize / 2].re, 0.0f};
        xR[kFftSize / 2] = {mPackedBuf[kFftSize / 2].im, 0.0f};
        for (int k = 1; k < kFftSize / 2; ++k) {
            const Complex zp = mPackedBuf[k];
            const Complex zm = mPackedBuf[kFftSize - k];
            const float lr = 0.5f * (zp.re + zm.re);
            const float li = 0.5f * (zp.im - zm.im);
            const float rr = 0.5f * (zp.im + zm.im);
            const float ri = 0.5f * (zm.re - zp.re);
            xL[k] = {lr, li};
            xL[kFftSize - k] = {lr, -li};
            xR[k] = {rr, ri};
            xR[kFftSize - k] = {rr, -ri};
        }
    }

    // Evaluates overlap-save output for the most recently pushed input block against [spec]
    // using a SINGLE 512-pt complex IFFT by packing Y[k] = Y_L[k] + j * Y_R[k]!
    void convolveWithSpectra(const KernelSpectra& spec, float* outL, float* outR) {
        if (!spec.valid) {
            std::memcpy(outL, mPrevInL.data(), kBlockSize * sizeof(float));
            std::memcpy(outR, mPrevInR.data(), kBlockSize * sizeof(float));
            return;
        }

        if (spec.numPartitions == 1) {
            const auto& curXL = mFdlL[mFdlIndex];
            const auto& curXR = mFdlR[mFdlIndex];
            const auto& hLL = spec.hLL[0];
            const auto& hRL = spec.hRL[0];
            const auto& hLR = spec.hLR[0];
            const auto& hRR = spec.hRR[0];
            for (int k = 0; k < kFftSize; ++k) {
                const float xlR = curXL[k].re, xlI = curXL[k].im;
                const float xrR = curXR[k].re, xrI = curXR[k].im;
                const float ylR = (xlR * hLL[k].re - xlI * hLL[k].im) + (xrR * hRL[k].re - xrI * hRL[k].im);
                const float ylI = (xlR * hLL[k].im + xlI * hLL[k].re) + (xrR * hRL[k].im + xrI * hRL[k].re);
                const float yrR = (xlR * hLR[k].re - xlI * hLR[k].im) + (xrR * hRR[k].re - xrI * hRR[k].im);
                const float yrI = (xlR * hLR[k].im + xlI * hLR[k].re) + (xrR * hRR[k].im + xrI * hRR[k].re);
                // Pack Y = Y_L + j * Y_R -> IFFT gives outL = Re(y), outR = Im(y)
                mPackedBuf[k].re = ylR - yrI;
                mPackedBuf[k].im = ylI + yrR;
            }
        } else {
            mPackedBuf.fill({0.0f, 0.0f});
            for (int p = 0; p < spec.numPartitions; ++p) {
                const int slot = (mFdlIndex - p + kMaxPartitions) & (kMaxPartitions - 1);
                const auto& curXL = mFdlL[slot];
                const auto& curXR = mFdlR[slot];
                const auto& hLL = spec.hLL[p];
                const auto& hRL = spec.hRL[p];
                const auto& hLR = spec.hLR[p];
                const auto& hRR = spec.hRR[p];
                for (int k = 0; k < kFftSize; ++k) {
                    const float xlR = curXL[k].re, xlI = curXL[k].im;
                    const float xrR = curXR[k].re, xrI = curXR[k].im;
                    const float ylR = (xlR * hLL[k].re - xlI * hLL[k].im) + (xrR * hRL[k].re - xrI * hRL[k].im);
                    const float ylI = (xlR * hLL[k].im + xlI * hLL[k].re) + (xrR * hRL[k].im + xrI * hRL[k].re);
                    const float yrR = (xlR * hLR[k].re - xlI * hLR[k].im) + (xrR * hRR[k].re - xrI * hRR[k].im);
                    const float yrI = (xlR * hLR[k].im + xlI * hLR[k].re) + (xrR * hRR[k].im + xrI * hRR[k].re);
                    mPackedBuf[k].re += ylR - yrI;
                    mPackedBuf[k].im += ylI + yrR;
                }
            }
        }

        fft(mPackedBuf.data(), true);

        // Overlap-save: discard first 256 (aliased) samples, keep exact linear convolution [256..511]
        for (int i = 0; i < kBlockSize; ++i) {
            outL[i] = mPackedBuf[kBlockSize + i].re;
            outR[i] = mPackedBuf[kBlockSize + i].im;
        }
    }

    // Convenience single-kernel call
    void processStereoBlock(const float* inL, const float* inR, float* outL, float* outR) {
        pushInputBlock(inL, inR);
        convolveWithSpectra(mDefaultKernel, outL, outR);
    }

    // Generic radix-2 FFT utility (power-of-two size N) usable by HPSS / tests
    static void fftRadix2(Complex* data, int n, bool inverse) {
        int j = 0;
        for (int i = 1; i < n; ++i) {
            int bit = n >> 1;
            for (; j & bit; bit >>= 1) j ^= bit;
            j ^= bit;
            if (i < j) std::swap(data[i], data[j]);
        }
        constexpr double kPi = 3.14159265358979323846;
        for (int len = 2; len <= n; len <<= 1) {
            const double ang = (inverse ? 2.0 : -2.0) * kPi / static_cast<double>(len);
            const float wlenRe = static_cast<float>(std::cos(ang));
            const float wlenIm = static_cast<float>(std::sin(ang));
            const int half = len >> 1;
            for (int i = 0; i < n; i += len) {
                float wRe = 1.0f, wIm = 0.0f;
                for (int k = 0; k < half; ++k) {
                    const Complex u = data[i + k];
                    const Complex v = data[i + k + half];
                    const float vr = v.re * wRe - v.im * wIm;
                    const float vi = v.re * wIm + v.im * wRe;
                    data[i + k] = {u.re + vr, u.im + vi};
                    data[i + k + half] = {u.re - vr, u.im - vi};
                    const float nextRe = wRe * wlenRe - wIm * wlenIm;
                    wIm = wRe * wlenIm + wIm * wlenRe;
                    wRe = nextRe;
                }
            }
        }
        if (inverse) {
            const float invN = 1.0f / static_cast<float>(n);
            for (int i = 0; i < n; ++i) {
                data[i].re *= invN;
                data[i].im *= invN;
            }
        }
    }

private:
    void initTables() {
        constexpr int kBits = 9; // log2(512)
        for (int i = 0; i < kFftSize; ++i) {
            int rev = 0;
            int x = i;
            for (int b = 0; b < kBits; ++b) {
                rev = (rev << 1) | (x & 1);
                x >>= 1;
            }
            mBitRev[i] = rev;
        }
        constexpr double kPi = 3.14159265358979323846;
        // Contiguous per-stage twiddle table (eliminates strided indexing in inner loop)
        int offset = 0;
        for (int len = 8; len <= kFftSize; len <<= 1) {
            const int half = len >> 1;
            for (int k = 0; k < half; ++k) {
                const double ang = -2.0 * kPi * static_cast<double>(k) / static_cast<double>(len);
                mStageTwFwd[offset + k] = {static_cast<float>(std::cos(ang)), static_cast<float>(std::sin(ang))};
                mStageTwInv[offset + k] = {mStageTwFwd[offset + k].re, -mStageTwFwd[offset + k].im};
            }
            offset += half;
        }
    }

    void fft(Complex* __restrict data, bool inverse) const {
        for (int i = 0; i < kFftSize; ++i) {
            const int r = mBitRev[i];
            if (i < r) std::swap(data[i], data[r]);
        }
        // Unrolled stage 1 (len = 2) and stage 2 (len = 4): zero multiplies!
        const float jSign = inverse ? 1.0f : -1.0f;
        for (int i = 0; i < kFftSize; i += 4) {
            const float a0r = data[i].re + data[i + 1].re;
            const float a0i = data[i].im + data[i + 1].im;
            const float a1r = data[i].re - data[i + 1].re;
            const float a1i = data[i].im - data[i + 1].im;
            const float b0r = data[i + 2].re + data[i + 3].re;
            const float b0i = data[i + 2].im + data[i + 3].im;
            const float b1r = data[i + 2].re - data[i + 3].re;
            const float b1i = data[i + 2].im - data[i + 3].im;
            // b1 * (0, jSign) = (-jSign * b1i, jSign * b1r)
            const float jb1r = -jSign * b1i;
            const float jb1i =  jSign * b1r;
            data[i]     = {a0r + b0r, a0i + b0i};
            data[i + 2] = {a0r - b0r, a0i - b0i};
            data[i + 1] = {a1r + jb1r, a1i + jb1i};
            data[i + 3] = {a1r - jb1r, a1i - jb1i};
        }
        // Stages len = 8 .. 512 with contiguous twiddle reads
        const Complex* __restrict twBase = inverse ? mStageTwInv.data() : mStageTwFwd.data();
        int offset = 0;
        for (int len = 8; len <= kFftSize; len <<= 1) {
            const int half = len >> 1;
            const Complex* __restrict tw = twBase + offset;
            for (int i = 0; i < kFftSize; i += len) {
                for (int k = 0; k < half; ++k) {
                    const float wr = tw[k].re;
                    const float wi = tw[k].im;
                    const float ur = data[i + k].re;
                    const float ui = data[i + k].im;
                    const float vr0 = data[i + k + half].re;
                    const float vi0 = data[i + k + half].im;
                    const float vr = vr0 * wr - vi0 * wi;
                    const float vi = vr0 * wi + vi0 * wr;
                    data[i + k].re = ur + vr;
                    data[i + k].im = ui + vi;
                    data[i + k + half].re = ur - vr;
                    data[i + k + half].im = ui - vi;
                }
            }
            offset += half;
        }
        if (inverse) {
            constexpr float kInvN = 1.0f / static_cast<float>(kFftSize);
            for (int i = 0; i < kFftSize; ++i) {
                data[i].re *= kInvN;
                data[i].im *= kInvN;
            }
        }
    }

    void loadSingleKernel(const float* revIr, int maxLen, int taps, int numPartitions,
                          std::array<std::array<Complex, kFftSize>, kMaxPartitions>& outParts) const {
        for (int p = 0; p < numPartitions; ++p) {
            auto& buf = outParts[p];
            buf.fill({0.0f, 0.0f});
            const int base = p * kBlockSize;
            const int count = std::min(kBlockSize, std::max(0, taps - base));
            for (int i = 0; i < count; ++i) {
                const int revIdx = maxLen - 1 - (base + i);
                if (revIdx >= 0 && revIdx < maxLen) {
                    buf[i].re = revIr[revIdx];
                }
            }
            fft(buf.data(), false);
        }
    }

    std::array<int, kFftSize> mBitRev{};
    std::array<Complex, kFftSize> mStageTwFwd{};
    std::array<Complex, kFftSize> mStageTwInv{};

    KernelSpectra mDefaultKernel{};
    std::array<float, kBlockSize> mPrevInL{};
    std::array<float, kBlockSize> mPrevInR{};
    std::array<std::array<Complex, kFftSize>, kMaxPartitions> mFdlL{};
    std::array<std::array<Complex, kFftSize>, kMaxPartitions> mFdlR{};
    std::array<Complex, kFftSize> mPackedBuf{};

    int mFdlIndex = 0;
};

} // namespace arbiter
