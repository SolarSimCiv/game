package net.notaglitch.SolarSim;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Random;
import net.notaglitch.SolarSim.PeopleArt.Look;
import net.notaglitch.SolarSim.mods.HomeState;
import net.notaglitch.SolarSim.mods.HomeState.Family;
import net.notaglitch.solarsim.api.registry.AgeDef;
import net.notaglitch.solarsim.api.registry.GameModeDef;

/**
 * The family that leads a people before space travel, from the commander the player made to the one who takes them to the
 * stars. Each leads for a while, finds a partner, has children, grows old, and one of the children follows. Many more
 * generations pass than the player sees. It is about looks and names: no number of the game changes by it.
 */
final class Lineage {
    private Lineage() {}

    /** of the time someone leads: when there are suitors, when the family stops waiting for the player, when children come, and when old age begins */
    static final double SUITORS = 0.08, PATIENCE = 0.4, FIRST = 0.12, NEXT = 0.17, OLD = 0.6;
    static final int CHILDREN = 4;

    static GameModeDef.Family rules(Civ c) {
        GameModeDef.Home r = Ages.rules(c);
        return r == null ? null : r.family();
    }

    /** the family, or null. It is remembered in the space ages */
    static Family of(Civ c) { return c == null || c.modState.home == null ? null : c.modState.home.family; }

    /** a family leads them now */
    static boolean on(Civ c) { return Homeland.on(c) && of(c) != null; }

    /** how long each of them leads, in seconds of normal speed */
    static double span(Civ c) {
        GameModeDef.Family r = rules(c);
        AgeDef a = Ages.now(c);
        return r == null || a == null ? 420 : Math.max(20, a.minutes() * 60 / r.heirs());
    }

    /** how far the time of the one who leads now has gone: 0, just begun, to 1 */
    static double gone(Civ c) { return Math.max(0, Math.min(1, (c.modState.home.time - of(c).since) / span(c))); }

    // ---------------------------------------------------------------- time

    /** once a second, where the galaxy is run */
    static void tend(Civ c, Galaxy g) {
        if (rules(c) == null || Ages.now(c) == null) return;
        HomeState h = c.modState.home;
        if (h.family == null || h.family.founder.isEmpty() && !c.commander.isEmpty()) begin(c); // or an older galaxy's player has chosen one now
        Family f = h.family;
        double len = span(c), t = (h.time - f.since) / len;
        if (f.head().with == null) {
            if (t >= SUITORS && f.suitors.size() < 3) offer(c);
            if (t >= PATIENCE && !f.suitors.isEmpty()) wed(c, f.suitors.get((int) (f.roll() * f.suitors.size())));
        } else if (f.children.size() < wanted(f) && (h.time - f.wed) / len >= FIRST + NEXT * f.children.size()) born(c);
        if (t >= 1) pass(c, g, false);
    }

    /** how many children there will be if nothing else happens */
    private static int wanted(Family f) { return 1 + (Kin.chance(f.head().seed, 90) < 0.75f ? 1 : 0) + (Kin.chance(f.head().seed, 91) < 0.35f ? 1 : 0); }

    /** the founder, and in a galaxy that is further on already one heir for each age behind it */
    static void begin(Civ c) {
        HomeState h = c.modState.home;
        Family f = new Family();
        f.founder = c.commander;
        f.random = (31L * c.homeSys + c.homeBody.hashCode()) * 31 + c.commander.hashCode();
        List<AgeDef> all = Ages.all(c);
        h.family = f;
        for (int i = 0; i <= Math.min(h.age, all.size() - 1); i++) {
            Family.Head x = new Family.Head();
            x.age = Math.min(7, i);
            x.year = all.get(i).from();
            x.seed = f.seed();
            if (i > 0) f.head().with = someone(c, f.roll() < 0.5 ? "" : stranger(c));
            x.name = i == 0 ? Commander.named(c) : name(c);
            if (x.name.isEmpty()) x.name = name(c);
            f.heads.add(x);
        }
        f.since = h.time;
        f.drawn = null;
    }

    private static void offer(Civ c) {
        Family f = of(c);
        for (int i = f.suitors.size(); i < 3; i++) f.suitors.add(someone(c, i == 0 || i == 2 && f.roll() < 0.4 ? "" : stranger(c)));
        f.drawn = null;
    }

    /** someone grown up from there who could be a partner */
    private static Family.Kin someone(Civ c, String from) {
        Family.Kin k = new Family.Kin();
        k.seed = of(c).seed();
        k.name = name(c);
        k.from = from;
        return k;
    }

    /** a tribe or country on good terms with them, or "" */
    private static String stranger(Civ c) {
        HomeState h = c.modState.home;
        ArrayList<String> can = new ArrayList<>();
        for (HomeState.Tribe t : h.tribes) if (t.met && t.mood >= -10) can.add(tribe(t));
        for (HomeState.Country k : h.countries) if (!k.gone && !k.war && k.attitude > -30) can.add(country(k));
        return can.isEmpty() ? "" : can.get((int) (of(c).roll() * can.size()));
    }

    static String tribe(HomeState.Tribe t) { return "tribe:" + t.name; }
    static String country(HomeState.Country k) { return "country:" + k.name; }

    /** where the partner of the one who leads comes from, or "" */
    static String partnerFrom(Civ c) { return on(c) && head(c).with != null ? head(c).with.from : ""; }

    /** where someone comes from, in words */
    static String from(String from) {
        return from.startsWith("tribe:") ? "from the " + from.substring(6) : from.startsWith("country:") ? "from " + from.substring(8) : "one of your people";
    }

    private static void wed(Civ c, Family.Kin k) {
        Family f = of(c);
        f.head().with = k;
        f.suitors.clear();
        f.wed = c.modState.home.time;
        f.drawn = null;
        c.hooks.family(SimHooks.WEDDING, k);
    }

    private static void born(Civ c) {
        Family f = of(c);
        Family.Kin k = someone(c, "");
        k.born = c.modState.home.time;
        f.children.add(k);
        f.drawn = null;
        c.hooks.family(SimHooks.BIRTH, k);
    }

    /** the heir leads from now on */
    private static void pass(Civ c, Galaxy g, boolean alive) {
        HomeState h = c.modState.home;
        Family f = h.family;
        if (f.heads.size() >= Family.MOST) return;
        if (f.head().with == null) {
            if (f.suitors.isEmpty()) offer(c);
            wed(c, f.suitors.get(0));
        }
        if (f.children.isEmpty()) born(c);
        Family.Kin k = f.children.get(Math.max(0, Math.min(f.children.size() - 1, f.heir)));
        Family.Head old = f.head(), x = new Family.Head();
        x.name = k.name;
        x.seed = k.seed;
        x.age = Commander.age(c);
        x.year = Homeland.year(c);
        f.heads.add(x);
        f.children.clear();
        f.suitors.clear();
        f.heir = 0;
        f.since = h.time;
        f.wed = 0;
        f.drawn = null;
        long many = Math.round((x.year - old.year) / 25);
        c.events.add(alive ? old.name + " steps down, and " + x.name + " leads your people now"
                : many > 1 ? "The time of " + old.name + " is long past. " + String.format(Locale.US, "%,d", many) + " generations later, " + x.name + " of the same family leads your people"
                : old.name + (c.robotic() ? " has been switched off for the last time, and " : " has passed away, and ") + x.name + " leads your people now");
        c.hooks.family(SimHooks.NEW_HEAD, k);
        if (g != null) ModGameplay.offer(c, g, "heir", (int) h.time);
    }

    /** space has been reached: whoever leads them now is the commander from here on */
    static void last(Civ c) {
        if (!on(c)) return;
        Album a = album(c);
        c.commander = Looks.write(head(c).name, Kin.dressed(a.heads.get(a.heads.size() - 1), 8, head(c).seed));
        of(c).children.clear();
        of(c).suitors.clear();
    }

    // ---------------------------------------------------------------- what the player decides, and what stories do

    /** partner SEED, any (the family chooses), or heir SEED. Null when done, or why not */
    static String order(Civ c, String what, String who) {
        Family f = on(c) ? of(c) : null;
        if (f == null) return "Not possible here";
        switch (what) {
            case "partner":
                if (f.head().with != null) return f.head().name + " has a partner already";
                for (Family.Kin k : f.suitors) if (Integer.toString(k.seed).equals(who)) {
                    wed(c, k);
                    return null;
                }
                return "They have gone home";
            case "any":
                if (f.head().with != null) return f.head().name + " has a partner already";
                if (f.suitors.isEmpty()) return "Nobody has asked yet";
                wed(c, f.suitors.get((int) (f.roll() * f.suitors.size())));
                return null;
            case "heir":
                for (int i = 0; i < f.children.size(); i++) if (Integer.toString(f.children.get(i).seed).equals(who)) {
                    f.heir = i;
                    return null;
                }
                return "They no longer live here";
            default: return "Not possible here";
        }
    }

    static boolean met(Civ c, String condition, double amount) {
        Family f = on(c) ? of(c) : null;
        if (f == null) return false;
        Family.Kin with = f.head().with;
        return switch (condition) {
            case "generation" -> f.heads.size() >= amount;
            case "heirs" -> f.children.size() >= Math.max(1, amount);
            case "partner" -> with != null;
            case "no_partner" -> with == null;
            case "partner_tribe" -> with != null && with.from.startsWith("tribe:");
            default -> with != null && with.from.startsWith("country:");
        };
    }

    static void apply(Civ c, String effect) {
        Family f = on(c) ? of(c) : null;
        if (f == null) return;
        HomeState h = c.modState.home;
        switch (effect) {
            case "heir":
                if (f.head().with != null && f.children.size() < CHILDREN) born(c);
                break;
            case "suitor":
                if (f.head().with != null) break;
                if (f.suitors.size() >= 4) f.suitors.remove(3);
                f.suitors.add(someone(c, h.speaker >= 0 && h.speaker < h.tribes.size() ? tribe(h.tribes.get(h.speaker)) : stranger(c)));
                f.drawn = null;
                break;
            case "wedding":
                if (f.head().with != null) break;
                if (f.suitors.isEmpty()) offer(c);
                wed(c, f.suitors.get(f.suitors.size() - 1));
                break;
            case "change_heir":
                if (f.children.size() > 1) f.heir = (f.heir + 1) % f.children.size();
                break;
            default:
                pass(c, c.galaxyRef, true);
        }
    }

    /** the names in a text */
    static String told(Civ c, String s) {
        if (s.indexOf('{') < 0) return s;
        Family f = on(c) ? of(c) : null;
        String lead = f == null ? Commander.name(c) : f.head().name;
        Family.Kin with = f == null ? null : f.head().with, heir = f == null || f.children.isEmpty() ? null : f.children.get(Math.min(f.heir, f.children.size() - 1));
        s = s.replace("{commander}", lead.isEmpty() ? "your leader" : lead).replace("{partner}", with == null ? "someone" : with.name).replace("{heir}", heir == null ? "the heir" : heir.name);
        return s.isEmpty() ? s : Character.toUpperCase(s.charAt(0)) + s.substring(1);
    }

    // ---------------------------------------------------------------- names

    private static final String[] HEAD = {"A", "Be", "Ca", "Da", "E", "Fe", "Ga", "Ha", "I", "Jo", "Ka", "Le", "Mi", "Na", "O", "Pe", "Ra", "Sa", "Ta", "U", "Ve", "Wi", "Ya", "Ze"},
            TAIL = {"ra", "lin", "mo", "ven", "sha", "ri", "do", "nel", "ka", "th", "sil", "wen", "ro", "mi", "jan", "la"};

    /** one nobody of late has had */
    private static String name(Civ c) {
        Family f = of(c);
        GameModeDef.Family r = rules(c);
        List<String> all = r == null ? null : Ages.own(c, r.names());
        for (int tries = 0; ; tries++) {
            String n = all != null && !all.isEmpty() ? all.get((int) (f.roll() * all.size()))
                    : c.robotic() ? "" + (char) ('A' + (int) (f.roll() * 26)) + (char) ('A' + (int) (f.roll() * 26)) + "-" + (int) (10 + f.roll() * 90)
                    : HEAD[(int) (f.roll() * HEAD.length)] + TAIL[(int) (f.roll() * TAIL.length)];
            n = Looks.name(n);
            if (tries >= 40 || !n.isEmpty() && !taken(f, n)) return n;
        }
    }

    private static boolean taken(Family f, String n) {
        for (int i = Math.max(0, f.heads.size() - 14); i < f.heads.size(); i++) {
            Family.Head x = f.heads.get(i);
            if (n.equals(x.name) || x.with != null && n.equals(x.with.name)) return true;
        }
        for (Family.Kin k : f.children) if (n.equals(k.name)) return true;
        for (Family.Kin k : f.suitors) if (n.equals(k.name)) return true;
        return false;
    }

    // ---------------------------------------------------------------- how they look

    /** everyone of a family, drawn once */
    private static final class Album {
        final ArrayList<Look> heads = new ArrayList<>(), partners = new ArrayList<>();
        final Map<String, Look> others = new LinkedHashMap<>();
    }

    private static final Map<String, Album> albums = new LinkedHashMap<>();

    private static synchronized Album album(Civ c) {
        Family f = of(c);
        if (f.drawn instanceof Album a) return a;
        StringBuilder key = new StringBuilder(f.founder).append('\t').append(c.homeSys).append('\t').append(c.homeBody).append('\t').append(c.species).append(c.modState.customSpeciesId)
                .append(ModPeople.def(Commander.people(c.customSpecies())) != null);
        for (Family.Head h : f.heads) key.append('\t').append(h.seed).append(' ').append(h.age).append(h.with == null ? "" : " " + h.with.seed + " " + h.with.from);
        Album a = albums.get(key.toString());
        if (a == null) {
            if (albums.size() >= 6) albums.remove(albums.keySet().iterator().next());
            albums.put(key.toString(), a = new Album());
            for (int i = 0; i < f.heads.size(); i++) {
                Family.Head h = f.heads.get(i);
                a.heads.add(i == 0 ? founder(c, f) : Kin.child(a.heads.get(i - 1), a.partners.get(i - 1), h.seed, h.age));
                a.partners.add(h.with == null ? null : partner(c, a.heads.get(0), a.heads.get(i), h.with, h.age));
            }
        }
        f.drawn = a;
        return a;
    }

    private static Look founder(Civ c, Family f) {
        Look k = f.founder.isEmpty() ? null : Looks.read(f.founder);
        return k != null ? k : Commander.born(c.species, Commander.people(c.customSpecies()), 31L * c.homeSys + c.homeBody.hashCode(), 0);
    }

    private static Look partner(Civ c, Look founder, Look of, Family.Kin k, int age) {
        Look p = k.from.isEmpty() ? ordinary(of, k.seed * 31L, k.seed, age) : Kin.kin(folk(c, founder, k.from), k.seed, age);
        p.child = false;
        return p;
    }

    /** somebody grown up with that body, without a name of their own */
    private static Look ordinary(Look of, long world, long seed, int age) {
        if (of.of != null) return Mixed.other(of, seed, age, false);
        var d = ModPeople.def(of.people);
        Look k = null;
        if (d != null) for (int i = 0; i < 20 && (k == null || k.visitor > 0); i++) k = ModPeople.someone(d, seed + i * 7919L, age);
        else k = Kin.anyone(of.kind, of.sub, world, seed, age);
        k.child = false;
        return k;
    }

    /** the elder of a tribe or a country, whom all of them take after: another people of the same world */
    static Look folk(Civ c, String from) { return folk(c, on(c) ? album(c).heads.get(0) : Commander.of(c), from); }

    private static final int[] LAND = {PeopleArt.HUMAN, PeopleArt.ANIMAL, PeopleArt.ANIMAL, PeopleArt.REPTILE, PeopleArt.INSECT, PeopleArt.AVIAN};

    private static Look folk(Civ c, Look founder, String from) {
        long seed = (31L * c.homeSys + c.homeBody.hashCode()) * 31 + from.hashCode();
        int age = Commander.age(c);
        if (ModPeople.def(founder.people) != null) return ordinary(founder, seed, seed, age);
        Random r = new Random(seed);
        Look like = new Look();
        like.kind = founder.kind;
        like.sub = founder.sub;
        double f = r.nextDouble();
        if (f < 0.4 && Commander.species(founder) == Civ.SP_TERRESTRIAL) like.kind = LAND[r.nextInt(LAND.length)];
        if (like.kind == PeopleArt.CUSTOM) return Mixed.other(founder, seed, age, true);
        if (f < 0.75 || like.kind != founder.kind) like.sub = r.nextInt(PeopleArt.SUBS[like.kind].length);
        return ordinary(like, seed, seed, age);
    }

    static Family.Head head(Civ c) { return of(c).head(); }

    /** who leads now, in the clothes of the age, and as old as they are */
    static Look look(Civ c) {
        Album a = album(c);
        int i = a.heads.size() - 1, age = Commander.age(c), old = (int) Math.round(5 * Math.max(0, (gone(c) - OLD) / (1 - OLD)));
        return a.others.computeIfAbsent("now " + i + " " + age + " " + old, x -> Kin.aged(i == 0 && age == 0 ? a.heads.get(0) : Kin.dressed(a.heads.get(i), age, head(c).seed), old / 5f));
    }

    /** as they were when they began to lead, or their partner */
    static Look look(Civ c, int head, boolean partner) { return (partner ? album(c).partners : album(c).heads).get(head); }

    static Look suitor(Civ c, Family.Kin k) {
        Album a = album(c);
        return a.others.computeIfAbsent("suitor " + k.seed, x -> partner(c, a.heads.get(0), a.heads.get(a.heads.size() - 1), k, Commander.age(c)));
    }

    /** one of the children, small until the time of their parent is nearly over */
    static Look child(Civ c, Family.Kin k) {
        Album a = album(c);
        int i = a.heads.size() - 1;
        boolean small = !grown(c, k);
        if (a.partners.get(i) == null) return a.heads.get(i);
        return a.others.computeIfAbsent((small ? "child " : "grown ") + k.seed, x -> {
            Look l = Kin.child(a.heads.get(i), a.partners.get(i), k.seed, Commander.age(c));
            l.child = small && l.kind != PeopleArt.ROBOT;
            return l;
        });
    }

    static boolean grown(Civ c, Family.Kin k) { return c.robotic() || c.modState.home.time - k.born > 0.3 * span(c); }

    /**
     * Whom one of the people takes after: at first all of them the founder, and with every generation a few more someone of
     * the family since, or a partner who came to it.
     */
    static Look kin(Civ c, long self) {
        Album a = album(c);
        for (int i = a.heads.size() - 1; i > 0; i--) if (Kin.chance(self, 60 + i) < 0.11f) {
            Look with = a.partners.get(i - 1);
            return with != null && Kin.chance(self, 59) < 0.3f ? with : a.heads.get(i);
        }
        return a.heads.get(0);
    }
}
