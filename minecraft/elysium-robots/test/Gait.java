package dev.elysium.robots;
import net.fabricmc.api.ModInitializer; import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.minecraft.world.phys.*; import org.joml.*; import java.util.*;
/** One walker's legs at a stand, a walk, a trot and a charge: speed, bob, sway, tilt, feet up, and how far standing feet slide. */
public class Gait implements ModInitializer {
 Rig r; int t; Stance st; double yaw0; static final double[] GO={0,1.0,3.4,9,0}; static final int LEN=140;
 double sv,svv,lo,hi,sway,tilt,slide,up,n,turn; Vec3[] was=new Vec3[4]; boolean[] stood=new boolean[4]; StringBuilder tr=new StringBuilder();
 public void onInitialize(){ Rig.register(); ServerTickEvents.START_SERVER_TICK.register(s->{ t++; var l=s.overworld();
  if(t==5) s.getCommands().performPrefixedCommand(s.createCommandSourceStack(),"forceload add -16 -16 32 200");
  if(t==61) s.getCommands().performPrefixedCommand(s.createCommandSourceStack(),"tick sprint 900"); double g=-60; int end=60+GO.length*LEN;
  if(t<60) return; if(t>end+3){s.halt(false);return;} if(t>end)return;
  if(t==60){ List<Rig.Leg> legs=new ArrayList<>(); for(int i=0;i<4;i++){int sd=i%2==0?1:-1; double z=i<2?1.1:-1.1; var L=new Rig.Leg(new Vector3d(1.05*sd,-.25,z),2.0,2.4); L.goal.set(.5+2.3*sd,g+.17,.5+1.8*z/1.1); L.goalWas.set(L.goal); legs.add(L);}
   r=new Rig(l,new Vec3(0.5,g+2.3,0.5),0,new Vector3d(1.45,.9,1.85),12,legs);
   Stance.Foot[] f=new Stance.Foot[4]; for(int i=0;i<4;i++){int sd=i%2==0?1:-1; f[i]=new Stance.Foot(2.3*sd,(i<2?1.8:-1.8),(i/2+(sd>0?0:1))%2);} st=new Stance(f,1.1,.8,2.4,8); st.heavy=true;}
  int k=java.lang.Math.min((t-60)/LEN,GO.length-1), in=(t-60)%LEN; if(in==0&&t>60) out((t-60)/LEN-1);
  r.tick(); Vec3 p=r.at(), v=r.speed(); 
  st.wish=new Vec3(0,0,GO[k]/20);
  st.tick(l,new Vec3(p.x,g,p.z),r.facing(),new Vec3(v.x/20,0,v.z/20),2.3,0,q->{});
  for(int i=0;i<4;i++){var L=r.legs.get(i); L.goalWas.set(L.goal); var q=st.feet[i].tip; L.goal.set(q.x,q.y+.17,q.z); L.planted=st.feet[i].planted(); L.load=st.feet[i].load;}
  r.height=g+2.3; r.go.set(0,0,GO[k]); r.grip=k==3?1.8:1;
  if(in>40||k==4){ if(n==0){lo=9;hi=-9;sv=svv=sway=tilt=slide=up=0;} n++; sv+=v.z; svv+=v.z*v.z; lo=java.lang.Math.min(lo,p.y-g); hi=java.lang.Math.max(hi,p.y-g); sway=java.lang.Math.max(sway,java.lang.Math.abs(p.x-.5)); tilt=java.lang.Math.max(tilt,r.tilt()); }
  for(int i=0;i<4;i++){ Vec3 a=r.legs.get(i).ankle(); a=r.legs.get(i).shown(r)[1]; if(n>0){ if(!r.legs.get(i).planted) up++; else if(was[i]!=null&&stood[i]) slide+=a.subtract(was[i]).horizontalDistance(); } was[i]=a; stood[i]=r.legs.get(i).planted; }
  if((k==1&&in>60&&in<130)||(k==2&&in>60&&in<100)) tr.append(String.format("%.2f/%.1f/%d ",p.y-g,v.z,(int)Arrays.stream(st.feet).filter(f->!f.planted()).count()));
  if(t==end){ System.out.println("[trial] y/speed/up "+tr); r.remove(); }
 });}
 void out(int k){ System.out.printf("[trial] want %.1f: speed %.2f ripple %.2f | height %.2f-%.2f | off line %.2f | tilt %.2f | feet up %.2f | slide %.3f/tick%n",GO[k],sv/n,java.lang.Math.sqrt(java.lang.Math.max(0,svv/n-sv*sv/n/n)),lo,hi,sway,tilt,up/n,slide/n); n=0; }
}
