package net.notaglitch.SolarSim;

import android.content.Context;
import java.io.File;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;
import java.util.zip.ZipEntry;
import java.util.zip.ZipOutputStream;
import net.notaglitch.SolarSim.mods.JvmModBackend;
import net.notaglitch.SolarSim.mods.ModContainer;
import net.notaglitch.SolarSim.mods.ModManager;
import net.notaglitch.solarsim.api.ModPlatform;
import org.junit.After;
import org.junit.Before;
import org.junit.Rule;
import org.junit.Test;
import org.junit.rules.TemporaryFolder;

import static org.junit.Assert.*;

/** Mods whose code is in scripts, in a running galaxy: what they do, and what happens when they are wrong or can't run here. */
public class ScriptModTest {
    @Rule public TemporaryFolder tmp = new TemporaryFolder();
    private static final String ALL = "\"platforms\":[\"desktop\",\"server\",\"android\",\"wii\"]";
    private ModManager old, mm;
    private SimView v;
    private Civ civ;

    @Before public void setUp() { old = ModManager.get(); }
    @After public void tearDown() {
        if (civ != null) SimHooks.leave(civ);
        ModManager.install(old);
    }

    private static void write(File to, String script, String extra) throws Exception {
        Map<String, String> files = new TreeMap<>();
        files.put("mod.json", "{\"id\":\"scripted\",\"name\":\"Scripted\",\"version\":\"1.0.0\",\"apiVersion\":\"0.1.0\",\"side\":\"universal\"," + extra + "}");
        files.put("scripts/main.solar", script);
        files.put("data/resources/ore.json", "{\"id\":\"ore\",\"name\":\"Ore\",\"startingAmount\":3}");
        try (var zip = new ZipOutputStream(Files.newOutputStream(to.toPath()))) {
            for (var f : files.entrySet()) {
                zip.putNextEntry(new ZipEntry(f.getKey()));
                zip.write(f.getValue().getBytes(StandardCharsets.UTF_8));
                zip.closeEntry();
            }
        }
    }

    /** the mod as the game finds it, not started */
    private ModContainer find(String script, String extra) throws Exception {
        File mods = tmp.newFolder();
        write(new File(mods, "scripted.ssmod"), script, extra);
        mm = new ModManager(new JvmModBackend(ModPlatform.SERVER, mods, tmp.newFolder(), List.of(), null, null));
        ModManager.install(mm);
        List<ModContainer> found = mm.scanInstalledMods();
        assertEquals(1, found.size());
        return found.get(0);
    }

    private void play(String script) throws Exception {
        ModContainer c = find(script, ALL);
        assertTrue(c.statusMessage, mm.activateMod(c, 1));
        v = new SimView(new Context());
        v.galaxy = new Galaxy("Test", 4242, 0, 60, 50, 1);
        for (Galaxy.StarSys s : v.galaxy.systems) if (civ == null && s.kind == Galaxy.K_SUN) {
            Galaxy.Planet home = CivView.ensureHome(s, null, Civ.SP_TERRESTRIAL);
            civ = v.civ = Civ.found(s.index, s.name, home.name, home.type, Civ.SP_TERRESTRIAL);
        }
        v.currentSlot = 7;
        v.modsLoaded();
        SimHooks.tick(v, civ, true);
    }

    private double ore() { return civ.modState.customResources.getOrDefault("scripted:ore", 0.0); }
    private void days(int n) {
        for (int i = 0; i < n; i++) {
            civ.day += 1;
            SimHooks.tick(v, civ, true);
        }
    }

    private static final String PAYS = """
            on galaxy_loaded(e) { if load("day") == null { plan("pay", 2, 2) } }
            on day(e) { save("day", e.day) }
            task pay(day) { empire.add("ore", 10) }
            on research(e) { if e.tech != "" { e.cancel("Not today") } }
            """;

    @Test public void plansAndSavedValuesOutliveASave() throws Exception {
        play(PAYS);
        days(5);
        assertEquals(23, ore(), 1e-9);
        civ.hooks.saving();
        Civ again = Civ.found(civ.homeSys, "Sol", civ.homeBody, 10, Civ.SP_TERRESTRIAL);
        again.modState.load(civ.modState.toJson());
        again.day = civ.day;
        civ = v.civ = again;
        v.modsLoaded();
        SimHooks.tick(v, civ, true);
        days(1);
        assertEquals("the plan goes on, and isn't made twice", 33, ore(), 1e-9);
        assertEquals("6", civ.modState.metadata.get("scripted|day"));
        assertEquals("Not today", civ.hooks.research(ModWatch.techId(1)));
    }

    @Test public void aGuestChangesNothing() throws Exception {
        play(PAYS);
        civ.day += 4;
        SimHooks.tick(v, civ, false);
        assertEquals(3, ore(), 1e-9);
        assertNull(mm.isolator().lastError("scripted"));
    }

    @Test public void aScriptThatDoesntCompileSaysWhere() throws Exception {
        ModContainer c = find("on day(e) {\n    emprie.add(\"ore\", 1)\n}", ALL);
        assertFalse(mm.activateMod(c, 1));
        assertEquals(ModContainer.Status.CRASHED, c.status);
        assertTrue(c.statusMessage, c.statusMessage.contains("scripts/main.solar:2") && c.statusMessage.contains("emprie"));
        assertFalse("nothing of it is left", mm.isActive("scripted") || mm.runsCode() || mm.registries().resources().contains(net.notaglitch.solarsim.api.ModId.of("scripted:ore")));
    }

    @Test public void aMistakeStopsOneThingAndTooManyStopTheMod() throws Exception {
        play("on day(e) {\n    empire.add(\"ore\", 1)\n    if e.day >= 3 { print(1 / 0) }\n    save(\"last\", e.day)\n}");
        days(3);
        assertEquals("what it did before the mistake stays", 6, ore(), 1e-9);
        assertEquals("2", civ.modState.metadata.get("scripted|last"));
        assertTrue(mm.isolator().lastError("scripted").contains("scripts/main.solar:3"));
        days(10);
        assertEquals("stopped after five in a row", 10, ore(), 1e-9);
    }

    @Test public void aLoopThatNeverEndsIsStopped() throws Exception {
        play("on day(e) { while true {} }");
        long from = System.nanoTime();
        days(6);
        assertTrue(mm.isolator().lastError("scripted").contains("too many steps"));
        assertTrue("in no time", System.nanoTime() - from < 5_000_000_000L);
    }

    @Test public void whatCantRunHereIsRefusedAndSaysWhy() throws Exception {
        ModContainer c = find("", ALL + ",\"capabilities\":[\"telepathy\"]");
        assertEquals(ModContainer.Status.INCOMPATIBLE_PLATFORM, c.status);
        assertTrue(c.statusMessage, c.statusMessage.startsWith("Needs ") && c.statusMessage.contains("telepathy"));
        assertFalse(mm.activateMod(c, 1));
        c = find("", ALL + ",\"minGameVersion\":\"0.9.9c9.9\"");
        assertTrue(c.statusMessage, c.status == ModContainer.Status.INCOMPATIBLE_PLATFORM && c.statusMessage.contains("0.9.9c9.9"));
        c = find("on started { screens.button(\"title\", \"Hi\", \"hi\") }\nscreen hi \"Hi\" (ui) {}", ALL + ",\"capabilities\":[\"screens\"]");
        assertTrue("a server runs what its players will see: " + c.statusMessage, mm.activateMod(c, 1));
    }
}
