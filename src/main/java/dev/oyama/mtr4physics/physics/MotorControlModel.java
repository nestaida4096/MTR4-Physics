package dev.oyama.mtr4physics.physics;

import java.util.List;

/** Shared motor-family response curves used by longitudinal and electrical models. */
public final class MotorControlModel {
    private static final double DC_REGEN_CUTOUT_SPEED_MPS = 0.5;
    private static final double DC_REGEN_FULL_SPEED_MPS = 2.0;
    public static final double VVVF_MAX_JERK_MPS3 = 0.75;
    public static final double GENERAL_MAX_JERK_MPS3 = 1.0;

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
                    ? Math.floor(clamp((speedMps - DC_REGEN_CUTOUT_SPEED_MPS)
                            / (DC_REGEN_FULL_SPEED_MPS - DC_REGEN_CUTOUT_SPEED_MPS))
                            * DC_FIELD_ADDED_EXCITATION_STAGES) / DC_FIELD_ADDED_EXCITATION_STAGES
                    : 1.0;
            available += weight * factor;
        }
        return total <= 0 ? 0 : clamp(available / total);
    }

    /*
     * Internal-only DC control characteristics. These values intentionally do not
     * appear in the vehicle GUI: they approximate an automatic resistor controller
     * (8 traction notches), field weakening (4 steps), and DC regeneration with
     * resistor (6 steps) plus field-added excitation (4 steps). The selected
     * step follows the driver's existing power command.
     */
    private static final int DC_RESISTOR_STAGES = 8;
    private static final int DC_FIELD_WEAKENING_STAGES = 4;
    private static final int DC_REGEN_STAGES = 6;
    private static final int DC_FIELD_ADDED_EXCITATION_STAGES = 4;
    private static final double DC_FIELD_WEAKENING_START_MPS = 18.0;
    private static final double DC_FIELD_WEAKENING_END_MPS = 36.0;

    /** Automatic circuit-stage response for one car; no additional UI setting. */
    public static double tractionFactor(CarPhysicsConfig car, double requested,
            double speedMps) {
        if (car == null || !car.motorized() || !Double.isFinite(requested)) return 0;
        double command = clamp(requested);
        if (car.motorType() != MotorType.DC_SERIES) return command;
        double resistorStage = Math.ceil(command * DC_RESISTOR_STAGES) / DC_RESISTOR_STAGES;
        double weakeningProgress = clamp((Math.max(0, speedMps) - DC_FIELD_WEAKENING_START_MPS)
                / (DC_FIELD_WEAKENING_END_MPS - DC_FIELD_WEAKENING_START_MPS));
        double weakeningStage = Math.floor(weakeningProgress * DC_FIELD_WEAKENING_STAGES)
                / DC_FIELD_WEAKENING_STAGES;
        // Field weakening increases attainable speed but reduces torque per ampere.
        return clamp(resistorStage * (1.0 - 0.18 * weakeningStage));
    }

    /** Automatic DC regenerative circuit steps, fading out as generated EMF falls. */
    public static double regenerativeFactor(CarPhysicsConfig car, double requested,
            double speedMps) {
        if (car == null || !car.motorized() || !Double.isFinite(requested)) return 0;
        double command = clamp(requested);
        if (car.motorType() != MotorType.DC_SERIES) return command;
        double lowSpeedCapability = clamp((Math.max(0, speedMps) - DC_REGEN_CUTOUT_SPEED_MPS)
                / (DC_REGEN_FULL_SPEED_MPS - DC_REGEN_CUTOUT_SPEED_MPS));
        double resistorStage = Math.floor(command * DC_REGEN_STAGES) / DC_REGEN_STAGES;
        double excitationStage = Math.floor(lowSpeedCapability
                * DC_FIELD_ADDED_EXCITATION_STAGES) / DC_FIELD_ADDED_EXCITATION_STAGES;
        return resistorStage * excitationStage;
    }

    /** Motor-count weighted automatic control response for a mixed consist. */
    public static double consistTractionFactor(List<CarPhysicsConfig> cars,
            double requested, double speedMps) {
        if (cars == null) return 0;
        double motors = 0;
        double output = 0;
        for (CarPhysicsConfig car : cars) {
            if (car == null || !car.motorized()) continue;
            double count = car.motorCount();
            motors += count;
            output += count * tractionFactor(car, requested, speedMps);
        }
        return motors <= 0 ? 0 : output / motors;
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
