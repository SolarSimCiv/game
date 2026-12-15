package net.notaglitch.SolarSim;
import java.util.*;
public class VisitRunner {
  static void fly(VisitTest p, Body imp, Body tgt, String shot, int max) throws Exception {
    SimView v=p.v; Body star=v.anchorBody(); double best=1e18; int shotAt=-1; double t0=v.simTime; double[] pl=p.v.civView.visPlan; boolean told=false;
    double rx=tgt.x-star.x, ry=tgt.y-star.y, rvx=tgt.vx-star.vx, rvy=tgt.vy-star.vy, rr=Math.hypot(rx,ry);
    p.log("  plan T="+String.format("%.2f",pl[0])+" impact at "+String.format("%.1f,%.1f",pl[1],pl[2])+String.format(" | target now %.1f,%.1f v %.3f,%.3f omega %.5f vcirc(starM) %.3f |v| %.3f", rx, ry, rvx, rvy, (rx*rvy-ry*rvx)/(rr*rr), Math.sqrt(star.m/rr), Math.hypot(rvx,rvy)));
    for (int i=0;i<max && imp.alive && v.bodies.contains(imp);i++) { v.advance();
      double d=Math.hypot(imp.x-tgt.x, imp.y-tgt.y); best=Math.min(best,d);
      if (!told && v.simTime-t0 >= pl[0]) { told=true; p.log(String.format("  at T: visitor %.1f,%.1f target %.1f,%.1f (planned %.1f,%.1f) starMoved %.2f,%.2f", imp.x-star.x, imp.y-star.y, tgt.x-star.x, tgt.y-star.y, pl[1], pl[2], star.x, star.y)); }
      if (shotAt<0 && d < tgt.r*40 && shot!=null) { shotAt=i; view(p, tgt, 3.0); v.selected=imp; p.frames(1); p.shot(shot); v.selected=null; }
      if (shot!=null && shot.equals("visit_comet_near") && i==3000) { view(p, star, 0.9); p.frames(1); p.shot("visit_comet_mid"); }
      if (i%2000==0) p.log("  step "+i+" dist="+String.format("%.1f",d)+" fromStar="+String.format("%.0f",Math.hypot(imp.x-star.x,imp.y-star.y))+" alive="+imp.alive); }
    p.log("  closest "+String.format("%.2f",best)+" (target radius "+String.format("%.2f",tgt.r)+") alive="+imp.alive+" inScene="+v.bodies.contains(imp));
  }
  static void view(VisitTest p, Body on, double z) { SimView v=p.v; v.follow=false; v.camX=on.x; v.camY=on.y; v.zoom=z; v.civView.newsQ.clear(); v.toastText.clear(); }
  static void run(VisitTest p) throws Exception {
    SimView v=p.v; CivView.tradersOn=false; CivView.flaresOn=false; CivView.starEventsOn=false;
    v.cSeed=7919*4; v.cHaz=0; v.cDirty=true; p.tap(519); p.frames(5); p.tap(CivView.C_TUT_SKIP); v.selected=null; p.frames(5);
    CivView c=v.civView; Civ civ=v.civ;
    Civ.Colony hc=civ.colony(civ.homeSys, civ.homeBody);
    Body home=c.find(civ.homeBody), star=v.anchorBody();
    v.speedIdx=Civ.class!=null? SimView.CIV_SPEEDS.length-1 : 0;
    p.log("HOME "+home.name+" r="+String.format("%.2f",home.r)+" m="+String.format("%.2f",home.m)+" dist="+String.format("%.1f",Math.hypot(home.x-star.x,home.y-star.y))+" starM="+star.m+" pop="+Civ.fmtPop(hc.pop)+" farms="+hc.farm+" mines="+hc.mine);
    // 1. a comet aimed at the homeworld
    c.visRnd.setSeed(11);
    Body comet=c.spawnVisitor(1, true, home);
    p.log("COMET "+comet.name+" m="+String.format("%.3f",comet.m)+" at "+String.format("%.0f",Math.hypot(comet.x-star.x,comet.y-star.y))+" | "+String.join(" / ", civ.events));
    civ.events.clear(); view(p, star, 0.9); p.frames(2); p.shot("visit_comet_far");
    double pop0=hc.pop; fly(p, comet, home, "visit_comet_near", 60000);
    view(p, home, 3.0); p.frames(3); p.shot("visit_comet_impact"); c.newsQ.clear();
    p.log("AFTER COMET pop "+Civ.fmtPop(pop0)+" -> "+Civ.fmtPop(hc.pop)+String.format(" (%.1f%%)", 100*(1-hc.pop/pop0))+" farms="+hc.farm+" mines="+hc.mine+" news="+c.newsQ.size()+" | "+String.join(" / ", civ.events));
    civ.events.clear(); c.newsQ.clear();
    // 2. an interstellar object that misses
    c.visRnd.setSeed(5);
    Body rock=c.spawnVisitor(2, false, home);
    p.log("ROCK "+rock.name+" m="+String.format("%.3f",rock.m)+" debris="+rock.debris+" | "+String.join(" / ", civ.events)); civ.events.clear();
    pop0=hc.pop; fly(p, rock, home, "visit_rock", 60000);
    p.log("AFTER ROCK pop "+Civ.fmtPop(pop0)+" -> "+Civ.fmtPop(hc.pop));
    // 2b. a comet that crosses the system on its own path: it passes nowhere near home
    c.visRnd.setSeed(6);
    Body wide=c.spawnVisitor(1, false, home, true);
    p.log("WIDE "+wide.name+" | "+String.join(" / ", civ.events)); civ.events.clear();
    pop0=hc.pop; fly(p, wide, home, null, 60000);
    p.log("AFTER WIDE pop "+Civ.fmtPop(pop0)+" -> "+Civ.fmtPop(hc.pop));
    // 3. a big interstellar object aimed at home: several tries, report hits
    int hits=0, tries=0;
    for (int t=0;t<4;t++) { c.visRnd.setSeed(100+t); Body b=c.spawnVisitor(2, true, home); tries++; double pp=hc.pop; fly(p, b, home, null, 60000); if (hc.pop<pp) hits++; p.log("TRY "+t+" m="+String.format("%.3f",b.m)+" pop "+Civ.fmtPop(pp)+" -> "+Civ.fmtPop(hc.pop)+" | "+String.join(" / ", civ.events)); civ.events.clear(); c.newsQ.clear(); }
    p.log("AIMED HITS "+hits+"/"+tries);
    // 4. the severity table and the platforms
    for (double m: new double[]{0.02,0.06,0.12,0.25,0.4}) p.log(String.format("SEVERITY m=%.2f comet %.1f%% rock %.1f%%", m, 100*CivView.impactShare(m,1.1), 100*CivView.impactShare(m,2.2)));
    Galaxy.StarSys hs=v.galaxy.systems.get(civ.homeSys);
    double b0=hc.pop; c.strike(hs, civ.homeBody, 0.3, "Test rock", 2); p.log("STRIKE 30% no platforms: "+Civ.fmtPop(b0)+" -> "+Civ.fmtPop(hc.pop));
    Civ.CraftRec k=new Civ.CraftRec(); k.kind=Civ.K_DEFENSE; k.orbit=true; k.sys=civ.homeSys; k.host=civ.homeBody; k.name="Guard"; civ.crafts.add(k);
    b0=hc.pop; c.strike(hs, civ.homeBody, 0.3, "Test rock", 2); p.log("STRIKE 30% one platform: "+Civ.fmtPop(b0)+" -> "+Civ.fmtPop(hc.pop));
    civ.crafts.remove(k);
    for (String e: civ.events) p.log("EV "+e); civ.events.clear();
    for (String[] n: c.newsQ) p.log("NEWS "+n[0]+": "+n[1]);
    // 5. remote visitors over a few years
    c.newsQ.clear(); CivView.starEventsOn=true; CivView.COMET_P=2.5; CivView.ROCK_P=1.25; // per day of motion: 1/20 and 1/40 a calendar day
    Civ.Deposits dep=new Civ.Deposits(){ public double[] of(Civ.Colony cc){ return c.deposits(cc.sys,cc.body,cc.ptype);} };
    v.currentSystem=null;
    for (int d=0; d<200; d++) c.rollVisitors();
    for (String e: civ.events) p.log("REMOTE "+e);
  }
}
