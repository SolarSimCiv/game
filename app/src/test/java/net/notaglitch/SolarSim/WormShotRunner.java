package net.notaglitch.SolarSim;
public class WormShotRunner {
  static void run(WormShot p) throws Exception {
    SimView v=p.v; CivView.tradersOn=false; CivView.flaresOn=false; CivView.starEventsOn=false; CivView.collisionsOn=false;
    v.cSeed=7919*4; v.cDirty=true; p.tap(519); p.frames(5); p.tap(CivView.C_TUT_SKIP); v.selected=null; p.frames(1);
    Civ civ=v.civ; Galaxy g=v.galaxy; civ.fog=false;
    v.openGalaxy(); p.frames(3); v.gSel=null;
    v.gcx=0; v.gcy=0; v.gzoom=Math.min(1080,2340)/2300.0; p.frames(3); p.shot("worm_gal");
    Galaxy.StarSys a=g.systems.get(g.wormA[0]); v.gSel=a; v.gcx=a.hx; v.gcy=a.hy; v.gzoom=Math.min(1080,2340)/500.0; p.frames(3); p.shot("worm_gal_sel");
    v.gSel=null;
    v.galaxyOpen=false; v.enterSystem(a); p.frames(5); v.updateWormBody();
    Body w=v.wormBody; v.follow=false; v.camX=w.x; v.camY=w.y; v.zoom=Math.max(v.zoom, 60*v.dp/w.r/2); v.selected=null; p.frames(3); p.shot("worm_sys");
    v.zoom=v.zoom*0.3; p.frames(3); p.shot("worm_sys_far");
  }
}
