#!/usr/bin/env python3
"""Create a reproducible inventory and basic level analysis of local WAV files."""
from __future__ import annotations

import argparse
import json
import math
import struct
import wave
from pathlib import Path


def inspect(path: Path) -> dict:
    with wave.open(str(path), "rb") as wav:
        channels = wav.getnchannels()
        rate = wav.getframerate()
        frames = wav.getnframes()
        width = wav.getsampwidth()
        raw = wav.readframes(frames)
    if width not in (1, 2, 3, 4):
        raise ValueError(f"unsupported PCM sample width: {width}")
    total = frames * channels
    if width == 1:
        samples = [v - 128 for v in raw]
        full_scale = 128.0
    elif width == 2:
        samples = (v[0] for v in struct.iter_unpack("<h", raw))
        full_scale = 32768.0
    elif width == 3:
        def unpack24():
            for i in range(0, len(raw), 3):
                value = int.from_bytes(raw[i:i + 3], "little", signed=False)
                yield value - (1 << 24) if value & (1 << 23) else value
        samples = unpack24()
        full_scale = 8388608.0
    else:
        samples = (v[0] for v in struct.iter_unpack("<i", raw))
        full_scale = 2147483648.0

    peak = 0
    sum_sq = 0.0
    crossings = 0
    previous = 0
    count = 0
    for sample in samples:
        peak = max(peak, abs(sample))
        sum_sq += float(sample) * sample
        if count and ((sample < 0 <= previous) or (sample >= 0 > previous)):
            crossings += 1
        previous = sample
        count += 1
    rms = math.sqrt(sum_sq / max(count, 1))
    return {
        "file": str(path),
        "bytes": path.stat().st_size,
        "channels": channels,
        "sample_rate_hz": rate,
        "sample_width_bits": width * 8,
        "frames": frames,
        "duration_seconds": round(frames / rate, 4) if rate else 0,
        "peak_dbfs": round(20 * math.log10(max(peak / full_scale, 1e-12)), 2),
        "rms_dbfs": round(20 * math.log10(max(rms / full_scale, 1e-12)), 2),
        "zero_crossings_per_second": round(crossings / (frames / rate), 2) if frames and rate else 0,
    }


def main() -> int:
    parser = argparse.ArgumentParser()
    parser.add_argument("directory", nargs="?", default="reference-audio/zenodo-tram-curve-noise")
    parser.add_argument("--output", default="reference-audio/wav-analysis.json")
    args = parser.parse_args()
    root = Path(args.directory)
    files = sorted(p for p in root.rglob("*") if p.is_file() and p.suffix.lower() == ".wav")
    results = []
    errors = []
    print(f"[INFO] WAV files found: {len(files)}")
    for path in files:
        try:
            result = inspect(path)
            results.append(result)
            print("[OK] {file} | {duration_seconds}s | {sample_rate_hz}Hz | {channels}ch | RMS {rms_dbfs} dBFS | peak {peak_dbfs} dBFS".format(**result))
        except (OSError, EOFError, wave.Error, ValueError, struct.error) as exc:
            errors.append({"file": str(path), "error": str(exc)})
            print(f"[ERROR] {path}: {exc}")
    output = Path(args.output)
    output.parent.mkdir(parents=True, exist_ok=True)
    output.write_text(json.dumps({"files": results, "errors": errors}, indent=2), encoding="utf-8")
    print(f"[DONE] Report: {output}; analyzed={len(results)} errors={len(errors)}")
    return 1 if errors else (0 if results else 2)


if __name__ == "__main__":
    raise SystemExit(main())
