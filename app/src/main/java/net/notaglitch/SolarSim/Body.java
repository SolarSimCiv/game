package net.notaglitch.SolarSim;

import android.graphics.Color;
import java.util.Random;

/* JADX INFO: loaded from: /tmp/claude-0/s/898699046461/scratchpad/tools/jadxproj/../../apk/x/classes.dex */
public class Body {
    public static final double BH_MASS = 60000.0d;
    public static final int P_BIO = 10;
    public static final int P_COMET = 9;
    public static final int P_DESERT = 1;
    public static final int P_GAS = 7;
    public static final int P_ICE = 4;
    public static final int P_ICEGIANT = 8;
    public static final int P_LAVA = 5;
    public static final int P_OCEAN = 2;
    public static final int P_ROCKY = 0;
    public static final int P_TERRAN = 3;
    public static final int P_TOXIC = 6;
    public static final int S_COLLAPSED = 3;
    public static final int S_MAIN = 0;
    public static final int S_NEUTRON = 2;
    public static final int S_WHITE_DWARF = 1;
    public static final int TRAIL = 180;
    public static final double WD_LIMIT = 28000.0d;
    public double ax;
    public double ay;
    public int color;
    public Body eater;
    public String event;
    public double fallA;
    public double fallDir;
    public double fallDur;
    public double fallEmit;
    public double fallR0;
    public double fallSize;
    public double fallT;
    public Object look;
    public Object lore;
    /** what it is made of, in shares of its mass (Materials): kept through merges, impacts and breakups */
    public Materials.Comp comp;
    public double m;
    public String name;
    public double r;
    public long seed;
    public float spin;
    public boolean star;
    public double vx;
    public double vy;
    public double x;
    public double y;
    public static final String[] P_NAMES = {"Rocky world", "Desert world", "Ocean world", "Terran world", "Ice world", "Lava world", "Toxic world", "Gas giant", "Ice giant", "Comet", "Bio world"};
    public static final int[] PICK_TYPES = {0, 1, 2, 3, 10, 4, 5, 6, 7, 8};
    private static long seedCounter = 24301;
    // star colour by mass: dull maroon brown dwarfs, red, orange, gold, yellow-white, white, then blue giants (each class
    // its own colour, so stars tell apart at a glance)
    private static final double[] SC_LOGM = {2.7d, 3.15d, 3.5d, 3.75d, 4.0d, 4.3d, 4.5d, 4.7d};
    private static final int[] SC_RGB = {0xB04A3C, 0xFF5A3A, 0xFF7840, 0xFFA04A, 0xFFCC6A, 0xFFF0C8, 0xF2F4FF, 0x9CBCFF};
    public boolean alive = true;
    /** civilisation spacecraft kind (0 = natural body) */
    public int craft = 0;
    /** Civ.CraftRec for spacecraft */
    public Object civ;
    public boolean moon = false;
    /** surface variant for a homeworld, set by the species that rose there: 0 as generated, 1 wet (aquatic), 2 dry and stony (robotic) */
    public int surf = 0;

    /** the surface of a planet or moon is fixed by its system and name, so it looks (and measures) the same on every visit */
    public static long worldSeed(long sysSeed, String name) {
        return (sysSeed * 0x9E3779B97F4A7C15L) ^ ((long) name.hashCode() * 0xBF58476D1CE4E5B9L);
    }
    public boolean debris = false;
    /** a visitor from outside the system: 1 comet, 2 interstellar object (an impact on a living world kills people) */
    public int impactor = 0;
    /** a planetesimal of a forming disk: these clump together into planets. Other rubble (belts, impact debris) neither pulls on nor merges with other rubble */
    public boolean accretes = false;
    /** rubble pairs that are left alone: in a real belt the rocks are far apart in 3D and almost never meet */
    public static boolean inert(Body a, Body b) {
        return a.debris && b.debris && !(a.accretes && b.accretes);
    }
    public int group = 0;
    public double age = 0.0d;
    public double k = 0.5d;
    public boolean blackHole = false;
    public int ptype = 0;
    public int stype = 0;
    /** a neutron star with a monstrous magnetic field: a hazard star's dead zone (stype 2 only) */
    public boolean magnetar;
    /** the galaxy's one pulsar/magnetar hybrid (with magnetar set too) */
    public boolean hybrid;
    public boolean rings = false;
    public float feed = 0.0f;
    public float flare = 0.0f;
    /** galaxy game: how much of the flare glow is left after each frame */
    public float flareFade = 0.993f;
    public final float[] trail = new float[360];
    public int trailHead = 0;
    public int trailCount = 0;

    public Body(String str, double d, double d2, double d3, double d4, double d5, int i, boolean z) {
        this.name = str;
        this.x = d;
        this.y = d2;
        this.vx = d3;
        this.vy = d4;
        this.m = d5;
        this.color = i;
        this.star = z;
        long j = seedCounter - 7046029254386353131L;
        seedCounter = j;
        this.seed = j ^ ((long) str.hashCode());
        this.spin = 0.002f + ((((this.seed >>> 8) % 1000) / 1000.0f) * 0.006f);
        updateRadius();
        this.event = null;
    }

    public Body type(int i) {
        this.ptype = i;
        this.look = null;
        updateRadius();
        this.event = null;
        return this;
    }

    /** the size that sets how dense the body is: a moon is drawn larger than its matter (MOON_K), but tides see the matter */
    public double physR() {
        return this.moon && !this.debris && !this.star ? typeK(this.ptype, this.k) * Math.cbrt(this.m) : this.r;
    }

    public void updateRadius() {
        if (!this.star && this.m >= 4000.0d) {
            this.star = true;
            this.stype = 0;
            this.event = this.name + " ignited into a star!";
        }
        if (this.star) {
            boolean z = this.blackHole;
            if (this.m >= 60000.0d || this.stype == 3) {
                this.blackHole = true;
                if (!z) {
                    this.event = this.name + " collapsed into a black hole!";
                }
            } else {
                this.blackHole = false;
                if (this.stype == 1 && this.m >= 28000.0d) {
                    this.stype = 2;
                    this.event = "SUPERNOVA: " + this.name + " collapsed into a neutron star!";
                }
            }
            if (!this.blackHole) {
                if (this.stype != 1) {
                    if (this.stype != 2) {
                        this.color = starColor(this.m);
                        this.r = STAR_K * (this.m >= 40000.0d ? 1.33d : 1.0d) * Math.cbrt(this.m);
                        return;
                    } else {
                        this.color = this.magnetar ? 0xFFC69CFF : -6231809;
                        this.r = 0.035d * Math.cbrt(this.m);
                        return;
                    }
                }
                this.color = -1511169;
                this.r = 0.09d * Math.cbrt(this.m);
                return;
            }
            this.color = -24512;
            this.r = 0.12d * Math.cbrt(this.m);
            return;
        }
        this.r = (this.moon && !this.debris ? Math.max(this.k, MOON_K) : typeK(this.ptype, this.k)) * Math.cbrt(this.m);
    }

    /** believable scale: a star is about 40 rocky worlds across, a gas giant about 6-8, an ice giant about 3-4 */
    static final double STAR_K = 1.5d;
    static final double GAS_K = 1.5d;
    static final double ICE_K = 1.2d;
    /** moons are light, icy or rubble: a quarter to two fifths of a rocky world across */
    static final double MOON_K = 1.1d;

    /** radius factor for a planet type; custom k (debris, dust, asteroids) is kept for the other types */
    static double typeK(int ptype, double k) {
        if (ptype == 7) {
            return Math.max(k, GAS_K);
        }
        if (ptype == 8) {
            return Math.max(k, ICE_K);
        }
        return k;
    }

    public void accreted() {
        if (this.star || this.ptype == 9 || this.m < 20.0d) {
            return;
        }
        if (this.ptype <= 6 || this.ptype == 10) {
            this.ptype = this.m >= 40.0d ? 7 : 8;
            this.debris = false;
            this.moon = false;
            this.look = null;
            if (this.event == null) {
                this.event = this.name + " grew into " + (this.ptype == 7 ? "a gas giant!" : "an ice giant!");
            }
        }
    }

    public String typeName() {
        if (this.impactor == 1) return this.m >= 0.2 ? "Great comet · a visitor" : "Comet · a visitor";
        if (this.impactor == 2) return "Interstellar object";
        if (this.blackHole) {
            return this.m >= 400000.0d ? "Supermassive black hole" : "Black hole";
        }
        if (this.star) {
            if (this.stype == 1) {
                return "White dwarf";
            }
            if (this.stype == 2) {
                return this.hybrid ? "Pulsar-magnetar hybrid" : this.magnetar ? "Magnetar" : "Neutron star (pulsar)";
            }
            if (this.m < 1400.0d) {
                return "Brown dwarf";
            }
            if (this.m < 3500.0d) {
                return "Red dwarf";
            }
            if (this.m < 9000.0d) {
                return "Orange dwarf";
            }
            if (this.m < 25000.0d) {
                return "Yellow star";
            }
            return this.m < 40000.0d ? "White star" : "Blue giant";
        }
        if (this.debris) {
            return this.ptype == 9 ? "Comet" : "Debris";
        }
        return (this.moon ? "Moon · " : "") + P_NAMES[this.ptype] + (this.rings ? " (ringed)" : "");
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

    public void recordTrail() {
        this.trail[this.trailHead * 2] = (float) this.x;
        this.trail[(this.trailHead * 2) + 1] = (float) this.y;
        this.trailHead = (this.trailHead + 1) % TRAIL;
        if (this.trailCount < 180) {
            this.trailCount++;
        }
    }

    public void clearTrail() {
        this.trailCount = 0;
        this.trailHead = 0;
    }

    static int hsv(float f, float f2, float f3) {
        return Color.HSVToColor(new float[]{((f % 360.0f) + 360.0f) % 360.0f, f2, f3});
    }

    public static int planetColor(int i, Random random) {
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
}
