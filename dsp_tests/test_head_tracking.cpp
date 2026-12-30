#include "dsp/spatial/HeadTracker.h"

#include <algorithm>
#include <cmath>
#include <cstdint>
#include <iomanip>
#include <iostream>
#include <vector>

namespace {

constexpr double kPi = 3.14159265358979323846;

struct Rng64 {
    uint64_t state = 0x123456789ABCDEF1ULL;
    uint64_t nextU64() {
        uint64_t x = state;
        x ^= x << 13;
        x ^= x >> 7;
        x ^= x << 17;
        state = x;
        return x;
    }
    double uniform01() {
        return (static_cast<double>(nextU64() >> 11) + 0.5) * (1.0 / 9007199254740992.0);
    }
    double gaussian() {
        double u1 = std::max(1e-12, uniform01());
        double u2 = uniform01();
        return std::sqrt(-2.0 * std::log(u1)) * std::cos(2.0 * kPi * u2);
    }
};

double wrapDiffDeg(double a, double b) {
    double d = std::fmod(a - b, 360.0);
    if (d > 180.0) d -= 360.0;
    if (d < -180.0) d += 360.0;
    return d;
}

} // namespace

int main() {
    int failures = 0;
    auto expect = [&](bool cond, const char* msg) {
        if (!cond) {
            std::cerr << "[FAIL] " << msg << "\n";
            ++failures;
        }
    };

    // -------------------------------------------------------------------------
    // Q4.4: Rest jitter test — 30 s stationary @ 200 Hz with realistic 0.08 deg RMS MEMS noise
    // Gate: output RMS < 0.05 deg
    // -------------------------------------------------------------------------
    {
        arbiter::HeadTracker ht;
        ht.setEnabled(true);
        ht.setOutputLatencyNs(15000000LL); // 15 ms wired audio latency
        ht.setBluetoothActive(false);

        Rng64 rng;
        constexpr double kNoiseRmsDeg = 0.08;
        constexpr int64_t kSensorPeriodNs = 5000000LL;  // 200 Hz
        constexpr int64_t kAudioBlockNs = 5333333LL;    // 256 frames @ 48 kHz
        constexpr int64_t kDurationNs = 30000000000LL;  // 30 s

        int64_t nextSensorNs = 0;
        double sumSqYaw = 0.0, sumSqPitch = 0.0;
        int samples = 0;

        for (int64_t nowNs = 0; nowNs < kDurationNs; nowNs += kAudioBlockNs) {
            while (nextSensorNs <= nowNs) {
                double ny = rng.gaussian() * kNoiseRmsDeg;
                double np = rng.gaussian() * kNoiseRmsDeg;
                auto q = arbiter::HeadTracker::yawPitchDegToQuat(ny, np);
                ht.submitQuaternion(static_cast<float>(q.x), static_cast<float>(q.y),
                                    static_cast<float>(q.z), static_cast<float>(q.w), nextSensorNs);
                nextSensorNs += kSensorPeriodNs;
            }
            float yaw = 0.0f, pitch = 0.0f;
            if (ht.evaluateAt(nowNs, yaw, pitch) && nowNs >= 1000000000LL) {
                sumSqYaw += static_cast<double>(yaw) * yaw;
                sumSqPitch += static_cast<double>(pitch) * pitch;
                ++samples;
            }
        }
        double yawRms = std::sqrt(sumSqYaw / std::max(1, samples));
        double pitchRms = std::sqrt(sumSqPitch / std::max(1, samples));
        std::cout << std::fixed << std::setprecision(4)
                  << "Q4.4 Rest jitter (30 s @ 200 Hz): yawRMS=" << yawRms
                  << " deg, pitchRMS=" << pitchRms << " deg (gate < 0.05 deg)\n";
        expect(yawRms < 0.05, "Rest yaw RMS jitter >= 0.05 deg");
        expect(pitchRms < 0.05, "Rest pitch RMS jitter >= 0.05 deg");
    }

    // -------------------------------------------------------------------------
    // Q4.5 & Q4.6: Slow 20 deg/s sweep (lag < 1.0 deg & no staircase)
    // and Fast 180 deg/s sweep (lag < 2.0 deg with 15 ms wired audio latency compensation)
    // -------------------------------------------------------------------------
    auto runSweep = [&](double rateDegPerSec, double maxErrGateDeg, bool checkNoStaircase) {
        arbiter::HeadTracker ht;
        ht.setEnabled(true);
        constexpr int64_t kLatencyNs = 15000000LL; // 15 ms wired output latency
        ht.setOutputLatencyNs(kLatencyNs);
        ht.setBluetoothActive(false);

        Rng64 rng;
        constexpr int64_t kSensorPeriodNs = 5000000LL; // 200 Hz
        constexpr int64_t kAudioBlockNs = 5333333LL;   // 187.5 Hz audio callback
        constexpr int64_t kDurationNs = 5000000000LL;  // 5 s

        int64_t nextSensorNs = 0;
        double sumSqErr = 0.0;
        double maxErr = 0.0;
        int count = 0;

        double prevYaw = 0.0;
        bool hasPrev = false;
        int zeroSteps = 0;
        double maxStepDeg = 0.0;

        for (int64_t nowNs = 0; nowNs < kDurationNs; nowNs += kAudioBlockNs) {
            while (nextSensorNs <= nowNs) {
                double tSec = static_cast<double>(nextSensorNs) * 1e-9;
                double trueYaw = rateDegPerSec * tSec + rng.gaussian() * 0.05;
                auto q = arbiter::HeadTracker::yawPitchDegToQuat(trueYaw, 0.0);
                ht.submitQuaternion(static_cast<float>(q.x), static_cast<float>(q.y),
                                    static_cast<float>(q.z), static_cast<float>(q.w), nextSensorNs);
                nextSensorNs += kSensorPeriodNs;
            }
            float yaw = 0.0f, pitch = 0.0f;
            if (ht.evaluateAt(nowNs, yaw, pitch) && nowNs >= 400000000LL) {
                // Ground-truth orientation at exact acoustic ear arrival time (now + outputLatency)
                double tRenderSec = static_cast<double>(nowNs + kLatencyNs) * 1e-9;
                double trueRenderYaw = rateDegPerSec * tRenderSec;
                double err = std::abs(wrapDiffDeg(yaw, trueRenderYaw));
                sumSqErr += err * err;
                if (err > maxErr) maxErr = err;
                ++count;

                if (hasPrev) {
                    double step = std::abs(wrapDiffDeg(yaw, prevYaw));
                    if (step < 0.01) ++zeroSteps;
                    if (step > maxStepDeg) maxStepDeg = step;
                }
                prevYaw = yaw;
                hasPrev = true;
            }
        }
        double rmsErr = std::sqrt(sumSqErr / std::max(1, count));
        auto tel = ht.getTelemetry();
        std::cout << std::fixed << std::setprecision(3)
                  << "Q4.5 Sweep " << rateDegPerSec << " deg/s: RMS err=" << rmsErr
                  << " deg, max err=" << maxErr << " deg (gate < " << maxErrGateDeg
                  << " deg), predOffset=" << tel.predictionOffsetMs << " ms\n";
        expect(rmsErr < maxErrGateDeg, "Sweep RMS orientation error exceeded gate");
        expect(maxErr < maxErrGateDeg, "Sweep max orientation error exceeded gate");
        if (checkNoStaircase) {
            // At 20 deg/s and 5.33 ms audio blocks, ideal step is ~0.107 deg/block.
            // A 50 Hz staircase would produce flat plateaus (zeroSteps > 50%) and >0.4 deg jumps.
            double flatPct = 100.0 * static_cast<double>(zeroSteps) / std::max(1, count);
            std::cout << "Q4.6 20 deg/s smoothness: flatSteps=" << flatPct
                      << "%, maxStep=" << maxStepDeg << " deg/block\n";
            expect(flatPct < 5.0, "Staircase flat steps detected in 20 deg/s sweep");
            expect(maxStepDeg < 0.35, "Staircase jump detected in 20 deg/s sweep");
        }
    };

    runSweep(20.0, 1.0, true);
    runSweep(180.0, 2.0, false);

    // -------------------------------------------------------------------------
    // Q4.2 & Q4.3: Bluetooth disables audio-latency prediction, and sensor stall clamps at 30 ms
    // -------------------------------------------------------------------------
    {
        arbiter::HeadTracker ht;
        ht.setEnabled(true);
        ht.setOutputLatencyNs(160000000LL); // 160 ms BT A2DP latency
        ht.setBluetoothActive(true);

        auto q0 = arbiter::HeadTracker::yawPitchDegToQuat(0.0, 0.0);
        auto q1 = arbiter::HeadTracker::yawPitchDegToQuat(1.0, 0.0);
        ht.submitQuaternion(static_cast<float>(q0.x), static_cast<float>(q0.y),
                            static_cast<float>(q0.z), static_cast<float>(q0.w), 0);
        ht.submitQuaternion(static_cast<float>(q1.x), static_cast<float>(q1.y),
                            static_cast<float>(q1.z), static_cast<float>(q1.w), 5000000LL);
        float yaw = 0.0f, pitch = 0.0f;
        ht.evaluateAt(5000000LL, yaw, pitch);
        auto telBt = ht.getTelemetry();
        expect(!telBt.predictionEnabled && telBt.predictionOffsetMs < 1.0f,
               "BT A2DP did not disable audio-latency prediction");

        // Wired stall clamp test: sensor stops for 500 ms -> prediction offset must clamp <= 30 ms
        ht.setBluetoothActive(false);
        ht.setOutputLatencyNs(20000000LL);
        ht.evaluateAt(500000000LL, yaw, pitch);
        auto telStall = ht.getTelemetry();
        expect(telStall.predictionOffsetMs <= 30.01f, "Extrapolation exceeded 30 ms safety clamp");
        std::cout << "Q4.3 BT predEnabled=" << telBt.predictionEnabled
                  << ", stall clamp predOffset=" << telStall.predictionOffsetMs << " ms\n";
    }

    if (failures > 0) {
        std::cerr << "test_head_tracking FAILED (" << failures << ")\n";
        return 1;
    }
    std::cout << "test_head_tracking PASSED!\n";
    return 0;
}
