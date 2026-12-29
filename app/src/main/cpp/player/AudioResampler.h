#pragma once

#include <algorithm>
#include <cmath>
#include <cstddef>
#include <vector>

namespace arbiter {

/**
 * Producer-side stereo sample-rate converter (SRC).
 * Q0 baseline: linear interpolation matching legacy OboeAudioPlayer resampler.
 * Q3 upgrades this to high-quality Kaiser-windowed sinc SRC (THD+N < -90 dB).
 */
class AudioResampler {
public:
    void configure(int srcRate, int dstRate) {
        mSrcRate = (srcRate > 0) ? srcRate : 48000;
        mDstRate = (dstRate > 0) ? dstRate : 48000;
        mStep = static_cast<double>(mSrcRate) / static_cast<double>(mDstRate);
        reset();
    }

    void reset() {
        mPhase = 0.0;
        mHistory.clear();
    }

    int getSrcRate() const { return mSrcRate; }
    int getDstRate() const { return mDstRate; }
    bool isPassthrough() const { return mSrcRate == mDstRate; }

    // Processes interleaved stereo input frames and appends interleaved stereo output frames to `out`.
    void process(const float* inStereo, size_t inFrames, std::vector<float>& outStereo) {
        outStereo.clear();
        if (!inStereo || inFrames == 0) return;
        if (mSrcRate == mDstRate) {
            outStereo.assign(inStereo, inStereo + inFrames * 2);
            return;
        }

        const size_t prevFrames = mHistory.size() / 2;
        mHistory.insert(mHistory.end(), inStereo, inStereo + inFrames * 2);
        const size_t totalFrames = prevFrames + inFrames;
        if (totalFrames < 2) return;

        const size_t estOut = static_cast<size_t>(static_cast<double>(inFrames) / mStep) + 8;
        outStereo.reserve(estOut * 2);

        while (mPhase + 1.0 < static_cast<double>(totalFrames)) {
            const size_t idx = static_cast<size_t>(mPhase);
            const float frac = static_cast<float>(mPhase - static_cast<double>(idx));
            const float* p0 = &mHistory[idx * 2];
            const float* p1 = &mHistory[(idx + 1) * 2];
            outStereo.push_back(p0[0] + (p1[0] - p0[0]) * frac);
            outStereo.push_back(p0[1] + (p1[1] - p0[1]) * frac);
            mPhase += mStep;
        }

        const size_t consumed = std::min(static_cast<size_t>(mPhase), totalFrames);
        if (consumed > 0) {
            mHistory.erase(mHistory.begin(), mHistory.begin() + static_cast<std::ptrdiff_t>(consumed * 2));
            mPhase -= static_cast<double>(consumed);
        }
    }

private:
    int mSrcRate = 48000;
    int mDstRate = 48000;
    double mStep = 1.0;
    double mPhase = 0.0;
    std::vector<float> mHistory;
};

} // namespace arbiter
