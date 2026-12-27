package net.notaglitch.SolarSim;

import java.util.List;
import java.util.Map;
import net.notaglitch.SolarSim.mods.GameContentRegistry;
import net.notaglitch.SolarSim.mods.ModCivState;
import net.notaglitch.SolarSim.mods.ModManager;
import net.notaglitch.solarsim.api.ModId;
import net.notaglitch.solarsim.api.registry.QuestDef;
import net.notaglitch.solarsim.api.registry.RuleDef;
import net.notaglitch.solarsim.api.registry.TechDef;
import net.notaglitch.solarsim.api.sim.ModifierKey;

/**
 * Versus: whether what a player's game says mods have added to their civilization is possible with the mods of the host.
 * The player's game runs its own economy, so this doesn't work out every sum again; it refuses what can't have happened.
 * A mod with code may hand out anything by itself, so while one runs, how something was come by isn't asked.
 */
final class ModCheck {
    private ModCheck() {}

    /** why {@code then} can't have come from {@code now}, or null */
    static String why(Galaxy g, Civ now, Civ then) {
        ModManager mm = ModManager.get();
        if (mm == null) return null;
        GameContentRegistry reg = mm.registries();
        boolean code = mm.runsCode();
        ModCivState a = now.modState, b = then.modState;
        b.vanilla = then.res;
        for (var e : b.customResources.entrySet()) {
            double n = e.getValue();
            if (!Double.isFinite(n) || n < 0 || n > 1e16) return "That much " + word(e.getKey()) + " isn't possible";
            if (!a.customResources.containsKey(e.getKey()) && !in(e.getKey(), reg.resources()::contains)) return unknown(e.getKey());
        }
        for (String id : b.unlockedTechs) {
            if (a.unlockedTechs.contains(id)) continue;
            TechDef t = ModId.isValid(id) ? reg.techs().get(ModId.of(id)).orElse(null) : null;
            if (t == null) return unknown(id);
            if (code || given(reg, t.id())) continue;
            if (GameModes.locked(then, t.id()) || Ages.opens(then, t.id().namespace()) != null || then.age() < t.era()) return t.name() + " can't be researched yet";
            for (ModId r : t.prerequisites()) if (!ModGameplay.unlocked(then, r)) return t.name() + " requires " + ModGameplay.techName(r);
        }
        String no = buildings(reg, code, now, then);
        if (no == null) no = craft(reg, code, g, a, then);
        if (no == null) no = modifiers(mm, reg, code, a, b);
        if (no == null) no = stories(reg, code, a, b);
        if (no != null) return no;
        if (!a.modeResult.isEmpty() && !b.modeResult.equals(a.modeResult)) return "This game has been decided already";
        if (b.modeResult.equals("won") && !then.won) return "This game isn't won yet";
        if (then.won && !now.won && !code && !GameModes.victory(then)) return "This game isn't won yet";
        return kept(mm, g, a, b);
    }

    /** what a player sent, against what could be read of it: a changed game keeps for itself what the host only leaves out */
    static String unread(String sent, ModCivState read) {
        var a = net.notaglitch.solarsim.api.json.ModJson.parseObject(sent);
        var b = net.notaglitch.solarsim.api.json.ModJson.parseObject(read.toJson());
        for (String k : new String[]{"resources", "techs", "buildings", "placed", "modifiers", "craft"})
            if (!java.util.Objects.equals(a.get(k), b.get(k))) return "The host can't make sense of this civilization's " + k;
        return null;
    }

    private static boolean in(String id, java.util.function.Predicate<ModId> known) { return ModId.isValid(id) && known.test(ModId.of(id)); }
    private static String word(String id) { return id.substring(id.indexOf(':') + 1).replace('_', ' '); }
    private static String unknown(String id) { return "The host has no \"" + Net.clean(id.length() > 60 ? id.substring(0, 60) : id) + "\""; }

    /** whether something other than research hands this technology out */
    private static boolean given(GameContentRegistry reg, ModId tech) {
        for (RuleDef r : reg.rules().all()) for (var x : r.actions()) if (x.type().equals("unlock_tech") && tech.equals(x.targetId())) return true;
        for (var e : reg.events().all()) for (var c : e.choices()) {
            if (tech.equals(c.unlockTech())) return true;
            for (var x : c.effects()) if (x.type().equals("tech") && tech.equals(x.target())) return true;
        }
        for (QuestDef q : reg.quests().all()) for (var s : q.stages()) {
            for (var all : List.of(s.begin(), s.effects(), s.late())) for (var x : all) if (x.type().equals("tech") && tech.equals(x.target())) return true;
            for (var c : s.choices()) for (var x : c.effects()) if (x.type().equals("tech") && tech.equals(x.target())) return true;
        }
        return false;
    }

    private static String buildings(GameContentRegistry reg, boolean code, Civ now, Civ then) {
        ModCivState a = now.modState, b = then.modState;
        for (var world : b.buildings.entrySet()) for (var e : world.getValue().entrySet()) {
            int had = a.buildings.getOrDefault(world.getKey(), Map.of()).getOrDefault(e.getKey(), 0);
            if (e.getValue() <= had) continue;
            var d = ModId.isValid(e.getKey()) ? reg.buildings().get(ModId.of(e.getKey())).orElse(null) : null;
            if (d == null || d.map() != null) return unknown(e.getKey());
            if (e.getValue() > d.maxLevel()) return d.name() + " can't be improved any further";
            if (!settled(then, world.getKey()) && !settled(now, world.getKey())) return d.name() + " needs a settled world";
            if (!code && d.requiredTech() != null && !ModGameplay.unlocked(then, d.requiredTech())) return d.name() + " requires " + ModGameplay.techName(d.requiredTech());
        }
        for (var world : b.placed.entrySet()) {
            List<ModCivState.Placed> had = a.placed.getOrDefault(world.getKey(), List.of());
            for (var p : world.getValue()) {
                ModCivState.Placed was = same(had, p);
                if (was != null && p.level <= was.level) continue;
                var d = ModId.isValid(p.type) ? reg.buildings().get(ModId.of(p.type)).orElse(null) : null;
                if (d == null || d.map() == null) return unknown(p.type);
                if (p.level > d.maxLevel()) return d.name() + " can't be improved any further";
                if (was != null) continue;
                if (!settled(then, world.getKey()) && !settled(now, world.getKey())) return d.name() + " needs a settled world";
                if (d.map().limit() > 0 && ModBuildings.count(then, d) > Math.max(d.map().limit(), ModBuildings.count(now, d))) return "Only " + d.map().limit() + " of " + d.name() + " can be built";
                if (!code && d.requiredTech() != null && !ModGameplay.unlocked(then, d.requiredTech())) return d.name() + " requires " + ModGameplay.techName(d.requiredTech());
            }
        }
        return null;
    }

    private static ModCivState.Placed same(List<ModCivState.Placed> all, ModCivState.Placed p) {
        for (var o : all) if (o.type.equals(p.type) && o.lon == p.lon && o.lat == p.lat) return o;
        return null;
    }

    private static boolean settled(Civ c, String place) {
        for (Civ.Colony k : c.colonies) if (k.settled && ModBuildings.place(k).equals(place)) return true;
        return false;
    }

    private static String craft(GameContentRegistry reg, boolean code, Galaxy g, ModCivState a, Civ then) {
        for (var k : then.modState.craft) {
            ModCivState.Craft was = null;
            for (var o : a.craft) if (o.instance.equals(k.instance)) was = o;
            var d = ModCraft.definition(k);
            if (was != null && !was.type.equals(k.type) || was == null && d == null) return unknown(k.type);
            if (k.system >= g.systems.size() || k.destination >= g.systems.size()) return "There is no such system";
            if (d == null) continue;
            if (k.hull > Math.max(d.hull(), was == null ? 0 : was.hull) + 1e-6) return d.name() + " can't be that strong";
            if (was != null || code) continue;
            if (d.requiredTech() != null && !ModGameplay.unlocked(then, d.requiredTech())) return d.name() + " requires " + ModGameplay.techName(d.requiredTech());
            for (TechDef t : reg.techs().all()) if (t.unlocksCraft().contains(d.id()) && !ModGameplay.unlocked(then, t.id())) return d.name() + " requires " + t.name();
        }
        return null;
    }

    private static String modifiers(ModManager mm, GameContentRegistry reg, boolean code, ModCivState a, ModCivState b) {
        for (var s : b.modifiers.entrySet()) for (var e : s.getValue().entrySet()) {
            double n = e.getValue();
            Double had = a.modifiers.getOrDefault(s.getKey(), Map.of()).get(e.getKey());
            if (had != null && had == n) continue;
            if (!Double.isFinite(n) || n <= 0 || n > 1e6 || !ModId.isValid(s.getKey())) return "A bonus that isn't possible";
            try {
                ModifierKey.valueOf(e.getKey());
            } catch (IllegalArgumentException none) {
                return unknown(e.getKey());
            }
            ModId from = ModId.of(s.getKey());
            if (code && mm.isActive(from.namespace())) continue;
            RuleDef r = reg.rules().get(from).orElse(null);
            boolean fits = false;
            if (r != null) for (var x : r.actions())
                fits |= x.type().equals("add_modifier") && x.modifierKey() != null && x.modifierKey().trim().equalsIgnoreCase(e.getKey()) && x.amount() == n;
            fits |= reg.quests().contains(from) || reg.events().contains(from); // these multiply what is there, and may come again
            if (!fits) return "A bonus the host's mods don't give";
        }
        if (!code) for (var s : a.modifiers.entrySet()) for (String key : s.getValue().keySet())
            if (!b.modifiers.getOrDefault(s.getKey(), Map.of()).containsKey(key)) return "What mods changed can't be taken back";
        return null;
    }

    private static String stories(GameContentRegistry reg, boolean code, ModCivState a, ModCivState b) {
        for (var e : b.quests.entrySet()) {
            var was = a.quests.get(e.getKey());
            String stage = e.getValue().stage;
            if (was != null && was.stage.equals(stage)) continue;
            QuestDef d = Quests.def(e.getKey());
            if (d == null || d.stage(stage) == null && !stage.equals(QuestDef.DONE) && !stage.equals(QuestDef.FAILED)) return unknown(e.getKey());
        }
        if (!b.pendingEventId.isEmpty() && !b.pendingEventId.equals(a.pendingEventId) && !in(b.pendingEventId, reg.events()::contains)) return unknown(b.pendingEventId);
        for (String id : b.resolvedEvents) if (!a.resolvedEvents.contains(id) && !in(id, reg.events()::contains)) return unknown(id);
        if (!code && !b.resolvedEvents.containsAll(a.resolvedEvents)) return "What has been decided can't be taken back";
        return null;
    }

    /** what mods keep: only for mods that are here, and within the limits they have themselves */
    private static String kept(ModManager mm, Galaxy g, ModCivState a, ModCivState b) {
        b.metadata.keySet().removeIf(k -> !a.metadata.containsKey(k) && !mm.isActive(k.substring(0, k.indexOf('|'))));
        b.plans.keySet().removeIf(k -> !a.plans.containsKey(k) && !mm.isActive(k.substring(0, k.indexOf('|'))));
        b.streams.keySet().removeIf(k -> !a.streams.containsKey(k) && !mm.isActive(k.substring(0, k.indexOf('|'))));
        b.schemas.keySet().removeIf(k -> !a.schemas.containsKey(k) && !mm.isActive(k));
        b.systemNames.keySet().removeIf(k -> k >= g.systems.size());
        java.util.HashMap<String, Integer> many = new java.util.HashMap<>();
        for (var e : b.metadata.entrySet()) {
            String mod = e.getKey().substring(0, e.getKey().indexOf('|'));
            int n = many.getOrDefault(mod, 0) + 1;
            many.put(mod, n);
            if (n > 256 || e.getValue().length() > 65536 || e.getKey().length() > 200) return "A mod can't keep that much";
        }
        return null;
    }

    // ----------------------------------------------------------------

    /** the host's mods are asked about what a player began with things mods added, as Coop.askMods does for the game's own */
    static String ask(SimHooks mods, Civ now, Civ then) {
        if (mods == SimHooks.NONE) return null;
        ModCivState a = now.modState, b = then.modState;
        String no;
        for (String id : new java.util.TreeSet<>(b.unlockedTechs)) if (!a.unlockedTechs.contains(id) && (no = mods.research(id)) != null) return no;
        for (Civ.Colony k : then.colonies) {
            String place = ModBuildings.place(k);
            for (var e : b.buildings.getOrDefault(place, Map.of()).entrySet())
                if (e.getValue() > a.buildings.getOrDefault(place, Map.of()).getOrDefault(e.getKey(), 0) && (no = mods.build(k, e.getKey(), e.getValue())) != null) return no;
            for (var p : b.placed.getOrDefault(place, List.of()))
                if (same(a.placed.getOrDefault(place, List.of()), p) == null && (no = mods.build(k, p.type, p.level)) != null) return no;
        }
        for (var k : b.craft) {
            if (!k.launched) continue;
            boolean flew = false;
            for (var o : a.craft) flew |= o.launched && o.instance.equals(k.instance);
            if (!flew && (no = mods.launch(k.type, k.system, null)) != null) return no;
        }
        return null;
    }
}
