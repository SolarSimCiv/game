package net.notaglitch.SolarSim;

import static org.junit.Assert.*;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import net.notaglitch.solarsim.api.registry.InteriorDef;
import org.junit.Test;

/** Rooms and the day in them: every building has a use, nobody is in two places or in anybody's way, and people keep their hours. */
public class DailyTest {
    private static final String[] SHAPES = {"hut", "mine", "tower", "wall", "palace", "pyramid", "steep", "steps", "ziggurat", "dome", "obelisk", "circle", "mill"};

    private static Street city(int size, int age, int place, long seed) {
        List<Street.Extra> all = new ArrayList<>();
        for (int i = 0; i < SHAPES.length + 5; i++) {
            Street.Extra e = new Street.Extra();
            e.what = i < SHAPES.length ? Street.GLYPH : new int[]{Street.PAD, Street.DOCK, Street.WALL, Street.FIELD, Street.BUILDING}[i - SHAPES.length];
            e.shape = i < SHAPES.length ? SHAPES[i] : "";
            e.kit = e.what == Street.BUILDING ? CityArt.STORE : -1;
            if (e.what == Street.BUILDING) e.inside = Rooms.LIBRARY;
            all.add(e);
        }
        return new Street(size, place == CityArt.AIRLESS ? 8 : age, place, place == CityArt.AIRLESS, 1, age == 8 ? 0.4f : -1, seed * 7919, all);
    }

    @Test public void everythingHasAnInside() {
        for (int size = 0; size < 5; size++) for (int age = 0; age < 9; age++) for (int place = 0; place < 3; place++) for (long seed = 1; seed < 6; seed++) {
            for (Street.Lot l : city(size, age, place, seed).rows[0].lots) {
                String what = "size " + size + " age " + age + " place " + place + " what " + l.what + " " + l.shape + " kit " + (l.spec == null ? -1 : l.spec.kit);
                if (l.what == Street.WALL) continue; // guards stand on it
                assertFalse(what, l.rooms.isEmpty());
                boolean people = false;
                for (Rooms.Room r : l.rooms) {
                    assertTrue(what + " room " + r.type + " is " + r.w() + " wide", r.w() > 2.3f);
                    assertTrue(what, r.l >= -l.w / 2 - 1.5f && r.r <= l.w / 2 + 1.5f);
                    for (Rooms.Spot s : r.spots) {
                        people = true;
                        assertTrue(what + " room " + r.type + ": a place at " + s.x + " of " + r.l + " to " + r.r, s.x > r.l && s.x < r.r);
                        if (s.lies() && r.type != Rooms.R_HEARTH) assertTrue(what + " room " + r.type + ": a bed through the wall", s.x - 1.25f > r.l - 0.1f && s.x + 1.25f < r.r + 0.1f || r.w() < 4.4f);
                    }
                }
                assertTrue(what + " has no place for anybody", people);
            }
        }
        for (int i = 0; i < InteriorDef.ROOMS.size(); i++) { // every name a mod can give
            Street.Extra e = new Street.Extra();
            e.what = i < 12 ? Street.BUILDING : i == Rooms.LAUNCH ? Street.PAD : Street.GLYPH;
            e.kit = i < 12 ? i : -1;
            e.inside = i;
            e.shape = "dome";
            Street s = new Street(3, 5, 0, false, 1, -1, 5, List.of(e));
            for (Street.Lot l : s.rows[0].lots) if (l.extra == e) {
                assertEquals(i, l.inside);
                assertFalse(l.rooms.isEmpty());
            }
        }
        assertEquals("monument", InteriorDef.ROOMS.get(Rooms.MONUMENT));
        assertEquals("laboratory", InteriorDef.ROOMS.get(CityArt.LAB));
        assertEquals("station", InteriorDef.ROOMS.get(Rooms.STATION));
    }

    @Test public void aRoomOfAModsOwn() {
        Street.Extra e = new Street.Extra();
        e.what = Street.GLYPH;
        e.shape = "obelisk";
        var white = new net.notaglitch.solarsim.api.registry.PersonDef.Shape(net.notaglitch.solarsim.api.registry.PersonDef.Shape.Form.DISC, List.of(0d, -5d, 2d), 1, 0, 180, 1, "#FFFFFF", false);
        e.own = new InteriorDef(null, 0, 0, List.of(white), null, List.of(new InteriorDef.Place(-17, false, "worker", "staff"), new InteriorDef.Place(17, true, "pupil", null)));
        for (Street.Lot l : new Street(2, 3, 0, false, 1, -1, 5, List.of(e)).rows[0].lots) if (l.extra == e) {
            assertEquals(Rooms.R_OWN, l.rooms.get(0).type);
            assertEquals(2, l.rooms.get(0).spots.size());
            assertEquals(Rooms.STUDY, l.rooms.get(0).spots.get(1).role);
        }
    }

    private static void check(Street s, Daily d, HashSet<Integer> street, String what) {
        HashMap<Integer, Rooms.Spot> seen = new HashMap<>();
        for (Street.Lot l : s.rows[0].lots) for (Rooms.Room r : l.rooms) for (int i = 0; i < r.spots.size(); i++) {
            Rooms.Spot a = r.spots.get(i);
            if (a.who < 0) continue;
            assertNull(what + ": " + a.who + " is in two places", seen.put(a.who, a));
            assertSame(what, a, d.in.get(a.who));
            assertFalse(what + ": " + a.who + " is inside and in the street", street.contains(a.who));
            if (a.role == Rooms.STUDY) assertTrue(what, Daily.child(s.seed, a.who));
            if (a.role == Rooms.WORK) assertFalse(what, Daily.child(s.seed, a.who));
            if (a.lies()) { assertEquals(what, a.child, Daily.child(s.seed, a.who)); continue; }
            assertTrue(what, a.lo >= r.l && a.hi <= r.r);
            for (int j = 0; j < i; j++) {
                Rooms.Spot b = r.spots.get(j);
                if (b.who >= 0 && !b.lies()) assertTrue(what + ": two stand in each other in room " + r.type, a.lo > b.hi || b.lo > a.hi);
            }
        }
        assertEquals(what, seen.size(), d.in.size());
    }

    private static int count(Street s, int role) {
        int n = 0;
        for (Street.Lot l : s.rows[0].lots) for (Rooms.Spot x : Rooms.spots(l)) if (x.who >= 0 && x.role == role) n++;
        return n;
    }

    @Test public void theDayGoesRound() {
        for (int kind = 0; kind < 8; kind++) for (int size = 0; size < 5; size++) {
            int age = Math.min(8, size * 2 + kind % 2);
            Street s = city(size, age, kind == 3 ? CityArt.SEA : CityArt.LAND, 3 + kind);
            HashSet<Integer> street = new HashSet<>();
            Daily d = new Daily(s, new int[]{14, 60, 180, 500, 900}[size], kind, true, street);
            String what = "kind " + kind + " size " + size;
            d.settle(12);
            check(s, d, street, what + " at noon");
            int work = count(s, Rooms.WORK), study = count(s, Rooms.STUDY);
            assertTrue(what + ": nobody works", work > 0);
            assertEquals(what + ": in bed at noon, besides those who worked at night", 0, count(s, Rooms.SLEEP), work);
            boolean school = false; // it may be in another street
            for (Street.Lot l : s.rows[0].lots) for (Rooms.Spot x : Rooms.spots(l)) school |= x.role == Rooms.STUDY;
            if (size > 1 && school) assertTrue(what + ": school is empty", study > 0);
            d.settle(1.5f);
            check(s, d, street, what + " at night");
            assertTrue(what + ": " + count(s, Rooms.SLEEP) + " asleep", count(s, Rooms.SLEEP) > 3);
            assertEquals(what + ": school at night", 0, count(s, Rooms.STUDY));
            assertEquals(what + ": shops at night", 0, count(s, Rooms.GUEST), size);
            int asleep = count(s, Rooms.SLEEP), most = 0;
            // and the same as time goes by, with half of the city in sight
            HashMap<Integer, Integer> beds = new HashMap<>();
            float h = 1.5f;
            int left = 0;
            float sight = size == 0 ? 999 : 0; // a camp has only a few tents, and all of them are near
            Daily.Seen eyes = l -> l.x < sight;
            for (int i = 0; i < 9600; i++) { // two days
                h = (h + 0.05f * 24 / CityView.DAY) % 24;
                d.live(0.05f, h, eyes);
                if (i % 40 == 0) check(s, d, street, what + " at " + h);
                while (!d.leaving.isEmpty()) { left++; assertTrue(d.leaving.get(0).from.x < sight); assertFalse(d.in.containsKey(d.leaving.remove(0).id)); }
                if (h > 1 && h < 2) most = Math.max(most, count(s, Rooms.SLEEP));
                if (h > 1 && h < 2) for (Street.Lot l : s.rows[0].lots) for (Rooms.Spot x : Rooms.spots(l)) if (x.role == Rooms.SLEEP && x.who >= 0) {
                    Integer before = beds.put(x.who, System.identityHashCode(x));
                    if (before != null) assertEquals(what + ": everyone sleeps in their own bed", before.intValue(), System.identityHashCode(x));
                }
            }
            assertTrue(what + ": " + most + " went to bed by themselves, not " + asleep, most >= asleep * 0.85f);
            assertTrue(what + ": " + left + " people come out of the doors of " + s.rows[0].lots.size() + " lots", left > (size < 2 ? 0 : 4));
            assertFalse(what, beds.isEmpty());
        }
    }
}
