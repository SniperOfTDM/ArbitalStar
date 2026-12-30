#include "dsp/spatial/HeadTracker.h"

#include <cmath>
#include <cstdint>
#include <iomanip>
#include <iostream>

int main() {
    arbiter::HeadTracker ht;
    ht.setEnabled(true);
    ht.setOutputLatencyNs(0); // Pure sensor-age horizon mode
    ht.setBluetoothActive(false);

    // Feed 200 Hz moving samples at 90 deg/s for 200 ms to spin up omega
    constexpr int64_t kPeriodNs = 5000000LL;
    int64_t lastTsNs = 0;
    float yaw = 0.0f, pitch = 0.0f;
    for (int i = 0; i <= 40; ++i) {
        lastTsNs = static_cast<int64_t>(i) * kPeriodNs;
        double trueYaw = 90.0 * (static_cast<double>(lastTsNs) * 1e-9);
        auto q = arbiter::HeadTracker::yawPitchDegToQuat(trueYaw, 0.0);
        ht.submitQuaternion(static_cast<float>(q.x), static_cast<float>(q.y),
                            static_cast<float>(q.z), static_cast<float>(q.w), lastTsNs);
        ht.evaluateAt(lastTsNs, yaw, pitch);
    }

    // 1. Sensor age = 8 ms -> prediction horizon = 16 ms
    ht.evaluateAt(lastTsNs + 8000000LL, yaw, pitch);
    auto tel8 = ht.getTelemetry();

    // 2. Sensor age = 20 ms -> prediction horizon = 30 ms (capped)
    ht.evaluateAt(lastTsNs + 20000000LL, yaw, pitch);
    auto tel20 = ht.getTelemetry();

    // 3. Sensor age = 60 ms (> 50 ms) -> 0 ms (prediction disabled, holds last quaternion)
    float yawHold = 0.0f, pitchHold = 0.0f;
    ht.evaluateAt(lastTsNs + 60000000LL, yawHold, pitchHold);
    auto tel60 = ht.getTelemetry();

    // Verify hold at 100 ms equals hold at 60 ms (no runaway drift)
    float yawHold2 = 0.0f, pitchHold2 = 0.0f;
    ht.evaluateAt(lastTsNs + 100000000LL, yawHold2, pitchHold2);

    // 4. Bluetooth A2DP always disables prediction regardless of sensor age
    ht.setBluetoothActive(true);
    ht.evaluateAt(lastTsNs + 10000000LL, yaw, pitch);
    auto telBt = ht.getTelemetry();

    std::cout << std::fixed << std::setprecision(2)
              << "test_sensor_age_prediction: "
              << "age=8ms->horizon=" << tel8.predictionHorizonMs << "ms(active=" << tel8.predictionEnabled << "), "
              << "age=20ms->horizon=" << tel20.predictionHorizonMs << "ms(active=" << tel20.predictionEnabled << "), "
              << "age=60ms->horizon=" << tel60.predictionHorizonMs << "ms(active=" << tel60.predictionEnabled << "), "
              << "holdDiff=" << std::abs(yawHold2 - yawHold) << "deg, "
              << "BT->horizon=" << telBt.predictionHorizonMs << "ms(active=" << telBt.predictionEnabled << ")\n";

    if (std::abs(tel8.predictionHorizonMs - 16.0f) > 0.2f || !tel8.predictionEnabled ||
        std::abs(tel20.predictionHorizonMs - 30.0f) > 0.2f || !tel20.predictionEnabled ||
        tel60.predictionHorizonMs > 0.01f || tel60.predictionEnabled ||
        std::abs(yawHold2 - yawHold) > 1e-4f ||
        telBt.predictionHorizonMs > 0.01f || telBt.predictionEnabled) {
        std::cerr << "[FAIL] Sensor-age prediction horizon failed gate!\n";
        return 1;
    }
    std::cout << "test_sensor_age_prediction PASSED!\n";
    return 0;
}
