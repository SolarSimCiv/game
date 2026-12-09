package net.notaglitch.SolarSim;
public class WormRunner {
  static int lanesOnly(Galaxy g, int a, int b) { // BFS ignoring wormholes
    java.util.ArrayDeque<Integer> q=new java.util.ArrayDeque<>(); int[] d=new int[g.systems.size()]; java.util.Arrays.fill(d,-1); d[a]=0; q.add(a);
    while(!q.isEmpty()){int x=q.poll(); for(int y: g.neighbors[x]){ if (g.wormTo(x)==y) continue; if(d[y]<0){d[y]=d[x]+1;q.add(y);} }} return d[b]; }
  static void run(WormTest p) throws Exception {
    SimView v=p.v; CivView.tradersOn=false; CivView.flaresOn=false; CivView.starEventsOn=false;
    for (int n: new int[]{40,80,150,330,700}) for (int seed=1; seed<=3; seed++) {
      Galaxy g=new Galaxy("T", seed*7777L, seed%5, n, 60, 1);
      StringBuilder sb=new StringBuilder();
      for (int i=0;i<g.wormA.length;i++) sb.append(String.format(" [%d<->%d lanes=%d route=%d]", g.wormA[i], g.wormB[i], lanesOnly(g,g.wormA[i],g.wormB[i]), g.route(g.wormA[i],g.wormB[i]).length-1));
      p.log("WH n="+n+" seed="+seed+" pairs="+g.wormA.length+sb);
    }
    v.cSeed=7919*4; v.cDirty=true; p.tap(519); p.frames(5); p.tap(CivView.C_TUT_SKIP); v.selected=null; p.frames(1);
    Galaxy g=v.galaxy; p.log("WH civ galaxy systems="+g.systems.size()+" pairs="+g.wormA.length);
    // galaxy map
    v.openGalaxy(); p.frames(3); v.toastText.clear(); v.gzoom=0.3; v.gcx=0; v.gcy=0; p.frames(3); p.shot("worm_whole"); v.gSel=g.systems.get(g.wormA[0]); p.frames(3); p.shot("worm_map");
    // in-system view at a wormhole mouth
    Galaxy.StarSys st=g.systems.get(g.wormA[0]);
    v.storeCurrentSystem(); v.enterSystem(st); v.galaxyOpen=false; v.gSel=null; v.selected=null; v.follow=false; p.frames(2);
    v.updateWormBody(); double[] w=v.wormBody==null?null:new double[]{v.wormBody.x,v.wormBody.y}; p.log("WH spot "+(w==null?null:w[0]+","+w[1]));
    v.camX=w[0]*0.6; v.camY=w[1]*0.6; v.zoom=Math.min(1080,2340)*0.42/Math.hypot(w[0],w[1]); v.toastText.clear(); p.frames(3); p.shot("worm_sys");
    v.camX=w[0]; v.camY=w[1]; v.zoom=8; p.frames(3); p.shot("worm_close");
  }
}
