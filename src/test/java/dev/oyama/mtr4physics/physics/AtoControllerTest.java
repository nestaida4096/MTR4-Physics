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
}
