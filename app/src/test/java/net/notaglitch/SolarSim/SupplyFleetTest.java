package net.notaglitch.SolarSim;
import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;
import android.graphics.Bitmap; import android.graphics.Canvas; import android.view.MotionEvent;
import org.junit.Test; import org.junit.runner.RunWith;
import org.robolectric.Robolectric; import org.robolectric.RobolectricTestRunner;
import org.robolectric.annotation.Config; import org.robolectric.annotation.GraphicsMode;
import java.io.FileOutputStream;
import java.util.ArrayList;

/** supply cargo rides real dockyard ships: a freighter or tanker leaving takes up to three loads for where it's going,
 *  an idle one is sent where supply needs it, and with no ship nothing moves. On the galaxy map each load is an orb on
 *  a stream in its material's colour; in a system the ship carrying it shows it in one of its three hold slots. Every
 *  key material has its own clear colour (no greys, none the trade gold) */
@RunWith(RobolectricTestRunner.class) @Config(sdk = 35, manifest = Config.NONE, qualifiers = "w411dp-h891dp-xxhdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
public class SupplyFleetTest {
  static final String D = "build/test-output/shots/";
  SimView v; Bitmap b; long t = 0;
  void frames(int n) { for (int i=0;i<n;i++) v.draw(new Canvas(b)); }
  void shot(String name) throws Exception { frames(1); new java.io.File(D).mkdirs(); try (FileOutputStream f = new FileOutputStream(D+name+".png")) { b.compress(Bitmap.CompressFormat.PNG, 100, f); } }
  void ev(int a, float x, float y) { t += 16; MotionEvent e = MotionEvent.obtain(0, t, a, x, y, 0); v.onTouchEvent(e); e.recycle(); }
  SimView.Btn find(int id) { for (int i=0;i<v.uiN;i++){ SimView.Btn x=v.ui.get(i); if (x.id==id) return x;} return null; }
  void tap(int id) { frames(1); SimView.Btn x = find(id); if (x==null) throw new RuntimeException("no button "+id); float cx=x.r.centerX(), cy=x.r.centerY(); ev(0,cx,cy); ev(1,cx,cy); frames(1); }

  static void port(Civ civ, Galaxy.StarSys s) {
    Civ.Colony c = new Civ.Colony(); c.sys = s.index; c.body = s.planets.isEmpty() ? s.name : s.planets.get(0).name; c.ptype = 0; c.port = true; c.sysName = s.name;
    civ.colonies.add(c);
  }
  static Logistics.Vessel ship(Civ civ, Logistics.Dock d, int kind, String name) {
    Logistics.Vessel s = new Logistics.Vessel(); s.name = name; s.kind = kind; s.sys = d.sys; s.dock = d.body; civ.vessels.add(s); return s;
  }
  static void line(Civ civ, int a, int b) { Civ.Freight f = new Civ.Freight(); f.a = a; f.b = b; f.jumps = 1; civ.freight.add(f); }

  int[] pixels() { int[] px = new int[b.getWidth() * b.getHeight()]; frames(1); b.getPixels(px, 0, b.getWidth(), 0, 0, b.getWidth(), b.getHeight()); return px; }

  @Test public void everyMaterialHasItsOwnColour() {
    int[] cols = Materials.KEY_MAP_COLORS;
    for (int i = 0; i < cols.length; i++) {
      int mx = Math.max((cols[i] >> 16) & 255, Math.max((cols[i] >> 8) & 255, cols[i] & 255));
      assertTrue(Materials.KEY_NAMES[i] + " is bright enough to see on space", mx >= 140);
      assertTrue(Materials.KEY_NAMES[i] + " is not the trade gold", dist(cols[i], CivView.TRADE_LANE) > 90);
      assertTrue(Materials.KEY_NAMES[i] + " is not the fuel orange", dist(cols[i], Materials.mapColor("Hydrogen", 0)) > 90);
      for (int j = 0; j < i; j++) assertTrue(Materials.KEY_NAMES[i] + " vs " + Materials.KEY_NAMES[j], dist(cols[i], cols[j]) > 90);
    }
  }
  static int dist(int a, int b) { return Math.abs(((a >> 16) & 255) - ((b >> 16) & 255)) + Math.abs(((a >> 8) & 255) - ((b >> 8) & 255)) + Math.abs((a & 255) - (b & 255)); }

  @Test public void loadsShowAsMaterialLines() throws Exception {
    TestDefaults.reset();
    CivView.flaresOn=false; CivView.tradersOn=false; CivView.starEventsOn=false;
    MainActivity a = Robolectric.buildActivity(MainActivity.class).setup().get();
    v = (SimView) ((android.view.ViewGroup)a.findViewById(android.R.id.content)).getChildAt(0);
    int w = 1080, h = 2340;
    v.measure(android.view.View.MeasureSpec.makeMeasureSpec(w, 1073741824), android.view.View.MeasureSpec.makeMeasureSpec(h, 1073741824));
    v.layout(0,0,w,h);
    b = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888);
    frames(3);
    tap(SimView.U_T_NEW); tap(SimView.U_T_SINGLE);
    v.cSeed=7919*4; v.cDirty=true; tap(519); frames(5); tap(CivView.C_TUT_SKIP); v.selected=null; frames(1);
    Civ civ = v.civ; Galaxy g = v.galaxy;
    Supply.eventsOn = false; Sites.on = false;
    TestKit.fillMats(civ, g);
    // a small network: home - A - B, and home - C, each with a spaceport and a freight line
    Galaxy.StarSys home = g.systems.get(civ.homeSys), sa = null, sb = null, sc = null;
    for (int n : g.neighbors[home.index]) { if (sa == null) sa = g.systems.get(n); else if (sc == null) sc = g.systems.get(n); }
    for (int n : g.neighbors[sa.index]) if (n != home.index && (sc == null || n != sc.index)) { sb = g.systems.get(n); break; }
    port(civ, sa); port(civ, sb); port(civ, sc);
    line(civ, home.index, sa.index); line(civ, sa.index, sb.index); line(civ, home.index, sc.index);
    line(civ, home.index, sa.index); line(civ, sa.index, sb.index); line(civ, home.index, sc.index); line(civ, home.index, sc.index); // more loads a day
    for (Integer s : new ArrayList<>(civ.matStock.keySet())) if (s != home.index) civ.matStock.put(s, new double[Materials.NKEY]); // all of it comes from home
    System.out.println("PLAY: home " + home.index + " A " + sa.index + " B " + sb.index + " C " + sc.index);
    // orders at the far ends: iron and silicates by freighter, water by tanker
    Supply.request(civ, sb.index, Materials.K_IRON, Supply.P_MANUAL, -1, 400, false);
    Supply.request(civ, sb.index, Materials.K_WATER, Supply.P_MANUAL, -1, 200, false);
    Supply.request(civ, sc.index, Materials.K_SILICATES, Supply.P_MANUAL, -1, 300, false);
    Supply.request(civ, sc.index, Materials.K_TITANIUM, Supply.P_MANUAL, -1, 100, false);
    Supply.request(civ, sc.index, Materials.K_RARE, Supply.P_MANUAL, -1, 40, false);
    Supply.request(civ, sc.index, Materials.K_HE3, Supply.P_MANUAL, -1, 40, false);
    civ.res[Civ.FUEL] = 1e5; civ.res[Civ.CR] = 1e5;
    // no ship, no delivery: the orders wait for one
    civ.day += 1; Logistics.day(civ, g, 1);
    assertEquals("nothing flies without a ship", 0, civ.loads.size());
    Supply.Req iron = Supply.find(civ, sb.index, Materials.K_IRON, Supply.P_MANUAL, -1);
    System.out.println("PLAY: no ships: " + iron.status);
    assertTrue(iron.status, iron.status.startsWith("Waiting for a freighter"));
    // a dockyard at home: one freighter running to C, one freighter and one tanker with no route
    Civ.Colony hc = null; for (Civ.Colony c : civ.colonies) if (c.sys == home.index) { hc = c; break; }
    Logistics.Dock dk = new Logistics.Dock(); dk.sys = home.index; dk.body = hc.body; dk.orbit = true; dk.level = 5; civ.docks.add(dk);
    Logistics.Vessel run = ship(civ, dk, Logistics.V_FREIGHTER, "Freighter 1"), idle = ship(civ, dk, Logistics.V_FREIGHTER, "Freighter 2"), tank = ship(civ, dk, Logistics.V_TANKER, "Tanker 3");
    run.to = sc.index;
    civ.day += 1; Logistics.day(civ, g, 1);
    for (Supply.Load l : civ.loads) {
      Logistics.Vessel s = Supply.shipOf(civ, l);
      System.out.println("PLAY: load " + Materials.KEY_NAMES[l.key] + " " + Civ.fmt(l.amount) + " " + l.from + "->" + l.to + " on " + l.ship + " eta " + l.eta + "/" + l.total);
      assertTrue("every load rides a ship", s != null && s.state == Logistics.OUT && s.to == l.to && s.sys == l.from);
      assertEquals("a tanker carries water and helium-3, a freighter the rest", Supply.carrier(l.key), s.kind);
    }
    for (Logistics.Vessel s : civ.vessels) assertTrue(s.name + " holds three", Supply.aboard(civ, s).size() <= Supply.SLOTS);
    assertEquals("the freighter on its route took a full hold for C", 3, Supply.aboard(civ, run).size());
    assertTrue("the idle freighter was sent to B with iron", idle.supplyRun && idle.to == sb.index && idle.state == Logistics.OUT && !Supply.aboard(civ, idle).isEmpty());
    assertTrue("the idle tanker was sent to B with water", tank.supplyRun && tank.to == sb.index && Supply.aboard(civ, tank).get(0).key == Materials.K_WATER);
    Supply.Req he3 = Supply.find(civ, sc.index, Materials.K_HE3, Supply.P_MANUAL, -1);
    System.out.println("PLAY: helium-3 for C: " + he3.status);
    assertTrue(he3.status, he3.status.startsWith("Waiting for a tanker"));
    // a load's route runs from its source to its destination along the ship's hyperlanes
    boolean multi = false;
    for (Supply.Load l : civ.loads) {
      int[] r = v.civView.loadRoute(l);
      assertEquals(l.from, r[0]); assertEquals(l.to, r[r.length - 1]);
      if (r.length > 2) multi = true;
    }
    System.out.println("PLAY: a load crossing several systems " + multi);
    // halfway out
    for (int d = 0; d < 400 && run.eta > run.total / 2; d++) { civ.day += 1; Logistics.day(civ, g, 1); }
    v.openGalaxy(); v.gSel = null; v.gzoom = 3.2;
    v.gcx = v.rX((home.x + sa.x + sb.x + sc.x) / 4, (home.y + sa.y + sb.y + sc.y) / 4); v.gcy = v.rY((home.x + sa.x + sb.x + sc.x) / 4, (home.y + sa.y + sb.y + sc.y) / 4);
    frames(3);
    shot("supply_fleet_galaxy");
    int[] with = pixels();
    ArrayList<Supply.Load> keep = new ArrayList<>(civ.loads); civ.loads.clear();
    int[] without = pixels();
    shot("supply_fleet_galaxy_empty");
    civ.loads.addAll(keep);
    int changed = 0;
    for (int i = 0; i < with.length; i++) if (dist(with[i], without[i]) > 90) changed++;
    System.out.println("PLAY: pixels the loads changed " + changed);
    assertTrue("the loads show on the map: " + changed, changed > 300);
    v.gzoom = 7; v.gcx = v.rX((home.x + sa.x) / 2, (home.y + sa.y) / 2); v.gcy = v.rY((home.x + sa.x) / 2, (home.y + sa.y) / 2);
    frames(2); shot("supply_fleet_galaxy_close");
    v.galaxyOpen = false; frames(1);
    // in the home system: a supply freighter just leaving, its three slots in its loads' colours
    Logistics.Vessel out = ship(civ, dk, Logistics.V_FREIGHTER, "Freighter 4"); out.to = sc.index;
    civ.day += 1; Logistics.day(civ, g, 1);
    System.out.println("PLAY: just left: " + out.state + " carrying " + Supply.aboard(civ, out).size());
    Body star = v.anchorBody(); v.selected = null; v.follow = false; v.camX = star.x; v.camY = star.y;
    v.zoom = 0.45 * 1080 / v.civView.vesselEdge(star); frames(5); shot("supply_lines_system");
    double[] at = v.civView.vesselAt.get(out.name);
    assertTrue("the freighter is drawn leaving", at != null);
    v.camX = star.x + at[0]; v.camY = star.y + at[1]; v.zoom *= 6; frames(1);
    at = v.civView.vesselAt.get(out.name); v.camX = star.x + at[0]; v.camY = star.y + at[1]; frames(2); shot("supply_ships_system_close");
    // the runs land: iron reaches B, and a ship sent by supply goes back to waiting for orders when it's home
    double ironB = civ.matStock.get(sb.index)[Materials.K_IRON];
    boolean backIdle = false;
    for (int d = 0; d < 400 && !(idle.trips > 0 && civ.matStock.get(sb.index)[Materials.K_IRON] > ironB); d++) {
      civ.day += 1; Logistics.day(civ, g, 1);
      if (idle.state == Logistics.DOCKED && idle.trips > 0 && idle.to < 0) backIdle = true;
    }
    System.out.println("PLAY: B iron " + ironB + " -> " + civ.matStock.get(sb.index)[Materials.K_IRON] + " idle trips " + idle.trips + " to " + idle.to);
    assertTrue("iron delivered at B", civ.matStock.get(sb.index)[Materials.K_IRON] > ironB);
    assertTrue("the supply freighter came home", idle.trips > 0);
    // a ship lost on the way takes its loads with it, and their orders ask again
    Logistics.Vessel lostShip = null;
    for (int d = 0; d < 60 && lostShip == null; d++) {
      for (Logistics.Vessel s : civ.vessels) if (s.state == Logistics.OUT && !Supply.aboard(civ, s).isEmpty()) { lostShip = s; break; }
      if (lostShip == null) { civ.day += 1; Logistics.day(civ, g, 1); }
    }
    assertTrue("a loaded ship out", lostShip != null);
    double lost0 = civ.supplyLost, aboard = 0;
    for (Supply.Load l : Supply.aboard(civ, lostShip)) aboard += l.amount;
    civ.vessels.remove(lostShip);
    Supply.day(civ, g, 1);
    assertTrue("its loads are gone", civ.supplyLost >= lost0 + aboard - 1e-6);
    for (Supply.Load l : civ.loads) assertTrue(l.ship == null || !l.ship.equals(lostShip.name));
    Supply.eventsOn = true; Sites.on = true;
  }
}
