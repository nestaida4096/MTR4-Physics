package dev.oyama.mtr4physics.physics;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

class LateralDynamicsTest {
    @Test
    void curveAccelerationIncreasesWithSpeedAndDecreasesWithCant() {
        double slow = LateralDynamics.curveAccelerationMps2(10, 200, 0);
        double fast = LateralDynamics.curveAccelerationMps2(20, 200, 0);
        double canted = LateralDynamics.curveAccelerationMps2(20, 200, 0.05);

        assertTrue(fast > slow);
        assertTrue(canted < fast);
    }

    @Test
    void suspensionRespondsToCurveAcceleration() {
        var initial = new LateralDynamics.State(0, 0);
        var next = LateralDynamics.advance(initial, 40_000, 1_200_000, 80_000, 0.8, 0.05);

        assertTrue(next.displacementM() > 0);
        assertTrue(next.velocityMps() > 0);
    }

    @Test
    void visualSwayIsSuppressedNearStopAndBoundedAtSpeed() {
        var displaced = new LateralDynamics.State(0.5, 2.0);
        assertEquals(0, LateralDynamics.renderAmplitude(displaced, 1.9));
        assertEquals(0.10, LateralDynamics.renderAmplitude(displaced, 10.0), 1.0E-9);
        assertEquals(0, LateralDynamics.renderAmplitude(new LateralDynamics.State(0, 0), 10.0));
    }

    @Test
    void invalidCurveRadiusIsRejected() {
        assertThrows(IllegalArgumentException.class,
                () -> LateralDynamics.curveAccelerationMps2(15, 0, 0));
    }
}
