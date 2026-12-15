<div align="center">

<img src="app/src/main/res/drawable-nodpi/icon.png" alt="ArbitalStar app icon" width="92" />

<h1>ArbitalStar</h1>

<p><strong>A native C++20 3D spatial audio music player for Android, powered by a modular 128/256-tap Diffuse-Field Equalized HRTF binaural engine, Google Oboe, and downloadable acoustic extensions.</strong></p>

<p>
  <a href="https://github.com/SniperOfTDM/ArbitalStar/releases/latest"><strong>Download APK</strong></a>
  &nbsp;·&nbsp;
  <a href="#what-you-get">Features</a>
  &nbsp;·&nbsp;
  <a href="#inside-the-c20-audio-engine">DSP Engine</a>
  &nbsp;·&nbsp;
  <a href="#roadmap">Roadmap</a>
  &nbsp;·&nbsp;
  <a href="#build-from-source">Build from Source</a>
</p>

<p>
  <a href="https://gitlab.com/botayewalyhan95/arbitalstar/-/pipelines"><img src="https://gitlab.com/botayewalyhan95/arbitalstar/badges/main/pipeline.svg?style=flat-square&key_text=CI" alt="CI" /></a>
  <img src="https://img.shields.io/badge/Android-8.0%2B%20(API%2026)-3DDC84?style=flat-square&logo=android&logoColor=white" alt="Android 8.0+" />
  <img src="https://img.shields.io/badge/Kotlin-Jetpack%20Compose-7F52FF?style=flat-square&logo=kotlin&logoColor=white" alt="Kotlin & Jetpack Compose" />
  <img src="https://img.shields.io/badge/DSP-C%2B%2B20%20%C2%B7%20Oboe-00599C?style=flat-square&logo=cplusplus&logoColor=white" alt="C++20 & Google Oboe" />
  <a href="LICENSE"><img src="https://img.shields.io/badge/License-GPL--3.0-blue?style=flat-square" alt="GPL-3.0 License" /></a>
</p>

<br />
<img src="docs/screenshots/hero-showcase.png" alt="ArbitalStar UI Showcase — Rotary Wheel, Now Playing, 8D KEMAR Spatial Stage, and 5-Band Equalizer" width="100%" />

</div>

> [!TIP]
> **Want to try it on your phone right now?** Grab the latest APK from [GitHub Releases](https://github.com/SniperOfTDM/ArbitalStar/releases/latest) — headphones recommended for full 3D binaural immersion.
>
> **Here for the audio code?** Jump straight to [Inside the C++20 Audio Engine](#inside-the-c20-audio-engine) or browse [`app/src/main/cpp/`](app/src/main/cpp/).

---

## What You Get

Most Android music players rely on stock `MediaPlayer` / `AudioEffect` wrappers that barely widen stereo. **ArbitalStar** replaces the entire playback path with a custom real-time C++20 DSP graph paired with a tactile Jetpack Compose interface.

<table>
  <tr>
    <td width="290" align="center" valign="middle">
      <img src="docs/screenshots/spatial-demo.gif" alt="ArbitalStar 8D KEMAR Spatial Stage Live Demo" width="260" /><br />
      <sub><b>Live 8D KEMAR Stage</b> · 3D Flight Path &amp; Elevation</sub>
    </td>
    <td valign="middle">
      <ul>
        <li><strong>Modular 128/256-Tap HRTF Extensions &amp; Blind 5-Head Setup Wizard</strong> — Ships lightweight &amp; F-Droid clean with built-in <strong>MIT KEMAR (DF-EQ)</strong>, plus an opt-in <a href="https://github.com/SniperOfTDM/arbital-extensions"><strong>Extensions Store</strong></a> (SHA-256 verified, custom repo URL &amp; local <code>.bin</code> import) featuring full-resolution 256-tap studio &amp; human HRTFs (<em>Neumann KU100</em>, <em>TU-Berlin FABIAN Torso</em>, <em>B&amp;K HATS</em>, <em>16 HUTUBS</em> &amp; <em>8 SONICOM</em> humans). Audition all 5 blind with brand names hidden, star favorites, or match your ears with the <strong>10-Step 5-Dot Ping Game</strong> &amp; <strong>HUTUBS KNN Matcher</strong>.</li>
        <li><strong>True 3D Binaural Soundstage &amp; Pro Acoustic Tuner</strong> — Place audio anywhere around your head on a 2D azimuth/distance stage with a dedicated vertical altitude rail, instant snap presets (<em>Front, Left, Right, Behind, Overhead, Below</em>), hold-to-compare stereo A/B bypass, optional <strong>Bass Anchor (&lt;100 Hz)</strong>, continuous <em>Virtual Speaker Width</em> (<code>0°–60°</code>), <em>Room Size</em>, and <em>Wall Brightness</em> controls.</li>
        <li><strong>Spatial Choreographies &amp; Gyro Lock</strong> — Animate sound sources smoothly along <em>Orbit</em>, <em>Dome Flyover</em>, <em>Figure-8</em>, <em>3D Helix</em>, <em>Random 3D</em>, or anchor the soundstage in physical space with <em>Gyro Lock</em>.</li>
        <li><strong>Glass-Clay UI, Rotary Wheel &amp; 4 Playing Bar Styles</strong> — Adaptive artwork-driven color palettes (<code>AndroidX Palette</code>), haptic-tuned Glass-Clay controls, rotary wheel navigation, 4 selectable Now Playing scrubbers (<em>Classic, Liquid Wave, Studio Meter, Adaptive Waveform</em>) with floating scrub timestamps and persistent parallel background track-bar parsing, synced lyrics, and a quick queue peek sheet.</li>
        <li><strong>Native Sound Tuning, Community AutoEQ &amp; Audio Glaze</strong> — Real-time C++20 varispeed resampling (plus one-tap <em>Slowed + 8D</em>), L/R balance, 5-band RBJ peaking biquad EQ with a live response curve, 32-bar spectrum visualizer, built-in + <strong>36 community AutoEQ headphone profiles</strong> &amp; <strong>6 curated 3D soundstage presets</strong>, ReplayGain-style RMS loudness normalization, and toggleable <strong>Audio Glaze</strong> soft-knee mastering.</li>
        <li><strong>Offline-First Local Library &amp; Transparent Network Use</strong> — Fast Room-backed local audio library with codec/bitrate telemetry, track details, and tag editing. Zero accounts, zero analytics, and zero trackers. The <code>INTERNET</code> permission is used <em>only</em> for optional user-triggered features: synced lyrics from <a href="https://lrclib.net">LRCLIB</a>, artist portraits via Deezer's public search API, cover search via iTunes, and opt-in HRTF/EQ packs from <a href="https://github.com/SniperOfTDM/arbital-extensions"><code>arbital-extensions</code></a> (or your own custom URL).</li>
      </ul>
    </td>
  </tr>
</table>

<table>
  <tr>
    <td align="center"><img src="docs/screenshots/wheel.png" alt="Tactile Rotary Wheel" width="180" /><br /><sub><b>Rotary Wheel</b><br />Glass-Clay Navigation</sub></td>
    <td align="center"><img src="docs/screenshots/player.png" alt="Now Playing & Waveform" width="180" /><br /><sub><b>Now Playing</b><br />Waveform &amp; Codec Pill</sub></td>
    <td align="center"><img src="docs/screenshots/lyrics.png" alt="Synced Lyrics" width="180" /><br /><sub><b>Synced Lyrics</b><br />Live Frosted Overlay</sub></td>
    <td align="center"><img src="docs/screenshots/spatial.png" alt="8D Audio KEMAR HRTF Stage" width="180" /><br /><sub><b>8D KEMAR Stage</b><br />3D Flight Paths &amp; Altitude</sub></td>
    <td align="center"><img src="docs/screenshots/equalizer.png" alt="5-Band RBJ Peaking Equalizer & AutoEQ" width="180" /><br /><sub><b>5-Band DSP EQ</b><br />Response Curve &amp; AutoEQ</sub></td>
  </tr>
</table>

---

## Inside the C++20 Audio Engine

ArbitalStar runs an end-to-end native C++20 playback and DSP pipeline (`arbiter` namespace) executing in 32-bit floating-point stereo at 48 kHz directly inside Google Oboe's real-time audio callback.

<div align="center">
  <picture>
    <source media="(prefers-color-scheme: dark)" srcset="docs/assets/dsp-pipeline-dark.svg" />
    <source media="(prefers-color-scheme: light)" srcset="docs/assets/dsp-pipeline-light.svg" />
    <img src="docs/assets/dsp-pipeline-dark.svg" alt="ArbitalStar Native C++20 DSP Pipeline" width="100%" />
  </picture>
</div>

### Signal Chain Breakdown

| Stage | Component | Implementation Details |
| :--- | :--- | :--- |
| **Decode** | [`MediaCodecDecoder`](app/src/main/cpp/player/MediaCodecDecoder.cpp) | Native Android NDK `AMediaCodec` file decoding directly to PCM |
| **Buffer & Speed** | [`RingAudioBuffer`](app/src/main/cpp/player/RingAudioBuffer.cpp) | Lock-free ring buffer + pre-allocated 8,192-frame varispeed resampler cache |
| **1 · Gain** | [`GainNode`](app/src/main/cpp/dsp/dynamics/GainNode.h) | 15 ms exponentially smoothed master volume & L/R stereo balance |
| **2 · EQ** | [`EqualizerNode`](app/src/main/cpp/dsp/eq/EqualizerNode.cpp) | 5-band stereo peaking biquads (`60`, `230`, `910`, `3,600`, `14,000 Hz`) with atomic dirty-mask updates |
| **3 · 3D Spatial** | [`SpatializerNode`](app/src/main/cpp/dsp/spatial/SpatializerNode.cpp) | **True Dual-Source Stereo Binaural** (`0°–60°` *Wide 3D* / *Point 8D*), variable **128/256-tap** lock-free hot-swappable DF-EQ HRTFs (built-in **MIT KEMAR** + external **KU100 / FABIAN / B&amp;K HATS / HUTUBS / SONICOM**), optional **&lt;100 Hz Bass Anchor**, **4-Tap Room Externalizer** (*Dry / Studio / Hall* + *Size* &amp; *Damping*), 5 ear profiles (`XS–XL`) &amp; elevation cues |
| **4 · Loudness** | [`NormalizerNode`](app/src/main/cpp/dsp/dynamics/NormalizerNode.h) | Real-time RMS envelope tracker (`-13.5 dBFS` target, noise-gated, `-7` to `+6.6 dB` bounded gain) |
| **5 · Limiter** | [`Limiter`](app/src/main/cpp/dsp/dynamics/Limiter.h) | Zero-overshoot `0.18 ms` attack limiter + **Audio Glaze** (`18 Hz` subsonic HPF, `175 ms` release, `tanh` soft-knee) |
| **Output** | [`OboeAudioPlayer`](app/src/main/cpp/player/OboeAudioPlayer.cpp) | Google Oboe `Float32` stream: `Exclusive LowLatency` → `Shared LowLatency` → `Shared` fallback + auto-reopen |

### Why It Sounds Clean & Click-Free

- **Allocation-Free 4-Neighbor HRTF Interpolation &amp; Hot-Swapping** — [`HrtfDatabase`](app/src/main/cpp/dsp/spatial/HrtfDatabase.h) loads both the built-in 710-direction MIT KEMAR dataset (128-tap @ 48 kHz) and external 128/256-tap `.bin` extension packs into a double-buffered atomic slot, blending the 4 nearest HRIRs via inverse-distance weighting with zero audio-thread allocations.
- **Doubled-History Linear 128/256-Tap FIR + C0 Crossfading** — `SpatializerNode` mirrors up to 256 samples of history into a contiguous 512-float ring so time-reversed HRIR dot products run linearly without modulo branching, seamlessly crossfading across 128↔256-tap head switches and orb motion with zero zipper noise.
- **Bluetooth-Safe Motion Smoothing** — 3D Cartesian coordinates are smoothed per sub-block to prevent stair-stepping artifacts during large Bluetooth A2DP callback bursts.
- **Psychoacoustic Vertical Depth (*Enhanced Elevation*)** — Combines fixed-pole parallel bandpass elevation cues (`8 kHz` Blauert overhead presence + `260 Hz` chest/floor body), a damped `~0.85 ms` shoulder bounce ring, and early acoustic room reflections for convincing overhead and below-head localization.
- **Audio Glaze Mastering Ceiling** — Toggleable `18 Hz` high-pass DC blocker strips subsonic mud before a lowered soft-knee limiter and `tanh` ceiling, keeping bass-heavy tracks warm and crackle-free even when stacking EQ + spatial boost.
- **Strict Real-Time Thread Discipline** — All UI parameters (position, EQ gains, speed, balance, toggles) cross JNI via `std::atomic` lock-free primitives; no mutexes or heap allocations ever block `onAudioReady`.

### Objective Measurements & Verification

<div align="center">
  <img src="docs/benchmarks/kemar-itd-ild.svg" alt="Measured MIT KEMAR ITD and ILD across horizontal azimuth" width="100%" />
</div>

- **Measured Binaural Cues &amp; Studio-Flat DF-EQ (48 kHz):** Minimum-phase Diffuse-Field Equalization removes raw `+16 dB` ear-canal treble glare on headphones while preserving full directional ITD/ILD cues (**MIT KEMAR DF-EQ built-in:** `-0.7 dB` @ `3 kHz`, `+729.2 µs` / `+12.1 dB` at `+90°` R; **External 256-tap packs on [`arbital-extensions`](https://github.com/SniperOfTDM/arbital-extensions):** **FABIAN Torso** `729.2 µs` / `+17.17 dB`, **B&amp;K HATS** `791.7 µs` / `+14.78 dB`, **KU100 Full** `770.8 µs` / `+13.43 dB`, **16 HUTUBS** &amp; **8 SONICOM** human datasets).
- **Real-Time Guarantees Verified in CI:** Every push runs our 14-test C++20 host suite (`dsp_tests/`) under **Release** (global `operator new` audio-thread trap asserting **`0` heap allocations** across the 5-node DSP graph; `dsp_bench` measuring low single-digit buffer budget usage with **`0` overruns** across 10,000 blocks), **AddressSanitizer + UBSan**, and **ThreadSanitizer** (concurrent UI-writer + seek-clear + audio-reader race stress tests).
- **Blind 5-Head Setup Wizard &amp; Real Human Ear Calibration:** Compare 5 studio &amp; human heads blind without brand bias, run the **SONICOM 10-Step 5-Dot Directional Ping Game** to pinpoint your perceptual archetype, match your ear geometry via **HUTUBS KNN**, or fine-tune 5 pinna scales (**`XS 1.20x`** – **`XL 0.84x`**, Middlebrooks 1999).
- **Hardware Tested &amp; Known Limits:** Tuned and validated primarily on **Apple AirPods Pro 2** (Bluetooth AAC burst smoothing, Stereo A/B tonal checks, and *Natural* vs. *Enhanced Elevation*). Personal HRTF accuracy improves dramatically once you run the Blind 5-Head Wizard or SONICOM/HUTUBS calibrators with your own headphones.

---

## Roadmap

- [x] Modular **128/256-tap** DF-EQ HRTF engine with built-in **MIT KEMAR** (100% F-Droid clean) + opt-in **[`arbital-extensions`](https://github.com/SniperOfTDM/arbital-extensions)** store (**KU100, FABIAN Torso, B&amp;K HATS, 16 HUTUBS, 8 SONICOM**) &amp; local `.bin` import
- [x] **Blind 5-Head Setup Wizard**, **SONICOM 10-Step 5-Dot Ping Game**, **HUTUBS Visual KNN Ear Matcher** &amp; 5-size pinna scaling (`XS–XL`)
- [x] Interactive 3D spatial stage, Pro Acoustic Tuner (*Virtual Speaker Width, Room Size, Wall Brightness*), optional **&lt;100 Hz Bass Anchor**, choreographies &amp; Gyro Lock
- [x] Sample-accurate dual-slot gapless playback engine, wait-free monotonic SPSC ring buffer &amp; DAC sample-rate pitch matching
- [x] 5-band RBJ peaking EQ, 36 community AutoEQ headphone profiles, 6 curated 3D soundstage presets, varispeed resampling, soft-knee RMS normalizer &amp; Audio Glaze limiter
- [x] Glass-Clay Jetpack Compose UI, rotary wheel, 4 playing-bar styles with persistent background waveform parsing, synced lyrics &amp; 3-step first-run guide
- [x] 14 host-side C++20 DSP tests with zero-allocation audio-thread trap, ASan/UBSan/TSan &amp; ITD/ILD + callback budget benchmark in CI
- [ ] Direct raw `.sofa` parser on-device (no offline `.bin` conversion needed)
- [ ] Parametric EQ with unlimited custom bands
- [ ] F-Droid main repo inclusion *(MR `!61935` passing 9/9 CI checks)*

---

## Install or Build

### Option 1 — Install APK (End Users)
1. Download the latest `ArbitalStar-*.apk` from [**GitHub Releases**](https://github.com/SniperOfTDM/ArbitalStar/releases/latest).
2. Open the APK on Android 8.0+ (API 26+) and allow installation from your browser/file manager.
3. Plug in headphones or connect Bluetooth earbuds, open **Spatial**, and enable HRTF.

### Option 2 — Build from Source (Developers)

<details>
<summary><strong>Build prerequisites &amp; Gradle commands</strong></summary>

#### Prerequisites
- **Android Studio** (recent Ladybug/Meerkat or newer) or Android SDK command-line tools
- **JDK 17+**
- **Android NDK** + **CMake `3.22.1`** (installed via Android SDK Manager)

#### Clone & Build
```bash
git clone https://github.com/SniperOfTDM/ArbitalStar.git
cd ArbitalStar

# Build debug APK
./gradlew assembleDebug

# Build minified release APK (R8 enabled)
./gradlew assembleRelease

# Run host-side C++20 DSP unit tests (no Android device required)
cmake -S dsp_tests -B dsp_tests/build && cmake --build dsp_tests/build && ctest --test-dir dsp_tests/build --output-on-failure
```

APKs are output under `app/build/outputs/apk/`.

</details>

<details>
<summary><strong>Project structure</strong></summary>

```text
app/src/main/
├── assets/hrtf/
│   └── kemar_full.bin               # 710-direction MIT KEMAR HRIR table (128-tap, 48 kHz)
├── cpp/
│   ├── dsp/
│   │   ├── DspChain.h               # Composable real-time audio processor graph
│   │   ├── dynamics/                # GainNode, NormalizerNode, Limiter (+ Audio Glaze)
│   │   ├── eq/                      # BiquadFilter & 5-band EqualizerNode
│   │   └── spatial/                 # HrtfDatabase & SpatializerNode (128-tap KEMAR FIR)
│   ├── jni/SpatialEngineBridge.cpp  # Lock-free Kotlin <-> C++20 JNI bridge
│   └── player/                      # MediaCodecDecoder, RingAudioBuffer, OboeAudioPlayer
└── java/com/sniperoftdm/arbitalstar/
    ├── engine/                      # Spatial engine, choreography & gyro sensor tracker
    ├── playback/                    # Playback service & MediaSession integration
    ├── queue/                       # Queue manager & playback checkpoint persistence
    └── ui/                          # Glass-Clay Compose UI (Player, Spatial, EQ, Wheel, Library)
```

</details>

<details>
<summary><strong>Third-party licenses &amp; attributions</strong></summary>

ArbitalStar builds on outstanding open audio research and libraries. Full notices are preserved in [`THIRD_PARTY_LICENSES.md`](THIRD_PARTY_LICENSES.md):

- **MIT Media Lab KEMAR HRTF Dataset** — Bill Gardner & Keith Martin (1994)
- **Google Oboe** — Apache License 2.0
- **AndroidX Room & Kotlin Coroutines** — Apache License 2.0

</details>

---

## Contributing & Feedback

Found an audio glitch on specific headphones or Bluetooth codecs, or have an idea for the DSP engine?
- [Report a Bug](https://github.com/SniperOfTDM/ArbitalStar/issues/new?template=bug_report.yml) *(includes fields for device, Android version & headphones)*
- [Request a Feature](https://github.com/SniperOfTDM/ArbitalStar/issues/new?template=feature_request.yml)
- Read [`CONTRIBUTING.md`](CONTRIBUTING.md) before opening a pull request.

## License

ArbitalStar is free software licensed under the **GNU General Public License v3.0** — see [`LICENSE`](LICENSE) for details.
