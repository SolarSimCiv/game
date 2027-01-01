package net.notaglitch.SolarSim;

import android.content.Context;
import android.graphics.Canvas;
import android.util.DisplayMetrics;
import android.view.KeyEvent;
import android.view.MotionEvent;
import java.awt.Graphics2D;
import java.awt.image.BufferedImage;
import net.notaglitch.SolarSim.Controls.Act;
import org.junit.BeforeClass;
import org.junit.Test;
import static org.junit.Assert.*;

/** Controllers: what buttons do where, changing them, the highlight, and what happens when one is unplugged. */
public class ControllerTest {
    static final int W = 1280, H = 720;

    @BeforeClass public static void data() throws Exception {
        java.io.File d = java.nio.file.Files.createTempDirectory("solarsim-pad-test").toFile();
        d.deleteOnExit();
        System.setProperty("solarsim.data.dir", d.getAbsolutePath());
    }

    private static SimView view() {
        DisplayMetrics m = new DisplayMetrics();
        m.widthPixels = W;
        m.heightPixels = H;
        m.density = 1.0f;
        SimView v = new SimView(new Context(m));
        v.desktopSetSize(W, H);
        v.screen = 1;
        v.controls.reset(true);
        v.controls.reset(false);
        v.controls.symbols = "";
        v.controls.base = v.controls.mode = Controls.KEYBOARD;
        v.pad.connect(1, "xboxseries", "Test pad");
        return v;
    }

    private static BufferedImage draw(SimView v) {
        BufferedImage image = new BufferedImage(W, H, BufferedImage.TYPE_INT_ARGB);
        Graphics2D g = image.createGraphics();
        try { v.desktopDraw(new Canvas(g)); } finally { g.dispose(); }
        return image;
    }

    private static void tap(SimView v, int input) {
        v.pad.button(1, input, true);
        v.pad.button(1, input, false);
        draw(v);
    }

    private static SimView game() {
        SimView v = view();
        v.cSeed = 7919 * 4;
        v.cDirty = true;
        v.onScreenUi(SimView.U_T_NEW);
        v.onScreenUi(SimView.U_T_SINGLE);
        draw(v);
        v.onScreenUi(SimView.U_C_CREATE);
        for (int i = 0; i < 3; i++) draw(v);
        assertTrue(v.civActive());
        v.civView.onUi(CivView.C_TUT_SKIP);
        v.paused = true;
        draw(v);
        return v;
    }

    @Test public void noButtonDoesTwoThingsInOnePlace() {
        Controls c = view().controls;
        for (int where : new int[]{Controls.IN_MENU, Controls.IN_MAP, Controls.IN_FLY})
            for (int in = 1; in < Controls.INPUTS; in++) {
                int n = 0;
                for (Act a : Controls.ACTS) if ((a.where & where) != 0) for (int s : c.pads[a.ordinal()]) if (s == in) n++;
                assertTrue(Controls.INPUT_TEXT[in] + " in " + where, n <= 1);
            }
        java.util.HashSet<Integer> seen = new java.util.HashSet<>();
        for (int[] slots : c.keys) for (int k : slots) if (k != 0) {
            assertTrue(Controls.keyName(k), seen.add(k));
            assertFalse(Controls.keyName(k).isEmpty());
        }
    }

    @Test public void remappingSwapsAndIsKept() {
        SimView v = view();
        Controls c = v.controls;
        assertNotNull(c.assign(Act.PAUSE, 0, Controls.Y, true)); // Y was the galaxy map
        assertEquals(Act.PAUSE, c.padAct(Controls.IN_MAP, Controls.Y));
        assertEquals(Act.GALAXY, c.padAct(Controls.IN_MAP, Controls.X));
        assertEquals("flying keeps X", Act.ASSIST, c.padAct(Controls.IN_FLY, Controls.X));
        assertNotNull(c.assign(Act.PAUSE, 0, 35, false)); // G
        assertEquals(Act.PAUSE, c.keyAct(35));
        assertEquals(Act.GALAXY, c.keyAct(62));
        v.saveOptions();
        SimView again = new SimView(v.getContext());
        assertArrayEquals(c.pads, again.controls.pads);
        assertArrayEquals(c.keys, again.controls.keys);
        c.reset(true);
        c.reset(false);
        v.saveOptions();
        assertEquals("", c.save(true) + c.save(false));
    }

    @Test public void theWayBackCantBeLost() {
        Controls c = view().controls;
        assertNotNull(c.assign(Act.CONFIRM, 0, 0, true));
        assertEquals(Controls.A, c.padInput(Act.CONFIRM));
        assertNotNull(c.assign(Act.PREV_TAB, 1, Controls.A, true)); // an empty slot has nothing to give Confirm in return
        assertEquals(Act.CONFIRM, c.padAct(Controls.IN_MENU, Controls.A));
        assertNotNull(c.assign(Act.PAUSE, 0, Controls.UP, true)); // the D-pad moves the highlight
        assertEquals(Act.PAUSE, c.padAct(Controls.IN_MAP, Controls.X));
        c.load("BACK=0,0;NOSUCH=4,0;PAUSE=99,0;;=;MOVE=1,0", true);
        assertEquals(Controls.B, c.padInput(Act.BACK));
        assertEquals(Controls.LSTICK, c.padInput(Act.MOVE));
    }

    @Test public void asksForAKeyOnTheControlsPage() {
        SimView v = view();
        v.screen = 4;
        v.showKeys = true;
        draw(v);
        v.controls.onUi(Controls.U_SLOT + Act.PAUSE.ordinal() * 4 + 1);
        assertEquals(Act.PAUSE, v.controls.capture);
        draw(v);
        assertFalse("volume is not the game's", v.pc.key(24, new KeyEvent(0), true));
        assertTrue(v.pc.key(49, new KeyEvent(0), true)); // U
        assertNull(v.controls.capture);
        assertEquals(Act.PAUSE, v.controls.keyAct(49));
        assertEquals(Act.PAUSE, v.controls.keyAct(62));
    }

    @Test public void optionsFollowWhatIsUsed() {
        SimView v = view();
        v.screen = 4;
        v.showKeys = false;
        v.controls.use(Controls.TOUCH);
        for (v.listScroll = 0; ; v.listScroll += 200) {
            float want = v.listScroll;
            draw(v);
            assertNull("touch has no controls page", v.uiById(SimView.U_O_KEYS));
            if (v.listScroll < want || v.listScroll >= v.listMax) break;
        }
        v.controls.use(Controls.KEYBOARD);
        v.showKeys = true;
        draw(v);
        assertEquals("Keyboard & mouse", v.controls.title());
        v.pad.button(1, Controls.RS, true);
        v.pad.button(1, Controls.RS, false);
        draw(v);
        assertEquals("Controller", v.controls.title());
        assertNotNull(v.uiById(Controls.U_SYM_NEXT));
        v.controls.use(Controls.TOUCH);
        assertFalse(v.showKeys);
    }

    @Test public void everyControllerHasItsSymbols() {
        SimView v = view();
        for (String[] f : Controls.FAMILIES) {
            int have = 0;
            for (int i = 1; i < Controls.INPUTS; i++) if (v.controls.glyphs.has(f[0] + "/" + Controls.INPUT_FILE[i])) have++;
            assertTrue(f[0] + " has " + have, have >= 8);
        }
        for (int[] slots : v.controls.keys) for (int k : slots) if (k != 0) assertTrue(Controls.keyName(k), v.controls.glyphs.has("key/" + k));
        assertEquals("ps5", Controls.familyOf(0x054C, 0x0CE6, "DualSense Wireless Controller"));
        assertEquals("ps4", Controls.familyOf(0x054C, 0x09CC, ""));
        assertEquals("switch", Controls.familyOf(0x057E, 0x2009, ""));
        assertEquals("xbox360", Controls.familyOf(0x045E, 0x028E, ""));
        assertEquals("xboxseries", Controls.familyOf(0x045E, 0x0B12, ""));
        assertEquals("steamdeck", Controls.familyOf(0x28DE, 0x1205, ""));
        assertEquals("stadia", Controls.familyOf(0x18D1, 0x9400, ""));
        assertEquals("xboxseries", Controls.familyOf(0x2020, 0x1, "Retroid Pocket Controller"));
    }

    @Test public void nintendoLettersDecide() {
        SimView v = view();
        v.pad.connect(1, "switch", "Pro Controller");
        v.screen = 4;
        v.showKeys = false;
        draw(v);
        v.pad.button(1, Controls.B, true); // on the right, where Nintendo has A
        assertNotNull("pressed something", v.pad.spot());
        assertEquals(4, v.screen);
        v.pad.button(1, Controls.B, false);
        v.showKeys = v.showCredits = false;
        tap(v, Controls.A); // at the bottom, Nintendo's B
        assertEquals(1, v.screen);
    }

    @Test public void theHighlightReachesEveryOptionAndPressesIt() {
        SimView v = view();
        v.screen = 4;
        draw(v);
        tap(v, Controls.DOWN);
        java.util.HashSet<Integer> seen = new java.util.HashSet<>();
        for (int i = 0; i < 60; i++) {
            PadInput.Spot s = v.pad.spot();
            assertNotNull(s);
            seen.add(s.id);
            assertTrue("on screen: " + s.id, s.y > 0 && s.y < H);
            tap(v, Controls.DOWN);
        }
        for (int id : new int[]{SimView.U_O_VOL_MUSIC, SimView.U_O_TRAILS, SimView.U_O_WIND, SimView.U_O_KEYS, SimView.U_O_THANKS, SimView.U_O_FPS, SimView.U_O_BENCH})
            assertTrue("never reached " + id, seen.contains(id));
        for (int i = 0; i < 60 && v.pad.spot().id != SimView.U_O_TRAILS; i++) tap(v, Controls.UP);
        assertEquals(SimView.U_O_TRAILS, v.pad.spot().id);
        boolean was = v.trails;
        tap(v, Controls.A);
        assertEquals(!was, v.trails);
        for (int i = 0; i < 20 && v.pad.spot().id != SimView.U_O_VOL_MASTER; i++) tap(v, Controls.UP);
        v.volMaster = 0.5f;
        draw(v);
        tap(v, Controls.LEFT);
        assertEquals("sliders move sideways", 0.45f, v.volMaster, 0.001f);
    }

    @Test public void thePauseMenuWorks() {
        SimView v = game();
        v.paused = false;
        tap(v, Controls.MENU);
        assertTrue(v.gamePauseMenu);
        assertEquals(1, v.pad.spot().id);
        tap(v, Controls.DOWN);
        tap(v, Controls.A); // the galaxy map
        assertFalse(v.gamePauseMenu);
        assertTrue(v.galaxyOpen);
        tap(v, Controls.B);
        assertFalse(v.galaxyOpen);
        tap(v, Controls.B);
        assertFalse("Back on the map is not the pause menu", v.gamePauseMenu);
    }

    @Test public void mapsPanZoomAndSelect() throws Exception {
        SimView v = game();
        v.follow = false;
        double x = v.camX, zoom = v.zoom;
        v.pad.tick();
        v.pad.axis(1, PadInput.LX, 1f);
        Thread.sleep(30);
        v.pad.tick();
        assertTrue(v.camX > x);
        v.pad.axis(1, PadInput.LX, 0f);
        v.pad.axis(1, PadInput.AXIS_RT, 1f);
        Thread.sleep(30);
        v.pad.tick();
        assertTrue(v.zoom > zoom);
        v.pad.axis(1, PadInput.AXIS_RT, 0f);
        Body b = v.heaviest();
        v.camX = b.x;
        v.camY = b.y;
        v.selected = null;
        draw(v);
        tap(v, Controls.A);
        assertSame(b, v.selected);
        tap(v, Controls.B);
        assertNull(v.selected);
        tap(v, Controls.X);
        assertFalse(v.paused);
        tap(v, Controls.Y);
        assertTrue(v.galaxyOpen);
    }

    @Test public void panelsOpenTurnAndClose() {
        SimView v = game();
        tap(v, Controls.VIEW);
        assertEquals(CivView.O_ECON, v.civView.overlay);
        tap(v, Controls.RB);
        assertEquals(CivView.TAB_O[1], v.civView.overlay);
        tap(v, Controls.LB);
        assertNotNull(v.pad.spot());
        tap(v, Controls.VIEW);
        assertEquals(CivView.O_NONE, v.civView.overlay);
        v.civView.openTab(3);
        draw(v);
        for (int d : new int[]{Controls.DOWN, Controls.RIGHT, Controls.DOWN, Controls.LEFT, Controls.UP}) {
            tap(v, d);
            assertNotNull("the tech tree has a highlight", v.pad.spot());
        }
        tap(v, Controls.B);
        assertEquals(CivView.O_NONE, v.civView.overlay);
    }

    @Test public void theStickAimsAndLettingGoKeepsTheAim() {
        SimView v = game();
        CivView c = v.civView;
        c.mode = CivView.M_LAUNCH;
        draw(v);
        assertTrue(v.pad.flying());
        v.pad.axis(1, PadInput.LX, 0.8f);
        for (int i = 0; i < 8; i++) v.pad.tick();
        assertTrue(c.aimDown);
        float pull = v.downX - v.lastX;
        assertTrue("aims the way it points", pull > 50);
        for (float back : new float[]{0.55f, 0.25f, 0f, 0f}) { // springs back
            v.pad.axis(1, PadInput.LX, back);
            v.pad.tick();
        }
        assertTrue(c.aimDown);
        assertEquals(pull, v.downX - v.lastX, 1f);
        tap(v, Controls.B);
        assertFalse(c.aimDown);
        assertEquals("Cancel lets go of the aim first", CivView.M_LAUNCH, c.mode);
        tap(v, Controls.B);
        assertEquals(CivView.M_NONE, c.mode);
    }

    @Test public void unpluggingLetsGoAndPauses() {
        SimView v = game();
        v.paused = false;
        v.pad.axis(1, PadInput.LX, 1f);
        v.pad.button(1, Controls.RT, true);
        v.pad.disconnect(1);
        assertTrue(v.gamePauseMenu);
        assertTrue(v.paused);
        assertEquals(Controls.KEYBOARD, v.controls.mode);
        double x = v.camX;
        v.closeGamePauseMenu();
        v.paused = true;
        v.pad.tick();
        assertEquals(x, v.camX, 0);
        v.pad.connect(2, "ps5", "DualSense");
        v.pad.button(2, Controls.MENU, true);
        assertEquals(Controls.PAD, v.controls.mode);
        assertEquals("ps5", v.controls.family());
    }

    @Test public void restingSticksDontTakeOver() {
        SimView v = view();
        v.pad.axis(1, PadInput.LX, 0.12f);
        assertEquals(Controls.KEYBOARD, v.controls.mode);
        v.pad.axis(1, PadInput.LX, 0.9f);
        assertEquals(Controls.PAD, v.controls.mode);
    }

    @Test public void oneStickPushIsOneStep() {
        SimView v = view();
        v.screen = 4;
        tap(v, Controls.RS);
        int first = v.pad.spot().id;
        tap(v, Controls.DOWN);
        int second = v.pad.spot().id;
        assertNotEquals(first, second);
        tap(v, Controls.UP);
        assertEquals(first, v.pad.spot().id);
        // trembling around the edge of a push, and leaning to the side while it is held
        long end = System.currentTimeMillis() + 250; // the first repeat comes later
        for (int i = 0; System.currentTimeMillis() < end; i++) {
            v.pad.axis(1, PadInput.LX, i % 2 == 0 ? 0.62f : 0.2f);
            v.pad.axis(1, PadInput.LY, i % 2 == 0 ? 0.66f : 0.56f);
            v.pad.tick();
        }
        assertEquals(second, v.pad.spot().id);
        v.pad.axis(1, PadInput.LX, 0);
        v.pad.axis(1, PadInput.LY, 0);
        v.pad.tick();
        v.pad.axis(1, PadInput.LY, -1f);
        v.pad.tick();
        assertEquals("the other way counts at once", first, v.pad.spot().id);
    }

    /** Steam also presses keys and clicks for what a controller does */
    @Test public void copiesOfTheControllerAreIgnored() throws Exception {
        SimView v = view();
        v.screen = 4;
        long[] now = {0};
        PadEchoes echoes = new PadEchoes(v, () -> { }, () -> now[0]);
        int[] acted = {0};
        Runnable key = () -> {
            if (echoes.hold("key", () -> acted[0]++)) return;
            v.controls.use(Controls.KEYBOARD);
            acted[0]++;
        };
        tap(v, Controls.DOWN);
        int at = v.pad.spot().id;
        v.pad.axis(1, PadInput.LY, 1f);
        draw(v);
        int next = v.pad.spot().id;
        assertNotEquals(at, next);
        for (int i = 0; i < 5; i++) {
            key.run();
            echoes.settle();
            v.pad.axis(1, PadInput.LY, 0.99f - i * 0.01f);
            draw(v);
        }
        assertEquals(0, acted[0]);
        assertEquals(Controls.PAD, v.controls.mode);
        assertEquals(next, v.pad.spot().id);
        v.pad.axis(1, PadInput.LY, 0f);
        Thread.sleep(300);

        key.run(); // the copy comes first
        echoes.settle();
        assertEquals(0, acted[0]);
        v.pad.button(1, Controls.UP, true);
        now[0] += PadEchoes.WAIT_MS;
        echoes.settle();
        assertEquals(0, acted[0]);
        assertEquals(Controls.PAD, v.controls.mode);
        v.pad.button(1, Controls.UP, false);
        Thread.sleep(300);

        key.run(); // a real one
        assertTrue("its release waits behind it", echoes.follow(() -> acted[0] += 10));
        echoes.settle();
        assertEquals(0, acted[0]);
        now[0] += PadEchoes.WAIT_MS;
        echoes.settle();
        assertEquals(11, acted[0]);
        v.controls.use(Controls.KEYBOARD);
        key.run();
        assertEquals("with the keyboard in charge nothing waits", 12, acted[0]);
    }

    @Test public void theHighlightComesBackWhereItWas() {
        SimView v = view();
        v.screen = 4;
        tap(v, Controls.RS);
        for (int i = 0; i < 3; i++) tap(v, Controls.DOWN);
        int at = v.pad.spot().id;
        v.controls.use(Controls.KEYBOARD);
        draw(v);
        tap(v, Controls.RS);
        assertEquals(at, v.pad.spot().id);
    }

    /** a city zoned with the D-pad, A and B alone */
    @Test public void aCityIsZonedWithoutATouch() {
        SimView v = game();
        float diving = PlanetMapView.diving;
        PlanetMapView.diving = 0;
        try {
            PlanetMapView m = v.civView.map;
            assertTrue(m.enter(null));
            draw(v);
            m.goIn(m.cities().get(0));
            draw(v);
            tap(v, Controls.RS);
            to(v, "Zones");
            tap(v, Controls.A);
            CityView k = m.inside;
            assertTrue(k.zones.open);
            to(v, "Learning", true);
            tap(v, Controls.A);
            assertEquals(Zones.LEARNING, k.zones.brush);
            tap(v, Controls.B); // from the buttons to the map
            assertTrue(k.zones.open);
            tap(v, Controls.A); // the road in its middle
            assertFalse(k.zones.lots.isEmpty());
            tap(v, Controls.RS);
            to(v, "Build it");
            tap(v, Controls.A);
            assertEquals(1, v.civ.plans.size());
            assertFalse(k.zones.open);
            to(v, "Zones");
            tap(v, Controls.A);
            tap(v, Controls.B); // from the buttons to the street
            tap(v, Controls.B);
            assertFalse("Back closes the panel first", k.zones.open);
            assertTrue(k.open);
        } finally { PlanetMapView.diving = diving; }
    }

    private static void to(SimView v, String label) { to(v, label, true); }

    /** walks the highlight to a button with the D-pad; last: the lowest of that name */
    private static void to(SimView v, String label, boolean last) {
        for (int step = 0; step < 40; step++) {
            SimView.Btn b = null;
            for (int i = 0; i < v.uiN; i++) if (label.equals(v.ui.get(i).label) && (last || b == null)) b = v.ui.get(i);
            assertNotNull(label, b);
            PadInput.Spot at = v.pad.spot();
            if (at != null && at.id == b.id) return;
            float dx = at == null ? 0 : b.r.centerX() - at.x, dy = at == null ? 1 : b.r.centerY() - at.y;
            tap(v, Math.abs(dy) > 12 ? dy < 0 ? Controls.UP : Controls.DOWN : dx < 0 ? Controls.LEFT : Controls.RIGHT);
        }
        fail("never reached " + label);
    }

    /** walks the highlight to a technology that isn't researched yet, with everything it needs or without */
    private static Civ.Tech onTechnology(SimView v, boolean ready) {
        Civ civ = v.civView.civ;
        return Civ.TECHS[walk(v, id -> {
            if (id == TechTreeMap.CENTER) return false;
            Civ.Tech t = Civ.TECHS[id - TechTreeMap.NODE];
            return !civ.tech[t.id] && civ.slotOf(t.id) < 0 && civ.techAvailable(t) == ready;
        }) - TechTreeMap.NODE];
    }

    /** walks the highlight to the closest node like that with the D-pad alone */
    private static int walk(SimView v, java.util.function.IntPredicate want) {
        java.util.HashSet<String> tried = new java.util.HashSet<>();
        for (int step = 0; step < 80; step++) {
            java.util.ArrayList<PadInput.Spot> all = new java.util.ArrayList<>();
            v.civView.techTree.nodes(v.pad, all);
            PadInput.Spot at = v.pad.spot(), to = null;
            double best = 1e9;
            for (PadInput.Spot s : all) {
                if (!want.test(s.id)) continue;
                if (s.id == at.id) return s.id;
                double d = Math.hypot(s.x - at.x, s.y - at.y);
                if (d < best) { best = d; to = s; }
            }
            assertNotNull("there is one", to);
            float dx = to.x - at.x, dy = to.y - at.y;
            int h = dx < 0 ? Controls.LEFT : Controls.RIGHT, u = dy < 0 ? Controls.UP : Controls.DOWN;
            int[] order = Math.abs(dx) > Math.abs(dy) ? new int[]{h, u, Controls.DOWN, Controls.LEFT, Controls.RIGHT, Controls.UP} : new int[]{u, h, Controls.DOWN, Controls.LEFT, Controls.RIGHT, Controls.UP};
            for (int d : order) if (tried.add(at.id + " " + d)) { tap(v, d); break; }
        }
        fail("never reached a technology");
        return -1;
    }

    private static SimView tree(int w, int h) {
        SimView v = game();
        v.desktopSetSize(w, h);
        v.civView.civ.tech[Civ.AGE_TECH[1]] = true; // the first age that has technologies
        v.civView.openTab(3);
        draw(v);
        tap(v, Controls.DOWN);
        return v;
    }

    @Test public void aSecondPressStartsResearch() {
        for (int[] size : new int[][]{{W, H}, {800, 350}}) { // a phone's screen too, where the card covers nearly everything
            SimView v = tree(size[0], size[1]);
            Civ civ = v.civView.civ;
            civ.res[Civ.SCI] = 0;
            Civ.Tech t = onTechnology(v, true);
            tap(v, Controls.A);
            assertTrue("the first press opens its card", v.civView.techTree.cardOf(TechTreeMap.NODE + t.id));
            assertEquals("and stays on it", TechTreeMap.NODE + t.id, v.pad.spot().id);
            assertEquals(-1, civ.slotOf(t.id));
            tap(v, Controls.A);
            assertEquals("not without the science", -1, civ.slotOf(t.id));
            civ.res[Civ.SCI] = civ.res[Civ.EXO] = 1e9;
            tap(v, Controls.A);
            assertTrue("the next press starts it", civ.slotOf(t.id) >= 0);
            tap(v, Controls.A);
            assertTrue("another one doesn't cancel it", civ.slotOf(t.id) >= 0);
            tap(v, Controls.B);
            assertFalse("Back closes the card", v.civView.techTree.cardOpen());
            assertEquals(CivView.O_RESEARCH, v.civView.overlay);
            tap(v, Controls.B);
            assertEquals(CivView.O_NONE, v.civView.overlay);
        }
    }

    @Test public void researchNeedsItsRequirements() {
        SimView v = tree(W, H);
        Civ civ = v.civView.civ;
        civ.res[Civ.SCI] = civ.res[Civ.EXO] = 1e9;
        Civ.Tech t = onTechnology(v, false);
        for (int i = 0; i < 4; i++) tap(v, Controls.A);
        assertEquals(-1, civ.slotOf(t.id));
        assertEquals("nothing was paid", 1e9, civ.res[Civ.SCI], 0);
    }

    @Test public void aSecondPressStartsTheNextAge() {
        SimView v = tree(W, H);
        Civ civ = v.civView.civ;
        civ.tech[Civ.AGE_TECH[1]] = false;
        java.util.Arrays.fill(civ.goals, true);
        civ.res[Civ.SCI] = civ.res[Civ.EXO] = 1e9;
        draw(v);
        walk(v, id -> id == TechTreeMap.CENTER);
        assertEquals(TechTreeMap.CENTER, v.pad.spot().id);
        tap(v, Controls.A);
        assertEquals(-1, civ.slotOf(Civ.AGE_TECH[1]));
        assertEquals(TechTreeMap.CENTER, v.pad.spot().id);
        tap(v, Controls.A);
        assertTrue(civ.slotOf(Civ.AGE_TECH[1]) >= 0);
    }

    @Test public void movingOffATechnologyForgetsThePress() {
        SimView v = tree(W, H);
        Civ civ = v.civView.civ;
        civ.res[Civ.SCI] = civ.res[Civ.EXO] = 1e9;
        Civ.Tech t = onTechnology(v, true);
        int node = TechTreeMap.NODE + t.id;
        tap(v, Controls.A);
        walk(v, id -> id != node);
        assertTrue("its card stays open", v.civView.techTree.cardOf(node));
        walk(v, id -> id == node);
        tap(v, Controls.A);
        assertEquals("chosen again, not started", -1, civ.slotOf(t.id));
        tap(v, Controls.A);
        assertTrue(civ.slotOf(t.id) >= 0);
    }

    @Test public void aSecondPressOpensTheStar() {
        SimView v = game();
        tap(v, Controls.Y);
        assertTrue(v.galaxyOpen);
        Galaxy.StarSys to = null;
        for (Galaxy.StarSys s : v.galaxy.systems) if (s != v.currentSystem && !s.merged && s.hz < 0 && v.civView.canView(s)) to = s;
        assertNotNull(to);
        v.gSel = null;
        v.gzoom *= 4;
        v.updGalRot();
        v.gcx = v.rX(to.x, to.y);
        v.gcy = v.rY(to.x, to.y);
        draw(v);
        tap(v, Controls.A);
        assertSame("the first press opens its card", to, v.gSel);
        assertTrue(v.galaxyOpen);
        tap(v, Controls.A);
        assertFalse("the next one goes there", v.galaxyOpen);
        assertSame(to, v.currentSystem);
    }

    @Test public void aSecondPressConfirmsAPick() {
        SimView v = game();
        java.util.Arrays.fill(v.civView.civ.tech, true);
        v.civView.civ.shipHull = 0;
        v.civView.picker.openHull();
        draw(v);
        for (int i = 0; i < 12 && v.pad.spot().id != Picker.C_OPT + 1; i++) tap(v, i % 2 == 0 ? Controls.RIGHT : Controls.DOWN);
        assertEquals(Picker.C_OPT + 1, v.pad.spot().id);
        tap(v, Controls.A);
        assertTrue("chosen, not settled", v.civView.picker.open());
        assertEquals(0, v.civView.civ.shipHull);
        tap(v, Controls.A);
        assertFalse(v.civView.picker.open());
        assertTrue(v.civView.civ.shipHull != 0);
    }

    @Test public void aHeldButtonIsATouchThatCanBeCancelled() {
        SimView v = view();
        v.screen = 4;
        draw(v);
        while (v.pad.spot().id != SimView.U_O_TRAILS) tap(v, Controls.DOWN);
        boolean was = v.trails;
        v.pad.button(1, Controls.A, true);
        v.pad.button(1, Controls.DOWN, true); // moved off it before letting go
        v.pad.button(1, Controls.DOWN, false);
        v.pad.button(1, Controls.A, false);
        assertEquals(was, v.trails);
        v.onTouchEvent(MotionEvent.obtainPointer(MotionEvent.ACTION_CANCEL, 0, 0));
    }

    /** every place hints come from, at window sizes from a phone held upright to a wide screen */
    @Test public void hintsHaveAStripOfTheirOwn() {
        SimView v = game();
        assertEquals("none before a controller is used", 0f, v.pad.stripHeight(), 0);
        tap(v, Controls.RS);
        float h = v.pad.stripHeight();
        assertTrue(h > 0);
        Runnable[] places = {() -> { }, () -> v.civView.openTab(0), () -> v.civView.openTab(3),
                () -> { v.civView.overlay = CivView.O_NONE; v.civView.mode = CivView.M_LAUNCH; },
                () -> { v.civView.mode = CivView.M_NONE; v.openGalaxy(); }, () -> { v.galaxyOpen = false; v.openGamePauseMenu(); },
                () -> { v.closeGamePauseMenu(); v.screen = 4; v.showKeys = true; }, () -> v.screen = 1};
        for (int at = 0; at < places.length; at++) {
            places[at].run();
            draw(v);
            for (String family : new String[]{"xboxseries", "ps5", "switch", "wii"}) {
                v.pad.connect(1, family, family);
                for (int w : new int[]{320, 360, 412, 640, 1280, 2560}) {
                    BufferedImage strip = new BufferedImage(w, (int) h, BufferedImage.TYPE_INT_RGB);
                    Graphics2D g = strip.createGraphics();
                    v.pad.drawStrip(new Canvas(g), w, h, 0, 0);
                    g.dispose();
                    int drawn = 0;
                    for (int y = 3; y < (int) h; y++) for (int x = 0; x < w; x++) {
                        if ((strip.getRGB(x, y) & 0xFFFFFF) == 0x04050F) continue;
                        drawn++;
                        assertTrue("place " + at + " " + family + " runs off a " + w + " wide screen at " + x, x >= 3 && x < w - 3);
                        assertTrue("place " + at + " " + family + " leaves the strip", y > 1 && y < h - 1);
                    }
                    assertTrue("place " + at + " has hints", drawn > 50);
                }
            }
        }
    }

    @Test public void theStripDoesntMoveButtonsUnderAPress() {
        SimView v = view();
        tap(v, Controls.RS);
        float h = v.pad.stripHeight();
        v.controls.use(Controls.KEYBOARD);
        v.pad.pointerHeld = true;
        assertEquals(h, v.pad.stripHeight(), 0);
        v.pad.pointerHeld = false;
        assertEquals(0f, v.pad.stripHeight(), 0);
        tap(v, Controls.RS);
        v.uiHidden = true;
        assertEquals("a clean screen has no hints", 0f, v.pad.stripHeight(), 0);
    }
}
