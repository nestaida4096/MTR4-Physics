package dev.oyama.mtr4physics.physics;

import dev.oyama.mtr4physics.MTR4Physics;
import dev.oyama.mtr4physics.sound.SoundEventModel;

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
                        car.bogieCount(), brakePressure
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
        private SoundEventModel.Intensities sound = new SoundEventModel.Intensities(0, 0, 0, 0, 0, 0);
    }
}
