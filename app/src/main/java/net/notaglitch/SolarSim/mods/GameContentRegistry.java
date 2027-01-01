package net.notaglitch.SolarSim.mods;

import net.notaglitch.solarsim.api.ModId;
import net.notaglitch.solarsim.api.registry.ContentRegistries;
import net.notaglitch.solarsim.api.registry.CraftDef;
import net.notaglitch.solarsim.api.registry.LoreDef;
import net.notaglitch.solarsim.api.registry.RandomEventDef;
import net.notaglitch.solarsim.api.registry.Registry;
import net.notaglitch.solarsim.api.registry.RegistryJsonLoader;
import net.notaglitch.solarsim.api.registry.ResourceTypeDef;
import net.notaglitch.solarsim.api.registry.RuleDef;
import net.notaglitch.solarsim.api.registry.SpeciesDef;
import net.notaglitch.solarsim.api.registry.TechDef;
import net.notaglitch.solarsim.api.registry.VanillaIds;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.nio.charset.StandardCharsets;
import java.util.Collection;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.zip.ZipEntry;
import java.util.zip.ZipInputStream;

/** Central runtime registry holding vanilla SolarSim entries plus all active mod-registered content. */
public final class GameContentRegistry implements ContentRegistries {
    private static final class SimpleRegistry<T> implements Registry<T> {
        private final Map<ModId, T> map = Collections.synchronizedMap(new LinkedHashMap<>());

        @Override public void register(ModId id, T entry) {
            if (id == null || entry == null) throw new IllegalArgumentException("Missing registry entry");
            if (map.putIfAbsent(id, entry) != null) throw new IllegalArgumentException("Duplicate registry ID: " + id);
        }
        @Override public Optional<T> get(ModId id) { return Optional.ofNullable(map.get(id)); }
        @Override public boolean contains(ModId id) { return map.containsKey(id); }
        @Override public Set<ModId> ids() { synchronized (map) { return Set.copyOf(map.keySet()); } }
        @Override public Collection<T> all() { synchronized (map) { return java.util.List.copyOf(map.values()); } }
        void clearMod(String namespace) {
            synchronized (map) {
                map.entrySet().removeIf(e -> namespace.equals(e.getKey().namespace()));
            }
        }
    }

    private final SimpleRegistry<ResourceTypeDef> resources = new SimpleRegistry<>();
    private final SimpleRegistry<TechDef> techs = new SimpleRegistry<>();
    private final SimpleRegistry<CraftDef> craft = new SimpleRegistry<>();
    private final Map<ModId,Double> craftAttack=Collections.synchronizedMap(new LinkedHashMap<>());
    /** the look or sound a mod gives something */
    public record OwnedVisual(String owner, net.notaglitch.solarsim.api.asset.VisualDef def) {}
    private final Map<String, java.util.List<OwnedVisual>> visuals = new java.util.concurrent.ConcurrentHashMap<>();
    /** every mod's look for something, the one loaded last first */
    public java.util.List<OwnedVisual> visuals(net.notaglitch.solarsim.api.asset.VisualDef.Kind kind, ModId target) {
        return visuals.isEmpty() || target == null ? java.util.List.of() : visuals.getOrDefault(kind.name() + " " + target, java.util.List.of());
    }
    private void addVisual(String owner, net.notaglitch.solarsim.api.asset.VisualDef d) {
        String key = d.kind().name() + " " + d.target();
        var all = new java.util.ArrayList<OwnedVisual>();
        all.add(new OwnedVisual(owner, d));
        all.addAll(visuals.getOrDefault(key, java.util.List.of()));
        visuals.put(key, java.util.List.copyOf(all));
    }
    private void removeVisuals(String owner) {
        for (String key : new java.util.ArrayList<>(visuals.keySet())) {
            var left = new java.util.ArrayList<OwnedVisual>();
            for (OwnedVisual v : visuals.get(key)) if (!owner.equals(v.owner())) left.add(v);
            if (left.isEmpty()) visuals.remove(key); else visuals.put(key, java.util.List.copyOf(left));
        }
    }
    /** by mod: the galaxy its technologies have in the atlas */
    private final Map<String, net.notaglitch.solarsim.api.registry.ResearchGalaxyDef> researchGalaxies = new java.util.concurrent.ConcurrentHashMap<>();
    public net.notaglitch.solarsim.api.registry.ResearchGalaxyDef researchGalaxy(String modId) { return researchGalaxies.get(modId); }
    public double craftAttack(ModId id){return craftAttack.getOrDefault(id,0.0);}
    private final SimpleRegistry<SpeciesDef> species = new SimpleRegistry<>();
    private final SimpleRegistry<RandomEventDef> events = new SimpleRegistry<>();
    private final SimpleRegistry<LoreDef> lore = new SimpleRegistry<>();
    private final SimpleRegistry<RuleDef> rules = new SimpleRegistry<>();
    private final SimpleRegistry<net.notaglitch.solarsim.api.registry.GameModeDef> gameModes = new SimpleRegistry<>();
    private final SimpleRegistry<net.notaglitch.solarsim.api.registry.WorldGenDef> worldGen = new SimpleRegistry<>();
    private final SimpleRegistry<net.notaglitch.solarsim.api.registry.RoleDef> roles = new SimpleRegistry<>();
    private final SimpleRegistry<net.notaglitch.solarsim.api.registry.CivilizationDef> civilizations = new SimpleRegistry<>();
    private final SimpleRegistry<net.notaglitch.solarsim.api.registry.NativeDef> natives = new SimpleRegistry<>();
    private final SimpleRegistry<net.notaglitch.solarsim.api.registry.QuestDef> quests = new SimpleRegistry<>();

    /** A building mods add to settled worlds, from data/buildings/. Not in the SDK's Java API yet. */
    public record BuildingDef(ModId id,String name,String description,Map<ModId,Double> buildCosts,Map<ModId,Double> dailyUpkeep,
                              Map<ModId,Double> dailyProduction,ModId requiredTech,int maxLevel,
                              /** how it is put on the planet map, or null for one without a place of its own */
                              net.notaglitch.solarsim.api.registry.MapRules map) {
        public BuildingDef(ModId id,String name,String description,Map<ModId,Double> buildCosts,Map<ModId,Double> dailyUpkeep,
                           Map<ModId,Double> dailyProduction,ModId requiredTech,int maxLevel) {
            this(id,name,description,buildCosts,dailyUpkeep,dailyProduction,requiredTech,maxLevel,null);
        }
    }
    private final SimpleRegistry<net.notaglitch.solarsim.api.registry.AgeDef> ages = new SimpleRegistry<>();
    @Override public Registry<net.notaglitch.solarsim.api.registry.AgeDef> ages() { return ages; }
    private final SimpleRegistry<net.notaglitch.solarsim.api.registry.ChoiceDef> choices = new SimpleRegistry<>();
    @Override public Registry<net.notaglitch.solarsim.api.registry.ChoiceDef> choices() { return choices; }
    private final SimpleRegistry<net.notaglitch.solarsim.api.registry.PersonDef> people = new SimpleRegistry<>();
    @Override public Registry<net.notaglitch.solarsim.api.registry.PersonDef> people() { return people; }
    /** by mod: how the atlas shows its technologies */
    private final Map<String, net.notaglitch.solarsim.api.registry.AtlasDef> atlases = new java.util.concurrent.ConcurrentHashMap<>();
    public net.notaglitch.solarsim.api.registry.AtlasDef atlas(String modId) { return atlases.get(modId); }
    private final SimpleRegistry<BuildingDef> buildings = new SimpleRegistry<>();
    public Registry<BuildingDef> buildings() { return buildings; }
    private static BuildingDef parseBuilding(String json,String modId) {
        var o=net.notaglitch.solarsim.api.json.ModJson.parseObject(json);
        // a building reads like a craft that stays on the ground
        CraftDef c=RegistryJsonLoader.parseCraft(json,modId);
        if(!modId.equals(c.id().namespace()))throw new IllegalArgumentException("Foreign namespace: "+c.id());
        double max=net.notaglitch.solarsim.api.json.ModJson.getDouble(o,"maxLevel",1);
        if(!(max>=1&&max<=20)||max!=Math.rint(max))throw new IllegalArgumentException("Invalid building level limit: "+c.id());
        for(var amounts:java.util.List.of(c.buildCosts(),c.dailyUpkeep(),c.dailyProduction()))for(var e:amounts.entrySet())
            if(!Double.isFinite(e.getValue())||e.getValue()<0||e.getValue()>1e9)throw new IllegalArgumentException("Invalid building amount: "+c.id());
        return new BuildingDef(c.id(),c.name(),c.description(),c.buildCosts(),c.dailyUpkeep(),c.dailyProduction(),c.requiredTech(),(int)max,
            RegistryJsonLoader.parseMapRules(o,modId));
    }

    /** Explicit owner-granted patches to vanilla base costs. Mod contexts receive no approval capability. */
    private record CostProposal(String owner,ModId target,Map<ModId,Double> costs,String fingerprint) {}
    public record OverrideProposal(String key,String owner,String fingerprint,String description) {}
    private record TechCostProposal(String owner,ModId target,double cost,String fingerprint) {}
    private final Map<String,TechCostProposal> techCostProposals=new LinkedHashMap<>();
    /** Internal registry for engine properties which do not yet have a public SDK definition. */
    public record NumericProperty(String category,ModId target,String field,double base,double min,double max) {}
    private record NumericProposal(String owner,String key,Map<String,Double> values,java.util.List<ModId> requires,String fingerprint) {}
    private final Map<String,NumericProperty> numericProperties=new LinkedHashMap<>();
    private final Map<String,NumericProposal> numericProposals=new LinkedHashMap<>();
    /** lets gameplay skip the lookup entirely while no mod proposes a property */
    private volatile boolean anyNumeric;
    public boolean hasNumericProposals(){return anyNumeric;}
    /** changes whenever the effective numbers for this state might: proposals came or went, or approvals changed */
    public synchronized int overrideStamp(ModCivState state){
        return anyNumeric?31*numericProposals.hashCode()+permissionState(state).overrideGrants.hashCode():0;
    }
    /** what a VS host has approved, while playing in its galaxy: it stands in for this player's own approvals */
    private ModCivState sessionPolicy;
    public synchronized void loadSessionPolicy(String json){sessionPolicy=ModCivState.fromJson(json);}
    public synchronized void clearSessionPolicy(){sessionPolicy=null;}
    /** the approvals in force for this state, for the players of a VS galaxy */
    public synchronized String policyJson(ModCivState state){
        var out=new ModCivState();out.overrideGrants.putAll(new java.util.TreeMap<>(permissionState(state).overrideGrants));return out.toJson();
    }
    private static final Set<String> NUMERIC_CATEGORIES=Set.of("building","resource","species","economy",
        "spacecraft","payload","operation","warship","diplomacy","npc","technology","vessel","hull","weapon","start");
    /** the category a data/overrides/&lt;category&gt;/ file belongs to, or null */
    private static String numericCategory(String name){
        String prefix="data/overrides/";
        if(!name.startsWith(prefix))return null;
        int end=name.indexOf('/',prefix.length());
        String category=end<0?"":name.substring(prefix.length(),end);
        return NUMERIC_CATEGORIES.contains(category)?category:null;
    }
    private static String numericKey(String category,ModId target){return category+"|"+target;}
    private static String propertyKey(String category,ModId target,String field){return numericKey(category,target)+"|"+field;}
    public synchronized void declareNumericProperty(String category,ModId target,String field,double base,double min,double max){
        if(!VanillaIds.NAMESPACE.equals(target.namespace())||!Double.isFinite(base)||base<min||base>max||min>max)
            throw new IllegalArgumentException("Invalid property definition");
        var p=new NumericProperty(category,target,field,base,min,max);
        if(numericProperties.putIfAbsent(propertyKey(category,target,field),p)!=null)throw new IllegalArgumentException("Duplicate property");
    }
    public synchronized java.util.List<NumericProperty> numericProperties(){return java.util.List.copyOf(numericProperties.values());}
    private synchronized void readNumericProposal(String category,String owner,String json){
        var root=net.notaglitch.solarsim.api.json.ModJson.parseObject(json);
        var target=ModId.of(net.notaglitch.solarsim.api.json.ModJson.getString(root,"target",""));
        var fields=net.notaglitch.solarsim.api.json.ModJson.getObject(root,"properties");
        var values=new LinkedHashMap<String,Double>();
        java.util.List<ModId> requires=null;
        for(var entry:fields.entrySet()){
            if(category.equals("technology")&&entry.getKey().equals("requires")){
                requires=readRequirements(target,entry.getValue());continue;
            }
            var property=numericProperties.get(propertyKey(category,target,entry.getKey()));
            if(property==null||!(entry.getValue() instanceof Number n)||!Double.isFinite(n.doubleValue())||n.doubleValue()<property.min()||n.doubleValue()>property.max())
                throw new IllegalArgumentException("Invalid "+category+" property "+target+"/"+entry.getKey());
            values.put(entry.getKey(),n.doubleValue());
        }
        if(values.isEmpty()&&requires==null)throw new IllegalArgumentException("Empty property override");
        String key=numericKey(category,target);
        if(numericProposals.putIfAbsent(owner+"|"+key,new NumericProposal(owner,key,Map.copyOf(values),requires,fingerprint(json)))!=null)
            throw new IllegalArgumentException("Duplicate property override");
        anyNumeric=true;
    }
    /** the technologies an override asks for first: vanilla ones the target could ever wait for */
    private static java.util.List<ModId> readRequirements(ModId target,Object value){
        if(!(value instanceof java.util.List<?> list)||list.size()>16)throw new IllegalArgumentException("Invalid prerequisites for "+target);
        var out=new java.util.ArrayList<ModId>();
        for(Object o:list){
            if(!(o instanceof String s))throw new IllegalArgumentException("Invalid prerequisites for "+target);
            var id=ModId.of(s);
            if(out.contains(id)||!net.notaglitch.SolarSim.VanillaContent.canRequire(target,id))throw new IllegalArgumentException("Invalid prerequisite "+id+" for "+target);
            out.add(id);
        }
        return java.util.List.copyOf(out);
    }
    /** the approved prerequisites of a vanilla technology, or null for the game's own */
    public synchronized java.util.List<ModId> effectiveRequirements(ModId target,ModCivState state){
        String key=numericKey("technology",target),token=permissionState(state).overrideGrants.get(key);
        if(token!=null)for(var p:numericProposals.values())if(p.key().equals(key)&&grantToken(p.owner(),p.fingerprint()).equals(token))return p.requires();
        return null;
    }
    public synchronized double effectiveNumeric(String category,ModId target,String field,ModCivState state,double fallback){
        var property=numericProperties.get(propertyKey(category,target,field));
        if(property==null)return fallback;
        String key=numericKey(category,target),token=permissionState(state).overrideGrants.get(key);
        if(token!=null)for(var p:numericProposals.values())if(p.key().equals(key)&&grantToken(p.owner(),p.fingerprint()).equals(token))
            return p.values().getOrDefault(field,property.base());
        return property.base();
    }
    /** a mod's own version of one of the game's calculations (SimulationSystem), waiting for or holding the owner's approval */
    public record SystemProposal(String owner,String system,int revision,String title,String description,Object replacement,String fingerprint){
        String key(){return "system|"+system;}
    }
    private final java.util.List<SystemProposal> systemProposals=new SharedList<>();
    public synchronized void proposeSystem(SystemProposal p){
        if(!p.fingerprint().matches("[0-9a-f]{64}"))throw new IllegalArgumentException("Bad fingerprint");
        for(var o:systemProposals)if(o.owner().equals(p.owner())&&o.system().equals(p.system()))throw new IllegalArgumentException("Already replacing "+p.system());
        systemProposals.add(p);
    }
    /** the approved replacements, by system */
    public Map<String,SystemProposal> effectiveSystems(ModCivState state){
        if(systemProposals.isEmpty())return Map.of();
        synchronized(this){
            var out=new LinkedHashMap<String,SystemProposal>();var grants=permissionState(state).overrideGrants;
            for(var p:systemProposals)if(grantToken(p.owner(),p.fingerprint()).equals(grants.get(p.key())))out.put(p.system(),p);
            return out;
        }
    }
    private static String fingerprint(String json){
        try{byte[] bytes=java.security.MessageDigest.getInstance("SHA-256").digest(json.getBytes(StandardCharsets.UTF_8));StringBuilder out=new StringBuilder(64);for(byte b:bytes){out.append(Character.forDigit((b>>>4)&15,16));out.append(Character.forDigit(b&15,16));}return out.toString();}
        catch(java.security.NoSuchAlgorithmException e){throw new IllegalStateException(e);}
    }
    private static String grantToken(String owner,String fingerprint){return owner+"|"+fingerprint;}
    public synchronized java.util.List<OverrideProposal> overrideProposals(){
        var out=new java.util.ArrayList<OverrideProposal>();
        for(var p:costProposals.values())out.add(new OverrideProposal("craft_cost|"+p.target(),p.owner(),p.fingerprint(),"Build costs: "+p.costs()));
        for(var p:techCostProposals.values())out.add(new OverrideProposal("tech_cost|"+p.target(),p.owner(),p.fingerprint(),"Science cost: "+p.cost()));
        for(var p:numericProposals.values())out.add(new OverrideProposal(p.key(),p.owner(),p.fingerprint(),"Properties: "+p.values()+(p.requires()==null?"":"; requires: "+p.requires())));
        for(var p:systemProposals)out.add(new OverrideProposal(p.key(),p.owner(),p.fingerprint(),p.title()+": "+p.description()));
        return java.util.List.copyOf(out);
    }
    /** Dedicated hosts choose a single trusted policy rather than honoring individual save grants. */
    private ModCivState serverPolicy;
    public synchronized void loadServerOverridePolicy(String json){serverPolicy=ModCivState.fromJson(json);}
    public synchronized String serverOverridePolicyJson(){if(serverPolicy==null)throw new IllegalStateException("No server policy");return serverPolicy.toJson();}
    private ModCivState permissionState(ModCivState state){return serverPolicy!=null?serverPolicy:sessionPolicy!=null?sessionPolicy:state;}
    public synchronized Map<String,String> overrideGrants(ModCivState state){return Map.copyOf(permissionState(state).overrideGrants);}
    public synchronized boolean approveServerOverride(OverrideProposal proposal){return serverPolicy!=null&&grant(serverPolicy,proposal);}
    public synchronized boolean revokeServerOverride(String key){return serverPolicy!=null&&serverPolicy.overrideGrants.remove(key)!=null;}
    public synchronized Map<String,String> serverOverrideGrants(){return serverPolicy==null?Map.of():Map.copyOf(serverPolicy.overrideGrants);}
    public synchronized boolean approveOverride(ModCivState state,OverrideProposal proposal){
        return serverPolicy==null&&sessionPolicy==null&&grant(state,proposal);
    }
    private boolean grant(ModCivState state,OverrideProposal proposal){
        if(state.overrideGrants.size()>=1024||state.overrideGrants.containsKey(proposal.key())||!overrideProposals().contains(proposal))return false;
        state.overrideGrants.put(proposal.key(),grantToken(proposal.owner(),proposal.fingerprint()));return true;
    }
    public synchronized boolean revokeOverride(ModCivState state,String key){return serverPolicy==null&&sessionPolicy==null&&state.overrideGrants.remove(key)!=null;}
    public synchronized boolean isApproved(ModCivState state,OverrideProposal proposal){return grantToken(proposal.owner(),proposal.fingerprint()).equals(permissionState(state).overrideGrants.get(proposal.key()));}
    private synchronized void readTechCostProposal(String owner,String json){
        var root=net.notaglitch.solarsim.api.json.ModJson.parseObject(json);
        var target=ModId.of(net.notaglitch.solarsim.api.json.ModJson.getString(root,"target",""));
        if(!VanillaIds.NAMESPACE.equals(target.namespace())||!techs.contains(target))throw new IllegalArgumentException("Unknown vanilla technology target");
        if(!(root.get("scienceCost") instanceof Number n)||!Double.isFinite(n.doubleValue())||n.doubleValue()<0||n.doubleValue()>1e9)throw new IllegalArgumentException("Invalid science cost");
        if(techCostProposals.putIfAbsent(owner+"|"+target,new TechCostProposal(owner,target,n.doubleValue(),fingerprint(json)))!=null)throw new IllegalArgumentException("Duplicate tech cost override");
    }
    public synchronized double effectiveTechScienceCost(ModId id,ModCivState state,double vanilla){
        String token=permissionState(state).overrideGrants.get("tech_cost|"+id);
        for(var p:techCostProposals.values())if(p.target().equals(id)&&grantToken(p.owner(),p.fingerprint()).equals(token))return p.cost();
        return vanilla;
    }
    public synchronized Map<ModId,Double> effectiveCraftCosts(ModId id,ModCivState state){
        var d=craft.get(id).orElse(null);if(d==null)return Map.of();
        String token=permissionState(state).overrideGrants.get("craft_cost|"+id);
        for(var p:costProposals.values())if(p.target().equals(id)&&grantToken(p.owner(),p.fingerprint()).equals(token)){
            var out=new LinkedHashMap<>(d.buildCosts());out.putAll(p.costs());return Map.copyOf(out);
        }
        return d.buildCosts();
    }
    private final Map<String,CostProposal> costProposals=new LinkedHashMap<>();
    private final Map<ModId,CostProposal> approvedCosts=new LinkedHashMap<>();
    private static final Set<ModId> VANILLA_COST_KEYS=Set.of(VanillaIds.RES_CREDITS,VanillaIds.RES_FOOD,
        VanillaIds.RES_STRUCTURALS,VanillaIds.RES_VOLATILES,VanillaIds.RES_EXOTICS);
    private synchronized void readCostProposal(String owner,String json) {
        var root=net.notaglitch.solarsim.api.json.ModJson.parseObject(json);
        var target=ModId.of(net.notaglitch.solarsim.api.json.ModJson.getString(root,"target",""));
        if(!VanillaIds.NAMESPACE.equals(target.namespace())||!craft.contains(target))
            throw new IllegalArgumentException("Unknown vanilla craft target");
        var values=net.notaglitch.solarsim.api.json.ModJson.getObject(root,"buildCosts");
        Map<ModId,Double> costs=new LinkedHashMap<>();
        for(var e:values.entrySet()){
            var id=ModId.of(e.getKey());
            if(!VANILLA_COST_KEYS.contains(id)||!(e.getValue() instanceof Number n)||!Double.isFinite(n.doubleValue())||n.doubleValue()<0||n.doubleValue()>1e9)
                throw new IllegalArgumentException("Invalid base cost for "+id);
            costs.put(id,n.doubleValue());
        }
        if(costs.isEmpty())throw new IllegalArgumentException("Empty cost override");
        var proposal=new CostProposal(owner,target,Map.copyOf(costs),fingerprint(json));
        if(costProposals.putIfAbsent(owner+"|"+target,proposal)!=null)throw new IllegalArgumentException("Duplicate override proposal");
    }
    public synchronized Set<ModId> proposedCraftCosts(String owner){
        var out=new java.util.LinkedHashSet<ModId>();
        for(var p:costProposals.values())if(p.owner().equals(owner))out.add(p.target());
        return Set.copyOf(out);
    }
    /** Trusted game/owner control only. A second owner cannot silently replace the active patch. */
    public synchronized boolean approveCraftCosts(String owner,ModId target){
        var p=costProposals.get(owner+"|"+target);
        if(p==null||approvedCosts.containsKey(target))return false;
        approvedCosts.put(target,p);return true;
    }
    public synchronized void revokeCraftCosts(String owner,ModId target){
        var p=approvedCosts.get(target);if(p!=null&&p.owner().equals(owner))approvedCosts.remove(target);
    }
    public synchronized Map<ModId,Double> effectiveCraftCosts(ModId id){
        var d=craft.get(id).orElse(null);
        if(d==null)return Map.of();
        var patch=approvedCosts.get(id);
        if(patch==null)return d.buildCosts();
        var out=new LinkedHashMap<>(d.buildCosts());out.putAll(patch.costs());return Map.copyOf(out);
    }

    public GameContentRegistry() {
        registerVanillaDefaults();
    }

    private void registerVanillaDefaults() {
        net.notaglitch.SolarSim.VanillaContent.register(this);
        net.notaglitch.SolarSim.VanillaContent.registerNumericProperties(this);
        resources.register(VanillaIds.RES_CREDITS, new ResourceTypeDef(VanillaIds.RES_CREDITS, "Credits", "CR", 0xFFFFD166, null, 0, 1, true, 0));
        resources.register(VanillaIds.RES_FOOD, new ResourceTypeDef(VanillaIds.RES_FOOD, "Food", "FOOD", 0xFF8BE38B, null, 0, 1, true, 0));
        resources.register(VanillaIds.RES_STRUCTURALS, new ResourceTypeDef(VanillaIds.RES_STRUCTURALS, "Structurals", "STRUCT", 0xFFB8C4D6, null, 0, 1, true, 0));
        resources.register(VanillaIds.RES_VOLATILES, new ResourceTypeDef(VanillaIds.RES_VOLATILES, "Volatiles", "VOLAT", 0xFFFF9B5A, null, 0, 1, true, 0));
        resources.register(VanillaIds.RES_EXOTICS, new ResourceTypeDef(VanillaIds.RES_EXOTICS, "Exotics", "EXO", 0xFFD58BFF, null, 0, 1, true, 0));
        resources.register(VanillaIds.RES_SCIENCE, new ResourceTypeDef(VanillaIds.RES_SCIENCE, "Science", "SCI", 0xFF66C8FF, null, 0, 1, true, 0));

        species.register(VanillaIds.SP_AQUATIC, new SpeciesDef(VanillaIds.SP_AQUATIC, "Aquatic", "Live in the seas.", 1.0, 0.1, 0.1, Map.of(), Map.of(), Map.of(), 0xFF42D6FF));
        species.register(VanillaIds.SP_TERRESTRIAL, new SpeciesDef(VanillaIds.SP_TERRESTRIAL, "Terrestrial", "Live on land.", 0.05, 1.0, 0.25, Map.of(), Map.of(), Map.of(), 0xFF8BE38B));
        species.register(VanillaIds.SP_ROBOTIC, new SpeciesDef(VanillaIds.SP_ROBOTIC, "Robotic", "Machines that live on bare rock.", 0.0, 0.4, 1.0, Map.of(), Map.of(), Map.of(), 0xFFC6FF4D));
    }

    /** Loads all declarative {@code data/{resources,techs,craft,species,events,lore}/*.json} files from an archive. */
    /** by mod: its scripts, by path */
    private final Map<String, Map<String, String>> scripts = new java.util.concurrent.ConcurrentHashMap<>();
    public Map<String, String> scripts(String modId) { return scripts.getOrDefault(modId, Map.of()); }

    public void loadDataFromArchive(String modId, byte[] archiveBytes) {
        if (VanillaIds.NAMESPACE.equals(modId)) throw new IllegalArgumentException("Reserved mod namespace");
        try (ZipInputStream zis = new ZipInputStream(new ByteArrayInputStream(archiveBytes))) {
            ZipEntry entry;
            while ((entry = zis.getNextEntry()) != null) {
                if (entry.isDirectory()) continue;
                String name = entry.getName().replace('\\', '/');
                boolean script = net.notaglitch.solarsim.api.script.Script.isScript(name);
                if (!script && (!name.startsWith("data/") || !name.endsWith(".json"))) continue;
                ByteArrayOutputStream baos = new ByteArrayOutputStream();
                byte[] buf = new byte[4096];
                int n;
                while ((n = zis.read(buf)) >= 0) baos.write(buf, 0, n);
                String json = baos.toString(StandardCharsets.UTF_8);
                if (script) {
                    scripts.computeIfAbsent(modId, k -> new java.util.TreeMap<>()).put(name, json);
                } else if (name.startsWith("data/overrides/craft/")) {
                    readCostProposal(modId,json);
                } else if (name.startsWith("data/overrides/tech/")) {
                    readTechCostProposal(modId,json);
                } else if (numericCategory(name) != null) {
                    readNumericProposal(numericCategory(name),modId,json);
                } else if (name.startsWith("data/visuals/")) {
                    for (var visual : net.notaglitch.solarsim.api.asset.VisualDef.parse(json, modId)) addVisual(modId, visual);
                } else if (name.startsWith("data/resources/")) {
                    ResourceTypeDef r = RegistryJsonLoader.parseResource(json, modId);
                    if (!modId.equals(r.id().namespace())) throw new IllegalArgumentException("Foreign namespace: " + r.id());
                    resources.register(r.id(), r);
                } else if (name.startsWith("data/techs/")) {
                    TechDef t = RegistryJsonLoader.parseTech(json, modId);
                    if (!modId.equals(t.id().namespace())) throw new IllegalArgumentException("Foreign namespace: " + t.id());
                    techs.register(t.id(), t);
                } else if (name.startsWith("data/craft/")) {
                    CraftDef c = RegistryJsonLoader.parseCraft(json, modId);
                    if (!modId.equals(c.id().namespace())) throw new IllegalArgumentException("Foreign namespace: " + c.id());
                    var combat=net.notaglitch.solarsim.api.json.ModJson.getObject(net.notaglitch.solarsim.api.json.ModJson.parseObject(json),"combat");
                    double attack=net.notaglitch.solarsim.api.json.ModJson.getDouble(combat,"attackPower",0);
                    if(!Double.isFinite(attack)||attack<0||attack>1000)throw new IllegalArgumentException("Invalid craft attack power: "+c.id());
                    craft.register(c.id(), c);
                    craftAttack.put(c.id(),attack);
                } else if (name.startsWith("data/buildings/")) {
                    BuildingDef b = parseBuilding(json, modId);
                    buildings.register(b.id(), b);
                } else if (name.startsWith("data/species/")) {
                    SpeciesDef s = RegistryJsonLoader.parseSpecies(json, modId);
                    if (!modId.equals(s.id().namespace())) throw new IllegalArgumentException("Foreign namespace: " + s.id());
                    species.register(s.id(), s);
                } else if (name.startsWith("data/events/")) {
                    RandomEventDef ev = RegistryJsonLoader.parseRandomEvent(json, modId);
                    if (!modId.equals(ev.id().namespace())) throw new IllegalArgumentException("Foreign namespace: " + ev.id());
                    events.register(ev.id(), ev);
                } else if (name.startsWith("data/lore/")) {
                    LoreDef l = RegistryJsonLoader.parseLore(json, modId);
                    if (!modId.equals(l.id().namespace())) throw new IllegalArgumentException("Foreign namespace: " + l.id());
                    lore.register(l.id(), l);
                } else if (name.startsWith("data/rules/")) {
                    RuleDef rule = RegistryJsonLoader.parseRule(json, modId);
                    if (!modId.equals(rule.id().namespace())) throw new IllegalArgumentException("Foreign namespace: " + rule.id());
                    rules.register(rule.id(), rule);
                } else if (name.startsWith("data/gamemodes/")) {
                    var mode = RegistryJsonLoader.parseGameMode(json, modId);
                    if (!modId.equals(mode.id().namespace())) throw new IllegalArgumentException("Foreign namespace: " + mode.id());
                    gameModes.register(mode.id(), mode);
                } else if (name.startsWith("data/worldgen/")) {
                    var d = RegistryJsonLoader.parseWorldGen(json, modId);
                    if (!modId.equals(d.id().namespace())) throw new IllegalArgumentException("Foreign namespace: " + d.id());
                    worldGen.register(d.id(), d);
                } else if (name.startsWith("data/roles/")) {
                    var d = RegistryJsonLoader.parseRole(json, modId);
                    if (!modId.equals(d.id().namespace())) throw new IllegalArgumentException("Foreign namespace: " + d.id());
                    roles.register(d.id(), d);
                } else if (name.startsWith("data/civilizations/")) {
                    var d = RegistryJsonLoader.parseCivilization(json, modId);
                    if (!modId.equals(d.id().namespace())) throw new IllegalArgumentException("Foreign namespace: " + d.id());
                    civilizations.register(d.id(), d);
                } else if (name.startsWith("data/natives/")) {
                    var d = RegistryJsonLoader.parseNative(json, modId);
                    if (!modId.equals(d.id().namespace())) throw new IllegalArgumentException("Foreign namespace: " + d.id());
                    natives.register(d.id(), d);
                } else if (name.startsWith("data/ages/")) {
                    var d = RegistryJsonLoader.parseAge(json, modId);
                    if (!modId.equals(d.id().namespace())) throw new IllegalArgumentException("Foreign namespace: " + d.id());
                    ages.register(d.id(), d);
                } else if (name.startsWith("data/choices/")) {
                    var d = RegistryJsonLoader.parseChoice(json, modId);
                    if (!modId.equals(d.id().namespace())) throw new IllegalArgumentException("Foreign namespace: " + d.id());
                    choices.register(d.id(), d);
                } else if (name.startsWith("data/people/")) {
                    var d = RegistryJsonLoader.parsePerson(json, modId);
                    if (!modId.equals(d.id().namespace())) throw new IllegalArgumentException("Foreign namespace: " + d.id());
                    for (var one : d.named()) if (one.look() != null && (!net.notaglitch.SolarSim.Looks.valid(one.look()) || net.notaglitch.SolarSim.Looks.mixed(one.look())))
                        throw new IllegalArgumentException("The look of " + one.name() + " can't be read: " + d.id());
                    people.register(d.id(), d);
                } else if (name.startsWith("data/atlas/")) {
                    var d = RegistryJsonLoader.parseAtlas(json, modId);
                    if (!modId.equals(d.id().namespace())) throw new IllegalArgumentException("Foreign namespace: " + d.id());
                    if (atlases.putIfAbsent(modId, d) != null) throw new IllegalArgumentException("A mod has one atlas: " + d.id());
                } else if (name.startsWith("data/research/")) {
                    var d = RegistryJsonLoader.parseResearchGalaxy(json, modId);
                    if (!modId.equals(d.id().namespace())) throw new IllegalArgumentException("Foreign namespace: " + d.id());
                    if (researchGalaxies.putIfAbsent(modId, d) != null) throw new IllegalArgumentException("A mod has one research galaxy: " + d.id());
                } else if (name.startsWith("data/quests/")) {
                    var d = RegistryJsonLoader.parseQuest(json, modId);
                    if (!modId.equals(d.id().namespace())) throw new IllegalArgumentException("Foreign namespace: " + d.id());
                    quests.register(d.id(), d);
                }
            }
            // whose looks a species or a native people has: read after all of them, in whatever order the files come
            for (SpeciesDef d : species.all()) if (modId.equals(d.id().namespace())) checkPeople(modId, d.people(), d.id());
            for (var d : natives.all()) if (modId.equals(d.id().namespace())) checkPeople(modId, d.people(), d.id());
        } catch (Exception failure) {
            removeMod(modId);
            throw new IllegalArgumentException("Invalid declarative data in " + modId + (failure.getMessage() == null ? "" : ": " + failure.getMessage()), failure);
        }
    }

    /** looks from the same mod must be there. Those of another mod may be missing: then they look like the game's own */
    private void checkPeople(String modId, ModId look, ModId of) {
        if (look != null && modId.equals(look.namespace()) && !people.contains(look))
            throw new IllegalArgumentException("No people " + look + " in data/people, which " + of + " asks for");
    }

    public void removeMod(String modId) {
        if (VanillaIds.NAMESPACE.equals(modId)) throw new IllegalArgumentException("Reserved namespace");
        synchronized(this){costProposals.values().removeIf(p->p.owner().equals(modId));approvedCosts.values().removeIf(p->p.owner().equals(modId));techCostProposals.values().removeIf(p->p.owner().equals(modId));numericProposals.values().removeIf(p->p.owner().equals(modId));anyNumeric=!numericProposals.isEmpty();}
        systemProposals.removeIf(p->p.owner().equals(modId));
        scripts.remove(modId);
        resources.clearMod(modId);
        techs.clearMod(modId);
        craft.clearMod(modId);
        buildings.clearMod(modId);
        synchronized(craftAttack){craftAttack.keySet().removeIf(id->modId.equals(id.namespace()));}
        species.clearMod(modId);
        events.clearMod(modId);
        lore.clearMod(modId);
        rules.clearMod(modId);
        gameModes.clearMod(modId);
        worldGen.clearMod(modId);
        roles.clearMod(modId);
        civilizations.clearMod(modId);
        natives.clearMod(modId);
        quests.clearMod(modId);
        ages.clearMod(modId);
        choices.clearMod(modId);
        people.clearMod(modId);
        atlases.remove(modId);
        researchGalaxies.remove(modId);
        removeVisuals(modId);
    }

    public void resetToVanilla() {
        synchronized(this){costProposals.clear();approvedCosts.clear();techCostProposals.clear();numericProposals.clear();anyNumeric=false;numericProperties.clear();}
        systemProposals.clear();
        resources.map.clear();
        techs.map.clear();
        craft.map.clear();
        buildings.map.clear();
        craftAttack.clear();
        species.map.clear();
        events.map.clear();
        lore.map.clear();
        rules.map.clear();
        gameModes.map.clear();
        worldGen.map.clear();
        roles.map.clear();
        civilizations.map.clear();
        natives.map.clear();
        quests.map.clear();
        ages.map.clear();
        choices.map.clear();
        people.map.clear();
        atlases.clear();
        researchGalaxies.clear();
        visuals.clear();
        registerVanillaDefaults();
    }

    public java.util.List<ResourceTypeDef> customResources() {
        java.util.List<ResourceTypeDef> out = new java.util.ArrayList<>();
        for (ResourceTypeDef r : resources.all()) {
            if (!VanillaIds.NAMESPACE.equals(r.id().namespace())) out.add(r);
        }
        return out;
    }

    private static <T> Registry<T> scopedRegistry(String owner,Registry<T> registry,java.util.function.Function<T,ModId> key) {
        return new Registry<T>() {
            public void register(ModId id,T entry) {
                if(id==null||entry==null||!owner.equals(id.namespace())||!id.equals(key.apply(entry)))
                    throw new IllegalArgumentException("Registry entry must belong to "+owner);
                registry.register(id,entry);
            }
            public Optional<T> get(ModId id){return registry.get(id);}
            public boolean contains(ModId id){return registry.contains(id);}
            public Set<ModId> ids(){return registry.ids();}
            public Collection<T> all(){return registry.all();}
        };
    }
    public ContentRegistries scoped(String owner) {
        if(owner==null||VanillaIds.NAMESPACE.equals(owner))throw new IllegalArgumentException("Reserved namespace");
        return new ContentRegistries() {
            public Registry<ResourceTypeDef> resources(){return scopedRegistry(owner,resources,ResourceTypeDef::id);}
            public Registry<TechDef> techs(){return scopedRegistry(owner,techs,TechDef::id);}
            public Registry<CraftDef> craft(){return scopedRegistry(owner,craft,CraftDef::id);}
            public Registry<SpeciesDef> species(){return scopedRegistry(owner,species,SpeciesDef::id);}
            public Registry<RandomEventDef> events(){return scopedRegistry(owner,events,RandomEventDef::id);}
            public Registry<LoreDef> lore(){return scopedRegistry(owner,lore,LoreDef::id);}
            public Registry<RuleDef> rules(){return scopedRegistry(owner,rules,RuleDef::id);}
            public Registry<net.notaglitch.solarsim.api.registry.GameModeDef> gameModes(){return scopedRegistry(owner,gameModes,net.notaglitch.solarsim.api.registry.GameModeDef::id);}
            public Registry<net.notaglitch.solarsim.api.registry.WorldGenDef> worldGen(){return scopedRegistry(owner,worldGen,net.notaglitch.solarsim.api.registry.WorldGenDef::id);}
            public Registry<net.notaglitch.solarsim.api.registry.RoleDef> roles(){return scopedRegistry(owner,roles,net.notaglitch.solarsim.api.registry.RoleDef::id);}
            public Registry<net.notaglitch.solarsim.api.registry.CivilizationDef> civilizations(){return scopedRegistry(owner,civilizations,net.notaglitch.solarsim.api.registry.CivilizationDef::id);}
            public Registry<net.notaglitch.solarsim.api.registry.NativeDef> natives(){return scopedRegistry(owner,natives,net.notaglitch.solarsim.api.registry.NativeDef::id);}
            public Registry<net.notaglitch.solarsim.api.registry.PersonDef> people(){return scopedRegistry(owner,people,net.notaglitch.solarsim.api.registry.PersonDef::id);}
            public Registry<net.notaglitch.solarsim.api.registry.QuestDef> quests(){return scopedRegistry(owner,quests,net.notaglitch.solarsim.api.registry.QuestDef::id);}
        };
    }
    @Override public Registry<ResourceTypeDef> resources() { return resources; }
    @Override public Registry<TechDef> techs() { return techs; }
    @Override public Registry<CraftDef> craft() { return craft; }
    @Override public Registry<SpeciesDef> species() { return species; }
    @Override public Registry<RandomEventDef> events() { return events; }
    @Override public Registry<LoreDef> lore() { return lore; }
    @Override public Registry<RuleDef> rules() { return rules; }
    @Override public Registry<net.notaglitch.solarsim.api.registry.GameModeDef> gameModes() { return gameModes; }
    @Override public Registry<net.notaglitch.solarsim.api.registry.WorldGenDef> worldGen() { return worldGen; }
    @Override public Registry<net.notaglitch.solarsim.api.registry.RoleDef> roles() { return roles; }
    @Override public Registry<net.notaglitch.solarsim.api.registry.CivilizationDef> civilizations() { return civilizations; }
    @Override public Registry<net.notaglitch.solarsim.api.registry.NativeDef> natives() { return natives; }
    @Override public Registry<net.notaglitch.solarsim.api.registry.QuestDef> quests() { return quests; }
}
