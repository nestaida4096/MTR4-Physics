package dev.oyama.mtr4physics.sound;

import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.util.List;
import dev.oyama.mtr4physics.physics.CarAcousticConfig;

/** State-dependent reduced-order wheel/rail, pneumatic and vehicle-structure sound model. */
public final class PhysicalPcmSynthesizer {
    public record State(double speedMps, double wheelRadiusM, double jointSpacingM,
            double brakePressurePa, double brakePressureRatePaS,
            double compressorPressurePa, double compressorFlowM3s,
            double lateralDisplacementM, double lateralVelocityMps,
            double lateralAccelerationMps2, double curveRadiusM,
            double normalForceN, double friction, double branchFactor,
            List<CarAcousticConfig> carAcoustics) {
        public State(double speedMps, double wheelRadiusM, double jointSpacingM,
                double brakePressurePa, double brakePressureRatePaS,
                double compressorPressurePa, double compressorFlowM3s,
                double lateralDisplacementM, double lateralVelocityMps,
                double lateralAccelerationMps2, double curveRadiusM,
                double normalForceN, double friction, double branchFactor) {
            this(speedMps, wheelRadiusM, jointSpacingM, brakePressurePa, brakePressureRatePaS,
                    compressorPressurePa, compressorFlowM3s, lateralDisplacementM, lateralVelocityMps,
                    lateralAccelerationMps2, curveRadiusM, normalForceN, friction, branchFactor,
                    List.of(CarAcousticConfig.defaults()));
        }
        public State {
            carAcoustics = carAcoustics == null || carAcoustics.isEmpty()
                    ? List.of(CarAcousticConfig.defaults()) : List.copyOf(carAcoustics);
            double[] v = {speedMps,wheelRadiusM,jointSpacingM,brakePressurePa,brakePressureRatePaS,
                    compressorPressurePa,compressorFlowM3s,lateralDisplacementM,lateralVelocityMps,
                    lateralAccelerationMps2,curveRadiusM,normalForceN,friction,branchFactor};
            for (double x : v) if (!Double.isFinite(x)) throw new IllegalArgumentException("non-finite physical state");
            if (speedMps < 0 || wheelRadiusM <= 0 || jointSpacingM <= 0 || brakePressurePa < 0
                    || compressorPressurePa < 0 || compressorFlowM3s < 0 || curveRadiusM <= 0
                    || normalForceN < 0 || friction < 0 || branchFactor < 0 || branchFactor > 1)
                throw new IllegalArgumentException("invalid physical state");
        }
    }
    public enum Channel { ROLLING, RAIL_JOINT, COMPRESSOR, BRAKE_AIR, SUSPENSION, FLANGE }
    public record Metrics(double rms, double peak, double activeRatio, int zeroCrossings) {}
    private PhysicalPcmSynthesizer() {}

    public static short[] render(Channel channel, State s, int rate, int frames, double phase0) {
        if (rate < 8000 || rate > 192000 || frames < 1 || !Double.isFinite(phase0))
            throw new IllegalArgumentException("invalid PCM format");
        short[] out = new short[frames];
        double dt=1.0/rate, speed=s.speedMps(), wheelLoad=Math.sqrt(s.normalForceN()/60000.0);
        double speedNorm=clamp(speed/45.0), wheelHz=speed/(2*Math.PI*s.wheelRadiusM());
        double curvature=1.0/s.curveRadiusM();
        double creepage=speed*2.5*curvature;
        double squeal=smoothstep(.001,.035,creepage)*smoothstep(.04,.55,s.friction())*clamp(wheelLoad);
        double passHz=speed/s.jointSpacingM();
        CarAcousticConfig acoustic=s.carAcoustics().get(0);
        double brakeFlow=Math.max(0,-s.brakePressureRatePaS())/100000.0;
        double valveOpening=clamp(brakeFlow/2.5);
        double pneumaticMassFlow=compressibleMassFlow(s.brakePressurePa()+101325.0,101325.0,
                acoustic.brakeValveAreaM2()*valveOpening,acoustic.brakeValveDischargeCoefficient());
        double flowLoad=clamp(s.compressorFlowM3s()/.0045);
        double compressorHz=acoustic.compressorRatedRpm()/60.0*(.82+.18*flowLoad);
        double pressureRatio=(s.compressorPressurePa()+101325.0)/101325.0;
        double compressorLoad=clamp(Math.log(Math.max(1,pressureRatio))/Math.log(9))*acoustic.compressorLoad();
        // Modal frequencies move with speed, wheel rotation, curvature and pneumatic state.
        Resonator rollRail=new Resonator(520+wheelHz*13+speedNorm*170,3.2,rate);
        Resonator rollWheel=new Resonator(780+wheelHz*21+speedNorm*260,4.0,rate);
        Resonator rollSleeper=new Resonator(125+speedNorm*45,2.0,rate);
        Resonator jointRail=new Resonator(300+speedNorm*260,17.0,rate);
        Resonator jointWheel=new Resonator(650+wheelHz*17+speedNorm*420,13.0,rate);
        Resonator jointSleeper=new Resonator(95+speedNorm*65,8.0,rate);
        Resonator[] branchModes={new Resonator(470+speedNorm*230,5,rate),
                new Resonator(950+wheelHz*9,4,rate),new Resonator(1550+speedNorm*600,3.5,rate)};
        Resonator compressorBody=new Resonator(65+compressorHz*1.8,1.45,rate);
        Resonator compressorCasing=new Resonator(150+compressorHz*4.2,1.8,rate);
        Resonator brakePipe=new Resonator(230+Math.min(240,Math.sqrt(pneumaticMassFlow)*1100),2.2,rate);
        Resonator brakeValve=new Resonator(520+Math.min(650,pneumaticMassFlow*1800),1.9,rate);
        double suspensionBase=clampRange(16+Math.abs(s.lateralAccelerationMps2())*1.8
                +Math.abs(s.lateralVelocityMps())*7,14,48);
        Resonator[] suspensionModes={new Resonator(suspensionBase,2.2,rate),
                new Resonator(suspensionBase*1.85,2.8,rate),
                new Resonator(suspensionBase*3.3,3,rate),
                new Resonator(95+speedNorm*30,2,rate)};
        double bogieZ=0,bogieV=0,bodyZ=0,bodyV=0;
        double bogieMass=meanBogieMass(s.carAcoustics());
        double bodyMass=Math.max(10_000.0,s.normalForceN()/9.80665/s.carAcoustics().size());
        double primaryK=meanPrimarySpring(s.carAcoustics()),primaryC=meanPrimaryDamper(s.carAcoustics());
        double secondaryK=meanSecondarySpring(s.carAcoustics()),secondaryC=meanSecondaryDamper(s.carAcoustics());
        double previousTrackZ=0;
        double flangeBase=clampRange(430+wheelHz*24+creepage*9500,350,4200);
        Resonator[] flangeModes={new Resonator(flangeBase,1.65,rate),
                new Resonator(clampRange(flangeBase*1.72,500,6500),1.9,rate),
                new Resonator(clampRange(flangeBase*2.55,700,8500),2.1,rate)};
        double[] flangeBaseModes={flangeBase,clampRange(flangeBase*1.72,500,6500),
                clampRange(flangeBase*2.55,700,8500)};
        double rollLow=0,rollMid=0,brakeLow=0,compressorLow=0;
        double suspensionRoughLow=0,suspensionRoughMid=0,flangeSlipEnvelope=0;
        List<Double> axleOffsets=new java.util.ArrayList<>();
        for(int car=0;car<s.carAcoustics().size();car++){
            final double carOffset=car*20.0;
            for(double axle:s.carAcoustics().get(car).axlePositionsM()) axleOffsets.add(carOffset+axle);
        }
        int[] previousAxleJoint=new int[axleOffsets.size()];
        for(int a=0;a<axleOffsets.size();a++) previousAxleJoint[a]=(int)Math.floor((phase0*speed+axleOffsets.get(a))/s.jointSpacingM());
        double compressorPhase=phase0*compressorHz;
        double prevBranchAge=-1;
        for(int i=0;i<frames;i++){
            double t=phase0+i*dt, distance=t*speed;
            double n=spatialNoiseAt(distance,channel.ordinal()*7919L+17,0.025);
            double v=0;
            switch(channel){
                case ROLLING -> {
                    // Separate spatial roughness bands excite wheel, rail and sleeper receptances.
                    double wheelRough=spatialNoiseAt(distance,0x7711L,.006);
                    double railRough=spatialNoiseAt(distance,0x7712L,.022);
                    double sleeperRough=spatialNoiseAt(distance,0x7713L,.115);
                    rollLow+=.055*(railRough-rollLow); rollMid+=.24*(wheelRough-rollMid);
                    double railDrive=(.72*rollLow+.28*(railRough-rollLow))*wheelLoad*Math.sqrt(speed/20.0);
                    double wheelDrive=(wheelRough-rollMid)*wheelLoad*Math.sqrt(speed/20.0);
                    double sleeperDrive=sleeperRough*wheelLoad*Math.sqrt(speed/20.0);
                    v=.035*railDrive+.085*rollRail.step(railDrive)
                            +.052*rollWheel.step(wheelDrive)+.032*rollSleeper.step(sleeperDrive);
                    // Wheel-order component follows actual rotational frequency, subordinate to roughness excitation.
                    v+=.003*wheelLoad*Math.sqrt(speed/20.0)*Math.sin(2*Math.PI*wheelHz*8*t);
                }
                case RAIL_JOINT -> {
                    if(passHz>.001){
                        double impulse=0;
                        for(int axle=0;axle<axleOffsets.size();axle++){
                            int joint=(int)Math.floor((distance+axleOffsets.get(axle))/s.jointSpacingM());
                            if(joint!=previousAxleJoint[axle]) impulse+=1.0;
                            previousAxleJoint[axle]=joint;
                        }
                        impulse=Math.min(1.8,impulse);
                        double severity=wheelLoad*clamp(speed/12.0)*(0.4+.6*clamp(s.jointSpacingM()/25));
                        v=1.05*(jointRail.step(impulse*severity)+.82*jointWheel.step(impulse*severity)
                                +.58*jointSleeper.step(impulse*severity));
                        if(impulse>0) prevBranchAge=0;
                        if(prevBranchAge>=0){
                            double burst=0;
                            double[] delay={.014,.031,.052},weight={.72,.48,.30};
                            for(int k=0;k<3;k++){double age=prevBranchAge-delay[k];
                                if(age>=0&&age<.012)burst+=weight[k]*(1-age/.012);}
                            double branch=0;
                            for(int k=0;k<3;k++)branch+=branchModes[k].step(burst*severity)/(k+1.0);
                            v+=.32*s.branchFactor()*branch;
                            prevBranchAge+=dt;
                            if(prevBranchAge>.09)prevBranchAge=-1;
                        }
                    }
                }
                case COMPRESSOR -> {
                    if(s.compressorFlowM3s()>1e-6){
                        // Smooth shaft-order excitation plus load-dependent broadband mechanical vibration.
                        double loadRipple=.72+.28*flowLoad;
                        double rpmJitter=1.0+.012*noiseAt(i/96,0xC04FL);
                        double instantaneousHz=compressorHz*rpmJitter;
                        compressorPhase+=instantaneousHz*dt;
                        double shaft=2*Math.PI*compressorPhase;
                        double gear=Math.sin(shaft)+.30*Math.sin(2*shaft+.35)
                                +.105*Math.sin(3*shaft+.8)+.035*Math.sin(4*shaft+1.1);
                        double mechanicalNoise=noiseAt(i,0xC04F2L);
                        compressorLow+=.035*(mechanicalNoise-compressorLow);
                        double broadband=(mechanicalNoise-compressorLow)*(.12+.30*compressorLoad);
                        double drive=gear*(.12+.16*compressorLoad)*loadRipple+broadband;
                        v=.20*compressorBody.step(drive)
                                +.105*compressorCasing.step(drive*.72)
                                +.025*gear*compressorLoad*loadRipple
                                +.018*broadband;
                    }
                }
                case BRAKE_AIR -> {
                    if(brakeFlow>1e-5){
                        double pneumaticNoise=noiseAt(i,0xB4A1L);
                        brakeLow+=.16*(pneumaticNoise-brakeLow);
                        double flowScale=Math.sqrt(Math.min(1,pneumaticMassFlow/.012));
                        double turbulent=(pneumaticNoise-brakeLow)*flowScale;
                        v=.16*turbulent+.16*brakePipe.step(turbulent)+.085*brakeValve.step(turbulent*.8);
                    }
                }
                case SUSPENSION -> {
                    double accel=s.lateralAccelerationMps2();
                    double bodyInput=accel*.22+s.lateralVelocityMps()*2.4+s.lateralDisplacementM()*13;
                    // Track roughness is a spatially sampled broadband input. Its temporal rate follows vehicle speed,
                    // so a stationary vehicle does not acquire artificial rolling excitation.
                    double roughnessSample=0;
                    int roughnessSources=0;
                    for(int car=0;car<s.carAcoustics().size();car++){
                        for(double bogieCentre:s.carAcoustics().get(car).bogieCentersM()){
                            roughnessSample+=spatialNoiseAt(distance+car*20.0+bogieCentre,0x51A7L+car,0.012);
                            roughnessSources++;
                        }
                    }
                    roughnessSample/=Math.max(1,roughnessSources);
                    double trackZ=roughnessSample*.0012;
                    double trackV=(trackZ-previousTrackZ)/dt; previousTrackZ=trackZ;
                    suspensionRoughLow+=.035*(roughnessSample-suspensionRoughLow);
                    suspensionRoughMid+=.18*(roughnessSample-suspensionRoughMid);
                    double trackRoughness=(roughnessSample-suspensionRoughLow)*.72
                            +(suspensionRoughLow-suspensionRoughMid)*.28;
                    double roughnessDrive=trackRoughness*Math.sqrt(speed/20.0)*wheelLoad;
                    double impact=n*Math.min(1,.08+Math.abs(accel)*.12+Math.abs(s.lateralVelocityMps())*.4);
                    // Two-stage vertical suspension: wheel/track -> bogie frame -> car body.
                    double primaryForce=primaryK*(trackZ-bogieZ)+primaryC*(trackV-bogieV);
                    double secondaryForce=secondaryK*(bogieZ-bodyZ)+secondaryC*(bogieV-bodyV);
                    double bogieA=(primaryForce-secondaryForce)/bogieMass;
                    double bodyA=secondaryForce/bodyMass;
                    bogieV+=bogieA*dt; bogieZ+=bogieV*dt;
                    bodyV+=bodyA*dt; bodyZ+=bodyV*dt;
                    double response=0;
                    for(int k=0;k<4;k++)response+=suspensionModes[k].step(
                            bodyInput/(k+1.0)+impact*.10+roughnessDrive*(.28/(k+1.0)));
                    v=.34*response+.22*(bogieA*.018+bodyA*.045);
                }
                case FLANGE -> {
                    if(squeal>.001){
                        // Broadband stick-slip excitation through load-dependent wheel modes; no fixed squeal oscillator.
                        // Time-varying contact excitation modulates modal frequencies and broadband energy.
                        double independentSlip=noiseAt(i,991);
                        flangeSlipEnvelope+=.018*(Math.abs(independentSlip)-flangeSlipEnvelope);
                        double lateralSlipVelocity=creepage;
                        double frictionForce=s.friction()*s.normalForceN()
                                *Math.tanh(lateralSlipVelocity/.08);
                        double frictionPower=frictionForce*Math.abs(lateralSlipVelocity);
                        double frictionDrive=clamp(frictionPower/1_800.0);
                        double contactVariation=.55*independentSlip+.45*n;
                        double stickSlip=(.58*contactVariation+.42*noiseAt(i,992))
                                *(.18+.82*frictionDrive)*wheelLoad;
                        double response=0;
                        for(int k=0;k<3;k++){
                            double modalShift=1.0+.075*contactVariation+.035*frictionDrive*noiseAt(i,993+k);
                            flangeModes[k].retune(flangeBaseModes[k]*modalShift);
                            response+=flangeModes[k].step(stickSlip)/(k+1.0);
                        }
                        double modulation=.62+.76*clamp(flangeSlipEnvelope*2.2);
                        v=squeal*modulation*(.24*response+.075*stickSlip);
                    }
                }
            }
            out[i]=(short)Math.round(Math.tanh(v*1.8)*32767);
        }
        return out;
    }

    public static Metrics measure(short[] samples){
        if(samples.length==0)return new Metrics(0,0,0,0);
        double sum=0;int peak=0,active=0,cross=0;
        for(int i=0;i<samples.length;i++){int x=Math.abs((int)samples[i]);peak=Math.max(peak,x);sum+=(double)x*x;
            if(x>=96)active++;if(i>0&&((samples[i-1]<0&&samples[i]>=0)||(samples[i-1]>=0&&samples[i]<0)))cross++;}
        return new Metrics(Math.sqrt(sum/samples.length)/32768.0,peak/32768.0,active/(double)samples.length,cross);
    }
    private static double meanBogieMass(List<CarAcousticConfig> configs){
        return configs.stream().mapToDouble(CarAcousticConfig::bogieFrameMassKg).average().orElse(2500);
    }
    private static double meanPrimarySpring(List<CarAcousticConfig> configs){
        return configs.stream().mapToDouble(CarAcousticConfig::primarySpringNPerM).average().orElse(1_200_000);
    }
    private static double meanPrimaryDamper(List<CarAcousticConfig> configs){
        return configs.stream().mapToDouble(CarAcousticConfig::primaryDamperNsPerM).average().orElse(18_000);
    }
    private static double meanSecondarySpring(List<CarAcousticConfig> configs){
        return configs.stream().mapToDouble(CarAcousticConfig::secondarySpringNPerM).average().orElse(650_000);
    }
    private static double meanSecondaryDamper(List<CarAcousticConfig> configs){
        return configs.stream().mapToDouble(CarAcousticConfig::secondaryDamperNsPerM).average().orElse(28_000);
    }
    /** Compressible ideal-gas orifice flow, including the choked-flow branch. */
    private static double compressibleMassFlow(double upstreamPa,double downstreamPa,double areaM2,double cd){
        if(areaM2<=0||upstreamPa<=downstreamPa||upstreamPa<=0)return 0;
        final double gamma=1.4,gasR=287.05,temperature=293.15;
        double ratio=downstreamPa/upstreamPa;
        double critical=Math.pow(2/(gamma+1),gamma/(gamma-1));
        double factor;
        if(ratio<=critical){
            factor=Math.sqrt(gamma/(gasR*temperature))*Math.pow(2/(gamma+1),(gamma+1)/(2*(gamma-1)));
        }else{
            double term=Math.pow(ratio,2/gamma)-Math.pow(ratio,(gamma+1)/gamma);
            factor=Math.sqrt(Math.max(0,2*gamma/(gasR*temperature*(gamma-1))*term));
        }
        return cd*areaM2*upstreamPa*factor;
    }
    private static double spatialNoiseAt(double distance,long seed,double spacing){
        double coordinate=distance/spacing; long left=(long)Math.floor(coordinate); double fraction=coordinate-left;
        double a=noiseAt(left,seed), b=noiseAt(left+1,seed);
        // Smooth interpolation avoids sample-rate-shaped white noise while retaining track-local roughness.
        double blend=fraction*fraction*(3.0-2.0*fraction);
        return a+(b-a)*blend;
    }
    private static double noiseAt(long index,long seed){long x=(index+1)*0x9E3779B97F4A7C15L^seed;x^=x>>>30;x*=0xBF58476D1CE4E5B9L;x^=x>>>27;x*=0x94D049BB133111EBL;x^=x>>>31;return ((x>>>40)/(double)(1L<<24))*2.0-1.0;}
    private static double clamp(double x){return Math.max(0,Math.min(1,x));}
    private static double clampRange(double x,double lo,double hi){return Math.max(lo,Math.min(hi,x));}
    private static double smoothstep(double a,double b,double x){double q=clamp((x-a)/(b-a));return q*q*(3-2*q);}
    private static final class Resonator{
        double c,r2,g;double y1,y2,prev;
        final int rate;final double q;
        Resonator(double f,double q,int rate){this.rate=rate;this.q=q;retune(f);}
        void retune(double f){double bounded=Math.max(20,Math.min(rate*.44,f));
            double r=Math.exp(-Math.PI*bounded/(q*rate)),w=2*Math.PI*bounded/rate;
            c=2*r*Math.cos(w);r2=r*r;g=2*(1-r);}
        double step(double x){double dx=x-prev;prev=x;double y=g*dx+c*y1-r2*y2;y2=y1;y1=y;return y;}
    }
    public static byte[] littleEndian(short[] samples){ByteBuffer b=ByteBuffer.allocate(samples.length*2).order(ByteOrder.LITTLE_ENDIAN);for(short s:samples)b.putShort(s);return b.array();}
}
