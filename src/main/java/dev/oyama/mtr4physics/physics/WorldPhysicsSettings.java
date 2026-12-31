package dev.oyama.mtr4physics.physics;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;

/** Versioned per-world physics and traction-power settings. */
public final class WorldPhysicsSettings {
    public static final int CURRENT_SCHEMA_VERSION = 3;
    private int schemaVersion = CURRENT_SCHEMA_VERSION;
    private final Map<String, List<CarPhysicsConfig>> sidings = new LinkedHashMap<>();
    private final Map<String, ElectricalSystemModel.Substation> substations = new LinkedHashMap<>();
    private final Map<String, String> railSectionBindings = new LinkedHashMap<>();
    private final Map<String, ElectricalSystemModel.VehicleCompatibility> vehicleCompatibility = new LinkedHashMap<>();

    public int schemaVersion() { return schemaVersion; }

    public Map<String, List<CarPhysicsConfig>> sidings() {
        Map<String, List<CarPhysicsConfig>> copy = new LinkedHashMap<>();
        sidings.forEach((key, value) -> copy.put(key, List.copyOf(value)));
        return Map.copyOf(copy);
    }

    public List<CarPhysicsConfig> getCars(String sidingId) {
        Objects.requireNonNull(sidingId, "sidingId");
        return List.copyOf(sidings.getOrDefault(sidingId, List.of()));
    }

    public void setCars(String sidingId, List<CarPhysicsConfig> cars) {
        Objects.requireNonNull(sidingId, "sidingId");
        if (sidingId.isBlank()) throw new IllegalArgumentException("sidingId must not be blank");
        Objects.requireNonNull(cars, "cars");
        if (cars.isEmpty() || cars.stream().anyMatch(Objects::isNull))
            throw new IllegalArgumentException("A siding must contain at least one valid car");
        sidings.put(sidingId, new ArrayList<>(cars));
    }

    public void removeSiding(String sidingId) { sidings.remove(Objects.requireNonNull(sidingId)); }

    public Map<String, ElectricalSystemModel.Substation> substations() {
        return Map.copyOf(substations);
    }
    public Map<String, String> railSectionBindings() { return Map.copyOf(railSectionBindings); }
    public Map<String, ElectricalSystemModel.VehicleCompatibility> vehicleCompatibility() {
        return Map.copyOf(vehicleCompatibility);
    }

    public void putSubstation(ElectricalSystemModel.Substation value) {
        Objects.requireNonNull(value, "substation");
        substations.put(value.sectionId(), value);
    }
    public void removeSubstation(String sectionId) {
        substations.remove(Objects.requireNonNull(sectionId));
        railSectionBindings.entrySet().removeIf(entry -> sectionId.equals(entry.getValue()));
    }

    /** Stable rail-section key -> electrical section ID. Keys are metadata, never chunk tickets. */
    public void bindRailSection(String railSectionKey, String electricalSectionId) {
        if (railSectionKey == null || railSectionKey.isBlank()
                || electricalSectionId == null || electricalSectionId.isBlank())
            throw new IllegalArgumentException("Rail and electrical section IDs must not be blank");
        railSectionBindings.put(railSectionKey, electricalSectionId);
    }
    public void unbindRailSection(String railSectionKey) {
        railSectionBindings.remove(Objects.requireNonNull(railSectionKey));
    }

    public void removeVehicleCompatibility(String vehicleId) {
        vehicleCompatibility.remove(Objects.requireNonNull(vehicleId));
    }

    public void setVehicleCompatibility(String vehicleId,
            ElectricalSystemModel.VehicleCompatibility compatibility) {
        if (vehicleId == null || vehicleId.isBlank())
            throw new IllegalArgumentException("vehicleId must not be blank");
        vehicleCompatibility.put(vehicleId, Objects.requireNonNull(compatibility));
    }

    public void migrateAndValidate() {
        if (schemaVersion < 1 || schemaVersion > CURRENT_SCHEMA_VERSION)
            throw new IllegalStateException("Unsupported physics settings schema: " + schemaVersion);
        sidings.entrySet().removeIf(entry -> entry.getKey() == null || entry.getKey().isBlank()
                || entry.getValue() == null || entry.getValue().isEmpty());
        sidings.values().forEach(cars -> {
            if (cars.stream().anyMatch(Objects::isNull))
                throw new IllegalStateException("Siding settings contain a null car");
        });
        substations.entrySet().removeIf(e -> e.getKey() == null || e.getValue() == null);
        if (schemaVersion < 3) {
            substations.replaceAll((id, value) -> new ElectricalSystemModel.Substation(
                    value.sectionId(), value.supplyType(), value.nominalVoltageV(),
                    value.acFrequencyHz(), value.internalResistanceOhms(), value.currentLimitA(),
                    value.regenerativeAbsorptionKw(), value.maximumVoltageMultiplier(),
                    value.dimension(), value.blockX(), value.blockY(), value.blockZ(), true));
        }
        railSectionBindings.entrySet().removeIf(e -> e.getKey() == null || e.getKey().isBlank()
                || e.getValue() == null || e.getValue().isBlank());
        vehicleCompatibility.entrySet().removeIf(e -> e.getKey() == null || e.getKey().isBlank()
                || e.getValue() == null);
        schemaVersion = CURRENT_SCHEMA_VERSION;
    }
}
