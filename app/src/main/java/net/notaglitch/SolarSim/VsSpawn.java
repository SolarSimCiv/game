package net.notaglitch.SolarSim;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;
import java.util.Random;
import java.util.Set;

/** Server-chosen hyperlane spawn candidates 6–12 shortest-path hops from an opted-in friend. */
final class VsSpawn {
    private VsSpawn() {}

    static List<Integer> choices(int[][] neighbors, int friendHome, Set<Integer> occupied, Random random) {
        if (neighbors == null || friendHome < 0 || friendHome >= neighbors.length) {
            return Collections.emptyList();
        }
        int[] distance = new int[neighbors.length];
        Arrays.fill(distance, -1);
        int[] queue = new int[neighbors.length];
        int front = 0, end = 0;
        distance[friendHome] = 0;
        queue[end++] = friendHome;
        while (front < end) {
            int current = queue[front++];
            if (distance[current] >= 12) continue;
            if (neighbors[current] == null) continue;
            for (int next : neighbors[current]) {
                if (next < 0 || next >= neighbors.length || distance[next] >= 0) continue;
                distance[next] = distance[current] + 1;
                queue[end++] = next;
            }
        }
        ArrayList<Integer> options = new ArrayList<>();
        for (int i = 0; i < distance.length; i++) {
            if (distance[i] >= 6 && distance[i] <= 12 && !occupied.contains(i)) options.add(i);
        }
        Collections.shuffle(options, random);
        return options;
    }

    /**
     * A start you can grow from: iron, silicates and water to dig at home, and a free neighbouring star with solid ground
     * one hyperlane away, so the first colony starship has something to be built from and somewhere to go.
     */
    static boolean canExpand(Galaxy g, Galaxy.StarSys star, Galaxy.Planet home, Set<Integer> occupied) {
        if (g.neighbors == null || star.index >= g.neighbors.length || g.neighbors[star.index] == null) return false;
        boolean next = false;
        for (int i : g.neighbors[star.index]) {
            Galaxy.StarSys n = g.systems.get(i);
            if (n.merged || n.hz >= 0 || occupied.contains(i)) continue;
            for (Galaxy.Planet p : n.planets) if (Civ.solid(p.type)) next = true;
        }
        if (!next) return false;
        boolean iron = false, silicates = false, water = false;
        for (Galaxy.Planet p : star.planets) {
            if (Civ.solid(p.type)) {
                double[] y = digs(star, p.name, p.m, p.type, false, p == home);
                iron |= y[Materials.K_IRON] >= MIN_YIELD;
                silicates |= y[Materials.K_SILICATES] >= MIN_YIELD;
                water |= y[Materials.K_WATER] >= MIN_YIELD;
            }
            for (Galaxy.Moon m : p.moons) {
                double[] y = digs(star, m.name, m.m, m.type, true, false);
                iron |= y[Materials.K_IRON] >= MIN_YIELD;
                silicates |= y[Materials.K_SILICATES] >= MIN_YIELD;
                water |= y[Materials.K_WATER] >= MIN_YIELD;
            }
        }
        return iron && silicates && water;
    }

    /** key material dug for each unit of richness: less than this is too thin to live off */
    private static final double MIN_YIELD = 0.1;

    private static double[] digs(Galaxy.StarSys star, String name, double m, int type, boolean moon, boolean home) {
        Materials.Comp c = Materials.ofWorld(star.seed, name, m, type, moon);
        double[] rich = Materials.richness(c);
        if (home) { // as Civ.deposits guarantees a homeworld
            rich[0] = Math.max(1.5, rich[0]);
            rich[1] = Math.max(1.4, rich[1]);
        }
        return Materials.keyYield(c, rich);
    }
}
