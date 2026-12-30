package dev.oyama.mtr4physics.sound;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

class SoundPackGeneratorTest {
    @TempDir Path tempDir;

    @Test
    void generatesIndependentValidPcmWaveFiles() throws IOException {
        List<Path> files = SoundPackGenerator.generatePack(tempDir, 22_050, 0.25);
        assertEquals(7, files.size());
        for (Path file : files) {
            byte[] bytes = Files.readAllBytes(file);
            assertTrue(bytes.length > 44);
            assertEquals("RIFF", new String(bytes, 0, 4, java.nio.charset.StandardCharsets.US_ASCII));
            assertEquals("WAVE", new String(bytes, 8, 4, java.nio.charset.StandardCharsets.US_ASCII));
            assertEquals("fmt ", new String(bytes, 12, 4, java.nio.charset.StandardCharsets.US_ASCII));
            assertEquals("data", new String(bytes, 36, 4, java.nio.charset.StandardCharsets.US_ASCII));
            assertEquals(bytes.length - 44, (bytes[40] & 255) | ((bytes[41] & 255) << 8)
                    | ((bytes[42] & 255) << 16) | ((bytes[43] & 255) << 24));
        }
    }

    @Test
    void rejectsInvalidGenerationParameters() {
        assertThrows(IllegalArgumentException.class,
                () -> SoundPackGenerator.generatePack(tempDir, 1000, 1));
        assertThrows(IllegalArgumentException.class,
                () -> SoundPackGenerator.generatePack(tempDir, 44100, 0));
    }
}