package android.graphics;

public class ComposeShader extends Shader {
    final Shader shaderA, shaderB;
    final PorterDuff.Mode mode;

    public ComposeShader(Shader shaderA, Shader shaderB, PorterDuff.Mode mode) {
        this.shaderA = shaderA;
        this.shaderB = shaderB;
        this.mode = mode == null ? PorterDuff.Mode.SRC_OVER : mode;
    }

    /** the second only says how much of the first is seen (see Canvas.drawFaded) */
    boolean fades() { return mode == PorterDuff.Mode.DST_IN && shaderB instanceof LinearGradient; }

    @Override void bind() {
        // Primary pass uses shaderA; Canvas.draw* optionally overlays shaderB for BodyRenderer terminator/glow compositing
        if (shaderA != null) {
            shaderA.bind();
            bindMatrix();
        }
    }
}
