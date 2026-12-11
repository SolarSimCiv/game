package net.notaglitch.SolarSim;
import android.graphics.Bitmap; import android.graphics.Canvas; import android.view.MotionEvent;
import org.junit.Test; import org.junit.runner.RunWith;
import org.robolectric.Robolectric; import org.robolectric.RobolectricTestRunner;
import org.robolectric.annotation.Config; import org.robolectric.annotation.GraphicsMode;
import java.io.FileOutputStream;
@RunWith(RobolectricTestRunner.class) @Config(sdk = 35, manifest = Config.NONE, qualifiers = "w411dp-h891dp-xxhdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
public class GalEvTest {
  static final String D = "build/test-output/shots/";
  SimView v; Bitmap b; long t = 0;
  int seen=0; java.util.HashSet<String> told=new java.util.HashSet<>();
  void frames(int n) { for (int i=0;i<n;i++) { org.robolectric.shadows.ShadowSystemClock.advanceBy(java.time.Duration.ofMillis(16)); v.draw(new Canvas(b)); for (String x: new java.util.ArrayList<>(v.toastText)) if (told.add(x)) System.out.println("TOAST: "+x); } }
  Bitmap tiny;
  /** a frame that runs everything but paints into a 1-pixel canvas: for measuring, many times faster */
  void fast(int n) { if (tiny==null) tiny=Bitmap.createBitmap(1,1,Bitmap.Config.ARGB_8888); Canvas cv=new Canvas(tiny); for (int i=0;i<n;i++) { org.robolectric.shadows.ShadowSystemClock.advanceBy(java.time.Duration.ofMillis(16)); v.draw(cv); } }
  void newsDismiss(){ v.civView.newsQ.clear(); }
  void shot(String name) throws Exception { frames(1); new java.io.File(D).mkdirs(); try (FileOutputStream f = new FileOutputStream(D+name+".png")) { b.compress(Bitmap.CompressFormat.PNG, 100, f); } }
  void ev(int a, float x, float y) { t += 16; MotionEvent e = MotionEvent.obtain(0, t, a, x, y, 0); v.onTouchEvent(e); e.recycle(); }
  SimView.Btn find(int id, String label) { for (int i=0;i<v.uiN;i++){ SimView.Btn x=v.ui.get(i); if ((label==null && x.id==id) || (label!=null && label.equals(x.label))) return x;} return null; }
  void tap(int id) { tap(id,null); }
  void tap(int id, String label) { frames(1); SimView.Btn x = find(id,label); if (x==null) throw new RuntimeException("no button "+id+" "+label); float cx=x.r.centerX(), cy=x.r.centerY(); ev(0,cx,cy); ev(1,cx,cy); frames(1); }
  void log(String s){ System.out.println("PLAY: "+s); }
  String res(){ Civ c=v.civ; StringBuilder sb=new StringBuilder(); for(int i=0;i<Civ.NRES;i++) sb.append(Civ.RES_SHORT[i]).append('=').append(Civ.fmt(c.res[i])).append('(').append(Civ.fmtRate(c.rate[i])).append(") "); return sb.toString(); }
  @Test public void play() throws Exception {
    TestDefaults.reset();
    CivView.flaresOn=false; CivView.tradersOn=false;
    MainActivity a = Robolectric.buildActivity(MainActivity.class).setup().get();
    v = (SimView) ((android.view.ViewGroup)a.findViewById(android.R.id.content)).getChildAt(0);
    int w = 1080, h = 2340;
    v.measure(android.view.View.MeasureSpec.makeMeasureSpec(w, 1073741824), android.view.View.MeasureSpec.makeMeasureSpec(h, 1073741824));
    v.layout(0,0,w,h);
    b = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888);
    frames(3);
    tap(SimView.U_T_NEW); tap(SimView.U_T_SINGLE);
    shot("01_create");
    StringBuilder labels=new StringBuilder(); for (int i=0;i<v.uiN;i++) labels.append(v.ui.get(i).id).append(':').append(v.ui.get(i).label).append(", "); log(labels.toString());
    GalEvRunner.run(this);
  }
}
