package dev.oyama.mtr4physics.physics;

import java.util.List;
import java.util.Optional;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ConcurrentMap;
import java.util.function.Consumer;

/**
 * Read-only public telemetry API for other server- and client-side mods.
 * Values use volts, amperes and kilopascals. Positive motor current is traction draw; negative current is regenerative return. Snapshots are immutable.
 */
public final class VehicleTelemetryApi {
    public record Snapshot(
            String vehicleId,
            long sampleTimeMillis,
            double contactLineVoltageV,
            double motorCurrentA,
            double brakePipePressureKpa,
            double mainReservoirPressureKpa,
            double brakeCylinderPressureKpa,
            boolean sivAvailable,
            boolean tractionAvailable,
            boolean regenerativeBrakingAvailable,
            boolean electricalDataAvailable,
            boolean pneumaticDataAvailable,
            double tractionPowerFactor
    ) {
        public Snapshot(String vehicleId, long sampleTimeMillis,
                double contactLineVoltageV, double motorCurrentA,
                double brakePipePressureKpa, double mainReservoirPressureKpa,
                double brakeCylinderPressureKpa, boolean sivAvailable,
                boolean tractionAvailable, boolean regenerativeBrakingAvailable) {
            this(vehicleId, sampleTimeMillis, contactLineVoltageV, motorCurrentA,
                    brakePipePressureKpa, mainReservoirPressureKpa, brakeCylinderPressureKpa,
                    sivAvailable, tractionAvailable, regenerativeBrakingAvailable, true, true);
        }
        public Snapshot(String vehicleId, long sampleTimeMillis,
                double contactLineVoltageV, double motorCurrentA,
                double brakePipePressureKpa, double mainReservoirPressureKpa,
                double brakeCylinderPressureKpa, boolean sivAvailable,
                boolean tractionAvailable, boolean regenerativeBrakingAvailable,
                boolean electricalDataAvailable, boolean pneumaticDataAvailable) {
            this(vehicleId, sampleTimeMillis, contactLineVoltageV, motorCurrentA,
                    brakePipePressureKpa, mainReservoirPressureKpa, brakeCylinderPressureKpa,
                    sivAvailable, tractionAvailable, regenerativeBrakingAvailable,
                    electricalDataAvailable, pneumaticDataAvailable,
                    tractionAvailable ? 1.0 : 0.0);
        }
        public Snapshot {
            if (vehicleId == null || vehicleId.isBlank() || sampleTimeMillis < 0
                    || !finiteNonNegative(contactLineVoltageV) || !Double.isFinite(motorCurrentA)
                    || !finiteNonNegative(brakePipePressureKpa)
                    || !finiteNonNegative(mainReservoirPressureKpa)
                    || !finiteNonNegative(brakeCylinderPressureKpa)
                    || !Double.isFinite(tractionPowerFactor)
                    || tractionPowerFactor < 0 || tractionPowerFactor > 1.5) {
                throw new IllegalArgumentException("Invalid vehicle telemetry snapshot");
            }
        }
    }

    private static final ConcurrentMap<String, Snapshot> LATEST = new ConcurrentHashMap<>();
    private static final List<Consumer<Snapshot>> LISTENERS = new CopyOnWriteArrayList<>();

    private VehicleTelemetryApi() {
    }

    /** Returns the latest snapshot visible on the current logical side. */
    public static Optional<Snapshot> getLatest(String vehicleId) {
        return Optional.ofNullable(LATEST.get(vehicleId));
    }

    /** Returns an immutable copy of all currently published vehicle snapshots. */
    public static List<Snapshot> getAllLatest() {
        return List.copyOf(LATEST.values());
    }

    /** Registers a lightweight callback. Callbacks run on the publishing simulation thread. */
    public static void addListener(Consumer<Snapshot> listener) {
        if (listener == null) throw new IllegalArgumentException("listener must not be null");
        LISTENERS.add(listener);
    }

    public static void removeListener(Consumer<Snapshot> listener) {
        LISTENERS.remove(listener);
    }

    static void publish(Snapshot snapshot) {
        LATEST.put(snapshot.vehicleId(), snapshot);
        for (Consumer<Snapshot> listener : LISTENERS) {
            try {
                listener.accept(snapshot);
            } catch (RuntimeException ignored) {
                // A consumer must not be able to interrupt vehicle simulation.
            }
        }
    }

    /** Accepts an authoritative server snapshot on the client side. */
    public static void receiveRemote(Snapshot snapshot) {
        publish(snapshot);
    }

    static void remove(String vehicleId) {
        LATEST.remove(vehicleId);
    }

    static void clear() {
        LATEST.clear();
    }

    /** Clears client-side remote snapshots when a multiplayer session ends. */
    public static void clearRemote() {
        LATEST.clear();
    }

    private static boolean finiteNonNegative(double value) {
        return Double.isFinite(value) && value >= 0;
    }
}
