# Contributing to ArbitalStar

Thanks for your interest in contributing to **ArbitalStar**! Whether you're testing on new headphones, reporting Bluetooth/DSP edge cases, tuning AutoEQ profiles, or submitting C++20 / Jetpack Compose PRs, your feedback is welcome.

> **AI Coding Agents:** Please read [`AGENTS.md`](AGENTS.md) before modifying any DSP, audio callback, or test files.

## Reporting Bugs & Security Issues

- For normal bugs, open a [**Bug Report**](https://github.com/SniperOfTDM/ArbitalStar/issues/new?template=bug_report.yml) including your **device model**, **Android version**, **headphones / DAC / Bluetooth codec**, active **DSP switches**, and track format.
- For **security vulnerabilities**, follow the private disclosure process in [`SECURITY.md`](SECURITY.md) — do not open a public issue.

## Building Locally (Pinned Toolchain)

### Pinned Prerequisites
To produce reproducible native binaries across machines, pin the exact versions below (also preinstalled in the root [`Dockerfile`](Dockerfile) and [`.devcontainer/devcontainer.json`](.devcontainer/devcontainer.json)):
- **JDK:** `17` (Temurin 17 recommended)
- **Android NDK:** `28.2.13676358` *(pinned via `ndkVersion = "28.2.13676358"` in `app/build.gradle.kts`)*
- **CMake:** `3.22.1`
- **Android Build-Tools:** `36.0.0`
- **Google Oboe:** `com.google.oboe:oboe:1.11.2` *(resolved automatically via Gradle Prefab; locked in `app/gradle.lockfile` and SHA-256 verified in `gradle/verification-metadata.xml`)*

### Local Hook Setup & Build Commands
```bash
git clone https://github.com/SniperOfTDM/ArbitalStar.git
cd ArbitalStar

# Enable local pre-commit checks (clang-format + secret/APK commit guard)
git config core.hooksPath .githooks

# 1. Host C++20 DSP test suite (36 CTests, strict warnings, no Android SDK required)
cmake -S dsp_tests -B dsp_tests/build -DCMAKE_BUILD_TYPE=Release -DARBITALSTAR_STRICT_WARNINGS=ON
cmake --build dsp_tests/build --parallel
ctest --test-dir dsp_tests/build --output-on-failure

# 2. Android unit tests & debug APK
./gradlew :app:testGithubDebugUnitTest :app:assembleGithubDebug
```

## Real-Time DSP Guidelines

All changes under `app/src/main/cpp/dsp/`, `player/`, `export/`, and `jni/` require review per [`.github/CODEOWNERS`](.github/CODEOWNERS):
- **Never allocate heap memory, lock mutexes, call trig/pow, or log synchronously inside `onAudioReady`.** Enforced by `test_rt_callback_audit` and `test_zero_alloc_worker_path`.
- **Keep audio-thread atomics lock-free on every ABI** (`static_assert(std::atomic<T>::is_always_lock_free)`).
- **Preserve hardware FTZ/DAZ denormal protection** (`dsp/DenormalGuard.h`, verified by `test_denormals`).
- **Do not alter deliberate DSP constants casually** — see [`docs/adr/0001-dsp-thresholds.md`](docs/adr/0001-dsp-thresholds.md) and keep `test_determinism_hash` (`0xb8ae2f2159019f1d`) green.
- **Format C++ changes with `clang-format`** using the repository's `.clang-format`.
- Keep third-party attributions and dependency policy intact in [`THIRD_PARTY_LICENSES.md`](THIRD_PARTY_LICENSES.md).

## Pull Requests

1. Fork the repository and create a focused branch (`feat/...`, `fix/...`, or `harden/...`).
2. Keep PRs small and well-scoped; explain how you tested changes (including device + headphones used for audio changes; see [`docs/DEVICE_UNDERRUN_MATRIX.md`](docs/DEVICE_UNDERRUN_MATRIX.md)).
3. All contributions are licensed under the project's **GNU GPL v3.0** license (see [`LICENSE`](LICENSE)).
