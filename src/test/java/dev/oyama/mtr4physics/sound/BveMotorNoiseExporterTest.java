package dev.oyama.mtr4physics.sound;

import dev.oyama.mtr4physics.physics.CarAcousticConfig;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

class BveMotorNoiseExporterTest {
    @TempDir Path directory;

    @Test
    void exportsBve5And6MotorNoiseFilesWithElectricalCalibration() throws Exception {
        var acoustic = List.of(CarAcousticConfig.defaults());
        var power = new PhysicalPcmSynthesizer.State(18, .43, 25, 0, 0, 0, 0,
                0, 0, 0, 10_000, 65_000, .28, 0, acoustic, 1500, 420);
        var brake = new PhysicalPcmSynthesizer.State(18, .43, 25, 0, 0, 0, 0,
                0, 0, 0, 10_000, 65_000, .28, 0, acoustic, 900, -250);

        BveMotorNoiseExporter.export(directory, power, brake, 22050, .5);

        for (String name : List.of("MotorPower.wav", "MotorBrake.wav", "MotorNoise.txt",
                "sound.cfg", "PowerFreq.csv", "PowerVol.csv", "BrakeFreq.csv", "BrakeVol.csv")) {
            assertTrue(Files.exists(directory.resolve(name)), "missing " + name);
        }
        String powerVolume = Files.readString(directory.resolve("PowerVol.csv"));
        String brakeVolume = Files.readString(directory.resolve("BrakeVol.csv"));
        assertTrue(powerVolume.contains("voltage=1500.00000 V, current=420.00000 A"));
        assertTrue(brakeVolume.contains("voltage=900.00000 V, current=-250.00000 A"));
        assertTrue(Files.readString(directory.resolve("MotorNoise.txt")).contains("Frequency = PowerFreq.csv"));
        assertTrue(Files.readString(directory.resolve("sound.cfg")).contains("1 = MotorBrake.wav"));
        assertEquals("RIFF", new String(Files.readAllBytes(directory.resolve("MotorPower.wav")), 0, 4));
    }
    @Test
    void motorExportUsesCurrentSignAndIsSilentAtZero() {
        var acoustic = List.of(CarAcousticConfig.defaults());
        var positive = new PhysicalPcmSynthesizer.State(18, .43, 25, 0, 0, 0, 0,
                0, 0, 0, 10_000, 65_000, .28, 0, acoustic, 1500, 420);
        var negative = new PhysicalPcmSynthesizer.State(18, .43, 25, 0, 0, 0, 0,
                0, 0, 0, 10_000, 65_000, .28, 0, acoustic, 1500, -250);
        var zero = new PhysicalPcmSynthesizer.State(18, .43, 25, 0, 0, 0, 0,
                0, 0, 0, 10_000, 65_000, .28, 0, acoustic, 1500, 0);
        var nearZero = new PhysicalPcmSynthesizer.State(18, .43, 25, 0, 0, 0, 0,
                0, 0, 0, 10_000, 65_000, .28, 0, acoustic, 1500, 0.5);

        assertTrue(hasAudibleSample(BveMotorNoiseExporter.renderMotorForDirection(positive, 22050, 4096, false)));
        assertTrue(hasAudibleSample(BveMotorNoiseExporter.renderMotorForDirection(negative, 22050, 4096, true)));
        assertFalse(hasAudibleSample(BveMotorNoiseExporter.renderMotorForDirection(negative, 22050, 4096, false)));
        assertFalse(hasAudibleSample(BveMotorNoiseExporter.renderMotorForDirection(positive, 22050, 4096, true)));
        assertFalse(hasAudibleSample(BveMotorNoiseExporter.renderMotorForDirection(zero, 22050, 4096, false)));
        assertFalse(hasAudibleSample(BveMotorNoiseExporter.renderMotorForDirection(zero, 22050, 4096, true)));
        assertFalse(hasAudibleSample(BveMotorNoiseExporter.renderMotorForDirection(nearZero, 22050, 4096, false)));
        assertFalse(hasAudibleSample(BveMotorNoiseExporter.renderMotorForDirection(nearZero, 22050, 4096, true)));
    }

    private static boolean hasAudibleSample(short[] samples) {
        for (short sample : samples) if (sample != 0) return true;
        return false;
    }

}
