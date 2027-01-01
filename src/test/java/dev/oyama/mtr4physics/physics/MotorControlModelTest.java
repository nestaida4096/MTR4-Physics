package dev.oyama.mtr4physics.physics;

import org.junit.jupiter.api.Test;
import java.util.List;
import static org.junit.jupiter.api.Assertions.*;

class MotorControlModelTest {
    private static CarPhysicsConfig car(MotorType type) {
        return new CarPhysicsConfig(true, type, 40_000, 150, 4, 2, 300);
    }

    @Test void dcRegenerationFadesOutAtLowSpeed() {
        var dc = List.of(car(MotorType.DC_SERIES));
        assertEquals(0, MotorControlModel.regenerativeCapability(dc, 0), 1e-9);
        assertEquals(0, MotorControlModel.regenerativeCapability(dc, 0.5), 1e-9);
        assertEquals(0.5, MotorControlModel.regenerativeCapability(dc, 1.25), 1e-9);
        assertEquals(1, MotorControlModel.regenerativeCapability(dc, 2.0), 1e-9);
    }

    @Test void vvVfRetainsLowSpeedRegeneration() {
        assertEquals(1, MotorControlModel.regenerativeCapability(
                List.of(car(MotorType.AC_VVVF)), 0), 1e-9);
    }

    @Test void mixedConsistWeightsDcFadeByMotorCount() {
        assertEquals(0.5, MotorControlModel.regenerativeCapability(
                List.of(car(MotorType.DC_SERIES), car(MotorType.AC_VVVF)), 0), 1e-9);
    }

    @Test void dcTractionUsesAutomaticResistorStagesWithoutUiSettings() {
        var dc = car(MotorType.DC_SERIES);
        assertEquals(0.25, MotorControlModel.tractionFactor(dc, 0.25, 0), 1e-9);
        assertEquals(0.5, MotorControlModel.tractionFactor(dc, 0.5, 0), 1e-9);
        assertEquals(1.0, MotorControlModel.tractionFactor(dc, 1.0, 0), 1e-9);
    }

    @Test void dcFieldWeakeningAutomaticallyReducesTorqueAtHighSpeed() {
        var dc = car(MotorType.DC_SERIES);
        assertEquals(1.0, MotorControlModel.tractionFactor(dc, 1.0, 18.0), 1e-9);
        assertEquals(0.91, MotorControlModel.tractionFactor(dc, 1.0, 27.0), 1e-9);
        assertEquals(0.82, MotorControlModel.tractionFactor(dc, 1.0, 36.0), 1e-9);
    }

    @Test void dcRegenerationUsesAutomaticCircuitStages() {
        var dc = car(MotorType.DC_SERIES);
        assertEquals(0.25, MotorControlModel.regenerativeFactor(dc, 0.5, 1.25), 1e-9);
        assertEquals(0.5, MotorControlModel.regenerativeFactor(dc, 1.0, 1.25), 1e-9);
    }

    @Test void vvVfAccelerationChangesAreJerkLimited() {
        assertEquals(0.075, MotorControlModel.limitJerk(0, 2, 0.1, 0.75), 1e-9);
        assertEquals(-0.075, MotorControlModel.limitJerk(0, -2, 0.1, 0.75), 1e-9);
    }

    @Test void manualDcNotchChangesAreAlsoJerkLimited() {
        assertEquals(0.1, MotorControlModel.limitJerk(
                0, 3.0, 0.1, MotorControlModel.GENERAL_MAX_JERK_MPS3), 1e-9);
        assertEquals(-0.1, MotorControlModel.limitJerk(
                0, -3.0, 0.1, MotorControlModel.GENERAL_MAX_JERK_MPS3), 1e-9);
    }
}
