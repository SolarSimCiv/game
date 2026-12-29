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

    /** every part of a look that is not at its default, as name=value */
    static String encode(Look k) {
        StringBuilder b = new StringBuilder();
        try {
            for (Field f : FIELDS) {
                if (f.isSynthetic() || java.lang.reflect.Modifier.isStatic(f.getModifiers())) continue;
                f.setAccessible(true);
                Object v = f.get(k);
                if (v == null) continue;
                b.append(f.getName()).append('=');
                if (v instanceof int[]) { int[] a = (int[]) v; for (int i = 0; i < a.length; i++) b.append(i > 0 ? "," : "").append(a[i]); }
                else b.append(v);
                b.append(';');
            }
        } catch (IllegalAccessException e) { throw new IllegalStateException(e); }
        return b.toString();
    }

    static Look decode(String s) {
        Look k = new Look();
        try {
            for (String part : s.split(";")) {
                int at = part.indexOf('=');
                if (at < 0) continue;
                String v = part.substring(at + 1);
                for (Field f : FIELDS) if (f.getName().equals(part.substring(0, at))) {
                    f.setAccessible(true);
                    Class<?> t = f.getType();
                    if (t == int.class) f.setInt(k, Integer.parseInt(v));
                    else if (t == float.class) f.setFloat(k, Float.parseFloat(v));
                    else if (t == boolean.class) f.setBoolean(k, Boolean.parseBoolean(v));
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

    private String now() { return name.replace('\n', ' ').replace('|', ' ') + "|" + encode(k); }

    private void become(String s) {
        int at = s.indexOf('|');
        Look to = decode(s.substring(at + 1));
        if (to.kind == PeopleArt.ASTRO && to.tail < 0) { // kept before tails could be chosen
            PeopleArt.LynxArt.born(to);
            if (s.substring(0, at).trim().equalsIgnoreCase("violet")) { to.tail = PeopleArt.LynxArt.THICK; to.tailWide = to.tailLong = 1; to.tailFur = false; }
        }
        if (to.kind < 0 || to.kind >= PeopleArt.SUBS.length || to.sub < 0 || to.sub >= PeopleArt.SUBS[to.kind].length || to.age < 0 || to.age > 8) throw new IllegalArgumentException("no such person");
        // a damaged file must not be able to stop the app: draw it once out of sight first
        PeopleArt.person(new Canvas(Bitmap.createBitmap(8, 8, Bitmap.Config.ARGB_8888)), new Paint(), copy(to), 4, 8, 60, false, 0, 0, 0, 1);
        name = s.substring(0, at);
        k = to;
    }

    private static Look copy(Look k) { return decode(encode(k)); }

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
        keepAll();
    }

    private void say(String s) { said = s; saidAt = time; }

    // ---------------------------------------------------------------- who

    private void anyone() {
        int kind = random.nextInt(PeopleArt.KINDS.length);
        make(kind, -1, random.nextInt(9));
        name = "";
    }

    private void make(int kind, int sub, int age) {
        k = PeopleArt.look(kind, sub, random.nextLong(), random.nextLong(), age);
        if (kind == PeopleArt.ASTRO && random.nextBoolean()) k.face = -1;
    }

    /** another species in the same clothes */
    private void species(int kind, int sub) {
        if (k.kind == kind && k.sub == sub) return;
        Look was = k;
        make(kind, sub, was.age);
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
        String what = PeopleArt.SUBS[k.kind].length > 1 ? PeopleArt.SUBS[k.kind][k.sub] : PeopleArt.KINDS[k.kind];
        what = k.alu ? "Voidmoth" : what;
        round(0x0B1020, 0.45f, x, top + 38 * u, x + width(what, 13) + 24 * u, top + 60 * u, 11 * u);
        text(what, x + 12 * u, top + 53.5f * u, 13, NAME, -1, r - x);
        String[] label = {"Anyone", "Restyle", "Undo", "Keep", "Picture"};
        Runnable[] does = {() -> change(this::anyone), () -> change(() -> { String was = name; int f = k.sub; make(k.kind, f, k.age); name = was; }), this::undo, this::keep, this::picture};
        float gap = 6 * u, bl = l + (wide ? padL : padL) + 10 * u, br = r - (wide ? 0 : padR) - 10 * u, bw = Math.min(110 * u, (br - bl - 4 * gap) / 5), by = foot + 4 * u;
        bl = (bl + br - 5 * bw - 4 * gap) / 2;
        for (int i = 0; i < 5; i++) button(label[i], bl + i * (bw + gap), by, bl + i * (bw + gap) + bw, by + bar - 4 * u, i == 0, does[i]);
        zone(l, top + 62 * u, r, foot, () -> { hopAt = time; if (k.kind == PeopleArt.ASTRO) talks = !talks; });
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
        k.talks = talks && k.kind == PeopleArt.ASTRO;
        PeopleArt.person(c, p, k.child ? copy(k) : k, l + sw / 2, feet - up, size, left, walks ? 1 : 0, time, d, 1);
        k.talks = false;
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
        String n = name.isEmpty() ? PeopleArt.SUBS[k.kind][k.sub] : name;
        n = n.replaceAll("[^\\p{L}\\p{N} _-]", "").trim();
        say(host.savePicture(portrait(1500, 1800), n.isEmpty() ? "Someone" : n));
    }

    // ---------------------------------------------------------------- the panel

    private void panel(float l, float t, float r, float b) {
        String[] tabs = {"Who", "Looks", k.kind == PeopleArt.ROBOT ? "Parts" : "Clothes", "Scene", "Kept"};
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
            case 1 -> looks();
            case 2 -> { if (k.kind == PeopleArt.ROBOT) parts(); else clothes(); }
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

    private void bust(Look of, float x, float y, float size) {
        float px = size * 1.9f, tall = px * of.tall * (of.child ? 0.58f : 1);
        PeopleArt.person(c, p, of.child ? copy(of) : of, x + size * 0.48f, y + size * 0.56f + tall * 0.85f, px, false, 0, 0.5f, 0, 1);
        reset();
    }

    private void who() {
        tiles(PeopleArt.KINDS, k.kind, 84, (i, x, t, s) -> bust(example(i, 0), x, t, s), i -> change(() -> species(i, i == PeopleArt.ANIMAL || PeopleArt.SUBS[i].length > 1 ? random.nextInt(PeopleArt.SUBS[i].length) : 0)));
        if (PeopleArt.SUBS[k.kind].length > 1) {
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
            case PeopleArt.HUMAN -> human();
            case PeopleArt.ANIMAL -> animal();
            case PeopleArt.REPTILE -> {
                sets("Ready set", new String[]{"Green", "Teal", "Olive", "Rust", "Blue", "Stone", "Violet", "Gold", "Forest"}, PeopleArt.SCALE);
                if (k.sub == PeopleArt.SNAKE) flag("Hood", k.style < 2, v -> k.style = v ? 0 : 2);
                if (k.sub == PeopleArt.GECKO) flag("Eye stripe", k.pattern > 1, v -> k.pattern = v ? 2 : 0);
                body("Scales", "Belly", "Markings");
                if (k.sub != PeopleArt.FROG && k.sub != PeopleArt.TURTLE && k.sub != PeopleArt.CROC) {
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
                pick("Head", count("Head", PeopleArt.R_HEADS), k.head, i -> k.head = i);
                pick("Eyes", new String[]{"Visor", "One lens", "Two lenses", "Three lenses", "Square", "Rings", "Scanner", "Mismatched"}, k.eyes, i -> k.eyes = i);
                pick("On top", new String[]{"Nothing", "Antenna", "Two antennae", "Dish", "Crest", "Ear caps", "Beacon", "Horns"}, k.crown, i -> k.crown = i);
                slide("Head size", k.skull, 0.7f, 1.5f, v -> k.skull = v);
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

    private void body(String skin, String belly, String mark) {
        tint(skin, k.skin, FURRY, v -> k.skin = v);
        tint(belly, k.belly, FURRY, v -> k.belly = v);
        tint(mark, k.mark, FURRY, v -> k.mark = v);
        tint("Eyes", k.eye, EYE, v -> k.eye = k.eye2 = v);
    }

    /** ready sets of skin, belly and markings */
    private void sets(String label, String[] names, int[][] sets) {
        int is = -1;
        for (int i = 0; i < sets.length; i++) if (sets[i][0] == k.skin && sets[i][1] == k.belly) is = i;
        pick(label, names, is, i -> { k.skin = sets[i][0]; k.belly = sets[i][1]; k.mark = sets[i][2]; });
    }

    private void human() {
        int[] skins = new int[20];
        for (int i = 0; i < 20; i++) skins[i] = PeopleArt.SKIN[i < 8 ? i / 4 : 2 + (i - 8) % 7][i < 8 ? i % 4 : 1 + (i - 8) / 7];
        tint("Skin", k.skin, skins, v -> { k.skin = v; k.belly = mix(v, 0xD0605C, 0.35f); });
        pick("Hair", new String[]{"Short", "Long", "Top knot", "Ponytail", "Curly", "Mohawk", "Bald", "Braid", "Bob", "Spiky", "High ponytail", "Wavy"}, k.style, i -> { k.style = i; if (k.hat > 1 && tallHair()) k.hat = 0; });
        int[] hair = new int[PeopleArt.HAIR.length + PeopleArt.ODD_HAIR.length];
        System.arraycopy(PeopleArt.HAIR, 0, hair, 0, PeopleArt.HAIR.length);
        System.arraycopy(PeopleArt.ODD_HAIR, 0, hair, PeopleArt.HAIR.length, PeopleArt.ODD_HAIR.length);
        tint("Hair color", k.hair, hair, v -> k.hair = v);
        pick("Beard", new String[]{"None", "Full", "Goatee", "Mustache"}, k.beard, i -> k.beard = i);
        pick("Ears", new String[]{"Round", "Long", "Pointed"}, k.ears % 3, i -> k.ears = i);
        pick("Marks", new String[]{"None", "Brow dots", "Cheek stripes", "Freckles", "Brow mark"}, k.pattern, i -> k.pattern = i);
        tint("Mark color", k.mark, BRIGHT, v -> k.mark = v);
        tint("Lips", k.belly, new int[]{0xE8A498, 0xC87068, 0x9A4844, 0x6E3436, 0xD85470, 0x7E54B8}, v -> k.belly = v);
        tint("Eyes", k.eye, EYE, v -> k.eye = v);
    }

    private boolean tallHair() { return k.style == 2 || k.style == 4 || k.style == 5 || k.style == 9 || k.style == 10; }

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
        switch (s) {
            case PeopleArt.FENNEC -> pick("Style", new String[]{"Sleek", "Fluffy cheeks", "One floppy ear"}, k.style, i -> k.style = i);
            case PeopleArt.SNOW -> flag("Winter ruff", k.style == 1, v -> k.style = v ? 1 : 0);
            case PeopleArt.HAMSTER -> pick("Style", new String[]{"Full cheeks", "Long fur", "Sleek"}, Math.min(2, k.style), i -> k.style = i);
            case PeopleArt.LION -> flag("Mane", k.style < 3, v -> k.style = v ? 0 : 3);
            case PeopleArt.DEER -> flag("Antlers", k.style < 2, v -> k.style = v ? 0 : 2);
            case PeopleArt.RABBIT -> flag("One ear down", k.style == 0, v -> k.style = v ? 0 : 1);
            default -> { }
        }
        if (s == PeopleArt.DOG) pick("Marks", new String[]{"Eye patch", "Patch, dark socks", "Light socks", "Plain"}, k.pattern, i -> k.pattern = i);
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
            pick("Forewings", count("Shape", 6), k.wing[0], i -> k.wing[0] = i);
            pick("Hindwings", count("Shape", 7), k.wing[1], i -> k.wing[1] = i);
            int first = fly ? 20 : 0;
            pick("Pattern", count("Pattern", fly ? 14 : 16), k.wing[2] - first, i -> k.wing[2] = first + i);
            pick("Antennae", new String[]{"Feathery", "Small feathers", "Plain", "Knobbed"}, k.wing[3], i -> k.wing[3] = i);
        }
        pick("Wings", new String[]{"As they like", "Folded", "Half open", "Open"}, k.spread < 0 ? 0 : 1 + Math.round(k.spread * 2), i -> k.spread = i == 0 ? -1 : (i - 1) / 2f);
        if (fly) pick("Face", new String[]{"Dots", "Stripe", "Plain"}, k.style, i -> k.style = i);
        else pick("Ruff", new String[]{"First", "Second", "Third"}, k.style, i -> k.style = i);
        tint("Fur", k.skin, FURRY, v -> k.skin = k.wing[4] = v);
        tint("Belly", k.belly, FURRY, v -> k.belly = k.wing[5] = v);
        String[] n = {"Wings", "Edges", "Pale marks", "Bright marks", "Dark marks"};
        for (int i = 0; i < 5; i++) {
            int at = 6 + i;
            tint(n[i] + (i == 0 ? " color" : ""), k.wing[at], BRIGHT, v -> { k.wing[at] = v; if (at == 9) k.hair = v; if (at == 10) k.mark = v; });
        }
        tint("Eyes", k.eye, EYE, v -> k.eye = v);
    }

    private void bird() {
        int[] w = k.wing;
        pick("Kind", PeopleArt.BirdArt.NAMES[k.sub], k.coat, i -> { PeopleArt.seed(random.nextLong()); PeopleArt.BirdArt.dress(k, i); if (k.wing[PeopleArt.BirdArt.CREST] > 0) k.hat = 0; });
        pick("Wings", new String[]{"At rest", "Half open", "Open"}, k.spread <= 0 ? 0 : Math.round(k.spread * 2), i -> k.spread = i == 0 ? -1 : i / 2f);
        if (k.spread > 0 && k.item != 0 && !k.child) note("The arm that carries something stays down");
        pick("Beak", PeopleArt.BirdArt.BEAKS, w[PeopleArt.BirdArt.BEAK], i -> w[PeopleArt.BirdArt.BEAK] = i);
        pick("Crest", PeopleArt.BirdArt.CRESTS, w[PeopleArt.BirdArt.CREST], i -> { w[PeopleArt.BirdArt.CREST] = i; if (i > 0) k.hat = 0; });
        if (w[PeopleArt.BirdArt.CREST] > 0) pick("Held", new String[]{"High", "Halfway", "Low"}, k.style, i -> k.style = i);
        else if (k.sub == PeopleArt.BirdArt.CORVID) pick("Neck", new String[]{"Sleek", "Shaggy", "Long plumes"}, k.style, i -> k.style = i);
        slide("Tail", w[PeopleArt.BirdArt.TAIL], 40, 120, v -> w[PeopleArt.BirdArt.TAIL] = Math.round(v));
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
        flag("Ear tufts", k.ears == 1, v -> k.ears = v ? 1 : 0);
        flag("Long cheeks", k.beard == 1, v -> k.beard = v ? 1 : 0);
        body("Fur and belly", "Pale parts", "Dark parts");
        head("Tail");
        pick("Shape", PeopleArt.LynxArt.TAILS, k.tail, i -> k.tail = i);
        slide("Thickness", k.tailWide, 0.6f, 1.4f, v -> k.tailWide = v);
        slide("Length", k.tailLong, 0.6f, 1.3f, v -> k.tailLong = v);
        flag("See-through", !k.tailFur, v -> k.tailFur = !v);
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

    private void parts() {
        pick("Body", new String[]{"Boxy", "Barrel", "Wide", "Core", "Bare frame", "Ball", "Layers", "Narrow"}, k.body, i -> k.body = i);
        pick("Chest", new String[]{"Lamp", "Racing stripes", "Control panel", "Rust", "Hazard stripes", "Vents"}, k.finish, i -> k.finish = i);
        pick("Near arm", count("Arm", PeopleArt.R_ARMS), k.armA, i -> k.armA = i);
        pick("Near hand", count("Hand", PeopleArt.R_HANDS), k.handA, i -> k.handA = i);
        pick("Far arm", count("Arm", PeopleArt.R_ARMS), k.armB, i -> k.armB = i);
        pick("Far hand", count("Hand", PeopleArt.R_HANDS), k.handB, i -> k.handB = i);
        pick("Legs", new String[]{"Pistons", "Heavy boots", "Springy", "One wheel", "Treads", "Hover", "Thin", "Coils"}, k.legKind, i -> k.legKind = i);
        pick("Back", new String[]{"Nothing", "Backpack", "Exhausts", "Cape", "Solar panels"}, k.pack, i -> k.pack = i);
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
        if (k.kind == PeopleArt.HUMAN) flag("Shoes", k.shoes, v -> k.shoes = v);
        if (k.kind == PeopleArt.HUMAN && !k.child) pick("Hat", k.age > 6 ? new String[]{"None", "Headband", "Cap"} : new String[]{"None", "Headband", "Straw hat", "Hood"}, k.age > 6 ? Math.min(2, k.hat) : k.hat, i -> { k.hat = i; if (i > 1 && tallHair()) k.style = 0; });
        if (k.kind == PeopleArt.ANIMAL || k.kind == PeopleArt.INSECT || k.kind == PeopleArt.AVIAN && k.wing[PeopleArt.BirdArt.CREST] == 0) flag("Headband", k.hat > 0, v -> k.hat = v ? 1 : 0);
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
        if (k.kind == PeopleArt.ASTRO) now("Talking", talks, v -> talks = v);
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

    private void tint(String label, int is, int[] ready, IntConsumer to) {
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
        picking = to;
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
        if (held != null && held.pad != null) { moved = sliding = true; held.pad.set(x, y); }
    }

    void move(float x, float y) {
        if (prompt != null) { prompt.drag(x); return; }
        if (!pressed) return;
        float dx = x - downX, dy = y - downY;
        if (!moved && Math.max(Math.abs(dx), Math.abs(dy)) > 8 * u) {
            moved = true;
            sliding = held != null && held.drag != null && Math.abs(dx) > Math.abs(dy);
            scrolling = !sliding && onPanel(downX, downY);
            if (!sliding && !scrolling && picking == null && Math.abs(dx) > Math.abs(dy)) left = dx < 0; // turn them round
        }
        if (sliding && held.pad != null) { if (picking != null) held.pad.set(x, y); } else if (sliding) held.drag.set(x);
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
        Zone z = held;
        held = null;
        if (sliding) { slid(); return; }
        if (moved) { if (time - stepAt > 0.12f) fling = 0; if (!scrolling) keepAll(); return; }
        if (z == null) return;
        if (z.drag != null) { z.drag.set(x); changed(before); }
        else if (z.tap != null) z.tap.run();
    }

    /** the picker is one change, however often it is dragged */
    private void slid() { if (picking == null) changed(before); else keepAll(); }

    void cancel() { if (prompt != null) prompt.release(); if (sliding) slid(); sliding = false; pressed = false; held = null; fling = 0; }

    void wheel(float x, float y, float by) { if (prompt == null && onPanel(x, y)) { fling = 0; scrollBy(by * 60 * u); } }

    /** the back button or Escape: true if there was something to close */
    boolean back() {
        if (prompt != null) { prompt.cancel(); return true; }
        if (picking != null) { cancelPicking(); return true; }
        if (removing) { removing = false; return true; }
        return false;
    }

    void undoKey() { if (prompt == null && picking == null) undo(); }
}
