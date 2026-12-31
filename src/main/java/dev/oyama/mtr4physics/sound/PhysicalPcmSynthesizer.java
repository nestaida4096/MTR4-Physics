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
            List<CarAcousticConfig> carAcoustics, double lineVoltageV, double motorCurrentA) {
        public State(double speedMps, double wheelRadiusM, double jointSpacingM,
                double brakePressurePa, double brakePressureRatePaS,
                double compressorPressurePa, double compressorFlowM3s,
                double lateralDisplacementM, double lateralVelocityMps,
                double lateralAccelerationMps2, double curveRadiusM,
                double normalForceN, double friction, double branchFactor,
                List<CarAcousticConfig> carAcoustics) {
            this(speedMps, wheelRadiusM, jointSpacingM, brakePressurePa, brakePressureRatePaS,
                    compressorPressurePa, compressorFlowM3s, lateralDisplacementM, lateralVelocityMps,
                    lateralAccelerationMps2, curveRadiusM, normalForceN, friction, branchFactor,
                    carAcoustics, 0, 0);
        }
        public State(double speedMps, double wheelRadiusM, double jointSpacingM,
                double brakePressurePa, double brakePressureRatePaS,
                double compressorPressurePa, double compressorFlowM3s,
                double lateralDisplacementM, double lateralVelocityMps,
                double lateralAccelerationMps2, double curveRadiusM,
                double normalForceN, double friction, double branchFactor) {
            this(speedMps, wheelRadiusM, jointSpacingM, brakePressurePa, brakePressureRatePaS,
                    compressorPressurePa, compressorFlowM3s, lateralDisplacementM, lateralVelocityMps,
                    lateralAccelerationMps2, curveRadiusM, normalForceN, friction, branchFactor,
                    List.of(CarAcousticConfig.defaults()), 0, 0);
        }
        public State {
            carAcoustics = carAcoustics == null || carAcoustics.isEmpty()
                    ? List.of(CarAcousticConfig.defaults()) : List.copyOf(carAcoustics);
            double[] v = {speedMps,wheelRadiusM,jointSpacingM,brakePressurePa,brakePressureRatePaS,
                    compressorPressurePa,compressorFlowM3s,lateralDisplacementM,lateralVelocityMps,
                    lateralAccelerationMps2,curveRadiusM,normalForceN,friction,branchFactor,
                    lineVoltageV,motorCurrentA};
            for (double x : v) if (!Double.isFinite(x)) throw new IllegalArgumentException("non-finite physical state");
            if (speedMps < 0 || wheelRadiusM <= 0 || jointSpacingM <= 0 || brakePressurePa < 0
                    || compressorPressurePa < 0 || compressorFlowM3s < 0 || curveRadiusM <= 0
                    || normalForceN < 0 || friction < 0 || branchFactor < 0 || branchFactor > 1
                    || lineVoltageV < 0)
                throw new IllegalArgumentException("invalid physical state");
        }
    }
    public enum Channel { ROLLING, RAIL_JOINT, COMPRESSOR, BRAKE_AIR, SUSPENSION, FLANGE, MOTOR }
    public record Metrics(double rms, double peak, double activeRatio, int zeroCrossings) {}
    public record SpectralMetrics(double lowBandRatio, double midBandRatio,
            double highBandRatio, double centroidHz) {}
    /** Hann-windowed Goertzel analysis averaged over 1024-sample blocks. */
    public static SpectralMetrics analyzeSpectrum(short[] samples,int sampleRate){
        final int n=1024,hop=512;
        double low=0,mid=0,high=0,total=0,weighted=0;
        int blocks=0;
        for(int start=0;start+n<=samples.length;start+=hop){
            double blockTotal=0;
            for(int k=1;k<n/2;k++){
                double omega=2*Math.PI*k/n,coeff=2*Math.cos(omega),s1=0,s2=0;
                for(int j=0;j<n;j++){
                    double window=.5-.5*Math.cos(2*Math.PI*j/(n-1));
                    double value=(samples[start+j]/32768.0)*window;
                    double s0=value+coeff*s1-s2;s2=s1;s1=s0;
                }
                double power=Math.max(0,s1*s1+s2*s2-coeff*s1*s2);
                double hz=k*(double)sampleRate/n;
                blockTotal+=power;weighted+=hz*power;
                if(hz>=80&&hz<300)low+=power;
                else if(hz>=300&&hz<1000)mid+=power;
                else if(hz>=1000&&hz<5000)high+=power;
            }
            total+=blockTotal;blocks++;
        }
        if(blocks==0||total<=1e-20)return new SpectralMetrics(0,0,0,0);
        return new SpectralMetrics(low/total,mid/total,high/total,weighted/total);
    }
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
        Resonator compressorBody=new Resonator(72+compressorHz*.42,5.2,rate);
        Resonator compressorCasing=new Resonator(185+compressorHz*.85,3.2,rate);
        Resonator brakePipe=new Resonator(230+Math.min(240,Math.sqrt(pneumaticMassFlow)*1100),3.0,rate);
        Resonator brakeValve=new Resonator(520+Math.min(650,pneumaticMassFlow*1800),2.6,rate);
        double suspensionBase=clampRange(16+Math.abs(s.lateralAccelerationMps2())*1.8
                +Math.abs(s.lateralVelocityMps())*7,14,48);
        // Separate low-frequency bogie/body modes from measured-reference structural modes.
        Resonator[] suspensionModes={new Resonator(18+speedNorm*5,2.8,rate),
                new Resonator(31+speedNorm*8,3.2,rate),
                new Resonator(54+speedNorm*9,4.8,rate),
                new Resonator(118+speedNorm*14,5.2,rate),
                new Resonator(441+speedNorm*18,4.2,rate),
                new Resonator(528+speedNorm*22,4.5,rate),
                new Resonator(592+speedNorm*25,4.0,rate)};
        double bogieZ=0,bogieV=0,bodyZ=0,bodyV=0;
        double bogieMass=meanBogieMass(s.carAcoustics());
        double bodyMass=Math.max(10_000.0,s.normalForceN()/9.80665/s.carAcoustics().size());
        double primaryK=meanPrimarySpring(s.carAcoustics()),primaryC=meanPrimaryDamper(s.carAcoustics());
        double secondaryK=meanSecondarySpring(s.carAcoustics()),secondaryC=meanSecondaryDamper(s.carAcoustics());
        double previousTrackZ=0;
        // Tunnel reference recording is dominated by a broad 200-300 Hz metallic friction band.
        // Keep the principal contact modes in the low-mid range; speed and creepage move them only modestly.
        double flangeBase=clampRange(218+wheelHz*2.2+creepage*95,205,390);
        double[] flangeBaseModes={flangeBase,clampRange(flangeBase*1.19,245,470),
                clampRange(flangeBase*1.78,360,760),clampRange(flangeBase*2.85,620,1250),
                clampRange(flangeBase*4.15,850,1900)};
        Resonator[] flangeModes={new Resonator(flangeBase,1.15,rate),
                new Resonator(flangeBaseModes[1],1.3,rate),
                new Resonator(flangeBaseModes[2],1.55,rate),
                new Resonator(flangeBaseModes[3],1.8,rate),
                new Resonator(flangeBaseModes[4],2.0,rate)};
        // Motor excitation follows electrical current, not net vehicle acceleration.
        // Ignore numerical leakage around zero so grade and running resistance alone
        // cannot keep a motor tone active.
        double motorLoad=clamp(Math.max(0, Math.abs(s.motorCurrentA()) - 1.0)/899.0);
        double motorVoltage=clamp(s.lineVoltageV()/1500.0);
        double motorFundamentalHz=clampRange(4.0+speed*7.8,4,480);
        double motorCarrierHz=clampRange(650+motorVoltage*420,500,1400);
        Resonator motorFundamental=new Resonator(motorFundamentalHz,5.0,rate);
        Resonator motorCarrier=new Resonator(motorCarrierHz,2.5,rate);
        double rollLow=0,rollMid=0,brakeLow=0,compressorLow=0;
        double previousFlangeForce=0,previousFlangeTexture=0,flangeLowpass=0;
        double flangeLowpassAlpha=1.0-Math.exp(-2.0*Math.PI*1900.0/rate);
        int[] flangeReflectionSamples={(int)(rate*.031),(int)(rate*.047),(int)(rate*.079),(int)(rate*.113)};
        double[] flangeReflectionGains={.48,.28,.16,.08};
        double[] flangeDelay=new double[flangeReflectionSamples[3]+1];
        double suspensionRoughLow=0,suspensionRoughMid=0;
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
                    // Rail rolling noise is dominated by rail/wheel structural response and sleeper-passing
                    // excitation, not a broadband tyre-like hiss.
                    double sleeperPass=speed/.60;
                    double sleeperPhase=2*Math.PI*sleeperPass*t;
                    double supportPulse=Math.pow(Math.max(0,Math.sin(sleeperPhase)),8);
                    v=.018*railDrive+.095*rollRail.step(railDrive*.65+supportPulse*.22)
                            +.038*rollWheel.step(wheelDrive*.55+supportPulse*.12)
                            +.075*rollSleeper.step(sleeperDrive*.35+supportPulse*.42);
                    v+=.006*wheelLoad*Math.sqrt(speed/20.0)
                            *(Math.sin(2*Math.PI*wheelHz*8*t)+.35*Math.sin(2*Math.PI*wheelHz*16*t));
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
                        double rpmJitter=1.0+.006*noiseAt(i/128,0xC04FL);
                        double instantaneousHz=compressorHz*rpmJitter;
                        compressorPhase+=instantaneousHz*dt;
                        double shaft=2*Math.PI*compressorPhase;
                        double gear=Math.sin(shaft)+.24*Math.sin(2*shaft+.28)
                                +.075*Math.sin(3*shaft+.65)+.025*Math.sin(4*shaft+.9);
                        double mechanicalNoise=noiseAt(i,0xC04F2L);
                        compressorLow+=.025*(mechanicalNoise-compressorLow);
                        double broadband=(mechanicalNoise-compressorLow)*(.025+.055*compressorLoad);
                        double drive=gear*(.30+.24*compressorLoad)*loadRipple+broadband;
                        v=.36*compressorBody.step(drive)
                                +.075*compressorCasing.step(drive*.42)
                                +.045*gear*compressorLoad*loadRipple
                                +.006*broadband;
                    }
                }
                case BRAKE_AIR -> {
                    if(brakeFlow>1e-5){
                        double pneumaticNoise=noiseAt(i,0xB4A1L);
                        brakeLow+=.16*(pneumaticNoise-brakeLow);
                        // Keep the reference flow above typical small-valve flow so that valve-area
                        // changes remain audible instead of both cases saturating at the same ceiling.
                        double flowRatio=Math.max(0,pneumaticMassFlow)/.12;
                        double flowScale=Math.sqrt(Math.min(1,flowRatio));
                        double turbulent=(pneumaticNoise-brakeLow)*flowScale;
                        // Flow and valve opening independently control loudness and resonant pitch.
                        double flowPitch=Math.sqrt(Math.min(1,flowRatio));
                        brakePipe.retune(180+520*flowPitch);
                        brakeValve.retune(360+1500*flowPitch);
                        double flowGain=flowScale*(.12+.88*valveOpening);
                        // Retain a direct turbulent-flow component so modest valve openings remain audible;
                        // pipe and valve resonances add coloration rather than carrying the entire signal.
                        v=flowGain*(.42*turbulent+.28*brakePipe.step(turbulent)
                                +.16*brakeValve.step(turbulent*.55));
                    }
                }
                case SUSPENSION -> {
                    double accel=s.lateralAccelerationMps2();
                    // Track roughness is a spatially sampled broadband input. Its temporal rate follows vehicle speed,
                    // so a stationary vehicle does not acquire artificial rolling excitation.
                    double roughnessSample=0;
                    int roughnessSources=0;
                    for(int car=0;car<s.carAcoustics().size();car++){
                        for(double bogieCentre:s.carAcoustics().get(car).bogieCentersM()){
                            double x=distance+car*20.0+bogieCentre;
                            double profile=.34*Math.sin(2*Math.PI*x/.60)
                                    +.24*Math.sin(2*Math.PI*x/.31+.7)
                                    +.16*Math.sin(2*Math.PI*x/.14+1.4)
                                    +.26*spatialNoiseAt(x,0x51A7L+car,.045);
                            roughnessSample+=profile;
                            roughnessSources++;
                        }
                    }
                    roughnessSample/=Math.max(1,roughnessSources);
                    double trackZ=roughnessSample*.00042;
                    double trackV=(trackZ-previousTrackZ)/dt; previousTrackZ=trackZ;
                    suspensionRoughLow+=.035*(roughnessSample-suspensionRoughLow);
                    suspensionRoughMid+=.18*(roughnessSample-suspensionRoughMid);
                    double trackRoughness=(roughnessSample-suspensionRoughLow)*.72
                            +(suspensionRoughLow-suspensionRoughMid)*.28;
                    double roughnessDrive=trackRoughness*Math.sqrt(speed/20.0)*wheelLoad;
                    // Two-stage vertical suspension: wheel/track -> bogie frame -> car body.
                    double primaryForce=primaryK*(trackZ-bogieZ)+primaryC*(trackV-bogieV);
                    double secondaryForce=secondaryK*(bogieZ-bodyZ)+secondaryC*(bogieV-bodyV);
                    double bogieA=(primaryForce-secondaryForce)/bogieMass;
                    double bodyA=secondaryForce/bodyMass;
                    bogieV+=bogieA*dt; bogieZ+=bogieV*dt;
                    bodyV+=bodyA*dt; bodyZ+=bodyV*dt;
                    // Excite damped body/bogie modes with filtered track input and measured lateral motion.
                    double bodyInput=accel*.32+s.lateralVelocityMps()*1.8+s.lateralDisplacementM()*9;
                    // Transmitted primary/secondary suspension acceleration drives the
                    // structural modes directly. The acceleration normalization keeps the
                    // 400-600 Hz body/bogie resonances audible without adding broadband hiss.
                    double structuralAcceleration=bogieA*1.8+bodyA*3.2;
                    double modalInput=bodyInput*.32+roughnessDrive*.24+structuralAcceleration;
                    // Rail/fastener impacts also excite higher structural modes through the
                    // transmitted track velocity. This remains tied to spatial track input,
                    // rather than injecting an unrelated broadband noise source.
                    double structuralInput=trackV*1.35+bogieA*1.25+bodyA*2.1;
                    double response=0;
                    double[] modeBase={18+speedNorm*5,31+speedNorm*8,54+speedNorm*9,
                            118+speedNorm*14,441+speedNorm*18,528+speedNorm*22,592+speedNorm*25};
                    for(int k=0;k<suspensionModes.length;k++){
                        suspensionModes[k].retune(modeBase[k]+Math.min(24,Math.abs(bogieA)*.012
                                +Math.abs(bodyA)*.018));
                        double modeWeight=k<2?.72:(k<4?.68:1.05);
                        double modeInput=k<4?modalInput/(1.0+k*.28)
                                :modalInput*.22+structuralInput;
                        response+=modeWeight*suspensionModes[k].step(modeInput);
                    }
                    v=.62*response+.24*(bogieA*.018+bodyA*.055);
                }
                case FLANGE -> {
                    if(squeal>.001){
                        // Contact excitation follows creepage, a Stribeck-like friction law and
                        // wheel/rail microtexture, rather than independent per-sample random noise.
                        double texture=.62*spatialNoiseAt(distance,0xF1A6E5L,.0018)
                                +.38*spatialNoiseAt(distance,0xF1A6E6L,.00073);
                        double textureRate=(texture-previousFlangeTexture)/dt;
                        previousFlangeTexture=texture;
                        double slipSpeed=Math.abs(creepage)*(1.0+.12*texture);
                        double muStatic=Math.max(s.friction(),.04);
                        double muKinetic=muStatic*.72;
                        double muDynamic=muKinetic+(muStatic-muKinetic)
                                *Math.exp(-slipSpeed/.055)+.018*texture;
                        double contactLoad=s.normalForceN()*(1.0+.10*texture);
                        double frictionForce=muDynamic*contactLoad*Math.tanh(creepage/.045);
                        double frictionPower=Math.abs(frictionForce*creepage);
                        double frictionDrive=clamp(frictionPower/1_800.0);
                        double forceVariation=(frictionForce-previousFlangeForce)
                                /Math.max(1.0,s.normalForceN());
                        previousFlangeForce=frictionForce;
                        double contactExcitation=clampRange(forceVariation*135.0
                                +textureRate*.000018,-1.0,1.0);
                        double speedShift=1.0+Math.min(.12,speedNorm*.08+Math.abs(creepage)*.025);
                        double metallic=0;
                        double[] weights={1.0,.72,.46,.22,.09};
                        for(int k=0;k<flangeModes.length;k++){
                            double modalDrift=1.0+speedShift*.012
                                    +.008*Math.sin(2*Math.PI*(.22+k*.09)*t+k*.61);
                            flangeModes[k].retune(flangeBaseModes[k]*modalDrift);
                            metallic+=weights[k]*flangeModes[k].step(contactExcitation);
                        }
                        double envelope=squeal*(.30+.70*frictionDrive)*Math.sqrt(Math.max(0,wheelLoad));
                        double rawMetal=envelope*(.72*metallic+.035*contactExcitation);
                        flangeLowpass+=flangeLowpassAlpha*(rawMetal-flangeLowpass);
                        int write=i%flangeDelay.length;
                        flangeDelay[write]=flangeLowpass;
                        double reflected=0;
                        for(int k=0;k<flangeReflectionSamples.length;k++){
                            int read=(write-flangeReflectionSamples[k]+flangeDelay.length)%flangeDelay.length;
                            reflected+=flangeReflectionGains[k]*flangeDelay[read];
                        }
                        v=.78*flangeLowpass+.22*reflected;
                    }
                }
                case MOTOR -> {
                    if (motorLoad > 0.001 && motorVoltage > 0.001) {
                        double electricalPhase = 2 * Math.PI * motorFundamentalHz * t;
                        double carrierPhase = 2 * Math.PI * motorCarrierHz * t
                                + 0.18 * Math.sin(electricalPhase);
                        double torqueWave = Math.sin(electricalPhase)
                                + 0.24 * Math.sin(2 * electricalPhase)
                                + 0.07 * Math.sin(3 * electricalPhase);
                        double pwmWave = Math.sin(carrierPhase)
                                * (0.35 + 0.65 * Math.abs(Math.sin(electricalPhase)));
                        double regenDirection = s.motorCurrentA() < 0 ? -1 : 1;
                        v = motorVoltage * Math.sqrt(motorLoad) * (
                                0.42 * motorFundamental.step(torqueWave * regenDirection)
                                + 0.075 * motorCarrier.step(pwmWave)
                                + 0.035 * torqueWave);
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
