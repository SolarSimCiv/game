package net.notaglitch.SolarSim;
/** shared helpers for the test runners */
public class TestKit {
  /** every system gets a deep stockpile of key materials: for tests whose builds aren't about recipes */
  static void fillMats(Civ civ, Galaxy g) {
    for (int i=0; i<g.systems.size(); i++) { double[] m=new double[Materials.NKEY]; java.util.Arrays.fill(m, 1e6); civ.matStock.put(i, m); }
  }
}
