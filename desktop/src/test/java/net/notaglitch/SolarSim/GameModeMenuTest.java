package net.notaglitch.SolarSim;

import static org.junit.Assert.*;

import android.content.Context;
import android.graphics.Canvas;
import java.nio.charset.StandardCharsets;
import java.nio.file.*;
import java.util.List;
import java.util.zip.*;
import net.notaglitch.SolarSim.mods.*;
import org.junit.*;
import org.junit.rules.TemporaryFolder;

/** The game mode row of New Galaxy, from a mod that is only data, on wide, tall and small screens. */
public class GameModeMenuTest {
    @Rule public final TemporaryFolder tmp = new TemporaryFolder();
    private ModManager old;

    @Before public void setUp() throws Exception {
        Path dev = tmp.newFolder("dev").toPath();
        try (var zip = new ZipOutputStream(Files.newOutputStream(dev.resolve("modes.ssmod")))) {
            zip.putNextEntry(new ZipEntry("mod.json"));
            zip.write("{\"id\":\"modes\",\"name\":\"Modes\",\"version\":\"1.0.0\",\"apiVersion\":\"0.1.0\",\"side\":\"universal\",\"platforms\":[\"desktop\",\"server\",\"android\",\"ios\",\"wii\"]}".getBytes(StandardCharsets.UTF_8));
            zip.closeEntry();
            zip.putNextEntry(new ZipEntry("data/gamemodes/last_stand.json"));
            zip.write(("{\"id\":\"modes:last_stand\",\"name\":\"Last stand\",\"description\":\"Hold out for a year with what you have.\",\"setup\":{\"stars\":120,\"rivals\":false},"
                    + "\"start\":{\"warships\":7},\"rules\":{\"off\":[\"market\"]},\"victory\":[{\"type\":\"day\",\"amount\":365}],\"defeat\":[{\"type\":\"home_lost\"}]}").getBytes(StandardCharsets.UTF_8));
            zip.closeEntry();
        }
        old = ModManager.get();
        var mm = new ModManager(new JvmModBackend(net.notaglitch.solarsim.api.ModPlatform.DESKTOP, tmp.newFolder("mods"), tmp.newFolder("cache"), List.of(dev.toFile()), null, null));
        ModManager.install(mm);
        mm.scanInstalledMods();
    }

    @After public void tearDown() { ModManager.install(old); }

    @Test public void theRowFitsAndTheGalaxyPlaysTheMode() throws Exception {
        for (int[] size : new int[][]{{1280, 720}, {720, 1280}, {640, 360}}) {
            SimView v = new SimView(new Context());
            v.desktopSetSize(size[0], size[1]);
            v.screen = 1;
            v.openCreate();
            v.onScreenUi(SimView.U_C_MODE_NEXT);
            assertEquals("modes:last_stand", v.cMode);
            java.awt.image.BufferedImage img = new java.awt.image.BufferedImage(size[0], size[1], java.awt.image.BufferedImage.TYPE_INT_ARGB);
            java.awt.Graphics2D g = img.createGraphics();
            v.onDraw(new Canvas(g));
            g.dispose();
            java.io.File f = new java.io.File("build/code-shots/game-mode-" + size[0] + ".png");
            f.getParentFile().mkdirs();
            javax.imageio.ImageIO.write(img, "png", f);
            v.buildCreateUi();
            int seen = 0;
            for (int i = 0; i < v.uiN; i++) {
                SimView.Btn b = v.ui.get(i);
                assertTrue(b.label + " ends on screen", b.r.bottom <= size[1] + 0.5f);
                if (b.id == SimView.U_C_MODE_NEXT || b.id == SimView.U_C_MODE_PREV) seen++;
            }
            assertEquals(2, seen);
            if (size[0] != 1280) continue;
            v.createGalaxy();
            assertEquals(7, v.civ.fleet, 0);
            assertTrue(GameModes.off(v.civ, "market"));
            v.civ.day = 400;
            assertTrue(GameModes.victory(v.civ));
        }
    }
}
