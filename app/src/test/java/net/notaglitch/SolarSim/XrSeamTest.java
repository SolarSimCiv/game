package net.notaglitch.SolarSim;
import android.graphics.Bitmap; import android.graphics.Canvas; import android.view.MotionEvent;
import org.junit.Test; import org.junit.runner.RunWith;
import org.robolectric.Robolectric; import org.robolectric.RobolectricTestRunner;
import org.robolectric.annotation.Config; import org.robolectric.annotation.GraphicsMode;
import static org.junit.Assert.*;

/** the seams the XR builds use: ticking with no drawing, world-point input, sphere textures and platform hooks */
@RunWith(RobolectricTestRunner.class) @Config(sdk = 35, manifest = Config.NONE, qualifiers = "w411dp-h891dp-xxhdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
public class XrSeamTest {
  SimView v; Bitmap b; long t = 0;
  void frames(int n) { for (int i=0;i<n;i++) { org.robolectric.shadows.ShadowSystemClock.advanceBy(java.time.Duration.ofMillis(16)); v.draw(new Canvas(b)); } }
  /** an XR frame: game state only, nothing drawn */
  void ticks(int n) { for (int i=0;i<n;i++) { org.robolectric.shadows.ShadowSystemClock.advanceBy(java.time.Duration.ofMillis(16)); v.tickSimulation(); v.civView.updateShuttles(); } }
  void ev(int a, float x, float y) { t += 16; MotionEvent e = MotionEvent.obtain(0, t, a, x, y, 0); v.onTouchEvent(e); e.recycle(); }
  SimView.Btn find(int id) { for (int i=0;i<v.uiN;i++){ SimView.Btn x=v.ui.get(i); if (x.id==id) return x;} return null; }
  void tap(int id) { frames(1); SimView.Btn x = find(id); if (x==null) throw new RuntimeException("no button "+id); float cx=x.r.centerX(), cy=x.r.centerY(); ev(0,cx,cy); ev(1,cx,cy); frames(1); }

  static final class Recorder implements PlatformServices {
    final java.util.ArrayList<String> calls = new java.util.ArrayList<>();
    public void unlockAchievement(String k) { calls.add("unlock " + k); }
    public void incrementAchievement(String k, int d) { calls.add("inc " + k + " " + d); }
    public void submitScore(String k, long s) { calls.add("score " + k + " " + s); }
    public void updateCoopPresence(String relay, String room, int p, int max, boolean open) { calls.add("coop " + p + "/" + max); }
    public void clearCoopPresence() { calls.add("coop clear"); }
  }

  @Test public void seams() throws Exception {
    CivView.flaresOn=false; CivView.tradersOn=false; CivView.starEventsOn=false;
    MainActivity a = Robolectric.buildActivity(MainActivity.class).setup().get();
    v = (SimView) ((android.view.ViewGroup)a.findViewById(android.R.id.content)).getChildAt(0);
    int w = 1080, h = 2340;
    v.measure(android.view.View.MeasureSpec.makeMeasureSpec(w, 1073741824), android.view.View.MeasureSpec.makeMeasureSpec(h, 1073741824));
    v.layout(0,0,w,h);
    b = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888);
    // the standalone flavor ships no platform services
    assertSame(PlatformServices.NONE, v.platformHooks.services());
    frames(3);
    assertEquals(SimView.FRAME_SCREEN, v.frameKind);
    tap(SimView.U_T_NEW); tap(SimView.U_T_SINGLE);
    v.cSeed=7919*4; v.cDirty=true; tap(519); frames(5); tap(CivView.C_TUT_SKIP); v.selected=null; frames(1);
    CivView c=v.civView; Civ civ=v.civ;
    assertNotNull(civ);
    assertEquals(SimView.FRAME_SYSTEM, v.frameKind);

    // ---- a station with shuttles, moved by ticks alone ----
    for (int tt: new int[]{Civ.T_AGE1, Civ.T_AGE2, Civ.T_STATION}) civ.tech[tt]=true;
    for (int i=0;i<Civ.NRES;i++) civ.res[i]+=20000;
    Body home=c.find(civ.homeBody);
    Galaxy.StarSys hs=v.currentSystem; String moon=null;
    for (Galaxy.Planet pl: hs.planets) if (pl.name.equals(civ.homeBody) && !pl.moons.isEmpty()) moon=pl.moons.get(0).name;
    assertNotNull("home has a moon", moon);
    Civ.Colony mc=new Civ.Colony(); mc.sys=hs.index; mc.body=moon; mc.ptype=4; mc.moon=true; mc.mine=1; civ.colonies.add(mc);
    Body mb=c.find(moon);
    double ang=Math.atan2(mb.y-home.y, mb.x-home.x)+Math.PI*0.85, r=home.r*1.6, vc=SimView.circularSpeed(home.m, r);
    Civ.CraftRec stn=c.launchWith(home, new double[]{home.x+Math.cos(ang)*r, home.y+Math.sin(ang)*r, home.vx-Math.sin(ang)*vc, home.vy+Math.cos(ang)*vc, 1}, Civ.K_STATION);
    for (int i=0;i<10;i++){ v.step(0.002); c.frame(); }
    v.selected=null; v.follow=false; v.camX=(home.x+mb.x)/2; v.camY=(home.y+mb.y)/2;
    v.zoom=0.75*1080/Math.hypot(mb.x-home.x, mb.y-home.y);
    assertTrue("station in orbit", stn.orbit);
    c.ships.clear();
    ticks(60);
    assertFalse("shuttles exist with no drawing", c.ships.isEmpty());
    java.util.HashMap<Long,double[]> at=new java.util.HashMap<>();
    for (java.util.Map.Entry<Long,CivView.Ship> e: c.ships.entrySet()) at.put(e.getKey(), new double[]{e.getValue().x, e.getValue().y});
    ticks(200);
    boolean moved=false;
    for (java.util.Map.Entry<Long,CivView.Ship> e: c.ships.entrySet()) { double[] p=at.get(e.getKey()); if (p!=null && Math.hypot(e.getValue().x-p[0], e.getValue().y-p[1])>1e-6) moved=true; }
    assertTrue("shuttles move with ticks alone", moved);

    // ---- world-point input: tapping the moon's world position selects it, and the HUD never takes it ----
    v.selected=null;
    frames(1);
    assertTrue(v.selectWorldPoint(mb.x, mb.y));
    frames(1);
    assertSame("world tap selects the moon", mb, v.selected);
    v.menuOpen=true;
    assertFalse("no world input under the menu", v.updateAimWorldPoint(mb.x, mb.y, MotionEvent.ACTION_DOWN));
    v.menuOpen=false;

    // ---- sphere textures ----
    int tw=128, th=64; int[] alb=new int[tw*th], emi=new int[tw*th], cld=new int[tw*th];
    v.renderer.bakeSphereTextures(home, alb, cld, emi, tw, th);
    java.util.HashSet<Integer> cols=new java.util.HashSet<>(); for (int px: alb) cols.add(px);
    assertTrue("home world has a varied surface: "+cols.size(), cols.size()>8);
    for (int px: alb) assertEquals("albedo is opaque", 0xFF, px>>>24);
    Body star=null; for (Body x: v.bodies) if (x.star && !x.blackHole) { star=x; break; }
    if (star!=null) { v.renderer.bakeSphereTextures(star, alb, emi, tw, th); assertEquals(star.color|0xFF000000, emi[tw*th/2]); }

    // ---- platform hooks: goals, records and the guidebook reach the platform once ----
    Recorder rec=new Recorder();
    v.platformHooks.setServices(rec);
    v.platformHooks.tick();
    rec.calls.clear();
    int g=-1; for (int i=0;i<civ.goals.length;i++) if (!civ.goals[i] && i!=9) { g=i; break; }
    assertTrue("a goal not reached yet", g>=0);
    civ.goals[g]=true;
    v.platformHooks.setServices(rec); // resets the once-a-second timer
    v.platformHooks.tick();
    assertTrue(rec.calls.toString(), rec.calls.contains("unlock goal_"+g));
    rec.calls.clear();
    v.platformHooks.setServices(rec);
    v.platformHooks.tick();
    assertFalse("a goal is reported once: "+rec.calls, rec.calls.contains("unlock goal_"+g));
    v.platformHooks.setServices(PlatformServices.NONE);
  }
}
