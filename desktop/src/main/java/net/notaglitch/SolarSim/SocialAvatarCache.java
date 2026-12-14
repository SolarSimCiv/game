package net.notaglitch.SolarSim;

import android.graphics.Canvas;
import android.graphics.RectF;
import java.awt.Graphics2D;
import java.awt.Shape;
import java.awt.geom.Ellipse2D;
import java.awt.image.BufferedImage;
import java.io.ByteArrayInputStream;
import java.io.InputStream;
import java.net.HttpURLConnection;
import java.net.URI;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import javax.imageio.ImageIO;

/** A small bounded, asynchronous cache of visible friend avatars. Never fetches untrusted hosts. */
public final class SocialAvatarCache implements AutoCloseable {
    private static final int MAX_BYTES = 1_048_576;
    private final Map<String, BufferedImage> images = new LinkedHashMap<>(128, 0.75f, true) {
        @Override protected boolean removeEldestEntry(Map.Entry<String, BufferedImage> eldest) {
            return size() > 96;
        }
    };
    private final Set<String> pending = ConcurrentHashMap.newKeySet();
    private final Set<String> rejected = ConcurrentHashMap.newKeySet();
    private final ExecutorService io = Executors.newFixedThreadPool(2, r -> {
        Thread thread = new Thread(r, "solarsim-social-avatar");
        thread.setDaemon(true);
        return thread;
    });
    private volatile boolean closed;

    public boolean draw(Canvas canvas, RectF bounds, SocialFriend friend) {
        if (closed || canvas == null || canvas.getGraphics() == null || friend == null) return false;
        String url = friend.avatarUrl;
        if (!allowed(url)) return false;
        BufferedImage img;
        synchronized (images) { img = images.get(url); }
        if (img == null && !rejected.contains(url) && pending.add(url)) {
            io.execute(() -> load(url));
        }
        if (img == null) return false;
        Graphics2D graphics = canvas.getGraphics();
        Shape previous = graphics.getClip();
        try {
            graphics.clip(new Ellipse2D.Float(bounds.left, bounds.top, bounds.width(), bounds.height()));
            graphics.drawImage(img, (int) bounds.left, (int) bounds.top,
                    Math.max(1, (int) bounds.width()), Math.max(1, (int) bounds.height()), null);
        } finally { graphics.setClip(previous); }
        return true;
    }

    static boolean allowed(String address) {
        if (address == null || address.length() > 2048) return false;
        try {
            URI uri = URI.create(address);
            if (!"https".equalsIgnoreCase(uri.getScheme()) || uri.getUserInfo() != null
                    || (uri.getPort() != -1 && uri.getPort() != 443)) return false;
            String host = uri.getHost();
            return "cdn.discordapp.com".equalsIgnoreCase(host)
                    || "media.discordapp.net".equalsIgnoreCase(host)
                    || "accounts.notaglitch.net".equalsIgnoreCase(host)
                    || "solarsim.fun".equalsIgnoreCase(host)
                    || "lh3.googleusercontent.com".equalsIgnoreCase(host)
                    || "lh4.googleusercontent.com".equalsIgnoreCase(host)
                    || "lh5.googleusercontent.com".equalsIgnoreCase(host)
                    || "lh6.googleusercontent.com".equalsIgnoreCase(host)
                    || "avatars.githubusercontent.com".equalsIgnoreCase(host)
                    || "cdn.meta-achievements.org".equalsIgnoreCase(host)
                    || "meta-achievements.org".equalsIgnoreCase(host);
        } catch (IllegalArgumentException ignored) { return false; }
    }

    private void load(String address) {
        HttpURLConnection connection = null;
        try {
            if (closed) return;
            connection = (HttpURLConnection) URI.create(address).toURL().openConnection();
            connection.setConnectTimeout(4000);
            connection.setReadTimeout(4000);
            connection.setInstanceFollowRedirects(false);
            if (connection.getResponseCode() != 200 ||
                    connection.getContentLengthLong() > MAX_BYTES) return;
            BufferedImage img;
            try (InputStream stream = connection.getInputStream()) {
                byte[] bytes = stream.readNBytes(MAX_BYTES + 1);
                if (bytes.length > MAX_BYTES) return;
                img = ImageIO.read(new ByteArrayInputStream(bytes));
            }
            if (img == null || img.getWidth() > 2048 || img.getHeight() > 2048 || closed) return;
            synchronized (images) { images.put(address, img); }
        } catch (Exception ignored) {
        } finally {
            if (connection != null) connection.disconnect();
            pending.remove(address);
            // A failed URL should not issue a network request every frame.
            synchronized (images) { if (!images.containsKey(address) && rejected.size() < 4096) rejected.add(address); }
        }
    }

    @Override public void close() {
        closed = true;
        io.shutdownNow();
        synchronized (images) { images.clear(); }
        pending.clear();
        rejected.clear();
    }
}
