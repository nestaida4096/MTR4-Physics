package dev.oyama.mtr4physics.physics;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;

/**
 * Versioned per-world physics settings indexed by a stable Siding identifier.
 * The identifier is intentionally opaque here so this data layer does not
 * depend on unstable MTR GUI or internal Siding classes.
 */
public final class WorldPhysicsSettings {
    public static final int CURRENT_SCHEMA_VERSION = 1;

    private int schemaVersion = CURRENT_SCHEMA_VERSION;
    private final Map<String, List<CarPhysicsConfig>> sidings = new LinkedHashMap<>();

    public int schemaVersion() {
        return schemaVersion;
    }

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
        if (sidingId.isBlank()) {
            throw new IllegalArgumentException("sidingId must not be blank");
        }
        Objects.requireNonNull(cars, "cars");
        if (cars.isEmpty() || cars.stream().anyMatch(Objects::isNull)) {
            throw new IllegalArgumentException("A siding must contain at least one valid car");
        }
        sidings.put(sidingId, new ArrayList<>(cars));
    }

    public void removeSiding(String sidingId) {
        sidings.remove(Objects.requireNonNull(sidingId, "sidingId"));
    }

    /** Called after deserialization to migrate or reject unsupported data. */
    public void migrateAndValidate() {
        if (schemaVersion < 1 || schemaVersion > CURRENT_SCHEMA_VERSION) {
            throw new IllegalStateException("Unsupported physics settings schema: " + schemaVersion);
        }
        sidings.entrySet().removeIf(entry -> entry.getKey() == null || entry.getKey().isBlank()
                || entry.getValue() == null || entry.getValue().isEmpty());
        sidings.values().forEach(cars -> {
            if (cars.stream().anyMatch(Objects::isNull)) {
                throw new IllegalStateException("Siding settings contain a null car");
            }
        });
        schemaVersion = CURRENT_SCHEMA_VERSION;
    }
}
