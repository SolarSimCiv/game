package net.notaglitch.SolarSim;

import static org.junit.Assert.*;

import android.content.Context;
import android.graphics.Canvas;
import android.os.SystemClock;
import android.util.DisplayMetrics;
import android.view.MotionEvent;
import java.awt.Graphics2D;
import java.awt.image.BufferedImage;
import java.io.File;
import java.nio.file.Files;
import java.util.Random;
import org.junit.AfterClass;
import org.junit.BeforeClass;
import org.junit.Test;

public class DesktopReconAndHoldTest {
    private static File tempDataDir;
    private static String priorDataDir;

    @BeforeClass
    public static void setupDataDir() throws Exception {
        priorDataDir = System.getProperty("solarsim.data.dir");
        tempDataDir = Files.createTempDirectory("solarsim-desktop-recon-test").toFile();
        tempDataDir.deleteOnExit();
        System.setProperty("solarsim.data.dir", tempDataDir.getAbsolutePath());
    }

    @AfterClass
    public static void restoreDataDir() {
        if (priorDataDir == null) System.clearProperty("solarsim.data.dir");
        else System.setProperty("solarsim.data.dir", priorDataDir);
    }

    private static SimView startDesktopGame() {
        DisplayMetrics dm = new DisplayMetrics();
        dm.widthPixels = 1280;
        dm.heightPixels = 720;
        dm.density = 1.0f;
        SimView v = new SimView(new Context(dm));
        v.desktopSetSize(1280, 720);
        BufferedImage img = new BufferedImage(1280, 720, BufferedImage.TYPE_INT_ARGB);
        drawFrames(v, img, 3);
        tap(v, SimView.U_T_NEW);
        tap(v, SimView.U_T_SINGLE);
        tap(v, SimView.U_C_CREATE);
        drawFrames(v, img, 5);
        tap(v, CivView.C_TUT_SKIP);
        drawFrames(v, img, 3);
        return v;
    }

    private static void drawFrames(SimView v, BufferedImage img, int count) {
        Graphics2D g = img.createGraphics();
        Canvas c = new Canvas(g);
        try {
            for (int i = 0; i < count; i++) {
                if (SystemClock.testClockMs >= 0L) SystemClock.testClockMs += 16L;
                v.desktopDraw(c);
            }
        } finally {
            g.dispose();
        }
    }

    private static SimView.Btn find(SimView v, int id) {
        for (int i = 0; i < v.uiN; i++) {
            SimView.Btn b = v.ui.get(i);
            if (b.id == id) return b;
        }
        return null;
    }

    private static void tap(SimView v, int id) {
        BufferedImage img = new BufferedImage(1280, 720, BufferedImage.TYPE_INT_ARGB);
        drawFrames(v, img, 1);
        SimView.Btn target = find(v, id);
        assertNotNull("Button not found: " + id, target);
        float x = target.r.centerX(), y = target.r.centerY();
        v.onTouchEvent(MotionEvent.obtainPointer(MotionEvent.ACTION_DOWN, x, y));
        v.onTouchEvent(MotionEvent.obtainPointer(MotionEvent.ACTION_UP, x, y));
        drawFrames(v, img, 1);
    }

    @Test
    public void desktopReconRulesAndMouseHoldMerchantAcceleration() {
        SystemClock.testClockMs = 1000L;
        try {
            SimView v = startDesktopGame();
            Civ civ = v.civ;
            Galaxy g = v.galaxy;
            if (!civ.rivalsPlaced) Rivals.place(civ, g, v.civView.zoner);
            assertFalse(civ.rivals.isEmpty());
            Civ.Rival r = civ.rivals.get(0);

            // Fog visibility rule parity: Trade+Charts is insufficient; Cohab+Charts reveals
            r.gone = false;
            r.met = true;
            r.trade = true;
            r.charts = true;
            r.cohab = false;
            r.stance = War.ST_NEUTRAL;
            assertFalse(Recon.botVisibleUnderFog(r));
            r.cohab = true;
            assertTrue(Recon.botVisibleUnderFog(r));

            // Launch + save/load + snapshot completion
            r.cohab = false;
            r.charts = false;
            r.war = true;
            civ.fleet = 2;
            civ.res[Civ.CR] = 500;
            civ.res[Civ.FUEL] = 500;
            civ.res[Civ.METAL] = 500;
            assertNull(Recon.launchBot(civ, g, r));
            String saved = civ.save();
            assertTrue(saved.startsWith(Civ.SAVE_TAG + "\n"));
            Civ older = Civ.load(Civ.direct("civ25" + saved.substring(saved.indexOf('\n')))); // from before supply ships and demands
            assertNotNull(older);
            assertEquals(1, older.reconMissions.size());
            Civ loaded = Civ.load(saved);
            assertNotNull(loaded);
            assertEquals(1, loaded.reconMissions.size());

            double eta = civ.reconMissions.get(0).eta;
            civ.day += eta + 1;
            Recon.tickBots(civ, g, eta + 1, new Random() {
                @Override public double nextDouble() { return 0.99; }
            });
            Recon.Intel intel = Recon.activeBotIntel(civ, r);
            assertNotNull(intel);
            assertFalse(intel.outdated(civ.day));
            civ.day = intel.surveyedDay + 185;
            assertTrue(Recon.activeBotIntel(civ, r).outdated(civ.day));
            civ.day = intel.surveyedDay + 365;
            assertNull(Recon.activeBotIntel(civ, r));

            // Windows mouse-hold merchant acceleration on Market Buy 10 (paused removes passive mine drift)
            v.paused = true;
            for (Civ.Colony col : civ.colonies) {
                if (col.sys == civ.homeSys) col.port = true;
            }
            civ.res[Civ.CR] = 200000.0;
            double startMetal = civ.res[Civ.METAL];
            v.civView.openOverlay(CivView.O_MARKET);
            BufferedImage img = new BufferedImage(1280, 720, BufferedImage.TYPE_INT_ARGB);
            drawFrames(v, img, 3);

            int buy10Id = CivView.C_TRADE + Civ.METAL * 10 + 2;
            int sell10Id = CivView.C_TRADE + Civ.METAL * 10 + 0;
            tap(v, buy10Id);
            assertEquals(startMetal + 10.0, civ.res[Civ.METAL], 1e-6);

            SimView.Btn buyBtn = find(v, buy10Id);
            assertNotNull(buyBtn);
            float bx = buyBtn.r.centerX(), by = buyBtn.r.centerY();
            double beforeHold = civ.res[Civ.METAL];
            v.onTouchEvent(MotionEvent.obtainPointer(MotionEvent.ACTION_DOWN, bx, by));
            drawFrames(v, img, 24); // ~384ms (<470ms)
            assertEquals("No repeat before 470ms delay", beforeHold, civ.res[Civ.METAL], 1e-6);

            drawFrames(v, img, 40); // +640ms
            int earlyBuys = (int) Math.round((civ.res[Civ.METAL] - beforeHold) / 10.0);
            assertTrue("Expected repeats after 470ms", earlyBuys >= 2);

            drawFrames(v, img, 190); // +3040ms -> past 4060ms
            double lateStart = civ.res[Civ.METAL];
            drawFrames(v, img, 40); // +640ms at ~45ms interval
            int lateBuys = (int) Math.round((civ.res[Civ.METAL] - lateStart) / 10.0);
            assertTrue("Hold should accelerate on desktop (" + earlyBuys + " -> " + lateBuys + ")",
                    lateBuys > earlyBuys && lateBuys >= 10);

            v.onTouchEvent(MotionEvent.obtainPointer(MotionEvent.ACTION_UP, bx, by));
            double afterRelease = civ.res[Civ.METAL];
            drawFrames(v, img, 25);
            assertEquals("Release must stop repeats immediately", afterRelease, civ.res[Civ.METAL], 1e-6);

            // Selling stops when inventory falls below 10
            civ.res[Civ.METAL] = 25.0;
            drawFrames(v, img, 2);
            SimView.Btn sellBtn = find(v, sell10Id);
            assertNotNull(sellBtn);
            float sx = sellBtn.r.centerX(), sy = sellBtn.r.centerY();
            v.onTouchEvent(MotionEvent.obtainPointer(MotionEvent.ACTION_DOWN, sx, sy));
            drawFrames(v, img, 85);
            v.onTouchEvent(MotionEvent.obtainPointer(MotionEvent.ACTION_UP, sx, sy));
            assertEquals(5.0, civ.res[Civ.METAL], 1e-6);
        } finally {
            SystemClock.testClockMs = -1L;
        }
    }
}
