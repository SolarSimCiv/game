package net.notaglitch.SolarSim;
public class BigRunner {
  static void run(BigShot p) throws Exception {
    SimView v=p.v; CivView.tradersOn=false; CivView.flaresOn=false;
    int n=Integer.parseInt(System.getProperty("big.n","2000"));
    v.cSeed=7919*4; v.cStars=n; v.cDirty=true; long t0=System.currentTimeMillis(); p.tap(519); p.log("create "+n+" took "+(System.currentTimeMillis()-t0)+"ms stars="+v.galaxy.systems.size());
    p.frames(5); p.tap(CivView.C_TUT_SKIP); v.selected=null; p.frames(1);
    t0=System.currentTimeMillis(); p.frames(30); p.log("system view 30 frames "+(System.currentTimeMillis()-t0)+"ms");
    v.paused=false; v.speedIdx=6; t0=System.currentTimeMillis(); p.fast(300); p.log("system fast 300 frames "+(System.currentTimeMillis()-t0)+"ms day="+v.civ.day);
    v.openGalaxy(); p.frames(2); v.gSel=null;
    t0=System.currentTimeMillis(); p.frames(30); p.log("galaxy map 30 frames (zoomed) "+(System.currentTimeMillis()-t0)+"ms");
    v.gzoom=Math.min(1080,2340)*0.46/(1000.0*v.galaxy.scale); v.gcx=0; v.gcy=0; p.frames(1);
    t0=System.currentTimeMillis(); p.frames(30); p.log("galaxy map 30 frames (whole) "+(System.currentTimeMillis()-t0)+"ms");
    p.shot("big_"+n);
    v.galaxyOpen=false; t0=System.currentTimeMillis(); v.saveGame(); p.log("save "+(System.currentTimeMillis()-t0)+"ms galState "+v.galState().length()+" civ "+v.civ.save().length());
  }
}
