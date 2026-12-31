package dev.oyama.mtr4physics.physics;

/**
 * Server-authoritative reduced-order pneumatic model for the vehicle telemetry.
 * Pressures are gauge kPa. The model is intentionally independent of client audio.
 */
public final class PneumaticPressureModel {
    private static final double NOMINAL_BP_KPA = 500.0;
    private static final double NOMINAL_MR_KPA = 850.0;
    private static final double BP_APPLY_RATE_KPA_PER_S = 180.0;
    private static final double BP_RELEASE_RATE_KPA_PER_S = 90.0;
    private static final double BC_RATE_KPA_PER_S = 260.0;
    private static final double MR_RECOVERY_RATE_KPA_PER_S = 18.0;

    public record State(double brakePipeKpa, double mainReservoirKpa, double brakeCylinderKpa) {
        public State {
            if (!valid(brakePipeKpa) || !valid(mainReservoirKpa) || !valid(brakeCylinderKpa))
                throw new IllegalArgumentException("Invalid pneumatic pressure state");
        }
    }

    private PneumaticPressureModel() {}

    public static State initialState() {
        return new State(NOMINAL_BP_KPA, NOMINAL_MR_KPA, 0);
    }

    public static State advance(State previous, double brakeCommand, double maximumBrakeCylinderKpa,
                                double elapsedSeconds) {
        if (previous == null) previous = initialState();
        double dt = Double.isFinite(elapsedSeconds) ? Math.max(0, Math.min(1, elapsedSeconds)) : 0;
        double command = clamp(brakeCommand, 0, 1);
        double maximumBc = Double.isFinite(maximumBrakeCylinderKpa)
                ? Math.max(0, maximumBrakeCylinderKpa) : 0;

        // A service application reduces BP; release restores it toward nominal.
        double targetBp = NOMINAL_BP_KPA - 120.0 * command;
        double bpRate = targetBp < previous.brakePipeKpa()
                ? BP_APPLY_RATE_KPA_PER_S : BP_RELEASE_RATE_KPA_PER_S;
        double bp = approach(previous.brakePipeKpa(), targetBp, bpRate * dt);

        double targetBc = maximumBc * command;
        double bc = approach(previous.brakeCylinderKpa(), targetBc, BC_RATE_KPA_PER_S * dt);

        // MR supplies air during application and is replenished by the compressor.
        double airUse = Math.max(0, bc - previous.brakeCylinderKpa()) * 0.08;
        double mr = Math.max(600.0, previous.mainReservoirKpa() - airUse * dt);
        mr = Math.min(NOMINAL_MR_KPA, mr + MR_RECOVERY_RATE_KPA_PER_S * dt);
        return new State(bp, mr, bc);
    }

    private static double approach(double value, double target, double maximumDelta) {
        return value < target ? Math.min(target, value + maximumDelta)
                : Math.max(target, value - maximumDelta);
    }

    private static double clamp(double value, double min, double max) {
        return Double.isFinite(value) ? Math.max(min, Math.min(max, value)) : min;
    }

    private static boolean valid(double value) {
        return Double.isFinite(value) && value >= 0;
    }
}
