package net.notaglitch.SolarSim;

import android.content.Context;
import android.graphics.Canvas;
import android.util.DisplayMetrics;
import android.view.MotionEvent;

import net.notaglitch.SolarSim.mods.IconShapes;

import org.junit.Assert;
import org.junit.Test;

import java.awt.Graphics2D;
import java.awt.image.BufferedImage;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.HashSet;
import java.util.List;
import java.util.Properties;
import java.util.Set;

public class AchievementsSystemTest {
    private static Path assetsFile() {
        Path p = Paths.get("../app/src/main/assets/achievement_icons.txt");
        if (Files.exists(p)) return p;
        return Paths.get("app/src/main/assets/achievement_icons.txt");
    }

    @Test
    public void catalogCountsAndExactSevenSecrets() {
        List<AchievementCatalog.Entry> all = AchievementCatalog.all();
        Assert.assertEquals(120, all.size());
        Assert.assertEquals(70, AchievementCatalog.byPackAndMode(AchievementCatalog.Pack.BASE, null).size());
        Assert.assertEquals(25, AchievementCatalog.byPackAndMode(AchievementCatalog.Pack.BASE, AchievementCatalog.Mode.SP).size());
        Assert.assertEquals(20, AchievementCatalog.byPackAndMode(AchievementCatalog.Pack.BASE, AchievementCatalog.Mode.COOP).size());
        Assert.assertEquals(25, AchievementCatalog.byPackAndMode(AchievementCatalog.Pack.BASE, AchievementCatalog.Mode.VS).size());
        Assert.assertEquals(25, AchievementCatalog.byPackAndMode(AchievementCatalog.Pack.GROUNDWORK, null).size());
        Assert.assertEquals(24, AchievementCatalog.byPackAndMode(AchievementCatalog.Pack.ANTIMATTER, null).size());
        Assert.assertEquals(1, AchievementCatalog.byPackAndMode(AchievementCatalog.Pack.PLATINUM, null).size());

        Set<String> secrets = new HashSet<>();
        int conditional = 0;
        for (AchievementCatalog.Entry e : all) {
            if (e.secret) secrets.add(e.id);
            if (e.conditional) conditional++;
        }
        Assert.assertEquals(Set.of(
                "solarsim:sp.pacifist",
                "solarsim:coop.founders_ascend",
                "solarsim:vs.recapture",
                "solarsim:vs.peaceful_ascension",
                "groundwork:sp.ascension",
                "groundwork:coop.ascension",
                "official.antimatter_frontier:sp.null_signal"
        ), secrets);
        Assert.assertEquals(6, conditional);
    }

    @Test
    public void all121SquareIconsParseAndRenderNonEmpty() throws IOException {
        byte[] bytes = Files.readAllBytes(assetsFile());
        AchievementIcons icons = new AchievementIcons();
        Assert.assertTrue(icons.load(bytes));
        Assert.assertEquals(121, icons.count());
        Assert.assertTrue(icons.hasIcon(AchievementCatalog.SECRET_ICON_KEY));

        for (AchievementCatalog.Entry e : AchievementCatalog.all()) {
            Assert.assertTrue("Missing icon for " + e.id, icons.hasIcon(e.iconKey));
            String line = icons.shapeLine(e.iconKey);
            int[] px = IconShapes.renderPixels(line, 32, true);
            Assert.assertEquals(32 * 32, px.length);
            // Verify square corners are opaque (not circularly masked)
            Assert.assertTrue("Corner should be opaque for square icon " + e.iconKey, (px[0] >>> 24) >= 240);
            Assert.assertTrue("Bottom-right corner should be opaque for " + e.iconKey, (px[32 * 32 - 1] >>> 24) >= 240);
        }
        int[] secPx = IconShapes.renderPixels(icons.shapeLine(AchievementCatalog.SECRET_ICON_KEY), 32, true);
        Assert.assertTrue((secPx[0] >>> 24) >= 240);
    }

    @Test
    public void strictPerPlatformIsolationAndPlatinumAt70Base() {
        DisplayMetrics m = new DisplayMetrics();
        m.widthPixels = 1280;
        m.heightPixels = 720;
        m.density = 1.0f;
        Context ctx = new Context(m);

        String pSteam = AchievementTracker.prefsNameFor("steam") + ".test1";
        String pGj = AchievementTracker.prefsNameFor("gamejolt") + ".test1";
        AchievementTracker steam = new AchievementTracker(ctx.getSharedPreferences(pSteam, 0), "steam");
        AchievementTracker gj = new AchievementTracker(ctx.getSharedPreferences(pGj, 0), "gamejolt");

        // Unlock all 70 base achievements on Steam without add-ons -> Platinum unlocks on Steam only
        List<AchievementCatalog.Entry> base = AchievementCatalog.byPackAndMode(AchievementCatalog.Pack.BASE, null);
        Assert.assertEquals(70, base.size());
        for (AchievementCatalog.Entry e : base) {
            steam.unlock(e.id);
        }
        Assert.assertEquals(70, steam.baseUnlockedCount());
        Assert.assertTrue("Master of the Cosmos should unlock at 70/70 base", steam.isPlatinumUnlocked());
        Assert.assertEquals(71, steam.totalUnlockedCount());

        // Game Jolt remains completely independent (zero cross-platform sync)
        Assert.assertEquals(0, gj.baseUnlockedCount());
        Assert.assertFalse(gj.isPlatinumUnlocked());
        gj.unlock("solarsim:sp.orbit");
        Assert.assertEquals(1, gj.baseUnlockedCount());
        Assert.assertFalse(gj.isPlatinumUnlocked());
    }

    @Test
    public void secretMaskingHidesTitleDescriptionAndIconUntilUnlocked() {
        AchievementCatalog.Entry e = AchievementCatalog.byId("solarsim:sp.pacifist");
        Assert.assertNotNull(e);
        Assert.assertTrue(e.secret);
        Assert.assertEquals("Secret Achievement", e.displayTitle(false));
        Assert.assertEquals("Keep playing to discover how to unlock this achievement.", e.displayDescription(false));
        Assert.assertEquals("secret_locked", e.displayIconKey(false));
        Assert.assertEquals("The Pacifist", e.displayTitle(true));
        Assert.assertEquals(e.iconKey, e.displayIconKey(true));
    }

    @Test
    public void socialMenuOpensAchievementsBrowserAndDrawsCleanly() {
        DisplayMetrics m = new DisplayMetrics();
        m.widthPixels = 1280;
        m.heightPixels = 720;
        m.density = 1.0f;
        SimView v = new SimView(new Context(m));
        v.desktopSetSize(1280, 720);
        v.screen = 1;
        v.socialMenu = true;
        draw(v);

        SimView.Btn achBtn = null;
        for (int i = 0; i < v.uiN; i++) {
            SimView.Btn b = v.ui.get(i);
            if (b.id == SimView.U_T_SOCIAL_ACHIEVEMENTS) {
                achBtn = b;
                break;
            }
        }
        Assert.assertNotNull("Social menu must expose Achievements button", achBtn);
        Assert.assertEquals(SimView.ST_SOCIAL, achBtn.style);

        v.onTouchEvent(MotionEvent.obtainPointer(MotionEvent.ACTION_DOWN, achBtn.r.centerX(), achBtn.r.centerY()));
        v.onTouchEvent(MotionEvent.obtainPointer(MotionEvent.ACTION_UP, achBtn.r.centerX(), achBtn.r.centerY()));
        Assert.assertTrue(v.showAchievementsBrowser);
        Assert.assertEquals(4, v.screen);
        draw(v);

        // Switch tabs and redraw
        v.onScreenUi(SimView.U_ACH_TAB_BASE + 4);
        Assert.assertEquals(4, v.achFilterTab);
        draw(v);

        // Queue and draw popup with square icon
        v.queueAchievementPopup("solarsim_sp_orbit", "One Small Step", "Achievement Unlocked · Steam");
        BufferedImage frame = new BufferedImage(1280, 720, BufferedImage.TYPE_INT_ARGB);
        Graphics2D g = frame.createGraphics();
        try { v.drawAchievementPopup(new Canvas(g)); }
        finally { g.dispose(); }
    }

    @Test
    public void all120GameJoltTrophyIdsAreMapped() throws IOException {
        Path p = Paths.get("src/gamejolt/resources/gamejolt-ids.properties");
        if (!Files.exists(p)) p = Paths.get("desktop/src/gamejolt/resources/gamejolt-ids.properties");
        Assert.assertTrue("gamejolt-ids.properties missing", Files.exists(p));
        Properties props = new Properties();
        try (var reader = Files.newBufferedReader(p, StandardCharsets.UTF_8)) {
            props.load(reader);
        }
        Set<String> seenIds = new HashSet<>();
        for (AchievementCatalog.Entry e : AchievementCatalog.all()) {
            String key = "trophy." + PlatformServices.normalizeKey(e.id);
            String val = props.getProperty(key);
            Assert.assertNotNull("Missing Game Jolt mapping for " + e.id + " (" + key + ")", val);
            int id = Integer.parseInt(val.trim());
            Assert.assertTrue("Non-positive trophy id for " + e.id, id > 0);
            Assert.assertTrue("Duplicate trophy id " + id, seenIds.add(val.trim()));
        }
        Assert.assertEquals(120, seenIds.size());
    }

    private static void draw(SimView v) {
        BufferedImage frame = new BufferedImage(1280, 720, BufferedImage.TYPE_INT_ARGB);
        Graphics2D g = frame.createGraphics();
        try { v.desktopDraw(new Canvas(g)); }
        finally { g.dispose(); }
    }
}
