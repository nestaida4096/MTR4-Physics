package dev.oyama.mtr4physics.sound;

import dev.oyama.mtr4physics.physics.LateralDynamics;

/**
 * Converts physical state changes into normalized sound-event intensities.
 * The client audio adapter can consume these values without allocating a new
 * sound instance every tick.
 */
public final class SoundEventModel {
    public record Input(
            double speedMps,
            double distanceSinceLastSampleM,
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
            if (!finiteNonNegative(speedMps, distanceSinceLastSampleM, brakeCylinderPressureKpa,
                    previousBrakeCylinderPressureKpa, mainReservoirPressureKpa,
                    previousMainReservoirPressureKpa)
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
            double flangeSqueal
    ) {}

    private SoundEventModel() {}

    public static Intensities evaluate(Input in) {
        double rail = pulse(in.distanceSinceLastSampleM(), 25.0) * clamp(in.speedMps() / 18.0);
        double compressor = clamp((in.mainReservoirPressureKpa()
                - in.previousMainReservoirPressureKpa()) / 30.0);
        double exhaust = clamp((in.previousBrakeCylinderPressureKpa()
                - in.brakeCylinderPressureKpa()) / 40.0);
        double suspension = clamp(Math.abs(in.lateralAccelerationMps2()) / 3.0);
        double stop = in.stopped() && in.wasMoving() ? clamp(in.speedMps() / 2.0) : 0;
        double flange = in.speedMps() > 2 && in.curveRadiusM() < 250
                ? clamp((250.0 - in.curveRadiusM()) / 180.0)
                    * clamp(Math.abs(in.lateralAccelerationMps2()) / 2.0)
                : 0;
        return new Intensities(rail, compressor, exhaust, suspension, stop, flange);
    }

    private static double pulse(double distance, double spacing) {
        double phase = distance % spacing;
        return phase < 1.5 ? 1 : 0;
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
