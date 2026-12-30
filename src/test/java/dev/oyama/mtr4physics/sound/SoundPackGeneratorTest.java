package dev.oyama.mtr4physics.sound;
import org.junit.jupiter.api.Test;import org.junit.jupiter.api.io.TempDir;import java.nio.file.*;import static org.junit.jupiter.api.Assertions.*;
class SoundPackGeneratorTest{
 @TempDir Path dir;
 private PhysicalPcmSynthesizer.State s(double v){return new PhysicalPcmSynthesizer.State(v,.43,25,300000,-10000,700000,.003,.01,.02,1,150,60000,.3,0);}
 @Test void exportsSixValidPcmFiles()throws Exception{var f=SoundPackGenerator.generatePack(dir,s(15),22050,.25);assertEquals(6,f.size());assertFalse(Files.exists(dir.resolve("motor.wav")));for(Path p:f){byte[]b=Files.readAllBytes(p);assertEquals("RIFF",new String(b,0,4));assertEquals("WAVE",new String(b,8,4));assertEquals(b.length-44,(b[40]&255)|((b[41]&255)<<8)|((b[42]&255)<<16)|((b[43]&255)<<24));}}
 @Test void waveformDependsOnPhysicalSpeed(){var a=PhysicalPcmSynthesizer.render(PhysicalPcmSynthesizer.Channel.ROLLING,s(5),22050,2048,0);var b=PhysicalPcmSynthesizer.render(PhysicalPcmSynthesizer.Channel.ROLLING,s(25),22050,2048,0);assertFalse(java.util.Arrays.equals(a,b));}
 @Test void turnoutAddsMultiImpactJointSignature(){var plain=new PhysicalPcmSynthesizer.State(18,.43,25,300000,-10000,700000,.003,.01,.02,1,150,60000,.3,0);var turnout=new PhysicalPcmSynthesizer.State(18,.43,25,300000,-10000,700000,.003,.01,.02,1,150,60000,.3,1);var a=PhysicalPcmSynthesizer.render(PhysicalPcmSynthesizer.Channel.RAIL_JOINT,plain,22050,4096,0);var b=PhysicalPcmSynthesizer.render(PhysicalPcmSynthesizer.Channel.RAIL_JOINT,turnout,22050,4096,0);assertFalse(java.util.Arrays.equals(a,b));}
 @Test void rejectsInvalidState(){assertThrows(IllegalArgumentException.class,()->s(-1));}
}