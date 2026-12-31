# Physical sound model

This document records the acoustic mechanisms used by the generated PCM channels.
The implementation is a real-time, reduced-order approximation suitable for a
Minecraft simulation. It is **not** a complete TWINS implementation and does
not claim measured sound-pressure-level accuracy.

## Model structure

The renderer separates each sound into:

1. physical excitation (surface roughness, impact, airflow, friction, or vehicle motion);
2. a reduced-order response of the radiating structure (wheel, rail, sleeper,
   compressor casing, valve/pipe, or car-body/suspension modes);
3. bounded PCM output.

The state supplied by the MTR adapter is sampled from vehicle speed, configured
mass and brake-cylinder demand, and route geometry. Since MTR 4.0.5 does not
expose a measured wheel/rail roughness spectrum, detailed wheel/rail mobility,
compressor telemetry, or pneumatic reservoir state through the adapter, those
inputs are represented by explicit engineering assumptions. The main-reservoir
and compressor duty-cycle values are a reduced-order estimate, not MTR telemetry.

## Channel models

### Rolling noise

A deterministic broadband roughness signal is shaped into low- and high-spatial-
frequency components, then drives separate rail, wheel, and sleeper resonators.
Amplitude depends on speed and normal wheel load. This follows the TWINS
calculation structure: combined wheel/rail roughness, contact filtering,
wheel/rail interaction, structural vibration and sound radiation. The current
model uses representative modal filters rather than measured receptances.

### Rail joints and turnouts

Wheel passage frequency is calculated from speed divided by joint spacing.
Each passage excites rail, wheel and sleeper modal responses. Turnout-like
secondary impacts are added only when route geometry produces a non-zero
branch factor. This is still a geometric proxy; it is not a direct read of MTR
switch/frog topology or a measured joint profile.

### Flange / curve squeal

The flange channel is calibrated qualitatively against the supplied tunnel
reference. The renderer now derives contact excitation from creepage velocity,
a Stribeck-like static-to-kinetic friction transition, normal-load variation
and spatial wheel/rail microtexture. The friction-force change excites several
wheel/rail-side damped modes; upper modes are restrained while low-mid modes
remain dominant. This replaces independent per-sample noise as the primary
contact excitation. A separate multi-tap early-reflection stage adds tunnel
returns after the dry contact response, so contact physics and tunnel acoustics
are separate processing stages. Reflection delays are provisional and must be
calibrated for tunnel geometry and surface absorption.

The reference recording has strong energy below 1 kHz, with prominent narrow
spectral features near 54, 118, 441, 528 and 592 Hz in the supplied sample.
Those values are used as qualitative modal anchors, not universal wheel/rail
resonances. A predictive squeal model still needs measured wheel/rail contact
modes, rail-side transfer functions and a calibrated friction-creepage law.

### Compressor

Compressor shaft-cycle pulses excite casing and body resonances, with gear
orders and a small broadband mechanical component. Cycle frequency and load
depend on the estimated compressor flow and reservoir pressure. The MTR adapter
uses a simple reservoir-pressure hysteresis model because actual compressor
telemetry is not available.

### Brake exhaust / release

A falling brake-cylinder pressure produces an exhaust-flow proxy. Broadband
turbulence is passed through valve/pipe resonances. This avoids the old narrow,
fixed high-frequency whistle. A full model would solve compressible,
potentially choked flow through the actual valve geometry and its time-varying
opening area; those dimensions are not supplied by MTR.

### Suspension

The suspension channel uses spatial track input at each configured bogie centre,
then advances a two-mass vertical model (track-to-bogie primary suspension and
bogie-to-carbody secondary suspension). The resulting bogie/body accelerations
excite separate low-frequency body modes and higher structural modes. The
supplied suspension reference has most energy below 1 kHz, with prominent
features around 54, 118, 441, 528 and 592 Hz; these are qualitative calibration
anchors for the current structural resonator bank. Track excitation is a
combination of long-wave alignment, sleeper-support variation and spatially
correlated roughness rather than sample-rate white noise. Per-car masses,
spring rates and damping remain provisional until vehicle-specific measurements
are available.

## Per-car geometry and component models

Each `CarPhysicsConfig` now carries a `CarAcousticConfig`. Older settings
files and callers that do not contain this field receive explicit provisional
defaults. The acoustic configuration includes axle coordinates and bogie-centre
coordinates, bogie-frame mass, primary and secondary spring/damper coefficients,
brake-valve effective area and discharge coefficient, and compressor rated RPM
and nominal load.

Rail-joint impacts are generated independently for every configured axle
coordinate. The runtime combines the per-car acoustic configurations and offsets
successive cars by a provisional 20 m consist pitch. That pitch is a temporary
assumption and should become a per-car body-length/position field when the MTR
consist geometry is available.

Rolling excitation now uses independent spatial roughness profiles and response
paths for wheel, rail and sleeper instead of feeding one identical signal to
all three resonators. This is a reduced-order separation, not a full coupled
wheel/rail receptance solution.

The suspension renderer now integrates a two-mass vertical system: track input
acts on the bogie frame through the primary suspension, and the bogie frame
acts on the car body through the secondary suspension. The current car-body
mass is provisionally 35,000 kg; bogie-frame mass and spring/damper values are
per-car parameters. Lateral response remains an additional low-frequency input.

Curve squeal now estimates friction force from normal load, friction coefficient
and lateral creepage velocity using a saturating friction law. Frictional power
controls the broadband stick-slip excitation that drives wheel modes. It is
still not a full nonlinear transient contact solver and requires measured
friction-creepage curves and wheel modal data for calibration.

Brake exhaust now estimates effective valve opening from pressure-release rate
and computes compressible ideal-gas orifice mass flow, including choked and
unchoked regimes. Valve area and discharge coefficient are per-car parameters.
Because MTR does not expose actual valve position or reservoir pressure, the
opening estimate remains a proxy.

Compressor sound now uses configured shaft RPM to establish the fundamental
rotation order and adds second and third orders. Estimated reservoir pressure,
flow and configured nominal load modulate the order amplitudes. The runtime
reservoir remains a reduced-order estimate rather than telemetry.

## Tonality correction

The compressor channel no longer uses one-sample impulses at each shaft cycle.
It uses continuous shaft-order components (orders 1–4), low-level broadband
mechanical excitation, and small deterministic RPM variation. This reduces the
artificial vertical impulse comb while retaining rotation-order dependence.

The flange channel now uses temporal stick-slip excitation rather than only
spatially interpolated excitation. Its wheel-mode resonators have lower Q and
are retuned continuously by contact variation and frictional power. This is
intended to reduce persistent horizontal spectral lines. It remains a reduced
model: actual wheel/rail contact-patch modes and measured creep-force curves
are needed for validated squeal prediction.

## References

- D. J. Thompson, B. Hemsworth and N. Vincent, “Experimental validation of the
  TWINS prediction program for rolling noise, Part 1: Description of the model
  and method,” *Journal of Sound and Vibration* 193(1), 1996,
  https://doi.org/10.1006/jsvi.1996.0252
- T. Kitagawa, “The Influence of Wheel and Track Parameters on Rolling Noise,”
  *Quarterly Report of RTRI* 50(1), 2009,
  https://doi.org/10.2219/rtriqr.50.32
- D. J. Thompson, “Theoretical Modelling of Wheel-Rail Noise Generation,”
  *Proceedings of the Institution of Mechanical Engineers, Part F* 205(2),
  1991, https://doi.org/10.1243/PIME_PROC_1991_205_227_02
- T. X. Wu and D. J. Thompson, “On the impact noise generation due to a wheel
  passing over rail joints,” *Journal of Sound and Vibration* 267(3), 2003,
  https://doi.org/10.1016/S0022-460X(03)00709-0
- C. Glocker, E. Cataldi-Spinola and R. I. Leine, “Curve squealing of trains:
  Measurement, modelling and simulation,” *Journal of Sound and Vibration*
  324(1–2), 2009, https://doi.org/10.1016/j.jsv.2009.01.048
- T. Piechowiak, “Pneumatic train brake simulation method,” *Vehicle System
  Dynamics* 47(12), 2009, https://doi.org/10.1080/00423110802600946
- S. Zhao et al., “Expansion-chamber muffler for impulse noise of pneumatic
  frictional clutch and brake in mechanical presses,” *Applied Acoustics*
  67(6), 2006, https://doi.org/10.1016/j.apacoust.2005.09.007
- J. Rens, R. E. Clark and D. Howe, “Vibration analysis and control of
  reciprocating air-compressors,” *International Journal of Applied
  Electromagnetics and Mechanics* 15, 2002,
  https://doi.org/10.3233/JAE-2002-448
- M. Wang et al., “Estimation of vibration powers flowing to and out of a
  high-speed train bogie frame assisted by time-domain response reconstruction,”
  *Applied Acoustics*, 2022, https://doi.org/10.1016/j.apacoust.2021.108390

## Calibration still required for research-grade fidelity

The model should next be calibrated with representative wheel and rail roughness
spectra, wheel/rail/track frequency-response functions, rail-joint geometry,
turnout topology, wheel modal data, friction-versus-slip measurements, brake
valve orifice/opening curves, compressor speed/load curves, and per-vehicle
suspension stiffness/damping. Without these data, a paper-faithful numerical
prediction or absolute loudness claim would be misleading.


## Current limitations and next implementation stages

The current spatial roughness profile is deterministic procedural track input,
not a measured or standards-calibrated roughness spectrum. Its correlation
lengths are engineering placeholders. The four axle coordinates are likewise
representative defaults, not vehicle-specific bogie geometry. They must become
per-vehicle parameters before claiming vehicle-specific acoustic fidelity.

The next stages should introduce (in order):

1. Vehicle geometry input (axle positions, bogie centres, wheel load distribution).
2. Coupled wheel/rail/track receptance filters and contact filtering for rolling
   and joint impacts.
3. A two-stage primary/secondary suspension model with bogie-frame and car-body
   masses, spring rates and damping.
4. A friction-creepage model with a calibrated friction law and wheel modal data
   for curve squeal.
5. Pneumatic valve opening and compressible mass-flow states for brake exhaust.
6. Compressor shaft speed, compression order and mount transfer paths.

These are staged reduced-order models. The current implementation does not
claim full TWINS, measured roughness, or absolute sound-pressure-level accuracy.
