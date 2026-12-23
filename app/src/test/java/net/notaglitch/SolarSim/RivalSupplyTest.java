package net.notaglitch.SolarSim;
import android.graphics.Bitmap; import android.graphics.Canvas; import android.view.MotionEvent;
import org.junit.Test; import org.junit.runner.RunWith;
import org.robolectric.Robolectric; import org.robolectric.RobolectricTestRunner;
import org.robolectric.annotation.Config; import org.robolectric.annotation.GraphicsMode;
import java.io.FileOutputStream;
import java.util.*;
import static org.junit.Assert.*;

/** C7: rival worlds live on supply runs, settlers fly, a fortress is built from construction runs; pirates, your war
 *  fleet and your closed gates stop them; it's all saved and keyed for co-op */
@RunWith(RobolectricTestRunner.class) @Config(sdk = 35, manifest = Config.NONE, qualifiers = "w411dp-h891dp-xxhdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
public class RivalSupplyTest {
  static final String D = "build/test-output/shots/";
  SimView v; Bitmap b; long t = 0;
  void frames(int n) { for (int i=0;i<n;i++) { org.robolectric.shadows.ShadowSystemClock.advanceBy(java.time.Duration.ofMillis(16)); v.draw(new Canvas(b)); } }
  void shot(String name) throws Exception { frames(1); new java.io.File(D).mkdirs(); try (FileOutputStream f = new FileOutputStream(D+name+".png")) { b.compress(Bitmap.CompressFormat.PNG, 100, f); } }
  void ev(int a, float x, float y) { t += 16; MotionEvent e = MotionEvent.obtain(0, t, a, x, y, 0); v.onTouchEvent(e); e.recycle(); }
  SimView.Btn find(int id) { for (int i=0;i<v.uiN;i++){ SimView.Btn x=v.ui.get(i); if (x.id==id) return x;} return null; }
  void tap(int id) { frames(1); SimView.Btn x = find(id); if (x==null) throw new RuntimeException("no button "+id); float cx=x.r.centerX(), cy=x.r.centerY(); ev(0,cx,cy); ev(1,cx,cy); frames(1); }
  void log(String s){ System.out.println("PLAY: "+s); }

  Civ civ; Galaxy g; CivView c;

  void start() {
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
    v.cSeed=7919*4; v.cSpecies=1; v.cDirty=true; tap(519); frames(5); tap(CivView.C_TUT_SKIP); v.selected=null; frames(10);
    c=v.civView; civ=v.civ; g=v.galaxy;
    if (!civ.rivalsPlaced) Rivals.place(civ, g, c.zoner);
  }

  void days(int n) { for (int d=0; d<n; d++) { civ.day+=1; Rivals.tick(civ, g, 1, c.zoner); } }

  /** a rival world outside its capital system, if any */
  Civ.RCol away(Civ.Rival r) {
    int cap=RivalSupply.capital(civ, r);
    for (Civ.RCol rc : civ.rcols) if (rc.rival==r.id && rc.sys!=cap) return rc;
    return null;
  }

  @Test public void rivalsLiveOnSupplyRuns() throws Exception {
    start();
    Pirates.on=false; // pirates have their own check below
    int settlers=0, supply=0, build=0; HashSet<Integer> seen=new HashSet<>();
    for (int d=0; d<1500; d++) {
      days(1);
      for (RivalSupply.Ship s : civ.rships) if (seen.add(s.id)) { if (s.kind==RivalSupply.SETTLE) settlers++; else if (s.kind==RivalSupply.SUPPLY) supply++; else build++; }
    }
    int awayN=0, stalled=0;
    for (Civ.Rival r : civ.rivals) { int cap=RivalSupply.capital(civ, r); for (Civ.RCol rc : civ.rcols) if (rc.rival==r.id && rc.sys!=cap) { awayN++; if (rc.unsup>RivalSupply.STALL) stalled++; } }
    log("SHIPS settlers="+settlers+" supply="+supply+" build="+build+" away="+awayN+" stalled="+stalled+" inFlight="+civ.rships.size());
    for (Civ.Rival r : civ.rivals) log("RIVAL "+r.full()+" worlds="+civ.rivalWorlds(r.id)+" tech="+String.format("%.2f", r.tech)+" mega="+String.format("%.2f", r.mega)+" done="+r.megaDone+" | "+RivalSupply.status(civ, r));
    assertTrue("settler ships flew", settlers>0);
    assertTrue("supply runs flew", supply>0);
    assertTrue("rivals spread beyond their capital", awayN>0);
    assertTrue("with nothing in the way, few worlds go without: "+stalled+"/"+awayN, stalled<=Math.max(1, awayN/5));
    // every ship is somewhere real, bound somewhere real
    for (RivalSupply.Ship s : civ.rships) { assertTrue(s.sys>=0 && s.sys<g.systems.size()); assertTrue(s.to>=0 && s.to<g.systems.size()); }
    // galaxy map: meet everyone and look
    for (Civ.Rival r : civ.rivals) r.met=true;
    for (Civ.RCol rc : civ.rcols) civ.seen.add(rc.sys); // chart their worlds, so their regions show round their ships
    for (RivalSupply.Ship s : civ.rships) { civ.seen.add(s.sys); if (s.next>=0) civ.seen.add(s.next); }
    Civ.Rival r0=civ.rivals.get(0);
    Galaxy.StarSys hs=g.systems.get(r0.homeSys);
    v.openGalaxy(); v.gSel=null; v.gzoom=2.5; v.gcx=v.rX(hs.x,hs.y); v.gcy=v.rY(hs.x,hs.y); frames(3); shot("c7_rival_ships");
  }

  @Test public void goingWithoutStallsThenRationsThenBreaksAway() throws Exception {
    start();
    days(600);
    Civ.Rival r=null; Civ.RCol w=null;
    for (Civ.Rival x : civ.rivals) { Civ.RCol a=away(x); if (a!=null) { r=x; w=a; break; } }
    assertNotNull("some rival holds a world outside its capital", w);
    w.unsup=RivalSupply.STALL+1;
    assertEquals("no growth without supply", 0, RivalSupply.growMul(w), 0);
    w.unsup=RivalSupply.STALL-1;
    assertEquals(1, RivalSupply.growMul(w), 0);
    civ.rships.removeIf(s -> true);
    w.runIn=1e9; // no run will come
    w.unsup=RivalSupply.RATION+1; double pop0=w.pop;
    RivalSupply.day(civ, g, r, 10, new Random(1), c.zoner);
    log("RATION pop "+pop0+" -> "+w.pop);
    assertTrue("rationing costs people", w.pop<pop0 || pop0<=1);
    w.unsup=RivalSupply.BREAK+1;
    int n0=civ.rivalWorlds(r.id);
    RivalSupply.day(civ, g, r, 1, new Random(1), c.zoner);
    assertEquals("a year without supply: it breaks away", n0-1, civ.rivalWorlds(r.id));
    // and a run that gets there resets the clock
    Civ.RCol w2=away(r);
    if (w2!=null) {
      w2.unsup=50;
      RivalSupply.Ship s=new RivalSupply.Ship(); s.rival=r.id; s.kind=RivalSupply.SUPPLY; s.sys=w2.sys; s.to=w2.sys; s.body=w2.body;
      RivalSupply.arrive(civ, g, r, s, c.zoner);
      assertEquals(0, w2.unsup, 0);
    }
  }

  @Test public void piratesAndYourWarFleetStopThem() throws Exception {
    start();
    Civ.Rival r=civ.rivals.get(0);
    // pirates lurking in a system take some of the ships coming in, and keep the loot
    Pirates.Raider pr=new Pirates.Raider(); pr.id=99; pr.sys=r.homeSys; pr.state=Pirates.LURK; civ.raiders.add(pr);
    int lost=0; Random rnd=new Random(5);
    for (int i=0;i<400;i++) { RivalSupply.Ship s=new RivalSupply.Ship(); s.rival=r.id; s.sys=r.homeSys; if (RivalSupply.meet(civ, g, r, s, rnd)) lost++; }
    log("PIRATES took "+lost+"/400 loot="+pr.loot);
    assertTrue("pirates take some", lost>40 && lost<300);
    assertTrue("and keep the loot", pr.loot>0);
    civ.raiders.remove(pr);
    // at peace your worlds let them pass; at war your fleet stops most coming through your systems
    int peace=0, war=0;
    for (int i=0;i<200;i++) { RivalSupply.Ship s=new RivalSupply.Ship(); s.rival=r.id; s.sys=civ.homeSys; if (RivalSupply.meet(civ, g, r, s, rnd)) peace++; }
    r.war=true; civ.fleet=40;
    for (int i=0;i<200;i++) { RivalSupply.Ship s=new RivalSupply.Ship(); s.rival=r.id; s.sys=civ.homeSys; if (RivalSupply.meet(civ, g, r, s, rnd)) war++; }
    log("YOURS peace="+peace+" war="+war+" strength="+War.yourStrength(civ));
    assertEquals(0, peace);
    assertTrue("at war you stop them", war>100);
    r.war=false;
  }

  @Test public void aClosedWayStopsThem() throws Exception {
    start();
    Civ.Rival r=civ.rivals.get(0);
    // a ship bound for a system it can't reach (here: with every neighbour of it unreachable) turns back
    int[] d=RivalSupply.toward(civ, g, r, r.homeSys);
    int far=-1; for (int s=0;s<d.length;s++) if (d[s]>=2) { far=s; break; }
    assertTrue(far>=0);
    assertTrue("a normal run finds its way", RivalSupply.nextHop(g, d, far)>=0);
    int[] none=new int[d.length]; Arrays.fill(none, -1); none[r.homeSys]=0;
    assertEquals("no way through: no next hop", -1, RivalSupply.nextHop(g, none, far));
  }

  @Test public void theFortressIsBuiltFromRuns() throws Exception {
    start();
    Civ.Rival r=civ.rivals.get(0);
    int reach0=Rivals.reach(civ, r);
    Civ.RCol home=civ.rivalAt(r.homeSys, r.homeBody);
    double def0=War.theirWorldDef(r, home);
    r.mega=1-RivalSupply.MEGA_RUN/2;
    RivalSupply.Ship s=new RivalSupply.Ship(); s.rival=r.id; s.kind=RivalSupply.BUILD; s.sys=r.homeSys; s.to=r.homeSys;
    RivalSupply.arrive(civ, g, r, s, c.zoner);
    assertTrue(r.megaDone);
    assertEquals(reach0+1, Rivals.reach(civ, r));
    assertEquals(def0*1.5, War.theirWorldDef(r, home), 1e-9);
    // a rival in its third age with enough worlds builds one over time
    Civ.Rival r1=civ.rivals.get(civ.rivals.size()>1?1:0);
    r1.megaDone=false; r1.mega=0; r1.tech=Math.max(r1.tech, 3.2);
    days(400);
    log("FORTRESS "+r1.full()+" worlds="+civ.rivalWorlds(r1.id)+" mega="+r1.mega+" done="+r1.megaDone+" | "+RivalSupply.status(civ, r1));
    assertTrue("it makes progress when it has the worlds", civ.rivalWorlds(r1.id)<RivalSupply.MEGA_WORLDS || r1.mega>0 || r1.megaDone);
  }

  @Test public void savedAndKeyedForCoop() throws Exception {
    start();
    days(900);
    assertTrue("ships in flight to save", civ.rships.size()>0);
    Civ.Rival r=civ.rivals.get(0); r.mega=0.4;
    String sv=civ.save();
    Civ back=Civ.load(sv);
    assertEquals(civ.rships.size(), back.rships.size());
    assertEquals(civ.rshipSeq, back.rshipSeq);
    assertEquals(0.4, back.rival(r.id).mega, 1e-9);
    for (int i=0;i<civ.rcols.size();i++) assertEquals(civ.rcols.get(i).unsup, back.rcols.get(i).unsup, 1e-9);
    assertEquals("the save reads back the same", sv, back.save());
    HashSet<String> keys=new HashSet<>(); int n=0;
    for (String line : sv.split("\n")) if (line.startsWith("rship\t")) { n++; keys.add(Coop.keyOf(line)); }
    assertEquals("one co-op key per ship", n, keys.size());
    log("SAVE ships="+n+" tag="+Civ.SAVE_TAG+" proto="+Net.PROTO);
  }
}
