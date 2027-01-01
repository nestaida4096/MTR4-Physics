package dev.oyama.mtr4physics.physics;

import dev.oyama.mtr4physics.MTR4Physics;
import dev.oyama.mtr4physics.network.MTR4PhysicsClient;

import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Map;
import java.util.WeakHashMap;

/** Feeds the calculated per-car suspension response into MTR's existing sway renderer. */
public final class LateralMotionRuntime {
    private static final Map<Object, List<LateralDynamics.State>> STATES = Collections.synchronizedMap(new WeakHashMap<>());
    private static final java.util.Set<Class<?>> WARNED = java.util.concurrent.ConcurrentHashMap.newKeySet();
    private static final double NATURAL_FREQUENCY_HZ = 1.1;
    private static final double DAMPING_RATIO = 0.28;

    private LateralMotionRuntime() {
    }

    public static void update(Object vehicle, long elapsedMillis) {
        if (elapsedMillis <= 0) return;
        try {
            Object extra = read(vehicle, "vehicleExtraData");
            long sidingId = ((Number) invoke(extra, "getSidingId")).longValue();
            double speedMps = Math.max(0, ((Number) read(vehicle, "speed")).doubleValue() * 1000.0);
            double railProgress = ((Number) read(vehicle, "railProgress")).doubleValue();
            boolean reversed = Boolean.TRUE.equals(read(vehicle, "reversed"));
            Object cars = read(extra, "immutableVehicleCars");
            int carCount = ((Number) invoke(cars, "size")).intValue();
            if (carCount <= 0) return;

            double lateralAcceleration = speedMps < 2.0
                    ? 0 : Math.max(-1.5, Math.min(1.5,
                            sampleCurveAcceleration(vehicle, railProgress, speedMps)));
            List<CarPhysicsConfig> configs = MTR4PhysicsClient.getCars(sidingId);
            List<LateralDynamics.State> states = STATES.computeIfAbsent(vehicle, ignored -> {
                List<LateralDynamics.State> initial = new ArrayList<>();
                for (int i = 0; i < carCount; i++) initial.add(new LateralDynamics.State(0, 0));
                return initial;
            });
            while (states.size() < carCount) states.add(new LateralDynamics.State(0, 0));

            Object persistentData = read(vehicle, "persistentVehicleData");
            Method getOscillation = findMethod(persistentData.getClass(), "getOscillation", 1);
            double dt = Math.min(1.0, elapsedMillis / 1000.0);

            for (int i = 0; i < carCount; i++) {
                int carNumber = reversed ? carCount - 1 - i : i;
                double mass = configs.size() == carCount ? configs.get(carNumber).massKg() : 40_000;
                double stiffness = mass * Math.pow(2 * Math.PI * NATURAL_FREQUENCY_HZ, 2);
                double damping = 2 * DAMPING_RATIO * Math.sqrt(stiffness * mass);
                Object oscillation = getOscillation.invoke(persistentData, carNumber);
                if (speedMps < 2.0) {
                    // Clear accumulated body sway before the final station approach.
                    // Otherwise a curve response can continue moving the rendered car
                    // sideways after the train has nearly stopped.
                    LateralDynamics.State settled = new LateralDynamics.State(0, 0);
                    states.set(carNumber, settled);
                    findMethod(oscillation.getClass(), "startOscillation", 1).invoke(oscillation, 0.0);
                    continue;
                }
                LateralDynamics.State next = LateralDynamics.advance(
                        states.get(carNumber), mass, stiffness, damping, lateralAcceleration, dt);
                states.set(carNumber, next);
                double amplitude = LateralDynamics.renderAmplitude(next, speedMps);
                findMethod(oscillation.getClass(), "startOscillation", 1).invoke(oscillation, amplitude);
            }
        } catch (ReflectiveOperationException | RuntimeException exception) {
            if (WARNED.add(vehicle.getClass())) {
                MTR4Physics.LOGGER.error("Could not apply lateral body dynamics to MTR client vehicle rendering", exception);
            }
        }
    }

    private static double sampleCurveAcceleration(Object vehicle, double progress, double speedMps)
            throws ReflectiveOperationException {
        // MTR 4.0.5 exposes this as a private helper on Vehicle; the pinned
        // binary inspection confirms getPosition(double, DoubleArrayList).
        Method positionMethod = findMethod(vehicle.getClass(), "getPosition", 2);
        Object first = positionMethod.invoke(vehicle, progress - 1.0, null);
        Object middle = positionMethod.invoke(vehicle, progress, null);
        Object last = positionMethod.invoke(vehicle, progress + 1.0, null);
        if (first == null || middle == null || last == null) return 0;

        double[] p0 = xyz(first);
        double[] p1 = xyz(middle);
        double[] p2 = xyz(last);
        double ax = p1[0] - p0[0];
        double az = p1[2] - p0[2];
        double bx = p2[0] - p1[0];
        double bz = p2[2] - p1[2];
        double cross = ax * bz - az * bx;
        double denominator = Math.hypot(ax, az) * Math.hypot(bx, bz)
                * Math.hypot(p2[0] - p0[0], p2[2] - p0[2]);
        if (denominator < 1.0E-8) return 0;
        double curvature = 2 * cross / denominator;
        // The pinned MTR 4.0.5 helper returns track position but does not
        // expose cant in its public API; cant compensation is therefore zero.
        double acceleration = speedMps * speedMps * curvature;
        return Double.isFinite(acceleration) ? acceleration : 0;
    }

    private static double[] xyz(Object vector) throws ReflectiveOperationException {
        return new double[]{
                ((Number) read(vector, "x")).doubleValue(),
                ((Number) read(vector, "y")).doubleValue(),
                ((Number) read(vector, "z")).doubleValue()
        };
    }

    private static Object read(Object target, String name) throws ReflectiveOperationException {
        return findField(target.getClass(), name).get(target);
    }

    private static Object invoke(Object target, String name) throws ReflectiveOperationException {
        return findMethod(target.getClass(), name, 0).invoke(target);
    }

    private static Field findField(Class<?> type, String name) throws NoSuchFieldException {
        Class<?> current = type;
        while (current != null) {
            try {
                Field field = current.getDeclaredField(name);
                field.setAccessible(true);
                return field;
            } catch (NoSuchFieldException ignored) {
                current = current.getSuperclass();
            }
        }
        throw new NoSuchFieldException(type.getName() + "." + name);
    }

    private static Method findMethod(Class<?> type, String name, int parameterCount) throws NoSuchMethodException {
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
}
