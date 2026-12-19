package net.notaglitch.SolarSim;
/** item 2 and 4 of the material update: craft need named key materials, kept in per-system stockpiles fed by mining */
public class MatsRunner {
  static void run(MatsTest p) throws Exception {
    SimView v=p.v; CivView.tradersOn=false; CivView.flaresOn=false; CivView.starEventsOn=false; CivView.rivalsOn=false;
    v.cSeed=7919*4; v.cDirty=true; p.tap(519); p.frames(5); try { p.tap(CivView.C_TUT_SKIP); } catch (RuntimeException e) {}
    v.selected=null; p.frames(1);
    CivView cv=v.civView; Civ civ=v.civ; int sys=v.currentSystem.index; int fails=0;
    p.log("MATS home "+sys+"/"+civ.homeSys+" start stock: "+Civ.matsText(civ.matStock.get(civ.homeSys)));
    if (civ.matStock.get(civ.homeSys)==null || civ.matStock.get(civ.homeSys)[Materials.K_IRON] < 100) { fails++; p.log("MATSFAIL no starting stockpile at home"); }
    civ.res[Civ.CR]=1e6; civ.res[Civ.FOOD]=1e6; civ.res[Civ.METAL]=1e6; civ.res[Civ.FUEL]=1e6; civ.res[Civ.EXO]=1e6;
    // mining brings key materials up into this system's stockpile
    Civ.Deposits dep=new Civ.Deposits(){ public double[] of(Civ.Colony c){ return cv.deposits(c.sys,c.body,c.ptype);} public double[] reserves(Civ.Colony c){ return cv.reservesOf(c.sys,c.body,c.ptype);} public Materials.Comp comp(Civ.Colony c){ return cv.compOf(c.sys,c.body,c.ptype);} };
    Body w=null; for (Body b: v.bodies) if (b.alive && !b.star && b.craft==0 && !b.debris && Civ.solid(b.ptype) && b.ptype!=9 && !b.name.equals(civ.homeBody) && b.m>0.05) { w=b; break; }
    Materials.Comp ir=new Materials.Comp(); ir.add("Iron",0xFF9A8A7A,0.6); ir.add("Silicates",0xFFAA9988,0.3); ir.add("Water ice",0xFFCCEEFF,0.1); w.comp=ir; v.sceneDirty=true;
    Civ.Colony c=new Civ.Colony(); c.sys=sys; c.body=w.name; c.ptype=w.ptype; c.moon=w.moon; c.mine=5; civ.colonies.add(c);
    double[] s0=civ.matStock.get(sys).clone();
    for (int d=0; d<10; d++) civ.tick(1, dep);
    double[] s1=civ.matStock.get(sys);
    StringBuilder g=new StringBuilder(); for (int i=0;i<Materials.NKEY;i++) g.append(Materials.KEY_SHORT[i]).append(String.format(" +%.1f ", s1[i]-s0[i]));
    p.log("MATS 10 days mining "+w.name+" ("+Materials.classLine(w)+"): "+g);
    if (s1[Materials.K_IRON]-s0[Materials.K_IRON] <= 0) { fails++; p.log("MATSFAIL an iron world's mine brought up no iron"); }
    if (s1[Materials.K_HE3]-s0[Materials.K_HE3] > 1e-9) { fails++; p.log("MATSFAIL helium-3 from a world with none"); }
    if (s1[Materials.K_TITANIUM]-s0[Materials.K_TITANIUM] <= 0) { fails++; p.log("MATSFAIL a rocky world's crust gave no titanium"); }
    // the home world and its moons never run out, and their mines stop at HOME_MINE_CAP
    { String hm=civ.homeBody+" I"; Body hb=null; for (Body b: v.bodies) if (b.alive && b.name.equals(hm)) hb=b;
      boolean inex=civ.inexhaustible(sys, hm), other=civ.inexhaustible(sys, w.name);
      if (!inex || other) { fails++; p.log("MATSFAIL inexhaustible: home moon "+inex+", other world "+other); }
      if (hb!=null) {
        Civ.Colony hc=new Civ.Colony(); hc.sys=sys; hc.body=hm; hc.ptype=hb.ptype; hc.moon=true; hc.mine=Civ.HOME_MINE_CAP+2; civ.colonies.add(hc);
        double t0=civ.matStock.get(sys)[Materials.K_TITANIUM];
        for (int d=0; d<10; d++) civ.tick(1, dep);
        double t1=civ.matStock.get(sys)[Materials.K_TITANIUM];
        boolean dug=civ.mined.containsKey(Civ.key(sys, hm));
        p.log(String.format("MATS home moon %s: maxMine %d (empire %d), worked out %s, 10 days of titanium from home %+.2f", hm, civ.maxMine(hc), civ.maxMine(), dug, t1-t0));
        if (dug) { fails++; p.log("MATSFAIL the home moon was drawn down"); }
        if (civ.maxMine(hc)>Civ.HOME_MINE_CAP) { fails++; p.log("MATSFAIL home mines go past the cap"); }
        if (t1-t0<=0) { fails++; p.log("MATSFAIL no titanium trickle at home"); }
        String ml=null; v.selected=hb; for (String x: v.bodyStats(hb)) if (x.startsWith("Mining: never")) ml=x;
        p.log("MATS home moon card: "+ml);
        if (ml==null) { fails++; p.log("MATSFAIL the home moon's card doesn't say it never runs out"); }
        v.selected=null; civ.colonies.remove(hc);
      } else p.log("MATS no home moon named "+hm+" in this system"); }
    // no stock, no craft
    Body home=null; for (Body b: v.bodies) if (b.alive && b.name.equals(civ.homeBody)) home=b;
    double[] keep=civ.matStock.get(sys).clone();
    java.util.Arrays.fill(civ.matStock.get(sys), 0);
    int nc=civ.crafts.size(); v.toastText.clear();
    Civ.CraftRec k=cv.launchWith(home, cv.launchState(home), Civ.K_STATION);
    p.frames(1); String why=""; for (String x: v.toastText) if (x.startsWith("Need")) why=x;
    p.log("MATS empty stockpile launch: "+(k==null?"refused":"LAUNCHED")+" · "+why);
    if (k!=null || !why.contains("iron")) { fails++; p.log("MATSFAIL launched a station from an empty stockpile"); }
    // with stock it launches and takes the recipe
    System.arraycopy(keep,0,civ.matStock.get(sys),0,keep.length);
    double fe=civ.matStock.get(sys)[Materials.K_IRON];
    k=cv.launchWith(home, cv.launchState(home), Civ.K_STATION);
    double used=fe-civ.matStock.get(sys)[Materials.K_IRON];
    p.log(String.format("MATS launch with stock: %s, iron used %.0f (recipe %s)", k==null?"refused":k.name, used, Civ.matsText(civ.kindMats(Civ.K_STATION))));
    if (k==null || Math.abs(used-civ.kindMats(Civ.K_STATION)[Materials.K_IRON])>1e-6) { fails++; p.log("MATSFAIL launch didn't take its iron"); }
    // a system off the trade network can't use home's stock; once linked by freight to a port it can, and takes its own first
    int s2=(sys+1)%v.galaxy.systems.size();
    double[] need=civ.kindMats(Civ.K_STATION);
    boolean offOk=civ.affordMats(s2, need);
    p.log("MATS off-network system can build from home's stock: "+offOk+" · "+civ.missingMats(s2, need));
    if (offOk) { fails++; p.log("MATSFAIL an unlinked system drew on home's stockpile"); }
    Civ.Colony pc=new Civ.Colony(); pc.sys=s2; pc.body="Portworld"; pc.ptype=2; pc.port=true; civ.colonies.add(pc);
    Civ.Freight fr=new Civ.Freight(); fr.a=sys; fr.b=s2; fr.jumps=1; civ.freight.add(fr);
    civ.matStock.put(s2, new double[]{10,0,0,0,0,0});
    // Phase C1: a linked system no longer draws on home's stock; the build orders what's short and a load brings it
    TestKit.fleet(civ, sys, 1, 1); // a freighter and a tanker at home carry it
    boolean onOk=civ.affordMats(s2, need); double h0=civ.matStock.get(sys)[Materials.K_IRON];
    String said=civ.needMats(s2, need);
    boolean ev0=Supply.eventsOn; Supply.eventsOn=false; // a random freight accident would lose part of the load, and home would send more
    double cut=0; for (int d=0; d<600 && !civ.affordMats(s2, need); d++) { civ.day+=1; Logistics.day(civ, v.galaxy, 1); cut=h0-civ.matStock.get(sys)[Materials.K_IRON]; }
    Supply.eventsOn=ev0;
    boolean got=civ.affordMats(s2, need);
    p.log(String.format("MATS linked system: can build at once %s · %s · delivered %s, home iron %.0f -> %.0f", onOk, said, got, h0, civ.matStock.get(sys)[0]));
    if (onOk || said==null || !said.contains("ordered") || !got || Math.abs(cut-(need[0]-10))>1e-6) { fails++; p.log("MATSFAIL network draw wrong"); }
    // saved and loaded
    Civ back=Civ.load(civ.save()); double[] bk=back==null?null:back.matStock.get(sys);
    p.log("MATS save/load: "+(bk==null?"none":Civ.matsText(bk)));
    if (bk==null || Math.abs(bk[0]-civ.matStock.get(sys)[0])>1e-6) { fails++; p.log("MATSFAIL stockpile not saved"); }
    // co-op: a joiner's spend travels as a change and lands on top of what the host has mined since
    java.util.LinkedHashMap<String,String> base=new java.util.LinkedHashMap<>(), local=new java.util.LinkedHashMap<>(), host=new java.util.LinkedHashMap<>();
    base.put("mstock\t5", "mstock\t5\t100\t0\t0\t0\t0\t0"); local.put("mstock\t5", "mstock\t5\t70\t0\t0\t0\t0\t0"); host.put("mstock\t5", "mstock\t5\t120\t0\t0\t0\t0\t0");
    Coop.Diff d=new Coop.Diff(); Coop.mstockDeltas(local, base, d);
    for (String l: d.sets) Coop.addMats(host, l);
    p.log("MATS co-op: diff "+d.sets+" -> host "+host.get("mstock\t5"));
    if (Math.abs(Coop.matsOf(host.get("mstock\t5"))[0]-90)>1e-6) { fails++; p.log("MATSFAIL co-op stockpile merge"); }
    // helium-3: harvested from gas giants beyond the home system, never in it
    int gs=-1; String gb=null;
    for (Galaxy.StarSys gsys: v.galaxy.systems) { if (gsys.index==civ.homeSys) continue; for (Galaxy.Planet pl: gsys.planets) if (pl.type==7) { gs=gsys.index; gb=pl.name; break; } if (gs>=0) break; }
    String hb=null; for (Galaxy.Planet pl: v.galaxy.systems.get(civ.homeSys).planets) if (pl.type==7 || pl.type==8) hb=pl.name;
    p.log("MATS he3 factor: outer giant "+gb+" = "+civ.he3Factor(gs,gb)+", home giant "+hb+" = "+(hb==null?"none":""+civ.he3Factor(civ.homeSys,hb)));
    if (civ.he3Factor(gs,gb)<=0 || (hb!=null && civ.he3Factor(civ.homeSys,hb)!=0) || civ.he3Factor(civ.homeSys,gb)!=0) { fails++; p.log("MATSFAIL helium-3 factor wrong"); }
    Civ.CraftRec hv=new Civ.CraftRec(); hv.sys=gs; hv.kind=Civ.K_HARVEST; hv.name="Harvester X"; hv.orbit=true; hv.host=gb; civ.crafts.add(hv);
    Civ.CraftRec hh=null; if (hb!=null) { hh=new Civ.CraftRec(); hh.sys=civ.homeSys; hh.kind=Civ.K_HARVEST; hh.name="Harvester H"; hh.orbit=true; hh.host=hb; civ.crafts.add(hh); }
    double he0=civ.matsFor(gs)[Materials.K_HE3], hh0=civ.matStock.get(civ.homeSys)[Materials.K_HE3];
    for (int dd=0; dd<10; dd++) civ.tick(1, dep);
    double he1=civ.matStock.containsKey(gs)?civ.matStock.get(gs)[Materials.K_HE3]:0, hh1=civ.matStock.get(civ.homeSys)[Materials.K_HE3];
    p.log(String.format("MATS 10 days of harvesters: outer system helium-3 %.1f -> %.1f, home %.1f -> %.1f", he0, he1, hh0, hh1));
    if (he1 < 5) { fails++; p.log("MATSFAIL a harvester at an outer gas giant brought up no helium-3"); }
    if (hh1 > hh0+1e-9) { fails++; p.log("MATSFAIL helium-3 harvested in the home system"); }
    civ.crafts.remove(hv); if (hh!=null) civ.crafts.remove(hh);
    if (hb!=null) { Body hgb=null; for (Body b: v.bodies) if (b.alive && b.name.equals(hb)) hgb=b;
      if (hgb!=null) { String hl=null; for (String x: v.bodyStats(hgb)) if (x.startsWith("Helium-3")) hl=x; p.log("MATS home giant card: "+hl);
        if (hl==null || !hl.contains("none")) { fails++; p.log("MATSFAIL home giant card doesn't say it has no helium-3"); } } }
    // the star card shows the stockpile, and the launch line its recipe
    Body star=null; for (Body b: v.bodies) if (b.alive && b.star) { star=b; break; }
    String line=null; for (String s: v.bodyStats(star)) if (s.startsWith("Stockpile here")) line=s;
    p.log("MATS star card: "+line);
    if (line==null) { fails++; p.log("MATSFAIL no stockpile on the star card"); }
    p.log("MATS recipe text: "+Civ.fullCostText(civ.kindCost(Civ.K_STATION),0,civ.kindMats(Civ.K_STATION)));
    v.selected=star; v.follow=true; p.frames(10); p.shot("mats_star");
    p.log("MATSTEST fails="+fails);
    if (fails>0) throw new AssertionError("mats fails "+fails);
  }
}
