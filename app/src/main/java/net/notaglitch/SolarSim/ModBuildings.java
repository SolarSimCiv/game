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
    static int level(Civ c,BuildingDef d,Civ.Colony col) { return level(c,d,place(col)); }
    static int level(Civ c,BuildingDef d,String place) {
        if(d.map()!=null){ // each one standing on the map counts with its own level
            int n=0;
            for(var p:PlanetMap.placed(c,place))if(p.type.equals(d.id().toString()))n+=p.level;
            return n;
        }
        var here=c.modState.buildings.get(place);
        return here==null?0:here.getOrDefault(d.id().toString(),0);
    }
    /** how many of a building with a place on the map this civilization has */
    static int count(Civ c,BuildingDef d) {
        int n=0;
        for(var e:c.modState.placed.entrySet())for(var p:e.getValue())
            if(p.type.equals(d.id().toString())&&(!Homeland.on(c)||!e.getKey().equals(c.modState.home.place)||c.modState.home.owner.length<=p.region||c.modState.home.owner[p.region]==0))n++;
        return n;
    }
    /** why another can't be built anywhere on this world now, or null */
    static String mapBlock(Civ c,BuildingDef d,String place) {
        if(d.map()==null||!definitions().contains(d))return "Mod not active";
        String no=Ages.block(c,d.map().age(),d.map().lastAge());
        if(no!=null)return no;
        if(!Homeland.on(c)||!c.modState.home.place.equals(place)){
            boolean mine=false;
            for(var col:c.colonies)mine|=col.settled&&place(col).equals(place);
            if(!mine)return "Needs a settled world";
        }
        if(d.requiredTech()!=null&&!ModGameplay.unlocked(c,d.requiredTech()))return "Requires "+ModGameplay.techName(d.requiredTech());
        if(d.map().limit()>0&&count(c,d)>=d.map().limit())return d.map().limit()==1?"Only one can be built":"You have all "+d.map().limit();
        if(d.map().group()!=null)for(var o:definitions())if(!o.equals(d)&&o.map()!=null&&d.map().group().equals(o.map().group())&&count(c,o)>0)return "You chose the "+Ages.word(o);
        if(PlanetMap.placed(c,place).size()>=1000)return "This world is full";
        if(!ModCraft.validAmounts(d.buildCosts())||!ModCraft.validAmounts(d.dailyUpkeep())||!ModCraft.validAmounts(d.dailyProduction()))return "Uses an unknown resource";
        String busy=Homeland.workBlock(c,d);
        if(busy!=null)return busy;
        return ModCraft.affordable(c,d.buildCosts(),Homeland.costScale(c,d))?null:"Insufficient resources";
    }
    /** puts a building at exactly this point; why not, or null once it stands */
    static String place(Civ c,BuildingDef d,String place,BodyRenderer r,Body b,double lon,double lat) {
        PlanetMap m=PlanetMap.of(r,b);
        if(m==null)return "There is no ground here";
        String no=mapBlock(c,d,place);
        if(no==null)no=m.block(c,d,place,r,b,lon,lat);
        if(no!=null)return no;
        for(var col:c.colonies)if(place(col).equals(place)&&(no=c.hooks.build(col,d.id().toString(),level(c,d,place)+1))!=null)return no;
        ModCraft.apply(c,d.buildCosts(),-Homeland.costScale(c,d));
        var p=new net.notaglitch.SolarSim.mods.ModCivState.Placed();
        p.type=d.id().toString();
        p.lon=Math.min(6.28318,Math.round(PlanetMap.wrap(lon)*1e6)/1e6);p.lat=Math.round(lat*1e6)/1e6;
        p.zone=r.zoneAt(b,(float)p.lon,(float)p.lat);p.region=m.regionAt(p.lon,p.lat);
        if(d.map().settlement())p.name=settlementName(c,place,m.name[p.region]);
        c.modState.placed.computeIfAbsent(place,k->new ArrayList<>()).add(p);
        Homeland.placed(c,d,p);
        if(d.map().settlement())c.hooks.cityFounded(Integer.parseInt(place.substring(0,place.indexOf('|'))),place.substring(place.indexOf('|')+1),p.name);
        return null;
    }
    /** a region's name, or something close to it once a settlement there is called that */
    static String settlementName(Civ c,String place,String region) {
        java.util.HashSet<String> used=new java.util.HashSet<>();
        for(var p:PlanetMap.placed(c,place))used.add(p.name);
        for(String s:new String[]{"","New ","Upper ","Lower ","High ","Far ","Old "})if(!used.contains(s+region))return s+region;
        int n=2;
        while(used.contains(region+" "+n))n++;
        return region+" "+n;
    }
    static String upgradeBlock(Civ c,BuildingDef d,net.notaglitch.SolarSim.mods.ModCivState.Placed p) {
        if(d.map().settlement())return "Grows with its people";
        if(p.level>=d.maxLevel())return "Highest level";
        return ModCraft.affordable(c,d.buildCosts(),p.level+1)?null:"Insufficient resources";
    }
    static boolean upgrade(Civ c,BuildingDef d,net.notaglitch.SolarSim.mods.ModCivState.Placed p) {
        if(upgradeBlock(c,d,p)!=null)return false;
        ModCraft.apply(c,d.buildCosts(),-(p.level+1));
        p.level++;
        return true;
    }
    /** why a placed building or settlement can't be demolished, or null */
    static String demolishBlock(Civ c,BuildingDef d,String place,net.notaglitch.SolarSim.mods.ModCivState.Placed p) {
        if(p==null||d==null||d.map()==null)return "It is gone";
        if(!PlanetMap.placed(c,place).contains(p))return "It is gone";
        if(Homeland.on(c)&&c.modState.home.place.equals(place)&&c.modState.home.owner.length>p.region&&c.modState.home.owner[p.region]!=0)
            return "Outside your borders";
        if(Homeland.on(c)&&c.modState.home.place.equals(place)&&d.map().settlement()&&Homeland.settlements(c).size()<=1)
            return "Move your last settlement instead";
        return null;
    }
    /** removes a placed building or settlement and refunds half its base build cost */
    static String demolish(Civ c,BuildingDef d,String place,PlanetMap m,net.notaglitch.SolarSim.mods.ModCivState.Placed p) {
        String no=demolishBlock(c,d,place,p);
        if(no!=null)return no;
        var list=c.modState.placed.get(place);
        if(list==null||!list.remove(p))return "It is gone";
        double refundScale=d.map().settlement()?0.5:0.5*Math.max(1,p.level);
        if(ModCraft.validAmounts(d.buildCosts()))ModCraft.apply(c,d.buildCosts(),refundScale);
        Homeland.demolished(c,m,d,p.region);
        return null;
    }
    /** why a placed building or settlement can't be moved, or null */
    static String moveBlock(Civ c,BuildingDef d,String place,net.notaglitch.SolarSim.mods.ModCivState.Placed p) {
        if(p==null||d==null||d.map()==null)return "It is gone";
        if(!PlanetMap.placed(c,place).contains(p))return "It is gone";
        if(Homeland.on(c)&&c.modState.home.place.equals(place)&&c.modState.home.owner.length>p.region&&c.modState.home.owner[p.region]!=0)
            return "Outside your borders";
        return null;
    }
    /** moves a placed building or settlement to a new valid spot on the same world */
    static String move(Civ c,BuildingDef d,String place,BodyRenderer r,Body b,net.notaglitch.SolarSim.mods.ModCivState.Placed p,double lon,double lat) {
        String no=moveBlock(c,d,place,p);
        if(no!=null)return no;
        PlanetMap m=PlanetMap.of(r,b);
        if(m==null)return "There is no ground here";
        no=m.block(c,d,place,r,b,lon,lat,p);
        if(no!=null)return no;
        int oldRegion=p.region;
        p.lon=Math.min(6.28318,Math.round(PlanetMap.wrap(lon)*1e6)/1e6);
        p.lat=Math.round(lat*1e6)/1e6;
        p.zone=r.zoneAt(b,(float)p.lon,(float)p.lat);
        p.region=m.regionAt(p.lon,p.lat);
        Homeland.moved(c,m,d,p,oldRegion);
        return null;
    }
    /** why the next level can't be built here, or null; level n costs n times the first */
    static String buildBlock(Civ c,BuildingDef d,Civ.Colony col) {
        if(!definitions().contains(d))return "Mod not active";
        if(Ages.locked(c,d.id().namespace()))return Ages.opens(c,d.id().namespace());
        if(d.map()!=null)return "Place it on the planet map";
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
        if(c.modState.buildings.isEmpty()&&c.modState.placed.isEmpty()||!Double.isFinite(dt)||dt<=0)return;
        var settled=new HashSet<String>();
        for(var col:c.colonies)if(col.settled)settled.add(place(col));
        c.modState.buildings.keySet().retainAll(settled);
        c.modState.vanilla=c.res;
        // a disabled mod's buildings have no definition here: they stay in the save and do nothing
        for(var d:definitions()){
            if(!ModCraft.validAmounts(d.dailyUpkeep())||!ModCraft.validAmounts(d.dailyProduction()))continue;
            if(d.map()!=null){
                for(String at:settled){
                    int level=level(c,d,at);
                    if(level<=0||!ModCraft.affordable(c,d.dailyUpkeep(),level*dt))continue;
                    ModCraft.apply(c,d.dailyUpkeep(),-level*dt);
                    ModCraft.apply(c,d.dailyProduction(),level*dt);
                }
                continue;
            }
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
