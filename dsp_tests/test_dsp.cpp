#include "dsp/dynamics/Limiter.h"
#include "dsp/eq/BiquadFilter.h"
#include "dsp/eq/EqualizerNode.h"
#include "dsp/spatial/HrtfDatabase.h"
#include "dsp/spatial/SpatializerNode.h"

#include <algorithm>
#include <cmath>
#include <complex>
#include <cstdint>
#include <cstring>
#include <fstream>
#include <iostream>
#include <string>
#include <vector>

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
        if (b == 30) node.setSphericalPosition(180.0f, 60.0f, 1.8f);
        if (b == 42) node.setEnhancedElevationEnabled(true);
        if (b == 52) node.setSpatializerEnabled(false); // bypass fade-out
        if (b == 64) node.setSpatializerEnabled(true);  // bypass fade-in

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

} // namespace

int main() {
    testBiquadAndEqualizer();
    testLimiterCeiling();
    testHrtfDatabase();
    testSpatializerCrossfades();

    if (gFailures > 0) {
        std::cerr << "\nDSP unit tests FAILED with " << gFailures << " failure(s).\n";
        return 1;
    }
    std::cout << "\nAll DSP unit tests PASSED!\n";
    return 0;
}
