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

double measureToneRms(float distM, bool nearField, float freqHz) {
    constexpr int kSr = 48000;
    constexpr int kBlock = 256;
    arbiter::SpatializerNode node;
    node.initFromFile(KEMAR_BIN_PATH, kBlock, kSr);
    node.configure(kSr, 2);
    node.setRoomMode(0);
    node.setWideStereoEnabled(false);
    node.setNearFieldEnabled(nearField);
    node.setSphericalPosition(0.0f, 0.0f, distM);
    node.setSpatializerEnabled(true);
    node.waitForWorkerIdleForBench();

    std::vector<float> buf(kBlock * 2);
    double sumSq = 0.0;
    int cnt = 0;
    int sIdx = 0;
    for (int b = 0; b < 40; ++b) {
        for (int i = 0; i < kBlock; ++i) {
            float s = 0.25f * std::sin(2.0f * static_cast<float>(kPi) * freqHz * static_cast<float>(sIdx++) / kSr);
            buf[i * 2] = s;
            buf[i * 2 + 1] = s;
        }
        node.process(buf.data(), kBlock, 2);
        if (b >= 20) {
            for (int i = 0; i < kBlock; ++i) {
                sumSq += 0.5 * (static_cast<double>(buf[i * 2]) * buf[i * 2] + static_cast<double>(buf[i * 2 + 1]) * buf[i * 2 + 1]);
                ++cnt;
            }
        }
    }
    return std::sqrt(sumSq / std::max(1, cnt));
}

double measureImpulseItdUs(float distM, bool nearField) {
    constexpr int kSr = 48000;
    constexpr int kBlock = 256;
    arbiter::SpatializerNode node;
    node.initFromFile(KEMAR_BIN_PATH, kBlock, kSr);
    node.configure(kSr, 2);
    node.setRoomMode(0);
    node.setWideStereoEnabled(false);
    node.setNearFieldEnabled(nearField);
    node.setSphericalPosition(90.0f, 0.0f, distM);
    node.setSpatializerEnabled(true);
    node.waitForWorkerIdleForBench();

    std::vector<float> buf(kBlock * 2, 0.0f);
    for (int b = 0; b < 15; ++b) node.process(buf.data(), kBlock, 2);

    std::fill(buf.begin(), buf.end(), 0.0f);
    buf[0] = 0.8f;
    buf[1] = 0.8f;
    node.process(buf.data(), kBlock, 2);

    std::vector<float> irL(kBlock), irR(kBlock);
    for (int i = 0; i < kBlock; ++i) {
        irL[i] = buf[i * 2];
        irR[i] = buf[i * 2 + 1];
    }

    int bestLag = 0;
    double bestVal = -1e30;
    for (int lag = -80; lag <= 80; ++lag) {
        double c = 0.0;
        for (int i = 0; i < kBlock; ++i) {
            int j = i + lag;
            if (j >= 0 && j < kBlock) c += static_cast<double>(irL[i]) * irR[j];
        }
        if (c > bestVal) { bestVal = c; bestLag = lag; }
    }
    return (static_cast<double>(std::abs(bestLag)) * 1e6) / static_cast<double>(kSr);
}
} // namespace

int main() {
    // Compare 0.25 m vs 1.0 m with near-field enabled
    double itdFar = measureImpulseItdUs(1.0f, true);
    double itdNear = measureImpulseItdUs(0.25f, true);
    double itdDeltaUs = itdNear - itdFar;

    // Normalize 100 Hz bass boost relative to 1 kHz midband at each distance (removes overall 1/r distance gain)
    double rms100Far = measureToneRms(1.0f, true, 100.0f);
    double rms1kFar = measureToneRms(1.0f, true, 1000.0f);
    double rms100Near = measureToneRms(0.25f, true, 100.0f);
    double rms1kNear = measureToneRms(0.25f, true, 1000.0f);
    double bassBoostDb = 20.0 * std::log10((rms100Near / rms1kNear) / (rms100Far / rms1kFar));

    std::cout << std::fixed << std::setprecision(2)
              << "test_near_field_blend: ITD @ 1.0m=" << itdFar << " us, @ 0.25m=" << itdNear
              << " us (delta=+" << itdDeltaUs << " us, gate >= 100 us); bassBoost @ 100Hz=+"
              << bassBoostDb << " dB (gate >= 3.0 dB)\n";

    if (itdDeltaUs < 100.0 || bassBoostDb < 3.0) {
        std::cerr << "[FAIL] Near-field ITD or bass boost below gate!\n";
        return 1;
    }
    std::cout << "test_near_field_blend PASSED!\n";
    return 0;
}
