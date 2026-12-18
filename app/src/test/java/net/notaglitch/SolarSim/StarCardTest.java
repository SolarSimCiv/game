package net.notaglitch.SolarSim;

import static org.junit.Assert.assertTrue;

import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.view.MotionEvent;
import java.io.FileOutputStream;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.Robolectric;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.annotation.Config;
import org.robolectric.annotation.GraphicsMode;
import org.robolectric.shadows.ShadowLooper;

/** A star's card on the galaxy map: its buttons (Supply, Ping, Diplomacy) have a row of their own above its name. */
@RunWith(RobolectricTestRunner.class)
@Config(sdk = 35, manifest = Config.NONE, qualifiers = "w1000dp-h565dp-xhdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
public class StarCardTest {
    static final String D = "build/test-output/shots/";
    long t = 0;

    void frames(SimView v, Bitmap b, int n) {
        for (int i = 0; i < n; i++) {
            ShadowLooper.idleMainLooper();
            v.draw(new Canvas(b));
        }
    }

    void tap(SimView v, Bitmap b, int id) {
        frames(v, b, 1);
        SimView.Btn x = null;
        for (int i = 0; i < v.uiN; i++) if (v.ui.get(i).id == id) x = v.ui.get(i);
        if (x == null) throw new RuntimeException("no button " + id);
        for (int a : new int[]{MotionEvent.ACTION_DOWN, MotionEvent.ACTION_UP}) {
            t += 16;
            MotionEvent e = MotionEvent.obtain(0, t, a, x.r.centerX(), x.r.centerY(), 0);
            v.onTouchEvent(e);
            e.recycle();
        }
        frames(v, b, 1);
    }

    @Test
    public void theStarsButtonsKeepClearOfItsName() throws Exception {
        TestDefaults.reset();
        CivView.flaresOn = false;
        CivView.tradersOn = false;
        CivView.starEventsOn = false;
        MainActivity a = Robolectric.buildActivity(MainActivity.class).setup().get();
        SimView v = (SimView) ((android.view.ViewGroup) a.findViewById(android.R.id.content)).getChildAt(0);
        int w = 2000, h = 1130; // a wide window, as in the report
        v.measure(android.view.View.MeasureSpec.makeMeasureSpec(w, 1073741824), android.view.View.MeasureSpec.makeMeasureSpec(h, 1073741824));
        v.layout(0, 0, w, h);
        Bitmap b = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888);
        frames(v, b, 3);
        tap(v, b, SimView.U_T_MULTI);
        tap(v, b, SimView.U_T_HOST);
        tap(v, b, SimView.U_T_HOST_NEW);
        v.cSeed = 7919 * 4;
        v.cDirty = true;
        tap(v, b, SimView.U_C_CREATE);
        frames(v, b, 5);
        tap(v, b, CivView.C_TUT_SKIP);
        v.selected = null;
        v.openGalaxy();
        v.gSel = v.currentSystem; // your home: Supply, and Ping in a shared game
        frames(v, b, 3);
        float name = v.galCard.top + v.galCardHead + 28 * v.dp - 17 * v.dp; // the top of the star's name
        boolean any = false;
        for (int i = 0; i < v.uiN; i++) {
            SimView.Btn x = v.ui.get(i);
            if (x.id != CivView.C_SUPOPEN && x.id != Hub.C_HUB_PING && x.id != CivView.C_DIP_GAL) continue;
            any = true;
            assertTrue("button " + x.id + " ends above the name", x.r.bottom <= name);
        }
        assertTrue("the card has its buttons", any);
        new java.io.File(D).mkdirs();
        try (FileOutputStream f = new FileOutputStream(D + "star_card.png")) {
            b.compress(Bitmap.CompressFormat.PNG, 100, f);
        }
    }

    /** In a VS. galaxy the other players' territory is drawn on your map, ringed and named, in their colour. */
    @Test
    public void otherPlayersTerritoryShowsOnTheGalaxyMap() throws Exception {
        TestDefaults.reset();
        CivView.flaresOn = false;
        CivView.tradersOn = false;
        CivView.starEventsOn = false;
        MainActivity a = Robolectric.buildActivity(MainActivity.class).setup().get();
        SimView v = (SimView) ((android.view.ViewGroup) a.findViewById(android.R.id.content)).getChildAt(0);
        int w = 2000, h = 1130;
        v.measure(android.view.View.MeasureSpec.makeMeasureSpec(w, 1073741824), android.view.View.MeasureSpec.makeMeasureSpec(h, 1073741824));
        v.layout(0, 0, w, h);
        Bitmap b = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888);
        frames(v, b, 3);
        tap(v, b, SimView.U_T_MULTI);
        tap(v, b, SimView.U_T_HOST);
        tap(v, b, SimView.U_T_HOST_NEW);
        v.cSeed = 7919 * 4;
        v.cDirty = true;
        tap(v, b, SimView.U_C_CREATE);
        frames(v, b, 5);
        tap(v, b, CivView.C_TUT_SKIP);
        v.selected = null;
        v.coop.net.mode = "vs";
        // two other players a few jumps away, as the server would send them
        int home = v.civ.homeSys;
        java.util.ArrayList<Integer> ring = new java.util.ArrayList<>();
        java.util.ArrayDeque<int[]> q = new java.util.ArrayDeque<>();
        java.util.HashSet<Integer> seen = new java.util.HashSet<>();
        q.add(new int[]{home, 0});
        seen.add(home);
        while (!q.isEmpty() && ring.size() < 40) {
            int[] at = q.poll();
            if (at[1] >= 4) ring.add(at[0]);
            for (int n : v.galaxy.neighbors[at[0]]) if (seen.add(n)) q.add(new int[]{n, at[1] + 1});
        }
        int p1 = ring.get(0), p2 = ring.get(ring.size() - 1);
        int c1 = VsGame.territoryColor("token-one"), c2 = VsGame.territoryColor("token-two");
        StringBuilder body = new StringBuilder();
        body.append("Wengue\t").append(c1).append('\t').append(p1).append('\t').append(p1).append(":150");
        for (int n : v.galaxy.neighbors[p1]) body.append(',').append(n).append(":110");
        body.append("\nFerretLife\t").append(c2).append('\t').append(p2).append('\t').append(p2).append(":150\n");
        v.coop.applyPlayerTerritory(body.toString());
        assertTrue("two players read", v.coop.playerTerritory.size() == 2);
        v.openGalaxy();
        v.gSel = null;
        frames(v, b, 4);
        int found = 0;
        for (int[] cv : v.civView.terrCivs()) if (cv[0] == (c1 | 0xFF000000) || cv[0] == (c2 | 0xFF000000)) found++;
        assertTrue("both drawn as territory", found == 2);
        try (FileOutputStream f = new FileOutputStream(D + "vs_player_territory.png")) {
            b.compress(Bitmap.CompressFormat.PNG, 100, f);
        }
    }
}
