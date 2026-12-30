package dev.oyama.mtr4physics.physics;

import java.util.List;

/**
 * First-pass traction model: constant tractive effort up to base speed,
 * followed by a constant-power region. The base speeds are provisional
 * generic defaults, not measured characteristics of a specific train.
 */
public final class TractionModel {
    private static final double KW_TO_W = 1_000;
    private static final double DC_BASE_SPEED_KMH = 22;
    private static final double AC_BASE_SPEED_KMH = 45;

    private TractionModel() {
    }

    public static double availableTractiveEffortNewtons(List<CarPhysicsConfig> cars, double speedMps) {
        if (cars == null || cars.isEmpty() || !Double.isFinite(speedMps) || speedMps < 0) {
            throw new IllegalArgumentException("Cars and a finite non-negative speed are required");
        }

        double totalForce = 0;
        for (CarPhysicsConfig car : cars) {
            if (!car.motorized()) {
                continue;
            }
            double baseSpeed = baseSpeedMps(car.motorType());
            double ratedPowerWatts = car.motorPowerKwPerMotor() * KW_TO_W * car.motorCount();
            totalForce += ratedPowerWatts / Math.max(baseSpeed, speedMps);
        }
        return totalForce;
    }

    public static double baseSpeedMps(MotorType motorType) {
        double kmh = switch (motorType) {
            case DC_SERIES -> DC_BASE_SPEED_KMH;
            case AC_VVVF -> AC_BASE_SPEED_KMH;
        };
        return kmh / 3.6;
    }
}
