package net.notaglitch.SolarSim;

import static org.junit.Assert.*;

import android.content.Context;
import java.util.*;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.TimeUnit;
import net.notaglitch.SolarSim.DedicatedServerTest.Player;
import org.junit.*;

/** Countries and cities: the same on every device, on ground their people can live on; and founding new ones, alone and together. */
public class CitiesTest {
    @AfterClass public static void done() { DedicatedServerTest.done(); }

    private static SimView galaxy(int species, long seed) {
        SimView v = new SimView(new Context());
        v.desktopSetSize(1280, 720);
        v.screen = 1;
        v.openCreate();
        v.cSpecies = species;
        v.cStars = 150;
        v.cSeed = seed;
        v.cDirty = true;
        v.createGalaxy();
        assertNotNull(v.civ);
        return v;
    }

    private static String told(SimView v, PlanetMap m, Body b) {
        StringBuilder s = new StringBuilder();
        for (Cities.City k : Cities.of(v.civView, v.civ, v.civ.homeColony(), b, m)) s.append(k.name).append(k.lon).append(' ').append(k.lat).append(k.country).append(k.capital).append('\n');
        Cities.Land l = Cities.land(v.civ, b, m, v.civView.waterCities(b));
        for (Cities.Country c : l.countries) s.append(c.name).append(c.flag).append(c.a).append(c.b).append(c.c);
        return s + Arrays.toString(l.owner);
    }

    @Test public void everyDeviceSeesTheSameWorld() {
        Set<String> worlds = new HashSet<>();
        for (int species : new int[]{Civ.SP_TERRESTRIAL, Civ.SP_AQUATIC, Civ.SP_ROBOTIC}) for (long seed = 1; seed <= 6; seed++) {
            SimView v = galaxy(species, seed);
            Body b = v.civView.find(v.civ.homeBody);
            PlanetMap m = PlanetMap.of(v.renderer, b);
            boolean wet = v.civView.waterCities(b);
            assertEquals(species == Civ.SP_AQUATIC, wet);
            String here = told(v, m, b);
            worlds.add(here);
            // on another device
            SimView w = galaxy(species, seed);
            assertEquals(here, told(w, PlanetMap.of(w.renderer, w.civView.find(w.civ.homeBody)), w.civView.find(w.civ.homeBody)));

            Cities.Land l = Cities.land(v.civ, b, m, wet);
            assertTrue(l.countries.size() + " countries", l.countries.size() >= 2 && l.countries.size() <= 8);
            Set<String> names = new HashSet<>();
            for (Cities.Country c : l.countries) assertTrue(names.add(c.name));
            int[] many = new int[l.countries.size()];
            for (int i = 0; i < l.owner.length; i++) {
                assertEquals("land belongs to someone, the rest to nobody", Cities.fits(m, i, wet), l.owner[i] >= 0);
                if (l.owner[i] >= 0) many[l.owner[i]]++;
            }
            for (int n : many) assertTrue(n > 0);

            List<Cities.City> all = Cities.of(v.civView, v.civ, v.civ.homeColony(), b, m);
            double sum = 0;
            int capitals = 0;
            for (Cities.City k : all) {
                sum += k.people;
                if (k.capital) capitals++;
                assertTrue(k.country >= 0 && k.country < l.countries.size());
                for (Cities.City o : all) if (o != k) {
                    assertNotEquals(k.name, o.name);
                    assertTrue(PlanetMap.arc(k.lon, k.lat, o.lon, o.lat) >= Cities.MERGED);
                }
            }
            assertEquals(1, capitals);
            assertEquals("cities share the people, they make none", v.civ.homeColony().pop, sum, 1e-6);
            float[] heart = v.civView.capitalAt(b);
            assertEquals("where the lights are", 0, PlanetMap.arc(heart[0], heart[1], all.get(0).lon, all.get(0).lat), 1e-5);
        }
        assertEquals("and no two worlds are alike: those of machines are those of land folk", 12, worlds.size());
    }

    @Test public void foundingHasItsRules() {
        for (int species : new int[]{Civ.SP_TERRESTRIAL, Civ.SP_AQUATIC}) {
            SimView v = galaxy(species, 9);
            Civ c = v.civ;
            Civ.Colony k = c.homeColony();
            Body b = v.civView.find(c.homeBody);
            double pop = k.pop;
            c.res[Civ.CR] = c.res[Civ.METAL] = 0;
            double[] s = Cities.findSpot(v.civView, c, k, b, 1, 0.2);
            assertNotNull(s);
            assertTrue(Cities.found(v.civView, c, k, b, s[0], s[1]).startsWith("Need"));
            assertEquals(0, c.towns.size());
            c.res[Civ.CR] = c.res[Civ.METAL] = 1e6;
            assertNotNull(Cities.found(v.civView, c, k, b, Double.NaN, 0));
            assertNotNull(Cities.found(v.civView, c, k, b, 1, 1.56));
            assertNotNull("beside the capital", Cities.found(v.civView, c, k, b, Cities.grown(v.civView, b, 1, v.civView.waterCities(b))[0][0], Cities.grown(v.civView, b, 1, v.civView.waterCities(b))[0][1]));
            double had = 1e6, dear = 0;
            for (int i = 0; i < Cities.MOST; i++) {
                double cost = Cities.cost(c, k.sys, k.body)[Civ.CR];
                assertTrue("dearer each time", cost > dear);
                dear = cost;
                s = Cities.findSpot(v.civView, c, k, b, i, 0.2);
                assertNull(Cities.found(v.civView, c, k, b, s[0], s[1]));
                assertEquals(had -= cost, c.res[Civ.CR], 1e-6);
                assertEquals(v.renderer.isLand(b, (float) s[0], (float) s[1]), species != Civ.SP_AQUATIC);
                assertNotNull("not twice in one place", Cities.found(v.civView, c, k, b, s[0], s[1]));
            }
            assertNotNull("full", Cities.block(c, k));
            assertEquals("nobody is made", pop, k.pop, 0);
            Civ back = Civ.load(c.save());
            assertEquals(Cities.MOST, back.towns.size());
            assertEquals(c.save(), back.save());
            // they grow with time
            PlanetMap m = PlanetMap.of(v.renderer, b);
            double small = 0, large = 0;
            for (Cities.City x : Cities.of(v.civView, c, k, b, m)) if (x.town == c.towns.get(0)) small = x.people;
            c.day += Cities.GROWS;
            for (Cities.City x : Cities.of(v.civView, c, k, b, m)) if (x.town == c.towns.get(0)) large = x.people;
            assertTrue(small + " then " + large, small > 0 && large > 5 * small);
        }
    }

    @Test public void oddSavesAndOrdersChangeNothing() {
        SimView v = galaxy(Civ.SP_TERRESTRIAL, 3);
        Civ c = v.civ;
        assertFalse("a galaxy without them saves as before", c.save().contains("\ntown\t"));
        String at = c.homeSys + "\t" + c.homeBody + "\t";
        for (String bad : new String[]{at + "NaN\t0\t0\tX", at + "1\t2\t0\tX", at + "1\t0\tInfinity\tX", at + "1\t0\t0\t"})
            assertEquals(bad, 0, Civ.load(c.save() + "town\t" + bad + "\n").towns.size());
        StringBuilder many = new StringBuilder(c.save());
        for (int i = 0; i < 40; i++) many.append("town\t").append(at).append(i * 0.1).append("\t0\t0\tTown").append(i).append('\n');
        assertEquals(Cities.MOST, Civ.load(many.toString()).towns.size());
        c.res[Civ.CR] = c.res[Civ.METAL] = 1e6;
        for (String bad : new String[]{"city", "city\tx\ty\t1\t1", "city\t" + c.homeSys + "\tnowhere\t1\t0", "city\t" + at + "NaN\tNaN", "city\t" + at + "1", "city\t9999\t" + c.homeBody + "\t1\t0"})
            assertFalse(bad, ModOrders.give(v, c, bad).done);
        assertEquals(0, c.towns.size());
        assertEquals(1e6, c.res[Civ.CR], 0);
    }

    /** a guest founds a city: the host checks it, and everyone has it */
    @Test public void togetherInCoop() throws Exception { together("coop"); }

    /** each player founds their own, and the server keeps them */
    @Test public void againstEachOther() throws Exception { together("vs"); }

    private static void together(String mode) throws Exception {
        DedicatedServerTest.relay();
        DedicatedHost.Options o = new DedicatedHost.Options();
        o.relay = DedicatedServerTest.RELAY;
        o.accountRequired = false;
        o.offlineRegistration = false;
        o.name = "Cities " + mode;
        o.gameMode = mode;
        o.seed = 411;
        o.newGalaxy = true;
        DedicatedHost host = new DedicatedHost(o);
        host.start();
        List<Player> all = new ArrayList<>();
        try {
            for (long t = System.currentTimeMillis(); host.code().isEmpty() && System.currentTimeMillis() - t < 10000; ) Thread.sleep(50);
            for (String tag : new String[]{"cityA" + mode, "cityB" + mode}) {
                Player p = new Player(tag);
                all.add(p);
                p.sim.joinRelayAt(DedicatedServerTest.RELAY, host.code(), "", null);
                assertTrue(tag, DedicatedServerTest.pump(all, 30000, p::joined));
            }
            Player a = all.get(0), b = all.get(1);
            boolean vs = mode.equals("vs");
            if (vs) a.sim.civ.res[Civ.CR] = a.sim.civ.res[Civ.METAL] = 900;
            else on(host, () -> host.sim.civ.res[Civ.CR] = host.sim.civ.res[Civ.METAL] = 900);
            assertTrue(DedicatedServerTest.pump(all, 15000, () -> a.sim.civ.res[Civ.CR] > 800));
            Body home = a.sim.civView.find(a.sim.civ.homeBody);
            double[] s = Cities.findSpot(a.sim.civView, a.sim.civ, a.sim.civ.homeColony(), home, 2, 0.1);
            a.sim.civView.order("city", a.sim.civ.homeSys, a.sim.civ.homeBody, s[0], s[1]);
            assertTrue("a has it", DedicatedServerTest.pump(all, 15000, () -> a.sim.civ.towns.size() == 1 && (vs || b.sim.civ.towns.size() == 1)));
            assertTrue(a.sim.civ.res[Civ.CR] < 800);
            String line = a.sim.civ.towns.get(0).line();
            assertTrue("and so has the server", DedicatedServerTest.pump(all, 40000, () -> {
                try {
                    return on(host, () -> {
                        if (!vs) return host.sim.civ.towns.size() == 1 && host.sim.civ.towns.get(0).line().equals(line);
                        for (VsGame.Profile p : host.sim.coop.vsGame.profiles.values()) if (p.civ.homeSys == a.sim.civ.homeSys) return p.civ.towns.size() == 1 && p.civ.towns.get(0).line().equals(line);
                        return false;
                    });
                } catch (Exception e) {
                    throw new AssertionError(e);
                }
            }));
            if (vs) assertEquals("b's people have none", 0, b.sim.civ.towns.size());
            else {
                b.sim.coop.order("city\t" + b.sim.civ.homeSys + "\t" + b.sim.civ.homeBody + "\t" + s[0] + "\t" + s[1]);
                DedicatedServerTest.pump(all, 2000, () -> false);
                assertEquals("the host refuses a second in the same place", Integer.valueOf(1), on(host, () -> host.sim.civ.towns.size()));
                assertEquals(line, b.sim.civ.towns.get(0).line());
            }
            for (Player p : all) p.sim.leaveCoop();
        } finally {
            host.stop();
        }
    }

    private static <T> T on(DedicatedHost host, java.util.function.Supplier<T> ask) throws Exception {
        CompletableFuture<T> out = new CompletableFuture<>();
        host.posted.add(() -> {
            try { out.complete(ask.get()); } catch (Throwable t) { out.completeExceptionally(t); }
        });
        return out.get(15, TimeUnit.SECONDS);
    }
}
