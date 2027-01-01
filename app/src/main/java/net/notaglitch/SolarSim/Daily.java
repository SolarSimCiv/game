package net.notaglitch.SolarSim;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Random;
import net.notaglitch.SolarSim.Rooms.Spot;
import net.notaglitch.SolarSim.Street.Lot;

/**
 * Who is where in a city as the day goes by. Everyone of the front street has a bed of their own and most have work or school;
 * others come to buy, to pray or to be healed. Nobody is in two places. No drawing here.
 */
final class Daily {
    private static final int BED = 0, JOB = 1, HOME = 2, OUT = 3;

    private static final class Person {
        int id, wants = OUT;
        boolean child;
        Lot home;
        Spot bed, job;
        /** where they are on their way to, and for how long already */
        Spot goal;
        float since;
    }

    /** someone who left a building in sight, and has not come out of its door yet */
    static final class Leaver {
        Lot from;
        int id;
        float waits;
    }

    interface Seen { boolean sees(Lot l); }

    private final long seed;
    private int all;
    private final int kind;
    private final HashMap<Integer, Person> known = new HashMap<>();
    private final ArrayList<Person> order = new ArrayList<>();
    private final ArrayList<Lot> lots = new ArrayList<>();
    /** where everyone is who is in a building */
    final HashMap<Integer, Spot> in = new HashMap<>();
    /** those out in the street: CityView's */
    private final HashSet<Integer> street;
    final ArrayList<Leaver> leaving = new ArrayList<>();
    private final Random dice = new Random(11);
    private float hour, waits;
    /** nobody goes out much while there is a plague, and the beds of the clinic are full */
    boolean plague;

    /** all: how many people there are, from 1; boss: 0 leads the city from here; kind: the body they have */
    Daily(Street s, int all, int kind, boolean boss, HashSet<Integer> street) {
        this.seed = s.seed;
        this.all = all;
        this.kind = kind;
        this.street = street;
        ArrayList<Integer> grown = new ArrayList<>(), young = new ArrayList<>();
        for (int id = 1; id <= all; id++) (child(seed, id) ? young : grown).add(id);
        Random mix = new Random(seed);
        java.util.Collections.shuffle(grown, mix);
        java.util.Collections.shuffle(young, mix);
        int g = 0, y = 0;
        for (Lot l : s.rows[0].lots) if (!l.rooms.isEmpty()) {
            lots.add(l);
            for (Spot b : Rooms.spots(l)) if (b.role == Rooms.SLEEP) {
                if (b.child ? y >= young.size() : g >= grown.size()) continue;
                Person p = person(b.child ? young.get(y++) : grown.get(g++));
                p.home = l;
                p.bed = b;
            }
        }
        java.util.Collections.shuffle(grown, mix);
        java.util.Collections.shuffle(young, mix);
        g = y = 0;
        for (Lot l : lots) for (Spot j : Rooms.spots(l)) {
            boolean lead = boss && j.role == Rooms.WORK && j.shift == Rooms.DAY && (j.room.type == Rooms.R_THRONE || j.room.type == Rooms.R_COUNCIL);
            if (lead) {
                person(0).job = j;
                boss = false;
            } else if (j.role == Rooms.WORK && g < grown.size()) person(grown.get(g++)).job = j;
            else if (j.role == Rooms.STUDY && y < young.size()) person(young.get(y++)).job = j;
        }
    }

    /** there are more or fewer people now: newcomers get the beds and work that are free, and those gone leave theirs */
    void count(int n) {
        if (n == all) return;
        for (int i = order.size() - 1; i >= 0; i--) if (order.get(i).id > n) {
            int id = order.remove(i).id;
            free(id);
            known.remove(id);
        }
        ArrayList<Integer> guests = new ArrayList<>(in.keySet());
        for (int id : guests) if (id > n) free(id);
        leaving.removeIf(l -> l.id > n);
        all = n;
        HashSet<Spot> taken = new HashSet<>();
        for (Person p : order) { taken.add(p.bed); taken.add(p.job); }
        for (Lot l : lots) for (Spot s : Rooms.spots(l)) if (!taken.contains(s) && (s.role == Rooms.SLEEP || s.role == Rooms.WORK || s.role == Rooms.STUDY)) {
            boolean bed = s.role == Rooms.SLEEP, young = bed ? s.child : s.role == Rooms.STUDY;
            for (int id = 1; id <= all; id++) {
                Person p = known.get(id);
                if (child(seed, id) != young || p != null && (bed ? p.bed : p.job) != null) continue;
                if (p == null) p = person(id);
                if (bed) { p.bed = s; p.home = l; } else p.job = s;
                break;
            }
        }
    }

    static boolean child(long seed, int id) { return id > 0 && CityArt.hash(seed, 400 + id) > 0.84f; }

    private Person person(int id) {
        Person p = known.get(id);
        if (p == null) {
            known.put(id, p = new Person());
            order.add(p);
            p.id = id;
            p.child = child(seed, id);
        }
        return p;
    }

    // ---------------------------------------------------------------- the day

    private static boolean works(int shift, float t) { return shift == Rooms.NIGHT ? t >= 19.5f || t < 6.5f : shift == Rooms.LATE ? t >= 13 && t < 22 : t >= 8 && t < 17; }

    /** everyone is a little early or late in their own way */
    private float own(int id, float h) { return (h + 24 + (CityArt.hash(seed, 9000 + id) - 0.5f) * 1.4f) % 24; }

    private int wants(Person p, float h) {
        float t = own(p.id, h);
        if (p.job != null && (p.job.role == Rooms.STUDY ? t >= 8 && t < 14.5f : works(p.job.shift, t))) return JOB;
        if (p.bed == null) return OUT;
        boolean late = p.job != null && p.job.shift == Rooms.NIGHT;
        if (late ? t >= 7.5f && t < 15 : p.child ? t >= 20.5f || t < 6.5f : t >= 22 || t < 6) return BED;
        if (t < 8 || t >= 19.5f || CityArt.hash(seed * 31 + p.id, 50 + (int) (t / 1.5f)) < (plague ? 0.85f : 0.4f)) return HOME;
        return OUT;
    }

    /** how likely it is that a place for guests is taken */
    private float busy(Spot s, float h) {
        if (s.role == Rooms.PATIENT) return plague ? 1 : 0.6f;
        float k = s.shift == Rooms.LATE ? h >= 14 && h < 22 ? 0.85f : 0 : switch (s.room.type) {
            case Rooms.R_SHOP, Rooms.R_STATION -> h >= 7 && h < 20 ? 0.7f : 0;
            case Rooms.R_ALTAR, Rooms.R_OFFERING, Rooms.R_SHRINE -> h >= 6 && h < 21 ? 0.55f : 0;
            case Rooms.R_WAITING -> h >= 7 && h < 19 ? 0.6f : 0.15f;
            default -> h >= 8 && h < 18.5f ? 0.5f : 0;
        };
        return plague ? k * (s.room.type == Rooms.R_WAITING ? 1.3f : 0.3f) : k;
    }

    /** they are in a building, or have somewhere to be */
    boolean busy(int id) {
        if (in.containsKey(id) || leaves(id)) return true;
        Person p = known.get(id);
        return p != null && p.wants != OUT;
    }

    private boolean leaves(int id) {
        for (Leaver l : leaving) if (l.id == id) return true;
        return false;
    }

    // ---------------------------------------------------------------- coming and going

    private boolean sit(int id, Spot s) {
        boolean child = child(seed, id);
        if (s.who >= 0 || !Rooms.fits(s, kind, child)) return false;
        s.who = id;
        s.show = 0;
        in.put(id, s);
        return true;
    }

    /** true if they were in a building */
    private Lot free(int id) {
        Spot s = in.remove(id);
        if (s == null) return null;
        s.was = s.who;
        s.gone = s.show;
        s.who = -1;
        return s.room.lot;
    }

    private void out(Lot from, int id, Seen eyes) {
        if (from == null || eyes == null || !eyes.sees(from) || !Street.door(from)) return;
        Leaver l = new Leaver();
        l.from = from;
        l.id = id;
        leaving.add(l);
    }

    /** the place they want to be at, or null for the street */
    private Spot place(Person p, int wants) {
        if (wants == BED) return p.bed;
        if (wants == JOB) return p.job;
        if (wants == HOME) for (Spot s : Rooms.spots(p.home)) if (s.role == Rooms.HOME && s.who < 0 && (!s.child || p.child) && Rooms.fits(s, kind, p.child)) return s;
        return null;
    }

    private void turn(Person p, int wants, Seen eyes) {
        p.wants = wants;
        p.goal = null;
        Spot to = place(p, wants);
        Lot from = free(p.id);
        if (to == null) {
            out(from, p.id, eyes);
            return;
        }
        if (from != to.room.lot) out(from, p.id, eyes);
        if (from == to.room.lot || !street.contains(p.id) && !leaves(p.id) && (eyes == null || !eyes.sees(to.room.lot) || !Street.door(to.room.lot))) {
            sit(p.id, to);
            return;
        }
        p.goal = to;
        p.since = 0;
    }

    /** someone who may come in now and then: not a neighbor who should be elsewhere */
    private int guest(boolean child) {
        for (int i = 0; i < 14 && all > 0; i++) {
            int id = dice.nextInt(all) + 1;
            if (child(seed, id) == child && !street.contains(id) && !busy(id)) return id;
        }
        return -1;
    }

    /** time goes by; eyes: which buildings are in sight, so that people have to use their doors */
    void live(float dt, float h, Seen eyes) {
        for (Lot l : lots) for (Rooms.Room r : l.rooms) for (Spot s : r.spots) {
            if (s.who >= 0) s.show = Math.min(1, s.show + dt * 2.2f);
            s.gone = Math.max(0, s.gone - dt * 2.2f);
        }
        waits += dt;
        if (waits < 0.2f) return;
        dt = waits;
        waits = 0;
        hour = h;
        for (int i = leaving.size() - 1; i >= 0; i--) if ((leaving.get(i).waits += dt) > 8) leaving.remove(i); // out at the back
        for (Person p : order) {
            int wants = wants(p, h);
            if (wants != p.wants) turn(p, wants, eyes);
            if (p.goal == null || street.contains(p.id) || leaves(p.id)) continue;
            p.since += dt;
            if (p.since < 9 && eyes.sees(p.goal.room.lot)) continue;
            Spot to = p.goal;
            p.goal = null;
            if (!sit(p.id, to) && p.wants == HOME && (to = place(p, HOME)) != null) sit(p.id, to);
        }
        for (Lot l : lots) {
            boolean seen = eyes.sees(l);
            for (Rooms.Room r : l.rooms) for (Spot s : r.spots) {
                if (s.role < Rooms.GUEST) continue;
                float k = busy(s, h);
                if (s.who >= 0) {
                    s.stays -= dt;
                    if (s.stays > 0 && k > 0) continue;
                    int id = s.who;
                    free(id);
                    if (s.role == Rooms.GUEST) out(l, id, eyes);
                } else if ((!seen || s.role == Rooms.PATIENT || !Street.door(l)) && dice.nextFloat() < dt * k / 9) take(s);
            }
        }
    }

    private void take(Spot s) {
        int id = guest(s.child);
        if (id > 0 && sit(id, s)) s.stays = stay(s);
    }

    private float stay(Spot s) { return s.role == Rooms.PATIENT ? 60 + 60 * dice.nextFloat() : s.shift == Rooms.LATE ? 25 + 25 * dice.nextFloat() : 10 + 16 * dice.nextFloat(); }

    /** everyone where they are at that hour, at once */
    void settle(float h) {
        hour = h;
        leaving.clear();
        in.clear();
        for (Lot l : lots) for (Rooms.Room r : l.rooms) for (Spot s : r.spots) { s.who = s.was = -1; s.gone = 0; }
        for (Person p : order) {
            p.goal = null;
            p.wants = wants(p, h);
            if (street.contains(p.id)) { p.goal = place(p, p.wants); p.since = 0; continue; }
            Spot to = place(p, p.wants);
            if (to != null) sit(p.id, to);
        }
        for (Lot l : lots) for (Rooms.Room r : l.rooms) for (Spot s : r.spots) if (s.role >= Rooms.GUEST && dice.nextFloat() < busy(s, h)) take(s);
        for (Spot s : in.values()) s.show = 1;
    }

    /** someone passes a door: the place there is for them inside, or null */
    Spot door(int id, Lot l) {
        if (id > all) return null; // a visitor
        Person p = known.get(id);
        if (p != null && p.goal != null) return p.goal.room.lot == l && p.goal.who < 0 ? p.goal : null;
        if (p != null && p.home == l && p.wants == OUT && dice.nextFloat() < 0.3f) return null;
        for (Rooms.Room r : l.rooms) for (Spot s : r.spots) if (s.role == Rooms.GUEST && s.who < 0 && busy(s, hour) > 0.1f && (!s.child || child(seed, id)) && Rooms.fits(s, kind, child(seed, id))) return s;
        return null;
    }

    boolean goal(int id, Lot l) {
        Person p = known.get(id);
        return p != null && p.goal != null && p.goal.room.lot == l;
    }

    /** and now they are in */
    void enter(int id, Lot l) {
        Person p = known.get(id);
        Spot s = door(id, l);
        if (p != null && p.goal != null && p.goal.room.lot == l) p.goal = null;
        if (s != null && sit(id, s) && s.role == Rooms.GUEST) s.stays = stay(s);
    }

    /** someone from round the corner who is on the way to one of the buildings in sight */
    int coming() {
        for (Person p : order) if (p.goal != null && !street.contains(p.id) && !in.containsKey(p.id) && !leaves(p.id)) return p.id;
        return -1;
    }

    int inside(Lot l) {
        int n = 0;
        for (Rooms.Room r : l.rooms) for (Spot s : r.spots) if (s.who >= 0) n++;
        return n;
    }

    /** who sleeps there (tests) */
    List<Integer> residents(Lot l) {
        ArrayList<Integer> ids = new ArrayList<>();
        for (Person p : order) if (p.home == l) ids.add(p.id);
        return ids;
    }
}
