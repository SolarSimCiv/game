package net.notaglitch.SolarSim;
public class MergeRunner {
  static Body star(SimView v, int nth){ int k=0; for (Body b: v.bodies) if (b.star && b.alive) { if (k==nth) return b; k++; } return null; }
  static void run(MergeShot p) throws Exception {
    SimView v=p.v;
    v.loadPreset(1); p.frames(2);
    Body a=star(v,0), b=star(v,1);
    p.log("stars "+a.name+" m"+a.m+" "+b.name+" m"+b.m);
    b.x=a.x+(a.r+b.r)*0.85; b.y=a.y; b.vx=a.vx; b.vy=a.vy+5;
    v.camX=a.x; v.camY=a.y; v.zoom=0.5; v.follow=false;
    p.frames(2); p.shot("merge_a");
    p.frames(30); p.shot("merge_b");
    p.frames(120); p.shot("merge_c");
    p.frames(400); p.shot("merge_d");
    v.zoom=0.25; p.frames(600); p.shot("merge_e");
    // a core-collapse supernova and its remnant
    v.loadPreset(3); p.frames(2);
    Body s=star(v,0); s.m=20000; s.updateRadius(); v.camX=s.x; v.camY=s.y; v.zoom=0.4;
    v.supernova(s); p.frames(120); p.shot("sn_a"); p.frames(600); p.shot("sn_b"); p.frames(900); p.shot("sn_c");
    // a giant glancing impact on a rocky world: a debris disc that gathers into a moon
    int made=0;
    for (int tr=0; tr<6 && made==0; tr++) {
      v.loadPreset(0); p.frames(2);
      Body pl=null; for (Body q: v.bodies) if (q.alive && !q.star && !q.moon && !q.debris && q.m>0.8 && q.m<20 && Math.hypot(q.x,q.y)>150) { pl=q; break; }
      p.log("target "+pl.name+" m"+pl.m+" r"+pl.r+" moons "+v.moonsOf(pl));
      Body imp=new Body("Impactor", pl.x+pl.r*1.2, pl.y+pl.r*0.8, pl.vx-3, pl.vy, pl.m*0.25, 0xFF998877, false).type(0);
      v.bodies.add(imp);
      v.camX=pl.x; v.camY=pl.y; v.zoom=22*v.dp/pl.r; v.selected=pl; v.follow=true;
      p.frames(4);
      made=v.moonDiscs.size();
      p.log("try "+tr+" discs "+made+" impactor alive "+imp.alive);
      if (made>0) { p.frames(40); p.shot("moon_a"); p.frames(140); p.shot("moon_b"); p.frames(200); p.shot("moon_c"); p.log("moons now "+v.moonsOf(pl)); p.frames(600); p.shot("moon_d"); p.log("moons later "+v.moonsOf(pl)); }
    }
  }
}
