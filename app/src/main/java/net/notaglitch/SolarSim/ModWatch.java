package net.notaglitch.SolarSim;

import java.util.HashMap;
import java.util.HashSet;
import java.util.Locale;

/**
 * Notices what mod rules can react to (days, new colonies, finished research, launched craft) by comparing the
 * civilization with how it was a moment ago, so the simulation itself needs no mod code. The same on every platform.
 */
final class ModWatch {
    interface Sink {
        /** ids are like "solarsim:orbital_rocketry"; the ones that don't belong to the trigger are null */
        void fire(String trigger, int day, String techId, String craftId, String speciesId);
    }

    /** craft kinds by their SDK name (VanillaIds), by Civ.K_* number */
    private static final String[] KINDS = {"", "station", "survey", "lab", "relay", "harvester", "solar_mirror", "ring_habitat",
            "terraformer", "dyson_collector", "ascension_gate", "starship", "hyperspectral_imager", "orbital_imager", "ring_surveyor",
            "subsurface_radar", "starbase", "defense_platform"};
    /** a long absence is caught up at most this many days back */
    private static final int MAX_CATCH_UP = 400;

    private Civ watched;
    private String home = "";
    private int day = -1;
    private boolean[] tech = new boolean[0];
    private final HashSet<String> colonies = new HashSet<>();
    private final HashSet<Integer> visited = new HashSet<>();
    private final HashMap<Integer, Integer> craft = new HashMap<>();

    /** start from this civilization as it is now: nothing it already has counts as new */
    void reset(Civ civ) {
        watched = civ;
        colonies.clear();
        visited.clear();
        craft.clear();
        day = -1;
        home = "";
        tech = new boolean[0];
        if (civ == null) return;
        home = civ.homeSys + ":" + civ.homeBody;
        day = (int) Math.floor(civ.day);
        tech = civ.tech.clone();
        for (Civ.Colony c : civ.colonies) colonies.add(c.sys + ":" + c.body);
        visited.addAll(civ.visited);
        count(civ, craft);
    }

    /** tells the sink what happened since the last call */
    void poll(Civ civ, Sink sink) {
        if (civ == null) {
            if (watched != null) reset(null);
            return;
        }
        int now = (int) Math.floor(civ.day);
        // another galaxy, or the same one loaded from an older save
        if (watched == null || !home.equals(civ.homeSys + ":" + civ.homeBody) || now < day || tech.length != civ.tech.length) {
            reset(civ);
            return;
        }
        watched = civ;
        String species = speciesId(civ);
        for(int sys:civ.visited)if(visited.add(sys)&&sys!=civ.homeSys)sink.fire("system_explored",now,null,null,species);
        for (int i = 0; i < tech.length; i++) {
            if (civ.tech[i] && !tech[i]) sink.fire("tech_researched", now, techId(i), null, species);
            tech[i] = civ.tech[i];
        }
        boolean moved = civ.colonies.size() != colonies.size();
        if (!moved) for (Civ.Colony c : civ.colonies) if (!colonies.contains(c.sys + ":" + c.body)) moved = true;
        if (moved) {
            HashSet<String> next = new HashSet<>();
            for (Civ.Colony c : civ.colonies) {
                String k = c.sys + ":" + c.body;
                next.add(k);
                if (!colonies.contains(k)) sink.fire("colony_founded", now, null, null, species);
            }
            colonies.clear();
            colonies.addAll(next);
        }
        HashMap<Integer, Integer> crafts = new HashMap<>();
        count(civ, crafts);
        for (java.util.Map.Entry<Integer, Integer> e : crafts.entrySet()) {
            Integer before = craft.get(e.getKey());
            for (int n = before == null ? 0 : before; n < e.getValue(); n++)
                sink.fire("craft_launched", now, null, craftId(e.getKey()), species);
        }
        craft.clear();
        craft.putAll(crafts);
        int from = Math.max(day + 1, now - MAX_CATCH_UP + 1);
        day = now;
        for (int d = from; d <= now; d++) sink.fire("day_elapsed", d, null, null, species); // every day on its own: fast speeds skip none
    }

    private static void count(Civ civ, HashMap<Integer, Integer> out) {
        for (Civ.CraftRec k : civ.crafts) if(k.kind!=Civ.K_MOD)add(out, k.kind);
        for (Civ.Starship s : civ.transit) if (s.kind != Civ.K_STARBASE) add(out, s.kind); // between stars (a K_STARBASE one is only its crew)
    }

    private static void add(HashMap<Integer, Integer> out, int kind) {
        Integer n = out.get(kind);
        out.put(kind, n == null ? 1 : n + 1);
    }

    static String speciesId(Civ civ) { var def=civ.customSpecies(); return def==null?speciesId(civ.species):def.id().toString(); }

    static String speciesId(int species) {
        return "solarsim:" + (species == Civ.SP_AQUATIC ? "aquatic" : species == Civ.SP_ROBOTIC ? "robotic" : "terrestrial");
    }

    static String craftId(int kind) {
        return "solarsim:" + (kind > 0 && kind < KINDS.length ? KINDS[kind] : "craft_" + kind);
    }

    /** a technology's id is its English name in small letters: "Orbital Rocketry" is solarsim:orbital_rocketry */
    static String techId(int id) {
        String name = Civ.TECHS[id].name.toLowerCase(Locale.US);
        StringBuilder sb = new StringBuilder("solarsim:");
        for (int i = 0; i < name.length(); i++) {
            char c = name.charAt(i);
            if (c >= 'a' && c <= 'z' || c >= '0' && c <= '9') sb.append(c);
            else if (c != '\'' && sb.charAt(sb.length() - 1) != '_') sb.append('_');
        }
        return sb.toString();
    }
}
