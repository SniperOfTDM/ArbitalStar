// Copyright (c) 2026 SniperOfTDM. All rights reserved.
// See LICENSE at the repository root.

#pragma once

#include <algorithm>
#include <atomic>
#include <cmath>
#include <cstdint>

namespace arbiter {

/**
 * Lock-free native quaternion head tracker with audio-latency SLERP prediction
 * and constant-velocity alpha-beta quaternion smoothing (Q4).
 *
 * - Producer (sensor / JNI thread @ 100-200 Hz) pushes raw unit quaternions + monotonic ns timestamps.
 * - Consumer (audio thread) evaluates the predicted, smoothed relative yaw/pitch at
 *   tRender = nowNs + outputLatencyNs (clamped to max 30 ms beyond last sensor timestamp,
 *   and with audio-latency compensation disabled automatically when Bluetooth A2DP is active).
 * - Zero heap allocations, zero mutexes, zero syscalls on audio thread.
 */
class HeadTracker {
public:
    static constexpr double kMaxExtrapolationSec = 0.030; // Q4.2: clamp prediction to max 30 ms
    static constexpr double kMaxSensorAgeSec = 0.050;     // Q7.3.2: > 50 ms sensor pause -> stop predicting
    static constexpr double kMagMaxYawDiffDeg = 3.0;      // Q7.3.1: reject perturbed mag if diff >= 3 deg
    static constexpr double kMagMinStableSec = 2.0;       // Q7.3.1: require 2 s stable agreement before fusing
    static constexpr double kMagMaxCorrRateDegPerSec = 0.5; // Q7.3.1: slow drift correction <= 0.5 deg/s
    static constexpr double kDefaultAlpha = 0.35;
    static constexpr double kDefaultBeta = 0.05;
    static constexpr double kPi = 3.14159265358979323846;
    static constexpr double kRadToDeg = 180.0 / kPi;

    struct Quat {
        double x = 0.0;
        double y = 0.0;
        double z = 0.0;
        double w = 1.0;

        static Quat identity() { return {0.0, 0.0, 0.0, 1.0}; }

        void normalize() {
            const double n = std::sqrt(x * x + y * y + z * z + w * w);
            if (n > 1e-12) {
                const double inv = 1.0 / n;
                x *= inv; y *= inv; z *= inv; w *= inv;
            } else {
                x = 0.0; y = 0.0; z = 0.0; w = 1.0;
            }
        }

        Quat conjugate() const { return {-x, -y, -z, w}; }

        double dot(const Quat& o) const {
            return x * o.x + y * o.y + z * o.z + w * o.w;
        }

        Quat operator*(const Quat& o) const {
            return {
                w * o.x + x * o.w + y * o.z - z * o.y,
                w * o.y - x * o.z + y * o.w + z * o.x,
                w * o.z + x * o.y - y * o.x + z * o.w,
                w * o.w - x * o.x - y * o.y - z * o.z
            };
        }
    };

    struct Telemetry {
        float lastSensorAgeMs = 0.0f;
        float audioLatencyMs = 0.0f;
        float predictionOffsetMs = 0.0f;
        bool predictionEnabled = false;
        float predictionHorizonMs = 0.0f;
        float magnetometerCorrectionDeg = 0.0f;
    };

    static float computeSensorAgeHorizonMs(float sensorAgeMs, bool btActive) {
        if (btActive || !std::isfinite(sensorAgeMs) || sensorAgeMs < 0.0f || sensorAgeMs > 50.0f) {
            return 0.0f;
        }
        return std::min(30.0f, 2.0f * sensorAgeMs);
    }

    static Quat slerp(Quat a, Quat b, double t) {
        double d = a.dot(b);
        if (d < 0.0) {
            b.x = -b.x; b.y = -b.y; b.z = -b.z; b.w = -b.w;
            d = -d;
        }
        if (d > 0.99995) {
            Quat out{
                a.x + t * (b.x - a.x),
                a.y + t * (b.y - a.y),
                a.z + t * (b.z - a.z),
                a.w + t * (b.w - a.w)
            };
            out.normalize();
            return out;
        }
        const double theta0 = std::acos(std::clamp(d, -1.0, 1.0));
        const double sinTheta0 = std::sin(theta0);
        const double theta = theta0 * t;
        const double s0 = std::sin(theta0 - theta) / sinTheta0;
        const double s1 = std::sin(theta) / sinTheta0;
        Quat out{
            s0 * a.x + s1 * b.x,
            s0 * a.y + s1 * b.y,
            s0 * a.z + s1 * b.z,
            s0 * a.w + s1 * b.w
        };
        out.normalize();
        return out;
    }

    // Exponential map exp(0.5 * [wx, wy, wz]) -> unit quaternion
    static Quat fromRotVec(double rx, double ry, double rz) {
        const double ang = std::sqrt(rx * rx + ry * ry + rz * rz);
        if (ang < 1e-9) {
            Quat q{0.5 * rx, 0.5 * ry, 0.5 * rz, 1.0};
            q.normalize();
            return q;
        }
        const double half = 0.5 * ang;
        const double s = std::sin(half) / ang;
        return {rx * s, ry * s, rz * s, std::cos(half)};
    }

    // Logarithm map: shortest rotation vector (rad) corresponding to unit quaternion q
    static void toRotVec(Quat q, double& rx, double& ry, double& rz) {
        if (q.w < 0.0) {
            q.x = -q.x; q.y = -q.y; q.z = -q.z; q.w = -q.w;
        }
        const double vNorm = std::sqrt(q.x * q.x + q.y * q.y + q.z * q.z);
        if (vNorm < 1e-12) {
            rx = ry = rz = 0.0;
            return;
        }
        const double ang = 2.0 * std::atan2(vNorm, std::clamp(q.w, -1.0, 1.0));
        const double scale = ang / vNorm;
        rx = q.x * scale;
        ry = q.y * scale;
        rz = q.z * scale;
    }

    // Extracts relative Yaw (+right, deg) and Pitch (+up, deg) from relative ENU rotation quaternion.
    // Convention: device rotation around +Z (world up) = -yaw (CCW = left), around +X = pitch.
    static void quatToYawPitchDeg(const Quat& q, float& outYawDeg, float& outPitchDeg) {
        // Rotate forward horizontal unit vector (0, 1, 0) in ENU by q
        const double x = q.x, y = q.y, z = q.z, w = q.w;
        const double fx = 2.0 * (x * y - w * z);
        const double fy = 1.0 - 2.0 * (x * x + z * z);
        const double fz = 2.0 * (y * z + w * x);
        // Right = +X, Forward = +Y, Up = +Z
        const double yaw = std::atan2(fx, fy) * kRadToDeg;
        const double horiz = std::sqrt(fx * fx + fy * fy);
        const double pitch = std::atan2(fz, std::max(horiz, 1e-12)) * kRadToDeg;
        outYawDeg = static_cast<float>(yaw);
        outPitchDeg = static_cast<float>(std::clamp(pitch, -85.0, 85.0));
    }

    // Constructs unit quaternion from yaw (+right, deg) and pitch (+up, deg) in ENU frame
    static Quat yawPitchDegToQuat(double yawDeg, double pitchDeg) {
        const double yawRad = -yawDeg * (kPi / 180.0); // CCW around +Z is left (-yaw)
        const double pitchRad = pitchDeg * (kPi / 180.0);
        const Quat qYaw{0.0, 0.0, std::sin(0.5 * yawRad), std::cos(0.5 * yawRad)};
        const Quat qPitch{std::sin(0.5 * pitchRad), 0.0, 0.0, std::cos(0.5 * pitchRad)};
        Quat q = qYaw * qPitch;
        q.normalize();
        return q;
    }

    void setEnabled(bool enabled) {
        mEnabled.store(enabled, std::memory_order_release);
        if (!enabled) {
            mResetRequested.store(true, std::memory_order_release);
        }
    }

    bool isEnabled() const { return mEnabled.load(std::memory_order_acquire); }

    void setAnchorSpherical(float anchorAzDeg, float anchorElDeg, float distanceM) {
        mAnchorAzDeg.store(anchorAzDeg, std::memory_order_relaxed);
        mAnchorElDeg.store(anchorElDeg, std::memory_order_relaxed);
        mAnchorDistM.store(std::clamp(distanceM, 0.05f, 10.0f), std::memory_order_relaxed);
    }

    void recenter() {
        mRecenterRequested.store(true, std::memory_order_release);
    }

    void setOutputLatencyNs(int64_t latencyNs) {
        mOutputLatencyNs.store(std::max<int64_t>(0, latencyNs), std::memory_order_relaxed);
    }

    void setBluetoothActive(bool bt) {
        mBluetoothActive.store(bt, std::memory_order_relaxed);
    }

    // Q7 Stage 3.1: Optional slow magnetometer yaw drift correction (default OFF)
    void setMagnetometerDriftCorrectionEnabled(bool enabled) {
        mMagDriftEnabled.store(enabled, std::memory_order_release);
        if (!enabled) {
            mMagResetRequested.store(true, std::memory_order_release);
        }
    }

    bool isMagnetometerDriftCorrectionEnabled() const {
        return mMagDriftEnabled.load(std::memory_order_acquire);
    }

    // Q7 Stage 3.2: Optional sensor-age horizon cap on wired audio-latency prediction
    void setSensorAgeHorizonCapEnabled(bool enabled) {
        mSensorAgeHorizonCap.store(enabled, std::memory_order_relaxed);
    }

    // Producer (sensor/JNI thread): submits parallel TYPE_ROTATION_VECTOR (magnetometer) quaternion
    void submitMagnetometerQuaternion(float qx, float qy, float qz, float qw, int64_t timestampNs) {
        if (!std::isfinite(qx) || !std::isfinite(qy) || !std::isfinite(qz) || !std::isfinite(qw)) return;
        Quat q{qx, qy, qz, qw};
        q.normalize();
        uint64_t seq = mMagSeqLock.load(std::memory_order_relaxed);
        mMagSeqLock.store(seq + 1, std::memory_order_release);
        if (mHasMagSample && mMagLatestQ.dot(q) < 0.0) {
            q.x = -q.x; q.y = -q.y; q.z = -q.z; q.w = -q.w;
        }
        mMagLatestQ = q;
        mMagLatestTsNs = timestampNs;
        mHasMagSample = true;
        mMagSeqLock.store(seq + 2, std::memory_order_release);
        mMagSampleGen.fetch_add(1, std::memory_order_release);
    }

    // Producer (sensor/JNI thread): submits raw quaternion (qx, qy, qz, qw) + monotonic timestamp (ns).
    void submitQuaternion(float qx, float qy, float qz, float qw, int64_t timestampNs) {
        if (!std::isfinite(qx) || !std::isfinite(qy) || !std::isfinite(qz) || !std::isfinite(qw)) return;
        Quat q{qx, qy, qz, qw};
        q.normalize();

        // Single-producer seqlock write of latest two samples
        uint64_t seq = mSeqLock.load(std::memory_order_relaxed);
        mSeqLock.store(seq + 1, std::memory_order_release);
        if (mHasSensorSample) {
            mPrevQ = mLatestQ;
            mPrevTsNs = mLatestTsNs;
            if (mPrevQ.dot(q) < 0.0) {
                q.x = -q.x; q.y = -q.y; q.z = -q.z; q.w = -q.w;
            }
        } else {
            mPrevQ = q;
            mPrevTsNs = timestampNs;
            mHasSensorSample = true;
        }
        mLatestQ = q;
        mLatestTsNs = timestampNs;
        mSeqLock.store(seq + 2, std::memory_order_release);
        mSampleGen.fetch_add(1, std::memory_order_release);
    }

    // Consumer (audio thread or host test): updates alpha-beta filter with any new sensor sample,
    // extrapolates forward to tRender = nowNs + outputLatencyNs (clamped to 30 ms, disabled on BT),
    // and outputs smoothed/predicted relative yaw & pitch (deg).
    bool evaluateAt(int64_t nowNs, float& outYawDeg, float& outPitchDeg) {
        if (mResetRequested.exchange(false, std::memory_order_acq_rel)) {
            mFilterInitialized = false;
            mHasAnchorQ = false;
            mHasMagAnchorQ = false;
            mMagYawCorrectionDeg = 0.0;
            mMagStableSec = 0.0;
            mHasPrevMagDiff = false;
            mLastMagTsNs = 0;
            mLastConsumedMagGen = mMagSampleGen.load(std::memory_order_acquire);
            mTelemetryMagCorrDeg.store(0.0f, std::memory_order_relaxed);
            mOmegaX = mOmegaY = mOmegaZ = 0.0;
            mLastConsumedGen = mSampleGen.load(std::memory_order_acquire);
            return false;
        }
        if (mMagResetRequested.exchange(false, std::memory_order_acq_rel)) {
            mHasMagAnchorQ = false;
            mMagYawCorrectionDeg = 0.0;
            mMagStableSec = 0.0;
            mHasPrevMagDiff = false;
            mLastMagTsNs = 0;
            mLastConsumedMagGen = mMagSampleGen.load(std::memory_order_acquire);
            mTelemetryMagCorrDeg.store(0.0f, std::memory_order_relaxed);
        }

        // Snapshot latest sensor pair via lock-free seqlock read
        Quat q1{};
        int64_t t1 = 0;
        uint64_t gen = 0;
        bool readOk = false;
        for (int attempt = 0; attempt < 4; ++attempt) {
            uint64_t s1 = mSeqLock.load(std::memory_order_acquire);
            if (s1 & 1ULL) continue;
            q1 = mLatestQ; t1 = mLatestTsNs;
            gen = mSampleGen.load(std::memory_order_acquire);
            std::atomic_thread_fence(std::memory_order_acquire);
            uint64_t s2 = mSeqLock.load(std::memory_order_acquire);
            if (s1 == s2 && gen > 0) {
                readOk = true;
                break;
            }
        }
        if (!readOk) return false;

        if (mRecenterRequested.exchange(false, std::memory_order_acq_rel) || !mHasAnchorQ) {
            mAnchorQ = q1;
            mHasAnchorQ = true;
            mHasMagAnchorQ = false;
            mMagYawCorrectionDeg = 0.0;
            mMagStableSec = 0.0;
            mHasPrevMagDiff = false;
            mLastMagTsNs = 0;
            mTelemetryMagCorrDeg.store(0.0f, std::memory_order_relaxed);
            mAnchorSettleCount = 0;
            mQSmooth = Quat::identity();
            mOmegaX = mOmegaY = mOmegaZ = 0.0;
            mLastFilterTsNs = t1;
            mFilterInitialized = true;
            mLastConsumedGen = gen;
        }

        // Compute relative orientation from anchor: qRel = q1 * conj(qAnchor)
        Quat qRel = q1 * mAnchorQ.conjugate();
        qRel.normalize();

        if (!mFilterInitialized) {
            mQSmooth = qRel;
            mOmegaX = mOmegaY = mOmegaZ = 0.0;
            mLastFilterTsNs = t1;
            mFilterInitialized = true;
            mLastConsumedGen = gen;
        } else if (gen != mLastConsumedGen) {
            const double dt = std::clamp(static_cast<double>(t1 - mLastFilterTsNs) * 1e-9, 0.001, 0.100);

            // Settle initial anchor average over first 16 stationary samples so recentering never locks
            // onto a single MEMS gyro noise outlier.
            if (mAnchorSettleCount < 16) {
                double rx = 0.0, ry = 0.0, rz = 0.0;
                toRotVec(qRel, rx, ry, rz);
                const double relDeg = std::sqrt(rx * rx + ry * ry + rz * rz) * kRadToDeg;
                if (relDeg < 0.35) {
                    ++mAnchorSettleCount;
                    const double w = 1.0 / static_cast<double>(mAnchorSettleCount + 1);
                    mAnchorQ = slerp(mAnchorQ, q1, w);
                    qRel = q1 * mAnchorQ.conjugate();
                    qRel.normalize();
                } else {
                    mAnchorSettleCount = 16; // User is moving immediately; lock anchor as-is
                }
            }

            // 1. Predict filter state forward to t1 using smoothed angular velocity
            Quat qPred = fromRotVec(mOmegaX * dt, mOmegaY * dt, mOmegaZ * dt) * mQSmooth;
            qPred.normalize();

            // 2. Innovation error in tangent space (rad)
            Quat qErr = qRel * qPred.conjugate();
            qErr.normalize();
            double ex = 0.0, ey = 0.0, ez = 0.0;
            toRotVec(qErr, ex, ey, ez);
            const double errDeg = std::sqrt(ex * ex + ey * ey + ez * ez) * kRadToDeg;
            const double speedDegPerSec = std::sqrt(mOmegaX * mOmegaX + mOmegaY * mOmegaY + mOmegaZ * mOmegaZ) * kRadToDeg;

            // Adaptive noise floor: under stationary rest (<0.30 deg innovation & <3.0 deg/s), tighten
            // alpha-beta gain so resting MEMS jitter stays well below 0.05 deg RMS; full responsiveness on motion.
            const bool isRestNoise = (errDeg < 0.30 && speedDegPerSec < 3.0);
            const double effAlpha = isRestNoise ? 0.06 : kDefaultAlpha;
            const double effBeta = isRestNoise ? 0.002 : kDefaultBeta;

            // 3. Alpha-beta update on SO(3)
            mQSmooth = slerp(qPred, qRel, effAlpha);
            const double betaOverDt = effBeta / dt;
            mOmegaX += betaOverDt * ex;
            mOmegaY += betaOverDt * ey;
            mOmegaZ += betaOverDt * ez;
            if (isRestNoise) {
                // Gently bleed residual velocity bias when stationary
                mOmegaX *= 0.80;
                mOmegaY *= 0.80;
                mOmegaZ *= 0.80;
            }

            mLastFilterTsNs = t1;
            mLastConsumedGen = gen;
        }

        // 4. Sensor-age-aware + audio-latency SLERP prediction (Q4 + Q7 Stage 3.2)
        //    - BT A2DP always disables prediction regardless of sensor age
        //    - sensor_age > 50 ms (packet loss / sensor pause) stops predicting and holds last quaternion
        //    - Sensor-age prediction horizon = min(30 ms, 2 * sensor_age)
        const bool btActive = mBluetoothActive.load(std::memory_order_relaxed);
        const int64_t rawLatNs = mOutputLatencyNs.load(std::memory_order_relaxed);
        const int64_t effLatNs = btActive ? 0LL : rawLatNs;
        const double sensorAgeSec = std::max(0.0, static_cast<double>(nowNs - t1) * 1e-9);
        const float sensorAgeMs = static_cast<float>(sensorAgeSec * 1000.0);
        const float ageHorizonMs = computeSensorAgeHorizonMs(sensorAgeMs, btActive);
        const bool sensorStale = (sensorAgeSec > kMaxSensorAgeSec);

        double dtPredSec = 0.0;
        if (!btActive && !sensorStale) {
            if (effLatNs > 0) {
                const int64_t tRenderNs = nowNs + effLatNs;
                const double rawPredSec = std::clamp(
                    static_cast<double>(tRenderNs - mLastFilterTsNs) * 1e-9,
                    0.0,
                    kMaxExtrapolationSec
                );
                if (mSensorAgeHorizonCap.load(std::memory_order_relaxed)) {
                    dtPredSec = std::min(rawPredSec, static_cast<double>(ageHorizonMs) * 0.001);
                } else {
                    dtPredSec = rawPredSec;
                }
            } else {
                // No explicit output latency configured: predict purely by sensor-age horizon min(30ms, 2*age)
                dtPredSec = static_cast<double>(ageHorizonMs) * 0.001;
            }
        }

        Quat qFinal = mQSmooth;
        if (dtPredSec > 1e-6) {
            Quat qStep = fromRotVec(mOmegaX * dtPredSec, mOmegaY * dtPredSec, mOmegaZ * dtPredSec);
            qFinal = qStep * mQSmooth;
            qFinal.normalize();
        }

        quatToYawPitchDeg(qFinal, outYawDeg, outPitchDeg);

        // 5. Q7 Stage 3.1: Optional slow magnetometer yaw drift correction (<= 0.5 deg/s when |diff| < 3 deg stable for 2 s)
        if (mMagDriftEnabled.load(std::memory_order_acquire)) {
            Quat qMag{};
            int64_t tMag = 0;
            uint64_t magGen = 0;
            bool magReadOk = false;
            for (int attempt = 0; attempt < 4; ++attempt) {
                uint64_t s1 = mMagSeqLock.load(std::memory_order_acquire);
                if (s1 & 1ULL) continue;
                qMag = mMagLatestQ; tMag = mMagLatestTsNs;
                magGen = mMagSampleGen.load(std::memory_order_acquire);
                std::atomic_thread_fence(std::memory_order_acquire);
                uint64_t s2 = mMagSeqLock.load(std::memory_order_acquire);
                if (s1 == s2 && magGen > 0) {
                    magReadOk = true;
                    break;
                }
            }
            if (magReadOk) {
                if (!mHasMagAnchorQ) {
                    mMagAnchorQ = qMag;
                    mHasMagAnchorQ = true;
                    mLastMagTsNs = tMag;
                    mLastConsumedMagGen = magGen;
                } else if (magGen != mLastConsumedMagGen) {
                    const double dtMag = std::clamp(static_cast<double>(tMag - mLastMagTsNs) * 1e-9, 0.001, 0.500);
                    mLastMagTsNs = tMag;
                    mLastConsumedMagGen = magGen;

                    Quat qMagRel = qMag * mMagAnchorQ.conjugate();
                    qMagRel.normalize();
                    float magYawDeg = 0.0f, magPitchDeg = 0.0f;
                    quatToYawPitchDeg(qMagRel, magYawDeg, magPitchDeg);

                    double correctedGameYaw = static_cast<double>(outYawDeg) + mMagYawCorrectionDeg;
                    double yawDiff = std::fmod(static_cast<double>(magYawDeg) - correctedGameYaw, 360.0);
                    if (yawDiff > 180.0) yawDiff -= 360.0;
                    if (yawDiff < -180.0) yawDiff += 360.0;

                    const bool smallDiff = (std::abs(yawDiff) < kMagMaxYawDiffDeg);
                    const bool smoothMag = !mHasPrevMagDiff || (std::abs(yawDiff - mPrevMagYawDiff) < 1.0);
                    mPrevMagYawDiff = yawDiff;
                    mHasPrevMagDiff = true;

                    if (smallDiff && smoothMag) {
                        mMagStableSec = std::min(10.0, mMagStableSec + dtMag);
                        if (mMagStableSec >= kMagMinStableSec) {
                            const double maxStep = kMagMaxCorrRateDegPerSec * dtMag;
                            const double step = std::clamp(yawDiff, -maxStep, maxStep);
                            mMagYawCorrectionDeg += step;
                            // Wrap accumulated correction into [-180, +180]
                            if (mMagYawCorrectionDeg > 180.0) mMagYawCorrectionDeg -= 360.0;
                            if (mMagYawCorrectionDeg < -180.0) mMagYawCorrectionDeg += 360.0;
                        }
                    } else {
                        // Magnetic perturbation (metal / case) detected -> reject and reset stability timer
                        mMagStableSec = 0.0;
                    }
                }
            }
            double finalYaw = static_cast<double>(outYawDeg) + mMagYawCorrectionDeg;
            finalYaw = std::fmod(finalYaw, 360.0);
            if (finalYaw > 180.0) finalYaw -= 360.0;
            if (finalYaw < -180.0) finalYaw += 360.0;
            outYawDeg = static_cast<float>(finalYaw);
            mTelemetryMagCorrDeg.store(static_cast<float>(mMagYawCorrectionDeg), std::memory_order_relaxed);
        }

        // Publish lightweight telemetry
        const bool predActive = !btActive && !sensorStale && (dtPredSec > 1e-6);
        mTelemetrySensorAgeMs.store(sensorAgeMs, std::memory_order_relaxed);
        mTelemetryLatencyMs.store(static_cast<float>(rawLatNs) * 1e-6f, std::memory_order_relaxed);
        mTelemetryPredOffsetMs.store(static_cast<float>(dtPredSec * 1000.0), std::memory_order_relaxed);
        mTelemetryPredHorizonMs.store(ageHorizonMs, std::memory_order_relaxed);
        mTelemetryPredEnabled.store(predActive, std::memory_order_relaxed);
        return true;
    }

    // Convenience helper to map head yaw/pitch into anchored soundstage spherical coordinates
    void mapToAnchoredSpherical(float yawDeg, float pitchDeg,
                                float& outAzDeg, float& outElDeg, float& outDistM) const {
        float az = std::fmod(mAnchorAzDeg.load(std::memory_order_relaxed) - yawDeg, 360.0f);
        if (az < 0.0f) az += 360.0f;
        float el = std::clamp(mAnchorElDeg.load(std::memory_order_relaxed) + pitchDeg, -90.0f, 90.0f);
        outAzDeg = az;
        outElDeg = el;
        outDistM = mAnchorDistM.load(std::memory_order_relaxed);
    }

    Telemetry getTelemetry() const {
        return {
            mTelemetrySensorAgeMs.load(std::memory_order_relaxed),
            mTelemetryLatencyMs.load(std::memory_order_relaxed),
            mTelemetryPredOffsetMs.load(std::memory_order_relaxed),
            mTelemetryPredEnabled.load(std::memory_order_relaxed),
            mTelemetryPredHorizonMs.load(std::memory_order_relaxed),
            mTelemetryMagCorrDeg.load(std::memory_order_relaxed)
        };
    }

private:
    std::atomic<bool> mEnabled{false};
    std::atomic<bool> mResetRequested{false};
    std::atomic<bool> mRecenterRequested{false};
    std::atomic<int64_t> mOutputLatencyNs{0};
    std::atomic<bool> mBluetoothActive{false};
    std::atomic<bool> mMagDriftEnabled{false};
    std::atomic<bool> mMagResetRequested{false};
    std::atomic<bool> mSensorAgeHorizonCap{false};
    std::atomic<float> mAnchorAzDeg{0.0f};
    std::atomic<float> mAnchorElDeg{0.0f};
    std::atomic<float> mAnchorDistM{1.8f};

    // Seqlock-protected sensor pair (producer: JNI/sensor thread, consumer: audio thread)
    mutable std::atomic<uint64_t> mSeqLock{0};
    std::atomic<uint64_t> mSampleGen{0};
    bool mHasSensorSample = false;
    Quat mPrevQ{};
    int64_t mPrevTsNs = 0;
    Quat mLatestQ{};
    int64_t mLatestTsNs = 0;

    // Audio-thread-only filter state
    bool mHasAnchorQ = false;
    bool mFilterInitialized = false;
    int mAnchorSettleCount = 0;
    Quat mAnchorQ{};
    Quat mQSmooth{};
    double mOmegaX = 0.0;
    double mOmegaY = 0.0;
    double mOmegaZ = 0.0;
    int64_t mLastFilterTsNs = 0;
    uint64_t mLastConsumedGen = 0;

    // Seqlock-protected magnetometer rotation vector sample (Q7 Stage 3.1)
    mutable std::atomic<uint64_t> mMagSeqLock{0};
    std::atomic<uint64_t> mMagSampleGen{0};
    bool mHasMagSample = false;
    Quat mMagLatestQ{};
    int64_t mMagLatestTsNs = 0;

    // Audio-thread-only magnetometer drift fusion state
    bool mHasMagAnchorQ = false;
    Quat mMagAnchorQ{};
    double mMagYawCorrectionDeg = 0.0;
    double mMagStableSec = 0.0;
    double mPrevMagYawDiff = 0.0;
    bool mHasPrevMagDiff = false;
    int64_t mLastMagTsNs = 0;
    uint64_t mLastConsumedMagGen = 0;

    // Telemetry
    std::atomic<float> mTelemetrySensorAgeMs{0.0f};
    std::atomic<float> mTelemetryLatencyMs{0.0f};
    std::atomic<float> mTelemetryPredOffsetMs{0.0f};
    std::atomic<float> mTelemetryPredHorizonMs{0.0f};
    std::atomic<float> mTelemetryMagCorrDeg{0.0f};
    std::atomic<bool> mTelemetryPredEnabled{false};
};

} // namespace arbiter
