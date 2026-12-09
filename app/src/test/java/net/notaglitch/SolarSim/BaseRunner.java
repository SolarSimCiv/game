package net.notaglitch.SolarSim;
import java.util.*;
public class BaseRunner { static void run(BaseTest p) throws Exception {
  CivView.flaresOn=false; CivView.tradersOn=false; CivView.sistersOn=false;
  SimView v = p.v; v.cSeed=7919*4; v.cDirty=true; p.tap(519); p.frames(5); p.tap(CivView.C_TUT_SKIP); v.selected=null; p.frames(1);
  int unstable=0;
  for (int k=0; k<24; k++) {
    int seed = k==0 ? 7919*4 : 1000+k*7717;
    if (k>0) { v.openCreate(); v.cSeed=seed; v.cDirty=true; v.createGalaxy(); p.frames(3); if (v.civ.tutStep>=0) p.tap(CivView.C_TUT_SKIP); v.selected=null; }
    CivView c=v.civView; Civ civ=v.civ; Galaxy.StarSys home=v.galaxy.systems.get(civ.homeSys);
    c.computeHill(); LinkedHashMap<String,String> want=new LinkedHashMap<>();
    for (Body b: v.bodies) { if (b.star||b.debris||b.craft!=0) continue; Body h=c.hostOf(b); want.put(b.name,h==null?"-":h.name); }
    v.civ=null; c.civ=null; v.speedIdx=10; v.paused=false; v.galaxyOpen=false;
    for (int f=0; f<800; f++) v.draw(new android.graphics.Canvas(p.b));
    v.civ=civ; c.civ=civ; v.speedIdx=3; c.computeHill();
    StringBuilder bad=new StringBuilder();
    HashSet<String> alive=new HashSet<>(); for (Body b: v.bodies) if (b.alive) alive.add(b.name); for (String nm: want.keySet()) if (!alive.contains(nm)) bad.append(nm).append(" LOST ");
    for (Body b: v.bodies) { if (b.star||b.debris||b.craft!=0||!b.alive) continue; Body h=c.hostOf(b); String hn=h==null?"-":h.name; String w=want.get(b.name); if (w!=null && !w.equals(hn)) bad.append(b.name).append(":").append(w).append("->").append(hn).append(" "); }
    if (bad.length()>0) unstable++;
    p.log(String.format("BASE %2d %-14s %s", k, home.name, bad.length()==0?"stable":bad.toString()));
  }
  p.log("BASE unstable="+unstable);
}}
