package net.notaglitch.SolarSim;

import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.Path;

/** Small drawings of what stands on the planet map, all from plain shapes. They stand on (0, 0) and reach about 2 up. */
final class MapGlyphs {
    private MapGlyphs() {}

    private static final Path path = new Path();
    private static Canvas c;
    private static Paint p;
    private static float dark, fade;

    private static void color(int rgb) {
        float k = 1 - 0.72f * dark;
        int r = (int) (((rgb >> 16) & 255) * k), g = (int) (((rgb >> 8) & 255) * k), b = (int) ((rgb & 255) * (k + 0.1f * dark));
        p.setColor(((int) (255 * fade) << 24) | (r << 16) | (g << 8) | Math.min(255, b));
    }

    private static void lit(int rgb) { // windows, fires and lamps: full strength by night
        p.setColor(((int) (255 * fade * (0.25f + 0.75f * dark)) << 24) | rgb);
    }

    private static void box(float l, float t, float r, float b, int rgb) {
        color(rgb);
        c.drawRect(l, t, r, b, p);
    }

    private static void poly(int rgb, float... at) {
        color(rgb);
        path.reset();
        path.moveTo(at[0], at[1]);
        for (int i = 2; i < at.length; i += 2) path.lineTo(at[i], at[i + 1]);
        path.close();
        c.drawPath(path, p);
    }

    private static void disc(float x, float y, float r, int rgb) {
        color(rgb);
        c.drawCircle(x, y, r, p);
    }

    private static void lamp(float x, float y, float r) {
        lit(0xFFD98A);
        c.drawCircle(x, y, r, p);
    }

    /** night and alpha are 0 to 1; age 0 to 7 sets how modern it looks */
    static void draw(Canvas canvas, Paint paint, String shape, float x, float y, float s, int age, float night, float alpha) {
        begin(canvas, paint, x, y, s, night, alpha);
        paint.setColor((int) (80 * fade) << 24); // its shadow, so that it stands out on any ground
        canvas.drawOval(new android.graphics.RectF(-2.1f, -0.35f, 2.3f, 0.45f), paint);
        shape(shape, age);
        canvas.restore();
    }

    private static void begin(Canvas canvas, Paint paint, float x, float y, float s, float night, float alpha) {
        c = canvas;
        p = paint;
        dark = Math.max(0, Math.min(1, night));
        fade = Math.max(0, Math.min(1, alpha));
        paint.setShader(null);
        paint.setStyle(Paint.Style.FILL);
        canvas.save();
        canvas.translate(x, y);
        canvas.scale(s, s);
    }

    private static final int SAND = 0xE2C48C, SHADE = 0xB08F5C, STONE = 0xB9B4A8, DEEP = 0x86827A, WOOD = 0x8A6440, ROOF = 0xB4573E, WHITE = 0xEDE8DC, IRON = 0x5F6670;

    private static void shape(String shape, int age) {
        switch (shape) {
            case "pyramid":
                poly(SAND, -1.9f, 0, 0, -2, 0.55f, 0);
                poly(SHADE, 0, -2, 1.9f, 0, 0.55f, 0);
                break;
            case "steep":
                poly(SAND, -1.05f, 0, 0, -2.5f, 0.3f, 0);
                poly(SHADE, 0, -2.5f, 1.05f, 0, 0.3f, 0);
                break;
            case "steps":
                for (int i = 0; i < 5; i++) {
                    float w = 1.9f - i * 0.36f, t = -(i + 1) * 0.4f;
                    box(-w, t, w * 0.3f, t + 0.4f, SAND);
                    box(w * 0.3f, t, w, t + 0.4f, SHADE);
                }
                break;
            case "ziggurat":
                for (int i = 0; i < 3; i++) {
                    float w = 1.9f - i * 0.55f, t = -(i + 1) * 0.55f;
                    poly(i == 1 ? 0xC98F5A : 0xD6A66C, -w, t + 0.55f, -w + 0.12f, t, w - 0.12f, t, w, t + 0.55f);
                }
                box(-0.35f, -2.1f, 0.35f, -1.65f, 0x4F7FB0);
                poly(SHADE, -0.22f, 0, 0, -1.65f, 0.22f, 0);
                break;
            case "hut":
                poly(0xC2A05A, -0.95f, 0, -0.6f, -0.75f, 0, -1.5f, 0.6f, -0.75f, 0.95f, 0);
                poly(0x4A3522, -0.25f, 0, 0, -0.65f, 0.25f, 0);
                lamp(0, -0.18f, 0.16f);
                break;
            case "field": {
                int[] rows = {0x7FA84A, 0xC9B45A, 0x6E9A44, 0xB9A64E};
                for (int i = 0; i < 4; i++) poly(rows[i], -1.7f + i * 0.8f, 0, -1.3f + i * 0.72f, -0.9f, -0.62f + i * 0.72f, -0.9f, -0.95f + i * 0.8f, 0);
                box(0.9f, -1.35f, 1.5f, -0.75f, WOOD);
                poly(ROOF, 0.75f, -1.35f, 1.2f, -1.8f, 1.65f, -1.35f);
                break;
            }
            case "mine":
                poly(DEEP, -1.6f, 0, -0.9f, -1.2f, -0.1f, -1.6f, 0.9f, -1.1f, 1.6f, 0);
                box(-0.5f, -0.85f, 0.5f, 0, 0x231C18);
                box(-0.65f, -1.0f, 0.65f, -0.82f, WOOD);
                box(-0.65f, -0.85f, -0.48f, 0, WOOD);
                box(0.48f, -0.85f, 0.65f, 0, WOOD);
                lamp(0, -0.55f, 0.13f);
                break;
            case "smith":
                box(-1, -0.9f, 0.7f, 0, 0x8E6A4C);
                poly(0x5E4632, -1.2f, -0.9f, -0.15f, -1.6f, 0.9f, -0.9f);
                box(0.7f, -1.9f, 1.15f, 0, DEEP);
                disc(0.95f, -2.15f, 0.28f, 0xA9A9A9);
                lit(0xFF8A3C);
                c.drawRect(-0.6f, -0.5f, 0, 0, p);
                break;
            case "temple":
                box(-1.6f, -0.22f, 1.6f, 0, STONE);
                for (int i = 0; i < 5; i++) box(-1.35f + i * 0.61f, -1.2f, -1.1f + i * 0.61f, -0.22f, WHITE);
                box(-1.5f, -1.38f, 1.5f, -1.2f, STONE);
                poly(WHITE, -1.6f, -1.38f, 0, -2, 1.6f, -1.38f);
                break;
            case "tower":
                poly(STONE, -0.55f, 0, -0.42f, -1.9f, 0.42f, -1.9f, 0.55f, 0);
                for (int i = 0; i < 3; i++) box(-0.6f + i * 0.45f, -2.2f, -0.3f + i * 0.45f, -1.85f, DEEP);
                lamp(0, -1.35f, 0.16f);
                break;
            case "wall":
                box(-1.8f, -0.9f, 1.8f, 0, STONE);
                for (int i = 0; i < 6; i++) box(-1.8f + i * 0.66f, -1.2f, -1.5f + i * 0.66f, -0.9f, STONE);
                box(-2, -1.6f, -1.3f, 0, DEEP);
                box(1.3f, -1.6f, 2, 0, DEEP);
                poly(0x4A3522, -0.35f, 0, -0.35f, -0.5f, 0, -0.75f, 0.35f, -0.5f, 0.35f, 0);
                break;
            case "harbor":
                box(-1.7f, -0.3f, 0.6f, -0.05f, WOOD);
                for (int i = 0; i < 4; i++) box(-1.6f + i * 0.65f, -0.1f, -1.45f + i * 0.65f, 0.3f, 0x5E4632);
                poly(0x6E4A30, 0.35f, 0, 0.6f, 0.35f, 1.6f, 0.35f, 1.85f, 0);
                box(1.05f, -1.6f, 1.14f, 0, 0x5E4632);
                poly(WHITE, 1.14f, -1.55f, 1.75f, -0.25f, 1.14f, -0.25f);
                box(-1.5f, -1.05f, -0.6f, -0.3f, 0xC9B08A);
                poly(ROOF, -1.65f, -1.05f, -1.05f, -1.5f, -0.45f, -1.05f);
                lamp(-1.05f, -0.68f, 0.14f);
                break;
            case "factory":
                box(-1.6f, -0.95f, 1.2f, 0, 0x9A5B48);
                for (int i = 0; i < 3; i++) poly(0x74443A, -1.6f + i * 0.93f, -0.95f, -1.6f + i * 0.93f, -1.4f, -0.67f + i * 0.93f, -0.95f);
                box(1.2f, -2.2f, 1.6f, 0, 0x7A4A3E);
                disc(1.5f, -2.5f, 0.32f, 0x8C8C8C);
                disc(1.95f, -2.8f, 0.4f, 0x9C9C9C);
                for (int i = 0; i < 4; i++) {
                    lit(0xFFE0A0);
                    c.drawRect(-1.35f + i * 0.65f, -0.65f, -1.0f + i * 0.65f, -0.35f, p);
                }
                break;
            case "school":
                box(-1.4f, -1.05f, 1.4f, 0, 0xD8C49A);
                poly(0x4F6E94, -1.55f, -1.05f, 0, -1.75f, 1.55f, -1.05f);
                box(-0.22f, -2.15f, 0.22f, -1.5f, 0xD8C49A);
                poly(0x4F6E94, -0.32f, -2.15f, 0, -2.6f, 0.32f, -2.15f);
                box(-0.2f, -0.55f, 0.2f, 0, 0x4A3522);
                lamp(-0.85f, -0.55f, 0.15f);
                lamp(0.85f, -0.55f, 0.15f);
                break;
            case "market":
                for (int i = 0; i < 3; i++) {
                    float l = -1.7f + i * 1.15f;
                    box(l + 0.1f, -0.55f, l + 0.95f, 0, WOOD);
                    poly(i == 1 ? 0xD8C04A : i == 0 ? 0xC4493C : 0x4A86C4, l, -0.55f, l + 0.2f, -1.15f, l + 0.85f, -1.15f, l + 1.05f, -0.55f);
                }
                lamp(0, -0.35f, 0.14f);
                break;
            case "dome":
                box(-1.3f, -0.7f, 1.3f, 0, WHITE);
                disc(0, -0.75f, 0.95f, 0x5FA08C);
                box(-1.3f, -0.75f, 1.3f, 0, WHITE);
                box(-0.05f, -2.1f, 0.05f, -1.65f, 0xD8B04A);
                for (int i = 0; i < 4; i++) lamp(-0.95f + i * 0.63f, -0.38f, 0.12f);
                break;
            case "obelisk":
                box(-0.5f, -0.2f, 0.5f, 0, DEEP);
                poly(SAND, -0.3f, -0.2f, -0.18f, -2, 0, -2.35f, 0.02f, -0.2f);
                poly(SHADE, 0.02f, -0.2f, 0, -2.35f, 0.18f, -2, 0.3f, -0.2f);
                break;
            case "circle":
                for (int i = 0; i < 4; i++) {
                    float l = -1.6f + i * 0.9f;
                    box(l, -1.1f, l + 0.3f, 0, i % 2 == 0 ? STONE : DEEP);
                }
                box(-1.65f, -1.38f, -0.35f, -1.1f, STONE);
                box(0.15f, -1.38f, 1.45f, -1.1f, DEEP);
                break;
            case "mill":
                poly(WHITE, -0.6f, 0, -0.4f, -1.5f, 0.4f, -1.5f, 0.6f, 0);
                poly(ROOF, -0.5f, -1.5f, 0, -2, 0.5f, -1.5f);
                for (int i = 0; i < 4; i++) {
                    c.save();
                    c.rotate(i * 90 + 25, 0, -1.4f);
                    box(-0.06f, -2.6f, 0.2f, -1.4f, WOOD);
                    c.restore();
                }
                lamp(0, -0.6f, 0.13f);
                break;
            case "station":
                box(-1.7f, -0.9f, 1.7f, 0, 0xA8624C);
                disc(0, -0.95f, 0.85f, 0x8FB4C4);
                box(-1.7f, -0.95f, 1.7f, -0.02f, 0xA8624C);
                box(-1.8f, -0.02f, 1.8f, 0.12f, IRON);
                for (int i = 0; i < 5; i++) lamp(-1.35f + i * 0.67f, -0.5f, 0.15f);
                break;
            case "palace":
                box(-1.8f, -0.9f, 1.8f, 0, 0xE0CFA6);
                box(-0.7f, -1.5f, 0.7f, 0, 0xEBDDB8);
                poly(0x7C5CA0, -0.85f, -1.5f, 0, -2.2f, 0.85f, -1.5f);
                box(-1.95f, -1.4f, -1.45f, 0, 0xD2BE92);
                box(1.45f, -1.4f, 1.95f, 0, 0xD2BE92);
                poly(0x7C5CA0, -2.05f, -1.4f, -1.7f, -1.9f, -1.35f, -1.4f);
                poly(0x7C5CA0, 1.35f, -1.4f, 1.7f, -1.9f, 2.05f, -1.4f);
                for (int i = 0; i < 4; i++) lamp(-1.05f + i * 0.7f, -0.5f, 0.13f);
                break;
            default:
                house(0, 0, 1, age, 0);
        }
    }

    /** a home as it looks in an age, on (x, y) */
    private static void house(float x, float y, float s, int age, int kind) {
        c.save();
        c.translate(x, y);
        c.scale(s, s);
        if (age <= 0) {
            poly(kind % 2 == 0 ? 0xB08A54 : 0x9A744A, -0.8f, 0, 0, -1.3f, 0.8f, 0);
            poly(0x3A2A1C, -0.2f, 0, 0, -0.5f, 0.2f, 0);
            lamp(0, -0.12f, 0.16f);
        } else if (age <= 2) {
            box(-0.7f, -0.75f, 0.7f, 0, kind % 2 == 0 ? 0xCBA87A : 0xBE9868);
            if (kind % 3 == 0) poly(0x9A7A44, -0.85f, -0.75f, 0, -1.35f, 0.85f, -0.75f);
            else box(-0.78f, -0.88f, 0.78f, -0.72f, 0xA47E54);
            lamp(-0.25f, -0.35f, 0.14f);
        } else if (age <= 6) {
            box(-0.65f, -0.95f, 0.65f, 0, kind % 2 == 0 ? 0xE4D8BE : 0xD6C29C);
            poly(kind % 3 == 1 ? 0x8A4A38 : ROOF, -0.85f, -0.95f, 0, -1.6f, 0.85f, -0.95f);
            lamp(-0.28f, -0.5f, 0.14f);
            lamp(0.28f, -0.5f, 0.14f);
        } else {
            float h = 1.2f + (kind % 4) * 0.55f;
            box(-0.55f, -h, 0.55f, 0, kind % 3 == 0 ? 0xAEB6C0 : kind % 3 == 1 ? 0xC8BFA8 : 0x98806E);
            for (float t = -h + 0.2f; t < -0.2f; t += 0.38f) for (int i = 0; i < 3; i++) if ((kind + i + (int) (t * 7)) % 4 != 0) {
                lit(0xFFE6B0);
                c.drawRect(-0.42f + i * 0.32f, t, -0.24f + i * 0.32f, t + 0.2f, p);
            }
        }
        c.restore();
    }

    /** a settlement from a camp (level 1) to a great city (5), the houses always in the same places */
    static void settlement(Canvas canvas, Paint paint, float x, float y, float s, int level, int age, float night, float alpha, int seed) {
        begin(canvas, paint, x, y, s, night, alpha);
        int homes = new int[]{3, 6, 10, 15, 22}[Math.max(0, Math.min(4, level - 1))];
        double wide = 0.55 + 0.34 * level;
        float[] hx = new float[homes], hy = new float[homes];
        for (int i = 0; i < homes; i++) { // round the middle, each at its own place
            double a = i * 2.39996 + (seed & 15), d = wide * Math.sqrt((i + 0.35) / homes);
            hx[i] = (float) (Math.cos(a) * d * 1.45);
            hy[i] = (float) (Math.sin(a) * d * 0.62);
        }
        {
            color(age >= 6 ? 0x5E5A56 : 0x6A5438);
            paint.setAlpha((int) (150 * fade));
            canvas.drawOval(new android.graphics.RectF((float) (-wide * 1.7), (float) (-wide * 0.72), (float) (wide * 1.7), (float) (wide * 0.8)), paint);
        }
        for (int n = 0; n < homes; n++) { // from the back to the front
            int at = -1;
            for (int i = 0; i < homes; i++) if (hy[i] < 9 && (at < 0 || hy[i] < hy[at])) at = i;
            house(hx[at], hy[at], at == 0 ? 0.62f : 0.44f, age, Math.abs(seed + at * 7));
            hy[at] = 99;
        }
        canvas.restore();
    }
}
