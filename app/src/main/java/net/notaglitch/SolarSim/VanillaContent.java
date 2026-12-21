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
    }
    private static double numeric(Civ civ,String category,ModId target,String field,double fallback){
        var mm=net.notaglitch.SolarSim.mods.ModManager.get();
        return mm==null?fallback:mm.registries().effectiveNumeric(category,target,field,civ.modState,fallback);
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
