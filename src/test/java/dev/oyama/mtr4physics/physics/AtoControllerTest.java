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
    @Test
    void overspeedUsesB7AndDoesNotReleaseUntilBelowTheLimit() {
        AtoController.State state = new AtoController.State();

        int applied = AtoController.selectNotch(state, 20.0, 15.0, 10_000.0,
                1.0, 1.0, false, 1000);
        assertEquals(-7, applied);

        int retained = AtoController.selectNotch(state, 15.05, 15.0, 10_000.0,
                1.0, 1.0, false, 200);
        assertEquals(-7, retained);

        int released = AtoController.selectNotch(state, 14.8, 15.0, 10_000.0,
                1.0, 1.0, false, 500);
        assertEquals(0, released);
    }

    @Test
    void independentClientPredictionMatchesServerNotchesForIdenticalSamples() {
        AtoController.State serverState = new AtoController.State();
        AtoController.State clientPredictionState = new AtoController.State();
        double[][] samples = {
                {20.0, 15.0, 100.0, 1000},
                {17.0, 15.0, 100.0, 50},
                {15.05, 15.0, 100.0, 200},
                {14.8, 15.0, 100.0, 500},
                {14.0, 15.0, 100.0, 500}
        };

        for (double[] sample : samples) {
            int serverNotch = AtoController.selectNotch(serverState,
                    sample[0], sample[1], sample[2], 1.0, 1.0, false, (long) sample[3]);
            int predictedNotch = AtoController.selectNotch(clientPredictionState,
                    sample[0], sample[1], sample[2], 1.0, 1.0, false, (long) sample[3]);
            assertEquals(serverNotch, predictedNotch);
        }
    }

    @Test
    void usesMoreConservativeMtrAndPhysicalBrakeDeceleration() {
        assertEquals(0.4, AtoController.conservativeServiceDeceleration(0.9, 0.4), 1.0e-9);
        assertEquals(0.4, AtoController.conservativeServiceDeceleration(0.0, 0.4), 1.0e-9);
        assertEquals(0.9, AtoController.conservativeServiceDeceleration(0.9, 0.0), 1.0e-9);
        assertEquals(0.0, AtoController.conservativeServiceDeceleration(0.0, 0.0), 1.0e-9);
    }

    @Test
    void usesB5StationBrakeWhenDecelerationMetadataIsUnavailable() {
        AtoController.State state = new AtoController.State();
        int braking = AtoController.selectNotch(state, 10.0, -1.0, 20.0,
                1.0, 0.0, false, 100);
        assertEquals(-5, braking);
    }

    @Test
    void startsStationBrakingFromRemainingDistanceBeforeMtrStopSentinel() {
        AtoController.State state = new AtoController.State();

        int braking = AtoController.selectNotch(state, 20.0, 30.0, 280.0,
                1.0, 1.0, false, 100);
        assertEquals(-5, braking);

        int continued = AtoController.selectNotch(state, 19.0, 30.0, 270.0,
                1.0, 1.0, false, 100);
        assertEquals(-5, continued);
    }

    @Test
    void stationB5StopTakesPriorityOverLineSpeedB7Recovery() {
        AtoController.State state = new AtoController.State();
        int braking = AtoController.selectNotchWithB5Deceleration(
                state, 35.0, 30.0, 850.0, 1.0, 1.0, 5.0 / 7.0, false, 100);
        assertEquals(-5, braking);
    }

    @Test
    void b5EnvelopeAccountsForOneDiscreteControlCycle() {
        AtoController.State state = new AtoController.State();
        int beforeEnvelope = AtoController.selectNotchWithB5Deceleration(
                state, 20.0, 30.0, 285.0, 1.0, 1.0, 5.0 / 7.0, false, 100);
        assertTrue(beforeEnvelope > 0);

        int atEnvelope = AtoController.selectNotchWithB5Deceleration(
                state, 20.0, 30.0, 280.0, 1.0, 1.0, 5.0 / 7.0, false, 100);
        assertEquals(-5, atEnvelope);
    }

    @Test
    void keepsTractionWhenStationStoppingDistanceIsStillComfortable() {
        AtoController.State state = new AtoController.State();
        int notch = AtoController.selectNotch(state, 20.0, 30.0, 1_000.0,
                1.0, 1.0, false, 100);
        assertTrue(notch > 0);
    }

    @Test
    void stopBrakeRemainsEngagedWhenMtrTargetBrieflyReturnsToPositiveSpeed() {
        AtoController.State state = new AtoController.State();

        int first = AtoController.selectNotch(state, 15.0, -1.0, 100,
                1.0, 1.0, false, 100);
        assertEquals(-5, first);

        // MTR can briefly refresh the positive speed target while the previous
        // station stop envelope is still active. The stop-brake latch keeps the
        // same single B5 command through the arrival phase.
        int refreshed = AtoController.selectNotch(state, 14.5, 20.0, 80,
                1.0, 1.0, false, 100);
        int approach = AtoController.selectNotch(state, 12.0, 20.0, 60,
                1.0, 1.0, false, 100);

        assertEquals(-5, refreshed);
        assertEquals(-5, approach);
    }

    @Test
    void stopBrakeReleasesOnlyWhenVehicleIsEffectivelyStopped() {
        AtoController.State state = new AtoController.State();
        assertTrue(AtoController.selectNotch(state, 8.0, -1.0, 30,
                1.0, 1.0, false, 100) < 0);

        int stopped = AtoController.selectNotch(state, 0.01, -1.0, 0.0,
                1.0, 1.0, false, 100);
        assertEquals(0, stopped);
    }

    @Test
    void stationBrakeStartsAtTheB5StoppingEnvelope() {
        AtoController.State state = new AtoController.State();
        int beforeEnvelope = AtoController.selectNotch(state, 20.0, 30.0, 320.0,
                1.0, 1.0, false, 100);
        assertTrue(beforeEnvelope > 0);

        int atEnvelope = AtoController.selectNotch(state, 20.0, 30.0, 280.0,
                1.0, 1.0, false, 100);
        assertEquals(-5, atEnvelope);
    }

    @Test void normalOperationNeverUsesP6OrP7() {
        AtoController.State state = new AtoController.State();
        int notch = AtoController.selectNotch(state, 1.0, 10.0, 100,
                1.0, 1.0, false, 1000);
        assertTrue(notch <= 5);
    }
    @Test void stationStopUsesB5AndNeverEmergency() {
        AtoController.State state = new AtoController.State();
        int notch = AtoController.selectNotch(state, 30.0, 0.0, 10,
                1.0, 1.0, false, 1000);
        assertEquals(-5, notch);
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
                1.0, 1.0, false, 600);
        assertEquals(0, releasedAfterRecovery);
    }

    @Test void stationBrakeRemainsAtOneB5NotchUntilStopped() {
        AtoController.State state = new AtoController.State();
        int first = AtoController.selectNotch(state, 10.0, -1.0, 100,
                1.0, 1.0, false, 1000);
        assertEquals(-5, first);
        int continued = AtoController.selectNotch(state, 20.0, -1.0, 100,
                1.0, 1.0, false, 50);
        assertEquals(-5, continued);
    }

    @Test void stopEnvelopeStillUsesB5WhenLessThanFiveCentimetersRemain() {
        AtoController.State state = new AtoController.State();
        int notch = AtoController.selectNotch(state, 1.0, -1.0, 0.01,
                1.0, 1.0, false, 1000);
        assertEquals(-5, notch);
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
