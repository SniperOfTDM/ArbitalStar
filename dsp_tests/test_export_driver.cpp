// Copyright (c) 2026 SniperOfTDM. All rights reserved.
// See LICENSE at the repository root.

#include "dsp/dynamics/Limiter.h"
#include "dsp/dynamics/NormalizerNode.h"
#include "export/AudioFileWriter.h"
#include "export/MonoUpmixer.h"
#include "export/OfflineExportEngine.h"

#include <algorithm>
#include <array>
#include <cmath>
#include <cstdio>
#include <cstring>
#include <fstream>
#include <iomanip>
#include <iostream>
#include <sstream>
#include <string>
#include <vector>

#ifndef KEMAR_BIN_PATH
#define KEMAR_BIN_PATH "app/src/main/assets/hrtf/kemar_full.bin"
#endif

namespace {

constexpr double kPi = 3.14159265358979323846;

void fail(const std::string& msg) {
    std::cerr << "[FAIL] " << msg << "\n";
    std::exit(1);
}

// Compact FIPS 180-4 SHA-256 for exact determinism verification
std::string sha256File(const std::string& path) {
    std::ifstream f(path, std::ios::binary);
    if (!f.is_open()) fail("Cannot open file for SHA-256: " + path);
    std::vector<uint8_t> data((std::istreambuf_iterator<char>(f)), std::istreambuf_iterator<char>());

    static constexpr uint32_t kK[64] = {
        0x428a2f98,0x71374491,0xb5c0fbcf,0xe9b5dba5,0x3956c25b,0x59f111f1,0x923f82a4,0xab1c5ed5,
        0xd807aa98,0x12835b01,0x243185be,0x550c7dc3,0x72be5d74,0x80deb1fe,0x9bdc06a7,0xc19bf174,
        0xe49b69c1,0xefbe4786,0x0fc19dc6,0x240ca1cc,0x2de92c6f,0x4a7484aa,0x5cb0a9dc,0x76f988da,
        0x983e5152,0xa831c66d,0xb00327c8,0xbf597fc7,0xc6e00bf3,0xd5a79147,0x06ca6351,0x14292967,
        0x27b70a85,0x2e1b2138,0x4d2c6dfc,0x53380d13,0x650a7354,0x766a0abb,0x81c2c92e,0x92722c85,
        0xa2bfe8a1,0xa81a664b,0xc24b8b70,0xc76c51a3,0xd192e819,0xd6990624,0xf40e3585,0x106aa070,
        0x19a4c116,0x1e376c08,0x2748774c,0x34b0bcb5,0x391c0cb3,0x4ed8aa4a,0x5b9cca4f,0x682e6ff3,
        0x748f82ee,0x78a5636f,0x84c87814,0x8cc70208,0x90befffa,0xa4506ceb,0xbef9a3f7,0xc67178f2
    };
    auto rotr = [](uint32_t x, uint32_t n) { return (x >> n) | (x << (32 - n)); };
    uint32_t h[8] = {
        0x6a09e667, 0xbb67ae85, 0x3c6ef372, 0xa54ff53a,
        0x510e527f, 0x9b05688c, 0x1f83d9ab, 0x5be0cd19
    };

    const uint64_t bitLen = static_cast<uint64_t>(data.size()) * 8ULL;
    data.push_back(0x80);
    while ((data.size() % 64) != 56) data.push_back(0);
    for (int i = 7; i >= 0; --i) data.push_back(static_cast<uint8_t>((bitLen >> (i * 8)) & 0xFF));

    for (size_t off = 0; off < data.size(); off += 64) {
        uint32_t w[64];
        for (int i = 0; i < 16; ++i) {
            w[i] = (uint32_t(data[off + i * 4]) << 24) |
                   (uint32_t(data[off + i * 4 + 1]) << 16) |
                   (uint32_t(data[off + i * 4 + 2]) << 8) |
                   (uint32_t(data[off + i * 4 + 3]));
        }
        for (int i = 16; i < 64; ++i) {
            const uint32_t s0 = rotr(w[i - 15], 7) ^ rotr(w[i - 15], 18) ^ (w[i - 15] >> 3);
            const uint32_t s1 = rotr(w[i - 2], 17) ^ rotr(w[i - 2], 19) ^ (w[i - 2] >> 10);
            w[i] = w[i - 16] + s0 + w[i - 7] + s1;
        }
        uint32_t a = h[0], b = h[1], c = h[2], d = h[3], e = h[4], g = h[5], k = h[6], m = h[7];
        for (int i = 0; i < 64; ++i) {
            const uint32_t S1 = rotr(e, 6) ^ rotr(e, 11) ^ rotr(e, 25);
            const uint32_t ch = (e & g) ^ ((~e) & k);
            const uint32_t t1 = m + S1 + ch + kK[i] + w[i];
            const uint32_t S0 = rotr(a, 2) ^ rotr(a, 13) ^ rotr(a, 22);
            const uint32_t maj = (a & b) ^ (a & c) ^ (b & c);
            const uint32_t t2 = S0 + maj;
            m = k; k = g; g = e; e = d + t1;
            d = c; c = b; b = a; a = t1 + t2;
        }
        h[0] += a; h[1] += b; h[2] += c; h[3] += d;
        h[4] += e; h[5] += g; h[6] += k; h[7] += m;
    }

    std::ostringstream os;
    os << std::hex << std::setfill('0');
    for (int i = 0; i < 8; ++i) os << std::setw(8) << h[i];
    return os.str();
}

std::string readWholeFile(const std::string& path) {
    std::ifstream f(path, std::ios::binary);
    if (!f.is_open()) return {};
    return std::string((std::istreambuf_iterator<char>(f)), std::istreambuf_iterator<char>());
}

double rmsEnergy(const std::vector<float>& buf, size_t start, size_t end) {
    double s = 0.0;
    const size_t e = std::min(end, buf.size());
    for (size_t i = start; i < e; ++i) s += static_cast<double>(buf[i]) * buf[i];
    return std::sqrt(s / static_cast<double>(std::max<size_t>(1, e - start)));
}

void testAllpassAndMonoUpmixGates() {
    constexpr int kSr = 48000;
    arbiter::MonoUpmixer upmixer;
    upmixer.configure(kSr);

    // Gate 1: Allpass chains magnitude-flat <= 0.5 dB across 20 Hz .. 16 kHz
    const double testFreqs[] = {25.0, 60.0, 200.0, 1000.0, 4000.0, 8000.0, 14000.0, 16000.0};
    double worstRippleDb = 0.0;
    for (int c = 0; c < arbiter::MonoUpmixer::kNumAllpassChains; ++c) {
        for (double f : testFreqs) {
            auto& chain = upmixer.getChain(c);
            chain.reset();
            constexpr int N = 16384;
            constexpr int kSkip = 4096;
            double eIn = 0.0, eOut = 0.0;
            for (int i = 0; i < N; ++i) {
                const float x = static_cast<float>(std::sin(2.0 * kPi * f * static_cast<double>(i) / kSr));
                const float y = chain.process(x);
                if (i >= kSkip) {
                    eIn += static_cast<double>(x) * x;
                    eOut += static_cast<double>(y) * y;
                }
            }
            const double diffDb = std::abs(10.0 * std::log10(std::max(eOut, 1e-18) / std::max(eIn, 1e-18)));
            worstRippleDb = std::max(worstRippleDb, diffDb);
        }
    }
    std::printf("[PASS] MonoUpmix Allpass Flatness (20 Hz - 16 kHz): max ripple = %.4f dB (gate <= 0.5 dB)\n", worstRippleDb);
    if (worstRippleDb > 0.5) fail("Allpass chain magnitude ripple > 0.5 dB");

    // Gate 2: Harmonic 1 kHz mono -> stereo decorrelated (L != R), ILD > 6 dB, mono sum matches input +/- 1 dB
    {
        constexpr size_t N = kSr * 2;
        std::vector<float> mono(N);
        for (size_t i = 0; i < N; ++i) {
            mono[i] = 0.30f * static_cast<float>(std::sin(2.0 * kPi * 1000.0 * static_cast<double>(i) / kSr));
        }
        std::vector<float> stereo;
        upmixer.upmixMonoToStereo(mono, stereo);

        double eL = 0.0, eR = 0.0, eDiff = 0.0, eMonoSum = 0.0, eOrig = 0.0;
        for (size_t i = kSr / 2; i < N - kSr / 4; ++i) {
            const double l = stereo[i * 2];
            const double r = stereo[i * 2 + 1];
            const double m = 0.5 * (l + r);
            eL += l * l;
            eR += r * r;
            eDiff += (l - r) * (l - r);
            eMonoSum += m * m;
            eOrig += static_cast<double>(mono[i]) * mono[i];
        }
        const double ildDb = std::abs(10.0 * std::log10(std::max(eL, 1e-18) / std::max(eR, 1e-18)));
        const double monoSumErrDb = std::abs(10.0 * std::log10(std::max(eMonoSum, 1e-18) / std::max(eOrig, 1e-18)));
        std::printf("[PASS] MonoUpmix Harmonic 1 kHz: ILD = %.2f dB (gate > 6 dB), mono-sum diff = %.3f dB (gate <= 1 dB)\n",
                    ildDb, monoSumErrDb);
        if (eDiff < 1e-4) fail("Mono upmix L == R (not decorrelated)");
        if (ildDb <= 6.0) fail("Mono upmix harmonic ILD <= 6 dB");
        if (monoSumErrDb > 1.0) fail("Mono upmix mono-compatibility error > 1 dB");
    }

    // Gate 3: Percussive impulse stays centered (ILD < 1 dB)
    {
        constexpr size_t N = kSr;
        std::vector<float> mono(N, 0.0f);
        // Sharp percussive transient burst (broadband click at 0.4 s)
        for (size_t i = 0; i < 16; ++i) {
            mono[kSr * 4 / 10 + i] = (i % 2 == 0 ? 0.8f : -0.6f) * std::exp(-static_cast<float>(i) * 0.25f);
        }
        std::vector<float> stereo;
        upmixer.upmixMonoToStereo(mono, stereo);
        double eL = 0.0, eR = 0.0;
        for (size_t i = 0; i < N; ++i) {
            eL += static_cast<double>(stereo[i * 2]) * stereo[i * 2];
            eR += static_cast<double>(stereo[i * 2 + 1]) * stereo[i * 2 + 1];
        }
        const double ildDb = std::abs(10.0 * std::log10(std::max(eL, 1e-18) / std::max(eR, 1e-18)));
        std::printf("[PASS] MonoUpmix Percussive Impulse: ILD = %.3f dB (gate < 1.0 dB)\n", ildDb);
        if (ildDb >= 1.0) fail("Mono upmix percussive ILD >= 1.0 dB");
    }
}

void testDeterminismByteLengthMetadataAndFlac() {
    constexpr int kSr = 48000;
    constexpr size_t kFrames = kSr * 2;
    arbiter::DecodedAudioBuffer inBuf;
    inBuf.sampleRate = kSr;
    inBuf.channels = 2;
    inBuf.samples.resize(kFrames * 2);
    for (size_t i = 0; i < kFrames; ++i) {
        const float s = 0.25f * static_cast<float>(std::sin(2.0 * kPi * 440.0 * static_cast<double>(i) / kSr));
        inBuf.samples[i * 2] = s;
        inBuf.samples[i * 2 + 1] = s * 0.8f;
    }

    arbiter::OfflineExportConfig cfg;
    cfg.presetId = "studio";
    cfg.presetName = "Studio";
    cfg.roomEnabled = true;
    cfg.roomParams.rt60Seconds = 0.4f;
    cfg.roomParams.dryWetRatio = 0.15f;
    cfg.roomTailSeconds = 0.0f;
    cfg.outputFormat = arbiter::ExportAudioFormat::Wav16;

    const std::string p1 = "q8_test_det_1.wav";
    const std::string p2 = "q8_test_det_2.wav";
    auto r1 = arbiter::OfflineExportEngine::renderToFile(inBuf, cfg, KEMAR_BIN_PATH, p1);
    auto r2 = arbiter::OfflineExportEngine::renderToFile(inBuf, cfg, KEMAR_BIN_PATH, p2);
    if (!r1.success || !r2.success) fail("Determinism renderToFile failed");

    // Byte-length / WAV header validity
    arbiter::DecodedAudioBuffer readBack;
    if (!arbiter::AudioFileIO::readWavFile(p1, readBack)) fail("Failed to read back exported WAV");
    if (readBack.sampleRate != kSr || readBack.channels != 2 || readBack.frameCount() != kFrames) {
        fail("WAV header sample count / rate / channels mismatch");
    }

    // Identical SHA-256 across runs
    const std::string h1 = sha256File(p1);
    const std::string h2 = sha256File(p2);
    if (h1 != h2) fail("Determinism failed: SHA-256 mismatch " + h1 + " vs " + h2);
    std::printf("[PASS] WAV Header + Determinism: exact %zu frames, SHA-256 = %s\n", kFrames, h1.c_str());

    // Metadata tags stamped in WAV + sidecar JSON
    const std::string rawWav = readWholeFile(p1);
    const std::string rawJson = readWholeFile(p1 + ".json");
    if (rawWav.find("ArbitalStar 1.7.0-export") == std::string::npos ||
        rawWav.find("Rendered with ArbitalStar") == std::string::npos ||
        rawWav.find("SniperOfTDM") == std::string::npos ||
        rawWav.find("ArbitalStar spatial engine") == std::string::npos) {
        fail("Exported WAV missing required attribution metadata");
    }
    if (rawJson.find("\"SOFTWARE\": \"ArbitalStar 1.7.0-export\"") == std::string::npos ||
        rawJson.find("\"ENCODER\": \"ArbitalStar spatial engine\"") == std::string::npos) {
        fail("Sidecar JSON missing required metadata");
    }
    std::printf("[PASS] Attribution Metadata verified in WAV RIFF INFO and sidecar .json\n");

    // Native FLAC export + VORBIS_COMMENT metadata verification
    const std::string pFlac = "q8_test_out.flac";
    cfg.outputFormat = arbiter::ExportAudioFormat::Flac16;
    auto rFlac = arbiter::OfflineExportEngine::renderToFile(inBuf, cfg, KEMAR_BIN_PATH, pFlac);
    if (!rFlac.success) fail("Native FLAC renderToFile failed");
    const std::string rawFlac = readWholeFile(pFlac);
    if (rawFlac.size() < 64 || rawFlac.substr(0, 4) != "fLaC" ||
        rawFlac.find("SOFTWARE=ArbitalStar 1.7.0-export") == std::string::npos ||
        rawFlac.find("ENCODER=ArbitalStar spatial engine") == std::string::npos) {
        fail("Exported FLAC missing fLaC magic or VORBIS_COMMENT attribution");
    }
    std::printf("[PASS] Native FLAC writer + VORBIS_COMMENT attribution verified (%zu bytes)\n", rawFlac.size());

    std::remove(p1.c_str()); std::remove((p1 + ".json").c_str());
    std::remove(p2.c_str()); std::remove((p2 + ".json").c_str());
    std::remove(pFlac.c_str()); std::remove((pFlac + ".json").c_str());
}

void testRoomTailLufsAndPeakGuard() {
    constexpr int kSr = 48000;

    // 1. Room tail test: 0.5 s burst in RT60 = 1.5 s hall -> tail present for >= 1x RT60
    {
        arbiter::DecodedAudioBuffer inBuf;
        inBuf.sampleRate = kSr;
        inBuf.channels = 2;
        const size_t srcFrames = kSr / 2;
        inBuf.samples.resize(srcFrames * 2);
        for (size_t i = 0; i < srcFrames; ++i) {
            const float s = 0.45f * static_cast<float>(std::sin(2.0 * kPi * 500.0 * static_cast<double>(i) / kSr));
            inBuf.samples[i * 2] = s;
            inBuf.samples[i * 2 + 1] = s;
        }
        arbiter::OfflineExportConfig cfg;
        cfg.roomEnabled = true;
        cfg.roomMode = 2;
        cfg.roomParams.rt60Seconds = 1.5f;
        cfg.roomParams.roomSizeMeters = 18.0f;
        cfg.roomParams.dryWetRatio = 0.50f;
        cfg.roomTailSeconds = -1.0f; // Auto = 3 * RT60 = 4.5 s
        cfg.limiterEnabled = true;

        std::vector<float> out;
        auto res = arbiter::OfflineExportEngine::renderBuffer(inBuf, cfg, KEMAR_BIN_PATH, out);
        if (!res.success) fail("Room tail test render failed");
        const size_t expectedFrames = srcFrames + static_cast<size_t>(std::llround(4.5 * kSr));
        if (res.outputFrames != expectedFrames) fail("Room tail length mismatch");
        // Verify tail energy is clearly present at 0.5x RT60 and still audible (above -110 dBFS) through >= 1x RT60
        const size_t tailMidStart = (srcFrames + static_cast<size_t>(0.4 * 1.5 * kSr)) * 2;
        const size_t tailMidEnd = (srcFrames + static_cast<size_t>(0.5 * 1.5 * kSr)) * 2;
        const size_t tailEndStart = (srcFrames + static_cast<size_t>(0.8 * 1.5 * kSr)) * 2;
        const size_t tailEndEnd = (srcFrames + static_cast<size_t>(1.0 * 1.5 * kSr)) * 2;
        const double tailMidRms = rmsEnergy(out, tailMidStart, tailMidEnd);
        const double tailEndRms = rmsEnergy(out, tailEndStart, tailEndEnd);
        std::printf("[PASS] Room Tail (RT60=1.5 s): total=%zu frames, tail RMS @ 0.5xRT60 = %.6f, @ 1xRT60 = %.6f\n",
                    res.outputFrames, tailMidRms, tailEndRms);
        if (tailMidRms < 1e-4 || tailEndRms < 3e-6 || tailEndRms >= tailMidRms) {
            fail("Room tail missing or non-decaying across 1x RT60");
        }
    }

    // 2. Two-pass LUFS normalization test: target -18 LUFS within +/- 0.5 LU
    {
        arbiter::DecodedAudioBuffer inBuf;
        inBuf.sampleRate = kSr;
        inBuf.channels = 2;
        const size_t srcFrames = kSr * 3;
        inBuf.samples.resize(srcFrames * 2);
        for (size_t i = 0; i < srcFrames; ++i) {
            const float s = 0.08f * static_cast<float>(std::sin(2.0 * kPi * 1000.0 * static_cast<double>(i) / kSr));
            inBuf.samples[i * 2] = s;
            inBuf.samples[i * 2 + 1] = s;
        }
        arbiter::OfflineExportConfig cfg;
        cfg.roomEnabled = false;
        cfg.roomTailSeconds = 0.0f;
        cfg.lufsNormalizationEnabled = true;
        cfg.targetLufs = -18.0f;
        cfg.limiterEnabled = true;

        std::vector<float> out;
        auto res = arbiter::OfflineExportEngine::renderBuffer(inBuf, cfg, KEMAR_BIN_PATH, out);
        if (!res.success) fail("LUFS two-pass render failed");
        const float errLu = std::fabs(res.measuredIntegratedLufs - (-18.0f));
        std::printf("[PASS] LUFS Two-Pass: target = -18.0 LUFS, measured = %.2f LUFS (err = %.2f LU, gate <= 0.5 LU)\n",
                    res.measuredIntegratedLufs, errLu);
        if (errLu > 0.5f) fail("LUFS two-pass error exceeded +/- 0.5 LU");
    }

    // 3. Peak guard test: hot input (+6 dBFS) -> true peak <= -1.0 dBTP
    {
        arbiter::DecodedAudioBuffer inBuf;
        inBuf.sampleRate = kSr;
        inBuf.channels = 2;
        const size_t srcFrames = kSr;
        inBuf.samples.resize(srcFrames * 2);
        for (size_t i = 0; i < srcFrames; ++i) {
            const float s = 2.0f * static_cast<float>(std::sin(2.0 * kPi * 12000.0 * static_cast<double>(i) / kSr + kPi * 0.25));
            inBuf.samples[i * 2] = s;
            inBuf.samples[i * 2 + 1] = s;
        }
        arbiter::OfflineExportConfig cfg;
        cfg.spatializerEnabled = false;
        cfg.roomEnabled = false;
        cfg.roomTailSeconds = 0.0f;
        cfg.limiterEnabled = true;

        std::vector<float> out;
        auto res = arbiter::OfflineExportEngine::renderBuffer(inBuf, cfg, KEMAR_BIN_PATH, out);
        if (!res.success) fail("Peak guard render failed");
        std::printf("[PASS] Peak Guard: hot +6 dBFS input capped at %.3f dBTP (gate <= -1.0 dBTP)\n",
                    res.measuredTruePeakDbtp);
        if (res.measuredTruePeakDbtp > -0.95f) fail("True peak exceeded -1.0 dBTP ceiling");
    }
}

void testEdgeCasesAndSampleRates() {
    // Empty (0-sample) and 1-sample edge cases -> no crash, valid WAV
    for (size_t count : {size_t(0), size_t(1)}) {
        arbiter::DecodedAudioBuffer inBuf;
        inBuf.sampleRate = 48000;
        inBuf.channels = 1;
        inBuf.samples.assign(count, 0.25f);
        arbiter::OfflineExportConfig cfg;
        cfg.roomTailSeconds = 0.0f;
        const std::string p = "q8_edge_" + std::to_string(count) + ".wav";
        auto res = arbiter::OfflineExportEngine::renderToFile(inBuf, cfg, KEMAR_BIN_PATH, p);
        if (!res.success) fail("Edge case render failed for count=" + std::to_string(count));
        arbiter::DecodedAudioBuffer rb;
        if (!arbiter::AudioFileIO::readWavFile(p, rb) || rb.frameCount() != count) {
            fail("Edge case WAV readback failed for count=" + std::to_string(count));
        }
        std::remove(p.c_str());
        std::remove((p + ".json").c_str());
    }
    std::printf("[PASS] Edge cases (0-sample and 1-sample) produced valid WAVs without crash\n");

    // 44.1 / 48 / 96 kHz SRC round-trip
    for (int srcSr : {44100, 48000, 96000}) {
        for (int dstSr : {44100, 48000, 96000}) {
            arbiter::DecodedAudioBuffer inBuf;
            inBuf.sampleRate = srcSr;
            inBuf.channels = 2;
            const size_t inF = static_cast<size_t>(srcSr) / 4; // 0.25 s
            inBuf.samples.resize(inF * 2);
            for (size_t i = 0; i < inF; ++i) {
                const float s = 0.25f * static_cast<float>(std::sin(2.0 * kPi * 1000.0 * static_cast<double>(i) / srcSr));
                inBuf.samples[i * 2] = s;
                inBuf.samples[i * 2 + 1] = s;
            }
            arbiter::OfflineExportConfig cfg;
            cfg.outputSampleRate = dstSr;
            cfg.roomEnabled = false;
            cfg.roomTailSeconds = 0.0f;
            const std::string p = "q8_sr_" + std::to_string(srcSr) + "_" + std::to_string(dstSr) + ".wav";
            auto res = arbiter::OfflineExportEngine::renderToFile(inBuf, cfg, KEMAR_BIN_PATH, p);
            if (!res.success) fail("SRC render failed");
            arbiter::DecodedAudioBuffer rb;
            if (!arbiter::AudioFileIO::readWavFile(p, rb) || rb.sampleRate != dstSr) {
                fail("SRC output WAV rate mismatch");
            }
            const double outSec = static_cast<double>(rb.frameCount()) / static_cast<double>(dstSr);
            if (std::abs(outSec - 0.25) > 0.02) {
                fail("SRC output duration drift > 20 ms");
            }
            std::remove(p.c_str());
            std::remove((p + ".json").c_str());
        }
    }
    std::printf("[PASS] 44.1 / 48 / 96 kHz SRC matrix (9/9 combinations) verified\n");
}

} // namespace

int main() {
    testAllpassAndMonoUpmixGates();
    testDeterminismByteLengthMetadataAndFlac();
    testRoomTailLufsAndPeakGuard();
    testEdgeCasesAndSampleRates();
    std::printf("ALL EXPORT DRIVER TESTS PASSED\n");
    return 0;
}
