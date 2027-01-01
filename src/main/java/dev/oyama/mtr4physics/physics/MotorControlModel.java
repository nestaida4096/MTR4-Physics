package dev.oyama.mtr4physics.physics;

import java.util.List;

/** Shared motor-family response curves used by longitudinal and electrical models. */
public final class MotorControlModel {
    private static final double DC_REGEN_CUTOUT_SPEED_MPS = 0.5;
    private static final double DC_REGEN_FULL_SPEED_MPS = 2.0;
    public static final double VVVF_MAX_JERK_MPS3 = 0.75;

    private MotorControlModel() {}

    /**
     * DC series-motor regeneration fades out in the low-speed region because
     * generated EMF can no longer sustain useful line-side current. AC inverter
     * control retains low-speed torque. Mixed consists are motor-count weighted.
     */
    public static double regenerativeCapability(List<CarPhysicsConfig> cars, double speedMps) {
        if (cars == null || cars.isEmpty() || !Double.isFinite(speedMps) || speedMps < 0) return 0;
        double total = 0;
        double available = 0;
        for (CarPhysicsConfig car : cars) {
            if (car == null || !car.motorized()) continue;
            double weight = car.motorCount();
            if (weight <= 0) continue;
            total += weight;
            double factor = car.motorType() == MotorType.DC_SERIES
                    ? clamp((speedMps - DC_REGEN_CUTOUT_SPEED_MPS)
                            / (DC_REGEN_FULL_SPEED_MPS - DC_REGEN_CUTOUT_SPEED_MPS))
                    : 1.0;
            available += weight * factor;
        }
        return total <= 0 ? 0 : clamp(available / total);
    }

    /** True when every powered car uses the VVVF inverter control family. */
    public static boolean isVvvfConsist(List<CarPhysicsConfig> cars) {
        if (cars == null) return false;
        boolean foundMotor = false;
        for (CarPhysicsConfig car : cars) {
            if (car == null || !car.motorized()) continue;
            foundMotor = true;
            if (car.motorType() != MotorType.AC_VVVF) return false;
        }
        return foundMotor;
    }

    /** Slew-limits acceleration to impose a smooth, physically bounded jerk. */
    public static double limitJerk(double previousAccelerationMps2,
            double requestedAccelerationMps2, double elapsedSeconds, double maximumJerkMps3) {
        if (!Double.isFinite(requestedAccelerationMps2)) return 0;
        if (!Double.isFinite(previousAccelerationMps2)
                || !Double.isFinite(elapsedSeconds) || elapsedSeconds <= 0
                || !Double.isFinite(maximumJerkMps3) || maximumJerkMps3 <= 0) {
            return requestedAccelerationMps2;
        }
        double maximumDelta = maximumJerkMps3 * Math.min(1.0, elapsedSeconds);
        return Math.max(previousAccelerationMps2 - maximumDelta,
                Math.min(previousAccelerationMps2 + maximumDelta, requestedAccelerationMps2));
    }

    private static double clamp(double value) {
        return Math.max(0, Math.min(1, value));
    }
}
