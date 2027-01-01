// Copyright (c) 2026 SniperOfTDM. All rights reserved.
// See LICENSE at the repository root.

/**
 * LibFuzzer target for HrtfDatabase::loadFromBuffer & HrtfPackValidator::auditPack (Hardening #12).
 *
 * Build with Clang:
 *   clang++ -std=c++20 -O1 -g -fsanitize=fuzzer,address,undefined \
 *     -Iapp/src/main/cpp -Iapp/src/main/cpp/dsp -Iapp/src/main/cpp/dsp/spatial \
 *     dsp_tests/fuzz/fuzz_hrtf_pack_validator.cpp \
 *     app/src/main/cpp/dsp/spatial/HrtfDatabase.cpp \
 *     app/src/main/cpp/dsp/spatial/HrirInterpolator.cpp \
 *     app/src/main/cpp/dsp/spatial/HrtfPackValidator.cpp -o fuzz_hrtf_pack_validator
 */

#include "HrtfDatabase.h"
#include "HrtfPackValidator.h"
#include <cstddef>
#include <cstdint>

extern "C" int LLVMFuzzerTestOneInput(const uint8_t* data, size_t size) {
    arbiter::HrtfDatabase candidate;
    if (candidate.loadFromBuffer(data, size)) {
        // Also stress interpolation & validator audit on any fuzzed pack that parses
        float outL[256]{};
        float outR[256]{};
        candidate.getInterpolatedHrir(45.0f, 15.0f, outL, outR, 128, 48000, 1.0f);
        auto report = arbiter::HrtfPackValidator::auditPack(candidate, candidate);
        (void)report.valid;
    }
    return 0;
}
