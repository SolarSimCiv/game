package net.notaglitch.SolarSim;

import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Paint;

import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.annotation.Config;
import org.robolectric.annotation.GraphicsMode;

import java.io.FileOutputStream;

/**
 * Every kind of star, drawn by the renderer: as the system view shows it zoomed out (9-16dp), and up close (60dp).
 * Each sits in its own cell, clipped, so one star's glow does not spill onto the next.
 */
@RunWith(RobolectricTestRunner.class)
@Config(sdk = 35, manifest = Config.NONE, qualifiers = "w411dp-h891dp-xxhdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
public class StarGalleryTest {
    static final float DP = 3f;
    static final String[] NAMES = {"Brown dwarf", "Red dwarf", "Orange dwarf", "Yellow star", "White star", "Blue giant",
            "White dwarf", "Neutron star", "Magnetar", "Black hole", "Supermassive", "Hybrid"};
    static final double[] MASS = {1100, 2200, 6000, 15000, 30000, 50000, 6000, 8000, 8000, 80000, 500000, 9000};

    static Body star(int k) {
        double m = MASS[k];
        Body s = new Body(NAMES[k], 0, 0, 0, 0, m, Body.starColor(m), true);
        s.seed = 4099L * k + 7;
        if (k == 6) s.stype = 1;
        if (k == 7 || k == 8 || k == 11) s.stype = 2;
        if (k == 8 || k == 11) s.magnetar = true;
        if (k == 11) s.hybrid = true;
        if (k == 9 || k == 10) s.blackHole = true;
        return s;
    }

    /** the size the system view gives a star zoomed out (SimView.screenRadius) */
    static float farR(Body s) {
        float r = s.blackHole && s.m >= 400000 ? 9f : s.stype != 0 || s.blackHole ? 6f : (float) Math.max(9, Math.min(16, 6 + Math.cbrt(s.m) * 0.25));
        return r * DP;
    }

    void sheet(String name, int cols, int cell, boolean near) throws Exception {
        BodyRenderer r = new BodyRenderer(DP);
        int rows = (NAMES.length + cols - 1) / cols;
        Bitmap b = Bitmap.createBitmap(cols * cell, rows * cell, Bitmap.Config.ARGB_8888);
        Canvas c = new Canvas(b);
        c.drawColor(0xFF07080F);
        Paint text = new Paint(Paint.ANTI_ALIAS_FLAG);
        text.setColor(0xCCFFFFFF);
        text.setTextSize(12 * DP);
        for (int k = 0; k < NAMES.length; k++) {
            int x0 = (k % cols) * cell, y0 = (k / cols) * cell;
            Body s = star(k);
            c.save();
            c.clipRect(x0, y0, x0 + cell, y0 + cell);
            r.drawStar(c, s, x0 + cell / 2f, y0 + cell / 2f + 8 * DP, near ? 60 * DP : farR(s), 200);
            c.restore();
            c.drawText(NAMES[k], x0 + 10, y0 + 14 * DP, text);
        }
        new java.io.File("build/test-output/shots").mkdirs();
        try (FileOutputStream f = new FileOutputStream("build/test-output/shots/" + name + ".png")) {
            b.compress(Bitmap.CompressFormat.PNG, 100, f);
        }
    }

    /** a black hole, and a supermassive one, at the sizes the system view gives them, from zoomed out to close in,
     *  each size in its own row */
    @Test
    public void blackHoles() throws Exception {
        holeSheet("blackhole_sizes", 9);
        holeSheet("smbh_sizes", 10);
    }

    void holeSheet(String name, int kind) throws Exception {
        BodyRenderer r = new BodyRenderer(DP);
        float[] sizes = {kind == 10 ? 9 : 6, 10, 18, 32, 44};
        int w = 1320, h = 0;
        for (float s : sizes) h += (int) Math.max(7.5f * s * DP, 170);
        Bitmap b = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888);
        Canvas c = new Canvas(b);
        c.drawColor(0xFF07080F);
        Paint text = new Paint(Paint.ANTI_ALIAS_FLAG);
        text.setColor(0xCCFFFFFF);
        text.setTextSize(12 * DP);
        int y0 = 0;
        for (int i = 0; i < sizes.length; i++) {
            int rowH = (int) Math.max(7.5f * sizes[i] * DP, 170);
            Body s = star(kind);
            c.save();
            c.clipRect(0, y0, w, y0 + rowH);
            r.drawStar(c, s, w / 2f, y0 + rowH / 2f, sizes[i] * DP, 200 + 37 * i);
            c.restore();
            c.drawText((int) sizes[i] + "dp", 10, y0 + 14 * DP, text);
            y0 += rowH;
        }
        new java.io.File("build/test-output/shots").mkdirs();
        try (FileOutputStream f = new FileOutputStream("build/test-output/shots/" + name + ".png")) {
            b.compress(Bitmap.CompressFormat.PNG, 100, f);
        }
    }

    /** a black hole, then a supermassive one, in a real system view: the "Lone Star" sandbox with its star collapsed,
     *  zoomed out and zoomed in */
    @Test
    public void blackHoleInGame() throws Exception {
        inGame("bh_ingame", 80000);
        inGame("smbh_ingame", 500000);
    }

    void inGame(String name, double mass) throws Exception {
        TestDefaults.reset();
        MainActivity a = org.robolectric.Robolectric.buildActivity(MainActivity.class).setup().get();
        SimView v = (SimView) ((android.view.ViewGroup) a.findViewById(android.R.id.content)).getChildAt(0);
        int w = 1080, h = 2340;
        v.measure(android.view.View.MeasureSpec.makeMeasureSpec(w, 1073741824), android.view.View.MeasureSpec.makeMeasureSpec(h, 1073741824));
        v.layout(0, 0, w, h);
        Bitmap b = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888);
        v.screen = 0;
        v.loadPreset(3);
        v.follow = false;
        v.selected = null;
        v.paused = true;
        Body star = null;
        for (Body q : v.bodies) if (q.star) star = q;
        star.m = mass;
        star.updateRadius();
        star.event = null;
        v.camX = star.x;
        v.camY = star.y;
        double z0 = v.zoom;
        for (int zk : new int[]{1, 8}) {
            v.zoom = z0 * zk;
            for (int i = 0; i < 3; i++) v.draw(new Canvas(b));
            v.civView.newsQ.clear();
            v.toastText.clear();
            v.draw(new Canvas(b));
            try (FileOutputStream f = new FileOutputStream("build/test-output/shots/" + name + "_z" + zk + ".png")) {
                b.compress(Bitmap.CompressFormat.PNG, 100, f);
            }
        }
    }

    /** a supernova in the system view, frame by frame: a core-collapse one (a massive star) and a Type Ia one (a white
     *  dwarf), as strips of moments and animated GIFs */
    @Test
    public void supernovae() throws Exception {
        supernovaRun("sn_cc", 30000, 0);
        supernovaRun("sn_ia", 6000, 1);
    }

    void supernovaRun(String name, double mass, int stype) throws Exception {
        TestDefaults.reset();
        MainActivity a = org.robolectric.Robolectric.buildActivity(MainActivity.class).setup().get();
        SimView v = (SimView) ((android.view.ViewGroup) a.findViewById(android.R.id.content)).getChildAt(0);
        int w = 1080, h = 2340;
        v.measure(android.view.View.MeasureSpec.makeMeasureSpec(w, 1073741824), android.view.View.MeasureSpec.makeMeasureSpec(h, 1073741824));
        v.layout(0, 0, w, h);
        Bitmap b = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888);
        v.screen = 0;
        v.loadPreset(3);
        v.follow = false;
        v.selected = null;
        Body star = null;
        for (Body q : v.bodies) if (q.star) star = q;
        star.m = mass;
        star.stype = stype;
        star.updateRadius();
        star.event = null;
        v.camX = star.x;
        v.camY = star.y;
        v.zoom *= 0.55; // pulled back so the whole blast fits
        v.paused = true;
        for (int i = 0; i < 3; i++) v.draw(new Canvas(b));
        v.paused = false;
        v.supernova(star);
        int[] at = {3, 10, 24, 50, 90, 150, 240};
        int cs = 1080, ss = 420; // crop around the star, scaled down
        Bitmap strip = Bitmap.createBitmap(ss * at.length, ss, Bitmap.Config.ARGB_8888);
        Canvas sc = new Canvas(strip);
        Paint text = new Paint(Paint.ANTI_ALIAS_FLAG);
        text.setColor(0xCCFFFFFF);
        text.setTextSize(28);
        java.util.List<Bitmap> frames = new java.util.ArrayList<>();
        int k = 0;
        for (int f = 1; f <= 240; f++) {
            v.toastText.clear();
            v.civView.newsQ.clear();
            v.draw(new Canvas(b));
            float cx = v.wx(star.x), cy = v.wy(star.y);
            android.graphics.Rect src = new android.graphics.Rect((int) cx - cs / 2, (int) cy - cs / 2, (int) cx + cs / 2, (int) cy + cs / 2);
            if (k < at.length && f == at[k]) {
                sc.drawBitmap(b, src, new android.graphics.Rect(k * ss, 0, (k + 1) * ss, ss), null);
                sc.drawText("frame " + f, k * ss + 10, 34, text);
                k++;
            }
            if (f % 4 == 1) {
                Bitmap g = Bitmap.createBitmap(360, 360, Bitmap.Config.ARGB_8888);
                new Canvas(g).drawBitmap(b, src, new android.graphics.Rect(0, 0, 360, 360), null);
                frames.add(g);
            }
        }
        new java.io.File("build/test-output/shots").mkdirs();
        try (FileOutputStream f = new FileOutputStream("build/test-output/shots/" + name + "_strip.png")) {
            strip.compress(Bitmap.CompressFormat.PNG, 100, f);
        }
        writeGif(frames, 6, "build/test-output/shots/" + name + "_anim.gif");
    }

    /** white dwarfs with two ring nebulae and one hourglass, zoomed out (6dp) to close in; and moving, as an animated GIF */
    @Test
    public void whiteDwarfs() throws Exception {
        BodyRenderer r = new BodyRenderer(DP);
        Body[] wd = new Body[3];
        int rings = 0;
        for (long sd = 7; wd[2] == null || rings < 2; sd++) { // the drawing picks the shape from the seed the same way
            java.util.Random q = new java.util.Random(sd ^ 0x5D3A7L);
            q.nextFloat();
            q.nextFloat();
            boolean hg = q.nextInt(3) == 0;
            Body s = star(6);
            s.seed = sd;
            if (hg && wd[2] == null) wd[2] = s;
            else if (!hg && rings < 2) wd[rings++] = s;
        }
        String[] label = {"Ring nebula", "Ring nebula", "Hourglass nebula"};
        float[] sizes = {6, 14, 30};
        int cw = 440, w = cw * 3, h = 0;
        for (float s : sizes) h += (int) Math.max(14f * s * DP, 360);
        Bitmap b = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888);
        Canvas c = new Canvas(b);
        c.drawColor(0xFF07080F);
        Paint text = new Paint(Paint.ANTI_ALIAS_FLAG);
        text.setColor(0xCCFFFFFF);
        text.setTextSize(12 * DP);
        int y0 = 0;
        for (float s : sizes) {
            int rowH = (int) Math.max(14f * s * DP, 360);
            for (int i = 0; i < 3; i++) {
                c.save();
                c.clipRect(i * cw, y0, (i + 1) * cw, y0 + rowH);
                r.drawStar(c, wd[i], i * cw + cw / 2f, y0 + rowH / 2f, s * DP, 200);
                c.restore();
                c.drawText(label[i] + " · " + (int) s + "dp", i * cw + 10, y0 + 14 * DP, text);
            }
            y0 += rowH;
        }
        new java.io.File("build/test-output/shots").mkdirs();
        try (FileOutputStream f = new FileOutputStream("build/test-output/shots/wd_sizes.png")) {
            b.compress(Bitmap.CompressFormat.PNG, 100, f);
        }
        int fw = 300, fh = 420;
        java.util.List<Bitmap> frames = new java.util.ArrayList<>();
        for (int f = 0; f < 60; f++) {
            Bitmap fb = Bitmap.createBitmap(fw * 3, fh, Bitmap.Config.ARGB_8888);
            Canvas fc = new Canvas(fb);
            fc.drawColor(0xFF07080F);
            for (int i = 0; i < 3; i++) {
                fc.save();
                fc.clipRect(i * fw, 0, (i + 1) * fw, fh);
                r.drawStar(fc, wd[i], i * fw + fw / 2f, fh / 2f, 9 * DP, 200 + 3 * f);
                fc.restore();
                fc.drawText(label[i], i * fw + 10, 14 * DP, text);
            }
            frames.add(fb);
        }
        writeGif(frames, 4, "build/test-output/shots/wd_anim.gif");
        Bitmap strip = Bitmap.createBitmap(fw * 3, fh * 2, Bitmap.Config.ARGB_8888);
        Canvas sc = new Canvas(strip);
        for (int i = 0; i < 2; i++) sc.drawBitmap(frames.get(25 * i), 0, fh * i, null);
        try (FileOutputStream f = new FileOutputStream("build/test-output/shots/wd_strip.png")) {
            strip.compress(Bitmap.CompressFormat.PNG, 100, f);
        }
    }

    /** a pulsar, a magnetar and the hybrid side by side, zoomed out (6dp) to close in; and moving, as an animated GIF */
    @Test
    public void neutronStars() throws Exception {
        BodyRenderer r = new BodyRenderer(DP);
        int[] kinds = {7, 8, 11};
        float[] sizes = {6, 14, 30};
        int cw = 440, w = cw * 3, h = 0;
        for (float s : sizes) h += (int) Math.max(14f * s * DP, 360);
        Bitmap b = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888);
        Canvas c = new Canvas(b);
        c.drawColor(0xFF07080F);
        Paint text = new Paint(Paint.ANTI_ALIAS_FLAG);
        text.setColor(0xCCFFFFFF);
        text.setTextSize(12 * DP);
        int y0 = 0;
        for (float s : sizes) {
            int rowH = (int) Math.max(14f * s * DP, 360);
            for (int i = 0; i < 3; i++) {
                c.save();
                c.clipRect(i * cw, y0, (i + 1) * cw, y0 + rowH);
                r.drawStar(c, star(kinds[i]), i * cw + cw / 2f, y0 + rowH / 2f, s * DP, 200);
                c.restore();
                c.drawText(NAMES[kinds[i]] + " · " + (int) s + "dp", i * cw + 10, y0 + 14 * DP, text);
            }
            y0 += rowH;
        }
        new java.io.File("build/test-output/shots").mkdirs();
        try (FileOutputStream f = new FileOutputStream("build/test-output/shots/neutron_sizes.png")) {
            b.compress(Bitmap.CompressFormat.PNG, 100, f);
        }
        int fw = 300, fh = 420;
        java.util.List<Bitmap> frames = new java.util.ArrayList<>();
        for (int f = 0; f < 60; f++) {
            Bitmap fb = Bitmap.createBitmap(fw * 3, fh, Bitmap.Config.ARGB_8888);
            Canvas fc = new Canvas(fb);
            fc.drawColor(0xFF07080F);
            for (int i = 0; i < 3; i++) {
                fc.save();
                fc.clipRect(i * fw, 0, (i + 1) * fw, fh);
                r.drawStar(fc, star(kinds[i]), i * fw + fw / 2f, fh / 2f, 9 * DP, 200 + 2 * f);
                fc.restore();
                fc.drawText(NAMES[kinds[i]], i * fw + 10, 14 * DP, text);
            }
            frames.add(fb);
        }
        writeGif(frames, 3, "build/test-output/shots/neutron_anim.gif");
        Bitmap strip = Bitmap.createBitmap(fw * 3, fh * 4, Bitmap.Config.ARGB_8888);
        Canvas sc = new Canvas(strip);
        for (int i = 0; i < 4; i++) sc.drawBitmap(frames.get(15 * i), 0, fh * i, null);
        try (FileOutputStream f = new FileOutputStream("build/test-output/shots/neutron_strip.png")) {
            strip.compress(Bitmap.CompressFormat.PNG, 100, f);
        }
    }

    /** a supermassive black hole moving, as an animated GIF: 48 frames, 3 game frames apart (about 2.4s at 60 frames a second) */
    @Test
    public void smbhAnimation() throws Exception {
        BodyRenderer r = new BodyRenderer(DP);
        Body s = star(10);
        int w = 480, h = 800;
        java.util.List<Bitmap> frames = new java.util.ArrayList<>();
        for (int f = 0; f < 48; f++) {
            Bitmap b = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888);
            Canvas c = new Canvas(b);
            c.drawColor(0xFF07080F);
            r.drawStar(c, s, w / 2f, h / 2f, 12 * DP, 200 + 3 * f);
            frames.add(b);
        }
        new java.io.File("build/test-output/shots").mkdirs();
        writeGif(frames, 5, "build/test-output/shots/smbh_anim.gif");
        // and every eighth frame side by side, to see the motion in a still
        Bitmap strip = Bitmap.createBitmap(w * 6, h, Bitmap.Config.ARGB_8888);
        Canvas sc = new Canvas(strip);
        for (int i = 0; i < 6; i++) sc.drawBitmap(frames.get(8 * i), w * i, 0, null);
        try (FileOutputStream f = new FileOutputStream("build/test-output/shots/smbh_strip.png")) {
            strip.compress(Bitmap.CompressFormat.PNG, 100, f);
        }
    }

    /** frames to a looping GIF, delayCs hundredths of a second each */
    static void writeGif(java.util.List<Bitmap> frames, int delayCs, String file) throws Exception {
        javax.imageio.ImageWriter w = javax.imageio.ImageIO.getImageWritersBySuffix("gif").next();
        new java.io.File(file).delete();
        try (javax.imageio.stream.ImageOutputStream out = javax.imageio.ImageIO.createImageOutputStream(new java.io.File(file))) {
            w.setOutput(out);
            w.prepareWriteSequence(null);
            for (int i = 0; i < frames.size(); i++) {
                Bitmap b = frames.get(i);
                int bw = b.getWidth(), bh = b.getHeight();
                int[] px = new int[bw * bh];
                b.getPixels(px, 0, bw, 0, 0, bw, bh);
                java.awt.image.BufferedImage img = new java.awt.image.BufferedImage(bw, bh, java.awt.image.BufferedImage.TYPE_INT_RGB);
                img.setRGB(0, 0, bw, bh, px, 0, bw);
                javax.imageio.metadata.IIOMetadata md = w.getDefaultImageMetadata(javax.imageio.ImageTypeSpecifier.createFromRenderedImage(img), null);
                String fmt = md.getNativeMetadataFormatName();
                javax.imageio.metadata.IIOMetadataNode root = (javax.imageio.metadata.IIOMetadataNode) md.getAsTree(fmt);
                javax.imageio.metadata.IIOMetadataNode gce = node(root, "GraphicControlExtension");
                gce.setAttribute("disposalMethod", "none");
                gce.setAttribute("userInputFlag", "FALSE");
                gce.setAttribute("transparentColorFlag", "FALSE");
                gce.setAttribute("delayTime", String.valueOf(delayCs));
                gce.setAttribute("transparentColorIndex", "0");
                if (i == 0) { // loop forever
                    javax.imageio.metadata.IIOMetadataNode ae = new javax.imageio.metadata.IIOMetadataNode("ApplicationExtension");
                    ae.setAttribute("applicationID", "NETSCAPE");
                    ae.setAttribute("authenticationCode", "2.0");
                    ae.setUserObject(new byte[]{1, 0, 0});
                    node(root, "ApplicationExtensions").appendChild(ae);
                }
                md.setFromTree(fmt, root);
                w.writeToSequence(new javax.imageio.IIOImage(img, null, md), null);
            }
            w.endWriteSequence();
        }
    }

    static javax.imageio.metadata.IIOMetadataNode node(javax.imageio.metadata.IIOMetadataNode root, String name) {
        for (int i = 0; i < root.getLength(); i++)
            if (root.item(i).getNodeName().equalsIgnoreCase(name)) return (javax.imageio.metadata.IIOMetadataNode) root.item(i);
        javax.imageio.metadata.IIOMetadataNode n = new javax.imageio.metadata.IIOMetadataNode(name);
        root.appendChild(n);
        return n;
    }

    @Test
    public void gallery() throws Exception {
        sheet("star_gallery_far", 4, 330, false);
        sheet("star_gallery_near", 3, 560, true);
    }
}
