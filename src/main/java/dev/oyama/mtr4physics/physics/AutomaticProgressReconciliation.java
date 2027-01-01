package dev.oyama.mtr4physics.physics;

/**
 * Reconciles custom automatic physics with the position already advanced by
 * MTR during the same simulation tick. The custom result may refine speed,
 * but must neither rewind MTR's forward movement nor pass MTR's active stop.
 */
final class AutomaticProgressReconciliation {
    private AutomaticProgressReconciliation() {
    }

    static double preserveMtrForwardProgress(boolean manual,
            double progressAtStart, double progressAfterMtr, double physicsProgress,
            double mtrStoppingPoint, boolean routeRepeatWrapped) {
        if (manual || !Double.isFinite(progressAtStart)
                || !Double.isFinite(progressAfterMtr)
                || !Double.isFinite(physicsProgress)) {
            return physicsProgress;
        }

        // MTR intentionally changes to the repeat segment's lower coordinate.
        if (routeRepeatWrapped) return progressAfterMtr;

        double reconciled = Math.max(progressAfterMtr, physicsProgress);
        // Never let a faster physics integration step move beyond the stop MTR
        // has already selected (station, route end, or blocked-rail target).
        if (Double.isFinite(mtrStoppingPoint) && mtrStoppingPoint >= progressAtStart) {
            reconciled = Math.min(reconciled, mtrStoppingPoint);
        }
        return reconciled;
    }

    static boolean isRouteRepeatWrap(boolean repeatEnabled, double progressAtStart,
            double progressAfterMtr, double speedAfterMtrMPerMs, long elapsedMillis,
            double totalDistance) {
        if (!repeatEnabled || !Double.isFinite(progressAtStart)
                || !Double.isFinite(progressAfterMtr)
                || !Double.isFinite(speedAfterMtrMPerMs)
                || !Double.isFinite(totalDistance) || elapsedMillis <= 0) {
            return false;
        }
        return progressAfterMtr < progressAtStart
                && progressAtStart < totalDistance
                && progressAtStart + Math.max(0, speedAfterMtrMPerMs) * elapsedMillis
                        >= totalDistance;
    }
}
