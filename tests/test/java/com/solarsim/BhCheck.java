package com.solarsim;
import org.junit.Test; import org.junit.runner.RunWith; import org.robolectric.Robolectric; import org.robolectric.RobolectricTestRunner; import org.robolectric.annotation.Config;
import java.util.*;
@RunWith(RobolectricTestRunner.class) @Config(sdk = 35, manifest = Config.NONE, qualifiers = "w411dp-h891dp-xxhdpi") @org.robolectric.annotation.GraphicsMode(org.robolectric.annotation.GraphicsMode.Mode.NATIVE)
public class BhCheck { @Test public void run() {
  MainActivity a = Robolectric.buildActivity(MainActivity.class).setup().get();
  SimView v = (SimView) ((android.view.ViewGroup)a.findViewById(android.R.id.content)).getChildAt(0);
  int W=1080,H=2340; v.measure(android.view.View.MeasureSpec.makeMeasureSpec(W,1073741824), android.view.View.MeasureSpec.makeMeasureSpec(H,1073741824)); v.layout(0,0,W,H);
  android.graphics.Bitmap bm=android.graphics.Bitmap.createBitmap(W,H,android.graphics.Bitmap.Config.ARGB_8888); for(int i=0;i<3;i++) v.draw(new android.graphics.Canvas(bm));
  Map<Integer,Galaxy.StarSys> found=new TreeMap<>(); Map<Integer,Galaxy> gal=new HashMap<>(); int[] hist=new int[6]; int specials=0, gals=0;
  for (int seed=1; seed<=120; seed++) { int n= seed%5==0?80:(seed%3==0?700:330); Galaxy g=new Galaxy("T",seed*104729L,seed%5,n,60,1); gals++;
    int bh=0; for (Galaxy.StarSys s: g.systems) { if (s.special>=0) specials++; if (s.special>=0 && Galaxy.bhLiving(s.special)) { bh++; if (!found.containsKey(s.special)) { found.put(s.special,s); gal.put(s.special,g);} } }
    hist[Math.min(5,bh)]++; }
  System.out.println("BH per galaxy histogram (0..5+): "+Arrays.toString(hist)+" over "+gals+" galaxies, specials total "+specials);
  for (Map.Entry<Integer,Galaxy.StarSys> e: found.entrySet()) {
    Galaxy.StarSys s=e.getValue(); v.galaxy=gal.get(e.getKey()); v.civ=null; v.loadSystem(s);
    List<Body> bio=new ArrayList<>(); for (Body b: v.bodies) if (b.alive && !b.star && b.ptype==10) bio.add(b);
    StringBuilder sb=new StringBuilder(Galaxy.SPECIAL_NAMES[s.special]+" ("+s.name+", "+v.bodies.size()+" bodies): ");
    v.computeAccelerations(); double T=0; for (int i=0;i<500000;i++){ v.step(0.004); T+=0.004; }
    for (Body b: bio) { Body h=v.dominantAttractor(b.x,b.y,b); Body star=null; double best=0; for (Body x: v.bodies) if (x.star && !x.blackHole && x.alive) { double w=x.m/((x.x-b.x)*(x.x-b.x)+(x.y-b.y)*(x.y-b.y)+1); if (w>best){best=w;star=x;} }
      double r = star==null?-1: v.hzDist(b,star)/v.hzOf(star);
      sb.append(b.name).append(b.alive?"":" DEAD").append(" orbits ").append(h==null?"-":h.name).append(String.format(" hz-ratio %.2f; ", r)); }
    System.out.println("BH "+sb+" after T="+(int)T);
    try { v.screen=0; v.galaxyOpen=false; v.selected=bio.get(0); v.follow=false; v.toastText.clear(); v.zoom=Math.min(W,H)*0.42/(s.sStars.get(0).a*1.3); v.camX=0; v.camY=0; for(int i=0;i<3;i++) v.draw(new android.graphics.Canvas(bm));
      try (java.io.FileOutputStream f=new java.io.FileOutputStream("/tmp/claude-0/s/544326595135/scratchpad/shots/bh_"+s.special+".png")) { bm.compress(android.graphics.Bitmap.CompressFormat.PNG,100,f);} } catch (Exception ex) { System.out.println("BH shot fail "+ex); }
  }
}}
