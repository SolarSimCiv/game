package net.notaglitch.SolarSim;
public class CoopDriftRunner {
  static void run(CoopDriftTest p) throws Exception {
    SimView a=p.va, b=p.vb; CivView.starEventsOn=false;
    p.tap(a, SimView.U_T_NEW); p.tap(a, SimView.U_T_MULTI); p.tap(a, SimView.U_T_HOST); p.tap(a, SimView.U_T_HOST_NEW);
    a.cSeed=7919*4; a.cDirty=true; p.tap(a, SimView.U_C_CREATE); p.frames(5); p.tap(a, CivView.C_TUT_SKIP); a.selected=null; p.frames(2);
    String code=a.coop.net.code;
    b.joinCode(code);
    long t0=System.currentTimeMillis();
    while ((b.coop==null || !b.coop.started) && System.currentTimeMillis()-t0<20000) p.pump(100);
    p.log("DRIFT joined="+(b.coop!=null && b.coop.started)+" sysA="+a.currentSystem.name+" sysB="+b.currentSystem.name);
    p.pump(1000);
    // the host launches a craft in the home system (both watch it)
    CivView ca=a.civView; Body home=ca.find(a.civ.homeBody);
    Civ.CraftRec k=new Civ.CraftRec(); k.kind=Civ.K_SURVEY; k.sys=a.currentSystem.index; k.name=a.civ.newCraftName(Civ.K_SURVEY); k.dv=2; a.civ.crafts.add(k);
    double r=home.r*4, vv=Math.sqrt(home.m/r);
    ca.spawnBody(k, home.x+r, home.y, home.vx, home.vy+vv);
    a.paused=false; b.paused=false; a.speedIdx=2; p.pump(1500);
    // watch the joiner, frame by frame
    String hb=b.civ.homeBody; Body ph=null, pc=null; double lx=0, ly=0, cx=0, cy=0, lday=b.civ.day; int frames=0, dayBack=0, homeJumps=0, craftJumps=0, craftRespawn=0; double maxBack=0, maxHomeJump=0, maxCraftJump=0;
    java.util.ArrayList<Double> steps=new java.util.ArrayList<>(), csteps=new java.util.ArrayList<>();
    long end=System.currentTimeMillis()+20000;
    while (System.currentTimeMillis()<end) {
      p.frames(1); Thread.sleep(15); frames++;
      double day=b.civ.day; if (day < lday-1e-9) { dayBack++; maxBack=Math.max(maxBack, lday-day); } lday=day;
      Body h=b.civView.find(hb);
      if (h!=null) { if (h==ph) { double d=Math.hypot(h.x-lx,h.y-ly); steps.add(d); } ph=h; lx=h.x; ly=h.y; }
      Civ.CraftRec kb=null; for (Civ.CraftRec x: b.civ.crafts) if (x.name.equals(k.name)) kb=x;
      Body c=kb==null?null:(Body)kb.body;
      if (c!=null) { if (c!=pc && pc!=null) craftRespawn++; if (c==pc) csteps.add(Math.hypot(c.x-cx,c.y-cy)); pc=c; cx=c.x; cy=c.y; }
    }
    java.util.ArrayList<Double> s2=new java.util.ArrayList<>(steps); java.util.Collections.sort(s2); double med=s2.isEmpty()?0:s2.get(s2.size()/2);
    for (double d: steps) if (d>4*med+1e-6) { homeJumps++; maxHomeJump=Math.max(maxHomeJump,d); }
    java.util.ArrayList<Double> c2=new java.util.ArrayList<>(csteps); java.util.Collections.sort(c2); double cmed=c2.isEmpty()?0:c2.get(c2.size()/2);
    for (double d: csteps) if (d>4*cmed+1e-6) { craftJumps++; maxCraftJump=Math.max(maxCraftJump,d); }
    Body ha=ca.find(a.civ.homeBody), hbB=b.civView.find(hb);
    p.log(String.format("DRIFT frames=%d dayHost=%.3f dayJoin=%.3f dayBackJumps=%d maxBack=%.4f", frames, a.civ.day, b.civ.day, dayBack, maxBack));
    p.log(String.format("DRIFT home planet: median step=%.4f jumps(>4x)=%d max=%.4f  host-vs-joiner pos gap=%.3f", med, homeJumps, maxHomeJump, Math.hypot(ha.x-hbB.x, ha.y-hbB.y)));
    p.log(String.format("DRIFT craft: median step=%.4f jumps(>4x)=%d max=%.4f respawns=%d", cmed, craftJumps, maxCraftJump, craftRespawn));
    p.log("DRIFT speed A="+a.speedIdx+" B="+b.speedIdx+" paused A="+a.paused+" B="+b.paused);
    int fails=0; if (craftRespawn>2) { fails++; p.log("DRIFTFAIL craft rubber-bands: "+craftRespawn+" respawns"); }
    // fast: the same at high speed
    a.speedIdx=6; p.pump(1500); int resp2=0; pc=null;
    end=System.currentTimeMillis()+10000;
    while (System.currentTimeMillis()<end) { p.frames(1); Thread.sleep(15); Civ.CraftRec kb=null; for (Civ.CraftRec x: b.civ.crafts) if (x.name.equals(k.name)) kb=x; Body c=kb==null?null:(Body)kb.body; if (c!=null) { if (pc!=null && c!=pc) resp2++; pc=c; } }
    p.log("DRIFT fast speed="+b.speedIdx+" respawns="+resp2);
    if (resp2>3) { fails++; p.log("DRIFTFAIL rubber-bands at speed"); }
    // a real burn on the host still reaches the joiner
    a.speedIdx=2; p.pump(800);
    Body ka=(Body)k.body; ca.unrail(ka); { Body hh=ca.find(a.civ.homeBody); ka.vx=hh.vx+(ka.vx-hh.vx)*1.12; ka.vy=hh.vy+(ka.vy-hh.vy)*1.12; } k.dv=Math.max(0,k.dv-0.2);
    p.pump(4000);
    Civ.CraftRec kb=null; for (Civ.CraftRec x: b.civ.crafts) if (x.name.equals(k.name)) kb=x;
    Body cb=kb==null?null:(Body)kb.body; Body hA=ca.find(a.civ.homeBody), hB=b.civView.find(hb);
    double ra=Math.hypot(ka.x-hA.x,ka.y-hA.y), rb=cb==null?-1:Math.hypot(cb.x-hB.x,cb.y-hB.y);
    p.log(String.format("DRIFT after host burn: host craft r=%.2f joiner craft r=%.2f same body as before=%b", ra, rb, cb==pc));
    if (cb==null || Math.abs(ra-rb) > 0.25*ra) { fails++; p.log("DRIFTFAIL burn didn't reach the joiner"); }
    // the joiner burns the same craft (the host flies it): the host takes the new path, and the joiner's copy doesn't snap back
    p.pump(1500);
    ka=(Body)k.body; double vh0=Math.hypot(ka.vx-hA.vx,ka.vy-hA.vy);
    kb=null; for (Civ.CraftRec x: b.civ.crafts) if (x.name.equals(k.name)) kb=x;
    cb=(Body)kb.body; b.civView.unrail(cb); double vj0=Math.hypot(cb.vx-hB.vx,cb.vy-hB.vy);
    cb.vx=hB.vx+(cb.vx-hB.vx)*0.8; cb.vy=hB.vy+(cb.vy-hB.vy)*0.8; kb.dv=Math.max(0,kb.dv-0.2);
    int resp3=0; Body pc3=cb; double maxJ=0, prevV=vj0*0.8;
    end=System.currentTimeMillis()+5000;
    while (System.currentTimeMillis()<end) { p.frames(1); Thread.sleep(15); Civ.CraftRec x2=null; for (Civ.CraftRec x: b.civ.crafts) if (x.name.equals(k.name)) x2=x; Body c=x2==null?null:(Body)x2.body; if (c!=null) { if (c!=pc3) resp3++; pc3=c; double vq=Math.hypot(c.vx-hB.vx,c.vy-hB.vy); if (vq>vj0*0.97) maxJ++; } }
    ka=(Body)k.body; double vh1=Math.hypot(ka.vx-hA.vx,ka.vy-hA.vy);
    Body c3=pc3; double ra3=Math.hypot(ka.x-hA.x,ka.y-hA.y), rb3=Math.hypot(c3.x-hB.x,c3.y-hB.y);
    p.log(String.format("DRIFT joiner burn: host speed %.3f -> %.3f, joiner %.3f, frames snapped back to the old speed=%.0f respawns=%d r host=%.2f joiner=%.2f dv host=%.2f joiner=%.2f",
        vh0, vh1, vj0, maxJ, resp3, ra3, rb3, k.dv, kb.dv));
    if (maxJ>3) { fails++; p.log("DRIFTFAIL joiner's burn snapped back"); }
    if (Math.abs(ra3-rb3) > 0.25*ra3 || Math.abs(k.dv-kb.dv) > 0.01) { fails++; p.log("DRIFTFAIL host didn't take the joiner's burn"); }
    // the joiner's phone draws half as many frames as the host's: it must keep the host's pace, not fall behind and snap
    double ga0=a.galTime, gb0=b.galTime; int fa0=a.frame, fb0=b.frame;
    p.bEvery=2; p.pump(5000);
    p.log(String.format("DRIFT slow warmup: host gal +%.2f frames +%d, joiner gal +%.2f frames +%d pace=%.2f paceDay=%.2f", a.galTime-ga0, a.frame-fa0, b.galTime-gb0, b.frame-fb0, b.coop.pace, b.coop.paceDay));
    int resp4=0; Body pc4=null; double gapMax=0; long end4=System.currentTimeMillis()+12000; int fr4=0;
    Body hA4=ca.find(a.civ.homeBody), hB4=b.civView.find(hb);
    while (System.currentTimeMillis()<end4) { p.frames(1); Thread.sleep(15); fr4++;
      Civ.CraftRec x4=null; for (Civ.CraftRec x: b.civ.crafts) if (x.name.equals(k.name)) x4=x; Body c=x4==null?null:(Body)x4.body;
      if (c!=null) { if (pc4!=null && c!=pc4) resp4++; pc4=c; }
      Body ka4=(Body)k.body; if (c!=null && ka4!=null) { double an=Math.atan2(ka4.y-hA4.y,ka4.x-hA4.x)-Math.atan2(c.y-hB4.y,c.x-hB4.x); an=Math.abs(Math.atan2(Math.sin(an),Math.cos(an))); gapMax=Math.max(gapMax,Math.toDegrees(an)); } }
    p.log(String.format("DRIFT slow joiner: pace=%.2f respawns=%d max phase gap=%.0f deg dayHost=%.2f dayJoin=%.2f", b.coop.pace, resp4, gapMax, a.civ.day, b.civ.day));
    if (resp4>2) { fails++; p.log("DRIFTFAIL slow joiner rubber-bands"); }
    p.bEvery=1;
    // events the host rolls happen on the joiner's phone too
    int nq0=b.civView.newsQ.size(), st0=b.storms.size();
    ca.flare(a.currentSystem, 2.5, true);
    Body vis=ca.spawnVisitor(1, false, null);
    p.pump(1500);
    boolean visSeen=false; if (vis!=null) for (Body x: b.bodies) if (x.alive && x.name.equals(vis.name)) visSeen=true;
    p.log("DRIFT events: joiner storms "+st0+" -> "+b.storms.size()+" news "+nq0+" -> "+b.civView.newsQ.size()+" visitor="+(vis==null?"none":vis.name)+" seen on joiner="+visSeen);
    if (b.storms.size()<=st0 || b.civView.newsQ.size()<=nq0) { fails++; p.log("DRIFTFAIL host's storm didn't reach the joiner"); }
    if (vis!=null && !visSeen) { fails++; p.log("DRIFTFAIL host's comet didn't reach the joiner"); }
    p.log("DRIFTTEST fails="+fails);
    if (fails>0) throw new AssertionError("drift fails "+fails);
    a.toTitle(); b.toTitle(); p.pump(300);
  }
}
