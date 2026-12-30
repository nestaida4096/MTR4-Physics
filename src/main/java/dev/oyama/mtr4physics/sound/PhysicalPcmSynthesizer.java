package dev.oyama.mtr4physics.sound;
import java.nio.ByteBuffer;import java.nio.ByteOrder;
/** PCM synthesis for non-traction sounds derived from wheel/rail, pneumatic and suspension states. */
public final class PhysicalPcmSynthesizer {
 public record State(double speedMps,double wheelRadiusM,double jointSpacingM,double brakePressurePa,double brakePressureRatePaS,double compressorPressurePa,double compressorFlowM3s,double lateralDisplacementM,double lateralVelocityMps,double lateralAccelerationMps2,double curveRadiusM,double normalForceN,double friction,double branchFactor){
  public State{double[]v={speedMps,wheelRadiusM,jointSpacingM,brakePressurePa,brakePressureRatePaS,compressorPressurePa,compressorFlowM3s,lateralDisplacementM,lateralVelocityMps,lateralAccelerationMps2,curveRadiusM,normalForceN,friction,branchFactor};for(double x:v)if(!Double.isFinite(x))throw new IllegalArgumentException("non-finite physical state");if(speedMps<0||wheelRadiusM<=0||jointSpacingM<=0||brakePressurePa<0||compressorPressurePa<0||curveRadiusM<=0||normalForceN<0||friction<0||branchFactor<0||branchFactor>1)throw new IllegalArgumentException("invalid physical state");}
 }
 public enum Channel{ROLLING,RAIL_JOINT,COMPRESSOR,BRAKE_AIR,SUSPENSION,FLANGE}
 private PhysicalPcmSynthesizer(){}
 public static short[] render(Channel c,State s,int rate,int frames,double phase0){if(rate<8000||rate>192000||frames<1)throw new IllegalArgumentException("invalid PCM format");short[]out=new short[frames];double wheelHz=s.speedMps()/s.wheelRadiusM()/(2*Math.PI),passHz=s.speedMps()/s.jointSpacingM(),airV=Math.sqrt(2*s.compressorPressurePa()/1.2),brakeFlow=Math.max(0,-s.brakePressureRatePaS())/100000.0,contactPower=s.friction()*s.normalForceN()*s.speedMps();
  for(int i=0;i<frames;i++){double t=i/(double)rate,v;switch(c){
   case ROLLING->v=.018*Math.sqrt(s.normalForceN())*(Math.sin(2*Math.PI*wheelHz*12*t)+.24*Math.sin(2*Math.PI*wheelHz*37*t));
   case RAIL_JOINT->{double period=1/Math.max(.01,passHz),q=t%period,dt=Math.min(q,period-q),load=Math.sqrt(s.normalForceN());double ordinary=Math.exp(-dt*42)*load*.0007*(Math.sin(2*Math.PI*110*t)+.3*Math.sin(2*Math.PI*420*t));double burst=0;if(q<.105&&s.branchFactor()>0){double[] offsets={0,.019,.043,.071};double[] weights={1,.72,.54,.38};for(int k=0;k<offsets.length;k++){double age=q-offsets[k];if(age>=0){double env=Math.exp(-age*(58+k*11));double f1=155+k*83,f2=390+k*137;burst+=weights[k]*env*(Math.sin(2*Math.PI*f1*t)+.42*Math.sin(2*Math.PI*f2*t)+.16*Math.sin(2*Math.PI*(f2*1.73)*t));}}}v=ordinary+load*.00042*s.branchFactor()*burst;}
   case COMPRESSOR->{double shaft=Math.max(.5,s.compressorFlowM3s()*900),ratio=1+s.compressorPressurePa()/101325.0;v=.00003*s.compressorPressurePa()*Math.log(ratio)*(Math.sin(2*Math.PI*shaft*t)+.22*Math.sin(4*Math.PI*shaft*t));}
   case BRAKE_AIR->{double flow=Math.sqrt(brakeFlow),turb=Math.sin(2*Math.PI*(700+18*airV)*t)+.35*Math.sin(2*Math.PI*(1300+31*airV)*t);v=flow*turb*Math.min(1,brakeFlow*3);}
   case SUSPENSION->v=(.16*s.lateralAccelerationMps2()+2.2*s.lateralVelocityMps()+8*s.lateralDisplacementM())*Math.exp(-t*(.3+Math.abs(s.lateralVelocityMps())));
   case FLANGE->{double curvature=1/s.curveRadiusM(),f=500+7000*Math.sqrt(curvature),amp=Math.sqrt(contactPower)*curvature*s.friction()*.0007;v=amp*(Math.sin(2*Math.PI*f*t)+.18*Math.sin(2*Math.PI*f*2.03*t));}
   default->throw new IllegalStateException();}
   out[i]=(short)Math.round(Math.tanh(v)*32767);
  }return out;
 }
 public static byte[] littleEndian(short[]a){ByteBuffer b=ByteBuffer.allocate(a.length*2).order(ByteOrder.LITTLE_ENDIAN);for(short x:a)b.putShort(x);return b.array();}
}