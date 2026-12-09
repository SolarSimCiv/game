package net.notaglitch.SolarSim;
import java.util.*;
public class SisterRunner { static void run(SisterTest p) throws Exception {
  CivView.flaresOn=false; CivView.tradersOn=false;
  SimView v = p.v; v.cSeed=7919*4; v.cDirty=true; p.tap(519); p.frames(5); p.tap(CivView.C_TUT_SKIP); v.selected=null; p.frames(1);
  int[] cases=new int[3]; int[] tagCount=new int[20]; int unstable=0; int N=Integer.getInteger("sisN", 24);
  for (int k=0; k<N; k++) {
    int seed = k==0 ? 7919*4 : 1000+k*7717;
    if (k>0) { v.openCreate(); v.cSeed=seed; v.cDirty=true; v.createGalaxy(); p.frames(3); if (v.civ.tutStep>=0) p.tap(CivView.C_TUT_SKIP); v.selected=null; }
    CivView c=v.civView; Civ civ=v.civ;
    Galaxy.StarSys home=v.galaxy.systems.get(civ.homeSys);
    Galaxy fresh=new Galaxy(v.galaxy.name, v.galaxy.seed, v.galaxy.type, v.galaxy.systems.size(), v.galaxy.habPct, v.galaxy.lanes);
    Galaxy.StarSys fh=fresh.systems.get(civ.homeSys);
    Galaxy.Planet sis=CivView.sisterOf(home), hp=null; for (Galaxy.Planet pl: home.planets) if (pl.name.equals(civ.homeBody)) hp=pl;
    String orig="NEW"; int cs=2; for (Galaxy.Planet pl: fh.planets) if (pl.name.equals(sis.name)) { orig="was type "+pl.type; cs=(pl.type==2||pl.type==3)?0:1; }
    cases[cs]++; tagCount[sis.tag]++;
    StringBuilder pls=new StringBuilder(); for (Galaxy.Planet pl: home.planets) pls.append(pl.name.substring(pl.name.length()-1)).append(":t").append(pl.type).append("@").append(String.format("%.0f",pl.a)).append(" ");
    // stability
    c.computeHill(); LinkedHashMap<String,String> want=new LinkedHashMap<>();
    for (Body b: v.bodies) { if (b.star||b.debris||b.craft!=0) continue; Body h=c.hostOf(b); want.put(b.name,h==null?"-":h.name); }
    double t0=v.simTime; v.civ=null; c.civ=null; v.speedIdx=10; v.paused=false; v.galaxyOpen=false;
    for (int f=0; f<800; f++) v.draw(new android.graphics.Canvas(p.b));
    v.civ=civ; c.civ=civ; v.speedIdx=3; c.computeHill();
    StringBuilder bad=new StringBuilder();
    for (Body b: v.bodies) { if (b.star||b.debris||b.craft!=0) continue; Body h=c.hostOf(b); String hn=h==null?"-":h.name; String w=want.get(b.name); if (w!=null && !w.equals(hn)) bad.append(b.name).append(":").append(w).append("->").append(hn).append(" "); if (!b.alive) bad.append(b.name).append(" DEAD "); }
    HashSet<String> alive=new HashSet<>(); for (Body b: v.bodies) if (b.alive) alive.add(b.name); for (String nm: want.keySet()) if (!alive.contains(nm)) bad.append(nm).append(" LOST ");
    if (bad.length()>0) unstable++;
    p.log("SIS moons "+k+" home="+hp.moons.size()); p.log(String.format("SIS %2d %-12s %-14s sister %s t%d %s a/home=%.2f %s | %s| %.0f days: %s", k, home.name, Galaxy.KIND_NAMES[home.kind], sis.name, sis.type, Galaxy.TAG_NAMES[sis.tag], sis.a/hp.a, orig, pls, (v.simTime-t0)/SimView.DAY, bad.length()==0?"stable":bad.toString()));
    if (k==0) { Body sb=c.find(sis.name); v.selected=sb; p.frames(2); p.shot("90_sister_panel"); v.selected=null;
      String blk=c.dropBlock(sb, Civ.P_SETTLE); p.log("SIS settle block on sister: "+blk);
      Body moon=null; for (Body b: v.bodies) if (b.moon&&b.craft==0){moon=b;break;}
      Civ.Colony mk=new Civ.Colony(); mk.sys=civ.homeSys; mk.body=moon.name; mk.ptype=moon.ptype; mk.moon=true; mk.settled=true; mk.pop=20; mk.sysName="x"; civ.colonies.add(mk); civ.checkGoals();
      p.log("SIS moon settled -> goal 'second planet' = "+civ.goals[3]);
      Civ.Colony sk=new Civ.Colony(); sk.sys=civ.homeSys; sk.body=sis.name; sk.ptype=sis.type; sk.moon=false; sk.settled=true; sk.pop=20; sk.sysName="x"; civ.colonies.add(sk); civ.checkGoals();
      p.log("SIS sister settled -> goal = "+civ.goals[3]);
      // effect: compare with untagged
      civ.tick(1, new Civ.Deposits(){ public double[] of(Civ.Colony cc){ return v.civView.deposits(cc.sys,cc.body,cc.ptype);} });
      p.log(String.format("SIS sister colony net: cr %.2f food %.2f metal %.2f fuel %.2f sci %.2f cap %.0f", sk.net[0], sk.net[1], sk.net[2], sk.net[3], sk.net[5], sk.cap));
      civ.colonies.remove(mk); civ.colonies.remove(sk);
      // old save without the sister body: drop it, save, reload
      sb.alive=false; v.bodies.remove(sb); v.saveGame(); int slot=v.currentSlot; v.loadSlot(slot); p.frames(3);
      p.log("SIS reload old-style save: sister body back = "+(v.civView.find(sis.name)!=null)+" type="+(v.civView.find(sis.name)!=null?v.civView.find(sis.name).ptype:-1));
      v.selected=null; v.follow=false; p.frames(2); p.shot("91_home_with_sister");
    }
  }
  p.log("SIS cases: tagged existing="+cases[0]+" converted rocky="+cases[1]+" new planet="+cases[2]+"; unstable systems="+unstable);
  StringBuilder tc=new StringBuilder(); for (int t: Galaxy.SISTER_TAGS) tc.append(Galaxy.TAG_NAMES[t]).append("=").append(tagCount[t]).append(" "); p.log("SIS tags: "+tc);
}}
