// Copyright (c) 2026 SniperOfTDM. All rights reserved.
// See LICENSE at the repository root.

#include "OfflineExportEngine.h"
#include "../dsp/DenormalGuard.h"
#include "../dsp/DspChain.h"
#include "../dsp/WsolaTimeStretcher.h"
#include "../dsp/dynamics/GainNode.h"
#include "../dsp/dynamics/Limiter.h"
#include "../dsp/dynamics/NormalizerNode.h"
#include "../dsp/eq/DynamicLoudnessNode.h"
#include "../dsp/eq/EqualizerNode.h"
#include "../dsp/spatial/SpatializerNode.h"
#include "../player/AudioResampler.h"
#include "MonoUpmixer.h"

#include <algorithm>
#include <chrono>
#include <cmath>
#include <cstdio>
#include <cstring>
#include <fstream>
#include <iomanip>
#include <sstream>

namespace arbiter {

namespace {

constexpr double kPi = 3.14159265358979323846;
constexpr int kDspSampleRate = 48000;
constexpr int kBlockFrames = 256;

inline float wrap360(float deg) {
    float r = std::fmod(deg, 360.0f);
    return (r < 0.0f) ? (r + 360.0f) : r;
}

struct Vec3 {
    float x = 0.0f;
    float y = 0.0f;
    float z = -1.0f;
};

Vec3 sphericalToUnitVec(float azDeg, float elDeg) {
    const float az = wrap360(azDeg) * static_cast<float>(kPi / 180.0);
    const float el = std::clamp(elDeg, -90.0f, 90.0f) * static_cast<float>(kPi / 180.0);
    const float cosEl = std::cos(el);
    return {cosEl * std::sin(az), std::sin(el), -cosEl * std::cos(az)};
}

void unitVecToSpherical(const Vec3& v, float& outAzDeg, float& outElDeg) {
    const float len = std::sqrt(v.x * v.x + v.y * v.y + v.z * v.z);
    if (len < 1e-6f) {
        outAzDeg = 0.0f;
        outElDeg = 0.0f;
        return;
    }
    const float nx = v.x / len;
    const float ny = std::clamp(v.y / len, -1.0f, 1.0f);
    const float nz = v.z / len;
    const float horiz = std::sqrt(nx * nx + nz * nz);
    outAzDeg = wrap360(std::atan2(nx, -nz) * static_cast<float>(180.0 / kPi));
    outElDeg = std::atan2(ny, horiz) * static_cast<float>(180.0 / kPi);
}

Vec3 slerpUnit(const Vec3& a, const Vec3& b, float t) {
    const float tc = std::clamp(t, 0.0f, 1.0f);
    float dot = std::clamp(a.x * b.x + a.y * b.y + a.z * b.z, -1.0f, 1.0f);
    if (dot > 0.9995f) {
        Vec3 r{a.x + (b.x - a.x) * tc, a.y + (b.y - a.y) * tc, a.z + (b.z - a.z) * tc};
        const float l = std::sqrt(r.x * r.x + r.y * r.y + r.z * r.z);
        return (l > 1e-6f) ? Vec3{r.x / l, r.y / l, r.z / l} : a;
    }
    if (dot < -0.9995f) {
        // Antipodal: rotate through +Y/+X orthogonal axis cleanly
        Vec3 ortho = (std::fabs(a.y) < 0.9f) ? Vec3{0.0f, 1.0f, 0.0f} : Vec3{1.0f, 0.0f, 0.0f};
        // Gram-Schmidt orthogonalize
        const float od = ortho.x * a.x + ortho.y * a.y + ortho.z * a.z;
        ortho = {ortho.x - od * a.x, ortho.y - od * a.y, ortho.z - od * a.z};
        const float ol = std::sqrt(ortho.x * ortho.x + ortho.y * ortho.y + ortho.z * ortho.z);
        if (ol > 1e-6f) {
            ortho = {ortho.x / ol, ortho.y / ol, ortho.z / ol};
        }
        const float theta = static_cast<float>(kPi) * tc;
        const float c = std::cos(theta);
        const float s = std::sin(theta);
        return {a.x * c + ortho.x * s, a.y * c + ortho.y * s, a.z * c + ortho.z * s};
    }
    const float theta = std::acos(dot);
    const float sinT = std::sin(theta);
    const float wA = std::sin((1.0f - tc) * theta) / sinT;
    const float wB = std::sin(tc * theta) / sinT;
    return {a.x * wA + b.x * wB, a.y * wA + b.y * wB, a.z * wA + b.z * wB};
}

// Cepstral spectral-envelope correction for formant preservation after pitch shifting.
// Keeps the coarse vocal-tract spectral envelope of [orig] while preserving the shifted
// pitch harmonics of [shifted].
void applyFormantEnvelopePreservation(const std::vector<float>& origStereo,
                                      std::vector<float>& shiftedStereo,
                                      float pitchRatio) {
    if (std::abs(pitchRatio - 1.0f) < 0.01f) return;
    const size_t nOrig = origStereo.size() / 2;
    const size_t nShifted = shiftedStereo.size() / 2;
    constexpr int N = 1024;
    constexpr int H = 256;
    constexpr int kBins = N / 2 + 1;
    if (nOrig < static_cast<size_t>(N) || nShifted < static_cast<size_t>(N)) return;

    std::array<float, N> win{};
    for (int i = 0; i < N; ++i) {
        win[static_cast<size_t>(i)] = static_cast<float>(
            0.5 * (1.0 - std::cos(2.0 * kPi * static_cast<double>(i) / static_cast<double>(N)))
        );
    }

    auto computeCepstralEnvelope = [&](const std::vector<PartitionedFftConvolver::Complex>& spec,
                                       std::array<float, kBins>& outEnv) {
        std::array<PartitionedFftConvolver::Complex, N> logMag{};
        for (int k = 0; k < kBins; ++k) {
            const float m = std::hypot(spec[static_cast<size_t>(k)].re, spec[static_cast<size_t>(k)].im);
            const float lm = std::log(std::max(m, 1e-6f));
            logMag[static_cast<size_t>(k)] = {lm, 0.0f};
            if (k > 0 && k < N / 2) {
                logMag[static_cast<size_t>(N - k)] = {lm, 0.0f};
            }
        }
        PartitionedFftConvolver::fftRadix2(logMag.data(), N, true);
        // Low-time cepstral lifter (keep smooth formant envelope, remove pitch ripples)
        constexpr int kQuefrencyOrder = 28;
        for (int q = kQuefrencyOrder + 1; q < N - kQuefrencyOrder; ++q) {
            logMag[static_cast<size_t>(q)] = {0.0f, 0.0f};
        }
        PartitionedFftConvolver::fftRadix2(logMag.data(), N, false);
        for (int k = 0; k < kBins; ++k) {
            outEnv[static_cast<size_t>(k)] = std::exp(std::clamp(logMag[static_cast<size_t>(k)].re, -14.0f, 14.0f));
        }
    };

    // Process each channel independently with overlap-add
    for (int ch = 0; ch < 2; ++ch) {
        std::vector<float> outCh(nShifted, 0.0f);
        std::vector<float> norm(nShifted, 0.0f);
        std::vector<PartitionedFftConvolver::Complex> bufOrig(N), bufShift(N);
        std::array<float, kBins> envOrig{}, envShift{};

        const int numFrames = static_cast<int>((nShifted - N) / H) + 1;
        for (int t = 0; t < numFrames; ++t) {
            const size_t posShift = static_cast<size_t>(t) * H;
            const double frac = (nShifted > N)
                ? (static_cast<double>(posShift) / static_cast<double>(nShifted - N))
                : 0.0;
            const size_t posOrig = std::min(
                nOrig - static_cast<size_t>(N),
                static_cast<size_t>(std::llround(frac * static_cast<double>(nOrig - N)))
            );

            for (int i = 0; i < N; ++i) {
                const float w = win[static_cast<size_t>(i)];
                bufOrig[static_cast<size_t>(i)] = {origStereo[(posOrig + static_cast<size_t>(i)) * 2 + static_cast<size_t>(ch)] * w, 0.0f};
                bufShift[static_cast<size_t>(i)] = {shiftedStereo[(posShift + static_cast<size_t>(i)) * 2 + static_cast<size_t>(ch)] * w, 0.0f};
            }
            PartitionedFftConvolver::fftRadix2(bufOrig.data(), N, false);
            PartitionedFftConvolver::fftRadix2(bufShift.data(), N, false);

            computeCepstralEnvelope(bufOrig, envOrig);
            computeCepstralEnvelope(bufShift, envShift);

            for (int k = 0; k < kBins; ++k) {
                // Warp ratio: restore original formant envelope onto the shifted harmonics
                const float gain = std::clamp(envOrig[static_cast<size_t>(k)] / std::max(envShift[static_cast<size_t>(k)], 1e-5f), 0.15f, 6.0f);
                bufShift[static_cast<size_t>(k)].re *= gain;
                bufShift[static_cast<size_t>(k)].im *= gain;
                if (k > 0 && k < N / 2) {
                    bufShift[static_cast<size_t>(N - k)].re *= gain;
                    bufShift[static_cast<size_t>(N - k)].im *= gain;
                }
            }
            PartitionedFftConvolver::fftRadix2(bufShift.data(), N, true);

            for (int i = 0; i < N; ++i) {
                const float w = win[static_cast<size_t>(i)];
                outCh[posShift + static_cast<size_t>(i)] += bufShift[static_cast<size_t>(i)].re * w;
                norm[posShift + static_cast<size_t>(i)] += w * w;
            }
        }
        for (size_t i = 0; i < nShifted; ++i) {
            if (norm[i] > 1e-5f) {
                shiftedStereo[i * 2 + static_cast<size_t>(ch)] = outCh[i] / norm[i];
            }
        }
    }
}

std::string jsonEscape(const std::string& s) {
    std::string out;
    out.reserve(s.size() + 8);
    for (char c : s) {
        if (c == '\"') out += "\\\"";
        else if (c == '\\') out += "\\\\";
        else if (c == '\n') out += "\\n";
        else if (c == '\r') out += "\\r";
        else if (c == '\t') out += "\\t";
        else out.push_back(c);
    }
    return out;
}

} // namespace

void OfflineExportEngine::evaluateManualPathSlerp(const std::vector<ExportPathPoint>& points,
                                                  float elapsedSec,
                                                  float pathDurationSec,
                                                  bool loop,
                                                  float& outAzDeg,
                                                  float& outElDeg) {
    if (points.empty()) {
        outAzDeg = 0.0f;
        outElDeg = 0.0f;
        return;
    }
    if (points.size() == 1) {
        outAzDeg = wrap360(points[0].azDeg);
        outElDeg = std::clamp(points[0].elDeg, -90.0f, 90.0f);
        return;
    }
    const float dur = std::max(0.1f, pathDurationSec);
    float rawNorm = elapsedSec / dur;
    float tNorm = 0.0f;
    if (loop) {
        tNorm = rawNorm - std::floor(rawNorm);
        if (tNorm < 0.0f) tNorm += 1.0f;
    } else {
        tNorm = std::clamp(rawNorm, 0.0f, 1.0f);
    }

    // Find bracketing keyframes
    if (tNorm <= points.front().tNorm) {
        outAzDeg = wrap360(points.front().azDeg);
        outElDeg = std::clamp(points.front().elDeg, -90.0f, 90.0f);
        return;
    }
    if (tNorm >= points.back().tNorm) {
        if (loop && points.back().tNorm < 1.0f) {
            const float span = std::max(1e-5f, (1.0f - points.back().tNorm) + points.front().tNorm);
            const float localT = (tNorm - points.back().tNorm) / span;
            Vec3 v = slerpUnit(
                sphericalToUnitVec(points.back().azDeg, points.back().elDeg),
                sphericalToUnitVec(points.front().azDeg, points.front().elDeg),
                localT
            );
            unitVecToSpherical(v, outAzDeg, outElDeg);
            return;
        }
        outAzDeg = wrap360(points.back().azDeg);
        outElDeg = std::clamp(points.back().elDeg, -90.0f, 90.0f);
        return;
    }

    size_t idx = 0;
    while (idx + 1 < points.size() && points[idx + 1].tNorm < tNorm) {
        ++idx;
    }
    const auto& p0 = points[idx];
    const auto& p1 = points[idx + 1];
    const float span = std::max(1e-5f, p1.tNorm - p0.tNorm);
    const float localT = std::clamp((tNorm - p0.tNorm) / span, 0.0f, 1.0f);
    Vec3 v = slerpUnit(
        sphericalToUnitVec(p0.azDeg, p0.elDeg),
        sphericalToUnitVec(p1.azDeg, p1.elDeg),
        localT
    );
    unitVecToSpherical(v, outAzDeg, outElDeg);
}

void OfflineExportEngine::evaluateMotionAt(const OfflineExportConfig& cfg,
                                           double tSec,
                                           float& outAzDeg,
                                           float& outElDeg,
                                           float& outDistM) {
    outDistM = std::clamp(cfg.initialDistanceM, 0.1f, 30.0f);
    const float dirSign = cfg.motionCounterClockwise ? -1.0f : 1.0f;
    const float speedDeg = std::clamp(cfg.motionSpeedDegPerSec, 0.0f, 360.0f);
    const double bobAngle = 2.0 * kPi * (static_cast<double>(std::max(1.0f, speedDeg)) / 360.0) * tSec;
    const float bob = cfg.elevationBobAmpDeg * static_cast<float>(std::sin(bobAngle));

    switch (cfg.motionPath) {
        case ExportMotionPath::Static:
            outAzDeg = wrap360(cfg.initialAzimuthDeg);
            outElDeg = std::clamp(cfg.initialElevationDeg, -90.0f, 90.0f);
            break;
        case ExportMotionPath::Orbit:
            outAzDeg = wrap360(cfg.initialAzimuthDeg + dirSign * static_cast<float>(tSec * speedDeg));
            outElDeg = std::clamp(cfg.initialElevationDeg + bob, -90.0f, 90.0f);
            break;
        case ExportMotionPath::Swing: {
            const double ph = 2.0 * kPi * (static_cast<double>(speedDeg) / 360.0) * tSec;
            outAzDeg = wrap360(cfg.initialAzimuthDeg + dirSign * 90.0f * static_cast<float>(std::sin(ph)));
            outElDeg = std::clamp(cfg.initialElevationDeg + bob, -90.0f, 90.0f);
            break;
        }
        case ExportMotionPath::Spiral: {
            outAzDeg = wrap360(cfg.initialAzimuthDeg + dirSign * static_cast<float>(tSec * speedDeg));
            const double ph = 2.0 * kPi * (static_cast<double>(speedDeg) / 720.0) * tSec;
            outElDeg = std::clamp(45.0f * static_cast<float>(std::sin(ph)) + bob * 0.5f, -90.0f, 90.0f);
            outDistM = std::clamp(cfg.initialDistanceM * (0.85f + 0.25f * static_cast<float>(std::cos(ph))), 0.35f, 30.0f);
            break;
        }
        case ExportMotionPath::Pendulum: {
            const double ph = 2.0 * kPi * (static_cast<double>(speedDeg) / 360.0) * tSec;
            outAzDeg = wrap360(cfg.initialAzimuthDeg + dirSign * 135.0f * static_cast<float>(std::sin(ph)));
            outElDeg = std::clamp(cfg.initialElevationDeg + 20.0f * static_cast<float>(std::cos(2.0 * ph)), -90.0f, 90.0f);
            break;
        }
        case ExportMotionPath::Random: {
            // Deterministic smooth Lissajous-like pseudo-random 3D trajectory
            const double w = static_cast<double>(speedDeg) * (kPi / 180.0) * tSec;
            outAzDeg = wrap360(cfg.initialAzimuthDeg + dirSign * static_cast<float>(
                180.0 * std::sin(w * 0.73) + 95.0 * std::cos(w * 1.19)));
            outElDeg = std::clamp(static_cast<float>(
                42.0 * std::sin(w * 0.91) + 22.0 * std::cos(w * 1.63)), -85.0f, 85.0f);
            break;
        }
        case ExportMotionPath::ManualDraw:
            evaluateManualPathSlerp(
                cfg.manualPathPoints,
                static_cast<float>(tSec),
                cfg.manualPathDurationSec,
                cfg.manualPathLoop,
                outAzDeg,
                outElDeg
            );
            break;
    }
}

void OfflineExportEngine::applySpeedAndPitch(const std::vector<float>& inStereo,
                                             int sampleRate,
                                             float speed,
                                             bool pitchLockedWsola,
                                             float pitchSemitones,
                                             bool formantPreserve,
                                             std::vector<float>& outStereo) {
    const size_t inFrames = inStereo.size() / 2;
    const float clampedSpeed = std::clamp(speed, 0.5f, 2.0f);
    const float clampedSemi = std::clamp(pitchSemitones, -12.0f, 12.0f);
    const float pitchRatio = std::pow(2.0f, clampedSemi / 12.0f);

    if (inFrames == 0 ||
        (std::abs(clampedSpeed - 1.0f) < 1e-4f && std::abs(clampedSemi) < 1e-3f)) {
        outStereo = inStereo;
        return;
    }

    if (!pitchLockedWsola && std::abs(clampedSemi) < 1e-3f) {
        // Classic coupled varispeed (pitch changes with speed via resampling)
        const double step = static_cast<double>(clampedSpeed);
        const size_t outFrames = std::max<size_t>(1, static_cast<size_t>(std::floor(static_cast<double>(inFrames - 1) / step)));
        outStereo.resize(outFrames * 2);
        double phase = 0.0;
        for (size_t i = 0; i < outFrames; ++i) {
            const size_t i0 = std::min(inFrames - 2, static_cast<size_t>(phase));
            const float frac = static_cast<float>(phase - static_cast<double>(i0));
            outStereo[i * 2]     = inStereo[i0 * 2]     + (inStereo[(i0 + 1) * 2]     - inStereo[i0 * 2])     * frac;
            outStereo[i * 2 + 1] = inStereo[i0 * 2 + 1] + (inStereo[(i0 + 1) * 2 + 1] - inStereo[i0 * 2 + 1]) * frac;
            phase += step;
        }
        return;
    }

    // Decoupled tempo (WSOLA) + independent pitch shift (2^(semitones/12))
    WsolaTimeStretcher wsola;
    wsola.configure(sampleRate);
    const float effectivePitch = pitchLockedWsola ? pitchRatio : (clampedSpeed * pitchRatio);
    wsola.stretchStereo(inStereo.data(), static_cast<int>(inFrames), clampedSpeed, effectivePitch, outStereo);

    if (formantPreserve && std::abs(effectivePitch - 1.0f) > 0.01f) {
        applyFormantEnvelopePreservation(inStereo, outStereo, effectivePitch);
    }
}

OfflineExportResult OfflineExportEngine::renderBuffer(const DecodedAudioBuffer& input,
                                                      const OfflineExportConfig& config,
                                                      const std::string& defaultKemarPath,
                                                      std::vector<float>& outStereoInterleaved,
                                                      const ProgressCallback& progressCb,
                                                      const std::atomic<bool>* cancelFlag,
                                                      const uint8_t* embeddedKemarBytes,
                                                      size_t embeddedKemarSize) {
    const auto tStart = std::chrono::steady_clock::now();
    OfflineExportResult res;
    res.outputSampleRate = (config.outputSampleRate > 0) ? config.outputSampleRate : kDspSampleRate;
    outStereoInterleaved.clear();

    const size_t srcFramesTotal = input.frameCount();
    res.inputFrames = srcFramesTotal;
    const int srcRate = (input.sampleRate > 0) ? input.sampleRate : kDspSampleRate;
    const int srcCh = std::max(1, input.channels);

    // Handle empty input cleanly: return valid 0-frame stereo buffer without crash
    if (srcFramesTotal == 0) {
        res.success = true;
        res.outputFrames = 0;
        if (progressCb) progressCb(1.0f);
        return res;
    }

    // 1. Apply trim range [trimStartMs, trimEndMs]
    size_t startFrame = static_cast<size_t>(std::max(0.0, (static_cast<double>(config.trimStartMs) / 1000.0) * srcRate));
    size_t endFrame = (config.trimEndMs > config.trimStartMs)
        ? static_cast<size_t>((static_cast<double>(config.trimEndMs) / 1000.0) * srcRate)
        : srcFramesTotal;
    startFrame = std::min(startFrame, srcFramesTotal);
    endFrame = std::clamp(endFrame, startFrame, srcFramesTotal);
    const size_t trimmedFrames = endFrame - startFrame;
    if (trimmedFrames == 0) {
        res.success = true;
        res.outputFrames = 0;
        if (progressCb) progressCb(1.0f);
        return res;
    }

    // 2. Convert input to stereo interleaved @ srcRate (applying Mono -> 8D upmix if mono & enabled)
    std::vector<float> stereoSrc;
    if (srcCh == 1) {
        std::vector<float> mono(trimmedFrames);
        for (size_t i = 0; i < trimmedFrames; ++i) {
            const float v = input.samples[startFrame + i];
            mono[i] = std::isfinite(v) ? v : 0.0f;
        }
        if (config.monoTo3dEnabled && !config.strictLiveParityMode && trimmedFrames >= 64) {
            MonoUpmixer upmixer;
            upmixer.configure(srcRate);
            upmixer.upmixMonoToStereo(mono, stereoSrc);
        } else {
            stereoSrc.resize(trimmedFrames * 2);
            for (size_t i = 0; i < trimmedFrames; ++i) {
                stereoSrc[i * 2] = mono[i];
                stereoSrc[i * 2 + 1] = mono[i];
            }
        }
    } else {
        stereoSrc.resize(trimmedFrames * 2);
        for (size_t i = 0; i < trimmedFrames; ++i) {
            const size_t base = (startFrame + i) * static_cast<size_t>(srcCh);
            const float l = input.samples[base];
            const float r = input.samples[base + 1];
            stereoSrc[i * 2] = std::isfinite(l) ? l : 0.0f;
            stereoSrc[i * 2 + 1] = std::isfinite(r) ? r : 0.0f;
        }
    }

    if (cancelFlag && cancelFlag->load(std::memory_order_acquire)) {
        res.cancelled = true;
        return res;
    }

    // 3. Input SRC -> 48 kHz DSP domain (exact same 64-tap Kaiser polyphase AudioResampler as live)
    std::vector<float> dspAudio;
    if (srcRate != kDspSampleRate && trimmedFrames >= static_cast<size_t>(AudioResampler::kTaps + 2)) {
        AudioResampler inSrc;
        inSrc.configure(srcRate, kDspSampleRate);
        inSrc.process(stereoSrc.data(), stereoSrc.size() / 2, dspAudio);
        // Flush trailing half-tap lookahead zeros
        std::vector<float> padZeros(static_cast<size_t>(AudioResampler::kHalfTaps + 2) * 2, 0.0f);
        std::vector<float> tailOut;
        inSrc.process(padZeros.data(), padZeros.size() / 2, tailOut);
        dspAudio.insert(dspAudio.end(), tailOut.begin(), tailOut.end());
        stereoSrc.clear();
        stereoSrc.shrink_to_fit();
    } else if (srcRate != kDspSampleRate) {
        // Tiny clip (< 66 frames) linear fallback so 1-sample edge cases never return empty
        const size_t outF = std::max<size_t>(1, static_cast<size_t>(std::llround(static_cast<double>(trimmedFrames) * kDspSampleRate / srcRate)));
        dspAudio.resize(outF * 2, 0.0f);
        for (size_t i = 0; i < outF; ++i) {
            const size_t idx = std::min(trimmedFrames - 1, (i * trimmedFrames) / outF);
            dspAudio[i * 2] = stereoSrc[idx * 2];
            dspAudio[i * 2 + 1] = stereoSrc[idx * 2 + 1];
        }
        stereoSrc.clear();
        stereoSrc.shrink_to_fit();
    } else {
        dspAudio = std::move(stereoSrc);
    }

    if (progressCb) progressCb(0.10f);

    // 4. Speed & independent Pitch shift (WSOLA + post-resample + optional formant preserve)
    if (!config.strictLiveParityMode &&
        (std::abs(config.playbackSpeed - 1.0f) > 1e-3f || std::abs(config.pitchSemitones) > 1e-3f)) {
        std::vector<float> stretched;
        applySpeedAndPitch(
            dspAudio,
            kDspSampleRate,
            config.playbackSpeed,
            config.pitchLockedWsola,
            config.pitchSemitones,
            config.formantPreserve,
            stretched
        );
        dspAudio = std::move(stretched);
    }

    // 5. Room tail padding (default 3 * RT60 seconds of silence after last source sample)
    size_t tailFrames = 0;
    if (!config.strictLiveParityMode && config.spatializerEnabled && config.roomEnabled && config.roomParams.dryWetRatio > 0.005f) {
        float tailSec = 0.0f;
        if (config.roomTailSeconds < 0.0f) {
            tailSec = 3.0f * std::clamp(config.roomParams.rt60Seconds, 0.0f, 8.0f);
        } else {
            tailSec = std::clamp(config.roomTailSeconds, 0.0f, 24.0f);
        }
        tailFrames = static_cast<size_t>(std::llround(static_cast<double>(tailSec) * kDspSampleRate));
    }
    if (tailFrames > 0) {
        dspAudio.resize(dspAudio.size() + tailFrames * 2, 0.0f);
    }

    const size_t totalDspFrames = dspAudio.size() / 2;
    if (totalDspFrames == 0) {
        res.success = true;
        res.outputFrames = 0;
        if (progressCb) progressCb(1.0f);
        return res;
    }

    // 6. Instantiate the EXACT SAME C++ DSP chain as live playback
    DspChain chain;
    auto gainNode = std::make_unique<GainNode>();
    auto eqNode = std::make_unique<EqualizerNode>();
    auto dynLoudNode = std::make_unique<DynamicLoudnessNode>();
    auto spatialNode = std::make_unique<SpatializerNode>();
    auto normNode = std::make_unique<NormalizerNode>();
    auto limiterNode = std::make_unique<Limiter>();

    auto* gainPtr = gainNode.get();
    auto* eqPtr = eqNode.get();
    auto* dynPtr = dynLoudNode.get();
    auto* spatialPtr = spatialNode.get();
    auto* normPtr = normNode.get();
    auto* limiterPtr = limiterNode.get();

    // Load HRTF database
    bool hrtfOk = false;
    if (!defaultKemarPath.empty()) {
        hrtfOk = spatialPtr->initFromFile(defaultKemarPath.c_str(), kBlockFrames, kDspSampleRate);
    }
    if (!hrtfOk && embeddedKemarBytes != nullptr && embeddedKemarSize > 0) {
        // Fallback temp-file load is avoided by loading directly if needed; callers on Android extract asset once
        (void)embeddedKemarBytes;
        (void)embeddedKemarSize;
    }
    if (!hrtfOk && config.spatializerEnabled) {
        res.errorMessage = "Failed to initialize built-in KEMAR HRTF database: " + defaultKemarPath;
        return res;
    }
    if (!config.hrtfPackPath.empty()) {
        spatialPtr->loadExternalHrtfFile(config.hrtfPackPath.c_str());
    }
    if (config.normalizeDiffuseFieldEq) {
        spatialPtr->normalizeActiveHrtfDiffuseFieldEq();
    }

    // Configure every DSP parameter identically to live playback
    gainPtr->setBalance(config.audioBalance);
    gainPtr->setEnabled(config.strictLiveParityMode || std::fabs(config.audioBalance) > 1e-4f);
    eqPtr->setEnabled(config.eqEnabled);
    for (int b = 0; b < 5; ++b) {
        eqPtr->setBandGain(b, config.eqBandGainsDb[b]);
    }
    dynPtr->setDynamicLoudnessEnabled(config.dynamicLoudnessEnabled);
    dynPtr->setDynamicEqEnabled(config.dynamicEqEnabled);
    dynPtr->setEnabled(config.dynamicLoudnessEnabled || config.dynamicEqEnabled);

    spatialPtr->setSpatializerEnabled(config.spatializerEnabled);
    spatialPtr->setStereoSpreadDeg(config.stereoSpreadDeg);
    spatialPtr->setPinnaScale(config.pinnaScale);
    spatialPtr->setEnhancedElevationEnabled(config.enhancedElevation);
    spatialPtr->setBassAnchorEnabled(config.bassAnchor);
    spatialPtr->setAudioGlazeEnabled(config.audioGlaze);
    if (!config.roomEnabled) {
        spatialPtr->setRoomMode(0);
        spatialPtr->setRoomDryWet(0.0f);
    } else {
        spatialPtr->setRoomMode(config.roomMode);
        spatialPtr->setRoomParams(config.roomParams);
    }
    spatialPtr->setHrirRepresentationMode(static_cast<HrirRepresentationMode>(config.hrirRepMode));
    spatialPtr->setHrtfInterpolationMode(static_cast<HrtfInterpolationMode>(config.hrtfInterpMode));
    spatialPtr->setNearFieldEnabled(config.nearFieldEnabled);
    spatialPtr->setPinnaNotchEnabled(config.pinnaNotchEnabled);
    spatialPtr->setElevationEqEnabled(config.elevationEqEnabled);
    spatialPtr->setFrontBackEqEnabled(config.frontBackEqEnabled);
    spatialPtr->setPhysicalDistanceRolloffEnabled(config.physicalDistanceRolloff);
    spatialPtr->setDistanceRolloffExponent(config.distanceRolloffExp);
    spatialPtr->setDopplerEnabled(config.dopplerEnabled);
    spatialPtr->setSphericalPosition(config.initialAzimuthDeg, config.initialElevationDeg, config.initialDistanceM);

    // Enable offline synchronous mode + uniformly-partitioned FFT HRTF convolution
    spatialPtr->setOfflineSyncMode(true);
    spatialPtr->setOfflineFftConvolutionEnabled(config.usePartitionedFft);

    // In offline two-pass LUFS mode, Pass 1 measures integrated LUFS directly via normNode in chain
    // (zero redundant extra meter pass!), then Pass 2 applies exact linear gain + fresh limiter.
    // When LUFS norm is disabled and no fade is requested, limiter runs in-place in Pass 1 (single-pass!).
    const bool singlePassOffline = !config.strictLiveParityMode &&
                                   !config.lufsNormalizationEnabled &&
                                   config.fadeInMs <= 0 &&
                                   config.fadeOutMs <= 0;
    normPtr->setTargetLufs(config.targetLufs);
    normPtr->setEnabled(config.strictLiveParityMode && config.lufsNormalizationEnabled);
    limiterPtr->setAudioGlazeEnabled(config.audioGlaze);
    limiterPtr->setEnabled((config.strictLiveParityMode || singlePassOffline) ? config.limiterEnabled : false);

    if (config.strictLiveParityMode || std::fabs(config.audioBalance) > 1e-4f) {
        chain.addNode(std::move(gainNode));
    }
    if (config.strictLiveParityMode || config.eqEnabled) {
        chain.addNode(std::move(eqNode));
    }
    if (config.strictLiveParityMode || config.dynamicLoudnessEnabled || config.dynamicEqEnabled) {
        chain.addNode(std::move(dynLoudNode));
    }
    chain.addNode(std::move(spatialNode));
    if (config.strictLiveParityMode || config.lufsNormalizationEnabled) {
        // Only run BS.1770-4 meter in Pass 1 when parity or LUFS normalization needs it
        chain.addNode(std::move(normNode));
    }
    if (config.strictLiveParityMode || (singlePassOffline && config.limiterEnabled)) {
        chain.addNode(std::move(limiterNode));
    }
    chain.configureAll(kDspSampleRate, 2);

    // Ensure initial HRIR/Room slot is freshly rendered and ready before block 0
    spatialPtr->waitForWorkerIdleForBench();

    // 7. Synchronous 256-frame block loop (alloc-free DSP calls + explicit hardware FTZ/DAZ guard)
    ScopedFlushDenormals flushDenormals;
    const size_t totalBlocks = (totalDspFrames + kBlockFrames - 1) / kBlockFrames;
    float pass1MaxTp = 0.0f;
    for (size_t b = 0; b < totalBlocks; ++b) {
        if (cancelFlag && (b & 31u) == 0 && cancelFlag->load(std::memory_order_acquire)) {
            res.cancelled = true;
            return res;
        }
        const size_t frameOffset = b * kBlockFrames;
        const int32_t blockLen = static_cast<int32_t>(std::min<size_t>(kBlockFrames, totalDspFrames - frameOffset));

        if (config.motionPath != ExportMotionPath::Static) {
            const double tSec = static_cast<double>(frameOffset) / static_cast<double>(kDspSampleRate);
            float az = 0.0f, el = 0.0f, dist = 1.5f;
            evaluateMotionAt(config, tSec, az, el, dist);
            spatialPtr->setSphericalPosition(az, el, dist);
        }

        chain.process(dspAudio.data() + frameOffset * 2, blockLen, 2);
        if (singlePassOffline && config.limiterEnabled) {
            // Limiter's output is clamped at -1.0 dBTP; track post-limiter peak cleanly
            const float* blk = dspAudio.data() + frameOffset * 2;
            for (int32_t i = 0; i < blockLen * 2; ++i) {
                const float a = std::fabs(blk[i]);
                if (a > pass1MaxTp) pass1MaxTp = a;
            }
        }

        if (progressCb && (b & 63u) == 0) {
            const float p = 0.10f + 0.72f * (static_cast<float>(b) / static_cast<float>(std::max<size_t>(1, totalBlocks)));
            progressCb(p);
        }
    }

    if (cancelFlag && cancelFlag->load(std::memory_order_acquire)) {
        res.cancelled = true;
        return res;
    }

    // 8. Two-pass BS.1770-4 LUFS normalization + fade + fresh-envelope True-Peak Limiter (-1.0 dBTP)
    if (singlePassOffline) {
        // Flush lookahead tail in-place if limiter ran in Pass 1 so timing stays exact
        if (config.limiterEnabled) {
            const int la = limiterPtr->getLookaheadSamples();
            if (la > 0 && totalDspFrames > static_cast<size_t>(la)) {
                std::vector<float> tailZeros(static_cast<size_t>(la) * 2, 0.0f);
                limiterPtr->process(tailZeros.data(), la, 2);
                std::memmove(dspAudio.data(), dspAudio.data() + la * 2, (totalDspFrames - static_cast<size_t>(la)) * 2 * sizeof(float));
                std::memcpy(dspAudio.data() + (totalDspFrames - static_cast<size_t>(la)) * 2, tailZeros.data(), static_cast<size_t>(la) * 2 * sizeof(float));
                for (float v : tailZeros) pass1MaxTp = std::max(pass1MaxTp, std::fabs(v));
            }
        }
        res.measuredIntegratedLufs = -70.0f;
        res.measuredTruePeakDbtp = (pass1MaxTp > 1e-6f) ? (20.0f * std::log10(pass1MaxTp)) : -120.0f;
    } else if (!config.strictLiveParityMode) {
        auto loudTel = normPtr->getLoudnessTelemetry();
        if (config.lufsNormalizationEnabled && loudTel.integratedLufs > -69.0f) {
            const float deltaDb = std::clamp(config.targetLufs - loudTel.integratedLufs, -24.0f, 24.0f);
            const float gainLin = std::pow(10.0f, deltaDb / 20.0f);
            for (float& s : dspAudio) {
                s *= gainLin;
            }
        }

        // Fade in / fade out (0 .. 5000 ms)
        const size_t fadeInFrames = std::min(
            totalDspFrames,
            static_cast<size_t>(std::llround(static_cast<double>(std::clamp(config.fadeInMs, 0, 5000)) * kDspSampleRate / 1000.0))
        );
        const size_t fadeOutFrames = std::min(
            totalDspFrames,
            static_cast<size_t>(std::llround(static_cast<double>(std::clamp(config.fadeOutMs, 0, 5000)) * kDspSampleRate / 1000.0))
        );
        for (size_t i = 0; i < fadeInFrames; ++i) {
            const float g = static_cast<float>(i) / static_cast<float>(std::max<size_t>(1, fadeInFrames));
            dspAudio[i * 2] *= g;
            dspAudio[i * 2 + 1] *= g;
        }
        for (size_t i = 0; i < fadeOutFrames; ++i) {
            const size_t idx = totalDspFrames - 1 - i;
            const float g = static_cast<float>(i) / static_cast<float>(std::max<size_t>(1, fadeOutFrames));
            dspAudio[idx * 2] *= g;
            dspAudio[idx * 2 + 1] *= g;
        }

        // Final fresh-state True-Peak Guard Limiter (-1.0 dBTP ceiling, envelope reset at t=0)
        if (config.limiterEnabled) {
            Limiter finalLimiter;
            finalLimiter.configure(kDspSampleRate, 2);
            finalLimiter.setAudioGlazeEnabled(config.audioGlaze);
            finalLimiter.reset();
            const int lookahead = finalLimiter.getLookaheadSamples();
            for (size_t off = 0; off < totalDspFrames; off += kBlockFrames) {
                const int32_t n = static_cast<int32_t>(std::min<size_t>(kBlockFrames, totalDspFrames - off));
                finalLimiter.process(dspAudio.data() + off * 2, n, 2);
            }
            if (lookahead > 0 && totalDspFrames > static_cast<size_t>(lookahead)) {
                std::vector<float> tailZeros(static_cast<size_t>(lookahead) * 2, 0.0f);
                finalLimiter.process(tailZeros.data(), lookahead, 2);
                std::memmove(dspAudio.data(), dspAudio.data() + lookahead * 2, (totalDspFrames - static_cast<size_t>(lookahead)) * 2 * sizeof(float));
                std::memcpy(dspAudio.data() + (totalDspFrames - static_cast<size_t>(lookahead)) * 2, tailZeros.data(), static_cast<size_t>(lookahead) * 2 * sizeof(float));
            }
        }

        // Measure final post-limiter LUFS & 4x True Peak (single pass via NormalizerNode)
        NormalizerNode postMeter;
        postMeter.configure(kDspSampleRate, 2);
        postMeter.setEnabled(false);
        for (size_t off = 0; off < totalDspFrames; off += kBlockFrames) {
            const int32_t n = static_cast<int32_t>(std::min<size_t>(kBlockFrames, totalDspFrames - off));
            postMeter.process(dspAudio.data() + off * 2, n, 2);
        }
        auto postTel = postMeter.getLoudnessTelemetry();
        res.measuredIntegratedLufs = postTel.integratedLufs;
        res.measuredTruePeakDbtp = postTel.truePeakDbtp;
    } else {
        auto tel = normPtr->getLoudnessTelemetry();
        res.measuredIntegratedLufs = tel.integratedLufs;
        res.measuredTruePeakDbtp = tel.truePeakDbtp;
    }

    if (progressCb) progressCb(0.92f);

    // 9. Output SRC (48 kHz -> 44.1 / 48 / 96 kHz)
    if (res.outputSampleRate != kDspSampleRate && totalDspFrames >= static_cast<size_t>(AudioResampler::kTaps + 2)) {
        AudioResampler outSrc;
        outSrc.configure(kDspSampleRate, res.outputSampleRate);
        outSrc.process(dspAudio.data(), totalDspFrames, outStereoInterleaved);
        std::vector<float> padZeros(static_cast<size_t>(AudioResampler::kHalfTaps + 2) * 2, 0.0f);
        std::vector<float> tailOut;
        outSrc.process(padZeros.data(), padZeros.size() / 2, tailOut);
        outStereoInterleaved.insert(outStereoInterleaved.end(), tailOut.begin(), tailOut.end());
        dspAudio.clear();
        dspAudio.shrink_to_fit();
    } else if (res.outputSampleRate != kDspSampleRate) {
        const size_t outF = std::max<size_t>(1, static_cast<size_t>(std::llround(static_cast<double>(totalDspFrames) * res.outputSampleRate / kDspSampleRate)));
        outStereoInterleaved.resize(outF * 2, 0.0f);
        for (size_t i = 0; i < outF; ++i) {
            const size_t idx = std::min(totalDspFrames - 1, (i * totalDspFrames) / outF);
            outStereoInterleaved[i * 2] = dspAudio[idx * 2];
            outStereoInterleaved[i * 2 + 1] = dspAudio[idx * 2 + 1];
        }
        dspAudio.clear();
        dspAudio.shrink_to_fit();
    } else {
        outStereoInterleaved = std::move(dspAudio);
    }

    res.outputFrames = outStereoInterleaved.size() / 2;
    res.success = true;
    const auto tEnd = std::chrono::steady_clock::now();
    res.renderElapsedMs = std::chrono::duration<double, std::milli>(tEnd - tStart).count();
    if (progressCb) progressCb(1.0f);
    return res;
}

OfflineExportResult OfflineExportEngine::renderToFile(const DecodedAudioBuffer& input,
                                                      const OfflineExportConfig& config,
                                                      const std::string& defaultKemarPath,
                                                      const std::string& outputPath,
                                                      const ProgressCallback& progressCb,
                                                      const std::atomic<bool>* cancelFlag,
                                                      const uint8_t* embeddedKemarBytes,
                                                      size_t embeddedKemarSize) {
    std::vector<float> rendered;
    OfflineExportResult res = renderBuffer(
        input, config, defaultKemarPath, rendered, progressCb, cancelFlag, embeddedKemarBytes, embeddedKemarSize
    );
    if (!res.success) return res;

    bool writeOk = false;
    if (config.outputFormat == ExportAudioFormat::Flac16 || config.outputFormat == ExportAudioFormat::Flac24) {
        const int bps = (config.outputFormat == ExportAudioFormat::Flac24) ? 24 : 16;
        writeOk = AudioFileIO::writeFlacFile(
            outputPath, rendered.data(), res.outputFrames, res.outputSampleRate, 2, bps, config.metadata
        );
    } else {
        ExportAudioFormat wavFmt = config.outputFormat;
        if (wavFmt != ExportAudioFormat::Wav16 && wavFmt != ExportAudioFormat::Wav24 && wavFmt != ExportAudioFormat::Wav32Float) {
            wavFmt = ExportAudioFormat::Wav16;
        }
        writeOk = AudioFileIO::writeWavFile(
            outputPath, rendered.data(), res.outputFrames, res.outputSampleRate, 2, wavFmt, config.metadata
        );
    }

    if (!writeOk) {
        res.success = false;
        res.errorMessage = "Failed to write output file: " + outputPath;
        return res;
    }

    res.outputPath = outputPath;
    res.sidecarJsonPath = outputPath + ".json";
    const std::string json = buildSidecarJson(config, res, input.sampleRate, input.channels);
    AudioFileIO::writeTextFile(res.sidecarJsonPath, json);
    return res;
}

std::string OfflineExportEngine::buildSidecarJson(const OfflineExportConfig& cfg,
                                                  const OfflineExportResult& res,
                                                  int sourceSampleRate,
                                                  int sourceChannels) {
    std::ostringstream os;
    os << std::fixed << std::setprecision(4);
    os << "{\n";
    os << "  \"SOFTWARE\": \"" << jsonEscape(cfg.metadata.software) << "\",\n";
    os << "  \"COMMENT\": \"" << jsonEscape(cfg.metadata.comment) << "\",\n";
    os << "  \"DESCRIPTION\": \"" << jsonEscape(cfg.metadata.description) << "\",\n";
    os << "  \"ENCODER\": \"" << jsonEscape(cfg.metadata.encoder) << "\",\n";
    os << "  \"author\": \"" << jsonEscape(cfg.metadata.author) << "\",\n";
    os << "  \"version\": \"" << jsonEscape(cfg.metadata.version) << "\",\n";
    os << "  \"presetId\": \"" << jsonEscape(cfg.presetId) << "\",\n";
    os << "  \"presetName\": \"" << jsonEscape(cfg.presetName) << "\",\n";
    os << "  \"hrtfPackName\": \"" << jsonEscape(cfg.hrtfPackName) << "\",\n";
    os << "  \"hrtfPackCrc32\": \"0x" << std::hex << cfg.hrtfPackCrc << std::dec << "\",\n";
    os << "  \"sourceSampleRate\": " << sourceSampleRate << ",\n";
    os << "  \"sourceChannels\": " << sourceChannels << ",\n";
    os << "  \"outputSampleRate\": " << res.outputSampleRate << ",\n";
    os << "  \"outputFrames\": " << res.outputFrames << ",\n";
    os << "  \"measuredIntegratedLufs\": " << res.measuredIntegratedLufs << ",\n";
    os << "  \"measuredTruePeakDbtp\": " << res.measuredTruePeakDbtp << ",\n";
    os << "  \"parameters\": {\n";
    os << "    \"spatializerEnabled\": " << (cfg.spatializerEnabled ? "true" : "false") << ",\n";
    os << "    \"roomEnabled\": " << (cfg.roomEnabled ? "true" : "false") << ",\n";
    os << "    \"rt60Seconds\": " << cfg.roomParams.rt60Seconds << ",\n";
    os << "    \"roomSizeMeters\": " << cfg.roomParams.roomSizeMeters << ",\n";
    os << "    \"mixTimeMs\": " << cfg.roomParams.mixTimeMs << ",\n";
    os << "    \"dryWetRatio\": " << cfg.roomParams.dryWetRatio << ",\n";
    os << "    \"airAbsorption\": " << cfg.roomParams.hfAirAbsorption << ",\n";
    os << "    \"stereoSpreadDeg\": " << cfg.stereoSpreadDeg << ",\n";
    os << "    \"pinnaScale\": " << cfg.pinnaScale << ",\n";
    os << "    \"bassAnchor\": " << (cfg.bassAnchor ? "true" : "false") << ",\n";
    os << "    \"monoTo3dEnabled\": " << (cfg.monoTo3dEnabled ? "true" : "false") << ",\n";
    os << "    \"lufsNormalizationEnabled\": " << (cfg.lufsNormalizationEnabled ? "true" : "false") << ",\n";
    os << "    \"targetLufs\": " << cfg.targetLufs << ",\n";
    os << "    \"limiterEnabled\": " << (cfg.limiterEnabled ? "true" : "false") << ",\n";
    os << "    \"playbackSpeed\": " << cfg.playbackSpeed << ",\n";
    os << "    \"pitchLockedWsola\": " << (cfg.pitchLockedWsola ? "true" : "false") << ",\n";
    os << "    \"pitchSemitones\": " << cfg.pitchSemitones << ",\n";
    os << "    \"formantPreserve\": " << (cfg.formantPreserve ? "true" : "false") << ",\n";
    os << "    \"motionPath\": " << static_cast<int>(cfg.motionPath) << ",\n";
    os << "    \"motionSpeedDegPerSec\": " << cfg.motionSpeedDegPerSec << ",\n";
    os << "    \"bitrateKbps\": " << cfg.bitrateKbps << ",\n";
    os << "    \"fadeInMs\": " << cfg.fadeInMs << ",\n";
    os << "    \"fadeOutMs\": " << cfg.fadeOutMs << ",\n";
    os << "    \"roomTailSeconds\": " << cfg.roomTailSeconds << "\n";
    os << "  }\n";
    os << "}\n";
    return os.str();
}

uint32_t OfflineExportEngine::computeFileCrc32(const std::string& path) {
    if (path.empty()) return 0;
    std::ifstream f(path, std::ios::binary);
    if (!f.is_open()) return 0;
    uint32_t crc = 0xFFFFFFFFu;
    uint8_t buf[4096];
    while (f) {
        f.read(reinterpret_cast<char*>(buf), sizeof(buf));
        const std::streamsize n = f.gcount();
        for (std::streamsize i = 0; i < n; ++i) {
            crc ^= buf[i];
            for (int b = 0; b < 8; ++b) {
                crc = (crc & 1u) ? ((crc >> 1) ^ 0xEDB88320u) : (crc >> 1);
            }
        }
    }
    return crc ^ 0xFFFFFFFFu;
}

} // namespace arbiter
