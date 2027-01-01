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
 * One world to look at and build on: as a globe to turn, or as a flat map. Both are painted by the same code as the world in
 * space, so what is built at a point of the map stands at that point of the world. Before space travel it is the game's main
 * screen; later it opens from any world of yours.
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
    /** the name of the city that was tapped, or null */
    String city;
    /** choosing where a new city goes */
    boolean founding;
    /** shown as a globe; and what the player likes to begin with */
    boolean globe, flat;
    /** how close the globe is: 1 shows all of it */
    double near = 1;
    final Globe ball = new Globe();
    /** the city the player went into */
    final CityView inside;

    private float W, H, dp, top, bottom;
    /** The screen's real edges, which everything but the controls reaches, and its size round the middle of the view. Without a safe area 0, 0, W, H and W, H. */
    private float eL, eT, eR, eB, eW, eH;
    private void size(float w, float h) {
        W = w;
        H = h;
        eL = view.v.edgeL();
        eT = view.v.edgeT();
        eR = view.v.edgeR();
        eB = view.v.edgeB();
        eW = 2 * Math.max(w / 2 - eL, eR - w / 2);
        eH = 2 * Math.max(h / 2 - eT, eB - h / 2);
    }
    private final ArrayList<Runnable> acts = new ArrayList<>();
    private Canvas cv;

    PlanetMapView(CivView view) {
        this.view = view;
        inside = new CityView(view);
    }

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
        founding = false;
        confirmDemolish = false;
        globe = false;
        dive = NO;
        inside.close();
        Homeland.look(m);
        view.openOverlay(CivView.O_MAP);
        v.galaxyOpen = false;
        return true;
    }

    /**
     * What a mod asks for: a world as a globe, a city there ("" for the first that fits, null for none), or a building in it
     * (or null). Nothing changes on the screen if there is no such thing.
     */
    boolean visit(String name, String city, String building) {
        Civ c = view.civ;
        if (c == null || view.v.currentSystem == null) return false;
        if (city == null) return enter(name);
        int sys = view.v.currentSystem.index;
        Civ.Colony home = c.homeColony();
        if (name == null) {
            if (home == null || home.sys != sys) return false;
            name = home.body;
        }
        Body b = view.find(name);
        PlanetMap m = PlanetMap.of(view.v.renderer, b);
        if (m == null) return false;
        List<Object> all = new ArrayList<>(); // settlements before space travel, cities after it
        if (Homeland.on(c)) { if (c.modState.home.place.equals(sys + "|" + name)) all.addAll(Homeland.settlements(c)); }
        else all.addAll(Cities.of(view, c, c.colony(sys, name), b, m));
        java.util.HashSet<Object> has = new java.util.HashSet<>();
        if (building != null) {
            for (ModCivState.Placed s : PlanetMap.placed(c, sys + "|" + name)) if (s.type.equals(building) && !PlanetMap.settles(s.type)) {
                Object near = null;
                double best = 99;
                for (Object o : all) {
                    double r = o instanceof Cities.City k ? PlanetMap.arc(k.lon, k.lat, s.lon, s.lat) : PlanetMap.arc(((ModCivState.Placed) o).lon, ((ModCivState.Placed) o).lat, s.lon, s.lat);
                    if (r < best) { best = r; near = o; }
                }
                has.add(near);
            }
            Civ.Colony k = c.colony(sys, name);
            boolean whole = false; // a mod's building that belongs to the whole world
            if (k != null && !Homeland.on(c)) for (var d : ModBuildings.definitions()) whole |= d.map() == null && d.id().toString().equals(building) && ModBuildings.level(c, d, k) > 0;
            if ((whole || building.startsWith("solarsim:")) && !all.isEmpty()) has.add(all.get(0)); // the colony's own; whether they are there shows in the street
        }
        for (Object o : all) {
            Cities.City k = o instanceof Cities.City x ? x : null;
            ModCivState.Placed s = k == null ? (ModCivState.Placed) o : null;
            if (!city.isEmpty() && !city.equals(k == null ? s.name : k.name) || building != null && !has.contains(o)) continue;
            if (building != null && building.startsWith("solarsim:") && !CityView.stands(c, c.colony(sys, name), building)) return false;
            enter(name);
            show(k == null ? s.lon : k.lon, k == null ? s.lat : k.lat, 0);
            if (k == null) inside.enter(s); else inside.enter(k);
            return building == null || inside.visit(building);
        }
        return false;
    }

    /** the same, the way the player looks at worlds: a globe until they choose the flat map */
    boolean enter(String name) {
        String was = place;
        if (!open(name)) return false;
        globe = !flat;
        if (!place.equals(was)) {
            near = 1;
            if (PlanetMap.placed(view.civ, place).isEmpty()) for (Cities.City k : cities()) if (k.capital || k == cities().get(0)) {
                lon = k.lon;
                lat = k.lat * 0.6;
            }
        }
        return true;
    }

    private void turnTo(boolean ball) {
        globe = ball;
        flat = !ball;
        if (ball) letGo();
        else this.ball.close(); // only what is shown takes room
        keep();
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
    private double least() { return Math.max(eH / Math.PI, eW / (2 * Math.PI)); }
    float x(double l) { return (float) (W / 2 + PlanetMap.east(lon, l) * ppr); }
    float y(double l) { return (float) (H / 2 + (l - lat) * ppr); }
    double lonAt(float x) { return PlanetMap.wrap(lon + (x - W / 2) / ppr); }
    double latAt(float y) { return lat + (y - H / 2) / ppr; }

    /** the globe's radius: all of it is seen between the bars at first */
    private double radius() { return Math.max(40 * dp, Math.min(W, H) * 0.4) * near * rush(); }
    /** how close the view is, 1 to 14, whichever way the world is shown */
    private double closeness() { return globe ? near : ppr / least(); }

    /** results of spot() and under() */
    private float sx, sy, facing;
    private double uLon, uLat;

    /** where a place is on the screen; false when it can't be seen, or is too far beside the screen */
    private boolean spot(double lo, double la, float beside) {
        if (globe) {
            ball.at(lo, la);
            facing = (float) ball.z;
            sx = (float) (W / 2 + ball.x * radius());
            sy = (float) (H / 2 + ball.y * radius());
            if (facing < 0.1f) return false;
        } else {
            facing = 1;
            sx = x(lo);
            sy = y(la);
        }
        return sx > eL - beside && sx < eR + beside && sy > eT - beside && sy < eB + beside;
    }

    /** things fade as the globe carries them round its edge */
    private float show() { return Math.max(0, Math.min(1, (facing - 0.1f) * 5)); }

    /** the place under a point of the screen; false in the sky beside the globe */
    private boolean under(float x, float y) {
        if (globe) {
            if (!ball.under((x - W / 2) / radius(), (y - H / 2) / radius())) return false;
            uLon = ball.lon;
            uLat = ball.lat;
        } else {
            uLon = lonAt(x);
            uLat = latAt(y);
        }
        return true;
    }

    private void keep() {
        if (globe) {
            near = Math.max(1, Math.min(9, near));
            lat = Math.max(-1.35, Math.min(1.35, lat));
            lon = PlanetMap.wrap(lon);
            ball.look(lon, lat);
            return;
        }
        if (W <= 0 || H <= 0 || ppr <= 0) return; // not drawn yet
        ppr = Math.max(least(), Math.min(least() * 14, ppr));
        double half = eH / 2 / ppr;
        lat = Math.max(-Math.PI / 2 + half, Math.min(Math.PI / 2 - half, lat));
        lon = PlanetMap.wrap(lon);
    }

    void pan(double dx, double dy) {
        if (dive != NO) return;
        if (inside.open) {
            inside.pan(dx, dy);
            return;
        }
        if (globe) {
            if (W <= 0) return;
            lon += dx / radius() / Math.max(0.35, Math.cos(lat));
            lat += dy / radius();
            keep();
            return;
        }
        if (ppr <= 0) return;
        lon += dx / ppr;
        lat += dy / ppr;
        keep();
    }

    /** how far the player has gone on coming closer when the map can't show more */
    private float further;

    // ---- the dive: the world rushes closer, clouds sweep past, and the street is there; and the same way back ----
    /** seconds one way takes; 0 changes at once (tests) */
    static float diving = 1.1f;
    private static final int NO = 0, IN = 1, OUT = 2;
    private int dive;
    /** 0 to 1; the change happens in the middle, behind the clouds */
    private float dived;
    private long diveAt;
    private double fromLon, fromLat, toLon, toLat;
    private Cities.City intoCity;
    private ModCivState.Placed intoTown;

    void goIn(Cities.City k) { dive(IN, k, null, k.lon, k.lat); }
    void goIn(ModCivState.Placed s) { dive(IN, null, s, s.lon, s.lat); }
    /** back from the streets to the world */
    void leave() { if (inside.open) dive(OUT, null, null, toLon, toLat); }
    boolean dives() { return dive != NO; }

    private void dive(int way, Cities.City k, ModCivState.Placed s, double lo, double la) {
        if (dive != NO) return;
        dive = way;
        dived = 0;
        diveAt = android.os.SystemClock.uptimeMillis();
        intoCity = k;
        intoTown = s;
        fromLon = lon;
        fromLat = lat;
        toLon = lo;
        toLat = la;
        further = 0;
        if (diving <= 0 || view.v.reduceMotion) {
            arrived();
            dive = NO;
        }
    }

    private void arrived() {
        if (dive == IN) {
            city = null;
            chosen = null;
            region = -1;
            letGo();
            ball.close();
            if (intoCity != null) inside.enter(intoCity);
            else inside.enter(intoTown);
        } else {
            inside.close();
            near = Math.min(near, 5);
            show(toLon, toLat, 0);
        }
        intoCity = null;
        intoTown = null;
    }

    private void fall() {
        if (dive == NO) return;
        long now = android.os.SystemClock.uptimeMillis();
        if (inside.open && inside.loading) { // it waits behind the clouds until the street is painted
            diveAt = now;
            return;
        }
        float was = dived;
        dived = Math.min(1, dived + Math.min(0.05f, (now - diveAt) / 1000f) / Math.max(0.01f, diving)); // a slow frame doesn't skip any of it
        diveAt = now;
        if (was < 0.5f && dived >= 0.5f) arrived();
        if (dive == IN && dived < 0.5f) {
            double t = dived * 2, k = t * t * (3 - 2 * t);
            show(fromLon + PlanetMap.east(fromLon, toLon) * k, fromLat + (toLat - fromLat) * k, 0);
        }
        if (dived >= 1) dive = NO;
    }

    /** how much larger than usual everything is during it: before the clouds it grows, after them it settles */
    private float rush() {
        if (dive == NO) return 1;
        float t = Math.abs(dived * 2 - 1); // 1 at both ends, 0 behind the clouds
        boolean world = dive == IN == dived < 0.5f;
        return world ? 1 + 2.2f * (1 - t) * (1 - t) : 1 - 0.3f * (1 - t) * (1 - t);
    }

    private final android.graphics.Path cloud = new android.graphics.Path();

    private void clouds(Canvas c) {
        if (dive == NO) return;
        float t = dive == IN ? dived : 1 - dived, thick = Math.max(0, Math.min(1, 1.9f - 4.6f * Math.abs(t - 0.5f)));
        Paint p = view.v.paint;
        p.setShader(null);
        p.setStyle(Paint.Style.FILL);
        int[] of = inside.airOf(body, owned() ? view.civ.aquatic() : view.waterCities(body) && view.civ.aquatic());
        if (of[1] != 0) for (int i = 0; i < 22; i++) { // they come from the middle and go by
            float at = (t * 1.5f + hash(i, 3, 1)) % 1, a = i * 2.4f, far = at * at * 0.85f * (eW + eH) / 2, r = Math.min(W, H) * (0.06f + 0.4f * at);
            float x = W / 2 + (float) Math.cos(a) * far, y = H / 2 + (float) Math.sin(a) * far, show = Math.min(1, Math.min(t, 1 - t) * 6) * Math.min(1, at * 3);
            p.setColor((int) (105 * show) << 24 | of[1]);
            cloud.reset();
            for (int j = -1; j <= 1; j++) {
                to.set(x + j * r * 0.7f - r, y - r * (j == 0 ? 0.62f : 0.42f), x + j * r * 0.7f + r, y + r * 0.4f);
                cloud.addOval(to, android.graphics.Path.Direction.CW);
            }
            c.drawPath(cloud, p);
        }
        p.setColor((int) (255 * thick * thick * (3 - 2 * thick)) << 24 | of[0]);
        c.drawRect(eL, eT, eR, eB, p);
    }

    /** as close as it gets to a city: then into it */
    private boolean arrive(float f, float fx, float fy) {
        boolean most = globe ? near >= 8.99 : ppr >= least() * 13.99;
        if (!most || f < 1 || founding || placing != null) {
            further = 0;
            return false;
        }
        further += f - 1;
        if (further < 0.3f) return false;
        further = 0;
        float best = 90 * dp;
        Cities.City to = null;
        for (Cities.City k : cities()) if (spot(k.lon, k.lat, 0) && Math.hypot(sx - fx, sy - fy) < best) {
            best = (float) Math.hypot(sx - fx, sy - fy);
            to = k;
        }
        ModCivState.Placed at = null;
        if (owned()) for (ModCivState.Placed s : Homeland.settlements(view.civ)) if (spot(s.lon, s.lat, 0) && Math.hypot(sx - fx, sy - fy) < best) {
            best = (float) Math.hypot(sx - fx, sy - fy);
            at = s;
        }
        if (at != null) goIn(at);
        else if (to != null) goIn(to);
        return at != null || to != null;
    }

    void zoomAt(float f, float fx, float fy) {
        if (dive != NO) return;
        if (inside.open) {
            inside.zoomAt(f, fx, fy);
            return;
        }
        if (W > 0 && arrive(f, fx, fy)) return;
        if (globe) { // what is under the finger stays there, as far as a ball lets it
            if (W <= 0) return;
            boolean on = under(fx, fy);
            double l = uLon, a = uLat;
            near *= f;
            keep();
            if (on && under(fx, fy)) {
                lon += PlanetMap.east(uLon, l);
                lat += a - uLat;
                keep();
            }
            return;
        }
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
        k = k * 31 + (founding ? 1 : 0);
        k = k * 31 + (moving == null ? 0 : System.identityHashCode(moving));
        if (h != null && h.place.equals(place)) k = k * 31 + java.util.Arrays.hashCode(h.owner);
        else if (land != null) k = k * 31 + java.util.Arrays.hashCode(land.owner);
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
            double padX = Math.min(0.12, (2 * Math.PI * ppr / eW - 1) / 2), wide = eW * (1 + 2 * padX) / ppr;
            double t = Math.max(-Math.PI / 2, lat - eH * 0.6 / ppr), b = Math.min(Math.PI / 2, lat + eH * 0.6 / ppr);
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
        double padX = Math.min(0.12, (2 * Math.PI * ppr / eW - 1) / 2), wide = eW * (1 + 2 * padX) / ppr;
        double t = Math.max(-Math.PI / 2, lat - eH * 0.6 / ppr), b = Math.min(Math.PI / 2, lat + eH * 0.6 / ppr);
        double effC = effCoarse(wide, b - t);
        return covers() && Math.abs(sharp.dLon * ppr / sharp.bmp.getWidth() / effC - 1) < 0.03;
    }

    private boolean covers() {
        boolean fullLon = sharp.dLon >= 2 * Math.PI - 1e-5;
        double off = PlanetMap.east(sharp.lon0 + sharp.dLon / 2, lon);
        return (fullLon || Math.abs(off) + eW / 2 / ppr <= sharp.dLon / 2 + 1e-6)
                && lat - eH / 2 / ppr >= sharp.lat0 - 1e-6
                && lat + eH / 2 / ppr <= sharp.lat0 + sharp.dLat + 1e-6;
    }

    private final Paint smooth = new Paint(Paint.FILTER_BITMAP_FLAG);
    private final RectF to = new RectF();

    private void lay(Canvas c, Ground g) {
        float w = (float) (g.dLon * ppr), t = y(g.lat0), h = (float) (g.dLat * ppr), round = (float) (2 * Math.PI * ppr);
        float l = (float) (W / 2 + PlanetMap.east(lon, g.lon0 + g.dLon / 2) * ppr) - w / 2;
        for (float x = l - round; x < eR; x += round) {
            if (x + w <= eL) continue;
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
        int[] parts = owned || land == null ? null : land.owner; // countries of one world: only their borders show
        boolean partsWet = parts != null && view.waterCities(body);
        boolean lines = owned || parts != null || placing != null || region >= 0 || h * step < 1.6;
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
                    if (edge && parts != null) {
                        if (z == Civ.Z_OCEAN == partsWet) col = blend(col, partsWet ? 0xD8F4F0 : 0x101018, parts[r] != parts[a] || parts[r] != parts[b] ? 0.75f : 0.22f);
                    } else if (edge) {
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

    private void letGo() {
        if (world != null && world.bmp != null) world.bmp.recycle();
        if (sharp != null && sharp.bmp != null) sharp.bmp.recycle();
        world = sharp = null;
        pix = new int[0];
        zones = new byte[0];
        rough = new float[0];
        regions = new short[0];
        out = new int[0];
    }

    /** its pictures take room: they go when it closes */
    void close() {
        letGo();
        placing = null;
        moving = null;
        founding = false;
        confirmDemolish = false;
        city = null;
        globe = false;
        dive = NO;
        inside.close();
        ball.close();
        land = null;
        towns = null;
    }

    // ---- countries and cities ----
    private Cities.Land land;
    private List<Cities.City> towns;
    private String townsOf = "";
    private long townsAt;

    /** the player's own colony here, or null */
    private Civ.Colony colony() {
        if (Homeland.on(view.civ) || body == null || view.v.currentSystem == null) return null;
        Civ.Colony k = view.civ.colony(view.v.currentSystem.index, body.name);
        return k != null && k.settled ? k : null;
    }

    private boolean owned() {
        Civ c = view.civ;
        return Homeland.on(c) && c.modState.home.place.equals(place) && c.modState.home.owner.length == PlanetMap.REGIONS;
    }

    /** the cities of a world of yours, none before space travel: settlements are placed one by one then */
    List<Cities.City> cities() {
        Civ.Colony k = colony();
        if (k == null || map == null) {
            land = null;
            return List.of();
        }
        long now = android.os.SystemClock.uptimeMillis();
        String of = place + "|" + System.identityHashCode(body) + "|" + Cities.lights(k.pop) + "|" + Cities.towns(view.civ, k.sys, k.body).size() + "|" + view.civ.civName + "|" + view.civ.names.version;
        if (towns == null || !of.equals(townsOf) || now - townsAt > 2000) {
            towns = Cities.of(view, view.civ, k, body, map);
            land = k.sys == view.civ.homeSys && k.body.equals(view.civ.homeBody) ? Cities.land(view.civ, body, map, view.waterCities(body)) : null;
            townsOf = of;
            townsAt = now;
        }
        return towns;
    }

    private Cities.City chosenCity() {
        if (city != null) for (Cities.City k : cities()) if (k.name.equals(city)) return k;
        return null;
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
        size(w, h);
        dp = v.dp;
        acts.clear();
        if (!ready()) {
            view.overlay = CivView.O_NONE;
            return;
        }
        if (ppr == 0) ppr = least() * (Homeland.on(view.civ) ? 3.2 : 1.6);
        keep();
        fall();
        if (inside.open) {
            int from = v.uiN;
            inside.rush = rush();
            if (inside.draw(c, w, h)) {
                for (int i = from; i < v.uiN; i++) if (v.ui.get(i).label != null || v.ui.get(i).icon != 0) view.drawButton(c, v.ui.get(i));
                clouds(c);
                if (dive == NO && v.controls.mode == Controls.PAD && view.overlay == CivView.O_MAP && !v.pad.focused) cross(c, W / 2, inside.aim());
                return;
            }
        }
        v.btn(0, 4, 0, null, false, 0, 0, w, h);
        Paint p = v.paint;
        p.setShader(null);
        p.setStyle(Paint.Style.FILL);
        p.setColor(0xFF05070F);
        c.drawRect(eL, eT, eR, eB, p);
        cities();
        if (globe) globe(c);
        else ground(c);
        int first = v.uiN;
        things(c);
        if (placing != null || founding) ghost(c);
        for (int i = first; i < v.uiN; i++) view.drawButton(c, v.ui.get(i));
        first = v.uiN;
        if (Homeland.on(view.civ) && view.civ.modState.home.place.equals(place)) view.home.draw(c, w, h);
        else {
            header(c);
            card(c);
        }
        for (int i = first; i < v.uiN; i++) if (v.ui.get(i).label != null || v.ui.get(i).icon != 0) view.drawButton(c, v.ui.get(i));
        if (dive == NO && v.controls.mode == Controls.PAD && view.overlay == CivView.O_MAP && !v.pad.focused) cross(c, W / 2, H / 2);
        clouds(c);
        bars.clear(); // names keep clear of these in the next picture
        for (int i = first; i < v.uiN; i++) bars.add(new RectF(v.ui.get(i).r));
    }
    private final ArrayList<RectF> bars = new ArrayList<>();

    /** the map behind the pages, still */
    void backdrop(Canvas c, float w, float h) {
        if (ppr == 0 || !ready()) return;
        size(w, h);
        dp = view.v.dp;
        keep();
        if (globe) globe(c);
        else ground(c);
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
    private float unit() { return (float) (5.6f * dp * Math.pow(globe ? 1.15 * near : ppr / least(), 0.62)); }

    private int ageNow() { return Homeland.on(view.civ) ? view.civ.modState.home.age : 7; }

    private void things(Canvas c) {
        Civ civ = view.civ;
        float u = unit();
        List<ModCivState.Placed> all = new ArrayList<>(PlanetMap.placed(civ, place));
        all.sort((a, b) -> Double.compare(a.lat, b.lat));
        boolean owned = Homeland.on(civ) && civ.modState.home.place.equals(place);
        if (owned && civ.modState.home.owner.length == PlanetMap.REGIONS && closeness() > 1.5) deposits(c, civ.modState.home.deposits);
        else if (placing != null && placing.map().needs() != null) deposits(c, map.deposit);
        for (ModCivState.Placed p : all) {
            BuildingDef d = PlanetMap.def(p.type);
            if (d == null || d.map() == null || !spot(p.lon, p.lat, 60 * dp)) continue;
            float x = sx, y = sy;
            boolean lost = owned && p.region < civ.modState.home.owner.length && civ.modState.home.owner[p.region] != 0;
            float s = u * (float) d.map().size(), alpha = lost ? 0.45f : 0.45f + 0.55f * (float) p.state;
            alpha *= show();
            if (p == moving) {
                alpha *= 0.45f;
                ring(c, x, y, s * 1.7f + 5 * dp, 0xFFF2C14E);
            } else if (p == chosen) ring(c, x, y, s * 1.7f + 5 * dp, 0xFFFFFFFF);
            thing(c, d, p, x, y, s, 0, alpha);
            if (p.state < 1) bar(c, x, y + 0.6f * s + 4 * dp, 1.8f * s, (float) p.state);
        }
        for (ModCivState.Placed p : all) if (!p.name.isEmpty() && spot(p.lon, p.lat, 80 * dp)) say(p.name, sx, sy + u * 1.5f + 11 * dp, 11, 0xFFFFFFFF, true, 8 + p.level * 0.1);
        natives(c, u);
        if (owned) tribes(c, u);
        if (owned) countries(c, u);
        towns(c);
        if (land != null) for (int k = 0; k < land.countries.size(); k++) {
            Cities.Country n = land.countries.get(k);
            if (middle(land.owner, k)) say(n.name.toUpperCase(java.util.Locale.US), sx, sy, 12.5f, 0xFFFFF1C9, true, 6).flag = n;
        }
        if (closeness() > (globe ? 1.7 : 2.6)) for (int i = 0; i < map.name.length; i++) if (spot(nameAt(i)[0], nameAt(i)[1], 0) && facing > 0.4f)
            say(Cities.regionName(map, body, i), sx, sy, 10, 0xFFE6DEC4, false, 1);
        write(c);
    }

    /** the cities that grew by themselves and those the player founded: a point each, and a star for the capital */
    private void towns(Canvas c) {
        Paint p = view.v.paint;
        for (Cities.City k : cities()) {
            if (!spot(k.lon, k.lat, 10 * dp) || facing < 0.16f) continue;
            float r = dp * (float) (k.capital ? 6.5 : 2.2 + 2.4 * k.size), a = Math.min(1, (facing - 0.16f) * 5);
            if (k.name.equals(city)) ring(c, sx, sy + 3 * dp, r + 5 * dp, 0xFFFFFFFF);
            if (k.capital) star(c, p, sx, sy, r, a);
            else {
                p.setColor((int) (205 * a) << 24 | 0x0A0C16);
                c.drawCircle(sx, sy, r + 1.3f * dp, p);
                p.setColor((int) (255 * a) << 24 | (k.town == null ? 0xFFFFFF : 0xFFE08A));
                c.drawCircle(sx, sy, r, p);
            }
            taken.add(new RectF(sx - r - dp, sy - r - dp, sx + r + dp, sy + r + dp));
            Label l = say(k.called, sx, sy, k.capital ? 12.5f : 11, 0xFFFFFFFF, k.capital, k.capital ? 9 : k.town != null ? 5 + k.size : 2 + k.size);
            l.mark = r;
        }
    }

    private static final android.graphics.Path STAR = new android.graphics.Path();
    private static void star(Canvas c, Paint p, float x, float y, float r, float show) {
        for (int pass = 0; pass < 2; pass++) {
            float k = pass == 0 ? r * 1.5f : r;
            STAR.reset();
            for (int i = 0; i < 10; i++) {
                double a = -Math.PI / 2 + i * Math.PI / 5;
                float d = i % 2 == 0 ? k : k * 0.45f, px = x + (float) Math.cos(a) * d, py = y + (float) Math.sin(a) * d;
                if (i == 0) STAR.moveTo(px, py);
                else STAR.lineTo(px, py);
            }
            STAR.close();
            p.setColor((int) ((pass == 0 ? 215 : 255) * show) << 24 | (pass == 0 ? 0x0A0C16 : 0xFFD75A));
            c.drawPath(STAR, p);
        }
    }

    private double[][] nameAt;
    private PlanetMap nameOf;
    private Body nameOn;

    /** where a region's name goes: its middle, or beside that if it lies in a lake, or on an island at sea */
    private double[] nameAt(int i) {
        if (nameOf != map || nameOn != body) {
            nameOf = map;
            nameOn = body;
            nameAt = new double[map.name.length][];
        }
        if (nameAt[i] != null) return nameAt[i];
        boolean sea = map.zone[i] == Civ.Z_OCEAN;
        double[] at = {map.lon[i], map.lat[i]};
        find:
        for (int ring = 0; ring < 5; ring++) for (int k = 0; k < (ring == 0 ? 1 : 12); k++) {
            double a = k * Math.PI / 6, la = map.lat[i] + Math.sin(a) * ring * 0.035, lo = PlanetMap.wrap(map.lon[i] + Math.cos(a) * ring * 0.035 / Math.max(0.2, Math.cos(la)));
            if (Math.abs(la) > 1.5 || map.regionAt(lo, la) != i || view.v.renderer.isLand(body, (float) lo, (float) la) == sea) continue;
            at = new double[]{lo, la};
            break find;
        }
        return nameAt[i] = at;
    }

    /** the middle of what can be seen of a country, on its own land; false if there is none */
    private boolean middle(int[] owner, int who) {
        double x = 0, y = 0, z = 0, nearest = 9;
        for (int i = 0; i < owner.length; i++) if (owner[i] == who && spot(map.lon[i], map.lat[i], -20 * dp) && facing > 0.25f) {
            double cl = Math.cos(map.lat[i]);
            x += Math.sin(map.lon[i]) * cl;
            y += Math.sin(map.lat[i]);
            z += Math.cos(map.lon[i]) * cl;
        }
        double len = Math.sqrt(x * x + y * y + z * z);
        if (len < 1e-6) return false;
        int best = -1;
        for (int i = 0; i < owner.length; i++) if (owner[i] == who && spot(map.lon[i], map.lat[i], -20 * dp) && facing > 0.25f) {
            double cl = Math.cos(map.lat[i]), d = Math.hypot(Math.hypot(Math.sin(map.lon[i]) * cl - x / len, Math.sin(map.lat[i]) - y / len), Math.cos(map.lon[i]) * cl - z / len);
            if (d < nearest) {
                nearest = d;
                best = i;
            }
        }
        return best >= 0 && spot(nameAt(best)[0], nameAt(best)[1], 0);
    }

    // ---- names: the most important first, and none covers another ----
    private static final class Label {
        String s;
        float x, y, size, show, mark = -1;
        int color;
        boolean bold;
        double weight;
        Cities.Country flag;
    }
    private static final float[] ROUND = {0, 0.7f, 1, 0.7f, 0, -0.7f, -1, -0.7f};
    private final ArrayList<Label> said = new ArrayList<>();
    private final ArrayList<RectF> taken = new ArrayList<>();
    /** where each name was written (tests) */
    final java.util.LinkedHashMap<String, RectF> written = new java.util.LinkedHashMap<>();

    /** a name for what spot() found last; a mark of its own goes under, over or beside it */
    private Label say(String s, float x, float y, float size, int color, boolean bold, double weight) {
        Label l = new Label();
        l.s = s;
        l.x = x;
        l.y = y;
        l.size = size * dp;
        l.color = color;
        l.bold = bold;
        l.weight = weight;
        l.show = globe ? Math.min(1, (facing - 0.3f) * 4) : 1;
        said.add(l);
        return l;
    }

    private void write(Canvas c) {
        written.clear();
        said.sort((a, b) -> Double.compare(b.weight, a.weight));
        for (RectF b : bars) taken.add(b);
        Paint t = view.v.text;
        t.setTextAlign(Paint.Align.CENTER);
        for (Label l : said) {
            if (l.show < 0.15f) continue;
            t.setTextSize(l.size);
            t.setFakeBoldText(l.bold);
            float flag = l.flag == null ? 0 : l.size * 1.75f, half = (t.measureText(l.s) + flag) / 2 + 3 * dp;
            for (int k = 0; k < 8; k++) {
                float dx = 0, dy;
                if (l.mark >= 0) {
                    dy = k == 0 ? l.mark + l.size + 1.5f * dp : k == 1 ? -l.mark - 4.5f * dp : l.size * (k < 4 ? 0.35f : k < 6 ? 0.95f : -0.25f);
                    if (k > 1) dx = (k % 2 == 0 ? 1 : -1) * (half + l.mark + 1.5f * dp);
                } else if (k > 4) break;
                else dy = (k + 1) / 2 * (k % 2 == 1 ? 1 : -1) * 1.45f * l.size;
                float x = l.x + dx, y = l.y + dy;
                RectF r = new RectF(x - half, y - l.size * 0.98f, x + half, y + l.size * 0.34f);
                if (r.left < 2 * dp || r.right > W - 2 * dp || r.top < 2 * dp || r.bottom > H - 2 * dp) continue;
                boolean free = true;
                for (RectF o : taken) if (r.left < o.right && o.left < r.right && r.top < o.bottom && o.top < r.bottom) {
                    free = false;
                    break;
                }
                if (!free) continue;
                taken.add(r);
                written.put(l.s, r);
                t.setColor((int) (190 * l.show) << 24 | 0x0A0C16);
                float o = Math.max(dp, l.size * 0.085f), tx = x + flag / 2;
                for (int i = 0; i < 8; i += globe && !ball.rests() ? 2 : 1) c.drawText(l.s, tx + ROUND[i] * o, y + ROUND[(i + 2) % 8] * o, t);
                t.setColor((int) (255 * l.show) << 24 | l.color & 0xFFFFFF);
                c.drawText(l.s, tx, y, t);
                if (flag > 0) flag(c, l.flag, x - half + 3 * dp, y - l.size * 0.8f, l.size * 1.4f, l.size * 0.9f, l.show);
                break;
            }
        }
        t.setFakeBoldText(false);
        said.clear();
        taken.clear();
    }

    void flag(Canvas c, Cities.Country n, float x, float y, float w, float h, float show) {
        Paint p = view.v.paint;
        int a = (int) (255 * show) << 24, one = a | Cities.FLAGS[n.a] & 0xFFFFFF, two = a | Cities.FLAGS[n.b] & 0xFFFFFF, three = a | Cities.FLAGS[n.c] & 0xFFFFFF;
        p.setColor(a | 0x0A0C16);
        c.drawRect(x - dp, y - dp, x + w + dp, y + h + dp, p);
        p.setColor(one);
        c.drawRect(x, y, x + w, y + h, p);
        p.setColor(two);
        switch (n.flag) {
            case 0: // three bars, upright or lying
                c.drawRect(x + w / 3, y, x + 2 * w / 3, y + h, p);
                p.setColor(three);
                c.drawRect(x + 2 * w / 3, y, x + w, y + h, p);
                break;
            case 1:
                c.drawRect(x, y + h / 3, x + w, y + 2 * h / 3, p);
                p.setColor(three);
                c.drawRect(x, y + 2 * h / 3, x + w, y + h, p);
                break;
            case 2: // a cross
                c.drawRect(x, y + h * 0.38f, x + w, y + h * 0.62f, p);
                c.drawRect(x + w * 0.28f, y, x + w * 0.44f, y + h, p);
                break;
            case 3: // a sun
                c.drawCircle(x + w / 2, y + h / 2, h * 0.3f, p);
                break;
            case 4: // a wedge
                STAR.reset();
                STAR.moveTo(x, y);
                STAR.lineTo(x + w * 0.5f, y + h / 2);
                STAR.lineTo(x, y + h);
                STAR.close();
                c.drawPath(STAR, p);
                break;
            default: // a corner of its own
                c.drawRect(x, y, x + w * 0.45f, y + h * 0.55f, p);
                p.setColor(three);
                c.drawRect(x, y + h * 0.75f, x + w, y + h, p);
        }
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
            float r = (d.equals(want) ? 7 : 4.5f) * dp;
            if (!spot(map.lon[i], map.lat[i], r) || facing < 0.2f) continue;
            float x = sx, y = sy;
            p.setColor(d.equals(want) ? 0xFFFFFFFF : 0xB0101420);
            c.drawCircle(x, y, r + 1.4f * dp, p);
            p.setColor(0xFF000000 | DEPOSIT.get(d));
            c.drawCircle(x, y, r, p);
            if (closeness() > (globe ? 2.4 : 3.2) || d.equals(want)) say(PlanetMap.depositName(d), x, y, 9.5f, 0xFFFFFFFF, false, d.equals(want) ? 4 : 1.5).mark = r;
        }
    }

    /** the other countries before space travel: their greatest town, and their name in the middle of their land */
    private void countries(Canvas c, float u) {
        HomeState h = view.civ.modState.home;
        for (int k = 0; k < h.countries.size(); k++) { // a country's name lies in the middle of its land
            HomeState.Country n = h.countries.get(k);
            if (n.gone || !middle(h.owner, k + 1)) continue;
            float x = sx, y = sy;
            MapGlyphs.settlement(c, view.v.paint, x, y - 4 * dp, u * 1.05f, Math.min(5, 1 + h.age / 2), h.age, 0, show(), n.name.hashCode() & 0xFFF);
            sx = x;
            sy = y;
            out(c, u * 1.05f, Lineage.country(n), Math.min(5, 1 + h.age / 2));
            say(n.name + (n.war ? " · at war" : ""), x, y + u * 1.4f + 10 * dp, 11.5f, n.war ? 0xFFFF8A80 : blend(n.color, 0xFFFFFF, 0.45f), true, n.war ? 7.5 : 7);
        }
    }

    /** close enough, a few of a tribe or country stand on both sides of their settlement of that size, at sx and sy */
    private void out(Canvas c, float u, String from, int level) {
        float tall = u * 1.35f;
        if (u < 16 * dp || show() < 0.5f) return;
        float x = sx, y = sy + u * 0.75f, wide = u * 1.7f * (0.55f + 0.34f * level) + tall * 0.35f;
        PeopleArt.Look elder = Lineage.folk(view.civ, from);
        int age = Commander.age(view.civ);
        for (int i = 0; i < 4; i++) PeopleArt.person(c, view.v.paint, i == 1 ? elder : view.home.one(from, elder, i, age), x + (i % 2 == 0 ? -1 : 1) * (wide + i / 2 * tall * 0.8f), y - i / 2 * 0.12f * tall, tall, i % 2 == 1, 0, SimView.commanderTime() + i * 1.3f, 0, show());
        view.v.paint.setShader(null);
        view.v.paint.setStyle(Paint.Style.FILL);
        view.v.paint.setAlpha(255);
    }

    private void natives(Canvas c, float u) {
        Natives.People n = Natives.at(view.civ, view.v.currentSystem.index, body.name);
        if (n == null || !n.met) return;
        float[] at = view.nativeSites(body, n, 3 + 2 * n.stage());
        folk(c, u, at, n.stage());
        if (at.length > 1 && spot(at[0], at[1], 0)) say("The " + n.name, sx, sy + u * 1.5f + 11 * dp, 11, CivView.nativeColor(n.status), true, 6.5);
    }

    private void folk(Canvas c, float u, float[] at, int stage) {
        for (int i = 0; i < at.length / 2; i++) {
            if (!spot(at[2 * i], at[2 * i + 1], 40 * dp)) continue;
            MapGlyphs.settlement(c, view.v.paint, sx, sy, u, Math.min(5, 1 + stage / 2 + (i == 0 ? 1 : 0)), stage, 0, show(), i * 37);
        }
    }

    /** the tribes of the homeworld you have met: they look just like the native peoples of other worlds */
    private void tribes(Canvas c, float u) {
        HomeState h = view.civ.modState.home;
        for (HomeState.Tribe t : h.tribes) {
            if (!t.met || t.seat >= map.next.length) continue;
            folk(c, u, view.tribeSites(body, map, h, t), Homeland.stageOf(h, t));
            if (spot(map.lon[t.seat], map.lat[t.seat], 80 * dp)) out(c, u, Lineage.tribe(t), Math.min(5, 2 + Homeland.stageOf(h, t) / 2));
            if (spot(map.lon[t.seat], map.lat[t.seat], 80 * dp)) say("The " + t.name, sx, sy + u * 1.5f + 11 * dp, 11, CivView.nativeColor(t.status), true, 6.5);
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
                if (!spot(at[2 * i], at[2 * i + 1], 40 * dp)) continue;
                float d = (float) Math.hypot(sx - x, sy - unit() * 0.5f - y);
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
            atLon = lon;
            atLat = lat;
        }
        if (Double.isNaN(atLon) || !spot(atLon, atLat, 60 * dp)) return;
        if (founding) {
            boolean good = why() == null;
            Paint q = view.v.paint;
            ring(c, sx, sy + 4 * dp, 13 * dp, good ? 0xFF7CE38B : 0xFFFF6B5E);
            q.setColor(0xCC0A0C16);
            c.drawCircle(sx, sy, 5.5f * dp, q);
            q.setColor(good ? 0xFFFFE08A : 0xFFB0A8A0);
            c.drawCircle(sx, sy, 4 * dp, q);
            return;
        }
        ModCivState.Placed p = new ModCivState.Placed();
        p.lon = atLon;
        boolean good = why() == null;
        float s = unit() * (float) placing.map().size(), x = sx, y = sy;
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
        if (founding) {
            Civ.Colony k = colony();
            String no = Cities.block(view.civ, k);
            return no != null ? no : Double.isNaN(atLon) ? "Pick a place for it" : Cities.spotBlock(view, view.civ, k, body, atLon, atLat);
        }
        if (placing == null) return "Nothing chosen";
        String no = moving != null
                ? ModBuildings.moveBlock(view.civ, placing, place, moving)
                : ModBuildings.mapBlock(view.civ, placing, place);
        if (no != null) return no;
        return Double.isNaN(atLon) ? "Pick a place on the map" : map.block(view.civ, placing, place, view.v.renderer, body, atLon, atLat, moving);
    }

    /** choosing a place for a new city */
    void startFounding() {
        String no = Cities.block(view.civ, colony());
        if (no != null) {
            view.v.toast(no);
            return;
        }
        placing = null;
        moving = null;
        chosen = null;
        city = null;
        region = -1;
        atLon = Double.NaN;
        founding = true;
    }

    void startPlacing(BuildingDef d) {
        founding = false;
        city = null;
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
        if (founding) {
            String no = why();
            if (no != null) {
                view.v.toast(no);
                return;
            }
            view.order("city", view.v.currentSystem.index, body.name, atLon, atLat);
            founding = false;
            atLon = Double.NaN;
            return;
        }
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
        if (founding) {
            Civ.Colony k = colony();
            double[] s = k == null ? null : Cities.findSpot(view, view.civ, k, body, Double.isNaN(atLon) ? lon : atLon, Double.isNaN(atLon) ? lat : atLat);
            if (s == null) {
                view.v.toast("There is no place for it");
                return;
            }
            atLon = s[0];
            atLat = s[1];
            show(s[0], s[1], 0);
            return;
        }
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
    /** the finger paints in a city, or draws a road */
    private boolean grabbed;
    /** where the middle of two fingers was */
    private float midX, midY;
    private int pressed = -1;

    boolean touch(MotionEvent e) {
        SimView v = view.v;
        float x = e.getX(), y = e.getY();
        switch (e.getActionMasked()) {
            case MotionEvent.ACTION_DOWN: {
                lastX = downX = x;
                lastY = downY = y;
                dragging = pinch = grabbed = false;
                SimView.Btn b = v.hitUi(x, y);
                pressed = b == null || b.id == 0 && b.r.width() >= W ? -1 : b.id;
                v.activeButton = pressed;
                return true;
            }
            case MotionEvent.ACTION_POINTER_DOWN:
                if (e.getPointerCount() >= 2) {
                    span = (float) Math.hypot(e.getX(0) - e.getX(1), e.getY(0) - e.getY(1));
                    midX = (e.getX(0) + e.getX(1)) / 2;
                    midY = (e.getY(0) + e.getY(1)) / 2;
                    pinch = true;
                    pressed = -1;
                    v.activeButton = -1;
                }
                return true;
            case MotionEvent.ACTION_MOVE:
                if (e.getPointerCount() >= 2) {
                    float s = (float) Math.hypot(e.getX(0) - e.getX(1), e.getY(0) - e.getY(1));
                    float mx = (e.getX(0) + e.getX(1)) / 2, my = (e.getY(0) + e.getY(1)) / 2;
                    if (inside.open) pan(midX - mx, midY - my); // two fingers move a city's map while one paints on it
                    midX = mx;
                    midY = my;
                    if (span > 4 && s > 4) zoomAt(s / span, mx, my);
                    span = s;
                    pinch = true;
                } else if (!pinch && pressed == -1) {
                    if (dragging || Math.hypot(x - downX, y - downY) > 8 * dp) {
                        if (!dragging) grabbed = dive == NO && inside.open && inside.grab(downX, downY);
                        dragging = true;
                        if (grabbed && inside.zones.open) inside.zones.drag(x, y);
                        else pan(lastX - x, lastY - y);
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

    /** the city or settlement that is chosen is right there: a controller's second press goes in */
    boolean visits(float x, float y) {
        if (founding || placing != null || dive != NO) return false;
        Cities.City k = chosenCity();
        if (k != null) return spot(k.lon, k.lat, 0) && Math.hypot(sx - x, sy - y) < 18 * dp;
        if (chosen == null || !spot(chosen.lon, chosen.lat, 60 * dp)) return false;
        BuildingDef d = PlanetMap.def(chosen.type);
        return d != null && d.map() != null && d.map().settlement() && Math.hypot(sx - x, sy - unit() * 0.6f - y) < 24 * dp;
    }

    void tap(float x, float y) {
        if (dive != NO) return;
        if (inside.open) {
            inside.tap(x, y);
            return;
        }
        if (view.v.controls.mode == Controls.PAD && visits(x, y)) {
            if (chosenCity() != null) goIn(chosenCity());
            else goIn(chosen);
            return;
        }
        if (founding || placing != null) {
            boolean again = !Double.isNaN(atLon) && spot(atLon, atLat, 60 * dp) && Math.hypot(sx - x, sy - y) < 14 * dp;
            boolean pad = view.v.controls.mode == Controls.PAD;
            if (!again || pad && why() != null) { // a place already picked stays exactly where it is
                if (!under(x, y)) return;
                atLon = uLon;
                atLat = uLat;
                if (founding && pad && why() != null) {
                    find();
                    return;
                }
                if (pad && why() != null) { // without a pointer it goes to the nearest place that will do
                    double[] s = map.findSpot(view.civ, placing, place, view.v.renderer, body, atLon, atLat, 0.12, moving);
                    if (s == null) s = map.findSpot(view.civ, placing, place, view.v.renderer, body, atLon, atLat, Math.PI, moving);
                    if (s != null) {
                        atLon = s[0];
                        atLat = s[1];
                        show(s[0], s[1], 0);
                        view.v.toast("The nearest place for it");
                        return;
                    }
                }
                again = pad;
            }
            if (again) build();
            return;
        }
        chosen = null;
        String had = city;
        city = null;
        confirmDemolish = false;
        float best = 24 * dp;
        for (ModCivState.Placed p : PlanetMap.placed(view.civ, place)) {
            if (!spot(p.lon, p.lat, 60 * dp)) continue;
            float d = (float) Math.hypot(sx - x, sy - unit() * 0.6f - y);
            if (d < best) {
                best = d;
                chosen = p;
            }
        }
        best = Math.min(best, 18 * dp);
        for (Cities.City k : cities()) if (spot(k.lon, k.lat, 0) && facing > 0.16f) {
            float d = (float) Math.hypot(sx - x, sy - y);
            if (d < best) {
                best = d;
                chosen = null;
                city = k.name;
            }
        }
        if (city != null) {
            if (city.equals(had)) city = null;
            region = -1;
            return;
        }
        HomeState.Tribe t = chosen == null ? tribeNear(x, y) : null;
        if (t == null && !under(x, y)) { // the sky
            region = -1;
            return;
        }
        int r = t != null ? t.seat : map.regionAt(uLon, uLat);
        region = chosen != null ? -1 : r == region ? -1 : r;
    }

    /** false once there is nothing left to put away */
    boolean onBack() {
        if (dive != NO) return true;
        if (inside.open) return inside.onBack();
        if (founding) founding = false;
        else if (placing != null) { placing = null; moving = null; }
        else if (chosen != null) { chosen = null; confirmDemolish = false; }
        else if (city != null) city = null;
        else if (region >= 0) region = -1;
        else return false;
        return true;
    }

    // ---- what is round the map when a mod opened it ----
    private void header(Canvas c) {
        SimView v = view.v;
        Paint p = v.paint;
        p.setColor(0xD90B1020);
        v.drawFullWidthHeader(c, 48 * dp, p);
        v.btn(0, 4, 0, null, false, 0, 0, W, 48 * dp);
        v.text.setTextAlign(Paint.Align.LEFT);
        v.text.setFakeBoldText(true);
        Civ.Colony k = colony();
        String title = v.called(body.name);
        v.fitText(title, W - 200 * dp, 16 * dp);
        v.text.setColor(0xFFFFFFFF);
        c.drawText(title, 14 * dp, (k == null ? 30 : 22) * dp, v.text);
        v.text.setFakeBoldText(false);
        if (k != null) {
            int n = cities().size();
            String s = Civ.fmtPop(k.pop) + " people · " + n + (n == 1 ? " city" : " cities");
            v.fitText(s, W - 200 * dp, 11 * dp);
            v.text.setColor(0xFFB9C2D6);
            c.drawText(s, 14 * dp, 38 * dp, v.text);
        }
        float x = W - 8 * dp;
        v.btn(act(() -> {
            view.overlay = CivView.O_NONE;
            close();
        }), 1, Icons.CLOSE, null, false, x - 38 * dp, 5 * dp, x, 43 * dp);
        v.btn(act(() -> zoomAt(1.4f, W / 2, H / 2)), 1, Icons.PLUS, null, false, x - 82 * dp, 5 * dp, x - 44 * dp, 43 * dp);
        v.btn(act(() -> zoomAt(1 / 1.4f, W / 2, H / 2)), 1, Icons.MINUS, null, false, x - 126 * dp, 5 * dp, x - 88 * dp, 43 * dp);
        turnButton(x - 132 * dp, 5 * dp);
    }

    /** between the globe and the flat map */
    void turnButton(float right, float top) {
        boolean to = !globe;
        view.v.btn(act(() -> turnTo(to)), 1, globe ? Icons.REGIONS : Icons.PLANET, null, false, right - 38 * dp, top, right, top + 38 * dp);
    }

    /** what can be built, what is being placed, or what was tapped */
    private void card(Canvas c) {
        if (founding) {
            Civ.Colony k = colony();
            if (k == null) founding = false;
            else {
                pickCard(c, 0, W, "New city", Civ.costText(Cities.cost(view.civ, k.sys, k.body), 0), "Tap again or press Found", "Found");
                return;
            }
        }
        if (placing != null) {
            placingCard(c, 0, W);
            return;
        }
        Cities.City town = chosenCity();
        if (town != null) {
            cityCard(c, town);
            return;
        }
        if (chosen != null || region >= 0) {
            infoCard(c, 0, W);
            return;
        }
        ArrayList<BuildingDef> can = new ArrayList<>();
        for (BuildingDef d : ModBuildings.definitions()) if (d.map() != null && d.map().age() == null && !Ages.locked(view.civ, d.id().namespace())) can.add(d);
        Civ.Colony here = colony();
        int n = can.size() + (here != null ? 1 : 0);
        if (n == 0) return;
        float w = Math.min(150 * dp, (W - 16 * dp) / Math.min(n, 5) - 6 * dp), x = 8 * dp, y = H - 46 * dp;
        if (here != null) {
            view.v.btn(act(this::startFounding), 2, Icons.HOME, "Found a city", false, x, y, x + w, y + 38 * dp).on = Cities.block(view.civ, here) == null;
            x += w + 6 * dp;
        }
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

    void rename(Cities.City k) {
        view.rename(true, k.name, k.called, "call", "city", view.v.currentSystem.index, body.name, k.name);
    }

    void rename(ModCivState.Placed p) { view.rename(true, p.name, p.name, "call", "settlement", place, p.lon, p.lat); }

    /** the card for a city: who lives there, and whose it is */
    private void cityCard(Canvas c, Cities.City k) {
        SimView v = view.v;
        float w = Math.min(W - 16 * dp, 560 * dp), x0 = (W - w) / 2, y0 = H - 84 * dp;
        RectF box = new RectF(x0, y0, x0 + w, y0 + 76 * dp);
        v.panel(c, box, 14 * dp, 0xF20D1326);
        v.btn(0, 4, 0, null, false, box.left, box.top, box.right, box.bottom);
        float x = box.right - 10 * dp, y = y0 + 20 * dp, tw = w - 62 * dp, tx = x0 + 14 * dp;
        v.btn(act(() -> city = null), 1, Icons.CLOSE, null, false, x - 34 * dp, y, x, y + 34 * dp);
        v.btn(act(() -> goIn(k)), 2, Icons.HOME, "Visit", true, x - 134 * dp, y - 1 * dp, x - 42 * dp, y + 35 * dp);
        boolean named = view.civ.names.renamed(v.currentSystem.index, body.name, k.name);
        if (!named) v.btn(act(() -> rename(k)), 1, Icons.PENCIL, null, false, x - 176 * dp, y, x - 142 * dp, y + 34 * dp);
        tw -= (named ? 98 : 140) * dp;
        Cities.Country n = land == null || k.country < 0 || k.country >= land.countries.size() ? null : land.countries.get(k.country);
        String in = Cities.regionName(map, body, map.regionAt(k.lon, k.lat));
        line(c, k.called + (k.capital ? " · capital" : ""), tx, y0 + 23 * dp, tw, 14, 0xFFFFFFFF, true);
        double days = k.town == null ? 0 : view.civ.day - k.town.day;
        line(c, Cities.people(k.people) + " people" + (k.town == null ? "" : days < 1 ? " · founded by you today" : " · founded by you " + (int) days + (days < 2 ? " day ago" : " days ago") + (days < Cities.GROWS ? ", and growing" : "") + (Cities.plan(view.civ, k.town.sys, k.town.body, k.town.name) == null ? " · visit it to zone it" : "")), tx, y0 + 42 * dp, tw, 11, 0xCCFFFFFF, false);
        if (n != null) {
            v.paint.setStyle(Paint.Style.FILL);
            flag(c, n, tx, y0 + 52 * dp, 15 * dp, 10 * dp, 1);
            tx += 21 * dp;
            tw -= 21 * dp;
        }
        line(c, (n == null ? "" : n.name + " · ") + in, tx, y0 + 61 * dp, tw, 11, 0xFFB9C2D6, false);
    }

    /** the card for placing between two edges: what it is, what it costs, and why it can't stand here */
    float placingCard(Canvas c, float l, float r) {
        String title = moving != null
                ? "Move " + (placing.map().settlement() && !moving.name.isEmpty() ? moving.name : Ages.word(placing))
                : Ages.word(placing);
        String costs = moving != null
                ? "Free · pick a new spot on the map"
                : Homeland.costs(view.civ, placing.buildCosts(), Homeland.costScale(view.civ, placing));
        return pickCard(c, l, r, title, costs, moving != null ? "Tap again or press Move" : "Tap again or press Build", moving != null ? "Move" : "Build");
    }

    private float pickCard(Canvas c, float l, float r, String title, String costText, String ready, String does) {
        SimView v = view.v;
        float h = 76 * dp, w = Math.min(r - l - 16 * dp, 640 * dp), x0 = (l + r - w) / 2, y0 = H - h - 8 * dp;
        RectF box = new RectF(x0, y0, x0 + w, y0 + h);
        v.panel(c, box, 14 * dp, 0xF20D1326);
        v.btn(0, 4, 0, null, false, box.left, box.top, box.right, box.bottom);
        String no = why();
        float bw = Math.min(96 * dp, w * 0.24f), tw = w - 28 * dp - 2 * bw - 60 * dp;
        String hintText = no == null ? ready : no;
        line(c, title, x0 + 14 * dp, y0 + 23 * dp, tw, 14, 0xFFFFFFFF, true);
        line(c, costText, x0 + 14 * dp, y0 + 42 * dp, tw, 11, 0xFFB9C2D6, false);
        line(c, hintText, x0 + 14 * dp, y0 + 61 * dp, tw, 11.5f, no == null ? 0xFF7CE38B : 0xFFFFCA80, false);
        float x = box.right - 10 * dp, y = y0 + 20 * dp;
        v.btn(act(() -> { placing = null; moving = null; founding = false; }), 1, Icons.CLOSE, null, false, x - 36 * dp, y, x, y + 36 * dp);
        x -= 42 * dp;
        SimView.Btn b = v.btn(act(this::build), 2, 0, does, true, x - bw, y, x, y + 36 * dp);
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
        v.btn(act(() -> { chosen = null; city = null; confirmDemolish = false; region = -1; }), 1, Icons.CLOSE, null, false, x - 34 * dp, y, x, y + 34 * dp);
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
            int nBtns = f.map().settlement() ? p.renamed ? 3 : 4 : showUpgrade ? 3 : 2;
            float bw = (span - gap * (nBtns - 1)) / nBtns;
            float bx = ax0;
            if (showUpgrade) {
                String noUp = ModBuildings.upgradeBlock(civ, f, p);
                SimView.Btn up = v.btn(act(() -> view.upgradeBuilding(f, p)), 2, -1, "Upgrade", false, bx, ay, bx + bw, ay + ah);
                up.off = noUp != null;
                bx += bw + gap;
            }
            if (f.map().settlement()) {
                v.btn(act(() -> goIn(p)), 2, -1, "Visit", true, bx, ay, bx + bw, ay + ah);
                bx += bw + gap;
                if (!p.renamed) {
                    v.btn(act(() -> rename(p)), 2, -1, "Rename", false, bx, ay, bx + bw, ay + ah);
                    bx += bw + gap;
                }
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
            a = Homeland.on(civ) ? map.name[region] : Cities.regionName(map, body, region);
            b = PlanetMap.CLIMATES[map.climate[region]] + " " + PlanetMap.GROUNDS[map.zone[region]] + (dep[region] == null ? "" : " with " + PlanetMap.depositName(dep[region]));
            HomeState s = civ.modState.home;
            int who = Homeland.on(civ) && s.owner.length > region ? s.owner[region] : -2;
            d = who == -2 ? "" : who == -1 ? "Nobody holds this land" : who == 0 ? "Yours" : "Held by " + s.countries.get(who - 1).name + (s.countries.get(who - 1).war ? ", at war with you" : "");
            if (land != null && land.owner[region] >= 0) {
                Cities.Country n = land.countries.get(land.owner[region]);
                v.paint.setStyle(Paint.Style.FILL);
                flag(c, n, x0 + 14 * dp, y0 + 52 * dp, 15 * dp, 10 * dp, 1);
                line(c, "Part of " + n.name, x0 + 35 * dp, y0 + 61 * dp, tw - 21 * dp, 11, 0xFFB9C2D6, false);
            }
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

    /** the globe with the sky behind it */
    private void globe(Canvas c) {
        SimView v = view.v;
        Paint p = v.paint;
        p.setShader(null);
        p.setStyle(Paint.Style.FILL);
        p.setColor(0xFF03040A);
        c.drawRect(eL, eT, eR, eB, p);
        double R = radius();
        if (R < Math.hypot(eW, eH) / 2) for (int i = 0; i < 160; i++) {
            float x = eL + (eR - eL) * hash(i, 1, 1), y = eT + (eB - eT) * hash(i, 2, 5);
            if (Math.hypot(x - W / 2, y - H / 2) < R) continue;
            p.setColor(((int) (60 + 160 * hash(i, 3, 9)) << 24) | 0xFFFFFF);
            c.drawCircle(x, y, dp * (0.5f + 0.8f * hash(i, 7, 2)), p);
        }
        int quality = Math.max(0, Math.min(2, v.quality));
        ball.world(v.renderer, body, map, quality);
        claims();
        c.save();
        c.translate(eL, eT); // its picture begins at the screen's corner
        ball.draw(c, p, W / 2 - eL, H / 2 - eT, R, lon, lat, eR - eL, eB - eT, dp, quality);
        c.restore();
        p.setStyle(Paint.Style.FILL);
    }

    /** tells the globe whose land is whose, and where what is being placed can stand */
    private void claims() {
        Civ civ = view.civ;
        boolean owned = owned();
        HomeState h = owned ? civ.modState.home : null;
        int key = groundKey() * 31 + (land == null ? 0 : java.util.Arrays.hashCode(land.owner));
        if (owned) for (HomeState.Country n : h.countries) key = key * 31 + (n.war ? 1 : 0);
        if (owned) for (HomeState.Tribe t : h.tribes) key = key * 31 + (t.met ? 1 + t.seat : 0);
        if (key == 0) key = 1;
        if (key == ball.key) return;
        ball.key = key;
        ball.chosen = region;
        ball.wet = owned ? civ.aquatic() : colony() != null && view.waterCities(body);
        ball.owner = owned ? h.owner.clone() : land == null ? null : land.owner;
        java.util.Arrays.fill(ball.tint, 0);
        ball.foe = new boolean[owned ? h.countries.size() + 1 : 0];
        if (owned) {
            for (int i = 0; i < h.owner.length; i++) {
                if (h.owner[i] >= 0) ball.tint[i] = color(h.owner[i]);
                HomeState.Tribe t = h.owner[i] >= 0 ? null : Homeland.tribeAt(h, i);
                if (t == null || !t.met) continue; // the land of a tribe you know
                ball.owner[i] = -2 - h.tribes.indexOf(t);
                ball.tint[i] = Homeland.COLORS[Math.floorMod(t.name.hashCode(), Homeland.COLORS.length)];
            }
            for (int k = 0; k < h.countries.size(); k++) ball.foe[k + 1] = h.countries.get(k).war;
        }
        ball.fits = ball.may = ball.spots = null;
        if (founding) {
            ball.fits = new boolean[3];
            for (int z = 0; z < 3; z++) ball.fits[z] = z == Civ.Z_OCEAN == ball.wet;
        } else if (placing != null) {
            var ground = placing.map().ground();
            ball.fits = new boolean[]{true, true, true};
            if (ground.contains("coast") || ground.contains("home") && PlanetMap.aquaticNeedsCoastCheck(civ, placing.map())) {
                ball.spots = new boolean[Globe.GW * Globe.GH];
                for (int y = 0; y < Globe.GH; y++) for (int x = 0; x < Globe.GW; x++)
                    ball.spots[y * Globe.GW + x] = PlanetMap.groundBlock(civ, placing.map(), view.v.renderer, body, (x + 0.5) * 2 * Math.PI / Globe.GW, ((y + 0.5) / Globe.GH - 0.5) * Math.PI) == null;
            } else for (int z = 0; z < 3; z++) {
                boolean good = false;
                for (String g : ground) good |= g.equals("ocean") && z == Civ.Z_OCEAN || g.equals("land") && z == Civ.Z_LAND || g.equals("rock") && z == Civ.Z_ROCK || g.equals("home") && PlanetMap.fitsHomeZone(civ, placing.map(), z);
                ball.fits[z] = good;
            }
            if (owned) {
                ball.may = new boolean[PlanetMap.REGIONS];
                for (int i = 0; i < ball.may.length; i++) ball.may[i] = h.owner[i] == 0 || placing.map().settlement() && h.owner[i] < 0;
            }
        }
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
