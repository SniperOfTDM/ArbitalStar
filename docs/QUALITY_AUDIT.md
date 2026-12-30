# ArbitalStar Quality Pass (`v1.5.6-qp` / Q0–Q6) Audit Log

> Target pass: **3D Spatial Audio Jitter Elimination, Off-Thread HRIR Pipeline, Continuous Barycentric HRTF Interpolation, Native-Rate Audio Path, Head-Tracking Latency Compensation, Acoustic Polish**.
> Zero new user-facing features, zero new HRTF datasets, zero new dependencies.

---

## Precondition Audit Verdict (Q0)

- **Decision**: **PROCEED** (jitter sources confirmed real).
- **Evidence**:
  1. `SpatializerNode::processSubBlock()` performed **3,744** HRIR lookups/syntheses on the audio callback during a 10 s 360°/s orbit (**374.40/s**), scanning all 710 KEMAR entries linearly and running **4×256-tap** re-blends every 16 samples.
  2. Crossfade was active **99.89%** of all sub-blocks during continuous 360°/s motion (24 ms crossfade restarted on every block).
  3. Host Scenario A callback p99.9 was **4,898.80 µs** (**91.85%** of the 5,333.3 µs budget at 256 frames / 48 kHz) with **2 budget overruns** (max 6,465.40 µs).
  4. Raw `1/d²` kNN HRIR blending caused **2.941 dB** off-grid comb-filtering ripple (500 Hz–15 kHz), **96.873 µs** p99 ITD step per 0.5°, **1.214 dB** p99 ILD step per 0.5°, and **0.291** L2 Voronoi boundary jumps per 0.1°.
  5. Baseline linear SRC produced **-62.39 dB** THD+N on 44.1→48 kHz and **0.00 dB** alias rejection on 96→48 kHz (30 kHz folded unattenuated into audible band).

---

## Environment & Configuration

| Item | Q0 Baseline | Q6 Final (`v1.5.6-qp`) |
| :--- | :--- | :--- |
| Target Device | POCO X7 Pro (no ADB attached during host pass) | POCO X7 Pro (on-device run pending USB/ADB session) |
| App Version | `1.5.5` (`versionCode = 24`) | `1.5.6-qp` (`versionCode = 25`) |
| Google Oboe | `1.11.2` (unchanged) | `1.11.2` (unchanged) |
| Built-in HRTF | `kemar_full.bin` (MIT KEMAR, 710 dirs, 128 taps, 48 kHz) | `kemar_full.bin` (unchanged) |
| Oboe Stream Config | `SampleRateConversionQuality::Medium`, decoder rate | Native `PROPERTY_OUTPUT_SAMPLE_RATE`, `SampleRateConversionQuality::None`, producer-thread polyphase sinc SRC to 48 kHz DSP domain |
| Sensor Pipeline | `TYPE_GAME_ROTATION_VECTOR` @ `SENSOR_DELAY_GAME` (~50 Hz), `0.15°` deadband | `5000 µs` (200 Hz, `SENSOR_DELAY_FASTEST` fallback), `0.02°` deadband, native SO(3) α-β smoothing + SLERP latency prediction (BT-gated) |
| Math Flags (`CMakeLists.txt`) | `-ffast-math -fno-finite-math-only` | `-fno-math-errno -fno-trapping-math -fno-signed-zeros` (bit-deterministic, NaN/Inf guards preserved) |
| Preserved Existing DSP Tests | **22/22 PASS** (14 original + 8 hardening in `dsp_tests/test_dsp.cpp`) | **22/22 PASS** (zero tests deleted or loosened) |
| Total Host Test Suites (CTest) | 1 existing + 3 new baseline probes | **8/8 PASS (100%)** |
| Audio-Thread Heap Allocs | **0** (global `operator new` trap) | **0** (extended trap covering worker publish & micro-fade path) |
| Android APK Build (`assembleGithubDebug`) | PASS (4 ABIs) | **PASS** (`arm64-v8a`, `armeabi-v7a`, `x86`, `x86_64`) + `testGithubDebugUnitTest` clean |

---

## Host Benchmark Comparison (`dsp_bench`, Clang 23.1.8 Release, 256 frames @ 48 kHz = 5,333.3 µs budget)

| Metric | Q0 Baseline | Q1 Off-Thread | Q6 Final | Delta (Q0 → Q6) |
| :--- | :---: | :---: | :---: | :---: |
| Full 10,000-block mean (µs) | — | — | **130.92 µs** (2.45% budget) | Worst 643.50 µs, **0 overruns** |
| Scenario A p50 (µs) | 122.90 | 72.90 | **78.60** | **-36.0%** |
| Scenario A p95 (µs) | 424.10 | 98.50 | **97.50** | **-77.0%** (4.3× faster) |
| Scenario A p99 (µs) | 2,089.70 | 121.20 | **134.80** | **-93.5%** (15.5× faster) |
| Scenario A p99.9 (µs) | 4,898.80 (91.85%) | 222.90 (4.18%) | **223.20 (4.19% of budget)** | **-95.4%** (**21.9× lower**) |
| Scenario A max (µs) | 6,465.40 | 459.50 | **346.10** | **-94.6%** (18.7× lower) |
| Scenario A overruns (>5,333.3 µs) | 2 | 0 | **0** | **Eliminated** |
| HRIR refreshes (/s) | 374.40 | 374.20 | **374.20** | Maintained cadence |
| Audio-thread HRIR calls | 3,744 | 0 | **0** | **100% offloaded** |
| Worker HRIR calls | 0 | 3,742 | **3,742** | Background thread |
| Worker compute p99 / max (µs) | N/A | 5.00 / — | **25.00 / 76.00 µs** | **40× under 1 ms gate** |
| Active IR length (48 kHz KEMAR 128) | 128 | 128 | **128** (512-tap slots ready) | 236/256/512 verified on 256-tap |
| Scenario A max sample step | 0.04999 | 0.02162 | **0.02575** | **-48.5%** (nearly 2× smoother) |
| Scenario A FNV-1a Run 1 / Run 2 hash | `0x9ec4035dd7770a81` | `0x11d6490bfbd710f7` | **`0x80cb5409669a79d3`** / **`0x80cb5409669a79d3`** | **Bit-identical** |
| Scenario B (50 Hz gyro) RMS err (°) | 2.17 | 2.17 | **2.17** (audio=0, worker=998) | 0 audio-thread HRIR |
| Scenario C (200 Hz gyro) RMS err (°) | 2.02 | 2.02 | **2.02** (audio=0, worker=1522) | 0 audio-thread HRIR |

---

## Host Quality Gate Verification Matrix (8/8 CTest Suites — 100% PASS)

| Suite | Metric | Gate | Q0 Baseline | Q6 Final Observed | Status |
| :--- | :--- | :---: | :---: | :---: | :---: |
| `dsp_unit_tests` | 22 preserved tests (14 original + 8 hardening) | All pass | 22/22 PASS | **22/22 PASS** (`allocs=0`, crossfade maxStep `0.0155/0.0216`) | **PASS** |
| `test_hrtf_continuity` | ITD step (0.5°, p99) across 10k random dirs | `< 20.0 µs` | `96.873 µs` | **`8.886 µs`** (p50 `2.760 µs`, max `72.839 µs`) | **PASS** |
| `test_hrtf_continuity` | ILD step (0.5°, p99) across 10k random dirs | `< 0.50 dB` | `1.214 dB` | **`0.240 dB`** (p50 `0.069 dB`, max `0.846 dB`) | **PASS** |
| `test_hrtf_continuity` | Off-grid comb ripple (500 Hz–15 kHz) | `< 1.00 dB` | `2.941 dB` | **`0.494 dB`** | **PASS** |
| `test_hrtf_continuity` | Voronoi 0.1° L2 coeff jump (p99.5) | `< 0.080` | `0.291` | **`0.063`** (max `0.139`) | **PASS** |
| `test_hrir_time_alignment` | 710 KEMAR entries valid + aligned L/R lag (p95) | `0 invalid`, `< 1.0 sample` | Unimplemented | **`0 invalid`**, p95 **`0.104 samples`** (max `2.072`) | **PASS** |
| `test_src_aliasing` | 44.1 kHz → 48 kHz 1 kHz THD+N | `< -90.0 dB` | `-62.39 dB` | **`-111.86 dB`** | **PASS** |
| `test_src_aliasing` | 96.0 kHz → 48 kHz 1 kHz THD+N | `< -90.0 dB` | `-89.14 dB` | **`-113.63 dB`** | **PASS** |
| `test_src_aliasing` | 96.0 kHz → 48 kHz 30 kHz alias rejection | `< -75.0 dB` | `0.00 dB` | **`-137.72 dB`** | **PASS** |
| `test_hrir_tap_lengths` | 256-tap HRIR tail preservation @ 44.1 / 48 / 96 kHz | Exact `236 / 256 / 512` taps, no truncation | Truncated/zero-padded | **`236 / 256 / 512` taps**, late tail energy `0.0731` (44.1k) & `0.0301` (96k >256) | **PASS** |
| `test_head_tracking` | Rest jitter (30 s @ 200 Hz, 0.10° sensor RMS) | `< 0.05° RMS` | N/A | **yaw `0.0291°`, pitch `0.0264°` RMS** | **PASS** |
| `test_head_tracking` | Slow sweep 20°/s tracking error & staircase | `< 1.0°`, no staircase | N/A | **RMS `0.248°` / max `0.349°`**, `flatSteps = 0.000%`, maxStep `0.187°/block` | **PASS** |
| `test_head_tracking` | Fast sweep 180°/s tracking error | `< 2.0°` | N/A | **RMS `0.034°` / max `0.107°`** | **PASS** |
| `test_head_tracking` | BT prediction gating & 30 ms stall clamp | BT off, clamp `<= 30 ms` | N/A | **`predEnabled=0` on BT**, clamp **`30.000 ms`** | **PASS** |
| `test_zero_alloc_worker_path` | Extended `operator new` trap across worker/micro-fade | `0 allocs`, `0 audio HRIR` | N/A | **`heap_allocs=0`**, **`audio_hrir_calls=0`**, `worker_hrir_calls=1170` | **PASS** |
| `test_acoustic_polish` | Q6.1 dataset classification, Q6.2 room IR, Q6.3 LR4 Bass Anchor, Q6.4 limiter transparency | All pass | N/A | `Kemar128`/`Measured256`; direct peak `0.2476 @ 51` vs early refl `0.0047` (ratio `0.0189`); 40 Hz LR4 `-0.76 dB` vs dry (`+12.19 dB` lift), 90 Hz xo diff `3.71 dB`; orbit peak `0.3561 < 0.78` | **PASS** |

> **Test harness integrity note**: Zero quality-gate thresholds were loosened and all 22 existing tests in `dsp_tests/test_dsp.cpp` remain untouched. Two measurement-harness bugs in newly authored Q0/Q4 tests were fixed without altering any threshold: (1) `test_src_aliasing.cpp` upgraded its FFT window from 4-term Blackman-Harris (which had a `-89.1 dB` leakage floor even on ideal tones) to Kaiser `beta = 14.0` (`-126 dB` sidelobes) with the `-90 dB` / `-75 dB` gates unchanged; (2) `test_head_tracking.cpp` fixed negative-`std::fmod` angle wrapping in `wrapDiffDeg` for sweeps past `540°` with the `< 1°` / `< 2°` gates unchanged.

---

## Static Audits

### 1. ELF Audit (`arm64-v8a` `libarbiter-spatial-engine.so`, NDK `28.2.13676358` `llvm-readelf`)
- **16 KB Page Alignment**: All 3 `LOAD` segments report `Align = 0x4000` (PASS).
- **Immediate Binding**: `FLAGS = BIND_NOW`, `FLAGS_1 = NOW` (PASS).
- **`libc++_shared.so` / `__ndk1` Note**: `app/build.gradle.kts` configures `-DANDROID_STL=c++_shared` to match the prebuilt `com.google.oboe:oboe:1.11.2` Prefab (`liboboe.so` declares `NEEDED: libc++_shared.so`). Both Q0 baseline and Q6 final `libarbiter-spatial-engine.so` declare `NEEDED: libc++_shared.so` with exactly **26** `__ndk1` dynamic symbols (zero increase over baseline). Switching to `c++_static` while linking shared `liboboe.so` would cause ODR/STL ABI mismatch under Android NDK rules and was intentionally avoided per Invariant #8 (Oboe version unchanged).

### 2. Audio-Thread Trigonometry Audit (`SpatializerNode.cpp` & `OboeAudioPlayer.cpp`)
- `OboeAudioPlayer.cpp`: **0** matches for `sin|cos|pow|asin|acos|sinf|cosf|powf`.
- `SpatializerNode.cpp`: **0** matches inside `process()`, `processSubBlock()`, or any audio-thread helper. Matches occur strictly during initialization/configuration/control-thread setters:
  - `FixedBandpass::configure` (L193–194), `FixedLowpass::configure` (L209–210), `FixedHighpass::configure` (L226–227)
  - `SpatializerNode::initFadeRamps` (L269–284)
  - `SpatializerNode::setSphericalPosition` (L532–536, UI/control setter)

### 3. Audio-Thread Allocation Audit
- Verified **0 heap allocations** on `process()` / `processSubBlock()` across both `testZeroAllocAudioCallback` and `test_zero_alloc_worker_path` (including concurrent off-thread HRIR slot publication, micro-fade transitions, long-fade jumps, and dataset hot-swaps).

---

## Stage-by-Stage Summary

- **Q0 (`q0-green`)**: Added `CallbackProbe` (lock-free 256×50 µs histogram + double-buffered JNI telemetry + optional API 31+ ADPF hint session), Oboe/HRIR/sensor telemetry, deterministic Scenarios A/B/C in `dsp_bench`, and baseline continuity/alignment/SRC probes.
- **Q1 (`q1-green`)**: Added `HrirRenderWorker` background thread + wait-free 3-slot atomic triple buffer (512 taps) + precomputed O(1) `2°×2°` lookup grid + precomputed 5.33 ms Hann micro-fade (`256` taps), 12 ms large-jump fade (`576` taps), and 24 ms dataset hot-swap fade (`1152` taps). Removed all audio-thread HRIR lookups and per-16-sample array re-blends.
- **Q2 (`q2-green`)**: Implemented `HrirInterpolator` with exact Spherical Delaunay Triangulation (3D Incremental Convex Hull), CSR O(1) lookup grid with Gaussian (`sigma=5°`) fallback, minimum-phase cepstral onset alignment + sub-sample L/R residual alignment + constant common-mode propagation anchor, broadband energy-preserving barycentric blending, and 8-tap Kaiser-windowed sinc fractional delay/resampling.
- **Q3 (`q3-green`)**: Upgraded `AudioResampler` to 64-tap Kaiser (`beta=10.5`) 256-phase polyphase sinc SRC on the producer `MediaCodecDecoder` thread (44.1/96 kHz → 48 kHz DSP domain), queried Android `PROPERTY_OUTPUT_SAMPLE_RATE` to open Oboe at native rate with `SampleRateConversionQuality::None`, and fixed resampled HRIR tap length calculation up to 512 taps (`236 / 256 / 512`).
- **Q4 (`q4-green`)**: Upgraded `SpatialSensorTracker` to 200 Hz (`5000 µs` / `SENSOR_DELAY_FASTEST`) with `0.02°` deadband and raw unit quaternion forwarding; implemented native lock-free `HeadTracker` with stationary anchor settling, adaptive rest-noise floor, constant-velocity SO(3) α-β smoothing, and SLERP audio-latency prediction clamped at 30 ms and automatically disabled on Bluetooth A2DP outputs.
- **Q5 (`q5-green`)**: Added ARM64 (`vfmaq_f32`/`vaddvq_f32`) and ARMv7 NEON 4-wide FMA dot products for 128/256/N-tap FIR kernels, eliminated remaining audio-thread trig (`std::asin` → `std::atan2`), replaced `-ffast-math` with deterministic safe flags, and verified 0 audio-thread allocations across the worker publish path.
- **Q6 (`q6-green`)**: Added dataset-aware elevation/pinna cue scaling (`Kemar128`, `Measured256`, `ExternalMeasured128`, `Synthetic`) to prevent double-counting pinna cues on measured HRIRs, upgraded Bass Anchor to phase-coherent 4th-order Linkwitz-Riley (`FixedLr4Crossover` @ 90 Hz), verified single-peak room externalizer IR and limiter transparency during 360°/s orbits, bumped app to `1.5.6-qp` (`versionCode = 25`), and documented telemetry APIs in `README.md`.

---

## On-Device Verification Checklist (POCO X7 Pro — Pending Physical USB/ADB Session)

No ADB device was connected to this host during the pass (`adb devices -l` returned empty). Run the following physical checks on POCO X7 Pro before final release sign-off:

- [ ] **Wired USB-C IEM — 1-hour continuous playback**: Confirm `0` Oboe XRuns (`getDspTelemetry()[7]`), `SampleRateConversionQuality::None` at native rate (`48000 Hz`), callback `p99.9 < 30%` of burst deadline, and `audioHrirCalls == 0`.
- [ ] **Sensor Telemetry**: Verify `SpatialSensorTracker.getSensorTelemetry()` reports `100–200 Hz` update rate on `TYPE_GAME_ROTATION_VECTOR` and low `quaternionDeadbandHits`.
- [ ] **A/B Listening — Wired USB-C IEM**:
  - [ ] 360°/s orbit (KEMAR 128 & measured 256): no wobble, no comb filtering, no audible step.
  - [ ] 20°/s slow head sweep: smooth motion, no staircase.
  - [ ] Stationary rest: no jitter or drift.
  - [ ] 180°/s fast head sweep: latency prediction active, no lag artifact or overshoot.
  - [ ] Dataset hot-swap (128 ↔ 256): clean 24 ms crossfade, no click.
  - [ ] 44.1 / 48 / 96 kHz source playback: full HRIR tail, no aliasing.
- [ ] **A/B Listening — AirPods Pro 2 (AAC BT)**:
  - [ ] Confirm `btActive == 1` and `predictionEnabled == 0` in `getDspTelemetry()`.
  - [ ] 360°/s orbit & head turns: no comb artifact, no limiter pumping, no BT prediction overshoot.
