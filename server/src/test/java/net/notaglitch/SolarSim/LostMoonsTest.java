package net.notaglitch.SolarSim;

import static org.junit.Assert.*;

import android.content.Context;
import org.junit.*;
import org.junit.rules.TemporaryFolder;

/** A destroyed moon never comes back, and no greeting says "the the". */
public class LostMoonsTest {
    @Rule public final TemporaryFolder tmp = new TemporaryFolder();
    private String data;
    private SimView v;

    @Before public void setUp() throws Exception {
        data = System.getProperty("solarsim.data.dir");
        System.setProperty("solarsim.data.dir", tmp.newFolder().getAbsolutePath());
        v = new SimView(new Context());
        v.poster = Runnable::run;
        v.desktopSetSize(1280, 720);
        v.refreshSlots();
        v.cStars = 60;
        v.cDirty = true;
        v.createGalaxy();
        v.saveGame();
    }

    @After public void tearDown() {
        if (data == null) System.clearProperty("solarsim.data.dir"); else System.setProperty("solarsim.data.dir", data);
    }

    private Body body(String name) {
        for (Body b : v.bodies) if (b.alive && b.name.equals(name)) return b;
        return null;
    }

    private Galaxy.Planet home() {
        for (Galaxy.Planet p : v.galaxy.systems.get(v.civ.homeSys).planets) if (p.name.equals(v.civ.homeBody)) return p;
        throw new AssertionError("no homeworld");
    }

    /** a system other than the home one with a moon that is there when it is entered */
    private Galaxy.StarSys withMoon() {
        for (Galaxy.StarSys s : v.galaxy.systems) {
            if (s.index == v.civ.homeSys || s.kind > 3 || s.merged) continue;
            for (Galaxy.Planet p : s.planets) if (!p.moons.isEmpty()) return s;
        }
        throw new AssertionError("no moon");
    }

    private static String moonOf(Galaxy.StarSys s) {
        for (Galaxy.Planet p : s.planets) if (!p.moons.isEmpty()) return p.moons.get(0).name;
        throw new AssertionError("no moon");
    }

    private void destroy(String moon) {
        Body b = body(moon);
        assertNotNull(moon + " is there", b);
        b.alive = false;
        v.bodies.remove(b);
    }

    private void reload() {
        v.saveGame();
        int slot = v.currentSlot;
        v.toTitle();
        v.refreshSlots();
        v.loadSlot(slot);
        v.civView.syncCollisions();
        v.civView.applyRemnants();
    }

    private void visit(Galaxy.StarSys s) {
        v.storeCurrentSystem();
        v.enterSystem(s);
    }

    @Test public void aHomeMoonStaysGone() {
        String lost = home().moons.get(0).name, left = home().moons.get(1).name;
        destroy(lost);
        reload();
        assertNull("after loading", body(lost));
        assertNotNull(body(left));
        Galaxy.StarSys h = v.currentSystem;
        visit(withMoon());
        visit(h);
        assertNull("after coming back", body(lost));
        assertNotNull(body(left));
    }

    @Test public void aMoonThatWasMovedStaysWhereItIs() {
        Body m = body(home().moons.get(1).name), p = body(v.civ.homeBody);
        m.x = p.x + 3 * (m.x - p.x);
        m.y = p.y + 3 * (m.y - p.y);
        double far = Math.hypot(m.x - p.x, m.y - p.y);
        reload();
        m = body(m.name);
        p = body(p.name);
        assertEquals(far, Math.hypot(m.x - p.x, m.y - p.y), far * 0.01);
    }

    @Test public void aStarThatJoinedDoesNotBringMoonsBack() {
        Galaxy.StarSys a = withMoon(), b = null;
        String lost = moonOf(a);
        for (Galaxy.StarSys s : v.galaxy.systems) if (s != a && s.index != v.civ.homeSys && s.kind <= 3 && !s.merged) b = s;
        Galaxy.StarSys h = v.currentSystem;
        visit(a);
        destroy(lost);
        v.sceneDirty = true;
        visit(h);
        v.civ.collides.put(b.index, new double[]{a.index, -1, 10, 0, 0, 0});
        v.civView.applyCollision(a, b, true);
        visit(a);
        assertNull("made anew around the new star", body(lost));
        String second = null;
        for (Galaxy.Planet p : a.planets) for (Galaxy.Moon m : p.moons) if (body(m.name) != null) second = m.name;
        if (second != null) destroy(second);
        v.sceneDirty = true;
        visit(h);
        String saved = a.saved;
        assertNotNull(saved);
        v.civView.applyCollision(a, b, false);
        assertEquals("applied again after a load, it is as it was left", saved, a.saved);
    }

    @Test public void whatIsLeftOfAnExplodedStarIsKept() {
        Galaxy.StarSys a = withMoon(), h = v.currentSystem;
        visit(a);
        v.sceneDirty = true;
        visit(h);
        assertNotNull(a.saved);
        v.civView.applyRemnant(a);
        assertNull("the blast changes everything", a.saved);
        visit(a);
        v.sceneDirty = true;
        visit(h);
        String saved = a.saved;
        v.civView.applyRemnant(a);
        assertEquals(saved, a.saved);
    }

    @Test public void oneTheIsEnough() {
        Civ.Trader t = new Civ.Trader();
        t.captain = "Captain Osk";
        t.bargain = 1;
        t.wanted = 2;
        t.sys = v.civ.homeSys;
        Civ.Colony land = new Civ.Colony();
        land.body = "Ceres";
        for (String name : new String[]{"Brass Heron", "The Brass Heron", "the Brass Heron"}) {
            t.name = name;
            for (int i = 0; i < 300; i++) {
                t.seed = i * 7919L;
                String said = v.civView.flavor(t, land);
                assertFalse(said, said.toLowerCase().contains("the the "));
                assertTrue(said, said.toLowerCase().contains("the brass heron"));
            }
            assertEquals("The Brass Heron waits", v.civView.fillLine("The {ship} waits", t, land, "Sol"));
        }
        assertEquals("Thesis", CivView.bareName("Thesis"));
    }
}
