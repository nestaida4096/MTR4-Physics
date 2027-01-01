package dev.oyama.mtr4physics.physics;

import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

class TrainPhysicsTest {
    private static CarPhysicsConfig motorCar(double massKg, MotorType type, double powerKw) {
        return new CarPhysicsConfig(true, type, massKg, powerKw, 4, 2, 300);
    }

    private static CarPhysicsConfig trailer(double massKg) {
        return new CarPhysicsConfig(false, MotorType.AC_VVVF, massKg, 0, 0, 2, 300);
    }

    @Test
    void motorCountIsPerBogieTimesBogieCount() {
        assertEquals(8, motorCar(40_000, MotorType.AC_VVVF, 150).motorCount());
        assertEquals(0, trailer(35_000).motorCount());
    }

    @Test
    void trailerAddsMassButNoTractionPower() {
        var poweredOnly = List.of(motorCar(40_000, MotorType.AC_VVVF, 150));
        var withTrailer = List.of(motorCar(40_000, MotorType.AC_VVVF, 150), trailer(35_000));

        assertEquals(40_000, TrainPhysics.totalMassKg(poweredOnly), 1e-9);
        assertEquals(75_000, TrainPhysics.totalMassKg(withTrailer), 1e-9);
        assertEquals(
                TractionModel.availableTractiveEffortNewtons(poweredOnly, 10),
                TractionModel.availableTractiveEffortNewtons(withTrailer, 10),
                1e-9
        );
        assertTrue(TrainPhysics.accelerationMps2(withTrailer, 10, 3.0)
                < TrainPhysics.accelerationMps2(poweredOnly, 10, 3.0));
    }

    @Test
    void accelerationNeverExceedsSidingTarget() {
        var cars = List.of(motorCar(40_000, MotorType.AC_VVVF, 150));
        assertTrue(TrainPhysics.accelerationMps2(cars, 1, 0.65) <= 0.65);
    }

    @Test
    void acAndDcUseDifferentBaseSpeeds() {
        assertTrue(TractionModel.baseSpeedMps(MotorType.AC_VVVF)
                > TractionModel.baseSpeedMps(MotorType.DC_SERIES));
    }

    @Test
    void brakingPressureIncreasesDecelerationUntilAdhesionLimit() {
        var low = List.of(new CarPhysicsConfig(false, MotorType.AC_VVVF, 40_000, 0, 0, 2, 100));
        var high = List.of(new CarPhysicsConfig(false, MotorType.AC_VVVF, 40_000, 0, 0, 2, 300));
        var calibration = BrakeModel.Calibration.provisionalDefault();

        assertTrue(BrakeModel.brakingDecelerationMps2(high, calibration)
                > BrakeModel.brakingDecelerationMps2(low, calibration));
    }

    @Test
    void brakingOverridesTractionAndCanProduceDeceleration() {
        var cars = List.of(new CarPhysicsConfig(true, MotorType.AC_VVVF,
                40_000, 30, 4, 2, 1_000));
        double net = TrainPhysics.accelerationWithBrakingMps2(
                cars, 10, 0.65, BrakeModel.Calibration.provisionalDefault());
        assertTrue(net < 0, "Applied brake pressure must override traction");
    }

    @Test
    void combinedAccelerationStillRespectsSidingTarget() {
        var cars = List.of(new CarPhysicsConfig(true, MotorType.AC_VVVF,
                40_000, 150, 4, 2, 0));
        double net = TrainPhysics.accelerationWithBrakingMps2(
                cars, 10, 0.4, BrakeModel.Calibration.provisionalDefault());
        assertTrue(net <= 0.4);
    }

    @Test
    void aerodynamicResistanceIncreasesWithSpeedAndIsZeroWhenStopped() {
        double stopped = AerodynamicResistanceModel.decelerationMps2(0, 400_000, 10);
        double at100 = AerodynamicResistanceModel.decelerationMps2(100.0 / 3.6, 400_000, 10);
        double at200 = AerodynamicResistanceModel.decelerationMps2(200.0 / 3.6, 400_000, 10);
        assertEquals(0, stopped, 1e-12);
        assertEquals(at100 * 4.0, at200, at100 * 1e-9);
    }

    @Test
    void coastingAccelerationIncludesAerodynamicResistance() {
        var cars = List.of(trailer(40_000));
        double atLowSpeed = TrainPhysics.accelerationWithGradeAndNotches(
                cars, 10, 0, 0, 0, 0, BrakeModel.Calibration.provisionalDefault());
        double atHighSpeed = TrainPhysics.accelerationWithGradeAndNotches(
                cars, 30, 0, 0, 0, 0, BrakeModel.Calibration.provisionalDefault());
        assertTrue(atHighSpeed < atLowSpeed);
    }

    @Test
    void downhillGradeAddsCoastingAcceleration() {
        var cars = List.of(trailer(40_000));
        double level = TrainPhysics.accelerationWithGradeAndNotches(
                cars, 10, 0, 0, 0, 0, BrakeModel.Calibration.provisionalDefault());
        double downhill = TrainPhysics.accelerationWithGradeAndNotches(
                cars, 10, 0, 0, -0.05, 0, BrakeModel.Calibration.provisionalDefault());
        assertTrue(downhill > level);
        assertTrue(downhill > 0);
    }

    @Test
    void uphillGradeReducesCoastingAcceleration() {
        var cars = List.of(trailer(40_000));
        double level = TrainPhysics.accelerationWithGradeAndNotches(
                cars, 10, 0, 0, 0, 0, BrakeModel.Calibration.provisionalDefault());
        double uphill = TrainPhysics.accelerationWithGradeAndNotches(
                cars, 10, 0, 0, 0.05, 0, BrakeModel.Calibration.provisionalDefault());
        assertTrue(uphill < level);
    }

    @Test
    void invalidPhysicalValuesAreRejected() {
        assertThrows(IllegalArgumentException.class,
                () -> new CarPhysicsConfig(true, MotorType.DC_SERIES, -1, 100, 4, 2, 300));
    }
}
