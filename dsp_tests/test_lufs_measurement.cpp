#include "dsp/dynamics/NormalizerNode.h"

#include <cmath>
#include <iomanip>
#include <iostream>
#include <vector>

namespace {
constexpr double kPi = 3.14159265358979323846;
}

int main() {
    constexpr int kSr = 48000;

    // 1. ITU-R BS.1770-4 calibration check:
    //    Mono 1 kHz sine at -20.0 dBFS RMS (amp = 0.1 * sqrt(2)) -> L_K = -20.0 LUFS (+/- 0.5)
    //    Stereo dual-mono 1 kHz sine at -23.01 dBFS RMS per channel (combined RMS -20.0 dBFS) -> L_K = -20.0 LUFS (+/- 0.5)
    {
        arbiter::NormalizerNode meter;
        meter.configure(kSr, 1);
        meter.setEnabled(false); // Metering only (bypass gain change)

        constexpr int kSec = 4;
        std::vector<float> mono(kSr * kSec);
        const double amp = std::pow(10.0, -20.0 / 20.0) * std::sqrt(2.0);
        for (int i = 0; i < kSr * kSec; ++i) {
            mono[static_cast<size_t>(i)] = static_cast<float>(amp * std::sin(2.0 * kPi * 1000.0 * i / kSr));
        }
        meter.process(mono.data(), kSr * kSec, 1);
        auto t = meter.getLoudnessTelemetry();
        const double expectedTpDb = 20.0 * std::log10(amp); // -16.99 dBTP

        std::cout << std::fixed << std::setprecision(3)
                  << "test_lufs_measurement (mono -20 dBFS RMS 1 kHz): intLUFS=" << t.integratedLufs
                  << " (expected -20.0 +/- 0.5), momLUFS=" << t.momentaryLufs
                  << ", shortLUFS=" << t.shortTermLufs
                  << ", truePeak=" << t.truePeakDbtp << " dBTP (expected " << expectedTpDb << ")\n";

        if (std::abs(t.integratedLufs - (-20.0f)) > 0.5f ||
            std::abs(t.momentaryLufs - (-20.0f)) > 0.5f ||
            std::abs(t.truePeakDbtp - static_cast<float>(expectedTpDb)) > 0.3f) {
            std::cerr << "[FAIL] BS.1770-4 mono LUFS/TP measurement out of tolerance!\n";
            return 1;
        }
    }

    // 2. Stereo dual-channel power sum + dynamic LRA verification:
    //    4 s quiet (-26 LUFS) + 4 s loud (-14 LUFS) -> LRA should measure ~12 LU (> 6 LU)
    {
        arbiter::NormalizerNode meter;
        meter.configure(kSr, 2);
        meter.setEnabled(false);

        auto feedStereo = [&](double targetLufs, int seconds) {
            // Stereo dual-mono: L = -0.691 + 10*log10(2 * rms_k^2); at 1 kHz, |H_K|^2 = +0.691 dB, so
            // total stereo RMS = 10^(targetLufs/20) -> each channel amp = 10^(targetLufs/20)
            const double amp = std::pow(10.0, targetLufs / 20.0);
            std::vector<float> buf(static_cast<size_t>(kSr * seconds) * 2);
            for (int i = 0; i < kSr * seconds; ++i) {
                float s = static_cast<float>(amp * std::sin(2.0 * kPi * 1000.0 * i / kSr));
                buf[static_cast<size_t>(i) * 2] = s;
                buf[static_cast<size_t>(i) * 2 + 1] = s;
            }
            meter.process(buf.data(), kSr * seconds, 2);
        };

        feedStereo(-26.0, 5);
        feedStereo(-14.0, 5);
        auto t = meter.getLoudnessTelemetry();
        std::cout << std::fixed << std::setprecision(2)
                  << "test_lufs_measurement (stereo dynamic -26/-14 LUFS): intLUFS=" << t.integratedLufs
                  << ", LRA=" << t.lraLu << " LU (gate > 6.0 LU)\n";
        if (t.lraLu < 6.0f || t.integratedLufs < -19.0f || t.integratedLufs > -13.0f) {
            std::cerr << "[FAIL] Stereo LUFS / LRA measurement out of range!\n";
            return 1;
        }
    }

    std::cout << "test_lufs_measurement PASSED!\n";
    return 0;
}
