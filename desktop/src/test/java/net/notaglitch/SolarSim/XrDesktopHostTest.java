package net.notaglitch.SolarSim;

import android.content.Context;
import android.graphics.Canvas;
import android.util.DisplayMetrics;
import android.view.MotionEvent;

import org.junit.BeforeClass;
import org.junit.Test;

import java.awt.Graphics2D;
import java.awt.image.BufferedImage;
import java.io.File;
import java.nio.ByteBuffer;
import java.nio.file.Files;
import javax.imageio.ImageIO;

import static org.junit.Assert.*;

/** the Windows PCVR host's Java side, with no headset: snapshot, the desktop HUD panel and its pixels, XR input */
public class XrDesktopHostTest {
    @BeforeClass
    public static void setupDataDir() throws Exception {
        File d = Files.createTempDirectory("solarsim-xr-test").toFile();
        d.deleteOnExit();
        System.setProperty("solarsim.data.dir", d.getAbsolutePath());
    }

    private SimView v;
    private final BufferedImage frame = new BufferedImage(1600, 1000, BufferedImage.TYPE_INT_ARGB);

    private void frames(int n) throws InterruptedException {
        Graphics2D g = frame.createGraphics();
        Canvas c = new Canvas(g);
        for (int i = 0; i < n; i++) {
            Thread.sleep(2);
            v.desktopDraw(c);
        }
        g.dispose();
    }

    private void ticks(int n) throws InterruptedException {
        for (int i = 0; i < n; i++) {
            Thread.sleep(2);
            v.tickSimulation();
        }
    }

    private SimView.Btn find(int id) {
        for (int i = 0; i < v.uiN; i++) if (v.ui.get(i).id == id) return v.ui.get(i);
        return null;
    }

    private void tap(int id) throws InterruptedException {
        frames(1);
        SimView.Btn b = find(id);
        assertNotNull("button " + id, b);
        v.onTouchEvent(MotionEvent.obtainPointer(MotionEvent.ACTION_DOWN, b.r.centerX(), b.r.centerY()));
        v.onTouchEvent(MotionEvent.obtainPointer(MotionEvent.ACTION_UP, b.r.centerX(), b.r.centerY()));
        frames(1);
    }

    private static void event(ByteBuffer bb, int i, int type, int hand, int action, int panel, double x, double y) {
        int o = i * XrNative.EVENT_BYTES;
        bb.putInt(o, type).putInt(o + 4, hand).putInt(o + 8, action).putInt(o + 12, panel).putDouble(o + 16, x).putDouble(o + 24, y);
    }

    private static final class Host implements XrInputBridge.Host {
        int menu, ar;
        public void onMenuButton() { menu++; }
        public void onToggleAr() { ar++; }
        public void onSession(int e) { }
    }

    @Test
    public void pcvrHost() throws Exception {
        CivView.flaresOn = false;
        CivView.tradersOn = false;
        CivView.starEventsOn = false;
        TitleGalaxy.reroll();
        DisplayMetrics dm = new DisplayMetrics();
        dm.density = 1.5f;
        dm.widthPixels = 1600;
        dm.heightPixels = 1000;
        v = new SimView(new Context(dm));
        assertEquals(1.5f, v.dp, 1e-3);
        XrHudSurface hud = new XrHudSurface(v, 1600, 1000);
        assertEquals(1600, v.getWidth());
        assertEquals(1000, v.getHeight());
        frames(3);
        tap(SimView.U_T_NEW);
        tap(SimView.U_T_SINGLE);
        tap(SimView.U_C_CREATE);
        frames(5);
        if (find(CivView.C_TUT_SKIP) != null) tap(CivView.C_TUT_SKIP);
        v.selected = null;
        Civ civ = v.civ;
        assertNotNull(civ);
        ticks(30);
        assertEquals(SimView.FRAME_SYSTEM, v.frameKind);

        // the snapshot: a live body for each body, with the table as wide as the flat view
        XrWorldPacker packer = new XrWorldPacker(false);
        int len = packer.pack(v);
        ByteBuffer s = packer.buffer();
        assertEquals(XrNative.SNAPSHOT_MAGIC, s.getInt(0));
        int bodies = s.getInt(12), paths = s.getInt(16), points = s.getInt(20);
        assertTrue(bodies > 0);
        assertEquals(XrNative.HEADER_BYTES + bodies * XrNative.BODY_BYTES + paths * XrNative.PATH_BYTES + points * 8, len);
        assertEquals(v.getWidth() / v.zoom, s.getDouble(48), 1e-6);
        assertTrue("globes wait for their surfaces", packer.pendingBakes() > 0);

        // the HUD over the table: see-through but for the UI
        hud.render(v.frameKind);
        new File("build/test-output").mkdirs();
        ImageIO.write(hud.image(), "png", new File("build/test-output/xr-desktop-hud.png"));
        assertFalse("the middle of the panel shows the table", hud.solidAt(0.5f, 0.5f));
        SimView.Btn menu = find(SimView.U_MENU_GAME);
        assertNotNull(menu);
        float mu = menu.r.centerX() / 1600f, mv = menu.r.centerY() / 1000f;
        assertTrue("buttons are solid", hud.solidAt(mu, mv));

        // the upload's byte order: R, G, B, A, premultiplied, rows top first (no native call: handle 0 is a no-op)
        hud.image().setRGB(0, 0, 0xFF336699);
        try {
            hud.upload(0);
        } catch (UnsatisfiedLinkError expected) {
            // the library isn't loaded in tests; the bytes are filled before the call
        }
        ByteBuffer px = hud.pixels();
        assertEquals(0x33, px.get(0) & 0xFF);
        assertEquals(0x66, px.get(1) & 0xFF);
        assertEquals(0x99, px.get(2) & 0xFF);
        assertEquals(0xFF, px.get(3) & 0xFF);

        // XR input: a ray on the see-through middle does nothing; a world ray selects the home world
        Host host = new Host();
        XrInputBridge in = new XrInputBridge(v, hud, host);
        ByteBuffer ev = XrNative.allocate(8 * XrNative.EVENT_BYTES);
        event(ev, 0, XrNative.EVENT_HUD_POINTER, 1, XrNative.ACTION_DOWN, XrHudSurface.PANEL_MAIN, 0.5, 0.5);
        event(ev, 1, XrNative.EVENT_HUD_POINTER, 1, XrNative.ACTION_UP, XrHudSurface.PANEL_MAIN, 0.5, 0.5);
        in.apply(ev, 2);
        assertEquals(0, v.screen);
        Body home = v.civView.find(civ.homeBody);
        v.selected = null;
        v.follow = false;
        frames(1);
        event(ev, 0, XrNative.EVENT_WORLD_POINTER, 1, XrNative.ACTION_DOWN, -1, home.x, home.y);
        event(ev, 1, XrNative.EVENT_WORLD_POINTER, 1, XrNative.ACTION_UP, -1, home.x, home.y);
        in.apply(ev, 2);
        frames(1);
        assertSame("world ray selects", home, v.selected);
        event(ev, 0, XrNative.EVENT_BUTTON, 0, XrNative.BUTTON_MENU, -1, 0, 0);
        event(ev, 1, XrNative.EVENT_BUTTON, 1, XrNative.BUTTON_TOGGLE_AR, -1, 0, 0);
        in.apply(ev, 2);
        assertEquals(1, host.menu);
        assertEquals(1, host.ar);

        // the HUD's Menu button, pressed with a ray, opens the title menu
        v.selected = null;
        ticks(1);
        hud.render(v.frameKind);
        frames(1);
        menu = find(SimView.U_MENU_GAME);
        mu = menu.r.centerX() / 1600f;
        mv = menu.r.centerY() / 1000f;
        event(ev, 0, XrNative.EVENT_HUD_POINTER, 1, XrNative.ACTION_DOWN, XrHudSurface.PANEL_MAIN, mu, mv);
        event(ev, 1, XrNative.EVENT_HUD_POINTER, 1, XrNative.ACTION_UP, XrHudSurface.PANEL_MAIN, mu, mv);
        in.apply(ev, 2);
        frames(1);
        assertNotEquals("ray on the Menu button opens the title menu", 0, v.screen);
    }

    @Test
    public void nativeFolderDefaultsToTheProperty() {
        String old = System.getProperty("solarsim.xr.dir");
        try {
            System.setProperty("solarsim.xr.dir", "C:/somewhere/natives");
            assertEquals(new File("C:/somewhere/natives"), XrDesktopMain.nativeDir());
        } finally {
            if (old == null) System.clearProperty("solarsim.xr.dir");
            else System.setProperty("solarsim.xr.dir", old);
        }
    }
}
