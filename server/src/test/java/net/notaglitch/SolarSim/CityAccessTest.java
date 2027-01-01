package net.notaglitch.SolarSim;

import static org.junit.Assert.*;

import android.content.Context;
import java.io.File;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.*;
import java.util.zip.*;
import net.notaglitch.SolarSim.mods.*;
import net.notaglitch.solarsim.api.ModId;
import net.notaglitch.solarsim.api.ModPlatform;
import net.notaglitch.solarsim.api.registry.MapRules;
import net.notaglitch.solarsim.api.sim.*;
import org.junit.*;
import org.junit.rules.TemporaryFolder;

/** Cities, the commander and the family as mods see them, and what mods may do with them: just what a player may. */
public class CityAccessTest {
    @Rule public final TemporaryFolder tmp = new TemporaryFolder();
    private ModManager old, mm;
    private SimView v;
    private Civ c;

    @Before public void setUp() { old = ModManager.get(); }
    @After public void tearDown() {
        if (c != null) SimHooks.leave(c);
        ModManager.install(old);
    }

    private void play(int species, long seed, String script) throws Exception {
        File dev = tmp.newFolder();
        try (var zip = new ZipOutputStream(Files.newOutputStream(dev.toPath().resolve("towns.ssmod")))) {
            for (String[] f : new String[][]{{"mod.json", "{\"id\":\"towns\",\"name\":\"Towns\",\"version\":\"1.0.0\",\"apiVersion\":\"0.2.0\",\"side\":\"universal\",\"platforms\":[\"desktop\",\"server\"]}"}, {"scripts/main.solar", script}}) {
                zip.putNextEntry(new ZipEntry(f[0]));
                zip.write(f[1].getBytes(StandardCharsets.UTF_8));
                zip.closeEntry();
            }
        }
        mm = new ModManager(new JvmModBackend(ModPlatform.DESKTOP, tmp.newFolder(), tmp.newFolder(), List.of(dev), null, null));
        ModManager.install(mm);
        mm.scanInstalledMods();
        v = new SimView(new Context());
        v.desktopSetSize(1280, 720);
        v.screen = 1;
        v.openCreate();
        v.cSpecies = species;
        v.cStars = 150;
        v.cSeed = seed;
        v.cDirty = true;
        v.createGalaxy();
        c = v.civ;
        assertEquals(1, mm.activeMods().size());
        tick();
    }

    private void tick() {
        SimHooks.tick(v, c, true);
        assertNull(mm.isolator().lastError("towns"));
    }

    private EmpireHandle empire() { return SimulationHost.Current.empire().orElseThrow(); }
    /** what the script saved */
    private String said(String key) { return c.modState.metadata.get("towns|" + key); }

    private List<Cities.City> cities() {
        Body b = v.civView.find(c.homeBody);
        return Cities.of(v.civView, c, c.homeColony(), b, PlanetMap.of(v.renderer, b));
    }

    @Test public void theyAreTheOnesOnTheGlobe() throws Exception {
        for (int species : new int[]{Civ.SP_TERRESTRIAL, Civ.SP_AQUATIC}) {
            play(species, 61, "on day(e) { }");
            List<Cities.City> want = cities();
            List<CityHandle> have = empire().cities();
            assertEquals(want.size(), have.size());
            double people = 0;
            for (int i = 0; i < want.size(); i++) {
                Cities.City a = want.get(i);
                CityHandle b = have.get(i);
                assertEquals(a.name, b.name());
                assertEquals(c.homeBody, b.bodyName());
                assertEquals(a.people, b.population(), 1e-9);
                assertEquals(a.capital, b.capital());
                assertEquals(Math.toDegrees(a.lon), b.place().longitude(), 1e-9);
                assertEquals("north is up", -Math.toDegrees(a.lat), b.place().latitude(), 1e-9);
                assertFalse(b.country().isEmpty());
                assertFalse(b.founded());
                assertTrue(b.canBeZoned());
                assertEquals(Zones.blocks(Zones.size(a.people)), b.districts().size());
                for (int d = 0; d < b.districts().size(); d++) assertEquals(MapRules.DISTRICTS.get(Zones.LETTERS.indexOf(Zones.PATTERN.charAt(d))), b.districts().get(d));
                assertTrue(b.lots().size() > 20);
                people += b.population();
            }
            assertEquals(c.homeColony().pop, people, 1e-6);
            Person p = empire().commander().orElseThrow();
            assertEquals(species == Civ.SP_AQUATIC ? "aquatic" : p.kind(), p.kind());
            assertFalse(p.sub().isEmpty());
            assertEquals(Commander.name(c), p.name());
            assertTrue(empire().family().isEmpty());
        }
    }

    @Test public void zonesAndRoadsAreAPlayers() throws Exception {
        play(Civ.SP_TERRESTRIAL, 61, "on day(e) { }");
        c.res[Civ.CR] = c.res[Civ.METAL] = 1000;
        String was = c.save();
        CityHandle city = empire().cities().get(0);
        for (Runnable bad : List.<Runnable>of(() -> city.zoneDistricts(List.of("casino")), () -> city.zoneDistricts(Collections.nCopies(11, "homes")), () -> city.zoneLots("H", List.of(1)))) {
            try { bad.run(); fail(); } catch (IllegalArgumentException right) { assertFalse(right.getMessage().isEmpty()); }
        }
        assertFalse(city.zoneDistricts(List.of()).done());
        assertFalse(city.zoneLots("homes", List.of(-5)).done());
        assertFalse(city.zoneLots("homes", List.of(262143)).done());
        CityLot inside = city.lots().stream().filter(l -> l.district() >= 0).findFirst().orElseThrow();
        assertFalse("only beyond the city", city.zoneLots("any", List.of(inside.id())).done());
        assertFalse(city.drawRoads(List.of(new CityRoad(true, 99, 0))).done());
        assertFalse("not hanging together", city.drawRoads(List.of(new CityRoad(true, 12, -12))).done());
        assertFalse(city.removeRoads(List.of(new CityRoad(true, 0, 0))).done());
        assertEquals("nothing has changed", was, c.save());

        OrderResult r = city.zoneDistricts(List.of("industry", "", "parks"));
        assertTrue(r.message(), r.done());
        assertEquals(List.of("industry", "homes", "parks"), city.districts().subList(0, 3));
        assertEquals("just as if a player had", "I-P", c.plans.get(0).blocks);
        assertTrue(city.lots().stream().anyMatch(l -> l.zone().equals("industry") && l.built() == 0));

        CityRoad road = null;
        for (int i = 0; i < 13 && road == null; i++) for (boolean across : new boolean[]{true, false}) if (road == null && city.drawRoads(List.of(new CityRoad(across, i, 0))).done()) road = new CityRoad(across, i, 0);
        assertNotNull(road);
        assertTrue("it is paid for", c.res[Civ.CR] < 1000 && c.res[Civ.METAL] < 1000);
        assertEquals(List.of(road), city.drawnRoads());
        assertTrue(city.roadLimit() > 0);
        CityLot beyond = city.lots().stream().filter(l -> l.district() < 0).findFirst().orElseThrow();
        assertEquals("", beyond.zone());
        assertTrue(city.zoneLots("farming", List.of(beyond.id())).done());
        assertEquals("farming", city.lots().stream().filter(l -> l.id() == beyond.id()).findFirst().orElseThrow().zone());
        assertTrue(city.balance().done());
        assertEquals("any", city.lots().stream().filter(l -> l.id() == beyond.id()).findFirst().orElseThrow().zone());
        assertTrue(city.removeRoads(List.of(road)).done());
        c.day += Zones.DAYS;
        assertNull("it changes no number", Cities.zoned(c, c.homeColony()));
        c.res[Civ.CR] = 0;
        OrderResult poor = city.drawRoads(List.of(road));
        assertFalse(poor.done());
        assertFalse("it says why", poor.message().isEmpty());
        assertEquals(c.save(), Civ.load(c.save()).save());
    }

    @Test public void scriptsFoundZoneAndHear() throws Exception {
        play(Civ.SP_TERRESTRIAL, 23, """
                on city_founded(e) { save("heard", e.city.name + " " + e.city.founded + " " + e.city.size + " " + e.city.districts[0]) }
                on day(e) {
                    let home = empire.colonies[0]
                    save("who", [empire.commander.kind, empire.family == null, empire.cities.size == home.cities.size])
                    if e.day == 1 {
                        let there = home.cities[0]
                        save("near", home.foundCity(there.longitude, there.latitude))
                        let spot = home.findCityPlace(there.longitude + 40, there.latitude)
                        save("cost", home.cityCost["solarsim:credits"])
                        let r = home.foundCity(spot.longitude, spot.latitude)
                        save("done", r.done)
                        let mine = home.cities[home.cities.size - 1]
                        save("zoned", mine.zoneDistricts(["farming", "learning"]).done)
                        save("now", mine.districts)
                        let far = null
                        for l in mine.lots { if l.district == 0 and far == null { far = l } }
                        save("lot", mine.zoneLots("trade", [far.id]).done)
                        for i in range(0, 12) { if mine.roads.size == 0 { mine.drawRoads([{across: true, column: i, row: 0}]) } }
                        save("roads", mine.roads.size)
                        save("back", mine.removeRoads(mine.roads).done)
                        for l in mine.lots { if l.id == far.id { save("is", l.zone) } }
                    }
                }""");
        c.res[Civ.CR] = c.res[Civ.METAL] = 1000;
        c.day = Math.floor(c.day) + 1;
        tick();
        assertTrue(said("near"), said("near").contains("false") && said("near").contains("Too close"));
        assertEquals("true", said("done"));
        assertEquals("200", said("cost"));
        assertEquals(1, c.towns.size());
        assertTrue(said("heard"), said("heard").contains(c.towns.get(0).name + " true") );
        assertEquals("true", said("zoned"));
        assertTrue(said("now"), said("now").contains("farming") && said("now").contains("learning"));
        assertEquals("true", said("lot"));
        assertEquals("1", said("roads"));
        assertEquals("true", said("back"));
        assertTrue(said("is"), said("is").contains("trade"));
        assertTrue(said("who"), said("who").contains("true"));
        assertEquals("FL", c.plans.get(0).blocks);
    }

    /** the game says which mistake it is, and starts without the mod */
    @Test public void badNewDataIsRefused() throws Exception {
        String[][] bad = {
            {"data/buildings/mill.json", "{'id':'mill','name':'Mill','map':{'ground':['home'],'district':'casino'}}", "casino"},
            {"data/buildings/mill.json", "{'id':'mill','name':'Mill','map':{'ground':['home'],'interior':'disco'}}", "disco"},
            {"data/species/folk.json", "{'id':'folk','name':'Folk','people':'folk'}", "No people towns:folk"},
            {"data/people/folk.json", "{'id':'folk','name':'Folk','kind':'ghost'}", "ghost"},
            {"data/events/oar.json", "{'id':'oar','title':'Oar','body':'','spawn':{'on':'funeral'},'choices':[{'id':'a','label':'A'}]}", "funeral"},
        };
        for (String[] b : bad) {
            File dev = tmp.newFolder();
            try (var zip = new ZipOutputStream(Files.newOutputStream(dev.toPath().resolve("towns.ssmod")))) {
                for (String[] f : new String[][]{{"mod.json", "{'id':'towns','name':'Towns','version':'1.0.0','apiVersion':'0.2.0','side':'universal','platforms':['desktop','server']}"}, b}) {
                    zip.putNextEntry(new ZipEntry(f[0]));
                    zip.write(f[1].replace('\'', '"').getBytes(StandardCharsets.UTF_8));
                    zip.closeEntry();
                }
            }
            mm = new ModManager(new JvmModBackend(ModPlatform.DESKTOP, tmp.newFolder(), tmp.newFolder(), List.of(dev), null, null));
            mm.scanInstalledMods();
            ModContainer m = mm.discoveredMods().iterator().next();
            assertFalse(b[2], mm.activateMod(m, 1));
            assertTrue(m.statusMessage, m.statusMessage.contains(b[2]));
        }
    }

    /** whoever joined can look, but the host decides */
    @Test public void aGuestOnlyLooks() throws Exception {
        play(Civ.SP_TERRESTRIAL, 61, "on day(e) { }");
        c.res[Civ.CR] = c.res[Civ.METAL] = 1000;
        String was = c.save();
        SimHooks.tick(v, c, false);
        CityHandle city = empire().cities().get(0);
        OrderResult r = city.zoneDistricts(List.of("industry"));
        assertFalse(r.done());
        assertFalse(r.message().isEmpty());
        assertFalse(empire().colonies().get(0).foundCity(new MapPoint(20, 20)).done());
        assertEquals(was, c.save());
        assertTrue(city.lots().size() > 20);
    }

    /** a screen that isn't there opens nothing; the rest is in the desktop's tests */
    @Test public void noSuchPlace() throws Exception {
        play(Civ.SP_TERRESTRIAL, 61, "on day(e) { }");
        v.screen = 0;
        int was = v.civView.overlay;
        assertFalse(v.civView.map.visit(null, "Nowhere", null));
        assertFalse(v.civView.map.visit("Nowhere", "", null));
        assertFalse(v.civView.map.visit(null, "", "solarsim:telescope"));
        assertFalse(v.civView.map.visit(null, "", "towns:mill"));
        assertEquals(was, v.civView.overlay);
        assertTrue(v.civView.map.visit(null, null, null));
        assertTrue(v.civView.map.globe);
        assertTrue(v.civView.map.visit(null, empire().cities().get(1).name(), null));
        assertEquals(empire().cities().get(1).name(), v.civView.map.inside.name());
        c.homeColony().port = true;
        assertTrue(v.civView.map.visit(c.homeBody, "", "solarsim:spaceport"));
        assertEquals("solarsim:spaceport", v.civView.map.inside.chosen.extra.id);
        assertFalse("not in that one", v.civView.map.visit(null, empire().cities().get(1).name(), "solarsim:spaceport"));
    }
}
