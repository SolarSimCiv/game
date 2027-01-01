package net.notaglitch.SolarSim;

import java.util.ArrayList;
import java.util.List;
import net.notaglitch.SolarSim.mods.GameContentRegistry;
import net.notaglitch.solarsim.api.ModId;
import net.notaglitch.solarsim.api.registry.AgeDef;
import net.notaglitch.solarsim.api.registry.GameModeDef;
import net.notaglitch.solarsim.api.registry.TechDef;

/** What is open yet in a galaxy that began before space travel. In any other galaxy nothing here changes anything. */
final class Ages {
    private Ages() {}

    /** the galaxy began before space travel, whether or not that is behind it */
    static boolean aged(Civ c) { return c != null && c.modState.home != null; }

    static GameModeDef.Home rules(Civ c) {
        GameModeDef d = aged(c) ? GameModes.of(c) : null;
        return d == null ? null : d.home();
    }

    /** the ages before space travel, in order; empty when their mod is off */
    static List<AgeDef> all(Civ c) {
        GameModeDef.Home h = rules(c);
        GameContentRegistry reg = GameModes.registry();
        if (h == null || reg == null) return List.of();
        ArrayList<AgeDef> out = new ArrayList<>();
        for (ModId id : h.ages()) reg.ages().get(id).ifPresent(out::add);
        return out;
    }

    /** the age it is now, or null: in space, or its mod is off */
    static AgeDef now(Civ c) {
        if (!Homeland.on(c)) return null;
        List<AgeDef> all = all(c);
        return c.modState.home.age < all.size() ? all.get(c.modState.home.age) : null;
    }

    // ---------------------------------------------------------------- what things are called

    /** the names these people have for things, where they aren't the usual ones */
    private static java.util.Map<String, String> words = java.util.Map.of();

    /** from now on, names are those of this civilization */
    static void speak(Civ c) {
        GameModeDef.Home h = rules(c);
        java.util.Map<String, String> own = h == null ? null : own(c, h.words());
        words = own == null ? java.util.Map.of() : own;
    }

    /** what belongs to these people of something told by species, or by ocean, land and rock; or null */
    static <T> T own(Civ c, java.util.Map<String, T> all) {
        if (all.isEmpty()) return null;
        T mine = all.get(ModWatch.speciesId(c));
        if (mine != null) return mine;
        double sea = c.speciesZoneFit(Civ.Z_OCEAN), land = c.speciesZoneFit(Civ.Z_LAND), rock = c.speciesZoneFit(Civ.Z_ROCK);
        return all.get(sea > land && sea > rock ? "ocean" : rock > land ? "rock" : "land");
    }

    static String word(ModId id, String usual) { return words.getOrDefault(id.toString(), usual); }
    static String word(GameContentRegistry.BuildingDef d) { return word(d.id(), d.name()); }
    static String stage(int level) {
        int i = Math.max(1, Math.min(Homeland.STAGES.length, level));
        return words.getOrDefault("stage" + i, Homeland.STAGES[i - 1]);
    }

    private static int index(Civ c, ModId age) {
        List<AgeDef> all = all(c);
        for (int i = 0; i < all.size(); i++) if (all.get(i).id().equals(age)) return i;
        return -1;
    }

    static String name(ModId age) {
        GameContentRegistry reg = GameModes.registry();
        AgeDef d = reg == null ? null : reg.ages().get(age).orElse(null);
        return d == null ? age.path().replace('_', ' ') : d.name();
    }

    /** why something of these ages can't be had now, or null */
    static String block(Civ c, ModId from, ModId last) {
        if (from == null && last == null) return null;
        if (!Homeland.on(c)) return "Belongs to the time before space travel";
        int now = c.modState.home.age;
        if (from != null && index(c, from) < 0) return "Not in this game mode";
        if (from != null && index(c, from) > now) return "Opens in the " + name(from);
        if (last != null && index(c, last) >= 0 && index(c, last) < now) return "Its time has passed";
        return null;
    }

    // ---------------------------------------------------------------- other mods

    /** the space age (0 for Planetary) a mod's things begin in: what it says itself, or the first its technologies ask for */
    static int opensAt(String mod) {
        var mm = net.notaglitch.SolarSim.mods.ModManager.get();
        if (mm == null) return 0;
        int says = space(mm.startsAt(mod));
        if (says >= 0) return says;
        int first = Integer.MAX_VALUE;
        for (TechDef t : mm.registries().techs().all()) if (t.id().namespace().equals(mod) && t.age() == null) first = Math.min(first, t.era());
        return first == Integer.MAX_VALUE ? 0 : Math.max(0, Math.min(Civ.ERA_NAMES.length - 1, first));
    }

    private static final List<String> SPACE = List.of("planetary", "orbital", "interplanetary", "interstellar", "ascendant");
    private static int space(String age) { return age == null ? -1 : SPACE.indexOf(age); }

    /** whether everything of a mod still waits for its age */
    static boolean locked(Civ c, String mod) {
        if (!aged(c) || mod.equals("solarsim")) return false;
        String mode = c.modState.gameMode;
        if (mode.startsWith(mod + ":")) return false;
        if (!Homeland.on(c)) return c.age() < opensAt(mod);
        var mm = net.notaglitch.SolarSim.mods.ModManager.get();
        String says = mm == null ? null : mm.startsAt(mod);
        if (says == null || space(says) >= 0 || !ModId.isValid(says)) return true;
        int at = index(c, ModId.of(says));
        return at < 0 || at > c.modState.home.age;
    }

    /** when a mod opens, for the Mods screen and for what it holds; null if it has */
    static String opens(Civ c, String mod) {
        if (!locked(c, mod)) return null;
        var mm = net.notaglitch.SolarSim.mods.ModManager.get();
        String says = mm == null ? null : mm.startsAt(mod);
        return "Opens in the " + (says != null && space(says) < 0 && ModId.isValid(says) && index(c, ModId.of(says)) >= 0 ? name(ModId.of(says)) : Civ.ERA_NAMES[opensAt(mod)]);
    }

    /** whether a technology belongs to the time it is now: those from before space travel and those after never mix */
    static boolean shows(Civ c, TechDef t) {
        if (locked(c, t.id().namespace())) return false;
        return t.age() == null ? !Homeland.on(c) : Homeland.on(c) && index(c, t.age()) >= 0;
    }
}
