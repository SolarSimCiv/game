package net.notaglitch.SolarSim;
import org.junit.Test; import org.junit.runner.RunWith; import org.robolectric.Robolectric; import org.robolectric.RobolectricTestRunner; import org.robolectric.annotation.Config;
import java.util.*;
@RunWith(RobolectricTestRunner.class) @Config(sdk = 35, manifest = Config.NONE)
public class DebrisCheck { @Test public void run() {
  MainActivity a = Robolectric.buildActivity(MainActivity.class).setup().get();
  SimView v = (SimView) ((android.view.ViewGroup)a.findViewById(android.R.id.content)).getChildAt(0);
  Galaxy g=new Galaxy("T",99L,0,330,60,1); v.galaxy=g; v.civ=null;
  Galaxy.StarSys st=null; for (Galaxy.StarSys s: g.systems) if (s.special<0 && !s.habitable && s.index>0) { st=s; break; }
  Map<String,Integer> cause=new TreeMap<>();
  String[] want={"Shattered Reach","The Great Belt","Vulcan Belt","Twin Belts"};
  for (int k=0;k<Notables.count();k++) {
    if (!Arrays.asList(want).contains(Notables.NAMES[k])) continue;
    st.special=Galaxy.S_NOTABLE0+k; Notables.build(st,k,new Random(k*7L)); v.loadSystem(st); v.currentSystem=st;
    StringBuilder sb=new StringBuilder("DEB "+Notables.NAMES[k]+" "+st.extras+" :");
    v.computeAccelerations(); double t=0; double year=360*SimView.DAY; int mark=0;
    double[] marks={0,0.25,0.5,1,2,4};
    while (mark<marks.length) {
      if (t>=marks[mark]*year) { int n=0; for (Body b: v.bodies) if (b.alive && b.name.equals("Asteroid")) n++; sb.append(" y").append(marks[mark]).append('=').append(n); mark++; continue; }
      double dt=Math.max(1e-4,Math.min(0.02,Math.sqrt(v.minStep2)));
      ArrayList<Body> ast=new ArrayList<>(); for (Body b: v.bodies) if (b.alive && b.name.equals("Asteroid")) ast.add(b);
      double[][] pos=new double[ast.size()][]; for (int i=0;i<ast.size();i++) pos[i]=new double[]{ast.get(i).x,ast.get(i).y};
      v.step(dt); t+=dt;
      for (int i=0;i<ast.size();i++) { Body b=ast.get(i); if (b.alive) continue; Body nb=null; double bd=1e18; for (Body o: v.bodies) if (o.alive && o!=b) { double d=Math.hypot(o.x-pos[i][0],o.y-pos[i][1])-o.r; if (d<bd){bd=d;nb=o;} }
        String key=nb==null?"none":(nb.star?"STAR":nb.name.equals("Asteroid")?"asteroid":nb.name); cause.merge(key,1,Integer::sum); }
    }
    System.out.println(sb+" causes "+cause); cause.clear();
  }
}}
