// Copyright (c) 2026 SniperOfTDM. All rights reserved.
// See LICENSE at the repository root.

#pragma once

#include <algorithm>
#include <cmath>
#include <cstdint>

namespace arbiter {

/**
 * Clean-room Doppler shift processor (Wave Q7 Stage 2.2):
 * Computes exact acoustic Doppler pitch/rate scaling factor:
 *   f_scale = (c + v_listener_dot) / (c + v_source_dot)
 * where c = 343.0 m/s and v_*_dot are velocity components projected along the unit
 * direction vector from listener to source: u = (source - listener) / |source - listener|.
 *
 * Sign convention:
 * - Source moving TOWARD listener -> v_source_dot < 0 -> f_scale = c / (c - v) > 1.0 (higher pitch)
 * - Source moving AWAY from listener -> v_source_dot > 0 -> f_scale = c / (c + v) < 1.0 (lower pitch)
 * - Clamped strictly to [0.5, 2.0] to prevent runaway resampling.
 *
 * Zero heap allocations, zero trigonometry, real-time audio-thread safe.
 */
class DopplerEngine {
public:
    static constexpr float kSpeedOfSound = 343.0f;
    static constexpr float kMinScale = 0.5f;
    static constexpr float kMaxScale = 2.0f;

    static float computeScale(float srcX, float srcY, float srcZ,
                              float srcVx, float srcVy, float srcVz,
                              float lisX = 0.0f, float lisY = 0.0f, float lisZ = 0.0f,
                              float lisVx = 0.0f, float lisVy = 0.0f, float lisVz = 0.0f) {
        if (!std::isfinite(srcX) || !std::isfinite(srcY) || !std::isfinite(srcZ) ||
            !std::isfinite(srcVx) || !std::isfinite(srcVy) || !std::isfinite(srcVz) ||
            !std::isfinite(lisX) || !std::isfinite(lisY) || !std::isfinite(lisZ) ||
            !std::isfinite(lisVx) || !std::isfinite(lisVy) || !std::isfinite(lisVz)) {
            return 1.0f;
        }
        const float dx = srcX - lisX;
        const float dy = srcY - lisY;
        const float dz = srcZ - lisZ;
        const float distSq = dx * dx + dy * dy + dz * dz;
        if (distSq < 1e-8f) {
            return 1.0f;
        }
        const float invDist = 1.0f / std::sqrt(distSq);
        const float ux = dx * invDist;
        const float uy = dy * invDist;
        const float uz = dz * invDist;

        const float vSrcDot = srcVx * ux + srcVy * uy + srcVz * uz;
        const float vLisDot = lisVx * ux + lisVy * uy + lisVz * uz;

        const float denom = std::max(1.0f, kSpeedOfSound + vSrcDot);
        const float numer = std::max(1.0f, kSpeedOfSound + vLisDot);
        return std::clamp(numer / denom, kMinScale, kMaxScale);
    }

    // Track continuous source position updates and return smoothed Doppler f_scale
    void reset() {
        mHasPrev = false;
        mPrevX = 0.0f;
        mPrevY = 0.0f;
        mPrevZ = -1.0f;
        mSmoothedScale = 1.0f;
    }

    float updateFromPosition(float x, float y, float z, float dtSec, bool enabled) {
        if (!enabled) {
            mSmoothedScale = 1.0f;
            mPrevX = x;
            mPrevY = y;
            mPrevZ = z;
            mHasPrev = true;
            return 1.0f;
        }
        if (!mHasPrev || dtSec <= 1e-5f || dtSec > 0.5f) {
            mPrevX = x;
            mPrevY = y;
            mPrevZ = z;
            mHasPrev = true;
            return mSmoothedScale;
        }
        const float vx = (x - mPrevX) / dtSec;
        const float vy = (y - mPrevY) / dtSec;
        const float vz = (z - mPrevZ) / dtSec;
        mPrevX = x;
        mPrevY = y;
        mPrevZ = z;
        // Guard against sudden UI teleports (> 80 m/s instant jump)
        const float speedSq = vx * vx + vy * vy + vz * vz;
        const float target = (speedSq > 80.0f * 80.0f)
            ? 1.0f
            : computeScale(x, y, z, vx, vy, vz);
        // Smooth Doppler factor to avoid clicks on frame-jittered flight updates
        const float alpha = std::clamp(dtSec / (dtSec + 0.025f), 0.02f, 0.50f);
        mSmoothedScale += alpha * (target - mSmoothedScale);
        mSmoothedScale = std::clamp(mSmoothedScale, kMinScale, kMaxScale);
        return mSmoothedScale;
    }

    float updateFromExplicitVelocity(float x, float y, float z,
                                     float vx, float vy, float vz,
                                     bool enabled) {
        if (!enabled) {
            mSmoothedScale = 1.0f;
            return 1.0f;
        }
        mSmoothedScale = computeScale(x, y, z, vx, vy, vz);
        return mSmoothedScale;
    }

    float currentScale() const { return mSmoothedScale; }

    // Offline / producer-side pitch-shift resampler by f_scale (read step = f_scale -> pitch * f_scale)
    static int resampleMonoVarispeed(const float* in, int inLen, float fScale, float* out, int maxOutLen) {
        if (!in || !out || inLen <= 1 || maxOutLen <= 0) return 0;
        const double step = static_cast<double>(std::clamp(fScale, kMinScale, kMaxScale));
        double phase = 0.0;
        int written = 0;
        while (written < maxOutLen) {
            const int i0 = static_cast<int>(phase);
            if (i0 + 1 >= inLen) break;
            const float frac = static_cast<float>(phase - static_cast<double>(i0));
            out[written++] = in[i0] + (in[i0 + 1] - in[i0]) * frac;
            phase += step;
        }
        return written;
    }

private:
    bool mHasPrev = false;
    float mPrevX = 0.0f;
    float mPrevY = 0.0f;
    float mPrevZ = -1.0f;
    float mSmoothedScale = 1.0f;
};

} // namespace arbiter
