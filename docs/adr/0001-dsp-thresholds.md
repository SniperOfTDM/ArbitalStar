# ADR-0001: Rationale & Pinning Tests for Core Spatial & Dynamics DSP Constants

- **Status:** Accepted
- **Scope:** `app/src/main/cpp/dsp/spatial/SpatializerNode.cpp`, `RoomEngine.cpp`, `Limiter.h`, `NormalizerNode.h`, `export/MonoUpmixer.h`
- **Rule:** Do not modify these constants casually; every threshold below trades off perceptual fidelity, click-free smoothness, and real-time CPU headroom, and is pinned by one or more host CTests.

---

## 1. `SpatializerNode.cpp` Core Thresholds

| Constant | Value | Acoustic / Engineering Rationale | Pinning Test(s) |
| :--- | :---: | :--- | :--- |
| `kBypassCrossfadeTimeMs` | `50.0f` ms | Equal-power / linear crossfade duration when toggling Stereo ↔ HRTF (`2,400` samples @ 48 kHz). Short enough to feel instantaneous in live A/B comparison while completely eliminating DC/step clicks across 50× rapid toggles. | `dsp_unit_tests` (`testRapidSpatialToggle50x`), `test_determinism_hash` |
| `kAngleThresholdDeg` | `0.85f`° | Minimum spherical azimuth/elevation delta required to queue a new `HrirRenderWorker` HRIR synthesis job. Sits just below the human Minimum Audible Angle (~1°–2° on the horizontal plane) so slow motion stays perceptually continuous while avoiding redundant worker wakeups from sub-degree gyro noise. | `test_hrtf_continuity`, `test_head_tracking`, `dsp_bench` (Scenario B/C) |
| `kWetGainBoost` | `1.24f` (`+1.87 dB`) | Compensates for average diffuse-field binaural HRTF loudness attenuation compared to raw stereo bypass so holding **Stereo A/B** stays loudness-matched without sounding "quieter" when spatialization engages. | `dsp_unit_tests` (`testSpatializerCrossfades`, `testPinnaScaleBalanceAndReset`), `test_determinism_hash` |
| `kStereoSideBlend` | `0.24f` | Controlled stereo side-energy anchor blended when virtual speakers narrow toward Point 8D mode, preserving perceived stereo width and preventing center collapse on heavily panned mixes without smearing ITD localization. | `dsp_unit_tests` (`testDualSourceStereoSeparation`), `test_determinism_hash` |
| Micro-fade / Jump-fade length | `256` / `576` frames (`5.33` / `12.0` ms @ 48 kHz) | Precomputed Hann micro-fade for normal direction updates (`5.33 ms`, one 256-frame block) and extended `12 ms` fade for abrupt `> 30°` jumps so HRIR swaps never produce zipper noise or sample steps. | `dsp_unit_tests` (`testOrbExtremesNoPops`), `test_zero_alloc_worker_path` |
| Pack hot-swap crossfade | `24 ms` (default) / `120 ms` (A/B) | ITD-aligned raised-cosine crossfade during external HRTF pack switches (`HrirRenderWorker` aligns common onset delay first), preventing `175 dB` mid-fade comb notches while switching head models live. | `test_hrtf_crossfade_alignment`, `dsp_unit_tests` (`testRapid128To256HotSwapRace`) |
| Bass Anchor LR4 cutoff | `90–100 Hz` | 4th-order Linkwitz-Riley (`-24 dB/oct`, zero phase-cancellation sum) crossover keeps sub-bass mono-centered where human ITD/ILD localization cues are negligible and phase shifts between ears would hollow out low-end punch. | `dsp_unit_tests` (`testBassAnchorSubBassLock`), `test_export_driver` |

---

## 2. `RoomEngine.cpp` Acoustic Thresholds

| Constant | Value | Acoustic / Engineering Rationale | Pinning Test(s) |
| :--- | :---: | :--- | :--- |
| `kNumWalls` | `6` | Full 1st-order rectangular room image-source model (4 walls + floor + ceiling) with independent 3-band wall absorption shelves (`< 250 Hz`, `250 Hz–2 kHz`, `> 2 kHz`). | `test_room_engine`, `test_wall_materials` |
| `kFdnLines` / `kFdnLineStride` | `16` / `4112` floats | 16-line orthogonal Fast Walsh-Hadamard Transform (FWHT) Feedback Delay Network yields dense, metallic-free late reverberation; `+16`-float stride padding eliminates 16 KB L1 cache-set thrashing across power-of-two delay buffers. | `test_room_engine`, `test_denormals`, `dsp_bench` |
| `kSpeedOfSound` | `343.0f` m/s | Standard dry-air speed of sound at `20 °C` used for early-reflection delay geometry and Doppler pitch scaling `(c + v_lis) / (c + v_src)` clamped `[0.5, 2.0]`. | `test_room_engine`, `test_doppler_shift` |

---

## 3. `Limiter.h`, `NormalizerNode.h` & `MonoUpmixer.h` Thresholds

| Constant | Value | Acoustic / Engineering Rationale | Pinning Test(s) |
| :--- | :---: | :--- | :--- |
| True-peak ceiling | `-1.0 dBTP` (`0.89125`) | EBU R128 / streaming-safe brickwall ceiling measured with 4× oversampling so downstream AAC/MP3/Bluetooth codecs never clip inter-sample peaks. | `test_true_peak_limiter`, `test_export_driver`, `dsp_unit_tests` (`testLimiterCeiling`) |
| Lookahead delay | `32` samples (`0.67 ms` @ 48 kHz) | Lets the gain-reduction envelope ramp cleanly ahead of transient peaks with zero hard clipping and negligible added latency. | `test_true_peak_limiter` |
| DC blocker cutoff | `18 Hz` | Removes sub-audible DC offset without affecting audible 20 Hz sub-bass. | `dsp_unit_tests` (`testExtremeSettingsHeadroom`) |
| Mono → 8D allpass coefficients | `6` chains, `a ∈ [0.56, 0.78]` | Prime-spaced 1st-order Schroeder allpass chains decorrelate the HPSS harmonic bed (`12.6 dB` ILD) with `< 0.1 dB` magnitude ripple and `0.006 dB` mono-sum accuracy, while percussive transients remain center-locked (`0.000 dB` ILD). | `test_export_driver` |
