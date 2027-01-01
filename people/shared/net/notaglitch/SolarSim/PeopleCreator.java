package net.notaglitch.SolarSim;

import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.LinearGradient;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.RadialGradient;
import android.graphics.RectF;
import android.graphics.Shader;
import android.graphics.SweepGradient;
import java.lang.reflect.Field;
import java.util.ArrayList;
import java.util.List;
import java.util.Random;
import java.util.function.Consumer;
import java.util.function.IntConsumer;
import net.notaglitch.SolarSim.PeopleArt.Look;
import net.notaglitch.SolarSim.PeopleArt.MixArt;

/**
 * A little character creator for the people of PeopleArt. The whole screen is drawn and handled here, with only the
 * drawing calls that Android and the desktop share; a Host does the few things each system does its own way.
 * Everything is laid out anew for each frame: whatever can be tapped says so while it is drawn.
 */
final class PeopleCreator {
    interface Host {
        /** the soft keyboard, or null where keys come straight from a real one */
        default NamePrompt.Ime ime() { return null; }
        /** saves a picture and says where, or what went wrong */
        String savePicture(Bitmap picture, String name);
        /** what store() was last given, or null */
        String load();
        void store(String all);
    }

    interface Slide { void set(float value); }
    interface Pad { void set(float x, float y); }
    private interface Tile { void draw(int i, float x, float y, float size); }

    private static final int BACK = 0x0B1020, PANEL = 0x141A30, CARD = 0x1E2644, CARD_ON = 0x3C4C8C, NAME = 0xE4E9F9, NOTE = 0x9EABCF, GLOW = 0x8CB4FF;
    private static final String[] AGES = {"Stone Age", "Copper Age", "Bronze Age", "Iron Age", "Ancient Age", "Medieval", "Early Modern", "Modern", "Space age"};
    private static final String[] TOPS = {"Bare", "One shoulder", "Sleeveless", "Short sleeves", "Long sleeves", "Armor"};
    private static final String[] BOTTOMS = {"Loincloth", "Skirt", "Robe", "Shorts", "Trousers"};
    private static final String[] EXTRAS = {"Belt", "Buttons", "Lapels", "Zip", "Stripes", "Cloak", "Scarf", "Beads", "Apron", "Fur trim", "Sash", "Vest", "Badge", "Coat tails"};
    private static final String[] ITEMS = {"Nothing", "Spear", "Crook", "Basket", "Book", "Lantern", "Tablet", "Hammer", "Jar", "Flower", "Fish", "Fruit", "Seed", "Orb staff"};
    private static final String[] PLACES = {"Plain color", "Meadow", "Desert", "Seaside", "Violet hills", "Space"};
    private static final int[] BRIGHT = {0xF4F6FC, 0x2A3042, 0xD85450, 0xF0C24C, 0x3E9A6C, 0x3C6EB4, 0xB45CC8, 0xE8824C, 0xE070A8, 0x38A0B8, 0x8A5C38, 0x9AA4BC, 0x6C5CB0, 0x7CB85C, 0xE2D6BC};
    private static final int[] FURRY = {0xF6F2EC, 0xE09A50, 0x8A5A38, 0x2E2C36, 0x8A909C, 0xDE8CEA, 0x6CBCF0, 0x5EA052, 0xF0D0A0, 0xF08CB0, 0xC4582C, 0x7C4C94, 0x3CB4AC, 0xC2C6CE, 0x4C5490};
    private static final int[] EYE = {0x4A3020, 0xE8962C, 0xF6D03C, 0x4CB45C, 0x4C9CEC, 0x8A5CC0, 0x48C8C0, 0x2A2A34, 0xB4DC4C, 0x9CD0F0, 0x5C1CA8, 0xE88CE0, 0xC8503C, 0xD8E4F8};
    private static final int[] SHINE = {0x62D4F4, 0x8CF4A8, 0xFFC45C, 0xFF7C94, 0xF0B4FF, 0xC45CF0, 0xF4F6FC, 0xFF5E5E};
    private static final int[] LEATHER = {0x6A4630, 0x4A3428, 0x8A6040, 0x3A3436, 0xB08050, 0x7A4052, 0x5C4A58, 0xE2D6BC};

    private final Host host;
    private final Random random;
    private Canvas c;
    private final Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final RectF rect = new RectF();
    private final Path path = new Path();

    Look k;
    String name = "";
    int place = 4, plain = 0x7C74A8, zoom, tab;
    float night;
    boolean walks, left, talks, clear;
    final List<String> kept = new ArrayList<>();
    private final List<String> past = new ArrayList<>();

    private float w, h, u, time, padL, padT, padR, padB;
    /** the panel's part that scrolls */
    private float inL, inT, inR, inB, y;
    private final float[] scroll = new float[5];
    private float fling, tall;
    private String said = "";
    private float saidAt = -9, hopAt = -9, stepT, stepAt;
    private boolean removing;
    /** where the open color picker's color goes, or null; the color, its hue 0-360, saturation and value 0-1, and what it was on opening */
    IntConsumer picking;
    int picked, unpicked;
    private final float[] hsv = new float[3];
    private String pickedFrom;
    private int[] basics;
    final RectF wheel = new RectF(), pickDone = new RectF(), pickCancel = new RectF(), pickHex = new RectF();
    final RectF[] tracks = {new RectF(), new RectF(), new RectF(), new RectF(), new RectF(), new RectF()}; // R G B H S V

    PeopleCreator(Host host, long seed) {
        this.host = host;
        random = new Random(seed);
        k = PeopleArt.violet(8);
        anyone();
        past.clear();
        String all = null;
        try { all = host.load(); } catch (RuntimeException ignored) { }
        if (all != null) restore(all);
    }

    // ---------------------------------------------------------------- a person in words

    private static final Field[] FIELDS = Look.class.getDeclaredFields();

    private static final Look DEFAULT = new Look();

    /** every part of a look, as name=value; and what a mixed one is made of as of0 to of6, each with only what is not at its default, as name:value+ */
    static String encode(Look k) {
        StringBuilder b = new StringBuilder();
        if (k.of != null) for (int i = 0; i < k.of.length; i++) if (k.of[i] != null) b.append("of").append(i).append('=').append(short_(k.of[i])).append(';');
        try {
            for (Field f : FIELDS) {
                if (f.isSynthetic() || java.lang.reflect.Modifier.isStatic(f.getModifiers())) continue;
                f.setAccessible(true);
                Object v = f.get(k);
                if (v == null || v instanceof Look[]) continue;
                b.append(f.getName()).append('=');
                if (v instanceof int[]) { int[] a = (int[]) v; for (int i = 0; i < a.length; i++) b.append(i > 0 ? "," : "").append(a[i]); }
                else b.append(v);
                b.append(';');
            }
        } catch (IllegalAccessException e) { throw new IllegalStateException(e); }
        return b.toString();
    }

    private static String short_(Look k) {
        StringBuilder b = new StringBuilder();
        java.util.Set<String> not = new java.util.HashSet<>(java.util.Arrays.asList(encode(DEFAULT).split(";")));
        for (String part : encode(k).split(";")) if (!not.contains(part) || part.startsWith("kind=")) { int at = part.indexOf('='); b.append(b.length() > 0 ? "+" : "").append(part, 0, at).append(':').append(part.substring(at + 1)); }
        return b.toString();
    }

    private static Look long_(String s) {
        StringBuilder b = new StringBuilder();
        for (String part : s.split("\\+")) { int at = part.indexOf(':'); if (at > 0) b.append(part, 0, at).append('=').append(part.substring(at + 1)).append(';'); }
        return decode(b.toString());
    }

    static Look decode(String s) {
        Look k = new Look();
        try {
            for (String part : s.split(";")) {
                int at = part.indexOf('=');
                if (at < 0) continue;
                String v = part.substring(at + 1);
                if (at == 3 && part.startsWith("of") && part.charAt(2) >= '0' && part.charAt(2) < '0' + MixArt.REGIONS.length) {
                    if (k.of == null) k.of = new Look[MixArt.REGIONS.length];
                    k.of[part.charAt(2) - '0'] = long_(v);
                    continue;
                }
                for (Field f : FIELDS) if (f.getName().equals(part.substring(0, at))) {
                    f.setAccessible(true);
                    Class<?> t = f.getType();
                    if (t == int.class) f.setInt(k, Integer.parseInt(v));
                    else if (t == float.class) f.setFloat(k, Float.parseFloat(v));
                    else if (t == boolean.class) f.setBoolean(k, Boolean.parseBoolean(v));
                    else if (t == String.class) f.set(k, v);
                    else if (t == int[].class) {
                        String[] n = v.split(",");
                        int[] a = new int[n.length];
                        for (int i = 0; i < n.length; i++) a[i] = Integer.parseInt(n[i]);
                        f.set(k, a);
                    }
                }
            }
        } catch (IllegalAccessException e) { throw new IllegalStateException(e); }
        return k;
    }

    private String now() {
        if (whole != null) { whole.of[region] = k; return words(whole); }
        return words(k);
    }

    private String words(Look k) { return name.replace('\n', ' ').replace('|', ' ') + "|" + encode(k); }

    private void become(String s) {
        int at = s.indexOf('|');
        Look to = decode(s.substring(at + 1));
        if (to.kind == PeopleArt.ASTRO && to.tail < 0) { // kept before tails could be chosen
            PeopleArt.LynxArt.born(to);
            if (s.substring(0, at).trim().equalsIgnoreCase("violet")) { to.tail = PeopleArt.LynxArt.THICK; to.tailWide = to.tailLong = 1; to.tailFur = false; }
        }
        if (to.kind == PeopleArt.CUSTOM) sound(to);
        else if (to.of != null || to.stuck != null || to.kind < 0 || to.kind >= PeopleArt.SUBS.length || to.sub < 0 || to.sub >= PeopleArt.SUBS[to.kind].length || to.age < 0 || to.age > 8) throw new IllegalArgumentException("no such person");
        // a damaged file must not be able to stop the app: draw it once out of sight first
        PeopleArt.person(new Canvas(Bitmap.createBitmap(8, 8, Bitmap.Config.ARGB_8888)), new Paint(), copy(to), 4, 8, 60, false, 0, 0, 0, 1);
        name = s.substring(0, at);
        k = to;
    }

    private static Look copy(Look k) { return k.copy(); }

    private void keepAll() {
        StringBuilder b = new StringBuilder(now());
        b.append("\n").append(place).append(' ').append(plain).append(' ').append(zoom).append(' ').append(night).append(' ').append(walks).append(' ').append(left).append(' ').append(clear);
        for (String s : kept) b.append("\n").append(s);
        try { host.store(b.toString()); } catch (RuntimeException e) { say("Could not save: " + e.getMessage()); }
    }

    private void restore(String all) {
        String[] l = all.split("\n");
        Look was = k;
        for (int i = 2; i < l.length; i++) try { become(l[i]); kept.add(l[i]); } catch (RuntimeException ignored) { }
        k = was;
        name = "";
        try { become(l[0]); } catch (RuntimeException ignored) { }
        try {
            String[] s = l[1].split(" ");
            place = Math.floorMod(Integer.parseInt(s[0]), PLACES.length);
            plain = Integer.parseInt(s[1]) & 0xFFFFFF;
            zoom = Math.floorMod(Integer.parseInt(s[2]), 3);
            night = Math.max(0, Math.min(1, Float.parseFloat(s[3])));
            walks = Boolean.parseBoolean(s[4]);
            left = Boolean.parseBoolean(s[5]);
            clear = Boolean.parseBoolean(s[6]);
        } catch (RuntimeException ignored) { }
    }

    /** runs a change so that it can be undone, and saves it */
    private void change(Runnable r) {
        String was = now();
        r.run();
        changed(was);
    }

    private void changed(String was) {
        if (!was.equals(now())) {
            past.add(was);
            if (past.size() > 200) past.remove(0);
        }
        keepAll();
    }

    private void undo() {
        if (past.isEmpty()) { say("Nothing to undo"); return; }
        become(past.remove(past.size() - 1));
        if (sel >= parts()) sel = -1;
        keepAll();
    }

    private void say(String s) { said = s; saidAt = time; }

    // ---------------------------------------------------------------- who

    private void anyone() {
        int kind = random.nextInt(PeopleArt.KINDS.length + 1);
        if (kind == CRYSTAL) k = ModPeople.crystalline(random.nextInt(), random.nextInt(9)); else make(kind, -1, random.nextInt(9));
        name = "";
    }

    private void make(int kind, int sub, int age) {
        if (kind == PeopleArt.CUSTOM) { k = mixture(age); sel = -1; return; }
        k = PeopleArt.look(kind, sub, random.nextLong(), random.nextLong(), age);
        if (kind == PeopleArt.ASTRO && random.nextBoolean()) k.face = -1;
    }

    /** another species in the same clothes */
    private void species(int kind, int sub) {
        if (who(k) == kind && (k.sub == sub || kind >= CRYSTAL)) return;
        Look was = k;
        if (kind == MIXED) { k = mixed(was); sel = -1; build = 1; return; }
        if (kind == CRYSTAL) k = ModPeople.crystalline(random.nextInt(), was.age); else make(kind, sub, was.age);
        if (was.kind == PeopleArt.CUSTOM && was.of[MixArt.BODY].kind == PeopleArt.ROBOT) return;
        k.child = was.child;
        if (kind == PeopleArt.ROBOT || was.kind == PeopleArt.ROBOT || kind == PeopleArt.ASTRO && k.style == PeopleArt.LynxArt.SOLDIER || was.bodice == PeopleArt.LynxArt.ARMOR) return;
        k.top = was.top; k.legs = was.legs; k.trim = was.trim; k.leather = was.leather;
        k.bodice = was.bodice;
        k.hem = was.hem;
        k.extra = was.extra & extras(kind);
        if (kind == PeopleArt.ASTRO && (k.hem == PeopleArt.ROBE || k.hem == PeopleArt.SHORTS)) k.hem = PeopleArt.TROUSERS;
        carry(was.item);
    }

    private static int extras(int kind) {
        return kind == PeopleArt.INSECT ? ~(PeopleArt.CLOAK | PeopleArt.COATTAIL)
                : kind == PeopleArt.ASTRO ? PeopleArt.STRIPES | PeopleArt.CLOAK | PeopleArt.SCARF | PeopleArt.BEADS | PeopleArt.FURRY | PeopleArt.BADGE : ~0;
    }

    private void carry(int item) {
        k.item = item;
        if (item == PeopleArt.ORBS && k.metal2 == 0) k.metal2 = 0x7A4052; // the staff's wood
    }

    private void named(String s) {
        change(() -> {
            name = s.trim();
            if (name.length() > 24) name = name.substring(0, 24);
            String is = name.toLowerCase(java.util.Locale.ROOT); // old friends answer to their names
            if (is.equals("oli")) k = PeopleArt.oli(k.age);
            else if (is.equals("molly")) k = PeopleArt.molly(k.age);
            else if (is.equals("alu")) k = PeopleArt.alu(k.age);
            else if (is.equals("violet")) { k = PeopleArt.violet(8); talks = true; }
        });
    }

    // ---------------------------------------------------------------- the frame

    /** l, t, r, b: what the system's own bars cover */
    void padding(float l, float t, float r, float b) { padL = l; padT = t; padR = r; padB = b; }

    /** unit: how many pixels a unit of the layout has, about 1/160 of an inch on a phone */
    void draw(Canvas canvas, float width, float height, float unit, float seconds) {
        c = canvas;
        w = width;
        h = height;
        float step = Math.max(0, Math.min(0.1f, seconds - time));
        time = seconds;
        boolean wide = w - padL - padR > (h - padT - padB) * 1.05f;
        float room = Math.min((w - padL - padR) / (wide ? 640 : 330), (h - padT - padB) / (wide ? 330 : 560));
        u = Math.min(unit, room);
        zones.clear();
        fill(BACK, 0, 0, w, h);
        float sl = 0, st = 0, sr, sb, pl, pt, pr = w, pb = h;
        if (wide) {
            float side = Math.max(300 * u, Math.min(480 * u, (w - padL - padR) * 0.46f)) + padR;
            sr = pl = w - side;
            pt = 0;
            sb = h;
        } else {
            sr = w;
            pl = 0;
            sb = pt = padT + (h - padT - padB) * 0.46f;
        }
        c.save();
        c.clipRect(sl, st, sr, sb);
        stage(sl, st, sr, sb, wide);
        c.restore();
        fill(PANEL, pl, pt, pr, pb);
        if (picking != null) picker(pl + (wide ? 0 : padL), pt + (wide ? padT : 0), pr - padR, pb - padB);
        else panel(pl + (wide ? 0 : padL), pt + (wide ? padT : 0), pr - padR, pb - padB);
        if (prompt != null) prompt.draw(c, w, h, u, padT);
        if (!pressed && Math.abs(fling) > 1) { scrollBy(fling * step); fling *= (float) Math.exp(-4 * step); }
    }

    private void stage(float l, float t, float r, float b, boolean wide) {
        float bar = 46 * u, foot = b - (wide ? padB : 0) - bar - 12 * u;
        scene(l, t, r, foot + 6 * u, b, false);
        float top = t + padT + 8 * u, x = l + padL + 12 * u;
        String title = name.isEmpty() ? "Tap to name" : name;
        float tw = Math.min(r - x - 60 * u, width(title, 19) + 24 * u);
        round(0x0B1020, 0.45f, x, top, x + tw, top + 34 * u, 17 * u);
        text(title, x + 12 * u, top + 23.5f * u, 19, name.isEmpty() ? NOTE : NAME, -1, tw - 24 * u);
        zone(x, top, x + tw, top + 34 * u, this::askName);
        String what = what(k);
        round(0x0B1020, 0.45f, x, top + 38 * u, x + width(what, 13) + 24 * u, top + 60 * u, 11 * u);
        text(what, x + 12 * u, top + 53.5f * u, 13, NAME, -1, r - x);
        String[] label = {"Anyone", "Restyle", "Undo", "Keep", "Picture"};
        Runnable[] does = {() -> change(this::anyone), () -> change(() -> { if (who(k) == CRYSTAL) k = ModPeople.crystalline(random.nextInt(), k.age); else make(k.kind, k.sub, k.age); }), this::undo, this::keep, this::picture};
        float gap = 6 * u, bl = l + (wide ? padL : padL) + 10 * u, br = r - (wide ? 0 : padR) - 10 * u, bw = Math.min(110 * u, (br - bl - 4 * gap) / 5), by = foot + 4 * u;
        bl = (bl + br - 5 * bw - 4 * gap) / 2;
        for (int i = 0; i < 5; i++) button(label[i], bl + i * (bw + gap), by, bl + i * (bw + gap) + bw, by + bar - 4 * u, i == 0, does[i]);
        ground = zone(l, top + 62 * u, r, foot, () -> { hopAt = time; sel = -1; if (visor()) talks = !talks; });
        ring();
        float age = time - saidAt;
        if (age < 3.4f) {
            float a = Math.min(1, (3.4f - age) * 2), sw = Math.min(r - l - 24 * u, width(said, 14) + 28 * u), m = (l + r) / 2;
            round(0x0B1020, 0.85f * a, m - sw / 2, foot - 44 * u, m + sw / 2, foot - 12 * u, 16 * u);
            p.setColor(alpha(NAME, a));
            fit(said, 14, sw - 20 * u);
            p.setTextAlign(Paint.Align.CENTER);
            c.drawText(said, m, foot - 23 * u, p);
        }
    }

    /** the backdrop, with the person on it; end: how far down the ground goes */
    private void scene(float l, float t, float r, float b, float end, boolean picture) {
        float sw = r - l, sh = b - t, head = picture ? 0 : 30 * u, d = night;
        if (!(picture && clear)) backdrop(l, t, r, end, t + sh * 0.84f, d);
        float grown = Math.min((sh - head) * 0.62f, sw * 0.62f), size = k.child ? grown * 1.25f : grown, feet = t + sh * 0.93f;
        if (zoom > 0) {
            size *= zoom == 1 ? 1.75f : 3;
            float tallest = size * k.tall * (k.child ? 0.58f : 1);
            feet = t + head / 2 + sh * (zoom == 1 ? 0.36f : 0.53f) + tallest * (k.child ? 0.9f : 0.85f);
        }
        float hop = time - hopAt, up = !picture && hop < 0.45f ? (float) Math.sin(hop / 0.45f * Math.PI) * size * 0.07f : 0;
        k.talks = talks && visor();
        PeopleArt.person(c, p, k.child ? copy(k) : k, l + sw / 2, feet - up, size, left, walks ? 1 : 0, time, d, 1);
        k.talks = false;
        if (!picture) MixArt.hold();
        reset();
    }

    private void backdrop(float l, float t, float r, float b, float ground, float d) {
        int[][] of = {{plain, plain, plain}, {0xA8D4EC, 0x6E8A58, 0x5E7A4C}, {0xF0D4A8, 0xD0A86C, 0xB88C54}, {0xA4DCE8, 0xD8C89C, 0x4C9CB4}, {0x7C74A8, 0x9A90C8, 0x6C6498}, {0x0A0E20, 0x9094A8, 0x5C6078}};
        int[] s = of[place];
        int sky = mix(s[0], 0x101430, d * 0.88f), land = mix(s[1], 0x141A34, d * 0.8f), hill = mix(s[2], 0x12172E, d * 0.82f);
        fill(sky, l, t, r, b);
        if (place == 0) return;
        float w = r - l, size = Math.min(w, ground - t);
        float stars = place == 5 ? 1 : Math.max(0, d * 1.6f - 0.6f);
        if (stars > 0) {
            Random at = new Random(5);
            for (int i = 0; i < 70; i++) { p.setColor(alpha(0xF4F6FF, stars * (0.3f + 0.6f * at.nextFloat()))); c.drawCircle(l + w * at.nextFloat(), t + (ground - t) * at.nextFloat(), size * (0.0015f + 0.003f * at.nextFloat()), p); }
        }
        if (place == 5) { // a ringed world, and craters underfoot
            float x = l + w * 0.8f, y = t + size * 0.26f, q = size * 0.12f;
            p.setColor(0xFF000000 | mix(0xD89A6C, 0x101430, d * 0.5f)); c.drawCircle(x, y, q, p);
            p.setColor(0xFF000000 | mix(0xF0C08C, 0x101430, d * 0.5f)); c.drawCircle(x - q * 0.14f, y - q * 0.14f, q * 0.8f, p);
            p.setStyle(Paint.Style.STROKE); p.setStrokeWidth(q * 0.16f); p.setColor(alpha(0xE8D8C0, 0.8f)); rect.set(x - q * 1.8f, y - q * 0.45f, x + q * 1.8f, y + q * 0.45f); c.drawArc(rect, -20, 220, false, p); p.setStyle(Paint.Style.FILL);
        } else { // the sun, or the moon
            p.setColor(0xFF000000 | mix(0xFFF0B8, 0xE4E8F8, d)); c.drawCircle(l + w * 0.82f, t + size * 0.2f, size * 0.065f, p);
            if (d > 0.5f) { p.setColor(0xFF000000 | sky); c.drawCircle(l + w * 0.82f + size * 0.03f, t + size * 0.185f, size * 0.058f, p); }
        }
        if (place == 3) { fill(hill, l, ground - size * 0.12f, r, b); p.setColor(alpha(0xFFFFFF, 0.35f * (1 - d * 0.6f))); for (int i = 0; i < 5; i++) { float x = l + w * ((i * 0.23f + time * 0.008f) % 1); c.drawRect(x, ground - size * (0.1f - 0.018f * i), x + w * 0.09f, ground - size * (0.1f - 0.018f * i) + size * 0.004f, p); } }
        else if (place != 5) {
            p.setColor(0xFF000000 | mix(hill, sky, 0.35f));
            path.reset();
            path.moveTo(l, b);
            path.lineTo(l, ground - size * 0.12f);
            for (int i = 0; i < 4; i++) { float x = l + w * i / 4; path.quadTo(x + w / 8, ground - size * (0.26f - 0.07f * (i % 3)), x + w / 4, ground - size * (0.09f + 0.03f * (i % 2))); }
            path.lineTo(r, b);
            path.close();
            c.drawPath(path, p);
        }
        fill(land, l, ground, r, b);
        if (place == 5) for (int i = 0; i < 5; i++) { p.setColor(0xFF000000 | mix(land, hill, 0.6f)); rect.set(l + w * (0.04f + 0.21f * i), ground + size * (0.02f + 0.05f * (i % 3)), l + w * (0.15f + 0.21f * i), ground + size * (0.05f + 0.05f * (i % 3))); c.drawOval(rect, p); }
    }

    private void keep() {
        if (kept.size() >= 200) { say("That is as many as fit; remove some first"); return; }
        kept.add(now());
        keepAll();
        say("Kept. Find them all under Kept");
    }

    Bitmap portrait(int pw, int ph) {
        Bitmap b = Bitmap.createBitmap(pw, ph, Bitmap.Config.ARGB_8888);
        Canvas was = c;
        c = new Canvas(b);
        scene(0, 0, pw, ph, ph, true);
        c = was;
        return b;
    }

    private void picture() {
        String n = name.isEmpty() ? what(k) : name;
        n = n.replaceAll("[^\\p{L}\\p{N} _-]", "").trim();
        say(host.savePicture(portrait(1500, 1800), n.isEmpty() ? "Someone" : n));
    }

    // ---------------------------------------------------------------- the panel

    private void panel(float l, float t, float r, float b) {
        String[] tabs = {"Who", k.kind == PeopleArt.CUSTOM ? "Build" : "Looks", k.kind == PeopleArt.ROBOT ? "Parts" : "Clothes", "Scene", "Kept"};
        float bar = 44 * u, tw = (r - l) / 5;
        for (int i = 0; i < 5; i++) {
            int to = i;
            float x = l + tw * i;
            text(tabs[i], x + tw / 2, t + 28 * u, 15, tab == i ? 0xFFFFFF : NOTE, 0, tw - 6 * u);
            if (tab == i) round(GLOW, 1, x + tw * 0.2f, t + bar - 4 * u, x + tw * 0.8f, t + bar - u, 1.5f * u);
            zone(x, t, x + tw, t + bar, () -> { tab = to; fling = 0; removing = false; });
        }
        inL = l + 14 * u;
        inR = r - 14 * u;
        inT = t + bar;
        inB = b;
        c.save();
        c.clipRect(l, inT, r, h);
        inside = true;
        y = inT + 8 * u - scroll[tab];
        float from = y;
        switch (tab) {
            case 0 -> who();
            case 1 -> { if (k.kind == PeopleArt.CUSTOM) build(); else looks(); }
            case 2 -> { if (k.kind == PeopleArt.ROBOT) machine(); else clothes(); }
            case 3 -> scenes();
            default -> gallery();
        }
        tall = y - from + 20 * u;
        inside = false;
        c.restore();
        float over = tall - (inB - inT);
        if (over > 0) { // how far down this is
            float hh = (inB - inT) * (inB - inT) / tall, at = inT + (inB - inT - hh) * scroll[tab] / over;
            round(NOTE, 0.35f, r - 5 * u, at, r - 2 * u, at + hh, 1.5f * u);
        }
        scrollBy(0);
    }

    private void scrollBy(float d) { scroll[tab] = Math.max(0, Math.min(Math.max(0, tall - (inB - inT)), scroll[tab] + d)); }

    private final Look[][] faces = new Look[PeopleArt.SUBS.length][];

    private Look example(int kind, int sub) {
        if (faces[kind] == null) faces[kind] = new Look[PeopleArt.SUBS[kind].length];
        if (faces[kind][sub] == null) faces[kind][sub] = PeopleArt.look(kind, sub, 3 + sub, 21 + 5 * sub, kind == PeopleArt.ROBOT ? 8 : 4);
        return faces[kind][sub];
    }

    private void bust(Look of, float x, float y, float size) { bust(of, x, y, size, 1.9f, 0.56f); }

    /** big: how large they are, face: how far down */
    private void bust(Look of, float x, float y, float size, float big, float face) {
        float px = size * big, tall = px * of.tall * (of.child ? 0.58f : 1);
        PeopleArt.person(c, p, of.child ? copy(of) : of, x + size * 0.48f, y + size * face + tall * 0.85f, px, false, 0, 0.5f, 0, 1);
        reset();
    }

    private void who() {
        tiles(WHO, who(k), 84, (i, x, t, s) -> bust(i < CRYSTAL ? example(i, 0) : i == CRYSTAL ? CRYSTAL_FACE : MIXED_FACE, x, t, s, i < CRYSTAL ? 1.9f : 1.3f, i < CRYSTAL ? 0.56f : 0.68f),
                i -> change(() -> species(i, i < CRYSTAL && PeopleArt.SUBS[i].length > 1 ? random.nextInt(PeopleArt.SUBS[i].length) : 0)));
        if (k.kind == PeopleArt.CUSTOM) note("Mix and match under Build: a head, body, arms, legs, tail and back from anyone, and parts to stick on wherever you like.");
        else if (PeopleArt.SUBS[k.kind].length > 1) {
            head("Which");
            int kind = k.kind;
            tiles(PeopleArt.SUBS[kind], k.sub, 84, (i, x, t, s) -> bust(example(kind, i), x, t, s), i -> change(() -> species(kind, i)));
        }
        head("Build");
        slide("Height", k.tall, 0.7f, 1.3f, v -> k.tall = v);
        slide("Width", k.wide, 0.75f, 1.5f, v -> k.wide = v);
        if (k.kind != PeopleArt.ROBOT) flag("Child", k.child, v -> k.child = v);
        head("Time");
        pick("Age", AGES, k.age, i -> k.age = i);
    }

    private void looks() {
        switch (k.kind) {
            case PeopleArt.HUMAN -> { if (k.people != null) crystal(); else human(); }
            case PeopleArt.CUSTOM -> body("Skin", "Pale parts", "Markings");
            case PeopleArt.ANIMAL -> animal();
            case PeopleArt.REPTILE -> {
                sets("Ready set", new String[]{"Green", "Teal", "Olive", "Rust", "Blue", "Stone", "Violet", "Gold", "Forest"}, PeopleArt.SCALE);
                if (on(MixArt.HEAD) && k.sub == PeopleArt.SNAKE) flag("Hood", k.style < 2, v -> k.style = v ? 0 : 2);
                if (on(MixArt.HEAD) && k.sub == PeopleArt.GECKO) flag("Eye stripe", k.pattern > 1, v -> k.pattern = v ? 2 : 0);
                body("Scales", "Belly", "Markings");
                if (on(MixArt.TAIL) && k.sub != PeopleArt.TURTLE && k.sub != PeopleArt.CROC) {
                    int[] can = {0, PeopleArt.LANTERN, PeopleArt.JAR, PeopleArt.FRUIT, PeopleArt.FLOWER, PeopleArt.BOOK, PeopleArt.BASKET};
                    pickOf("Tail holds", ITEMS, can, k.tailItem, i -> k.tailItem = i);
                }
            }
            case PeopleArt.AQUATIC -> {
                sets("Ready set", new String[]{"Lagoon", "Deep blue", "Coral", "Kelp", "Dusk", "Anemone"}, PeopleArt.FISH_SKIN);
                if (k.sub == PeopleArt.REEF) flag("Stripes", k.style == 0, v -> k.style = v ? 0 : 1);
                if (k.sub == PeopleArt.SEAL) flag("Spots", k.style > 0, v -> k.style = v ? 1 : 0);
                body("Skin", "Belly", "Markings");
            }
            case PeopleArt.ROBOT -> {
                if (region > 0) machine();
                if (on(MixArt.HEAD)) pick("Head", count("Head", PeopleArt.R_HEADS), k.head, i -> k.head = i);
                if (on(MixArt.HEAD)) pick("Eyes", new String[]{"Visor", "One lens", "Two lenses", "Three lenses", "Square", "Rings", "Scanner", "Mismatched"}, k.eyes, i -> k.eyes = i);
                if (on(MixArt.HEAD)) pick("On top", new String[]{"Nothing", "Antenna", "Two antennae", "Dish", "Crest", "Ear caps", "Beacon", "Horns"}, k.crown, i -> k.crown = i);
                if (on(MixArt.HEAD)) slide("Head size", k.skull, 0.7f, 1.5f, v -> k.skull = v);
                tint("Eye light", k.glow, SHINE, v -> k.glow = v);
                tint("Plates", k.metal, PeopleArt.METAL, v -> k.metal = v);
                tint("Joints", k.metal2, PeopleArt.METAL, v -> k.metal2 = v);
                tint("Paint", k.accent, BRIGHT, v -> k.accent = v);
            }
            case PeopleArt.INSECT -> insect();
            case PeopleArt.AVIAN -> bird();
            default -> lynx();
        }
    }

    // ---------------------------------------------------------------- the Crystalline, and those mixed from anyone

    static final int CRYSTAL = PeopleArt.KINDS.length, MIXED = CRYSTAL + 1;
    private static final String[] WHO = java.util.Arrays.copyOf(PeopleArt.KINDS, MIXED + 1);
    static { WHO[CRYSTAL] = "Crystalline"; WHO[MIXED] = "Custom"; }
    private static final Look CRYSTAL_FACE = ModPeople.crystalline(12, 8);
    private static final Look MIXED_FACE = face();

    /** the tile of the species they belong to */
    static int who(Look k) { return k.kind == PeopleArt.CUSTOM ? MIXED : k.people != null ? CRYSTAL : k.kind; }

    private static String what(Look k) {
        return k.kind == PeopleArt.CUSTOM || k.people != null ? WHO[who(k)] : k.alu ? "Voidmoth" : PeopleArt.SUBS[k.kind].length > 1 ? PeopleArt.SUBS[k.kind][k.sub] : PeopleArt.KINDS[k.kind];
    }

    /** someone with an Astrolynx's visor, which shows a face in conversation */
    private boolean visor() { return (k.of == null ? k : k.of[MixArt.HEAD]).kind == PeopleArt.ASTRO; }

    private void crystal() {
        if (on(MixArt.HEAD)) {
            head("Crown");
            tiles(ModPeople.CROWNS, ModPeople.crown(k), 84, (i, x, t, s) -> {
                Look one = k.copy();
                ModPeople.crown(one, i);
                bust(one, x, t, s, 1.25f, 0.7f);
            }, i -> change(() -> ModPeople.crown(k, i)));
        }
        int is = -1;
        for (int i = 0; i < ModPeople.PALETTES.length; i++) if (ModPeople.PALETTES[i][0] == k.skin && ModPeople.PALETTES[i][5] == k.glow) is = i;
        pick("Ready set", ModPeople.COLORS, is, i -> { ModPeople.paint(k, ModPeople.PALETTES[i]);});
        tint("Crystal", k.skin, FURRY, v -> k.skin = v);
        tint("Pale parts", k.belly, FURRY, v -> k.belly = v);
        tint("Dark parts", k.mark, FURRY, v -> k.mark = v);
        if (on(MixArt.HEAD)) {
            tint("Crown", k.hair, FURRY, v -> k.hair = v);
            tint("Eyes", k.eye, SHINE, v -> k.eye = k.eye2 = v);
        }
        tint("Glow", k.glow, SHINE, v -> k.glow = v);
    }

    /** while one region of a mixed person is laid out or changed, k is that region's look and whole is the person */
    private int region = -1;
    private Look whole;

    private void within(int r, Runnable does) {
        if (r < 0 || k.of == null || k.of[r] == null) { if (r < 0) does.run(); return; }
        Look all = whole = k;
        region = r;
        k = all.of[r];
        String was = colors(k);
        try { does.run(); } finally { if (!was.equals(colors(k))) k.natural = true; all.of[r] = k; k = all; whole = null; region = -1; }
    }

    private static String colors(Look d) { return d.skin + " " + d.belly + " " + d.mark + " " + d.hair + " " + d.eye + " " + d.glow + " " + d.metal + " " + d.metal2 + " " + d.accent; }

    /** whether an option belongs on the page: always for ordinary people, and for a mixed one's region if it is one of these */
    private boolean on(int... regions) {
        if (region < 0) return true;
        for (int r : regions) if (r == region) return true;
        return false;
    }

    /** where a region can come from: kind (or CRYSTAL), sub, and for machines and Astrolynx tails which one; null for none */
    private static final int[][][] FROM = from();

    private static int[][][] from() {
        final int A = PeopleArt.ANIMAL, R = PeopleArt.REPTILE, Q = PeopleArt.AQUATIC, M = PeopleArt.ROBOT, I = PeopleArt.INSECT, L = PeopleArt.ASTRO, V = PeopleArt.AVIAN;
        List<int[]> heads = new ArrayList<>();
        for (int kind = 0; kind < PeopleArt.KINDS.length; kind++) if (kind != M) for (int sub = 0; sub < PeopleArt.SUBS[kind].length; sub++) heads.add(new int[]{kind, sub, 0});
        heads.add(new int[]{CRYSTAL, 0, 0});
        heads.addAll(row(M, PeopleArt.R_HEADS));
        for (int i = 0; i < MixArt.PLAIN.length; i++) heads.add(new int[]{PeopleArt.CUSTOM, i, 0});
        List<int[]> bodies = list(new int[][]{{0, 0}, {A, PeopleArt.DOG}, {A, PeopleArt.CAT}, {A, PeopleArt.SNOW}, {A, PeopleArt.HAMSTER}, {R, PeopleArt.GECKO}, {R, PeopleArt.FROG}, {Q, PeopleArt.REEF}, {Q, PeopleArt.SEAL}, {I, 0}, {L, 0}, {V, 1}, {V, 2}, {CRYSTAL, 0}});
        bodies.addAll(row(M, PeopleArt.R_BODIES));
        List<int[]> arms = list(new int[][]{{0, 0}, {A, PeopleArt.DOG}, {A, PeopleArt.CAT}, {A, PeopleArt.SNOW}, {A, PeopleArt.HAMSTER}, {R, PeopleArt.GECKO}, {R, PeopleArt.FROG}, {Q, PeopleArt.REEF}, {Q, PeopleArt.SEAL}, {I, 0}, {L, 0}, {V, 0}, {V, 1}, {V, 2}, {CRYSTAL, 0}});
        arms.addAll(row(M, PeopleArt.R_ARMS));
        arms.add(null);
        List<int[]> legs = list(new int[][]{{0, 0}, {A, PeopleArt.DOG}, {A, PeopleArt.BEAR}, {A, PeopleArt.DEER}, {A, PeopleArt.CAT}, {A, PeopleArt.SNOW}, {A, PeopleArt.HAMSTER}, {R, PeopleArt.GECKO}, {R, PeopleArt.TURTLE}, {Q, PeopleArt.REEF}, {I, 0}, {L, 0}, {V, 0}, {V, 2}, {CRYSTAL, 0}});
        legs.addAll(row(M, PeopleArt.R_LEGS));
        List<int[]> tails = new ArrayList<>();
        tails.add(null);
        tails.addAll(list(new int[][]{{A, PeopleArt.CAT}, {A, PeopleArt.DOG}, {A, PeopleArt.FOX}, {A, PeopleArt.WOLF}, {A, PeopleArt.RACCOON}, {A, PeopleArt.PANDA}, {A, PeopleArt.SNOW}, {A, PeopleArt.LION}, {A, PeopleArt.MOUSE}, {A, PeopleArt.RABBIT}, {A, PeopleArt.HAMSTER},
                {R, PeopleArt.GECKO}, {R, PeopleArt.CROC}, {R, PeopleArt.CHAMELEON}, {R, PeopleArt.TURTLE}, {Q, PeopleArt.REEF}, {Q, PeopleArt.ORCA}, {I, 0}, {I, 1}, {V, 0}, {V, 1}, {V, 2}, {V, 4}}));
        tails.addAll(row(L, PeopleArt.LynxArt.TAILS.length));
        List<int[]> backs = new ArrayList<>();
        backs.add(null);
        backs.addAll(list(new int[][]{{I, 0}, {I, 1}, {R, PeopleArt.TURTLE}, {Q, PeopleArt.SHARK}, {CRYSTAL, 0}}));
        for (int i = 1; i < PeopleArt.R_PACKS; i++) backs.add(new int[]{M, 0, i});
        List<List<int[]>> all = List.of(heads, bodies, arms, arms, legs, tails, backs);
        int[][][] out = new int[all.size()][][];
        for (int i = 0; i < out.length; i++) out[i] = all.get(i).toArray(new int[0][]);
        return out;
    }

    private static List<int[]> list(int[][] of) { List<int[]> l = new ArrayList<>(); for (int[] o : of) l.add(new int[]{o[0], o[1], 0}); return l; }
    private static List<int[]> row(int kind, int n) { List<int[]> l = new ArrayList<>(); for (int i = 0; i < n; i++) l.add(new int[]{kind, 0, i}); return l; }

    private static final String[] R_BODY = {"Boxy", "Barrel", "Wide", "Core", "Bare frame", "Ball", "Layers", "Narrow"}, R_LEG = {"Pistons", "Heavy boots", "Springy", "One wheel", "Treads", "Hover", "Thin", "Coils"},
            R_PACK = {"Nothing", "Backpack", "Exhausts", "Cape", "Solar panels"};

    private static String called(int r, int[] f) {
        if (f == null) return "None";
        if (f[0] == CRYSTAL) return r == MixArt.BACK ? "Shards" : "Crystalline";
        if (f[0] == PeopleArt.CUSTOM) return MixArt.PLAIN[f[1]];
        if (f[0] == PeopleArt.ROBOT) return r == MixArt.BODY ? R_BODY[f[2]] : r == MixArt.LEGS ? R_LEG[f[2]] : r == MixArt.BACK ? R_PACK[f[2]] : "Machine " + (f[2] + 1);
        if (f[0] == PeopleArt.ASTRO) return r == MixArt.TAIL ? PeopleArt.LynxArt.TAILS[f[2]] : "Astrolynx";
        if (r == MixArt.BACK) return f[0] == PeopleArt.INSECT ? PeopleArt.SUBS[f[0]][f[1]] + " wings" : f[0] == PeopleArt.REPTILE ? "Shell" : "Fin";
        if (f[0] == PeopleArt.HUMAN) return "Human-like";
        return PeopleArt.SUBS[f[0]][f[1]];
    }

    private static int which(int r, Look d) {
        return switch (r) { case MixArt.HEAD -> d.head; case MixArt.BODY -> d.body; case MixArt.LEGS -> d.legKind; case MixArt.TAIL -> d.tail; case MixArt.BACK -> d.pack; default -> d.armA; };
    }

    private static boolean from(int r, int[] f, Look d) {
        if (f == null || d == null) return f == null && d == null;
        if (f[0] == CRYSTAL) return d.people != null;
        return d.people == null && f[0] == d.kind && f[1] == d.sub && (f[0] != PeopleArt.ROBOT && (f[0] != PeopleArt.ASTRO || r != MixArt.TAIL) || f[2] == which(r, d));
    }

    /** one region from someone, in the person's own colors */
    private static Look take(Look k, int r, int[] f, long seed) {
        if (f == null) return null;
        Look d;
        if (f[0] == CRYSTAL) d = ModPeople.crystalline(seed, k.age);
        else if (f[0] == PeopleArt.CUSTOM) { d = new Look(); d.kind = PeopleArt.CUSTOM; d.sub = f[1]; }
        else d = PeopleArt.look(f[0], f[1], seed, seed * 31 + 7, k.age);
        if (f[0] == PeopleArt.ROBOT) { d.head = d.body = d.legKind = d.pack = d.armA = f[2] % (r == MixArt.NEAR || r == MixArt.FAR ? PeopleArt.R_ARMS : 99); if (r != MixArt.HEAD) d.head = 0; if (r != MixArt.BODY) d.body = 0; if (r != MixArt.LEGS) d.legKind = 0; if (r != MixArt.BACK) d.pack = 0; if (r != MixArt.NEAR && r != MixArt.FAR) d.armA = 0; }
        if (f[0] == PeopleArt.ASTRO) { if (r == MixArt.TAIL) d.tail = f[2]; d.metal = 0x6A2490; }
        d.hat = 0;
        d.oli = d.molly = d.alu = false;
        paint(k, d);
        return d;
    }

    private static void paint(Look k, Look d) { if (d != null && !d.natural) ModPeople.paint(d, new int[]{k.skin, k.belly, k.mark, k.hair, k.eye, k.glow}); }
    private void paintAll() { for (Look d : k.of) paint(k, d); }

    /** the same person, ready to be taken apart */
    static Look mixed(Look was) {
        Look k = was.copy();
        int machine = was.kind;
        k.kind = PeopleArt.CUSTOM;
        k.sub = 0;
        k.people = k.variants = null;
        k.oli = k.molly = k.alu = false;
        k.wing = null;
        k.hem = was.kind == PeopleArt.ROBOT ? PeopleArt.TROUSERS : was.hem;
        if (machine == PeopleArt.ROBOT) { k.skin = was.metal; k.belly = was.metal2; k.mark = k.hair = was.accent; k.eye = was.glow; k.top = was.metal2; k.legs = was.accent; k.trim = was.accent; k.leather = 0x4A3428; k.bodice = PeopleArt.SLEEVELESS; }
        if (k.bodice > PeopleArt.LONG) k.bodice = PeopleArt.LONG;
        k.arms = was.kind == PeopleArt.INSECT;
        k.of = new Look[MixArt.REGIONS.length];
        for (int i = 0; i < k.of.length; i++) k.of[i] = was.copy();
        if (machine == PeopleArt.ROBOT) { k.of[MixArt.FAR].armA = was.armB; k.of[MixArt.FAR].handA = was.handB; }
        if (was.people != null || was.kind == PeopleArt.HUMAN || was.kind == PeopleArt.ROBOT || was.kind == PeopleArt.REPTILE && was.sub == PeopleArt.FROG) k.of[MixArt.TAIL] = null;
        boolean back = was.people != null || was.kind == PeopleArt.INSECT || was.kind == PeopleArt.REPTILE && was.sub == PeopleArt.TURTLE || was.kind == PeopleArt.ROBOT && was.pack > 0
                || was.kind == PeopleArt.AQUATIC && (was.sub == PeopleArt.SHARK || was.sub == PeopleArt.ORCA || was.sub == PeopleArt.DOLPHIN);
        if (!back) k.of[MixArt.BACK] = null;
        MixArt.settle(k);
        return k;
    }

    /** a surprise */
    Look mixture(int age) {
        Look k = mixed(PeopleArt.look(random.nextInt(4), -1, random.nextLong(), random.nextLong(), age));
        for (int r = 0; r < k.of.length; r++) {
            int[][] f = FROM[r];
            int i = random.nextInt(f.length);
            if (r == MixArt.HEAD) i = random.nextInt(f.length - MixArt.PLAIN.length); // these have no face yet
            if (r == MixArt.FAR && random.nextInt(4) > 0) k.of[r] = k.of[MixArt.NEAR] == null ? null : k.of[MixArt.NEAR].copy();
            else k.of[r] = take(k, r, f[f[i] == null && r < MixArt.TAIL ? 0 : i], random.nextInt());
        }
        k.arms = random.nextInt(8) == 0;
        for (int n = random.nextInt(4); n > 0; n--) { int p; do p = random.nextInt(MixArt.NAMES.length); while (MixArt.GROUP[p] < 2); k.stuck = with(k.stuck, MixArt.fresh(p)); }
        MixArt.settle(k);
        return k;
    }

    /** the one on Custom's tile */
    private static Look face() {
        Look k = mixed(PeopleArt.look(PeopleArt.ANIMAL, PeopleArt.FOX, 3, 24, 8));
        k.of[MixArt.BACK] = take(k, MixArt.BACK, new int[]{PeopleArt.INSECT, 1, 0}, 4);
        k.of[MixArt.FAR] = take(k, MixArt.FAR, new int[]{PeopleArt.ROBOT, 0, 1}, 4);
        k.stuck = with(with(null, MixArt.fresh(29)), MixArt.fresh(58));
        return k;
    }

    /** throws if a mixed person read from text can't be */
    private static void sound(Look k) {
        boolean ok = k.of != null && k.sub == 0 && k.age >= 0 && k.age <= 8 && k.of[MixArt.HEAD] != null && k.of[MixArt.BODY] != null && k.of[MixArt.LEGS] != null;
        if (ok) for (int i = 0; i < k.of.length; i++) {
            Look d = k.of[i];
            if (d == null) continue;
            boolean plain = i == MixArt.HEAD && d.kind == PeopleArt.CUSTOM;
            ok &= d.of == null && d.stuck == null && (plain ? d.sub >= 0 && d.sub < MixArt.PLAIN.length : d.kind >= 0 && d.kind < PeopleArt.SUBS.length && d.sub >= 0 && d.sub < PeopleArt.SUBS[d.kind].length);
        }
        int[] s = k.stuck;
        if (ok && s != null) {
            ok = s.length % MixArt.EACH == 0 && s.length <= MixArt.MOST * MixArt.EACH;
            for (int i = 0; ok && i < s.length; i += MixArt.EACH) ok = s[i] >= 0 && s[i] < MixArt.NAMES.length && s[i + MixArt.PLACE] >= 0 && s[i + MixArt.PLACE] < MixArt.PLACES.length && Math.abs(s[i + MixArt.X]) <= 3000 && Math.abs(s[i + MixArt.Y]) <= 3000
                    && s[i + MixArt.SIZE] >= 10 && s[i + MixArt.SIZE] <= 600 && s[i + MixArt.COLOR] >= -6;
        }
        if (!ok) throw new IllegalArgumentException("no such person");
    }

    // ---------------------------------------------------------------- building

    private static final String[] PAGES = {"Parts", "Head", "Body", "Near arm", "Far arm", "Legs", "Tail", "Back", "Colors"};
    /** the open page of PAGES, the open group of parts, and the chosen part or -1 */
    int build = 1, group, sel = -1;
    /** a region's page shows its options instead of whose it could be */
    boolean adjust;
    /** 1: a part is being dragged, 2: its ring; mirror: it is the other of the pair that is held */
    private int grab;
    private boolean mirror;
    private float grabX, grabY;
    private Zone ground;

    private int parts() { return k.stuck == null ? 0 : k.stuck.length / MixArt.EACH; }

    static int[] with(int[] all, int[] one) {
        int n = all == null ? 0 : all.length;
        int[] out = n == 0 ? new int[one.length] : java.util.Arrays.copyOf(all, n + one.length);
        System.arraycopy(one, 0, out, n, one.length);
        return out;
    }

    private int its(int what) { return k.stuck[sel * MixArt.EACH + what]; }
    private void its(int what, int to) { k.stuck[sel * MixArt.EACH + what] = to; }
    private void bit(int bit, boolean on) { its(MixArt.FLAGS, on ? its(MixArt.FLAGS) | bit : its(MixArt.FLAGS) & ~bit); }

    private void add(int[] one) {
        if (parts() >= MixArt.MOST) { say("That is as many parts as fit"); return; }
        k.stuck = with(k.stuck, one);
        sel = parts() - 1;
    }

    private void remove() {
        int at = sel * MixArt.EACH;
        int[] out = new int[k.stuck.length - MixArt.EACH];
        System.arraycopy(k.stuck, 0, out, 0, at);
        System.arraycopy(k.stuck, at + MixArt.EACH, out, at, out.length - at);
        k.stuck = out.length == 0 ? null : out;
        sel = -1;
    }

    /** nearer the front or the back */
    private void raise(int by) {
        int to = sel + by;
        if (to < 0 || to >= parts()) return;
        for (int i = 0; i < MixArt.EACH; i++) { int a = sel * MixArt.EACH + i, b = to * MixArt.EACH + i, was = k.stuck[a]; k.stuck[a] = k.stuck[b]; k.stuck[b] = was; }
        sel = to;
    }

    private void choices(String[] names, int is, IntConsumer to) {
        float x = inL, hh = 34 * u;
        for (int i = 0; i < names.length; i++) {
            int me = i;
            float cw = width(names[i], 14) + 22 * u;
            if (x + cw > inR && x > inL) { x = inL; y += hh + 6 * u; }
            if (seen(hh)) {
                round(i == is ? 0x4C68D0 : CARD, 1, x, y, x + cw, y + hh, 17 * u);
                text(names[i], x + cw / 2, y + 22 * u, 14, i == is ? 0xFFFFFF : NAME, 0, cw - 10 * u);
                zone(x, y, x + cw, y + hh, () -> to.accept(me));
            }
            x += cw + 6 * u;
        }
        y += hh + 10 * u;
    }

    private void build() {
        choices(PAGES, build, i -> { build = i; sel = -1; scroll[tab] = 0; });
        if (build == 0) { stickers(); return; }
        if (build == PAGES.length - 1) { shared(); return; }
        int r = build - 1;
        int[][] f = FROM[r];
        String[] names = new String[f.length];
        int is = -1;
        for (int i = 0; i < f.length; i++) { names[i] = called(r, f[i]); if (is < 0 && from(r, f[i], k.of[r])) is = i; }
        if (is < 0 && k.of[r] != null) { // another of its kind, which has the same shape
            Look d = k.of[r];
            for (int i = 0; i < f.length && is < 0; i++) if (f[i] != null && f[i][0] == d.kind && d.people == null && r != MixArt.HEAD && r != MixArt.TAIL && d.kind != PeopleArt.ANIMAL && d.kind != PeopleArt.ROBOT) is = i;
        }
        if (k.of[r] != null) {
            float half = (inR - inL - 6 * u) / 2;
            if (seen(36 * u)) for (int i = 0; i < 2; i++) { boolean to = i == 1; button(i == 0 ? "Swap" : "Adjust", inL + i * (half + 6 * u), y, inL + i * (half + 6 * u) + half, y + 36 * u, adjust == to, () -> { adjust = to; scroll[tab] = 0; }); }
            y += 46 * u;
        }
        if (r == MixArt.NEAR || r == MixArt.FAR) {
            int other = MixArt.NEAR + MixArt.FAR - r;
            action(r == MixArt.NEAR ? "Same on the far side" : "Same on the near side", () -> k.of[other] = k.of[r] == null ? null : k.of[r].copy());
            flag("A second pair", k.arms, v -> k.arms = v);
        }
        if (k.of[r] != null && adjust) {
            boolean own = k.of[r].natural;
            flag("Colors of its own", own, v -> { k.of[r].natural = v; if (v) natural(r); else paint(k, k.of[r]); });
            Look d = k.of[r];
            head(is >= 0 ? names[is] : what(d));
            if (d.kind == PeopleArt.CUSTOM) within(r, () -> body("Skin", "Pale parts", "Markings")); else within(r, this::looks);
            return;
        }
        tiles(names, is, 84, (i, x, t, s) -> preview(r, f[i], i, x, t, s), i -> change(() -> {
            k.of[r] = take(k, r, f[i], 40 + i);
            if (r == MixArt.HEAD && f[i][0] == PeopleArt.CUSTOM && !hasEyes()) { // so that somebody looks back
                k.stuck = with(with(k.stuck, MixArt.fresh(0)), MixArt.fresh(12));
                sel = -1;
            }
        }));
    }

    private boolean hasEyes() {
        for (int i = 0; i < parts(); i++) if (k.stuck[i * MixArt.EACH + MixArt.PLACE] == 0 && MixArt.GROUP[k.stuck[i * MixArt.EACH]] == 0) return true;
        return false;
    }

    /** the colors that kind is born with */
    private void natural(int r) {
        for (int i = 0; i < FROM[r].length; i++) if (FROM[r][i] != null && from(r, FROM[r][i], k.of[r])) {
            Look born = FROM[r][i][0] == CRYSTAL ? ModPeople.crystalline(40 + i, k.age) : FROM[r][i][0] == PeopleArt.CUSTOM ? k : PeopleArt.look(FROM[r][i][0], FROM[r][i][1], 40 + i, (40 + i) * 31L + 7, k.age);
            Look d = k.of[r];
            d.skin = born.skin; d.belly = born.belly; d.mark = born.mark; d.hair = born.hair; d.eye = born.eye; d.eye2 = born.eye2; d.glow = born.glow;
            d.metal = born.metal; d.metal2 = born.metal2; d.accent = born.accent; d.coat = born.coat;
            if (born.wing != null) d.wing = born.wing.clone();
            return;
        }
    }

    /** where the middle of each region is, up from the feet, sideways, and how large it is shown */
    private static final float[][] LOOK_AT = {{17.6f, 0.4f, 1.3f}, {10.8f, 0, 1.7f}, {10.6f, -1.6f, 2}, {10.6f, 1.8f, 2}, {4.2f, 0, 1.9f}, {8, -3, 1.35f}, {12, -1.2f, 1.15f}};

    /** the person with that region instead */
    private void preview(int r, int[] f, int i, float x, float y, float size) {
        Look d = k.copy();
        d.of[r] = take(d, r, f, 40 + i);
        d.child = false;
        d.tall = 1;
        d.item = 0;
        if (r != MixArt.HEAD) d.bodice = PeopleArt.BARE; // nothing in the way
        if (r == MixArt.LEGS || r == MixArt.BODY) d.hem = PeopleArt.LOIN;
        if (r > 0) d.extra = 0;
        if (r != MixArt.HEAD) d.stuck = null;
        float[] at = LOOK_AT[r];
        float px = size * at[2], s = px / 20;
        PeopleArt.person(c, p, d, x + size / 2 - at[1] * s, y + size / 2 + at[0] * s, px, false, 0, 0.5f, 0, 1);
        reset();
    }

    private void shared() {
        note("These go for everything that has no colors of its own.");
        pick("Ready set", new String[]{"Green", "Teal", "Olive", "Rust", "Blue", "Stone", "Violet", "Gold", "Forest"}, -1, i -> { int[] s = PeopleArt.SCALE[i]; k.skin = s[0]; k.belly = s[1]; k.mark = s[2]; paintAll(); });
        tint("Skin", k.skin, FURRY, v -> { k.skin = v; paintAll(); });
        tint("Pale parts", k.belly, FURRY, v -> { k.belly = v; paintAll(); });
        tint("Markings", k.mark, FURRY, v -> { k.mark = v; paintAll(); });
        tint("Hair", k.hair, FURRY, v -> { k.hair = v; paintAll(); });
        tint("Eyes", k.eye, EYE, v -> { k.eye = k.eye2 = v; paintAll(); });
        tint("Glow", k.glow, SHINE, v -> { k.glow = v; paintAll(); });
        action("Everything in these colors", () -> { for (Look d : k.of) if (d != null) d.natural = false; paintAll(); });
    }

    private void stickers() {
        if (sel >= parts()) sel = -1;
        if (sel >= 0) {
            head(MixArt.NAMES[its(MixArt.PART)]);
            float g = 6 * u, bw = (inR - inL - 3 * g) / 4;
            String[] label = {"Copy", "To front", "To back", "Remove"};
            Runnable[] does = {() -> { int[] one = java.util.Arrays.copyOfRange(k.stuck, sel * MixArt.EACH, (sel + 1) * MixArt.EACH); one[MixArt.X] -= 80; one[MixArt.Y] += 80; add(one); }, () -> raise(1), () -> raise(-1), this::remove};
            if (seen(40 * u)) for (int i = 0; i < 4; i++) { int me = i; button(label[i], inL + i * (bw + g), y, inL + i * (bw + g) + bw, y + 36 * u, false, () -> change(does[me])); }
            y += 44 * u;
            slide("Size", its(MixArt.SIZE) / 100f, 0.3f, 3, v -> its(MixArt.SIZE, Math.round(v * 100)));
            slide("Turn", its(MixArt.TURN), -180, 180, v -> its(MixArt.TURN, Math.round(v)));
            pick("Color of", MixArt.TONES, its(MixArt.COLOR) < 0 ? -its(MixArt.COLOR) - 1 : -1, i -> its(MixArt.COLOR, -i - 1));
            tint("Color", MixArt.tone(k, its(MixArt.COLOR)), BRIGHT, v -> { if (sel >= 0) its(MixArt.COLOR, v); });
            flag("One on each side", (its(MixArt.FLAGS) & MixArt.PAIR) != 0, v -> bit(MixArt.PAIR, v));
            flag("Mirrored", (its(MixArt.FLAGS) & MixArt.FLIP) != 0, v -> bit(MixArt.FLIP, v));
            if (its(MixArt.PLACE) < 2) flag("Behind", (its(MixArt.FLAGS) & MixArt.BEHIND) != 0, v -> bit(MixArt.BEHIND, v));
            pick("Sits on", MixArt.PLACES, its(MixArt.PLACE), this::move);
            head("Add another");
        } else note(parts() == 0 ? "Tap a part to stick it on, then drag it anywhere on the person." : "Tap a part on the person to change it, or drag it somewhere else.");
        choices(MixArt.GROUPS, group, i -> group = i);
        List<Integer> of = new ArrayList<>();
        for (int i = 0; i < MixArt.NAMES.length; i++) if (MixArt.GROUP[i] == group) of.add(i);
        String[] names = new String[of.size()];
        for (int i = 0; i < names.length; i++) names[i] = MixArt.NAMES[of.get(i)];
        tiles(names, -1, 76, (i, x, t, s) -> { round(0x5A6496, 1, x + 6 * u, t + 6 * u, x + s - 6 * u, t + s, 8 * u); MixArt.sample(c, p, k, of.get(i), x + s / 2, t + s / 2, s * 0.68f, MixArt.tone(k, MixArt.fresh(of.get(i))[MixArt.COLOR]), 1.2f); reset(); }, i -> change(() -> add(MixArt.fresh(of.get(i)))));
        if (parts() > 0) action("Take all parts off", () -> { k.stuck = null; sel = -1; });
    }

    /** on another part of the body, in the same place on the screen */
    private void move(int place) {
        int was = its(MixArt.PLACE);
        if (was == place) return;
        float[] at = MixArt.toScreen(was, its(MixArt.X) / 100f, its(MixArt.Y) / 100f), to = MixArt.toPlace(place, at[0], at[1]);
        its(MixArt.PLACE, place);
        put(to[0], to[1]);
        its(MixArt.SIZE, Math.max(25, Math.min(400, Math.round(its(MixArt.SIZE) * MixArt.unit(was) / MixArt.unit(place)))));
        its(MixArt.TURN, turn(its(MixArt.TURN) + MixArt.turn(was) - MixArt.turn(place)));
        if (place > 1) bit(MixArt.BEHIND, false);
    }

    private void put(float x, float y) {
        its(MixArt.X, Math.round(100 * Math.max(-18, Math.min(18, x))));
        its(MixArt.Y, Math.round(100 * Math.max(-26, Math.min(18, y))));
    }

    private static int turn(float a) { return Math.floorMod(Math.round(a) + 180, 360) - 180; }

    /** the middle of a part, in its place; other: of the second of a pair */
    private float[] middle(int i, boolean other) {
        int at = i * MixArt.EACH, place = k.stuck[at + MixArt.PLACE];
        float[] o = off(i);
        float x = k.stuck[at + MixArt.X] / 100f + o[0], y = k.stuck[at + MixArt.Y] / 100f + o[1];
        return new float[]{other ? 2 * MixArt.axis(place) - x : x, y};
    }

    /** from where a part sits to its middle */
    private float[] off(int i) {
        int at = i * MixArt.EACH;
        float size = k.stuck[at + MixArt.SIZE] / 100f, n = MixArt.across(k.stuck[at]) * ((k.stuck[at + MixArt.FLAGS] & MixArt.FLIP) != 0 ? -size : size), m = MixArt.middle(k.stuck[at]) * size;
        float s = (float) Math.sin(Math.toRadians(k.stuck[at + MixArt.TURN])), o = (float) Math.cos(Math.toRadians(k.stuck[at + MixArt.TURN]));
        return new float[]{n * o - m * s, n * s + m * o};
    }

    private float reach(int i) { return Math.max(0.7f, MixArt.radius(k.stuck[i * MixArt.EACH]) * k.stuck[i * MixArt.EACH + MixArt.SIZE] / 100f); }

    private boolean sticking() { return k.kind == PeopleArt.CUSTOM && tab == 1 && build == 0 && picking == null; }

    /** at: 0 the handle that turns and sizes, 1 the cross that removes; where on the screen */
    private float[] handle(int at) {
        int place = its(MixArt.PLACE);
        float[] m = middle(sel, false);
        float a = (float) Math.toRadians(its(MixArt.TURN) + (at == 0 ? -45 : 135)), far = Math.max(reach(sel) * 1.25f, 24 * u / MixArt.unit(place));
        return MixArt.toScreen(place, m[0] + far * (float) Math.cos(a), m[1] + far * (float) Math.sin(a));
    }

    private void ring() {
        if (!sticking() || sel < 0 || sel >= parts()) return;
        int place = its(MixArt.PLACE);
        float[] m = middle(sel, false), at = MixArt.toScreen(place, m[0], m[1]);
        float far = Math.max(reach(sel) * 1.25f, 24 * u / MixArt.unit(place)) * MixArt.unit(place);
        p.setStyle(Paint.Style.STROKE);
        p.setStrokeWidth(1.8f * u);
        p.setColor(0xD0FFFFFF);
        c.drawCircle(at[0], at[1], far, p);
        p.setStyle(Paint.Style.FILL);
        float[] a = handle(0), b = handle(1);
        p.setColor(0xFF5C7CE0); c.drawCircle(a[0], a[1], 11 * u, p);
        p.setColor(0xFFC8505C); c.drawCircle(b[0], b[1], 11 * u, p);
        p.setStyle(Paint.Style.STROKE);
        p.setStrokeWidth(2.2f * u);
        p.setColor(0xFFFFFFFF);
        rect.set(a[0] - 5 * u, a[1] - 5 * u, a[0] + 5 * u, a[1] + 5 * u);
        c.drawArc(rect, -60, 270, false, p);
        c.drawLine(b[0] - 4 * u, b[1] - 4 * u, b[0] + 4 * u, b[1] + 4 * u, p);
        c.drawLine(b[0] - 4 * u, b[1] + 4 * u, b[0] + 4 * u, b[1] - 4 * u, p);
        p.setStyle(Paint.Style.FILL);
    }

    /** a finger on the person: whether it takes hold of a part */
    private boolean take(float x, float y) {
        if (!sticking()) return false;
        if (sel >= 0 && sel < parts()) for (int i = 0; i < 2; i++) {
            float[] h = handle(i);
            if (Math.hypot(x - h[0], y - h[1]) > 20 * u) continue;
            if (i == 0) { grab = 2; mirror = false; return true; }
            pressed = false;
            held = null;
            change(this::remove);
            return true;
        }
        for (int i = parts() - 1; i >= -1; i--) { // the chosen one first
            int n = i == parts() - 1 && sel >= 0 && sel < parts() ? sel : i;
            if (n < 0) break;
            for (int other = 0; other < ((k.stuck[n * MixArt.EACH + MixArt.FLAGS] & MixArt.PAIR) != 0 ? 2 : 1); other++) if (hit(n, other == 1, x, y)) return hold(n, other == 1, x, y);
            if (n != i) for (int other = 0; other < ((k.stuck[i * MixArt.EACH + MixArt.FLAGS] & MixArt.PAIR) != 0 ? 2 : 1); other++) if (hit(i, other == 1, x, y)) return hold(i, other == 1, x, y);
        }
        return false;
    }

    float[] seenAt(int i, boolean other) { float[] m = middle(i, other); return MixArt.toScreen(k.stuck[i * MixArt.EACH + MixArt.PLACE], m[0], m[1]); }

    private boolean hit(int i, boolean other, float x, float y) {
        float[] at = seenAt(i, other);
        return Math.hypot(x - at[0], y - at[1]) < Math.max(13 * u, reach(i) * 0.9f * MixArt.unit(k.stuck[i * MixArt.EACH + MixArt.PLACE]));
    }

    private boolean hold(int i, boolean other, float x, float y) {
        float[] at = seenAt(i, other);
        sel = i;
        grab = 1;
        mirror = other;
        grabX = x - at[0];
        grabY = y - at[1];
        return true;
    }

    /** where the finger has taken it */
    private void drop(float x, float y) {
        int place = its(MixArt.PLACE);
        if (grab == 2) {
            float[] m = middle(sel, false), f = MixArt.toPlace(place, x, y);
            float dx = f[0] - m[0], dy = f[1] - m[1], x0 = m[0], y0 = m[1];
            its(MixArt.SIZE, Math.max(25, Math.min(400, Math.round(100 * (float) Math.hypot(dx, dy) / 1.25f / MixArt.radius(its(MixArt.PART))))));
            its(MixArt.TURN, turn((float) Math.toDegrees(Math.atan2(dy, dx)) + 45));
            centre(x0, y0);
            return;
        }
        if (Math.abs(x - downX) + Math.abs(y - downY) < 5 * u && !moved) return;
        moved = true;
        int on = MixArt.under(x - grabX, y - grabY);
        if (on >= 0 && on != place && !mirror) { move(on); place = on; }
        float[] at = MixArt.toPlace(place, x - grabX, y - grabY);
        centre(mirror ? 2 * MixArt.axis(place) - at[0] : at[0], at[1]);
    }

    /** puts the chosen part's middle there */
    private void centre(float x, float y) {
        float[] o = off(sel);
        put(x - o[0], y - o[1]);
    }


    private void body(String skin, String belly, String mark) {
        tint(skin, k.skin, FURRY, v -> k.skin = v);
        tint(belly, k.belly, FURRY, v -> k.belly = v);
        tint(mark, k.mark, FURRY, v -> k.mark = v);
        if (on(MixArt.HEAD)) tint("Eyes", k.eye, EYE, v -> k.eye = k.eye2 = v);
    }

    /** ready sets of skin, belly and markings */
    private void sets(String label, String[] names, int[][] sets) {
        int is = -1;
        for (int i = 0; i < sets.length; i++) if (sets[i][0] == k.skin && sets[i][1] == k.belly) is = i;
        pick(label, names, is, i -> { k.skin = sets[i][0]; k.belly = sets[i][1]; k.mark = sets[i][2]; });
    }

    private void human() {
        if (region > 0) { tint("Skin", k.skin, FURRY, v -> k.skin = v); return; }
        int[] skins = new int[20];
        for (int i = 0; i < 20; i++) skins[i] = PeopleArt.SKIN[i < 8 ? i / 4 : 2 + (i - 8) % 7][i < 8 ? i % 4 : 1 + (i - 8) / 7];
        tint("Skin", k.skin, skins, v -> { k.skin = v; k.belly = mix(v, 0xD0605C, 0.35f); });
        pick("Hair", new String[]{"Short", "Long", "Top knot", "Ponytail", "Curly", "Mohawk", "Bald", "Braid", "Bob", "Spiky", "High ponytail", "Wavy"}, k.style, i -> { k.style = i; if (tallHair(k)) { if (k.hat > 1) k.hat = 0; if (whole != null && whole.hat > 1) whole.hat = 0; } });
        int[] hair = new int[PeopleArt.HAIR.length + PeopleArt.ODD_HAIR.length];
        System.arraycopy(PeopleArt.HAIR, 0, hair, 0, PeopleArt.HAIR.length);
        System.arraycopy(PeopleArt.ODD_HAIR, 0, hair, PeopleArt.HAIR.length, PeopleArt.ODD_HAIR.length);
        tint("Hair color", k.hair, hair, v -> k.hair = v);
        pick("Beard", new String[]{"None", "Full", "Goatee", "Mustache"}, k.beard, i -> k.beard = i);
        pick("Ears", new String[]{"Round", "Long", "Pointed"}, k.ears % 3, i -> k.ears = i);
        pick("Marks", new String[]{"None", "Brow dots", "Cheek stripes", "Freckles", "Brow mark"}, k.pattern, i -> k.pattern = i);
        tint("Mark color", k.mark, BRIGHT, v -> k.mark = v);
        tint("Lips", k.belly, new int[]{0xE8A498, 0xC87068, 0x9A4844, 0x6E3436, 0xD85470, 0x7E54B8}, v -> k.belly = v);
        if (on(MixArt.HEAD)) tint("Eyes", k.eye, EYE, v -> k.eye = v);
    }

    private static boolean tallHair(Look k) { return k.style == 2 || k.style == 4 || k.style == 5 || k.style == 9 || k.style == 10; }

    private void animal() {
        int s = k.sub, eye = k.eye, eye2 = k.eye2;
        String[] coats = s == PeopleArt.CAT ? PeopleArt.CATS : s == PeopleArt.HAMSTER ? PeopleArt.HAMSTERS : s == PeopleArt.SNOW ? PeopleArt.SNOWS : s == PeopleArt.FENNEC ? PeopleArt.FENNECS : count("Coat", PeopleArt.FUR[s].length);
        pick("Coat", coats, k.coat, i -> {
            if (s == PeopleArt.CAT) { PeopleArt.cat(k, i, i == PeopleArt.VAN ? PeopleArt.LONGHAIR : k.style, 0); k.eye = eye; k.eye2 = eye2; }
            else if (s == PeopleArt.FENNEC) { PeopleArt.fennec(k, i, k.style, 0); k.eye = eye; }
            else { k.coat = i; int[] f = PeopleArt.FUR[s][i]; k.skin = k.hair = f[0]; k.belly = f[1]; k.mark = f[2]; }
        });
        if (s == PeopleArt.CAT) {
            if (k.coat == PeopleArt.VAN && !k.oli) action("Another Van pattern", () -> PeopleArt.van(k, random.nextInt()));
            pick("Fur", new String[]{"Short", "Ear tufts", "Long", "Folded ears"}, k.style, i -> k.style = i);
            int is = -1;
            for (int i = 0; i < PeopleArt.CAT_IRIS.length; i++) if (PeopleArt.CAT_IRIS[i] == k.eye) is = i;
            if (k.eye != k.eye2) is = 9;
            pick("Eyes", PeopleArt.CAT_EYES, is, i -> { k.eye = PeopleArt.CAT_IRIS[i == 9 ? 7 : i]; k.eye2 = i == 9 ? PeopleArt.CAT_IRIS[1] : k.eye; });
        }
        if (on(MixArt.HEAD)) switch (s) {
            case PeopleArt.FENNEC -> pick("Style", new String[]{"Sleek", "Fluffy cheeks", "One floppy ear"}, k.style, i -> k.style = i);
            case PeopleArt.SNOW -> flag("Winter ruff", k.style == 1, v -> k.style = v ? 1 : 0);
            case PeopleArt.HAMSTER -> pick("Style", new String[]{"Full cheeks", "Long fur", "Sleek"}, Math.min(2, k.style), i -> k.style = i);
            case PeopleArt.LION -> flag("Mane", k.style < 3, v -> k.style = v ? 0 : 3);
            case PeopleArt.DEER -> flag("Antlers", k.style < 2, v -> k.style = v ? 0 : 2);
            case PeopleArt.RABBIT -> flag("One ear down", k.style == 0, v -> k.style = v ? 0 : 1);
            default -> { }
        }
        if (!on(MixArt.HEAD, MixArt.LEGS, MixArt.NEAR, MixArt.FAR)) { }
        else if (s == PeopleArt.DOG) pick("Marks", new String[]{"Eye patch", "Patch, dark socks", "Light socks", "Plain"}, k.pattern, i -> k.pattern = i);
        else if (s == PeopleArt.WOLF || s == PeopleArt.RABBIT || s == PeopleArt.BEAR || s == PeopleArt.MOUSE || s == PeopleArt.DEER || s == PeopleArt.GOAT || s == PeopleArt.LION)
            pickOf("Socks", new String[]{"", "Dark", "Light", "None"}, new int[]{3, 1, 2}, k.pattern == 0 ? 3 : k.pattern, i -> k.pattern = i);
        tint("Fur color", k.skin, FURRY, v -> k.skin = k.hair = v);
        tint("Pale parts", k.belly, FURRY, v -> k.belly = v);
        tint("Markings", k.mark, FURRY, v -> { k.mark = v; if (s == PeopleArt.CAT && k.coat == PeopleArt.VAN) k.hair = v; });
        tint(s == PeopleArt.CAT ? "Near eye" : "Eyes", k.eye, EYE, v -> { k.eye = v; if (s != PeopleArt.CAT) k.eye2 = v; });
        if (s == PeopleArt.CAT) tint("Far eye", k.eye2, EYE, v -> k.eye2 = v);
    }

    private void insect() {
        boolean fly = k.sub == 1;
        pick("Kind", fly ? PeopleArt.MothArt.FLIES : PeopleArt.MothArt.NAMES, k.alu ? -1 : k.coat, i -> { PeopleArt.seed(random.nextLong()); PeopleArt.MothArt.dress(k, i); });
        if (!k.alu) {
            if (on(MixArt.BACK)) pick("Forewings", count("Shape", 6), k.wing[0], i -> k.wing[0] = i);
            if (on(MixArt.BACK)) pick("Hindwings", count("Shape", 7), k.wing[1], i -> k.wing[1] = i);
            int first = fly ? 20 : 0;
            if (on(MixArt.BACK)) pick("Pattern", count("Pattern", fly ? 14 : 16), k.wing[2] - first, i -> k.wing[2] = first + i);
            if (on(MixArt.HEAD)) pick("Antennae", new String[]{"Feathery", "Small feathers", "Plain", "Knobbed"}, k.wing[3], i -> k.wing[3] = i);
        }
        if (on(MixArt.BACK)) pick("Wings", new String[]{"As they like", "Folded", "Half open", "Open"}, k.spread < 0 ? 0 : 1 + Math.round(k.spread * 2), i -> k.spread = i == 0 ? -1 : (i - 1) / 2f);
        if (!on(MixArt.HEAD)) { }
        else if (fly) pick("Face", new String[]{"Dots", "Stripe", "Plain"}, k.style, i -> k.style = i);
        else pick("Ruff", new String[]{"First", "Second", "Third"}, k.style, i -> k.style = i);
        tint("Fur", k.skin, FURRY, v -> k.skin = k.wing[4] = v);
        tint("Belly", k.belly, FURRY, v -> k.belly = k.wing[5] = v);
        String[] n = {"Wings", "Edges", "Pale marks", "Bright marks", "Dark marks"};
        if (on(MixArt.BACK)) for (int i = 0; i < 5; i++) {
            int at = 6 + i;
            tint(n[i] + (i == 0 ? " color" : ""), k.wing[at], BRIGHT, v -> { k.wing[at] = v; if (at == 9) k.hair = v; if (at == 10) k.mark = v; });
        }
        if (on(MixArt.HEAD)) tint("Eyes", k.eye, EYE, v -> k.eye = v);
    }

    private void bird() {
        int[] w = k.wing;
        pick("Kind", PeopleArt.BirdArt.NAMES[k.sub], k.coat, i -> { PeopleArt.seed(random.nextLong()); PeopleArt.BirdArt.dress(k, i); if (k.wing[PeopleArt.BirdArt.CREST] > 0) k.hat = 0; });
        if (on(MixArt.NEAR, MixArt.FAR)) pick("Wings", new String[]{"At rest", "Half open", "Open"}, k.spread <= 0 ? 0 : Math.round(k.spread * 2), i -> k.spread = i == 0 ? -1 : i / 2f);
        if (k.spread > 0 && k.item != 0 && !k.child) note("The arm that carries something stays down");
        if (on(MixArt.HEAD)) pick("Beak", PeopleArt.BirdArt.BEAKS, w[PeopleArt.BirdArt.BEAK], i -> w[PeopleArt.BirdArt.BEAK] = i);
        if (on(MixArt.HEAD)) pick("Crest", PeopleArt.BirdArt.CRESTS, w[PeopleArt.BirdArt.CREST], i -> { w[PeopleArt.BirdArt.CREST] = i; if (i > 0) k.hat = 0; });
        if (!on(MixArt.HEAD)) { }
        else if (w[PeopleArt.BirdArt.CREST] > 0) pick("Held", new String[]{"High", "Halfway", "Low"}, k.style, i -> k.style = i);
        else if (k.sub == PeopleArt.BirdArt.CORVID) pick("Neck", new String[]{"Sleek", "Shaggy", "Long plumes"}, k.style, i -> k.style = i);
        if (on(MixArt.TAIL)) slide("Tail", w[PeopleArt.BirdArt.TAIL], 40, 120, v -> w[PeopleArt.BirdArt.TAIL] = Math.round(v));
        pick("Markings", PeopleArt.BirdArt.MARKS, w[PeopleArt.BirdArt.MARK], i -> w[PeopleArt.BirdArt.MARK] = i);
        head("Feathers");
        String[] n = {"Head", "Back", "Face", "Throat", "Breast", "Shoulders", "Wings", "Long feathers", "Tail color", "Beak color", "Lower beak", "Feet", "Mark color", "Eyes"};
        for (int i = 0; i < n.length; i++) {
            int at = PeopleArt.BirdArt.CROWN + i;
            tint(n[i], w[at], at == PeopleArt.BirdArt.EYE ? EYE : BRIGHT, v -> { w[at] = v; PeopleArt.BirdArt.settle(k); });
        }
    }

    private void lynx() {
        pick("Fur", PeopleArt.LynxArt.FUR_NAMES, k.coat, i -> { int[] f = PeopleArt.LynxArt.FURS[i]; k.coat = i; k.skin = f[0]; k.belly = f[1]; k.mark = f[2]; });
        pick("Pattern", new String[]{"Plain", "Spots", "Dark points", "Mask and socks", "Stripes"}, k.pattern, i -> k.pattern = i);
        if (on(MixArt.HEAD)) flag("Ear tufts", k.ears == 1, v -> k.ears = v ? 1 : 0);
        if (on(MixArt.HEAD)) flag("Long cheeks", k.beard == 1, v -> k.beard = v ? 1 : 0);
        body("Fur and belly", "Pale parts", "Dark parts");
        if (on(MixArt.TAIL)) {
        head("Tail");
        pick("Shape", PeopleArt.LynxArt.TAILS, k.tail, i -> k.tail = i);
        slide("Thickness", k.tailWide, 0.6f, 1.4f, v -> k.tailWide = v);
        slide("Length", k.tailLong, 0.6f, 1.3f, v -> k.tailLong = v);
        flag("See-through", !k.tailFur, v -> k.tailFur = !v);
        }
        if (!on(MixArt.HEAD)) return;
        head("Visor");
        pick("Visor", new String[]{"None", "Medieval", "Early Modern", "Modern", "Space"}, k.head, i -> k.head = i);
        if (k.head > 0) {
            String[] moods = new String[PeopleArt.LynxArt.MOODS.length + 1];
            moods[0] = "Only in conversation";
            System.arraycopy(PeopleArt.LynxArt.MOODS, 0, moods, 1, moods.length - 1);
            pick("Face", moods, k.face + 1, i -> k.face = i - 1);
            now("Talking", talks, v -> talks = v);
            tint("Face light", k.glow, SHINE, v -> k.glow = v);
        }
        tint("Lights", k.accent, SHINE, v -> k.accent = v);
    }

    private void machine() {
        if (on(MixArt.BODY)) pick("Body", new String[]{"Boxy", "Barrel", "Wide", "Core", "Bare frame", "Ball", "Layers", "Narrow"}, k.body, i -> k.body = i);
        if (on(MixArt.BODY)) pick("Chest", new String[]{"Lamp", "Racing stripes", "Control panel", "Rust", "Hazard stripes", "Vents"}, k.finish, i -> k.finish = i);
        if (on(MixArt.NEAR, MixArt.FAR)) pick(region < 0 ? "Near arm" : "Arm", count("Arm", PeopleArt.R_ARMS), k.armA, i -> k.armA = i);
        if (on(MixArt.NEAR, MixArt.FAR)) pick(region < 0 ? "Near hand" : "Hand", count("Hand", PeopleArt.R_HANDS), k.handA, i -> k.handA = i);
        if (region < 0) pick("Far arm", count("Arm", PeopleArt.R_ARMS), k.armB, i -> k.armB = i);
        if (region < 0) pick("Far hand", count("Hand", PeopleArt.R_HANDS), k.handB, i -> k.handB = i);
        if (on(MixArt.LEGS)) pick("Legs", new String[]{"Pistons", "Heavy boots", "Springy", "One wheel", "Treads", "Hover", "Thin", "Coils"}, k.legKind, i -> k.legKind = i);
        if (on(MixArt.BACK)) pick("Back", new String[]{"Nothing", "Backpack", "Exhausts", "Cape", "Solar panels"}, k.pack, i -> k.pack = i);
    }

    private void clothes() {
        boolean astro = k.kind == PeopleArt.ASTRO;
        pick("Top", astro ? TOPS : java.util.Arrays.copyOf(TOPS, 5), k.bodice, i -> {
            k.bodice = i;
            if (astro && i == PeopleArt.LynxArt.ARMOR) { k.style = PeopleArt.LynxArt.SOLDIER; if (k.metal == 0) k.metal = 0x6A2490; }
            else if (k.kind == PeopleArt.ASTRO && k.style == PeopleArt.LynxArt.SOLDIER) k.style = PeopleArt.LynxArt.RICH;
        });
        if (k.bodice == PeopleArt.LynxArt.ARMOR) tint("Armor", k.metal, new int[]{0x6A2490, 0x2C4C8C, 0x2C6C64, 0x8C2C4C, 0x3A4058, 0xDCE0EC, 0xC08048, 0x8C94A8}, v -> k.metal = v);
        else tint("Top color", k.top, BRIGHT, v -> k.top = v);
        pickOf("Bottom", astro ? new String[]{"Nothing", "Skirt", "", "", "Trousers"} : BOTTOMS, astro ? new int[]{0, 1, 4} : new int[]{0, 1, 2, 3, 4}, k.hem, i -> k.hem = i);
        tint("Bottom color", k.legs, BRIGHT, v -> k.legs = v);
        Look foot = k.of == null ? k : k.of[MixArt.LEGS], top = k.of == null ? k : k.of[MixArt.HEAD];
        if (k.of != null && k.of[MixArt.BODY].kind == PeopleArt.ROBOT) note("A metal body wears no top, but trousers, cloaks and scarves fit");
        if (foot.kind == PeopleArt.HUMAN && foot.people == null) flag("Shoes", k.shoes, v -> k.shoes = v);
        if (top.kind == PeopleArt.HUMAN && top.people == null && !k.child) pick("Hat", k.age > 6 ? new String[]{"None", "Headband", "Cap"} : new String[]{"None", "Headband", "Straw hat", "Hood"}, k.age > 6 ? Math.min(2, k.hat) : k.hat, i -> { k.hat = i; Look on = k.of == null ? k : k.of[MixArt.HEAD]; if (i > 1 && tallHair(on)) on.style = 0; });
        if (top.kind == PeopleArt.ANIMAL || top.kind == PeopleArt.INSECT || top.kind == PeopleArt.AVIAN && top.wing[PeopleArt.BirdArt.CREST] == 0) flag("Headband", k.hat > 0, v -> k.hat = v ? 1 : 0);
        head("Details");
        chips();
        tint("Trim", k.trim, BRIGHT, v -> k.trim = v);
        tint("Leather", k.leather, LEATHER, v -> k.leather = v);
        head("Carries");
        pick("Item", ITEMS, k.item, this::carry);
        if (k.child && k.item != 0) note("Children keep their hands free");
        if (k.item == PeopleArt.ORBS) {
            tint("Wood", k.metal2, LEATHER, v -> k.metal2 = v);
            if (astro) tint("Orbs", k.hair, SHINE, v -> k.hair = v);
        }
    }

    private void scenes() {
        now("Place", PLACES, place, i -> place = i);
        if (place == 0) tint("Color", plain, BRIGHT, v -> plain = v);
        slide("Night", night, 0, 1, v -> night = v);
        now("View", new String[]{"Whole", "Closer", "Face"}, zoom, i -> zoom = i);
        now("Walking", walks, v -> walks = v);
        now("Facing left", left, v -> left = v);
        if (visor()) now("Talking", talks, v -> talks = v);
        head("Picture");
        now("No background", clear, v -> clear = v);
        note("The Picture button saves what you see as a picture, 1500 by 1800 pixels.");
    }

    private void gallery() {
        if (kept.isEmpty()) { note("Nobody here yet. The Keep button adds whoever is on screen."); return; }
        String[] names = new String[kept.size()];
        for (int i = 0; i < names.length; i++) { String s = kept.get(i); names[i] = s.substring(0, s.indexOf('|')); }
        tiles(names, -1, 96, (i, x, t, s) -> bust(shown(i), x, t, s), i -> {
            if (removing) { kept.remove(i); keepAll(); if (kept.isEmpty()) removing = false; }
            else change(() -> become(kept.get(i)));
        });
        button(removing ? "Done removing" : "Remove some", inL, y, inR, y + 40 * u, removing, () -> removing = !removing);
        y += 48 * u;
        if (removing) note("Tap someone to remove them.");
    }

    private final java.util.Map<String, Look> drawn = new java.util.HashMap<>();

    private Look shown(int i) {
        if (drawn.size() > 400) drawn.clear();
        return drawn.computeIfAbsent(kept.get(i), s -> decode(s.substring(s.indexOf('|') + 1)));
    }

    // ---------------------------------------------------------------- the panel's parts

    private static String[] count(String what, int n) {
        String[] s = new String[n];
        for (int i = 0; i < n; i++) s[i] = what + " " + (i + 1);
        return s;
    }

    private boolean seen(float height) { return y + height > inT && y < h; }

    private void head(String s) {
        y += 8 * u;
        if (seen(26 * u)) text(s, inL, y + 17 * u, 14, GLOW, -1, inR - inL);
        y += 26 * u;
    }

    private void note(String s) {
        p.setTextSize(13 * u);
        StringBuilder line = new StringBuilder();
        for (String word : (s + " \n").split(" ")) {
            if (word.equals("\n") || p.measureText(line + word) > inR - inL) { text(line.toString().trim(), inL, y + 16 * u, 13, NOTE, -1, inR - inL); y += 19 * u; line.setLength(0); p.setTextSize(13 * u); }
            line.append(word).append(' ');
        }
        y += 6 * u;
    }

    private float label(String s) {
        float lw = Math.min(118 * u, (inR - inL) * 0.33f);
        text(s, inL, y + 26 * u, 15, NAME, -1, lw - 6 * u);
        return inL + lw;
    }

    private void pick(String label, String[] names, int is, IntConsumer to) { choose(label, names, is, i -> change(() -> to.accept(i))); }
    /** the same for what is not part of the person, and so not undone */
    private void now(String label, String[] names, int is, IntConsumer to) { choose(label, names, is, i -> { to.accept(i); keepAll(); }); }
    private void now(String label, boolean is, Consumer<Boolean> to) { toggle(label, is, () -> { to.accept(!is); keepAll(); }); }
    private void flag(String label, boolean is, Consumer<Boolean> to) { toggle(label, is, () -> change(() -> to.accept(!is))); }

    private void pickOf(String label, String[] names, int[] can, int is, IntConsumer to) {
        String[] n = new String[can.length];
        int at = -1;
        for (int i = 0; i < can.length; i++) { n[i] = names[can[i]]; if (can[i] == is) at = i; }
        pick(label, n, at, i -> to.accept(can[i]));
    }

    private void choose(String label, String[] names, int is, IntConsumer to) {
        if (seen(44 * u)) {
            float x = label(label), t = y + 2 * u, b = y + 38 * u, a = 40 * u;
            int n = names.length, back = is < 0 ? n - 1 : (is + n - 1) % n, on = is < 0 ? 0 : (is + 1) % n;
            round(CARD, 1, x, t, inR, b, 9 * u);
            arrow(x + a / 2, (t + b) / 2, -1);
            arrow(inR - a / 2, (t + b) / 2, 1);
            text(is >= 0 && is < n ? names[is] : "Your own", (x + inR) / 2, y + 25.5f * u, 15, NAME, 0, inR - x - 2 * a);
            zone(x, t, x + a, b, () -> to.accept(back));
            zone(x + a, t, inR, b, () -> to.accept(on));
        }
        y += 44 * u;
    }

    private void toggle(String label, boolean is, Runnable does) {
        if (seen(42 * u)) {
            text(label, inL, y + 26 * u, 15, NAME, -1, inR - inL - 60 * u);
            float l = inR - 48 * u, t = y + 8 * u;
            round(is ? 0x5C7CE0 : CARD, 1, l, t, inR, t + 25 * u, 12.5f * u);
            p.setColor(0xFF000000 | (is ? 0xFFFFFF : NOTE));
            c.drawCircle(is ? inR - 12.5f * u : l + 12.5f * u, t + 12.5f * u, 9 * u, p);
            zone(inL, y, inR, y + 42 * u, does);
        }
        y += 42 * u;
    }

    private void slide(String label, float is, float from, float to, Slide set) {
        if (seen(44 * u)) {
            float x = label(label) + 10 * u, r = inR - 12 * u, m = y + 20 * u, at = x + (r - x) * Math.max(0, Math.min(1, (is - from) / (to - from)));
            round(CARD, 1, x, m - 3 * u, r, m + 3 * u, 3 * u);
            round(0x5C7CE0, 1, x, m - 3 * u, at, m + 3 * u, 3 * u);
            p.setColor(0xFFFFFFFF);
            c.drawCircle(at, m, 10 * u, p);
            Zone z = zone(x - 14 * u, y, inR, y + 42 * u, null);
            z.drag = at2 -> set.set(from + (to - from) * Math.max(0, Math.min(1, (at2 - x) / (r - x))));
        }
        y += 44 * u;
    }

    private void tint(String label, int is, int[] ready, IntConsumer set) {
        IntConsumer to = set;
        if (seen(44 * u)) {
            float x = label(label), t = y + 6 * u, s = 28 * u, g = 5 * u;
            is &= 0xFFFFFF;
            round(is, 1, x, t, x + s * 1.6f, t + s, 7 * u);
            outline(0xFFFFFF, x, t, x + s * 1.6f, t + s, 7 * u);
            int now = is;
            zone(x - 3 * u, y, x + s * 1.6f + 3 * u, y + 42 * u, () -> openPicker(now, ready, to));
            x += s * 1.6f + 9 * u;
            int n = Math.min(ready.length, (int) ((inR - x - s + g) / (s + g)));
            for (int i = 0; i < n; i++) {
                int rgb = ready[i];
                p.setColor(0xFF000000 | rgb);
                c.drawCircle(x + s / 2, t + s / 2, s / 2 - u, p);
                p.setStyle(Paint.Style.STROKE);
                p.setStrokeWidth(u);
                p.setColor(0x40FFFFFF);
                c.drawCircle(x + s / 2, t + s / 2, s / 2 - 1.5f * u, p);
                p.setStyle(Paint.Style.FILL);
                zone(x - g / 2, y, x + s + g / 2, y + 42 * u, () -> change(() -> to.accept(rgb)));
                x += s + g;
            }
            int[] more = {0xE86058, 0xF0C24C, 0x5CC07C, 0x5C8CE8}; // any color
            for (int i = 0; i < 4; i++) { p.setColor(0xFF000000 | more[i]); rect.set(x + u, t + u, x + s - u, t + s - u); c.drawArc(rect, 90 * i, 90, true, p); }
            zone(x - g / 2, y, inR, y + 42 * u, () -> openPicker(now, ready, to));
        }
        y += 44 * u;
    }

    private void action(String label, Runnable does) {
        if (seen(44 * u)) button(label, inL, y + 2 * u, inR, y + 38 * u, false, () -> change(does));
        y += 44 * u;
    }

    private void chips() {
        float x = inL, hh = 34 * u;
        for (int i = 0; i < EXTRAS.length; i++) {
            int bit = 1 << i;
            if ((extras(k.kind) & bit) == 0) continue;
            float cw = width(EXTRAS[i], 14) + 24 * u;
            if (x + cw > inR) { x = inL; y += hh + 6 * u; }
            boolean on = (k.extra & bit) != 0;
            if (seen(hh)) {
                round(on ? CARD_ON : CARD, 1, x, y, x + cw, y + hh, hh / 2);
                text(EXTRAS[i], x + cw / 2, y + 22 * u, 14, on ? 0xFFFFFF : NOTE, 0, cw);
                zone(x, y, x + cw, y + hh, () -> change(() -> k.extra ^= bit));
            }
            x += cw + 6 * u;
        }
        y += hh + 8 * u;
    }

    private void tiles(String[] names, int is, float least, Tile draw, IntConsumer to) {
        float g = 7 * u;
        int n = Math.max(3, (int) ((inR - inL + g) / (least * u + g)));
        float s = (inR - inL - g * (n - 1)) / n, hh = s + 21 * u;
        for (int i = 0; i < names.length; i++) {
            float x = inL + (s + g) * (i % n);
            int me = i;
            if (seen(hh)) {
                round(i == is ? CARD_ON : CARD, 1, x, y, x + s, y + hh, 10 * u);
                c.save();
                c.clipRect(x, Math.max(y, inT), x + s, y + s);
                draw.draw(i, x, y, s);
                c.restore();
                if (i == is) outline(GLOW, x, y, x + s, y + hh, 10 * u);
                text(names[i].isEmpty() ? "No name" : names[i], x + s / 2, y + s + 14 * u, 12.5f, i == is ? 0xFFFFFF : NOTE, 0, s - 8 * u);
                zone(x, y, x + s, y + hh, () -> to.accept(me));
            }
            if (i % n == n - 1 || i == names.length - 1) y += hh + g;
        }
    }

    /** any color, tried on the person at once: a wheel, red, green and blue, hue, saturation and value, and the base colors */
    void openPicker(int now, int[] ready, IntConsumer to) {
        pickedFrom = now();
        unpicked = now & 0xFFFFFF;
        List<Integer> all = new ArrayList<>();
        for (int[] some : new int[][]{ready, BRIGHT, SHINE}) for (int rgb : some) if (all.size() < 24 && !all.contains(rgb)) all.add(rgb);
        basics = new int[all.size()];
        for (int i = 0; i < basics.length; i++) basics[i] = all.get(i);
        hsv[0] = hsv[1] = 0;
        picked = unpicked;
        toHsv(picked);
        int in = region;
        picking = in < 0 ? to : v -> within(in, () -> to.accept(v));
        fling = 0;
    }

    void donePicking() {
        if (picking == null) return;
        picking = null;
        changed(pickedFrom);
    }

    private void cancelPicking() {
        IntConsumer to = picking;
        picking = null;
        to.accept(unpicked); // what is not part of the person
        become(pickedFrom);
        keepAll();
    }

    private void tryOn(int rgb) { picked = rgb; toHsv(rgb); picking.accept(rgb); }

    private void tryHsv(int part, float to) {
        hsv[part] = to;
        picked = hue(hsv[0], hsv[1], hsv[2]);
        picking.accept(picked);
    }

    /** grays keep the hue, and black the saturation too, that they were mixed from */
    private void toHsv(int rgb) {
        int r = rgb >> 16 & 255, g = rgb >> 8 & 255, b = rgb & 255, max = Math.max(r, Math.max(g, b)), d = max - Math.min(r, Math.min(g, b));
        hsv[2] = max / 255f;
        if (max > 0) hsv[1] = d / (float) max;
        if (d > 0) hsv[0] = 60 * (max == r ? ((g - b) / (float) d + 6) % 6 : max == g ? (b - r) / (float) d + 2 : (r - g) / (float) d + 4);
    }

    private static String hex(int rgb) { return String.format(java.util.Locale.ROOT, "#%06X", rgb & 0xFFFFFF); }

    /** a color code as people write it: #D85450, d85450 or #fff; -1 if it is none */
    static int parseHex(String s) {
        s = s.trim();
        if (s.startsWith("#")) s = s.substring(1);
        if (s.matches("[0-9a-fA-F]{3}")) s = s.replaceAll("(.)", "$1$1");
        return s.matches("[0-9a-fA-F]{6}") ? Integer.parseInt(s, 16) : -1;
    }

    private void ask(String title, String now, Consumer<String> done) {
        prompt = new NamePrompt(title, now, host.ime(), done, () -> prompt = null);
        prompt.show();
    }

    private void askHex() {
        ask("Color code", hex(picked), s -> {
            int rgb = parseHex(s);
            if (rgb < 0) say("A color code looks like #D85450");
            else if (picking != null) { tryOn(rgb); keepAll(); }
        });
    }

    private static final String[] PART = {"Red", "Green", "Blue", "Hue", "Saturation", "Value"};
    private static final int[] MOST = {255, 255, 255, 360, 100, 100};

    float part(int i) { return i < 3 ? picked >> 16 - 8 * i & 255 : i == 3 ? hsv[0] : 100 * hsv[i - 3]; }

    private void setPart(int i, float to) {
        to = Math.max(0, Math.min(MOST[i], to));
        if (i < 3) tryOn(picked & ~(255 << 16 - 8 * i) | Math.round(to) << 16 - 8 * i);
        else tryHsv(i - 3, i == 3 ? to : to / 100);
    }

    private void picker(float l, float t, float r, float b) {
        zones.clear();
        zone(0, 0, w, h, this::donePicking);
        zone(l, t, w, h, () -> { });
        l += 14 * u;
        r -= 14 * u;
        boolean tight = b - t < 350 * u;
        float row = (tight ? 31 : 38) * u, gap = (tight ? 7 : 12) * u, foot = 36 * u, y = t + gap;
        // what it was and what it is, and its code
        float half = Math.min(56 * u, (r - l) * 0.2f), sb = y + 32 * u;
        round(unpicked, 1, l, y, l + half + 10 * u, sb, 8 * u);
        round(picked, 1, l + 2 * half - half, y, l + 2 * half, sb, 8 * u);
        fill(picked, l + half, y, l + half + 9 * u, sb);
        outline(0xFFFFFF, l, y, l + 2 * half, sb, 8 * u);
        zone(l, y, l + half, sb, () -> { tryOn(unpicked); keepAll(); });
        pickHex.set(l + 2 * half + 10 * u, y, r, sb);
        round(CARD, 1, pickHex.left, y, r, sb, 9 * u);
        text(hex(picked), pickHex.centerX(), y + 21.5f * u, 16, NAME, 0, pickHex.width() - 16 * u);
        zone(pickHex.left, y, r, sb, this::askHex);
        y = sb + gap;

        float size = Math.max(60 * u, Math.min(230 * u, Math.min((r - l) * 0.52f, b - y - 3 * row - foot - 3 * gap)));
        wheel.set(l, y, l + size, y + size);
        float cx = wheel.centerX(), cy = wheel.centerY(), rad = size / 2;
        int[] round = new int[7];
        for (int i = 0; i < 7; i++) round[i] = 0xFF000000 | hue(60 * i, 1, 1);
        p.setColor(0xFFFFFFFF);
        p.setShader(new SweepGradient(cx, cy, round, null));
        c.drawCircle(cx, cy, rad, p);
        p.setShader(new RadialGradient(cx, cy, rad, 0xFFFFFFFF, 0x00FFFFFF, Shader.TileMode.CLAMP));
        c.drawCircle(cx, cy, rad, p);
        p.setShader(null);
        p.setColor(alpha(0, Math.min(0.85f, 1 - hsv[2])));
        c.drawCircle(cx, cy, rad, p);
        double turn = Math.toRadians(hsv[0]);
        knob(cx + rad * hsv[1] * (float) Math.cos(turn), cy + rad * hsv[1] * (float) Math.sin(turn), 9 * u);
        zone(l, y, l + size, y + size, null).pad = (px, py) -> {
            float dx = px - cx, dy = py - cy;
            hsv[1] = Math.min(1, (float) Math.hypot(dx, dy) / rad);
            if (hsv[2] < 0.05f) hsv[2] = 1; // from black, nothing would show
            tryHsv(0, (float) (Math.toDegrees(Math.atan2(dy, dx)) + 360) % 360);
        };

        // the base colors, as large as fit beside it
        float bl = l + size + 14 * u, cell = 0;
        int cols = 1;
        for (int n = 2; n <= 12; n++) {
            float is = Math.min((r - bl) / n, size / ((basics.length + n - 1) / n));
            if (is > cell) { cell = is; cols = n; }
        }
        cell = Math.min(cell, 44 * u);
        for (int i = 0; i < basics.length; i++) {
            int rgb = basics[i];
            float x = bl + (r - bl - cols * cell) / 2 + cell * (i % cols), top = y + (size - cell * ((basics.length + cols - 1) / cols)) / 2 + cell * (i / cols), q = cell * 0.09f;
            round(rgb, 1, x + q, top + q, x + cell - q, top + cell - q, cell * 0.24f);
            if (rgb == picked) outline(0xFFFFFF, x + q, top + q, x + cell - q, top + cell - q, cell * 0.24f);
            zone(x, top, x + cell, top + cell, () -> { tryOn(rgb); keepAll(); });
        }
        y += size + gap;

        float wide = (r - l - 16 * u) / 2;
        for (int i = 0; i < 6; i++) {
            int me = i;
            float x = l + (i < 3 ? 0 : wide + 16 * u), m = y + row * (i % 3 + 0.5f), from = x + 22 * u, to = x + wide - 40 * u;
            text(PART[i].substring(0, 1), x + 6 * u, m + 5 * u, 15, i < 3 ? new int[]{0xF08078, 0x7CD094, 0x84A8F4}[i] : NOTE, 0, 14 * u);
            int n = i == 3 ? 7 : 2;
            int[] shade = new int[n];
            for (int j = 0; j < n; j++) shade[j] = 0xFF000000 | (i < 3 ? picked & ~(255 << 16 - 8 * i) | 255 * j << 16 - 8 * i : i == 3 ? hue(60 * j, 1, 1) : i == 4 ? hue(hsv[0], j, hsv[2]) : hue(hsv[0], hsv[1], j));
            p.setColor(0xFFFFFFFF);
            p.setShader(new LinearGradient(from, 0, to, 0, shade, null, Shader.TileMode.CLAMP));
            rect.set(from - 5 * u, m - 5 * u, to + 5 * u, m + 5 * u);
            c.drawRoundRect(rect, 5 * u, 5 * u, p);
            p.setShader(null);
            tracks[i].set(from, m - row / 2, to, m + row / 2);
            knob(from + (to - from) * part(i) / MOST[i], m, 8 * u);
            zone(x, m - row / 2, to + 9 * u, m + row / 2, null).pad = (px, py) -> setPart(me, MOST[me] * (px - from) / (to - from));
            String is = String.valueOf(Math.round(part(i)));
            text(is, x + wide - 14 * u, m + 5 * u, 14, NAME, 0, 28 * u);
            zone(to + 9 * u, m - row / 2, x + wide, m + row / 2, () -> ask(PART[me] + ", 0 to " + MOST[me], is, s -> {
                try { if (picking != null) { setPart(me, Integer.parseInt(s.trim())); keepAll(); } }
                catch (NumberFormatException e) { say("Type a number from 0 to " + MOST[me]); }
            }));
        }
        y += 3 * row + gap;
        float mid = (l + r) / 2;
        pickCancel.set(l, y, mid - 5 * u, y + foot);
        pickDone.set(mid + 5 * u, y, r, y + foot);
        button("Cancel", l, y, mid - 5 * u, y + foot, false, this::cancelPicking);
        button("Done", mid + 5 * u, y, r, y + foot, true, this::donePicking);
    }

    /** a handle in the color it stands for */
    private void knob(float x, float y, float size) {
        p.setColor(0xFF0B1020);
        c.drawCircle(x, y, size + u, p);
        p.setColor(0xFFFFFFFF);
        c.drawCircle(x, y, size, p);
        p.setColor(0xFF000000 | picked);
        c.drawCircle(x, y, size - 2.5f * u, p);
    }

    // ---------------------------------------------------------------- drawing

    private static int alpha(int rgb, float a) { return Math.round(255 * Math.max(0, Math.min(1, a))) << 24 | rgb & 0xFFFFFF; }

    private static int mix(int a, int b, float f) {
        int out = 0;
        for (int i = 0; i < 24; i += 8) out |= Math.round((a >> i & 255) + ((b >> i & 255) - (a >> i & 255)) * f) << i;
        return out;
    }

    private static int hue(float hue, float s, float v) {
        int out = 0;
        for (int i = 0; i < 3; i++) {
            float q = (new int[]{5, 3, 1}[i] + hue / 60) % 6;
            out = out << 8 | Math.round(255 * (v - v * s * Math.max(0, Math.min(1, Math.min(q, 4 - q)))));
        }
        return out;
    }

    /** the paint as the art may have left it is of no use to text and panels */
    private void reset() {
        p.setShader(null);
        p.setStyle(Paint.Style.FILL);
        p.setAlpha(255);
    }

    private void fill(int rgb, float l, float t, float r, float b) { p.setColor(0xFF000000 | rgb); c.drawRect(l, t, r, b, p); }
    private void round(int rgb, float a, float l, float t, float r, float b, float q) { p.setColor(alpha(rgb, a)); rect.set(l, t, r, b); c.drawRoundRect(rect, q, q, p); }

    private void outline(int rgb, float l, float t, float r, float b, float q) {
        p.setStyle(Paint.Style.STROKE);
        p.setStrokeWidth(1.6f * u);
        round(rgb, 0.8f, l, t, r, b, q);
        p.setStyle(Paint.Style.FILL);
    }

    private void arrow(float x, float y, int d) {
        p.setColor(0xFF000000 | GLOW);
        path.reset();
        path.moveTo(x + 5 * u * d, y);
        path.lineTo(x - 4 * u * d, y - 7 * u);
        path.lineTo(x - 4 * u * d, y + 7 * u);
        path.close();
        c.drawPath(path, p);
    }

    private float width(String s, float size) { p.setTextSize(size * u); return p.measureText(s); }

    /** the size at which it fits */
    private void fit(String s, float size, float room) {
        float is = width(s, size);
        if (is > room && room > 0) p.setTextSize(Math.max(size * 0.55f, size * room / is * 0.99f) * u);
    }

    private void text(String s, float x, float y, float size, int rgb, int align, float room) {
        fit(s, size, room);
        p.setTextAlign(align < 0 ? Paint.Align.LEFT : Paint.Align.CENTER);
        p.setColor(0xFF000000 | rgb);
        c.drawText(s, x, y, p);
    }

    private void button(String s, float l, float t, float r, float b, boolean strong, Runnable does) {
        round(strong ? 0x4C68D0 : 0x26305A, 0.94f, l, t, r, b, 10 * u);
        text(s, (l + r) / 2, (t + b) / 2 + 5 * u, 14, 0xFFFFFF, 0, r - l - 10 * u);
        zone(l, t, r, b, does);
    }

    // ---------------------------------------------------------------- touch, or a mouse

    private static final class Zone {
        float l, t, r, b;
        Runnable tap;
        Slide drag;
        /** follows the finger both ways, from the first touch */
        Pad pad;
        boolean inside;
        /** which region of a mixed person it changes, or -1 */
        int region = -1;
    }

    private final List<Zone> zones = new ArrayList<>();
    private boolean inside, pressed, moved, sliding, scrolling;
    private Zone held;
    private float downX, downY, lastY;
    private String before;

    private Zone zone(float l, float t, float r, float b, Runnable tap) {
        Zone z = new Zone();
        z.l = l; z.t = t; z.r = r; z.b = b;
        z.tap = tap;
        z.inside = inside;
        z.region = region;
        zones.add(z);
        return z;
    }

    private Zone at(float x, float y) {
        for (int i = zones.size() - 1; i >= 0; i--) {
            Zone z = zones.get(i);
            if (x >= z.l && x < z.r && y >= z.t && y < z.b && (!z.inside || y >= inT)) return z;
        }
        return null;
    }

    private boolean onPanel(float x, float y) { return picking == null && x >= inL - 14 * u && x <= w && y >= inT; }

    /** the name being typed, or null; while it is open it has every touch and key */
    NamePrompt prompt;

    private void askName() {
        ask("What are they called?", name, this::named);
    }

    void down(float x, float y) {
        if (prompt != null) { prompt.down(x, y); return; }
        pressed = true;
        moved = sliding = scrolling = false;
        fling = 0;
        downX = x;
        downY = lastY = y;
        stepAt = time;
        held = at(x, y);
        before = now();
        if (held == ground && held != null && take(x, y)) return;
        if (held != null && held.pad != null) { moved = sliding = true; held.pad.set(x, y); }
    }

    void move(float x, float y) {
        if (prompt != null) { prompt.drag(x); return; }
        if (!pressed) return;
        if (grab > 0) { drop(x, y); return; }
        float dx = x - downX, dy = y - downY;
        if (!moved && Math.max(Math.abs(dx), Math.abs(dy)) > 8 * u) {
            moved = true;
            sliding = held != null && held.drag != null && Math.abs(dx) > Math.abs(dy);
            scrolling = !sliding && onPanel(downX, downY);
            if (!sliding && !scrolling && picking == null && Math.abs(dx) > Math.abs(dy)) left = dx < 0; // turn them round
        }
        if (sliding && held.pad != null) { if (picking != null) held.pad.set(x, y); } else if (sliding) { Zone z = held; within(z.region, () -> z.drag.set(x)); }
        if (scrolling) {
            scrollBy(lastY - y);
            if (time > stepAt) { fling = 0.5f * fling + 0.5f * (lastY - y) / (time - stepAt); stepAt = time; }
        }
        lastY = y;
    }

    void up(float x, float y) {
        if (prompt != null) { prompt.up(x, y); return; }
        if (!pressed) return;
        pressed = false;
        if (grab > 0) { grab = 0; held = null; changed(before); return; }
        Zone z = held;
        held = null;
        if (sliding) { slid(); return; }
        if (moved) { if (time - stepAt > 0.12f) fling = 0; if (!scrolling) keepAll(); return; }
        if (z == null) return;
        if (z.drag != null) { within(z.region, () -> z.drag.set(x)); changed(before); }
        else if (z.tap != null) within(z.region, z.tap);
    }

    /** the picker is one change, however often it is dragged */
    private void slid() { if (picking == null) changed(before); else keepAll(); }

    void cancel() { if (prompt != null) prompt.release(); if (sliding) slid(); if (grab > 0) { grab = 0; changed(before); } sliding = false; pressed = false; held = null; fling = 0; }

    void wheel(float x, float y, float by) { if (prompt == null && onPanel(x, y)) { fling = 0; scrollBy(by * 60 * u); } }

    /** the back button or Escape: true if there was something to close */
    boolean back() {
        if (prompt != null) { prompt.cancel(); return true; }
        if (picking != null) { cancelPicking(); return true; }
        if (removing) { removing = false; return true; }
        if (sel >= 0) { sel = -1; return true; }
        return false;
    }

    void undoKey() { if (prompt == null && picking == null) undo(); }
}
