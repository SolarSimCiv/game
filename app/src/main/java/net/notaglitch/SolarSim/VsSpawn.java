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
}
