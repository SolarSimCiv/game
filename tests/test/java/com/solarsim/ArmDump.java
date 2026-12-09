package com.solarsim;
import org.junit.Test; import org.junit.runner.RunWith; import org.robolectric.RobolectricTestRunner; import org.robolectric.annotation.Config;
import java.io.*;
@RunWith(RobolectricTestRunner.class) @Config(sdk = 35, manifest = Config.NONE)
public class ArmDump { @Test public void run() throws Exception {
  String D="/tmp/claude-0/s/544326595135/scratchpad/arms/"; new File(D).mkdirs();
  int[][] cfg={{0,330,1},{1,330,1},{0,700,1},{0,1000,1},{0,1500,1},{0,2000,1},{1,2000,1},{2,2000,1}};
  for (int[] c: cfg) for (int gen: new int[]{6,7}) for (long seed: new long[]{99L,596888L}) {
    if (c[1]>1000 && gen==6) continue;
    long t0=System.currentTimeMillis();
    Galaxy g=new Galaxy("T",seed,c[0],c[1],33,c[2],gen);
    long ms=System.currentTimeMillis()-t0;
    try (PrintWriter w=new PrintWriter(D+"a_"+c[0]+"_"+c[1]+"_g"+gen+"_"+seed+".txt")) {
      for (Galaxy.StarSys s: g.systems) w.println("S "+s.x+" "+s.y+" "+(s.merged?1:0));
      for (int i=0;i<g.laneCount;i++) w.println("L "+g.laneA[i]+" "+g.laneB[i]);
      for (int i=0;i<g.wormA.length;i++) w.println("W "+g.wormA[i]+" "+g.wormB[i]);
    }
    int reach=0; int[] jf=g.jumpsFrom(0); for (int x: jf) if (x>=0) reach++;
    int nb=0; for (Galaxy.StarSys s: g.systems) if (Galaxy.isNotable(s.special)) nb++;
    System.out.println("ARM type"+c[0]+" n"+c[1]+" gen"+gen+" seed"+seed+" stars "+g.systems.size()+" lanes "+g.laneCount+" reach "+reach+" notables "+nb+" ms "+ms);
  }
}}
