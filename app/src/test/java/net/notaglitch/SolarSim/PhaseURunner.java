package net.notaglitch.SolarSim;
import java.util.*;
/** Phase U: the interface. The picker sheet (hull, weapon, drive, route, refit), the tabs, the ledgers, the alerts
 *  tray, tap-and-hold details and before/after numbers. Shots go to build/test-output/shots/u_*.png */
public class PhaseURunner {
  static int fails=0;
  static void check(PhaseUTest p, boolean ok, String what){ p.log((ok?"OK   ":"FAIL ")+what); if (!ok) fails++; }
  static void run(PhaseUTest p) throws Exception {
    boolean t0=CivView.tradersOn, f0=CivView.flaresOn, s0=CivView.starEventsOn, r0=CivView.rivalsOn, pi0=Pirates.on, st0=Strand.on;
    Random rnd0=Logistics.rnd;
    Pirates.on=false; Logistics.rnd=new Random(5);
    try { run0(p); } finally { CivView.tradersOn=t0; CivView.flaresOn=f0; CivView.starEventsOn=s0; CivView.rivalsOn=r0; Pirates.on=pi0; Strand.on=st0; Logistics.rnd=rnd0; }
    org.junit.Assert.assertEquals("Phase U checks failed (grep FAIL)", 0, fails);
  }
  static boolean has(SimView v, int id){ for (int i=0;i<v.uiN;i++) if (v.ui.get(i).id==id) return true; return false; }
  static SimView.Btn btn(SimView v, int id){ for (int i=v.uiN-1;i>=0;i--) if (v.ui.get(i).id==id) return v.ui.get(i); return null; }
  /** scrolls the open panel until the button shows, then taps it */
  static void tapS(PhaseUTest p, int id) throws Exception { CivView c=p.v.civView; if (c.picker.open() || c.overlay==CivView.O_NONE) { p.tap(id); return; } c.scroll=0; p.frames(1);
    for (int k=0;k<60 && !has(p.v,id);k++){ c.scroll=Math.min(c.maxScroll, c.scroll+250*p.v.dp); p.frames(1); if (c.scroll>=c.maxScroll && !has(p.v,id)) break; } p.tap(id); }
  /** taps the last-drawn button with this id (the bottom bar's, not the resource strip's) */
  static void tapLast(PhaseUTest p, int id) throws Exception { p.frames(1); SimView.Btn b=btn(p.v,id); if (b==null) throw new RuntimeException("no button "+id); float x=b.r.centerX(), y=b.r.centerY(); p.ev(0,x,y); p.ev(1,x,y); p.frames(1); }
  static void run0(PhaseUTest p) throws Exception {
    SimView v=p.v; CivView.tradersOn=false; CivView.flaresOn=false; CivView.starEventsOn=false; CivView.rivalsOn=false; fails=0;
    v.cSeed=7919*2; v.cDirty=true; p.tap(519); p.frames(5); try { p.tap(CivView.C_TUT_SKIP); } catch (RuntimeException e) {}
    v.selected=null; p.frames(2);
    CivView c=v.civView; Civ civ=v.civ; Galaxy g=v.galaxy;
    Civ.Colony home=civ.colony(civ.homeSys, civ.homeBody); home.port=true;
    for (int t: new int[]{Civ.T_AGE1, Civ.T_JUMP, Civ.T_STATION, Civ.T_SHIPYARD, Civ.T_FOUNDRY, Civ.T_ION, Civ.T_WARSHIP}) civ.tech[t]=true;
    civ.res[Civ.CR]+=1e5; civ.res[Civ.METAL]+=1e5; civ.res[Civ.FUEL]+=2000; civ.res[Civ.FOOD]+=1e4;
    for (int k=0;k<Materials.NKEY;k++) civ.addMat(civ.homeSys, k, 500);
    Galaxy.StarSys far=null;
    for (Galaxy.StarSys st: g.systems) { if (st.index==civ.homeSys || st.planets.isEmpty()) continue; int j=Logistics.jumps(civ,g,civ.homeSys,st.index); if (j>=1 && j<=2) { far=st; break; } }
    Civ.Colony fc=new Civ.Colony(); fc.sys=far.index; fc.body=far.planets.get(0).name; fc.ptype=far.planets.get(0).type; fc.settled=true; fc.pop=50; fc.port=true; fc.sysName=far.name; civ.colonies.add(fc);
    Logistics.Dock d=new Logistics.Dock(); d.sys=civ.homeSys; d.body=civ.homeBody; d.orbit=true; d.level=3; civ.docks.add(d);
    for (int i=0;i<2;i++) check(p, Logistics.buildShip(civ, d, Logistics.V_FREIGHTER)==null, "build freighter "+(i+1));
    Logistics.Vessel s0=civ.vessels.get(0), s1=civ.vessels.get(1);
    s1.to=far.index;
    step1(p, v, c, civ, g, far, s0, s1);
    step2(p, v, c, civ, g, far);
    step3(p, v, c, civ, g, far, s0, s1);
    step4(p, v, c, civ, g, far, s0, s1);
    step5(p, v, c, civ, g, far);
    step6(p, v, c, civ, g, far);
    step7(p, v, c, civ, g, far);
  }

  /** after Phase U: the satellite sheet on the galaxy map, and launches that leave from the world's side */
  static void step7(PhaseUTest p, SimView v, CivView c, Civ civ, Galaxy g, Galaxy.StarSys far) throws Exception {
    c.overlay=CivView.O_NONE; c.detail=null; c.picker.close(); v.selected=null; p.frames(1);
    civ.tech[Civ.KIND_TECH[Civ.K_SURVEY]]=true;
    Civ.CraftRec rb=new Civ.CraftRec(); rb.sys=civ.homeSys; rb.kind=Civ.K_STARBASE; rb.name="Starbase U"; rb.orbit=true; rb.host=civ.homeBody; rb.staff=30; civ.crafts.add(rb);
    v.openGalaxy(); v.gSel=far; v.gzoom=2; v.gcx=v.rX(far.x,far.y); v.gcy=v.rY(far.x,far.y); p.frames(3);
    check(p, c.satSource(far)>=0, "a star base in reach of "+far.name+" (src "+c.satSource(far)+")");
    p.tap(CivView.C_SAT_KIND);
    check(p, c.picker.kind==Picker.SAT, "the satellite button opens the picker on the galaxy map");
    Picker.Sheet sh=c.picker.build(); int oi=-1; boolean greyed=false;
    for (int i=0;i<sh.groups.get(0).opts.size();i++) { Picker.Opt o=sh.groups.get(0).opts.get(i); if (o.value==Civ.K_SURVEY) oi=i; if (o.why!=null && o.why.startsWith("Research")) greyed=true; }
    check(p, oi>=0 && sh.groups.get(0).opts.size()==CivView.SAT_KINDS.length, "every satellite kind is an option");
    check(p, greyed, "satellites not yet researched are greyed with what to research");
    check(p, sh.sub!=null && sh.sub.contains("days"), "the sheet says where it leaves from and how long: "+sh.sub);
    p.tap(Picker.C_OPT+oi); v.toastText.clear(); v.toastTime.clear(); p.frames(1);
    p.shot("u_picker_sat");
    // a tap outside the sheet changes nothing on the map
    Galaxy.StarSys gs=v.gSel; p.ev(0, 4*v.dp, v.getHeight()/2f); p.ev(1, 4*v.dp, v.getHeight()/2f); p.frames(1);
    check(p, c.picker.open() && v.gSel==gs, "a tap beside the sheet neither closes it nor picks another star");
    check(p, v.onBack() && !c.picker.open() && v.galaxyOpen, "back closes the sheet, not the map");
    p.tap(CivView.C_SAT_KIND); c.picker.choose(0, Civ.K_SURVEY);
    int tn=civ.transit.size();
    p.tap(Picker.C_OK);
    check(p, !c.picker.open() && c.satKind==Civ.K_SURVEY && civ.transit.size()==tn+1 && civ.transit.get(tn).kind==Civ.K_SURVEY, "Send on the sheet sends the chosen satellite");
    civ.crafts.remove(rb); v.galaxyOpen=false; v.gSel=null; p.frames(2);
    // launches: only from the world's side
    c.mode=CivView.M_LAUNCH; c.trackOn=true; p.frames(4);
    Body site=c.site();
    check(p, site!=null && site.craft==0, "a world to launch from: "+(site==null?null:site.name));
    float sx=v.wx(site.x), sy=v.wy(site.y), sr=v.screenRadius(site);
    float fx=Math.min(v.getWidth()-30*v.dp, sx+Math.max(3f*sr, sr+120*v.dp)), fy=sy;
    int nk=civ.crafts.size();
    // a tap, or a brush of the screen, launches nothing
    p.ev(0, fx, fy); p.ev(1, fx, fy); p.frames(1);
    p.ev(0, fx, fy); p.ev(2, fx-8*v.dp, fy+8*v.dp); p.ev(2, fx-10*v.dp, fy+10*v.dp); p.frames(1); p.ev(1, fx-10*v.dp, fy+10*v.dp); p.frames(1);
    check(p, civ.crafts.size()==nk && c.mode==CivView.M_LAUNCH, "a tap or a short brush launches nothing and stays ready to launch");
    // a press anywhere aims and launches
    p.ev(0, fx, fy);
    check(p, v.hitUi(fx, fy)==null && c.aimDown, "a press away from the world aims too");
    p.ev(2, fx-60*v.dp, fy+40*v.dp); p.frames(1); p.ev(2, fx-120*v.dp, fy+80*v.dp); p.frames(3); p.ev(1, fx-120*v.dp, fy+80*v.dp); p.frames(1);
    check(p, civ.crafts.size()==nk+1, "and dragging back from there launches");
    check(p, c.mode==CivView.M_NONE, "a launch ends launch mode: the next one needs a tap on Launch");
    int nk1=civ.crafts.size();
    for (int k=0;k<3;k++) { p.ev(0, fx, fy); p.ev(2, fx-60*v.dp, fy+40*v.dp); p.ev(2, fx-120*v.dp, fy+80*v.dp); p.frames(1); p.ev(1, fx-120*v.dp, fy+80*v.dp); p.frames(1); }
    check(p, civ.crafts.size()==nk1, "more drags after it send nothing");
    v.selected=null; nk=civ.crafts.size();
    c.mode=CivView.M_LAUNCH; c.trackOn=true; p.frames(4); sx=v.wx(site.x); sy=v.wy(site.y); sr=v.screenRadius(site);
    p.ev(0, sx+sr+8*v.dp, sy);
    check(p, c.aimDown && c.padFromPress && Math.abs(c.padA)<0.2, "a press at the world's side starts a launch from a pad there");
    // drag back (down and left) to aim: the path leaves from the pad, along the surface
    float ax=sx+sr+8*v.dp, ay=sy;
    p.ev(2, ax-30*v.dp, ay+50*v.dp); p.frames(2); p.ev(2, ax-60*v.dp, ay+100*v.dp); p.frames(12);
    p.shot("u_launch_side");
    int inside=0; for (int i=0;i<c.predN;i++) if (Math.hypot(c.pred[i*2]-site.x, c.pred[i*2+1]-site.y)<site.r) inside++;
    check(p, c.predN>1 && (c.predKind==2 || inside==0), "a path that misses the world is not drawn across it: "+c.predLabel+" · "+inside+" of "+c.predN+" dots inside");
    // the side is fixed when the aim starts: turning the drag right round slides the pad, never flips it across
    int side0=c.padSide;
    boolean flipped=false; double lastPad=Double.NaN, maxStep=0;
    for (int k=0;k<=12;k++) { double an=Math.toRadians(120+k*20); p.ev(2, (float)(ax+Math.cos(an)*110*v.dp), (float)(ay+Math.sin(an)*110*v.dp)); p.frames(1);
      double[] stk=c.launchState(site); double pa=Math.atan2(stk[1]-site.y, stk[0]-site.x);
      if (c.padSide!=side0) flipped=true; if (!Double.isNaN(lastPad)) maxStep=Math.max(maxStep, Math.abs(Math.IEEEremainder(pa-lastPad, 2*Math.PI))); lastPad=pa; }
    check(p, side0!=0 && !flipped && maxStep<Math.toRadians(25), "turning the drag slides the pad round the world without jumping (largest step "+Math.round(Math.toDegrees(maxStep))+" degrees)");
    p.ev(3, ax, ay); c.aimDown=false; p.frames(1);
    check(p, civ.crafts.size()==nk, "a cancelled aim launches nothing");
    // no aim is bent or refused: the pad goes where the aim runs along the surface
    double[][] aims={{1,0},{-1,0},{0,-1},{Math.cos(Math.toRadians(-130)), Math.sin(Math.toRadians(-130))}};
    String[] what={"straight out from the pad","straight into the world","along the surface","into the world at an angle"};
    for (int k=0;k<aims.length;k++) {
      double[] st=c.launchStateAt(site, aims[k], 0.8, 0);
      double ux=st[2]-site.vx, uy=st[3]-site.vy, sp=Math.hypot(ux,uy);
      double dot=(ux*aims[k][0]+uy*aims[k][1])/sp;
      double rx=st[0]-site.x, ry=st[1]-site.y, rr=Math.hypot(rx,ry);
      double radial=Math.abs((rx*ux+ry*uy)/(rr*sp));
      check(p, dot>1-1e-9 && rr>site.r && radial<1e-6 && Math.abs(sp-st[4])<1e-9, "aimed "+what[k]+": it leaves exactly as aimed, at full speed, from a pad outside the world where that runs along the surface");
    }
    c.cancelMode(); p.frames(1);
  }

  /** presses a button, holds it (ms), and lets go */
  static void holdBtn(PhaseUTest p, int id, int ms, boolean release) throws Exception {
    p.frames(1); SimView.Btn b=btn(p.v,id); if (b==null) throw new RuntimeException("no button "+id);
    float x=b.r.centerX(), y=b.r.centerY(); p.ev(0,x,y); p.frames(Math.max(1, ms/16)); if (release) { p.ev(1,x,y); p.frames(1); }
  }

  /** step 5: tap and hold for details */
  static void step5(PhaseUTest p, SimView v, CivView c, Civ civ, Galaxy g, Galaxy.StarSys far) throws Exception {
    c.overlay=CivView.O_NONE; c.detail=null; v.selected=null; p.frames(1);
    // a short tap still taps
    c.openOverlay(CivView.O_FLEET); p.frames(1);
    tapS(p, CivView.C_VDESIGN);
    check(p, c.picker.kind==Picker.DESIGN && c.detail==null, "a short tap on the designs button opens the picker, no details");
    c.picker.close(); p.frames(1);
    // a hold shows details and the lift does nothing else
    holdBtn(p, CivView.C_VDESIGN, 640, false);
    check(p, c.detail!=null && c.detail[0].contains("designs"), "holding the designs button shows its details: "+(c.detail==null?null:c.detail[0]));
    p.shot("u_detail_hold");
    SimView.Btn b=btn(v, CivView.C_DETAIL); p.ev(1, b.r.centerX(), b.r.centerY()); p.frames(1);
    check(p, !c.picker.open(), "letting go after a hold doesn't also tap the button");
    p.tap(CivView.C_DETAIL);
    check(p, c.detail==null, "a tap closes the details");
    // the long grey footers are rows now
    boolean parts=false, costs=false; for (String[] r: c.infoRows) { if (r[0].equals("Parts and refits")) parts=true; if (r[0].equals("Ship costs and convoys")) costs=true; }
    check(p, parts && costs, "Fleet's long footers became info rows ("+c.infoRows.size()+")");
    int pi=-1; for (int i=0;i<c.infoRows.size();i++) if (c.infoRows.get(i)[0].equals("Parts and refits")) pi=i;
    tapS(p, CivView.C_INFO+pi);
    check(p, c.detail!=null && c.detail[1].contains("Refit"), "tapping an info row shows the whole text");
    p.shot("u_detail_info");
    c.onBack(); check(p, c.detail==null && c.overlay==CivView.O_FLEET, "back closes the details first");
    // hold on the bottom bar: details, and the tab doesn't open
    c.overlay=CivView.O_NONE; p.frames(1);
    SimView.Btn fb=btn(v, CivView.C_FLEET); p.ev(0, fb.r.centerX(), fb.r.centerY()); p.frames(40); p.ev(1, fb.r.centerX(), fb.r.centerY()); p.frames(1);
    check(p, c.detail!=null && c.overlay==CivView.O_NONE, "holding a tab in the bar explains it without opening it");
    c.detail=null; p.frames(1);
    // Empire and Supply have no long grey paragraphs left either
    c.openOverlay(CivView.O_EMPIRE); c.scroll=1e6f; p.frames(2);
    boolean up=false; for (String[] r: c.infoRows) if (r[0].contains("upkeep")) up=true;
    check(p, up, "Empire's rules are an info row");
    c.overlay=CivView.O_NONE; p.frames(1);
  }

  /** step 6: before and after on choices */
  static void step6(PhaseUTest p, SimView v, CivView c, Civ civ, Galaxy g, Galaxy.StarSys far) throws Exception {
    c.openOverlay(CivView.O_SUPPLYTAB); p.frames(1);
    // holding a trade button repeats the trade (0.8.8c8.1), in place of the details popup
    holdBtn(p, CivView.C_TRADE+Civ.FOOD*10+3, 1600, false);
    int bought=c.repeatedTradeCount;
    p.ev(1, 1, 1); p.frames(1);
    check(p, c.detail==null && bought>1, "holding a trade button keeps trading: "+bought+" trades");
    check(p, c.repeatedTradeButton==-1, "letting go stops the trading");
    c.detail=null; p.frames(1);
    v.toastText.clear(); p.tap(CivView.C_TRADE+Civ.FOOD*10+2);
    boolean tt=false; for (String t: v.toastText) if (t.contains("→")) tt=true;
    check(p, tt, "after a trade the toast says what changed: "+v.toastText);
    // keep level: a picker with before -> after, not a cycle button
    c.openSupply(far.index); p.frames(1);
    tapS(p, CivView.C_SUPKEEP+Materials.K_IRON);
    check(p, c.picker.kind==Picker.KEEP, "Keep opens the stock-level picker");
    int oi=-1; Picker.Sheet sh=c.picker.build(); for (int i=0;i<sh.groups.get(0).opts.size();i++) if (sh.groups.get(0).opts.get(i).value==100) oi=i;
    p.tap(Picker.C_OPT+oi); sh=c.picker.build();
    boolean ord=false; for (Picker.Diff d: sh.diffs) if (d.label.equals("Ordered now") && !d.before.equals(d.after)) ord=true;
    check(p, ord, "the keep picker shows what would be ordered, before → after");
    p.shot("u_picker_keep");
    p.tap(Picker.C_OK);
    check(p, Math.abs(Supply.keepOf(civ, far.index, Materials.K_IRON)-100)<1e-6, "the level is set only on Keep");
    // building a ship: hold shows the cost and what you'd have after
    c.openOverlay(CivView.O_FLEET); p.frames(1);
    holdBtn(p, CivView.C_VBUILD, 640, true);
    check(p, c.detail!=null && c.detail[1].contains("Credits") && c.detail[1].contains("→"), "a build button's details show credits and ships before → after");
    c.detail=null;
    // routes and drives compare trip, risk, fuel and earnings (step 1's sheets)
    Logistics.Vessel s=civ.vessels.get(0); c.picker.openRoute(s); c.picker.choose(0, far.index); sh=c.picker.build();
    java.util.HashSet<String> labels=new java.util.HashSet<>(); for (Picker.Diff d: sh.diffs) labels.add(d.label);
    check(p, labels.contains("Trip one way") && labels.contains("Fuel a run") && labels.contains("Comes back") && labels.contains("Earns a run"), "the route sheet compares trip, fuel, risk and earnings: "+labels);
    c.picker.close(); c.overlay=CivView.O_NONE; p.frames(1);
  }

  static Alerts.Alert find(CivView c, int kind){ for (Alerts.Alert a: c.alerts.list()) if (a.kind==kind) return a; return null; }

  /** step 4: the alerts tray */
  static void step4(PhaseUTest p, SimView v, CivView c, Civ civ, Galaxy g, Galaxy.StarSys far, Logistics.Vessel s0, Logistics.Vessel s1) throws Exception {
    boolean wasPaused=v.paused; v.paused=true; // the alerts set up below hold still while they're checked (a day would send the waiting ship off)
    c.overlay=CivView.O_NONE; v.selected=null; p.frames(1);
    // a ship waiting for fuel, an order no line reaches, a stranded world, a stalled site and a war
    s1.state=Logistics.DOCKED; s1.to=far.index; s1.hold=false; s1.refit=0; s1.wait="Waiting for fuel: the climb to orbit needs 9 volatiles";
    civ.reqs.clear();
    Supply.request(civ, far.index, Materials.K_IRON, Supply.P_MANUAL, -1, Supply.ORDER, false);
    for (Supply.Req q: civ.reqs) q.status="No line reaches it: open a freight line";
    Strand.S ss=new Strand.S(); ss.sys=far.index; ss.stage=Strand.STRANDED; civ.strands.add(ss);
    Sites.Site site=null; String err=Sites.start(civ, g, far.index, Civ.K_STATION); for (Sites.Site x: civ.sites) site=x;
    Civ.Rival foe; Civ.RCol foeWorld=null;
    if (civ.rivals.isEmpty()) { // a made-up rival needs a world, or the next rivals update rightly removes it
      foe=new Civ.Rival(); foe.id=91; foe.name="Testari"; foe.polity="Union"; civ.rivals.add(foe);
      for (Galaxy.StarSys st: g.systems) if (st.index!=civ.homeSys && st.index!=far.index && !st.planets.isEmpty() && !civ.hasColonyIn(st.index)) {
        foeWorld=new Civ.RCol(); foeWorld.rival=foe.id; foeWorld.sys=st.index; foeWorld.body=st.planets.get(0).name; foeWorld.ptype=st.planets.get(0).type; foeWorld.mass=1; foeWorld.pop=100; foeWorld.cap=200;
        civ.rcols.add(foeWorld); foe.homeSys=st.index; break;
      }
    } else foe=civ.rivals.get(0);
    if (foe!=null) { foe.met=true; foe.war=true; }
    p.frames(1);
    check(p, find(c, Alerts.SHIP)!=null, "a ship waiting for fuel is an alert");
    check(p, find(c, Alerts.ORDER)!=null, "an order no line reaches is an alert");
    check(p, find(c, Alerts.STRANDED)!=null && find(c, Alerts.STRANDED).level==Alerts.CRISIS, "a stranded world is a crisis alert");
    check(p, site==null || find(c, Alerts.SITE)!=null, "a stalled site is an alert ("+(site==null?"no site: "+err:Sites.status(civ,site))+")");
    check(p, foe==null || find(c, Alerts.WAR)!=null, "a war is an alert");
    check(p, has(v, Alerts.C_CHIP), "the alerts chip shows under the resource strip");
    p.shot("u_alert_chip");
    tapLast(p, Alerts.C_CHIP);
    check(p, c.overlay==CivView.O_ALERTS && !c.alerts.shown.isEmpty(), "the chip opens the tray ("+c.alerts.shown.size()+" alerts)");
    check(p, c.alerts.shown.get(0).level==Alerts.CRISIS, "crises are listed first");
    p.shot("u_alerts_tray");
    int[] kinds={Alerts.STRANDED, Alerts.SHIP, Alerts.ORDER, Alerts.SITE, Alerts.WAR};
    for (int k: kinds) {
      c.openOverlay(CivView.O_ALERTS); p.frames(1);
      int i=-1; for (int j=0;j<c.alerts.shown.size();j++) if (c.alerts.shown.get(j).kind==k) { i=j; break; }
      if (i<0) continue;
      Alerts.Alert a=c.alerts.shown.get(i);
      tapS(p, Alerts.C_ALERT+i);
      boolean ok;
      switch (k) {
        case Alerts.SHIP: ok=c.overlay==CivView.O_FLEET && c.ledgers.focusShip==s1; break;
        case Alerts.WAR: ok=c.overlay==CivView.O_DIPLO && c.diploSel==a.rival.id; break;
        default: ok=c.overlay==CivView.O_SUPPLY && c.supSys==a.sys;
      }
      check(p, ok, "alert '"+a.title+"' jumps to the right place (overlay "+c.overlay+")");
      if (k==Alerts.SHIP) { p.frames(2); p.shot("u_alert_ship_jump"); }
    }
    // clean up
    civ.strands.remove(ss); civ.reqs.clear(); if (site!=null) civ.sites.remove(site); if (foe!=null) foe.war=false; s1.wait=null;
    check(p, foe==null || !foe.gone, "the rival is still there after the alerts");
    v.paused=wasPaused;
    c.overlay=CivView.O_NONE; p.frames(1);
  }

  /** step 3: ledgers with sorting and row actions */
  static void step3(PhaseUTest p, SimView v, CivView c, Civ civ, Galaxy g, Galaxy.StarSys far, Logistics.Vessel s0, Logistics.Vessel s1) throws Exception {
    // a third ship and a stalled one, so sorting has something to do
    Logistics.Dock d=civ.docks.get(0);
    check(p, Logistics.buildShip(civ, d, Logistics.V_TANKER)==null, "build a tanker");
    Logistics.Vessel s2=civ.vessels.get(2);
    s1.wait="Waiting for fuel: test"; s1.state=Logistics.DOCKED; s1.hold=false;
    c.openOverlay(CivView.O_FLEET); p.frames(2);
    // sort ships by status: the waiting one first when high to low
    c.ledgers.sortCol[Ledgers.SHIPS]=0; c.ledgers.sortDesc[Ledgers.SHIPS]=false;
    tapS(p, Ledgers.C_SORT+Ledgers.SHIPS*10+3);
    check(p, c.ledgers.sortCol[Ledgers.SHIPS]==3 && c.ledgers.sortDesc[Ledgers.SHIPS], "tapping Status sorts ships by status, problems first");
    tapS(p, Ledgers.C_SORT+Ledgers.SHIPS*10+3);
    check(p, !c.ledgers.sortDesc[Ledgers.SHIPS], "a second tap flips the order");
    tapS(p, Ledgers.C_SORT+Ledgers.SHIPS*10+3);
    // the first ship row drawn is the waiting one: its route button is drawn before the others'
    int first=-1; for (int i=0;i<v.uiN;i++){ int id=v.ui.get(i).id; if (id>=CivView.C_VROUTE && id<CivView.C_VROUTE+400) { first=id-CivView.C_VROUTE; break; } }
    check(p, first==1, "the waiting ship heads the table (first row: ship "+first+")");
    p.shot("u_ledger_ships");
    // every action works from the row
    tapS(p, CivView.C_VROUTE+2); check(p, c.picker.kind==Picker.ROUTE && c.picker.ship==s2, "Route from the row opens the route picker"); c.picker.close();
    tapS(p, CivView.C_VDRIVE+2); check(p, c.picker.kind==Picker.DRIVE && c.picker.ship==s2, "Drive from the row opens the drive picker"); c.picker.close();
    tapS(p, CivView.C_VREFIT+2); check(p, c.picker.kind==Picker.REFIT && c.picker.ship==s2, "Refit from the row opens the refit picker"); c.picker.close();
    tapS(p, CivView.C_VHOLD+2); check(p, s2.hold, "Hold from the row"); tapS(p, CivView.C_VHOLD+2);
    int nv=civ.vessels.size(); tapS(p, CivView.C_VSCRAP+2); check(p, civ.vessels.size()==nv-1 && !civ.vessels.contains(s2), "Scrap from the row");
    // craft: a station in orbit can drop from its row
    Civ.CraftRec st=null; for (Civ.CraftRec k: civ.crafts) if (Ledgers.canDrop(k)) st=k;
    if (st==null) { // put one in orbit over the home world's moon or the home world
      c.overlay=CivView.O_NONE; p.frames(1);
      Body hb=c.find(civ.homeBody);
      Civ.CraftRec k=new Civ.CraftRec(); k.kind=Civ.K_STATION; k.sys=v.currentSystem.index; k.name=civ.newCraftName(Civ.K_STATION); k.dv=2; k.orbit=true; k.host=civ.homeBody; civ.crafts.add(k);
      double r=hb.r*4, vv=Math.sqrt(hb.m/r); c.spawnBody(k, hb.x+r, hb.y, hb.vx, hb.vy+vv); st=k;
    }
    check(p, st!=null && Ledgers.canDrop(st), "a station in orbit to drop from ("+(st==null?"none":st.name+" over "+st.host)+")");
    if (st!=null) {
      c.openOverlay(CivView.O_FLEET); p.frames(1);
      int ki=civ.crafts.indexOf(st);
      tapS(p, Ledgers.C_C_DROP+ki);
      check(p, c.overlay==CivView.O_DROP && v.selected!=null && v.selected.civ==st, "Drop from the craft row opens the drop panel for that station");
      p.shot("u_ledger_drop");
      c.overlay=CivView.O_NONE; v.selected=null; p.frames(1);
      // and from the world's row in Empire
      Civ.Colony hc=civ.colony(st.sys, st.host);
      if (hc!=null) {
        c.openOverlay(CivView.O_EMPIRE); p.frames(1);
        tapS(p, Ledgers.C_W_DROP+civ.colonies.indexOf(hc));
        check(p, c.overlay==CivView.O_DROP, "Drop from the world's row in Empire");
        c.overlay=CivView.O_NONE; v.selected=null; p.frames(1);
      }
    }
    // worlds: sort by people, Supply from the row
    c.openOverlay(CivView.O_EMPIRE); p.frames(1);
    tapS(p, Ledgers.C_SORT+Ledgers.WORLDS*10+1);
    check(p, c.ledgers.sortCol[Ledgers.WORLDS]==1, "worlds sort by people");
    p.shot("u_ledger_worlds");
    int fi=-1; for (int i=0;i<civ.colonies.size();i++) if (civ.colonies.get(i).sys==far.index) fi=i;
    tapS(p, Ledgers.C_W_SUP+fi);
    check(p, c.overlay==CivView.O_SUPPLY && c.supSys==far.index, "Supply from a world's row opens its system page");
    // lines: the freighter run to far is a line; reroute from its row
    s1.wait=null; s0.to=far.index; s0.state=Logistics.OUT; s0.refit=0;
    c.openOverlay(CivView.O_SUPPLYTAB); p.frames(1);
    int li=-1; for (int i=0;i<c.ledgers.lines.size();i++) { Ledgers.Line l=c.ledgers.lines.get(i); if ((l.a==far.index||l.b==far.index) && l.ship!=null) li=i; }
    check(p, li>=0, "Supply's lines table has the run to "+far.name+" ("+c.ledgers.lines.size()+" lines)");
    if (li>=0) {
      Logistics.Vessel ls=c.ledgers.lines.get(li).ship;
      tapS(p, Ledgers.C_L_ROUTE+li);
      check(p, c.picker.kind==Picker.ROUTE && c.picker.ship==ls, "Reroute from a line's row opens that ship's route picker");
      c.picker.close();
      li=-1; for (int i=0;i<c.ledgers.lines.size();i++) { Ledgers.Line l=c.ledgers.lines.get(i); if ((l.a==far.index||l.b==far.index)) li=i; }
      tapS(p, Ledgers.C_L_OPEN+li);
      check(p, c.overlay==CivView.O_SUPPLY && c.supSys==far.index, "Open from a line's row opens the far end's page");
      c.openOverlay(CivView.O_SUPPLYTAB); p.frames(1);
      c.scroll=c.maxScroll; p.frames(1); p.shot("u_ledger_lines");
    }
    c.overlay=CivView.O_NONE; p.frames(1);
  }

  /** step 2: tabs by what you're doing */
  static void step2(PhaseUTest p, SimView v, CivView c, Civ civ, Galaxy g, Galaxy.StarSys far) throws Exception {
    c.overlay=CivView.O_NONE; v.selected=null; p.frames(2);
    String[] want={"Empire","Fleet","Supply","Research","Diplomacy"};
    for (int i=0;i<want.length;i++) { SimView.Btn b=btn(v, CivView.TAB_C[i]); check(p, b!=null && want[i].equals(b.label), "the bottom bar has "+want[i]+(b==null?"":" ("+b.label+")")); }
    p.shot("u_bar");
    Supply.request(civ, far.index, Materials.K_IRON, Supply.P_MANUAL, -1, Supply.ORDER, false);
    for (Supply.Req q: civ.reqs) q.status="No line reaches it: open a freight line";
    for (int i=0;i<want.length;i++) {
      c.overlay=CivView.O_NONE; p.frames(1);
      tapLast(p, CivView.TAB_C[i]);
      check(p, CivView.tabOf(c.overlay)==i, want[i]+" opens its tab (overlay "+c.overlay+")");
      boolean strip=true; for (int k=0;k<want.length;k++) if (btn(v, CivView.C_UTAB+k)==null) strip=false;
      if(i==3 && c.researchMap) check(p, c.techTree!=null && c.overlay==CivView.O_RESEARCH, "Research uses the branching Technology Atlas instead of the legacy tab strip");
      else check(p, strip && btn(v, CivView.C_UTAB+i).on, want[i]+" shows the tab strip with itself lit");
      p.shot("u_tab_"+want[i].toLowerCase());
    }
    // the strip moves between tabs without closing the panel
    c.openOverlay(CivView.O_EMPIRE); p.frames(1); p.tap(CivView.C_UTAB+1);
    check(p, c.overlay==CivView.O_FLEET, "the strip's Fleet opens Fleet from Empire");
    check(p, has(v, CivView.C_VDESIGN), "dockyards, designs and ships are under Fleet");
    p.tap(CivView.C_UTAB+2);
    check(p, c.overlay==CivView.O_SUPPLYTAB && has(v, CivView.C_TRADE+Civ.FOOD*10+2), "the market is under Supply");
    check(p, has(v, CivView.C_USYS) && c.uSysRows.contains(far.index), "Supply lists each system's stockpile");
    boolean ord=false; for (int i=0;i<200;i++) if (has(v, CivView.C_UREQ+i)) ord=true;
    if (!ord) { c.scroll=c.maxScroll/2; p.frames(1); for (int i=0;i<200;i++) if (has(v, CivView.C_UREQ+i)) ord=true; }
    check(p, ord && c.uReqRows.contains(far.index), "Supply lists the orders");
    int fi=c.uSysRows.indexOf(far.index); c.scroll=0; p.frames(1);
    tapS(p, CivView.C_USYS+fi);
    check(p, c.overlay==CivView.O_SUPPLY && c.supSys==far.index && btn(v, CivView.C_UTAB+2).on, "a stockpile row opens that system's page, still under Supply");
    p.shot("u_tab_supply_system");
    c.openOverlay(CivView.O_EMPIRE); p.frames(1);
    check(p, has(v, CivView.C_GO), "the worlds and their Go buttons are under Empire");
    // the old ids and keys still open the right tabs
    c.overlay=CivView.O_NONE; c.onUi(CivView.C_COLONIES); check(p, c.overlay==CivView.O_FLEET, "the old Colonies id opens Fleet");
    c.overlay=CivView.O_NONE; c.onUi(CivView.C_MARKET); check(p, c.overlay==CivView.O_SUPPLYTAB, "the old Market id opens Supply");
    c.overlay=CivView.O_NONE; c.onUi(CivView.C_DIPLOMACY); check(p, c.overlay==CivView.O_DIPLO, "Diplomacy opens the diplomacy panel");
    // famine lesson points at Supply's market
    civ.famineLesson=1; civ.famine=true; c.overlay=CivView.O_NONE;
    check(p, c.tutWants(CivView.C_SUPPLYTAB) && c.tutorialText(99).contains("Supply"), "the famine lesson sends you to Supply: "+c.tutorialText(99));
    civ.famineLesson=2; civ.famine=false;
    c.overlay=CivView.O_NONE; p.frames(1);
  }

  /** step 1: the picker sheet */
  static void step1(PhaseUTest p, SimView v, CivView c, Civ civ, Galaxy g, Galaxy.StarSys far, Logistics.Vessel s0, Logistics.Vessel s1) throws Exception {
    boolean wasPaused=v.paused; v.paused=true; // the ships stay docked while their sheets are checked (a day would send them off)
    c.openOverlay(CivView.O_COLONIES); p.frames(2);
    v.socialMenu=false; // The tutorial skip tap can overlap the profile avatar in the narrow UI.
    // the designs sheet: no cycling; nothing changes until the button
    tapS(p, CivView.C_VDESIGN);
    Design fr=Design.find(civ, "Freighter");
    check(p, c.picker.kind==Picker.DESIGN && fr.hull==Hull.IRON, "the designs button opens the design sheet and changes nothing yet");
    Picker.Sheet sh=c.picker.build();
    check(p, sh.groups.size()==4 && sh.groups.get(1).opts.size()==Hull.N && sh.groups.get(3).opts.size()==Drive.N+1, "a design's hull, weapon and drive are shown side by side");
    int nNew=0; for (Picker.Opt o: sh.groups.get(0).opts) if (o.value<0) nNew++;
    check(p, sh.groups.get(0).opts.size()==Design.list(civ).size()+Design.NKIND && nNew==Design.NKIND, "every design is listed, and a new one of each kind ("+sh.groups.get(0).opts.size()+")");
    check(p, sh.groups.get(1).opts.get(Hull.COMPOSITE).why!=null && sh.groups.get(1).opts.get(Hull.COMPOSITE).why.contains(Hull.need(Hull.COMPOSITE)), "a hull not researched is greyed with its reason: "+sh.groups.get(1).opts.get(Hull.COMPOSITE).why);
    p.tap(Picker.C_OPT+Picker.MAXO+Hull.COMPOSITE);
    check(p, c.picker.sel[1]==Hull.IRON, "tapping a greyed hull doesn't choose it");
    p.tap(Picker.C_OPT+Picker.MAXO+Hull.TITANIUM);
    c.picker.choose(2, Weapon.RAIL); // the weapon row is below the fold on a phone
    sh=c.picker.build();
    boolean diffShown=false; for (Picker.Diff df: sh.diffs) if (df.label.equals("Cargo") && df.better!=0) diffShown=true;
    check(p, c.picker.sel[1]==Hull.TITANIUM && diffShown && fr.hull==Hull.IRON, "choosing titanium and a railgun shows cargo before → after, and saves nothing yet");
    check(p, "Save changes".equals(sh.ok) && "Save as new".equals(sh.alt), "a changed design offers Save changes and Save as new: "+sh.ok+" / "+sh.alt);
    p.shot("u_picker_design");
    p.tap(Picker.C_OK);
    check(p, fr.hull==Hull.TITANIUM && fr.weapon==Weapon.RAIL, "Save changes keeps the parts in the Freighter design");
    // a second freighter design: building then asks which
    int ni=-1; sh=c.picker.build(); for (int i=0;i<sh.groups.get(0).opts.size();i++) if (sh.groups.get(0).opts.get(i).value==-(Logistics.V_FREIGHTER+1)) ni=i;
    p.tap(Picker.C_OPT+ni);
    check(p, c.picker.sel[1]==Hull.IRON && c.picker.build().total.contains("Freighter 2"), "a new freighter starts from an iron frame, named for its parts: "+c.picker.build().total);
    p.tap(Picker.C_OK);
    check(p, Design.find(civ, "Freighter 2")!=null, "Save design adds it");
    c.picker.close(); p.frames(1);
    int nv=civ.vessels.size();
    tapS(p, CivView.C_VBUILD+Logistics.V_FREIGHTER);
    check(p, c.picker.kind==Picker.BUILD && civ.vessels.size()==nv, "with two freighter designs the build button asks which");
    sh=c.picker.build();
    check(p, sh.groups.get(0).opts.size()==2 && sh.diffs.size()>=2, "the build sheet lists both, with credits before → after");
    p.shot("u_picker_build");
    p.tap(Picker.C_OK);
    Logistics.Vessel nb=civ.vessels.get(civ.vessels.size()-1);
    check(p, civ.vessels.size()==nv+1 && nb.hull==Hull.TITANIUM && nb.weapon==Weapon.RAIL, "Build builds the Freighter design's parts");
    civ.vessels.remove(nb);
    tapS(p, CivView.C_VDESIGN);
    int fi2=-1; sh=c.picker.build(); for (int i=0;i<sh.groups.get(0).opts.size();i++) if (sh.groups.get(0).opts.get(i).name.equals("Freighter 2")) fi2=i;
    p.tap(Picker.C_OPT+fi2);
    check(p, "Remove".equals(c.picker.build().alt), "an unchanged design can be removed");
    p.tap(Picker.C_ALT);
    check(p, Design.find(civ, "Freighter 2")==null, "Remove takes it off the list");
    // renaming: tap the selected design again; the game's text box answers (scripted here)
    final String[] typed={null}; final String[] asked={null};
    SimView.Host oldHost=v.host;
    v.host=new SimView.Host(){
      public void editText(String t, String cur, SimView.TextCallback cb){ asked[0]=t+" ["+cur+"]"; if (typed[0]!=null) cb.done(typed[0]); }
      public void editNumber(String t, String cur, SimView.TextCallback cb){}
      public void netLock(boolean on){}
      public void quit(){}
    };
    int fsel=-1; sh=c.picker.build(); for (int i=0;i<sh.groups.get(0).opts.size();i++) if (sh.groups.get(0).opts.get(i).value==c.picker.sel[0]) fsel=i;
    Design selD=Design.list(civ).get(c.picker.sel[0]);
    check(p, sh.groups.get(0).opts.get(fsel).lines.contains("Tap again to rename"), "the selected design says it can be renamed");
    typed[0]="Bulk Hauler";
    p.tap(Picker.C_OPT+fsel);
    check(p, asked[0]!=null && "Bulk Hauler".equals(selD.name) && c.picker.open(), "tapping the selected design again renames it: "+asked[0]+" → "+selD.name);
    typed[0]="Tanker";
    p.tap(Picker.C_OPT+fsel);
    check(p, "Bulk Hauler".equals(selD.name), "a name another design has is refused");
    typed[0]=fr==selD?"Freighter":selD.name;
    p.tap(Picker.C_OPT+fsel);
    v.host=oldHost;
    c.picker.close(); p.frames(1);
    // drive picker for a ship
    tapS(p, CivView.C_VDRIVE+1);
    check(p, c.picker.kind==Picker.DRIVE && c.picker.ship==s1, "a ship's drive button opens the drive picker for that ship");
    sh=c.picker.build();
    check(p, sh.groups.get(0).opts.size()==Drive.N+1, "Auto and every drive are shown");
    check(p, sh.groups.get(0).opts.get(1+Drive.FUSION).why!=null, "fusion (not researched) is greyed: "+sh.groups.get(0).opts.get(1+Drive.FUSION).why);
    p.tap(Picker.C_OPT+1+Drive.ION); sh=c.picker.build();
    boolean trip=false; for (Picker.Diff df: sh.diffs) if (df.label.startsWith("Trip")) { trip=true; p.log("DRIVE diff "+df.label+" "+df.before+" -> "+df.after); }
    check(p, trip, "the drive picker shows the trip time before and after");
    p.shot("u_picker_drive");
    p.tap(Picker.C_OK);
    check(p, s1.drive==Drive.ION, "ion drive pinned");
    // route picker
    tapS(p, CivView.C_VROUTE+0);
    check(p, c.picker.kind==Picker.ROUTE && c.picker.ship==s0, "a ship's route button opens the route picker");
    sh=c.picker.build();
    boolean farOpt=false; for (Picker.Opt o: sh.groups.get(0).opts) if (o.value==far.index) { farOpt=true; p.log("ROUTE opt "+o.name+" "+o.lines); }
    check(p, farOpt, "the route picker lists "+far.name+" with its numbers");
    int fi=-1; for (int i=0;i<sh.groups.get(0).opts.size();i++) if (sh.groups.get(0).opts.get(i).value==far.index) fi=i;
    p.tap(Picker.C_OPT+fi);
    p.shot("u_picker_route");
    p.tap(Picker.C_OK);
    check(p, s0.to==far.index, "the route is set only on Send");
    // refit a docked ship: two groups, with the cost
    tapS(p, CivView.C_VREFIT+0);
    check(p, c.picker.kind==Picker.REFIT && c.picker.sel[0]==Design.list(civ).indexOf(fr) && c.picker.sel[1]==Hull.TITANIUM && c.picker.sel[2]==Weapon.RAIL, "refit opens on the ship's kind's design with other parts");
    sh=c.picker.build();
    double[][] cost=Logistics.refitCost(civ, s0, Hull.TITANIUM, Weapon.RAIL);
    check(p, sh.groups.size()==3 && sh.total!=null && sh.total.contains(Civ.fullCostText(cost[0],0,cost[1])), "the refit sheet has design, hull and weapon rows and totals the refit cost: "+sh.total);
    p.shot("u_picker_refit");
    p.tap(Picker.C_OK);
    check(p, s0.hull==Hull.TITANIUM && s0.weapon==Weapon.RAIL && s0.refit>0, "refit applied");
    tapS(p, CivView.C_VREFIT+0);
    check(p, !c.picker.open(), "a ship already refitting doesn't open the picker");
    // the back key closes the sheet before the panel
    tapS(p, CivView.C_VDESIGN); c.onBack();
    check(p, !c.picker.open() && c.overlay==CivView.O_COLONIES, "back closes the picker first");
    // warship designs: the War room's build sheet picks which, with the fleet's strength before → after
    civ.tech[Civ.T_WARSHIP]=true;
    check(p, Design.add(civ, "Lancer", Design.WARSHIP, Hull.TITANIUM, Weapon.RAIL, Drive.AUTO)==null, "a second warship design saves");
    double fl0=civ.fleet, st0=War.yourStrength(civ);
    c.picker.openBuild(-1, Design.WARSHIP);
    c.picker.choose(0, Design.list(civ).indexOf(Design.find(civ, "Lancer")));
    sh=c.picker.build();
    boolean strDiff=false; for (Picker.Diff df: sh.diffs) if (df.label.equals("Fleet strength") && df.better>0) strDiff=true;
    check(p, sh.groups.get(0).opts.size()==2 && strDiff && sh.block==null, "the warship build sheet lists both designs and the fleet's strength before → after"+(sh.block==null?"":": "+sh.block));
    p.shot("u_picker_build_warship");
    p.tap(Picker.C_OK);
    check(p, civ.fleet==Math.floor(fl0+1e-6)+1 && War.yourStrength(civ)>st0, "Build adds a Lancer to the fleet: strength "+String.format(java.util.Locale.US,"%.2f",War.yourStrength(civ)));
    c.picker.close(); p.frames(1);
    v.paused=wasPaused;
    c.overlay=CivView.O_NONE; p.frames(1);
  }
}
