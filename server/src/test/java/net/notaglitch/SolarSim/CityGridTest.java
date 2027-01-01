package net.notaglitch.SolarSim;

import static org.junit.Assert.*;

import android.content.Context;
import java.util.*;
import org.junit.*;

/** The map of a city: its streets stay where they are when it grows, painted lots and drawn roads follow the rules, and what was zoned before counts as before. */
public class CityGridTest {
    private static final int[] SHAPES = {0, CityGrid.COAST, CityGrid.RIVER, CityGrid.COAST | CityGrid.RIVER, CityGrid.GLASS};

    @Test public void theCityGrowsWithoutMoving() {
        for (int shape : SHAPES) for (long seed = 1; seed < 40; seed++) {
            CityGrid was = null;
            for (int size = 0; size < 5; size++) {
                CityGrid g = new CityGrid(seed * 7919, shape, size, null);
                String what = "shape " + shape + " seed " + seed + " size " + size;
                Set<Integer> had = new HashSet<>();
                for (CityGrid.Lot l : g.lots) {
                    assertTrue(what, had.add(l.key));
                    assertSame(l, g.find(l.key));
                    assertTrue(what + " beside the river", g.river == 99 || Math.abs(l.x - g.riverX()) > CityGrid.RIVER_HALF + 5);
                    assertTrue(what + " on land", g.coast == 99 || l.y + l.d / 2 < g.coastY());
                    assertTrue(l.district >= 0 && l.district < Zones.blocks(size));
                    assertEquals("even districts are to the right", l.district % 2 == 0, l.x >= 0 || shape == CityGrid.GLASS && l.district % 2 == 0);
                    assertTrue(what + " " + l.w, l.w > 6.5f && l.w < 17);
                }
                for (int d = 0; d < Zones.blocks(size); d++) assertTrue(what + " district " + d + " has " + g.many[d], g.many[d] >= (size == 0 ? 3 : 7));
                if (was != null) for (CityGrid.Lot l : was.lots) {
                    CityGrid.Lot n = g.find(l.key);
                    assertNotNull(what, n);
                    assertEquals(l.x, n.x, 0);
                    assertEquals(l.y, n.y, 0);
                    assertEquals(l.district, n.district);
                }
                if (size > 0 || shape == CityGrid.GLASS) was = g;
                // no two of them on the same ground
                for (CityGrid.Lot a : g.lots) for (CityGrid.Lot b : g.lots) if (a.key < b.key) {
                    float aw = a.flank() ? a.d : a.w, ah = a.flank() ? a.w : a.d, bw = b.flank() ? b.d : b.w, bh = b.flank() ? b.w : b.d;
                    assertFalse(what + " " + a.key + " " + b.key, Math.abs(a.x - b.x) < (aw + bw) / 2 - 0.1f && Math.abs(a.y - b.y) < (ah + bh) / 2 - 0.1f);
                }
                assertTrue(what + ": the main street is there", g.road(CityGrid.road(0, 0, 0)) && g.road(CityGrid.road(0, -1, 0)));
            }
        }
    }

    private static CityGrid.Own own(long seed, int shape) {
        CityGrid.Own o = new CityGrid.Own();
        o.seed = seed;
        o.shape = shape;
        return o;
    }

    private static double[] sum(String plan, double[] since, CityGrid.Own own, boolean founded, int size, double now) {
        double[] sum = new double[Zones.MANY];
        CityGrid.add(sum, plan, since, own, founded, size, now, 30, 1);
        return sum;
    }

    @Test public void lotsCountAsTheirPartOfADistrict() {
        Random r = new Random(3);
        for (int shape : SHAPES) for (int size = 0; size < 5; size++) for (int turn = 0; turn < 6; turn++) for (int f = 0; f < 2; f++) {
            boolean founded = f == 1;
            int n = Zones.blocks(size);
            StringBuilder plan = new StringBuilder();
            double[] since = new double[n];
            for (int i = 0; i < n; i++) { plan.append(Zones.LETTERS.charAt(r.nextInt(6))); since[i] = r.nextInt(40); }
            double[] letters = new double[Zones.MANY];
            Zones.add(letters, plan.toString(), since, founded, n, 50, 30, 1);
            // an old plan, with nothing painted
            assertArrayEquals(letters, sum(plan.toString(), since, null, founded, size, 50), 0);
            assertArrayEquals(letters, sum(plan.toString(), since, own(turn, shape), founded, size, 50), 0);
            // all of it painted lot by lot instead
            CityGrid.Own o = own(turn, shape);
            for (CityGrid.Lot l : o.grid(size).lots) o.lots.put(l.key, new CityGrid.Painted(Zones.LETTERS.indexOf(plan.charAt(l.district)), since[l.district]));
            assertArrayEquals(letters, sum("", new double[0], o, founded, size, 50), 1e-9);
            Object[] to = CityGrid.gather(o, "", new double[0], size);
            assertEquals("and that is letters again", plan.toString(), to[0]);
            assertArrayEquals(since, (double[]) to[1], 0);
            assertTrue(o.lots.isEmpty());
            // half of a district gives half as much
            CityGrid.Own one = own(turn, shape), half = own(turn, shape);
            double part = 0;
            for (CityGrid.Lot l : half.grid(size).lots) if (l.district == 0 && l.slot % 2 == 0) { half.lots.put(l.key, new CityGrid.Painted(Zones.PARKS, 0)); part += 1.0 / half.grid(size).many[0]; }
            double[] whole = sum("P", new double[1], one, founded, size, 90), some = sum("", new double[0], half, founded, size, 90);
            for (int z = 0; z < 6; z++) assertEquals(whole[z] * part, some[z], 1e-9);
            double all = 0;
            for (double x : some) all += x;
            assertEquals("what one gives, the others take", 0, all, 1e-9);
        }
    }

    @Test public void roadsOfTheirOwn() {
        Random r = new Random(9);
        for (int shape : SHAPES) for (int size = 0; size < 5; size++) for (long seed = 0; seed < 12; seed++) {
            String what = "shape " + shape + " size " + size + " seed " + seed;
            CityGrid.Own o = own(seed, shape);
            CityGrid plain = new CityGrid(seed, shape, size, null);
            int first = plain.lots.size(), drawn = 0;
            assertNotNull("not from nowhere", CityGrid.draw(o, size, List.of(CityGrid.road(0, 11, 11)), List.of()));
            assertNotNull("not twice", CityGrid.draw(o, size, List.of(CityGrid.road(0, 0, 0)), List.of()));
            assertNotNull("not what isn't there", CityGrid.draw(o, size, List.of(), List.of(CityGrid.road(0, 0, 0))));
            assertNotNull(CityGrid.draw(o, size, List.of(CityGrid.road(0, 13, 0)), List.of()));
            for (int turn = 0; turn < 40000 && drawn < plain.most(); turn++) {
                int road = CityGrid.road(r.nextInt(2), r.nextInt(27) - 13, r.nextInt(27) - 13);
                if (CityGrid.draw(o, size, List.of(road), List.of()) == null) drawn++;
            }
            assertEquals(what, plain.most(), o.roads.size());
            CityGrid g = o.grid(size);
            assertTrue(what + " new lots", g.lots.size() > first);
            int beyond = 0;
            for (CityGrid.Lot l : g.lots) if (l.district < 0) {
                beyond++;
                assertTrue(g.dry(l.i, l.j));
                assertEquals(-1, CityGrid.zone(l, "HHHH", false, o));
            }
            assertEquals(g.lots.size() - first, beyond);
            assertArrayEquals("empty lots change nothing", new double[6], sum("", new double[0], o, false, size, 90), 0);
            // painted: a little; zoned for itself: nothing
            TreeMap<Integer, Integer> w = new TreeMap<>();
            for (CityGrid.Lot l : g.lots) if (l.district < 0) w.put(l.key, CityGrid.ITSELF);
            assertNull(CityGrid.paint(o, "", false, size, w, 0));
            assertArrayEquals(new double[6], sum("", new double[0], o, false, size, 90), 0);
            w.replaceAll((k, z) -> Zones.LEARNING);
            assertNull(CityGrid.paint(o, "", false, size, w, 0));
            double[] now = sum("", new double[0], o, false, size, 90);
            assertTrue(now[Zones.LEARNING] > 0);
            // saved and read again
            CityGrid.Own back = CityGrid.Own.read(o.text());
            assertEquals(o.text(), back.text());
            assertArrayEquals(now, sum("", new double[0], back, false, size, 90), 1e-9);
            // the city grows over them: they are its own, and the zones stay
            if (size < 4) for (CityGrid.Lot l : back.grid(4).lots) if (back.lots.containsKey(l.key)) assertEquals(Zones.LEARNING, CityGrid.zone(l, "", false, back));
            // and one by one away again
            for (int turn = 0; turn < 40 && !o.roads.isEmpty(); turn++) for (int road : List.copyOf(o.roads)) CityGrid.draw(o, size, List.of(), List.of(road));
            assertTrue(what, o.roads.isEmpty());
            for (int k : o.lots.keySet()) if (size == 4) fail("the lots went with their roads");
        }
    }

    @Test public void nonsenseIsRefused() {
        assertNotNull(CityGrid.Own.read("5 2 - I3.0:" + CityGrid.pack(own(5, 2).grid(2).lots.get(0).key, 4)));
        for (String bad : new String[]{"", "x 0 -", "5 9 0a0", "5 0 -", "5 0 zzz", "5 0 - Q3:0000", "5 0 - I3:zzzz", "5 0 - INaN:" + CityGrid.pack(own(5, 0).grid(2).lots.get(0).key, 4), "5 0 - I3:000", "5 0 - I"})
            assertNull(bad, CityGrid.Own.read(bad));
        for (String bad : new String[]{"", "I", "I:", "Q:0000", "I0000"}) assertNull(bad, CityGrid.wanted(bad));
    }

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

    @Test public void ordersAreChecked() {
        for (int species : new int[]{Civ.SP_TERRESTRIAL, Civ.SP_AQUATIC}) {
            SimView v = galaxy(species, 61);
            Civ c = v.civ;
            c.res[Civ.CR] = c.res[Civ.METAL] = 1000;
            Body b = v.civView.find(c.homeBody);
            Cities.City city = Cities.of(v.civView, c, c.homeColony(), b, PlanetMap.of(v.renderer, b)).get(0);
            String at = c.homeSys + "\t" + c.homeBody + "\t" + city.name + "\t";
            long seed = Cities.seed(b, city.name);
            CityGrid.Own o = Cities.own(null, seed, Cities.shape(v.civView, c, b, city.lon, city.lat, seed));
            int size = Zones.size(city.people);
            CityGrid g = o.grid(size);
            String lot = CityGrid.pack(g.lots.get(3).key, 4), save = c.save();
            int free = -1;
            for (int i = 0; i < CityGrid.FAR && free < 0; i++) if (!g.road(CityGrid.road(0, i, 0)) && g.roadBlock(CityGrid.road(0, i, 0)) == null) free = CityGrid.road(0, i, 0);
            String road = CityGrid.pack(free, 3);
            for (String bad : new String[]{"paint", "paint\t" + at, "paint\t" + at + "I:zzzz", "paint\t" + at + "B:" + lot, "paint\t" + at + "Q:" + lot, "paint\t" + at.replace(city.name, "Nowhere") + "I:" + lot,
                    "road\t" + at + "\t", "road\t" + at + "zzz\t", "road\t" + at + road + road + "\t", "road\t" + at + "\t" + road, "road\t" + at + road, "road\t9999\tx\ty\t" + road + "\t"})
                assertFalse(bad, ModOrders.give(v, c, bad).done);
            assertEquals("nothing happened", save, c.save());
            double[] had = c.res.clone();
            assertTrue(ModOrders.give(v, c, "road\t" + at + road + "\t").done);
            assertTrue("it costs something", c.res[Civ.CR] < had[Civ.CR] && c.res[Civ.METAL] < had[Civ.METAL]);
            assertNull("a road alone changes no number", Cities.zoned(c, c.homeColony()));
            assertTrue(ModOrders.give(v, c, "paint\t" + at + "I:" + lot).done);
            c.day += Zones.DAYS;
            assertTrue(Cities.zoned(c, c.homeColony())[Zones.INDUSTRY] != 0);
            Civ back = Civ.load(c.save());
            assertEquals(c.save(), back.save());
            assertArrayEquals(Cities.zoned(c, c.homeColony()), Cities.zoned(back, back.homeColony()), 0);
            // letters over it, as "Zone it for me" does
            assertTrue(ModOrders.give(v, c, "zone\t" + at + Zones.PATTERN).done);
            assertNull(Cities.zoned(c, c.homeColony()));
            assertTrue(ModOrders.give(v, c, "road\t" + at + "\t" + road).done);
            assertEquals("and nothing is kept", 0, c.plans.size());
            c.res[Civ.CR] = 0;
            assertFalse(ModOrders.give(v, c, "road\t" + at + road + "\t").done);
            // the most is a tenth, however it is painted
            for (int z = 0; z < Zones.MANY; z++) {
                StringBuilder all = new StringBuilder(Zones.LETTERS.charAt(z) + ":");
                for (CityGrid.Lot l : g.lots) all.append(CityGrid.pack(l.key, 4));
                assertTrue(ModOrders.give(v, c, "paint\t" + at + all).done);
                assertNull("one letter for each district", c.plans.get(0).own);
                c.day += Zones.DAYS;
                for (double x : Cities.zoned(c, c.homeColony())) assertTrue(Math.abs(x) <= Zones.EFFECT);
            }
        }
    }
}
