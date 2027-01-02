# Changelog

All notable changes to **ArbitalStar** are documented in this file.
The format follows [Keep a Changelog](https://keepachangelog.com/en/1.1.0/).

---

## [Unreleased] — 25 Engineering Hardenings

### Added
- **CI & Reproducibility:** GitHub Actions workflow (`.github/workflows/ci.yml`) running host C++20 CTests (Release + `-Wall -Wextra -Wconversion -Werror`, ASan/UBSan, TSan, RTSan/alloc audit), pinned determinism hash check (`0xb8ae2f2159019f1d`), `cppcheck` + `clang-format`, CycloneDX 1.5 SBOM + `kemar_full.bin` SHA-256 verification (`scripts/generate_sbom.py`), Android Debug/UnitTest builds, and `apksigner` non-debug release verification (`scripts/verify_release_apk.sh`).
- **Containerized Toolchain:** Root `Dockerfile` and `.devcontainer/devcontainer.json` pinning JDK 17, Android NDK `28.2.13676358`, CMake `3.22.1`, and host C++20 toolchains.
- **Gradle Supply Chain:** Pinned `ndkVersion = "28.2.13676358"`, enabled Gradle dependency locking (`app/gradle.lockfile`), and added SHA-256 `gradle/verification-metadata.xml`.
- **Real-Time Audio Safety:** Shared hardware FTZ/DAZ guard (`dsp/DenormalGuard.h`), RTSan annotation header (`dsp/RtSafety.h`), lock-free `RingIndex = uint32_t` with `static_assert(is_always_lock_free)` across all 4 Android ABIs, `test_rt_callback_audit`, `test_denormals`, and `docs/DEVICE_UNDERRUN_MATRIX.md`.
- **Testing & Fuzzing Depth:** `test_ring_buffer_property` (50k randomized oracle ops + explicit `UINT32_MAX` wraparound + concurrent SPSC stress), `test_determinism_hash` (`0xb8ae2f2159019f1d` hard pin), `test_fft_convolver_fuzz` (18 tap lengths + 14 non-pow2 boundary frame counts), `test_fuzz_corpus` (1,700+ adversarial HRTF/WAV/NaN inputs), and libFuzzer harnesses under `dsp_tests/fuzz/`.
- **Governance & Docs:** `SECURITY.md`, `AGENTS.md`, `.github/CODEOWNERS`, `.clang-format`, `.githooks/pre-commit`, `.pre-commit-config.yaml`, `docs/adr/0001-dsp-thresholds.md`, and clarified Oboe/dependency policy in `THIRD_PARTY_LICENSES.md`.

---

## [1.7.1-export] — 2027-01-01 (`versionCode = 29`)

### Fixed
- **Offline Export 6% Stall & OOM Crashes:** Moved Android offline decoding into C++ NDK `AMediaExtractor`/`AMediaCodec` (`nativeRenderFromFd`, `0` bytes JVM heap for PCM), added post-EOS drain timeout guards, 16/24/32-bit/float & multichannel decoding, instant cancellation checks, and smooth real-time phase progress.
- **Streaming M4A Encode & 96 kHz AAC:** Replaced `wav16File.readBytes()` with 16 KB chunked AAC streaming and clamped M4A output to Android's 48 kHz AAC limit with an on-screen explanation.
- **Scoped Storage Play & Share:** Returned real `MediaStore` `content://` URIs (`audio/x-wav` + `Downloads` fallback) eliminating `FileUriExposedException`.
- **Live `8D Orbit` Snapshot:** `ExportRenderConfig.fromLiveSnapshot` now preserves the active preset's motion (`Orbit`, speed, height sway).

### Improved
- Upgraded Quick Export in Track Details with live progress bar, phase label, Cancel, inline Play & Share buttons, and Retry.
- Added collapsible **How 8D Export Works** guide card, **Reset** to live button, per-section & per-format plain-English descriptions, readable 2D axis labels, and one-tap **Figure-8** starter path in Manual Path Editor.

---

## [1.7.0-export] — 2026-12-30 (`versionCode = 28`, Wave Q8)

### Added
- **Offline 8D Audio Export Engine:** Shared C++20 DSP driver (`host/export/spatial_export_cli.cpp` + `OfflineExportService.kt`) with uniformly partitioned overlap-save FFT HRTF convolution (`1.65 s` desktop / `4.04 s` POCO X7 Pro for a 3-min 48 kHz stereo track; `max |Δ| ≤ 5.4×10⁻⁷` vs live FIR).
- **Mono → 8D Allpass Upmix:** STFT HPSS percussive/harmonic split + 6 magnitude-flat Schroeder allpass chains + `<90 Hz` LR4 bass anchor (`0.096 dB` ripple, `12.62 dB` harmonic ILD, `0.006 dB` mono-sum accuracy).
- **5 Sound Space Presets + ✦ Hybrid Blend:** `Reference`, `Studio` *(first-launch default)*, `Club`, `Hall`, `8D Orbit`, and 0–100% continuous Hybrid Blend with custom preset saving.
- **2D Manual Path Editor & Independent Speed/Pitch:** Spherical SLERP trajectory drawing, keyframe resampling (`50/100/250 ms`), Loop/One-shot, 5 s live preview, and decoupled WSOLA tempo + semitone pitch shift with cepstral formant preservation.
- **Plain-Language Switch Registry (`SwitchLabelRegistry.kt`):** 3-tier labels across every live and export switch.
- **Formats & Attribution:** Native WAV (16/24/32f) and zero-dep RFC 9639 FLAC (16/24), M4A (AAC) with selectable bitrates & live MB size estimate, `AUTHORS.md`, copyright headers, and embedded `SOFTWARE`/`COMMENT`/`ENCODER` metadata + `.json` sidecars.

---

## [1.6.1-q7] — 2026-12-30 (`versionCode = 27`, Wave Q7)

### Added
- **Full Acoustic Room Engine:** 6-wall 1st-order image-source early reflections (3-band wall absorption + optional worker HRIR) + 16-line orthogonal Hadamard FWHT FDN late reverberator with Jot damping, distance-coupled dry/wet, ISO 9613-1 HF air absorption, 6 room presets, and 5 wall materials.
- **6 Opt-In HRTF Upgrades:** Min-phase HRIR + separate ITD, magnitude+ITD barycentric interpolation (`0.286 dB` comb ripple), near-field HRTF (`< 1 m`), objective HRTF pack audit + inverse DF-EQ normalizer, elevation pinna notch, and elevation/front-back micro-tilt EQs.
- **Motion, Tracking & Dynamics:** Configurable `1/r^α` rolloff, Doppler shift, magnetometer yaw drift correction, sensor-age prediction horizon, 4× true-peak lookahead limiter (`-1.0 dBTP`), ITU-R BS.1770-4 LUFS/LRA meter & normalizer, ISO 226 dynamic loudness + 1-band Dynamic EQ, formant-preserving WSOLA varispeed, sample-accurate `0..200 ms` gapless crossfader, and ITD-aligned `24/120 ms` HRTF pack crossfades.

---

## [1.5.6-qp] — Wave Q0–Q6 (Near-Zero-Jitter Quality Pass)

### Added
- Off-thread `HrirRenderWorker` + wait-free 3-slot atomic triple buffer (`0` audio-thread HRIR refreshes).
- Time-aligned Spherical Delaunay barycentric HRIR interpolation, 64-tap Kaiser producer SRC, native-rate Oboe output (`SRC = None`), 200 Hz quaternion head tracking with Oboe latency prediction, ARM NEON FMA FIR, and LR4 `<100 Hz` Bass Anchor.

---

## [1.0.0 – 1.5.5] — Core Player, Dual Themes & Extensions Store

### Added
- Native C++20 binaural HRTF player (built-in MIT KEMAR), optional `arbital-extensions` store (KU100, FABIAN, B&K HATS, HUTUBS, SONICOM), Blind 5-Head Wizard, 5-band RBJ EQ + 36 AutoEQ profiles, Room library + synced LRCLIB lyrics, Glass-Clay & OLED Liquid Glass themes, and split `github` / `fdroid` flavors.
