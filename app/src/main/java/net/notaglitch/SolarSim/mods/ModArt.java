package net.notaglitch.SolarSim.mods;

import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.RectF;
import java.io.ByteArrayInputStream;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Iterator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import net.notaglitch.solarsim.api.ModId;
import net.notaglitch.solarsim.api.asset.AssetRules;
import net.notaglitch.solarsim.api.asset.ModelData;
import net.notaglitch.solarsim.api.asset.VisualDef;
import net.notaglitch.solarsim.api.asset.VisualDef.ArtLayer;
import net.notaglitch.solarsim.api.asset.VisualDef.IconShape;
import net.notaglitch.solarsim.api.asset.VisualDef.ParticleDef;

/**
 * Mods' pictures: checks each file, keeps what is in use within a memory budget, draws ships, icons and effects, and lets
 * go of a mod's things when it is turned off. Anything missing or broken falls back to the game's own look. Every client
 * uses this class, so it keeps to what the portable ones can compile. Only the thread that draws calls it.
 */
public final class ModArt {
    /** where a mod's files come from: null when there is no such file or it is bigger than maxBytes */
    public interface Files { byte[] read(String modId, String path, int maxBytes); }

    /** how many turning positions of a spinning 3D model are kept */
    private static final int MODEL_TURNS = 24;
    private static final int MAX_PARTICLES = 600;
    /** the sizes icons made of shapes are kept at, and the one that is always worked out at once */
    private static final int SMALLEST_ICON = 32, QUICK_ICON = 64, LARGEST_ICON = 512;

    private static final class Pic {
        final Bitmap bitmap;
        final long bytes;
        long used;
        Pic(Bitmap b) { bitmap = b; bytes = b == null ? 0 : 4L * b.getWidth() * b.getHeight(); }
    }

    private static final class Particle {
        String owner;
        ParticleDef def;
        ModId sprite;
        float x, y, vx, vy, age, density;
    }

    private final Files files;
    private final IconPixels.Inflate unpack;
    private final GameContentRegistry registry;
    /** by key ("mod:path" and then what was made of it), the longest unused first; a null bitmap is one that can't be used */
    private final LinkedHashMap<String, Pic> pics = new LinkedHashMap<>(32, 0.75f, true);
    private final Map<String, ModelData> models = new HashMap<>();
    private final Map<ArtLayer, Path> shapes = new HashMap<>();
    private final Set<String> reported = new HashSet<>();
    private final ArrayList<Particle> particles = new ArrayList<>();
    private final ArrayList<Pic> letGo = new ArrayList<>();
    private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG | 2); // 2: FILTER_BITMAP_FLAG
    private final RectF rect = new RectF();
    private long bytes, frame;
    /** whether this frame has already worked out a larger icon */
    private boolean drewIcon;
    private long budget = 64L << 20;
    private int maxSide = AssetRules.MAX_IMAGE_SIDE;
    private boolean freeTextures;
    private int seed = 12345;

    ModArt(Files files, GameContentRegistry registry, IconPixels.Inflate unpack) {
        this.files = files;
        this.unpack = unpack;
        this.registry = registry;
    }

    /** freeTextures: the platform doesn't collect pictures by itself */
    public void limits(long budgetBytes, int longestSide, boolean freeTextures) {
        budget = budgetBytes;
        maxSide = longestSide;
        this.freeTextures = freeTextures;
        trim(null);
    }

    public long budget() { return budget; }
    public long used() { return bytes; }
    public int held() { return pics.size(); }
    public int particles() { return particles.size(); }

    public long used(String modId) {
        long n = 0;
        for (Map.Entry<String, Pic> e : pics.entrySet()) if (e.getKey().startsWith(modId + ":")) n += e.getValue().bytes;
        return n;
    }

    // ---- files ----

    private void report(String key, String problem) {
        if (reported.size() < 500 && reported.add(key)) System.err.println("[Mods] " + key + ": " + problem + "; using the game's own instead");
    }

    private byte[] read(ModId id, int maxBytes) {
        byte[] a = null;
        try { a = files.read(id.namespace(), id.path(), maxBytes); }
        catch (RuntimeException e) { report(id.toString(), String.valueOf(e.getMessage())); }
        if (a == null) report(id.toString(), "missing or larger than " + (maxBytes >> 10) + " KB");
        return a;
    }

    private Bitmap keep(String key, Bitmap b) {
        Pic p = new Pic(b);
        p.used = frame;
        Pic old = pics.put(key, p);
        if (old != null) drop(old);
        bytes += p.bytes;
        trim(key);
        return b;
    }

    private void drop(Pic p) {
        bytes -= p.bytes;
        if (freeTextures && p.bitmap != null) { p.used = frame; letGo.add(p); }
    }

    /** lets the longest unused go until the rest fits, but nothing this frame has drawn */
    private void trim(String except) {
        for (Iterator<Map.Entry<String, Pic>> it = pics.entrySet().iterator(); it.hasNext() && (bytes > budget || pics.size() > 2048); ) {
            Map.Entry<String, Pic> e = it.next();
            if (e.getKey().equals(except) || e.getValue().bitmap != null && e.getValue().used >= frame && frame > 0) continue;
            it.remove();
            drop(e.getValue());
        }
    }

    /** true when what's in use now already fills the budget: nothing more is loaded until some of it is let go */
    private boolean full(long more) { return bytes + more > budget + budget / 2; }

    /** a mod's picture, or null if it has none that can be used */
    public Bitmap picture(ModId id) { return picture(id, AssetRules.MAX_IMAGE_BYTES, maxSide); }

    private Bitmap picture(ModId id, int maxBytes, int side) {
        if (id == null || !id.path().endsWith(".png")) return null;
        String key = id.toString();
        Pic have = pics.get(key);
        if (have != null) { have.used = frame; return have.bitmap; }
        Bitmap b = null;
        byte[] a = read(id, maxBytes);
        if (a != null) {
            String problem = AssetRules.pngProblem(a, maxBytes, Math.min(side, maxSide));
            if (problem != null) report(key, problem);
            else {
                int[] size = AssetRules.pngSize(a);
                if (full(4L * size[0] * size[1])) { report(key + " (memory)", "no room in the picture budget"); return null; }
                try { b = BitmapFactory.decodeStream(new ByteArrayInputStream(a)); }
                catch (RuntimeException | OutOfMemoryError e) { b = null; }
                if (b == null) report(key, "damaged picture");
            }
        }
        return keep(key, b);
    }

    /** one frame of a sprite sheet as a picture of its own: not every platform can draw part of one that is turned */
    public Bitmap sprite(ModId id, int columns, int rows, int index) {
        if (columns <= 1 && rows <= 1) return picture(id);
        if (id == null) return null;
        int n = Math.max(1, columns * rows);
        index = Math.floorMod(index, n);
        String key = id + "#" + columns + "x" + rows + "#" + index;
        Pic have = pics.get(key);
        if (have != null) { have.used = frame; return have.bitmap; }
        Bitmap sheet = picture(id);
        if (sheet == null) return null;
        int w = sheet.getWidth() / columns, h = sheet.getHeight() / rows;
        if (w < 1 || h < 1) { report(key, "sheet is smaller than its frames"); return keep(key, null); }
        Bitmap b = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888);
        paint.setStyle(Paint.Style.FILL);
        paint.setColor(0xFFFFFFFF);
        new Canvas(b).drawBitmap(sheet, -(index % columns) * w, -(index / columns) * h, paint);
        return keep(key, b);
    }

    private ModelData model(ModId id) {
        String key = id.toString();
        if (models.containsKey(key)) return models.get(key);
        ModelData m = null;
        byte[] a = read(id, AssetRules.MAX_MODEL_BYTES);
        if (a != null) {
            try { m = ModelData.parse(new String(a, StandardCharsets.UTF_8)); }
            catch (IllegalArgumentException e) { report(key, e.getMessage()); }
        }
        models.put(key, m);
        return m;
    }

    public boolean preload(ModId id) {
        if (id == null) return false;
        if (id.path().endsWith(".png")) return picture(id) != null;
        if (id.path().endsWith(".ttf")) return font(id) != null;
        return id.path().endsWith(".obj") && model(id) != null;
    }

    private final Map<String, android.graphics.Typeface> fonts = new HashMap<>();

    /** a mod's TrueType font, or null for the game's own */
    public android.graphics.Typeface font(ModId id) {
        if (id == null) return null;
        String key = id.toString();
        if (fonts.containsKey(key)) return fonts.get(key);
        android.graphics.Typeface t = null;
        byte[] a = id.path().endsWith(".ttf") ? read(id, AssetRules.MAX_FONT_BYTES) : null;
        String problem = a == null ? null : AssetRules.fontProblem(a);
        if (problem != null) report(key, problem);
        else if (a != null) {
            java.io.File f = net.notaglitch.SolarSim.ModCache.file(id, a, ".ttf");
            try { if (f != null) t = android.graphics.Typeface.createFromFile(f); }
            catch (RuntimeException e) { report(key, "damaged font"); }
        }
        fonts.put(key, t);
        return t;
    }

    private float density = 1;
    public float density() { return density; }
    public void density(float d) { density = d; }

    // ---- what things look like ----

    /** the newest usable icon for something, from data/visuals or the path in its own definition; null for the game's own */
    public Bitmap icon(ModId target, String ownPath) { return icon(target, ownPath, 0, QUICK_ICON); }

    /** the same cut to a circle that fills its bubble, in shades of grey until it is unlocked */
    public Bitmap bubble(ModId target, String ownPath, boolean unlocked) { return bubble(target, ownPath, unlocked, QUICK_ICON); }

    /** the same, sharp when drawn this many pixels wide */
    public Bitmap bubble(ModId target, String ownPath, boolean unlocked, float wide) { return icon(target, ownPath, unlocked ? 1 : 2, wide); }

    /** the whole square, for a technology that isn't round */
    public Bitmap plate(ModId target, String ownPath, boolean unlocked, float wide) { return icon(target, ownPath, unlocked ? 0 : 3, wide); }

    /** shapes for the background of a part of a mod's technology tree, sharp when drawn this many pixels wide */
    public Bitmap backdrop(ModId atlas, int part, List<IconShape> shapes, float wide) { return shaped(atlas.namespace(), ModId.of(atlas + "/part" + part), shapes, 0, wide); }

    /**
     * An icon made of shapes, worked out at the size it is seen at. Only one large one is done in a frame: until its turn
     * comes, an icon is shown at a size there already is, so that zooming stays smooth.
     */
    private Bitmap shaped(String owner, ModId target, List<IconShape> shapes, int look, float wide) {
        int most = Math.min(maxSide, budget < 16L << 20 ? LARGEST_ICON / 2 : LARGEST_ICON), side = SMALLEST_ICON;
        while (side < wide && side < most) side *= 2;
        String key = owner + ":" + target + "#shapes" + look + "#";
        Pic have = pics.get(key + side);
        if (have == null && side > QUICK_ICON && drewIcon) {
            for (int other = most; other >= SMALLEST_ICON && have == null; other /= 2) have = pics.get(key + other);
            if (have == null) side = QUICK_ICON;
        }
        if (have != null) { have.used = frame; return have.bitmap; }
        if (full(4L * side * side)) return null;
        if (side > QUICK_ICON) drewIcon = true;
        IconPixels p = IconShapes.draw(shapes, side);
        if (look > 0) p = look == 3 ? p.grey() : p.round(look == 2);
        return keep(key + side, Bitmap.createBitmap(p.argb, side, side, Bitmap.Config.ARGB_8888));
    }

    // ---- the game's own technology icons ----

    /** how long a frame may spend on working out small ones, in nanoseconds; the rest wait for the next */
    private static final long ICON_TIME = 6_000_000;
    /** assets/tech_icons.txt, and where each icon's line starts and ends in it */
    private byte[] own;
    private final Map<String, int[]> ownLines = new HashMap<>();
    private long iconTime;

    public boolean hasOwnIcons() { return own != null; }
    public boolean hasOwnIcon(String key) { return ownLines.containsKey(key); }

    /** text: a line for each icon, as scripts/make_tech_icons.py writes them */
    public void ownIcons(byte[] text) {
        own = text;
        ownLines.clear();
        for (int from = 0, bar = -1, i = 0; i <= text.length; i++) {
            if (i < text.length && text[i] == '|' && bar < 0) bar = i;
            if (i < text.length && text[i] != '\n') continue;
            if (bar > from) ownLines.put(new String(text, from, bar - from, StandardCharsets.UTF_8), new int[]{bar + 1, text[i - 1] == '\r' ? i - 1 : i}); // Git may have given it Windows line ends
            from = i + 1;
            bar = -1;
        }
    }

    /**
     * One of the game's own icons cut to a circle, in shades of grey until it is unlocked, and sharp when drawn this many
     * pixels wide. Null if there is none, or it hasn't been worked out yet.
     */
    public Bitmap ownIcon(String key, boolean unlocked, float wide) {
        int[] line = ownLines.get(key);
        if (line == null) return null;
        int most = Math.min(maxSide, budget < 16L << 20 ? LARGEST_ICON / 2 : LARGEST_ICON), side = SMALLEST_ICON;
        while (side < wide && side < most) side *= 2;
        String name = "own#" + key + (unlocked ? "#" : "#grey#");
        Pic have = pics.get(name + side);
        if (have == null && (side > QUICK_ICON ? drewIcon : iconTime > ICON_TIME)) {
            for (int other = most; other >= SMALLEST_ICON && have == null; other /= 2) have = pics.get(name + other);
            if (have == null && iconTime > ICON_TIME) return null;
            if (have == null) side = QUICK_ICON;
        }
        if (have != null) { have.used = frame; return have.bitmap; }
        if (full(4L * side * side)) return null;
        if (side > QUICK_ICON) drewIcon = true;
        long from = System.nanoTime();
        Bitmap b = null;
        try {
            IconPixels p = IconShapes.draw(IconShapes.read(new String(own, line[0], line[1] - line[0], StandardCharsets.UTF_8)), side).round(!unlocked);
            b = Bitmap.createBitmap(p.argb, side, side, Bitmap.Config.ARGB_8888);
        } catch (IllegalArgumentException | IndexOutOfBoundsException e) {
            report("tech_icons.txt " + key, "damaged icon");
            ownLines.remove(key);
        }
        iconTime += System.nanoTime() - from;
        return b == null ? null : keep(name + side, b);
    }

    private Bitmap icon(ModId id, int look) {
        if (look == 0) return picture(id, AssetRules.MAX_ICON_BYTES, AssetRules.MAX_ICON_SIDE);
        if (id == null || !id.path().endsWith(".png")) return null;
        String key = id + (look == 1 ? "#bubble" : look == 2 ? "#grey" : "#plate");
        Pic have = pics.get(key);
        if (have != null) { have.used = frame; return have.bitmap; }
        byte[] a = read(id, AssetRules.MAX_ICON_BYTES);
        if (a == null || AssetRules.pngProblem(a, AssetRules.MAX_ICON_BYTES, Math.min(maxSide, AssetRules.MAX_ICON_SIDE)) != null)
            return keep(key, icon(id, 0)); // which reports it, and is null
        IconPixels all = IconPixels.read(a, unpack);
        if (all == null) return icon(id, 0); // an interlaced one stays as it is
        IconPixels one = look == 3 ? all.grey() : all.round(look == 2);
        if (full(4L * one.w * one.h)) return null;
        return keep(key, Bitmap.createBitmap(one.argb, one.w, one.h, Bitmap.Config.ARGB_8888));
    }

    private Bitmap icon(ModId target, String ownPath, int look, float wide) {
        if (target == null) return null;
        for (GameContentRegistry.OwnedVisual v : registry.visuals(VisualDef.Kind.ICON, target)) {
            Bitmap b = v.def().file() == null ? shaped(v.owner(), target, v.def().shapes(), look, wide) : icon(ModId.of(v.owner(), v.def().file()), look);
            if (b != null) return b;
        }
        if (ownPath == null || ownPath.isBlank() || "solarsim".equals(target.namespace())) return null;
        String path = ownPath.startsWith("assets/") ? ownPath.substring(7) : ownPath;
        if (!ModId.isValid(target.namespace() + ":" + path)) return null;
        return icon(ModId.of(target.namespace(), path), look);
    }

    public boolean drawIcon(Canvas c, ModId target, String ownPath, float left, float top, float right, float bottom, int alpha) {
        Bitmap b = icon(target, ownPath, 0, right - left);
        if (b == null) return false;
        draw(c, b, left, top, right, bottom, alpha);
        return true;
    }

    private void draw(Canvas c, Bitmap b, float left, float top, float right, float bottom, int alpha) {
        paint.setStyle(Paint.Style.FILL);
        paint.setColor(Math.max(0, Math.min(255, alpha)) << 24 | 0xFFFFFF);
        rect.set(left, top, right, bottom);
        c.drawBitmap(b, null, rect, paint);
    }

    public boolean hasShip(ModId target) { return !registry.visuals(VisualDef.Kind.SHIP, target).isEmpty(); }

    /**
     * Draws a ship with its nose along angle (radians), unit pixels to a ship unit. False, with nothing drawn, if no mod has
     * art for it or none of that art can be used.
     */
    public boolean drawShip(Canvas c, ModId target, float x, float y, float angle, float unit, double seconds, boolean moving, float alpha) {
        if (target == null) return false;
        for (GameContentRegistry.OwnedVisual v : registry.visuals(VisualDef.Kind.SHIP, target))
            if (drawLayers(c, v, x, y, angle, unit, seconds, moving, alpha)) return true;
        return false;
    }

    private boolean drawLayers(Canvas c, GameContentRegistry.OwnedVisual v, float x, float y, float angle, float unit, double seconds, boolean moving, float alpha) {
        boolean any = false;
        c.save();
        try {
            c.translate(x, y);
            c.rotate((float) Math.toDegrees(angle));
            for (ArtLayer l : v.def().layers()) {
                boolean show = moving || !l.movingOnly();
                float a = alpha * (float) (l.alpha() * (1 - l.pulse() * (0.5 - 0.5 * Math.cos(seconds * 2 * Math.PI))));
                c.save();
                c.translate((float) l.x() * unit, (float) l.y() * unit);
                float turn = (float) (l.rotation() + (l.model() == null ? l.spin() * seconds % 360 : 0));
                if (turn != 0) c.rotate(turn);
                if (l.model() != null) any |= drawModel(c, v.owner(), l, unit, seconds, a, show);
                else if (l.sprite() != null) {
                    int f = l.frames() <= 1 ? 0 : (int) ((long) (seconds * l.fps()) % l.frames());
                    Bitmap b = sprite(ModId.of(v.owner(), l.sprite()), l.columns(), l.rows(), f);
                    if (b != null) {
                        any = true;
                        float w = (float) l.width() * unit / 2, h = (float) l.height() * unit / 2;
                        if (show) draw(c, b, -w, -h, w, h, Math.round(a * 255));
                    }
                } else {
                    any = true;
                    if (show) drawShape(c, l, unit, a);
                }
                c.restore();
            }
        } finally {
            c.restore();
        }
        return any;
    }

    private static int faded(int color, float alpha) { return Math.round((color >>> 24) * Math.max(0, Math.min(1, alpha))) << 24 | color & 0xFFFFFF; }

    private void drawShape(Canvas c, ArtLayer l, float unit, float alpha) {
        Path p = shapes.get(l);
        if (p == null) {
            p = new Path();
            List<Double> q = l.polygon();
            for (int i = 0; i < q.size(); i += 2) {
                float px = q.get(i).floatValue(), py = q.get(i + 1).floatValue();
                if (i == 0) p.moveTo(px, py); else p.lineTo(px, py);
            }
            p.close();
            shapes.put(l, p);
        }
        c.scale(unit, unit);
        if (l.fill() >>> 24 != 0) {
            paint.setStyle(Paint.Style.FILL);
            paint.setColor(faded(l.fill(), alpha));
            c.drawPath(p, paint);
        }
        if (l.stroke() >>> 24 != 0 && l.strokeWidth() > 0) {
            paint.setStyle(Paint.Style.STROKE);
            paint.setStrokeWidth((float) l.strokeWidth());
            paint.setColor(faded(l.stroke(), alpha));
            c.drawPath(p, paint);
            paint.setStyle(Paint.Style.FILL);
        }
    }

    // ---- 3D models, seen from above ----

    /** a model is drawn once for each position it is seen in, then used as a picture; it rolls about its nose as it spins */
    private boolean drawModel(Canvas c, String owner, ArtLayer l, float unit, double seconds, float alpha, boolean show) {
        ModId id = ModId.of(owner, l.model());
        ModelData m = model(id);
        if (m == null || m.radius() <= 0) return false;
        if (!show) return true;
        int turn = l.spin() == 0 ? 0 : Math.floorMod((int) Math.floor(l.spin() * seconds / 360 * MODEL_TURNS), MODEL_TURNS);
        float half = (float) l.width() * unit / 2;
        int px = 32;
        while (px < half * 2 && px < 256) px *= 2;
        String key = id + "#model#" + l.hashCode() + "#" + turn + "#" + px;
        Pic have = pics.get(key);
        Bitmap b;
        if (have != null) { have.used = frame; b = have.bitmap; }
        else {
            if (full(4L * px * px)) return false;
            b = keep(key, render(m, owner, l, turn * 2 * Math.PI / MODEL_TURNS, px));
        }
        if (b == null) return false;
        draw(c, b, -half, -half, half, half, Math.round(alpha * 255));
        return true;
    }

    private Bitmap render(ModelData m, String owner, ArtLayer l, double roll, int px) {
        Bitmap b = Bitmap.createBitmap(px, px, Bitmap.Config.ARGB_8888);
        Canvas c = new Canvas(b);
        Bitmap texture = l.texture() == null ? null : picture(ModId.of(owner, l.texture()));
        int n = m.triangles();
        double t = roll + Math.toRadians(l.tilt()), ct = Math.cos(t), st = Math.sin(t);
        float s = (px / 2f - 1) / m.radius();
        final float[] depth = new float[n];
        float[][] at = new float[n][9];
        Integer[] order = new Integer[n];
        for (int i = 0; i < n; i++) {
            order[i] = i;
            for (int k = 0; k < 3; k++) {
                float mx = m.position(i, k, 0), my = m.position(i, k, 1), mz = m.position(i, k, 2);
                float ry = (float) (my * ct - mz * st), rz = (float) (my * st + mz * ct);
                at[i][k * 3] = px / 2f + mx * s;
                at[i][k * 3 + 1] = px / 2f - ry * s;
                at[i][k * 3 + 2] = rz * s;
                depth[i] += rz;
            }
        }
        java.util.Arrays.sort(order, (p, q) -> Float.compare(depth[p], depth[q])); // far ones first
        Path tri = new Path();
        for (int i : order) {
            float[] a = at[i];
            float ux = a[3] - a[0], uy = a[4] - a[1], uz = a[5] - a[2], vx = a[6] - a[0], vy = a[7] - a[1], vz = a[8] - a[2];
            float nx = uy * vz - uz * vy, ny = uz * vx - ux * vz, nz = ux * vy - uy * vx;
            float len = (float) Math.sqrt(nx * nx + ny * ny + nz * nz);
            if (len < 1e-6f || Math.abs(nz) < 1e-4f * len) continue; // edge on
            float flip = nz < 0 ? -1 / len : 1 / len; // either side of a face can be seen
            float light = Math.max(0, (nx * -0.35f + ny * -0.45f + nz * 0.82f) * flip);
            float shade = 0.35f + 0.65f * light;
            tri.reset();
            tri.moveTo(a[0], a[1]);
            tri.lineTo(a[3], a[4]);
            tri.lineTo(a[6], a[7]);
            tri.close();
            Integer own = l.materials().get(m.material(i));
            if (texture != null && m.textured(i) && textured(c, tri, a, m, i, texture)) {
                paint.setStyle(Paint.Style.FILL);
                paint.setColor(Math.round((1 - shade) * 200) << 24);
                c.drawPath(tri, paint);
                continue;
            }
            int col = own != null ? own : 0xFFB0B8C8;
            paint.setColor(col & 0xFF000000 | Math.round((col >> 16 & 255) * shade) << 16 | Math.round((col >> 8 & 255) * shade) << 8 | Math.round((col & 255) * shade));
            paint.setStyle(Paint.Style.FILL);
            c.drawPath(tri, paint);
            paint.setStyle(Paint.Style.STROKE); // closes the hairline between neighbours
            paint.setStrokeWidth(0.6f);
            c.drawPath(tri, paint);
        }
        paint.setStyle(Paint.Style.FILL);
        return b;
    }

    /** the texture, slanted so that the triangle's corners fall where they belong */
    private boolean textured(Canvas c, Path tri, float[] a, ModelData m, int i, Bitmap texture) {
        float w = texture.getWidth(), h = texture.getHeight();
        float u0 = m.uv(i, 0, 0) * w, v0 = (1 - m.uv(i, 0, 1)) * h, u1 = m.uv(i, 1, 0) * w - u0, v1 = (1 - m.uv(i, 1, 1)) * h - v0,
                u2 = m.uv(i, 2, 0) * w - u0, v2 = (1 - m.uv(i, 2, 1)) * h - v0;
        float det = u1 * v2 - u2 * v1;
        if (Math.abs(det) < 1e-3f) return false;
        float x1 = a[3] - a[0], y1 = a[4] - a[1], x2 = a[6] - a[0], y2 = a[7] - a[1];
        float xx = (x1 * v2 - x2 * v1) / det, xy = (x2 * u1 - x1 * u2) / det, yx = (y1 * v2 - y2 * v1) / det, yy = (y2 * u1 - y1 * u2) / det;
        android.graphics.Matrix mat = new android.graphics.Matrix();
        mat.setValues(new float[]{xx, xy, a[0] - xx * u0 - xy * v0, yx, yy, a[1] - yx * u0 - yy * v0, 0, 0, 1});
        c.save();
        c.clipPath(tri);
        c.concat(mat);
        paint.setStyle(Paint.Style.FILL);
        paint.setColor(0xFFFFFFFF);
        c.drawBitmap(texture, 0f, 0f, paint);
        c.restore();
        return true;
    }

    // ---- effects ----

    private float random() { // no need for anything better, and it must not disturb the game's own random numbers
        seed = seed * 1103515245 + 12345;
        return (seed >>> 8 & 0xFFFF) / 65536f;
    }

    public boolean play(ModId effect, float x, float y, float density) {
        List<GameContentRegistry.OwnedVisual> all = registry.visuals(VisualDef.Kind.EFFECT, effect);
        if (all.isEmpty()) return false;
        GameContentRegistry.OwnedVisual v = all.get(0);
        ParticleDef d = v.def().particles();
        for (int i = 0; i < d.count() && particles.size() < MAX_PARTICLES; i++) {
            Particle p = new Particle();
            p.owner = v.owner();
            p.def = d;
            p.sprite = d.sprite() == null ? null : ModId.of(v.owner(), d.sprite());
            p.x = x;
            p.y = y;
            p.density = density;
            double dir = Math.toRadians(d.angle() + (random() - 0.5) * d.spread());
            float speed = (float) d.speed() * density * (0.4f + 0.6f * random());
            p.vx = (float) Math.cos(dir) * speed;
            p.vy = (float) Math.sin(dir) * speed;
            p.age = -0.1f * random() * (float) d.seconds();
            particles.add(p);
        }
        return true;
    }

    private static int mix(int a, int b, float t) {
        int out = 0;
        for (int s = 0; s <= 24; s += 8) out |= Math.round((a >>> s & 255) * (1 - t) + (b >>> s & 255) * t) << s;
        return out;
    }

    /** call once a frame, after everything effects appear over */
    public void frame(Canvas c, float seconds) {
        frame++;
        drewIcon = false;
        iconTime = 0;
        for (int i = letGo.size() - 1; i >= 0; i--) if (frame - letGo.get(i).used > 3) letGo.remove(i).bitmap.recycle();
        for (int i = particles.size() - 1; i >= 0; i--) {
            Particle p = particles.get(i);
            p.age += seconds;
            float t = p.age / (float) p.def.seconds();
            if (t >= 1) { particles.remove(i); continue; }
            if (t < 0) continue;
            p.vy += (float) p.def.gravity() * p.density * seconds;
            p.x += p.vx * seconds;
            p.y += p.vy * seconds;
            float r = (float) (p.def.size() + (p.def.endSize() - p.def.size()) * t) * p.density;
            int col = mix(p.def.color(), p.def.endColor(), t);
            Bitmap b = p.sprite == null ? null : picture(p.sprite);
            if (b != null) draw(c, b, p.x - r, p.y - r, p.x + r, p.y + r, col >>> 24);
            else {
                paint.setStyle(Paint.Style.FILL);
                paint.setColor(col);
                c.drawCircle(p.x, p.y, r, paint);
            }
        }
    }

    // ---- letting go ----

    /** everything kept of a mod's; it is read again if the mod comes back */
    public void removeMod(String modId) {
        String prefix = modId + ":";
        for (Iterator<Map.Entry<String, Pic>> it = pics.entrySet().iterator(); it.hasNext(); ) {
            Map.Entry<String, Pic> e = it.next();
            if (!e.getKey().startsWith(prefix)) continue;
            it.remove();
            drop(e.getValue());
        }
        models.keySet().removeIf(k -> k.startsWith(prefix));
        fonts.keySet().removeIf(k -> k.startsWith(prefix));
        reported.removeIf(k -> k.startsWith(prefix));
        particles.removeIf(p -> p.owner.equals(modId));
        shapes.clear();
    }
}
