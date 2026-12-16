package net.notaglitch.SolarSim;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

import java.util.HashMap;

import org.junit.Before;
import org.junit.Test;

/** Phase Y1: a Dyson collector earns by its star's light, robots draw energy from it, and the star card shows the swarm's stage */
public class DysonTest {
    static final int HOME = 0, SUNLIKE = 1, BLUE = 2, RED = 3, RELIC = 4;
    final HashMap<Integer, Integer> kinds = new HashMap<>();

    final Civ.Specials stars = new Civ.Specials() {
        public int tag(int sys, String body) {
            return 0;
        }

        public int special(int sys) {
            return sys == RELIC ? Galaxy.S_RELIC : -1;
        }

        public int starKind(int sys) {
            Integer k = kinds.get(sys);
            return k == null ? -1 : k;
        }

        public int ptype(int sys, String body) {
            return -1;
        }

        public boolean ringed(int sys, String body) {
            return false;
        }

        public String parentOf(int sys, String body) {
            return null;
        }

        public int jumps(int a, int b) {
            return Math.abs(a - b); // systems on a line: 0, 1, 2, ...
        }
    };

    static final Civ.Deposits NONE = c -> new double[4];

    @Before
    public void setUp() {
        TestDefaults.reset();
        Supply.eventsOn = false;
        Strand.on = false;
        kinds.put(HOME, 2);
        kinds.put(SUNLIKE, 2);
        kinds.put(BLUE, 3);
        kinds.put(RED, 0);
        kinds.put(RELIC, 2);
    }

    Civ civ(int species) {
        Civ civ = Civ.found(HOME, "Sol", "Home", Body.P_BIO, species);
        civ.specials = stars;
        civ.tech[Civ.T_DYSON] = true;
        civ.res[Civ.CR] = 100000;
        return civ;
    }

    static Civ.CraftRec collector(Civ civ, int sys) {
        Civ.CraftRec k = new Civ.CraftRec();
        k.kind = Civ.K_DYSON;
        k.sys = sys;
        k.orbit = true;
        k.host = "Star" + sys;
        k.name = civ.newCraftName(Civ.K_DYSON);
        civ.crafts.add(k);
        return k;
    }

    /** what one collector at this star adds to a day's output */
    static double[] gain(Civ civ, int sys) {
        civ.tick(1, NONE);
        double[] before = civ.prod.clone();
        Civ.CraftRec k = collector(civ, sys);
        civ.tick(1, NONE);
        double[] d = new double[before.length];
        for (int i = 0; i < d.length; i++) d[i] = civ.prod[i] - before[i];
        civ.crafts.remove(k);
        return d;
    }

    @Test
    public void brighterStarsEarnMore() {
        Civ civ = civ(Civ.SP_TERRESTRIAL);
        double sun = gain(civ, SUNLIKE)[Civ.CR], blue = gain(civ, BLUE)[Civ.CR], red = gain(civ, RED)[Civ.CR], relic = gain(civ, RELIC)[Civ.CR];
        assertEquals("a Sun-like star pays the old 30 credits", Civ.DYSON_CR * civ.mul(Civ.E_DYSON), sun, 0.01);
        assertEquals("a blue giant pays 3x", 3 * sun, blue, 0.01);
        assertEquals("a red dwarf pays 0.35x", 0.35 * sun, red, 0.01);
        assertEquals("a Dyson Relic still doubles", 2 * sun, relic, 0.01);
        assertTrue("science follows the light too", gain(civ, BLUE)[Civ.SCI] > 2.9 * gain(civ, SUNLIKE)[Civ.SCI]);
        assertEquals("organics get no energy from it", 0, gain(civ, SUNLIKE)[Civ.FOOD], 1e-9);
    }

    @Test
    public void unknownStarCountsAsSunLike() {
        Civ civ = civ(Civ.SP_TERRESTRIAL);
        assertEquals(1.0, civ.starLight(99), 1e-9);
        civ.specials = null;
        assertEquals(1.0, civ.dysonLight(BLUE), 1e-9);
    }

    @Test
    public void robotsDrawEnergy() {
        Civ civ = civ(Civ.SP_ROBOTIC);
        double[] g = gain(civ, SUNLIKE);
        assertEquals("energy from a Sun-like star", Civ.DYSON_ENERGY * civ.mul(Civ.E_DYSON), g[Civ.FOOD], 0.01);
        assertEquals("and the credits as well", Civ.DYSON_CR * civ.mul(Civ.E_DYSON), g[Civ.CR], 0.01);
        assertEquals("a blue giant gives 3x the energy", 3 * g[Civ.FOOD], gain(civ, BLUE)[Civ.FOOD], 0.01);
    }

    @Test
    public void stagesNeedTheirTech() {
        assertEquals(0, Civ.swarmStage(0, true, true));
        assertEquals(1, Civ.swarmStage(3, true, true));
        assertEquals(2, Civ.swarmStage(4, true, true));
        assertEquals(3, Civ.swarmStage(8, true, true));
        assertEquals(4, Civ.swarmStage(15, true, true));
        assertEquals("no frame without Swarm Logistics", 2, Civ.swarmStage(20, false, true));
        assertEquals("no sphere without Matrioshka Shells", 3, Civ.swarmStage(20, true, false));
        for (int n = 0; n <= 30; n++) assertEquals("drawing and play use one rule", Civ.swarmStage(n, true, true), CivView.swarmTier(n, true, true));
    }

    static void collectors(Civ civ, int sys, int n) {
        for (int i = 0; i < n; i++) collector(civ, sys);
    }

    @Test
    public void aSwarmPowersIonDrivesLeavingIt() {
        Civ civ = civ(Civ.SP_TERRESTRIAL);
        civ.tech[Civ.T_ION] = true;
        civ.res[Civ.FUEL] = 0;
        double fuel = Drive.fuel(civ, Drive.ION, 1, 0, 1);
        assertTrue(fuel > 0);
        collectors(civ, BLUE, 3);
        assertTrue("rings aren't a hub yet", !civ.hub(BLUE));
        assertTrue("no water, no ion trip", !Drive.fuelled(civ, Drive.ION, BLUE, fuel, -1, 0));
        collector(civ, BLUE);
        assertTrue("a swarm is", civ.hub(BLUE));
        assertTrue("an ion drive leaves without water", Drive.fuelled(civ, Drive.ION, BLUE, fuel, -1, 0));
        assertEquals("picked when it's the only drive with fuel", Drive.ION, Drive.pick(civ, Drive.ION, BLUE, 1, 0, 1, -1, 0));
        double kick = Drive.fuel(civ, Drive.KICK, 1, 0, 1);
        assertEquals("a kick stage still burns its share", kick * 0.35 / 0.45, Drive.powered(civ, Drive.KICK, BLUE, kick), 1e-9);
        assertEquals("a chemical drive isn't helped", 5.0, Drive.powered(civ, Drive.CHEM, BLUE, 5), 1e-9);
        assertEquals("nor an ion drive leaving another system", 5.0, Drive.powered(civ, Drive.ION, RED, 5), 1e-9);
        civ.addMat(BLUE, Materials.K_WATER, 10);
        Drive.burn(civ, Drive.ION, BLUE, fuel, -1, 0);
        assertEquals("and burns none", 10, Drive.stock(civ, BLUE, Materials.K_WATER), 1e-9);
    }

    @Test
    public void aSwarmSpeedsSitesAndMines() {
        Civ civ = civ(Civ.SP_TERRESTRIAL);
        double[] lots = new double[Materials.NKEY];
        java.util.Arrays.fill(lots, 5000);
        civ.matStock.put(HOME, lots);
        Sites.start(civ, null, HOME, Civ.K_RING);
        Sites.day(civ, null, 1);
        double plain = Sites.at(civ, HOME, Civ.K_RING).got[Materials.K_IRON];
        collectors(civ, HOME, 4);
        Sites.day(civ, null, 1);
        double powered = Sites.at(civ, HOME, Civ.K_RING).got[Materials.K_IRON] - plain;
        assertEquals("a swarm's system builds 1.5x as fast", 1.5 * plain, powered, 1e-6);
    }

    @Test
    public void aFrameLiftsFromItsStar() {
        Civ civ = civ(Civ.SP_TERRESTRIAL);
        collectors(civ, BLUE, 8);
        civ.tick(1, NONE);
        assertEquals("no lifting without Swarm Logistics", 0, Drive.stock(civ, BLUE, Materials.K_HE3), 1e-9);
        civ.tech[Civ.T_SWARM] = true;
        for (int d = 0; d < 10; d++) civ.tick(1, NONE);
        assertEquals("a frame at a blue giant lifts 6 helium-3 a day", 60, Drive.stock(civ, BLUE, Materials.K_HE3), 1e-6);
        double exo = civ.prod[Civ.EXO];
        collectors(civ, BLUE, 7);
        civ.tech[Civ.T_MATRIOSHKA] = true;
        civ.tick(1, NONE);
        assertEquals("a sphere lifts twice as much", 72, Drive.stock(civ, BLUE, Materials.K_HE3), 1e-6);
        assertTrue("and exotics come with it", civ.prod[Civ.EXO] >= exo + Civ.LIFT_EXO * 3 - 1e-9);
        assertEquals("a swarm alone lifts nothing", 0, civ.lift(SUNLIKE), 1e-9);
    }

    @Test
    public void aSwarmKeepsItsRobotsLit() {
        double[] dormant = new double[2];
        for (int run = 0; run < 2; run++) {
            Civ civ = civ(Civ.SP_ROBOTIC);
            Civ.Colony hc = civ.homeColony();
            hc.farm = 0;
            civ.res[Civ.FOOD] = 0;
            if (run == 1) for (int i = 0; i < 4; i++) collector(civ, HOME).blackout = 9999; // scorched: no energy, still a swarm
            for (int d = 0; d < 60; d++) civ.tick(1, NONE);
            assertTrue("a blackout either way", civ.famine);
            dormant[run] = hc.dormant;
        }
        assertTrue("units power down without a swarm", dormant[0] > 1);
        assertEquals("but stay lit in a swarm's system", 0, dormant[1], 1e-9);
    }

    /** a frame (or, with {@code sphere}, a sphere) of yours at this star */
    static void frame(Civ civ, int sys, boolean sphere) {
        civ.tech[Civ.T_SWARM] = true;
        civ.tech[Civ.T_MATRIOSHKA] |= sphere;
        collectors(civ, sys, sphere ? 15 : 8);
    }

    @Test
    public void aFrameShadesOrganicFields() {
        Civ civ = civ(Civ.SP_TERRESTRIAL);
        civ.homeColony().farm = 3;
        civ.tick(1, NONE);
        double food = civ.prod[Civ.FOOD];
        assertTrue(food > 0);
        frame(civ, HOME, false);
        civ.tick(1, NONE);
        assertEquals("a frame takes a quarter of the open fields' harvest", 0.75 * food, civ.prod[Civ.FOOD], 0.01 * food);
        collectors(civ, HOME, 7);
        civ.tech[Civ.T_MATRIOSHKA] = true;
        civ.tick(1, NONE);
        assertEquals("a sphere takes 60%", 0.4 * food, civ.prod[Civ.FOOD], 0.01 * food);
        assertEquals("another system's sky is untouched", 0, civ.dimming(BLUE), 1e-9);
        Civ robots = civ(Civ.SP_ROBOTIC);
        frame(robots, HOME, true);
        assertEquals("robots grow nothing and lose nothing", 0, robots.dimming(HOME), 1e-9);
    }

    static Civ.Rival rival(Civ civ, int species, int sys) {
        Civ.Rival r = new Civ.Rival();
        r.id = civ.rivals.size() + 1;
        r.name = "Velari";
        r.species = species;
        r.met = true;
        civ.rivals.add(r);
        Civ.RCol c = new Civ.RCol();
        c.rival = r.id;
        c.sys = sys;
        c.body = "Their world";
        civ.rcols.add(c);
        return r;
    }

    @Test
    public void neighboursFearADarkenedStarAndRobotsCovetIt() {
        Civ civ = civ(Civ.SP_TERRESTRIAL);
        Civ.Rival r = rival(civ, Civ.SP_TERRESTRIAL, BLUE);
        assertEquals("no swarm, no tension", 0, Diplomacy.swarmTension(civ, null, r), 1e-9);
        collectors(civ, BLUE, 7);
        assertEquals("a swarm doesn't darken the sky", 0, Diplomacy.swarmTension(civ, null, r), 1e-9);
        civ.events.clear();
        double mood = r.mood;
        collector(civ, BLUE);
        civ.tech[Civ.T_SWARM] = true;
        assertEquals("a frame", Diplomacy.FRAME_TENSION, Diplomacy.swarmTension(civ, null, r), 1e-9);
        assertTrue("it's in the news once", civ.events.size() == 1 && civ.events.get(0).contains("alarmed"));
        assertTrue("and a first shock", r.mood < mood);
        Diplomacy.swarmTension(civ, null, r);
        assertEquals("only once", 1, civ.events.size());
        assertTrue(Diplomacy.wants(civ, r).contains("frightens"));
        collectors(civ, BLUE, 7);
        civ.tech[Civ.T_MATRIOSHKA] = true;
        assertEquals("a sphere weighs more", Diplomacy.SPHERE_TENSION, Diplomacy.swarmTension(civ, null, r), 1e-9);
        assertEquals("and is news again", 2, civ.events.size());
        assertEquals("one far away isn't felt", 0, Diplomacy.swarmTension(civ, null, rival(civ, Civ.SP_TERRESTRIAL, RED)), 1e-9);
        Civ.Rival bots = rival(civ, Civ.SP_ROBOTIC, BLUE);
        assertEquals("robots want it more", Diplomacy.SPHERE_TENSION * Diplomacy.ROBOT_ENVY, Diplomacy.swarmTension(civ, null, bots), 1e-9);
        assertTrue(Diplomacy.wants(civ, bots).contains("covet"));
    }

    static final int FAR = 9;

    @Test
    public void aSphereBeamsPowerThreeJumps() {
        Civ civ = civ(Civ.SP_TERRESTRIAL);
        civ.addMat(FAR, Materials.K_WATER, 1);
        civ.addMat(RELIC, Materials.K_WATER, 1);
        frame(civ, BLUE, false);
        assertTrue("a frame powers only its own system", civ.hub(BLUE) && !civ.hub(HOME));
        collectors(civ, BLUE, 7);
        civ.tech[Civ.T_MATRIOSHKA] = true;
        civ.day += 1; // the beam is worked out again each day
        assertTrue("a sphere reaches home, 2 jumps away", civ.hub(HOME) && civ.beamed(HOME));
        assertTrue("and 2 jumps the other way", civ.hub(RELIC));
        assertTrue("but not 7 jumps", !civ.hub(FAR));
        civ.tech[Civ.T_ION] = true;
        assertEquals("an ion drive leaves home without water now", 0, Drive.powered(civ, Drive.ION, HOME, 5), 1e-9);
    }

    @Test
    public void aSphereDoublesScienceAndShields() {
        Civ civ = civ(Civ.SP_TERRESTRIAL);
        frame(civ, HOME, false);
        civ.tick(1, NONE);
        double sci = civ.homeColony().net[Civ.SCI];
        assertTrue(sci > 0);
        assertTrue("a frame doesn't shield", !civ.shielded(HOME));
        collectors(civ, HOME, 7);
        civ.tech[Civ.T_MATRIOSHKA] = true;
        civ.tick(1, NONE);
        assertEquals("a sphere doubles the science made in its system", 2 * sci, civ.homeColony().net[Civ.SCI], 0.02 * sci);
        assertTrue("and catches its star's flares", civ.shielded(HOME));
        Civ far = civ(Civ.SP_TERRESTRIAL); // measured away from home: a sphere at home dims the fields, and the unrest would blur it
        frame(far, BLUE, true);
        double[] g = gain(far, BLUE);
        assertEquals("one more collector there thinks twice as hard", 2 * Civ.DYSON_SCI * 3 * far.sciMulNow() * far.mul(Civ.E_DYSON) * Civ.SCI_RATE, g[Civ.SCI], 0.01);
    }

    @Test
    public void robotsLiveOnTheShell() {
        Civ civ = civ(Civ.SP_ROBOTIC);
        frame(civ, HOME, false);
        civ.tick(1, NONE);
        double cap = civ.homeColony().cap;
        collectors(civ, HOME, 7);
        civ.tech[Civ.T_MATRIOSHKA] = true;
        civ.tick(1, NONE);
        assertTrue("room for about 3B more units", civ.homeColony().cap > cap + 0.5 * Civ.SPHERE_CAP);
        Civ organics = civ(Civ.SP_TERRESTRIAL);
        frame(organics, HOME, false);
        organics.tick(1, NONE);
        double oc = organics.homeColony().cap;
        collectors(organics, HOME, 7);
        organics.tech[Civ.T_MATRIOSHKA] = true;
        organics.tick(1, NONE);
        assertEquals("organics don't live on it", oc, organics.homeColony().cap, 1e-6);
    }

    @Test
    public void theGateNeedsASphere() {
        Civ civ = civ(Civ.SP_TERRESTRIAL);
        civ.tech[Civ.T_GATE] = true;
        assertTrue(civ.gateBlock(BLUE).startsWith("The Ascension Gate draws on a whole star"));
        String msg = Sites.start(civ, null, BLUE, Civ.K_GATE);
        assertEquals("no site without a sphere", civ.gateBlock(BLUE), msg);
        assertTrue(Sites.at(civ, BLUE, Civ.K_GATE) == null);
        frame(civ, BLUE, false);
        assertTrue("it says how far along you are", civ.gateBlock(BLUE).contains("8 of 15 collectors, and Matrioshka Shells"));
        collectors(civ, BLUE, 7);
        civ.tech[Civ.T_MATRIOSHKA] = true;
        assertEquals(null, civ.gateBlock(BLUE));
        Sites.start(civ, null, BLUE, Civ.K_GATE);
        assertTrue("a sphere's system takes a Gate site", Sites.at(civ, BLUE, Civ.K_GATE) != null);
        assertTrue("but not the system next door", civ.gateBlock(SUNLIKE) != null);
    }

    @Test
    public void starCardShowsStageAndNext() {
        Civ civ = civ(Civ.SP_TERRESTRIAL);
        assertTrue(civ.swarmCard(BLUE).get(0).startsWith("Light for collectors ×3"));
        assertEquals("No collectors here yet · 1 more → Dyson rings", civ.swarmCard(BLUE).get(1));
        for (int i = 0; i < 5; i++) collector(civ, BLUE);
        assertEquals("5 collectors · Dyson swarm · 3 more → Dyson frame (needs Swarm Logistics)", civ.swarmCard(BLUE).get(1));
        for (int i = 0; i < 3; i++) collector(civ, BLUE);
        assertEquals("8 collectors · Dyson swarm · a frame needs Swarm Logistics", civ.swarmCard(BLUE).get(1));
        civ.tech[Civ.T_SWARM] = true;
        assertEquals("8 collectors · Dyson frame · 7 more → Dyson sphere (needs Matrioshka Shells)", civ.swarmCard(BLUE).get(1));
        assertTrue(civ.swarmCard(BLUE).get(2).startsWith("Now: star lifting") && civ.swarmCard(BLUE).get(2).endsWith("(+6.0 helium-3 a day)"));
        assertTrue(civ.swarmCard(BLUE).get(3).startsWith("Next, Dyson sphere: "));
        Civ robots = civ(Civ.SP_ROBOTIC);
        assertTrue(robots.swarmCard(SUNLIKE).get(0).contains("energy"));
    }
}
