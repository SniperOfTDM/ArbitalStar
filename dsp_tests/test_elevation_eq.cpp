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

double measureToneDb(float azDeg, float elDeg, float freqHz, bool elevEq, bool frontBackEq) {
    constexpr int kSr = 48000;
    constexpr int kBlock = 256;
    arbiter::SpatializerNode node;
    node.initFromFile(KEMAR_BIN_PATH, kBlock, kSr);
    node.configure(kSr, 2);
    node.setRoomMode(0);
    node.setWideStereoEnabled(false);
    node.setElevationEqEnabled(elevEq);
    node.setFrontBackEqEnabled(frontBackEq);
    node.setSphericalPosition(azDeg, elDeg, 1.5f);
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
    // 1. Elevation sweep -90 -> 0 -> +90: smooth monotonic HF shelf tilt at 8 kHz (delta vs OFF)
    const float els[] = {-90.0f, -45.0f, 0.0f, 45.0f, 90.0f};
    double deltas[5];
    for (int i = 0; i < 5; ++i) {
        deltas[i] = measureToneDb(0.0f, els[i], 8000.0f, true, false) -
                    measureToneDb(0.0f, els[i], 8000.0f, false, false);
    }
    std::cout << std::fixed << std::setprecision(2)
              << "Elevation EQ 8kHz deltas (-90/-45/0/+45/+90): "
              << deltas[0] << " / " << deltas[1] << " / " << deltas[2] << " / "
              << deltas[3] << " / " << deltas[4] << " dB\n";

    bool monoOk = (deltas[0] < deltas[1] && deltas[1] < deltas[2] && deltas[2] < deltas[3] && deltas[3] < deltas[4]);
    bool spanOk = (deltas[0] < -1.2 && deltas[4] > 1.2);

    // 2. Front/back rear-hemisphere micro-tilt (-1.5 dB @ 3 kHz shelf for 180 deg vs 0 deg)
    double frontDelta = measureToneDb(0.0f, 0.0f, 8000.0f, false, true) -
                        measureToneDb(0.0f, 0.0f, 8000.0f, false, false);
    double rearDelta = measureToneDb(180.0f, 0.0f, 8000.0f, false, true) -
                       measureToneDb(180.0f, 0.0f, 8000.0f, false, false);
    std::cout << "Front/Back EQ 8kHz delta: front=" << frontDelta << " dB, rear=" << rearDelta << " dB\n";

    if (!monoOk || !spanOk || std::abs(frontDelta) > 0.1 || rearDelta > -1.0) {
        std::cerr << "[FAIL] Elevation or Front/Back EQ did not match spec!\n";
        return 1;
    }
    std::cout << "test_elevation_eq PASSED!\n";
    return 0;
}
