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

    /**
     * Calculates acceleration while preserving the Siding acceleration value
     * as an upper target. Resistance is a first-pass constant rolling term.
     */
    public static double accelerationMps2(List<CarPhysicsConfig> cars, double speedMps, double accelerationTargetMps2) {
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
        double netForce = Math.max(0, tractiveForce - rollingResistance);
        return Math.min(accelerationTargetMps2, netForce / mass);
    }

    /**
     * Computes the net longitudinal acceleration with traction and pneumatic
     * braking applied together. The Siding acceleration target remains an
     * upper bound; brake force takes precedence and may produce deceleration.
     */
    public static double accelerationWithBrakingMps2(
            List<CarPhysicsConfig> cars,
            double speedMps,
            double accelerationTargetMps2,
            BrakeModel.Calibration brakeCalibration
    ) {
        validateCars(cars);
        if (!Double.isFinite(speedMps) || speedMps < 0
                || !Double.isFinite(accelerationTargetMps2) || accelerationTargetMps2 < 0
                || brakeCalibration == null) {
            throw new IllegalArgumentException("Invalid speed, acceleration target, or brake calibration");
        }

        double mass = totalMassKg(cars);
        double tractionForce = TractionModel.availableTractiveEffortNewtons(cars, speedMps);
        double brakeDeceleration = BrakeModel.brakingDecelerationMps2(cars, brakeCalibration);
        double rollingResistance = mass * GRAVITY * DEFAULT_ROLLING_RESISTANCE_COEFFICIENT;
        double netAcceleration = (tractionForce - rollingResistance) / mass - brakeDeceleration;
        return Math.min(accelerationTargetMps2, netAcceleration);
    }

    private static void validateCars(List<CarPhysicsConfig> cars) {
        if (cars == null || cars.isEmpty() || cars.stream().anyMatch(car -> car == null)) {
            throw new IllegalArgumentException("At least one valid car configuration is required");
        }
    }
}
