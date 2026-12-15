# Third-Party Licenses & Attributions

---

## 1. MIT Media Lab KEMAR HRTF Dataset (Diffuse-Field Equalized)
- **Bundled asset:** `app/src/main/assets/hrtf/kemar_full.bin` (minimum-phase diffuse-field equalized 128-tap, 16-bit PCM, 48 kHz binary table covering 710 measured spherical directions)
- **Authors:** Bill Gardner and Keith Martin (MIT Media Lab, Machine Listening Group, 1994)
- **Reference:** *"HRTF Measurements of a KEMAR Dummy-Head Microphone"*, MIT Media Lab Perceptual Computing Technical Report #280 (May 1994)
- **Source:** https://sound.media.mit.edu/resources/KEMAR.html
- **License / Terms:** Free to copy, modify, and use for commercial or non-commercial purposes provided that credit is given to MIT Media Lab (Bill Gardner and Keith Martin). Provided as-is without warranty.

---

## 2. Optional User-Installed Extension Packs
Additional HRTF head models (Neumann KU100, TU-Berlin FABIAN, B&K HATS, HUTUBS, SONICOM), community AutoEQ profiles, and soundstage presets are **not bundled** inside the ArbitalStar APK. Their upstream licenses, citations, and user-responsibility terms live in the external extension registry:
- https://github.com/SniperOfTDM/arbital-extensions/blob/main/DISCLAIMER.md

---

## 3. Gradle Dependencies Used by the Project
- **Google Oboe** (`com.google.oboe:oboe`) — Apache License 2.0
- **AndroidLiquidGlass / Backdrop** (`io.github.kyant0:backdrop`, Kyant0) — Apache License 2.0
- **AndroidX Room** (`androidx.room:room-ktx`, `androidx.room:room-compiler`) — Apache License 2.0
- **Kotlin Coroutines** (`org.jetbrains.kotlinx:kotlinx-coroutines-android`) — Apache License 2.0
