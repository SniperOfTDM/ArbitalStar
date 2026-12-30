#include "dsp/spatial/DopplerEngine.h"
#include "dsp/spatial/SpatializerNode.h"

#include <cmath>
#include <complex>
#include <iomanip>
#include <iostream>
#include <vector>

namespace {
constexpr double kPi = 3.14159265358979323846;

double estimatePeakFreqHz(const std::vector<float>& buf, int sr, double fMin, double fMax, double stepHz) {
    double bestFreq = fMin;
    double bestMag = -1.0;
    const int n = static_cast<int>(buf.size());
    for (double f = fMin; f <= fMax; f += stepHz) {
        std::complex<double> s(0.0, 0.0);
        const double w = -2.0 * kPi * f / static_cast<double>(sr);
        for (int i = 0; i < n; ++i) {
            s += static_cast<double>(buf[static_cast<size_t>(i)]) *
                 std::complex<double>(std::cos(w * i), std::sin(w * i));
        }
        double m = std::abs(s);
        if (m > bestMag) {
            bestMag = m;
            bestFreq = f;
        }
    }
    return bestFreq;
}
} // namespace

int main() {
    // 1. Source at (0, 0, -10) moving at 10 m/s TOWARD listener at origin: v = (0, 0, +10)
    float scaleApproach = arbiter::DopplerEngine::computeScale(0.0f, 0.0f, -10.0f, 0.0f, 0.0f, 10.0f);
    // 2. Source receding at 10 m/s: v = (0, 0, -10)
    float scaleRecede = arbiter::DopplerEngine::computeScale(0.0f, 0.0f, -10.0f, 0.0f, 0.0f, -10.0f);
    // 3. Extreme speed clamp check ([0.5, 2.0])
    float scaleMaxClamp = arbiter::DopplerEngine::computeScale(0.0f, 0.0f, -10.0f, 0.0f, 0.0f, 330.0f);
    float scaleMinClamp = arbiter::DopplerEngine::computeScale(0.0f, 0.0f, -10.0f, 0.0f, 0.0f, -500.0f);

    // 4. Verify SpatializerNode Doppler integration (default OFF -> 1.0, ON with 10 m/s -> ~1.030)
    arbiter::SpatializerNode node;
    node.setPosition(0.0f, 0.0f, -10.0f);
    float scaleOff = node.getDopplerScale();
    node.setDopplerEnabled(true);
    node.setSourceVelocity(0.0f, 0.0f, 10.0f);
    float scaleNodeOn = node.getDopplerScale();

    // 5. Synthesize 1 kHz sine and verify resampled pitch shifts by +3.0% (~1030 Hz) and -2.83% (~971.7 Hz)
    constexpr int kSr = 48000;
    constexpr int kInLen = 8192;
    std::vector<float> sine(kInLen);
    for (int i = 0; i < kInLen; ++i) {
        sine[static_cast<size_t>(i)] = static_cast<float>(std::sin(2.0 * kPi * 1000.0 * i / kSr));
    }
    std::vector<float> outApp(4096), outRec(4096);
    int nApp = arbiter::DopplerEngine::resampleMonoVarispeed(sine.data(), kInLen, scaleApproach, outApp.data(), 4096);
    int nRec = arbiter::DopplerEngine::resampleMonoVarispeed(sine.data(), kInLen, scaleRecede, outRec.data(), 4096);
    outApp.resize(static_cast<size_t>(nApp));
    outRec.resize(static_cast<size_t>(nRec));
    double fApp = estimatePeakFreqHz(outApp, kSr, 940.0, 1060.0, 0.5);
    double fRec = estimatePeakFreqHz(outRec, kSr, 940.0, 1060.0, 0.5);

    std::cout << std::fixed << std::setprecision(4)
              << "test_doppler_shift: approach=" << scaleApproach << " (exp 1.0300), recede=" << scaleRecede
              << " (exp 0.9717), clamps=[" << scaleMinClamp << ", " << scaleMaxClamp
              << "], nodeOff=" << scaleOff << ", nodeOn=" << scaleNodeOn
              << ", pitchApp=" << fApp << " Hz, pitchRec=" << fRec << " Hz\n";

    if (std::abs(scaleApproach - (343.0f / 333.0f)) > 1e-4f ||
        std::abs(scaleRecede - (343.0f / 353.0f)) > 1e-4f ||
        std::abs(scaleMaxClamp - 2.0f) > 1e-4f ||
        std::abs(scaleMinClamp - 0.5f) > 1e-4f ||
        std::abs(scaleOff - 1.0f) > 1e-5f ||
        std::abs(scaleNodeOn - scaleApproach) > 1e-4f ||
        std::abs(fApp - 1030.0) > 3.0 ||
        std::abs(fRec - 971.7) > 3.0) {
        std::cerr << "[FAIL] Doppler shift verification failed!\n";
        return 1;
    }
    std::cout << "test_doppler_shift PASSED!\n";
    return 0;
}
