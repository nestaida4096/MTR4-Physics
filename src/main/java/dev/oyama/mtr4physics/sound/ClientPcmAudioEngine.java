package dev.oyama.mtr4physics.sound;

import org.lwjgl.BufferUtils;
import org.lwjgl.openal.AL;
import org.lwjgl.openal.AL10;
import java.nio.ShortBuffer;
import java.util.EnumMap;
import java.util.Map;

/** Client-thread OpenAL playback with continuous synthesis phase and per-channel diagnostics. */
public final class ClientPcmAudioEngine {
    private static final Map<PhysicalPcmSynthesizer.Channel,Integer> SOURCES=new EnumMap<>(PhysicalPcmSynthesizer.Channel.class);
    private static final Map<PhysicalPcmSynthesizer.Channel,Integer> BUFFERS=new EnumMap<>(PhysicalPcmSynthesizer.Channel.class);
    private static final Map<PhysicalPcmSynthesizer.Channel,Double> GAINS=new EnumMap<>(PhysicalPcmSynthesizer.Channel.class);
    private static long lastFrameNanos,lastDiagnosticNanos;
    private static double synthesisTimeSeconds;
    private static boolean warned;
    static {
        GAINS.put(PhysicalPcmSynthesizer.Channel.ROLLING,.25);
        GAINS.put(PhysicalPcmSynthesizer.Channel.RAIL_JOINT,.62);
        GAINS.put(PhysicalPcmSynthesizer.Channel.COMPRESSOR,.42);
        GAINS.put(PhysicalPcmSynthesizer.Channel.BRAKE_AIR,.48);
        GAINS.put(PhysicalPcmSynthesizer.Channel.SUSPENSION,.52);
        GAINS.put(PhysicalPcmSynthesizer.Channel.FLANGE,.38);
    }
    private ClientPcmAudioEngine(){}
    public static void tick(PhysicalPcmSynthesizer.State state,double x,double y,double z,double gain){
        long now=System.nanoTime();
        if(lastFrameNanos!=0&&now-lastFrameNanos<90_000_000L)return;
        double elapsed=lastFrameNanos==0?.1:Math.max(.02,Math.min(.25,(now-lastFrameNanos)/1_000_000_000.0));
        lastFrameNanos=now;
        try{
            if(AL.getCapabilities()==null)return;
            for(var channel:PhysicalPcmSynthesizer.Channel.values()){
                short[] samples=PhysicalPcmSynthesizer.render(channel,state,22050,2205,synthesisTimeSeconds);
                var metrics=PhysicalPcmSynthesizer.measure(samples);
                ShortBuffer data=BufferUtils.createShortBuffer(samples.length);data.put(samples).flip();
                int buffer=AL10.alGenBuffers();AL10.alBufferData(buffer,AL10.AL_FORMAT_MONO16,data,22050);
                int source=SOURCES.computeIfAbsent(channel,k->AL10.alGenSources());
                Integer old=BUFFERS.put(channel,buffer);
                AL10.alSourceStop(source);
                AL10.alSourcei(source,AL10.AL_BUFFER,buffer);
                AL10.alSource3f(source,AL10.AL_POSITION,(float)x,(float)y,(float)z);
                AL10.alSourcef(source,AL10.AL_GAIN,(float)(Math.max(0,Math.min(1,gain))*GAINS.get(channel)));
                AL10.alSourcef(source,AL10.AL_REFERENCE_DISTANCE,8f);
                AL10.alSourcef(source,AL10.AL_MAX_DISTANCE,64f);
                AL10.alSourcePlay(source);
                if(old!=null)AL10.alDeleteBuffers(old);
                if(metrics.rms()<0.00015 && now-lastDiagnosticNanos>5_000_000_000L){
                    System.err.println("[MTR4-Physics] PCM low-level channel="+channel+" rms="+metrics.rms()
                            +" peak="+metrics.peak()+" active="+metrics.activeRatio());
                    lastDiagnosticNanos=now;
                }
            }
            synthesisTimeSeconds+=elapsed;
        }catch(Throwable error){
            if(!warned){warned=true;System.err.println("[MTR4-Physics] PCM playback unavailable: "+error);}
        }
    }
    public static void stopAll(){
        try{for(int source:SOURCES.values()){AL10.alSourceStop(source);AL10.alDeleteSources(source);}
            for(int buffer:BUFFERS.values())AL10.alDeleteBuffers(buffer);
        }catch(Throwable ignored){}
        SOURCES.clear();BUFFERS.clear();lastFrameNanos=0;lastDiagnosticNanos=0;synthesisTimeSeconds=0;
    }
}
