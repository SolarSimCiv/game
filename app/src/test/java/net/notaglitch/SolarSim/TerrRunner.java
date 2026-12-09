package net.notaglitch.SolarSim;
public class TerrRunner {
  static void run(TerrTest p) throws Exception {
    SimView v=p.v; CivView.tradersOn=false; CivView.flaresOn=false; CivView.starEventsOn=false; CivView.collisionsOn=false;
    v.cSeed=7919*4; v.cDirty=true; p.tap(519); p.frames(5); p.tap(CivView.C_TUT_SKIP); v.selected=null; p.frames(1);
    CivView c=v.civView; Civ civ=v.civ; Galaxy g=v.galaxy;
    v.paused=false; v.speedIdx=6; p.fast(300);
    civ.fog=false;
    Galaxy.StarSys A=g.systems.get(civ.homeSys);
    // a few colonies of ours near home
    java.util.ArrayList<Galaxy.StarSys> near=new java.util.ArrayList<>(g.systems.subList(0,g.base()));
    final Galaxy.StarSys H=A; near.sort((x,y)->Double.compare(Math.hypot(x.hx-H.hx,x.hy-H.hy),Math.hypot(y.hx-H.hx,y.hy-H.hy)));
    int added=0; for (Galaxy.StarSys s: near){ if (s==A || s.planets.isEmpty() || s.kind>=7) continue; boolean riv=false; for (Civ.RCol rc: civ.rcols) if (rc.sys==s.index) riv=true; if (riv) continue; Civ.Colony col=new Civ.Colony(); col.sys=s.index; col.body=s.planets.get(0).name; col.pop=50; col.settled=true; civ.colonies.add(col); if (++added>=4) break; }
    for (Civ.Rival r: civ.rivals) r.met=true;
    p.log("rivals="+civ.rivals.size()+" rcols="+civ.rcols.size()+" colonies="+civ.colonies.size());
    v.openGalaxy(); p.frames(3); v.gSel=null;
    v.gcx=A.hx; v.gcy=A.hy; v.gzoom=Math.min(1080,2340)/260.0; p.frames(3); p.shot("terr_home");
    v.gzoom=Math.min(1080,2340)/700.0; p.frames(3); p.shot("terr_wide");
    // the nearest rival home
    Civ.Rival best=null; double bd=1e9; for (Civ.Rival r: civ.rivals){ Galaxy.StarSys s=g.systems.get(r.homeSys); double d=Math.hypot(s.hx-A.hx,s.hy-A.hy); if (d<bd){bd=d;best=r;} }
    if (best!=null){ Galaxy.StarSys s=g.systems.get(best.homeSys); v.gcx=s.hx; v.gcy=s.hy; v.gzoom=Math.min(1080,2340)/220.0; p.frames(3); p.shot("terr_rival"); }
    // kilonova on the map
    Galaxy.StarSys kn=near.get(6); v.gcx=kn.hx; v.gcy=kn.hy; v.gzoom=Math.min(1080,2340)/300.0;
    c.galBlast(kn.index, 0xFFFFD27A, 0xFFB57BFF, 70, 50f, 45, 22);
    int[] at={30,120,400,1200}; int done=0; for (int f: at){ p.frames(f-done); done=f; p.shot("kilo_"+f); }
  }
}
