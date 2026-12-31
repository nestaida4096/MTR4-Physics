package dev.oyama.mtr4physics.sound;

/** Converts physical state changes into normalized sound-event intensities. */
public final class SoundEventModel {
    public record Input(
            double speedMps,
            double previousSpeedMps,
            double distanceAlongTrackM,
            double brakeCylinderPressureKpa,
            double previousBrakeCylinderPressureKpa,
            double mainReservoirPressureKpa,
            double previousMainReservoirPressureKpa,
            double lateralAccelerationMps2,
            double curveRadiusM,
            boolean stopped,
            boolean wasMoving
    ) {
        public Input {
            if (!finiteNonNegative(speedMps, previousSpeedMps, distanceAlongTrackM,
                    brakeCylinderPressureKpa, previousBrakeCylinderPressureKpa,
                    mainReservoirPressureKpa, previousMainReservoirPressureKpa)
                    || !Double.isFinite(lateralAccelerationMps2)
                    || !Double.isFinite(curveRadiusM) || curveRadiusM <= 0) {
                throw new IllegalArgumentException("Invalid sound model input");
            }
        }
    }

    public record Intensities(
            double railJoint,
            double compressor,
            double brakeExhaust,
            double suspension,
            double stopImpact,
            double flangeSqueal,
            double brakeAir
    ) {
        public Intensities(double railJoint, double compressor, double brakeExhaust,
                double suspension, double stopImpact, double flangeSqueal) {
            this(railJoint, compressor, brakeExhaust, suspension, stopImpact, flangeSqueal, 0);
        }
    }

    private SoundEventModel() {}

    public static Intensities evaluate(Input in) {
        return evaluate(in, false, false);
    }

    /** Rail-joint audio is emitted only when a real MTR path-node boundary is crossed. */
    public static Intensities evaluate(Input in, boolean railNodeCrossed) {
        return evaluate(in, railNodeCrossed ? 1 : 0, false);
    }

    public static Intensities evaluate(Input in, boolean railNodeCrossed, boolean compressorRunning) {
        return evaluate(in, railNodeCrossed ? 1 : 0, compressorRunning);
    }

    /** Preserves the number of axle impacts detected during this physics tick. */
    public static Intensities evaluate(Input in, int railJointImpacts, boolean compressorRunning) {
        double rail = Math.max(0, Math.min(8, railJointImpacts));
        double release = clamp((in.previousBrakeCylinderPressureKpa()
                - in.brakeCylinderPressureKpa()) / 40.0);
        double compressor = compressorRunning ? 1.0 : 0.0;
        double exhaust = in.speedMps() >= 0.5 ? release : 0.0;
        double brakeAir = in.speedMps() < 0.5 ? release : 0.0;
        double suspension = clamp(Math.abs(in.lateralAccelerationMps2()) / 3.0);
        double stop = in.stopped() && in.wasMoving() ? clamp(in.previousSpeedMps() / 2.0) : 0;
        double flange = in.speedMps() > 2 && in.curveRadiusM() < 250
                ? clamp((250.0 - in.curveRadiusM()) / 180.0)
                    * clamp(Math.abs(in.lateralAccelerationMps2()) / 2.0)
                : 0;
        return new Intensities(rail, compressor, exhaust, suspension, stop, flange, brakeAir);
    }

    /** Linear rail-joint pitch: 0x at 0 km/h and 1x at 40 km/h, unbounded above. */
    public static double railJointPitch(double speedMps) {
        if (!Double.isFinite(speedMps) || speedMps <= 0) return 0;
        return speedMps * 3.6 / 40.0;
    }

    private static double clamp(double value) {
        return Math.max(0, Math.min(1, value));
    }

    private static boolean finiteNonNegative(double... values) {
        for (double value : values) {
            if (!Double.isFinite(value) || value < 0) return false;
        }
        return true;
    }
}
