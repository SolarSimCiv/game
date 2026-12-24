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
    public static final class Craft {
        public String type="";
        public String instance=java.util.UUID.randomUUID().toString();
        public boolean nativeLinked;
        public int system, destination=-1;
        public boolean launched;
        public double hull, remaining;
    }
    public final java.util.List<Craft> craft=new java.util.ArrayList<>();
    /** levels of the buildings mods added, by world ("system|body") and then building ID */
    public final Map<String, Map<String,Integer>> buildings = new LinkedHashMap<>();
    /** Trusted save-local permissions, bound to an exact override proposal fingerprint. */
    final Map<String,String> overrideGrants = new LinkedHashMap<>();
    /** what approved starting-stock overrides have added to this civilization so far, by property */
    public final Map<String, Double> startApplied = new LinkedHashMap<>();
    public final Map<String, Double> customResources = new LinkedHashMap<>();
    public final Set<String> unlockedTechs = new HashSet<>();
    public final Map<String, Map<String, Double>> modifiers = new HashMap<>(); // sourceId -> (ModifierKey -> mult)
    /** what mods keep about the galaxy, by "mod|key" */
    public final Map<String, String> metadata = new java.util.TreeMap<>();
    /** what mods make a colony produce or use each day, by world ("system|body") and then "mod|resource" */
    public final Map<String, Map<String, Double>> colonyRates = new java.util.TreeMap<>();
    /** the names mods gave to stars */
    public final Map<Integer, String> systemNames = new java.util.TreeMap<>();
    public String customSpeciesId = "";
    public String pendingEventId = "";
    public final Set<String> resolvedEvents = new HashSet<>();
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
        var ships=new java.util.ArrayList<Map<String,Object>>();
        for(Craft k:craft)ships.add(Map.of("type",k.type,"system",k.system,"destination",k.destination,
            "launched",k.launched,"hull",k.hull,"remaining",k.remaining,"instance",k.instance,"nativeLinked",k.nativeLinked));
        root.put("craft",ships);
        root.put("overrideGrants",overrideGrants);
        if(!buildings.isEmpty())root.put("buildings",buildings);
        if(!startApplied.isEmpty())root.put("startApplied",startApplied);
        if(!metadata.isEmpty())root.put("metadata",metadata);
        if(!colonyRates.isEmpty())root.put("colonyRates",colonyRates);
        if(!systemNames.isEmpty())root.put("systemNames",namesJson());
        root.put("techs", List.copyOf(unlockedTechs));
        root.put("species", customSpeciesId == null ? "" : customSpeciesId);
        root.put("modifiers", modifiers);
        root.put("pendingEvent", pendingEventId);
        root.put("resolvedEvents", List.copyOf(resolvedEvents));
        return ModJson.stringify(root);
    }

    Map<String,String> namesJson() {
        Map<String,String> out=new LinkedHashMap<>();
        for(var e:systemNames.entrySet())out.put(e.getKey().toString(),e.getValue());
        return out;
    }

    public static ModCivState fromJson(String json) {
        ModCivState st = new ModCivState();
        if (json == null || json.isBlank()) return st;
        try {
            Map<String, Object> root = ModJson.parseObject(json);
            for (Map.Entry<String, Object> e : ModJson.getObject(root, "resources").entrySet()) {
                if (e.getValue() instanceof Number n) st.customResources.put(e.getKey(), n.doubleValue());
            }
            if(root.get("craft") instanceof List<?> ships)for(Object ship:ships){
                if(!(ship instanceof Map<?,?> row)||!(row.get("type") instanceof String type)||
                    !(row.get("system") instanceof Number sys)||!(row.get("destination") instanceof Number dest)||
                    !(row.get("hull") instanceof Number hp)||!(row.get("remaining") instanceof Number rem))continue;
                if(st.craft.size()>=1000||!Double.isFinite(hp.doubleValue())||hp.doubleValue()<=0||
                    !Double.isFinite(rem.doubleValue())||rem.doubleValue()<0||sys.intValue()<0)continue;
                Craft k=new Craft();k.type=type;k.system=sys.intValue();k.destination=dest.intValue();
                if(row.get("instance") instanceof String id&&id.matches("[0-9a-fA-F-]{36}"))k.instance=id;
                k.nativeLinked=Boolean.TRUE.equals(row.get("nativeLinked"));
                k.hull=hp.doubleValue();k.remaining=rem.doubleValue();k.launched=Boolean.TRUE.equals(row.get("launched"));
                if(st.craft.stream().noneMatch(existing->existing.instance.equals(k.instance)))st.craft.add(k);
            }
            for(var e:ModJson.getObject(root,"buildings").entrySet()) {
                if(st.buildings.size()>=10000)break;
                if(!(e.getValue() instanceof Map<?,?> levels)||!e.getKey().matches("\\d{1,9}\\|.{1,200}"))continue;
                var here=new LinkedHashMap<String,Integer>();
                for(var l:levels.entrySet())if(l.getKey() instanceof String id&&l.getValue() instanceof Number n&&n.intValue()>=1&&n.intValue()<=20)here.put(id,n.intValue());
                if(!here.isEmpty())st.buildings.put(e.getKey(),here);
            }
            for(var e:ModJson.getObject(root,"metadata").entrySet())
                if(e.getValue() instanceof String value&&e.getKey().indexOf('|')>0)st.metadata.put(e.getKey(),value);
            for(var e:ModJson.getObject(root,"systemNames").entrySet())
                if(e.getKey().matches("\\d{1,6}")&&e.getValue() instanceof String n&&!n.isBlank()&&n.length()<=40)st.systemNames.put(Integer.parseInt(e.getKey()),n);
            for(var e:ModJson.getObject(root,"colonyRates").entrySet()) {
                if(!(e.getValue() instanceof Map<?,?> rates)||!e.getKey().matches("\\d{1,9}\\|.{1,200}"))continue;
                var here=new java.util.TreeMap<String,Double>();
                for(var r:rates.entrySet())if(r.getKey() instanceof String id&&id.indexOf('|')>0&&ModId.isValid(id.substring(id.indexOf('|')+1))
                    &&r.getValue() instanceof Number n&&Double.isFinite(n.doubleValue()))here.put(id,n.doubleValue());
                if(!here.isEmpty())st.colonyRates.put(e.getKey(),here);
            }
            for(var e:ModJson.getObject(root,"overrideGrants").entrySet()) {
                if(st.overrideGrants.size()>=1024)break;
                if(e.getKey().length()<=256 && e.getValue() instanceof String token && token.matches("[a-zA-Z0-9_.-]+\\|[0-9a-f]{64}"))
                    st.overrideGrants.put(e.getKey(),token);
            }
            for(var e:ModJson.getObject(root,"startApplied").entrySet())
                if(st.startApplied.size()<64&&e.getValue() instanceof Number n&&Double.isFinite(n.doubleValue()))st.startApplied.put(e.getKey(),n.doubleValue());
            st.unlockedTechs.addAll(ModJson.getStringList(root, "techs"));
            st.customSpeciesId = ModJson.getString(root, "species", "");
            st.pendingEventId = ModJson.getString(root, "pendingEvent", "");
            st.resolvedEvents.addAll(ModJson.getStringList(root, "resolvedEvents"));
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
        craft.clear();craft.addAll(from.craft);
        buildings.clear();buildings.putAll(from.buildings);
        overrideGrants.clear();overrideGrants.putAll(from.overrideGrants);
        startApplied.clear();startApplied.putAll(from.startApplied);
        metadata.clear();metadata.putAll(from.metadata);
        colonyRates.clear();colonyRates.putAll(from.colonyRates);
        systemNames.clear();systemNames.putAll(from.systemNames);
        unlockedTechs.clear();
        unlockedTechs.addAll(from.unlockedTechs);
        modifiers.clear();
        modifiers.putAll(from.modifiers);
        customSpeciesId = from.customSpeciesId;
        pendingEventId = from.pendingEventId;
        resolvedEvents.clear();
        resolvedEvents.addAll(from.resolvedEvents);
    }

    public Set<String> unmodifiableTechs() {
        return Collections.unmodifiableSet(unlockedTechs);
    }
}
