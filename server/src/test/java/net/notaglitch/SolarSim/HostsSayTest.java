package net.notaglitch.SolarSim;

import static org.junit.Assert.*;

import java.util.*;
import org.junit.Before;
import org.junit.Test;

/** What the host asks its mods about when a player's game reports what they did, since a console can't ask its own. */
public class HostsSayTest {
    private final List<String> asked = new ArrayList<>();
    private String refuse = "";
    private Civ now, then;

    @Before public void setUp() {
        now = Civ.found(0, "Sol", "Earth", 10, Civ.SP_TERRESTRIAL);
        Civ.Rival r = new Civ.Rival();
        r.id = 1;
        r.name = "Velari";
        r.met = true;
        now.rivals.add(r);
        then = Civ.load(now.save());
        now.hooks = new SimHooks() {
            private String say(String what) {
                asked.add(what);
                return !refuse.isEmpty() && what.startsWith(refuse) ? "No" : null;
            }
            @Override String research(String t) { return say("research"); }
            @Override String build(Civ.Colony c, String id, int level) { return say("build " + id + " " + level); }
            @Override String trade(String partner, int res, boolean buy, double amount, double credits) { return say("trade " + partner + " " + res + " " + buy + " " + amount + " " + credits); }
            @Override String treaty(Civ.Rival r, int treaty) { return say("treaty " + treaty); }
            @Override String declareWar(Civ.Rival r, boolean byYou) { return say("war"); }
            @Override String offerPeace(Civ.Rival r, boolean byYou) { return say("peace"); }
        };
    }

    private String ask(boolean versus, String... deals) {
        asked.clear();
        return Coop.askMods(now, then, deals.length == 0 ? null : List.of(deals), versus);
    }

    @Test public void nothingNewIsNothingToAsk() {
        assertNull(ask(false));
        assertNull(ask(true));
        assertEquals(List.of(), asked);
    }

    @Test public void buildingsAndDockyards() {
        then.colonies.get(0).mine++;
        then.colonies.get(0).farm += 2;
        Logistics.Dock d = new Logistics.Dock();
        d.sys = then.colonies.get(0).sys;
        d.body = then.colonies.get(0).body;
        then.docks.add(d);
        assertNull(ask(false));
        assertEquals(List.of("build mine " + then.colonies.get(0).mine, "build farm " + then.colonies.get(0).farm, "build dockyard 1"), asked);
        refuse = "build dockyard";
        assertEquals("No", ask(true));
    }

    @Test public void treatiesAndWars() {
        Civ.Rival r = then.rivals.get(0);
        r.trade = r.cohab = r.passage = true;
        assertNull(ask(false));
        assertEquals(List.of("treaty " + SimHooks.TRADE, "treaty " + SimHooks.COHABITATION, "treaty " + SimHooks.PASSAGE), asked);
        r.trade = r.cohab = r.passage = false;
        r.war = true;
        assertNull(ask(true));
        assertEquals("in Versus, a war the computer began isn't the player's", List.of(), asked);
        r.warAgg = true;
        refuse = "war";
        assertEquals("No", ask(true));
    }

    @Test public void researchBegunAndDoneSinceTheLastState() {
        then.tech[5] = true;
        assertNull(ask(false));
        assertEquals("in co-op the host does the research", List.of(), asked);
        refuse = "research";
        assertEquals("No", ask(true));
    }

    @Test public void tradesTravelWithThePlayersChanges() {
        then.deals = new ArrayList<>();
        then.res[1] = 500;
        assertTrue(then.sell(1, 10));
        assertEquals(1, then.deals.size());
        Coop.Diff d = new Coop.Diff();
        d.deals.addAll(then.deals);
        List<String> arrived = Coop.parseDiff(Coop.diffText(d, 0)).deals;
        assertEquals(then.deals, arrived);
        then = Civ.load(now.save());
        assertNull(ask(false, arrived.get(0), "damaged", "x\t99\t1\t1\t1", "x\t1\t1\tNaN\t1"));
        assertEquals(1, asked.size());
        assertTrue(asked.get(0), asked.get(0).startsWith("trade null 1 false 10.0 "));
        refuse = "trade";
        assertEquals("No", ask(true, arrived.get(0)));
    }
}
