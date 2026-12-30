package dev.oyama.mtr4physics.sound;

import java.nio.ByteBuffer;
import java.nio.ByteOrder;

/**
 * Reduced-order, physically parameterized sound synthesis.
 *
 * The source models follow the mechanisms described by TWINS-style wheel/rail
 * interaction, transient joint-impact models, friction-induced wheel modes and
 * pneumatic/structural vibration models. They are engineering approximations,
 * not a full finite-element or measured-roughness TWINS implementation.
 */
public final class PhysicalPcmSynthesizer {
    public record State(
            double speedMps, double wheelRadiusM, double jointSpacingM,
            double brakePressurePa, double brakePressureRatePaS,
            double compressorPressurePa, double compressorFlowM3s,
            double lateralDisplacementM, double lateralVelocityMps,
            double lateralAccelerationMps2, double curveRadiusM,
            double normalForceN, double friction, double branchFactor) {
        public State {
            double[] values = {speedMps, wheelRadiusM, jointSpacingM, brakePressurePa,
                    brakePressureRatePaS, compressorPressurePa, compressorFlowM3s,
                    lateralDisplacementM, lateralVelocityMps, lateralAccelerationMps2,
                    curveRadiusM, normalForceN, friction, branchFactor};
            for (double value : values) {
                if (!Double.isFinite(value)) throw new IllegalArgumentException("non-finite physical state");
            }
            if (speedMps < 0 || wheelRadiusM <= 0 || jointSpacingM <= 0
                    || brakePressurePa < 0 || compressorPressurePa < 0
                    || compressorFlowM3s < 0 || curveRadiusM <= 0
                    || normalForceN < 0 || friction < 0
                    || branchFactor < 0 || branchFactor > 1) {
                throw new IllegalArgumentException("invalid physical state");
            }
        }
    }

    public enum Channel { ROLLING, RAIL_JOINT, COMPRESSOR, BRAKE_AIR, SUSPENSION, FLANGE }

    private PhysicalPcmSynthesizer() {}

    public static short[] render(Channel channel, State state, int sampleRate, int frames, double phase0) {
        if (sampleRate < 8000 || sampleRate > 192000 || frames < 1 || !Double.isFinite(phase0)) {
            throw new IllegalArgumentException("invalid PCM format");
        }
        short[] output = new short[frames];
        double dt = 1.0 / sampleRate;
        double wheelLoad = Math.sqrt(state.normalForceN() / 60_000.0);
        double speedScale = Math.sqrt(Math.max(0, state.speedMps()) / 20.0);
        double passHz = state.speedMps() / state.jointSpacingM();
        double brakeFlow = Math.max(0, -state.brakePressureRatePaS()) / 100_000.0;
        double curvature = 1.0 / state.curveRadiusM();
        double lateralCreepage = state.speedMps() * 2.5 * curvature;
        double squealActivation = smoothstep(0.0015, 0.025, lateralCreepage)
                * smoothstep(0.05, 0.45, state.friction())
                * Math.min(1.0, wheelLoad);

        Resonator rollRail = new Resonator(720, 3.2, sampleRate);
        Resonator rollWheel = new Resonator(1180, 4.0, sampleRate);
        Resonator rollSleeper = new Resonator(185, 2.0, sampleRate);
        Resonator jointRail = new Resonator(430, 5.0, sampleRate);
        Resonator jointWheel = new Resonator(980, 4.5, sampleRate);
        Resonator jointSleeper = new Resonator(145, 2.2, sampleRate);
        Resonator[] branchModes = {
                new Resonator(610, 5.0, sampleRate),
                new Resonator(1320, 4.0, sampleRate),
                new Resonator(2180, 3.5, sampleRate)
        };
        Resonator compressorBody = new Resonator(92, 3.0, sampleRate);
        Resonator compressorCasing = new Resonator(245, 4.0, sampleRate);
        Resonator brakePipe = new Resonator(360, 2.0, sampleRate);
        Resonator brakeValve = new Resonator(940, 1.8, sampleRate);
        Resonator[] suspensionModes = {
                new Resonator(18, 2.2, sampleRate),
                new Resonator(34, 2.8, sampleRate),
                new Resonator(68, 3.0, sampleRate),
                new Resonator(112, 2.0, sampleRate)
        };
        Resonator[] flangeModes = {
                new Resonator(760, 7.0, sampleRate),
                new Resonator(1460, 6.0, sampleRate),
                new Resonator(2380, 5.0, sampleRate),
                new Resonator(3650, 4.0, sampleRate)
        };

        double rollLow = 0, rollHigh = 0, brakeLow = 0, compressorLow = 0;
        double previousJointPhase = fract(phase0 * passHz);
        int previousJointNumber = (int) Math.floor(phase0 * passHz);
        double previousBranchAge = -1;
        double compressorHz = Math.max(4.0, Math.min(42.0, 4.0 + state.compressorFlowM3s() * 2200.0));
        double compressorPhase = fract(phase0 * compressorHz);
        int previousCompressorCycle = (int) Math.floor(phase0 * compressorHz);
        double suspensionExcitation = Math.abs(state.lateralAccelerationMps2()) * 0.025
                + Math.abs(state.lateralVelocityMps()) * 0.8
                + Math.abs(state.lateralDisplacementM()) * 5.0;
        double flangePhase = 0;

        for (int i = 0; i < frames; i++) {
            double time = phase0 + i * dt;
            double noise = noiseAt(i, channel.ordinal() * 7919L + 17L);
            double value = 0;

            switch (channel) {
                case ROLLING -> {
                    // A shaped roughness spectrum excites wheel, rail and sleeper modes.
                    // The contact patch suppresses the highest spatial frequencies.
                    double roughness = noise;
                    rollLow += 0.075 * (roughness - rollLow);
                    rollHigh += 0.34 * (roughness - rollHigh);
                    double contactFiltered = 0.72 * rollLow + 0.28 * rollHigh;
                    double excitation = contactFiltered * wheelLoad * speedScale;
                    value = 0.105 * excitation
                            + 0.075 * rollRail.step(excitation)
                            + 0.050 * rollWheel.step(excitation * 0.82)
                            + 0.025 * rollSleeper.step(excitation * 0.48);
                    // Wheel rotational orders are deliberately subordinate to roughness noise.
                    double wheelHz = state.speedMps() / (2.0 * Math.PI * state.wheelRadiusM());
                    value += 0.008 * wheelLoad * speedScale
                            * Math.sin(2 * Math.PI * wheelHz * 8.0 * time);
                }
                case RAIL_JOINT -> {
                    if (passHz > 0.001) {
                        int jointNumber = (int) Math.floor(time * passHz);
                        double phase = fract(time * passHz);
                        boolean impact = jointNumber != previousJointNumber;
                        double impulse = impact ? 1.0 : 0.0;
                        previousJointNumber = jointNumber;
                        double jointSeverity = wheelLoad * clamp(state.speedMps() / 12.0)
                                * (0.35 + 0.65 * clamp(state.jointSpacingM() / 25.0));
                        double ringing = jointRail.step(impulse * jointSeverity)
                                + 0.68 * jointWheel.step(impulse * jointSeverity)
                                + 0.42 * jointSleeper.step(impulse * jointSeverity);
                        value = 0.32 * ringing;
                        if (state.branchFactor() > 0) {
                            double[] delays = {0.014, 0.031, 0.052};
                            double[] weights = {0.72, 0.48, 0.30};
                            double branchImpulse = 0;
                            for (int k = 0; k < delays.length; k++) {
                                double age = phase / passHz - delays[k];
                                if (age >= 0 && age < 0.008) {
                                    branchImpulse += weights[k] * (1.0 - age / 0.008);
                                }
                            }
                            double branch = 0;
                            for (int k = 0; k < branchModes.length; k++) {
                                branch += branchModes[k].step(branchImpulse * jointSeverity)
                                        * (0.5 / (k + 1));
                            }
                            value += 0.24 * state.branchFactor() * branch;
                        }
                    }
                }
                case COMPRESSOR -> {
                    if (state.compressorFlowM3s() > 1.0e-6) {
                        int cycle = (int) Math.floor(time * compressorHz);
                        double phase = fract(time * compressorHz);
                        double pulse = cycle != previousCompressorCycle ? 1.0 : 0.0;
                        previousCompressorCycle = cycle;
                        double pressureRatio = Math.max(1.0,
                                (state.compressorPressurePa() + 101_325.0) / 101_325.0);
                        double load = clamp(Math.log(pressureRatio) / Math.log(9.0));
                        double piston = pulse * (0.65 + 0.35 * load);
                        double gear = Math.sin(2 * Math.PI * compressorHz * time)
                                + 0.28 * Math.sin(4 * Math.PI * compressorHz * time + 0.3)
                                + 0.12 * Math.sin(6 * Math.PI * compressorHz * time + 0.7);
                        compressorLow += 0.18 * (noise - compressorLow);
                        value = 0.12 * compressorBody.step(piston)
                                + 0.075 * compressorCasing.step(piston * 0.7)
                                + 0.035 * gear * load
                                + 0.018 * compressorLow * load;
                    }
                }
                case BRAKE_AIR -> {
                    if (brakeFlow > 1.0e-5) {
                        // Turbulent exhaust is broadband; valve and pipe resonances colour it.
                        brakeLow += 0.22 * (noise - brakeLow);
                        double highPassed = noise - brakeLow;
                        double flowScale = Math.sqrt(Math.min(1.0, brakeFlow / 0.8));
                        double valveExcitation = highPassed * flowScale;
                        value = 0.105 * valveExcitation
                                + 0.085 * brakePipe.step(valveExcitation)
                                + 0.055 * brakeValve.step(valveExcitation * 0.7);
                    }
                }
                case SUSPENSION -> {
                    double baseExcitation = (state.lateralAccelerationMps2() * 0.18
                            + state.lateralVelocityMps() * 1.6
                            + state.lateralDisplacementM() * 9.0);
                    double impactNoise = noise * Math.min(1.0, suspensionExcitation * 0.15);
                    double response = 0;
                    for (int k = 0; k < suspensionModes.length; k++) {
                        response += suspensionModes[k].step(baseExcitation * (0.8 / (k + 1))
                                + impactNoise * 0.12);
                    }
                    value = 0.20 * response;
                }
                case FLANGE -> {
                    if (squealActivation > 0.001) {
                        // Frictional stick-slip excites several wheel modes; frequency and
                        // amplitude vary with creepage instead of using a fixed mosquito tone.
                        double modulation = 1.0 + 0.035 * Math.sin(2 * Math.PI * 7.3 * time);
                        double frictionNoise = noise * (0.18 + 0.22 * squealActivation);
                        double response = 0;
                        for (int k = 0; k < flangeModes.length; k++) {
                            response += flangeModes[k].step(frictionNoise
                                    + Math.sin(2 * Math.PI * (k + 1) * 17.0 * time) * 0.05)
                                    / (k + 1.0);
                        }
                        flangePhase += 2 * Math.PI * (540 + 3600 * squealActivation) * dt;
                        value = squealActivation * modulation
                                * (0.12 * response + 0.025 * Math.sin(flangePhase));
                    }
                }
            }

            // Soft limiting preserves transients without the hard clipping of the old renderer.
            output[i] = (short) Math.round(Math.tanh(value * 1.7) * 32767.0);
        }
        return output;
    }

    private static double noiseAt(int index, long seed) {
        long x = (index + 1L) * 0x9E3779B97F4A7C15L ^ seed;
        x ^= x >>> 30;
        x *= 0xBF58476D1CE4E5B9L;
        x ^= x >>> 27;
        x *= 0x94D049BB133111EBL;
        x ^= x >>> 31;
        return ((x >>> 40) / (double) (1L << 24)) * 2.0 - 1.0;
    }

    private static double fract(double value) { return value - Math.floor(value); }
    private static double clamp(double value) { return Math.max(0, Math.min(1, value)); }
    private static double smoothstep(double low, double high, double value) {
        double x = clamp((value - low) / (high - low));
        return x * x * (3.0 - 2.0 * x);
    }

    private static final class Resonator {
        private final double coefficient;
        private final double radiusSquared;
        private final double inputGain;
        private double y1, y2, previousInput;
        private Resonator(double frequency, double q, int sampleRate) {
            double radius = Math.exp(-Math.PI * frequency / (q * sampleRate));
            double omega = 2.0 * Math.PI * frequency / sampleRate;
            coefficient = 2.0 * radius * Math.cos(omega);
            radiusSquared = radius * radius;
            inputGain = 2.0 * (1.0 - radius) * Math.sin(omega);
        }
        private double step(double input) {
            // Differentiated excitation rejects static offsets while preserving
            // transient impacts and broadband vibration around the modal frequency.
            double excitation = input - previousInput;
            previousInput = input;
            double result = inputGain * excitation + coefficient * y1 - radiusSquared * y2;
            y2 = y1;
            y1 = result;
            return result;
        }
    }

    public static byte[] littleEndian(short[] samples) {
        ByteBuffer buffer = ByteBuffer.allocate(samples.length * 2).order(ByteOrder.LITTLE_ENDIAN);
        for (short sample : samples) buffer.putShort(sample);
        return buffer.array();
    }
}
