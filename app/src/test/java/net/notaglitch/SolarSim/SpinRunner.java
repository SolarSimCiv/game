package net.notaglitch.SolarSim;
public class SpinRunner {
  static boolean trial(SpinCheck p, boolean inward) {
    SimView v=p.v;
    Body pl=new Body("TestWorld", 5000, 0, 0, 0, 2.0, 0xFF88AAFF, false);
    Body fr=new Body("Shard", 0, 0, 0, 0, 0.02, 0xFFAAAAAA, false);
    fr.debris=true;
    pl.group=fr.group=v.nextGroup++; pl.age=fr.age=0;
    double off=(pl.r+fr.r)*0.5; // clearly overlapping
    pl.x=5000; pl.y=0; fr.x=pl.x+off; fr.y=0;
    pl.vx=0; pl.vy=1; fr.vx=inward ? -0.3 : 0.3; fr.vy=1;
    v.bodies.add(pl); v.bodies.add(fr);
    v.handleCollisions();
    boolean merged=!fr.alive || !pl.alive;
    v.bodies.remove(pl); v.bodies.remove(fr);
    return merged;
  }
  static void run(SpinCheck p) throws Exception {
    p.log("falling-back fragment merged="+trial(p,true)+" (want true)");
    p.log("outgoing fragment merged="+trial(p,false)+" (want false)");
  }
}
