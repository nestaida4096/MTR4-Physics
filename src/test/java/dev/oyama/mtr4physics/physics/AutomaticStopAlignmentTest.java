package dev.oyama.mtr4physics.physics;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

class AutomaticStopAlignmentTest {
    @Test
    void preservesPostMtrPositionWhenAutomaticPhysicsStopsEarly() {
        assertTrue(AutomaticStopAlignment.shouldPreservePostMtrPosition(
                false, false, -1, 0));
    }

    @Test
    void doesNotChangeManualMovement() {
        assertFalse(AutomaticStopAlignment.shouldPreservePostMtrPosition(
                true, false, -1, 0));
    }

    @Test
    void doesNotOverrideMtrStartupArrivalOrDwellTransition() {
        assertFalse(AutomaticStopAlignment.shouldPreservePostMtrPosition(
                false, true, -1, 0));
    }

    @Test
    void requiresPhysicsCandidateToActuallyBeStopped() {
        assertFalse(AutomaticStopAlignment.shouldPreservePostMtrPosition(
                false, false, -1, 0.05));
    }

    @Test
    void appliesOnlyToMtrStopEnvelope() {
        assertFalse(AutomaticStopAlignment.shouldPreservePostMtrPosition(
                false, false, 5, 0));
    }
}
