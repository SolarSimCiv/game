package net.notaglitch.SolarSim;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import java.util.Random;

import org.junit.Test;

/** Phase R1: rivals' demands. A demand comes from a real reason (a world of theirs cut off from supply), carries a
 *  threat they can carry out (an embargo), waits at least 60 days, and has four answers; each rival remembers how you
 *  answered, and every civilization hears: giving in invites more, a bluff called fewer. */
public class DemandTest {

    /** a dice roll that always comes up the same */
    static Random fixed(double x) {
        return new Random() {
            @Override public double nextDouble() {
                return x;
            }
        };
    }

    static Civ.Rival rival(Civ civ, int id, String name) {
        Civ.Rival r = new Civ.Rival();
        r.id = id;
        r.name = name;
        r.polity = "League";
        r.met = true;
        r.homeSys = 10 + id * 10;
        r.homeBody = name + " Prime";
        civ.rivals.add(r);
        Civ.RCol home = new Civ.RCol();
        home.rival = id;
        home.sys = r.homeSys;
        home.body = r.homeBody;
        home.pop = 2000;
        home.cap = 3000;
        civ.rcols.add(home);
        return r;
    }

    /** one of their worlds, away from their capital, that has gone this long without supply */
    static Civ.RCol outpost(Civ civ, Civ.Rival r, double unsup) {
        Civ.RCol c = new Civ.RCol();
        c.rival = r.id;
        c.sys = r.homeSys + 3;
        c.body = "Farworld";
        c.pop = 400;
        c.cap = 600;
        c.unsup = unsup;
        civ.rcols.add(c);
        return c;
    }

    static Civ civ() {
        TestDefaults.reset();
        Civ civ = new Civ();
        civ.res[Civ.CR] = 1000;
        civ.res[Civ.FOOD] = 1000;
        civ.res[Civ.FUEL] = 1000;
        return civ;
    }

    static boolean said(Civ civ, String part) {
        for (String e : civ.events) if (e.contains(part)) return true;
        return false;
    }

    /** a rival with a supply demand waiting */
    static Civ.Rival asking(Civ civ, int id) {
        Civ.Rival r = rival(civ, id, id == 0 ? "Velari" : "Ossk");
        outpost(civ, r, 100);
        r.dIn = 0;
        Demands.daily(civ, null, r, 1, fixed(0.5));
        return r;
    }

    @Test public void aWorldCutOffBringsADemandWithAReasonAndAThreat() {
        Civ civ = civ();
        Civ.Rival r = rival(civ, 0, "Velari");
        r.dIn = 0;
        Demands.daily(civ, null, r, 1, fixed(0.5));
        assertEquals("nothing to demand while all is well", Demands.D_NONE, r.dKind);
        outpost(civ, r, 100);
        r.dIn = 0;
        Demands.daily(civ, null, r, 1, fixed(0.5));
        assertEquals(Demands.D_SUPPLY, r.dKind);
        assertEquals("Farworld", r.dBody);
        assertTrue("at least 60 days to answer", r.dDays >= 60);
        assertTrue(r.dAmt > 0);
        String t = Demands.text(civ, null, r);
        assertTrue(t, t.contains("no supply for 100 days") && t.contains("embargo"));
        assertTrue("it's in the news", said(civ, "make a demand"));
        for (int a = 0; a < 4; a++) assertFalse("every answer says what it costs", Demands.answerText(civ, null, r, a).isEmpty());
    }

    @Test public void givingInSavesTheWorldButInvitesMore() {
        Civ civ = civ();
        Civ.Rival r = asking(civ, 0);
        Civ.Rival o = rival(civ, 1, "Ossk");
        Civ.RCol w = Demands.world(civ, r);
        double amt = r.dAmt, food = civ.res[Civ.FOOD], mood = r.mood;
        assertEquals(1, Demands.press(civ, r), 1e-9);
        assertNull(Demands.give(civ, r));
        assertEquals(Demands.D_NONE, r.dKind);
        assertEquals(0, w.unsup, 1e-9);
        assertEquals(food - amt, civ.res[Civ.FOOD], 1e-9);
        assertTrue(r.mood > mood);
        assertEquals(1, r.mGave);
        assertTrue("they'll ask again sooner", Demands.press(civ, r) > 1);
        assertTrue("and for more", Demands.size(r) > 1);
        assertTrue("others hear of it", Demands.press(civ, o) > 1);
        assertTrue(Demands.record(r).contains("gave in once"));
    }

    @Test public void givingInNeedsTheGoods() {
        Civ civ = civ();
        Civ.Rival r = asking(civ, 0);
        civ.res[Civ.FOOD] = 0;
        assertNotNull(Demands.giveBlock(civ, r));
        assertNotNull(Demands.give(civ, r));
        assertEquals(Demands.D_SUPPLY, r.dKind);
    }

    @Test public void refusedTheyCarryOutTheThreat() {
        Civ civ = civ();
        Civ.Rival r = asking(civ, 0);
        int sys = Demands.world(civ, r).sys;
        String m = Demands.refuse(civ, r, fixed(0));
        assertTrue(m, m.contains("embargo"));
        assertEquals(Demands.EMBARGO, r.embargo, 1e-9);
        assertEquals(1, r.mCarried);
        assertTrue("their worlds close to your ships", War.closedLanes(civ).contains(sys));
        assertEquals(Demands.D_NONE, r.dKind);
        r.dIn = 0;
        Demands.daily(civ, null, r, 1, fixed(0.5));
        assertEquals("no new demand while they embargo you", Demands.D_NONE, r.dKind);
    }

    @Test public void refusedTheyBackDownAndEveryoneAsksLess() {
        Civ civ = civ();
        Civ.Rival r = asking(civ, 0);
        Civ.Rival o = rival(civ, 1, "Ossk");
        String m = Demands.refuse(civ, r, fixed(0.99));
        assertTrue(m, m.contains("backed down"));
        assertEquals(0, r.embargo, 1e-9);
        assertEquals(1, r.mCalled);
        assertTrue(Demands.press(civ, r) < 1);
        assertTrue("others hear of it", Demands.press(civ, o) < 1);
        assertTrue("a bluffer is less likely to carry out the next threat", Demands.carryChance(civ, r) < Demands.carryChance(civ, o));
    }

    @Test public void haggleOnce() {
        Civ civ = civ();
        Civ.Rival r = asking(civ, 0);
        double amt = r.dAmt;
        String m = Demands.haggle(civ, null, r, fixed(0));
        assertTrue(m, m.contains("half"));
        assertEquals(Math.round(amt / 2), r.dAmt, 1e-9);
        assertNotNull("only once", Demands.haggle(civ, null, r, fixed(0)));
        assertEquals(Math.round(amt / 2), r.dAmt, 1e-9);
        assertNull(Demands.give(civ, r));
        assertEquals(1, r.mHaggled);
        assertEquals(0, r.mGave);

        Civ.Rival s = asking(civ(), 1);
        double mood = s.mood, a2 = s.dAmt;
        String n = Demands.haggle(civ, null, s, fixed(0.99));
        assertTrue(n, n.contains("won't budge"));
        assertEquals(a2, s.dAmt, 1e-9);
        assertTrue(s.mood < mood);
    }

    @Test public void stallOnceForTime() {
        Civ civ = civ();
        Civ.Rival r = asking(civ, 0);
        double days = r.dDays, cr = civ.res[Civ.CR], rep = civ.reputation;
        assertNull(Demands.stall(civ, r));
        assertEquals(days + Demands.STALL_DAYS, r.dDays, 1e-9);
        assertEquals(cr - Demands.STALL_CR, civ.res[Civ.CR], 1e-9);
        assertTrue(civ.reputation < rep);
        assertNotNull("only once", Demands.stall(civ, r));
    }

    @Test public void aDeadlinePassedIsARefusal() {
        Civ civ = civ();
        Civ.Rival r = asking(civ, 0);
        r.dDays = 1;
        Demands.daily(civ, null, r, 2, fixed(0));
        assertEquals(Demands.D_NONE, r.dKind);
        assertEquals(1, r.mCarried);
        assertTrue(said(civ, "deadline pass"));
    }

    @Test public void aReasonGoneEndsTheDemand() {
        Civ civ = civ();
        Civ.Rival r = asking(civ, 0);
        Demands.world(civ, r).unsup = 0; // a supply run got through
        Demands.daily(civ, null, r, 1, fixed(0.5));
        assertEquals(Demands.D_NONE, r.dKind);
        assertEquals("not an answer: nothing remembered", 0, r.mGave + r.mHaggled + r.mCarried + r.mCalled);
        assertTrue(said(civ, "drop their demand"));
    }

    @Test public void aCrowdedCoolPeopleDemandsRoom() {
        Civ civ = civ();
        Civ.Colony mine = new Civ.Colony();
        mine.sys = 3;
        mine.body = "Haven";
        mine.settled = true;
        mine.linked = true;
        mine.pop = 500;
        mine.cap = 2000;
        civ.colonies.add(mine);
        Civ.Rival r = rival(civ, 0, "Velari");
        civ.rcols.get(0).cap = 2100; // full at home
        r.mood = 30;
        r.dIn = 0;
        Demands.daily(civ, null, r, 1, fixed(0.5));
        assertEquals("a warm people asks politely instead", Demands.D_NONE, r.dKind);
        r.mood = -20;
        r.dIn = 0;
        Demands.daily(civ, null, r, 1, fixed(0.5));
        assertEquals(Demands.D_ROOM, r.dKind);
        assertEquals("Haven", r.dBody);
        assertTrue(r.dAmt >= 20);
        String t = Demands.text(civ, null, r);
        assertTrue(t, t.contains("full") && t.contains("Haven"));
        double pop = mine.pop, amt = r.dAmt;
        assertNull(Demands.give(civ, r));
        assertEquals(pop + amt, mine.pop, 1e-6);
        assertEquals(1, r.mGave);
        assertTrue("they can't move again at once", r.migrateIn > 0);
    }

    @Test public void oneDemandAtATimeEarly() {
        Civ civ = civ();
        assertEquals(1, Demands.limit(civ));
        Civ.Rival a = asking(civ, 0);
        Civ.Rival b = asking(civ, 1);
        assertEquals(Demands.D_SUPPLY, a.dKind);
        assertEquals(Demands.D_NONE, b.dKind);
        assertTrue("they look again later", b.dIn >= Demands.EVERY_MIN);
    }

    @Test public void warEndsTheDemand() {
        Civ civ = civ();
        Civ.Rival r = asking(civ, 0);
        r.war = true;
        Demands.daily(civ, null, r, 1, fixed(0.5));
        assertEquals(Demands.D_NONE, r.dKind);
    }

    @Test public void demandsAndMemorySurviveASave() {
        Civ civ = civ();
        Civ.Rival r = asking(civ, 0);
        r.mGave = 2;
        r.mCalled = 1;
        r.dHaggled = true;
        Civ back = Civ.load(civ.save());
        Civ.Rival b = back.rival(0);
        assertEquals(Demands.D_SUPPLY, b.dKind);
        assertEquals(r.dBody, b.dBody);
        assertEquals(r.dSys, b.dSys);
        assertEquals(r.dAmt, b.dAmt, 1e-3);
        assertEquals(r.dDays, b.dDays, 1e-3);
        assertEquals(r.dSeq, b.dSeq);
        assertTrue(b.dHaggled);
        assertEquals(2, b.mGave);
        assertEquals(1, b.mCalled);
        assertEquals("civ27", Civ.SAVE_TAG);
        assertTrue("one line per rival in co-op", Coop.keyOf("rdemand\t0\t1").equals("rdemand\t0"));
    }
}
