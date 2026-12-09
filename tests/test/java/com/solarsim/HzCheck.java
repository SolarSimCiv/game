package com.solarsim;
import org.junit.Test; import org.junit.runner.RunWith; import org.robolectric.RobolectricTestRunner; import org.robolectric.annotation.Config;
import java.io.*;
@RunWith(RobolectricTestRunner.class) @Config(sdk = 35, manifest = Config.NONE)
public class HzCheck { @Test public void run() throws Exception {
  String D="/tmp/claude-0/s/544326595135/scratchpad/arms/"; new File(D).mkdirs();
  for (int type = 0; type < 5; type++) for (int n : new int[]{330, 1000, 2000}) {
    long t0 = System.currentTimeMillis();
    Galaxy g = new Galaxy("T", 1234 + type, type, n, 20, Galaxy.lanesArg(1, 50));
    long ms = System.currentTimeMillis() - t0;
    int haz = 0, lanesHaz = 0, normal = 0, reach = 0;
    int[] cnt = new int[Hazard.NAMES.length];
    for (Galaxy.StarSys s : g.systems) { if (s.hz >= 0) { haz++; cnt[s.hz]++; if (g.neighbors[s.index].length > 0) lanesHaz++; } else normal++; }
    int[] jf = g.jumpsFrom(1); for (int i = 0; i < jf.length; i++) if (jf[i] >= 0) reach++;
    int bad = 0; double f = Hazard.field(g);
    for (Galaxy.StarSys m : g.systems) if (m.hz == 0) for (Galaxy.StarSys s : g.systems) if (s.hz < 0 && Math.hypot(s.x-m.x, s.y-m.y) < f) bad++;
    boolean hab = false; for (Galaxy.StarSys s : g.systems) if (s.hz >= 0 && (s.habitable || s.bioWorld() != null)) hab = true;
    System.out.println("HZ type " + type + " n=" + n + " total=" + g.systems.size() + " normal=" + normal + " haz=" + haz + " hazLanes=" + lanesHaz + " reach=" + reach + " magIntr=" + bad + " habHaz=" + hab + " lanes=" + g.laneCount + " ms=" + ms + " kinds=" + java.util.Arrays.toString(cnt));
    if (type == 0 && n == 2000) try (PrintWriter w=new PrintWriter(D+"hz.txt")) {
      for (Galaxy.StarSys s: g.systems) w.println("S "+s.x+" "+s.y+" "+s.hz);
      for (int i=0;i<g.laneCount;i++) w.println("L "+g.laneA[i]+" "+g.laneB[i]);
      w.println("F " + f);
    }
  }
  Galaxy old = new Galaxy("T", 99, 0, 700, 20, 1, 7);
  System.out.println("HZ gen7 hazCount=" + old.hazCount + " lanes=" + old.lanes);
}}
