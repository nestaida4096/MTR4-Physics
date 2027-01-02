package dev.oyama.mtr4physics.physics;

import dev.oyama.mtr4physics.MTR4Physics;
import dev.oyama.mtr4physics.sound.SoundEventModel;
import dev.oyama.mtr4physics.sound.MinecraftVehicleSoundEngine;
import dev.oyama.mtr4physics.physics.LateralDynamics;

import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ConcurrentMap;

/**
 * Adapter between the pinned MTR 4.0.5 Vehicle runtime and the standalone
 * physics model. Reflection is deliberately isolated here so the model does
 * not acquire compile-time dependencies on MTR's shaded implementation types.
 */
public final class VehiclePhysicsRuntime {
    private static final ConcurrentMap<String, RuntimeState> STATES = new ConcurrentHashMap<>();
    private static final long RUNTIME_STATE_RETENTION_MILLIS = 120_000;
    private static volatile long lastRuntimeStatePruneMillis;
    private static final Map<String, Field> FIELD_CACHE = new java.util.concurrent.ConcurrentHashMap<>();
    private static final java.util.Set<Class<?>> WARNED = java.util.concurrent.ConcurrentHashMap.newKeySet();
    private static final java.util.Set<String> UNBOUND_RAILS_LOGGED = java.util.concurrent.ConcurrentHashMap.newKeySet();
    private static final Map<String, Long> ELECTRICAL_DIAGNOSTIC_TIMES = new java.util.concurrent.ConcurrentHashMap<>();
    private static final Map<String, Long> STOP_DIAGNOSTIC_TIMES = new java.util.concurrent.ConcurrentHashMap<>();

    private VehiclePhysicsRuntime() {
    }

    /** Compact state description used by the stopped-train diagnostics. */
    public static String describeVehicleState(Object vehicle) {
        try {
            Object extra = read(vehicle, "vehicleExtraData");
            boolean clientside = Boolean.TRUE.equals(read(vehicle, "isClientside"));
            String manual = clientside ? "n/a(client)" : String.valueOf(invoke(vehicle, "isCurrentlyManual"));
            return "vehicle=" + read(vehicle, "id")
                    + " side=" + (clientside ? "client" : "server")
                    + " powerLevel=" + invoke(extra, "getPowerLevel")
                    + " siding=" + invoke(extra, "getSidingId")
                    + " speedMPerMs=" + read(vehicle, "speed")
                    + " railProgress=" + read(vehicle, "railProgress")
                    + " stoppingPoint=" + invoke(extra, "getStoppingPoint")
                    + " manual=" + manual;
        } catch (ReflectiveOperationException | RuntimeException exception) {
            return "stateUnavailable=" + exception.getClass().getSimpleName()
                    + ":" + String.valueOf(exception.getMessage());
        }
    }

    private static void electricalDiagnostic(String vehicleId, String pattern, Object... args) {
        long now = System.currentTimeMillis();
        Long previous = ELECTRICAL_DIAGNOSTIC_TIMES.put(vehicleId, now);
        if (previous == null || now - previous >= 2_000) {
            MTR4Physics.LOGGER.info(pattern, args);
        }
    }

    /**
     * MTR 4.0.5 Vehicle is a Transport-Simulation-Core data object, not a
     * Minecraft entity. Its dimension is owned by the Simulator in its
     * inherited Data reference; there is no Minecraft "world" field.
     */
    private static String safeDimension(Object vehicle) {
        try {
            Object data = read(vehicle, "data");
            Object dimension = read(data, "dimension");
            if (dimension == null) return null;
            String value = String.valueOf(dimension).trim();
            if (value.isEmpty() || "null".equals(value)) return null;
            return value.indexOf('/') >= 0 ? value.replace('/', ':') : value;
        } catch (ReflectiveOperationException | RuntimeException exception) {
            return null;
        }
    }

    /**
     * Undo MTR's standard movement when electrical traction is unavailable.
     * Also used after adapter exceptions and when a siding has no physics profile.
     */
    public static void enforceMovementSafety(Object vehicle, double speedAtStartMPerMs,
                                             double railProgressAtStart) {
        try {
            boolean clientside = Boolean.TRUE.equals(read(vehicle, "isClientside"));
            Object extra = read(vehicle, "vehicleExtraData");
            int powerLevel = ((Number) invoke(extra, "getPowerLevel")).intValue();
            if (clientside) {
                // Prediction was already calculated by apply() from the same model.
                // Do not run a second, conflicting rollback pass here.
                return;
            }
            if (powerLevel <= 0) return;
            long sidingId = ((Number) invoke(extra, "getSidingId")).longValue();
            String vehicleId = Long.toString(((Number) read(vehicle, "id")).longValue());
            List<CarPhysicsConfig> cars = WorldPhysicsSettingsManager.getCars(Long.toString(sidingId));
            ElectricalSystemModel.VehicleState state = ElectricalRuntime.state(vehicleId);
            ElectricalRuntime.ElectricalTelemetry measured = ElectricalRuntime.telemetry(vehicleId);
            boolean configured = !cars.isEmpty();
            boolean supplied = configured && state.tractionAvailable()
                    && measured.available() && measured.voltageV() > 1.0;
            if (!supplied) {
                write(vehicle, "speed", Math.max(0, speedAtStartMPerMs));
                write(vehicle, "railProgress", railProgressAtStart);
                if (!configured) ElectricalRuntime.setUnavailable(vehicleId);
            }
        } catch (ReflectiveOperationException | RuntimeException exception) {
            // Fail closed: if the adapter cannot inspect the vehicle, do not leave
            // MTR's already-applied positive-notch movement in place.
            try {
                write(vehicle, "speed", Math.max(0, speedAtStartMPerMs));
                write(vehicle, "railProgress", railProgressAtStart);
            } catch (ReflectiveOperationException | RuntimeException ignored) {
                MTR4Physics.LOGGER.error("Could not roll back MTR movement after physics adapter failure", exception);
            }
        }
    }


    /**
     * MTR can retain a previous stop reservation after the vehicle has already
     * passed it. Its cooldown path then takes min(previousStop, pathStop), which
     * can force railProgress backwards. Re-evaluate the blocked-rail distance
     * instead of reusing a reservation that is behind the server vehicle.
     */
    public static void clearStaleAutomaticStopReservation(Object vehicle) {
        try {
            if (Boolean.TRUE.equals(read(vehicle, "isClientside"))
                    || Boolean.TRUE.equals(invoke(vehicle, "isCurrentlyManual"))) return;

            double progress = ((Number) read(vehicle, "railProgress")).doubleValue();
            Object extra = read(vehicle, "vehicleExtraData");
            double previousStop = ((Number) invoke(extra, "getStoppingPoint")).doubleValue();
            if (!AutomaticStopTargetReconciliation.isStaleReservation(
                    false, progress, previousStop)) return;

            Field cooldown = findField(vehicle.getClass(), "stoppingCooldown");
            Class<?> type = cooldown.getType();
            if (type == long.class) {
                cooldown.setLong(vehicle, 0L);
            } else if (type == int.class) {
                cooldown.setInt(vehicle, 0);
            } else if (type == short.class) {
                cooldown.setShort(vehicle, (short) 0);
            } else if (type == byte.class) {
                cooldown.setByte(vehicle, (byte) 0);
            } else if (Number.class.isAssignableFrom(type)) {
                cooldown.set(vehicle, 0);
            }
        } catch (ReflectiveOperationException | RuntimeException ignored) {
            // The native MTR movement path remains authoritative if a field is unavailable.
        }
    }

    /**
     * getPathStoppingPoint() may compute its return value using the previous
     * ATO stop index, then update that index afterwards. If that old value is
     * already behind the vehicle, select the next future platform boundary
     * from the current immutable path.
     */
    public static double reconcileAutomaticPathStoppingPoint(
            Object vehicle, double computedStoppingPoint) {
        try {
            if (Boolean.TRUE.equals(read(vehicle, "isClientside"))
                    || Boolean.TRUE.equals(invoke(vehicle, "isCurrentlyManual"))) {
                return computedStoppingPoint;
            }

            double progress = ((Number) read(vehicle, "railProgress")).doubleValue();
            if (!Double.isFinite(progress) || !Double.isFinite(computedStoppingPoint)
                    || computedStoppingPoint >= progress - 1.0E-6) {
                return computedStoppingPoint;
            }

            Object extra = read(vehicle, "vehicleExtraData");
            Object pathObject = read(extra, "immutablePath");
            if (!(pathObject instanceof List<?> path) || path.isEmpty()) {
                return computedStoppingPoint;
            }

            List<Double> futureStops = new ArrayList<>();
            for (Object pathData : path) {
                long dwellTime = ((Number) invoke(pathData, "getDwellTime")).longValue();
                if (dwellTime > 0) {
                    futureStops.add(((Number) invoke(pathData, "getEndDistance")).doubleValue());
                }
            }

            double totalDistance = ((Number) invoke(extra, "getTotalDistance")).doubleValue();
            int repeatIndex = ((Number) invoke(extra, "getRepeatIndex2")).intValue();
            double railLength = ((Number) invoke(extra, "getRailLength")).doubleValue();
            double vehicleLength = ((Number) invoke(extra, "getTotalVehicleLength")).doubleValue();
            double journeyEnd = totalDistance
                    - (repeatIndex > 0 ? 0 : (railLength - vehicleLength) / 2.0);

            // A non-boundary value is likely supplied by a platform-stop addon.
            // Do not replace it with the raw end of a PathData segment.
            if (!AutomaticStopTargetReconciliation.isNativeStoppingTarget(
                    computedStoppingPoint, futureStops, journeyEnd)) {
                return computedStoppingPoint;
            }

            return AutomaticStopTargetReconciliation.nextForwardStop(
                    false, progress, computedStoppingPoint, futureStops, journeyEnd);
        } catch (ReflectiveOperationException | RuntimeException ignored) {
            return computedStoppingPoint;
        }
    }

    /**
     * MTR's stopped-station path uses exact PathData start-distance equality.
     * Normalize only when both the vehicle and MTR target are within tolerance
     * of the same boundary, keeping floating-point error out of that contract.
     */
    public static void normalizeStationStopPosition(Object vehicle) {
        try {
            if (Boolean.TRUE.equals(read(vehicle, "isClientside"))
                    || Boolean.TRUE.equals(invoke(vehicle, "isCurrentlyManual"))) return;
            double speedMps = Math.abs(((Number) read(vehicle, "speed")).doubleValue()) * 1000.0;
            if (speedMps > 0.05) return;

            Object extra = read(vehicle, "vehicleExtraData");
            double progress = ((Number) read(vehicle, "railProgress")).doubleValue();
            double stoppingPoint = ((Number) invoke(extra, "getStoppingPoint")).doubleValue();
            Object pathObject = read(extra, "immutablePath");
            if (!(pathObject instanceof List<?> path) || path.isEmpty()) return;

            List<Double> boundaries = new ArrayList<>(path.size());
            List<Double> nativeStops = new ArrayList<>();
            for (Object pathData : path) {
                double startDistance = ((Number) invoke(pathData, "getStartDistance")).doubleValue();
                boundaries.add(startDistance);
                long dwellTime = ((Number) invoke(pathData, "getDwellTime")).longValue();
                if (dwellTime > 0) {
                    nativeStops.add(((Number) invoke(pathData, "getEndDistance")).doubleValue());
                }
            }

            double totalDistance = ((Number) invoke(extra, "getTotalDistance")).doubleValue();
            int repeatIndex = ((Number) invoke(extra, "getRepeatIndex2")).intValue();
            double railLength = ((Number) invoke(extra, "getRailLength")).doubleValue();
            double vehicleLength = ((Number) invoke(extra, "getTotalVehicleLength")).doubleValue();
            double journeyEnd = totalDistance
                    - (repeatIndex > 0 ? 0 : (railLength - vehicleLength) / 2.0);
            // Third-party stop positions must be normalized by the addon that owns them.
            if (!AutomaticStopTargetReconciliation.isNativeStoppingTarget(
                    stoppingPoint, nativeStops, journeyEnd)) return;

            double normalized = StationStopBoundary.normalize(progress, stoppingPoint,
                    boundaries, StationStopBoundary.DEFAULT_TOLERANCE_METERS);
            if (Double.isFinite(normalized) && Math.abs(normalized - progress) > 1.0E-9) {
                write(vehicle, "railProgress", normalized);
            }
        } catch (ReflectiveOperationException | RuntimeException ignored) {
            // Tolerance normalization is a compatibility aid only; never interrupt MTR's stop simulation.
        }
    }

    /**
     * Owns the automatic stopped-state lifecycle: station dwell, doors, track
     * clearance and dispatch. Manual operation and client simulation remain on
     * MTR's native path.
     *
     * @return true when the Mod fully handled this stopped tick and MTR's
     *         simulateStopped implementation must be cancelled.
     */
    public static int handleAutomaticStopped(Object vehicle, long elapsedMillis,
            Object vehiclePositions, int currentIndex) {
        try {
            if (elapsedMillis < 0 || Boolean.TRUE.equals(read(vehicle, "isClientside"))
                    || Boolean.TRUE.equals(invoke(vehicle, "isCurrentlyManual"))) {
                return 0;
            }

            Object extra = read(vehicle, "vehicleExtraData");
            Object pathObject = read(extra, "immutablePath");
            if (!(pathObject instanceof List<?> path) || path.isEmpty()
                    ) {
                return 0;
            }

            double progress = ((Number) read(vehicle, "railProgress")).doubleValue();
            double speedMps = Math.abs(((Number) read(vehicle, "speed")).doubleValue()) * 1000.0;
            if (!Double.isFinite(progress) || speedMps > 0.05) return 0;

            // Resolve the path boundary from the actual stopped coordinate instead
            // of trusting simulateStopped's currentIndex. MTR may report the
            // preceding segment for an exact boundary (or retain an index selected
            // before the physics position was normalized).
            int stopPathIndex = Math.max(0, Math.min(currentIndex, path.size() - 1));
            double nearestBoundaryDistance = AutomaticStationControl.STOP_POSITION_EPSILON_METERS;
            for (int i = 0; i < path.size(); i++) {
                double boundary = ((Number) invoke(path.get(i), "getStartDistance")).doubleValue();
                double distance = Math.abs(progress - boundary);
                if (distance <= nearestBoundaryDistance) {
                    nearestBoundaryDistance = distance;
                    stopPathIndex = i;
                }
            }
            // A station is represented by the dwell time on the segment ending
            // at the platform boundary. Use that boundary as a second, direct
            // lookup so a stale/off-by-one currentIndex cannot suppress doors.
            Object previousPath = stopPathIndex > 0 ? path.get(stopPathIndex - 1) : null;
            boolean atNode = Math.abs(progress
                    - ((Number) invoke(path.get(stopPathIndex), "getStartDistance")).doubleValue())
                    <= AutomaticStationControl.STOP_POSITION_EPSILON_METERS;
            boolean stationStop = false;
            long totalDwellMillis = 0;
            for (int i = 0; i < path.size(); i++) {
                Object candidate = path.get(i);
                long dwell = ((Number) invoke(candidate, "getDwellTime")).longValue();
                double endDistance = ((Number) invoke(candidate, "getEndDistance")).doubleValue();
                if (dwell > 0 && Math.abs(progress - endDistance)
                        <= AutomaticStationControl.STOP_POSITION_EPSILON_METERS) {
                    previousPath = candidate;
                    stationStop = true;
                    totalDwellMillis = dwell;
                    stopPathIndex = Math.min(i + 1, path.size() - 1);
                    atNode = true;
                    break;
                }
            }
            if (!stationStop && previousPath != null) {
                long dwell = ((Number) invoke(previousPath, "getDwellTime")).longValue();
                double endDistance = ((Number) invoke(previousPath, "getEndDistance")).doubleValue();
                if (dwell > 0 && Math.abs(progress - endDistance)
                        <= AutomaticStationControl.STOP_POSITION_EPSILON_METERS) {
                    stationStop = true;
                    totalDwellMillis = dwell;
                }
            }
            long elapsedDwellMillis = ((Number) read(vehicle, "elapsedDwellTime")).longValue();

            RuntimeState runtimeState = stateFor(runtimeStateKey(
                    false, Long.toString(((Number) read(vehicle, "id")).longValue())));
            boolean newStopSession = !runtimeState.stopSessionInitialized
                    || runtimeState.stoppedPathIndex != stopPathIndex
                    || Math.abs(runtimeState.stoppedProgressM - progress)
                            > AutomaticStationControl.STOP_POSITION_EPSILON_METERS;
            if (newStopSession) {
                runtimeState.stopSessionInitialized = true;
                runtimeState.stoppedPathIndex = stopPathIndex;
                runtimeState.stoppedProgressM = progress;
                runtimeState.stationStop = stationStop;
                runtimeState.doorOpenRequested = false;
                runtimeState.doorCloseRemainingMillis = 0;
                runtimeState.atoState.resetForStop();
                runtimeState.lastObservedSpeedMps = 0;
            }

            // Keep the exact route coordinate as the stopped baseline. MTR's
            // path/occupancy calculations continue to use its own PathData.
            invokeWithCompatibleArguments(extra, "setStoppingPoint", progress);
            write(vehicle, "stoppingCooldown", 0L);

            boolean doorsOpen = ((Number) invoke(extra, "getDoorMultiplier")).intValue() > 0;
            boolean justClosedDoors = false;
            long doorCloseTime = AutomaticStationControl.doorCloseTimeMillis(totalDwellMillis);

            if (stationStop) {
                if (AutomaticStationControl.shouldOpenDoors(
                        elapsedDwellMillis, totalDwellMillis)) {
                    if (!doorsOpen) invokeWithCompatibleArguments(extra, "openDoors");
                    doorsOpen = true;
                    runtimeState.doorOpenRequested = true;
                    runtimeState.doorCloseRemainingMillis = 0;
                    setLastMovementTime(vehicle);
                } else if (AutomaticStationControl.shouldCloseDoors(
                        elapsedDwellMillis, totalDwellMillis) && doorsOpen) {
                    invokeWithCompatibleArguments(extra, "closeDoors");
                    doorsOpen = false;
                    runtimeState.doorOpenRequested = false;
                    runtimeState.doorCloseRemainingMillis =
                            AutomaticStationControl.DOOR_MOVE_TIME_MILLIS
                                    + AutomaticStationControl.DOOR_OPEN_DELAY_MILLIS;
                    justClosedDoors = true;
                }

                // Match MTR's dwell clock, including bounded schedule recovery.
                long deviationAdjustment = stationDwellDeviationAdjustment(
                        vehicle, elapsedDwellMillis, doorCloseTime, elapsedMillis);
                long nextElapsedDwell = Math.min(totalDwellMillis,
                        Math.max(0, elapsedDwellMillis + elapsedMillis + deviationAdjustment));
                write(vehicle, "elapsedDwellTime", nextElapsedDwell);
                elapsedDwellMillis = nextElapsedDwell;
                if (doorsOpen || elapsedDwellMillis < doorCloseTime) {
                    setLastMovementTime(vehicle);
                }
            } else if (doorsOpen) {
                // A non-platform signal stop must not leave a previous station's
                // door command open.
                invokeWithCompatibleArguments(extra, "closeDoors");
                doorsOpen = false;
                runtimeState.doorOpenRequested = false;
                runtimeState.doorCloseRemainingMillis =
                        AutomaticStationControl.DOOR_MOVE_TIME_MILLIS
                                + AutomaticStationControl.DOOR_OPEN_DELAY_MILLIS;
                justClosedDoors = true;
            }

            runtimeState.doorCloseRemainingMillis =
                    AutomaticStationControl.advanceDoorCloseTimer(
                            runtimeState.doorCloseRemainingMillis, elapsedMillis, justClosedDoors);

            int nextIndex = stopPathIndex;
            double departureProgress = progress;
            boolean reverseAtDeparture = false;
            if (atNode && stopPathIndex < path.size()) {
                nextIndex = ((Number) invoke(extra, "getRepeatIndex2")).intValue() > 0
                        && stopPathIndex >= ((Number) invoke(extra, "getRepeatIndex2")).intValue()
                        ? ((Number) invoke(extra, "getRepeatIndex1")).intValue()
                        : stopPathIndex;
                if (nextIndex < 0 || nextIndex >= path.size()) return 0;
                Object nextPath = path.get(nextIndex);
                reverseAtDeparture = previousPath != null
                        && Boolean.TRUE.equals(invokeWithCompatibleArguments(
                                previousPath, "isOppositeRail", nextPath));
                departureProgress = ((Number) invoke(nextPath, "getStartDistance")).doubleValue()
                        + (reverseAtDeparture
                                ? ((Number) invoke(extra, "getTotalVehicleLength")).doubleValue() : 0);
            }

            // A stopped vehicle at the first route boundary can still be at the
            // depot's defaultPosition. Setting railProgress to that exact value
            // leaves getIsOnRoute() false, so MTR simulateInDepot() resets speed
            // on the next tick. Mirror MTR startUp()'s positive depot-entry seed.
            double defaultPosition = ((Number) invoke(extra, "getDefaultPosition")).doubleValue();
            departureProgress = AutomaticStationControl.ensurePastDepotBoundary(
                    departureProgress, defaultPosition);

            double blockedDistance = ((Number) invokeWithCompatibleArguments(
                    vehicle, "railBlockedDistance", stopPathIndex, departureProgress,
                    0.0, vehiclePositions, true, false)).doubleValue();
            boolean trackClear = blockedDistance < 0;
            long nativeDoorCooldown = Math.max(0,
                    ((Number) read(vehicle, "doorCooldown")).longValue());
            long doorCloseWaitMillis = Math.max(
                    runtimeState.doorCloseRemainingMillis, nativeDoorCooldown);
            boolean canDepart = AutomaticStationControl.canDepart(
                    stationStop, elapsedDwellMillis, totalDwellMillis,
                    doorCloseWaitMillis, doorsOpen, trackClear);
            String diagnosticVehicleId = String.valueOf(read(vehicle, "id"));
            long diagnosticNow = System.currentTimeMillis();
            Long previousDiagnostic = STOP_DIAGNOSTIC_TIMES.put(diagnosticVehicleId, diagnosticNow);
            if (previousDiagnostic == null || diagnosticNow - previousDiagnostic >= 2_000) {
                double stoppingPoint = ((Number) invoke(extra, "getStoppingPoint")).doubleValue();
                int doorMultiplier = ((Number) invoke(extra, "getDoorMultiplier")).intValue();
                MTR4Physics.LOGGER.info(
                        "ATO_STOP_DIAG vehicle={} currentIndex={} resolvedIndex={} pathSize={} progress={} stoppingPoint={} speedMps={} stationStop={} dwell={}/{} doors={} doorMultiplier={} doorWaitMs={} blockedDistance={} trackClear={} canDepart={} elapsedMs={}",
                        diagnosticVehicleId, currentIndex, stopPathIndex, path.size(), progress,
                        stoppingPoint, speedMps, stationStop, elapsedDwellMillis, totalDwellMillis,
                        doorsOpen, doorMultiplier, doorCloseWaitMillis, blockedDistance,
                        trackClear, canDepart, elapsedMillis);
            }
            if (!canDepart) return 1;

            // Dispatch is now entirely owned by this Mod. Do not call MTR startUp:
            // its tiny fixed seed speed was below the physics departure detector's
            // transition threshold and could be reset to zero on the next tick.
            invokeWithCompatibleArguments(extra, "closeDoors");
            write(vehicle, "doorCooldown", 0L);
            write(vehicle, "railProgress", departureProgress);
            if (reverseAtDeparture) {
                write(vehicle, "reversed", !Boolean.TRUE.equals(read(vehicle, "reversed")));
            }
            double initialSpeedMPerMs =
                    AutomaticStationControl.INITIAL_DEPARTURE_SPEED_MPS / 1000.0;
            write(vehicle, "speed", initialSpeedMPerMs);
            write(vehicle, "elapsedDwellTime", 0L);
            write(vehicle, "atoOverride", false);
            setLastMovementTime(vehicle);
            invokeWithCompatibleArguments(extra, "setPowerLevel", 0);
            invokeWithCompatibleArguments(extra, "setSpeedTarget", initialSpeedMPerMs);
            invokeWithCompatibleArguments(vehicle, "setNextStoppingIndex");
            updateDepartureDeviationAdjustment(vehicle, extra, departureProgress);

            runtimeState.atoState.resetForStop();
            runtimeState.lastObservedSpeedMps = 0;
            runtimeState.previousSpeedMps = 0;
            runtimeState.stopSessionInitialized = false;
            runtimeState.stoppedPathIndex = -1;
            runtimeState.stationStop = false;
            runtimeState.doorOpenRequested = false;
            runtimeState.doorCloseRemainingMillis = 0;
            return 2;
        } catch (ReflectiveOperationException | RuntimeException exception) {
            String diagnosticVehicleId = "unknown";
            try { diagnosticVehicleId = String.valueOf(read(vehicle, "id")); }
            catch (ReflectiveOperationException | RuntimeException ignored) { }
            long diagnosticNow = System.currentTimeMillis();
            Long previousDiagnostic = STOP_DIAGNOSTIC_TIMES.put("error:" + diagnosticVehicleId, diagnosticNow);
            if (previousDiagnostic == null || diagnosticNow - previousDiagnostic >= 2_000) {
                MTR4Physics.LOGGER.error("ATO_STOP_DIAG_ERROR vehicle={} exception={} message={}",
                        diagnosticVehicleId, exception.getClass().getName(), exception.getMessage(), exception);
            }
            // Fall back to MTR's native stopped lifecycle if any pinned member
            // is unavailable. The caller only cancels after a complete handling.
            return 0;
        }
    }

    /** Reproduces MTR startUp's timetable-based speed adjustment without calling startUp. */
    private static void updateDepartureDeviationAdjustment(
            Object vehicle, Object extra, double departureProgress) throws ReflectiveOperationException {
        invokeWithCompatibleArguments(vehicle, "updateDeviation");
        Object siding = read(vehicle, "siding");
        Object pathObject = read(extra, "immutablePath");
        long deviation = ((Number) read(vehicle, "deviation")).longValue();
        int nextStoppingIndex = ((Number) read(vehicle, "nextStoppingIndexAto")).intValue();
        if (siding != null && pathObject instanceof List<?> path
                && deviation > 0 && nextStoppingIndex >= 0
                && nextStoppingIndex < path.size() - 1
                && ((Number) invoke(siding, "getDelayedVehicleSpeedIncreasePercentage")).intValue() > 0) {
            double endProgress = ((Number) invoke(path.get(nextStoppingIndex), "getEndDistance")).doubleValue();
            double distance = endProgress - departureProgress;
            long scheduledDuration = ((Number) invoke(vehicle, "getTimeAlongRoute", double.class, endProgress)).longValue()
                    - ((Number) invoke(vehicle, "getTimeAlongRoute", double.class, departureProgress)).longValue();
            long expectedDuration = Math.max(1, scheduledDuration - deviation);
            if (scheduledDuration > 0 && distance > 0) {
                double averageSpeed = distance / scheduledDuration;
                double expectedSpeed = distance / expectedDuration;
                double maximumIncrease = ((Number) invoke(
                        siding, "getDelayedVehicleSpeedIncreasePercentage")).doubleValue() / 100.0 + 1.0;
                write(vehicle, "deviationSpeedAdjustment",
                        Math.min(expectedSpeed / averageSpeed, maximumIncrease));
                return;
            }
        }
        write(vehicle, "deviationSpeedAdjustment", 1.0);
    }

    private static long stationDwellDeviationAdjustment(Object vehicle, long elapsedDwellMillis,
            long doorCloseTimeMillis, long elapsedMillis) {
        try {
            Object siding = read(vehicle, "siding");
            if (siding == null || elapsedDwellMillis < AutomaticStationControl.DOOR_CLOSE_SETTLE_MILLIS
                    || elapsedDwellMillis >= doorCloseTimeMillis) return 0;
            long deviation = ((Number) read(vehicle, "deviation")).longValue();
            if (deviation > 0) {
                int percentage = ((Number) invoke(siding, "getDelayedVehicleReduceDwellTimePercentage")).intValue();
                long adjustment = Math.min(deviation,
                        (doorCloseTimeMillis - elapsedDwellMillis) * percentage / 100);
                write(vehicle, "deviation", 0L);
                return adjustment;
            }
            if (deviation < 0 && Boolean.TRUE.equals(invoke(siding, "getEarlyVehicleIncreaseDwellTime"))) {
                long adjustment = Math.max(deviation, -elapsedMillis);
                write(vehicle, "deviation", deviation - adjustment);
                return adjustment;
            }
        } catch (ReflectiveOperationException | RuntimeException ignored) {
            // Optional schedule-dwell refinement; the base dwell remains correct.
        }
        return 0;
    }

    private static void setLastMovementTime(Object vehicle) throws ReflectiveOperationException {
        Object data = read(vehicle, "data");
        long currentMillis = ((Number) invoke(data, "getCurrentMillis")).longValue();
        write(vehicle, "lastMovementMillis", currentMillis);
    }

    /**
     * MTR scheduled depot dispatch calls Vehicle.startUp() directly from
     * Siding.tryStartUp(). This path does not pass through the automatic
     * station-stop controller, so discard ATO/brake-transition state from
     * the previous run when MTR has actually started the vehicle.
     * Manual driving remains on its native path.
     */
    public static void resetAutomaticStateAfterMtrStartUp(Object vehicle) {
        try {
            if (Boolean.TRUE.equals(read(vehicle, "isClientside"))
                    || Boolean.TRUE.equals(invoke(vehicle, "isCurrentlyManual"))) {
                return;
            }
            double speedMPerMs = ((Number) read(vehicle, "speed")).doubleValue();
            if (!Double.isFinite(speedMPerMs) || speedMPerMs <= 0) return;

            String vehicleId = Long.toString(((Number) read(vehicle, "id")).longValue());
            resetAutomaticMovementState(stateFor(runtimeStateKey(false, vehicleId)));
            // The client predicts movement with a separate RuntimeState keyed by
            // the same MTR vehicle ID. Clear it too, so dispatch cannot inherit
            // braking state from the vehicle previous run.
            RuntimeState clientState = STATES.get(runtimeStateKey(true, vehicleId));
            if (clientState != null) resetAutomaticMovementState(clientState);
        } catch (ReflectiveOperationException | RuntimeException exception) {
            MTR4Physics.LOGGER.error(
                    "Could not reset automatic physics state after MTR startup", exception);
        }
    }

    private static void resetAutomaticMovementState(RuntimeState runtimeState) {
        runtimeState.atoState.resetForStop();
        runtimeState.brakeTransitionState.reset();
        runtimeState.previousSpeedMps = 0;
        runtimeState.lastObservedSpeedMps = 0;
        runtimeState.stopSessionInitialized = false;
        runtimeState.stoppedPathIndex = -1;
        runtimeState.stationStop = false;
        runtimeState.doorOpenRequested = false;
        runtimeState.doorCloseRemainingMillis = 0;
    }

    public static boolean isManual(Object vehicle) {
        try {
            Object extra = read(vehicle, "vehicleExtraData");
            boolean clientside = Boolean.TRUE.equals(read(vehicle, "isClientside"));
            return clientside
                    ? Boolean.TRUE.equals(invoke(extra, "getIsCurrentlyManual"))
                    : Boolean.TRUE.equals(invoke(vehicle, "isCurrentlyManual"));
        } catch (ReflectiveOperationException | RuntimeException exception) {
            // Do not move the manual path into the new integration hook if its state is unknown.
            return true;
        }
    }

    public static void apply(Object vehicle, double speedAtStartMPerMs, double railProgressAtStart, long elapsedMillis) {
        applyInternal(vehicle, speedAtStartMPerMs, railProgressAtStart, elapsedMillis, false);
    }

    /** Applies automatic physics and owns progress integration before MTR's progress update. */
    public static boolean applyBeforeProgress(Object vehicle, double speedAtStartMPerMs,
                                              double railProgressAtStart, long elapsedMillis) {
        return applyInternal(vehicle, speedAtStartMPerMs, railProgressAtStart, elapsedMillis, true);
    }

    private static boolean applyInternal(Object vehicle, double speedAtStartMPerMs,
                                         double railProgressAtStart, long elapsedMillis,
                                         boolean integrateProgressInMtr) {
        boolean progressIntegratedByMod = false;
        String entryVehicleId = "UNKNOWN";
        try {
            entryVehicleId = Long.toString(((Number) read(vehicle, "id")).longValue());
            boolean entryClient = Boolean.TRUE.equals(read(vehicle, "isClientside"));
            Object entryExtra = read(vehicle, "vehicleExtraData");
            int entryPower = ((Number) invoke(entryExtra, "getPowerLevel")).intValue();
            long entrySiding = ((Number) invoke(entryExtra, "getSidingId")).longValue();
            electricalDiagnostic(entryVehicleId,
                    "Vehicle physics apply entered: vehicle={} side={} elapsedMs={} powerLevel={} siding={} speedStart={} progressStart={}",
                    entryVehicleId, entryClient ? "client" : "server", elapsedMillis,
                    entryPower, entrySiding, speedAtStartMPerMs, railProgressAtStart);
            if (elapsedMillis <= 0) {
                electricalDiagnostic(entryVehicleId,
                        "Vehicle physics apply skipped: vehicle={} reason=NON_POSITIVE_ELAPSED elapsedMs={}",
                        entryVehicleId, elapsedMillis);
                return false;
            }
            Object extra = entryExtra;
            long sidingId = ((Number) invoke(extra, "getSidingId")).longValue();
            int powerLevel = ((Number) invoke(extra, "getPowerLevel")).intValue();
            double mtrAcceleration = ((Number) invoke(extra, "getAcceleration")).doubleValue();
            double speedAfterMtr = ((Number) read(vehicle, "speed")).doubleValue();
            double railProgress = ((Number) read(vehicle, "railProgress")).doubleValue();
            boolean clientside = Boolean.TRUE.equals(read(vehicle, "isClientside"));
            // MTR reconstructs client Vehicle objects when serialized updates arrive.
            // Key mutable prediction/pressure state by the stable MTR ID and logical side,
            // not by the short-lived Java wrapper instance.
            String runtimeVehicleId = Long.toString(((Number) read(vehicle, "id")).longValue());
            RuntimeState runtimeState = stateFor(runtimeStateKey(clientside, runtimeVehicleId));
            // Keep departure detection independent from later physics/telemetry work.
            // If a downstream stage fails, the next tick must not repeatedly look like
            // the first moving tick and bypass the normal acceleration calculation.
            double previousObservedSpeedMps = runtimeState.lastObservedSpeedMps;
            double observedSpeedMps = speedAfterMtr * 1000.0;
            if (Double.isFinite(observedSpeedMps) && observedSpeedMps >= 0) {
                runtimeState.lastObservedSpeedMps = observedSpeedMps;
            } else {
                observedSpeedMps = previousObservedSpeedMps;
            }

            List<CarPhysicsConfig> configured = clientside
                    ? ClientPhysicsSettingsCache.get(sidingId)
                    : WorldPhysicsSettingsManager.getCars(Long.toString(sidingId));
            electricalDiagnostic(runtimeVehicleId,
                    "Vehicle electrical trace: vehicle={} side={} siding={} powerLevel={} cars={} progress={} speedMPerMs={}",
                    runtimeVehicleId, clientside ? "client" : "server", sidingId, powerLevel,
                    configured.size(), railProgress, speedAtStartMPerMs);
            if (configured.isEmpty()) {
                // Keep the transition detector synchronized even when this consist
                // has no physics profile yet; otherwise every later moving tick can
                // be mistaken for the first departure tick.
                runtimeState.previousSpeedMps = Math.max(0.0, speedAfterMtr * 1000.0);
                electricalDiagnostic(runtimeVehicleId,
                        "Vehicle electrical trace rejected: vehicle={} reason=NO_CAR_PHYSICS_PROFILE siding={}",
                        runtimeVehicleId, sidingId);
                ElectricalRuntime.setUnavailable(runtimeVehicleId);
                if (!clientside) {
                    // Publish explicit zero/unavailable values even without a per-car
                    // profile. A stopped or automatically operated vehicle must not
                    // leave the HUD waiting indefinitely for its first state packet.
                    long vehicleId = Long.parseLong(runtimeVehicleId);
                    VehicleTelemetryApi.publish(new VehicleTelemetryApi.Snapshot(
                            runtimeVehicleId, System.currentTimeMillis(),
                            0, 0, 0, 0, 0,
                            false, false, false, true, true));
                    VehicleStateApi.publish(vehicleId, 0, List.of(), 0, 0, 0);
                    double[] position = trackPosition(vehicle, railProgressAtStart);
                    VehicleStateApi.publishPosition(vehicleId, safeDimension(vehicle),
                            position[0], position[1], position[2]);
                }
                return false;
            }

            boolean manual = clientside
                    ? Boolean.TRUE.equals(invoke(extra, "getIsCurrentlyManual"))
                    : Boolean.TRUE.equals(invoke(vehicle, "isCurrentlyManual"));
            // Preserve the existing manual-operation path. The additional arrival
            // and dwell guards are automatic-only; manual traction/braking integration
            // remains unchanged.
            boolean startedThisTick = !manual
                    ? AutomaticStopAlignment.isStartingFromStop(
                            previousObservedSpeedMps, observedSpeedMps)
                    : !clientside && speedAtStartMPerMs <= 0 && speedAfterMtr > 0;
            boolean arrivedThisTick = !manual
                    && speedAtStartMPerMs > 0 && speedAfterMtr <= 0;
            boolean remainedStoppedThisTick = !manual
                    && speedAtStartMPerMs <= 0 && speedAfterMtr <= 0;
            boolean preserveMtrMovementState = startedThisTick
                    || arrivedThisTick || remainedStoppedThisTick;
            if (AutomaticStopAlignment.shouldResetAtoState(
                    manual, startedThisTick, arrivedThisTick, remainedStoppedThisTick)) {
                // Keep both logical sides reset for the entire station dwell. MTR may
                // enter simulateStopped without exposing a separate moving-tick
                // arrival transition to this adapter.
                runtimeState.atoState.resetForStop();
            }
            double targetSpeedMps = ((Number) invoke(extra, "getSpeedTarget")).doubleValue() * 1000.0;
            double mtrStoppingPoint = ((Number) invoke(extra, "getStoppingPoint")).doubleValue();
            double stoppingDistanceM = mtrStoppingPoint - railProgress;
            double grade = estimateGradeSlope(vehicle, railProgressAtStart, 4.0);
            double gradeAcceleration = GradeModel.accelerationAlongTrackMps2(grade);
            double rollingDeceleration = 9.80665 * 0.0025;

            // Run the same ATO decision on both logical sides so client prediction
            // does not keep applying a stale MTR notch while the server's notch
            // update is in transit. Only the server writes the authoritative notch;
            // the client's selected value is local to this physics prediction.
            // MTR's native -8 EB remains authoritative and manual driving is unchanged.
            if (!manual && powerLevel > -8 && !preserveMtrMovementState) {
                double maxAcceleration = Math.max(0, mtrAcceleration * 1_000_000.0);
                double mtrMaximumDeceleration = Math.max(0,
                        ((Number) invoke(extra, "getDeceleration")).doubleValue() * 1_000_000.0);
                double physicalMaximumDeceleration = BrakeModel.brakingDecelerationMps2(
                        configured, BrakeModel.Calibration.provisionalDefault());
                double maxDeceleration = AtoController.conservativeServiceDeceleration(
                        mtrMaximumDeceleration, physicalMaximumDeceleration);
                double theoreticalB5Deceleration = B5StoppingEnvelope.netB5Deceleration(
                        maxDeceleration, gradeAcceleration, rollingDeceleration);
                double b5Deceleration = runtimeState.observedB5DecelerationMps2 > 0
                        ? Math.min(theoreticalB5Deceleration,
                                runtimeState.observedB5DecelerationMps2)
                        : theoreticalB5Deceleration;
                boolean delayed = optionalNumber(vehicle, "deviation", 0) > 0
                        || clientside && powerLevel >= 6;
                int selectedNotch = AtoController.selectNotchWithB5Deceleration(
                        runtimeState.atoState,
                        Math.max(0, speedAtStartMPerMs * 1000.0),
                        targetSpeedMps, stoppingDistanceM,
                        maxAcceleration, maxDeceleration, b5Deceleration,
                        delayed, elapsedMillis);
                if (!clientside) {
                    invoke(extra, "setPowerLevel", int.class, selectedNotch);
                }
                powerLevel = selectedNotch;
            }

            double tractionScale = powerLevel > 0 ? Math.min(1.4, powerLevel / 5.0) : 0.0;
            double brakeScale = powerLevel < 0 ? Math.min(1.0, Math.abs(powerLevel) / 7.0) : 0.0;

            // Regeneration needs both a receptive electrical section and a moving
            // motor. Electrical compatibility alone must never create standstill current.
            double regenerationSpeedMps = Math.max(0, speedAtStartMPerMs * 1000.0);
            double regenerativeKw = powerLevel < 0 && powerLevel > -8
                    && regenerationSpeedMps > 0.05
                    ? configured.stream().filter(CarPhysicsConfig::motorized)
                    .mapToDouble(car -> car.motorPowerKwPerMotor() * car.motorCount()
                            * MotorControlModel.regenerativeFactor(car,
                                    Math.min(0.85, brakeScale * 0.85), regenerationSpeedMps)).sum() : 0;

            // Electrical section membership is an explicit persisted mapping. No
            // chunk is loaded or queried by this path; an unmapped train is unpowered.
            ElectricalSystemModel.VehicleState electricalState = null;
            boolean electricalStateKnown = false;
            if (clientside) {
                VehicleTelemetryApi.Snapshot authoritative = VehicleTelemetryApi.getLatest(runtimeVehicleId).orElse(null);
                // getLatest() is empty once the last packet receipt is stale.
                // Do not compare a server-originated sample timestamp against the
                // client wall clock: the clocks are not guaranteed to be synchronized.
                boolean fresh = authoritative != null;
                electricalStateKnown = fresh;
                boolean supplied = fresh && authoritative.tractionAvailable()
                        && authoritative.electricalDataAvailable()
                        && authoritative.contactLineVoltageV() > 1.0;
                // A missing/stale packet is not proof of a power failure. Keep client
                // prediction running until an authoritative snapshot arrives; the
                // server-side interlock below remains decisive and corrects prediction.
                boolean predictionAllowed = !fresh || supplied;
                // Preserve independent authoritative fields; traction permission is not regeneration permission.
                electricalState = new ElectricalSystemModel.VehicleState(
                        !fresh || authoritative.electricalDataAvailable(),
                        !fresh || authoritative.sivAvailable(),
                        predictionAllowed,
                        !fresh || authoritative.regenerativeBrakingAvailable(),
                        fresh ? authoritative.tractionPowerFactor() : 1.0);
                if (powerLevel > 0 && fresh) {
                    tractionScale = supplied
                            ? tractionScale * authoritative.tractionPowerFactor() : 0;
                }
            } else {
                ElectricalSystemModel.Substation nearby = resolveSubstation(vehicle, extra, railProgress, sidingId);
                String sectionId = nearby == null ? null : nearby.sectionId();
                electricalDiagnostic(runtimeVehicleId,
                        "Vehicle electrical trace resolution: vehicle={} dimension={} siding={} section={} substation={} sourceEnabled={} type={} voltage={}V positionProgress={}",
                        runtimeVehicleId, safeDimension(vehicle), sidingId, sectionId,
                        nearby == null ? "NONE" : nearby.sectionId(),
                        nearby != null && nearby.internalSourceEnabled(),
                        nearby == null ? "NONE" : nearby.supplyType(),
                        nearby == null ? 0.0 : nearby.nominalVoltageV(), railProgress);
                double tractionScaleForDemand = tractionScale;
                double tractionSpeedMps = Math.max(0, speedAtStartMPerMs * 1000.0);
                double tractionKw = powerLevel > 0 ? configured.stream()
                        .filter(CarPhysicsConfig::motorized)
                        .mapToDouble(car -> car.motorPowerKwPerMotor() * car.motorCount()
                                * MotorControlModel.tractionFactor(car, tractionScaleForDemand,
                                        tractionSpeedMps)).sum() : 0;
                ElectricalSystemModel.VehicleCompatibility vehicleCompatibility =
                        resolveVehicleCompatibility(extra, configured);
                ElectricalSystemModel.Substation supply = null;
                if (sectionId != null) {
                    supply = attenuatedSupply(nearby, vehicle, railProgress, vehicleCompatibility);
                    if (supply == null) {
                        ElectricalRuntime.setUnavailable(runtimeVehicleId);
                        electricalStateKnown = true;
                        electricalState = new ElectricalSystemModel.VehicleState(false, false, false, false, 0);
                    } else {
                        // The section is solved once at END_SERVER_TICK. Until this
                        // vehicle has a completed solve, use the unloaded-supply
                        // compatibility result, matching the client's first-tick prediction.
                        boolean previousSolveAvailable =
                                ElectricalRuntime.hasSolvedState(runtimeVehicleId);
                        ElectricalRuntime.updateWithCompatibility(runtimeVehicleId, sectionId, vehicleCompatibility,
                                tractionKw, regenerativeKw, supply,
                                Math.max(0, speedAtStartMPerMs * 1000.0));
                        electricalStateKnown = previousSolveAvailable;
                        electricalState = previousSolveAvailable
                                ? ElectricalRuntime.state(runtimeVehicleId)
                                : evaluateUnloadedSupply(supply, vehicleCompatibility);
                    }
                    electricalDiagnostic(runtimeVehicleId,
                            "Vehicle electrical trace demand: vehicle={} section={} supplyValid={} tractionKw={} regenKw={} returnedState={} telemetry={}V/{}A available={}",
                            runtimeVehicleId, sectionId, supply != null, tractionKw, regenerativeKw,
                            electricalState, ElectricalRuntime.telemetry(runtimeVehicleId).voltageV(),
                            ElectricalRuntime.telemetry(runtimeVehicleId).currentA(),
                            ElectricalRuntime.telemetry(runtimeVehicleId).available());
                } else {
                    electricalDiagnostic(runtimeVehicleId,
                            "Vehicle electrical trace rejected: vehicle={} reason=NO_SUBSTATION_OR_POSITION_RESOLUTION siding={} progress={}",
                            runtimeVehicleId, sidingId, railProgress);
                    ElectricalRuntime.setUnavailable(runtimeVehicleId);
                    electricalStateKnown = true;
                    electricalState = new ElectricalSystemModel.VehicleState(false, false, false, false, 0);
                }
                if (powerLevel > 0) {
                    // Require both the server's traction permission and a non-zero
                    // solved contact-line voltage. This prevents a stale section state
                    // from authorizing traction after supply loss.
                    ElectricalRuntime.ElectricalTelemetry solved = ElectricalRuntime.telemetry(runtimeVehicleId);
                    boolean tractionPermitted = electricalState.tractionAvailable()
                            && (!electricalStateKnown || solved.available() && solved.voltageV() > 1.0);
                    tractionScale = tractionPermitted
                            ? tractionScale * electricalState.tractionPowerFactor() : 0;
                    if (!tractionPermitted) {
                        // Do not leave a large, physically impossible traction load
                        // on a low-voltage or over-voltage-incompatible section.
                        if (supply != null) {
                            ElectricalRuntime.updateWithCompatibility(runtimeVehicleId, sectionId, vehicleCompatibility,
                                    0, 0, supply,
                                    Math.max(0, speedAtStartMPerMs * 1000.0));
                            electricalState = ElectricalRuntime.state(runtimeVehicleId);
                            electricalStateKnown = ElectricalRuntime.hasSolvedState(runtimeVehicleId);
                        }
                        MTR4Physics.LOGGER.debug(
                                "Traction inhibited: vehicle={} notch={} voltage={}V available={} tractionAvailable={}",
                                runtimeVehicleId, powerLevel, solved.voltageV(), solved.available(),
                                electricalState.tractionAvailable());
                    }
                }
                if (powerLevel < 0 && !electricalState.regenerativeBrakingAvailable()) {
                    // Remove regenerative demand from the shared section immediately
                    // after cut-out so measured motor current also becomes zero.
                    if (supply != null) {
                        ElectricalRuntime.updateWithCompatibility(runtimeVehicleId, sectionId, vehicleCompatibility,
                                0, 0, supply,
                                Math.max(0, speedAtStartMPerMs * 1000.0));
                        electricalState = ElectricalRuntime.state(runtimeVehicleId);
                    }
                    regenerativeKw = 0;
                }
            }

            double dcRegenerationCapability = MotorControlModel.regenerativeCapability(
                    configured, regenerationSpeedMps);
            boolean regenerationAvailable = RegenerativeBrakeEligibility.isActive(
                    powerLevel, regenerationSpeedMps, regenerativeKw,
                    electricalState != null && electricalState.regenerativeBrakingAvailable(),
                    dcRegenerationCapability);
            double effectiveBrakeScale = brakeScale;
            double regenerativeDeceleration = 0;
            if (powerLevel < 0 && powerLevel > -8) {
                BrakeTransitionModel.Output brakeBlend = BrakeTransitionModel.advance(
                        runtimeState.brakeTransitionState, brakeScale, regenerationAvailable,
                        0.35, elapsedMillis / 1000.0);
                // Electrical braking vanishes immediately at cut-out. Pneumatic
                // pressure then rises over 350 ms, creating a measurable deceleration dip.
                effectiveBrakeScale = brakeBlend.pneumaticFraction()
                        + brakeBlend.regenerativeFraction() * (1.0 - dcRegenerationCapability);
                regenerativeDeceleration = BrakeModel.brakingDecelerationMps2(
                        configured, BrakeModel.Calibration.provisionalDefault())
                        * brakeBlend.regenerativeFraction() * dcRegenerationCapability;
            } else {
                BrakeTransitionModel.advance(runtimeState.brakeTransitionState, 0,
                        regenerationAvailable, 0.35, elapsedMillis / 1000.0);
            }
            double speedMps = Math.max(0,
                    (startedThisTick ? speedAfterMtr : speedAtStartMPerMs) * 1000.0);
            List<CarPhysicsConfig> effective = new ArrayList<>(configured.size());
            for (CarPhysicsConfig car : configured) {
                boolean tractionEnabled = powerLevel > 0 && car.motorized();
                double carTractionFactor = tractionEnabled
                        ? MotorControlModel.tractionFactor(car, tractionScale, speedMps) : 0;
                effective.add(new CarPhysicsConfig(
                        tractionEnabled, car.motorType(), car.massKg(),
                        tractionEnabled ? car.motorPowerKwPerMotor() * carTractionFactor : 0,
                        tractionEnabled ? car.motorsPerBogie() : 0,
                        car.bogieCount(), effectiveBrakeScale * car.brakeCylinderPressureKpa(),
                        car.acoustics()));
            }

            double accelerationLimit = powerLevel > 0
                    ? Math.max(0, mtrAcceleration * 1_000_000.0 * tractionScale) : 0;
            double acceleration = TrainPhysics.accelerationWithGradeAndNotches(
                    effective, speedMps, 1.0, 1.0, grade, accelerationLimit,
                    BrakeModel.Calibration.provisionalDefault()) - regenerativeDeceleration;

            // Keep the integration interval; jerk limiting is intentionally disabled
            // on both sides while client/server synchronization is being isolated.
            double dt = elapsedMillis / 1000.0;
            if (!manual && powerLevel == -5 && speedMps > 0.5) {
                double maximumNetB5 = B5StoppingEnvelope.netB5Deceleration(
                        Math.max(0, BrakeModel.brakingDecelerationMps2(
                                configured, BrakeModel.Calibration.provisionalDefault())),
                        gradeAcceleration, rollingDeceleration);
                runtimeState.observedB5DecelerationMps2 =
                        B5StoppingEnvelope.updateObservedDeceleration(
                                runtimeState.observedB5DecelerationMps2,
                                -acceleration, maximumNetB5);
            }
            double candidateMps = Math.max(0, speedMps + acceleration * dt);

            // Hard server-side interlock: with a positive power command but no
            // electrical traction permission, the commanded notch is preserved
            // while this physics step cannot increase vehicle speed.
            if (powerLevel > 0) {
                boolean supplied;
                if (clientside) {
                    supplied = electricalState != null && electricalState.tractionAvailable();
                } else {
                    ElectricalRuntime.ElectricalTelemetry measured = ElectricalRuntime.telemetry(runtimeVehicleId);
                    supplied = electricalState != null && electricalState.tractionAvailable()
                            && (!electricalStateKnown || measured.available() && measured.voltageV() > 1.0);
                }
                if (!supplied) candidateMps = Math.min(candidateMps, speedMps);
            }

            // Keep route/signal limits and MTR's stop envelope as hard constraints.
            // Manual neutral is allowed to coast downhill up to the manual speed limit.
            double speedCapMps;
            if (powerLevel <= -8 || (!manual && targetSpeedMps < 0)) {
                speedCapMps = Math.max(0, speedAfterMtr * 1000.0);
            } else if (manual) {
                speedCapMps = ((Number) invoke(extra, "getMaxManualSpeed")).doubleValue() * 1000.0;
            } else {
                // Automatic speed-limit violations are recovered with B7 in the
                // ATO controller. Do not snap the physical speed to the limit.
                speedCapMps = Double.POSITIVE_INFINITY;
            }
            if (Double.isFinite(speedCapMps)) {
                candidateMps = Math.min(candidateMps, Math.max(0, speedCapMps));
            }
            if (!clientside) {
                candidateMps = AutomaticStopAlignment.retainApproachSpeed(
                        manual, preserveMtrMovementState, targetSpeedMps, candidateMps,
                        Math.max(0, speedAfterMtr * 1000.0), speedMps, stoppingDistanceM,
                        StationStopBoundary.DEFAULT_TOLERANCE_METERS);
            }
            // If our physical braking reaches zero before MTR's native stopping
            // envelope does, stopping at railProgressAtStart leaves the consist just
            // short of the exact PathData boundary. MTR then treats it as a stop
            // outside a station and may immediately dispatch it again. In automatic
            // operation, finish this stop at MTR's explicit stopping coordinate.
            boolean stoppedEarlyAtMtrTarget = AutomaticStopAlignment.shouldPreservePostMtrPosition(
                    manual, preserveMtrMovementState, targetSpeedMps, candidateMps);
            double appliedMps = preserveMtrMovementState
                    ? Math.max(0, speedAfterMtr * 1000.0)
                    : stoppedEarlyAtMtrTarget ? 0 : candidateMps;
            double appliedMPerMs = appliedMps / 1000.0;
            double finalRailProgress;
            if (integrateProgressInMtr && !manual) {
                // The Mixin suppresses MTR's following speed * elapsed progress
                // update. This Mod writes the trapezoid-integrated position here.
                write(vehicle, "speed", appliedMPerMs);
                if (preserveMtrMovementState && !startedThisTick) {
                    finalRailProgress = railProgress;
                } else if (stoppedEarlyAtMtrTarget && Double.isFinite(mtrStoppingPoint)
                        && mtrStoppingPoint >= railProgress) {
                    finalRailProgress = mtrStoppingPoint;
                } else {
                    finalRailProgress = MtrProgressIntegration.nextProgressTrapezoidal(
                            railProgress, Math.max(0, speedAtStartMPerMs * 1000.0),
                            appliedMps, elapsedMillis, mtrStoppingPoint);
                }
                write(vehicle, "railProgress", finalRailProgress);
                progressIntegratedByMod = true;
            } else if (preserveMtrMovementState) {
                // Keep MTR's exact startup, station-arrival, or stopped/dwell state.
                // The shared physics integration resumes on the next moving tick.
                finalRailProgress = railProgress;
            } else if (stoppedEarlyAtMtrTarget) {
                // Preserve the position MTR produced during this movement step.
                // Station recognition is normalized with a positional tolerance
                // at simulateStopped HEAD, not by jumping to the exact MTR target.
                finalRailProgress = railProgress;
                write(vehicle, "speed", 0.0);
                write(vehicle, "railProgress", finalRailProgress);
            } else {
                write(vehicle, "speed", appliedMPerMs);
                if (manual) {
                    // Keep the established manual-driving integration unchanged.
                    finalRailProgress = railProgressAtStart + appliedMPerMs * elapsedMillis;
                    write(vehicle, "railProgress", finalRailProgress);
                } else {
                    // TAIL fallback is retained for compatibility if the pinned
                    // MTR bytecode does not expose the pre-progress hook.
                    finalRailProgress = railProgress;
                }
            }
            double maximumBrakeCylinderKpa = configured.stream()
                    .mapToDouble(CarPhysicsConfig::brakeCylinderPressureKpa).average().orElse(0);
            // Run the same pneumatic state machine on both logical sides so local
            // sound playback follows the authoritative physical pressure model.
            PneumaticPressureModel.State pneumatic = PneumaticPressureModel.advance(
                    runtimeState.pneumaticState, effectiveBrakeScale, maximumBrakeCylinderKpa,
                    elapsedMillis / 1000.0);
            runtimeState.pneumaticState = pneumatic;
            runtimeState.mainReservoirPressurePa = pneumatic.mainReservoirKpa() * 1000.0;
            runtimeState.compressorRunning = pneumatic.compressorRunning();
            if (!clientside) {
                ElectricalRuntime.ElectricalTelemetry electrical = ElectricalRuntime.telemetry(runtimeVehicleId);
                ElectricalSystemModel.VehicleState liveElectrical = ElectricalRuntime.state(runtimeVehicleId);
                // Electrical measurements remain valid when the supply is absent:
                // in that case the measured line voltage and motor current are both zero.
                VehicleTelemetryApi.publish(new VehicleTelemetryApi.Snapshot(
                        runtimeVehicleId, System.currentTimeMillis(),
                        electrical.voltageV(), electrical.currentA(),
                        pneumatic.brakePipeKpa(), pneumatic.mainReservoirKpa(),
                        pneumatic.brakeCylinderKpa(),
                        liveElectrical.sivAvailable(), liveElectrical.tractionAvailable(),
                        liveElectrical.regenerativeBrakingAvailable(),
                        true, true, liveElectrical.tractionPowerFactor()));
                List<Double> perCarMotorCurrent = new ArrayList<>(configured.size());
                boolean regenerativeCurrentActive = RegenerativeBrakeEligibility.isActive(
                        powerLevel, regenerationSpeedMps, regenerativeKw,
                        liveElectrical.regenerativeBrakingAvailable(), dcRegenerationCapability);
                for (CarPhysicsConfig car : configured) {
                    double currentA = 0;
                    if (car.motorized() && electrical.voltageV() > 1.0) {
                        if (powerLevel > 0 && liveElectrical.tractionAvailable()) {
                            currentA = car.motorPowerKwPerMotor() * car.motorCount()
                                    * tractionScale * 1000.0 / electrical.voltageV();
                        } else if (powerLevel < 0 && powerLevel > -8
                                && regenerativeCurrentActive) {
                            currentA = -car.motorPowerKwPerMotor() * car.motorCount()
                                    * Math.min(0.65, brakeScale * 0.65)
                                    * MotorControlModel.regenerativeCapability(List.of(car),
                                            Math.max(0, speedAtStartMPerMs * 1000.0))
                                    * 1000.0 / electrical.voltageV();
                        }
                    }
                    perCarMotorCurrent.add(currentA);
                }
                VehicleStateApi.publish(Long.parseLong(runtimeVehicleId), electrical.voltageV(),
                        perCarMotorCurrent, pneumatic.brakePipeKpa(),
                        pneumatic.mainReservoirKpa(), pneumatic.brakeCylinderKpa());
                double[] statePosition = trackPosition(vehicle, finalRailProgress);
                VehicleStateApi.publishPosition(Long.parseLong(runtimeVehicleId), safeDimension(vehicle),
                        statePosition[0], statePosition[1], statePosition[2]);
            }

            updateGeneratedSound(runtimeState, vehicle, speedMps, appliedMps,
                    railProgressAtStart, finalRailProgress, effective);
            if (clientside) {
                double dtAudio = Math.max(0.001, Math.min(1.0, elapsedMillis / 1000.0));
                double totalMass = effective.stream().mapToDouble(CarPhysicsConfig::massKg).sum();
                double brakePa = effective.stream().mapToDouble(CarPhysicsConfig::brakeCylinderPressureKpa).sum() * 1000.0;
                runtimeState.audioBrakePressurePa = brakePa;
                runtimeState.sound = new SoundEventModel.Intensities(
                        runtimeState.sound.railJoint(), runtimeState.sound.compressor(),
                        runtimeState.sound.brakeExhaust(), runtimeState.sound.suspension(),
                        runtimeState.sound.stopImpact(), runtimeState.sound.flangeSqueal(),
                        runtimeState.sound.brakeAir());

                double curveRadius = estimateCurveRadius(vehicle, railProgress);
                double speedForAudio = Math.max(0, appliedMps);
                double curveAcceleration = LateralDynamics.curveAccelerationMps2(speedForAudio, curveRadius, 0);
                double stiffness = totalMass * 40.0;
                double damping = totalMass * 3.5;
                runtimeState.lateralState = LateralDynamics.advance(runtimeState.lateralState,
                        totalMass, stiffness, damping, curveAcceleration, dtAudio);
                double lateralAcceleration = curveAcceleration
                        - stiffness / totalMass * runtimeState.lateralState.displacementM()
                        - damping / totalMass * runtimeState.lateralState.velocityMps();

                VehicleTelemetryApi.Snapshot electricalTelemetry =
                        VehicleTelemetryApi.getLatest(runtimeVehicleId).orElse(null);
                double lineVoltage = electricalTelemetry != null && electricalTelemetry.electricalDataAvailable()
                        ? electricalTelemetry.contactLineVoltageV() : 0;
                double motorCurrent = electricalTelemetry != null && electricalTelemetry.electricalDataAvailable()
                        ? electricalTelemetry.motorCurrentA() : 0;
                double[] soundPosition = trackPosition(vehicle, finalRailProgress);
                double[] compressorPosition = compressorPosition(vehicle, finalRailProgress, effective);
                List<double[]> jointPositions = railAxleJointCrossingPositions(
                        vehicle, railProgressAtStart, finalRailProgress, effective.size());
                List<double[]> bogiePositions = carBogiePositions(vehicle, finalRailProgress, effective);
                MinecraftVehicleSoundEngine.tick(runtimeVehicleId, runtimeState.sound,
                        speedForAudio, soundPosition[0], soundPosition[1], soundPosition[2],
                        compressorPosition[0], compressorPosition[1], compressorPosition[2],
                        jointPositions, bogiePositions);
            }
            return progressIntegratedByMod;
        } catch (ReflectiveOperationException | RuntimeException exception) {
            // If custom physics failed mid-tick, do not leave MTR's unmodelled
            // native acceleration on only one logical side. Automatic movement
            // is rolled back to the captured tick boundary; manual movement is
            // deliberately left untouched.
            boolean automaticMovementRolledBack = !isManual(vehicle);
            if (automaticMovementRolledBack) {
                try {
                    double safeSpeed = Double.isFinite(speedAtStartMPerMs)
                            ? Math.max(0, speedAtStartMPerMs) : 0;
                    write(vehicle, "speed", safeSpeed);
                    if (Double.isFinite(railProgressAtStart)) {
                        write(vehicle, "railProgress", railProgressAtStart);
                    }
                } catch (ReflectiveOperationException | RuntimeException rollbackFailure) {
                    MTR4Physics.LOGGER.error(
                            "Could not restore automatic vehicle movement after physics adapter failure; vehicle={}",
                            entryVehicleId, rollbackFailure);
                }
            }
            try {
                if (!Boolean.TRUE.equals(read(vehicle, "isClientside"))
                        && !"UNKNOWN".equals(entryVehicleId)) {
                    VehicleTelemetryApi.markUnavailable(entryVehicleId);
                    VehicleStateApi.remove(Long.parseLong(entryVehicleId));
                }
            } catch (ReflectiveOperationException | RuntimeException ignored) {
                // The original physics failure remains the primary failure.
            }
            if (WARNED.add(vehicle.getClass())) {
                MTR4Physics.LOGGER.error("MTR vehicle physics adapter could not read or update the pinned Vehicle runtime; physics is disabled for this runtime class", exception);
            } else {
                electricalDiagnostic(entryVehicleId,
                        "Vehicle physics apply failed: vehicle={} exception={} message={}",
                        entryVehicleId, exception.getClass().getName(), String.valueOf(exception.getMessage()));
            }
            return integrateProgressInMtr && automaticMovementRolledBack;
        }
    }

    private static ElectricalSystemModel.VehicleState evaluateUnloadedSupply(
            ElectricalSystemModel.Substation supply,
            ElectricalSystemModel.VehicleCompatibility compatibility) {
        if (supply == null || compatibility == null) {
            return new ElectricalSystemModel.VehicleState(false, false, false, false, 0);
        }
        double voltage = supply.nominalVoltageV();
        ElectricalSystemModel.SectionState unloaded = new ElectricalSystemModel.SectionState(
                supply.sectionId(), voltage, 0, 0, 0, false, false, voltage);
        return ElectricalSystemModel.evaluate(supply, unloaded, compatibility);
    }

    private static double predictMtrProgress(Object extra, double progress, double speedMps,
                                              long elapsedMillis, double stoppingPoint) {
        double next = MtrProgressIntegration.nextProgress(
                progress, Math.max(0, speedMps), elapsedMillis, stoppingPoint);
        if (Double.isFinite(stoppingPoint) && next >= stoppingPoint) {
            return stoppingPoint;
        }
        try {
            int repeatIndex2 = ((Number) invoke(extra, "getRepeatIndex2")).intValue();
            double totalDistance = ((Number) invoke(extra, "getTotalDistance")).doubleValue();
            if (repeatIndex2 > 0 && Double.isFinite(totalDistance) && next >= totalDistance) {
                int repeatIndex1 = ((Number) invoke(extra, "getRepeatIndex1")).intValue();
                Object pathObject = read(extra, "immutablePath");
                if (pathObject instanceof List<?> path && repeatIndex1 >= 0 && repeatIndex1 < path.size()) {
                    double repeatStart = ((Number) invoke(path.get(repeatIndex1), "getStartDistance")).doubleValue();
                    return repeatStart + next - totalDistance;
                }
            }
        } catch (ReflectiveOperationException | RuntimeException ignored) {
            // Keep the unwrapped prediction if repeat metadata is unavailable.
        }
        return next;
    }

    /**
     * Resolve the active MTR PathData rail segment first, then fall back to the
     * siding-wide default. PathData#getHexId is stable for the physical rail
     * direction and lets operators override individual rails without tying
     * electrical boundaries to a train consist.
     */
    /**
     * Resolve supply from the active MTR PathData rail binding first, then from
     * the siding-wide electrical section. Proximity is retained only as a
     * compatibility fallback for worlds configured before rail mapping existed.
     */
    private static ElectricalSystemModel.Substation resolveSubstation(
            Object vehicle, Object vehicleExtraData, double progress, long sidingId) {
        try {
            String dimension = safeDimension(vehicle);
            if (dimension == null) {
                electricalDiagnostic(Long.toString(((Number) read(vehicle, "id")).longValue()),
                        "Traction startup rejected: vehicle={} reason=VEHICLE_DIMENSION_UNAVAILABLE dataType={}",
                        Long.toString(((Number) read(vehicle, "id")).longValue()),
                        read(vehicle, "data") == null ? "null" : read(vehicle, "data").getClass().getName());
                return null;
            }
            Map<String, String> bindings = WorldPhysicsSettingsManager.getRailSectionBindings();
            String sectionId = resolveElectricalSection(vehicleExtraData, progress, sidingId);
            if (sectionId != null && !sectionId.isBlank()) {
                ElectricalSystemModel.Substation mapped = WorldPhysicsSettingsManager
                        .getSubstations().get(sectionId);
                // An explicit but invalid binding is a dead electrical section.
                // Do not silently energize it from a nearby, unrelated substation.
                return mapped != null && dimension.equals(mapped.dimension()) ? mapped : null;
            }
            // Proximity supply is retained only for legacy worlds that have never
            // configured rail/siding electrical bindings. Once explicit mapping is
            // in use, an unbound rail segment must remain electrically dead.
            if (!bindings.isEmpty()) return null;
        } catch (ReflectiveOperationException | RuntimeException exception) {
            return null;
        }
        return nearestSubstation(vehicle, progress);
    }

    private static ElectricalSystemModel.Substation nearestSubstation(Object vehicle, double progress) {
        try {
            String dimension = safeDimension(vehicle);
            if (dimension == null) return null;
            Object pos = findMethod(vehicle.getClass(), "getPosition", 2).invoke(vehicle, progress, null);
            double x = ((Number) read(pos, "x")).doubleValue(), z = ((Number) read(pos, "z")).doubleValue();
            return WorldPhysicsSettingsManager.getSubstations().values().stream()
                    .filter(s -> dimension.equals(s.dimension()))
                    .map(s -> Map.entry(s, Math.hypot(x - s.blockX(), z - s.blockZ())))
                    .min(Map.Entry.comparingByValue()).map(Map.Entry::getKey).orElse(null);
        } catch (ReflectiveOperationException | RuntimeException e) { return null; }
    }

    /**
     * Resolve the stable resource-pack IDs for powered cars in the MTR consist.
     * The runtime vehicle ID is intentionally not used as an electrical profile key.
     */
    private static ElectricalSystemModel.VehicleCompatibility resolveVehicleCompatibility(
            Object vehicleExtraData, List<CarPhysicsConfig> configuredCars) {
        try {
            Object value = read(vehicleExtraData, "immutableVehicleCars");
            if (!(value instanceof List<?> vehicleCars) || vehicleCars.size() != configuredCars.size()) {
                return null;
            }

            Map<String, ElectricalSystemModel.VehicleCompatibility> configuredProfiles =
                    WorldPhysicsSettingsManager.getVehicleCompatibility();
            java.util.Set<String> seenModelIds = new java.util.LinkedHashSet<>();
            List<ElectricalSystemModel.VehicleCompatibility> profiles = new ArrayList<>();
            for (int i = 0; i < configuredCars.size(); i++) {
                if (!configuredCars.get(i).motorized()) continue;
                Object modelIdValue = invoke(vehicleCars.get(i), "getVehicleId");
                if (!(modelIdValue instanceof String modelId) || modelId.isBlank()) return null;
                if (!seenModelIds.add(modelId)) continue;

                ElectricalSystemModel.VehicleCompatibility profile = configuredProfiles.get(modelId);
                if (profile == null) return null;
                profiles.add(profile);
            }
            return ElectricalSystemModel.combineVehicleCompatibility(profiles).orElse(null);
        } catch (ReflectiveOperationException | RuntimeException exception) {
            return null;
        }
    }

    private static ElectricalSystemModel.Substation attenuatedSupply(
            ElectricalSystemModel.Substation s, Object vehicle, double progress,
            ElectricalSystemModel.VehicleCompatibility vehicleCompatibility) {
        if (s == null || vehicleCompatibility == null
                || !ElectricalSystemModel.isNominalSupplyCompatible(s, vehicleCompatibility)) {
            return null;
        }
        try {
            Object pos = findMethod(vehicle.getClass(), "getPosition", 2).invoke(vehicle, progress, null);
            double x = ((Number) read(pos, "x")).doubleValue(), z = ((Number) read(pos, "z")).doubleValue();
            double distance = Math.hypot(x - s.blockX(), z - s.blockZ());
            double factor = ElectricalSystemModel.proximityVoltageFactor(distance);
            return new ElectricalSystemModel.Substation(s.sectionId(), s.supplyType(),
                    s.nominalVoltageV() * factor, s.acFrequencyHz(), s.internalResistanceOhms(),
                    s.currentLimitA(), s.regenerativeAbsorptionKw(), s.maximumVoltageMultiplier(),
                    s.dimension(), s.blockX(), s.blockY(), s.blockZ(), s.internalSourceEnabled());
        } catch (ReflectiveOperationException | RuntimeException e) { return null; }
    }

    private static String resolveElectricalSection(Object vehicleExtraData, double railProgress, long sidingId) {
        Map<String, String> bindings = WorldPhysicsSettingsManager.getRailSectionBindings();
        String sidingDefault = bindings.get("siding:" + sidingId);
        Object pathObject;
        try {
            pathObject = read(vehicleExtraData, "immutablePath");
            if (pathObject instanceof List<?> path) {
                for (int i = 0; i < path.size(); i++) {
                    Object pathData = path.get(i);
                    double start = ((Number) invoke(pathData, "getStartDistance")).doubleValue();
                    double end = ((Number) invoke(pathData, "getEndDistance")).doubleValue();
                    boolean inSegment = railProgress >= start
                            && (railProgress < end || i == path.size() - 1 && railProgress <= end);
                    if (inSegment) {
                        boolean reverse = Boolean.TRUE.equals(read(pathData, "reversePositions"));
                        String hexId = String.valueOf(invoke(pathData, "getHexId", boolean.class, reverse));
                        String railKey = "rail:" + hexId;
                        String explicit = bindings.get(railKey);
                        if (explicit != null && !explicit.isBlank()) return explicit;
                        if (UNBOUND_RAILS_LOGGED.add(railKey)) {
                            MTR4Physics.LOGGER.info(
                                    "Unbound MTR rail detected: {} (siding {} uses fallback section {})",
                                    railKey, sidingId, sidingDefault);
                        }
                        return sidingDefault;
                    }
                }
            }
        } catch (ReflectiveOperationException | RuntimeException exception) {
            // PathData can be temporarily unavailable while a vehicle is being rebuilt.
            // Keep the stable siding fallback so electrical control does not flicker.
        }
        return sidingDefault;
    }

    public static SoundEventModel.Intensities latestGeneratedSound(Object vehicle) {
        String key = runtimeStateKey(vehicle);
        RuntimeState state = key == null ? null : STATES.get(key);
        return state == null ? new SoundEventModel.Intensities(0, 0, 0, 0, 0, 0) : state.sound;
    }

    private static void updateGeneratedSound(RuntimeState state, Object vehicle,
                                             double previousSpeedMps, double speedMps,
                                             double previousRailProgress, double railProgress,
                                             List<CarPhysicsConfig> cars) {
        double brakePressure = state.pneumaticState.brakeCylinderKpa();
        double curveRadius = estimateCurveRadius(vehicle, railProgress);
        double lateralAcceleration = LateralDynamics.curveAccelerationMps2(
                Math.max(0, speedMps), curveRadius, 0);
        List<double[]> railJointPositions = railAxleJointCrossingPositions(
                vehicle, previousRailProgress, railProgress, cars.size());
        int railJointImpacts = railJointPositions.size();
        SoundEventModel.Input input = new SoundEventModel.Input(
                Math.max(0, speedMps), Math.max(0, state.previousSpeedMps),
                Math.max(0, railProgress), brakePressure, state.previousBrakePressureKpa,
                state.mainReservoirPressurePa / 1000.0,
                state.previousMainReservoirPressureKpa, lateralAcceleration, curveRadius,
                speedMps < 0.01, state.previousSpeedMps > 0.1
        );
        state.previousMainReservoirPressureKpa = state.mainReservoirPressurePa / 1000.0;
        boolean compressorInstalled = cars.stream().anyMatch(CarPhysicsConfig::compressorInstalled);
        SoundEventModel.Intensities calculated = SoundEventModel.evaluate(
                input, railJointImpacts, state.compressorRunning && compressorInstalled);
        state.sound = calculated;
        state.previousSpeedMps = Math.max(0, speedMps);
        state.previousBrakePressureKpa = brakePressure;
    }

    /** Resolve each configured bogie center to its own track position. */
    private static List<double[]> carBogiePositions(
            Object vehicle, double progress, List<CarPhysicsConfig> cars) {
        if (cars == null || cars.isEmpty()) return List.of();
        List<double[]> positions = new ArrayList<>();
        for (int carIndex = 0; carIndex < cars.size(); carIndex++) {
            List<Double> centers = cars.get(carIndex).acoustics().bogieCentersM();
            if (centers == null || centers.isEmpty()) centers = List.of(2.5, 17.5);
            for (double centerOffset : centers) {
                if (positions.size() >= 64) return List.copyOf(positions);
                positions.add(trackPosition(vehicle, progress - carIndex * 20.0 - centerOffset));
            }
        }
        return List.copyOf(positions);
    }

    /** Resolve the sound source to the configured compressor car in the consist. */
    private static double[] compressorPosition(Object vehicle, double progress, List<CarPhysicsConfig> cars) {
        int compressorIndex = -1;
        for (int i = 0; i < cars.size(); i++) {
            if (cars.get(i).compressorInstalled()) { compressorIndex = i; break; }
        }
        if (compressorIndex < 0) return trackPosition(vehicle, progress);
        try {
            Object extra = read(vehicle, "vehicleExtraData");
            Object vehicleCars = null;
            for (String field : List.of("vehicleCars", "cars")) {
                try { vehicleCars = read(extra, field); break; }
                catch (ReflectiveOperationException ignored) { }
            }
            if (!(vehicleCars instanceof List<?>)) {
                try { vehicleCars = read(vehicle, "vehicleCars"); }
                catch (ReflectiveOperationException ignored) { }
            }
            List<?> list = vehicleCars instanceof List<?> value ? value : List.of();
            if (compressorIndex < list.size()) {
                Object position = findMethod(vehicle.getClass(), "getPosition", 2)
                        .invoke(vehicle, progress, list.get(compressorIndex));
                if (position != null) return new double[]{
                        ((Number) read(position, "x")).doubleValue(),
                        ((Number) read(position, "y")).doubleValue(),
                        ((Number) read(position, "z")).doubleValue()
                };
            }
        } catch (ReflectiveOperationException | RuntimeException ignored) {
            // Fall back to a longitudinal car offset when the pinned MTR object
            // does not expose its per-car position overload.
        }
        return trackPosition(vehicle, progress - compressorIndex * 20.0);
    }

    /**
     * Locate each axle impact at the actual PathData boundary crossed by that
     * axle. Rear-car impacts must not all be replayed at the leading vehicle.
     */
    private static List<double[]> railAxleJointCrossingPositions(
            Object vehicle, double previousProgress, double progress, int carCount) {
        if (!Double.isFinite(previousProgress) || !Double.isFinite(progress)
                || Math.abs(progress - previousProgress) < 1.0E-6 || carCount <= 0) return List.of();
        try {
            Object extra = read(vehicle, "vehicleExtraData");
            Object pathObject = read(extra, "immutablePath");
            if (!(pathObject instanceof List<?> path) || path.size() < 2) return List.of();
            List<double[]> positions = new ArrayList<>();
            double direction = Math.signum(progress - previousProgress);
            double[] axleOffsetsM = {0.0, 2.5, 15.0, 17.5};
            for (int car = 0; car < carCount; car++) {
                double carOffset = car * 20.0;
                for (double axleOffset : axleOffsetsM) {
                    double previousAxle = previousProgress - carOffset - axleOffset;
                    double currentAxle = progress - carOffset - axleOffset;
                    double axleLow = Math.min(previousAxle, currentAxle);
                    double axleHigh = Math.max(previousAxle, currentAxle);
                    for (int node = 1; node < path.size(); node++) {
                        double nodeDistance = ((Number) invoke(
                                path.get(node), "getStartDistance")).doubleValue();
                        boolean crossed = direction > 0
                                ? nodeDistance > axleLow && nodeDistance <= axleHigh
                                : nodeDistance >= axleLow && nodeDistance < axleHigh;
                        if (crossed) positions.add(trackPosition(vehicle, nodeDistance));
                    }
                }
            }
            return positions.size() <= 8 ? List.copyOf(positions) : List.copyOf(positions.subList(0, 8));
        } catch (ReflectiveOperationException | RuntimeException ignored) {
            return List.of();
        }
    }

    private static double estimateGradeSlope(Object vehicle, double progress, double sampleDistance) {
        try {
            Method getPosition = findMethod(vehicle.getClass(), "getPosition", 2);
            Object before = getPosition.invoke(vehicle, progress - sampleDistance, null);
            Object after = getPosition.invoke(vehicle, progress + sampleDistance, null);
            if (before == null || after == null) return 0;
            double beforeY = ((Number) read(before, "y")).doubleValue();
            double afterY = ((Number) read(after, "y")).doubleValue();
            double beforeX = ((Number) read(before, "x")).doubleValue();
            double afterX = ((Number) read(after, "x")).doubleValue();
            double beforeZ = ((Number) read(before, "z")).doubleValue();
            double afterZ = ((Number) read(after, "z")).doubleValue();
            double horizontalDistance = Math.hypot(afterX - beforeX, afterZ - beforeZ);
            if (horizontalDistance < 0.1) return 0;
            return Math.max(-0.25, Math.min(0.25, (afterY - beforeY) / horizontalDistance));
        } catch (ReflectiveOperationException | RuntimeException ignored) {
            return 0;
        }
    }

    private static double estimateCurveRadius(Object vehicle, double progress) {
        try {
            Method getPosition = findMethod(vehicle.getClass(), "getPosition", 2);
            double[][] points = new double[5][];
            for (int i = 0; i < points.length; i++) {
                Object position = getPosition.invoke(vehicle, progress + (i - 2) * 2.0, null);
                if (position == null) return 10_000;
                points[i] = new double[]{
                        ((Number) read(position, "x")).doubleValue(),
                        ((Number) read(position, "z")).doubleValue()
                };
            }
            double maximumCurvature = 0;
            for (int i = 0; i < 3; i++) {
                double ax = points[i + 1][0] - points[i][0];
                double az = points[i + 1][1] - points[i][1];
                double bx = points[i + 2][0] - points[i + 1][0];
                double bz = points[i + 2][1] - points[i + 1][1];
                double chord = Math.hypot(points[i + 2][0] - points[i][0],
                        points[i + 2][1] - points[i][1]);
                double denominator = Math.hypot(ax, az) * Math.hypot(bx, bz) * chord;
                if (denominator < 1.0E-8) continue;
                maximumCurvature = Math.max(maximumCurvature,
                        Math.abs(2 * (ax * bz - az * bx) / denominator));
            }
            return maximumCurvature > 1.0E-5 ? 1.0 / maximumCurvature : 10_000;
        } catch (ReflectiveOperationException | RuntimeException ignored) {
            return 10_000;
        }
    }

    private static double estimateTurnoutFactor(Object vehicle, double progress) {
        try {
            Method getPosition = findMethod(vehicle.getClass(), "getPosition", 2);
            double[][] points = new double[5][];
            for (int i = 0; i < points.length; i++) {
                Object position = getPosition.invoke(vehicle, progress + (i - 2) * 1.0, null);
                if (position == null) return 0;
                points[i] = new double[]{
                        ((Number) read(position, "x")).doubleValue(),
                        ((Number) read(position, "z")).doubleValue()
                };
            }
            double[] curvature = new double[3];
            for (int i = 0; i < 3; i++) {
                double ax = points[i + 1][0] - points[i][0];
                double az = points[i + 1][1] - points[i][1];
                double bx = points[i + 2][0] - points[i + 1][0];
                double bz = points[i + 2][1] - points[i + 1][1];
                double cross = ax * bz - az * bx;
                double chord = Math.hypot(points[i + 2][0] - points[i][0],
                        points[i + 2][1] - points[i][1]);
                double denominator = Math.hypot(ax, az) * Math.hypot(bx, bz) * chord;
                if (denominator < 1.0E-8) return 0;
                curvature[i] = 2 * cross / denominator;
            }
            double gradient = Math.max(Math.abs(curvature[1] - curvature[0]),
                    Math.abs(curvature[2] - curvature[1]));
            return Math.max(0, Math.min(1, gradient * 35.0));
        } catch (ReflectiveOperationException | RuntimeException ignored) {
            return 0;
        }
    }

    private static Method findMethod(Class<?> type, String name, int parameterCount)
            throws NoSuchMethodException {
        Class<?> current = type;
        while (current != null) {
            for (Method method : current.getDeclaredMethods()) {
                if (method.getName().equals(name) && method.getParameterCount() == parameterCount) {
                    method.setAccessible(true);
                    return method;
                }
            }
            current = current.getSuperclass();
        }
        throw new NoSuchMethodException(type.getName() + "." + name);
    }

    private static Object read(Object target, String name) throws ReflectiveOperationException {
        return findField(target.getClass(), name).get(target);
    }

    private static void write(Object target, String name, Object value) throws ReflectiveOperationException {
        findField(target.getClass(), name).set(target, value);
    }

    private static Object invokeWithCompatibleArguments(Object target, String name, Object... args)
            throws ReflectiveOperationException {
        Class<?> current = target.getClass();
        while (current != null) {
            for (Method method : current.getDeclaredMethods()) {
                if (!method.getName().equals(name) || method.getParameterCount() != args.length) continue;
                Class<?>[] parameterTypes = method.getParameterTypes();
                boolean matches = true;
                for (int i = 0; i < parameterTypes.length; i++) {
                    if (!isCompatibleArgument(parameterTypes[i], args[i])) {
                        matches = false;
                        break;
                    }
                }
                if (matches) {
                    method.setAccessible(true);
                    return method.invoke(target, args);
                }
            }
            current = current.getSuperclass();
        }
        throw new NoSuchMethodException(target.getClass().getName() + "." + name
                + " with " + args.length + " arguments");
    }

    private static boolean isCompatibleArgument(Class<?> parameterType, Object argument) {
        if (argument == null) return !parameterType.isPrimitive();
        if (!parameterType.isPrimitive()) return parameterType.isAssignableFrom(argument.getClass());
        return parameterType == boolean.class && argument instanceof Boolean
                || parameterType == int.class && argument instanceof Integer
                || parameterType == long.class && argument instanceof Long
                || parameterType == double.class && argument instanceof Double
                || parameterType == float.class && argument instanceof Float
                || parameterType == short.class && argument instanceof Short
                || parameterType == byte.class && argument instanceof Byte
                || parameterType == char.class && argument instanceof Character;
    }

    private static Object invoke(Object target, String name) throws ReflectiveOperationException {
        Method method = findMethod(target.getClass(), name, 0);
        return method.invoke(target);
    }

    private static Object invoke(Object target, String name, Class<?> parameterType, Object value)
            throws ReflectiveOperationException {
        Class<?> current = target.getClass();
        while (current != null) {
            for (Method method : current.getDeclaredMethods()) {
                if (method.getName().equals(name)
                        && method.getParameterCount() == 1
                        && method.getParameterTypes()[0].equals(parameterType)) {
                    method.setAccessible(true);
                    return method.invoke(target, value);
                }
            }
            current = current.getSuperclass();
        }
        throw new NoSuchMethodException(target.getClass().getName() + "." + name
                + "(" + parameterType.getName() + ")");
    }

    private static double optionalNumber(Object target, String field, double fallback) {
        try {
            Object value = read(target, field);
            return value instanceof Number number ? number.doubleValue() : fallback;
        } catch (ReflectiveOperationException | RuntimeException ignored) {
            return fallback;
        }
    }

    private static Field findField(Class<?> type, String name) throws NoSuchFieldException {
        String key = type.getName() + "#" + name;
        Field cached = FIELD_CACHE.get(key);
        if (cached != null) return cached;
        Class<?> current = type;
        while (current != null) {
            try {
                Field field = current.getDeclaredField(name);
                field.setAccessible(true);
                FIELD_CACHE.put(key, field);
                return field;
            } catch (NoSuchFieldException ignored) {
                current = current.getSuperclass();
            }
        }
        throw new NoSuchFieldException(type.getName() + "." + name);
    }

    private static double[] trackPosition(Object vehicle, double progress) {
        try {
            Object position = findMethod(vehicle.getClass(), "getPosition", 2).invoke(vehicle, progress, null);
            if (position == null) return new double[]{0, 0, 0};
            return new double[]{
                    ((Number) read(position, "x")).doubleValue(),
                    ((Number) read(position, "y")).doubleValue(),
                    ((Number) read(position, "z")).doubleValue()
            };
        } catch (ReflectiveOperationException | RuntimeException ignored) {
            return new double[]{0, 0, 0};
        }
    }

    private static double coordinate(Object target, String name) {
        try {
            Object value = read(target, name);
            return value instanceof Number number ? number.doubleValue() : 0;
        } catch (ReflectiveOperationException | RuntimeException ignored) {
            return 0;
        }
    }

    private static String runtimeStateKey(boolean clientside, String vehicleId) {
        if (vehicleId == null || vehicleId.isBlank()) return null;
        return (clientside ? "client:" : "server:") + vehicleId;
    }

    private static String runtimeStateKey(Object vehicle) {
        try {
            boolean clientside = Boolean.TRUE.equals(read(vehicle, "isClientside"));
            String vehicleId = Long.toString(((Number) read(vehicle, "id")).longValue());
            return runtimeStateKey(clientside, vehicleId);
        } catch (ReflectiveOperationException | RuntimeException exception) {
            return null;
        }
    }

    private static RuntimeState stateFor(String key) {
        if (key == null) return new RuntimeState();
        long now = System.currentTimeMillis();
        RuntimeState state = STATES.computeIfAbsent(key, ignored -> new RuntimeState());
        state.lastAccessMillis = now;
        if (now - lastRuntimeStatePruneMillis >= 30_000) {
            synchronized (VehiclePhysicsRuntime.class) {
                if (now - lastRuntimeStatePruneMillis >= 30_000) {
                    STATES.entrySet().removeIf(entry ->
                            now - entry.getValue().lastAccessMillis > RUNTIME_STATE_RETENTION_MILLIS);
                    lastRuntimeStatePruneMillis = now;
                }
            }
        }
        return state;
    }

    private static final class RuntimeState {
        private volatile long lastAccessMillis = System.currentTimeMillis();
        private final AtoController.State atoState = new AtoController.State();
        private final BrakeTransitionModel.State brakeTransitionState = new BrakeTransitionModel.State();
        private double previousSpeedMps;
        private double lastObservedSpeedMps;
        private double observedB5DecelerationMps2;
        private boolean stopSessionInitialized;
        private double stoppedProgressM;
        private int stoppedPathIndex = -1;
        private boolean stationStop;
        private boolean doorOpenRequested;
        private long doorCloseRemainingMillis;
        private double previousBrakePressureKpa;
        private double previousMainReservoirPressureKpa = 850.0;
        private double audioBrakePressurePa;
        private PneumaticPressureModel.State pneumaticState = PneumaticPressureModel.initialState();
        private double mainReservoirPressurePa = 850_000;
        private boolean compressorRunning;
        private LateralDynamics.State lateralState = new LateralDynamics.State(0, 0);
        private SoundEventModel.Intensities sound = new SoundEventModel.Intensities(0, 0, 0, 0, 0, 0);
    }
}
