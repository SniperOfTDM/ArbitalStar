<div align="center">

<img src="app/src/main/res/drawable-nodpi/icon.png" alt="ArbitalStar icon" width="88" />

<h1>ArbitalStar</h1>

<p>An open-source Android music player built around a native C++20 binaural HRTF audio engine and Google Oboe.</p>

<p>
  <a href="https://github.com/SniperOfTDM/ArbitalStar/releases/latest"><strong>Download APK</strong></a>
  &nbsp;|&nbsp;
  <a href="#whats-new-in-v170-export-offline-8d-export-5-presets--blend-manual-path-editor--plain-language-ui"><strong>What's New</strong></a>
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

> **Author & Attribution:** Created and maintained by **SniperOfTDM** ([`AUTHORS.md`](AUTHORS.md)). Licensed under the **GNU General Public License v3.0 (GPL-3.0)** — see [`LICENSE`](LICENSE). Every offline export embeds `SOFTWARE`, `COMMENT`, and `ENCODER` attribution metadata.

Download the latest signed APK from [GitHub Releases](https://github.com/SniperOfTDM/ArbitalStar/releases/latest), or check [`app/src/main/cpp/`](app/src/main/cpp/) if you are mainly here for the native audio code.

## What's New in v1.7.0-export (Offline 8D Export, 5 Presets + Blend, Manual Path Editor & Plain-Language UI)

The flagship [**Wave Q8 (`v1.7.0-export`) release**](https://github.com/SniperOfTDM/ArbitalStar/releases/tag/v1.7.0-export) makes ArbitalStar's spatial engine shareable offline—rendering any mono or stereo track to a stereo file through the **exact same C++20/NEON DSP library** that plays live, with **zero new external dependencies**, **30/30 host CTest suites passing**, and **bit-identical live determinism (`0xb8ae2f2159019f1d`)**:

- **Offline 8D Export Engine & Partitioned FFT HRTF**: Second host of `SpatializerNode`, `RoomEngine`, `NormalizerNode`, and `Limiter` (`host/export/spatial_export_cli.cpp` on desktop + `OfflineExportService.kt` on Android). Uniformly partitioned overlap-save FFT convolution renders a 3-minute 48 kHz track in **`1.65 s`** on desktop (`108.9×` realtime) with **`3.9×10⁻⁷` static / `5.4×10⁻⁷` moving parity** against live FIR (`≤ 10⁻⁴` gate).
- **Mono → 8D Allpass Upmix**: STFT HPSS decomposition keeps percussive hits tight in the center (`0.000 dB` ILD) while spreading harmonic content across 6 magnitude-flat Schroeder allpass chains (`0.096 dB` max ripple, `12.62 dB` harmonic ILD, `0.006 dB` mono-sum flatness) with `<90 Hz` LR4 bass anchor.
- **5 Sound Space Presets + ✦ Hybrid Blend**: `Reference`, `Studio` (first-launch default), `Club`, `Hall`, and `8D Orbit`, plus a 0–100% **Hybrid Blend** slider between any two rooms with custom preset saving (`My Club-Hall Mix`).
- **Interactive Manual Path Editor**: Draw custom azimuth (`0–360°`) × elevation (`-90°..+90°`) curves, resample keyframes (`50/100/250 ms`), toggle **Loop / One-shot**, and **Preview 5 s** live via shared spherical SLERP evaluation.
- **Independent Speed & Pitch + Formant Preservation**: Decoupled WSOLA tempo (`0.5×–2.0×`) + independent pitch shift (`-12..+12` semitones) with cepstral vocal-formant preservation.
- **Plain-Language Switch Layer**: Central 3-tier `SwitchLabelRegistry` (`plainName` / `whatItDoes` / `ⓘ ifCurious` + "More" technical name) across live tuning and export controls.
- **Attribution & Signed Metadata**: `AUTHORS.md`, GPL-3.0 `LICENSE`, source copyright headers, and embedded `SOFTWARE` / `COMMENT` / `ENCODER` tags + reproducible sidecar `.json` on every export.

> See [`docs/EXPORT_GUIDE.md`](docs/EXPORT_GUIDE.md) for the user export guide and [`docs/QUALITY_AUDIT.md`](docs/QUALITY_AUDIT.md) for the complete Q0–Q8 verification matrix.

### Previous Flagship Wave: v1.6.1-q7 (Full Room Acoustics & 15 Spatial / DSP Upgrades)

The complete [**Wave Q7 (`v1.6.1-q7`) release**](https://github.com/SniperOfTDM/ArbitalStar/releases/tag/v1.6.1-q7) ships the clean-room **Full Acoustic Room Engine** plus all **15 measured quality improvements** across HRTF, distance/motion, head tracking, dynamics/loudness, varispeed, and gapless playback — with **zero new dependencies**, **zero audio-thread heap allocations**, and **27/27 host CTest suites passing**:

- **Full Acoustic Room Engine (Stage 0)**: Replaces the 4-tap externalizer with a 6-wall 1st-order image-source early-reflection engine (3-band wall absorption + optional worker-thread per-wall HRIR), a 16-line orthogonal Hadamard FWHT Feedback Delay Network (FDN) late reverberator with Jot frequency-dependent damping (`RT60` within `±6.2%` of target across `0.5–4.0 s`), distance-coupled dry/wet mixing, ISO 9613-1 atmospheric HF air absorption, 6 room presets (`Dry Studio`, `Small Room`, `Studio`, `Concert Hall`, `Cathedral`, `Custom`), and 5 physical wall materials (`Plaster`, `Wood`, `Glass`, `Concrete`, `Carpet`, `Custom`) inside Pro Acoustic Tuner.
- **6 HRTF Quality Upgrades (Stage 1, opt-in toggles default OFF)**: Minimum-phase HRIR + separate fractional ITD, magnitude+ITD barycentric interpolation (`0.286 dB` off-grid comb ripple vs `0.494 dB` complex), near-field HRTF (`< 1 m`), objective HRTF pack audit diff table + inverse Diffuse-Field EQ normalizer in HRTF Heads UI, elevation-tracking pinna notch (`4.5–9 kHz`), and elevation / front-back spectral micro-tilt EQs.
- **Distance, Air & Doppler Motion (Stage 2)**: Configurable physical `1/r^α` rolloff (`α = 0.5..2.0`, zero-`pow()` LUT), ISO 9613-1 air absorption (`59.3×` stronger dB roll-off at `8 kHz` vs `1 kHz` at `30 m`), and opt-in **Doppler shift** on 3D flight paths (`f_scale = (c + v_lis) / (c + v_src)` clamped `[0.5, 2.0]`).
- **Head Tracking & Telemetry (Stage 3)**: Optional slow **magnetometer yaw drift correction** (`TYPE_ROTATION_VECTOR` fusion `≤ 0.5°/s` after `2 s` stable `< 3°` agreement, rejecting magnetic perturbations), **sensor-age-aware prediction horizon** (`min(30 ms, 2 × sensor_age)`, halting `> 50 ms` and on BT A2DP), and extended 26-float lock-free JNI telemetry.
- **Playback, Dynamics, LUFS & WSOLA (Stage 4)**:
  - **4× oversampled true-peak lookahead limiter** (`32` samples @ 48 kHz, `-1.0 dBTP` brickwall ceiling, adaptive `20/200 ms` release, `-3 dB` soft knee, continuous `18 Hz` DC blocker).
  - **ITU-R BS.1770-4 LUFS loudness meter & normalizer** (2-stage K-weighting, 400 ms / 75% overlap dual-gated Integrated LUFS, 3 s Short-Term & LRA, 4× True Peak hold, user target slider `0..-30 LUFS`).
  - **ISO 226 dynamic loudness compensation** (`<100 Hz` bass & `>4 kHz` air boost at low listening levels, default OFF) + **1-band Dynamic EQ** (default OFF).
  - **Formant-preserving WSOLA varispeed** (`40 ms` window, `20 ms` hop, `±5 ms` phase alignment on producer thread — `0.5×..2.0×` tempo without chipmunk pitch artifacts, default OFF).
- **Sample-Accurate Gapless & Phase-Aligned Pack Crossfade (Stage 5)**: Configurable `0..200 ms` sample-level gapless crossfader (`0 ms` = pure zero-jump sample-accurate gapless, `5 ms` default) and worker-side **common ITD / onset phase alignment** for HRTF pack hot-swaps (`24 ms` default or `120 ms` A/B option — `0.000 dB` mid-fade comb drop vs `175 dB` unaligned), plus a Rule-of-5 `HrtfDatabase` fix eliminating stale `mRawViews` pointers on external pack swaps.

> See [`docs/QUALITY_AUDIT.md`](docs/QUALITY_AUDIT.md) for the complete Q0–Q7 benchmark and test verification matrix.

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
| Decode | [`MediaCodecDecoder.cpp`](app/src/main/cpp/player/MediaCodecDecoder.cpp) | Decodes local tracks via NDK `AMediaCodec`, resamples 44.1 / 96 kHz → 48 kHz via 64-tap Kaiser polyphase sinc SRC, and runs optional formant-preserving [`WsolaTimeStretcher.h`](app/src/main/cpp/dsp/WsolaTimeStretcher.h) on the producer thread |
| Buffer & Gapless | [`RingAudioBuffer.cpp`](app/src/main/cpp/player/RingAudioBuffer.cpp) | Wait-free monotonic SPSC ring buffer with varispeed cache and sample-accurate [`GaplessCrossfader.h`](app/src/main/cpp/player/GaplessCrossfader.h) (`0..200 ms`, default `5 ms`; `0 ms` = zero-jump pure gapless) |
| Gain | [`GainNode.h`](app/src/main/cpp/dsp/dynamics/GainNode.h) | 15 ms exponentially smoothed master gain and L/R balance |
| Equalizer & DynEQ | [`EqualizerNode.cpp`](app/src/main/cpp/dsp/eq/EqualizerNode.cpp) | 5-band stereo RBJ peaking biquads (`60`, `230`, `910`, `3600`, `14000 Hz`) + [`DynamicLoudnessNode.h`](app/src/main/cpp/dsp/eq/DynamicLoudnessNode.h) (ISO 226 dynamic loudness & 1-band Dynamic EQ) |
| Spatializer | [`SpatializerNode.cpp`](app/src/main/cpp/dsp/spatial/SpatializerNode.cpp) | Dual-source stereo binaural (`0°` to `60°`), off-thread barycentric & magnitude+ITD HRIR worker (up to 512 taps) with ITD-aligned `24 / 120 ms` pack crossfades, ARM NEON FMA FIR, LR4 bass anchor, 6-wall IS + 16-line Hadamard FDN [`RoomEngine.cpp`](app/src/main/cpp/dsp/spatial/RoomEngine.cpp), ISO 9613-1 air absorption, Doppler pitch scaling, near-field/pinna-notch/elevation EQ |
| Normalizer & LUFS | [`NormalizerNode.h`](app/src/main/cpp/dsp/dynamics/NormalizerNode.h) | ITU-R BS.1770-4 K-weighted LUFS loudness meter (Integrated, Momentary, Short-Term, LRA, 4× True Peak) & real-time normalizer (`0..-30 LUFS` target, default `-16 LUFS`) |
| Limiter | [`Limiter.h`](app/src/main/cpp/dsp/dynamics/Limiter.h) | 4× oversampled true-peak lookahead limiter (`32` samples @ 48 kHz, `-1.0 dBTP` ceiling, adaptive `20/200 ms` release, `-3 dB` soft knee) + Audio Glaze `18 Hz` DC blocker |
| Output | [`OboeAudioPlayer.cpp`](app/src/main/cpp/player/OboeAudioPlayer.cpp) | Native-rate Google Oboe `Float32` stream (`SRC = None`, `Exclusive LowLatency` -> `Shared LowLatency` -> `Shared`), lock-free callback jitter histogram probe, ADPF hints (API 31+), and automatic stream reopen |

### Implementation notes

- **Double-buffered HRTF loading & off-thread worker**: [`HrtfDatabase.h`](app/src/main/cpp/dsp/spatial/HrtfDatabase.h) and [`HrirRenderWorker.h`](app/src/main/cpp/dsp/spatial/HrirRenderWorker.h) synthesize time-aligned spherical Delaunay barycentric HRIRs off the audio callback via a wait-free 3-slot triple buffer and O(1) `2°×2°` lookup grid, eliminating comb filtering and audio-thread HRIR work.
- **Native-rate Oboe & producer SRC**: [`MediaCodecDecoder.cpp`](app/src/main/cpp/player/MediaCodecDecoder.cpp) converts 44.1/96 kHz sources to 48 kHz via a 64-tap Kaiser-windowed polyphase sinc resampler (`AudioResampler.h`, THD+N `< -100 dB`) on the decode thread, allowing Oboe to open at native device rate with `SampleRateConversionQuality::None`.
- **Linear NEON FIR & micro-fades**: `SpatializerNode` mirrors up to 512 history samples into a contiguous 1024-float buffer for branchless ARM NEON 4-wide FMA dot products, applying precomputed 5.33 ms Hann micro-fades for direction changes and 24 ms raised-cosine crossfades for dataset hot-swaps.
- **200 Hz quaternion head tracking**: [`HeadTracker.h`](app/src/main/cpp/dsp/spatial/HeadTracker.h) fuses 200 Hz `TYPE_GAME_ROTATION_VECTOR` quaternions with an α-β filter and Oboe output-latency SLERP prediction (disabled automatically on Bluetooth A2DP).
- **Elevation cues & LR4 Bass Anchor**: Dataset-aware elevation shelving avoids double-counting pinna cues on measured 256-tap HRIR packs, paired with a phase-coherent 4th-order Linkwitz-Riley (LR4) sub-bass crossover and 4-tap early room reflections.
- **Lock-free JNI & DSP telemetry**: All UI controls write to `std::atomic` fields over JNI. `NativeSpatialEngine.getDspTelemetry()` exposes a 26-float snapshot of callback jitter percentiles (`p50/p95/p99/p99.9/max` µs, overruns), HRIR worker counters, Oboe stream latency/XRuns/rate/buffer metrics, head-tracking sensor age / prediction offset / horizon / active flag / magnetometer correction, and live BS.1770-4 Integrated LUFS, True Peak (`dBTP`), and Loudness Range (`LRA`); `SpatialSensorTracker.getSensorTelemetry()` reports sensor age, rolling update rate, and deadband hits.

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
- [x] Room Acoustics & Spatial Quality Wave (`v1.6.1-q7`, full Wave Q7 Stages 0–6): 6-wall image-source early reflections + 16-line Hadamard FDN late reverb + presets/wall materials, min-phase & magnitude+ITD HRTF modes, near-field HRTF, pack DF-EQ audit/normalizer, pinna notch & elevation/front-back EQ, physical 1/r rolloff + ISO 9613-1 air absorption + Doppler shift, magnetometer drift correction & sensor-age prediction horizon, 4× true-peak lookahead limiter, ITU-R BS.1770-4 LUFS/LRA meter, ISO 226 dynamic loudness + 1-band Dynamic EQ, formant-preserving WSOLA varispeed, sample-accurate `0..200 ms` gapless crossfader, and ITD-aligned `24/120 ms` HRTF pack crossfade
- [x] 30 host-side C++20 DSP test suites (22 preserved core/hardening tests + Q0–Q7 quality gates + Q8 export parity, driver, mono upmix, manual path & pitch-speed suites) with allocation trap, ASan/UBSan/TSan, and bit-deterministic callback benchmark in CI
- [x] **Offline 8D Audio Export (`v1.7.0-export`, Wave Q8)**: Partitioned overlap-save FFT HRTF offline renderer, Mono → 8D HPSS + allpass decorrelation upmix, 5 presets + Hybrid Blend, 2D Manual Path Editor, decoupled Speed & Pitch with formant preservation, plain-language 3-tier switch registry, customizable WAV/FLAC/M4A/MP3 + bitrate + MB size estimation, and embedded attribution metadata

## Offline 8D Export (Shipped in v1.7.0-export)

ArbitalStar's spatial DSP runs on one shared C++20/NEON library driving both live playback and offline export. Open **Track Details** (`•••` top-right on Now Playing) → **Export 8D…** to choose **Quick Export** (one-tap snapshot of your live settings) or **Custom Render** (full 7-section studio). See [`docs/EXPORT_GUIDE.md`](docs/EXPORT_GUIDE.md) for the complete walkthrough.

- **How to export:** **Quick Export** renders immediately with your current live state; **Custom Render** exposes all 7 collapsible sections (*Preset & Hybrid · Movement · Speed & Pitch · Switches · Head model · Output · Render*) without modifying live playback.
- **5 Presets + ✦ Blend:** `Reference` (flat dry calibration), `Studio` (default small treated room), `Club` (warm live room), `Hall` (concert hall, `-18 LUFS`), `8D Orbit` (12 s/circle 3D orbit + height sway), and `✦ Blend` (0–100% linear blend of any two rooms, saveable to the carousel).
- **Manual Path Editor:** Sketch any 3D azimuth × elevation curve on a 2D grid, auto-resample keyframes, toggle Loop / One-shot, and audition with **Preview 5 s** before rendering.
- **Bit-Match Guarantee:** Offline export calls the exact same `SpatializerNode`, `RoomEngine`, `NormalizerNode`, and `Limiter` nodes via uniformly partitioned overlap-save FFT convolution — verified to **`max |Δ| ≤ 5.4×10⁻⁷`** against live FIR (`≤ 10⁻⁴` parity gate), rendering 3 minutes of 48 kHz stereo in **`1.65 s`** on desktop.
- **Mono → 8D Upmix:** Toggleable **Mono to 3D** splits mono recordings via STFT HPSS (percussive centered, harmonic spread across 6 magnitude-flat allpass chains + `<90 Hz` LR4 bass anchor, `0.006 dB` mono-sum accuracy).

### Output Format Support Matrix

| Format | On-Device (Android) | Host CLI (`spatial_export_cli`) | Customizable Bitrate | Estimated MB Size | Metadata Stamped |
| :--- | :---: | :---: | :---: | :---: | :---: |
| **WAV (16 / 24 / 32-bit float)** | Native C++ | Native C++ | — | Yes | RIFF `LIST/INFO` + `.json` |
| **FLAC (16 / 24-bit lossless)** | Native C++ | Native C++ | — | Yes | `VORBIS_COMMENT` + `.json` |
| **M4A (AAC-LC)** | Native `MediaCodec` + `MediaMuxer` | Optional `ffmpeg` (WAV fallback) | `128 / 192 / 256 / 320 kbps` | Yes | MP4 tags + `.json` |
| **MP3** | `MediaCodec` if present, else WAV fallback | Optional `ffmpeg` (WAV fallback) | `128 / 192 / 256 / 320 kbps` | Yes | ID3 tags + `.json` |

### Attribution & License Notice

Created by **SniperOfTDM** ([`AUTHORS.md`](AUTHORS.md)) and licensed under **GNU General Public License v3.0** ([`LICENSE`](LICENSE)). Every offline export embeds `SOFTWARE = ArbitalStar <version>`, `COMMENT / DESCRIPTION = Rendered with ArbitalStar — <version> — SniperOfTDM`, and `ENCODER = ArbitalStar spatial engine`, alongside a reproducible sidecar `.json` parameter snapshot. No cloud, no account, no DRM, no audio watermark.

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
