#include "dsp/spatial/HrtfDatabase.h"
#include "dsp/spatial/HrtfPackValidator.h"

#include <algorithm>
#include <cmath>
#include <cstring>
#include <fstream>
#include <iomanip>
#include <iostream>
#include <vector>

#ifndef KEMAR_BIN_PATH
#define KEMAR_BIN_PATH "app/src/main/assets/hrtf/kemar_full.bin"
#endif

int main() {
    arbiter::HrtfDatabase kemar;
    if (!kemar.loadFromFile(KEMAR_BIN_PATH)) {
        std::cerr << "[FAIL] Failed to load KEMAR\n";
        return 1;
    }

    // 1. Self-audit KEMAR vs KEMAR -> 0.0 dB DF-EQ diff, passes all badges
    auto selfRep = arbiter::HrtfPackValidator::auditPack(kemar, kemar);
    std::cout << std::fixed << std::setprecision(3)
              << "KEMAR self-audit: dfEqMaxDev=" << selfRep.dfEqMaxDevDb
              << " dB, maxItd=" << selfRep.maxItdUs << " us, maxIld=" << selfRep.maxIldDb << " dB\n";
    if (!selfRep.valid || !selfRep.dfEqPass || selfRep.dfEqMaxDevDb > 0.05f) {
        std::cerr << "[FAIL] KEMAR self-audit failed!\n";
        return 1;
    }

    // 2. Build a synthetically colored pack (+8 dB HF resonance tilt vs KEMAR) and audit it
    std::ifstream in(KEMAR_BIN_PATH, std::ios::binary | std::ios::ate);
    size_t sz = static_cast<size_t>(in.tellg());
    in.seekg(0);
    std::vector<uint8_t> rawBuf(sz);
    in.read(reinterpret_cast<char*>(rawBuf.data()), static_cast<std::streamsize>(sz));

    // Apply a strong 1-pole high-emphasis filter (y[n] = 0.7 * x[n] - 0.55 * x[n-1]) to create > 5 dB DF-EQ tilt
    uint32_t entryCount = 0, irLen = 0, sr = 0;
    std::memcpy(&entryCount, rawBuf.data(), 4);
    std::memcpy(&irLen, rawBuf.data() + 4, 4);
    std::memcpy(&sr, rawBuf.data() + 8, 4);

    size_t off = 12;
    for (uint32_t e = 0; e < entryCount; ++e) {
        off += 8; // el, az
        for (int ear = 0; ear < 2; ++ear) {
            std::vector<int16_t> samples(irLen);
            std::memcpy(samples.data(), rawBuf.data() + off, irLen * sizeof(int16_t));
            int16_t prev = 0;
            for (uint32_t k = 0; k < irLen; ++k) {
                float y = 0.65f * static_cast<float>(samples[k]) - 0.50f * static_cast<float>(prev);
                prev = samples[k];
                samples[k] = static_cast<int16_t>(std::clamp(std::lround(y), -32767L, 32767L));
            }
            std::memcpy(rawBuf.data() + off, samples.data(), irLen * sizeof(int16_t));
            off += irLen * sizeof(int16_t);
        }
    }

    arbiter::HrtfDatabase colored;
    if (!colored.loadFromBuffer(rawBuf.data(), rawBuf.size())) {
        std::cerr << "[FAIL] Failed to load colored synthetic pack\n";
        return 1;
    }

    auto beforeRep = arbiter::HrtfPackValidator::auditPack(colored, kemar);
    std::cout << "Colored pack BEFORE DF-EQ norm: dfEqMaxDev=" << beforeRep.dfEqMaxDevDb
              << " dB (pass=" << beforeRep.dfEqPass << ")\n";
    if (beforeRep.dfEqPass || beforeRep.dfEqMaxDevDb <= 3.0f) {
        std::cerr << "[FAIL] Validator failed to flag > 3 dB DF-EQ coloration!\n";
        return 1;
    }

    // 3. Apply worker-thread DF-EQ normalization -> brings DF-EQ diff to < 1.0 dB!
    if (!colored.normalizeDiffuseFieldEq(&kemar)) {
        std::cerr << "[FAIL] normalizeDiffuseFieldEq failed!\n";
        return 1;
    }

    auto afterRep = arbiter::HrtfPackValidator::auditPack(colored, kemar);
    std::cout << "Colored pack AFTER DF-EQ norm:  dfEqMaxDev=" << afterRep.dfEqMaxDevDb
              << " dB (mean=" << afterRep.dfEqMeanDevDb << " dB, gate < 1.0 dB)\n";
    if (!afterRep.dfEqPass || afterRep.dfEqMaxDevDb >= 1.0f) {
        std::cerr << "[FAIL] DF-EQ normalization did not bring diff < 1.0 dB!\n";
        return 1;
    }

    std::cout << "test_pack_validation PASSED!\n";
    return 0;
}
