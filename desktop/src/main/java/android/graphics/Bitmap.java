package android.graphics;

import java.awt.image.BufferedImage;

/** Android-compatible offscreen ARGB bitmap backed by a desktop BufferedImage. */
public final class Bitmap {
    public enum Config { ARGB_8888 }
    private BufferedImage image;
    private Bitmap(int width, int height) { image = new BufferedImage(width, height, BufferedImage.TYPE_INT_ARGB); }
    public static Bitmap createBitmap(int width, int height, Config format) {
        if (format != Config.ARGB_8888 || width <= 0 || height <= 0) throw new IllegalArgumentException("Invalid bitmap");
        return new Bitmap(width, height);
    }
    public static Bitmap createBitmap(int[] colors, int width, int height, Config format) {
        Bitmap b = createBitmap(width, height, format);
        int[] dst = ((java.awt.image.DataBufferInt) b.image.getRaster().getDataBuffer()).getData();
        System.arraycopy(colors, 0, dst, 0, width * height);
        return b;
    }
    public int getWidth() { return image.getWidth(); }
    public int getHeight() { return image.getHeight(); }
    public void recycle() { image = null; }
    public boolean isRecycled() { return image == null; }
    public void eraseColor(int color) {
        if (image == null) throw new IllegalStateException("Bitmap recycled");
        java.awt.Graphics2D g = image.createGraphics();
        try { g.setComposite(java.awt.AlphaComposite.Src); g.setColor(new java.awt.Color(color, true)); g.fillRect(0, 0, getWidth(), getHeight()); }
        finally { g.dispose(); }
    }
    public BufferedImage getImage() { if(image == null) throw new IllegalStateException("Bitmap recycled"); return image; }
}