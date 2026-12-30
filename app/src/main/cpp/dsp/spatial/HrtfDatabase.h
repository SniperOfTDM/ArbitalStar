// Copyright (c) 2026 SniperOfTDM. All rights reserved.
// See LICENSE at the repository root.

#pragma once

#include "HrirInterpolator.h"
#include <cstdint>
#include <vector>
#ifdef __ANDROID__
#include <android/asset_manager.h>
#endif

namespace arbiter {

struct HrirEntry {
    float elevationDeg;
    float azimuthDeg;
    float ux;
    float uy;
    float uz;
    std::vector<int16_t> leftIr;
    std::vector<int16_t> rightIr;
};

// Loads the preprocessed MIT Media Lab KEMAR HRTF binary dataset (128 taps, 16-bit PCM, 48 kHz)
// and performs allocation-free 4-neighbor inverse-distance interpolation on the audio thread.
class HrtfDatabase {
public:
    HrtfDatabase() = default;
    ~HrtfDatabase() = default;
    HrtfDatabase(HrtfDatabase&& other) noexcept
        : mEntries(std::move(other.mEntries)),
          mRawViews(std::move(other.mRawViews)),
          mInterpolator(std::move(other.mInterpolator)),
          mLookupGrid(std::move(other.mLookupGrid)),
          mIrLength(other.mIrLength),
          mSampleRate(other.mSampleRate),
          mTimeAligned(other.mTimeAligned) {
        refreshRawViews();
    }
    HrtfDatabase& operator=(HrtfDatabase&& other) noexcept {
        if (this != &other) {
            mEntries = std::move(other.mEntries);
            mRawViews = std::move(other.mRawViews);
            mInterpolator = std::move(other.mInterpolator);
            mLookupGrid = std::move(other.mLookupGrid);
            mIrLength = other.mIrLength;
            mSampleRate = other.mSampleRate;
            mTimeAligned = other.mTimeAligned;
            refreshRawViews();
        }
        return *this;
    }
    HrtfDatabase(const HrtfDatabase& other)
        : mEntries(other.mEntries),
          mInterpolator(other.mInterpolator),
          mLookupGrid(other.mLookupGrid),
          mIrLength(other.mIrLength),
          mSampleRate(other.mSampleRate),
          mTimeAligned(other.mTimeAligned) {
        refreshRawViews();
    }
    HrtfDatabase& operator=(const HrtfDatabase& other) {
        if (this != &other) {
            mEntries = other.mEntries;
            mInterpolator = other.mInterpolator;
            mLookupGrid = other.mLookupGrid;
            mIrLength = other.mIrLength;
            mSampleRate = other.mSampleRate;
            mTimeAligned = other.mTimeAligned;
            refreshRawViews();
        }
        return *this;
    }

#ifdef __ANDROID__
    bool loadFromAsset(AAssetManager* mgr, const char* path);
#endif
    bool loadFromFile(const char* path);
    bool loadFromBuffer(const uint8_t* ptr, size_t len);

    void getInterpolatedHrir(float azimuthDeg, float elevationDeg,
                             float* outLeftIr, float* outRightIr, int irLength,
                             int targetSampleRate = 48000,
                             float pinnaScale = 1.0f,
                             HrirRepresentationMode repMode = HrirRepresentationMode::Raw,
                             HrtfInterpolationMode interpMode = HrtfInterpolationMode::ComplexBarycentric) const;

    uint32_t getSampleRate() const { return mSampleRate; }
    uint32_t getIrLength() const { return mIrLength; }
    size_t getDirectionCount() const { return mEntries.size(); }

    // Q0/Q2/Q7 inspection & worker-thread DF-EQ normalization hooks (off-audio-thread)
    bool hasTimeAlignment() const { return mTimeAligned; }
    bool getEntryAligned(size_t index, const float*& outAlignedL, const float*& outAlignedR,
                         float& outDelayL, float& outDelayR) const;
    bool getEntryMinPhase(size_t index, const float*& outMinL, const float*& outMinR,
                          float& outItdSamples) const;
    bool getRawEntry(size_t index, float& outAzDeg, float& outElDeg,
                     const int16_t*& outRawL, const int16_t*& outRawR) const;
    // Stage 1.4: Worker-thread diffuse-field EQ normalization (opt-in; brings DF-EQ diff < 1 dB)
    bool normalizeDiffuseFieldEq(const HrtfDatabase* referenceDb = nullptr);

    static constexpr uint32_t kMinEntryCount = 1;
    static constexpr uint32_t kMaxEntryCount = 20000;
    static constexpr uint32_t kMinIrLength = 32;
    static constexpr uint32_t kMaxIrLength = 256;
    static constexpr uint32_t kMinSampleRate = 8000;
    static constexpr uint32_t kMaxSampleRate = 384000;
    static constexpr size_t kMaxFileBytes = 32ULL * 1024ULL * 1024ULL;
    static constexpr int kLookupAzBins = 180; // 2-degree azimuth grid
    static constexpr int kLookupElBins = 91;  // 2-degree elevation grid (-90..+90)
    static constexpr int kCandidatesPerCell = 8;

private:
    struct LookupCell {
        uint16_t indices[kCandidatesPerCell]{};
        uint8_t count = 0;
    };

    std::vector<HrirEntry> mEntries;
    std::vector<HrirInterpolator::RawEntryView> mRawViews;
    HrirInterpolator mInterpolator;
    std::vector<LookupCell> mLookupGrid;
    uint32_t mIrLength = 128;
    uint32_t mSampleRate = 48000;
    bool mTimeAligned = false;

    bool parseBuffer(const uint8_t* ptr, size_t len);
    void refreshRawViews() {
        mRawViews.resize(mEntries.size());
        for (size_t i = 0; i < mEntries.size(); ++i) {
            mRawViews[i] = {
                mEntries[i].ux,
                mEntries[i].uy,
                mEntries[i].uz,
                mEntries[i].leftIr.data(),
                mEntries[i].rightIr.data()
            };
        }
    }
    void buildLookupGrid();
    void findNearestEntries(float azimuthDeg, float elevationDeg,
                            const HrirEntry* nearest[4], float weights[4]) const;
};

} // namespace arbiter
