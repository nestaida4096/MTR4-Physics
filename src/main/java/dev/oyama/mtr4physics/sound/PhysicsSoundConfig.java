package dev.oyama.mtr4physics.sound;

import java.util.EnumMap;
import java.util.Map;

/** Client-side sound preferences; does not affect authoritative train physics. */
public final class PhysicsSoundConfig {
    private final boolean enabled;
    private final double masterVolume;
    private final double hearingDistanceBlocks;
    private final Map<SoundType, Boolean> categoryEnabled;

    public PhysicsSoundConfig(boolean enabled, double masterVolume, double hearingDistanceBlocks,
                              Map<SoundType, Boolean> categoryEnabled) {
        if (!Double.isFinite(masterVolume) || masterVolume < 0 || masterVolume > 1) {
            throw new IllegalArgumentException("masterVolume must be in [0, 1]");
        }
        if (!Double.isFinite(hearingDistanceBlocks)
                || hearingDistanceBlocks < 1 || hearingDistanceBlocks > 256) {
            throw new IllegalArgumentException("hearingDistanceBlocks must be in [1, 256]");
        }
        this.enabled = enabled;
        this.masterVolume = masterVolume;
        this.hearingDistanceBlocks = hearingDistanceBlocks;
        this.categoryEnabled = new EnumMap<>(SoundType.class);
        for (SoundType type : SoundType.values()) {
            this.categoryEnabled.put(type, categoryEnabled == null
                    || !categoryEnabled.containsKey(type) || Boolean.TRUE.equals(categoryEnabled.get(type)));
        }
    }

    public static PhysicsSoundConfig defaults() {
        return new PhysicsSoundConfig(true, 0.7, 48, Map.of());
    }

    public boolean enabled() { return enabled; }
    public double masterVolume() { return masterVolume; }
    public double hearingDistanceBlocks() { return hearingDistanceBlocks; }

    public boolean isEnabled(SoundType type) {
        return enabled && Boolean.TRUE.equals(categoryEnabled.get(type));
    }

    public double volume(SoundType type, double eventIntensity) {
        if (!isEnabled(type) || !Double.isFinite(eventIntensity)) return 0;
        return masterVolume * Math.max(0, Math.min(1, eventIntensity));
    }

    public Map<SoundType, Boolean> categorySettings() {
        return Map.copyOf(categoryEnabled);
    }
}
