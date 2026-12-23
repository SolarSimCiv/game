package net.notaglitch.SolarSim;

import android.graphics.Canvas;
import android.graphics.DashPathEffect;
import android.graphics.Matrix;
import android.graphics.Paint;
import android.graphics.Path;

import java.util.ArrayList;
import java.util.Random;

/**
 * Hazard stars (galaxy gen 8+): a second population of stars that fills out the galaxy, in the arms and between them.
 * None of them is on the hyperlane web and none can be settled. A crewed star base reaches them with hardened satellites
 * flown straight across open space: a survey charts one, then mining rigs work its worlds for big hauls, while the star
 * does its best to destroy them. Magnetars are dead zones: no craft survives inside their field, or flies through it.
 */
final class Hazard {
    private Hazard() {
    }

    static final int MAGNETAR = 0, FLARE = 1;
    /** a magnetar's dead zone, in unscaled galaxy units */
    static final double FIELD = 45;

    static final String[] NAMES = {"Magnetar", "Flare Star", "Pulsar Graveyard", "Wolf-Rayet Star", "X-ray Binary", "Luminous Blue Variable",
            "Cataclysmic Variable", "Buried Protostar", "Carbon Star", "Shattered System", "Hypergiant", "Twin Furnace"};
    static final String[] DESCS = {
            "A neutron star whose magnetic field, a thousand trillion times Earth's, burns out every circuit nearby",
            "A restless red dwarf that throws out flares many times a day. Its scorched worlds are rich in metals",
            "A spinning pulsar sweeps its beams over the cinders of the worlds that survived its supernova",
            "A blazing star shedding its outer layers in a hurricane wind. Its giants are thick with fuel and exotic isotopes",
            "A black hole tearing a companion star apart. The infall glows hot enough to strip any hull, but the debris is priceless",
            "A giant star on the edge of tearing itself apart, wrapped in the shells of its past outbursts",
            "A white dwarf steals gas from a neighbour until it flashes into a nova. Between blasts, its worlds are open for mining",
            "A newborn star still buried in its dusty cocoon, blasting out jets of gas. Its forming giants are full of fuel",
            "A swollen red giant puffing out soot. Diamond rain falls on its worlds",
            "Worlds smashed to rubble by a passing star. Rich in ore, but the rubble never stops moving",
            "One of the largest stars in the galaxy, close to going supernova. Its radiation boils anything that lingers",
            "Two hot giants locked in a close dance, their winds colliding in a shock front between them"};
    /** what destroys craft there */
    static final String[] KILLER = {"magnetic field", "flares", "radiation beams", "stellar wind", "X-ray glare", "outbursts",
            "nova blasts", "jets", "soot storms", "drifting rubble", "radiation", "colliding winds"};
    static final int[] DANGER = {5, 2, 3, 4, 5, 4, 3, 2, 2, 3, 5, 4};
    static final double[] WEIGHT = {7, 16, 10, 8, 5, 6, 9, 12, 10, 9, 4, 7};
    static final boolean[] NOTECH = {true, false, false, false, false, false, false, false, false, false, false, false};
    static final String[][] SPECS = {
            {"S6:9000 P1.4:0.5:0 Xdust/0.3/1.1/70", "S6:10000 Xdust/0.35/1.4/90 Xbelt/2.2/2.8/40"},
            {"S0:2000 P0.6:1:5 P1.2:1.6:0 P2.6:9:7:m2", "S0:1800 P0.8:0.8:5 P1.5:2:1 Xbelt/2.2/2.8/50"},
            {"S6:11000 P0.9:0.8:0 P1.7:1.3:0 Xbelt/2.4/3.0/70", "S6:12000 P1.2:1.8:0 Xstarswarm/2.0/30"},
            {"S3:56000 P1.6:1.5:5 P3.2:16:7 Xdust/0.7/2.6/120", "S3:52000 P2.0:2.5:5:m1 Xdust/1.0/3.0/140"},
            {"S7:75000 Xdust/0.25/0.6/90 P2.4:3:5", "S7:70000 Xdust/0.3/0.5/80 Xcomets/8/0.8/3"},
            {"S3:57000 Xdust/0.8/3.0/160 P2.4:22:7:m2", "S3:55000 Xdust/0.6/2.4/150 P1.8:2:5 P3.4:16:8"},
            {"S5:12000 Xdust/0.4/1.0/70 P1.6:2:0 P3.0:12:8:m1", "S5:10000 P1.2:1.2:5 Xbelt/2.0/2.6/60"},
            {"S1:6000 Xdust/0.4/3.0/150 P1.6:3:5 P3.2:30:7", "S1:5000 Xdust/0.5/3.5/170 P2.2:12:8"},
            {"S1:8000 P1.3:3:1 P2.6:18:7:r Xbelt/1.8/2.2/50", "S1:7500 P1.0:2:1:m1 P2.2:1.4:6 P3.6:22:7:m3"},
            {"S0:2500 Xbelt/0.6/2.6/140 Xcomets/14/0.8/3 P3.0:6:8", "S1:5000 Xbelt/0.5/1.6/120 Xbelt/2.4/3.2/90 P4.0:14:7"},
            {"S3:58000 Xdust/1.2/3.8/200 P3.0:30:7", "S3:58500 Xdust/1.0/3.2/180 Xcomets/10/0.8/4"},
            {"B:30000:24000:60 P3.0:3:5 P4.5:20:7", "B:26000:20000:55 P3.2:2:6 Xdust/0.6/2.0/110"}};
    /** what one mining rig brings in per day: credits, food, metals, fuel, exotics, science */
    static final double[][] YIELD = {
            {0, 0, 0, 0, 0, 0},
            {4, 0, 18, 2, 0.6, 1},
            {6, 0, 16, 0, 3, 2},
            {8, 0, 8, 18, 5, 3},
            {12, 0, 14, 4, 10, 5},
            {6, 0, 6, 22, 6, 3},
            {6, 0, 15, 6, 3, 2},
            {3, 0, 6, 20, 1, 2},
            {14, 0, 12, 8, 1.5, 1},
            {4, 0, 26, 2, 1, 1},
            {10, 0, 8, 24, 8, 4},
            {6, 0, 14, 14, 4, 3}};
    /** science from charting each kind for the first time */
    static final double[] SURVEY_SCI = {600, 60, 140, 220, 360, 240, 150, 80, 70, 100, 320, 200};
    static final String[] SUFFIX = {"Maw", "Furnace", "Abyss", "Scar", "Pyre", "Shroud", "Rift", "Howl", "Ember", "Crucible"};
    static final double[] ARRIVE_LOSS = {0, 0.04, 0.10, 0.18, 0.28, 0.40};

    // what a hardened craft costs: credits, food, metals, fuel, exotics
    static final double[] SURVEY_COST = {120, 0, 120, 80, 4};
    static final double[] RIG_COST = {600, 60, 700, 300, 40};

    static void make(Galaxy.StarSys st, Random r) {
        String[] sp = SPECS[st.hz];
        Notables.buildSpec(st, sp[r.nextInt(sp.length)], r);
        st.habitable = false;
        st.special = -1;
        if (st.hz == MAGNETAR) st.color = 0xFFC69CFF;
    }

    static int danger(Galaxy.StarSys s) {
        return s == null || s.hz < 0 ? 0 : DANGER[s.hz];
    }

    static String dangerText(int d) {
        StringBuilder sb = new StringBuilder();
        for (int i = 0; i < 5; i++) sb.append(i < d ? '▲' : '△');
        return sb.toString();
    }

    // ================================================================= gameplay

    static double field(Galaxy g) {
        return FIELD * g.scale;
    }

    /** how far a hardened satellite flies from its star base, in galaxy units */
    static double range(Civ c, Galaxy g) {
        return (150 + (c.tech[Civ.T_FUSION] ? VanillaContent.techBonus(c, Civ.T_FUSION, "hazardRange", 70) : 0) + (c.tech[Civ.T_ANTIMATTER] ? VanillaContent.techBonus(c, Civ.T_ANTIMATTER, "hazardRange", 80) : 0)) * g.scale;
    }

    static double dist(Galaxy.StarSys a, Galaxy.StarSys b) {
        return Math.hypot(a.x - b.x, a.y - b.y);
    }

    /** the nearest working star base within reach of s (or -1) */
    static int source(Civ c, Galaxy g, Galaxy.StarSys s) {
        int best = -1;
        double bd = range(c, g) * (s.hz == MAGNETAR ? Magnetars.RANGE : 1);
        for (Civ.CraftRec k : c.crafts) {
            if (!c.baseActive(k) || k.sys < 0 || k.sys >= g.systems.size()) continue;
            double d = dist(g.systems.get(k.sys), s);
            if (d <= bd) {
                bd = d;
                best = k.sys;
            }
        }
        return best;
    }

    /** the nearest working star base at any distance (or -1) */
    static int nearestBase(Civ c, Galaxy g, Galaxy.StarSys s) {
        int best = -1;
        double bd = 1e18;
        for (Civ.CraftRec k : c.crafts) {
            if (!c.baseActive(k) || k.sys < 0 || k.sys >= g.systems.size()) continue;
            double d = dist(g.systems.get(k.sys), s);
            if (d < bd) {
                bd = d;
                best = k.sys;
            }
        }
        return best;
    }

    /** a magnetar whose dead zone lies across the way from a to b (or null) */
    static Galaxy.StarSys blocker(Galaxy g, Galaxy.StarSys a, Galaxy.StarSys b) {
        double f = field(g);
        double dx = b.x - a.x, dy = b.y - a.y, L2 = dx * dx + dy * dy;
        for (Galaxy.StarSys m : g.systems) {
            if (m.hz != MAGNETAR || m.merged || m == a || m == b) continue; // a Faraday craft can go to one, never through one
            double t = L2 <= 0 ? 0 : Math.max(0, Math.min(1, ((m.x - a.x) * dx + (m.y - a.y) * dy) / L2));
            if (Math.hypot(a.x + dx * t - m.x, a.y + dy * t - m.y) < f) return m;
        }
        return null;
    }

    static int days(Civ c, Galaxy g, Galaxy.StarSys a, Galaxy.StarSys b) {
        double d = 12 + dist(a, b) / g.scale * 0.4; // about 70 days at full reach
        if (c.tech[Civ.T_FUSION]) d *= VanillaContent.techBonus(c, Civ.T_FUSION, "hazardTravelMultiplier", 0.7);
        if (c.tech[Civ.T_ANTIMATTER]) d *= VanillaContent.techBonus(c, Civ.T_ANTIMATTER, "hazardTravelMultiplier", 0.7);
        return (int) Math.round(d);
    }

    static double[] cost(Civ c, Galaxy.StarSys s, boolean rig) {
        double[] k = (s != null && s.hz == MAGNETAR ? (rig ? Magnetars.RIG_COST : Magnetars.SURVEY_COST) : rig ? RIG_COST : SURVEY_COST).clone();
        k[2] *= (c.tech[Civ.T_NANOFAB] ? VanillaContent.techBonus(c, Civ.T_NANOFAB, "structuralsCostMultiplier", 0.7) : 1.0);
        return k;
    }

    /** why a craft can't go to s right now, or null if it can */
    static String why(Civ c, Galaxy g, Galaxy.StarSys s, boolean rig) {
        if (s.hz == MAGNETAR) { // late game only: Faraday Hulls is the one tech a magnetar asks for
            if (!c.tech[Civ.T_FARADAY]) return "Needs Faraday Hulls";
        } else {
            if (!c.tech[Civ.T_HZNAV]) return "Needs Hazard Navigation";
            if (rig && !c.tech[Civ.T_HZMINE]) return "Needs Hazard Mining Rigs";
        }
        if (rig && !c.hzCharted.contains(s.index)) return "Survey it first";
        int src = source(c, g, s);
        if (src < 0) return nearestBase(c, g, s) < 0 ? "Needs a crewed star base" : "Too far from your star bases";
        Galaxy.StarSys m = blocker(g, g.systems.get(src), s);
        if (m != null) return "Blocked by " + m.name + "'s dead zone";
        return null;
    }

    /** the chance a craft is lost arriving at a hazard of this type */
    static double arriveLoss(Civ c, int t) {
        return (t == MAGNETAR ? Magnetars.ARRIVE : ARRIVE_LOSS[DANGER[t]]) * c.hzShield();
    }

    /** what one rig at s brings in a day right now */
    static double[] yieldAt(Civ c, Galaxy.StarSys s) {
        if (s.mag < 0) return YIELD[s.hz];
        return Magnetars.YIELD[s.mag];
    }

    static int rigsAt(Civ c, int sys) {
        int n = 0;
        for (Civ.HzRig r : c.hzRigs) if (r.sys == sys) n++;
        return n;
    }

    /** launch a hardened survey or a mining rig from the nearest star base: the toast to show */
    static String send(Civ c, Galaxy g, Galaxy.StarSys s, boolean rig) {
        String no = why(c, g, s, rig);
        if (no != null) return no;
        double[] k = cost(c, s, rig);
        if (!c.afford(k)) return c.missing(k, 0);
        c.pay(k, 0);
        int src = source(c, g, s);
        Civ.Starship sh = new Civ.Starship();
        sh.kind = Civ.K_SURVEY;
        sh.hz = s.hz + 1;
        sh.job = rig ? 2 : 1;
        sh.from = src;
        sh.to = s.index;
        sh.total = sh.eta = days(c, g, g.systems.get(src), s);
        c.craftCounter++;
        sh.name = (rig ? "Rig " : "Hardened Survey ") + c.craftCounter + c.craftTag;
        sh.toName = s.name;
        c.transit.add(sh);
        Sfx.play(Sfx.LAUNCH);
        return sh.name + " left " + g.systems.get(src).name + " for " + s.name + " · " + Math.round(sh.eta) + " days off the lanes · "
                + Math.round(arriveLoss(c, s.hz) * 100) + "% risk on arrival" + (rig && s.hz == MAGNETAR ? " · the field wears it out in about " + Math.round(Magnetars.RIG_LIFE) + " days, if no starquake comes first" : "")
                + (rig && s.mag == Magnetars.HYBRID ? " · here starquakes come about every " + Math.round(Magnetars.HYBRID_QUAKE_DAYS) + " days, and the haul swings with the star, tripling when it glitches" : "");
    }

    /** hazard stars sorted nearest first to your star bases (or home) */
    static ArrayList<Galaxy.StarSys> list(Civ c, Galaxy g) {
        final ArrayList<Galaxy.StarSys> out = new ArrayList<>();
        ArrayList<Galaxy.StarSys> from = new ArrayList<>();
        for (Civ.CraftRec k : c.crafts) if (c.baseActive(k) && k.sys >= 0 && k.sys < g.systems.size()) from.add(g.systems.get(k.sys));
        if (from.isEmpty() && c.homeSys >= 0 && c.homeSys < g.systems.size()) from.add(g.systems.get(c.homeSys));
        final double[] d = new double[g.systems.size()];
        for (Galaxy.StarSys s : g.systems) {
            if (s.hz < 0 || s.merged) continue;
            double b = 1e18;
            for (Galaxy.StarSys f : from) b = Math.min(b, dist(f, s));
            d[s.index] = b;
            out.add(s);
        }
        java.util.Collections.sort(out, new java.util.Comparator<Galaxy.StarSys>() {
            @Override
            public int compare(Galaxy.StarSys a, Galaxy.StarSys b) {
                return Double.compare(d[a.index], d[b.index]);
            }
        });
        return out;
    }

    // ================================================================= the galaxy map

    /** hazard stars and magnetar dead zones, drawn under the lane stars */
    static void drawMap(SimView v, Canvas c, float w, float h) {
        Galaxy g = v.galaxy;
        if (g == null || g.hazCount == 0) return;
        Paint p = v.paint;
        float dp = v.dp;
        Civ civ = v.civ;
        float fr = (float) (field(g) * v.gzoom);
        boolean names = v.gzoom * 22.0d > 70.0f * dp;
        boolean marks = v.gzoom * 22.0d > 12.0f * dp;
        if (fr > 3 * dp) drawZones(v, c, g);
        v.text.setTextAlign(Paint.Align.CENTER);
        v.text.setTextSize(9.5f * dp);
        for (Galaxy.StarSys s : g.systems) {
            if (s.hz < 0 || s.merged) continue;
            float x = v.sX(s), y = v.sY(s);
            boolean zone = s.hz == MAGNETAR;
            float pad = zone ? fr + 4 : 20;
            if (x < -pad || y < -pad || x > w + pad || y > h + pad) continue;
            boolean charted = civ != null && civ.hzCharted.contains(s.index);
            int rigs = civ != null ? rigsAt(civ, s.index) : 0;
            p.setStyle(Paint.Style.FILL);
            float r = (zone ? 2.1f : 1.8f) * dp;
            if (marks) { // a warm, dangerous haze (zoomed out it would only clutter)
                p.setColor(zone ? 0x33A070FF : charted ? 0x33FFB45A : 0x26FF5A3C);
                c.drawCircle(x, y, r * 2.6f, p);
            } else r *= 0.75f;
            p.setColor((s.color & 0xFFFFFF) | (charted ? 0xFF000000 : 0x8C000000));
            c.drawCircle(x, y, r, p);
            if (marks) { // a small warning triangle
                p.setStyle(Paint.Style.STROKE);
                p.setStrokeWidth(0.9f * dp);
                p.setColor(zone ? 0xAAB48CFF : charted ? 0xCCFFB45A : 0x66FF6A4A);
                float t = r + 3.2f * dp;
                v.tmpPath.reset();
                v.tmpPath.moveTo(x, y - t);
                v.tmpPath.lineTo(x + t * 0.95f, y + t * 0.6f);
                v.tmpPath.lineTo(x - t * 0.95f, y + t * 0.6f);
                v.tmpPath.close();
                c.drawPath(v.tmpPath, p);
                p.setStyle(Paint.Style.FILL);
            }
            if (rigs > 0) {
                p.setColor(0xFFFFD24A);
                c.drawCircle(x + r + 4 * dp, y - r - 3 * dp, 1.8f * dp, p);
            }
            if (names || s == v.gSel) {
                v.text.setColor(zone ? 0x99B48CFF : charted ? 0xAAFFB45A : 0x66FF8A6A);
                c.drawText(s.name, x, y + r + 13 * dp, v.text);
            }
        }
        p.setStyle(Paint.Style.FILL);
    }
    // magnetar dead zones as one smooth shape: close fields merge (smooth union), like the spheres of influence
    static Galaxy zoneG;
    static Path zoneFill, zoneEdge;
    static final Matrix zoneM = new Matrix();

    static void buildZones(Galaxy g) {
        if (zoneG == g && zoneFill != null) return;
        zoneG = g;
        zoneFill = new Path();
        zoneEdge = new Path();
        double F = field(g), kb = 14 * g.scale, ext = g.extent() * 1.08 + F * 2;
        int N = (int) Math.max(64, Math.min(520, Math.ceil(2 * ext / (F / 7))));
        int M = N + 1;
        double cell = 2 * ext / N;
        float[] hs = new float[M * M];
        boolean any = false;
        for (Galaxy.StarSys st : g.systems) {
            if (st.hz != MAGNETAR || st.merged) continue;
            any = true;
            double rr = F + 7 * kb;
            int gx0 = (int) Math.floor((st.x - rr + ext) / cell), gx1 = (int) Math.ceil((st.x + rr + ext) / cell);
            int gy0 = (int) Math.floor((st.y - rr + ext) / cell), gy1 = (int) Math.ceil((st.y + rr + ext) / cell);
            for (int gy = Math.max(0, gy0); gy <= Math.min(N, gy1); gy++) {
                double y = -ext + gy * cell;
                for (int gx = Math.max(0, gx0); gx <= Math.min(N, gx1); gx++) {
                    double x = -ext + gx * cell;
                    hs[gy * M + gx] += (float) Math.exp(-(Math.hypot(x - st.x, y - st.y) - F) / kb);
                }
            }
        }
        if (!any) return;
        float[] sv = new float[M * M];
        for (int i = 0; i < sv.length; i++) sv[i] = hs[i] <= 1e-9f ? -1e9f : (float) (kb * Math.log(hs[i])); // > 0 inside
        CivView.contour(sv, N, -ext, cell, zoneFill, zoneEdge);
    }

    static final MapLayer zoneLayer = new MapLayer();

    static void drawZones(SimView v, Canvas c, Galaxy g) {
        buildZones(g);
        if (zoneFill.isEmpty()) return;
        float z = (float) v.gzoom;
        zoneM.setValues(new float[]{v.gRotC * z, -v.gRotS * z, (float) (-v.gcx * z + v.getWidth() / 2.0), v.gRotS * z, v.gRotC * z, (float) (-v.gcy * z + v.getHeight() / 2.0), 0, 0, 1});
        // a wide glow and a dashed edge round the whole map were redrawn every frame: they are cached as an image
        zoneLayer.draw(c, v.getWidth(), v.getHeight(), zoneM, g, zoneFill, 0, 0, 3, (cv, m, step, zm, soft) -> paintZones(v, cv, m, zm, step));
    }

    /** the magnetar zones' tint (step 0), glow (1) and dashed edge (2) through m, with line widths for zoom z */
    static void paintZones(SimView v, Canvas c, android.graphics.Matrix m, float z, int step) {
        float dp = v.dp, px = dp / z;
        Paint p = v.paint;
        c.save();
        c.concat(m);
        p.setStyle(step == 0 ? Paint.Style.FILL : Paint.Style.STROKE);
        p.setStrokeJoin(Paint.Join.ROUND);
        if (step == 0) {
            p.setColor(0x12A060FF);
        } else if (step == 1) {
            p.setStrokeWidth(6 * px); // a faint glow just inside the edge
            p.setColor(0x10A060FF);
        } else {
            p.setStrokeWidth(1.1f * px);
            p.setColor(0x669070FF);
            p.setPathEffect(new DashPathEffect(new float[]{5 * px, 5 * px}, 0));
        }
        c.drawPath(step == 0 ? zoneFill : zoneEdge, p);
        p.setPathEffect(null);
        p.setStyle(Paint.Style.FILL);
        c.restore();
    }
}
