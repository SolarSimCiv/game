package net.notaglitch.SolarSim;

import static org.junit.Assert.*;

import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.view.MotionEvent;
import java.time.Duration;
import java.util.ArrayList;
import java.util.Random;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.Robolectric;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.annotation.Config;
import org.robolectric.annotation.GraphicsMode;
import org.robolectric.shadows.ShadowSystemClock;

@RunWith(RobolectricTestRunner.class)
@Config(sdk = 35, manifest = Config.NONE, qualifiers = "w411dp-h891dp-xxhdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
public class ReconAndHoldTest {
    SimView v;
    Bitmap b;
    long touchMs = 0;

    private void frames(int n) {
        Canvas cv = new Canvas(b);
        for (int i = 0; i < n; i++) {
            ShadowSystemClock.advanceBy(Duration.ofMillis(16));
            v.draw(cv);
        }
    }

    private void ev(int action, float x, float y) {
        touchMs += 16;
        MotionEvent e = MotionEvent.obtain(0, touchMs, action, x, y, 0);
        v.onTouchEvent(e);
        e.recycle();
    }

    private SimView.Btn find(int id) {
        for (int i = 0; i < v.uiN; i++) {
            SimView.Btn btn = v.ui.get(i);
            if (btn.id == id) return btn;
        }
        return null;
    }

    private void tap(int id) {
        frames(1);
        SimView.Btn btn = find(id);
        assertNotNull("Expected UI button " + id, btn);
        float cx = btn.r.centerX(), cy = btn.r.centerY();
        ev(MotionEvent.ACTION_DOWN, cx, cy);
        ev(MotionEvent.ACTION_UP, cx, cy);
        frames(1);
    }

    private void startSinglePlayerGame() {
        TestDefaults.reset();
        CivView.flaresOn = false;
        CivView.tradersOn = false;
        CivView.starEventsOn = false;
        MainActivity a = Robolectric.buildActivity(MainActivity.class).setup().get();
        v = (SimView) ((android.view.ViewGroup) a.findViewById(android.R.id.content)).getChildAt(0);
        int w = 1080, h = 2340;
        v.measure(android.view.View.MeasureSpec.makeMeasureSpec(w, 1073741824),
                android.view.View.MeasureSpec.makeMeasureSpec(h, 1073741824));
        v.layout(0, 0, w, h);
        b = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888);
        frames(3);
        tap(SimView.U_T_NEW);
        tap(SimView.U_T_SINGLE);
        v.cSeed = 7919 * 4;
        v.cSpecies = 1;
        v.cDirty = true;
        tap(519);
        frames(5);
        tap(CivView.C_TUT_SKIP);
        v.selected = null;
        frames(4);
    }

    private static Random fixedRandom(final double... values) {
        return new Random() {
            int idx = 0;

            @Override
            public double nextDouble() {
                double v = values[Math.min(idx, values.length - 1)];
                idx++;
                return v;
            }
        };
    }

    @Test
    public void reconBalanceSnapshotAgingInterceptAndSaveCompatibility() {
        startSinglePlayerGame();
        Civ civ = v.civ;
        Galaxy g = v.galaxy;
        if (!civ.rivalsPlaced) Rivals.place(civ, g, v.civView.zoner);
        assertFalse("Galaxy should have rival bots", civ.rivals.isEmpty());
        Civ.Rival r = civ.rivals.get(0);

        // Bot visibility matrix under Fog of War
        r.gone = false;
        r.met = true;
        r.trade = true;
        r.charts = true;
        r.cohab = false;
        r.stance = War.ST_NEUTRAL;
        assertFalse("Trade pact + Shared star charts must NOT reveal territory under Fog",
                Recon.botVisibleUnderFog(r));
        r.cohab = true;
        r.charts = false;
        assertFalse("Cohabitation without Shared star charts must NOT reveal territory under Fog",
                Recon.botVisibleUnderFog(r));
        r.charts = true;
        assertTrue("Cohabitation + Shared star charts reveals bot territory under Fog",
                Recon.botVisibleUnderFog(r));
        r.cohab = false;
        r.charts = true;
        r.stance = War.ST_AID;
        assertTrue("War alliance aid + Shared star charts reveals bot territory under Fog",
                Recon.botVisibleUnderFog(r));

        // Requirements & costs
        r.war = false;
        r.stance = War.ST_NEUTRAL;
        r.charts = false;
        assertNotNull("Requires active war", Recon.botBlock(civ, r));
        r.war = true;
        civ.fleet = 0;
        civ.res[Civ.CR] = 500;
        civ.res[Civ.FUEL] = 500;
        civ.res[Civ.METAL] = 500;
        assertTrue(Recon.botBlock(civ, r).contains("warship"));

        civ.fleet = 2;
        civ.fleetAvg = 2.5;
        civ.res[Civ.CR] = 100;
        assertTrue(Recon.botBlock(civ, r).contains("120 cr"));

        // Duration scaling & clamping
        civ.tech[Civ.T_FUSION] = false;
        civ.tech[Civ.T_ANTIMATTER] = false;
        ArrayList<Integer> targetSys = new ArrayList<>(Recon.botHoldings(civ, r, g).keySet());
        double baseDays = Recon.missionDays(civ, g, targetSys);
        assertTrue("Base days clamped [20,90]", baseDays >= 20 && baseDays <= 90);
        civ.tech[Civ.T_FUSION] = true;
        double fusionDays = Recon.missionDays(civ, g, targetSys);
        assertTrue("Fusion reduces duration or hits 20d floor", fusionDays <= baseDays && fusionDays >= 20);
        civ.tech[Civ.T_ANTIMATTER] = true;
        double antiDays = Recon.missionDays(civ, g, targetSys);
        assertTrue("Antimatter reduces duration or hits 20d floor", antiDays <= fusionDays && antiDays >= 20);

        // Intercept bounds + Telescope bonus
        civ.tech[Civ.T_TELESCOPE] = false;
        double lowRisk = Recon.interceptChance(civ, 0.0);
        double highRisk = Recon.interceptChance(civ, 1e9);
        assertEquals(0.15, lowRisk, 1e-6);
        assertEquals(0.55, highRisk, 1e-5);
        assertTrue(highRisk <= Recon.MAX_INTERCEPT);
        civ.tech[Civ.T_TELESCOPE] = true;
        assertEquals(0.47, Recon.interceptChance(civ, 1e9), 1e-5);

        // Launch deduction & diplomatic penalty
        civ.res[Civ.CR] = 500;
        civ.res[Civ.FUEL] = 500;
        civ.res[Civ.METAL] = 500;
        r.mood = 0;
        r.base = 0;
        assertNull(Recon.launchBot(civ, g, r));
        assertEquals(1.0, civ.fleet, 1e-6);
        assertEquals(380.0, civ.res[Civ.CR], 1e-6);
        assertEquals(440.0, civ.res[Civ.FUEL], 1e-6);
        assertEquals(460.0, civ.res[Civ.METAL], 1e-6);
        assertEquals(-12.0, r.mood, 1e-6);
        assertEquals(-6.0, r.base, 1e-6);
        assertNotNull("Max 1 active mission per target", Recon.botBlock(civ, r));

        // Save/load compatibility, with saves from civ25 (before supply ships and demands) too
        String saved = civ.save();
        assertTrue(saved.startsWith(Civ.SAVE_TAG + "\n"));
        assertTrue(saved.contains("\nrmis\tbot:" + r.id));
        Civ older = Civ.load(Civ.direct("civ25" + saved.substring(saved.indexOf('\n'))));
        assertNotNull(older);
        assertTrue(older.save().contains("\nrmis\tbot:" + r.id));
        Civ loaded = Civ.load(saved);
        assertNotNull(loaded);
        assertEquals(1, loaded.reconMissions.size());
        assertEquals("bot:" + r.id, loaded.reconMissions.get(0).targetKey);

        // Older c8 save without recon lines loads cleanly
        String legacySave = saved.replaceAll("(?m)^r(mis|intel|cool)\\t.*\\R?", "");
        Civ legacyLoaded = Civ.load(legacySave);
        assertNotNull(legacyLoaded);
        assertTrue(legacyLoaded.reconMissions.isEmpty());

        // Complete survey cleanly (roll 0.99 >= risk)
        double eta = civ.reconMissions.get(0).eta;
        civ.day += eta + 1;
        Recon.tickBots(civ, g, eta + 1, fixedRandom(0.99));
        assertEquals("Surviving recon ship returns", 2.0, civ.fleet, 1e-6);
        assertTrue("30d cooldown applied", civ.reconCooldown.get("bot:" + r.id) > 0);
        Recon.Intel intel = Recon.activeBotIntel(civ, r);
        assertNotNull(intel);
        assertFalse(intel.outdated(civ.day));
        int initialCount = intel.holdings.size();
        assertTrue(initialCount >= 1);

        // Point-in-time snapshot stays frozen when enemy expands later
        int extraSys = (r.homeSys + 2) % g.systems.size();
        while (intel.holdings.containsKey(extraSys)) extraSys = (extraSys + 1) % g.systems.size();
        Civ.RCol extra = new Civ.RCol();
        extra.rival = r.id;
        extra.sys = extraSys;
        extra.body = "New Colony";
        civ.rcols.add(extra);
        assertFalse("Snapshot must NOT include later expansion", intel.holdings.containsKey(extraSys));
        assertEquals(initialCount, intel.holdings.size());

        // Aging at 180d, expiration at 360d
        civ.day = intel.surveyedDay + 180.0;
        assertTrue("Intel ages at 180d", Recon.activeBotIntel(civ, r).outdated(civ.day));
        civ.day = intel.surveyedDay + 360.0;
        assertNull("Intel expires at 360d", Recon.activeBotIntel(civ, r));
        Recon.tickBots(civ, g, 40.0, fixedRandom(0.99));
        assertTrue("Cooldown also cleared after 40d", !civ.reconCooldown.containsKey("bot:" + r.id));

        // Save/load intel + cooldown round-trip after damaged escape
        assertNull(Recon.launchBot(civ, g, r));
        double structAfterLaunch = civ.res[Civ.METAL];
        double eta2 = civ.reconMissions.get(0).eta;
        civ.day += eta2 + 1;
        // Intercept (0.01 < risk) -> damaged escape (0.10 < 0.55)
        Recon.tickBots(civ, g, eta2 + 1, fixedRandom(0.01, 0.10, 0.25));
        assertEquals("Extra -4 r.base penalty on intercept", -16.0, r.base, 1e-6);
        assertEquals(1, civ.reconMissions.size());
        assertEquals(Recon.STAGE_RETURNING_DAMAGED, civ.reconMissions.get(0).stage);
        assertEquals(15.0, civ.reconMissions.get(0).eta, 1e-6);

        // Finish +15d damaged return
        civ.day += 16.0;
        Recon.tickBots(civ, g, 16.0, fixedRandom(0.99));
        assertEquals("Ship returns after repair", 2.0, civ.fleet, 1e-6);
        assertEquals("40 struct repair deducted", structAfterLaunch - 40.0, civ.res[Civ.METAL], 1e-6);
        Recon.Intel partialIntel = Recon.activeBotIntel(civ, r);
        assertNotNull(partialIntel);
        assertTrue(partialIntel.partial);
        assertTrue("Partial reveal always includes homeworld", partialIntel.holdings.containsKey(r.homeSys));
        String withIntel = civ.save();
        assertTrue(withIntel.contains("\nrintel\tbot:" + r.id));
        Civ reloadedIntel = Civ.load(withIntel);
        assertNotNull(reloadedIntel.reconIntel.get("bot:" + r.id));

        // Clear cooldown and test intercepted ship destruction (0.01 < risk, 0.90 >= 0.55)
        civ.reconCooldown.clear();
        assertNull(Recon.launchBot(civ, g, r));
        double eta3 = civ.reconMissions.get(0).eta;
        civ.day += eta3 + 1;
        Recon.tickBots(civ, g, eta3 + 1, fixedRandom(0.01, 0.90));
        assertEquals("Destroyed ship is lost", 1.0, civ.fleet, 1e-6);
        assertTrue(civ.reconMissions.isEmpty());
    }

    @Test
    public void merchantHoldRepeatsAcceleratesAndStopsOnReleaseOrInsufficientInventory() {
        startSinglePlayerGame();
        Civ civ = v.civ;
        CivView c = v.civView;
        for (Civ.Colony col : civ.colonies) {
            if (col.sys == civ.homeSys) col.port = true;
        }
        civ.res[Civ.CR] = 200000.0;
        double startMetal = civ.res[Civ.METAL];

        c.openOverlay(CivView.O_MARKET);
        frames(3);

        int buy10Id = CivView.C_TRADE + Civ.METAL * 10 + 2;
        int sell10Id = CivView.C_TRADE + Civ.METAL * 10 + 0;

        // 1. Single normal click performs exactly 1 transaction (+10 Structurals)
        tap(buy10Id);
        frames(2);
        assertEquals(startMetal + 10.0, civ.res[Civ.METAL], 1.0);

        // 2. Holding Buy 10 starts after ~470ms, repeats faster over time, and stops on ACTION_UP
        SimView.Btn buyBtn = find(buy10Id);
        assertNotNull(buyBtn);
        float bx = buyBtn.r.centerX(), by = buyBtn.r.centerY();
        double beforeHold = civ.res[Civ.METAL];
        ev(MotionEvent.ACTION_DOWN, bx, by);

        // Advance ~380ms (< 470ms initial delay): no repeat purchase yet (+10 would exceed 1.0)
        Canvas cv = new Canvas(b);
        for (int ms = 0; ms < 380; ms += 16) {
            ShadowSystemClock.advanceBy(Duration.ofMillis(16));
            v.draw(cv);
        }
        assertTrue("No repeat before 470ms hold delay", civ.res[Civ.METAL] < beforeHold + 1.0);

        // First 640ms repeat window (384ms -> 1024ms, interval ~190ms down to ~154ms)
        for (int ms = 0; ms < 640; ms += 16) {
            ShadowSystemClock.advanceBy(Duration.ofMillis(16));
            v.draw(cv);
        }
        int earlyBuys = (int) Math.floor((civ.res[Civ.METAL] - beforeHold) / 10.0);
        assertTrue("Expected repeat purchases after 470ms delay, got " + earlyBuys, earlyBuys >= 2);

        // Continue holding past 4060ms so interval accelerates down to 45ms
        for (int ms = 0; ms < 3040; ms += 16) {
            ShadowSystemClock.advanceBy(Duration.ofMillis(16));
            v.draw(cv);
        }
        double lateStart = civ.res[Civ.METAL];
        for (int ms = 0; ms < 640; ms += 16) {
            ShadowSystemClock.advanceBy(Duration.ofMillis(16));
            v.draw(cv);
        }
        int lateBuys = (int) Math.floor((civ.res[Civ.METAL] - lateStart) / 10.0);
        assertTrue("Hold should accelerate toward ~45ms (" + earlyBuys + " -> " + lateBuys + ")",
                lateBuys > earlyBuys && lateBuys >= 10);

        // Releasing stops immediately (passive production < 1.0 vs a +10.0 purchase)
        ev(MotionEvent.ACTION_UP, bx, by);
        double afterRelease = civ.res[Civ.METAL];
        for (int ms = 0; ms < 400; ms += 16) {
            ShadowSystemClock.advanceBy(Duration.ofMillis(16));
            v.draw(cv);
        }
        assertTrue("Releasing must stop repeat purchases immediately",
                Math.abs(civ.res[Civ.METAL] - afterRelease) < 1.0);

        // 3. Selling stops cleanly when player has insufficient inventory
        civ.res[Civ.METAL] = 25.0;
        frames(2);
        SimView.Btn sellBtn = find(sell10Id);
        assertNotNull(sellBtn);
        float sx = sellBtn.r.centerX(), sy = sellBtn.r.centerY();
        ev(MotionEvent.ACTION_DOWN, sx, sy);
        for (int ms = 0; ms < 1400; ms += 16) {
            ShadowSystemClock.advanceBy(Duration.ofMillis(16));
            v.draw(cv);
        }
        ev(MotionEvent.ACTION_UP, sx, sy);
        assertTrue("Sell 10 stops when remaining inventory is <10 (got " + civ.res[Civ.METAL] + ")",
                civ.res[Civ.METAL] >= 4.9 && civ.res[Civ.METAL] < 10.0);
    }
}
