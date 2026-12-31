#!/usr/bin/env python3
"""Analyze reference WAV recordings with level statistics and sampled FFT bands."""
from __future__ import annotations
import argparse, json, math, struct, wave
from pathlib import Path

BANDS = (
    ("sub_low_20_80_hz", 20.0, 80.0),
    ("low_80_250_hz", 80.0, 250.0),
    ("low_mid_250_1000_hz", 250.0, 1000.0),
    ("mid_1k_4k_hz", 1000.0, 4000.0),
    ("high_4k_12k_hz", 4000.0, 12000.0),
)
FFT_SIZE = 4096
MAX_WINDOWS = 12

def decode_pcm(raw: bytes, width: int) -> list[int]:
    if width == 1:
        return [v - 128 for v in raw]
    if width == 2:
        return [v[0] for v in struct.iter_unpack("<h", raw)]
    if width == 3:
        result = []
        for i in range(0, len(raw), 3):
            v = int.from_bytes(raw[i:i+3], "little")
            result.append(v - (1 << 24) if v & (1 << 23) else v)
        return result
    if width == 4:
        return [v[0] for v in struct.iter_unpack("<i", raw)]
    raise ValueError(f"unsupported PCM sample width: {width}")

def fft_in_place(values: list[complex]) -> None:
    n = len(values)
    j = 0
    for i in range(1, n):
        bit = n >> 1
        while j & bit:
            j ^= bit
            bit >>= 1
        j ^= bit
        if i < j:
            values[i], values[j] = values[j], values[i]
    length = 2
    while length <= n:
        angle = -2.0 * math.pi / length
        root = complex(math.cos(angle), math.sin(angle))
        half = length >> 1
        for start in range(0, n, length):
            factor = 1.0 + 0.0j
            for offset in range(half):
                even = values[start + offset]
                odd = values[start + offset + half] * factor
                values[start + offset] = even + odd
                values[start + offset + half] = even - odd
                factor *= root
        length <<= 1

def spectral_features(samples: list[float], sample_rate: int) -> dict:
    if len(samples) < FFT_SIZE or sample_rate <= 0:
        return {"fft_windows": 0, "dominant_frequency_hz": None,
                "spectral_centroid_hz": None, "band_power_percent": {}}
    max_start = len(samples) - FFT_SIZE
    count = min(MAX_WINDOWS, max(1, 1 + max_start // (FFT_SIZE * 2)))
    starts = ([max_start // 2] if count == 1 else
              [round(i * max_start / (count - 1)) for i in range(count)])
    hann = [0.5 - 0.5 * math.cos(2.0 * math.pi * i / (FFT_SIZE - 1))
            for i in range(FFT_SIZE)]
    window_energy = sum(v*v for v in hann)
    band_energy = {name: 0.0 for name, _, _ in BANDS}
    total_energy = weighted_frequency = peak_power = 0.0
    peak_frequency = None
    for start in starts:
        values = [complex(samples[start+i] * hann[i], 0.0)
                  for i in range(FFT_SIZE)]
        fft_in_place(values)
        for k in range(1, FFT_SIZE // 2):
            hz = k * sample_rate / FFT_SIZE
            power = 2.0 * (values[k].real**2 + values[k].imag**2) / (FFT_SIZE * window_energy)
            total_energy += power
            weighted_frequency += hz * power
            if power > peak_power:
                peak_power, peak_frequency = power, hz
            for name, lo, hi in BANDS:
                if lo <= hz < hi:
                    band_energy[name] += power
                    break
    band_total = sum(band_energy.values())
    return {
        "fft_windows": len(starts),
        "dominant_frequency_hz": round(peak_frequency, 1) if peak_frequency else None,
        "spectral_centroid_hz": round(weighted_frequency / total_energy, 1) if total_energy else None,
        "band_power_percent": {name: round(100*value/band_total, 3) if band_total else 0.0
                               for name, value in band_energy.items()},
    }

def inspect(path: Path) -> dict:
    with wave.open(str(path), "rb") as wav:
        channels, rate, frames, width = (wav.getnchannels(), wav.getframerate(),
                                          wav.getnframes(), wav.getsampwidth())
        raw = wav.readframes(frames)
    interleaved = decode_pcm(raw, width)
    if channels <= 0 or len(interleaved) != frames * channels:
        raise ValueError("invalid channel/frame layout")
    full_scale = float(1 << (width*8 - 1))
    mono = []
    peak, sum_sq, crossings, previous = 0, 0.0, 0, 0.0
    for frame in range(frames):
        offset = frame * channels
        frame_values = interleaved[offset:offset+channels]
        sample = sum(frame_values) / channels
        mono.append(sample / full_scale)
        peak = max(peak, *(abs(v) for v in frame_values))
        sum_sq += sample*sample
        if frame and ((sample < 0 <= previous) or (sample >= 0 > previous)):
            crossings += 1
        previous = sample
    duration = frames / rate if rate else 0.0
    rms = math.sqrt(sum_sq / max(frames, 1))
    result = {
        "file": path.name, "relative_path": str(path), "bytes": path.stat().st_size,
        "channels": channels, "sample_rate_hz": rate, "sample_width_bits": width*8,
        "frames": frames, "duration_seconds": round(duration, 4),
        "peak_dbfs": round(20*math.log10(max(peak/full_scale, 1e-12)), 2),
        "rms_dbfs": round(20*math.log10(max(rms/full_scale, 1e-12)), 2),
        "crest_factor_db": round(20*math.log10(max(peak/full_scale, 1e-12) /
                                                   max(rms/full_scale, 1e-12)), 2),
        "zero_crossings_per_second": round(crossings/duration, 2) if duration else 0,
    }
    result.update(spectral_features(mono, rate))
    return result

def main() -> int:
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("directory", nargs="?", default="reference-audio/zenodo-tram-curve-noise")
    parser.add_argument("--output", default="reference-audio/wav-analysis.json")
    args = parser.parse_args()
    root = Path(args.directory)
    files = sorted(p for p in root.rglob("*") if p.is_file() and p.suffix.lower() == ".wav")
    results, errors = [], []
    print(f"[INFO] WAV files found: {len(files)}")
    for path in files:
        try:
            item = inspect(path)
            results.append(item)
            bands = item["band_power_percent"]
            print(f"[OK] {item['file']} | {item['duration_seconds']}s | {item['sample_rate_hz']}Hz | "
                  f"{item['channels']}ch | RMS {item['rms_dbfs']}dBFS | "
                  f"centroid {item['spectral_centroid_hz']}Hz | peak-bin "
                  f"{item['dominant_frequency_hz']}Hz | low/mid/high "
                  f"{bands.get('low_80_250_hz',0):.1f}/{bands.get('mid_1k_4k_hz',0):.1f}/"
                  f"{bands.get('high_4k_12k_hz',0):.1f}%")
        except (OSError, EOFError, wave.Error, ValueError, struct.error) as exc:
            errors.append({"file": str(path), "error": str(exc)})
            print(f"[ERROR] {path}: {exc}")
    output = Path(args.output)
    output.parent.mkdir(parents=True, exist_ok=True)
    output.write_text(json.dumps({
        "schema_version": 2,
        "analysis": {"method": "PCM level statistics plus Hann-windowed sampled radix-2 FFT",
                     "fft_size": FFT_SIZE, "max_windows_per_file": MAX_WINDOWS,
                     "bands_hz": {name: [lo, hi] for name, lo, hi in BANDS},
                     "warning": "Relative digital measurements only; not calibrated SPL or source separation."},
        "files": results, "errors": errors,
    }, indent=2), encoding="utf-8")
    print(f"[DONE] Report: {output}; analyzed={len(results)} errors={len(errors)}")
    return 1 if errors else (0 if results else 2)

if __name__ == "__main__":
    raise SystemExit(main())
