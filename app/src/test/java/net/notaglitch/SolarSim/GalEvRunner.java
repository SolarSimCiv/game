package net.notaglitch.SolarSim;
public class GalEvRunner {
  static void run(GalEvTest p) throws Exception {
    SimView v=p.v; CivView.tradersOn=false; CivView.flaresOn=false; CivView.starEventsOn=false;
    v.cSeed=7919*4; v.cDirty=true; p.tap(519); p.frames(5); p.tap(CivView.C_TUT_SKIP); v.selected=null; p.frames(1);
    CivView c=v.civView; Galaxy g=v.galaxy;
    p.log("galaxy type="+Galaxy.TYPE_NAMES[g.type]+" arms twist>0");
    // rotation: a star's screen angle over time (y down: positive = clockwise on screen)
    v.openGalaxy(); p.frames(2); v.gSel=null; v.gcx=0; v.gcy=0; v.gzoom=Math.min(1080,2340)*0.40/g.extent(); v.toastText.clear();
    Galaxy.StarSys far=null; for (Galaxy.StarSys s: g.systems) if (far==null || Math.hypot(s.x,s.y)>Math.hypot(far.x,far.y)) far=s;
    double a0=Math.atan2(v.rY(far.x,far.y), v.rX(far.x,far.y)); double t0=v.galTime; v.galTime+=70080*0.05; v.updGalRot(); double a1=Math.atan2(v.rY(far.x,far.y), v.rX(far.x,far.y));
    p.log("rotation: screen angle change "+Math.toDegrees(a1-a0)+" deg (arms wind toward +angle outward, so rotation must be negative)"); v.galTime=t0; v.updGalRot();
    p.frames(2);
    // events far from home, seen on the map
    Galaxy.StarSys a=g.systems.get((v.civ.homeSys+40)%g.systems.size()), b=g.systems.get((v.civ.homeSys+80)%g.systems.size()), d=g.systems.get((v.civ.homeSys+120)%g.systems.size());
    c.galGlow(a.index, 0xFFCFE6FF, 70, 30f, false);
    c.galGlow(b.index, 0xFFB48CFF, 26, 12f, true);
    c.flare(d, 2.5, true);
    v.civ.novae.put(g.systems.get((v.civ.homeSys+160)%g.systems.size()).index, 20.0);
    p.newsDismiss();
    p.frames(40); p.shot("gal_events");
    p.fast(600); p.frames(1); p.shot("gal_events_10s");
    p.log("glows left after 10s="+c.galGlows.size());
  }
}
