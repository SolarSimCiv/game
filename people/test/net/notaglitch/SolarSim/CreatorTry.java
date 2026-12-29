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

    public static void main(String[] a) throws Exception {
        colors(a[0]);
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
        for (int i = 0; i < 20000; i++) { PeopleArt.Look k = PeopleArt.look(i % 8, -1, i, i * 31L, i % 9); String s = PeopleCreator.encode(k); if (!s.equals(PeopleCreator.encode(PeopleCreator.decode(s)))) throw new AssertionError(s); }
        // a restless finger
        int taps = a.length > 1 ? Integer.parseInt(a[1]) : 20000;
        Random r = new Random(3);
        Canvas c = new Canvas(Bitmap.createBitmap(420, 700, Bitmap.Config.ARGB_8888));
        float time = 4;
        int[] seen = new int[8];
        for (int i = 0; i < taps; i++) {
            boolean wide = i / 500 % 2 == 0;
            int w = wide ? 700 : 400, h = wide ? 420 : 700;
            m.draw(c, w, h, 1, time += 0.03f);
            seen[m.k.kind]++;
            if (i % 40 == 0) { m.tab = r.nextInt(5); if (m.prompt != null) m.prompt.insert(new String[]{"Oli", "Molly", "Alu", "Violet", "a|b\nc", ""}[r.nextInt(6)]); }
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
