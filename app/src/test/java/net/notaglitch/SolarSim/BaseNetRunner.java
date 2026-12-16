package net.notaglitch.SolarSim;
public class BaseNetRunner {
  static void run(BaseNetTest p) throws Exception {
    SimView v=p.v; CivView.tradersOn=false; CivView.flaresOn=false; CivView.starEventsOn=false;
    v.cSeed=7919*4; v.cDirty=true; p.tap(519); p.frames(5); p.tap(CivView.C_TUT_SKIP); v.selected=null; p.frames(1);
    CivView c=v.civView; Civ civ=v.civ; Galaxy g=v.galaxy;
    TestKit.fillMats(civ, v.galaxy); // these builds aren't about recipes
    Sites.on = false; // nor about construction sites (C6)
    Civ.Deposits dep=new Civ.Deposits(){ public double[] of(Civ.Colony cc){ return c.deposits(cc.sys,cc.body,cc.ptype);} };
    for (int t: new int[]{Civ.T_AGE1, Civ.T_AGE2, Civ.T_STATION, Civ.T_LAB, Civ.T_SHIPYARD, Civ.T_STARBASE, Civ.T_SURVEY}) civ.tech[t]=true;
    for (int i=0;i<Civ.NRES;i++) civ.res[i]+=20000;
    Body star=v.anchorBody(), home=c.find(civ.homeBody);
    Civ.Colony hc=civ.colony(civ.homeSys, civ.homeBody);
    // an outpost on one of the home world's moons
    Galaxy.StarSys hs=v.currentSystem; String moon=null;
    for (Galaxy.Planet pl: hs.planets) if (pl.name.equals(civ.homeBody) && !pl.moons.isEmpty()) moon=pl.moons.get(0).name;
    if (moon!=null) { Civ.Colony mc=new Civ.Colony(); mc.sys=hs.index; mc.body=moon; mc.ptype=4; mc.moon=true; mc.mine=1; civ.colonies.add(mc); }
    civ.tick(1, dep); double cap0=hc.cap, cr0=hc.net[Civ.CR];
    // station in a low orbit around the home world
    double r=home.r*3.2, vc=SimView.circularSpeed(home.m, r);
    double[] st={home.x+r, home.y, home.vx, home.vy+vc, 1};
    Civ.CraftRec stn=c.launchWith(home, st, Civ.K_STATION);
    for (int i=0;i<30;i++){ v.step(0.01); c.frame(); }
    civ.tick(1, dep);
    p.log("STATION "+stn.name+" orbit="+stn.orbit+" host="+stn.host+" moon="+moon+" targets="+c.stationTargets(stn).size()+" cap "+Civ.fmtPop(cap0)+" -> "+Civ.fmtPop(hc.cap)+" credits/day "+Civ.fmt(cr0)+" -> "+Civ.fmt(hc.net[Civ.CR])+" over="+(civ.stationOver(hc)!=null));
    v.selected=(Body)stn.body; p.frames(2); v.follow=false; v.camX=home.x; v.camY=home.y+r*0.9;
    Body mb=moon==null?null:c.find(moon); double span=mb==null? r*3 : Math.hypot(mb.x-home.x, mb.y-home.y)*1.3;
    v.zoom=0.8*1080/(2*span); p.frames(30); p.shot("bn_station");
    // two star bases in range of each other + one young base needing crew
    Galaxy.StarSys a=hs, b=null, d2=null;
    for (int n: g.neighbors[a.index]) { b=g.systems.get(n); break; }
    for (int n: g.neighbors[b.index]) { if (n!=a.index) { d2=g.systems.get(n); break; } }
    Civ.CraftRec ka=new Civ.CraftRec(); ka.sys=a.index; ka.kind=Civ.K_STARBASE; ka.name="Starbase A"; ka.orbit=true; ka.host=star.name; ka.staff=55; ka.rx=Double.NaN; 
    Civ.CraftRec kb=new Civ.CraftRec(); kb.sys=b.index; kb.kind=Civ.K_STARBASE; kb.name="Starbase B"; kb.orbit=true; kb.host=b.name; kb.staff=40; civ.crafts.add(kb);
    Civ.CraftRec kd=new Civ.CraftRec(); kd.sys=d2.index; kd.kind=Civ.K_STARBASE; kd.name="Starbase D"; kd.orbit=true; kd.host=d2.name; kd.staff=8; civ.crafts.add(kd);
    // launch A for real so it is on screen
    double ra=Math.hypot(home.x-star.x, home.y-star.y)*1.12, aa=Math.atan2(home.y-star.y, home.x-star.x)+0.35, va=SimView.circularSpeed(star.m, ra);
    Civ.CraftRec live=c.launchWith(home, new double[]{star.x+Math.cos(aa)*ra, star.y+Math.sin(aa)*ra, star.vx-Math.sin(aa)*va, star.vy+Math.cos(aa)*va, 3}, Civ.K_STARBASE);
    for (int i=0;i<30;i++){ v.step(0.01); c.frame(); } live.staff=55;
    p.log("LINKS "+civ.baseLinks().size()+" linked has B="+civ.linkedSystems().contains(b.index)+" D="+civ.linkedSystems().contains(d2.index)+" (D inactive)");
    Body lb=(Body)live.body; v.selected=null; v.follow=false; v.camX=lb.x; v.camY=lb.y; v.zoom=0.6*1080/Math.hypot(lb.x-home.x,lb.y-home.y); p.frames(40); p.shot("bn_convoys");
    // crew ship to D
    v.openGalaxy(); v.gSel=d2; v.gzoom=3; v.gcx=v.rX(b.x,b.y); v.gcy=v.rY(b.x,b.y); p.frames(3);
    Civ.CraftRec src=c.crewSource(d2); p.log("CREW source="+(src==null?null:src.name)+" days="+(src==null?-1:c.crewDays(src,d2)));
    // Dispatch the crew-send command directly: the galaxy card can overlap the HUD in narrow Robolectric layouts.
    if(src==null) throw new AssertionError("Missing crew source for galaxy starbase");
    c.onUi(CivView.C_CREW_SEND); p.frames(20); p.shot("bn_galaxy");
    if(civ.transit.isEmpty()) throw new AssertionError("Crew-send did not create a transit ship; latest toast: "+String.join(" | ",v.toastText));
    Civ.Starship sh=civ.transit.get(civ.transit.size()-1);
    p.log("CREW SENT "+sh.name+" crew="+sh.crew+" eta="+sh.eta+" src now "+Civ.fmtPop(src.staff));
    Civ re=Civ.load(civ.save()); p.log("SAVE crew aboard="+re.transit.get(re.transit.size()-1).crew+" kind="+re.transit.get(re.transit.size()-1).kind);
    int nd=(int)Math.ceil(sh.eta)+1; for (int i=0;i<nd;i++) civ.tick(1, dep);
    p.log("CREW ARRIVED D crew="+Civ.fmtPop(kd.staff)+" active="+civ.baseActive(kd)+" links="+civ.baseLinks().size());
    for (String e: civ.events) if (e.contains("Crew")||e.contains("crew")) p.log("EV "+e);
    v.galaxyOpen=false; p.frames(1);
  }
}
