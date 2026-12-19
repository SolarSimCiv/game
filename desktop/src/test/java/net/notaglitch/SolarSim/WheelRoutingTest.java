package net.notaglitch.SolarSim;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.RectF;
import android.util.DisplayMetrics;
import android.view.MotionEvent;
import java.awt.Graphics2D;
import java.awt.image.BufferedImage;
import org.junit.BeforeClass;
import org.junit.Test;
import static org.junit.Assert.*;

/** The wheel scrolls whatever menu or list is on top, and the maps only zoom where nothing covers them. */
public class WheelRoutingTest {
    static final int W = 1280, H = 720;

    @BeforeClass public static void data() throws Exception {
        java.io.File d = java.nio.file.Files.createTempDirectory("solarsim-wheel-test").toFile();
        d.deleteOnExit();
        System.setProperty("solarsim.data.dir", d.getAbsolutePath());
    }

    private static SimView view() {
        DisplayMetrics m = new DisplayMetrics();
        m.widthPixels = W;
        m.heightPixels = H;
        m.density = 1.0f;
        SimView v = new SimView(new Context(m));
        v.desktopSetSize(W, H);
        v.screen = 1;
        return v;
    }

    private static void draw(SimView v) {
        Graphics2D g = new BufferedImage(W, H, BufferedImage.TYPE_INT_ARGB).createGraphics();
        try { v.desktopDraw(new Canvas(g)); } finally { g.dispose(); }
    }

    private static void wheel(SimView v, float x, float y, float d) {
        assertTrue(v.onGenericMotionEvent(MotionEvent.obtainScroll(x, y, d)));
    }
    private static void wheel(SimView v, RectF r, float d) { wheel(v, r.centerX(), r.centerY(), d); }

    private static void set(Object o, String field, Object value) throws Exception {
        java.lang.reflect.Field f = o.getClass().getDeclaredField(field);
        f.setAccessible(true);
        f.set(o, value);
    }

    private static float treeZoom(SimView v) throws Exception {
        java.lang.reflect.Field f = TechTreeMap.class.getDeclaredField("zoom");
        f.setAccessible(true);
        return f.getFloat(v.civView.techTree);
    }

    private static SimView.SlotInfo blankSlot() throws Exception {
        java.lang.reflect.Constructor<SimView.SlotInfo> k = SimView.SlotInfo.class.getDeclaredConstructor();
        k.setAccessible(true);
        return k.newInstance();
    }

    /** a new civilization with its first lesson put away */
    private static SimView game() {
        SimView v = view();
        v.cSeed = 7919 * 4;
        v.cDirty = true;
        v.onScreenUi(SimView.U_T_NEW);
        v.onScreenUi(SimView.U_T_SINGLE);
        draw(v);
        v.onScreenUi(SimView.U_C_CREATE);
        for (int i = 0; i < 3; i++) draw(v);
        assertEquals(0, v.screen);
        assertTrue(v.civActive());
        v.civView.onUi(CivView.C_TUT_SKIP);
        v.paused = true;
        draw(v);
        return v;
    }

    @Test public void fullScreenListsScroll() throws Exception {
        SimView v = view();
        v.screen = 4; // options
        draw(v);
        assertTrue("options must overflow for this test", v.listMax > 0);
        wheel(v, W / 2f, H / 2f, -1);
        assertEquals(60f, v.listScroll, 0.01f);
        wheel(v, W / 2f, H / 2f, 3);
        assertEquals("stops at the top", 0f, v.listScroll, 0.01f);
        wheel(v, W / 2f, H / 2f, -1000);
        assertEquals("stops at the end", v.listMax, v.listScroll, 0.01f);
        v.showKeys = true;
        v.listScroll = 0;
        draw(v);
        wheel(v, W / 2f, H / 2f, -1);
        assertTrue(v.listScroll > 0);
        v.showKeys = false;
        v.openGuide();
        draw(v);
        wheel(v, W / 2f, H / 2f, -2);
        assertEquals(120f, v.listScroll, 0.01f);
        v.screen = 3; // saves: nine of them
        for (int i = 0; i < 9; i++) {
            SimView.SlotInfo s = blankSlot();
            s.id = 900 + i;
            s.name = s.currentName = "Save " + i;
            s.visited = "";
            v.slots.add(s);
        }
        v.listScroll = 0;
        draw(v);
        wheel(v, W / 2f, H / 2f, -1);
        assertEquals(60f, v.listScroll, 0.01f);
    }

    @Test public void titleListsTurnPages() {
        SimView v = view();
        v.onScreenUi(SimView.U_T_NEW);
        v.onScreenUi(SimView.U_T_MULTI);
        for (int i = 0; i < 10; i++) {
            Net.Found f = new Net.Found();
            f.code = f.relayCode = "CODE" + i;
            f.name = f.hostName = "Server " + i;
            v.servers.add(f);
        }
        v.serverMenu = true;
        draw(v);
        assertNotNull(v.uiById(SimView.U_T_SRV_NEXT));
        wheel(v, W / 2f, H / 2f, 1);
        assertEquals("already at the first page", 0, v.serverPage);
        wheel(v, W / 2f, H / 2f, -1);
        assertEquals(1, v.serverPage);
        draw(v);
        for (int i = 0; i < 9; i++) wheel(v, W / 2f, H / 2f, -0.1f);
        assertEquals("part of a notch is not a page", 1, v.serverPage);
        wheel(v, W / 2f, H / 2f, -0.1f);
        assertEquals("a trackpad's small steps add up", 2, v.serverPage);
        draw(v);
        wheel(v, W / 2f, H / 2f, 1);
        assertEquals(1, v.serverPage);
    }

    @Test public void everyCivPanelScrollsAndTheSystemBehindKeepsItsZoom() {
        SimView v = game();
        CivView c = v.civView;
        double zoom = v.zoom;
        int[] pages = {CivView.O_RESEARCH, CivView.O_ECON, CivView.O_MATS, CivView.O_SUPPLY, CivView.O_COLONIES, CivView.O_MARKET,
                CivView.O_DIPLO, CivView.O_ARMS, CivView.O_GOALS, CivView.O_PLANS, CivView.O_DROP, CivView.O_ALERTS};
        int long_ = 0;
        c.researchMap = false;
        v.dp = 2f; // big text, so that a new game's short pages overflow too
        for (int o : pages) {
            c.overlay = o;
            c.scroll = 0;
            draw(v);
            if (c.overlay != o) continue; // closed itself: nothing to show in a new game
            if (c.maxScroll > 120) long_++;
            wheel(v, c.content, -1);
            assertEquals("page " + o, Math.min(120f, c.maxScroll), c.scroll, 0.01f);
            assertEquals("page " + o, zoom, v.zoom, 0);
        }
        assertTrue("only " + long_ + " pages were long enough to prove anything", long_ >= 4);
    }

    @Test public void researchMapStillZooms() throws Exception {
        SimView v = game();
        v.civView.overlay = CivView.O_RESEARCH;
        v.civView.researchMap = true;
        draw(v);
        double zoom = v.zoom;
        float tree = treeZoom(v);
        wheel(v, W / 2f, H / 2f, 1);
        assertTrue(treeZoom(v) > tree);
        assertEquals(zoom, v.zoom, 0);
    }

    @Test public void pickerTakesTheWheelOverAPageAndOverTheSystem() {
        SimView v = game();
        CivView c = v.civView;
        for (int o : new int[]{CivView.O_NONE, CivView.O_COLONIES}) {
            c.overlay = o;
            c.scroll = 0;
            c.picker.openHull();
            draw(v);
            assertTrue(c.picker.open());
            c.picker.maxScroll = 500; // whatever this window's height leaves over
            double zoom = v.zoom;
            wheel(v, c.picker.content, -1);
            assertEquals(60f, c.picker.scroll, 0.01f);
            assertEquals("the page under the picker stays", 0f, c.scroll, 0.01f);
            assertEquals(zoom, v.zoom, 0);
            c.picker.close();
        }
    }

    @Test public void galaxyHubScrollsAndTheMapBesideItZooms() {
        SimView v = game();
        v.openGalaxy();
        draw(v);
        v.gSel = null;
        CivView c = v.civView;
        c.hub.open = true;
        draw(v);
        assertTrue(c.hub.open);
        c.hub.maxScroll = 500;
        double zoom = v.gzoom;
        wheel(v, c.hub.content, -1);
        assertEquals(60f, c.hub.scroll, 0.01f);
        assertEquals(zoom, v.gzoom, 0);
        wheel(v, c.hub.rect.left / 2, H / 2f, 1);
        assertTrue("the open map still zooms", v.gzoom > zoom);
    }

    @Test public void chatHistoryScrollsBack() throws Exception {
        SimView v = game();
        Hub h = v.civView.hub;
        h.chatShown = true;
        set(h, "chatDrawnAt", android.os.SystemClock.uptimeMillis());
        h.floatingChatOpen = true;
        h.chatPanel.set(10, 400, 300, 700);
        h.chatMaxScroll = 500;
        double zoom = v.zoom;
        wheel(v, h.chatPanel, 1);
        assertEquals("up goes back to older lines", 60f, h.chatScroll, 0.01f);
        wheel(v, h.chatPanel, -2);
        assertEquals(0f, h.chatScroll, 0.01f);
        assertEquals(zoom, v.zoom, 0);
        wheel(v, 700, 300, 1);
        assertTrue("outside the chat the system zooms", v.zoom > zoom);
    }

    @Test public void powersMenuScrolls() {
        SimView v = view();
        v.screen = 0;
        v.menuOpen = true;
        v.menuMaxScroll = 200;
        double zoom = v.zoom;
        wheel(v, W / 2f, H / 2f, -1);
        assertEquals(60f, v.menuScroll, 0.01f);
        wheel(v, W / 2f, H / 2f, -9);
        assertEquals(200f, v.menuScroll, 0.01f);
        assertEquals(zoom, v.zoom, 0);
    }

    @Test public void popupsThatCannotScrollHoldTheMapStill() {
        SimView v = game();
        double zoom = v.zoom;
        v.civView.detail = new String[]{"Title", "Text"};
        wheel(v, W / 2f, H / 2f, 2);
        v.civView.detail = null;
        v.openGamePauseMenu();
        wheel(v, W / 2f, H / 2f, 2);
        assertEquals(zoom, v.zoom, 0);
        v.closeGamePauseMenu();
        wheel(v, W / 2f, H / 2f, 2);
        assertTrue(v.zoom > zoom);
    }

    @Test public void playerListInThePauseMenuTurnsPages() throws Exception {
        SimView v = game();
        java.lang.reflect.Constructor<Net> made = Net.class.getDeclaredConstructor(boolean.class, String.class, String.class);
        made.setAccessible(true);
        Net net = made.newInstance(false, "ABCDEF", "Tester");
        StringBuilder names = new StringBuilder("40");
        for (int i = 1; i <= 30; i++) names.append('\n').append(i).append("\tPlayer ").append(i);
        net.receiveRoster(names.toString());
        v.coop = new Coop(v, net);
        v.coop.started = true;
        v.openGamePauseMenu();
        v.gamePausePlayers = true;
        double zoom = v.zoom;
        wheel(v, W / 2f, H / 2f, -1);
        wheel(v, W / 2f, H / 2f, -1);
        assertEquals(2, v.gamePauseRosterPage);
        wheel(v, W / 2f, H / 2f, 1);
        assertEquals(1, v.gamePauseRosterPage);
        assertEquals(zoom, v.zoom, 0);
    }

    @Test public void messagesTurnPages() {
        SimView v = view();
        v.screen = 0;
        StringBuilder chats = new StringBuilder("{\"conversations\":[");
        for (int i = 0; i < 30; i++) chats.append(i > 0 ? "," : "").append("{\"id\":\"c").append(i).append("\",\"title\":\"Chat\"}");
        v.nativeMessageSnapshot = new org.json.JSONObject(chats + "],\"players\":[]}");
        v.nativeMessagesOpen = true;
        Graphics2D g = new BufferedImage(W, H, BufferedImage.TYPE_INT_ARGB).createGraphics();
        v.drawNativeMessages(new Canvas(g));
        g.dispose();
        wheel(v, W / 2f, H / 2f, -1);
        assertEquals(1, v.nativeMessagesPage);
    }
}
