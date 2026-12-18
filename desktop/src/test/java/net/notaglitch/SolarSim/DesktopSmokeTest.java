package net.notaglitch.SolarSim;

import android.content.Context;
import android.content.FileSharedPreferences;
import android.content.SharedPreferences;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.LinearGradient;
import android.graphics.Matrix;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.RadialGradient;
import android.graphics.Shader;
import android.graphics.SweepGradient;
import android.media.OggDecoder;
import android.util.DisplayMetrics;
import android.view.MotionEvent;

import org.junit.BeforeClass;
import org.junit.Test;

import java.awt.Graphics2D;
import java.awt.image.BufferedImage;
import java.io.File;
import java.io.InputStream;
import java.nio.file.Files;
import java.util.concurrent.atomic.AtomicInteger;

import static org.junit.Assert.*;

public class DesktopSmokeTest {
    private static File tempDataDir;

    @BeforeClass
    public static void setupDataDir() throws Exception {
        tempDataDir = Files.createTempDirectory("solarsim-desktop-test").toFile();
        tempDataDir.deleteOnExit();
        System.setProperty("solarsim.data.dir", tempDataDir.getAbsolutePath());
    }

    @Test
    public void graphicsAndShadersRenderCleanly() {
        float[] hsv = new float[3];
        int c0 = Color.argb(200, 120, 180, 240);
        Color.colorToHSV(c0, hsv);
        int c1 = Color.HSVToColor(200, hsv);
        assertTrue(Math.abs(Color.alpha(c1) - 200) <= 1);
        assertTrue(Math.abs(Color.red(c1) - 120) <= 2);
        assertTrue(Math.abs(Color.green(c1) - 180) <= 2);
        assertTrue(Math.abs(Color.blue(c1) - 240) <= 2);

        BufferedImage img = new BufferedImage(256, 256, BufferedImage.TYPE_INT_ARGB);
        Graphics2D g = img.createGraphics();
        Canvas canvas = new Canvas(g);

        Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
        p.setShader(new LinearGradient(0, 0, 100, 100, new int[]{0xFFFF0000, 0xFF00FF00, 0xFF0000FF}, new float[]{0f, 1f, 1f}, Shader.TileMode.CLAMP));
        canvas.drawRect(0, 0, 100, 100, p);

        p.setShader(new RadialGradient(128, 128, 60, new int[]{0xFFFFFFFF, 0x800080FF, 0}, new float[]{0f, 0.5f, 1f}, Shader.TileMode.CLAMP));
        canvas.drawCircle(128, 128, 60, p);

        SweepGradient sg = new SweepGradient(180, 180, new int[]{0xFFFFC857, 0xFF66C8FF, 0xFFFFC857}, new float[]{0f, 0.5f, 1f});
        Matrix m = new Matrix();
        m.setRotate(45f, 180, 180);
        sg.setLocalMatrix(m);
        p.setShader(sg);
        canvas.drawCircle(180, 180, 40, p);
        p.setShader(null);

        Path a = new Path();
        a.addCircle(60, 180, 30, Path.Direction.CW);
        Path b = new Path();
        b.addCircle(75, 180, 20, Path.Direction.CW);
        assertTrue(a.op(b, Path.Op.DIFFERENCE));
        p.setColor(0xFFFFFFFF);
        canvas.drawPath(a, p);
        g.dispose();

        assertNotEquals(0, img.getRGB(128, 128));
        assertNotEquals(0, img.getRGB(40, 180));
    }

    @Test
    public void sharedPreferencesRoundTripsMultilineSave() {
        String payload = "v1\t12.5\t0\t0\t1.0\tTest\t2\t1.0\n"
                + "Planet A\t10.0\t-5.0\t0.1\t0.2\t1.0\t-1\t0\t3\t0\t0\t42\tFe=0.5\n"
                + "unicode\t·\t—\t🚀";
        SharedPreferences prefs = FileSharedPreferences.open("roundtrip_test");
        assertTrue(prefs.edit()
                .putString("slot.1", payload)
                .putInt("opt.vol.music", 75)
                .putBoolean("win.fullscreen", true)
                .putFloat("ui.scale", 1.15f)
                .commit());

        SharedPreferences reloaded = new Context().getSharedPreferences("roundtrip_test", 0);
        assertEquals(payload, reloaded.getString("slot.1", null));
        assertEquals(75, reloaded.getInt("opt.vol.music", -1));
        assertTrue(reloaded.getBoolean("win.fullscreen", false));
        assertEquals(1.15f, reloaded.getFloat("ui.scale", 0f), 1e-4f);
    }

    @Test
    public void allTwentyOggAssetsDecodeValidPcm() throws Exception {
        String[] oggs = {
                "sfx_build.ogg", "sfx_burn.ogg", "sfx_done.ogg", "sfx_drop.ogg",
                "sfx_jump.ogg", "sfx_launch.ogg", "sfx_news.ogg", "sfx_orbit.ogg",
                "alert_intro.ogg", "alert_loop.ogg", "alert_outro.ogg",
                "bh_intro.ogg", "bh_loop.ogg", "bh_outro.ogg",
                "def_intro.ogg", "def_loop.ogg", "def_outro.ogg",
                "gal_intro.ogg", "gal_loop.ogg", "gal_outro.ogg"
        };
        assertEquals(20, oggs.length);
        ClassLoader cl = DesktopSmokeTest.class.getClassLoader();
        for (String name : oggs) {
            try (InputStream probeIn = cl.getResourceAsStream("assets/" + name)) {
                assertNotNull("Missing asset: " + name, probeIn);
                byte[] raw = OggDecoder.readAllBytes(probeIn);
                OggDecoder.HeaderInfo info = OggDecoder.probeHeader(raw);
                assertTrue("Bad sample rate for " + name, info.sampleRate >= 22050);
                assertTrue("Bad channels for " + name, info.channels >= 1 && info.channels <= 2);
                assertTrue("Bad duration for " + name, info.durationMs > 50);
            }
            AtomicInteger decodedBytes = new AtomicInteger();
            try (InputStream decIn = cl.getResourceAsStream("assets/" + name)) {
                OggDecoder.streamDecode(decIn, (pcm, len) -> decodedBytes.addAndGet(len) < 16384);
            }
            assertTrue("Decoded 0 PCM bytes for " + name, decodedBytes.get() > 0);
        }
    }

    @Test
    public void headlessSimViewRendersAndSaves() throws Exception {
        TitleGalaxy.reroll();
        SimView v = makeDesktopSimView();
        BufferedImage img = new BufferedImage(1280, 720, BufferedImage.TYPE_INT_ARGB);
        drawFrames(v, img, 3);
        tap(v, SimView.U_T_NEW);
        tap(v, SimView.U_T_SINGLE);
        tap(v, SimView.U_C_CREATE);
        drawFrames(v, img, 10);
        assertNotNull(v.civ);
        assertNotNull(v.galaxy);
        assertFalse(v.bodies.isEmpty());
        // Emit a screenshot from a disposable test galaxy for UI review.
        v.openGamePauseMenu();
        drawFrames(v,img,2);
        File singlePreview=new File("build/test-output/screens/singleplayer-pause.png");
        singlePreview.getParentFile().mkdirs();
        javax.imageio.ImageIO.write(img,"png",singlePreview);
        assertTrue(v.gamePauseMenu);
        v.closeGamePauseMenu();
        v.saveGame();
        assertTrue("Saved slot missing after saveGame()", v.prefs().contains("slot." + v.currentSlot));
        v.toTitle();
        drawFrames(v, img, 2);
    }

    @Test
    public void desktopToDesktopCoopSyncOverRelay() throws Exception {
        Thread rt = new Thread(() -> {
            try {
                Class.forName("SolarSimRelay").getMethod("main", String[].class)
                        .invoke(null, (Object) new String[]{"47711", "--no-browser", "--no-upnp"});
            } catch (Exception e) {
                e.printStackTrace();
            }
        });
        rt.setDaemon(true);
        rt.start();
        Thread.sleep(400);

        TitleGalaxy.reroll();
        CivView.flaresOn = false;
        CivView.starEventsOn = false;
        CivView.tradersOn = false;

        SimView host = makeDesktopSimView();
        SimView joiner = makeDesktopSimView();
        host.prefs().edit().putString("relay", "127.0.0.1:47711").commit();
        joiner.prefs().edit().putString("relay", "127.0.0.1:47711").commit();

        BufferedImage imgA = new BufferedImage(1280, 720, BufferedImage.TYPE_INT_ARGB);
        BufferedImage imgB = new BufferedImage(1280, 720, BufferedImage.TYPE_INT_ARGB);
        try {
            drawFrames(host, imgA, 2);
            drawFrames(joiner, imgB, 2);
            // c7.1 main menu has a direct Multiplayer button; entering
            // Singleplayer first hides it.
            tap(host, SimView.U_T_MULTI);
            tap(host, SimView.U_T_HOST);
            tap(host, SimView.U_T_HOST_NEW);
            host.cSeed = 7919 * 11;
            host.cDirty = true;
            tap(host, SimView.U_C_CREATE);
            drawFrames(host, imgA, 5);
            tap(host, CivView.C_TUT_SKIP);
            drawFrames(host, imgA, 2);

            long deadline = System.currentTimeMillis() + 10_000;
            while (host.coop.net.relayCode == null && System.currentTimeMillis() < deadline) {
                drawFrames(host, imgA, 1);
                Thread.sleep(20);
            }
            assertNotNull("Host did not receive relay code", host.coop.net.relayCode);

            joiner.loadRelay();
            joiner.joinRelay(host.coop.net.relayCode);
            deadline = System.currentTimeMillis() + 15_000;
            while ((joiner.coop == null || !joiner.coop.started) && System.currentTimeMillis() < deadline) {
                drawFrames(host, imgA, 1);
                drawFrames(joiner, imgB, 1);
                Thread.sleep(20);
            }
            assertTrue("Desktop joiner failed to join host via relay", joiner.coop != null && joiner.coop.started);
            for (int i = 0; i < 30; i++) {
                drawFrames(host, imgA, 1);
                drawFrames(joiner, imgB, 1);
                Thread.sleep(20);
            }
            assertEquals(host.galaxy.systems.size(), joiner.galaxy.systems.size());
            assertEquals(host.civ.homeBody, joiner.civ.homeBody);
            assertEquals(host.bodies.size(), joiner.bodies.size());

            // c7.1 Menu is an in-game pause overlay; only Disconnect leaves multiplayer.
            host.uiHidden = false;
            joiner.uiHidden = false;
            drawFrames(host, imgA, 2);
            drawFrames(joiner, imgB, 2);
            tap(host, SimView.U_MENU_GAME);
            assertEquals(0, host.screen);
            assertTrue(host.gamePauseMenu);
            drawFrames(host,imgA,2);
            File multiPreview=new File("build/test-output/screens/multiplayer-pause.png");
            multiPreview.getParentFile().mkdirs();
            javax.imageio.ImageIO.write(imgA,"png",multiPreview);
            assertFalse("Multiplayer cannot be paused by one player's menu",host.paused);
            assertNotNull("Host Menu should keep co-op room alive", host.coop);
            assertEquals(2, host.coop.net.players());
            tapPause(host,0); // Back to Game
            assertEquals(0, host.screen);
            assertFalse(host.gamePauseMenu);
            assertEquals(2, host.coop.net.players());

            tap(joiner, SimView.U_MENU_GAME);
            assertTrue(joiner.gamePauseMenu);
            assertNotNull("Joiner Menu should stay connected", joiner.coop);
            tapPause(joiner,0); // Back to Game
            assertEquals(0,joiner.screen);
            assertFalse(joiner.gamePauseMenu);
            assertEquals(2, host.coop.net.players());
            tap(joiner, SimView.U_MENU_GAME);
            assertTrue(joiner.gamePauseMenu);
            tapPause(joiner,5); // Disconnect and return to title (after Friends & Messages and Options)
            assertEquals(1,joiner.screen);
            for (int i = 0; i < 30; i++) {
                drawFrames(host, imgA, 1);
                drawFrames(joiner, imgB, 1);
                Thread.sleep(20);
            }
            assertNull(joiner.coop);
            assertEquals(1, host.coop.net.players());        } finally {
            joiner.toTitle();
            host.toTitle();
            Net.stop();
        }
    }

    private static SimView makeDesktopSimView() {
        DisplayMetrics dm = new DisplayMetrics();
        dm.widthPixels = 1280;
        dm.heightPixels = 720;
        dm.density = 1.0f;
        SimView v = new SimView(new Context(dm));
        v.desktopSetSize(1280, 720);
        return v;
    }

    private static void drawFrames(SimView v, BufferedImage img, int count) {
        Graphics2D g = img.createGraphics();
        Canvas c = new Canvas(g);
        try {
            for (int i = 0; i < count; i++) {
                v.desktopDraw(c);
            }
        } finally {
            g.dispose();
        }
    }

    private static void tapPause(SimView v, int action) {
        android.graphics.RectF hit=v.gamePauseActionBounds(action);
        float x=hit.centerX(),y=hit.centerY();
        v.onTouchEvent(MotionEvent.obtainPointer(MotionEvent.ACTION_DOWN,x,y));
        v.onTouchEvent(MotionEvent.obtainPointer(MotionEvent.ACTION_UP,x,y));
    }

    private static void tap(SimView v, int id) {
        BufferedImage img = new BufferedImage(1280, 720, BufferedImage.TYPE_INT_ARGB);
        drawFrames(v, img, 1);
        SimView.Btn target = null;
        for (int i = 0; i < v.uiN; i++) {
            SimView.Btn b = v.ui.get(i);
            if (b.id == id) {
                target = b;
                break;
            }
        }
        assertNotNull("Button not found: " + id, target);
        float x = target.r.centerX(), y = target.r.centerY();
        v.onTouchEvent(MotionEvent.obtainPointer(MotionEvent.ACTION_DOWN, x, y));
        v.onTouchEvent(MotionEvent.obtainPointer(MotionEvent.ACTION_UP, x, y));
        drawFrames(v, img, 1);
    }
}
