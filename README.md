<div align="center">

<img src="app/src/main/res/drawable-nodpi/icon.png" alt="ArbitalStar icon" width="88" />

<h1>ArbitalStar</h1>

<p>An open-source Android music player built around a native C++20 binaural HRTF audio engine and Google Oboe.</p>

<p>
  <a href="https://github.com/SniperOfTDM/ArbitalStar/releases/latest"><strong>Download APK</strong></a>
  &nbsp;|&nbsp;
  <a href="#whats-new-in-v156-qp-near-zero-jitter"><strong>What's New</strong></a>
  &nbsp;|&nbsp;
  <a href="#demo-video"><strong>Watch Demo</strong></a>
  &nbsp;|&nbsp;
  <a href="#interface">Themes</a>
  &nbsp;|&nbsp;
  <a href="#screen-guide">Screen Guide</a>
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
  <a href="https://youtu.be/vieMrvneQGQ"><img src="https://img.shields.io/badge/Demo-Watch%208D%20Video-FF0000?style=flat-square&logo=youtube&logoColor=white" alt="Watch 8D Demo on YouTube" /></a>
</p>

<br />
<img src="docs/screenshots/hero-showcase.png" alt="ArbitalStar Glass-Clay UI: Navigation Wheel, Settings Hub, Now Playing, 8D Spatial Stage, and 5-Band Equalizer" width="100%" />

</div>

ArbitalStar decodes local audio with Android's NDK `AMediaCodec`, runs its own 32-bit float DSP graph at 48 kHz in C++20, and outputs straight through Google Oboe. Headphones are recommended for the 3D binaural stage, though there is a speaker preview toggle if you just want to test the controls.

Download the latest signed APK from [GitHub Releases](https://github.com/SniperOfTDM/ArbitalStar/releases/latest), or check [`app/src/main/cpp/`](app/src/main/cpp/) if you are mainly here for the native audio code.

## What's New in v1.5.6-qp (Near-Zero Jitter)

The latest [**v1.5.6-qp Quality Pass**](https://github.com/SniperOfTDM/ArbitalStar/releases/tag/v1.5.6-qp) re-engineers the real-time 3D spatial pipeline for **near-zero callback jitter**, comb-free motion, and zero audio-thread HRIR stalls — with zero new bloat or dependencies:

- **Near-zero callback jitter (21.9× lower tail latency)**: Offloaded all HRIR interpolation off Oboe's audio thread to a dedicated `HrirRenderWorker` with a wait-free 3-slot atomic triple buffer, O(1) `2°×2°` lookup grid, ARM NEON 4-wide FMA dot products, and precomputed 5.33 ms Hann micro-fades. Under a continuous 360°/s 3D orbit (256 frames @ 48 kHz), callback **p99.9 dropped from `4,898.8 µs` (91.9% budget, 2 overruns) to `223.2 µs` (4.19% budget, 0 overruns)** with **`0` audio-thread HRIR calls** and **`0` heap allocations**.
- **Comb-free spherical barycentric HRTF**: Replaced raw `1/d²` kNN blending with minimum-phase onset-aligned Spherical Delaunay barycentric interpolation and 8-tap Kaiser-windowed sinc fractional delay — cutting off-grid comb ripple from **`2.94 dB` to `0.49 dB`**, ITD step p99 from **`96.9 µs` to `8.9 µs`**, and ILD step p99 from **`1.21 dB` to `0.24 dB`**.
- **Native-rate Oboe (`SRC = None`) + alias-free producer SRC**: Opens Oboe directly at the device's native sample rate with `SampleRateConversionQuality::None`, moving 44.1 / 96 kHz → 48 kHz conversion to a 64-tap Kaiser polyphase sinc resampler on the decode thread (`-111.9 dB` / `-113.6 dB` THD+N, `-137.7 dB` 30 kHz alias rejection) while preserving full resampled HRIR tails up to 512 taps (`236 / 256 / 512`).
- **200 Hz quaternion head tracking & latency compensation**: Upgraded Gyro Lock from 50 Hz (`0.15°` deadband) to 200 Hz raw unit quaternions (`0.02°` micro-deadband) with native SO(3) α-β smoothing (`0.029°` RMS rest jitter) and Oboe output-latency SLERP prediction (automatically disabled on Bluetooth A2DP).
- **Acoustic polish & live telemetry**: Added dataset-aware elevation/pinna scaling for measured 256-tap HRIR packs, a phase-coherent 4th-order Linkwitz-Riley (`LR4`) Bass Anchor crossover, optional API 31+ ADPF hint reporting, and lock-free JNI callback jitter telemetry (`p50/p95/p99/p99.9/max`). See [`docs/QUALITY_AUDIT.md`](docs/QUALITY_AUDIT.md) for the complete audit and verification numbers.

## Demo Video

<div align="center">
  <a href="https://youtu.be/vieMrvneQGQ">
    <img src="https://i.ytimg.com/vi/vieMrvneQGQ/maxresdefault.jpg" alt="ArbitalStar 8D Audio Demo on YouTube (Best with headphones)" width="88%" />
  </a>
  <br />
  <sub>
    <strong><a href="https://youtu.be/vieMrvneQGQ">Watch the 2:40 walkthrough on YouTube</a></strong> &nbsp;&middot;&nbsp; Best with headphones &mdash; live Stereo A/B comparison, 0.31&nbsp;s cold start, 6 HRTF head models, 3D flight paths &amp; Gyro Lock, 5-band EQ with AutoEQ, and Glass-Clay / OLED Liquid Glass themes.
  </sub>
</div>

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
  <img src="docs/screenshots/liquid-showcase.png" alt="ArbitalStar Liquid Glass mode on OLED black: Frosted Wheel, Settings Hub, Now Playing, 8D Spatial Stage, and 5-Band Equalizer" width="100%" />
  <br />
  <sub>Liquid Glass mode on OLED black (Frosted Wheel, Settings Hub, Now Playing, 8D Stage, 5-Band EQ)</sub>
</div>

## Screen Guide

Most controls are wired to direct gestures so you do not have to dig through menus while listening:

<table>
  <tr>
    <td width="190" align="center" valign="middle">
      <img src="docs/screenshots/player.png" alt="Now Playing" width="170" />
    </td>
    <td valign="middle">
      <p><strong>Now Playing</strong></p>
      <ul>
        <li>Tap the album cover to open synced lyrics (fetched from LRCLIB or read from embedded tags), then toggle <code>Center</code>/<code>Left</code> alignment or <code>Expand</code> inside the panel.</li>
        <li>Tap the track title to jump to the Navigation Wheel. Tap the top-left arrow for Library, or tap the artist name and album pill to jump straight to that artist or album page.</li>
        <li>Drag the waveform bar to scrub with a floating timestamp readout. You can pick from 4 bar styles (Classic, Liquid Wave, Studio Meter, Adaptive Waveform) in Settings.</li>
        <li>Drag up or tap the bottom <code>Next:</code> bar to open the Up Next queue, drag handles to reorder tracks, or swipe a row left to remove it.</li>
        <li>Tap <code>...</code> at the top right for Track Details, cover art/tag editing, and manual LRC editing.</li>
      </ul>
    </td>
  </tr>
  <tr>
    <td width="190" align="center" valign="middle">
      <img src="docs/screenshots/wheel.png" alt="Navigation Wheel" width="170" />
    </td>
    <td valign="middle">
      <p><strong>Navigation Wheel</strong></p>
      <ul>
        <li>Drag vertically along the curved rail to move through Player, Library, Equalizer, 8D Audio, and Settings. Slow drags zoom into the center slot with a haptic tick; fast flicks coast with momentum.</li>
        <li>Tap any off-center tile to snap it into focus, then tap the active center slot to open it.</li>
        <li>Tap the top <code>NOW PLAYING</code> pill at any time to return straight to the Player.</li>
        <li>If you prefer a fixed dock in Liquid Glass mode, switch Navigation Style to <code>Glass Pill Bar</code> under <em>Settings &gt; Look &amp; Wheel</em>.</li>
      </ul>
    </td>
  </tr>
  <tr>
    <td width="190" align="center" valign="middle">
      <img src="docs/screenshots/spatial.png" alt="8D Audio Stage" width="170" />
    </td>
    <td valign="middle">
      <p><strong>8D Audio Stage</strong></p>
      <ul>
        <li>Switch between <code>Stereo</code> and <code>HRTF</code> at the top right. When no headphones are connected, tap <code>Preview</code> if you want to test the stage on phone speakers.</li>
        <li>Drag the sound orb anywhere on the 360° radar for azimuth and distance, and drag the vertical rail on the right for elevation (<code>-45°</code> to <code>+90°</code>, double-tap to snap back to <code>0°</code>).</li>
        <li>Hold <code>Stereo A/B</code> to compare against unprocessed stereo on the fly. Use the row beside it to switch <code>Wide 3D</code> / <code>Point 8D</code>, room mode (Dry, Studio, Hall), Bass Anchor, elevation depth, and Audio Glaze.</li>
        <li>Pick an automated 3D flight path (Orbit, Dome Flyover, 3D Helix, Figure-8, Random 3D) or <code>Gyro Lock</code> with one-tap Recenter.</li>
        <li>Expand <code>Pro Acoustic Tuner</code> for fine distance/elevation sliders, virtual speaker width, room size, and wall damping. Tap <code>Manage heads &amp; ear tests</code> to install 256-tap HRTFs or run the blind ear tests.</li>
      </ul>
    </td>
  </tr>
  <tr>
    <td width="190" align="center" valign="middle">
      <img src="docs/screenshots/equalizer.png" alt="5-Band Equalizer" width="170" />
    </td>
    <td valign="middle">
      <p><strong>5-Band Equalizer</strong></p>
      <ul>
        <li>Use the top-right switch to bypass or enable the 5-band RBJ peaking filter (<code>60 Hz</code>, <code>230 Hz</code>, <code>910 Hz</code>, <code>3.6 kHz</code>, <code>14 kHz</code>, <code>±12 dB</code>).</li>
        <li>Drag any vertical fader to see the exact dB value above it while the response curve and 32-bar RMS spectrum update live. Faders snap softly at <code>0 dB</code>.</li>
        <li>Pick a built-in preset or scroll the <code>AutoEQ</code> row for headphone targets, and tap <code>Reset</code> in the curve header to flatten everything back to zero.</li>
      </ul>
    </td>
  </tr>
  <tr>
    <td width="190" align="center" valign="middle">
      <img src="docs/screenshots/library.png" alt="Library" width="170" />
    </td>
    <td valign="middle">
      <p><strong>Library and Synced Lyrics</strong></p>
      <ul>
        <li>Swipe between Songs, Albums, Artists, Playlists, and Folders, or expand <code>Search</code> at the top right to filter across the whole library.</li>
        <li>Long-press any song (or tap its <code>...</code> button) to play next, add to a playlist, or edit metadata. Tap the play button on a folder row to start that folder right away.</li>
        <li>Tap any album, artist, playlist, or folder to open its full tracklist with <code>Play all</code> and <code>Shuffle</code>.</li>
      </ul>
    </td>
  </tr>
  <tr>
    <td width="190" align="center" valign="middle">
      <img src="docs/screenshots/settings.png" alt="Settings Hub" width="170" />
    </td>
    <td valign="middle">
      <p><strong>Settings Hub</strong></p>
      <ul>
        <li>Use the 6 Quick Toggles at the top to flip <code>UI Style</code> (Glass-Clay / Liquid Glass), <code>Gapless</code>, <code>Normalize</code>, <code>Glaze Smooth</code>, <code>Quality Badge</code>, and <code>Sleep Timer</code> in one tap.</li>
        <li><strong>Sound &amp; C++20 DSP</strong>: varispeed presets (Slowed + 8D, Slowed 0.85x, Normal, Nightcore), continuous speed slider, and L/R balance.</li>
        <li><strong>3D HRTF &amp; Ears</strong>: active head model status, Extensions Store, Blind 5-Head Test, and ear calibration.</li>
        <li><strong>Look &amp; Wheel</strong>: 4 playing-bar previews, Liquid Glass accent and navigation options, and per-screen wheel colors.</li>
        <li><strong>Library &amp; Cache</strong>: batch LRCLIB lyrics fetch, background adaptive waveform bar pre-parsing, and short audio clip duration filtering.</li>
      </ul>
    </td>
  </tr>
</table>

<div align="center">
  <img src="docs/screenshots/lyrics.png" alt="Synced Lyrics overlay on Now Playing" width="190" />
  <br />
  <sub>Synced Lyrics overlay (tap the cover art on Now Playing)</sub>
</div>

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
| Decode | [`MediaCodecDecoder.cpp`](app/src/main/cpp/player/MediaCodecDecoder.cpp) | Decodes local tracks via NDK `AMediaCodec` and resamples 44.1 / 96 kHz sources to 48 kHz on the producer thread via 64-tap Kaiser polyphase sinc SRC |
| Buffer & Speed | [`RingAudioBuffer.cpp`](app/src/main/cpp/player/RingAudioBuffer.cpp) | Wait-free monotonic SPSC ring buffer with an 8,192-frame varispeed resampler cache and dual-slot gapless handoff |
| Gain | [`GainNode.h`](app/src/main/cpp/dsp/dynamics/GainNode.h) | 15 ms exponentially smoothed master gain and L/R balance |
| Equalizer | [`EqualizerNode.cpp`](app/src/main/cpp/dsp/eq/EqualizerNode.cpp) | 5-band stereo RBJ peaking biquads (`60`, `230`, `910`, `3600`, `14000 Hz`) updated via an atomic dirty mask |
| Spatializer | [`SpatializerNode.cpp`](app/src/main/cpp/dsp/spatial/SpatializerNode.cpp) | Dual-source stereo binaural (`0°` to `60°`), off-thread time-aligned barycentric HRIR worker (up to 512 taps), ARM NEON FMA FIR, 5.33 ms Hann micro-fades, LR4 bass anchor, 4-tap room reflections, and dataset-aware elevation/pinna cues |
| Normalizer | [`NormalizerNode.h`](app/src/main/cpp/dsp/dynamics/NormalizerNode.h) | Real-time RMS envelope tracker targeting `-13.5 dBFS` with a noise gate and `-7` to `+6.6 dB` bounds |
| Limiter | [`Limiter.h`](app/src/main/cpp/dsp/dynamics/Limiter.h) | `0.18 ms` attack limiter plus optional Audio Glaze (`18 Hz` HPF, `175 ms` release, `tanh` soft knee) |
| Output | [`OboeAudioPlayer.cpp`](app/src/main/cpp/player/OboeAudioPlayer.cpp) | Native-rate Google Oboe `Float32` stream (`SRC = None`, `Exclusive LowLatency` -> `Shared LowLatency` -> `Shared`), lock-free callback jitter histogram probe, ADPF hints (API 31+), and automatic stream reopen |

### Implementation notes

- **Double-buffered HRTF loading & off-thread worker**: [`HrtfDatabase.h`](app/src/main/cpp/dsp/spatial/HrtfDatabase.h) and [`HrirRenderWorker.h`](app/src/main/cpp/dsp/spatial/HrirRenderWorker.h) synthesize time-aligned spherical Delaunay barycentric HRIRs off the audio callback via a wait-free 3-slot triple buffer and O(1) `2°×2°` lookup grid, eliminating comb filtering and audio-thread HRIR work.
- **Native-rate Oboe & producer SRC**: [`MediaCodecDecoder.cpp`](app/src/main/cpp/player/MediaCodecDecoder.cpp) converts 44.1/96 kHz sources to 48 kHz via a 64-tap Kaiser-windowed polyphase sinc resampler (`AudioResampler.h`, THD+N `< -100 dB`) on the decode thread, allowing Oboe to open at native device rate with `SampleRateConversionQuality::None`.
- **Linear NEON FIR & micro-fades**: `SpatializerNode` mirrors up to 512 history samples into a contiguous 1024-float buffer for branchless ARM NEON 4-wide FMA dot products, applying precomputed 5.33 ms Hann micro-fades for direction changes and 24 ms raised-cosine crossfades for dataset hot-swaps.
- **200 Hz quaternion head tracking**: [`HeadTracker.h`](app/src/main/cpp/dsp/spatial/HeadTracker.h) fuses 200 Hz `TYPE_GAME_ROTATION_VECTOR` quaternions with an α-β filter and Oboe output-latency SLERP prediction (disabled automatically on Bluetooth A2DP).
- **Elevation cues & LR4 Bass Anchor**: Dataset-aware elevation shelving avoids double-counting pinna cues on measured 256-tap HRIR packs, paired with a phase-coherent 4th-order Linkwitz-Riley (LR4) sub-bass crossover and 4-tap early room reflections.
- **Lock-free JNI & DSP telemetry**: All UI controls write to `std::atomic` fields over JNI. `NativeSpatialEngine.getDspTelemetry()` exposes a 20-float snapshot of callback jitter percentiles (`p50/p95/p99/p99.9/max` µs, overruns), HRIR worker counters, Oboe stream latency/XRuns/rate/buffer metrics, and head-tracking sensor age/prediction offset; `SpatialSensorTracker.getSensorTelemetry()` reports sensor age, rolling update rate, and deadband hits.

### Measurements and CI checks

<div align="center">
  <img src="docs/benchmarks/kemar-itd-ild.svg" alt="Measured MIT KEMAR ITD and ILD across azimuth" width="100%" />
</div>

Minimum-phase diffuse-field equalization removes the `+16 dB` ear-canal resonance from raw dummy-head recordings while keeping interaural time and level cues intact. At `+90°` right (48 kHz), built-in MIT KEMAR measures `+729.2 µs` ITD and `+12.1 dB` ILD (`-0.7 dB` at `3 kHz`). The external 256-tap packs in `arbital-extensions` measure `729.2 µs / +17.17 dB` (FABIAN Torso), `791.7 µs / +14.78 dB` (B&K HATS), and `770.8 µs / +13.43 dB` (KU100 Full).

Every commit runs 8 host-side C++20 CTest suites in `dsp_tests/` (22 core/hardening unit tests plus 7 quality-gate suites covering HRTF continuity, onset time-alignment, SRC aliasing, HRIR tap lengths, 200 Hz head tracking, zero-alloc worker publish paths, and acoustic polish) across three builds:

1. **Release**: traps global `operator new` on the audio path to verify `0` heap allocations across the 5-node graph and off-thread worker publish path, plus bit-deterministic `dsp_bench` over 10,000 audio blocks (`130.9 µs` mean / `2.45%` of budget, `0` overruns) and Scenario A 360°/s orbit (`223.2 µs` p99.9 / `4.19%` of budget, `0` overruns). See [`docs/QUALITY_AUDIT.md`](docs/QUALITY_AUDIT.md) for full benchmark tables.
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
- [x] Near-zero-jitter 3D audio quality pass (`v1.5.6-qp`): off-thread HRIR worker + atomic triple buffer, time-aligned Spherical Delaunay barycentric HRTF, native-rate Oboe + 64-tap Kaiser producer SRC, 200 Hz quaternion latency-compensated head tracking, ARM NEON FMA, and LR4 Bass Anchor
- [x] 8 host-side C++20 DSP test suites (22 core/hardening + 7 quality-gate suites) with allocation trap, ASan/UBSan/TSan, and bit-deterministic callback benchmark in CI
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
│   │   └── spatial/                 # HrtfDatabase, HrirInterpolator, HrirRenderWorker, HeadTracker, SpatializerNode
│   ├── jni/SpatialEngineBridge.cpp  # Lock-free Kotlin <-> C++20 JNI bridge & DSP telemetry
│   └── player/                      # MediaCodecDecoder, AudioResampler, RingAudioBuffer, OboeAudioPlayer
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
