package dev.oyama.mtr4physics.sound;

import java.io.IOException;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Locale;

/**
 * Exports a BVE5/6 motor-noise pack. Electrical voltage/current are baked into
 * the generated power and regenerative-brake samples and their volume tables.
 */
public final class BveMotorNoiseExporter {
    private BveMotorNoiseExporter() {}

    public static void export(Path directory,
            PhysicalPcmSynthesizer.State powerState,
            PhysicalPcmSynthesizer.State brakeState,
            int sampleRate, double seconds) throws IOException {
        if (directory == null || powerState == null || brakeState == null
                || sampleRate < 8000 || sampleRate > 192000
                || !Double.isFinite(seconds) || seconds < 0.25 || seconds > 30) {
            throw new IllegalArgumentException("Invalid BVE motor-noise export parameters");
        }
        Files.createDirectories(directory);
        int frames = (int) Math.round(sampleRate * seconds);
        writeWav(directory.resolve("MotorPower.wav"),
                renderMotorForDirection(powerState, sampleRate, frames, false), sampleRate);
        writeWav(directory.resolve("MotorBrake.wav"),
                renderMotorForDirection(brakeState, sampleRate, frames, true), sampleRate);

        writeTable(directory.resolve("PowerFreq.csv"), powerState, true, false);
        writeTable(directory.resolve("PowerVol.csv"), powerState, true, true);
        writeTable(directory.resolve("BrakeFreq.csv"), brakeState, false, false);
        writeTable(directory.resolve("BrakeVol.csv"), brakeState, false, true);

        String motorNoise = """
                [Power]
                Volume = PowerVol.csv
                Frequency = PowerFreq.csv

                [Brake]
                Volume = BrakeVol.csv
                Frequency = BrakeFreq.csv
                """;
        String sound = """
                [Motor]
                0 = MotorPower.wav
                1 = MotorBrake.wav
                """;
        Files.writeString(directory.resolve("MotorNoise.txt"), motorNoise, StandardCharsets.UTF_8);
        Files.writeString(directory.resolve("sound.cfg"), sound, StandardCharsets.UTF_8);
    }

    static short[] renderMotorForDirection(PhysicalPcmSynthesizer.State state,
            int sampleRate, int frames, boolean regenerative) {
        boolean energized = Math.abs(state.motorCurrentA()) > 1.0;
        boolean correctDirection = energized
                && (regenerative ? state.motorCurrentA() < 0 : state.motorCurrentA() > 0);
        return correctDirection
                ? PhysicalPcmSynthesizer.render(PhysicalPcmSynthesizer.Channel.MOTOR, state, sampleRate, frames, 0)
                : new short[frames];
    }

    public static void main(String[] args) throws IOException {
        Path output = args.length > 0 ? Path.of(args[0]) : Path.of("build", "bve-motor-noise");
        double voltage = args.length > 1 ? Double.parseDouble(args[1]) : 1500;
        double tractionCurrent = args.length > 2 ? Double.parseDouble(args[2]) : 420;
        double regenerativeCurrent = args.length > 3 ? Double.parseDouble(args[3]) : -300;
        var acoustics = java.util.List.of(dev.oyama.mtr4physics.physics.CarAcousticConfig.defaults());
        var power = new PhysicalPcmSynthesizer.State(18, .43, 25, 0, 0, 0, 0,
                0, 0, 0, 10_000, 65_000, .28, 0, acoustics, voltage, tractionCurrent);
        var brake = new PhysicalPcmSynthesizer.State(18, .43, 25, 0, 0, 0, 0,
                0, 0, 0, 10_000, 65_000, .28, 0, acoustics, voltage, regenerativeCurrent);
        export(output, power, brake, 44100, 3.0);
        System.out.println("BVE5/6 motor-noise pack written to " + output.toAbsolutePath());
    }

    private static void writeTable(Path path, PhysicalPcmSynthesizer.State state,
                                   boolean power, boolean volume) throws IOException {
        double referenceSpeedKmh = Math.max(1.0, state.speedMps() * 3.6);
        double currentScale = Math.min(1.0, Math.abs(state.motorCurrentA()) / 500.0);
        double voltageScale = Math.min(1.0, state.lineVoltageV() / 1500.0);
        StringBuilder out = new StringBuilder("Bvets Motor Noise Table 1.00\n");
        out.append("# speed_kmh,track0; electrical voltage=")
                .append(format(state.lineVoltageV())).append(" V, current=")
                .append(format(state.motorCurrentA())).append(" A\n");
        for (int speed = 0; speed <= 160; speed += 5) {
            double value;
            if (volume) {
                boolean energized = Math.abs(state.motorCurrentA()) > 1.0;
                boolean correctDirection = energized
                        && (power ? state.motorCurrentA() > 0 : state.motorCurrentA() < 0);
                value = !correctDirection || speed == 0 ? 0 : currentScale * voltageScale
                        * Math.min(1.0, speed / Math.max(1.0, referenceSpeedKmh * 0.18));
            } else {
                value = speed == 0 ? 0.05
                        : Math.max(0.05, Math.min(3.0, speed / referenceSpeedKmh));
            }
            out.append(speed).append(',').append(format(value)).append('\n');
        }
        Files.writeString(path, out.toString(), StandardCharsets.UTF_8);
    }

    private static String format(double value) {
        return String.format(Locale.ROOT, "%.5f", value);
    }

    private static void writeWav(Path path, short[] samples, int sampleRate) throws IOException {
        byte[] pcm = new byte[samples.length * 2];
        ByteBuffer.wrap(pcm).order(ByteOrder.LITTLE_ENDIAN).asShortBuffer().put(samples);
        byte[] header = new byte[44];
        ascii(header, 0, "RIFF");
        le32(header, 4, 36 + pcm.length);
        ascii(header, 8, "WAVE");
        ascii(header, 12, "fmt ");
        le32(header, 16, 16);
        le16(header, 20, 1);
        le16(header, 22, 1);
        le32(header, 24, sampleRate);
        le32(header, 28, sampleRate * 2);
        le16(header, 32, 2);
        le16(header, 34, 16);
        ascii(header, 36, "data");
        le32(header, 40, pcm.length);
        try (var output = Files.newOutputStream(path)) {
            output.write(header);
            output.write(pcm);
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
}
