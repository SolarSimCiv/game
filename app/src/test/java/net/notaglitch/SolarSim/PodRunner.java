package net.notaglitch.SolarSim;
public class PodRunner { static void run(PodTest p) throws Exception {
  SimView v = p.v; CivView.flaresOn=false; CivView.tradersOn=false; CivView.starEventsOn=false;
  v.cSeed=7919*4; v.cDirty=true; p.tap(519); p.frames(5); p.tap(CivView.C_TUT_SKIP); v.selected=null; p.frames(1);
  CivView c=v.civView; Civ civ=v.civ; int home=v.currentSystem.index;
  Body target=null; for (Body b: v.bodies) if (b.alive && b.moon && civ.colony(home,b.name)==null) { target=b; break; }
  double cr0=civ.res[0];
  CivView.Pod pod=new CivView.Pod(); pod.from=target; pod.to=target; pod.payload=Civ.P_MINE; pod.sys=home; pod.sysName=v.currentSystem.name; pod.owner=civ; c.pods.add(pod);
  Galaxy.StarSys other=null; for (Galaxy.StarSys s: v.galaxy.systems) if (s.index!=home && !s.merged) { other=s; break; }
  v.storeCurrentSystem(); v.enterSystem(other); p.frames(2);
  Civ.Colony k=civ.colony(home,target.name);
  p.log("POD landed after leaving: "+(k!=null && k.mine>0)+" in sys "+(k==null?-1:k.sys)+" (home "+home+"), now in "+v.currentSystem.index);
  // race: scope pod onto the mined moon is refunded
  CivView.Pod p2=new CivView.Pod(); p2.from=target; p2.to=target; p2.payload=Civ.P_SCOPE; p2.sys=home; p2.sysName="x"; p2.owner=civ;
  double before=civ.res[0]; c.land(p2); p.log("POD scope on mined moon refunded: +"+(civ.res[0]-before)+" CR scope="+k.scope);
  // supernova clears world ops
  Civ.WorldOp w=new Civ.WorldOp(); w.sys=other.index; w.body="x"; w.op=0; w.level=1; civ.ops.add(w);
  c.supernova(other.index); p.log("POD ops after supernova in that system: "+civ.ops.size());
}}
