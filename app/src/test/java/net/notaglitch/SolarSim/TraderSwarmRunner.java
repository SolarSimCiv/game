package net.notaglitch.SolarSim;
import java.util.*;
/**
 * Merchants over a long stretch on the galaxy map at top speed: how often they land, and whether trader ships pile up
 * in the system view afterwards (a reported swarm). Logs TRADE lines.
 */
public class TraderSwarmRunner {
  static void run(TraderSwarmTest p) throws Exception {
    SimView v=p.v; CivView.tradersOn=true; CivView.flaresOn=false; CivView.starEventsOn=false; CivView.rivalsOn=false;
    v.cSeed=7919*4; v.cDirty=true; p.tap(519); p.frames(5); try { p.tap(CivView.C_TUT_SKIP); } catch (RuntimeException e) {}
    v.selected=null;
    CivView c=v.civView; Civ civ=v.civ;
    for (int i=0;i<Civ.NRES;i++) civ.res[i]=Math.max(civ.res[i], 5000);
    p.log("TRADE tutStep="+civ.tutStep+" landing="+(c.landingColony(civ.homeSys)!=null?c.landingColony(civ.homeSys).body:"none")+" galaxy systems="+v.galaxy.systems.size()+" traders="+civ.traders.size()+" home="+v.galaxy.systems.get(civ.homeSys).name);
    v.openGalaxy(); v.speedIdx=Civ.class!=null?SimView.CIV_SPEEDS.length-1:0; v.paused=false; p.frames(2);
    double d0=civ.day; int landings=0; HashSet<String> seenEv=new HashSet<>(); int evN=civ.events.size();
    int target=Integer.getInteger("tradeDays", 330);
    int maxFlights=0; boolean force=!Boolean.getBoolean("tradeNatural"); double lastForce=-1e9;
    long t0=System.currentTimeMillis();
    for (int f=0; civ.day-d0<target && f<400000; f++) {
      p.frames(1);
      if (force && civ.day-lastForce>105) { boolean dk=false; for (Civ.Trader t: civ.traders) if (t.offer==1||t.offer==2) dk=true;
        if (!dk) for (Civ.Trader t: civ.traders) if (t.sys<0||t.offer==0) { t.sys=-1; t.from=civ.homeSys; t.to=civ.homeSys; t.eta=0.01; t.total=1; lastForce=civ.day; break; } }
      maxFlights=Math.max(maxFlights, c.flights.size());
      if (civ.events.size()>evN) { for (int i=evN;i<civ.events.size();i++){ String e=civ.events.get(i); if (e.contains("Merchant vessel")||e.contains("finished its business")) { p.log(String.format("TRADE day %.0f: %s · flights=%d", civ.day, e, c.flights.size())); if (e.contains("Merchant vessel")) landings++; } } evN=civ.events.size(); }
      if (f%2000==0) { int docked=0; for (Civ.Trader t: civ.traders) if (t.offer==1||t.offer==2) docked++; p.log(String.format("TRADE day %.0f (frame %d): traders %d, docked %d, flights %d %s", civ.day, f, civ.traders.size(), docked, c.flights.size(), phases(c))); }
    }
    p.log(String.format("TRADE galaxy map: %.0f days in %.0f s, %d landings (one every %.0f days), flights now %d (max %d) %s", civ.day-d0, (System.currentTimeMillis()-t0)/1000.0, landings, landings>0?(civ.day-d0)/landings:0, c.flights.size(), maxFlights, phases(c)));
    p.shot("trade_galaxy");
    // back to the system: what the player sees
    v.galaxyOpen=false; p.frames(3);
    p.log("TRADE back in the system: flights "+c.flights.size()+" "+phases(c));
    p.shot("trade_back_0");
    for (int f=0; f<600; f++) { p.frames(1); if (f%150==0) p.log("TRADE +"+f+" frames: flights "+c.flights.size()+" "+phases(c)); }
    p.shot("trade_back_600");
    int left=c.flights.size(); int docked=0; for (Civ.Trader t: civ.traders) if (t.offer==1||t.offer==2) docked++;
    p.log("TRADETEST flights after "+left+", docked merchants "+docked);
    if (left>Math.max(1, docked)) throw new AssertionError("trader ships piled up: "+left+" flights for "+docked+" docked merchants");
  }
  static String phases(CivView c){ int[] n=new int[3]; HashMap<Civ.Trader,Integer> per=new HashMap<>(); for (CivView.Flight f: c.flights){ if (f.phase>=0&&f.phase<3) n[f.phase]++; per.merge(f.t,1,Integer::sum);} int dup=0; for (int x: per.values()) if (x>1) dup+=x-1; return "[arriving "+n[0]+", landed "+n[1]+", leaving "+n[2]+", duplicates "+dup+"]"; }
}
