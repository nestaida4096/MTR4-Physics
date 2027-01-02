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

    private static final long REMOTE_STALE_AFTER_MILLIS = 1_500;
    private static final ConcurrentMap<String, Snapshot> LATEST = new ConcurrentHashMap<>();
    private static final ConcurrentMap<String, Long> REMOTE_RECEIVED_AT = new ConcurrentHashMap<>();
    private static final List<Consumer<Snapshot>> LISTENERS = new CopyOnWriteArrayList<>();

    private VehicleTelemetryApi() {
    }

    /** Returns the latest snapshot visible on the current logical side. */
    public static Optional<Snapshot> getLatest(String vehicleId) {
        Snapshot snapshot = LATEST.get(vehicleId);
        return isFresh(snapshot) ? Optional.of(snapshot) : Optional.empty();
    }

    /** Returns an immutable copy of current, non-stale vehicle snapshots. */
    public static List<Snapshot> getAllLatest() {
        long now = System.currentTimeMillis();
        return LATEST.values().stream().filter(VehicleTelemetryApi::isFresh).toList();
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
        if (storeIfNewer(snapshot, null)) notifyListeners(snapshot);
    }

    /**
     * Publishes the electrical values produced by the end-of-tick section solve,
     * preserving the most recently simulated pneumatic pressures. The client then
     * receives the same traction factor that the server will use on the next tick.
     */
    static void publishSolvedElectrical(String vehicleId, double voltageV, double currentA,
            ElectricalSystemModel.VehicleState state) {
        if (vehicleId == null || vehicleId.isBlank() || state == null) return;
        Snapshot previous = LATEST.get(vehicleId);
        double brakePipe = previous == null ? 0 : previous.brakePipePressureKpa();
        double reservoir = previous == null ? 0 : previous.mainReservoirPressureKpa();
        double cylinder = previous == null ? 0 : previous.brakeCylinderPressureKpa();
        boolean pneumaticAvailable = previous != null && previous.pneumaticDataAvailable();
        boolean electricalAvailable = Double.isFinite(voltageV) && voltageV >= 0
                && Double.isFinite(currentA);
        double safeVoltage = electricalAvailable ? voltageV : 0;
        double safeCurrent = electricalAvailable ? currentA : 0;
        publish(new Snapshot(vehicleId, System.currentTimeMillis(),
                safeVoltage, safeCurrent, brakePipe, reservoir, cylinder,
                state.sivAvailable(), state.tractionAvailable(),
                state.regenerativeBrakingAvailable(), electricalAvailable,
                pneumaticAvailable, state.tractionPowerFactor()));
    }

    /** Marks the latest server sample unavailable after an adapter tick failed. */
    static void markUnavailable(String vehicleId) {
        if (vehicleId == null || vehicleId.isBlank()) return;
        Snapshot previous = LATEST.get(vehicleId);
        double brakePipe = previous == null ? 0 : previous.brakePipePressureKpa();
        double reservoir = previous == null ? 0 : previous.mainReservoirPressureKpa();
        double cylinder = previous == null ? 0 : previous.brakeCylinderPressureKpa();
        publish(new Snapshot(vehicleId, System.currentTimeMillis(),
                0, 0, brakePipe, reservoir, cylinder,
                false, false, false, false, false, 0));
    }

    /** Accepts an authoritative server snapshot on the client side. */
    public static void receiveRemote(Snapshot snapshot) {
        receiveRemote(snapshot, System.currentTimeMillis());
    }

    static void receiveRemote(Snapshot snapshot, long receivedAtMillis) {
        if (snapshot != null && receivedAtMillis >= 0
                && storeIfNewer(snapshot, receivedAtMillis)) notifyListeners(snapshot);
    }

    private static boolean storeIfNewer(Snapshot snapshot, Long receivedAtMillis) {
        java.util.concurrent.atomic.AtomicBoolean accepted = new java.util.concurrent.atomic.AtomicBoolean();
        LATEST.compute(snapshot.vehicleId(), (id, current) -> {
            if (current == null || snapshot.sampleTimeMillis() >= current.sampleTimeMillis()) {
                if (receivedAtMillis == null) REMOTE_RECEIVED_AT.remove(snapshot.vehicleId());
                else REMOTE_RECEIVED_AT.put(snapshot.vehicleId(), receivedAtMillis);
                accepted.set(true);
                return snapshot;
            }
            return current;
        });
        return accepted.get();
    }

    private static void notifyListeners(Snapshot snapshot) {
        for (Consumer<Snapshot> listener : LISTENERS) {
            try {
                listener.accept(snapshot);
            } catch (RuntimeException ignored) {
                // A consumer must not be able to interrupt vehicle simulation.
            }
        }
    }

    private static boolean isFresh(Snapshot snapshot) {
        if (snapshot == null) return false;
        long receivedAt = REMOTE_RECEIVED_AT.getOrDefault(snapshot.vehicleId(), snapshot.sampleTimeMillis());
        return System.currentTimeMillis() - receivedAt <= REMOTE_STALE_AFTER_MILLIS;
    }

    static void remove(String vehicleId) {
        LATEST.remove(vehicleId);
        REMOTE_RECEIVED_AT.remove(vehicleId);
    }

    static void clear() {
        LATEST.clear();
        REMOTE_RECEIVED_AT.clear();
    }

    /** Clears client-side remote snapshots when a multiplayer session ends. */
    public static void clearRemote() {
        LATEST.clear();
        REMOTE_RECEIVED_AT.clear();
    }

    private static boolean finiteNonNegative(double value) {
        return Double.isFinite(value) && value >= 0;
    }
}
