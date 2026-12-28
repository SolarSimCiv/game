package net.notaglitch.SolarSim;

import net.notaglitch.SolarSim.mods.IconShapes;

import org.junit.Assert;
import org.junit.Test;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

public class AchievementsSystemTest {
    private static Path resolve(String rel) {
        Path p = Paths.get(rel);
        if (Files.exists(p)) return p;
        return Paths.get("app", rel);
    }

    @Test
    public void catalogCountsAndExactSevenSecrets() {
        List<AchievementCatalog.Entry> all = AchievementCatalog.all();
        Assert.assertEquals(120, all.size());
        Assert.assertEquals(70, AchievementCatalog.byPackAndMode(AchievementCatalog.Pack.BASE, null).size());
        Assert.assertEquals(25, AchievementCatalog.byPackAndMode(AchievementCatalog.Pack.GROUNDWORK, null).size());
        Assert.assertEquals(24, AchievementCatalog.byPackAndMode(AchievementCatalog.Pack.ANTIMATTER, null).size());
        Assert.assertEquals(1, AchievementCatalog.byPackAndMode(AchievementCatalog.Pack.PLATINUM, null).size());

        Set<String> secrets = new HashSet<>();
        int conditional = 0;
        for (AchievementCatalog.Entry e : all) {
            if (e.secret) secrets.add(e.id);
            if (e.conditional) conditional++;
        }
        Assert.assertEquals(7, secrets.size());
        Assert.assertTrue(secrets.contains("solarsim:sp.pacifist"));
        Assert.assertTrue(secrets.contains("solarsim:coop.founders_ascend"));
        Assert.assertTrue(secrets.contains("solarsim:vs.recapture"));
        Assert.assertTrue(secrets.contains("solarsim:vs.peaceful_ascension"));
        Assert.assertTrue(secrets.contains("groundwork:sp.ascension"));
        Assert.assertTrue(secrets.contains("groundwork:coop.ascension"));
        Assert.assertTrue(secrets.contains("official.antimatter_frontier:sp.null_signal"));
        Assert.assertEquals(6, conditional);
    }

    @Test
    public void all121SquareIconsParseAndRender() throws IOException {
        Path p = resolve("src/main/assets/achievement_icons.txt");
        Assert.assertTrue("Missing achievement_icons.txt", Files.exists(p));
        AchievementIcons icons = new AchievementIcons();
        Assert.assertTrue(icons.load(Files.readAllBytes(p)));
        Assert.assertEquals(121, icons.count());
        Assert.assertTrue(icons.hasIcon(AchievementCatalog.SECRET_ICON_KEY));

        for (AchievementCatalog.Entry e : AchievementCatalog.all()) {
            Assert.assertTrue("Missing icon " + e.iconKey, icons.hasIcon(e.iconKey));
            int[] px = IconShapes.renderPixels(icons.shapeLine(e.iconKey), 24, true);
            Assert.assertEquals(24 * 24, px.length);
            Assert.assertTrue("Square icon corner must be opaque: " + e.iconKey, (px[0] >>> 24) >= 240);
        }
    }

    @Test
    public void platinumUnlocksAt70BaseAndPerPlatformIsolation() {
        AchievementTracker play = new AchievementTracker((android.content.SharedPreferences) null, "play");
        AchievementTracker gj = new AchievementTracker((android.content.SharedPreferences) null, "gamejolt");
        Assert.assertEquals("google_play", play.platformId());
        Assert.assertEquals("gamejolt", gj.platformId());

        for (AchievementCatalog.Entry e : AchievementCatalog.byPackAndMode(AchievementCatalog.Pack.BASE, null)) {
            play.unlock(e.id);
        }
        Assert.assertEquals(70, play.baseUnlockedCount());
        Assert.assertTrue(play.isPlatinumUnlocked());
        Assert.assertEquals(0, gj.baseUnlockedCount());
        Assert.assertFalse(gj.isPlatinumUnlocked());
    }

    @Test
    public void all120GameJoltTrophyXmlMappingsExist() throws IOException {
        Path xmlPath = resolve("src/gamejolt/res/values/gamejolt-ids.xml");
        Assert.assertTrue("Missing gamejolt-ids.xml", Files.exists(xmlPath));
        String xml = new String(Files.readAllBytes(xmlPath), StandardCharsets.UTF_8);
        Pattern pat = Pattern.compile("name=\"gj_trophy_([a-z0-9_]+)\"[^>]*>(\\d+)</string>");
        Matcher m = pat.matcher(xml);
        Set<String> keys = new HashSet<>();
        Set<String> ids = new HashSet<>();
        while (m.find()) {
            Assert.assertTrue("Duplicate key " + m.group(1), keys.add(m.group(1)));
            Assert.assertTrue("Duplicate id " + m.group(2), ids.add(m.group(2)));
        }
        for (AchievementCatalog.Entry e : AchievementCatalog.all()) {
            String k = PlatformServices.normalizeKey(e.id);
            Assert.assertTrue("Missing gj_trophy_" + k, keys.contains(k));
        }
        Assert.assertEquals(120, ids.size());
    }

    @Test
    public void all120GooglePlayAchievementXmlMappingsExist() throws IOException {
        Path xmlPath = resolve("src/play/res/values/games-ids.xml");
        Assert.assertTrue("Missing games-ids.xml", Files.exists(xmlPath));
        String xml = new String(Files.readAllBytes(xmlPath), StandardCharsets.UTF_8);
        Assert.assertTrue("Missing project id 567606936068",
                xml.contains("name=\"game_services_project_id\" translatable=\"false\">567606936068</string>"));
        Pattern pat = Pattern.compile("name=\"pgs_achievement_([a-z0-9_]+)\"[^>]*>([^<\\s]+)</string>");
        Matcher m = pat.matcher(xml);
        Set<String> keys = new HashSet<>();
        Set<String> ids = new HashSet<>();
        while (m.find()) {
            Assert.assertTrue("Duplicate Play key " + m.group(1), keys.add(m.group(1)));
            Assert.assertTrue("Duplicate Play id " + m.group(2), ids.add(m.group(2)));
        }
        for (AchievementCatalog.Entry e : AchievementCatalog.all()) {
            String k = PlatformServices.normalizeKey(e.id);
            Assert.assertTrue("Missing pgs_achievement_" + k, keys.contains(k));
        }
        Assert.assertEquals(120, ids.size());
    }
}
