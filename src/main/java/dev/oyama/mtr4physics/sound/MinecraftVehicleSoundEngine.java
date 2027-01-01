package dev.oyama.mtr4physics.sound;

import net.minecraft.client.MinecraftClient;
import net.minecraft.client.sound.PositionedSoundInstance;
import net.minecraft.sound.SoundCategory;
import net.minecraft.sound.SoundEvent;
import net.minecraft.util.Identifier;
import net.minecraft.util.math.random.Random;

import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/** One-shot vehicle audio routed through Minecraft's sound engine and attenuation. */
public final class MinecraftVehicleSoundEngine {
    private static final Map<String, Long> LAST_PLAYED = new ConcurrentHashMap<>();
    private MinecraftVehicleSoundEngine() {}

    public static void clear() { LAST_PLAYED.clear(); }

    public static void tick(String vehicleId, SoundEventModel.Intensities sound,
            double speedMps, double x, double y, double z,
            double compressorX, double compressorY, double compressorZ,
            List<double[]> railJointPositions) {
        tick(vehicleId, sound, speedMps, x, y, z, compressorX, compressorY, compressorZ,
                railJointPositions, List.of());
    }

    public static void tick(String vehicleId, SoundEventModel.Intensities sound,
            double speedMps, double x, double y, double z,
            double compressorX, double compressorY, double compressorZ,
            List<double[]> railJointPositions, List<double[]> bogiePositions) {
        if (vehicleId == null || sound == null || !Double.isFinite(x)
                || !Double.isFinite(y) || !Double.isFinite(z)) return;
        if (bogiePositions == null || bogiePositions.isEmpty()) {
            play(vehicleId, "rolling", speedMps > 2.0, 700, 0.12, 0.9 + speedMps / 100.0,
                    x, y, z);
        } else {
            for (int i = 0; i < bogiePositions.size(); i++) {
                double[] bogie = bogiePositions.get(i);
                if (validPosition(bogie)) {
                    play(vehicleId + ":bogie:" + i, "rolling", speedMps > 2.0,
                            700, 0.12, 0.9 + speedMps / 100.0,
                            bogie[0], bogie[1], bogie[2]);
                }
            }
        }
        // One-shot pulse on the tick where an actual track-node crossing is detected.
        // Pitch is linear: 0 at 0 km/h, 1 at 40 km/h, and continues above 1 thereafter.
        if (railJointPositions != null) {
            for (double[] joint : railJointPositions) {
                if (joint == null || joint.length < 3
                        || !Double.isFinite(joint[0]) || !Double.isFinite(joint[1])
                        || !Double.isFinite(joint[2])) continue;
                play(vehicleId, "rail_joint", true, 0, 1.0,
                        SoundEventModel.railJointPitch(speedMps), joint[0], joint[1], joint[2]);
            }
        }
        play(vehicleId, "compressor", sound.compressor() > 0.10, 1200, sound.compressor(),
                1.0, compressorX, compressorY, compressorZ);
        play(vehicleId, "brake_air", sound.brakeAir() > 0.08, 500, sound.brakeAir(),
                1.0, x, y, z);
        play(vehicleId, "brake_exhaust", sound.brakeExhaust() > 0.08, 500,
                sound.brakeExhaust(), 1.0, x, y, z);
        play(vehicleId, "suspension", sound.suspension() > 0.15, 450,
                sound.suspension(), 0.9 + speedMps / 100.0, x, y, z);
        play(vehicleId, "stop_impact", sound.stopImpact() > 0.10, 1200,
                sound.stopImpact(), 1.0, x, y, z);
        if (bogiePositions == null || bogiePositions.isEmpty()) {
            play(vehicleId, "flange", sound.flangeSqueal() > 0.10, 450,
                    sound.flangeSqueal(), 0.9 + speedMps / 100.0, x, y, z);
        } else {
            for (int i = 0; i < bogiePositions.size(); i++) {
                double[] bogie = bogiePositions.get(i);
                if (validPosition(bogie)) {
                    play(vehicleId + ":bogie:" + i, "flange", sound.flangeSqueal() > 0.10,
                            450, sound.flangeSqueal(), 0.9 + speedMps / 100.0,
                            bogie[0], bogie[1], bogie[2]);
                }
            }
        }
    }

    private static boolean validPosition(double[] position) {
        return position != null && position.length >= 3
                && Double.isFinite(position[0]) && Double.isFinite(position[1])
                && Double.isFinite(position[2]);
    }

    private static void play(String vehicleId, String category, boolean active, long intervalMs,
            double intensity, double pitch, double x, double y, double z) {
        if (!active) return;
        if (intervalMs > 0) {
            long now = System.currentTimeMillis();
            String key = vehicleId + ":" + category;
            Long previous = LAST_PLAYED.get(key);
            if (previous != null && now - previous < intervalMs) return;
            LAST_PLAYED.put(key, now);
        }
        int variant = Random.create().nextInt(2) + 1;
        String event = switch (category) {
            case "rolling" -> "manual/rolling_0" + variant;
            case "rail_joint" -> "manual/rail_joint_0" + variant;
            case "compressor" -> "manual/compressor_0" + variant;
            case "brake_air" -> "manual/brake_air_0" + variant;
            case "brake_exhaust" -> "manual/brake_exhaust_0" + variant;
            case "suspension" -> "manual/suspension_0" + variant;
            case "stop_impact" -> "manual/stop_impact_0" + variant;
            case "flange" -> "manual/flange_0" + variant;
            default -> null;
        };
        if (event == null) return;
        float volume = (float) Math.max(0.04, Math.min(0.85, intensity * 0.65));
        SoundEvent soundEvent = SoundEvent.of(new Identifier("mtr4physics", event));
        MinecraftClient.getInstance().getSoundManager().play(
                new PositionedSoundInstance(soundEvent, SoundCategory.NEUTRAL, volume,
                        (float) Math.max(0, Math.min(Float.MAX_VALUE, pitch)),
                        Random.create(), x, y, z));
    }
}
