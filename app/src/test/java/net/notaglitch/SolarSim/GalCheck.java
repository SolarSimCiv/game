package net.notaglitch.SolarSim;
import java.util.*;
@org.junit.runner.RunWith(org.robolectric.RobolectricTestRunner.class) @org.robolectric.annotation.Config(sdk = 35, manifest = org.robolectric.annotation.Config.NONE)
public class GalCheck { @org.junit.Test public void run(){
  int[] sizes={50,120,330,600,1000};
  for (int n: sizes) {
    int tot=0, spec=0, sol=0, gal=0, maxSol=0; TreeMap<Integer,Integer> types=new TreeMap<>(); /* notable sites use specials past the classic 11 */ boolean homeOk=true;
    int seeds = n>=600? 40 : 200;
    for (long seed=1; seed<=seeds; seed++){
      Galaxy g=new Galaxy("T",seed*7919L,(int)(seed%5),n,30,1);
      gal++; tot+=g.systems.size(); int s=0, so=0;
      for (Galaxy.StarSys st: g.systems) if (st.special>=0){ s++; types.merge(st.special,1,Integer::sum); if (st.special==Galaxy.S_SOL) so++; }
      spec+=s; sol+= so>0?1:0; maxSol=Math.max(maxSol,so);
      if (g.randomHabitable(new Random(g.seed),null)==null) homeOk=false;
    }
    System.out.printf("n=%4d galaxies=%d special=%.1f%% galaxiesWithSol=%d/%d (max per galaxy %d) homeOk=%b types=%s%n", n, gal, 100.0*spec/tot, sol, gal, maxSol, homeOk, types);
  }
  Galaxy.FORCE_SOL=true; Galaxy g=new Galaxy("T",42,0,330,30,1); for (Galaxy.StarSys st: g.systems) if (st.special==Galaxy.S_SOL) { System.out.println("forced Sol: "+st.name+" planets="+st.planets.size()+" moons="+st.moonCount()+" hab="+st.habitable+" earth tag="+Galaxy.tagOf(st,"Earth")); }
  Galaxy.FORCE_SOL=false;
  // reproducibility
  Galaxy g1=new Galaxy("T",99,0,330,30,1), g2=new Galaxy("T",99,0,330,30,1); boolean same=true; for(int i=0;i<330;i++) if (g1.systems.get(i).special!=g2.systems.get(i).special) same=false; System.out.println("deterministic="+same);
  Galaxy old=new Galaxy("T",99,0,330,30,1,2); int os=0; for (Galaxy.StarSys st: old.systems) if (st.special>=0) os++; System.out.println("gen2 (old saves) specials="+os);
}}
