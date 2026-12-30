// Copyright (c) 2026 SniperOfTDM. All rights reserved.
// See LICENSE at the repository root.

#pragma once

#include <cstddef>
#include <cstdint>
#include <vector>

namespace arbiter {

enum class HrirRepresentationMode : int {
    Raw = 0,
    MinimumPhase = 1
};

enum class HrtfInterpolationMode : int {
    ComplexBarycentric = 0,
    MagnitudeItdBarycentric = 1
};

/**
 * Off-thread / worker-side time-aligned spherical barycentric HRTF interpolator (Q2).
 *
 * At dataset load:
 * 1. Computes fractional onset delays (delayL, delayR) via cross-correlation + parabolic fit,
 *    and time-aligns every HRIR to a common anchor using an 8-tap Kaiser-windowed sinc filter.
 * 2. Builds an exact Spherical Delaunay Triangulation via 3D Convex Hull on the unit sphere
 *    with a CSR 2x2-degree spatial grid for O(1) triangle lookup.
 * 3. Falls back smoothly to a normalized Gaussian kernel (sigma = 5 deg) on degenerate datasets.
 *
 * At synthesis time (worker thread, zero allocations):
 * - Looks up containing triangle + barycentric weights (w0, w1, w2).
 * - Blends time-aligned HRIRs and delays separately (eliminating comb filtering).
 * - Re-applies fractional delay + sample-rate / pinna-scale resampling via 8-tap Kaiser sinc.
 */
class HrirInterpolator {
public:
    static constexpr int kGridAzBins = 180; // 2-degree azimuth grid
    static constexpr int kGridElBins = 91;  // 2-degree elevation grid (-90..+90)
    static constexpr int kSincHalfTaps = 4; // 8-tap windowed sinc for fractional delay/resampling

    struct AlignedEntry {
        float ux = 0.0f;
        float uy = 0.0f;
        float uz = -1.0f;
        float delayL = 0.0f; // Fractional onset delay in source samples (>= 0)
        float delayR = 0.0f;
        float itdSamples = 0.0f; // Fractional broadband ITD (delayR - delayL; >0 means right ear delayed)
        float energyL = 0.0f;
        float energyR = 0.0f;
        std::vector<float> alignedL;
        std::vector<float> alignedR;
        // Stage 1.1 & 1.2: Minimum-phase HRIR + log-magnitude spectrum (precomputed at pack load)
        std::vector<float> minPhaseL;
        std::vector<float> minPhaseR;
        std::vector<float> logMagL;
        std::vector<float> logMagR;
    };

    struct Triangle {
        uint32_t v0 = 0;
        uint32_t v1 = 0;
        uint32_t v2 = 0;
        // Precomputed cross products of unit vertices for fast ray-triangle barycentric test:
        // c12 = v1 x v2, c20 = v2 x v0, c01 = v0 x v1
        double c12x = 0.0, c12y = 0.0, c12z = 0.0;
        double c20x = 0.0, c20y = 0.0, c20z = 0.0;
        double c01x = 0.0, c01y = 0.0, c01z = 0.0;
    };

    struct RawEntryView {
        float ux;
        float uy;
        float uz;
        const int16_t* leftIr;
        const int16_t* rightIr;
    };

    void clear();

    // Builds onset-aligned HRIRs, spherical Delaunay triangulation, and O(1) lookup grid.
    bool build(const std::vector<RawEntryView>& entries, uint32_t irLength, uint32_t sampleRate);

    bool isReady() const { return mReady; }
    bool hasTriangulation() const { return !mTriangles.empty(); }
    float getAnchorSample() const { return mAnchorSample; }
    size_t getEntryCount() const { return mAligned.size(); }
    size_t getTriangleCount() const { return mTriangles.size(); }

    bool getAlignedEntry(size_t index, const float*& outAlignedL, const float*& outAlignedR,
                         float& outDelayL, float& outDelayR) const;

    // Queries exact spherical barycentric weights (or Gaussian fallback).
    // Returns number of active vertices (1..4).
    int queryWeights(float azimuthDeg, float elevationDeg,
                     uint32_t outIndices[4], float outWeights[4]) const;

    // Synthesizes time-aligned interpolated HRIR into caller-provided buffers (zero heap allocs).
    void synthesize(float azimuthDeg, float elevationDeg,
                    const std::vector<RawEntryView>& rawEntries,
                    float* outLeftIr, float* outRightIr, int outIrLength,
                    int targetSampleRate, float pinnaScale,
                    HrirRepresentationMode repMode = HrirRepresentationMode::Raw,
                    HrtfInterpolationMode interpMode = HrtfInterpolationMode::ComplexBarycentric) const;

    bool getMinPhaseEntry(size_t index, const float*& outMinL, const float*& outMinR,
                          float& outItdSamples) const;

    // 8-tap Kaiser-windowed sinc fractional sample evaluation (zero allocations).
    static float sampleSinc8(const float* ir, int len, float pos);

private:
    void buildConvexHullDelaunay(const std::vector<RawEntryView>& entries);
    void buildTriangleGrid(const std::vector<RawEntryView>& entries);

    bool mReady = false;
    uint32_t mIrLength = 0;
    uint32_t mSampleRate = 48000;
    uint32_t mMagFftLen = 256;
    float mAnchorSample = 8.0f;

    std::vector<AlignedEntry> mAligned;
    std::vector<Triangle> mTriangles;
    std::vector<uint32_t> mCellOffsets;   // size = kGridAzBins * kGridElBins + 1
    std::vector<uint32_t> mCellTriangles; // flat triangle index list per 2x2 cell
};

} // namespace arbiter
