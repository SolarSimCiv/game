package net.notaglitch.SolarSim;

import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.LinearGradient;
import android.graphics.Matrix;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.RadialGradient;
import android.graphics.RectF;
import android.graphics.Shader;
import java.util.Random;

/* JADX INFO: loaded from: /tmp/claude-0/s/898699046461/scratchpad/tools/jadxproj/../../apk/x/classes.dex */
final class BodyRenderer {
    private static final int K_BIO = 3;
    private static final int K_CITY = 2;
    private static final int K_GLOW = 1;
    private static final int K_SURFACE = 0;
    private final float dp;
    private final Paint paint = new Paint(1);
    private final RectF rect = new RectF();
    private final Matrix pm = new Matrix();
    private final float[] pv = new float[9];
    private final Path lobePath = new Path(), lobeOne = new Path(), capPath = new Path();
    private final Path path = new Path();
    private final Path clip = new Path();

    BodyRenderer(float f) {
        this.dp = f;
    }

    private static final class Look {
        final float[] aspect;
        int atmo;
        final int[] bandCol;
        final float[] bandH;
        final float[] bandLat;
        int base;
        final float[] caspect;
        final int[] ccol;
        final float[] clat;
        final float[] clon;
        final int[] col;
        final float[] csize;
        final int[] kind;
        final float[] lat;
        final float[] lon;
        int n;
        int nb;
        int nc;
        int ringCol;
        final float[] size;
        float tilt;
        // where the land is, for placing cities: features that are land, or the whole surface
        boolean allLand, hasWater;
        final boolean[] land = new boolean[160];
        /** land features that are bare rock and minerals (mountains, highlands, mineral plains) */
        final boolean[] rock = new boolean[160];
        /** zone of an all-land surface outside its features: Z_LAND (sand, soil) or Z_ROCK */
        int bare = 2;
        /** polar ice colour (0: none) and where the caps begin, in latitude */
        int caps;
        float capLat = 1.2f;

        private Look() {
            this.lon = new float[160];
            this.lat = new float[160];
            this.size = new float[160];
            this.aspect = new float[160];
            this.col = new int[160];
            this.kind = new int[160];
            this.clon = new float[40];
            this.clat = new float[40];
            this.csize = new float[40];
            this.caspect = new float[40];
            this.ccol = new int[40];
            this.bandLat = new float[40];
            this.bandH = new float[40];
            this.bandCol = new int[40];
        }
    }

    private static void feat(Look look, float f, float f2, float f3, float f4, int i, int i2) {
        if (look.n < look.lon.length) {
            look.lon[look.n] = f;
            look.lat[look.n] = f2;
            look.size[look.n] = f3;
            look.aspect[look.n] = f4;
            look.col[look.n] = i;
            look.kind[look.n] = i2;
            look.n++;
        }
    }

    private static void cloud(Look look, float f, float f2, float f3, float f4, int i) {
        if (look.nc < look.clon.length) {
            look.clon[look.nc] = f;
            look.clat[look.nc] = f2;
            look.csize[look.nc] = f3;
            look.caspect[look.nc] = f4;
            look.ccol[look.nc] = i;
            look.nc++;
        }
    }

    private static int a(int i, int i2) {
        return (16777215 & i) | (i2 << 24);
    }

    private static float f(Random random, float f, float f2) {
        return (random.nextFloat() * (f2 - f)) + f;
    }

    private static float lon(Random random) {
        return random.nextFloat() * 6.2832f;
    }

    private Look build(Body body) {
        int iA;
        int iA2;
        int i;
        int i2;
        Look look = new Look();
        Random random = new Random(body.seed);
        int i3 = body.color;
        look.base = i3;
        look.tilt = f(random, -22.0f, 22.0f);
        switch (body.ptype) {
            case 0:
                int iNextInt = random.nextInt(5) + 5;
                for (int i4 = 0; i4 < iNextInt; i4++) {
                    feat(look, lon(random), f(random, -1.1f, 1.1f), f(random, 0.18f, 0.42f), f(random, 0.6f, 1.0f), a(darkenTo(i3, 0.7f), 96), 0);
                }
                int iNextInt2 = random.nextInt(10) + 12;
                for (int i5 = 0; i5 < iNextInt2; i5++) {
                    float fLon = lon(random);
                    float f = f(random, -1.3f, 1.3f);
                    float f2 = f(random, 0.04f, 0.13f);
                    feat(look, fLon, f, 1.3f * f2, 1.0f, a(lighten(i3), 64), 0);
                    feat(look, fLon, f, f2, 1.0f, a(darkenTo(i3, 0.5f), 144), 0);
                }
                break;
            case 1:
                int i6 = 0;
                while (true) {
                    int i7 = i6;
                    if (i7 < 14) {
                        feat(look, lon(random), f(random, -1.2f, 1.2f), f(random, 0.22f, 0.5f), f(random, 0.3f, 0.6f), (i7 & 1) == 0 ? a(lighten(i3), 48) : a(darkenTo(i3, 0.72f), 72), 0);
                        i6 = i7 + 1;
                    } else {
                        int i8 = 0;
                        while (true) {
                            int i9 = i8;
                            if (i9 >= 3) {
                                int i10 = 0;
                                while (true) {
                                    int i11 = i10;
                                    if (i11 >= 6) {
                                        if (random.nextBoolean()) {
                                            feat(look, 0.0f, 1.45f, 0.4f, 1.0f, -922746881, 0);
                                            feat(look, 2.0f, -1.48f, 0.3f, 1.0f, -1325400065, 0);
                                        }
                                        look.atmo = 16763024;
                                        break;
} else {
                                        feat(look, lon(random), f(random, -1.2f, 1.2f), f(random, 0.04f, 0.09f), 1.0f, a(darkenTo(i3, 0.55f), 112), 0);
                                        i10 = i11 + 1;
                                    }
                                }
                                break;
} else {
                                feat(look, lon(random), f(random, -0.8f, 0.8f), f(random, 0.3f, 0.5f), f(random, 0.05f, 0.08f), a(darkenTo(i3, 0.42f), 144), 0);
                                i8 = i9 + 1;
                            }
                        }
                        break;
}
                    
                }
                break;
            case 2:
                int i12 = 0;
                while (true) {
                    int i13 = i12;
                    if (i13 >= 8) {
                        int iNextInt3 = random.nextInt(6) + 5;
                        for (int i14 = 0; i14 < iNextInt3; i14++) {
                            float fLon2 = lon(random);
                            float f3 = f(random, -0.9f, 0.9f);
                            int i15 = 0;
                            while (true) {
                                int i16 = i15;
                                if (i16 < 3) {
                                    feat(look, f(random, -0.08f, 0.08f) + fLon2, f(random, -0.08f, 0.08f) + f3, f(random, 0.04f, 0.09f), 1.0f, random.nextBoolean() ? -11564482 : -3624838, 0);
                                    i15 = i16 + 1;
                                } else { break; }
                            }
                        }
                        feat(look, 0.0f, 1.48f, 0.3f, 1.0f, -788529153, 0);
                        feat(look, 1.0f, -1.5f, 0.25f, 1.0f, -1056964609, 0);
                        int i17 = 0;
                        while (true) {
                            int i18 = i17;
                            if (i18 >= 16) {
                                look.atmo = 8374527;
                                break;
} else {
                                cloud(look, lon(random), f(random, -1.2f, 1.2f), f(random, 0.1f, 0.26f), f(random, 0.3f, 0.7f), a(16777215, random.nextInt(64) + 144));
                                i17 = i18 + 1;
                            }
                        }
                        break;
} else {
                        feat(look, lon(random), f(random, -1.0f, 1.0f), f(random, 0.2f, 0.4f), f(random, 0.6f, 1.0f), a(lighten(i3), 40), 0);
                        i12 = i13 + 1;
                    }
                    
                }
                break;
            case 3:
                int[] iArr = {-12681926, -11564482, -9532859, -7704504, -4875678, -13669836};
                int iNextInt4 = random.nextInt(3) + 4;
                for (int i19 = 0; i19 < iNextInt4; i19++) {
                    float fLon3 = lon(random);
                    float f4 = f(random, -0.9f, 0.9f);
                    int iNextInt5 = random.nextInt(5) + 6;
                    int i20 = 0;
                    while (true) {
                        int i21 = i20;
                        if (i21 < iNextInt5) {
                            feat(look, f(random, -0.7f, 0.7f) + fLon3, f(random, -0.5f, 0.5f) + f4, f(random, 0.25f, 0.5f), f(random, 0.6f, 1.0f), iArr[random.nextInt(iArr.length)], 0);
                            i20 = i21 + 1;
                        } else {
                            int i22 = 0;
                            while (true) {
                                int i23 = i22;
                                if (i23 < 5) {
                                    feat(look, f(random, -0.3f, 0.3f) + fLon3, f(random, -0.2f, 0.2f) + f4, 0.018f, 1.0f, -10096, 2);
                                    i22 = i23 + 1;
                                } else { break; }
                            }
                            break;
}
                    }
                }
                feat(look, 0.0f, 1.45f, 0.45f, 1.0f, -251658241, 0);
                feat(look, 2.0f, -1.45f, 0.42f, 1.0f, -251658241, 0);
                int i24 = 0;
                while (true) {
                    int i25 = i24;
                    if (i25 >= 20) {
                        look.atmo = 8370431;
                        break;
} else {
                        cloud(look, lon(random), f(random, -1.25f, 1.25f), f(random, 0.08f, 0.24f), f(random, 0.25f, 0.6f), a(16777215, random.nextInt(80) + 144));
                        i24 = i25 + 1;
                    }
                    
                }
                break;
            case Body.P_ICE /* 4 */:
                int i26 = 0;
                while (true) {
                    int i27 = i26;
                    if (i27 >= 10) {
                        int i28 = 0;
                        while (true) {
                            int i29 = i28;
                            if (i29 >= 10) {
                                feat(look, 0.0f, 1.45f, 0.5f, 1.0f, -520093697, 0);
                                break;
} else {
                                feat(look, lon(random), f(random, -1.1f, 1.1f), f(random, 0.3f, 0.6f), f(random, 0.03f, 0.06f), a(4876952, 144), 0);
                                i28 = i29 + 1;
                            }
                        }
                        break;
} else {
                        feat(look, lon(random), f(random, -1.2f, 1.2f), f(random, 0.15f, 0.35f), f(random, 0.5f, 1.0f), a(6982320, 56), 0);
                        i26 = i27 + 1;
                    }
                    
                }
                break;
            case Body.P_LAVA /* 5 */:
                look.base = darkenTo(i3, 0.28f);
                int i30 = 0;
                while (true) {
                    int i31 = i30;
                    if (i31 >= 10) {
                        int i32 = 0;
                        while (true) {
                            int i33 = i32;
                            if (i33 >= 9) {
                                int i34 = 0;
                                while (true) {
                                    int i35 = i34;
                                    if (i35 >= 16) {
                                        look.atmo = 16734752;
                                        break;
} else {
                                        feat(look, lon(random), f(random, -1.2f, 1.2f), f(random, 0.03f, 0.08f), 1.0f, random.nextBoolean() ? -16320 : -40944, 1);
                                        i34 = i35 + 1;
                                    }
                                }
                                break;
} else {
                                feat(look, lon(random), f(random, -1.1f, 1.1f), f(random, 0.2f, 0.5f), f(random, 0.07f, 0.14f), -34272, 1);
                                i32 = i33 + 1;
                            }
                        }
                        break;
} else {
                        feat(look, lon(random), f(random, -1.2f, 1.2f), f(random, 0.2f, 0.4f), f(random, 0.5f, 1.0f), 1880098824, 0);
                        i30 = i31 + 1;
                    }
                    
                }
                break;
            case Body.P_TOXIC /* 6 */:
                int i36 = 0;
                while (true) {
                    int i37 = i36;
                    if (i37 < 18) {
                        feat(look, lon(random), f(random, -1.2f, 1.2f), f(random, 0.3f, 0.6f), f(random, 0.18f, 0.35f), (i37 & 1) == 0 ? a(lighten(i3), 69) : a(darkenTo(i3, 0.7f), 80), 0);
                        i36 = i37 + 1;
                    } else {
                        int i38 = 0;
                        while (true) {
                            int i39 = i38;
                            if (i39 >= 10) {
                                look.atmo = 16767088;
                                break;
} else {
                                cloud(look, lon(random), f(random, -1.2f, 1.2f), f(random, 0.2f, 0.4f), f(random, 0.25f, 0.5f), a(16774344, 80));
                                i38 = i39 + 1;
                            }
                        }
                        break;
}
                    
                }
                break;
            case Body.P_GAS /* 7 */:
            case Body.P_ICEGIANT /* 8 */:
                boolean z = body.ptype == 8;
                float f5 = -1.5f;
                while (true) {
                    float f6 = f5;
                    if (f6 < 1.5f && look.nb < look.bandLat.length) {
                        float f7 = f(random, 0.08f, 0.24f);
                        boolean zNextBoolean = random.nextBoolean();
                        look.bandLat[look.nb] = f6;
                        look.bandH[look.nb] = f7;
                        int[] iArr2 = look.bandCol;
                        int i40 = look.nb;
                        if (zNextBoolean) {
                            iA2 = a(darkenTo(i3, f(random, 0.65f, 0.85f)), z ? 34 : 112);
                        } else {
                            iA2 = a(lighten(i3), z ? 24 : 69);
                        }
                        iArr2[i40] = iA2;
                        look.nb++;
                        f5 = f(random, 0.0f, 0.06f) + f7 + f6;
                    } else { break; }
                }
                int iNextInt6 = z ? 1 : random.nextInt(3) + 2;
                int i41 = 0;
                while (i41 < iNextInt6) {
                    boolean z2 = i41 == 0;
                    float fLon4 = lon(random);
                    float f8 = f(random, -0.7f, 0.7f);
                    float f9 = z2 ? f(random, 0.14f, 0.22f) : f(random, 0.05f, 0.1f);
                    if (z) {
                        iA = a(darkenTo(i3, 0.5f), 112);
                    } else {
                        iA = (z2 && random.nextBoolean()) ? -1599059408 : a(lighten(i3), 160);
                    }
                    feat(look, fLon4, f8, f9, 0.55f, iA, 0);
                    i41++;
                }
                look.atmo = z ? 10481919 : lighten(i3) & 16777215;
                break;
            case Body.P_COMET /* 9 */:
            default:
                int i42 = 0;
                while (true) {
                    int i43 = i42;
                    if (i43 < 5) {
                        feat(look, lon(random), f(random, -1.0f, 1.0f), f(random, 0.2f, 0.4f), 1.0f, a(darkenTo(i3, 0.6f), 128), 0);
                        i42 = i43 + 1;
                    } else { break; }
                    
                }
                break;
            case Body.P_BIO /* 10 */:
                int iNextInt7 = random.nextInt(3);
                int[] iArr3 = new int[][]{new int[]{-14718166, -13727178, -11556806, -8667069, -15314902}, new int[]{-10868102, -8766822, -6664008, -12969382, -5214000}, new int[]{-15766934, -15037830, -12930918, -5201872, -16102832}}[iNextInt7];
                if (iNextInt7 == 0) {
                    i = -14853574;
                } else {
                    i = iNextInt7 == 1 ? -14016432 : -15906216;
                }
                look.base = i;
                int i44 = 0;
                while (true) {
                    int i45 = i44;
                    if (i45 < 26) {
                        // continents: living worlds are mostly land. An aquatic homeworld is a sea world dotted with islands, a robotic one is dry
                        float lo = body.surf == 1 ? 0.21f : body.surf == 2 ? 0.55f : 0.38f, hi = body.surf == 1 ? 0.38f : body.surf == 2 ? 0.85f : 0.64f;
                        feat(look, lon(random), f(random, -1.25f, 1.25f), f(random, lo, hi), f(random, 0.5f, 1.0f), a(iArr3[random.nextInt(iArr3.length)], random.nextInt(48) + 208), 0);
                        i44 = i45 + 1;
                    } else {
                        // mountain ranges and mineral plains: the rock zone (a robotic homeworld is half stone)
                        int nm = body.surf == 2 ? 14 : body.surf == 1 ? 2 : 5;
                        for (int q = 0; q < nm; q++) {
                            int mc = body.surf == 2 ? (q % 3 == 0 ? 0xFF9A6A48 : 0xFF8A8478) : 0xFF7A6E60;
                            feat(look, lon(random), f(random, -1.1f, 1.1f), body.surf == 2 ? f(random, 0.4f, 0.65f) : f(random, 0.1f, 0.2f), f(random, 0.4f, 0.9f), a(mc, 230), 0);
                            look.rock[look.n - 1] = true;
                        }
                        int i46 = 0;
                        while (true) {
                            int i47 = i46;
                            if (i47 < 14) {
                                feat(look, lon(random), f(random, -1.1f, 1.1f), f(random, 0.03f, 0.07f), 1.0f, a(lighten(iArr3[random.nextInt(iArr3.length)]), 144), 0);
                                i46 = i47 + 1;
                            } else {
                                if (iNextInt7 == 0) {
                                    i2 = -8585296;
                                } else {
                                    i2 = iNextInt7 == 1 ? -36632 : -10424065;
                                }
                                int i48 = 0;
                                while (true) {
                                    int i49 = i48;
                                    if (i49 >= 40) {
                                        int i50 = 0;
                                        while (true) {
                                            int i51 = i50;
                                            if (i51 < 18) {
                                                cloud(look, lon(random), f(random, -1.2f, 1.2f), f(random, 0.08f, 0.22f), f(random, 0.25f, 0.6f), a(iNextInt7 == 1 ? -1517313 : -1507344, random.nextInt(80) + 112));
                                                i50 = i51 + 1;
                                            } else {
                                                look.atmo = iNextInt7 == 0 ? 8454064 : iNextInt7 == 1 ? 13668607 : 7401696;
                                                break;
}
                                        }
                                        break;
} else {
                                        feat(look, lon(random), f(random, -1.2f, 1.2f), f(random, 0.012f, 0.03f), 1.0f, i2, 3);
                                        i48 = i49 + 1;
                                    }
                                }
                                break;
}
                        }
                        break;
}
                    
                }
                break;
        }
        look.ringCol = a(lighten(i3), 144);
        markLand(look, body.ptype);
        Random cr = new Random(body.seed ^ 0x1CEL);
        if (body.ptype == Body.P_TERRAN || body.ptype == Body.P_OCEAN || (body.ptype == Body.P_BIO && body.surf != 2)) {
            look.caps = 0xE6EEF4F8;
            look.capLat = 1.12f + 0.18f * cr.nextFloat();
        } else if (body.ptype == Body.P_DESERT || body.ptype == Body.P_ROCKY) {
            if (cr.nextFloat() < 0.5f) {
                look.caps = 0xB4F2EEE8; // thin frost
                look.capLat = 1.3f + 0.12f * cr.nextFloat();
            }
        }
        return look;
    }

    /** the world clock that turns the planets (set by the view each frame) */
    double spinT;

    void drawPlanet(Canvas canvas, Body body, float f, float f2, float f3, float f4, float f5, int i) {
        if (f3 < 2.2f * this.dp) {
            this.paint.setStyle(Paint.Style.FILL);
            this.paint.setColor(body.ptype == 5 ? -2072534 : body.color);
            canvas.drawCircle(f, f2, f3, this.paint);
            return;
        }
        if (!(body.look instanceof Look)) {
            body.look = build(body);
        }
        Look look = (Look) body.look;
        if (body.rings) {
            drawRings(canvas, look, f, f2, f3, true);
        }
        if (look.atmo != 0 && f3 > 4.0f * this.dp) {
            float f6 = f3 * (body.ptype == 5 ? 1.4f : 1.28f);
            this.paint.setStyle(Paint.Style.FILL);
            this.paint.setShader(new RadialGradient(f + (f4 * f3 * 0.12f), f2 + (f5 * f3 * 0.12f), f6, new int[]{0, 0, a(look.atmo, 96), 0}, new float[]{0.0f, (f3 / f6) * 0.94f, (f3 / f6) * 1.02f, 1.0f}, Shader.TileMode.CLAMP));
            canvas.drawCircle(f, f2, f6, this.paint);
            this.paint.setShader(null);
        }
        this.paint.setStyle(Paint.Style.FILL);
        this.paint.setColor(look.base);
        canvas.drawCircle(f, f2, f3, this.paint);
        boolean z = f3 > 6.0f * this.dp;
        float f7 = (float) ((spinT * body.spin) % (Math.PI * 2000.0d)); // turned by the game clock, not the screen's frame count
        canvas.save();
        this.clip.reset();
        this.clip.addCircle(f, f2, f3, Path.Direction.CW);
        canvas.clipPath(this.clip);
        if (z) {
            for (int i2 = 0; i2 < look.nb; i2++) {
                float fSin = f2 + (((float) Math.sin(look.bandLat[i2])) * f3);
                float fSin2 = f2 + (((float) Math.sin(Math.min(1.57d, look.bandLat[i2] + look.bandH[i2]))) * f3);
                this.paint.setColor(look.bandCol[i2]);
                canvas.drawRect(f - f3, fSin, f + f3, fSin2, this.paint);
            }
            boolean lobes = f3 > 16.0f * this.dp;
            boolean landy = body.ptype == Body.P_TERRAN || body.ptype == Body.P_OCEAN || body.ptype == Body.P_BIO;
            int shelf = look.hasWater && !look.allLand ? a(lighten(look.base), 90) : 0;
            if (lobes && landy && shelf != 0) { // all the shallows first, so they only show at sea
                for (int i3 = 0; i3 < look.n; i3++) {
                    if (look.kind[i3] == 0 && look.land[i3] && look.size[i3] > 0.06f) landMass(canvas, f, f2, f3, look.lon[i3] + f7, look.lat[i3], look.size[i3], look.aspect[i3], 0, i3, shelf);
                }
            }
            for (int i3 = 0; i3 < look.n; i3++) {
                if (look.kind[i3] == 0) {
                    if (lobes && landy && look.size[i3] > 0.06f) landMass(canvas, f, f2, f3, look.lon[i3] + f7, look.lat[i3], look.size[i3], look.aspect[i3], shelf != 0 && look.land[i3] ? (look.col[i3] | 0xFF000000) : look.col[i3], i3, 0);
                    else feature(canvas, f, f2, f3, look.lon[i3] + f7, look.lat[i3], look.size[i3], look.aspect[i3], look.col[i3]);
                }
            }
            if (look.caps != 0) iceCaps(canvas, look, f, f2, f3, f7, body.seed);
            if (look.hasWater && f3 > 10.0f * this.dp) { // the sun glinting off the sea
                float gx = f + f4 * f3 * 0.42f, gy = f2 + f5 * f3 * 0.42f, gr = f3 * 0.38f;
                this.paint.setShader(new RadialGradient(gx, gy, gr, new int[]{0x3CFFFFFF, 0x14FFFFFF, 0}, new float[]{0, 0.4f, 1}, Shader.TileMode.CLAMP));
                canvas.drawCircle(gx, gy, gr, this.paint);
                this.paint.setShader(null);
            }
            for (int i4 = 0; i4 < look.nc; i4++) { // clouds: puffy streaks drawn out along the winds
                float cl = look.clon[i4] + (1.35f * f7);
                if (lobes && landy) landMass(canvas, f, f2, f3, cl, look.clat[i4], look.csize[i4], look.caspect[i4] * 0.8f, look.ccol[i4], 100 + i4, 0);
                else feature(canvas, f, f2, f3, cl, look.clat[i4], look.csize[i4], look.caspect[i4], look.ccol[i4]);
            }
        } else if (f3 > 3.0f * this.dp) { // small on screen: just the biggest land, so the world still reads as itself
            int shown = 0;
            for (int i3 = 0; i3 < look.n && shown < 8; i3++) {
                if (look.kind[i3] == 0 && look.size[i3] > 0.25f) {
                    feature(canvas, f, f2, f3, look.lon[i3] + f7, look.lat[i3], look.size[i3], look.aspect[i3], look.col[i3]);
                    shown++;
                }
            }
        }
        this.paint.setShader(new RadialGradient(f + (f4 * f3 * 0.45f), f2 + (f5 * f3 * 0.45f), 1.55f * f3, new int[]{1442840575, 0, -1728053248, -436207616}, new float[]{0.0f, 0.35f, 0.75f, 1.0f}, Shader.TileMode.CLAMP));
        canvas.drawCircle(f, f2, f3, this.paint);
        this.paint.setShader(null);
        if (z) {
            float fSin3 = 0.75f + (0.25f * ((float) Math.sin((i * 0.05f) + (body.seed & 31))));
            for (int i5 = 0; i5 < look.n; i5++) {
                if (look.kind[i5] != 0) {
                    float f8 = look.lon[i5] + f7;
                    float f9 = look.lat[i5];
                    float fCos = (float) Math.cos(f9);
                    float fSin4 = ((float) Math.sin(f8)) * fCos;
                    float fSin5 = (float) Math.sin(f9);
                    float fCos2 = ((float) Math.cos(f8)) * fCos;
                    if (fCos2 > 0.03f) {
                        if (look.kind[i5] == 2 || look.kind[i5] == 3) {
                            float f10 = -((fSin4 * f4) + (fSin5 * f5));
                            if (f10 >= 0.15f) {
                                this.paint.setColor(a(look.col[i5], (int) ((look.kind[i5] == 3 ? 0.55f + (0.45f * ((float) Math.sin((i * 0.07f) + (i5 * 1.7f)))) : 1.0f) * 220.0f * Math.min(1.0f, f10 * 2.0f))));
                                canvas.drawCircle((fSin4 * f3) + f, (fSin5 * f3) + f2, Math.max(0.8f, look.size[i5] * f3), this.paint);
                            }
                        } else {
                            feature(canvas, f, f2, f3, f8, f9, look.size[i5], look.aspect[i5], a(look.col[i5], (int) (230.0f * fSin3)));
                        }
                    }
                }
            }
        }
        canvas.restore();
        // rim light on the sunward edge: the air (or bare limb) catching the light, fading round toward the night side
        if (f3 > 3.0f * this.dp) {
            int rim = look.atmo != 0 ? lighten(0xFF000000 | look.atmo) & 0xFFFFFF : 0xFFFFFF;
            int ra = look.atmo != 0 ? 0xB0 : 0x60;
            float rw = Math.max(1.0f, 0.05f * f3);
            this.paint.setStyle(Paint.Style.STROKE);
            this.paint.setStrokeWidth(rw);
            this.paint.setShader(new LinearGradient(f + f4 * f3, f2 + f5 * f3, f - f4 * f3 * 0.2f, f2 - f5 * f3 * 0.2f, new int[]{(ra << 24) | rim, ((ra / 3) << 24) | rim, 0}, new float[]{0, 0.45f, 1}, Shader.TileMode.CLAMP));
            canvas.drawCircle(f, f2, f3 - rw * 0.5f, this.paint);
            this.paint.setShader(null);
            this.paint.setStyle(Paint.Style.FILL);
        }
        if (body.rings) {
            drawRings(canvas, look, f, f2, f3, false);
        }
    }

    // =====================================================================================
    // sphere textures for 3D: the same Look as drawPlanet, painted onto an equirectangular map
    // =====================================================================================

    /**
     * Paints a body's surface onto equirectangular maps, w by h ARGB pixels (row 0 is the pole at the top of the 2D
     * disc, column 0 is longitude 0; the 3D globe turns by {@link #spinAngle}). albedo gets the surface: base colour,
     * bands, seas and continents with their shallows, ice caps and clouds. emissive (may be null) gets what glows on the
     * night side: city lights, glowing life and lava, black elsewhere. Stars are their colour on both maps. Pure
     * arithmetic, no Canvas: safe on any thread, as long as the body isn't being rebuilt at the same time.
     */
    void bakeSphereTextures(Body body, int[] albedo, int[] emissive, int w, int h) {
        bakeSphereTextures(body, albedo, null, emissive, w, h);
    }

    /** as above, but with clouds on their own transparent map (they turn faster than the ground) when clouds != null */
    void bakeSphereTextures(Body body, int[] albedo, int[] clouds, int[] emissive, int w, int h) {
        int n = w * h;
        if (emissive != null) java.util.Arrays.fill(emissive, 0, n, 0xFF000000);
        if (clouds != null) java.util.Arrays.fill(clouds, 0, n, 0);
        if (body.blackHole) {
            java.util.Arrays.fill(albedo, 0, n, 0xFF000000);
            return;
        }
        if (body.star) {
            java.util.Arrays.fill(albedo, 0, n, body.color | 0xFF000000);
            if (emissive != null) java.util.Arrays.fill(emissive, 0, n, body.color | 0xFF000000);
            return;
        }
        Look look = look(body);
        Sphere s = new Sphere(w, h);
        java.util.Arrays.fill(albedo, 0, n, look.base | 0xFF000000);
        for (int i = 0; i < look.nb; i++) s.band(albedo, look.bandLat[i], (float) Math.min(1.57, look.bandLat[i] + look.bandH[i]), look.bandCol[i]);
        boolean landy = body.ptype == Body.P_TERRAN || body.ptype == Body.P_OCEAN || body.ptype == Body.P_BIO;
        int shelf = look.hasWater && !look.allLand ? a(lighten(look.base), 90) : 0;
        if (landy && shelf != 0) {
            for (int i = 0; i < look.n; i++) {
                if (look.kind[i] == 0 && look.land[i] && look.size[i] > 0.06f) s.landMass(albedo, look.lon[i], look.lat[i], look.size[i], look.aspect[i], i, 0.025f, shelf);
            }
        }
        for (int i = 0; i < look.n; i++) {
            if (look.kind[i] != 0) continue;
            int col = landy && shelf != 0 && look.land[i] ? (look.col[i] | 0xFF000000) : look.col[i];
            if (landy && look.size[i] > 0.06f) s.landMass(albedo, look.lon[i], look.lat[i], look.size[i], look.aspect[i], i, 0, col);
            else s.ellipse(albedo, look.lon[i], look.lat[i], look.size[i], look.size[i] * look.aspect[i], col);
        }
        if (look.caps != 0) s.caps(albedo, look.capLat, body.seed, look.caps);
        int[] cl = clouds != null ? clouds : albedo;
        for (int i = 0; i < look.nc; i++) {
            if (landy) s.landMass(cl, look.clon[i], look.clat[i], look.csize[i], look.caspect[i] * 0.8f, 100 + i, 0, look.ccol[i]);
            else s.ellipse(cl, look.clon[i], look.clat[i], look.csize[i], look.csize[i] * look.caspect[i], look.ccol[i]);
        }
        if (emissive != null) {
            for (int i = 0; i < look.n; i++) {
                int k = look.kind[i];
                if (k == 0) continue;
                if (k == K_CITY || k == K_BIO) s.ellipse(emissive, look.lon[i], look.lat[i], look.size[i], look.size[i], a(look.col[i], 220));
                else s.ellipse(emissive, look.lon[i], look.lat[i], look.size[i], look.size[i] * look.aspect[i], a(look.col[i], 230));
            }
        }
    }

    /** how far the body has turned (radians), by the same game clock as the 2D view */
    double spinAngle(Body body) {
        return (spinT * body.spin) % (Math.PI * 2000.0d);
    }

    /** the glow of the air round the disc (RGB, 0: none) */
    int atmosphereColor(Body body) {
        return body.star ? 0 : look(body).atmo;
    }

    /** ring colour (ARGB) and their tilt across the view (degrees) */
    int ringColor(Body body) {
        return look(body).ringCol | 0xFF000000;
    }

    float ringTilt(Body body) {
        return look(body).tilt;
    }

    private static int over(int dst, int src) {
        int sa = src >>> 24;
        if (sa == 0) return dst;
        if (sa == 255) return src;
        int da = dst >>> 24;
        int oa = sa + da * (255 - sa) / 255;
        if (oa == 0) return 0;
        int r = (((src >> 16) & 255) * sa + ((dst >> 16) & 255) * da * (255 - sa) / 255) / oa;
        int g = (((src >> 8) & 255) * sa + ((dst >> 8) & 255) * da * (255 - sa) / 255) / oa;
        int b = ((src & 255) * sa + (dst & 255) * da * (255 - sa) / 255) / oa;
        return (oa << 24) | (r << 16) | (g << 8) | b;
    }

    /** an equirectangular map's grid: latitude runs from -pi/2 (row 0, the top of the 2D disc) to pi/2 */
    private static final class Sphere {
        final int w, h;
        final float[] sLat, cLat, sLon, cLon;

        Sphere(int w, int h) {
            this.w = w;
            this.h = h;
            sLat = new float[h];
            cLat = new float[h];
            sLon = new float[w];
            cLon = new float[w];
            for (int y = 0; y < h; y++) {
                double lat = -Math.PI / 2 + (y + 0.5) * Math.PI / h;
                sLat[y] = (float) Math.sin(lat);
                cLat[y] = (float) Math.cos(lat);
            }
            for (int x = 0; x < w; x++) {
                double lon = (x + 0.5) * 2 * Math.PI / w;
                sLon[x] = (float) Math.sin(lon);
                cLon[x] = (float) Math.cos(lon);
            }
        }

        int row(double lat) {
            return (int) Math.floor((lat + Math.PI / 2) / Math.PI * h);
        }

        void band(int[] px, float lat0, float lat1, int col) {
            int y0 = Math.max(0, row(lat0)), y1 = Math.min(h - 1, row(lat1));
            for (int y = y0; y <= y1; y++) for (int x = 0; x < w; x++) px[y * w + x] = over(px[y * w + x], col);
        }

        /** a patch of the sphere ew by ns radii across, centred at (lon, lat): the shape the 2D view draws face-on */
        void ellipse(int[] px, float lon, float lat, float ew, float ns, int col) {
            if (ew <= 0 || ns <= 0 || (col >>> 24) == 0) return;
            float cl = (float) Math.cos(lat), sl = (float) Math.sin(lat), co = (float) Math.cos(lon), so = (float) Math.sin(lon);
            float cx = so * cl, cy = sl, cz = co * cl;          // centre
            float ex = co, ez = -so;                            // east
            float nx = -so * sl, ny = cl, nz = -co * sl;        // toward +lat
            float reach = Math.max(ew, ns);
            double ang = reach >= 1 ? Math.PI / 2 : Math.asin(reach);
            int y0 = Math.max(0, row(lat - ang) - 1), y1 = Math.min(h - 1, row(lat + ang) + 1);
            float iw = 1f / ew, ih = 1f / ns;
            for (int y = y0; y <= y1; y++) {
                float pcl = cLat[y], psl = sLat[y];
                for (int x = 0; x < w; x++) {
                    float pxx = sLon[x] * pcl, pzz = cLon[x] * pcl;
                    if (pxx * cx + psl * cy + pzz * cz <= 0) continue; // the far side
                    float u = (pxx * ex + pzz * ez) * iw, v = (pxx * nx + psl * ny + pzz * nz) * ih;
                    if (u * u + v * v <= 1f) px[y * w + x] = over(px[y * w + x], col);
                }
            }
        }

        /** a continent: the same main mass and lobes as the 2D landMass, filled once. grow: a margin (the shallows) */
        void landMass(int[] px, float lon, float lat, float size, float aspect, int idx, float grow, int col) {
            if ((col >>> 24) == 0) return;
            float clat = Math.max(0.2f, (float) Math.cos(lat));
            int nLobe = 6;
            float[] lo = new float[nLobe], la = new float[nLobe], lw = new float[nLobe], lh = new float[nLobe];
            for (int k = 0; k < nLobe; k++) {
                float o = lon, a = lat, ww = size, hh = size * aspect;
                if (k > 0) {
                    float th = hash(idx, k) * 6.2832f, dd = size * (0.45f + 0.35f * hash(idx, k + 10));
                    float sc = 0.32f + 0.38f * hash(idx, k + 20);
                    o = lon + (float) Math.cos(th) * dd / clat;
                    a = lat + (float) Math.sin(th) * dd * aspect;
                    ww = size * sc;
                    hh = size * sc * (0.7f + 0.6f * hash(idx, k + 30)) * aspect;
                } else {
                    ww *= 0.82f;
                    hh *= 0.82f;
                }
                lo[k] = o;
                la[k] = a;
                lw[k] = ww + grow;
                lh[k] = hh + grow;
            }
            // union of the lobes: mark, then paint each pixel once so overlaps don't darken
            boolean[] in = new boolean[w * h];
            int yMin = h, yMax = -1;
            for (int k = 0; k < nLobe; k++) {
                float cl = (float) Math.cos(la[k]), sl = (float) Math.sin(la[k]), co = (float) Math.cos(lo[k]), so = (float) Math.sin(lo[k]);
                float cx = so * cl, cy = sl, cz = co * cl, ex = co, ez = -so, nx = -so * sl, ny = cl, nz = -co * sl;
                float reach = Math.max(lw[k], lh[k]);
                double ang = reach >= 1 ? Math.PI / 2 : Math.asin(reach);
                int y0 = Math.max(0, row(la[k] - ang) - 1), y1 = Math.min(h - 1, row(la[k] + ang) + 1);
                float iw = 1f / lw[k], ih = 1f / lh[k];
                for (int y = y0; y <= y1; y++) {
                    float pcl = cLat[y], psl = sLat[y];
                    for (int x = 0; x < w; x++) {
                        float pxx = sLon[x] * pcl, pzz = cLon[x] * pcl;
                        if (pxx * cx + psl * cy + pzz * cz <= 0) continue;
                        float u = (pxx * ex + pzz * ez) * iw, v = (pxx * nx + psl * ny + pzz * nz) * ih;
                        if (u * u + v * v <= 1f) {
                            in[y * w + x] = true;
                            if (y < yMin) yMin = y;
                            if (y > yMax) yMax = y;
                        }
                    }
                }
            }
            for (int y = yMin; y <= yMax; y++) for (int x = 0; x < w; x++) if (in[y * w + x]) px[y * w + x] = over(px[y * w + x], col);
        }

        /** polar ice with the same ragged edge as the 2D caps, fixed to the ground */
        void caps(int[] px, float capLat, long seed, int col) {
            for (int pole = -1; pole <= 1; pole += 2) {
                int sd = (int) (seed & 0xFFFF) + (pole > 0 ? 7 : 0);
                for (int x = 0; x < w; x++) {
                    double lonW = (x + 0.5) * 2 * Math.PI / w;
                    float rag = 0.06f * (float) Math.sin(lonW * 3 + sd) + 0.04f * (float) Math.sin(lonW * 7 + sd * 0.37f) + 0.02f * (float) Math.sin(lonW * 13 + sd * 1.3f);
                    float edge = capLat + rag;
                    for (int y = 0; y < h; y++) {
                        double lat = -Math.PI / 2 + (y + 0.5) * Math.PI / h;
                        if (pole * lat >= edge) px[y * w + x] = over(px[y * w + x], col);
                    }
                }
            }
        }
    }

    private static void markLand(Look look, int ptype) {
        switch (ptype) {
            case Body.P_OCEAN: // islands: green ones are land, sandy ones bare rock
                look.hasWater = true;
                for (int i = 0; i < look.n; i++) {
                    look.land[i] = look.kind[i] == 0 && (look.col[i] == -11564482 || look.col[i] == -3624838);
                    look.rock[i] = look.land[i] && look.col[i] == -3624838;
                }
                break;
            case Body.P_TERRAN: { // continents: the brown and tan highlands are rock
                look.hasWater = true;
                int[] cont = {-12681926, -11564482, -9532859, -7704504, -4875678, -13669836};
                for (int i = 0; i < look.n; i++) {
                    if (look.kind[i] != 0) continue;
                    for (int c : cont) if (look.col[i] == c) look.land[i] = true;
                    look.rock[i] = look.land[i] && (look.col[i] == -7704504 || look.col[i] == -4875678);
                }
                break;
            }
            case Body.P_BIO: // the big patches are land, the dark base between them is sea; mineral ranges are rock
                look.hasWater = true;
                for (int i = 0; i < look.n && i < 26; i++) look.land[i] = look.kind[i] == 0;
                for (int i = 26; i < look.n; i++) if (look.rock[i]) look.land[i] = true;
                break;
            case Body.P_DESERT: // sand, with dark rocky ground among the dunes
                look.allLand = true;
                look.bare = Civ.Z_LAND;
                for (int i = 0; i < look.n && i < 14; i++) {
                    look.land[i] = true;
                    look.rock[i] = (i & 1) == 1;
                }
                break;
            default:
                look.allLand = true;
                look.bare = Civ.Z_ROCK;
        }
    }

    /** the zone (Civ.Z_OCEAN / Z_LAND / Z_ROCK) at a point of the surface: the topmost land feature there decides */
    int zoneAt(Body body, float lon, float lat) {
        return zoneAt(look(body), lon, lat);
    }

    private static int zoneAt(Look look, float lon, float lat) {
        double sl = Math.sin(lat), cl = Math.cos(lat);
        for (int i = look.n - 1; i >= 0; i--) {
            if (!look.land[i]) continue;
            double cosd = sl * Math.sin(look.lat[i]) + cl * Math.cos(look.lat[i]) * Math.cos(lon - look.lon[i]);
            if (cosd > Math.cos(look.size[i] * 0.8f)) return look.rock[i] ? Civ.Z_ROCK : Civ.Z_LAND;
        }
        return look.allLand ? look.bare : Civ.Z_OCEAN;
    }

    /** is the point (lon, lat) on the body's surface land? */
    boolean isLand(Body body, float lon, float lat) {
        Look look = look(body);
        if (look.allLand) return true;
        return zoneAt(look, lon, lat) != Civ.Z_OCEAN;
    }

    /**
     * Shares of the surface that are ocean, land and rock, measured on the drawn surface (area-weighted samples).
     * Ice worlds hide a sea under their shell; toxic worlds are given a fixed split; gas worlds have no surface.
     */
    double[] zones(Body body) {
        double[] z = new double[Civ.NZONE];
        int t = body.ptype;
        if (t == Body.P_GAS || t == Body.P_ICEGIANT) return z;
        if (t == Body.P_ICE) { z[Civ.Z_OCEAN] = 0.35; z[Civ.Z_ROCK] = 0.65; return z; }
        if (t == Body.P_TOXIC) { z[Civ.Z_LAND] = 0.4; z[Civ.Z_ROCK] = 0.6; return z; }
        Look look = look(body);
        double tot = 0;
        final int NLAT = 36, NLON = 72;
        for (int a = 0; a < NLAT; a++) {
            float lat = (float) (-Math.PI / 2 + (a + 0.5) * Math.PI / NLAT);
            double w = Math.cos(lat);
            for (int b = 0; b < NLON; b++) {
                float lon = (float) ((b + 0.5) * 2 * Math.PI / NLON);
                z[zoneAt(look, lon, lat)] += w;
                tot += w;
            }
        }
        for (int i = 0; i < z.length; i++) z[i] /= tot;
        return z;
    }

    boolean hasWater(Body body) {
        return look(body).hasWater;
    }

    private Look look(Body body) {
        if (!(body.look instanceof Look)) body.look = build(body);
        return (Look) body.look;
    }

    /**
     * Sets pm to map the unit circle onto a patch of the sphere, seen face-on: the patch is w (east-west) by h
     * (north-south), in radii, centred at (lon, lat). Returns how far it faces us (1 centre of the disc, 0 on the limb).
     */
    private float patch(float cx, float cy, float R, float lon, float lat, float w, float h) {
        float cl = (float) Math.cos(lat), sl = (float) Math.sin(lat), so = (float) Math.sin(lon), co = (float) Math.cos(lon);
        float depth = co * cl;
        pv[0] = co * w * R;
        pv[1] = -so * sl * h * R;
        pv[2] = cx + so * cl * R;
        pv[3] = 0;
        pv[4] = cl * h * R;
        pv[5] = cy + sl * R;
        pv[6] = 0;
        pv[7] = 0;
        pv[8] = 1;
        pm.setValues(pv);
        return depth;
    }

    /** one feature on the sphere, foreshortened toward the limb, fading out as it turns away */
    private void feature(Canvas canvas, float f, float f2, float f3, float f4, float f5, float f6, float f7, int i) {
        float depth = patch(f, f2, f3, f4, f5, f6, f6 * f7);
        if (depth < 0.02f) return;
        float fade = Math.min(1f, (depth - 0.02f) / 0.12f);
        this.paint.setColor(fade >= 1f ? i : a(i, (int) ((i >>> 24) * fade)));
        canvas.save();
        canvas.concat(pm);
        canvas.drawCircle(0, 0, 1, this.paint);
        canvas.restore();
    }

    private static float hash(int i, int k) {
        double x = Math.sin(i * 12.9898 + k * 78.233) * 43758.5453;
        return (float) (x - Math.floor(x));
    }

    /** a continent: a main mass with a few lobes and bays, filled once so the overlaps don't show */
    private void landMass(Canvas canvas, float cx, float cy, float R, float lon, float lat, float size, float aspect, int col, int idx, int shelf) {
        lobePath.reset();
        lobePath.setFillType(Path.FillType.WINDING);
        float best = -1;
        float cl = Math.max(0.2f, (float) Math.cos(lat));
        for (int k = 0; k < 6; k++) {
            float lo = lon, la = lat, w = size, h = size * aspect;
            if (k > 0) {
                float th = hash(idx, k) * 6.2832f, dd = size * (0.45f + 0.35f * hash(idx, k + 10));
                float sc = 0.32f + 0.38f * hash(idx, k + 20);
                lo = lon + (float) Math.cos(th) * dd / cl;
                la = lat + (float) Math.sin(th) * dd * aspect;
                w = size * sc;
                h = size * sc * (0.7f + 0.6f * hash(idx, k + 30)) * aspect;
            } else {
                w *= 0.82f;
                h *= 0.82f;
            }
            float depth = patch(cx, cy, R, lo, la, w, h);
            if (depth < 0.02f) continue;
            best = Math.max(best, depth);
            lobeOne.reset();
            lobeOne.addCircle(0, 0, 1, Path.Direction.CW);
            lobeOne.transform(pm);
            lobePath.addPath(lobeOne);
        }
        if (best < 0) return;
        float fade = Math.min(1f, (best - 0.02f) / 0.12f);
        if (shelf != 0) { // shallow seas around the coast: a pale band, the land drawn over its inner half
            this.paint.setStyle(Paint.Style.STROKE);
            this.paint.setStrokeJoin(Paint.Join.ROUND);
            this.paint.setStrokeWidth(R * 0.05f);
            this.paint.setColor(a(shelf, (int) ((shelf >>> 24) * fade)));
            canvas.drawPath(lobePath, this.paint);
            this.paint.setStyle(Paint.Style.FILL);
            return;
        }
        this.paint.setColor(fade >= 1f ? col : a(col, (int) ((col >>> 24) * fade)));
        canvas.drawPath(lobePath, this.paint);
    }

    /** polar ice: the planet's axis lies across the view, so each cap is a ragged band along the top or bottom of the disc */
    private void iceCaps(Canvas canvas, Look look, float cx, float cy, float R, float spin, long seed) {
        for (int pole = -1; pole <= 1; pole += 2) {
            capPath.reset();
            int N = 28;
            boolean started = false;
            for (int k = 0; k <= N; k++) {
                float lonV = -1.5708f + 3.1416f * k / N; // across the visible half
                float lonW = lonV - spin;                // on the world, so the ragged edge turns with it
                int sd = (int) (seed & 0xFFFF) + (pole > 0 ? 7 : 0);
                float rag = 0.06f * (float) Math.sin(lonW * 3 + sd) + 0.04f * (float) Math.sin(lonW * 7 + sd * 0.37f) + 0.02f * (float) Math.sin(lonW * 13 + sd * 1.3f);
                float edge = look.capLat + rag;
                float x = cx + (float) (Math.sin(lonV) * Math.cos(edge)) * R;
                float y = cy + pole * (float) Math.sin(edge) * R;
                if (!started) {
                    capPath.moveTo(x, y);
                    started = true;
                } else capPath.lineTo(x, y);
            }
            capPath.lineTo(cx + R, cy + pole * R * 1.05f);
            capPath.lineTo(cx - R, cy + pole * R * 1.05f);
            capPath.close();
            this.paint.setColor(look.caps);
            canvas.drawPath(capPath, this.paint);
        }
    }

    private void drawRings(Canvas canvas, Look look, float f, float f2, float f3, boolean z) {
        canvas.save();
        canvas.rotate(look.tilt, f, f2);
        this.paint.setStyle(Paint.Style.STROKE);
        float[] fArr = {2.25f, 1.9f, 1.58f};
        float[] fArr2 = {0.2f, 0.24f, 0.1f};
        int[] iArr = {112, 153, 80};
        int i = 0;
        while (true) {
            int i2 = i;
            if (i2 < 3) {
                float f4 = f3 * fArr[i2];
                this.paint.setStrokeWidth(Math.max(1.0f, fArr2[i2] * f3));
                this.paint.setColor(a(i2 == 1 ? look.ringCol : darkenTo(look.ringCol, 0.85f), iArr[i2]));
                this.rect.set(f - f4, f2 - (0.3f * f4), f + f4, (f4 * 0.3f) + f2);
                canvas.drawArc(this.rect, z ? 180.0f : 0.0f, 180.0f, false, this.paint);
                i = i2 + 1;
            } else {
                this.paint.setStyle(Paint.Style.FILL);
                canvas.restore();
                return;
            }
        }
    }

    void drawCometTail(Canvas canvas, Body body, float f, float f2, float f3, float f4, float f5, double d, float f6, float f7) {
        float f8;
        float f9;
        float fMin = (float) Math.min(170.0f * this.dp, Math.sqrt(d) * 55.0d * ((double) this.dp));
        if (body.impactor == 1) fMin = Math.max(fMin, (body.m >= 0.2 ? 48 : 30) * this.dp); // a visitor's tail: long enough to see from afar
        this.paint.setStyle(Paint.Style.FILL);
        float f10 = (3.0f * f3) + (5.0f * this.dp);
        this.paint.setShader(new RadialGradient(f, f2, f10, new int[]{-1865422593, 818931967, 0}, new float[]{0.0f, 0.4f, 1.0f}, Shader.TileMode.CLAMP));
        canvas.drawCircle(f, f2, f10, this.paint);
        this.paint.setShader(null);
        if (fMin >= 4.0f * this.dp) {
            float f11 = -f4;
            float f12 = -f5;
            float fHypot = (float) Math.hypot(f6, f7);
            if (fHypot > 1.0E-4f) {
                float f13 = (0.72f * f11) - ((f6 / fHypot) * 0.4f);
                float f14 = (0.72f * f12) - ((f7 / fHypot) * 0.4f);
                float fHypot2 = (float) Math.hypot(f13, f14);
                f9 = f13 / fHypot2;
                f8 = f14 / fHypot2;
            } else {
                f8 = f12;
                f9 = f11;
            }
            tail(canvas, f, f2, f9, f8, fMin * 0.75f, f3 + (2.0f * this.dp), fMin * 0.2f, 16773328, 128);
            tail(canvas, f, f2, f11, f12, fMin, (0.6f * f3) + (1.0f * this.dp), fMin * 0.07f, 9423103, 176);
        }
    }

    private void tail(Canvas canvas, float f, float f2, float f3, float f4, float f5, float f6, float f7, int i, int i2) {
        float f8 = -f4;
        this.path.reset();
        this.path.moveTo((f8 * f6) + f, (f3 * f6) + f2);
        this.path.lineTo((f3 * f5) + f + (f8 * f7), (f4 * f5) + f2 + (f3 * f7));
        this.path.lineTo(((f3 * f5) + f) - (f8 * f7), ((f4 * f5) + f2) - (f3 * f7));
        this.path.lineTo(f - (f8 * f6), f2 - (f3 * f6));
        this.path.close();
        this.paint.setShader(new LinearGradient(f, f2, f + (f3 * f5), f2 + (f4 * f5), a(i, i2), a(i, 0), Shader.TileMode.CLAMP));
        canvas.drawPath(this.path, this.paint);
        this.paint.setShader(null);
    }

    void drawStar(Canvas canvas, Body body, float f, float f2, float f3, int i) {
        int i2;
        if (!body.blackHole) {
            if (body.stype != 1) {
                if (body.stype != 2) {
                    drawMainStar(canvas, body, f, f2, f3, i);
                    return;
                }
                drawNeutronStar(canvas, body, f, f2, f3, i);
                return;
            }
            drawWhiteDwarf(canvas, body, f, f2, f3, i);
            return;
        }
        drawBlackHole(canvas, f, f2, f3, i);
    }

    /** an ordinary star: glow, corona streamers, prominences rooted under the limb, then the disc with granulation, faculae,
     *  spots and a darkened limb, and a thin bright rim. R is the radius on screen */
    private static int mix(int a, int b, float t) {
        int r = (int) (((a >> 16) & 255) * (1 - t) + ((b >> 16) & 255) * t), g = (int) (((a >> 8) & 255) * (1 - t) + ((b >> 8) & 255) * t), bl = (int) ((a & 255) * (1 - t) + (b & 255) * t);
        return (r << 16) | (g << 8) | bl;
    }

    /** four long and four short needles of light that taper and fade to nothing */
    private void needles(Canvas c, float x, float y, float len, float w, int alpha, int col) {
        Paint p = this.paint;
        p.setStyle(Paint.Style.FILL);
        for (int k = 0; k < 8; k++) {
            boolean main = k < 4;
            double ang = (main ? k * Math.PI / 2 : (k - 4) * Math.PI / 2 + Math.PI / 4) + 0.06;
            float L = main ? len : len * 0.45f, W = main ? w : w * 0.65f;
            float ca = (float) Math.cos(ang), sa = (float) Math.sin(ang);
            float tx = x + ca * L, ty = y + sa * L;
            path.reset();
            path.moveTo(x - sa * W, y + ca * W);
            path.lineTo(tx, ty);
            path.lineTo(x + sa * W, y - ca * W);
            path.close();
            int a0 = main ? alpha : alpha / 2;
            p.setShader(new LinearGradient(x, y, tx, ty, new int[]{(a0 << 24) | 0xFFFFFF, ((a0 / 2) << 24) | col, col & 0xFFFFFF}, new float[]{0, 0.3f, 1}, Shader.TileMode.CLAMP));
            c.drawPath(path, p);
        }
        p.setShader(null);
    }

    private void drawMainStar(Canvas c, Body body, float x, float y, float R, int frame) {
        Paint p = this.paint;
        float dp = this.dp;
        int col = body.color & 0xFFFFFF;
        int seed = (int) body.seed;
        float t = frame;
        boolean red = body.m < 3500.0d, giant = body.m >= 40000.0d;
        float pulse = 1f + 0.035f * (float) Math.sin(t * 0.04 + (seed & 63));
        // how much of the view the star fills: lens effects that suit a bright point fade away as it grows
        float near = Math.max(0f, Math.min(1f, (R - 20 * dp) / (70 * dp)));
        p.setAlpha(255);
        p.setStyle(Paint.Style.FILL);
        float gR = (giant ? 8 : 7) * R * pulse;
        float gk = 1 - 0.5f * near;
        p.setShader(new RadialGradient(x, y, gR, new int[]{((int) (0x66 * gk) << 24) | col, ((int) (0x24 * gk) << 24) | col, ((int) (0x0A * gk) << 24) | col, 0}, new float[]{0.1f, 0.25f, 0.5f, 1.0f}, Shader.TileMode.CLAMP));
        c.drawCircle(x, y, gR, p);
        p.setShader(null);
        if (R > 2 * dp) {
            // corona streamers: tapering, fading outward, slowly turning
            int n = giant ? 14 : 10;
            float base = 0.0015f * t + (seed & 255) * 0.0245f;
            for (int i = 0; i < n; i++) {
                float a = 0.12f * (float) Math.sin(t * 0.008 + i) + i * (float) (Math.PI * 2 / n) + base;
                float len = (2.0f + 1.6f * (0.5f + 0.5f * (float) Math.sin(t * 0.011 + i * 1.7))) * R * pulse;
                float w = (i % 2 == 0 ? 0.2f : 0.12f) * R;
                float ca = (float) Math.cos(a), sa = (float) Math.sin(a);
                float bx = x + ca * R * 0.8f, by = y + sa * R * 0.8f, tx = x + ca * len, ty = y + sa * len;
                int a0 = (int) ((i % 2 == 0 ? 0x34 : 0x24) * (1 - near));
                if (a0 <= 0) continue;
                path.reset();
                path.moveTo(bx - sa * w * 0.5f, by + ca * w * 0.5f);
                path.lineTo(tx, ty);
                path.lineTo(bx + sa * w * 0.5f, by - ca * w * 0.5f);
                path.close();
                p.setShader(new LinearGradient(bx, by, tx, ty, (a0 << 24) | col, col, Shader.TileMode.CLAMP));
                c.drawPath(path, p);
            }
            p.setShader(null);
            // diffraction spikes: a lens effect for a bright point, gone once the star fills the view
            float spike = 1f - near;
            if (spike > 0.02f) { // four slim needles that taper and fade to nothing, the long pair and a faint short pair
                for (int k = 0; k < 8; k++) {
                    boolean main = k < 4;
                    double ang = (main ? k * Math.PI / 2 : (k - 4) * Math.PI / 2 + Math.PI / 4) + 0.06;
                    float len = (main ? 3.4f : 1.5f) * R * pulse, w = (main ? 0.075f : 0.05f) * R;
                    float ca = (float) Math.cos(ang), sa = (float) Math.sin(ang);
                    float tx = x + ca * len, ty = y + sa * len;
                    path.reset();
                    path.moveTo(x - sa * w, y + ca * w);
                    path.lineTo(tx, ty);
                    path.lineTo(x + sa * w, y - ca * w);
                    path.close();
                    int a0 = (int) ((main ? 0x80 : 0x40) * spike);
                    p.setShader(new LinearGradient(x, y, tx, ty, new int[]{(a0 << 24) | 0xFFFFFF, ((a0 / 2) << 24) | col, col}, new float[]{0, 0.3f, 1}, Shader.TileMode.CLAMP));
                    c.drawPath(path, p);
                }
                p.setShader(null);
            }
        }
        if (R > 22 * dp) {
            // prominences: arches of glowing gas, rooted under the disc, fading out toward the crest
            Random rnd = new Random(seed);
            int hot = (body.color & 255) > 208 ? lighten(body.color) & 0xFFFFFF : mix(0xFF6A3A, col, 0.35f);
            int n = red ? 9 : 6;
            for (int i = 0; i < n; i++) {
                float a = 8.0E-4f * t + rnd.nextFloat() * 6.283f;
                float life = (float) Math.sin(((red ? 0.012f : 0.006f) + rnd.nextFloat() * 0.01f) * t + rnd.nextFloat() * 6.283f);
                float size = red ? 0.16f + 0.2f * rnd.nextFloat() : 0.1f + 0.14f * rnd.nextFloat();
                float tw = rnd.nextFloat() - 0.5f; // drawn every time, so the other loops keep their shapes
                if (life < 0.1f) continue;
                float h = size * R * (0.55f + 0.4f * life), half = size * 0.55f + 0.03f;
                float twist = tw * 0.6f * h;
                float na = (float) Math.cos(a), nb = (float) Math.sin(a); // outward
                float ta = -nb, tb = na;                                  // along the limb
                float rin = R * 0.97f;
                float f1x = x + (float) Math.cos(a - half) * rin, f1y = y + (float) Math.sin(a - half) * rin;
                float f2x = x + (float) Math.cos(a + half) * rin, f2y = y + (float) Math.sin(a + half) * rin;
                float wft = R * half * 0.35f; // how wide each foot is
                // a filled arch: outer curve over the top, inner curve back, so it is thick at the feet and thin at the crest
                path.reset();
                path.moveTo(f1x - ta * wft, f1y - tb * wft);
                path.quadTo(x + na * (R + 2.0f * h) + ta * twist, y + nb * (R + 2.0f * h) + tb * twist, f2x + ta * wft, f2y + tb * wft);
                path.lineTo(f2x - ta * wft * 0.2f, f2y - tb * wft * 0.2f);
                path.quadTo(x + na * (R + 1.35f * h) + ta * twist, y + nb * (R + 1.35f * h) + tb * twist, f1x + ta * wft * 0.2f, f1y + tb * wft * 0.2f);
                path.close();
                float top = R + 1.15f * h;
                p.setStyle(Paint.Style.FILL);
                p.setShader(new RadialGradient(x, y, top, new int[]{((int) (150 * life) << 24) | hot, ((int) (150 * life) << 24) | hot, ((int) (45 * life) << 24) | hot, 0},
                        new float[]{0f, R / top, (R + 0.4f * h) / top, 1f}, Shader.TileMode.CLAMP));
                // a soft halo first, so the edges glow instead of cutting out
                p.setStyle(Paint.Style.STROKE);
                p.setStrokeJoin(Paint.Join.ROUND);
                p.setStrokeWidth(Math.max(2f, 0.05f * R));
                p.setAlpha(80);
                c.drawPath(path, p);
                p.setStrokeWidth(Math.max(1.5f, 0.022f * R));
                p.setAlpha(130);
                c.drawPath(path, p);
                p.setAlpha(255);
                p.setStyle(Paint.Style.FILL);
                c.drawPath(path, p);
                p.setShader(null);
            }
            p.setStrokeCap(Paint.Cap.BUTT);
            p.setStyle(Paint.Style.FILL);
        }
        // the disc, opaque
        p.setAlpha(255);
        p.setShader(new RadialGradient(x, y, R, new int[]{-1, lighten(body.color), body.color, darkenTo(body.color, 0.62f)}, new float[]{0.0f, 0.3f, 0.8f, 1.0f}, Shader.TileMode.CLAMP));
        c.drawCircle(x, y, R, p);
        p.setShader(null);
        if (R > 9 * dp) {
            c.save();
            clip.reset();
            clip.addCircle(x, y, R, Path.Direction.CW);
            c.clipPath(clip);
            Random rnd = new Random(seed * 7L + 1);
            float spin = t * 0.0025f;
            // granulation: a boil of small bright cells and dark lanes, flattened toward the limb
            int cells = R > 60 * dp ? 110 : 60;
            for (int i = 0; i < cells; i++) {
                float lon = rnd.nextFloat() * 6.283f + spin, lat = (rnd.nextFloat() * 2 - 1) * 1.3f;
                float cl = (float) Math.cos(lat), depth = cl * (float) Math.cos(lon);
                float sz = (0.025f + rnd.nextFloat() * 0.035f) * R;
                if (depth < 0.08f) continue;
                float sx = x + (float) Math.sin(lon) * cl * R, sy = y + (float) Math.sin(lat) * R;
                float boil = 0.5f + 0.5f * (float) Math.sin(t * 0.03f + i * 2.1f);
                float w = sz * (0.35f + 0.65f * depth);
                rect.set(sx - w, sy - sz, sx + w, sy + sz);
                p.setColor((i & 1) == 0 ? ((int) (14 * boil * depth) << 24) | 0xFFFFFF : ((int) (11 * boil * depth) << 24));
                c.drawOval(rect, p);
            }
            // faculae: bright patches near the limb
            for (int i = 0; i < 8; i++) {
                float lon = rnd.nextFloat() * 6.283f + spin, lat = (rnd.nextFloat() * 2 - 1) * 1.0f;
                float cl = (float) Math.cos(lat), depth = cl * (float) Math.cos(lon);
                if (depth < 0.05f || depth > 0.5f) continue;
                float sx = x + (float) Math.sin(lon) * cl * R, sy = y + (float) Math.sin(lat) * R;
                float sz = (0.06f + 0.06f * rnd.nextFloat()) * R;
                p.setColor(((int) (40 * (1 - depth)) << 24) | 0xFFFFFF);
                rect.set(sx - sz * depth * 1.4f, sy - sz, sx + sz * depth * 1.4f, sy + sz);
                c.drawOval(rect, p);
            }
            // spots: dark umbra in a lighter penumbra, foreshortened toward the limb
            int spots = R < 30 * dp ? 0 : red ? 4 : giant ? 0 : 2;
            for (int i = 0; i < spots; i++) {
                float lon = rnd.nextFloat() * 6.283f + spin, lat = (rnd.nextFloat() * 2 - 1) * 0.6f;
                float cl = (float) Math.cos(lat), depth = cl * (float) Math.cos(lon);
                if (depth < 0.1f) continue;
                float sx = x + (float) Math.sin(lon) * cl * R, sy = y + (float) Math.sin(lat) * R;
                float sz = (depth * 0.6f + 0.4f) * 0.07f * R, sq = 0.3f + 0.7f * depth;
                p.setColor(0x50402010);
                rect.set(sx - 1.9f * sz * sq, sy - 1.9f * sz, sx + 1.9f * sz * sq, sy + 1.9f * sz);
                c.drawOval(rect, p);
                p.setColor(0xA0200C04);
                rect.set(sx - sz * sq, sy - sz, sx + sz * sq, sy + sz);
                c.drawOval(rect, p);
            }
            // limb darkening
            p.setShader(new RadialGradient(x, y, R, new int[]{0, 0, 0x80000000 | (darkenTo(body.color, 0.35f) & 0xFFFFFF)}, new float[]{0.0f, 0.62f, 1.0f}, Shader.TileMode.CLAMP));
            c.drawCircle(x, y, R, p);
            p.setShader(null);
            c.restore();
        }
        if (R > 6 * dp) { // a thin bright rim of corona hugging the limb
            float cr = R * 1.12f;
            p.setShader(new RadialGradient(x, y, cr, new int[]{0, 0, 0x48000000 | col, 0x14000000 | col, 0}, new float[]{0f, R / cr - 0.01f, R / cr, R / cr + 0.04f, 1f}, Shader.TileMode.CLAMP));
            c.drawCircle(x, y, cr, p);
            p.setShader(null);
        }
    }

    private void drawWhiteDwarf(Canvas canvas, Body body, float f, float f2, float f3, int i) {
        float fMax = Math.max(f3, 2.5f * this.dp);
        float fMax2 = Math.max(14.0f * fMax, 26.0f * this.dp) * (1.0f + (0.05f * ((float) Math.sin(((double) i) * 0.06d))));
        this.paint.setStyle(Paint.Style.FILL);
        this.paint.setShader(new RadialGradient(f, f2, fMax2, new int[]{-520093697, 1624828159, 413188351, 0}, new float[]{0.0f, 0.1f, 0.35f, 1.0f}, Shader.TileMode.CLAMP));
        canvas.drawCircle(f, f2, fMax2, this.paint);
        this.paint.setShader(null);
        float f4 = fMax2 * 0.9f;
        needles(canvas, f, f2, f4, Math.max(1.0f, 0.2f * fMax), 0x70, 0xD8E8FF);
        this.paint.setStyle(Paint.Style.FILL);
        this.paint.setColor(-1);
        canvas.drawCircle(f, f2, fMax, this.paint);
    }

    private void drawNeutronStar(Canvas canvas, Body body, float f, float f2, float f3, int i) {
        float fMax = Math.max(f3, 2.5f * this.dp);
        float f4 = (i * 0.12f) + ((body.seed & 63) * 0.1f);
        this.paint.setStyle(Paint.Style.FILL);
        float fMax2 = Math.max(10.0f * fMax, 22.0f * this.dp);
        this.paint.setShader(new RadialGradient(f, f2, fMax2, new int[]{-1058996225, 1082185983, 272654591, 0}, new float[]{0.0f, 0.15f, 0.4f, 1.0f}, Shader.TileMode.CLAMP));
        canvas.drawCircle(f, f2, fMax2, this.paint);
        this.paint.setShader(null);
        float fMax3 = Math.max(80.0f * fMax, 170.0f * this.dp);
        int i2 = 0;
        while (true) {
            int i3 = i2;
            if (i3 < 2) {
                float f5 = (i3 * 3.1415927f) + f4;
                float fCos = (float) Math.cos(f5);
                float fSin = (float) Math.sin(f5);
                float f6 = 0.07f * fMax3;
                this.path.reset();
                this.path.moveTo(f, f2);
                this.path.lineTo(((fCos * fMax3) + f) - (fSin * f6), (fSin * fMax3) + f2 + (fCos * f6));
                this.path.lineTo((fCos * fMax3) + f + (fSin * f6), ((fSin * fMax3) + f2) - (f6 * fCos));
                this.path.close();
                this.paint.setShader(new LinearGradient(f, f2, f + (fCos * fMax3), f2 + (fSin * fMax3), body.magnetar ? 0xB0D2A8FF : -1329597185, body.magnetar ? 0x00C69CFF : 12580095, Shader.TileMode.CLAMP));
                canvas.drawPath(this.path, this.paint);
                this.paint.setShader(null);
                i2 = i3 + 1;
            } else {
                this.paint.setStyle(Paint.Style.STROKE);
                this.paint.setStrokeWidth(Math.max(1.0f, 0.2f * fMax));
                this.paint.setColor((((int) (((0.5f + (0.5f * ((float) Math.sin(2.0f * f4)))) * 90.0f) + 40.0f)) << 24) | (body.magnetar ? 0xC69CFF : 10479871));
                canvas.drawCircle(f, f2, 2.4f * fMax, this.paint);
                this.paint.setStyle(Paint.Style.FILL);
                this.paint.setShader(new RadialGradient(f, f2, fMax, new int[]{-1, body.magnetar ? 0xFFC69CFF : -6231809}, (float[]) null, Shader.TileMode.CLAMP));
                canvas.drawCircle(f, f2, fMax, this.paint);
                this.paint.setShader(null);
                return;
            }
        }
    }

    private void drawBlackHole(Canvas canvas, float f, float f2, float f3, float f4) {
        float fMax = Math.max(f3, 3.0f * this.dp);
        this.paint.setStyle(Paint.Style.FILL);
        this.paint.setShader(new RadialGradient(f, f2, fMax * 8.0f, new int[]{0, 822054976, 342900991, 0}, new float[]{0.12f, 0.2f, 0.45f, 1.0f}, Shader.TileMode.CLAMP));
        canvas.drawCircle(f, f2, 8.0f * fMax, this.paint);
        this.paint.setShader(null);
        accretionDisk(canvas, f, f2, fMax, f4, true);
        this.paint.setStyle(Paint.Style.STROKE);
        this.paint.setStrokeCap(Paint.Cap.ROUND);
        this.rect.set(f - (1.5f * fMax), f2 - (1.5f * fMax), (1.5f * fMax) + f, (1.5f * fMax) + f2);
        this.paint.setStrokeWidth(0.28f * fMax);
        this.paint.setColor(-2130732480);
        canvas.drawArc(this.rect, 195.0f, 150.0f, false, this.paint);
        this.rect.set(f - (1.28f * fMax), f2 - (1.28f * fMax), (1.28f * fMax) + f, (1.28f * fMax) + f2);
        this.paint.setStrokeWidth(Math.max(1.0f, 0.09f * fMax));
        this.paint.setColor(-1056972640);
        canvas.drawArc(this.rect, 190.0f, 160.0f, false, this.paint);
        this.paint.setStrokeCap(Paint.Cap.BUTT);
        this.paint.setStyle(Paint.Style.FILL);
        this.paint.setColor(-16777216);
        canvas.drawCircle(f, f2, fMax, this.paint);
        this.paint.setStyle(Paint.Style.STROKE);
        this.paint.setStrokeWidth(Math.max(1.0f, 0.07f * fMax));
        this.paint.setColor(-520100176);
        canvas.drawCircle(f, f2, 1.08f * fMax, this.paint);
        accretionDisk(canvas, f, f2, fMax, f4, false);
        this.paint.setStyle(Paint.Style.FILL);
    }

    private void accretionDisk(Canvas canvas, float f, float f2, float f3, float f4, boolean z) {
        boolean z2;
        this.paint.setStyle(Paint.Style.STROKE);
        float f5 = z ? 180.0f : 0.0f;
        int i = 0;
        while (true) {
            int i2 = i;
            if (i2 < 7) {
                float f6 = (1.6f + (i2 * 0.45f)) * f3;
                this.rect.set(f - f6, f2 - (0.28f * f6), f + f6, (f6 * 0.28f) + f2);
                float f7 = i2 / 6.0f;
                int iRgb = Color.rgb(255, (int) (235.0f - (140.0f * f7)), (int) (170.0f - (150.0f * f7)));
                int i3 = (int) (190.0f - (f7 * 120.0f));
                this.paint.setStrokeWidth(0.3f * f3);
                float f8 = z ? f5 : f5 + 90.0f;
                float f9 = z ? 90.0f + f5 : f5;
                this.paint.setColor((i3 << 24) | (16777215 & iRgb));
                canvas.drawArc(this.rect, f8, 90.0f, false, this.paint);
                this.paint.setColor((((int) (i3 * 0.45f)) << 24) | (16777215 & iRgb));
                canvas.drawArc(this.rect, f9, 90.0f, false, this.paint);
                float f10 = 3.2f - (i2 * 0.38f);
                int i4 = 0;
                while (true) {
                    int i5 = i4;
                    if (i5 < 2) {
                        float f11 = (((((f4 * f10) + (i2 * 53)) + (i5 * Body.TRAIL)) % 360.0f) + 360.0f) % 360.0f;
                        if (z) {
                            z2 = f11 >= 180.0f && f11 <= 320.0f;
                        } else {
                            z2 = f11 <= 140.0f;
                        }
                        if (z2) {
                            this.paint.setStrokeWidth(0.16f * f3);
                            this.paint.setColor(-1862273832);
                            canvas.drawArc(this.rect, f11, 40.0f, false, this.paint);
                        }
                        i4 = i5 + 1;
                    } else { break; }
                }
                i = i2 + 1;
            } else {
                this.paint.setStyle(Paint.Style.FILL);
                return;
            }
        }
    }

    static int lighten(int i) {
        return Color.argb(Color.alpha(i), Math.min(255, Color.red(i) + 70), Math.min(255, Color.green(i) + 70), Math.min(255, Color.blue(i) + 70));
    }

    static int darkenTo(int i, float f) {
        return Color.argb(Color.alpha(i), (int) (Color.red(i) * f), (int) (Color.green(i) * f), (int) (Color.blue(i) * f));
    }
}
