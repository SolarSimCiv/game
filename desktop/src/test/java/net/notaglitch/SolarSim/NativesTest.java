package net.notaglitch.SolarSim;

import static org.junit.Assert.*;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import org.junit.Before;
import org.junit.Test;

/** The rules of the native peoples: where they live, how they change, and what each choice does. */
public class NativesTest {
    Galaxy g;

    @Before public void start() { g = new Galaxy("T", 4242L, 1, 330, 50, 1); }

    private Civ civ(boolean on) {
        Civ c = Civ.found(0, g.systems.get(0).name, "Home", 3, 1);
        c.nativesOn = on;
        Rivals.place(c, g, null);
        if (on) Natives.place(c, g);
        return c;
    }

    /** a people the player has met and can reach */
    private static Natives.People met(Civ c) {
        Natives.People n = c.natives.get(0);
        n.met = true;
        c.visited.add(n.sys);
        Civ.CraftRec k = new Civ.CraftRec();
        k.name = "Scout";
        k.sys = n.sys;
        k.kind = Civ.K_STATION;
        k.host = n.body;
        c.crafts.add(k);
        return n;
    }

    private static List<String> lines(Civ c) {
        List<String> out = new ArrayList<>();
        for (Natives.People n : c.natives) out.add(Natives.line(n));
        return out;
    }

    @Test public void sameSeedSamePeoplesOnFittingWorlds() {
        Civ a = civ(true);
        assertEquals(lines(a), lines(civ(true)));
        assertEquals(Natives.count(g), a.natives.size());
        HashSet<Integer> systems = new HashSet<>();
        HashSet<String> kinds = new HashSet<>();
        int living = 0;
        for (Natives.People n : a.natives) {
            assertTrue(systems.add(n.sys));
            assertNotEquals(a.homeSys, n.sys);
            assertTrue(a.rivalsIn(n.sys).isEmpty());
            assertTrue(n.species + " on " + n.ptype, Natives.rises(a, n.species, n.ptype));
            assertTrue(n.age >= 0 && n.age < 8 && n.pop > 0 && n.pop <= n.room);
            kinds.add(n.species);
            if (Civ.habitable(n.ptype)) living++;
        }
        assertTrue(kinds.size() > 1);
        assertTrue("mostly living worlds: " + living + " of " + a.natives.size(), living * 3 >= a.natives.size() * 2);
    }

    @Test public void offIsTheGalaxyOfToday() {
        Civ off = civ(false), on = civ(true);
        assertFalse(off.save().contains("\nnative"));
        for (int d = 0; d < 50; d++) Natives.tick(off, g, 1);
        StringBuilder a = new StringBuilder(), b = new StringBuilder();
        for (Civ.Rival r : off.rivals) a.append(r.name).append(r.homeSys);
        for (Civ.Rival r : on.rivals) b.append(r.name).append(r.homeSys);
        assertEquals(a.toString(), b.toString());
    }

    @Test public void savesAndLoads() {
        Civ c = civ(true);
        Natives.People n = met(c);
        n.species = "gone_mod:crystal";
        n.speciesName = "Crystal\tfolk";
        assertNull(Natives.study(c, n));
        Civ back = Civ.load(c.save());
        assertTrue(back.nativesOn && back.nativesPlaced);
        assertEquals(c.natives.size(), back.natives.size());
        assertEquals("gone_mod:crystal", back.natives.get(0).species);
        assertEquals(Natives.STUDY, back.natives.get(0).status);
        assertEquals(c.save(), back.save());
        for (int d = 0; d < 400; d++) Natives.tick(back, g, 1); // a species whose mod is off
    }

    @Test public void peopleAreFoundByGoingThere() {
        Civ c = civ(true);
        Natives.tick(c, g, 1);
        for (Natives.People n : c.natives) assertFalse(n.met);
        assertNotNull(Natives.trade(c, c.natives.get(0)));
        c.visited.add(c.natives.get(0).sys);
        Natives.tick(c, g, 1);
        assertTrue(c.natives.get(0).met);
        assertTrue(c.events.get(c.events.size() - 1).startsWith("First contact"));
        assertNotNull("nobody there to talk to them", Natives.trade(c, c.natives.get(0)));
    }

    @Test public void tradeThenAllyThenJoin() {
        Civ c = civ(true);
        Natives.People n = met(c);
        n.mood = 0;
        n.age = 4.5;
        assertNotNull(c.settleBlock(n.sys, n.body));
        assertNotNull(Natives.ally(c, n));
        assertNull(Natives.trade(c, n));
        assertNotNull(Natives.ally(c, n));
        n.mood = 40;
        double rep = c.reputation;
        assertNull(Natives.ally(c, n));
        assertTrue(c.reputation > rep);
        assertNull(c.settleBlock(n.sys, n.body));
        double[] made = new double[Civ.NRES];
        Natives.income(c, made);
        assertTrue(made[Civ.SCI] > 0 && made[Civ.CR] > 0);
        c.res[Civ.CR] = c.res[Civ.SCI] = 1000;
        double age = n.age;
        assertNull(Natives.aid(c, n));
        assertTrue(n.age > age + 0.3);
        assertNotNull("not again so soon", Natives.aid(c, n));
        assertNotNull(Natives.join(c, n));
        n.days = 400;
        n.mood = 80;
        assertNull(Natives.join(c, n));
        assertEquals(Natives.JOINED, n.status);
        assertNull(Natives.free(c, n));
        assertEquals(Natives.ALLY, n.status);
        assertNull(Natives.leave(c, n));
        assertEquals(Natives.NEUTRAL, n.status);
    }

    @Test public void subjugationNeedsAFleetAndCostsTrust() {
        Civ c = civ(true);
        Natives.People n = met(c);
        c.fleet = 0;
        assertNotNull(Natives.rule(c, n));
        c.fleet = 1000;
        n.status = Natives.ALLY;
        double rep = c.reputation;
        assertNull(Natives.rule(c, n));
        double ally = rep - c.reputation;
        assertEquals(Natives.RULED, n.status);
        assertNull(c.settleBlock(n.sys, n.body));
        assertNull(Natives.free(c, n));
        c.reputation = rep;
        assertNull(Natives.rule(c, n));
        assertTrue("betraying an ally costs more", ally > rep - c.reputation);
        for (int d = 0; d < 300; d++) Natives.tick(c, g, 1);
        assertEquals("a strong fleet keeps the peace", Natives.RULED, n.status);
        c.fleet = 0;
        for (int d = 0; d < 1500 && n.status == Natives.RULED; d++) Natives.tick(c, g, 1);
        assertEquals("without one they rise up", Natives.NEUTRAL, n.status);
        assertEquals(0, c.fleet, 0);
    }

    @Test public void theySlowlyComeOnButNeverLeave() {
        Civ c = civ(true);
        double[] age = new double[c.natives.size()];
        for (int i = 0; i < age.length; i++) age[i] = c.natives.get(i).age;
        for (int d = 0; d < 20000; d++) Natives.tick(c, g, 1);
        for (int i = 0; i < age.length; i++) {
            Natives.People n = c.natives.get(i);
            assertTrue(n.age > age[i] && n.age < 8);
            assertTrue(n.pop + " of " + n.room, n.pop > 0 && n.pop <= n.room);
        }
        for (int d = 0; d < 2000; d++) Rivals.tick(c, g, 1, null);
        for (Natives.People n : c.natives) assertNull("others leave their worlds alone", c.rivalAt(n.sys, n.body));
    }

    @Test public void versusHostHasTheLastWord() {
        Civ now = civ(true);
        met(now);
        List<Natives.People> world = new ArrayList<>();
        for (Natives.People n : now.natives) world.add(Natives.copy(n));
        HashMap<Integer, String> nobody = new HashMap<>();

        Civ then = Civ.load(now.save());
        Natives.People n = then.natives.get(0);
        n.mood = 35;
        n.status = Natives.ALLY;
        assertNull(Natives.check(now, then, 1));
        n.mood = 0;
        assertNotNull("they don't trust you", Natives.check(now, then, 1));
        n.status = Natives.RULED;
        assertNotNull("no fleet", Natives.check(now, then, 1));
        n.status = Natives.JOINED;
        assertNotNull(Natives.check(now, then, 1));
        n.status = Natives.NEUTRAL;
        n.mood = 100;
        assertNotNull("too fond too fast", Natives.check(now, then, 1));
        n.mood = 0;
        n.name = "Nobody";
        assertNotNull(Natives.check(now, then, 1));

        then = Civ.load(now.save());
        n = then.natives.get(0);
        n.pop = 1e6;
        n.pop = n.room;
        Natives.merge(world, nobody, now, then);
        assertEquals("numbers are the host's", world.get(0).pop, n.pop, 0);
        HashMap<Integer, String> other = new HashMap<>();
        other.put(n.id, "The Reds");
        n.status = Natives.TRADE;
        Natives.merge(world, other, now, then);
        assertEquals(Natives.LOST, n.status);
        Natives.hear(then, Natives.facts(world, nobody));
        assertEquals(Natives.NEUTRAL, n.status);
        assertEquals(world.get(0).pop, n.pop, 1e-3);
        Natives.hear(then, "junk\n1\t2\n0\tNaN\tNaN\t"); // damaged text changes nothing
        assertTrue(n.pop > 0);
    }
}
