package net.notaglitch.SolarSim;

import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.RadialGradient;
import android.graphics.RectF;
import android.graphics.Shader;

/**
 * A world as a ball to turn and come close to: land colored by climate, hills, coasts, and the borders of regions and
 * countries. While it moves it is quick and coarse, from a painted sheet of the whole world; once it rests, every point is
 * worked out by itself, a slice each frame, so that nothing ever waits for it. Names and what stands on it are drawn by
 * PlanetMapView.
 */
final class Globe {
    private static final int[] LAND = {0xE8EEF2, 0x7C9468, 0x86A85A, 0xD9BE82, 0x3E8A4A}, ROCK = {0xD4DCE4, 0x8C8E88, 0x958B74, 0xB08A62, 0x7E7A5E};
    private static final int LINE = 0x20160E, SEA_LINE = 0xD8F4F0, WAR = 0xE8402C;
    /** how long a frame may work on the sharp picture, in milliseconds */
    static int slice = 9;
    /** little memory, and a renderer that can't draw a ring of many colors: consoles and Apple */
    static boolean lean;
    /** the coast grid for placing */
    static final int GW = 180, GH = 90;

    // ---- what is shown: set by PlanetMapView whenever key changes ----
    int key;
    /** by region: whose it is (-1 nobody, below that a tribe), or null; and a color for its land, or 0 */
    int[] owner, tint = new int[PlanetMap.REGIONS];
    /** by owner: those the player's people (0) are at war with */
    boolean[] foe = new boolean[0];
    int chosen = -1;
    /** a sea people: its countries lie under water */
    boolean wet;
    /** by kind of ground, by region, and by GW x GH: where something being placed can stand; null while nothing is */
    boolean[] fits, may, spots;

    // ---- the way it is turned ----
    private double slon, clon, slat, clat;
    /** results of at(): in radii from the middle, and how far it faces us (1 middle, 0 edge) */
    double x, y, z;
    /** results of under() */
    double lon, lat;

    void look(double lon, double lat) {
        slon = Math.sin(lon);
        clon = Math.cos(lon);
        slat = Math.sin(lat);
        clat = Math.cos(lat);
    }

    void at(double lon, double lat) {
        double cl = Math.cos(lat), px = Math.sin(lon) * cl, py = Math.sin(lat), pz = Math.cos(lon) * cl, z1 = px * slon + pz * clon;
        x = px * clon - pz * slon;
        y = py * clat - z1 * slat;
        z = py * slat + z1 * clat;
    }

    /** the point of the world under a point of the disc; false beside it */
    boolean under(double vx, double vy) {
        double rr = vx * vx + vy * vy;
        if (rr >= 1) return false;
        double vz = Math.sqrt(1 - rr), py = vy * clat + vz * slat, z1 = -vy * slat + vz * clat;
        lat = Math.asin(Math.max(-1, Math.min(1, py)));
        lon = PlanetMap.wrap(Math.atan2(vx * clon + z1 * slon, -vx * slon + z1 * clon));
        return true;
    }

    // ---- the sheet of the whole world ----
    private Body body;
    private PlanetMap map;
    private BodyRenderer renderer;
    private boolean living;
    private int tw, th;
    /** the ground as the world in space has it, and with hills and climate */
    private int[] raw = new int[0], sheet = new int[0];
    private byte[] zones = new byte[0];
    private short[] regions = new short[0];
    /** the region on the other side of a border that runs here, or -1 */
    private byte[] beside = new byte[0];
    /** nothing but one kind of ground near here: no need to ask for this very point */
    private boolean[] plain = new boolean[0];

    /** a new world, or the same one in a new object */
    void world(BodyRenderer r, Body b, PlanetMap m, int quality) {
        int w = quality >= 1 ? 1024 : 512;
        if (body == b && map == m && tw == w) return;
        close();
        renderer = r;
        body = b;
        map = m;
        tw = w;
        th = w / 2;
        living = b.ptype == Body.P_TERRAN || b.ptype == Body.P_OCEAN || b.ptype == Body.P_BIO;
        int n = tw * th;
        raw = new int[n];
        sheet = new int[n];
        zones = new byte[n];
        regions = new short[n];
        beside = new byte[n];
        plain = new boolean[n];
        double step = 2 * Math.PI / tw;
        r.bakeWindow(b, raw, zones, tw, th, 0, 2 * Math.PI, -Math.PI / 2, Math.PI);
        soften();
        double[] sl = new double[tw], cl = new double[tw];
        for (int i = 0; i < tw; i++) {
            sl[i] = Math.sin((i + 0.5) * step);
            cl[i] = Math.cos((i + 0.5) * step);
        }
        m.fillRegions(regions, tw, th, 0, 2 * Math.PI, -Math.PI / 2, Math.PI, sl, cl);
        float[] now = new float[tw], before = new float[tw];
        for (int j = 0; j < th; j++) {
            double la = -Math.PI / 2 + (j + 0.5) * step, py = Math.sin(la), cy = Math.cos(la);
            float[] swap = before;
            before = now;
            now = swap;
            for (int i = 0; i < tw; i++) now[i] = hills(sl[i] * cy, py, cl[i] * cy, 2);
            for (int i = 0; i < tw; i++) {
                int at = j * tw + i, left = i > 0 ? at - 1 : at + tw - 1, up = j > 0 ? at - tw : at, right = i < tw - 1 ? at + 1 : at + 1 - tw, down = j < th - 1 ? at + tw : at;
                int zn = zones[at], rg = regions[at];
                float slope = now[i] - now[i > 0 ? i - 1 : tw - 1] + (j > 0 ? now[i] - before[i] : 0);
                sheet[at] = ground(raw[at], zn, rg, now[i], slope * 2.2f, (zn == Civ.Z_OCEAN) != (zones[left] == Civ.Z_OCEAN) || (zn == Civ.Z_OCEAN) != (zones[up] == Civ.Z_OCEAN));
                beside[at] = (byte) (regions[left] != rg ? regions[left] : regions[up] != rg ? regions[up] : -1);
                plain[at] = zones[left] == zn && zones[right] == zn && zones[up] == zn && zones[down] == zn;
            }
        }
        // two points wide, so that a rounding never misses a coast
        boolean[] p = plain.clone();
        for (int j = 0; j < th; j++) for (int i = 0; i < tw; i++) {
            int at = j * tw + i;
            plain[at] = p[at] && p[j * tw + (i + 1) % tw] && p[j * tw + (i + tw - 1) % tw] && p[j > 0 ? at - tw : at] && p[j < th - 1 ? at + tw : at];
        }
    }

    /** no steps where ice and shallows end, however close one comes */
    private void soften() {
        int[] a = raw.clone();
        for (int j = 0; j < th; j++) {
            int u = Math.max(0, j - 1) * tw, d = Math.min(th - 1, j + 1) * tw, o = j * tw;
            for (int i = 0; i < tw; i++) {
                int l = i > 0 ? i - 1 : tw - 1, r = i < tw - 1 ? i + 1 : 0, col = 0;
                boolean sea = zones[o + i] == Civ.Z_OCEAN; // a coast stays sharp
                if (sea != (zones[o + l] == Civ.Z_OCEAN) || sea != (zones[o + r] == Civ.Z_OCEAN) || sea != (zones[u + i] == Civ.Z_OCEAN) || sea != (zones[d + i] == Civ.Z_OCEAN)) continue;
                for (int s = 0; s <= 16; s += 8) {
                    int v = 4 * (a[o + i] >> s & 255) + 2 * ((a[o + l] >> s & 255) + (a[o + r] >> s & 255) + (a[u + i] >> s & 255) + (a[d + i] >> s & 255))
                            + (a[u + l] >> s & 255) + (a[u + r] >> s & 255) + (a[d + l] >> s & 255) + (a[d + r] >> s & 255);
                    col |= v >> 4 << s;
                }
                raw[o + i] = 0xFF000000 | col;
            }
        }
    }

    void close() {
        if (sharp != null) sharp.recycle();
        if (quick != null) quick.recycle();
        sharp = quick = null;
        job = null;
        body = null;
        map = null;
        tw = 0;
        raw = sheet = new int[0];
        zones = beside = new byte[0];
        regions = new short[0];
        plain = new boolean[0];
        out = new int[0];
    }

    // ---- colors ----
    private static int mix(int a, int b, double t) {
        int k = (int) (256 * Math.max(0, Math.min(1, t))), q = 256 - k;
        return (((a >> 16 & 255) * q + (b >> 16 & 255) * k) >> 8) << 16 | (((a >> 8 & 255) * q + (b >> 8 & 255) * k) >> 8) << 8 | ((a & 255) * q + (b & 255) * k) >> 8;
    }

    private static int lit(int rgb, double t) {
        int k = (int) (256 * Math.max(0, t));
        return Math.min(255, (rgb >> 16 & 255) * k >> 8) << 16 | Math.min(255, (rgb >> 8 & 255) * k >> 8) << 8 | Math.min(255, (rgb & 255) * k >> 8);
    }

    private static float hash(int x, int y, int z) {
        int h = x * 374761393 + y * 668265263 + z * 1274126177;
        h = (h ^ (h >>> 13)) * 1103515245;
        return ((h ^ (h >>> 16)) & 0xFFFF) / 65535f;
    }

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

    private static float hills(double x, double y, double z, int octaves) {
        float v = 0, amp = 1;
        double f = 11;
        for (int k = 0; k < octaves; k++) {
            v += amp * noise(x * f + 40, y * f + 40, z * f + 40);
            amp *= 0.55f;
            f *= 2.3;
        }
        return v * (0.3f + 0.7f * Math.max(0, Math.min(1, (noise(x * 4 + 9, y * 4 + 9, z * 4 + 9) - 0.42f) * 4)));
    }

    private boolean ice(int rgb) { return living && (rgb >> 16 & 255) > 205 && (rgb >> 8 & 255) > 215 && (rgb & 255) > 220; }

    /** the ground by itself: no owners, no light */
    private int ground(int base, int zone, int region, float rough, float slope, boolean coast) {
        int c = map.climate[region], col;
        if (ice(base)) return lit(0xEAF2F8, 0.95 + 0.25 * slope);
        if (zone == Civ.Z_OCEAN) col = lit(living ? mix(base, 0x2E6EA6, 0.45) : base, 0.93 + 0.06 * rough);
        else {
            col = living ? mix(base, zone == Civ.Z_ROCK ? ROCK[c] : LAND[c], 0.86) : base;
            col = lit(col, Math.max(0.62, Math.min(1.3, 0.92 + 0.07 * rough + (zone == Civ.Z_ROCK ? 1.15 : 0.7) * slope)));
        }
        return coast ? mix(col, 0xF6EFD2, 0.6) : col;
    }

    /** what people have made of it: whose it is, borders, what is chosen, and where something can't stand */
    private int claimed(int col, int zone, int region, int other, boolean coast, double lon, double lat) {
        boolean theirs = (zone == Civ.Z_OCEAN) == wet;
        if (theirs && tint[region] != 0 && !coast) col = mix(col, tint[region], wet ? 0.24 : 0.3);
        if (theirs && other >= 0 && !coast) {
            int a = owner == null ? -1 : owner[region], b = owner == null ? -1 : owner[other];
            if (a != b) {
                boolean war = a == 0 && b > 0 && b < foe.length && foe[b] || b == 0 && a > 0 && a < foe.length && foe[a];
                col = war ? mix(col, WAR, 0.95) : mix(col, wet ? SEA_LINE : LINE, wet ? 0.6 : 0.8);
            } else col = mix(col, wet ? SEA_LINE : LINE, wet ? 0.14 : 0.3);
        }
        if (fits != null) {
            boolean good = fits[zone] && Math.abs(lat) <= PlanetMap.POLE && (may == null || may[region]);
            if (good && spots != null) good = spots[Math.max(0, Math.min(GH - 1, (int) ((lat / Math.PI + 0.5) * GH))) * GW + Math.max(0, Math.min(GW - 1, (int) (lon / (2 * Math.PI) * GW)))];
            if (!good) col = mix(col, 0x0A0C16, 0.52);
        }
        if (region == chosen || other >= 0 && other == chosen) col = mix(col, 0xFFF3C0, other >= 0 ? 1 : 0.2);
        return col;
    }

    /** light from above on the left, never quite dark, and the air at the edge */
    private int shone(int col, double vx, double vy, double vz) {
        double sun = Math.max(0, -0.42 * vx - 0.5 * vy + 0.76 * vz), e = 1 - vz;
        col = lit(col, 0.62 + 0.46 * sun);
        return air == 0 ? col : mix(col, air, 0.5 * e * e * e * e);
    }
    private int air;

    // ---- the pictures ----
    private Bitmap quick, sharp;
    private int[] out = new int[0];
    private final Paint smooth = new Paint(Paint.FILTER_BITMAP_FLAG);
    private final RectF to = new RectF(), sharpAt = new RectF();
    private int sharpKey;
    private double sLon, sLat, sR, lastLon, lastLat, lastR;
    private int still;
    /** sharp pictures finished (tests) */
    int paints;

    boolean rests() { return still > 2; }

    /** the ball at cx, cy with radius R, seen through a screen of W by H; quality 0 to 2 */
    void draw(Canvas c, Paint p, float cx, float cy, double R, double lon, double lat, float W, float H, float dp, int quality) {
        look(lon, lat);
        air = renderer.atmosphereColor(body) & 0xFFFFFF;
        p.setStyle(Paint.Style.FILL);
        if (air != 0 && R < Math.hypot(W, H) / 2) {
            p.setColor(0xFFFFFFFF);
            p.setShader(new RadialGradient(cx, cy, (float) R * 1.12f, new int[]{air, 0x88000000 | air, 0x33000000 | air, air}, new float[]{0.86f, 0.893f, 0.93f, 1}, Shader.TileMode.CLAMP));
            if (!lean) { // only the ring beside the ball: the ball covers the rest
                p.setStyle(Paint.Style.STROKE);
                p.setStrokeWidth((float) R * 0.14f);
            }
            c.drawCircle(cx, cy, (float) R * (lean ? 1.12f : 1.05f), p);
            p.setStyle(Paint.Style.FILL);
            p.setShader(null);
        }
        boolean moved = lon != lastLon || lat != lastLat || R != lastR;
        lastLon = lon;
        lastLat = lat;
        lastR = R;
        still = moved ? 0 : still + 1;
        to.set((float) Math.floor(Math.max(0, cx - R - 1)), (float) Math.floor(Math.max(0, cy - R - 1)), (float) Math.ceil(Math.min(W, cx + R + 1)), (float) Math.ceil(Math.min(H, cy + R + 1)));
        if (to.width() < 2 || to.height() < 2) return;
        boolean same = sharp != null && sLon == lon && sLat == lat && sR == R;
        if (!same || sharpKey != key) {
            if (still < 3 && sharp != null && !same) job = null;
            else {
                fine = false;
                if (job == null || job.fine || job.key != key || job.lon != lon || job.lat != lat || job.R != R) job = new Job(cx, cy, R, lon, lat, dp, quality, false);
                if (job.work()) {
                    if (sharp != null) sharp.recycle();
                    out = new int[0]; // the quick picture makes room
                    sharp = job.picture();
                    sharpScale = job.k;
                    sharpAt.set(to);
                    sharpKey = key;
                    sLon = lon;
                    sLat = lat;
                    sR = R;
                    job = null;
                    paints++;
                    same = true;
                }
            }
        }
        else if (!fine) { // and once more, finer still
            if (job == null) {
                double k = scale(quality, true);
                if (!lean && k > sharpScale * 1.2) job = new Job(cx, cy, R, lon, lat, dp, quality, true);
                else fine = true;
            } else if (job.work()) {
                sharp.recycle();
                sharp = job.picture();
                job = null;
                fine = true;
            }
        }
        p.setAlpha(255);
        if (same) c.drawBitmap(sharp, null, sharpAt, smooth); // for a moment perhaps with what was chosen before
        else {
            quick(cx, cy, R, quality);
            c.drawBitmap(quick, null, to, smooth);
        }
    }

    private double sharpScale;
    /** nothing is left to do (tests) */
    boolean fine;

    /** points worked out for each of the screen's: at first as many as there are or fewer, then 2 x 2 where that isn't too many */
    private double scale(int quality, boolean fine) {
        if (lean) return Math.min(1, Math.sqrt((quality >= 1 ? 700000.0 : 220000.0) / (to.width() * to.height())));
        double area = to.width() * to.height(), most = fine ? quality >= 2 ? 4000000 : quality == 1 ? 2200000 : 0 : quality >= 1 ? 800000 : 220000;
        return fine && area * 4 <= most ? 2 : Math.min(1, Math.sqrt(most / area));
    }

    private static double atan(double a) { return a * (0.99997726 + a * a * (-0.33262347 + a * a * (0.19354346 + a * a * (-0.11643287 + a * a * (0.05265332 - 0.01172120 * a * a))))); }

    private static double angle(double y, double x) {
        double ay = Math.abs(y), ax = Math.abs(x), a = ay < ax ? atan(ay / ax) : Math.PI / 2 - atan(ax / Math.max(1e-12, ay));
        if (x < 0) a = Math.PI - a;
        return y < 0 ? 2 * Math.PI - a : a;
    }

    /** how long a point of the quick picture takes on this device, in ns, and how long all of them may */
    private double pointTime = 40;
    private static final double QUICK = 7e6;

    private void quick(float cx, float cy, double R, int quality) {
        long begun = System.nanoTime();
        float bw = to.width(), bh = to.height();
        double most = quality >= 1 ? 170000 : 60000, k = Math.min(1, Math.sqrt(Math.max(20000, Math.min(most, QUICK / pointTime)) / (bw * bh)));
        int w = Math.max(2, (int) (bw * k)), h = Math.max(2, (int) (bh * k));
        if (out.length != w * h) out = new int[w * h];
        double sx = bw / w / R, sy = bh / h / R, x0 = (to.left - cx) / R, y0 = (to.top - cy) / R, edge = R * k;
        double tx = tw / (2 * Math.PI), ty = th / Math.PI;
        for (int j = 0; j < h; j++) {
            double vy = y0 + (j + 0.5) * sy;
            for (int i = 0; i < w; i++) {
                double vx = x0 + (i + 0.5) * sx, rr = vx * vx + vy * vy;
                if (rr >= 1) {
                    out[j * w + i] = 0;
                    continue;
                }
                double vz = Math.sqrt(1 - rr), py = vy * clat + vz * slat, z1 = -vy * slat + vz * clat, px = vx * clon + z1 * slon, pz = -vx * slon + z1 * clon;
                double lo = angle(px, pz), la = angle(py, Math.sqrt(px * px + pz * pz));
                if (la > Math.PI) la -= 2 * Math.PI;
                int at = Math.max(0, Math.min(th - 1, (int) ((la + Math.PI / 2) * ty))) * tw + Math.min(tw - 1, (int) (lo * tx));
                int col = shone(claimed(sheet[at], zones[at], regions[at], beside[at], false, lo, la), vx, vy, vz);
                double a = (1 - rr) * 0.5 * edge;
                out[j * w + i] = (a >= 1 ? 0xFF000000 : (int) (255 * a) << 24) | col;
            }
        }
        pointTime += (Math.max(5, Math.min(5000, (System.nanoTime() - begun) / (double) (w * h))) - pointTime) * 0.2;
        if (quick != null) quick.recycle();
        quick = Bitmap.createBitmap(out, w, h, Bitmap.Config.ARGB_8888);
    }

    private Job job;

    /** the sharp picture on its way, line by line */
    private final class Job {
        final int key = Globe.this.key, w, h, line, deep, octaves, hl;
        final boolean fine;
        final double lon, lat, R, k, x0, y0, sx, sy, edge;
        final int[] out;
        final short[] reg;
        final byte[] zone;
        final float[] rough;
        final double[] q = new double[3];
        int row;

        Job(float cx, float cy, double R, double lon, double lat, float dp, int quality, boolean fine) {
            this.fine = fine;
            this.lon = lon;
            this.lat = lat;
            this.R = R;
            float bw = to.width(), bh = to.height();
            k = scale(quality, fine);
            w = Math.max(2, (int) (bw * k));
            h = Math.max(2, (int) (bh * k));
            sx = bw / w / R;
            sy = bh / h / R;
            x0 = (to.left - cx) / R;
            y0 = (to.top - cy) / R;
            edge = R * k;
            line = Math.max(1, (int) Math.round(0.75 * dp * k));
            hl = Math.max(1, (int) Math.round(edge / 700));
            octaves = edge > 900 ? 4 : 3;
            deep = Math.max(2 * line, hl) + 1;
            out = new int[w * h];
            reg = new short[w * deep];
            zone = new byte[w * deep];
            rough = new float[w * deep];
        }

        /** where there were more points than the screen has, their middle color */
        Bitmap picture() {
            if (k != 2) return Bitmap.createBitmap(out, w, h, Bitmap.Config.ARGB_8888);
            int hw = w / 2, hh = h / 2;
            for (int j = 0; j < hh; j++) for (int i = 0; i < hw; i++) { // never ahead of what is still to be read
                int o = 2 * j * w + 2 * i, a = out[o], b = out[o + 1], c = out[o + w], d = out[o + w + 1];
                int aa = a >>> 24, ba = b >>> 24, ca = c >>> 24, da = d >>> 24, sum = aa + ba + ca + da;
                out[j * hw + i] = sum == 0 ? 0 : sum / 4 << 24 | ((a >> 16 & 255) * aa + (b >> 16 & 255) * ba + (c >> 16 & 255) * ca + (d >> 16 & 255) * da) / sum << 16
                        | ((a >> 8 & 255) * aa + (b >> 8 & 255) * ba + (c >> 8 & 255) * ca + (d >> 8 & 255) * da) / sum << 8 | ((a & 255) * aa + (b & 255) * ba + (c & 255) * ca + (d & 255) * da) / sum;
            }
            return Bitmap.createBitmap(hw * hh == out.length ? out : java.util.Arrays.copyOf(out, hw * hh), hw, hh, Bitmap.Config.ARGB_8888);
        }

        boolean work() {
            long until = System.nanoTime() + slice * 1000000L;
            while (row < h) {
                line(row++);
                if (System.nanoTime() > until) break;
            }
            return row >= h;
        }

        private void line(int j) {
            int base = j % deep * w, up = Math.floorMod(j - line, deep) * w, up2 = Math.floorMod(j - 2 * line, deep) * w, uph = Math.floorMod(j - hl, deep) * w;
            double vy = y0 + (j + 0.5) * sy, tx = tw / (2 * Math.PI), ty = th / Math.PI;
            float hill = (float) ((R * 2 > 2000 ? 1.4 : 2.2) * Math.max(1, edge / 420));
            for (int i = 0; i < w; i++) {
                int o = base + i;
                double vx = x0 + (i + 0.5) * sx, rr = vx * vx + vy * vy;
                if (rr >= 1) {
                    reg[o] = -1;
                    continue;
                }
                double vz = Math.sqrt(1 - rr), py = vy * clat + vz * slat, z1 = -vy * slat + vz * clat, px = vx * clon + z1 * slon, pz = -vx * slon + z1 * clon;
                double la = Math.asin(Math.max(-1, Math.min(1, py))), lo = PlanetMap.wrap(Math.atan2(px, pz));
                int at = Math.min(th - 1, (int) ((la + Math.PI / 2) * ty)) * tw + Math.min(tw - 1, (int) (lo * tx));
                int r = map.regionAt(lo, la, q), zn = plain[at] ? zones[at] : renderer.zoneAt(body, (float) lo, (float) la);
                float ro = hills(px, py, pz, octaves);
                reg[o] = (short) r;
                zone[o] = (byte) zn;
                rough[o] = ro;
                int le = i >= line && reg[o - line] >= 0 ? o - line : o, u = j >= line && reg[up + i] >= 0 ? up + i : o;
                boolean sea = zn == Civ.Z_OCEAN, coast = sea != (zone[le] == Civ.Z_OCEAN) || sea != (zone[u] == Civ.Z_OCEAN);
                int hle = i >= hl && reg[o - hl] >= 0 ? o - hl : o, hu = j >= hl && reg[uph + i] >= 0 ? uph + i : o;
                int col = ground(smooth(lo * tx - 0.5, (la + Math.PI / 2) * ty - 0.5), zn, r, ro, (2 * ro - rough[hle] - rough[hu]) * hill, coast);
                int other = reg[le] != r ? reg[le] : reg[u] != r ? reg[u] : -1;
                if (other < 0 && owner != null) { // a country's border is twice as wide
                    int a = i >= 2 * line ? reg[o - 2 * line] : -1, b = j >= 2 * line ? reg[up2 + i] : -1;
                    if (a >= 0 && owner[a] != owner[r]) other = a;
                    else if (b >= 0 && owner[b] != owner[r]) other = b;
                }
                col = shone(claimed(col, zn, r, other, coast, lo, la), vx, vy, vz);
                double a = (1 - rr) * 0.5 * edge;
                out[j * w + i] = (a >= 1 ? 0xFF000000 : (int) (255 * a) << 24) | col;
            }
        }

        private int smooth(double fx, double fy) {
            int xi = (int) Math.floor(fx), yi = Math.max(0, Math.min(th - 2, (int) Math.floor(fy))), a = Math.floorMod(xi, tw), b = Math.floorMod(xi + 1, tw), l = yi * tw;
            double kx = fx - xi, ky = Math.max(0, Math.min(1, fy - yi));
            return mix(mix(raw[l + a], raw[l + b], kx), mix(raw[l + tw + a], raw[l + tw + b], kx), ky);
        }
    }
}
