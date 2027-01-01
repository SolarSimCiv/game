package net.notaglitch.SolarSim;

import static org.junit.Assert.*;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import java.io.File;
import java.nio.file.*;
import java.util.*;
import net.notaglitch.SolarSim.PeopleArt.Look;
import net.notaglitch.SolarSim.mods.*;
import net.notaglitch.solarsim.api.ModPlatform;
import org.junit.*;
import org.junit.rules.TemporaryFolder;

/** Who leads a civilization: people as text, their relatives, saves old and new, and people from mods. */
public class CommanderTest {
    @Rule public final TemporaryFolder tmp = new TemporaryFolder();
    private static final String MOD = "{'id':'folk','name':'Folk','version':'1.0.0','apiVersion':'0.2.0','side':'universal','platforms':['desktop','server']}";
    private static final String GEMS = "{'id':'folk:gems','name':'Gems','kind':'human','palettes':[{'skin':'#B8E6F2','belly':'#E6FAFF','mark':'#3898C8','hair':'#5C4CC4','eye':'#00E5FF','glow':'#64F4FF'}],"
            + "'clothes':{'space':{'tops':['armor'],'bottoms':['trousers'],'colors':['#18223C']}},"
            + "'parts':[{'slot':'head','shapes':[{'polygon':[-1.2,-2.8,0,-5,1,-2.8],'color':'glow'}]}],'named':[{'name':'Prism','oneIn':0,'palette':{'skin':'#EEF8FF','belly':'#FFFFFF','mark':'#00D4FF','hair':'#FFFFFF','eye':'#FF00FF','glow':'#FFFFFF'}}]}";
    private static final String BLOB = "{'id':'folk:blob','name':'Blobs','kind':'custom','palettes':[{'skin':'#40C060','belly':'#80E0A0','mark':'#207040','hair':'#205030','eye':'#FFFFFF','glow':'#A0FFC0'}],"
            + "'parts':[{'slot':'torso','replace':true,'shapes':[{'oval':[0,-5,4,5],'color':'skin'}]},{'slot':'head','replace':true,'shapes':[{'disc':[0,-1,2],'color':'belly'}]}]}";
    private static final java.awt.Graphics2D G = new java.awt.image.BufferedImage(1280, 720, java.awt.image.BufferedImage.TYPE_INT_ARGB).createGraphics();
    private ModManager old, mm;
    private String data;

    @Before public void setUp() {
        old = ModManager.get();
        data = System.getProperty("solarsim.data.dir");
    }

    @After public void tearDown() {
        ModPeople.coming(null);
        if (mm != null) mm.deactivateWorldMods();
        ModManager.install(old);
        if (data == null) System.clearProperty("solarsim.data.dir"); else System.setProperty("solarsim.data.dir", data);
    }

    private SimView view(Map<String, byte[]> mods, String save) throws Exception {
        File dev = tmp.newFolder(), dir = tmp.newFolder();
        for (var e : mods.entrySet()) Files.write(dev.toPath().resolve(e.getKey()), e.getValue());
        if (save != null) Files.write(dir.toPath().resolve("solarsim.properties"), older(save));
        System.setProperty("solarsim.data.dir", dir.getAbsolutePath());
        mm = new ModManager(new JvmModBackend(ModPlatform.DESKTOP, tmp.newFolder(), tmp.newFolder(), List.of(dev), null, null));
        ModManager.install(mm);
        mm.scanInstalledMods();
        SimView v = new SimView(new Context());
        v.desktopSetSize(1280, 720);
        v.refreshSlots();
        return v;
    }

    private byte[] older(String name) throws Exception {
        try (var in = getClass().getResourceAsStream("/older/" + name)) {
            assertNotNull(name, in);
            return in.readAllBytes();
        }
    }

    private static byte[] folk(String... files) throws Exception {
        String[] all = new String[files.length + 2];
        all[0] = "mod.json";
        all[1] = MOD.replace('\'', '"');
        for (int i = 0; i < files.length; i++) all[i + 2] = files[i].replace('\'', '"');
        return ModRulesTest.mod(all);
    }

    private static void draw(Look k) {
        for (int age : new int[]{0, 3, 8}) {
            k.age = age;
            String was = Looks.write(k);
            PeopleArt.person(new Canvas(G), new Paint(), k, 100, 200, 120, false, 0, 1.5f, 0, 1);
            PeopleArt.person(new Canvas(G), new Paint(), k, 100, 200, 120, true, 0.4f, 1.5f, 0.5f, 1);
            assertEquals("drawing changes nobody", was, Looks.write(k));
        }
    }

    // ---- as text

    @Test public void aLookSurvivesBeingText() {
        for (int kind = 0; kind < PeopleArt.KINDS.length; kind++) for (int i = 0; i < 400; i++) {
            Look k = PeopleArt.look(kind, -1, i, i * 31L, i % 9);
            String text = Looks.write("Ada " + i, k);
            Look back = Looks.read(text);
            assertNotNull(text, back);
            assertEquals("Ada " + i, Looks.nameOf(text));
            assertEquals(text, Looks.write("Ada " + i, back));
            assertEquals("a save keeps it as it is", text, Commander.clean(text));
        }
        for (Look k : new Look[]{PeopleArt.violet(8), PeopleArt.molly(8)}) assertEquals(Looks.write(k), Looks.write(Looks.read(Looks.write(k))));
    }

    @Test public void namesCannotBreakASave() {
        Look k = PeopleArt.look(0, -1, 1, 2, 8);
        for (String name : new String[]{"a|b", "tab\there", "line\nend\r\ncolony\t9", "x".repeat(500), "", "  ", "Zoë", "名前"}) {
            String t = Looks.write(name, k);
            assertFalse(name, t.contains("\t") || t.contains("\n") || t.contains("\r"));
            assertEquals(name, 1, t.chars().filter(c -> c == '|').count());
            assertTrue(Looks.nameOf(t).length() <= Looks.NAME);
            assertNotNull(Looks.read(t));
        }
    }

    @Test public void nonsenseIsRefusedOrDrawable() {
        for (String s : new String[]{null, "", "|", "=", "hello", "kind=frog;", "kind=99;", "kind=-1;", "x=".repeat(3000)}) {
            Look k = Looks.read(s);
            if (k != null) draw(k);
        }
        Random r = new Random(5);
        String[] numbers = {"0", "-1", "7", "99999", "-2147483648", "2147483647", "NaN", "Infinity", "-1e30", "1e-30", "true", "", "0.5"};
        int read = 0;
        for (int i = 0; i < 6000; i++) {
            String[] parts = Looks.write(PeopleArt.look(r.nextInt(PeopleArt.KINDS.length), -1, i, i, 8)).split(";");
            for (int n = 1 + r.nextInt(5); n > 0; n--) {
                int at = r.nextInt(parts.length);
                parts[at] = parts[at].substring(0, parts[at].indexOf('=') + 1) + numbers[r.nextInt(numbers.length)];
            }
            Look k = Looks.read(String.join(";", parts));
            if (k == null) continue;
            read++;
            if (i % 4 == 0) draw(k);
            assertEquals("put in order once and for all", Looks.write(k), Looks.write(Looks.read(Looks.write(k))));
        }
        assertTrue("some of it is still a person: " + read, read > 500);
    }

    // ---- relatives

    @Test public void relativesAreTheirSpeciesAndNobodySpecial() {
        List<Look> bosses = new ArrayList<>(List.of(PeopleArt.violet(8), PeopleArt.molly(8)));
        for (int kind = 0; kind < PeopleArt.KINDS.length; kind++) for (int i = 0; i < 12; i++) bosses.add(PeopleArt.look(kind, -1, i, i * 77L, 8));
        // Oli and Alu, wherever they turn up
        for (int sub = 0; sub < 2; sub++) { Look o = PeopleArt.look(sub == 0 ? PeopleArt.ANIMAL : PeopleArt.INSECT, 0, 3, 4, 8); if (sub == 0) o.oli = true; else o.alu = true; bosses.add(o); }
        for (Look boss : bosses) {
            Set<String> seen = new HashSet<>();
            for (int i = 0; i < 300; i++) {
                Look k = Kin.kin(boss, i, 8);
                assertEquals(boss.kind, k.kind);
                assertEquals(boss.sub, k.sub);
                assertFalse("only one of them", Kin.named(k));
                if (i < 60) seen.add(Looks.write(k));
                if (i % 50 == 0) draw(k);
                assertEquals(Looks.write(k), Looks.write(Kin.kin(boss, i, 8)));
            }
            assertTrue("they aren't copies: " + seen.size(), seen.size() > 50);
        }
    }

    @Test public void childrenTakeAfterBoth() {
        for (int i = 0; i < 1500; i++) {
            Look a = PeopleArt.look(i % PeopleArt.KINDS.length, -1, i, i, 8), b = PeopleArt.look(i / 8 % PeopleArt.KINDS.length, -1, i + 9, i + 5, 8), k = Kin.child(a, b, i, 8);
            assertFalse(Kin.named(k));
            assertTrue(k.kind == a.kind && k.sub == a.sub || k.kind == b.kind && k.sub == b.sub);
            assertNotNull(Looks.read(Looks.write(k)));
            if (i % 10 == 0) draw(k);
        }
    }

    // ---- mixed from anyone

    @Test public void mixedPeopleSurviveBeingText() {
        Random r = new Random(4);
        int longest = 0;
        for (int i = 0; i < 1500; i++) {
            int only = i % 4 - 1;
            Look k = Mixed.surprise(r, i % 9, only);
            assertTrue("the body decides", only < 0 || Commander.species(k) == only);
            String text = Looks.write("Ada", k);
            Look back = Looks.read(text);
            assertNotNull(text, back);
            assertEquals(text, Looks.write("Ada", back));
            assertEquals("a save keeps it as it is", text, Commander.clean(text));
            assertFalse(text, text.contains("\t") || text.contains("\n"));
            longest = Math.max(longest, text.length());
            if (i % 20 == 0) draw(k);
        }
        Look full = Mixed.surprise(r, 8, -1);
        full.stuck = null;
        for (int i = 0; i < PeopleArt.MixArt.MOST; i++) full.stuck = Mixed.with(full.stuck, new int[]{70, 5, -1800, -1600, 400, -180, 0xFFFFFF, 7});
        String text = Looks.write(full);
        assertEquals("as many parts as can be", text, Looks.write(Looks.read(text)));
        assertTrue(longest + " " + text.length(), Math.max(longest, text.length()) < Looks.LONGEST - 500);
    }

    @Test public void damagedMixedPeopleAreRefusedOrDrawable() {
        for (String s : new String[]{"kind=8;", "kind=8;of0=kind:8+sub:9;of1=kind:0;of4=kind:0;", "kind=8;of0=kind:0;of1=kind:8;of4=kind:0;", "kind=8;of0=kind:0;of1=kind:0;of4=kind:99;", "kind=8;of0=kind:0;of1=kind:0;"}) assertFalse(s, Looks.valid(s));
        Look newer = Looks.read("kind=8;of0=kind:0;of1=kind:0;of4=kind:0;stuck=9999,0,0,0,100,0,0,0;");
        assertNotNull(newer);
        assertNull("a part of a newer game is left out", newer.stuck);
        Random r = new Random(6);
        String[] bits = {"0", "-1", "7", "99999", "-2147483648", "NaN", "-1e30", "", ",", ";", "+", ":", "of0=", "kind:8", "stuck="};
        int read = 0;
        for (int i = 0; i < 6000; i++) {
            String s = Looks.write(Mixed.surprise(r, 8, -1));
            for (int n = 1 + r.nextInt(4); n > 0; n--) { int at = r.nextInt(s.length()), to = Math.min(s.length(), at + r.nextInt(8)); s = s.substring(0, at) + bits[r.nextInt(bits.length)] + s.substring(to); }
            Look k = Looks.read(s);
            if (k == null) continue;
            read++;
            if (i % 8 == 0) draw(k);
            assertEquals("put in order once and for all", Looks.write(k), Looks.write(Looks.read(Looks.write(k))));
        }
        assertTrue("some of it is still a person: " + read, read > 500);
    }

    @Test public void mixedFamiliesArePutTogetherAlike() {
        Random r = new Random(8);
        for (int i = 0; i < 60; i++) {
            Look boss = Mixed.surprise(r, 8, -1), other = Mixed.surprise(r, 8, -1);
            String before = Looks.write(boss);
            Set<String> seen = new HashSet<>();
            for (int j = 0; j < 40; j++) {
                Look k = Kin.kin(boss, j, 8);
                assertEquals(Commander.species(boss), Commander.species(k));
                for (int q = 0; q < k.of.length; q++) {
                    assertEquals("region " + q, boss.of[q] == null, k.of[q] == null);
                    if (k.of[q] != null) assertTrue(boss.of[q].kind == k.of[q].kind && boss.of[q].sub == k.of[q].sub && Objects.equals(boss.of[q].people, k.of[q].people));
                }
                seen.add(Looks.write(k));
                assertEquals(Looks.write(k), Looks.write(Kin.kin(boss, j, 8)));
            }
            assertTrue("they aren't copies: " + seen.size(), seen.size() > 35);
            for (Look b : new Look[]{other, PeopleArt.look(i % PeopleArt.KINDS.length, -1, i, i, 8)}) {
                Look child = Kin.child(boss, b, i, 3);
                for (int q = 0; q < child.of.length; q++) {
                    int at = q;
                    assertTrue("each region is one of theirs", java.util.stream.Stream.of(boss, b).filter(p -> p.of != null).anyMatch(p -> p.of[at] == null ? child.of[at] == null : child.of[at] != null && p.of[at].kind == child.of[at].kind && p.of[at].sub == child.of[at].sub));
                }
                assertTrue(Looks.valid(Looks.write(child)));
                draw(child);
                Look back = Kin.child(b, boss, i, 3);
                assertTrue(Looks.valid(Looks.write(back)));
                draw(back);
            }
            for (int age = 0; age < 9; age++) assertEquals(age, Kin.dressed(boss, age, 4).age);
            draw(Kin.aged(boss, 1));
            PeopleArt.suited(new Canvas(G), new Paint(), boss.copy(), 100, 200, 120, false, 0, 1.5f, 0, 1);
            assertEquals("nothing changes the one they come from", before, Looks.write(boss));
        }
    }

    @Test public void aGalaxyLedBySomeoneMixed() throws Exception {
        SimView v = view(Map.of(), null);
        String who = Looks.write("Patch", Mixed.surprise(new Random(3), 8, Civ.SP_AQUATIC));
        v.prefs().edit().putString("commander.last", who).commit();
        v.screen = 1;
        v.openCreate();
        v.createGalaxy();
        assertEquals("the body decides", Civ.SP_AQUATIC, v.civ.species);
        assertEquals(who, v.civ.commander);
        int slot = 1;
        v.saveGame();
        v.loadSlot(slot);
        assertEquals("kept in the save", who, v.civ.commander);
        assertEquals("Patch", Looks.nameOf(v.civ.commander));
        assertNotNull(Commander.of(v.civ).of);
    }

    // ---- saves

    private static void sameNumbers(Civ c, double day, double pop, double credits, double food, int species) {
        assertEquals(day, c.day, 1e-6);
        assertEquals(pop, c.colonies.get(0).pop, 1e-6);
        assertEquals(credits, c.res[Civ.CR], 1e-6);
        assertEquals(food, c.res[Civ.FOOD], 1e-6);
        assertEquals(species, c.species);
    }

    private void chosenOnce(SimView v) {
        Civ c = v.civ;
        assertEquals("nobody has decided", "", c.commander);
        Look born = Commander.of(c);
        assertEquals("but someone leads them", c.species, Commander.species(born.kind));
        String first = Looks.write(born);
        v.saveGame();
        v.loadSlot(1);
        assertEquals("the same person every time", first, Looks.write(Commander.of(v.civ)));
        assertTrue(v.canChooseCommander());
        v.chooseCommander();
        assertTrue(v.commanderView.open);
        v.commanderView.back();
        assertFalse(v.commanderView.open);
        assertTrue("going back decides nothing", v.canChooseCommander());
        v.chooseCommander();
        press(v, "Keep them");
        assertNotNull("asks first, as it is for good", v.prompt);
        v.prompt.ok();
        assertFalse(v.commanderView.open);
        assertFalse(v.civ.commander.isEmpty());
        assertFalse("only once", v.canChooseCommander());
        String now = v.civ.commander;
        v.loadSlot(1);
        assertEquals(now, v.civ.commander);
        assertFalse(v.canChooseCommander());
        v.chooseCommander();
        assertFalse(v.commanderView.open);
    }

    /** presses the last of the five buttons under the person, whatever it says */
    private static void press(SimView v, String what) {
        v.commanderView.draw(new Canvas(G), v.getWidth(), v.getHeight(), v.dp);
        assertTrue(what, v.commanderView.pressOkay());
    }

    @Test public void aSaveFromC88() throws Exception {
        SimView v = view(Map.of(), "save-0.8.8c8.8.properties");
        v.loadSlot(1);
        assertNotNull("" + v.toastText, v.civ);
        sameNumbers(v.civ, 60.0000000000013, 1218.686607719951, 730.6599326658016, 685.0857820996243, Civ.SP_AQUATIC);
        assertEquals("nothing to convert", -1, v.upgradeSlot);
        chosenOnce(v);
        assertEquals(PeopleArt.AQUATIC, Commander.of(v.civ).kind);
    }

    @Test public void aGroundworkSaveFromC88() throws Exception {
        SimView v = view(Map.of("groundwork-0.1.3.ssmod", older("groundwork-0.1.3.ssmod")), "save-0.8.8c8.8-groundwork-0.1.3.properties");
        v.loadSlot(1);
        assertNotNull("" + v.toastText, v.civ);
        sameNumbers(v.civ, 0, 650, 0, 61.22214998502376, Civ.SP_TERRESTRIAL);
        assertTrue(Homeland.on(v.civ));
        assertEquals(6.339692241098808, v.civ.modState.home.people, 1e-6);
        assertEquals("dressed for the Stone Age", 0, Commander.age(v.civ));
        chosenOnce(v);
    }

    @Test public void aNewGalaxyHasItsCommander() throws Exception {
        SimView v = view(Map.of(), null);
        for (int species = 0; species < Civ.NSPECIES; species++) {
            v.screen = 1;
            v.openCreate();
            v.cSpecies = species;
            String shown = v.createCommander();
            assertEquals("the same one until another is asked for", shown, v.createCommander());
            v.createGalaxy();
            assertEquals(species, v.civ.species);
            assertEquals("the one on the screen", shown, v.civ.commander);
            assertEquals(species, Commander.species(Looks.read(shown).kind));
            assertFalse(v.canChooseCommander());
            for (int i = 0; i < 100; i++) assertEquals(Commander.of(v.civ).kind, Commander.person(v.civ, i).kind);
        }
        // made by hand: the body decides the species
        String shark = Looks.write("Finn", PeopleArt.look(PeopleArt.AQUATIC, 1, 5, 6, 8));
        v.prefs().edit().putString("commander.last", shark).commit();
        v.screen = 1;
        v.openCreate();
        assertEquals(Civ.SP_AQUATIC, v.cSpecies);
        v.createGalaxy();
        assertEquals(shark, v.civ.commander);
        assertEquals("Finn", Commander.name(v.civ));
        int slot = v.prefs().getInt("lastSlot", 0);
        v.saveGame();
        if (slot > 0) { v.loadSlot(slot); assertEquals(shark, v.civ.commander); }
        // and a body can't lead another species
        v.screen = 1;
        v.openCreate();
        v.cSpecies = Civ.SP_ROBOTIC;
        v.createGalaxy();
        assertEquals(PeopleArt.ROBOT, Commander.of(v.civ).kind);
    }

    // ---- mods

    @Test public void peopleFromMods() throws Exception {
        SimView v = view(Map.of("folk.ssmod", folk("data/people/gems.json", GEMS, "data/people/blob.json", BLOB,
                "data/species/gem.json", "{'id':'folk:gem','name':'Gemborn','people':'folk:gems'}",
                "data/species/any.json", "{'id':'folk:any','name':'Anyone'}")), null);
        v.screen = 1;
        v.openCreate();
        assertEquals("the creator offers them before the galaxy is there", 2, ModPeople.all().size());
        v.cCustomSpecies = "folk:gem";
        Look k = Looks.read(v.createCommander());
        assertEquals("folk:gems", k.people);
        assertEquals(PeopleArt.HUMAN, k.kind);
        draw(k);
        String commander = v.createCommander();
        v.createGalaxy();
        assertEquals(commander, v.civ.commander);
        assertEquals("Gemborn", v.civ.speciesName());
        for (int i = 0; i < 50; i++) {
            Look p = Commander.person(v.civ, i);
            assertEquals("folk:gems", p.people);
            assertFalse(Kin.named(p));
            draw(p);
        }
        // a species that leaves it open takes any body
        String robot = Looks.write("Bolt", PeopleArt.look(PeopleArt.ROBOT, 0, 1, 2, 8));
        v.screen = 1;
        v.openCreate();
        v.cCustomSpecies = "folk:any";
        v.cCommander = robot;
        assertEquals(robot, v.createCommander());
        v.createGalaxy();
        assertEquals(robot, v.civ.commander);
        // someone with only the mod's own shapes, and one with a name
        for (var d : ModPeople.all()) for (int i = 0; i < 20; i++) {
            Look p = ModPeople.someone(d, i, 8);
            assertEquals(Looks.write(p), Looks.write(Looks.read(Looks.write(p))));
            draw(p);
        }
        Look prism = ModPeople.named(ModPeople.def("folk:gems"), 1, 3, 8);
        assertEquals(1, prism.visitor);
        assertTrue(Kin.named(prism));
        draw(prism);
        // the same person without the mod is still a person
        String had = Looks.write("Gem", ModPeople.someone(ModPeople.def("folk:gems"), 4, 8));
        mm.deactivateWorldMods();
        ModPeople.coming(null);
        assertNull(ModPeople.def("folk:gems"));
        draw(Looks.read(had));
    }

    /** eight crowns: everyone has one of them, keeps it as text, and gets it from a parent */
    @Test public void eachHasACrownOfTheirOwn() throws Exception {
        String crowns;
        try (var in = getClass().getResourceAsStream("/crystalline-crowns.json")) { crowns = new String(in.readAllBytes(), java.nio.charset.StandardCharsets.UTF_8).replace("antimatter_frontier:", "folk:"); }
        SimView v = view(Map.of("folk.ssmod", folk("data/people/crystalline.json", crowns, "data/people/gems.json", GEMS, "data/species/crystalline.json", "{'id':'folk:crystalline','name':'Crystalline','people':'folk:crystalline'}")), null);
        v.screen = 1;
        v.openCreate();
        v.cCustomSpecies = "folk:crystalline";
        v.createGalaxy();
        var d = ModPeople.def("folk:crystalline");
        var crown = d.variants().get(0);
        Look boss = Commander.of(v.civ);
        assertNotNull(boss.variants);
        assertTrue(v.civ.commander, v.civ.commander.contains("variants=" + boss.variants + ";"));
        int[] seen = new int[8], town = new int[8];
        for (int i = 0; i < 4000; i++) {
            Look k = ModPeople.someone(d, i, 8);
            assertEquals("always the same", k.variants, ModPeople.someone(d, i, 3).variants);
            seen[ModPeople.option(k, crown)]++;
            if (i < 1000) town[ModPeople.option(Commander.person(v.civ, i), crown)]++;
        }
        for (int i = 0; i < 8; i++) {
            assertTrue(Arrays.toString(seen), seen[i] > 400 && seen[i] < 600);
            assertTrue("in the towns too " + Arrays.toString(town), town[i] > 60);
        }
        // it is drawn: only that crown, and each with another shape
        Look k = ModPeople.someone(d, 5, 8);
        Set<Integer> parts = new HashSet<>();
        for (int i = 0; i < 8; i++) {
            ModPeople.choose(k, 0, i);
            assertEquals(i, ModPeople.option(k, crown));
            assertEquals(k.variants, Looks.copy(k).variants);
            var has = ModPeople.folk(k.people).parts(k);
            String mine = "crown." + crown.options().get(i).id();
            int own = 0;
            for (var p : has) if (p.variant != null) { assertEquals(mine, p.variant); own++; }
            assertTrue(own > 0);
            assertEquals(11 + own, has.length);
            draw(k);
            var image = new java.awt.image.BufferedImage(200, 300, java.awt.image.BufferedImage.TYPE_INT_ARGB);
            PeopleArt.person(new Canvas(image.createGraphics()), new Paint(), k, 100, 280, 200, false, 0, 0.5f, 0, 1);
            parts.add(Arrays.hashCode(image.getRGB(0, 0, 200, 300, null, 0, 200)));
        }
        assertEquals(8, parts.size());
        // from either parent, nobody else
        Look a = ModPeople.someone(d, 1, 8), b = ModPeople.someone(d, 2, 8), other = ModPeople.someone(ModPeople.def("folk:gems"), 1, 8);
        ModPeople.choose(a, 0, 2);
        ModPeople.choose(b, 0, 7);
        int fromA = 0;
        for (int i = 0; i < 400; i++) {
            int c = ModPeople.option(Kin.child(a, b, i, 8), crown);
            assertTrue("" + c, c == 2 || c == 7);
            if (c == 2) fromA++;
            assertEquals("the family's own people", 2, ModPeople.option(Kin.child(a, other, i, 8), crown));
            assertNull(Kin.child(other, a, i, 8).variants);
        }
        // they wear what their people wear
        var colors = d.clothes().get("space").colors();
        for (int i = 0; i < 100; i++) for (Look who : new Look[]{Commander.person(v.civ, i), Kin.child(a, b, i, 8)})
            assertTrue("clothes of their own", colors.contains(0xFF000000 | who.top) && colors.contains(0xFF000000 | who.legs));
        assertTrue("" + fromA, fromA > 140 && fromA < 260);
        assertEquals("in other clothes", a.variants, Kin.dressed(a, 2, 77).variants);
        assertEquals("when old", a.variants, Kin.aged(a, 1).variants);
        // a text from before, or from another version of the mod
        a.variants = null;
        assertEquals(0, ModPeople.option(a, crown));
        a.variants = "crown.gone,tail.long";
        assertEquals(0, ModPeople.option(a, crown));
        draw(a);
        a.variants = "crown.orbit";
        String text = Looks.write(a);
        for (String bad : new String[]{"", ".", "crown", "crown.", "Crown.orbit", "a.b.c", "crown.orbit,", ",crown.orbit", "a.a,a.a,a.a,a.a,a.a,a.a,a.a,a.a,a.a", "crown.abcdefghijklmnopqrstuvwxyz"}) {
            Look r = Looks.read(text.replace("crown.orbit", bad));
            assertNull(bad, r.variants);
            draw(r);
        }
        assertEquals("crown.orbit", Looks.read(text).variants);
        // peoples without variants are as they were
        for (int i = 0; i < 50; i++) assertFalse(Looks.write(ModPeople.someone(ModPeople.def("folk:gems"), i, 8)).contains("variants"));
    }

    @Test public void badPeopleAreRefusedWithAReason() throws Exception {
        String[][] bad = {
                {"Unknown kind", "data/people/a.json", "{'id':'folk:a','name':'A','kind':'dragon'}"},
                {"tops", "data/people/a.json", "{'id':'folk:a','name':'A','kind':'human','clothes':{'space':{'tops':['toga']}}}"},
                {"Foreign namespace", "data/people/a.json", "{'id':'other:a','name':'A','kind':'human'}"},
                {"can't be read", "data/people/a.json", "{'id':'folk:a','name':'A','kind':'human','named':[{'name':'Bob','look':'kind=frog'}]}"},
                {"people", "data/species/s.json", "{'id':'folk:s','name':'S','people':'folk:nobody'}"}};
        for (String[] b : bad) {
            view(Map.of("folk.ssmod", folk(b[1], b[2])), null);
            ModContainer c = mm.discoveredMods().iterator().next();
            assertFalse(b[2], mm.activateMod(c, 1));
            assertTrue(b[0] + " in: " + c.statusMessage, ("" + c.statusMessage).contains(b[0]));
            assertTrue("nothing of it stays", ModPeople.all().isEmpty());
        }
    }

}
