package dev.oyama.mtr4physics.sound;

import org.lwjgl.BufferUtils;
import org.lwjgl.openal.AL;
import org.lwjgl.openal.AL10;
import java.nio.ShortBuffer;
import java.util.EnumMap;
import java.util.Map;

/** Client-thread OpenAL playback of freshly synthesized, vehicle-positioned PCM frames. */
public final class ClientPcmAudioEngine {
 private static final Map<PhysicalPcmSynthesizer.Channel,Integer> SOURCES=new EnumMap<>(PhysicalPcmSynthesizer.Channel.class);
 private static final Map<PhysicalPcmSynthesizer.Channel,Integer> BUFFERS=new EnumMap<>(PhysicalPcmSynthesizer.Channel.class);
 private static long lastFrameNanos;
 private static boolean warned;
 private ClientPcmAudioEngine(){}
 public static void tick(PhysicalPcmSynthesizer.State state,double x,double y,double z,double gain){
  long now=System.nanoTime();if(now-lastFrameNanos<100_000_000L)return;lastFrameNanos=now;
  try{
   if(AL.getCapabilities()==null)return;
   for(var channel:PhysicalPcmSynthesizer.Channel.values()){
    short[] samples=PhysicalPcmSynthesizer.render(channel,state,22050,2205,0);
    ShortBuffer data=BufferUtils.createShortBuffer(samples.length);data.put(samples).flip();
    int buffer=AL10.alGenBuffers();AL10.alBufferData(buffer,AL10.AL_FORMAT_MONO16,data,22050);
    int source=SOURCES.computeIfAbsent(channel,k->AL10.alGenSources());
    Integer old=BUFFERS.put(channel,buffer);if(old!=null)AL10.alDeleteBuffers(old);
    AL10.alSourceStop(source);AL10.alSourcei(source,AL10.AL_BUFFER,buffer);
    AL10.alSource3f(source,AL10.AL_POSITION,(float)x,(float)y,(float)z);
    AL10.alSourcef(source,AL10.AL_GAIN,(float)Math.max(0,Math.min(1,gain)));
    AL10.alSourcef(source,AL10.AL_REFERENCE_DISTANCE,8f);AL10.alSourcef(source,AL10.AL_MAX_DISTANCE,64f);
    AL10.alSourcePlay(source);
   }
  }catch(Throwable error){if(!warned){warned=true;System.err.println("[MTR4-Physics] PCM playback unavailable: "+error);}}
 }
 public static void stopAll(){try{for(int source:SOURCES.values()){AL10.alSourceStop(source);AL10.alDeleteSources(source);}for(int buffer:BUFFERS.values())AL10.alDeleteBuffers(buffer);}catch(Throwable ignored){}SOURCES.clear();BUFFERS.clear();lastFrameNanos=0;}
}