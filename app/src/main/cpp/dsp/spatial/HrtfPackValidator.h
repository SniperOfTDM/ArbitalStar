// Copyright (c) 2026 SniperOfTDM. All rights reserved.
// See LICENSE at the repository root.

#pragma once

#include "HrtfDatabase.h"
#include <cstdint>

namespace arbiter {

/**
 * Stage 1.4: Objective HRTF pack validation & diffuse-field EQ diff report.
 * Runs strictly off the audio thread on pack import / user request.
 */
struct HrtfPackAuditReport {
    bool valid = false;
    uint32_t directionCount = 0;
    uint32_t irLength = 0;
    uint32_t sampleRate = 48000;

    // Diffuse-field EQ deviation vs reference (KEMAR) across 500 Hz .. 8 kHz (dB)
    float dfEqMaxDevDb = 0.0f;
    float dfEqMeanDevDb = 0.0f;
    bool dfEqPass = true; // true when dfEqMaxDevDb <= 3.0 dB

    // Broadband ITD stats across horizontal plane (microseconds)
    float meanItdUs = 0.0f;
    float maxItdUs = 0.0f;
    float refMaxItdUs = 0.0f;
    bool itdPass = true;

    // Broadband ILD stats across horizontal plane (dB)
    float meanIldDb = 0.0f;
    float maxIldDb = 0.0f;
    float refMaxIldDb = 0.0f;
    bool ildPass = true;

    // Spectral centroid per elevation band (Hz) to verify elevation dependence
    float centroidLowElHz = 0.0f;
    float centroidHorizHz = 0.0f;
    float centroidHighElHz = 0.0f;
    bool elevationPass = true;
};

class HrtfPackValidator {
public:
    // Computes full objective diff report comparing `candidate` against `reference` (MIT KEMAR).
    static HrtfPackAuditReport auditPack(const HrtfDatabase& candidate, const HrtfDatabase& reference);

    // Computes diffuse-field RMS magnitude spectrum (bins 0..fftLen/2) across all directions.
    static void computeDiffuseFieldSpectrum(const HrtfDatabase& db, size_t fftLen, std::vector<double>& outMagHalf);
};

} // namespace arbiter
