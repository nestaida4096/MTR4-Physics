package dev.oyama.mtr4physics.physics;

import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

class PneumaticPressureModelTest {
    @Test void appliesAndReleasesServiceBrakePressures() {
        var state = PneumaticPressureModel.initialState();
        for (int i = 0; i < 20; i++)
            state = PneumaticPressureModel.advance(state, 1, 400, 0.1);
        assertTrue(state.brakePipeKpa() < 500);
        assertTrue(state.brakeCylinderKpa() > 0);
        for (int i = 0; i < 30; i++)
            state = PneumaticPressureModel.advance(state, 0, 400, 0.1);
        assertTrue(state.brakePipeKpa() > 450);
        assertEquals(0, state.brakeCylinderKpa(), 1.0e-9);
    }

    @Test void clampsInvalidTimeAndBrakeCommand() {
        var state = PneumaticPressureModel.advance(PneumaticPressureModel.initialState(),
                Double.NaN, 300, Double.NaN);
        assertEquals(PneumaticPressureModel.initialState(), state);
    }
}
