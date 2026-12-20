package net.notaglitch.SolarSim.mods;

import net.notaglitch.SolarSim.ModEffects;
import net.notaglitch.solarsim.api.ModId;
import net.notaglitch.solarsim.api.json.ModJson;
import net.notaglitch.solarsim.api.sim.ModifierKey;

import java.util.Collections;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * Per-civilization extension state holding custom mod resources, unlocked mod techs,
 * optional custom species ID, and active mod modifiers. Serialized cleanly in {@code civ.mods.<slot>}
 * so vanilla {@code civ25} saves remain 100% untouched and backward compatible.
 */
public final class ModCivState {
    public final Map<String, Double> customResources = new LinkedHashMap<>();
    public final Set<String> unlockedTechs = new HashSet<>();
    public final Map<String, Map<String, Double>> modifiers = new HashMap<>(); // sourceId -> (ModifierKey -> mult)
    public String customSpeciesId = "";
    /** the game's own stores (Civ.res) while mods may change them, so "solarsim:credits" means the real credits; null when they may not */
    public transient double[] vanilla;

    public double getResource(ModId id) {
        int own = ModEffects.vanillaResource(id.toString());
        if (own >= 0) return vanilla == null ? 0 : vanilla[own];
        Double have = customResources.get(id.toString());
        return have == null ? 0 : have;
    }

    public void setResource(ModId id, double val) {
        if (Double.isNaN(val) || Double.isInfinite(val)) return;
        int own = ModEffects.vanillaResource(id.toString());
        if (own < 0) customResources.put(id.toString(), Math.max(0.0, val));
        else if (vanilla != null) vanilla[own] = Math.max(0.0, val);
    }

    public void addResource(ModId id, double delta) {
        setResource(id, getResource(id) + delta);
    }

    public boolean consumeResource(ModId id, double amount) {
        double cur = getResource(id);
        if (cur < amount) return false;
        setResource(id, cur - amount);
        return true;
    }

    public void addModifier(ModId source, ModifierKey key, double mult) {
        modifiers.computeIfAbsent(source.toString(), k -> new HashMap<>()).put(key.name(), mult);
    }

    public void removeModifier(ModId source, ModifierKey key) {
        Map<String, Double> m = modifiers.get(source.toString());
        if (m != null) m.remove(key.name());
    }

    public double modifier(ModifierKey key) {
        double acc = 1.0;
        String name = key.name();
        for (Map<String, Double> m : modifiers.values()) {
            Double v = m.get(name);
            if (v != null) acc *= v;
        }
        return acc;
    }

    public String toJson() {
        Map<String, Object> root = new LinkedHashMap<>();
        root.put("resources", customResources);
        root.put("techs", List.copyOf(unlockedTechs));
        root.put("species", customSpeciesId == null ? "" : customSpeciesId);
        root.put("modifiers", modifiers);
        return ModJson.stringify(root);
    }

    public static ModCivState fromJson(String json) {
        ModCivState st = new ModCivState();
        if (json == null || json.isBlank()) return st;
        try {
            Map<String, Object> root = ModJson.parseObject(json);
            for (Map.Entry<String, Object> e : ModJson.getObject(root, "resources").entrySet()) {
                if (e.getValue() instanceof Number n) st.customResources.put(e.getKey(), n.doubleValue());
            }
            st.unlockedTechs.addAll(ModJson.getStringList(root, "techs"));
            st.customSpeciesId = ModJson.getString(root, "species", "");
            for (Map.Entry<String, Object> e : ModJson.getObject(root, "modifiers").entrySet()) {
                if (e.getValue() instanceof Map<?, ?> sub) {
                    Map<String, Double> copy = new HashMap<>();
                    for (Map.Entry<?, ?> se : sub.entrySet()) {
                        if (se.getValue() instanceof Number n) copy.put(String.valueOf(se.getKey()), n.doubleValue());
                    }
                    st.modifiers.put(e.getKey(), copy);
                }
            }
        } catch (RuntimeException ignored) {}
        return st;
    }

    /** takes over everything another state (a save, or the host's) holds */
    public void load(String json) {
        ModCivState from = fromJson(json);
        customResources.clear();
        customResources.putAll(from.customResources);
        unlockedTechs.clear();
        unlockedTechs.addAll(from.unlockedTechs);
        modifiers.clear();
        modifiers.putAll(from.modifiers);
        customSpeciesId = from.customSpeciesId;
    }

    public Set<String> unmodifiableTechs() {
        return Collections.unmodifiableSet(unlockedTechs);
    }
}
