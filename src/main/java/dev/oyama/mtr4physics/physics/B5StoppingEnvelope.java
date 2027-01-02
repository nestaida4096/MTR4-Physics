package dev.oyama.mtr4physics.physics;

/**
 * Distance envelope for a single fixed B5 station-brake application.
 * The envelope is computed from the consist's estimated net B5 deceleration,
 * with a bounded control-cycle look-ahead to account for discrete simulation.
 */
final class B5StoppingEnvelope {
    static final double POSITION_MARGIN_METERS = 0.05;
    private static final double MIN_LOOK_AHEAD_SECONDS = 0.05;
    private static final double MAX_LOOK_AHEAD_SECONDS = 0.35;

    private B5StoppingEnvelope() {
    }

    static double requiredStoppingDistanceMeters(double speedMps,
            double b5DecelerationMps2, long elapsedMillis) {
        if (!Double.isFinite(speedMps) || speedMps < 0 || elapsedMillis < 0
                || !Double.isFinite(b5DecelerationMps2) || b5DecelerationMps2 < 0) {
            throw new IllegalArgumentException("Invalid B5 stopping-envelope input");
        }
        if (speedMps <= 0.02) return 0;
        if (b5DecelerationMps2 <= 0.02) return Double.POSITIVE_INFINITY;

        // The next controller decision is sampled at a discrete simulation
        // boundary. Use half a tick, bounded so catch-up ticks cannot create an
        // unreasonably large look-ahead distance.
        double tickSeconds = elapsedMillis / 1000.0;
        double lookAheadSeconds = Math.max(MIN_LOOK_AHEAD_SECONDS,
                Math.min(MAX_LOOK_AHEAD_SECONDS, tickSeconds * 0.5));
        double brakingDistance = speedMps * speedMps / (2.0 * b5DecelerationMps2);
        return brakingDistance + speedMps * lookAheadSeconds + POSITION_MARGIN_METERS;
    }

    /**
     * Computes the conservative net deceleration expected from B5 on the current
     * gradient. Positive grade acceleration is downhill and therefore reduces
     * the available stopping deceleration.
     */
    static double netB5Deceleration(double maximumServiceDecelerationMps2,
            double gradeAccelerationMps2, double rollingDecelerationMps2) {
        if (!Double.isFinite(maximumServiceDecelerationMps2)
                || maximumServiceDecelerationMps2 < 0
                || !Double.isFinite(gradeAccelerationMps2)
                || !Double.isFinite(rollingDecelerationMps2)
                || rollingDecelerationMps2 < 0) {
            throw new IllegalArgumentException("Invalid B5 deceleration input");
        }
        double result = maximumServiceDecelerationMps2 * (5.0 / 7.0)
                + rollingDecelerationMps2 - gradeAccelerationMps2;
        return Math.max(0.02, result);
    }

    /**
     * Learns the net deceleration observed while B5 is held. Downward adaptation
     * is fast for downhill/low-adhesion conditions; upward adaptation is slower
     * so a brief favourable gradient cannot make the next stop brake too late.
     */
    static double updateObservedDeceleration(double previousEstimateMps2,
            double observedDecelerationMps2, double theoreticalLimitMps2) {
        if (!Double.isFinite(observedDecelerationMps2)
                || !Double.isFinite(theoreticalLimitMps2)
                || theoreticalLimitMps2 <= 0) {
            return finitePositive(previousEstimateMps2)
                    ? Math.min(previousEstimateMps2, Math.max(0.02, theoreticalLimitMps2)) : 0;
        }

        double observed = Math.max(0.02, Math.min(theoreticalLimitMps2, observedDecelerationMps2));
        if (!finitePositive(previousEstimateMps2)) return observed;

        double alpha = observed < previousEstimateMps2 ? 0.55 : 0.12;
        return Math.max(0.02, Math.min(theoreticalLimitMps2,
                previousEstimateMps2 + (observed - previousEstimateMps2) * alpha));
    }

    private static boolean finitePositive(double value) {
        return Double.isFinite(value) && value > 0;
    }
}
