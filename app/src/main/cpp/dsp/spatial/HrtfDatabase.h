#pragma once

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

#ifdef __ANDROID__
    bool loadFromAsset(AAssetManager* mgr, const char* path);
#endif
    bool loadFromFile(const char* path);

    void getInterpolatedHrir(float azimuthDeg, float elevationDeg,
                             float* outLeftIr, float* outRightIr, int irLength,
                             int targetSampleRate = 48000,
                             float pinnaScale = 1.0f) const;

    uint32_t getSampleRate() const { return mSampleRate; }
    uint32_t getIrLength() const { return mIrLength; }
    size_t getDirectionCount() const { return mEntries.size(); }

private:
    std::vector<HrirEntry> mEntries;
    uint32_t mIrLength = 128;
    uint32_t mSampleRate = 48000;

    bool parseBuffer(const uint8_t* ptr, size_t len);
    void findNearestEntries(float azimuthDeg, float elevationDeg,
                            const HrirEntry* nearest[4], float weights[4]) const;
};

} // namespace arbiter
