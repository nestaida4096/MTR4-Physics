package dev.oyama.mtr4physics.physics;

import java.util.List;
import java.util.Optional;
import java.util.OptionalDouble;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ConcurrentMap;

/**
 * Read-only public API for per-vehicle electrical and pneumatic state.
 * Vehicle IDs use the exact 64-bit MTR vehicle ID. Motor current is indexed
 * by zero-based car position; positive current is traction draw and negative
 * current is regenerative return. Pressure values are kPa.
 */
public final class VehicleStateApi {
    public record State(
            long vehicleId,
            long sampleTimeMillis,
            double contactLineVoltageV,
            double motorCurrentA,
            int carIndex,
            double brakePipePressureKpa,
            double mainReservoirPressureKpa,
            double brakeCylinderPressureKpa
    ) {}

    /** Immutable complete per-vehicle snapshot used for client synchronization. */
    public record Snapshot(
            long vehicleId,
            long sampleTimeMillis,
            double contactLineVoltageV,
            List<Double> motorCurrentByCarA,
            double brakePipePressureKpa,
            double mainReservoirPressureKpa,
            double brakeCylinderPressureKpa
    ) {
        public Snapshot {
            if (sampleTimeMillis < 0 || !finiteNonNegative(contactLineVoltageV)
                    || !finiteNonNegative(brakePipePressureKpa)
                    || !finiteNonNegative(mainReservoirPressureKpa)
                    || !finiteNonNegative(brakeCylinderPressureKpa)
                    || motorCurrentByCarA == null
                    || motorCurrentByCarA.size() > 64
                    || motorCurrentByCarA.stream().anyMatch(value -> value == null || !Double.isFinite(value))) {
                throw new IllegalArgumentException("Invalid vehicle state snapshot");
            }
            motorCurrentByCarA = List.copyOf(motorCurrentByCarA);
        }
    }

    private static final ConcurrentMap<Long, Snapshot> LATEST = new ConcurrentHashMap<>();

    private VehicleStateApi() {}

    static void publish(long vehicleId, double contactLineVoltageV,
            List<Double> motorCurrentByCarA, double brakePipePressureKpa,
            double mainReservoirPressureKpa, double brakeCylinderPressureKpa) {
        try {
            LATEST.put(vehicleId, new Snapshot(vehicleId, System.currentTimeMillis(),
                    contactLineVoltageV, motorCurrentByCarA, brakePipePressureKpa,
                    mainReservoirPressureKpa, brakeCylinderPressureKpa));
        } catch (IllegalArgumentException ignored) {
            // Invalid model output must not interrupt the authoritative simulation.
        }
    }

    /** Returns all requested values for one zero-based car index, or empty if unavailable. */
    public static Optional<State> getState(long vehicleId, int carIndex) {
        if (carIndex < 0) return Optional.empty();
        Snapshot snapshot = LATEST.get(vehicleId);
        if (snapshot == null || carIndex >= snapshot.motorCurrentByCarA().size()) return Optional.empty();
        return Optional.of(new State(vehicleId, snapshot.sampleTimeMillis(),
                snapshot.contactLineVoltageV(), snapshot.motorCurrentByCarA().get(carIndex),
                carIndex, snapshot.brakePipePressureKpa(),
                snapshot.mainReservoirPressureKpa(), snapshot.brakeCylinderPressureKpa()));
    }

    public static OptionalDouble getContactLineVoltageV(long vehicleId) {
        Snapshot value = LATEST.get(vehicleId);
        return value == null ? OptionalDouble.empty() : OptionalDouble.of(value.contactLineVoltageV());
    }

    public static OptionalDouble getMotorCurrentA(long vehicleId, int carIndex) {
        if (carIndex < 0) return OptionalDouble.empty();
        Snapshot value = LATEST.get(vehicleId);
        return value == null || carIndex >= value.motorCurrentByCarA().size()
                ? OptionalDouble.empty() : OptionalDouble.of(value.motorCurrentByCarA().get(carIndex));
    }

    public static OptionalDouble getBrakePipePressureKpa(long vehicleId) {
        Snapshot value = LATEST.get(vehicleId);
        return value == null ? OptionalDouble.empty() : OptionalDouble.of(value.brakePipePressureKpa());
    }

    public static OptionalDouble getMainReservoirPressureKpa(long vehicleId) {
        Snapshot value = LATEST.get(vehicleId);
        return value == null ? OptionalDouble.empty() : OptionalDouble.of(value.mainReservoirPressureKpa());
    }

    public static OptionalDouble getBrakeCylinderPressureKpa(long vehicleId) {
        Snapshot value = LATEST.get(vehicleId);
        return value == null ? OptionalDouble.empty() : OptionalDouble.of(value.brakeCylinderPressureKpa());
    }

    /** Complete snapshots for the networking layer; IDs remain long throughout. */
    public static List<Snapshot> getAllSnapshots() {
        return List.copyOf(LATEST.values());
    }

    /** Receives an authoritative server snapshot on the client side. */
    public static void receiveRemote(Snapshot snapshot) {
        if (snapshot != null) LATEST.put(snapshot.vehicleId(), snapshot);
    }

    /** Clears client-side remote data when a multiplayer session ends. */
    public static void clearRemote() {
        LATEST.clear();
    }

    static void remove(long vehicleId) { LATEST.remove(vehicleId); }

    // Existing lifecycle code keeps its decimal-string internal key.
    static void remove(String vehicleId) {
        if (vehicleId == null) return;
        try { remove(Long.parseLong(vehicleId)); }
        catch (NumberFormatException ignored) { }
    }

    static void clear() { LATEST.clear(); }

    private static boolean finiteNonNegative(double value) {
        return Double.isFinite(value) && value >= 0;
    }
}
