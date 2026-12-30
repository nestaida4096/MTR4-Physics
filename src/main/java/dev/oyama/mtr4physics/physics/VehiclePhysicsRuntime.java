package dev.oyama.mtr4physics.physics;

import dev.oyama.mtr4physics.MTR4Physics;
import dev.oyama.mtr4physics.sound.SoundEventModel;
import dev.oyama.mtr4physics.sound.PhysicalPcmSynthesizer;
import dev.oyama.mtr4physics.sound.ClientPcmAudioEngine;
import dev.oyama.mtr4physics.physics.LateralDynamics;

import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Map;
import java.util.WeakHashMap;

/**
 * Adapter between the pinned MTR 4.0.5 Vehicle runtime and the standalone
 * physics model. Reflection is deliberately isolated here so the model does
 * not acquire compile-time dependencies on MTR's shaded implementation types.
 */
public final class VehiclePhysicsRuntime {
    private static final Map<Object, RuntimeState> STATES = Collections.synchronizedMap(new WeakHashMap<>());
    private static final Map<String, Field> FIELD_CACHE = new java.util.concurrent.ConcurrentHashMap<>();
    private static final java.util.Set<Class<?>> WARNED = java.util.concurrent.ConcurrentHashMap.newKeySet();

    private VehiclePhysicsRuntime() {
    }

    public static void apply(Object vehicle, double speedAtStartMPerMs, long elapsedMillis) {
        try {
            if (elapsedMillis <= 0) {
                return;
            }
            Object extra = read(vehicle, "vehicleExtraData");
            long sidingId = ((Number) invoke(extra, "getSidingId")).longValue();
            int powerLevel = ((Number) invoke(extra, "getPowerLevel")).intValue();
            double mtrAcceleration = ((Number) invoke(extra, "getAcceleration")).doubleValue();
            double speedAfterMtr = ((Number) read(vehicle, "speed")).doubleValue();
            double railProgress = ((Number) read(vehicle, "railProgress")).doubleValue();

            boolean clientside = Boolean.TRUE.equals(read(vehicle, "isClientside"));
            // Both sides run the same deterministic model. The client uses the server-synchronized snapshot;
            // MTR continues to replicate authoritative vehicle state and correct prediction drift.
            List<CarPhysicsConfig> configured = clientside
                    ? ClientPhysicsSettingsCache.get(sidingId)
                    : WorldPhysicsSettingsManager.getCars(Long.toString(sidingId));
            if (configured.isEmpty()) {
                return;
            }

            double brakeScale = powerLevel < 0 ? Math.min(1.0, Math.abs(powerLevel) / 7.0) : 0;
            List<CarPhysicsConfig> effective = new ArrayList<>(configured.size());
            for (CarPhysicsConfig car : configured) {
                boolean tractionEnabled = powerLevel > 0 && car.motorized();
                double brakePressure = brakeScale * car.brakeCylinderPressureKpa();
                effective.add(new CarPhysicsConfig(
                        tractionEnabled, car.motorType(), car.massKg(),
                        tractionEnabled ? car.motorPowerKwPerMotor() : 0,
                        tractionEnabled ? car.motorsPerBogie() : 0,
                        car.bogieCount(), brakePressure, car.acoustics()
                ));
            }

            double speedMps = Math.max(0, speedAtStartMPerMs * 1000.0);
            double accelerationTargetMps2 = powerLevel > 0 ? Math.max(0, mtrAcceleration * 1_000_000.0) : 0;
            double acceleration = TrainPhysics.accelerationWithBrakingMps2(
                    effective, speedMps, accelerationTargetMps2,
                    BrakeModel.Calibration.provisionalDefault()
            );

            // MTR's post-simulation speed is a hard upper bound. Signal, block,
            // route and siding speed controls therefore always retain priority.
            double candidateMps = Math.max(0, speedMps + acceleration * elapsedMillis / 1000.0);
            double candidateMPerMs = candidateMps / 1000.0;
            // Keep MTR native block/route/signal caps as a hard ceiling on both sides.
            // MTR network state remains authoritative; this local calculation predicts between snapshots.
            write(vehicle, "speed", Math.min(speedAfterMtr, candidateMPerMs));

            updateGeneratedSound(vehicle, speedMps, speedAfterMtr * 1000.0, railProgress, effective);
            if (clientside) {
                RuntimeState audioState = STATES.computeIfAbsent(vehicle, ignored -> new RuntimeState());
                double totalMass = effective.stream().mapToDouble(CarPhysicsConfig::massKg).sum();
                double brakePa = effective.stream().mapToDouble(CarPhysicsConfig::brakeCylinderPressureKpa).sum() * 1000.0;
                double dt = Math.max(0.001, Math.min(1.0, elapsedMillis / 1000.0));
                double brakeRate = (brakePa - audioState.audioBrakePressurePa) / dt;
                // MTR exposes no main-reservoir telemetry, so use a reduced-order
                // pneumatic reservoir driven by brake demand for compressor ambience.
                double brakeApplication = Math.max(0, brakePa - audioState.audioBrakePressurePa);
                audioState.mainReservoirPressurePa = Math.max(500_000,
                        audioState.mainReservoirPressurePa - brakeApplication * 0.35);
                if (audioState.mainReservoirPressurePa <= 720_000) audioState.compressorRunning = true;
                if (audioState.mainReservoirPressurePa >= 850_000) audioState.compressorRunning = false;
                double reservoirDeficit = Math.max(0, (850_000.0-audioState.mainReservoirPressurePa)/130_000.0);
                double compressorFlow = audioState.compressorRunning ? 0.0018+0.0022*Math.min(1,reservoirDeficit) : 0.0;
                if (compressorFlow > 0) {
                    double pressureRise = (287.05 * 293.15 / 0.25) * 1.20 * compressorFlow * dt;
                    audioState.mainReservoirPressurePa = Math.min(850_000,
                            audioState.mainReservoirPressurePa + pressureRise);
                }
                audioState.audioBrakePressurePa = brakePa;

                double curveRadius = estimateCurveRadius(vehicle, railProgress);
                double speedForAudio = Math.max(0, speedAfterMtr * 1000.0);
                double curveAcceleration = LateralDynamics.curveAccelerationMps2(speedForAudio, curveRadius, 0);
                double stiffness = totalMass * 40.0;
                double damping = totalMass * 3.5;
                audioState.lateralState = LateralDynamics.advance(audioState.lateralState,
                        totalMass, stiffness, damping, curveAcceleration, dt);
                double lateralAcceleration = curveAcceleration
                        - stiffness / totalMass * audioState.lateralState.displacementM()
                        - damping / totalMass * audioState.lateralState.velocityMps();

                PhysicalPcmSynthesizer.State physicalAudio = new PhysicalPcmSynthesizer.State(
                        speedForAudio, 0.43, 25.0, brakePa, brakeRate,
                        audioState.mainReservoirPressurePa - 101_325.0, compressorFlow,
                        audioState.lateralState.displacementM(), audioState.lateralState.velocityMps(),
                        lateralAcceleration, curveRadius, totalMass * 9.80665, 0.25,
                        estimateTurnoutFactor(vehicle, railProgress),
                        configured.stream().map(CarPhysicsConfig::acoustics).toList());
                ClientPcmAudioEngine.tick(physicalAudio, coordinate(vehicle, "x"),
                        coordinate(vehicle, "y"), coordinate(vehicle, "z"), 0.45);
            }
        } catch (ReflectiveOperationException | RuntimeException exception) {
            if (WARNED.add(vehicle.getClass())) {
                MTR4Physics.LOGGER.error("MTR vehicle physics adapter could not read or update the pinned Vehicle runtime; physics is disabled for this runtime class", exception);
            }
        }
    }

    public static SoundEventModel.Intensities latestGeneratedSound(Object vehicle) {
        RuntimeState state = STATES.get(vehicle);
        return state == null ? new SoundEventModel.Intensities(0, 0, 0, 0, 0, 0) : state.sound;
    }

    private static void updateGeneratedSound(Object vehicle, double previousSpeedMps, double speedMps,
                                             double railProgress, List<CarPhysicsConfig> cars) {
        RuntimeState state = STATES.computeIfAbsent(vehicle, ignored -> new RuntimeState());
        double brakePressure = cars.stream().mapToDouble(CarPhysicsConfig::brakeCylinderPressureKpa).sum();
        SoundEventModel.Input input = new SoundEventModel.Input(
                Math.max(0, speedMps), Math.max(0, state.previousSpeedMps),
                Math.max(0, railProgress), brakePressure, state.previousBrakePressureKpa,
                0, 0, 0, 10_000, speedMps < 0.01, state.previousSpeedMps > 0.1
        );
        state.sound = SoundEventModel.evaluate(input);
        state.previousSpeedMps = Math.max(0, speedMps);
        state.previousBrakePressureKpa = brakePressure;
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

    /**
     * Estimates a turnout-like rail transition from MTR's selected route geometry.
     * A nearly constant curve has little curvature gradient; a rapid curvature
     * transition around a switch/frog produces a stronger multi-impact event.
     * Returns zero when route geometry cannot be sampled, rather than inventing it.
     */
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

    private static double coordinate(Object target, String name) {
        try {
            Object value = read(target, name);
            return value instanceof Number number ? number.doubleValue() : 0;
        } catch (ReflectiveOperationException | RuntimeException ignored) {
            return 0;
        }
    }

    private static Object read(Object target, String name) throws ReflectiveOperationException {
        return findField(target.getClass(), name).get(target);
    }

    private static void write(Object target, String name, Object value) throws ReflectiveOperationException {
        findField(target.getClass(), name).set(target, value);
    }

    private static Object invoke(Object target, String name) throws ReflectiveOperationException {
        Method method = target.getClass().getMethod(name);
        return method.invoke(target);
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

    private static final class RuntimeState {
        private double previousSpeedMps;
        private double previousBrakePressureKpa;
        private double audioBrakePressurePa;
        private double mainReservoirPressurePa = 850_000;
        private boolean compressorRunning;
        private LateralDynamics.State lateralState = new LateralDynamics.State(0, 0);
        private SoundEventModel.Intensities sound = new SoundEventModel.Intensities(0, 0, 0, 0, 0, 0);
    }
}
