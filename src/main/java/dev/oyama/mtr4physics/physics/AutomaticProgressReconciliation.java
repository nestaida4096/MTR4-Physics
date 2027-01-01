package dev.oyama.mtr4physics.physics;

/**
 * Reconciles the custom automatic-physics integration with the position
 * already advanced by MTR during the same simulation tick.
 *
 * <p>MTR runs first. The custom physics result may refine speed, but it must
 * not move an automatically operated vehicle back behind MTR's forward
 * position for the same tick. A decreasing MTR coordinate is treated as an
 * intentional route-repeat wrap and is not clamped.</p>
 */
final class AutomaticProgressReconciliation {
    private AutomaticProgressReconciliation() {
    }

    static double preserveMtrForwardProgress(boolean manual,
            double progressAtStart, double progressAfterMtr, double physicsProgress) {
        if (manual || !Double.isFinite(progressAtStart)
                || !Double.isFinite(progressAfterMtr)
                || !Double.isFinite(physicsProgress)) {
            return physicsProgress;
        }
        // A decreasing MTR coordinate is a loop wrap, not reverse movement.
        // Keep the wrapped coordinate emitted by MTR rather than the unwrapped
        // physics integral based on the pre-wrap distance.
        if (progressAfterMtr < progressAtStart) return progressAfterMtr;
        return Math.max(progressAfterMtr, physicsProgress);
    }
}
