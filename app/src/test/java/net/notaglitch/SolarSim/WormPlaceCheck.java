package net.notaglitch.SolarSim;
import java.util.*;
@org.junit.runner.RunWith(org.robolectric.RobolectricTestRunner.class) @org.robolectric.annotation.Config(sdk = 35, manifest = org.robolectric.annotation.Config.NONE)
public class WormPlaceCheck { @org.junit.Test public void run(){
  int[] sizes={50,60,100,200,330,500,750,1000};
  for (int n: sizes) {
    int seeds=12; double pairs=0, saved=0, endVal=0, gateN=0, gateD=0, specEnds=0, habEnds=0, ends=0; long ms=0; int minP=99,maxP=0;
    for (long seed=1; seed<=seeds; seed++){
      long t0=System.currentTimeMillis();
      Galaxy g=new Galaxy("T",seed*7919L,(int)(seed%5),n,30,1);
      ms+=System.currentTimeMillis()-t0;
      int p=g.wormA.length; pairs+=p; minP=Math.min(minP,p); maxP=Math.max(maxP,p);
      Galaxy.StarSys home=g.randomHabitable(new Random(g.seed),null);
      int[] fh=home==null?null:g.jumpsFrom(home.index);
      int nearest=999;
      for (int i=0;i<p;i++){
        int a=g.wormA[i], b=g.wormB[i];
        saved+=g.jumpsFrom(a)[b];
        for (int e: new int[]{a,b}){ Galaxy.StarSys s=g.systems.get(e); ends++; if (s.special>=0) specEnds++; if (s.habitable) habEnds++; if (fh!=null && fh[e]>=0) nearest=Math.min(nearest,fh[e]); }
      }
      if (p>0 && nearest<999){ gateN++; gateD+=nearest; }
    }
    System.out.println(String.format("WP stars=%d pairs avg=%.1f (min %d max %d) lane jumps bypassed avg=%.1f  ends: living %.0f%% notable %.0f%%  nearest mouth to home avg=%.1f jumps  gen %.0fms",
      n, pairs/seeds, minP, maxP, pairs>0?saved/pairs:0, ends>0?100*habEnds/ends:0, ends>0?100*specEnds/ends:0, gateN>0?gateD/gateN:0, ms/(double)seeds));
  }
  // what the old random placement gave, for comparison
  int oldH=0, oldS=0, oldE=0; double oldSaved=0; int oldP=0;
  for (long seed=1; seed<=12; seed++){ Galaxy g=new Galaxy("T",seed*7919L,(int)(seed%5),330,30,1,5);
    for (int i=0;i<g.wormA.length;i++){ oldP++; oldSaved+=g.jumpsFrom(g.wormA[i])[g.wormB[i]]; for (int e: new int[]{g.wormA[i],g.wormB[i]}){ oldE++; if (g.systems.get(e).habitable) oldH++; if (g.systems.get(e).special>=0) oldS++; } } }
  System.out.println(String.format("WP old (gen 5, 330 stars): pairs avg=%.1f bypassed avg=%.1f ends living %.0f%% notable %.0f%%", oldP/12.0, oldSaved/oldP, 100.0*oldH/oldE, 100.0*oldS/oldE));
}}
