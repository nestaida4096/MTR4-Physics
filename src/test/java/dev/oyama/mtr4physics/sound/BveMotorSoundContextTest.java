package dev.oyama.mtr4physics.sound;

import dev.oyama.mtr4physics.physics.CarPhysicsConfig;
import dev.oyama.mtr4physics.physics.MotorType;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;

class BveMotorSoundContextTest {

    private static CarPhysicsConfig poweredCar() {
        return new CarPhysicsConfig(true, MotorType.AC_VVVF, 35_000,
                200, 2, 2, 300);
    }

    @Test
    void normalizesTractionCurrentToPositiveBveOutput() {
        CarPhysicsConfig car = poweredCar();
        double ratedCurrent = car.motorPowerKwPerMotor() * car.motorCount() * 1_000 / 1_500.0;
        assertEquals(0.5, BveMotorSoundContext.normalizeCurrent(
                ratedCurrent * 0.5, 1_500, car), 1.0E-9);
    }

    @Test
    void normalizesRegenerativeCurrentToNegativeBveOutput() {
        CarPhysicsConfig car = poweredCar();
        double ratedCurrent = car.motorPowerKwPerMotor() * car.motorCount() * 1_000 / 1_500.0;
        assertEquals(-0.65, BveMotorSoundContext.normalizeCurrent(
                ratedCurrent * -0.65, 1_500, car), 1.0E-9);
    }

    @Test
    void clampsOutputAndSilencesInvalidOrUnpoweredStates() {
        CarPhysicsConfig car = poweredCar();
        assertEquals(1, BveMotorSoundContext.normalizeCurrent(10_000, 1_500, car), 1.0E-9);
        assertEquals(-1, BveMotorSoundContext.normalizeCurrent(-10_000, 1_500, car), 1.0E-9);
        assertEquals(0, BveMotorSoundContext.normalizeCurrent(100, 0, car), 1.0E-9);
        assertEquals(0, BveMotorSoundContext.normalizeCurrent(Double.NaN, 1_500, car), 1.0E-9);
        CarPhysicsConfig trailer = new CarPhysicsConfig(false, MotorType.AC_VVVF,
                35_000, 0, 0, 2, 300);
        assertEquals(0, BveMotorSoundContext.normalizeCurrent(100, 1_500, trailer), 1.0E-9);
    }
}
