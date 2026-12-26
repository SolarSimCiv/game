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

    @Test public void installedModSpeciesCanBeSelectedInNewGalaxyMenu() throws Exception {
        java.nio.file.Path tmp=java.nio.file.Files.createTempDirectory("solarsim-species-ui");
        java.io.File mods=tmp.resolve("mods").toFile(),dev=tmp.resolve("dev").toFile();
        mods.mkdirs();dev.mkdirs();
        java.nio.file.Files.copy(java.nio.file.Path.of("../server/src/test/resources/antimatter_frontier.ssmod"),
                dev.toPath().resolve("frontier.ssmod"));
        var previous=ModManager.get();
        var mm=new ModManager(new net.notaglitch.SolarSim.mods.JvmModBackend(
                net.notaglitch.solarsim.api.ModPlatform.DESKTOP,mods,tmp.resolve("cache").toFile(),List.of(dev),null,null));
        ModManager.install(mm);
        try {
            SimView v=new SimView(new android.content.Context());
            v.desktopSetSize(1280,720);v.screen=1;v.openCreate();
            for(int n=0;n<Civ.NSPECIES+1&&!v.createSpeciesName().equals("Crystalline");n++)
                v.onScreenUi(SimView.U_C_SPEC_NEXT);
            assertEquals("Crystalline",v.createSpeciesName());
            v.buildCreateUi();
            boolean shown=false;
            for(int i=0;i<v.uiN;i++)if("Crystalline".equals(v.ui.get(i).label))shown=true;
            assertTrue("Crystalline appears in the actual creation UI",shown);
            v.onScreenUi(SimView.U_C_SPEC_NEXT);
            assertNotEquals("Crystalline",v.createSpeciesName());
        } finally {ModManager.install(previous);}
    }
    @Test public void antimatterTechnologyCanBeResearchedFromAtlas() throws Exception {
        java.nio.file.Path tmp=java.nio.file.Files.createTempDirectory("solarsim-mod-atlas");
        java.io.File mods=tmp.resolve("mods").toFile(),dev=tmp.resolve("dev").toFile();mods.mkdirs();dev.mkdirs();
        java.nio.file.Files.copy(java.nio.file.Path.of("../server/src/test/resources/antimatter_frontier.ssmod"),dev.toPath().resolve("frontier.ssmod"));
        var previous=ModManager.get();
        var mm=new ModManager(new net.notaglitch.SolarSim.mods.JvmModBackend(net.notaglitch.solarsim.api.ModPlatform.DESKTOP,mods,tmp.resolve("cache").toFile(),List.of(dev),null,null));
        ModManager.install(mm);
        try {
            mm.scanInstalledMods();assertTrue(mm.activateForWorldSlot(1).isEmpty());
            SimView v=new SimView(new android.content.Context());v.desktopSetSize(1280,720);
            v.civ=Civ.found(0,"Sol","Earth",10,Civ.SP_TERRESTRIAL);v.civView.civ=v.civ;
            v.civ.tech[Civ.AGE_TECH[1]]=true;v.civ.tech[Civ.AGE_TECH[2]]=true;v.civ.res[Civ.SCI]=200;
            var atlas=v.civView.techTree;var image=new java.awt.image.BufferedImage(1280,720,java.awt.image.BufferedImage.TYPE_INT_ARGB);
            var g=image.createGraphics();try {
                atlas.draw(new Canvas(g),1280,720);
                assertTrue(atlas.isModNode(TechTreeMap.MOD_NODE));
                atlas.onUi(TechTreeMap.MOD_FOCUS);atlas.draw(new Canvas(g),1280,720);
                assertTrue(atlas.cardOpen());assertTrue(atlas.cardOf(TechTreeMap.MOD_NODE));assertTrue(atlas.canStart());
                atlas.start();assertTrue(ModGameplay.unlocked(v.civ,ModGameplay.techs().get(0).id()));
                assertEquals(20,v.civ.res[Civ.SCI],1e-9);assertFalse(atlas.canStart());
                atlas.closeCard();assertFalse(atlas.cardOpen());
            }finally{g.dispose();}
        }finally{ModManager.install(previous);}
    }
    @Test public void modTechnologyPngIsDecodedFromActiveArchive() throws Exception {
        var dir=java.nio.file.Files.createTempDirectory("mod-tech-png");var dev=java.nio.file.Files.createDirectories(dir.resolve("dev"));
        var image=new java.awt.image.BufferedImage(32,32,java.awt.image.BufferedImage.TYPE_INT_ARGB);
        var png=new java.io.ByteArrayOutputStream();javax.imageio.ImageIO.write(image,"png",png);
        try(var zip=new java.util.zip.ZipOutputStream(java.nio.file.Files.newOutputStream(dev.resolve("icons.ssmod")))){
            var json=java.util.Map.of("mod.json","{\"id\":\"icons\",\"name\":\"Icons\",\"version\":\"1.0.0\",\"apiVersion\":\"0.1.0\",\"side\":\"universal\",\"platforms\":[\"desktop\"]}",
                "data/techs/power.json","{\"id\":\"icons:power\",\"name\":\"Power\",\"icon\":\"icons/power.png\",\"scienceCost\":10}");
            for(var e:json.entrySet()){zip.putNextEntry(new java.util.zip.ZipEntry(e.getKey()));zip.write(e.getValue().getBytes(java.nio.charset.StandardCharsets.UTF_8));zip.closeEntry();}
            zip.putNextEntry(new java.util.zip.ZipEntry("assets/icons/power.png"));zip.write(png.toByteArray());zip.closeEntry();
        }
        var previous=ModManager.get();
        var mm=new ModManager(new net.notaglitch.SolarSim.mods.JvmModBackend(net.notaglitch.solarsim.api.ModPlatform.DESKTOP,
            java.nio.file.Files.createDirectories(dir.resolve("mods")).toFile(),dir.resolve("cache").toFile(),List.of(dev.toFile()),null,null));
        ModManager.install(mm);
        try{
            mm.scanInstalledMods();assertTrue(mm.activateForWorldSlot(1).isEmpty());
            var t=ModGameplay.techs().get(0);assertEquals("icons/power.png",t.iconPath());
            SimView v=new SimView(new android.content.Context());v.desktopSetSize(740,360);
            v.civ=Civ.found(0,"Sol","Earth",10,Civ.SP_TERRESTRIAL);v.civView.civ=v.civ;
            assertNotNull(v.civView.techIcon(t.id(),t.iconPath(),true));
            assertNull(v.civView.techIcon(t.id(),"../power.png",true));
            var atlas=v.civView.techTree;
            var scene=new java.awt.image.BufferedImage(740,360,java.awt.image.BufferedImage.TYPE_INT_ARGB);var g=scene.createGraphics();
            try{atlas.draw(new Canvas(g),740,360);atlas.onUi(TechTreeMap.MOD_FOCUS);atlas.draw(new Canvas(g),740,360);assertTrue(atlas.cardOpen());}finally{g.dispose();}
            mm.deactivateMod("icons");assertNull(v.civView.techIcon(t.id(),t.iconPath(),true));
        }finally{ModManager.install(previous);}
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
