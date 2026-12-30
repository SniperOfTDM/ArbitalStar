# ArbitalStar Quality Pass (`v1.5.6-qp` / Q0–Q6) Audit Log

> Target pass: **3D Spatial Audio Jitter Elimination, Off-Thread HRIR Pipeline, Continuous Barycentric HRTF Interpolation, Native-Rate Audio Path, Head-Tracking Latency Compensation**.
> Zero new user-facing features, zero new HRTF datasets, zero new dependencies.

---

## Precondition Audit Verdict (Q0)

- **Decision**: **PROCEED** (jitter sources confirmed real).
- **Evidence**:
  1. `SpatializerNode::processSubBlock()` performs **3,744** HRIR lookups/syntheses on the audio callback during a 10 s 360°/s orbit (**374.40/s**), scanning all 710 KEMAR entries linearly and running **4×256-tap** re-blends every 16 samples.
  2. Crossfade is active **99.89%** of all sub-blocks during continuous 360°/s motion (24 ms crossfade restarts on every block).
  3. Host Scenario A callback p99.9 is **4,898.80 µs** (**91.85%** of the 5,333.3 µs budget at 256 frames / 48 kHz) with **2 budget overruns** (max 6,465.40 µs).
  4. Raw 1/d² kNN HRIR blending causes **2.941 dB** off-grid comb-filtering ripple (500 Hz–15 kHz), **96.873 µs** p99 ITD step per 0.5°, **1.214 dB** p99 ILD step per 0.5°, and **0.291** L2 Voronoi boundary jumps per 0.1°.
  5. Baseline linear SRC produces **-62.39 dB** THD+N on 44.1→48 kHz and **0.00 dB** alias rejection on 96→48 kHz (30 kHz folds unattenuated into audible band).

---

## Environment & Configuration Baseline

| Item | Baseline Value |
| :--- | :--- |
| Target Device | POCO X7 Pro (note: no ADB device attached during host pass; on-device telemetry & 1-hour playback / A/B listening marked pending device run) |
| App Version | `1.5.5` (`versionCode = 24`) |
| Google Oboe | `1.11.2` (unchanged) |
| Built-in HRTF | `kemar_full.bin` (MIT KEMAR, 710 directions, 128 taps, 48 kHz) |
| Oboe Baseline Config | `Float32`, `Exclusive LowLatency -> Shared LowLatency -> Shared`, `SampleRateConversionQuality::Medium`, buffer = `4 * burst`, stream rate = decoder rate |
| Sensor Baseline | `TYPE_GAME_ROTATION_VECTOR` @ `SENSOR_DELAY_GAME` (~50 Hz), `0.15°` deadband |
| Existing DSP Unit Tests | **22/22 PASS** (14 original + 8 hardening tests in `dsp_tests/test_dsp.cpp`) |
| Audio-Thread Heap Allocs | **0** (verified via global `operator new` counter trap) |
| ELF Audit (`arm64-v8a`) | `LOAD` alignment = `0x4000` (16 KB), `FLAGS = BIND_NOW`, `FLAGS_1 = NOW`. Note: `app/build.gradle.kts` sets `-DANDROID_STL=c++_shared` to match `com.google.oboe:oboe:1.11.2` Prefab `liboboe.so` (which links `libc++_shared.so`; baseline `libarbiter-spatial-engine.so` has `NEEDED: libc++_shared.so` and 26 `__ndk1` dynamic symbols — tracked transparently below). |

---

## Stage Q0 Baseline Measurements

### Host Benchmark (`dsp_bench`, Clang 23.1.8 Release, 256 frames @ 48 kHz = 5,333.3 µs budget)

| Metric | Q0 Baseline | Q1 | Q2 | Q3 | Q4 | Q5 | Q6 Final |
| :--- | :---: | :---: | :---: | :---: | :---: | :---: | :---: |
| Scenario A p50 (µs) | 122.90 | 72.90 | — | — | — | — | — |
| Scenario A p95 (µs) | 424.10 | 98.50 | — | — | — | — | — |
| Scenario A p99 (µs) | 2089.70 | 121.20 | — | — | — | — | — |
| Scenario A p99.9 (µs) | 4898.80 | 222.90 | — | — | — | — | — |
| Scenario A max (µs) | 6465.40 | 459.50 | — | — | — | — | — |
| Scenario A overruns | 2 | 0 | — | — | — | — | — |
| HRIR refreshes (/s) | 374.40 | 374.20 | — | — | — | — | — |
| Audio-thread HRIR calls | 3744 | 0 | — | — | — | — | — |
| Worker HRIR calls | 0 | 3742 | — | — | — | — | — |
| Worker compute p99 (µs) | N/A | 5.00 | — | — | — | — | — |
| Crossfade active (%) | 99.89% | 99.79% | — | — | — | — | — |
| Active IR length (taps) | 128 | 128 | — | — | — | — | — |
| Scenario A max sample step | 0.04999 | 0.02162 | — | — | — | — | — |
| Scenario A FNV-1a hash | `0x9ec4035dd7770a81` | `0x11d6490bfbd710f7` | — | — | — | — | — |
| Scenario B (50 Hz) RMS err (°) | 2.17 | 2.17 | — | — | — | — | — |
| Scenario C (200 Hz) RMS err (°) | 2.02 | 2.02 | — | — | — | — | — |

### New Host Quality Gate Tests (Q0 Baseline — Expected Failures Measuring Bugs)

| Test | Metric | Gate | Q0 Observed | Q0 Status |
| :--- | :--- | :---: | :---: | :---: |
| `test_hrtf_continuity` | ITD step (0.5°, p99) | `< 20.0 µs` | `96.873 µs` (max `284.896 µs`) | FAIL (bug measured) |
| `test_hrtf_continuity` | ILD step (0.5°, p99) | `< 0.50 dB` | `1.214 dB` (max `2.918 dB`) | FAIL (bug measured) |
| `test_hrtf_continuity` | Off-grid comb ripple (500 Hz–15 kHz) | `< 1.00 dB` | `2.941 dB` | FAIL (bug measured) |
| `test_hrtf_continuity` | Voronoi 0.1° L2 jump (p99.5) | `< 0.080` | `0.291` (max `0.440`) | FAIL (bug measured) |
| `test_hrir_time_alignment` | Onset alignment residual (p95) | `< 1.0 sample` | `hasTimeAlignment() == false` | FAIL (unimplemented) |
| `test_src_aliasing` | 44.1 kHz → 48 kHz 1 kHz THD+N | `< -90.0 dB` | `-62.39 dB` | FAIL (linear SRC) |
| `test_src_aliasing` | 96.0 kHz → 48 kHz 1 kHz THD+N | `< -90.0 dB` | `-89.14 dB` | FAIL (linear SRC) |
| `test_src_aliasing` | 96.0 kHz → 48 kHz 30 kHz alias | `< -75.0 dB` | `0.00 dB` | FAIL (no anti-alias filter) |

### On-Device Baseline (POCO X7 Pro — Pending Physical USB/ADB Session)

- XRuns in 1-hour wired session: *Pending on-device run (no ADB device attached to host)*
- Sensor update rate & deadband hit rate: *Telemetry instrumented in `SpatialSensorTracker.getSensorTelemetry()`; pending on-device capture*
- AirPods Pro 2 (AAC) & wired USB-C IEM A/B listening: *Pending physical listening session*
