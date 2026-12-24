package net.notaglitch.SolarSim;

import static org.junit.Assert.*;

import android.content.Context;
import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.PrintStream;
import java.nio.file.*;
import java.util.List;
import java.util.Map;
import net.notaglitch.SolarSim.mods.ModManager;
import org.junit.*;
import org.junit.rules.TemporaryFolder;

/** A saved galaxy played twice from the same start: the same every day, unless something in it isn't deterministic. */
public class SimReplayTest {
    @Rule public final TemporaryFolder tmp = new TemporaryFolder();

    @Test public void aGalaxyPlaysTheSameTwiceAndAnUnpredictableModIsCaught() throws Exception {
        Path data = tmp.getRoot().toPath().resolve("data"), mods = Files.createDirectories(data.resolve("mods"));
        Files.copy(ModSimulationControlTest.archive(tmp.getRoot().toPath(), 1, Map.of()), mods.resolve("ctl.ssmod"));
        String was = System.getProperty("solarsim.data.dir");
        ModManager old = ModManager.get();
        int slot;
        try {
            System.setProperty("solarsim.data.dir", data.toString());
            ModManager.install(null);
            SimView v = new SimView(new Context());
            v.desktopSetSize(1280, 720);
            v.screen = 1;
            v.openCreate();
            v.cSeed = 1234;
            v.cStars = 120;
            v.cDirty = true;
            v.createGalaxy();
            v.saveGame();
            slot = v.currentSlot;
            v.prefs().edit().putInt("server.slot", slot).putString("server.password", "hush").commit();
        } finally {
            ModManager.install(old);
            if (was == null) System.clearProperty("solarsim.data.dir"); else System.setProperty("solarsim.data.dir", was);
        }
        File save = data.resolve(SimReplay.SAVE_FILE).toFile();
        byte[] before = Files.readAllBytes(save.toPath());

        SimReplay r = SimReplay.record(save, -1, mods.toFile(), 12, 6, List.of(new SimReplay.Command(3, "ctl_empire")));
        assertEquals(12, r.days());
        assertEquals(Map.of("ctl", "1.1.0"), r.mods());
        String json = r.toJson();
        assertFalse("nothing private in it", json.contains("hush"));
        int[] differs = new int[1];
        assertEquals("The same on all 12 days.", SimReplay.parse(json).check(mods.toFile(), differs));
        assertEquals(0, differs[0]);
        assertArrayEquals("the save isn't touched", before, Files.readAllBytes(save.toPath()));

        // chance the game doesn't know about, from the fifth day on
        SimReplay wild = SimReplay.record(save, slot, mods.toFile(), 8, 6, List.of(new SimReplay.Command(4.5, "ctl_wild")));
        String said = wild.check(mods.toFile(), differs);
        assertTrue(said, differs[0] == 5 || differs[0] == 6);
        // and a command that wasn't given
        SimReplay other = SimReplay.parse(json.replace("ctl_empire", "ctl_nothing"));
        other.check(mods.toFile(), differs);
        assertEquals(4, differs[0]);

        Path file = tmp.getRoot().toPath().resolve("r.json");
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        assertEquals(0, SimReplay.main(new String[]{"replay", "record", file.toString(), "--days", "2", "--at", "1", "ctl_empire"}, data, new PrintStream(out)));
        assertEquals(0, SimReplay.main(new String[]{"replay", "check", file.toString(), "--data", data.toString()}, data, new PrintStream(out)));
        assertTrue(out.toString().contains("The same on all 2 days."));
        assertEquals(2, SimReplay.main(new String[]{"replay", "check"}, data, new PrintStream(out)));
        assertSame(old, ModManager.get());
    }
}
