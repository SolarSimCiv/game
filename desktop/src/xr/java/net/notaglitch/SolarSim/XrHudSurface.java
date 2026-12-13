package net.notaglitch.SolarSim;

import android.graphics.Canvas;

import java.awt.AlphaComposite;
import java.awt.Graphics2D;
import java.awt.RenderingHints;
import java.awt.image.BufferedImage;
import java.awt.image.DataBufferInt;
import java.nio.ByteBuffer;
import java.nio.IntBuffer;

/**
 * The flat HUD panel on Windows PCVR: the desktop twin of xr-native/java/.../XrHudSurface.java (which needs Android's
 * Bitmap), with the same API. SimView draws its menus, cards and buttons into an image (renderHud2D), which the native
 * side shows as an OpenXR quad layer. Over the star system the panel is see-through except for the UI; on full-screen
 * screens and the galaxy map it shows the whole 2D view.
 *
 * The image is also SimView's layout size: the flat view's camera and buttons are laid out for it.
 */
final class XrHudSurface {
    static final int PANEL_MAIN = 0;

    final int width, height;
    private final SimView sim;
    private final BufferedImage image;   // premultiplied, as the native side wants it
    private final int[] argb;
    private final Graphics2D g;
    private final Canvas canvas;
    private final ByteBuffer pixels;
    private final IntBuffer pixelInts;
    private int lastKind = -1;

    XrHudSurface(SimView sim, int width, int height) {
        this.sim = sim;
        this.width = width;
        this.height = height;
        sim.desktopSetSize(width, height);
        image = new BufferedImage(width, height, BufferedImage.TYPE_INT_ARGB_PRE);
        argb = ((DataBufferInt) image.getRaster().getDataBuffer()).getData();
        g = image.createGraphics();
        g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
        g.setRenderingHint(RenderingHints.KEY_TEXT_ANTIALIASING, RenderingHints.VALUE_TEXT_ANTIALIAS_ON);
        canvas = new Canvas(g);
        pixels = XrNative.allocate(width * height * 4);
        pixelInts = pixels.asIntBuffer();
    }

    /** draws this tick's HUD (after SimView.tickSimulation()) */
    void render(int frameKind) {
        java.util.Arrays.fill(argb, 0);
        g.setComposite(AlphaComposite.SrcOver);
        if (frameKind != SimView.FRAME_SYSTEM) sim.renderWorld2D(canvas); // the galaxy map: flat, on the panel
        sim.renderHud2D(canvas);
        lastKind = frameKind;
    }

    /** sends the pixels (premultiplied RGBA bytes, rows top first) to the panel */
    void upload(long handle) {
        pixelInts.clear();
        // ARGB ints -> R, G, B, A bytes: as a little-endian int that's ABGR
        for (int p : argb) pixelInts.put((p & 0xFF00FF00) | ((p >>> 16) & 0xFF) | ((p & 0xFF) << 16));
        float metres = lastKind == SimView.FRAME_SYSTEM ? 0.9f : 1.05f; // a hologram over the table's far side
        XrNative.nativeUpdateHud(handle, PANEL_MAIN, pixels, width, height, metres);
    }

    /** the panel's pixels: the desktop mirror window, and tests */
    BufferedImage image() {
        return image;
    }

    /** the frame kind of the last render */
    int lastKind() {
        return lastKind;
    }

    /** the bytes the last upload sent (tests) */
    ByteBuffer pixels() {
        return pixels;
    }

    /** is there UI at (u, v)? Over the table, presses on see-through parts of the panel are ignored */
    boolean solidAt(float u, float v) {
        if (lastKind != SimView.FRAME_SYSTEM) return true;
        int x = Math.round(u * (width - 1)), y = Math.round(v * (height - 1));
        if (x < 0 || y < 0 || x >= width || y >= height) return false;
        for (int dy = -6; dy <= 6; dy += 3) {
            for (int dx = -6; dx <= 6; dx += 3) {
                int px = Math.max(0, Math.min(width - 1, x + dx)), py = Math.max(0, Math.min(height - 1, y + dy));
                if ((argb[py * width + px] >>> 24) > 24) return true;
            }
        }
        return false;
    }
}
