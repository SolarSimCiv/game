package net.notaglitch.SolarSim;
import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertTrue;
import android.graphics.Bitmap; import android.graphics.Canvas; import android.view.MotionEvent;
import org.junit.Test; import org.junit.runner.RunWith;
import org.robolectric.Robolectric; import org.robolectric.RobolectricTestRunner;
import org.robolectric.annotation.Config; import org.robolectric.annotation.GraphicsMode;
import java.io.FileOutputStream;
import java.util.Collections;
import java.util.HashSet;
import java.util.Random;

/** Phase R1 on screen: your closed gate cuts a rival's world off, they demand passage, and the Diplomacy page shows the
 *  demand card (why, what, the threat, each answer's cost) with its four answers; the list row and the alerts tray say a
 *  demand is waiting; answering from the card works. Shots demand_*. */
@RunWith(RobolectricTestRunner.class) @Config(sdk = 35, manifest = Config.NONE, qualifiers = "w411dp-h891dp-xxhdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
public class DemandScreenTest {
  static final String D = "build/test-output/shots/";
  SimView v; Bitmap b; long t = 0;
  void frames(int n) { for (int i=0;i<n;i++) v.draw(new Canvas(b)); }
  void shot(String name) throws Exception { frames(1); new java.io.File(D).mkdirs(); try (FileOutputStream f = new FileOutputStream(D+name+".png")) { b.compress(Bitmap.CompressFormat.PNG, 100, f); } }
  void ev(int a, float x, float y) { t += 16; MotionEvent e = MotionEvent.obtain(0, t, a, x, y, 0); v.onTouchEvent(e); e.recycle(); }
  SimView.Btn find(int id) { for (int i=0;i<v.uiN;i++){ SimView.Btn x=v.ui.get(i); if (x.id==id) return x;} return null; }
  void tap(int id) { frames(1); SimView.Btn x = find(id); if (x==null) throw new RuntimeException("no button "+id); float cx=x.r.centerX(), cy=x.r.centerY(); ev(0,cx,cy); ev(1,cx,cy); frames(1); }

  @Test public void aClosedGateBringsADemandToAnswer() throws Exception {
    TestDefaults.reset();
    CivView.flaresOn=false; CivView.tradersOn=false; CivView.starEventsOn=false; CivView.visitorsOn=false;
    MainActivity a = Robolectric.buildActivity(MainActivity.class).setup().get();
    v = (SimView) ((android.view.ViewGroup)a.findViewById(android.R.id.content)).getChildAt(0);
    int w = 1080, h = 2340;
    v.measure(android.view.View.MeasureSpec.makeMeasureSpec(w, 1073741824), android.view.View.MeasureSpec.makeMeasureSpec(h, 1073741824));
    v.layout(0,0,w,h);
    b = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888);
    frames(3);
    tap(SimView.U_T_NEW); tap(SimView.U_T_SINGLE);
    v.cSeed=7919*5; v.cType=0; v.cHaz=0; v.cDirty=true; tap(519); frames(5); tap(CivView.C_TUT_SKIP); v.selected=null; frames(3);
    CivView c = v.civView; Civ civ = v.civ; Galaxy g = v.galaxy; CivView.rivalsOn = false;
    Civ.Rival r = civ.rivals.get(0); r.met = true; r.mood = 0;
    // a lane chokepoint with both homes on one side and a star beyond it (as ChokeTest finds one)
    Chokes ch = Chokes.of(g);
    int gi = -1, far = -1;
    for (int i = 0; i < ch.count() && gi < 0; i++) {
      if (!ch.lane[i] || ch.mouth[i]) continue;
      int s = ch.sys[i]; if (s == civ.homeSys || s == r.homeSys) continue;
      HashSet<Integer> wall = new HashSet<>(); wall.add(s);
      int[] dy = g.hops(Collections.singletonList(civ.homeSys), 9999, wall, null), dr = g.hops(Collections.singletonList(r.homeSys), 9999, wall, null);
      if (dy[r.homeSys] < 0) continue;
      int[] y0 = g.hops(Collections.singletonList(civ.homeSys), 9999, null, null), r0 = g.hops(Collections.singletonList(r.homeSys), 9999, null, null);
      for (Galaxy.StarSys st : g.systems) { int x = st.index; if (st.merged || x == s || y0[x] < 0 || r0[x] < 0) continue;
        boolean hy = dy[x] < 0 || dy[x]-y0[x] >= Math.max(6, y0[x]/2), hr = dr[x] < 0 || dr[x]-r0[x] >= Math.max(6, r0[x]/2);
        if (hy && hr) { gi = i; far = x; break; } }
    }
    assertTrue("a gate with both homes on one side", gi >= 0);
    int gs = ch.sys[gi];
    Civ.CraftRec k = new Civ.CraftRec(); k.kind = Civ.K_STARBASE; k.sys = gs; k.orbit = true; k.name = "Gatehouse"; civ.crafts.add(k);
    Civ.RCol rw = new Civ.RCol(); rw.rival = r.id; rw.sys = far; rw.body = "Farworld"; rw.pop = 500; rw.cap = 600; civ.rcols.add(rw);
    assertEquals(null, Chokes.set(civ, g, gs, Chokes.CLOSED));
    Chokes.daily(civ, g, 1);
    assertTrue("your gate holds them back", Diplomacy.hurtBy(civ, g, r) > 0);
    // they demand passage
    r.dIn = 0; r.mood = 0;
    Demands.daily(civ, g, r, 1, new Random(3));
    assertEquals(Demands.D_PASSAGE, r.dKind);
    String text = Demands.text(civ, g, r);
    assertTrue(text, text.contains("gate at " + g.systems.get(gs).name) && text.contains("embargo"));
    boolean alert = false;
    for (Alerts.Alert al : c.alerts.list()) if (al.kind == Alerts.DEMAND && al.rival == r) alert = true;
    assertTrue("the alerts tray has it", alert);
    // the list, then their page
    c.openDiplomacy(-1); frames(4);
    shot("demand_list");
    r.mCalled = 1; // they backed down once before: the card's footer says so
    tap(CivView.C_DIP_TALK + r.id); frames(3);
    for (int i = 0; i < 4; i++) assertNotNull("answer " + Demands.ANSWERS[i], find(CivView.C_DEM_ACT + i));
    shot("demand_card");
    // haggle from the card: once, and the button greys out
    tap(CivView.C_DEM_ACT + Demands.A_HAGGLE); frames(2);
    assertTrue(r.dHaggled);
    shot("demand_haggled");
    // give in: their ships pass your gate for a year, and they remember
    tap(CivView.C_DEM_ACT + Demands.A_GIVE); frames(2);
    assertEquals(Demands.D_NONE, r.dKind);
    assertTrue("their ships pass for a year", r.soldPass >= Diplomacy.PASS_DAYS - 1e-6 && Chokes.exempt(r));
    assertEquals(1, r.mGave + r.mHaggled);
    shot("demand_answered");
  }
}
