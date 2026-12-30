package dev.oyama.mtr4physics.physics;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;

/** Atomic JSON persistence for one Minecraft world's vehicle physics settings. */
public final class WorldPhysicsSettingsStore {
    private static final Gson GSON = new GsonBuilder().setPrettyPrinting().create();
    private final Path file;

    public WorldPhysicsSettingsStore(Path worldRoot) {
        this.file = worldRoot.resolve("mtr4physics").resolve("physics-settings.json");
    }

    public WorldPhysicsSettings load() throws IOException {
        if (!Files.exists(file)) {
            return new WorldPhysicsSettings();
        }
        String json = Files.readString(file, StandardCharsets.UTF_8);
        WorldPhysicsSettings settings;
        try {
            settings = GSON.fromJson(json, WorldPhysicsSettings.class);
        } catch (RuntimeException exception) {
            throw new IOException("Physics settings JSON is malformed: " + file, exception);
        }
        if (settings == null) {
            throw new IOException("Physics settings file is empty or invalid: " + file);
        }
        try {
            settings.migrateAndValidate();
        } catch (RuntimeException exception) {
            throw new IOException("Physics settings validation failed: " + file, exception);
        }
        return settings;
    }

    public void save(WorldPhysicsSettings settings) throws IOException {
        if (settings == null) {
            throw new IllegalArgumentException("settings must not be null");
        }
        settings.migrateAndValidate();
        Files.createDirectories(file.getParent());
        Path temporary = file.resolveSibling(file.getFileName() + ".tmp");
        Files.writeString(temporary, GSON.toJson(settings), StandardCharsets.UTF_8);
        try {
            Files.move(temporary, file, StandardCopyOption.REPLACE_EXISTING,
                    StandardCopyOption.ATOMIC_MOVE);
        } catch (IOException atomicMoveFailure) {
            Files.move(temporary, file, StandardCopyOption.REPLACE_EXISTING);
        }
    }

    public Path file() {
        return file;
    }
}
