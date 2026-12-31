package dev.oyama.mtr4physics.physics;

import java.util.List;
import java.util.Optional;
import java.util.OptionalDouble;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ConcurrentMap;

/**
 * Read-only public API for per-vehicle electrical and pneumatic state.
 *
 * Vehicle IDs are the stable decimal MTR vehicle IDs. Motor current is indexed
 * by zero-based car position in the configured consist. Positive current is
 * traction draw; negative current is regenerative return. Pressure values are kPa.
 * State is published by the authoritative server simulation thread.
 */
public final class VehicleStateApi {
    public record State(
            String vehicleId,
            long sampleTimeMillis,
            double contactLineVoltageV,
            double motorCurrentA,
            int carIndex,
            double brakePipePressureKpa,
            double mainReservoirPressureKpa,
            double brakeCylinderPressureKpa
    ) {}

    private record Snapshot(
            long sampleTimeMillis,
            double contactLineVoltageV,
            List<Double> motorCurrentByCarA,
            double brakePipePressureKpa,
            double mainReservoirPressureKpa,
            double brakeCylinderPressureKpa
    ) {}

    private static final ConcurrentMap<String, Snapshot> LATEST = new ConcurrentHashMap<>();

    private VehicleStateApi() {}

    static void publish(String vehicleId, double contactLineVoltageV,
            List<Double> motorCurrentByCarA, double brakePipePressureKpa,
            double mainReservoirPressureKpa, double brakeCylinderPressureKpa) {
        if (vehicleId == null || vehicleId.isBlank()
                || !finiteNonNegative(contactLineVoltageV)
                || !finiteNonNegative(brakePipePressureKpa)
                || !finiteNonNegative(mainReservoirPressureKpa)
                || !finiteNonNegative(brakeCylinderPressureKpa)
                || motorCurrentByCarA == null
                || motorCurrentByCarA.stream().anyMatch(value -> value == null || !Double.isFinite(value))) {
            return;
        }
        LATEST.put(vehicleId, new Snapshot(System.currentTimeMillis(), contactLineVoltageV,
                List.copyOf(motorCurrentByCarA), brakePipePressureKpa,
                mainReservoirPressureKpa, brakeCylinderPressureKpa));
    }

    /** Returns all requested vehicle state values for one zero-based car index. */
    public static Optional<State> getState(String vehicleId, int carIndex) {
        if (vehicleId == null || vehicleId.isBlank() || carIndex < 0) return Optional.empty();
        Snapshot snapshot = LATEST.get(vehicleId);
        if (snapshot == null || carIndex >= snapshot.motorCurrentByCarA().size()) return Optional.empty();
        return Optional.of(new State(vehicleId, snapshot.sampleTimeMillis(),
                snapshot.contactLineVoltageV(), snapshot.motorCurrentByCarA().get(carIndex),
                carIndex, snapshot.brakePipePressureKpa(),
                snapshot.mainReservoirPressureKpa(), snapshot.brakeCylinderPressureKpa()));
    }

    public static OptionalDouble getContactLineVoltageV(String vehicleId) {
        Snapshot value = LATEST.get(vehicleId);
        return value == null ? OptionalDouble.empty() : OptionalDouble.of(value.contactLineVoltageV());
    }

    /** Returns motor current for a single car, using a zero-based car index. */
    public static OptionalDouble getMotorCurrentA(String vehicleId, int carIndex) {
        if (carIndex < 0) return OptionalDouble.empty();
        Snapshot value = LATEST.get(vehicleId);
        return value == null || carIndex >= value.motorCurrentByCarA().size()
                ? OptionalDouble.empty() : OptionalDouble.of(value.motorCurrentByCarA().get(carIndex));
    }

    public static OptionalDouble getBrakePipePressureKpa(String vehicleId) {
        Snapshot value = LATEST.get(vehicleId);
        return value == null ? OptionalDouble.empty() : OptionalDouble.of(value.brakePipePressureKpa());
    }

    public static OptionalDouble getMainReservoirPressureKpa(String vehicleId) {
        Snapshot value = LATEST.get(vehicleId);
        return value == null ? OptionalDouble.empty() : OptionalDouble.of(value.mainReservoirPressureKpa());
    }

    public static OptionalDouble getBrakeCylinderPressureKpa(String vehicleId) {
        Snapshot value = LATEST.get(vehicleId);
        return value == null ? OptionalDouble.empty() : OptionalDouble.of(value.brakeCylinderPressureKpa());
    }

    static void remove(String vehicleId) { LATEST.remove(vehicleId); }
    static void clear() { LATEST.clear(); }

    private static boolean finiteNonNegative(double value) {
        return Double.isFinite(value) && value >= 0;
    }
}
