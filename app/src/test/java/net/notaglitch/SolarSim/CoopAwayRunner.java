package net.notaglitch.SolarSim;
/**
 * co-op: a craft coasting between worlds while its owner is in another system. Case 1: the owner leaves and comes back.
 * Case 2: the owner leaves, the other player looks at that system for a while and leaves, then the owner comes back.
 * Each time the craft and the worlds must come back in step.
 */
public class CoopAwayRunner {
  static void run(CoopAwayTest p) throws Exception {
    SimView a=p.va, b=p.vb; CivView.starEventsOn=false; CivView.flaresOn=false; CivView.tradersOn=false;
    p.tap(a, SimView.U_T_NEW); p.tap(a, SimView.U_T_MULTI); p.tap(a, SimView.U_T_HOST); p.tap(a, SimView.U_T_HOST_NEW);
    a.cSeed=7919*4; a.cDirty=true; p.tap(a, SimView.U_C_CREATE); p.frames(5); p.tap(a, CivView.C_TUT_SKIP); a.selected=null; p.frames(2);
    b.joinCode(a.coop.net.code);
    long t0=System.currentTimeMillis();
    while ((b.coop==null || !b.coop.started) && System.currentTimeMillis()-t0<20000) p.pump(100);
    if (b.coop==null || !b.coop.started) throw new AssertionError("joiner never joined");
    a.speedIdx=6; p.pump(300);
    Galaxy.StarSys x=a.currentSystem;
    Galaxy.StarSys y=null; for (Galaxy.StarSys s: a.galaxy.systems) if (s!=x && s.owner==a.galaxy && (b.currentSystem==null || s.index!=b.currentSystem.index)) { y=s; break; }
    p.log("COOP host in "+x.name+", joiner in "+(b.currentSystem==null?"?":b.currentSystem.name)+", away system "+y.name);
    // the joiner goes to a third system first, so nobody watches the owner's while the owner is away
    Galaxy.StarSys z=null; for (Galaxy.StarSys s: a.galaxy.systems) if (s!=x && s!=y && s.owner==a.galaxy) { z=s; break; }
    b.storeCurrentSystem(); b.enterSystem(b.galaxy.systems.get(z.index)); p.pump(500);
    p.log("COOP joiner moved to "+b.currentSystem.name);
    String target=addCoaster(p, a, x);
    int bad=0;
    // case 1: the owner leaves and comes back
    double[] l1=snap(a, target);
    a.storeCurrentSystem(); a.enterSystem(y); p.pump(4000);
    a.storeCurrentSystem(); a.enterSystem(x); p.pump(200);
    double[] r1=snap(a, target);
    bad+=report(p, "owner away and back", l1, r1);
    // case 2: the owner leaves; the joiner looks at the system for a while, then leaves; the owner comes back
    double[] l2=snap(a, target);
    a.storeCurrentSystem(); a.enterSystem(y); p.pump(500);
    Galaxy.StarSys bx=b.galaxy.systems.get(x.index);
    b.storeCurrentSystem(); b.enterSystem(bx); p.pump(4000);
    double[] mid=snap(b, target);
    p.log("COOP joiner watching "+bx.name+": craft "+(mid==null?"not shown":"on screen"));
    b.storeCurrentSystem(); b.enterSystem(b.galaxy.systems.get(z.index)); p.pump(1500);
    a.storeCurrentSystem(); a.enterSystem(x); p.pump(200);
    double[] r2=snap(a, target);
    bad+=report(p, "owner away, other player watched", l2, r2);
    b.toTitle(); p.pump(800); a.toTitle(); p.pump(300);
    org.junit.Assert.assertEquals("craft and worlds come back in step", 0, bad);
  }

  /** a survey craft coasting outward from home's distance toward the next world out; returns that world's name */
  static String addCoaster(CoopAwayTest p, SimView v, Galaxy.StarSys st) throws Exception {
    CivView c=v.civView; Civ civ=v.civ; Body star=v.anchorBody(); Body home=c.find(civ.homeBody);
    if (home==null) for (Body bd: v.bodies) if (!bd.star && !bd.moon && bd.craft==0) { home=bd; break; }
    double rH=Math.hypot(home.x-star.x,home.y-star.y);
    Body target=null; for (Body bd: v.bodies) if (!bd.star && !bd.moon && bd.craft==0 && bd!=home) { double r=Math.hypot(bd.x-star.x,bd.y-star.y); if (r>rH && (target==null || r<Math.hypot(target.x-star.x,target.y-star.y))) target=bd; }
    double rT=Math.hypot(target.x-star.x,target.y-star.y);
    Civ.CraftRec k=new Civ.CraftRec(); k.sys=st.index; k.kind=Civ.K_SURVEY; k.name=civ.newCraftName(k.kind); k.orbit=false; k.ref=star.name;
    double aa=(rH+rT)/2, vp=Math.sqrt(SimView.G*star.m*(2/rH-1/aa)), ang=Math.atan2(home.y-star.y,home.x-star.x)+0.5;
    k.rx=Math.cos(ang)*rH; k.ry=Math.sin(ang)*rH; k.rvx=-Math.sin(ang)*vp; k.rvy=Math.cos(ang)*vp; k.dv=civ.craftDv(k.kind);
    civ.crafts.add(k); coaster=k;
    c.spawnLive(k); p.pump(300);
    p.log("COOP coaster "+k.name+" toward "+target.name);
    return target.name;
  }
  static Civ.CraftRec coaster;

  /** {craft x, y, vx, vy, target x, y, vx, vy (all against the star), sim time, day, star mass}, or null if the craft isn't on screen there */
  static double[] snap(SimView v, String target) {
    Body star=v.anchorBody(), t=v.civView.find(target), cb=null;
    for (Body bd: v.bodies) if (bd.alive && bd.craft!=0 && coaster.name.equals(bd.name)) cb=bd;
    if (cb==null || t==null || star==null) return null;
    return new double[]{cb.x-star.x, cb.y-star.y, cb.vx-star.vx, cb.vy-star.vy, t.x-star.x, t.y-star.y, t.vx-star.vx, t.vy-star.vy, v.simTime, v.civ.day, star.m};
  }

  /** where a body coasting round the star from (x, y, vx, vy) is after dt: x, y */
  static double[] coast(double x, double y, double vx, double vy, double mu, double dt) {
    int n=Math.max(1, (int) Math.ceil(Math.abs(dt)/0.002));
    double h=dt/n;
    for (int i=0;i<n;i++) { // RK4
      double[] k1=acc(x,y,mu), k2=acc(x+vx*h/2,y+vy*h/2,mu), k3=acc(x+(vx+k1[0]*h/2)*h/2,y+(vy+k1[1]*h/2)*h/2,mu);
      double ax2=k2[0], ay2=k2[1];
      double nx=x+h*(vx+h/6*(k1[0]+ax2+k3[0])), ny=y+h*(vy+h/6*(k1[1]+ay2+k3[1]));
      double[] k4=acc(x+vx*h+k3[0]*h*h/2, y+vy*h+k3[1]*h*h/2, mu);
      double nvx=vx+h/6*(k1[0]+2*ax2+2*k3[0]+k4[0]), nvy=vy+h/6*(k1[1]+2*ay2+2*k3[1]+k4[1]);
      x=nx; y=ny; vx=nvx; vy=nvy;
    }
    return new double[]{x,y};
  }
  static double[] acc(double x, double y, double mu){ double r=Math.hypot(x,y), k=-mu/(r*r*r); return new double[]{k*x,k*y}; }

  static int report(CoopAwayTest p, String what, double[] l, double[] r) {
    if (l==null || r==null) { p.log("FAIL: "+what+": craft not on screen ("+(l==null?"leaving":"back")+")"); return 1; }
    double dt=r[8]-l[8], mu=SimView.G*l[10];
    double[] pc=coast(l[0],l[1],l[2],l[3],mu,dt), pt=coast(l[4],l[5],l[6],l[7],mu,dt);
    double want=ang(Math.atan2(pc[1],pc[0])-Math.atan2(pt[1],pt[0])), got=ang(Math.atan2(r[1],r[0])-Math.atan2(r[5],r[4]));
    double was=ang(Math.atan2(l[1],l[0])-Math.atan2(l[5],l[4]));
    p.log("COOP "+what+": "+f(r[9]-l[9])+" days, sim time "+f(dt)+(Math.abs(dt)<1e-9?" (system held still)":" (system kept running)")
        +"; craft to target "+f(was)+" on leaving, "+f(got)+" on return, physics says "+f(want));
    if (Math.abs(ang(got-want))>0.03) { p.log("FAIL: "+what+": craft and worlds out of step by "+f(ang(got-want))+" rad"); return 1; }
    return 0;
  }
  static double ang(double x){ while (x>Math.PI) x-=2*Math.PI; while (x<-Math.PI) x+=2*Math.PI; return x; }
  static String f(double x){ return String.format(java.util.Locale.US,"%.3f",x); }
}
