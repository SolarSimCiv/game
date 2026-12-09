package com.solarsim;
import org.junit.Test; import org.junit.runner.RunWith; import org.robolectric.RobolectricTestRunner; import org.robolectric.annotation.Config;
import java.io.*;
@RunWith(RobolectricTestRunner.class) @Config(sdk = 35, manifest = Config.NONE)
public class LaneDump { @Test public void run() throws Exception {
  String D="/tmp/claude-0/s/544326595135/scratchpad/lanes/"; new File(D).mkdirs();
  int[][] cfg={{0,330,1},{0,700,1},{1,330,1},{2,330,1},{3,330,1},{4,330,1},{0,330,0},{0,330,3}};
  for (int[] c: cfg) for (long seed: new long[]{99L,596888L}) {
    long t0=System.currentTimeMillis();
    Galaxy g=new Galaxy("T",seed,c[0],c[1],33,c[2]);
    long ms=System.currentTimeMillis()-t0;
    try (PrintWriter w=new PrintWriter(D+"g_"+c[0]+"_"+c[1]+"_"+c[2]+"_"+seed+".txt")) {
      for (Galaxy.StarSys s: g.systems) w.println("S "+s.x+" "+s.y+" "+(s.merged?1:0));
      for (int i=0;i<g.laneCount;i++) w.println("L "+g.laneA[i]+" "+g.laneB[i]);
      for (int i=0;i<g.wormA.length;i++) w.println("W "+g.wormA[i]+" "+g.wormB[i]);
    }
    // reachability
    int reach=0; int[] jf=g.jumpsFrom(0); for (int x: jf) if (x>=0) reach++;
    System.out.println("LANE type"+c[0]+" n"+c[1]+" set"+c[2]+" seed"+seed+" lanes "+g.laneCount+" reach "+reach+"/"+g.systems.size()+" ms "+ms);
  }
}}
