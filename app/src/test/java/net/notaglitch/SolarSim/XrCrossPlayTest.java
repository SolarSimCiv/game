package net.notaglitch.SolarSim;

import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.view.MotionEvent;

import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.Robolectric;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.annotation.Config;
import org.robolectric.annotation.GraphicsMode;
import org.robolectric.shadows.ShadowLooper;

import java.nio.ByteBuffer;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

import static org.junit.Assert.*;

/**
 * Cross-play: a flat phone host and an XR joiner in one co-op game over a real SolarSimRelay. The joiner runs as the
 * headset builds do: a SimView with no window, driven by tickSimulation() + XrWorldPacker + the HUD panel, with no 2D
 * world drawing, and clicks that come in as world points (updateAimWorldPoint). No headset, native library, Play
 * Services or Horizon runtime is needed: the platform is a recorder.
 */
@RunWith(RobolectricTestRunner.class)
@Config(sdk = 35, manifest = Config.NONE, qualifiers = "w411dp-h891dp-xxhdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
public class XrCrossPlayTest {
    // clear of the other relay tests: a relay also takes port + 1 for its web panel (CoopSyncTest: 47701 and 47702)
    private static final int PORT = 47712;

    private SimView host, xr;
    private Bitmap hostFrame;
    private XrHudSurface hud;
    private final XrWorldPacker packer = new XrWorldPacker(false);
    private long t;
    private int worldDraws;

    /** a PlatformServices that writes down what the game tells it */
    static final class Recorder implements PlatformServices {
        final List<String> calls = new ArrayList<>();
        String room;
        int players;

        public synchronized void unlockAchievement(String key) { calls.add("unlock " + key); }
        public synchronized void incrementAchievement(String key, int d) { calls.add("inc " + key + " " + d); }
        public synchronized void submitScore(String board, long v) { calls.add("score " + board + " " + v); }
        public synchronized void updateCoopPresence(String relay, String r, int p, int max, boolean open) {
            calls.add("presence " + relay + " " + r + " " + p + "/" + max + (open ? " open" : ""));
            room = r;
            players = p;
        }
        public synchronized void clearCoopPresence() { calls.add("clear"); room = null; players = 0; }
        synchronized boolean has(String prefix) {
            for (String c : calls) if (c.startsWith(prefix)) return true;
            return false;
        }
    }

    private final Recorder hostPlatform = new Recorder(), xrPlatform = new Recorder();

    // ---- the two players' loops ----

    /** one frame each: the host draws like a phone; the XR joiner ticks and packs, and redraws its HUD every other frame */
    private void frames(int n) {
        for (int i = 0; i < n; i++) {
            ShadowLooper.idleMainLooper();
            host.draw(new Canvas(hostFrame));
            int kind = XrWorldPacker.tick(xr);
            packer.pack(xr);
            if ((t++ & 1) == 0) hud.render(kind);
        }
    }

    private void pump(long ms) throws Exception {
        long end = System.currentTimeMillis() + ms;
        int n = 0;
        while (System.currentTimeMillis() < end || n < 3) {
            frames(1);
            n++;
            Thread.sleep(15);
        }
    }

    private SimView.Btn find(SimView v, int id) {
        for (int i = 0; i < v.uiN; i++) if (v.ui.get(i).id == id) return v.ui.get(i);
        return null;
    }

    private void tapHost(int id) {
        frames(1);
        SimView.Btn b = find(host, id);
        if (b == null) throw new AssertionError("no button " + id + " on the host");
        touch(host, MotionEvent.ACTION_DOWN, b.r.centerX(), b.r.centerY());
        touch(host, MotionEvent.ACTION_UP, b.r.centerX(), b.r.centerY());
        frames(1);
    }

    private static void touch(SimView v, int action, float x, float y) {
        MotionEvent e = MotionEvent.obtain(0, android.os.SystemClock.uptimeMillis(), action, x, y, 0);
        v.onTouchEvent(e);
        e.recycle();
    }

    private static Body natural(SimView v, String name) {
        for (Body b : v.bodies) if (b.alive && b.craft == 0 && name.equals(b.name)) return b;
        return null;
    }

    private static Civ.CraftRec craft(SimView v, String name) {
        if (v.civ == null) return null;
        for (Civ.CraftRec k : v.civ.crafts) if (name.equals(k.name)) return k;
        return null;
    }

    /** a circular orbit round `home`, on the side clearest of other bodies */
    private static double[] orbit(SimView v, Body home) {
        double r = Math.max(home.r * 3.0, home.r + 0.5), sp = Math.sqrt(home.m / r);
        double best = 0, clear = -1;
        for (int k = 0; k < 8; k++) {
            double a = k * Math.PI / 4, sx = home.x + r * Math.cos(a), sy = home.y + r * Math.sin(a), d = Double.MAX_VALUE;
            for (Body w : v.bodies) if (w.craft == 0 && w.alive && w != home) d = Math.min(d, Math.hypot(sx - w.x, sy - w.y) - w.r);
            if (d > clear) { clear = d; best = a; }
        }
        double c = Math.cos(best), s = Math.sin(best);
        return new double[]{home.x + r * c, home.y + r * s, home.vx - s * sp, home.vy + c * sp, 1.0};
    }

    /** is the body with this packer id in the joiner's last snapshot, and of this kind? */
    private boolean inSnapshot(int id, int kind) {
        ByteBuffer s = packer.buffer();
        int n = s.getInt(12);
        for (int i = 0; i < n; i++) {
            int o = XrNative.HEADER_BYTES + i * XrNative.BODY_BYTES;
            if (s.getInt(o) == id) return s.getInt(o + 4) == kind;
        }
        return false;
    }

    private static void log(String s) {
        System.out.println("XR CROSS-PLAY: " + s);
    }

    @Test
    public void flatHostAndXrJoiner() throws Exception {
        CivView.flaresOn = false;
        CivView.tradersOn = false;
        CivView.starEventsOn = false;
        assertEquals("both builds speak the same co-op protocol", 31, Net.PROTO);

        // the flat host: a phone, from MainActivity like the 2D game
        MainActivity ha = Robolectric.buildActivity(MainActivity.class).setup().get();
        host = (SimView) ((android.view.ViewGroup) ha.findViewById(android.R.id.content)).getChildAt(0);
        host.measure(android.view.View.MeasureSpec.makeMeasureSpec(1080, 1073741824),
                android.view.View.MeasureSpec.makeMeasureSpec(2340, 1073741824));
        host.layout(0, 0, 1080, 2340);
        hostFrame = Bitmap.createBitmap(1080, 2340, Bitmap.Config.ARGB_8888);
        host.platformHooks.setServices(hostPlatform);

        // the XR joiner, as XrActivity makes it: no window, the HUD's density and size
        MainActivity xa = Robolectric.buildActivity(MainActivity.class).setup().get();
        xr = new SimView(XrHudSurface.hudContext(xa, 1.5f)) {
            @Override
            void renderWorld2D(Canvas c) {
                if (frameKind == FRAME_SYSTEM) worldDraws++; // full-screen views are flat on the panel by design
                super.renderWorld2D(c);
            }
        };
        xr.setHost(xa);
        android.os.Handler main = new android.os.Handler(android.os.Looper.getMainLooper());
        xr.poster = main::post; // as XrActivity does
        xr.setRunning(true);
        xr.platformHooks.setServices(xrPlatform);
        hud = new XrHudSurface(xr, 1600, 1000);
        frames(3);

        // ---- a real relay on loopback ----
        Thread relay = new Thread(() -> {
            try {
                Class.forName("SolarSimRelay").getMethod("main", String[].class)
                        .invoke(null, (Object) new String[]{String.valueOf(PORT), "--no-browser", "--no-upnp"});
            } catch (Exception e) {
                e.printStackTrace();
            }
        }, "relay");
        relay.setDaemon(true);
        relay.start();
        Thread.sleep(500);
        host.prefs().edit().putString("relay", "127.0.0.1:" + PORT).commit();
        xr.prefs().edit().putString("relay", "127.0.0.1:" + PORT).commit();

        // ---- the host opens a co-op galaxy ----
        tapHost(SimView.U_T_NEW);
        tapHost(SimView.U_T_MULTI);
        tapHost(SimView.U_T_HOST);
        tapHost(SimView.U_T_HOST_NEW);
        host.cName = "CrossPlay";
        host.cType = 0;
        host.cStars = 60;
        host.cHab = 50;
        host.cLanes = 1;
        host.cHaz = 0;
        host.cSeed = 7919 * 11;
        host.cDirty = true;
        tapHost(SimView.U_C_CREATE);
        frames(5);
        if (find(host, CivView.C_TUT_SKIP) != null) tapHost(CivView.C_TUT_SKIP);
        host.selected = null;
        long t0 = System.currentTimeMillis();
        while (host.coop.net.relayCode == null && System.currentTimeMillis() - t0 < 10000) pump(100);
        String code = host.coop.net.relayCode;
        assertNotNull("the host got a relay room", code);
        host.speedIdx = 6;
        for (int i = 0; i < 300; i++) host.advance();
        host.paused = true; // hold still so the late join can be compared exactly

        // ---- 1. the XR player joins ----
        xr.loadRelay();
        xr.joinRelay(code);
        t0 = System.currentTimeMillis();
        while ((xr.coop == null || !xr.coop.started) && System.currentTimeMillis() - t0 < 20000) pump(100);
        assertTrue("the XR joiner joined over the relay", xr.coop != null && xr.coop.started);
        pump(800);
        assertEquals(2, host.coop.net.players());
        log("joined room " + code);

        // ---- 2. orbits match on both sides ----
        Map<String, Body> xrBodies = new HashMap<>();
        for (Body b : xr.bodies) if (b.alive && b.craft == 0) xrBodies.put(b.name + "|" + b.seed, b);
        int hostNatural = 0;
        double gap = 0;
        for (Body a : host.bodies) {
            if (!a.alive || a.craft != 0) continue;
            hostNatural++;
            Body b = xrBodies.get(a.name + "|" + a.seed);
            assertNotNull("the XR joiner has " + a.name, b);
            gap = Math.max(gap, Math.hypot(a.x - b.x, a.y - b.y));
        }
        assertEquals("same bodies", hostNatural, xrBodies.size());
        assertTrue("late-join orbits match: gap " + gap, gap < 0.05);
        log(String.format("orbits: %d bodies, max gap %.5f", hostNatural, gap));
        host.paused = false;
        host.speedIdx = 3;
        pump(1500);

        // the XR snapshot carries every live body, the home world as a colony with a surface waiting to be baked
        assertEquals(SimView.FRAME_SYSTEM, xr.frameKind);
        ByteBuffer s = packer.buffer();
        int alive = 0, flying = 0;
        for (Body b : xr.bodies) if (b.alive) alive++;
        for (CivView.Ship sh : xr.civView.ships.values()) if (sh.flying) flying++;
        assertEquals("the snapshot has every live body and flying shuttle", alive + flying, s.getInt(12));
        Body xrHome = natural(xr, xr.civ.homeBody);
        assertNotNull(xrHome);
        assertTrue("the shared home world is packed", inSnapshot(packer.id(xrHome), xrHome.moon ? XrNative.BODY_MOON : XrNative.BODY_PLANET));
        assertTrue("globes queue their surfaces", packer.pendingBakes() > 0);
        int[] albedo = new int[256 * 128], emissive = new int[256 * 128];
        xr.renderer.bakeSphereTextures(xrHome, albedo, emissive, 256, 128);
        int lit = 0;
        for (int p : albedo) if ((p & 0xFFFFFF) != 0) lit++;
        assertTrue("the home world's surface bakes", lit > albedo.length / 2);

        // ---- 3. the host launches a station: it reaches the XR table ----
        host.civ.res[Civ.METAL] += 500;
        host.civ.res[Civ.FUEL] += 500;
        xr.civ.res[Civ.METAL] += 500;
        xr.civ.res[Civ.FUEL] += 500;
        pump(600);
        Body hostHome = natural(host, host.civ.homeBody);
        Civ.CraftRec hostStation = host.civView.launchWith(hostHome, orbit(host, hostHome), Civ.K_STATION);
        assertNotNull("the host launched a station", hostStation);
        pump(900);
        Civ.CraftRec onXr = craft(xr, hostStation.name);
        assertTrue("the host's station reached the XR joiner", onXr != null && onXr.body instanceof Body && ((Body) onXr.body).alive);
        frames(1);
        assertTrue("the station is on the XR table", inSnapshot(packer.id((Body) onXr.body), XrNative.BODY_CRAFT));
        log("host station " + hostStation.name + " is on the XR table");

        // ---- 4. shuttles match, and the flying ones are on the table ----
        int shuttles = 0;
        double shGap = 0;
        for (Map.Entry<Long, CivView.Ship> e : host.civView.ships.entrySet()) {
            CivView.Ship x = xr.civView.ships.get(e.getKey());
            assertNotNull("the XR joiner has shuttle " + e.getKey(), x);
            shGap = Math.max(shGap, Math.hypot(e.getValue().x - x.x, e.getValue().y - x.y));
            if (x.flying) {
                assertTrue("flying shuttle " + e.getKey() + " is on the table",
                        inSnapshot((1 << 29) | (int) (e.getKey() & 0x0FFFFFFF), XrNative.BODY_SHUTTLE));
            }
            shuttles++;
        }
        assertTrue("shuttles stay together: gap " + shGap, shGap < 0.5);
        log(String.format("shuttles: %d, max gap %.4f", shuttles, shGap));

        // ---- 5. the XR player launches a station and aims a burn with world points ----
        Civ.CraftRec mine = xr.civView.launchWith(xrHome, orbit(xr, xrHome), Civ.K_STATION);
        assertNotNull("the XR joiner launched a station", mine);
        pump(1500);
        Civ.CraftRec mineOnHost = craft(host, mine.name);
        assertTrue("the XR player's station reached the host", mineOnHost != null && mineOnHost.body instanceof Body && ((Body) mineOnHost.body).alive);
        mine = craft(xr, mine.name);
        Body st = (Body) mine.body;
        xr.selected = st;
        xr.follow = true;
        frames(2);
        xr.civView.onUi(CivView.C_BURN);
        assertEquals("Burn is armed", CivView.M_BURN, xr.civView.mode);
        frames(1);
        double dv0 = mine.dv;
        // a controller ray: press on the station, drag out, release (all as world points)
        double reach = 120.0 / xr.zoom;
        assertTrue(xr.updateAimWorldPoint(st.x, st.y, MotionEvent.ACTION_DOWN));
        frames(1);
        assertTrue(xr.updateAimWorldPoint(st.x + reach, st.y + reach, MotionEvent.ACTION_MOVE));
        frames(2);
        ByteBuffer aimSnap = packer.buffer();
        boolean aiming = (aimSnap.getInt(24) & XrNative.SNAP_AIMING) != 0;
        assertTrue("the snapshot says a burn is being aimed", aiming);
        assertTrue(xr.updateAimWorldPoint(st.x + reach, st.y + reach, MotionEvent.ACTION_UP));
        frames(2);
        mine = craft(xr, mine.name);
        assertTrue("the world-point burn spent delta-v: " + dv0 + " -> " + mine.dv, mine.dv < dv0 - 1e-6);
        pump(900);
        mineOnHost = craft(host, mine.name);
        assertNotNull(mineOnHost);
        assertEquals("the burn reached the host", mine.dv, mineOnHost.dv, 0.02);
        log(String.format("XR burn synced: dv %.2f", mine.dv));

        // ---- 6. the platform heard about the room on both sides, and nothing threw ----
        pump(1200);
        assertTrue("host: co-op achievement", hostPlatform.has("unlock " + PlatformServices.K_COOP));
        assertTrue("XR: co-op achievement", xrPlatform.has("unlock " + PlatformServices.K_COOP));
        assertEquals("host presence names the room", code, hostPlatform.room);
        assertEquals("XR presence names the room", code, xrPlatform.room);
        assertEquals(2, hostPlatform.players);
        assertEquals(2, xrPlatform.players);
        log("host platform: " + hostPlatform.calls);
        log("XR platform: " + xrPlatform.calls);

        // the XR joiner never drew the 2D world: the table is the world
        assertEquals("no 2D drawing of the star system on the XR side", 0, worldDraws);

        // ---- 7. the XR player leaves cleanly ----
        xr.leaveCoop();
        pump(1200);
        assertNull(xr.coop);
        assertEquals(1, host.coop.net.players());
        assertTrue("XR presence cleared", xrPlatform.has("clear"));
        log("ALL XR CROSS-PLAY CHECKS PASSED");
        xr.toTitle();
        host.toTitle();
        pump(300);
    }
}
