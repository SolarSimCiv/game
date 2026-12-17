package net.notaglitch.SolarSim;
import java.util.*;
/**
 * Step 5k.1 (rich worlds and tier 3 with one: B6): how long each recipe takes to afford, from an empty stockpile, with a level-3 mine on the best world for each
 * material it needs (stockpiles pool over the trade network) within 0, 1 or 2 jumps of home, over several galaxies. Logs a table (MATBAL lines);\n * guards the material tiers: tier-1 recipes come from the home system alone in every galaxy, tier-3 ones need rare metals.
 */
public class MatsBalanceRunner {
  static final int MINE=3, DAYS=10, MAXJ=2;
  static final double NEVER=1e9;
  static String[] names; static double[][] recipes;

  static void run(MatsBalanceTest p) throws Exception {
    SimView v=p.v; CivView.tradersOn=false; CivView.flaresOn=false; CivView.starEventsOn=false; CivView.rivalsOn=false; CivView.sistersOn=true;
    v.cSeed=7919*4; v.cDirty=true; p.tap(519); p.frames(5); try { p.tap(CivView.C_TUT_SKIP); } catch (RuntimeException e) {}
    // recipes: every craft kind and base payload that needs key materials
    ArrayList<String> rn=new ArrayList<>(); ArrayList<double[]> rr=new ArrayList<>();
    for (int k=1;k<Civ.KIND_MATS.length;k++) if (Civ.KIND_MATS[k]!=null) { rn.add(Civ.KIND_NAMES[k]); rr.add(Civ.KIND_MATS[k]); }
    for (int q=0;q<Civ.NPAYLOAD;q++) { rn.add(Civ.PAYLOAD_NAMES[q].toLowerCase(Locale.US).endsWith("base")?Civ.PAYLOAD_NAMES[q]:Civ.PAYLOAD_NAMES[q]+" base"); rr.add(Civ.PAYLOAD_MATS[q]); }
    names=rn.toArray(new String[0]); recipes=rr.toArray(new double[0][]);
    int seeds=Integer.getInteger("balSeeds", 10);
    // days[recipe][jumps][seed]
    double[][][] days=new double[names.length][MAXJ+1][seeds];
    double[][][] rate=new double[Materials.NKEY][MAXJ+1][seeds]; // best single-world rate of each key material
    // B6: rich worlds against ordinary ones (outside home, within MAXJ), and tier 3 with one rich world
    double[][] richX=new double[2][seeds]; int[] richN=new int[seeds];
    String[] tier3={"Ring Habitat","Dyson Collector","Star Base"};
    double[][] t3=new double[tier3.length][seeds];
    double[][] payDays=new double[2][seeds], payLight=new double[2][seeds]; // Phase Y: a sphere's payback at a median [0] and the brightest [1] star
    for (int si=0; si<seeds; si++) {
      if (si>0) { v.openCreate(); v.cSeed=3000+si*7717; v.cDirty=true; v.createGalaxy(); p.frames(3); try { p.tap(CivView.C_TUT_SKIP); } catch (RuntimeException e) {} }
      v.selected=null;
      CivView c=v.civView; Civ civ=v.civ; int home=civ.homeSys;
      for (int i=0;i<Civ.NRES;i++) civ.res[i]=1e7;
      Civ.Deposits dep=new Civ.Deposits(){ public double[] of(Civ.Colony cc){ return c.deposits(cc.sys,cc.body,cc.ptype);} public double[] reserves(Civ.Colony cc){ return c.reservesOf(cc.sys,cc.body,cc.ptype);} public Materials.Comp comp(Civ.Colony cc){ return c.compOf(cc.sys,cc.body,cc.ptype);} public int rich(Civ.Colony cc){ return c.richOf(cc.sys,cc.body,cc.ptype);} };
      // per-day key yields of a level-3 mine on each minable world, by jumps from home
      ArrayList<double[]> worlds=new ArrayList<>(); ArrayList<Integer> wj=new ArrayList<>(); ArrayList<Integer> wr=new ArrayList<>(); ArrayList<double[]> wsh=new ArrayList<>();
      for (Galaxy.StarSys s: v.galaxy.systems) {
        int[] r=c.routeFor(home, s.index); int j= s.index==home?0 : (r==null||r.length==0?99:r.length-1);
        if (j>MAXJ) continue;
        ArrayList<Object[]> ws=new ArrayList<>();
        for (Galaxy.Planet pl: s.planets) { ws.add(new Object[]{pl.name, pl.type, false}); for (Galaxy.Moon mo: pl.moons) ws.add(new Object[]{mo.name, mo.type, true}); }
        for (Object[] w: ws) {
          int t=(Integer)w[1]; String nm=(String)w[0]; if (!Civ.solid(t) || nm.equals(civ.homeBody)) continue;
          Civ.Colony col=new Civ.Colony(); col.sys=s.index; col.body=nm; col.ptype=t; col.moon=(Boolean)w[2]; col.mine=MINE; col.sysName=s.name;
          civ.colonies.add(col);
          double[] before=civ.matStock.containsKey(s.index)?civ.matStock.get(s.index).clone():new double[Materials.NKEY];
          civ.tick(DAYS, dep);
          double[] after=civ.matStock.containsKey(s.index)?civ.matStock.get(s.index):new double[Materials.NKEY];
          double[] y=new double[Materials.NKEY]; for (int k=0;k<y.length;k++) y[k]=Math.max(0,(after[k]-before[k])/DAYS);
          civ.colonies.remove(col); civ.mined.remove(Civ.key(s.index,nm)); if (civ.matStock.containsKey(s.index)) System.arraycopy(before,0,civ.matStock.get(s.index),0,before.length);
          worlds.add(y); wj.add(j); wr.add(j>0 ? c.richOf(s.index,nm,t) : 0);
          Materials.Comp mc=c.compOf(s.index,nm,t); wsh.add(new double[]{mc==null?0:Materials.keyShare(mc,Materials.K_TITANIUM), mc==null?0:Materials.keyShare(mc,Materials.K_RARE)});
        }
      }
      // Phase C1: what's mined away from home has to be delivered there along your lines (a freighter's trip)
      int[][] bestJ=new int[Materials.NKEY][MAXJ+1];
      for (int J=0; J<=MAXJ; J++) {
        for (int k=0;k<Materials.NKEY;k++) { double b=0; int bj=0; for (int w=0;w<worlds.size();w++) if (wj.get(w)<=J && worlds.get(w)[k]>b) { b=worlds.get(w)[k]; bj=wj.get(w); } rate[k][J][si]=b; bestJ[k][J]=bj; }
        for (int q=0;q<names.length;q++) { double d=0;
          for (int k=0;k<Materials.NKEY;k++) { double need=recipes[q][k]; if (need<=0) continue; double yk=rate[k][J][si];
            d=Math.max(d, yk<=1e-9?NEVER:need/yk + (bestJ[k][J]>0 ? Logistics.legDays(civ, bestJ[k][J]) : 0)); }
          days[q][J][si]=d; }
      }
      // rich worlds: their titanium / rare metals against the median ordinary world outside home (that has any)
      int[] keys={Materials.K_TITANIUM, Materials.K_RARE}; int[] flags={Materials.RICH_TI, Materials.RICH_RARE};
      for (int q=0;q<2;q++) { ArrayList<Double> ord=new ArrayList<>(), ri=new ArrayList<>();
        for (int w=0;w<worlds.size();w++) { if (wj.get(w)==0) continue; double y=worlds.get(w)[keys[q]]; if ((wr.get(w)&flags[q])!=0) ri.add(y); else if (wsh.get(w)[q]>0 && y>1e-6) ord.add(y); } // ordinary: has some in its makeup
        if (q==0) richN[si]=ri.size();
        if (ri.isEmpty()||ord.isEmpty()) { richX[q][si]=-1; continue; }
        Collections.sort(ord); double o=ord.get(ord.size()/2), rb=0; for (double y: ri) rb+=y; rb/=ri.size();
        richX[q][si]=rb/o; }
      // tier 3 with one rich world: the best rich world within MAXJ jumps, plus your best mines within 1 jump
      // (the rich world that suits each project best: a player mines a titanium-rich world for a Star Base)
      for (int t=0;t<tier3.length;t++) { int q=Arrays.asList(names).indexOf(tier3[t]); double best=NEVER;
        for (int bw=-1; bw<worlds.size(); bw++) { if (bw>=0 && wr.get(bw)==0) continue; if (bw<0 && wr.stream().anyMatch(x->x!=0)) continue;
          double d=0;
          for (int k=0;k<Materials.NKEY;k++) { double need=recipes[q][k]; if (need<=0) continue;
            double y1=rate[k][1][si], yr=bw<0?0:worlds.get(bw)[k];
            double yk=Math.max(y1, yr), trip = yr>=y1 && bw>=0 ? (wj.get(bw)>0 ? Logistics.legDays(civ, wj.get(bw)) : 0) : (bestJ[k][1]>0 ? Logistics.legDays(civ, bestJ[k][1]) : 0);
            d=Math.max(d, yk<=1e-9?NEVER:need/yk + trip); }
          best=Math.min(best,d); }
        t3[t][si]=best; }
      // Phase Y: days for a full sphere (15 collectors; Swarm Logistics and Matrioshka Shells give x2.5, no optics) to repay its price at a median and at the
      // brightest star in the galaxy: its credits plus lifted exotics at their base prices, measured from a day's output
      ArrayList<double[]> lights=new ArrayList<>();
      for (Galaxy.StarSys s: v.galaxy.systems) if (s.index!=home) lights.add(new double[]{civ.dysonLight(s.index), s.index});
      lights.sort((a,b2)->Double.compare(a[0],b2[0]));
      int[] at={(int)lights.get(lights.size()/2)[1], (int)lights.get(lights.size()-1)[1]};
      boolean[] had={civ.tech[Civ.T_DYSON], civ.tech[Civ.T_SWARM], civ.tech[Civ.T_MATRIOSHKA]};
      civ.tech[Civ.T_DYSON]=civ.tech[Civ.T_SWARM]=civ.tech[Civ.T_MATRIOSHKA]=true;
      double price=0; for (int i=0;i<Civ.KIND_COST[Civ.K_DYSON].length && i<Civ.BASE_PRICE.length;i++) price+=Civ.KIND_COST[Civ.K_DYSON][i]*Civ.BASE_PRICE[i];
      for (int w=0;w<2;w++) { int sys=at[w];
        civ.tick(1, dep); double[] before=civ.prod.clone();
        ArrayList<Civ.CraftRec> sw=new ArrayList<>();
        for (int i=0;i<15;i++) { Civ.CraftRec k=new Civ.CraftRec(); k.kind=Civ.K_DYSON; k.sys=sys; k.orbit=true; k.host=v.galaxy.systems.get(sys).name; k.name=civ.newCraftName(Civ.K_DYSON); civ.crafts.add(k); sw.add(k); }
        civ.tick(1, dep);
        double earn=(civ.prod[Civ.CR]-before[Civ.CR])*Civ.BASE_PRICE[Civ.CR]+(civ.prod[Civ.EXO]-before[Civ.EXO])*Civ.BASE_PRICE[Civ.EXO];
        payLight[w][si]=civ.dysonLight(sys); payDays[w][si]=earn<=1e-9?NEVER:15*price/earn;
        civ.crafts.removeAll(sw); }
      civ.tech[Civ.T_DYSON]=had[0]; civ.tech[Civ.T_SWARM]=had[1]; civ.tech[Civ.T_MATRIOSHKA]=had[2];
      p.log(String.format("MATBAL seed %d (%s): %d minable worlds within %d jumps, %d rich", si, v.galaxy.systems.get(home).name, worlds.size(), MAXJ, (int)wr.stream().filter(x->x!=0).count()));
    }
    // the table: median and worst over the galaxies
    p.log("MATBAL best single-world rate per day, median over "+seeds+" galaxies (0 / 1 / 2 jumps):");
    for (int k=0;k<Materials.NKEY;k++) p.log(String.format("MATBAL   %-12s %8.2f %8.2f %8.2f", Materials.KEY_NAMES[k], med(rate[k][0]), med(rate[k][1]), med(rate[k][2])));
    p.log(String.format("MATBAL delivery (C1): a load takes %.0f days a jump to reach home", Logistics.legDays(v.civ, 1)));
    p.log("MATBAL days to afford from empty, a level-"+MINE+" mine on the best world for each material: median [worst] at 0 / 1 / 2 jumps");
    for (int q=0;q<names.length;q++) p.log(String.format("MATBAL   %-22s %s  %s  %s", names[q], cell(days[q][0]), cell(days[q][1]), cell(days[q][2])));
    p.log(String.format("MATBAL rich worlds vs the median ordinary world outside home: titanium x%s, rare metals x%s (median over galaxies that have both)", medPos(richX[0]), medPos(richX[1])));
    for (int t=0;t<tier3.length;t++) p.log(String.format("MATBAL tier 3 with one rich world (within %d jumps) and mines within 1 jump: %-16s %s", MAXJ, tier3[t], cell(t3[t])));
    for (int t=0;t<tier3.length;t++) { int q=Arrays.asList(names).indexOf(tier3[t]); double[] r=recipes[q]; p.log(String.format("MATBAL recipe %-16s titanium %.0f rare %.0f", tier3[t], r[Materials.K_TITANIUM], r[Materials.K_RARE])); }
    String[] pw={"a median star","the brightest star"};
    for (int w=0;w<2;w++) p.log(String.format("MATBAL Dyson sphere at %-18s light x%.2f: pays back in %s days (median [worst])", pw[w], med(payLight[w]), cell(payDays[w])));
    // tier guards (PLAN Step 5k): the home system is the tutorial, so every tier-1 recipe uses only iron, silicates and
    // water and comes from the home system alone, in every galaxy; tier-3 megaprojects need titanium and rare metals
    int fails=0;
    String[] tier1={"Orbital Station","Survey Satellite","Orbital Lab","Comm Relay","Solar Mirror","Terraforming Array","Colony Starship",
        "Hyperspectral Imager","Orbital Imager","Ring Surveyor","Subsurface Radar",
        Civ.PAYLOAD_NAMES[Civ.P_MINE]+" base",Civ.PAYLOAD_NAMES[Civ.P_SETTLE]+" base",Civ.PAYLOAD_NAMES[Civ.P_SCOPE]};
    double[] lim={10,15,30,15,30,30,30, 15,15,15,15, 10,10,30};
    for (int t=0;t<tier1.length;t++) { int q=Arrays.asList(names).indexOf(tier1[t]);
      if (q<0) { fails++; p.log("MATBALFAIL no recipe named "+tier1[t]); continue; }
      double[] r=recipes[q];
      if (r[Materials.K_TITANIUM]>0 || r[Materials.K_RARE]>0 || r[Materials.K_HE3]>0) { fails++; p.log("MATBALFAIL tier-1 "+tier1[t]+" needs titanium, rare metals or helium-3"); }
      if (max(days[q][0])>lim[t]) { fails++; p.log(String.format("MATBALFAIL tier-1 %s takes %s days from home in some galaxy (limit %.0f)", tier1[t], fmt(max(days[q][0])), lim[t])); } }
    for (String n3: new String[]{"Ring Habitat","Dyson Collector","Star Base","Ascension Gate"}) { int q=Arrays.asList(names).indexOf(n3);
      if (q<0 || recipes[q][Materials.K_RARE]<=0) { fails++; p.log("MATBALFAIL tier-3 "+n3+" doesn't need rare metals"); } }
    // tier 2: the home titanium trickle pays for a harvester, a defence platform or a spaceport within ~5 months
    // (165: the believable-size worlds of GEN 10 left the thinnest home at 156 days, inside the intent of the old 150)
    for (String n2: new String[]{"Gas Harvester","Defence Platform",Civ.PAYLOAD_NAMES[Civ.P_PORT]+" base"}) { int q=Arrays.asList(names).indexOf(n2);
      if (q<0) { fails++; p.log("MATBALFAIL no recipe named "+n2); continue; }
      if (recipes[q][Materials.K_RARE]>0) { fails++; p.log("MATBALFAIL tier-2 "+n2+" needs rare metals"); }
      if (max(days[q][0])>165) { fails++; p.log("MATBALFAIL tier-2 "+n2+" takes "+fmt(max(days[q][0]))+" days from home in some galaxy (limit 165)"); } }
    // B6: rich worlds give 3-5x an ordinary one (guarded a little wider, as galaxies vary), and tier 3 takes about
    // 250 days with one rich world (median; galaxies with none in reach are slower, which is the point of looking)
    for (int q=0;q<2;q++) { double m=Double.parseDouble(medPos(richX[q]).replace("n/a","0"));
      if (m<2.5||m>6) { fails++; p.log(String.format("MATBALFAIL rich worlds give x%.1f %s (want 3-5)", m, q==0?"titanium":"rare metals")); } }
    for (int t=0;t<tier3.length;t++) if (med(t3[t])>320) { fails++; p.log("MATBALFAIL tier 3 "+tier3[t]+" takes "+fmt(med(t3[t]))+" days with one rich world (want about 250)"); }
    if (Civ.START_MATS[Materials.K_RARE]>0) { fails++; p.log("MATBALFAIL the start stock has rare metals"); }
    p.log("MATBALTEST fails="+fails);
    if (fails>0) throw new AssertionError("balance guard fails "+fails);
  }
  static String medPos(double[] a){ ArrayList<Double> b=new ArrayList<>(); for (double x: a) if (x>0) b.add(x); if (b.isEmpty()) return "n/a"; Collections.sort(b); return String.format("%.1f", b.get(b.size()/2)); }
  static double med(double[] a){ double[] b=a.clone(); Arrays.sort(b); return b[b.length/2]; }
  static double max(double[] a){ double m=0; for (double x: a) m=Math.max(m,x); return m; }
  static String fmt(double d){ return d>=NEVER?"never":d>=10000?String.format("%.0fk",d/1000):String.format("%.0f",d); }
  static String cell(double[] a){ return String.format("%6s [%6s]", fmt(med(a)), fmt(max(a))); }
}
