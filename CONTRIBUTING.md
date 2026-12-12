# Contributing to ArbitalStar

Thanks for your interest in contributing to **ArbitalStar**! Whether you're testing on new headphones, reporting Bluetooth/DSP edge cases, tuning AutoEQ profiles, or submitting C++20 / Jetpack Compose PRs, your feedback is welcome.

## Reporting Bugs

Please open a [**Bug Report**](https://github.com/SniperOfTDM/ArbitalStar/issues/new?template=bug_report.yml) and include:
- Your **device model**, **Android version**, and **headphones / DAC / Bluetooth codec**
- Which **DSP switches** were active (HRTF, Enhanced Elevation, EQ, Audio Glaze, Varispeed)
- Track format (e.g., FLAC 48 kHz, AAC 44.1 kHz, MP3) and reproduction steps

## Building Locally

### Prerequisites
- Android Studio (recent release) or Android SDK CLI tools
- JDK 17+
- Android NDK + CMake `3.22.1`

### Build
```bash
git clone https://github.com/SniperOfTDM/ArbitalStar.git
cd ArbitalStar
./gradlew assembleDebug
```

## Real-Time DSP Guidelines

If you modify code under `app/src/main/cpp/`:
- **Never allocate heap memory, lock mutexes, or log synchronously inside `onAudioReady`.**
- Pass UI/JNI state across threads via lock-free `std::atomic` variables and apply smooth per-sample or sub-block interpolation to prevent clicks and zipper noise.
- Keep third-party attributions intact in [`THIRD_PARTY_LICENSES.md`](THIRD_PARTY_LICENSES.md).

## Pull Requests

1. Fork the repository and create a focused branch (`feat/...` or `fix/...`).
2. Keep PRs small and well-scoped; explain how you tested changes (especially device + headphones used for audio changes).
3. All contributions are licensed under the project's **GNU GPL v3.0** license (see [`LICENSE`](LICENSE)).
