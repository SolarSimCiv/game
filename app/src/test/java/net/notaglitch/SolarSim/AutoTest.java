package net.notaglitch.SolarSim;
import android.graphics.Bitmap; import android.graphics.Canvas;
import org.junit.Test; import org.junit.runner.RunWith;
import org.robolectric.Robolectric; import org.robolectric.RobolectricTestRunner;
import org.robolectric.annotation.Config; import org.robolectric.annotation.GraphicsMode;
import java.io.FileOutputStream;
@RunWith(RobolectricTestRunner.class) @Config(sdk = 35, manifest = Config.NONE, qualifiers = "w411dp-h891dp-xxhdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
public class AutoTest {
  SimView v; Bitmap b;
  /** frames that only move time on: the game steps inside draw, but a 1x1 canvas skips almost all the pixel work */
  Canvas tiny;
  void shot(String n) throws Exception { v.draw(new Canvas(b)); try (FileOutputStream f = new FileOutputStream("build/test-output/shots/"+n+".png")) { b.compress(Bitmap.CompressFormat.PNG, 100, f); } }
  @Test public void auto() throws Exception {
    TestDefaults.reset();
    MainActivity a = Robolectric.buildActivity(MainActivity.class).setup().get();
    v = (SimView) ((android.view.ViewGroup)a.findViewById(android.R.id.content)).getChildAt(0);
    v.measure(android.view.View.MeasureSpec.makeMeasureSpec(1080, 1073741824), android.view.View.MeasureSpec.makeMeasureSpec(2340, 1073741824));
    v.layout(0,0,1080,2340);
    b = Bitmap.createBitmap(1080, 2340, Bitmap.Config.ARGB_8888);
    tiny = new Canvas(Bitmap.createBitmap(1, 1, Bitmap.Config.ARGB_8888));
    int seeds = Integer.getInteger("seeds", 3);
    for (int seed=1; seed<=seeds; seed++) {
      v.cName="A"+seed; v.cSeed=seed*7919; v.cDirty=true; v.screen=2; v.createGalaxy();
      CivView c=v.civView; c.civ=v.civ; c.computeHill();
      v.civ.tech[Civ.T_AUTOPILOT]=true; v.civ.res[Civ.FUEL]+=500; v.civ.res[Civ.CR]+=500;
      v.selected=null; v.follow=false;
      c.onUi(CivView.C_LAUNCH);
      // destination 1 = first in list (innermost); try the next planet outward from home
      java.util.ArrayList<Body> ds=c.destinations();
      StringBuilder sb=new StringBuilder(); for (Body d: ds) sb.append(d.name).append(d.moon?"(m) ":" ");
      System.out.println("AUTO seed "+seed+" dests: "+sb);
      Body home=c.find(v.civ.homeBody), star=v.anchorBody(); double ha=Math.hypot(home.x-star.x,home.y-star.y);
      Body tgt=null; double best=1e18;
      for (Body bb: ds) if (!bb.moon) { double d=Math.hypot(bb.x-star.x,bb.y-star.y); if (d>ha && d-ha<best){best=d-ha;tgt=bb;} }
      if (tgt==null) { System.out.println("AUTO no outer target"); continue; }
      int guard=0; while (c.aimTarget!=tgt && guard++<50) c.onUi(CivView.C_TGT_NEXT);
      c.onUi(CivView.C_AUTO);
      if (seed==1) shot("30_auto_plotting");
      v.speedIdx=6; v.paused=false;
      int n0=v.civ.crafts.size(); int f=0;
      long t0=System.currentTimeMillis();
      while (c.autoPhase!=0 && f<3000) { v.draw(tiny); f++; }
      System.out.println("AUTO plotted in "+f+" frames, "+(System.currentTimeMillis()-t0)+"ms phase="+c.autoPhase+" launched="+(v.civ.crafts.size()>n0));
      if (v.civ.crafts.size()==n0) { for (String s: v.toastText) System.out.println("AUTO toast "+s); continue; }
      Civ.CraftRec k=v.civ.crafts.get(v.civ.crafts.size()-1);
      if (seed==1) shot("31_auto_launched");
      v.speedIdx=10;
      long t1=System.currentTimeMillis();
      for (f=0; f<20000 && k.autoTarget!=null && v.civ.crafts.contains(k); f++) { v.draw(tiny); }
      System.out.println("AUTO flight took "+(System.currentTimeMillis()-t1)+"ms");
      CivView.Orbit o=c.orbits.get(k);
      System.out.println("AUTO result seed "+seed+" target="+tgt.name+" orbit="+k.orbit+" host="+k.host+" ecc="+(o==null?-1:String.format("%.3f",o.e))+" dv="+String.format("%.2f",k.dv)+" alive="+v.civ.crafts.contains(k)+" "+v.calendar()+" frames="+f);
      for (String s: v.toastText) System.out.println("AUTO toast "+s);
      if (seed==1) { v.selected=(Body)k.body; v.follow=true; for (int q=0;q<10;q++) v.draw(new Canvas(b)); shot("32_auto_parked"); }
      c.cancelMode();
    }
  }
}
