package net.notaglitch.SolarSim;

import static org.junit.Assert.*;

import android.content.Context;
import java.util.*;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.TimeUnit;
import net.notaglitch.SolarSim.DedicatedServerTest.Player;
import org.junit.*;

/** Zoning cities: balanced ones change nothing, others a little of one thing for a little of the rest; alone and together. */
public class ZoningTest {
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
        return v;
    }

    private static List<Cities.City> cities(SimView v, Civ c) {
        Body b = v.civView.find(c.homeBody);
        return Cities.of(v.civView, c, c.homeColony(), b, PlanetMap.of(v.renderer, b));
    }

    private static String zone(SimView v, Civ c, String city, String plan) {
        return Cities.zone(v.civView, c, c.homeColony(), v.civView.find(c.homeBody), city, plan);
    }

    private static void days(Civ c, int n) { for (int i = 0; i < n; i++) c.tick(1, world -> new double[]{1, 1, 1, 1}); }

    /** the same galaxy without a number that is worked out from it */
    private static Civ twin(Civ c) {
        Civ t = Civ.load(c.save());
        assertNotNull(t);
        t.galaxyRef = c.galaxyRef;
        t.specials = c.specials;
        return t;
    }

    @Test public void aBalancedCityChangesNoNumber() {
        for (int species : new int[]{Civ.SP_TERRESTRIAL, Civ.SP_AQUATIC, Civ.SP_ROBOTIC}) {
            SimView v = galaxy(species, 21);
            Civ a = twin(v.civ), b = twin(v.civ);
            for (Cities.City k : cities(v, b)) assertNull(zone(v, b, k.name, Zones.PATTERN));
            assertEquals("what is there anyway isn't kept", 0, b.plans.size());
            // painted over and back: the same again once it is built
            Cities.City first = cities(v, b).get(0);
            assertNull(zone(v, b, first.name, "IIIIII"));
            assertNull(zone(v, b, first.name, Zones.PATTERN));
            assertEquals(1, b.plans.size());
            b.plans.get(0).since = new double[b.plans.get(0).since.length];
            Arrays.fill(b.plans.get(0).since, -99);
            days(a, 300);
            days(b, 300);
            b.plans.clear();
            assertEquals(a.save(), b.save());
        }
    }

    /** nothing a whole civilization makes, and nobody's number, changes by more than a tenth, whatever is painted */
    @Test public void theMostIsATenth() {
        String[] what = {"room", "credits", "structurals", "food", "science", "growth"};
        for (int species : new int[]{Civ.SP_TERRESTRIAL, Civ.SP_ROBOTIC}) {
            SimView v = galaxy(species, 22);
            Civ plain = twin(v.civ);
            plain.homeColony().pop = 30;
            plain.day = 100;
            Civ start = twin(plain);
            days(plain, 900);
            double[] was = numbers(plain);
            for (int z = 0; z < Zones.MANY; z++) {
                Civ c = twin(start);
                for (Cities.City k : cities(v, c)) assertNull(zone(v, c, k.name, String.valueOf(Zones.LETTERS.charAt(z)).repeat(10)));
                double[] first = Cities.zoned(c, c.homeColony());
                assertNull("nothing is built on the first day", first);
                days(c, 500);
                for (Cities.City k : cities(v, c)) assertNull(zone(v, c, k.name, String.valueOf(Zones.LETTERS.charAt(z)).repeat(10))); // those that came since
                days(c, 400);
                double[] now = numbers(c);
                StringBuilder s = new StringBuilder(Zones.NAMES[z]);
                for (int i = 0; i < now.length; i++) {
                    double by = was[i] == 0 ? 0 : now[i] / was[i] - 1;
                    s.append(String.format(Locale.US, "  %s %+.1f%%", what[i], by * 100));
                    assertTrue(s.toString(), Math.abs(by) <= 0.1);
                }
                System.out.println("ZONES " + species + " " + s);
                double[] e = c.homeColony().zoned;
                double sum = 0;
                for (double x : e) sum += x;
                assertEquals("what one gives, the others take", 0, sum, 1e-9);
                assertTrue(e[z] > 0.045);
                if (z < 5) assertTrue(s + " helps itself", now[z] > was[z]);
            }
        }
    }

    private static double[] numbers(Civ c) {
        Civ.Colony k = c.homeColony();
        return new double[]{k.cap, k.net[Civ.CR], c.prod[Civ.METAL], c.prod[Civ.FOOD], c.prod[Civ.SCI]};
    }

    @Test public void foundedCitiesWaitForTheirZones() {
        SimView v = galaxy(Civ.SP_TERRESTRIAL, 23);
        Civ c = v.civ;
        c.res[Civ.CR] = c.res[Civ.METAL] = 1e5;
        Body b = v.civView.find(c.homeBody);
        double[] s = Cities.findSpot(v.civView, c, c.homeColony(), b, 2, 0.2);
        assertNull(Cities.found(v.civView, c, c.homeColony(), b, s[0], s[1]));
        String name = c.towns.get(0).name;
        assertEquals(-1, Zones.zone("", true, 0));
        c.day += Cities.GROWS;
        assertNull(Cities.zoned(c, c.homeColony()));
        assertNull(zone(v, c, name, "I"));
        assertNull("not built yet", Cities.zoned(c, c.homeColony()));
        c.day += Zones.DAYS / 2;
        double half = Cities.zoned(c, c.homeColony())[Zones.INDUSTRY];
        c.day += Zones.DAYS / 2;
        double all = Cities.zoned(c, c.homeColony())[Zones.INDUSTRY];
        assertTrue(all > 0);
        assertEquals(all, 2 * half, 1e-9);
        assertNull(zone(v, c, name, "IF"));
        assertEquals("the first block goes on as it was", all, Cities.zoned(c, c.homeColony())[Zones.INDUSTRY], 1e-9);
        assertNull(zone(v, c, name, Zones.PATTERN));
        c.day += Zones.DAYS;
        assertNull("zoned for me is balanced", Cities.zoned(c, c.homeColony()));
    }

    @Test public void lightsBelongToTheirCity() {
        for (long seed = 30; seed < 36; seed++) {
            SimView v = galaxy(Civ.SP_TERRESTRIAL, seed);
            Civ c = v.civ;
            for (double pop : new double[]{20, 400, 90000}) {
                c.homeColony().pop = pop;
                c.plans.clear();
                List<Cities.City> all = cities(v, c);
                for (Cities.City k : all) {
                    assertNull(zone(v, c, k.name, "PPPPPPPPPP"));
                    c.plans.get(c.plans.size() - 1).since = new double[10];
                }
                c.day = 1000;
                double[] e = Cities.zoned(c, c.homeColony());
                double[] whole = new double[Zones.MANY];
                for (Cities.City k : all) Zones.add(whole, "PPPPPPPPPP", new double[10], false, Zones.blocks(Zones.size(k.people)), 1000, 1, k.people / pop);
                assertArrayEquals("each counts by its people", Zones.effects(whole), e, 1e-9);
                assertEquals(c.plans.size(), Civ.load(c.save()).plans.size());
            }
        }
    }

    @Test public void savesAndOddOrders() {
        SimView v = galaxy(Civ.SP_TERRESTRIAL, 24);
        Civ c = v.civ;
        assertFalse("a galaxy without them saves as before", c.save().contains("\nzones\t"));
        String city = cities(v, c).get(0).name, at = "zone\t" + c.homeSys + "\t" + c.homeBody + "\t" + city + "\t";
        for (String bad : new String[]{"zone", at, at + "HX", at + "HHHHHHHHHHH", at + "h", "zone\tx\ty\tz\tH", "zone\t" + c.homeSys + "\t" + c.homeBody + "\tNowhere\tH", "zone\t9999\t" + c.homeBody + "\t" + city + "\tH", "zone\t" + c.homeSys + "\tnowhere\t" + city + "\tH"})
            assertFalse(bad, ModOrders.give(v, c, bad).done);
        assertEquals(0, c.plans.size());
        c.day = 12.3456;
        assertTrue(ModOrders.give(v, c, at + "IIFF").done);
        Civ back = Civ.load(c.save());
        assertEquals(c.save(), back.save());
        assertEquals("what is farmed anyway isn't kept", "II-F", back.plans.get(0).blocks);
        String start = "zones\t" + c.homeSys + "\t" + c.homeBody + "\t";
        String none = c.save().replaceAll("(?m)^zones[^\\n]*\\n", "");
        for (String bad : new String[]{start + city + "\t1\tIQ\t1\t1", start + city + "\t1\tI\tNaN", start + "\t1\tI\t1", start + city + "\t-1\tI\t1", start + city + "\t9999999\tI\t1", start + city + "\t1\t\t"})
            assertEquals(bad, 0, Civ.load(none + bad + "\n").plans.size());
        assertEquals("not two for the same lights", 1, Civ.load(none + start + "A\t3\tI\t1\n" + start + "B\t2\tI\t1\n" + start + "A\t4\tI\t1\n").plans.size());
    }

    @Test public void togetherInCoop() throws Exception { together("coop"); }
    @Test public void againstEachOther() throws Exception { together("vs"); }

    private static void together(String mode) throws Exception {
        DedicatedServerTest.relay();
        DedicatedHost.Options o = new DedicatedHost.Options();
        o.relay = DedicatedServerTest.RELAY;
        o.accountRequired = false;
        o.offlineRegistration = false;
        o.name = "Zones " + mode;
        o.gameMode = mode;
        o.seed = 412;
        o.newGalaxy = true;
        DedicatedHost host = new DedicatedHost(o);
        host.start();
        List<Player> all = new ArrayList<>();
        try {
            for (long t = System.currentTimeMillis(); host.code().isEmpty() && System.currentTimeMillis() - t < 10000; ) Thread.sleep(50);
            for (String tag : new String[]{"zoneA" + mode, "zoneB" + mode}) {
                Player p = new Player(tag);
                all.add(p);
                p.sim.joinRelayAt(DedicatedServerTest.RELAY, host.code(), "", null);
                assertTrue(tag, DedicatedServerTest.pump(all, 30000, p::joined));
            }
            Player a = all.get(0), b = all.get(1);
            boolean vs = mode.equals("vs");
            String city = cities(a.sim, a.sim.civ).get(0).name;
            a.sim.civView.order("zone", a.sim.civ.homeSys, a.sim.civ.homeBody, city, "IIII");
            assertTrue("a has it", DedicatedServerTest.pump(all, 15000, () -> a.sim.civ.plans.size() == 1 && (vs || b.sim.civ.plans.size() == 1)));
            String line = a.sim.civ.plans.get(0).line();
            assertTrue("and so has the server", DedicatedServerTest.pump(all, 40000, () -> {
                try {
                    return on(host, () -> {
                        if (!vs) return host.sim.civ.plans.size() == 1 && host.sim.civ.plans.get(0).line().equals(line);
                        for (VsGame.Profile p : host.sim.coop.vsGame.profiles.values()) if (p.civ.homeSys == a.sim.civ.homeSys) return p.civ.plans.size() == 1 && p.civ.plans.get(0).line().equals(line);
                        return false;
                    });
                } catch (Exception e) {
                    throw new AssertionError(e);
                }
            }));
            if (vs) assertEquals("b's cities are as they were", 0, b.sim.civ.plans.size());
            else {
                for (String bad : new String[]{"XX", "", "IIIIIIIIIIIIII"}) b.sim.coop.order("zone\t" + b.sim.civ.homeSys + "\t" + b.sim.civ.homeBody + "\t" + city + "\t" + bad);
                DedicatedServerTest.pump(all, 2000, () -> false);
                assertEquals("the host refuses nonsense", line, on(host, () -> host.sim.civ.plans.get(0).line()));
                b.sim.coop.order("zone\t" + b.sim.civ.homeSys + "\t" + b.sim.civ.homeBody + "\t" + city + "\tPPPP");
                assertTrue("a guest zones too", DedicatedServerTest.pump(all, 15000, () -> a.sim.civ.plans.size() == 1 && a.sim.civ.plans.get(0).blocks.startsWith("PPPP")));
            }
            // a second city, lot by lot, with a road of its own
            Player who = vs ? a : b;
            Civ mine = who.sim.civ;
            Cities.City second = cities(who.sim, mine).get(1);
            Body home = who.sim.bodyOf(mine.homeSys, mine.homeBody);
            long seed = Cities.seed(home, second.name);
            CityGrid.Own own = Cities.own(null, seed, Cities.shape(who.sim.civView, mine, home, second.lon, second.lat, seed));
            int size = Zones.size(second.people), road = 0;
            while (CityGrid.draw(own, size, List.of(road), List.of()) != null) road++;
            String at = mine.homeSys + "\t" + mine.homeBody + "\t" + second.name + "\t";
            who.sim.civView.order("road", mine.homeSys, mine.homeBody, second.name, CityGrid.pack(road, 3), "");
            final int drawn = road;
            assertTrue("a road", DedicatedServerTest.pump(all, 15000, () -> roads(who, second.name).contains(drawn)));
            CityGrid.Lot lot = null;
            for (CityGrid.Lot l : own.grid(size).lots) if (l.district < 0) lot = l;
            final int key = lot.key;
            who.sim.civView.order("paint", mine.homeSys, mine.homeBody, second.name, "F:" + CityGrid.pack(key, 4));
            for (Player p : vs ? List.of(a) : all) {
                assertTrue("a lot at it", DedicatedServerTest.pump(all, 15000, () -> {
                    Cities.Plan q = Cities.plan(p.sim.civ, p.sim.civ.homeSys, p.sim.civ.homeBody, second.name);
                    return q != null && q.own != null && q.own.lots.containsKey(key) && q.own.lots.get(key).zone == Zones.FARMING && q.own.roads.contains(drawn);
                }));
                assertEquals("both cities are still zoned", 2, p.sim.civ.plans.size());
            }
            if (!vs) who.sim.coop.order("road\t" + at + "zzz\t"); // nowhere
            DedicatedServerTest.pump(all, 1500, () -> false);
            assertEquals(java.util.Set.of(drawn), roads(who, second.name));
            if (vs) assertTrue("the server checked and took it", DedicatedServerTest.pump(all, 40000, () -> {
                try {
                    return on(host, () -> {
                        for (VsGame.Profile p : host.sim.coop.vsGame.profiles.values()) if (p.civ.homeSys == a.sim.civ.homeSys) {
                            Cities.Plan q = Cities.plan(p.civ, p.civ.homeSys, p.civ.homeBody, second.name);
                            return p.civ.plans.size() == 2 && q != null && q.own != null && q.own.roads.contains(drawn) && q.own.lots.containsKey(key);
                        }
                        return false;
                    });
                } catch (Exception e) {
                    throw new AssertionError(e);
                }
            }));
            for (Player p : all) p.sim.leaveCoop();
        } finally {
            host.stop();
        }
    }

    private static java.util.Set<Integer> roads(Player p, String city) {
        Cities.Plan q = Cities.plan(p.sim.civ, p.sim.civ.homeSys, p.sim.civ.homeBody, city);
        return q == null || q.own == null ? java.util.Set.of() : q.own.roads;
    }

    private static <T> T on(DedicatedHost host, java.util.function.Supplier<T> ask) throws Exception {
        CompletableFuture<T> out = new CompletableFuture<>();
        host.posted.add(() -> {
            try { out.complete(ask.get()); } catch (Throwable t) { out.completeExceptionally(t); }
        });
        return out.get(15, TimeUnit.SECONDS);
    }
}
