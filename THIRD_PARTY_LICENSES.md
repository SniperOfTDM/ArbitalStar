# Third-Party Licenses, Provenance & Dependency Policy

---

## Allowed Dependency Policy

ArbitalStar enforces a strict, minimal dependency boundary:
- **Host C++20 DSP library (`dsp_tests/` + `app/src/main/cpp/dsp/` + `export/`):** Pure **C++20 STL + pthreads** only — **zero third-party C++ DSP libraries** (no FFTW, no libFLAC, no FFmpeg linked).
- **Android Native Audio Output (`app/src/main/cpp/CMakeLists.txt`):** Links **Google Oboe (`com.google.oboe:oboe:1.11.2`, Apache-2.0)** via Gradle Prefab (`find_package(oboe REQUIRED CONFIG)`) plus standard Android NDK platform libraries (`libmediandk`, `liblog`, `libandroid`).
- **Android App & UI (`gradle/libs.versions.toml`):** Locked via `app/gradle.lockfile` and SHA-256 verified via `gradle/verification-metadata.xml`.

---

## 1. MIT Media Lab KEMAR HRTF Dataset (Diffuse-Field Equalized)

- **Bundled asset:** `app/src/main/assets/hrtf/kemar_full.bin`
- **Format:** Minimum-phase diffuse-field equalized 128-tap, 16-bit signed PCM, 48 kHz binary table covering 710 measured spherical directions
- **Verified size:** `369,212` bytes
- **Verified SHA-256:** `b548c32da562376290c7ec5eba7cfe05fef5c2d76870572f12d7ef40db318218` *(enforced in CI by `scripts/generate_sbom.py --verify-assets`)*
- **Authors:** Bill Gardner and Keith Martin (MIT Media Lab, Machine Listening Group, 1994)
- **Reference:** *"HRTF Measurements of a KEMAR Dummy-Head Microphone"*, MIT Media Lab Perceptual Computing Technical Report #280 (May 1994)
- **Upstream Source:** https://sound.media.mit.edu/resources/KEMAR.html
- **License / Terms:** Free to copy, modify, and use for commercial or non-commercial purposes provided that credit is given to MIT Media Lab (Bill Gardner and Keith Martin). Provided as-is without warranty.

---

## 2. Optional User-Installed Extension Packs

Additional HRTF head models (Neumann KU100, TU-Berlin FABIAN, B&K HATS, HUTUBS, SONICOM), community AutoEQ profiles, and soundstage presets are **not bundled** inside the ArbitalStar APK. Their upstream licenses, citations, SHA-256 manifests, and user-responsibility terms live in the external extension registry:
- https://github.com/SniperOfTDM/arbital-extensions/blob/main/DISCLAIMER.md

---

## 3. Pinned Gradle & Native Dependencies

All versions are pinned in [`gradle/libs.versions.toml`](gradle/libs.versions.toml), locked in [`app/gradle.lockfile`](app/gradle.lockfile), and SHA-256 verified in [`gradle/verification-metadata.xml`](gradle/verification-metadata.xml). A CycloneDX 1.5 SBOM is generated on every CI run via [`scripts/generate_sbom.py`](scripts/generate_sbom.py).

| Dependency | Coordinates / Pin | License |
| :--- | :--- | :--- |
| **Google Oboe** *(C++ Prefab native audio)* | `com.google.oboe:oboe:1.11.2` | Apache License 2.0 |
| **AndroidLiquidGlass / Backdrop** | `io.github.kyant0:backdrop:2.0.2` | Apache License 2.0 |
| **AndroidX Compose BOM** | `androidx.compose:compose-bom:2026.12.00` | Apache License 2.0 |
| **AndroidX Core / Lifecycle / Activity / Navigation / Palette** | `androidx.*` (see `libs.versions.toml`) | Apache License 2.0 |
| **AndroidX Room** | `androidx.room:room-{runtime,ktx,compiler}:2.8.5` | Apache License 2.0 |
| **Kotlin Coroutines** | `org.jetbrains.kotlinx:kotlinx-coroutines-android:1.11.0` | Apache License 2.0 |
| **JUnit 4** *(JVM unit tests only)* | `junit:junit:4.13.2` | Eclipse Public License 1.0 |
| **Plus Jakarta Sans** *(bundled font)* | Google Fonts | SIL Open Font License 1.1 |
