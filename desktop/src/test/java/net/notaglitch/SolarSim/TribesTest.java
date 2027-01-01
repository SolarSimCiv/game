package net.notaglitch.SolarSim;

import static org.junit.Assert.*;

import android.content.Context;
import android.graphics.Canvas;
import java.awt.image.BufferedImage;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.zip.ZipEntry;
import java.util.zip.ZipOutputStream;
import net.notaglitch.SolarSim.mods.HomeState;
import net.notaglitch.SolarSim.mods.JvmModBackend;
import net.notaglitch.SolarSim.mods.ModCivState;
import net.notaglitch.SolarSim.mods.ModManager;
import net.notaglitch.solarsim.api.ModId;
import net.notaglitch.solarsim.api.registry.TechDef;
import org.junit.*;
import org.junit.rules.TemporaryFolder;

/** Other tribes before space travel: contact, how they show on the map, choices that need a technology, shared ages and shown technologies. */
public class TribesTest {
    @Rule public final TemporaryFolder tmp = new TemporaryFolder();
    private ModManager old;
    private SimView v;
    private Civ c;
    private HomeState h;
    private PlanetMap m;

    private static void put(ZipOutputStream zip, String name, String json) throws Exception {
        zip.putNextEntry(new ZipEntry(name));
        zip.write(json.replace('\'', '"').getBytes(StandardCharsets.UTF_8));
        zip.closeEntry();
    }

    @Before public void setUp() throws Exception {
        Path dev = tmp.newFolder("dev").toPath();
        try (var zip = new ZipOutputStream(Files.newOutputStream(dev.resolve("dawn.ssmod")))) {
            put(zip, "mod.json", "{'id':'dawn','name':'dawn','version':'1.0.0','apiVersion':'0.2.0','side':'universal','platforms':['desktop','server']}");
            put(zip, "data/ages/first.json", "{'id':'first','name':'First Age','from':-9000,'to':-3000,'minutes':2,'goals':[{'type':'people','amount':1000}]}");
            put(zip, "data/ages/second.json", "{'id':'second','name':'Second Age','from':-3000,'to':500,'minutes':2,'goals':[{'type':'people','amount':1000}]}");
            put(zip, "data/gamemodes/dawn.json", "{'id':'dawn','name':'Dawn','home':{'ages':['first','second'],'people':4,'food':600,'materials':600,'tribes':{'count':3,'names':['Red Hand','River Folk','Salt Folk']}}}");
            put(zip, "data/techs/spears.json", "{'id':'spears','name':'Spears','scienceCost':10,'age':'first'}");
            put(zip, "data/techs/knots.json", "{'id':'knots','name':'Knots','scienceCost':20,'age':'first'}");
            put(zip, "data/techs/writing.json", "{'id':'writing','name':'Writing','scienceCost':12,'age':'second'}");
            put(zip, "data/buildings/camp.json", "{'id':'camp','name':'Camp','maxLevel':5,'costs':{'solarsim:structurals':1},'map':{'ground':['home'],'settlement':true,'spacing':6}}");
            put(zip, "data/events/strangers.json", "{'id':'strangers','title':'Strangers','body':'They wave.','spawn':{'on':'day','chance':0,'conditions':[{'type':'tribe_unmet'}]},'choices':["
                    + "{'label':'Wave back','outcomeText':'The {tribe} smile.','effects':[{'type':'meet_tribe'},{'type':'tech_hint','target':'knots','amount':0.4},{'type':'tribe_attitude','amount':20}]},"
                    + "{'label':'Show them your spears','outcomeText':'They leave.','requires':'spears','effects':[{'type':'meet_tribe'},{'type':'tribe_attitude','amount':-60}]}]}");
            put(zip, "data/events/ask.json", "{'id':'ask','title':'The {tribe} Ask','spawn':{'on':'day','chance':0,'conditions':[{'type':'tribe_behind'}]},'choices':[{'label':'Teach the {tribe}','outcomeText':'They learn.','effects':[{'type':'share_ages'},{'type':'tech_hint','amount':0.5}]}]}");
        }
        old = ModManager.get();
        var mm = new ModManager(new JvmModBackend(net.notaglitch.solarsim.api.ModPlatform.DESKTOP, tmp.newFolder("mods"), tmp.newFolder("cache"), List.of(dev.toFile()), null, null));
        ModManager.install(mm);
        mm.scanInstalledMods();
        v = new SimView(new Context());
        v.desktopSetSize(1280, 720);
        v.screen = 1;
        v.openCreate();
        v.cSpecies = Civ.SP_TERRESTRIAL;
        v.cName = "Dawn";
        v.cType = 0;
        v.cStars = 200;
        v.cSeed = 41;
        v.cDirty = true;
        v.cMode = "dawn:dawn";
        v.createGalaxy();
        c = v.civ;
        h = c.modState.home;
        Body home = v.civView.find(c.homeBody);
        m = PlanetMap.of(v.renderer, home);
        Homeland.look(m);
        var camp = PlanetMap.def("dawn:camp");
        double[] s = m.findSpot(c, camp, h.place, v.renderer, home, 1, 0.3, Math.PI);
        assertNull(ModBuildings.place(c, camp, h.place, v.renderer, home, s[0], s[1]));
        Homeland.step(c, v.galaxy, m);
    }

    @After public void tearDown() { ModManager.install(old); }

    private void event(String id) {
        c.modState.pendingEventId = "dawn:" + id;
        Homeland.speaks(c, ModGameplay.pendingEvent(c));
    }

    private static TechDef tech(String id) { return ModGameplay.techs().stream().filter(t -> t.id().equals(ModId.of("dawn:" + id))).findFirst().orElseThrow(); }

    private String events() { return String.join("\n", c.events); }

    private int[] picture() {
        BufferedImage img = new BufferedImage(1280, 720, BufferedImage.TYPE_INT_ARGB);
        for (int i = 0; i < 6; i++) {
            var g = img.createGraphics();
            g.setClip(0, 0, 1280, 720);
            v.onDraw(new Canvas(g));
            g.dispose();
        }
        return img.getRGB(0, 0, 1280, 720, null, 0, 1280);
    }

    @Test public void theyAreOnTheMapOnceTheyAreMet() {
        assertEquals(3, h.tribes.size());
        for (var t : h.tribes) {
            assertFalse(t.met);
            assertEquals(-1, h.owner[t.seat]);
        }
        assertTrue(HomeView.alone(h));
        CivView w = v.civView;
        w.homeFrame();
        var t = h.tribes.get(0);
        w.map.globe = false;
        w.map.zoomAt(2, 640, 360);
        w.map.show(m.lon[t.seat], m.lat[t.seat], 0);
        int[] before = picture();
        event("strangers");
        assertTrue(ModOrders.give(v, c, ModOrders.line("event", "dawn:strangers", 0)).done);
        assertTrue(events(), events().contains("First contact with the " + t.name));
        assertTrue(t.met);
        assertFalse(HomeView.alone(h));
        int[] after = picture();
        int changed = 0;
        for (int y = 260; y < 460; y++) for (int x = 540; x < 740; x++) if (before[y * 1280 + x] != after[y * 1280 + x]) changed++;
        assertTrue("their settlements show: " + changed, changed > 300);
        // as many settlements as a native people of that age has, the first in the middle of their land
        float[] at = w.tribeSites(v.civView.find(c.homeBody), m, h, t);
        assertEquals(6, at.length);
        assertEquals(t.seat, m.regionAt(at[0], at[1]));
        // tapped, they are who the card is about
        w.map.region = -1;
        w.map.tap(640, 357);
        assertEquals(t.seat, w.map.region);
        w.map.globe = true;
        picture();
        w.map.globe = false;
        w.home.talk(0);
        picture();
        assertEquals("The " + t.name + " live here", Homeland.placeBlock(c, PlanetMap.def("dawn:camp"), h.place, t.seat));
    }

    @Test public void yourOwnLandMakesContactToo() {
        var t = h.tribes.get(1);
        h.owner[m.next[t.seat][0]] = 0;
        for (int i = 0; i < 6; i++) Homeland.step(c, v.galaxy, m);
        assertTrue(t.met);
        assertTrue(events(), events().contains("Your people have found the " + t.name));
        assertEquals(-1, h.owner[t.seat]);
        event("strangers"); // the next event is about somebody else
        assertNotEquals(1, h.speaker);
    }

    @Test public void aChoiceWaitsForItsTechnology() {
        event("strangers");
        var e = ModGameplay.pendingEvent(c);
        assertEquals("Requires Spears", ModGameplay.choiceBlock(c, e.choices().get(1)));
        var no = ModOrders.give(v, c, ModOrders.line("event", "dawn:strangers", 1));
        assertFalse(no.done);
        assertEquals("Requires Spears", no.text);
        assertFalse(h.tribes.get(0).met);
        c.modState.unlockedTechs.add("dawn:spears");
        double mood = h.tribes.get(0).mood;
        assertTrue(ModOrders.give(v, c, ModOrders.line("event", "dawn:strangers", 1)).done);
        assertEquals(mood - 60, h.tribes.get(0).mood, 1e-9);
        assertNotNull(Homeland.deal(c, h.tribes.get(0), "trade"));
    }

    @Test public void whatTheyShowYouCostsLess() {
        event("strangers");
        String told = ModOrders.give(v, c, ModOrders.line("event", "dawn:strangers", 0)).text;
        assertEquals("The " + h.tribes.get(0).name + " smile.", told);
        assertTrue(events(), events().contains("have shown your people Knots: learning it costs 40% less"));
        assertEquals(12, ModGameplay.cost(c, tech("knots")), 1e-9);
        assertEquals(10, ModGameplay.cost(c, tech("spears")), 1e-9);
        assertEquals("12 knowledge instead of 20", ModGameplay.costText(c, tech("knots")));
        c.res[Civ.SCI] = 11.9;
        assertEquals("Not enough knowledge", ModGameplay.researchBlock(c, tech("knots")));
        c.res[Civ.SCI] = 13;
        assertTrue(ModGameplay.research(c, tech("knots")));
        assertEquals(1, c.res[Civ.SCI], 1e-9);
    }

    @Test public void agesAreSharedOnceTheyAsk() {
        event("strangers");
        ModOrders.give(v, c, ModOrders.line("event", "dawn:strangers", 0));
        var t = h.tribes.get(0);
        assertFalse("in the first age there is nothing to teach", Homeland.met(h, "tribe_behind", 0));
        h.age = 1;
        assertEquals("First Age", Homeland.ageName(c, t));
        assertEquals("They haven't asked to learn from you", Homeland.deal(c, t, "share"));
        assertTrue(Homeland.met(h, "tribe_behind", 0));
        event("ask");
        assertEquals("The " + t.name + " Ask", Homeland.told(c, ModGameplay.pendingEvent(c).title()));
        assertTrue(t.asked);
        assertTrue(ModOrders.give(v, c, ModOrders.line("event", "dawn:ask", 0)).done);
        assertTrue(t.shares);
        assertEquals("Second Age", Homeland.ageName(c, t));
        assertEquals("one of the two they could learn now, at half price", 1, List.of("spears", "writing").stream().filter(x -> ModGameplay.saved(c, tech(x)) == 0.5).count());
        assertEquals("They go through the ages with you", Homeland.deal(c, t, "share"));
    }

    @Test public void theyTradeAndAllyAsNativePeoplesDo() {
        event("strangers");
        ModOrders.give(v, c, ModOrders.line("event", "dawn:strangers", 0));
        var t = h.tribes.get(0);
        double wealth = Homeland.sums(c).knowledge;
        assertFalse(ModOrders.give(v, c, ModOrders.line("tribe", 0, "ally")).done);
        assertTrue(ModOrders.give(v, c, ModOrders.line("tribe", 0, "trade")).done);
        assertTrue(Homeland.sums(c).knowledge > wealth);
        t.mood = 50;
        assertTrue(ModOrders.give(v, c, ModOrders.line("tribe", 0, "ally")).done);
        assertEquals(Natives.ALLY, t.status);
        double food = c.res[Civ.FOOD] = 100;
        assertTrue(ModOrders.give(v, c, ModOrders.line("tribe", 0, "gift")).done);
        assertTrue(c.res[Civ.FOOD] < food);
        assertFalse(ModOrders.give(v, c, ModOrders.line("tribe", 7, "gift")).done);
        assertFalse("nobody has met them", ModOrders.give(v, c, ModOrders.line("tribe", 1, "gift")).done);
        t.mood = -5;
        Homeland.step(c, v.galaxy, m);
        assertEquals("the alliance is over", Natives.NEUTRAL, t.status);
    }

    @Test public void allOfItIsSaved() {
        event("strangers");
        ModOrders.give(v, c, ModOrders.line("event", "dawn:strangers", 0));
        Homeland.deal(c, h.tribes.get(0), "trade");
        ModCivState back = ModCivState.fromJson(c.modState.toJson());
        assertEquals(c.modState.toJson(), back.toJson());
        assertEquals(3, back.home.tribes.size());
        assertEquals(0.4, back.home.shown.get("dawn:knots"), 0);
        // a galaxy from before there were tribes: they are found places, and whoever has been here is known
        var root = net.notaglitch.solarsim.api.json.ModJson.parseObject(c.modState.toJson());
        @SuppressWarnings("unchecked") var home = (java.util.Map<String, Object>) root.get("home");
        for (String k : new String[]{"tribes", "peopled", "speaker", "shown"}) home.remove(k);
        c.modState.load(net.notaglitch.solarsim.api.json.ModJson.stringify(root));
        assertTrue(c.modState.home.tribes.isEmpty());
        Homeland.step(c, v.galaxy, m);
        assertEquals(3, c.modState.home.tribes.size());
        assertTrue(c.modState.home.tribes.get(0).met);
        assertFalse(c.modState.home.tribes.get(1).met);
    }
}
