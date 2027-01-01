package net.notaglitch.SolarSim;

import static org.junit.Assert.*;
import java.io.File;
import java.nio.file.Files;
import java.util.List;
import net.notaglitch.SolarSim.mods.*;
import net.notaglitch.solarsim.api.ModId;
import net.notaglitch.solarsim.api.ModPlatform;
import org.junit.Before;
import org.junit.Rule;
import org.junit.Test;
import org.junit.rules.TemporaryFolder;

/** Integration with the actual Antimatter Frontier declarative definitions. */
public class AntimatterFrontierTest {
    @Rule public final TemporaryFolder tmp = new TemporaryFolder();
    @Before public void zipReader() { JvmArchiveReader.install(); }

    @Test public void speciesResourcesAndResearchWorkTogether() throws Exception {
        File mods=tmp.newFolder("mods"), dev=tmp.newFolder("dev");
        try(var in=getClass().getResourceAsStream("/antimatter_frontier.ssmod")){
            assertNotNull(in); Files.copy(in,dev.toPath().resolve("antimatter_frontier.ssmod"));
        }
        ModManager old=ModManager.get();
        ModManager mm=new ModManager(new JvmModBackend(ModPlatform.DESKTOP,mods,tmp.newFolder("cache"),List.of(dev),null,null));
        ModManager.install(mm);
        try {
            mm.scanInstalledMods();
            var species=mm.previewSpeciesForSlot(1);
            assertEquals(1,species.size());
            assertEquals("Crystalline",species.get(0).name());
            assertTrue(mm.registries().species().get(species.get(0).id()).isEmpty());
            assertTrue(mm.activateForWorldSlot(1).isEmpty());
            Civ civ=Civ.found(0,"Sol","Earth",10,Civ.SP_TERRESTRIAL);
            civ.modState.customSpeciesId=species.get(0).id().toString();
            civ.modState.vanilla=civ.res;
            mm.initializeCustomResources(civ.modState);
            mm.refreshEffects(civ.modState,civ.fx,true);
            assertEquals("Crystalline",civ.speciesName());
            assertEquals(1,civ.speciesZoneFit(Civ.Z_ROCK),1e-9);
            assertEquals(1.15,civ.fx.of(ModEffects.SCIENCE),1e-9);
            assertTrue(civ.canSettle(0));
            var ore=ModGameplay.resources().get(0);
            assertEquals("Antimatter",ore.displayName());
            assertEquals(12,ModGameplay.stock(civ,ore),1e-9);
            mm.applyDailyCustomResources(civ.modState,1);
            assertEquals(12.5,ModGameplay.stock(civ,ore),1e-9);
            var tech=ModGameplay.techs().get(0);
            assertFalse(ModGameplay.research(civ,tech));
            civ.tech[Civ.AGE_TECH[1]]=true;civ.tech[Civ.AGE_TECH[2]]=true;
            civ.res[Civ.SCI]=200;
            assertTrue(ModGameplay.research(civ,tech));
            assertEquals(20,civ.res[Civ.SCI],1e-9);
            assertFalse(ModGameplay.research(civ,tech));
            mm.refreshEffects(civ.modState,civ.fx,true);
            assertEquals(1.4,civ.fx.of(ModEffects.CRAFT_SPEED),1e-9);
            mm.fireRuleTrigger("day_elapsed",30,null,null,ModWatch.speciesId(civ),civ.modState,true,s->{},s->{});
            assertEquals(14.5,ModGameplay.stock(civ,ore),1e-9);
            civ.colonies.get(0).port=true;civ.res[Civ.CR]=100;
            assertTrue(ModGameplay.trade(civ,ore,true,1));
            assertEquals(75,civ.res[Civ.CR],1e-9);
            assertTrue(ModGameplay.trade(civ,ore,false,1));
            assertEquals(100,civ.res[Civ.CR],1e-9);
            Civ reload=Civ.found(0,"Sol","Earth",10,Civ.SP_TERRESTRIAL);
            reload.modState.load(civ.modState.toJson());
            assertEquals("Crystalline",reload.speciesName());
            assertTrue(ModGameplay.unlocked(reload,tech.id()));
            assertEquals(14.5,ModGameplay.stock(reload,ore),1e-9);
            assertNull(ModGameplay.explore(civ,19,0.5));
            var event=ModGameplay.explore(civ,20,0.5);
            assertNotNull(event);
            assertEquals("Unusual Energy Signature",event.title());
            reload.modState.load(civ.modState.toJson());
            assertEquals(event,ModGameplay.pendingEvent(reload));
            assertTrue(ModGameplay.chooseEvent(civ,event,event.choices().get(0)));
            assertEquals(17.5,ModGameplay.stock(civ,ore),1e-9);
            assertFalse(ModGameplay.chooseEvent(civ,event,event.choices().get(0)));
            assertNull(ModGameplay.explore(civ,21,0.5));
            var craft=ModCraft.definitions().get(0);
            assertEquals("Antimatter Cruiser",craft.name());
            civ.res[Civ.METAL]=500;civ.res[Civ.CR]=100;
            double oreBefore=ModGameplay.stock(civ,ore);
            var ship=ModCraft.build(civ,craft,civ.homeSys);
            assertNotNull(ship);
            assertEquals(380,civ.res[Civ.METAL],1e-9);
            assertEquals(oreBefore-10,ModGameplay.stock(civ,ore),1e-9);
            assertEquals(320,ship.hull,1e-9);
            assertTrue(ModCraft.launch(civ,ship));
            assertFalse(ModCraft.launch(civ,ship));
            var nativeBody=ModCraft.nativeRecord(civ,ship);
            assertNotNull(nativeBody);assertEquals(Civ.K_MOD,nativeBody.kind);
            assertEquals(ship.instance,nativeBody.modInstance);
            var nativeReload=Civ.load(civ.save());
            nativeReload.modState.load(civ.modState.toJson());
            ModCraft.syncNative(nativeReload);
            assertEquals(1,nativeReload.modState.craft.size());
            assertNotNull(ModCraft.nativeRecord(nativeReload,nativeReload.modState.craft.get(0)));
            assertEquals(1,nativeReload.crafts.size());
            nativeReload.crafts.clear();
            ModCraft.syncNative(nativeReload);
            assertTrue(nativeReload.modState.craft.isEmpty());
            double science=civ.res[Civ.SCI],credits=civ.res[Civ.CR];
            ModCraft.tick(civ,1);
            assertEquals(science+2,civ.res[Civ.SCI],1e-9);
            assertEquals(credits-5,civ.res[Civ.CR],1e-9);
            var galaxy=new Galaxy("Craft Test",4321L,Galaxy.T_SPIRAL,65,20,1,Galaxy.GEN);
            civ.galaxyRef=galaxy;
            int target=galaxy.neighbors[civ.homeSys][0];
            civ.seen.add(target);
            assertTrue(ModCraft.move(civ,ship,target));
            assertNull(ModCraft.nativeRecord(civ,ship));
            assertFalse(ModCraft.move(civ,ship,target));
            reload.modState.load(civ.modState.toJson());
            assertEquals(1,reload.modState.craft.size());
            var saved=reload.modState.craft.get(0);
            assertEquals(ship.type,saved.type);assertEquals(target,saved.destination);
            assertEquals(ship.remaining,saved.remaining,1e-9);
            ModCraft.tick(civ,1);
            assertEquals(target,ship.system);
            assertEquals(-1,ship.destination);
            assertTrue(civ.visited.contains(target));
            assertEquals(target,ModCraft.nativeRecord(civ,ship).sys);
            assertEquals(0,ModCraft.frontPower(civ,target),0);
            mm.deactivateMod("antimatter_frontier");
            double sciAfter=civ.res[Civ.SCI];
            ModCraft.tick(civ,1);
            assertEquals(sciAfter,civ.res[Civ.SCI],1e-9);
            assertEquals(1,civ.modState.craft.size());
            assertNull(ModCraft.nativeRecord(civ,ship));
            mm.refreshEffects(civ.modState,civ.fx,true);
            assertEquals(1,civ.fx.of(ModEffects.SCIENCE),1e-9);
            assertEquals(1,civ.fx.of(ModEffects.CRAFT_SPEED),1e-9);
        } finally { ModManager.install(old); }
    }

    @Test public void vanillaRegistryAndScopedExtensions() {
        var registry=new GameContentRegistry();
        assertEquals(Civ.TECHS.length,registry.techs().all().size());
        assertEquals(Civ.K_MOD-1,registry.craft().all().size());
        var credits=ModId.of("solarsim:credits");
        var original=registry.resources().get(credits).orElseThrow();
        try{registry.scoped("custom").resources().register(credits,original);fail("foreign write");}
        catch(IllegalArgumentException expected){}
        try{registry.resources().register(credits,original);fail("duplicate write");}
        catch(IllegalArgumentException expected){}
        try{registry.removeMod("solarsim");fail("reserved namespace removal");}
        catch(IllegalArgumentException expected){}
        registry.resetToVanilla();
        assertEquals(original,registry.resources().get(credits).orElseThrow());
        assertEquals(Civ.TECHS.length,registry.techs().all().size());
    }

    @Test public void combatCraftLoseHullAndDoNotBecomeFreeVanillaShips() throws Exception {
        var old=ModManager.get();
        var mm=new ModManager(new JvmModBackend(ModPlatform.SERVER,tmp.newFolder("armed"),tmp.newFolder("armed-cache"),List.of(),null,null));
        ModManager.install(mm);
        try {
            mm.registries().loadDataFromArchive("armed",ModRulesTest.mod("data/craft/escort.json",
                "{\"id\":\"armed:escort\",\"name\":\"Escort\",\"hull\":100,\"speed\":1,\"combat\":{\"attackPower\":5}}"));
            var d=mm.registries().craft().get(ModId.of("armed:escort")).orElseThrow();
            var c=Civ.found(0,"Sol","Earth",10,Civ.SP_TERRESTRIAL);c.colonies.get(0).port=true;
            var k=ModCraft.build(c,d,0);assertNotNull(k);assertTrue(ModCraft.launch(c,k));
            assertEquals(5,ModCraft.frontPower(c,0),1e-9);assertEquals(0,ModCraft.frontPower(c,1),0);
            ModCraft.combatDamage(c,1,50);assertEquals(100,k.hull,0);
            ModCraft.combatDamage(c,0,50);assertEquals(50,k.hull,0);
            assertEquals(2.5,ModCraft.frontPower(c,0),1e-9);
            var galaxy=new Galaxy("War Test",4321L,Galaxy.T_SPIRAL,65,20,1,Galaxy.GEN);
            c.galaxyRef=galaxy;
            var enemy=new Civ.Rival();enemy.id=1;enemy.name="Rival";enemy.polity="Union";
            enemy.war=true;enemy.frontMine=true;enemy.frontSys=0;enemy.frontBody=c.homeBody;enemy.fleet=5;
            c.rivals.add(enemy);
            double hullBefore=k.hull;
            War.day(c,galaxy,enemy,1,new java.util.Random(1));
            assertTrue("front battle damages participating mod craft",k.hull<hullBefore);
            ModCraft.combatDamage(c,0,100);assertTrue(c.modState.craft.isEmpty());assertTrue(c.crafts.isEmpty());
        }finally{ModManager.install(old);}
    }

    @Test public void overridesRequireExplicitGrantAndRevertOnUnload() throws Exception {
        var r=new GameContentRegistry();
        var id=ModId.of("solarsim:station");var credits=ModId.of("solarsim:credits");
        double base=r.effectiveCraftCosts(id).get(credits);
        byte[] proposal=ModRulesTest.mod("data/overrides/craft/station.json",
            "{\"target\":\"solarsim:station\",\"buildCosts\":{\"solarsim:credits\":12}}");
        r.loadDataFromArchive("a",proposal);r.loadDataFromArchive("b",proposal);
        assertEquals(base,r.effectiveCraftCosts(id).get(credits),0);
        assertTrue(r.proposedCraftCosts("a").contains(id));assertTrue(r.approveCraftCosts("a",id));
        assertEquals(12,r.effectiveCraftCosts(id).get(credits),0);
        assertFalse(r.approveCraftCosts("b",id));r.removeMod("a");
        assertEquals(base,r.effectiveCraftCosts(id).get(credits),0);
        assertTrue(r.approveCraftCosts("b",id));r.revokeCraftCosts("b",id);
        assertEquals(base,r.effectiveCraftCosts(id).get(credits),0);
    }

    @Test public void saveLocalGrantsPersistAndRejectChangedProposals() throws Exception {
        var r=new GameContentRegistry();
        var id=ModId.of("solarsim:station");var credits=ModId.of("solarsim:credits");
        var a=new ModCivState();var b=new ModCivState();
        double base=r.effectiveCraftCosts(id,a).get(credits);
        byte[] proposal=ModRulesTest.mod("data/overrides/craft/station.json",
            "{\"target\":\"solarsim:station\",\"buildCosts\":{\"solarsim:credits\":12}}");
        r.loadDataFromArchive("a",proposal);r.loadDataFromArchive("b",proposal);
        var pa=r.overrideProposals().stream().filter(p->p.owner().equals("a")).findFirst().orElseThrow();
        var pb=r.overrideProposals().stream().filter(p->p.owner().equals("b")).findFirst().orElseThrow();
        assertTrue(r.approveOverride(a,pa));assertFalse(r.approveOverride(a,pb));
        assertEquals(12,r.effectiveCraftCosts(id,a).get(credits),0);
        assertEquals(base,r.effectiveCraftCosts(id,b).get(credits),0);
        a=ModCivState.fromJson(a.toJson());
        assertEquals(12,r.effectiveCraftCosts(id,a).get(credits),0);
        r.removeMod("a");assertEquals(base,r.effectiveCraftCosts(id,a).get(credits),0);
        r.loadDataFromArchive("a",ModRulesTest.mod("data/overrides/craft/station.json",
            "{\"target\":\"solarsim:station\",\"buildCosts\":{\"solarsim:credits\":13}}"));
        assertEquals(base,r.effectiveCraftCosts(id,a).get(credits),0);
        assertTrue(r.revokeOverride(a,pa.key()));assertTrue(r.approveOverride(a,pb));
        assertEquals(12,r.effectiveCraftCosts(id,a).get(credits),0);
        var tech=java.util.Arrays.stream(Civ.TECHS).filter(t->t.sci>0).findFirst().orElseThrow();
        var techId=ModId.of(ModWatch.techId(tech.id));
        r.loadDataFromArchive("a",ModRulesTest.mod("data/overrides/tech/research.json",
            "{\"target\":\""+techId+"\",\"scienceCost\":42}"));
        var pt=r.overrideProposals().stream().filter(p->p.key().startsWith("tech_cost|")).findFirst().orElseThrow();
        assertEquals(tech.sci,r.effectiveTechScienceCost(techId,a,tech.sci),0);
        assertTrue(r.approveOverride(a,pt));assertEquals(42,r.effectiveTechScienceCost(techId,a,tech.sci),0);
        assertEquals(tech.sci,r.effectiveTechScienceCost(techId,b,tech.sci),0);
        assertTrue(r.revokeOverride(a,pt.key()));assertEquals(tech.sci,r.effectiveTechScienceCost(techId,a,tech.sci),0);
    }

    @Test public void approvedPropertiesAffectActualGameplayWithoutChangingOtherSaves() throws Exception {
        var old=ModManager.get();
        var mm=new ModManager(new JvmModBackend(ModPlatform.DESKTOP,tmp.newFolder("property-mods"),tmp.newFolder("property-cache"),List.of(),null,null));
        ModManager.install(mm);
        try {
            var r=mm.registries();
            var a=Civ.found(0,"Sol","Earth",10,Civ.SP_TERRESTRIAL);
            var b=Civ.found(0,"Sol","Earth",10,Civ.SP_TERRESTRIAL);
            double originalCap=a.baseCap(10,4,new double[]{0,1,0},false);
            double originalBuy=a.buyPrice(Civ.FOOD);
            double farm=a.farmYield(a.colonies.get(0),1);
            assertArrayEquals(Civ.farmCost(0),a.effectiveFarmCost(0),0);
            r.loadDataFromArchive("farmmod",ModRulesTest.mod("data/overrides/building/farm.json",
                "{\"target\":\"solarsim:farm\",\"properties\":{\"creditsPerLevel\":8,\"outputMultiplier\":2}}"));
            r.loadDataFromArchive("minemod",ModRulesTest.mod("data/overrides/building/mine.json",
                "{\"target\":\"solarsim:mine\",\"properties\":{\"structuralsPerLevel\":7}}"));
            r.loadDataFromArchive("speciesmod",ModRulesTest.mod("data/overrides/species/terrestrial.json",
                "{\"target\":\""+net.notaglitch.solarsim.api.registry.VanillaIds.SP_TERRESTRIAL+"\",\"properties\":{\"landFit\":0.5}}"));
            r.loadDataFromArchive("economymod",ModRulesTest.mod("data/overrides/economy/food.json",
                "{\"target\":\"solarsim:food\",\"properties\":{\"tradeMultiplier\":3}}"));
            r.loadDataFromArchive("resmod",ModRulesTest.mod("data/overrides/resource/science.json",
                "{\"target\":\"solarsim:science\",\"properties\":{\"colonyOutputMultiplier\":2}}"));
            assertEquals(30,a.effectiveFarmCost(0)[0],0);
            assertEquals(originalCap,a.baseCap(10,4,new double[]{0,1,0},false),0);
            for(var p:r.overrideProposals())assertTrue(r.approveOverride(a.modState,p));
            assertEquals(8,a.effectiveFarmCost(0)[0],0);
            assertEquals(7,a.effectiveMineUpgradeCost(1)[2],0);
            assertEquals(farm*2,a.farmYield(a.colonies.get(0),1),1e-9);
            assertEquals(originalCap/2,a.baseCap(10,4,new double[]{0,1,0},false),1e-9);
            assertEquals(originalBuy*3,a.buyPrice(Civ.FOOD),1e-9);
            assertEquals(30,b.effectiveFarmCost(0)[0],0);
            assertEquals(originalCap,b.baseCap(10,4,new double[]{0,1,0},false),0);
            assertEquals(originalBuy,b.buyPrice(Civ.FOOD),0);
            assertEquals(2,VanillaContent.colonyOutput(a,Civ.SCI),0);
            assertEquals(1,VanillaContent.colonyOutput(b,Civ.SCI),0);
            var c=Civ.found(0,"Sol","Earth",10,Civ.SP_TERRESTRIAL);
            var d=Civ.found(0,"Sol","Earth",10,Civ.SP_TERRESTRIAL);
            var resource=r.overrideProposals().stream().filter(p->p.owner().equals("resmod")).findFirst().orElseThrow();
            assertTrue(r.approveOverride(c.modState,resource));
            c.tick(1,world->new double[]{1,1,1,1});
            d.tick(1,world->new double[]{1,1,1,1});
            double normalScience=d.colonies.get(0).net[Civ.SCI];
            assertTrue(normalScience>0);
            assertEquals(normalScience*2,c.colonies.get(0).net[Civ.SCI],1e-9);
            var received=ModCivState.fromJson(mm.stateForClients(c.modState));
            assertTrue(r.isApproved(received,resource));
            a.modState.load(a.modState.toJson());assertEquals(8,a.effectiveFarmCost(0)[0],0);
            r.removeMod("farmmod");assertEquals(30,a.effectiveFarmCost(0)[0],0);
            try{r.loadDataFromArchive("bad",ModRulesTest.mod("data/overrides/species/invalid.json",
                "{\"target\":\""+net.notaglitch.solarsim.api.registry.VanillaIds.SP_TERRESTRIAL+"\",\"properties\":{\"landFit\":2}}"));fail("invalid affinity accepted");}
            catch(IllegalArgumentException expected){}
        } finally {ModManager.install(old);}
    }

    @Test public void dedicatedPolicyOverridesPlayerGrantsAndSurvivesReload() throws Exception {
        var r=new GameContentRegistry();
        var id=ModId.of("solarsim:farm");var a=new ModCivState();var b=new ModCivState();
        r.loadDataFromArchive("a",ModRulesTest.mod("data/overrides/building/farm.json",
            "{\"target\":\"solarsim:farm\",\"properties\":{\"creditsPerLevel\":8}}"));
        var p=r.overrideProposals().get(0);
        assertTrue(r.approveOverride(a,p));
        assertEquals(8,r.effectiveNumeric("building",id,"creditsPerLevel",a,30),0);
        r.loadServerOverridePolicy("");
        assertEquals(30,r.effectiveNumeric("building",id,"creditsPerLevel",a,30),0);
        assertFalse(r.approveOverride(b,p));
        assertTrue(r.approveServerOverride(p));
        assertEquals(8,r.effectiveNumeric("building",id,"creditsPerLevel",a,30),0);
        assertEquals(8,r.effectiveNumeric("building",id,"creditsPerLevel",b,30),0);
        assertFalse(r.revokeOverride(a,p.key()));
        String policy=r.serverOverridePolicyJson();r.resetToVanilla();r.loadServerOverridePolicy(policy);
        assertEquals(30,r.effectiveNumeric("building",id,"creditsPerLevel",b,30),0);
        r.loadDataFromArchive("a",ModRulesTest.mod("data/overrides/building/farm.json",
            "{\"target\":\"solarsim:farm\",\"properties\":{\"creditsPerLevel\":8}}"));
        assertEquals(8,r.effectiveNumeric("building",id,"creditsPerLevel",b,30),0);
        assertTrue(r.revokeServerOverride(p.key()));assertEquals(30,r.effectiveNumeric("building",id,"creditsPerLevel",a,30),0);
    }

    /** what a mod adds to a whole colony stands in its first city, with rooms that fit what it makes */
    @Test public void itsBuildingsOpenInTheCity() throws Exception {
        File dev=tmp.newFolder();
        try(var in=getClass().getResourceAsStream("/antimatter_frontier.ssmod")){ Files.copy(in,dev.toPath().resolve("antimatter_frontier.ssmod")); }
        try(var zip=new java.util.zip.ZipOutputStream(Files.newOutputStream(dev.toPath().resolve("plants.ssmod")))){
            String[][] files={{"mod.json","{'id':'plants','name':'Plants','version':'1.0.0','apiVersion':'0.2.0','side':'universal','platforms':['desktop','server']}"},
                {"data/buildings/ring.json","{'id':'ring','name':'Containment Ring','costs':{'solarsim:credits':1},'dailyProduction':{'antimatter_frontier:antimatter':0.6}}"},
                {"data/buildings/burner.json","{'id':'burner','name':'Annihilation Plant','costs':{'solarsim:credits':1},'upkeep':{'antimatter_frontier:antimatter':0.8},'dailyProduction':{'solarsim:credits':14,'solarsim:science':1},'maxLevel':3}"},
                {"data/buildings/archive.json","{'id':'archive','name':'Archive','costs':{'solarsim:credits':1},'dailyProduction':{'solarsim:science':1}}"}};
            for(String[] f:files){ zip.putNextEntry(new java.util.zip.ZipEntry(f[0])); zip.write(f[1].replace('\'','"').getBytes(java.nio.charset.StandardCharsets.UTF_8)); zip.closeEntry(); }
        }
        ModManager old=ModManager.get();
        ModManager mm=new ModManager(new JvmModBackend(ModPlatform.DESKTOP,tmp.newFolder(),tmp.newFolder(),List.of(dev),null,null));
        ModManager.install(mm);
        SimView v=null;
        try {
            mm.scanInstalledMods();
            v=new SimView(new android.content.Context());
            v.desktopSetSize(1280,720);
            v.screen=1;
            v.openCreate();
            v.cSpecies=Civ.SP_TERRESTRIAL;
            v.cStars=150;
            v.cSeed=61;
            v.cDirty=true;
            v.createGalaxy();
            var c=v.civ;
            var here=new java.util.LinkedHashMap<String,Integer>();
            here.put("plants:ring",1);here.put("plants:burner",2);
            c.modState.buildings.put(ModBuildings.place(c.homeColony()),here);
            Object[][] want={{"plants:ring",CityArt.FACTORY,"Containment Ring"},{"plants:burner",CityArt.FACTORY,"Annihilation Plant"}};
            for(Object[] w:want){
                assertTrue((String)w[0],v.civView.map.visit(null,"",(String)w[0]));
                Street.Lot l=v.civView.map.inside.chosen;
                assertEquals(w[0],l.extra.id);
                assertEquals(w[1],l.spec.kit);
                assertEquals(w[2],l.extra.name);
                assertTrue("it opens",CityView.opens(l));
            }
            assertTrue(v.civView.map.inside.chosen.extra.note.startsWith("Level 2"));
            assertFalse("not built",v.civView.map.visit(null,"","plants:archive"));
            here.put("plants:archive",1);
            assertTrue(v.civView.map.visit(null,"","plants:archive"));
            assertEquals(CityArt.LAB,v.civView.map.inside.chosen.spec.kit);
        } finally { if(v!=null&&v.civ!=null)SimHooks.leave(v.civ); ModManager.install(old); }
    }

    @Test public void foreignNamespaceCannotOverwriteVanilla() throws Exception {
        var registry=new GameContentRegistry();
        byte[] data=ModRulesTest.mod("data/resources/ore.json","{\"id\":\"solarsim:credits\",\"name\":\"Hijacked\"}");
        try {registry.loadDataFromArchive("bad",data);fail("foreign namespace accepted");}
        catch(IllegalArgumentException expected) {}
        assertEquals("Credits",registry.resources().get(ModId.of("solarsim:credits")).orElseThrow().displayName());
    }
}