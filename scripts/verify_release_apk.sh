#!/usr/bin/env bash
# Hardening #15: Verify release APK signature via apksigner and reject unsigned or debug-signed APKs.
# Never echoes signing secrets or passwords.
set -euo pipefail

APK_PATH="${1:-app/build/outputs/apk/github/release/app-github-release.apk}"
if [[ ! -f "$APK_PATH" ]]; then
  echo "[FAIL] Release APK not found: $APK_PATH" >&2
  exit 1
fi

APKSIGNER=""
if command -v apksigner >/dev/null 2>&1; then
  APKSIGNER="$(command -v apksigner)"
elif [[ -n "${ANDROID_HOME:-}" ]]; then
  APKSIGNER="$(find "${ANDROID_HOME}/build-tools" -maxdepth 2 -type f \( -name "apksigner" -o -name "apksigner.bat" \) 2>/dev/null | sort -V | tail -n 1 || true)"
fi

if [[ -z "$APKSIGNER" ]]; then
  echo "[FAIL] apksigner not found on PATH or ANDROID_HOME/build-tools" >&2
  exit 1
fi

echo "[INFO] Verifying APK signature: $APK_PATH"
CERT_OUT="$("$APKSIGNER" verify --verbose --print-certs "$APK_PATH")"
echo "$CERT_OUT" | grep -E "Verified using|Signer #1 certificate (DN|SHA-256)" || true

if echo "$CERT_OUT" | grep -qi "CN=Android Debug"; then
  echo "[FAIL] Refusing release APK signed with the Android Debug certificate!" >&2
  exit 1
fi

if ! echo "$CERT_OUT" | grep -qi "Signer #1 certificate SHA-256 digest"; then
  echo "[FAIL] APK does not contain a valid v2/v3 release signer certificate!" >&2
  exit 1
fi

echo "[PASS] Release APK signature verified (non-debug release certificate)."
