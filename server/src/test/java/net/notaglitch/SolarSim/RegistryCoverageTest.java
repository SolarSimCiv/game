package net.notaglitch.SolarSim;

import static org.junit.Assert.*;

import java.util.List;
import net.notaglitch.SolarSim.mods.*;
import net.notaglitch.solarsim.api.ModPlatform;
import org.junit.After;
import org.junit.Before;
import org.junit.Rule;
import org.junit.Test;
import org.junit.rules.TemporaryFolder;

/** snapshot2: the game's built-in content can be overridden, once approved, and mods can add buildings. */
public class RegistryCoverageTest {
    @Rule public final TemporaryFolder tmp = new TemporaryFolder();
    private ModManager old;
    private GameContentRegistry r;
    private Civ on, off;

    @Before public void setUp() throws Exception {
        old = ModManager.get();
        var mm = new ModManager(new JvmModBackend(ModPlatform.DESKTOP, tmp.newFolder("mods"), tmp.newFolder("cache"), List.of(), null, null));
        ModManager.install(mm);
        r = mm.registries();
        on = Civ.found(0, "Sol", "Earth", 10, Civ.SP_TERRESTRIAL);
        off = Civ.found(0, "Sol", "Earth", 10, Civ.SP_TERRESTRIAL);
    }

    @After public void tearDown() {
        ModManager.install(old);
    }

    private void load(String owner, String category, String target, String properties) throws Exception {
        r.loadDataFromArchive(owner, ModRulesTest.mod("data/overrides/" + category + "/file.json",
                "{\"target\":\"solarsim:" + target + "\",\"properties\":{" + properties + "}}"));
    }

    private void approveAll(Civ civ) {
        for (var p : r.overrideProposals()) assertTrue(p.key(), r.approveOverride(civ.modState, p));
    }

    @Test public void everyDeclaredPropertyFallsBackToTheGamesOwnValue() throws Exception {
        load("a", "warship", "warship", "\"creditsCost\":1"); // a proposal alone changes nothing
        assertEquals(War.SHIP_CR, War.shipCr(on), 0);
        assertArrayEquals(Civ.KIND_UPKEEP, VanillaContent.craftUpkeeps(on), 0);
        for (int k = 1; k < Civ.K_MOD; k++) assertEquals(Civ.KIND_MASS[k], VanillaContent.launchMass(on, k), 0);
        for (int p = 0; p < Civ.NPAYLOAD; p++) assertArrayEquals(Civ.PAYLOAD_COST[p], VanillaContent.payloadCost(on, p), 0);
        for (int o = 0; o < Civ.NOP; o++) {
            assertArrayEquals(Civ.opCost(o, 2), on.effectiveOpCost(o, 2), 0);
            for (int i = 0; i < Civ.NRES; i++) assertEquals(Civ.OP_OUT[o][i], VanillaContent.operationOutput(on, o, i), 0);
        }
        for (var p : r.numericProperties())
            assertEquals(p.toString(), p.base(), r.effectiveNumeric(p.category(), p.target(), p.field(), on.modState, Double.NaN), 0);
    }

    @Test public void craftPayloadsAndOperationsUseApprovedValues() throws Exception {
        load("craft", "spacecraft", "station", "\"upkeepPerDay\":9,\"launchMass\":2");
        load("pod", "payload", "mining_rig", "\"creditsCost\":5");
        load("scope", "payload", "telescope_base", "\"sciencePerDay\":6");
        load("op", "operation", "magma_tap", "\"creditsCost\":10,\"structuralsPerDay\":4");
        approveAll(on);
        assertEquals(9, VanillaContent.craftUpkeeps(on)[Civ.K_STATION], 0);
        assertEquals(Civ.KIND_UPKEEP[Civ.K_STATION], VanillaContent.craftUpkeeps(off)[Civ.K_STATION], 0);
        assertEquals(off.launchFuel(Civ.K_STATION, 5) * 2, on.launchFuel(Civ.K_STATION, 5), 1);
        assertEquals(5, on.payloadCost(Civ.P_MINE)[Civ.CR], 0);
        assertEquals(20, off.payloadCost(Civ.P_MINE)[Civ.CR], 0);
        assertEquals(6, VanillaContent.scopeScience(on), 0);
        assertEquals(20, on.effectiveOpCost(Civ.OP_MAGMA, 2)[Civ.CR], 0);
        assertEquals(4, VanillaContent.operationOutput(on, Civ.OP_MAGMA, Civ.METAL), 0);
        assertEquals(80, Civ.OP_COST[Civ.OP_MAGMA][Civ.CR], 0); // the shared table is never written to
        assertEquals(0.4, Civ.KIND_UPKEEP[Civ.K_STATION], 0);
    }

    @Test public void craftUpkeepReachesTheDailyBudget() throws Exception {
        for (Civ c : List.of(on, off)) {
            var k = new Civ.CraftRec();
            k.kind = Civ.K_STATION;
            k.name = "S";
            c.crafts.add(k);
        }
        load("craft", "spacecraft", "station", "\"upkeepPerDay\":10.4");
        approveAll(on);
        on.tick(1, w -> new double[]{1, 1, 1, 1});
        off.tick(1, w -> new double[]{1, 1, 1, 1});
        assertEquals(10, off.rate[Civ.CR] - on.rate[Civ.CR], 1e-6);
    }

    @Test public void warshipsAndDiplomacyUseApprovedValues() throws Exception {
        load("ship", "warship", "warship", "\"creditsCost\":50,\"structuralsCost\":100,\"creditsPerDay\":4,\"volatilesPerDay\":2");
        load("dip", "diplomacy", "relations", "\"giftCredits\":10,\"chartsCredits\":20,\"instituteCredits\":30,\"instituteResearchBonus\":0.5");
        approveAll(on);
        var design = new Design("W", Design.WARSHIP, Hull.IRON, Weapon.RAIL, Drive.AUTO);
        assertEquals(50, War.cost(on, design)[Civ.CR], 0);
        assertEquals(120, War.cost(off, design)[Civ.CR], 0);
        assertEquals(4, War.shipUpkeep(on), 0);
        assertEquals(2, War.shipUpkeepFuel(on), 0);
        on.fleet = off.fleet = 2;
        on.res[Civ.METAL] = off.res[Civ.METAL] = 0;
        assertNull(War.scrapShip(on));
        assertNull(War.scrapShip(off));
        assertEquals(30, on.res[Civ.METAL], 1e-9); // a cheaper ship can't be scrapped at a profit
        assertEquals(60, off.res[Civ.METAL], 1e-9);
        var rival = new Civ.Rival();
        rival.name = "T";
        on.res[Civ.CR] = 15;
        assertNull(Diplomacy.gift(on, rival));
        assertEquals(5, on.res[Civ.CR], 1e-9);
        off.res[Civ.CR] = 15;
        assertNotNull(Diplomacy.gift(off, rival));
        assertEquals(30, Diplomacy.instituteCr(on), 0);
        assertEquals(0.5, Diplomacy.instituteBonus(on), 0);
    }

    @Test public void npcRulesUseApprovedValues() throws Exception {
        load("rivals", "npc", "rivals", "\"homePopulation\":100,\"growthPerDay\":0,\"progressMultiplier\":0,\"maxWorldsBase\":0,\"maxWorldsPerAge\":1,\"fleetMultiplier\":3");
        load("pirates", "npc", "pirates", "\"firstDay\":5,\"launchIntervalDays\":2,\"maxRaiders\":0,\"baseDefense\":80");
        approveAll(on);
        var g = new Galaxy("T", 99L, 0, 160, 60, 1);
        Rivals.place(on, g, null);
        Rivals.place(off, g, null);
        assertFalse(on.rivals.isEmpty());
        assertEquals(on.rivals.size(), off.rivals.size());
        assertEquals(100, on.rcols.get(0).pop, 0);
        assertEquals(Rivals.HOME_POP, off.rcols.get(0).pop, 0);
        var ro = on.rivals.get(0);
        assertEquals(1, Rivals.maxWorlds(on, ro));
        assertEquals(5, Rivals.maxWorlds(off, off.rivals.get(0)));
        assertEquals((2 + 100 / 400.0) * War.theirMul(ro) * 3, War.theirPotential(on, ro), 1e-9);
        for (int d = 0; d < 20; d++) {
            Rivals.tick(on, g, 1, null);
            Rivals.tick(off, g, 1, null);
        }
        assertEquals(100, on.rcols.get(0).pop, 1e-9);
        assertEquals(1, ro.tech, 0);
        assertTrue(off.rcols.get(0).pop > Rivals.HOME_POP);
        assertTrue(off.rivals.get(0).tech > 1);
        assertEquals(0, Pirates.maxRaiders(on));
        assertEquals(2, Pirates.maxRaiders(off));
        on.pbaseHp = off.pbaseHp = 1;
        assertEquals(10 * Pirates.baseDef(off), Pirates.baseDef(on), 1e-6);
    }

    @Test public void conflictsChangedFilesRevocationAndSaves() throws Exception {
        load("a", "npc", "rivals", "\"fleetMultiplier\":3");
        load("b", "npc", "rivals", "\"warChanceMultiplier\":0");
        var a = r.overrideProposals().stream().filter(p -> p.owner().equals("a")).findFirst().orElseThrow();
        var b = r.overrideProposals().stream().filter(p -> p.owner().equals("b")).findFirst().orElseThrow();
        assertEquals("npc|solarsim:rivals", a.key());
        assertTrue(r.approveOverride(on.modState, a));
        assertFalse("two mods can't hold one target", r.approveOverride(on.modState, b));
        assertEquals(3, VanillaContent.rivals(on, "fleetMultiplier", 1), 0);
        // disabling the mod restores the game's value, and the grant is still in the save
        String save = on.modState.toJson();
        r.removeMod("a");
        r.removeMod("b");
        assertFalse(r.hasNumericProposals());
        assertEquals(1, VanillaContent.rivals(on, "fleetMultiplier", 1), 0);
        // the same file is approved again after a reload, a changed one is not
        off.modState.load(save);
        load("a", "npc", "rivals", "\"fleetMultiplier\":3");
        assertEquals(3, VanillaContent.rivals(off, "fleetMultiplier", 1), 0);
        r.removeMod("a");
        load("a", "npc", "rivals", "\"fleetMultiplier\":50");
        assertEquals(1, VanillaContent.rivals(off, "fleetMultiplier", 1), 0);
        assertTrue(r.revokeOverride(off.modState, a.key()));
        approveAll(off);
        assertEquals(50, VanillaContent.rivals(off, "fleetMultiplier", 1), 0);
        // a server's policy replaces what a save allows
        r.loadServerOverridePolicy("");
        assertEquals(1, VanillaContent.rivals(off, "fleetMultiplier", 1), 0);
        assertTrue(r.approveServerOverride(r.overrideProposals().get(0)));
        assertEquals(50, VanillaContent.rivals(on, "fleetMultiplier", 1), 0);
    }

    @Test public void technologiesUseApprovedValuesAtOnce() throws Exception {
        Civ.Tech cut = null;
        for (var t : Civ.TECHS) if (t.eff == Civ.E_UPKEEP) { cut = t; break; }
        assertNotNull(cut);
        for (Civ c : List.of(on, off)) {
            c.tech[cut.id] = true;
            c.tech[Civ.T_REUSABLE] = true;
        }
        double before = on.keep(Civ.E_UPKEEP);
        assertEquals(1 - cut.val, before, 1e-12);
        String cutId = ModWatch.techId(cut.id).substring("solarsim:".length()), reusable = ModWatch.techId(Civ.T_REUSABLE).substring("solarsim:".length());
        load("t", "technology", cutId, "\"effectValue\":0.5,\"exoticsCost\":7");
        load("u", "technology", reusable, "\"launchFuelMultiplier\":1.3");
        assertEquals(before, on.keep(Civ.E_UPKEEP), 0);
        approveAll(on);
        on.refreshMods(); // as every tick does, and the approval button
        assertEquals("no research needed for it to take hold", 0.5, on.keep(Civ.E_UPKEEP), 1e-12);
        assertEquals(before, off.keep(Civ.E_UPKEEP), 0);
        assertEquals(7, VanillaContent.techExotics(on, cut), 0);
        assertEquals(off.launchFuel(Civ.K_STATION, 50) * 2, on.launchFuel(Civ.K_STATION, 50), 2);
        assertTrue(r.revokeOverride(on.modState, "technology|solarsim:" + cutId));
        on.refreshMods();
        assertEquals(before, on.keep(Civ.E_UPKEEP), 0);
    }

    @Test public void materialsUnlocksAndShipsUseApprovedValues() throws Exception {
        load("k", "spacecraft", "station", "\"requiresResearch\":0,\"ironMaterial\":123");
        load("p", "payload", "mining_rig", "\"helium3Material\":4");
        load("v", "vessel", "freighter", "\"creditsCost\":3,\"mass\":5,\"waterMaterial\":2");
        load("h", "hull", "iron_hull", "\"cargoMultiplier\":3,\"toughness\":2,\"massMultiplier\":2");
        load("w", "weapon", "railgun", "\"strength\":" + 4 * Weapon.FIGHT[Weapon.RAIL] + ",\"raidRiskMultiplier\":0.1");
        on.tech[Civ.T_STATION] = off.tech[Civ.T_STATION] = false;
        approveAll(on);
        assertTrue(VanillaContent.craftUnlocked(on, Civ.K_STATION));
        assertFalse(VanillaContent.craftUnlocked(off, Civ.K_STATION));
        assertEquals(123, on.kindMats(Civ.K_STATION)[0], 0);
        assertEquals(4, on.payloadMats(Civ.P_MINE)[5], 0);
        var d = new Design("F", Logistics.V_FREIGHTER, Hull.IRON, Weapon.NONE, Drive.AUTO);
        assertEquals(3, d.cost(on)[Civ.CR], 0);
        assertEquals(Logistics.V_COST[Logistics.V_FREIGHTER][Civ.CR], d.cost(off)[Civ.CR], 0);
        assertEquals(10, d.mass(on), 1e-9);
        assertEquals(3 * d.cargo(off), d.cargo(on), 1e-9);
        var war = new Design("W", Design.WARSHIP, Hull.IRON, Weapon.RAIL, Drive.AUTO);
        assertEquals(1, war.power(off), 1e-9);
        assertEquals(8, war.power(on), 1e-9);
        assertEquals(0.1, VanillaContent.weaponRaid(on, Weapon.RAIL), 0);
    }

    @Test public void attitudesAndRivalSettlementUseApprovedValues() throws Exception {
        load("d", "diplomacy", "relations", "\"tradeAttitude\":-100");
        load("n", "npc", "rivals", "\"minCount\":1,\"maxCount\":1,\"reachBase\":4,\"lifelessWorldsAge\":0");
        approveAll(on);
        var g = new Galaxy("T", 99L, 0, 160, 60, 1);
        assertEquals(1, Rivals.count(on, g));
        assertTrue(Rivals.count(off, g) >= 2);
        Rivals.place(on, g, null);
        assertEquals(1, on.rivals.size());
        var rival = on.rivals.get(0);
        assertEquals(Rivals.reach(off, rival) + 3, Rivals.reach(on, rival));
        assertEquals(-100, VanillaContent.diplomacy(on, "tradeAttitude", Diplomacy.TRADE_MOOD), 0);
        assertEquals(Diplomacy.TRADE_MOOD, VanillaContent.diplomacy(off, "tradeAttitude", Diplomacy.TRADE_MOOD), 0);
    }

    private static final String SMELTER = "{\"id\":\"bld:smelter\",\"name\":\"Smelter\",\"costs\":{\"solarsim:credits\":10},"
            + "\"upkeep\":{\"solarsim:credits\":1},\"dailyProduction\":{\"solarsim:structurals\":2},\"maxLevel\":2}";

    @Test public void buildingsAreBuiltRunAndSaved() throws Exception {
        r.loadDataFromArchive("bld", ModRulesTest.mod("data/buildings/smelter.json", SMELTER));
        var d = ModBuildings.definitions().get(0);
        var home = on.colonies.get(0);
        assertTrue(home.settled);
        on.res[Civ.CR] = 35;
        on.res[Civ.METAL] = 0;
        assertTrue(ModBuildings.build(on, d, home));
        assertEquals(25, on.res[Civ.CR], 1e-9);
        assertTrue(ModBuildings.build(on, d, home));
        assertEquals("the second level costs twice the first", 5, on.res[Civ.CR], 1e-9);
        assertEquals("Highest level", ModBuildings.buildBlock(on, d, home));
        ModBuildings.tick(on, 1);
        assertEquals(4, on.res[Civ.METAL], 1e-9);
        assertEquals(3, on.res[Civ.CR], 1e-9);
        on.res[Civ.CR] = 1; // can't pay for both levels: idle, and never in debt for it
        ModBuildings.tick(on, 1);
        assertEquals(4, on.res[Civ.METAL], 1e-9);
        assertEquals(1, on.res[Civ.CR], 1e-9);
        off.modState.load(on.modState.toJson());
        assertEquals(2, ModBuildings.level(off, d, off.colonies.get(0)));
        r.removeMod("bld"); // disabled: kept in the save, does nothing
        off.res[Civ.CR] = 100;
        ModBuildings.tick(off, 1);
        assertEquals(100, off.res[Civ.CR], 0);
        assertFalse(off.modState.buildings.isEmpty());
        on.colonies.remove(home);
        ModBuildings.tick(on, 1);
        assertTrue("gone with its world", on.modState.buildings.isEmpty());
    }

    @Test public void badBuildingsAreRejected() throws Exception {
        for (String json : List.of(SMELTER.replace("\"maxLevel\":2", "\"maxLevel\":0"), SMELTER.replace("bld:smelter", "other:smelter"),
                SMELTER.replace("credits\":10", "credits\":-10"))) {
            try {
                r.loadDataFromArchive("bld", ModRulesTest.mod("data/buildings/smelter.json", json));
                fail(json);
            } catch (Exception expected) {
                assertTrue(expected instanceof IllegalArgumentException);
            }
        }
        assertTrue(ModBuildings.definitions().isEmpty());
    }

    @Test public void aVersusHostsPolicyStandsInForAPlayersOwn() throws Exception {
        load("a", "warship", "warship", "\"creditsCost\":1");
        approveAll(on);
        assertEquals(1, War.shipCr(on), 0);
        String policy = r.policyJson(on.modState);
        r.loadSessionPolicy(r.policyJson(off.modState));
        assertEquals("the host approved nothing", War.SHIP_CR, War.shipCr(on), 0);
        assertFalse(r.approveOverride(off.modState, r.overrideProposals().get(0)));
        r.loadSessionPolicy(policy);
        assertEquals(1, War.shipCr(off), 0);
        r.clearSessionPolicy();
        assertEquals(War.SHIP_CR, War.shipCr(off), 0);
        assertEquals(1, War.shipCr(on), 0);
    }

    @Test public void badTargetsAndValuesAreRejected() {
        String[][] bad = {{"npc", "rivals", "\"growthPerDay\":5"}, {"npc", "aliens", "\"growthPerDay\":0.01"},
                {"payload", "mining_rig", "\"sciencePerDay\":1"}, {"warship", "warship", "\"creditsCost\":-1"},
                {"operation", "magma_tap", "\"unknown\":1"}, {"weapon", "railgun", "\"strength\":0"}, {"hull", "wood", "\"toughness\":1"}, {"spacecraft", "station", "\"launchMass\":0"}};
        for (String[] b : bad) {
            try {
                load("bad", b[0], b[1], b[2]);
                fail(b[0] + "/" + b[1] + " " + b[2]);
            } catch (Exception expected) {
                assertTrue(expected instanceof IllegalArgumentException);
            }
        }
        assertFalse(r.hasNumericProposals());
    }
}
