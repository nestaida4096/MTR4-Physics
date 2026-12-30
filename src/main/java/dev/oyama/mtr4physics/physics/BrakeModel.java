package dev.oyama.mtr4physics.physics;

import java.util.List;

/**
 * Simplified brake-cylinder model. The calibration values are generic tuning
 * defaults and must be replaced/validated against the target rolling stock.
 * Main-reservoir and brake-pipe pressures are intentionally separate concerns.
 */
public final class BrakeModel {
    private static final double KPA_TO_PA = 1_000;
    private static final double GRAVITY = 9.80665;

    public record Calibration(
            int cylindersPerCar,
            double pistonAreaM2,
            double riggingRatio,
            double frictionCoefficient,
            double adhesionCoefficient
    ) {
        public Calibration {
            if (cylindersPerCar < 1 || !positive(pistonAreaM2) || !positive(riggingRatio)
                    || !positive(frictionCoefficient) || !positive(adhesionCoefficient)) {
                throw new IllegalArgumentException("Brake calibration values must be positive");
            }
        }

        private static boolean positive(double value) {
            return Double.isFinite(value) && value > 0;
        }

        /** Generic starting point only; not a specification for a real vehicle. */
        public static Calibration provisionalDefault() {
            return new Calibration(8, 0.012, 4.0, 0.30, 0.15);
        }
    }

    private BrakeModel() {
    }

    public static double brakingDecelerationMps2(List<CarPhysicsConfig> cars, Calibration calibration) {
        if (cars == null || cars.isEmpty() || calibration == null) {
            throw new IllegalArgumentException("Cars and brake calibration are required");
        }

        double totalMassKg = cars.stream().mapToDouble(CarPhysicsConfig::massKg).sum();
        double requestedBrakeForce = cars.stream().mapToDouble(car ->
                car.brakeCylinderPressureKpa() * KPA_TO_PA
                        * calibration.pistonAreaM2()
                        * calibration.cylindersPerCar()
                        * calibration.riggingRatio()
                        * calibration.frictionCoefficient()
        ).sum();

        double adhesionLimit = totalMassKg * GRAVITY * calibration.adhesionCoefficient();
        return Math.min(requestedBrakeForce, adhesionLimit) / totalMassKg;
    }
}
