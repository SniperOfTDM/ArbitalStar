#include "dsp/DspChain.h"
#include "dsp/dynamics/GainNode.h"
#include "dsp/dynamics/Limiter.h"
#include "dsp/dynamics/NormalizerNode.h"
#include "dsp/eq/BiquadFilter.h"
#include "dsp/eq/EqualizerNode.h"
#include "dsp/spatial/HrtfDatabase.h"
#include "dsp/spatial/SpatializerNode.h"
#include "player/RingAudioBuffer.h"

#include <algorithm>
#include <atomic>
#include <cmath>
#include <complex>
#include <cstdint>
#include <cstdlib>
#include <cstring>
#include <fstream>
#include <iostream>
#include <memory>
#include <new>
#include <string>
#include <thread>
#include <vector>

#ifndef KEMAR_BIN_PATH
#define KEMAR_BIN_PATH "app/src/main/assets/hrtf/kemar_full.bin"
#endif

namespace {
// Creates a valid synthetic 256-tap 48 kHz HRTF binary file for host-side external-loader & 256-tap tests.
std::string createSynthetic256TapHrtf() {
    const std::string path = "synthetic_256tap_test.bin";
    constexpr uint32_t kIrLen = 256;
    constexpr uint32_t kSr = 48000;
    struct Dir { float el; float az; };
    const Dir dirs[] = {
        {0.0f, 0.0f}, {0.0f, 45.0f}, {0.0f, 90.0f}, {0.0f, 135.0f},
        {0.0f, 180.0f}, {0.0f, 225.0f}, {0.0f, 270.0f}, {0.0f, 315.0f},
        {60.0f, 0.0f}, {90.0f, 0.0f}, {-60.0f, 0.0f}, {-90.0f, 0.0f}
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
        float azRad = dirs[i].az * 3.14159265f / 180.0f;
        float elRad = dirs[i].el * 3.14159265f / 180.0f;
        float lat = std::cos(elRad) * std::sin(azRad); // +1 right, -1 left
        int delayL = 24 + static_cast<int>(std::round(lat * 14.0f));
        int delayR = 24 - static_cast<int>(std::round(lat * 14.0f));
        float gainL = 0.60f - 0.38f * lat;
        float gainR = 0.60f + 0.38f * lat;
        irL[delayL] = static_cast<int16_t>(gainL * 24000.0f);
        irR[delayR] = static_cast<int16_t>(gainR * 24000.0f);
        // Add a realistic 256-tap torso reflection at tap ~170 to exercise full 256-tap FIR
        irL[170] = static_cast<int16_t>(gainL * 3200.0f);
        irR[174] = static_cast<int16_t>(gainR * 3200.0f);
        out.write(reinterpret_cast<const char*>(&dirs[i].el), 4);
        out.write(reinterpret_cast<const char*>(&dirs[i].az), 4);
        out.write(reinterpret_cast<const char*>(irL.data()), kIrLen * sizeof(int16_t));
        out.write(reinterpret_cast<const char*>(irR.data()), kIrLen * sizeof(int16_t));
    }
    out.close();
    return path;
}
} // namespace

#if !defined(__SANITIZE_ADDRESS__) && !defined(__SANITIZE_THREAD__)
namespace {
std::atomic<bool> gTrapHeapAllocs{false};
std::atomic<int> gHeapAllocCount{0};
} // namespace

void* operator new(std::size_t size) {
    if (gTrapHeapAllocs.load(std::memory_order_relaxed)) {
        gHeapAllocCount.fetch_add(1, std::memory_order_relaxed);
    }
    if (void* p = std::malloc(size == 0 ? 1 : size)) return p;
    throw std::bad_alloc();
}

void* operator new[](std::size_t size) {
    if (gTrapHeapAllocs.load(std::memory_order_relaxed)) {
        gHeapAllocCount.fetch_add(1, std::memory_order_relaxed);
    }
    if (void* p = std::malloc(size == 0 ? 1 : size)) return p;
    throw std::bad_alloc();
}

void operator delete(void* p) noexcept { std::free(p); }
void operator delete[](void* p) noexcept { std::free(p); }
void operator delete(void* p, std::size_t) noexcept { std::free(p); }
void operator delete[](void* p, std::size_t) noexcept { std::free(p); }
#endif

namespace {

constexpr double kPi = 3.14159265358979323846;

int gFailures = 0;

void expect(bool cond, const std::string& msg) {
    if (!cond) {
        std::cerr << "[FAIL] " << msg << "\n";
        ++gFailures;
    }
}

double magnitudeDbAtFreq(const arbiter::BiquadFilter& filter, double sampleRate, double freqHz) {
    float b0, b1, b2, a1, a2;
    filter.getCoefficients(b0, b1, b2, a1, a2);
    const double w = 2.0 * kPi * freqHz / sampleRate;
    const std::complex<double> z1(std::cos(-w), std::sin(-w));
    const std::complex<double> z2(std::cos(-2.0 * w), std::sin(-2.0 * w));
    const std::complex<double> num = static_cast<double>(b0) + static_cast<double>(b1) * z1 + static_cast<double>(b2) * z2;
    const std::complex<double> den = 1.0 + static_cast<double>(a1) * z1 + static_cast<double>(a2) * z2;
    return 20.0 * std::log10(std::abs(num / den));
}

// -----------------------------------------------------------------------------
// 1. Biquad coefficients & EqualizerNode gain accuracy
// -----------------------------------------------------------------------------
void testBiquadAndEqualizer() {
    std::cout << "Running testBiquadAndEqualizer...\n";
    constexpr float kSr = 48000.0f;
    constexpr float kBandFreqs[5] = {60.0f, 230.0f, 910.0f, 3600.0f, 14000.0f};
    constexpr float kTestGains[3] = {-6.0f, 0.0f, +6.0f};

    // Analytic transfer-function check at every band center frequency
    for (float freq : kBandFreqs) {
        for (float targetDb : kTestGains) {
            arbiter::BiquadFilter f;
            f.setPeakingEQ(kSr, freq, targetDb, 1.0f);
            double actualDb = magnitudeDbAtFreq(f, kSr, freq);
            expect(std::abs(actualDb - targetDb) < 0.05,
                   "Biquad gain mismatch at " + std::to_string(freq) + " Hz for target " +
                       std::to_string(targetDb) + " dB (got " + std::to_string(actualDb) + " dB)");
        }
    }

    // Time-domain stereo sine RMS check through EqualizerNode
    {
        arbiter::EqualizerNode eq;
        eq.configure(48000, 2);
        eq.setBandGain(2, 6.0f); // 910 Hz +6 dB

        constexpr int kFrames = 48000;
        std::vector<float> buf(kFrames * 2);
        for (int i = 0; i < kFrames; ++i) {
            float s = 0.25f * std::sin(2.0f * static_cast<float>(kPi) * 910.0f * static_cast<float>(i) / kSr);
            buf[i * 2] = s;
            buf[i * 2 + 1] = s;
        }
        eq.process(buf.data(), kFrames, 2);

        double sumSqIn = 0.0;
        double sumSqL = 0.0;
        double sumSqR = 0.0;
        // Measure steady state (second half)
        for (int i = kFrames / 2; i < kFrames; ++i) {
            float ref = 0.25f * std::sin(2.0f * static_cast<float>(kPi) * 910.0f * static_cast<float>(i) / kSr);
            float l = buf[i * 2];
            float r = buf[i * 2 + 1];
            expect(std::isfinite(l) && std::isfinite(r), "EQ produced non-finite output");
            sumSqIn += static_cast<double>(ref) * ref;
            sumSqL += static_cast<double>(l) * l;
            sumSqR += static_cast<double>(r) * r;
        }
        double measuredDbL = 10.0 * std::log10(sumSqL / sumSqIn);
        double measuredDbR = 10.0 * std::log10(sumSqR / sumSqIn);
        expect(std::abs(measuredDbL - 6.0) < 0.15,
               "EqualizerNode L gain at 910 Hz expected ~6.0 dB, got " + std::to_string(measuredDbL));
        expect(std::abs(measuredDbR - 6.0) < 0.15,
               "EqualizerNode R gain at 910 Hz expected ~6.0 dB, got " + std::to_string(measuredDbR));
    }

    // Flat 0 dB EQ should be unity gain
    {
        arbiter::EqualizerNode eq;
        eq.configure(48000, 2);
        constexpr int kFrames = 2048;
        std::vector<float> buf(kFrames * 2);
        std::vector<float> orig(kFrames * 2);
        for (int i = 0; i < kFrames; ++i) {
            float s = 0.4f * std::sin(2.0f * static_cast<float>(kPi) * 1000.0f * static_cast<float>(i) / kSr);
            buf[i * 2] = orig[i * 2] = s;
            buf[i * 2 + 1] = orig[i * 2 + 1] = -s;
        }
        eq.process(buf.data(), kFrames, 2);
        float maxDiff = 0.0f;
        for (size_t i = 0; i < buf.size(); ++i) {
            maxDiff = std::max(maxDiff, std::abs(buf[i] - orig[i]));
        }
        expect(maxDiff < 1e-4f, "Flat 0 dB EQ altered signal (maxDiff=" + std::to_string(maxDiff) + ")");
    }
}

// -----------------------------------------------------------------------------
// 2. Limiter ceiling safety & Audio Glaze DC blocker
// -----------------------------------------------------------------------------
void testLimiterCeiling() {
    std::cout << "Running testLimiterCeiling...\n";
    constexpr float kCeiling = 0.985f;
    constexpr int kSr = 48000;

    for (bool glaze : {false, true}) {
        arbiter::Limiter limiter;
        limiter.configure(kSr, 2);
        limiter.setAudioGlazeEnabled(glaze);

        // Hot +12 dBFS sine + sudden +20 dBFS impulse spikes
        constexpr int kFrames = 16384;
        std::vector<float> buf(kFrames * 2);
        for (int i = 0; i < kFrames; ++i) {
            float s = 4.0f * std::sin(2.0f * static_cast<float>(kPi) * 80.0f * static_cast<float>(i) / static_cast<float>(kSr));
            if (i == 500 || i == 4000 || i == 9000) {
                s = (i == 4000) ? -10.0f : 10.0f;
            }
            buf[i * 2] = s;
            buf[i * 2 + 1] = -s;
        }

        limiter.process(buf.data(), kFrames, 2);

        float maxAbs = 0.0f;
        for (float v : buf) {
            expect(std::isfinite(v), "Limiter produced non-finite sample");
            maxAbs = std::max(maxAbs, std::abs(v));
        }
        expect(maxAbs <= kCeiling + 1e-4f,
               std::string("Limiter exceeded ceiling (glaze=") + (glaze ? "on" : "off") +
                   ", maxAbs=" + std::to_string(maxAbs) + ")");
    }

    // Verify 18 Hz DC blocker strips constant DC offset when Audio Glaze is ON
    {
        arbiter::Limiter limiter;
        limiter.configure(kSr, 2);
        limiter.setAudioGlazeEnabled(true);
        constexpr int kFrames = kSr; // 1 second
        std::vector<float> buf(kFrames * 2, 0.5f);
        limiter.process(buf.data(), kFrames, 2);

        float tailDc = std::abs(buf[(kFrames - 1) * 2]);
        expect(tailDc < 0.02f, "Audio Glaze DC blocker did not attenuate DC offset (tailDc=" + std::to_string(tailDc) + ")");
    }
}

// -----------------------------------------------------------------------------
// 3. HRTF exact-point match, lateralization physics & interpolation
// -----------------------------------------------------------------------------
void testHrtfDatabase() {
    std::cout << "Running testHrtfDatabase...\n";

    arbiter::HrtfDatabase db;
    bool loaded = db.loadFromFile(KEMAR_BIN_PATH);
    expect(loaded, std::string("Failed to load KEMAR dataset from ") + KEMAR_BIN_PATH);
    if (!loaded) return;

    expect(db.getSampleRate() == 48000, "Expected 48 kHz KEMAR sample rate");

    // Read raw binary header & entries directly to verify exact measured points match
    std::ifstream raw(KEMAR_BIN_PATH, std::ios::binary);
    expect(raw.is_open(), "Failed to open KEMAR file for ground-truth check");
    uint32_t entryCount = 0, irLength = 0, sampleRate = 0;
    raw.read(reinterpret_cast<char*>(&entryCount), 4);
    raw.read(reinterpret_cast<char*>(&irLength), 4);
    raw.read(reinterpret_cast<char*>(&sampleRate), 4);
    expect(entryCount == 710, "Expected 710 KEMAR directions, got " + std::to_string(entryCount));
    expect(irLength == 128, "Expected 128-tap KEMAR HRIR, got " + std::to_string(irLength));

    std::vector<int16_t> rawL(irLength), rawR(irLength);
    std::vector<float> interpL(irLength), interpR(irLength);
    constexpr float kScale = 1.0f / 32768.0f;

    // Spot-check 20 spread-out exact measured directions across the full sphere
    int checked = 0;
    for (uint32_t idx = 0; idx < entryCount; ++idx) {
        float elDeg = 0.0f, azDeg = 0.0f;
        raw.read(reinterpret_cast<char*>(&elDeg), 4);
        raw.read(reinterpret_cast<char*>(&azDeg), 4);
        raw.read(reinterpret_cast<char*>(rawL.data()), static_cast<std::streamsize>(irLength * sizeof(int16_t)));
        raw.read(reinterpret_cast<char*>(rawR.data()), static_cast<std::streamsize>(irLength * sizeof(int16_t)));

        if (idx % 35 == 0) {
            db.getInterpolatedHrir(azDeg, elDeg, interpL.data(), interpR.data(), static_cast<int>(irLength), 48000);
            float maxErr = 0.0f;
            for (uint32_t k = 0; k < irLength; ++k) {
                maxErr = std::max(maxErr, std::abs(interpL[k] - rawL[k] * kScale));
                maxErr = std::max(maxErr, std::abs(interpR[k] - rawR[k] * kScale));
            }
            expect(maxErr < 1e-5f,
                   "Exact measured HRIR mismatch at az=" + std::to_string(azDeg) +
                       ", el=" + std::to_string(elDeg) + " (maxErr=" + std::to_string(maxErr) + ")");
            ++checked;
        }
    }
    expect(checked >= 20, "Expected to verify at least 20 measured KEMAR directions");

    // Lateralization physics: +90 deg (right) should have higher right-ear energy than left-ear; 270 deg opposite
    auto energy = [](const std::vector<float>& v) {
        double e = 0.0;
        for (float x : v) e += static_cast<double>(x) * x;
        return e;
    };
    db.getInterpolatedHrir(90.0f, 0.0f, interpL.data(), interpR.data(), 128, 48000);
    expect(energy(interpR) > energy(interpL), "Expected right ear louder than left at +90 deg azimuth");

    db.getInterpolatedHrir(270.0f, 0.0f, interpL.data(), interpR.data(), 128, 48000);
    expect(energy(interpL) > energy(interpR), "Expected left ear louder than right at 270 deg (-90 deg) azimuth");

    // Off-grid interpolation & 44.1 kHz resampling should be finite and non-zero
    db.getInterpolatedHrir(37.5f, 17.2f, interpL.data(), interpR.data(), 128, 44100);
    for (int k = 0; k < 128; ++k) {
        expect(std::isfinite(interpL[k]) && std::isfinite(interpR[k]), "Off-grid resampled HRIR contained NaN/Inf");
    }
    expect(energy(interpL) > 1e-4 && energy(interpR) > 1e-4, "Off-grid resampled HRIR had unexpectedly low energy");

    // Verify dynamic 256-tap external dataset loads, zero-pads cleanly, & lateralizes accurately
    const std::string ext256Path = createSynthetic256TapHrtf();
    arbiter::HrtfDatabase extDb;
    bool extLoaded = extDb.loadFromFile(ext256Path.c_str());
    expect(extLoaded, "Failed to load synthetic 256-tap external HRTF");
    if (extLoaded) {
        expect(extDb.getIrLength() == 256, "Expected 256-tap IR length on external HRTF");
        std::vector<float> extL(256), extR(256);
        extDb.getInterpolatedHrir(90.0f, 0.0f, extL.data(), extR.data(), 256, 48000);
        expect(energy(extR) > energy(extL), "256-tap external: expected right ear louder than left at +90 deg");
        extDb.getInterpolatedHrir(270.0f, 0.0f, extL.data(), extR.data(), 256, 48000);
        expect(energy(extL) > energy(extR), "256-tap external: expected left ear louder than right at 270 deg");
        // Verify 256-tap tail reflection (> tap 128) is preserved!
        double tailEnergy = 0.0;
        for (int k = 128; k < 256; ++k) tailEnergy += static_cast<double>(extR[k]) * extR[k];
        expect(tailEnergy > 1e-4, "256-tap external: tail beyond tap 128 was dropped");
    }
}

// -----------------------------------------------------------------------------
// 4. SpatializerNode crossfade continuity (no click / step discontinuities)
// -----------------------------------------------------------------------------
void testSpatializerCrossfades() {
    std::cout << "Running testSpatializerCrossfades...\n";

    constexpr int kSr = 48000;
    constexpr int kBlock = 256;
    constexpr float kFreq = 440.0f;
    constexpr float kAmp = 0.25f;

    arbiter::SpatializerNode node;
    bool ok = node.initFromFile(KEMAR_BIN_PATH, kBlock, kSr);
    expect(ok, "SpatializerNode::initFromFile failed");
    if (!ok) return;
    const std::string ext256Path = createSynthetic256TapHrtf();
    expect(node.loadExternalHrtfFile(ext256Path.c_str()), "SpatializerNode::loadExternalHrtfFile(256-tap) failed");
    node.useBuiltInHrtf();

    node.configure(kSr, 2);
    node.setAudioGlazeEnabled(true);
    node.setSphericalPosition(0.0f, 0.0f, 1.5f);
    node.setSpatializerEnabled(true);

    std::vector<float> buf(kBlock * 2);
    std::vector<float> outL;
    std::vector<float> outR;
    constexpr int kTotalBlocks = 80; // ~426 ms
    outL.reserve(kTotalBlocks * kBlock);
    outR.reserve(kTotalBlocks * kBlock);

    int sampleIndex = 0;
    for (int b = 0; b < kTotalBlocks; ++b) {
        // Trigger abrupt real-world transitions mid-stream
        if (b == 15) node.setSphericalPosition(90.0f, 0.0f, 1.5f);
        if (b == 24) node.setWideStereoEnabled(false); // switch Wide 3D -> Point 8D
        if (b == 30) node.setSphericalPosition(180.0f, 60.0f, 1.8f);
        if (b == 36) node.setHrtfDataset(1); // live click-free swap 128-tap KEMAR -> 256-tap external
        if (b == 40) node.setRoomMode(2);    // Studio -> Hall externalizer
        if (b == 42) node.setEnhancedElevationEnabled(true);
        if (b == 45) node.setBassAnchorEnabled(true); // live click-free Bass Anchor ON
        if (b == 48) node.setStereoSpreadDeg(45.0f);  // continuous spread widening
        if (b == 52) node.setSpatializerEnabled(false); // bypass fade-out
        if (b == 56) node.setRoomMode(0);    // Hall -> Dry
        if (b == 60) node.useBuiltInHrtf();  // swap back 256-tap -> 128-tap KEMAR
        if (b == 64) node.setSpatializerEnabled(true);  // bypass fade-in
        if (b == 70) {
            node.setRoomMode(1);
            node.setRoomSize(1.35f);
            node.setRoomDamping(0.28f);
            node.setBassAnchorEnabled(false);
        }

        for (int i = 0; i < kBlock; ++i) {
            float s = kAmp * std::sin(2.0f * static_cast<float>(kPi) * kFreq *
                                      static_cast<float>(sampleIndex++) / static_cast<float>(kSr));
            buf[i * 2] = s;
            buf[i * 2 + 1] = s;
        }
        node.process(buf.data(), kBlock, 2);

        for (int i = 0; i < kBlock; ++i) {
            expect(std::isfinite(buf[i * 2]) && std::isfinite(buf[i * 2 + 1]),
                   "SpatializerNode produced non-finite sample");
            outL.push_back(buf[i * 2]);
            outR.push_back(buf[i * 2 + 1]);
        }
    }

    // Ignore initial 1-block startup transient; check sample-to-sample derivative across all transitions
    float maxStepL = 0.0f;
    float maxStepR = 0.0f;
    for (size_t i = kBlock + 1; i < outL.size(); ++i) {
        maxStepL = std::max(maxStepL, std::abs(outL[i] - outL[i - 1]));
        maxStepR = std::max(maxStepR, std::abs(outR[i] - outR[i - 1]));
    }

    // A 440 Hz @ 48 kHz sine has max per-sample delta ~ 0.058 * amp; a hard click would jump > 0.25+
    expect(maxStepL < 0.12f, "Discontinuity/click detected on Left channel (maxStepL=" + std::to_string(maxStepL) + ")");
    expect(maxStepR < 0.12f, "Discontinuity/click detected on Right channel (maxStepR=" + std::to_string(maxStepR) + ")");
    std::cout << "  maxStepL=" << maxStepL << "  maxStepR=" << maxStepR << "\n";
}

// -----------------------------------------------------------------------------
// 5. Real-time zero-allocation audio callback proof
// -----------------------------------------------------------------------------
void testZeroAllocAudioCallback() {
    std::cout << "Running testZeroAllocAudioCallback...\n";
    constexpr int kSr = 48000;
    constexpr int kBlock = 256;

    arbiter::DspChain chain;
    auto gain = std::make_unique<arbiter::GainNode>();
    auto eq = std::make_unique<arbiter::EqualizerNode>();
    auto spatial = std::make_unique<arbiter::SpatializerNode>();
    auto norm = std::make_unique<arbiter::NormalizerNode>();
    auto limiter = std::make_unique<arbiter::Limiter>();

    auto* gainPtr = gain.get();
    auto* eqPtr = eq.get();
    auto* spatialPtr = spatial.get();
    auto* normPtr = norm.get();
    auto* limiterPtr = limiter.get();

    expect(spatialPtr->initFromFile(KEMAR_BIN_PATH, kBlock, kSr), "ZeroAlloc: HRTF load failed");
    chain.addNode(std::move(gain));
    chain.addNode(std::move(eq));
    chain.addNode(std::move(spatial));
    chain.addNode(std::move(norm));
    chain.addNode(std::move(limiter));
    chain.configureAll(kSr, 2);

    eqPtr->setEnabled(true);
    eqPtr->setBandGain(0, 4.0f);
    eqPtr->setBandGain(4, 3.0f);
    spatialPtr->setSpatializerEnabled(true);
    spatialPtr->setEnhancedElevationEnabled(true);
    normPtr->setEnabled(true);
    limiterPtr->setAudioGlazeEnabled(true);

    std::vector<float> buf(kBlock * 2, 0.0f);

#if !defined(__SANITIZE_ADDRESS__) && !defined(__SANITIZE_THREAD__)
    gHeapAllocCount.store(0, std::memory_order_relaxed);
    gTrapHeapAllocs.store(true, std::memory_order_release);
#endif

    for (int b = 0; b < 400; ++b) {
        float az = static_cast<float>((b * 7) % 360);
        float el = 60.0f * std::sin(static_cast<float>(b) * 0.08f);
        spatialPtr->setSphericalPosition(az, el, 1.4f);
        spatialPtr->setStereoSpreadDeg(static_cast<float>((b * 3) % 60));
        spatialPtr->setRoomMode(b % 3);
        spatialPtr->setRoomSize(0.75f + 0.02f * static_cast<float>(b % 50));
        spatialPtr->setRoomDamping(0.20f + 0.01f * static_cast<float>(b % 30));
        spatialPtr->setBassAnchorEnabled((b % 30) < 15);
        gainPtr->setVolume(0.85f);
        for (int i = 0; i < kBlock; ++i) {
            float s = 0.25f * std::sin(2.0f * static_cast<float>(kPi) * 330.0f * static_cast<float>(b * kBlock + i) / static_cast<float>(kSr));
            buf[i * 2] = s;
            buf[i * 2 + 1] = s;
        }
        chain.process(buf.data(), kBlock, 2);
    }

#if !defined(__SANITIZE_ADDRESS__) && !defined(__SANITIZE_THREAD__)
    gTrapHeapAllocs.store(false, std::memory_order_release);
    int allocs = gHeapAllocCount.load(std::memory_order_relaxed);
    expect(allocs == 0, "Audio callback performed " + std::to_string(allocs) + " heap allocation(s)!");
    std::cout << "  audio-thread heap allocations = " << allocs << "\n";
#else
    std::cout << "  (sanitizer build: allocation trap bypassed, sanitizer active)\n";
#endif
}

// -----------------------------------------------------------------------------
// 6. Extreme settings (all EQ +12 dB + Spatial + Audio Glaze on 0 dBFS hot track)
// -----------------------------------------------------------------------------
void testExtremeSettingsHeadroom() {
    std::cout << "Running testExtremeSettingsHeadroom...\n";
    constexpr int kSr = 48000;
    constexpr int kBlock = 256;

    arbiter::DspChain chain;
    auto eq = std::make_unique<arbiter::EqualizerNode>();
    auto spatial = std::make_unique<arbiter::SpatializerNode>();
    auto norm = std::make_unique<arbiter::NormalizerNode>();
    auto limiter = std::make_unique<arbiter::Limiter>();

    expect(spatial->initFromFile(KEMAR_BIN_PATH, kBlock, kSr), "Extreme: HRTF load failed");
    for (int b = 0; b < 5; ++b) eq->setBandGain(b, 12.0f);
    eq->setEnabled(true);
    spatial->setSpatializerEnabled(true);
    spatial->setEnhancedElevationEnabled(true);
    spatial->setWideStereoEnabled(true);
    spatial->setRoomMode(2); // Hall mode worst-case reflections + feedback
    spatial->setSphericalPosition(45.0f, 80.0f, 0.25f);
    norm->setEnabled(true);
    limiter->setAudioGlazeEnabled(true);

    chain.addNode(std::move(eq));
    chain.addNode(std::move(spatial));
    chain.addNode(std::move(norm));
    chain.addNode(std::move(limiter));
    chain.configureAll(kSr, 2);

    std::vector<float> buf(kBlock * 2);
    float maxAbs = 0.0f;
    for (int b = 0; b < 120; ++b) {
        for (int i = 0; i < kBlock; ++i) {
            float t = static_cast<float>(b * kBlock + i) / static_cast<float>(kSr);
            float hot = 0.99f * std::sin(2.0f * static_cast<float>(kPi) * 60.0f * t)
                      + 0.70f * std::sin(2.0f * static_cast<float>(kPi) * 910.0f * t)
                      + 0.50f * std::sin(2.0f * static_cast<float>(kPi) * 8000.0f * t);
            buf[i * 2] = std::clamp(hot, -1.0f, 1.0f);
            buf[i * 2 + 1] = std::clamp(-hot, -1.0f, 1.0f);
        }
        chain.process(buf.data(), kBlock, 2);
        for (float v : buf) {
            expect(std::isfinite(v), "Extreme settings produced NaN/Inf");
            maxAbs = std::max(maxAbs, std::abs(v));
        }
    }
    expect(maxAbs <= 0.986f, "Extreme settings exceeded limiter ceiling (maxAbs=" + std::to_string(maxAbs) + ")");
    std::cout << "  extreme peak = " << maxAbs << "\n";
}

// -----------------------------------------------------------------------------
// 7. Orb extremes (zenith +90, nadir -90, distance 0.01m, rapid pole jumps)
// -----------------------------------------------------------------------------
void testOrbExtremesNoPops() {
    std::cout << "Running testOrbExtremesNoPops...\n";
    constexpr int kSr = 48000;
    constexpr int kBlock = 256;

    arbiter::SpatializerNode node;
    expect(node.initFromFile(KEMAR_BIN_PATH, kBlock, kSr), "OrbExtremes: HRTF load failed");
    node.configure(kSr, 2);
    node.setSpatializerEnabled(true);
    node.setEnhancedElevationEnabled(true);
    node.setAudioGlazeEnabled(true);

    std::vector<float> buf(kBlock * 2);
    float prevL = 0.0f, prevR = 0.0f;
    float maxStep = 0.0f;

    const float poses[][3] = {
        {0.0f, 90.0f, 0.01f},
        {180.0f, 90.0f, 0.05f},
        {270.0f, -90.0f, 0.01f},
        {90.0f, -89.5f, 0.2f},
        {0.0f, 89.9f, 3.0f},
        {359.0f, 0.0f, 0.01f}
    };

    int sampleIndex = 0;
    for (int b = 0; b < 90; ++b) {
        if (b % 15 == 0) {
            int p = (b / 15) % 6;
            node.setSphericalPosition(poses[p][0], poses[p][1], poses[p][2]);
        }
        for (int i = 0; i < kBlock; ++i) {
            float s = 0.25f * std::sin(2.0f * static_cast<float>(kPi) * 440.0f *
                                       static_cast<float>(sampleIndex++) / static_cast<float>(kSr));
            buf[i * 2] = s;
            buf[i * 2 + 1] = s;
        }
        node.process(buf.data(), kBlock, 2);
        for (int i = 0; i < kBlock; ++i) {
            float l = buf[i * 2];
            float r = buf[i * 2 + 1];
            expect(std::isfinite(l) && std::isfinite(r), "Orb extreme produced NaN/Inf");
            if (b > 1) {
                maxStep = std::max(maxStep, std::max(std::abs(l - prevL), std::abs(r - prevR)));
            }
            prevL = l;
            prevR = r;
        }
    }
    expect(maxStep < 0.14f, "Pop detected during extreme pole/distance jumps (maxStep=" + std::to_string(maxStep) + ")");
    std::cout << "  pole-extreme maxStep = " << maxStep << "\n";
}

// -----------------------------------------------------------------------------
// 8. Normalizer silence & quiet noise floor (no gain pumping)
// -----------------------------------------------------------------------------
void testNormalizerSilenceNoPump() {
    std::cout << "Running testNormalizerSilenceNoPump...\n";
    constexpr int kSr = 48000;
    arbiter::NormalizerNode norm;
    norm.configure(kSr, 2);
    norm.setEnabled(true);

    // 1 second of near-silence noise floor (~ -50 dBFS = 0.003)
    std::vector<float> buf(kSr * 2);
    for (int i = 0; i < kSr; ++i) {
        float s = 0.003f * std::sin(2.0f * static_cast<float>(kPi) * 1000.0f * static_cast<float>(i) / static_cast<float>(kSr));
        buf[i * 2] = s;
        buf[i * 2 + 1] = s;
    }
    norm.process(buf.data(), kSr, 2);

    float maxNoise = 0.0f;
    for (float v : buf) {
        expect(std::isfinite(v), "Normalizer produced non-finite sample on silence");
        maxNoise = std::max(maxNoise, std::abs(v));
    }
    // Should stay right around 0.003 (unity), never pumped up to 0.003 * 2.15 = 0.00645
    expect(maxNoise < 0.0038f, "Normalizer pumped noise floor during silence (maxNoise=" + std::to_string(maxNoise) + ")");
}

// -----------------------------------------------------------------------------
// 9. Concurrent UI-writer + Audio-reader lock-free stress test (verified by TSan)
// -----------------------------------------------------------------------------
void testConcurrentLockFreeSafety() {
    std::cout << "Running testConcurrentLockFreeSafety...\n";
    constexpr int kSr = 48000;
    constexpr int kBlock = 256;

    arbiter::DspChain chain;
    auto gain = std::make_unique<arbiter::GainNode>();
    auto eq = std::make_unique<arbiter::EqualizerNode>();
    auto spatial = std::make_unique<arbiter::SpatializerNode>();
    auto norm = std::make_unique<arbiter::NormalizerNode>();
    auto limiter = std::make_unique<arbiter::Limiter>();

    auto* gainPtr = gain.get();
    auto* eqPtr = eq.get();
    auto* spatialPtr = spatial.get();
    auto* normPtr = norm.get();
    auto* limiterPtr = limiter.get();

    expect(spatialPtr->initFromFile(KEMAR_BIN_PATH, kBlock, kSr), "TSan: HRTF load failed");
    chain.addNode(std::move(gain));
    chain.addNode(std::move(eq));
    chain.addNode(std::move(spatial));
    chain.addNode(std::move(norm));
    chain.addNode(std::move(limiter));
    chain.configureAll(kSr, 2);

    std::atomic<bool> done{false};
    std::thread uiThread([&]() {
        int iter = 0;
        while (!done.load(std::memory_order_acquire)) {
            float az = static_cast<float>((iter * 13) % 360);
            float el = static_cast<float>(((iter * 5) % 160) - 80);
            spatialPtr->setSphericalPosition(az, el, 1.2f);
            spatialPtr->setSpatializerEnabled((iter % 17) != 0);
            spatialPtr->setEnhancedElevationEnabled((iter % 9) == 0);
            spatialPtr->setWideStereoEnabled((iter % 7) != 0);
            spatialPtr->setRoomMode(iter % 3);
            spatialPtr->setHrtfDataset(iter % 2);
            eqPtr->setEnabled((iter % 5) != 0);
            eqPtr->setBandGain(iter % 5, static_cast<float>((iter % 11) - 5));
            gainPtr->setVolume(0.8f);
            gainPtr->setBalance(static_cast<float>((iter % 3) - 1) * 0.25f);
            normPtr->setEnabled((iter % 4) == 0);
            limiterPtr->setAudioGlazeEnabled((iter % 3) != 0);
            ++iter;
        }
    });

    std::vector<float> buf(kBlock * 2, 0.2f);
    for (int b = 0; b < 300; ++b) {
        for (int i = 0; i < kBlock; ++i) {
            float s = 0.25f * std::sin(2.0f * static_cast<float>(kPi) * 440.0f * static_cast<float>(i) / static_cast<float>(kSr));
            buf[i * 2] = s;
            buf[i * 2 + 1] = -s;
        }
        chain.process(buf.data(), kBlock, 2);
        for (float v : buf) {
            expect(std::isfinite(v), "Concurrent audio callback produced non-finite sample");
        }
    }

    done.store(true, std::memory_order_release);
    uiThread.join();
}

// -----------------------------------------------------------------------------
// 10. Dual-Source Stereo Binaural separation & 4-tap room energy check
// -----------------------------------------------------------------------------
void testDualSourceStereoSeparation() {
    std::cout << "Running testDualSourceStereoSeparation...\n";
    constexpr int kSr = 48000;
    constexpr int kBlock = 256;

    arbiter::SpatializerNode node;
    expect(node.initFromFile(KEMAR_BIN_PATH, kBlock, kSr), "DualStereo: KEMAR load failed");
    const std::string ext256Path = createSynthetic256TapHrtf();
    expect(node.loadExternalHrtfFile(ext256Path.c_str()), "DualStereo: external 256-tap load failed");
    node.configure(kSr, 2);
    node.setWideStereoEnabled(true);
    node.setRoomMode(0); // Dry so pure +/-30 deg HRIR ILD is measured
    node.setSphericalPosition(0.0f, 0.0f, 1.5f);
    node.setSpatializerEnabled(true);

    // Feed a hard-left 1.5 kHz signal (L=sine, R=0) at front 0 deg:
    // Dual-source places L at -30 deg, so Left ear must receive noticeably more energy than Right ear.
    std::vector<float> buf(kBlock * 2);
    double eL = 0.0, eR = 0.0;
    int sampleIndex = 0;
    for (int b = 0; b < 30; ++b) {
        for (int i = 0; i < kBlock; ++i) {
            float s = 0.35f * std::sin(2.0f * static_cast<float>(kPi) * 1500.0f *
                                       static_cast<float>(sampleIndex++) / static_cast<float>(kSr));
            buf[i * 2] = s;
            buf[i * 2 + 1] = 0.0f;
        }
        node.process(buf.data(), kBlock, 2);
        if (b >= 15) {
            for (int i = 0; i < kBlock; ++i) {
                eL += static_cast<double>(buf[i * 2]) * buf[i * 2];
                eR += static_cast<double>(buf[i * 2 + 1]) * buf[i * 2 + 1];
            }
        }
    }
    double ildDb = 10.0 * std::log10(std::max(eL, 1e-12) / std::max(eR, 1e-12));
    expect(ildDb > 2.5, "Expected true dual-source stereo L-channel ILD > 2.5 dB at front 0 deg (got " + std::to_string(ildDb) + " dB)");
    std::cout << "  dual-source front L-only ILD = +" << ildDb << " dB\n";
}

// -----------------------------------------------------------------------------
// 11. Low-sample-rate EQ stability (22.05 kHz) & smooth EQ toggle continuity
// -----------------------------------------------------------------------------
void testLowSampleRateEqAndToggleContinuity() {
    std::cout << "Running testLowSampleRateEqAndToggleContinuity...\n";
    // 14 kHz band exceeds Nyquist at 22,050 Hz and must remain 100% stable (unity passthrough)
    {
        arbiter::EqualizerNode eq;
        eq.configure(22050, 2);
        for (int b = 0; b < 5; ++b) eq.setBandGain(b, 12.0f);
        eq.setEnabled(true);

        constexpr int kFrames = 4096;
        std::vector<float> buf(kFrames * 2);
        for (int i = 0; i < kFrames; ++i) {
            float s = 0.25f * std::sin(2.0f * static_cast<float>(kPi) * 1000.0f * static_cast<float>(i) / 22050.0f);
            buf[i * 2] = s;
            buf[i * 2 + 1] = -s;
        }
        eq.process(buf.data(), kFrames, 2);
        float maxAbs = 0.0f;
        for (float v : buf) {
            expect(std::isfinite(v), "22.05 kHz EQ produced NaN/Inf");
            maxAbs = std::max(maxAbs, std::abs(v));
        }
        expect(maxAbs < 4.0f, "22.05 kHz EQ blew up (maxAbs=" + std::to_string(maxAbs) + ")");
    }

    // Toggling EQ ON/OFF with +10 dB gain must crossfade cleanly without a hard click
    {
        constexpr int kSr = 48000;
        constexpr int kBlock = 256;
        arbiter::EqualizerNode eq;
        eq.setEnabled(true);
        eq.configure(kSr, 2);
        eq.setBandGain(2, 10.0f);

        std::vector<float> buf(kBlock * 2);
        float prevL = 0.0f;
        float maxStep = 0.0f;
        int sampleIdx = 0;
        for (int b = 0; b < 40; ++b) {
            if (b == 12) eq.setEnabled(false);
            if (b == 26) eq.setEnabled(true);
            for (int i = 0; i < kBlock; ++i) {
                float s = 0.20f * std::sin(2.0f * static_cast<float>(kPi) * 910.0f *
                                           static_cast<float>(sampleIdx++) / static_cast<float>(kSr));
                buf[i * 2] = s;
                buf[i * 2 + 1] = s;
            }
            eq.process(buf.data(), kBlock, 2);
            for (int i = 0; i < kBlock; ++i) {
                if (b > 1) {
                    maxStep = std::max(maxStep, std::abs(buf[i * 2] - prevL));
                }
                prevL = buf[i * 2];
            }
        }
        expect(maxStep < 0.14f, "EQ toggle produced click (maxStep=" + std::to_string(maxStep) + ")");
        std::cout << "  EQ toggle maxStep = " << maxStep << "\n";
    }
}

// -----------------------------------------------------------------------------
// 12. RingAudioBuffer 2-chunk memcpy wrap-around integrity
// -----------------------------------------------------------------------------
void testRingAudioBufferWrapAround() {
    std::cout << "Running testRingAudioBufferWrapAround...\n";
    arbiter::RingAudioBuffer ring(512);
    std::vector<float> in(200 * 2);
    std::vector<float> out(200 * 2);

    int writeSeq = 0;
    int readSeq = 0;
    for (int iter = 0; iter < 400; ++iter) {
        size_t nWrite = static_cast<size_t>(37 + (iter * 29) % 140);
        for (size_t i = 0; i < nWrite; ++i) {
            in[i * 2] = static_cast<float>(writeSeq);
            in[i * 2 + 1] = -static_cast<float>(writeSeq);
            ++writeSeq;
        }
        size_t written = ring.write(in.data(), nWrite, 2);
        // Rewind sequence counter for any frames that didn't fit
        writeSeq -= static_cast<int>(nWrite - written);

        size_t nRead = static_cast<size_t>(23 + (iter * 41) % 150);
        size_t got = ring.read(out.data(), nRead, 2);
        for (size_t i = 0; i < got; ++i) {
            expect(out[i * 2] == static_cast<float>(readSeq) && out[i * 2 + 1] == -static_cast<float>(readSeq),
                   "RingAudioBuffer wrap-around mismatch at seq=" + std::to_string(readSeq));
            ++readSeq;
        }
    }
    expect(readSeq > 20000, "RingAudioBuffer processed fewer frames than expected");
}

// -----------------------------------------------------------------------------
// 13. Concurrent SPSC RingAudioBuffer producer clear() + consumer read() (TSan proof)
// -----------------------------------------------------------------------------
void testRingAudioBufferConcurrentSeekClear() {
    std::cout << "Running testRingAudioBufferConcurrentSeekClear...\n";
    arbiter::RingAudioBuffer ring(4096);
    std::atomic<bool> producerDone{false};
    std::atomic<int> seeksIssued{0};

    std::thread producer([&]() {
        std::vector<float> chunk(128 * 2);
        int seq = 1;
        for (int iter = 0; iter < 600; ++iter) {
            if (iter % 25 == 10) {
                ring.clear();
                seeksIssued.fetch_add(1, std::memory_order_relaxed);
            }
            for (int i = 0; i < 128; ++i) {
                chunk[i * 2] = static_cast<float>(seq);
                chunk[i * 2 + 1] = -static_cast<float>(seq);
                ++seq;
            }
            size_t written = 0;
            while (written < 128) {
                size_t n = ring.write(chunk.data() + written * 2, 128 - written, 2);
                written += n;
                if (n == 0) {
                    std::this_thread::yield();
                }
            }
        }
        producerDone.store(true, std::memory_order_release);
    });

    std::vector<float> out(96 * 2);
    float lastSeq = 0.0f;
    size_t totalRead = 0;
    while (!producerDone.load(std::memory_order_acquire) || ring.getAvailableFrames() > 0) {
        size_t got = ring.read(out.data(), 96, 2);
        for (size_t i = 0; i < got; ++i) {
            float l = out[i * 2];
            float r = out[i * 2 + 1];
            expect(l == -r, "Concurrent ring read saw torn L/R frame");
            expect(l > lastSeq, "Concurrent ring seek clear regressed to stale audio (got " +
                                    std::to_string(l) + " after " + std::to_string(lastSeq) + ")");
            lastSeq = l;
            ++totalRead;
        }
        if (got == 0) {
            std::this_thread::yield();
        }
    }

    producer.join();
    expect(seeksIssued.load(std::memory_order_relaxed) >= 20, "Expected >= 20 concurrent seek clears");
    expect(totalRead > 1000, "Expected consumer to read frames across concurrent seeks");
    std::cout << "  concurrent seek clears = " << seeksIssued.load(std::memory_order_relaxed)
              << ", monotonic frames verified = " << totalRead << "\n";
}

// -----------------------------------------------------------------------------
// 14. Bass Anchor (<100 Hz sub-bass stays centered while >100 Hz orbits in 3D)
// -----------------------------------------------------------------------------
void testBassAnchorSubBassLock() {
    std::cout << "Running testBassAnchorSubBassLock...\n";
    constexpr int kSr = 48000;
    constexpr int kBlock = 256;

    auto measureIldDb = [&](float freqHz, bool bassAnchor) {
        arbiter::SpatializerNode node;
        expect(node.initFromFile(KEMAR_BIN_PATH, kBlock, kSr), "BassAnchor: KEMAR load failed");
        node.configure(kSr, 2);
        node.setRoomMode(0);
        node.setWideStereoEnabled(false); // Point 8D at hard +90 deg Right
        node.setBassAnchorEnabled(bassAnchor);
        node.setSphericalPosition(90.0f, 0.0f, 1.4f);
        node.setSpatializerEnabled(true);

        std::vector<float> buf(kBlock * 2);
        double eL = 0.0, eR = 0.0;
        int sampleIndex = 0;
        for (int b = 0; b < 40; ++b) {
            for (int i = 0; i < kBlock; ++i) {
                float s = 0.35f * std::sin(2.0f * static_cast<float>(kPi) * freqHz *
                                           static_cast<float>(sampleIndex++) / static_cast<float>(kSr));
                buf[i * 2] = s;
                buf[i * 2 + 1] = s;
            }
            node.process(buf.data(), kBlock, 2);
            if (b >= 20) {
                for (int i = 0; i < kBlock; ++i) {
                    eL += static_cast<double>(buf[i * 2]) * buf[i * 2];
                    eR += static_cast<double>(buf[i * 2 + 1]) * buf[i * 2 + 1];
                }
            }
        }
        return 10.0 * std::log10(std::max(eR, 1e-12) / std::max(eL, 1e-12));
    };

    double subAnchoredIld = measureIldDb(55.0f, true);
    double hiAnchoredIld = measureIldDb(2000.0f, true);
    expect(std::abs(subAnchoredIld) < 2.2, "Expected 55 Hz sub-bass anchored near center (|ILD|<2.2 dB), got " + std::to_string(subAnchoredIld));
    expect(hiAnchoredIld > 5.0, "Expected 2 kHz tone to still lateralize hard-right with Bass Anchor ON, got " + std::to_string(hiAnchoredIld));
    std::cout << "  Bass Anchor ON @ +90 deg: 55 Hz ILD=" << subAnchoredIld << " dB, 2 kHz ILD=+" << hiAnchoredIld << " dB\n";
}

} // namespace

int main() {
    testBiquadAndEqualizer();
    testLimiterCeiling();
    testHrtfDatabase();
    testSpatializerCrossfades();
    testZeroAllocAudioCallback();
    testExtremeSettingsHeadroom();
    testOrbExtremesNoPops();
    testNormalizerSilenceNoPump();
    testConcurrentLockFreeSafety();
    testDualSourceStereoSeparation();
    testLowSampleRateEqAndToggleContinuity();
    testRingAudioBufferWrapAround();
    testRingAudioBufferConcurrentSeekClear();
    testBassAnchorSubBassLock();

    if (gFailures > 0) {
        std::cerr << "\nDSP unit tests FAILED with " << gFailures << " failure(s).\n";
        return 1;
    }
    std::cout << "\nAll DSP unit tests PASSED!\n";
    return 0;
}
