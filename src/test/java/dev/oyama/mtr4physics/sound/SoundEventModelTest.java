package dev.oyama.mtr4physics.sound;

import org.junit.jupiter.api.Test;
import java.util.Map;
import static org.junit.jupiter.api.Assertions.*;

class SoundEventModelTest {
    private static SoundEventModel.Input input(boolean stopped, boolean wasMoving) {
        return new SoundEventModel.Input(
                stopped ? 0 : 12, 12, 25.5,
                100, 220, 500, 470,
                1.2, 120, stopped, wasMoving
        );
    }

    @Test void railJointRequiresActualNodeCrossing() {
        assertEquals(0, SoundEventModel.evaluate(input(false, true)).railJoint());
        assertEquals(1.0, SoundEventModel.evaluate(input(false, true), true).railJoint());
    }

    @Test void emitsOneImpactForEachAxleCrossingInTheSameTick() {
        var events = SoundEventModel.evaluate(input(false, true), 4, false);
        assertEquals(4.0, events.railJoint());
    }

    @Test void railJointPitchIsLinearAndNotClampedAtOne() {
        assertEquals(0.0, SoundEventModel.railJointPitch(0), 1.0e-9);
        assertEquals(1.0, SoundEventModel.railJointPitch(40.0 / 3.6), 1.0e-9);
        assertEquals(1.5, SoundEventModel.railJointPitch(60.0 / 3.6), 1.0e-9);
    }

    @Test void derivesPressureAndCurveRelatedEvents() {
        var events = SoundEventModel.evaluate(input(false, true), true, true);
        assertTrue(events.compressor() > 0);
        assertTrue(events.brakeExhaust() > 0);
        assertTrue(events.suspension() > 0);
        assertTrue(events.flangeSqueal() > 0);
    }

    @Test void brakeReleaseSelectsAirOrExhaustByVehicleSpeed() {
        var moving = SoundEventModel.evaluate(input(false, true));
        var stopped = SoundEventModel.evaluate(input(true, true));
        assertTrue(moving.brakeExhaust() > 0);
        assertEquals(0, moving.brakeAir());
        assertEquals(0, stopped.brakeExhaust());
        assertTrue(stopped.brakeAir() > 0);
    }

    @Test void stopImpactUsesSpeedBeforeStopping() {
        var events = SoundEventModel.evaluate(input(true, true));
        assertTrue(events.stopImpact() > 0);
        assertEquals(0, SoundEventModel.evaluate(input(true, false)).stopImpact());
    }

    @Test void soundCategoriesCanBeDisabledIndividually() {
        var config = new PhysicsSoundConfig(true, 0.8, 60,
                Map.of(SoundType.FLANGE_SQUEAL, false));
        assertTrue(config.isEnabled(SoundType.RAIL_JOINT));
        assertFalse(config.isEnabled(SoundType.FLANGE_SQUEAL));
        assertEquals(0, config.volume(SoundType.FLANGE_SQUEAL, 1));
    }

    @Test void masterDisableSuppressesEveryCategory() {
        var config = new PhysicsSoundConfig(false, 1, 48, Map.of());
        for (SoundType type : SoundType.values()) assertFalse(config.isEnabled(type));
    }

    @Test void rejectsInvalidVolume() {
        assertThrows(IllegalArgumentException.class,
                () -> new PhysicsSoundConfig(true, 1.1, 48, Map.of()));
    }
}
