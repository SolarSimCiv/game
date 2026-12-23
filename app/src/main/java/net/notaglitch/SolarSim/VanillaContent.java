package net.notaglitch.SolarSim;

import java.util.*;
import net.notaglitch.solarsim.api.ModId;
import net.notaglitch.solarsim.api.registry.*;

/** Exposes legacy content under stable IDs without changing ordinal save data or vanilla rules. */
public final class VanillaContent {
    private VanillaContent() {}
    private static final ModId[] BASE_RESOURCES={VanillaIds.RES_CREDITS,VanillaIds.RES_FOOD,VanillaIds.RES_STRUCTURALS,
        VanillaIds.RES_VOLATILES,VanillaIds.RES_EXOTICS};
    static double[] craftBaseCosts(Civ civ,int kind) {
        var mm=net.notaglitch.SolarSim.mods.ModManager.get();
        if(mm==null)return Civ.KIND_COST[kind].clone();
        var def=mm.registries().craft().get(ModId.of(ModWatch.craftId(kind))).orElse(null);
        if(def==null)return Civ.KIND_COST[kind].clone();
        double[] cost=new double[BASE_RESOURCES.length];
        var effective=mm.registries().effectiveCraftCosts(def.id(),civ.modState);
        for(int i=0;i<cost.length;i++)cost[i]=effective.getOrDefault(BASE_RESOURCES[i],0.0);
        return cost;
    }
    static double techScienceCost(Civ civ,Civ.Tech t){
        var mm=net.notaglitch.SolarSim.mods.ModManager.get();
        return mm==null?t.sci:mm.registries().effectiveTechScienceCost(ModId.of(ModWatch.techId(t.id)),civ.modState,t.sci);
    }
    private static final ModId[] ALL_RESOURCES={VanillaIds.RES_CREDITS,VanillaIds.RES_FOOD,VanillaIds.RES_STRUCTURALS,
        VanillaIds.RES_VOLATILES,VanillaIds.RES_EXOTICS,VanillaIds.RES_SCIENCE};
    private static final ModId[] SPECIES={VanillaIds.SP_AQUATIC,VanillaIds.SP_TERRESTRIAL,VanillaIds.SP_ROBOTIC};
    private static final String[] ZONES={"oceanFit","landFit","rockFit"};
    private static final String[] TYPES={"rocky","desert","ocean","terran","ice","lava","toxic","gas","ice_giant","comet","bio"};
    private static final ModId FARM=ModId.of("solarsim:farm"),MINE=ModId.of("solarsim:mine");
    public static void registerNumericProperties(net.notaglitch.SolarSim.mods.GameContentRegistry r){
        for(int s=0;s<SPECIES.length;s++){
            for(int z=0;z<ZONES.length;z++)r.declareNumericProperty("species",SPECIES[s],ZONES[z],Civ.ZONE_FIT[s][z],0,1);
            for(int t=0;t<TYPES.length;t++)r.declareNumericProperty("species",SPECIES[s],"world_"+TYPES[t],Civ.TYPE_FIT[s][t],0,1);
        }
        for(int i=0;i<ALL_RESOURCES.length;i++){
            r.declareNumericProperty("resource",ALL_RESOURCES[i],"colonyOutputMultiplier",1,0,100);
            if(i!=Civ.CR&&i!=Civ.SCI)r.declareNumericProperty("economy",ALL_RESOURCES[i],"tradeMultiplier",1,0.01,100);
        }
        for(ModId id:List.of(FARM,MINE)){
            boolean farm=id.equals(FARM);
            r.declareNumericProperty("building",id,"creditsPerLevel",farm?30:40,0,1e9);
            r.declareNumericProperty("building",id,"structuralsPerLevel",farm?25:45,0,1e9);
            r.declareNumericProperty("building",id,"outputMultiplier",1,0,100);
            r.declareNumericProperty("building",id,"upkeepMultiplier",1,0,100);
        }
        for(int k=1;k<Civ.K_MOD;k++){
            ModId id=ModId.of(ModWatch.craftId(k));
            r.declareNumericProperty("spacecraft",id,"upkeepPerDay",Civ.KIND_UPKEEP[k],0,1e6);
            r.declareNumericProperty("spacecraft",id,"launchMass",Civ.KIND_MASS[k],0.01,1000);
            if(Civ.KIND_TECH[k]>=0)r.declareNumericProperty("spacecraft",id,"requiresResearch",1,0,1);
            declareMaterials(r,"spacecraft",id,Civ.KIND_MATS[k]);
        }
        for(int p=0;p<PAYLOADS.length;p++){
            for(int i=0;i<COSTS.length;i++)r.declareNumericProperty("payload",PAYLOADS[p],COSTS[i],Civ.PAYLOAD_COST[p][i],0,1e9);
            declareMaterials(r,"payload",PAYLOADS[p],Civ.PAYLOAD_MATS[p]);
        }
        for(int k=0;k<VESSELS.length;k++){
            for(int i=0;i<COSTS.length;i++)r.declareNumericProperty("vessel",VESSELS[k],COSTS[i],Logistics.V_COST[k][i],0,1e9);
            r.declareNumericProperty("vessel",VESSELS[k],"mass",Logistics.V_MASS[k],0.01,1000);
            declareMaterials(r,"vessel",VESSELS[k],Logistics.V_MATS[k]);
        }
        for(int h=0;h<HULLS.length;h++){
            r.declareNumericProperty("hull",HULLS[h],"cargoMultiplier",Hull.CARGO[h],0.01,100);
            r.declareNumericProperty("hull",HULLS[h],"toughness",Hull.TOUGH[h],0.01,100);
            r.declareNumericProperty("hull",HULLS[h],"massMultiplier",Hull.MASS[h],0.01,100);
        }
        for(int w=1;w<WEAPONS.length;w++){
            for(int i=0;i<COSTS.length;i++)r.declareNumericProperty("weapon",WEAPONS[w],COSTS[i],Weapon.COST[w][i],0,1e9);
            declareMaterials(r,"weapon",WEAPONS[w],Weapon.MATS[w]);
            r.declareNumericProperty("weapon",WEAPONS[w],"raidRiskMultiplier",Weapon.RAID[w],0,10);
            r.declareNumericProperty("weapon",WEAPONS[w],"beltRiskMultiplier",Weapon.BELT[w],0,10);
            r.declareNumericProperty("weapon",WEAPONS[w],"cargoMultiplier",Weapon.CARGO[w],0.01,100);
            r.declareNumericProperty("weapon",WEAPONS[w],"addedMass",Weapon.MASS[w],0,100);
            r.declareNumericProperty("weapon",WEAPONS[w],"strength",Weapon.FIGHT[w],0.01,1000);
        }
        for(var t:Civ.TECHS){
            ModId id=techId(t.id);
            r.declareNumericProperty("technology",id,"exoticsCost",t.exo,0,1e9);
            // reductions multiply what is left, so one may never reach the whole
            boolean cut=t.eff==Civ.E_UPKEEP||t.eff==Civ.E_LFUEL||t.eff==Civ.E_COST||t.eff==Civ.E_RCOST;
            if(t.eff>=0)r.declareNumericProperty("technology",id,"effectValue",t.val,0,cut?0.95:100);
        }
        for(var b:TECH_BONUS)r.declareNumericProperty("technology",techId(b.tech()),b.field(),b.base(),b.min(),b.max());
        for(var a:ATTITUDES.entrySet())r.declareNumericProperty("diplomacy",RELATIONS,a.getKey(),a.getValue(),-100,100);
        r.declareNumericProperty("npc",RIVALS,"minCount",2,0,20);
        r.declareNumericProperty("npc",RIVALS,"maxCount",6,0,20);
        r.declareNumericProperty("npc",RIVALS,"starsPerRival",70,1,1e4);
        r.declareNumericProperty("npc",RIVALS,"reachBase",1,0,50);
        r.declareNumericProperty("npc",RIVALS,"crowdingToExpand",0.6,0,1);
        r.declareNumericProperty("npc",RIVALS,"minWorldCapacity",40,0,1e6);
        r.declareNumericProperty("npc",RIVALS,"lifelessWorldsAge",3,0,100);
        r.declareNumericProperty("payload",PAYLOADS[Civ.P_SCOPE],"sciencePerDay",Civ.SCOPE_SCI,0,1e6);
        r.declareNumericProperty("payload",PAYLOADS[Civ.P_SCOPE],"upkeepPerDay",Civ.SCOPE_UPKEEP,0,1e6);
        for(int o=0;o<OPERATIONS.length;o++){
            for(int i=0;i<COSTS.length;i++)r.declareNumericProperty("operation",OPERATIONS[o],COSTS[i],Civ.OP_COST[o][i],0,1e9);
            for(int i=0;i<OUTPUTS.length;i++)r.declareNumericProperty("operation",OPERATIONS[o],OUTPUTS[i],Civ.OP_OUT[o][i],0,1e6);
            r.declareNumericProperty("operation",OPERATIONS[o],"upkeepPerLevel",OP_UPKEEP,0,1e6);
        }
        r.declareNumericProperty("warship",WARSHIP,"creditsCost",War.SHIP_CR,0,1e9);
        r.declareNumericProperty("warship",WARSHIP,"structuralsCost",War.SHIP_METAL,0,1e9);
        r.declareNumericProperty("warship",WARSHIP,"volatilesCost",War.SHIP_FUEL,0,1e9);
        r.declareNumericProperty("warship",WARSHIP,"creditsPerDay",War.SHIP_UPKEEP_CR,0,1e6);
        r.declareNumericProperty("warship",WARSHIP,"volatilesPerDay",War.SHIP_UPKEEP_FUEL,0,1e6);
        r.declareNumericProperty("diplomacy",RELATIONS,"giftCredits",Diplomacy.GIFT,0,1e9);
        r.declareNumericProperty("diplomacy",RELATIONS,"chartsCredits",Diplomacy.CHARTS_CR,0,1e9);
        r.declareNumericProperty("diplomacy",RELATIONS,"instituteCredits",Diplomacy.INSTITUTE_CR,0,1e9);
        r.declareNumericProperty("diplomacy",RELATIONS,"instituteStructurals",Diplomacy.INSTITUTE_METAL,0,1e9);
        r.declareNumericProperty("diplomacy",RELATIONS,"instituteResearchBonus",Civ.INSTITUTE_RESEARCH,0,10);
        // growth stays small enough for the five-day catch-up steps an old save takes
        r.declareNumericProperty("npc",RIVALS,"growthPerDay",Rivals.GROW,0,0.1);
        r.declareNumericProperty("npc",RIVALS,"homePopulation",Rivals.HOME_POP,1,1e6);
        r.declareNumericProperty("npc",RIVALS,"settlerPopulation",Rivals.SETTLERS,1,1e5);
        r.declareNumericProperty("npc",RIVALS,"progressMultiplier",1,0,100);
        r.declareNumericProperty("npc",RIVALS,"expansionIntervalMultiplier",1,0.1,100);
        r.declareNumericProperty("npc",RIVALS,"maxWorldsBase",3,0,100);
        r.declareNumericProperty("npc",RIVALS,"maxWorldsPerAge",2,0,20);
        r.declareNumericProperty("npc",RIVALS,"fleetMultiplier",1,0,100);
        r.declareNumericProperty("npc",RIVALS,"warChanceMultiplier",1,0,100);
        r.declareNumericProperty("npc",PIRATES,"firstDay",Pirates.START_DAY,0,1e6);
        r.declareNumericProperty("npc",PIRATES,"launchIntervalDays",Pirates.LAUNCH,1,1e4);
        r.declareNumericProperty("npc",PIRATES,"maxRaiders",4,0,20);
        r.declareNumericProperty("npc",PIRATES,"baseDefense",Pirates.BASE_DEF,0.1,1e4);
        r.declareNumericProperty("npc",PIRATES,"raiderBounty",Pirates.BOUNTY_RAIDER,0,1e9);
        r.declareNumericProperty("npc",PIRATES,"baseBounty",Pirates.BOUNTY_BASE,0,1e9);
    }
    private static final String[] MATERIALS={"ironMaterial","titaniumMaterial","silicatesMaterial","rareMetalsMaterial","waterMaterial","helium3Material"};
    private static void declareMaterials(net.notaglitch.SolarSim.mods.GameContentRegistry r,String category,ModId id,double[] base){
        for(int i=0;i<MATERIALS.length;i++)r.declareNumericProperty(category,id,MATERIALS[i],base==null?0:base[i],0,1e9);
    }
    private static double[] materials(Civ civ,String category,ModId id,double[] base){
        double[] m=base==null?new double[MATERIALS.length]:base.clone();
        if(proposals())for(int i=0;i<m.length;i++)m[i]=numeric(civ,category,id,MATERIALS[i],m[i]);
        return m;
    }
    static double[] craftMaterials(Civ civ,int kind){
        return kind<1||kind>=Civ.K_MOD?new double[MATERIALS.length]:materials(civ,"spacecraft",ModId.of(ModWatch.craftId(kind)),Civ.KIND_MATS[kind]);
    }
    static double[] payloadMaterials(Civ civ,int p){return materials(civ,"payload",PAYLOADS[p],Civ.PAYLOAD_MATS[p]);}
    /** whether this craft can be launched: its technology is researched, or an approved override asks for none */
    static boolean craftUnlocked(Civ civ,int kind){
        int t=Civ.KIND_TECH[kind];
        return t<0||civ.tech[t]||craft(civ,kind,"requiresResearch",1)<0.5;
    }
    private static final ModId[] VESSELS={ModId.of("solarsim:freighter"),ModId.of("solarsim:tanker"),ModId.of("solarsim:miner"),ModId.of("solarsim:escort")};
    private static final ModId[] HULLS={ModId.of("solarsim:iron_hull"),ModId.of("solarsim:titanium_hull"),ModId.of("solarsim:composite_hull"),ModId.of("solarsim:rare_metal_hull")};
    /** by Weapon.*: no weapon (0) has nothing to change */
    private static final ModId[] WEAPONS={null,ModId.of("solarsim:point_defence"),ModId.of("solarsim:railgun"),ModId.of("solarsim:missiles")};
    static double[] vesselCost(Civ civ,int kind){return costs(civ,"vessel",VESSELS[kind],Logistics.V_COST[kind]);}
    static double[] vesselMaterials(Civ civ,int kind){return materials(civ,"vessel",VESSELS[kind],Logistics.V_MATS[kind]);}
    static double vesselMass(Civ civ,int kind){return numeric(civ,"vessel",VESSELS[kind],"mass",Logistics.V_MASS[kind]);}
    static double hullCargo(Civ civ,int h){return numeric(civ,"hull",HULLS[h],"cargoMultiplier",Hull.CARGO[h]);}
    static double hullTough(Civ civ,int h){return numeric(civ,"hull",HULLS[h],"toughness",Hull.TOUGH[h]);}
    static double hullMass(Civ civ,int h){return numeric(civ,"hull",HULLS[h],"massMultiplier",Hull.MASS[h]);}
    private static double weapon(Civ civ,int w,String field,double base){return w<1?base:numeric(civ,"weapon",WEAPONS[w],field,base);}
    static double weaponRaid(Civ civ,int w){return weapon(civ,w,"raidRiskMultiplier",Weapon.RAID[w]);}
    static double weaponBelt(Civ civ,int w){return weapon(civ,w,"beltRiskMultiplier",Weapon.BELT[w]);}
    static double weaponCargo(Civ civ,int w){return weapon(civ,w,"cargoMultiplier",Weapon.CARGO[w]);}
    static double weaponMass(Civ civ,int w){return weapon(civ,w,"addedMass",Weapon.MASS[w]);}
    static double weaponStrength(Civ civ,int w){return weapon(civ,w,"strength",Weapon.FIGHT[w]);}
    static double[] weaponCost(Civ civ,int w){return w<1?Weapon.COST[w].clone():costs(civ,"weapon",WEAPONS[w],Weapon.COST[w]);}
    static double[] weaponMaterials(Civ civ,int w){return w<1?Weapon.MATS[w].clone():materials(civ,"weapon",WEAPONS[w],Weapon.MATS[w]);}
    private static ModId[] techIds;
    private static synchronized ModId techId(int id){
        if(techIds==null){
            var ids=new ModId[Civ.TECHS.length];
            for(int i=0;i<ids.length;i++)ids[i]=ModId.of(ModWatch.techId(i));
            techIds=ids;
        }
        return techIds[id];
    }
    static double techExotics(Civ civ,Civ.Tech t){return proposals()?numeric(civ,"technology",techId(t.id),"exoticsCost",t.exo):t.exo;}
    static double techEffect(Civ civ,Civ.Tech t){return proposals()?numeric(civ,"technology",techId(t.id),"effectValue",t.val):t.val;}
    /** a technology's own bonus, on top of the shared effect table: base is the game's value, as TECH_BONUS declares it */
    static double techBonus(Civ civ,int tech,String field,double base){return proposals()?numeric(civ,"technology",techId(tech),field,base):base;}
    private record TechBonus(int tech,String field,double base,double min,double max){}
    private static TechBonus times(int tech,String field,double base){return new TechBonus(tech,field,base,0.01,100);}
    private static final List<TechBonus> TECH_BONUS=List.of(
        times(Civ.T_REUSABLE,"launchFuelMultiplier",0.65),times(Civ.T_ELEVATOR,"launchFuelMultiplier",0.5),
        times(Civ.T_NANOFAB,"structuralsCostMultiplier",0.7),times(Civ.T_NANOFAB,"materialsMultiplier",0.7),
        times(Civ.T_SP_REPLICATE,"structuralsCostMultiplier",0.8),times(Civ.T_SP_REPLICATE,"materialsMultiplier",0.8),
        times(Civ.T_COMMERCE,"creditsMultiplier",1.15),times(Civ.T_COMMERCE,"sellPriceMultiplier",0.95),
        times(Civ.T_QUANTUM,"scienceMultiplier",1.5),times(Civ.T_AUTOMATION,"upkeepMultiplier",0.7),
        times(Civ.T_HYDRO,"foodMultiplier",1.25),times(Civ.T_CROPS,"foodMultiplier",1.3),times(Civ.T_DOMES,"foodMultiplier",1.2),
        times(Civ.T_DEEPCORE,"structuralsMultiplier",1.4),times(Civ.T_PROSPECT,"mineMultiplier",1.25),
        times(Civ.T_REFINE,"volatilesMultiplier",1.4),times(Civ.T_VERTICAL,"farmUpkeepMultiplier",0.5),
        times(Civ.T_SYNTHFOOD,"foodNeedMultiplier",0.7),times(Civ.T_SP_OVERCLOCK,"foodNeedMultiplier",1.1),
        times(Civ.T_ARCOLOGY,"capacityMultiplier",1.5),times(Civ.T_GENE,"capacityMultiplier",1.25),
        times(Civ.T_GENE,"growthMultiplier",2),times(Civ.T_MEDICINE,"growthMultiplier",1.5),times(Civ.T_SP_TERRACE,"growthMultiplier",1.1),
        new TechBonus(Civ.T_NTR,"launchDeltaV",8,0,1000),new TechBonus(Civ.T_FUSION,"launchDeltaV",13,0,1000),
        new TechBonus(Civ.T_ANTIMATTER,"launchDeltaV",20,0,1000),new TechBonus(Civ.T_ION,"craftDeltaV",3,0,1000),
        new TechBonus(Civ.T_FUSION,"craftDeltaV",4,0,1000),new TechBonus(Civ.T_SP_LIVESHIP,"craftDeltaV",2,0,1000));
    private static final Map<String,Double> ATTITUDES=attitudes();
    private static Map<String,Double> attitudes(){
        var a=new LinkedHashMap<String,Double>();
        a.put("tradeAttitude",Diplomacy.TRADE_MOOD);a.put("cohabitationAttitude",Diplomacy.COHAB_MOOD);a.put("leaseAttitude",Diplomacy.LEASE_MOOD);
        a.put("chartsAttitude",Diplomacy.CHARTS_MOOD);a.put("instituteAttitude",Diplomacy.INSTITUTE_MOOD);a.put("migrationAttitude",Diplomacy.MIGRATE_MOOD);
        a.put("passageAttitude",Diplomacy.PASSAGE_MOOD);a.put("passageSaleAttitude",Diplomacy.PASS_MOOD);
        return a;
    }
    static int overrideStamp(Civ civ){
        var mm=net.notaglitch.SolarSim.mods.ModManager.get();
        return mm==null?0:mm.registries().overrideStamp(civ.modState);
    }
    private static final String[] COSTS={"creditsCost","foodCost","structuralsCost","volatilesCost","exoticsCost"};
    private static final String[] OUTPUTS={"creditsPerDay","foodPerDay","structuralsPerDay","volatilesPerDay","exoticsPerDay","sciencePerDay"};
    /** by Civ.P_* and Civ.OP_*: these IDs are part of the mod format, so never rename one */
    private static final ModId[] PAYLOADS={ModId.of("solarsim:mining_rig"),ModId.of("solarsim:settlement_pod"),
        ModId.of("solarsim:spaceport"),ModId.of("solarsim:telescope_base")};
    private static final ModId[] OPERATIONS={ModId.of("solarsim:magma_tap"),ModId.of("solarsim:ice_core_drill"),
        ModId.of("solarsim:deuterium_skimmer"),ModId.of("solarsim:helium_3_scoop"),ModId.of("solarsim:chem_refinery"),
        ModId.of("solarsim:ring_miner"),ModId.of("solarsim:deep_core_bore")};
    private static final ModId WARSHIP=ModId.of("solarsim:warship"),RELATIONS=ModId.of("solarsim:relations"),
        RIVALS=ModId.of("solarsim:rivals"),PIRATES=ModId.of("solarsim:pirates");
    private static final double OP_UPKEEP=0.5;
    /** upkeep by craft kind; the shared table itself when no mod proposes anything, so don't write to it */
    static double[] craftUpkeeps(Civ civ){
        if(!proposals())return Civ.KIND_UPKEEP;
        double[] out=Civ.KIND_UPKEEP.clone();
        for(int k=1;k<Civ.K_MOD;k++)out[k]=craftUpkeep(civ,k);
        return out;
    }
    static double craftUpkeep(Civ civ,int kind){return kind<1||kind>=Civ.K_MOD?Civ.KIND_UPKEEP[kind]:craft(civ,kind,"upkeepPerDay",Civ.KIND_UPKEEP[kind]);}
    static double launchMass(Civ civ,int kind){return kind<1||kind>=Civ.K_MOD?Civ.KIND_MASS[kind]:craft(civ,kind,"launchMass",Civ.KIND_MASS[kind]);}
    private static double craft(Civ civ,int kind,String field,double base){
        return proposals()?numeric(civ,"spacecraft",ModId.of(ModWatch.craftId(kind)),field,base):base;
    }
    static double[] payloadCost(Civ civ,int p){return costs(civ,"payload",PAYLOADS[p],Civ.PAYLOAD_COST[p]);}
    static double scopeScience(Civ civ){return numeric(civ,"payload",PAYLOADS[Civ.P_SCOPE],"sciencePerDay",Civ.SCOPE_SCI);}
    static double scopeUpkeep(Civ civ){return numeric(civ,"payload",PAYLOADS[Civ.P_SCOPE],"upkeepPerDay",Civ.SCOPE_UPKEEP);}
    static double[] operationCost(Civ civ,int op){return costs(civ,"operation",OPERATIONS[op],Civ.OP_COST[op]);}
    static double operationOutput(Civ civ,int op,int resource){return numeric(civ,"operation",OPERATIONS[op],OUTPUTS[resource],Civ.OP_OUT[op][resource]);}
    static double operationUpkeep(Civ civ,int op){return numeric(civ,"operation",OPERATIONS[op],"upkeepPerLevel",OP_UPKEEP);}
    private static double[] costs(Civ civ,String category,ModId id,double[] base){
        double[] c=base.clone();
        for(int i=0;i<c.length;i++)c[i]=numeric(civ,category,id,COSTS[i],base[i]);
        return c;
    }
    static double warship(Civ civ,String field,double base){return numeric(civ,"warship",WARSHIP,field,base);}
    static double diplomacy(Civ civ,String field,double base){return numeric(civ,"diplomacy",RELATIONS,field,base);}
    static double rivals(Civ civ,String field,double base){return numeric(civ,"npc",RIVALS,field,base);}
    static double pirates(Civ civ,String field,double base){return numeric(civ,"npc",PIRATES,field,base);}
    private static boolean proposals(){
        var mm=net.notaglitch.SolarSim.mods.ModManager.get();
        return mm!=null&&mm.registries().hasNumericProposals();
    }
    private static double numeric(Civ civ,String category,ModId target,String field,double fallback){
        var mm=net.notaglitch.SolarSim.mods.ModManager.get();
        return mm==null||!mm.registries().hasNumericProposals()?fallback:mm.registries().effectiveNumeric(category,target,field,civ.modState,fallback);
    }
    static double zoneFit(Civ civ,int zone){return numeric(civ,"species",SPECIES[civ.species],ZONES[zone],Civ.ZONE_FIT[civ.species][zone]);}
    static double typeFit(Civ civ,int type){return numeric(civ,"species",SPECIES[civ.species],"world_"+TYPES[type],Civ.TYPE_FIT[civ.species][type]);}
    static double colonyOutput(Civ civ,int resource){return numeric(civ,"resource",ALL_RESOURCES[resource],"colonyOutputMultiplier",1);}
    static double tradeMultiplier(Civ civ,int resource){return numeric(civ,"economy",ALL_RESOURCES[resource],"tradeMultiplier",1);}
    static double buildingMultiplier(Civ civ,boolean farm,String property){return numeric(civ,"building",farm?FARM:MINE,property,1);}
    static double[] buildingCost(Civ civ,boolean farm,int level){
        ModId id=farm?FARM:MINE;
        return new double[]{level*numeric(civ,"building",id,"creditsPerLevel",farm?30:40),0,
            level*numeric(civ,"building",id,"structuralsPerLevel",farm?25:45),0,0};
    }
    public static void register(ContentRegistries r) {
        for(var t:Civ.TECHS){
            ModId id=ModId.of(ModWatch.techId(t.id));
            var req=new ArrayList<ModId>();
            for(int i:t.req)req.add(ModId.of(ModWatch.techId(i)));
            var unlocks=new ArrayList<ModId>();
            for(int k=1;k<Civ.K_MOD;k++)if(Civ.KIND_TECH[k]==t.id)unlocks.add(ModId.of(ModWatch.craftId(k)));
            r.techs().register(id,new TechDef(id,t.name,t.desc,t.tier,t.sci,req,Map.of(),unlocks,null));
        }
        ModId[] resources=BASE_RESOURCES;
        for(int i=1;i<Civ.K_MOD;i++){
            var id=ModId.of(ModWatch.craftId(i));var costs=new LinkedHashMap<ModId,Double>();
            for(int j=0;j<resources.length;j++)if(Civ.KIND_COST[i][j]>0)costs.put(resources[j],Civ.KIND_COST[i][j]);
            r.craft().register(id,new CraftDef(id,Civ.KIND_NAMES[i],Civ.KIND_DESC[i],costs,Map.of(),Civ.KIND_TECH[i]<0?null:ModId.of(ModWatch.techId(Civ.KIND_TECH[i])),1,1,
                i==Civ.K_STATION||i==Civ.K_STARBASE,null,null));
        }
    }
}
