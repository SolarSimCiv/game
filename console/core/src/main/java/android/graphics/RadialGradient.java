package android.graphics;

import net.notaglitch.SolarSim.ConsoleNative;

public class RadialGradient extends Shader {
    private final float cx, cy, radius;
    private final int[] colors;
    private final float[] positions;
    private final int tileMode;

    public RadialGradient(float cx, float cy, float radius, int centerColor, int edgeColor, TileMode tileMode) {
        this(cx, cy, radius, new int[]{centerColor, edgeColor}, new float[]{0f, 1f}, tileMode);
    }

    public RadialGradient(float cx, float cy, float radius, int[] colors, float[] stops, TileMode tileMode) {
        this.cx = cx; this.cy = cy; this.radius = Math.max(0.001f, radius);
        this.colors = colors == null ? new int[]{0, 0} : colors.clone();
        if (stops != null && stops.length == this.colors.length) {
            this.positions = stops.clone();
        } else {
            this.positions = new float[this.colors.length];
            int n = this.colors.length;
            for (int i = 0; i < n; i++) this.positions[i] = n <= 1 ? 0f : (float) i / (float) (n - 1);
        }
        this.tileMode = tileMode == null ? 0 : tileMode.ordinal();
    }

    @Override void bind() {
        ConsoleNative.setRadialGradient(cx, cy, radius, colors, positions, colors.length, tileMode);
        bindMatrix();
    }
}
