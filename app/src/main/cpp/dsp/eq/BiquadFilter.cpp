#include "BiquadFilter.h"
#include <cmath>

#ifndef M_PI
#define M_PI 3.14159265358979323846
#endif

namespace arbiter {

BiquadFilter::BiquadFilter()
    : mB0(1.0f), mB1(0.0f), mB2(0.0f), mA1(0.0f), mA2(0.0f), mZ1(0.0f), mZ2(0.0f) {}

void BiquadFilter::setPeakingEQ(float sampleRate, float centerFreq, float gainDb, float q) {
    float A = std::pow(10.0f, gainDb / 40.0f);
    float w0 = 2.0f * static_cast<float>(M_PI) * centerFreq / sampleRate;
    float alpha = std::sin(w0) / (2.0f * q);
    float cosW0 = std::cos(w0);

    float a0 = 1.0f + alpha / A;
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
    float out = in * mB0 + mZ1;
    mZ1 = in * mB1 - out * mA1 + mZ2;
    mZ2 = in * mB2 - out * mA2;
    return out;
}

} // namespace arbiter
