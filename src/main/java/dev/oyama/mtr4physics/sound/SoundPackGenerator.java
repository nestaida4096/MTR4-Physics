package dev.oyama.mtr4physics.sound;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;

/**
 * Offline PCM/WAV generator for the physical sound-event set.
 * Produces separate mono, 16-bit PCM files so packs can be mixed or replaced independently.
 */
public final class SoundPackGenerator {
    private static final int CHANNELS = 1;
    private static final int BITS_PER_SAMPLE = 16;

    private SoundPackGenerator() {
    }

    public static List<Path> generatePack(Path outputDirectory, int sampleRate, double durationSeconds)
            throws IOException {
        if (outputDirectory == null || sampleRate < 8_000 || sampleRate > 192_000
                || !Double.isFinite(durationSeconds) || durationSeconds < 0.1 || durationSeconds > 30) {
            throw new IllegalArgumentException("Invalid output directory, sample rate, or duration");
        }
        Files.createDirectories(outputDirectory);
        int frames = (int) Math.round(sampleRate * durationSeconds);
        String[] names = {"traction_motor", "rail_joint", "compressor", "brake_exhaust",
                "suspension", "stop_impact", "flange_squeal"};
        List<Path> generated = new ArrayList<>(names.length);
        for (int index = 0; index < names.length; index++) {
            byte[] pcm = synthesize(index, sampleRate, frames);
            Path file = outputDirectory.resolve(names[index] + ".wav");
            writeWave(file, pcm, sampleRate);
            generated.add(file);
        }
        return List.copyOf(generated);
    }

    private static byte[] synthesize(int type, int sampleRate, int frames) {
        byte[] pcm = new byte[frames * 2];
        long noise = 0x5DEECE66DL + type * 0x9E3779B9L;
        for (int i = 0; i < frames; i++) {
            double t = i / (double) sampleRate;
            double progress = i / (double) Math.max(1, frames - 1);
            double envelope;
            double sample;
            switch (type) {
                case 0 -> { // motor: rising carrier with harmonic content
                    double frequency = 55 + 720 * progress;
                    double phase = 2 * Math.PI * (55 * t + 360 * progress * t);
                    envelope = Math.min(1, progress * 5) * (0.75 + 0.25 * Math.sin(2 * Math.PI * 3 * t));
                    sample = envelope * (0.48 * Math.sin(phase) + 0.16 * Math.sin(phase * 2));
                }
                case 1 -> { // repeated rail-joint impacts
                    double phase = t % 0.42;
                    envelope = Math.exp(-phase * 24);
                    sample = envelope * (Math.sin(2 * Math.PI * 95 * phase) + 0.25 * Math.sin(2 * Math.PI * 310 * phase));
                }
                case 2 -> { // compressor motor with periodic pressure cycle
                    envelope = 0.35 + 0.65 * Math.pow(Math.max(0, Math.sin(2 * Math.PI * 1.2 * t)), 2);
                    sample = envelope * (0.55 * Math.sin(2 * Math.PI * 58 * t) + 0.2 * Math.sin(2 * Math.PI * 116 * t));
                }
                case 3 -> { // brake exhaust: filtered deterministic noise burst
                    noise = (noise * 25214903917L + 11) & ((1L << 48) - 1);
                    double n = (((noise >>> 32) & 0xFFFF) / 32767.5) - 1.0;
                    envelope = Math.pow(Math.sin(Math.PI * progress), 2) * Math.exp(-progress * 1.4);
                    sample = n * envelope * 0.65;
                }
                case 4 -> { // suspension: low damped oscillation
                    envelope = Math.exp(-progress * 4.5);
                    sample = envelope * (0.62 * Math.sin(2 * Math.PI * 7.5 * t)
                            + 0.18 * Math.sin(2 * Math.PI * 13 * t));
                }
                case 5 -> { // stop impact: short transient and decay
                    envelope = Math.exp(-t * 18);
                    sample = envelope * (0.8 * Math.sin(2 * Math.PI * 72 * t)
                            + 0.22 * Math.sin(2 * Math.PI * 240 * t));
                }
                default -> { // flange squeal: narrow high-frequency tone
                    double fade = Math.min(1, progress * 8) * Math.min(1, (1 - progress) * 8);
                    envelope = fade * (0.65 + 0.35 * Math.sin(2 * Math.PI * 4 * t));
                    sample = envelope * (0.7 * Math.sin(2 * Math.PI * 1850 * t)
                            + 0.15 * Math.sin(2 * Math.PI * 3700 * t));
                }
            }
            int value = (int) Math.round(Math.max(-1, Math.min(1, sample * 0.72)) * 32767);
            pcm[i * 2] = (byte) value;
            pcm[i * 2 + 1] = (byte) (value >>> 8);
        }
        return pcm;
    }

    private static void writeWave(Path file, byte[] pcm, int sampleRate) throws IOException {
        int byteRate = sampleRate * CHANNELS * BITS_PER_SAMPLE / 8;
        int blockAlign = CHANNELS * BITS_PER_SAMPLE / 8;
        byte[] header = new byte[44];
        ascii(header, 0, "RIFF");
        le32(header, 4, 36 + pcm.length);
        ascii(header, 8, "WAVE");
        ascii(header, 12, "fmt ");
        le32(header, 16, 16);
        le16(header, 20, 1);
        le16(header, 22, CHANNELS);
        le32(header, 24, sampleRate);
        le32(header, 28, byteRate);
        le16(header, 32, blockAlign);
        le16(header, 34, BITS_PER_SAMPLE);
        ascii(header, 36, "data");
        le32(header, 40, pcm.length);
        try (var out = Files.newOutputStream(file)) {
            out.write(header);
            out.write(pcm);
        }
    }

    private static void ascii(byte[] target, int offset, String value) {
        for (int i = 0; i < value.length(); i++) target[offset + i] = (byte) value.charAt(i);
    }

    private static void le16(byte[] target, int offset, int value) {
        target[offset] = (byte) value;
        target[offset + 1] = (byte) (value >>> 8);
    }

    private static void le32(byte[] target, int offset, int value) {
        for (int i = 0; i < 4; i++) target[offset + i] = (byte) (value >>> (8 * i));
    }

    public static void main(String[] args) throws IOException {
        Path output = args.length == 0 ? Path.of("build", "generated-sounds") : Path.of(args[0]);
        List<Path> files = generatePack(output, 44_100, 2.5);
        files.forEach(path -> System.out.println("Generated " + path));
    }
}