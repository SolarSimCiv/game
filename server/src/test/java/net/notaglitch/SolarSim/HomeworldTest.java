package net.notaglitch.SolarSim;

import static org.junit.Assert.*;

import android.content.Context;
import java.io.File;
import java.nio.file.*;
import java.util.*;
import net.notaglitch.SolarSim.mods.*;
import net.notaglitch.solarsim.api.ModId;
import net.notaglitch.solarsim.api.ModPlatform;
import org.junit.*;
import org.junit.rules.TemporaryFolder;

/** A mod's species that comes from another kind of world, and a resource that waits for its technology. */
public class HomeworldTest {
    @Rule public final TemporaryFolder tmp = new TemporaryFolder();
    private static final int ROCKY = 0;
    private ModManager old, mm;
    private String data;
    private SimView v;

    @Before public void setUp() throws Exception {
        old = ModManager.get();
        data = System.getProperty("solarsim.data.dir");
        System.setProperty("solarsim.data.dir", tmp.newFolder().getAbsolutePath());
        File dev = tmp.newFolder("dev");
        Files.write(dev.toPath().resolve("stone.ssmod"), ModRulesTest.mod(
                "mod.json", "{\"id\":\"stone\",\"name\":\"Stone\",\"version\":\"1.0.0\",\"apiVersion\":\"0.2.0\",\"side\":\"universal\",\"platforms\":[\"desktop\"]}",
                "data/species/golem.json", "{\"id\":\"stone:golem\",\"name\":\"Golem\",\"homeworld\":\"rocky\",\"zoneFit\":{\"land\":0.4,\"sea\":0.1,\"rock\":1},\"typeFit\":{\"rocky\":1,\"bio\":0.4}}",
                "data/species/elf.json", "{\"id\":\"stone:elf\",\"name\":\"Elf\"}",
                "data/techs/late.json", "{\"id\":\"stone:late\",\"name\":\"Late\",\"era\":3,\"scienceCost\":10,\"prerequisites\":[\"solarsim:antimatter_catapult\"]}",
                "data/resources/dust.json", "{\"id\":\"stone:dust\",\"name\":\"Dust\",\"tradeValue\":2,\"defaultDailyPerColony\":0.5,\"requiredTech\":\"late\"}"));
        mm = new ModManager(new JvmModBackend(ModPlatform.DESKTOP, tmp.newFolder(), tmp.newFolder(), List.of(dev), null, null));
        ModManager.install(mm);
        mm.scanInstalledMods();
        v = new SimView(new Context());
        v.desktopSetSize(1280, 720);
        v.refreshSlots();
    }

    @After public void tearDown() {
        mm.deactivateWorldMods();
        ModManager.install(old);
        if (data == null) System.clearProperty("solarsim.data.dir"); else System.setProperty("solarsim.data.dir", data);
    }

    private Galaxy.Planet found(String species) {
        v.cCustomSpecies = species;
        v.createGalaxy();
        assertNotNull(v.civ);
        return home();
    }

    private Galaxy.Planet home() {
        for (Galaxy.Planet p : v.galaxy.systems.get(v.civ.homeSys).planets) if (p.name.equals(v.civ.homeBody)) return p;
        throw new AssertionError("no homeworld");
    }

    private void play(double days) {
        double until = v.civ.day + days;
        v.speedIdx = 6;
        for (int i = 0; i < 40000 && v.civ.day < until; i++) v.tickSimulation();
        assertTrue(v.civ.day >= until);
    }

    @Test public void itStartsWhereItComesFrom() {
        Galaxy.Planet p = found("stone:golem");
        assertEquals(ROCKY, p.type);
        assertTrue(p.living());
        Civ c = v.civ;
        Civ.Colony k = c.colonies.get(0);
        assertEquals(ROCKY, k.ptype);
        assertEquals(ROCKY, c.homeType);
        assertTrue(c.canFarm(k));
        assertEquals("Farm", c.farmName(k));
        assertEquals("farms as on a bio world", 3, c.maxFarm(k));
        assertFalse("only the homeworld is like that", c.living(c.homeSys, "Elsewhere", ROCKY));
        double before = k.pop;
        play(60);
        assertTrue("they live well there: " + before + " to " + k.pop, k.pop >= before);

        v.saveGame();
        int slot = v.currentSlot;
        v.loadSlot(slot);
        assertEquals(ROCKY, v.civ.homeType);
        assertEquals("not made a bio world by loading", ROCKY, home().type);
        assertTrue(home().living());
        Civ joined = Civ.load(v.civ.save());
        assertEquals("a player who joins has the same homeworld", ROCKY, joined.homeType);
    }

    @Test public void withoutItsModTheyDontDieOut() {
        found("stone:golem");
        play(20);
        v.civ.modState.customSpeciesId = "gone:golem";
        double before = v.civ.colonies.get(0).pop;
        play(60);
        assertEquals(ROCKY, home().type);
        assertTrue(before + " to " + v.civ.colonies.get(0).pop, v.civ.colonies.get(0).pop > before * 0.9);
    }

    @Test public void everyoneElseStartsOnABioWorld() {
        for (String s : new String[]{"stone:elf", ""}) {
            assertEquals(Body.P_BIO, found(s).type);
            assertEquals(Body.P_BIO, v.civ.homeType);
            assertFalse("nothing new in their saves", v.civ.save().contains("hometype"));
        }
        assertEquals("a homeworld nobody can stand on is ignored", Body.P_BIO, Civ.load(v.civ.save() + "\nhometype\t7\n").homeType);
    }

    @Test public void aResourceWaitsForItsTechnology() {
        found("");
        Civ c = v.civ;
        var dust = ModGameplay.resources().get(0);
        assertTrue("not shown", ModGameplay.resources(c).isEmpty());
        play(3);
        assertEquals(0, ModGameplay.stock(c, dust), 0);
        c.colonies.get(0).port = true;
        c.res[Civ.CR] = 100;
        assertFalse("not for sale", ModGameplay.trade(c, dust, true, 1));
        c.modState.setResource(dust.id(), 2);
        assertEquals("found some", 1, ModGameplay.resources(c).size());
        assertTrue(ModGameplay.trade(c, dust, false, 2));

        var late = ModGameplay.techs().get(0);
        c.res[Civ.SCI] = 100;
        assertEquals("Requires the Interstellar Age", ModGameplay.researchBlock(c, late));
        for (int age = 1; age <= 3; age++) c.tech[Civ.AGE_TECH[age]] = true;
        assertEquals("Requires Antimatter Catapult", ModGameplay.researchBlock(c, late));
        c.tech[Civ.T_ANTIMATTER] = true;
        assertTrue(ModGameplay.research(c, late));
        play(4);
        assertTrue(ModGameplay.stock(c, dust) >= 1.5);
        assertTrue(ModGameplay.trade(c, dust, true, 1));
    }

    @Test public void aModHasOneResearchGalaxy() throws Exception {
        var r = new GameContentRegistry();
        r.loadDataFromArchive("one", ModRulesTest.mod("data/research/own.json", "{\"id\":\"one:own\",\"name\":\"Own\"}"));
        assertEquals("Own", r.researchGalaxy("one").name());
        assertNull(r.researchGalaxy("two"));
        r.removeMod("one");
        assertNull(r.researchGalaxy("one"));
        for (String[] bad : new String[][]{
                {"data/research/a.json", "{\"id\":\"two:a\"}", "data/research/b.json", "{\"id\":\"two:b\"}"},
                {"data/research/a.json", "{\"id\":\"one:a\"}"}}) {
            try { new GameContentRegistry().loadDataFromArchive("two", ModRulesTest.mod(bad)); fail("accepted"); }
            catch (IllegalArgumentException expected) {}
        }
    }
}
