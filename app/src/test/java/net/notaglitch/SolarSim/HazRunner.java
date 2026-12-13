package net.notaglitch.SolarSim;
public class HazRunner {
  static void run(HazTest p) throws Exception {
    SimView v=p.v; CivView.tradersOn=false; CivView.flaresOn=false; CivView.starEventsOn=false;
    v.cSeed=7919*4; v.cStars=1000; v.cDirty=true; p.tap(519); p.frames(5); p.tap(CivView.C_TUT_SKIP); v.selected=null; p.frames(1);
    CivView c=v.civView; Civ civ=v.civ; Galaxy g=v.galaxy;
    p.log("GALAXY gen="+g.gen+" stars="+g.systems.size()+" haz="+g.hazCount+" pct="+g.hazPct+" lanesArg="+g.lanesArg);
    Civ.Deposits dep=new Civ.Deposits(){ public double[] of(Civ.Colony cc){ return c.deposits(cc.sys,cc.body,cc.ptype);} };
    for (int t: new int[]{Civ.T_AGE1, Civ.T_AGE2, Civ.T_STATION, Civ.T_LAB, Civ.T_SHIPYARD, Civ.T_STARBASE, Civ.T_SURVEY, Civ.T_HARDENED}) civ.tech[t]=true;
    for (int i=0;i<Civ.NRES;i++) civ.res[i]+=50000;
    Civ.CraftRec rb=new Civ.CraftRec(); rb.sys=civ.homeSys; rb.kind=Civ.K_STARBASE; rb.name="Starbase H"; rb.orbit=true; rb.host=g.systems.get(civ.homeSys).name; rb.staff=30; civ.crafts.add(rb);
    v.openGalaxy(); p.frames(3);
    v.gSel=null; p.frames(1); p.shot("hz_map_wide");
    p.tap(Hub.C_HUB_HAZ_OPEN); p.frames(2); p.shot("hz_menu");
    p.tap(Hub.C_HUB_HAZ+0); p.frames(2);
    Galaxy.StarSys s=v.gSel; p.log("SELECTED "+(s==null?null:s.name+" hz="+s.hz));
    p.shot("hz_card_notech");
    civ.tech[Civ.T_HZNAV]=true; p.frames(2);
    // nearest reachable non-magnetar
    Galaxy.StarSys tgt=null; for (Galaxy.StarSys q: Hazard.list(civ,g)) { if (Hazard.why(civ,g,q,false)==null) { tgt=q; break; } }
    p.log("TARGET "+tgt.name+" "+Hazard.NAMES[tgt.hz]+" days="+Hazard.days(civ,g,g.systems.get(civ.homeSys),tgt));
    v.gSel=tgt; p.frames(2); p.shot("hz_card");
    for (Galaxy.StarSys q: Hazard.list(civ,g)) if (q.hz==Hazard.MAGNETAR) { p.log("MAGNETAR "+q.name+" why="+Hazard.why(civ,g,q,false)); break; }
    int blocked=0, ok=0; for (Galaxy.StarSys q: Hazard.list(civ,g)) { String w=Hazard.why(civ,g,q,false); if (w==null) ok++; else if (w.startsWith("Blocked")) blocked++; }
    p.log("REACH ok="+ok+" blocked="+blocked);
    v.gSel=tgt; p.frames(1);
    p.tap(CivView.C_HZ_SURVEY);
    p.tap(CivView.C_HZ_RIG); // refused: not charted / no tech
    int guard=0; while (!civ.hzCharted.contains(tgt.index) && guard++<600) { civ.tick(1, dep); if (civ.transit.isEmpty()) { p.tap(CivView.C_HZ_SURVEY); } }
    for (String e: civ.events) if (e.contains("Hardened")||e.contains("charted")) p.log("EV "+e);
    p.log("CHARTED "+civ.hzCharted.contains(tgt.index)+" after "+guard+" ticks canView="+c.canView(tgt));
    civ.tech[Civ.T_HZMINE]=true; p.frames(1);
    double m0=civ.res[Civ.METAL];
    for (int i=0;i<4;i++) p.tap(CivView.C_HZ_RIG);
    p.log("RIGS in transit "+civ.transit.size());
    for (int d=0; d<400; d++) civ.tick(1, dep);
    for (String e: civ.events) if (e.contains("Rig")) p.log("EV "+e);
    p.log("RIGS working "+civ.hzRigs.size()+" yield "+Civ.hzYieldText(civ.hzYield())+" metals "+Math.round(m0)+"->"+Math.round(civ.res[Civ.METAL]));
    Civ re=Civ.load(civ.save());
    p.log("SAVE charted="+re.hzCharted+" rigs="+re.hzRigs.size()+" roll="+(re.hzRoll==civ.hzRoll));
    v.gSel=tgt; v.gzoom=3; v.gcx=v.rX(tgt.x,tgt.y); v.gcy=v.rY(tgt.x,tgt.y); p.frames(3); p.shot("hz_map_close");
    p.tap(SimView.U_GAL_TRAVEL); p.frames(30); p.shot("hz_system");
    p.log("VIEW current="+(v.currentSystem==null?null:v.currentSystem.name));
    // a magnetar's star must read as a magnetar in system view too, and its galaxy card must not clip mid-word
    Galaxy.StarSys mg=null; for (Galaxy.StarSys q: g.systems) if (q.hz==Hazard.MAGNETAR && !q.merged && q.mag!=Magnetars.HYBRID) { mg=q; break; }
    if (mg==null) { p.log("MAGCHECK no magnetar"); return; }
    v.loadSystem(mg); Body star=v.bodies.get(0); v.selected=star; p.frames(3); p.shot("hz_magnetar_star");
    String info=Lore.of(star).desc;
    boolean ok1="Magnetar".equals(star.typeName()), ok2=info.toLowerCase().contains("magnet"), ok3=star.magnetar && star.stype==2;
    p.log("MAGCHECK type="+star.typeName()+" lore="+info+" "+(ok1&&ok2&&ok3?"PASS":"FAIL"));
    if (!(ok1&&ok2&&ok3)) throw new AssertionError("magnetar shows as "+star.typeName());
    // every magnetar is one of the twenty designs, all different, and its worlds obey the star
    int fails=0; java.util.HashSet<Integer> used=new java.util.HashSet<>(); int nm=0;
    for (Galaxy.StarSys q: g.systems) if (q.hz==Hazard.MAGNETAR) { nm++;
      if (q.mag<0) { fails++; p.log("MAGFAIL no design "+q.name); }
      else if (!used.add(q.mag) && used.size()<Magnetars.N) { fails++; p.log("MAGFAIL repeat "+q.mag); }
      if (q.habitable) { fails++; p.log("MAGFAIL habitable "+q.name); }
    }
    p.log("MAGCOUNT "+nm+" designs "+used);
    // exactly one magnetar in the galaxy is the pulsar/magnetar hybrid, and its star reads as one
    Galaxy.StarSys hy=null; int nh=0;
    for (Galaxy.StarSys q: g.systems) if (q.hz==Hazard.MAGNETAR && q.mag==Magnetars.HYBRID) { nh++; hy=q; }
    if (nh!=1) { fails++; p.log("MAGFAIL hybrids "+nh); }
    if (hy!=null) {
      v.loadSystem(hy); Body hs=v.bodies.get(0); v.selected=hs; p.frames(3); p.shot("hz_hybrid_star");
      boolean h1="Pulsar-magnetar hybrid".equals(hs.typeName()), h2=hs.hybrid && hs.magnetar && hs.stype==2;
      p.log("HYBRIDCHECK "+hy.name+" type="+hs.typeName()+" "+(h1&&h2?"PASS":"FAIL"));
      if (!(h1&&h2)) fails++;
    }
    for (int k=0;k<Magnetars.N;k++) {
      mg.mag=k; Magnetars.build(mg, new java.util.Random(mg.seed));
      int worlds=mg.planets.size();
      for (Galaxy.Planet pl: mg.planets) { if (!Magnetars.allowed(pl.type)) { fails++; p.log("MAGFAIL type "+pl.type+" in "+Magnetars.TEXT[k][0]); }
        for (Galaxy.Moon mo: pl.moons) if (!Magnetars.allowed(mo.type)) { fails++; p.log("MAGFAIL moon type "+mo.type+" in "+Magnetars.TEXT[k][0]); } }
      if (mg.habitable) fails++;
      v.loadSystem(mg); p.frames(2);
      Body pb=null; for (Body bb: v.bodies) if (!bb.star) { pb=bb; break; }
      if (pb!=null && !Lore.of(pb).desc.contains("magnetar")) { fails++; p.log("MAGFAIL world lore "+Lore.of(pb).desc); }
      v.selected=null; p.frames(40); p.shot("mag_"+(k<10?"0":"")+k);
      p.log("MAGSYS "+k+" "+Magnetars.TEXT[k][0]+" worlds="+worlds+" bodies="+v.bodies.size()+" extras="+mg.extras);
    }
    // Faraday Hulls is the only tech a magnetar needs
    boolean nav=civ.tech[Civ.T_HZNAV], mine=civ.tech[Civ.T_HZMINE];
    civ.tech[Civ.T_HZNAV]=false; civ.tech[Civ.T_HZMINE]=false; civ.tech[Civ.T_FARADAY]=true;
    String w0=Hazard.why(civ,g,mg,true); p.log("MAGWHY Faraday only: "+w0);
    if (w0!=null && w0.startsWith("Needs")) { fails++; p.log("MAGFAIL Faraday alone not enough: "+w0); }
    civ.tech[Civ.T_HZNAV]=nav; civ.tech[Civ.T_HZMINE]=mine;
    // a Faraday rig hauls a late-game load, wears down in the field, and a starquake wipes out everything there
    civ.hzRigs.clear();
    for (int q=0;q<3;q++){ Civ.HzRig rr=new Civ.HzRig(); rr.mag=mg.mag; rr.type=Hazard.MAGNETAR; rr.sys=mg.index; rr.name="Mag Rig "+q; rr.days=q*300; civ.hzRigs.add(rr); }
    double[] y0=civ.hzYield(); double sum=0; for(double x: y0) sum+=x;
    p.log("MAGYIELD 3 rigs (new, 300d, 600d) "+Civ.hzYieldText(y0)+" total "+Math.round(sum));
    if (sum<300) { fails++; p.log("MAGFAIL haul too small for the late game"); }
    if (Magnetars.yieldFactor(600)>=Magnetars.yieldFactor(0)) { fails++; p.log("MAGFAIL no wear"); }
    civ.hzRigs.get(2).days=Magnetars.RIG_LIFE-0.5;
    long roll=civ.hzRoll; int quakes=0;
    for (int d=0; d<3 && civ.hzRigs.size()>0; d++) civ.tick(1, dep);
    boolean wornGone=true; for (Civ.HzRig rr: civ.hzRigs) if (rr.name.equals("Mag Rig 2")) wornGone=false;
    p.log("MAGWEAR rig 2 worn out: "+wornGone+" left "+civ.hzRigs.size()+" events "+civ.events);
    if (!wornGone) { fails++; p.log("MAGFAIL worn rig kept working"); }
    civ.magQuake(mg.index);
    p.log("MAGQUAKE left "+Hazard.rigsAt(civ,mg.index)+" · "+civ.events.get(civ.events.size()-1));
    if (Hazard.rigsAt(civ,mg.index)!=0) { fails++; p.log("MAGFAIL starquake spared rigs"); }
    // starquakes come about every QUAKE_DAYS: long enough for a rig to pay for itself many times
    double[] k=Hazard.cost(civ,mg,true); double ck=0; for(double x: k) ck+=x;
    double life=Magnetars.QUAKE_DAYS*(1-Math.exp(-Magnetars.RIG_LIFE/Magnetars.QUAKE_DAYS));
    double per=0; for(double x: Magnetars.YIELD[mg.mag]) per+=x;
    p.log("MAGPAY cost "+Math.round(ck)+" expected life "+Math.round(life)+"d haul ~"+Math.round(per*0.75*life));
    if (per*0.75*life < ck*3) { fails++; p.log("MAGFAIL weak return"); }
    // the hybrid: its haul swings and triples in a glitch, and it quakes more often, yet a rig there still pays on average
    if (hy!=null) {
      Civ.HzRig hr=new Civ.HzRig(); hr.sys=hy.index; hr.type=Hazard.MAGNETAR; hr.mag=Magnetars.HYBRID; hr.name="Rig H";
      java.util.ArrayList<Civ.HzRig> keep=new java.util.ArrayList<>(civ.hzRigs); civ.hzRigs.clear(); civ.hzRigs.add(hr);
      double d0=civ.day, lo=1e9, hi=0, gl=0, base=0; for (double x: Magnetars.YIELD[Magnetars.HYBRID]) base+=x;
      for (int d=0; d<180; d++) { civ.day=d0+d; double t=0; for (double x: civ.hzYield()) t+=x;
        lo=Math.min(lo,t); hi=Math.max(hi,t); if (Magnetars.glitch(civ.day,hy.index)) gl=Math.max(gl,t); }
      civ.day=d0; civ.hzRigs.clear(); civ.hzRigs.addAll(keep);
      p.log("HYBRIDHAUL base "+Math.round(base)+" low "+Math.round(lo)+" high "+Math.round(hi)+" glitch "+Math.round(gl));
      if (!(lo<base*0.5 && hi>base*2.5 && gl>base*2)) { fails++; p.log("MAGFAIL hybrid haul too steady"); }
      if (!(Magnetars.quakeDays(Magnetars.HYBRID)<Magnetars.QUAKE_DAYS && Magnetars.quakeDays(4)==Magnetars.QUAKE_DAYS)) { fails++; p.log("MAGFAIL hybrid quake rate"); }
      double hl=Magnetars.HYBRID_QUAKE_DAYS, hlife=hl*(1-hl/Magnetars.RIG_LIFE*(1-Math.exp(-Magnetars.RIG_LIFE/hl)));
      p.log("HYBRIDPAY expected haul ~"+Math.round(base*1.13*hlife)+" vs cost "+Math.round(ck));
      if (base*1.13*hlife < ck*3) { fails++; p.log("MAGFAIL hybrid weak return"); }
    }
    civ.tech[Civ.T_FARADAY]=true;
    String w=Hazard.why(civ,g,mg,false); p.log("MAGWHY with Faraday: "+w);
    if ("Needs Faraday Hulls".equals(w)) fails++;
    civ.tech[Civ.T_FARADAY]=false;
    if (!"Needs Faraday Hulls".equals(Hazard.why(civ,g,mg,false))) { fails++; p.log("MAGFAIL why without "+Hazard.why(civ,g,mg,false)); }
    Civ.HzRig rig=new Civ.HzRig(); rig.mag=4; rig.type=0; rig.sys=mg.index; rig.name="Rig X"; rig.days=3; civ.hzRigs.add(rig);
    Civ re2=Civ.load(civ.save()); boolean kept=false; for (Civ.HzRig q: re2.hzRigs) if ("Rig X".equals(q.name)) kept=q.mag==4;
    if (!kept) { fails++; p.log("MAGFAIL rig design not saved"); }
    p.log("MAGTEST fails="+fails);
    if (fails>0) throw new AssertionError("magnetar fails "+fails);
  }
}
