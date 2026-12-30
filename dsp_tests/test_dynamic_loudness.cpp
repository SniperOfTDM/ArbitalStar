#include "dsp/eq/DynamicLoudnessNode.h"

#include <cmath>
#include <iomanip>
#include <iostream>
#include <vector>

namespace {
constexpr double kPi = 3.14159265358979323846;

double measureToneGainDb(arbiter::DynamicLoudnessNode& node, double freqHz, float amp, int sr) {
    constexpr int kWarmup = 16384; // Allow 40 ms smoothing & sidechain to settle
    constexpr int kMeas = 8192;
    std::vector<float> buf(static_cast<size_t>(kWarmup + kMeas) * 2);
    for (int i = 0; i < kWarmup + kMeas; ++i) {
        float s = amp * static_cast<float>(std::sin(2.0 * kPi * freqHz * i / sr));
        buf[static_cast<size_t>(i) * 2] = s;
        buf[static_cast<size_t>(i) * 2 + 1] = s;
    }
    double inSq = 0.0;
    for (int i = kWarmup; i < kWarmup + kMeas; ++i) {
        double s = buf[static_cast<size_t>(i) * 2];
        inSq += s * s;
    }
    node.process(buf.data(), kWarmup + kMeas, 2);
    double outSq = 0.0;
    for (int i = kWarmup; i < kWarmup + kMeas; ++i) {
        double s = buf[static_cast<size_t>(i) * 2];
        outSq += s * s;
    }
    return 10.0 * std::log10(std::max(outSq, 1e-18) / std::max(inSq, 1e-18));
}
} // namespace

int main() {
    constexpr int kSr = 48000;

    // 1. ISO 226 Dynamic Loudness:
    //    At -40 LUFS -> ~+3 dB bass boost below 100 Hz (check 50 Hz >= +2.0 dB)
    //    At -10 LUFS -> 0 dB boost (|gain| < 0.1 dB)
    arbiter::DynamicLoudnessNode node;
    node.configure(kSr, 2);
    node.setDynamicLoudnessEnabled(true);

    node.setExternalLufs(-40.0f);
    double gainAtMinus40 = measureToneGainDb(node, 50.0, 0.1f, kSr);

    node.reset();
    node.setExternalLufs(-10.0f);
    double gainAtMinus10 = measureToneGainDb(node, 50.0, 0.1f, kSr);

    // 2. Dynamic EQ single band: 3 kHz tone above -18 dBFS threshold -> attenuated; below threshold -> untouched
    node.reset();
    node.setDynamicLoudnessEnabled(false);
    node.setDynamicEqEnabled(true);
    arbiter::DynamicLoudnessNode::DynamicEqParams dp;
    dp.freqHz = 3000.0f;
    dp.thresholdDb = -18.0f;
    dp.ratio = 4.0f;
    dp.attackMs = 5.0f;
    dp.releaseMs = 80.0f;
    dp.q = 1.4f;
    node.setDynamicEqParams(dp);

    double dynEqQuietDb = measureToneGainDb(node, 3000.0, 0.03f, kSr); // ~ -33 dBFS (< -18)
    node.reset();
    double dynEqLoudDb = measureToneGainDb(node, 3000.0, 0.50f, kSr);  // ~ -9 dBFS (> -18)

    std::cout << std::fixed << std::setprecision(2)
              << "test_dynamic_loudness: 50Hz@-40LUFS=" << gainAtMinus40 << " dB (expected ~+3 dB), "
              << "50Hz@-10LUFS=" << gainAtMinus10 << " dB (expected 0 dB), "
              << "dynEQ quiet=" << dynEqQuietDb << " dB, loud=" << dynEqLoudDb << " dB (attenuated)\n";

    if (gainAtMinus40 < 2.2 || gainAtMinus40 > 3.8 ||
        std::abs(gainAtMinus10) > 0.15 ||
        std::abs(dynEqQuietDb) > 0.3 ||
        dynEqLoudDb > -3.0) {
        std::cerr << "[FAIL] Dynamic loudness / Dynamic EQ failed gate!\n";
        return 1;
    }
    std::cout << "test_dynamic_loudness PASSED!\n";
    return 0;
}
