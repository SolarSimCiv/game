package net.notaglitch.SolarSim;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import net.notaglitch.SolarSim.mods.GameContentRegistry;
import net.notaglitch.SolarSim.mods.ModManager;
import net.notaglitch.solarsim.api.ModId;
import net.notaglitch.solarsim.api.registry.GameModeDef;
import net.notaglitch.solarsim.api.sim.ModifierKey;

/** The game mode a galaxy was started with: a mod's scenario, ruleset or total conversion (data/gamemodes/). */
final class GameModes {
    private GameModes() {}

    static GameContentRegistry registry() {
        ModManager mm = ModManager.get();
        return mm == null ? null : mm.registries();
    }

    /** the mode in force, or null: the usual game, or one whose mod is off */
    static GameModeDef of(Civ c) {
        if (c == null || c.modState.gameMode.isEmpty()) return null;
        GameContentRegistry reg = registry();
        return reg == null ? null : reg.gameModes().get(ModId.of(c.modState.gameMode)).orElse(null);
    }

    /** whether this counts in this galaxy: what belongs to a mode only does in that mode */
    static boolean here(Civ c, ModId id) {
        GameContentRegistry reg = registry();
        if (reg == null || Ages.locked(c, id.namespace())) return false;
        boolean other = false;
        for (GameModeDef m : reg.gameModes().all()) if (!m.rules().only().isEmpty() && m.rules().only().contains(id)) {
            if (m.id().toString().equals(c.modState.gameMode)) return true;
            other = true;
        }
        return !other;
    }

    static boolean off(Civ c, String what) {
        GameModeDef d = of(c);
        return d != null && d.rules().off().contains(what);
    }

    static boolean locked(Civ c, int tech) {
        GameModeDef d = of(c);
        return d != null && (tech == Civ.T_GATE && d.rules().off().contains("ascension")
                || !d.rules().lockedTechs().isEmpty() && d.rules().lockedTechs().contains(ModId.of(ModWatch.techId(tech))));
    }

    static boolean locked(Civ c, ModId tech) {
        GameModeDef d = of(c);
        return d != null && d.rules().lockedTechs().contains(tech);
    }

    /** whether a star may act up: the mode has a say, then mods */
    static boolean hazard(Civ c, int sys, String type) { return !off(c, "hazards") && c.hooks.hazard(sys, type); }

    // ---------------------------------------------------------------- the start

    /** how a new galaxy is made: what the mode leaves open stays as the player set it */
    static void setup(SimView v, GameModeDef d) {
        GameModeDef.Setup s = d.setup();
        if (s.stars() != null) v.cStars = Math.min(SimView.MAX_STARS, s.stars());
        if (s.habitable() != null) v.cHab = s.habitable();
        if (s.shape() != null) v.cType = Math.min(Galaxy.TYPE_NAMES.length - 1, s.shape());
        if (s.lanes() != null) v.cLanes = Math.min(Galaxy.LANE_NAMES.length - 1, s.lanes());
        if (s.hazards() != null) {
            int best = 0;
            for (int i = 0; i < Galaxy.HAZ_STEPS.length; i++)
                if (Math.abs(Galaxy.HAZ_STEPS[i] - s.hazards()) < Math.abs(Galaxy.HAZ_STEPS[best] - s.hazards())) best = i;
            v.cHaz = best;
        }
        if (s.seed() != null) v.cSeed = s.seed();
        if (s.rivals() != null) v.cRivals = s.rivals();
        if (s.reveal() != null) v.cReveal = s.reveal();
        if (s.worldgen() != null) v.cWorldGen = s.worldgen().toString();
        if (s.speciesId() != null) {
            v.cCustomSpecies = "";
            v.cSpecies = Civ.SP_TERRESTRIAL;
            boolean own = false;
            for (int i = 0; i < Civ.NSPECIES; i++) if (ModWatch.speciesId(i).equals(s.speciesId().toString())) {
                v.cSpecies = i;
                own = true;
            }
            if (!own) v.cCustomSpecies = s.speciesId().toString();
        }
        v.cDirty = true;
    }

    /** a galaxy just created takes on its mode */
    static void begin(Civ c, Galaxy g, GameModeDef d) { begin(c, g, d, java.util.Set.of()); }

    /** @param taken systems where other players are, in Versus: nobody starts with a world there */
    static void begin(Civ c, Galaxy g, GameModeDef d, java.util.Set<Integer> taken) {
        GameContentRegistry reg = registry();
        if (reg == null || g == null) return;
        c.galaxyRef = g;
        c.modState.gameMode = d.id().toString();
        c.modState.modeResult = "";
        String mod = d.id().namespace();
        if (d.rules().overrides()) for (var p : reg.overrideProposals()) if (p.owner().equals(mod) && !reg.isApproved(c.modState, p)) {
            if (!reg.approveOverride(c.modState, p)) reg.approveServerOverride(p);
        }
        c.modState.vanilla = c.res;
        for (var e : d.start().resources().entrySet()) if (reg.resources().contains(e.getKey())) c.modState.setResource(e.getKey(), e.getValue());
        for (ModId t : d.start().techs()) {
            boolean own = false;
            for (int i = 0; i < c.tech.length; i++) if (ModWatch.techId(i).equals(t.toString())) {
                c.tech[i] = true;
                own = true;
            }
            if (!own && reg.techs().contains(t)) c.modState.unlockedTechs.add(t.toString());
        }
        for (var e : d.rules().modifiers().entrySet()) c.modState.addModifier(d.id(), ModifierKey.valueOf(e.getKey()), e.getValue());
        c.fleet = d.start().warships();
        c.refreshMods();
        Homeland.begin(c, d, g.seed);
        for (GameModeDef.World w : d.start().worlds()) world(c, g, w, taken);
    }

    /** the nearest free world the species can live on, at least so far from home */
    private static void world(Civ c, Galaxy g, GameModeDef.World w, java.util.Set<Integer> taken) {
        int[] far = Rivals.bfs(g, List.of(c.homeSys), g.systems.size());
        Galaxy.StarSys at = null;
        Galaxy.Planet best = null;
        for (Galaxy.StarSys s : g.systems) {
            int j = far[s.index];
            if (taken.contains(s.index) || j < w.jumps() || at != null && j >= far[at.index]) continue;
            Galaxy.Planet p = null;
            for (Galaxy.Planet q : s.planets) if (free(c, s, q) && (p == null || c.speciesTypeFit(q.type) > c.speciesTypeFit(p.type))) p = q;
            if (p == null) continue;
            at = s;
            best = p;
        }
        if (at == null) return;
        Civ.Colony k = settle(c, at, best, w.population() > 0 ? w.population() : c.settlers());
        k.mine = Math.min(w.mine(), c.maxMine(k));
        k.farm = Math.max(k.farm, Math.min(w.farm(), c.maxFarm(k)));
        k.port = w.spaceport();
    }

    /** whether people could be put on this world now */
    static boolean free(Civ c, Galaxy.StarSys s, Galaxy.Planet p) {
        Civ.Colony had = c.colony(s.index, p.name);
        return !s.merged && s.hz < 0 && (had == null || !had.settled) && c.canSettle(p.type) && c.rivalAt(s.index, p.name) == null && Natives.at(c, s.index, p.name) == null && c.settleBlock(s.index, p.name) == null;
    }

    /** a colony out of nothing */
    static Civ.Colony settle(Civ c, Galaxy.StarSys s, Galaxy.Planet p, double pop) {
        Civ.Colony k = c.colony(s.index, p.name);
        if (k == null) {
            k = new Civ.Colony();
            k.sys = s.index;
            k.sysName = s.name;
            k.body = p.name;
            k.ptype = p.type;
            k.mass = p.m;
            c.colonies.add(k);
        }
        k.settled = true;
        k.pop = Math.max(1, pop);
        k.cap = Math.max(k.cap, k.pop); // until it is worked out at the next tick
        if (c.living(k) && k.farm == 0) k.farm = 1;
        c.surveyed.add(Civ.key(s.index, p.name));
        c.visited.add(s.index);
        c.seen.add(s.index);
        return k;
    }

    // ---------------------------------------------------------------- the end

    /** whether the game is won: by the mode's own conditions, or by the Gate */
    static boolean victory(Civ c) {
        GameModeDef d = of(c);
        if (d != null && c.modState.modeResult.equals("lost")) return false;
        if (d == null || d.victory().isEmpty()) return c.goals[9];
        for (GameModeDef.Condition x : d.victory()) if (!met(c, x)) return false;
        return true;
    }

    static boolean met(Civ c, GameModeDef.Condition x) {
        switch (x.type()) {
            case "day": return Homeland.clock(c) >= x.amount();
            case "population": return c.totalPop() >= x.amount();
            case "systems": return c.settledSystems() >= x.amount();
            case "worlds": {
                int n = 0;
                for (Civ.Colony k : c.colonies) if (k.settled) n++;
                return n >= x.amount();
            }
            case "warships": return c.fleet >= x.amount();
            case "resource": {
                int own = ModEffects.vanillaResource(x.target().toString());
                return (own >= 0 ? c.res[own] : c.modState.getResource(x.target())) >= x.amount();
            }
            case "tech": return ModGameplay.unlocked(c, x.target());
            case "ascension": return c.goals[9];
            case "rivals_gone": {
                for (Civ.Rival r : c.rivals) if (!r.gone) return false;
                return !c.rivals.isEmpty();
            }
            case "home_lost": {
                Civ.Colony h = c.homeColony();
                return h == null || !h.settled;
            }
            case "bankrupt": return c.res[Civ.CR] < 0;
            case "met": {
                int n = 0;
                for (Civ.Rival r : c.rivals) if (r.met) n++;
                return n >= x.amount();
            }
            case "explored": return c.visited.size() >= x.amount();
            case "at_war": return War.atWar(c) != null;
            case "at_peace": return War.atWar(c) == null;
            case "quest": {
                var q = c.modState.quests.get(x.target().toString());
                return q != null && q.stage.equals(net.notaglitch.solarsim.api.registry.QuestDef.DONE);
            }
            case "people": return Homeland.on(c) && c.modState.home.people >= x.amount();
            case "regions": return Homeland.on(c) && Homeland.regions(c.modState.home, 0) >= x.amount();
            case "stability": return Homeland.on(c) && c.modState.home.stability >= x.amount();
            case "health": return Homeland.on(c) && c.modState.home.health >= x.amount();
            case "age": return Ages.now(c) != null && Ages.now(c).id().equals(x.target());
            case "choice": return c.modState.home != null && (c.modState.home.choices.containsValue(x.target().toString())
                    || choice(x.target()) == null && c.modState.home.choices.containsKey(x.target().path()));
            case "tribe_met": case "tribe_unmet": case "tribe_behind": return Homeland.on(c) && Homeland.met(c.modState.home, x.type(), x.amount());
            case "generation": case "heirs": case "partner": case "no_partner": case "partner_tribe": case "partner_country": return Lineage.met(c, x.type(), x.amount());
            case "country_war": {
                if (Homeland.on(c)) for (var k : c.modState.home.countries) if (k.war && !k.gone) return true;
                return false;
            }
            case "building": {
                int n = 0;
                String id = x.target().toString();
                boolean any = PlanetMap.def(id) == null; // then it means one of a group
                for (var here : c.modState.placed.values()) for (var p : here) if (p.type.equals(id) || any && inGroup(p.type, x.target().path())) n++;
                for (var here : c.modState.buildings.values()) if (here.containsKey(id)) n++;
                return n >= Math.max(1, x.amount());
            }
            default: return false;
        }
    }

    private static boolean inGroup(String type, String group) {
        var d = PlanetMap.def(type);
        return d != null && d.map() != null && group.equals(d.map().group());
    }
    private static net.notaglitch.solarsim.api.registry.ChoiceDef choice(ModId id) {
        GameContentRegistry reg = registry();
        return reg == null ? null : reg.choices().get(id).orElse(null);
    }

    private static String a(String thing) { return ("aeiou".indexOf(thing.charAt(0)) >= 0 ? "an " : "a ") + thing; }

    /** what the player is after, in a line */
    static String text(GameModeDef.Condition x) {
        String n = Civ.fmt(x.amount());
        switch (x.type()) {
            case "day": return "reach day " + n;
            case "population": return Civ.fmtPop(x.amount()) + " people";
            case "systems": return n + " settled systems";
            case "worlds": return n + " settled worlds";
            case "warships": return n + " warships";
            case "resource": return n + " " + x.target().path().replace('_', ' ');
            case "tech": return "research " + ModGameplay.techName(x.target());
            case "ascension": return "build the Ascension Gate";
            case "rivals_gone": return "outlast every other civilization";
            case "home_lost": return "losing your homeworld";
            case "bankrupt": return "running out of credits";
            case "met": return "meet " + n + (x.amount() == 1 ? " civilization" : " civilizations");
            case "explored": return "explore " + n + " systems";
            case "at_war": return "being at war";
            case "at_peace": return "being at peace";
            case "quest": {
                var q = Quests.def(x.target().toString());
                return "finish " + (q == null ? x.target().path().replace('_', ' ') : q.title());
            }
            case "people": return count(x.amount()) + " people";
            case "regions": return "hold " + count(x.amount()) + " regions";
            case "stability": return count(x.amount()) + " stability";
            case "health": return count(x.amount()) + " health";
            case "age": return "reach the " + Ages.name(x.target());
            case "country_war": return "being at war with another country";
            case "tribe_met": return x.amount() > 1 ? "meet " + n + " other tribes" : "meet another tribe";
            case "tribe_unmet": return "a tribe you haven't met";
            case "tribe_behind": return "a tribe that could learn from you";
            case "generation": return x.amount() <= 1 ? "a family that leads" : count(x.amount() - 1) + (x.amount() == 2 ? " heir has led your people" : " heirs have led your people");
            case "heirs": return x.amount() > 1 ? count(x.amount()) + " children in the family that leads" : "a child in the family that leads";
            case "partner": return "a partner for the one who leads";
            case "no_partner": return "nobody beside the one who leads";
            case "partner_tribe": return "a partner from another tribe";
            case "partner_country": return "a partner from another country";
            case "building": {
                var d = PlanetMap.def(x.target().toString());
                String b = d == null ? a(x.target().path().replace('_', ' ')) : Ages.word(d);
                return "build " + (x.amount() > 1 ? count(x.amount()) + " × " + b : b);
            }
            case "choice": {
                var d = choice(x.target());
                return "choose " + (d == null ? a(x.target().path().replace('_', ' ')) : Ages.word(d.id(), d.name()));
            }
            default: return x.type();
        }
    }

    private static String list(List<GameModeDef.Condition> all, String join) {
        StringBuilder b = new StringBuilder();
        for (GameModeDef.Condition x : all) b.append(b.length() == 0 ? "" : join).append(text(x));
        return b.toString();
    }

    static String goal(GameModeDef d) {
        String win = d.victory().isEmpty() ? "" : "To win: " + list(d.victory(), ", ") + ".";
        return d.defeat().isEmpty() ? win : (win + " You lose by " + list(d.defeat(), " or ").replace("reach day", "reaching day") + ".").trim();
    }

    private static String count(double x) { return x == Math.rint(x) && x < 1e4 ? Long.toString((long) x) : Civ.fmt(x); }

    /** after a tick, where the game is decided: how the mode ended, once */
    static void tick(Civ c) {
        if (!c.modState.modeResult.isEmpty()) return;
        GameModeDef d = of(c);
        if (d == null) return;
        if (c.won) {
            c.modState.modeResult = "won";
            return;
        }
        if (c.day <= 0) return;
        for (GameModeDef.Condition x : d.defeat()) if (met(c, x)) {
            c.modState.modeResult = "lost";
            c.events.add(d.name() + " is lost: " + text(x) + ". You can play on, but it no longer counts");
            return;
        }
    }

    /** a mod's modes, read straight from its archives: before the server has started its mods */
    static GameModeDef find(java.io.File[] archives, String id) {
        GameContentRegistry reg = archive(archives, id);
        return reg == null ? null : reg.gameModes().get(ModId.of(id)).orElse(null);
    }

    /** the modes in which these mods begin before space travel, in the order of their ids. One file that can't be read doesn't stop the rest */
    static List<GameModeDef> withAges(java.io.File[] archives, java.util.Set<String> blocked) {
        java.util.TreeMap<String, GameModeDef> out = new java.util.TreeMap<>();
        if (archives != null) for (java.io.File f : archives) {
            if (!f.getName().toLowerCase(Locale.ROOT).endsWith(".ssmod")) continue;
            try (java.util.zip.ZipFile zip = new java.util.zip.ZipFile(f)) {
                var manifest = zip.getEntry("mod.json");
                if (manifest == null) continue;
                String mod;
                try (var in = zip.getInputStream(manifest)) {
                    mod = new org.json.JSONObject(new String(in.readAllBytes(), java.nio.charset.StandardCharsets.UTF_8)).optString("id");
                }
                if (mod.isEmpty() || blocked.contains(mod)) continue;
                GameContentRegistry reg = new GameContentRegistry();
                reg.loadDataFromArchive(mod, java.nio.file.Files.readAllBytes(f.toPath()));
                for (GameModeDef d : reg.gameModes().all()) if (d.home() != null && d.id().namespace().equals(mod)) out.put(d.id().toString(), d);
            } catch (Exception notThisOne) {}
        }
        return new ArrayList<>(out.values());
    }

    /** the content of the mod this id belongs to, or null */
    static GameContentRegistry archive(java.io.File[] archives, String id) {
        if (archives == null || !ModId.isValid(id)) return null;
        String mod = ModId.of(id).namespace();
        for (java.io.File f : archives) {
            if (!f.getName().toLowerCase(Locale.ROOT).endsWith(".ssmod")) continue;
            try {
                byte[] all = java.nio.file.Files.readAllBytes(f.toPath());
                GameContentRegistry reg = new GameContentRegistry();
                reg.loadDataFromArchive(mod, all);
                if (reg.gameModes().contains(ModId.of(id)) || reg.worldGen().contains(ModId.of(id))) return reg;
            } catch (java.io.IOException | RuntimeException notThisOne) {}
        }
        return null;
    }
}
