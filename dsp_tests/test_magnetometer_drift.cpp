#include "dsp/spatial/HeadTracker.h"

#include <cmath>
#include <cstdint>
#include <iomanip>
#include <iostream>

int main() {
    // 5-minute (300 s) static session with constant 0.015 deg/s gyro yaw drift (= 4.5 deg total drift)
    constexpr int64_t kDurationSec = 300;
    constexpr int64_t kSensorPeriodNs = 20000000LL; // 50 Hz
    constexpr int64_t kMagPeriodNs = 50000000LL;    // 20 Hz
    constexpr double kDriftDegPerSec = 0.015;       // 4.5 deg over 5 minutes

    auto runSession = [&](bool enableMagCorr, bool injectPerturbation) -> double {
        arbiter::HeadTracker ht;
        ht.setEnabled(true);
        ht.setOutputLatencyNs(0);
        ht.setBluetoothActive(false);
        ht.setMagnetometerDriftCorrectionEnabled(enableMagCorr);

        float lastYaw = 0.0f, lastPitch = 0.0f;
        int64_t nextMagNs = 0;
        for (int64_t nowNs = 0; nowNs <= kDurationSec * 1000000000LL; nowNs += kSensorPeriodNs) {
            double tSec = static_cast<double>(nowNs) * 1e-9;
            double driftedYaw = kDriftDegPerSec * tSec;
            auto qGame = arbiter::HeadTracker::yawPitchDegToQuat(driftedYaw, 0.0);
            ht.submitQuaternion(static_cast<float>(qGame.x), static_cast<float>(qGame.y),
                                static_cast<float>(qGame.z), static_cast<float>(qGame.w), nowNs);

            if (nowNs >= nextMagNs) {
                // True world yaw is 0 deg (static phone); optionally inject 25 deg magnetic perturbation between 100..130 s
                double magYaw = (injectPerturbation && tSec >= 100.0 && tSec <= 130.0) ? 25.0 : 0.0;
                auto qMag = arbiter::HeadTracker::yawPitchDegToQuat(magYaw, 0.0);
                ht.submitMagnetometerQuaternion(static_cast<float>(qMag.x), static_cast<float>(qMag.y),
                                                static_cast<float>(qMag.z), static_cast<float>(qMag.w), nowNs);
                nextMagNs += kMagPeriodNs;
            }
            ht.evaluateAt(nowNs, lastYaw, lastPitch);
        }
        return std::abs(static_cast<double>(lastYaw));
    };

    double driftOff = runSession(false, false);
    double driftOn = runSession(true, false);
    double driftPerturbed = runSession(true, true);

    std::cout << std::fixed << std::setprecision(4)
              << "test_magnetometer_drift (5-min static, 4.5 deg gyro drift): "
              << "magOFF=" << driftOff << " deg (> 3.0 deg), "
              << "magON=" << driftOn << " deg (gate < 0.5 deg), "
              << "magON+25degPerturb=" << driftPerturbed << " deg (gate < 0.5 deg)\n";

    if (driftOff <= 3.0 || driftOn >= 0.5 || driftPerturbed >= 0.5) {
        std::cerr << "[FAIL] Magnetometer drift correction failed gate!\n";
        return 1;
    }
    std::cout << "test_magnetometer_drift PASSED!\n";
    return 0;
}
