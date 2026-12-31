# Reference audio acquisition and curation

This directory describes real-recording sources for the MTR4-Physics sound channels.
Raw recordings are **not committed to Git**. Download them locally for analysis;
only derived, properly licensed game assets may later be packaged.

## Priority A: tram curve recordings

**Railway tram curving noise datasets** — University of Birmingham, recorded at
Birmingham New Street around a CAF Urbos 3 tram. The publication describes 110
raw WAV files (about 196 MB total) and matching CSV features for impact, rolling,
flanging and squeal noise. The CSV includes speed, direction, crowd level and
weather. This makes it the strongest candidate for FLANGE and ROLLING calibration.

- Audio record: https://zenodo.org/doi/10.5281/zenodo.10975444
- Processed data and code record: https://zenodo.org/records/10975445
- Dataset paper: https://www.nature.com/articles/s41597-025-04660-2
- Research group record: https://research.birmingham.ac.uk/en/datasets/railway-tram-curving-noise-datasets/

**Rights gate:** the processed-data record page is discoverable, but the raw-audio
record's exact license must be read from its record metadata before redistribution.
The downloader refuses unknown or non-allowlisted licenses. Do not infer that the
CSV/code license also applies to the WAV recordings. If metadata reports an
unrecognized license, stop and review the record's file-level rights manually.

Download (Python 3, standard library only):

```powershell
python tools/download_reference_audio.py
```

Files are written to `reference-audio/zenodo-tram-curve-noise/` and ignored by Git.

## Priority B: Infrabel train sounds

Infrabel publishes lineside recordings of passenger and freight trains, arrivals
and departures, several speed groups (90/120/160 km/h), seasonal recordings,
horns, braking, acceleration and wheel squeal. Sampling rates vary; some files
are level-normalized and some use A-weighting, so check metadata before comparing
amplitudes or treating them as raw source recordings.

- Sound library: https://opendata.infrabel.be/pages/treingeluiden/
- License: https://infrabel.opendatasoft.com/pages/license/

Infrabel states that its published open data uses CC0 and permits copying,
modification, distribution and commercial reuse. Keep source attribution in the
asset manifest as a provenance record. Download files from the official library
and record the exact original filename and dataset page in the manifest.

## Priority C: individual recordings

These are candidate sources, not automatically approved assets. Re-check the
license shown on the actual sound page at the time of acquisition and retain
creator/title/license attribution.

| Recording | Potential use | Rights noted on source page |
|---|---|---|
| Train Air Brake 02.wav — https://freesound.org/people/totalcult/sounds/388565/ | Brake release | CC0 |
| Train30.wav — https://freesound.org/people/LG/sounds/26841/ | In-car wheel/curve ambience | CC license; verify exact terms |
| Train29.wav — https://freesound.org/people/LG/sounds/26840/ | In-car wheel/curve ambience | Verify exact terms |
| Train31.wav — https://freesound.org/people/LG/sounds/26842/ | In-car wheel/curve ambience | Verify exact terms |
| Air compressor pumping up pressure — https://freesound.org/people/The-Sacha-Rush/sounds/455305/ | Compressor reference | CC0 |

Do not place a Freesound recording in the distributable mod JAR unless the sound
page's license permits redistribution and adaptation in this form. CC BY requires
creator attribution, source link and license notice. CC BY-NC is unsuitable for
a project that may be commercially distributed.

## Channel assignment and processing policy

| MTR4-Physics channel | First source to evaluate | Extraction strategy |
|---|---|---|
| ROLLING | Infrabel pass-bys; tram dataset | Extract steady passages; preserve speed metadata |
| RAIL_JOINT | Tram impact category; track-joint recordings | Extract short impacts; avoid unrelated wheel squeal |
| FLANGE | Tram flanging/squeal category; curve recordings | Separate low-mid rubbing from high-frequency squeal |
| BRAKE_AIR | Infrabel braking; Train Air Brake 02 | Segment valve opening/release; apply runtime flow gain |
| COMPRESSOR | Infrabel if compressor is isolated; CC0 compressor reference | Use only as provisional reference until rail compressor data exists |
| SUSPENSION | In-car/underframe recordings; tram dataset | Treat as mixed vibration ambience unless isolated bogie recording exists |

## Required analysis before packaging

For every acquired file, record source URL, creator, license identifier, sample
rate, bit depth, channel count, duration, peak, RMS and checksum. Then identify
clean regions and annotate operating context. Do not assume a whole train pass-by
is a pure channel: it often contains wheel/rail, traction, wind, brakes and
environment simultaneously.

The first integration should use real recordings as source layers, with runtime
control of gain, playback rate and event timing. Retain physically-derived
state calculations for choosing and modulating recordings; do not claim that a
mixed field recording is an isolated physical source.


## Local WAV analysis

After downloading and extracting the raw tram recordings, run:

```powershell
python tools/analyze_reference_audio.py
```

The analyzer writes `reference-audio/wav-analysis.json` and reports:

- PCM peak, RMS and crest factor (dBFS)
- zero-crossing rate
- dominant FFT bin and spectral centroid
- relative energy share in 20–80 Hz, 80–250 Hz, 250 Hz–1 kHz,
  1–4 kHz and 4–12 kHz bands

It uses a Hann-windowed 4096-point radix-2 FFT on up to 12 evenly distributed
windows per recording. It has no third-party Python dependency. Run its unit
tests with:

```powershell
python -m unittest discover -s tools -p "test_*.py" -v
```

**Interpretation limit:** the measurements are relative digital features, not
calibrated sound-pressure levels. The field recordings contain multiple sources;
a high-frequency share is not proof that a sample is pure flange squeal, and
low-frequency energy is not proof that it is suspension. Match these features
with the processed dataset's labels and speed/context fields before assigning
recordings to a runtime sound channel.
