package net.notaglitch.SolarSim;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Random;
import net.notaglitch.SolarSim.mods.GameContentRegistry;
import net.notaglitch.solarsim.api.ModId;
import net.notaglitch.solarsim.api.registry.NativeDef;
import net.notaglitch.solarsim.api.registry.SpeciesDef;
import net.notaglitch.solarsim.api.registry.VanillaIds;
import net.notaglitch.solarsim.api.registry.WorldGenDef;

/**
 * Native peoples (experimental): people on their own world who can't travel in space yet. A new galaxy places them from
 * its seed, on worlds that suit their species, mods' species included. The player studies them, trades with them, allies
 * with them or rules them by force. They have no ships and never leave their world. In co-op the host runs them; in
 * Versus every civilization has its own standing with the same peoples.
 */
final class Natives {
    private Natives() {}

    static final String[] AGES = {"Stone Age", "Copper Age", "Bronze Age", "Iron Age", "Ancient Age", "Medieval Age", "Early Modern Age", "Modern Age"};
    /** the share of a world's room its people can use in each age */
    private static final double[] ROOM = {0.004, 0.01, 0.025, 0.05, 0.1, 0.18, 0.3, 0.6};
    /** what stands between two peoples; LOST: another player rules them */
    static final int NEUTRAL = 0, STUDY = 1, TRADE = 2, ALLY = 3, RULED = 4, JOINED = 5, LOST = 6;
    static final String[] STATUS = {"No dealings", "Studied", "Trading", "Allied", "Subjugated", "Part of your civilization", "Ruled by others"};

    /** stars for each native people, and the most a galaxy gets */
    static final int STARS_EACH = 35, MOST = 40;
    static final double TRADE_MOOD = -10, ALLY_MOOD = 30, JOIN_MOOD = 75, JOIN_DAYS = 365;
    static final int JOIN_AGE = 4;
    static final double GIFT_CR = 60, AID_CR = 120, AID_SCI = 30, AID_AGE = 0.35;
    /** the least room (millions) a world needs for its species to have risen there */
    private static final double LEAST_ROOM = 60;

    static final class People {
        int id;
        String name = "";
        /** the species' registry id; it stays when its mod is off, with the name it had */
        String species = VanillaIds.SP_TERRESTRIAL.toString(), speciesName = "Terrestrial";
        int sys;
        String body = "";
        int ptype;
        boolean moon;
        double mass;
        /** millions of people, and the room the world has for them in the last age */
        double pop, room;
        /** 0 (Stone Age) to just below 8 (the end of the Modern Age) */
        double age;
        /** what they think of the player, -100 to 100, and what that settles at by itself */
        double mood, base;
        boolean met;
        int status;
        /** days with this status */
        double days;
        /** 0..1 while ruled: at 1 they rise up */
        double unrest;
        /** days until another gift, or another lesson, counts in full */
        double giftIn, aidIn;
        /** who rules them, with LOST */
        String ruler = "";
        /** the {@link NativeDef} they came from, or "" */
        String def = "";

        int stage() { return Math.max(0, Math.min(AGES.length - 1, (int) age)); }
        boolean yours() { return status == RULED || status == JOINED; }
        /** the player's settlers and rigs may land beside them */
        boolean open() { return status == ALLY || yours(); }
    }

    // ---------------------------------------------------------------- species

    /** the game's own species by number, or -1 for a mod's */
    static int vanilla(String species) {
        for (int i = 0; i < Civ.NSPECIES; i++) if (ModWatch.speciesId(i).equals(species)) return i;
        return -1;
    }

    /** a mod's species, or null: one of the game's, or its mod is off */
    static SpeciesDef def(String species) {
        GameContentRegistry reg = GameModes.registry();
        if (reg == null || vanilla(species) >= 0) return null;
        try {
            return reg.species().get(ModId.of(species)).orElse(null);
        } catch (RuntimeException damaged) {
            return null;
        }
    }

    static double zoneFit(Civ civ, String species, int zone) {
        int v = vanilla(species);
        if (v >= 0) return VanillaContent.zoneFit(civ, v, zone);
        SpeciesDef d = def(species);
        if (d == null) return 0.5;
        return Math.max(0, Math.min(1, zone == Civ.Z_OCEAN ? d.oceanFit() : zone == Civ.Z_LAND ? d.landFit() : d.rockFit()));
    }

    /** how kind a world type is to them. A species' own kind of homeworld is as good as a living world */
    static double typeFit(Civ civ, String species, int ptype) {
        if (ptype < 0 || ptype >= Civ.TYPE_FIT[0].length) return 0;
        int v = vanilla(species);
        if (v >= 0) return VanillaContent.typeFit(civ, v, ptype);
        SpeciesDef d = def(species);
        if (d == null) return 0;
        String type = WorldGenDef.WORLDS.get(ptype);
        if (type.equals(d.homeworld())) return 1;
        Double fit = d.worldTypeFit().get(type);
        if (fit == null && ptype == Body.P_BIO) fit = d.worldTypeFit().get("terran");
        return fit == null ? 0 : Math.max(0, Math.min(1, fit));
    }

    /** the room (millions) a world has for a species. It uses each kind's usual surface, so that every device agrees */
    static double room(Civ civ, String species, int ptype, double mass, boolean moon) {
        double h = 0;
        double[] zones = Civ.defaultZones(ptype);
        for (int z = 0; z < Civ.NZONE; z++) h += zones[z] * zoneFit(civ, species, z);
        return Civ.CAP_BASE * Civ.sizeMul(ptype, mass, moon) * h * typeFit(civ, species, ptype);
    }

    /** whether a species could have risen on a world: organic peoples of the game's own need a living one */
    static boolean rises(Civ civ, String species, int ptype) {
        if (!Civ.solid(ptype) || ptype == Body.P_COMET) return false;
        int v = vanilla(species);
        if (v >= 0) return Rivals.homeSuits(v, ptype);
        return typeFit(civ, species, ptype) >= 0.5;
    }

    /** the zones left to the player on a world they share */
    static double[] shared(Civ civ, People n, double[] zones) {
        double[] out = new double[Civ.NZONE];
        for (int k = 0; k < Civ.NZONE; k++) {
            double a = civ.speciesZoneFit(k), b = zoneFit(civ, n.species, k);
            // a people that has little of the world yet leaves the rest to others
            double theirs = a + b <= 0 ? 0.5 : b / (a + b);
            out[k] = zones[k] * (1 - theirs * Math.min(1, n.pop / Math.max(1, n.room)));
        }
        return out;
    }

    // ---------------------------------------------------------------- lookups

    static People at(Civ civ, int sys, String body) {
        for (People n : civ.natives) if (n.sys == sys && n.body.equals(body)) return n;
        return null;
    }

    static People byId(Civ civ, int id) {
        for (People n : civ.natives) if (n.id == id) return n;
        return null;
    }

    static String text(People n) {
        return "The " + n.name + " · " + n.speciesName + " · " + AGES[n.stage()] + " · " + Civ.fmtPop(n.pop);
    }

    /** the player has a colony or a craft of any kind in their system: without one there is nobody to talk to */
    static boolean reach(Civ civ, People n) {
        for (Civ.Colony c : civ.colonies) if (c.sys == n.sys) return true;
        for (Civ.CraftRec k : civ.crafts) if (k.sys == n.sys) return true;
        return false;
    }

    /** why nobody may settle or mine here, or null */
    static String landBlock(Civ civ, int sys, String body) {
        People n = at(civ, sys, body);
        if (n == null || n.open()) return null;
        if (n.status == LOST) return "The " + n.name + " live here, ruled by " + n.ruler;
        return "The " + n.name + " live here and can't travel in space yet. Ally with them or rule them to land beside them";
    }

    // ---------------------------------------------------------------- where they live

    /** a world that could have a people, and how likely it is to be chosen */
    private static final class Site {
        Galaxy.StarSys st;
        String body;
        int type;
        double mass, key;
        boolean moon;
    }

    static int count(Galaxy g) {
        return Math.max(2, Math.min(MOST, Math.round((g.genStars - g.hazCount) / (float) STARS_EACH)));
    }

    /** the species that can appear: the game's, then those of mods, always in the same order */
    static List<String> speciesPool() {
        List<String> out = new ArrayList<>();
        for (int i = 0; i < Civ.NSPECIES; i++) out.add(ModWatch.speciesId(i));
        GameContentRegistry reg = GameModes.registry();
        if (reg != null) {
            List<String> own = new ArrayList<>();
            for (SpeciesDef d : reg.species().all()) if (vanilla(d.id().toString()) < 0) own.add(d.id().toString());
            java.util.Collections.sort(own);
            out.addAll(own);
        }
        return out;
    }

    /** Puts native peoples on a new galaxy's worlds, once. The rivals and the player are there already and keep theirs. */
    static void place(Civ civ, Galaxy g) {
        civ.nativesPlaced = true;
        if (g == null || g.systems.isEmpty() || GameModes.off(civ, "natives")) return;
        Random r = new Random(g.seed * 0x9E3779B97F4A7C15L + 0x4E41);
        HashSet<Integer> taken = new HashSet<>();
        taken.add(civ.homeSys);
        for (Civ.Colony c : civ.colonies) taken.add(c.sys);
        for (Civ.RCol c : civ.rcols) taken.add(c.sys);
        List<Site> sites = new ArrayList<>();
        for (int s = 0; s < g.base(); s++) {
            Galaxy.StarSys st = g.systems.get(s);
            for (Galaxy.Planet p : st.planets) {
                site(sites, st, p.name, p.type, p.m, p.tag, false, r);
                for (Galaxy.Moon m : p.moons) site(sites, st, m.name, m.type, m.m, m.tag, true, r);
            }
        }
        sites.removeIf(x -> taken.contains(x.st.index) || !Rivals.livable(x.st));
        sites.sort((a, b) -> a.key != b.key ? Double.compare(b.key, a.key) : a.st.index != b.st.index ? a.st.index - b.st.index : a.body.compareTo(b.body));
        int want = count(g);
        List<String> pool = speciesPool();
        HashSet<String> names = new HashSet<>();
        for (Civ.Rival v : civ.rivals) names.add(v.name);
        // the peoples mods bring have their place first
        for (NativeDef d : known(civ, g)) {
            if (civ.natives.size() >= MOST || names.contains(d.name())) continue;
            for (Site x : sites) {
                if (taken.contains(x.st.index) || !fits(civ, d.speciesId().toString(), x)) continue;
                People n = found(civ, r, names, d.speciesId().toString(), x);
                n.def = d.id().toString();
                n.name = d.name();
                names.add(d.name());
                if (d.age() != null) n.age = d.age();
                n.pop = d.population() > 0 ? Math.min(n.room, d.population()) : Math.max(0.1, roomNow(n) * 0.8);
                if (d.attitude() != null) n.mood = n.base = d.attitude();
                taken.add(x.st.index);
                break;
            }
        }
        // one people each for the species of mods, as long as that leaves most of the galaxy to the game's own
        int guests = 0;
        for (int i = Civ.NSPECIES; i < pool.size() && guests < Math.max(1, want / 3); i++) {
            for (Site x : sites) {
                if (taken.contains(x.st.index) || !fits(civ, pool.get(i), x)) continue;
                found(civ, r, names, pool.get(i), x);
                taken.add(x.st.index);
                guests++;
                break;
            }
        }
        for (Site x : sites) {
            if (civ.natives.size() >= want) break;
            if (taken.contains(x.st.index)) continue;
            List<String> can = new ArrayList<>();
            for (String sp : pool) if (fits(civ, sp, x)) can.add(sp);
            if (can.isEmpty()) continue;
            found(civ, r, names, can.get(r.nextInt(can.size())), x);
            taken.add(x.st.index);
        }
    }

    /** the peoples of mods that come to this galaxy, always in the same order */
    private static List<NativeDef> known(Civ civ, Galaxy g) {
        GameContentRegistry reg = GameModes.registry();
        List<NativeDef> out = new ArrayList<>();
        if (reg == null) return out;
        for (NativeDef d : reg.natives().all()) if (GameModes.here(civ, d.id()) && g.genStars >= d.minStars()
                && new Random(g.seed * 31 + d.id().toString().hashCode()).nextDouble() < d.chance()) out.add(d);
        out.sort((a, b) -> a.id().toString().compareTo(b.id().toString()));
        return out;
    }

    private static boolean fits(Civ civ, String species, Site x) {
        return rises(civ, species, x.type) && room(civ, species, x.type, x.mass, x.moon) >= LEAST_ROOM;
    }

    private static void site(List<Site> out, Galaxy.StarSys st, String body, int type, double mass, int tag, boolean moon, Random r) {
        double luck = r.nextDouble(); // rolled for every world, so that one world never changes the others
        if (tag != 0 || !Civ.solid(type) || type == Body.P_COMET) return;
        Site x = new Site();
        x.st = st;
        x.body = body;
        x.type = type;
        x.mass = mass;
        x.moon = moon;
        double weight = Civ.habitable(type) ? moon ? 0.6 : 1 : moon ? 0.01 : 0.03; // life is rare where nothing grows
        x.key = Math.pow(luck, 1 / weight);
        out.add(x);
    }

    private static People found(Civ civ, Random r, HashSet<String> names, String species, Site x) {
        People n = new People();
        n.id = civ.natives.size();
        int v = vanilla(species);
        do n.name = Rivals.peopleName(r, v >= 0 ? v : r.nextInt(Civ.NSPECIES)); while (!names.add(n.name));
        n.species = species;
        SpeciesDef d = def(species);
        n.speciesName = v >= 0 ? Civ.SPECIES_NAMES[v] : d == null ? "Unknown species" : d.name();
        n.sys = x.st.index;
        n.body = x.body;
        n.ptype = x.type;
        n.moon = x.moon;
        n.mass = x.mass;
        n.room = room(civ, species, x.type, x.mass, x.moon);
        n.age = r.nextDouble() * 6.8;
        n.pop = Math.max(0.1, roomNow(n) * (0.6 + 0.35 * r.nextDouble()));
        n.base = -15 + 40 * r.nextDouble();
        n.mood = n.base;
        civ.natives.add(n);
        return n;
    }

    /** the same peoples for a civilization that joins later: nobody has met them */
    static void copyTo(Civ from, Civ to) {
        to.nativesOn = from.nativesOn;
        to.nativesPlaced = from.nativesPlaced;
        to.natives.clear();
        for (People o : from.natives) {
            People n = copy(o);
            n.met = false;
            n.mood = n.base;
            n.status = NEUTRAL;
            n.ruler = "";
            n.days = n.unrest = n.giftIn = n.aidIn = 0;
            to.natives.add(n);
        }
    }

    static People copy(People n) { return read(line(n).split("\t", -1)); }

    // ---------------------------------------------------------------- their days

    /** the people a world can feed now: more with every age, passing smoothly from one to the next */
    static double roomNow(People n) {
        int s = n.stage();
        double next = ROOM[Math.min(ROOM.length - 1, s + 1)], into = Math.max(0, Math.min(1, n.age - s));
        return Math.max(0.1, n.room * (ROOM[s] + (next - ROOM[s]) * into));
    }

    static void tick(Civ civ, Galaxy g, double dt) {
        if (g == null || civ.natives.isEmpty()) return;
        double guard = guard(civ);
        for (int i = civ.natives.size() - 1; i >= 0; i--) {
            People n = civ.natives.get(i);
            Galaxy.StarSys st = n.sys >= 0 && n.sys < g.systems.size() ? g.systems.get(n.sys) : null;
            if (st == null || st.merged || st.remnant) {
                civ.natives.remove(i);
                if (n.met) civ.events.add("The " + n.name + " of " + n.body + " died with their star");
                continue;
            }
            int was = n.stage();
            Civ.Colony beside = civ.colony(n.sys, n.body);
            if (!civ.nativesRemote) grow(n, n.status, beside != null && beside.settled, dt);
            n.days += dt;
            n.giftIn = Math.max(0, n.giftIn - dt);
            n.aidIn = Math.max(0, n.aidIn - dt);
            if (!n.met) {
                if (!civ.visited.contains(n.sys) && !reach(civ, n)) continue;
                n.met = true;
                civ.hooks.nativeMet(n);
                civ.events.add("First contact: the " + n.name + " live on " + n.body + " in the " + st.name + " system, in their " + AGES[n.stage()]
                        + ". They can't travel in space yet. See Diplomacy");
            }
            if (n.stage() > was) newAge(civ, n);
            double goal = target(civ, n);
            n.mood += (goal - n.mood) * Math.min(1, 0.01 * dt);
            if (n.status == RULED) {
                double g1 = reach(civ, n) ? guard : 0;
                n.unrest = Math.max(0, Math.min(1, n.unrest + dt * (0.0015 * (1 + 0.15 * n.stage()) * (1 - g1) - 0.0008 * g1)));
                if (n.unrest >= 1) revolt(civ, n);
            } else if (n.status == ALLY && n.mood < 0) {
                change(civ, n, NEUTRAL);
                civ.events.add("The " + n.name + " end their alliance with you: they no longer trust you");
            } else if (n.status == TRADE && n.mood < -30) {
                change(civ, n, NEUTRAL);
                civ.events.add("The " + n.name + " stop trading with you");
            }
        }
    }

    /** their age and numbers after dt days; what they are to the player sets the pace */
    static void grow(People n, int status, boolean beside, double dt) {
        double pace = 0.0004 * (status == TRADE ? 1.5 : status == ALLY || status == JOINED ? 2.5 : status == RULED ? 0.5 : 1);
        n.age = Math.min(AGES.length - 0.001, n.age + pace * dt);
        double cap = roomNow(n) * (beside ? 0.8 : 1);
        n.pop = Math.max(0.05, n.pop + 0.004 * n.pop * (1 - n.pop / cap) * dt);
    }

    private static void newAge(Civ civ, People n) {
        civ.hooks.nativeChanged(n);
        if (n.status != LOST) civ.events.add("The " + n.name + " of " + n.body + " enter their " + AGES[n.stage()]);
    }

    static double target(Civ civ, People n) {
        if (n.status == RULED) return -70;
        double t = n.base + (civ.reputation - 50) / 5 + Doctrine.attitude(civ) - Arms.chill(civ);
        if (n.status == STUDY) t += 3;
        if (n.status == TRADE) t += 15;
        if (n.status == ALLY) t += 40;
        if (n.status == JOINED) t += 60;
        for (People o : civ.natives) if (o.status == RULED) t -= 6;
        return Math.max(-100, Math.min(100, t));
    }

    /** how well the fleet holds the peoples it rules, 0..0.95. The same ships watch over all of them */
    static double guard(Civ civ) {
        double need = 0;
        for (People n : civ.natives) if (n.status == RULED) need += 0.5 * strengthNeeded(n);
        return need <= 0 ? 0.95 : Math.min(0.95, War.yourStrength(civ) / need);
    }

    /** what they add each day: science from study, credits and goods from trade, taxes from those you rule */
    static void income(Civ civ, double[] prod) {
        for (People n : civ.natives) {
            if (n.status == NEUTRAL || n.status == LOST || !reach(civ, n)) continue;
            prod[Civ.SCI] += science(n);
            prod[Civ.CR] += credits(civ, n);
            prod[good(n)] += goods(n);
        }
    }

    static double science(People n) { return n.status == STUDY ? 0.04 * (1 + 0.5 * n.stage()) : n.status == RULED ? 0 : 0.02 * (1 + 0.5 * n.stage()); }

    static double credits(Civ civ, People n) {
        switch (n.status) {
            case TRADE: case ALLY:
                return 0.001 * Math.sqrt(Math.max(0, civ.totalPop()) * n.pop) * Doctrine.trade(civ) * (1 + n.mood / 200) * (n.status == ALLY ? 1.5 : 1);
            case RULED: return 0.0025 * n.pop * (1 - n.unrest);
            case JOINED: return 0.004 * n.pop;
            default: return 0;
        }
    }

    static double goods(People n) {
        switch (n.status) {
            case TRADE: return 0.002 * n.pop;
            case ALLY: return 0.003 * n.pop;
            case RULED: return 0.004 * n.pop * (1 - n.unrest);
            case JOINED: return 0.005 * n.pop;
            default: return 0;
        }
    }

    /** what they have to spare: volatiles from the seas, food from the land, structurals from the rock */
    static int good(People n) {
        double o = zoneFit(null, n.species, Civ.Z_OCEAN), l = zoneFit(null, n.species, Civ.Z_LAND), k = zoneFit(null, n.species, Civ.Z_ROCK);
        return o >= l && o >= k ? Civ.FUEL : l >= k ? Civ.FOOD : Civ.METAL;
    }

    // ---------------------------------------------------------------- the player's choices: null when done, or why not

    private static String talkBlock(Civ civ, People n) {
        if (!n.met) return "You haven't met them";
        if (n.status == LOST) return "Ruled by " + n.ruler;
        return reach(civ, n) ? null : "Needs a craft or a colony of yours in their system";
    }

    private static String moodNeed(People n, double need) {
        return n.mood >= need ? null : String.format(Locale.US, "Needs an attitude of %+.0f or better (now %+.0f)", need, n.mood);
    }

    static void change(Civ civ, People n, int status) {
        if (n.status == status) return;
        n.status = status;
        n.days = 0;
        n.unrest = status == RULED ? 0.35 : 0;
        if (status != LOST) n.ruler = "";
        civ.hooks.nativeChanged(n);
    }

    static String studyBlock(Civ civ, People n) {
        String b = talkBlock(civ, n);
        if (b != null) return b;
        return n.status == NEUTRAL ? null : "You are already in contact";
    }

    static String study(Civ civ, People n) {
        String b = studyBlock(civ, n);
        if (b == null) change(civ, n, STUDY);
        return b;
    }

    static String tradeBlock(Civ civ, People n) {
        String b = talkBlock(civ, n);
        if (b != null) return b;
        if (n.status >= TRADE) return "Already trading";
        if (Doctrine.isolated(civ)) return "Your doctrine of Isolation forbids it";
        return moodNeed(n, TRADE_MOOD);
    }

    static String trade(Civ civ, People n) {
        String b = tradeBlock(civ, n);
        if (b != null) return b;
        change(civ, n, TRADE);
        mood(n, 5);
        return null;
    }

    static String allyBlock(Civ civ, People n) {
        String b = talkBlock(civ, n);
        if (b != null) return b;
        if (n.status == ALLY) return "Already allied";
        if (n.yours()) return "They are part of your civilization";
        if (n.status != TRADE) return "Trade with them first";
        return moodNeed(n, ALLY_MOOD);
    }

    static String ally(Civ civ, People n) {
        String b = allyBlock(civ, n);
        if (b != null) return b;
        change(civ, n, ALLY);
        mood(n, 10);
        Diplomacy.rep(civ, 2);
        civ.events.add("The " + n.name + " of " + n.body + " are your allies. Your settlers are welcome beside them");
        return null;
    }

    static String giftBlock(Civ civ, People n) {
        String b = talkBlock(civ, n);
        if (b != null) return b;
        return civ.res[Civ.CR] < GIFT_CR ? "Needs " + Civ.fmt(GIFT_CR) + " credits" : null;
    }

    static String gift(Civ civ, People n) {
        String b = giftBlock(civ, n);
        if (b != null) return b;
        civ.res[Civ.CR] -= GIFT_CR;
        double worth = n.giftIn > 0 ? 0.35 : 1;
        mood(n, 10 * worth * (1 - Math.max(0, n.mood) / 120));
        if (n.status == RULED) n.unrest = Math.max(0, n.unrest - 0.2 * worth);
        n.giftIn = 30;
        return null;
    }

    static String aidBlock(Civ civ, People n) {
        String b = talkBlock(civ, n);
        if (b != null) return b;
        if (n.status != ALLY && n.status != JOINED) return "Only for allies";
        if (n.stage() == AGES.length - 1) return "They know what there is to learn before space travel";
        if (n.aidIn > 0) return "They are still learning: " + (int) Math.ceil(n.aidIn) + " more days";
        if (civ.res[Civ.CR] < AID_CR || civ.res[Civ.SCI] < AID_SCI) return "Needs " + Civ.fmt(AID_CR) + " credits and " + Civ.fmt(AID_SCI) + " science";
        return null;
    }

    /** shares knowledge: they come on faster */
    static String aid(Civ civ, People n) {
        String b = aidBlock(civ, n);
        if (b != null) return b;
        civ.res[Civ.CR] -= AID_CR;
        civ.res[Civ.SCI] -= AID_SCI;
        int was = n.stage();
        n.age = Math.min(AGES.length - 0.001, n.age + AID_AGE);
        n.aidIn = 60;
        mood(n, 6);
        if (n.stage() > was) {
            civ.hooks.nativeChanged(n);
            civ.events.add("With your help, the " + n.name + " enter their " + AGES[n.stage()]);
        }
        return null;
    }

    static String joinBlock(Civ civ, People n) {
        String b = talkBlock(civ, n);
        if (b != null) return b;
        if (n.yours()) return "They are part of your civilization";
        if (n.status != ALLY) return "Only allies would join you";
        if (n.stage() < JOIN_AGE) return "They have to reach their " + AGES[JOIN_AGE] + " first";
        if (n.days < JOIN_DAYS) return "Allies for " + (int) n.days + " of " + (int) JOIN_DAYS + " days";
        return moodNeed(n, JOIN_MOOD);
    }

    static String join(Civ civ, People n) {
        String b = joinBlock(civ, n);
        if (b != null) return b;
        change(civ, n, JOINED);
        Diplomacy.rep(civ, 4);
        civ.events.add("The " + n.name + " of " + n.body + " choose to join your civilization");
        return null;
    }

    /** the fleet it takes to rule them: more people with better weapons take more ships */
    static double strengthNeeded(People n) { return 1 + n.pop / 100 * (1 + n.stage()) / 4; }

    static String ruleBlock(Civ civ, People n) {
        String b = talkBlock(civ, n);
        if (b != null) return b;
        if (n.yours()) return "They are part of your civilization";
        double need = strengthNeeded(n), have = War.yourStrength(civ);
        if (civ.fleet < 1 || have < need) return String.format(Locale.US, "Needs a fleet with strength %.1f (yours: %.1f)", need, have);
        return null;
    }

    /** what ruling them does to your reputation: more for allies, who trusted you */
    static double ruleRep(People n) { return n.status == ALLY ? 22 : 10; }

    static String rule(Civ civ, People n) {
        String b = ruleBlock(civ, n);
        if (b != null) return b;
        boolean ally = n.status == ALLY;
        Diplomacy.rep(civ, -ruleRep(n));
        civ.infamy = Math.min(100, civ.infamy + (ally ? 6 : 3));
        change(civ, n, RULED);
        n.mood = Math.min(n.mood, -60);
        for (People o : civ.natives) if (o != n && o.met) mood(o, ally ? -20 : -12);
        for (Civ.Rival o : civ.rivals) if (o.met && !o.gone) Diplomacy.mood(o, ally ? -12 : -8);
        civ.events.add("You rule the " + n.name + " of " + n.body + " by force" + (ally ? ", though they were your allies" : "")
                + ". The galaxy thinks less of you, and without a fleet nearby they will rise up");
        return null;
    }

    static String freeBlock(Civ civ, People n) { return n.yours() ? null : "You don't rule them"; }

    static String free(Civ civ, People n) {
        String b = freeBlock(civ, n);
        if (b != null) return b;
        boolean force = n.status == RULED;
        change(civ, n, force ? NEUTRAL : ALLY);
        n.mood = force ? Math.max(n.mood, -25) : Math.max(n.mood, 50);
        Diplomacy.rep(civ, force ? 5 : 3);
        civ.events.add("The " + n.name + " of " + n.body + " are free again" + (force ? ". They won't forget, but the galaxy approves" : " and stay your allies"));
        return null;
    }

    /** ends study, trade or an alliance */
    static String leave(Civ civ, People n) {
        if (n.status == NEUTRAL || n.status == LOST || n.yours()) return "There is nothing to end";
        if (n.status == ALLY) {
            mood(n, -25);
            Diplomacy.rep(civ, -4);
        } else if (n.status == TRADE) mood(n, -8);
        change(civ, n, NEUTRAL);
        return null;
    }

    private static void revolt(Civ civ, People n) {
        change(civ, n, NEUTRAL);
        n.mood = -80;
        n.pop = Math.max(0.05, n.pop * 0.95);
        if (civ.fleet >= 1) civ.fleet -= 1;
        civ.events.add("REVOLT · the " + n.name + " of " + n.body + " have thrown off your rule" + (civ.fleet >= 0 ? " and cost you a warship" : ""));
    }

    static void mood(People n, double d) { n.mood = Math.max(-100, Math.min(100, n.mood + d)); }

    /** something struck their world. @return the millions who died */
    static double harm(Civ civ, int sys, String body, double share) {
        People n = at(civ, sys, body);
        if (n == null) return 0;
        double lost = n.pop * Math.max(0, Math.min(1, share));
        n.pop = Math.max(0.05, n.pop - lost);
        return lost;
    }

    /** the player harmed them, or began to: they remember */
    static void wronged(Civ civ, People n) {
        if (n == null) return;
        if (n.status == STUDY || n.status == TRADE || n.status == ALLY) change(civ, n, NEUTRAL);
        mood(n, -60);
        n.base = Math.max(-60, n.base - 30);
    }

    /** the peoples of a world that is no more */
    static void gone(Civ civ, int sys, String body) { civ.natives.removeIf(n -> n.sys == sys && n.body.equals(body)); }

    // ---------------------------------------------------------------- Versus: the same peoples, a standing for each civilization

    /**
     * Whether a player's state may follow from the one the host has. The peoples themselves are the host's.
     * @param days since that state
     * @return why not, or null
     */
    static String check(Civ now, Civ then, double days) {
        if (then.nativesOn != now.nativesOn || then.natives.size() > now.natives.size()) return "These native peoples aren't in this galaxy";
        for (People n : then.natives) {
            People o = byId(now, n.id);
            if (o == null || o.sys != n.sys || !o.body.equals(n.body) || !o.species.equals(n.species) || !o.name.equals(n.name))
                return "These native peoples aren't in this galaxy";
            if (!sane(n)) return "The " + o.name + " can't be like that";
            if (n.mood > o.mood + 45 + days) return "The " + o.name + " don't like you that much";
            if (n.status == o.status || n.status == LOST || o.status == LOST) continue; // who rules them is the host's to say: see merge
            if (n.status != NEUTRAL && !reach(then, n)) return "The " + o.name + " are out of your reach";
            if (n.status == RULED && Math.max(War.yourStrength(now), War.yourStrength(then)) < strengthNeeded(o) * 0.8)
                return "Your fleet can't rule the " + o.name;
            if (n.status == ALLY && !o.yours() && n.mood < ALLY_MOOD) return "The " + o.name + " don't trust you enough";
            if (n.status == JOINED && (o.status != ALLY || o.stage() < JOIN_AGE || o.days + days < JOIN_DAYS - 5)) return "The " + o.name + " won't join you yet";
        }
        return null;
    }

    /**
     * Takes what a player did to their peoples into the host's record of them, and that record into the player's state.
     * @param world  the host's record
     * @param rulers who rules which people, by id, this player left out
     */
    static void merge(List<People> world, java.util.Map<Integer, String> rulers, Civ now, Civ then) {
        for (People n : then.natives) {
            People o = byId(now, n.id), w = null;
            for (People x : world) if (x.id == n.id) w = x;
            if (o == null || w == null) continue;
            if (n.pop < o.pop * 0.97 && reach(then, n)) w.pop = Math.max(0.05, w.pop - (o.pop - n.pop)); // struck from space
            if (n.aidIn > o.aidIn + 1 && (n.status == ALLY || n.status == JOINED)) w.age = Math.min(AGES.length - 0.001, w.age + AID_AGE);
            facts(n, w, rulers.get(n.id));
        }
    }

    /** what is the same for everyone. @return whether something other than their numbers changed */
    private static boolean facts(People n, People w, String ruler) {
        int stage = n.stage(), status = n.status;
        n.pop = w.pop;
        n.age = w.age;
        if (ruler != null) {
            n.status = LOST;
            n.ruler = ruler;
            n.unrest = 0;
        } else if (n.status == LOST) {
            n.status = NEUTRAL;
            n.ruler = "";
        }
        if (n.status != status) n.days = 0;
        return n.stage() != stage || n.status != status;
    }

    /** how a people is when a new civilization begins */
    static void start(People n, People w, String ruler) { facts(n, w, ruler); }

    /** one line for each people: id, numbers, age, and who else rules them */
    static String facts(List<People> world, java.util.Map<Integer, String> rulers) {
        StringBuilder sb = new StringBuilder();
        for (People w : world) {
            String by = rulers.get(w.id);
            if (sb.length() > 0) sb.append('\n');
            sb.append(w.id).append('\t').append(String.format(Locale.US, "%.4f\t%.5f", w.pop, w.age)).append('\t').append(by == null ? "" : Net.clean(by));
        }
        return sb.toString();
    }

    /** a player hears how the peoples of the galaxy are */
    static void hear(Civ civ, String text) {
        civ.nativesRemote = true;
        for (String line : text.split("\n")) {
            String[] f = line.split("\t", -1);
            if (f.length < 4) continue;
            try {
                People n = byId(civ, Integer.parseInt(f[0])), w = new People();
                w.pop = Double.parseDouble(f[1]);
                w.age = Double.parseDouble(f[2]);
                if (n == null || !(w.pop >= 0 && w.pop < 1e9) || !(w.age >= 0 && w.age < AGES.length)) continue;
                int stage = n.stage(), status = n.status;
                if (!facts(n, w, f[3].isEmpty() ? null : f[3]) || !n.met) continue;
                if (n.status != status) {
                    civ.hooks.nativeChanged(n);
                    civ.events.add(n.status == LOST ? "The " + n.name + " of " + n.body + " are now ruled by " + n.ruler : "The " + n.name + " of " + n.body + " are free again");
                } else if (n.stage() > stage) newAge(civ, n);
            } catch (NumberFormatException damaged) {
            }
        }
    }

    private static boolean sane(People n) {
        return Double.isFinite(n.pop) && n.pop >= 0 && n.pop <= n.room * 1.5 + 1 && n.age >= 0 && n.age < AGES.length
                && n.mood >= -100 && n.mood <= 100 && n.unrest >= 0 && n.unrest <= 1 && n.status >= 0 && n.status < STATUS.length;
    }

    // ---------------------------------------------------------------- saves

    static void save(Civ civ, StringBuilder sb) {
        if (!civ.nativesOn) return;
        sb.append("natives\t").append(civ.nativesPlaced ? 1 : 0).append('\n');
        for (People n : civ.natives) sb.append(line(n)).append('\n');
    }

    static String line(People n) {
        return "native\t" + n.id + '\t' + Civ.esc(n.name) + '\t' + Civ.esc(n.species) + '\t' + Civ.esc(n.speciesName) + '\t' + n.sys + '\t' + Civ.esc(n.body)
                + '\t' + n.ptype + '\t' + (n.moon ? 1 : 0) + '\t' + n.mass + '\t' + n.pop + '\t' + n.room + '\t' + n.age + '\t' + n.mood + '\t' + n.base
                + '\t' + (n.met ? 1 : 0) + '\t' + n.status + '\t' + n.days + '\t' + n.unrest + '\t' + n.giftIn + '\t' + n.aidIn + '\t' + Civ.esc(n.ruler) + '\t' + Civ.esc(n.def);
    }

    static People read(String[] f) {
        People n = new People();
        n.id = Integer.parseInt(f[1]);
        n.name = f[2];
        n.species = f[3];
        n.speciesName = f[4];
        n.sys = Integer.parseInt(f[5]);
        n.body = f[6];
        n.ptype = Integer.parseInt(f[7]);
        n.moon = "1".equals(f[8]);
        n.mass = Double.parseDouble(f[9]);
        n.pop = Double.parseDouble(f[10]);
        n.room = Double.parseDouble(f[11]);
        n.age = Double.parseDouble(f[12]);
        n.mood = Double.parseDouble(f[13]);
        n.base = Double.parseDouble(f[14]);
        n.met = "1".equals(f[15]);
        n.status = Math.max(0, Math.min(STATUS.length - 1, Integer.parseInt(f[16])));
        n.days = Double.parseDouble(f[17]);
        n.unrest = Double.parseDouble(f[18]);
        n.giftIn = Double.parseDouble(f[19]);
        n.aidIn = Double.parseDouble(f[20]);
        n.ruler = f.length > 21 ? f[21] : "";
        n.def = f.length > 22 ? f[22] : "";
        return n;
    }
}
