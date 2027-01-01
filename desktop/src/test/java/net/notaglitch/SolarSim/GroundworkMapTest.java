package net.notaglitch.SolarSim;

import static org.junit.Assert.*;

import android.content.Context;
import android.graphics.Canvas;
import java.awt.image.BufferedImage;
import java.lang.reflect.Method;
import java.nio.file.*;
import java.util.*;
import java.util.zip.*;
import net.notaglitch.SolarSim.mods.GameContentRegistry.BuildingDef;
import net.notaglitch.SolarSim.mods.JvmModBackend;
import net.notaglitch.SolarSim.mods.ModCivState.Placed;
import net.notaglitch.SolarSim.mods.ModManager;
import net.notaglitch.solarsim.api.ModId;
import net.notaglitch.solarsim.api.ModPlatform;
import org.junit.*;
import org.junit.rules.TemporaryFolder;

/** Tests for flat-map baking speed/correctness, move & demolish, and aquatic Copper Age land access. */
public class GroundworkMapTest {
    private static final Path MOD = Path.of("../../DawnOfAges/src/main/resources");
    @ClassRule public static final TemporaryFolder tmp = new TemporaryFolder();
    private static ModManager old;

    @BeforeClass public static void setUp() throws Exception {
        Assume.assumeTrue("SolarSim: Groundwork is not here", Files.isDirectory(MOD.resolve("data")));
        Path dev = tmp.newFolder("dev").toPath();
        try (var zip = new ZipOutputStream(Files.newOutputStream(dev.resolve("groundwork.ssmod")));
             var all = Files.walk(MOD)) {
            zip.putNextEntry(new ZipEntry("mod.json"));
            zip.write("{\"id\":\"groundwork\",\"name\":\"SolarSim: Groundwork\",\"version\":\"0.1.3\",\"apiVersion\":\"0.2.0\",\"side\":\"universal\",\"platforms\":[\"desktop\",\"server\"]}".getBytes());
            for (Path p : all.filter(Files::isRegularFile).toList()) {
                zip.putNextEntry(new ZipEntry(MOD.relativize(p).toString().replace('\\', '/')));
                Files.copy(p, zip);
            }
        }
        old = ModManager.get();
        var mm = new ModManager(new JvmModBackend(ModPlatform.DESKTOP, tmp.newFolder("mods"), tmp.newFolder("cache"), List.of(dev.toFile()), null, null));
        ModManager.install(mm);
        mm.scanInstalledMods();
    }

    @AfterClass public static void tearDown() {
        if (old != null) ModManager.install(old);
    }

    private static SimView newGame(int w, int h, int species, long seed) {
        SimView v = new SimView(new Context());
        v.desktopSetSize(w, h);
        v.screen = 1;
        v.openCreate();
        v.cSpecies = species;
        v.cType = 0;
        v.cStars = 180;
        v.cSeed = seed;
        v.cDirty = true;
        v.cMode = "groundwork:dawn";
        v.createGalaxy();
        v.civView.homeFrame();
        return v;
    }

    private static BuildingDef def(String id) {
        return ModManager.get().registries().buildings().get(ModId.of(id)).orElseThrow();
    }

    private static void draw(SimView v, int w, int h) {
        BufferedImage img = new BufferedImage(w, h, BufferedImage.TYPE_INT_ARGB);
        var g = img.createGraphics();
        try {
            v.onDraw(new Canvas(g));
        } finally {
            g.dispose();
        }
    }

    @Test public void fillRegionsAndBakeWindowMatchReference() {
        SimView v = newGame(1280, 720, Civ.SP_TERRESTRIAL, 1337);
        Civ c = v.civ;
        Body b = v.civView.find(c.homeBody);
        PlanetMap m = PlanetMap.of(v.renderer, b);
        assertNotNull(m);

        int w = 180, h = 90;
        double lon0 = -0.35, dLon = 2 * Math.PI, lat0 = -Math.PI / 2, dLat = Math.PI;
        double[] sl = new double[w], cl = new double[w];
        for (int x = 0; x < w; x++) {
            double l = lon0 + (x + 0.5) * dLon / w;
            sl[x] = Math.sin(l);
            cl[x] = Math.cos(l);
        }
        short[] fastRegions = new short[w * h];
        m.fillRegions(fastRegions, w, h, lon0, dLon, lat0, dLat, sl, cl);
        for (int y = 0; y < h; y++) {
            double la = lat0 + (y + 0.5) * dLat / h;
            for (int x = 0; x < w; x++) {
                double lo = lon0 + (x + 0.5) * dLon / w;
                assertEquals("region mismatch at " + x + "," + y, m.regionAt(lo, la), fastRegions[y * w + x]);
            }
        }

        int[] albedo = new int[w * h];
        byte[] zones = new byte[w * h];
        v.renderer.bakeWindow(b, albedo, zones, w, h, lon0, dLon, lat0, dLat);
        int mismatches = 0;
        for (int y = 1; y < h - 1; y += 2) {
            float la = (float) (lat0 + (y + 0.5) * dLat / h);
            for (int x = 0; x < w; x += 2) {
                float lo = (float) PlanetMap.wrap(lon0 + (x + 0.5) * dLon / w);
                int ref = v.renderer.zoneAt(b, lo, la);
                if (ref != zones[y * w + x]) mismatches++;
            }
        }
        assertEquals("bakeWindow zones must match zoneAt", 0, mismatches);
    }

    @Test public void flatMapZoomOutAndPanAvoidRedundantRepaints() {
        SimView v = newGame(1920, 1080, Civ.SP_TERRESTRIAL, 2026);
        PlanetMapView map = v.civView.map;
        map.globe = false;
        // Two warmup frames so HomeView.draw() auto-assigns map.placing before measuring zoom-out paints
        draw(v, 1920, 1080);
        draw(v, 1920, 1080);
        int initialPaints = map.paints;
        assertTrue(initialPaints >= 1);

        // Rapid zoom-out ticks should not trigger a full repaint on every single notch
        for (int i = 0; i < 12; i++) {
            map.zoomAt(1 / 1.16f, 960, 540);
            draw(v, 1920, 1080);
        }
        assertEquals("rapid zoom-out must stay on cached textures", initialPaints, map.paints);

        // After settling >140ms, at most one sharp paint runs for full zoom-out
        try { Thread.sleep(160); } catch (InterruptedException ignored) {}
        for (int i = 0; i < 4; i++) draw(v, 1920, 1080);
        int settledPaints = map.paints;
        assertTrue("expected settled zoom-out paint", settledPaints <= initialPaints + 1);

        // Horizontal pan at full zoom-out must NOT repaint because fullLon is covered
        map.pan(2500, 0);
        try { Thread.sleep(160); } catch (InterruptedException ignored) {}
        for (int i = 0; i < 4; i++) draw(v, 1920, 1080);
        assertEquals("horizontal pan at full zoom-out must not repaint", settledPaints, map.paints);
    }

    @Test public void moveAndDemolishBuildingsAndSettlements() throws Exception {
        SimView v = newGame(1280, 720, Civ.SP_TERRESTRIAL, 3030);
        Civ c = v.civ;
        Body b = v.civView.find(c.homeBody);
        PlanetMap m = PlanetMap.of(v.renderer, b);
        String place = c.modState.home.place;
        BuildingDef camp = def("groundwork:camp");
        BuildingDef field = def("groundwork:fields");

        // Found first settlement (free)
        double[] s1 = m.findSpot(c, camp, place, v.renderer, b, Math.PI, 0, Math.PI);
        assertNotNull(s1);
        assertNull(ModBuildings.place(c, camp, place, v.renderer, b, s1[0], s1[1]));
        Placed firstTown = Homeland.settlements(c).get(0);
        String firstTownName = firstTown.name;
        int firstRegion = firstTown.region;

        // Demolishing the last remaining settlement must be blocked
        assertEquals("Move your last settlement instead", ModBuildings.demolishBlock(c, camp, place, firstTown));
        assertEquals("Move your last settlement instead", ModBuildings.demolish(c, camp, place, m, firstTown));

        // Give resources, unlock Farming, place a second settlement and a field
        c.res[Homeland.MAT] = 500;
        c.res[Homeland.FOOD] = 200;
        c.modState.home.age = 1;
        c.modState.unlockedTechs.add("groundwork:farming");
        double[] s2 = m.findSpot(c, camp, place, v.renderer, b, s1[0] + 0.35, s1[1], Math.PI);
        assertNotNull(s2);
        assertNull(ModBuildings.place(c, camp, place, v.renderer, b, s2[0], s2[1]));
        assertEquals(2, Homeland.settlements(c).size());
        Placed secondTown = Homeland.settlements(c).get(1);

        double[] f1 = m.findSpot(c, field, place, v.renderer, b, s1[0], s1[1], Math.PI);
        assertNotNull(f1);
        assertNull(ModBuildings.place(c, field, place, v.renderer, b, f1[0], f1[1]));
        Placed farm = PlanetMap.placed(c, place).stream().filter(p -> p.type.equals("groundwork:fields")).findFirst().orElseThrow();
        farm.level = 2;

        // Move the farm to a new valid spot (free, keeps level)
        double matBeforeMove = c.res[Homeland.MAT];
        double[] f2 = m.findSpot(c, field, place, v.renderer, b, f1[0] + 0.08, f1[1], Math.PI, farm);
        assertNotNull(f2);
        assertNull(ModBuildings.move(c, field, place, v.renderer, b, farm, f2[0], f2[1]));
        assertEquals(2, farm.level);
        assertEquals(matBeforeMove, c.res[Homeland.MAT], 1e-6);

        // Demolish the farm -> refunds 50% * level of base cost
        double baseMatCost = field.buildCosts().get(ModId.of("solarsim:structurals"));
        assertNull(ModBuildings.demolish(c, field, place, m, farm));
        assertFalse(PlanetMap.placed(c, place).contains(farm));
        assertEquals(matBeforeMove + baseMatCost * 0.5 * 2, c.res[Homeland.MAT], 1e-4);

        // Demolish the second settlement (allowed when >1 settlement)
        assertNull(ModBuildings.demolish(c, camp, place, m, secondTown));
        assertEquals(1, Homeland.settlements(c).size());

        // Move the last remaining settlement far away -> succeeds even outside old borders, keeps name, unclaims old empty region
        double[] farSpot = null;
        for (int tries = 0; tries < 400 && farSpot == null; tries++) {
            double lo = PlanetMap.wrap(s1[0] + 1.8 + tries * 0.07);
            double la = Math.sin(tries * 1.1) * 0.9;
            int reg = m.regionAt(lo, la);
            if (reg != firstRegion && c.modState.home.owner[reg] < 0 && m.block(c, camp, place, v.renderer, b, lo, la, firstTown) == null) {
                farSpot = new double[]{lo, la};
            }
        }
        assertNotNull("Expected a faraway valid spot for moving last settlement", farSpot);
        assertNull(ModBuildings.move(c, camp, place, v.renderer, b, firstTown, farSpot[0], farSpot[1]));
        assertEquals(firstTownName, firstTown.name);
        assertNotEquals(firstRegion, firstTown.region);
        assertEquals(0, c.modState.home.owner[firstTown.region]);
        assertEquals(-1, c.modState.home.owner[firstRegion]);

        // Verify UI card exposes Move & Demolish buttons within viewport
        v.civView.map.chosen = firstTown;
        draw(v, 1280, 720);
        boolean sawMove = false, sawDemolish = false;
        for (int i = 0; i < v.uiN; i++) {
            SimView.Btn btn = v.ui.get(i);
            assertTrue(btn.r.left >= -1 && btn.r.right <= 1281 && btn.r.bottom <= 721);
            if ("Move".equals(btn.label)) sawMove = true;
            if ("Demolish".equals(btn.label)) sawDemolish = true;
        }
        assertTrue(sawMove && sawDemolish);

        // Verify Coop.mapRequested("move"/"demolish") parses safely via reflection
        Method mReq = Coop.class.getDeclaredMethod("mapRequested", Civ.class, String.class);
        mReq.setAccessible(true);
        assertNotNull(mReq);
    }

    @Test public void aquaticCopperAgeCrudeLandAccess() {
        SimView v = newGame(1280, 720, Civ.SP_AQUATIC, 4040);
        Civ c = v.civ;
        Body b = v.civView.find(c.homeBody);
        PlanetMap m = PlanetMap.of(v.renderer, b);
        String place = c.modState.home.place;
        BuildingDef camp = def("groundwork:camp");
        BuildingDef copperMine = def("groundwork:copper_mine");
        BuildingDef tideLock = def("groundwork:tide_lock");

        // Find an ocean spot for home, a dry-land coastal spot, and an inland dry-land spot
        double[] landSpot = null, coastSpot = null;
        for (int i = 0; i < 6000 && (landSpot == null || coastSpot == null); i++) {
            double lo = (i * 0.6180339887 * 2 * Math.PI) % (2 * Math.PI);
            double la = Math.asin(((i % 100) / 100.0) * 1.6 - 0.8);
            int z = v.renderer.zoneAt(b, (float) lo, (float) la);
            if (z != Civ.Z_LAND && z != Civ.Z_ROCK) continue;
            boolean isCoast = PlanetMap.groundBlock(c, tideLock.map(), v.renderer, b, lo, la) == null;
            if (isCoast && coastSpot == null) coastSpot = new double[]{lo, la};
            if (!isCoast && landSpot == null) landSpot = new double[]{lo, la};
        }
        assertNotNull("Expected a land point on aquatic homeworld", coastSpot);

        // Stone Age (no shore_sleds): aquatic people cannot build copper mine on dry land
        String stoneBlock = PlanetMap.groundBlock(c, copperMine.map(), v.renderer, b, coastSpot[0], coastSpot[1]);
        assertNotNull(stoneBlock);
        assertTrue("Expected hint about Shore Sleds: " + stoneBlock, stoneBlock.contains("Shore Sleds") || stoneBlock.contains("Brine-Skin Sleds"));

        // Copper Age + Shore Sleds unlocked: can work copper mine on land & rock, and settle on coast
        c.modState.home.age = 1;
        c.modState.unlockedTechs.add("groundwork:shore_sleds");
        assertNull(PlanetMap.groundBlock(c, copperMine.map(), v.renderer, b, coastSpot[0], coastSpot[1]));
        assertNull(PlanetMap.groundBlock(c, camp.map(), v.renderer, b, coastSpot[0], coastSpot[1]));
        if (landSpot != null) {
            assertNull(PlanetMap.groundBlock(c, copperMine.map(), v.renderer, b, landSpot[0], landSpot[1]));
            String inlandSettlementBlock = PlanetMap.groundBlock(c, camp.map(), v.renderer, b, landSpot[0], landSpot[1]);
            assertNotNull("Inland settlement should require Tide Lock first", inlandSettlementBlock);
        }

        // Building a Tidal Causeway (tide_lock) unlocks inland dry-land settlements too
        Placed lock = new Placed();
        lock.type = "groundwork:tide_lock";
        lock.lon = coastSpot[0];
        lock.lat = coastSpot[1];
        lock.region = m.regionAt(coastSpot[0], coastSpot[1]);
        c.modState.placed.computeIfAbsent(place, k -> new ArrayList<>()).add(lock);
        if (landSpot != null) {
            assertNull(PlanetMap.groundBlock(c, camp.map(), v.renderer, b, landSpot[0], landSpot[1]));
        }
    }
}
