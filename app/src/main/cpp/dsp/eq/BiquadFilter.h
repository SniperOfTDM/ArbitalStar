// Copyright (c) 2026 SniperOfTDM. All rights reserved.
// See LICENSE at the repository root.

#pragma once

namespace arbiter {

class BiquadFilter {
public:
    BiquadFilter();

    void setPeakingEQ(float sampleRate, float centerFreq, float gainDb, float q);
    float process(float in);
    void reset() { mZ1 = 0.0f; mZ2 = 0.0f; }

    void setCoefficients(float b0, float b1, float b2, float a1, float a2);
    void getCoefficients(float& b0, float& b1, float& b2, float& a1, float& a2) const;

private:
    float mB0, mB1, mB2;
    float mA1, mA2;
    float mZ1, mZ2;
};

} // namespace arbiter
