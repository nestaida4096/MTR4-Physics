package dev.oyama.mtr4physics.sound;

import dev.oyama.mtr4physics.physics.CarPhysicsConfig;
import dev.oyama.mtr4physics.physics.ClientPhysicsSettingsCache;
import dev.oyama.mtr4physics.physics.VehicleStateApi;

import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.util.List;
import java.util.OptionalDouble;

/**
 * Carries the owning MTR vehicle/car identity from VehicleExtension into
 * MTR's existing BVE sound calculation. The BVE parser and sound instances
 * remain entirely owned by MTR.
 */
public final class BveMotorSoundContext {
    private static final ThreadLocal<Context> CURRENT = new ThreadLocal<>();

    private BveMotorSoundContext() {
    }

    public static void begin(Object vehicle, int carIndex) {
        CURRENT.remove();
        if (vehicle == null || carIndex < 0) return;
        try {
            long vehicleId = ((Number) invoke(vehicle, "getId")).longValue();
            Object extra = read(vehicle, "vehicleExtraData");
            long sidingId = ((Number) invoke(extra, "getSidingId")).longValue();
            CURRENT.set(new Context(vehicleId, sidingId, carIndex));
        } catch (ReflectiveOperationException | RuntimeException ignored) {
            CURRENT.remove();
        }
    }

    public static void end() {
        CURRENT.remove();
    }

    /**
     * Returns a normalized signed motor output for MTR's BVE motor-data
     * evaluator. Positive values are traction; negative values are regen.
     * Empty means no fresh physics sample is available, so MTR keeps its
     * native sound-control value.
     */
    public static OptionalDouble currentMotorOutput() {
        Context context = CURRENT.get();
        if (context == null) return OptionalDouble.empty();

        VehicleStateApi.State state = VehicleStateApi.getState(
                context.vehicleId(), context.carIndex()).orElse(null);
        if (state == null) return OptionalDouble.empty();

        long ageMillis = System.currentTimeMillis() - state.sampleTimeMillis();
        if (ageMillis > 1_500) return OptionalDouble.empty();

        List<CarPhysicsConfig> cars = ClientPhysicsSettingsCache.get(context.sidingId());
        if (context.carIndex() >= cars.size()) return OptionalDouble.empty();

        CarPhysicsConfig car = cars.get(context.carIndex());
        if (!car.motorized()) return OptionalDouble.of(0);
        return OptionalDouble.of(normalizeCurrent(
                state.motorCurrentA(), state.contactLineVoltageV(), car));
    }

    static double normalizeCurrent(double currentA, double voltageV, CarPhysicsConfig car) {
        if (car == null || !car.motorized() || !Double.isFinite(currentA)
                || !Double.isFinite(voltageV) || voltageV <= 1.0) return 0;
        double ratedCurrentA = car.motorPowerKwPerMotor()
                * car.motorCount() * 1_000.0 / voltageV;
        if (!Double.isFinite(ratedCurrentA) || ratedCurrentA <= 1.0E-9) return 0;
        return Math.max(-1.0, Math.min(1.0, currentA / ratedCurrentA));
    }

    private static Object invoke(Object target, String name) throws ReflectiveOperationException {
        Method method = findMethod(target.getClass(), name);
        return method.invoke(target);
    }

    private static Method findMethod(Class<?> type, String name) throws NoSuchMethodException {
        Class<?> current = type;
        while (current != null) {
            for (Method method : current.getDeclaredMethods()) {
                if (method.getName().equals(name) && method.getParameterCount() == 0) {
                    method.setAccessible(true);
                    return method;
                }
            }
            current = current.getSuperclass();
        }
        throw new NoSuchMethodException(name);
    }

    private static Object read(Object target, String name) throws ReflectiveOperationException {
        Class<?> current = target.getClass();
        while (current != null) {
            try {
                Field field = current.getDeclaredField(name);
                field.setAccessible(true);
                return field.get(target);
            } catch (NoSuchFieldException ignored) {
                current = current.getSuperclass();
            }
        }
        throw new NoSuchFieldException(name);
    }

    private record Context(long vehicleId, long sidingId, int carIndex) {
    }
}
