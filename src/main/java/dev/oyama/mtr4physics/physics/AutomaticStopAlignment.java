package dev.oyama.mtr4physics.physics;

/**
 * Preserves the position produced by MTR when automatic physics reaches a
 * stop. Station-boundary tolerance is handled separately by StationStopBoundary.
 */
final class AutomaticStopAlignment {
    private static final double STOPPED_SPEED_EPSILON_MPS = 1.0E-4;

    private AutomaticStopAlignment() {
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
