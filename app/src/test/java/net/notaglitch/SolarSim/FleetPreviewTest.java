package net.notaglitch.SolarSim;
import android.graphics.Bitmap; import android.graphics.Canvas; import android.view.MotionEvent;
import org.junit.Test; import org.junit.runner.RunWith;
import org.robolectric.Robolectric; import org.robolectric.RobolectricTestRunner;
import org.robolectric.annotation.Config; import org.robolectric.annotation.GraphicsMode;
import java.io.FileOutputStream;
/** a look at your warfleet drawn on the real maps, before it has a place in the rules */
@RunWith(RobolectricTestRunner.class) @Config(sdk = 35, manifest = Config.NONE, qualifiers = "w411dp-h891dp-xxhdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
public class FleetPreviewTest {
  static final String D = "build/test-output/shots/";
  SimView v; Bitmap b; long t = 0;
  void frames(int n) { for (int i=0;i<n;i++) { org.robolectric.shadows.ShadowSystemClock.advanceBy(java.time.Duration.ofMillis(16)); v.draw(new Canvas(b)); } }
  void save(String name) throws Exception { new java.io.File(D).mkdirs(); try (FileOutputStream f = new FileOutputStream(D+name+".png")) { b.compress(Bitmap.CompressFormat.PNG, 100, f); } }
  void ev(int a, float x, float y) { t += 16; MotionEvent e = MotionEvent.obtain(0, t, a, x, y, 0); v.onTouchEvent(e); e.recycle(); }
  void tap(int id) { frames(1); SimView.Btn x=null; for (int i=0;i<v.uiN;i++) if (v.ui.get(i).id==id) x=v.ui.get(i); float cx=x.r.centerX(), cy=x.r.centerY(); ev(0,cx,cy); ev(1,cx,cy); frames(1); }
  @Test public void preview() throws Exception {
    TestDefaults.reset();
    CivView.flaresOn=false; CivView.tradersOn=false;
    MainActivity a = Robolectric.buildActivity(MainActivity.class).setup().get();
    v = (SimView) ((android.view.ViewGroup)a.findViewById(android.R.id.content)).getChildAt(0);
    int w = 1080, h = 2340;
    v.measure(android.view.View.MeasureSpec.makeMeasureSpec(w, 1073741824), android.view.View.MeasureSpec.makeMeasureSpec(h, 1073741824));
    v.layout(0,0,w,h);
    b = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888);
    frames(3); tap(SimView.U_T_NEW); tap(SimView.U_T_SINGLE); v.cSeed=7919*2; v.cDirty=true; tap(519); frames(5); try { tap(CivView.C_TUT_SKIP); } catch (RuntimeException e) {}
    CivView c = v.civView; float dp = v.dp; int tint = CivView.FLEET_TINT;
    v.toastText.clear(); c.newsQ.clear(); v.civ.tutStep = -1; v.civ.famineLesson = 2; v.civ.res[Civ.FOOD] += 1e5; frames(2);
    v.selected=null; v.follow=false;
    // 0: the parts sheet, as the design screen would show them: each hull's build, each drive, each weapon
    Body home = c.find(v.civ.homeBody);
    v.zoom=90*dp/home.r; v.camX=home.x+home.r*40; v.camY=home.y; frames(2);
    Canvas k = new Canvas(b);
    android.graphics.Paint pp=v.paint; pp.setStyle(android.graphics.Paint.Style.FILL); pp.setColor(0xF0070A12); k.drawRect(0, h*0.12f, w, h*0.74f, pp);
    int[][] sheet = {
      {Hull.IRON, Drive.CHEM, Weapon.NONE}, {Hull.IRON, Drive.KICK, Weapon.PD},
      {Hull.TITANIUM, Drive.ION, Weapon.RAIL}, {Hull.TITANIUM, Drive.FUSION, Weapon.MISSILE},
      {Hull.COMPOSITE, Drive.NTR, Weapon.PD}, {Hull.COMPOSITE, Drive.ION, Weapon.MISSILE},
      {Hull.RARE, Drive.AM, Weapon.RAIL}, {Hull.RARE, Drive.FUSION, Weapon.PD}};
    v.text.setTextAlign(android.graphics.Paint.Align.CENTER);
    for (int i=0;i<sheet.length;i++) {
      int col=i%2, row=i/2; float cx=w*(0.29f+col*0.46f), cy=h*(0.17f+row*0.145f);
      Design d=new Design("x", Design.WARSHIP, sheet[i][0], sheet[i][2], sheet[i][1]);
      c.drawWarship(k, cx+10*dp, cy, 0, 2.5f, tint, -0.5f, d, false, 2.3f+i);
      v.text.setTextSize(10*dp); v.text.setColor(0xFFE8F0FA); v.text.setFakeBoldText(true);
      k.drawText(Hull.SHORT[d.hull]+" hull", cx, cy+11*dp*2.5f+10*dp, v.text); v.text.setFakeBoldText(false);
      v.text.setColor(0xFF9AB0C8); k.drawText(Drive.SHORT[d.drive]+" · "+Weapon.SHORT[d.weapon], cx, cy+11*dp*2.5f+23*dp, v.text);
    }
    save("fleet_0_parts");
    // 0b: working ships and enemies: freighters, tankers, miners, an escort; a pirate raider and three rival builds
    frames(1); k = new Canvas(b); pp.setStyle(android.graphics.Paint.Style.FILL); pp.setColor(0xF0070A12); k.drawRect(0, h*0.12f, w, h*0.74f, pp);
    Object[][] work = {
      {Logistics.V_FREIGHTER, Hull.IRON, Drive.CHEM, Weapon.NONE, 0xFFFFC857, 1f, "Freighter · full"},
      {Logistics.V_FREIGHTER, Hull.TITANIUM, Drive.ION, Weapon.PD, 0xFFFFC857, 0f, "Freighter · empty, point def."},
      {Logistics.V_TANKER, Hull.COMPOSITE, Drive.NTR, Weapon.NONE, 0xFF6EC8FF, 1f, "Tanker · full"},
      {Logistics.V_MINER, Hull.IRON, Drive.KICK, Weapon.NONE, 0xFFC89A6E, 1f, "Miner · ore aboard"},
      {Logistics.V_MINER, Hull.RARE, Drive.FUSION, Weapon.RAIL, 0xFFC89A6E, 0f, "Miner · empty, railgun"},
      {Logistics.V_ESCORT, Hull.TITANIUM, Drive.CHEM, Weapon.RAIL, 0, 0f, "Escort · railgun"}};
    v.text.setTextAlign(android.graphics.Paint.Align.CENTER);
    for (int i=0;i<work.length;i++) {
      int col=i%2, row=i/2; float cx=w*(0.27f+col*0.47f), cy=h*(0.165f+row*0.115f);
      Object[] o=work[i];
      c.drawShip(k, cx+10*dp, cy, 0, 2.4f, tint, -0.5f, (Integer)o[0], (Integer)o[1], (Integer)o[2], (Integer)o[3], false, 2.3f+i, (Integer)o[4], (Float)o[5]);
      v.text.setTextSize(10*dp); v.text.setColor(0xFFE8F0FA); k.drawText((String)o[6], cx, cy+11*dp*2.4f+8*dp, v.text);
    }
    int[] rivalCols = {0xFFE0605A, 0xFF9AE070, 0xFFC890FF, 0xFF60C0B0};
    for (int i=0;i<4;i++) {
      float cx=w*(0.25f+(i%2)*0.5f), cy=h*(0.5f+(i/2)*0.11f);
      if (i==0) c.drawRaiderShip(k, cx, cy, 0, CivView.RED, 1f, 2.4f); else {
        int col=Civ.RIVAL_COLORS[i-1]; c.drawRivalHull(k, cx, cy, 0, col, 1f, 2.4f); }
      v.text.setTextSize(9*dp); v.text.setColor(0xFFB8C8D8); k.drawText(i==0 ? "Pirate raider" : "Rival build "+i, cx, cy+28*dp*2.4f/2+14*dp, v.text);
    }
    save("fleet_0b_working");
    Design[] fleet = {
      new Design("Flag", Design.WARSHIP, Hull.TITANIUM, Weapon.RAIL, Drive.FUSION),
      new Design("A", Design.WARSHIP, Hull.IRON, Weapon.RAIL, Drive.CHEM),
      new Design("B", Design.WARSHIP, Hull.COMPOSITE, Weapon.MISSILE, Drive.ION),
      new Design("C", Design.WARSHIP, Hull.IRON, Weapon.PD, Drive.KICK),
      new Design("D", Design.WARSHIP, Hull.RARE, Weapon.MISSILE, Drive.NTR)};
    // 1: the squadron up close, past the home world: smaller than the world, every part readable
    v.zoom=90*dp/home.r; v.camX=home.x+home.r*0.4; v.camY=home.y-home.r*0.6; frames(2); float sc=c.fleetScale(home); System.out.println("PLAY: closeup scale "+sc+" planet r px "+v.screenRadius(home));
    k = new Canvas(b);
    c.drawSquadron(k, v.wx(home.x)+(float)(home.r*v.zoom)*2.0f, v.wy(home.y)-(float)(home.r*v.zoom)*1.25f, (float) Math.toRadians(-28), sc, tint, fleet, Float.NaN, 3.1f, true);
    c.drawFleetBanner(k, w*0.10f, h*0.27f, "Home Fleet · 5 warships", "Guarding " + v.civ.homeBody + " · strength 6.0", tint);
    save("fleet_1_closeup");
    // 1b: middle zoom, the home world and its moon: the fleet small beside them
    v.zoom=14*dp/home.r; v.camX=home.x; v.camY=home.y; frames(2); float sm=c.fleetScale(home); System.out.println("PLAY: mid scale "+sm+" planet r px "+v.screenRadius(home));
    k = new Canvas(b);
    c.drawSquadron(k, v.wx(home.x)+60*dp, v.wy(home.y)-40*dp, (float) Math.toRadians(-28), sm, tint, fleet, Float.NaN, 3.1f, true);
    c.drawFleetBanner(k, v.wx(home.x)+20*dp, v.wy(home.y)-110*dp, "Home Fleet · 5", "Guarding " + v.civ.homeBody, tint);
    save("fleet_1b_mid");
    // 2: on patrol out on a trade lane, a pirate raider meets it: each ship fires what it carries
    Body sun = v.anchorBody(); double far = 0; for (Body x: v.bodies) if (x.alive && !x.star && !x.debris && x.craft==0 && !x.moon) far=Math.max(far, Math.hypot(x.x-sun.x,x.y-sun.y));
    v.camX=sun.x; v.camY=sun.y; v.zoom=v.getWidth()/(1.4*far); frames(2); float sp=c.fleetScale(home); System.out.println("PLAY: patrol scale "+sp);
    k = new Canvas(b);
    float fx=w*0.27f, fy=h*0.60f, rx=w*0.58f, ry=h*0.31f; float ang=(float) Math.atan2(ry-fy, rx-fx);
    c.drawSquadron(k, fx, fy, ang - 0.5f, sp, tint, fleet, ang, 5.3f, true);
    c.drawBroadside(k, fx, fy, ang - 0.5f, sp, fleet, rx, ry, 1.35f, tint);
    c.drawRaiderShip(k, rx, ry, ang + (float) Math.PI, CivView.RED, 1f);
    c.drawFleetBanner(k, w*0.47f, h*0.56f, "Home Fleet · on patrol", "Engaging a pirate raider", tint);
    save("fleet_2_broadside");
    // 3: the galaxy map: the squadron on a hyperlane, above the trade lanes, heading for its patrol
    v.openGalaxy(); v.gzoom=Math.max(v.gzoom, 6.0); Galaxy.StarSys hs=v.currentSystem; v.gcx=v.rX(hs.x,hs.y); v.gcy=v.rY(hs.x,hs.y); v.gSel=null; frames(3);
    Galaxy.StarSys nb=null; double bd=1e18; for (Galaxy.StarSys x: v.galaxy.systems) if (x!=hs && !x.planets.isEmpty()) { double sd=Math.hypot(v.sX(x)-v.sX(hs), v.sY(x)-v.sY(hs)); if (sd>320 && sd<bd) { bd=sd; nb=x; } }
    k = new Canvas(b);
    float ax=v.sX(hs), ay=v.sY(hs), bx=v.sX(nb), by=v.sY(nb); float ga=(float) Math.atan2(by-ay, bx-ax);
    pp.setStyle(android.graphics.Paint.Style.STROKE); pp.setStrokeWidth(1.5f*dp); pp.setColor(0x6666C8FF); pp.setPathEffect(new android.graphics.DashPathEffect(new float[]{6*dp,5*dp},0)); k.drawLine(ax,ay,bx,by,pp); pp.setPathEffect(null);
    pp.setColor(0xAA66C8FF); k.drawCircle(bx,by,16*dp,pp); pp.setStyle(android.graphics.Paint.Style.FILL);
    c.drawSquadron(k, ax+(bx-ax)*0.55f, ay+(by-ay)*0.55f, ga, CivView.FLEET_GALAXY_SCALE, tint, java.util.Arrays.copyOf(fleet, 3), Float.NaN, 2f, true);
    c.drawFleetBanner(k, ax+(bx-ax)*0.55f - 150*dp, ay+(by-ay)*0.55f + 40*dp, "Home Fleet · 5", "To patrol " + nb.name + " · 6 days", tint);
    save("fleet_4_galaxy");
  }
}
