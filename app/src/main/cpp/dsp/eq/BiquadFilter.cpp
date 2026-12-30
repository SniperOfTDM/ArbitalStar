// Copyright (c) 2026 SniperOfTDM. All rights reserved.
// See LICENSE at the repository root.

#include "BiquadFilter.h"
#include <algorithm>
#include <cmath>

#ifndef M_PI
#define M_PI 3.14159265358979323846
#endif

namespace arbiter {

BiquadFilter::BiquadFilter()
    : mB0(1.0f), mB1(0.0f), mB2(0.0f), mA1(0.0f), mA2(0.0f), mZ1(0.0f), mZ2(0.0f) {}

void BiquadFilter::setPeakingEQ(float sampleRate, float centerFreq, float gainDb, float q) {
    if (!std::isfinite(sampleRate) || !std::isfinite(centerFreq) ||
        !std::isfinite(gainDb) || !std::isfinite(q)) {
        setCoefficients(1.0f, 0.0f, 0.0f, 0.0f, 0.0f);
        return;
    }

    float sr = std::clamp(sampleRate, 8000.0f, 384000.0f);
    // Bypass any band at or above 45% Nyquist (e.g. 14 kHz band on 22.05/24 kHz streams) to guarantee IIR stability
    if (centerFreq <= 0.0f || centerFreq >= sr * 0.45f) {
        setCoefficients(1.0f, 0.0f, 0.0f, 0.0f, 0.0f);
        return;
    }

    float fc = std::clamp(centerFreq, 20.0f, sr * 0.45f);
    float safeQ = std::clamp(q, 0.1f, 20.0f);
    float safeGain = std::clamp(gainDb, -24.0f, 24.0f);

    float A = std::pow(10.0f, safeGain / 40.0f);
    float w0 = 2.0f * static_cast<float>(M_PI) * fc / sr;
    float alpha = std::sin(w0) / (2.0f * safeQ);
    float cosW0 = std::cos(w0);

    float a0 = 1.0f + alpha / A;
    if (!std::isfinite(a0) || std::fabs(a0) < 1e-6f) {
        setCoefficients(1.0f, 0.0f, 0.0f, 0.0f, 0.0f);
        return;
    }
    float b0 = (1.0f + alpha * A) / a0;
    float b1 = (-2.0f * cosW0) / a0;
    float b2 = (1.0f - alpha * A) / a0;
    float a1 = (-2.0f * cosW0) / a0;
    float a2 = (1.0f - alpha / A) / a0;

    setCoefficients(b0, b1, b2, a1, a2);
}

void BiquadFilter::setCoefficients(float b0, float b1, float b2, float a1, float a2) {
    mB0 = b0;
    mB1 = b1;
    mB2 = b2;
    mA1 = a1;
    mA2 = a2;
}

void BiquadFilter::getCoefficients(float& b0, float& b1, float& b2, float& a1, float& a2) const {
    b0 = mB0;
    b1 = mB1;
    b2 = mB2;
    a1 = mA1;
    a2 = mA2;
}

float BiquadFilter::process(float in) {
    if (!std::isfinite(in)) {
        reset();
        return 0.0f;
    }
    float out = in * mB0 + mZ1;
    mZ1 = in * mB1 - out * mA1 + mZ2;
    mZ2 = in * mB2 - out * mA2;
    if (!std::isfinite(out) || !std::isfinite(mZ1) || !std::isfinite(mZ2)) {
        reset();
        return 0.0f;
    }
    if (std::fabs(mZ1) < 1e-18f) mZ1 = 0.0f;
    if (std::fabs(mZ2) < 1e-18f) mZ2 = 0.0f;
    return out;
}

} // namespace arbiter
