# Vehicle dynamics, ATO and traction-power model

## Scope

This document describes the current MTR4-Physics implementation for MTR 4.0.5 on Fabric 1.20.1. The vehicle simulation is server-authoritative. Client-side physics is prediction and presentation; the server remains the final authority for train motion and electrical permission.

Manual driving is kept separate from ATO control. The automatic-driving changes described below do not introduce jerk control.

## Longitudinal dynamics

The consist model aggregates per-car mass, motor output, motor count, brake-cylinder demand and rolling-stock configuration. It calculates traction, service-brake force, rolling resistance, aerodynamic resistance and the signed gravity component along the track.

Track grade is sampled along the MTR route coordinate. Uphill reduces acceleration and increases braking demand; downhill increases coasting speed and requires ATO to anticipate limits and stops.

The configured MTR acceleration is an upper target, not a replacement for the calculated physical acceleration. MTR route speed limits, signal protection, stopping coordinates and emergency braking remain safety constraints.

## ATO notch policy

ATO selects discrete MTR notches:
- Normal acceleration uses P1–P5. P6–P7 are available only through the delayed-service recovery policy.
- Speed-limit overspeed is corrected with B7. The physical speed is not directly overwritten with the speed-limit value. B7 is held until the speed has returned slightly below the limit.
- Station and signal stopping use B1–B7, selected from the remaining stopping distance and required deceleration. A stop-braking latch prevents a brief MTR target-speed refresh from releasing the brake while the train is still approaching the stop.
- Brake release and notch changes use hold times and hysteresis to reduce rapid B/N reversals.
- EB is reserved for MTR's native emergency/safety path. The normal ATO controller never generates EB.

The stop latch is reset at actual arrival or departure transitions, not on every tick of a stationary dwell. Manual-driving notch and physical integration remain unchanged.

## Electrical supply model

A world can contain independent electrical sections and substations. A substation defines:
- DC or AC supply type and nominal voltage;
- AC frequency where applicable;
- internal resistance and current limit;
- regenerative absorption capability and maximum voltage multiplier;
- physical dimension and position.

Rail-to-section bindings are stored per world. An explicit rail binding takes precedence over the siding-level section binding. If a rail has no valid binding after explicit mapping is configured, it is not silently energized by a nearby unrelated substation. The system does not force-load chunks or scan the world during vehicle simulation.

The section solver aggregates traction demand and regenerative injection. Regeneration from one train can support traction demand from another train on the same electrical section. Distance from a placed substation applies a continuous attenuation factor; it is not a fixed coverage radius.

### Vehicle electrical compatibility

The substation output voltage and a train's rated voltage are separate settings.

Each powered car's stable MTR vehicle definition ID (the resource-pack ID returned by `VehicleCar.getVehicleId()`) requires an explicit electrical compatibility profile. The editor obtains this ID from the currently selected Siding car; users do not enter an ID in the Siding physics settings, and the profile is stored globally by vehicle definition rather than by siding. The transient runtime vehicle instance ID is retained only for live demand, state and telemetry, and is never used as a profile key. If a consist contains multiple powered vehicle definitions, every distinct powered definition needs a profile. Their compatible voltage/frequency ranges are intersected and the strictest auxiliary, traction and regeneration thresholds are applied to the consist. A missing profile or incompatible set of profiles fails closed: the train receives no traction supply. A profile is not inferred from the attached substation or from a siding-level setting, because that would let the supply define the train's rating.

The profile specifies DC/AC type, allowed voltage range, AC frequency range, SIV minimum voltage, traction minimum voltage and regenerative cut-out voltage. Traction and auxiliary availability require the actual position-adjusted line voltage to be within the profile's allowed range.

For example, a 1500 V train profile will reject a 5 V supply as undervoltage and a 3000 V line as overvoltage. Regeneration is separately inhibited when the vehicle's configured cut-out voltage is reached. The regeneration cut-out latch remains active until the vehicle has stopped.

A per-definition profile is configured from the vehicle compatibility screen, which automatically selects the MTR resource-pack ID for the Siding car being edited. Changing the substation's nominal voltage does not modify the vehicle's rated voltage.

## Braking and pneumatic transition

The pneumatic model tracks brake-pipe (BP), main-reservoir (MR) and brake-cylinder (BC) pressure independently. Its initial reference values are BP 500 kPa and MR 850 kPa. The compressor starts at 85% of nominal MR pressure and stops at 98%.

When regenerative braking is available, the current blend assigns approximately 85% of requested service braking to regeneration and 15% to pneumatic braking. If regeneration capacity falls or electrical braking cuts out, the pneumatic contribution increases and reaches full requested pressure over approximately 350 ms. DC motor regeneration fades at low speed; the pneumatic share compensates for the unavailable portion.

These are reduced-order generic models. The calibration values are not measured specifications for a particular train and should be calibrated against vehicle-specific data where available.

## Public telemetry

The read-only Java API is `dev.oyama.mtr4physics.physics.VehicleStateApi`. The JCM scripting bridge is `VehicleStateJcmApi`. Published values include contact-line voltage, per-car motor current, BP, MR and BC pressure. Positive motor current represents traction draw; negative current represents regenerative return.

Server snapshots are authoritative. Nearby clients receive vehicle state snapshots at approximately 4 Hz; electrical permission state is synchronized each server tick.

## External electrical adapters

Other energy mods can integrate through `ExternalEnergyAdapterApi`. An adapter supplies a non-blocking snapshot for a named electrical section using data already available to it. It must not force-load chunks or perform broad world scans. An external adapter is used only when the internal substation source is disabled or unavailable.
