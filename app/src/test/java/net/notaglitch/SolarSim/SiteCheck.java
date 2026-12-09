package net.notaglitch.SolarSim;
import org.junit.Test; import org.junit.runner.RunWith; import org.robolectric.Robolectric; import org.robolectric.RobolectricTestRunner; import org.robolectric.annotation.Config;
import java.util.*;
@RunWith(RobolectricTestRunner.class) @Config(sdk = 35, manifest = Config.NONE)
public class SiteCheck { @Test public void run() {
  MainActivity a = Robolectric.buildActivity(MainActivity.class).setup().get();
  SimView v = (SimView) ((android.view.ViewGroup)a.findViewById(android.R.id.content)).getChildAt(0);
  int uniq=0; for (int k=0;k<Notables.count();k++){ String s=Notables.SPECS[k]; if (s.contains(" X")||s.contains(":g")||s.contains(":q")) uniq++; }
  System.out.println("NB count="+Notables.count()+" unique="+uniq);
  int[] hist=new int[40]; for (int seed=1; seed<=30; seed++){ Galaxy g=new Galaxy("T",seed*31337L,seed%5,seed%3==0?700:330,60,1); int n=0; Set<Integer> seen=new HashSet<>(); boolean dup=false; for (Galaxy.StarSys s: g.systems) if (Galaxy.isNotable(s.special)) { n++; if(!seen.add(s.special)) dup=true; } System.out.print(" "+g.systems.size()+":"+n+(dup?"DUP":"")); }
  System.out.println();
  Galaxy g=new Galaxy("T",99L,0,330,60,1); v.galaxy=g; v.civ=null;
  Galaxy.StarSys st=null; for (Galaxy.StarSys s: g.systems) if (s.special<0 && !s.habitable && s.index>0) { st=s; break; }
  String only=System.getProperty("nb.only");
  int bad=0;
  int NS=Notables.SITES.length, NH=0; for (String[] h: Hazard.SPECS) NH+=h.length;
  for (int q=0;q<NS+NH;q++) {
    int k=Notables.count()+q;
    if (only!=null && !(","+only+",").contains(","+q+",")) continue;
    st.hz=-1;
    if (q<NS) { st.special=Galaxy.S_NOTABLE0+k; Notables.build(st,k,new Random(k*7L)); }
    else { int z=q-NS, t=0; while (z>=Hazard.SPECS[t].length) { z-=Hazard.SPECS[t].length; t++; } st.special=-1; st.hz=t; st.name="Hz"+q; Notables.buildSpec(st, Hazard.SPECS[t][z], new Random(q)); }
    v.loadSystem(st); v.currentSystem=st;
    Map<Body,Body> host=new HashMap<>(); for (Body b: v.bodies) if (b.alive && !b.star && !b.debris) host.put(b, v.dominantAttractor(b.x,b.y,b));
    int n0=v.bodies.size(); v.computeAccelerations(); for (int i=0;i<50000;i++) v.step(0.005);
    StringBuilder pr=new StringBuilder();
    for (Map.Entry<Body,Body> e: host.entrySet()) { Body b=e.getKey(); Body h=e.getValue(); if (!b.alive) { pr.append(b.name).append(" LOST; "); continue; }
      Body h2=v.dominantAttractor(b.x,b.y,b); boolean ok = h2==h || (h2!=null && !h2.star && b.name.startsWith(h2.name+" ")) || (h!=null && h2!=null && h.star && h2.star && st.kind==4);
      if (!ok) pr.append(b.name).append(" moved ").append(h==null?"-":h.name).append("->").append(h2==null?"-":h2.name).append("; ");
      if (b.ptype==10) { Body star=null; double best=0; for (Body x: v.bodies) if (x.star && !x.blackHole && x.stype==0 && x.alive) { double w=x.m/((x.x-b.x)*(x.x-b.x)+(x.y-b.y)*(x.y-b.y)+1); if (w>best){best=w;star=x;} }
        double r= star==null?-1: v.hzDist(b,star)/v.hzOf(star); if (r<0.85||r>=1.35) pr.append(b.name).append(String.format(" climate %.2f; ",r)); } }
    int alive=0; for (Body b: v.bodies) if (b.alive) alive++;
    if (pr.length()>0) bad++;
    System.out.println("NB "+q+" "+(q<NS?Notables.NAMES[k]:Hazard.NAMES[st.hz])+" bodies "+n0+"->"+alive+(pr.length()>0?" PROBLEM "+pr:" ok"));
  }
  System.out.println("NB bad="+bad);
}}
