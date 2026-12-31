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

        assertEquals(WorldPhysicsSettings.CURRENT_SCHEMA_VERSION, loaded.schemaVersion());
        assertEquals(List.of(motorCar()), loaded.getCars("siding-001"));
        assertTrue(loaded.getCars("unknown-siding").isEmpty());
    }

    @Test
    void persistsPerCarAcousticGeometryAndComponentParameters() throws IOException {
        WorldPhysicsSettingsStore store = new WorldPhysicsSettingsStore(temporaryDirectory);
        WorldPhysicsSettings settings = new WorldPhysicsSettings();
        CarAcousticConfig acoustic = new CarAcousticConfig(
                List.of(-8.0, -5.0, 5.0, 8.0), List.of(-6.5, 6.5),
                2800, 1_350_000, 19_000, 710_000, 31_000,
                2.1e-4, .76, 1620, .72);
        CarPhysicsConfig car = new CarPhysicsConfig(true, MotorType.AC_VVVF,
                34_000, 200, 4, 2, 360, acoustic);
        settings.setCars("acoustic-test", List.of(car));
        store.save(settings);

        CarPhysicsConfig loaded = store.load().getCars("acoustic-test").get(0);
        assertEquals(acoustic, loaded.acoustics());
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
        assertEquals(WorldPhysicsSettings.CURRENT_SCHEMA_VERSION, loaded.schemaVersion());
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
