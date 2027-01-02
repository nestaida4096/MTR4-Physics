package dev.oyama.mtr4physics.physics;

/**
 * Models the transient force gap when regenerative braking is cut out and
 * pneumatic braking takes over. The instantaneous loss of electrical brake
 * force followed by finite pneumatic build-up produces a short deceleration
 * dip (longitudinal jerk/impulse) rather than an unrealistically seamless swap.
 */
public final class BrakeTransitionModel {
    public record Output(double regenerativeFraction, double pneumaticFraction,
                         double totalBrakeFraction, boolean transitioning) {}

    public static final class State {
        private boolean initialized;
        private boolean previousRegenerationAvailable;
        private double pneumaticBuildElapsedSeconds;
        private double lastPneumaticFraction = 1.0;

        void reset() {
            initialized = false;
            previousRegenerationAvailable = false;
            pneumaticBuildElapsedSeconds = 0;
            lastPneumaticFraction = 1.0;
        }
    }

    private BrakeTransitionModel() {}

    /**
     * @param serviceBrakeFraction requested service-brake fraction [0,1]
     * @param regenerationAvailable whether the electrical brake is currently usable
     * @param pneumaticBuildSeconds time for pneumatic brake to reach full pressure
     * @param dtSeconds elapsed simulation time
     */
    public static Output advance(State state, double serviceBrakeFraction,
            boolean regenerationAvailable, double pneumaticBuildSeconds, double dtSeconds) {
        if (state == null || !unit(serviceBrakeFraction)
                || !Double.isFinite(pneumaticBuildSeconds) || pneumaticBuildSeconds <= 0
                || !Double.isFinite(dtSeconds) || dtSeconds < 0) {
            throw new IllegalArgumentException("Invalid brake transition input");
        }

        if (!state.initialized) {
            state.initialized = true;
            state.previousRegenerationAvailable = regenerationAvailable;
            state.pneumaticBuildElapsedSeconds = pneumaticBuildSeconds;
            state.lastPneumaticFraction = 1.0;
        }

        if (state.previousRegenerationAvailable && !regenerationAvailable) {
            // Electrical braking disappears immediately; air pressure cannot.
            // Start the pneumatic ramp at the pressure already being applied,
            // never below it, then continue toward full pressure.
            state.pneumaticBuildElapsedSeconds = Math.min(pneumaticBuildSeconds,
                    Math.max(state.lastPneumaticFraction * pneumaticBuildSeconds, dtSeconds));
        } else if (!state.previousRegenerationAvailable && regenerationAvailable) {
            state.pneumaticBuildElapsedSeconds = pneumaticBuildSeconds * 0.15;
        } else if (!regenerationAvailable) {
            state.pneumaticBuildElapsedSeconds = Math.min(pneumaticBuildSeconds,
                    state.pneumaticBuildElapsedSeconds + dtSeconds);
        }

        state.previousRegenerationAvailable = regenerationAvailable;
        double pneumatic;
        double regenerative;
        if (regenerationAvailable) {
            // Regeneration carries most of the service-brake demand. The air brake
            // remains lightly applied for blending and rises monotonically to full
            // pressure if electrical braking becomes unavailable.
            state.pneumaticBuildElapsedSeconds = pneumaticBuildSeconds * 0.15;
            pneumatic = 0.15;
            regenerative = 0.85;
        } else {
            pneumatic = Math.min(1.0, state.pneumaticBuildElapsedSeconds / pneumaticBuildSeconds);
            regenerative = 0;
        }
        state.lastPneumaticFraction = pneumatic;
        double total = Math.min(1.0, pneumatic + regenerative);
        return new Output(regenerative * serviceBrakeFraction,
                pneumatic * serviceBrakeFraction, total * serviceBrakeFraction,
                !regenerationAvailable && pneumatic < 1.0);
    }

    private static boolean unit(double value) {
        return Double.isFinite(value) && value >= 0 && value <= 1;
    }
}
