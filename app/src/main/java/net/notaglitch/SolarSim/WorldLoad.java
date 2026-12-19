package net.notaglitch.SolarSim;

import android.graphics.Canvas;
import android.graphics.Paint;

/**
 * The "Generating world" and "Loading world" screen. The galaxy is built on its own thread, so the game keeps drawing, and the
 * bar shows how far that really is. Everything after it (the player's systems, their civilization) happens on the game thread.
 */
final class WorldLoad {
    // not java.util.function: Android 5 and 6 have none
    interface Builder { Galaxy get(); }
    interface Opener { void accept(Galaxy g); }

    /** shown at least this long: a small galaxy is ready in a blink, and a screen that only flashes by is worse than none */
    static final long MIN_MS = 600;
    private static final float JOIN_BUILT = 0.8f;

    final String title, name;
    /** joining someone: the host's messages wait for the galaxy, and the host's copy of the game ends the wait */
    final boolean joining;
    private final Opener open;
    private final long startedAt = android.os.SystemClock.uptimeMillis();
    private long lastTick = startedAt;
    private boolean building;
    private volatile float built;
    private volatile boolean failed;
    volatile Galaxy galaxy;
    float shown;

    private WorldLoad(String title, String name, boolean joining, Opener open) {
        this.title = title;
        this.name = name;
        this.joining = joining;
        this.open = open;
    }

    /** a galaxy of one's own: open gets it on the game thread once it's built */
    static WorldLoad own(String title, String name, Builder build, Opener open) {
        WorldLoad w = new WorldLoad(title, name, false, open);
        w.build(build);
        return w;
    }

    /** a galaxy someone else runs: nothing to build until the host says which */
    static WorldLoad join(String name) {
        return new WorldLoad("Loading world", name, true, null);
    }

    void build(Builder make) {
        building = true;
        Thread t = new Thread(() -> {
            Galaxy.progress.set(p -> built = p);
            try {
                galaxy = make.get();
            } catch (Throwable e) { // a huge galaxy on a small phone can run out of memory
                android.util.Log.w("SolarSim", "building " + name, e);
                failed = true;
            } finally {
                Galaxy.progress.remove();
            }
        }, "world-load");
        t.setDaemon(true);
        t.start();
    }

    private float target() {
        float b = galaxy != null ? 1 : built;
        if (!joining) return b;
        return !building ? 0.04f : galaxy == null ? Math.max(0.04f, b * JOIN_BUILT) : 0.95f;
    }

    /** joining: the host's messages must wait, they are about a galaxy that isn't there yet */
    boolean holding() {
        return building && (galaxy == null || android.os.SystemClock.uptimeMillis() - startedAt < MIN_MS);
    }

    String stage() {
        if (joining && !building) return "Founding your civilization";
        if (galaxy == null) return built < Galaxy.LANES_AT ? "Placing the stars" : "Charting the hyperlanes";
        return joining ? "Receiving the galaxy from the host" : "Preparing your system";
    }

    /** once a frame, on the game thread */
    void tick(SimView v) {
        long now = android.os.SystemClock.uptimeMillis();
        float dt = Math.min(0.1f, (now - lastTick) / 1000f);
        lastTick = now;
        if (failed) {
            v.worldLoad = null;
            if (joining && v.coop != null) v.coop.end();
            v.toast("Couldn't open " + (name.isEmpty() ? "that galaxy" : name));
            return;
        }
        shown = Math.max(shown, Math.min(target(), shown + Math.max(0.6f * dt, (target() - shown) * Math.min(1, 10 * dt))));
        if (joining || galaxy == null || shown < 0.995f || now - startedAt < MIN_MS) return;
        v.worldLoad = null;
        open.accept(galaxy);
    }

    void draw(SimView v, Canvas c) {
        float w = v.getWidth(), h = v.getHeight(), dp = v.dp, cx = w / 2, cy = h / 2;
        float bar = Math.min(w - 48 * dp, 420 * dp);
        Paint t = v.text, p = v.paint;
        t.setTextAlign(Paint.Align.CENTER);
        t.setFakeBoldText(true);
        t.setColor(SolarSimTheme.TEXT);
        v.fitText(title, bar, 28 * dp);
        c.drawText(title, cx, cy - 46 * dp, t);
        t.setFakeBoldText(false);
        if (!name.isEmpty()) {
            t.setColor(SolarSimTheme.SECONDARY_TEXT);
            v.fitText(name, bar, 15 * dp);
            c.drawText(name, cx, cy - 20 * dp, t);
        }
        float top = cy, bottom = cy + 14 * dp, left = cx - bar / 2, r = 7 * dp;
        p.setShader(null);
        p.setStyle(Paint.Style.FILL);
        p.setColor(SolarSimTheme.SURFACE);
        c.drawRoundRect(new android.graphics.RectF(left, top, left + bar, bottom), r, r, p);
        float fill = Math.max(2 * r, bar * Math.min(1, shown));
        p.setShader(SolarSimTheme.primary(left, top, left + bar, bottom));
        c.drawRoundRect(new android.graphics.RectF(left, top, left + fill, bottom), r, r, p);
        p.setShader(null);
        p.setStyle(Paint.Style.STROKE);
        p.setStrokeWidth(dp);
        p.setColor(SolarSimTheme.BORDER);
        c.drawRoundRect(new android.graphics.RectF(left, top, left + bar, bottom), r, r, p);
        p.setStyle(Paint.Style.FILL);
        t.setColor(SolarSimTheme.MUTED_TEXT);
        String line = stage() + "  ·  " + Math.round(100 * Math.min(1, shown)) + "%";
        v.fitText(line, bar, 13 * dp);
        c.drawText(line, cx, bottom + 24 * dp, t);
    }
}
