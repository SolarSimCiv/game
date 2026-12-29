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

    public static void main(String[] a) throws Exception {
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
