package net.notaglitch.SolarSim;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;
import net.notaglitch.SolarSim.mods.ModManager;
import net.notaglitch.solarsim.api.ModId;
import net.notaglitch.solarsim.api.registry.VanillaIds;
import net.notaglitch.solarsim.api.registry.WorldGenDef;
import net.notaglitch.solarsim.api.sim.GalaxyDraft;
import net.notaglitch.solarsim.api.sim.WorldGenerator;

/** Lets a mod's own code change a galaxy while it is made. What it did becomes part of the galaxy's recipe. */
final class ModWorldGen implements GalaxyDraft {
    private final Galaxy g;
    private final List<Star> stars = new ArrayList<>();
    private final Set<String> names = new HashSet<>();
    private final Map<Integer, WorldGen.Edit> edits = new TreeMap<>();
    private boolean done;

    private ModWorldGen(Galaxy g) {
        this.g = g;
        for (Galaxy.StarSys s : g.systems) {
            stars.add(new Draft(s));
            names.add(s.name);
        }
    }

    static Map<Integer, WorldGen.Edit> run(ModManager mm, WorldGenDef def, Galaxy g) {
        WorldGenerator code = mm.worldGenerator(def.id());
        if (code == null) return null;
        ModWorldGen draft = new ModWorldGen(g);
        long[] state = {g.seed * 0x9E3779B97F4A7C15L + def.id().toString().hashCode()};
        boolean ran = mm.isolator().runGuarded(def.id().namespace(), "worldgen", () -> code.generate(draft, () -> {
            long z = state[0] += 0x9E3779B97F4A7C15L;
            z = (z ^ (z >>> 30)) * 0xBF58476D1CE4E5B9L;
            z = (z ^ (z >>> 27)) * 0x94D049BB133111EBL;
            return z ^ (z >>> 31);
        }));
        draft.done = true;
        return ran ? draft.edits : null;
    }

    private void open() { if (done) throw new IllegalStateException("The galaxy is made"); }

    @Override public String name() { return g.name; }
    @Override public long seed() { return g.seed; }
    @Override public List<Star> systems() { return List.copyOf(stars); }

    private final class Draft implements Star {
        private final Galaxy.StarSys s;
        Draft(Galaxy.StarSys s) { this.s = s; }
        private WorldGen.Edit mine() { return edits.get(s.index); }
        private WorldGen.Edit change() {
            open();
            if (!editable()) throw new IllegalArgumentException(name() + " is one of the galaxy's own places and stays as it is");
            return edits.computeIfAbsent(s.index, k -> new WorldGen.Edit());
        }
        @Override public int id() { return s.index; }
        @Override public String name() { return mine() != null && mine().name != null ? mine().name : s.name; }
        @Override public float x() { return s.x; }
        @Override public float y() { return s.y; }
        @Override public List<Integer> neighbors() {
            List<Integer> out = new ArrayList<>();
            if (g.neighbors != null && s.index < g.neighbors.length && g.neighbors[s.index] != null) for (int n : g.neighbors[s.index]) out.add(n);
            return List.copyOf(out);
        }
        @Override public String star() {
            return mine() != null && mine().star != null ? mine().star : s.kind == 8 ? "supermassive_black_hole" : WorldGenDef.STARS.get(s.kind);
        }
        @Override public List<WorldGenDef.World> worlds() {
            if (mine() != null && mine().worlds != null) return mine().worlds;
            List<WorldGenDef.World> out = new ArrayList<>();
            for (Galaxy.Planet p : s.planets) {
                if (p.host >= 0 || p.type < 0 || p.type >= WorldGenDef.WORLDS.size() || p.type == 9 || out.size() == WorldGenDef.MAX_WORLDS) continue;
                Map<ModId, Double> yields = new TreeMap<>((a, b) -> a.toString().compareTo(b.toString()));
                if (p.yields != null) for (int i = 0; i < p.yields.length; i++) if (p.yields[i] != 1) yields.put(VanillaIds.resourceByIndex(i), p.yields[i]);
                String name = p.name.startsWith(s.name + " ") ? null : p.name;
                out.add(new WorldGenDef.World(name != null && name.length() <= 30 ? name : null, WorldGenDef.WORLDS.get(p.type), Math.min(120, Math.max(0, p.m)),
                        Math.min(1150, p.a), p.rings, Math.min(8, p.moons.size()), yields));
            }
            return List.copyOf(out);
        }
        @Override public boolean editable() { return WorldGen.editable(s); }

        @Override public void setName(String name) {
            String n = WorldGen.name(name);
            if (n.equals(name())) return;
            if (names.contains(n)) throw new IllegalArgumentException("There is a star called " + n);
            WorldGen.Edit e = change();
            names.remove(e.name != null ? e.name : s.name);
            names.add(n);
            e.name = n;
        }
        @Override public void setStar(String star) {
            if (star == null) throw new IllegalArgumentException("No star given");
            WorldGen.star(star);
            change().star = star;
        }
        @Override public void setWorlds(List<WorldGenDef.World> worlds) {
            if (worlds == null) throw new IllegalArgumentException("No worlds given");
            change().worlds = WorldGen.worlds(worlds);
        }
    }
}
