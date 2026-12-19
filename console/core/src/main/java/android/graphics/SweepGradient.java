package android.graphics;

import net.notaglitch.SolarSim.ConsoleNative;

public class SweepGradient extends Shader {
    private final float cx, cy;
    private final int[] colors;
    private final float[] positions;

    public SweepGradient(float cx, float cy, int color0, int color1) {
        this(cx, cy, new int[]{color0, color1}, new float[]{0f, 1f});
    }

    public SweepGradient(float cx, float cy, int[] colors, float[] positions) {
        this.cx = cx; this.cy = cy;
        this.colors = colors == null ? new int[]{0, 0} : colors.clone();
        if (positions != null && positions.length == this.colors.length) {
            this.positions = positions.clone();
        } else {
            this.positions = new float[this.colors.length];
            int n = this.colors.length;
            for (int i = 0; i < n; i++) this.positions[i] = n <= 1 ? 0f : (float) i / (float) (n - 1);
        }
    }

    @Override void bind() {
        ConsoleNative.setSweepGradient(cx, cy, colors, positions, colors.length);
        bindMatrix();
    }
}
