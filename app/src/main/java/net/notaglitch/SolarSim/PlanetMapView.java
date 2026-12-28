package net.notaglitch.SolarSim;

import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.RectF;
import android.view.MotionEvent;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import net.notaglitch.SolarSim.mods.GameContentRegistry.BuildingDef;
import net.notaglitch.SolarSim.mods.HomeState;
import net.notaglitch.SolarSim.mods.ModCivState;

/**
 * The flat map of one world. It is painted by the same code as the world in space, so what is built at a point of the map
 * stands at that point of the globe. Before space travel it is the game's main screen; otherwise only mods open it.
 */
final class PlanetMapView {
    static final int FIRST = 70000, LAST = 70999;
    /** how many screen pixels one painted pixel covers; more on slow devices */
    static float coarse = 2;

    final CivView view;
    Body body;
    String place = "";
    PlanetMap map;
    /** the point in the middle, and how many pixels one radian takes */
    double lon, lat;
    double ppr;
    BuildingDef placing;
    /** where the building being placed would stand, or NaN */
    double atLon = Double.NaN, atLat;
    ModCivState.Placed chosen, moving;
    private boolean confirmDemolish;
    int region = -1;
    /** the world is shown from space instead, with everything built on it */
    boolean globe;

    private float W, H, dp, top, bottom;
    private final ArrayList<Runnable> acts = new ArrayList<>();
    private Canvas cv;

    PlanetMapView(CivView view) { this.view = view; }

    /** null for the homeworld */
    boolean open(String name) {
        SimView v = view.v;
        Civ c = view.civ;
        if (c == null || v.currentSystem == null) return false;
        Civ.Colony home = c.homeColony();
        if (name == null) {
            if (home == null || home.sys != v.currentSystem.index) return false;
            name = home.body;
        }
        Body b = view.find(name);
        PlanetMap m = PlanetMap.of(v.renderer, b);
        if (m == null) return false;
        String at = v.currentSystem.index + "|" + name;
        if (!at.equals(place) || ppr == 0) {
            lat = 0;
            lon = Math.PI;
            ppr = 0;
            chosen = null;
            moving = null;
            confirmDemolish = false;
            region = -1;
            for (ModCivState.Placed p : PlanetMap.placed(c, at)) {
                lon = p.lon;
                lat = p.lat;
                break;
            }
        }
        body = b;
        map = m;
        place = at;
        placing = null;
        moving = null;
        confirmDemolish = false;
        globe = false;
        Homeland.look(m);
        view.openOverlay(CivView.O_MAP);
        v.galaxyOpen = false;
        return true;
    }

    /** the world may have been made again since: loading, or coming back to its system */
    private boolean ready() {
        if (body != null && body.alive && view.v.bodies.contains(body)) return true;
        String name = place.substring(place.indexOf('|') + 1);
        Body b = view.v.currentSystem != null && place.startsWith(view.v.currentSystem.index + "|") ? view.find(name) : null;
        PlanetMap m = PlanetMap.of(view.v.renderer, b);
        if (m == null) return false;
        body = b;
        map = m;
        sharp = null;
        Homeland.look(m);
        return true;
    }

    // ---- the view ----
    private double least() { return Math.max(H / Math.PI, W / (2 * Math.PI)); }
    float x(double l) { return (float) (W / 2 + PlanetMap.east(lon, l) * ppr); }
    float y(double l) { return (float) (H / 2 + (l - lat) * ppr); }
    double lonAt(float x) { return PlanetMap.wrap(lon + (x - W / 2) / ppr); }
    double latAt(float y) { return lat + (y - H / 2) / ppr; }

    private void keep() {
        if (W <= 0 || H <= 0 || ppr <= 0) return; // not drawn yet
        ppr = Math.max(least(), Math.min(least() * 14, ppr));
        double half = H / 2 / ppr;
        lat = Math.max(-Math.PI / 2 + half, Math.min(Math.PI / 2 - half, lat));
        lon = PlanetMap.wrap(lon);
    }

    void pan(double dx, double dy) {
        if (ppr <= 0) return;
        lon += dx / ppr;
        lat += dy / ppr;
        keep();
    }

    void zoomAt(float f, float fx, float fy) {
        if (ppr <= 0) return;
        double l = lon + (fx - W / 2) / ppr, a = latAt(fy);
        ppr *= f;
        ppr = Math.max(least(), Math.min(least() * 14, ppr));
        lon = l - (fx - W / 2) / ppr;
        lat = a - (fy - H / 2) / ppr;
        keep();
    }

    void show(double l, double a, double scale) {
        lon = l;
        lat = a;
        if (scale > 0) ppr = least() * scale;
        keep();
    }

    // ---- the ground ----
    private static final class Ground {
        Bitmap bmp;
        double lon0, dLon, lat0, dLat;
        int key;
    }
    private Ground world, sharp;
    private double lastLon, lastLat, lastPpr;
    private long lastMoveMs;
    private int still;
    private int[] pix = new int[0];
    private byte[] zones = new byte[0];
    private float[] rough = new float[0];
    private short[] regions = new short[0];
    private int[] out = new int[0];
    /** times the sharp picture was painted (tests) */
    int paints;

    private int groundKey() {
        Civ c = view.civ;
        HomeState h = Homeland.on(c) ? c.modState.home : null;
        int k = System.identityHashCode(body) * 31 + (placing == null ? 0 : placing.id().hashCode());
        k = k * 31 + (moving == null ? 0 : System.identityHashCode(moving));
        if (h != null && h.place.equals(place)) k = k * 31 + java.util.Arrays.hashCode(h.owner);
        return k * 31 + region;
    }

    private static final int TW = 512, TH = 256;

    private double effCoarse(double wide, double dLat) {
        double area = (wide * ppr) * (dLat * ppr);
        return Math.max(coarse, Math.sqrt(Math.max(1.0, area / 360000.0)));
    }

    private void ground(Canvas c) {
        int key = groundKey();
        long now = android.os.SystemClock.uptimeMillis();
        boolean moved = Math.abs(lon - lastLon) * ppr > 0.5 || Math.abs(lat - lastLat) * ppr > 0.5 || ppr != lastPpr;
        lastLon = lon;
        lastLat = lat;
        lastPpr = ppr;
        if (moved) {
            still = 0;
            lastMoveMs = now;
        } else {
            still++;
        }
        if (world == null || world.key != key) world = paint(world, TW, TH, 0, 2 * Math.PI, -Math.PI / 2, Math.PI, key);
        boolean fits = sharp != null && sharp.key == key;
        if (!fits && (sharp == null || still > 0) || fits && still >= 3 && (now - lastMoveMs >= 140) && !exact()) {
            double padX = Math.min(0.12, (2 * Math.PI * ppr / W - 1) / 2), wide = W * (1 + 2 * padX) / ppr;
            double t = Math.max(-Math.PI / 2, lat - H * 0.6 / ppr), b = Math.min(Math.PI / 2, lat + H * 0.6 / ppr);
            double effC = effCoarse(wide, b - t);
            int w = Math.max(16, (int) (wide * ppr / effC)), h = Math.max(16, (int) ((b - t) * ppr / effC));
            sharp = paint(sharp, w, h, lon - wide / 2, wide, t, b - t, key);
            paints++;
        }
        Paint p = view.v.paint;
        p.setShader(null);
        p.setStyle(Paint.Style.FILL);
        p.setAlpha(255);
        if (sharp == null || sharp.key != key || !covers()) lay(c, world);
        if (sharp != null && sharp.key == key) lay(c, sharp);
    }

    private boolean exact() {
        double padX = Math.min(0.12, (2 * Math.PI * ppr / W - 1) / 2), wide = W * (1 + 2 * padX) / ppr;
        double t = Math.max(-Math.PI / 2, lat - H * 0.6 / ppr), b = Math.min(Math.PI / 2, lat + H * 0.6 / ppr);
        double effC = effCoarse(wide, b - t);
        return covers() && Math.abs(sharp.dLon * ppr / sharp.bmp.getWidth() / effC - 1) < 0.03;
    }

    private boolean covers() {
        boolean fullLon = sharp.dLon >= 2 * Math.PI - 1e-5;
        double off = PlanetMap.east(sharp.lon0 + sharp.dLon / 2, lon);
        return (fullLon || Math.abs(off) + W / 2 / ppr <= sharp.dLon / 2 + 1e-6)
                && lat - H / 2 / ppr >= sharp.lat0 - 1e-6
                && lat + H / 2 / ppr <= sharp.lat0 + sharp.dLat + 1e-6;
    }

    private final Paint smooth = new Paint(Paint.FILTER_BITMAP_FLAG);
    private final RectF to = new RectF();

    private void lay(Canvas c, Ground g) {
        float w = (float) (g.dLon * ppr), t = y(g.lat0), h = (float) (g.dLat * ppr), round = (float) (2 * Math.PI * ppr);
        float l = (float) (W / 2 + PlanetMap.east(lon, g.lon0 + g.dLon / 2) * ppr) - w / 2;
        for (float x = l - round; x < W; x += round) {
            if (x + w <= 0) continue;
            to.set(x, t, x + w + 0.5f, t + h);
            c.drawBitmap(g.bmp, null, to, smooth);
        }
    }

    private static float hash(int x, int y, int z) {
        int h = x * 374761393 + y * 668265263 + z * 1274126177;
        h = (h ^ (h >>> 13)) * 1103515245;
        return ((h ^ (h >>> 16)) & 0xFFFF) / 65535f;
    }

    /** smooth noise on the sphere, so that there is no seam where the map meets itself */
    private static float noise(double x, double y, double z) {
        int xi = (int) Math.floor(x), yi = (int) Math.floor(y), zi = (int) Math.floor(z);
        float fx = (float) (x - xi), fy = (float) (y - yi), fz = (float) (z - zi);
        fx = fx * fx * (3 - 2 * fx);
        fy = fy * fy * (3 - 2 * fy);
        fz = fz * fz * (3 - 2 * fz);
        float a = hash(xi, yi, zi) * (1 - fx) + hash(xi + 1, yi, zi) * fx, b = hash(xi, yi + 1, zi) * (1 - fx) + hash(xi + 1, yi + 1, zi) * fx;
        float d = hash(xi, yi, zi + 1) * (1 - fx) + hash(xi + 1, yi, zi + 1) * fx, e = hash(xi, yi + 1, zi + 1) * (1 - fx) + hash(xi + 1, yi + 1, zi + 1) * fx;
        return (a * (1 - fy) + b * fy) * (1 - fz) + (d * (1 - fy) + e * fy) * fz;
    }

    private static int shade(int rgb, float k) {
        int r = (int) (((rgb >> 16) & 255) * k), g = (int) (((rgb >> 8) & 255) * k), b = (int) ((rgb & 255) * k);
        return 0xFF000000 | Math.max(0, Math.min(255, r)) << 16 | Math.max(0, Math.min(255, g)) << 8 | Math.max(0, Math.min(255, b));
    }

    private static int blend(int a, int b, float k) {
        int r = (int) (((a >> 16) & 255) * (1 - k) + ((b >> 16) & 255) * k), g = (int) (((a >> 8) & 255) * (1 - k) + ((b >> 8) & 255) * k), l = (int) ((a & 255) * (1 - k) + (b & 255) * k);
        return 0xFF000000 | r << 16 | g << 8 | l;
    }

    private Ground paint(Ground old, int w, int h, double lon0, double dLon, double lat0, double dLat, int key) {
        int n = w * h;
        if (pix.length != n) {
            pix = new int[n];
            zones = new byte[n];
            rough = new float[n];
            regions = new short[n];
            out = new int[n];
        }
        view.v.renderer.bakeWindow(body, pix, zones, w, h, lon0, dLon, lat0, dLat);
        double step = dLon / w;
        // hills: rougher the closer you look, and always the same hills
        int octaves = step < 0.0025 ? 4 : step < 0.006 ? 3 : 2;
        double[] sl = new double[w], cl = new double[w];
        for (int x = 0; x < w; x++) {
            double l = lon0 + (x + 0.5) * dLon / w;
            sl[x] = Math.sin(l);
            cl[x] = Math.cos(l);
        }
        boolean owned = Homeland.on(view.civ) && view.civ.modState.home.place.equals(place) && view.civ.modState.home.owner.length == PlanetMap.REGIONS;
        boolean lines = owned || placing != null || region >= 0 || h * step < 1.6;
        if (lines) map.fillRegions(regions, w, h, lon0, dLon, lat0, dLat, sl, cl);
        for (int y = 0; y < h; y++) {
            double la = lat0 + (y + 0.5) * dLat / h, cy = Math.cos(la), py = Math.sin(la);
            for (int x = 0; x < w; x++) {
                double px = sl[x] * cy, pz = cl[x] * cy;
                float v = 0, amp = 1;
                double f = 11;
                for (int k = 0; k < octaves; k++) {
                    v += amp * noise(px * f + 40, py * f + 40, pz * f + 40);
                    amp *= 0.55f;
                    f *= 2.3;
                }
                float mask = noise(px * 4 + 9, py * 4 + 9, pz * 4 + 9); // hills in some places, plains in others
                rough[y * w + x] = v * (0.25f + 0.75f * Math.max(0, Math.min(1, (mask - 0.42f) * 4)));
            }
        }
        float hill = (float) (0.021 / Math.max(0.0012, step));
        int[] owner = owned ? view.civ.modState.home.owner : null;
        int gx = 0;
        boolean[] ok = null;
        boolean everywhere = false;
        if (placing != null) { // coarser than the picture: a coast is dear to find
            gx = Math.max(1, w / 128);
            boolean coast = placing.map().ground().contains("coast")
                    || (placing.map().ground().contains("home") && PlanetMap.aquaticNeedsCoastCheck(view.civ, placing.map()));
            if (coast) {
                ok = new boolean[(w / gx + 1) * (h / gx + 1)];
                for (int y = 0; y < h; y += gx) for (int x = 0; x < w; x += gx)
                    ok[y / gx * (w / gx + 1) + x / gx] = PlanetMap.groundBlock(view.civ, placing.map(), view.v.renderer, body, PlanetMap.wrap(lon0 + (x + 0.5) * step), lat0 + (y + 0.5) * dLat / h) == null;
            }
            everywhere = !coast;
        }
        boolean[] fits = new boolean[3];
        if (everywhere) for (int z = 0; z < 3; z++) for (String g : placing.map().ground())
            fits[z] |= g.equals("ocean") && z == Civ.Z_OCEAN || g.equals("land") && z == Civ.Z_LAND || g.equals("rock") && z == Civ.Z_ROCK || g.equals("home") && PlanetMap.fitsHomeZone(view.civ, placing.map(), z);
        for (int y = 0; y < h; y++) {
            double la = lat0 + (y + 0.5) * dLat / h;
            for (int x = 0; x < w; x++) {
                int i = y * w + x, col = pix[i], z = zones[i], left = x > 0 ? i - 1 : i, up = y > 0 ? i - w : i;
                float slope = (rough[i] - rough[left] + rough[i] - rough[up]) * hill;
                if (z == Civ.Z_OCEAN) col = shade(col, 0.93f + 0.09f * rough[i] + 0.12f * slope);
                else col = shade(col, Math.max(0.66f, Math.min(1.3f, 0.94f + 0.05f * rough[i] + (z == Civ.Z_ROCK ? 1.1f : 0.6f) * slope)));
                if (z != zones[left] && (z == Civ.Z_OCEAN) != (zones[left] == Civ.Z_OCEAN) || z != zones[up] && (z == Civ.Z_OCEAN) != (zones[up] == Civ.Z_OCEAN))
                    col = blend(col, 0xF4EFD8, 0.35f);
                if (lines) {
                    int r = regions[i], a = regions[left], b = regions[up];
                    int who = owner == null ? -1 : owner[r];
                    if (who >= 0) col = blend(col, color(who), 0.2f);
                    boolean edge = r != a || r != b;
                    if (edge) {
                        boolean strong = owner != null && (owner[r] != owner[a] || owner[r] != owner[b]);
                        int by = strong ? color(Math.max(who, Math.max(owner[a], owner[b]))) : 0;
                        if (strong) col = blend(col, by, 0.85f);
                        else col = blend(col, 0x101018, r == region || a == region || b == region ? 0.0f : 0.22f);
                    }
                    if (r == region) col = edge ? 0xFFFFFFFF : blend(col, 0xFFFFFF, 0.12f);
                }
                if (placing != null) {
                    boolean good = (everywhere ? fits[z] : ok[y / gx * (w / gx + 1) + x / gx]) && Math.abs(la) <= PlanetMap.POLE;
                    if (good && owner != null) good = owner[regions[i]] == 0 || placing.map().settlement() && owner[regions[i]] < 0;
                    if (!good) col = blend(col, 0x0A0C16, 0.52f);
                }
                out[i] = col;
            }
        }
        Ground g = old == null ? new Ground() : old;
        if (g.bmp != null) g.bmp.recycle();
        g.bmp = Bitmap.createBitmap(out, w, h, Bitmap.Config.ARGB_8888);
        g.lon0 = lon0;
        g.dLon = dLon;
        g.lat0 = lat0;
        g.dLat = dLat;
        g.key = key;
        return g;
    }

    static final int MINE = 0xFFF2D06B;
    private int color(int who) {
        if (who <= 0) return MINE;
        var all = view.civ.modState.home.countries;
        return who <= all.size() ? all.get(who - 1).color : MINE;
    }

    /** its pictures take room: they go when it closes */
    void close() {
        if (world != null && world.bmp != null) world.bmp.recycle();
        if (sharp != null && sharp.bmp != null) sharp.bmp.recycle();
        world = sharp = null;
        pix = new int[0];
        zones = new byte[0];
        rough = new float[0];
        regions = new short[0];
        out = new int[0];
        placing = null;
        moving = null;
        confirmDemolish = false;
        globe = false;
    }

    // ---- drawing ----
    int act(Runnable r) {
        acts.add(r);
        return FIRST + acts.size() - 1;
    }

    void onUi(int id) {
        int i = id - FIRST;
        if (i >= 0 && i < acts.size()) acts.get(i).run();
    }

    void draw(Canvas c, float w, float h) {
        SimView v = view.v;
        cv = c;
        W = w;
        H = h;
        dp = v.dp;
        acts.clear();
        if (!ready()) {
            view.overlay = CivView.O_NONE;
            return;
        }
        if (ppr == 0) ppr = least() * (Homeland.on(view.civ) ? 3.2 : 1.6);
        keep();
        v.btn(0, 4, 0, null, false, 0, 0, w, h);
        if (globe) {
            globe(c);
            return;
        }
        globeAt = 0;
        Paint p = v.paint;
        p.setShader(null);
        p.setStyle(Paint.Style.FILL);
        p.setColor(0xFF05070F);
        c.drawRect(0, 0, w, h, p);
        ground(c);
        int first = v.uiN;
        things(c);
        if (placing != null) ghost(c);
        for (int i = first; i < v.uiN; i++) view.drawButton(c, v.ui.get(i));
        first = v.uiN;
        if (Homeland.on(view.civ) && view.civ.modState.home.place.equals(place)) view.home.draw(c, w, h);
        else {
            header(c);
            card(c);
        }
        for (int i = first; i < v.uiN; i++) if (v.ui.get(i).label != null || v.ui.get(i).icon != 0) view.drawButton(c, v.ui.get(i));
        if (v.controls.mode == Controls.PAD && view.overlay == CivView.O_MAP && !v.pad.focused) cross(c, W / 2, H / 2);
    }

    /** the map behind the pages, still */
    void backdrop(Canvas c, float w, float h) {
        if (ppr == 0 || !ready()) return;
        W = w;
        H = h;
        dp = view.v.dp;
        keep();
        ground(c);
        things(c);
    }

    private void cross(Canvas c, float x, float y) {
        Paint p = view.v.paint;
        p.setStyle(Paint.Style.STROKE);
        for (int i = 0; i < 2; i++) {
            p.setStrokeWidth((i == 0 ? 4 : 1.8f) * dp);
            p.setColor(i == 0 ? 0xAA000000 : 0xFFFFFFFF);
            c.drawCircle(x, y, 11 * dp, p);
            c.drawLine(x - 18 * dp, y, x - 6 * dp, y, p);
            c.drawLine(x + 6 * dp, y, x + 18 * dp, y, p);
            c.drawLine(x, y - 18 * dp, x, y - 6 * dp, p);
            c.drawLine(x, y + 6 * dp, x, y + 18 * dp, p);
        }
        p.setStyle(Paint.Style.FILL);
    }

    /** how large a thing of size 1 is drawn: it grows as you come closer, but slower than the ground */
    private float unit() { return (float) (5.6f * dp * Math.pow(ppr / least(), 0.62)); }

    private int ageNow() { return Homeland.on(view.civ) ? view.civ.modState.home.age : 7; }

    private void things(Canvas c) {
        Civ civ = view.civ;
        float u = unit();
        List<ModCivState.Placed> all = new ArrayList<>(PlanetMap.placed(civ, place));
        all.sort((a, b) -> Double.compare(a.lat, b.lat));
        boolean owned = Homeland.on(civ) && civ.modState.home.place.equals(place);
        if (owned && civ.modState.home.owner.length == PlanetMap.REGIONS && ppr > least() * 1.5) deposits(c, civ.modState.home.deposits);
        else if (placing != null && placing.map().needs() != null) deposits(c, map.deposit);
        for (ModCivState.Placed p : all) {
            BuildingDef d = PlanetMap.def(p.type);
            float x = x(p.lon), y = y(p.lat);
            if (d == null || d.map() == null || x < -60 * dp || x > W + 60 * dp || y < -60 * dp || y > H + 60 * dp) continue;
            boolean lost = owned && p.region < civ.modState.home.owner.length && civ.modState.home.owner[p.region] != 0;
            float s = u * (float) d.map().size(), alpha = lost ? 0.45f : 0.45f + 0.55f * (float) p.state;
            if (p == moving) {
                alpha *= 0.45f;
                ring(c, x, y, s * 1.7f + 5 * dp, 0xFFF2C14E);
            } else if (p == chosen) ring(c, x, y, s * 1.7f + 5 * dp, 0xFFFFFFFF);
            thing(c, d, p, x, y, s, 0, alpha);
            if (p.state < 1) bar(c, x, y + 0.6f * s + 4 * dp, 1.8f * s, (float) p.state);
        }
        if (owned) names(c, all);
        natives(c, u);
        if (owned) tribes(c, u);
    }

    /** a placed thing as it looks from the side: the mod's icon if it has one, or its shape */
    void thing(Canvas c, BuildingDef d, ModCivState.Placed p, float x, float y, float s, float night, float alpha) {
        if (d.map().settlement()) {
            MapGlyphs.settlement(c, view.v.paint, x, y, s * 1.15f, p.level, ageNow(), night, alpha, (int) (p.lon * 1000));
            return;
        }
        var art = CivView.art();
        if (art != null && s > 7 * dp && night < 0.3f && art.drawIcon(c, d.id(), null, x - s, y - 1.7f * s, x + s, y + 0.3f * s, (int) (255 * alpha))) return;
        MapGlyphs.draw(c, view.v.paint, d.map().shape(), x, y, s * 0.8f, ageNow(), night, alpha);
    }

    private void ring(Canvas c, float x, float y, float r, int color) {
        Paint p = view.v.paint;
        p.setStyle(Paint.Style.STROKE);
        p.setStrokeWidth(2 * dp);
        p.setColor(color);
        c.drawCircle(x, y - r * 0.3f, r, p);
        p.setStyle(Paint.Style.FILL);
    }

    private void bar(Canvas c, float x, float y, float w, float k) {
        Paint p = view.v.paint;
        p.setColor(0xAA0B1020);
        c.drawRect(x - w / 2, y, x + w / 2, y + 3 * dp, p);
        p.setColor(0xFFF2C14E);
        c.drawRect(x - w / 2, y, x - w / 2 + w * k, y + 3 * dp, p);
    }

    private static final HashMap<String, Integer> DEPOSIT = new HashMap<>();
    static {
        int[] col = {0xB07A4A, 0x5AB4E0, 0x7CC24A, 0xC98A5A, 0xB4B4B4, 0xD07A3C, 0xD8DCE4, 0x8A5A4A, 0xF0C83C, 0x9A6A3A, 0x2A2A30, 0x3A3048};
        for (int i = 0; i < col.length; i++) DEPOSIT.put(net.notaglitch.solarsim.api.registry.MapRules.DEPOSITS.get(i), col[i]);
    }
    /** what each deposit is good for has to be known first: it shows once anything here could use it */
    private void deposits(Canvas c, String[] all) {
        Paint p = view.v.paint;
        java.util.HashSet<String> known = new java.util.HashSet<>(List.of("game", "fish", "fertile"));
        for (BuildingDef d : ModBuildings.definitions()) if (d.map() != null && d.map().needs() != null && (d.requiredTech() == null || ModGameplay.unlocked(view.civ, d.requiredTech()))) known.add(d.map().needs());
        String want = placing == null ? null : placing.map().needs();
        for (int i = 0; i < all.length; i++) {
            String d = all[i];
            if (d == null || !known.contains(d)) continue;
            float x = x(map.lon[i]), y = y(map.lat[i]), r = (d.equals(want) ? 7 : 4.5f) * dp;
            if (x < -r || x > W + r || y < -r || y > H + r) continue;
            p.setColor(d.equals(want) ? 0xFFFFFFFF : 0xB0101420);
            c.drawCircle(x, y, r + 1.4f * dp, p);
            p.setColor(0xFF000000 | DEPOSIT.get(d));
            c.drawCircle(x, y, r, p);
            if (ppr > least() * 3.2 || d.equals(want)) label(c, PlanetMap.depositName(d), x, y + r + 10 * dp, 9.5f, 0xE6FFFFFF, false);
        }
    }

    private void names(Canvas c, List<ModCivState.Placed> all) {
        HomeState h = view.civ.modState.home;
        for (ModCivState.Placed p : all) if (!p.name.isEmpty()) {
            float x = x(p.lon), y = y(p.lat);
            if (x > -80 * dp && x < W + 80 * dp && y > 0 && y < H + 20 * dp) label(c, p.name, x, y + unit() * 1.5f + 11 * dp, 11, 0xFFFFFFFF, true);
        }
        for (int k = 0; k < h.countries.size(); k++) { // a country's name lies in the middle of its land
            HomeState.Country n = h.countries.get(k);
            if (n.gone) continue;
            double sx = 0, sy = 0, sz = 0;
            for (int i = 0; i < h.owner.length; i++) if (h.owner[i] == k + 1) {
                sx += Math.sin(map.lon[i]) * Math.cos(map.lat[i]);
                sy += Math.sin(map.lat[i]);
                sz += Math.cos(map.lon[i]) * Math.cos(map.lat[i]);
            }
            float x = x(PlanetMap.wrap(Math.atan2(sx, sz))), y = y(Math.atan2(sy, Math.hypot(sx, sz)));
            if (x < -90 * dp || x > W + 90 * dp || y < 0 || y > H) continue;
            MapGlyphs.settlement(c, view.v.paint, x, y - 4 * dp, unit() * 1.05f, Math.min(5, 1 + h.age / 2), h.age, 0, 1, n.name.hashCode() & 0xFFF);
            label(c, n.name + (n.war ? " · at war" : ""), x, y + unit() * 1.4f + 10 * dp, 11.5f, n.war ? 0xFFFF8A80 : blend(n.color, 0xFFFFFF, 0.45f), true);
        }
    }

    private void natives(Canvas c, float u) {
        Natives.People n = Natives.at(view.civ, view.v.currentSystem.index, body.name);
        if (n == null || !n.met) return;
        folk(c, u, view.nativeSites(body, n, 3 + 2 * n.stage()), n.stage());
    }

    private void folk(Canvas c, float u, float[] at, int stage) {
        for (int i = 0; i < at.length / 2; i++) {
            float fx = x(at[2 * i]), fy = y(at[2 * i + 1]);
            if (fx < -40 * dp || fx > W + 40 * dp || fy < -40 * dp || fy > H + 40 * dp) continue;
            MapGlyphs.settlement(c, view.v.paint, fx, fy, u, Math.min(5, 1 + stage / 2 + (i == 0 ? 1 : 0)), stage, 0, 1, i * 37);
        }
    }

    /** the tribes of the homeworld you have met: they look just like the native peoples of other worlds */
    private void tribes(Canvas c, float u) {
        HomeState h = view.civ.modState.home;
        for (HomeState.Tribe t : h.tribes) {
            if (!t.met || t.seat >= map.next.length) continue;
            folk(c, u, view.tribeSites(body, map, h, t), Homeland.stageOf(h, t));
            float x = x(map.lon[t.seat]), y = y(map.lat[t.seat]);
            if (x > -80 * dp && x < W + 80 * dp && y > 0 && y < H + 20 * dp) label(c, "The " + t.name, x, y + u * 1.5f + 11 * dp, 11, CivView.nativeColor(t.status), true);
        }
    }

    /** the tribe whose settlement is there, or null */
    private HomeState.Tribe tribeNear(float x, float y) {
        if (!Homeland.on(view.civ) || !view.civ.modState.home.place.equals(place)) return null;
        HomeState h = view.civ.modState.home;
        HomeState.Tribe near = null;
        float best = 18 * dp;
        for (HomeState.Tribe t : h.tribes) if (t.met) {
            float[] at = view.tribeSites(body, map, h, t);
            for (int i = 0; i < at.length / 2; i++) {
                float d = (float) Math.hypot(x(at[2 * i]) - x, y(at[2 * i + 1]) - unit() * 0.5f - y);
                if (d < best) {
                    best = d;
                    near = t;
                }
            }
        }
        return near;
    }

    void label(Canvas c, String s, float x, float y, float size, int color, boolean bold) {
        Paint t = view.v.text;
        t.setTextAlign(Paint.Align.CENTER);
        t.setFakeBoldText(bold);
        t.setTextSize(size * dp);
        t.setColor(0xC0000000);
        c.drawText(s, x + dp, y + dp, t);
        t.setColor(color);
        c.drawText(s, x, y, t);
        t.setFakeBoldText(false);
    }

    private void ghost(Canvas c) {
        if (view.v.controls.mode == Controls.PAD && !view.v.pad.focused) {
            atLon = lonAt(W / 2);
            atLat = latAt(H / 2);
        }
        if (Double.isNaN(atLon)) return;
        ModCivState.Placed p = new ModCivState.Placed();
        p.lon = atLon;
        boolean good = why() == null;
        float s = unit() * (float) placing.map().size(), x = x(atLon), y = y(atLat);
        ring(c, x, y, s * 1.6f + 6 * dp, good ? 0xFF7CE38B : 0xFFFF6B5E);
        thing(c, placing, p, x, y, s, 0, good ? 0.95f : 0.5f);
    }

    /** the host has told how things are: what was tapped is a new object now, or gone */
    void refresh() {
        if (chosen == null) return;
        ModCivState.Placed was = chosen;
        chosen = null;
        for (ModCivState.Placed p : PlanetMap.placed(view.civ, place)) if (p.type.equals(was.type) && p.lon == was.lon && p.lat == was.lat) chosen = p;
    }

    /** why what is being placed can't stand at the chosen spot */
    String why() {
        if (placing == null) return "Nothing chosen";
        String no = moving != null
                ? ModBuildings.moveBlock(view.civ, placing, place, moving)
                : ModBuildings.mapBlock(view.civ, placing, place);
        if (no != null) return no;
        return Double.isNaN(atLon) ? "Pick a place on the map" : map.block(view.civ, placing, place, view.v.renderer, body, atLon, atLat, moving);
    }

    void startPlacing(BuildingDef d) {
        placing = d;
        moving = null;
        chosen = null;
        confirmDemolish = false;
        region = -1;
        atLon = Double.NaN;
        view.overlay = CivView.O_MAP;
    }

    void startMoving(ModCivState.Placed p) {
        if (p == null) return;
        BuildingDef d = PlanetMap.def(p.type);
        if (d == null || d.map() == null) return;
        String no = ModBuildings.moveBlock(view.civ, d, place, p);
        if (no != null) {
            view.v.toast(no);
            return;
        }
        moving = p;
        placing = d;
        chosen = null;
        confirmDemolish = false;
        region = -1;
        atLon = Double.NaN;
        view.overlay = CivView.O_MAP;
    }

    void demolishChosen() {
        if (chosen == null) return;
        BuildingDef d = PlanetMap.def(chosen.type);
        if (d == null || d.map() == null) return;
        String label = d.map().settlement() && !chosen.name.isEmpty() ? chosen.name : Ages.word(d);
        String err = view.demolishBuilding(d, place, chosen);
        if (err == null) {
            chosen = null;
            confirmDemolish = false;
            view.v.toast((d.map().settlement() ? "Abandoned " : "Demolished ") + label);
        } else {
            confirmDemolish = false;
            view.v.toast(err);
        }
    }

    void build() {
        if (placing == null) return;
        String no = why();
        if (no == null) {
            if (moving != null) {
                String label = placing.map().settlement() && !moving.name.isEmpty() ? moving.name : Ages.word(placing);
                String err = view.moveBuilding(placing, place, body, moving, atLon, atLat);
                if (err == null) {
                    view.v.toast("Moved " + label);
                    moving = null;
                    placing = null;
                    atLon = Double.NaN;
                    return;
                }
                no = err;
            } else {
                String err = view.placeBuilding(placing, place, body, atLon, atLat);
                if (err == null) {
                    view.v.toast(Ages.word(placing) + (placing.map().settlement() ? " founded" : " begun"));
                    if (placing.map().settlement() || ModBuildings.mapBlock(view.civ, placing, place) != null) placing = null;
                    atLon = Double.NaN;
                    return;
                }
                no = err;
            }
        }
        view.v.toast(no);
    }

    /** goes to the nearest place that will do */
    void find() {
        if (placing == null) return;
        double l = Double.isNaN(atLon) ? lon : atLon, a = Double.isNaN(atLon) ? lat : atLat;
        List<ModCivState.Placed> towns = Homeland.on(view.civ) ? Homeland.settlements(view.civ) : List.of();
        if (Double.isNaN(atLon) && !towns.isEmpty()) {
            l = towns.get(0).lon;
            a = towns.get(0).lat;
        }
        double[] s = map.findSpot(view.civ, placing, place, view.v.renderer, body, l, a, Math.PI, moving);
        if (s == null) {
            view.v.toast("There is no place for it");
            return;
        }
        atLon = s[0];
        atLat = s[1];
        show(s[0], s[1], 0);
    }

    // ---- touch ----
    private float lastX, lastY, downX, downY, span;
    private boolean dragging, pinch;
    private int pressed = -1;

    boolean touch(MotionEvent e) {
        SimView v = view.v;
        float x = e.getX(), y = e.getY();
        switch (e.getActionMasked()) {
            case MotionEvent.ACTION_DOWN: {
                lastX = downX = x;
                lastY = downY = y;
                dragging = pinch = false;
                SimView.Btn b = v.hitUi(x, y);
                pressed = b == null || b.id == 0 && b.r.width() >= W ? -1 : b.id;
                v.activeButton = pressed;
                return true;
            }
            case MotionEvent.ACTION_POINTER_DOWN:
                if (e.getPointerCount() >= 2) {
                    span = (float) Math.hypot(e.getX(0) - e.getX(1), e.getY(0) - e.getY(1));
                    pinch = true;
                    pressed = -1;
                    v.activeButton = -1;
                }
                return true;
            case MotionEvent.ACTION_MOVE:
                if (e.getPointerCount() >= 2) {
                    float s = (float) Math.hypot(e.getX(0) - e.getX(1), e.getY(0) - e.getY(1));
                    if (span > 4 && s > 4) zoomAt(s / span, (e.getX(0) + e.getX(1)) / 2, (e.getY(0) + e.getY(1)) / 2);
                    span = s;
                    pinch = true;
                } else if (!pinch && pressed == -1) {
                    if (dragging || Math.hypot(x - downX, y - downY) > 8 * dp) {
                        dragging = true;
                        pan(lastX - x, lastY - y);
                    }
                }
                lastX = x;
                lastY = y;
                return true;
            case MotionEvent.ACTION_POINTER_UP:
                lastX = x;
                lastY = y;
                return true;
            case MotionEvent.ACTION_UP: {
                SimView.Btn b = v.hitUi(x, y);
                int id = b == null || b.id == 0 && b.r.width() >= W ? -1 : b.id;
                if (!dragging && !pinch && id == pressed) {
                    if (id == -1) tap(x, y);
                    else if (id != 0 && !b.off) view.onUi(id);
                }
                pressed = -1;
                v.activeButton = -1;
                return true;
            }
            default:
                pressed = -1;
                v.activeButton = -1;
                return true;
        }
    }

    void tap(float x, float y) {
        if (globe) {
            globe = false;
            return;
        }
        if (placing != null) {
            boolean again = !Double.isNaN(atLon) && Math.hypot(x(atLon) - x, y(atLat) - y) < 14 * dp;
            boolean pad = view.v.controls.mode == Controls.PAD;
            if (!again) { // a place already picked stays exactly where it is
                atLon = lonAt(x);
                atLat = latAt(y);
                if (pad && why() != null) { // without a pointer it goes to the nearest place that will do
                    double[] s = map.findSpot(view.civ, placing, place, view.v.renderer, body, atLon, atLat, 0.12, moving);
                    if (s == null) s = map.findSpot(view.civ, placing, place, view.v.renderer, body, atLon, atLat, Math.PI, moving);
                    if (s != null) {
                        atLon = s[0];
                        atLat = s[1];
                        show(s[0], s[1], 0);
                        return;
                    }
                }
                again = pad;
            }
            if (again) build();
            return;
        }
        chosen = null;
        confirmDemolish = false;
        float best = 24 * dp;
        for (ModCivState.Placed p : PlanetMap.placed(view.civ, place)) {
            float d = (float) Math.hypot(x(p.lon) - x, y(p.lat) - unit() * 0.6f - y);
            if (d < best) {
                best = d;
                chosen = p;
            }
        }
        HomeState.Tribe t = chosen == null ? tribeNear(x, y) : null;
        int r = t != null ? t.seat : map.regionAt(lonAt(x), latAt(y));
        region = chosen != null ? -1 : r == region ? -1 : r;
    }

    /** false once there is nothing left to put away */
    boolean onBack() {
        if (globe) globe = false;
        else if (placing != null) { placing = null; moving = null; }
        else if (chosen != null) { chosen = null; confirmDemolish = false; }
        else if (region >= 0) region = -1;
        else return false;
        return true;
    }

    // ---- what is round the map when a mod opened it ----
    private void header(Canvas c) {
        SimView v = view.v;
        Paint p = v.paint;
        p.setColor(0xD90B1020);
        c.drawRect(0, 0, W, 48 * dp, p);
        v.btn(0, 4, 0, null, false, 0, 0, W, 48 * dp);
        v.text.setTextAlign(Paint.Align.LEFT);
        v.text.setFakeBoldText(true);
        v.fitText(body.name, W * 0.4f, 16 * dp);
        v.text.setColor(0xFFFFFFFF);
        c.drawText(body.name, 14 * dp, 30 * dp, v.text);
        v.text.setFakeBoldText(false);
        float x = W - 8 * dp;
        v.btn(act(() -> view.overlay = CivView.O_NONE), 1, Icons.CLOSE, null, false, x - 38 * dp, 5 * dp, x, 43 * dp);
        v.btn(act(() -> zoomAt(1.4f, W / 2, H / 2)), 1, Icons.PLUS, null, false, x - 82 * dp, 5 * dp, x - 44 * dp, 43 * dp);
        v.btn(act(() -> zoomAt(1 / 1.4f, W / 2, H / 2)), 1, Icons.MINUS, null, false, x - 126 * dp, 5 * dp, x - 88 * dp, 43 * dp);
        v.btn(act(() -> globe = true), 1, Icons.PLANET, null, false, x - 170 * dp, 5 * dp, x - 132 * dp, 43 * dp);
    }

    /** what can be built, what is being placed, or what was tapped */
    private void card(Canvas c) {
        if (placing != null) {
            placingCard(c, 0, W);
            return;
        }
        if (chosen != null || region >= 0) {
            infoCard(c, 0, W);
            return;
        }
        ArrayList<BuildingDef> can = new ArrayList<>();
        for (BuildingDef d : ModBuildings.definitions()) if (d.map() != null && d.map().age() == null && !Ages.locked(view.civ, d.id().namespace())) can.add(d);
        if (can.isEmpty()) return;
        float w = Math.min(150 * dp, (W - 16 * dp) / Math.max(1, Math.min(can.size(), 5)) - 6 * dp), x = 8 * dp, y = H - 46 * dp;
        for (BuildingDef d : can) {
            if (x + w > W) break;
            String no = ModBuildings.mapBlock(view.civ, d, place);
            SimView.Btn b = view.v.btn(act(() -> {
                String why = ModBuildings.mapBlock(view.civ, d, place);
                if (why == null) startPlacing(d);
                else view.v.toast(Ages.word(d) + ": " + why);
            }), 2, Icons.PLUS, Ages.word(d), false, x, y, x + w, y + 38 * dp);
            b.on = no == null;
            x += w + 6 * dp;
        }
    }

    /** the card for placing between two edges: what it is, what it costs, and why it can't stand here */
    float placingCard(Canvas c, float l, float r) {
        SimView v = view.v;
        float h = 76 * dp, w = Math.min(r - l - 16 * dp, 640 * dp), x0 = (l + r - w) / 2, y0 = H - h - 8 * dp;
        RectF box = new RectF(x0, y0, x0 + w, y0 + h);
        v.panel(c, box, 14 * dp, 0xF20D1326);
        v.btn(0, 4, 0, null, false, box.left, box.top, box.right, box.bottom);
        String no = why();
        float bw = Math.min(96 * dp, w * 0.24f), tw = w - 28 * dp - 2 * bw - 60 * dp;
        String title = moving != null
                ? "Move " + (placing.map().settlement() && !moving.name.isEmpty() ? moving.name : Ages.word(placing))
                : Ages.word(placing);
        String costText = moving != null
                ? "Free · pick a new spot on the map"
                : Homeland.costs(view.civ, placing.buildCosts(), Homeland.costScale(view.civ, placing));
        String hintText = no == null
                ? (moving != null ? "Tap again or press Move" : "Tap again or press Build")
                : no;
        line(c, title, x0 + 14 * dp, y0 + 23 * dp, tw, 14, 0xFFFFFFFF, true);
        line(c, costText, x0 + 14 * dp, y0 + 42 * dp, tw, 11, 0xFFB9C2D6, false);
        line(c, hintText, x0 + 14 * dp, y0 + 61 * dp, tw, 11.5f, no == null ? 0xFF7CE38B : 0xFFFFCA80, false);
        float x = box.right - 10 * dp, y = y0 + 20 * dp;
        v.btn(act(() -> { placing = null; moving = null; }), 1, Icons.CLOSE, null, false, x - 36 * dp, y, x, y + 36 * dp);
        x -= 42 * dp;
        SimView.Btn b = v.btn(act(this::build), 2, 0, moving != null ? "Move" : "Build", true, x - bw, y, x, y + 36 * dp);
        b.icon = -1;
        b.off = no != null;
        x -= bw + 6 * dp;
        v.btn(act(this::find), 2, -1, "Find a spot", false, x - bw, y, x, y + 36 * dp);
        return y0;
    }

    void line(Canvas c, String s, float x, float y, float w, float size, int color, boolean bold) {
        Paint t = view.v.text;
        t.setTextAlign(Paint.Align.LEFT);
        t.setFakeBoldText(bold);
        view.v.fitText(s, w, size * dp);
        t.setColor(color);
        c.save();
        c.clipRect(x, y - size * 1.4f * dp, x + w, y + size * dp);
        c.drawText(s, x, y, t);
        c.restore();
        t.setFakeBoldText(false);
    }

    /** the card for what was tapped: a building or a region */
    void infoCard(Canvas c, float l, float r) {
        SimView v = view.v;
        Civ civ = view.civ;
        boolean hasChosen = chosen != null;
        float h = (hasChosen ? 104 : 76) * dp, w = Math.min(r - l - 16 * dp, (hasChosen ? 640 : 560) * dp);
        float x0 = (l + r - w) / 2, y0 = H - h - 8 * dp;
        RectF box = new RectF(x0, y0, x0 + w, y0 + h);
        v.panel(c, box, 14 * dp, 0xF20D1326);
        v.btn(0, 4, 0, null, false, box.left, box.top, box.right, box.bottom);
        float x = box.right - 10 * dp, y = y0 + (hasChosen ? 10 : 20) * dp, tw = w - 62 * dp;
        v.btn(act(() -> { chosen = null; confirmDemolish = false; region = -1; }), 1, Icons.CLOSE, null, false, x - 34 * dp, y, x, y + 34 * dp);
        String a, b, d;
        String[] dep = map.deposits(civ, place);
        if (hasChosen) {
            BuildingDef f = PlanetMap.def(chosen.type);
            if (f == null) return;
            ModCivState.Placed p = chosen;
            boolean showUpgrade = !f.map().settlement() && f.maxLevel() > p.level;
            if (f.map().settlement()) {
                a = p.name + " · " + Ages.stage(p.level);
                b = "Holds " + Civ.fmt(Homeland.ROOM[Math.min(5, p.level) - 1]) + " people and the land around it";
            } else {
                a = Ages.word(f) + (f.maxLevel() > 1 ? " · level " + p.level : "");
                if (showUpgrade) {
                    String no = ModBuildings.upgradeBlock(civ, f, p);
                    b = (no == null ? "Next level: " : no + ": ") + Homeland.costs(view.civ, f.buildCosts(), p.level + 1);
                } else {
                    b = f.description();
                }
            }
            d = "In " + map.name[p.region] + (p.state < 1 ? String.format(java.util.Locale.US, " · %.0f%% built", p.state * 100) : "");
            line(c, a, x0 + 14 * dp, y0 + 21 * dp, tw, 14, 0xFFFFFFFF, true);
            line(c, b, x0 + 14 * dp, y0 + 39 * dp, tw, 11, 0xCCFFFFFF, false);
            line(c, d, x0 + 14 * dp, y0 + 56 * dp, tw, 11, 0xFFB9C2D6, false);

            float ay = box.bottom - 38 * dp, ah = 30 * dp, gap = 6 * dp;
            float ax0 = x0 + 12 * dp, span = w - 24 * dp;
            int nBtns = showUpgrade ? 3 : 2;
            float bw = (span - gap * (nBtns - 1)) / nBtns;
            float bx = ax0;
            if (showUpgrade) {
                String noUp = ModBuildings.upgradeBlock(civ, f, p);
                SimView.Btn up = v.btn(act(() -> view.upgradeBuilding(f, p)), 2, -1, "Upgrade", false, bx, ay, bx + bw, ay + ah);
                up.off = noUp != null;
                bx += bw + gap;
            }
            String noMove = ModBuildings.moveBlock(civ, f, place, p);
            SimView.Btn mv = v.btn(act(() -> startMoving(p)), 2, -1, "Move", false, bx, ay, bx + bw, ay + ah);
            mv.off = noMove != null;
            bx += bw + gap;
            String noDem = ModBuildings.demolishBlock(civ, f, place, p);
            String demLabel = confirmDemolish ? "Confirm?" : "Demolish";
            SimView.Btn dm = v.btn(act(() -> {
                String whyNot = ModBuildings.demolishBlock(civ, f, place, p);
                if (whyNot != null) {
                    confirmDemolish = false;
                    view.v.toast(whyNot);
                } else if (!confirmDemolish) {
                    confirmDemolish = true;
                } else {
                    demolishChosen();
                }
            }), 2, -1, demLabel, confirmDemolish, bx, ay, bx + bw, ay + ah);
            dm.off = noDem != null && !confirmDemolish;
            return;
        } else {
            a = map.name[region];
            b = PlanetMap.CLIMATES[map.climate[region]] + " " + PlanetMap.GROUNDS[map.zone[region]] + (dep[region] == null ? "" : " with " + PlanetMap.depositName(dep[region]));
            HomeState s = civ.modState.home;
            int who = Homeland.on(civ) && s.owner.length > region ? s.owner[region] : -2;
            d = who == -2 ? "" : who == -1 ? "Nobody holds this land" : who == 0 ? "Yours" : "Held by " + s.countries.get(who - 1).name;
            HomeState.Tribe t = who == -1 ? Homeland.tribeAt(s, region) : null;
            if (t != null && t.met) {
                a = "The " + t.name + " · " + map.name[region];
                d = Homeland.ageName(civ, t) + " · " + Natives.STATUS[t.status] + " · " + Civ.moodName(t.mood).toLowerCase(java.util.Locale.US);
                int i = s.tribes.indexOf(t);
                v.btn(act(() -> view.home.talk(i)), 2, Icons.FLAG, "Talk", false, x - 140 * dp, y, x - 44 * dp, y + 36 * dp);
                tw -= 104 * dp;
            }
        }
        line(c, a, x0 + 14 * dp, y0 + 23 * dp, tw, 14, 0xFFFFFFFF, true);
        line(c, b, x0 + 14 * dp, y0 + 42 * dp, tw, 11, 0xCCFFFFFF, false);
        line(c, d, x0 + 14 * dp, y0 + 61 * dp, tw, 11, 0xFFB9C2D6, false);
    }

    /** the same world as it looks from space */
    private long globeAt;
    private void globe(Canvas c) {
        SimView v = view.v;
        Paint p = v.paint;
        p.setShader(null);
        p.setStyle(Paint.Style.FILL);
        p.setColor(0xFF03040A);
        c.drawRect(0, 0, W, H, p);
        for (int i = 0; i < 160; i++) {
            p.setColor(((int) (60 + 160 * hash(i, 3, 9)) << 24) | 0xFFFFFF);
            c.drawCircle(W * hash(i, 1, 1), H * hash(i, 2, 5), dp * (0.5f + 0.8f * hash(i, 7, 2)), p);
        }
        float R = Math.min(W, H) * 0.4f;
        // it turns slowly, from the side the map was showing
        long now = android.os.SystemClock.uptimeMillis();
        if (globeAt == 0) globeAt = now;
        double turn = -lon + (now - globeAt) * 0.00005;
        view.drawGlobe(c, body, W / 2, H / 2, R, turn);
        placedOn(c, body, W / 2, H / 2, R, (float) turn, view.lightX, view.lightY);
        v.btn(act(() -> globe = false), 2, -1, "Back to the map", false, W / 2 - 80 * dp, H - 48 * dp, W / 2 + 80 * dp, H - 10 * dp);
        view.drawButton(c, v.ui.get(v.uiN - 1));
    }

    /** everything built on a world, standing on its turning disc */
    void placedOn(Canvas c, Body b, float cx, float cy, float R, float rot, float sx, float sy) {
        if (R < 12 * view.v.dp || view.v.currentSystem == null) return;
        dp = view.v.dp;
        HomeState h = Homeland.on(view.civ) ? view.civ.modState.home : null;
        if (h != null && h.place.equals(view.v.currentSystem.index + "|" + b.name)) {
            PlanetMap m = PlanetMap.of(view.v.renderer, b);
            if (m != null) for (HomeState.Tribe t : h.tribes) if (t.met) view.drawNatives(c, b, Homeland.stageOf(h, t), view.tribeSites(b, m, h, t), rot, cx, cy, R, sx, sy);
        }
        for (ModCivState.Placed p : PlanetMap.placed(view.civ, view.v.currentSystem.index + "|" + b.name)) {
            BuildingDef d = PlanetMap.def(p.type);
            double l = p.lon + rot, cl = Math.cos(p.lat), z = Math.cos(l) * cl;
            if (d == null || d.map() == null || z < 0.04) continue;
            float nx = (float) (Math.sin(l) * cl), ny = (float) Math.sin(p.lat);
            float night = Math.max(0, Math.min(1, (-(nx * sx + ny * sy) + 0.1f) * 3)), show = (float) Math.min(1, z * 5);
            float s = R * 0.034f * (float) d.map().size();
            c.save();
            c.translate(cx + nx * R, cy + ny * R);
            double uy = ny - 0.3 * z, len = Math.hypot(nx, uy);
            c.rotate(len < 1e-4 ? 0 : (float) Math.toDegrees(Math.atan2(uy, nx)) + 90);
            c.scale(1, 0.55f + 0.45f * (float) Math.sqrt(Math.max(0, 1 - z * z)));
            thing(c, d, p, 0, 0, s, night, show);
            c.restore();
        }
    }
}
