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
    /** a building a player put somewhere on a world */
    public static final class Placed {
        /** the building's ID */
        public String type="";
        /** what it is called, or "" */
        public String name="";
        /** the player gave it that name, which they can do once */
        public boolean renamed;
        /** radians, as the surface is painted: 0 to 2 pi eastward, and -pi/2 at the top of the map to pi/2 */
        public double lon,lat;
        /** the ground and the region it stands on, as they were found when it was built */
        public int zone,region;
        public int level=1;
        /** how it is doing: 1 is well, 0 is in ruins */
        public double state=1;
        /** how a settlement is zoned, as in Zones, and when each block was begun; "" when nobody decided */
        public String zones="";
        public double[] zoned={};
        /** its streets: single lots that were zoned and roads that were drawn (CityGrid.Own as text); "" when there are none */
        public String streets="";
    }
    /** what stands on the planet map, by world ("system|body"), in the order it was built */
    public final Map<String, java.util.List<Placed>> placed = new LinkedHashMap<>();
    /** the time before space travel, or null for a galaxy that began in space */
    public HomeState home;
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
    /** pulls, pushes and drag mods put in star systems, by "system|field" */
    public final Map<String, net.notaglitch.solarsim.api.sim.ForceField> fields = new java.util.TreeMap<>();
    /** the fields that count now: those of mods that are on */
    public transient java.util.List<net.notaglitch.solarsim.api.sim.ForceField> fieldsNow = java.util.List.of();
    /** what mods have planned, by "mod|task": {the day it is due, days between} */
    public final Map<String, double[]> plans = new java.util.TreeMap<>();
    /** how far each stream of random numbers has got, by "mod|stream" */
    public final Map<String, Long> streams = new java.util.TreeMap<>();
    /** the version of each mod's metadata, by mod */
    public final Map<String, Integer> schemas = new java.util.TreeMap<>();
    /** the game mode the galaxy was started with ("" = the usual game), and how it ended: "", "won" or "lost" */
    public String gameMode = "", modeResult = "";
    /** a story under way or over (Quests) */
    public static final class Quest {
        /** the stage it is in, or "done" or "failed", and the day it got there */
        public String stage="";
        public double since;
        /** counts every move, so that what a stage does can tell it was moved on meanwhile */
        public transient int moves;
    }
    public final Map<String, Quest> quests = new java.util.TreeMap<>();
    /** when an event that can come up again was last answered */
    public final Map<String, Double> eventDays = new java.util.TreeMap<>();
    /** mods' civilizations whose dice are cast for this galaxy, or that have come */
    public final Set<String> civilizations = new java.util.TreeSet<>();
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
        craftJson(root,false);
        root.put("overrideGrants",overrideGrants);
        if(!buildings.isEmpty())root.put("buildings",buildings);
        placedJson(root);
        if(home!=null)root.put("home",home.toMap());
        if(!startApplied.isEmpty())root.put("startApplied",startApplied);
        if(!metadata.isEmpty())root.put("metadata",metadata);
        if(!colonyRates.isEmpty())root.put("colonyRates",colonyRates);
        if(!systemNames.isEmpty())root.put("systemNames",namesJson());
        if(!fields.isEmpty())root.put("fields",fieldsJson(fields.values()));
        if(!plans.isEmpty()){
            var out=new LinkedHashMap<String,Object>();
            for(var e:plans.entrySet())out.put(e.getKey(),List.of(e.getValue()[0],e.getValue()[1]));
            root.put("plans",out);
        }
        if(!streams.isEmpty()){
            var out=new LinkedHashMap<String,Object>();
            for(var e:streams.entrySet())out.put(e.getKey(),Long.toString(e.getValue())); // too long for a JSON number
            root.put("streams",out);
        }
        if(!schemas.isEmpty())root.put("schemas",schemas);
        modeJson(root);
        root.put("techs", List.copyOf(unlockedTechs));
        root.put("species", customSpeciesId == null ? "" : customSpeciesId);
        root.put("modifiers", modifiers);
        root.put("pendingEvent", pendingEventId);
        root.put("resolvedEvents", List.copyOf(resolvedEvents));
        return ModJson.stringify(root);
    }

    /** @param rough for other players, who don't need to hear of every hundredth of a day */
    void craftJson(Map<String,Object> root,boolean rough) {
        var ships=new java.util.ArrayList<Map<String,Object>>();
        for(Craft k:craft)ships.add(new java.util.TreeMap<>(Map.of("type",k.type,"system",k.system,"destination",k.destination,
            "launched",k.launched,"hull",rough?Math.ceil(k.hull*10)/10:k.hull,"remaining",rough?Math.ceil(k.remaining*4)/4:k.remaining,
            "instance",k.instance,"nativeLinked",k.nativeLinked)));
        root.put("craft",ships);
    }

    void placedJson(Map<String,Object> root) {
        if(placed.isEmpty())return;
        var worlds=new LinkedHashMap<String,Object>();
        for(var e:placed.entrySet()){
            var here=new java.util.ArrayList<Object>();
            for(Placed p:e.getValue()){
                var o=new LinkedHashMap<String,Object>();
                o.put("type",p.type);o.put("lon",p.lon);o.put("lat",p.lat);o.put("zone",p.zone);o.put("region",p.region);o.put("level",p.level);
                if(!p.name.isEmpty())o.put("name",p.name);
                if(p.renamed)o.put("renamed",true);
                if(p.state!=1)o.put("state",p.state);
                if(!p.zones.isEmpty()){
                    var at=new java.util.ArrayList<Object>();for(double d:p.zoned)at.add(d);
                    o.put("zones",p.zones);o.put("zoned",at);
                }
                if(!p.streets.isEmpty())o.put("streets",p.streets);
                here.add(o);
            }
            if(!here.isEmpty())worlds.put(e.getKey(),here);
        }
        if(!worlds.isEmpty())root.put("placed",worlds);
    }
    private static void readPlaced(ModCivState st,Map<String,Object> root) {
        for(var e:ModJson.getObject(root,"placed").entrySet()){
            if(st.placed.size()>=2000)break;
            if(!(e.getValue() instanceof List<?> all)||!e.getKey().matches("\\d{1,9}\\|.{1,200}"))continue;
            var here=new java.util.ArrayList<Placed>();
            for(Object x:all){
                if(here.size()>=2000||!(x instanceof Map<?,?> m)||!(m.get("type") instanceof String type)||!ModId.isValid(type))continue;
                @SuppressWarnings("unchecked") var o=(Map<String,Object>)m;
                Placed p=new Placed();p.type=type;
                p.lon=ModJson.getDouble(o,"lon",Double.NaN);p.lat=ModJson.getDouble(o,"lat",Double.NaN);
                p.zone=ModJson.getInt(o,"zone",0);p.region=ModJson.getInt(o,"region",0);p.level=ModJson.getInt(o,"level",1);
                p.state=ModJson.getDouble(o,"state",1);
                String n=ModJson.getString(o,"name","");p.name=n.length()<=40?n:"";
                p.renamed=ModJson.getBoolean(o,"renamed",false);
                if(!(p.lon>=0&&p.lon<=6.2832&&Math.abs(p.lat)<=1.5708)||p.zone<0||p.zone>2||p.region<0||p.region>=1000||p.level<1||p.level>20
                    ||!(p.state>=0&&p.state<=1))continue;
                String z=ModJson.getString(o,"zones","");
                if(z.matches("[HTIFLP-]{1,10}")){
                    var at=ModJson.getArray(o,"zoned");p.zones=z;p.zoned=new double[z.length()];
                    for(int i=0;i<p.zoned.length&&i<at.size();i++)if(at.get(i) instanceof Number d&&Double.isFinite(d.doubleValue()))p.zoned[i]=d.doubleValue();
                }
                String s=ModJson.getString(o,"streets","");
                if(!s.isEmpty()&&net.notaglitch.SolarSim.CityGrid.valid(s))p.streets=s;
                here.add(p);
            }
            if(!here.isEmpty())st.placed.put(e.getKey(),here);
        }
    }

    void modeJson(Map<String,Object> root) {
        if(!gameMode.isEmpty())root.put("gameMode",gameMode);
        if(!modeResult.isEmpty())root.put("modeResult",modeResult);
        if(!quests.isEmpty()){
            var out=new LinkedHashMap<String,Object>();
            for(var e:quests.entrySet())out.put(e.getKey(),Map.of("stage",e.getValue().stage,"since",e.getValue().since));
            root.put("quests",out);
        }
        if(!eventDays.isEmpty())root.put("eventDays",new java.util.TreeMap<>(eventDays));
        if(!civilizations.isEmpty())root.put("civilizations",List.copyOf(civilizations));
    }

    static List<Object> fieldsJson(java.util.Collection<net.notaglitch.solarsim.api.sim.ForceField> fields) {
        var out=new java.util.ArrayList<Object>();
        for(var f:fields){
            var o=new LinkedHashMap<String,Object>();
            o.put("id",f.id().toString());o.put("system",f.systemId());
            if(f.bodyName()!=null)o.put("body",f.bodyName());
            o.put("x",f.x());o.put("y",f.y());o.put("pull",f.pull());o.put("drag",f.drag());o.put("radius",f.radius());
            out.add(o);
        }
        return out;
    }

    public static String fieldKey(int system,ModId id) { return system+"|"+id; }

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
            readPlaced(st,root);
            st.home=HomeState.from(ModJson.getObject(root,"home"));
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
            for(Object x:ModJson.getArray(root,"fields")){
                if(st.fields.size()>=4096||!(x instanceof Map<?,?> m))continue;
                @SuppressWarnings("unchecked") var o=(Map<String,Object>)m;
                try{
                    var f=new net.notaglitch.solarsim.api.sim.ForceField(ModId.of(ModJson.getString(o,"id","")),ModJson.getInt(o,"system",-1),ModJson.getString(o,"body",null),
                        ModJson.getDouble(o,"x",0),ModJson.getDouble(o,"y",0),ModJson.getDouble(o,"pull",0),ModJson.getDouble(o,"drag",0),ModJson.getDouble(o,"radius",0));
                    st.fields.put(fieldKey(f.systemId(),f.id()),f);
                }catch(IllegalArgumentException bad){}
            }
            for(var e:ModJson.getObject(root,"plans").entrySet())
                if(st.plans.size()<4096&&e.getKey().indexOf('|')>0&&e.getValue() instanceof List<?> l&&l.size()==2&&l.get(0) instanceof Number day&&l.get(1) instanceof Number every
                    &&Double.isFinite(day.doubleValue())&&(every.doubleValue()==0||every.doubleValue()>=0.25&&Double.isFinite(every.doubleValue())))
                    st.plans.put(e.getKey(),new double[]{day.doubleValue(),every.doubleValue()});
            for(var e:ModJson.getObject(root,"streams").entrySet())
                if(st.streams.size()<16384&&e.getKey().indexOf('|')>0&&e.getValue() instanceof String n&&n.matches("-?\\d{1,19}"))
                    try{st.streams.put(e.getKey(),Long.parseLong(n));}catch(NumberFormatException bad){}
            for(var e:ModJson.getObject(root,"schemas").entrySet())
                if(e.getValue() instanceof Number n&&n.intValue()>=0)st.schemas.put(e.getKey(),n.intValue());
            st.gameMode=ModJson.getString(root,"gameMode","");
            if(!ModId.isValid(st.gameMode))st.gameMode="";
            String result=ModJson.getString(root,"modeResult","");
            st.modeResult=result.equals("won")||result.equals("lost")?result:"";
            for(var e:ModJson.getObject(root,"quests").entrySet())
                if(st.quests.size()<4096&&ModId.isValid(e.getKey())&&e.getValue() instanceof Map<?,?> m&&m.get("stage") instanceof String stage&&!stage.isEmpty()
                    &&m.get("since") instanceof Number since&&Double.isFinite(since.doubleValue())){
                    Quest q=new Quest();q.stage=stage;q.since=since.doubleValue();
                    st.quests.put(e.getKey(),q);
                }
            for(var e:ModJson.getObject(root,"eventDays").entrySet())
                if(st.eventDays.size()<4096&&e.getValue() instanceof Number n&&Double.isFinite(n.doubleValue()))st.eventDays.put(e.getKey(),n.doubleValue());
            st.civilizations.addAll(ModJson.getStringList(root,"civilizations"));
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

    // ---- Versus: a player's game and the host's copy of it tell each other what mods changed

    /** what belongs to a mod only the host runs ("mod|key") stays out of what players get to see */
    public String without(java.util.function.Predicate<String> hidden) {
        Map<String,Object> root=ModJson.parseObject(toJson());
        for(String k:OWNED)if(root.get(k) instanceof Map<?,?> all){
            var left=new LinkedHashMap<String,Object>();
            for(var e:all.entrySet())if(!hidden.test(owner(String.valueOf(e.getKey()))))left.put(String.valueOf(e.getKey()),e.getValue());
            if(left.isEmpty())root.remove(k);else root.put(k,left);
        }
        return ModJson.stringify(root);
    }
    private static final String[] OWNED={"metadata","plans","streams","schemas"};
    private static String owner(String key) { int bar=key.indexOf('|');return bar<0?key:key.substring(0,bar); }

    /** what is the host's to say, and what its own mods keep: as the host has it, whatever the player sent */
    public void keepHosts(ModCivState host,java.util.function.Predicate<String> hidden) {
        overrideGrants.clear();overrideGrants.putAll(host.overrideGrants);
        startApplied.clear();startApplied.putAll(host.startApplied);
        home=host.home;gameMode=host.gameMode;customSpeciesId=host.customSpeciesId;
        keep(metadata,host.metadata,hidden);keep(plans,host.plans,hidden);keep(streams,host.streams,hidden);keep(schemas,host.schemas,hidden);
    }
    private static <T> void keep(Map<String,T> mine,Map<String,T> hosts,java.util.function.Predicate<String> hidden) {
        mine.keySet().removeIf(k->hidden.test(owner(k)));
        for(var e:hosts.entrySet())if(hidden.test(owner(e.getKey())))mine.put(e.getKey(),e.getValue());
    }

    /** lists whose order means nothing, by what tells their entries apart */
    private static Map<String,Object> byName(Map<String,Object> root) {
        for(String k:new String[]{"techs","resolvedEvents","civilizations"}){
            var out=new java.util.TreeMap<String,Object>();
            for(Object x:ModJson.getArray(root,k))out.put(String.valueOf(x),true);
            root.put(k,out);
        }
        for(String k:new String[]{"craft","fields"}){
            var out=new java.util.TreeMap<String,Object>();
            for(Object x:ModJson.getArray(root,k))if(x instanceof Map<?,?> m)out.put(k.equals("craft")?String.valueOf(m.get("instance")):m.get("system")+"|"+m.get("id"),x);
            root.put(k,out);
        }
        root.remove("home");
        return root;
    }
    private static Map<String,Object> listed(Map<String,Object> root) {
        for(String k:new String[]{"techs","resolvedEvents","civilizations"})root.put(k,new java.util.ArrayList<Object>(ModJson.getObject(root,k).keySet()));
        for(String k:new String[]{"craft","fields"})root.put(k,new java.util.ArrayList<Object>(ModJson.getObject(root,k).values()));
        return root;
    }

    /** what turns one state ({@link #toJson}) into another, or "{}": stores as differences, the rest as it is now */
    public static String changes(String before,String after) {
        return ModJson.stringify(changed(byName(ModJson.parseObject(before)),byName(ModJson.parseObject(after)),false));
    }
    @SuppressWarnings("unchecked")
    private static Map<String,Object> changed(Map<String,Object> a,Map<String,Object> b,boolean stores) {
        var set=new LinkedHashMap<String,Object>();
        var add=new LinkedHashMap<String,Object>();
        var in=new LinkedHashMap<String,Object>();
        var gone=new java.util.ArrayList<Object>();
        for(var e:b.entrySet()){
            Object x=a.get(e.getKey()),y=e.getValue();
            if(y.equals(x))continue;
            if(stores&&y instanceof Number n)add.put(e.getKey(),n.doubleValue()-(x instanceof Number m?m.doubleValue():0));
            else if(y instanceof Map<?,?> n&&(x instanceof Map<?,?>||x==null)){
                var c=changed(x==null?Map.of():(Map<String,Object>)x,(Map<String,Object>)n,e.getKey().equals("resources"));
                if(!c.isEmpty())in.put(e.getKey(),c);
            }else set.put(e.getKey(),y);
        }
        for(String k:a.keySet())if(!b.containsKey(k))gone.add(k);
        var out=new LinkedHashMap<String,Object>();
        if(!set.isEmpty())out.put("set",set);
        if(!add.isEmpty())out.put("add",add);
        if(!in.isEmpty())out.put("in",in);
        if(!gone.isEmpty())out.put("gone",gone);
        return out;
    }

    /** makes the changes of {@link #changes} here */
    public void change(String changes) {
        if(changes==null||changes.length()<=2)return;
        HomeState mine=home;
        var root=byName(ModJson.parseObject(toJson()));
        change(root,ModJson.parseObject(changes));
        adopt(fromJson(ModJson.stringify(listed(root))));
        home=mine;
    }
    @SuppressWarnings("unchecked")
    private static void change(Map<String,Object> to,Map<String,Object> c) {
        to.putAll(ModJson.getObject(c,"set"));
        for(var e:ModJson.getObject(c,"add").entrySet())if(e.getValue() instanceof Number n)
            to.put(e.getKey(),Math.max(0,(to.get(e.getKey()) instanceof Number m?m.doubleValue():0)+n.doubleValue()));
        for(var e:ModJson.getObject(c,"in").entrySet()){
            var inner=new LinkedHashMap<String,Object>();
            if(to.get(e.getKey()) instanceof Map<?,?> m)inner.putAll((Map<String,Object>)m);
            change(inner,(Map<String,Object>)e.getValue());
            to.put(e.getKey(),inner);
        }
        for(Object k:ModJson.getArray(c,"gone"))to.remove(String.valueOf(k));
    }

    /** takes over everything another state (a save, or the host's) holds */
    public void load(String json) { adopt(fromJson(json)); }

    /** takes over everything another state holds; that one isn't used any more */
    public void adopt(ModCivState from) {
        customResources.clear();
        customResources.putAll(from.customResources);
        craft.clear();craft.addAll(from.craft);
        buildings.clear();buildings.putAll(from.buildings);
        placed.clear();placed.putAll(from.placed);
        home=from.home;
        overrideGrants.clear();overrideGrants.putAll(from.overrideGrants);
        startApplied.clear();startApplied.putAll(from.startApplied);
        metadata.clear();metadata.putAll(from.metadata);
        colonyRates.clear();colonyRates.putAll(from.colonyRates);
        systemNames.clear();systemNames.putAll(from.systemNames);
        fields.clear();fields.putAll(from.fields);
        plans.clear();plans.putAll(from.plans);
        streams.clear();streams.putAll(from.streams);
        schemas.clear();schemas.putAll(from.schemas);
        gameMode=from.gameMode;modeResult=from.modeResult;
        quests.clear();quests.putAll(from.quests);
        eventDays.clear();eventDays.putAll(from.eventDays);
        civilizations.clear();civilizations.addAll(from.civilizations);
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
