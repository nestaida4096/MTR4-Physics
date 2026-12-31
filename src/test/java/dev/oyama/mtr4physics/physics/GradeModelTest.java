package dev.oyama.mtr4physics.physics;

import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

class GradeModelTest {
    @Test void uphillReducesAcceleration() {
        assertTrue(GradeModel.accelerationAlongTrackMps2(0.05) < 0);
    }
    @Test void downhillIncreasesAcceleration() {
        assertTrue(GradeModel.accelerationAlongTrackMps2(-0.05) > 0);
    }
    @Test void levelTrackHasNoGravityComponent() {
        assertEquals(0, GradeModel.accelerationAlongTrackMps2(0), 1.0e-12);
    }
    @Test void rejectsNonFiniteGrade() {
        assertThrows(IllegalArgumentException.class,
                () -> GradeModel.accelerationAlongTrackMps2(Double.NaN));
    }
}
