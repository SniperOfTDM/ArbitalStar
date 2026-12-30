#include "dsp/spatial/HrtfDatabase.h"
#include "dsp/spatial/SpatializerNode.h"

#include <cmath>
#include <cstdint>
#include <fstream>
#include <iostream>
#include <string>
#include <vector>

#ifndef KEMAR_BIN_PATH
#define KEMAR_BIN_PATH "app/src/main/assets/hrtf/kemar_full.bin"
#endif

namespace {

std::string writeSynthetic256WithLateTail() {
    const std::string path = "q3_synthetic_256_tail.bin";
    constexpr uint32_t kIrLen = 256;
    constexpr uint32_t kSr = 48000;
    struct Dir { float el; float az; };
    const Dir dirs[] = {
        {0.0f, 0.0f}, {0.0f, 90.0f}, {0.0f, 180.0f}, {0.0f, 270.0f},
        {45.0f, 45.0f}, {45.0f, 225.0f}, {-45.0f, 135.0f}, {-45.0f, 315.0f}
    };
    const uint32_t count = static_cast<uint32_t>(sizeof(dirs) / sizeof(dirs[0]));
    std::ofstream out(path, std::ios::binary | std::ios::trunc);
    out.write(reinterpret_cast<const char*>(&count), 4);
    out.write(reinterpret_cast<const char*>(&kIrLen), 4);
    out.write(reinterpret_cast<const char*>(&kSr), 4);
    std::vector<int16_t> irL(kIrLen), irR(kIrLen);
    for (uint32_t i = 0; i < count; ++i) {
        std::fill(irL.begin(), irL.end(), int16_t{0});
        std::fill(irR.begin(), irR.end(), int16_t{0});
        irL[20] = 20000;
        irR[24] = 20000;
        // Late reflection near tap 220 (maps to ~202 at 44.1 kHz, ~440 at 96 kHz!)
        irL[220] = 6000;
        irR[224] = 6000;
        out.write(reinterpret_cast<const char*>(&dirs[i].el), 4);
        out.write(reinterpret_cast<const char*>(&dirs[i].az), 4);
        out.write(reinterpret_cast<const char*>(irL.data()), kIrLen * sizeof(int16_t));
        out.write(reinterpret_cast<const char*>(irR.data()), kIrLen * sizeof(int16_t));
    }
    return path;
}

} // namespace

int main() {
    int failures = 0;
    auto check = [&](bool ok, const char* msg) {
        if (!ok) {
            std::cerr << "[FAIL] " << msg << "\n";
            ++failures;
        }
    };

    const std::string path256 = writeSynthetic256WithLateTail();
    arbiter::HrtfDatabase db256;
    check(db256.loadFromFile(path256.c_str()), "Failed to load synthetic 256-tap dataset");

    // 1. 44.1 kHz: outTaps = ceil(256 * 44100 / 48000) = 236 -> late tap 220 -> ~202 must be preserved!
    {
        std::vector<float> l(512, 0.0f), r(512, 0.0f);
        db256.getInterpolatedHrir(90.0f, 0.0f, l.data(), r.data(), 512, 44100, 1.0f);
        double lateEnergy = 0.0;
        for (int k = 185; k < 236; ++k) lateEnergy += static_cast<double>(l[k]) * l[k] + static_cast<double>(r[k]) * r[k];
        check(lateEnergy > 1e-3, "44.1 kHz HRIR tail (taps 185..235) was truncated!");
        double postEnergy = 0.0;
        for (int k = 240; k < 512; ++k) postEnergy += static_cast<double>(l[k]) * l[k] + static_cast<double>(r[k]) * r[k];
        check(postEnergy < 1e-10, "44.1 kHz HRIR had stray energy past outTaps=236");
        std::cout << "44.1 kHz late tail energy = " << lateEnergy << "\n";
    }

    // 2. 96 kHz: outTaps = ceil(256 * 96000 / 48000) = 512 -> late tap 220 -> ~440 must be preserved (NOT truncated at 256)!
    {
        std::vector<float> l(512, 0.0f), r(512, 0.0f);
        db256.getInterpolatedHrir(90.0f, 0.0f, l.data(), r.data(), 512, 96000, 1.0f);
        double lateEnergy = 0.0;
        for (int k = 400; k < 512; ++k) lateEnergy += static_cast<double>(l[k]) * l[k] + static_cast<double>(r[k]) * r[k];
        check(lateEnergy > 1e-3, "96 kHz HRIR tail beyond tap 256 (taps 400..511) was truncated!");
        std::cout << "96.0 kHz late tail (>256) energy = " << lateEnergy << "\n";
    }

    // 3. SpatializerNode active IR length at 44.1 / 48 / 96 kHz for 256-tap dataset
    {
        arbiter::SpatializerNode node;
        check(node.initFromFile(path256.c_str(), 256, 48000), "SpatializerNode init failed");
        check(node.getActiveIrLength() == 256, "Expected 256 taps at 48 kHz");
        node.configure(44100, 2);
        check(node.getActiveIrLength() == 236, "Expected 236 taps at 44.1 kHz");
        node.configure(96000, 2);
        check(node.getActiveIrLength() == 512, "Expected 512 taps at 96 kHz for 256-tap pack");
        std::cout << "SpatializerNode active IR lengths verified: 236 (44.1k), 256 (48k), 512 (96k)\n";
    }

    std::remove(path256.c_str());
    if (failures > 0) {
        std::cerr << "test_hrir_tap_lengths FAILED (" << failures << ")\n";
        return 1;
    }
    std::cout << "test_hrir_tap_lengths PASSED!\n";
    return 0;
}
