// Copyright (c) 2026 SniperOfTDM. All rights reserved.
// See LICENSE at the repository root.

/**
 * LibFuzzer target for WAV container parsing & OfflineExportEngine boundary (Hardening #12).
 *
 * Build with Clang:
 *   clang++ -std=c++20 -O1 -g -fsanitize=fuzzer,address,undefined \
 *     -Iapp/src/main/cpp -Iapp/src/main/cpp/dsp -Iapp/src/main/cpp/dsp/eq \
 *     -Iapp/src/main/cpp/dsp/dynamics -Iapp/src/main/cpp/dsp/spatial \
 *     -Iapp/src/main/cpp/player -Iapp/src/main/cpp/export \
 *     dsp_tests/fuzz/fuzz_audio_decode_boundary.cpp \
 *     app/src/main/cpp/export/OfflineExportEngine.cpp \
 *     app/src/main/cpp/dsp/eq/BiquadFilter.cpp app/src/main/cpp/dsp/eq/EqualizerNode.cpp \
 *     app/src/main/cpp/dsp/spatial/HrtfDatabase.cpp app/src/main/cpp/dsp/spatial/HrtfPackValidator.cpp \
 *     app/src/main/cpp/dsp/spatial/HrirInterpolator.cpp app/src/main/cpp/dsp/spatial/HrirRenderWorker.cpp \
 *     app/src/main/cpp/dsp/spatial/RoomEngine.cpp app/src/main/cpp/dsp/spatial/SpatializerNode.cpp \
 *     -o fuzz_audio_decode_boundary
 */

#include "AudioFileWriter.h"
#include "OfflineExportEngine.h"
#include <cmath>
#include <cstddef>
#include <cstdint>
#include <cstdio>
#include <fstream>
#include <string>
#include <vector>

extern "C" int LLVMFuzzerTestOneInput(const uint8_t* data, size_t size) {
    if (size > 256 * 1024) return 0; // cap per-input size for fast fuzzing

    // 1. Fuzz WAV container reader via temp file
    const std::string tmpPath = "/tmp/arbitalstar_fuzz_wav.wav";
    {
        std::ofstream f(tmpPath, std::ios::binary | std::ios::trunc);
        if (f.is_open() && size > 0) {
            f.write(reinterpret_cast<const char*>(data), static_cast<std::streamsize>(size));
        }
    }
    arbiter::DecodedAudioBuffer decoded;
    if (arbiter::AudioFileIO::readWavFile(tmpPath, decoded)) {
        // Bound runtime if a fuzzed header somehow parsed a valid tiny clip
        if (decoded.frameCount() <= 4096) {
            arbiter::OfflineExportConfig cfg;
            cfg.spatializerEnabled = false; // exercise trim/SRC/upmix/LUFS/limiter boundary cleanly
            cfg.roomEnabled = false;
            cfg.outputSampleRate = 48000;
            std::vector<float> out;
            (void)arbiter::OfflineExportEngine::renderBuffer(decoded, cfg, "", out);
        }
    }
    std::remove(tmpPath.c_str());
    return 0;
}
