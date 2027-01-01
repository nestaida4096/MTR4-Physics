package dev.oyama.mtr4physics.physics;

/**
 * Coordinates the physical stopping threshold with MTR's moving/stopped
 * simulation transition.
 */
final class AutomaticStopAlignment {
    private static final double STOPPED_SPEED_EPSILON_MPS = 1.0E-4;

    private AutomaticStopAlignment() {
    }

    /**
     * MTR keeps a small approach speed until its stopping coordinate is reached.
     * If the custom force model reaches zero much earlier, retain MTR's approach
     * speed rather than entering simulateStopped outside the station/block target.
     */
    static double retainApproachSpeed(boolean manual, boolean preserveMtrMovementState,
            double targetSpeedMps, double candidateSpeedMps, double mtrSpeedMps,
            double stoppingDistanceM, double toleranceMeters) {
        if (manual || preserveMtrMovementState
                || !Double.isFinite(targetSpeedMps) || targetSpeedMps >= 0
                || !Double.isFinite(candidateSpeedMps)
                || candidateSpeedMps > STOPPED_SPEED_EPSILON_MPS
                || !Double.isFinite(mtrSpeedMps) || mtrSpeedMps <= 0
                || !Double.isFinite(stoppingDistanceM)
                || !Double.isFinite(toleranceMeters) || toleranceMeters < 0
                || stoppingDistanceM <= toleranceMeters) {
            return candidateSpeedMps;
        }
        return mtrSpeedMps;
    }

    static boolean shouldPreservePostMtrPosition(boolean manual,
            boolean preserveMtrMovementState, double targetSpeedMps,
            double candidateSpeedMps) {
        if (manual || preserveMtrMovementState
                || !Double.isFinite(targetSpeedMps) || targetSpeedMps >= 0
                || !Double.isFinite(candidateSpeedMps)) {
            return false;
        }
        return candidateSpeedMps <= STOPPED_SPEED_EPSILON_MPS;
    }
}
