package net.notaglitch.SolarSim;

import org.junit.Test;
import java.util.*;
import static org.junit.Assert.*;

public class VsSpawnTest {
    private static int[][] linear(int size) {
        int[][] out = new int[size][];
        for (int i=0;i<size;i++) {
            if (i==0) out[i]=new int[]{1};
            else if (i==size-1) out[i]=new int[]{size-2};
            else out[i]=new int[]{i-1,i+1};
        }
        return out;
    }

    @Test public void choosesOnlySixToTwelveHopsFromFriend() {
        int[][] graph=linear(30);
        Set<Integer> taken=Set.of(6,18,21);
        List<Integer> choices=VsSpawn.choices(graph,12,taken,new Random(1234));
        assertFalse(choices.isEmpty());
        for(int index:choices) {
            assertTrue(Math.abs(index-12)>=6);
            assertTrue(Math.abs(index-12)<=12);
            assertFalse(taken.contains(index));
            assertNotEquals(12,index);
        }
        assertTrue(choices.stream().anyMatch(i->i<12));
        assertTrue(choices.stream().anyMatch(i->i>12));
    }

    @Test public void rejectsUnreachableAndOccupiedSystems() {
        int[][] graph=linear(9);
        Set<Integer> occupied=new HashSet<>();
        for(int i=0;i<9;i++)occupied.add(i);
        assertTrue(VsSpawn.choices(graph,0,occupied,new Random()).isEmpty());
        assertTrue(VsSpawn.choices(graph,-1,Set.of(),new Random()).isEmpty());
        assertTrue(VsSpawn.choices(null,0,Set.of(),new Random()).isEmpty());
        assertTrue(VsSpawn.choices(new int[][]{{}},0,Set.of(),new Random()).isEmpty());
    }

    @Test public void placementOrderIsRandomizedByServer() {
        List<Integer> first=VsSpawn.choices(linear(30),12,Set.of(),new Random(1));
        List<Integer> second=VsSpawn.choices(linear(30),12,Set.of(),new Random(2));
        assertEquals(new HashSet<>(first),new HashSet<>(second));
        assertNotEquals(first,second);
    }
}
