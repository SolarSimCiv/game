package net.notaglitch.SolarSim;
import net.notaglitch.SolarSim.JavaRandom;
import android.graphics.Color;

// Browser-only subset. Algorithms are extracted verbatim from Body.java.
final class Body {
    static final int P_ROCKY=0, P_DESERT=1, P_OCEAN=2, P_TERRAN=3, P_ICE=4,
        P_LAVA=5, P_TOXIC=6, P_GAS=7, P_ICEGIANT=8, P_COMET=9, P_BIO=10;
    static final double STAR_K=1.5d, GAS_K=1.5d, ICE_K=1.2d, MOON_K=1.1d;
    private static final double[] SC_LOGM = {2.7d, 3.15d, 3.5d, 3.75d, 4.0d, 4.3d, 4.5d, 4.7d};
    private static final int[] SC_RGB = {0xB04A3C, 0xFF5A3A, 0xFF7840, 0xFFA04A, 0xFFCC6A, 0xFFF0C8, 0xF2F4FF, 0x9CBCFF};
    double m, r, k=0.5d;
    long seed;
    Materials.Comp comp;
    Object lore;
    boolean moon, debris, star, blackHole, magnetar, hybrid, rings;
    int ptype, stype, impactor;
    String typeName(){return star ? (blackHole ? "Black hole" : "Star") :
        (ptype==P_TERRAN ? "Terran" : ptype==P_BIO ? "Living world" : "Planet");}
    Body(String name,double x,double y,double vx,double vy,double mass,int color,boolean isStar){
        this.m=mass;this.star=isStar;updateRadius();
    }
    Body type(int type){this.ptype=type;updateRadius();return this;}
    double physR(){return moon && !debris && !star ? typeK(ptype,k)*Math.cbrt(m) : r;}
    void updateRadius(){r=star ? STAR_K*(m>=40000.0d?1.33d:1.0d)*Math.cbrt(m)
        : (moon&&!debris?Math.max(k,MOON_K):typeK(ptype,k))*Math.cbrt(m);}
    static double typeK(int ptype, double k) {
        if (ptype == 7) {
            return Math.max(k, GAS_K);
        }
        if (ptype == 8) {
            return Math.max(k, ICE_K);
        }
        return k;
    }

    public static int starColor(double d) {
        double dLog10 = Math.log10(Math.max(1.0d, d));
        if (dLog10 <= SC_LOGM[0]) {
            return SC_RGB[0] | (-16777216);
        }
        for (int i = 1; i < SC_LOGM.length; i++) {
            if (dLog10 <= SC_LOGM[i]) {
                double d2 = (dLog10 - SC_LOGM[i - 1]) / (SC_LOGM[i] - SC_LOGM[i - 1]);
                int i2 = SC_RGB[i - 1];
                int i3 = SC_RGB[i];
                return ((int) ((((double) (i3 & 255)) * d2) + (((double) (i2 & 255)) * (1.0d - d2)))) | (((int) ((((double) ((i2 >> 16) & 255)) * (1.0d - d2)) + (((double) ((i3 >> 16) & 255)) * d2))) << 16) | (-16777216) | (((int) ((((double) ((i2 >> 8) & 255)) * (1.0d - d2)) + (((double) ((i3 >> 8) & 255)) * d2))) << 8);
            }
        }
        return SC_RGB[SC_RGB.length - 1] | (-16777216);
    }

    static int hsv(float f, float f2, float f3) {
        return Color.HSVToColor(new float[]{((f % 360.0f) + 360.0f) % 360.0f, f2, f3});
    }

    public static int planetColor(int i, JavaRandom random) {
        float fNextFloat = random.nextFloat();
        float fNextFloat2 = random.nextFloat();
        float fNextFloat3 = random.nextFloat();
        switch (i) {
            // each type has a few kinds, so two worlds of one type rarely look alike (still three draws, so the
            // random sequence that builds a system is unchanged)
            case 0: // grey moon-rock, rust, dark basalt or pale chalk
                if (fNextFloat < 0.4f) return hsv(25.0f + (fNextFloat2 * 20.0f), 0.04f + (fNextFloat2 * 0.1f), 0.52f + (fNextFloat3 * 0.22f));
                if (fNextFloat < 0.7f) return hsv(10.0f + (fNextFloat2 * 14.0f), 0.32f + (fNextFloat3 * 0.12f), 0.46f + (fNextFloat3 * 0.14f));
                if (fNextFloat < 0.88f) return hsv(20.0f + (fNextFloat2 * 25.0f), 0.08f + (fNextFloat2 * 0.1f), 0.3f + (fNextFloat3 * 0.12f));
                return hsv(38.0f + (fNextFloat2 * 12.0f), 0.12f + (fNextFloat3 * 0.1f), 0.74f + (fNextFloat3 * 0.1f));
            case 1: // red, orange dunes or pale sand
                if (fNextFloat < 0.2f) return hsv(6.0f + (fNextFloat2 * 10.0f), 0.55f + (fNextFloat3 * 0.15f), 0.7f + (fNextFloat3 * 0.12f));
                if (fNextFloat > 0.75f) return hsv(36.0f + (fNextFloat2 * 10.0f), 0.3f + (fNextFloat3 * 0.14f), 0.84f + (fNextFloat3 * 0.1f));
                return hsv((fNextFloat * 25.0f) + 15.0f, (fNextFloat2 * 0.2f) + 0.45f, (fNextFloat3 * 0.15f) + 0.75f);
            case 2:
                return hsv((fNextFloat * 25.0f) + 198.0f, (fNextFloat2 * 0.15f) + 0.65f, (fNextFloat3 * 0.2f) + 0.5f);
            case 3:
                return hsv((fNextFloat * 15.0f) + 205.0f, 0.7f, (fNextFloat3 * 0.15f) + 0.55f);
            case P_ICE /* 4 */: // blue-white, stained cream-pink by tholins, or old grey-blue ice
                if (fNextFloat < 0.6f) return hsv((fNextFloat2 * 25.0f) + 185.0f, (fNextFloat2 * 0.15f) + 0.06f, (fNextFloat3 * 0.1f) + 0.88f);
                if (fNextFloat < 0.85f) return hsv(14.0f + (fNextFloat2 * 22.0f), 0.14f + (fNextFloat3 * 0.12f), 0.84f + (fNextFloat3 * 0.1f));
                return hsv(195.0f + (fNextFloat2 * 15.0f), 0.18f + (fNextFloat3 * 0.1f), 0.7f + (fNextFloat3 * 0.12f));
            case P_LAVA /* 5 */:
                return hsv((fNextFloat * 30.0f) + 10.0f, 0.6f, 0.6f);
            case P_TOXIC /* 6 */: // sulfur yellow, acid green or a murky olive smog
                if (fNextFloat < 0.45f) return hsv(50.0f + (fNextFloat2 * 16.0f), (fNextFloat2 * 0.2f) + 0.5f, (fNextFloat3 * 0.1f) + 0.8f);
                if (fNextFloat < 0.75f) return hsv(74.0f + (fNextFloat2 * 20.0f), 0.5f + (fNextFloat3 * 0.15f), 0.68f + (fNextFloat3 * 0.12f));
                return hsv(56.0f + (fNextFloat2 * 12.0f), 0.45f + (fNextFloat3 * 0.15f), 0.5f + (fNextFloat3 * 0.12f));
            case P_GAS /* 7 */:
                return fNextFloat < 0.7f ? hsv((fNextFloat2 * 28.0f) + 18.0f, (fNextFloat3 * 0.25f) + 0.35f, (fNextFloat * 0.15f) + 0.8f) : hsv(360.0f * fNextFloat2, 0.35f + (fNextFloat3 * 0.2f), 0.82f);
            case P_ICEGIANT /* 8 */: // pale cyan, or a deep blue
                if (fNextFloat < 0.5f) return hsv(172.0f + (fNextFloat2 * 22.0f), (fNextFloat2 * 0.2f) + 0.3f, (fNextFloat3 * 0.12f) + 0.78f);
                return hsv(208.0f + (fNextFloat2 * 20.0f), 0.5f + (fNextFloat3 * 0.2f), 0.6f + (fNextFloat3 * 0.16f));
            case P_COMET /* 9 */:
            default:
                return hsv(205.0f, 0.1f, 0.85f);
            case P_BIO /* 10 */:
                return hsv((fNextFloat * 80.0f) + 95.0f, (fNextFloat2 * 0.2f) + 0.6f, (fNextFloat3 * 0.2f) + 0.55f);
        }
    }

    public static long worldSeed(long sysSeed, String name) {
        return (sysSeed * 0x9E3779B97F4A7C15L) ^ ((long) name.hashCode() * 0xBF58476D1CE4E5B9L);
    }
}
