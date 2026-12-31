# Vehicle dynamics, ATO and traction-power roadmap

## Scope boundary

Audio asset acquisition and analysis are complete for the agreed range
`f10666b..369818a`. Do not restart that work unless a startup/runtime issue is
reported separately.

## Grade-aware longitudinal dynamics

Track elevation is sampled along the MTR route coordinate, not from the
vehicle's current block alone. The signed grade is converted to the gravity
component along the direction of travel. Uphill reduces acceleration and
increases the braking demand; downhill increases coasting/traction speed and
requires the ATO to anticipate speed limits and stops. Route speed limits,
signals and stopping points remain hard constraints.

## ATO notch policy

ATO uses discrete notches rather than only P5/N/B5:
- normal acceleration: P1-P5;
- P6-P7: only when the train is late and the configured recovery policy permits it;
- service braking: B1-B7, selecting the minimum notch that meets the required deceleration;
- EB: reserved for MTR's emergency/safety path and never emitted by the normal ATO controller.

A speed-error deadband, separate traction entry/exit thresholds and a minimum
notch dwell suppress rapid P5/N toggling. Safety braking bypasses the dwell.

## Electrical architecture (next implementation stage)

A world owns isolated electrical sections. Each section has one or more
substations defining supply type (DC/AC), nominal voltage, AC frequency,
source impedance/current limit, and regenerative absorption capability.
Vehicles declare compatible supply types, voltage range and AC frequency range.

The section solver aggregates traction draw and regenerative injection from
the active vehicle simulation registry. It solves section voltage and current
from the shared load, so one vehicle's regeneration can support another
vehicle's traction. The registry is driven by simulation activity and must not
force chunk loads. If a future rail-network adapter cannot determine section
membership without loading chunks, it must expose that limitation in the
substation UI and avoid loading chunks implicitly.

When voltage leaves the vehicle's operating range:
- traction is derated and then inhibited below the SIV/traction undervoltage threshold;
- SIV failure disables auxiliary loads such as headlights, tail lights and cabin lighting;
- pneumatic braking remains available;
- regenerative braking is inhibited above the configured regeneration cut-out voltage and the requested braking is transferred to pneumatic braking;
- EB remains independent of the electrical supply.

AC frequency is a supply compatibility property. The vehicle's traction converter is
modelled as rectifying AC to a DC link before the VVVF inverter; detailed converter
switching is outside the initial scope.

## Public telemetry API (next implementation stage)

Expose immutable snapshots for server-side and client-side consumers:
- contact-line voltage (V);
- traction motor current (A);
- brake-pipe, main-reservoir and brake-cylinder pressures (kPa);
- SIV state, traction availability and regenerative-brake availability.

Snapshots are read-only. Server state is authoritative; clients receive
synchronized snapshots. APIs must not expose mutable runtime objects.

## External energy-mod integration

Keep the core independent of any single energy mod. Provide an adapter SPI
and optional integrations selected only when the corresponding mod is present.
An adapter must declare whether it supports unloaded-world operation; if it
requires loaded chunks, the substation UI must explicitly show the requirement.
