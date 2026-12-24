package net.notaglitch.SolarSim;

import net.notaglitch.SolarSim.mods.GameContentRegistry.BuildingDef;
import net.notaglitch.SolarSim.mods.ModManager;
import net.notaglitch.solarsim.api.ModId;
import java.util.*;

/** Buildings mods add to settled worlds (data/buildings/). Their levels live in the civilization's mod state. */
final class ModBuildings {
    private ModBuildings() {}
    static List<BuildingDef> definitions() {
        var mm=ModManager.get();
        if(mm==null)return List.of();
        var out=new ArrayList<BuildingDef>(mm.registries().buildings().all());
        out.sort(Comparator.comparing(d->d.id().toString()));
        return out;
    }
    static String place(Civ.Colony c) { return c.sys+"|"+c.body; }
    static int level(Civ c,BuildingDef d,Civ.Colony col) {
        var here=c.modState.buildings.get(place(col));
        return here==null?0:here.getOrDefault(d.id().toString(),0);
    }
    /** why the next level can't be built here, or null; level n costs n times the first */
    static String buildBlock(Civ c,BuildingDef d,Civ.Colony col) {
        if(!definitions().contains(d))return "Mod not active";
        if(!c.colonies.contains(col)||!col.settled)return "Needs a settled world";
        int level=level(c,d,col);
        if(level>=d.maxLevel())return "Highest level";
        if(d.requiredTech()!=null&&!ModGameplay.unlocked(c,d.requiredTech()))return "Requires "+d.requiredTech().path();
        if(!ModCraft.validAmounts(d.buildCosts())||!ModCraft.validAmounts(d.dailyUpkeep())||!ModCraft.validAmounts(d.dailyProduction()))
            return "Uses an unknown resource";
        return ModCraft.affordable(c,d.buildCosts(),level+1)?null:"Insufficient resources";
    }
    static boolean build(Civ c,BuildingDef d,Civ.Colony col) {
        if(buildBlock(c,d,col)!=null)return false;
        int level=level(c,d,col)+1;
        c.refused=c.hooks.build(col,d.id().toString(),level);
        if(c.refused!=null||buildBlock(c,d,col)!=null||level(c,d,col)+1!=level)return false;
        ModCraft.apply(c,d.buildCosts(),-level);
        c.modState.buildings.computeIfAbsent(place(col),k->new LinkedHashMap<>()).put(d.id().toString(),level);
        return true;
    }
    /** Daily upkeep and output. A building that can't pay its upkeep makes nothing; one on a lost world is gone. */
    static void tick(Civ c,double dt) {
        if(c.modState.buildings.isEmpty()||!Double.isFinite(dt)||dt<=0)return;
        var settled=new HashSet<String>();
        for(var col:c.colonies)if(col.settled)settled.add(place(col));
        c.modState.buildings.keySet().retainAll(settled);
        c.modState.vanilla=c.res;
        // a disabled mod's buildings have no definition here: they stay in the save and do nothing
        for(var d:definitions()){
            if(!ModCraft.validAmounts(d.dailyUpkeep())||!ModCraft.validAmounts(d.dailyProduction()))continue;
            for(var here:c.modState.buildings.values()){
                int level=here.getOrDefault(d.id().toString(),0);
                if(level<=0||!ModCraft.affordable(c,d.dailyUpkeep(),level*dt))continue;
                ModCraft.apply(c,d.dailyUpkeep(),-level*dt);
                ModCraft.apply(c,d.dailyProduction(),level*dt);
            }
        }
    }
    static String text(Map<ModId,Double> amounts,double scale) {
        var out=new StringBuilder(); // StringJoiner is missing from the console runtime
        for(var e:amounts.entrySet())out.append(out.length()==0?"":", ").append(Civ.fmt(e.getValue()*scale)).append(" ").append(e.getKey().path());
        return out.toString();
    }
}
