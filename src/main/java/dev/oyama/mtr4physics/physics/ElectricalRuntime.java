package dev.oyama.mtr4physics.physics;

import dev.oyama.mtr4physics.MTR4Physics;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Server-side electrical registry. Vehicle updates only submit their latest
 * demand; section balances are solved once at END_SERVER_TICK so the result
 * does not depend on the order in which MTR vehicles are simulated.
 * This registry never queries or loads chunks.
 */
public final class ElectricalRuntime {
    private static final long STALE_AFTER_MS = 2_000;
    private static final Map<String, Map<String, ElectricalSystemModel.VehicleDemand>> LIVE = new ConcurrentHashMap<>();
    private static final Map<String, String> COMPATIBILITY_IDS = new ConcurrentHashMap<>();
    private static final Map<String, String> VEHICLE_SECTIONS = new ConcurrentHashMap<>();
    private static final Map<String, ElectricalSystemModel.Substation> VEHICLE_SUPPLIES = new ConcurrentHashMap<>();
    private static final Map<String, Long> LAST_SEEN = new ConcurrentHashMap<>();
    private static final Map<String, Double> VEHICLE_SPEEDS = new ConcurrentHashMap<>();
    private static final Map<String, Boolean> REGENERATION_LATCH = new ConcurrentHashMap<>();
    private static final Map<String, ElectricalSystemModel.VehicleState> STATES = new ConcurrentHashMap<>();
    private static final Map<String, ElectricalSystemModel.SectionState> SECTIONS = new ConcurrentHashMap<>();
    private static final Map<String, ElectricalTelemetry> TELEMETRY = new ConcurrentHashMap<>();

    public record ElectricalTelemetry(double voltageV, double currentA, boolean available) {}

    private ElectricalRuntime() {}

    public static void registerTickEnd() {
        ServerTickEvents.END_SERVER_TICK.register(server -> solvePending());
    }

    /** Queue this vehicle's demand; the last completed server-tick snapshot is returned. */
    public static ElectricalSystemModel.VehicleState update(String vehicleId, String sectionId,
            String compatibilityId, String fallbackCompatibilityId,
            double tractionKw, double regenerativeKw) {
        return update(vehicleId, sectionId, compatibilityId, fallbackCompatibilityId,
                tractionKw, regenerativeKw, WorldPhysicsSettingsManager.getSubstations().get(sectionId), 0);
    }

    public static ElectricalSystemModel.VehicleState update(String vehicleId, String sectionId,
            String compatibilityId, String fallbackCompatibilityId, double tractionKw,
            double regenerativeKw, ElectricalSystemModel.Substation suppliedSubstation) {
        return update(vehicleId, sectionId, compatibilityId, fallbackCompatibilityId,
                tractionKw, regenerativeKw, suppliedSubstation, 0);
    }

    public static ElectricalSystemModel.VehicleState update(String vehicleId, String sectionId,
            String compatibilityId, String fallbackCompatibilityId, double tractionKw,
            double regenerativeKw, ElectricalSystemModel.Substation suppliedSubstation,
            double vehicleSpeedMps) {
        if (vehicleId == null || sectionId == null || compatibilityId == null) return unavailable();
        var substation = suppliedSubstation;
        if (substation == null) substation = ExternalEnergyAdapterApi.resolve(sectionId).orElse(null);
        if (substation != null && !substation.internalSourceEnabled())
            substation = ExternalEnergyAdapterApi.resolve(sectionId).orElse(null);
        Map<String, ElectricalSystemModel.VehicleCompatibility> configuredCompatibility =
                WorldPhysicsSettingsManager.getVehicleCompatibility();
        // Prefer a vehicle-specific profile; retain the siding profile as a migration fallback.
        String selectedCompatibilityId = compatibilityId;
        var compatibility = configuredCompatibility.get(selectedCompatibilityId);
        if (compatibility == null && fallbackCompatibilityId != null) {
            selectedCompatibilityId = fallbackCompatibilityId;
            compatibility = configuredCompatibility.get(selectedCompatibilityId);
        }
        if (substation == null) {
            setUnavailable(vehicleId);
            return unavailable();
        }
        // A newly configured train must be observable and electrically testable
        // before an explicit compatibility profile has been entered in the GUI.
        // Use the connected supply's own nominal characteristics as a conservative
        // bootstrap profile; an explicit vehicle profile always takes precedence.
        if (compatibility == null) {
            double nominal = substation.nominalVoltageV();
            double minimum = Math.max(1.0, nominal * 0.50);
            double maximum = Math.max(minimum, nominal * substation.maximumVoltageMultiplier());
            double frequency = substation.supplyType() == ElectricalSystemModel.SupplyType.AC
                    ? substation.acFrequencyHz() : 0.0;
            compatibility = new ElectricalSystemModel.VehicleCompatibility(
                    substation.supplyType(), minimum, maximum,
                    frequency, frequency, minimum, minimum, maximum);
            selectedCompatibilityId = "auto:" + substation.sectionId();
            MTR4Physics.LOGGER.info(
                    "Using automatic electrical compatibility: vehicle={} section={} type={} nominalVoltage={}V",
                    vehicleId, sectionId, substation.supplyType(), nominal);
        }

        String previousSection = VEHICLE_SECTIONS.put(vehicleId, sectionId);
        if (previousSection != null && !previousSection.equals(sectionId)) {
            Map<String, ElectricalSystemModel.VehicleDemand> previous = LIVE.get(previousSection);
            if (previous != null) previous.remove(vehicleId);
        }
        VEHICLE_SUPPLIES.put(vehicleId, substation);
        VEHICLE_SPEEDS.put(vehicleId, Double.isFinite(vehicleSpeedMps) ? Math.max(0, vehicleSpeedMps) : 0);
        LAST_SEEN.put(vehicleId, System.currentTimeMillis());
        COMPATIBILITY_IDS.put(vehicleId, selectedCompatibilityId);
        Map<String, ElectricalSystemModel.VehicleDemand> demands =
                LIVE.computeIfAbsent(sectionId, ignored -> new ConcurrentHashMap<>());
        demands.put(vehicleId, new ElectricalSystemModel.VehicleDemand(vehicleId,
                Math.max(0, tractionKw), Math.max(0, regenerativeKw)));
        return state(vehicleId);
    }

    /** Resolve all sections from one immutable demand snapshot at server tick end. */
    public static synchronized void solvePending() {
        long now = System.currentTimeMillis();
        LAST_SEEN.forEach((id, last) -> {
            if (now - last > STALE_AFTER_MS && LAST_SEEN.remove(id, last)) remove(id);
        });

        var substations = WorldPhysicsSettingsManager.getSubstations();
        var compatibilities = WorldPhysicsSettingsManager.getVehicleCompatibility();
        for (String sectionId : LIVE.keySet().stream().sorted().toList()) {
            var substation = substations.get(sectionId);
            if (substation == null) {
                substation = ExternalEnergyAdapterApi.resolve(sectionId).orElse(null);
            }
            if (substation != null && !substation.internalSourceEnabled())
                substation = ExternalEnergyAdapterApi.resolve(sectionId).orElse(null);
            Map<String, ElectricalSystemModel.VehicleDemand> live = LIVE.get(sectionId);
            if (substation == null || live == null || live.isEmpty()) {
                SECTIONS.remove(sectionId);
                continue;
            }
            var demands = live.values().stream()
                    .sorted(Comparator.comparing(ElectricalSystemModel.VehicleDemand::vehicleId))
                    .toList();
            var section = ElectricalSystemModel.solve(substation, new ArrayList<>(demands));
            SECTIONS.put(sectionId, section);
            for (var demand : demands) {
                String compatibilityId = COMPATIBILITY_IDS.get(demand.vehicleId());
                var compatibility = compatibilities.get(compatibilityId);
                if (compatibility == null && compatibilityId != null && compatibilityId.startsWith("auto:")) {
                    var connectedSupply = VEHICLE_SUPPLIES.get(demand.vehicleId());
                    if (connectedSupply != null) {
                        double nominal = connectedSupply.nominalVoltageV();
                        double minimum = Math.max(1.0, nominal * 0.50);
                        double maximum = Math.max(minimum, nominal * connectedSupply.maximumVoltageMultiplier());
                        double frequency = connectedSupply.supplyType() == ElectricalSystemModel.SupplyType.AC
                                ? connectedSupply.acFrequencyHz() : 0.0;
                        compatibility = new ElectricalSystemModel.VehicleCompatibility(
                                connectedSupply.supplyType(), minimum, maximum,
                                frequency, frequency, minimum, minimum, maximum);
                    }
                }
                if (compatibility == null) {
                    STATES.put(demand.vehicleId(), unavailable());
                    continue;
                }
                // Cut-out is referenced to the connected supply's rated voltage,
                // not the midpoint of a user-entered operating range.
                double regenerationCutoutVoltage = VEHICLE_SUPPLIES
                        .getOrDefault(demand.vehicleId(), substation).nominalVoltageV() * 1.20;
                compatibility = new ElectricalSystemModel.VehicleCompatibility(
                        compatibility.supplyType(), compatibility.minimumVoltageV(),
                        compatibility.maximumVoltageV(), compatibility.minimumAcFrequencyHz(),
                        compatibility.maximumAcFrequencyHz(), compatibility.sivMinimumVoltageV(),
                        compatibility.tractionMinimumVoltageV(), regenerationCutoutVoltage);
                var vehicleSupply = VEHICLE_SUPPLIES.getOrDefault(demand.vehicleId(), substation);
                double attenuation = vehicleSupply.nominalVoltageV() / Math.max(1.0, substation.nominalVoltageV());
                var vehicleSection = new ElectricalSystemModel.SectionState(section.sectionId(),
                        section.voltageV() * attenuation, section.netCurrentA(),
                        section.tractionPowerKw(), section.regenerativePowerKw(),
                        section.currentLimited(), section.voltageLimited(),
                        section.unclampedVoltageV() * attenuation);
                var evaluated = ElectricalSystemModel.evaluate(vehicleSupply, vehicleSection, compatibility);
                double netVehicleKw = demand.tractionPowerKw() - demand.regenerativePowerKw();
                // Publish the voltage at this vehicle's actual position, not the
                // unattenuated section bus voltage. This keeps HUD/client telemetry
                // consistent with the voltage used for compatibility and traction.
                double vehicleCurrent = vehicleSection.voltageV() > 1
                        ? netVehicleKw * 1000.0 / vehicleSection.voltageV() : 0;
                TELEMETRY.put(demand.vehicleId(), new ElectricalTelemetry(
                        vehicleSection.voltageV(), vehicleCurrent, evaluated.supplyCompatible()));
                boolean wasEnabled = REGENERATION_LATCH.getOrDefault(demand.vehicleId(), true);
                double vehicleSpeed = VEHICLE_SPEEDS.getOrDefault(demand.vehicleId(), 0.0);
                boolean stopped = vehicleSpeed <= 0.05;
                // The substation's voltage ceiling limits the displayed line voltage,
                // but protection must still see the pre-limiter voltage that the active
                // regenerative load would otherwise drive onto the line.
                boolean regenEnabled = (stopped || ElectricalSystemModel.updateRegenerationLatch(
                        wasEnabled, demand.regenerativePowerKw() > 0.001,
                        vehicleSection.unclampedVoltageV(), compatibility.regenerationCutoutVoltageV(), vehicleSpeed))
                        && evaluated.regenerativeBrakingAvailable();
                // Reset only the latch at a stop. The electrical compatibility check
                // still governs whether regeneration can actually be available there.
                REGENERATION_LATCH.put(demand.vehicleId(), stopped || regenEnabled);
                STATES.put(demand.vehicleId(), new ElectricalSystemModel.VehicleState(
                        evaluated.supplyCompatible(), evaluated.sivAvailable(),
                        evaluated.tractionAvailable(), regenEnabled, evaluated.tractionPowerFactor()));
            }
        }
    }

    /** Immediately invalidate every vehicle using a removed substation section. */
    public static synchronized void onSubstationRemoved(String sectionId) {
        if (sectionId == null || sectionId.isBlank()) return;
        Map<String, ElectricalSystemModel.VehicleDemand> removed = LIVE.remove(sectionId);
        if (removed != null) {
            for (String vehicleId : removed.keySet()) setUnavailable(vehicleId);
        }
        SECTIONS.remove(sectionId);
        // Defensive cleanup for vehicles whose demand map was already moved or pruned.
        VEHICLE_SECTIONS.forEach((vehicleId, activeSection) -> {
            if (sectionId.equals(activeSection)) setUnavailable(vehicleId);
        });
    }

    public static void remove(String vehicleId) {
        LIVE.values().forEach(section -> section.remove(vehicleId));
        STATES.remove(vehicleId);
        TELEMETRY.remove(vehicleId);
        VehicleTelemetryApi.remove(vehicleId);
        VehicleStateApi.remove(vehicleId);
        COMPATIBILITY_IDS.remove(vehicleId);
        VEHICLE_SECTIONS.remove(vehicleId);
        VEHICLE_SUPPLIES.remove(vehicleId);
        VEHICLE_SPEEDS.remove(vehicleId);
        LAST_SEEN.remove(vehicleId);
        REGENERATION_LATCH.remove(vehicleId);
    }

    /** Mark a configured vehicle electrically dead while retaining that state for client lighting. */
    public static void setUnavailable(String vehicleId) {
        LIVE.values().forEach(section -> section.remove(vehicleId));
        COMPATIBILITY_IDS.remove(vehicleId);
        VEHICLE_SECTIONS.remove(vehicleId);
        VEHICLE_SUPPLIES.remove(vehicleId);
        VEHICLE_SPEEDS.remove(vehicleId);
        LAST_SEEN.remove(vehicleId);
        REGENERATION_LATCH.remove(vehicleId);
        STATES.put(vehicleId, unavailable());
        TELEMETRY.put(vehicleId, new ElectricalTelemetry(0, 0, false));
    }

    public static ElectricalTelemetry telemetry(String vehicleId) {
        return TELEMETRY.getOrDefault(vehicleId, new ElectricalTelemetry(0, 0, false));
    }

    public static ElectricalSystemModel.VehicleState state(String vehicleId) {
        return STATES.getOrDefault(vehicleId, unavailable());
    }

    public static int liveDemandCount() {
        return LIVE.values().stream().mapToInt(Map::size).sum();
    }

    public static int liveSectionCount() {
        return (int) LIVE.values().stream().filter(map -> !map.isEmpty()).count();
    }

    public static Map<String, ElectricalSystemModel.SectionState> sectionSnapshots() {
        return Map.copyOf(SECTIONS);
    }

    /** Latest server-authoritative per-vehicle electrical states for client lighting sync. */
    public static Map<String, ElectricalSystemModel.VehicleState> vehicleSnapshots() {
        return Map.copyOf(STATES);
    }

    public static void clear() {
        LIVE.clear();
        STATES.clear();
        COMPATIBILITY_IDS.clear();
        VEHICLE_SECTIONS.clear();
        LAST_SEEN.clear();
        VEHICLE_SPEEDS.clear();
        REGENERATION_LATCH.clear();
        SECTIONS.clear();
        TELEMETRY.clear();
        VehicleTelemetryApi.clear();
        VehicleStateApi.clear();
    }

    private static ElectricalSystemModel.VehicleState unavailable() {
        return new ElectricalSystemModel.VehicleState(false, false, false, false, 0);
    }
}
