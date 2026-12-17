package net.notaglitch.SolarSim;

import android.content.Context;
import java.util.*;
import org.junit.Test;
import static org.junit.Assert.*;

/** Regression tests: local homeworld seeds must not edit other galaxy systems. */
public class HomeSeedTest {
    private static Galaxy.StarSys make(String name, int kind) {
        Galaxy.StarSys s = new Galaxy.StarSys();
        s.name = name; s.kind = kind; s.seed = 55442L;
        s.m1 = 20000; s.m2 = 0; s.sep = 0;
        s.index = 5; s.hz = -1; s.mag = -1; s.special = -1;
        s.x = 18; s.y = 30; s.hx = 18; s.hy = 30;
        return s;
    }

    @Test public void reseedsOnePristineSystemAndRebuildsIdentically() {
        Galaxy.StarSys star = make("Beacon", Galaxy.K_SUN);
        long previous = star.seed;
        assertNull(Galaxy.naturalSpawnHome(star));
        assertTrue(Galaxy.seedHomeInPristineSystem(star, 1736L, 128));
        assertTrue(star.seedOverride);
        assertNotEquals(previous, star.seed);
        assertNotNull(Galaxy.naturalSpawnHome(star));
        assertEquals(5, star.index);
        assertEquals("Beacon", star.name);
        assertEquals(18, star.x, 0);
        assertEquals(30, star.y, 0);
        assertEquals(Galaxy.K_SUN, star.kind);

        Galaxy.StarSys copy = make("Beacon", Galaxy.K_SUN);
        assertTrue(Galaxy.applyHomeSeed(copy, star.seed));
        assertEquals(star.seed, copy.seed);
        assertEquals(star.planets.size(), copy.planets.size());
        for (int i = 0; i < star.planets.size(); i++) {
            Galaxy.Planet a = star.planets.get(i), b = copy.planets.get(i);
            assertEquals(a.name, b.name);
            assertEquals(a.type, b.type);
            assertEquals(a.m, b.m, 0);
            assertEquals(a.a, b.a, 0);
            assertEquals(a.moons.size(), b.moons.size());
        }

        Galaxy.Planet home = Galaxy.naturalSpawnHome(star);
        assertNotNull(home);
        Galaxy.Planet prepared = CivView.ensureHome(star, home.name, Civ.SP_TERRESTRIAL);
        assertNotNull(prepared);
        Civ civ = Civ.found(star.index, star.name, prepared.name, prepared.type, Civ.SP_TERRESTRIAL);
        assertEquals(10, prepared.type);
        assertArrayEquals(Civ.START_MATS, civ.matStock.get(star.index), 0.0);
    }

    @Test public void refusesVisitedModifiedAndHazardousSystemsWithoutMutation() {
        Galaxy.StarSys visited = make("Visited", Galaxy.K_SUN);
        visited.visited = true;
        assertFalse(Galaxy.seedHomeInPristineSystem(visited, 4, 128));
        assertFalse(visited.seedOverride);
        assertTrue(visited.planets.isEmpty());

        Galaxy.StarSys saved = make("Saved", Galaxy.K_SUN);
        saved.saved = "existing-player-scene";
        assertFalse(Galaxy.seedHomeInPristineSystem(saved, 4, 128));
        assertEquals("existing-player-scene", saved.saved);
        assertTrue(saved.planets.isEmpty());

        Galaxy.StarSys hazard = make("Blackhole", Galaxy.K_BH);
        Galaxy.Planet life = new Galaxy.Planet();
        life.name = "Living black hole world"; life.type = 10; life.m = 4; life.a = 200;
        hazard.planets.add(life);
        assertFalse(Galaxy.safeCivilizationSpawn(hazard));
        assertNull(Galaxy.naturalSpawnHome(hazard));
        assertFalse(Galaxy.seedHomeInPristineSystem(hazard, 5, 128));
        assertSame("Bioworld remains present for exploration", life, hazard.planets.get(0));
        Galaxy.StarSys magnetar = make("Magnetar", Galaxy.K_SUN);
        magnetar.mag = 1;
        assertFalse(Galaxy.seedHomeInPristineSystem(magnetar, 5, 128));
        Galaxy.StarSys noSeed = make("No attempts", Galaxy.K_SUN);
        assertFalse(Galaxy.seedHomeInPristineSystem(noSeed, 5, 0));
    }

    @Test public void galaxyStateCarriesLocalOverrideAcrossSaveAndNetworkLoad() {
        SimView host = new SimView(new Context());
        SimView client = new SimView(new Context());
        host.galaxy = new Galaxy("Seed Roundtrip", 4321L, Galaxy.T_SPIRAL, 65, 20, 1, Galaxy.GEN);
        client.galaxy = new Galaxy("Seed Roundtrip", 4321L, Galaxy.T_SPIRAL, 65, 20, 1, Galaxy.GEN);
        int target = -1;
        for (Galaxy.StarSys s : host.galaxy.systems)
            if (Galaxy.safeCivilizationSpawn(s) && !s.visited && s.saved == null
                    && Galaxy.naturalSpawnHome(s) == null) { target = s.index; break; }
        assertTrue("Expected an unmodified non-habitable safe system", target >= 0);
        Galaxy.StarSys home = host.galaxy.systems.get(target);
        assertTrue(Galaxy.seedHomeInPristineSystem(home, 99, 128));
        long seed = home.seed;
        String saved = host.galState();
        assertTrue(saved.contains("h\t" + target + "\t" + seed + "\n"));
        client.loadGalState(saved);
        Galaxy.StarSys restored = client.galaxy.systems.get(target);
        assertEquals(seed, restored.seed);
        assertTrue(restored.seedOverride);
        assertNotNull(Galaxy.naturalSpawnHome(restored));
        assertEquals(home.planets.size(), restored.planets.size());
        Galaxy.Planet retained = restored.planets.get(0);
        client.applyGalStateLive(saved);
        assertSame("Repeated state updates must not replace existing home planets",
                retained, restored.planets.get(0));

        SimView live = new SimView(new Context());
        live.galaxy = new Galaxy("Seed Roundtrip", 4321L, Galaxy.T_SPIRAL, 65, 20, 1, Galaxy.GEN);
        live.applyGalStateLive(saved);
        assertEquals(seed, live.galaxy.systems.get(target).seed);
        assertNotNull(Galaxy.naturalSpawnHome(live.galaxy.systems.get(target)));
    }

    /** A galaxy saved by 0.8.8c7.1 (GEN 15) must rebuild its seeded homes with its own rules, not the newest ones. */
    @Test public void olderGalaxyRebuildsSeededHomeWithItsOwnGeneration() {
        Galaxy old = new Galaxy("Old Save", 4321L, Galaxy.T_SPIRAL, 200, 40, 1, 15);
        int checked = 0;
        for (Galaxy.StarSys s : old.systems) {
            if (Galaxy.naturalSpawnHome(s) == null || s.kind > Galaxy.K_BINARY) continue;
            Galaxy.StarSys copy = make(s.name, s.kind);
            copy.owner = old;
            copy.m1 = s.m1; copy.m2 = s.m2; copy.sep = s.sep;
            assertTrue(s.name + " lost its home world", Galaxy.applyHomeSeed(copy, s.seed));
            assertEquals(s.name, s.planets.size(), copy.planets.size());
            for (int i = 0; i < s.planets.size(); i++) {
                assertEquals(s.planets.get(i).name, s.planets.get(i).type, copy.planets.get(i).type);
                assertEquals(s.planets.get(i).name, s.planets.get(i).a, copy.planets.get(i).a, 0);
                assertEquals(s.planets.get(i).name, s.planets.get(i).moons.size(), copy.planets.get(i).moons.size());
            }
            checked++;
        }
        assertTrue("Expected several systems with home worlds, got " + checked, checked >= 5);
    }

    /** GEN 16 changed what worlds a galaxy has, so 0.8.8c7.1 (protocol 72) players must be refused, not desynced. */
    @Test public void newGalaxyGenerationHasItsOwnProtocol() {
        assertEquals(16, Galaxy.GEN);
        assertTrue(Net.PROTO >= 73);
    }
}
