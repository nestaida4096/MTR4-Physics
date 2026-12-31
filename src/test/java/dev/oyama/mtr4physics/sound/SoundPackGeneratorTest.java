package dev.oyama.mtr4physics.sound;

import org.junit.jupiter.api.Test;
import dev.oyama.mtr4physics.physics.CarAcousticConfig;
import org.junit.jupiter.api.io.TempDir;
import java.nio.file.*;
import static org.junit.jupiter.api.Assertions.*;

class SoundPackGeneratorTest {
    @TempDir Path dir;
    private PhysicalPcmSynthesizer.State s(double v) {
        return new PhysicalPcmSynthesizer.State(v,.43,25,300000,-10000,700000,.003,.01,.02,1,150,60000,.3,0);
    }
    private static double rms(short[] a) { return PhysicalPcmSynthesizer.measure(a).rms(); }
    private static double windowRmsVariation(short[] samples,int window){
        double mean=0,square=0;int count=0;
        for(int start=0;start+window<=samples.length;start+=window){
            double value=rms(java.util.Arrays.copyOfRange(samples,start,start+window));
            mean+=value;square+=value*value;count++;
        }
        if(count<2)return 0;
        mean/=count;
        return Math.sqrt(Math.max(0,square/count-mean*mean))/Math.max(1e-9,mean);
    }

    @Test void exportsSevenValidPcmFiles() throws Exception {
        var files=SoundPackGenerator.generatePack(dir,s(15),22050,.25);
        assertEquals(7,files.size()); assertTrue(Files.exists(dir.resolve("motor.wav")));
        for(Path p:files){byte[] b=Files.readAllBytes(p);assertEquals("RIFF",new String(b,0,4));
            assertEquals("WAVE",new String(b,8,4));
            assertEquals(b.length-44,(b[40]&255)|((b[41]&255)<<8)|((b[42]&255)<<16)|((b[43]&255)<<24));}
    }
    @Test void rollingSpectrumChangesWithVehicleSpeed() {
        var low=PhysicalPcmSynthesizer.render(PhysicalPcmSynthesizer.Channel.ROLLING,s(5),22050,8192,0);
        var high=PhysicalPcmSynthesizer.render(PhysicalPcmSynthesizer.Channel.ROLLING,s(25),22050,8192,0);
        assertFalse(java.util.Arrays.equals(low,high));
        assertNotEquals(PhysicalPcmSynthesizer.measure(low).zeroCrossings(),
                PhysicalPcmSynthesizer.measure(high).zeroCrossings());
    }
    @Test void flangeSpectrumChangesWithCurveAndFrictionState() {
        var tight=new PhysicalPcmSynthesizer.State(22,.43,25,300000,-10000,700000,.003,.01,.02,1,80,60000,.42,0);
        var broad=new PhysicalPcmSynthesizer.State(22,.43,25,300000,-10000,700000,.003,.01,.02,1,600,60000,.12,0);
        var a=PhysicalPcmSynthesizer.render(PhysicalPcmSynthesizer.Channel.FLANGE,tight,22050,8192,0);
        var b=PhysicalPcmSynthesizer.render(PhysicalPcmSynthesizer.Channel.FLANGE,broad,22050,8192,0);
        assertFalse(java.util.Arrays.equals(a,b));
        assertTrue(rms(a)>rms(b));
    }
    @Test void flangeIsBroadLowMidMetallicFrictionRatherThanHighPureTone() {
        var state=new PhysicalPcmSynthesizer.State(22,.43,25,300000,-10000,700000,.003,.01,.02,1,80,60000,.42,0);
        short[] samples=PhysicalPcmSynthesizer.render(PhysicalPcmSynthesizer.Channel.FLANGE,state,22050,22050,0);
        var metrics=PhysicalPcmSynthesizer.measure(samples);
        assertTrue(metrics.rms()>0.0001,"flange friction resonance is too quiet: "+metrics);
        assertTrue(metrics.zeroCrossings()>250,"flange has collapsed into a single narrow tone: "+metrics);
        assertTrue(metrics.zeroCrossings()<5000,"flange has excessive high-frequency mosquito content: "+metrics);
    }
    @Test void turnoutAddsMultiImpactJointSignature() {
        var plain=new PhysicalPcmSynthesizer.State(18,.43,25,300000,-10000,700000,.003,.01,.02,1,150,60000,.3,0);
        var turnout=new PhysicalPcmSynthesizer.State(18,.43,25,300000,-10000,700000,.003,.01,.02,1,150,60000,.3,1);
        var a=PhysicalPcmSynthesizer.render(PhysicalPcmSynthesizer.Channel.RAIL_JOINT,plain,22050,55125,0);
        var b=PhysicalPcmSynthesizer.render(PhysicalPcmSynthesizer.Channel.RAIL_JOINT,turnout,22050,55125,0);
        assertFalse(java.util.Arrays.equals(a,b));
    }
    @Test void everyChannelHasMeasurableOutputWhenItsExcitationIsPresent() {
        var state=new PhysicalPcmSynthesizer.State(18,.43,25,320000,-18000,700000,.004,.008,.04,1.8,150,65000,.38,.7,java.util.List.of(CarAcousticConfig.defaults()),1500,420);
        for(var channel:PhysicalPcmSynthesizer.Channel.values()){
            short[] samples=PhysicalPcmSynthesizer.render(channel,state,22050,55125,0);
            var m=PhysicalPcmSynthesizer.measure(samples);
            assertTrue(m.peak()>0.001,"silent channel: "+channel);
            assertTrue(m.rms()>0.00001,"RMS too low: "+channel+" "+m);
            assertTrue(m.activeRatio()>0,"no active samples: "+channel);
        }
    }
    @Test void jointImpactHasAResonantTailRatherThanASingleSampleClick() {
        var state=new PhysicalPcmSynthesizer.State(18,.43,25,300000,-10000,700000,.003,.01,.02,1,150,60000,.3,0);
        short[] samples=PhysicalPcmSynthesizer.render(PhysicalPcmSynthesizer.Channel.RAIL_JOINT,state,22050,66150,0);
        // Default axle at -5 m crosses the first joint at 5/18 s.
        int start=(int)(.29*22050), end=(int)(.34*22050);
        short[] tail=java.util.Arrays.copyOfRange(samples,start,end);
        assertTrue(rms(tail)>0.00005,"joint impact has no audible resonant tail: "+PhysicalPcmSynthesizer.measure(tail));
    }
    @Test void jointModelEmitsSeparateImpactsForMultipleAxles() {
        var state=new PhysicalPcmSynthesizer.State(18,.43,25,300000,-10000,700000,.003,.01,.02,1,150,60000,.3,0);
        short[] samples=PhysicalPcmSynthesizer.render(PhysicalPcmSynthesizer.Channel.RAIL_JOINT,state,22050,44100,0);
        // Default axle positions -7.5, -5, 5 and 7.5 m, modulo 25 m joint spacing.
        double[] expectedSeconds={.278,.417,.972,1.111};
        for(double event:expectedSeconds){
            int start=(int)((event-.012)*22050), end=(int)((event+.035)*22050);
            short[] window=java.util.Arrays.copyOfRange(samples,Math.max(0,start),Math.min(samples.length,end));
            assertTrue(rms(window)>0.00002,"missing axle joint impact near "+event+" s");
        }
    }
    @Test void spatialRoughnessIsDeterministicAndSpeedChangesItsTemporalSignature() {
        var state=new PhysicalPcmSynthesizer.State(12,.43,25,300000,-10000,700000,.003,.001,.002,.08,150,60000,.3,0);
        short[] first=PhysicalPcmSynthesizer.render(PhysicalPcmSynthesizer.Channel.SUSPENSION,state,22050,8192,0);
        short[] repeat=PhysicalPcmSynthesizer.render(PhysicalPcmSynthesizer.Channel.SUSPENSION,state,22050,8192,0);
        assertArrayEquals(first,repeat,"same spatial track and state must render deterministically");
        var faster=new PhysicalPcmSynthesizer.State(24,.43,25,300000,-10000,700000,.003,.001,.002,.08,150,60000,.3,0);
        short[] fast=PhysicalPcmSynthesizer.render(PhysicalPcmSynthesizer.Channel.SUSPENSION,faster,22050,8192,0);
        assertFalse(java.util.Arrays.equals(first,fast),"spatial roughness must be traversed at vehicle speed");
    }
    @Test void suspensionRespondsToSpeedDependentTrackRoughness() {
        var slow=new PhysicalPcmSynthesizer.State(8,.43,25,300000,-10000,700000,.003,.001,.002,.08,150,60000,.3,0);
        var fast=new PhysicalPcmSynthesizer.State(28,.43,25,300000,-10000,700000,.003,.001,.002,.08,150,60000,.3,0);
        short[] a=PhysicalPcmSynthesizer.render(PhysicalPcmSynthesizer.Channel.SUSPENSION,slow,22050,22050,0);
        short[] b=PhysicalPcmSynthesizer.render(PhysicalPcmSynthesizer.Channel.SUSPENSION,fast,22050,22050,0);
        assertTrue(rms(a)>0.00001,"slow-speed suspension roughness is inaudible");
        assertTrue(rms(b)>rms(a),"suspension roughness does not respond to speed");
    }
    @Test void brakeExhaustIsBroadbandRatherThanOnePureTone() {
        var state=new PhysicalPcmSynthesizer.State(0,.43,25,120000,-30000,700000,.003,.008,.04,1.8,150,65000,.28,0);
        short[] samples=PhysicalPcmSynthesizer.render(PhysicalPcmSynthesizer.Channel.BRAKE_AIR,state,22050,8192,0);
        var m=PhysicalPcmSynthesizer.measure(samples);
        assertTrue(m.zeroCrossings()>500,"exhaust spectrum is too tonal: "+m);
        assertTrue(m.rms()>0.0001,"exhaust is too quiet: "+m);
    }
    @Test void perCarAxleGeometryChangesJointEventSignature() {
        var shortWheelbase=new CarAcousticConfig(java.util.List.of(-4.0,-2.0,2.0,4.0),
                java.util.List.of(-3.0,3.0),2500,1_200_000,18_000,650_000,28_000,
                1.8e-4,.72,1450,.65);
        var longWheelbase=new CarAcousticConfig(java.util.List.of(-8.0,-5.0,5.0,8.0),
                java.util.List.of(-6.5,6.5),2500,1_200_000,18_000,650_000,28_000,
                1.8e-4,.72,1450,.65);
        var base=new PhysicalPcmSynthesizer.State(18,.43,25,300000,-10000,700000,.003,.01,.02,1,150,60000,.3,0);
        var a=new PhysicalPcmSynthesizer.State(base.speedMps(),base.wheelRadiusM(),base.jointSpacingM(),
                base.brakePressurePa(),base.brakePressureRatePaS(),base.compressorPressurePa(),base.compressorFlowM3s(),
                base.lateralDisplacementM(),base.lateralVelocityMps(),base.lateralAccelerationMps2(),
                base.curveRadiusM(),base.normalForceN(),base.friction(),base.branchFactor(),java.util.List.of(shortWheelbase));
        var b=new PhysicalPcmSynthesizer.State(base.speedMps(),base.wheelRadiusM(),base.jointSpacingM(),
                base.brakePressurePa(),base.brakePressureRatePaS(),base.compressorPressurePa(),base.compressorFlowM3s(),
                base.lateralDisplacementM(),base.lateralVelocityMps(),base.lateralAccelerationMps2(),
                base.curveRadiusM(),base.normalForceN(),base.friction(),base.branchFactor(),java.util.List.of(longWheelbase));
        assertFalse(java.util.Arrays.equals(
                PhysicalPcmSynthesizer.render(PhysicalPcmSynthesizer.Channel.RAIL_JOINT,a,22050,44100,0),
                PhysicalPcmSynthesizer.render(PhysicalPcmSynthesizer.Channel.RAIL_JOINT,b,22050,44100,0)));
    }
    @Test void compressorRotationOrderFollowsConfiguredRpm() {
        var slow=CarAcousticConfig.defaults();
        var fast=new CarAcousticConfig(slow.axlePositionsM(),slow.bogieCentersM(),slow.bogieFrameMassKg(),
                slow.primarySpringNPerM(),slow.primaryDamperNsPerM(),slow.secondarySpringNPerM(),
                slow.secondaryDamperNsPerM(),slow.brakeValveAreaM2(),slow.brakeValveDischargeCoefficient(),
                2100,.85);
        var base=s(18);
        var a=new PhysicalPcmSynthesizer.State(base.speedMps(),base.wheelRadiusM(),base.jointSpacingM(),
                base.brakePressurePa(),base.brakePressureRatePaS(),base.compressorPressurePa(),.004,
                base.lateralDisplacementM(),base.lateralVelocityMps(),base.lateralAccelerationMps2(),
                base.curveRadiusM(),base.normalForceN(),base.friction(),base.branchFactor(),java.util.List.of(slow));
        var b=new PhysicalPcmSynthesizer.State(base.speedMps(),base.wheelRadiusM(),base.jointSpacingM(),
                base.brakePressurePa(),base.brakePressureRatePaS(),base.compressorPressurePa(),.004,
                base.lateralDisplacementM(),base.lateralVelocityMps(),base.lateralAccelerationMps2(),
                base.curveRadiusM(),base.normalForceN(),base.friction(),base.branchFactor(),java.util.List.of(fast));
        assertFalse(java.util.Arrays.equals(
                PhysicalPcmSynthesizer.render(PhysicalPcmSynthesizer.Channel.COMPRESSOR,a,22050,8192,0),
                PhysicalPcmSynthesizer.render(PhysicalPcmSynthesizer.Channel.COMPRESSOR,b,22050,8192,0)));
    }
    @Test void brakeValveAreaChangesCompressibleExhaustOutput() {
        var base=CarAcousticConfig.defaults();
        var small=new CarAcousticConfig(base.axlePositionsM(),base.bogieCentersM(),base.bogieFrameMassKg(),
                base.primarySpringNPerM(),base.primaryDamperNsPerM(),base.secondarySpringNPerM(),
                base.secondaryDamperNsPerM(),8e-5,base.brakeValveDischargeCoefficient(),
                base.compressorRatedRpm(),base.compressorLoad());
        var large=new CarAcousticConfig(base.axlePositionsM(),base.bogieCentersM(),base.bogieFrameMassKg(),
                base.primarySpringNPerM(),base.primaryDamperNsPerM(),base.secondarySpringNPerM(),
                base.secondaryDamperNsPerM(),3.6e-4,base.brakeValveDischargeCoefficient(),
                base.compressorRatedRpm(),base.compressorLoad());
        var state=new PhysicalPcmSynthesizer.State(0,.43,25,320000,-180000,700000,.003,.008,.04,1.8,150,65000,.28,0);
        var a=new PhysicalPcmSynthesizer.State(state.speedMps(),state.wheelRadiusM(),state.jointSpacingM(),
                state.brakePressurePa(),state.brakePressureRatePaS(),state.compressorPressurePa(),state.compressorFlowM3s(),
                state.lateralDisplacementM(),state.lateralVelocityMps(),state.lateralAccelerationMps2(),
                state.curveRadiusM(),state.normalForceN(),state.friction(),state.branchFactor(),java.util.List.of(small));
        var b=new PhysicalPcmSynthesizer.State(state.speedMps(),state.wheelRadiusM(),state.jointSpacingM(),
                state.brakePressurePa(),state.brakePressureRatePaS(),state.compressorPressurePa(),state.compressorFlowM3s(),
                state.lateralDisplacementM(),state.lateralVelocityMps(),state.lateralAccelerationMps2(),
                state.curveRadiusM(),state.normalForceN(),state.friction(),state.branchFactor(),java.util.List.of(large));
        assertFalse(java.util.Arrays.equals(
                PhysicalPcmSynthesizer.render(PhysicalPcmSynthesizer.Channel.BRAKE_AIR,a,22050,8192,0),
                PhysicalPcmSynthesizer.render(PhysicalPcmSynthesizer.Channel.BRAKE_AIR,b,22050,8192,0)));
    }
    @Test void flangeUsesLowMidMetallicContactSpectrumWithSeparateTunnelReflections() {
        var state=new PhysicalPcmSynthesizer.State(22,.43,25,300000,-10000,700000,.003,.01,.02,1,80,60000,.42,0);
        short[] samples=PhysicalPcmSynthesizer.render(PhysicalPcmSynthesizer.Channel.FLANGE,state,22050,22050,0);
        var metrics=PhysicalPcmSynthesizer.measure(samples);
        var spectrum=PhysicalPcmSynthesizer.analyzeSpectrum(samples,22050);
        assertTrue(metrics.rms()>.0001,"flange contact is inaudible: "+metrics);
        assertTrue(spectrum.lowBandRatio()+spectrum.midBandRatio()>.55,
                "flange is dominated by high-frequency noise: "+spectrum);
        assertTrue(spectrum.centroidHz()<1500,"flange centroid is too high: "+spectrum);
        assertTrue(windowRmsVariation(samples,2205)>.015,
                "flange contact has no time-varying friction envelope");
    }
    @Test void suspensionMatchesLowFrequencyAndStructuralReferenceBands() {
        var state=new PhysicalPcmSynthesizer.State(18,.43,25,300000,-10000,700000,.003,.01,.02,.35,150,60000,.3,0);
        short[] samples=PhysicalPcmSynthesizer.render(PhysicalPcmSynthesizer.Channel.SUSPENSION,state,22050,22050,0);
        var metrics=PhysicalPcmSynthesizer.measure(samples);
        var spectrum=PhysicalPcmSynthesizer.analyzeSpectrum(samples,22050);
        assertTrue(metrics.rms()>.00005,"suspension response is inaudible: "+metrics);
        assertTrue(spectrum.lowBandRatio()>.12,"suspension lacks low-frequency body/bogie energy: "+spectrum);
        assertTrue(spectrum.midBandRatio()>.04,"suspension lacks structural resonance: "+spectrum);
        assertTrue(spectrum.centroidHz()<1200,"suspension is too noise-like/high-frequency: "+spectrum);
        assertTrue(windowRmsVariation(samples,2205)>.01,"suspension has no dynamic response");
    }

    @Test void motorSoundRespondsToLineVoltageAndMotorCurrent() {
        var base = s(18);
        var noPower = new PhysicalPcmSynthesizer.State(base.speedMps(), base.wheelRadiusM(),
                base.jointSpacingM(), base.brakePressurePa(), base.brakePressureRatePaS(),
                base.compressorPressurePa(), base.compressorFlowM3s(), base.lateralDisplacementM(),
                base.lateralVelocityMps(), base.lateralAccelerationMps2(), base.curveRadiusM(),
                base.normalForceN(), base.friction(), base.branchFactor(),
                java.util.List.of(CarAcousticConfig.defaults()), 0, 0);
        var powered = new PhysicalPcmSynthesizer.State(base.speedMps(), base.wheelRadiusM(),
                base.jointSpacingM(), base.brakePressurePa(), base.brakePressureRatePaS(),
                base.compressorPressurePa(), base.compressorFlowM3s(), base.lateralDisplacementM(),
                base.lateralVelocityMps(), base.lateralAccelerationMps2(), base.curveRadiusM(),
                base.normalForceN(), base.friction(), base.branchFactor(),
                java.util.List.of(CarAcousticConfig.defaults()), 1500, 420);
        var reducedVoltage = new PhysicalPcmSynthesizer.State(base.speedMps(), base.wheelRadiusM(),
                base.jointSpacingM(), base.brakePressurePa(), base.brakePressureRatePaS(),
                base.compressorPressurePa(), base.compressorFlowM3s(), base.lateralDisplacementM(),
                base.lateralVelocityMps(), base.lateralAccelerationMps2(), base.curveRadiusM(),
                base.normalForceN(), base.friction(), base.branchFactor(),
                java.util.List.of(CarAcousticConfig.defaults()), 900, 420);
        short[] silent = PhysicalPcmSynthesizer.render(PhysicalPcmSynthesizer.Channel.MOTOR,
                noPower, 22050, 8192, 0);
        short[] active = PhysicalPcmSynthesizer.render(PhysicalPcmSynthesizer.Channel.MOTOR,
                powered, 22050, 8192, 0);
        short[] lowVoltage = PhysicalPcmSynthesizer.render(PhysicalPcmSynthesizer.Channel.MOTOR,
                reducedVoltage, 22050, 8192, 0);
        assertEquals(0, rms(silent));
        assertTrue(rms(active) > rms(lowVoltage));
        assertTrue(rms(lowVoltage) > 0);
    }
    @Test void rejectsInvalidState(){assertThrows(IllegalArgumentException.class,()->s(-1));}
}
