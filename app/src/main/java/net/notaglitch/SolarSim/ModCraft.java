package net.notaglitch.SolarSim;

import net.notaglitch.SolarSim.mods.ModManager;
import net.notaglitch.SolarSim.mods.ModCivState.Craft;
import net.notaglitch.solarsim.api.ModId;
import net.notaglitch.solarsim.api.registry.CraftDef;
import java.util.*;

/** Registry-backed craft with a native orbital body and separate extension state. */
final class ModCraft {
    private ModCraft() {}
    static List<CraftDef> definitions() {
        var mm=ModManager.get();
        if(mm==null)return List.of();
        var out=new ArrayList<CraftDef>();
        for(var d:mm.registries().craft().all())if(!d.id().namespace().equals("solarsim"))out.add(d);
        out.sort(Comparator.comparing(d->d.id().toString()));
        return out;
    }
    static CraftDef definition(Craft k) {
        var mm=ModManager.get();
        if(mm==null)return null;
        try{var id=ModId.of(k.type);return "solarsim".equals(id.namespace())?null:mm.registries().craft().get(id).orElse(null);}
        catch(IllegalArgumentException e){return null;}
    }
    static boolean validAmounts(Map<ModId,Double> amounts) {
        var mm=ModManager.get();
        if(mm==null)return false;
        for(var e:amounts.entrySet())if(!mm.registries().resources().contains(e.getKey())||
            !Double.isFinite(e.getValue())||e.getValue()<0)return false;
        return true;
    }
    static boolean affordable(Civ c,Map<ModId,Double> amounts,double scale) {
        c.modState.vanilla=c.res;
        for(var e:amounts.entrySet())if(c.modState.getResource(e.getKey())<e.getValue()*scale)return false;
        return true;
    }
    static void apply(Civ c,Map<ModId,Double> amounts,double scale) {
        for(var e:amounts.entrySet())c.modState.addResource(e.getKey(),e.getValue()*scale);
    }
    static String buildBlock(Civ c,CraftDef d,int sys) {
        if(!definitions().contains(d))return "Mod not active";
        String wait=Ages.opens(c,d.id().namespace());
        if(wait!=null)return wait;
        if(!c.hasPort(sys))return "Requires a spaceport";
        if(d.requiredTech()!=null&&!ModGameplay.unlocked(c,d.requiredTech()))return "Requires "+d.requiredTech().path();
        var mm=ModManager.get();
        for(var t:mm.registries().techs().all())if(t.unlocksCraft().contains(d.id())&&!ModGameplay.unlocked(c,t.id()))
            return "Requires "+t.name();
        if(!Double.isFinite(d.speed())||!Double.isFinite(d.hull())||!validAmounts(d.buildCosts())||
            !validAmounts(d.dailyUpkeep())||!validAmounts(d.dailyProduction()))return "Invalid craft definition";
        if(c.modState.craft.size()>=1000)return "Craft limit reached";
        return affordable(c,d.buildCosts(),1)?null:"Insufficient resources";
    }
    static Craft build(Civ c,CraftDef d,int sys) {
        if(buildBlock(c,d,sys)!=null)return null;
        apply(c,d.buildCosts(),-1);
        var k=new Craft();k.type=d.id().toString();k.system=sys;k.hull=d.hull();
        c.modState.craft.add(k);
        return k;
    }
    static Craft state(Civ c,Civ.CraftRec body) {
        if(body==null||body.kind!=Civ.K_MOD||body.modInstance==null)return null;
        for(var k:c.modState.craft)if(body.modInstance.equals(k.instance))return k;
        return null;
    }
    static Civ.CraftRec nativeRecord(Civ c,Craft k) {
        for(var body:c.crafts)if(body.kind==Civ.K_MOD&&k.instance.equals(body.modInstance))return body;
        return null;
    }
    static void attach(Civ c,Craft k,CraftDef d) {
        if(nativeRecord(c,k)!=null){k.nativeLinked=true;return;}
        var body=new Civ.CraftRec();
        body.kind=Civ.K_MOD;body.modInstance=k.instance;body.sys=k.system;
        body.name=d.name()+" #"+k.instance.substring(0,12);
        body.dv=c.craftDv(Civ.K_MOD);
        body.rx=Double.NaN;body.inbound=true;
        c.crafts.add(body);k.nativeLinked=true;
    }
    static void detach(Civ c,Craft k) {
        var body=nativeRecord(c,k);
        if(body!=null){c.crafts.remove(body);c.destroyed.add(body);}
        k.nativeLinked=false;
    }
    /** Reconcile native bodies after save load and before each authoritative tick. */
    static void syncNative(Civ c) {
        for(var it=c.modState.craft.iterator();it.hasNext();){
            var k=it.next();var d=definition(k);var body=nativeRecord(c,k);
            if(k.nativeLinked&&body==null){it.remove();continue;} // collision, war, lost system
            if(body!=null)k.system=body.sys;
            if(d==null||!k.launched||k.destination>=0){detach(c,k);continue;}
            attach(c,k,d);
        }
        // A native body with no extension state is never allowed to become a free craft.
        for(var it=c.crafts.iterator();it.hasNext();){
            var body=it.next();
            if(body.kind==Civ.K_MOD&&state(c,body)==null){it.remove();c.destroyed.add(body);}
        }
    }
    static boolean launch(Civ c,Craft k) {
        if(!c.modState.craft.contains(k)||k.launched||definition(k)==null||!c.hasPort(k.system))return false;
        k.launched=true;attach(c,k,definition(k));return true;
    }
    static double attack(CraftDef d) {
        var mm=ModManager.get();return mm==null||d==null?0:mm.registries().craftAttack(d.id());
    }
    static double combatPower(Civ c,Craft k,int sys) {
        var d=definition(k);var body=nativeRecord(c,k);
        if(d==null||body==null||!k.launched||k.destination>=0||body.blackout>0||
            (sys>=0&&body.sys!=sys)||k.hull<=0||!affordable(c,d.dailyUpkeep(),1))return 0;
        return attack(d)*Math.min(1,k.hull/d.hull());
    }
    static double frontPower(Civ c,int sys) {
        double total=0;for(var k:c.modState.craft)total+=combatPower(c,k,sys);
        return total;
    }
    static boolean canDeclare(Civ c) {
        for(var k:c.modState.craft){var d=definition(k);if(d!=null&&!d.orbitalStation()&&combatPower(c,k,-1)>0)return true;}
        return false;
    }
    /** Only combat-equipped craft at the current front take their share of battle losses. */
    static void combatDamage(Civ c,int sys,double damage) {
        double total=frontPower(c,sys);
        if(total<=0||!Double.isFinite(damage)||damage<=0)return;
        for(var it=c.modState.craft.iterator();it.hasNext();){
            var k=it.next();double power=combatPower(c,k,sys);
            if(power<=0)continue;
            k.hull=Math.max(0,k.hull-damage*(power/total));
            if(k.hull<=0){
                var d=definition(k);c.events.add((d==null?k.type:d.name())+" destroyed at the war front");
                c.hooks.lost(k,"war");
                detach(c,k);it.remove();
            }
        }
    }
    static boolean canEnter(Civ c,Craft k,int target) {
        if(!War.closedLanes(c).contains(target))return true;
        var enemy=War.closer(c,target);var d=definition(k);
        return enemy!=null&&enemy.war&&d!=null&&!d.orbitalStation()&&attack(d)>0&&
            c.galaxyRef!=null&&!Chokes.closedToYou(c,c.galaxyRef).contains(target);
    }
    static boolean move(Civ c,Craft k,int target) {
        var d=definition(k);var g=c.galaxyRef;
        var body=nativeRecord(c,k);if(body!=null)k.system=body.sys;
        if(!c.modState.craft.contains(k)||d==null||d.orbitalStation()||!k.launched||k.destination>=0||
            g==null||target<0||target>=g.systems.size()||k.system<0||k.system>=g.systems.size()||
            target==k.system||!c.seen.contains(target)&&!c.visited.contains(target))return false;
        if(!canEnter(c,k,target))return false;
        var closed=War.closedLanes(c);closed.remove(k.system);closed.remove(target);
        int[] route=g.routeAvoiding(k.system,target,closed,Chokes.wormShutToYou(c,g));
        if(route.length<2)return false;
        // Registry speed is measured in lane hops/day; apply existing craft-speed modifiers.
        double speed=d.speed()*c.fx.of(ModEffects.CRAFT_SPEED);
        if(!Double.isFinite(speed)||speed<=0)return false;
        detach(c,k);k.destination=target;k.remaining=Math.max(0.25,(route.length-1)/speed);
        return true;
    }
    static void tick(Civ c,double dt) {
        if(!Double.isFinite(dt)||dt<=0)return;
        syncNative(c);
        c.modState.vanilla=c.res;
        for(var k:c.modState.craft){
            var d=definition(k);
            // Missing/disabled mod: preserve the instance without running its behavior.
            if(d==null||!k.launched||!validAmounts(d.dailyUpkeep())||!validAmounts(d.dailyProduction()))continue;
            var body=nativeRecord(c,k);if(body!=null&&body.blackout>0)continue;
            if(!affordable(c,d.dailyUpkeep(),dt))continue;
            apply(c,d.dailyUpkeep(),-dt);
            if(k.destination>=0){
                k.remaining=Math.max(0,k.remaining-dt);
                if(k.remaining==0){
                    if(canEnter(c,k,k.destination)){
                        k.system=k.destination;c.visited.add(k.system);c.seen.add(k.system);
                    }
                    k.destination=-1;attach(c,k,d);
                }
            }else apply(c,d.dailyProduction(),dt);
        }
    }
}
