package net.notaglitch.SolarSim;

import android.graphics.Canvas;
import android.graphics.RectF;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import net.notaglitch.SolarSim.mods.ModManager;
import net.notaglitch.SolarSim.mods.ModRegistryClient;
import net.notaglitch.SolarSim.mods.ModsUi;
import org.junit.Test;
import static org.junit.Assert.*;

/** The Mods screen and a server's question about its mods, on a window and on a narrow phone. */
public class ModsUiTest {
    private static void draw(ModsUi ui, int w, int h, float dp, String name) throws Exception {
        java.awt.image.BufferedImage img = new java.awt.image.BufferedImage(w, h, java.awt.image.BufferedImage.TYPE_INT_ARGB);
        java.awt.Graphics2D g = img.createGraphics();
        ui.draw(new Canvas(g), w, h, dp);
        g.dispose();
        java.io.File f = new java.io.File("build/code-shots/" + name + ".png");
        f.getParentFile().mkdirs();
        javax.imageio.ImageIO.write(img, "png", f);
        List<RectF> all = ui.targets();
        for (int i = 0; i < all.size(); i++) {
            RectF r = all.get(i);
            assertTrue(name + ": on screen", r.left >= 0 && r.top >= 0 && r.right <= w && r.bottom <= h);
            for (int k = 0; k < i; k++) assertFalse(name + ": buttons overlap", RectF.intersects(r, all.get(k)));
        }
    }

    private static List<ModManager.OfferedMod> offers(int n) throws Exception {
        org.json.JSONArray a = new org.json.JSONArray();
        for (int i = 0; i < n; i++) a.put(new org.json.JSONObject().put("id", "mod" + i).put("name", "A mod with quite a long name, number " + i)
                .put("version", "1.0." + i).put("sha256", "00").put("size", 2048).put("signed", false).put("fingerprint", ""));
        return net.notaglitch.SolarSim.mods.ModPushSession.parseOffersJson(a.toString());
    }

    @Test public void goingBackFromAServersQuestionSaysNo() throws Exception {
        for (int[] size : new int[][]{{1280, 720}, {360, 740}}) {
            int[] said = new int[2];
            ModsUi ui = new ModsUi();
            List<ModManager.OfferedMod> offers = offers(20);
            assertEquals(20, offers.size());
            ui.openConsentDialog("Server", offers, () -> said[0]++, () -> said[1]++);
            draw(ui, size[0], size[1], 1f, "mods-consent-" + size[0]);
            ui.close();
            assertFalse(ui.open);
            assertArrayEquals(new int[]{0, 1}, said);
        }
    }

    @Test public void everyModFoundOnlineCanBeReached() throws Exception {
        for (int[] size : new int[][]{{1280, 720}, {360, 740}, {740, 360}}) {
            ModsUi ui = new ModsUi();
            ui.openManager(null);
            ui.browseOnline = true;
            List<ModRegistryClient.RemoteMod> found = new ArrayList<>();
            for (int i = 0; i < 23; i++) found.add(remote(i));
            ui.onlineResults = found;
            Set<Integer> pages = new HashSet<>();
            int rows = 0;
            for (int page = 0; page < 30; page++) {
                draw(ui, size[0], size[1], 1f, "mods-online-" + size[0] + "-" + page);
                List<RectF> t = ui.targets();
                // Close, the two page buttons and five tabs; the rest is one for each mod
                int here = t.size() - 8;
                rows += here;
                pages.add(page);
                RectF next = null;
                for (RectF r : t) if (Math.abs(r.width() - 36f) < 0.5f && (next == null || r.left > next.left)) next = r;
                assertNotNull("buttons for more pages", next);
                if (rows >= found.size()) break;
                ui.onTap(next.centerX(), next.centerY());
            }
            assertEquals("every mod on one of the pages", found.size(), rows);
            assertTrue(pages.size() > 1);
        }
    }

    private static ModRegistryClient.RemoteMod remote(int i) throws Exception {
        java.lang.reflect.Constructor<?> c = ModRegistryClient.RemoteMod.class.getDeclaredConstructors()[0];
        Object[] args = new Object[c.getParameterCount()];
        Class<?>[] types = c.getParameterTypes();
        for (int k = 0; k < args.length; k++) {
            args[k] = types[k] == String.class ? "a fairly long text for mod " + i : types[k] == boolean.class ? (Object) false
                    : types[k] == int.class ? (Object) i : types[k] == long.class ? (Object) (long) i : types[k] == List.class ? List.of("desktop") : null;
        }
        return (ModRegistryClient.RemoteMod) c.newInstance(args);
    }
}
