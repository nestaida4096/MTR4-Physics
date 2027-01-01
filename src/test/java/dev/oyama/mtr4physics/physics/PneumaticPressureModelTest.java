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
        assertTrue(state.mainReservoirKpa() < PneumaticPressureModel.NOMINAL_MR_KPA);
        for (int i = 0; i < 30; i++)
            state = PneumaticPressureModel.advance(state, 0, 400, 0.1);
        assertTrue(state.brakePipeKpa() > 450);
        assertEquals(0, state.brakeCylinderKpa(), 1.0e-9);
    }

    @Test void compressorStartsAt85PercentAndStopsAt98Percent() {
        var state = new PneumaticPressureModel.State(500, 720, 0, false);
        state = PneumaticPressureModel.advance(state, 0, 400, 0.1);
        assertTrue(state.compressorRunning());
        assertEquals(721.2, state.mainReservoirKpa(), 1.0e-9);
        var full = new PneumaticPressureModel.State(500, 840, 0, true);
        full = PneumaticPressureModel.advance(full, 0, 400, 0.1);
        assertFalse(full.compressorRunning());
    }

    @Test void clampsInvalidTimeAndBrakeCommand() {
        var state = PneumaticPressureModel.advance(PneumaticPressureModel.initialState(),
                Double.NaN, 300, Double.NaN);
        assertEquals(PneumaticPressureModel.initialState(), state);
    }
}
