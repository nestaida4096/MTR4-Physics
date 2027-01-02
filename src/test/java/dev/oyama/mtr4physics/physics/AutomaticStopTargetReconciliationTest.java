package dev.oyama.mtr4physics.physics;

import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

class AutomaticStopTargetReconciliationTest {
    @Test
    void detectsOnlyAutomaticReservationsBehindCurrentPosition() {
        assertTrue(AutomaticStopTargetReconciliation.isStaleReservation(
                false, 120.0, 119.5));
        assertFalse(AutomaticStopTargetReconciliation.isStaleReservation(
                true, 120.0, 119.5));
        assertFalse(AutomaticStopTargetReconciliation.isStaleReservation(
                false, 120.0, 120.0));
        assertFalse(AutomaticStopTargetReconciliation.isStaleReservation(
                false, 120.0, Double.NaN));
    }

    @Test
    void recognizesOnlyNativePlatformEndsAndJourneyEndAsNativeTargets() {
        List<Double> nativeStops = List.of(120.0, 240.0);
        assertTrue(AutomaticStopTargetReconciliation.isNativeStoppingTarget(
                120.0, nativeStops, 400.0));
        assertTrue(AutomaticStopTargetReconciliation.isNativeStoppingTarget(
                400.0, nativeStops, 400.0));
        assertFalse(AutomaticStopTargetReconciliation.isNativeStoppingTarget(
                180.0, nativeStops, 400.0));
        assertFalse(AutomaticStopTargetReconciliation.isNativeStoppingTarget(
                Double.NaN, nativeStops, 400.0));
    }

    @Test
    void selectsNearestFuturePlatformWhenMtrReturnsPastStopPoint() {
        assertEquals(220.0,
                AutomaticStopTargetReconciliation.nextForwardStop(
                        false, 150.0, 120.0, List.of(80.0, 220.0, 340.0), 500.0),
                1.0E-9);
    }

    @Test
    void choosesNearestFutureBoundaryRegardlessOfInputOrder() {
        assertEquals(180.0,
                AutomaticStopTargetReconciliation.nextForwardStop(
                        false, 150.0, 120.0, List.of(240.0, 180.0, 90.0), 500.0),
                1.0E-9);
    }

    @Test
    void fallsBackToJourneyEndWhenNoFuturePlatformExists() {
        assertEquals(400.0,
                AutomaticStopTargetReconciliation.nextForwardStop(
                        false, 350.0, 300.0, List.of(100.0, 200.0), 400.0),
                1.0E-9);
    }

    @Test
    void doesNotChangeManualOrAlreadyForwardTargets() {
        assertEquals(120.0,
                AutomaticStopTargetReconciliation.nextForwardStop(
                        true, 150.0, 120.0, List.of(220.0), 400.0),
                1.0E-9);
        assertEquals(220.0,
                AutomaticStopTargetReconciliation.nextForwardStop(
                        false, 150.0, 220.0, List.of(260.0), 400.0),
                1.0E-9);
    }

    @Test
    void leavesInvalidTargetsAloneWhenNoForwardFallbackExists() {
        assertEquals(120.0,
                AutomaticStopTargetReconciliation.nextForwardStop(
                        false, 150.0, 120.0, List.of(80.0, 150.0), 140.0),
                1.0E-9);
    }
}
