package net.notaglitch.SolarSim;

import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.RectF;

import java.io.InputStream;
import java.util.HashMap;

/** Key and controller button symbols from assets/prompts, loaded when first drawn and kept near the size they are drawn. */
final class Glyphs {
    private final SimView v;
    private final HashMap<String, Bitmap> cache = new HashMap<>(); // null: there is no such symbol
    private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG | Paint.FILTER_BITMAP_FLAG);
    private final RectF to = new RectF();

    Glyphs(SimView v) {
        this.v = v;
    }

    boolean has(String name) {
        return original(name) != null;
    }

    private Bitmap original(String name) {
        if (cache.containsKey(name)) return cache.get(name);
        Bitmap b = null;
        try (InputStream in = v.getContext().getAssets().open("prompts/" + name + ".png")) {
            b = BitmapFactory.decodeStream(in);
        } catch (java.io.IOException | RuntimeException ignored) { // not every controller has every button
        }
        if (b == null && name.startsWith("wii/")) {
            try (InputStream in = v.getContext().getAssets().open("prompts/wiiu/" + name.substring(4) + ".png")) {
                b = BitmapFactory.decodeStream(in);
            } catch (java.io.IOException | RuntimeException ignored) {
            }
        }
        cache.put(name, b);
        return b;
    }

    /** halved until it is less than twice the size it is drawn, or thin lines break up */
    private Bitmap sized(String name, int px) {
        Bitmap b = original(name);
        if (b == null || px < 4) return b;
        for (int half = 2; Math.max(b.getWidth(), b.getHeight()) >= 2 * px; half *= 2) {
            String key = name + "@" + half;
            Bitmap s = cache.get(key);
            if (s == null) {
                s = Bitmap.createBitmap(Math.max(1, b.getWidth() / 2), Math.max(1, b.getHeight() / 2), Bitmap.Config.ARGB_8888);
                to.set(0, 0, s.getWidth(), s.getHeight());
                new Canvas(s).drawBitmap(b, null, to, paint);
                cache.put(key, s);
            }
            b = s;
        }
        return b;
    }

    /** centred, at most size wide and high. Without a symbol: the name on a blank key */
    void draw(Canvas c, String name, String text, float cx, float cy, float size) {
        boolean known = has(name);
        Bitmap b = sized(known ? name : text.length() > 2 ? "key/wide" : "key/blank", (int) size);
        if (b != null) {
            float k = size / Math.max(b.getWidth(), b.getHeight()), w = b.getWidth() * k / 2, h = b.getHeight() * k / 2;
            to.set(cx - w, cy - h, cx + w, cy + h);
            c.drawBitmap(b, null, to, paint);
        }
        if (known) return;
        v.text.setTextAlign(Paint.Align.CENTER);
        v.text.setFakeBoldText(true);
        v.fitText(text, size * 0.7f, size * 0.36f);
        v.text.setColor(0xFFE6E6E6);
        c.drawText(text, cx, cy + v.text.getTextSize() * 0.35f, v.text);
        v.text.setFakeBoldText(false);
    }
}
