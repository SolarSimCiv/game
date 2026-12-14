package net.notaglitch.SolarSim;

import android.app.Activity;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.Canvas;
import android.graphics.Path;
import android.graphics.RectF;
import java.io.InputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/** Decodes a NAG avatar off the render thread; only HTTPS image URLs from account origin. */
public final class NagAndroidAvatar {
    private final ExecutorService io = Executors.newSingleThreadExecutor(r -> {
        Thread t = new Thread(r, "solarsim-account-avatar"); t.setDaemon(true); return t;
    });
    private volatile Bitmap bitmap;
    private volatile String requested = "";
    private volatile String ready = "";
    private volatile boolean closed;

    static boolean allowedUrl(String value) {
        if (value == null || value.length() > 2048) return false;
        try {
            URL url = new URL(value);
            if (!"https".equals(url.getProtocol()) || url.getUserInfo() != null) return false;
            String host = url.getHost().toLowerCase(java.util.Locale.ROOT);
            return java.util.Arrays.asList(
                "accounts.notaglitch.net", "solarsim.fun",
                "lh3.googleusercontent.com", "lh4.googleusercontent.com",
                "lh5.googleusercontent.com", "lh6.googleusercontent.com",
                "cdn.discordapp.com", "media.discordapp.net",
                "meta-achievements.org", "cdn.meta-achievements.org",
                "avatars.githubusercontent.com"
            ).contains(host);
        } catch (Exception invalid) { return false; }
    }

    public void update(String url) {
        if (closed) return;
        if (url == null || url.isEmpty()) {
            requested = ready = "";
            bitmap = null;
            return;
        }
        if (!allowedUrl(url) || requested.equals(url)) return;
        requested = url;
        bitmap = null;
        io.execute(() -> {
            Bitmap decoded = null;
            HttpURLConnection c = null;
            try {
                URL uri = new URL(url);
                if (!"https".equals(uri.getProtocol())) return;
                String host = uri.getHost();
                if (!allowedUrl(url)) return;
                c = (HttpURLConnection) uri.openConnection();
                c.setInstanceFollowRedirects(false);
                c.setConnectTimeout(5500);
                c.setReadTimeout(5500);
                if (c.getResponseCode() != 200 || c.getContentLengthLong() > 1024 * 1024) return;
                byte[] bytes;
                try (InputStream in = c.getInputStream()) {
                    java.io.ByteArrayOutputStream out = new java.io.ByteArrayOutputStream();
                    byte[] buf = new byte[4096]; int count;
                    while ((count = in.read(buf)) != -1) {
                        if (out.size() + count > 1024 * 1024) return;
                        out.write(buf, 0, count);
                    }
                    bytes = out.toByteArray();
                }
                BitmapFactory.Options opts = new BitmapFactory.Options();
                opts.inPreferredConfig = Bitmap.Config.ARGB_8888;
                decoded = BitmapFactory.decodeByteArray(bytes, 0, bytes.length, opts);
            } catch (Exception ignored) { }
            finally { if (c != null) c.disconnect(); }
            if (!closed && requested.equals(url)) {
                bitmap = decoded;
                ready = url;
            }
        });
    }

    public boolean draw(Canvas canvas, RectF bounds) {
        Bitmap b = bitmap;
        if (b == null || b.isRecycled()) return false;
        canvas.save();
        Path circle = new Path();
        circle.addOval(bounds, Path.Direction.CW);
        canvas.clipPath(circle);
        android.graphics.Paint p = new android.graphics.Paint(android.graphics.Paint.FILTER_BITMAP_FLAG);
        canvas.drawBitmap(b, null, bounds, p);
        canvas.restore();
        return true;
    }

    public void close() {
        closed = true; bitmap = null; io.shutdownNow();
    }
}
