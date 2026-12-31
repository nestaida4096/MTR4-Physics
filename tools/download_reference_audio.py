#!/usr/bin/env python3
"""Download and safely extract openly licensed WAV assets from Zenodo."""
from __future__ import annotations

import hashlib
import json
import sys
import urllib.error
import urllib.request
import zipfile
from pathlib import Path, PurePosixPath

RECORD_ID = "10975444"
API_URL = f"https://zenodo.org/api/records/{RECORD_ID}"
OUT = Path("reference-audio/zenodo-tram-curve-noise")
ALLOWED_LICENSES = {"cc0", "cc-by", "cc-by-4.0"}
USER_AGENT = "MTR4-Physics-audio-research/1.1"


def request_json(url: str) -> dict:
    req = urllib.request.Request(url, headers={"User-Agent": USER_AGENT})
    with urllib.request.urlopen(req, timeout=60) as response:
        return json.load(response)


def digest(path: Path, algorithm: str) -> str:
    h = hashlib.new(algorithm)
    with path.open("rb") as stream:
        for chunk in iter(lambda: stream.read(1024 * 1024), b""):
            h.update(chunk)
    return h.hexdigest()


def download(item: dict, target: Path) -> bool:
    url = (item.get("links") or {}).get("self") or (item.get("links") or {}).get("download")
    if not url:
        print(f"[WARN] No download URL: {item.get('key')}")
        return False
    req = urllib.request.Request(url, headers={"User-Agent": USER_AGENT})
    try:
        with urllib.request.urlopen(req, timeout=240) as response, target.open("wb") as dest:
            while chunk := response.read(1024 * 1024):
                dest.write(chunk)
    except (urllib.error.URLError, TimeoutError, OSError) as exc:
        target.unlink(missing_ok=True)
        print(f"[ERROR] Download failed: {exc}")
        return False

    checksum = item.get("checksum", "")
    if checksum and ":" in checksum:
        algorithm, expected = checksum.split(":", 1)
        try:
            actual = digest(target, algorithm)
        except (ValueError, OSError) as exc:
            target.unlink(missing_ok=True)
            print(f"[ERROR] Cannot verify checksum ({algorithm}): {exc}")
            return False
        if actual.lower() != expected.lower():
            target.unlink(missing_ok=True)
            print(f"[ERROR] Checksum mismatch: expected={expected} actual={actual}")
            return False
        print(f"[OK] Checksum verified ({algorithm})")
    else:
        print("[WARN] Zenodo did not provide a usable checksum.")
    return True


def extract_wavs(archive: Path, output: Path) -> int:
    count = 0
    with zipfile.ZipFile(archive) as zf:
        members = [entry for entry in zf.infolist()
                   if not entry.is_dir() and entry.filename.lower().endswith(".wav")]
        print(f"[INFO] WAV entries in archive: {len(members)}")
        for entry in members:
            raw = entry.filename.replace("\\", "/")
            rel = PurePosixPath(raw)
            if rel.is_absolute() or any(part in ("", ".", "..") for part in rel.parts):
                print(f"[WARN] Unsafe archive path skipped: {entry.filename!r}")
                continue
            # Preserve subdirectories to avoid collisions between equal basenames.
            target = output.joinpath(*rel.parts)
            if output.resolve() not in target.resolve().parents:
                print(f"[WARN] Path escaped output directory; skipped: {entry.filename!r}")
                continue
            target.parent.mkdir(parents=True, exist_ok=True)
            if target.exists():
                print(f"[WARN] Existing file not overwritten: {target}")
                continue
            with zf.open(entry) as src, target.open("wb") as dst:
                while chunk := src.read(1024 * 1024):
                    dst.write(chunk)
            count += 1
            print(f"[OK] Extracted {target} ({target.stat().st_size} bytes)")
    return count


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
        print("[STOP] License is not explicitly allowlisted; no audio downloaded.")
        return 3

    files = record.get("files", [])
    wavs = [f for f in files if str(f.get("key", "")).lower().endswith(".wav")]
    archives = [f for f in files if str(f.get("key", "")).lower() == "wav files.zip"]
    if wavs:
        selected = wavs
    elif archives:
        selected = archives
    else:
        print("[ERROR] No WAV or recognized WAV archive found.")
        for item in files:
            print(f"  {item.get('key')} ({item.get('size')} bytes)")
        return 4

    extracted = 0
    for item in selected:
        name = Path(item["key"]).name
        target = OUT / name
        if target.exists() and item.get("checksum"):
            algorithm, expected = item["checksum"].split(":", 1)
            try:
                if digest(target, algorithm).lower() == expected.lower():
                    print(f"[SKIP] Existing verified file: {target}")
                    if name.lower().endswith(".zip"):
                        extracted += extract_wavs(target, OUT)
                    else:
                        extracted += 1
                    continue
            except (ValueError, OSError):
                pass
        print(f"[DOWNLOAD] {name} ({item.get('size')} bytes)")
        if not download(item, target):
            continue
        if name.lower().endswith(".zip"):
            try:
                extracted += extract_wavs(target, OUT)
            except (zipfile.BadZipFile, OSError, RuntimeError) as exc:
                print(f"[ERROR] Archive extraction failed: {exc}")
                return 6
        else:
            extracted += 1

    print(f"[DONE] WAV files available/extracted this run: {extracted}")
    print("[NOTICE] Archive retained locally for reproducibility; do not redistribute without attribution.")
    return 0 if extracted else 5


if __name__ == "__main__":
    sys.exit(main())
