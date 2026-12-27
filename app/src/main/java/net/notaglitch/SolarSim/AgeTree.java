package net.notaglitch.SolarSim;

import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.DashPathEffect;
import android.graphics.LinearGradient;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.RectF;
import android.graphics.Shader;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Random;
import net.notaglitch.solarsim.api.ModId;
import net.notaglitch.solarsim.api.registry.AgeDef;
import net.notaglitch.solarsim.api.registry.AtlasDef;
import net.notaglitch.SolarSim.mods.GameContentRegistry.BuildingDef;
import net.notaglitch.solarsim.api.registry.TechDef;

/**
 * The Technology Atlas of a mod that has a look of its own (an {@link AtlasDef}) and of the ages before space travel.
 * {@link TechTreeMap} hands everything over to it while it is open, so the game's galaxy knows nothing of it.
 */
final class AgeTree {
    static final int GALAXY = 51011, OPEN = 51020, MOST = 8;
    /** from one technology to the next, along the tree and across it, and how many stand side by side */
    private static final float ALONG = 178, ACROSS = 128, R = 41;
    private static final int ROWS = 6;
    /** pixels of a pattern's picture; less where memory is short */
    static int tilePixels = 512;

    private final CivView view;
    private final Paint p = new Paint(Paint.ANTI_ALIAS_FLAG), pic = new Paint(Paint.FILTER_BITMAP_FLAG);
    private final Path path = new Path();
    private final RectF box = new RectF();

    /** the mod whose tree was opened from the galaxy, or null */
    private String mod;
    private AtlasDef def;
    private List<TechDef> nodes = List.of();
    private float[] x = new float[0], y = new float[0], lit = new float[0];
    private int[] part = new int[0];
    private int[][] before = new int[0][];
    /** where each part begins and ends along the tree, and how far the tree reaches across it */
    private float[] from = new float[0], to = new float[0];
    private float left, right, top, bottom;

    private float width, height, density, header, card, zoom = 1, panX, panY, least = 0.1f;
    private boolean placed;
    private ModId chosen;
    private boolean reveal;

    AgeTree(CivView view) { this.view = view; }

    // ---------------------------------------------------------------- which tree

    /** whether this is what Research shows now */
    boolean open() {
        if (view.civ == null) return false;
        if (Homeland.on(view.civ)) return true;
        if (mod != null && atlas(mod) == null) mod = null;
        return mod != null;
    }

    static AtlasDef atlas(String mod) {
        var reg = GameModes.registry();
        return reg == null ? null : reg.atlas(mod);
    }

    /** the mods with a tree of their own that can be opened beside the galaxy */
    static List<String> beside(Civ c) {
        ArrayList<String> out = new ArrayList<>();
        for (TechDef t : ModGameplay.techs()) {
            String m = t.id().namespace();
            if (out.size() < MOST && !out.contains(m) && atlas(m) != null && !Ages.locked(c, m) && (t.age() == null || known(c, m))) out.add(m);
        }
        return out;
    }

    private static boolean known(Civ c, String mod) { return Ages.aged(c) && c.modState.gameMode.startsWith(mod + ":"); }

    void choose(String mod) {
        this.mod = mod;
        def = null;
        placed = false;
        chosen = null;
    }

    void toGalaxy() { choose(null); }

    /** the tree of a game mode whose mod has none: its ages from left to right */
    private static AtlasDef plain(Civ c, String mod) {
        String[] patterns = {"cave", "clay", "bronze", "papyrus", "manuscript", "engraving", "blueprint", "grid"}, shapes = {"circle", "tablet", "hexagon", "arch", "shield", "square", "gear", "circle"};
        int[] tops = {0xFF2B211B, 0xFF4A3223, 0xFF2E3A33, 0xFF5A4A2C, 0xFF3C2A35, 0xFF2C3440, 0xFF14304F, 0xFF131C36};
        ArrayList<AtlasDef.Part> parts = new ArrayList<>();
        int i = 0;
        for (AgeDef a : Ages.all(c)) {
            int k = i++ % patterns.length;
            parts.add(new AtlasDef.Part(a.name(), a.id(), List.of(), tops[k], TechTreeMap.mix(tops[k], 0xFF000000, 0.45f), patterns[k], 0x38FFFFFF, shapes[k], List.of(),
                    a.accent(), 0xFFF2E8D0, "curved", 0x90FFFFFF, false, List.of()));
            if (parts.size() == 24) break;
        }
        if (parts.isEmpty()) parts.add(new AtlasDef.Part("", null, List.of(), 0xFF101830, 0xFF05070F, "grid", 0x30FFFFFF, "circle", List.of(), 0xFF3A6EA5, 0xFFFFFFFF, "curved", 0x80FFFFFF, false, List.of()));
        return new AtlasDef(ModId.of(mod + ":ages"), "Technologies", "timeline", parts, Map.of());
    }

    // ---------------------------------------------------------------- where everything stands

    private void update() {
        Civ c = view.civ;
        Ages.speak(c);
        AtlasDef d;
        List<TechDef> now = new ArrayList<>();
        if (Homeland.on(c)) {
            String mode = c.modState.gameMode, m = mode.indexOf(':') > 0 ? mode.substring(0, mode.indexOf(':')) : "solarsim";
            d = atlas(m);
            if (d == null) d = def != null && def.id().path().equals("ages") && def.id().namespace().equals(m) && def.parts().size() == Math.max(1, Math.min(24, Ages.all(c).size())) ? def : plain(c, m);
            now = ModGameplay.techs(c);
        } else {
            d = atlas(mod);
            for (TechDef t : ModGameplay.techs()) if (t.id().namespace().equals(mod) && (t.age() == null || known(c, mod))) now.add(t);
        }
        if (d.equals(def) && now.equals(nodes)) return;
        boolean other = !d.equals(def);
        def = d;
        nodes = now;
        arrange();
        lit = new float[nodes.size()];
        java.util.Arrays.fill(lit, -1);
        if (other) placed = false;
        if (index(chosen) < 0) chosen = null;
    }

    private int index(ModId id) {
        if (id != null) for (int i = 0; i < nodes.size(); i++) if (nodes.get(i).id().equals(id)) return i;
        return -1;
    }

    /** Puts every technology after those it needs, part by part, and beside them where there is room. */
    private void arrange() {
        int n = nodes.size(), parts = def.parts().size();
        x = new float[n];
        y = new float[n];
        part = new int[n];
        before = new int[n][];
        from = new float[parts];
        to = new float[parts];
        Map<ModId, Integer> at = new HashMap<>();
        for (int i = 0; i < n; i++) at.put(nodes.get(i).id(), i);
        for (int i = 0; i < n; i++) {
            part[i] = def.partOf(nodes.get(i));
            int k = 0;
            int[] b = new int[nodes.get(i).prerequisites().size()];
            for (ModId q : nodes.get(i).prerequisites()) if (at.containsKey(q)) b[k++] = at.get(q);
            before[i] = java.util.Arrays.copyOf(b, k);
        }
        boolean rings = def.layout().equals("rings");
        float[] across = new float[n];
        float along = 0;
        for (int q = 0; q < parts; q++) {
            int[] column = new int[n];
            java.util.Arrays.fill(column, -1);
            ArrayList<ArrayList<Integer>> columns = new ArrayList<>();
            int left = 0;
            for (int i = 0; i < n; i++) if (part[i] == q) left++;
            from[q] = along;
            while (left > 0) { // a column at a time: what its own part has made ready
                int col = columns.size(), room = rings ? Math.max(1, (int) (2 * Math.PI * ring(along, col, q)  / 150)) : ROWS;
                ArrayList<Integer> now = new ArrayList<>();
                for (int pass = 0; pass < 2 && now.isEmpty(); pass++) // the second is for technologies that need each other: never left out
                    for (int i = 0; i < n && now.size() < room; i++) {
                        if (part[i] != q || column[i] >= 0) continue;
                        boolean ready = true;
                        for (int b : before[i]) if (part[b] == q && (column[b] < 0 || column[b] == col)) ready = false;
                        if (ready || pass == 1) {
                            now.add(i);
                            if (pass == 1) break;
                        }
                    }
                float[] want = new float[n];
                for (int i : now) {
                    column[i] = col;
                    float sum = 0;
                    for (int b : before[i]) sum += across[b];
                    want[i] = before[i].length == 0 ? 0 : sum / before[i].length;
                }
                now.sort((a, b) -> want[a] != want[b] ? Float.compare(want[a], want[b]) : nodes.get(a).id().toString().compareTo(nodes.get(b).id().toString()));
                if (rings) around(now, across, ring(along, col, q));
                else for (int k = 0; k < now.size(); k++) across[now.get(k)] = k - (now.size() - 1) / 2f + (now.size() == 1 && col % 2 == 1 && columns.get(col - 1).size() == 1 ? 0.35f : 0);
                columns.add(now);
                left -= now.size();
            }
            float pad = rings ? 0 : ALONG * 0.48f;
            for (int col = 0; col < columns.size(); col++) for (int i : columns.get(col)) {
                float a = along + pad + (col + 0.5f) * ALONG;
                switch (def.layout()) {
                    case "tree": x[i] = across[i] * ALONG; y[i] = -a * 0.86f; break;
                    case "rings": {
                        double r = ring(along, col, q), turn = across[i] * 2 * Math.PI - Math.PI / 2;
                        x[i] = (float) (r * Math.cos(turn));
                        y[i] = (float) (r * Math.sin(turn));
                        break;
                    }
                    default: x[i] = a; y[i] = across[i] * ACROSS;
                }
            }
            along += Math.max(1, columns.size()) * ALONG + 2 * pad;
            to[q] = along;
        }
        for (int i = 0; i < n; i++) {
            AtlasDef.Place s = def.places().get(nodes.get(i).id());
            if (s != null) {
                x[i] = (float) s.x() * ALONG;
                y[i] = (float) s.y() * ACROSS;
            }
        }
        left = top = Float.MAX_VALUE;
        right = bottom = -Float.MAX_VALUE;
        for (int i = 0; i < n; i++) {
            left = Math.min(left, x[i]);
            right = Math.max(right, x[i]);
            top = Math.min(top, y[i]);
            bottom = Math.max(bottom, y[i]);
        }
        if (n == 0) left = right = top = bottom = 0;
    }

    /** In a ring, everything stands in the direction of what it needs, and moves aside where that is taken. In turns, 0 to 1 */
    private void around(List<Integer> now, float[] turn, float r) {
        int n = now.size(), free = 0;
        double[] at = new double[n];
        for (int k = 0; k < n; k++) {
            double sx = 0, sy = 0;
            for (int b : before[now.get(k)]) if (Math.hypot(x[b], y[b]) > 1) {
                sx += Math.cos(turn[b] * 2 * Math.PI);
                sy += Math.sin(turn[b] * 2 * Math.PI);
            }
            at[k] = Math.hypot(sx, sy) < 0.05 ? (free++ * 0.382 + r * 0.0007) % 1 : (Math.atan2(sy, sx) / (2 * Math.PI) + 1) % 1; // those that need nothing are spread out
        }
        double gap = Math.min(0.96 / n, r <= 0 ? 1 : 158 / (2 * Math.PI * r));
        for (int pass = 0; pass < 200; pass++) {
            boolean moved = false;
            for (int a = 0; a < n; a++) for (int b = 0; b < a; b++) {
                double d = at[a] - at[b];
                d -= Math.rint(d);
                if (Math.abs(d) >= gap * 0.999) continue;
                double push = (gap - Math.abs(d)) / 2 * (d >= 0 ? 1 : -1);
                at[a] += push;
                at[b] -= push;
                moved = true;
            }
            if (!moved) break;
            if (pass == 199) for (int k = 0; k < n; k++) at[k] = (double) k / n;
        }
        for (int k = 0; k < n; k++) {
            turn[now.get(k)] = (float) (at[k] - Math.floor(at[k]));
            double t = turn[now.get(k)] * 2 * Math.PI - Math.PI / 2;
            x[now.get(k)] = (float) (r * Math.cos(t)); // the next ring looks at where these are
            y[now.get(k)] = (float) (r * Math.sin(t));
        }
    }

    /** how far out a ring is. The first technology of all stands in the middle */
    private static float ring(float along, int col, int part) { return part == 0 && col == 0 ? 0 : along + (col + (part == 0 ? 0 : 0.5f)) * ALONG; }

    private float sx(float wx) { return width / 2 + panX + wx * zoom * density; }
    private float sy(float wy) { return (header + height) / 2 + panY + wy * zoom * density; }

    private float fit() {
        float w = right - left + 2.2f * ALONG, h = bottom - top + 2.2f * ACROSS;
        return Math.max(0.04f, Math.min(1, Math.min(width / (w * density), (height - header) / (h * density))));
    }

    /** the part it is about now: of the present age, or the first with something left to find */
    private int partNow() {
        AgeDef a = Ages.now(view.civ);
        for (int q = 0; q < def.parts().size(); q++) {
            if (a != null && a.id().equals(def.parts().get(q).age())) return q;
            if (a == null) for (int i = 0; i < nodes.size(); i++) if (part[i] == q && !ModGameplay.unlocked(view.civ, nodes.get(i).id())) return q;
        }
        return 0;
    }

    void reset() {
        if (nodes.isEmpty()) return;
        int q = partNow();
        float l = Float.MAX_VALUE, r = -l, t = l, b = -l;
        for (int i = 0; i < nodes.size(); i++) if (part[i] == q) {
            l = Math.min(l, x[i]);
            r = Math.max(r, x[i]);
            t = Math.min(t, y[i]);
            b = Math.max(b, y[i]);
        }
        if (l > r) { l = left; r = right; t = top; b = bottom; }
        zoom = Math.max(least, Math.min(1.05f, Math.min(width / ((r - l + 1.4f * ALONG) * density), (height - header - card) / ((b - t + 2.1f * ACROSS) * density))));
        zoom = Math.max(zoom, Math.min(1.05f, 0.5f)); // names can always be read
        panX = -(l + r) / 2 * zoom * density;
        panY = -(t + b) / 2 * zoom * density;
        chosen = null;
    }

    void pan(float dx, float dy) {
        panX += dx;
        panY += dy;
        clamp();
    }

    /** some of the tree always stays on the screen */
    private void clamp() {
        float k = zoom * density;
        panX = within(panX, left, right, k, width, ALONG);
        panY = within(panY, top, bottom, k, height - header, ACROSS);
    }

    /** one that fits stays on the screen whole; a larger one can be moved until its end is near the middle */
    private static float within(float pan, float from, float to, float k, float room, float margin) {
        float a = -(from - margin) * k - room / 2, b = -(to + margin) * k + room / 2;
        if (a > b) {
            float more = room * 0.3f;
            a = -to * k - more;
            b = -from * k + more;
        }
        return Math.max(a, Math.min(b, pan));
    }

    void zoomAt(float factor, float fx, float fy) {
        float old = zoom, mx = width / 2, my = (header + height) / 2;
        zoom = Math.max(least, Math.min(2.3f, old * factor));
        float k = zoom / old;
        panX = fx - mx - (fx - mx - panX) * k;
        panY = fy - my - (fy - my - panY) * k;
        clamp();
    }

    // ---------------------------------------------------------------- for controllers and touch

    boolean isNode(int id) { return id >= TechTreeMap.MOD_NODE && id < TechTreeMap.MOD_NODE + nodes.size(); }
    boolean cardOpen() { return chosen != null; }
    boolean cardOf(int id) { return isNode(id) && nodes.get(id - TechTreeMap.MOD_NODE).id().equals(chosen); }
    void closeCard() { chosen = null; }
    void revealSelected() { reveal = true; }

    private TechDef selected() {
        int i = index(chosen);
        return i < 0 ? null : nodes.get(i);
    }

    ModId chosen() { return chosen; }

    /** for tests: no technology stands on another */
    void apart() {
        for (int i = 0; i < nodes.size(); i++) for (int k = 0; k < i; k++)
            if (Math.hypot(x[i] - x[k], y[i] - y[k]) < 2 * R) throw new AssertionError(nodes.get(i).id() + " stands on " + nodes.get(k).id());
    }

    boolean canStart() { return selected() != null && view.canResearchMod(selected()); }
    void start() { if (canStart()) view.researchMod(selected()); }

    void nodes(PadInput pad, ArrayList<PadInput.Spot> out) {
        for (int i = 0; i < nodes.size(); i++) pad.addNode(out, TechTreeMap.MOD_NODE + i, sx(x[i]), sy(y[i]), R * zoom * density);
    }

    void show(int id) {
        if (!isNode(id)) return;
        int i = id - TechTreeMap.MOD_NODE;
        float px = sx(x[i]), py = sy(y[i]), low = height * 0.62f, high = header + height * 0.12f;
        if (cardOpen()) low = Math.min(low, height - card - 14 * density - R * zoom * density);
        if (low < high) low = high = Math.max(header + 2 * density, (header + height - card - 12 * density) / 2);
        panX += Math.max(0, width * 0.2f - px) - Math.max(0, px - width * 0.8f);
        panY += Math.max(0, high - py) - Math.max(0, py - low);
    }

    /** whether a button of this id may be pressed there: the technologies are only as large as they look */
    boolean hit(int id, float px, float py) {
        if (!isNode(id)) return id >= TechTreeMap.CENTER && id < TechTreeMap.CENTER + 100 && id != TechTreeMap.CENTER;
        int i = id - TechTreeMap.MOD_NODE;
        return Math.hypot(px - sx(x[i]), py - sy(y[i])) <= R * zoom * density * 1.1;
    }

    void onUi(int id) {
        if (isNode(id)) {
            chosen = nodes.get(id - TechTreeMap.MOD_NODE).id();
            return;
        }
        switch (id) {
            case TechTreeMap.MOD_RESEARCH: start(); break;
            case TechTreeMap.RESET: reset(); break;
            case TechTreeMap.ZOOM_IN: zoomAt(1.35f, width / 2, height / 2); break;
            case TechTreeMap.ZOOM_OUT: zoomAt(1 / 1.35f, width / 2, height / 2); break;
            case GALAXY: toGalaxy(); break;
            case TechTreeMap.CLOSE: view.overlay = CivView.O_NONE; break;
            default: break;
        }
    }

    float headerH() { return header; }
    float cardH() { return card; }

    // ---------------------------------------------------------------- drawing

    void draw(Canvas c, float w, float h, TechTreeMap bar) {
        update();
        boolean turned = width != w || height != h;
        width = w;
        height = h;
        density = view.v.dp;
        header = (w >= 560 * density ? 55 : 100) * density;
        card = selected() == null ? 0 : Math.min((60 + 17 * rows(selected(), bar).size()) * density, h - header - 16 * density);
        least = Math.min(0.5f, fit());
        if (zoom < least) zoom = least;
        if (!placed || turned) {
            placed = true;
            ModId was = chosen;
            reset();
            chosen = was;
        }
        if (reveal) {
            reveal = false;
            show(TechTreeMap.MOD_NODE + index(chosen));
        }
        for (int i = 0; i < nodes.size(); i++) {
            float to = ModGameplay.unlocked(view.civ, nodes.get(i).id()) ? 1 : 0;
            lit[i] = lit[i] < 0 ? to : lit[i] + (to - lit[i]) * 0.06f;
        }
        c.save();
        c.clipRect(0, header, w, h);
        background(c);
        links(c);
        for (int i = 0; i < nodes.size(); i++) node(c, i);
        titles(c);
        c.restore();
        bar(c, bar);
        if (chosen != null) details(c, bar);
    }

    private AtlasDef.Part look(int q) { return def.parts().get(q); }

    /** parts of ages still to come lie in the dark */
    private boolean ahead(int q) {
        if (!Homeland.on(view.civ) || look(q).age() == null) return false;
        List<AgeDef> all = Ages.all(view.civ);
        for (int i = 0; i < all.size(); i++) if (all.get(i).id().equals(look(q).age())) return i > view.civ.modState.home.age;
        return false;
    }

    private static int clear(int color, float k) { return (int) ((color >>> 24) * k) << 24 | color & 0xFFFFFF; }

    private void gradient(Canvas c, float l, float t, float r, float b, int above, int below, float t0, float t1) {
        p.setStyle(Paint.Style.FILL);
        p.setColor(0xFFFFFFFF);
        p.setShader(new LinearGradient(0, t0, 0, Math.max(t0 + 1, t1), above, below, Shader.TileMode.CLAMP));
        c.drawRect(l, t, r, b, p);
        p.setShader(null);
    }

    private void background(Canvas c) {
        int n = def.parts().size();
        float k = zoom * density;
        switch (def.layout()) {
            case "rings": {
                p.setStyle(Paint.Style.FILL);
                AtlasDef.Part out = look(n - 1);
                gradient(c, 0, header, width, height, out.top(), out.bottom(), header, height);
                for (int q = n - 1; q >= 0; q--) {
                    float r = q == n - 1 ? (float) Math.hypot(width, height) * 2 : to[q] * k;
                    c.save();
                    if (q < n - 1) {
                        path.reset();
                        path.addCircle(sx(0), sy(0), r, Path.Direction.CW);
                        c.clipPath(path);
                    }
                    AtlasDef.Part a = look(q);
                    gradient(c, 0, header, width, height, a.top(), a.bottom(), Math.max(header, sy(0) - r), Math.min(height, sy(0) + r));
                    pattern(c, a, 0, header, width, height);
                    if (ahead(q)) dim(c, 0, header, width, height);
                    c.restore();
                    if (q < n - 1) {
                        p.setStyle(Paint.Style.STROKE);
                        p.setStrokeWidth(2 * density);
                        p.setColor(clear(a.edge(), 0.4f));
                        c.drawCircle(sx(0), sy(0), r, p);
                        p.setStyle(Paint.Style.FILL);
                    }
                }
                art(c, 0, sx(0), sy(0));
                break;
            }
            case "custom": {
                gradient(c, 0, header, width, height, look(0).top(), look(0).bottom(), header, height);
                pattern(c, look(0), 0, header, width, height);
                for (int q = 1; q < n; q++) {
                    float[] b = bounds(q);
                    if (b == null || sx(b[2]) < 0 || sx(b[0]) > width || sy(b[3]) < header || sy(b[1]) > height) continue;
                    float l = Math.max(0, sx(b[0])), r = Math.min(width, sx(b[2])), t = Math.max(header, sy(b[1])), d = Math.min(height, sy(b[3]));
                    c.save();
                    path.reset();
                    path.addRoundRect(new RectF(sx(b[0]), sy(b[1]), sx(b[2]), sy(b[3])), 40 * k, 40 * k, Path.Direction.CW);
                    c.clipPath(path);
                    gradient(c, l, t, r, d, look(q).top(), look(q).bottom(), sy(b[1]), sy(b[3]));
                    pattern(c, look(q), l, t, r, d);
                    if (ahead(q)) dim(c, l, t, r, d);
                    c.restore();
                    art(c, q, sx((b[0] + b[2]) / 2), sy((b[1] + b[3]) / 2));
                }
                break;
            }
            default: {
                boolean up = def.layout().equals("tree");
                float soft = Math.min(68 * density, ALONG * 0.36f * k);
                for (int q = 0; q < n; q++) {
                    float a = q == 0 ? (up ? height : 0) : edge(from[q], up), b = q == n - 1 ? (up ? header : width) : edge(to[q], up);
                    float l = up ? 0 : Math.max(0, a), r = up ? width : Math.min(width, b), t = up ? Math.max(header, b) : header, d = up ? Math.min(height, a) : height;
                    if (l >= r || t >= d) continue;
                    AtlasDef.Part s = look(q);
                    float t0 = up ? edge(to[q], true) : header, t1 = up ? edge(from[q], true) : height;
                    gradient(c, l, t, r, d, s.top(), s.bottom(), t0, t1);
                    float in = 0.5f * soft;
                    if (up) pattern(c, s, 0, Math.max(header, b + (q == n - 1 ? 0 : in)), width, Math.min(height, a - (q == 0 ? 0 : in)));
                    else pattern(c, s, Math.max(0, a + (q == 0 ? 0 : in)), header, Math.min(width, b - (q == n - 1 ? 0 : in)), height);
                    art(c, q, up ? width / 2 : (edge(from[q], false) + edge(to[q], false)) / 2, up ? (edge(from[q], true) + edge(to[q], true)) / 2 : (header + height) / 2);
                    if (ahead(q)) dim(c, l, t, r, d);
                }
                // each part fades into the next, centered symmetrically on the boundary
                for (int q = 0; q + 1 < n; q++) {
                    float at = edge(to[q], up);
                    if (at < (up ? header : 0) - soft || at > (up ? height : width) + soft) continue;
                    AtlasDef.Part s = look(q), o = look(q + 1);
                    boolean darker = ahead(q + 1);
                    int steps = 9;
                    for (int i = 0; i < steps; i++) {
                        float f = (i + 1f) / (steps + 1), one = soft / steps;
                        int hi = shade(o.top(), darker), lo = shade(o.bottom(), darker);
                        if (up) { // the parts' own colors meet here: the lower edge of the next one over the upper edge of this one
                            p.setColor(clear(lo, f));
                            float y1 = at + soft * 0.5f - i * one;
                            c.drawRect(0, y1 - one, width, y1, p);
                        } else {
                            float x0 = at - soft * 0.5f + i * one;
                            gradient(c, x0, header, x0 + one, height, clear(hi, f), clear(lo, f), header, height);
                        }
                    }
                }
            }
        }
    }

    private static int shade(int color, boolean dark) { return dark ? TechTreeMap.mix(color, color & 0xFF000000 | 0x04060C, 0.45f) : color; }
    private float edge(float along, boolean up) { return up ? sy(-along * 0.86f) : sx(along); }

    private void dim(Canvas c, float l, float t, float r, float b) {
        p.setColor(0x7304060C);
        c.drawRect(l, t, r, b, p);
    }

    /** the ground a part covers when every technology has its own place */
    private float[] bounds(int q) {
        float l = Float.MAX_VALUE, r = -l, t = l, b = -l;
        for (int i = 0; i < nodes.size(); i++) if (part[i] == q) {
            l = Math.min(l, x[i]);
            r = Math.max(r, x[i]);
            t = Math.min(t, y[i]);
            b = Math.max(b, y[i]);
        }
        return l > r ? null : new float[]{l - ALONG * 0.6f, t - ACROSS * 0.9f, r + ALONG * 0.6f, b + ACROSS * 0.8f};
    }

    private void art(Canvas c, int q, float cx, float cy) {
        AtlasDef.Part a = look(q);
        var art = CivView.art();
        if (a.art().isEmpty() || art == null) return;
        float half = 1.9f * ALONG * zoom * density;
        if (cx + half < 0 || cx - half > width || cy + half < header || cy - half > height) return;
        Bitmap b = art.backdrop(def.id(), q, a.art(), 2 * half);
        if (b != null) c.drawBitmap(b, null, new RectF(cx - half, cy - half, cx + half, cy + half), pic);
    }

    // ---- patterns: a square that repeats, drawn once ----

    private final LinkedHashMap<String, Bitmap> tiles = new LinkedHashMap<>(16, 0.75f, true);

    private void pattern(Canvas c, AtlasDef.Part a, float l, float t, float r, float b) {
        if (a.pattern().equals("none") || l >= r || t >= b || a.ink() >>> 24 == 0) return;
        String key = a.pattern() + a.ink();
        Bitmap tile = tiles.get(key);
        if (tile == null) {
            tile = bake(a.pattern(), a.ink());
            tiles.put(key, tile);
            if (tiles.size() > 10) tiles.remove(tiles.keySet().iterator().next());
        }
        float side = 340 * density, ox = panX % side, oy = panY % side;
        c.save();
        c.clipRect(l, t, r, b);
        for (float ty = oy + (float) Math.floor((t - oy) / side) * side; ty < b; ty += side)
            for (float tx = ox + (float) Math.floor((l - ox) / side) * side; tx < r; tx += side)
                c.drawBitmap(tile, null, new RectF(tx, ty, tx + side, ty + side), pic);
        c.restore();
    }

    private interface Marks { void draw(Canvas c, Random r); }

    /** a pattern is worked out on a square of 100, and all that crosses an edge comes in again at the other side */
    static Bitmap bake(String name, int ink) {
        int px = tilePixels;
        Bitmap out = Bitmap.createBitmap(px, px, Bitmap.Config.ARGB_8888);
        Canvas c = new Canvas(out);
        Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
        p.setStrokeCap(Paint.Cap.ROUND);
        Path path = new Path();
        c.save();
        c.scale(px / 100f, px / 100f);
        Marks m = marks(name, ink, p, path);
        for (int dx = -1; dx <= 1; dx++) for (int dy = -1; dy <= 1; dy++) {
            c.save();
            c.translate(dx * 100, dy * 100);
            m.draw(c, new Random(name.hashCode()));
            c.restore();
        }
        c.restore();
        return out;
    }

    private static Marks marks(String name, int ink, Paint p, Path path) {
        switch (name) {
            case "cave": return (c, r) -> { // rough stone, herds and hands
                line(p, clear(ink, 0.35f), 0.5f);
                for (int i = 0; i < 16; i++) wobble(c, p, path, r.nextFloat() * 100, r.nextFloat() * 100, 10 + r.nextFloat() * 18, r.nextDouble() * 6.3, r);
                for (int i = 0; i < 4; i++) beast(c, p, path, ink, 14 + i % 2 * 48 + r.nextFloat() * 14, 16 + i / 2 * 50 + r.nextFloat() * 14, 0.8f + r.nextFloat() * 0.5f, i % 2 == 0 ? 1 : -1);
                hand(c, p, ink, 84, 14, 1);
                hand(c, p, ink, 8, 58, 0.8f);
                fill(p, clear(ink, 0.7f));
                for (int i = 0; i < 9; i++) c.drawCircle(38 + i * 3.4f, 47 + (float) Math.sin(i) * 1.4f, 0.7f, p);
            };
            case "clay": return (c, r) -> { // rows of wedges pressed with a reed, and cracks
                for (int row = 0; row < 6; row++) {
                    float y = 6 + row * 16.6f, x = 3;
                    while (x < 96) {
                        int kind = r.nextInt(5);
                        if (kind == 4) { x += 6; continue; }
                        fill(p, ink);
                        wedge(c, p, path, x, y, kind == 1 ? 0 : 1.57f, 6.5f);
                        if (kind == 2) wedge(c, p, path, x + 2.6f, y, 1.57f, 6.5f);
                        if (kind == 3) wedge(c, p, path, x - 0.5f, y + 5, 0, 5);
                        x += kind == 1 ? 8 : 5.5f;
                    }
                    line(p, clear(ink, 0.4f), 0.3f);
                    c.drawLine(0, y + 11.5f, 100, y + 11.5f, p);
                }
                line(p, clear(ink, 0.6f), 0.4f);
                for (int i = 0; i < 3; i++) wobble(c, p, path, r.nextFloat() * 100, r.nextFloat() * 100, 26, r.nextDouble() * 6.3, r);
            };
            case "bronze": return (c, r) -> { // hammer marks, spirals and rings
                for (int i = 0; i < 70; i++) {
                    fill(p, clear(ink, 0.12f + 0.25f * r.nextFloat()));
                    c.drawCircle(r.nextFloat() * 100, r.nextFloat() * 100, 1.5f + r.nextFloat() * 3, p);
                }
                line(p, ink, 0.6f);
                for (int i = 0; i < 4; i++) {
                    float x = 25 + i % 2 * 50, y = 25 + i / 2 * 50;
                    if (i == 0 || i == 3) for (int k = 1; k < 5; k++) c.drawCircle(x, y, k * 3.6f, p);
                    else {
                        path.reset();
                        for (int k = 0; k <= 60; k++) {
                            double a = k * 0.35, q = k * 0.27;
                            if (k == 0) path.moveTo(x, y);
                            else path.lineTo(x + (float) (Math.cos(a) * q), y + (float) (Math.sin(a) * q));
                        }
                        c.drawPath(path, p);
                    }
                }
                line(p, clear(ink, 0.6f), 0.4f);
                for (int k = 0; k < 25; k++) {
                    c.drawLine(k * 4, 50, k * 4 + 2, 48, p);
                    c.drawLine(k * 4 + 2, 48, k * 4 + 4, 50, p);
                }
            };
            case "papyrus": return (c, r) -> { // crossed fibres and small signs in columns
                for (int i = 0; i < 60; i++) {
                    line(p, clear(ink, 0.12f + 0.25f * r.nextFloat()), 0.25f + r.nextFloat() * 0.4f);
                    float a = r.nextFloat() * 100;
                    if (i % 2 == 0) c.drawLine(0, a, 100, a, p);
                    else c.drawLine(a, 0, a, 100, p);
                }
                for (int col = 0; col < 3; col++) {
                    float x = 12 + col * 36;
                    line(p, clear(ink, 0.7f), 0.35f);
                    c.drawLine(x - 5, 4, x - 5, 96, p);
                    c.drawLine(x + 9, 4, x + 9, 96, p);
                    for (int row = 0; row < 7; row++) sign(c, p, path, ink, r.nextInt(6), x + 2, 10 + row * 13);
                }
            };
            case "manuscript": return (c, r) -> { // ruled lines of script, with vines
                line(p, clear(ink, 0.3f), 0.25f);
                for (int i = 0; i < 14; i++) c.drawLine(24, 5 + i * 7, 96, 5 + i * 7, p);
                line(p, clear(ink, 0.65f), 0.45f);
                for (int i = 0; i < 14; i++) {
                    float x = 25;
                    while (x < 92) {
                        float len = Math.min(95 - x, 3 + r.nextFloat() * 8);
                        path.reset();
                        path.moveTo(x, 4 + i * 7);
                        for (float q = 0; q < len; q += 1.1f) path.lineTo(x + q, 4 + i * 7 - (r.nextInt(5) == 0 ? 2.6f : r.nextFloat() * 1.3f));
                        c.drawPath(path, p);
                        x += len + 2;
                    }
                }
                line(p, ink, 0.7f);
                path.reset();
                path.moveTo(11, 0);
                for (int i = 0; i < 4; i++) path.cubicTo(i % 2 == 0 ? 19 : 3, i * 25 + 8, i % 2 == 0 ? 19 : 3, i * 25 + 17, 11, i * 25 + 25);
                c.drawPath(path, p);
                for (int i = 0; i < 8; i++) {
                    float y = 6 + i * 12.5f, s = i / 2 % 2 == 0 ? 1 : -1;
                    line(p, ink, 0.5f);
                    c.drawCircle(11 - s * 4, y, 2.2f, p);
                    fill(p, ink);
                    c.drawCircle(11 - s * 4, y, 1, p);
                }
            };
            case "engraving": return (c, r) -> { // fine hatching, the lines of a chart and a compass
                line(p, clear(ink, 0.35f), 0.22f);
                for (int i = 0; i < 34; i++) c.drawLine(i * 100 / 34f, 0, i * 100 / 34f + 12, 12, p);
                for (int i = 0; i < 6; i++) {
                    line(p, clear(ink, 0.75f - i * 0.09f), 0.4f);
                    path.reset();
                    for (int k = 0; k <= 50; k++) {
                        float x = k * 2, y = 24 + i * 3.4f + 5 * (float) Math.sin(x * Math.PI / 25 + 0.4) + 2.4f * (float) Math.sin(x * Math.PI / 12.5 + i * 0.3);
                        if (k == 0) path.moveTo(x, y);
                        else path.lineTo(x, y);
                    }
                    c.drawPath(path, p);
                }
                line(p, ink, 0.4f);
                float x = 68, y = 72;
                c.drawCircle(x, y, 13, p);
                c.drawCircle(x, y, 14.4f, p);
                for (int i = 0; i < 32; i++) {
                    double a = i * Math.PI / 16;
                    c.drawLine(x + 13 * (float) Math.cos(a), y + 13 * (float) Math.sin(a), x + 14.4f * (float) Math.cos(a), y + 14.4f * (float) Math.sin(a), p);
                }
                for (int i = 0; i < 8; i++) {
                    double a = i * Math.PI / 4;
                    float len = i % 2 == 0 ? 19 : 11;
                    path.reset();
                    path.moveTo(x, y);
                    path.lineTo(x + 3 * (float) Math.cos(a + 0.6), y + 3 * (float) Math.sin(a + 0.6));
                    path.lineTo(x + len * (float) Math.cos(a), y + len * (float) Math.sin(a));
                    path.close();
                    fill(p, clear(ink, 0.8f));
                    c.drawPath(path, p);
                    line(p, ink, 0.35f);
                    c.drawLine(x + 3 * (float) Math.cos(a - 0.6), y + 3 * (float) Math.sin(a - 0.6), x + len * (float) Math.cos(a), y + len * (float) Math.sin(a), p);
                }
                for (int i = 0; i < 16; i++) c.drawLine(4, 60 + i * 2, 4 + 26 - Math.abs(i - 8) * 2.4f, 60 + i * 2, p);
            };
            case "blueprint": return (c, r) -> { // squared paper, wheels and measures
                grid(c, p, ink, 5, 25);
                line(p, ink, 0.5f);
                wheel(c, p, path, 31, 32, 13, 12);
                wheel(c, p, path, 52.6f, 41.5f, 8, 8);
                c.drawLine(18, 52, 44, 52, p);
                c.drawLine(18, 50.5f, 18, 53.5f, p);
                c.drawLine(44, 50.5f, 44, 53.5f, p);
                c.drawRect(60, 66, 90, 84, p);
                c.drawLine(60, 66, 90, 84, p);
                c.drawLine(60, 84, 90, 66, p);
                c.drawCircle(75, 75, 5, p);
                c.drawLine(94, 66, 94, 84, p);
                c.drawLine(92.5f, 66, 95.5f, 66, p);
                c.drawLine(92.5f, 84, 95.5f, 84, p);
                for (int i = 0; i < 5; i++) c.drawLine(9, 70 + i * 4, 9 + 18 + r.nextInt(16), 70 + i * 4, p);
            };
            case "stars": return (c, r) -> {
                for (int i = 0; i < 110; i++) {
                    fill(p, clear(ink, 0.25f + 0.75f * r.nextFloat()));
                    c.drawCircle(r.nextFloat() * 100, r.nextFloat() * 100, 0.15f + 0.5f * r.nextFloat() * r.nextFloat(), p);
                }
            };
            case "waves": return (c, r) -> {
                for (int i = 0; i < 8; i++) {
                    line(p, clear(ink, i % 2 == 0 ? 1 : 0.5f), 0.5f);
                    path.reset();
                    for (int k = 0; k <= 50; k++) {
                        float y = 6 + i * 12.5f + 3 * (float) Math.sin(k * Math.PI / 6.25 + i);
                        if (k == 0) path.moveTo(0, y);
                        else path.lineTo(k * 2, y);
                    }
                    c.drawPath(path, p);
                }
            };
            default: return (c, r) -> grid(c, p, ink, 10, 50);
        }
    }

    private static void line(Paint p, int color, float wide) {
        p.setStyle(Paint.Style.STROKE);
        p.setStrokeWidth(wide);
        p.setColor(color);
    }

    private static void fill(Paint p, int color) {
        p.setStyle(Paint.Style.FILL);
        p.setColor(color);
    }

    private static void grid(Canvas c, Paint p, int ink, int fine, int bold) {
        for (int i = 0; i < 100; i += fine) {
            line(p, clear(ink, i % bold == 0 ? 0.65f : 0.28f), i % bold == 0 ? 0.35f : 0.2f);
            c.drawLine(i, 0, i, 100, p);
            c.drawLine(0, i, 100, i, p);
        }
    }

    private static void wobble(Canvas c, Paint p, Path path, float x, float y, float len, double dir, Random r) {
        path.reset();
        path.moveTo(x, y);
        for (float q = 0; q < len; q += 3) {
            dir += (r.nextDouble() - 0.5) * 1.2;
            x += 3 * (float) Math.cos(dir);
            y += 3 * (float) Math.sin(dir);
            path.lineTo(x, y);
        }
        c.drawPath(path, p);
    }

    private static void beast(Canvas c, Paint p, Path path, int ink, float x, float y, float s, int way) {
        c.save();
        c.translate(x, y);
        c.scale(s * way, s);
        fill(p, ink);
        path.reset();
        path.moveTo(-9, 0);
        path.cubicTo(-9, -6, -2, -5, 2, -5);
        path.cubicTo(6, -5, 7, -9, 10, -8);
        path.lineTo(13, -5);
        path.lineTo(10, -4);
        path.cubicTo(9, 1, 6, 2, 3, 2);
        path.lineTo(-7, 2);
        path.close();
        c.drawPath(path, p);
        line(p, ink, 0.9f);
        c.drawLine(-7, 1, -8, 8, p);
        c.drawLine(-5, 1, -4, 8, p);
        c.drawLine(3, 1, 2, 8, p);
        c.drawLine(5, 1, 7, 8, p);
        c.drawLine(9, -8, 7, -12, p);
        c.drawLine(8, -10, 10, -13, p);
        c.drawLine(-9, -1, -11, 2, p);
        c.restore();
    }

    private static void hand(Canvas c, Paint p, int ink, float x, float y, float s) {
        c.save();
        c.translate(x, y);
        c.scale(s, s);
        fill(p, ink);
        c.drawCircle(0, 0, 3.4f, p);
        line(p, ink, 1.7f);
        for (int i = 0; i < 4; i++) {
            double a = -2.15 + i * 0.4;
            float len = i == 0 || i == 3 ? 6.8f : 8;
            c.drawLine(4.3f * (float) Math.cos(a), 4.3f * (float) Math.sin(a), len * (float) Math.cos(a), len * (float) Math.sin(a), p);
        }
        c.drawLine(4.3f, -0.7f, 5.8f, -1.2f, p);
        c.restore();
    }

    private static void wedge(Canvas c, Paint p, Path path, float x, float y, float dir, float len) {
        float cos = (float) Math.cos(dir), sin = (float) Math.sin(dir);
        path.reset();
        path.moveTo(x - sin * 1.6f, y + cos * 1.6f);
        path.lineTo(x + sin * 1.6f, y - cos * 1.6f);
        path.lineTo(x + cos * len, y + sin * len);
        path.close();
        c.drawPath(path, p);
    }

    private static void sign(Canvas c, Paint p, Path path, int ink, int kind, float x, float y) {
        line(p, ink, 0.7f);
        switch (kind) {
            case 0: // an eye
                path.reset();
                path.moveTo(x - 5, y);
                path.quadTo(x, y - 4, x + 5, y);
                path.quadTo(x, y + 3, x - 5, y);
                c.drawPath(path, p);
                fill(p, ink);
                c.drawCircle(x, y, 1.2f, p);
                break;
            case 1: // water
                for (int k = 0; k < 2; k++) for (int i = 0; i < 4; i++) {
                    c.drawLine(x - 5 + i * 2.5f, y + k * 3, x - 3.75f + i * 2.5f, y - 2 + k * 3, p);
                    c.drawLine(x - 3.75f + i * 2.5f, y - 2 + k * 3, x - 2.5f + i * 2.5f, y + k * 3, p);
                }
                break;
            case 2: // the sun
                c.drawCircle(x, y, 3.4f, p);
                fill(p, ink);
                c.drawCircle(x, y, 0.9f, p);
                break;
            case 3: // a bird
                path.reset();
                path.moveTo(x - 5, y + 2);
                path.quadTo(x - 1, y - 1, x + 1, y - 4);
                path.lineTo(x + 4, y - 3.4f);
                path.lineTo(x + 2.4f, y - 2);
                path.quadTo(x + 2, y + 2, x - 1, y + 2.4f);
                path.close();
                c.drawPath(path, p);
                c.drawLine(x, y + 2.4f, x, y + 5, p);
                break;
            case 4: // a reed
                c.drawLine(x, y + 4, x, y - 4, p);
                c.drawLine(x, y - 4, x + 2.4f, y - 1.6f, p);
                c.drawLine(x + 2.4f, y - 1.6f, x, y + 1, p);
                break;
            default: // a house
                c.drawLine(x - 4, y + 3, x - 4, y - 3, p);
                c.drawLine(x - 4, y - 3, x + 4, y - 3, p);
                c.drawLine(x + 4, y - 3, x + 4, y + 3, p);
                c.drawLine(x + 4, y + 3, x + 1, y + 3, p);
        }
    }

    private static void wheel(Canvas c, Paint p, Path path, float x, float y, float r, int teeth) {
        gear(path, x, y, r, teeth);
        c.drawPath(path, p);
        c.drawCircle(x, y, r * 0.62f, p);
        c.drawCircle(x, y, r * 0.2f, p);
    }

    private static void gear(Path path, float x, float y, float r, int teeth) {
        path.reset();
        for (int i = 0; i < teeth * 4; i++) {
            double a = (i + 0.5) * Math.PI / (2 * teeth) - Math.PI / 2;
            float q = i % 4 < 2 ? r : r * 0.84f;
            if (i == 0) path.moveTo(x + q * (float) Math.cos(a), y + q * (float) Math.sin(a));
            else path.lineTo(x + q * (float) Math.cos(a), y + q * (float) Math.sin(a));
        }
        path.close();
    }

    // ---- technologies ----

    /** the outline of a technology, r from its middle */
    private static void outline(Path o, AtlasDef.Part a, float x, float y, float r) {
        o.reset();
        switch (a.shape()) {
            case "square": o.addRoundRect(new RectF(x - r * 0.9f, y - r * 0.9f, x + r * 0.9f, y + r * 0.9f), r * 0.14f, r * 0.14f, Path.Direction.CW); break;
            case "tablet": o.addRoundRect(new RectF(x - r * 0.86f, y - r, x + r * 0.86f, y + r), r * 0.4f, r * 0.4f, Path.Direction.CW); break;
            case "hexagon": points(o, x, y, r * 1.04f, 6, 0); break;
            case "diamond": points(o, x, y, r * 1.22f, 4, 0); break;
            case "gear": gear(o, x, y, r * 1.1f, 12); break;
            case "arch":
                o.moveTo(x - r * 0.88f, y + r * 0.95f);
                o.lineTo(x - r * 0.88f, y - r * 0.15f);
                o.cubicTo(x - r * 0.88f, y - r * 0.7f, x - r * 0.48f, y - r * 1.04f, x, y - r * 1.04f);
                o.cubicTo(x + r * 0.48f, y - r * 1.04f, x + r * 0.88f, y - r * 0.7f, x + r * 0.88f, y - r * 0.15f);
                o.lineTo(x + r * 0.88f, y + r * 0.95f);
                o.close();
                break;
            case "shield":
                o.moveTo(x - r * 0.92f, y - r * 0.82f);
                o.quadTo(x - r * 0.4f, y - r * 0.8f, x, y - r * 1.05f);
                o.quadTo(x + r * 0.4f, y - r * 0.8f, x + r * 0.92f, y - r * 0.82f);
                o.cubicTo(x + r * 1.02f, y + r * 0.2f, x + r * 0.6f, y + r * 0.8f, x, y + r * 1.12f);
                o.cubicTo(x - r * 0.6f, y + r * 0.8f, x - r * 1.02f, y + r * 0.2f, x - r * 0.92f, y - r * 0.82f);
                o.close();
                break;
            case "custom":
                for (int i = 0; i + 1 < a.outline().size(); i += 2) {
                    float px = x + r * a.outline().get(i).floatValue(), py = y + r * a.outline().get(i + 1).floatValue();
                    if (i == 0) o.moveTo(px, py);
                    else o.lineTo(px, py);
                }
                o.close();
                break;
            default: o.addCircle(x, y, r, Path.Direction.CW);
        }
    }

    private static void points(Path o, float x, float y, float r, int n, double turn) {
        for (int i = 0; i < n; i++) {
            double a = turn + i * 2 * Math.PI / n;
            if (i == 0) o.moveTo(x + r * (float) Math.cos(a), y + r * (float) Math.sin(a));
            else o.lineTo(x + r * (float) Math.cos(a), y + r * (float) Math.sin(a));
        }
        o.close();
    }

    private final Path shape = new Path();

    private void node(Canvas c, int i) {
        float r = R * zoom * density, px = sx(x[i]), py = sy(y[i]);
        if (px + 1.6f * r < 0 || px - 1.6f * r > width || py + 2 * r < header || py - 1.4f * r > height) return;
        TechDef t = nodes.get(i);
        AtlasDef.Part a = look(part[i]);
        boolean done = ModGameplay.unlocked(view.civ, t.id()), ready = !done && ModGameplay.researchBlock(view.civ, t) == null, near = done || ready || reachable(i), picked = t.id().equals(chosen);
        float k = Math.max(0, lit[i]);
        outline(shape, a, px + 1.5f * density, py + 2.5f * density, r);
        fill(p, 0x66000000);
        c.drawPath(shape, p);
        outline(shape, a, px, py, r);
        fill(p, TechTreeMap.mix(TechTreeMap.grey(a.fill(), near ? 0.62f : 0.4f), a.fill(), k) | 0xFF000000);
        c.drawPath(shape, p);
        boolean round = a.shape().equals("circle");
        var art = CivView.art();
        Bitmap grey = art == null || k > 0.995f ? null : round ? art.bubble(t.id(), t.iconPath(), false, 2 * r) : art.plate(t.id(), t.iconPath(), false, 2 * r);
        Bitmap color = art == null || k < 0.005f ? null : round ? art.bubble(t.id(), t.iconPath(), true, 2 * r) : art.plate(t.id(), t.iconPath(), true, 2 * r);
        if (grey != null || color != null) {
            float s = round ? r : r * (a.shape().equals("diamond") || a.shape().equals("shield") || a.shape().equals("gear") ? 1.14f : 1.05f);
            box.set(px - s, py - s, px + s, py + s);
            c.save();
            if (!round) c.clipPath(shape);
            if (grey != null) c.drawBitmap(grey, null, box, pic);
            if (color != null) {
                if (grey != null) {
                    path.reset();
                    path.addCircle(px, py, 1.45f * s * (float) Math.sqrt(k), Path.Direction.CW);
                    c.clipPath(path);
                }
                c.drawBitmap(color, null, box, pic);
            }
            c.restore();
        } else view.v.icons.draw(c, Icons.FLASK, px, py, r * 0.7f, done ? 0xFF10131C : 0xFFD5D9E4);
        line(p, done ? a.edge() | 0xFF000000 : ready ? 0xFFE9ECF4 : 0xFF6E737F, (picked ? 3.4f : done || ready ? 2.4f : 1.5f) * Math.max(0.6f, zoom) * density);
        c.drawPath(shape, p);
        p.setStyle(Paint.Style.FILL);
        if (zoom >= 0.42f) name(c, Ages.word(t.id(), t.name()), px, py + r * 1.12f + 13 * density, near ? 0xFFF2F4FA : 0xFFA7ACB8);
        view.v.btn(TechTreeMap.MOD_NODE + i, 11, 0, Ages.word(t.id(), t.name()), false, px - r, Math.max(header, py - r), px + r, Math.max(header, py + r));
    }

    /** everything it needs is known, though it may still wait for science or its age */
    private boolean reachable(int i) {
        for (int b : before[i]) if (!ModGameplay.unlocked(view.civ, nodes.get(b).id())) return false;
        return !ahead(part[i]);
    }

    /** names stand on a dark strip, so that they can be read on any background */
    private void name(Canvas c, String s, float px, float py, int color) {
        Paint q = view.v.text;
        q.setShader(null);
        q.setTextAlign(Paint.Align.CENTER);
        q.setFakeBoldText(true);
        q.setTextSize(11 * density);
        float most = (ALONG - 14) * Math.max(zoom, 0.55f) * density;
        String shown = s;
        while (shown.length() > 3 && q.measureText(shown) > most) shown = shown.substring(0, shown.length() - 2).trim() + "…";
        float half = q.measureText(shown) / 2 + 6 * density;
        box.set(px - half, py - 11.5f * density, px + half, py + 4.5f * density);
        fill(p, 0xB3080B14);
        c.drawRoundRect(box, 8 * density, 8 * density, p);
        q.setColor(color);
        c.drawText(shown, px, py, q);
        q.setFakeBoldText(false);
    }

    private void links(Canvas c) {
        boolean up = def.layout().equals("tree"), free = def.layout().equals("custom") || def.layout().equals("rings");
        p.setStrokeCap(Paint.Cap.ROUND);
        for (int i = 0; i < nodes.size(); i++) {
            AtlasDef.Part a = look(part[i]);
            for (int b : before[i]) {
                float x0 = sx(x[b]), y0 = sy(y[b]), x1 = sx(x[i]), y1 = sy(y[i]);
                if (Math.max(x0, x1) < 0 || Math.min(x0, x1) > width || Math.max(y0, y1) < header || Math.min(y0, y1) > height) continue;
                boolean known = ModGameplay.unlocked(view.civ, nodes.get(b).id());
                path.reset();
                path.moveTo(x0, y0);
                float mx = (x0 + x1) / 2, my = (y0 + y1) / 2;
                switch (a.line()) {
                    case "straight": path.lineTo(x1, y1); break;
                    case "stepped":
                        if (up) { path.lineTo(x0, my); path.lineTo(x1, my); }
                        else { path.lineTo(mx, y0); path.lineTo(mx, y1); }
                        path.lineTo(x1, y1);
                        break;
                    default:
                        if (up) path.cubicTo(x0, my, x1, my, x1, y1);
                        else if (free) path.quadTo(mx - (y1 - y0) * 0.14f, my + (x1 - x0) * 0.14f, x1, y1);
                        else path.cubicTo(mx, y0, mx, y1, x1, y1);
                }
                float wide = (known ? 3 : 2) * Math.max(0.55f, zoom) * density;
                line(p, 0x59000000, wide + 2 * density);
                if (!a.dashed()) c.drawPath(path, p);
                line(p, known ? a.lineColor() : clear(a.lineColor(), 0.5f), wide);
                if (a.dashed()) p.setPathEffect(new DashPathEffect(new float[]{9 * density, 7 * density}, 0));
                c.drawPath(path, p);
                p.setPathEffect(null);
            }
        }
        p.setStyle(Paint.Style.FILL);
    }

    private void titles(Canvas c) {
        int n = def.parts().size();
        Paint q = view.v.text;
        boolean timeline = def.layout().equals("timeline");
        float uniformSize = 18;
        if (timeline) {
            q.setFakeBoldText(true);
            q.setTextSize(18 * density);
            for (int i = 0; i < n; i++) {
                AtlasDef.Part a = look(i);
                if (a.name().isEmpty()) continue;
                float sl = sx(from[i]), sr = sx(to[i]);
                if (sr <= 0 || sl >= width) continue;
                float need = q.measureText(a.name()), avail = (sr - sl) - 26 * density;
                if (need > 0 && avail < need) uniformSize = Math.min(uniformSize, 18 * Math.max(0, avail) / need);
            }
            if (uniformSize < 9) { q.setFakeBoldText(false); return; }
        }
        for (int i = 0; i < n; i++) {
            AtlasDef.Part a = look(i);
            if (a.name().isEmpty()) continue;
            float px, py, room;
            float size = timeline ? uniformSize : 19;
            q.setFakeBoldText(true);
            q.setTextSize(size * density);
            float half = q.measureText(a.name()) / 2 + 8 * density;
            if (timeline) {
                float sl = sx(from[i]), sr = sx(to[i]);
                float vl = Math.max(0, sl), vr = Math.min(width, sr);
                if (vr <= vl) continue;
                px = Math.max(sl + half, Math.min(sr - half, (vl + vr) / 2));
                if (sr - sl >= width && half * 2 <= width) px = Math.max(half, Math.min(width - half, px));
                py = header + 30 * density;
            } else if (def.layout().equals("tree")) {
                float t = edge(to[i], true), b = edge(from[i], true);
                if (i == n - 1) t = Math.min(t, header);
                if (b < header || t > height) continue;
                px = half + 8 * density;
                py = Math.max(t + 26 * density, header + 28 * density);
                if (py + 20 * density > b) continue;
            } else if (def.layout().equals("rings")) {
                px = sx(0);
                py = sy(0) - to[i] * zoom * density + 26 * density;
                if (i == 0 && to[0] * zoom < 110) continue;
            } else {
                float[] b = bounds(i);
                if (b == null) continue;
                room = (b[2] - b[0]) * zoom * density;
                px = sx((b[0] + b[2]) / 2);
                py = sy(b[1]) + 24 * density;
                if (room < 2 * half - 12 * density && zoom < 0.5f) {
                    size = 19 * (room - 6 * density) / q.measureText(a.name());
                    if (size < 9) { q.setFakeBoldText(false); continue; }
                    size = Math.min(19, size);
                }
            }
            q.setTextAlign(Paint.Align.CENTER);
            q.setTextSize(size * density);
            q.setColor(0xB0000000);
            c.drawText(a.name(), px + 1.4f * density, py + 1.6f * density, q);
            q.setColor(ahead(i) ? 0xFFB9BECB : 0xFFFFFFFF);
            c.drawText(a.name(), px, py, q);
            q.setFakeBoldText(false);
        }
        q.setFakeBoldText(false);
    }

    // ---- the bar above and the card below ----

    private void bar(Canvas c, TechTreeMap m) {
        float dp = density, w = width;
        fill(p, 0xFF101527);
        c.drawRect(0, 0, w, header, p);
        boolean one = w >= 560 * dp, home = Homeland.on(view.civ);
        String left = home ? Civ.fmt(view.civ.res[Homeland.KNOW]) + " knowledge" : Civ.fmt(view.civ.res[Civ.SCI]) + " science";
        m.labelLeft(c, m.fitted(def.name(), (one ? w - 420 * dp : w - 110 * dp), 18), 16 * dp, 25 * dp, 18, 0xFFFFFFFF, true);
        m.labelLeft(c, left, 16 * dp, 44 * dp, 11, 0xFFA9D8FF, true);
        m.button(c, TechTreeMap.CLOSE, "Close", w - 84 * dp, 7 * dp, 76 * dp, 39 * dp);
        if (one) {
            m.button(c, TechTreeMap.RESET, "Center", w - 169 * dp, 7 * dp, 79 * dp, 39 * dp);
            m.button(c, TechTreeMap.ZOOM_IN, "+", w - 227 * dp, 7 * dp, 52 * dp, 39 * dp);
            m.button(c, TechTreeMap.ZOOM_OUT, "-", w - 285 * dp, 7 * dp, 52 * dp, 39 * dp);
            if (!home) m.button(c, GALAXY, "Galaxy", w - 383 * dp, 7 * dp, 90 * dp, 39 * dp);
        } else {
            float gap = 6 * dp, unit = (w - 16 * dp - (home ? 2 : 3) * gap) / (home ? 152 : 232), x0 = 8 * dp;
            m.button(c, TechTreeMap.ZOOM_OUT, "-", x0, 53 * dp, 44 * unit, 39 * dp);
            x0 += 44 * unit + gap;
            m.button(c, TechTreeMap.ZOOM_IN, "+", x0, 53 * dp, 44 * unit, 39 * dp);
            x0 += 44 * unit + gap;
            m.button(c, TechTreeMap.RESET, "Center", x0, 53 * dp, 64 * unit, 39 * dp);
            x0 += 64 * unit + gap;
            if (!home) m.button(c, GALAXY, "Galaxy", x0, 53 * dp, 80 * unit, 39 * dp);
        }
    }

    /** what the card says of a technology under its name: lines with their colors */
    private List<Object[]> rows(TechDef t, TechTreeMap m) {
        boolean home = t.age() != null;
        float usable = width - 52 * density;
        ArrayList<Object[]> rows = new ArrayList<>();
        if (!t.description().isEmpty()) for (String s : m.wrapped(t.description(), usable, 11, 2)) rows.add(new Object[]{s, 0xFFBDCCEB});
        String gives = home ? HomeView.effects(t.home(), false) : "";
        if (!gives.isEmpty()) rows.add(new Object[]{HomeView.cap(gives), 0xFF8BE1AF});
        StringBuilder opens = new StringBuilder();
        for (BuildingDef d : ModBuildings.definitions()) if (t.id().equals(d.requiredTech())) opens.append(opens.length() == 0 ? "Opens: " : ", ").append(Ages.word(d));
        if (opens.length() > 0) rows.add(new Object[]{opens.toString(), 0xFFFFE2A6});
        if (!t.prerequisites().isEmpty()) {
            StringBuilder needs = new StringBuilder();
            for (ModId q : t.prerequisites()) needs.append(needs.length() == 0 ? "Requires: " : ", ").append(ModGameplay.techName(q));
            rows.add(new Object[]{needs.toString(), 0xFFBDCCEB});
        }
        return rows;
    }

    private void details(Canvas c, TechTreeMap m) {
        TechDef t = selected();
        if (t == null) return;
        Civ civ = view.civ;
        float dp = density, edge = 10 * dp, l = 26 * dp, t0 = height - card - edge, usable = width - 52 * dp;
        box.set(edge, t0, width - edge, height - edge);
        fill(p, 0xF3131B34);
        c.drawRoundRect(box, 14 * dp, 14 * dp, p);
        view.v.btn(0, 4, 0, null, false, box.left, box.top, box.right, box.bottom);
        boolean home = t.age() != null, may = view.canResearchMod(t);
        String no = ModGameplay.researchBlock(civ, t);
        m.labelLeft(c, m.fitted(Ages.word(t.id(), t.name()), usable - 170 * dp, 16), l, t0 + 25 * dp, 16, 0xFFFFFFFF, true);
        String cost = no == null || no.startsWith("Not enough") ? Civ.fmt(t.scienceCost()) + (home ? " knowledge" : " science") + (no == null ? "" : ", you have " + Civ.fmt(civ.res[Civ.SCI])) : no;
        m.labelLeft(c, m.fitted(cost, usable - 170 * dp, 12), l, t0 + 43 * dp, 12, no == null || no.equals("Researched") ? 0xFF8BE1AF : 0xFFFFCB81, true);
        float ty = t0 + 63 * dp;
        for (Object[] row : rows(t, m)) {
            if (ty > height - edge - 7 * dp) break;
            m.labelLeft(c, m.fitted((String) row[0], usable, 11), l, ty, 11, (Integer) row[1], false);
            ty += 17 * dp;
        }
        if (may) m.button(c, TechTreeMap.MOD_RESEARCH, "Research", width - 168 * dp, t0 + 10 * dp, 146 * dp, 38 * dp);
    }
}
