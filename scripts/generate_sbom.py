#!/usr/bin/env python3
"""
Generate a CycloneDX 1.5 JSON SBOM for ArbitalStar and verify bundled asset provenance
(Hardening #14). Zero external Python dependencies (stdlib only).
"""

import argparse
import datetime
import hashlib
import json
import pathlib
import re
import sys

REPO_ROOT = pathlib.Path(__file__).resolve().parent.parent

# Verified provenance of bundled MIT Media Lab KEMAR DF-EQ binary table
PINNED_ASSETS = {
    "app/src/main/assets/hrtf/kemar_full.bin": {
        "name": "MIT Media Lab KEMAR HRTF (DF-EQ 128-tap 48kHz)",
        "version": "1994-MIT-TR280",
        "size": 369212,
        "sha256": "b548c32da562376290c7ec5eba7cfe05fef5c2d76870572f12d7ef40db318218",
        "license": "MIT-KEMAR-Attribution",
        "supplier": "MIT Media Lab (Bill Gardner & Keith Martin)",
        "url": "https://sound.media.mit.edu/resources/KEMAR.html",
    }
}


def sha256_file(path: pathlib.Path) -> str:
    h = hashlib.sha256()
    with path.open("rb") as f:
        for chunk in iter(lambda: f.read(65536), b""):
            h.update(chunk)
    return h.hexdigest()


def parse_versions_toml(toml_path: pathlib.Path):
    versions = {}
    libraries = []
    section = None
    for raw in toml_path.read_text(encoding="utf-8").splitlines():
        line = raw.strip()
        if not line or line.startswith("#"):
            continue
        if line.startswith("[") and line.endswith("]"):
            section = line[1:-1].strip()
            continue
        if section == "versions" and "=" in line:
            k, v = line.split("=", 1)
            versions[k.strip()] = v.strip().strip('"')
        elif section == "libraries" and "=" in line:
            m_group = re.search(r'group\s*=\s*"([^"]+)"', line)
            m_name = re.search(r'name\s*=\s*"([^"]+)"', line)
            m_vref = re.search(r'version\.ref\s*=\s*"([^"]+)"', line)
            if m_group and m_name:
                ver = versions.get(m_vref.group(1), "managed-by-bom") if m_vref else "managed-by-bom"
                libraries.append((m_group.group(1), m_name.group(1), ver))
    return versions, libraries


def parse_app_build_metadata(gradle_path: pathlib.Path):
    text = gradle_path.read_text(encoding="utf-8")
    vname = re.search(r'versionName\s*=\s*"([^"]+)"', text)
    ndk = re.search(r'ndkVersion\s*=\s*"([^"]+)"', text)
    cmake = re.search(r'cmake\s*\{[^}]*version\s*=\s*"([^"]+)"', text, re.S)
    return (
        vname.group(1) if vname else "unknown",
        ndk.group(1) if ndk else "unpinned",
        cmake.group(1) if cmake else "unknown",
    )


def main() -> int:
    parser = argparse.ArgumentParser(description="Generate CycloneDX SBOM and verify bundled assets.")
    parser.add_argument("--output", default="sbom-cyclonedx.json", help="Output CycloneDX JSON path")
    parser.add_argument("--verify-assets", action="store_true", help="Fail if bundled asset checksum/size mismatches")
    args = parser.parse_args()

    version_name, ndk_version, cmake_version = parse_app_build_metadata(REPO_ROOT / "app/build.gradle.kts")
    _, libraries = parse_versions_toml(REPO_ROOT / "gradle/libs.versions.toml")

    components = []
    for group, name, ver in libraries:
        purl = f"pkg:maven/{group}/{name}@{ver}"
        components.append({
            "type": "library",
            "group": group,
            "name": name,
            "version": ver,
            "purl": purl,
        })

    # Native toolchain pins
    components.append({
        "type": "application",
        "name": "android-ndk",
        "version": ndk_version,
    })
    components.append({
        "type": "application",
        "name": "cmake",
        "version": cmake_version,
    })

    # Bundled binary assets with SHA-256 verification
    for rel_path, meta in PINNED_ASSETS.items():
        asset_path = REPO_ROOT / rel_path
        if not asset_path.is_file():
            print(f"[FAIL] Bundled asset missing: {rel_path}", file=sys.stderr)
            return 1
        actual_size = asset_path.stat().st_size
        actual_sha = sha256_file(asset_path)
        if args.verify_assets:
            if actual_size != meta["size"] or actual_sha != meta["sha256"]:
                print(
                    f"[FAIL] Asset integrity mismatch for {rel_path}: "
                    f"size={actual_size} (expected {meta['size']}), "
                    f"sha256={actual_sha} (expected {meta['sha256']})",
                    file=sys.stderr,
                )
                return 1
            print(f"[PASS] Verified bundled asset {rel_path} ({actual_size} bytes, sha256={actual_sha})")
        components.append({
            "type": "data",
            "name": meta["name"],
            "version": meta["version"],
            "supplier": {"name": meta["supplier"]},
            "hashes": [{"alg": "SHA-256", "content": actual_sha}],
            "externalReferences": [{"type": "website", "url": meta["url"]}],
            "properties": [{"name": "repo_path", "value": rel_path}, {"name": "bytes", "value": str(actual_size)}],
        })

    sbom = {
        "bomFormat": "CycloneDX",
        "specVersion": "1.5",
        "version": 1,
        "metadata": {
            "timestamp": datetime.datetime.now(datetime.timezone.utc).strftime("%Y-%m-%dT%H:%M:%SZ"),
            "component": {
                "type": "application",
                "name": "ArbitalStar",
                "version": version_name,
                "licenses": [{"license": {"id": "GPL-3.0-only"}}],
            },
        },
        "components": components,
    }

    out_path = pathlib.Path(args.output)
    out_path.write_text(json.dumps(sbom, indent=2) + "\n", encoding="utf-8")
    print(f"[PASS] Wrote CycloneDX 1.5 SBOM with {len(components)} components to {out_path}")
    return 0


if __name__ == "__main__":
    raise SystemExit(main())
