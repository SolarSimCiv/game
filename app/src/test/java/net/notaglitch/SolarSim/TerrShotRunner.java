package net.notaglitch.SolarSim;
public class TerrShotRunner {
  static void run(TerrShot p) throws Exception {
    SimView v=p.v; CivView.tradersOn=false; CivView.flaresOn=false; CivView.starEventsOn=false;
    v.cSeed=7919*4; v.cStars=1000; v.cDirty=true; p.tap(519); p.frames(5); p.tap(CivView.C_TUT_SKIP); v.selected=null; p.frames(1);
    CivView c=v.civView; Civ civ=v.civ; Galaxy g=v.galaxy; civ.fog=false;
    for (Civ.Rival r: civ.rivals) r.met=true;
    // a few more of your own worlds along the lanes
    int[] jf=g.jumpsFrom(civ.homeSys); int added=0;
    for (Galaxy.StarSys s: g.systems) if (s.hz<0 && jf[s.index]>0 && jf[s.index]<=3 && added<7) { Civ.Colony col=new Civ.Colony(); col.sys=s.index; col.body=s.name+" b"; col.pop=5; col.settled=true; civ.colonies.add(col); added++; }
    // a rival right next door, to see a shared border
    Civ.Rival r0=civ.rivals.get(0);
    int nr=0; for (Galaxy.StarSys s: g.systems) if (s.hz<0 && jf[s.index]>=4 && jf[s.index]<=5 && nr<5) { Civ.RCol rc=new Civ.RCol(); rc.rival=r0.id; rc.sys=s.index; rc.body=s.name+" c"; rc.pop=50; civ.rcols.add(rc); nr++; }
    Civ.CraftRec rb=new Civ.CraftRec(); rb.sys=civ.homeSys; rb.kind=Civ.K_STARBASE; rb.name="Starbase H"; rb.orbit=true; rb.host=g.systems.get(civ.homeSys).name; rb.staff=30; civ.crafts.add(rb);
    v.openGalaxy(); v.gSel=null; p.frames(2);
    long t0=System.currentTimeMillis(); c.terrKey=null; c.buildTerritories(); p.log("BUILD ms "+(System.currentTimeMillis()-t0)+" civs "+c.terrPaths.size());
    v.gzoom=v.gzoom*0.5; p.frames(2); p.shot("terr_wide");
    Galaxy.StarSys h=g.systems.get(civ.homeSys);
    v.gzoom=0.9; v.gcx=v.rX(h.x,h.y); v.gcy=v.rY(h.x,h.y); p.frames(2); p.shot("terr_home");
    v.gzoom=2.2; p.frames(2); p.shot("terr_close");
  }
}
