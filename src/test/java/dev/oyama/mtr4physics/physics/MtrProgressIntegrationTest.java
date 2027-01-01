package dev.oyama.mtr4physics.physics;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

class MtrProgressIntegrationTest {
    @Test
    void speedIsLimitedSoMtrCannotPassTheStopCoordinateInOneTick() {
        assertEquals(2.0, MtrProgressIntegration.limitSpeedToStopPoint(5.0, 0.1, 50), 1.0E-9);
    }

    @Test
    void speedIsUnchangedWhenItCannotReachTheStopCoordinateThisTick() {
        assertEquals(2.0, MtrProgressIntegration.limitSpeedToStopPoint(2.0, 10.0, 50), 1.0E-9);
    }

    @Test
    void nonPositiveRemainingDistancePreventsFurtherProgress() {
        assertEquals(0.0, MtrProgressIntegration.limitSpeedToStopPoint(2.0, 0.0, 50), 1.0E-9);
        assertEquals(0.0, MtrProgressIntegration.limitSpeedToStopPoint(2.0, -0.1, 50), 1.0E-9);
    }

    @Test
    void predictedProgressStopsExactlyAtMtrCoordinate() {
        assertEquals(100.0, MtrProgressIntegration.nextProgress(99.9, 5.0, 50, 100.0), 1.0E-9);
    }

    @Test
    void invalidInputIsRejected() {
        assertThrows(IllegalArgumentException.class,
                () -> MtrProgressIntegration.limitSpeedToStopPoint(1.0, 1.0, 0));
    }
}
