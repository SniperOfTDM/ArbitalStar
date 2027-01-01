# Real-Device Oboe Underrun & Callback Stability Matrix

Host CTests verify DSP math, allocation freedom, thread safety, and bit determinism, but they **cannot** catch Android Audio HAL, AAudio/OpenSL ES sharing mode, Bluetooth A2DP jitter, or vendor DVFS scheduling bugs.

This matrix tracks physical device testing across **5 target Android devices** and **3 audio output routes** (`Wired USB-C / 3.5 mm`, `Bluetooth AAC / LDAC`, and `Built-in Speaker Preview`).

## Pass Criteria (Per Cell)
- **Continuous Playback Soak:** `>= 30 min` continuous playback (target `2 hours` for flagship sign-off) with active HRTF + Room Engine (`Studio` or `8D Orbit`) + Gapless queue.
- **XRuns (Underruns):** `0` XRuns after stream warmup (`xRunCount == 0`).
- **Callback Jitter (`p99.9`):** `< 30%` of callback budget (e.g. `< 1,600 µs` for a `256`-frame `5,333 µs` callback at `48 kHz`), `0` overruns.
- **Audio Glitches:** `0` audible clicks, pops, comb drops, or BT head-tracking overshoot (`btActive == 1`, `predictionEnabled == 0` over BT).

## Capturing Telemetry Over ADB
1. Install the signed release APK:
   ```bash
   adb install -r app/build/outputs/apk/github/release/app-github-release.apk
   ```
2. Open **Settings → Audio Diagnostics** (or read `NativeSpatialEngine.getDspTelemetry()`) after 30 min of playback and record:
   - `sampleRate`, `framesPerBurst`, `bufferSizeFrames`, `sharingMode` (`Exclusive` / `Shared`), `audioApi` (`AAudio` / `OpenSL ES`)
   - `callbackP50Us`, `callbackP99Us`, `callbackP999Us`, `callbackMaxUs`, `overrunCount`, `xRunCount`
   - `btActive`, `predictionEnabled`
3. Check for native/HAL warnings in logcat:
   ```bash
   adb logcat -d -s OboeAudioPlayer:W OboeAudioPlayer:E AAudio:W AudioTrack:W
   ```

## 5-Device × 3-Route Test Matrix

| # | Device (SoC / Android) | Wired (USB-C DAC / 3.5 mm) | Bluetooth (AAC / LDAC) | Built-in Speaker Preview | Notes / Build |
| :-: | :--- | :--- | :--- | :--- | :--- |
| 1 | **POCO X7 Pro** (`2412DPC0AG`, Dimensity 8400-Ultra, Android 17) | `[ ]` 30m+ soak (`xRunCount`, `p99.9`) — *APK v1.7.0 installed & launched cleanly (`pid 1028`, `0` crashes); native `arm64-v8a` 3-min export = `4.038 s`* | `[ ]` AirPods Pro 2 AAC (`btActive=1`, `pred=0`, `0` XRuns) | `[ ]` Speaker preview toggle (`0` XRuns, `0` clips) | Primary reference device (`arm64-v8a`) |
| 2 | **Google Pixel 8 / 9** (Tensor G3/G4, Android 15/16) | `[ ]` USB-C DAC (`Exclusive LowLatency`, `0` XRuns) | `[ ]` BT AAC / LDAC (`0` XRuns) | `[ ]` Speaker preview (`0` XRuns) | Stock AOSP AAudio HAL reference |
| 3 | **Samsung Galaxy S23 / S24** (Snapdragon 8 Gen 2/3, One UI) | `[ ]` USB-C DAC (`0` XRuns) | `[ ]` BT AAC / SSC (`0` XRuns) | `[ ]` Speaker preview (`0` XRuns) | Samsung Audio HAL + Game/Battery optimization check |
| 4 | **Mid-range Qualcomm Device** (Snapdragon 6/7 series, Android 13/14) | `[ ]` 3.5 mm / USB-C (`0` XRuns) | `[ ]` BT AAC (`0` XRuns) | `[ ]` Speaker preview (`0` XRuns) | Lower single-core headroom budget check |
| 5 | **Legacy API 26–29 Device** (Android 8.0–10, OpenSL ES / early AAudio) | `[ ]` 3.5 mm (`0` XRuns, `Shared` fallback) | `[ ]` BT SBC / AAC (`0` XRuns) | `[ ]` Speaker preview (`0` XRuns) | `minSdk = 26` + OpenSL ES fallback & `armeabi-v7a` lock-free check |

> **Honesty note:** Automated host tests and on-device `arm64-v8a` native benchmarks cannot substitute for physical listening soaks. Check boxes above are marked `[x]` only after an actual timed soak on that physical hardware with recorded `xRunCount` and `p99.9`. Contributors testing on additional hardware are encouraged to submit PRs adding rows to this table.
