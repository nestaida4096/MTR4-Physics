package dev.oyama.mtr4physics.physics;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

class B5StoppingEnvelopeTest {
    @Test
    void stoppingDistanceUsesCurrentB5DecelerationAndHalfTickLookAhead() {
        double distance = B5StoppingEnvelope.requiredStoppingDistanceMeters(20.0, 1.0, 100);
        assertEquals(201.05, distance, 1.0e-6);
    }

    @Test
    void lowerNetDecelerationMovesBrakePointEarlier() {
        double nominal = B5StoppingEnvelope.requiredStoppingDistanceMeters(20.0, 0.8, 100);
        double downhill = B5StoppingEnvelope.requiredStoppingDistanceMeters(20.0, 0.5, 100);
        assertTrue(downhill > nominal);
    }

    @Test
    void lookAheadIsBoundedForLongCatchUpTicks() {
        double shortTick = B5StoppingEnvelope.requiredStoppingDistanceMeters(20.0, 1.0, 100);
        double longTick = B5StoppingEnvelope.requiredStoppingDistanceMeters(20.0, 1.0, 10_000);
        assertEquals(207.05, longTick, 1.0e-6);
        assertTrue(longTick > shortTick);
    }

    @Test
    void downhillGradientReducesNetB5Deceleration() {
        double level = B5StoppingEnvelope.netB5Deceleration(1.0, 0.0, 0.02);
        double downhill = B5StoppingEnvelope.netB5Deceleration(1.0, 0.2, 0.02);
        double uphill = B5StoppingEnvelope.netB5Deceleration(1.0, -0.2, 0.02);
        assertTrue(downhill < level);
        assertTrue(uphill > level);
    }

    @Test
    void observedDownhillDecelerationReducesEstimateQuickly() {
        double updated = B5StoppingEnvelope.updateObservedDeceleration(0.7, 0.3, 0.7);
        assertTrue(updated < 0.7);
        assertEquals(0.48, updated, 1.0e-9);
    }
}
