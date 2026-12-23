package net.notaglitch.SolarSim;

import android.graphics.LinearGradient;
import android.graphics.Shader;
import android.graphics.Typeface;
import android.content.Context;

/** Game UI tokens derived from SolarSimCiv-website/styles.css [data-theme="solarsim"].
 *  A mod's theme replaces them all at once; read them when drawing, never keep them.
 *  No simulation, star, planet or game-mechanics colors should be changed through these tokens. */
final class SolarSimTheme {
    static int BACKGROUND, NAVY, SURFACE, CARD, BORDER, TEXT, SECONDARY_TEXT, MUTED_TEXT, SOLAR, SOLAR_LIGHT, PLANET_BLUE, ACTION_END;

    static { apply(null); }

    private SolarSimTheme() {}

    /** a mod's colors in ModScreen.View.theme's order, or null for the game's own */
    static void apply(int[] c) {
        if (c == null) {
            BACKGROUND = 0xff04050f;
            NAVY = 0xff0a0c28;
            SURFACE = 0xff0d1033;
            CARD = 0xb8121642;
            BORDER = 0x735a6eaa;
            TEXT = 0xffffffff;
            SECONDARY_TEXT = 0xffd3dcf5;
            MUTED_TEXT = 0xff8f9bc7;
            SOLAR = 0xffff9817;
            SOLAR_LIGHT = 0xffffe678;
            PLANET_BLUE = 0xff468cff;
            ACTION_END = 0xffc76a00;
            return;
        }
        BACKGROUND = c[0];
        SURFACE = c[1];
        CARD = c[1] & 0xFFFFFF | 0xD8000000;
        BORDER = c[2];
        TEXT = SECONDARY_TEXT = c[3];
        MUTED_TEXT = c[4];
        SOLAR = PLANET_BLUE = c[5];
        SOLAR_LIGHT = mix(c[5], 0xFFFFFFFF, 0.35f);
        ACTION_END = c[5]; // no gradient: the text on it was only checked against the one color
        NAVY = c[6];
    }

    static int mix(int a, int b, float t) {
        int out = 0xFF000000;
        for (int s = 0; s <= 16; s += 8) out |= Math.round((a >> s & 255) + ((b >> s & 255) - (a >> s & 255)) * t) << s;
        return out;
    }

    static LinearGradient primary(float left, float top, float right, float bottom) {
        return new LinearGradient(left, top, right, bottom, SOLAR, ACTION_END, Shader.TileMode.CLAMP);
    }

    static Typeface font(Context context) {
        // Restore Android's original system typeface. SSTTypwRg introduced
        // broken small glyphs and incomplete Unicode fallback in game Canvas UI.
        return Typeface.DEFAULT;
    }
}
