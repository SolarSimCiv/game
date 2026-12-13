package net.notaglitch.SolarSim;

import android.content.Context;
import android.content.res.Configuration;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.view.ContextThemeWrapper;
import android.view.View;

import java.nio.ByteBuffer;

/**
 * The flat HUD panel: SimView draws its menus, cards and buttons into a bitmap (renderHud2D), which the native side
 * shows as an OpenXR quad layer. Over the star system the panel is see-through except for the UI; on full-screen
 * screens (title, tech tree, guidebook...) and the galaxy map the panel shows the whole 2D view.
 *
 * The bitmap is also SimView's layout size: the flat view's camera and buttons are laid out for it.
 */
final class XrHudSurface {
    static final int PANEL_MAIN = 0;

    final int width, height;
    private final SimView sim;
    private final Bitmap bitmap;
    private final Canvas canvas;
    private final ByteBuffer pixels;
    private int lastKind = -1;

    /**
     * A context for the XR SimView with the HUD's own density: the flat view takes its dp from it, so on a 1600 x 1000
     * panel at 1.5 the game lays itself out like a landscape tablet (about 1070 x 670 dp), whatever the headset's
     * phone-style density is.
     */
    static Context hudContext(Context base, float density) {
        Configuration c = new Configuration(base.getResources().getConfiguration());
        c.densityDpi = Math.round(160 * density);
        ContextThemeWrapper w = new ContextThemeWrapper(base, 0);
        w.applyOverrideConfiguration(c);
        return w;
    }

    XrHudSurface(SimView sim, int width, int height) {
        this.sim = sim;
        this.width = width;
        this.height = height;
        sim.measure(View.MeasureSpec.makeMeasureSpec(width, View.MeasureSpec.EXACTLY),
                View.MeasureSpec.makeMeasureSpec(height, View.MeasureSpec.EXACTLY));
        sim.layout(0, 0, width, height);
        bitmap = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888);
        canvas = new Canvas(bitmap);
        pixels = XrNative.allocate(width * height * 4);
    }

    /** draws this tick's HUD (after SimView.tickSimulation()) */
    void render(int frameKind) {
        bitmap.eraseColor(0);
        if (frameKind != SimView.FRAME_SYSTEM) sim.renderWorld2D(canvas); // the galaxy map: flat, on the panel
        sim.renderHud2D(canvas);
        lastKind = frameKind;
    }

    /** sends the pixels (premultiplied RGBA, rows top first) to the panel */
    void upload(long handle) {
        pixels.clear();
        bitmap.copyPixelsToBuffer(pixels);
        // a hologram over the table's far side: full-screen views (menus, galaxy) a little wider than the overlay
        float metres = lastKind == SimView.FRAME_SYSTEM ? 0.9f : 1.05f;
        XrNative.nativeUpdateHud(handle, PANEL_MAIN, pixels, width, height, metres);
    }

    /** the panel's pixels (tests) */
    Bitmap bitmap() {
        return bitmap;
    }

    /** is there UI at (u, v)? Over the table, presses on see-through parts of the panel are ignored */
    boolean solidAt(float u, float v) {
        if (lastKind != SimView.FRAME_SYSTEM) return true;
        int x = Math.round(u * (width - 1)), y = Math.round(v * (height - 1));
        if (x < 0 || y < 0 || x >= width || y >= height) return false;
        // a few pixels round the point, so thin text and button edges still count
        for (int dy = -6; dy <= 6; dy += 3) {
            for (int dx = -6; dx <= 6; dx += 3) {
                int px = Math.max(0, Math.min(width - 1, x + dx)), py = Math.max(0, Math.min(height - 1, y + dy));
                if ((bitmap.getPixel(px, py) >>> 24) > 24) return true;
            }
        }
        return false;
    }
}
