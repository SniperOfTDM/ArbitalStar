#include "player/AudioResampler.h"

#include <algorithm>
#include <cmath>
#include <complex>
#include <iomanip>
#include <iostream>
#include <vector>

namespace {

constexpr double kPi = 3.14159265358979323846;
constexpr double kThdTargetDb = -90.0;

double besselI0(double x) {
    double sum = 1.0, term = 1.0;
    const double h = x * 0.5;
    for (int k = 1; k <= 28; ++k) {
        term *= (h / static_cast<double>(k));
        sum += term * term;
    }
    return sum;
}

// Exact radix-2 Cooley-Tukey FFT
void fft(std::vector<std::complex<double>>& a) {
    const size_t n = a.size();
    for (size_t i = 1, j = 0; i < n; ++i) {
        size_t bit = n >> 1;
        for (; j & bit; bit >>= 1) j ^= bit;
        j ^= bit;
        if (i < j) std::swap(a[i], a[j]);
    }
    for (size_t len = 2; len <= n; len <<= 1) {
        double ang = -2.0 * kPi / static_cast<double>(len);
        std::complex<double> wlen(std::cos(ang), std::sin(ang));
        for (size_t i = 0; i < n; i += len) {
            std::complex<double> w(1.0, 0.0);
            for (size_t j = 0; j < len / 2; ++j) {
                auto u = a[i + j];
                auto v = a[i + j + len / 2] * w;
                a[i + j] = u + v;
                a[i + j + len / 2] = u - v;
                w *= wlen;
            }
        }
    }
}

double measureThdPlusNDb(int srcRate, int dstRate, double toneHz) {
    arbiter::AudioResampler resampler;
    resampler.configure(srcRate, dstRate);

    // Feed 1.2 seconds in realistic 1024-frame decoder chunks
    const size_t totalInFrames = static_cast<size_t>(srcRate * 1.2);
    std::vector<float> allOut;
    allOut.reserve(static_cast<size_t>(dstRate * 1.25) * 2);

    std::vector<float> inChunk(1024 * 2);
    std::vector<float> outChunk;
    size_t producedIn = 0;
    while (producedIn < totalInFrames) {
        size_t n = std::min<size_t>(1024, totalInFrames - producedIn);
        for (size_t i = 0; i < n; ++i) {
            double t = static_cast<double>(producedIn + i) / static_cast<double>(srcRate);
            float s = static_cast<float>(0.8 * std::sin(2.0 * kPi * toneHz * t));
            inChunk[i * 2] = s;
            inChunk[i * 2 + 1] = -s;
        }
        resampler.process(inChunk.data(), n, outChunk);
        allOut.insert(allOut.end(), outChunk.begin(), outChunk.end());
        producedIn += n;
    }

    // Take steady-state 16384-sample window well past startup transient
    constexpr size_t kFftSize = 16384;
    const size_t outFrames = allOut.size() / 2;
    const size_t startFrame = (outFrames > kFftSize + 4096) ? 4096 : 0;
    std::vector<std::complex<double>> spec(kFftSize);

    // Kaiser window (beta = 14.0 -> -126 dB sidelobes, avoids window floor masking true < -100 dB SRC THD+N)
    constexpr double kBeta = 14.0;
    const double invI0 = 1.0 / besselI0(kBeta);
    for (size_t i = 0; i < kFftSize; ++i) {
        double u = 2.0 * static_cast<double>(i) / static_cast<double>(kFftSize - 1) - 1.0;
        double w = besselI0(kBeta * std::sqrt(std::max(0.0, 1.0 - u * u))) * invI0;
        double sample = (startFrame + i < outFrames) ? static_cast<double>(allOut[(startFrame + i) * 2]) : 0.0;
        spec[i] = std::complex<double>(sample * w, 0.0);
    }
    fft(spec);

    const int fundBin = static_cast<int>(std::llround(toneHz * static_cast<double>(kFftSize) / static_cast<double>(dstRate)));
    double fundPower = 0.0;
    double noisePower = 0.0;
    // Exclude DC (0..4) and fundamental lobe (fundBin +/- 6 bins for Blackman-Harris mainlobe)
    for (size_t k = 5; k < kFftSize / 2; ++k) {
        double p = std::norm(spec[k]);
        if (std::abs(static_cast<int>(k) - fundBin) <= 6) {
            fundPower += p;
        } else {
            noisePower += p;
        }
    }
    return 10.0 * std::log10(std::max(noisePower, 1e-30) / std::max(fundPower, 1e-30));
}

double measureAliasRejectionDb() {
    // 30 kHz tone at 96 kHz downsampled to 48 kHz (above 24 kHz Nyquist -> must be attenuated)
    arbiter::AudioResampler resampler;
    resampler.configure(96000, 48000);
    const size_t totalIn = 96000;
    std::vector<float> in(totalIn * 2), out;
    for (size_t i = 0; i < totalIn; ++i) {
        float s = static_cast<float>(0.8 * std::sin(2.0 * kPi * 30000.0 * static_cast<double>(i) / 96000.0));
        in[i * 2] = s;
        in[i * 2 + 1] = s;
    }
    resampler.process(in.data(), totalIn, out);
    double sumSq = 0.0;
    size_t count = 0;
    const size_t outFrames = out.size() / 2;
    for (size_t i = 4096; i + 4096 < outFrames; ++i) {
        double s = static_cast<double>(out[i * 2]);
        sumSq += s * s;
        ++count;
    }
    double outRms = std::sqrt(sumSq / std::max<size_t>(1, count));
    double inRms = 0.8 / std::sqrt(2.0);
    return 20.0 * std::log10(std::max(outRms, 1e-12) / inRms);
}

} // namespace

int main() {
    const double thd44to48 = measureThdPlusNDb(44100, 48000, 1000.0);
    const double thd96to48 = measureThdPlusNDb(96000, 48000, 1000.0);
    const double alias96to48 = measureAliasRejectionDb();

    std::cout << std::fixed << std::setprecision(2)
              << "=== test_src_aliasing (1 kHz tone THD+N & 30 kHz alias rejection) ===\n"
              << "44.1 kHz -> 48 kHz THD+N:       " << thd44to48 << " dB  (gate < " << kThdTargetDb << " dB)\n"
              << "96.0 kHz -> 48 kHz THD+N:       " << thd96to48 << " dB  (gate < " << kThdTargetDb << " dB)\n"
              << "96.0 kHz -> 48 kHz 30kHz alias: " << alias96to48 << " dB  (gate < -75.00 dB)\n";

    int failures = 0;
    if (thd44to48 >= kThdTargetDb) {
        std::cerr << "[FAIL] 44.1k->48k THD+N " << thd44to48 << " dB >= " << kThdTargetDb << " dB\n";
        ++failures;
    }
    if (thd96to48 >= kThdTargetDb) {
        std::cerr << "[FAIL] 96k->48k THD+N " << thd96to48 << " dB >= " << kThdTargetDb << " dB\n";
        ++failures;
    }
    if (alias96to48 >= -75.0) {
        std::cerr << "[FAIL] 96k->48k 30 kHz aliasing " << alias96to48 << " dB >= -75.0 dB\n";
        ++failures;
    }

    if (failures > 0) {
        std::cerr << "test_src_aliasing FAILED\n";
        return 1;
    }
    std::cout << "test_src_aliasing PASSED!\n";
    return 0;
}
