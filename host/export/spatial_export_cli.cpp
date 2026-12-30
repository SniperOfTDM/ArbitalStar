// Copyright (c) 2026 SniperOfTDM. All rights reserved.
// See LICENSE at the repository root.

#include "export/OfflineExportEngine.h"

#include <cstdlib>
#include <cstring>
#include <iomanip>
#include <iostream>
#include <string>

#ifndef KEMAR_BIN_PATH
#define KEMAR_BIN_PATH "app/src/main/assets/hrtf/kemar_full.bin"
#endif

namespace {

void applyNamedPreset(const std::string& name, arbiter::OfflineExportConfig& cfg) {
    if (name == "reference") {
        cfg.presetId = "reference";
        cfg.presetName = "Reference";
        cfg.roomEnabled = false;
        cfg.roomParams.rt60Seconds = 0.2f;
        cfg.roomParams.dryWetRatio = 0.0f;
        cfg.lufsNormalizationEnabled = false;
        cfg.limiterEnabled = false;
        cfg.motionPath = arbiter::ExportMotionPath::Static;
    } else if (name == "club") {
        cfg.presetId = "club";
        cfg.presetName = "Club";
        cfg.roomEnabled = true;
        cfg.roomMode = 1;
        cfg.roomParams.rt60Seconds = 0.9f;
        cfg.roomParams.roomSizeMeters = 8.0f;
        cfg.roomParams.mixTimeMs = 35.0f;
        cfg.roomParams.dryWetRatio = 0.35f;
        cfg.roomParams.hfAirAbsorption = 0.35f;
        cfg.roomParams.wallDampingLow = 0.075f;
        cfg.roomParams.wallDampingMid = 0.125f;
        cfg.roomParams.wallDampingHigh = 0.175f;
        cfg.dynamicLoudnessEnabled = true;
        cfg.stereoSpreadDeg = 36.0f;
    } else if (name == "hall") {
        cfg.presetId = "hall";
        cfg.presetName = "Hall";
        cfg.roomEnabled = true;
        cfg.roomMode = 2;
        cfg.roomParams.rt60Seconds = 2.4f;
        cfg.roomParams.roomSizeMeters = 22.0f;
        cfg.roomParams.mixTimeMs = 60.0f;
        cfg.roomParams.dryWetRatio = 0.55f;
        cfg.roomParams.hfAirAbsorption = 0.65f;
        cfg.roomParams.wallDampingLow = 0.04f;
        cfg.roomParams.wallDampingMid = 0.075f;
        cfg.roomParams.wallDampingHigh = 0.115f;
        cfg.pinnaNotchEnabled = true;
        cfg.lufsNormalizationEnabled = true;
        cfg.targetLufs = -18.0f;
        cfg.stereoSpreadDeg = 42.0f;
    } else if (name == "orbit" || name == "8d_orbit" || name == "orbit_8d") {
        cfg.presetId = "orbit_8d";
        cfg.presetName = "8D Orbit";
        cfg.roomEnabled = true;
        cfg.roomMode = 1;
        cfg.roomParams.rt60Seconds = 1.2f;
        cfg.roomParams.roomSizeMeters = 10.0f;
        cfg.roomParams.mixTimeMs = 40.0f;
        cfg.roomParams.dryWetRatio = 0.40f;
        cfg.roomParams.hfAirAbsorption = 0.30f;
        cfg.motionPath = arbiter::ExportMotionPath::Orbit;
        cfg.motionSpeedDegPerSec = 30.0f;
        cfg.elevationBobAmpDeg = 12.0f;
        cfg.bassAnchor = true;
        cfg.dynamicLoudnessEnabled = true;
        cfg.stereoSpreadDeg = 50.0f;
    } else {
        // Default: Studio
        cfg.presetId = "studio";
        cfg.presetName = "Studio";
        cfg.roomEnabled = true;
        cfg.roomMode = 1;
        cfg.roomParams.rt60Seconds = 0.4f;
        cfg.roomParams.roomSizeMeters = 4.0f;
        cfg.roomParams.mixTimeMs = 20.0f;
        cfg.roomParams.dryWetRatio = 0.15f;
        cfg.roomParams.hfAirAbsorption = 0.15f;
        cfg.nearFieldEnabled = true;
        cfg.pinnaNotchEnabled = true;
    }
}

void printUsage() {
    std::cout << "ArbitalStar Offline 8D Spatial Exporter CLI (v1.7.0-export)\n"
              << "Usage: spatial_export_cli --in <input.wav> --out <output.wav|flac|mp3|m4a> [options]\n"
              << "Options:\n"
              << "  --preset <reference|studio|club|hall|orbit>   (default: studio)\n"
              << "  --format <wav16|wav24|wav32f|flac16|flac24|mp3|m4a>\n"
              << "  --sr <44100|48000|96000>                      (default: 48000)\n"
              << "  --bitrate <128|192|256|320>                   (kbps for mp3/m4a)\n"
              << "  --lufs <target>                               (enables 2-pass LUFS, e.g. -16)\n"
              << "  --speed <0.5..2.0>                            (default: 1.0)\n"
              << "  --pitch <-12..12>                             (semitones, default: 0)\n"
              << "  --no-mono-upmix                               (disable mono->8D upmix)\n"
              << "  --tail <sec>                                  (-1=auto 3xRT60, 0=none)\n"
              << "  --kemar <path/to/kemar_full.bin>\n"
              << "  --hrtf <path/to/external.bin>\n";
}

} // namespace

int main(int argc, char** argv) {
    std::string inPath;
    std::string outPath;
    std::string kemarPath = KEMAR_BIN_PATH;
    std::string preset = "studio";
    std::string formatStr = "wav16";

    arbiter::OfflineExportConfig cfg;
    applyNamedPreset(preset, cfg);

    for (int i = 1; i < argc; ++i) {
        const std::string arg = argv[i];
        auto nextArg = [&](std::string& dst) -> bool {
            if (i + 1 >= argc) return false;
            dst = argv[++i];
            return true;
        };
        std::string val;
        if (arg == "--help" || arg == "-h") {
            printUsage();
            return 0;
        } else if (arg == "--in" && nextArg(val)) {
            inPath = val;
        } else if (arg == "--out" && nextArg(val)) {
            outPath = val;
        } else if (arg == "--kemar" && nextArg(val)) {
            kemarPath = val;
        } else if (arg == "--hrtf" && nextArg(val)) {
            cfg.hrtfPackPath = val;
            cfg.hrtfPackCrc = arbiter::OfflineExportEngine::computeFileCrc32(val);
        } else if (arg == "--preset" && nextArg(val)) {
            preset = val;
            applyNamedPreset(preset, cfg);
        } else if (arg == "--format" && nextArg(val)) {
            formatStr = val;
        } else if (arg == "--sr" && nextArg(val)) {
            cfg.outputSampleRate = std::atoi(val.c_str());
        } else if (arg == "--bitrate" && nextArg(val)) {
            cfg.bitrateKbps = std::atoi(val.c_str());
        } else if (arg == "--lufs" && nextArg(val)) {
            cfg.lufsNormalizationEnabled = true;
            cfg.targetLufs = static_cast<float>(std::atof(val.c_str()));
        } else if (arg == "--speed" && nextArg(val)) {
            cfg.playbackSpeed = static_cast<float>(std::atof(val.c_str()));
        } else if (arg == "--pitch" && nextArg(val)) {
            cfg.pitchSemitones = static_cast<float>(std::atof(val.c_str()));
        } else if (arg == "--tail" && nextArg(val)) {
            cfg.roomTailSeconds = static_cast<float>(std::atof(val.c_str()));
        } else if (arg == "--no-mono-upmix") {
            cfg.monoTo3dEnabled = false;
        }
    }

    if (inPath.empty() || outPath.empty()) {
        printUsage();
        return 1;
    }

    if (formatStr == "wav24") cfg.outputFormat = arbiter::ExportAudioFormat::Wav24;
    else if (formatStr == "wav32f") cfg.outputFormat = arbiter::ExportAudioFormat::Wav32Float;
    else if (formatStr == "flac16" || formatStr == "flac") cfg.outputFormat = arbiter::ExportAudioFormat::Flac16;
    else if (formatStr == "flac24") cfg.outputFormat = arbiter::ExportAudioFormat::Flac24;
    else if (formatStr == "mp3") cfg.outputFormat = arbiter::ExportAudioFormat::Mp3;
    else if (formatStr == "m4a") cfg.outputFormat = arbiter::ExportAudioFormat::M4a;
    else cfg.outputFormat = arbiter::ExportAudioFormat::Wav16;

    arbiter::DecodedAudioBuffer decoded;
    if (!arbiter::AudioFileIO::readWavFile(inPath, decoded)) {
        std::cerr << "Failed to read input WAV: " << inPath << "\n";
        return 2;
    }

    const bool needsFfmpeg = (cfg.outputFormat == arbiter::ExportAudioFormat::Mp3 ||
                              cfg.outputFormat == arbiter::ExportAudioFormat::M4a);
    std::string intermediatePath = needsFfmpeg ? (outPath + ".tmp.wav") : outPath;
    if (needsFfmpeg) {
        cfg.outputFormat = arbiter::ExportAudioFormat::Wav24;
    }

    auto res = arbiter::OfflineExportEngine::renderToFile(decoded, cfg, kemarPath, intermediatePath);
    if (!res.success) {
        std::cerr << "Export failed: " << res.errorMessage << "\n";
        return 3;
    }

    if (needsFfmpeg) {
        const std::string codec = (formatStr == "mp3") ? "libmp3lame" : "aac";
        const std::string cmd = "ffmpeg -y -loglevel error -i \"" + intermediatePath + "\" -c:a " + codec +
            " -b:a " + std::to_string(cfg.bitrateKbps) + "k" +
            " -metadata software=\"" + cfg.metadata.software + "\"" +
            " -metadata comment=\"" + cfg.metadata.comment + "\"" +
            " -metadata description=\"" + cfg.metadata.description + "\"" +
            " -metadata encoder=\"" + cfg.metadata.encoder + "\"" +
            " \"" + outPath + "\"";
        const int rc = std::system(cmd.c_str());
        if (rc == 0) {
            std::remove(intermediatePath.c_str());
            std::rename((intermediatePath + ".json").c_str(), (outPath + ".json").c_str());
        } else {
            std::cerr << "Optional ffmpeg unavailable or failed; falling back to WAV at " << intermediatePath << "\n";
        }
    }

    std::cout << std::fixed << std::setprecision(2)
              << "Export complete: " << outPath
              << " (" << res.outputFrames << " frames @ " << res.outputSampleRate << " Hz, "
              << res.measuredIntegratedLufs << " LUFS, "
              << res.measuredTruePeakDbtp << " dBTP, "
              << res.renderElapsedMs << " ms)\n";
    return 0;
}
