package net.notaglitch.SolarSim;

import static org.junit.Assert.*;

import android.content.Context;
import android.graphics.Canvas;
import android.view.MotionEvent;
import java.awt.image.BufferedImage;
import java.io.File;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Random;
import java.util.zip.ZipEntry;
import java.util.zip.ZipOutputStream;
import net.notaglitch.SolarSim.mods.GameContentRegistry.BuildingDef;
import net.notaglitch.SolarSim.mods.HomeState;
import net.notaglitch.SolarSim.mods.JvmModBackend;
import net.notaglitch.SolarSim.mods.ModCivState;
import net.notaglitch.SolarSim.mods.ModManager;
import org.junit.*;
import org.junit.rules.TemporaryFolder;

/** The planet map and the ages before space travel, with a small mod that has two of them, and another that waits for its age. */
public class AgesTest {
    @Rule public final TemporaryFolder tmp = new TemporaryFolder();
    private ModManager old;

    private static void put(ZipOutputStream zip, String name, String json) throws Exception {
        zip.putNextEntry(new ZipEntry(name));
        zip.write(json.replace('\'', '"').getBytes(StandardCharsets.UTF_8));
        zip.closeEntry();
    }

    private static String manifest(String id, String more) {
        return "{'id':'" + id + "','name':'" + id + "','version':'1.0.0','apiVersion':'0.2.0','side':'universal','platforms':['desktop','server','android','ios','wii']" + more + "}";
    }

    @Before public void setUp() throws Exception {
        Path dev = tmp.newFolder("dev").toPath();
        try (var zip = new ZipOutputStream(Files.newOutputStream(dev.resolve("dawn.ssmod")))) {
            put(zip, "mod.json", manifest("dawn", ""));
            put(zip, "data/ages/first.json", "{'id':'first','name':'First Age','description':'It all begins.','from':-9000,'to':-3000,'minutes':2,'accent':'#E0A060','goals':[{'type':'tech','target':'dawn:fire'},{'type':'people','amount':5}]}");
            put(zip, "data/ages/second.json", "{'id':'second','name':'Second Age','from':-3000,'to':500,'minutes':2,'goals':[{'type':'choice','target':'dawn:council'},{'type':'building','target':'dawn:great_work'}]}");
            put(zip, "data/gamemodes/dawn.json", "{'id':'dawn','name':'Dawn','home':{'ages':['first','second'],'people':4,'food':60,'materials':60,'countries':{'from':'second','least':3,'most':4,'names':['Aria','Bor','Cyra','Dorn','Esk']},'words':{'solarsim:aquatic':{'camp':'Reef Camp','stage1':'Reef camp'}}}}");
            put(zip, "data/techs/fire.json", "{'id':'fire','name':'Fire','scienceCost':6,'age':'first','home':{'food':0.1}}");
            put(zip, "data/techs/writing.json", "{'id':'writing','name':'Writing','scienceCost':12,'age':'second','prerequisites':['fire'],'home':{'knowledge':0.2}}");
            put(zip, "data/buildings/camp.json", "{'id':'camp','name':'Camp','maxLevel':5,'costs':{'solarsim:structurals':15},'map':{'ground':['home'],'settlement':true,'spacing':6}}");
            put(zip, "data/buildings/field.json", "{'id':'field','name':'Field','maxLevel':3,'costs':{'solarsim:structurals':8},'map':{'ground':['home'],'shape':'field','workers':1,'home':{'food':0.4},'size':1.2}}");
            put(zip, "data/buildings/harbor.json", "{'id':'harbor','name':'Harbor','costs':{'solarsim:structurals':8},'map':{'ground':['coast'],'shape':'harbor','workers':1,'home':{'wealth':0.3}}}");
            put(zip, "data/buildings/pyramid.json", "{'id':'pyramid','name':'Great Pyramid','costs':{'solarsim:structurals':10},'map':{'ground':['home'],'shape':'pyramid','size':3,'limit':1,'group':'great_work','age':'second','legacy':{'STRUCTURALS_INCOME_MULT':1.05}}}");
            put(zip, "data/buildings/steps.json", "{'id':'steps','name':'Step Pyramid','costs':{'solarsim:structurals':10},'map':{'ground':['home'],'shape':'steps','size':3,'limit':1,'group':'great_work','age':'second'}}");
            put(zip, "data/choices/council.json", "{'id':'council','group':'government','name':'Council','age':'first','home':{'stability':5}}");
            put(zip, "data/choices/king.json", "{'id':'king','group':'government','name':'King','age':'second','home':{'materials':0.1}}");
            put(zip, "data/events/storm.json", "{'id':'storm','title':'A storm','body':'It rains.','weight':1,'spawn':{'on':'day','chance':1,'repeatEvery':40,'conditions':[{'type':'age','target':'dawn:first'}]},'choices':[{'label':'Wait','outcomeText':'It passes.','effects':[{'type':'stability','amount':-5}]}]}");
        }
        try (var zip = new ZipOutputStream(Files.newOutputStream(dev.resolve("gems.ssmod")))) {
            put(zip, "mod.json", manifest("gems", ""));
            put(zip, "data/species/crystal.json", "{'id':'crystal','name':'Crystal','homeworld':'rocky','zoneFit':{'ocean':0.05,'land':0.3,'rock':1},'worldTypeFit':{'rocky':0.95,'ocean':0.1}}");
        }
        try (var zip = new ZipOutputStream(Files.newOutputStream(dev.resolve("later.ssmod")))) {
            put(zip, "mod.json", manifest("later", ",'startsAt':'orbital'"));
            put(zip, "data/techs/thing.json", "{'id':'thing','name':'Thing','scienceCost':1}");
            put(zip, "data/buildings/post.json", "{'id':'post','name':'Post','costs':{'solarsim:credits':1},'map':{'ground':['land','rock'],'shape':'tower','size':2}}");
        }
        old = ModManager.get();
        var mm = new ModManager(new JvmModBackend(net.notaglitch.solarsim.api.ModPlatform.DESKTOP, tmp.newFolder("mods"), tmp.newFolder("cache"), List.of(dev.toFile()), null, null));
        ModManager.install(mm);
        mm.scanInstalledMods();
    }

    @After public void tearDown() { ModManager.install(old); }

    private static SimView galaxy(int w, int h, int species, String mode) { return galaxy(w, h, species, mode, 4242); }

    private static SimView galaxy(int w, int h, int species, String mode, long seed) {
        SimView v = new SimView(new Context());
        v.desktopSetSize(w, h);
        v.screen = 1;
        v.openCreate();
        v.cSpecies = species;
        v.cName = "Ages";
        v.cType = 0;
        v.cStars = 200;
        v.cSeed = seed;
        v.cDirty = true; // the screen opened with a galaxy of its own
        v.cMode = mode;
        v.createGalaxy();
        assertNotNull(v.civ);
        return v;
    }

    private static void shot(SimView v, String name) throws Exception {
        int w = v.getWidth(), h = v.getHeight();
        BufferedImage img = new BufferedImage(w, h, BufferedImage.TYPE_INT_ARGB);
        for (int i = 0; i < 4; i++) { // the ground is painted once the view is still
            java.awt.Graphics2D g = img.createGraphics();
            g.setClip(0, 0, w, h);
            v.onDraw(new Canvas(g));
            g.dispose();
        }
        File f = new File("build/code-shots/ages-" + name + "-" + w + ".png");
        f.getParentFile().mkdirs();
        javax.imageio.ImageIO.write(img, "png", f);
    }

    private static BuildingDef def(String id) { return PlanetMap.def(id); }

    private static PlanetMap ground(SimView v) {
        PlanetMap m = PlanetMap.of(v.renderer, v.civView.find(v.civ.homeBody));
        Homeland.look(m);
        return m;
    }

    private static String build(SimView v, String id) {
        Body b = v.civView.find(v.civ.homeBody);
        PlanetMap m = ground(v);
        String at = v.civ.modState.home.place;
        String no = ModBuildings.mapBlock(v.civ, def(id), at);
        if (no != null) return no;
        var towns = Homeland.settlements(v.civ);
        double[] s = m.findSpot(v.civ, def(id), at, v.renderer, b, towns.isEmpty() ? 1 : towns.get(0).lon, towns.isEmpty() ? 0.3 : towns.get(0).lat, Math.PI);
        return s == null ? "no spot" : ModBuildings.place(v.civ, def(id), at, v.renderer, b, s[0], s[1]);
    }

    @Test public void fromTheFirstAgeToAUsualDayZero() throws Exception {
        SimView v = galaxy(1280, 720, Civ.SP_TERRESTRIAL, "dawn:dawn");
        SimView usual = galaxy(1280, 720, Civ.SP_TERRESTRIAL, "");
        Civ c = v.civ;
        assertTrue(Homeland.on(c));
        assertEquals(CivView.O_MAP, v.civView.overlay);
        assertEquals("the pages of the space ages are closed", true, Ages.locked(c, "later"));
        assertEquals("Opens in the Orbital Age", Ages.opens(c, "later"));
        assertNotNull(ModGameplay.researchBlock(c, tech("later:thing")));
        assertFalse(ModGameplay.techs(c).stream().anyMatch(t -> t.id().namespace().equals("later")));
        shot(v, "settle");
        PlanetMap m = ground(v);
        assertNull(build(v, "dawn:camp"));
        assertEquals("the first settlement costs nothing", 60, c.res[Homeland.MAT], 1e-9);
        assertNull(build(v, "dawn:field"));
        assertNotNull(build(v, "dawn:pyramid")); // of the next age
        for (int i = 0; i < 400 && c.modState.home.age == 0; i++) {
            Homeland.step(c, v.galaxy, m);
            if (ModGameplay.researchBlock(c, tech("dawn:fire")) == null) assertTrue(ModGameplay.research(c, tech("dawn:fire")));
        }
        assertEquals(1, c.modState.home.age);
        assertTrue("events came", c.modState.pendingEventId.equals("dawn:storm"));
        c.modState.pendingEventId = "";
        assertEquals(0, c.day, 0);
        for (int i = 0; i < 60; i++) Homeland.step(c, v.galaxy, m);
        int n = c.modState.home.countries.size();
        assertTrue("" + n, n >= 3 && n <= 4);
        shot(v, "map");
        v.civView.home.open(HomeView.BUILD);
        shot(v, "build");
        v.civView.home.open(HomeView.PEOPLE);
        shot(v, "people");
        v.civView.home.open(HomeView.COUNTRIES);
        shot(v, "countries");
        v.civView.home.open(HomeView.STORY);
        shot(v, "story");
        // saved in the middle, it goes on in exactly the same way
        String saved = c.modState.toJson();
        ModCivState again = ModCivState.fromJson(saved);
        assertEquals(saved, again.toJson());
        c.res[Homeland.MAT] = 100;
        assertNull(build(v, "dawn:pyramid"));
        assertEquals("You chose the Great Pyramid", build(v, "dawn:steps"));
        assertTrue(Homeland.choose(c, choice("dawn:council")));
        for (int i = 0; i < 30 && Homeland.on(c); i++) Homeland.step(c, v.galaxy, m);
        assertFalse(Homeland.on(c));
        assertArrayEquals("a usual start", usual.civ.res, c.res, 1e-9);
        assertEquals(0, c.day, 0);
        assertEquals("Builders of the Great Pyramid", c.modState.home.title);
        assertEquals(1.05, c.modState.modifiers.get("dawn:legacy").get("STRUCTURALS_INCOME_MULT"), 1e-9);
        assertTrue("still locked in the first space age", Ages.locked(c, "later"));
        v.civView.overlay = CivView.O_NONE;
        double day = c.day;
        for (int i = 0; i < 60; i++) v.tickSimulation();
        assertTrue("the usual game runs", c.day > day);
        assertEquals("what was built is still there", 3, PlanetMap.placed(c, c.modState.home.place).size());
        shot(v, "space");
        assertEquals("the mod is not in the way of others elsewhere", null, Ages.opens(usual.civ, "later"));
        assertFalse(ModGameplay.techs(usual.civ).stream().anyMatch(t -> t.id().namespace().equals("dawn")));
    }

    private static net.notaglitch.solarsim.api.registry.TechDef tech(String id) {
        return ModManager.get().registries().techs().get(net.notaglitch.solarsim.api.ModId.of(id)).orElseThrow();
    }
    private static net.notaglitch.solarsim.api.registry.ChoiceDef choice(String id) {
        return ModManager.get().registries().choices().get(net.notaglitch.solarsim.api.ModId.of(id)).orElseThrow();
    }

    @Test public void theFlatMapIsTheWorldAsItLooksFromSpace() {
        SimView v = new SimView(new Context());
        v.desktopSetSize(1280, 720);
        Random r = new Random(5);
        for (int type = 0; type < 12; type++) {
            if (!Civ.solid(type)) continue;
            Body b = new Body("W" + type, 0, 0, 0, 0, 1, 0xFF808080, false).type(type);
            b.seed = 99 + type * 7919L;
            PlanetMap m = PlanetMap.of(v.renderer, b);
            assertNotNull("type " + type, m);
            int w = 256, h = 128;
            int[] pix = new int[w * h];
            byte[] zones = new byte[w * h];
            v.renderer.bakeWindow(b, pix, zones, w, h, 0, 2 * Math.PI, -Math.PI / 2, Math.PI);
            int same = 0, all = 0;
            for (int i = 0; i < 4000; i++) {
                int x = r.nextInt(w), y = r.nextInt(h);
                double lon = (x + 0.5) * 2 * Math.PI / w, lat = -Math.PI / 2 + (y + 0.5) * Math.PI / h;
                all++;
                if (zones[y * w + x] == v.renderer.zoneAt(b, (float) lon, (float) lat)) same++;
                int at = m.regionAt(lon, lat);
                assertTrue(at >= 0 && at < PlanetMap.REGIONS);
                assertEquals("round the back", at, m.regionAt(lon + 2 * Math.PI, lat));
            }
            assertTrue("type " + type + ": " + same + " of " + all, same >= all * 0.999);
            for (int i = 0; i < PlanetMap.REGIONS; i++) assertTrue(m.next[i].length >= 3);
        }
    }

    @Test public void peoplesBuildWhereTheyLive() {
        for (int species : new int[]{Civ.SP_TERRESTRIAL, Civ.SP_AQUATIC, Civ.SP_ROBOTIC}) {
            SimView v = galaxy(1280, 720, species, "dawn:dawn");
            Civ c = v.civ;
            Body b = v.civView.find(c.homeBody);
            assertNull(build(v, "dawn:camp"));
            assertNull(build(v, "dawn:field"));
            for (var p : PlanetMap.placed(c, c.modState.home.place)) {
                assertTrue(species + " in zone " + p.zone, PlanetMap.livesOn(c, p.zone));
                assertEquals(p.zone, v.renderer.zoneAt(b, (float) p.lon, (float) p.lat));
                if (species == Civ.SP_AQUATIC) assertEquals(Civ.Z_OCEAN, p.zone);
                if (species == Civ.SP_TERRESTRIAL) assertNotEquals(Civ.Z_OCEAN, p.zone);
            }
            PlanetMap m = ground(v);
            Random r = new Random(1);
            int bad = 0;
            for (int i = 0; i < 2000; i++) {
                double lon = r.nextDouble() * 6.28, lat = Math.asin(r.nextDouble() * 1.9 - 0.95);
                String no = m.block(c, def("dawn:camp"), c.modState.home.place, v.renderer, b, lon, lat);
                if (!PlanetMap.livesOn(c, v.renderer.zoneAt(b, (float) lon, (float) lat))) {
                    assertNotNull(no);
                    bad++;
                }
            }
            if (species != Civ.SP_ROBOTIC) assertTrue(bad > 50);
        }
    }

    /** a species from a mod: it plays the ages on bare rock, and others of its kind live on worlds that fit them */
    @Test public void aModsSpeciesLivesOnRock() {
        SimView v = new SimView(new Context());
        v.desktopSetSize(1280, 720);
        v.screen = 1;
        v.openCreate();
        v.cCustomSpecies = "gems:crystal";
        v.cType = 0;
        v.cStars = 200;
        v.cSeed = 4242;
        v.cDirty = true;
        v.cMode = "dawn:dawn";
        v.createGalaxy();
        Civ c = v.civ;
        assertEquals("Crystal", c.speciesName());
        assertNull(build(v, "dawn:camp"));
        assertNull(build(v, "dawn:field"));
        for (var p : PlanetMap.placed(c, c.modState.home.place)) assertEquals(Civ.Z_ROCK, p.zone);
        int found = 0;
        for (int seed = 1; seed <= 6; seed++) {
            Galaxy g = new Galaxy("T", seed, 1, 330, 50, 1);
            Civ x = Civ.found(0, g.systems.get(0).name, "Home", 3, Civ.SP_TERRESTRIAL);
            x.nativesOn = true;
            Natives.place(x, g);
            for (Natives.People n : x.natives) if (n.species.equals("gems:crystal")) {
                found++;
                assertTrue("on " + n.ptype, Natives.rises(x, n.species, n.ptype));
                assertEquals("rocky", net.notaglitch.solarsim.api.registry.WorldGenDef.WORLDS.get(n.ptype));
            }
        }
        assertTrue("some in six galaxies", found > 0);
    }

    @Test public void placingByTouchLandsWhereItWasTouched() throws Exception {
        for (int[] size : new int[][]{{1280, 720}, {720, 1280}, {640, 360}}) {
            SimView v = galaxy(size[0], size[1], Civ.SP_TERRESTRIAL, "dawn:dawn");
            shot(v, "begin");
            PlanetMapView map = v.civView.map;
            map.globe = false;
            assertNotNull(map.placing);
            map.find();
            double lon = map.atLon, lat = map.atLat;
            shot(v, "ghost");
            float x = map.x(lon), y = map.y(lat);
            assertEquals(lon, map.lonAt(x), 1e-4);
            assertEquals(lat, map.latAt(y), 1e-4);
            for (int action : new int[]{MotionEvent.ACTION_DOWN, MotionEvent.ACTION_UP}) v.onTouchEvent(MotionEvent.obtain(0, 0, action, x, y, 0));
            var here = PlanetMap.placed(v.civ, map.place);
            assertEquals(1, here.size());
            assertEquals(lon, here.get(0).lon, 1e-5);
            assertEquals(lat, here.get(0).lat, 1e-5);
            assertNull(map.placing);
            v.civ.modState.home.people = 20;
            here.get(0).level = 3;
            v.civ.res[Homeland.MAT] = 300;
            for (String id : new String[]{"dawn:field", "dawn:field", "dawn:harbor"}) assertNull(build(v, id));
            shot(v, "placed");
            map.pan(30000, 0); // round the world and more
            map.zoomAt(3, 100, 100);
            ModCivState back = ModCivState.fromJson(v.civ.modState.toJson());
            assertEquals(here.get(0).lon, back.placed.get(map.place).get(0).lon, 0);
            assertTrue(back.home.owner[here.get(0).region] == 0);
            // every button of the bars is on the screen, and the menu can be reached
            v.onDraw(new Canvas(new BufferedImage(size[0], size[1], BufferedImage.TYPE_INT_ARGB).createGraphics()));
            for (int i = 0; i < v.uiN; i++) assertTrue(v.ui.get(i).label + " " + v.ui.get(i).r, v.ui.get(i).r.right <= size[0] + 1 && v.ui.get(i).r.bottom <= size[1] + 1 && v.ui.get(i).r.left >= -1);
            map.zoomAt(1 / 3f, 100, 100);
            map.show(here.get(0).lon, here.get(0).lat, 0);
            shot(v, "beside");
            map.globe = true;
            shot(v, "globe");
        }
    }

    @Test public void theSameSeedAndChoicesGiveTheSameResult() {
        for (int seed = 1; seed <= 4; seed++) {
            String[] end = new String[2];
            for (int run = 0; run < 2; run++) {
                SimView v = galaxy(1280, 720, seed % 3, "dawn:dawn", seed);
                assertEquals(seed, v.galaxy.seed);
                assertNull(build(v, "dawn:camp"));
                v.civ.modState.home.people = 20;
                v.civ.modState.home.age = 1;
                PlanetMap m = ground(v);
                for (int i = 0; i < 900; i++) {
                    if (run == 1 && i == 450) { // saved and loaded on the way
                        v.civ.modState.home = net.notaglitch.SolarSim.mods.ModCivState.fromJson(v.civ.modState.toJson()).home;
                    }
                    Homeland.step(v.civ, v.galaxy, m);
                }
                end[run] = v.civ.homeBody + v.civ.modState.toJson() + java.util.Arrays.toString(v.civ.res);
            }
            assertEquals("seed " + seed, end[0], end[1]);
        }
    }

    @Test public void plagueRevolutionAndWarNeverEndTheGame() {
        for (int seed = 0; seed < 12; seed++) {
            SimView v = galaxy(1280, 720, seed % 3, "dawn:dawn", 100 + seed);
            Civ c = v.civ;
            PlanetMap m = ground(v);
            assertNull(build(v, "dawn:camp"));
            HomeState h = c.modState.home;
            h.age = 1;
            h.random = seed;
            Random r = new Random(seed);
            for (int i = 0; i < 3000; i++) {
                Homeland.step(c, v.galaxy, m);
                if (i % 400 == 50) Homeland.plagueComes(c, 1);
                if (i % 700 == 300 && !h.revolt) Homeland.revolution(c);
                if (i % 500 == 200) Homeland.provoke(c, m);
                if (h.revolt && r.nextInt(50) == 0) for (var d : Homeland.options(c, "government")) if (Homeland.choose(c, d)) break;
                assertTrue(h.people >= 1.5 && Double.isFinite(h.people));
                assertTrue(Homeland.regions(h, 0) >= 1);
                assertTrue(h.stability >= 0 && h.stability <= 100);
                for (double x : c.res) assertTrue(Double.isFinite(x) && x >= 0);
            }
            assertFalse(Homeland.settlements(c).isEmpty());
            assertEquals("the capital is never lost", 0, h.owner[Homeland.settlements(c).get(0).region]);
        }
    }

    @Test public void aControllerCanDoItAll() throws Exception {
        SimView v = galaxy(1280, 720, Civ.SP_TERRESTRIAL, "dawn:dawn");
        v.pad.connect(1, "xboxseries", "Test pad");
        v.controls.mode = Controls.PAD;
        shot(v, "pad");
        assertEquals(Controls.IN_MAP, v.pad.where());
        double lon = v.civView.map.lon;
        v.pc.pan(200, 0);
        assertTrue(v.civView.map.lon != lon);
        for (int i = 0; i < 3 && PlanetMap.placed(v.civ, v.civView.map.place).isEmpty(); i++) { // the first press may go to the nearest good place
            v.pad.button(1, Controls.A, true);
            v.pad.button(1, Controls.A, false);
            shot(v, "pad");
        }
        assertEquals(1, PlanetMap.placed(v.civ, v.civView.map.place).size());
        assertTrue(v.pc.run(Controls.Act.EMPIRE));
        assertEquals(CivView.O_HOME, v.civView.overlay);
        assertEquals(Controls.IN_MENU, v.pad.where());
        assertTrue(v.pc.run(Controls.Act.NEXT_TAB));
        assertEquals(HomeView.STORY, v.civView.home.tab);
        v.onBack();
        for (int i = 0; i < 3; i++) v.tickSimulation();
        assertEquals("back on the map", CivView.O_MAP, v.civView.overlay);
        v.openGalaxy();
        assertFalse("nobody can go there yet", v.galaxyOpen);
        v.onBack();
        assertTrue("then the pause menu", v.gamePauseMenu);
    }

    @Test public void peoplesHaveTheirOwnWords() {
        SimView sea = galaxy(1280, 720, Civ.SP_AQUATIC, "dawn:dawn");
        assertNull(build(sea, "dawn:camp"));
        Homeland.step(sea.civ, sea.galaxy, ground(sea));
        assertEquals("Reef Camp", Ages.word(def("dawn:camp")));
        assertEquals("Reef camp", Ages.stage(1));
        assertEquals("Village", Ages.stage(2));
        SimView land = galaxy(1280, 720, Civ.SP_TERRESTRIAL, "dawn:dawn");
        assertNull(build(land, "dawn:camp"));
        Homeland.step(land.civ, land.galaxy, ground(land));
        assertEquals("Camp", Ages.word(def("dawn:camp")));
        assertEquals("build a great work", GameModes.text(new net.notaglitch.solarsim.api.registry.GameModeDef.Condition("building", 0, net.notaglitch.solarsim.api.ModId.of("dawn:great_work"))));
    }

    @Test public void everySettlementHasItsOwnName() {
        SimView v = galaxy(1280, 720, Civ.SP_TERRESTRIAL, "dawn:dawn");
        assertNull(build(v, "dawn:camp"));
        var here = PlanetMap.placed(v.civ, v.civ.modState.home.place);
        String first = here.get(0).name;
        java.util.HashSet<String> names = new java.util.HashSet<>(List.of(first));
        for (int i = 0; i < 12; i++) {
            var p = new ModCivState.Placed();
            p.type = "dawn:camp";
            p.name = ModBuildings.settlementName(v.civ, v.civ.modState.home.place, first);
            assertTrue(p.name, names.add(p.name));
            here.add(p);
        }
        assertEquals("New " + first, here.get(1).name);
    }

    @Test public void theMapOpensForMods() throws Exception {
        SimView v = galaxy(1280, 720, Civ.SP_TERRESTRIAL, "");
        Civ c = v.civ;
        assertEquals(CivView.O_NONE, v.civView.overlay);
        assertTrue(v.civView.map.open(null));
        assertFalse(v.civView.map.open("Nowhere"));
        c.res[Civ.CR] = 1000;
        assertTrue(v.civView.map.open(null));
        v.civView.map.startPlacing(def("later:post"));
        v.civView.map.find();
        shot(v, "mod-place");
        v.civView.map.build();
        assertEquals(1, PlanetMap.placed(c, v.civView.map.place).size());
        shot(v, "mod-map");
        assertTrue(v.civView.onBack() || v.civView.overlay == CivView.O_MAP);
        while (v.civView.overlay != CivView.O_NONE) assertTrue(v.civView.onBack());
        for (int i = 0; i < 40; i++) v.tickSimulation();
        v.zoom *= 300 / v.screenRadius(v.selected);
        for (int i = 0; i < 40; i++) v.tickSimulation();
        shot(v, "mod-space");
    }

    // ---------------------------------------------------------------- hosted by a player

    private static final class Guest {
        final java.util.concurrent.ConcurrentLinkedQueue<Runnable> posted = new java.util.concurrent.ConcurrentLinkedQueue<>();
        final SimView sim = new SimView(new Context() {
            @Override public android.content.SharedPreferences getSharedPreferences(String name, int mode) { return android.content.FileSharedPreferences.open("ages-guest-" + name); }
        });
    }

    private static boolean run(SimView host, Guest guest, long ms, java.util.function.BooleanSupplier until) throws Exception {
        for (long end = System.currentTimeMillis() + ms; System.currentTimeMillis() < end; Thread.sleep(8)) {
            for (Runnable r; (r = guest.posted.poll()) != null; ) r.run();
            host.tickSimulation();
            guest.sim.tickSimulation();
            if (guest.sim.vsSetup) {
                guest.sim.vsSpawnFriend = "";
                guest.sim.startVsCivilization();
            }
            if (until.getAsBoolean()) return true;
        }
        return until.getAsBoolean();
    }

    /** as startHosting does, without this machine's network */
    private static Guest join(SimView host, String mode) throws Exception {
        Net.HostOptions o = new Net.HostOptions();
        o.lan = false;
        o.mode = mode;
        String relay = Net.relayAddr;
        Net.relayAddr = "";
        Net n;
        try { n = Net.startHost("Host", "Ages", o); } finally { Net.relayAddr = relay; }
        host.coop = new Coop(host, n);
        host.paused = false;
        Guest g = new Guest();
        g.sim.poster = g.posted::add;
        g.sim.desktopSetSize(1280, 720);
        Net.Found f = new Net.Found();
        f.addr = java.net.InetAddress.getLoopbackAddress();
        f.port = n.server.getLocalPort();
        f.name = "Ages";
        f.hostName = "Host";
        g.sim.joinFound(f);
        assertTrue("joined", run(host, g, 20000, () -> g.sim.coop != null && g.sim.coop.started && g.sim.civ != null && Homeland.on(g.sim.civ)));
        return g;
    }

    private static void settleAsGuest(SimView v) {
        Body b = v.civView.find(v.civ.homeBody);
        String at = v.civ.modState.home.place;
        double[] s = PlanetMap.of(v.renderer, b).findSpot(v.civ, def("dawn:camp"), at, v.renderer, b, 1, 0.3, Math.PI);
        assertNull(v.civView.placeBuilding(def("dawn:camp"), at, b, s[0], s[1]));
    }

    /** everything the two ages ask for */
    private static void ready(SimView v) {
        Civ c = v.civ;
        c.modState.unlockedTechs.add("dawn:fire");
        PlanetMap m = ground(v);
        for (int i = 0; i < 400 && c.modState.home.age == 0; i++) Homeland.step(c, v.galaxy, m);
        assertEquals(1, c.modState.home.age);
        c.res[Homeland.MAT] = 100;
        assertNull(build(v, "dawn:pyramid"));
        assertTrue(Homeland.choose(c, choice("dawn:council")));
    }

    @Test public void aPlayerHostsTheAgesInCoop() throws Exception {
        SimView v = galaxy(1280, 720, Civ.SP_TERRESTRIAL, "dawn:dawn");
        assertNull(build(v, "dawn:camp"));
        Guest g = join(v, "coop");
        try {
            assertTrue("the guest sees what is there", run(v, g, 10000, () -> Homeland.settlements(g.sim.civ).size() == 1));
            assertEquals("on the map", CivView.O_MAP, g.sim.civView.overlay);
            shot(g.sim, "guest-map");
            g.sim.civView.home.open(HomeView.PEOPLE);
            shot(g.sim, "guest-people");
            double army = v.civ.modState.home.army;
            g.sim.civView.order("train");
            run(v, g, 1500, () -> v.civ.modState.home.army != army || !g.sim.toastText.isEmpty());
            ready(v);
            assertTrue("both reach space", run(v, g, 20000, () -> !Homeland.on(v.civ) && !Homeland.on(g.sim.civ) && g.sim.civ.day > 0));
            assertEquals(CivView.O_NONE, g.sim.civView.overlay);
            shot(g.sim, "guest-space");
        } finally {
            g.sim.leaveCoop();
            v.leaveCoop();
        }
    }

    @Test public void aPlayerHostsTheAgesInVersus() throws Exception {
        SimView v = galaxy(1280, 720, Civ.SP_TERRESTRIAL, "dawn:dawn");
        assertNull(build(v, "dawn:camp"));
        Guest g = join(v, "vs");
        try {
            assertNotEquals("a world of their own", v.civ.homeSys, g.sim.civ.homeSys);
            assertTrue(Homeland.settlements(g.sim.civ).isEmpty());
            shot(g.sim, "guest-settle");
            settleAsGuest(g.sim);
            assertTrue("their people settle", run(v, g, 10000, () -> Homeland.settlements(g.sim.civ).size() == 1 && g.sim.civ.modState.home.time > 1));
            assertEquals("not the host's", 1, Homeland.settlements(v.civ).size());
            assertEquals(0, v.civ.day, 0);
            VsGame vs = v.coop.vsGame;
            VsGame.Profile p = null;
            for (VsGame.Profile x : vs.profiles.values()) if (!x.token.equals(VsGame.HOST)) p = x;
            Homeland.toSpace(p.civ);
            vs.reached(p);
            assertTrue("the guest is in space", run(v, g, 20000, () -> !Homeland.on(g.sim.civ) && g.sim.civ.day > 0.3));
            assertTrue("the host isn't", Homeland.on(v.civ));
            double day = v.civ.day, time = v.civ.modState.home.time;
            assertTrue("but the galaxy's days go by", day > 0);
            run(v, g, 1500, () -> false);
            assertTrue(v.civ.day > day && v.civ.modState.home.time > time);
            assertEquals("and the map stays open", CivView.O_MAP, v.civView.overlay);
            assertFalse(vs.declareWar(g.sim.coop.net.myId, 0, false));
            shot(v, "host-behind");
            ready(v);
            assertTrue("now the host too", run(v, g, 20000, () -> !Homeland.on(v.civ)));
            double at = v.civ.day;
            assertTrue("at the present day", at >= day);
            assertTrue(run(v, g, 10000, () -> v.civ.day > at));
            assertTrue(vs.declareWar(g.sim.coop.net.myId, 0, false));
        } finally {
            g.sim.leaveCoop();
            v.leaveCoop();
        }
    }
}
