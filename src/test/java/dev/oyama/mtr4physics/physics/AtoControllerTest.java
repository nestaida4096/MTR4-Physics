package dev.oyama.mtr4physics.physics;

import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

class AtoControllerTest {
    @Test void usesIntermediateTractionNotches() {
        AtoController.State state = new AtoController.State();
        int notch = AtoController.selectNotch(state, 4.0, 5.0, 100,
                1.0, 1.0, false, 1000);
        assertTrue(notch >= 1 && notch <= 5);
    }
    @Test void delayedTrainMayUseP6AndP7() {
        AtoController.State state = new AtoController.State();
        int notch = AtoController.selectNotch(state, 1.0, 10.0, 100,
                1.0, 1.0, true, 1000);
        assertTrue(notch >= 1 && notch <= 7);
    }
    @Test void normalOperationNeverUsesP6OrP7() {
        AtoController.State state = new AtoController.State();
        int notch = AtoController.selectNotch(state, 1.0, 10.0, 100,
                1.0, 1.0, false, 1000);
        assertTrue(notch <= 5);
    }
    @Test void canUseB6AndB7ButNeverEmergency() {
        AtoController.State state = new AtoController.State();
        int notch = AtoController.selectNotch(state, 30.0, 0.0, 10,
                1.0, 1.0, false, 1000);
        assertTrue(notch <= -1 && notch >= -7);
    }
    @Test void noP5NeutralChatterInsideDeadband() {
        AtoController.State state = new AtoController.State();
        int first = AtoController.selectNotch(state, 9.4, 10.0, 100,
                1.0, 1.0, false, 1000);
        int second = AtoController.selectNotch(state, 9.7, 10.0, 100,
                1.0, 1.0, false, 50);
        assertEquals(first, second);
    }

    @Test void brakingDoesNotReleaseOnSmallSpeedErrorOscillation() {
        AtoController.State state = new AtoController.State();
        int braking = AtoController.selectNotch(state, 10.4, 10.0, 100,
                1.0, 1.0, false, 1000);
        assertTrue(braking < 0);

        int stillBraking = AtoController.selectNotch(state, 9.8, 10.0, 100,
                1.0, 1.0, false, 100);
        assertTrue(stillBraking < 0);

        int releasedAfterRecovery = AtoController.selectNotch(state, 9.7, 10.0, 100,
                1.0, 1.0, false, 200);
        assertEquals(0, releasedAfterRecovery);
    }

    @Test void strongerBrakeAppliesImmediately() {
        AtoController.State state = new AtoController.State();
        int first = AtoController.selectNotch(state, 10.3, 10.0, 100,
                1.0, 1.0, false, 1000);
        assertTrue(first < 0);
        int stronger = AtoController.selectNotch(state, 20.0, 10.0, 100,
                1.0, 1.0, false, 50);
        assertTrue(stronger < first);
    }

    @Test void stopEnvelopeStillBrakesWhenLessThanFiveCentimetersRemain() {
        AtoController.State state = new AtoController.State();
        int notch = AtoController.selectNotch(state, 1.0, -1.0, 0.01,
                1.0, 1.0, false, 1000);
        assertTrue(notch <= -1);
    }

    @Test void stopBrakeReleasesAtZeroSpeed() {
        AtoController.State state = new AtoController.State();
        int braking = AtoController.selectNotch(state, 1.0, 0.0, 0.01,
                1.0, 1.0, false, 1000);
        assertTrue(braking < 0);
        int released = AtoController.selectNotch(state, 0.0, 0.0, 0.0,
                1.0, 1.0, false, 50);
        assertEquals(0, released);
    }

    @Test void departureDoesNotInheritBrakeNotchFromPreviousStation() {
        AtoController.State state = new AtoController.State();
        int previousStationBrake = AtoController.selectNotch(state, 10.4, 10.0, 100,
                1.0, 1.0, false, 1000);
        assertTrue(previousStationBrake < 0);

        state.resetForStop();

        assertEquals(0, state.lastNotch());
        assertEquals(0, state.notchHoldMillis());
        int departureNotch = AtoController.selectNotch(state, 0.05, 15.0, 100,
                1.0, 1.0, false, 50);
        assertTrue(departureNotch > 0);
    }
}
