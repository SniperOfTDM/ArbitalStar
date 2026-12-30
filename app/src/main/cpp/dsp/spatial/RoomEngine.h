// Copyright (c) 2026 SniperOfTDM. All rights reserved.
// See LICENSE at the repository root.

#pragma once

#include <array>
#include <atomic>
#include <cmath>
#include <cstdint>

namespace arbiter {

class HrtfDatabase;

enum class RoomPreset : int {
    DryStudio = 0,
    SmallRoom = 1,
    Studio = 2,
    ConcertHall = 3,
    Cathedral = 4,
    Custom = 5
};

enum class WallMaterial : int {
    Plaster = 0,
    Wood = 1,
    Glass = 2,
    Concrete = 3,
    Carpet = 4,
    Custom = 5
};

struct RoomParams {
    float rt60Seconds = 0.8f;        // 0.2 .. 8.0 s
    float roomSizeMeters = 5.5f;     // 2.0 .. 40.0 m (width/depth/height derive)
    float mixTimeMs = 30.0f;         // 10.0 .. 120.0 ms (early reflections / late reverb crossover)
    float wallDampingLow = 0.10f;    // 0.0 .. 1.0 (< 250 Hz)
    float wallDampingMid = 0.15f;    // 0.0 .. 1.0 (250 Hz .. 2 kHz)
    float wallDampingHigh = 0.20f;   // 0.0 .. 1.0 (> 2 kHz)
    float dryWetRatio = 0.24f;       // 0.0 .. 1.0 (0 = dry only, 1 = full wet)
    float hfAirAbsorption = 0.0f;    // 0.0 .. 1.0 (ISO 9613-1 style roll-off)
    float listenerOffsetX = 0.0f;    // -0.4 .. +0.4 (normalized half-width offset; 0 = center)
    float listenerOffsetZ = 0.0f;    // -0.4 .. +0.4 (normalized half-depth offset; 0 = center)
    bool earlyReflectionHrtf = false; // false = stereo ITD/pan early taps, true = worker-computed per-wall HRIR
    bool secondOrderEnabled = false;  // off by default (v1 = 1st-order 6-wall IS)
    bool distanceCoupledDryWet = true;
    float nearFieldMeters = 1.0f;
    float farFieldMeters = 15.0f;
};

/**
 * Clean-room acoustic room simulation engine (Wave Q7 Stage 0):
 * - 6-wall 1st-order image-source early reflections with per-tap 3-band wall absorption
 *   and optional off-thread per-wall HRIR synthesis.
 * - 16-line orthogonal Hadamard FDN late reverberation (Fast Walsh-Hadamard Transform,
 *   exact per-sample orthogonality, Jot frequency-dependent damping, stereo decorrelated output,
 *   and constant-energy RT60 normalization).
 * - Distance-coupled dry/wet ratio and ISO 9613-1 style atmospheric HF air absorption.
 *
 * Threading contract:
 * - Zero heap allocations after construction (all delay rings & triple-buffer slots are fixed std::array).
 * - Zero audio-thread trigonometry (sin/cos/pow/exp run strictly in recomputeStateOffAudioThread).
 * - Zero audio-thread HRIR calls (optional wall HRIRs are computed off-thread in worker).
 * - Wait-free 3-slot atomic triple buffer + 5.33 ms Hann micro-fade for click-free parameter swaps.
 */
class RoomEngine {
public:
    static constexpr int kNumWalls = 6;
    static constexpr int kFdnLines = 16;
    static constexpr int kEarlyDelaySize = 32768; // power-of-two (~682 ms @ 48 kHz, ~341 ms @ 96 kHz)
    static constexpr int kPreDelaySize = 16384;   // power-of-two (~341 ms @ 48 kHz, ~170 ms @ 96 kHz)
    static constexpr int kFdnMaxDelay = 4096;     // power-of-two per FDN line
    static constexpr int kFdnLineStride = 4112;   // padded stride (+16 floats) eliminates 16 KB L1 cache-set aliasing
    static constexpr int kWallHrirTaps = 32;      // compact early-reflection HRIR length
    static constexpr int kMicroFadeLen = 256;     // 5.33 ms @ 48 kHz
    static constexpr float kSpeedOfSound = 343.0f;

    struct BiquadCoeffs {
        float b0 = 1.0f;
        float b1 = 0.0f;
        float b2 = 0.0f;
        float a1 = 0.0f;
        float a2 = 0.0f;
    };

    struct BiquadState {
        float z1 = 0.0f;
        float z2 = 0.0f;
        void reset() { z1 = 0.0f; z2 = 0.0f; }
        inline float processFast(float x, const BiquadCoeffs& c) {
            const float y = c.b0 * x + z1;
            z1 = c.b1 * x - c.a1 * y + z2;
            z2 = c.b2 * x - c.a2 * y;
            return y;
        }
        inline void sanitize() {
            if (!std::isfinite(z1) || std::fabs(z1) < 1e-18f) z1 = 0.0f;
            if (!std::isfinite(z2) || std::fabs(z2) < 1e-18f) z2 = 0.0f;
        }
    };

    struct EarlyTapState {
        float delaySamples = 480.0f;
        float distanceMeters = 3.43f;
        float tapGain = 0.25f;
        float panL = 0.70710678f;
        float panR = 0.70710678f;
        float earDelayDeltaSamples = 0.0f; // positive -> R leads, L delayed
        float midGain = 0.85f;
        float azDeg = 0.0f;
        float elDeg = 0.0f;
        BiquadCoeffs lowShelf{};
        BiquadCoeffs highShelf{};
        std::array<float, kWallHrirTaps> hrirL{};
        std::array<float, kWallHrirTaps> hrirR{};
        bool hasHrir = false;
    };

    struct alignas(64) RoomRenderState {
        std::array<EarlyTapState, kNumWalls> earlyTaps{};
        std::array<int, kFdnLines> fdnDelays{};
        std::array<float, kFdnLines> fdnGain{};
        std::array<float, kFdnLines> fdnDamp{};
        std::array<float, kFdnLines> fdnInL{};
        std::array<float, kFdnLines> fdnInR{};
        std::array<float, kFdnLines> fdnOutL{};
        std::array<float, kFdnLines> fdnOutR{};
        float fdnEnergyNorm = 1.0f;
        float fdnPreDelaySamples = 0.0f;
        float effectiveWet = 0.20f;
        float earlyWetMix = 0.55f;
        float lateWetMix = 0.45f;
        float roomSizeMeters = 5.5f;
        float rt60Seconds = 0.8f;
        bool earlyHrtfEnabled = false;
        bool airAbsActive = false;
        BiquadCoeffs airFilter1{};
        BiquadCoeffs airFilter2{};
        int sampleRate = 48000;
        uint64_t generation = 0;
    };

    RoomEngine();

    void reset();
    void configure(int sampleRate);

    // Static acoustic helpers (usable from tests & UI)
    static RoomParams presetParams(RoomPreset preset);
    static void wallMaterialDamping(WallMaterial material, float& outLow, float& outMid, float& outHigh);
    static void getRoomDimensions(float roomSizeMeters, float& outWidth, float& outDepth, float& outHeight);
    static float computeDistanceDryWet(float distanceMeters, float nearFieldMeters = 1.0f, float farFieldMeters = 15.0f);
    static float computeEffectiveDryWet(float distanceMeters, const RoomParams& params);

    // Worker / control-thread precompute (zero heap allocs; publishes into wait-free triple buffer)
    void recomputeAndPublishOffAudioThread(const RoomParams& params,
                                           float srcX, float srcY, float srcZ,
                                           int sampleRate,
                                           const HrtfDatabase* optionalDb = nullptr);

    // Wait-free audio-thread state claim (must be called at top of audio sub-block)
    void consumePublishedStateAudioThread();

    // Pre-HRTF ISO 9613-1 atmospheric HF absorption (audio thread, zero trig, zero allocs)
    bool isAirAbsorptionActive() const { return mActiveState && mActiveState->airAbsActive; }
    void processAirAbsorptionAudioThread(float& ioL, float& ioR);
    void processAirAbsorptionBlockAudioThread(float* ioL, float* ioR, int numFrames);

    // Full room processing (block-oriented, single call per sub-block, cache-friendly, zero allocs)
    void processRoomBlockAudioThread(const float* inL, const float* inR,
                                     float* outWetL, float* outWetR, int numFrames);

    // Per-sample wrapper (for convenience / unit testing)
    void processRoomSampleAudioThread(float inL, float inR, float& outWetL, float& outWetR);

    // Standalone FDN-only sample processor for exact RT60 / stability host testing (audio-thread safe)
    void processFdnOnlySample(float inL, float inR, float& outL, float& outR);

    // Standalone Early-Reflections-only sample processor for exact geometry / wall-absorption host testing
    void processEarlyOnlySample(float inL, float inR, float& outL, float& outR);

    // Inspect active published state (non-audio-thread test/diagnostic helper)
    const RoomRenderState& getActiveState() const { return *mActiveState; }

private:
    static BiquadCoeffs makeLowShelf(float sampleRate, float freqHz, float gainLinear);
    static BiquadCoeffs makeHighShelf(float sampleRate, float freqHz, float gainLinear);
    static void computeStateInto(const RoomParams& params,
                                 float srcX, float srcY, float srcZ,
                                 int sampleRate,
                                 const HrtfDatabase* optionalDb,
                                 RoomRenderState& outState);

    void initMicroFadeRamp();

    // Wait-free 3-slot atomic triple buffer (slot 0 = worker write, 1 = mailbox, 2 = audio read)
    std::array<RoomRenderState, 3> mStates{};
    int mWorkerSlot = 0;
    std::atomic<int> mMailboxSlot{1};
    std::atomic<bool> mMailboxFresh{false};
    int mAudioSlot = 2;
    const RoomRenderState* mActiveState = nullptr;
    uint64_t mStateGenCounter = 0;

    // Smooth micro-fade on state swaps (5.33 ms Hann ramp, zero audio-thread trig)
    std::array<float, kMicroFadeLen> mMicroFadeRamp{};
    float mPrevEffectiveWet = 0.0f;
    float mPrevEarlyWetMix = 0.55f;
    float mPrevLateWetMix = 0.45f;
    std::array<float, kNumWalls> mPrevTapDelays{};
    std::array<float, kNumWalls> mPrevTapGains{};
    int mFadePos = 0;
    bool mFadeActive = false;

    // Early-reflection mono delay ring + per-tap 3-band shelf states + compact wall-HRIR history
    std::array<float, kEarlyDelaySize> mEarlyRingMono{};
    int mEarlyWriteIdx = 0;

    // Shared 3-band wall absorption biquad states on summed stereo early output (LTI-exact, 3x faster than 6x2)
    BiquadState mEarlyLowStateL{};
    BiquadState mEarlyLowStateR{};
    BiquadState mEarlyHighStateL{};
    BiquadState mEarlyHighStateR{};
    std::array<std::array<float, kWallHrirTaps>, kNumWalls> mWallHrirHist{};
    int mWallHrirHistIdx = 0;

    // Pre-delay line feeding FDN late reverb (cross-fed from early reflections)
    std::array<float, kPreDelaySize> mPreDelayL{};
    std::array<float, kPreDelaySize> mPreDelayR{};
    int mPreDelayWriteIdx = 0;

    // 16-line orthogonal Hadamard FDN delay lines (padded stride avoids 16 KB L1 cache aliasing) + 1-pole damping
    std::array<std::array<float, kFdnLineStride>, kFdnLines> mFdnLines{};
    std::array<int, kFdnLines> mFdnWriteIdx{};
    std::array<float, kFdnLines> mFdnDampState{};

    // Pre-HRTF ISO 9613-1 air absorption filter states (L/R x 2 cascaded shelves)
    BiquadState mAirStateL1{};
    BiquadState mAirStateR1{};
    BiquadState mAirStateL2{};
    BiquadState mAirStateR2{};

    int mSampleRate = 48000;
};

} // namespace arbiter
