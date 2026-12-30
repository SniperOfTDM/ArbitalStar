#include "dsp/spatial/SpatializerNode.h"

#include <cmath>
#include <iomanip>
#include <iostream>

int main() {
    arbiter::SpatializerNode node;
    node.setPhysicalDistanceRolloffEnabled(true);

    // Gate 1: Exponent 1.0 -> at 10x reference distance (10 m vs 1 m), gain == -20.0 dB
    node.setDistanceRolloffExponent(1.0f);
    float g1 = node.getDistanceGain(1.0f);
    float g10 = node.getDistanceGain(10.0f);
    double db10 = 20.0 * std::log10(static_cast<double>(g10) / static_cast<double>(g1));

    // Gate 2: Exponent 0.5 -> at 10x distance, gain == -10.0 dB
    node.setDistanceRolloffExponent(0.5f);
    double db10Half = 20.0 * std::log10(static_cast<double>(node.getDistanceGain(10.0f)));

    // Gate 3: Exponent 2.0 -> at 10x distance, gain == -40.0 dB
    node.setDistanceRolloffExponent(2.0f);
    double db10Sq = 20.0 * std::log10(static_cast<double>(node.getDistanceGain(10.0f)));

    // Gate 4: General non-power exponent (1.5 via LUT, zero pow() on audio thread) -> at 10x distance, -30.0 dB
    node.setDistanceRolloffExponent(1.5f);
    double db10Lut = 20.0 * std::log10(static_cast<double>(node.getDistanceGain(10.0f)));

    std::cout << std::fixed << std::setprecision(3)
              << "test_distance_rolloff: exp=1.0 @10m=" << db10 << " dB (expected -20.0), "
              << "exp=0.5=" << db10Half << " dB (-10.0), "
              << "exp=2.0=" << db10Sq << " dB (-40.0), "
              << "exp=1.5(LUT)=" << db10Lut << " dB (-30.0)\n";

    if (std::abs(db10 - (-20.0)) > 0.1 ||
        std::abs(db10Half - (-10.0)) > 0.1 ||
        std::abs(db10Sq - (-40.0)) > 0.1 ||
        std::abs(db10Lut - (-30.0)) > 0.25) {
        std::cerr << "[FAIL] Distance rolloff attenuation mismatch!\n";
        return 1;
    }
    std::cout << "test_distance_rolloff PASSED!\n";
    return 0;
}
