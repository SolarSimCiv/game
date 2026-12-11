package net.notaglitch.SolarSim;
import java.util.*;
public class ArmsRunner {
  static int fails=0;
  static void check(ArmsTest p, boolean ok, String what){ p.log((ok?"OK   ":"FAIL ")+what); if(!ok) fails++; }
  static void ev(ArmsTest p, Civ civ, CivView c){ for (String e: civ.events) p.log("  EV "+e); civ.events.clear(); for (String[] n: c.newsQ) p.log("  NEWS "+n[0]+": "+n[1]); c.newsQ.clear(); }
  static Body moon(SimView v, Body host, double dist, double m, String name) {
    double vc=Math.sqrt(SimView.G*(host.m+m)/dist);
    Body b=new Body(name, host.x+dist, host.y, host.vx, host.vy+vc, m, 0xFF999999, false).type(1);
    b.moon=true; b.updateRadius(); v.bodies.add(b); v.sceneDirty=true; return b;
  }
  static int run(ArmsTest p, SimView v, Body watch, int max){ int i=0; for (; i<max && watch.alive && v.bodies.contains(watch); i++) v.advance(); return i; }
  static void run(ArmsTest p) throws Exception {
    SimView v=p.v; CivView.tradersOn=false; CivView.flaresOn=false; CivView.starEventsOn=false; CivView.visitorsOn=false; CivView.rivalsOn=true; // needs a rival (other tests may leave the switch off)
    v.cSeed=7919*4; v.cHaz=0; v.cDirty=true; p.tap(519); p.frames(5); p.tap(CivView.C_TUT_SKIP); v.selected=null; p.frames(5);
    CivView c=v.civView; Civ civ=v.civ;
    v.speedIdx=SimView.CIV_SPEEDS.length-1;
    for (int t: new int[]{Civ.T_BOMBARD, Civ.T_TUGS, Civ.T_STARKILL}) civ.tech[t]=true;
    for (int i=0;i<Civ.NRES;i++) civ.res[i]=100000;
    Body star=v.anchorBody(), home=c.find(civ.homeBody);
    // a target planet: the biggest world that is not home
    Body P=null; for (Body b: v.bodies) if (b.alive && !b.star && b.craft==0 && !b.debris && b!=home && !b.moon && b.m>=0.05 && Civ.solid(b.ptype) && b.ptype!=9 && (P==null || b.m>P.m)) P=b;
    if (P==null) { // no rocky world here: put one on a wide orbit
      double d=Math.hypot(home.x-star.x,home.y-star.y)*1.6, vc=Math.sqrt(SimView.G*star.m/d);
      P=new Body("Targetworld", star.x+d, star.y, star.vx, star.vy+vc, 1.0, 0xFF88AA66, false).type(3); P.updateRadius(); v.bodies.add(P); v.sceneDirty=true; c.computeHill(); }
    p.log("TARGET "+P.name+" m="+String.format("%.2f",P.m)+" r="+String.format("%.2f",P.r));
    Civ.Rival r=civ.rivals.get(0); r.met=true;
    Civ.RCol rc=new Civ.RCol(); rc.rival=r.id; rc.sys=civ.homeSys; rc.body=P.name; rc.ptype=P.ptype; rc.mass=P.m; rc.pop=800; rc.cap=1000; civ.rcols.add(rc);
    // ---- rules
    check(p, c.bombBlock(P)!=null && c.bombBlock(P).contains("not at war"), "peace blocks bombardment: "+c.bombBlock(P));
    r.war=true;
    check(p, c.bombBlock(home)!=null, "your own world can't be bombarded: "+c.bombBlock(home));
    civ.doctrine[Doctrine.D_MILITARY]=Doctrine.PACIFISM;
    check(p, c.bombBlock(P)!=null && c.bombBlock(P).contains("Pacifism"), "pacifism forbids it");
    civ.doctrine[Doctrine.D_MILITARY]=-1;
    check(p, c.bombBlock(P)==null, "at war: bombardment allowed");
    // weapons page shot
    v.selected=P; p.frames(2); p.shot("arms_card"); c.onUi(CivView.C_ARMS_OPEN); p.frames(2); p.shot("arms_page"); c.overlay=CivView.O_NONE;
    // ---- 1. bombardment
    r.frontSys=-1; CivView.rivalsOn=false;
    double rep0=civ.reputation, pop0=rc.pop, mood0=r.mood;
    c.visRnd.setSeed(3);
    check(p, c.bombard(P)==null, "slug fired");
    Body slug=null; for (Body b: v.bodies) if (b.impactor==3) slug=b;
    check(p, slug!=null && civ.slugs.size()==1, "a real slug flies");
    check(p, c.bombBlock(P)!=null && c.bombBlock(P).contains("reloads"), "the driver reloads");
    int steps=run(p, v, slug, 80000);
    p.log("SLUG after "+steps+" steps alive="+slug.alive+" pop "+Civ.fmtPop(pop0)+" -> "+Civ.fmtPop(rc.pop)+" rep "+String.format("%.1f -> %.1f",rep0,civ.reputation)+" mood "+String.format("%.0f -> %.0f",mood0,r.mood)+" infamy "+String.format("%.1f",civ.infamy));
    check(p, rc.pop<pop0, "the slug struck and killed people");
    check(p, civ.reputation<rep0 && civ.infamy>0, "the galaxy saw it");
    ev(p, civ, c);
    // ---- 2. drop a moon on the planet
    civ.slugIn=0;
    Body M=moon(v, P, P.r*7, 0.03, "Testmoon");
    c.computeHill();
    check(p, c.moonHost(M)==P, "moon circles "+P.name);
    double rep1=civ.reputation; pop0=rc.pop; int atro=civ.atrocities;
    check(p, c.startTug(M, Arms.TUG_LOWER)==null, "engines start to drop the moon");
    steps=run(p, v, M, 200000);
    double days=steps>0? 0:0;
    p.log("MOON after "+steps+" steps alive="+M.alive+" tugs="+civ.tugs.size()+" pop "+Civ.fmtPop(pop0)+" -> "+Civ.fmtPop(rc.pop)+" rep "+String.format("%.1f -> %.1f",rep1,civ.reputation)+" atrocities "+atro+" -> "+civ.atrocities);
    check(p, !M.alive, "the moon fell on its planet");
    check(p, rc.pop<pop0*0.6, "most people below died");
    check(p, civ.atrocities>atro && civ.reputation<rep1-10, "a moon drop is an atrocity");
    ev(p, civ, c);
    // ---- 3. throw a moon free (nobody lives on it: no atrocity)
    Body F=moon(v, P, P.r*9, 0.02, "Freemoon"); c.computeHill();
    atro=civ.atrocities;
    check(p, c.startTug(F, Arms.TUG_FREE)==null, "engines start to free a moon");
    int i=0; for (; i<300000 && !civ.tugs.isEmpty() && F.alive; i++) v.advance();
    Body pr=c.primaryOf(F); c.computeHill(); Body fh=c.hostOf(F);
    p.log("FREE hill host now "+(fh==null?"-":fh.name));
    p.log("FREE after "+i+" steps alive="+F.alive+" tugs="+civ.tugs.size()+" pulled most by "+(pr==null?"-":pr.name)+String.format(" dist from planet %.1f", Math.hypot(F.x-P.x,F.y-P.y)));
    check(p, F.alive && civ.tugs.isEmpty() && i>10 && (fh==null || fh.star), "the moon broke free and circles the star");
    check(p, civ.atrocities==atro, "freeing an empty moon is no atrocity");
    ev(p, civ, c);
    // ---- 4. raise a moon's orbit
    F.alive=false; v.bodies.remove(F);
    Body R=moon(v, P, Math.max(P.r*2, 0.15*c.hillOf(P)), 0.02, "Raisemoon"); p.log("HILL of "+P.name+" "+String.format("%.2f", c.hillOf(P))); c.computeHill();
    double d0=Math.hypot(R.x-P.x,R.y-P.y);
    check(p, c.startTug(R, Arms.TUG_RAISE)==null, "engines start to raise a moon");
    i=0; for (; i<300000 && !civ.tugs.isEmpty() && R.alive; i++) v.advance();
    double a1=0; int n=0; for (int k=0;k<4000;k++){ v.advance(); a1+=Math.hypot(R.x-P.x,R.y-P.y); n++; } a1/=n;
    p.log(String.format("RAISE after %d steps mean distance %.1f (was %.1f)", i, a1, d0));
    c.computeHill(); check(p, R.alive && a1>d0*1.2 && c.hostOf(R)==P, "the orbit is higher, still around its planet");
    ev(p, civ, c);
    // ---- 5. save round trip with a tug and a slug in flight
    Body S2=moon(v, P, P.r*12, 0.02, "Savemoon"); c.computeHill(); c.startTug(S2, Arms.TUG_RAISE); civ.slugIn=0; c.bombard(P);
    Civ re=Civ.load(civ.save());
    check(p, re.tugs.size()==civ.tugs.size() && re.slugs.size()==civ.slugs.size() && Math.abs(re.infamy-civ.infamy)<0.01 && re.atrocities==civ.atrocities, "tugs, slugs and infamy survive a save");
    ev(p, civ, c);
    // ---- 6. the star: your own sun is off limits; another star collapses
    check(p, c.starBlock(star)!=null && c.starBlock(star).contains("own sun"), "not your own sun");
    Galaxy.StarSys heavy=null, light=null;
    for (Galaxy.StarSys st: v.galaxy.systems) { if (st.index==civ.homeSys || st.merged) continue; if (heavy==null && st.m1>=9000 && st.m1<40000) heavy=st; if (light==null && st.m1<3000 && st.m1>0) light=st; }
    for (Galaxy.StarSys st: new Galaxy.StarSys[]{heavy, light}) {
      if (st==null) { p.log("no star of this kind"); continue; }
      v.loadSystem(st); v.galaxyOpen=false; p.frames(2);
      Civ.CraftRec k=new Civ.CraftRec(); k.kind=Civ.K_SURVEY; k.sys=st.index; k.name="Scout "+st.index; civ.crafts.add(k);
      Body s=v.anchorBody();
      Civ.RCol rw=new Civ.RCol(); rw.rival=r.id; rw.sys=st.index; rw.body="Testworld"; rw.pop=500; rw.cap=600; civ.rcols.add(rw);
      double rep2=civ.reputation; int at0=civ.atrocities; int emb0=0; for (Civ.Rival o: civ.rivals) if (o.embargo>0) emb0++;
      for (Civ.Rival o: civ.rivals) o.met=true;
      for (Civ.RCol x: civ.rcols) if (x.sys==st.index) { Civ.Rival o=civ.rival(x.rival); if (!o.war) p.log("  (at war with the "+o.name+" for the test)"); o.war=true; }
      String err=c.destabilise(s);
      int emb=0; for (Civ.Rival o: civ.rivals) if (o.embargo>0) emb++;
      p.log("STAR "+st.name+" m="+Civ.fmt(s.m)+" -> "+err+" novae="+civ.novae.get(st.index)+" pop "+Civ.fmtPop(rw.pop)+" rep "+String.format("%.1f -> %.1f",rep2,civ.reputation)+" embargoes "+emb0+" -> "+emb);
      check(p, err==null && civ.atrocities>at0 && (civ.reputation<rep2-20 || civ.reputation<=0) && emb>=emb0 && emb>0, "destabilising "+st.name+" is the worst atrocity");
      if (s.m>=Arms.NOVA_MASS) {
        check(p, civ.novae.get(st.index)!=null && civ.novae.get(st.index)>0, "a heavy star starts to collapse");
        CivView.starEventsOn=true; c.rollGreatEvents(Arms.NOVA_DAYS+1); CivView.starEventsOn=false;
        boolean left=false; for (Civ.RCol x: civ.rcols) if (x.sys==st.index) left=true;
        check(p, !left && civ.novae.get(st.index)<=0, "the supernova destroyed their worlds");
      } else check(p, rw.pop<300, "a light star's superflare scorched the worlds");
      p.frames(3); p.shot("arms_star_"+(st==heavy?"heavy":"light"));
      ev(p, civ, c);
    }
    p.log("ARMSTEST fails="+fails);
  }
}
