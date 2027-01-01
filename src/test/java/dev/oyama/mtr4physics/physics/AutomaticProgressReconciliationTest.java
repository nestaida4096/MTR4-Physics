package dev.oyama.mtr4physics.physics;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;

class AutomaticProgressReconciliationTest {
    @Test
    void keepsMtrForwardPositionWhenPhysicsIntegrationWouldRewind() {
        assertEquals(105.0,
                AutomaticProgressReconciliation.preserveMtrForwardProgress(
                        false, 100.0, 105.0, 103.0),
                1.0e-9);
    }

    @Test
    void keepsPhysicsProgressWhenItIsFurtherForward() {
        assertEquals(106.0,
                AutomaticProgressReconciliation.preserveMtrForwardProgress(
                        false, 100.0, 105.0, 106.0),
                1.0e-9);
    }

    @Test
    void doesNotChangeManualProgress() {
        assertEquals(103.0,
                AutomaticProgressReconciliation.preserveMtrForwardProgress(
                        true, 100.0, 105.0, 103.0),
                1.0e-9);
    }

    @Test
    void allowsIntentionalRouteRepeatWrap() {
        assertEquals(4.0,
                AutomaticProgressReconciliation.preserveMtrForwardProgress(
                        false, 998.0, 4.0, 4.0),
                1.0e-9);
    }

    @Test
    void leavesNonFinitePhysicsResultUntouched() {
        assertEquals(Double.NaN,
                AutomaticProgressReconciliation.preserveMtrForwardProgress(
                        false, 100.0, 105.0, Double.NaN));
    }
}
