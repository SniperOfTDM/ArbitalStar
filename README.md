<div align="center">

<img src="app/src/main/res/drawable-nodpi/icon.png" alt="ArbitalStar icon" width="88" />

<h1>ArbitalStar</h1>

<p>An open-source Android music player built around a native C++20 binaural HRTF audio engine and Google Oboe.</p>

<p>
  <a href="https://github.com/SniperOfTDM/ArbitalStar/releases/latest"><strong>Download APK</strong></a>
  &nbsp;|&nbsp;
  <a href="#interface">Interface</a>
  &nbsp;|&nbsp;
  <a href="#audio-engine">Audio Engine</a>
  &nbsp;|&nbsp;
  <a href="#roadmap">Roadmap</a>
  &nbsp;|&nbsp;
  <a href="#build-from-source">Build</a>
</p>

<p>
  <a href="https://gitlab.com/botayewalyhan95/arbitalstar/-/pipelines"><img src="https://gitlab.com/botayewalyhan95/arbitalstar/badges/main/pipeline.svg?style=flat-square&key_text=CI" alt="CI" /></a>
  <img src="https://img.shields.io/badge/Android-8.0%2B%20(API%2026)-3DDC84?style=flat-square&logo=android&logoColor=white" alt="Android 8.0+" />
  <img src="https://img.shields.io/badge/UI-Jetpack%20Compose-7F52FF?style=flat-square&logo=kotlin&logoColor=white" alt="Jetpack Compose" />
  <img src="https://img.shields.io/badge/DSP-C%2B%2B20%20%2F%20Oboe-00599C?style=flat-square&logo=cplusplus&logoColor=white" alt="C++20 and Google Oboe" />
  <a href="LICENSE"><img src="https://img.shields.io/badge/License-GPL--3.0-blue?style=flat-square" alt="GPL-3.0 License" /></a>
</p>

<br />
<img src="docs/screenshots/hero-showcase.png" alt="ArbitalStar Glass-Clay UI: Navigation Wheel, Now Playing, 8D Spatial Stage, and 5-Band Equalizer" width="100%" />

</div>

ArbitalStar decodes local audio with Android's NDK `AMediaCodec`, runs its own 32-bit float DSP graph at 48 kHz in C++20, and outputs straight through Google Oboe. Headphones are recommended for the 3D binaural stage, though there is a speaker preview toggle if you just want to test the controls.

Download the latest signed APK from [GitHub Releases](https://github.com/SniperOfTDM/ArbitalStar/releases/latest), or check [`app/src/main/cpp/`](app/src/main/cpp/) if you are mainly here for the native audio code.

## Features

<table>
  <tr>
    <td width="275" align="center" valign="middle">
      <img src="docs/screenshots/spatial-demo.gif" alt="8D Spatial stage live demo" width="250" /><br />
      <sub>8D stage with live orbit and elevation rail</sub>
    </td>
    <td valign="middle">
      <p><strong>Spatial audio and HRTF packs</strong></p>
      <ul>
        <li>Ships with built-in MIT KEMAR (710 measured directions, 128-tap diffuse-field equalized) so the base APK stays small and F-Droid clean.</li>
        <li>Optional <a href="https://github.com/SniperOfTDM/arbital-extensions">Extensions Store</a> adds SHA-256 verified 256-tap packs (Neumann KU100, TU-Berlin FABIAN Torso, B&amp;K HATS, 16 HUTUBS, and 8 SONICOM human heads), plus custom repo URLs and local <code>.bin</code> import.</li>
        <li>Includes a blind 5-head comparison wizard, a 10-step SONICOM directional ping test, HUTUBS KNN ear matching, and 5 pinna scale presets (<code>XS</code> to <code>XL</code>).</li>
        <li>Place sound manually on the azimuth/distance pad and vertical altitude rail, pick a flight path (Orbit, Dome Flyover, Figure-8, 3D Helix, Random 3D), or lock position to your phone's gyroscope.</li>
        <li>Hold Stereo A/B at any time to compare against raw stereo, and tune virtual speaker width (<code>0°</code> to <code>60°</code>), <code>&lt;100 Hz</code> bass anchor, room mode, size, and wall damping inside the Pro Acoustic Tuner.</li>
      </ul>
      <p><strong>Playback, EQ, and local library</strong></p>
      <ul>
        <li>Dual-slot gapless playback, real-time C++20 varispeed (with a one-tap Slowed + 8D preset), L/R balance, RMS loudness normalization, and a toggleable Audio Glaze soft-knee limiter.</li>
        <li>5-band RBJ peaking EQ with a live response curve, 32-bar spectrum view, 36 AutoEQ headphone profiles, and 6 soundstage presets.</li>
        <li>Offline Room-backed library for songs, albums, artists, playlists, and folders, with tag editing, codec/bitrate badge, synced lyrics, and persistent background waveform bar caching.</li>
      </ul>
    </td>
  </tr>
</table>

## Interface

ArbitalStar supports two full themes that you can flip between at any time from the Settings hub:

1. **Glass-Clay**: Smoked dark glass cards with directional specular rims, warm ivory active controls, ambient album-art gradients, and a curved orbital navigation wheel.
2. **Liquid Glass**: Pure OLED black background, frosted backdrop refraction on floating controls and wheel tiles, dynamic accent colors with automatic light/dark foreground contrast, and an optional 5-tab floating bottom navigation bar.

<div align="center">
  <img src="docs/screenshots/liquid-showcase.png" alt="ArbitalStar Liquid Glass mode on OLED black: Frosted Wheel, Settings Hub, 8D Spatial Stage, and Equalizer" width="100%" />
  <br />
  <sub>Liquid Glass mode on OLED black (Frosted Wheel, Settings Hub, 8D Stage, 5-Band EQ)</sub>
</div>

<br />

<table>
  <tr>
    <td align="center"><img src="docs/screenshots/player.png" alt="Now Playing" width="165" /><br /><sub>Now Playing</sub></td>
    <td align="center"><img src="docs/screenshots/lyrics.png" alt="Synced Lyrics" width="165" /><br /><sub>Synced Lyrics</sub></td>
    <td align="center"><img src="docs/screenshots/library.png" alt="Library" width="165" /><br /><sub>Library</sub></td>
    <td align="center"><img src="docs/screenshots/settings.png" alt="Settings Hub" width="165" /><br /><sub>Settings Hub</sub></td>
    <td align="center"><img src="docs/screenshots/equalizer.png" alt="Equalizer" width="165" /><br /><sub>5-Band EQ</sub></td>
  </tr>
</table>

### Privacy and network access

There are no accounts, analytics, or crash trackers. The `INTERNET` permission is only used when you explicitly trigger a network feature:

- Synced lyrics lookup via [LRCLIB](https://lrclib.net)
- Artist portraits via Deezer's public search endpoint and cover search via iTunes
- Opt-in HRTF/AutoEQ downloads from [`arbital-extensions`](https://github.com/SniperOfTDM/arbital-extensions) or a custom URL
- Optional GitHub Releases update checks in the `github` build flavor (compiled out completely in the `fdroid` flavor)

## Audio Engine

Everything from file decode to final limiting runs in C++20 (`arbiter` namespace) as 32-bit float stereo at 48 kHz inside Oboe's real-time callback.

<div align="center">
  <picture>
    <source media="(prefers-color-scheme: dark)" srcset="docs/assets/dsp-pipeline-dark.svg" />
    <source media="(prefers-color-scheme: light)" srcset="docs/assets/dsp-pipeline-light.svg" />
    <img src="docs/assets/dsp-pipeline-dark.svg" alt="ArbitalStar C++20 DSP Pipeline" width="100%" />
  </picture>
</div>

| Stage | Source | What it does |
| :--- | :--- | :--- |
| Decode | [`MediaCodecDecoder.cpp`](app/src/main/cpp/player/MediaCodecDecoder.cpp) | Decodes local tracks via NDK `AMediaCodec` straight to PCM |
| Buffer & Speed | [`RingAudioBuffer.cpp`](app/src/main/cpp/player/RingAudioBuffer.cpp) | Wait-free monotonic SPSC ring buffer with an 8,192-frame varispeed resampler cache and dual-slot gapless handoff |
| Gain | [`GainNode.h`](app/src/main/cpp/dsp/dynamics/GainNode.h) | 15 ms exponentially smoothed master gain and L/R balance |
| Equalizer | [`EqualizerNode.cpp`](app/src/main/cpp/dsp/eq/EqualizerNode.cpp) | 5-band stereo RBJ peaking biquads (`60`, `230`, `910`, `3600`, `14000 Hz`) updated via an atomic dirty mask |
| Spatializer | [`SpatializerNode.cpp`](app/src/main/cpp/dsp/spatial/SpatializerNode.cpp) | Dual-source stereo binaural (`0°` to `60°`), 128/256-tap DF-EQ HRTF FIR convolution, optional `<100 Hz` bass anchor, 4-tap early room reflections, pinna scaling, and elevation filters |
| Normalizer | [`NormalizerNode.h`](app/src/main/cpp/dsp/dynamics/NormalizerNode.h) | Real-time RMS envelope tracker targeting `-13.5 dBFS` with a noise gate and `-7` to `+6.6 dB` bounds |
| Limiter | [`Limiter.h`](app/src/main/cpp/dsp/dynamics/Limiter.h) | `0.18 ms` attack limiter plus optional Audio Glaze (`18 Hz` HPF, `175 ms` release, `tanh` soft knee) |
| Output | [`OboeAudioPlayer.cpp`](app/src/main/cpp/player/OboeAudioPlayer.cpp) | Google Oboe `Float32` stream (`Exclusive LowLatency` -> `Shared LowLatency` -> `Shared`) with automatic stream reopen |

### Implementation notes

- **Double-buffered HRTF loading**: [`HrtfDatabase.h`](app/src/main/cpp/dsp/spatial/HrtfDatabase.h) keeps built-in KEMAR and external 128/256-tap `.bin` packs in a double-buffered atomic slot and blends the 4 nearest HRIRs using inverse-distance weighting. No heap allocations happen on the audio thread.
- **Linear FIR convolution**: `SpatializerNode` mirrors up to 256 history samples into a contiguous 512-float buffer so time-reversed HRIR dot products run without modulo branching, and crossfades smoothly when moving the source or hot-swapping between 128-tap and 256-tap heads.
- **Bluetooth burst smoothing**: 3D Cartesian coordinates are slewed per sub-block to avoid audible stepping when A2DP sends large callback bursts.
- **Elevation cues**: Enhanced Elevation adds fixed-pole bandpass cues (`8 kHz` overhead presence and `260 Hz` chest body), an `~0.85 ms` shoulder bounce delay, and early room taps.
- **Lock-free JNI**: All UI controls write to `std::atomic` fields over JNI. Nothing takes a mutex or allocates inside `onAudioReady`.

### Measurements and CI checks

<div align="center">
  <img src="docs/benchmarks/kemar-itd-ild.svg" alt="Measured MIT KEMAR ITD and ILD across azimuth" width="100%" />
</div>

Minimum-phase diffuse-field equalization removes the `+16 dB` ear-canal resonance from raw dummy-head recordings while keeping interaural time and level cues intact. At `+90°` right (48 kHz), built-in MIT KEMAR measures `+729.2 µs` ITD and `+12.1 dB` ILD (`-0.7 dB` at `3 kHz`). The external 256-tap packs in `arbital-extensions` measure `729.2 µs / +17.17 dB` (FABIAN Torso), `791.7 µs / +14.78 dB` (B&K HATS), and `770.8 µs / +13.43 dB` (KU100 Full).

Every commit runs 14 host-side C++20 tests in `dsp_tests/` across three builds:

1. **Release**: traps global `operator new` on the audio path to verify `0` heap allocations across the 5-node graph, plus `dsp_bench` over 10,000 audio blocks (`0` overruns).
2. **ASan + UBSan**: checks memory bounds and undefined behavior.
3. **TSan**: stresses concurrent UI parameter writes, seek clears, and audio reads.

Most listening checks were done on Apple AirPods Pro 2 over Bluetooth AAC. Because ear shape varies a lot from person to person, running the Blind 5-Head Wizard or SONICOM/HUTUBS calibrators with your own headphones makes a noticeable difference over the default KEMAR head.

## Roadmap

- [x] 128/256-tap DF-EQ HRTF engine with built-in MIT KEMAR, opt-in `arbital-extensions` store, and local `.bin` import
- [x] Blind 5-head wizard, SONICOM 10-step ping test, HUTUBS KNN ear matcher, and 5 pinna scales (`XS` to `XL`)
- [x] Interactive 3D stage, Pro Acoustic Tuner (width, room, wall damping, bass anchor), flight paths, and Gyro Lock
- [x] Dual-slot gapless playback, wait-free SPSC ring buffer, and DAC sample-rate pitch matching
- [x] 5-band RBJ peaking EQ, 36 AutoEQ profiles, 6 soundstage presets, varispeed, RMS normalizer, and Audio Glaze
- [x] Dual UI modes (Glass-Clay and OLED Liquid Glass), rotary wheel, floating nav bar, Settings Hub, synced lyrics, and persistent waveform bars
- [x] Split `github` (with in-app GitHub Releases updater) and `fdroid` build flavors
- [x] 14 host-side C++20 DSP tests with allocation trap, ASan/UBSan/TSan, and callback benchmark in CI
- [ ] AirPods head gestures and dynamic head-tracking spatial audio
- [ ] Direct on-device `.sofa` loader (no `.bin` pre-conversion)
- [ ] Parametric EQ with custom bands
- [ ] F-Droid main repository inclusion (MR `!61935`)

## Install or Build

### Install APK

1. Download `ArbitalStar-*.apk` from [GitHub Releases](https://github.com/SniperOfTDM/ArbitalStar/releases/latest) on Android 8.0+ (API 26+).
2. Allow installing from your browser or file manager.
3. Connect headphones or earbuds, open **8D Audio**, and switch from Stereo to HRTF.

### Build from Source

<details>
<summary>Gradle commands and prerequisites</summary>

Requires JDK 17+, Android SDK, Android NDK, and CMake `3.22.1`.

```bash
git clone https://github.com/SniperOfTDM/ArbitalStar.git
cd ArbitalStar

# Debug APK (github flavor, includes in-app updater)
./gradlew :app:assembleGithubDebug

# Minified R8 release APK (github flavor)
./gradlew :app:assembleGithubRelease

# F-Droid clean release APK (no self-updater or REQUEST_INSTALL_PACKAGES)
./gradlew :app:assembleFdroidRelease

# Host-side C++20 DSP tests (no Android device needed)
cmake -S dsp_tests -B dsp_tests/build && cmake --build dsp_tests/build && ctest --test-dir dsp_tests/build --output-on-failure
```

Release signing reads `keystore.properties` at the repo root or `ARBITALSTAR_KEYSTORE_*` environment variables. APKs are written under `app/build/outputs/apk/`.

</details>

<details>
<summary>Project structure</summary>

```text
app/src/main/
├── assets/hrtf/
│   └── kemar_full.bin               # Built-in 710-dir MIT KEMAR HRIR table (128-tap, 48 kHz)
├── cpp/
│   ├── dsp/
│   │   ├── DspChain.h               # Real-time audio node graph
│   │   ├── dynamics/                # GainNode, NormalizerNode, Limiter + Audio Glaze
│   │   ├── eq/                      # BiquadFilter and 5-band EqualizerNode
│   │   └── spatial/                 # HrtfDatabase and SpatializerNode (128/256-tap FIR)
│   ├── jni/SpatialEngineBridge.cpp  # Lock-free Kotlin <-> C++20 JNI bridge
│   └── player/                      # MediaCodecDecoder, RingAudioBuffer, OboeAudioPlayer
└── java/com/sniperoftdm/arbitalstar/
    ├── app/                         # Settings store, extensions manager, artwork loader, updater
    ├── engine/                      # Spatial engine, flight paths, gyro sensor tracker
    ├── library/                     # Room database and MediaStore scanner
    ├── playback/                    # Foreground playback service and MediaSession
    ├── queue/                       # Queue manager and checkpoint persistence
    └── ui/                          # Compose UI (Player, Wheel, Library, Spatial, EQ, Settings)
```

</details>

<details>
<summary>Third-party notices</summary>

Full license texts live in [`THIRD_PARTY_LICENSES.md`](THIRD_PARTY_LICENSES.md):

- MIT Media Lab KEMAR HRTF Dataset (Bill Gardner and Keith Martin, 1994)
- Google Oboe (Apache 2.0)
- AndroidX Room and Kotlin Coroutines (Apache 2.0)
- Plus Jakarta Sans (SIL OFL 1.1)

</details>

## Feedback and License

If you hit an audio glitch on specific headphones or Bluetooth codecs, open a [bug report](https://github.com/SniperOfTDM/ArbitalStar/issues/new?template=bug_report.yml) with your device, Android version, and headphones. Feature ideas can go in [feature requests](https://github.com/SniperOfTDM/ArbitalStar/issues/new?template=feature_request.yml), and pull request guidelines are in [`CONTRIBUTING.md`](CONTRIBUTING.md).

Licensed under the **GNU General Public License v3.0**. See [`LICENSE`](LICENSE).
