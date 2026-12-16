package net.notaglitch.SolarSim;
import java.util.*;
/** Phase L1-L4: dockyards cap ships in flight; surface vs orbital departures; ships burn more fuel than orbiters; freighters earn and link; tankers haul fuel; save round trip */
public class LogisticsRunner {
  static void run(LogisticsTest p) throws Exception {
    boolean t0=CivView.tradersOn, f0=CivView.flaresOn, s0=CivView.starEventsOn, r0=CivView.rivalsOn, pi0=Pirates.on, st0=Strand.on;
    Random rnd0=Logistics.rnd;
    Pirates.on=false; Strand.on=false; // the mechanics on their own (PirateTest covers raiders, StrandTest stranded worlds)
    // the lane dice (belt strikes, Supply, Pirates) all roll on the static Logistics.rnd: unseeded it is time-seeded when this test runs
    // alone, and in the full suite it carries whatever PirateTest / SupplyLineTest left in it, so a rock could empty the tanker's hold
    Logistics.rnd=new Random(5);
    try { run0(p); } finally { CivView.tradersOn=t0; CivView.flaresOn=f0; CivView.starEventsOn=s0; CivView.rivalsOn=r0; Pirates.on=pi0; Strand.on=st0; Logistics.rnd=rnd0; }
  }
  static int fails=0;
  static void check(LogisticsTest p, boolean ok, String what){ p.log((ok?"OK   ":"FAIL ")+what); if (!ok) fails++; }
  static void run0(LogisticsTest p) throws Exception {
    SimView v=p.v; CivView.tradersOn=false; CivView.flaresOn=false; CivView.starEventsOn=false; CivView.rivalsOn=false; fails=0;
    v.cSeed=7919*2; v.cDirty=true; p.tap(519); p.frames(5); try { p.tap(CivView.C_TUT_SKIP); } catch (RuntimeException e) {}
    v.selected=null; p.frames(2);
    CivView c=v.civView; Civ civ=v.civ; Galaxy g=v.galaxy;
    Civ.Colony home=civ.colony(civ.homeSys, civ.homeBody); home.port=true;
    p.log("HOME "+home.body+" sys="+home.sys+" mass="+String.format("%.1f",Logistics.worldMass(g,home.sys,home.body)));
    check(p, Logistics.dockBlock(civ, home, false)!=null, "no dockyard before the Jump Drive: "+Logistics.dockBlock(civ, home, false));
    for (int t: new int[]{Civ.T_AGE1, Civ.T_JUMP, Civ.T_STATION, Civ.T_SHIPYARD}) civ.tech[t]=true;
    civ.res[Civ.CR]+=1e5; civ.res[Civ.METAL]+=1e5; civ.res[Civ.FUEL]+=2000; civ.res[Civ.FOOD]+=1e4;
    // Stockpiles are local after the materials update; global resources alone no longer build dockyards.
    for(int k=0;k<Materials.NKEY;k++) civ.addMat(civ.homeSys,k,500);
    boolean rec=civ.recipesOn; civ.recipesOn=false;
    // the home body card offers a dockyard
    v.selected=c.find(civ.homeBody); p.frames(2); boolean offer=false; for (int i=0;i<v.uiN;i++) if (v.ui.get(i).id==CivView.C_DOCK) offer=true;
    check(p, offer, "the home world's card offers a dockyard"); p.shot("log_01_body_card");
    v.socialMenu=false; // Dismiss popover after drawing the body card; it intercepts taps beneath it.
    p.tap(CivView.C_DOCK); p.log("TOAST "+String.join(" / ", v.toastText));
    check(p, civ.docks.size()==1 && !civ.docks.get(0).orbit && Logistics.capacity(civ)==2, "surface dockyard Lv1 holds 2 ships in flight (cap "+Logistics.capacity(civ)+")");
    v.selected=null;
    // a second colony system 1-3 jumps away, with a port
    Galaxy.StarSys far=null; int fj=0;
    for (Galaxy.StarSys st: g.systems) { if (st.index==civ.homeSys || st.planets.isEmpty()) continue; int j=Logistics.jumps(civ,g,civ.homeSys,st.index); if (j>=1 && j<=2) { far=st; fj=j; break; } }
    Civ.Colony fc=new Civ.Colony(); fc.sys=far.index; fc.body=far.planets.get(0).name; fc.ptype=far.planets.get(0).type; fc.settled=true; fc.pop=50; fc.port=true; fc.sysName=far.name; civ.colonies.add(fc);
    for(int k=0;k<Materials.NKEY;k++) civ.addMat(fc.sys,k,500);
    p.log("FAR "+far.name+" "+fj+" jumps");
    Logistics.Dock d=civ.docks.get(0);
    for (int i=0;i<3;i++) check(p, Logistics.buildShip(civ, d, Logistics.V_FREIGHTER)==null, "build freighter "+(i+1));
    for (Logistics.Vessel s: civ.vessels) s.to=far.index;
    double fuel0=civ.res[Civ.FUEL], cr0=civ.res[Civ.CR];
    int maxFly=0; boolean berthWait=false; boolean linkedWhile=false;
    for (int day=0; day<120; day++) { civ.day+=1; Logistics.day(civ, g, 1); maxFly=Math.max(maxFly, Logistics.inFlight(civ));
      for (Logistics.Vessel s: civ.vessels) if (s.wait!=null && s.wait.startsWith("Waiting for a berth")) berthWait=true;
      if (civ.linkedSystems().contains(far.index)) linkedWhile=true; }
    double burnt=fuel0-civ.res[Civ.FUEL]; double earned=civ.res[Civ.CR]-cr0;
    p.log(String.format("RUN 120d: max in flight %d, fuel burnt %.0f, credits %.0f, trips %d", maxFly, burnt, earned, civ.vessels.stream().mapToInt(s->s.trips).sum()));
    check(p, maxFly==2 && berthWait, "Lv1 dockyard keeps 2 of 3 freighters flying, the third waits for a berth");
    check(p, burnt>0 && earned>0, "runs burn fuel and earn credits");
    check(p, linkedWhile, "a running freighter links "+far.name+" into the network");
    // raise the dockyard: all three fly
    v.selected=c.find(civ.homeBody); p.frames(1); p.tap(CivView.C_DOCK); v.selected=null;
    check(p, d.level==2 && Logistics.capacity(civ)==4, "dockyard Lv2 holds 4");
    int mf=0; for (int day=0; day<60; day++) { Logistics.day(civ, g, 1); mf=Math.max(mf, Logistics.inFlight(civ)); }
    check(p, mf==3, "after the upgrade all 3 fly (max "+mf+")");
    // L6: every level's cap (2, 4, 7, 11, 16 ships in flight)
    boolean capsOk=true; StringBuilder caps=new StringBuilder();
    for (int lv=1; lv<=Logistics.MAX_LEVEL; lv++) { d.level=lv; int cp=Logistics.capacity(civ); caps.append(lv).append(':').append(cp).append(' '); if (cp!=new int[]{0,2,4,7,11,16}[lv]) capsOk=false; }
    d.level=2;
    check(p, capsOk, "dockyard levels 1-5 hold 2, 4, 7, 11, 16 ships in flight ("+caps.toString().trim()+")");
    // ships burn more than orbiters: a freighter's 5 runs vs a station's launch
    Logistics.Vessel s0=civ.vessels.get(0);
    double trip=Logistics.tripFuel(civ, g, s0, fj), orb=civ.launchFuel(Civ.K_STATION, civ.launchDv());
    p.log(String.format("FUEL freighter run %.0f (x5 = %.0f) vs a station's whole launch %.0f", trip, trip*5, orb));
    check(p, trip*5 > orb, "a working freighter burns more than an orbiter's one-off launch");
    // orbital vs surface departures from the same world
    Civ.CraftRec st=new Civ.CraftRec(); st.kind=Civ.K_STATION; st.orbit=true; st.sys=fc.sys; st.host=fc.body; st.name="Test Station"; civ.crafts.add(st);
    check(p, Logistics.buildDock(civ, fc, true)==null, "orbital dockyard at "+fc.body);
    Logistics.Dock od=Logistics.dockAt(civ, fc.sys, fc.body);
    check(p, od!=null && od.orbit, "it is in orbit");
    check(p, od!=null && Logistics.capacity(civ)==Logistics.DOCK_CAP[d.level]+Logistics.DOCK_CAP[od.level], "dockyards add up: Lv"+d.level+" + Lv"+(od==null?0:od.level)+" hold "+Logistics.capacity(civ));
    check(p, Logistics.buildShip(civ, od, Logistics.V_FREIGHTER)==null, "freighter at the orbital dock");
    Logistics.Vessel so=civ.vessels.get(civ.vessels.size()-1);
    Logistics.Vessel ss=new Logistics.Vessel(); ss.kind=Logistics.V_FREIGHTER; ss.sys=fc.sys; ss.dock=fc.body; // the same hull as if it left the surface
    Logistics.Dock tmp=new Logistics.Dock(); tmp.sys=fc.sys; tmp.body="__surface"; tmp.orbit=false; civ.docks.add(tmp); ss.dock="__surface";
    double fo=Logistics.tripFuel(civ,g,so,fj), fs=Logistics.tripFuel(civ,g,ss,fj); civ.docks.remove(tmp);
    p.log(String.format("DEPART orbital %.0f vs surface %.0f fuel", fo, fs));
    check(p, fo < fs, "orbital departures are cheaper than surface ones");
    // tanker: a harvester in a third, unlinked system
    Galaxy.StarSys gas=null; for (Galaxy.StarSys x: g.systems) { if (x.index==civ.homeSys || x==far) continue; int j=Logistics.jumps(civ,g,civ.homeSys,x.index); if (j>=1 && j<=3 && !civ.linkedSystems().contains(x.index)) { gas=x; break; } }
    Civ.CraftRec hv=new Civ.CraftRec(); hv.kind=Civ.K_HARVEST; hv.orbit=true; hv.sys=gas.index; hv.host=gas.planets.isEmpty()?gas.name:gas.planets.get(0).name; hv.name="Test Harvester"; civ.crafts.add(hv);
    check(p, Logistics.buildShip(civ, d, Logistics.V_TANKER)==null, "build a tanker");
    Logistics.Vessel tk=civ.vessels.get(civ.vessels.size()-1); tk.to=gas.index;
    check(p, Logistics.destinations(civ, g, tk).contains(gas.index), "the harvester's system is a destination");
    double hauled0=civ.shipFuelHauled; int ev0=civ.events.size(); for (int day=0; day<200 && tk.trips==0; day++) Logistics.day(civ, g, 1);
    p.log(String.format("TANKER %s: %d trips, hauled %.0f, a run costs %.0f, rock risk a leg %.3f (%d belts on the route)", tk.name, tk.trips, civ.shipFuelHauled-hauled0, Logistics.tripFuel(civ,g,tk,Logistics.jumps(civ,g,d.sys,gas.index)),
        Logistics.legRisk(civ,g,tk)[0], Logistics.exposure(civ,g,d.sys,gas.index)[0]));
    for (int i=ev0;i<civ.events.size();i++) if (civ.events.get(i).startsWith(tk.name)) p.log("TANKER EVENT "+civ.events.get(i));
    check(p, tk.trips>0 && civ.shipFuelHauled>hauled0, "the tanker brings fuel home");
    // L3: asteroid belts and miners
    int sysN=0, belts=0, gapBelts=0; double richSum=0;
    for (Galaxy.StarSys x: g.systems) { if (x.planets.isEmpty()) continue; sysN++; double br=Galaxy.beltRich(x); if (br>0) { belts++; richSum+=br; } }
    { int gapC=0, lastRocky=0, giantsOnly=0, rockyOnly=0, notable=0; StringBuilder kinds=new StringBuilder();
      for (Galaxy.StarSys x: g.systems) { if (x.planets.isEmpty()) continue; if (x.special>=0 || x.hz>=0 || x.mag>=0) notable++;
        ArrayList<Galaxy.Planet> ps=new ArrayList<>(); for (Galaxy.Planet q: x.planets) if (q.host<0) ps.add(q); ps.sort((a1,b1)->Double.compare(a1.a,b1.a));
        boolean gp=false, anyR=false, anyG=false; for (int i=0;i<ps.size();i++){ boolean gi=ps.get(i).type==7||ps.get(i).type==8; if (gi) anyG=true; else anyR=true; if (i+1<ps.size() && !gi && (ps.get(i+1).type==7||ps.get(i+1).type==8)) gp=true; }
        if (gp) gapC++; if (!anyR) giantsOnly++; if (!anyG) rockyOnly++; if (ps.size()>0 && ps.get(ps.size()-1).type!=7 && ps.get(ps.size()-1).type!=8) lastRocky++; }
      p.log("BELTDIAG rocky->giant pair "+gapC+", last world rocky "+lastRocky+", giants only "+giantsOnly+", rocky only "+rockyOnly+", special/hazard/magnetar "+notable); }
    p.log(String.format("BELTS %d of %d systems with planets have a belt (mean richness %.2f)", belts, sysN, belts>0?richSum/belts:0));
    check(p, belts > sysN*0.15 && belts < sysN*0.7, "asteroid belts in many systems, not all ("+belts+" of "+sysN+")");
    civ.tech[Civ.T_ASTTRACK]=false;
    check(p, Logistics.buildShip(civ, d, Logistics.V_MINER)!=null, "no miner before Asteroid Tracking");
    civ.tech[Civ.T_ASTTRACK]=true;
    check(p, Logistics.buildShip(civ, d, Logistics.V_MINER)==null, "build a miner");
    Logistics.Vessel mn=civ.vessels.get(civ.vessels.size()-1);
    Galaxy.StarSys bs=null; int bj=0;
    for (Galaxy.StarSys x: g.systems) { if (Galaxy.beltRich(x)<=0) continue; int j=Logistics.jumps(civ,g,d.sys,x.index); if (j>=0 && j<=Logistics.MINER_RANGE && (bs==null || j<bj)) { bs=x; bj=j; } } // the nearest belt
    p.log(bs!=null ? "NEAREST BELT "+bs.name+" at "+bj+" jumps" : "NEAREST BELT none within range: giving a nearby system one");
    if (bs==null) for (Galaxy.StarSys x: g.systems) { int j=Logistics.jumps(civ,g,d.sys,x.index); if (j>=1 && j<=2 && !x.planets.isEmpty() && x.planets.size()>=2) {
      double oa=0; for (Galaxy.Planet q: x.planets) if (q.host<0) oa=Math.max(oa,q.a);
      if (oa<=0) continue; // every world circles a companion star: no orbit to set a belt beyond
      x.extras=(x.extras==null?"":x.extras+";")+"belt/"+(oa*1.4)+"/"+(oa*1.9)+"/45/1.0"; bs=x; bj=j; break; } }
    check(p, bs!=null, "a belt within "+Logistics.MINER_RANGE+" jumps of home");
    check(p, !Logistics.destinations(civ, g, mn).contains(bs.index) || bs.index==d.sys || bs.visited || civ.hasColonyIn(bs.index), "an unexplored belt is not offered");
    bs.visited=true;
    check(p, Logistics.destinations(civ, g, mn).contains(bs.index), "an explored belt is offered to the miner");
    check(p, !Logistics.destinations(civ, g, mn).contains(gas.index) || Galaxy.beltRich(gas)>0, "beltless systems are not offered to the miner");
    // park the other ships so the miner has a berth
    HashMap<Logistics.Vessel,Integer> routes=new HashMap<>(); for (Logistics.Vessel s: civ.vessels) routes.put(s, s.to);
    for (Logistics.Vessel s: civ.vessels) if (s!=mn) { s.to=-1; s.state=Logistics.DOCKED; s.eta=0; }
    mn.to=bs.index;
    double[] st0=civ.matStock.get(d.sys)==null?new double[Materials.NKEY]:civ.matStock.get(d.sys).clone(); double met0=civ.res[Civ.METAL];
    boolean sawMining=false; int days=0;
    for (; days<300 && mn.trips<3; days++) { Logistics.day(civ, g, 1); if (mn.state==Logistics.MINING) sawMining=true; }
    double[] st1=civ.matStock.get(d.sys);
    double ti=st1[Materials.K_TITANIUM]-st0[Materials.K_TITANIUM], rare=st1[Materials.K_RARE]-st0[Materials.K_RARE], iron=st1[Materials.K_IRON]-st0[Materials.K_IRON];
    p.log(String.format("MINER %s at %s (%d jumps, richness %.2f): %d runs in %d days · +%.0f structurals, +%.0f iron, +%.1f titanium, +%.2f rare metals · %.0f fuel a run",
        mn.name, bs.name, bj, Galaxy.beltRich(bs), mn.trips, days, civ.res[Civ.METAL]-met0, iron, ti, rare, Logistics.tripFuel(civ,g,mn,bj)));
    check(p, sawMining, "the miner stops to work the belt");
    check(p, mn.trips==3 && ti>0 && rare>0 && iron>0, "three runs bring home iron, titanium and rare metals");
    // one jump out a miner must beat the home trickle; two jumps out the lanes can be long, so it only has to come close
    double want = bj<=1 ? 0.16 : 0.10;
    if (bj<=2) check(p, ti/days > want, String.format("a miner %d jumps out earns its keep in titanium (%.2f a day vs %.2f)", bj, ti/days, want));
    else check(p, ti/days > 0.05, String.format("a miner %d jumps out still brings titanium home (%.2f a day; far belts pay less by design)", bj, ti/days));
    // L6: a belt never runs out: keep mining to 15 runs, every run fills the same hold and the richness never drops
    double rich0=Galaxy.beltRich(bs), holdMin=1e9, holdMax=0; int works=0; boolean wasMining=mn.state==Logistics.MINING;
    for (int dd=0; dd<4000 && mn.trips<15 && civ.vessels.contains(mn); dd++) {
      civ.res[Civ.FUEL]=Math.max(civ.res[Civ.FUEL], 2000);
      Logistics.day(civ, g, 1);
      boolean now=mn.state==Logistics.MINING;
      if (now && !wasMining) { works++; holdMin=Math.min(holdMin, mn.cargo); holdMax=Math.max(holdMax, mn.cargo); }
      wasMining=now;
    }
    p.log(String.format("BELT %s after %d runs: richness %.2f -> %.2f, hold at the rocks %.1f..%.1f over %d visits", bs.name, mn.trips, rich0, Galaxy.beltRich(bs), holdMin, holdMax, works));
    check(p, mn.trips>=15 && works>=10 && Galaxy.beltRich(bs)==rich0 && holdMax>0 && holdMax-holdMin<1e-9, "a belt never runs out: 15 runs, every hold as full as the first");
    for (Logistics.Vessel s: civ.vessels) if (s!=mn) s.to=routes.get(s);
    // out of fuel: ships wait
    civ.res[Civ.FUEL]=0; for (Logistics.Vessel s: civ.vessels) { s.state=Logistics.DOCKED; s.eta=0; }
    Logistics.day(civ, g, 1);
    check(p, Logistics.inFlight(civ)==0 && civ.vessels.get(0).wait!=null && civ.vessels.get(0).wait.startsWith("Waiting for fuel"), "no fuel: every ship waits ("+civ.vessels.get(0).wait+")");
    // save round trip
    civ.res[Civ.FUEL]=500; Logistics.day(civ, g, 1);
    Civ re=Civ.load(civ.save());
    check(p, re.docks.size()==civ.docks.size() && re.vessels.size()==civ.vessels.size() && re.vesselSeq==civ.vesselSeq && re.docks.get(0).level==2 && re.vessels.get(0).to==far.index && re.vessels.get(0).state==civ.vessels.get(0).state, "dockyards and ships survive a save");
    // the fleet list
    civ.recipesOn=rec; c.openOverlay(CivView.O_COLONIES); c.scroll=0; p.frames(2);
    for (int k=0;k<12;k++){ c.scroll+=600; p.frames(1);} p.shot("log_02_fleet");
    c.overlay=CivView.O_NONE; p.frames(1);
    // the galaxy map shows the routes and the ships flying them
    for (Logistics.Vessel s: civ.vessels) if (s.to>=0) { s.state=Logistics.OUT; s.total=20; s.eta=6+civ.vessels.indexOf(s)*3; }
    v.openGalaxy(); v.gzoom=Math.max(v.gzoom, 2.5); p.frames(3); p.shot("log_03_galaxy");
    // L4: convoys, hold, escorts and route hazards
    v.galaxyOpen=false; p.frames(1);
    Logistics.rnd=new Random(7); civ.res[Civ.FUEL]=20000; civ.res[Civ.CR]+=1e5; civ.res[Civ.METAL]+=1e5; d.level=4;
    for (Logistics.Vessel s: civ.vessels) { s.state=Logistics.DOCKED; s.eta=0; s.to=-1; s.hold=false; s.convoy=0; s.wait=null; }
    while (true) { int n=0; for (Logistics.Vessel s: civ.vessels) if (s.kind==Logistics.V_FREIGHTER && s.sys==d.sys && s.dock.equals(d.body)) n++; if (n>=4) break; Logistics.buildShip(civ, d, Logistics.V_FREIGHTER); }
    ArrayList<Logistics.Vessel> fr=new ArrayList<>(); for (Logistics.Vessel s: civ.vessels) if (s.kind==Logistics.V_FREIGHTER && s.sys==d.sys && s.dock.equals(d.body)) fr.add(s);
    fr.get(0).hold=true; fr.get(1).hold=true; fr.get(0).to=far.index; fr.get(1).to=far.index;
    Logistics.day(civ, g, 1);
    check(p, fr.get(0).state==Logistics.DOCKED && fr.get(0).wait!=null && fr.get(0).wait.startsWith("Holding"), "two ships on hold wait for a third: "+fr.get(0).wait);
    fr.get(2).hold=true; fr.get(2).to=far.index;
    Logistics.day(civ, g, 1);
    Logistics.Vessel f0=fr.get(0);
    check(p, f0.state==Logistics.OUT && fr.get(1).state==Logistics.OUT && fr.get(2).state==Logistics.OUT && f0.convoy!=0 && f0.convoy==fr.get(1).convoy && f0.convoy==fr.get(2).convoy, "with three ready, all three leave as one convoy (id "+f0.convoy+")");
    check(p, Logistics.groupSize(civ, f0)==3 && f0.eta==fr.get(2).eta, "the convoy shares one timetable: "+Logistics.status(civ, g, f0));
    fr.get(3).to=far.index; Logistics.day(civ, g, 1);
    check(p, fr.get(3).convoy==f0.convoy && Logistics.groupSize(civ, f0)==4, "a ship leaving a day later catches up and joins (convoy of "+Logistics.groupSize(civ, f0)+")");
    civ.tech[Civ.T_WARSHIP]=false;
    check(p, Logistics.buildShip(civ, d, Logistics.V_ESCORT)!=null, "no escorts before Warships");
    civ.tech[Civ.T_WARSHIP]=true;
    check(p, Logistics.buildShip(civ, d, Logistics.V_ESCORT)==null, "build an escort");
    Logistics.Vessel es=civ.vessels.get(civ.vessels.size()-1);
    check(p, Logistics.destinations(civ, g, es).contains(far.index), "an escort is offered the routes your ships fly");
    es.to=far.index; Logistics.day(civ, g, 1);
    check(p, es.convoy==f0.convoy && Logistics.groupEscorts(civ, f0)==1, "the escort joins the convoy within the window ("+Logistics.status(civ, g, f0)+")");
    // a war: the far system holds an enemy colony
    Civ.Rival foe; if (civ.rivals.isEmpty()) { foe=new Civ.Rival(); foe.id=91; foe.name="Testari"; foe.polity="Union"; foe.color=Civ.RIVAL_COLORS[foe.id % Civ.RIVAL_COLORS.length]; civ.rivals.add(foe); } else foe=civ.rivals.get(0);
    boolean war0=foe.war; foe.war=true; foe.gone=false;
    Civ.RCol enemy=new Civ.RCol(); enemy.rival=foe.id; enemy.sys=far.index; enemy.body="Enemy Hold"; enemy.ptype=3; enemy.pop=100; enemy.cap=200; civ.rcols.add(enemy);
    int[] ex=Logistics.exposure(civ, g, d.sys, far.index);
    check(p, ex[1]>=1, "the route crosses enemy space ("+ex[1]+" systems, "+ex[0]+" belts)");
    Logistics.Vessel lone=new Logistics.Vessel(); lone.kind=Logistics.V_FREIGHTER; lone.sys=d.sys; lone.dock=d.body; lone.to=far.index;
    double rLone=Logistics.legRisk(civ, g, lone)[1], rConv=Logistics.legRisk(civ, g, f0)[1];
    p.log(String.format("RISK raid per leg: lone %.3f, convoy of %d with %d escort %.3f · round trip safe: lone %.0f%%, convoy+2 escorts %.0f%%", rLone, Logistics.groupSize(civ,f0), Logistics.groupEscorts(civ,f0), rConv,
        100*Logistics.safeRun(civ,g,lone,1,0), 100*Logistics.safeRun(civ,g,lone,3,2)));
    check(p, rLone>0 && rConv < rLone*0.5, "a convoy with an escort is far safer per ship than a lone ship");
    // L6: a convoy starts at 3: two ships leaving together fly as a pair, with no convoy protection; a third makes it a convoy
    for (Logistics.Vessel s: civ.vessels) { s.state=Logistics.DOCKED; s.eta=0; s.convoy=0; s.to=-1; s.hold=false; s.wait=null; }
    fr.get(0).to=far.index; fr.get(1).to=far.index; Logistics.day(civ, g, 1);
    int pair=Logistics.groupSize(civ, fr.get(0)); double rPair=Logistics.legRisk(civ, g, fr.get(0))[1]; String pairSt=Logistics.status(civ, g, fr.get(0));
    fr.get(2).to=far.index; Logistics.day(civ, g, 1);
    int trio=Logistics.groupSize(civ, fr.get(0)); double rTrio=Logistics.legRisk(civ, g, fr.get(0))[1]; String trioSt=Logistics.status(civ, g, fr.get(0));
    p.log(String.format("PAIR %d ships, raid %.3f (%s) · TRIO %d ships, raid %.3f (%s)", pair, rPair, pairSt, trio, rTrio, trioSt));
    check(p, pair==2 && Math.abs(rPair-rLone)<1e-12 && !pairSt.contains("convoy"), "two ships together are not a convoy: same risk as a lone ship");
    check(p, trio==3 && rTrio < rLone*0.6 && trioSt.contains("convoy of 3"), "the third ship makes it a convoy, and each ship's risk drops");
    // live: lone ships vs a convoy on the same war route, many runs
    for (Logistics.Vessel s: civ.vessels) { s.state=Logistics.DOCKED; s.eta=0; s.convoy=0; s.to=-1; s.hold=false; }
    v.toastText.clear();
    // convoy group: the 4 freighters + escort hold for each other; lone group: 4 fresh freighters at the orbital dock, no hold, leaving on their own days
    for (Logistics.Vessel s: fr) { s.to=far.index; s.hold=true; } es.to=far.index; es.hold=true;
    ArrayList<Logistics.Vessel> lones=new ArrayList<>();
    for (int k=0;k<Materials.NKEY;k++) civ.addMat(od.sys, k, 500); // Phase C1: ships are built from the dock's own system's stock
    for (int k=0;k<4;k++) { Logistics.buildShip(civ, od, Logistics.V_FREIGHTER); lones.add(civ.vessels.get(civ.vessels.size()-1)); }
    od.level=5; d.level=5;
    int convRuns=0, loneRuns=0, convLost=0, loneLost=0; int[] tr0=new int[lones.size()];
    for (int day=0; day<400; day++) {
      for (int k=0;k<lones.size();k++) { Logistics.Vessel s=lones.get(k); if (civ.vessels.contains(s) && s.state==Logistics.DOCKED && s.to<0 && day%(3+k*4)==0) s.to=far.index; } // stagger them: they rarely meet
      int before=civ.vessels.size(); java.util.HashSet<Logistics.Vessel> was=new java.util.HashSet<>(civ.vessels);
      Logistics.day(civ, g, 1);
      for (Logistics.Vessel s: was) if (!civ.vessels.contains(s)) { if (fr.contains(s) || s==es) convLost++; else if (lones.contains(s)) loneLost++; }
      for (Logistics.Vessel s: lones) if (civ.vessels.contains(s) && s.state==Logistics.DOCKED) s.to=-1;
    }
    for (Logistics.Vessel s: fr) convRuns+=s.trips; for (Logistics.Vessel s: lones) loneRuns+=s.trips;
    double cr=convLost/(double)Math.max(1,convRuns+convLost), lr=loneLost/(double)Math.max(1,loneRuns+loneLost);
    p.log(String.format("WAR RUNS convoy: %d runs, %d lost (%.0f%%) · lone: %d runs, %d lost (%.0f%%) · events: %d lost, %d struck", convRuns, convLost, cr*100, loneRuns, loneLost, lr*100, civ.shipsLost, civ.shipsDented));
    for (String e: civ.events) if (e.contains("raiders") || e.contains("rock")) { p.log("EVENT "+e); break; }
    check(p, loneLost>0 && cr < lr, "at war, convoys lose a smaller share of their ships than lone ships");
    // save: hold and convoy survive
    Logistics.Vessel hv2=null; for (Logistics.Vessel s: civ.vessels) if (s.hold) { hv2=s; break; }
    Civ re2=Civ.load(civ.save()); boolean holdOk=false; for (Logistics.Vessel s: re2.vessels) if (hv2!=null && s.name.equals(hv2.name)) holdOk=s.hold && s.convoy==hv2.convoy && s.state==hv2.state;
    check(p, holdOk, "hold and convoy survive a save");
    // the galaxy map: a convoy in formation
    for (Logistics.Vessel s: civ.vessels) { s.state=Logistics.DOCKED; s.convoy=0; s.to=-1; s.hold=false; }
    for (Logistics.Vessel s: fr) s.to=far.index; es.to=far.index; civ.res[Civ.FUEL]=5000; Logistics.day(civ, g, 1);
    for (Logistics.Vessel s: civ.vessels) if (s.state==Logistics.OUT) s.eta=s.total*0.5;
    v.openGalaxy(); Galaxy.StarSys hs=g.systems.get(d.sys); v.gzoom=Math.max(v.gzoom, 3.5); p.frames(3); p.shot("log_05_convoy");
    v.galaxyOpen=false; c.openOverlay(CivView.O_COLONIES); c.scroll=0; p.frames(2); for (int k=0;k<12;k++){ c.scroll+=600; p.frames(1);} p.shot("log_06_fleet_convoy"); c.overlay=CivView.O_NONE; p.frames(1);
    // the ships seen in their systems: one leaving home for the edge, one coming home, the rest waiting at the dock
    { Logistics.Vessel lv=null, bk=null; boolean paused0=v.paused; v.paused=true;
      for (Logistics.Vessel s: civ.vessels) if (s.sys==d.sys && s.to>=0 && s.to!=s.sys) { if (lv==null) lv=s; else if (bk==null) bk=s; }
      HashMap<Logistics.Vessel,double[]> keep=new HashMap<>(); for (Logistics.Vessel s: civ.vessels) keep.put(s, new double[]{s.state, s.eta, s.total, s.convoy});
      for (Logistics.Vessel s: civ.vessels) { s.state=Logistics.DOCKED; s.convoy=0; }
      lv.state=Logistics.OUT; lv.total=20; lv.eta=19.2; lv.convoy=0;
      bk.state=Logistics.BACK; bk.total=20; bk.eta=1.4; bk.convoy=0;
      v.galaxyOpen=false; v.storeCurrentSystem(); v.loadSystem(g.systems.get(d.sys)); v.galaxyOpen=false; c.newsQ.clear(); v.toastText.clear();
      Body sun=v.anchorBody(); double far2=0; for (Body b: v.bodies) if (b.alive && !b.star && !b.debris && b.craft==0 && !b.moon) far2=Math.max(far2, Math.hypot(b.x-sun.x,b.y-sun.y));
      v.selected=null; v.follow=false; v.camX=sun.x; v.camY=sun.y; v.zoom=v.getWidth()/(2.8*far2); p.frames(3); c.newsQ.clear(); v.toastText.clear(); p.frames(1);
      int inHome=c.vesselsDrawn; p.shot("log_07_ships_home");
      p.log("SHIPS home system: "+inHome+" drawn of "+civ.vessels.size()+" ("+lv.name+" leaving, "+bk.name+" coming home)");
      int mine=0; for (Logistics.Vessel s: civ.vessels) { if (s.sys==d.sys) mine++; p.log("SHIP "+s.name+" kind "+s.kind+" sys "+s.sys+" dock "+s.dock+" to "+s.to+" state "+s.state); }
      check(p, inHome==mine, "every ship of this system's docks shows in it ("+inHome+"/"+mine+")");
      // gravity paths: leaving and coming home cross the edge on the side the far star lies on the galaxy map
      { Body sun0=v.anchorBody(); double edge=c.vesselEdge(sun0); double[] pr=new double[1];
        Galaxy.StarSys hereS=g.systems.get(d.sys), farS=g.systems.get(lv.to); double dir=c.mapDir(hereS, farS);
        for (Logistics.Vessel s: new Logistics.Vessel[]{lv, bk}) {
          CivView.Leg L=c.legOf(s, d.sys, sun0, edge, pr);
          check(p, L!=null, s.name+" has a leg in its home system");
          if (L==null) continue;
          double[] e = L.to==null ? L.b0 : L.a0; // its edge end
          double ang=Math.atan2(e[1], e[0]), off=Math.abs(Math.IEEEremainder(ang-dir, 2*Math.PI));
          int n=L.px.length-1; double chord=Math.hypot(L.px[n]-L.px[0], L.py[n]-L.py[0]), bend=0, inner=1e18;
          for (int k=0;k<=n;k++) { double cx=L.px[k]-L.px[0], cy=L.py[k]-L.py[0]; bend=Math.max(bend, Math.abs(cx*(L.py[n]-L.py[0])-cy*(L.px[n]-L.px[0]))/Math.max(1e-9,chord)); inner=Math.min(inner, Math.hypot(L.px[k],L.py[k])); }
          double miss=Math.hypot(L.px[n]-L.b0[0], L.py[n]-L.b0[1]);
          p.log(String.format("PATH %s %s: edge side off the map direction by %.1f deg, bends %.1f%% of its length, ends %.2f%% off, nearest the star %.1f (star r %.1f)", s.name, L.to==null?"leaving":"coming in", Math.toDegrees(off), 100*bend/chord, 100*miss/chord, inner, sun0.r));
          check(p, off<1e-6, s.name+" crosses the edge on its far star's side");
          check(p, bend>chord*0.01, s.name+" follows a path bent by gravity, not a straight line");
          check(p, miss<chord*0.08, s.name+"'s path reaches the other end");
          check(p, inner>sun0.r*2, s.name+" never flies through the star");
        } }
      p.shot("log_07b_ships_home_after");
      // a busy network: many ships on the route, both ways, at every stage
      { ArrayList<Logistics.Vessel> extra=new ArrayList<>();
        for (int i=0;i<14;i++) { Logistics.Vessel x=new Logistics.Vessel(); x.name="Traffic "+i; x.kind=new int[]{Logistics.V_FREIGHTER,Logistics.V_FREIGHTER,Logistics.V_TANKER,Logistics.V_MINER}[i%4]; x.sys=d.sys; x.dock=lv.dock; x.to=lv.to; x.total=20; x.trips=i;
          x.state=i%2==0?Logistics.OUT:Logistics.BACK; double fh=0.01+0.0075*i; x.eta=x.state==Logistics.OUT? x.total*(1-fh) : x.total*fh; extra.add(x); civ.vessels.add(x); }
        p.frames(1); p.shot("log_09_traffic"); p.log("TRAFFIC drawn "+c.vesselsDrawn);
        civ.vessels.removeAll(extra);
        // showcase: four routes to the nearest stars, every kind, both ways, at every stage of the leg
        Galaxy.StarSys hs0=g.systems.get(d.sys); ArrayList<Galaxy.StarSys> near=new ArrayList<>();
        for (Galaxy.StarSys x: g.systems) if (x.index!=d.sys && !x.planets.isEmpty()) near.add(x);
        near.sort((q1,q2)->Double.compare(Math.hypot(q1.x-hs0.x,q1.y-hs0.y), Math.hypot(q2.x-hs0.x,q2.y-hs0.y)));
        int[] kinds={Logistics.V_FREIGHTER,Logistics.V_TANKER,Logistics.V_MINER,Logistics.V_FREIGHTER};
        java.util.Random rr=new java.util.Random(3);
        for (int r=0;r<4;r++) for (int i=0;i<9;i++) { Logistics.Vessel x=new Logistics.Vessel(); x.name="Show "+r+"."+i; x.kind=i==4?Logistics.V_ESCORT:kinds[r]; x.sys=d.sys; x.dock=lv.dock; x.to=near.get(r).index; x.total=20; x.trips=100+r*10+i;
          x.state=i%2==0?Logistics.OUT:Logistics.BACK; double fh=0.012+0.1*rr.nextDouble(); x.eta=x.state==Logistics.OUT? x.total*(1-fh) : x.total*fh; extra.add(x); civ.vessels.add(x); }
        Body sunS=v.anchorBody(); double farS=0; for (Body b: v.bodies) if (b.alive && !b.star && !b.debris && b.craft==0 && !b.moon) farS=Math.max(farS, Math.hypot(b.x-sunS.x,b.y-sunS.y));
        v.camX=sunS.x; v.camY=sunS.y; v.zoom=v.getWidth()/(3.0*farS); p.frames(1); p.shot("show_1_network");
        Body dockW=c.find(lv.dock); v.camX=dockW.x; v.camY=dockW.y; v.zoom=v.getWidth()/(1.1*farS); p.frames(1); p.shot("show_2_dock_closeup");
        v.camX=sunS.x+(dockW.x-sunS.x)*0.5; v.camY=sunS.y+(dockW.y-sunS.y)*0.5; v.zoom=v.getWidth()/(1.8*farS); p.frames(1); p.shot("show_3_inner");
        // encounters, played out where they happen: one skirmish per weapon, each shot mid-fight and at its end
        {
          p.frames(1); Logistics.Vessel cx0=null; for (Logistics.Vessel x: extra) if (civ.vessels.contains(x) && x.kind==Logistics.V_FREIGHTER && x.state==Logistics.OUT && c.vesselAt.containsKey(x.name)) { cx0=x; break; }
          double[] at0=cx0==null?null:c.vesselAt.get(cx0.name);
          check(p, at0!=null, "a ship near home is placed on its lane for a skirmish");
          if (at0!=null) {
            v.selected=null; v.follow=false; v.camX=sunS.x+at0[0]; v.camY=sunS.y+at0[1]; v.zoom=v.getWidth()/(0.9*farS);
            civ.res[Civ.METAL]+=50; civ.res[Civ.FUEL]+=50;
            Logistics.Vessel esc=null; for (Logistics.Vessel x: extra) if (x.kind==Logistics.V_ESCORT) { esc=x; break; }
            Civ.Rival rvC=null; for (Civ.Rival x: civ.rivals) if (!x.gone) { rvC=x; break; }
            Object[][] cases={
              {"clash_1_pd", Weapon.PD, Clash.PIRATE, Clash.SUNK, 0},
              {"clash_2_rail", Weapon.RAIL, Clash.PIRATE, Clash.DROVE_OFF, 0},
              {"clash_3_missiles", Weapon.MISSILE, Clash.PIRATE, Clash.SUNK, 0},
              {"clash_4_convoy", Weapon.RAIL, Clash.PIRATE, Clash.SUNK, 2},
              {"clash_5_plundered", Weapon.NONE, Clash.PIRATE, Clash.PLUNDERED, 0},
              {"clash_6_seized", Weapon.NONE, Clash.PIRATE, Clash.SEIZED, 0},
              {"clash_7_rival", Weapon.PD, Clash.RIVAL, Clash.LOST, 0},
              {"clash_8_rock", Weapon.PD, Clash.ROCK, Clash.STRUCK, 0}};
            int oldConvoy=cx0.convoy;
            for (Object[] k: cases) {
              civ.clashes.clear(); c.clashFx.clear(); c.clashPulses.clear();
              cx0.weapon=(Integer) k[1];
              ArrayList<Logistics.Vessel> mates=new ArrayList<>();
              if ((Integer) k[4]>0) { cx0.convoy=777; for (int i=0;i<(Integer) k[4];i++) { Logistics.Vessel e2=new Logistics.Vessel(); e2.name="Guard "+i; e2.kind=Logistics.V_ESCORT; e2.weapon=i==0?Weapon.MISSILE:Weapon.PD; e2.convoy=777; e2.sys=cx0.sys; e2.to=cx0.to; e2.state=Logistics.OUT; e2.total=cx0.total; e2.eta=cx0.eta; e2.dock=cx0.dock; e2.trips=cx0.trips; mates.add(e2); civ.vessels.add(e2); } }
              Clash cl=Clash.add(civ, d.sys, (Integer) k[2], (Integer) k[3], cx0, Clash.guns(civ, cx0, d.sys));
              if (rvC!=null) cl.color=rvC.color;
              c.clashNow=1_000_000; p.frames(1);
              check(p, c.clashFx.size()==1, k[0]+": the skirmish plays in the system on screen");
              check(p, (Integer) k[1]==Weapon.NONE && (Integer) k[4]==0 ? cl.guns.length==0 : cl.guns.length>=1+(Integer) k[4], k[0]+": its guns are recorded ("+cl.guns.length+")");
              c.clashNow=1_000_000+1500; p.shot(k[0]+"_a");
              c.clashNow=1_000_000+2500; p.shot(k[0]+"_b");
              civ.vessels.removeAll(mates); cx0.convoy=oldConvoy;
            }
            cx0.weapon=Weapon.NONE; civ.clashes.clear(); c.clashFx.clear(); c.clashPulses.clear();
            // platforms alone against a raider coming in
            Clash.add(civ, d.sys, Clash.PIRATE, Clash.SUNK, null, new int[]{Clash.PLATFORM, Clash.PLATFORM});
            c.clashNow=2_000_000; p.frames(1); c.clashNow=2_000_000+1400; p.shot("clash_9_platforms");
            civ.clashes.clear(); c.clashFx.clear(); c.clashPulses.clear();
            // a raider lying in wait on the lane
            Pirates.Raider lurk=new Pirates.Raider(); lurk.id=991; lurk.sys=d.sys; lurk.state=Pirates.LURK; lurk.lurk=40; civ.raiders.add(lurk);
            v.camX=sunS.x; v.camY=sunS.y; v.zoom=v.getWidth()/(3.0*farS); c.clashNow=3_000_000; p.shot("clash_10_lurking");
            // the rules record what they decide: a raider meeting an unguarded ship
            int before=civ.clashes.size();
            Pirates.raidShip(civ, g, lurk, cx0, d.sys);
            check(p, civ.clashes.size()==before+1 && cx0.name.equals(civ.clashes.get(civ.clashes.size()-1).ship), "a raid is recorded as a clash for the view");
            p.frames(1); check(p, c.clashFx.size()==1, "the raid plays out in the system on screen");
            // the galaxy map pulses where it happened
            v.openGalaxy(); v.gzoom=Math.max(v.gzoom, 3.0); v.gcx=v.rX(hs0.x,hs0.y); v.gcy=v.rY(hs0.x,hs0.y); v.gSel=null; c.clashNow=3_000_000+900; p.frames(1);
            check(p, c.clashPulses.size()>=1, "the galaxy map shows a pulse where it happened"); p.shot("clash_11_galaxy_pulse"); v.galaxyOpen=false;
            civ.raiders.remove(lurk); civ.clashes.clear(); c.clashFx.clear(); c.clashPulses.clear(); c.clashNow=-1;
            civ.res[Civ.METAL]-=50; civ.res[Civ.FUEL]-=50;
          }
        }
        for (Logistics.Vessel x: extra) { double fh=0.15+0.7*rr.nextDouble(); x.eta=x.state==Logistics.OUT? x.total*(1-fh) : x.total*fh; } // out between the stars, for the map
        // over the trade: a pirate raider and a rival's ships on the same lanes, which must stand out above it
        Pirates.Raider rdS=new Pirates.Raider(); rdS.id=990; rdS.sys=near.get(0).index; rdS.next=d.sys; rdS.eta=2; civ.raiders.add(rdS);
        Civ.Rival rvS=null; for (Civ.Rival x: civ.rivals) if (!x.gone) { rvS=x; break; }
        ArrayList<RivalSupply.Ship> rsS=new ArrayList<>();
        if (rvS!=null) { rvS.met=true; for (int r=1;r<3;r++) { RivalSupply.Ship x=new RivalSupply.Ship(); x.rival=rvS.id; x.kind=r==1?RivalSupply.SETTLE:RivalSupply.SUPPLY; x.sys=d.sys; x.next=near.get(r).index; x.eta=0.5; rsS.add(x); civ.rships.add(x); } }
        v.openGalaxy(); v.gzoom=Math.max(v.gzoom, 3.0); v.gcx=v.rX(hs0.x,hs0.y); v.gcy=v.rY(hs0.x,hs0.y); v.gSel=null; p.frames(2); p.shot("show_4_galaxy"); v.galaxyOpen=false;
        civ.raiders.remove(rdS); civ.rships.removeAll(rsS);
        // arriving at a neighbour: tankers come home loaded, so look at a far end where freighters arrive
        Galaxy.StarSys fe=near.get(0); for (Logistics.Vessel x: extra) if (x.to==fe.index) { x.state=x.trips%2==0?Logistics.OUT:Logistics.BACK; double fh=0.012+0.1*rr.nextDouble(); x.eta=x.state==Logistics.OUT? x.total*fh : x.total*(1-fh); }
        v.storeCurrentSystem(); v.loadSystem(fe); v.galaxyOpen=false; c.newsQ.clear(); v.toastText.clear();
        Body sunF=v.anchorBody(); double farF=0; for (Body b: v.bodies) if (b.alive && !b.star && !b.debris && b.craft==0 && !b.moon) farF=Math.max(farF, Math.hypot(b.x-sunF.x,b.y-sunF.y));
        v.selected=null; v.follow=false; v.camX=sunF.x; v.camY=sunF.y; v.zoom=v.getWidth()/(3.0*farF); p.frames(2); c.newsQ.clear(); v.toastText.clear(); p.frames(1); p.shot("show_5_far_end");
        p.log("SHOWCASE "+near.get(0).name+", "+near.get(1).name+", "+near.get(2).name+", "+near.get(3).name+" · far end drawn "+c.vesselsDrawn);
        civ.vessels.removeAll(extra);
        v.storeCurrentSystem(); v.loadSystem(g.systems.get(d.sys)); v.galaxyOpen=false; c.newsQ.clear(); v.toastText.clear();
        v.camX=sunS.x; v.camY=sunS.y; v.zoom=v.getWidth()/(2.8*farS); p.frames(1); }
      // out between the stars: not in either system
      lv.eta=10; bk.eta=10; p.frames(1);
      check(p, c.vesselsDrawn==mine-2, "ships out between the stars are not in the system ("+c.vesselsDrawn+")");
      // arriving at the far end
      lv.eta=0.8; lv.state=Logistics.OUT;
      v.storeCurrentSystem(); v.loadSystem(g.systems.get(lv.to)); v.galaxyOpen=false; c.newsQ.clear(); v.toastText.clear();
      sun=v.anchorBody(); far2=0; for (Body b: v.bodies) if (b.alive && !b.star && !b.debris && b.craft==0 && !b.moon) far2=Math.max(far2, Math.hypot(b.x-sun.x,b.y-sun.y));
      v.camX=sun.x; v.camY=sun.y; v.zoom=v.getWidth()/(2.8*far2); p.frames(3); c.newsQ.clear(); v.toastText.clear(); p.frames(1);
      p.shot("log_08_ship_arriving");
      check(p, c.vesselsDrawn>=1, lv.name+" shows coming in at "+g.systems.get(lv.to).name+" ("+c.vesselsDrawn+")");
      for (Logistics.Vessel s: civ.vessels) { double[] k=keep.get(s); s.state=(int)k[0]; s.eta=k[1]; s.total=k[2]; s.convoy=(int)k[3]; }
      v.storeCurrentSystem(); v.loadSystem(g.systems.get(d.sys)); v.galaxyOpen=false; v.paused=paused0; }
    foe.war=war0; civ.rcols.remove(enemy);
    // the belt the miner works, seen in its system
    v.galaxyOpen=false; v.storeCurrentSystem(); v.loadSystem(bs); v.galaxyOpen=false;
    p.log("LOADED zoom="+v.zoom+" cam="+v.camX+","+v.camY+" fx="+v.effects.size()); for (Object o: v.effects) { SimView.Fx f=(SimView.Fx)o; p.log("FX "+f.x+","+f.y+" maxR="+f.maxR+" life="+f.life+" age="+f.age); }
    p.frames(2);
    Body sun=v.anchorBody(); double far2=0; int rocks=0;
    for (Body b: v.bodies) if (b.alive && b.craft==0) { if (b.debris && b.name.equals("Asteroid")) rocks++; if (!b.debris || b.name.equals("Asteroid")) far2=Math.max(far2, Math.hypot(b.x-sun.x,b.y-sun.y)); }
    p.log("BELTVIEW "+bs.name+": "+rocks+" asteroids · "+bs.extras+" · saved="+(bs.saved!=null)+" bodies="+v.bodies.size()+" debris="+v.bodies.stream().filter(b->b.debris).count()+" names="+v.bodies.stream().filter(b->b.debris).map(b->b.name).distinct().collect(java.util.stream.Collectors.joining(",")));
    if (rocks<=10) { // say what the system holds, to find out why
      StringBuilder ps=new StringBuilder(); for (Galaxy.Planet q: bs.planets) ps.append(String.format(" %s a=%.0f m=%.2f t=%d host=%d moons=%d;", q.name, q.a, q.m, q.type, q.host, q.moons.size()));
      p.log("BELTVIEW data: kind="+bs.kind+" m1="+bs.m1+" m2="+bs.m2+" sep="+bs.sep+" sStars="+bs.sStars.size()+" special="+bs.special+" hz="+bs.hz+" |"+ps);
      for (Body b: v.bodies) p.log(String.format("BELTVIEW body %s m=%.2f r=%.2f star=%b alive=%b at %.0f,%.0f", b.name, b.m, b.r, b.star, b.alive, b.x, b.y)); }
    check(p, rocks>10, "the belt's asteroids are in the system ("+rocks+")");
    v.selected=null; v.follow=false; v.camX=sun.x; v.camY=sun.y; v.zoom=v.getWidth()/(2.15*far2); v.toastText.clear(); p.frames(3);
    p.shot("log_04_belt");
    p.log("LOGISTICS fails="+fails);
    if (fails>0) throw new AssertionError("logistics fails="+fails);
  }
}
