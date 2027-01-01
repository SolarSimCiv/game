package net.notaglitch.SolarSim;

import android.content.Context;
import android.graphics.Canvas;
import java.util.Collections;
import org.junit.Test;
import static org.junit.Assert.*;

/** The multiplayer menu, and the menu a new player gets in a VS galaxy. */
public class VsMenusTest {
    private static SimView view(String account, int w, int h) {
        SimView v = new SimView(new Context());
        v.setHost(new SimView.Host() {
            public void editText(String a, String b, SimView.TextCallback c) { c.done("Vega"); }
            public void editNumber(String a, String b, SimView.TextCallback c) { }
            public void netLock(boolean on) { }
            public void quit() { }
            @Override public NagSocial.Snapshot nagSnapshot() {
                return new NagSocial.Snapshot(new NagSocial.Profile(account, account, ""), "", Collections.emptyList(), Collections.emptyList(), 0);
            }
        });
        v.desktopSetSize(w, h);
        v.screen = 1;
        return v;
    }

    private static SimView.Btn button(SimView v, int id) {
        v.buildTitleUi();
        for (int i = 0; i < v.uiN; i++) if (v.ui.get(i).id == id) return v.ui.get(i);
        return null;
    }

    private static void fits(SimView v) {
        v.buildTitleUi();
        for (int i = 0; i < v.uiN; i++) {
            assertTrue(v.ui.get(i).label + " starts on screen", v.ui.get(i).r.top >= 0);
            assertTrue(v.ui.get(i).label + " ends on screen", v.ui.get(i).r.bottom <= v.getHeight());
            assertTrue(v.ui.get(i).label + " is tall enough to press", v.ui.get(i).r.height() > 20);
        }
    }

    private static void shot(SimView v, String name) throws Exception {
        java.awt.image.BufferedImage img = new java.awt.image.BufferedImage(v.getWidth(), v.getHeight(), java.awt.image.BufferedImage.TYPE_INT_ARGB);
        java.awt.Graphics2D g = img.createGraphics();
        v.onDraw(new Canvas(g));
        g.dispose();
        java.io.File f = new java.io.File("build/code-shots/" + name + ".png");
        f.getParentFile().mkdirs();
        javax.imageio.ImageIO.write(img, "png", f);
    }

    @Test public void onlyGuestsChooseAPlayerName() throws Exception {
        SimView guest = view("", 1280, 720), signedIn = view("Andromeda", 1280, 720);
        guest.multiMenu = signedIn.multiMenu = true;
        assertNotNull(button(guest, SimView.U_T_PLAYER_NAME));
        assertNull(button(signedIn, SimView.U_T_PLAYER_NAME));
        assertNull("species is chosen on joining", button(guest, SimView.U_T_VS_SPECIES));
        fits(guest);
        fits(signedIn);
        shot(guest, "multi-guest");
        shot(signedIn, "multi-signed-in");
    }

    @Test public void theSetupMenuChoosesSpeciesAndStart() throws Exception {
        for (int[] size : new int[][]{{1280, 720}, {720, 1280}, {640, 360}}) {
            SimView v = view("", size[0], size[1]);
            v.multiMenu = true;
            v.openVsSetup("Setup Galaxy");
            for (int kind : new int[]{PeopleArt.AQUATIC, PeopleArt.ROBOT, PeopleArt.HUMAN}) { // the commander's body is the species
                v.onScreenUi(SimView.U_T_VS_SPECIES);
                assertTrue(v.commanderView.open);
                v.commanderView.k = PeopleArt.look(kind, 0, 1, kind, 8);
                assertTrue(v.commanderView.pressOkay());
                assertEquals(Commander.species(kind), v.vsSpecies());
                assertEquals(kind, Looks.read(v.vsCommander()).kind);
            }
            assertFalse(v.commanderView.open);
            v.onScreenUi(SimView.U_T_VS_SPAWN_FRIEND);
            assertEquals("Vega", v.vsSpawnFriend);
            boolean allow = v.allowVsNearbySpawns();
            v.onScreenUi(SimView.U_T_VS_SPAWN_ALLOW);
            assertEquals(!allow, v.allowVsNearbySpawns());
            fits(v);
            assertEquals("a controller reaches every button, and nothing behind them", 5, v.pad.spots().size());
            shot(v, "vs-setup-" + size[0]);
            // the host's mods bring species of their own
            v.openVsSetup("Setup Galaxy\nrocks:stone\tStonefolk\tSlow and sure, at home on barren worlds.\t\nbad id\tNobody\t-\nrocks:glass\tGlassborn\tThey sing.\trocks:glassfolk");
            v.onScreenUi(SimView.U_T_VS_MOD_SPECIES);
            assertEquals("rocks:glass", v.vsModSpecies.get(v.vsModSpeciesAt)[0]);
            assertEquals("nobody here knows what they look like, so it is chosen there", "", v.vsCommander());
            v.onScreenUi(SimView.U_T_VS_SPECIES);
            assertFalse(v.commanderView.open);
            v.onScreenUi(SimView.U_T_VS_MOD_SPECIES);
            assertEquals("rocks:stone", v.vsModSpecies.get(v.vsModSpeciesAt)[0]);
            assertFalse("these can have any body", v.vsCommander().isEmpty());
            fits(v);
            shot(v, "vs-setup-mods-" + size[0]);
            assertEquals(6, v.pad.spots().size());
            v.onScreenUi(SimView.U_T_VS_MOD_SPECIES);
            assertEquals("the commander's own again", -1, v.vsModSpeciesAt);
            v.onScreenUi(SimView.U_T_NEW_BACK);
            assertFalse(v.vsSetup);
            assertTrue("back where they were", v.multiMenu);
        }
    }

    @Test public void thePauseMenuHasSpawnPlacementInVsOnly() throws Exception {
        SimView v = view("", 1280, 720);
        java.lang.reflect.Constructor<Net> make = Net.class.getDeclaredConstructor(boolean.class, String.class, String.class);
        make.setAccessible(true);
        Net net = make.newInstance(true, "TEST", "VsMenus");
        v.galaxy = new Galaxy("VsMenus", 21L, 0, 60, 20, 1);
        v.currentSystem = v.galaxy.systems.get(0);
        v.coop = new Coop(v, net);
        v.screen = 0;
        v.openGamePauseMenu();
        assertEquals(6, v.gamePauseActions());
        net.mode = "vs";
        assertEquals(7, v.gamePauseActions());
        boolean allow = v.allowVsNearbySpawns();
        v.gamePauseAction(5);
        assertEquals(!allow, v.allowVsNearbySpawns());
        assertTrue("the menu stays open", v.gamePauseMenu);
        shot(v, "vs-pause");
    }

    private static void frames(SimView v, java.util.function.BooleanSupplier until) throws Exception {
        long end = System.currentTimeMillis() + 20000;
        while (!until.getAsBoolean() && System.currentTimeMillis() < end) {
            v.tickSimulation();
            Thread.sleep(10);
        }
        assertTrue("finished", until.getAsBoolean());
    }

    /** a new galaxy and a saved one both open behind the loading screen, which shows how far the galaxy really is */
    @Test public void worldsOpenBehindALoadingScreen() throws Exception {
        SimView v = view("", 1280, 720);
        v.loadingScreens = true;
        v.openCreate();
        v.cStars = SimView.MAX_STARS;
        v.cSeed = 4242;
        v.cDirty = true;
        v.onScreenUi(SimView.U_C_CREATE);
        assertEquals("Generating world", v.worldLoad.title);
        java.util.TreeSet<Float> seen = new java.util.TreeSet<>();
        java.util.LinkedHashSet<String> stages = new java.util.LinkedHashSet<>();
        long start = System.nanoTime();
        boolean[] pictured = {false};
        frames(v, () -> {
            if (v.worldLoad == null) return true;
            assertTrue("loading progress never goes backwards", seen.isEmpty() || v.worldLoad.shown >= seen.last());
            seen.add(v.worldLoad.shown);
            if (stages.add(v.worldLoad.stage())) System.out.println("STAGE " + v.worldLoad.stage() + " at " + (System.nanoTime() - start) / 1000000 + " ms");
            if (v.worldLoad.shown > 0.4f && !pictured[0]) try {
                pictured[0] = true;
                shot(v, "world-generating");
            } catch (Exception e) { throw new RuntimeException(e); }
            assertFalse("no way past it", v.screen == 0);
            return false;
        });
        assertTrue("the bar shows intermediate progress: " + seen, seen.stream().anyMatch(progress -> progress > 0f && progress < 1f));
        assertEquals(0, v.screen);
        assertTrue(v.galaxy.systems.size() > 1500);
        assertNotNull(v.civ);
        String home = v.civ.homeBody, name = v.galaxy.name;
        int slot = v.currentSlot;
        v.saveGame();
        v.openTitleMenu();
        v.refreshSlots();
        v.onScreenUi(SimView.U_SLOT + slot);
        assertEquals("Loading world", v.worldLoad.title);
        assertTrue("going back does nothing", v.onBack() && v.worldLoad != null);
        shot(v, "world-loading");
        frames(v, () -> v.worldLoad == null);
        assertEquals(0, v.screen);
        assertEquals(name, v.galaxy.name);
        assertEquals(home, v.civ.homeBody);
    }
}
