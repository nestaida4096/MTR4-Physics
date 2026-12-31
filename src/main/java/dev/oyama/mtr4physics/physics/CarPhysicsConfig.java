package dev.oyama.mtr4physics.physics;

import java.util.Objects;

/**
 * Physical configuration for one vehicle in a siding formation.
 *
 * @param motorized whether this car contributes powered traction
 * @param motorType motor family; ignored when motorized is false
 * @param massKg empty/reference car mass in kilograms
 * @param motorPowerKwPerMotor rated mechanical output per motor in kW
 * @param motorsPerBogie number of traction motors on each powered bogie
 * @param bogieCount number of bogies on this car
 * @param brakeCylinderPressureKpa commanded brake-cylinder pressure in kPa
 */
public record CarPhysicsConfig(
        boolean motorized,
        MotorType motorType,
        double massKg,
        double motorPowerKwPerMotor,
        int motorsPerBogie,
        int bogieCount,
        double brakeCylinderPressureKpa,
        CarAcousticConfig acoustics,
        boolean compressorInstalled
) {
    /** Backwards-compatible constructor for existing UI and older world settings. */
    public CarPhysicsConfig(boolean motorized, MotorType motorType, double massKg,
            double motorPowerKwPerMotor, int motorsPerBogie, int bogieCount,
            double brakeCylinderPressureKpa) {
        this(motorized, motorType, massKg, motorPowerKwPerMotor, motorsPerBogie,
                bogieCount, brakeCylinderPressureKpa, CarAcousticConfig.defaults(), false);
    }
    public CarPhysicsConfig(boolean motorized, MotorType motorType, double massKg,
            double motorPowerKwPerMotor, int motorsPerBogie, int bogieCount,
            double brakeCylinderPressureKpa, CarAcousticConfig acoustics) {
        this(motorized, motorType, massKg, motorPowerKwPerMotor, motorsPerBogie,
                bogieCount, brakeCylinderPressureKpa, acoustics, false);
    }
    public CarPhysicsConfig {
        Objects.requireNonNull(motorType, "motorType");
        acoustics = acoustics == null ? CarAcousticConfig.defaults() : acoustics;
        requireFinitePositive(massKg, "massKg");
        requireFiniteNonNegative(motorPowerKwPerMotor, "motorPowerKwPerMotor");
        requireFiniteNonNegative(brakeCylinderPressureKpa, "brakeCylinderPressureKpa");
        if (motorsPerBogie < 0 || bogieCount < 1) {
            throw new IllegalArgumentException("Motor and bogie counts are out of range");
        }
        if (motorized && (motorsPerBogie == 0 || motorPowerKwPerMotor == 0)) {
            throw new IllegalArgumentException("A motorized car needs motors and rated motor output");
        }
    }

    public int motorCount() {
        return motorized ? Math.multiplyExact(motorsPerBogie, bogieCount) : 0;
    }

    private static void requireFinitePositive(double value, String name) {
        if (!Double.isFinite(value) || value <= 0) {
            throw new IllegalArgumentException(name + " must be finite and greater than zero");
        }
    }

    private static void requireFiniteNonNegative(double value, String name) {
        if (!Double.isFinite(value) || value < 0) {
            throw new IllegalArgumentException(name + " must be finite and non-negative");
        }
    }
}
