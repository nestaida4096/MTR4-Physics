package dev.oyama.mtr4physics.physics;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.IOException;
import java.nio.file.Path;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

class WorldPhysicsSettingsStoreTest {
    @TempDir
    Path temporaryDirectory;

    private CarPhysicsConfig motorCar() {
        return new CarPhysicsConfig(true, MotorType.AC_VVVF, 32_000, 190, 4, 2, 350);
    }

    @Test
    void savesAndLoadsPerSidingCarSettings() throws IOException {
        WorldPhysicsSettingsStore store = new WorldPhysicsSettingsStore(temporaryDirectory);
        WorldPhysicsSettings settings = new WorldPhysicsSettings();
        settings.setCars("siding-001", List.of(motorCar()));

        store.save(settings);
        WorldPhysicsSettings loaded = store.load();

        assertEquals(1, loaded.schemaVersion());
        assertEquals(List.of(motorCar()), loaded.getCars("siding-001"));
        assertTrue(loaded.getCars("unknown-siding").isEmpty());
    }

    @Test
    void removesSidingAndPersistsRemoval() throws IOException {
        WorldPhysicsSettingsStore store = new WorldPhysicsSettingsStore(temporaryDirectory);
        WorldPhysicsSettings settings = new WorldPhysicsSettings();
        settings.setCars("siding-001", List.of(motorCar()));
        settings.removeSiding("siding-001");

        store.save(settings);

        assertTrue(store.load().getCars("siding-001").isEmpty());
    }

    @Test
    void rejectsBlankSidingIdsAndEmptyCarLists() {
        WorldPhysicsSettings settings = new WorldPhysicsSettings();
        assertThrows(IllegalArgumentException.class,
                () -> settings.setCars(" ", List.of(motorCar())));
        assertThrows(IllegalArgumentException.class,
                () -> settings.setCars("siding-001", List.of()));
    }

    @Test
    void missingSettingsFileUsesEmptyDefaults() throws IOException {
        WorldPhysicsSettingsStore store = new WorldPhysicsSettingsStore(temporaryDirectory);
        WorldPhysicsSettings loaded = store.load();
        assertEquals(1, loaded.schemaVersion());
        assertTrue(loaded.sidings().isEmpty());
    }

    @Test
    void rejectsUnsupportedSchemaVersion() throws IOException {
        WorldPhysicsSettingsStore store = new WorldPhysicsSettingsStore(temporaryDirectory);
        java.nio.file.Files.createDirectories(store.file().getParent());
        java.nio.file.Files.writeString(store.file(),
                "{\"schemaVersion\":99,\"sidings\":{}}");
        assertThrows(IOException.class, store::load);
    }

    @Test
    void reportsCorruptJsonAsIOException() throws IOException {
        WorldPhysicsSettingsStore store = new WorldPhysicsSettingsStore(temporaryDirectory);
        java.nio.file.Files.createDirectories(store.file().getParent());
        java.nio.file.Files.writeString(store.file(), "{not-json");

        assertThrows(IOException.class, store::load);
    }
}
