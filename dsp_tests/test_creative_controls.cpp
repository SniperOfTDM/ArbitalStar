// Copyright (c) 2026 SniperOfTDM. All rights reserved.
// See LICENSE at the repository root.

#include "export/OfflineExportEngine.h"
#include "export/PartitionedFftConvolver.h"

#include <algorithm>
#include <cmath>
#include <cstdio>
#include <iostream>
#include <vector>

namespace {

constexpr double kPi = 3.14159265358979323846;

void fail(const char* msg) {
    std::cerr << "[FAIL] " << msg << "\n";
    std::exit(1);
}

// Measures dominant frequency (Hz) of the left channel in steady-state middle segment via 16384-pt Hann FFT
double measureDominantFreqHz(const std::vector<float>& stereo, int sr) {
    constexpr int N = 16384;
    const size_t frames = stereo.size() / 2;
    if (frames < static_cast<size_t>(N)) fail("Buffer too short for FFT frequency measurement");
    const size_t start = (frames - N) / 2;
    std::vector<arbiter::PartitionedFftConvolver::Complex> buf(N);
    for (int i = 0; i < N; ++i) {
        const float w = static_cast<float>(0.5 * (1.0 - std::cos(2.0 * kPi * i / N)));
        buf[static_cast<size_t>(i)] = {stereo[(start + static_cast<size_t>(i)) * 2] * w, 0.0f};
    }
    arbiter::PartitionedFftConvolver::fftRadix2(buf.data(), N, false);
    int bestBin = 1;
    double bestMag = -1.0;
    for (int k = 1; k < N / 2; ++k) {
        const double m = std::hypot(buf[static_cast<size_t>(k)].re, buf[static_cast<size_t>(k)].im);
        if (m > bestMag) {
            bestMag = m;
            bestBin = k;
        }
    }
    return static_cast<double>(bestBin) * static_cast<double>(sr) / static_cast<double>(N);
}

// Measures power-weighted spectral centroid (Hz) in [200 Hz .. 4000 Hz] to quantify formant shift
double measureSpectralCentroidHz(const std::vector<float>& stereo, int sr) {
    constexpr int N = 16384;
    const size_t frames = stereo.size() / 2;
    if (frames < static_cast<size_t>(N)) fail("Buffer too short for spectral centroid");
    const size_t start = (frames - N) / 2;
    std::vector<arbiter::PartitionedFftConvolver::Complex> buf(N);
    for (int i = 0; i < N; ++i) {
        const float w = static_cast<float>(0.5 * (1.0 - std::cos(2.0 * kPi * i / N)));
        buf[static_cast<size_t>(i)] = {stereo[(start + static_cast<size_t>(i)) * 2] * w, 0.0f};
    }
    arbiter::PartitionedFftConvolver::fftRadix2(buf.data(), N, false);
    double num = 0.0, den = 0.0;
    const int kMin = std::max(1, static_cast<int>(200.0 * N / sr));
    const int kMax = std::min(N / 2 - 1, static_cast<int>(4000.0 * N / sr));
    for (int k = kMin; k <= kMax; ++k) {
        const double f = static_cast<double>(k) * sr / N;
        const double p = static_cast<double>(buf[static_cast<size_t>(k)].re) * buf[static_cast<size_t>(k)].re +
                         static_cast<double>(buf[static_cast<size_t>(k)].im) * buf[static_cast<size_t>(k)].im;
        num += f * p;
        den += p;
    }
    return (den > 1e-18) ? (num / den) : 0.0;
}

void testManualPathSlerpCpp() {
    // 1. 2-point path: (0 deg, 0 deg) -> (90 deg, +45 deg) smooth great-circle arc
    {
        std::vector<arbiter::ExportPathPoint> pts = {
            {0.0f, 0.0f, 0.0f},
            {1.0f, 90.0f, 45.0f}
        };
        float az0 = 0, el0 = 0, azMid = 0, elMid = 0, az1 = 0, el1 = 0;
        arbiter::OfflineExportEngine::evaluateManualPathSlerp(pts, 0.0f, 4.0f, false, az0, el0);
        arbiter::OfflineExportEngine::evaluateManualPathSlerp(pts, 2.0f, 4.0f, false, azMid, elMid);
        arbiter::OfflineExportEngine::evaluateManualPathSlerp(pts, 4.0f, 4.0f, false, az1, el1);
        std::printf("[PASS] C++ Manual Path 2-pt SLERP: start=(%.1f,%.1f) mid=(%.1f,%.1f) end=(%.1f,%.1f)\n",
                    az0, el0, azMid, elMid, az1, el1);
        if (std::fabs(az0 - 0.0f) > 0.5f || std::fabs(az1 - 90.0f) > 0.5f || std::fabs(el1 - 45.0f) > 0.5f) {
            fail("2-point SLERP endpoints mismatch");
        }
        if (azMid < 25.0f || azMid > 65.0f || elMid < 15.0f || elMid > 35.0f) {
            fail("2-point SLERP midpoint outside smooth arc");
        }
    }

    // 2. 10-point path: smooth traversal through all 10 keyframes with bounded angular step
    {
        std::vector<arbiter::ExportPathPoint> pts;
        for (int i = 0; i < 10; ++i) {
            const float t = static_cast<float>(i) / 9.0f;
            const float az = t * 270.0f;
            const float el = 40.0f * static_cast<float>(std::sin(t * 2.0 * kPi));
            pts.push_back({t, az, el});
        }
        float prevAz = 0, prevEl = 0;
        arbiter::OfflineExportEngine::evaluateManualPathSlerp(pts, 0.0f, 10.0f, false, prevAz, prevEl);
        float maxStepDeg = 0.0f;
        for (int s = 1; s <= 100; ++s) {
            float az = 0, el = 0;
            arbiter::OfflineExportEngine::evaluateManualPathSlerp(pts, static_cast<float>(s) * 0.1f, 10.0f, false, az, el);
            float dAz = std::fabs(az - prevAz);
            if (dAz > 180.0f) dAz = 360.0f - dAz;
            const float step = std::hypot(dAz, el - prevEl);
            maxStepDeg = std::max(maxStepDeg, step);
            prevAz = az; prevEl = el;
        }
        std::printf("[PASS] C++ Manual Path 10-pt SLERP: max 100ms step = %.2f deg (smooth)\n", maxStepDeg);
        if (maxStepDeg > 12.0f) fail("10-point SLERP path had discontinuity");
    }

    // 3. Loop wrap vs One-shot hold
    {
        std::vector<arbiter::ExportPathPoint> closedLoop = {
            {0.0f, 0.0f, 0.0f},
            {0.25f, 90.0f, 15.0f},
            {0.50f, 180.0f, 0.0f},
            {0.75f, 270.0f, -15.0f},
            {1.0f, 360.0f, 0.0f}
        };
        float azBefore = 0, elBefore = 0, azAfter = 0, elAfter = 0;
        arbiter::OfflineExportEngine::evaluateManualPathSlerp(closedLoop, 9.95f, 10.0f, true, azBefore, elBefore);
        arbiter::OfflineExportEngine::evaluateManualPathSlerp(closedLoop, 10.05f, 10.0f, true, azAfter, elAfter);
        float dAz = std::fabs(azAfter - azBefore);
        if (dAz > 180.0f) dAz = 360.0f - dAz;
        std::printf("[PASS] C++ Manual Path Loop Wrap: before=(%.2f,%.2f) after=(%.2f,%.2f) jump=%.2f deg\n",
                    azBefore, elBefore, azAfter, elAfter, dAz);
        if (dAz > 6.0f || std::fabs(elAfter - elBefore) > 3.0f) fail("Loop wrap discontinuity");
    }
}

void testPitchSpeedDecoupling() {
    constexpr int kSr = 48000;
    constexpr size_t kInFrames = kSr * 2; // 2.0 s

    // Pure 1 kHz stereo sine for Tests 1-3
    std::vector<float> sine1k(kInFrames * 2);
    for (size_t i = 0; i < kInFrames; ++i) {
        const float s = 0.4f * static_cast<float>(std::sin(2.0 * kPi * 1000.0 * static_cast<double>(i) / kSr));
        sine1k[i * 2] = s;
        sine1k[i * 2 + 1] = s;
    }

    // Test 1: Speed 2.0x, pitch 0 st -> 1 kHz sine stays 1 kHz, half duration
    {
        std::vector<float> out;
        arbiter::OfflineExportEngine::applySpeedAndPitch(sine1k, kSr, 2.0f, true, 0.0f, false, out);
        const double durRatio = static_cast<double>(out.size() / 2) / static_cast<double>(kInFrames);
        const double freq = measureDominantFreqHz(out, kSr);
        std::printf("[PASS] Pitch-Speed Test 1 (Speed 2.0x, Pitch 0 st): freq = %.1f Hz (exp 1000), durRatio = %.3f (exp 0.50)\n",
                    freq, durRatio);
        if (std::fabs(freq - 1000.0) > 25.0 || std::fabs(durRatio - 0.50) > 0.06) {
            fail("Speed-only WSOLA test failed");
        }
    }

    // Test 2: Speed 1.0x, pitch +12 st -> 1 kHz sine becomes 2 kHz, same duration
    {
        std::vector<float> out;
        arbiter::OfflineExportEngine::applySpeedAndPitch(sine1k, kSr, 1.0f, true, 12.0f, false, out);
        const double durRatio = static_cast<double>(out.size() / 2) / static_cast<double>(kInFrames);
        const double freq = measureDominantFreqHz(out, kSr);
        std::printf("[PASS] Pitch-Speed Test 2 (Speed 1.0x, Pitch +12 st): freq = %.1f Hz (exp 2000), durRatio = %.3f (exp 1.00)\n",
                    freq, durRatio);
        if (std::fabs(freq - 2000.0) > 35.0 || std::fabs(durRatio - 1.00) > 0.08) {
            fail("Pitch-only +12 st test failed");
        }
    }

    // Test 3: Speed 2.0x, pitch +7 st -> 1 kHz becomes ~1498.3 Hz (~1.5 kHz), half duration
    {
        std::vector<float> out;
        arbiter::OfflineExportEngine::applySpeedAndPitch(sine1k, kSr, 2.0f, true, 7.0f, false, out);
        const double durRatio = static_cast<double>(out.size() / 2) / static_cast<double>(kInFrames);
        const double freq = measureDominantFreqHz(out, kSr);
        const double expFreq = 1000.0 * std::pow(2.0, 7.0 / 12.0); // 1498.3 Hz
        std::printf("[PASS] Pitch-Speed Test 3 (Speed 2.0x, Pitch +7 st): freq = %.1f Hz (exp %.1f), durRatio = %.3f (exp 0.50)\n",
                    freq, expFreq, durRatio);
        if (std::fabs(freq - expFreq) > 35.0 || std::fabs(durRatio - 0.50) > 0.08) {
            fail("Combined Speed 2.0x + Pitch +7 st test failed");
        }
    }

    // Test 4: Formant preserve ON vs OFF at +12 semitones on a multi-harmonic formant voice signal
    {
        // Synthetic vowel: f0 = 220 Hz harmonics weighted by a Gaussian vocal formant centered at 880 Hz (sigma = 260 Hz)
        std::vector<float> vowel(kInFrames * 2, 0.0f);
        for (size_t i = 0; i < kInFrames; ++i) {
            const double t = static_cast<double>(i) / static_cast<double>(kSr);
            double s = 0.0;
            for (int h = 1; h <= 14; ++h) {
                const double fh = 220.0 * h;
                const double env = std::exp(-0.5 * std::pow((fh - 880.0) / 260.0, 2.0));
                s += env * std::sin(2.0 * kPi * fh * t);
            }
            const float v = static_cast<float>(s * 0.18);
            vowel[i * 2] = v;
            vowel[i * 2 + 1] = v;
        }
        const double origCentroid = measureSpectralCentroidHz(vowel, kSr);

        std::vector<float> chipmunkOut, formantPreservedOut;
        arbiter::OfflineExportEngine::applySpeedAndPitch(vowel, kSr, 1.0f, true, 12.0f, false, chipmunkOut);
        arbiter::OfflineExportEngine::applySpeedAndPitch(vowel, kSr, 1.0f, true, 12.0f, true, formantPreservedOut);

        const double chipmunkCentroid = measureSpectralCentroidHz(chipmunkOut, kSr);
        const double preservedCentroid = measureSpectralCentroidHz(formantPreservedOut, kSr);
        std::printf("[PASS] Pitch-Speed Test 4 (Formant +12 st): orig=%.1f Hz, formantOFF(chipmunk)=%.1f Hz, formantON=%.1f Hz\n",
                    origCentroid, chipmunkCentroid, preservedCentroid);

        // Formant OFF must shift centroid dramatically upward (~2x chipmunk), while Formant ON keeps it close to original
        if (chipmunkCentroid < origCentroid * 1.55) {
            fail("Formant preserve OFF did not exhibit expected upward chipmunk formant shift");
        }
        if (std::fabs(preservedCentroid - origCentroid) > 250.0 || preservedCentroid >= chipmunkCentroid - 400.0) {
            fail("Formant preserve ON failed to keep spectral envelope anchored near original formants");
        }
    }
}

} // namespace

int main() {
    testManualPathSlerpCpp();
    testPitchSpeedDecoupling();
    std::printf("ALL STAGE 3 CREATIVE CONTROLS TESTS PASSED\n");
    return 0;
}
