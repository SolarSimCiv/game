package net.notaglitch.SolarSim.mods;

import java.util.Collection;
import java.util.Iterator;
import java.util.Map;
import java.util.TreeMap;
import java.util.TreeSet;
import java.util.function.Consumer;
import net.notaglitch.SolarSim.ModEffects;
import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

/**
 * Runs {@code data/rules/*.json} exactly as RuleEngine and ModCivState do on Android and desktop, and keeps what the
 * mods have done in a galaxy in the same JSON format (civ.mods.&lt;slot&gt;).
 */
public final class ConsoleRuleEngine {
    private final TreeMap<String, Double> customResources = new TreeMap<>();
    private final TreeSet<String> unlockedTechs = new TreeSet<>();
    private final TreeMap<String, TreeMap<String, Double>> modifiers = new TreeMap<>();

    /** res: the game's own stores, or null for a joiner, whose rules change nothing and only show their messages */
    void evaluate(ConsoleModArchive mod, String trigger, int day, String techId, String craftId, String speciesId,
                  double[] res, Consumer<String> toast, Consumer<String> broadcast) {
        for (JSONObject r : mod.rules) {
            if (!trigger.equals(r.optString("trigger", "").trim().toLowerCase())) continue;
            JSONObject cond = r.optJSONObject("condition");
            if (cond != null) {
                int every = cond.optInt("everyDays", 0);
                if (day < cond.optInt("minDay", 0)) continue;
                if (every > 0 && (day <= 0 || day % every != 0)) continue;
                String tech = qualify(cond.optString("techId", ""), mod.id);
                if (!tech.isEmpty()) {
                    if (trigger.equals("tech_researched")) {
                        if (!tech.equals(techId)) continue;
                    } else if (!unlockedTechs.contains(tech)) continue;
                }
                String craft = qualify(cond.optString("craftId", ""), mod.id);
                if (!craft.isEmpty() && !craft.equals(craftId)) continue;
                String species = qualify(cond.optString("speciesId", "").toLowerCase(), "solarsim");
                if (!species.isEmpty() && !species.equals(speciesId)) continue;
            }
            JSONArray actions = r.optJSONArray("actions");
            if (actions == null) continue;
            String ruleId = qualify(r.optString("id", "rule"), mod.id);
            for (int i = 0; i < actions.length(); i++) {
                JSONObject a = actions.optJSONObject(i);
                if (a != null) act(a, mod.id, ruleId, res, toast, broadcast);
            }
        }
    }

    private void act(JSONObject a, String ns, String ruleId, double[] res, Consumer<String> toast, Consumer<String> broadcast) {
        String type = a.optString("type", "").trim().toLowerCase(), message = a.optString("message", "").trim();
        if (type.equals("toast")) {
            if (!message.isEmpty()) toast.accept(message);
            return;
        }
        if (res == null) return;
        if (type.equals("broadcast")) {
            if (!message.isEmpty()) broadcast.accept(message);
        } else if (type.equals("add_resource")) {
            add(qualify(a.optString("targetId", ""), ns), a.optDouble("amount", 0.0), res);
        } else if (type.equals("unlock_tech")) {
            String target = qualify(a.optString("targetId", ""), ns);
            if (!target.isEmpty()) unlockedTechs.add(target);
        } else if (type.equals("add_modifier")) {
            String key = a.optString("modifierKey", "").trim().toUpperCase();
            if (!new ModEffects().multiply(key, 1)) return; // no such modifier
            TreeMap<String, Double> m = modifiers.get(ruleId);
            if (m == null) modifiers.put(ruleId, m = new TreeMap<>());
            double by = a.optDouble("amount", 0.0);
            if (!Double.isNaN(by) && !Double.isInfinite(by)) m.put(key, by);
        }
    }

    private void add(String id, double amount, double[] res) {
        if (id.isEmpty() || Double.isNaN(amount) || Double.isInfinite(amount)) return;
        int own = ModEffects.vanillaResource(id);
        if (own >= 0) {
            res[own] = Math.max(0, res[own] + amount);
            return;
        }
        Double have = customResources.get(id);
        customResources.put(id, Math.max(0, (have == null ? 0 : have) + amount));
    }

    /** a galaxy that meets a mod for the first time starts with the mod's starting amounts */
    void begin(ConsoleModArchive mod) {
        for (JSONObject r : mod.resources) {
            String id = qualify(r.optString("id", ""), mod.id);
            if (!id.isEmpty() && ModEffects.vanillaResource(id) < 0 && !customResources.containsKey(id))
                customResources.put(id, Math.max(0, r.optDouble("startingAmount", 0.0)));
        }
    }

    void daily(ConsoleModArchive mod, int colonies, double[] res) {
        if (colonies <= 0) return;
        for (JSONObject r : mod.resources) {
            String id = qualify(r.optString("id", ""), mod.id);
            double each = r.optDouble("defaultDailyPerColony", 0.0);
            if (each != 0 && ModEffects.vanillaResource(id) < 0) add(id, each * colonies, res);
        }
    }

    /** active: the mods that count (null: all of them, for a joiner whose host has already chosen) */
    void effects(ModEffects fx, Collection<ConsoleModArchive> active) {
        fx.clear();
        for (Map.Entry<String, TreeMap<String, Double>> e : (active == null ? modifiers : activeModifiers(active)).entrySet())
            for (Map.Entry<String, Double> m : e.getValue().entrySet()) fx.multiply(m.getKey(), m.getValue());
    }

    /** the rules' modifiers of the mods that are switched on, and those of the technologies they unlocked */
    private TreeMap<String, TreeMap<String, Double>> activeModifiers(Collection<ConsoleModArchive> active) {
        TreeMap<String, TreeMap<String, Double>> out = new TreeMap<>();
        for (ConsoleModArchive mod : active) {
            for (Map.Entry<String, TreeMap<String, Double>> e : modifiers.entrySet())
                if (e.getKey().startsWith(mod.id + ":")) out.put(e.getKey(), e.getValue());
            for (JSONObject t : mod.techs) {
                String id = qualify(t.optString("id", ""), mod.id);
                JSONObject mods = t.optJSONObject("modifiers");
                if (mods == null || !unlockedTechs.contains(id)) continue;
                TreeMap<String, Double> m = new TreeMap<>();
                Iterator<String> it = mods.keys();
                while (it.hasNext()) {
                    String k = it.next();
                    m.put(k.trim().toUpperCase(), mods.optDouble(k, 1.0));
                }
                if (!m.isEmpty()) out.put(id + "#tech", m);
            }
        }
        return out;
    }

    String stateForClients(Collection<ConsoleModArchive> active) {
        return write(activeModifiers(active));
    }

    public String toJson() {
        return write(modifiers);
    }

    private String write(Map<String, TreeMap<String, Double>> mods) {
        try {
            return writeJson(mods);
        } catch (JSONException impossible) { // every number in it is finite
            return "{}";
        }
    }

    private String writeJson(Map<String, TreeMap<String, Double>> mods) throws JSONException {
        JSONObject root = new JSONObject(), res = new JSONObject(), out = new JSONObject();
        for (Map.Entry<String, Double> e : customResources.entrySet()) res.put(e.getKey(), e.getValue().doubleValue());
        JSONArray techs = new JSONArray();
        for (String t : unlockedTechs) techs.put(t);
        for (Map.Entry<String, TreeMap<String, Double>> e : mods.entrySet()) {
            JSONObject one = new JSONObject();
            for (Map.Entry<String, Double> m : e.getValue().entrySet()) one.put(m.getKey(), m.getValue().doubleValue());
            out.put(e.getKey(), one);
        }
        root.put("resources", res);
        root.put("techs", techs);
        root.put("species", "");
        root.put("modifiers", out);
        return root.toString();
    }

    public void loadJson(String json) {
        customResources.clear();
        unlockedTechs.clear();
        modifiers.clear();
        if (json == null || json.isEmpty()) return;
        try {
            JSONObject root = new JSONObject(json);
            JSONObject res = root.optJSONObject("resources");
            if (res != null) for (Iterator<String> it = res.keys(); it.hasNext(); ) {
                String k = it.next();
                customResources.put(k, res.optDouble(k, 0.0));
            }
            JSONArray techs = root.optJSONArray("techs");
            if (techs != null) for (int i = 0; i < techs.length(); i++) unlockedTechs.add(techs.getString(i));
            JSONObject mods = root.optJSONObject("modifiers");
            if (mods != null) for (Iterator<String> it = mods.keys(); it.hasNext(); ) {
                String k = it.next();
                JSONObject one = mods.optJSONObject(k);
                if (one == null) continue;
                TreeMap<String, Double> m = new TreeMap<>();
                for (Iterator<String> sub = one.keys(); sub.hasNext(); ) {
                    String key = sub.next();
                    m.put(key, one.optDouble(key, 1.0));
                }
                modifiers.put(k, m);
            }
        } catch (JSONException | RuntimeException broken) {
            // a damaged mod state costs only the mods' own numbers, never the galaxy
        }
    }

    private static String qualify(String raw, String ns) {
        String t = raw == null ? "" : raw.trim();
        return t.isEmpty() || t.indexOf(':') >= 0 ? t : ns + ":" + t;
    }
}
