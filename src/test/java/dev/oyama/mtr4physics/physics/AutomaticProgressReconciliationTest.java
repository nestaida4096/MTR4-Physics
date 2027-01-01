package dev.oyama.mtr4physics.physics;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class AutomaticProgressReconciliationTest {
    @Test
    void keepsMtrForwardPositionWhenPhysicsIntegrationWouldRewind() {
        assertEquals(105.0,
                AutomaticProgressReconciliation.preserveMtrForwardProgress(
                        false, 100.0, 105.0, 103.0, 200.0, false),
                1.0e-9);
    }

    @Test
    void keepsPhysicsProgressWhenItIsFurtherForwardButBeforeStopPoint() {
        assertEquals(106.0,
                AutomaticProgressReconciliation.preserveMtrForwardProgress(
                        false, 100.0, 105.0, 106.0, 200.0, false),
                1.0e-9);
    }

    @Test
    void neverAdvancesBeyondMtrStoppingPoint() {
        assertEquals(110.0,
                AutomaticProgressReconciliation.preserveMtrForwardProgress(
                        false, 100.0, 108.0, 115.0, 110.0, false),
                1.0e-9);
    }

    @Test
    void doesNotChangeManualProgress() {
        assertEquals(103.0,
                AutomaticProgressReconciliation.preserveMtrForwardProgress(
                        true, 100.0, 105.0, 103.0, 110.0, false),
                1.0e-9);
    }

    @Test
    void automaticStopClampNeverMovesProgressBackwards() {
        assertEquals(125.0,
                AutomaticProgressReconciliation.preserveAutomaticStopPosition(false, 125.0, 120.0),
                1.0e-9);
    }

    @Test
    void automaticStopClampStillUsesAheadTarget() {
        assertEquals(130.0,
                AutomaticProgressReconciliation.preserveAutomaticStopPosition(false, 125.0, 130.0),
                1.0e-9);
    }

    @Test
    void manualStopClampKeepsMtrBehaviour() {
        assertEquals(120.0,
                AutomaticProgressReconciliation.preserveAutomaticStopPosition(true, 125.0, 120.0),
                1.0e-9);
    }

    @Test
    void clientPredictionCannotOverwriteServerRailProgress() {
        assertEquals(105.0,
                VehicleProgressAuthority.resolveClientWrite(true, 105.0, 108.0),
                1.0e-9);
    }

    @Test
    void serverRailProgressContinuesToAcceptMovement() {
        assertEquals(108.0,
                VehicleProgressAuthority.resolveClientWrite(false, 105.0, 108.0),
                1.0e-9);
    }

    @Test
    void preservesCoordinateEmittedByMtrOnRouteRepeatWrap() {
        assertEquals(4.0,
                AutomaticProgressReconciliation.preserveMtrForwardProgress(
                        false, 998.0, 4.0, 1002.0, 1200.0, true),
                1.0e-9);
    }

    @Test
    void detectsActualRepeatWrapUsingMtrIncrement() {
        assertTrue(AutomaticProgressReconciliation.isRouteRepeatWrap(
                true, 999.999, 4.0, 0.0002, 10, 1000.0));
    }

    @Test
    void doesNotTreatStopPointClampAsRouteRepeatWrap() {
        assertFalse(AutomaticProgressReconciliation.isRouteRepeatWrap(
                true, 990.0, 985.0, 0.0002, 10, 1000.0));
    }

    @Test
    void doesNotDetectWrapWithoutRepeatConfigured() {
        assertFalse(AutomaticProgressReconciliation.isRouteRepeatWrap(
                false, 999.999, 4.0, 0.0002, 10, 1000.0));
    }
}
