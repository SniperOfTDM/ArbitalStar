# AGENTS.md — Guidelines for AI Coding Agents

This file defines non-negotiable engineering invariants for AI coding agents (Antigravity, Claude Code, Codex, Copilot, Cursor, etc.) contributing to **ArbitalStar**.

## 1. Real-Time Audio Callback Invariants (Hard Rules)

Everything executed inside `OboeAudioPlayer::onAudioReady` and every `AudioProcessorNode::process` / `RoomEngine::process` / `RingAudioBuffer::read` hot path runs on a real-time Android audio thread (`5.33 ms` budget for 256 frames @ 48 kHz):

1. **NEVER allocate or free heap memory** (`new`, `delete`, `malloc`, `free`, `std::vector::push_back`, `std::string`, `std::shared_ptr` copy/reset that drops last ref) on the audio callback.
2. **NEVER acquire a `std::mutex`, lock, or call blocking syscalls** (`__android_log_print`, `std::cout`, file I/O, sleep) on the audio callback.
3. **NEVER call trigonometry (`sin`, `cos`, `tan`, `atan2`, `acos`, `asin`) or `pow()`** inside the audio callback — compute coefficients on the control or `HrirRenderWorker` thread and publish via wait-free atomics / triple buffers.
4. **Keep all audio-thread atomics always lock-free across all 4 Android ABIs** (`arm64-v8a`, `armeabi-v7a`, `x86`, `x86_64`). `RingAudioBuffer` enforces `static_assert(std::atomic<RingIndex>::is_always_lock_free)` with 32-bit modular wrap-safe indices (`uint32_t`).
5. **Preserve hardware denormal protection (`ScopedFlushDenormals` in `dsp/DenormalGuard.h`)** and keep IEEE NaN/Inf semantics intact (do NOT add `-ffast-math`).

## 2. Do NOT Casually Alter Deliberate DSP Constants or Tests

1. **NEVER edit an existing test to make a failing check pass.** All 22 preserved tests in `dsp_tests/test_dsp.cpp` and all Q0–Q8 quality-gate suites are regression pins. If a gate fails, fix the bug or escalate to a human maintainer.
2. **NEVER "clean up", round, or retune deliberate DSP constants** (such as `kBypassCrossfadeTimeMs = 50.0f`, `kAngleThresholdDeg = 0.85f`, `kWetGainBoost = 1.24f`, `kStereoSideBlend = 0.24f`, `90 Hz` LR4 bass anchor, `-1.0 dBTP` ceiling, `32`-sample lookahead) without first reading [`docs/adr/0001-dsp-thresholds.md`](docs/adr/0001-dsp-thresholds.md) and updating the ADR with listening + objective test proof.
3. **Preserve live determinism:** `dsp_bench` Scenario A FNV-1a output hash is pinned at **`0xb8ae2f2159019f1d`** and enforced in CI (`test_determinism_hash`).
4. **Preserve dependency discipline:** Host C++20 DSP code (`app/src/main/cpp/dsp/` and `export/`) must remain pure C++20 STL + pthreads (zero new third-party C++ DSP libraries). Android links only Google Oboe (`com.google.oboe:oboe:1.11.2`, Apache-2.0) and standard NDK system libraries.

## 3. Required Verification Before Proposing Changes

Before opening a PR or claiming a change is complete, run:

```bash
# 1. Host C++20 DSP build with strict warnings + all 36 CTest suites
cmake -S dsp_tests -B dsp_tests/build -DCMAKE_BUILD_TYPE=Release -DARBITALSTAR_STRICT_WARNINGS=ON
cmake --build dsp_tests/build --parallel
ctest --test-dir dsp_tests/build --output-on-failure

# 2. Determinism hash check (must match 0xb8ae2f2159019f1d across runs)
./dsp_tests/build/dsp_bench

# 3. Android JVM unit tests & debug APK build (pinned JDK 17, NDK 28.2.13676358, CMake 3.22.1)
./gradlew :app:testGithubDebugUnitTest :app:assembleGithubDebug --no-daemon

# 4. Bundled asset SHA-256 & SBOM check
python3 scripts/generate_sbom.py --verify-assets --output /tmp/sbom.json
```

When touching `app/src/main/cpp/dsp/`, `player/`, `export/`, or `jni/`:
- Also verify `clang-format --dry-run --Werror` on changed C++ files.
- Never commit `*.apk`, `*.jks`, `keystore.properties`, or echo signing secrets.
- Every new user-facing UI toggle must have a plain-language 3-tier entry in `SwitchLabelRegistry.kt`.
