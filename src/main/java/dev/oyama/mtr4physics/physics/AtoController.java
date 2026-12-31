package dev.oyama.mtr4physics.physics;

/**
 * Discrete ATO controller that selects MTR power notches rather than switching
 * only between full power, neutral and one fixed service-brake notch.
 *
 * Positive values are P1..P7, zero is neutral, negative values are B1..B7.
 * Emergency braking (-8 in MTR 4.0.5) is deliberately never generated here.
 */
public final class AtoController {
    private static final double TRACTION_ENTER_ERROR_MPS = 0.45;
    private static final double TRACTION_EXIT_ERROR_MPS = 0.18;
    private static final double BRAKE_ENTER_ERROR_MPS = 0.25;
    private static final long MIN_NOTCH_HOLD_MILLIS = 350;

    public static final class State {
        private int lastNotch;
        private long notchHoldMillis;
        private boolean initialized;

        public int lastNotch() {
            return lastNotch;
        }

        public long notchHoldMillis() {
            return notchHoldMillis;
        }
    }

    private AtoController() {
    }

    /**
     * Selects a notch from target-speed error and stopping-distance demand.
     * P6/P7 are reserved for delayed operation. B6/B7 remain service brakes.
     */
    public static int selectNotch(State state, double speedMps, double targetSpeedMps,
                                  double stoppingDistanceM, double maximumAccelerationMps2,
                                  double maximumServiceDecelerationMps2, boolean delayed,
                                  long elapsedMillis) {
        if (state == null || !finiteNonNegative(speedMps)
                || !Double.isFinite(targetSpeedMps)
                || !Double.isFinite(stoppingDistanceM)
                || !finiteNonNegative(maximumAccelerationMps2)
                || !finiteNonNegative(maximumServiceDecelerationMps2)
                || elapsedMillis < 0) {
            throw new IllegalArgumentException("Invalid ATO controller input");
        }

        final int requested;
        if (targetSpeedMps < 0) {
            if (stoppingDistanceM <= 0.05 || speedMps <= 0.02) {
                requested = 0;
            } else {
                double required = speedMps * speedMps / (2.0 * stoppingDistanceM);
                requested = -brakeNotch(required, maximumServiceDecelerationMps2);
            }
        } else {
            double error = targetSpeedMps - speedMps;
            if (error < -BRAKE_ENTER_ERROR_MPS) {
                double required = Math.max(0.12, Math.min(maximumServiceDecelerationMps2,
                        (-error) * 0.65));
                requested = -brakeNotch(required, maximumServiceDecelerationMps2);
            } else if (error > TRACTION_ENTER_ERROR_MPS) {
                int maximumNotch = delayed ? 7 : 5;
                double normalized = Math.min(1.0, error / (delayed ? 2.4 : 2.0));
                requested = Math.max(1, Math.min(maximumNotch,
                        (int) Math.ceil(normalized * maximumNotch)));
            } else if (error < TRACTION_EXIT_ERROR_MPS && state.lastNotch > 0
                    && state.notchHoldMillis < MIN_NOTCH_HOLD_MILLIS) {
                requested = state.lastNotch;
            } else {
                requested = 0;
            }
        }

        // Safety braking takes effect immediately; notch dwell only damps P/N chatter.
        int selected = requested;
        if (state.initialized && requested >= 0 && state.lastNotch >= 0
                && requested != state.lastNotch && state.notchHoldMillis < MIN_NOTCH_HOLD_MILLIS) {
            selected = state.lastNotch;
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
        if (maximum <= 0.0 || required <= 0.0) {
            return 1;
        }
        return Math.max(1, Math.min(7, (int) Math.ceil(required / maximum * 7.0)));
    }

    private static boolean finiteNonNegative(double value) {
        return Double.isFinite(value) && value >= 0.0;
    }
}
