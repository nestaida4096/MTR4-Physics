package dev.oyama.mtr4physics.physics;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

class BrakeTransitionModelTest {
    @Test
    void pneumaticPressureRisesMonotonicallyWhenRegenerationCutsOut() {
        BrakeTransitionModel.State state = new BrakeTransitionModel.State();
        var normal = BrakeTransitionModel.advance(state, 1, true, 0.4, 0.05);
        assertEquals(1.0, normal.totalBrakeFraction(), 1.0e-9);
        assertEquals(0.15, normal.pneumaticFraction(), 1.0e-9);

        var cutout = BrakeTransitionModel.advance(state, 1, false, 0.4, 0.05);
        assertTrue(cutout.transitioning());
        assertEquals(0.0, cutout.regenerativeFraction(), 1.0e-9);
        assertEquals(0.15, cutout.pneumaticFraction(), 1.0e-9);
        assertEquals(0.15, cutout.totalBrakeFraction(), 1.0e-9);
        assertTrue(cutout.totalBrakeFraction() < normal.totalBrakeFraction());

        var midway = BrakeTransitionModel.advance(state, 1, false, 0.4, 0.15);
        assertEquals(0.525, midway.pneumaticFraction(), 1.0e-9);
        assertEquals(midway.pneumaticFraction(), midway.totalBrakeFraction(), 1.0e-9);
        assertTrue(midway.totalBrakeFraction() > cutout.totalBrakeFraction());
        assertTrue(midway.transitioning());

        var recovered = BrakeTransitionModel.advance(state, 1, false, 0.4, 0.2);
        assertEquals(1.0, recovered.totalBrakeFraction(), 1.0e-9);
        assertFalse(recovered.transitioning());
    }

    @Test
    void regenerationAvailableRestoresBlendedBrakeWithoutImpulse() {
        BrakeTransitionModel.State state = new BrakeTransitionModel.State();
        BrakeTransitionModel.advance(state, 1, false, 0.4, 0.4);
        var restored = BrakeTransitionModel.advance(state, 1, true, 0.4, 0.05);
        assertEquals(1.0, restored.totalBrakeFraction(), 1.0e-9);
        assertEquals(0.85, restored.regenerativeFraction(), 1.0e-9);
        assertEquals(0.15, restored.pneumaticFraction(), 1.0e-9);
    }

    @Test
    void newServiceStartClearsPreviousRegenerativeCutoutTransition() {
        BrakeTransitionModel.State state = new BrakeTransitionModel.State();
        BrakeTransitionModel.advance(state, 1, true, 0.4, 0.05);

        state.reset();

        var restarted = BrakeTransitionModel.advance(state, 1, false, 0.4, 0.0);
        assertEquals(1.0, restarted.pneumaticFraction(), 1.0e-9);
        assertFalse(restarted.transitioning());
    }
}
