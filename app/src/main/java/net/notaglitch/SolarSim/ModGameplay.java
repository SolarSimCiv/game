package net.notaglitch.SolarSim;

import net.notaglitch.SolarSim.mods.ModManager;
import net.notaglitch.solarsim.api.ModId;
import net.notaglitch.solarsim.api.registry.*;
import java.util.List;

/** Gameplay operations on active SDK registries. Vanilla resource/tech numbers stay unchanged. */
final class ModGameplay {
    private ModGameplay() {}
    static List<ResourceTypeDef> resources() {
        var mm=ModManager.get();
        return mm==null?List.of():mm.registries().customResources();
    }
    /** whether its technology is researched, if it needs one */
    static boolean available(Civ c, ResourceTypeDef r) { return r.requiredTech()==null||unlocked(c,r.requiredTech()); }
    /** what the player sees: those available, and those there is some of already */
    static List<ResourceTypeDef> resources(Civ c) {
        java.util.ArrayList<ResourceTypeDef> out=new java.util.ArrayList<>();
        for(var r:resources())if(available(c,r)||stock(c,r)>0)out.add(r);
        return out;
    }
    /** the galaxy a mod's technologies have in the atlas, or null */
    static ResearchGalaxyDef researchGalaxy(String modId) {
        var mm=ModManager.get();
        return mm==null?null:mm.registries().researchGalaxy(modId);
    }
    static List<TechDef> techs() {
        var mm=ModManager.get();
        if(mm==null)return List.of();
        java.util.ArrayList<TechDef> out=new java.util.ArrayList<>();
        for(var t:mm.registries().techs().all())if(!"solarsim".equals(t.id().namespace()))out.add(t);
        out.sort(java.util.Comparator.comparing(t->t.id().toString()));return out;
    }
    /** those of the time it is now, of mods whose age has come */
    static List<TechDef> techs(Civ c) {
        java.util.ArrayList<TechDef> out=new java.util.ArrayList<>();
        for(var t:techs())if(Ages.shows(c,t))out.add(t);
        return out;
    }
    static String techName(ModId id) {
        for(var t:techs())if(t.id().equals(id))return Ages.word(id,t.name());
        if("solarsim".equals(id.namespace()))for(int i=0;i<Civ.TECHS.length;i++)if(ModWatch.techId(i).equals(id.toString()))return Civ.TECHS[i].name;
        return id.path().replace('_',' ');
    }
    static boolean unlocked(Civ c, ModId id) {
        if(c.modState.unlockedTechs.contains(id.toString()))return true;
        if("solarsim".equals(id.namespace()))for(int i=0;i<c.tech.length;i++)
            if(c.tech[i]&&ModWatch.techId(i).equals(id.toString()))return true;
        return false;
    }
    /** what it costs this civilization: less if someone has shown it to them */
    static double cost(Civ c, TechDef t) { return t.scienceCost()*(1-saved(c,t)); }
    static double saved(Civ c, TechDef t) { return Homeland.on(c)?c.modState.home.shown.getOrDefault(t.id().toString(),0.0):0; }
    /** the same for the player to read */
    static String costText(Civ c, TechDef t) {
        String s=Civ.fmt(cost(c,t))+(t.age()!=null?" knowledge":" science");
        return saved(c,t)>0?s+" instead of "+Civ.fmt(t.scienceCost()):s;
    }
    /** why a choice of an event can't be made now, or null */
    static String choiceBlock(Civ c, RandomEventDef.EventChoiceDef x) { return x.requires()==null||unlocked(c,x.requires())?null:"Requires "+techName(x.requires()); }
    static String researchBlock(Civ c, TechDef t) {
        if(!techs().contains(t))return "Mod not active";
        if(unlocked(c,t.id()))return "Researched";
        if(GameModes.locked(c,t.id()))return "Not in this game mode";
        String wait=Ages.opens(c,t.id().namespace());
        if(wait==null)wait=Ages.block(c,t.age(),null);
        if(wait==null&&t.age()==null&&Homeland.on(c))wait="Belongs to the space ages";
        if(wait!=null)return wait;
        if(c.age()<t.era())return "Requires the "+(t.era()<Civ.ERA_NAMES.length?Civ.ERA_NAMES[t.era()]:"age "+t.era());
        for(ModId req:t.prerequisites())if(!unlocked(c,req))return "Requires "+techName(req);
        if(!Double.isFinite(t.scienceCost())||t.scienceCost()<=0||c.res[Civ.SCI]<cost(c,t))return Homeland.on(c)?"Not enough knowledge":"Not enough science";
        return null;
    }
    static boolean research(Civ c, TechDef t) {
        c.refused=null;
        if(researchBlock(c,t)!=null)return false;
        c.refused=c.hooks.research(t.id().toString());
        if(c.refused!=null||researchBlock(c,t)!=null)return false;
        c.res[Civ.SCI]-=cost(c,t);
        c.modState.unlockedTechs.add(t.id().toString());
        return true;
    }
    static RandomEventDef pendingEvent(Civ c) {
        var mm=ModManager.get();
        if(mm==null||c.modState.pendingEventId.isEmpty())return null;
        return mm.registries().events().get(ModId.of(c.modState.pendingEventId)).orElse(null);
    }
    private static boolean eligible(Civ c,RandomEventDef e,String on,int day) {
        var s=e.spawn();
        if(!on.equals(s==null?"explore":s.on())||day<e.minDay()||e.choices().isEmpty()||c.modState.resolvedEvents.contains(e.id().toString())||!GameModes.here(c,e.id()))return false;
        if(s==null)return true;
        if(s.maxDay()>0&&day>s.maxDay())return false;
        Double last=c.modState.eventDays.get(e.id().toString());
        if(last!=null&&Homeland.clock(c)-last<s.repeatEvery())return false;
        for(var x:s.conditions())if(!GameModes.met(c,x))return false;
        return true;
    }
    /** events that come up by the day, one at a time */
    static void daily(Civ c,Galaxy g,int day) { offer(c,g,"day",day); }
    /** one of the events that come up on this, unless one is waiting */
    static void offer(Civ c,Galaxy g,String on,int day) {
        var mm=ModManager.get();
        if(mm==null||pendingEvent(c)!=null)return;
        var defs=new java.util.ArrayList<>(mm.registries().events().all());
        defs.sort(java.util.Comparator.comparing(e->e.id().toString()));
        for(var e:defs)if(e.spawn()!=null&&eligible(c,e,on,day)&&Quests.roll(g,e.id().toString(),day)<e.spawn().chance()){
            c.modState.pendingEventId=e.id().toString();
            Homeland.speaks(c,e);
            c.events.add(Homeland.told(c,e.title())+": see "+Homeland.page(c)+" for choices");
            return;
        }
    }
    static void learn(Civ c,ModId tech) {
        if("solarsim".equals(tech.namespace())){
            for(int i=0;i<c.tech.length;i++)if(ModWatch.techId(i).equals(tech.toString()))c.tech[i]=true;
        }else{
            var mm=ModManager.get();
            if(mm!=null&&mm.registries().techs().contains(tech))c.modState.unlockedTechs.add(tech.toString());
        }
    }
    /** Each newly explored system may offer one eligible, previously unseen weighted discovery. */
    static RandomEventDef explore(Civ c,int day,double roll) {
        var mm=ModManager.get();
        if(mm==null||pendingEvent(c)!=null)return null;
        var defs=new java.util.ArrayList<RandomEventDef>();
        double total=0;
        for(var e:mm.registries().events().all()){
            if(!Double.isFinite(e.weight())||e.weight()<=0||!eligible(c,e,"explore",day))continue;
            if(e.spawn()!=null&&e.spawn().chance()<1&&new java.util.Random(Double.doubleToLongBits(roll)*31+e.id().toString().hashCode()).nextDouble()>=e.spawn().chance())continue;
            defs.add(e);total+=e.weight();
        }
        if(defs.isEmpty()||!Double.isFinite(total))return null;
        defs.sort(java.util.Comparator.comparing(e->e.id().toString()));
        double choice=Math.max(0,Math.min(Math.nextDown(1.0),roll))*total;
        for(var e:defs){
            choice-=e.weight();
            if(choice<0){c.modState.pendingEventId=e.id().toString();return e;}
        }
        return null;
    }
    static boolean chooseEvent(Civ c,RandomEventDef e,RandomEventDef.EventChoiceDef choice){
        var mm=ModManager.get();
        if(mm==null||!e.equals(pendingEvent(c))||!e.choices().contains(choice)||choiceBlock(c,choice)!=null)return false;
        c.modState.vanilla=c.res;
        for(var d:choice.resourceDeltas().entrySet()){
            if(!mm.registries().resources().contains(d.getKey())||!Double.isFinite(d.getValue())||
                c.modState.getResource(d.getKey())+d.getValue()<0)return false;
        }
        if(choice.unlockTech()!=null&&!mm.registries().techs().contains(choice.unlockTech()))return false;
        for(var d:choice.resourceDeltas().entrySet())c.modState.addResource(d.getKey(),d.getValue());
        if(choice.unlockTech()!=null)learn(c,choice.unlockTech());
        if(e.spawn()!=null&&e.spawn().repeatEvery()>0)c.modState.eventDays.put(e.id().toString(),Homeland.clock(c));
        else c.modState.resolvedEvents.add(e.id().toString());
        c.modState.pendingEventId="";
        for(var x:choice.effects())Quests.apply(c,c.galaxyRef,e.id(),x); // one of them may offer the next event
        if(c.modState.home!=null&&c.modState.pendingEventId.isEmpty())c.modState.home.speaker=-1;
        return true;
    }
    static double stock(Civ c, ResourceTypeDef r) { return c.modState.getResource(r.id()); }
    static boolean trade(Civ c, ResourceTypeDef r, boolean buy, double amount) {
        if(!resources().contains(r)||!c.hasPort(c.homeSys)||!Double.isFinite(amount)||amount<=0)return false;
        if(GameModes.off(c,"market"))return false;
        double cost=r.tradeBaseValue()*amount;
        if(!Double.isFinite(cost)||cost<=0)return false;
        if(buy&&!available(c,r))return false;
        if(buy){if(c.res[Civ.CR]<cost)return false;c.res[Civ.CR]-=cost;c.modState.addResource(r.id(),amount);}
        else {if(!c.modState.consumeResource(r.id(),amount))return false;c.res[Civ.CR]+=cost;}
        return true;
    }
}
