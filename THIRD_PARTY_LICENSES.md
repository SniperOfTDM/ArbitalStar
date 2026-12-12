# Third-Party Licenses & Attributions



---

## 1. MIT Media Lab KEMAR HRTF Dataset (Diffuse-Field Equalized)
- **Bundled asset:** `app/src/main/assets/hrtf/kemar_full.bin` (minimum-phase diffuse-field equalized 128-tap, 16-bit PCM, 48 kHz binary table covering 710 measured spherical directions)
- **Authors:** Bill Gardner and Keith Martin (MIT Media Lab, Machine Listening Group, 1994)
- **Reference:** *"HRTF Measurements of a KEMAR Dummy-Head Microphone"*, MIT Media Lab Perceptual Computing Technical Report #280 (May 1994)
- **Source:** https://sound.media.mit.edu/resources/KEMAR.html
- **License / Terms:** Free to copy, modify, and use for commercial or non-commercial purposes provided that credit is given to MIT Media Lab (Bill Gardner and Keith Martin). Provided as-is without warranty.

---

## 2. TH Köln Neumann KU100 Spherical HRIR Compilation (Diffuse-Field Equalized)
- **Bundled asset:** `app/src/main/assets/hrtf/ku100_df.bin` (minimum-phase diffuse-field equalized 128-tap, 16-bit PCM, 48 kHz binary table covering 557 uniform full-sphere directions from `-90°` to `+90°` elevation, extracted from `HRIR_L2702.sofa`)
- **Author:** Benjamin Bernschütz (Audio Group Cologne, TH Köln — University of Applied Sciences, 2013)
- **Reference:** *"A Spherical Far Field HRIR/HRTF Compilation of the Neumann KU 100"*, Proceedings of the 40th Italian (AIA) Annual Conference on Acoustics and the 39th German Annual Conference on Acoustics (DAGA), 2013
- **Source:** https://zenodo.org/records/3928296
- **License:** Creative Commons Attribution 3.0 Unported (`CC-BY-3.0`)

---

## 3. Gradle Dependencies Used by the Project
- **Google Oboe** (`com.google.oboe:oboe`) — Apache License 2.0
- **AndroidX Room** (`androidx.room:room-ktx`, `androidx.room:room-compiler`) — Apache License 2.0
- **Kotlin Coroutines** (`org.jetbrains.kotlinx:kotlinx-coroutines-android`) — Apache License 2.0
