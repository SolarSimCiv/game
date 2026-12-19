package android.graphics;

import net.notaglitch.SolarSim.ConsoleNative;

public class BitmapShader extends Shader {
    final Bitmap bitmap;
    final int tileX, tileY;

    public BitmapShader(Bitmap bitmap, TileMode tileX, TileMode tileY) {
        this.bitmap = bitmap;
        this.tileX = tileX == null ? 0 : tileX.ordinal();
        this.tileY = tileY == null ? 0 : tileY.ordinal();
    }

    @Override void bind() {
        if (bitmap != null && !bitmap.isRecycled()) {
            ConsoleNative.setBitmapShader(bitmap.handle, tileX, tileY);
            bindMatrix();
        } else {
            ConsoleNative.clearShader();
        }
    }
}
