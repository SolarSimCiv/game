package net.notaglitch.SolarSim;

import android.graphics.Bitmap;
import android.graphics.Canvas;
import java.io.File;
import java.util.Random;

/** Draws the creator's screens, then taps, drags and scrolls all over it for a while: CreatorTry <folder> [taps] */
final class CreatorTry {
    static final class Memory implements PeopleCreator.Host {
        String all; int pictures;
        public String savePicture(Bitmap b, String name) { pictures++; return "Saved"; }
        public String load() { return all; }
        public void store(String s) { all = s; }
    }

    static void shot(PeopleCreator m, int w, int h, float u, float time, String f) throws Exception {
        Bitmap b = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888);
        m.draw(new Canvas(b), w, h, u, time);
        b.eraseColor(0);
        m.draw(new Canvas(b), w, h, u, time);
        javax.imageio.ImageIO.write(b.getImage(), "png", new File(f));
    }

    static void drag(PeopleCreator m, float x, float y, float x2, float y2) { m.down(x, y); m.move((x + x2) / 2, (y + y2) / 2); m.move(x2, y2); m.up(x2, y2); }
    static void check(boolean ok, String what) { if (!ok) throw new AssertionError(what); }
    static boolean near(int a, int b, int by) { return Math.abs((a >> 16 & 255) - (b >> 16 & 255)) <= by && Math.abs((a >> 8 & 255) - (b >> 8 & 255)) <= by && Math.abs((a & 255) - (b & 255)) <= by; }

    /** the color picker: the wheel gives the color under the finger, all of its parts agree, Cancel and undo bring the old one back */
    static void colors(String to) throws Exception {
        PeopleCreator m = new PeopleCreator(new Memory(), 5);
        m.k = PeopleArt.look(1, 0, 4, 5, 5);
        m.tab = 1;
        for (int size = 0; size < 6; size++) {
            int w = new int[]{1100, 1080, 640, 330, 891, 1920}[size], h = new int[]{720, 2280, 330, 560, 411, 1080}[size];
            float u = size == 1 ? 2.75f : size == 5 ? 1.4f : 1;
            String was = PeopleCreator.encode(m.k);
            int skin = m.k.skin;
            m.openPicker(skin, new int[]{0xD85450, 0x3C6EB4}, v -> m.k.skin = v);
            Bitmap b = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888);
            m.draw(new Canvas(b), w, h, u, 2);
            check(m.pickDone.bottom <= h && m.pickDone.right <= w, "the picker fits " + w + "x" + h + ": " + m.pickDone.bottom);
            float cx = m.wheel.centerX(), cy = m.wheel.centerY(), rad = m.wheel.width() / 2;
            m.down(m.tracks[5].right, m.tracks[5].centerY()); m.up(m.tracks[5].right, m.tracks[5].centerY()); // brightest
            for (int i = 0; i < 24; i++) {
                float far = rad * (0.35f + 0.1f * (i % 6)), x = Math.round(cx + far * (float) Math.cos(i * 0.7)), y = Math.round(cy + far * (float) Math.sin(i * 0.7));
                drag(m, cx, cy, x, y);
                check(m.k.skin == m.picked, "worn at once");
                drag(m, x, y, x, y);
                int is = m.picked;
                m.down(m.wheel.left + 1, cy); m.up(m.wheel.left + 1, cy); // the handle out of the way
                m.draw(new Canvas(b), w, h, u, 2);
                if (Math.hypot(x - m.wheel.left, y - cy) > 14 * u) check(near(b.getImage().getRGB((int) x, (int) y), is, 9), "wheel at " + i + ": " + Integer.toHexString(b.getImage().getRGB((int) x, (int) y)) + " is not " + Integer.toHexString(is));
            }
            for (int i = 0; i < 3; i++) drag(m, m.tracks[i].left, m.tracks[i].centerY(), i == 1 ? m.tracks[i].left - 5 : m.tracks[i].right + 5, m.tracks[i].centerY());
            check(m.picked == 0xFF00FF, "red and blue up, green down: " + Integer.toHexString(m.picked));
            drag(m, m.tracks[3].left, m.tracks[3].centerY(), m.tracks[3].left + m.tracks[3].width() / 3, m.tracks[3].centerY());
            check(near(m.picked, 0x00FF00, 2), "hue 120 is green: " + Integer.toHexString(m.picked));
            drag(m, m.tracks[4].left, m.tracks[4].centerY(), m.tracks[4].left - 3, m.tracks[4].centerY());
            check(m.picked == 0xFFFFFF, "no saturation is white");
            drag(m, m.tracks[4].left, m.tracks[4].centerY(), m.tracks[4].right, m.tracks[4].centerY());
            check(near(m.picked, 0x00FF00, 2), "and green comes back");
            m.down(m.pickHex.centerX(), m.pickHex.centerY()); m.up(m.pickHex.centerX(), m.pickHex.centerY());
            m.prompt.insert(size % 2 == 0 ? " 8a5cc0" : "#8A5CC0"); m.prompt.ok();
            check(m.picked == 0x8A5CC0 && m.k.skin == 0x8A5CC0, "typed");
            m.draw(new Canvas(b), w, h, u, 2);
            javax.imageio.ImageIO.write(b.getImage(), "png", new File(to + "/colors" + size + ".png"));
            if (size % 2 == 0) { m.down(m.pickCancel.centerX(), m.pickCancel.centerY()); m.up(m.pickCancel.centerX(), m.pickCancel.centerY()); }
            else { m.down(m.pickDone.centerX(), m.pickDone.centerY()); m.up(m.pickDone.centerX(), m.pickDone.centerY()); check(m.k.skin == 0x8A5CC0, "Done keeps it"); m.undoKey(); }
            check(m.picking == null && PeopleCreator.encode(m.k).equals(was), "the old color is back, in one step");
        }
        for (int rgb = 0; rgb < 0x1000000; rgb += 4099) { int v = rgb; m.openPicker(v, new int[0], x -> { }); m.draw(new Canvas(Bitmap.createBitmap(8, 8, Bitmap.Config.ARGB_8888)), 640, 330, 1, 2); m.down(m.tracks[4].left + m.tracks[4].width() * m.part(4) / 100, m.tracks[4].centerY()); check(near(m.picked, v, 2), "to hue and back: " + Integer.toHexString(v) + " " + Integer.toHexString(m.picked)); m.back(); m.cancel(); }
        check(PeopleCreator.parseHex("#fff") == 0xFFFFFF && PeopleCreator.parseHex("12345") < 0 && PeopleCreator.parseHex("#GG0000") < 0, "codes");
        System.out.println("the color picker is fine");
    }

    static void tap(PeopleCreator m, float x, float y) { m.down(x, y); m.up(x, y); }

    /** the Crystalline, and people mixed from anyone: every region from everyone, every part, and dragging parts about */
    static void mixed(String to) throws Exception {
        PeopleCreator m = new PeopleCreator(new Memory(), 11);
        m.place = 5;
        m.k = ModPeople.crystalline(3, 8);
        m.tab = 1;
        shot(m, 1100, 720, 1, 2, to + "/crystal-wide.png");
        shot(m, 1080, 2280, 2.75f, 2, to + "/crystal-tall.png");
        Canvas sheet; Bitmap b;
        b = Bitmap.createBitmap(1760, 900, Bitmap.Config.ARGB_8888); b.eraseColor(0xFF3C4058); sheet = new Canvas(b);
        for (int i = 0; i < 16; i++) { PeopleArt.Look k = ModPeople.crystalline(i, i < 8 ? 8 : 3); ModPeople.crown(k, i % 8); ModPeople.paint(k, ModPeople.PALETTES[(i * 3) % 8]); PeopleArt.person(sheet, new android.graphics.Paint(1), k, 110 + 220 * (i % 8), i < 8 ? 420 : 860, 280, false, 0, 1, 0, 1); }
        javax.imageio.ImageIO.write(b.getImage(), "png", new File(to + "/crystal-sheet.png"));
        // nothing is lost by taking someone apart: a mixed one looks as they did
        for (int page = 0; page < 9; page++) {
            m.k = PeopleCreator.mixed(PeopleArt.look(PeopleArt.ANIMAL, PeopleArt.FOX, 3, 24, 8));
            m.build = page; m.sel = -1;
            if (page == 0) { m.k.stuck = PeopleCreator.with(PeopleCreator.with(null, PeopleArt.MixArt.fresh(29)), PeopleArt.MixArt.fresh(42)); m.sel = 0; }
            m.adjust = page == 2; shot(m, 1100, 720, 1, 2, to + "/build" + page + ".png"); m.adjust = false;
            if (page < 2) shot(m, 1080, 2280, 2.75f, 2, to + "/build-tall" + page + ".png");
        }
        b = Bitmap.createBitmap(1760, 1350, Bitmap.Config.ARGB_8888); b.eraseColor(0xFF3C4058); sheet = new Canvas(b);
        for (int i = 0; i < 24; i++) { PeopleArt.Look k = m.mixture(i % 9); PeopleArt.person(sheet, new android.graphics.Paint(1), k, 110 + 220 * (i % 8), 420 + 450 * (i / 8), 260, false, i / 8 == 2 ? 1 : 0, 1, 0, 1); }
        javax.imageio.ImageIO.write(b.getImage(), "png", new File(to + "/mixtures.png"));
        b = Bitmap.createBitmap(1760, 900, Bitmap.Config.ARGB_8888); b.eraseColor(0xFF3C4058); sheet = new Canvas(b);
        int[][] who = {{0, 0}, {1, 0}, {1, 12}, {2, 0}, {3, 1}, {4, 0}, {5, 0}, {7, 1}};
        for (int i = 0; i < 16; i++) { PeopleArt.Look k = PeopleArt.look(who[i / 2 % 8][0], who[i / 2 % 8][1], 5, 9, 8); if (i % 2 == 1) k = PeopleCreator.mixed(k); PeopleArt.person(sheet, new android.graphics.Paint(1), k, 110 + 220 * (i % 8), i < 8 ? 420 : 860, 280, false, 0, 1, 0, 1); }
        javax.imageio.ImageIO.write(b.getImage(), "png", new File(to + "/apart.png"));
        // all the parts
        int n = PeopleArt.MixArt.NAMES.length;
        b = Bitmap.createBitmap(1700, 1200, Bitmap.Config.ARGB_8888); b.eraseColor(0xFF1E2644); sheet = new Canvas(b);
        android.graphics.Paint p = new android.graphics.Paint(1);
        m.k = PeopleCreator.mixed(PeopleArt.look(PeopleArt.ANIMAL, PeopleArt.FOX, 3, 24, 8));
        for (int i = 0; i < n; i++) {
            float x = 70 + 130 * (i % 13), y = 80 + 190 * (i / 13);
            PeopleArt.MixArt.sample(sheet, p, m.k, i, x, y, 100, PeopleArt.MixArt.tone(m.k, PeopleArt.MixArt.fresh(i)[6]), 1.2f);
            p.setShader(null); p.setColor(0x40FFFFFF); p.setStyle(android.graphics.Paint.Style.STROKE); sheet.drawCircle(x, y, 50, p); p.setStyle(android.graphics.Paint.Style.FILL);
            p.setColor(0xFFFFFFFF); p.setTextSize(13); p.setTextAlign(android.graphics.Paint.Align.CENTER); sheet.drawText(i + " " + PeopleArt.MixArt.NAMES[i], x, y + 72, p);
        }
        javax.imageio.ImageIO.write(b.getImage(), "png", new File(to + "/parts-all.png"));
        // where they land: each on a plain head and body
        b = Bitmap.createBitmap(1950, 1700, Bitmap.Config.ARGB_8888); b.eraseColor(0xFF3C4058); sheet = new Canvas(b);
        for (int i = 0; i < n; i++) { PeopleArt.Look k = m.k.copy(); k.of[0] = new PeopleArt.Look(); k.of[0].kind = PeopleArt.CUSTOM; k.of[0].skin = k.skin; k.of[5] = null; k.bodice = 0; k.extra = 0; k.item = 0; k.stuck = PeopleArt.MixArt.fresh(i); PeopleArt.person(sheet, p, k, 75 + 150 * (i % 13), 250 + 280 * (i / 13), 210, false, 0, 1, 0, 1); }
        javax.imageio.ImageIO.write(b.getImage(), "png", new File(to + "/landed.png"));
        // a part follows the finger, wherever it goes, facing either way and at each distance
        for (int i = 0; i < 400; i++) {
            Random r = new Random(i);
            boolean wide = i % 2 == 0;
            int w = wide ? 1100 : 500, h = wide ? 720 : 1000;
            m.k = m.mixture(i % 9); m.k.stuck = PeopleArt.MixArt.fresh(r.nextInt(n));
            m.tab = 1; m.build = 0; m.sel = -1; m.zoom = i % 3; m.left = i % 5 == 0; m.night = i % 4 / 3f;
            Bitmap view = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888);
            m.draw(new Canvas(view), w, h, 1, 1);
            int place = m.k.stuck[1];
            float[] at = m.seenAt(0, false);
            if (at[0] < 20 || at[1] < 80 || at[0] > (wide ? 560 : 480) || at[1] > (wide ? 600 : 380)) continue;
            float tx = (wide ? 250 : 200) + r.nextInt(100), ty = 200 + r.nextInt(100);
            String was = PeopleCreator.encode(m.k);
            drag(m, at[0], at[1], tx, ty);
            m.draw(new Canvas(view), w, h, 1, 1);
            float[] is = m.seenAt(0, false);
            check(m.sel == 0, "held " + i);
            if ((m.k.stuck[7] & 1) == 0 && Math.abs(m.k.stuck[2]) < 1790 && m.k.stuck[3] > -2590) check(Math.hypot(is[0] - tx, is[1] - ty) < 4, "follows " + i + " " + PeopleArt.MixArt.NAMES[m.k.stuck[0]] + " from place " + place + " to " + m.k.stuck[1] + ": " + is[0] + "," + is[1] + " not " + tx + "," + ty);
            m.undoKey();
            check(was.equals(PeopleCreator.encode(m.k)), "one drag is one step");
        }
        // in words and back, 5000 times
        for (int i = 0; i < 5000; i++) {
            PeopleArt.Look k = m.mixture(i % 9);
            String s = PeopleCreator.encode(k);
            check(s.equals(PeopleCreator.encode(PeopleCreator.decode(s))) && s.matches("[A-Za-z0-9_=.,:;+-]*") && s.length() < 4096, "words " + s.length() + ": " + s);
        }
        for (String bad : new String[]{"kind=8;", "kind=8;of0=kind:0;", "kind=8;of0=kind:0;of1=kind:0;of4=kind:12;", "kind=8;of0=kind:8+sub:9;of1=kind:0;of4=kind:0;", "kind=8;of0=kind:0;of1=kind:0;of4=kind:0;stuck=1,2;", "kind=8;of0=kind:0;of1=kind:0;of4=kind:0;stuck=99,0,0,0,100,0,0,0;", "kind=0;stuck=1;", "kind=8;of0=kind:5;of1=kind:0;of4=kind:0;"}) {
            Memory h = new Memory(); h.all = "Bad|" + bad + "\n0 0 0 0 false false false"; check(!new PeopleCreator(h, 1).name.equals("Bad"), "refused: " + bad);
        }
        System.out.println("the Crystalline and the mixed are fine");
    }

    public static void main(String[] a) throws Exception {
        colors(a[0]);
        mixed(a[0]);
        Memory host = new Memory();
        PeopleCreator m = new PeopleCreator(host, 7);
        Bitmap tiny = Bitmap.createBitmap(1100, 720, Bitmap.Config.ARGB_8888);
        m.draw(new Canvas(tiny), 1100, 720, 1, 1);
        for (String who : new String[]{"Oli", "molly ", "Alu", "Violet"}) { // old friends answer to their names
            m.down(30, 25); m.up(30, 25);
            if (m.prompt == null || !m.prompt.selected().equals(m.name)) throw new AssertionError("the prompt starts with the name, all selected");
            shot(m, 1100, 720, 1, 1, a[0] + "/prompt.png");
            m.prompt.insert(who + "!?");
            m.prompt.backspace(); m.prompt.left(false); m.prompt.deleteForward();
            if (!m.prompt.value().equals(who)) throw new AssertionError("typing: " + m.prompt.value());
            float x = m.prompt.ok.centerX(), y = m.prompt.ok.centerY();
            m.down(x, y); m.up(x, y);
            if (m.prompt != null) throw new AssertionError("OK closes it");
            if (!m.name.equals(who.trim()) || m.k.oli != who.equals("Oli") || m.k.molly != who.equals("molly ") || m.k.alu != who.equals("Alu")) throw new AssertionError("naming " + who);
            shot(m, 1100, 720, 1, 1, a[0] + "/name-" + who.trim() + ".png");
        }
        if (!m.name.equals("Violet") || m.k.kind != PeopleArt.ASTRO) throw new AssertionError("naming");
        for (int t = 0; t < 5; t++) { m.tab = t; shot(m, 1100, 720, 1, 2, a[0] + "/wide" + t + ".png"); shot(m, 1080, 2280, 2.75f, 2, a[0] + "/tall" + t + ".png"); }
        for (int kind = 0; kind < 6; kind++) { m.k = PeopleArt.look(kind, kind == 1 ? 0 : -1, 40 + kind, 9 + kind, 5); m.name = ""; m.place = 1 + kind % 5; m.night = kind == 4 ? 1 : 0; m.tab = 1; shot(m, 1100, 720, 1, 3, a[0] + "/kind" + kind + ".png"); }
        m.tab = 2; m.k = PeopleArt.look(4, 0, 4, 5, 8); shot(m, 1100, 720, 1, 3, a[0] + "/parts.png");
        // every look comes back from its words unchanged
        for (int i = 0; i < 20000; i++) { PeopleArt.Look k = i % 9 == 8 ? ModPeople.crystalline(i, i % 9) : PeopleArt.look(i % 9, -1, i, i * 31L, i % 9); String s = PeopleCreator.encode(k); if (!s.equals(PeopleCreator.encode(PeopleCreator.decode(s)))) throw new AssertionError(s); }
        // a restless finger
        int taps = a.length > 1 ? Integer.parseInt(a[1]) : 20000;
        Random r = new Random(3);
        Canvas c = new Canvas(Bitmap.createBitmap(420, 700, Bitmap.Config.ARGB_8888));
        float time = 4;
        int[] seen = new int[9];
        for (int i = 0; i < taps; i++) {
            boolean wide = i / 500 % 2 == 0;
            int w = wide ? 700 : 400, h = wide ? 420 : 700;
            m.draw(c, w, h, 1, time += 0.03f);
            seen[m.k.kind]++;
            if (i % 700 == 0) { m.k = m.mixture(i % 9); m.sel = -1; }
            if (i % 40 == 0) { m.build = r.nextInt(9); m.adjust = r.nextBoolean(); m.group = r.nextInt(10); m.tab = r.nextInt(5); if (m.prompt != null) m.prompt.insert(new String[]{"Oli", "Molly", "Alu", "Violet", "a|b\nc", ""}[r.nextInt(6)]); }
            if (i % 90 == 0 && m.prompt == null && m.picking == null) { PeopleCreator on = m; m.openPicker(m.k.skin, new int[]{0xD85450}, v -> on.k.skin = v); }
            float x = r.nextInt(w), y = r.nextInt(h);
            switch (r.nextInt(12)) {
                case 0 -> m.wheel(x, y, r.nextInt(9) - 4);
                case 1, 2 -> { m.down(x, y); m.move(x + r.nextInt(200) - 100, y + r.nextInt(60) - 30); m.draw(c, w, h, 1, time += 0.03f); m.move(x + 50, y + 5); m.up(x + 50, y + 5); }
                case 3 -> { m.back(); if (r.nextInt(4) == 0) m.cancel(); }
                default -> { m.down(x, y); m.up(x, y); }
            }
            if (i % 2000 == 1999) { // closed and opened again: the same person
                String was = PeopleCreator.encode(m.k);
                PeopleCreator n = new PeopleCreator(host, i);
                if (!was.equals(PeopleCreator.encode(n.k)) || !n.kept.equals(m.kept)) throw new AssertionError("not saved: " + was + "\n" + PeopleCreator.encode(n.k));
                m = n;
            }
        }
        // a damaged file opens too
        for (String bad : new String[]{"", "x", "|kind=1;sub=99;", "a|kind=5;coat=3;\nq\n|wing=1;kind=5;", "\n\n\n", "n|kind=boo;"}) { host.all = bad; new PeopleCreator(host, 1).draw(c, 400, 700, 1, 1); }
        System.out.println(taps + " taps, kinds seen " + java.util.Arrays.toString(seen) + ", pictures " + host.pictures);
    }
}
