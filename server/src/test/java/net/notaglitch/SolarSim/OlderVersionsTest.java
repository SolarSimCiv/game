package net.notaglitch.SolarSim;

import static org.junit.Assert.*;

import android.content.Context;
import java.io.File;
import java.nio.file.*;
import java.util.*;
import net.notaglitch.SolarSim.mods.*;
import net.notaglitch.solarsim.api.ModPlatform;
import org.junit.*;
import org.junit.rules.TemporaryFolder;

/**
 * What players bring along from versions that were released. The saves in older/ were written by those versions
 * themselves, at day 150 with the Antimatter Frontier of their time, and the mods are the published files.
 */
public class OlderVersionsTest {
    @Rule public final TemporaryFolder tmp = new TemporaryFolder();
    private ModManager old, mm;
    private String data;

    @Before public void setUp() {
        old = ModManager.get();
        data = System.getProperty("solarsim.data.dir");
    }

    @After public void tearDown() {
        if (mm != null) mm.deactivateWorldMods();
        ModManager.install(old);
        if (data == null) System.clearProperty("solarsim.data.dir"); else System.setProperty("solarsim.data.dir", data);
    }

    private void mods(ModPlatform on, String... names) throws Exception {
        File dev = tmp.newFolder();
        for (String n : names) copy(n, dev.toPath().resolve(n));
        mm = new ModManager(new JvmModBackend(on, tmp.newFolder(), tmp.newFolder(), List.of(dev), null, null));
        ModManager.install(mm);
        mm.scanInstalledMods();
    }

    private void copy(String name, Path to) throws Exception {
        try (var in = getClass().getResourceAsStream("/older/" + name)) {
            assertNotNull(name, in);
            Files.copy(in, to);
        }
    }

    private static void play(SimView v, double days) {
        double until = v.civ.day + days;
        v.speedIdx = 6;
        for (int i = 0; i < 20000 && v.civ.day < until; i++) v.tickSimulation();
        assertTrue("time passes: " + v.civ.day, v.civ.day >= until);
    }

    private void opens(String save, double antimatter, String... with) throws Exception {
        File dir = tmp.newFolder();
        System.setProperty("solarsim.data.dir", dir.getAbsolutePath());
        copy(save, dir.toPath().resolve("solarsim.properties"));
        mods(ModPlatform.DESKTOP, with);
        SimView v = new SimView(new Context());
        v.desktopSetSize(1280, 720);
        v.refreshSlots();
        v.loadSlot(1);
        assertNotNull("" + v.toastText, v.civ);
        assertEquals("nothing to convert", -1, v.upgradeSlot);
        Civ c = v.civ;
        assertEquals(150.07, c.day, 0.01);
        assertEquals(1487, c.colonies.get(0).pop, 1);
        assertEquals(6, c.fleet, 0);
        assertEquals(2, c.rivals.size());
        assertEquals(4714.52, c.res[Civ.CR], 0.01);
        assertEquals(3, c.colonies.get(0).mine);
        int techs = 0;
        for (boolean t : c.tech) if (t) techs++;
        assertEquals(3, techs);
        assertEquals(antimatter, c.modState.customResources.get("antimatter_frontier:antimatter"), 0.01);
        assertEquals("the same galaxy", c.colonies.get(0).body, homeWorld(v));
        assertEquals(with.length, mm.activeMods().size());
        play(v, 10);
        for (ModContainer m : mm.activeMods()) assertNull(m.id(), mm.isolator().lastError(m.id()));
        double now = v.civ.modState.customResources.get("antimatter_frontier:antimatter");
        if (with.length == 0) assertEquals("kept while its mod is off", antimatter, now, 0.01);
        v.saveGame();
        double day = v.civ.day;
        v.loadSlot(1);
        assertEquals(day, v.civ.day, 0.01);
        assertEquals(now, v.civ.modState.customResources.get("antimatter_frontier:antimatter"), 0.01);
    }

    private static String homeWorld(SimView v) {
        for (Galaxy.Planet p : v.galaxy.systems.get(v.civ.homeSys).planets) if (p.name.equals(v.civ.homeBody)) return p.name;
        return "gone";
    }

    @Test public void aSaveFromC86() throws Exception { opens("save-0.8.8c8.6.properties", 86.5); }
    @Test public void aSaveFromC86WithItsMod() throws Exception { opens("save-0.8.8c8.6.properties", 86.5, "antimatter_frontier-0.1.1.ssmod"); }
    @Test public void aSaveFromC86WithTheModsLatest() throws Exception { opens("save-0.8.8c8.6.properties", 86.5, "antimatter_frontier-0.3.0.ssmod"); }
    @Test public void aSaveFromSnapshot3() throws Exception { opens("save-0.8.8c8.7-snapshot3.properties", 49.42); }
    @Test public void aSaveFromSnapshot3WithItsMod() throws Exception { opens("save-0.8.8c8.7-snapshot3.properties", 49.42, "antimatter_frontier-0.3.0.ssmod"); }
    @Test public void aSaveFromSnapshot4() throws Exception { opens("save-0.8.8c8.7-snapshot4.properties", 49.42); }
    @Test public void aSaveFromSnapshot4WithItsMod() throws Exception { opens("save-0.8.8c8.7-snapshot4.properties", 49.42, "antimatter_frontier-0.4.0.ssmod"); }

    @Test public void publishedModsStillRun() throws Exception {
        for (ModPlatform on : new ModPlatform[]{ModPlatform.DESKTOP, ModPlatform.SERVER}) for (String version : new String[]{"0.1.1", "0.2.1", "0.3.0", "0.4.0"}) {
            mods(on, "antimatter_frontier-" + version + ".ssmod");
            ModContainer c = mm.discoveredMods().iterator().next();
            assertEquals(c.statusMessage, ModContainer.Status.VERIFIED, c.status);
            for (int i = 0; i < 3; i++) {
                assertTrue(version + ": " + c.statusMessage, mm.activateMod(c, 1));
                for (int t = 0; t < 100; t++) mm.tick();
                assertNull(mm.isolator().lastError(c.id()));
                assertTrue(mm.registries().resources().all().stream().anyMatch(r -> r.id().toString().equals("antimatter_frontier:antimatter")));
                mm.deactivateMod(c.id());
                assertTrue(mm.registries().resources().all().stream().noneMatch(r -> r.id().namespace().equals("antimatter_frontier")));
            }
        }
    }

    /** the console game has a Net.java of its own; with another version, no server or friend would let it in */
    @Test public void theConsoleGameSpeaksTheSameVersion() throws Exception {
        String own = java.nio.file.Files.readString(java.nio.file.Path.of("../console/core/src/main/java/net/notaglitch/SolarSim/Net.java"));
        assertTrue("console/core Net.PROTO must be " + Net.PROTO, own.contains("int PROTO = " + Net.PROTO + ";"));
    }
}
