package dev.oyama.mtr4physics.physics;

/**
 * Server-authoritative reduced-order pneumatic model. Pressures are gauge kPa.
 * The compressor starts at 85% of nominal MR pressure and stops at 98%.
 */
public final class PneumaticPressureModel {
    public static final double NOMINAL_BP_KPA = 500.0;
    public static final double NOMINAL_MR_KPA = 850.0;
    public static final double COMPRESSOR_START_RATIO = 0.85;
    public static final double COMPRESSOR_STOP_RATIO = 0.98;
    private static final double BP_APPLY_RATE_KPA_PER_S = 180.0;
    private static final double BP_RELEASE_RATE_KPA_PER_S = 90.0;
    private static final double BC_RATE_KPA_PER_S = 260.0;
    private static final double MR_RECOVERY_RATE_KPA_PER_S = 12.0;

    public record State(double brakePipeKpa, double mainReservoirKpa,
                        double brakeCylinderKpa, boolean compressorRunning) {
        public State(double brakePipeKpa, double mainReservoirKpa, double brakeCylinderKpa) {
            this(brakePipeKpa, mainReservoirKpa, brakeCylinderKpa, false);
        }
        public State {
            if (!valid(brakePipeKpa) || !valid(mainReservoirKpa) || !valid(brakeCylinderKpa))
                throw new IllegalArgumentException("Invalid pneumatic pressure state");
        }
    }

    private PneumaticPressureModel() {}

    public static State initialState() {
        return new State(NOMINAL_BP_KPA, NOMINAL_MR_KPA, 0, false);
    }

    public static State advance(State previous, double brakeCommand, double maximumBrakeCylinderKpa,
                                double elapsedSeconds) {
        if (previous == null) previous = initialState();
        double dt = Double.isFinite(elapsedSeconds) ? Math.max(0, Math.min(1, elapsedSeconds)) : 0;
        double command = clamp(brakeCommand, 0, 1);
        double maximumBc = Double.isFinite(maximumBrakeCylinderKpa)
                ? Math.max(0, maximumBrakeCylinderKpa) : 0;

        double targetBp = NOMINAL_BP_KPA - 120.0 * command;
        double bpRate = targetBp < previous.brakePipeKpa()
                ? BP_APPLY_RATE_KPA_PER_S : BP_RELEASE_RATE_KPA_PER_S;
        double bp = approach(previous.brakePipeKpa(), targetBp, bpRate * dt);
        double targetBc = maximumBc * command;
        double bc = approach(previous.brakeCylinderKpa(), targetBc, BC_RATE_KPA_PER_S * dt);

        // MR supplies air used to build BC pressure and recharge the brake pipe.
        // The pressure deltas already describe this step, so do not multiply by dt again.
        double bcAirUse = Math.max(0, bc - previous.brakeCylinderKpa()) * 0.18;
        double bpAirUse = Math.max(0, bp - previous.brakePipeKpa()) * 0.10;
        double mr = Math.max(0, previous.mainReservoirKpa() - bcAirUse - bpAirUse);

        boolean compressorRunning = previous.compressorRunning();
        if (!compressorRunning && mr <= NOMINAL_MR_KPA * COMPRESSOR_START_RATIO) {
            compressorRunning = true;
        } else if (compressorRunning && mr >= NOMINAL_MR_KPA * COMPRESSOR_STOP_RATIO) {
            compressorRunning = false;
        }
        if (compressorRunning) {
            mr = Math.min(NOMINAL_MR_KPA, mr + MR_RECOVERY_RATE_KPA_PER_S * dt);
            if (mr >= NOMINAL_MR_KPA * COMPRESSOR_STOP_RATIO) compressorRunning = false;
        }
        return new State(bp, mr, bc, compressorRunning);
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
