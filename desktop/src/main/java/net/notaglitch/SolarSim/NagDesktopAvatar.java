package net.notaglitch.SolarSim;

import android.graphics.Canvas;
import android.graphics.RectF;
import java.awt.Graphics2D;
import java.awt.Shape;
import java.awt.geom.Ellipse2D;
import java.awt.image.BufferedImage;
import java.io.IOException;
import java.io.InputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import javax.imageio.ImageIO;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/** Desktop account avatar cache: trusted HTTPS only, loaded off the game/UI thread. */
public final class NagDesktopAvatar {
    private final ExecutorService io = Executors.newSingleThreadExecutor(r -> {
        Thread thread = new Thread(r, "solarsim-nag-avatar");
        thread.setDaemon(true);
        return thread;
    });
    private volatile String requested = "";
    private volatile BufferedImage image;
    private volatile boolean closed;

    public void update(String avatarUrl) {
        if (closed) return;
        String url = avatarUrl == null ? "" : avatarUrl;
        if (requested.equals(url)) return;
        requested = url;
        image = null;
        if (url.isEmpty()) return;
        io.execute(() -> {
            HttpURLConnection connection = null;
            BufferedImage loaded = null;
            try {
                URL uri = new URL(url);
                if (!"https".equals(uri.getProtocol()) || !(
                        "accounts.notaglitch.net".equals(uri.getHost()) ||
                        "solarsim.fun".equals(uri.getHost()))) return;
                connection = (HttpURLConnection) uri.openConnection();
                connection.setConnectTimeout(5000);
                connection.setReadTimeout(5000);
                connection.setInstanceFollowRedirects(false);
                if (connection.getResponseCode() != 200 ||
                        connection.getContentLengthLong() > 1048576) return;
                try (InputStream in = connection.getInputStream()) {
                    byte[] data = in.readNBytes(1048577);
                    if (data.length > 1048576) return;
                    loaded = ImageIO.read(new java.io.ByteArrayInputStream(data));
                }
            } catch (Exception ignored) {
            } finally { if (connection != null) connection.disconnect(); }
            if (!closed && requested.equals(url)) image = loaded;
        });
    }

    public boolean draw(Canvas canvas, RectF bounds) {
        BufferedImage current = image;
        if (current == null || canvas == null || canvas.getGraphics() == null) return false;
        Graphics2D graphics = canvas.getGraphics();
        Shape previous = graphics.getClip();
        try {
            graphics.clip(new Ellipse2D.Float(bounds.left, bounds.top, bounds.width(), bounds.height()));
            graphics.drawImage(current, (int)bounds.left, (int)bounds.top,
                    Math.max(1, (int)bounds.width()), Math.max(1, (int)bounds.height()), null);
        } finally { graphics.setClip(previous); }
        return true;
    }
    public void close() { closed = true; image = null; io.shutdownNow(); }
}
