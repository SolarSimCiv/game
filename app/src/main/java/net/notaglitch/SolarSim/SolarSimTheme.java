package net.notaglitch.SolarSim;

import android.graphics.LinearGradient;
import android.graphics.Shader;
import android.graphics.Typeface;
import android.content.Context;

/** Game UI tokens derived from SolarSimCiv-website/styles.css [data-theme="solarsim"].
 *  No simulation, star, planet or game-mechanics colors should be changed through these tokens. */
final class SolarSimTheme {
    static final int BACKGROUND = 0xff04050f;
    static final int NAVY = 0xff0a0c28;
    static final int SURFACE = 0xff0d1033;
    static final int CARD = 0xb8121642;
    static final int BORDER = 0x735a6eaa;
    static final int TEXT = 0xffffffff;
    static final int SECONDARY_TEXT = 0xffd3dcf5;
    static final int MUTED_TEXT = 0xff8f9bc7;
    static final int SOLAR = 0xffff9817;
    static final int SOLAR_LIGHT = 0xffffe678;
    static final int PLANET_BLUE = 0xff468cff;
    static final int ACTION_END = 0xffc76a00;
    private SolarSimTheme() {}

    static LinearGradient primary(float left, float top, float right, float bottom) {
        return new LinearGradient(left, top, right, bottom, SOLAR, ACTION_END, Shader.TileMode.CLAMP);
    }

    static Typeface font(Context context) {
        // Restore Android's original system typeface. SSTTypwRg introduced
        // broken small glyphs and incomplete Unicode fallback in game Canvas UI.
        return Typeface.DEFAULT;
    }
}
