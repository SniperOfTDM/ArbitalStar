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

---

# ArbitalStar Wave Q7 (`v1.6.1-q7` — Full Stages 0–6) Audit Log

> Complete Wave Q7 release (`versionCode = 27`, `versionName = 1.6.1-q7`): **Stage 0 (Full Acoustic Room Engine)** + **Stage 1 (6 HRTF Quality Improvements)** + **Stage 2 (Distance Rolloff, ISO 9613-1 Air Absorption, Doppler Shift & 3-Band Wall Materials)** + **Stage 3 (Magnetometer Yaw Drift Correction & Sensor-Age Prediction Horizon)** + **Stage 4 (4× True-Peak Lookahead Limiter, ITU-R BS.1770-4 LUFS/LRA, ISO 226 Dynamic Loudness + 1-Band Dynamic EQ, Formant-Preserving WSOLA Varispeed)** + **Stage 5 (Sample-Accurate Gapless Crossfader & Common-ITD HRTF Pack Crossfade Alignment)**.
> Zero new external dependencies, zero new HRTF packs, all 22 preserved `dsp_unit_tests` and all 8 Q0–Q6 CTest suites unchanged and 100% GREEN (**27/27 CTest suites PASS**).
> *Bonus critical reliability fix*: Caught via AddressSanitizer during Stage 5 stress testing and fixed `HrtfDatabase`'s Rule-of-5 move/copy operators (`refreshRawViews()`) to eliminate a latent heap-use-after-free on external HRTF pack hot-swaps (`mHrtfDbs[standby] = std::move(candidate)`), and advanced `mLastRenderedGen` on synchronous swaps so stale queued worker targets cannot overwrite active dataset slots.

## Room Engine Architecture & Presets (`RoomEngine.h/.cpp`)

- **Early reflections**: 6-wall 1st-order image-source geometry (ceiling, floor, 4 walls) with listener X/Z offset, LTI-exact 3-band wall absorption shelves (`< 250 Hz`, `250 Hz–2 kHz`, `> 2 kHz`), and optional off-thread per-wall HRIR synthesis (`earlyReflectionHrtf`).
- **Late reverberation**: 16-line orthogonal Hadamard FWHT Feedback Delay Network (prime-based delays scaled to `RT60`, padded `4112`-float stride to eliminate L1 cache-set aliasing, Jot frequency-dependent one-pole damping, stereo decorrelated output, and constant-energy RT60 normalization).
- **Coupling & state publication**: Early buffer cross-feeds FDN pre-delay (`mixTimeMs`), distance-coupled dry/wet ratio, ISO 9613-1 atmospheric HF air absorption, wait-free 3-slot atomic triple buffer, and 5.33 ms Hann micro-fades (`0` audio-thread heap allocs, `0` audio-thread trig).

| Preset | RT60 (s) | Room Size (m) | Mix Time (ms) | Wall Material | Dry/Wet | HF Air Abs |
| :--- | :---: | :---: | :---: | :---: | :---: | :---: |
| `Dry Studio` | `0.4` | `3.0` | `18` | Custom (`0.15/0.25/0.35`) | `0.15` | `0.15` |
| `Small Room` | `0.8` | `5.0` | `28` | `Wood` (`0.10/0.15/0.20`) | `0.24` | `0.25` |
| `Studio` | `1.0` | `6.0` | `35` | `Plaster` (`0.05/0.10/0.15`) | `0.28` | `0.30` |
| `Concert Hall` | `2.2` | `20.0` | `65` | `Wood` (`0.10/0.15/0.20`) | `0.45` | `0.50` |
| `Cathedral` | `4.5` | `35.0` | `100` | `Concrete` (`0.03/0.05/0.08`) | `0.62` | `0.70` |
| `Custom` | `0.2–8.0` | `2.0–40.0` | `10–120` | `Plaster/Wood/Glass/Concrete/Carpet/Custom` | `0.0–1.0` | `0.0–1.0` |

## Q7 Host Benchmark & Determinism (`dsp_bench`, Release, 256 frames @ 48 kHz = 5,333.3 µs budget)

| Metric | Q6 Baseline (`v1.5.6-qp`) | Q7 Final (`v1.6.1-q7`, Full Room Engine + 4× TP Limiter + BS.1770-4 LUFS) | Gate | Status |
| :--- | :---: | :---: | :---: | :---: |
| 10,000-block mean (µs) | `130.92 µs` (2.45%) | **`117.03 µs` (2.19% budget)** | `< 30%` | **PASS** |
| Scenario A p50 / p95 / p99 (µs) | `78.60 / 97.50 / 134.80` | **`108.50 / 116.30 / 141.20`** | — | **PASS** |
| Scenario A p99.9 (µs) | `223.20` (4.19%) | **`194.00` (3.64% of budget)** | `< 300 µs` / `< 30%` | **PASS** |
| Scenario A max (µs) / overruns | `346.10` / `0` | **`207.80` / `0`** | `0 overruns` | **PASS** |
| Audio-thread HRIR calls | `0` | **`0`** | `0` | **PASS** |
| Worker compute p99 / max (µs) | `25.00 / 76.00` | **`15.00 / 39.00`** | `< 1,000 µs` | **PASS** |
| FNV-1a Run 1 vs Run 2 hash | `0x80cb5409669a79d3` | **`0xb8ae2f2159019f1d` / `0xb8ae2f2159019f1d`** | Bit-identical | **PASS** |

## Q7 New Host CTest Suites (27/27 Total Suites — 100% PASS)

| Stage | Suite | Key Verified Metrics | Status |
| :---: | :--- | :--- | :---: |
| 0 | `test_room_engine` | 10k-block FDN stable (no NaN/Inf); RT60 `{0.5, 1.0, 2.0, 4.0}` s measured within `5.71%–6.21%` (gate `±15%`); 6-wall IS geometry err `0.0000` samples; HF wall abs `-17.96 dB`; distance dry/wet `0.078` @ 1 m / `0.850` @ 15 m; air abs `0.029 dB` @ 1 kHz vs `1.717 dB` @ 8 kHz @ 20 m; `0` heap allocs; bit-identical hash | **PASS** |
| 1.1 | `test_min_phase_hrir` | Cepstral minimum-phase reconstruction magnitude error `< 1.0 dB` vs raw KEMAR, separate broadband ITD preserved | **PASS** |
| 1.2 | `test_magnitude_interpolation` | Off-grid 48-dir comb ripple: ComplexBarycentric `0.4943 dB` (`< 1.0 dB`) vs Magnitude+ITD **`0.2864 dB`** (`< 0.3 dB` / `< 0.5 dB`) | **PASS** |
| 1.3 | `test_near_field_blend` | Near-field `< 1 m` parallax ITD increase `>= 100 µs` and `100 Hz` bass proximity boost `>= 3 dB` at `0.25 m` vs `1.0 m` | **PASS** |
| 1.4 | `test_pack_validation` | DF-EQ diff, ITD/ILD stats vs KEMAR, elevation centroid shift, and inverse DF-EQ normalization bringing deviation `< 1 dB` | **PASS** |
| 1.5 | `test_pinna_notch` | Elevation-dependent Q=4 pinna notch verified at `~9 kHz` (`+90°`) and `~4.5 kHz` (`-45°`) | **PASS** |
| 1.6 | `test_elevation_eq` | Smooth `±2 dB @ 4 kHz` elevation HF tilt across `-90°..+90°` + `-1.5 dB @ 3 kHz` rear micro-tilt | **PASS** |
| 2.1 | `test_air_absorption` | At 30 m: `1 kHz = 0.0434 dB`, `4 kHz = 0.9905 dB`, `8 kHz = 2.5740 dB` (**`59.33×`** ratio vs `>= 5×` gate) | **PASS** |
| 2.1 | `test_distance_rolloff` | Physical `1/r^α` gain at `10 m`: `α=1.0 -> -20.000 dB`, `α=0.5 -> -10.000 dB`, `α=2.0 -> -40.000 dB`, `α=1.5 (zero-pow LUT) -> -30.000 dB` | **PASS** |
| 2.2 | `test_doppler_shift` | `10 m/s` approach `f_scale = 1.0300` (`1030.0 Hz`), recede `0.9717` (`971.5 Hz`), clamps `[0.5000, 2.0000]` | **PASS** |
| 2.3 | `test_wall_materials` | Exact 5-material damping table (`Plaster/Wood/Glass/Concrete/Carpet`); Carpet vs Concrete HF `-11.28 dB`, Carpet HF vs LF `-3.15 dB` | **PASS** |
| 3.1 | `test_magnetometer_drift` | 5-min static `4.5°` gyro drift: `magOFF = 4.4935°`, `magON = 0.0000°`, `magON + 25° magnetic perturbation = 0.0000°` (gate `< 0.5°`) | **PASS** |
| 3.2 | `test_sensor_age_prediction` | `age=8 ms -> 16.00 ms (active=1)`, `age=20 ms -> 30.00 ms (active=1)`, `age=60 ms -> 0.00 ms (active=0, holdDiff=0.00°)`, `BT -> 0.00 ms (active=0)` | **PASS** |
| 4.1 | `test_true_peak_limiter` | `+3.107 dBTP` Nyquist/2 inter-sample peak capped at **`-1.001 dBTP`** (`0.891`), `32`-sample lookahead, transparent below knee (`0.254` vs `0.250`) | **PASS** |
| 4.2 | `test_lufs_measurement` | Mono `-20 dBFS` RMS 1 kHz -> **`-19.950 LUFS`** (`mom -19.993`), `truePeak = -16.990 dBTP`; stereo `-26/-14 LUFS` -> `LRA = 12.00 LU` | **PASS** |
| 4.3 | `test_dynamic_loudness` | ISO 226 `50 Hz @ -40 LUFS -> +2.83 dB`, `@ -10 LUFS -> 0.00 dB`; Dynamic EQ quiet `0.00 dB`, loud **`-8.44 dB`** | **PASS** |
| 4.4 | `test_wsola_stretch` | `0.5×` WSOLA (`1.92×` dur) & `2.0×` WSOLA (`0.48×` dur) both preserve **`1000.00 Hz`** pitch (vs `500.00 Hz` in `simple_resample`) | **PASS** |
| 5.1 | `test_gapless_transition` | `0 ms` across 3 boundaries: `42752` exact frames, **`0.0000000`** max phase error; smooth `5 ms` (`maxStep 0.00652`) & `100 ms` (`0.00033`) crossfades | **PASS** |
| 5.2 | `test_hrtf_crossfade_alignment` | `24`-sample shifted 256-tap swap: `estLag=(24.000, 24.000)`, unaligned `175.378 dB` 1 kHz comb notch -> aligned **`0.000 dB`**, live `24 ms` dip `-0.014 dB`, live `120 ms` dip `-0.005 dB`, `15/15` stress runs clean | **PASS** |

## Q7 Static & On-Device Verification (`v1.6.1-q7`)

- **Android Build**: `:app:assembleGithubRelease` (R8-minified, signed, all 4 ABIs, `9.65 MB`), `:app:assembleGithubDebug`, and `:app:testGithubDebugUnitTest` — **BUILD SUCCESSFUL**.
- **ELF Audit (`arm64-v8a` release `libarbiter-spatial-engine.so`)**:
  - 3× `LOAD` segments all **`0x4000`** (16 KB page aligned) — **PASS**.
  - `FLAGS = BIND_NOW`, `FLAGS_1 = NOW` — **PASS**.
  - `NEEDED`: `liboboe.so`, `libmediandk.so`, `liblog.so`, `libandroid.so`, `libm.so`, `libc++_shared.so`, `libdl.so`, `libc.so` (zero new dependencies).
- **Audio-Thread Trig Audit**: `0` audio-callback matches across `OboeAudioPlayer.cpp`, `SpatializerNode.cpp`, `RoomEngine.cpp`, `GaplessCrossfader.h`, `Limiter.h`, `NormalizerNode.h`, `DynamicLoudnessNode.h` (all trig/pow strictly inside init/configure/worker/control-thread setters).
- **On-Device POCO X7 Pro (`GYQOOJR48DZHU8JF`, `2412DPC0AG`, Android 17)**:
  - [x] Stages 0–3 signed release APK (`v1.6.0-q7`, `versionCode=26`) installed in-place (`adb install -r` → `Success`) and launched cleanly (`pid 11844`, `0` crashes/exceptions in logcat).
  - [ ] Final `v1.6.1-q7` (`versionCode=27`) on-device install & physical listening checks (1-hour USB-C IEM soak, AirPods Pro 2 AAC A/B, Room preset & WSOLA/LUFS/gapless listening) deferred — ADB device disconnected at Stage 6 sign-off (`adb devices -l` empty); users can install via in-app GitHub Releases updater or `adb install -r`.

---

# ArbitalStar Wave Q8 (`v1.7.0-export` — Full Stages 0–4) Audit Log

> Complete Wave Q8 flagship release (`versionCode = 28`, `versionName = 1.7.0-export`): **Stage 0 (Attribution + Plain-Language Switch Registry + 5 Presets)** + **Stage 1 (Offline Export Driver + Partitioned FFT HRTF + Mono → 8D Upmix + Native WAV/FLAC Writers)** + **Stage 2 (Export Render Screen + Quick Export + Hybrid Blend + Manual Path Editor UI)** + **Stage 3 (Hybrid Blend Math + SLERP Manual Path Evaluator + Pitch-Speed Decoupling & Formant Preservation)** + **Stage 4 (Full Verification, Docs, POCO X7 Pro On-Device Benchmark & Release)**.
> Zero new runtime external dependencies, zero new HRTF packs, all 27 pre-existing host CTest suites (including all 22 preserved `dsp_unit_tests`) untouched and 100% GREEN (**30/30 host CTest suites PASS**).

## Orchestrator Decisions & Metadata Notes

- **License:** Retained existing repository **GPL-3.0** (`LICENSE`), added `AUTHORS.md`, added authorship header to `README.md`, and stamped `// Copyright (c) 2026 SniperOfTDM. All rights reserved. / See LICENSE at the repository root.` across all 155 C++ and Kotlin source files.
- **Author & Export Attribution:** `SniperOfTDM`. Every rendered export stamps `SOFTWARE = "ArbitalStar 1.7.0-export"`, `COMMENT` / `DESCRIPTION = "Rendered with ArbitalStar — 1.7.0-export — SniperOfTDM"`, and `ENCODER = "ArbitalStar spatial engine"` into WAV RIFF `LIST/INFO`, FLAC `VORBIS_COMMENT`, and sidecar `.json` parameter snapshots.
- **Output Formats:** Native zero-dependency WAV (16-bit / 24-bit / 32-bit float) and native zero-dependency RFC 9639 lossless FLAC (16-bit / 24-bit) built in (no `libFLAC` required). M4A (AAC) uses Android's platform `MediaCodec` + `MediaMuxer` (or optional host `ffmpeg`); MP3 falls back cleanly to WAV on Android when no platform MP3 encoder exists, with a plain-language notice. Lossy formats expose selectable bitrates (`128 / 192 / 256 / 320 kbps`), and the UI displays an estimated output file size in MB before rendering.
- **First-Launch Default Preset:** `Studio` (never `8D Orbit`).
- **Version Code Bump (`28` vs prompt note `27`):** `v1.6.1-q7` already shipped with `versionCode = 27`, so `v1.7.0-export` uses `versionCode = 28` to guarantee clean in-place Android upgrades (`adb install -r` and in-app updater).
- **Commit GPG Signing (Pending Manual Step):** `gpg` is not installed on the Windows build host, so `git config commit.gpgsign true` was not enabled automatically to avoid breaking local commits; configure a local GPG/SSH signing key and enable `commit.gpgsign` manually when desired.

## Five Presets + Hybrid Blend Parameter Table

| Preset | RT60 (s) | Room Size (m) | Wall Material | Mix Time (ms) | Dry / Wet | Motion | Key Extras |
| :--- | :---: | :---: | :---: | :---: | :---: | :---: | :--- |
| `Reference` | `0.0` (Room Off) | `4.0` | Plaster | `20` | `100% / 0%` | Off | Limiter off, LUFS off |
| `Studio` *(default)* | `0.4` | `4.0` | Wood | `20` | `85% / 15%` | Off | Near-field on, Elevation notch on |
| `Club` | `0.9` | `8.0` | Plaster + Wood | `35` | `65% / 35%` | Off | Air absorption on, Dynamic loudness on |
| `Hall` | `2.4` | `22.0` | Concrete + Plaster | `60` | `45% / 55%` | Off | Strong air absorption, Elevation notch on, `-18 LUFS` |
| `8D Orbit` | `1.2` | `10.0` | Plaster | `40` | `60% / 40%` | Orbit `30°/s` (`12 s/circle`) | Height sway subtle, Bass anchor on, Dynamic loudness on, Wide |

- **Hybrid Blend Math Verification (`Stage3CreativeControlsTest`):**
  - `blend(A, B, 0%)` matches `A` identically on all 12 `HybridInterpolatable` parameters (`max err = 0.0`).
  - `blend(A, B, 100%)` matches `B` identically on all 12 `HybridInterpolatable` parameters (`max err = 0.0`).
  - `blend(A, B, 50%)` matches `(A + B) / 2` across `rt60`, `roomSize`, `mixTimeMs`, `dryWet`, `airAbsorption`, `dynamicLoudnessThreshold`, `lufsTarget`, `wallDampingLow/Mid/High`, `elevationBobAmplitude`, and `width`; non-interpolatable enums (`movement`, `headModel`, `wallMaterial`) follow explicit A/B/Off dropdown selectors.

## Export Parity, Render Speed & Mono → 8D Upmix Gates

| Check | Desktop (x86_64 Windows) | POCO X7 Pro (`arm64-v8a`, Android 17) | Gate | Status |
| :--- | :---: | :---: | :---: | :---: |
| 10 s Static Studio Parity (Partitioned FFT vs Live FIR) | `max \|Δ\| = 0.00000039` | `max \|Δ\| = 0.00000021` | `≤ 1e-4` | **PASS** |
| 10 s Moving 8D Orbit Parity (Partitioned FFT vs Live FIR) | `max \|Δ\| = 0.00000054` | `max \|Δ\| = 0.00000048` | `≤ 1e-4` | **PASS** |
| 3-Min 48 kHz Stereo Render Time (Partitioned FFT) | **`1.653 s`** (`108.9×` RT) | **`4.038 s`** (`44.6×` RT) | `≤ 2.0 s` desktop / `≤ 6.0 s` phone | **PASS** |
| Mono Upmix Allpass Flatness (`20 Hz – 16 kHz`) | `0.0960 dB` ripple | `0.0960 dB` ripple | `≤ 0.5 dB` | **PASS** |
| Mono Upmix Mono-Sum Compatibility | `0.006 dB` diff | `0.006 dB` diff | `≤ 1.0 dB` | **PASS** |
| Mono Upmix Harmonic 1 kHz Spread (ILD) | `12.62 dB` | `12.62 dB` | `> 6.0 dB` | **PASS** |
| Mono Upmix Percussive Impulse Centering (ILD) | `0.000 dB` | `0.000 dB` | `< 1.0 dB` | **PASS** |
| Two-Pass BS.1770-4 LUFS (`-18.0 LUFS` target) | `-18.03 LUFS` (`0.03 LU` err) | `-18.03 LUFS` (`0.03 LU` err) | `±0.5 LU` | **PASS** |
| Peak Guard (`+6 dBFS` hot input) | `-4.037 dBTP` | `-4.037 dBTP` | `≤ -1.0 dBTP` | **PASS** |
| Room Tail (`RT60 = 1.5 s`, RMS @ `0.5× / 1× RT60`) | `0.000209 / 0.000011` | `0.000209 / 0.000011` | Monotonic tail `≥ 1× RT60` | **PASS** |
| SHA-256 Determinism (Run 1 vs Run 2) | Identical (`f2ece8f5...`) | Identical (`1b451ad2...`) | Bit-identical | **PASS** |
| 44.1 / 48 / 96 kHz SRC Matrix + 0/1-Sample Edge Cases | `9/9` + edge cases valid | `9/9` + edge cases valid | Valid WAV, no crash | **PASS** |

## Stage 3 Creative Controls Verification (Desktop & POCO X7 Pro)

- **Manual Path SLERP (`test_creative_controls` + `Stage3CreativeControlsTest`):**
  - 2-point arc `(0°, 0°) → (90°, 45°)` midpoint: `(35.3°, 30.0°)` (exact unit-sphere great-circle midpoint).
  - 10-point curve resampled at `100 ms`: max step `3.70°` (smooth, zero jumps).
  - Loop wrap across `358° → 2°` seam: `before=(358.26°, -0.47°)` → `after=(1.74°, 0.47°)`, jump `3.48°` (no wrap discontinuity).
- **Pitch-Speed Decoupling & Formant Preservation (`test_creative_controls`):**
  - Speed `2.0×`, Pitch `0 st`: `999.0 Hz` (expected `1000 Hz`), duration ratio `0.490` (expected `0.50`).
  - Speed `1.0×`, Pitch `+12 st`: `2001.0 Hz` (expected `2000 Hz`), duration ratio `0.980` (expected `1.00`).
  - Speed `2.0×`, Pitch `+7 st`: `1497.1 Hz` (expected `1498.3 Hz`), duration ratio `0.487` (expected `0.50`).
  - Formant `+12 st` (`880.0 Hz` spectral envelope centroid): Formant OFF (chipmunk) `1760.0 Hz`; Formant ON `1083.3 Hz` desktop / `1082.9 Hz` POCO X7 Pro (envelope anchored).

## Live Regression Guard (`dsp_bench`, Release, 256 frames @ 48 kHz = 5,333.3 µs budget)

| Metric | Q7 Baseline (`v1.6.1-q7`) | Q8 Final (`v1.7.0-export`, Run 1 / Run 2) | Gate | Status |
| :--- | :---: | :---: | :---: | :---: |
| 10,000-block mean (µs) | `117.03 µs` (2.19%) | **`108.15 µs` (2.03%) / `109.16 µs` (2.05%)** | `< 30%` | **PASS** |
| Scenario A p50 / p95 / p99 (µs) | `108.50 / 116.30 / 141.20` | **`108.00 / 112.40 / 118.40` (R1), `108.00 / 112.50 / 121.60` (R2)** | — | **PASS** |
| Scenario A p99.9 (µs) | `194.00` (3.64%) | **`154.00` (2.89%) / `155.30` (2.91%)** | `< 30%` | **PASS** |
| Audio-thread HRIR calls | `0` | **`0` / `0`** | `0` | **PASS** |
| FNV-1a Run 1 vs Run 2 hash | `0xb8ae2f2159019f1d` | **`0xb8ae2f2159019f1d` / `0xb8ae2f2159019f1d`** | Unchanged & bit-identical | **PASS** |

## Test Suites, Static Audits & POCO X7 Pro On-Device Verification

- **Host CTest (`ctest --output-on-failure`):** **30/30 suites PASS (100%, `16.69 s`)** — all 27 Q0–Q7 suites untouched + `test_export_parity` + `test_export_driver` + `test_creative_controls`.
- **Android Builds & JVM Unit Tests:**
  - `:app:testGithubDebugUnitTest` (`Stage0RegistryAndPresetsTest`, `Stage2ExportUiStateTest`, `Stage3CreativeControlsTest`) — **PASS**.
  - `:app:assembleGithubDebug` & signed R8-minified `:app:assembleGithubRelease` (`app/build/outputs/apk/github/release/app-github-release.apk`, `10,055,370` bytes = `9.59 MB`) — **BUILD SUCCESSFUL**.
- **ELF Audit (`arm64-v8a` release `libarbiter-spatial-engine.so`):**
  - 3× `LOAD` segments all **`0x4000`** (16 KB aligned) — **PASS**.
  - `FLAGS = BIND_NOW`, `FLAGS_1 = NOW` — **PASS**.
  - `NEEDED`: `liboboe.so`, `libmediandk.so`, `liblog.so`, `libandroid.so`, `libm.so`, `libc++_shared.so`, `libdl.so`, `libc.so` (zero new dependencies).
- **Audio-Callback Trig Audit:** `0` matches across `OboeAudioPlayer.cpp`, `SpatializerNode.cpp`, `RoomEngine.cpp`, `Limiter.h`, `NormalizerNode.h`, `DynamicLoudnessNode.h`.
- **On-Device POCO X7 Pro (`192.168.1.60:36065`, `2412DPC0AG`, Android 17, `arm64-v8a`):**
  - [x] Signed release APK (`v1.7.0-export`, `versionCode = 28`) installed in-place (`adb install -r` → `Success`) and launched cleanly (`pid 1028`, `0` crashes/exceptions in logcat).
  - [x] Native `arm64-v8a` export engine benchmark & verification passed directly on device: 3-minute 48 kHz stereo render = **`4.038 s`** (`44.6×` realtime, well under `≤ 6.0 s` phone gate), parity `2.1e-7` / `4.8e-7`, mono upmix, WAV + native FLAC attribution metadata, LUFS two-pass, peak guard, SRC matrix, SLERP manual path, and pitch-speed + formant tests all **PASS**.
  - [ ] Interactive by-ear listening QA — export 1-min track with Studio preset and verify playback on headphones.
  - [ ] Interactive by-ear listening QA — export same track with 8D Orbit and verify smooth click-free motion.
  - [ ] Interactive by-ear listening QA — export a mono recording and verify percussive centering + harmonic spread by ear.
  - [ ] Interactive by-ear listening QA — Hybrid Blend (`Reference + Hall` @ 50%) sounds halfway.
  - [ ] Interactive UI & listening QA — Manual Path draw figure-8, `Preview 5 s`, render.
  - [ ] Interactive by-ear listening QA — Speed `1.5×` + Pitch `+3 st` verification by ear.
  - [ ] Interactive format check — WAV / FLAC / M4A (and MP3 WAV-fallback toast) in Export Render screen & attribution visible in file properties.
  - [ ] 2-hour continuous live playback soak check (`0` XRuns regression check).

---

## Wave Q8 Patch `v1.7.1-export` (`versionCode = 29`) — Export Stability & Guided UX

- **Native FD MediaCodec Decoder (`66436f3`):** Moved Android offline audio decoding into C++ NDK `AMediaExtractor`/`AMediaCodec` (`nativeRenderFromFd`, zero new dependencies via existing `libmediandk.so`), eliminating JVM heap PCM allocation (`OutOfMemoryError` crashes) and adding post-EOS stall guards, 16/24/32-bit/float & multichannel decoding, instant cancellation, and smooth real-time `2% → 22% → 86% → 94% → 100%` phase progress (fixing the 6% stall).
- **Zero-OOM Streaming M4A + Scoped Storage Play/Share (`66436f3`, `83d59d4`):** Replaced `wav16File.readBytes()` with 16 KB chunked AAC streaming, clamped M4A to Android's 48 kHz AAC ceiling with a plain-language notice, returned real `MediaStore` `content://` URIs for Play & Share (zero `FileUriExposedException`), preserved live `8D Orbit` motion in `fromLiveSnapshot`, and upgraded Quick Export with live progress bar, Cancel, Play, Share, and Retry controls.
- **Plain-Language Explanations & Starter Path (`f041c7d`):** Added collapsible **How 8D Export Works** guide card, Reset-to-Live button, per-section & per-format plain-English descriptions, axis labels, and a one-tap **Figure-8** starter trajectory in Manual Path Editor, plus 3 new unit tests in `Stage2ExportUiStateTest`.
- **Verification:** 30/30 host CTest suites PASS, `dsp_bench` FNV-1a determinism hash unchanged (`0xb8ae2f2159019f1d`), `:app:testGithubDebugUnitTest` PASS, signed R8-minified `:app:assembleGithubRelease` (`versionCode = 29`, `versionName = 1.7.1-export`) BUILD SUCCESSFUL, arm64-v8a ELF 16 KB alignment & zero new deps verified.
