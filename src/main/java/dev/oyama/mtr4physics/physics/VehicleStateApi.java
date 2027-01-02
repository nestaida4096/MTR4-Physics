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

    public record Position(String dimension, double x, double y, double z) {
        public Position {
            if (dimension == null || dimension.isBlank()
                    || !Double.isFinite(x) || !Double.isFinite(y) || !Double.isFinite(z)) {
                throw new IllegalArgumentException("Invalid vehicle position");
            }
        }
    }

    private static final long REMOTE_STALE_AFTER_MILLIS = 1_500;
    private static final ConcurrentMap<Long, Snapshot> LATEST = new ConcurrentHashMap<>();
    private static final ConcurrentMap<Long, Long> REMOTE_RECEIVED_AT = new ConcurrentHashMap<>();
    private static final ConcurrentMap<Long, Position> POSITIONS = new ConcurrentHashMap<>();

    private VehicleStateApi() {}

    static void publish(long vehicleId, double contactLineVoltageV,
            List<Double> motorCurrentByCarA, double brakePipePressureKpa,
            double mainReservoirPressureKpa, double brakeCylinderPressureKpa) {
        try {
            LATEST.put(vehicleId, new Snapshot(vehicleId, System.currentTimeMillis(),
                    contactLineVoltageV, motorCurrentByCarA, brakePipePressureKpa,
                    mainReservoirPressureKpa, brakeCylinderPressureKpa));
            REMOTE_RECEIVED_AT.remove(vehicleId);
        } catch (IllegalArgumentException ignored) {
            // Invalid model output must not interrupt the authoritative simulation.
        }
    }

    /** Returns all requested values for one zero-based car index, or empty if unavailable. */
    public static Optional<State> getState(long vehicleId, int carIndex) {
        if (carIndex < 0) return Optional.empty();
        Snapshot snapshot = LATEST.get(vehicleId);
        if (!isFresh(snapshot) || carIndex >= snapshot.motorCurrentByCarA().size()) return Optional.empty();
        return Optional.of(new State(vehicleId, snapshot.sampleTimeMillis(),
                snapshot.contactLineVoltageV(), snapshot.motorCurrentByCarA().get(carIndex),
                carIndex, snapshot.brakePipePressureKpa(),
                snapshot.mainReservoirPressureKpa(), snapshot.brakeCylinderPressureKpa()));
    }

    public static OptionalDouble getContactLineVoltageV(long vehicleId) {
        Snapshot value = LATEST.get(vehicleId);
        return !isFresh(value) ? OptionalDouble.empty() : OptionalDouble.of(value.contactLineVoltageV());
    }

    public static OptionalDouble getMotorCurrentA(long vehicleId, int carIndex) {
        if (carIndex < 0) return OptionalDouble.empty();
        Snapshot value = LATEST.get(vehicleId);
        return !isFresh(value) || carIndex >= value.motorCurrentByCarA().size()
                ? OptionalDouble.empty() : OptionalDouble.of(value.motorCurrentByCarA().get(carIndex));
    }

    public static OptionalDouble getBrakePipePressureKpa(long vehicleId) {
        Snapshot value = LATEST.get(vehicleId);
        return !isFresh(value) ? OptionalDouble.empty() : OptionalDouble.of(value.brakePipePressureKpa());
    }

    public static OptionalDouble getMainReservoirPressureKpa(long vehicleId) {
        Snapshot value = LATEST.get(vehicleId);
        return !isFresh(value) ? OptionalDouble.empty() : OptionalDouble.of(value.mainReservoirPressureKpa());
    }

    public static OptionalDouble getBrakeCylinderPressureKpa(long vehicleId) {
        Snapshot value = LATEST.get(vehicleId);
        return !isFresh(value) ? OptionalDouble.empty() : OptionalDouble.of(value.brakeCylinderPressureKpa());
    }

    /** Publishes the last server-known position used to scope state sync to nearby players. */
    public static void publishPosition(long vehicleId, String dimension, double x, double y, double z) {
        try {
            POSITIONS.put(vehicleId, new Position(dimension, x, y, z));
        } catch (IllegalArgumentException ignored) {
            POSITIONS.remove(vehicleId);
        }
    }

    /** True only when a live vehicle is in the same dimension and within the requested radius. */
    public static boolean isNearby(long vehicleId, String dimension,
            double x, double y, double z, double radiusBlocks) {
        Position position = POSITIONS.get(vehicleId);
        if (position == null || dimension == null || !dimension.equals(position.dimension())
                || !Double.isFinite(x) || !Double.isFinite(y) || !Double.isFinite(z)
                || !Double.isFinite(radiusBlocks) || radiusBlocks < 0) return false;
        double dx = position.x() - x;
        double dy = position.y() - y;
        double dz = position.z() - z;
        return dx * dx + dy * dy + dz * dz <= radiusBlocks * radiusBlocks;
    }

    /** Complete snapshots for the networking layer; IDs remain long throughout. */
    public static List<Snapshot> getAllSnapshots() {
        return LATEST.values().stream().filter(VehicleStateApi::isFresh).toList();
    }

    /** Receives a snapshot without letting an older packet replace newer state. */
    public static void receiveRemote(Snapshot snapshot) {
        receiveRemote(snapshot, System.currentTimeMillis());
    }

    static void receiveRemote(Snapshot snapshot, long receivedAtMillis) {
        if (snapshot == null || receivedAtMillis < 0) return;
        LATEST.compute(snapshot.vehicleId(), (id, current) -> {
            if (current == null || snapshot.sampleTimeMillis() >= current.sampleTimeMillis()) {
                REMOTE_RECEIVED_AT.put(snapshot.vehicleId(), receivedAtMillis);
                return snapshot;
            }
            return current;
        });
    }

    private static boolean isFresh(Snapshot snapshot) {
        if (snapshot == null) return false;
        long receivedAt = REMOTE_RECEIVED_AT.getOrDefault(snapshot.vehicleId(), snapshot.sampleTimeMillis());
        return System.currentTimeMillis() - receivedAt <= REMOTE_STALE_AFTER_MILLIS;
    }

    /** Clears client-side remote data when a multiplayer session ends. */
    public static void clearRemote() {
        LATEST.clear();
        REMOTE_RECEIVED_AT.clear();
        POSITIONS.clear();
    }

    static void remove(long vehicleId) {
        LATEST.remove(vehicleId);
        REMOTE_RECEIVED_AT.remove(vehicleId);
        POSITIONS.remove(vehicleId);
    }

    // Existing lifecycle code keeps its decimal-string internal key.
    static void remove(String vehicleId) {
        if (vehicleId == null) return;
        try { remove(Long.parseLong(vehicleId)); }
        catch (NumberFormatException ignored) { }
    }

    static void clear() {
        LATEST.clear();
        REMOTE_RECEIVED_AT.clear();
        POSITIONS.clear();
    }

    private static boolean finiteNonNegative(double value) {
        return Double.isFinite(value) && value >= 0;
    }
}
