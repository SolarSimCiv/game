package net.notaglitch.SolarSim;
public class StarbaseRunner {
  static void run(StarbaseTest p) throws Exception {
    SimView v=p.v; CivView.tradersOn=false; CivView.flaresOn=false; CivView.starEventsOn=false;
    v.cSeed=7919*4; v.cDirty=true; p.tap(519); p.frames(5); p.tap(CivView.C_TUT_SKIP); v.selected=null; p.frames(1);
    CivView c=v.civView; Civ civ=v.civ; Galaxy g=v.galaxy;
    TestKit.fillMats(civ, v.galaxy); // these builds aren't about recipes
    Sites.on = false; // nor about construction sites (C6)
    Civ.Deposits dep=new Civ.Deposits(){ public double[] of(Civ.Colony cc){ return c.deposits(cc.sys,cc.body,cc.ptype);} };
    for (int t: new int[]{Civ.T_AGE1, Civ.T_AGE2, Civ.T_STATION, Civ.T_LAB, Civ.T_SHIPYARD, Civ.T_STARBASE, Civ.T_SURVEY, Civ.T_IMAGING, Civ.T_RELAY}) civ.tech[t]=true;
    for (int i=0;i<Civ.NRES;i++) civ.res[i]+=20000;
    p.log("TECH "+Civ.TECHS[Civ.T_STARBASE].name+" tier="+Civ.TECHS[Civ.T_STARBASE].tier+" cost="+Civ.costText(civ.kindCost(Civ.K_STARBASE),0));
    Body star=v.anchorBody(), home=c.find(civ.homeBody);
    double r=Math.hypot(home.x-star.x, home.y-star.y)*1.12, a=Math.atan2(home.y-star.y, home.x-star.x)+0.35;
    double vc=SimView.circularSpeed(star.m, r);
    double[] st={star.x+Math.cos(a)*r, star.y+Math.sin(a)*r, star.vx-Math.sin(a)*vc, star.vy+Math.cos(a)*vc, 3};
    int sites0=c.launchSites().size();
    Civ.CraftRec k=c.launchWith(home, st, Civ.K_STARBASE);
    for (int i=0;i<40;i++){ v.step(0.01); c.frame(); }
    p.log("LAUNCH "+k.name+" orbit="+k.orbit+" host="+k.host+" crew="+k.staff+" active="+civ.baseActive(k)+" sites "+sites0+"->"+c.launchSites().size());
    for (int d=1; d<=8; d++){ civ.tick(1, dep); if (d%2==0) p.log("DAY "+d+" crew="+Civ.fmtPop(k.staff)+" active="+civ.baseActive(k)+" foodUse="+Civ.fmt(civ.use[Civ.FOOD])); }
    p.log("ACTIVE sites="+c.launchSites().size()+" containsBase="+c.launchSites().contains((Body)k.body));
    // a working base with a settled colony nearby: shuttles
    v.selected=(Body)k.body; v.zoom=Math.max(0.05, v.zoom); p.frames(30); p.shot("sb_shuttles");
    for (int i=0;i<60;i++){ v.step(0.01); c.frame(); }
    Body kb=(Body)k.body; v.follow=false; v.selected=null; v.camX=(kb.x+home.x)/2; v.camY=(kb.y+home.y)/2+Math.hypot(kb.x-home.x,kb.y-home.y)*0.12;
    v.zoom=0.75*1080/Math.max(1e-6,Math.hypot(kb.x-home.x,kb.y-home.y)); p.frames(40); p.shot("sb_shuttles2");
    v.selected=kb; p.frames(2); v.follow=false; v.camX=(kb.x+home.x)/2; v.camY=(kb.y+home.y)/2+Math.hypot(kb.x-home.x,kb.y-home.y)*0.25; p.frames(25); p.shot("sb_panel");
    // launch a satellite from the base itself
    double[] st2={((Body)k.body).x, ((Body)k.body).y, ((Body)k.body).vx, ((Body)k.body).vy, 1};
    Civ.CraftRec sat=c.launchWith((Body)k.body, st2, Civ.K_SURVEY);
    p.log("LAUNCHED FROM BASE "+(sat==null?null:sat.name)+" origin site craft="+((Body)k.body).craft);
    // remote base: port + starship source
    Galaxy.StarSys hs=v.currentSystem, nb=null;
    for (int n: g.neighbors[hs.index]) { nb=g.systems.get(n); break; }
    Civ.CraftRec rb=new Civ.CraftRec(); rb.sys=nb.index; rb.kind=Civ.K_STARBASE; rb.name="Starbase R"; rb.orbit=true; rb.host=nb.name; rb.staff=30; civ.crafts.add(rb);
    p.log("REMOTE "+nb.name+" hasPort="+civ.hasPort(nb.index)+" owns="+civ.ownsSystem(nb.index));
    // satellites
    Galaxy.StarSys far=null; int[] d=c.distFrom(false);
    for (Galaxy.StarSys s: g.systems) { if (s.merged) continue; int[] rt=g.route(nb.index, s.index); if (rt!=null && rt.length-1==2 && d[s.index]>=2) { far=s; break; } }
    v.openGalaxy(); v.gSel=far; v.gzoom=2; v.gcx=v.rX(far.x,far.y); v.gcy=v.rY(far.x,far.y); p.frames(3);
    p.log("SAT target "+far.name+" src="+c.satSource(far)+" days="+c.satDays(far)+" vs starship/jump="+civ.starshipDaysPerJump()+" charted="+v.charted(far));
    p.shot("sb_galaxy_card");
    p.tap(CivView.C_SAT_KIND); p.log("SAT picker open="+(c.picker.kind==Picker.SAT));
    c.picker.choose(0, Civ.K_SURVEY); p.frames(1); p.shot("sb_sat_picker");
    p.tap(Picker.C_OK); p.log("SAT kind now "+Civ.KIND_NAMES[c.satKind]);
    Civ.Starship sh=civ.transit.get(civ.transit.size()-1);
    p.log("SENT "+sh.name+" kind="+Civ.KIND_NAMES[sh.kind]+" eta="+Math.round(sh.eta));
    for (int i=0;i<30;i++){ civ.tick(1, dep); } p.frames(3); p.shot("sb_galaxy_transit");
    Civ re=Civ.load(civ.save());
    p.log("SAVE transit kind="+re.transit.get(re.transit.size()-1).kind+" base crew="+re.crafts.stream().filter(x->x.kind==Civ.K_STARBASE).map(x->Civ.fmtPop(x.staff)).collect(java.util.stream.Collectors.joining(",")));
    int nd=(int)Math.ceil(sh.eta)+1; for (int i=0;i<nd;i++) civ.tick(1, dep);
    p.log("TRANSIT "+civ.transit.size()+" eta="+(civ.transit.isEmpty()?-1:civ.transit.get(0).eta)); for (Civ.CraftRec x: civ.crafts) p.log("  craft "+x.name+" sys="+x.sys+" kind="+x.kind);
    Civ.CraftRec arr=null; for (Civ.CraftRec x: civ.crafts) if (x.name.equals(sh.name)) arr=x;
    p.log("ARRIVED rec="+(arr!=null)+" inbound="+(arr!=null&&arr.inbound)+" charted="+v.charted(far));
    c.arriveLive();
    p.log("PARKED orbit="+arr.orbit+" host="+arr.host);
    for (int i=0;i<15;i++) { civ.tick(1, dep); c.surveyTick(1); }
    p.log("SURVEY of far: "+c.systemSurveyProgress(far.index)+" days");
    // starving
    v.galaxyOpen=false; p.frames(1);
    civ.res[Civ.FOOD]=0; double before=k.staff; for (int i=0;i<10;i++){ civ.res[Civ.FOOD]=-1; civ.tick(1, dep);} 
    p.log("STARVE crew "+Civ.fmtPop(before)+" -> "+Civ.fmtPop(k.staff)+" active="+civ.baseActive(k));
    for (String e: civ.events) p.log("EV "+e);
  }
}
