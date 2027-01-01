package net.notaglitch.SolarSim;

import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.ComposeShader;
import android.graphics.LinearGradient;
import android.graphics.Matrix;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.PorterDuff;
import android.graphics.RadialGradient;
import android.graphics.RectF;
import android.graphics.Shader;
import android.graphics.SweepGradient;
import java.util.Random;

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
        /** continents drawn as lobed masses (landMass) rather than single ovals */
        boolean lobed;
        final boolean[] land = new boolean[160];
        /** land features that are bare rock and minerals (mountains, highlands, mineral plains) */
        final boolean[] rock = new boolean[160];
        /** the drawn numbers of the next feature, one after another: C leaves the order of random draws inside one call open, and every device must get the same land */
        float q0, q1, q2, q3;
        int qc;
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
                    look.q0 = lon(random);
                    look.q1 = f(random, -1.1f, 1.1f);
                    look.q2 = f(random, 0.18f, 0.42f);
                    look.q3 = f(random, 0.6f, 1.0f);
                    feat(look, look.q0, look.q1, look.q2, look.q3, a(darkenTo(i3, 0.7f), 96), 0);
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
                        look.q0 = lon(random);
                        look.q1 = f(random, -1.2f, 1.2f);
                        look.q2 = f(random, 0.22f, 0.5f);
                        look.q3 = f(random, 0.3f, 0.6f);
                        feat(look, look.q0, look.q1, look.q2, look.q3, (i7 & 1) == 0 ? a(lighten(i3), 48) : a(darkenTo(i3, 0.72f), 72), 0);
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
                                        look.q0 = lon(random);
                                        look.q1 = f(random, -1.2f, 1.2f);
                                        look.q2 = f(random, 0.04f, 0.09f);
                                        feat(look, look.q0, look.q1, look.q2, 1.0f, a(darkenTo(i3, 0.55f), 112), 0);
                                        i10 = i11 + 1;
                                    }
                                }
                                break;
} else {
                                look.q0 = lon(random);
                                look.q1 = f(random, -0.8f, 0.8f);
                                look.q2 = f(random, 0.3f, 0.5f);
                                look.q3 = f(random, 0.05f, 0.08f);
                                feat(look, look.q0, look.q1, look.q2, look.q3, a(darkenTo(i3, 0.42f), 144), 0);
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
                                    look.q0 = f(random, -0.08f, 0.08f) + fLon2;
                                    look.q1 = f(random, -0.08f, 0.08f) + f3;
                                    look.q2 = f(random, 0.04f, 0.09f);
                                    look.qc = random.nextBoolean() ? -11564482 : -3624838;
                                    feat(look, look.q0, look.q1, look.q2, 1.0f, look.qc, 0);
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
                                look.q0 = lon(random);
                                look.q1 = f(random, -1.2f, 1.2f);
                                look.q2 = f(random, 0.1f, 0.26f);
                                look.q3 = f(random, 0.3f, 0.7f);
                                look.qc = a(16777215, random.nextInt(64) + 144);
                                cloud(look, look.q0, look.q1, look.q2, look.q3, look.qc);
                                i17 = i18 + 1;
                            }
                        }
                        break;
} else {
                        look.q0 = lon(random);
                        look.q1 = f(random, -1.0f, 1.0f);
                        look.q2 = f(random, 0.2f, 0.4f);
                        look.q3 = f(random, 0.6f, 1.0f);
                        feat(look, look.q0, look.q1, look.q2, look.q3, a(lighten(i3), 40), 0);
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
                            look.q0 = f(random, -0.7f, 0.7f) + fLon3;
                            look.q1 = f(random, -0.5f, 0.5f) + f4;
                            look.q2 = f(random, 0.25f, 0.5f);
                            look.q3 = f(random, 0.6f, 1.0f);
                            look.qc = iArr[random.nextInt(iArr.length)];
                            feat(look, look.q0, look.q1, look.q2, look.q3, look.qc, 0);
                            i20 = i21 + 1;
                        } else {
                            int i22 = 0;
                            while (true) {
                                int i23 = i22;
                                if (i23 < 5) {
                                    look.q0 = f(random, -0.3f, 0.3f) + fLon3;
                                    look.q1 = f(random, -0.2f, 0.2f) + f4;
                                    feat(look, look.q0, look.q1, 0.018f, 1.0f, -10096, 2);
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
                        look.q0 = lon(random);
                        look.q1 = f(random, -1.25f, 1.25f);
                        look.q2 = f(random, 0.08f, 0.24f);
                        look.q3 = f(random, 0.25f, 0.6f);
                        look.qc = a(16777215, random.nextInt(80) + 144);
                        cloud(look, look.q0, look.q1, look.q2, look.q3, look.qc);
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
                                look.q0 = lon(random);
                                look.q1 = f(random, -1.1f, 1.1f);
                                look.q2 = f(random, 0.3f, 0.6f);
                                look.q3 = f(random, 0.03f, 0.06f);
                                feat(look, look.q0, look.q1, look.q2, look.q3, a(4876952, 144), 0);
                                i28 = i29 + 1;
                            }
                        }
                        break;
} else {
                        look.q0 = lon(random);
                        look.q1 = f(random, -1.2f, 1.2f);
                        look.q2 = f(random, 0.15f, 0.35f);
                        look.q3 = f(random, 0.5f, 1.0f);
                        feat(look, look.q0, look.q1, look.q2, look.q3, a(6982320, 56), 0);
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
                                        look.q0 = lon(random);
                                        look.q1 = f(random, -1.2f, 1.2f);
                                        look.q2 = f(random, 0.03f, 0.08f);
                                        look.qc = random.nextBoolean() ? -16320 : -40944;
                                        feat(look, look.q0, look.q1, look.q2, 1.0f, look.qc, 1);
                                        i34 = i35 + 1;
                                    }
                                }
                                break;
} else {
                                look.q0 = lon(random);
                                look.q1 = f(random, -1.1f, 1.1f);
                                look.q2 = f(random, 0.2f, 0.5f);
                                look.q3 = f(random, 0.07f, 0.14f);
                                feat(look, look.q0, look.q1, look.q2, look.q3, -34272, 1);
                                i32 = i33 + 1;
                            }
                        }
                        break;
} else {
                        look.q0 = lon(random);
                        look.q1 = f(random, -1.2f, 1.2f);
                        look.q2 = f(random, 0.2f, 0.4f);
                        look.q3 = f(random, 0.5f, 1.0f);
                        feat(look, look.q0, look.q1, look.q2, look.q3, 1880098824, 0);
                        i30 = i31 + 1;
                    }
                    
                }
                break;
            case Body.P_TOXIC /* 6 */:
                int i36 = 0;
                while (true) {
                    int i37 = i36;
                    if (i37 < 18) {
                        look.q0 = lon(random);
                        look.q1 = f(random, -1.2f, 1.2f);
                        look.q2 = f(random, 0.3f, 0.6f);
                        look.q3 = f(random, 0.18f, 0.35f);
                        feat(look, look.q0, look.q1, look.q2, look.q3, (i37 & 1) == 0 ? a(lighten(i3), 69) : a(darkenTo(i3, 0.7f), 80), 0);
                        i36 = i37 + 1;
                    } else {
                        int i38 = 0;
                        while (true) {
                            int i39 = i38;
                            if (i39 >= 10) {
                                look.atmo = 0xD4F06A; // a sickly green-yellow haze, not a desert's warm one
                                break;
} else {
                                look.q0 = lon(random);
                                look.q1 = f(random, -1.2f, 1.2f);
                                look.q2 = f(random, 0.2f, 0.4f);
                                look.q3 = f(random, 0.25f, 0.5f);
                                cloud(look, look.q0, look.q1, look.q2, look.q3, a(16774344, 80));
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
                    look.q0 = lon(random);
                    look.q1 = f(random, -0.7f, 0.7f);
                    look.q2 = z2 ? f(random, 0.14f, 0.22f) : f(random, 0.05f, 0.1f);
                    if (z) {
                        iA = a(darkenTo(i3, 0.5f), 112);
                    } else {
                        iA = (z2 && random.nextBoolean()) ? -1599059408 : a(lighten(i3), 160);
                    }
                    feat(look, look.q0, look.q1, look.q2, 0.55f, iA, 0);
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
                        look.q0 = lon(random);
                        look.q1 = f(random, -1.0f, 1.0f);
                        look.q2 = f(random, 0.2f, 0.4f);
                        feat(look, look.q0, look.q1, look.q2, 1.0f, a(darkenTo(i3, 0.6f), 128), 0);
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
                        look.q0 = lon(random);
                        look.q1 = f(random, -1.25f, 1.25f);
                        look.q2 = f(random, lo, hi);
                        look.q3 = f(random, 0.5f, 1.0f);
                        look.qc = iArr3[random.nextInt(iArr3.length)];
                        look.qc = a(look.qc, random.nextInt(48) + 208);
                        feat(look, look.q0, look.q1, look.q2, look.q3, look.qc, 0);
                        i44 = i45 + 1;
                    } else {
                        // mountain ranges and mineral plains: the rock zone (a robotic homeworld is half stone)
                        int nm = body.surf == 2 ? 14 : body.surf == 1 ? 2 : 5;
                        for (int q = 0; q < nm; q++) {
                            int mc = body.surf == 2 ? (q % 3 == 0 ? 0xFF9A6A48 : 0xFF8A8478) : 0xFF7A6E60;
                            look.q0 = lon(random);
                            look.q1 = f(random, -1.1f, 1.1f);
                            look.q2 = body.surf == 2 ? f(random, 0.4f, 0.65f) : f(random, 0.1f, 0.2f);
                            look.q3 = f(random, 0.4f, 0.9f);
                            feat(look, look.q0, look.q1, look.q2, look.q3, a(mc, 230), 0);
                            look.rock[look.n - 1] = true;
                        }
                        int i46 = 0;
                        while (true) {
                            int i47 = i46;
                            if (i47 < 14) {
                                look.q0 = lon(random);
                                look.q1 = f(random, -1.1f, 1.1f);
                                look.q2 = f(random, 0.03f, 0.07f);
                                look.qc = a(lighten(iArr3[random.nextInt(iArr3.length)]), 144);
                                feat(look, look.q0, look.q1, look.q2, 1.0f, look.qc, 0);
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
                                                look.q0 = lon(random);
                                                look.q1 = f(random, -1.2f, 1.2f);
                                                look.q2 = f(random, 0.08f, 0.22f);
                                                look.q3 = f(random, 0.25f, 0.6f);
                                                look.qc = a(iNextInt7 == 1 ? -1517313 : -1507344, random.nextInt(80) + 112);
                                                cloud(look, look.q0, look.q1, look.q2, look.q3, look.qc);
                                                i50 = i51 + 1;
                                            } else {
                                                look.atmo = iNextInt7 == 0 ? 8454064 : iNextInt7 == 1 ? 13668607 : 7401696;
                                                break;
}
                                        }
                                        break;
} else {
                                        look.q0 = lon(random);
                                        look.q1 = f(random, -1.2f, 1.2f);
                                        look.q2 = f(random, 0.012f, 0.03f);
                                        feat(look, look.q0, look.q1, look.q2, 1.0f, i2, 3);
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
        climate(look, body.ptype);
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
        if (look.atmo != 0 && f3 > 3.0f * this.dp) { // worlds with air carry a coloured halo, even as dots
            float f6 = f3 * (body.ptype == 5 ? 1.4f : 1.28f);
            this.paint.setStyle(Paint.Style.FILL);
            this.paint.setColor(0xFF000000); this.paint.setShader(new RadialGradient(f + (f4 * f3 * 0.12f), f2 + (f5 * f3 * 0.12f), f6, new int[]{0, 0, a(look.atmo, 96), 0}, new float[]{0.0f, (f3 / f6) * 0.94f, (f3 / f6) * 1.02f, 1.0f}, Shader.TileMode.CLAMP));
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
                this.paint.setColor(0xFF000000); this.paint.setShader(new RadialGradient(gx, gy, gr, new int[]{0x3CFFFFFF, 0x14FFFFFF, 0}, new float[]{0, 0.4f, 1}, Shader.TileMode.CLAMP));
                canvas.drawCircle(gx, gy, gr, this.paint);
                this.paint.setShader(null);
            }
            for (int i4 = 0; i4 < look.nc; i4++) { // clouds: puffy streaks drawn out along the winds
                float cl = look.clon[i4] + (1.35f * f7);
                if (lobes && landy) landMass(canvas, f, f2, f3, cl, look.clat[i4], look.csize[i4], look.caspect[i4] * 0.8f, look.ccol[i4], 100 + i4, 0);
                else feature(canvas, f, f2, f3, cl, look.clat[i4], look.csize[i4], look.caspect[i4], look.ccol[i4]);
            }
        } else if (f3 > 3.0f * this.dp) { // small on screen: just the biggest land, so the world still reads as itself
            if (body.ptype == Body.P_GAS || body.ptype == Body.P_ICEGIANT) { // and a giant keeps its bands
                for (int i2 = 0; i2 < look.nb; i2++) {
                    float y0 = f2 + (float) Math.sin(look.bandLat[i2]) * f3, y1 = f2 + (float) Math.sin(Math.min(1.57d, look.bandLat[i2] + look.bandH[i2])) * f3;
                    this.paint.setColor(look.bandCol[i2]);
                    canvas.drawRect(f - f3, y0, f + f3, y1, this.paint);
                }
            }
            int shown = 0;
            for (int i3 = 0; i3 < look.n && shown < 24; i3++) {
                if (look.kind[i3] == 0 && look.size[i3] > 0.25f) {
                    feature(canvas, f, f2, f3, look.lon[i3] + f7, look.lat[i3], look.size[i3], look.aspect[i3], look.col[i3]);
                    shown++;
                }
            }
        }
        // day and night: the paint is made opaque before each gradient, as its alpha scales the gradient (left over from the
        // last feature drawn, it had faded the night side of hazy and banded worlds to almost nothing)
        this.paint.setColor(0xFF000000); this.paint.setShader(new RadialGradient(f + (f4 * f3 * 0.45f), f2 + (f5 * f3 * 0.45f), 1.55f * f3, new int[]{1442840575, 0, -1728053248, -436207616}, new float[]{0.0f, 0.35f, 0.75f, 1.0f}, Shader.TileMode.CLAMP));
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
            this.paint.setColor(0xFF000000); this.paint.setShader(new LinearGradient(f + f4 * f3, f2 + f5 * f3, f - f4 * f3 * 0.2f, f2 - f5 * f3 * 0.2f, new int[]{(ra << 24) | rim, ((ra / 3) << 24) | rim, 0}, new float[]{0, 0.45f, 1}, Shader.TileMode.CLAMP));
            canvas.drawCircle(f, f2, f3 - rw * 0.5f, this.paint);
            this.paint.setShader(null);
            this.paint.setStyle(Paint.Style.FILL);
        }
        if (body.rings) {
            drawRings(canvas, look, f, f2, f3, false);
        }
    }

    private static void markLand(Look look, int ptype) {
        look.lobed = ptype == Body.P_TERRAN || ptype == Body.P_OCEAN || ptype == Body.P_BIO;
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

    /**
     * Colours the land by its climate instead of at random, so a continent reads as one piece of ground shading
     * from jungle at the equator through a dry belt, grassland and forest to tundra near the ice. Only the colours
     * change: where the land is, and what is rock, were settled by markLand from the original colours, and the
     * random draws that shape the world are all done, so the geography and the economy's zone shares stay the same.
     */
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
        bakeSurface(body, albedo, clouds, emissive, null, new Sphere(w, h), true);
    }

    /**
     * Part of the surface as above, without clouds: from lon0 and lat0 (the left and top edges, in radians) as far as dLon
     * and dLat. zones, when not null, gets the ground under each pixel as zoneAt gives it.
     */
    void bakeWindow(Body body, int[] albedo, byte[] zones, int w, int h, double lon0, double dLon, double lat0, double dLat) {
        Sphere s = new Sphere(w, h, lon0, dLon, lat0, dLat);
        bakeSurface(body, albedo, null, null, zones, s, false);
    }

    private void bakeSurface(Body body, int[] albedo, int[] clouds, int[] emissive, byte[] zones, Sphere s, boolean drawClouds) {
        int w = s.w, h = s.h, n = w * h;
        if (emissive != null) java.util.Arrays.fill(emissive, 0, n, 0xFF000000);
        if (clouds != null) java.util.Arrays.fill(clouds, 0, n, 0);
        if (body.blackHole) {
            java.util.Arrays.fill(albedo, 0, n, 0xFF000000);
            if (zones != null) java.util.Arrays.fill(zones, 0, n, (byte) 0);
            return;
        }
        if (body.star) {
            java.util.Arrays.fill(albedo, 0, n, body.color | 0xFF000000);
            if (emissive != null) java.util.Arrays.fill(emissive, 0, n, body.color | 0xFF000000);
            if (zones != null) java.util.Arrays.fill(zones, 0, n, (byte) 0);
            return;
        }
        Look look = look(body);
        java.util.Arrays.fill(albedo, 0, n, look.base | 0xFF000000);
        if (zones != null) java.util.Arrays.fill(zones, 0, n, (byte) (look.allLand ? look.bare : Civ.Z_OCEAN));
        for (int i = 0; i < look.nb; i++) s.band(albedo, look.bandLat[i], (float) Math.min(1.57, look.bandLat[i] + look.bandH[i]), look.bandCol[i]);
        boolean landy = body.ptype == Body.P_TERRAN || body.ptype == Body.P_OCEAN || body.ptype == Body.P_BIO;
        int shelf = look.hasWater && !look.allLand ? a(lighten(look.base), 90) : 0;
        if (landy && shelf != 0) {
            for (int i = 0; i < look.n; i++) {
                if (look.kind[i] == 0 && look.land[i] && look.size[i] > 0.06f) s.landMass(albedo, look.lon[i], look.lat[i], look.size[i], look.aspect[i], i, 0.025f, shelf);
            }
        }
        for (int i = 0; i < look.n; i++) {
            byte zb = zones != null && look.land[i] ? (byte) (look.rock[i] ? Civ.Z_ROCK : Civ.Z_LAND) : (byte) -1;
            if (look.kind[i] != 0) {
                if (zb >= 0) {
                    if (look.lobed && look.size[i] > 0.06f) s.landMass(null, zones, zb, look.lon[i], look.lat[i], look.size[i], look.aspect[i], i, 0, 0);
                    else s.ellipse(null, zones, zb, look.lon[i], look.lat[i], look.size[i], look.size[i] * look.aspect[i], 0);
                }
                continue;
            }
            int col = landy && shelf != 0 && look.land[i] ? (look.col[i] | 0xFF000000) : look.col[i];
            if (landy && look.size[i] > 0.06f) s.landMass(albedo, zones, zb, look.lon[i], look.lat[i], look.size[i], look.aspect[i], i, 0, col);
            else s.ellipse(albedo, zones, zb, look.lon[i], look.lat[i], look.size[i], look.size[i] * look.aspect[i], col);
        }
        if (look.caps != 0) s.caps(albedo, look.capLat, body.seed, look.caps);
        if (drawClouds) {
            int[] cl = clouds != null ? clouds : albedo;
            for (int i = 0; i < look.nc; i++) {
                if (landy) s.landMass(cl, look.clon[i], look.clat[i], look.csize[i], look.caspect[i] * 0.8f, 100 + i, 0, look.ccol[i]);
                else s.ellipse(cl, look.clon[i], look.clat[i], look.csize[i], look.csize[i] * look.caspect[i], look.ccol[i]);
            }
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

    private static final class Sphere {
        final int w, h;
        final float[] sLat, cLat, sLon, cLon;
        private int[] stamp;
        private int gen;
        private final float[] loBuf = new float[6], laBuf = new float[6], lwBuf = new float[6], lhBuf = new float[6];
        private final int[] xr = new int[8];

        /** the edges at the top left, and how far it reaches from there */
        final double lon0, dLon, lat0, dLat;

        Sphere(int w, int h) {
            this(w, h, 0, 2 * Math.PI, -Math.PI / 2, Math.PI);
        }

        Sphere(int w, int h, double lon0, double dLon, double lat0, double dLat) {
            this.w = w;
            this.h = h;
            this.lon0 = lon0;
            this.dLon = dLon;
            this.lat0 = lat0;
            this.dLat = dLat;
            sLat = new float[h];
            cLat = new float[h];
            sLon = new float[w];
            cLon = new float[w];
            for (int y = 0; y < h; y++) {
                double lat = lat0 + (y + 0.5) * dLat / h;
                sLat[y] = (float) Math.sin(lat);
                cLat[y] = (float) Math.cos(lat);
            }
            for (int x = 0; x < w; x++) {
                double lon = lon0 + (x + 0.5) * dLon / w;
                sLon[x] = (float) Math.sin(lon);
                cLon[x] = (float) Math.cos(lon);
            }
        }

        int row(double lat) {
            return (int) Math.floor((lat - lat0) / dLat * h);
        }

        void band(int[] px, float lat0, float lat1, int col) {
            int y0 = Math.max(0, row(lat0)), y1 = Math.min(h - 1, row(lat1));
            for (int y = y0; y <= y1; y++) for (int x = 0; x < w; x++) px[y * w + x] = over(px[y * w + x], col);
        }

        private int lonRanges(float lo, float la, float ew, double ang, int y0, int y1) {
            float minCosLat = Math.min(cLat[y0], cLat[y1]);
            if (Math.abs(la) + ang >= Math.PI / 2 - 0.02 || minCosLat <= 0.05f || ew >= minCosLat * 0.99f) {
                xr[0] = 0;
                xr[1] = w - 1;
                return 2;
            }
            double dLonMax = Math.asin(ew / minCosLat) + 2.0 * dLon / w;
            double start = lo - dLonMax, end = lo + dLonMax, twoPi = 2 * Math.PI;
            double shift = Math.floor((lon0 - end) / twoPi) * twoPi;
            int cnt = 0, lastX = -1;
            for (; start + shift <= lon0 + dLon && cnt + 2 <= xr.length; shift += twoPi) {
                if (end + shift < lon0) continue;
                int x0 = Math.max(0, (int) Math.floor((start + shift - lon0) / dLon * w) - 1);
                int x1 = Math.min(w - 1, (int) Math.ceil((end + shift - lon0) / dLon * w) + 1);
                if (x0 <= lastX) x0 = lastX + 1;
                if (x0 > x1) continue;
                xr[cnt++] = x0;
                xr[cnt++] = x1;
                lastX = x1;
            }
            return cnt;
        }

        /** a patch of the sphere ew by ns radii across, centred at (lon, lat): the shape the 2D view draws face-on */
        void ellipse(int[] px, float lon, float lat, float ew, float ns, int col) {
            ellipse(px, null, (byte) -1, lon, lat, ew, ns, col);
        }

        void ellipse(int[] px, byte[] zones, byte zb, float lon, float lat, float ew, float ns, int col) {
            if (ew <= 0 || ns <= 0 || (px != null && (col >>> 24) == 0 && (zones == null || zb < 0)) || (px == null && (zones == null || zb < 0))) return;
            float cl = (float) Math.cos(lat), sl = (float) Math.sin(lat), co = (float) Math.cos(lon), so = (float) Math.sin(lon);
            float cx = so * cl, cy = sl, cz = co * cl;          // centre
            float ex = co, ez = -so;                            // east
            float nx = -so * sl, ny = cl, nz = -co * sl;        // toward +lat
            float reach = Math.max(ew, ns);
            double ang = reach >= 1 ? Math.PI / 2 : Math.asin(reach);
            int y0 = Math.max(0, row(lat - ang) - 1), y1 = Math.min(h - 1, row(lat + ang) + 1);
            if (y0 > y1) return;
            int nRanges = lonRanges(lon, lat, ew, ang, y0, y1);
            if (nRanges == 0) return;
            boolean paintPx = px != null && (col >>> 24) != 0;
            boolean paintZ = zones != null && zb >= 0;
            float iw = 1f / ew, ih = 1f / ns;
            for (int y = y0; y <= y1; y++) {
                float pcl = cLat[y], psl = sLat[y];
                int rowOff = y * w;
                for (int ri = 0; ri < nRanges; ri += 2) {
                    int x0 = xr[ri], x1 = xr[ri + 1];
                    for (int x = x0; x <= x1; x++) {
                        float pxx = sLon[x] * pcl, pzz = cLon[x] * pcl;
                        if (pxx * cx + psl * cy + pzz * cz <= 0) continue; // the far side
                        float u = (pxx * ex + pzz * ez) * iw, v = (pxx * nx + psl * ny + pzz * nz) * ih;
                        if (u * u + v * v <= 1f) {
                            int idx = rowOff + x;
                            if (paintPx) px[idx] = over(px[idx], col);
                            if (paintZ) zones[idx] = zb;
                        }
                    }
                }
            }
        }

        /** a continent: the same main mass and lobes as the 2D landMass, filled once. grow: a margin (the shallows) */
        void landMass(int[] px, float lon, float lat, float size, float aspect, int idx, float grow, int col) {
            landMass(px, null, (byte) -1, lon, lat, size, aspect, idx, grow, col);
        }

        void landMass(int[] px, byte[] zones, byte zb, float lon, float lat, float size, float aspect, int idx, float grow, int col) {
            boolean paintPx = px != null && (col >>> 24) != 0;
            boolean paintZ = zones != null && zb >= 0;
            if (!paintPx && !paintZ) return;
            float clat = Math.max(0.2f, (float) Math.cos(lat));
            int nLobe = 6;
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
                loBuf[k] = o;
                laBuf[k] = a;
                lwBuf[k] = ww + grow;
                lhBuf[k] = hh + grow;
            }
            // union of the lobes: stamp with a generation counter, then paint each pixel once so overlaps don't darken
            if (stamp == null || stamp.length < w * h) {
                stamp = new int[w * h];
                gen = 0;
            }
            int g = ++gen;
            if (g == 0) {
                java.util.Arrays.fill(stamp, 0);
                g = gen = 1;
            }
            int yMin = h, yMax = -1, xMin = w, xMax = -1;
            for (int k = 0; k < nLobe; k++) {
                float lo = loBuf[k], la = laBuf[k], lw = lwBuf[k], lh = lhBuf[k];
                float reach = Math.max(lw, lh);
                double ang = reach >= 1 ? Math.PI / 2 : Math.asin(reach);
                int y0 = Math.max(0, row(la - ang) - 1), y1 = Math.min(h - 1, row(la + ang) + 1);
                if (y0 > y1) continue;
                int nRanges = lonRanges(lo, la, lw, ang, y0, y1);
                if (nRanges == 0) continue;
                float cl = (float) Math.cos(la), sl = (float) Math.sin(la), co = (float) Math.cos(lo), so = (float) Math.sin(lo);
                float cx = so * cl, cy = sl, cz = co * cl, ex = co, ez = -so, nx = -so * sl, ny = cl, nz = -co * sl;
                float iw = 1f / lw, ih = 1f / lh;
                for (int y = y0; y <= y1; y++) {
                    float pcl = cLat[y], psl = sLat[y];
                    int rowOff = y * w;
                    for (int ri = 0; ri < nRanges; ri += 2) {
                        int x0 = xr[ri], x1 = xr[ri + 1];
                        for (int x = x0; x <= x1; x++) {
                            float pxx = sLon[x] * pcl, pzz = cLon[x] * pcl;
                            if (pxx * cx + psl * cy + pzz * cz <= 0) continue;
                            float u = (pxx * ex + pzz * ez) * iw, v = (pxx * nx + psl * ny + pzz * nz) * ih;
                            if (u * u + v * v <= 1f) {
                                stamp[rowOff + x] = g;
                                if (y < yMin) yMin = y;
                                if (y > yMax) yMax = y;
                                if (x < xMin) xMin = x;
                                if (x > xMax) xMax = x;
                            }
                        }
                    }
                }
            }
            for (int y = yMin; y <= yMax; y++) {
                int rowOff = y * w;
                for (int x = xMin; x <= xMax; x++) {
                    int pIdx = rowOff + x;
                    if (stamp[pIdx] == g) {
                        if (paintPx) px[pIdx] = over(px[pIdx], col);
                        if (paintZ) zones[pIdx] = zb;
                    }
                }
            }
        }

        /** polar ice with the same ragged edge as the 2D caps, fixed to the ground */
        void caps(int[] px, float capLat, long seed, int col) {
            for (int pole = -1; pole <= 1; pole += 2) {
                int y0 = pole < 0 ? 0 : Math.max(0, row(capLat - 0.13) - 1);
                int y1 = pole < 0 ? Math.min(h - 1, row(-capLat + 0.13) + 1) : h - 1;
                if (y0 > y1) continue;
                int sd = (int) (seed & 0xFFFF) + (pole > 0 ? 7 : 0);
                for (int x = 0; x < w; x++) {
                    double lonW = lon0 + (x + 0.5) * dLon / w;
                    float rag = 0.06f * (float) Math.sin(lonW * 3 + sd) + 0.04f * (float) Math.sin(lonW * 7 + sd * 0.37f) + 0.02f * (float) Math.sin(lonW * 13 + sd * 1.3f);
                    float edge = capLat + rag;
                    for (int y = y0; y <= y1; y++) {
                        double lat = lat0 + (y + 0.5) * dLat / h;
                        if (pole * lat >= edge) px[y * w + x] = over(px[y * w + x], col);
                    }
                }
            }
        }
    }


    private static void climate(Look look, int ptype) {
        if (ptype == Body.P_TERRAN || ptype == Body.P_OCEAN) {
            for (int i = 0; i < look.n; i++) {
                if (!look.land[i] || look.rock[i]) continue;
                look.col[i] = (look.col[i] & 0xFF000000) | biome(look.lat[i], hash(i, 51), hash(i, 52), ptype == Body.P_OCEAN);
            }
        } else if (ptype == Body.P_BIO) {
            // a living world's own palette, ordered from its brightest colour (the sunlit equator) to its darkest (the poles)
            int[] pal = new int[8];
            int m = 0;
            for (int i = 0; i < look.n && i < 26; i++) {
                if (!look.land[i] || look.rock[i]) continue;
                int rgb = look.col[i] & 0xFFFFFF;
                boolean have = false;
                for (int q = 0; q < m; q++) if (pal[q] == rgb) have = true;
                if (!have && m < pal.length) pal[m++] = rgb;
            }
            if (m < 2) return;
            for (int x = 1; x < m; x++) for (int y = x; y > 0 && lum(pal[y]) > lum(pal[y - 1]); y--) { int t = pal[y]; pal[y] = pal[y - 1]; pal[y - 1] = t; }
            for (int i = 0; i < look.n && i < 26; i++) {
                if (!look.land[i] || look.rock[i]) continue;
                float a = Math.abs(look.lat[i]) / 1.0f + (hash(i, 51) - 0.5f) * 0.35f;
                float pos = Math.max(0, Math.min(m - 1.001f, a * (m - 1)));
                int k = (int) pos;
                look.col[i] = (look.col[i] & 0xFF000000) | mix(pal[k], pal[k + 1], pos - k);
            }
        }
    }

    private static float lum(int rgb) {
        return 0.3f * ((rgb >> 16) & 255) + 0.59f * ((rgb >> 8) & 255) + 0.11f * (rgb & 255);
    }

    /** the ground at a latitude on an Earthlike world: j shifts the belts a little per landmass, d sets how dry it
     *  runs in the subtropics (islands in the open sea stay green) */
    static int biome(float lat, float j, float d, boolean islands) {
        final int JUNGLE = 0x2C6A3A, GRASS = 0x5A8A48, FOREST = 0x36603F, TUNDRA = 0x8E9C88, DRY = 0xBBA567;
        float a = Math.abs(lat) + (j - 0.5f) * 0.2f;
        int c;
        if (a < 0.2f) c = JUNGLE;
        else if (a < 0.4f) c = mix(JUNGLE, GRASS, (a - 0.2f) / 0.2f);
        else if (a < 0.7f) c = mix(GRASS, FOREST, (a - 0.4f) / 0.3f);
        else if (a < 1.0f) c = mix(FOREST, TUNDRA, (a - 0.7f) / 0.3f);
        else c = TUNDRA;
        float arid = (float) Math.exp(-Math.pow((a - 0.42f) / 0.13f, 2)) * (0.25f + 0.75f * d) * (islands ? 0.35f : 1f);
        return mix(c, DRY, Math.min(0.85f, arid));
    }

    /**
     * The zone (Civ.Z_OCEAN / Z_LAND / Z_ROCK) at a point of the surface, as drawn: the topmost land feature whose
     * drawn shape (its lobes on continents, its oval elsewhere) covers the point decides. Used to place cities and
     * structures, so they stand on the land you see. (The zone shares the economy uses, zones(), keep their own
     * simpler measure, so placing things never changes what a world yields.)
     */
    int zoneAt(Body body, float lon, float lat) {
        Look look = look(body);
        for (int i = look.n - 1; i >= 0; i--) {
            if (look.land[i] && drawnCovers(look, i, lon, lat)) return look.rock[i] ? Civ.Z_ROCK : Civ.Z_LAND;
        }
        return look.allLand ? look.bare : Civ.Z_OCEAN;
    }

    /** does feature i, as drawn, cover the point? Mirrors landMass (main mass and five lobes) and feature (one oval) */
    private static boolean drawnCovers(Look look, int i, float lon, float lat) {
        float lon0 = look.lon[i], lat0 = look.lat[i], size = look.size[i], aspect = look.aspect[i];
        if (!look.lobed || size <= 0.06f) return inOval(lon, lat, lon0, lat0, size, size * aspect);
        float cl = Math.max(0.2f, (float) Math.cos(lat0));
        if (inOval(lon, lat, lon0, lat0, size * 0.82f, size * aspect * 0.82f)) return true;
        for (int k = 1; k < 6; k++) {
            float th = hash(i, k) * 6.2832f, dd = size * (0.45f + 0.35f * hash(i, k + 10));
            float sc = 0.32f + 0.38f * hash(i, k + 20);
            float lo = lon0 + (float) Math.cos(th) * dd / cl, la = lat0 + (float) Math.sin(th) * dd * aspect;
            if (inOval(lon, lat, lo, la, size * sc, size * sc * (0.7f + 0.6f * hash(i, k + 30)) * aspect)) return true;
        }
        return false;
    }

    /** is (lon, lat) inside the oval patch() draws at (lon0, lat0), w east-west by h north-south (in radii)? The
     *  patch is a flat oval on the plane touching the sphere there, so the point is measured in that plane */
    private static boolean inOval(float lon, float lat, float lon0, float lat0, float w, float h) {
        double cl = Math.cos(lat), sl = Math.sin(lat), c0 = Math.cos(lat0), s0 = Math.sin(lat0), dl = lon - lon0;
        double facing = sl * s0 + cl * c0 * Math.cos(dl);
        if (facing <= 0) return false;
        double east = cl * Math.sin(dl), north = sl * c0 - cl * s0 * Math.cos(dl);
        return (east / w) * (east / w) + (north / h) * (north / h) <= 1;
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
        return zoneAt(body, lon, lat) != Civ.Z_OCEAN;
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
        float fMin = (float) Math.min(170.0f * this.dp, Math.sqrt(d) * 55.0d * ((double) this.dp));
        if (body.impactor == 1) fMin = Math.max(fMin, (body.m >= 0.2 ? 48 : 30) * this.dp); // a visitor's tail: long enough to see from afar
        if (fMin >= 4.0f * this.dp) {
            float ax = -f4, ay = -f5; // away from the star
            float dx = ax, dy = ay;
            float fHypot = (float) Math.hypot(f6, f7);
            if (fHypot > 1.0E-4f) { // dust lags behind the motion, so its tail bends back along the orbit
                dx = (0.72f * ax) - ((f6 / fHypot) * 0.4f);
                dy = (0.72f * ay) - ((f7 / fHypot) * 0.4f);
                float h = (float) Math.hypot(dx, dy);
                dx /= h;
                dy /= h;
            }
            // dust: broad, warm white, curving from the anti-star line toward the trailing side
            softTail(canvas, f, f2, ax, ay, dx, dy, fMin * 0.8f, f3 + (1.5f * this.dp), fMin * 0.17f, 0xFFF0D8, 120);
            // ion gas: thin, blue, straight away from the star, combed into streamers by the solar wind
            ionTail(canvas, body, f, f2, ax, ay, fMin, f3);
        }
        // the coma last, so the head sits cleanly over the roots of its tails
        this.paint.setStyle(Paint.Style.FILL);
        float f10 = (3.0f * f3) + (5.0f * this.dp);
        this.paint.setColor(0xFF000000); this.paint.setShader(new RadialGradient(f, f2, f10, new int[]{-1865422593, 818931967, 0}, new float[]{0.0f, 0.4f, 1.0f}, Shader.TileMode.CLAMP));
        canvas.drawCircle(f, f2, f10, this.paint);
        this.paint.setShader(null);
    }

    private final Path ionPath = new Path();

    /**
     * the ion tail: a soft blue sheath, a bright core that fades fast, and a few fine streamers fanned a few degrees
     * either side, each rippling slowly as the wind gusts. Every comet has its own fan (from its name), turned by the
     * game clock, so they move at the game's pace and stop when it is paused.
     */
    private void ionTail(Canvas canvas, Body body, float x, float y, float ax, float ay, float len, float r) {
        softTail(canvas, x, y, ax, ay, ax, ay, len, (0.45f * r) + (0.6f * this.dp), len * 0.09f, 0x7FB8FF, 70);
        float px = -ay, py = ax; // across the tail
        int h = body.name.hashCode();
        double t = spinT * 0.9;
        this.paint.setStyle(Paint.Style.STROKE);
        this.paint.setStrokeCap(Paint.Cap.ROUND);
        // streamers: fine filaments fanned out from the head, whipping more toward their tips
        int n = 5;
        for (int i = 0; i < n; i++) {
            float side = (i - (n - 1) / 2f) / ((n - 1) / 2f); // -1 .. 1
            float seed = ((h >> (i * 5)) & 31) / 31f;
            float spread = side * (0.13f + 0.07f * seed); // radians off the anti-star line
            float l = len * (1.08f - 0.32f * Math.abs(side) - 0.12f * seed);
            float ex = ax + px * spread, ey = ay + py * spread;
            float wave = (float) Math.sin(t + i * 1.9 + seed * 6.28) * l * 0.03f;
            float wave2 = (float) Math.sin(t * 1.3 + i * 2.7 + seed * 3.1) * l * 0.08f;
            float tipx = x + ex * l + px * wave2 * 0.6f, tipy = y + ey * l + py * wave2 * 0.6f;
            ionPath.reset();
            ionPath.moveTo(x, y);
            ionPath.cubicTo(x + ex * l * 0.33f + px * wave, y + ey * l * 0.33f + py * wave,
                    x + ex * l * 0.7f + px * wave2, y + ey * l * 0.7f + py * wave2, tipx, tipy);
            this.paint.setStrokeWidth((0.55f + 0.45f * (1 - Math.abs(side))) * this.dp);
            int al = (int) (80 + 90 * (1 - Math.abs(side)));
            this.paint.setColor(0xFF000000); this.paint.setShader(new LinearGradient(x, y, tipx, tipy, new int[]{a(0xB8DCFF, al), a(0x78AEFF, al / 2), a(0x5A90FF, 0)}, new float[]{0.0f, 0.45f, 1.0f}, Shader.TileMode.CLAMP));
            canvas.drawPath(ionPath, this.paint);
        }
        // plasma knots: bright blobs torn off the head that drift out along the tail, swelling and fading as they go
        this.paint.setShader(null);
        this.paint.setStyle(Paint.Style.FILL);
        for (int k = 0; k < 3; k++) {
            float seed = ((h >> (k * 7 + 3)) & 63) / 63f;
            float u = (float) ((t * 0.12 + k / 3.0 + seed * 0.2) % 1.0);
            float off = (float) Math.sin(t * 0.7 + k * 2.1 + seed * 6.28) * 0.06f * u;
            float kx = x + (ax + px * off) * len * u, ky = y + (ay + py * off) * len * u;
            float kr = (0.9f + 2.2f * u) * this.dp;
            int ka = (int) (210 * (1 - u) * Math.min(1, u * 8));
            this.paint.setColor(0xFF000000); this.paint.setShader(new RadialGradient(kx, ky, kr, new int[]{a(0xD8ECFF, ka), a(0x80B4FF, ka / 3), a(0x80B4FF, 0)}, new float[]{0.0f, 0.5f, 1.0f}, Shader.TileMode.CLAMP));
            canvas.drawCircle(kx, ky, kr, this.paint);
        }
        this.paint.setShader(null);
        this.paint.setStyle(Paint.Style.STROKE);
        // the core: a hot, nearly white line close to the head
        float cl = len * 0.55f;
        this.paint.setStrokeWidth(Math.max(0.9f * this.dp, 0.35f * r));
        this.paint.setColor(0xFF000000); this.paint.setShader(new LinearGradient(x, y, x + ax * cl, y + ay * cl, new int[]{a(0xE8F4FF, 200), a(0x9CC8FF, 70), a(0x9CC8FF, 0)}, new float[]{0.0f, 0.35f, 1.0f}, Shader.TileMode.CLAMP));
        canvas.drawLine(x, y, x + ax * cl, y + ay * cl, this.paint);
        this.paint.setShader(null);
        this.paint.setStrokeCap(Paint.Cap.BUTT);
        this.paint.setStyle(Paint.Style.FILL);
    }

    private final float[] tailL = new float[2 * 13], tailR = new float[2 * 13];

    /**
     * a tapered tail along a gentle curve (leaving the head along (sx,sy), ending along (ex,ey)), fading to nothing:
     * three nested layers, so its edges feather out instead of ending in a hard line
     */
    private void softTail(Canvas canvas, float x, float y, float sx, float sy, float ex, float ey, float len, float w0, float w1, int rgb, int alpha) {
        final int n = 12;
        float cx = x + sx * len * 0.5f, cy = y + sy * len * 0.5f; // quadratic Bezier control point
        float tx = x + ex * len, ty = y + ey * len;
        this.paint.setStyle(Paint.Style.FILL);
        float[] widths = {1.0f, 0.62f, 0.3f};
        float[] alphas = {0.3f, 0.38f, 0.55f};
        for (int layer = 0; layer < 3; layer++) {
            for (int i = 0; i <= n; i++) {
                float t = i / (float) n, u = 1 - t;
                float px = u * u * x + 2 * u * t * cx + t * t * tx, py = u * u * y + 2 * u * t * cy + t * t * ty;
                float gx = 2 * u * (cx - x) + 2 * t * (tx - cx), gy = 2 * u * (cy - y) + 2 * t * (ty - cy); // tangent
                float gl = (float) Math.hypot(gx, gy);
                if (gl < 1.0E-4f) { gx = sx; gy = sy; gl = 1; }
                // widens out from the head, then the very end narrows a little so the tip is soft rather than square
                float w = (w0 + (w1 - w0) * (float) Math.sqrt(t)) * (1 - 0.35f * t * t * t) * widths[layer];
                float nx = -gy / gl * w, ny = gx / gl * w;
                tailL[2 * i] = px + nx; tailL[2 * i + 1] = py + ny;
                tailR[2 * i] = px - nx; tailR[2 * i + 1] = py - ny;
            }
            this.path.reset();
            this.path.moveTo(tailL[0], tailL[1]);
            for (int i = 1; i <= n; i++) this.path.lineTo(tailL[2 * i], tailL[2 * i + 1]);
            for (int i = n; i >= 0; i--) this.path.lineTo(tailR[2 * i], tailR[2 * i + 1]);
            this.path.close();
            int a0 = (int) (alpha * alphas[layer]);
            this.paint.setColor(0xFF000000); this.paint.setShader(new LinearGradient(x, y, tx, ty, new int[]{a(rgb, a0), a(rgb, a0 / 3), a(rgb, 0)}, new float[]{0.0f, 0.45f, 1.0f}, Shader.TileMode.CLAMP));
            canvas.drawPath(this.path, this.paint);
        }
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
        drawBlackHole(canvas, body, f, f2, f3, i);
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
        // each class its own look: a brown dwarf is dim and banded with no rays; a red dwarf small-haloed and spotty; white
        // stars and blue giants throw long crisp spikes, a giant inside a wide blue halo
        boolean brown = body.m < 1400.0d, red = body.m < 3500.0d, giant = body.m >= 40000.0d, white = !giant && body.m >= 25000.0d;
        float spikeK = brown ? 0f : red ? 0.6f : giant ? 1.6f : white ? 1.25f : 1f;
        if (brown) col = mix(col, 0x6E3040, 0.5f); // dull maroon: too cool to shine, it glows like an ember
        int disc = 0xFF000000 | col;
        float pulse = 1f + 0.035f * (float) Math.sin(t * 0.04 + (seed & 63));
        // how much of the view the star fills: lens effects that suit a bright point fade away as it grows
        float near = Math.max(0f, Math.min(1f, (R - 20 * dp) / (70 * dp)));
        p.setAlpha(255);
        p.setStyle(Paint.Style.FILL);
        float gR = (brown ? 3.5f : red ? 5.5f : giant ? 9 : white ? 7.5f : 7) * R * pulse;
        float gk = (1 - 0.5f * near) * (brown ? 0.55f : 1f);
        if (giant) { // a wide blue halo beyond the glow
            float hR = 13 * R * pulse;
            p.setShader(new RadialGradient(x, y, hR, new int[]{((int) (0x2A * gk) << 24) | 0x7FA8FF, ((int) (0x14 * gk) << 24) | 0x7FA8FF, 0}, new float[]{0.15f, 0.45f, 1.0f}, Shader.TileMode.CLAMP));
            c.drawCircle(x, y, hR, p);
        }
        p.setShader(new RadialGradient(x, y, gR, new int[]{((int) (0x66 * gk) << 24) | col, ((int) (0x24 * gk) << 24) | col, ((int) (0x0A * gk) << 24) | col, 0}, new float[]{0.1f, 0.25f, 0.5f, 1.0f}, Shader.TileMode.CLAMP));
        c.drawCircle(x, y, gR, p);
        p.setShader(null);
        if (R > 2 * dp && !brown) {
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
                    float len = (main ? 3.4f : 1.5f) * spikeK * R * pulse, w = (main ? 0.075f : 0.05f) * R;
                    float ca = (float) Math.cos(ang), sa = (float) Math.sin(ang);
                    float tx = x + ca * len, ty = y + sa * len;
                    path.reset();
                    path.moveTo(x - sa * w, y + ca * w);
                    path.lineTo(tx, ty);
                    path.lineTo(x + sa * w, y - ca * w);
                    path.close();
                    int a0 = (int) Math.min(255, (main ? 0x80 : 0x40) * spike * (red ? 0.6f : giant ? 1.3f : 1f));
                    p.setShader(new LinearGradient(x, y, tx, ty, new int[]{(a0 << 24) | 0xFFFFFF, ((a0 / 2) << 24) | col, col}, new float[]{0, 0.3f, 1}, Shader.TileMode.CLAMP));
                    c.drawPath(path, p);
                }
                p.setShader(null);
            }
        }
        if (R > 22 * dp && !brown) {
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
        if (brown) p.setShader(new RadialGradient(x, y, R, new int[]{lighten(disc), disc, darkenTo(disc, 0.6f), darkenTo(disc, 0.35f)}, new float[]{0.0f, 0.35f, 0.8f, 1.0f}, Shader.TileMode.CLAMP));
        else p.setShader(new RadialGradient(x, y, R, new int[]{-1, lighten(body.color), body.color, darkenTo(body.color, 0.62f)}, new float[]{0.0f, 0.3f, 0.8f, 1.0f}, Shader.TileMode.CLAMP));
        c.drawCircle(x, y, R, p);
        p.setShader(null);
        if (brown && R > 4 * dp) { // a brown dwarf's cloud bands, like a giant planet's
            c.save();
            clip.reset();
            clip.addCircle(x, y, R, Path.Direction.CW);
            c.clipPath(clip);
            Random br = new Random(seed * 13L + 5);
            for (float lat = -1.4f; lat < 1.4f; ) {
                float hh = 0.1f + 0.18f * br.nextFloat();
                p.setColor(br.nextBoolean() ? (0x46 << 24) | (darkenTo(disc, 0.45f) & 0xFFFFFF) : (0x30 << 24) | (lighten(disc) & 0xFFFFFF));
                c.drawRect(x - R, y + (float) Math.sin(lat) * R, x + R, y + (float) Math.sin(Math.min(1.57f, lat + hh)) * R, p);
                lat += hh + 0.04f * br.nextFloat();
            }
            c.restore();
        }
        if (R > 9 * dp && !brown) {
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
            // faculae: bright patches near the limb (their own stream, so the granulation's count can't move them)
            Random frnd = new Random(seed * 13L + 5);
            for (int i = 0; i < 8; i++) {
                float lon = frnd.nextFloat() * 6.283f + spin, lat = (frnd.nextFloat() * 2 - 1) * 1.0f;
                float cl = (float) Math.cos(lat), depth = cl * (float) Math.cos(lon);
                if (depth < 0.05f || depth > 0.5f) continue;
                float sx = x + (float) Math.sin(lon) * cl * R, sy = y + (float) Math.sin(lat) * R;
                float sz = (0.06f + 0.06f * frnd.nextFloat()) * R;
                p.setColor(((int) (40 * (1 - depth)) << 24) | 0xFFFFFF);
                rect.set(sx - sz * depth * 1.4f, sy - sz, sx + sz * depth * 1.4f, sy + sz);
                c.drawOval(rect, p);
            }
            // spots: groups of a big leading spot and a smaller follower, dark umbra in a lighter penumbra, foreshortened
            // toward the limb. Each star keeps its own pattern at every zoom (their own random stream), the groups are
            // spread evenly round it so about half always face us, and they fade in with size and out at the limb.
            Random srnd = new Random(seed * 31L + 11);
            int groups = red ? 5 : giant || white ? 3 : 4;
            float show = Math.max(0f, Math.min(1f, (R - 9 * dp) / (12 * dp)));
            float big = red ? 0.085f : giant || white ? 0.05f : 0.07f; // hotter stars: fewer, smaller, paler spots
            float ink = giant || white ? 0.55f : 1f;
            float off = srnd.nextFloat() * 6.283f;
            for (int i = 0; i < groups && show > 0; i++) {
                float lon0 = off + i * 6.283f / groups + (srnd.nextFloat() - 0.5f) * 0.6f + spin;
                float lat0 = ((i & 1) == 0 ? 1 : -1) * (0.18f + 0.35f * srnd.nextFloat()); // the active bands either side of the equator
                float sz0 = big * (0.8f + 0.5f * srnd.nextFloat()) * R;
                for (int j = 0; j < 2; j++) {
                    float lon = lon0 - j * 0.2f, lat = lat0 + j * 0.04f * Math.signum(lat0);
                    float cl = (float) Math.cos(lat), depth = cl * (float) Math.cos(lon);
                    if (depth <= 0) continue;
                    float fade = show * ink * Math.min(1f, depth / 0.3f);
                    float sx = x + (float) Math.sin(lon) * cl * R, sy = y + (float) Math.sin(lat) * R;
                    float sz = sz0 * (j == 0 ? 1f : 0.6f), sq = 0.25f + 0.75f * depth;
                    p.setColor(((int) (0x50 * fade) << 24) | 0x402010);
                    rect.set(sx - 1.9f * sz * sq, sy - 1.9f * sz, sx + 1.9f * sz * sq, sy + 1.9f * sz);
                    c.drawOval(rect, p);
                    p.setColor(((int) (0xA0 * fade) << 24) | 0x200C04);
                    rect.set(sx - sz * sq, sy - sz, sx + sz * sq, sy + sz);
                    c.drawOval(rect, p);
                }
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

    /** a white dwarf: the bare core of a dead star, Earth-sized, blazing blue-white and slowly cooling. Around it hangs the
     *  planetary nebula it shed: a ring of glowing gas (for some an hourglass), teal inside and red at the edge, with a fringe
     *  of cometary knots pointing away from the star. Its brightness flickers gently as it pulsates, and its crystallising
     *  core glints through the surface. R is the radius on screen */
    private void drawWhiteDwarf(Canvas c, Body body, float x, float y, float R, int frame) {
        Paint p = this.paint;
        float r = Math.max(R, 2.5f * this.dp), t = frame;
        java.util.Random rnd = new java.util.Random(body.seed ^ 0x5D3A7L);
        float tilt = rnd.nextFloat() * 180f, squash = 0.5f + 0.45f * rnd.nextFloat();
        boolean hourglass = rnd.nextInt(3) == 0;
        float nR = Math.max(34f * this.dp, Math.min(13f * r, 150f * this.dp + 5f * r)) * (1f + 0.02f * (float) Math.sin(t * 0.017f));
        float flick = 1f + 0.08f * (float) (Math.sin(t * 0.13f) * Math.sin(t * 0.031f + 1)); // it pulsates
        p.setStyle(Paint.Style.FILL);
        p.setColor(0xFF000000);
        // 1) the planetary nebula
        c.save();
        c.rotate(tilt + t * 0.003f, x, y);
        if (hourglass) {
            for (int s = -1; s <= 1; s += 2) { // two lobes blown out along the axis
                float lx = x + s * nR * 0.5f, lr = nR * 0.62f;
                c.save();
                c.scale(1f, 0.6f, lx, y);
                p.setShader(new RadialGradient(lx, y, lr, new int[]{(0x12 << 24) | 0x8FF0E8, (0x26 << 24) | 0x5ED6D0, (0x3A << 24) | 0xFF7060, (0x14 << 24) | 0xC03850, 0}, new float[]{0f, 0.55f, 0.8f, 0.92f, 1f}, Shader.TileMode.CLAMP));
                c.drawCircle(lx, y, lr, p);
                c.restore();
            }
            c.save(); // the pinched waist: a bright torus seen nearly edge-on
            c.scale(0.28f, 1f, x, y);
            float wr = nR * 0.42f;
            p.setShader(new RadialGradient(x, y, wr, new int[]{0, (0x20 << 24) | 0x7FE8E0, (0x70 << 24) | 0xA8F4EC, (0x40 << 24) | 0xFF8A70, 0}, new float[]{0f, 0.55f, 0.75f, 0.88f, 1f}, Shader.TileMode.CLAMP));
            c.drawCircle(x, y, wr, p);
            c.restore();
        } else {
            c.scale(1f, squash, x, y);
            p.setShader(new RadialGradient(x, y, nR, new int[]{(0x16 << 24) | 0xA8F4FF, (0x2A << 24) | 0x5ED8D0, (0x5A << 24) | 0x7FE4CC, (0x4C << 24) | 0xFF7A5C, (0x22 << 24) | 0xD04050, 0}, new float[]{0f, 0.4f, 0.56f, 0.72f, 0.86f, 1f}, Shader.TileMode.CLAMP));
            c.drawCircle(x, y, nR, p);
            p.setShader(null);
            // cometary knots on the inner edge of the ring, tails pointing away from the star
            p.setStyle(Paint.Style.STROKE);
            p.setStrokeCap(Paint.Cap.ROUND);
            int n = 64;
            float kw = Math.min(nR * 0.01f, 1.6f * this.dp);
            for (int k = 0; k < n; k++) {
                double a = (k + rnd.nextFloat() * 0.8f) * 2 * Math.PI / n;
                float rr = nR * (0.5f + 0.1f * rnd.nextFloat()), len = nR * (0.04f + 0.07f * rnd.nextFloat());
                float ca = (float) Math.cos(a), sa = (float) Math.sin(a);
                float tw = 0.6f + 0.4f * (float) Math.sin(t * 0.04f + k * 1.7f);
                p.setStrokeWidth(Math.max(1f, kw));
                p.setColor(((int) (0x38 * tw) << 24) | 0xFF8A68);
                c.drawLine(x + ca * rr, y + sa * rr, x + ca * (rr + len), y + sa * (rr + len), p);
                p.setStrokeWidth(Math.max(1.2f, kw * 1.6f));
                p.setColor(((int) (0x90 * tw) << 24) | 0xFFD8C0);
                c.drawPoint(x + ca * rr, y + sa * rr, p);
            }
            p.setStrokeCap(Paint.Cap.BUTT);
            p.setStyle(Paint.Style.FILL);
        }
        c.restore();
        p.setColor(0xFF000000);
        // 2) the star's own glow, and its diffraction spikes
        float gR = Math.max(9f * r, 22f * this.dp) * flick;
        p.setShader(new RadialGradient(x, y, gR, new int[]{(Math.min(255, (int) (0xE0 * flick)) << 24) | 0xF4F8FF, (0x60 << 24) | 0xB8D4FF, (0x18 << 24) | 0x8CB4FF, 0}, new float[]{0f, 0.1f, 0.35f, 1f}, Shader.TileMode.CLAMP));
        c.drawCircle(x, y, gR, p);
        p.setShader(null);
        needles(c, x, y, Math.min(gR * 1.1f, 16f * r), Math.max(1f, Math.min(0.15f * r, 2.5f * this.dp)), (int) (0x58 * flick), 0xD8E8FF);
        // 3) the disc: white-hot, a touch of blue at the limb, a crisp rim
        p.setStyle(Paint.Style.FILL);
        p.setColor(0xFF000000);
        p.setShader(new RadialGradient(x - r * 0.25f, y - r * 0.25f, r * 1.3f, new int[]{0xFFFFFFFF, 0xFFF0F6FF, 0xFFC4D6F4, 0xFF8EA8DC}, new float[]{0f, 0.4f, 0.8f, 1f}, Shader.TileMode.CLAMP));
        c.drawCircle(x, y, r, p);
        p.setShader(null);
        p.setStyle(Paint.Style.STROKE);
        p.setStrokeWidth(Math.max(1f, 0.08f * r));
        p.setColor(0xB0E8F2FF);
        c.drawCircle(x, y, r, p);
        // 4) glints from the crystallising core: tiny four-point sparkles that come and go
        if (r >= 8f * this.dp) {
            p.setStrokeWidth(Math.max(1f, 0.03f * r));
            for (int k = 0; k < 4; k++) {
                double a = rnd.nextFloat() * 2 * Math.PI;
                float d = r * 0.7f * (float) Math.sqrt(rnd.nextFloat());
                float gx = x + (float) Math.cos(a) * d, gy = y + (float) Math.sin(a) * d;
                float v = (float) Math.pow(Math.max(0, Math.sin(t * 0.07f + k * 2.3f)), 10);
                if (v < 0.05f) continue;
                float l = r * 0.2f * v;
                p.setColor(((int) (0xF0 * v) << 24) | 0xFFFFFF);
                c.drawLine(gx - l, gy, gx + l, gy, p);
                c.drawLine(gx, gy - l, gx, gy + l, p);
                p.setColor(((int) (0x90 * v) << 24) | 0xC8E0FF);
                c.drawLine(gx - l * 0.5f, gy - l * 0.5f, gx + l * 0.5f, gy + l * 0.5f, p);
                c.drawLine(gx - l * 0.5f, gy + l * 0.5f, gx + l * 0.5f, gy - l * 0.5f, p);
            }
        }
        p.setStyle(Paint.Style.FILL);
    }

    /** a neutron star. A pulsar (cyan) spins fast: two lighthouse beams sweep round, the star flashes each time one points
     *  our way, and a wind nebula glows around it. A magnetar (violet) spins slowly and now and then throws off an outburst
     *  ring. No field lines are drawn. The one pulsar/magnetar hybrid in a galaxy does both at once and harder: fast violet beams
     *  that stutter, a violet wind nebula, bursts far more often. R is the star's radius on screen */
    private void drawNeutronStar(Canvas c, Body body, float x, float y, float R, int frame) {
        Paint p = this.paint;
        float r = Math.max(R, 2.5f * this.dp), t = frame;
        boolean hyb = body.hybrid, mag = body.magnetar || hyb;
        int sd = (int) (body.seed & 1023);
        int beamCol = hyb ? 0xDDB4FF : mag ? 0xC69CFF : 0x9FE4FF, glowCol = mag ? 0xC69CFF : 0x8FD8FF, core = hyb ? 0xE4CCFF : mag ? 0xC69CFF : 0xDDF6FF; // a magnetar stays violet through and through
        // the spin: a pulsar turns fast, a magnetar slowly; the hybrid fast, with glitches that jolt it ahead
        float rot = (hyb ? t * 0.1f + 0.6f * (float) Math.floor((t + sd) / 170f) : mag ? t * 0.012f : t * 0.12f) + sd * 0.1f;
        float pulse = (float) Math.pow(Math.max(0, Math.cos(2 * (rot - Math.PI / 2))), mag && !hyb ? 6 : 28); // a beam swings past us
        p.setStyle(Paint.Style.FILL);
        p.setColor(0xFF000000);
        // the glow, and for a pulsar a wind nebula: a soft tilted torus of particles blown off the star
        float gR = Math.max(12f * r, 24f * this.dp);
        p.setShader(new RadialGradient(x, y, gR, new int[]{(0x70 << 24) | core, (0x2A << 24) | glowCol, (0x0C << 24) | glowCol, 0}, new float[]{0f, 0.12f, 0.4f, 1f}, Shader.TileMode.CLAMP));
        c.drawCircle(x, y, gR, p);
        if (!mag || hyb) {
            float nR = 5.5f * r;
            c.save();
            c.rotate((float) Math.toDegrees(rot * 0.02f) + sd, x, y);
            c.scale(1f, 0.42f, x, y);
            p.setShader(new RadialGradient(x, y, nR, new int[]{0, 0, (0x40 << 24) | (hyb ? 0xC8A0FF : 0x9FE4FF), (0x14 << 24) | (hyb ? 0x8E6CF0 : 0x6FA8FF), 0}, new float[]{0f, 0.45f, 0.62f, 0.8f, 1f}, Shader.TileMode.CLAMP));
            c.drawCircle(x, y, nR, p);
            c.restore();
        }
        // outbursts: a shock ring thrown off the star, swelling and fading (a magnetar now and then, the hybrid often)
        if (mag) {
            float period = hyb ? 150f : 260f;
            for (int k = 0; k < (hyb ? 2 : 1); k++) {
                float u = ((t + sd * 7 + k * period / 2) % period) / period;
                if (u > 0.55f) continue;
                float q = u / 0.55f, br = r * (1.5f + 13f * q);
                int a = (int) (150 * (1 - q) * (1 - q));
                p.setStyle(Paint.Style.STROKE);
                p.setStrokeWidth(Math.max(1.5f, r * (0.5f + 1.2f * q)));
                p.setShader(new RadialGradient(x, y, br + r, new int[]{0, (a << 24) | (k == 0 ? 0xD8B8FF : 0xF0C8FF), 0}, new float[]{Math.max(0f, (br - r) / (br + r)), br / (br + r), 1f}, Shader.TileMode.CLAMP));
                c.drawCircle(x, y, br, p);
                p.setStyle(Paint.Style.FILL);
            }
        }
        p.setShader(null);
        // the beams: soft cones from the magnetic poles, a bright core down each, flickering
        float L = Math.max(80f * r, 170f * this.dp);
        float flick = hyb ? 0.55f + 0.45f * (float) Math.abs(Math.sin(t * 0.37f) * Math.sin(t * 0.11f + 1)) : 0.88f + 0.12f * (float) Math.sin(t * 0.5f);
        float beamA = (mag && !hyb ? 0.85f : 1f) * flick;
        for (int j = 0; j < 2; j++) {
            float ang = rot + j * (float) Math.PI, ca = (float) Math.cos(ang), sa = (float) Math.sin(ang), nx = -sa, ny = ca;
            float tx = x + ca * L, ty = y + sa * L;
            for (int layer = 0; layer < 3; layer++) {
                float w = (layer == 0 ? 3.2f : layer == 1 ? 1.5f : 0.4f) * r, w0 = (layer == 0 ? 0.6f : layer == 1 ? 0.4f : 0.18f) * r; // slim cones
                path.reset();
                path.moveTo(x + nx * w0, y + ny * w0);
                path.lineTo(tx + nx * w, ty + ny * w);
                path.lineTo(tx - nx * w, ty - ny * w);
                path.lineTo(x - nx * w0, y - ny * w0);
                path.close();
                int a0 = (int) ((layer == 0 ? 0x30 : layer == 1 ? 0x58 : 0xD0) * beamA);
                int c0 = layer == 2 ? (hyb ? 0xF8EEFF : mag ? 0xE8D8FF : 0xF4FCFF) : beamCol;
                p.setShader(new LinearGradient(x, y, tx, ty, new int[]{(a0 << 24) | c0, ((a0 / 2) << 24) | beamCol, ((a0 / 6) << 24) | (hyb && layer == 0 ? 0xC69CFF : beamCol), 0}, new float[]{0f, 0.12f, 0.45f, 1f}, Shader.TileMode.CLAMP));
                c.drawPath(path, p);
            }
        }
        p.setShader(null);
        p.setStyle(Paint.Style.FILL);
        // the star: white-hot, with hot spots at the magnetic poles
        p.setColor(0xFF000000);
        p.setShader(new RadialGradient(x - 0.25f * r, y - 0.25f * r, 1.3f * r, new int[]{-1, 0xFF000000 | core, 0xFF000000 | (mag ? 0x9C7CE8 : 0x6FB8E8)}, new float[]{0f, 0.5f, 1f}, Shader.TileMode.CLAMP));
        c.drawCircle(x, y, r, p);
        for (int j = 0; j < 2; j++) {
            float hx = x + (float) Math.cos(rot + j * Math.PI) * 0.62f * r, hy = y + (float) Math.sin(rot + j * Math.PI) * 0.62f * r, hr = 0.42f * r;
            p.setShader(new RadialGradient(hx, hy, hr, new int[]{0xF0FFFFFF, 0x60FFFFFF, 0}, new float[]{0f, 0.4f, 1f}, Shader.TileMode.CLAMP));
            c.drawCircle(hx, hy, hr, p);
        }
        // the pulse: a flash each time a beam swings past
        if (pulse > 0.02f) {
            float fR = r * (3f + 5f * pulse);
            int fa = (int) (230 * pulse);
            p.setShader(new RadialGradient(x, y, fR, new int[]{(fa << 24) | 0xFFFFFF, ((fa / 3) << 24) | beamCol, 0}, new float[]{0f, 0.25f, 1f}, Shader.TileMode.CLAMP));
            c.drawCircle(x, y, fR, p);
        }
        p.setShader(null);
    }

    /** a black hole: a soft glow; the accretion disc seen nearly edge-on, its far half behind the hole and its near half
     *  across it, the side turning toward us brighter; the far half's light bent up over the shadow and, fainter, under it;
     *  a thin photon ring hugging the shadow; and hot clumps that orbit faster the closer in they are. R is the shadow's radius.
     *  A supermassive one is its own sight: a wide, thin, blue-white and violet disc that turns slowly, twin jets from its
     *  poles with knots running out along them, and a swarm of stars on tilted orbits around it */
    private void drawBlackHole(Canvas c, Body body, float x, float y, float R, float t) {
        Paint p = this.paint;
        boolean big = body.m >= 400000.0d;
        float r = Math.max(R, 3.0f * this.dp);
        float rin = 1.4f * r, rout = (big ? 5.6f : 4.4f) * r, k = big ? 0.15f : 0.2f; // k: how flat the disc looks
        p.setStyle(Paint.Style.FILL);
        p.setColor(0xFF000000);
        float gR = (big ? 9f : 7.5f) * r;
        p.setShader(new RadialGradient(x, y, gR, big ? new int[]{0x30A8B8FF, 0x30A8B8FF, 0x109078FF, 0x046050C0, 0} : new int[]{0x30FFB070, 0x30FFB070, 0x10FF9050, 0x04C07060, 0},
                new float[]{0f, 0.18f, 0.35f, 0.6f, 1f}, Shader.TileMode.CLAMP));
        c.drawCircle(x, y, gR, p);
        p.setShader(null);
        if (big) { // a faint, wide torus of gas far out around the disc
            float oR = 8.5f * r;
            c.save();
            c.scale(1f, 0.17f, x, y);
            p.setShader(new RadialGradient(x, y, oR, new int[]{0, 0, 0x228870E8, 0x0C6048C0, 0}, new float[]{0f, 0.62f, 0.78f, 0.9f, 1f}, Shader.TileMode.CLAMP));
            c.drawCircle(x, y, oR, p);
            c.restore();
            p.setShader(null);
        }
        if (big) jets(c, body, x, y, r, t);
        if (big) swarm(c, body, x, y, r, t, false);
        c.save();
        c.clipRect(x - gR, y - gR, x + gR, y);
        discHalf(c, body, x, y, r, rin, rout, k, t, big);
        c.restore();
        // the far half's light, bent around the hole: an arch over the top, fading to a faint one beneath
        float lR = 1.75f * r;
        p.setColor(0xFF000000);
        p.setShader(new ComposeShader(
                new RadialGradient(x, y, lR, big ? new int[]{0, 0, 0xFFF4F8FF, 0xE0B8C8FF, 0x608060E0, 0} : new int[]{0, 0, 0xFFFFF0D8, 0xE0FFC070, 0x60E07030, 0},
                        new float[]{0f, 1.0f / 1.75f, 1.08f / 1.75f, 1.26f / 1.75f, 1.5f / 1.75f, 1f}, Shader.TileMode.CLAMP),
                new LinearGradient(x, y - lR, x, y + lR, new int[]{0xFFFFFFFF, 0xFFFFFFFF, 0x50FFFFFF, 0x50FFFFFF}, new float[]{0f, 0.42f, 0.62f, 1f}, Shader.TileMode.CLAMP),
                PorterDuff.Mode.DST_IN));
        if (big) p.setAlpha((int) (255 * (0.86f + 0.14f * (float) Math.sin(t * 0.07f)))); // it shimmers
        c.drawCircle(x, y, lR, p);
        p.setAlpha(255);
        p.setShader(null);
        // the shadow, and the photon ring at its edge
        p.setColor(0xFF000000);
        c.drawCircle(x, y, r, p);
        float pR = 1.12f * r;
        p.setShader(new RadialGradient(x, y, pR, new int[]{0, 0, big ? 0xF0F4F8FF : 0xF0FFF6E6, big ? 0x60B0C0FF : 0x60FFD8A0, 0}, new float[]{0f, 0.88f, 0.915f, 0.95f, 1f}, Shader.TileMode.CLAMP));
        c.drawCircle(x, y, pR, p);
        p.setShader(null);
        c.save();
        c.clipRect(x - gR, y, x + gR, y + gR);
        discHalf(c, body, x, y, r, rin, rout, k, t, big);
        c.restore();
        if (big) swarm(c, body, x, y, r, t, true);
    }

    /** a supermassive black hole's jets, alive: each a breathing cone of light from a pole, two strands twisting round each
     *  other along it, flickering knots racing outward, a lobe swelling where it breaks up, and a flare where it launches.
     *  The spin axis leans a little and slowly precesses */
    private void jets(Canvas c, Body body, float x, float y, float r, float t) {
        Paint p = this.paint;
        int sd = (int) (body.seed & 255);
        float tilt = 0.12f * ((body.seed & 15) / 15f - 0.5f) + 0.05f * (float) Math.sin(t * 0.004f + sd);
        float L = 8.5f * r * (1f + 0.04f * (float) Math.sin(t * 0.021f + sd));
        float pulse = 0.8f + 0.2f * (float) Math.sin(t * 0.055f + sd);
        for (int j = 0; j < 2; j++) {
            float ang = (float) (j == 0 ? -Math.PI / 2 : Math.PI / 2) + tilt;
            float ca = (float) Math.cos(ang), sa = (float) Math.sin(ang), nx = -sa, ny = ca;
            float bx = x + ca * 0.6f * r, by = y + sa * 0.6f * r, tx = x + ca * L, ty = y + sa * L;
            float fade = j == 0 ? 1f : 0.8f; // the lower jet points a little toward us, behind the near disc
            p.setStyle(Paint.Style.FILL);
            p.setColor(0xFF000000);
            // the sheath: nested cones, wide, faint and violet to slim, bright and white, so the edges are soft
            for (int layer = 0; layer < 3; layer++) {
                float w0 = (layer == 0 ? 0.3f : layer == 1 ? 0.14f : 0.05f) * r, w1 = (layer == 0 ? 1.05f : layer == 1 ? 0.5f : 0.15f) * r;
                path.reset();
                path.moveTo(bx + nx * w0, by + ny * w0);
                path.lineTo(tx + nx * w1, ty + ny * w1);
                path.lineTo(tx - nx * w1, ty - ny * w1);
                path.lineTo(bx - nx * w0, by - ny * w0);
                path.close();
                int a0 = (int) ((layer == 0 ? 0x44 : layer == 1 ? 0x70 : 0xF0) * fade * (layer == 2 ? pulse : 0.75f + 0.25f * pulse));
                int c0 = layer == 0 ? 0xD0A8FF : 0xF0F4FF, c1 = layer == 0 ? 0x9868F8 : 0xB0BCFF;
                p.setShader(new LinearGradient(bx, by, tx, ty, new int[]{(a0 << 24) | c0, ((a0 / 2) << 24) | c1, ((a0 / 6) << 24) | 0x7848D0, 0},
                        new float[]{0f, 0.25f, 0.62f, 1f}, Shader.TileMode.CLAMP));
                c.drawPath(path, p);
            }
            // two strands twisting round each other, the twist running outward
            p.setStyle(Paint.Style.STROKE);
            p.setStrokeCap(Paint.Cap.ROUND);
            p.setStrokeJoin(Paint.Join.ROUND);
            p.setStrokeWidth(Math.max(1f, 0.055f * r));
            int sa0 = (int) (0xD8 * fade * pulse);
            for (int s = 0; s < 2; s++) {
                path.reset();
                for (int n = 0; n <= 40; n++) {
                    float u = n / 40f, d = 0.9f * r + u * (L - 0.9f * r), w = (0.06f + 0.42f * u) * r;
                    float off = w * (float) Math.sin(u * 16f - t * 0.14f + s * Math.PI + j);
                    float px = x + ca * d + nx * off, py = y + sa * d + ny * off;
                    if (n == 0) path.moveTo(px, py);
                    else path.lineTo(px, py);
                }
                p.setShader(new LinearGradient(bx, by, tx, ty, new int[]{(sa0 << 24) | 0xF4F8FF, ((sa0 / 2) << 24) | 0xC8B8FF, 0}, new float[]{0f, 0.45f, 1f}, Shader.TileMode.CLAMP));
                c.drawPath(path, p);
            }
            p.setStrokeCap(Paint.Cap.BUTT);
            p.setStyle(Paint.Style.FILL);
            // knots: bright, stretched blobs racing outward, flickering, spreading and fading as they go
            for (int i = 0; i < 6; i++) {
                float u = ((t * 0.005f + i / 6f + j * 0.37f + sd / 255f) % 1f + 1f) % 1f;
                float d = 0.9f * r + u * (L - 0.9f * r), kr = (0.2f + 0.3f * u) * r;
                float flick = 0.7f + 0.3f * (float) Math.sin(t * 0.31f + i * 2.3f + j);
                int ka = (int) (255 * (float) Math.sqrt(1 - u) * (1 - u * 0.4f) * fade * flick);
                if (ka <= 0) continue;
                c.save();
                c.translate(x + ca * d, y + sa * d);
                c.rotate((float) Math.toDegrees(ang));
                c.scale(2.2f, 1f);
                p.setShader(new RadialGradient(0, 0, kr, new int[]{(ka << 24) | 0xFFFFFF, ((ka / 2) << 24) | 0xC0C8FF, ((ka / 6) << 24) | 0x9070F0, 0}, new float[]{0f, 0.3f, 0.65f, 1f}, Shader.TileMode.CLAMP));
                c.drawCircle(0, 0, kr, p);
                c.restore();
            }
            // where it breaks up: a soft lobe that swells and fades
            float lr = (0.9f + 0.25f * (float) Math.sin(t * 0.03f + j)) * r;
            int la = (int) (0x50 * fade * pulse);
            p.setShader(new RadialGradient(tx, ty, lr, new int[]{(la << 24) | 0xD0C0FF, ((la / 3) << 24) | 0x8060E0, 0}, new float[]{0f, 0.4f, 1f}, Shader.TileMode.CLAMP));
            c.drawCircle(tx, ty, lr, p);
            // where it launches: a flare at the pole, pulsing
            float fx = x + ca * 1.15f * r, fy = y + sa * 1.15f * r, fr = (0.6f + 0.25f * pulse) * r;
            int fa = (int) (0xE0 * fade * pulse);
            p.setShader(new RadialGradient(fx, fy, fr, new int[]{(fa << 24) | 0xFFFFFF, ((fa / 3) << 24) | 0xC8D0FF, 0}, new float[]{0f, 0.3f, 1f}, Shader.TileMode.CLAMP));
            c.drawCircle(fx, fy, fr, p);
        }
        p.setShader(null);
    }

    /** the stars that swarm a supermassive black hole on tilted orbits, quicker close in; front: the halves nearer us,
     *  drawn over the disc, else the far halves, drawn behind it */
    private void swarm(Canvas c, Body body, float x, float y, float r, float t, boolean front) {
        Paint p = this.paint;
        Random rnd = new Random(body.seed * 31L + 3);
        p.setStyle(Paint.Style.FILL);
        for (int i = 0; i < 12; i++) {
            float a = (2.2f + 4.4f * rnd.nextFloat()) * r, squash = 0.15f + 0.5f * rnd.nextFloat();
            float psi = (rnd.nextFloat() - 0.5f) * 1.6f, ph = (i + 0.6f * rnd.nextFloat()) * 6.283f / 12f * 5f, size = 0.6f + 0.6f * rnd.nextFloat();
            int col = rnd.nextBoolean() ? 0xF4F8FF : 0xFFE8C8;
            float th = ph - t * 0.004f * (float) Math.pow(2.2f * r / a, 1.5);
            float ox = (float) Math.cos(th) * a, oy = (float) Math.sin(th) * a * squash;
            if ((oy > 0) != front) continue;
            float cp = (float) Math.cos(psi), sp = (float) Math.sin(psi);
            float sx = x + ox * cp - oy * sp, sy = y + ox * sp + oy * cp;
            if (!front && (sx - x) * (sx - x) + (sy - y) * (sy - y) < 1.2f * r * 1.2f * r) continue; // hidden behind the hole
            float sr = Math.max(1.1f, 0.05f * r) * size * (0.8f + 0.2f * (float) Math.sin(t * 0.09f + i * 1.7f)); // twinkling
            p.setColor(0xFF000000);
            p.setShader(new RadialGradient(sx, sy, sr * 4, new int[]{0xFF000000 | col, 0x50000000 | col, 0}, new float[]{0f, 0.25f, 1f}, Shader.TileMode.CLAMP));
            c.drawCircle(sx, sy, sr * 4, p);
        }
        p.setShader(null);
    }

    /** the accretion disc, drawn flattened: a smooth glow from a white-hot inner edge out to dull red (blue-white to violet
     *  for a supermassive one), brighter on the left (coming toward us) than the right, faint lanes between orbits, and hot
     *  clumps trailing glowing tails */
    private void discHalf(Canvas c, Body body, float x, float y, float r, float rin, float rout, float k, float t, boolean big) {
        Paint p = this.paint;
        c.save();
        c.scale(1f, k, x, y);
        float a = rin / rout, s = 1 - a;
        p.setStyle(Paint.Style.FILL);
        p.setColor(0xFF000000);
        p.setShader(new ComposeShader(
                new RadialGradient(x, y, rout, big ? new int[]{0, 0, 0xFFF6F8FF, 0xFCC8D8FF, 0xD89A88F8, 0x705840B8, 0} : new int[]{0, 0, 0xFFFFF8EC, 0xFCFFD490, 0xD8F89850, 0x70C05028, 0},
                        new float[]{0f, a - 0.006f, a, a + s * 0.16f, a + s * 0.42f, a + s * 0.72f, 1f}, Shader.TileMode.CLAMP),
                new LinearGradient(x - rout, y, x + rout, y, new int[]{0xFFFFFFFF, 0xD8FFFFFF, 0x58FFFFFF}, null, Shader.TileMode.CLAMP),
                PorterDuff.Mode.DST_IN));
        c.drawCircle(x, y, rout, p);
        p.setShader(null);
        Random rnd = new Random(body.seed);
        p.setStyle(Paint.Style.STROKE);
        p.setStrokeCap(Paint.Cap.BUTT);
        // lanes: thin, faint, darker rings between the orbits
        for (int i = 0; i < 4; i++) {
            float q = rin + (rout - rin) * (0.16f + 0.19f * i + 0.06f * rnd.nextFloat());
            p.setStrokeWidth(Math.max(1f, (0.03f + 0.03f * rnd.nextFloat()) * r));
            p.setColor(((int) (0x30 * (1 - 0.15f * i)) << 24) | (big ? 0x1C1048 : 0x3A1406));
            c.drawCircle(x, y, q, p);
        }
        // hot clumps: a bright head and a tail fading behind it, orbiting faster further in
        int head0 = big ? 0xF4F8FF : 0xFFF4DC, tail0 = big ? 0xB0C0FF : 0xFFD090;
        for (int i = 0; i < 9; i++) {
            float u = rnd.nextFloat(), q = rin + (rout - rin) * (0.05f + 0.6f * u);
            float speed = (big ? 1.2f : 2.6f) * (float) Math.pow(rin / q, 1.5);
            float sweep = 26f + 34f * rnd.nextFloat();
            float head = (((rnd.nextFloat() * 360f - t * speed) % 360f) + 360f) % 360f;
            float mid = (float) Math.toRadians(head + sweep / 2);
            float bright = (0.62f - 0.38f * (float) Math.cos(mid)) * (1 - 0.6f * (q - rin) / (rout - rin));
            int al = (int) Math.min(255, 230 * bright);
            SweepGradient tail = new SweepGradient(x, y, new int[]{al << 24 | head0, al << 24 | head0, tail0, tail0}, new float[]{0f, 0.15f * sweep / 360f, sweep / 360f, 1f});
            Matrix m = new Matrix();
            m.setRotate(head, x, y);
            tail.setLocalMatrix(m);
            p.setColor(0xFF000000);
            p.setShader(tail);
            p.setStrokeWidth(Math.max(1f, (0.05f + 0.05f * rnd.nextFloat()) * r));
            rect.set(x - q, y - q, x + q, y + q);
            c.drawArc(rect, head, sweep, false, p);
        }
        p.setShader(null);
        p.setStyle(Paint.Style.FILL);
        c.restore();
    }

    static int lighten(int i) {
        return Color.argb(Color.alpha(i), Math.min(255, Color.red(i) + 70), Math.min(255, Color.green(i) + 70), Math.min(255, Color.blue(i) + 70));
    }

    static int darkenTo(int i, float f) {
        return Color.argb(Color.alpha(i), (int) (Color.red(i) * f), (int) (Color.green(i) * f), (int) (Color.blue(i) * f));
    }
}
