#include "dsp/spatial/SpatializerNode.h"

#include <algorithm>
#include <cmath>
#include <iomanip>
#include <iostream>
#include <vector>

#ifndef KEMAR_BIN_PATH
#define KEMAR_BIN_PATH "app/src/main/assets/hrtf/kemar_full.bin"
#endif

namespace {
constexpr double kPi = 3.14159265358979323846;

double measureGainDb(float elDeg, float freqHz, bool notchEnabled) {
    constexpr int kSr = 48000;
    constexpr int kBlock = 256;
    arbiter::SpatializerNode node;
    node.initFromFile(KEMAR_BIN_PATH, kBlock, kSr);
    node.configure(kSr, 2);
    node.setRoomMode(0);
    node.setWideStereoEnabled(false);
    node.setPinnaNotchEnabled(notchEnabled);
    node.setSphericalPosition(0.0f, elDeg, 1.5f);
    node.setSpatializerEnabled(true);
    node.waitForWorkerIdleForBench();

    std::vector<float> buf(kBlock * 2);
    double sumSq = 0.0;
    int cnt = 0;
    int sIdx = 0;
    for (int b = 0; b < 32; ++b) {
        for (int i = 0; i < kBlock; ++i) {
            float s = 0.25f * std::sin(2.0f * static_cast<float>(kPi) * freqHz * static_cast<float>(sIdx++) / kSr);
            buf[i * 2] = s;
            buf[i * 2 + 1] = s;
        }
        node.process(buf.data(), kBlock, 2);
        if (b >= 16) {
            for (int i = 0; i < kBlock; ++i) {
                sumSq += 0.5 * (static_cast<double>(buf[i * 2]) * buf[i * 2] + static_cast<double>(buf[i * 2 + 1]) * buf[i * 2 + 1]);
                ++cnt;
            }
        }
    }
    return 10.0 * std::log10(std::max(sumSq / std::max(1, cnt), 1e-12));
}
} // namespace

int main() {
    // At +90 deg elevation: notch at ~9 kHz (depth ~8 dB), unaffected at 2 kHz
    double diffAt9kHi = measureGainDb(90.0f, 9000.0f, true) - measureGainDb(90.0f, 9000.0f, false);
    double diffAt2kHi = measureGainDb(90.0f, 2000.0f, true) - measureGainDb(90.0f, 2000.0f, false);

    // At -45 deg elevation: notch at ~4.5 kHz (depth >= 2 dB), unaffected at 9 kHz
    double diffAt4500Lo = measureGainDb(-45.0f, 4500.0f, true) - measureGainDb(-45.0f, 4500.0f, false);
    double diffAt9kLo = measureGainDb(-45.0f, 9000.0f, true) - measureGainDb(-45.0f, 9000.0f, false);

    std::cout << std::fixed << std::setprecision(2)
              << "test_pinna_notch: el=+90 -> 9kHz=" << diffAt9kHi << " dB (2kHz=" << diffAt2kHi
              << " dB); el=-45 -> 4.5kHz=" << diffAt4500Lo << " dB (9kHz=" << diffAt9kLo << " dB)\n";

    if (diffAt9kHi > -5.5 || std::abs(diffAt2kHi) > 0.6 || diffAt4500Lo > -1.5 || std::abs(diffAt9kLo) > 0.6) {
        std::cerr << "[FAIL] Pinna notch frequency/depth did not match elevation spec!\n";
        return 1;
    }
    std::cout << "test_pinna_notch PASSED!\n";
    return 0;
}
