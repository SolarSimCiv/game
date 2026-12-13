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
  }

  /** step 1: the picker sheet */
  static void step1(PhaseUTest p, SimView v, CivView c, Civ civ, Galaxy g, Galaxy.StarSys far, Logistics.Vessel s0, Logistics.Vessel s1) throws Exception {
    c.openOverlay(CivView.O_COLONIES); p.frames(2);
    // hull picker for new ships: no cycling; nothing changes until the button
    tapS(p, CivView.C_VHULL);
    check(p, c.picker.kind==Picker.HULL && civ.shipHull==Hull.IRON, "the hull button opens the hull picker and changes nothing yet");
    Picker.Sheet sh=c.picker.build();
    check(p, sh.groups.get(0).opts.size()==Hull.N, "every hull is shown side by side ("+sh.groups.get(0).opts.size()+")");
    check(p, sh.groups.get(0).opts.get(Hull.COMPOSITE).why!=null && sh.groups.get(0).opts.get(Hull.COMPOSITE).why.contains(Hull.need(Hull.COMPOSITE)), "a hull not researched is greyed with its reason: "+sh.groups.get(0).opts.get(Hull.COMPOSITE).why);
    p.tap(Picker.C_OPT+Hull.COMPOSITE);
    check(p, c.picker.sel[0]==Hull.IRON, "tapping a greyed hull doesn't choose it");
    p.tap(Picker.C_OPT+Hull.TITANIUM);
    sh=c.picker.build();
    boolean diffShown=false; for (Picker.Diff df: sh.diffs) if (df.label.equals("Cargo") && df.better>0) diffShown=true;
    check(p, c.picker.sel[0]==Hull.TITANIUM && diffShown, "choosing titanium shows cargo before → after in green");
    p.shot("u_picker_hull");
    p.tap(Picker.C_OK);
    check(p, civ.shipHull==Hull.TITANIUM && !c.picker.open(), "Use commits the hull for new ships and closes the sheet");
    // weapon picker
    tapS(p, CivView.C_VWEAP);
    check(p, c.picker.kind==Picker.WEAPON, "the weapon button opens the weapon picker");
    p.tap(Picker.C_OPT+Weapon.RAIL); sh=c.picker.build();
    check(p, sh.total!=null && sh.total.contains("more"), "the weapon picker totals the extra cost a ship: "+sh.total);
    p.shot("u_picker_weapon");
    p.tap(Picker.C_OK);
    check(p, civ.shipWeapon==Weapon.RAIL, "railgun chosen for new ships");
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
    check(p, c.picker.kind==Picker.REFIT && c.picker.sel[0]==Hull.TITANIUM && c.picker.sel[1]==Weapon.RAIL, "refit opens on the new-ship parts");
    sh=c.picker.build();
    double[][] cost=Logistics.refitCost(civ, s0, Hull.TITANIUM, Weapon.RAIL);
    check(p, sh.groups.size()==2 && sh.total!=null && sh.total.contains(Civ.fullCostText(cost[0],0,cost[1])), "the refit sheet has hull and weapon rows and totals the refit cost: "+sh.total);
    p.shot("u_picker_refit");
    p.tap(Picker.C_OK);
    check(p, s0.hull==Hull.TITANIUM && s0.weapon==Weapon.RAIL && s0.refit>0, "refit applied");
    tapS(p, CivView.C_VREFIT+0);
    check(p, !c.picker.open(), "a ship already refitting doesn't open the picker");
    // the back key closes the sheet before the panel
    tapS(p, CivView.C_VHULL); c.onBack();
    check(p, !c.picker.open() && c.overlay==CivView.O_COLONIES, "back closes the picker first");
    c.overlay=CivView.O_NONE; p.frames(1);
  }
}
