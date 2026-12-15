package net.notaglitch.SolarSim;
import android.graphics.Bitmap; import android.graphics.Canvas; import android.view.MotionEvent;
import org.junit.Test; import org.junit.runner.RunWith;
import org.robolectric.Robolectric; import org.robolectric.RobolectricTestRunner;
import org.robolectric.annotation.Config; import org.robolectric.annotation.GraphicsMode;
import java.io.FileOutputStream;
/**
 * the hyperlane web on the galaxy map, one galaxy per run: GTYPE (0 spiral, 1 barred), GSEED (picks the arm count:
 * see LaneSeedProbe), GSTARS. Two shots, every star charted: with the influence map and without it.
 */
@RunWith(RobolectricTestRunner.class) @Config(sdk = 35, manifest = Config.NONE, qualifiers = "w411dp-h891dp-xxhdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
public class LaneGalleryTest {
  static final String D = "build/test-output/shots/";
  SimView v; Bitmap b; long t = 0;
  void frames(int n) { for (int i=0;i<n;i++) { org.robolectric.shadows.ShadowSystemClock.advanceBy(java.time.Duration.ofMillis(16)); v.draw(new Canvas(b)); } }
  void shot(String name) throws Exception { frames(1); new java.io.File(D).mkdirs(); try (FileOutputStream f = new FileOutputStream(D+name+".png")) { b.compress(Bitmap.CompressFormat.PNG, 100, f); } }
  void ev(int a, float x, float y) { t += 16; MotionEvent e = MotionEvent.obtain(0, t, a, x, y, 0); v.onTouchEvent(e); e.recycle(); }
  SimView.Btn find(int id) { for (int i=0;i<v.uiN;i++){ SimView.Btn x=v.ui.get(i); if (x.id==id) return x;} return null; }
  void tap(int id) { frames(1); SimView.Btn x = find(id); if (x==null) throw new RuntimeException("no button "+id); float cx=x.r.centerX(), cy=x.r.centerY(); ev(0,cx,cy); ev(1,cx,cy); frames(1); }
  void clean() { v.toastText.clear(); v.toastTime.clear(); v.gSel=null; v.selected=null; }
  @Test public void lanes() throws Exception {
    TestDefaults.reset();
    CivView.flaresOn=false; CivView.tradersOn=false; CivView.starEventsOn=false; CivView.visitorsOn=false;
    try {
      MainActivity a = Robolectric.buildActivity(MainActivity.class).setup().get();
      v = (SimView) ((android.view.ViewGroup)a.findViewById(android.R.id.content)).getChildAt(0);
      int w = 1080, h = 2340;
      v.measure(android.view.View.MeasureSpec.makeMeasureSpec(w, 1073741824), android.view.View.MeasureSpec.makeMeasureSpec(h, 1073741824));
      v.layout(0,0,w,h);
      b = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888);
      frames(3);
      tap(SimView.U_T_NEW); tap(SimView.U_T_SINGLE);
      int type = Integer.parseInt(System.getenv().getOrDefault("GTYPE", "0"));
      int seed = Integer.parseInt(System.getenv().getOrDefault("GSEED", "1"));
      int stars = Integer.parseInt(System.getenv().getOrDefault("GSTARS", "330"));
      v.cSeed = seed; v.cType = type; v.cStars = stars; v.cHaz = 0; v.cDirty = true;
      tap(519); frames(5); tap(CivView.C_TUT_SKIP); v.selected = null; frames(5);
      Civ civ = v.civ; Galaxy g = v.galaxy;
      for (Civ.Rival r : civ.rivals) r.met = true;
      v.speedIdx = SimView.CIV_SPEEDS.length - 1; for (int i = 0; i < 120; i++) v.advance();
      for (Galaxy.StarSys st : g.systems) civ.seen.add(st.index);
      java.lang.reflect.Field af = Galaxy.class.getDeclaredField("arms"); af.setAccessible(true);
      int arms = af.getInt(g);
      String name = "lanes_" + (type == 1 ? "barred" : "spiral") + "_" + arms + "arms_" + g.systems.size() + "stars";
      System.out.println("PLAY: " + name + " seed " + seed);
      v.openGalaxy(); frames(4); clean();
      double ext = g.extent();
      v.gcx = 0; v.gcy = 0; v.gzoom = Math.min(v.getWidth(), v.getHeight() * 0.8) / (2 * ext * 1.02);
      frames(4); clean(); shot(name + "_influence");
      CivView.territoriesOn = false;
      frames(2); clean(); shot(name + "_plain");
    } finally {
      CivView.territoriesOn = true; CivView.rivalsOn = true; CivView.tradersOn = true; CivView.flaresOn = true; CivView.starEventsOn = true; CivView.visitorsOn = true;
    }
  }
}
