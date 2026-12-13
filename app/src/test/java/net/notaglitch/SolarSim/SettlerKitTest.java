package net.notaglitch.SolarSim;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertTrue;

import android.graphics.Bitmap;
import android.graphics.Canvas;

import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.Robolectric;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.annotation.Config;

/** A colony starship brings a settler kit into the empty system it reaches (since C1 a build draws only on its own
 *  system's stockpile, and a new system has none): it can drop its settlers, and the kit comes once per ship. */
@RunWith(RobolectricTestRunner.class)
@Config(sdk = 35, manifest = Config.NONE, qualifiers = "w411dp-h891dp-xxhdpi")
@org.robolectric.annotation.GraphicsMode(org.robolectric.annotation.GraphicsMode.Mode.NATIVE)
public class SettlerKitTest {
    SimView v;
    Bitmap b;

    void frames(int n) {
        for (int i = 0; i < n; i++) v.draw(new Canvas(b));
    }

    static final Civ.Deposits NONE = new Civ.Deposits() {
        public double[] of(Civ.Colony c) {
            return new double[4];
        }

        public Materials.Comp comp(Civ.Colony c) {
            return VeinTest.comp("Silicates", 0.55, "Iron", 0.4, "Titanium", 0.05);
        }
    };

    void enter(Galaxy.StarSys st) {
        v.storeCurrentSystem();
        v.enterSystem(st);
        v.galaxyOpen = false;
        frames(2);
    }

    static double stock(Civ civ, int sys, int k) {
        double[] m = civ.matStock.get(sys);
        return m == null ? 0 : m[k];
    }

    Body settleTarget(CivView c) {
        for (Body x : v.bodies) {
            if (x.alive && !x.star && x.craft == 0 && !x.debris && c.dropBlock(x, Civ.P_SETTLE) == null) return x;
        }
        return null;
    }

    @Test
    public void starshipSettlesAnEmptySystem() throws Exception {
        TestDefaults.reset();
        CivView.flaresOn = false;
        CivView.tradersOn = false;
        CivView.starEventsOn = false;
        MainActivity a = Robolectric.buildActivity(MainActivity.class).setup().get();
        v = (SimView) ((android.view.ViewGroup) a.findViewById(android.R.id.content)).getChildAt(0);
        int w = 1080, h = 2340;
        v.measure(android.view.View.MeasureSpec.makeMeasureSpec(w, 1073741824), android.view.View.MeasureSpec.makeMeasureSpec(h, 1073741824));
        v.layout(0, 0, w, h);
        b = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888);
        frames(3);
        v.cSeed = 7919 * 4;
        v.cDirty = true;
        v.createGalaxy();
        CivView c = v.civView;
        Civ civ = v.civ;
        civ.tutStep = -1;
        civ.res[Civ.CR] = 1e6;
        frames(2);

        // an unclaimed system with a world settlers can land on
        Galaxy.StarSys st = null;
        for (Galaxy.StarSys s : v.galaxy.systems) {
            if (s.index == civ.homeSys || s.planets.size() < 2) continue;
            enter(s);
            if (settleTarget(c) != null) {
                st = s;
                break;
            }
        }
        assertNotNull("a system with a world to settle", st);
        enter(v.galaxy.systems.get(civ.homeSys));
        int sys = st.index;
        double[] kit = civ.payloadMats(Civ.P_SETTLE);
        assertTrue("the settle pod needs iron", kit[Materials.K_IRON] > 0);
        assertFalse("an empty system can't pay for a settle pod", civ.affordMats(sys, kit));

        // the starship arrives and unloads its kit, once
        Civ.Starship sh = new Civ.Starship();
        sh.from = civ.homeSys;
        sh.to = sys;
        sh.eta = 0.05;
        sh.total = 1;
        sh.name = civ.newCraftName(Civ.K_STARSHIP);
        sh.toName = st.name;
        civ.transit.add(sh);
        civ.events.clear();
        civ.tick(0.1, NONE);
        assertTrue(civ.transit.isEmpty());
        String told = null;
        for (String e : civ.events) if (e.startsWith(sh.name + " arrived")) told = e;
        assertNotNull("arrival message", told);
        assertTrue(told, told.contains("unloads a settler kit"));
        for (int i = 0; i < kit.length; i++) assertEquals("kit " + i, kit[i], stock(civ, sys, i), 1e-9);
        assertTrue(civ.affordMats(sys, kit));

        for (int d = 0; d < 5; d++) civ.tick(1, NONE);
        Civ re = Civ.load(civ.save()); // a reload keeps the kit and doesn't bring another
        for (int d = 0; d < 5; d++) re.tick(1, NONE);
        for (int i = 0; i < kit.length; i++) {
            assertEquals("no second kit " + i, kit[i], stock(civ, sys, i), 1e-9);
            assertEquals("no second kit after reload " + i, kit[i], stock(re, sys, i), 1e-9);
        }

        // it flies in and parks around a world; entering the system again brings no second kit either
        Civ.CraftRec k = null;
        for (Civ.CraftRec x : civ.crafts) if (x.name.equals(sh.name)) k = x;
        assertNotNull(k);
        enter(st);
        for (int i = 0; i < 600 && !k.orbit; i++) frames(5);
        System.out.println("KIT parked=" + k.orbit + " host=" + k.host);
        assertTrue("the starship parks", k.orbit);
        enter(v.galaxy.systems.get(civ.homeSys));
        enter(st);
        frames(20);
        for (int i = 0; i < kit.length; i++) assertEquals("no kit on re-entry " + i, kit[i], stock(civ, sys, i), 1e-9);

        // it drops its settlers and they land
        Body ship = (Body) k.body;
        assertNotNull(ship);
        Body target = k.host != null ? c.find(k.host) : null;
        if (target == null || c.dropBlock(target, Civ.P_SETTLE) != null) target = settleTarget(c);
        assertNotNull(target);
        int pods = c.pods.size();
        assertTrue("no spaceport yet: settlers come as a colonizing package", civ.colonyPackage(sys, Civ.P_SETTLE));
        double[] homeBefore = civ.matStock.get(civ.homeSys).clone(), port = civ.payloadMats(Civ.P_PORT);
        c.startDrop(ship, target, Civ.P_SETTLE);
        assertEquals("the pod is away", pods + 1, c.pods.size());
        for (int i = 0; i < kit.length; i++) assertEquals("the kit paid for it " + i, 0, stock(civ, sys, i), 1e-9);
        for (int i = 0; i < port.length; i++) assertEquals("home paid for the spaceport " + i, homeBefore[i] - port[i], stock(civ, civ.homeSys, i), 1e-9);
        Civ.Colony col = null;
        for (int i = 0; i < 2000 && (col == null || !col.settled); i++) {
            frames(5);
            col = civ.colony(sys, target.name);
        }
        System.out.println("KIT settled " + target.name + " in " + st.name + ": " + (col != null && col.settled));
        assertNotNull(col);
        assertTrue("the colony lands", col.settled);
        assertTrue("with its spaceport", col.port);
        assertTrue("lines can reach it now", Supply.hub(civ, sys));
        assertFalse("the next colony there is settlers only", civ.colonyPackage(sys, Civ.P_SETTLE));
    }
}
