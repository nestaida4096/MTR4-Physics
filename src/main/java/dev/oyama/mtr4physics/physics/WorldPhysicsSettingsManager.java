package dev.oyama.mtr4physics.physics;

import dev.oyama.mtr4physics.MTR4Physics;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.minecraft.server.MinecraftServer;
import net.minecraft.util.WorldSavePath;

import java.io.IOException;
import java.util.List;
import java.util.Map;

/** Server-authoritative access point for per-world physics settings. */
public final class WorldPhysicsSettingsManager {
    private static WorldPhysicsSettingsStore store;
    private static WorldPhysicsSettings settings;

    private WorldPhysicsSettingsManager() {
    }

    public static void registerLifecycle() {
        ElectricalRuntime.registerTickEnd();
        ServerLifecycleEvents.SERVER_STARTED.register(WorldPhysicsSettingsManager::load);
        ServerLifecycleEvents.SERVER_STOPPING.register(WorldPhysicsSettingsManager::save);
    }

    public static synchronized List<CarPhysicsConfig> getCars(String sidingId) {
        return settings == null ? List.of() : settings.getCars(sidingId);
    }

    public static synchronized Map<String, ElectricalSystemModel.Substation> getSubstations() { return settings == null ? Map.of() : settings.substations(); }
    public static synchronized Map<String, String> getRailSectionBindings() { return settings == null ? Map.of() : settings.railSectionBindings(); }
    public static synchronized Map<String, ElectricalSystemModel.VehicleCompatibility> getVehicleCompatibility() { return settings == null ? Map.of() : settings.vehicleCompatibility(); }
    public static synchronized void putSubstation(ElectricalSystemModel.Substation value) throws IOException { requireWritable(); settings.putSubstation(value); store.save(settings); }
    public static synchronized void removeSubstation(String id) throws IOException { requireWritable(); settings.removeSubstation(id); store.save(settings); }
    public static synchronized void bindRailSection(String railKey, String sectionId) throws IOException { requireWritable(); settings.bindRailSection(railKey, sectionId); store.save(settings); }
    /** Persist a discovered active MTR rail's default electrical section only once. */
    public static synchronized String getOrBindRailSection(String railKey, String fallbackSectionId) {
        if (settings == null || railKey == null || railKey.isBlank()) return fallbackSectionId;
        String existing = settings.railSectionBindings().get(railKey);
        if (existing != null && !existing.isBlank()) return existing;
        if (fallbackSectionId == null || fallbackSectionId.isBlank() || store == null) return fallbackSectionId;
        settings.bindRailSection(railKey, fallbackSectionId);
        try {
            store.save(settings);
            return fallbackSectionId;
        } catch (IOException exception) {
            settings.unbindRailSection(railKey);
            MTR4Physics.LOGGER.error("Could not persist automatically discovered electrical rail binding " + railKey, exception);
            return fallbackSectionId;
        }
    }
    public static synchronized void unbindRailSection(String railKey) throws IOException { requireWritable(); settings.unbindRailSection(railKey); store.save(settings); }
    public static synchronized void setVehicleCompatibility(String vehicleId, ElectricalSystemModel.VehicleCompatibility value) throws IOException { requireWritable(); settings.setVehicleCompatibility(vehicleId, value); store.save(settings); }

    /** Immutable snapshot used to prime client-side prediction when a player joins. */
    public static synchronized Map<String, List<CarPhysicsConfig>> getAllCars() {
        return settings == null ? Map.of() : settings.sidings();
    }

    /** Persists before returning; on failure the in-memory change is rolled back. */
    public static synchronized void setCars(String sidingId, List<CarPhysicsConfig> cars) throws IOException {
        requireWritable();
        List<CarPhysicsConfig> previous = settings.getCars(sidingId);
        boolean existed = settings.sidings().containsKey(sidingId);
        settings.setCars(sidingId, cars);
        try {
            store.save(settings);
        } catch (IOException exception) {
            if (existed) {
                settings.setCars(sidingId, previous);
            } else {
                settings.removeSiding(sidingId);
            }
            throw exception;
        }
    }

    /** Persists before returning; on failure the in-memory change is rolled back. */
    public static synchronized void removeSiding(String sidingId) throws IOException {
        requireWritable();
        List<CarPhysicsConfig> previous = settings.getCars(sidingId);
        boolean existed = settings.sidings().containsKey(sidingId);
        settings.removeSiding(sidingId);
        try {
            store.save(settings);
        } catch (IOException exception) {
            if (existed) {
                settings.setCars(sidingId, previous);
            }
            throw exception;
        }
    }

    private static synchronized void load(MinecraftServer server) {
        store = new WorldPhysicsSettingsStore(server.getSavePath(WorldSavePath.ROOT));
        try {
            settings = store.load();
            MTR4Physics.LOGGER.info("Loaded {} MTR4 Physics siding configurations",
                    settings.sidings().size());
        } catch (IOException exception) {
            settings = new WorldPhysicsSettings();
            store = null; // Preserve the unreadable file; do not overwrite it with defaults on shutdown.
            MTR4Physics.LOGGER.error("Could not load MTR4 Physics world settings; using defaults for this session", exception);
        }
    }

    private static synchronized void save(MinecraftServer server) {
        saveCurrent();
        store = null;
        settings = null;
    }

    private static void saveCurrent() {
        if (store == null || settings == null) {
            return;
        }
        try {
            store.save(settings);
        } catch (IOException exception) {
            MTR4Physics.LOGGER.error("Could not save MTR4 Physics world settings", exception);
        }
    }

    private static void requireWritable() throws IOException {
        if (settings == null) {
            throw new IllegalStateException("World physics settings are not loaded");
        }
        if (store == null) {
            throw new IOException("World physics settings are read-only because the existing file could not be loaded");
        }
    }
}
