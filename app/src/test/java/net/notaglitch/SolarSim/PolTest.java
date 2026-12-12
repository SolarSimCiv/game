package net.notaglitch.SolarSim;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

/** Phase A3: pollution per world, the focus bonus, and open vs dome farms. */
public class PolTest {
    static final int HOME = 0;

    Civ civ;
    Civ.Colony home, moon, rock;
    final Civ.Deposits dep = c -> new double[]{1.0, 1.0, 1.0, 0.0};

    void setUp() {
        civ = Civ.found(HOME, "Sol", "Home", Body.P_BIO, Civ.SP_TERRESTRIAL);
        home = civ.colony(HOME, "Home");
        home.farm = 3;
        moon = colony("Home I", 0, true);
        rock = colony("Rock", 0, false);
        rock.settled = true;
        rock.pop = 50;
        civ.res[Civ.FOOD] = 1e6;
        civ.res[Civ.CR] = 1e6;
        civ.res[Civ.METAL] = 1e6;
        civ.res[Civ.FUEL] = 1e6;
    }

    Civ.Colony colony(String body, int ptype, boolean isMoon) {
        Civ.Colony c = new Civ.Colony();
        c.sys = HOME;
        c.body = body;
        c.sysName = "Sol";
        c.ptype = ptype;
        c.moon = isMoon;
        civ.colonies.add(c);
        return c;
    }

    void days(int n) {
        for (int i = 0; i < n; i++) civ.tick(1, dep);
    }

    @Test
    public void pollutionRisesWithIndustryAndFadesSlowly() {
        setUp();
        home.port = false;
        days(5);
        assertEquals("a farm alone doesn't pollute", 0, home.pol, 1e-12);
        assertNull(civ.polLine(home));
        double farm0 = civ.farmYield(home, 1.0), cap0 = home.cap;

        home.mine = 3; // level 3: about 0.36 before any techs
        double target = civ.polTarget(home);
        assertEquals(3 * Civ.POL_MINE, target, 1e-9);
        days(30);
        double at30 = home.pol;
        days(200);
        System.out.println("POL home after 230 days of a Lv3 mine: " + String.format("%.3f", home.pol) + " (target " + String.format("%.3f", target) + ") · " + civ.polLine(home));
        assertTrue("it builds up over weeks", at30 > 0.12 && at30 < target);
        assertEquals("then settles at the target", target, home.pol, 0.01);
        assertEquals("open farms lose 40% at full pollution", farm0 * (1 - Civ.POL_FARM * home.pol), civ.farmYield(home, 1.0), 1e-9);
        assertTrue("fewer people fit on a smoggy living world", home.cap < cap0 * (1 - 0.9 * Civ.POL_HEALTH * home.pol));
        assertTrue("people grumble about it", civ.polUnrest() > 0);
        String line = civ.polLine(home);
        assertTrue(line, line.startsWith("Pollution: moderate") && line.contains("farms −14%") && line.contains("room for people"));

        // save keeps it
        Civ re = Civ.load(civ.save());
        assertEquals(home.pol, re.colony(HOME, "Home").pol, 1e-9);

        // stop mining: it fades, but slowly
        home.mine = 0;
        double before = home.pol;
        days(60);
        System.out.println("POL 60 days after the mine closed: " + String.format("%.3f", home.pol) + " · " + civ.polLine(home));
        assertTrue("still there two months later", home.pol > before * 0.7 && home.pol < before);
        assertTrue(civ.polLine(home).contains("clearing"));
        days(1500);
        assertTrue("gone in the end", home.pol < 0.01);
    }

    @Test
    public void cleanerTechsAndAStationLowerIt() {
        setUp();
        home.mine = 3;
        double t0 = civ.polTarget(home);
        civ.tech[Civ.T_RECYCLING] = true;
        civ.tech[Civ.T_ECOSYS] = true;
        civ.tech[Civ.T_CLIMATE] = true;
        double t1 = civ.polTarget(home);
        assertEquals(t0 * 0.85 * 0.7 * 0.85, t1, 1e-9);
        Civ.CraftRec st = new Civ.CraftRec();
        st.kind = Civ.K_STATION;
        st.orbit = true;
        st.sys = HOME;
        st.host = "Home";
        st.name = "Refinery";
        civ.crafts.add(st);
        assertEquals("refining moves up to the station", t1 * 0.7, civ.polTarget(home), 1e-9);
    }

    @Test
    public void focusBonusForAWorldUsedForOneThing() {
        setUp();
        moon.mine = 2;
        assertEquals(Civ.F_MINE, civ.focus(moon));
        assertEquals(Civ.FOCUS, civ.focusMul(moon, Civ.F_MINE), 1e-12);
        assertEquals("Focus: mining +20%", civ.focusLine(moon));
        home.port = false;
        assertEquals(Civ.F_FARM, civ.focus(home));

        // science: a clean telescope-only moon gets the bonus; a telescope on a mined moon gets neither the bonus nor a clear view
        Civ.Colony scope = colony("Home II", 0, true);
        scope.scope = true;
        assertEquals(Civ.F_SCOPE, civ.focus(scope));
        days(1);
        double sci0 = civ.prod[Civ.SCI];
        scope.scope = false;
        days(1);
        double perScope = sci0 - civ.prod[Civ.SCI];
        scope.scope = true;
        scope.mine = 3; // still clean on its first day: only the focus differs
        scope.pol = 0;
        days(1);
        double withMine = civ.prod[Civ.SCI];
        scope.scope = false;
        days(1);
        double perMixed = withMine - civ.prod[Civ.SCI];
        scope.scope = true;
        System.out.println(String.format("SCOPE alone %.3f sci/day, on a mined moon %.3f", perScope, perMixed));
        assertEquals("a telescope alone does 20% better", Civ.FOCUS, perScope / perMixed, 0.01);
        days(200);
        assertEquals(Civ.F_NONE, civ.focus(scope));
        assertTrue(civ.focusLine(scope).startsWith("Focus: none"));
        double view = Civ.scopeView(scope);
        System.out.println(String.format("SCOPE alone %.2f sci/day · on a mined moon at pollution %.2f: view %.2f · %s", perScope, scope.pol, view, civ.polLine(scope)));
        assertEquals("a polluted base sees 15% less", 1 - Civ.POL_SCOPE, view, 1e-9);
        assertTrue(civ.polLine(scope).contains("telescope view −15%"));
        assertEquals(view, civ.scopeViewSys(HOME), 1e-12);
    }

    /** A4: the home moon goal needs a mining rig and a telescope base, which may share one moon */
    @Test
    public void homeMoonGoalAllowsASharedMoon() {
        setUp();
        civ.homeMoons = 1;
        civ.homeMoonsMined = 1;
        civ.homeMoonsScoped = 0;
        assertFalse("a mine alone isn't enough, even with one moon", civ.homeMoonsReady());
        civ.homeMoonsScoped = 1; // the same moon carries both
        assertTrue(civ.homeMoonsReady());
        civ.homeMoons = 3;
        civ.homeMoonsMined = 0;
        assertFalse("a telescope alone isn't enough", civ.homeMoonsReady());
        civ.homeMoonsMined = 1;
        assertTrue(civ.homeMoonsReady());
        // sharing costs the telescope its focus bonus and, once the dust builds up, some of its view
        moon.mine = 3;
        moon.scope = true;
        assertEquals(Civ.F_NONE, civ.focus(moon));
        days(150);
        assertTrue(Civ.scopeView(moon) < 0.9);
    }

    @Test
    public void openAndDomeFarms() {
        setUp();
        assertTrue("the homeworld (a bio world) has open farms", civ.openFarm(home));
        assertFalse("a rock world gets dome farms", civ.openFarm(rock));
        assertNull(civ.farmMats(home, 2));
        double[] dm = civ.farmMats(rock, 0);
        assertNotNull(dm);
        assertTrue("dome farms need silicates and water", dm[Materials.K_SILICATES] > 0 && dm[Materials.K_WATER] > 0);
        assertEquals(civ.farmUpkeep() * 1.5, civ.farmUpkeep(rock), 1e-12);
        assertEquals(civ.farmUpkeep(), civ.farmUpkeep(home), 1e-12);
        // pollution can't reach a dome
        double d0 = civ.farmYield(rock, 1.0);
        rock.pol = 0.8;
        assertEquals(d0, civ.farmYield(rock, 1.0), 1e-12);
        // Crop Genetics helps open farms, Habitat Domes helps domes
        double o0 = civ.farmYield(home, 1.0);
        civ.tech[Civ.T_CROPS] = true;
        assertEquals(o0 * 1.3, civ.farmYield(home, 1.0), 1e-9);
        assertEquals(d0, civ.farmYield(rock, 1.0), 1e-12);
        civ.tech[Civ.T_DOMES] = true;
        assertEquals(d0 * 1.2, civ.farmYield(rock, 1.0), 1e-9);
        // robots: power plants, no domes, no pollution on them
        Civ bot = Civ.found(HOME, "Sol", "Home", Body.P_BIO, Civ.SP_ROBOTIC);
        Civ.Colony bh = bot.colony(HOME, "Home");
        assertFalse(bot.openFarm(bh));
        assertNull(bot.farmMats(bh, 0));
        double p0 = bot.farmYield(bh, 1.0);
        bh.pol = 1;
        assertEquals(p0, bot.farmYield(bh, 1.0), 1e-12);
    }

    /** the homeworld's own spaceport doesn't pollute: a fresh game starts clean */
    @Test
    public void aFreshHomeworldIsClean() {
        Civ c = Civ.found(0, "Sol", "Home", Body.P_BIO, Civ.SP_TERRESTRIAL);
        Civ.Colony home = c.colony(0, "Home");
        assertNotNull(home);
        assertTrue(home.port);
        assertEquals(0, c.polTarget(home), 1e-12);
        assertNull(c.polLine(home));
        Civ.Colony away = new Civ.Colony();
        away.sys = 0;
        away.body = "Home II";
        away.port = true;
        assertEquals(Civ.POL_PORT, c.polTarget(away), 1e-12); // any other spaceport still does
    }

    /** the tutorial's drop step lets a telescope join a mined moon and a mine join a scoped one, never two of a kind */
    @Test
    public void tutorialLetsAMoonHoldBoth() {
        assertTrue(CivView.tutDropFree(null, Civ.P_MINE));
        assertTrue(CivView.tutDropFree(null, Civ.P_SCOPE));
        Civ.Colony scoped = new Civ.Colony();
        scoped.scope = true;
        assertTrue("a mine may join a telescope placed first", CivView.tutDropFree(scoped, Civ.P_MINE));
        assertFalse(CivView.tutDropFree(scoped, Civ.P_SCOPE));
        Civ.Colony mined = new Civ.Colony();
        mined.mine = 1;
        assertTrue("a telescope may join a mine", CivView.tutDropFree(mined, Civ.P_SCOPE));
        assertFalse(CivView.tutDropFree(mined, Civ.P_MINE));
    }
}
