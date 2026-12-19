package android.graphics;

import net.notaglitch.SolarSim.ConsoleNative;

public class Shader {
    public enum TileMode { CLAMP, REPEAT, MIRROR }

    protected Matrix localMatrix;

    public void setLocalMatrix(Matrix localM) {
        if (localM == null) this.localMatrix = null;
        else {
            if (this.localMatrix == null) this.localMatrix = new Matrix();
            this.localMatrix.set(localM);
        }
    }

    public boolean getLocalMatrix(Matrix localM) {
        if (localMatrix == null || localM == null) return false;
        localM.set(localMatrix);
        return true;
    }

    void bind() {
        ConsoleNative.clearShader();
    }

    protected void bindMatrix() {
        if (localMatrix != null) ConsoleNative.setShaderMatrix(localMatrix.v);
    }
}
