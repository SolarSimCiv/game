package net.notaglitch.SolarSim;

import java.util.ArrayList;

/**
 * An encounter on your cargo routes, kept so the views can play it out: a pirate raider meeting your ships (or a
 * supply line), defence platforms firing on a raider, a rival's raiders at war taking a ship, a belt rock striking one.
 * Who fired is recorded by weapon (the ship's own, its escorts', the system's defence platforms), so the view animates
 * each with its own fire. The rules decide the outcome as before; this only remembers what happened. Plain Java,
 * host-run, transient: not saved, and not sent to co-op guests.
 */
final class Clash {
    /** who it was against */
    static final int PIRATE = 0, RIVAL = 1, ROCK = 2;
    /** how it ended */
    static final int SUNK = 0, DROVE_OFF = 1, PLUNDERED = 2, SEIZED = 3, ESCAPED = 4, TURNED_BACK = 5, STRUCK = 6, LOST = 7;
    static final String[] OUTCOME = {"pirate raider destroyed", "pirate raider driven off", "plundered by pirates", "seized by pirates", "got away from pirates", "pirate raider turned back", "struck by a rock", "lost to raiders"};
    /** platforms fire heavy rail; an escort with no weapon of its own still carries light guns, drawn as point defence */
    static final int PLATFORM = -1;
    /** how many are kept for the views */
    static final int KEEP = 24;

    int id, sys, foe, outcome;
    /** the ship it happened to (null: a supply line, or platforms against a raider alone) */
    String ship;
    /** the cargo kind it happened to (-1: none) */
    int kind = -1;
    int raider = -1;
    /** the rival's colour, for a rival's raiders */
    int color;
    /** the weapons that fired on your side, one entry each (Weapon.* or PLATFORM) */
    int[] guns = new int[0];
    double day;
    /** the ship carries the first gun itself (its own weapon, or it is an escort) */
    boolean own;

    static Clash add(Civ civ, int sys, int foe, int outcome, Logistics.Vessel s, int[] guns) {
        Clash c = new Clash();
        c.id = ++civ.clashSeq;
        c.sys = sys;
        c.foe = foe;
        c.outcome = outcome;
        c.ship = s == null ? null : s.name;
        c.kind = s == null ? -1 : s.kind;
        c.guns = guns == null ? new int[0] : guns;
        c.own = s != null && c.guns.length > 0 && (s.kind == Logistics.V_ESCORT || (Weapon.of(s) != Weapon.NONE && Weapon.armed(civ, Weapon.of(s))));
        c.day = civ.day;
        civ.clashes.add(c);
        while (civ.clashes.size() > KEEP) civ.clashes.remove(0);
        return c;
    }

    /** the weapons flying with a ship that fire in a fight: its own (missiles only with a salvo to hand), each escort's
     *  (an unarmed escort's light guns count as point defence), and every defence platform in the system */
    static int[] guns(Civ civ, Logistics.Vessel s, int sys) {
        ArrayList<Integer> g = new ArrayList<>();
        if (s != null) {
            ArrayList<Logistics.Vessel> group = new ArrayList<>();
            group.add(s); // its own gun first: the view fires it from the ship itself
            if (s.convoy != 0) for (Logistics.Vessel m : civ.vessels) if (m != s && m.convoy == s.convoy && m.state != Logistics.DOCKED) group.add(m);
            for (Logistics.Vessel m : group) {
                int w = Weapon.of(m);
                if (m.kind == Logistics.V_ESCORT) g.add(w == Weapon.NONE || !Weapon.armed(civ, w) ? Weapon.PD : w);
                else if (w != Weapon.NONE && Weapon.armed(civ, w)) g.add(w);
            }
        }
        int n = Pirates.platforms(civ, sys);
        for (int i = 0; i < n; i++) g.add(PLATFORM);
        int[] out = new int[g.size()];
        for (int i = 0; i < out.length; i++) out[i] = g.get(i);
        return out;
    }

    static int[] platformsOnly(Civ civ, int sys, boolean escort) {
        int n = Pirates.platforms(civ, sys);
        int[] out = new int[n + (escort ? 1 : 0)];
        for (int i = 0; i < n; i++) out[i] = PLATFORM;
        if (escort) out[n] = Weapon.PD;
        return out;
    }
}
