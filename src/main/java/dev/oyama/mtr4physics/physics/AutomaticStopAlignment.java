package dev.oyama.mtr4physics.physics;

/**
 * Keeps automatic physics stops aligned with MTR's own station / block target.
 *
 * <p>When the physical braking model reaches zero before MTR's target speed
 * envelope does, position must not be integrated from the previous tick's
 * HEAD snapshot. Doing so can leave a train just before a PathData boundary,
 * where MTR does not recognize it as a normal station stop.</p>
 */
final class AutomaticStopAlignment {
    private static final double STOPPED_SPEED_EPSILON_MPS = 1.0E-4;
    private static final double POSITION_EPSILON = 1.0E-6;

    private AutomaticStopAlignment() {
    }

    static boolean shouldSnapToMtrStop(boolean manual, boolean preserveMtrMovementState,
            double targetSpeedMps, double candidateSpeedMps,
            double railProgressAtStart, double mtrStoppingPoint) {
        if (manual || preserveMtrMovementState
                || !Double.isFinite(targetSpeedMps) || targetSpeedMps >= 0
                || !Double.isFinite(candidateSpeedMps)
                || candidateSpeedMps > STOPPED_SPEED_EPSILON_MPS
                || !Double.isFinite(railProgressAtStart)
                || !Double.isFinite(mtrStoppingPoint)) {
            return false;
        }
        return mtrStoppingPoint > railProgressAtStart + POSITION_EPSILON;
    }
}
