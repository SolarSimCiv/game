package net.notaglitch.SolarSim;
public class TrailRunner {
  static void run(TrailTest p) throws Exception {
    SimView v=p.v; CivView.tradersOn=false; CivView.flaresOn=false; CivView.starEventsOn=false;
    v.cSeed=7919*4; v.cDirty=true; p.tap(519); p.frames(5); p.tap(CivView.C_TUT_SKIP); v.selected=null; p.frames(1);
    CivView c=v.civView; Body home=c.find(v.civ.homeBody);
    v.trails=true; v.paused=false; v.speedIdx=6; p.fast(900);
    v.follow=false; v.paused=true;
    // look along the trail just behind the planet, zoomed right in
    int n=home.trailCount; int q=(home.trailHead-6+Body.TRAIL)%Body.TRAIL;
    v.camX=home.trail[q*2]; v.camY=home.trail[q*2+1]; v.zoom=60; p.frames(2); p.shot("trail_zoom");
    v.zoom=8; v.camX=home.x; v.camY=home.y; p.frames(2); p.shot("trail_mid");
    p.log("trail points="+n);
  }
}
