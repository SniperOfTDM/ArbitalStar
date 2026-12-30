// Copyright (c) 2026 SniperOfTDM. All rights reserved.
// See LICENSE at the repository root.

#pragma once

#include <algorithm>
#include <cmath>
#include <cstdint>
#include <vector>

namespace arbiter {

enum class VarispeedMode : int {
    SimpleResample = 0, // Default (classic vinyl pitch+tempo coupled varispeed)
    Wsola = 1           // Formant/pitch-preserving WSOLA time-stretch
};

/**
 * Formant/Pitch-Preserving WSOLA (Waveform Similarity Overlap-Add) Time Stretcher (Wave Q7 Stage 4.4):
 * - 40 ms Hann window (1920 samples @ 48 kHz), 20 ms synthesis hop (50% COLA overlap -> unity sum).
 * - +/- 5 ms (+/- 240 samples) cross-correlation tolerance search for phase-coherent pitch alignment.
 * - Supports tempo 0.5x .. 2.0x WITHOUT pitch change (Slowed+8D without chipmunk/deep-voice artifacts).
 * - Optional independent pitch scaling via post-WSOLA resampling.
 * - Designed to run on producer / decoder thread (never on the real-time Oboe audio callback).
 */
class WsolaTimeStretcher {
public:
    WsolaTimeStretcher() { configure(48000); }

    void configure(int sampleRate) {
        mSampleRate = std::clamp(sampleRate, 8000, 192000);
        // 40 ms window (even), 20 ms synthesis hop (50% overlap -> exact Hann COLA), +/- 5 ms search
        mWindowLen = std::max(64, (mSampleRate * 40 / 1000) & ~1);
        mSynthHop = mWindowLen / 2;
        mSearchHalf = std::max(8, mSampleRate * 5 / 1000);

        mHann.resize(static_cast<size_t>(mWindowLen));
        constexpr double kPi = 3.14159265358979323846;
        for (int i = 0; i < mWindowLen; ++i) {
            mHann[static_cast<size_t>(i)] = static_cast<float>(
                0.5 * (1.0 - std::cos(2.0 * kPi * static_cast<double>(i) / static_cast<double>(mWindowLen)))
            );
        }
        reset();
    }

    void reset() {
        mInQueueL.clear();
        mInQueueR.clear();
        mPrevTailL.assign(static_cast<size_t>(mSynthHop), 0.0f);
        mPrevTailR.assign(static_cast<size_t>(mSynthHop), 0.0f);
        mNatRefL.assign(static_cast<size_t>(mSynthHop), 0.0f);
        mNatRefR.assign(static_cast<size_t>(mSynthHop), 0.0f);
        mAnalysisPos = 0.0;
        mPrimed = false;
    }

    int getWindowLen() const { return mWindowLen; }
    int getSynthHop() const { return mSynthHop; }
    int getSearchHalf() const { return mSearchHalf; }

    /**
     * Offline / batch stereo WSOLA time-stretch.
     * - tempoRatio: playback tempo multiplier in [0.5, 2.0]:
     *     tempoRatio = 0.5 -> 2x slower (output is ~2x longer), pitch preserved!
     *     tempoRatio = 2.0 -> 2x faster (output is ~0.5x longer), pitch preserved!
     * - pitchRatio: optional independent pitch multiplier in [0.5, 2.0] (1.0 = original pitch).
     */
    void stretchStereo(const float* inInterleaved, int inFrames,
                       float tempoRatio, float pitchRatio,
                       std::vector<float>& outInterleaved) const {
        outInterleaved.clear();
        if (!inInterleaved || inFrames <= mWindowLen) {
            if (inInterleaved && inFrames > 0) {
                outInterleaved.assign(inInterleaved, inInterleaved + inFrames * 2);
            }
            return;
        }
        const double tempo = std::clamp(static_cast<double>(tempoRatio), 0.5, 2.0);
        const double pitch = std::clamp(static_cast<double>(pitchRatio), 0.5, 2.0);
        // Combined WSOLA analysis rate so post-WSOLA resampling by `pitch` yields exact `tempo` duration
        const double effectiveAnalysisRate = std::clamp(tempo / pitch, 0.25, 4.0);

        const int W = mWindowLen;
        const int Hs = mSynthHop;
        const int delta = mSearchHalf;
        const double Ha = static_cast<double>(Hs) * effectiveAnalysisRate;

        const int numHops = std::max(1, static_cast<int>(std::floor(static_cast<double>(inFrames - W) / std::max(1.0, Ha))));
        std::vector<float> stretched(static_cast<size_t>((numHops + 2) * Hs) * 2, 0.0f);

        // First frame copied at analysis pos 0
        for (int i = 0; i < W; ++i) {
            const float w = mHann[static_cast<size_t>(i)];
            stretched[static_cast<size_t>(i) * 2] += inInterleaved[static_cast<size_t>(i) * 2] * w;
            stretched[static_cast<size_t>(i) * 2 + 1] += inInterleaved[static_cast<size_t>(i) * 2 + 1] * w;
        }
        int prevBestStart = 0;

        for (int h = 1; h < numHops; ++h) {
            // Natural continuation reference = second half of previous chosen window [prevBestStart + Hs .. + W)
            const int natStart = std::clamp(prevBestStart + Hs, 0, inFrames - Hs);
            const int targetStart = static_cast<int>(std::llround(static_cast<double>(h) * Ha));
            const int searchLo = std::max(0, targetStart - delta);
            const int searchHi = std::min(inFrames - W, targetStart + delta);

            int bestStart = std::clamp(targetStart, 0, inFrames - W);
            double bestScore = -1e30;

            // Subsample cross-correlation by stride 2 for 2x speedup while keeping exact phase peak (refine +/-2)
            for (int cand = searchLo; cand <= searchHi; cand += 2) {
                double dot = 0.0;
                double eCand = 0.0;
                for (int k = 0; k < Hs; k += 2) {
                    const float refM = inInterleaved[static_cast<size_t>(natStart + k) * 2]
                                     + inInterleaved[static_cast<size_t>(natStart + k) * 2 + 1];
                    const float cndM = inInterleaved[static_cast<size_t>(cand + k) * 2]
                                     + inInterleaved[static_cast<size_t>(cand + k) * 2 + 1];
                    dot += static_cast<double>(refM) * cndM;
                    eCand += static_cast<double>(cndM) * cndM;
                }
                const double score = dot / std::sqrt(eCand + 1e-12);
                if (score > bestScore) {
                    bestScore = score;
                    bestStart = cand;
                }
            }
            // Fine 1-sample refinement around coarse best
            const int fineLo = std::max(searchLo, bestStart - 2);
            const int fineHi = std::min(searchHi, bestStart + 2);
            bestScore = -1e30;
            for (int cand = fineLo; cand <= fineHi; ++cand) {
                double dot = 0.0;
                double eCand = 0.0;
                for (int k = 0; k < Hs; ++k) {
                    const float refM = inInterleaved[static_cast<size_t>(natStart + k) * 2]
                                     + inInterleaved[static_cast<size_t>(natStart + k) * 2 + 1];
                    const float cndM = inInterleaved[static_cast<size_t>(cand + k) * 2]
                                     + inInterleaved[static_cast<size_t>(cand + k) * 2 + 1];
                    dot += static_cast<double>(refM) * cndM;
                    eCand += static_cast<double>(cndM) * cndM;
                }
                const double score = dot / std::sqrt(eCand + 1e-12);
                if (score > bestScore) {
                    bestScore = score;
                    bestStart = cand;
                }
            }

            const int outBase = h * Hs;
            for (int i = 0; i < W; ++i) {
                const float w = mHann[static_cast<size_t>(i)];
                stretched[static_cast<size_t>(outBase + i) * 2] +=
                    inInterleaved[static_cast<size_t>(bestStart + i) * 2] * w;
                stretched[static_cast<size_t>(outBase + i) * 2 + 1] +=
                    inInterleaved[static_cast<size_t>(bestStart + i) * 2 + 1] * w;
            }
            prevBestStart = bestStart;
        }

        const int validStretchedFrames = numHops * Hs;
        if (std::abs(pitch - 1.0) < 1e-4) {
            outInterleaved.assign(stretched.begin(), stretched.begin() + static_cast<size_t>(validStretchedFrames) * 2);
            return;
        }

        // Optional independent pitch shift via post-WSOLA resampling
        const int pitchedFrames = static_cast<int>(std::floor(static_cast<double>(validStretchedFrames - 1) / pitch));
        outInterleaved.resize(static_cast<size_t>(std::max(0, pitchedFrames)) * 2);
        double phase = 0.0;
        for (int i = 0; i < pitchedFrames; ++i) {
            const int i0 = static_cast<int>(phase);
            const float frac = static_cast<float>(phase - static_cast<double>(i0));
            const size_t p0 = static_cast<size_t>(i0) * 2;
            const size_t p1 = static_cast<size_t>(i0 + 1) * 2;
            outInterleaved[static_cast<size_t>(i) * 2] = stretched[p0] + (stretched[p1] - stretched[p0]) * frac;
            outInterleaved[static_cast<size_t>(i) * 2 + 1] = stretched[p0 + 1] + (stretched[p1 + 1] - stretched[p0 + 1]) * frac;
            phase += pitch;
        }
    }

    // Streaming producer-thread API: feeds stereo interleaved PCM and appends pitch-preserved output
    void pushAndProcessStereo(const float* inInterleaved, int inFrames, float tempoRatio,
                              std::vector<float>& outInterleaved) {
        outInterleaved.clear();
        if (!inInterleaved || inFrames <= 0) return;
        const double tempo = std::clamp(static_cast<double>(tempoRatio), 0.5, 2.0);
        if (std::abs(tempo - 1.0) < 1e-3 && mInQueueL.empty()) {
            outInterleaved.assign(inInterleaved, inInterleaved + static_cast<size_t>(inFrames) * 2);
            return;
        }
        mInQueueL.reserve(mInQueueL.size() + static_cast<size_t>(inFrames));
        mInQueueR.reserve(mInQueueR.size() + static_cast<size_t>(inFrames));
        for (int i = 0; i < inFrames; ++i) {
            mInQueueL.push_back(inInterleaved[static_cast<size_t>(i) * 2]);
            mInQueueR.push_back(inInterleaved[static_cast<size_t>(i) * 2 + 1]);
        }

        const int W = mWindowLen;
        const int Hs = mSynthHop;
        const int delta = mSearchHalf;
        const double Ha = static_cast<double>(Hs) * tempo;

        while (true) {
            const int avail = static_cast<int>(mInQueueL.size());
            const int targetStart = static_cast<int>(std::llround(mAnalysisPos));
            if (targetStart + delta + W > avail) break;

            int bestStart = std::clamp(targetStart, 0, avail - W);
            if (!mPrimed) {
                bestStart = 0;
                for (int i = 0; i < Hs; ++i) {
                    const float w = mHann[static_cast<size_t>(Hs + i)];
                    mPrevTailL[static_cast<size_t>(i)] = mInQueueL[static_cast<size_t>(Hs + i)] * w;
                    mPrevTailR[static_cast<size_t>(i)] = mInQueueR[static_cast<size_t>(Hs + i)] * w;
                    mNatRefL[static_cast<size_t>(i)] = mInQueueL[static_cast<size_t>(Hs + i)];
                    mNatRefR[static_cast<size_t>(i)] = mInQueueR[static_cast<size_t>(Hs + i)];
                }
                for (int i = 0; i < Hs; ++i) {
                    outInterleaved.push_back(mInQueueL[static_cast<size_t>(i)] * mHann[static_cast<size_t>(i)]);
                    outInterleaved.push_back(mInQueueR[static_cast<size_t>(i)] * mHann[static_cast<size_t>(i)]);
                }
                mPrimed = true;
                mAnalysisPos += Ha;
                continue;
            }

            const int searchLo = std::max(0, targetStart - delta);
            const int searchHi = std::min(avail - W, targetStart + delta);
            double bestScore = -1e30;
            for (int cand = searchLo; cand <= searchHi; cand += 2) {
                double dot = 0.0, eC = 0.0;
                for (int k = 0; k < Hs; k += 2) {
                    const float refM = mNatRefL[static_cast<size_t>(k)] + mNatRefR[static_cast<size_t>(k)];
                    const float cM = mInQueueL[static_cast<size_t>(cand + k)] + mInQueueR[static_cast<size_t>(cand + k)];
                    dot += static_cast<double>(refM) * cM;
                    eC += static_cast<double>(cM) * cM;
                }
                const double s = dot / std::sqrt(eC + 1e-12);
                if (s > bestScore) { bestScore = s; bestStart = cand; }
            }

            for (int i = 0; i < Hs; ++i) {
                const float wFirst = mHann[static_cast<size_t>(i)];
                outInterleaved.push_back(mPrevTailL[static_cast<size_t>(i)] + mInQueueL[static_cast<size_t>(bestStart + i)] * wFirst);
                outInterleaved.push_back(mPrevTailR[static_cast<size_t>(i)] + mInQueueR[static_cast<size_t>(bestStart + i)] * wFirst);
                const float wSecond = mHann[static_cast<size_t>(Hs + i)];
                mPrevTailL[static_cast<size_t>(i)] = mInQueueL[static_cast<size_t>(bestStart + Hs + i)] * wSecond;
                mPrevTailR[static_cast<size_t>(i)] = mInQueueR[static_cast<size_t>(bestStart + Hs + i)] * wSecond;
                mNatRefL[static_cast<size_t>(i)] = mInQueueL[static_cast<size_t>(bestStart + Hs + i)];
                mNatRefR[static_cast<size_t>(i)] = mInQueueR[static_cast<size_t>(bestStart + Hs + i)];
            }
            mAnalysisPos += Ha;

            // Trim consumed prefix to keep producer memory bounded
            const int drop = static_cast<int>(mAnalysisPos) - delta - 16;
            if (drop > W) {
                mInQueueL.erase(mInQueueL.begin(), mInQueueL.begin() + drop);
                mInQueueR.erase(mInQueueR.begin(), mInQueueR.begin() + drop);
                mAnalysisPos -= static_cast<double>(drop);
            }
        }
    }

private:
    int mSampleRate = 48000;
    int mWindowLen = 1920;
    int mSynthHop = 960;
    int mSearchHalf = 240;
    std::vector<float> mHann;

    std::vector<float> mInQueueL;
    std::vector<float> mInQueueR;
    std::vector<float> mPrevTailL;
    std::vector<float> mPrevTailR;
    std::vector<float> mNatRefL;
    std::vector<float> mNatRefR;
    double mAnalysisPos = 0.0;
    bool mPrimed = false;
};

} // namespace arbiter
