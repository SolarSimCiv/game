package net.notaglitch.SolarSim;

import static org.junit.Assert.*;

import java.io.ByteArrayOutputStream;
import java.io.File;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.ArrayList;
import java.util.List;
import java.util.zip.ZipEntry;
import java.util.zip.ZipOutputStream;
import net.notaglitch.SolarSim.mods.JvmModBackend;
import net.notaglitch.SolarSim.mods.ModContainer;
import net.notaglitch.SolarSim.mods.ModManager;
import net.notaglitch.solarsim.api.ModPlatform;
import org.junit.Rule;
import org.junit.Test;
import org.junit.rules.TemporaryFolder;

/** A mod made only of data/ files really changes a game, the same way on every platform. */
public class ModRulesTest {
    @Rule public final TemporaryFolder tmp = new TemporaryFolder();

    static byte[] mod(String... files) throws Exception {
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        try (ZipOutputStream zip = new ZipOutputStream(out)) {
            for (int i = 0; i < files.length; i += 2) {
                zip.putNextEntry(new ZipEntry(files[i]));
                zip.write(files[i + 1].getBytes(StandardCharsets.UTF_8));
                zip.closeEntry();
            }
        }
        return out.toByteArray();
    }

    static byte[] richMod() throws Exception {
        return mod("mod.json", "{\"id\":\"rich\",\"name\":\"Rich\",\"version\":\"1.0.0\",\"apiVersion\":\"0.1.0\",\"side\":\"universal\","
                        + "\"platforms\":[\"android\",\"desktop\",\"server\",\"ios\",\"tvos\",\"xbox\",\"vita\",\"wii\"]}",
                "data/resources/ore.json", "{\"id\":\"rich:ore\",\"name\":\"Ore\",\"startingAmount\":3,\"defaultDailyPerColony\":0.5}",
                "data/techs/boom.json", "{\"id\":\"rich:boom\",\"name\":\"Boom\",\"scienceCost\":10,\"modifiers\":{\"CREDITS_INCOME_MULT\":2}}",
                "data/rules/pay.json", "{\"id\":\"rich:pay\",\"trigger\":\"day_elapsed\",\"condition\":{\"everyDays\":5},\"actions\":["
                        + "{\"type\":\"add_resource\",\"targetId\":\"solarsim:credits\",\"amount\":100},{\"type\":\"toast\",\"message\":\"paid\"}]}",
                "data/rules/robots.json", "{\"id\":\"rich:robots\",\"trigger\":\"day_elapsed\",\"condition\":{\"speciesId\":\"robotic\"},\"actions\":["
                        + "{\"type\":\"toast\",\"message\":\"beep\"}]}",
                "data/rules/start.json", "{\"id\":\"rich:start\",\"trigger\":\"galaxy_loaded\",\"actions\":["
                        + "{\"type\":\"add_modifier\",\"modifierKey\":\"CRAFT_COST_MULT\",\"amount\":0.5},{\"type\":\"unlock_tech\",\"targetId\":\"boom\"},"
                        + "{\"type\":\"broadcast\",\"message\":\"hello all\"}]}");
    }

    private ModManager manager(String name) throws Exception {
        File dir = tmp.newFolder(name);
        Files.write(dir.toPath().resolve("rich.ssmod"), richMod());
        ModManager mm = new ModManager(new JvmModBackend(ModPlatform.SERVER, dir, tmp.newFolder(name + "-cache"), List.of(), null, null));
        for (ModContainer c : mm.scanInstalledMods()) assertTrue(c.statusMessage, mm.activateMod(c, 1));
        return mm;
    }

    @Test
    public void rulesChangeTheGame() throws Exception {
        ModManager mm = manager("host");
        Civ civ = Civ.found(0, "Sol", "Earth", 10, Civ.SP_TERRESTRIAL);
        double ship = civ.kindCost(Civ.K_STATION)[Civ.CR], credits = civ.crMulNow();
        civ.modState.vanilla = civ.res;
        mm.initializeCustomResources(civ.modState);
        assertEquals(Double.valueOf(3), civ.modState.customResources.get("rich:ore"));

        List<String> toasts = new ArrayList<>(), all = new ArrayList<>();
        mm.fireRuleTrigger("galaxy_loaded", 0, null, null, "solarsim:terrestrial", civ.modState, true, toasts::add, all::add);
        mm.refreshEffects(civ.modState, civ.fx, true);
        assertEquals(List.of("hello all"), all);
        assertEquals(Math.round(ship * 0.5), civ.kindCost(Civ.K_STATION)[Civ.CR], 1e-9);
        assertEquals("an unlocked technology's own modifiers count", credits * 2, civ.crMulNow(), 1e-9);

        ModWatch watch = new ModWatch();
        watch.reset(civ);
        double before = civ.res[Civ.CR];
        civ.day += 11.5; // several days at once, as at high speed
        List<String> seen = new ArrayList<>();
        watch.poll(civ, (trigger, day, tech, craft, species) -> {
            seen.add(trigger + day);
            mm.fireRuleTrigger(trigger, day, tech, craft, species, civ.modState, true, toasts::add, all::add);
        });
        assertEquals(11, seen.size());
        assertEquals("days 5 and 10 pay", before + 200, civ.res[Civ.CR], 1e-9);
        assertEquals(List.of("paid", "paid"), toasts);

        // what a joiner is told gives them the same numbers, and their copy of the mod changes nothing by itself
        Civ joined = Civ.found(0, "Sol", "Earth", 10, Civ.SP_TERRESTRIAL);
        joined.modState.load(mm.stateForClients(civ.modState));
        mm.refreshEffects(joined.modState, joined.fx, false);
        assertEquals(civ.crMulNow(), joined.crMulNow(), 1e-9);
        double theirs = joined.res[Civ.CR];
        mm.fireRuleTrigger("day_elapsed", 5, null, null, "solarsim:terrestrial", joined.modState, false, toasts::add, all::add);
        assertEquals(theirs, joined.res[Civ.CR], 0);

        // switched off: the save may remember it, the game doesn't feel it
        mm.deactivateMod("rich");
        mm.refreshEffects(civ.modState, civ.fx, true);
        assertEquals(credits, civ.crMulNow(), 1e-9);
    }

    @Test
    public void watchSeesResearchColoniesAndCraft() {
        Civ civ = Civ.found(0, "Sol", "Earth", 10, Civ.SP_ROBOTIC);
        ModWatch watch = new ModWatch();
        List<String> seen = new ArrayList<>();
        ModWatch.Sink sink = (trigger, day, tech, craft, species) -> seen.add(trigger + " " + tech + " " + craft + " " + species);
        watch.poll(civ, sink);
        watch.poll(civ, sink);
        assertTrue("what a galaxy starts with isn't news: " + seen, seen.isEmpty());
        civ.tech[Civ.T_REUSABLE] = true;
        Civ.CraftRec k = new Civ.CraftRec();
        k.kind = Civ.K_LAB;
        civ.crafts.add(k);
        Civ.Colony c = new Civ.Colony();
        c.sys = 0;
        c.body = "Mars";
        civ.colonies.add(c);
        watch.poll(civ, sink);
        watch.poll(civ, sink);
        assertEquals(3, seen.size());
        assertTrue(seen.get(0), seen.get(0).startsWith("tech_researched solarsim:"));
        assertTrue(seen.contains("craft_launched null solarsim:lab solarsim:robotic"));
        assertTrue(seen.contains("colony_founded null null solarsim:robotic"));
        java.util.HashSet<String> ids = new java.util.HashSet<>();
        for (Civ.Tech t : Civ.TECHS) assertTrue("two technologies share " + ModWatch.techId(t.id), ids.add(ModWatch.techId(t.id)));
    }
}
