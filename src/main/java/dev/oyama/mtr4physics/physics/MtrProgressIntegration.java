package dev.oyama.mtr4physics.physics;

/**
 * Keeps the custom automatic speed integration consistent with MTR's
 * immediately-following railProgress += speed * elapsedMillis operation.
 */
final class MtrProgressIntegration {
    private MtrProgressIntegration() {
    }

    static double limitSpeedToStopPoint(double speedMps, double remainingDistanceM, long elapsedMillis) {
        if (!Double.isFinite(speedMps) || speedMps < 0
                || !Double.isFinite(remainingDistanceM) || elapsedMillis <= 0) {
            throw new IllegalArgumentException("Invalid MTR progress integration input");
        }
        if (remainingDistanceM <= 0) return 0;
        double maximumSpeedMps = remainingDistanceM * 1000.0 / elapsedMillis;
        return Math.min(speedMps, maximumSpeedMps);
    }

    static double nextProgress(double progress, double speedMps, long elapsedMillis,
                               double stoppingPoint) {
        if (!Double.isFinite(progress) || !Double.isFinite(speedMps) || speedMps < 0
                || elapsedMillis <= 0) {
            throw new IllegalArgumentException("Invalid MTR progress integration input");
        }
        double next = progress + speedMps / 1000.0 * elapsedMillis;
        return Double.isFinite(stoppingPoint) && next >= stoppingPoint ? stoppingPoint : next;
    }
}
