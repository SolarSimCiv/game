package net.notaglitch.SolarSim;
import java.util.*;
public class SpeciesRunner {
  static double oldCap(int t, boolean moon) {
    double c; switch (t) { case 10: c=2400; break; case 3: c=1800; break; case 2: c=1200; break; case 1: c=250; break; case 0: c=200; break; case 4: c=150; break; case 6: c=120; break; case 5: c=80; break; default: c=0; }
    return moon ? c*0.4 : c;
  }
  static String z(double[] z) { return z==null?"null":String.format("ocean %.0f%% land %.0f%% rock %.0f%%", z[0]*100, z[1]*100, z[2]*100); }
  static void run(SpeciesTest p) throws Exception {
    SimView v=p.v; CivView.tradersOn=false; CivView.flaresOn=false; CivView.starEventsOn=false;
    for (int sp=0; sp<3; sp++) {
      v.cSpecies=sp; v.cSeed=7919*4; v.cDirty=true;
      if (sp==0) p.tap(519); else v.createGalaxy();
      p.frames(5); try { p.tap(CivView.C_TUT_SKIP); } catch (RuntimeException e) {}
      v.selected=null; p.frames(2);
      CivView c=v.civView; Civ civ=v.civ; Civ.Colony hc=civ.homeColony(); Body home=c.find(civ.homeBody);
      p.log("SPECIES "+Civ.SPECIES_NAMES[civ.species]+" home "+civ.homeBody+" ptype="+hc.ptype+" mass="+String.format("%.2f",hc.mass)+" size="+String.format("%.2f",Civ.sizeMul(hc.ptype,hc.mass,hc.moon))+" zones "+z(hc.zones)+" cap="+Civ.fmtPop(hc.cap)+" pop="+Civ.fmtPop(hc.pop)+" metals dep="+String.format("%.2f", c.deposits(hc.sys,hc.body,hc.ptype)[1]));
      p.log("  re-measured live body: "+z(v.renderer.zones(home))+" surf="+home.surf);
      v.paused=true; v.follow=false; v.camX=home.x; v.camY=home.y; v.zoom=0.42*1080/home.r; v.toastText.clear(); p.frames(3); p.shot("species_"+sp+"_home");
      // census: every world in the galaxy, what this species could hold there
      boolean domes=civ.tech[Civ.T_DOMES]; civ.tech[Civ.T_DOMES]=true;
      TreeMap<Integer,double[]> by=new TreeMap<>(); // type -> n, sumNew, sumOld, oc, la, ro, settleable, moons n, moons new, moons old
      for (Galaxy.StarSys st : v.galaxy.systems) for (Galaxy.Planet pl : st.planets) {
        List<Object[]> ws=new ArrayList<>(); ws.add(new Object[]{pl.name, pl.type, pl.m, false}); for (Galaxy.Moon mo: pl.moons) ws.add(new Object[]{mo.name, mo.type, mo.m, true});
        for (Object[] w: ws) { String nm=(String)w[0]; int t=(Integer)w[1]; double m=(Double)w[2]; boolean moon=(Boolean)w[3];
          double[] zz=c.zonesOf(st.index,nm,t,m); double nw=civ.canSettle(t)?civ.baseCap(t,m,zz,moon):0, od=(Civ.habitable(t)||(t!=7&&t!=8&&t!=9))?oldCap(t,moon):0;
          double[] a=by.computeIfAbsent(t,k->new double[10]);
          if (!moon) { a[0]++; a[1]+=nw; a[2]+=od; a[3]+=zz[0]; a[4]+=zz[1]; a[5]+=zz[2]; if (nw>0) a[6]++; } else { a[7]++; a[8]+=nw; a[9]+=od; }
        } }
      civ.tech[Civ.T_DOMES]=domes;
      for (Map.Entry<Integer,double[]> e: by.entrySet()) { double[] a=e.getValue(); int t=e.getKey(); if (a[0]+a[7]==0) continue;
        p.log(String.format("  %-12s planets %4d  new %6.0f old %6.0f  zones o%3.0f%% l%3.0f%% r%3.0f%% | moons %4d new %5.0f old %5.0f", Body.P_NAMES[t], (int)a[0], a[0]>0?a[1]/a[0]:0, a[0]>0?a[2]/a[0]:0, a[0]>0?100*a[3]/a[0]:0, a[0]>0?100*a[4]/a[0]:0, a[0]>0?100*a[5]/a[0]:0, (int)a[7], a[7]>0?a[8]/a[7]:0, a[7]>0?a[9]/a[7]:0)); }
      // growth from founding: does the homeworld settle at a stable level?
      Civ.Deposits dep=new Civ.Deposits(){ public double[] of(Civ.Colony cc){ return c.deposits(cc.sys,cc.body,cc.ptype);} };
      for (int d=0; d<=400; d++) { civ.tick(1, dep); if (d%50==0) p.log(String.format("  GROW day %3d pop %s cap %s food %.0f rate %+.2f starving %s unrest %.2f", d, Civ.fmtPop(hc.pop), Civ.fmtPop(hc.cap), civ.res[Civ.FOOD], civ.rate[Civ.FOOD], hc.starving, civ.unrest)); }
      Civ re=Civ.load(civ.save()); p.log("  SAVE species="+re.species+" zones "+z(re.homeColony().zones)+" mass="+re.homeColony().mass);
    }
  }
}
