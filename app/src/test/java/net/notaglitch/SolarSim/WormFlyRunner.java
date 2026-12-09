package net.notaglitch.SolarSim;
public class WormFlyRunner {
  static WormFlyTest p; static SimView v; static CivView c; static Civ civ;
  static void adv(int n){ for(int i=0;i<n;i++){ v.step(0.01); if (i%5==0) c.frame(); } c.frame(); }
  static Civ.CraftRec rec(String name) { for (Civ.CraftRec k: civ.crafts) if (k.name.equals(name)) return k; return null; }
  static Civ.CraftRec fire(String name, int kind, Galaxy.StarSys st, double fromX, double fromY, Body target, double speedMul) {
    Civ.CraftRec k=new Civ.CraftRec(); k.kind=kind; k.sys=st.index; k.name=name; k.dv=2; civ.crafts.add(k);
    double dx=target.x-fromX, dy=target.y-fromY, d=Math.hypot(dx,dy); double sp=speedMul;
    c.spawnBody(k, fromX, fromY, target.vx+dx/d*sp, target.vy+dy/d*sp); return k;
  }
  static void run(WormFlyTest pp) throws Exception {
    p=pp; v=p.v; CivView.tradersOn=false; CivView.flaresOn=false; CivView.starEventsOn=false;
    v.cSeed=7919*4; v.cDirty=true; p.tap(519); p.frames(5); p.tap(CivView.C_TUT_SKIP); v.selected=null; p.frames(1);
    c=v.civView; civ=v.civ; Galaxy g=v.galaxy;
    // routes ignore wormholes now
    int a0=g.wormA[0], b0=g.wormB[0];
    p.log("WF route "+a0+"->"+b0+" jumps="+(g.route(a0,b0).length-1)+" (was 1 when wormholes were lanes)");
    Galaxy.StarSys st=g.systems.get(a0), dest=g.systems.get(b0);
    v.storeCurrentSystem(); v.enterSystem(st); v.galaxyOpen=false; v.selected=null; p.frames(3);
    Body w=v.wormBody; p.log("WF mouth "+(w==null?null:w.name)+String.format(" orbit=%.1f radius=%.1f hz=%.1f outer=%.1f", v.wormR, v.wormW, Galaxy.habitableZone(st), st.outerOrbit()));
    { Body an=v.anchorBody(); double ext=Math.max(Math.hypot(w.x-an.x,w.y-an.y)*1.25, 1); v.camX=an.x; v.camY=an.y; v.follow=false; v.zoom=1080*0.45/ext; v.toastText.clear(); p.frames(3); p.shot("wf_system");
      Body w0=v.wormBody; double x0=w0.x-an.x, y0=w0.y-an.y; adv(400); p.log(String.format("WF mouth drift after 400 steps: %.3f", Math.hypot((v.wormBody.x-v.anchorBody().x)-x0,(v.wormBody.y-v.anchorBody().y)-y0)));
      StringBuilder ob=new StringBuilder(); for (Body b: v.bodies) if (b.alive && !b.star && b.craft==0 && !b.moon && b.m>=0.02) ob.append(String.format("%.0f ", Math.hypot(b.x-an.x,b.y-an.y))); p.log("WF world orbits: "+ob+" mouth at "+String.format("%.0f", v.wormR)); }
    // 1) a satellite fired straight at the mouth
    Civ.CraftRec k1=fire("Probe 1", Civ.K_SURVEY, st, w.x+w.r*2.5, w.y+w.r*1, w, 3);
    double minD=1e9; for (int i=0;i<400 && k1.sys==st.index;i++) { adv(20); Body kb=(Body)k1.body; if (kb!=null && v.wormBody!=null) minD=Math.min(minD, Math.hypot(kb.x-v.wormBody.x,kb.y-v.wormBody.y)); if (i<6 && kb!=null) p.log(String.format("WF   probe t=%d d=%.1f alive=%s", i, Math.hypot(kb.x-v.wormBody.x,kb.y-v.wormBody.y), kb.alive)); }
    p.log(String.format("WF probe closest approach %.1f (mouth r %.1f) star mass=%.2f", minD, v.wormBody.r, v.anchorBody().m));
    p.log("WF probe sys="+k1.sys+" (dest "+b0+") body="+k1.body+" wormExit="+k1.wormExit+" rx="+k1.rx);
    // 2) a starship
    Civ.CraftRec k2=fire("Ark W", Civ.K_STARSHIP, st, w.x-w.r*2.5, w.y-w.r*1, w, 8); // the mouth stands still: a slow ship would fall toward the star first
    for (int i=0;i<400 && k2.sys==st.index;i++) adv(20);
    p.frames(5);
    p.log("WF ark sys="+k2.sys+" (from "+a0+") orbit="+k2.orbit+" host="+k2.host+" alive="+civ.crafts.contains(k2)+" body="+(k2.body==null?"null":String.format("%.1f,%.1f d=%.1f",((Body)k2.body).x-v.wormBody.x,((Body)k2.body).y-v.wormBody.y,Math.hypot(((Body)k2.body).x-v.wormBody.x,((Body)k2.body).y-v.wormBody.y))));
    // 3) prediction toward the mouth from a planet in this system
    Body pl=null; for (Body b: v.bodies) if (b.alive && !b.star && b.craft==0 && !b.moon && (pl==null || Math.abs(Math.hypot(b.x,b.y)-v.wormR) < Math.abs(Math.hypot(pl.x,pl.y)-v.wormR))) pl=b;
    c.aimTarget=w; double dx=w.x-pl.x, dy=w.y-pl.y, d=Math.hypot(dx,dy);
    int ok=0; for (double sp=0.5; sp<=6; sp+=0.5) { c.predict(pl.x+dx/d*pl.r*1.2, pl.y+dy/d*pl.r*1.2, pl.vx+dx/d*sp, pl.vy+dy/d*sp, pl, Civ.K_SURVEY, null, 2); if (c.predKind==1 && c.predHost==w) { ok++; if (ok==1) p.log("WF predict label: "+c.predLabel); } }
    p.log("WF straight-line predictions into the mouth: "+ok);
    c.aimTarget=null;
    Civ.Colony col=new Civ.Colony(); col.sys=st.index; col.body=pl.name; col.ptype=pl.ptype; col.port=true; col.settled=true; col.pop=50; civ.colonies.add(col);
    civ.tech[Civ.T_AUTOPILOT]=true; civ.goals[Civ.G_HOMESETUP]=true; for (int i=0;i<civ.res.length;i++) civ.res[i]+=100000;
    c.computeHill(); p.frames(1); c.cancelMode(); v.selected=null; p.frames(1); p.tap(CivView.C_LAUNCH); p.frames(1);
    p.log("WF site="+(c.site()==null?null:c.site().name));
    c.aimTarget=w; c.startAuto(); int fr=0; for (; fr<900 && c.autoPhase!=0 && c.autoPhase!=3; fr++) p.frames(1);
    p.log("WF autopilot to mouth: phase="+c.autoPhase+" after "+fr+" frames, crafts heading there="+(c.aimTarget));
    Civ.CraftRec ka=null; for (Civ.CraftRec k: civ.crafts) if (k.autoTarget!=null && k.autoTarget.startsWith("Wormhole")) ka=k;
    if (ka!=null) { for (int i=0;i<3000 && ka.sys==st.index;i++) { adv(20); if (i%300==0 && ka.body!=null) { Body kb=(Body)ka.body; p.log(String.format("WF   t=%d dist=%.1f alive=%s auto=%s", i, Math.hypot(kb.x-v.wormBody.x,kb.y-v.wormBody.y), kb.alive, ka.autoTarget)); } } p.log("WF autopilot craft "+ka.name+" crossed="+(ka.sys!=st.index)); }
    // 4) through to the other side: the probe and ark show up at the far mouth
    v.storeCurrentSystem(); v.enterSystem(dest); v.galaxyOpen=false; p.frames(5);
    Body w2=v.wormBody; Body pb=(Body)k1.body;
    p.log("WF at "+dest.name+": probe body="+(pb!=null)+(pb!=null&&w2!=null?String.format(" dist to mouth=%.1f (mouth r %.1f)", Math.hypot(pb.x-w2.x,pb.y-w2.y), w2.r):"")+" ark host="+k2.host+" orbit="+k2.orbit);
    if (pb!=null) { v.camX=pb.x; v.camY=pb.y; v.zoom=Math.min(1080,2340)*0.3/(w2.r*4); v.follow=false; v.toastText.clear(); p.frames(3); p.shot("wf_exit"); }
    // 4b) parking at the mouth
    { int fails=0;
      boolean held=c.atMouth(k1); p.log((held?"OK   ":"FAIL ")+"a craft that came through holds station beside the mouth"); if(!held) fails++;
      Body pb2=(Body)k1.body; Body an=v.anchorBody();
      double d0=Math.hypot(pb2.x-w2.x,pb2.y-w2.y); adv(600); pb2=(Body)k1.body;
      double d1=pb2==null?-1:Math.hypot(pb2.x-v.wormBody.x,pb2.y-v.wormBody.y);
      boolean stay=pb2!=null && pb2.alive && Math.abs(d1-d0)<1e-6 && d0>v.wormBody.r;
      p.log((stay?"OK   ":"FAIL ")+String.format("it stays put: %.3f -> %.3f (mouth r %.1f)", d0, d1, v.wormBody.r)); if(!stay) fails++;
      v.selected=pb2; p.frames(1);
      boolean btn=false; for (int i=0;i<v.uiN;i++) if (v.ui.get(i).id==CivView.C_MOUTH && "Leave mouth".equals(v.ui.get(i).label)) btn=true;
      p.log((btn?"OK   ":"FAIL ")+"a Leave mouth button"); if(!btn) fails++;
      p.tap(CivView.C_MOUTH); p.log("WF after tap: atMouth="+c.atMouth(k1)+" orbit="+k1.orbit+" host="+k1.host+" sel="+(v.selected==null?null:v.selected.name)+" toasts="+v.toastText);
      double r0=Math.hypot(pb2.x-an.x,pb2.y-an.y); adv(300); pb2=(Body)k1.body;
      double r1=pb2==null?-1:Math.hypot(pb2.x-an.x,pb2.y-an.y);
      boolean left=!c.atMouth(k1) && pb2!=null && pb2.alive && Math.abs(r1-r0)<0.05*r0;
      p.log((left?"OK   ":"FAIL ")+String.format("left on a circular orbit: %.1f -> %.1f from the star", r0, r1)); if(!left) fails++;
      // a slow drift past the mouth stops beside it
      Body wm=v.wormBody; Civ.CraftRec k5=new Civ.CraftRec(); k5.kind=Civ.K_SURVEY; k5.sys=dest.index; k5.name="Drifter"; k5.dv=2; civ.crafts.add(k5);
      c.spawnBody(k5, wm.x+wm.r*2.2, wm.y, wm.vx, wm.vy+0.01); adv(10);
      boolean dp=c.atMouth(k5); p.log((dp?"OK   ":"FAIL ")+"a slow craft drifting by stops at the mouth"); if(!dp) fails++;
      // and the save keeps it there
      c.syncCrafts(); Civ back=Civ.load(civ.save()); Civ.CraftRec kb=null; for (Civ.CraftRec x: back.crafts) if (x.name.equals("Drifter")) kb=x;
      boolean sv=kb!=null && kb.orbit && wm.name.equals(kb.host); p.log((sv?"OK   ":"FAIL ")+"the save keeps it parked at "+(kb==null?null:kb.host)); if(!sv) fails++;
      v.camX=wm.x; v.camY=wm.y; v.zoom=1080*0.3/(wm.r*6); v.follow=false; v.selected=(Body)k5.body; v.toastText.clear(); p.frames(3); p.shot("wf_parked");
      p.log("WFPARK fails="+fails); }
    // 5) obstacle avoidance: fire at a planet, without and with the tech
    Body tp=null; for (Body b: v.bodies) if (b.alive && !b.star && b.craft==0 && !b.moon && b.r>0.3) { tp=b; break; }
    civ.tech[Civ.T_AVOID]=false;
    Civ.CraftRec k3=fire("Crash test", Civ.K_SURVEY, dest, tp.x+tp.r*12, tp.y, tp, 1.5);
    for (int i=0;i<300 && civ.crafts.contains(k3);i++) adv(10);
    p.log("WF no avoidance: survived="+civ.crafts.contains(k3));
    civ.tech[Civ.T_AVOID]=true;
    Civ.CraftRec k4=fire("Dodge test", Civ.K_SURVEY, dest, tp.x+tp.r*12, tp.y, tp, 1.5);
    for (int i=0;i<300;i++) adv(10);
    Body b4=(Body)k4.body;
    p.log("WF with avoidance: survived="+civ.crafts.contains(k4)+(b4!=null?String.format(" dist=%.2f r=%.2f",Math.hypot(b4.x-tp.x,b4.y-tp.y),tp.r):""));
    p.log("WF tech "+Civ.TECHS[Civ.T_AVOID].name+" tier="+Civ.TECHS[Civ.T_AVOID].tier+" era="+Civ.ERA_NAMES[Civ.TECHS[Civ.T_AVOID].tier]);
  }
}
