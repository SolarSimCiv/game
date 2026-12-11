package net.notaglitch.SolarSim;
/** mining draws down a world's reserves, and a changed world keeps its new make-up when its system is off screen */
public class DepleteRunner {
  static void run(DepleteTest p) throws Exception {
    SimView v=p.v; CivView.tradersOn=false; CivView.flaresOn=false; CivView.starEventsOn=false; CivView.rivalsOn=false;
    v.cSeed=7919*4; v.cDirty=true; p.tap(519); p.frames(5); try { p.tap(CivView.C_TUT_SKIP); } catch (RuntimeException e) {}
    v.selected=null; p.frames(1);
    CivView cv=v.civView; Civ civ=v.civ; int sys=v.currentSystem.index; int fails=0;
    Civ.Deposits dep=new Civ.Deposits(){ public double[] of(Civ.Colony c){ return cv.deposits(c.sys,c.body,c.ptype);} public double[] reserves(Civ.Colony c){ return cv.reservesOf(c.sys,c.body,c.ptype);} };
    // a solid world in the home system that isn't the homeworld
    Body w=null; for (Body b: v.bodies) if (b.alive && !b.star && b.craft==0 && !b.debris && Civ.solid(b.ptype) && b.ptype!=9 && !b.name.equals(civ.homeBody) && b.m>0.05) { w=b; break; }
    p.log("DEP world "+w.name+" ptype "+w.ptype+" m "+w.m+" "+Materials.classLine(w));
    Civ.Colony c=new Civ.Colony(); c.sys=sys; c.body=w.name; c.ptype=w.ptype; c.moon=w.moon; c.mine=5; civ.colonies.add(c);
    civ.res[Civ.CR]=1e6; civ.res[Civ.FOOD]=1e6;
    double[] rv=cv.reservesOf(sys,w.name,w.ptype);
    p.log(String.format("DEP reserves struct %.0f volat %.0f exo %.0f units", rv[0], rv[1], rv[2]));
    civ.tick(1, dep); double s0=c.net[Civ.METAL]+0.0, v0=c.net[Civ.FUEL]; double[] m1=civ.mined.get(Civ.key(sys,w.name)).clone();
    p.log(String.format("DEP day 1: structurals %.2f/day volatiles %.2f/day mined %.2f/%.2f/%.3f  -> worked out in about %.0f days", s0, v0, m1[0], m1[1], m1[2], rv[0]/Math.max(1e-9,m1[0])));
    if (m1[0]<=0) { fails++; p.log("DEPFAIL nothing recorded as mined"); }
    // three-quarters gone: yield about half, and a warning
    civ.mined.put(Civ.key(sys,w.name), new double[]{rv[0]*0.75-1, 0, 0}); civ.events.clear();
    civ.tick(1, dep); double s1=c.net[Civ.METAL];
    boolean warned=false; for (String e: civ.events) if (e.contains("three-quarters")) { warned=true; p.log("DEP event: "+e); }
    p.log(String.format("DEP at 25%% left: structurals %.2f/day (%.0f%% of fresh)", s1, 100*s1/s0));
    if (!warned) { fails++; p.log("DEPFAIL no warning at three-quarters"); }
    if (Math.abs(s1/s0 - 0.5) > 0.08) { fails++; p.log("DEPFAIL yield at 25% left should be about half"); }
    // worked out: nothing more, and it says so
    civ.mined.put(Civ.key(sys,w.name), new double[]{rv[0]*0.9899, 0, 0}); civ.events.clear();
    for (int d=0; d<60; d++) civ.tick(1, dep);
    double s2=c.net[Civ.METAL]; boolean out=false; for (String e: civ.events) if (e.contains("no structurals left")) { out=true; p.log("DEP event: "+e); }
    p.log(String.format("DEP worked out: structurals %.3f/day left %.4f", s2, civ.leftOf(sys,w.name,rv,0)));
    if (!out || s2 > 0.02*s0) { fails++; p.log("DEPFAIL a worked-out world still yields or never said so"); }
    // the card shows it
    v.selected=w; v.follow=true; p.frames(14);
    String mline=null; for (String s: v.bodyStats(w)) if (s.startsWith("Mined out")) mline=s;
    String chip=null; for (Lore.Res r: Materials.chips(w, 6, v.seamLeft(w))) if (r.label!=null && r.label.endsWith(" left")) chip=r.name+": "+r.label;
    p.log("DEP card: "+mline+" | "+chip); p.shot("deplete_card");
    if (mline==null || !mline.contains("Structurals all")) { fails++; p.log("DEPFAIL card has no mined-out line"); }
    v.selected=null;
    // saved and loaded
    Civ back=Civ.load(civ.save()); double[] mb=back==null?null:back.mined.get(Civ.key(sys,w.name));
    p.log("DEP save/load mined="+(mb==null?"none":mb[0]));
    if (mb==null || Math.abs(mb[0]-civ.mined.get(Civ.key(sys,w.name))[0])>1e-6) { fails++; p.log("DEPFAIL mined not saved"); }
    // item 3: a world changed by an impact keeps its make-up once its system is off screen
    Body t=null; for (Body b: v.bodies) if (b.alive && !b.star && b.craft==0 && !b.debris && b!=w && Civ.solid(b.ptype) && b.m>0.05) { t=b; break; }
    double[] before=cv.deposits(sys,t.name,t.ptype);
    Materials.Comp iron=new Materials.Comp(); iron.add("Iron", 0xFF9A8A7A, 1.0); t.comp=iron; v.sceneDirty=true;
    v.storeCurrentSystem();
    Galaxy.StarSys here=v.currentSystem; v.currentSystem=v.galaxy.systems.get((sys+1)%v.galaxy.systems.size());
    double[] after=cv.deposits(sys,t.name,t.ptype); Materials.Comp oc=cv.compOf(sys,t.name,t.ptype);
    v.currentSystem=here;
    p.log(String.format("DEP off-screen %s: structurals %.2f -> %.2f, comp %s", t.name, before[1], after[1], oc==null?"null":oc.name.get(0)+" "+oc.frac.get(0)));
    if (oc==null || !oc.name.get(0).equals("Iron") || after[1] < 2.9) { fails++; p.log("DEPFAIL off-screen world forgot its new make-up"); }
    p.log("DEPTEST fails="+fails);
    if (fails>0) throw new AssertionError("deplete fails "+fails);
  }
}
