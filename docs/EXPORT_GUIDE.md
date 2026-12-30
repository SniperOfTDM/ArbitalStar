# ArbitalStar Offline 8D Export Guide (`v1.7.0-export`)

ArbitalStar lets you render any local track—mono or stereo—into an offline 8D stereo audio file using the **exact same C++20/NEON spatial engine** that plays live. There is no cloud upload, no account, no subscription, and no watermark.

---

## Opening Export 8D

1. Play or select any track in ArbitalStar.
2. On **Now Playing**, tap the **`•••`** button at the top right to open **Track Details**.
3. Scroll to the **EXPORT 8D…** card and choose:
   - **Quick Export** — one tap. Captures a snapshot of your current live sound settings, renders immediately, and saves to `Music/ArbitalStar Exports`.
   - **Custom Render** — opens the full 7-section export studio where you can tune every setting for this export without changing your live playback settings.

---

## The 5 Sound Space Presets + ✦ Blend

| Preset | Description | Echo Length (RT60) | Room Size | Dry / Wet | Highlights |
| :--- | :--- | :---: | :---: | :---: | :--- |
| **Reference** | Flat calibration. No room, no motion. | Off | 2 m | 100% / 0% | Pure direct head model, no room or motion |
| **Studio** *(Default)* | Small treated room. Focused listening. | 0.4 s | 4 m (Wood) | 85% / 15% | Close-up detail + height cue, focused clarity |
| **Club** | Live band in a small room. | 0.9 s | 8 m (Plaster + Wood) | 65% / 35% | Distance fade + auto-adjust bass |
| **Hall** | Concert hall. Orchestral and ambient. | 2.4 s | 22 m (Concrete + Plaster) | 45% / 55% | Strong distance fade, height cue, `-18 LUFS` target |
| **8D Orbit** | Sound circles your head in a real room. | 1.2 s | 10 m (Plaster) | 60% / 40% | 12 s/circle orbit, subtle height sway, bass centered, wide stage |
| **✦ Blend** | Two rooms, one slider. | Lerp A → B | Lerp A → B | Lerp A → B | Pick Preset A + Preset B, drag 0–100%, and save as `My A-B Mix` |

---

## Custom Render — The 7 Sections

1. **Preset & Hybrid**: Pick any of the 5 built-in presets, tap **✦ Blend** to interpolate smoothly between any two rooms, choose movement/head model from A or B, and save your mix into the preset carousel.
2. **Movement**: Choose `Off`, `Orbit`, `Swing`, `Spiral`, `Pendulum`, `Random`, or **`Manual draw`**.
   - **Manual draw** opens a 2D grid (horizontal = azimuth `0°–360°`, vertical = elevation `-90°` to `+90°`). Drag to sketch a curve or tap to place waypoints, pick keyframe spacing (`50 / 100 / 250 ms`), toggle **Loop** vs **One-shot**, and tap **Preview 5 s** to audition your path live before rendering.
3. **Speed & Pitch**: Adjust playback speed (`0.5×–2.0×`), pick whether pitch changes with speed (vinyl/varispeed) or stays locked (WSOLA), shift pitch independently (`-12` to `+12` semitones), and toggle **Natural voice tone** (formant preservation).
4. **Switches**: Every switch in ArbitalStar is shown with its plain-language name, a one-line explanation, and an **`i`** icon for deeper details ("More" shows the technical DSP term). Changes here are **export-local only** and never alter live playback.
   - Includes **Mono to 3D** (default ON): splits mono recordings into percussive (kept tight in the center) and harmonic (spread across 6 phase-allpass decorrelation taps with `<90 Hz` bass anchored mono-centered).
5. **Head model**: Choose built-in MIT KEMAR or any installed HRTF pack, ear size (`XS`–`XL`), flat calibration, clean mode, and smooth direction blending.
6. **Output**:
   - **Sample rate**: `44.1 kHz`, `48 kHz`, or `96 kHz`.
   - **Format & Bitrate**: `WAV 16-bit`, `WAV 24-bit`, `WAV 32-bit float`, `FLAC 16-bit`, `FLAC 24-bit`, `M4A (AAC)` with customizable `128 / 192 / 256 / 320 kbps` bitrate, and `MP3` (where supported, gracefully falling back to WAV if a phone lacks an MP3 hardware/software encoder).
   - **Live size estimate**: Shows estimated output size in **MB** as you change format, bitrate, trim range, or sample rate.
   - **Loudness, Trim, Fade, Room tail & File name**: Two-pass LUFS loudness targeting (`Match preset` / `Custom` / `Off`), trim start/end, `0–5000 ms` fade-in/out, automatic `3× echo` room tail decay pad, and editable file name (`{track} — 8D — {preset}.{ext}`).
7. **Render**: Displays estimated render time and output size in MB, live progress bar with **Cancel**, and one-tap **Play**, **Share**, and **Folder** actions after completion.

---

## Bit-Match Guarantee & Attribution Metadata

- **Exact DSP Parity**: Offline export runs the same `SpatializerNode`, `RoomEngine`, `NormalizerNode`, and `Limiter` code as live playback using uniformly partitioned overlap-save FFT convolution (`max |Δ| ≤ 5.4×10⁻⁷` vs live FIR).
- **Attribution**: Every exported WAV, FLAC, M4A, and sidecar `.json` parameter snapshot embeds:
  - `SOFTWARE`: `ArbitalStar 1.7.0-export`
  - `COMMENT` / `DESCRIPTION`: `Rendered with ArbitalStar — 1.7.0-export — SniperOfTDM`
  - `ENCODER`: `ArbitalStar spatial engine`
