#include "HrtfDatabase.h"
#include <algorithm>
#include <cmath>
#include <cstring>
#include <fstream>

namespace arbiter {

bool HrtfDatabase::parseBuffer(const uint8_t* ptr, size_t len) {
    if (!ptr || len < 12) return false;

    uint32_t entryCount = 0;
    uint32_t irLength = 0;
    uint32_t sampleRate = 0;
    std::memcpy(&entryCount, ptr, 4); ptr += 4;
    std::memcpy(&irLength, ptr, 4); ptr += 4;
    std::memcpy(&sampleRate, ptr, 4); ptr += 4;

    if (entryCount == 0 || entryCount > 20000 || irLength < 32 || irLength > 512) {
        return false;
    }

    size_t entryBytes = 8 + static_cast<size_t>(irLength) * sizeof(int16_t) * 2;
    if (12 + static_cast<size_t>(entryCount) * entryBytes > len) {
        return false;
    }

    mIrLength = irLength;
    mSampleRate = (sampleRate > 0) ? sampleRate : 48000;
    constexpr float kDegToRad = 3.14159265358979323846f / 180.0f;
    mEntries.resize(entryCount);
    for (uint32_t i = 0; i < entryCount; ++i) {
        std::memcpy(&mEntries[i].elevationDeg, ptr, 4); ptr += 4;
        std::memcpy(&mEntries[i].azimuthDeg, ptr, 4); ptr += 4;

        float elRad = mEntries[i].elevationDeg * kDegToRad;
        float azRad = mEntries[i].azimuthDeg * kDegToRad;
        float cosEl = std::cos(elRad);
        mEntries[i].ux = cosEl * std::sin(azRad);
        mEntries[i].uy = std::sin(elRad);
        mEntries[i].uz = -cosEl * std::cos(azRad);

        mEntries[i].leftIr.resize(mIrLength);
        std::memcpy(mEntries[i].leftIr.data(), ptr, mIrLength * sizeof(int16_t));
        ptr += mIrLength * sizeof(int16_t);

        mEntries[i].rightIr.resize(mIrLength);
        std::memcpy(mEntries[i].rightIr.data(), ptr, mIrLength * sizeof(int16_t));
        ptr += mIrLength * sizeof(int16_t);
    }
    return true;
}

#ifdef __ANDROID__
bool HrtfDatabase::loadFromAsset(AAssetManager* mgr, const char* path) {
    if (!mgr || !path) return false;
    AAsset* asset = AAssetManager_open(mgr, path, AASSET_MODE_BUFFER);
    if (!asset) return false;

    const auto* buf = static_cast<const uint8_t*>(AAsset_getBuffer(asset));
    off_t len = AAsset_getLength(asset);
    bool ok = len > 0 && parseBuffer(buf, static_cast<size_t>(len));

    AAsset_close(asset);
    return ok;
}
#endif

bool HrtfDatabase::loadFromFile(const char* path) {
    if (!path) return false;
    std::ifstream file(path, std::ios::binary | std::ios::ate);
    if (!file.is_open()) return false;

    std::streamsize len = file.tellg();
    if (len < 12) return false;
    file.seekg(0, std::ios::beg);

    std::vector<uint8_t> buf(static_cast<size_t>(len));
    if (!file.read(reinterpret_cast<char*>(buf.data()), len)) return false;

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
    float elRad = clampedEl * kDegToRad;
    float azRad = azimuthDeg * kDegToRad;
    float cosEl = std::cos(elRad);
    float tx = cosEl * std::sin(azRad);
    float ty = std::sin(elRad);
    float tz = -cosEl * std::cos(azRad);

    for (const auto& entry : mEntries) {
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
                                       int targetSampleRate, float pinnaScale) const {
    if (mEntries.empty() || irLength <= 0 || mIrLength == 0) {
        if (irLength > 0) {
            std::memset(outLeftIr, 0, static_cast<size_t>(irLength) * sizeof(float));
            std::memset(outRightIr, 0, static_cast<size_t>(irLength) * sizeof(float));
        }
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

    // Linearly resample HRIR taps when track plays at 44.1/96 kHz or pinna-scaled (0.80..1.25).
    // Preserve broadband energy across pinna scales using sqrt(pinna) * (srcSr/dstSr) so 0.80x and 1.25x stay balanced.
    const float srScale = srcSr / dstSr;
    const float gainNorm = srScale * std::sqrt(clampedPinna);
    for (int i = 0; i < irLength; ++i) {
        float srcPos = static_cast<float>(i) * rateRatio;
        int idx0 = static_cast<int>(srcPos);
        if (idx0 >= srcMaxIdx) {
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
}

} // namespace arbiter
