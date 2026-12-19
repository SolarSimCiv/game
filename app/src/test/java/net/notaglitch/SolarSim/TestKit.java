package net.notaglitch.SolarSim;
/** shared helpers for the test runners */
public class TestKit {
  /** every system gets a deep stockpile of key materials: for tests whose builds aren't about recipes */
  static void fillMats(Civ civ, Galaxy g) {
    for (int i=0; i<g.systems.size(); i++) { double[] m=new double[Materials.NKEY]; java.util.Arrays.fill(m, 1e6); civ.matStock.put(i, m); }
  }

  /** an orbital dockyard on a colony in a system (the first there), with freighters and tankers docked and no route:
   *  supply cargo rides real ships, so a test about supply needs some */
  static Logistics.Dock fleet(Civ civ, int sys, int freighters, int tankers) {
    Civ.Colony col = null;
    for (Civ.Colony c : civ.colonies) if (c.sys == sys) { col = c; break; }
    if (col == null) throw new IllegalStateException("no colony in system " + sys);
    Logistics.Dock d = Logistics.dockAt(civ, sys, col.body);
    if (d == null) { d = new Logistics.Dock(); d.sys = sys; d.body = col.body; d.orbit = true; d.level = Logistics.MAX_LEVEL; civ.docks.add(d); }
    for (int i = 0; i < freighters + tankers; i++) {
      Logistics.Vessel s = new Logistics.Vessel();
      s.kind = i < freighters ? Logistics.V_FREIGHTER : Logistics.V_TANKER;
      s.name = Logistics.newName(civ, s.kind);
      s.sys = sys; s.dock = d.body;
      civ.vessels.add(s);
    }
    return d;
  }
}
