package net.notaglitch.SolarSim;
public class NebShotRunner {
  static void run(NebShot p) throws Exception {
    SimView v=p.v; CivView.tradersOn=false; CivView.flaresOn=false; CivView.collisionsOn=false;
    v.cSeed=7919*4; v.cDirty=true; p.tap(519); p.frames(5); p.tap(CivView.C_TUT_SKIP); v.selected=null; p.frames(1);
    CivView c=v.civView; Civ civ=v.civ; Galaxy g=v.galaxy; civ.fog=false;
    Galaxy.StarSys home=g.systems.get(civ.homeSys), sn=null; double bd=1e9;
    for (Galaxy.StarSys s: g.systems) if (s.kind==3 && s.index!=civ.homeSys) { double d=Math.hypot(s.x-home.x,s.y-home.y); if (d<bd){bd=d;sn=s;} }
    p.log("supernova at "+sn.name+" kind "+sn.kind);
    c.supernova(sn.index); p.frames(2);
    civ.day+=2400; c.starBirths(); p.frames(2);
    int born=0; for (Galaxy.StarSys s: g.systems) if (s.newborn) { born++; p.log("born "+s.name+" kind "+s.kind+" of "+s.bornOf+" at d="+Math.hypot(s.x-sn.x,s.y-sn.y)); }
    p.log("births "+born+" days "+java.util.Arrays.toString(CivView.birthDays(sn)));
    v.openGalaxy(); p.frames(3); v.gSel=null; v.gcx=sn.hx; v.gcy=sn.hy; v.gzoom=Math.min(1080,2340)/260.0; p.frames(3); p.shot("neb_gal");
    v.galaxyOpen=false;
    Galaxy.StarSys nb=null; for (Galaxy.StarSys s: g.systems) if (s.newborn) { nb=s; break; }
    if (nb!=null){ v.enterSystem(nb); p.frames(30); p.shot("neb_born"); }
    // a neighbour inside the cloud
    Galaxy.StarSys in=null; for (Galaxy.StarSys s: g.systems) if (!s.newborn && s!=sn && !s.merged && Math.hypot(s.x-sn.x,s.y-sn.y)<40) { in=s; break; }
    if (in!=null){ long[] nbv=c.nebulaAt(in); p.log("neighbour "+in.name+" strength "+(nbv==null?0:nbv[2])); v.enterSystem(in); p.frames(10); p.shot("neb_in"); }
    v.enterSystem(sn); p.frames(10); p.shot("neb_remnant");
  }
}
