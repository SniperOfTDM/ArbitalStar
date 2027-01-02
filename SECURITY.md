# Security Policy

## Supported Versions

Only the latest release on the `main` branch receives security fixes.

| Version | Supported |
| :--- | :---: |
| `1.7.x` (`v1.7.1-export` and newer) | Yes |
| `< 1.7.0` | No — please upgrade to the latest release |

## Reporting a Vulnerability (Private Disclosure)

**Please do not open a public GitHub issue for security vulnerabilities.**

Instead, report vulnerabilities privately through either of these channels:
1. **GitHub Private Vulnerability Reporting (Preferred):** Use the **Security → Advisories → Report a vulnerability** button on [`SniperOfTDM/ArbitalStar`](https://github.com/SniperOfTDM/ArbitalStar/security/advisories/new).
2. **Direct Maintainer Contact:** Contact `@SniperOfTDM` via GitHub profile or `210869246+SniperOfTDM@users.noreply.github.com` with `[SECURITY]` in the subject line.

Please include:
- Affected version (`versionName` / commit SHA) and Android device / OS version
- Minimal proof-of-concept file (e.g., malformed `.bin` HRTF pack or audio container) or reproduction steps
- Expected vs observed behavior (crash trace, memory corruption, signature bypass, etc.)

### Response Targets
- **Initial acknowledgement:** within 72 hours
- **Triage & severity assessment:** within 7 days
- **Coordinated fix & advisory publication:** as soon as a verified patch is ready (target <= 30 days for High/Critical issues)

## Security Scope & Attack Surfaces

ArbitalStar is an offline-first local audio player with no accounts or telemetry. Its primary security boundaries are:
1. **External Binary HRTF Packs (`.bin`):** Parsed by `HrtfDatabase::loadFromBuffer` and audited by `HrtfPackValidator`. Strict bounds checks (`kMinIrLength..kMaxIrLength`, `kMaxEntryCount`, `kMaxFileBytes`) and libFuzzer/corpus tests guard against malformed headers and integer overflows.
2. **Local Media Decoding & Export:** Uses Android NDK `AMediaExtractor` / `AMediaCodec` (`MediaCodecDecoder.cpp`, `SpatialEngineBridge.cpp`) and native WAV/FLAC I/O (`AudioFileWriter.h`).
3. **Optional Network Features:** HTTPS-only endpoints for LRCLIB lyrics, Deezer/iTunes artwork, `arbital-extensions` SHA-256-verified packs, and GitHub Releases in-app updates (compiled out in the `fdroid` flavor).
4. **In-App Updater Integrity (`github` flavor):** Verifies signing certificate match against the currently installed APK and re-hashes the APK bytes written to the `PackageInstaller` session to prevent TOCTOU tampering.
