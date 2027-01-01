package net.notaglitch.SolarSim;

import static org.junit.Assert.*;

import android.content.Context;
import java.io.File;
import java.nio.file.Files;
import java.util.*;
import net.notaglitch.SolarSim.mods.*;
import net.notaglitch.solarsim.api.ModPlatform;
import org.junit.*;
import org.junit.rules.TemporaryFolder;

/** A galaxy made with mods only opens where they are installed and fit, and is left as it is otherwise. */
public class SavedModsTest {
    @Rule public final TemporaryFolder tmp = new TemporaryFolder();
    private String data;
    private ModManager before, mm;
    private File mods;
    private SimView v;
    private int slot;

    @Before public void setUp() throws Exception {
        data = System.getProperty("solarsim.data.dir");
        System.setProperty("solarsim.data.dir", tmp.newFolder().getAbsolutePath());
        before = ModManager.get();
        mods = tmp.newFolder("mods");
        v = new SimView(new Context());
        v.poster = Runnable::run;
        v.desktopSetSize(1280, 720);
        manager();
        install("1.2.0", "");
        v.refreshSlots();
        v.cStars = 60;
        v.cDirty = true;
        v.createGalaxy();
        slot = v.currentSlot;
    }

    @After public void tearDown() {
        ModManager.install(before);
        if (data == null) System.clearProperty("solarsim.data.dir"); else System.setProperty("solarsim.data.dir", data);
    }

    private void manager() throws Exception {
        mm = new ModManager(new JvmModBackend(ModPlatform.DESKTOP, mods, tmp.newFolder(), List.of(), null, null));
        mm.attachPrefs(v.prefs(), v.prefs());
        ModManager.install(mm);
    }

    private void install(String version, String more) throws Exception {
        Files.write(new File(mods, "ores.ssmod").toPath(), ModRulesTest.mod("mod.json", "{\"id\":\"ores\",\"name\":\"More Ores\",\"version\":\"" + version
                + "\",\"apiVersion\":\"0.1.2\",\"side\":\"universal\",\"platforms\":[\"desktop\",\"server\"]" + more + "}",
                "data/resources/gold.json", "{\"id\":\"ores:gold\",\"name\":\"Gold\"}"));
        mm.scanInstalledMods();
    }

    private void saveWithMod() {
        mm.setSavedModsForSlot(slot, List.of("ores"));
        mm.activateForWorldSlot(slot);
        v.modsLoaded();
        v.saveGame();
        v.toTitle();
        v.refreshSlots();
    }

    private Map<String, Object> kept() {
        Map<String, Object> m = new TreeMap<>(v.prefs().getAll());
        m.keySet().removeIf(k -> !k.endsWith("." + slot));
        return m;
    }

    private void refused(String why) {
        Map<String, Object> was = kept();
        v.civ = null;
        boolean[] then = {false};
        v.openSlot(slot, () -> then[0] = true);
        assertNotNull("it stays closed", v.modsMissingFor);
        assertEquals(List.of(why), v.modsMissing);
        assertFalse("and isn't hosted", then[0]);
        assertNull(v.civ);
        assertEquals("the save is as it was", was, kept());
        v.modsMissingFor = null;
    }

    private void opens() {
        v.civ = null;
        v.openSlot(slot, null);
        assertEquals(List.of(), v.modsMissing);
        assertNull(v.modsMissingFor);
        assertNotNull(v.civ);
    }

    @Test public void opensWithTheSameOrANewerVersionOnly() throws Exception {
        saveWithMod();
        assertEquals("ores 1.2.0 More Ores;", v.prefs().getString("mods.versions." + slot, ""));
        opens();
        v.toTitle();
        install("1.10.0", "");
        opens();
        v.toTitle();
        assertEquals("ores 1.10.0 More Ores;", v.prefs().getString("mods.versions." + slot, ""));
        install("1.9.9", "");
        refused("More Ores: needs 1.10.0 or newer, 1.9.9 is installed");
    }

    @Test public void staysClosedWithoutTheModOrWhenItDoesNotFitTheGame() throws Exception {
        saveWithMod();
        install("1.2.0", ",\"minGameVersion\":\"99.0.0\"");
        v.openSlot(slot, null);
        assertNotNull(v.modsMissingFor);
        assertEquals(1, v.modsMissing.size());
        assertTrue(v.modsMissing.get(0), v.modsMissing.get(0).startsWith("More Ores 1.2.0: ") && v.modsMissing.get(0).contains("99.0.0"));
        v.modsMissingFor = null;
        assertTrue(new File(mods, "ores.ssmod").delete());
        mm.scanInstalledMods();
        refused("More Ores 1.2.0 isn't installed");
        install("1.2.0", "");
        opens();
    }

    @Test public void olderSavesKnowNoVersions() throws Exception {
        saveWithMod();
        v.prefs().edit().remove("mods.versions." + slot).apply();
        install("0.1.0", "");
        opens();
        v.toTitle();
        v.prefs().edit().remove("mods.versions." + slot).apply();
        assertTrue(new File(mods, "ores.ssmod").delete());
        mm.scanInstalledMods();
        refused("ores isn't installed");
    }

    @Test public void aModForEveryGalaxyBecomesPartOfTheOnesPlayedWithIt() throws Exception {
        mm.setGlobalModEnabled("ores", true);
        mm.activateForWorldSlot(slot);
        v.saveGame();
        v.toTitle();
        mm.setGlobalModEnabled("ores", false);
        assertEquals(Set.of("ores"), mm.savedModsForSlot(slot));
        assertTrue(new File(mods, "ores.ssmod").delete());
        mm.scanInstalledMods();
        refused("More Ores 1.2.0 isn't installed");
    }

    @Test public void theScreenTakesItsButtonsAndBack() throws Exception {
        saveWithMod();
        assertTrue(new File(mods, "ores.ssmod").delete());
        mm.scanInstalledMods();
        v.openSlot(slot, null);
        var image = new java.awt.image.BufferedImage(1280, 720, java.awt.image.BufferedImage.TYPE_INT_ARGB);
        var g = image.createGraphics();
        try { v.onDraw(new android.graphics.Canvas(g)); } finally { g.dispose(); }
        String out = System.getProperty("missing.mods.png");
        if (out != null) javax.imageio.ImageIO.write(image, "png", new File(out));
        v.onScreenUi(SimView.U_MISSING_CLOSE);
        assertNull(v.modsMissingFor);
    }

    @Test public void aServerStopsInsteadOfStartingANewGalaxy() throws Exception {
        saveWithMod();
        v.prefs().edit().putInt("server.slot", slot).commit();
        assertTrue(new File(mods, "ores.ssmod").delete());
        mm.scanInstalledMods();
        int galaxies = v.slots.size();
        var host = new DedicatedHost(new DedicatedHost.Options());
        try {
            host.start();
            fail("it started");
        } catch (java.io.IOException e) {
            assertTrue(e.getMessage(), e.getMessage().contains("More Ores 1.2.0 isn't installed"));
        } finally { host.stop(); }
        v.refreshSlots();
        assertEquals(galaxies, v.slots.size());
    }
}
