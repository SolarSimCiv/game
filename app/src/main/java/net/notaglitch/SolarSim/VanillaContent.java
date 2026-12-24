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
            for(int b=0;b<BRANCHES.length;b++)r.declareNumericProperty("species",SPECIES[s],BRANCHES[b],Civ.BRANCH_COST[s][b],0.01,100);
            boolean machines=s==Civ.SP_ROBOTIC;
            r.declareNumericProperty("species",SPECIES[s],"needsDomes",machines?0:1,0,1);
            r.declareNumericProperty("species",SPECIES[s],"homeworldStructurals",machines?2.1:1.5,0,10);
            r.declareNumericProperty("species",SPECIES[s],"nativeWayBonus",Doctrine.NATIVE_BONUS,0,10);
            r.declareNumericProperty("species",SPECIES[s],"rivalHomeCapacity",machines?350:600,0,1e6);
            if(machines){
                r.declareNumericProperty("species",SPECIES[s],"powerPlantOutput",2.6,0,1e4);
                r.declareNumericProperty("species",SPECIES[s],"structuralsPerPopulation",Civ.ROBOT_METAL,0,1e4);
                r.declareNumericProperty("species",SPECIES[s],"collectorEnergy",Civ.DYSON_ENERGY,0,1e6);
                r.declareNumericProperty("species",SPECIES[s],"starLiftingStructurals",Civ.LIFT_METAL,0,1e6);
                r.declareNumericProperty("species",SPECIES[s],"sphereCapacity",Civ.SPHERE_CAP,0,1e9);
            }else{
                r.declareNumericProperty("species",SPECIES[s],"openFarmOutput",2.5,0,1e4);
                r.declareNumericProperty("species",SPECIES[s],"domeFarmOutput",1.2,0,1e4);
                r.declareNumericProperty("species",SPECIES[s],"pollutionCapacityLoss",Civ.POL_HEALTH,0,1);
            }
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
        for(int a=1;a<=Civ.MAX_TIER;a++){
            int there=0; // an age may never ask for more technologies than everyone can research
            for(var t:Civ.TECHS)if(t.tier==a-1&&t.only<0&&!Civ.isAge(t.id))there++;
            r.declareNumericProperty("technology",techId(Civ.AGE_TECH[a]),"previousAgeTechnologies",Civ.AGE_TECHS[a],0,there);
            r.declareNumericProperty("technology",techId(Civ.AGE_TECH[a]),"requiresGoals",1,0,1);
        }
        r.declareNumericProperty("technology",techId(Civ.T_AUTOPILOT),"requiresGoals",1,0,1);
        for(int first:new int[]{Civ.T_XTURBOPUMPS1,Civ.T_XENGINECLUSTERS1})for(int i=0;i<3;i++)r.declareNumericProperty("technology",techId(first+i),"chemicalThrustBonus",0.05,0,10);
        for(int i=0;i<3;i++)r.declareNumericProperty("technology",techId(Civ.T_XIONGRIDS1+i),"ionEfficiencyBonus",0.1,0,10);
        // six ranks add up, so together they never reach the whole
        for(int first:new int[]{Civ.T_XCRYOGENICTANKS1,Civ.T_XPROPELLANTDEPO1})for(int i=0;i<3;i++)r.declareNumericProperty("technology",techId(first+i),"tripFuelReduction",0.04,0,0.15);
        for(int i=0;i<START_STOCK.length;i++)r.declareNumericProperty("start",HOMEWORLD,START_STOCK[i],START_RES[i],0,1e9);
        for(int i=0;i<MATERIALS.length;i++)r.declareNumericProperty("start",HOMEWORLD,MATERIALS[i],Civ.START_MATS[i],0,1e9);
        r.declareNumericProperty("start",HOMEWORLD,"population",Civ.START_POP,1,1e5);
        r.declareNumericProperty("vessel",VESSELS[Logistics.V_MINER],"requiresResearch",1,0,1);
        r.declareNumericProperty("vessel",VESSELS[Logistics.V_ESCORT],"requiresResearch",1,0,1);
        for(int h=1;h<HULLS.length;h++)r.declareNumericProperty("hull",HULLS[h],"requiresResearch",1,0,1);
        for(int w=1;w<WEAPONS.length;w++)r.declareNumericProperty("weapon",WEAPONS[w],"requiresResearch",1,0,1);
        r.declareNumericProperty("warship",WARSHIP,"requiresResearch",1,0,1);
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
        r.declareNumericProperty("diplomacy",RELATIONS,"demandFrequency",1,0,100);
        r.declareNumericProperty("diplomacy",RELATIONS,"demandDeadlineDays",Demands.DEADLINE,1,3600);
        r.declareNumericProperty("diplomacy",RELATIONS,"demandStallDays",Demands.STALL_DAYS,0,3600);
        r.declareNumericProperty("diplomacy",RELATIONS,"demandStallCredits",Demands.STALL_CR,0,1e9);
        r.declareNumericProperty("diplomacy",RELATIONS,"demandEmbargoDays",Demands.EMBARGO,1,3600);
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
        new TechBonus(Civ.T_FUSION,"craftDeltaV",4,0,1000),new TechBonus(Civ.T_SP_LIVESHIP,"craftDeltaV",2,0,1000),
        new TechBonus(Civ.T_HARDENED,"flareOutageMultiplier",0.5,0,100),new TechBonus(Civ.T_HARDENED,"hazardDamageMultiplier",0.7,0,100),new TechBonus(Civ.T_HARDENED,"stormRiskMultiplier",Supply.HARDEN_CUT,0,100),
        new TechBonus(Civ.T_SHIELDS,"hazardDamageMultiplier",0.6,0,100),new TechBonus(Civ.T_SHIELDS,"raidRiskMultiplier",Supply.SHIELDS_CUT,0,100),times(Civ.T_TORUS,"starBaseCrewMultiplier",1.5),
        times(Civ.T_CRYO,"starBaseCrewMultiplier",1.2),new TechBonus(Civ.T_CRYO,"starshipFoodMultiplier",0.5,0,100),new TechBonus(Civ.T_CRYO,"starshipSettlers",60,1,1e5),
        new TechBonus(Civ.T_SP_HIVEMIND,"researchSlots",1,0,11),new TechBonus(Civ.T_SP_HIVEMIND,"researchSpeedBonus",0.1,0,10),new TechBonus(Civ.T_SP_OVERCLOCK,"outputMultiplier",1.12,0,100),
        new TechBonus(Civ.T_SP_TERRACE,"foodMultiplier",1.2,0,100),new TechBonus(Civ.T_SP_GRID,"creditsMultiplier",1.15,0,100),new TechBonus(Civ.T_SP_GRID,"crowdUnrestMultiplier",0.7,0,100),
        times(Civ.T_SP_DEEPHAB,"capacityMultiplier",1.3),times(Civ.T_SP_MEGACITY,"capacityMultiplier",1.25),times(Civ.T_DOMES,"machineCapacityMultiplier",1.25),
        new TechBonus(Civ.T_ANTIMATTER,"jumpRange",2,1,10),new TechBonus(Civ.T_ANTIMATTER,"hazardRange",80,0,1e4),times(Civ.T_ANTIMATTER,"hazardTravelMultiplier",0.7),
        times(Civ.T_ANTIMATTER,"reconTimeMultiplier",Recon.ANTIMATTER_MUL),new TechBonus(Civ.T_TELESCOPE,"sensorRange",2,1,10),new TechBonus(Civ.T_TELESCOPE,"sciencePerDay",2,0,1e6),
        new TechBonus(Civ.T_TELESCOPE,"interceptChanceReduction",Recon.TELESCOPE_BONUS,0,1),new TechBonus(Civ.T_FUSION,"starshipDaysPerJump",14,1,1000),new TechBonus(Civ.T_FUSION,"hazardRange",70,0,1e4),
        times(Civ.T_FUSION,"hazardTravelMultiplier",0.7),times(Civ.T_FUSION,"reconTimeMultiplier",Recon.FUSION_MUL),new TechBonus(Civ.T_FUSION,"engineRiskMultiplier",Supply.FUSION_CUT,0,100),
        new TechBonus(Civ.T_FUSION,"burnDeltaV",4,0,1000),new TechBonus(Civ.T_ION,"burnDeltaV",2,0,1000),new TechBonus(Civ.T_AUTOMATION,"mineLevels",1,0,10),
        new TechBonus(Civ.T_VERTICAL,"farmLevels",1,0,10),new TechBonus(Civ.T_CROPS,"farmLevels",1,0,10),new TechBonus(Civ.T_RECYCLING,"pollutionMultiplier",0.85,0,100),
        new TechBonus(Civ.T_ECOSYS,"pollutionMultiplier",0.7,0,100),new TechBonus(Civ.T_CLIMATE,"pollutionMultiplier",0.85,0,100),new TechBonus(Civ.T_SP_LIVESHIP,"starshipFoodMultiplier",0,0,100),
        new TechBonus(Civ.T_SP_TIDAL,"creditsPerDay",3,0,1e6),new TechBonus(Civ.T_SP_TIDAL,"volatilesPerDay",1,0,1e6),new TechBonus(Civ.T_EXOTIC,"exoticsMultiplier",1,0,100),
        new TechBonus(Civ.T_LAB,"swallowedStarScience",150,0,1e6),new TechBonus(Civ.T_PLASMA,"ionEfficiencyBonus",0.1,0,10),new TechBonus(Civ.T_AVOID,"beltRiskMultiplier",Supply.AVOID_CUT,0,100),
        new TechBonus(Civ.T_SPACEWX,"stormRiskMultiplier",Supply.SPACEWX_CUT,0,100));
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
    static double zoneFit(Civ civ,int zone){return zoneFit(civ,civ.species,zone);}
    static double typeFit(Civ civ,int type){return typeFit(civ,civ.species,type);}
    /** the same for any people in this civilization's galaxy (civ null: the game's own values) */
    static double zoneFit(Civ civ,int species,int zone){return trait(civ,species,ZONES[zone],Civ.ZONE_FIT[species][zone]);}
    static double typeFit(Civ civ,int species,int type){
        double base=Civ.TYPE_FIT[species][type];
        return proposals()?trait(civ,species,"world_"+TYPES[type],base):base;
    }
    private static final String[] BRANCHES={"craftResearchCost","stationResearchCost","orbiterResearchCost","improvementResearchCost","biologyResearchCost","researchResearchCost"};
    static double trait(Civ civ,int species,String field,double base){return civ==null?base:numeric(civ,"species",SPECIES[species],field,base);}
    static double branchCost(Civ civ,int species,int branch){return trait(civ,species,BRANCHES[branch],Civ.BRANCH_COST[species][branch]);}
    /** a people that needs Habitat Domes on worlds without life */
    static boolean livesInDomes(Civ civ,int species){return trait(civ,species,"needsDomes",species==Civ.SP_ROBOTIC?0:1)>=0.5;}
    private static boolean free(Civ civ,String category,ModId id){return numeric(civ,category,id,"requiresResearch",1)<0.5;}
    static boolean vesselUnlocked(Civ civ,int kind){
        return kind==Logistics.V_MINER?civ.tech[Civ.T_ASTTRACK]||free(civ,"vessel",VESSELS[kind]):
            kind!=Logistics.V_ESCORT||civ.tech[Civ.T_WARSHIP]||free(civ,"vessel",VESSELS[kind]);
    }
    static boolean warshipUnlocked(Civ civ){return civ.tech[Civ.T_WARSHIP]||free(civ,"warship",WARSHIP);}
    static boolean hullFree(Civ civ,int h){return free(civ,"hull",HULLS[h]);}
    static boolean weaponFree(Civ civ,int w){return free(civ,"weapon",WEAPONS[w]);}

    // ---- what a technology waits for
    static boolean needsGoals(Civ civ,int tech){return techBonus(civ,tech,"requiresGoals",1)>=0.5;}
    static int ageTechs(Civ civ,int age){return age<1?Civ.AGE_TECHS[age]:(int)Math.round(techBonus(civ,Civ.AGE_TECH[age],"previousAgeTechnologies",Civ.AGE_TECHS[age]));}
    private static int techOf(ModId id){
        for(int i=0;i<Civ.TECHS.length;i++)if(techId(i).equals(id))return i;
        return -1;
    }
    /** whether a vanilla technology may be made to wait for another: never for a later age or another people's discovery */
    public static boolean canRequire(ModId target,ModId needed){
        int t=techOf(target),n=techOf(needed);
        if(t<0||n<0||t==n)return false;
        Civ.Tech a=Civ.TECHS[t],b=Civ.TECHS[n];
        return (b.only<0||b.only==a.only)&&(Civ.isAge(t)&&!Civ.isAge(n)?b.tier<a.tier:b.tier<=a.tier);
    }
    /** prerequisites by technology with the approved overrides, or null when they change none. One that would close a loop is left out. */
    static int[][] requirements(Civ civ){
        if(!proposals())return null;
        var mm=net.notaglitch.SolarSim.mods.ModManager.get();
        int[][] req=null;
        for(var t:Civ.TECHS){
            var wanted=mm.registries().effectiveRequirements(techId(t.id),civ.modState);
            if(wanted==null)continue;
            if(req==null){req=new int[Civ.TECHS.length][];for(var u:Civ.TECHS)req[u.id]=u.req;}
            int[] ids=new int[wanted.size()];
            for(int i=0;i<ids.length;i++)ids[i]=techOf(wanted.get(i));
            if(!reaches(req,ids,t.id))req[t.id]=ids;
        }
        return req;
    }
    private static boolean reaches(int[][] req,int[] from,int target){
        var seen=new boolean[req.length];var open=new ArrayDeque<Integer>();
        for(int i:from)open.add(i);
        while(!open.isEmpty()){
            int i=open.poll();
            if(i==target)return true;
            if(seen[i])continue;
            seen[i]=true;
            for(int n:req[i])open.add(n);
        }
        return false;
    }

    // ---- what a new civilization starts with
    private static final ModId HOMEWORLD=ModId.of("solarsim:homeworld");
    static final String START_KEY="start|solarsim:homeworld";
    /** a save can only approve overrides once it exists, so a new civilization's stock still follows them this long */
    static final double START_WINDOW=30;
    /** by Civ.CR.. */
    private static final String[] START_STOCK={"credits","food","structurals","volatiles","exotics","science"};
    private static final double[] START_RES={400,250,350,300,0,10};
    /** after an approval changed: only a young civilization's stock moves */
    static void settleStart(Civ civ){if(civ.day<=START_WINDOW)applyStart(civ,civ.modState);}
    /** adds what the approved start gives beyond the game's own, and takes back what a revoked one gave */
    static void applyStart(Civ civ,net.notaglitch.SolarSim.mods.ModCivState approvals){
        if(!proposals()&&civ.modState.startApplied.isEmpty())return;
        for(int i=0;i<START_STOCK.length;i++)civ.res[i]+=startDelta(civ,approvals,START_STOCK[i],START_RES[i],civ.res[i]);
        double[] stock=civ.matStock.get(civ.homeSys);
        if(stock!=null)for(int i=0;i<MATERIALS.length;i++)stock[i]+=startDelta(civ,approvals,MATERIALS[i],Civ.START_MATS[i],stock[i]);
        for(var c:civ.colonies)if(c.sys==civ.homeSys&&c.body.equals(civ.homeBody))c.pop+=startDelta(civ,approvals,"population",Civ.START_POP,c.pop-1);
    }
    private static double startDelta(Civ civ,net.notaglitch.SolarSim.mods.ModCivState approvals,String field,double base,double have){
        var mm=net.notaglitch.SolarSim.mods.ModManager.get();
        double want=(mm==null?base:mm.registries().effectiveNumeric("start",HOMEWORLD,field,approvals,base))-base;
        double given=civ.modState.startApplied.getOrDefault(field,0.0);
        double change=Math.max(-Math.max(0,have),want-given); // what has been spent stays spent
        if(given+change==0)civ.modState.startApplied.remove(field);else civ.modState.startApplied.put(field,given+change);
        return change;
    }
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
