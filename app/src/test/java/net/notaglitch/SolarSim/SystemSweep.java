package net.notaglitch.SolarSim;
import org.junit.Test; import org.junit.runner.RunWith; import org.robolectric.Robolectric; import org.robolectric.RobolectricTestRunner; import org.robolectric.annotation.Config;
import java.util.*;
/** Loads every system of several generated galaxies (ordinary, hazard, magnetar, special, notable) and runs its physics:
 *  each must load, keep its worlds, give belts rocks, and keep every planet and moon on its host. Not in the suite (slow). */
@RunWith(RobolectricTestRunner.class) @Config(sdk = 35, manifest = Config.NONE)
public class SystemSweep { @Test public void run() {
  TestDefaults.reset();
  MainActivity a = Robolectric.buildActivity(MainActivity.class).setup().get();
  SimView v = (SimView) ((android.view.ViewGroup)a.findViewById(android.R.id.content)).getChildAt(0);
  int gals=Integer.getInteger("sw.gals",5), steps=Integer.getInteger("sw.steps",40000), off=Integer.getInteger("sw.off",0);
  int total=0, bad=0, crash=0, emptyBelt=0; Map<String,int[]> byKind=new TreeMap<>();
  for (int gi=0; gi<gals; gi++) {
    int type=(gi+off)%5; Galaxy g=new Galaxy("T", 5000+(gi+off)*7919L, type, 330, 40, Galaxy.lanesArg(1, 30)); v.galaxy=g; v.civ=null;
    for (Galaxy.StarSys st: g.systems) {
      String kind = st.hz>=0 ? "hazard:"+Hazard.NAMES[st.hz] : st.mag>=0 ? "magnetar" : Galaxy.isNotable(st.special) ? "notable" : st.special>=0 ? "special:"+Galaxy.SPECIAL_NAMES[st.special] : "ordinary:"+Galaxy.KIND_NAMES[st.kind];
      int[] kc=byKind.get(kind); if (kc==null) byKind.put(kind, kc=new int[2]); kc[0]++; total++;
      StringBuilder pr=new StringBuilder();
      try {
        v.loadSystem(st); v.currentSystem=st;
        int stars=0, worlds=0, rocks=0; for (Body b: v.bodies) { if (b.star) stars++; else if (!b.debris && b.craft==0) worlds++; if (b.debris && b.name.equals("Asteroid")) rocks++; }
        if (stars==0) pr.append("no star; ");
        if (worlds < st.planets.size()) pr.append("worlds ").append(worlds).append("<").append(st.planets.size()).append("; ");
        if (Galaxy.beltRich(st)>0 && rocks==0 && st.extras.contains("belt/")) { pr.append("belt has no rocks; "); emptyBelt++; }
        Map<Body,Body> host=new HashMap<>(); for (Body b: v.bodies) if (b.alive && !b.star && !b.debris && b.craft==0) host.put(b, b.moon ? planetOf(v,b) : v.dominantAttractor(b.x,b.y,b));
        v.computeAccelerations(); for (double left=steps*0.005; left>1e-9; ) { double dt=Math.min(left, Math.max(Math.min(0.02, Math.sqrt(v.minStep2)), SimView.DT_MIN)); v.step(dt); left-=dt; } // the game's own step sizes
        for (Map.Entry<Body,Body> e: host.entrySet()) { Body b=e.getKey(), h=e.getValue();
          if (!b.alive) { pr.append(b.name).append(" LOST; "); continue; }
          if (b.moon) { if (h!=null && planetOf(v,b)!=h) pr.append(b.name).append(" left ").append(h.name).append("; "); continue; }
          Body h2=v.dominantAttractor(b.x,b.y,b);
          boolean ok = h2==h || (h2!=null && h2.moon && h2.name.startsWith(b.name+" ") && h!=null && h.star) || (h!=null && h.moon && h.name.startsWith(b.name+" ") && h2!=null && h2.star) /* a far world can feel its own moon more than its star */ || (h2!=null && !h2.star && b.name.startsWith(h2.name+" ")) || (h!=null && h2!=null && h.star && h2.star);
          if (!ok) pr.append(b.name).append(" moved ").append(h==null?"-":h.name).append("->").append(h2==null?"-":h2.name).append("; ");
        }
      } catch (RuntimeException ex) { crash++; pr.append("CRASH ").append(ex); }
      if (pr.length()>0) { bad++; kc[1]++; System.out.println("SW PROBLEM g"+(gi+off)+" "+st.name+" ["+kind+"] "+pr); }
    }
    System.out.println("SW galaxy "+(gi+off)+" type "+type+" done: "+g.systems.size()+" systems");
  }
  for (Map.Entry<String,int[]> e: byKind.entrySet()) System.out.println("SW kind "+e.getKey()+": "+e.getValue()[0]+" systems, "+e.getValue()[1]+" with problems");
  System.out.println("SW total="+total+" bad="+bad+" crash="+crash+" emptyBelt="+emptyBelt);
}
  /** the world a moon is bound to: inside its Hill sphere and with negative orbital energy about it */
  static Body planetOf(SimView v, Body m) {
    Body star=null; for (Body x: v.bodies) if (x.star && x.alive && (star==null || x.m>star.m)) star=x;
    Body best=null; double bd=1e30;
    for (Body p: v.bodies) { if (p==m || !p.alive || p.star || p.debris || p.craft!=0 || p.m<=m.m) continue;
      double d=Math.hypot(m.x-p.x,m.y-p.y), a=star==null?1e30:Math.hypot(p.x-star.x,p.y-star.y), hill=a*Math.cbrt(p.m/(3*(star==null?1:star.m)));
      double dv2=(m.vx-p.vx)*(m.vx-p.vx)+(m.vy-p.vy)*(m.vy-p.vy);
      if (d<hill && 0.5*dv2 - SimView.G*p.m/d < 0 && d<bd) { bd=d; best=p; } }
    return best;
  }
}
