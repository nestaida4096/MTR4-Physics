package dev.oyama.mtr4physics.physics;

/**
 * Per-car lateral body-on-suspension model.
 *
 * This is a first-order body/suspension approximation, not a wheel/rail
 * contact or hunting-instability solver. Run it on authoritative vehicle
 * state and interpolate the result for rendering.
 */
public final class LateralDynamics {
    private static final double GRAVITY = 9.80665;
    private static final double MAX_INTERNAL_STEP_SECONDS = 0.01;
    private static final double LATERAL_RENDER_CUTOFF_SPEED_MPS = 2.0;
    private static final double MAX_LATERAL_RENDER_AMPLITUDE = 0.10;

    public record State(double displacementM, double velocityMps) {
        public State {
            if (!Double.isFinite(displacementM) || !Double.isFinite(velocityMps)) {
                throw new IllegalArgumentException("Lateral state must be finite");
            }
        }
    }

    private LateralDynamics() {
    }

    /**
     * Computes lateral acceleration from speed, curve radius and superelevation.
     * Positive cant angle compensates positive curve acceleration.
     */
    public static double curveAccelerationMps2(double speedMps, double radiusM, double cantAngleRadians) {
        if (!Double.isFinite(speedMps) || speedMps < 0
                || !Double.isFinite(radiusM) || radiusM <= 0
                || !Double.isFinite(cantAngleRadians)
                || Math.abs(cantAngleRadians) >= Math.PI / 2) {
            throw new IllegalArgumentException("Invalid curve parameters");
        }
        return speedMps * speedMps / radiusM - GRAVITY * Math.tan(cantAngleRadians);
    }

    /**
     * Advances the sprung body relative to its bogie using a spring-damper
     * equation: y'' = a_curve - (k/m)y - (c/m)y'.
     */
    public static State advance(
            State state,
            double carMassKg,
            double stiffnessNPerM,
            double dampingNsPerM,
            double curveAccelerationMps2,
            double elapsedSeconds
    ) {
        if (state == null || !positive(carMassKg) || !positive(stiffnessNPerM)
                || !positive(dampingNsPerM) || !Double.isFinite(curveAccelerationMps2)
                || !Double.isFinite(elapsedSeconds) || elapsedSeconds <= 0 || elapsedSeconds > 1) {
            throw new IllegalArgumentException("Invalid lateral dynamics input");
        }

        int steps = Math.max(1, (int) Math.ceil(elapsedSeconds / MAX_INTERNAL_STEP_SECONDS));
        double dt = elapsedSeconds / steps;
        double displacement = state.displacementM();
        double velocity = state.velocityMps();

        for (int i = 0; i < steps; i++) {
            double acceleration = curveAccelerationMps2
                    - stiffnessNPerM / carMassKg * displacement
                    - dampingNsPerM / carMassKg * velocity;
            velocity += acceleration * dt;
            displacement += velocity * dt;
        }

        return new State(displacement, velocity);
    }

    /** Returns a bounded visual sway amplitude; low-speed motion is suppressed. */
    public static double renderAmplitude(State state, double speedMps) {
        if (state == null || !Double.isFinite(speedMps) || speedMps < LATERAL_RENDER_CUTOFF_SPEED_MPS) {
            return 0;
        }
        double amplitude = Math.abs(state.displacementM()) * 2.0
                + Math.abs(state.velocityMps()) * 0.02;
        return Math.min(MAX_LATERAL_RENDER_AMPLITUDE, amplitude);
    }

    private static boolean positive(double value) {
        return Double.isFinite(value) && value > 0;
    }
}
