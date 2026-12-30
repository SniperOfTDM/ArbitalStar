// Copyright (c) 2026 SniperOfTDM. All rights reserved.
// See LICENSE at the repository root.

#pragma once

#include "../dsp/spatial/RoomEngine.h"
#include "AudioFileWriter.h"
#include <atomic>
#include <cstdint>
#include <functional>
#include <string>
#include <vector>

namespace arbiter {

enum class ExportMotionPath : int {
    Static = 0,
    Orbit = 1,
    Swing = 2,
    Spiral = 3,
    Pendulum = 4,
    Random = 5,
    ManualDraw = 6
};

struct ExportPathPoint {
    float tNorm = 0.0f;   // 0.0 .. 1.0
    float azDeg = 0.0f;   // 0.0 .. 360.0
    float elDeg = 0.0f;   // -90.0 .. +90.0
};

struct OfflineExportConfig {
    // Source / preset identification (for reproducible sidecar .json)
    std::string presetId = "studio";
    std::string presetName = "Studio";
    std::string hrtfPackName = "MIT KEMAR (DF-EQ)";
    std::string hrtfPackPath; // empty = built-in KEMAR
    uint32_t hrtfPackCrc = 0;

    // Spatializer core
    bool spatializerEnabled = true;
    float initialAzimuthDeg = 0.0f;
    float initialElevationDeg = 0.0f;
    float initialDistanceM = 1.5f;
    float stereoSpreadDeg = 30.0f;
    float pinnaScale = 1.0f;
    bool enhancedElevation = false;
    bool bassAnchor = false;
    bool audioGlaze = true;

    // Room Engine
    bool roomEnabled = true;
    int roomMode = 1; // 0 = Dry, 1 = Studio, 2 = Hall
    RoomParams roomParams{};

    // Q7 Stage 1/2 HRTF & acoustic toggles
    int hrirRepMode = 0;          // 0 = Raw, 1 = MinPhase
    int hrtfInterpMode = 0;       // 0 = ComplexBarycentric, 1 = MagnitudeItd
    bool nearFieldEnabled = false;
    bool pinnaNotchEnabled = false;
    bool elevationEqEnabled = false;
    bool frontBackEqEnabled = false;
    bool physicalDistanceRolloff = false;
    float distanceRolloffExp = 1.0f;
    bool dopplerEnabled = false;
    bool normalizeDiffuseFieldEq = false;

    // EQ & Dynamic Loudness
    bool eqEnabled = false;
    float eqBandGainsDb[5] = {0.0f, 0.0f, 0.0f, 0.0f, 0.0f};
    bool dynamicLoudnessEnabled = false;
    bool dynamicEqEnabled = false;
    float audioBalance = 0.0f;

    // Loudness & Limiter
    bool lufsNormalizationEnabled = false;
    float targetLufs = -16.0f;
    bool limiterEnabled = true;

    // Motion
    ExportMotionPath motionPath = ExportMotionPath::Static;
    float motionSpeedDegPerSec = 30.0f; // 5 .. 360 deg/s
    bool motionCounterClockwise = false;
    float elevationBobAmpDeg = 0.0f;    // 0 = Off, 12 = Subtle, 28 = Medium, 48 = Strong
    bool manualPathLoop = true;
    float manualPathDurationSec = 10.0f;
    std::vector<ExportPathPoint> manualPathPoints;

    // Speed & Pitch
    float playbackSpeed = 1.0f;   // 0.5 .. 2.0
    bool pitchLockedWsola = true; // true = WSOLA, false = coupled varispeed
    float pitchSemitones = 0.0f;  // -12 .. +12
    bool formantPreserve = true;

    // Mono -> 8D Upmix
    bool monoTo3dEnabled = true;

    // Output formatting
    int outputSampleRate = 48000; // 44100 / 48000 / 96000
    ExportAudioFormat outputFormat = ExportAudioFormat::Wav16;
    int bitrateKbps = 256;        // 128 / 192 / 256 / 320 (for MP3/M4A)
    int trimStartMs = 0;
    int trimEndMs = 0;            // 0 = full track
    int fadeInMs = 0;             // 0 .. 5000
    int fadeOutMs = 0;            // 0 .. 5000
    // Room tail mode: < 0 => Auto (3 * RT60 when room enabled), 0 => None, > 0 => Fixed seconds
    float roomTailSeconds = -1.0f;

    // Offline acceleration (partitioned FFT HRTF + sync worker)
    bool usePartitionedFft = true;
    bool strictLiveParityMode = false; // skips 2-pass LUFS & room-tail when comparing block-for-block against dsp_bench

    ExportAttributionMetadata metadata = ExportAttributionMetadata::makeDefault();
};

struct OfflineExportResult {
    bool success = false;
    bool cancelled = false;
    std::string errorMessage;
    std::string outputPath;
    std::string sidecarJsonPath;
    size_t inputFrames = 0;
    size_t outputFrames = 0;
    int outputSampleRate = 48000;
    float measuredIntegratedLufs = -70.0f;
    float measuredTruePeakDbtp = -120.0f;
    double renderElapsedMs = 0.0;
};

/**
 * Second host of the exact same C++20 DSP library (SpatializerNode, RoomEngine,
 * EqualizerNode, DynamicLoudnessNode, NormalizerNode, Limiter, AudioResampler,
 * WsolaTimeStretcher). Zero re-implementation of spatial DSP.
 */
class OfflineExportEngine {
public:
    using ProgressCallback = std::function<void(float progress01)>;

    // Evaluates a manual-drawn path at normalized elapsed time using SLERP on the unit sphere
    static void evaluateManualPathSlerp(const std::vector<ExportPathPoint>& points,
                                        float elapsedSec,
                                        float pathDurationSec,
                                        bool loop,
                                        float& outAzDeg,
                                        float& outElDeg);

    // Evaluates any motion mode at time tSec
    static void evaluateMotionAt(const OfflineExportConfig& cfg,
                                 double tSec,
                                 float& outAzDeg,
                                 float& outElDeg,
                                 float& outDistM);

    // Decoupled speed (WSOLA) + independent pitch shift (2^(semitones/12)) with optional formant preservation
    static void applySpeedAndPitch(const std::vector<float>& inStereo,
                                   int sampleRate,
                                   float speed,
                                   bool pitchLockedWsola,
                                   float pitchSemitones,
                                   bool formantPreserve,
                                   std::vector<float>& outStereo);

    // Renders in-memory decoded audio (mono or stereo float32) to stereo float32 at config.outputSampleRate
    static OfflineExportResult renderBuffer(const DecodedAudioBuffer& input,
                                            const OfflineExportConfig& config,
                                            const std::string& defaultKemarPath,
                                            std::vector<float>& outStereoInterleaved,
                                            const ProgressCallback& progressCb = nullptr,
                                            const std::atomic<bool>* cancelFlag = nullptr,
                                            const uint8_t* embeddedKemarBytes = nullptr,
                                            size_t embeddedKemarSize = 0);

    // Full file-to-file WAV / FLAC export + sidecar .json metadata snapshot
    static OfflineExportResult renderToFile(const DecodedAudioBuffer& input,
                                            const OfflineExportConfig& config,
                                            const std::string& defaultKemarPath,
                                            const std::string& outputPath,
                                            const ProgressCallback& progressCb = nullptr,
                                            const std::atomic<bool>* cancelFlag = nullptr,
                                            const uint8_t* embeddedKemarBytes = nullptr,
                                            size_t embeddedKemarSize = 0);

    static std::string buildSidecarJson(const OfflineExportConfig& cfg,
                                        const OfflineExportResult& res,
                                        int sourceSampleRate,
                                        int sourceChannels);

    static uint32_t computeFileCrc32(const std::string& path);
};

} // namespace arbiter
