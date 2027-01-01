package net.notaglitch.SolarSim;

import static org.junit.Assert.*;

import java.util.ArrayList;
import java.util.List;
import org.junit.Test;

/** What stands where in a city: nothing in anything else, everything that was built is there, and it is always the same city. */
public class StreetTest {
    private static List<Street.Extra> built(int n) {
        List<Street.Extra> all = new ArrayList<>();
        for (int i = 0; i < n; i++) {
            Street.Extra e = new Street.Extra();
            e.what = i % 6;
            e.kit = e.what == Street.BUILDING ? i % 12 : -1;
            e.shape = i % 5 == 0 ? "pyramid" : "mill";
            e.edge = i % 3 == 0;
            all.add(e);
        }
        return all;
    }

    @Test public void everyKindOfCity() {
        for (int size = 0; size < 5; size++) for (int age = 0; age < 9; age++) for (int place = 0; place < 3; place++) for (long seed = 1; seed < 12; seed++) {
            int n = (int) (seed * 2);
            Street s = new Street(size, place == CityArt.AIRLESS ? 8 : age, place, place == CityArt.AIRLESS, (int) (seed % 5), age == 8 ? 0.4f : -1, seed * 7919, built(n));
            Street again = new Street(size, place == CityArt.AIRLESS ? 8 : age, place, place == CityArt.AIRLESS, (int) (seed % 5), age == 8 ? 0.4f : -1, seed * 7919, built(n));
            String what = "size " + size + " age " + age + " place " + place + " seed " + seed;
            int seen = 0;
            for (int r = 0; r < s.rows.length; r++) {
                List<Street.Lot> lots = s.rows[r].lots;
                if (r == 0 || place != CityArt.AIRLESS && (r == 1 && size > 0 || size > 1)) assertFalse(what, lots.isEmpty());
                assertEquals(what, lots.size(), again.rows[r].lots.size());
                for (int i = 0; i < lots.size(); i++) {
                    Street.Lot l = lots.get(i);
                    assertEquals(what, l.x, again.rows[r].lots.get(i).x, 0);
                    if (l.extra != null) seen++;
                    if (i > 0) assertTrue(what + " row " + r + " lot " + i + " stands in the one before", l.x - l.w / 2 >= lots.get(i - 1).x + lots.get(i - 1).w / 2 - 0.01f);
                }
                if (place != CityArt.AIRLESS) continue;
                for (Street.Lot l : lots) if (Math.abs(l.x) < s.domesEnd() - 3) { // under one of the domes, with its roof
                    boolean under = false;
                    for (Street.Air d : s.rows[r].airs) under |= Math.abs(l.x - d.x) + l.w / 2 < d.r;
                    assertTrue(what, under);
                }
            }
            assertEquals(what + ": everything built is there", n, seen);
        }
    }

    /** every road of a city can be gone to, from both sides, and its houses are those of the map */
    @Test public void everyRoadIsAStreet() {
        int[] shapes = {0, CityGrid.COAST, CityGrid.RIVER, CityGrid.COAST | CityGrid.RIVER, CityGrid.GLASS};
        for (int shape : shapes) for (int size = 0; size < 5; size++) for (long seed = 1; seed < 6; seed++) {
            CityGrid.Own own = new CityGrid.Own();
            own.seed = seed * 7919;
            own.shape = shape;
            for (int r = 0, n = 0; r < 2 * 4096 && n < 3; r++) if (CityGrid.draw(own, size, List.of(r), List.of()) == null) n++;
            CityGrid g = own.grid(size);
            assertEquals(3, g.drawn.size());
            boolean dome = shape == CityGrid.GLASS;
            int age = dome ? 8 : (int) (seed * 2 - 2);
            CityPlots plots = new CityPlots(g, age, dome ? CityArt.AIRLESS : CityArt.LAND, dome, 1, -1, built(5), Zones.PATTERN, new double[10], false, own, 100, 30);
            java.util.Set<Integer> houses = new java.util.HashSet<>();
            for (int r = 0; r < 2 * 4096; r++) if (g.road(r)) for (int side = 0; side < 2; side++) {
                int way = CityGrid.kOf(r), line = way == 0 ? CityGrid.jOf(r) : CityGrid.iOf(r), at = way == 0 ? CityGrid.iOf(r) : CityGrid.jOf(r);
                Street s = new Street(plots, way, line, at, side == 1);
                String what = "shape " + shape + " size " + size + " seed " + seed + " way " + way + " line " + line + " at " + at + " side " + side;
                float mid = way == 0 ? (g.x(at) + g.x(at + 1)) / 2 : (g.y(at) + g.y(at + 1)) / 2, x = way == 0 ? s.along(mid, 0) : s.along(0, mid);
                assertTrue(what + " is on its street", Math.abs(x) <= s.half + (dome ? 40 : 0));
                assertEquals(what, mid, way == 0 ? s.mapX(x) : s.mapY(x), 0.01f);
                for (Street.Row row : s.rows) for (int i = 0; i < row.lots.size(); i++) {
                    Street.Lot l = row.lots.get(i);
                    if (i > 0) assertTrue(what + ": lot " + i + " of " + row.lots.size() + " stands in the one before", l.x - l.w / 2 >= row.lots.get(i - 1).x + row.lots.get(i - 1).w / 2 - 0.6f);
                    for (Street.Thing t : row.things) if (t.what == Street.CROSS || t.what == Street.WATER) assertTrue(what + ": a house on a road", Math.abs(t.x - l.x) >= t.size + l.w / 2 - 0.5f || l.key < 0);
                    if (row == s.rows[0] && l.key >= 0) houses.add(l.key);
                }
            }
            for (CityPlots.Plot p : plots.all) assertTrue("shape " + shape + " size " + size + " seed " + seed + ": a house on no street " + p.lot.i + " " + p.lot.j + " " + p.lot.side, houses.contains(p.what.key));
        }
    }
}
