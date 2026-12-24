package net.notaglitch.SolarSim;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import android.graphics.Bitmap;
import android.graphics.Canvas;

import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.Robolectric;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.annotation.Config;

import java.io.FileOutputStream;

/** B4: the resource bar's material chips open drop-downs of their key materials, then one material by system */
@RunWith(RobolectricTestRunner.class)
@Config(sdk = 35, manifest = Config.NONE, qualifiers = "w411dp-h891dp-xxhdpi")
@org.robolectric.annotation.GraphicsMode(org.robolectric.annotation.GraphicsMode.Mode.NATIVE)
public class DropTest {
    SimView v;
    Bitmap b;

    void shot(String n) throws Exception {
        v.draw(new Canvas(b));
        new java.io.File("build/test-output/shots").mkdirs();
        try (FileOutputStream f = new FileOutputStream("build/test-output/shots/" + n + ".png")) {
            b.compress(Bitmap.CompressFormat.PNG, 100, f);
        }
    }

    SimView.Btn find(int id) {
        for (int i = 0; i < v.uiN; i++) if (v.ui.get(i).id == id) return v.ui.get(i);
        return null;
    }

    @Test
    public void materialDropDowns() throws Exception {
        TestDefaults.reset();
        CivView.flaresOn = false;
        CivView.tradersOn = false;
        MainActivity a = Robolectric.buildActivity(MainActivity.class).setup().get();
        v = (SimView) ((android.view.ViewGroup) a.findViewById(android.R.id.content)).getChildAt(0);
        int w = 1080, h = 2340;
        v.measure(android.view.View.MeasureSpec.makeMeasureSpec(w, 1073741824), android.view.View.MeasureSpec.makeMeasureSpec(h, 1073741824));
        v.layout(0, 0, w, h);
        b = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888);
        for (int i = 0; i < 3; i++) v.draw(new Canvas(b));
        v.cSeed = 7919 * 2;
        v.cDirty = true;
        v.createGalaxy();
        CivView c = v.civView;
        Civ civ = v.civ;
        civ.tutStep = -1;
        // stock in two systems, and a day of change
        int far = civ.homeSys == 0 ? 1 : 0;
        civ.addMat(far, Materials.K_TITANIUM, 42);
        civ.addMat(far, Materials.K_RARE, 3);
        civ.matRate.put(far, new double[]{0, 1.5, 0, 0.2, 0, 0});
        for (int i = 0; i < 3; i++) v.draw(new Canvas(b));

        // the three material chips have their own tap areas; credits, food and science don't
        for (int r : new int[]{Civ.METAL, Civ.FUEL, Civ.EXO}) assertNotNull("chip " + r, find(CivView.C_MATCLS + r));
        for (int r : new int[]{Civ.CR, Civ.FOOD, Civ.SCI}) assertNull("chip " + r, find(CivView.C_MATCLS + r));
        shot("b4_bar");

        c.onUi(CivView.C_MATCLS + Civ.METAL);
        assertEquals(CivView.O_MATS, c.overlay);
        assertEquals(-1, c.matKey);
        shot("b4_structurals");
        assertNotNull("titanium row", find(CivView.C_MATKEY + Materials.K_TITANIUM));
        assertTrue(civ.matTotal(Materials.K_TITANIUM) >= 42);
        assertEquals("smoothed a little by the frames drawn", 1.5, civ.matRateTotal(Materials.K_TITANIUM), 0.1);

        c.onUi(CivView.C_MATKEY + Materials.K_TITANIUM);
        assertEquals(Materials.K_TITANIUM, c.matKey);
        shot("b4_titanium_by_system");
        assertNotNull(find(CivView.C_MATBACK));
        c.onUi(CivView.C_MATBACK);
        assertEquals(-1, c.matKey);

        c.overlay = CivView.O_NONE;
        c.onUi(CivView.C_MATCLS + Civ.EXO);
        shot("b4_exotics");
        assertEquals(Civ.EXO, c.matCls);
    }

    /** the daily change follows the stockpile, smoothed over a few days */
    @Test
    public void ratesFollowTheStockpile() {
        Civ civ = Civ.found(0, "Sol", "Home", Body.P_BIO, Civ.SP_TERRESTRIAL);
        Civ.Deposits dep = new Civ.Deposits() {
            public double[] of(Civ.Colony cc) {
                return new double[]{1, 1, 1, 1};
            }

            public Materials.Comp comp(Civ.Colony cc) {
                return VeinTest.comp("Silicates", 0.55, "Iron", 0.4, "Titanium", 0.05);
            }
        };
        civ.res[Civ.CR] = 5000;
        civ.colony(0, "Home").mine = 2;
        for (int d = 0; d < 20; d++) civ.tick(1, dep);
        double iron = civ.matRateTotal(Materials.K_IRON);
        System.out.printf("DROP iron %.2f a day, stock %.1f%n", iron, civ.matTotal(Materials.K_IRON));
        assertTrue("mining iron shows as a gain", iron > 0);
    }

    /** B5: a star's card shows its stockpile and rich worlds, the galaxy card lists the rich worlds you've found,
     *  and the guidebook explains material tiers and where each material comes from */
    @Test
    public void tellThePlayer() throws Exception {
        TestDefaults.reset();
        CivView.flaresOn = false;
        CivView.tradersOn = false;
        MainActivity a = Robolectric.buildActivity(MainActivity.class).setup().get();
        v = (SimView) ((android.view.ViewGroup) a.findViewById(android.R.id.content)).getChildAt(0);
        int w = 1080, h = 2340;
        v.measure(android.view.View.MeasureSpec.makeMeasureSpec(w, 1073741824), android.view.View.MeasureSpec.makeMeasureSpec(h, 1073741824));
        v.layout(0, 0, w, h);
        b = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888);
        for (int i = 0; i < 3; i++) v.draw(new Canvas(b));
        v.cSeed = 7919 * 2;
        v.cDirty = true;
        v.createGalaxy();
        CivView c = v.civView;
        Civ civ = v.civ;
        civ.tutStep = -1;
        int home = civ.homeSys;
        civ.matRate.put(home, new double[]{1.2, 0.3, 0, 0, 0.5, 0});
        for (int i = 0; i < 3; i++) v.draw(new Canvas(b));

        // the home star's card: its stockpile and daily change
        String ml = c.sysMatLine(home);
        assertNotNull(ml);
        assertTrue(ml, ml.startsWith("Stock: ") && ml.contains("Iron ") && ml.contains("+1.2/d") && ml.contains("Water "));
        assertTrue("nothing rich known yet", c.knownRich().isEmpty());
        assertNull(c.galRichLine());
        v.openGalaxy();
        for (int i = 0; i < 2; i++) v.draw(new Canvas(b));
        v.gSel = v.galaxy.systems.get(home);
        for (int i = 0; i < 3; i++) v.draw(new Canvas(b));
        assertEquals(1, c.starCardLines(v.gSel).size());
        shot("b5_home_card");

        // survey a system holding a rich world: it shows on the galaxy card and its star's card
        Galaxy.StarSys rs = null;
        String rb = null;
        for (Galaxy.StarSys st : v.galaxy.systems) {
            if (st.index == home) continue;
            for (Galaxy.Planet pl : st.planets) {
                if (Civ.solid(pl.type) && c.richOf(st.index, pl.name, pl.type) != 0) { rs = st; rb = pl.name; break; }
                for (Galaxy.Moon mo : pl.moons) if (Civ.solid(mo.type) && c.richOf(st.index, mo.name, mo.type) != 0) { rs = st; rb = mo.name; break; }
                if (rs != null) break;
            }
            if (rs != null) break;
        }
        assertNotNull("some rich world in the galaxy", rs);
        civ.surveyed.add(CivView.sysSurveyKey(rs.index));
        assertTrue(c.knownRich().size() >= 1);
        String gl = c.galRichLine();
        assertNotNull(gl);
        assertTrue(gl, gl.contains(rb));
        assertTrue(c.sysRichLine(rs.index).contains(rb));
        v.gSel = null;
        for (int i = 0; i < 3; i++) v.draw(new Canvas(b));
        shot("b5_galaxy_card");
        v.gSel = rs;
        for (int i = 0; i < 3; i++) v.draw(new Canvas(b));
        assertTrue(c.starCardLines(rs).size() >= 1);
        shot("b5_rich_card");

        // the guidebook: material tiers, each stocked material, and rich worlds once one is known
        v.galaxyOpen = false;
        v.openGuide();
        assertTrue(v.guide.has("m:tiers"));
        assertTrue(v.guide.has("m:" + Materials.K_IRON));
        assertTrue("no rare metals in stock yet", !v.guide.has("m:" + Materials.K_RARE));
        assertTrue(v.guide.has("m:rich"));
        assertTrue(Guide.desc("m:" + Materials.K_RARE).startsWith("Tier 3. "));
        assertTrue(Guide.desc("m:tiers").contains("Tier 2"));
        v.draw(new Canvas(b)); // sizes the list
        v.guideRowsBuild();
        int at = -1;
        for (int i = 0; i < v.guideRows.size(); i++) if ("MATERIALS".equals(v.guideRows.get(i)[2])) at = i;
        assertTrue("a materials section", at >= 0);
        float y = 0;
        for (int i = 0; i < at; i++) y += v.guideRowH(v.guideRows.get(i), v.listRect.width()) + 6 * v.dp;
        v.listScroll = Math.min(v.listMax, y);
        for (int i = 0; i < 2; i++) v.draw(new Canvas(b));
        shot("b5_guide");
    }

    /** Phase C1–C3: a colony one jump out orders what a build needs; the supply page shows needs, loads and lines */
    @Test
    public void supplyPage() throws Exception {
        TestDefaults.reset();
        CivView.flaresOn = false;
        CivView.tradersOn = false;
        CivView.rivalsOn = false;
        MainActivity a = Robolectric.buildActivity(MainActivity.class).setup().get();
        v = (SimView) ((android.view.ViewGroup) a.findViewById(android.R.id.content)).getChildAt(0);
        int w = 1080, h = 2340;
        v.measure(android.view.View.MeasureSpec.makeMeasureSpec(w, 1073741824), android.view.View.MeasureSpec.makeMeasureSpec(h, 1073741824));
        v.layout(0, 0, w, h);
        b = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888);
        for (int i = 0; i < 3; i++) v.draw(new Canvas(b));
        v.cSeed = 7919 * 2;
        v.cDirty = true;
        v.createGalaxy();
        CivView c = v.civView;
        Civ civ = v.civ;
        civ.tutStep = -1;
        int home = civ.homeSys;
        // a settled port one jump out, joined to home by a freight line
        Galaxy.StarSys nb = null;
        for (Galaxy.StarSys st : v.galaxy.systems) {
            int[] r = c.routeFor(home, st.index);
            if (st.index != home && r != null && r.length == 2 && !st.planets.isEmpty() && st.hz < 0) { nb = st; break; }
        }
        assertNotNull(nb);
        Galaxy.Planet pl = nb.planets.get(0);
        Civ.Colony col = new Civ.Colony();
        col.sys = nb.index;
        col.body = pl.name;
        col.ptype = pl.type;
        col.sysName = nb.name;
        col.port = true;
        col.settled = true;
        col.pop = 5;
        civ.colonies.add(col);
        Civ.Freight f = new Civ.Freight();
        f.a = home;
        f.b = nb.index;
        f.jumps = 1;
        civ.freight.add(f);
        TestKit.fleet(civ, home, 2, 1); // the ships supply rides
        // a station there needs iron and water it doesn't have: the build orders them
        double[] need = civ.kindMats(Civ.K_STATION);
        assertTrue(!civ.affordMats(nb.index, need));
        String msg = civ.needMats(nb.index, need);
        assertTrue(msg, msg.contains("ordered · it leaves with the next freighter or tanker that has room"));
        Supply.setKeep(civ, nb.index, Materials.K_SILICATES, 50);
        Logistics.day(civ, v.galaxy, 1);
        assertTrue("loads left home", !civ.loads.isEmpty());
        for (Supply.Load l : civ.loads) assertEquals(home, l.from);

        // the star card has a Supply button; it opens the system's supply page
        v.openGalaxy();
        for (int i = 0; i < 2; i++) v.draw(new Canvas(b));
        v.gSel = nb;
        for (int i = 0; i < 3; i++) v.draw(new Canvas(b));
        assertNotNull("supply button", find(CivView.C_SUPOPEN));
        shot("c_star_card");

        // C4: a pirate base on the map, a raider lying in wait beside home and one on its way
        int[] dj = Pirates.jumps(v.galaxy, home);
        int base = -1;
        for (int i = 0; i < dj.length && base < 0; i++) if (dj[i] == 3 && v.galaxy.systems.get(i).hz < 0) base = i;
        assertTrue(base >= 0);
        civ.pbase = base;
        civ.pbaseHp = 1;
        Pirates.Raider lurk = new Pirates.Raider();
        lurk.id = 1;
        lurk.sys = nb.index;
        lurk.state = Pirates.LURK;
        civ.raiders.add(lurk);
        Pirates.Raider fly = new Pirates.Raider();
        fly.id = 2;
        fly.sys = base;
        fly.next = v.galaxy.neighbors[base][0];
        fly.eta = Pirates.JUMP * 0.6;
        civ.raiders.add(fly);
        v.gSel = v.galaxy.systems.get(base);
        for (int i = 0; i < 3; i++) v.draw(new Canvas(b));
        assertNotNull("storm button", find(CivView.C_PIRATEHIT));
        assertTrue(civ.fleet < 1 && find(CivView.C_PIRATEHIT).off);
        shot("c_pirate_base");
        v.gSel = nb;
        for (int i = 0; i < 3; i++) v.draw(new Canvas(b));
        shot("c_pirate_raider");
        civ.raiders.clear();
        civ.pbase = -1;
        for (int i = 0; i < 2; i++) v.draw(new Canvas(b));
        c.onUi(CivView.C_SUPOPEN);
        v.galaxyOpen = false;
        for (int i = 0; i < 3; i++) v.draw(new Canvas(b));
        assertEquals(CivView.O_SUPPLY, c.overlay);
        assertEquals(nb.index, c.supSys);
        assertNotNull(find(CivView.C_SUPKEEP + Materials.K_IRON));
        assertNotNull(find(CivView.C_SUPORDER + Materials.K_IRON));
        shot("c_supply_page");
        // Keep opens the stock-level picker (Phase U); a level is set on its button; an order goes onto the needs
        c.onUi(CivView.C_SUPKEEP + Materials.K_WATER);
        assertEquals(Picker.KEEP, c.picker.kind);
        assertEquals(0, Supply.keepOf(civ, nb.index, Materials.K_WATER), 1e-9);
        c.picker.choose(0, 25);
        c.onUi(Picker.C_OK);
        assertFalse(c.picker.open());
        assertEquals(25, Supply.keepOf(civ, nb.index, Materials.K_WATER), 1e-9);
        c.onUi(CivView.C_SUPORDER + Materials.K_TITANIUM);
        assertNotNull(Supply.find(civ, nb.index, Materials.K_TITANIUM, Supply.P_MANUAL, -1));
        c.scroll = c.maxScroll;
        for (int i = 0; i < 3; i++) v.draw(new Canvas(b));
        shot("c_supply_needs");
        for (int i = 0; i < 2; i++) { // the page has grown: go to its end, where the lines and their risk are
            c.scroll = c.maxScroll;
            v.draw(new Canvas(b));
        }
        assertTrue(Supply.riskText(civ, v.galaxy, home, nb.index).startsWith("Risk: "));
        shot("c_supply_lines");
        // C5: the same system stranded: a red banner at the top, with Rush for the water on its way
        Strand.S st = Strand.of(civ, nb.index); // the day's run may have started tracking this dry world already
        boolean made = st == null;
        if (made) { st = new Strand.S(); st.sys = nb.index; civ.strands.add(st); }
        int stage0 = st.stage;
        double days0 = st.days;
        st.stage = Strand.STRANDED;
        st.days = 30;
        boolean water = Strand.soonestWater(civ, nb.index) != null;
        c.scroll = 0;
        for (int i = 0; i < 3; i++) v.draw(new Canvas(b));
        assertTrue(Strand.line(civ, v.galaxy, nb.index).startsWith("Stranded: out of fuel"));
        if (water) assertNotNull("rush the water", find(CivView.C_STRANDRUSH));
        shot("c_supply_stranded");
        if (made) civ.strands.remove(st);
        else { st.stage = stage0; st.days = days0; }
        // a row's buttons act on the request drawn there, even if the list changed since (a day's dispatch)
        assertTrue(c.supReqIds.size() >= 2);
        String second = c.supReqIds.get(1);
        civ.reqs.add(0, civ.reqs.remove(civ.reqs.size() - 1)); // reorder the underlying list
        c.onUi(CivView.C_SUPCANCEL + 1);
        assertNull("the request in row 2 was cancelled", Supply.byId(civ, second));
        civ.needMats(nb.index, need); // put the build's order back if that was it
        // the loads arrive (the ships come home and go again for what's left) and the station can be built there
        for (int d = 0; d < 200 && !civ.affordMats(nb.index, need); d++) {
            civ.day += 1;
            Logistics.day(civ, v.galaxy, 1);
        }
        assertTrue("delivered", civ.affordMats(nb.index, need));
        // C6: a Ring Habitat is built at a construction site here: it can't launch until the site is finished; the
        // site orders its recipe and shows a bar per material; cancelling it refunds what was delivered
        assertTrue(c.siteBlock(nb.index, Civ.K_RING).contains("construction site"));
        Sites.start(civ, v.galaxy, nb.index, Civ.K_RING);
        Sites.day(civ, v.galaxy, 1);
        Sites.Site site = Sites.at(civ, nb.index, Civ.K_RING);
        assertNotNull(site);
        assertTrue(c.siteBlock(nb.index, Civ.K_RING).startsWith("Ring Habitat"));
        c.scroll = 0;
        for (int i = 0; i < 3; i++) v.draw(new Canvas(b));
        assertNotNull("cancel button", find(CivView.C_SITECANCEL));
        shot("c_supply_site");
        site.got = site.need.clone();
        assertNull("a finished site lets it launch", c.siteBlock(nb.index, Civ.K_RING));
        c.onUi(CivView.C_SITECANCEL);
        assertNull(Sites.at(civ, nb.index, Civ.K_RING));
    }
}
