package net.notaglitch.SolarSim;

import static org.junit.Assert.*;

import android.graphics.Canvas;
import java.io.File;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.List;
import java.util.zip.*;
import net.notaglitch.SolarSim.mods.*;
import org.junit.Test;

/** The Empire panel's mod rows, drawn and pressed: a building is built, an override is approved and revoked. */
public class ModEmpirePanelTest {
    private static final int W = 1280, H = 720;

    /** draws the panel at each scroll position until a button says this, and presses it */
    private static void press(SimView v, String label, String shot) throws Exception {
        for (int page = 0; page < 60; page++) {
            v.civView.scroll = page * 200;
            v.ui.clear();
            v.uiN = 0;
            var img = new java.awt.image.BufferedImage(W, H, java.awt.image.BufferedImage.TYPE_INT_ARGB);
            var g = img.createGraphics();
            try { v.civView.drawOverlay(new Canvas(g), W, H); } finally { g.dispose(); }
            for (int i = 0; i < v.uiN; i++) {
                var b = v.ui.get(i);
                if (!label.equals(b.label) || b.r.top < 120 || b.r.bottom > H - 20) continue;
                var f = new File("build/code-shots/" + shot + ".png");
                f.getParentFile().mkdirs();
                javax.imageio.ImageIO.write(img, "png", f);
                v.civView.onUi(b.id);
                return;
            }
        }
        fail("no \"" + label + "\" button");
    }

    @Test public void buildApproveAndRevokeFromThePanel() throws Exception {
        var dir = Files.createTempDirectory("mod-empire");
        var dev = Files.createDirectories(dir.resolve("dev"));
        String[] files = {"mod.json", "{\"id\":\"works\",\"name\":\"Works\",\"version\":\"1.0.0\",\"apiVersion\":\"0.1.0\",\"side\":\"universal\",\"platforms\":[\"desktop\"]}",
                "data/buildings/smelter.json", "{\"id\":\"works:smelter\",\"name\":\"Orbital Smelter\",\"description\":\"Turns power into structurals.\",\"costs\":{\"solarsim:credits\":40},"
                + "\"upkeep\":{\"solarsim:credits\":1},\"dailyProduction\":{\"solarsim:structurals\":2},\"maxLevel\":3}",
                "data/overrides/warship/warship.json", "{\"target\":\"solarsim:warship\",\"properties\":{\"creditsCost\":7}}"};
        try (var zip = new ZipOutputStream(Files.newOutputStream(dev.resolve("works.ssmod")))) {
            for (int i = 0; i < files.length; i += 2) {
                zip.putNextEntry(new ZipEntry(files[i]));
                zip.write(files[i + 1].getBytes(StandardCharsets.UTF_8));
                zip.closeEntry();
            }
        }
        var previous = ModManager.get();
        var mm = new ModManager(new JvmModBackend(net.notaglitch.solarsim.api.ModPlatform.DESKTOP, Files.createDirectories(dir.resolve("mods")).toFile(),
                dir.resolve("cache").toFile(), List.of(dev.toFile()), null, null));
        ModManager.install(mm);
        try {
            mm.scanInstalledMods();
            assertTrue(mm.activateForWorldSlot(1).isEmpty());
            var v = new SimView(new android.content.Context());
            v.desktopSetSize(W, H);
            v.civ = Civ.found(0, "Sol", "Earth", 10, Civ.SP_TERRESTRIAL);
            v.civView.civ = v.civ;
            v.civ.res[Civ.CR] = 500;
            v.civView.overlay = CivView.O_EMPIRE;
            press(v, "Build", "mod-buildings");
            assertEquals(1, ModBuildings.level(v.civ, ModBuildings.definitions().get(0), v.civ.colonies.get(0)));
            assertEquals(460, v.civ.res[Civ.CR], 1e-9);
            press(v, "Upgrade", "mod-buildings-2");
            assertEquals(380, v.civ.res[Civ.CR], 1e-9);
            assertEquals(War.SHIP_CR, War.shipCr(v.civ), 0);
            press(v, "Approve", "mod-overrides");
            assertEquals(7, War.shipCr(v.civ), 0);
            press(v, "Revoke", "mod-overrides-2");
            assertEquals(War.SHIP_CR, War.shipCr(v.civ), 0);
        } finally {
            ModManager.install(previous);
        }
    }
}
