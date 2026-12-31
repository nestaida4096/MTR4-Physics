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
    public static synchronized void putSubstation(ElectricalSystemModel.Substation value) throws IOException {
        requireWritable();
        var previous = settings.substations().get(value.sectionId());
        settings.putSubstation(value);
        try { store.save(settings); }
        catch (IOException exception) {
            if (previous == null) settings.removeSubstation(value.sectionId());
            else settings.putSubstation(previous);
            throw exception;
        }
    }
    public static synchronized void removeSubstation(String id) throws IOException {
        requireWritable();
        var previous = settings.substations().get(id);
        Map<String, String> previousBindings = settings.railSectionBindings();
        settings.removeSubstation(id);
        try {
            store.save(settings);
            ElectricalRuntime.onSubstationRemoved(id);
        } catch (IOException exception) {
            if (previous != null) settings.putSubstation(previous);
            previousBindings.forEach(settings::bindRailSection);
            throw exception;
        }
    }
    public static synchronized void bindRailSection(String railKey, String sectionId) throws IOException {
        requireWritable();
        String previous = settings.railSectionBindings().get(railKey);
        settings.bindRailSection(railKey, sectionId);
        try { store.save(settings); }
        catch (IOException exception) {
            if (previous == null) settings.unbindRailSection(railKey);
            else settings.bindRailSection(railKey, previous);
            throw exception;
        }
    }
    public static synchronized void unbindRailSection(String railKey) throws IOException {
        requireWritable();
        String previous = settings.railSectionBindings().get(railKey);
        settings.unbindRailSection(railKey);
        try { store.save(settings); }
        catch (IOException exception) {
            if (previous != null) settings.bindRailSection(railKey, previous);
            throw exception;
        }
    }
    public static synchronized void setVehicleCompatibility(String vehicleId, ElectricalSystemModel.VehicleCompatibility value) throws IOException {
        requireWritable();
        var previous = settings.vehicleCompatibility().get(vehicleId);
        settings.setVehicleCompatibility(vehicleId, value);
        try { store.save(settings); }
        catch (IOException exception) {
            if (previous == null) settings.removeVehicleCompatibility(vehicleId);
            else settings.setVehicleCompatibility(vehicleId, previous);
            throw exception;
        }
    }

    public static synchronized void removeVehicleCompatibility(String vehicleId) throws IOException {
        requireWritable();
        var previous = settings.vehicleCompatibility().get(vehicleId);
        settings.removeVehicleCompatibility(vehicleId);
        try { store.save(settings); }
        catch (IOException exception) {
            if (previous != null) settings.setVehicleCompatibility(vehicleId, previous);
            throw exception;
        }
    }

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
            MTR4Physics.LOGGER.info(
                    "MTR4 Physics world electrical settings loaded: sidings={}, substations={}, railBindings={}, vehicleCompatibility={}",
                    settings.sidings().size(), settings.substations().size(),
                    settings.railSectionBindings().size(), settings.vehicleCompatibility().size());
            settings.substations().forEach((id, substation) ->
                    MTR4Physics.LOGGER.info(
                            "Substation loaded: id={} dimension={} pos=({}, {}, {}) sourceEnabled={} type={} voltage={}V frequency={}Hz currentLimit={}A resistance={}ohm maxVoltageMultiplier={}",
                            id, substation.dimension(), substation.blockX(), substation.blockY(), substation.blockZ(),
                            substation.internalSourceEnabled(), substation.supplyType(), substation.nominalVoltageV(),
                            substation.acFrequencyHz(), substation.currentLimitA(), substation.internalResistanceOhms(),
                            substation.maximumVoltageMultiplier()));
            settings.railSectionBindings().forEach((rail, section) ->
                    MTR4Physics.LOGGER.info("Electrical rail binding loaded: {} -> {}", rail, section));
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
