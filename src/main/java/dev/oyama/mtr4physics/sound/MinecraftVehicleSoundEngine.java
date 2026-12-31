package dev.oyama.mtr4physics.sound;

import net.minecraft.client.MinecraftClient;
import net.minecraft.client.sound.PositionedSoundInstance;
import net.minecraft.sound.SoundCategory;
import net.minecraft.sound.SoundEvent;
import net.minecraft.util.Identifier;
import net.minecraft.util.math.random.Random;

import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/** One-shot vehicle audio routed through Minecraft's sound engine and attenuation. */
public final class MinecraftVehicleSoundEngine {
    private static final Map<String, Long> LAST_PLAYED = new ConcurrentHashMap<>();
    private MinecraftVehicleSoundEngine() {}

    public static void clear() {
        LAST_PLAYED.clear();
    }

    public static void tick(String vehicleId, SoundEventModel.Intensities sound,
            double speedMps, double x, double y, double z) {
        if (vehicleId == null || sound == null || !Double.isFinite(x)
                || !Double.isFinite(y) || !Double.isFinite(z)) return;
        play(vehicleId, "rolling", speedMps > 2.0, 700, 0.12, speedMps, x, y, z);
        play(vehicleId, "rail_joint", sound.railJoint() > 0.05, 120, sound.railJoint(), speedMps, x, y, z);
        play(vehicleId, "brake_air", sound.compressor() > 0.10, 1200, sound.compressor(), speedMps, x, y, z);
        play(vehicleId, "brake_exhaust", sound.brakeExhaust() > 0.08, 500, sound.brakeExhaust(), speedMps, x, y, z);
        play(vehicleId, "suspension", sound.suspension() > 0.15, 450, sound.suspension(), speedMps, x, y, z);
        play(vehicleId, "stop_impact", sound.stopImpact() > 0.10, 1200, sound.stopImpact(), speedMps, x, y, z);
        play(vehicleId, "flange", sound.flangeSqueal() > 0.10, 450, sound.flangeSqueal(), speedMps, x, y, z);
    }

    private static void play(String vehicleId, String category, boolean active, long intervalMs,
            double intensity, double speedMps, double x, double y, double z) {
        if (!active) return;
        long now = System.currentTimeMillis();
        String key = vehicleId + ":" + category;
        Long previous = LAST_PLAYED.get(key);
        if (previous != null && now - previous < intervalMs) return;
        LAST_PLAYED.put(key, now);
        int variant = Random.create().nextInt(2) + 1;
        String event = switch (category) {
            case "rolling" -> "manual/rolling_0" + variant;
            case "rail_joint" -> "manual/rail_joint_0" + variant;
            case "brake_air" -> "manual/brake_air_0" + variant;
            case "brake_exhaust" -> "manual/brake_exhaust_0" + variant;
            case "suspension" -> "manual/suspension_0" + variant;
            case "stop_impact" -> "manual/stop_impact_0" + variant;
            case "flange" -> "manual/flange_0" + variant;
            default -> null;
        };
        if (event == null) return;
        float volume = (float) Math.max(0.04, Math.min(0.85, intensity * 0.65));
        float pitch = (float) Math.max(0.75, Math.min(1.35, 0.9 + speedMps / 100.0));
        SoundEvent soundEvent = SoundEvent.of(new Identifier("mtr4physics", event));
        MinecraftClient.getInstance().getSoundManager().play(
                new PositionedSoundInstance(soundEvent, SoundCategory.NEUTRAL, volume, pitch,
                        Random.create(), x, y, z));
    }
}
