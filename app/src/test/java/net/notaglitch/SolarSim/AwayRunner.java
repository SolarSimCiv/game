package net.notaglitch.SolarSim;
/** a craft coasting between worlds (not in orbit) while you look at another system: does it keep moving? */
public class AwayRunner { static void run(AwayTest p) throws Exception {
  SimView v = p.v; CivView.flaresOn=false; CivView.tradersOn=false; CivView.starEventsOn=false;
  v.cSeed=7919*4; v.cDirty=true; p.tap(519);
  p.frames(5); p.tap(CivView.C_TUT_SKIP); v.selected=null; p.frames(1);
  CivView c = v.civView; Civ civ=v.civ;
  Galaxy.StarSys st=v.currentSystem; Body star=v.anchorBody(); Body home=c.find(civ.homeBody);
  // the planet just outside home
  Body target=null; for (Body b: v.bodies) if (!b.star && !b.moon && b.craft==0 && b!=home && Math.hypot(b.x-star.x,b.y-star.y) > Math.hypot(home.x-star.x,home.y-star.y) && (target==null || Math.hypot(b.x-star.x,b.y-star.y) < Math.hypot(target.x-star.x,target.y-star.y))) target=b;
  double rT=Math.hypot(target.x-star.x,target.y-star.y), rH=Math.hypot(home.x-star.x,home.y-star.y);
  // a craft coasting outward from home's distance on a transfer ellipse toward the target's distance
  Civ.CraftRec k=new Civ.CraftRec(); k.sys=st.index; k.kind=Civ.K_SURVEY; k.name=civ.newCraftName(k.kind); k.orbit=false; k.host=null; k.ref=star.name;
  double a=(rH+rT)/2, mu=SimView.G*star.m, vp=Math.sqrt(mu*(2/rH-1/a)), ang=Math.atan2(home.y-star.y,home.x-star.x)+0.5;
  k.rx=Math.cos(ang)*rH; k.ry=Math.sin(ang)*rH; k.rvx=-Math.sin(ang)*vp; k.rvy=Math.cos(ang)*vp; k.dv=civ.craftDv(k.kind); civ.crafts.add(k);
  v.loadSystem(st); p.frames(3);
  star=v.anchorBody(); target=c.find(target.name);
  p.log("AWAY target "+target.name+" r="+f(rT)+" home r="+f(rH));
  // control: how far they move here in 120 frames
  double d0=civ.day; double[] s0=snap(v,c,k,star,target);
  p.frames(120);
  double[] s1=snap(v,c,k,star,target);
  p.log("AWAY watching: "+f(civ.day-d0)+" days: craft angle "+f(s0[0])+" -> "+f(s1[0])+" r "+f(s0[1])+" -> "+f(s1[1])+" | target angle "+f(s0[2])+" -> "+f(s1[2]));
  // away, the way the game travels: store this system, enter another, stay a stretch, enter this one again
  v.speedIdx=SimView.CIV_SPEEDS.length-1;
  p.frames(600); // a while here first, so the worlds have moved from where they were made
  Galaxy.StarSys other=null; for (Galaxy.StarSys s: v.galaxy.systems) if (s!=st && s.owner==v.galaxy) { other=s; break; }
  star=v.anchorBody(); target=c.find(target.name);
  double dLeave=civ.day; double[] sL=snap(v,c,k,star,target);
  v.storeCurrentSystem(); v.enterSystem(other); p.frames(600);
  double away=civ.day-dLeave;
  v.storeCurrentSystem(); v.enterSystem(st); p.frames(1);
  star=v.anchorBody(); target=c.find(target.name);
  double[] sB=snap(v,c,k,star,target);
  p.log("AWAY saved snapshot: "+(st.saved!=null));
  p.log("AWAY left at day "+f(dLeave)+", away "+f(away)+" days in "+other.name);
  p.log("AWAY craft  angle "+f(sL[0])+" -> "+f(sB[0])+"  r "+f(sL[1])+" -> "+f(sB[1]));
  p.log("AWAY target angle "+f(sL[2])+" -> "+f(sB[2])+"  (where it was made: "+f(s0[2])+")");
  double craftToTarget0=ang(sL[0]-sL[2]), craftToTarget1=ang(sB[0]-sB[2]);
  p.log("AWAY craft is "+f(craftToTarget0)+" rad from the target when you leave, "+f(craftToTarget1)+" rad when you come back");
  if (Math.abs(ang(craftToTarget1-craftToTarget0)) > 0.05) p.log("FAIL: the craft and the worlds came back out of step");
  org.junit.Assert.assertTrue("a system with your craft in it is saved as you left it", st.saved != null || v.currentSystem==st);
  org.junit.Assert.assertTrue("the craft and the worlds come back in step", Math.abs(ang(craftToTarget1-craftToTarget0)) <= 0.05);
}
static double ang(double a){ while (a>Math.PI) a-=2*Math.PI; while (a<-Math.PI) a+=2*Math.PI; return a; }
static double[] snap(SimView v, CivView c, Civ.CraftRec k, Body star, Body target){
  Body b=(Body)k.body; double ca=b==null?Double.NaN:Math.atan2(b.y-star.y,b.x-star.x), cr=b==null?Double.NaN:Math.hypot(b.x-star.x,b.y-star.y);
  return new double[]{ca, cr, Math.atan2(target.y-star.y,target.x-star.x), v.civ.day};
}
static String f(double x){ return String.format(java.util.Locale.US,"%.3f",x); }
}
