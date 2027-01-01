package dev.oyama.mtr4physics.physics;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

class RegenerativeBrakeEligibilityTest {
    @Test
    void zeroSpeedNeverProducesRegenerativeCurrentEvenIfAcLineIsReceptive() {
        assertFalse(RegenerativeBrakeEligibility.isActive(
                -4, 0.0, 450.0, true, 1.0));
    }

    @Test
    void movingTrainWithRealRegenerativeDemandCanRegenerate() {
        assertTrue(RegenerativeBrakeEligibility.isActive(
                -4, 12.0, 450.0, true, 1.0));
    }

    @Test
    void rejectedLinePreventsRegenerativeCurrent() {
        assertFalse(RegenerativeBrakeEligibility.isActive(
                -4, 12.0, 450.0, false, 1.0));
    }

    @Test
    void zeroRegenerativeDemandPreventsCurrent() {
        assertFalse(RegenerativeBrakeEligibility.isActive(
                -4, 12.0, 0.0, true, 1.0));
    }

    @Test
    void neutralAndEmergencyNotchesAreNotMotorRegenerationCommands() {
        assertFalse(RegenerativeBrakeEligibility.isActive(
                0, 12.0, 450.0, true, 1.0));
        assertFalse(RegenerativeBrakeEligibility.isActive(
                -8, 12.0, 450.0, true, 1.0));
    }
}
