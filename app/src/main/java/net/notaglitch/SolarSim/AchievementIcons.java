package net.notaglitch.SolarSim;

import android.content.Context;
import android.graphics.Bitmap;

import net.notaglitch.SolarSim.mods.IconShapes;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.Map;

/**
 * Loads {@code achievement_icons.txt} and renders crisp square achievement bitmaps via
 * {@link IconShapes#renderPixels(String, int, boolean)} with a bounded LRU cache.
 */
public final class AchievementIcons {
    public static final String ASSET_PATH = "achievement_icons.txt";
    private static final int MAX_CACHE = 260;

    private final Map<String, String> lines = new HashMap<>();
    private final Map<String, Bitmap> cache = new LinkedHashMap<String, Bitmap>(64, 0.75f, true) {
        @Override
        protected boolean removeEldestEntry(Map.Entry<String, Bitmap> eldest) {
            return size() > MAX_CACHE;
        }
    };

    public AchievementIcons() {
    }

    public synchronized boolean load(Context context) {
        if (context == null) return false;
        try (InputStream in = context.getAssets().open(ASSET_PATH)) {
            return load(in);
        } catch (IOException | RuntimeException e) {
            return false;
        }
    }

    public synchronized boolean load(InputStream in) {
        if (in == null) return false;
        try {
            ByteArrayOutputStream out = new ByteArrayOutputStream(65536);
            byte[] buf = new byte[8192];
            int n;
            while ((n = in.read(buf)) >= 0) {
                out.write(buf, 0, n);
            }
            return load(out.toByteArray());
        } catch (IOException | RuntimeException e) {
            return false;
        }
    }

    public synchronized boolean load(byte[] bytes) {
        if (bytes == null || bytes.length == 0) return false;
        lines.clear();
        cache.clear();
        String text = new String(bytes, StandardCharsets.UTF_8);
        int start = 0;
        int len = text.length();
        while (start < len) {
            int end = text.indexOf('\n', start);
            if (end < 0) end = len;
            int lineEnd = end;
            if (lineEnd > start && text.charAt(lineEnd - 1) == '\r') lineEnd--;
            if (lineEnd > start) {
                int bar = text.indexOf('|', start);
                if (bar > start && bar < lineEnd) {
                    String key = text.substring(start, bar);
                    String body = text.substring(bar + 1, lineEnd);
                    lines.put(key, body);
                }
            }
            start = end + 1;
        }
        return !lines.isEmpty();
    }

    public synchronized int count() {
        return lines.size();
    }

    public synchronized boolean hasIcon(String iconKey) {
        return iconKey != null && lines.containsKey(iconKey);
    }

    public synchronized String shapeLine(String iconKey) {
        return iconKey == null ? null : lines.get(iconKey);
    }

    public synchronized int[] renderPixels(String iconKey, int side, boolean unlocked) {
        String body = iconKey == null ? null : lines.get(iconKey);
        if (body == null || side <= 0) return null;
        return IconShapes.renderPixels(body, side, unlocked);
    }

    public synchronized Bitmap getBitmap(String iconKey, int side, boolean unlocked) {
        if (iconKey == null || side <= 0) return null;
        String body = lines.get(iconKey);
        if (body == null) return null;
        String cacheKey = iconKey + "|" + side + "|" + (unlocked ? "1" : "0");
        Bitmap cached = cache.get(cacheKey);
        if (cached != null) return cached;
        try {
            int[] pixels = IconShapes.renderPixels(body, side, unlocked);
            Bitmap bmp = Bitmap.createBitmap(pixels, side, side, Bitmap.Config.ARGB_8888);
            cache.put(cacheKey, bmp);
            return bmp;
        } catch (RuntimeException e) {
            return null;
        }
    }

    public synchronized void clearCache() {
        cache.clear();
    }
}
