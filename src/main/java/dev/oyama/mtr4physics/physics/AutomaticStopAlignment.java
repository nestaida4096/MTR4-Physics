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
     * If the custom force model reaches zero much earlier, retain a non-increasing
     * approach speed rather than entering simulateStopped outside the station/block target.
     * MTR's minimum approach-speed floor must never accelerate a train that is braking.
     */
    /**
     * Detect the first moving update on either logical side. The client receives
     * the already-started MTR speed in a vehicle snapshot, so it cannot detect this
     * transition from its local speed-at-method-entry alone.
     */
    static boolean shouldResetAtoState(boolean manual, boolean startedThisTick,
            boolean arrivedThisTick, boolean remainedStoppedThisTick) {
        return !manual && (startedThisTick || arrivedThisTick || remainedStoppedThisTick);
    }

    static boolean isStartingFromStop(double previousPhysicalSpeedMps, double speedAfterMtrMps) {
        return Double.isFinite(previousPhysicalSpeedMps) && previousPhysicalSpeedMps <= 0.02
                && Double.isFinite(speedAfterMtrMps) && speedAfterMtrMps > 0.02;
    }

    static double retainApproachSpeed(boolean manual, boolean preserveMtrMovementState,
            double targetSpeedMps, double candidateSpeedMps, double mtrSpeedMps,
            double speedAtStartMps, double stoppingDistanceM, double toleranceMeters) {
        if (manual || preserveMtrMovementState
                || !Double.isFinite(targetSpeedMps) || targetSpeedMps >= 0
                || !Double.isFinite(candidateSpeedMps)
                || candidateSpeedMps > STOPPED_SPEED_EPSILON_MPS
                || !Double.isFinite(mtrSpeedMps) || mtrSpeedMps <= 0
                || !Double.isFinite(speedAtStartMps) || speedAtStartMps < 0
                || !Double.isFinite(stoppingDistanceM)
                || !Double.isFinite(toleranceMeters) || toleranceMeters < 0
                || stoppingDistanceM <= toleranceMeters) {
            return candidateSpeedMps;
        }
        return Math.min(mtrSpeedMps, speedAtStartMps);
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
