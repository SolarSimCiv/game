package android.graphics;

import net.notaglitch.SolarSim.ConsoleNative;

public class LinearGradient extends Shader {
    private final float x0, y0, x1, y1;
    private final int[] colors;
    private final float[] positions;
    private final int tileMode;

    public LinearGradient(float x0, float y0, float x1, float y1, int color0, int color1, TileMode tile) {
        this(x0, y0, x1, y1, new int[]{color0, color1}, new float[]{0f, 1f}, tile);
    }

    public LinearGradient(float x0, float y0, float x1, float y1, int[] colors, float[] positions, TileMode tile) {
        this.x0 = x0; this.y0 = y0; this.x1 = x1; this.y1 = y1;
        this.colors = colors == null ? new int[]{0, 0} : colors.clone();
        if (positions != null && positions.length == this.colors.length) {
            this.positions = positions.clone();
        } else {
            this.positions = new float[this.colors.length];
            int n = this.colors.length;
            for (int i = 0; i < n; i++) this.positions[i] = n <= 1 ? 0f : (float) i / (float) (n - 1);
        }
        this.tileMode = tile == null ? 0 : tile.ordinal();
    }

    @Override void bind() {
        ConsoleNative.setLinearGradient(x0, y0, x1, y1, colors, positions, colors.length, tileMode);
        bindMatrix();
    }
}
