// Copyright (c) 2026 SniperOfTDM. All rights reserved.
// See LICENSE at the repository root.

#include "RoomEngine.h"
#include "HrtfDatabase.h"

#include <algorithm>
#include <cmath>
#include <cstring>

#ifndef M_PI
#define M_PI 3.14159265358979323846
#endif

namespace arbiter {

namespace {

// Prime-based FDN seed delays at 48 kHz (~20 .. 45 ms), mutually coprime for dense modal buildup
constexpr int kBaseFdnDelays48k[RoomEngine::kFdnLines] = {
    953, 1013, 1093, 1151, 1237, 1301, 1381, 1451,
    1523, 1601, 1693, 1777, 1867, 1951, 2053, 2141
};

// Fixed decorrelated stereo output mixing weights (normalized unit-energy L and R vectors, orthogonal)
constexpr float kFdnOutMixL[RoomEngine::kFdnLines] = {
     0.353553f, -0.250000f,  0.250000f, -0.353553f,
     0.250000f, -0.353553f,  0.353553f, -0.250000f,
    -0.250000f,  0.353553f, -0.353553f,  0.250000f,
    -0.353553f,  0.250000f, -0.250000f,  0.353553f
};

constexpr float kFdnOutMixR[RoomEngine::kFdnLines] = {
     0.250000f,  0.353553f, -0.353553f, -0.250000f,
    -0.353553f, -0.250000f,  0.250000f,  0.353553f,
     0.353553f,  0.250000f, -0.250000f, -0.353553f,
    -0.250000f, -0.353553f,  0.353553f,  0.250000f
};

// Stereo input distribution weights into the 16 FDN lines (balanced energy, decorrelated L/R)
constexpr float kFdnInMixL[RoomEngine::kFdnLines] = {
     0.25f, -0.25f,  0.25f, -0.25f,  0.25f, -0.25f,  0.25f, -0.25f,
     0.25f, -0.25f,  0.25f, -0.25f,  0.25f, -0.25f,  0.25f, -0.25f
};

constexpr float kFdnInMixR[RoomEngine::kFdnLines] = {
     0.25f,  0.25f, -0.25f, -0.25f,  0.25f,  0.25f, -0.25f, -0.25f,
    -0.25f, -0.25f,  0.25f,  0.25f, -0.25f, -0.25f,  0.25f,  0.25f
};

template <size_t N>
inline float readRingLinear(const std::array<float, N>& ring, int writeIdx, float delaySamples) {
    constexpr int kMask = static_cast<int>(N) - 1;
    const float clamped = std::clamp(delaySamples, 1.0f, static_cast<float>(N - 2));
    const int d0 = static_cast<int>(clamped);
    const float frac = clamped - static_cast<float>(d0);
    const int idx0 = (writeIdx - d0) & kMask;
    const int idx1 = (idx0 - 1) & kMask;
    return ring[idx0] + (ring[idx1] - ring[idx0]) * frac;
}

// In-place exact orthogonal 16-point Fast Walsh-Hadamard Transform (H_16 / sqrt(16), spectral radius == 1.0)
// Cost: 64 adds/subs + 16 multiplies per sample (no trig, no matrix memory fetches, zero heap allocs).
inline void hadamard16InPlace(float x[16]) {
    // Stage 1 (stride 1)
    for (int i = 0; i < 16; i += 2) {
        const float a = x[i], b = x[i + 1];
        x[i] = a + b;
        x[i + 1] = a - b;
    }
    // Stage 2 (stride 2)
    for (int i = 0; i < 16; i += 4) {
        const float a0 = x[i],     b0 = x[i + 2];
        const float a1 = x[i + 1], b1 = x[i + 3];
        x[i]     = a0 + b0; x[i + 2] = a0 - b0;
        x[i + 1] = a1 + b1; x[i + 3] = a1 - b1;
    }
    // Stage 3 (stride 4)
    for (int i = 0; i < 16; i += 8) {
        for (int j = 0; j < 4; ++j) {
            const float a = x[i + j], b = x[i + j + 4];
            x[i + j]     = a + b;
            x[i + j + 4] = a - b;
        }
    }
    // Stage 4 (stride 8) + 1/sqrt(16) = 0.25 normalization
    for (int j = 0; j < 8; ++j) {
        const float a = x[j], b = x[j + 8];
        x[j]     = (a + b) * 0.25f;
        x[j + 8] = (a - b) * 0.25f;
    }
}

inline float clampFinite(float v, float lo, float hi, float def) {
    return std::isfinite(v) ? std::clamp(v, lo, hi) : def;
}

} // namespace

RoomEngine::RoomEngine() {
    initMicroFadeRamp();
    RoomParams def = presetParams(RoomPreset::SmallRoom);
    def.hfAirAbsorption = 0.0f;
    computeStateInto(def, 0.0f, 0.0f, -1.5f, 48000, nullptr, mStates[0]);
    mStates[1] = mStates[0];
    mStates[2] = mStates[0];
    mActiveState = &mStates[2];
    mAudioSlot = 2;
    mMailboxSlot.store(1, std::memory_order_relaxed);
    mWorkerSlot = 0;
    mPrevEffectiveWet = mActiveState->effectiveWet;
    mPrevEarlyWetMix = mActiveState->earlyWetMix;
    mPrevLateWetMix = mActiveState->lateWetMix;
    for (int w = 0; w < kNumWalls; ++w) {
        mPrevTapDelays[w] = mActiveState->earlyTaps[w].delaySamples;
        mPrevTapGains[w] = mActiveState->earlyTaps[w].tapGain;
    }
    reset();
}

void RoomEngine::initMicroFadeRamp() {
    for (int i = 0; i < kMicroFadeLen; ++i) {
        const float t = static_cast<float>(i + 1) / static_cast<float>(kMicroFadeLen);
        mMicroFadeRamp[i] = 0.5f - 0.5f * std::cos(t * static_cast<float>(M_PI));
    }
}

void RoomEngine::reset() {
    mEarlyRingMono.fill(0.0f);
    mEarlyWriteIdx = 0;
    mEarlyLowStateL.reset();
    mEarlyLowStateR.reset();
    mEarlyHighStateL.reset();
    mEarlyHighStateR.reset();
    for (int w = 0; w < kNumWalls; ++w) {
        mWallHrirHist[w].fill(0.0f);
    }
    mWallHrirHistIdx = 0;
    mPreDelayL.fill(0.0f);
    mPreDelayR.fill(0.0f);
    mPreDelayWriteIdx = 0;
    for (int i = 0; i < kFdnLines; ++i) {
        mFdnLines[i].fill(0.0f);
        mFdnWriteIdx[i] = 0;
        mFdnDampState[i] = 0.0f;
    }
    mAirStateL1.reset();
    mAirStateR1.reset();
    mAirStateL2.reset();
    mAirStateR2.reset();
    mFadeActive = false;
    mFadePos = 0;
}

void RoomEngine::configure(int sampleRate) {
    mSampleRate = std::clamp(sampleRate, 8000, 192000);
    reset();
}

RoomParams RoomEngine::presetParams(RoomPreset preset) {
    RoomParams p;
    switch (preset) {
        case RoomPreset::DryStudio:
            p.rt60Seconds = 0.4f;
            p.roomSizeMeters = 3.0f;
            p.mixTimeMs = 18.0f;
            p.wallDampingLow = 0.15f;
            p.wallDampingMid = 0.25f;
            p.wallDampingHigh = 0.35f;
            p.dryWetRatio = 0.15f;
            p.hfAirAbsorption = 0.15f;
            break;
        case RoomPreset::SmallRoom:
            p.rt60Seconds = 0.8f;
            p.roomSizeMeters = 5.0f;
            p.mixTimeMs = 28.0f;
            wallMaterialDamping(WallMaterial::Wood, p.wallDampingLow, p.wallDampingMid, p.wallDampingHigh);
            p.dryWetRatio = 0.24f;
            p.hfAirAbsorption = 0.25f;
            break;
        case RoomPreset::Studio:
            p.rt60Seconds = 1.0f;
            p.roomSizeMeters = 6.0f;
            p.mixTimeMs = 35.0f;
            wallMaterialDamping(WallMaterial::Plaster, p.wallDampingLow, p.wallDampingMid, p.wallDampingHigh);
            p.dryWetRatio = 0.28f;
            p.hfAirAbsorption = 0.30f;
            break;
        case RoomPreset::ConcertHall:
            p.rt60Seconds = 2.2f;
            p.roomSizeMeters = 20.0f;
            p.mixTimeMs = 65.0f;
            wallMaterialDamping(WallMaterial::Wood, p.wallDampingLow, p.wallDampingMid, p.wallDampingHigh);
            p.dryWetRatio = 0.45f;
            p.hfAirAbsorption = 0.50f;
            break;
        case RoomPreset::Cathedral:
            p.rt60Seconds = 4.5f;
            p.roomSizeMeters = 35.0f;
            p.mixTimeMs = 100.0f;
            wallMaterialDamping(WallMaterial::Concrete, p.wallDampingLow, p.wallDampingMid, p.wallDampingHigh);
            p.dryWetRatio = 0.62f;
            p.hfAirAbsorption = 0.70f;
            break;
        case RoomPreset::Custom:
        default:
            break;
    }
    return p;
}

void RoomEngine::wallMaterialDamping(WallMaterial material, float& outLow, float& outMid, float& outHigh) {
    switch (material) {
        case WallMaterial::Plaster:
            outLow = 0.05f; outMid = 0.10f; outHigh = 0.15f;
            break;
        case WallMaterial::Wood:
            outLow = 0.10f; outMid = 0.15f; outHigh = 0.20f;
            break;
        case WallMaterial::Glass:
            outLow = 0.02f; outMid = 0.05f; outHigh = 0.10f;
            break;
        case WallMaterial::Concrete:
            outLow = 0.03f; outMid = 0.05f; outHigh = 0.08f;
            break;
        case WallMaterial::Carpet:
            outLow = 0.40f; outMid = 0.60f; outHigh = 0.75f;
            break;
        case WallMaterial::Custom:
        default:
            break;
    }
}

void RoomEngine::getRoomDimensions(float roomSizeMeters, float& outWidth, float& outDepth, float& outHeight) {
    const float sz = clampFinite(roomSizeMeters, 2.0f, 40.0f, 5.5f);
    // Cube-ish natural acoustic room ratios (avoids degenerate overlapping modes of a perfect cube)
    outWidth = sz;
    outDepth = sz * 1.15f;
    outHeight = sz * 0.72f;
}

float RoomEngine::computeDistanceDryWet(float distanceMeters, float nearFieldMeters, float farFieldMeters) {
    const float d = std::isfinite(distanceMeters) ? std::max(0.0f, distanceMeters) : 1.0f;
    const float nearF = std::max(0.05f, nearFieldMeters);
    const float farF = std::max(nearF + 0.1f, farFieldMeters);
    const float t = std::clamp((d - nearF) / (farF - nearF), 0.0f, 1.0f);
    return 0.85f * t;
}

float RoomEngine::computeEffectiveDryWet(float distanceMeters, const RoomParams& params) {
    const float userRatio = clampFinite(params.dryWetRatio, 0.0f, 1.0f, 0.24f);
    if (userRatio <= 1e-5f) return 0.0f;
    if (!params.distanceCoupledDryWet) {
        return userRatio;
    }
    const float distWet = computeDistanceDryWet(distanceMeters, params.nearFieldMeters, params.farFieldMeters);
    // User slider sets floor/ceiling around distance mapping:
    // At d <= 1 m (near field): low subtle wet floor (~28% of userRatio -> < 0.1 for normal presets)
    // At d >= 15 m (far field): smoothly rises toward 0.85 (scaled when userRatio is tiny)
    const float floorWet = userRatio * 0.28f;
    const float ceilingWet = std::clamp(std::max(userRatio, 0.85f * std::min(1.0f, userRatio * 4.0f)), floorWet, 0.95f);
    const float t = distWet / 0.85f;
    return floorWet + (ceilingWet - floorWet) * t;
}

RoomEngine::BiquadCoeffs RoomEngine::makeLowShelf(float sampleRate, float freqHz, float gainLinear) {
    BiquadCoeffs c;
    const float sr = std::max(8000.0f, sampleRate);
    const float g = std::clamp(gainLinear, 0.02f, 4.0f);
    if (std::fabs(g - 1.0f) < 1e-4f) return c;
    const float fc = std::clamp(freqHz, 20.0f, sr * 0.42f);
    const float A = std::sqrt(g);
    const float w0 = 2.0f * static_cast<float>(M_PI) * fc / sr;
    const float cosW = std::cos(w0);
    const float sinW = std::sin(w0);
    // Shelf slope S = 1.0 -> alpha = sin(w0)/2 * sqrt((A + 1/A)*(1/S - 1) + 2) = sin(w0) * sqrt(2) / 2
    const float alpha = sinW * 0.70710678f;
    const float twoSqrtAAlpha = 2.0f * std::sqrt(A) * alpha;

    const float a0 = (A + 1.0f) + (A - 1.0f) * cosW + twoSqrtAAlpha;
    if (!std::isfinite(a0) || std::fabs(a0) < 1e-6f) return c;
    const float invA0 = 1.0f / a0;

    c.b0 = (A * ((A + 1.0f) - (A - 1.0f) * cosW + twoSqrtAAlpha)) * invA0;
    c.b1 = (2.0f * A * ((A - 1.0f) - (A + 1.0f) * cosW)) * invA0;
    c.b2 = (A * ((A + 1.0f) - (A - 1.0f) * cosW - twoSqrtAAlpha)) * invA0;
    c.a1 = (-2.0f * ((A - 1.0f) + (A + 1.0f) * cosW)) * invA0;
    c.a2 = ((A + 1.0f) + (A - 1.0f) * cosW - twoSqrtAAlpha) * invA0;
    return c;
}

RoomEngine::BiquadCoeffs RoomEngine::makeHighShelf(float sampleRate, float freqHz, float gainLinear) {
    BiquadCoeffs c;
    const float sr = std::max(8000.0f, sampleRate);
    const float g = std::clamp(gainLinear, 0.02f, 4.0f);
    if (std::fabs(g - 1.0f) < 1e-4f) return c;
    const float fc = std::clamp(freqHz, 40.0f, sr * 0.44f);
    const float A = std::sqrt(g);
    const float w0 = 2.0f * static_cast<float>(M_PI) * fc / sr;
    const float cosW = std::cos(w0);
    const float sinW = std::sin(w0);
    const float alpha = sinW * 0.70710678f;
    const float twoSqrtAAlpha = 2.0f * std::sqrt(A) * alpha;

    const float a0 = (A + 1.0f) - (A - 1.0f) * cosW + twoSqrtAAlpha;
    if (!std::isfinite(a0) || std::fabs(a0) < 1e-6f) return c;
    const float invA0 = 1.0f / a0;

    c.b0 = (A * ((A + 1.0f) + (A - 1.0f) * cosW + twoSqrtAAlpha)) * invA0;
    c.b1 = (-2.0f * A * ((A - 1.0f) + (A + 1.0f) * cosW)) * invA0;
    c.b2 = (A * ((A + 1.0f) + (A - 1.0f) * cosW - twoSqrtAAlpha)) * invA0;
    c.a1 = (2.0f * ((A - 1.0f) - (A + 1.0f) * cosW)) * invA0;
    c.a2 = ((A + 1.0f) - (A - 1.0f) * cosW - twoSqrtAAlpha) * invA0;
    return c;
}

void RoomEngine::computeStateInto(const RoomParams& params,
                                  float srcX, float srcY, float srcZ,
                                  int sampleRate,
                                  const HrtfDatabase* optionalDb,
                                  RoomRenderState& out) {
    const int srInt = std::clamp(sampleRate, 8000, 192000);
    const float sr = static_cast<float>(srInt);

    const float rt60 = clampFinite(params.rt60Seconds, 0.2f, 8.0f, 0.8f);
    const float roomSize = clampFinite(params.roomSizeMeters, 2.0f, 40.0f, 5.5f);
    const float mixTimeMs = clampFinite(params.mixTimeMs, 10.0f, 120.0f, 30.0f);
    const float dampLow = clampFinite(params.wallDampingLow, 0.0f, 1.0f, 0.10f);
    const float dampMid = clampFinite(params.wallDampingMid, 0.0f, 1.0f, 0.15f);
    const float dampHigh = clampFinite(params.wallDampingHigh, 0.0f, 1.0f, 0.20f);
    const float hfAir = clampFinite(params.hfAirAbsorption, 0.0f, 1.0f, 0.0f);
    const float offXNorm = clampFinite(params.listenerOffsetX, -0.4f, 0.4f, 0.0f);
    const float offZNorm = clampFinite(params.listenerOffsetZ, -0.4f, 0.4f, 0.0f);

    float W = 5.5f, D = 6.325f, H = 3.96f;
    getRoomDimensions(roomSize, W, D, H);
    const float halfW = W * 0.5f;
    const float halfD = D * 0.5f;
    const float halfH = H * 0.5f;

    // Listener position in room coordinates (default center (0,0,0), optional X/Z asymmetry offset)
    const float lisX = offXNorm * halfW;
    const float lisY = 0.0f;
    const float lisZ = offZNorm * halfD;

    // Source position relative to listener, clamped strictly inside the room walls (0.15 m margin)
    const float relX = std::isfinite(srcX) ? srcX : 0.0f;
    const float relY = std::isfinite(srcY) ? srcY : 0.0f;
    const float relZ = std::isfinite(srcZ) ? srcZ : -1.5f;
    const float directDist = std::sqrt(relX * relX + relY * relY + relZ * relZ);

    const float margin = 0.15f;
    const float sx = std::clamp(lisX + relX, -halfW + margin, halfW - margin);
    const float sy = std::clamp(lisY + relY, -halfH + margin, halfH - margin);
    const float sz = std::clamp(lisZ + relZ, -halfD + margin, halfD - margin);

    // 6 first-order image sources (mirroring across -X, +X, -Y, +Y, -Z, +Z boundaries)
    const float imgCoords[kNumWalls][3] = {
        { -W - sx, sy,      sz      }, // 0: Left wall  (x = -W/2)
        {  W - sx, sy,      sz      }, // 1: Right wall (x = +W/2)
        {  sx,    -H - sy,  sz      }, // 2: Floor      (y = -H/2)
        {  sx,     H - sy,  sz      }, // 3: Ceiling    (y = +H/2)
        {  sx,     sy,     -D - sz  }, // 4: Front wall (z = -D/2)
        {  sx,     sy,      D - sz  }  // 5: Back wall  (z = +D/2)
    };

    // 3-band wall reflection gains: g = 1 - damping (clamped >= 0.03 so filter stays well-conditioned)
    const float gLow = std::clamp(1.0f - dampLow, 0.03f, 1.0f);
    const float gMid = std::clamp(1.0f - dampMid, 0.03f, 1.0f);
    const float gHigh = std::clamp(1.0f - dampHigh, 0.03f, 1.0f);
    const BiquadCoeffs tapLowShelf = makeLowShelf(sr, 250.0f, gLow / gMid);
    const BiquadCoeffs tapHighShelf = makeHighShelf(sr, 2000.0f, gHigh / gMid);

    // Normalize 6 taps so combined early reflection energy stays balanced (~0.35 RMS total)
    constexpr float kEarlyNorm = 1.0f / 2.4494897f; // 1 / sqrt(6)
    float avgEarlyDelaySamples = 0.0f;

    std::array<float, 128> hrirScratchL{};
    std::array<float, 128> hrirScratchR{};

    for (int w = 0; w < kNumWalls; ++w) {
        const float dx = imgCoords[w][0] - lisX;
        const float dy = imgCoords[w][1] - lisY;
        const float dz = imgCoords[w][2] - lisZ;
        const float dEarly = std::max(0.10f, std::sqrt(dx * dx + dy * dy + dz * dz));
        const float delaySamp = std::clamp((dEarly / kSpeedOfSound) * sr, 4.0f, static_cast<float>(kEarlyDelaySize - 64));

        // 1 / (1 + d_early / roomSizeMeters) per spec 0.2
        const float rawGain = 1.0f / (1.0f + dEarly / roomSize);

        // Reflection direction relative to listener
        float azDeg = std::atan2(dx, -dz) * (180.0f / static_cast<float>(M_PI));
        if (azDeg < 0.0f) azDeg += 360.0f;
        const float horiz = std::sqrt(dx * dx + dz * dz);
        const float elDeg = std::atan2(dy, std::max(horiz, 1e-6f)) * (180.0f / static_cast<float>(M_PI));

        // Constant-power stereo pan + physical interaural micro-delay (Woodworth ~0.65 ms max)
        const float lat = std::clamp(dx / dEarly, -1.0f, 1.0f); // -1 left, +1 right
        const float panAngle = (lat * 0.5f + 0.5f) * (static_cast<float>(M_PI) * 0.5f);
        const float panL = std::cos(panAngle);
        const float panR = std::sin(panAngle);
        const float itdSamples = lat * 0.00062f * sr; // positive -> right ear leads

        EarlyTapState& tap = out.earlyTaps[w];
        tap.delaySamples = delaySamp;
        tap.distanceMeters = dEarly;
        tap.tapGain = rawGain * kEarlyNorm;
        tap.panL = panL;
        tap.panR = panR;
        tap.earDelayDeltaSamples = itdSamples;
        tap.midGain = gMid;
        tap.azDeg = azDeg;
        tap.elDeg = elDeg;
        tap.lowShelf = tapLowShelf;
        tap.highShelf = tapHighShelf;
        tap.hasHrir = false;

        if (params.earlyReflectionHrtf && optionalDb && optionalDb->getDirectionCount() > 0) {
            optionalDb->getInterpolatedHrir(azDeg, elDeg, hrirScratchL.data(), hrirScratchR.data(), 128, srInt, 1.0f);
            // Extract compact 32-tap window centered on the direct wavefront energy (peak onset)
            int peakIdx = 0;
            float peakVal = 0.0f;
            for (int k = 0; k < 96; ++k) {
                const float e = std::fabs(hrirScratchL[k]) + std::fabs(hrirScratchR[k]);
                if (e > peakVal) {
                    peakVal = e;
                    peakIdx = k;
                }
            }
            const int winStart = std::clamp(peakIdx - 4, 0, 128 - kWallHrirTaps);
            for (int k = 0; k < kWallHrirTaps; ++k) {
                // Smooth cosine taper on last 6 taps to prevent truncation ringing
                float win = 1.0f;
                if (k >= kWallHrirTaps - 6) {
                    const float u = static_cast<float>(k - (kWallHrirTaps - 6) + 1) / 7.0f;
                    win = 0.5f * (1.0f + std::cos(u * static_cast<float>(M_PI)));
                }
                tap.hrirL[k] = hrirScratchL[winStart + k] * win;
                tap.hrirR[k] = hrirScratchR[winStart + k] * win;
            }
            tap.hasHrir = true;
        }

        avgEarlyDelaySamples += delaySamp;
    }
    avgEarlyDelaySamples /= static_cast<float>(kNumWalls);

    // 16-line orthogonal Hadamard FDN late reverb parameters
    const double srScale = static_cast<double>(srInt) / 48000.0;
    // Scale delay lengths modestly with room size while clamping to [16, kFdnMaxDelay - 2]
    const double sizeDelayScale = std::clamp(0.55 + 0.45 * (static_cast<double>(roomSize) / 8.0), 0.55, 1.85);
    const double totalDelayScale = srScale * sizeDelayScale;

    // Jot (1991) frequency-dependent decay:
    // At DC: g_i = 10^(-3 * M_i / (RT60 * sr)) -> exact -60 dB decay at RT60!
    // At Nyquist: HF decay ratio controlled by wallDampingHigh (0 -> flat RT60, 1 -> 2.5x faster HF decay)
    const double hfDecayMult = 1.0 + 1.5 * static_cast<double>(dampHigh);

    for (int i = 0; i < kFdnLines; ++i) {
        int d = static_cast<int>(std::llround(static_cast<double>(kBaseFdnDelays48k[i]) * totalDelayScale));
        d = std::clamp(d, 16, kFdnMaxDelay - 2);
        // Keep consecutive delay lengths strictly distinct for high modal density
        if (i > 0 && d <= out.fdnDelays[i - 1]) {
            d = std::min(kFdnMaxDelay - 2, out.fdnDelays[i - 1] + 7);
        }
        out.fdnDelays[i] = d;

        const double gDc = std::pow(10.0, -3.0 * static_cast<double>(d) / (static_cast<double>(rt60) * static_cast<double>(srInt)));
        const double gClamped = std::clamp(gDc, 0.01, 0.9995);
        out.fdnGain[i] = static_cast<float>(gClamped);

        // One-pole lowpass damping: |H(pi)| / |H(0)| = (1 - d_i) / (1 + d_i) = gDc^(hfDecayMult - 1)
        const double hfRatio = std::pow(gClamped, hfDecayMult - 1.0);
        const double dampCoeff = std::clamp((1.0 - hfRatio) / (1.0 + hfRatio), 0.0, 0.72);
        out.fdnDamp[i] = static_cast<float>(dampCoeff);

        out.fdnInL[i] = kFdnInMixL[i];
        out.fdnInR[i] = kFdnInMixR[i];
        out.fdnOutL[i] = kFdnOutMixL[i];
        out.fdnOutR[i] = kFdnOutMixR[i];
    }

    // Constant steady-state energy normalization across RT60 settings (unity at RT60 = 1.0 s)
    out.fdnEnergyNorm = std::clamp(std::sqrt(1.0f / std::max(0.25f, rt60)), 0.35f, 1.85f) * 0.42f;

    // Early/late crossover pre-delay from mixTimeMs
    const float targetMixSamples = (mixTimeMs * 0.001f) * sr;
    out.fdnPreDelaySamples = std::clamp(targetMixSamples - avgEarlyDelaySamples * 0.5f, 0.0f, static_cast<float>(kPreDelaySize - 64));

    // Effective dry/wet coupled with source distance
    out.effectiveWet = computeEffectiveDryWet(directDist, params);

    // Balance early vs late energy smoothly with RT60 (short rooms emphasize early reflections; large halls emphasize FDN)
    const float lateFrac = std::clamp((rt60 - 0.25f) / 3.0f, 0.20f, 0.72f);
    out.earlyWetMix = 1.0f - 0.45f * lateFrac;
    out.lateWetMix = 0.45f + 0.55f * lateFrac;

    // ISO 9613-1 style atmospheric air absorption (20 deg C, 50% RH approximation)
    // alpha(1 kHz) ~ 1.0 dB/km (0.02 dB @ 20 m), alpha(4 kHz) ~ 28 dB/km (~0.56 dB @ 20 m),
    // alpha(8 kHz) ~ 104 dB/km (~2.08 dB @ 20 m, ~3.12 dB @ 30 m -> > 20x more dB than 1 kHz!)
    if (hfAir > 1e-4f && directDist > 0.25f) {
        const float distKm = directDist * 0.001f;
        const float attMidDb = std::clamp(1.0f * distKm * hfAir, 0.0f, 6.0f);
        const float attHighDb = std::clamp(28.0f * distKm * hfAir, 0.0f, 18.0f);
        const float attAirDb = std::clamp(76.0f * distKm * hfAir, 0.0f, 24.0f); // additional >5.5 kHz air roll-off
        const float g1 = std::pow(10.0f, -(attHighDb - attMidDb) / 20.0f);
        const float g2 = std::pow(10.0f, -attAirDb / 20.0f);
        out.airFilter1 = makeHighShelf(sr, 2800.0f, g1);
        out.airFilter2 = makeHighShelf(sr, 6200.0f, g2);
        // Apply tiny mid-band atmospheric loss into filter1 b-coefficients
        const float midLin = std::pow(10.0f, -attMidDb / 20.0f);
        out.airFilter1.b0 *= midLin;
        out.airFilter1.b1 *= midLin;
        out.airFilter1.b2 *= midLin;
        out.airAbsActive = true;
    } else {
        out.airFilter1 = {};
        out.airFilter2 = {};
        out.airAbsActive = false;
    }

    out.roomSizeMeters = roomSize;
    out.rt60Seconds = rt60;
    out.earlyHrtfEnabled = params.earlyReflectionHrtf;
    out.sampleRate = srInt;
}

void RoomEngine::recomputeAndPublishOffAudioThread(const RoomParams& params,
                                                   float srcX, float srcY, float srcZ,
                                                   int sampleRate,
                                                   const HrtfDatabase* optionalDb) {
    RoomRenderState& dst = mStates[mWorkerSlot];
    computeStateInto(params, srcX, srcY, srcZ, sampleRate, optionalDb, dst);
    dst.generation = ++mStateGenCounter;
    mWorkerSlot = mMailboxSlot.exchange(mWorkerSlot, std::memory_order_acq_rel);
    mMailboxFresh.store(true, std::memory_order_release);
}

void RoomEngine::consumePublishedStateAudioThread() {
    if (!mMailboxFresh.load(std::memory_order_acquire)) {
        return;
    }
    if (mActiveState) {
        if (mFadeActive && mFadePos < kMicroFadeLen) {
            const float w = mMicroFadeRamp[mFadePos];
            const float invW = 1.0f - w;
            mPrevEffectiveWet = mPrevEffectiveWet * invW + mActiveState->effectiveWet * w;
            mPrevEarlyWetMix = mPrevEarlyWetMix * invW + mActiveState->earlyWetMix * w;
            mPrevLateWetMix = mPrevLateWetMix * invW + mActiveState->lateWetMix * w;
            for (int wIdx = 0; wIdx < kNumWalls; ++wIdx) {
                mPrevTapDelays[wIdx] = mPrevTapDelays[wIdx] * invW + mActiveState->earlyTaps[wIdx].delaySamples * w;
                mPrevTapGains[wIdx] = mPrevTapGains[wIdx] * invW + mActiveState->earlyTaps[wIdx].tapGain * w;
            }
        } else {
            mPrevEffectiveWet = mActiveState->effectiveWet;
            mPrevEarlyWetMix = mActiveState->earlyWetMix;
            mPrevLateWetMix = mActiveState->lateWetMix;
            for (int wIdx = 0; wIdx < kNumWalls; ++wIdx) {
                mPrevTapDelays[wIdx] = mActiveState->earlyTaps[wIdx].delaySamples;
                mPrevTapGains[wIdx] = mActiveState->earlyTaps[wIdx].tapGain;
            }
        }
    }
    mMailboxFresh.store(false, std::memory_order_relaxed);
    mAudioSlot = mMailboxSlot.exchange(mAudioSlot, std::memory_order_acq_rel);
    mActiveState = &mStates[mAudioSlot];
    mFadePos = 0;
    mFadeActive = true;
}

void RoomEngine::processAirAbsorptionAudioThread(float& ioL, float& ioR) {
    const RoomRenderState& st = *mActiveState;
    if (!st.airAbsActive) {
        return;
    }
    ioL = mAirStateL2.processFast(mAirStateL1.processFast(ioL, st.airFilter1), st.airFilter2);
    ioR = mAirStateR2.processFast(mAirStateR1.processFast(ioR, st.airFilter1), st.airFilter2);
    mAirStateL1.sanitize();
    mAirStateL2.sanitize();
    mAirStateR1.sanitize();
    mAirStateR2.sanitize();
}

void RoomEngine::processAirAbsorptionBlockAudioThread(float* ioL, float* ioR, int numFrames) {
    const RoomRenderState& st = *mActiveState;
    if (!st.airAbsActive || numFrames <= 0) {
        return;
    }
    const BiquadCoeffs f1 = st.airFilter1;
    const BiquadCoeffs f2 = st.airFilter2;
    for (int i = 0; i < numFrames; ++i) {
        ioL[i] = mAirStateL2.processFast(mAirStateL1.processFast(ioL[i], f1), f2);
        ioR[i] = mAirStateR2.processFast(mAirStateR1.processFast(ioR[i], f1), f2);
    }
    mAirStateL1.sanitize();
    mAirStateL2.sanitize();
    mAirStateR1.sanitize();
    mAirStateR2.sanitize();
}

void RoomEngine::processEarlyOnlySample(float inL, float inR, float& outL, float& outR) {
    const RoomRenderState& st = *mActiveState;
    const float safeL = std::isfinite(inL) ? inL : 0.0f;
    const float safeR = std::isfinite(inR) ? inR : 0.0f;

    mEarlyRingMono[mEarlyWriteIdx] = 0.5f * (safeL + safeR);

    const float fadeW = (mFadeActive && mFadePos < kMicroFadeLen) ? mMicroFadeRamp[mFadePos] : 1.0f;
    const float invFadeW = 1.0f - fadeW;

    float sumL = 0.0f;
    float sumR = 0.0f;

    for (int w = 0; w < kNumWalls; ++w) {
        const EarlyTapState& tap = st.earlyTaps[w];
        const float tapDelay = mFadeActive ? (mPrevTapDelays[w] * invFadeW + tap.delaySamples * fadeW) : tap.delaySamples;
        const float tapGain = mFadeActive ? (mPrevTapGains[w] * invFadeW + tap.tapGain * fadeW) : tap.tapGain;

        const float monoTap = readRingLinear(mEarlyRingMono, mEarlyWriteIdx, tapDelay) * (tap.midGain * tapGain);

        if (st.earlyHrtfEnabled && tap.hasHrir) {
            mWallHrirHist[w][mWallHrirHistIdx] = monoTap;
            float convL = 0.0f;
            float convR = 0.0f;
            for (int k = 0; k < kWallHrirTaps; ++k) {
                const float s = mWallHrirHist[w][(mWallHrirHistIdx - k) & (kWallHrirTaps - 1)];
                convL += s * tap.hrirL[k];
                convR += s * tap.hrirR[k];
            }
            sumL += convL;
            sumR += convR;
        } else {
            sumL += monoTap * tap.panL;
            sumR += monoTap * tap.panR;
        }
    }

    // LTI-exact 3-band wall absorption applied to summed stereo early reflections (4 biquads vs 12)
    const EarlyTapState& wallSpec = st.earlyTaps[0];
    outL = mEarlyHighStateL.processFast(mEarlyLowStateL.processFast(sumL, wallSpec.lowShelf), wallSpec.highShelf);
    outR = mEarlyHighStateR.processFast(mEarlyLowStateR.processFast(sumR, wallSpec.lowShelf), wallSpec.highShelf);
    mEarlyLowStateL.sanitize();
    mEarlyLowStateR.sanitize();
    mEarlyHighStateL.sanitize();
    mEarlyHighStateR.sanitize();

    mEarlyWriteIdx = (mEarlyWriteIdx + 1) & (kEarlyDelaySize - 1);
    mWallHrirHistIdx = (mWallHrirHistIdx + 1) & (kWallHrirTaps - 1);
}

void RoomEngine::processFdnOnlySample(float inL, float inR, float& outL, float& outR) {
    const RoomRenderState& st = *mActiveState;
    const float safeL = std::isfinite(inL) ? inL : 0.0f;
    const float safeR = std::isfinite(inR) ? inR : 0.0f;

    constexpr int kFdnMask = kFdnMaxDelay - 1;
    float delayed[kFdnLines];
    float damped[kFdnLines];

    for (int i = 0; i < kFdnLines; ++i) {
        const int rIdx = (mFdnWriteIdx[i] - st.fdnDelays[i]) & kFdnMask;
        const float x = mFdnLines[i][rIdx];
        const float d = st.fdnDamp[i];
        float lp = (1.0f - d) * x + d * mFdnDampState[i];
        if (!std::isfinite(lp) || std::fabs(lp) < 1e-18f) lp = 0.0f;
        mFdnDampState[i] = lp;
        delayed[i] = lp;
        damped[i] = lp * st.fdnGain[i];
    }

    float sumL = 0.0f;
    float sumR = 0.0f;
    for (int i = 0; i < kFdnLines; ++i) {
        sumL += delayed[i] * st.fdnOutL[i];
        sumR += delayed[i] * st.fdnOutR[i];
    }

    hadamard16InPlace(damped);

    for (int i = 0; i < kFdnLines; ++i) {
        float wVal = std::clamp(damped[i] + safeL * st.fdnInL[i] + safeR * st.fdnInR[i], -8.0f, 8.0f);
        mFdnLines[i][mFdnWriteIdx[i]] = wVal;
        mFdnWriteIdx[i] = (mFdnWriteIdx[i] + 1) & kFdnMask;
    }

    outL = sumL * st.fdnEnergyNorm;
    outR = sumR * st.fdnEnergyNorm;
}

void RoomEngine::processRoomSampleAudioThread(float inL, float inR, float& outWetL, float& outWetR) {
    processRoomBlockAudioThread(&inL, &inR, &outWetL, &outWetR, 1);
}

void RoomEngine::processRoomBlockAudioThread(const float* inL, const float* inR,
                                             float* outWetL, float* outWetR, int numFrames) {
    if (numFrames <= 0) return;
    const RoomRenderState& st = *mActiveState;

    // Fast path when fully dry and not fading: zero output in a tight memset
    if (!mFadeActive && st.effectiveWet < 1e-5f) {
        std::memset(outWetL, 0, static_cast<size_t>(numFrames) * sizeof(float));
        std::memset(outWetR, 0, static_cast<size_t>(numFrames) * sizeof(float));
        return;
    }

    constexpr int kEarlyMask = kEarlyDelaySize - 1;
    constexpr int kPreMask = kPreDelaySize - 1;
    constexpr int kFdnMask = kFdnMaxDelay - 1;
    constexpr int kMiniBlock = 16;

    const BiquadCoeffs lowShelf = st.earlyTaps[0].lowShelf;
    const BiquadCoeffs highShelf = st.earlyTaps[0].highShelf;
    const bool useWallHrtf = st.earlyHrtfEnabled;
    const bool usePreDelay = (st.fdnPreDelaySamples >= 1.0f);
    const float preDelayS = st.fdnPreDelaySamples;
    const float fdnNorm = st.fdnEnergyNorm;

    // Preload tap parameters into registers/stack for zero pointer chasing inside inner loop
    int tapD0[kNumWalls];
    float tapFrac[kNumWalls];
    float tapScaleL[kNumWalls];
    float tapScaleR[kNumWalls];
    float tapMonoScale[kNumWalls];
    for (int w = 0; w < kNumWalls; ++w) {
        const EarlyTapState& tap = st.earlyTaps[w];
        const float d = std::clamp(tap.delaySamples, 1.0f, static_cast<float>(kEarlyDelaySize - 2));
        tapD0[w] = static_cast<int>(d);
        tapFrac[w] = d - static_cast<float>(tapD0[w]);
        tapMonoScale[w] = tap.midGain * tap.tapGain;
        tapScaleL[w] = tapMonoScale[w] * tap.panL;
        tapScaleR[w] = tapMonoScale[w] * tap.panR;
    }

    // Mini-block scratch for cache-friendly 16-sample contiguous FDN reads/writes (since all fdnDelays >= 16!)
    float fdnFeedL[kMiniBlock];
    float fdnFeedR[kMiniBlock];
    float earlyOutL[kMiniBlock];
    float earlyOutR[kMiniBlock];
    float effWetArr[kMiniBlock];
    float earlyMixArr[kMiniBlock];
    float lateMixArr[kMiniBlock];
    float fdnReadBuf[kMiniBlock][kFdnLines];
    float fdnWriteBuf[kMiniBlock][kFdnLines];

    int offset = 0;
    while (offset < numFrames) {
        const int n = std::min(kMiniBlock, numFrames - offset);

        // 1. 6-wall image-source early reflections + 3-band wall absorption + pre-delay
        for (int s = 0; s < n; ++s) {
            const float xL = inL[offset + s];
            const float xR = inR[offset + s];
            mEarlyRingMono[mEarlyWriteIdx] = 0.5f * (xL + xR);

            float effW = st.effectiveWet;
            float eMix = st.earlyWetMix;
            float lMix = st.lateWetMix;
            float sumL = 0.0f;
            float sumR = 0.0f;

            if (!useWallHrtf) {
                if (!mFadeActive) {
                    for (int w = 0; w < kNumWalls; ++w) {
                        const int i0 = (mEarlyWriteIdx - tapD0[w]) & kEarlyMask;
                        const int i1 = (i0 - 1) & kEarlyMask;
                        const float tapVal = mEarlyRingMono[i0] + (mEarlyRingMono[i1] - mEarlyRingMono[i0]) * tapFrac[w];
                        sumL += tapVal * tapScaleL[w];
                        sumR += tapVal * tapScaleR[w];
                    }
                } else {
                    const float fadeW = mMicroFadeRamp[mFadePos];
                    const float invFadeW = 1.0f - fadeW;
                    effW = mPrevEffectiveWet * invFadeW + st.effectiveWet * fadeW;
                    eMix = mPrevEarlyWetMix * invFadeW + st.earlyWetMix * fadeW;
                    lMix = mPrevLateWetMix * invFadeW + st.lateWetMix * fadeW;
                    for (int w = 0; w < kNumWalls; ++w) {
                        const EarlyTapState& tap = st.earlyTaps[w];
                        const float d = mPrevTapDelays[w] * invFadeW + tap.delaySamples * fadeW;
                        const float g = (mPrevTapGains[w] * invFadeW + tap.tapGain * fadeW) * tap.midGain;
                        const int d0 = static_cast<int>(d);
                        const float frac = d - static_cast<float>(d0);
                        const int i0 = (mEarlyWriteIdx - d0) & kEarlyMask;
                        const int i1 = (i0 - 1) & kEarlyMask;
                        const float monoTap = (mEarlyRingMono[i0] + (mEarlyRingMono[i1] - mEarlyRingMono[i0]) * frac) * g;
                        sumL += monoTap * tap.panL;
                        sumR += monoTap * tap.panR;
                    }
                    if (++mFadePos >= kMicroFadeLen) {
                        mFadeActive = false;
                        mFadePos = 0;
                    }
                }
            } else {
                const float fadeW = (mFadeActive && mFadePos < kMicroFadeLen) ? mMicroFadeRamp[mFadePos] : 1.0f;
                const float invFadeW = 1.0f - fadeW;
                if (mFadeActive) {
                    effW = mPrevEffectiveWet * invFadeW + st.effectiveWet * fadeW;
                    eMix = mPrevEarlyWetMix * invFadeW + st.earlyWetMix * fadeW;
                    lMix = mPrevLateWetMix * invFadeW + st.lateWetMix * fadeW;
                    if (++mFadePos >= kMicroFadeLen) {
                        mFadeActive = false;
                        mFadePos = 0;
                    }
                }
                for (int w = 0; w < kNumWalls; ++w) {
                    const EarlyTapState& tap = st.earlyTaps[w];
                    const float d = mFadeActive ? (mPrevTapDelays[w] * invFadeW + tap.delaySamples * fadeW) : tap.delaySamples;
                    const float g = mFadeActive ? (mPrevTapGains[w] * invFadeW + tap.tapGain * fadeW) : tap.tapGain;
                    const float monoTap = readRingLinear(mEarlyRingMono, mEarlyWriteIdx, d) * (tap.midGain * g);
                    if (tap.hasHrir) {
                        mWallHrirHist[w][mWallHrirHistIdx] = monoTap;
                        float convL = 0.0f, convR = 0.0f;
                        for (int k = 0; k < kWallHrirTaps; ++k) {
                            const float hs = mWallHrirHist[w][(mWallHrirHistIdx - k) & (kWallHrirTaps - 1)];
                            convL += hs * tap.hrirL[k];
                            convR += hs * tap.hrirR[k];
                        }
                        sumL += convL;
                        sumR += convR;
                    } else {
                        sumL += monoTap * tap.panL;
                        sumR += monoTap * tap.panR;
                    }
                }
                mWallHrirHistIdx = (mWallHrirHistIdx + 1) & (kWallHrirTaps - 1);
            }

            mEarlyWriteIdx = (mEarlyWriteIdx + 1) & kEarlyMask;

            const float eL = mEarlyHighStateL.processFast(mEarlyLowStateL.processFast(sumL, lowShelf), highShelf);
            const float eR = mEarlyHighStateR.processFast(mEarlyLowStateR.processFast(sumR, lowShelf), highShelf);
            earlyOutL[s] = eL;
            earlyOutR[s] = eR;
            effWetArr[s] = effW;
            earlyMixArr[s] = eMix;
            lateMixArr[s] = lMix;

            const float rawFeedL = eL + xL * 0.25f;
            const float rawFeedR = eR + xR * 0.25f;
            if (usePreDelay) {
                mPreDelayL[mPreDelayWriteIdx] = rawFeedL;
                mPreDelayR[mPreDelayWriteIdx] = rawFeedR;
                fdnFeedL[s] = readRingLinear(mPreDelayL, mPreDelayWriteIdx, preDelayS);
                fdnFeedR[s] = readRingLinear(mPreDelayR, mPreDelayWriteIdx, preDelayS);
                mPreDelayWriteIdx = (mPreDelayWriteIdx + 1) & kPreMask;
            } else {
                fdnFeedL[s] = rawFeedL;
                fdnFeedR[s] = rawFeedR;
            }
        }

        // 2. Contiguous 16-sample read per FDN line (1 cache line per FDN line instead of 16 cache misses/sample!)
        for (int i = 0; i < kFdnLines; ++i) {
            const float* __restrict line = mFdnLines[i].data();
            const int startR = (mFdnWriteIdx[i] - st.fdnDelays[i]) & kFdnMask;
            const float d = st.fdnDamp[i];
            const float oneMinusD = 1.0f - d;
            float lp = mFdnDampState[i];
            if (startR + n <= kFdnMaxDelay) {
                for (int s = 0; s < n; ++s) {
                    lp = oneMinusD * line[startR + s] + d * lp;
                    fdnReadBuf[s][i] = lp;
                }
            } else {
                for (int s = 0; s < n; ++s) {
                    lp = oneMinusD * line[(startR + s) & kFdnMask] + d * lp;
                    fdnReadBuf[s][i] = lp;
                }
            }
            mFdnDampState[i] = lp;
        }

        // 3. Per-sample orthogonal Hadamard-16 feedback + stereo output mix (all in L1/registers!)
        for (int s = 0; s < n; ++s) {
            float damped[kFdnLines];
            float sumL = 0.0f;
            float sumR = 0.0f;
            for (int i = 0; i < kFdnLines; ++i) {
                const float v = fdnReadBuf[s][i];
                sumL += v * st.fdnOutL[i];
                sumR += v * st.fdnOutR[i];
                damped[i] = v * st.fdnGain[i];
            }

            hadamard16InPlace(damped);

            const float fL = std::clamp(fdnFeedL[s], -4.0f, 4.0f);
            const float fR = std::clamp(fdnFeedR[s], -4.0f, 4.0f);
            for (int i = 0; i < kFdnLines; ++i) {
                fdnWriteBuf[s][i] = damped[i] + fL * st.fdnInL[i] + fR * st.fdnInR[i];
            }

            const float lateL = sumL * fdnNorm;
            const float lateR = sumR * fdnNorm;
            outWetL[offset + s] = (earlyOutL[s] * earlyMixArr[s] + lateL * lateMixArr[s]) * effWetArr[s];
            outWetR[offset + s] = (earlyOutR[s] * earlyMixArr[s] + lateR * lateMixArr[s]) * effWetArr[s];
        }

        // 4. Contiguous 16-sample write per FDN line
        for (int i = 0; i < kFdnLines; ++i) {
            float* __restrict line = mFdnLines[i].data();
            const int startW = mFdnWriteIdx[i];
            if (startW + n <= kFdnMaxDelay) {
                for (int s = 0; s < n; ++s) {
                    line[startW + s] = fdnWriteBuf[s][i];
                }
            } else {
                for (int s = 0; s < n; ++s) {
                    line[(startW + s) & kFdnMask] = fdnWriteBuf[s][i];
                }
            }
            mFdnWriteIdx[i] = (startW + n) & kFdnMask;
        }

        offset += n;
    }

    // Sanitize filter & FDN states ONCE per block (zero per-sample branch overhead)
    mEarlyLowStateL.sanitize();
    mEarlyLowStateR.sanitize();
    mEarlyHighStateL.sanitize();
    mEarlyHighStateR.sanitize();
    for (int i = 0; i < kFdnLines; ++i) {
        if (!std::isfinite(mFdnDampState[i]) || std::fabs(mFdnDampState[i]) < 1e-18f) {
            mFdnDampState[i] = 0.0f;
        }
    }
}

} // namespace arbiter
