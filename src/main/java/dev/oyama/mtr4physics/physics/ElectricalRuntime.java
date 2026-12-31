package dev.oyama.mtr4physics.physics;

import java.util.ArrayList;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Server-side live electrical section registry. It contains only vehicle IDs,
 * power demands and configured section IDs; it never requests or loads chunks.
 */
public final class ElectricalRuntime {
    private static final Map<String, Map<String, ElectricalSystemModel.VehicleDemand>> LIVE = new ConcurrentHashMap<>();
    private static final Map<String, String> COMPATIBILITY_IDS = new ConcurrentHashMap<>();
    private static final Map<String, String> VEHICLE_SECTIONS = new ConcurrentHashMap<>();
    private static final Map<String, Long> LAST_SEEN = new ConcurrentHashMap<>();
    private static final Map<String, Boolean> REGENERATION_LATCH = new ConcurrentHashMap<>();
    private static final Map<String, ElectricalSystemModel.VehicleState> STATES = new ConcurrentHashMap<>();
    private static final Map<String, ElectricalSystemModel.SectionState> SECTIONS = new ConcurrentHashMap<>();

    private ElectricalRuntime() {}

    public static ElectricalSystemModel.VehicleState update(String vehicleId, String sectionId,
            String compatibilityId, double tractionKw, double regenerativeKw) {
        if (vehicleId == null || sectionId == null) return unavailable();
        var substations = WorldPhysicsSettingsManager.getSubstations();
        var compatibility = WorldPhysicsSettingsManager.getVehicleCompatibility().get(compatibilityId);
        var substation = substations.get(sectionId);
        if (compatibility == null || substation == null) {
            LIVE.values().forEach(section -> section.remove(vehicleId));
            STATES.put(vehicleId, unavailable());
            return unavailable();
        }

        String previousSection = VEHICLE_SECTIONS.put(vehicleId, sectionId);
        if (previousSection != null && !previousSection.equals(sectionId)) {
            Map<String, ElectricalSystemModel.VehicleDemand> previous = LIVE.get(previousSection);
            if (previous != null) previous.remove(vehicleId);
        }
        long now = System.currentTimeMillis();
        LAST_SEEN.put(vehicleId, now);
        pruneInactive(now);
        Map<String, ElectricalSystemModel.VehicleDemand> demands =
                LIVE.computeIfAbsent(sectionId, ignored -> new ConcurrentHashMap<>());
        COMPATIBILITY_IDS.put(vehicleId, compatibilityId);
        boolean regenLatched = REGENERATION_LATCH.getOrDefault(vehicleId, true);
        demands.put(vehicleId, new ElectricalSystemModel.VehicleDemand(vehicleId,
                Math.max(0, tractionKw), regenLatched ? Math.max(0, regenerativeKw) : 0));

        ElectricalSystemModel.SectionState section = ElectricalSystemModel.solve(substation,
                new ArrayList<>(demands.values()));
        SECTIONS.put(sectionId, section);
        for (ElectricalSystemModel.VehicleDemand demand : demands.values()) {
            ElectricalSystemModel.VehicleCompatibility vehicleCompatibility =
                    WorldPhysicsSettingsManager.getVehicleCompatibility().get(COMPATIBILITY_IDS.get(demand.vehicleId()));
            if (vehicleCompatibility != null) {
                ElectricalSystemModel.VehicleState evaluated = ElectricalSystemModel.evaluate(
                        substation, section, vehicleCompatibility);
                boolean wasEnabled = REGENERATION_LATCH.getOrDefault(demand.vehicleId(), true);
                boolean regenEnabled = wasEnabled
                        ? evaluated.regenerativeBrakingAvailable()
                        : evaluated.tractionAvailable()
                            && section.voltageV() < vehicleCompatibility.regenerationCutoutVoltageV() * 0.97;
                REGENERATION_LATCH.put(demand.vehicleId(), regenEnabled);
                STATES.put(demand.vehicleId(), new ElectricalSystemModel.VehicleState(
                        evaluated.supplyCompatible(), evaluated.sivAvailable(),
                        evaluated.tractionAvailable(), regenEnabled, evaluated.tractionPowerFactor()));
            }
        }
        return STATES.getOrDefault(vehicleId, unavailable());
    }

    public static void remove(String vehicleId) {
        LIVE.values().forEach(section -> section.remove(vehicleId));
        STATES.remove(vehicleId);
        COMPATIBILITY_IDS.remove(vehicleId);
        VEHICLE_SECTIONS.remove(vehicleId);
        LAST_SEEN.remove(vehicleId);
        REGENERATION_LATCH.remove(vehicleId);
    }

    public static ElectricalSystemModel.VehicleState state(String vehicleId) {
        return STATES.getOrDefault(vehicleId, unavailable());
    }

    public static Map<String, ElectricalSystemModel.SectionState> sectionSnapshots() {
        return Map.copyOf(SECTIONS);
    }

    public static void clear() {
        LIVE.clear();
        STATES.clear();
        COMPATIBILITY_IDS.clear();
        VEHICLE_SECTIONS.clear();
        LAST_SEEN.clear();
        REGENERATION_LATCH.clear();
        SECTIONS.clear();
    }

    private static void pruneInactive(long now) {
        LAST_SEEN.forEach((id, last) -> {
            if (now - last > 2_000 && LAST_SEEN.remove(id, last)) remove(id);
        });
    }

    private static ElectricalSystemModel.VehicleState unavailable() {
        return new ElectricalSystemModel.VehicleState(false, false, false, false, 0);
    }
}
