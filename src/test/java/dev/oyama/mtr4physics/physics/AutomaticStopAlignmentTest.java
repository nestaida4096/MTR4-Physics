package dev.oyama.mtr4physics.physics;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

class AutomaticStopAlignmentTest {
    @Test
    void automaticPhysicsStopBeforeMtrTargetAlignsToTarget() {
        assertTrue(AutomaticStopAlignment.shouldSnapToMtrStop(
                false, false, -1.0, 0.0, 100.0, 100.25));
    }

    @Test
    void manualOperationIsNeverAlignedByThisGuard() {
        assertFalse(AutomaticStopAlignment.shouldSnapToMtrStop(
                true, false, -1.0, 0.0, 100.0, 100.25));
    }

    @Test
    void existingMtrTransitionStateIsPreservedWithoutAdditionalSnap() {
        assertFalse(AutomaticStopAlignment.shouldSnapToMtrStop(
                false, true, -1.0, 0.0, 100.0, 100.25));
    }

    @Test
    void ordinaryRunningMotionIsNotSnapped() {
        assertFalse(AutomaticStopAlignment.shouldSnapToMtrStop(
                false, false, -1.0, 0.05, 100.0, 100.25));
    }

    @Test
    void positiveSpeedTargetIsNotSnapped() {
        assertFalse(AutomaticStopAlignment.shouldSnapToMtrStop(
                false, false, 20.0, 0.0, 100.0, 100.25));
    }

    @Test
    void invalidOrBehindStoppingPointIsNotSnapped() {
        assertFalse(AutomaticStopAlignment.shouldSnapToMtrStop(
                false, false, -1.0, 0.0, 100.0, 99.0));
    }
}
