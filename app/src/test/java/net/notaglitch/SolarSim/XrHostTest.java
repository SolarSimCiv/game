package net.notaglitch.SolarSim;
import android.graphics.Bitmap; import android.graphics.Canvas; import android.view.MotionEvent;
import java.nio.ByteBuffer;
import org.junit.Test; import org.junit.runner.RunWith;
import org.robolectric.Robolectric; import org.robolectric.RobolectricTestRunner;
import org.robolectric.annotation.Config; import org.robolectric.annotation.GraphicsMode;
import static org.junit.Assert.*;

/** the XR host's Java side, with no headset or native library: the world snapshot, the HUD panel and XR input */
@RunWith(RobolectricTestRunner.class) @Config(sdk = 35, manifest = Config.NONE, qualifiers = "w411dp-h891dp-xxhdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
public class XrHostTest {
  SimView v; Bitmap b; long t = 0;
  void frames(int n) { for (int i=0;i<n;i++) { org.robolectric.shadows.ShadowSystemClock.advanceBy(java.time.Duration.ofMillis(16)); v.draw(new Canvas(b)); } }
  void ticks(int n) { for (int i=0;i<n;i++) { org.robolectric.shadows.ShadowSystemClock.advanceBy(java.time.Duration.ofMillis(16)); v.tickSimulation(); } }
  void ev(int a, float x, float y) { t += 16; MotionEvent e = MotionEvent.obtain(0, t, a, x, y, 0); v.onTouchEvent(e); e.recycle(); }
  SimView.Btn find(int id) { for (int i=0;i<v.uiN;i++){ SimView.Btn x=v.ui.get(i); if (x.id==id) return x;} return null; }
  void tap(int id) { frames(1); SimView.Btn x = find(id); if (x==null) throw new RuntimeException("no button "+id); float cx=x.r.centerX(), cy=x.r.centerY(); ev(0,cx,cy); ev(1,cx,cy); frames(1); }

  /** an InputEvent as the native side packs it */
  static void event(ByteBuffer bb, int i, int type, int hand, int action, int panel, double x, double y) {
    int o = i * XrNative.EVENT_BYTES;
    bb.putInt(o, type).putInt(o + 4, hand).putInt(o + 8, action).putInt(o + 12, panel).putDouble(o + 16, x).putDouble(o + 24, y);
  }

  static final class Host implements XrInputBridge.Host {
    int menu, ar; final java.util.ArrayList<Integer> sessions = new java.util.ArrayList<>();
    public void onMenuButton() { menu++; }
    public void onToggleAr() { ar++; }
    public void onSession(int e) { sessions.add(e); }
  }

  @Test public void host() throws Exception {
    CivView.flaresOn=false; CivView.tradersOn=false; CivView.starEventsOn=false;
    MainActivity a = Robolectric.buildActivity(MainActivity.class).setup().get();
    // the XR host's SimView: the HUD's density, laid out at the panel's size
    v = new SimView(XrHudSurface.hudContext(a, 1.5f));
    v.setHost(a);
    assertEquals(1.5f, v.dp, 1e-3);
    XrHudSurface hud = new XrHudSurface(v, 1600, 1000);
    assertEquals(1600, v.getWidth()); assertEquals(1000, v.getHeight());
    b = Bitmap.createBitmap(1600, 1000, Bitmap.Config.ARGB_8888);
    frames(3);
    tap(SimView.U_T_NEW); tap(SimView.U_T_SINGLE);
    v.cSeed=7919*4; v.cDirty=true; tap(519); frames(5); tap(CivView.C_TUT_SKIP); v.selected=null; frames(1);
    Civ civ = v.civ; assertNotNull(civ);
    ticks(30);
    assertEquals(SimView.FRAME_SYSTEM, v.frameKind);

    // ---- the world snapshot ----
    XrWorldPacker packer = new XrWorldPacker(false);
    int len = packer.pack(v);
    ByteBuffer s = packer.buffer();
    assertEquals(XrNative.SNAPSHOT_MAGIC, s.getInt(0));
    assertEquals(XrNative.SNAPSHOT_VERSION, s.getInt(4));
    assertEquals(SimView.FRAME_SYSTEM, s.getInt(8));
    int bodies = s.getInt(12), paths = s.getInt(16), points = s.getInt(20);
    int alive = 0; Body heaviest = null;
    for (Body x : v.bodies) if (x.alive) { alive++; if ((x.star || x.blackHole) && (heaviest == null || x.m > heaviest.m)) heaviest = x; }
    int ships = 0; for (CivView.Ship sh : v.civView.ships.values()) if (sh.flying) ships++;
    assertEquals("every live body and flying shuttle", alive + ships, bodies);
    assertEquals(packer.id(heaviest), s.getInt(28));
    assertEquals(v.camX, s.getDouble(32), 1e-9);
    assertEquals(v.camY, s.getDouble(40), 1e-9);
    assertEquals("the table is as wide as the flat view", v.getWidth() / v.zoom, s.getDouble(48), 1e-6);
    // the length adds up: header, bodies, paths with their points
    assertEquals(XrNative.HEADER_BYTES + bodies * XrNative.BODY_BYTES + paths * XrNative.PATH_BYTES + points * 8, len);
    // the home world: a textured globe, marked as a colony, queued for a surface bake
    Body home = v.civView.find(civ.homeBody);
    boolean found = false;
    for (int i = 0; i < bodies; i++) {
      int o = XrNative.HEADER_BYTES + i * XrNative.BODY_BYTES;
      if (s.getInt(o) != packer.id(home)) continue;
      found = true;
      assertEquals(home.moon ? XrNative.BODY_MOON : XrNative.BODY_PLANET, s.getInt(o + 4));
      assertTrue("home is a colony", (s.getInt(o + 12) & XrNative.BODY_COLONY) != 0);
      assertEquals(home.x, s.getDouble(o + 16), 1e-9);
      assertEquals(home.y, s.getDouble(o + 24), 1e-9);
      assertEquals("radius as drawn", v.screenRadius(home) / v.zoom, s.getFloat(o + 32), 1e-3);
    }
    assertTrue("home world packed", found);
    assertTrue("globes wait for their surfaces", packer.pendingBakes() > 0);
    // ids stay put from tick to tick
    int homeId = packer.id(home);
    ticks(5); packer.pack(v);
    assertEquals(homeId, packer.id(home));

    // ---- the HUD panel over the table: see-through but for the UI ----
    hud.render(v.frameKind);
    try (java.io.FileOutputStream o = new java.io.FileOutputStream("build/test-output/xr-hud.png")) { hud.bitmap().compress(Bitmap.CompressFormat.PNG, 100, o); }
    assertFalse("the middle of the panel shows the table", hud.solidAt(0.5f, 0.5f));
    SimView.Btn menu = find(SimView.U_MENU_GAME);
    assertNotNull("the menu button is on the HUD", menu);
    float mu = menu.r.centerX() / 1600f, mv = menu.r.centerY() / 1000f;
    assertTrue("buttons are solid", hud.solidAt(mu, mv));

    // ---- XR input ----
    Host host = new Host();
    XrInputBridge in = new XrInputBridge(v, hud, host);
    ByteBuffer ev = XrNative.allocate(8 * XrNative.EVENT_BYTES);
    // a ray press on the see-through middle of the panel does nothing
    event(ev, 0, XrNative.EVENT_HUD_POINTER, 1, XrNative.ACTION_DOWN, XrHudSurface.PANEL_MAIN, 0.5, 0.5);
    event(ev, 1, XrNative.EVENT_HUD_POINTER, 1, XrNative.ACTION_UP, XrHudSurface.PANEL_MAIN, 0.5, 0.5);
    in.apply(ev, 2);
    assertEquals(0, v.screen);
    // a press that slides off the panel is cancelled, not clicked
    event(ev, 0, XrNative.EVENT_HUD_POINTER, 1, XrNative.ACTION_DOWN, XrHudSurface.PANEL_MAIN, mu, mv);
    event(ev, 1, XrNative.EVENT_HUD_POINTER, 1, XrNative.ACTION_UP, XrHudSurface.PANEL_MAIN, -1, -1);
    in.apply(ev, 2);
    frames(1);
    assertEquals("released off the panel: no click", 0, v.screen);
    // a world-ray click on the home world selects it
    v.selected = null; v.follow = false; frames(1);
    event(ev, 0, XrNative.EVENT_WORLD_POINTER, 1, XrNative.ACTION_DOWN, -1, home.x, home.y);
    event(ev, 1, XrNative.EVENT_WORLD_POINTER, 1, XrNative.ACTION_UP, -1, home.x, home.y);
    in.apply(ev, 2);
    frames(1);
    assertSame("world ray selects", home, v.selected);
    // buttons and session events reach the host
    event(ev, 0, XrNative.EVENT_BUTTON, 0, XrNative.BUTTON_MENU, -1, 0, 0);
    event(ev, 1, XrNative.EVENT_BUTTON, 1, XrNative.BUTTON_TOGGLE_AR, -1, 0, 0);
    event(ev, 2, XrNative.EVENT_SESSION, 0, XrNative.SESSION_FOCUSED, -1, 0, 0);
    in.apply(ev, 3);
    assertEquals(1, host.menu); assertEquals(1, host.ar);
    assertEquals(java.util.Arrays.asList(XrNative.SESSION_FOCUSED), host.sessions);

    // ---- the galaxy map: its stars on the table, the map itself on the panel ----
    v.selected = null;
    v.openGalaxy();
    frames(2); ticks(2);
    assertEquals(SimView.FRAME_GALAXY, v.frameKind);
    packer.pack(v);
    assertEquals(SimView.FRAME_GALAXY, packer.buffer().getInt(8));
    assertEquals(v.galaxy.systems.size(), packer.buffer().getInt(12));
    hud.render(v.frameKind);
    assertTrue("the galaxy map fills the panel", hud.solidAt(0.5f, 0.5f));

    // the game's Menu button, pressed with a ray, opens the title menu
    assertTrue(v.onBack()); frames(2); ticks(1);
    assertEquals(SimView.FRAME_SYSTEM, v.frameKind);
    hud.render(v.frameKind); frames(1);
    menu = find(SimView.U_MENU_GAME);
    mu = menu.r.centerX() / 1600f; mv = menu.r.centerY() / 1000f;
    event(ev, 0, XrNative.EVENT_HUD_POINTER, 1, XrNative.ACTION_DOWN, XrHudSurface.PANEL_MAIN, mu, mv);
    event(ev, 1, XrNative.EVENT_HUD_POINTER, 1, XrNative.ACTION_UP, XrHudSurface.PANEL_MAIN, mu, mv);
    in.apply(ev, 2);
    frames(1);
    assertNotEquals("ray on the Menu button opens the title menu", 0, v.screen);
  }
}
