package dev.oyama.mtr4physics.physics;

import java.util.List;

/** Pure rules for discarding stale automatic stop reservations without rewinding a vehicle. */
final class AutomaticStopTargetReconciliation {
    private static final double POSITION_EPSILON_METERS = 1.0E-6;

    private AutomaticStopTargetReconciliation() {
    }

    static boolean isStaleReservation(boolean manual, double progress, double reservedStop) {
        return !manual
                && Double.isFinite(progress)
                && Double.isFinite(reservedStop)
                && reservedStop < progress - POSITION_EPSILON_METERS;
    }

    /**
     * A stop point that is not one of the native platform ends or the journey end
     * may have been supplied by another addon (for example, a platform stop marker).
     * Such a value must not be replaced by a raw PathData boundary.
     */
    static boolean isNativeStoppingTarget(double candidate, List<Double> nativePlatformStops,
            double journeyEnd) {
        if (!Double.isFinite(candidate)) return false;
        if (Double.isFinite(journeyEnd)
                && Math.abs(candidate - journeyEnd) <= POSITION_EPSILON_METERS) {
            return true;
        }
        if (nativePlatformStops == null) return false;
        for (Double stop : nativePlatformStops) {
            if (stop != null && Double.isFinite(stop)
                    && Math.abs(candidate - stop) <= POSITION_EPSILON_METERS) {
                return true;
            }
        }
        return false;
    }

    static double nextForwardStop(boolean manual, double progress, double computedStop,
            List<Double> futureStops, double journeyEnd) {
        if (manual || !Double.isFinite(progress) || !Double.isFinite(computedStop)
                || computedStop >= progress - POSITION_EPSILON_METERS) {
            return computedStop;
        }

        double nearestFutureStop = Double.POSITIVE_INFINITY;
        if (futureStops != null) {
            for (Double candidateValue : futureStops) {
                if (candidateValue == null || !Double.isFinite(candidateValue)) continue;
                double candidate = candidateValue;
                if (candidate > progress + POSITION_EPSILON_METERS) {
                    nearestFutureStop = Math.min(nearestFutureStop, candidate);
                }
            }
        }
        if (Double.isFinite(nearestFutureStop)) return nearestFutureStop;
        if (Double.isFinite(journeyEnd)
                && journeyEnd > progress + POSITION_EPSILON_METERS) {
            return journeyEnd;
        }

        // Do not invent a coordinate when no valid forward stopping point exists.
        return computedStop;
    }
}
