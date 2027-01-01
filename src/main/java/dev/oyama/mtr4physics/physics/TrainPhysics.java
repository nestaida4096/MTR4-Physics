package dev.oyama.mtr4physics.physics;

import java.util.List;

/** Aggregates per-car physical data into consist-level motion values. */
public final class TrainPhysics {
    private static final double GRAVITY = 9.80665;
    private static final double DEFAULT_ROLLING_RESISTANCE_COEFFICIENT = 0.0025;

    private TrainPhysics() {
    }

    public static double totalMassKg(List<CarPhysicsConfig> cars) {
        validateCars(cars);
        return cars.stream().mapToDouble(CarPhysicsConfig::massKg).sum();
    }

    public static double accelerationMps2(List<CarPhysicsConfig> cars, double speedMps,
                                          double accelerationTargetMps2) {
        validateCars(cars);
        if (!Double.isFinite(speedMps) || speedMps < 0
                || !Double.isFinite(accelerationTargetMps2) || accelerationTargetMps2 < 0) {
            throw new IllegalArgumentException("Speed and acceleration target must be finite and non-negative");
        }
        if (accelerationTargetMps2 == 0) {
            return 0;
        }
        double mass = totalMassKg(cars);
        double tractiveForce = TractionModel.availableTractiveEffortNewtons(cars, speedMps);
        double rollingResistance = mass * GRAVITY * DEFAULT_ROLLING_RESISTANCE_COEFFICIENT;
        return Math.min(accelerationTargetMps2,
                Math.max(0, tractiveForce - rollingResistance) / mass);
    }

    public static double accelerationWithBrakingMps2(List<CarPhysicsConfig> cars, double speedMps,
            double accelerationTargetMps2, BrakeModel.Calibration brakeCalibration) {
        return accelerationWithGradeAndNotches(cars, speedMps,
                accelerationTargetMps2 > 0 ? 1.0 : 0.0, 1.0, 0.0,
                accelerationTargetMps2, brakeCalibration);
    }

    /**
     * Net acceleration with notch-scaled traction/braking, rolling resistance and track grade.
     * Positive grade is uphill in the direction of travel.
     */
    public static double accelerationWithGradeAndNotches(List<CarPhysicsConfig> cars,
            double speedMps, double tractionScale, double brakeScale, double gradeRiseOverRun,
            double accelerationLimitMps2, BrakeModel.Calibration brakeCalibration) {
        validateCars(cars);
        if (!Double.isFinite(speedMps) || speedMps < 0
                || !unitInterval(tractionScale) || !unitInterval(brakeScale)
                || !Double.isFinite(gradeRiseOverRun)
                || !Double.isFinite(accelerationLimitMps2) || accelerationLimitMps2 < 0
                || brakeCalibration == null) {
            throw new IllegalArgumentException("Invalid longitudinal dynamics input");
        }

        double mass = totalMassKg(cars);
        double tractiveForce = TractionModel.availableTractiveEffortNewtons(cars, speedMps)
                * tractionScale;
        double tractionAcceleration = tractiveForce / mass;
        if (tractionScale > 0 && accelerationLimitMps2 > 0) {
            tractionAcceleration = Math.min(tractionAcceleration, accelerationLimitMps2);
        } else {
            tractionAcceleration = 0;
        }

        double requestedBrakeForce = cars.stream().mapToDouble(car ->
                car.brakeCylinderPressureKpa() * brakeScale * 1_000.0
                        * brakeCalibration.pistonAreaM2()
                        * brakeCalibration.cylindersPerCar()
                        * brakeCalibration.riggingRatio()
                        * brakeCalibration.frictionCoefficient()
        ).sum();
        double adhesionLimit = mass * GRAVITY * brakeCalibration.adhesionCoefficient();
        double brakeDeceleration = Math.min(requestedBrakeForce, adhesionLimit) / mass;
        double rollingDeceleration = GRAVITY * DEFAULT_ROLLING_RESISTANCE_COEFFICIENT;
        double aerodynamicDeceleration = AerodynamicResistanceModel.decelerationMps2(
                speedMps, mass, cars.size());
        double gradeAcceleration = GradeModel.accelerationAlongTrackMps2(gradeRiseOverRun);

        return tractionAcceleration - rollingDeceleration - aerodynamicDeceleration
                + gradeAcceleration - brakeDeceleration;
    }

    private static boolean unitInterval(double value) {
        return Double.isFinite(value) && value >= 0 && value <= 1.4;
    }

    private static void validateCars(List<CarPhysicsConfig> cars) {
        if (cars == null || cars.isEmpty() || cars.stream().anyMatch(car -> car == null)) {
            throw new IllegalArgumentException("At least one valid car configuration is required");
        }
    }
}
