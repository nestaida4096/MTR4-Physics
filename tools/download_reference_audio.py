#!/usr/bin/env python3
"""Download openly licensed WAV assets from the Tram Curve Noise Zenodo record.

Audio is kept outside the Git repository. The script checks the record-level
license before downloading and verifies Zenodo checksums where provided.
"""
from __future__ import annotations

import hashlib
import json
import sys
import urllib.error
import urllib.request
from pathlib import Path

RECORD_ID = "10975444"
API_URL = f"https://zenodo.org/api/records/{RECORD_ID}"
OUT = Path("reference-audio/zenodo-tram-curve-noise")
ALLOWED_LICENSES = {"cc0", "cc-by", "cc-by-4.0"}


def request_json(url: str) -> dict:
    req = urllib.request.Request(url, headers={"User-Agent": "MTR4-Physics-audio-research/1.0"})
    with urllib.request.urlopen(req, timeout=60) as response:
        return json.load(response)


def digest(path: Path, algorithm: str) -> str:
    h = hashlib.new(algorithm)
    with path.open("rb") as stream:
        for chunk in iter(lambda: stream.read(1024 * 1024), b""):
            h.update(chunk)
    return h.hexdigest()


def main() -> int:
    OUT.mkdir(parents=True, exist_ok=True)
    print(f"[INFO] Zenodo record: {RECORD_ID}")
    try:
        record = request_json(API_URL)
    except (urllib.error.URLError, TimeoutError, json.JSONDecodeError) as exc:
        print(f"[ERROR] Cannot read Zenodo metadata: {exc}")
        return 2

    metadata = record.get("metadata", {})
    license_id = (metadata.get("rights") or [{}])[0].get("id")
    if not license_id:
        license_id = (metadata.get("license") or {}).get("id")
    license_id = str(license_id or "").lower()
    print(f"[INFO] Title: {metadata.get('title', '(unknown)')}")
    print(f"[INFO] License: {license_id or '(not declared)'}")
    if license_id not in ALLOWED_LICENSES:
        print("[STOP] License is not in the explicitly allowed set.")
        print("[STOP] Do not download/reuse audio until the record's file-level rights are verified.")
        return 3

    files = record.get("files", [])
    wavs = [item for item in files if str(item.get("key", "")).lower().endswith(".wav")]
    if not wavs:
        print("[WARN] No top-level WAV files. Record file listing:")
        for item in files:
            print(f"  {item.get('key')} ({item.get('size')} bytes)")
        print("[INFO] This record may package audio in an archive; inspect the record page before extracting.")
        return 4

    downloaded = 0
    for item in wavs:
        name = Path(item["key"]).name
        target = OUT / name
        links = item.get("links", {})
        url = links.get("self") or links.get("download")
        if not url:
            print(f"[WARN] No download URL for {name}; skipped")
            continue
        print(f"[DOWNLOAD] {name} ({item.get('size')} bytes)")
        req = urllib.request.Request(url, headers={"User-Agent": "MTR4-Physics-audio-research/1.0"})
        try:
            with urllib.request.urlopen(req, timeout=180) as response, target.open("wb") as dest:
                while True:
                    chunk = response.read(1024 * 1024)
                    if not chunk:
                        break
                    dest.write(chunk)
        except (urllib.error.URLError, TimeoutError, OSError) as exc:
            target.unlink(missing_ok=True)
            print(f"[ERROR] {name}: {exc}")
            continue
        checksum = item.get("checksum", "")
        if checksum and ":" in checksum:
            algorithm, expected = checksum.split(":", 1)
            if digest(target, algorithm).lower() != expected.lower():
                target.unlink(missing_ok=True)
                print(f"[ERROR] Checksum mismatch: {name}")
                continue
        downloaded += 1
        print(f"[OK] {target} ({target.stat().st_size} bytes)")
    print(f"[DONE] Downloaded WAV files: {downloaded}/{len(wavs)}")
    print("[NOTICE] Keep attribution/license metadata with any redistributed derivative.")
    return 0 if downloaded else 5


if __name__ == "__main__":
    sys.exit(main())
