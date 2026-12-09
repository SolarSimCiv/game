package net.notaglitch.SolarSim;
public class FogRunner {
  static int charted(SimView v){ int n=0; for (Galaxy.StarSys s: v.galaxy.systems) if (v.charted(s)) n++; return n; }
  static void run(FogTest p) throws Exception {
    SimView v=p.v; CivView.tradersOn=false; CivView.flaresOn=false; CivView.starEventsOn=false;
    p.shot("fog_create");
    v.cSeed=7919*4; v.cDirty=true; p.tap(519); p.frames(5); p.tap(CivView.C_TUT_SKIP); v.selected=null; p.frames(1);
    CivView c=v.civView; Civ civ=v.civ; Galaxy g=v.galaxy;
    p.log("FOG fog="+civ.fog+" sensor range="+civ.sensorRange()+" charted at start="+charted(v)+" of "+g.systems.size());
    v.openGalaxy(); p.frames(2);
    p.log("FOG after opening map charted="+charted(v));
    // nearest uncharted system and nearest charted neighbour
    Galaxy.StarSys home=v.currentSystem, unk=null, kn=null; double bu=1e9, bk=1e9;
    for (Galaxy.StarSys s: g.systems){ if (s==home||s.merged) continue; double d=Math.hypot(s.x-home.x,s.y-home.y); if (!v.charted(s) && d<bu){bu=d;unk=s;} if (v.charted(s) && d<bk){bk=d;kn=s;} }
    int[] wm=new int[]{-1}; for (int i=0;i<g.wormA.length;i++) if (v.charted(g.systems.get(g.wormA[i]))||v.charted(g.systems.get(g.wormB[i]))) wm[0]=i;
    p.log("FOG wormholes shown on map: "+(wm[0]>=0?"some":"none yet")+" of "+g.wormA.length);
    v.gSel=unk; v.toastText.clear(); p.frames(2); p.shot("fog_map_unknown");
    v.gSel=kn; p.frames(2); p.shot("fog_map_known");
    // the Life only filter and Surprise only use charted worlds
    int lifeK=0; for (Galaxy.StarSys s: g.systems) if (s.habitable && v.charted(s)) lifeK++;
    p.log("FOG living worlds charted="+lifeK+" of "+g.habitableCount);
    // a telescope array charts far more
    Galaxy.StarSys hs=home;
    int moons=0; for (Galaxy.Planet pl: hs.planets) for (Galaxy.Moon mo: pl.moons.subList(0, Math.min(1, pl.moons.size()))) { if (moons<3) { Civ.Colony col=new Civ.Colony(); col.sys=hs.index; col.body=mo.name; col.ptype=4; col.moon=true; col.scope=true; col.settled=false; civ.colonies.add(col); moons++; } }
    int before=charted(v); c.refreshSeen();
    p.log("FOG telescope bases on "+moons+" moons: charted "+before+" -> "+charted(v)+" (observatories="+civ.observatories()+")");
    // save / load keeps the chart
    Civ re=Civ.load(civ.save()); p.log("FOG save/load: fog="+re.fog+" seen="+re.seen.size()+" (was "+civ.seen.size()+")");
    Civ old=Civ.load(civ.save().replaceAll("fog\\t1\\n","").replaceAll("seen[^\\n]*\\n","")); p.log("FOG an older save without fog: fog="+old.fog);
    v.galaxyOpen=false; p.frames(1);
  }
}
