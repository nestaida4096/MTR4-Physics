package dev.oyama.mtr4physics.physics;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

class AutomaticStopAlignmentTest {
    @Test
    void resetsAtoStateThroughoutAutomaticStationDwell() {
        assertTrue(AutomaticStopAlignment.shouldResetAtoState(false, false, false, true));
        assertTrue(AutomaticStopAlignment.shouldResetAtoState(false, false, true, false));
        assertTrue(AutomaticStopAlignment.shouldResetAtoState(false, true, false, false));
    }

    @Test
    void doesNotResetManualControllerStateDuringDwell() {
        assertFalse(AutomaticStopAlignment.shouldResetAtoState(true, false, false, true));
    }

    @Test
    void detectsFirstMovingTickFromStoppedPhysicalState() {
        assertTrue(AutomaticStopAlignment.isStartingFromStop(0.0, 0.03));
    }

    @Test
    void doesNotTreatContinuingMotionAsDeparture() {
        assertFalse(AutomaticStopAlignment.isStartingFromStop(0.03, 0.05));
    }

    @Test
    void doesNotTreatStoppedStateAsDeparture() {
        assertFalse(AutomaticStopAlignment.isStartingFromStop(0.0, 0.0));
    }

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

    @Test
    void keepsMtrApproachSpeedWhenPhysicalModelStopsTooEarly() {
        assertEquals(0.05, AutomaticStopAlignment.retainApproachSpeed(
                false, false, -1, 0, 0.05, 0.05, 10.0, 0.75), 1.0e-9);
    }

    @Test
    void mtrMinimumApproachSpeedCannotIncreaseCurrentSpeedDuringBraking() {
        assertEquals(0.05, AutomaticStopAlignment.retainApproachSpeed(
                false, false, -1, 0, 0.5, 0.05, 10.0, 0.75), 1.0e-9);
    }

    @Test
    void retainsLowerMtrApproachSpeedWhenItIsAlreadyDecelerating() {
        assertEquals(0.03, AutomaticStopAlignment.retainApproachSpeed(
                false, false, -1, 0, 0.03, 0.05, 10.0, 0.75), 1.0e-9);
    }

    @Test
    void allowsPhysicalStopInsideStopTolerance() {
        assertEquals(0.0, AutomaticStopAlignment.retainApproachSpeed(
                false, false, -1, 0, 0.05, 0.05, 0.5, 0.75), 1.0e-9);
    }

    @Test
    void doesNotChangeManualApproachSpeed() {
        assertEquals(0.0, AutomaticStopAlignment.retainApproachSpeed(
                true, false, -1, 0, 0.05, 0.05, 10.0, 0.75), 1.0e-9);
    }

    @Test
    void doesNotOverrideMtrArrivalOrStartupTransition() {
        assertEquals(0.0, AutomaticStopAlignment.retainApproachSpeed(
                false, true, -1, 0, 0.05, 0.05, 10.0, 0.75), 1.0e-9);
    }
}
