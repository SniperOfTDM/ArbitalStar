#include "dsp/DspChain.h"
#include "dsp/dynamics/Limiter.h"
#include "dsp/dynamics/NormalizerNode.h"
#include "dsp/spatial/SpatializerNode.h"

#include <algorithm>
#include <cmath>
#include <cstdint>
#include <fstream>
#include <iomanip>
#include <iostream>
#include <memory>
#include <string>
#include <vector>

#ifndef KEMAR_BIN_PATH
#define KEMAR_BIN_PATH "app/src/main/assets/hrtf/kemar_full.bin"
#endif

namespace {

constexpr double kPi = 3.14159265358979323846;

std::string createSyntheticMeasured256Hrtf() {
    const std::string path = "q6_measured_256_test.bin";
    constexpr uint32_t kIrLen = 256;
    constexpr uint32_t kSr = 48000;
    // 72 directions -> detected as MEASURED_256
    const uint32_t count = 72;
    std::ofstream out(path, std::ios::binary | std::ios::trunc);
    out.write(reinterpret_cast<const char*>(&count), 4);
    out.write(reinterpret_cast<const char*>(&kIrLen), 4);
    out.write(reinterpret_cast<const char*>(&kSr), 4);
    std::vector<int16_t> irL(kIrLen, 0), irR(kIrLen, 0);
    for (uint32_t i = 0; i < count; ++i) {
        float el = (i < 36) ? 0.0f : 30.0f;
        float az = static_cast<float>((i % 36) * 10);
        std::fill(irL.begin(), irL.end(), int16_t{0});
        std::fill(irR.begin(), irR.end(), int16_t{0});
        irL[24] = 20000;
        irR[24] = 20000;
        out.write(reinterpret_cast<const char*>(&el), 4);
        out.write(reinterpret_cast<const char*>(&az), 4);
        out.write(reinterpret_cast<const char*>(irL.data()), kIrLen * sizeof(int16_t));
        out.write(reinterpret_cast<const char*>(irR.data()), kIrLen * sizeof(int16_t));
    }
    return path;
}

} // namespace

int main() {
    int failures = 0;
    auto expect = [&](bool cond, const char* msg) {
        if (!cond) {
            std::cerr << "[FAIL] " << msg << "\n";
            ++failures;
        }
    };

    constexpr int kSr = 48000;
    constexpr int kBlock = 256;

    // -------------------------------------------------------------------------
    // Q6.1: Dataset-aware elevation / pinna classification
    // -------------------------------------------------------------------------
    {
        arbiter::SpatializerNode node;
        expect(node.initFromFile(KEMAR_BIN_PATH, kBlock, kSr), "KEMAR init failed");
        expect(node.getActiveDatasetKind() == arbiter::SpatializerNode::HrtfDatasetKind::Kemar128,
               "Expected built-in KEMAR to classify as Kemar128");

        std::string path256 = createSyntheticMeasured256Hrtf();
        expect(node.loadExternalHrtfFile(path256.c_str()), "External 256-tap load failed");
        expect(node.getActiveDatasetKind() == arbiter::SpatializerNode::HrtfDatasetKind::Measured256,
               "Expected 72-dir 256-tap external pack to classify as Measured256");
        std::remove(path256.c_str());
        std::cout << "Q6.1 Dataset-aware classification verified (Kemar128 / Measured256)\n";
    }

    // -------------------------------------------------------------------------
    // Q6.2: Room externalizer impulse response (single clear direct HRIR peak + lower reflection tail, no double-HRTF)
    // -------------------------------------------------------------------------
    {
        arbiter::SpatializerNode node;
        expect(node.initFromFile(KEMAR_BIN_PATH, kBlock, kSr), "Room IR: KEMAR init failed");
        node.configure(kSr, 2);
        node.setRoomMode(1); // Studio
        node.setBassAnchorEnabled(true);
        node.setWideStereoEnabled(false);
        node.setSphericalPosition(0.0f, 0.0f, 1.5f);
        node.setSpatializerEnabled(true);

        // Let bypass crossfade ramp up to 1.0 with silence
        std::vector<float> buf(kBlock * 2, 0.0f);
        for (int b = 0; b < 15; ++b) node.process(buf.data(), kBlock, 2);

        // Inject unit impulse at frame 0 and capture 4096 frames (~85 ms)
        std::vector<float> irOut;
        irOut.reserve(4096);
        for (int b = 0; b < 16; ++b) {
            std::fill(buf.begin(), buf.end(), 0.0f);
            if (b == 0) {
                buf[0] = 0.8f;
                buf[1] = 0.8f;
            }
            node.process(buf.data(), kBlock, 2);
            for (int i = 0; i < kBlock; ++i) {
                irOut.push_back(0.5f * (std::abs(buf[i * 2]) + std::abs(buf[i * 2 + 1])));
            }
        }

        // Direct HRIR peak must occur within first 128 samples (~2.6 ms)
        float directPeak = 0.0f;
        int directIdx = 0;
        for (int i = 0; i < 128; ++i) {
            if (irOut[static_cast<size_t>(i)] > directPeak) {
                directPeak = irOut[static_cast<size_t>(i)];
                directIdx = i;
            }
        }
        // Early reflection tail (7.4 ms .. 40 ms = samples 350..1920) should be non-zero but strictly lower than direct peak
        float reflPeak = 0.0f;
        for (int i = 300; i < 2000; ++i) {
            reflPeak = std::max(reflPeak, irOut[static_cast<size_t>(i)]);
        }
        std::cout << std::fixed << std::setprecision(4)
                  << "Q6.2 Impulse response: directPeak=" << directPeak << " @ sample " << directIdx
                  << ", earlyReflPeak=" << reflPeak << " (ratio=" << (reflPeak / std::max(directPeak, 1e-6f)) << ")\n";
        expect(directPeak > 0.05f, "Direct HRIR peak too weak");
        expect(reflPeak > 0.002f && reflPeak < directPeak * 0.45f,
               "Early reflection tail out of expected single-HRTF ratio range");
    }

    // -------------------------------------------------------------------------
    // Q6.3: LR4 phase-coherent Bass Anchor crossover (40 Hz sub-bass preserved, no 90 Hz crossover notch)
    // -------------------------------------------------------------------------
    {
        auto measureRms = [&](float freqHz, bool bassAnchor) {
            arbiter::SpatializerNode node;
            node.initFromFile(KEMAR_BIN_PATH, kBlock, kSr);
            node.configure(kSr, 2);
            node.setRoomMode(0);
            node.setWideStereoEnabled(false);
            node.setBassAnchorEnabled(bassAnchor);
            node.setSphericalPosition(0.0f, 0.0f, 1.5f);
            node.setSpatializerEnabled(true);

            std::vector<float> buf(kBlock * 2);
            double sumSq = 0.0;
            int cnt = 0;
            int sIdx = 0;
            for (int b = 0; b < 50; ++b) {
                for (int i = 0; i < kBlock; ++i) {
                    float s = 0.30f * std::sin(2.0f * static_cast<float>(kPi) * freqHz *
                                               static_cast<float>(sIdx++) / static_cast<float>(kSr));
                    buf[i * 2] = s;
                    buf[i * 2 + 1] = s;
                }
                node.process(buf.data(), kBlock, 2);
                if (b >= 30) {
                    for (int i = 0; i < kBlock; ++i) {
                        sumSq += static_cast<double>(buf[i * 2]) * buf[i * 2];
                        ++cnt;
                    }
                }
            }
            return std::sqrt(sumSq / std::max(1, cnt));
        };

        double rms40Off = measureRms(40.0f, false);
        double rms40On = measureRms(40.0f, true);
        double rms40Dry = 0.30 / std::sqrt(2.0);
        double rms90On = measureRms(90.0f, true);
        double rms90Off = measureRms(90.0f, false);
        double subVsDryDb = 20.0 * std::log10(std::max(rms40On, 1e-9) / rms40Dry);
        double subLiftDb = 20.0 * std::log10(std::max(rms40On, 1e-9) / std::max(rms40Off, 1e-9));
        double xoDiffDb = 20.0 * std::log10(std::max(rms90On, 1e-9) / std::max(rms90Off, 1e-9));

        std::cout << std::fixed << std::setprecision(2)
                  << "Q6.3 LR4 Bass Anchor: 40 Hz vs dry=" << subVsDryDb
                  << " dB (lift over HRTF-only=+" << subLiftDb
                  << " dB), 90 Hz crossover diff=" << xoDiffDb << " dB\n";
        expect(subVsDryDb > -3.0 && subVsDryDb < 3.0 && rms40On > rms40Off,
               "40 Hz sub-bass energy not preserved relative to dry reference");
        expect(xoDiffDb > -3.0 && xoDiffDb < 4.5, "Phase cancellation notch detected at 90 Hz LR4 crossover");
    }

    // -------------------------------------------------------------------------
    // Q6.4: Limiter transparency during 360 deg/s orbit at normal -14 dBFS playback level
    // -------------------------------------------------------------------------
    {
        arbiter::DspChain chain;
        auto spatial = std::make_unique<arbiter::SpatializerNode>();
        auto limiter = std::make_unique<arbiter::Limiter>();
        auto* spPtr = spatial.get();
        expect(spPtr->initFromFile(KEMAR_BIN_PATH, kBlock, kSr), "Limiter test: KEMAR init failed");
        spPtr->setSpatializerEnabled(true);
        spPtr->setWideStereoEnabled(true);
        spPtr->setRoomMode(1);
        limiter->setAudioGlazeEnabled(true);
        chain.addNode(std::move(spatial));
        chain.addNode(std::move(limiter));
        chain.configureAll(kSr, 2);

        std::vector<float> buf(kBlock * 2);
        float maxPeak = 0.0f;
        int sIdx = 0;
        for (int b = 0; b < 375; ++b) { // 2 seconds of 360 deg/s orbit
            float az = static_cast<float>(std::fmod((b * kBlock / static_cast<double>(kSr)) * 360.0, 360.0));
            spPtr->setSphericalPosition(az, 0.0f, 1.5f);
            for (int i = 0; i < kBlock; ++i) {
                // -14 dBFS (~0.20 peak) typical normalized music level
                float s = 0.20f * std::sin(2.0f * static_cast<float>(kPi) * 440.0f *
                                           static_cast<float>(sIdx++) / static_cast<float>(kSr));
                buf[i * 2] = s;
                buf[i * 2 + 1] = s;
            }
            chain.process(buf.data(), kBlock, 2);
            for (float v : buf) maxPeak = std::max(maxPeak, std::abs(v));
        }
        // Limiter knee starts at 0.78 when Audio Glaze is on -> normal playback peak must stay well below 0.78 (no pumping!)
        std::cout << std::fixed << std::setprecision(4)
                  << "Q6.4 360 deg/s orbit @ -14 dBFS peak=" << maxPeak << " (limiter knee=0.78, no pumping)\n";
        expect(maxPeak < 0.75f && maxPeak > 0.10f, "Unexpected limiter firing/pumping during normal-level 360 deg/s orbit");
    }

    if (failures > 0) {
        std::cerr << "test_acoustic_polish FAILED (" << failures << ")\n";
        return 1;
    }
    std::cout << "test_acoustic_polish PASSED!\n";
    return 0;
}
