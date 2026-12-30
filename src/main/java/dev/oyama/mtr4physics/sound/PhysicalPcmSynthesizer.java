package dev.oyama.mtr4physics.sound;
import java.nio.ByteBuffer;import java.nio.ByteOrder;
/** Deterministic PCM from instantaneous electromechanical, pneumatic and wheel/rail state. */
public final class PhysicalPcmSynthesizer {
 public record State(double speedMps,double motorTorqueNm,double motorCurrentA,double electricalHz,double wheelRadiusM,double gearRatio,double jointSpacingM,double brakePressurePa,double brakePressureRatePaS,double compressorPressurePa,double compressorFlowM3s,double lateralDisplacementM,double lateralVelocityMps,double lateralAccelerationMps2,double curveRadiusM,double normalForceN,double friction){
  public State{double[]v={speedMps,motorTorqueNm,motorCurrentA,electricalHz,wheelRadiusM,gearRatio,jointSpacingM,brakePressurePa,brakePressureRatePaS,compressorPressurePa,compressorFlowM3s,lateralDisplacementM,lateralVelocityMps,lateralAccelerationMps2,curveRadiusM,normalForceN,friction};for(double x:v)if(!Double.isFinite(x))throw new IllegalArgumentException("non-finite physical state");if(speedMps<0||wheelRadiusM<=0||gearRatio<=0||jointSpacingM<=0||brakePressurePa<0||compressorPressurePa<0||curveRadiusM<=0||normalForceN<0||friction<0)throw new IllegalArgumentException("invalid physical state");}
 }
 public enum Channel{MOTOR,ROLLING,RAIL_JOINT,COMPRESSOR,BRAKE_AIR,SUSPENSION,FLANGE}
 private PhysicalPcmSynthesizer(){}
 public static short[] render(Channel c,State s,int rate,int frames,double phase0){if(rate<8000||rate>192000||frames<1)throw new IllegalArgumentException("invalid PCM format");short[]out=new short[frames];double wheelHz=s.speedMps()/s.wheelRadiusM()/(2*Math.PI);double passHz=s.speedMps()/s.jointSpacingM();double airV=Math.sqrt(2*s.compressorPressurePa()/1.2);double brakeFlow=Math.max(0,-s.brakePressureRatePaS())/100000.0;double contactPower=s.friction()*s.normalForceN()*s.speedMps();
  for(int i=0;i<frames;i++){double t=i/(double)rate,v;switch(c){
   case MOTOR->{double f=Math.max(0,s.electricalHz()),p=phase0+2*Math.PI*f*t;double radial=s.motorTorqueNm()/Math.max(.05,s.wheelRadiusM());v=(radial*.000012+s.motorCurrentA()*.0008)*(Math.sin(p)+.28*Math.sin(2*p)+.09*Math.sin(6*p));}
   case ROLLING->{v=.018*Math.sqrt(s.normalForceN())*(Math.sin(2*Math.PI*wheelHz*12*t)+.24*Math.sin(2*Math.PI*wheelHz*37*t));}
   case RAIL_JOINT->{double period=1/Math.max(.01,passHz),q=t%period,dt=Math.min(q,period-q);v=Math.exp(-dt*42)*Math.sqrt(s.normalForceN())*.0007*(Math.sin(2*Math.PI*110*t)+.3*Math.sin(2*Math.PI*420*t));}
   case COMPRESSOR->{double shaft=Math.max(.5,s.compressorFlowM3s()*900),ratio=1+s.compressorPressurePa()/101325.0;v=.00003*s.compressorPressurePa()*Math.log(ratio)*(Math.sin(2*Math.PI*shaft*t)+.22*Math.sin(4*Math.PI*shaft*t));}
   case BRAKE_AIR->{double flow=Math.sqrt(brakeFlow),turb=Math.sin(2*Math.PI*(700+18*airV)*t)+.35*Math.sin(2*Math.PI*(1300+31*airV)*t);v=flow*turb*Math.min(1,brakeFlow*3);}
   case SUSPENSION->{v=(.16*s.lateralAccelerationMps2()+2.2*s.lateralVelocityMps()+8*s.lateralDisplacementM())*Math.exp(-t*(.3+Math.abs(s.lateralVelocityMps())));}
   case FLANGE->{double curvature=1/s.curveRadiusM(),f=500+7000*Math.sqrt(curvature),amp=Math.sqrt(contactPower)*curvature*s.friction()*.0007;v=amp*(Math.sin(2*Math.PI*f*t)+.18*Math.sin(2*Math.PI*f*2.03*t));}
   default->throw new IllegalStateException();}
   out[i]=(short)Math.round(Math.tanh(v)*32767);
  }return out;
 }
 public static byte[] littleEndian(short[]a){ByteBuffer b=ByteBuffer.allocate(a.length*2).order(ByteOrder.LITTLE_ENDIAN);for(short x:a)b.putShort(x);return b.array();}
}