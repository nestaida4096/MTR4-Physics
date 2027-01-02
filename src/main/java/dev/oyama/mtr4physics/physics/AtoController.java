package dev.oyama.mtr4physics.physics;

/**
 * Discrete ATO controller for traction, line-speed regulation and station stops.
 * Station stopping uses one fixed B5 service-brake application; ordinary speed
 * regulation may still select intermediate brake notches.
 *
 * Positive values are P1..P7, zero is neutral, negative values are B1..B7.
 * Emergency braking (-8 in MTR 4.0.5) is deliberately never generated here.
 */
public final class AtoController {
    private static final double TRACTION_ENTER_ERROR_MPS = 0.45;
    private static final double TRACTION_EXIT_ERROR_MPS = 0.18;
    private static final double BRAKE_ENTER_ERROR_MPS = 0.25;
    private static final double BRAKE_RELEASE_ERROR_MPS = 0.12;
    private static final double SPEED_LIMIT_BRAKE_MARGIN_MPS = 0.10;
    private static final double SPEED_LIMIT_RELEASE_MARGIN_MPS = 0.15;
    private static final int STATION_STOP_BRAKE_NOTCH = -5;
    private static final double B5_SERVICE_DECELERATION_FRACTION = 5.0 / 7.0;
    private static final double MAX_FINITE_STOP_DISTANCE_M = 10_000_000.0;
    private static final long MIN_NOTCH_HOLD_MILLIS = 500;
    private static final long MIN_BRAKE_HOLD_MILLIS = 700;
    private static final long BRAKE_STEP_INTERVAL_MILLIS = 250;
    private static final long POST_BRAKE_NEUTRAL_MILLIS = 500;

    public static final class State {
        private int lastNotch;
        private long notchHoldMillis;
        private long brakeHoldMillis;
        private long postBrakeNeutralMillis;
        private boolean initialized;
        private boolean stopBrakeLatched;
        private boolean speedLimitBrakeLatched;

        public int lastNotch() {
            return lastNotch;
        }

        public long notchHoldMillis() {
            return notchHoldMillis;
        }

        /**
         * A stop separates two independent ATO movement phases. Do not carry a
         * braking notch or its release timer across station dwell / signal stops.
         */
        void resetForStop() {
            lastNotch = 0;
            notchHoldMillis = 0;
            brakeHoldMillis = 0;
            postBrakeNeutralMillis = 0;
            initialized = false;
            stopBrakeLatched = false;
            speedLimitBrakeLatched = false;
        }
    }

    private AtoController() {
    }

    /**
     * Use the more conservative of MTR's configured service deceleration and
     * the consist brake model's available pneumatic deceleration. If one source
     * is unavailable, retain the other rather than treating it as zero.
     */
    static double conservativeServiceDeceleration(double mtrDecelerationMps2,
            double physicalDecelerationMps2) {
        double mtr = finiteNonNegative(mtrDecelerationMps2) ? mtrDecelerationMps2 : 0;
        double physical = finiteNonNegative(physicalDecelerationMps2) ? physicalDecelerationMps2 : 0;
        if (mtr > 0 && physical > 0) return Math.min(mtr, physical);
        return Math.max(mtr, physical);
    }

    /**
     * Selects a notch from target-speed error and stopping-distance demand.
     * Brake application/escalation is immediate; release and reduction are
     * hysteretic and rate-limited so small per-tick changes cannot chatter B/N.
     */
    public static int selectNotch(State state, double speedMps, double targetSpeedMps,
                                  double stoppingDistanceM, double maximumAccelerationMps2,
                                  double maximumServiceDecelerationMps2, boolean delayed,
                                  long elapsedMillis) {
        return selectNotchWithB5Deceleration(state, speedMps, targetSpeedMps,
                stoppingDistanceM, maximumAccelerationMps2, maximumServiceDecelerationMps2,
                maximumServiceDecelerationMps2 * B5_SERVICE_DECELERATION_FRACTION,
                delayed, elapsedMillis);
    }

    /** Selects the same ATO notch using the current net B5 deceleration estimate. */
    public static int selectNotchWithB5Deceleration(State state, double speedMps,
            double targetSpeedMps, double stoppingDistanceM, double maximumAccelerationMps2,
            double maximumServiceDecelerationMps2, double b5DecelerationMps2,
            boolean delayed, long elapsedMillis) {
        if (state == null || !finiteNonNegative(speedMps)
                || !Double.isFinite(targetSpeedMps)
                || !Double.isFinite(stoppingDistanceM)
                || !finiteNonNegative(maximumAccelerationMps2)
                || !finiteNonNegative(maximumServiceDecelerationMps2)
                || !finiteNonNegative(b5DecelerationMps2)
                || elapsedMillis < 0) {
            throw new IllegalArgumentException("Invalid ATO controller input");
        }

        final double speedError = targetSpeedMps >= 0 ? targetSpeedMps - speedMps : Double.NaN;
        final int requested;

        // A speed-limit violation is handled with B7, not by rewriting the
        // vehicle's speed to the limit. Retain B7 until a small underspeed margin
        // is reached so floating-point noise cannot repeatedly release/reapply it.
        // A zero target means a full stop, not a zero-speed line limit.
        // Transfer from overspeed recovery to the station/stop brake latch.
        boolean speedLimitBrakeRequired = targetSpeedMps > 0.02
                && (speedMps > targetSpeedMps + SPEED_LIMIT_BRAKE_MARGIN_MPS
                || state.speedLimitBrakeLatched
                && speedMps > targetSpeedMps - SPEED_LIMIT_RELEASE_MARGIN_MPS);
        if (speedLimitBrakeRequired) {
            state.speedLimitBrakeLatched = true;
            state.stopBrakeLatched = false;
            requested = -7;
        } else {
            state.speedLimitBrakeLatched = false;

            // Start braking from the actual remaining distance, even before MTR
            // changes speedTarget to its negative stop sentinel. This prevents a
            // positive line-speed target from making ATO continue accelerating into
            // a station stop envelope.
            // Use the net B5 deceleration expected on this gradient, refined
            // from the preceding B5 application. The distance envelope includes a
            // bounded fraction of one simulation tick rather than a broad fixed
            // deceleration percentage.
            double requiredStoppingDistance = stoppingDistanceM < MAX_FINITE_STOP_DISTANCE_M
                    ? B5StoppingEnvelope.requiredStoppingDistanceMeters(
                            speedMps, b5DecelerationMps2, elapsedMillis)
                    : 0.0;
            boolean distanceRequiresStopBrake = speedMps > 0.02
                    && requiredStoppingDistance > 0
                    && stoppingDistanceM <= requiredStoppingDistance;

            // Once MTR requests a stop, or the stopping-distance envelope requires
            // one, keep the service brake engaged until the train is effectively
            // stopped. A momentary positive target refresh must not release it.
            if ((targetSpeedMps <= 0.02 || distanceRequiresStopBrake) && speedMps > 0.02) {
                state.stopBrakeLatched = true;
            }
            if (speedMps <= 0.02) {
                state.stopBrakeLatched = false;
            }

            if (state.stopBrakeLatched && speedMps > 0.02) {
                requested = STATION_STOP_BRAKE_NOTCH;
            } else if (targetSpeedMps <= 0.02 && speedMps <= 0.02) {
                requested = 0;
            } else if (speedError < -BRAKE_ENTER_ERROR_MPS
                    || state.lastNotch < 0 && speedError < BRAKE_RELEASE_ERROR_MPS) {
                double required = Math.max(0.12, Math.min(maximumServiceDecelerationMps2,
                        Math.max(0.0, -speedError) * 0.65));
                requested = -brakeNotch(required, maximumServiceDecelerationMps2);
            } else if (speedError > TRACTION_ENTER_ERROR_MPS) {
                int maximumNotch = delayed ? 7 : 5;
                double normalized = Math.min(1.0, speedError / (delayed ? 2.4 : 2.0));
                requested = Math.max(1, Math.min(maximumNotch,
                        (int) Math.ceil(normalized * maximumNotch)));
            } else if (speedError < TRACTION_EXIT_ERROR_MPS && state.lastNotch > 0
                    && state.notchHoldMillis < MIN_NOTCH_HOLD_MILLIS) {
                requested = state.lastNotch;
            } else {
                requested = 0;
            }
        }

        int selected = requested;
        if (state.stopBrakeLatched && speedMps > 0.02) {
            // Station stopping is a single B5 application. Do not staircase
            // through several notches or inherit a previous brake transition.
            selected = STATION_STOP_BRAKE_NOTCH;
            state.brakeHoldMillis = 0;
        } else if (state.lastNotch < 0) {
            state.brakeHoldMillis = Math.min(MIN_BRAKE_HOLD_MILLIS,
                    state.brakeHoldMillis + elapsedMillis);
            if (requested < 0) {
                // Stronger braking is never delayed. Weaker braking is released
                // one notch at a time to avoid abrupt B/N oscillation.
                if (requested < state.lastNotch) {
                    selected = requested;
                    state.brakeHoldMillis = 0;
                } else if (requested > state.lastNotch
                        && state.brakeHoldMillis >= BRAKE_STEP_INTERVAL_MILLIS) {
                    selected = Math.min(requested, state.lastNotch + 1);
                    state.brakeHoldMillis = 0;
                } else {
                    selected = state.lastNotch;
                }
            } else {
                boolean stopReached = targetSpeedMps <= 0.02 && speedMps <= 0.02;
                boolean speedRecovered = targetSpeedMps >= 0
                        && speedError >= BRAKE_RELEASE_ERROR_MPS;
                if (stopReached || speedRecovered
                        && state.brakeHoldMillis >= MIN_BRAKE_HOLD_MILLIS) {
                    selected = 0;
                    state.postBrakeNeutralMillis = POST_BRAKE_NEUTRAL_MILLIS;
                    state.brakeHoldMillis = 0;
                } else {
                    selected = state.lastNotch;
                }
            }
        } else if (requested < 0) {
            // Braking entry and escalation are immediate; only release is damped.
            selected = requested;
            state.brakeHoldMillis = 0;
        } else if (requested >= 0 && state.initialized
                && state.lastNotch >= 0 && requested != state.lastNotch
                && state.notchHoldMillis < MIN_NOTCH_HOLD_MILLIS) {
            selected = state.lastNotch;
        }

        if (selected == 0 && requested > 0 && state.postBrakeNeutralMillis > 0) {
            selected = 0;
            state.postBrakeNeutralMillis = Math.max(0,
                    state.postBrakeNeutralMillis - elapsedMillis);
        } else if (selected > 0) {
            state.postBrakeNeutralMillis = 0;
        }

        if (selected != state.lastNotch) {
            state.lastNotch = selected;
            state.initialized = true;
            state.notchHoldMillis = 0;
        } else {
            state.notchHoldMillis = Math.min(MIN_NOTCH_HOLD_MILLIS,
                    state.notchHoldMillis + elapsedMillis);
        }
        return selected;
    }

    private static int brakeNotch(double required, double maximum) {
        if (required <= 0.0) return 1;
        if (maximum <= 0.0) return 7;
        return Math.max(1, Math.min(7, (int) Math.ceil(required / maximum * 7.0)));
    }

    private static boolean finiteNonNegative(double value) {
        return Double.isFinite(value) && value >= 0.0;
    }
}
