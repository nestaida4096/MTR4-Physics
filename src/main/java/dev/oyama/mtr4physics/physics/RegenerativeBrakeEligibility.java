package dev.oyama.mtr4physics.physics;

/** Separates line-side receptivity from actual motor regenerative-power production. */
final class RegenerativeBrakeEligibility {
    private static final double MIN_SPEED_MPS = 0.05;
    private static final double MIN_POWER_KW = 1.0E-6;
    private static final double MIN_CAPABILITY = 1.0E-6;

    private RegenerativeBrakeEligibility() {
    }

    static boolean isActive(int powerLevel, double speedMps, double regenerativePowerKw,
            boolean lineAcceptsRegeneration, double motorCapability) {
        return powerLevel < 0 && powerLevel > -8
                && Double.isFinite(speedMps) && speedMps > MIN_SPEED_MPS
                && Double.isFinite(regenerativePowerKw) && regenerativePowerKw > MIN_POWER_KW
                && lineAcceptsRegeneration
                && Double.isFinite(motorCapability) && motorCapability > MIN_CAPABILITY;
    }
}
