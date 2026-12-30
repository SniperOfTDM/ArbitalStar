// Copyright (c) 2026 SniperOfTDM. All rights reserved.
// See LICENSE at the repository root.

#include "HrtfDatabase.h"
#include <algorithm>
#include <cmath>
#include <cstring>
#include <fstream>

namespace arbiter {

bool HrtfDatabase::loadFromBuffer(const uint8_t* ptr, size_t len) {
    return parseBuffer(ptr, len);
}

bool HrtfDatabase::getEntryAligned(size_t index, const float*& outAlignedL, const float*& outAlignedR,
                                   float& outDelayL, float& outDelayR) const {
    return mInterpolator.getAlignedEntry(index, outAlignedL, outAlignedR, outDelayL, outDelayR);
}

bool HrtfDatabase::getEntryMinPhase(size_t index, const float*& outMinL, const float*& outMinR,
                                    float& outItdSamples) const {
    return mInterpolator.getMinPhaseEntry(index, outMinL, outMinR, outItdSamples);
}

bool HrtfDatabase::getRawEntry(size_t index, float& outAzDeg, float& outElDeg,
                               const int16_t*& outRawL, const int16_t*& outRawR) const {
    if (index >= mEntries.size()) return false;
    outAzDeg = mEntries[index].azimuthDeg;
    outElDeg = mEntries[index].elevationDeg;
    outRawL = mEntries[index].leftIr.data();
    outRawR = mEntries[index].rightIr.data();
    return true;
}

bool HrtfDatabase::parseBuffer(const uint8_t* ptr, size_t len) {
    if (!ptr || len < 12 || len > kMaxFileBytes) return false;

    uint32_t entryCount = 0;
    uint32_t irLength = 0;
    uint32_t sampleRate = 0;
    std::memcpy(&entryCount, ptr, 4); ptr += 4;
    std::memcpy(&irLength, ptr, 4); ptr += 4;
    std::memcpy(&sampleRate, ptr, 4); ptr += 4;

    if (entryCount < kMinEntryCount || entryCount > kMaxEntryCount ||
        irLength < kMinIrLength || irLength > kMaxIrLength ||
        sampleRate < kMinSampleRate || sampleRate > kMaxSampleRate) {
        return false;
    }

    // Overflow-safe 64-bit byte size calculation; require exact file size to reject truncated or wrong-size packs
    const uint64_t irBytesPerEar = static_cast<uint64_t>(irLength) * sizeof(int16_t);
    const uint64_t entryBytes = 8ULL + irBytesPerEar * 2ULL;
    const uint64_t requiredBytes = 12ULL + static_cast<uint64_t>(entryCount) * entryBytes;
    if (requiredBytes > static_cast<uint64_t>(kMaxFileBytes) ||
        static_cast<uint64_t>(len) != requiredBytes) {
        return false;
    }

    constexpr float kDegToRad = 3.14159265358979323846f / 180.0f;
    // Parse into a temporary vector so a malformed dataset never corrupts an already-loaded database
    std::vector<HrirEntry> parsed;
    parsed.resize(entryCount);

    int32_t maxAbsTap = 0;
    for (uint32_t i = 0; i < entryCount; ++i) {
        float elDeg = 0.0f;
        float azDeg = 0.0f;
        std::memcpy(&elDeg, ptr, 4); ptr += 4;
        std::memcpy(&azDeg, ptr, 4); ptr += 4;

        if (!std::isfinite(elDeg) || !std::isfinite(azDeg) ||
            elDeg < -180.0f || elDeg > 180.0f ||
            azDeg < -720.0f || azDeg > 720.0f) {
            return false;
        }

        parsed[i].elevationDeg = elDeg;
        parsed[i].azimuthDeg = azDeg;

        float elRad = elDeg * kDegToRad;
        float azRad = azDeg * kDegToRad;
        float cosEl = std::cos(elRad);
        parsed[i].ux = cosEl * std::sin(azRad);
        parsed[i].uy = std::sin(elRad);
        parsed[i].uz = -cosEl * std::cos(azRad);

        parsed[i].leftIr.resize(irLength);
        std::memcpy(parsed[i].leftIr.data(), ptr, static_cast<size_t>(irBytesPerEar));
        ptr += static_cast<size_t>(irBytesPerEar);

        parsed[i].rightIr.resize(irLength);
        std::memcpy(parsed[i].rightIr.data(), ptr, static_cast<size_t>(irBytesPerEar));
        ptr += static_cast<size_t>(irBytesPerEar);

        if (maxAbsTap == 0) {
            for (uint32_t t = 0; t < irLength; ++t) {
                int32_t l = std::abs(static_cast<int32_t>(parsed[i].leftIr[t]));
                int32_t r = std::abs(static_cast<int32_t>(parsed[i].rightIr[t]));
                if (l > maxAbsTap) maxAbsTap = l;
                if (r > maxAbsTap) maxAbsTap = r;
            }
        }
    }

    // Reject completely zeroed/silent packs so spatial playback never goes mute
    if (maxAbsTap == 0) {
        return false;
    }

    mEntries = std::move(parsed);
    mIrLength = irLength;
    mSampleRate = sampleRate;

    // Build views and Q2 time-aligned spherical Delaunay barycentric interpolator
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
    mTimeAligned = mInterpolator.build(mRawViews, mIrLength, mSampleRate);
    buildLookupGrid();
    return true;
}

void HrtfDatabase::buildLookupGrid() {
    mLookupGrid.clear();
    if (mEntries.empty() || mEntries.size() <= static_cast<size_t>(kCandidatesPerCell)) {
        return;
    }

    constexpr float kDegToRad = 3.14159265358979323846f / 180.0f;
    mLookupGrid.resize(static_cast<size_t>(kLookupAzBins * kLookupElBins));

    const size_t n = mEntries.size();
    for (int azBin = 0; azBin < kLookupAzBins; ++azBin) {
        const float azDeg = static_cast<float>(azBin * 2) + 1.0f;
        const float azRad = azDeg * kDegToRad;
        const float sinAz = std::sin(azRad);
        const float cosAz = std::cos(azRad);

        for (int elBin = 0; elBin < kLookupElBins; ++elBin) {
            const float elDeg = std::clamp(static_cast<float>(elBin * 2 - 90), -90.0f, 90.0f);
            const float elRad = elDeg * kDegToRad;
            const float cosEl = std::cos(elRad);
            const float tx = cosEl * sinAz;
            const float ty = std::sin(elRad);
            const float tz = -cosEl * cosAz;

            float bestDist[kCandidatesPerCell];
            uint16_t bestIdx[kCandidatesPerCell];
            for (int k = 0; k < kCandidatesPerCell; ++k) {
                bestDist[k] = 1e9f;
                bestIdx[k] = 0;
            }

            for (size_t i = 0; i < n; ++i) {
                const float dx = mEntries[i].ux - tx;
                const float dy = mEntries[i].uy - ty;
                const float dz = mEntries[i].uz - tz;
                const float d2 = dx * dx + dy * dy + dz * dz;
                if (d2 < bestDist[kCandidatesPerCell - 1]) {
                    int pos = kCandidatesPerCell - 1;
                    while (pos > 0 && d2 < bestDist[pos - 1]) {
                        bestDist[pos] = bestDist[pos - 1];
                        bestIdx[pos] = bestIdx[pos - 1];
                        --pos;
                    }
                    bestDist[pos] = d2;
                    bestIdx[pos] = static_cast<uint16_t>(i);
                }
            }

            LookupCell& cell = mLookupGrid[static_cast<size_t>(azBin * kLookupElBins + elBin)];
            cell.count = static_cast<uint8_t>(std::min<size_t>(n, static_cast<size_t>(kCandidatesPerCell)));
            for (uint8_t k = 0; k < cell.count; ++k) {
                cell.indices[k] = bestIdx[k];
            }
        }
    }
}

#ifdef __ANDROID__
bool HrtfDatabase::loadFromAsset(AAssetManager* mgr, const char* path) {
    if (!mgr || !path || path[0] == '\0') return false;
    AAsset* asset = AAssetManager_open(mgr, path, AASSET_MODE_BUFFER);
    if (!asset) return false;

    const auto* buf = static_cast<const uint8_t*>(AAsset_getBuffer(asset));
    off_t len = AAsset_getLength(asset);
    bool ok = len >= 12 &&
              static_cast<uint64_t>(len) <= static_cast<uint64_t>(kMaxFileBytes) &&
              parseBuffer(buf, static_cast<size_t>(len));

    AAsset_close(asset);
    return ok;
}
#endif

bool HrtfDatabase::loadFromFile(const char* path) {
    if (!path || path[0] == '\0') return false;
    std::ifstream file(path, std::ios::binary | std::ios::ate);
    if (!file.is_open()) return false;

    const std::streampos pos = file.tellg();
    if (pos == std::streampos(-1)) return false;
    const auto len = static_cast<int64_t>(pos);
    if (len < 12 || static_cast<uint64_t>(len) > static_cast<uint64_t>(kMaxFileBytes)) {
        return false;
    }
    file.seekg(0, std::ios::beg);
    if (!file.good()) return false;

    std::vector<uint8_t> buf(static_cast<size_t>(len));
    if (!file.read(reinterpret_cast<char*>(buf.data()), static_cast<std::streamsize>(len)) ||
        file.gcount() != static_cast<std::streamsize>(len)) {
        return false;
    }

    return parseBuffer(buf.data(), buf.size());
}

void HrtfDatabase::findNearestEntries(float azimuthDeg, float elevationDeg,
                                      const HrirEntry* nearest[4], float weights[4]) const {
    if (mEntries.empty()) {
        for (int i = 0; i < 4; ++i) {
            nearest[i] = nullptr;
            weights[i] = 0.0f;
        }
        return;
    }

    struct DistEntry {
        float distSq;
        const HrirEntry* entry;
    };

    DistEntry dists[4] = {
        {1e9f, nullptr}, {1e9f, nullptr}, {1e9f, nullptr}, {1e9f, nullptr}
    };

    constexpr float kDegToRad = 3.14159265358979323846f / 180.0f;
    float clampedEl = std::clamp(elevationDeg, -90.0f, 90.0f);
    float normAz = std::fmod(azimuthDeg, 360.0f);
    if (normAz < 0.0f) normAz += 360.0f;
    float elRad = clampedEl * kDegToRad;
    float azRad = normAz * kDegToRad;
    float cosEl = std::cos(elRad);
    float tx = cosEl * std::sin(azRad);
    float ty = std::sin(elRad);
    float tz = -cosEl * std::cos(azRad);

    auto considerEntry = [&](const HrirEntry& entry) {
        float dx = entry.ux - tx;
        float dy = entry.uy - ty;
        float dz = entry.uz - tz;
        // Squared 3D chord distance on unit sphere — exact great-circle monotonicity, zero pole jump
        float distSq = dx * dx + dy * dy + dz * dz;

        for (int i = 0; i < 4; ++i) {
            if (distSq < dists[i].distSq) {
                for (int j = 3; j > i; --j) {
                    dists[j] = dists[j - 1];
                }
                dists[i] = {distSq, &entry};
                break;
            }
        }
    };

    // O(1) lookup via precomputed 2x2-degree spatial grid (eliminates 710-entry linear scan)
    if (mLookupGrid.size() == static_cast<size_t>(kLookupAzBins * kLookupElBins)) {
        int azBin = static_cast<int>(normAz * 0.5f);
        if (azBin >= kLookupAzBins) azBin = 0;
        int elBin = static_cast<int>(std::lround((clampedEl + 90.0f) * 0.5f));
        elBin = std::clamp(elBin, 0, kLookupElBins - 1);
        const LookupCell& cell = mLookupGrid[static_cast<size_t>(azBin * kLookupElBins + elBin)];
        for (uint8_t c = 0; c < cell.count; ++c) {
            considerEntry(mEntries[cell.indices[c]]);
        }
    } else {
        for (const auto& entry : mEntries) {
            considerEntry(entry);
        }
    }

    float sumWeights = 0.0f;
    for (int i = 0; i < 4; ++i) {
        nearest[i] = dists[i].entry;
        if (!nearest[i]) {
            weights[i] = 0.0f;
            continue;
        }
        if (dists[i].distSq < 1e-6f) {
            for (int j = 0; j < 4; ++j) weights[j] = (j == i) ? 1.0f : 0.0f;
            return;
        }
        weights[i] = 1.0f / dists[i].distSq;
        sumWeights += weights[i];
    }

    if (sumWeights > 0.0f) {
        for (int i = 0; i < 4; ++i) {
            weights[i] /= sumWeights;
        }
    }
}

void HrtfDatabase::getInterpolatedHrir(float azimuthDeg, float elevationDeg,
                                       float* outLeftIr, float* outRightIr, int irLength,
                                       int targetSampleRate, float pinnaScale,
                                       HrirRepresentationMode repMode,
                                       HrtfInterpolationMode interpMode) const {
    if (!outLeftIr || !outRightIr || irLength <= 0) return;
    if (mEntries.empty() || mIrLength == 0) {
        std::memset(outLeftIr, 0, static_cast<size_t>(irLength) * sizeof(float));
        std::memset(outRightIr, 0, static_cast<size_t>(irLength) * sizeof(float));
        return;
    }

    if (!std::isfinite(azimuthDeg)) azimuthDeg = 0.0f;
    if (!std::isfinite(elevationDeg)) elevationDeg = 0.0f;
    if (!std::isfinite(pinnaScale)) pinnaScale = 1.0f;

    // Q2 + Q7: Time-aligned spherical Delaunay barycentric interpolation (Raw, MinPhase, or Magnitude+ITD)
    if (mTimeAligned && mInterpolator.isReady()) {
        mInterpolator.synthesize(azimuthDeg, elevationDeg, mRawViews,
                                 outLeftIr, outRightIr, irLength,
                                 targetSampleRate, pinnaScale, repMode, interpMode);
        return;
    }

    const HrirEntry* nearest[4] = {nullptr, nullptr, nullptr, nullptr};
    float weights[4] = {0.0f, 0.0f, 0.0f, 0.0f};
    findNearestEntries(azimuthDeg, elevationDeg, nearest, weights);

    constexpr float kScale = 1.0f / 32768.0f;
    const float srcSr = static_cast<float>(mSampleRate > 0 ? mSampleRate : 48000);
    const float dstSr = static_cast<float>(targetSampleRate > 0 ? targetSampleRate : 48000);
    // Frequency/time scaling per Middlebrooks (1999) for individual pinna/head sizing
    const float clampedPinna = std::clamp(pinnaScale, 0.80f, 1.25f);
    const float rateRatio = (srcSr / dstSr) * clampedPinna;
    const int srcLen = static_cast<int>(mIrLength);
    const int srcMaxIdx = srcLen - 1;

    if (std::abs(rateRatio - 1.0f) < 0.005f) {
        const int copyLen = std::min(irLength, srcLen);
        for (int i = 0; i < copyLen; ++i) {
            float lSum = 0.0f;
            float rSum = 0.0f;
            for (int j = 0; j < 4; ++j) {
                if (nearest[j]) {
                    lSum += nearest[j]->leftIr[i] * kScale * weights[j];
                    rSum += nearest[j]->rightIr[i] * kScale * weights[j];
                }
            }
            outLeftIr[i] = lSum;
            outRightIr[i] = rSum;
        }
        if (copyLen < irLength) {
            std::memset(outLeftIr + copyLen, 0, static_cast<size_t>(irLength - copyLen) * sizeof(float));
            std::memset(outRightIr + copyLen, 0, static_cast<size_t>(irLength - copyLen) * sizeof(float));
        }
        return;
    }

    // Q3.3: Compute exact resampled output tap count without truncating upsampled tails or over-zero-padding.
    const int validOutTaps = std::min(
        irLength,
        std::max(1, static_cast<int>(std::ceil(static_cast<double>(srcLen) * (static_cast<double>(dstSr) / static_cast<double>(srcSr)) / static_cast<double>(clampedPinna))))
    );
    const float srScale = srcSr / dstSr;
    const float gainNorm = srScale * std::sqrt(clampedPinna);
    for (int i = 0; i < validOutTaps; ++i) {
        float srcPos = static_cast<float>(i) * rateRatio;
        int idx0 = static_cast<int>(srcPos);
        if (idx0 < 0 || idx0 >= srcMaxIdx) {
            outLeftIr[i] = 0.0f;
            outRightIr[i] = 0.0f;
            continue;
        }
        float frac = srcPos - static_cast<float>(idx0);
        int idx1 = idx0 + 1;

        float l0 = 0.0f, l1 = 0.0f, r0 = 0.0f, r1 = 0.0f;
        for (int j = 0; j < 4; ++j) {
            if (nearest[j]) {
                float w = kScale * weights[j];
                l0 += nearest[j]->leftIr[idx0] * w;
                l1 += nearest[j]->leftIr[idx1] * w;
                r0 += nearest[j]->rightIr[idx0] * w;
                r1 += nearest[j]->rightIr[idx1] * w;
            }
        }
        outLeftIr[i] = (l0 + (l1 - l0) * frac) * gainNorm;
        outRightIr[i] = (r0 + (r1 - r0) * frac) * gainNorm;
    }
    if (validOutTaps < irLength) {
        std::memset(outLeftIr + validOutTaps, 0, static_cast<size_t>(irLength - validOutTaps) * sizeof(float));
        std::memset(outRightIr + validOutTaps, 0, static_cast<size_t>(irLength - validOutTaps) * sizeof(float));
    }
}

} // namespace arbiter
