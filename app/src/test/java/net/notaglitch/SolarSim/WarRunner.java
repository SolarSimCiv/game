package net.notaglitch.SolarSim;
import java.util.*;
public class WarRunner {
  static String st(Civ civ, Civ.Rival r){ return String.format("war=%s agg=%s front=%s/%s siege=%.2f yourFleet=%.1f theirFleet=%.1f weary=%.2f/%.2f unrest=%.3f embargoes=%d truce=%.0f cb=%d goal=%d taken=%d claims=[%s]", r.war, r.warAgg, r.frontSys, r.frontBody, r.siege, civ.fleet, r.fleet, civ.warWeary, r.weary, civ.unrest, War.embargoes(civ), r.truce, r.warReason, r.warGoal, r.warTaken, r.claims); }
  static String sides(Civ civ){ StringBuilder b=new StringBuilder(); for (Civ.Rival o: civ.rivals) if (o.met && !o.gone) b.append(o.name).append("(sp").append(o.species).append(" mood ").append(Math.round(o.mood)).append(" stance ").append(o.stance).append(" emb ").append(Math.round(o.embargo)).append(" trade ").append(o.trade).append(") "); return b.toString(); }
  static void act(WarTest p, CivView c, Civ.Rival r, int a){ c.diploSel=r.id; c.overlay=CivView.O_DIPLO; p.v.toastText.clear(); c.diploUi(CivView.C_DIP_ACT+a); p.frames(1); p.log("ACT "+a+" -> "+String.join(" / ", p.v.toastText)+" || "+st(p.v.civ,r)); }
  static void run(WarTest p) throws Exception {
    SimView v=p.v; CivView.tradersOn=false; CivView.flaresOn=false; CivView.starEventsOn=false;
    v.cSeed=7919*4; v.cHaz=0; v.cSpecies=0; v.cDirty=true; p.tap(519); p.frames(5); p.tap(CivView.C_TUT_SKIP); v.selected=null; p.frames(5);
    CivView c=v.civView; Civ civ=v.civ; Galaxy g=v.galaxy;
    if (!civ.rivalsPlaced) Rivals.place(civ, g, c.zoner);
    Civ.Deposits dep=new Civ.Deposits(){ public double[] of(Civ.Colony cc){ return c.deposits(cc.sys,cc.body,cc.ptype);} };
    for (int d=0; d<300; d++) { civ.day+=1; Rivals.tick(civ, g, 1, c.zoner); }
    civ.tick(1, dep);
    Civ.Rival r=null; for (Civ.Rival x: civ.rivals) if (!x.gone && civ.rivalWorlds(x.id)>=2 && (r==null || civ.rivalWorlds(x.id)>civ.rivalWorlds(r.id))) r=x;
    if (r==null) r=civ.rivals.get(0);
    r.met=true; for (Civ.Rival x: civ.rivals) x.met=true; c.newsQ.clear();
    int kk=0; for (Civ.Rival x: civ.rivals) if (x!=r) { x.mood = new double[]{60, 10, -20, 40}[kk%4]; x.base=x.mood; if (kk%4==0) x.trade=true; kk++; }
    p.log("BEFORE "+sides(civ));
    for (int cb=0; cb<War.NCB; cb++) p.log("REASON "+War.CB_NAME[cb]+": "+War.reasonBlock(civ,r,cb)+" preview "+War.previewText(War.preview(civ,r,cb)));
    p.log("RIVAL "+r.full()+" worlds="+civ.rivalWorlds(r.id)+" tech="+r.tech);
    // no warships yet: build blocked
    p.log("BLOCK "+War.buildBlock(civ)+" | declare "+War.declareBlock(civ,r));
    for (int t: new int[]{Civ.T_AGE1, Civ.T_AGE2, Civ.T_SHIPYARD, Civ.T_WARSHIP, Civ.T_DEFENSE}) civ.tech[t]=true;
    civ.res[Civ.CR]+=1e5; civ.res[Civ.METAL]+=1e5; civ.res[Civ.FUEL]+=1e5; civ.res[Civ.FOOD]+=1e5;
    c.overlay=CivView.O_DIPLO; c.diploSel=-1; c.scroll=0; p.frames(1);
    for (int i=0;i<12;i++) { v.toastText.clear(); c.diploUi(CivView.C_WAR_BUILD); }
    p.log("BUILT "+String.join(" / ", v.toastText)+" fleet="+civ.fleet+" str="+String.format("%.1f",War.yourStrength(civ))+" theirPot="+String.format("%.1f",War.theirPotential(civ,r)));
    c.diploUi(CivView.C_WAR_SCRAP); p.log("SCRAP fleet="+civ.fleet);
    c.newsQ.clear(); v.toastText.clear(); c.scroll=0; p.frames(2); p.shot("war_room");
    // trade before war
    r.trade=true; r.mood=30;
    double rep0=civ.reputation;
    c.diploSel=r.id; c.scroll=0; p.frames(2); p.shot("war_detail_peace"); c.scroll=2000; p.frames(2); p.shot("war_detail_peace2");
    act(p,c,r,CivView.DA_WAR); p.log("ARMED war="+r.war);
    act(p,c,r,CivView.DA_WAR); p.log("DECLARED rep "+String.format("%.1f -> %.1f",rep0,civ.reputation)+" trade="+r.trade+" mood="+r.mood);
    for (String e: civ.events) if (e.contains("war")||e.contains("War")) p.log("EV "+e);
    civ.events.clear();
    c.diploSel=r.id; c.scroll=0; v.toastText.clear(); p.frames(2); p.shot("war_detail_war");
    // a month of war
    Random rnd=new Random(5); int taken0=civ.worldsTaken;
    for (int d=1; d<=400 && r.war; d++) { civ.day+=1; Rivals.tick(civ, g, 1, c.zoner); civ.tick(1, dep);
      if (d%25==0) p.log("DAY "+d+" "+st(civ,r)+" taken="+civ.worldsTaken+" lost="+civ.worldsLost);
      if (civ.fleet<6) for (int i=0;i<4;i++) War.buildShip(civ);
      if (d==30) { c.overlay=CivView.O_NONE; v.selected=null; p.frames(2); p.shot("war_alert");
        v.openGalaxy(); Galaxy.StarSys fs=g.systems.get(Math.max(0,r.frontSys)); for (int k=0;k<g.systems.size();k++) civ.seen.add(k); c.refreshSeen();
        v.gcx=v.rX(fs.x,fs.y); v.gcy=v.rY(fs.x,fs.y); v.gSel=null; p.frames(4); p.shot("war_galaxy");
        if (r.frontSys>=0) { v.galaxyOpen=false; v.enterSystem(fs); v.selected=null; c.newsQ.clear(); p.frames(40); c.newsQ.clear(); v.toastText.clear(); p.frames(1); p.shot("war_battle"); }
        v.enterSystem(g.systems.get(civ.homeSys)); p.frames(3); }
      if (civ.worldsTaken>taken0 && civ.worldsTaken==taken0+1 && d%25!=0) { p.log("CAPTURE on day "+d+" "+st(civ,r)); taken0=-99; }
    }
    for (String e: civ.events) p.log("EV "+e);
    civ.events.clear();
    c.overlay=CivView.O_ECON; p.frames(3); p.shot("war_econ"); c.overlay=CivView.O_NONE;
    Civ re=Civ.load(civ.save()); Civ.Rival rr=null; for (Civ.Rival x: re.rivals) if (x.id==r.id) rr=x;
    p.log("SAVE fleet "+civ.fleet+"/"+re.fleet+" weary "+civ.warWeary+"/"+re.warWeary+" war "+r.war+"/"+rr.war+" siege "+r.siege+"/"+rr.siege+" front "+r.frontBody+"/"+rr.frontBody+" taken "+civ.worldsTaken+"/"+re.worldsTaken);
    if (r.war) { act(p,c,r,CivView.DA_PEACE); r.weary=0.6; act(p,c,r,CivView.DA_PEACE); }
    p.log("PEACE "+st(civ,r)+" declareBlock="+War.declareBlock(civ,r));
    for (int d=0; d<220; d++) { civ.day+=1; Rivals.tick(civ, g, 1, c.zoner); civ.tick(1, dep); }
    p.log("AFTER 220d "+st(civ,r)+" tradeBlock="+Diplomacy.tradeBlock(civ,r));
    for (String e: civ.events) if (e.contains("mbargo")) p.log("EV "+e);
    // they attack you: give them a world to take
    Civ.Rival o=null; for (Civ.Rival x: civ.rivals) if (x!=r && !x.gone && civ.rivalWorlds(x.id)>0) o=x;
    if (o!=null) { o.truce=0;
      ArrayList<Integer> from=new ArrayList<>(); for (Civ.RCol rc: civ.rcols) if (rc.rival==o.id) from.add(rc.sys);
      int[] dd=Rivals.bfs(g, from, 9999); Galaxy.StarSys near=null;
      for (Galaxy.StarSys ss: g.systems) if (ss.index!=civ.homeSys && dd[ss.index]>=1 && dd[ss.index]<=3 && civ.rivalAt(ss.index, ss.planets.isEmpty()?"":ss.planets.get(0).name)==null && !ss.planets.isEmpty()) { near=ss; break; }
      Galaxy.Planet pl=near.planets.get(0);
      Civ.Colony col=new Civ.Colony(); col.sys=near.index; col.body=pl.name; col.ptype=pl.type; col.mass=pl.m; col.pop=30; col.settled=true; civ.colonies.add(col);
      civ.fleet=1; War.start(civ,g,o,false); o.grievAttack=War.GRIEV_ATTACK; War.react(civ,o,War.CB_DEFENCE);
      p.log("DEFEND "+st(civ,o)+" | "+sides(civ));
      for (int d=1; d<=300 && civ.colony(col.sys,col.body)!=null; d++) { civ.day+=1; o.fleet=Math.max(o.fleet,30); Rivals.tick(civ, g, 1, c.zoner); civ.tick(1, dep); }
      p.log("LOST? "+(civ.colony(col.sys,col.body)==null)+" "+st(civ,o)+" claimsHeld="+War.claimsHeld(civ,o));
      War.makePeace(civ,o); o.truce=0; o.fleet=2;
      for (Civ.Rival x: civ.rivals) if (x.offer==Diplomacy.OF_FAVOUR) { p.log("FAVOUR "+x.name+": "+Diplomacy.offerText(civ,x)); if (x==civ.rivals.get(1)) { c.openDiplomacy(x.id); c.newsQ.clear(); v.toastText.clear(); p.frames(2); p.shot("war_favour"); } double m=x.mood, rp2=civ.reputation; act(p,c,x, x==civ.rivals.get(1)?CivView.DA_ACCEPT:CivView.DA_DECLINE); p.log(String.format("  mood %.0f -> %.0f rep %.1f -> %.1f", m, x.mood, rp2, civ.reputation)); }
      for (String e: civ.events) p.log("EV "+e); civ.events.clear();
      for (int cb=0; cb<War.NCB; cb++) p.log("REASON vs "+o.name+" "+War.CB_NAME[cb]+": "+War.reasonBlock(civ,o,cb)+" preview "+War.previewText(War.preview(civ,o,cb)));
      civ.fleet=20; c.overlay=CivView.O_DIPLO; c.diploSel=o.id; c.scroll=2600; v.toastText.clear(); c.newsQ.clear(); p.frames(2); p.shot("war_reasons");
      double rp=civ.reputation; act(p,c,o,CivView.DA_WAR+War.CB_RECLAIM); act(p,c,o,CivView.DA_WAR+War.CB_RECLAIM);
      p.log("RECLAIM rep "+String.format("%.1f -> %.1f",rp,civ.reputation)+" "+st(civ,o)+" | "+sides(civ));
      c.scroll=0; v.toastText.clear(); c.newsQ.clear(); p.frames(2); p.shot("war_cause");
      java.util.HashSet<Integer> cl=War.closedLanes(civ);
      p.log("LENT "+War.lentShips(civ)+" str "+String.format("%.1f",War.yourStrength(civ))+" closed "+cl.size()+" "+cl);
      int cs=cl.iterator().next();
      p.log("ROUTE to closed "+g.systems.get(cs).name+": avoiding="+War.route(g,civ,civ.homeSys,cs).length+" plain="+g.route(civ.homeSys,cs).length);
      int cutTo=-1; for (Galaxy.StarSys ss: g.systems) { if (cl.contains(ss.index) || ss.index==civ.homeSys) continue; java.util.HashSet<Integer> c2=new java.util.HashSet<>(cl); c2.remove(civ.homeSys); c2.remove(ss.index);
        int a=g.route(civ.homeSys,ss.index).length, b=g.routeAvoiding(civ.homeSys,ss.index,c2).length; if (a>0 && b==0) { cutTo=ss.index; break; } if (a>0 && b>a+2 && cutTo<0) { p.log("DETOUR to "+ss.name+" "+(a-1)+" -> "+(b-1)+" jumps"); cutTo=-2; } }
      if (cutTo>=0) { Civ.Freight fr=new Civ.Freight(); fr.a=civ.homeSys; fr.b=cutTo; fr.jumps=3; civ.freight.add(fr); Rivals.tick(civ, g, 1, c.zoner); p.log("FREIGHT to "+g.systems.get(cutTo).name+" cut="+fr.cut); civ.freight.remove(fr); }
      c.overlay=CivView.O_NONE; v.openGalaxy(); Galaxy.StarSys fs2=g.systems.get(cs); v.gcx=v.rX(fs2.x,fs2.y); v.gcy=v.rY(fs2.x,fs2.y); v.gSel=fs2; c.newsQ.clear(); v.toastText.clear(); p.frames(4); p.shot("war_closed"); v.galaxyOpen=false; v.gSel=null;
      int t0=o.warTaken;
      for (int d=1; d<=400 && o.war; d++) { civ.day+=1; Rivals.tick(civ, g, 1, c.zoner); civ.tick(1, dep); if (civ.fleet<15) for (int i=0;i<4;i++) War.buildShip(civ);
        if (o.warTaken!=t0) { t0=o.warTaken; p.log("TAKEN day "+d+" "+st(civ,o)+" rep="+String.format("%.1f",civ.reputation)+" | "+sides(civ)); if (o.warTaken>=3) break; } }
      for (String e: civ.events) p.log("EV "+e); civ.events.clear();
      Civ re2=Civ.load(civ.save()); Civ.Rival ro=re2.rival(o.id);
      p.log("SAVE5b cb "+o.warReason+"/"+ro.warReason+" goal "+o.warGoal+"/"+ro.warGoal+" taken "+o.warTaken+"/"+ro.warTaken+" claims ["+o.claims+"]/["+ro.claims+"] griev "+o.grievAttack+"/"+ro.grievAttack);
      if (o.war) { o.weary=0.9; act(p,c,o,CivView.DA_PEACE); }
      p.log("PEACE2 "+sides(civ));
      for (Civ.Rival x: civ.rivals) if (x.offer==Diplomacy.OF_FAVOUR) { p.log("FAVOUR "+x.name+": "+Diplomacy.offerText(civ,x)); double m=x.mood, rp2=civ.reputation; act(p,c,x, x==civ.rivals.get(1)?CivView.DA_ACCEPT:CivView.DA_DECLINE); p.log(String.format("  mood %.0f -> %.0f rep %.1f -> %.1f", m, x.mood, rp2, civ.reputation)); }
    }
    // a broken treaty
    Civ.Rival t=null; for (Civ.Rival x: civ.rivals) if (!x.gone && !x.war && x!=o) t=x;
    if (t!=null) { t.cohab=true; t.mood=-60; t.base=-60; Diplomacy.daily(civ, g, t, c.zoner, 1, new Random(1)); p.log("TREATY cohab="+t.cohab+" grievTreaty="+t.grievTreaty+" reason="+War.reasonBlock(civ,t,War.CB_TREATY)); }
    for (String e: civ.events) p.log("EV "+e);
  }
}
