package net.notaglitch.SolarSim;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Iterator;
import java.util.Random;

/* JADX INFO: loaded from: /tmp/claude-0/s/898699046461/scratchpad/tools/jadxproj/../../apk/x/classes.dex */
final class Galaxy {
    static final int GEN = 16; // 15: rare-metal finds in lore can be plentiful, so some worlds are rich in them (B6); 14: titanium shows up in more rocky worlds' lore (B2); 13: moons that don't fit round their world are left out (Galaxy.fitMoons); 12: belts keep clear of each world's feeding zone; 11: asteroid belts in ordinary systems, giants spaced by Hill radii; 10: believable sizes, heavier gas giants, moons farther out; 9: tighter arms, fewer stars between them; 8: 8: hazard stars off the lanes, 300 deep-space site kinds; 6: wormholes scale with the star count and are placed strategically; 7: 300 notables, denser arms, deep-space sites
    static final int K_BH = 7;
    static final int K_BINARY = 4;
    static final int K_BLUE = 3;
    static final int K_NS = 6;
    static final int K_ORANGE = 1;
    static final int K_RED = 0;
    static final int K_SMBH = 8;
    static final int K_SUN = 2;
    static final int K_WD = 5;
    static final int MAX_STARS = 1000;
    static final int MIN_STARS = 50;
    static final float RADIUS = 1000.0f;
    /** gen 7+: the galaxy is drawn out bigger (and more so with more stars) so the stars sit further apart */
    final double scale;
    /** the star count asked for: what a save or a co-op host passes on to regenerate this galaxy (sites come on top) */
    final int genStars;
    /** gen 8+: the share of the stars (0-50%) that are hazard stars: uninhabitable, off the hyperlanes */
    final int hazPct;
    /** the lanes argument as passed: the lane setting in the low 4 bits, the hazard share above (what saves and co-op pass on) */
    final int lanesArg;
    int hazCount;
    static final int[] HAZ_STEPS = {0, 10, 20, 30, 40, 50};
    static final String[] HAZ_NAMES = {"None", "10%", "20%", "30%", "40%", "Half"};

    static int lanesArg(int lanes, int hazPct) {
        return (lanes & 15) | (hazPct << 4);
    }

    static double scaleFor(int stars, int gen) {
        return gen >= 7 ? 1.3d * Math.sqrt(Math.max(1.0d, stars / 500.0d)) : 1.0d;
    }
    static final int T_BARRED = 1;
    static final int T_ELLIPTICAL = 2;
    static final int T_IRREGULAR = 4;
    static final int T_RING = 3;
    static final int T_SPIRAL = 0;
    private final int arms;
    private final double barAngle;
    private final double barLen;
    private final double[] clumpR;
    private final double[] clumpX;
    private final double[] clumpY;
    final float[] dust;
    private final double ellQ;
    private final double ellRot;
    final int gen;
    /** the mod's way this galaxy was made, or null for the usual one */
    final WorldGen recipe;
    final int habPct;
    int habitableCount;
    int[] laneA;
    int[] laneB;
    int laneCount;
    final int lanes;
    final String name;
    int[][] neighbors;
    final long seed;
    final ArrayList<StarSys> systems;
    private final double twist;
    final int type;
    static final String[] KIND_NAMES = {"Red dwarf", "Orange dwarf", "Sun-like star", "Blue giant", "Binary stars", "White dwarf", "Pulsar", "Black hole", "Supermassive black hole"};
    private static final double[] KIND_ODDS = {0.34d, 0.22d, 0.2d, 0.06d, 0.12d, 0.03d, 0.02d, 0.01d};
    private static final String[] SYL = {"ka", "ze", "lo", "ri", "tha", "mun", "vor", "el", "is", "dra", "no", "qua", "sil", "ter", "bo", "xa", "ny", "or", "phe", "gan", "lu", "ve", "ast", "rin", "kep", "zor", "an", "mi", "sol", "ty", "ce", "ul", "ar", "go", "ish", "pra", "den", "ves", "hal", "io"};
    /** the star line for the map: a captured companion makes a binary or trinary */
    static String kindLabel(StarSys s) {
        if (s.special >= 0 || s.kind >= 7 || s.sStars.isEmpty()) return KIND_NAMES[s.kind];
        int n = (s.kind == 4 ? 2 : 1) + s.sStars.size();
        return n == 2 ? "Binary stars" : n == 3 ? "Trinary stars" : n + " stars";
    }
    static final String[] TYPE_NAMES = {"Spiral", "Barred spiral", "Elliptical", "Ring", "Irregular"};
    static final String[] LANE_NAMES = {"Sparse", "Normal", "Dense", "Very dense"};
    private static final double[] LANE_REACH = {1.25d, 1.7d, 2.2d, 3.0d};
    private static final double[] LANE_TYPICAL = {1.6d, 2.2d, 3.0d, 4.0d};
    private static final int[] LANE_DEG = {3, 4, 5, 7};
    private static final String[] NAME_END = {"Galaxy", "Expanse", "Reach", "Cloud", "Spiral", "Drift", "Cluster", "Veil", "Crown"};
    private static final double[][] ODDS = {KIND_ODDS, KIND_ODDS, new double[]{0.45d, 0.28d, 0.12d, 0.01d, 0.08d, 0.04d, 0.01d, 0.01d}, new double[]{0.3d, 0.2d, 0.2d, 0.1d, 0.12d, 0.04d, 0.02d, 0.02d}, new double[]{0.3d, 0.18d, 0.18d, 0.14d, 0.13d, 0.03d, 0.02d, 0.02d}};

    static final class Moon {
        int tag;
        int color;
        double d;
        double m;
        String name;
        int type;

        Moon() {
        }
    }

    static final class Planet {
        int tag;
        int host = -1; // >= 0: orbits sStars[host] instead of the system centre
        double a;
        int color;
        /** what it yields against the usual, by resource (WorldGen); null for the usual */
        double[] yields;
        double m;
        final ArrayList<Moon> moons = new ArrayList<>();
        String name;
        boolean rings;
        int type;
        /** a homeworld that isn't a bio world (CivView.ensureHome) */
        boolean cradle;

        Planet() {
        }

        /** a world with life on it: a bio world, or the homeworld of people who need none */
        boolean living() {
            return type == 10 || cradle;
        }
    }

    static final class StarSys {
        /** blown apart by a supernova this game: a pulsar remnant now */
        boolean remnant;
        /** a young star that condensed out of a supernova's nebula: a protostar still wrapped in its planet-forming disc */
        boolean newborn;
        /** for a newborn: the remnant whose nebula it formed in (-1 = none) */
        int bornOf = -1;
        int special = -1;
        /** notable systems: space objects for the view to build (belts, comets, rings...) */
        String extras;
        int color;
        boolean habitable;
        float hx;
        float hy;
        int index;
        int kind;
        int liveBodies;
        String liveKind;
        boolean liveLife;
        int liveMoons;
        double m1;
        double m2;
        boolean merged;
        String name;
        Galaxy owner;
        String saved;
        long seed;
        /** Persistent server-local planetary seed override. */
        boolean seedOverride;
        double sep;
        boolean visited;
        float x;
        float y;
        int mergedInto = -1;
        final ArrayList<String> arrivals = new ArrayList<>();
        final ArrayList<Planet> planets = new ArrayList<>();
        final ArrayList<Planet> sStars = new ArrayList<>();
        final ArrayList<Planet> livePlanets = new ArrayList<>();

        /** a hazard star (Hazard type), or -1 */
        int hz = -1;
        /** a magnetar's one-of-a-kind design (Magnetars), or -1 */
        int mag = -1;

        StarSys() {
        }

        double totalMass() {
            return this.m1 + this.m2;
        }

        int moonCount() {
            int size = 0;
            Iterator<Planet> it = this.planets.iterator();
            while (true) {
                int i = size;
                if (!it.hasNext()) {
                    return i;
                }
                size = it.next().moons.size() + i;
            }
        }

        Planet bioWorld() {
            for (Planet planet : this.planets) {
                if (planet.living()) {
                    return planet;
                }
            }
            return null;
        }

        double outerOrbit() {
            double dMax;
            double dMax2 = 0.0d;
            Iterator<Planet> it = this.planets.iterator();
            while (true) {
                dMax = dMax2;
                if (!it.hasNext()) {
                    break;
                }
                dMax2 = Math.max(dMax, it.next().a);
            }
            Iterator<Planet> it2 = this.sStars.iterator();
            while (it2.hasNext()) {
                dMax = Math.max(dMax, it2.next().a);
            }
            return dMax;
        }
    }

    /** who wants to know how far a galaxy being built on this thread has come, 0 to 1 */
    interface Progress { void at(float done); }

    static final ThreadLocal<Progress> progress = new ThreadLocal<>();
    /** the share of the work that is done when the stars are placed and the lanes begin */
    static final float LANES_AT = 0.7f;

    private static void report(float from, float to, int done, int of) {
        if ((done & 15) != 0) return;
        Progress p = progress.get();
        if (p != null) p.at(from + (to - from) * done / Math.max(1, of));
    }

    Galaxy(String str, long j, int i, int i2, int i3, int i4) {
        this(str, j, i, i2, i3, i4, GEN);
    }

    Galaxy(String str, long j, int i, int i2, int i3, int i4, int i5) {
        this(str, j, i, i2, i3, i4, i5, null);
    }

    /* JADX WARN: Code duplicated, block: B:157:0x03d9 A[SYNTHETIC] */
    /* JADX WARN: Code duplicated, block: B:44:0x01f2  */
    /* JADX WARN: Code duplicated, block: B:53:0x0250  */
    /* JADX WARN: Code duplicated, block: B:56:0x025d  */
    /* JADX WARN: Code duplicated, block: B:60:0x0289 A[LOOP:6: B:59:0x0287->B:60:0x0289, LOOP_END] */
    /* JADX WARN: Code duplicated, block: B:65:0x02ab  */
    /* JADX WARN: Code duplicated, block: B:67:0x02b6  */
    /* JADX WARN: Code duplicated, block: B:68:0x02cc  */
    /* JADX WARN: Code duplicated, block: B:69:0x02e2  */
    /* JADX WARN: Code duplicated, block: B:70:0x02f9  */
    /* JADX WARN: Code duplicated, block: B:71:0x0310  */
    /* JADX WARN: Code duplicated, block: B:72:0x0354  */
    /* JADX WARN: Code duplicated, block: B:73:0x036b  */
    /* JADX WARN: Code duplicated, block: B:74:0x0382  */
    /* JADX WARN: Code duplicated, block: B:77:0x03ad  */
    /* JADX WARN: Code duplicated, block: B:79:0x03b3  */
    /* JADX WARN: Code duplicated, block: B:84:0x03c6  */
    /* JADX WARN: Code duplicated, block: B:86:0x03eb  */
    Galaxy(String str, long j, int i, int i2, int i3, int i4, int i5, WorldGen recipe) {
        int i6;
        int iMax;
        StringBuilder sb;
        int iNextInt;
        int i7;
        String string;
        String str2;
        double dHypot;
        double dAtan2;
        boolean z;
        this.systems = new ArrayList<>();
        this.laneA = new int[0];
        this.laneB = new int[0];
        this.gen = i5;
        this.recipe = recipe;
        this.scale = scaleFor(i2, i5);
        this.genStars = i2;
        this.lanesArg = i4;
        this.hazPct = i5 >= 8 ? Math.max(0, Math.min(50, i4 >> 4)) : 0;
        i4 &= 15;
        final int nHaz = Math.round(i2 * this.hazPct / 100.0f);
        final int nAll = i2;
        i2 -= nHaz; // the ordinary stars: the lane web, life and notables are built from these
        this.name = str;
        this.seed = j;
        this.type = i;
        this.habPct = i3;
        this.lanes = i4;
        Random random = new Random(j);
        this.arms = random.nextInt(3) + 2;
        this.twist = 0.0042d + (random.nextDouble() * 0.0035d);
        this.barAngle = random.nextDouble() * 3.141592653589793d;
        this.barLen = 260.0d + (random.nextDouble() * 120.0d);
        this.ellQ = 0.55d + (random.nextDouble() * 0.4d);
        this.ellRot = random.nextDouble() * 3.141592653589793d;
        int iNextInt2 = random.nextInt(4) + 3;
        this.clumpX = new double[iNextInt2];
        this.clumpY = new double[iNextInt2];
        this.clumpR = new double[iNextInt2];
        for (int i8 = 0; i8 < iNextInt2; i8++) {
            double dNextDouble = random.nextDouble() * 3.141592653589793d * 2.0d;
            double dNextDouble2 = random.nextDouble() * 600.0d;
            this.clumpX[i8] = Math.cos(dNextDouble) * dNextDouble2;
            this.clumpY[i8] = Math.sin(dNextDouble) * dNextDouble2;
            this.clumpR[i8] = 110.0d + (random.nextDouble() * 170.0d);
        }
        double[] dArr = ODDS[i];
        if (i5 >= 2) {
            dArr = (double[]) dArr.clone();
            dArr[0] = dArr[0] + dArr[7];
            dArr[7] = 0.0d;
        }
        double[] dArr2 = recipe == null ? dArr : recipe.starOdds(dArr);
        final int leftover = recipe == null ? 0 : WorldGen.likeliest(dArr2);
        boolean z2 = i5 >= 2 && i != 4;
        HashSet hashSet = new HashSet();
        double dMax = i5 >= 7 ? Math.max(15.0d, 29.0d * Math.sqrt(330.0d / ((double) i2))) : Math.max(12.0d, 24.0d * Math.sqrt(330.0d / ((double) i2))); // gen 7: stars kept further apart
        double[] dArr3 = new double[3];
        int i9 = 0;
        while (true) {
            int i10 = i9;
            if (i10 < i2) {
                report(0, LANES_AT, i10, i2);
                StarSys starSys = new StarSys();
                starSys.seed = random.nextLong();
                starSys.index = i10;
                starSys.owner = this;
                float f = 0.0f;
                float fSin = 0.0f;
                boolean z3 = z2 && i10 == 0;
                if (!z3) {
                    int i11 = 0;
                    while (i11 < 40) {
                        position(random, dArr3, false);
                        f = (float) dArr3[0];
                        float f2 = (float) dArr3[1];
                        boolean z4 = !z2 || Math.hypot((double) f, (double) f2) >= 110.0d;
                        if (z4) {
                            z = true;
                            for (StarSys next : this.systems) {
                                if (Math.hypot(next.x - f, next.y - f2) < dMax) {
                                    z = false;
                                    break;
                                }
                            }
                        } else {
                            z = z4;
                        }
                        if (!z) {
                            i11++;
                            fSin = f2;
                        } else {
                            fSin = f2;
                            dHypot = Math.hypot(f, fSin);
                            if (z2 && dHypot < 110.0d) {
                                if (dHypot < 1.0d) {
                                    dAtan2 = random.nextDouble() * 3.141592653589793d * 2.0d;
                                } else {
                                    dAtan2 = Math.atan2(fSin, f);
                                }
                                double dNextDouble3 = 110.0d * (1.0d + (random.nextDouble() * 0.4d));
                                float fCos = (float) (Math.cos(dAtan2) * dNextDouble3);
                                fSin = (float) (Math.sin(dAtan2) * dNextDouble3);
                                f = fCos;
                            }
                            break;
                        }
                    }
                    dHypot = Math.hypot(f, fSin);
                    if (z2 && dHypot < 110.0d) {
                        if (dHypot < 1.0d) {
                            dAtan2 = random.nextDouble() * 3.141592653589793d * 2.0d;
                        } else {
                            dAtan2 = Math.atan2(fSin, f);
                        }
                        double dNextDouble4 = 110.0d * (1.0d + (random.nextDouble() * 0.4d));
                        float fCos2 = (float) (Math.cos(dAtan2) * dNextDouble4);
                        fSin = (float) (Math.sin(dAtan2) * dNextDouble4);
                        f = fCos2;
                    }
                }
                starSys.x = f;
                starSys.y = fSin;
                starSys.hx = f;
                starSys.hy = fSin;
                double dNextDouble5 = random.nextDouble();
                double d = 0.0d;
                starSys.kind = leftover;
                for (int i12 = 0; i12 < dArr2.length; i12++) {
                    d += dArr2[i12];
                    if (dNextDouble5 < d) {
                        starSys.kind = i12;
                        break;
                    }
                }
                if (z3) {
                    starSys.kind = 8;
                }
                switch (starSys.kind) {
                    case 0:
                        starSys.m1 = 1500.0d + (random.nextDouble() * 1900.0d);
                        break;
                    case 1:
                        starSys.m1 = 4000.0d + (random.nextDouble() * 4500.0d);
                        break;
                    case 2:
                        starSys.m1 = 12000.0d + (random.nextDouble() * 16000.0d);
                        break;
                    case 3:
                        starSys.m1 = 42000.0d + (random.nextDouble() * 16000.0d);
                        break;
                    case Body.P_ICE /* 4 */:
                        starSys.m1 = 5000.0d + (random.nextDouble() * 12000.0d);
                        starSys.m2 = starSys.m1 * (0.35d + (random.nextDouble() * 0.6d));
                        starSys.sep = Math.max(45.0d + (random.nextDouble() * 50.0d), binaryGap(starSys.m1, starSys.m2));
                        break;
                    case 5:
                        starSys.m1 = 8000.0d + (random.nextDouble() * 12000.0d);
                        break;
                    case 6:
                        starSys.m1 = 6000.0d + (random.nextDouble() * 9000.0d);
                        break;
                    case 7:
                    default:
                        starSys.m1 = 65000.0d + (random.nextDouble() * 80000.0d);
                        break;
                    case 8:
                        starSys.m1 = 800000.0d + (random.nextDouble() * 500000.0d);
                        break;
                }
                starSys.color = kindColor(starSys);
                do {
                    sb = new StringBuilder();
                    iNextInt = random.nextInt(2) + 2;
                    for (int iSyl = 0; iSyl < iNextInt; iSyl++) {
                        sb.append(SYL[random.nextInt(SYL.length)]);
                    }
                    sb.setCharAt(0, Character.toUpperCase(sb.charAt(0)));
                    if (random.nextInt(5) == 0) {
                        if (random.nextBoolean()) {
                            str2 = " Prime";
                        } else {
                            str2 = " " + ((char) (random.nextInt(6) + 65));
                        }
                        sb.append(str2);
                    }
                    string = sb.toString();
                } while (!hashSet.add(string));
                if (z3) {
                    string = string + " A*";
                }
                starSys.name = string;
                this.systems.add(starSys);
                i9 = i10 + 1;
            } else {
                if (i5 >= 2) {
                    Random random2 = new Random((31 * j) + 7);
                    if (i2 < 120) {
                        iMax = random2.nextInt(3) == 0 ? 1 : 0;
                    } else {
                        iMax = Math.max(1, Math.round(i2 / 300.0f));
                    }
                    if (recipe != null) iMax = recipe.blackHoles(iMax);
                    ArrayList arrayList = new ArrayList();
                    for (StarSys starSys2 : this.systems) {
                        if (starSys2.kind == 0 || starSys2.kind == 1 || starSys2.kind == 3) {
                            if (Math.hypot(starSys2.x, starSys2.y) > 280.0d) {
                                arrayList.add(starSys2);
                            }
                        }
                    }
                    Collections.shuffle(arrayList, random2);
                    int i13 = 0;
                    while (true) {
                        int i14 = i13;
                        if (i14 < Math.min(iMax, arrayList.size())) {
                            StarSys starSys3 = (StarSys) arrayList.get(i14);
                            starSys3.kind = 7;
                            starSys3.m1 = 65000.0d + (random2.nextDouble() * 80000.0d);
                            starSys3.color = kindColor(starSys3);
                            i13 = i14 + 1;
                        } else { break; }
                    }
                }
                ArrayList arrayList2 = new ArrayList();
                for (StarSys starSys4 : this.systems) {
                    if (starSys4.kind <= 2 || starSys4.kind == 4) {
                        arrayList2.add(starSys4);
                    }
                }
                Collections.shuffle(arrayList2, random);
                int iMin = Math.min(arrayList2.size(), Math.round((i2 * i3) / 100.0f));
                for (int i15 = 0; i15 < iMin; i15++) {
                    ((StarSys) arrayList2.get(i15)).habitable = true;
                }
                this.habitableCount = iMin;
                if (recipe != null) recipe.name(this, hashSet);
                for (StarSys starSys5 : this.systems) {
                    if (starSys5.kind == 8) {
                        buildCore(starSys5);
                    } else {
                        buildPlanets(starSys5, i5);
                    }
                }
                if (i5 >= 3 && SPECIALS) assignSpecials(j);
                if (i5 >= 4 && SPECIALS) assignNotables(j, i5);
                if (i5 >= 7 && SPECIALS) addSites(j);
                int strays = nHaz > 0 && i5 >= 9 ? convertStrays(j) : 0;
                if (nHaz > 0) addHazards(j, nHaz, dMax);
                this.hazCount += strays;
                if (recipe != null) recipe.place(this);
                if (this.scale != 1.0d) {
                    for (StarSys q : this.systems) {
                        q.x = (float) (q.x * this.scale);
                        q.y = (float) (q.y * this.scale);
                        q.hx = q.x;
                        q.hy = q.y;
                    }
                }
                if (i5 >= 13) for (StarSys q : this.systems) fitMoons(q);
                buildLanes();
                addWormholes();
                int iMin2 = Math.min(4200, (nAll * 3) + 2400);
                this.dust = new float[iMin2 * 4];
                for (int i16 = 0; i16 < iMin2; i16++) {
                    position(random, dArr3, true);
                    int i17 = (int) dArr3[2];
                    float fNextFloat = random.nextFloat();
                    if (i17 == 0) {
                        i6 = fNextFloat < 0.5f ? 16769200 : 16773336;
                    } else {
                        i6 = fNextFloat < 0.08f ? 16743096 : fNextFloat < 0.5f ? 11061503 : 15265535;
                    }
                    if (i == 2) {
                        i6 = fNextFloat < 0.6f ? 16770240 : 16765088;
                    }
                    this.dust[i16 * 4] = (float) (dArr3[0] * this.scale);
                    this.dust[(i16 * 4) + 1] = (float) (dArr3[1] * this.scale);
                    this.dust[(i16 * 4) + 2] = 0.4f + (random.nextFloat() * random.nextFloat() * 1.6f);
                    this.dust[(i16 * 4) + 3] = Float.intBitsToFloat(i6);
                }
                return;
            }
        }
    }

    /** the same galaxy by another recipe */
    Galaxy remade(WorldGen by) { return new Galaxy(this.name, this.seed, this.type, this.genStars, this.habPct, this.lanesArg, this.gen, by); }

    /** gen 9: across an arm, a normal spread with the long tails cut off, so few stars stray into the gaps */
    private double armSpread(Random random) {
        double g = random.nextGaussian();
        if (this.gen < 9) return g;
        while (Math.abs(g) > 2.0d) g = random.nextGaussian();
        return g;
    }

    private void position(Random random, double[] dArr, boolean z) {
        double dNextGaussian;
        double dNextGaussian2;
        int i;
        switch (this.type) {
            case 1:
                if (random.nextDouble() < 0.3d) {
                    double dNextGaussian3 = random.nextGaussian() * this.barLen * 0.5d;
                    double dNextGaussian4 = random.nextGaussian() * 45.0d;
                    dNextGaussian = (Math.cos(this.barAngle) * dNextGaussian3) - (Math.sin(this.barAngle) * dNextGaussian4);
                    double dCos = (dNextGaussian4 * Math.cos(this.barAngle)) + (dNextGaussian3 * Math.sin(this.barAngle));
                    i = 0;
                    dNextGaussian2 = dCos;
                } else {
                    int iNextInt = random.nextInt(2);
                    double dPow = (this.barLen * 0.9d) + (Math.pow(random.nextDouble(), 0.9d) * (950.0d - (this.barLen * 0.9d)));
                    double armW = this.gen >= 9 ? 0.125d : 0.17d;
                    double dNextGaussian5 = (((double) iNextInt) * 3.141592653589793d) + this.barAngle + ((dPow - (this.barLen * 0.9d)) * this.twist * 1.1d) + (armSpread(random) * armW);
                    dNextGaussian = Math.cos(dNextGaussian5) * dPow;
                    dNextGaussian2 = dPow * Math.sin(dNextGaussian5);
                    i = 1;
                }
                break;
            case 2:
                double dMin = Math.min((Math.abs(random.nextGaussian()) * 330.0d) + (Math.abs(random.nextGaussian()) * 120.0d), 1050.0d);
                double dNextDouble = random.nextDouble() * 3.141592653589793d * 2.0d;
                double dCos2 = Math.cos(dNextDouble) * dMin;
                double dSin = dMin * Math.sin(dNextDouble) * this.ellQ;
                dNextGaussian = (Math.cos(this.ellRot) * dCos2) - (Math.sin(this.ellRot) * dSin);
                double dSin2 = (Math.sin(this.ellRot) * dCos2) + (dSin * Math.cos(this.ellRot));
                i = 0;
                dNextGaussian2 = dSin2;
                break;
            case 3:
                if (random.nextDouble() < 0.12d) {
                    double dAbs = Math.abs(random.nextGaussian()) * 110.0d;
                    double dNextDouble2 = random.nextDouble() * 3.141592653589793d * 2.0d;
                    dNextGaussian = Math.cos(dNextDouble2) * dAbs;
                    double dSin3 = Math.sin(dNextDouble2) * dAbs;
                    i = 0;
                    dNextGaussian2 = dSin3;
                } else {
                    double dNextGaussian6 = 680.0d + (random.nextGaussian() * 95.0d);
                    double dNextDouble3 = random.nextDouble() * 3.141592653589793d * 2.0d;
                    dNextGaussian = Math.cos(dNextDouble3) * dNextGaussian6;
                    dNextGaussian2 = 0.92d * dNextGaussian6 * Math.sin(dNextDouble3);
                    i = 1;
                }
                break;
            case Body.P_ICE /* 4 */:
                int iNextInt2 = random.nextInt(this.clumpX.length);
                dNextGaussian = (random.nextGaussian() * this.clumpR[iNextInt2]) + this.clumpX[iNextInt2];
                dNextGaussian2 = this.clumpY[iNextInt2] + (this.clumpR[iNextInt2] * random.nextGaussian() * 0.8d);
                if (random.nextDouble() < 0.2d) {
                    dNextGaussian = random.nextGaussian() * 450.0d;
                    dNextGaussian2 = 380.0d * random.nextGaussian();
                    i = 1;
                } else {
                    i = 1;
                }
                break;
            default:
                if (random.nextFloat() < (z ? 0.25f : 0.14f)) {
                    double dAbs2 = ((double) (z ? 0 : 30)) + (Math.abs(random.nextGaussian()) * ((double) (z ? 200 : 170)));
                    double dNextDouble4 = random.nextDouble() * 3.141592653589793d * 2.0d;
                    dNextGaussian = Math.cos(dNextDouble4) * dAbs2;
                    double dSin4 = Math.sin(dNextDouble4) * dAbs2;
                    i = 0;
                    dNextGaussian2 = dSin4;
                } else {
                    int iNextInt3 = random.nextInt(this.arms);
                    boolean dense = this.gen >= 7;
                    // gen 7: more stars toward the outer arms (where each arm is longest) and narrower arms
                    double dPow2 = 150.0d + (Math.pow(random.nextDouble(), dense ? 0.72d : 0.85d) * 830.0d);
                    double armW = this.gen >= 9 ? (z ? 0.12d : 0.145d) : (z ? 0.16d : 0.2d);
                    double dNextGaussian7 = (armW * armSpread(random)) + (this.twist * dPow2) + (((((double) iNextInt3) * 3.141592653589793d) * 2.0d) / ((double) this.arms));
                    dNextGaussian = Math.cos(dNextGaussian7) * dPow2;
                    dNextGaussian2 = dPow2 * Math.sin(dNextGaussian7);
                    i = 1;
                }
                break;
        }
        double dHypot = Math.hypot(dNextGaussian, dNextGaussian2);
        if (dHypot > 1100.0d) {
            dNextGaussian *= 1100.0d / dHypot;
            dNextGaussian2 *= 1100.0d / dHypot;
        }
        dArr[0] = dNextGaussian;
        dArr[1] = dNextGaussian2;
        dArr[2] = i;
    }

    /** lane shape per density setting: the lune size of the beta-skeleton (2 = sparse, tree-like; 1 = dense, Gabriel graph) */
    private static final double[] LANE_BETA = {2.0d, 1.7d, 1.4d, 1.15d};
    /** how far a lane may reach, in units of the local star spacing (past that, it would leap a gap between arms) */
    private static final double[] LANE_GATE = {2.0d, 2.2d, 2.5d, 2.9d};

    /**
     * Hyperlanes, Stellaris-style: each star links to its near neighbours along the arm it sits in, with no skinny
     * triangles (a beta-skeleton: a lane is dropped when another star sits in the lens between its ends) and no lane
     * leaping a gap wider than the local spacing allows. That leaves the galaxy in pieces, mostly whole arms and clumps;
     * these are then joined by as few bridges as it takes (shortest first, never crossing a lane), plus one or two more on
     * denser settings. So arms become long corridors, the bridges between them choke points worth holding, and a far arm
     * reached by a single bridge stays a quiet backwater.
     */
    private void buildLanes() {
        int size = this.systems.size();
        ArrayList<int[]> arrayList = new ArrayList<>();
        int[] iArr = new int[size];
        int set = Math.max(0, Math.min(3, this.lanes));
        double beta = LANE_BETA[set], gate = LANE_GATE[set];
        int cap = LANE_DEG[set];
        int K = 12;
        float[] sx = new float[size];
        float[] sy = new float[size];
        boolean[] isOff = new boolean[size];
        boolean[] isSiteArr = new boolean[size];
        boolean[] isMerged = new boolean[size];
        int[] kindArr = new int[size];
        for (int i = 0; i < size; i++) {
            StarSys s = this.systems.get(i);
            sx[i] = s.x;
            sy[i] = s.y;
            boolean site = isSite(s);
            isSiteArr[i] = site;
            isMerged[i] = s.merged;
            isOff[i] = s.merged || site || s.hz >= 0;
            kindArr[i] = s.kind;
        }
        int[][] near = new int[size][];
        double[] spacing = new double[size];
        for (int a = 0; a < size; a++) {
            report(LANES_AT, LANES_AT + 0.2f, a, size);
            if (isOff[a]) { near[a] = new int[0]; continue; }
            int[] ids = new int[K];
            double[] ds = new double[K];
            int cnt = 0;
            float ax = sx[a], ay = sy[a];
            for (int b = 0; b < size; b++) {
                if (b == a || isOff[b]) continue;
                double dx = ax - sx[b], dy = ay - sy[b];
                double d2 = dx * dx + dy * dy;
                if (cnt == K && d2 >= ds[K - 1] * ds[K - 1]) continue;
                double d = Math.sqrt(d2);
                int at = cnt < K ? cnt++ : K - 1;
                while (at > 0 && ds[at - 1] > d) { ds[at] = ds[at - 1]; ids[at] = ids[at - 1]; at--; }
                ds[at] = d;
                ids[at] = b;
            }
            near[a] = Arrays.copyOf(ids, cnt);
            double sp = 0;
            int m = Math.min(3, cnt);
            for (int k = 0; k < m; k++) sp += ds[k];
            spacing[a] = m > 0 ? sp / m : 1;
        }
        // candidate lanes, shortest first
        ArrayList<double[]> cand = new ArrayList<>();
        for (int a = 0; a < size; a++) {
            report(LANES_AT + 0.2f, 1, a, size);
            for (int b : near[a]) {
                if (b <= a && contains(near[b], a)) continue; // each pair once
                double dx = sx[a] - sx[b], dy = sy[a] - sy[b];
                double d = Math.sqrt(dx * dx + dy * dy);
                if (d > gate * Math.max(spacing[a], spacing[b]) || d > gate * 1.6d * Math.min(spacing[a], spacing[b])) continue;
                if (!lensEmpty(a, b, beta, near)) continue;
                cand.add(new double[]{d, a, b});
            }
        }
        Collections.sort(cand, new Comparator<double[]>() {
            @Override
            public int compare(double[] p, double[] q) {
                return Double.compare(p[0], q[0]);
            }
        });
        for (double[] c : cand) {
            int a = (int) c[1], b = (int) c[2];
            if (iArr[a] >= cap || iArr[b] >= cap || connected(arrayList, a, b)) continue;
            arrayList.add(new int[]{a, b});
            iArr[a]++;
            iArr[b]++;
        }
        // the pieces, then bridges between them: shortest first, a spanning tree of pieces, never crossing a lane
        int[] comp = new int[size];
        for (int a = 0; a < size; a++) comp[a] = a;
        for (int[] l : arrayList) union(comp, l[0], l[1]);
        int[] piece = new int[size];
        for (int a = 0; a < size; a++) piece[a] = find(comp, a);
        ArrayList<double[]> links = new ArrayList<>();
        double[] bestD = new double[size];
        int[] bestB = new int[size];
        int[] stamp = new int[size];
        int[] seenPieces = new int[size];
        int curStamp = 0;
        for (int a = 0; a < size; a++) {
            if (isOff[a]) continue;
            // each star's nearest neighbour in every other piece within reach of its own nearest one
            curStamp++;
            int seenCnt = 0;
            float ax = sx[a], ay = sy[a];
            int pa = piece[a];
            for (int b = 0; b < size; b++) {
                if (isOff[b]) continue;
                int pb = piece[b];
                if (pb == pa) continue;
                double dx = ax - sx[b], dy = ay - sy[b];
                double d2 = dx * dx + dy * dy;
                if (stamp[pb] != curStamp) {
                    stamp[pb] = curStamp;
                    bestD[pb] = Math.sqrt(d2);
                    bestB[pb] = b;
                    seenPieces[seenCnt++] = pb;
                } else {
                    double prev = bestD[pb];
                    if (d2 < prev * prev) {
                        bestD[pb] = Math.sqrt(d2);
                        bestB[pb] = b;
                    }
                }
            }
            for (int i = 0; i < seenCnt; i++) {
                int pb = seenPieces[i];
                links.add(new double[]{bestD[pb], a, bestB[pb]});
            }
        }
        Collections.sort(links, new Comparator<double[]>() {
            @Override
            public int compare(double[] p, double[] q) {
                return Double.compare(p[0], q[0]);
            }
        });
        int[] tree = new int[size];
        for (int a = 0; a < size; a++) tree[a] = piece[a];
        ArrayList<double[]> spare = new ArrayList<>();
        for (int pass = 0; pass < 2; pass++) { // second pass: if every way across would cross a lane, cross anyway
            for (double[] c : links) {
                int a = (int) c[1], b = (int) c[2];
                if (find(tree, a) == find(tree, b)) {
                    if (pass == 0) spare.add(c);
                    continue;
                }
                if (pass == 0 && crosses(arrayList, a, b)) continue;
                arrayList.add(new int[]{a, b});
                iArr[a]++;
                iArr[b]++;
                union(tree, a, b);
            }
        }
        // a few more bridges on the denser settings, so not every choke point is the only way through
        int pieces = 0;
        for (int a = 0; a < size; a++) if (!isOff[a] && piece[a] == a) pieces++;
        int extra = set == 0 ? 0 : set == 1 ? pieces / 5 : set == 2 ? pieces / 3 : pieces / 2;
        HashSet<Long> joined = new HashSet<>();
        for (int[] l : arrayList) if (piece[l[0]] != piece[l[1]]) joined.add(pairKey(piece[l[0]], piece[l[1]]));
        double longest = 0;
        for (int[] l : arrayList) {
            if (piece[l[0]] != piece[l[1]]) {
                double dx = sx[l[0]] - sx[l[1]], dy = sy[l[0]] - sy[l[1]];
                longest = Math.max(longest, Math.sqrt(dx * dx + dy * dy));
            }
        }
        for (double[] c : spare) {
            if (extra <= 0) break;
            int a = (int) c[1], b = (int) c[2];
            if (c[0] > longest * 0.9d || !joined.add(pairKey(piece[a], piece[b]))) continue;
            if (connected(arrayList, a, b) || crosses(arrayList, a, b)) continue;
            arrayList.add(new int[]{a, b});
            iArr[a]++;
            iArr[b]++;
            extra--;
        }
        // each deep-space site hangs off its nearest star by one dead-end lane: never a shortcut through a choke point
        for (int a = 0; a < size; a++) {
            if (isMerged[a] || !isSiteArr[a]) continue;
            int best = -1;
            double bd2 = Double.MAX_VALUE;
            float ax = sx[a], ay = sy[a];
            for (int b = 0; b < size; b++) {
                if (isOff[b] || kindArr[b] == 8) continue;
                double dx = ax - sx[b], dy = ay - sy[b];
                double d2 = dx * dx + dy * dy;
                if (d2 < bd2) {
                    bd2 = d2;
                    best = b;
                }
            }
            if (best < 0) continue;
            arrayList.add(new int[]{best, a});
            iArr[best]++;
            iArr[a]++;
        }
        this.laneCount = arrayList.size();
        this.laneA = new int[this.laneCount];
        this.laneB = new int[this.laneCount];
        this.neighbors = new int[size][];
        for (int i20 = 0; i20 < size; i20++) {
            this.neighbors[i20] = new int[iArr[i20]];
        }
        int[] iArr4 = new int[size];
        int i21 = 0;
        while (true) {
            int i22 = i21;
            if (i22 < this.laneCount) {
                int i23 = arrayList.get(i22)[0];
                int i24 = arrayList.get(i22)[1];
                this.laneA[i22] = i23;
                this.laneB[i22] = i24;
                int[] iArr5 = this.neighbors[i23];
                int i25 = iArr4[i23];
                iArr4[i23] = i25 + 1;
                iArr5[i25] = i24;
                int[] iArr6 = this.neighbors[i24];
                int i26 = iArr4[i24];
                iArr4[i24] = i26 + 1;
                iArr6[i26] = i23;
                i21 = i22 + 1;
            } else {
                return;
            }
        }
    }

    void rebuildLanes() {
        // the generated galaxy's lanes and wormholes are rebuilt from its own stars only; revealed pockets keep their links
        ArrayList<StarSys> extra = new ArrayList<>(this.systems.subList(base(), this.systems.size()));
        this.systems.subList(base(), this.systems.size()).clear();
        buildLanes();
        addWormholes();
        this.systems.addAll(extra);
        this.baseLanes = this.laneCount;
        this.baseWorms = this.wormA.length;
        applyPocketLinks();
    }

    // ================= hidden pockets: dormant stars that a cosmic event uncovers =================

    static final int PK_NEBULA = 0, PK_CLUSTER = 1, PK_WORMHOLE = 2, PK_BIRTH = 3;
    /** pockets behind hidden wormholes, each with its own character */
    static final int PK_GARDEN = 4, PK_FORGE = 5, PK_RELIC = 6, PK_SHIMMER = 7;
    static final String[] POCKET_KINDS = {"Nebula", "Cluster", "Wormhole", "Newborn star", "Garden", "Forge", "Reliquary", "Shimmer"};
    /** what a hidden pocket gives the worlds settled in it */
    static final String[] POCKET_EFFECT = {null, null, null, null, "teeming with life · growth +25%, food +20%", "rich in ore · structurals +40%",
            "old ruins everywhere · science +40%", "space itself glitters · exotics +60%"};
    /** pocket ids from here on lie behind hidden wormholes: id = HIDDEN0 + which one */
    static final int HIDDEN0 = 50000;
    /** days a colony or parked craft needs in a hidden wormhole's system to find it */
    static final double HIDDEN_DAYS = 12;
    /** pocket ids from here on are stars born in a supernova's nebula: id = BIRTH0 + parent system * 4 + which one (0, 1) */
    static final int BIRTH0 = 100000;

    static int birthId(int parent, int k) {
        return BIRTH0 + parent * 4 + k;
    }

    /** ordinary pockets revealed so far (newborn stars don't count toward the limit) */
    int rimPockets() {
        int n = 0;
        for (Pocket p : this.pockets) if (p.kind != PK_BIRTH && p.id < HIDDEN0) n++;
        return n;
    }
    /** the most pockets a single-player galaxy reveals */
    static final int MAX_POCKETS_SOLO = 3;

    private int[] hidden;

    /**
     * The systems hiding a wormhole mouth (a few, scattered, fixed by the seed): hidden[k] leads to pocket HIDDEN0 + k.
     * Not a wormhole mouth already, not a hazard star or a deep-space site, and well apart from each other.
     */
    int[] hiddenWorms() {
        if (hidden != null) return hidden;
        int nb = base();
        Random r = new Random(this.seed * 0x9E3779B97F4A7C15L ^ 0x41D0E5L);
        ArrayList<Integer> cand = new ArrayList<>();
        for (int i = 0; i < nb; i++) {
            StarSys st = this.systems.get(i);
            if (st.merged || st.hz >= 0 || isSite(st) || st.kind == 8 || st.kind == 7 || baseMouth(i)) continue;
            cand.add(i);
        }
        Collections.shuffle(cand, r);
        int want = Math.max(2, Math.min(6, nb / 150));
        double sep = RADIUS * this.scale * 0.35;
        ArrayList<Integer> pick = new ArrayList<>();
        for (int c : cand) {
            if (pick.size() >= want) break;
            boolean ok = true;
            for (int q : pick) if (dist(c, q) < sep) ok = false;
            if (ok) pick.add(c);
        }
        hidden = new int[pick.size()];
        for (int i = 0; i < hidden.length; i++) hidden[i] = pick.get(i);
        return hidden;
    }

    /** a mouth of one of the generated galaxy's own wormholes */
    boolean baseMouth(int sys) {
        int bw = this.baseWorms < 0 ? this.wormA.length : Math.min(this.baseWorms, this.wormA.length);
        for (int i = 0; i < bw; i++) if (this.wormA[i] == sys || this.wormB[i] == sys) return true;
        return false;
    }

    /** which hidden wormhole this system hides (-1: none) */
    int hiddenAt(int sys) {
        int[] h = hiddenWorms();
        for (int i = 0; i < h.length; i++) if (h[i] == sys) return i;
        return -1;
    }

    /** the kind of the pocket behind hidden wormhole k: every kind once before any repeats */
    int hiddenKind(int k) {
        int[] order = {PK_GARDEN, PK_FORGE, PK_RELIC, PK_SHIMMER};
        Random r = new Random(this.seed ^ 0x7A11E5L);
        for (int i = order.length - 1; i > 0; i--) {
            int j = r.nextInt(i + 1), t = order[i];
            order[i] = order[j];
            order[j] = t;
        }
        return order[k % order.length];
    }

    /** a hidden pocket's kind for a system inside it (-1: none) */
    int pocketKindAt(int sys) {
        if (this.pockets.isEmpty() || sys < base()) return -1;
        Pocket p = pocketOf(sys);
        return p == null || p.kind < PK_GARDEN ? -1 : p.kind;
    }

    /** a pocket of 5-10 stars, known from the galaxy's seed but hidden until an event reveals it */
    static final class Pocket {
        int id, kind, first, count, gate = -1;
        float cx, cy;
        String name;
    }

    /** stars the galaxy was generated with (-1 = none revealed yet: all of them); revealed pockets come after */
    int baseCount = -1;
    /** lanes and wormholes of the generated galaxy (the rest belong to pockets) */
    int baseLanes = -1, baseWorms = -1;
    final ArrayList<Pocket> pockets = new ArrayList<>();
    final ArrayList<int[]> pocketLanes = new ArrayList<>();
    final ArrayList<int[]> pocketWorms = new ArrayList<>();

    /** how many stars the galaxy was generated with (what a save needs to regenerate it) */
    int base() {
        return this.baseCount < 0 ? this.systems.size() : this.baseCount;
    }

    /** how far out the furthest star lies (pockets can lie past the generated rim) */
    double extent() {
        double m = RADIUS * this.scale;
        for (Pocket p : this.pockets) m = Math.max(m, Math.hypot(p.cx, p.cy) + 140);
        return m;
    }

    boolean revealed(int id) {
        for (Pocket p : this.pockets) if (p.id == id) return true;
        return false;
    }

    /** the pocket a system belongs to, or null for the galaxy's own stars */
    Pocket pocketOf(int sys) {
        for (Pocket p : this.pockets) if (sys >= p.first && sys < p.first + p.count) return p;
        return null;
    }

    /**
     * Brings pocket `id` into the galaxy. Its stars are fixed by the galaxy's seed and the id, so every phone (and every
     * reload) makes the same ones; pockets must be revealed in the same order everywhere so system indices match.
     * Nebula and cluster pockets lie just past the galaxy's edge, joined by a couple of hyperlanes; a wormhole pocket lies
     * far out, reachable only through a new wormhole from one of the galaxy's own stars.
     */
    Pocket revealPocket(int id) {
        if (revealed(id)) return null;
        if (this.baseCount < 0) this.baseCount = this.systems.size();
        if (this.baseLanes < 0) this.baseLanes = this.laneCount;
        if (this.baseWorms < 0) this.baseWorms = this.wormA.length;
        if (id >= BIRTH0) return revealBirth(id);
        Random r = new Random(this.seed * 0x2545F4914F6CDD1DL + (id + 1) * 0x9E3779B97F4A7C15L);
        Pocket p = new Pocket();
        p.id = id;
        p.kind = r.nextInt(3);
        int hk = id >= HIDDEN0 ? id - HIDDEN0 : -1;
        if (hk >= 0) {
            if (hk >= hiddenWorms().length) return null;
            p.kind = hiddenKind(hk);
            p.gate = hiddenWorms()[hk];
        }
        p.first = this.systems.size();
        int n = 5 + r.nextInt(6);
        double maxR = 0;
        for (int i = 0; i < base(); i++) maxR = Math.max(maxR, Math.hypot(this.systems.get(i).hx, this.systems.get(i).hy));
        // the direction furthest from earlier pockets (several tries), so pockets spread around the rim
        double best = -1, ang = 0;
        for (int t = 0; t < 8; t++) {
            double a = r.nextDouble() * Math.PI * 2, d = 1e9;
            for (Pocket q : this.pockets) d = Math.min(d, Math.abs(Math.atan2(Math.sin(a - Math.atan2(q.cy, q.cx)), Math.cos(a - Math.atan2(q.cy, q.cx)))));
            if (d > best) {
                best = d;
                ang = a;
            }
        }
        if (hk >= 0) { // out past the rim, beyond the star that hides the way in
            StarSys gs = this.systems.get(p.gate);
            ang = Math.atan2(gs.hy, gs.hx) + (r.nextDouble() - 0.5) * 0.5;
        }
        double rad = maxR + (p.kind == PK_WORMHOLE || hk >= 0 ? 300 : 110);
        p.cx = (float) (Math.cos(ang) * rad);
        p.cy = (float) (Math.sin(ang) * rad);
        HashSet<String> names = new HashSet<>();
        for (StarSys q : this.systems) names.add(q.name);
        double[] odds = KIND_ODDS.clone();
        odds[7] = 0; // no black holes in a pocket
        double tot = 0;
        for (double o : odds) tot += o;
        for (int i = 0; i < n; i++) {
            StarSys st = new StarSys();
            st.seed = r.nextLong();
            st.index = this.systems.size();
            st.owner = this;
            float x = p.cx, y = p.cy;
            for (int t = 0; t < 40; t++) {
                double a = r.nextDouble() * Math.PI * 2, d = 20 + r.nextDouble() * 120;
                x = (float) (p.cx + Math.cos(a) * d);
                y = (float) (p.cy + Math.sin(a) * d);
                boolean ok = true;
                for (int k = p.first; k < this.systems.size(); k++) if (Math.hypot(this.systems.get(k).x - x, this.systems.get(k).y - y) < 30) ok = false;
                if (ok) break;
            }
            st.x = st.hx = x;
            st.y = st.hy = y;
            double u = r.nextDouble() * tot, acc = 0;
            st.kind = 0;
            for (int k = 0; k < odds.length; k++) {
                acc += odds[k];
                if (u < acc) {
                    st.kind = k;
                    break;
                }
            }
            starMass(st, r);
            st.color = kindColor(st);
            String nm;
            do {
                StringBuilder sb = new StringBuilder();
                int sy = r.nextInt(2) + 2;
                for (int k = 0; k < sy; k++) sb.append(SYL[r.nextInt(SYL.length)]);
                sb.setCharAt(0, Character.toUpperCase(sb.charAt(0)));
                nm = sb.toString();
            } while (!names.add(nm));
            st.name = nm;
            // newly uncovered stars are worth the trip: life is common out there
            st.habitable = (st.kind <= 2 || st.kind == 4) && r.nextDouble() < (p.kind == PK_GARDEN ? 0.9 : 0.45);
            if (st.habitable) this.habitableCount++;
            buildPlanets(st, this.gen);
            if (this.gen >= 13) fitMoons(st);
            this.systems.add(st);
        }
        p.count = n;
        p.name = this.systems.get(p.first).name + " " + POCKET_KINDS[p.kind];
        // lanes inside the pocket: a tree joining each star to its nearest already-joined neighbour, plus one shortcut
        for (int i = p.first + 1; i < p.first + n; i++) {
            int bj = p.first;
            for (int j = p.first; j < i; j++) if (dist(i, j) < dist(i, bj)) bj = j;
            this.pocketLanes.add(new int[]{bj, i});
        }
        if (n > 4) this.pocketLanes.add(new int[]{p.first + n - 1, p.first + n / 2 - 1});
        // the way in
        int near = p.first; // the pocket star closest to the galaxy
        for (int i = p.first; i < p.first + n; i++) if (Math.hypot(this.systems.get(i).x, this.systems.get(i).y) < Math.hypot(this.systems.get(near).x, this.systems.get(near).y)) near = i;
        ArrayList<Integer> order = new ArrayList<>();
        for (int i = 0; i < base(); i++) if (!this.systems.get(i).merged && this.systems.get(i).kind != 8) order.add(i);
        final int nr = near;
        Collections.sort(order, new java.util.Comparator<Integer>() {
            public int compare(Integer a, Integer b) {
                return Double.compare(dist(a, nr), dist(b, nr));
            }
        });
        if (hk >= 0) {
            this.pocketWorms.add(new int[]{p.gate, near});
        } else if (p.kind == PK_WORMHOLE) {
            for (int g : order) {
                if (wormTo(g) >= 0) continue;
                p.gate = g;
                this.pocketWorms.add(new int[]{g, near});
                break;
            }
        } else {
            for (int i = 0; i < Math.min(2, order.size()); i++) this.pocketLanes.add(new int[]{order.get(i), near});
        }
        this.pockets.add(p);
        applyPocketLinks();
        return p;
    }

    /**
     * A star born in a supernova's nebula. Only a few percent of a cloud's gas ever ends up in stars, and what's there is
     * mostly the gas the blast swept up, so a nebula makes one or two, and mostly the small ones stars usually are:
     * red dwarfs, sometimes an orange one. It sits inside the cloud, a short hop from the remnant, still wrapped in the
     * disc its planets will form from. Fixed by the galaxy's seed and the id, like every pocket.
     */
    private Pocket revealBirth(int id) {
        int parent = (id - BIRTH0) / 4, k = (id - BIRTH0) % 4;
        if (parent < 0 || parent >= this.systems.size()) return null;
        StarSys par = this.systems.get(parent);
        Random r = new Random(this.seed * 0x2545F4914F6CDD1DL + (long) id * 0x9E3779B97F4A7C15L);
        Pocket p = new Pocket();
        p.id = id;
        p.kind = PK_BIRTH;
        p.first = this.systems.size();
        p.count = 1;
        StarSys st = new StarSys();
        st.seed = r.nextLong();
        st.index = this.systems.size();
        st.owner = this;
        float x = par.hx, y = par.hy;
        for (int t = 0; t < 60; t++) {
            double a = r.nextDouble() * Math.PI * 2 + k * 2.1, d = 16 + r.nextDouble() * 22;
            x = (float) (par.hx + Math.cos(a) * d);
            y = (float) (par.hy + Math.sin(a) * d);
            boolean ok = true;
            for (StarSys q : this.systems) if (!q.merged && Math.hypot(q.hx - x, q.hy - y) < 11) ok = false;
            if (ok) break;
        }
        st.x = st.hx = x;
        st.y = st.hy = y;
        st.kind = r.nextDouble() < 0.75 ? K_RED : K_ORANGE;
        starMass(st, r);
        st.color = kindColor(st);
        st.newborn = true;
        st.bornOf = parent;
        HashSet<String> names = new HashSet<>();
        for (StarSys q : this.systems) names.add(q.name);
        String nm;
        do {
            StringBuilder sb = new StringBuilder();
            int sy = r.nextInt(2) + 2;
            for (int j = 0; j < sy; j++) sb.append(SYL[r.nextInt(SYL.length)]);
            sb.setCharAt(0, Character.toUpperCase(sb.charAt(0)));
            nm = sb.toString();
        } while (!names.add(nm));
        st.name = nm;
        st.habitable = false; // far too young: its worlds haven't formed yet
        this.systems.add(st);
        p.cx = x;
        p.cy = y;
        p.name = nm;
        // lanes: to the remnant it was born beside, and to the nearest other star
        this.pocketLanes.add(new int[]{parent, st.index});
        int best = -1;
        double bd = 1e18;
        for (int i = 0; i < this.systems.size() - 1; i++) {
            StarSys q = this.systems.get(i);
            if (i == parent || q.merged || q.kind == 8) continue;
            double d = Math.hypot(q.hx - x, q.hy - y);
            if (d < bd) {
                bd = d;
                best = i;
            }
        }
        if (best >= 0 && bd < 90) this.pocketLanes.add(new int[]{best, st.index});
        this.pockets.add(p);
        applyPocketLinks();
        return p;
    }

    /** the generated lanes and wormholes plus every pocket's own */
    private void applyPocketLinks() {
        int bl = Math.max(0, Math.min(this.baseLanes < 0 ? this.laneCount : this.baseLanes, this.laneA.length));
        int bw = Math.max(0, Math.min(this.baseWorms < 0 ? this.wormA.length : this.baseWorms, this.wormA.length));
        int[] la = Arrays.copyOf(this.laneA, bl + this.pocketLanes.size()), lb = Arrays.copyOf(this.laneB, bl + this.pocketLanes.size());
        for (int i = 0; i < this.pocketLanes.size(); i++) {
            la[bl + i] = this.pocketLanes.get(i)[0];
            lb[bl + i] = this.pocketLanes.get(i)[1];
        }
        this.laneA = la;
        this.laneB = lb;
        this.laneCount = la.length;
        int[] wa = Arrays.copyOf(this.wormA, bw + this.pocketWorms.size()), wb = Arrays.copyOf(this.wormB, bw + this.pocketWorms.size());
        for (int i = 0; i < this.pocketWorms.size(); i++) {
            wa[bw + i] = this.pocketWorms.get(i)[0];
            wb[bw + i] = this.pocketWorms.get(i)[1];
        }
        this.wormA = wa;
        this.wormB = wb;
        int n = this.systems.size();
        int[] deg = new int[n];
        for (int i = 0; i < this.laneCount; i++) {
            deg[la[i]]++;
            deg[lb[i]]++;
        }
        this.neighbors = new int[n][];
        for (int i = 0; i < n; i++) this.neighbors[i] = new int[deg[i]];
        int[] at = new int[n];
        for (int i = 0; i < this.laneCount; i++) {
            this.neighbors[la[i]][at[la[i]]++] = lb[i];
            this.neighbors[lb[i]][at[lb[i]]++] = la[i];
        }
    }

    /** a star's mass (and a binary's companion), by kind */
    static void starMass(StarSys st, Random random) {
        switch (st.kind) {
            case 0: st.m1 = 1500.0d + (random.nextDouble() * 1900.0d); break;
            case 1: st.m1 = 4000.0d + (random.nextDouble() * 4500.0d); break;
            case 2: st.m1 = 12000.0d + (random.nextDouble() * 16000.0d); break;
            case 3: st.m1 = 42000.0d + (random.nextDouble() * 16000.0d); break;
            case 4:
                st.m1 = 5000.0d + (random.nextDouble() * 12000.0d);
                st.m2 = st.m1 * (0.35d + (random.nextDouble() * 0.6d));
                st.sep = Math.max(45.0d + (random.nextDouble() * 50.0d), binaryGap(st.m1, st.m2));
                break;
            case 5: st.m1 = 8000.0d + (random.nextDouble() * 12000.0d); break;
            case 6: st.m1 = 6000.0d + (random.nextDouble() * 9000.0d); break;
            default: st.m1 = 65000.0d + (random.nextDouble() * 80000.0d); break;
        }
    }

    // ---- wormholes: a few pairs of far-apart stars joined by a single jump ----
    int[] wormA = new int[0], wormB = new int[0];

    /** the other end of this system's wormhole, or -1 */
    int wormTo(int sys) {
        for (int i = 0; i < wormA.length; i++) {
            if (wormA[i] == sys) return wormB[i];
            if (wormB[i] == sys) return wormA[i];
        }
        return -1;
    }

    /** jumps between two systems along hyperlanes only (up to max, else max + 1) */
    private int laneJumps(int from, int to, int max) {
        if (from == to) return 0;
        HashSet<Integer> seen = new HashSet<>();
        ArrayList<Integer> cur = new ArrayList<>();
        cur.add(from);
        seen.add(from);
        for (int d = 1; d <= max; d++) {
            ArrayList<Integer> next = new ArrayList<>();
            for (int x : cur) for (int y : this.neighbors[x]) {
                if (y == to) return d;
                if (seen.add(y)) next.add(y);
            }
            cur = next;
        }
        return max + 1;
    }

    /**
     * 4-5 wormhole pairs (fewer in small galaxies) linking stars far apart. They are not hyperlanes: a craft
     * crosses by flying into a mouth inside the system. Uses its own random stream, so the rest of the galaxy is unchanged.
     */
    void addWormholes() {
        if (this.gen >= 6) {
            addWormholesStrategic();
            return;
        }
        addWormholesV5();
    }

    /** hyperlane jumps from one system to every other (-1: unreachable) */
    int[] jumpsFrom(int from) {
        int n = this.systems.size();
        int[] d = new int[n];
        java.util.Arrays.fill(d, -1);
        int[] q = new int[n];
        int h = 0, t = 0;
        q[t++] = from;
        d[from] = 0;
        while (h < t) {
            int x = q[h++];
            for (int y : this.neighbors[x]) {
                if (d[y] < 0) {
                    d[y] = d[x] + 1;
                    q[t++] = y;
                }
            }
        }
        return d;
    }

    /** how much a system is worth reaching through a wormhole: living worlds, notable systems */
    private double wormValue(StarSys s) {
        double v = 0;
        if (s.habitable) v += 1.0;
        if (s.special >= 0) v += 1.3;
        if (s.kind == 2) v += 0.2;
        return v;
    }

    /**
     * Wormholes, gen 6: about one pair per 85 stars (none below 60, at most 7). Placed on purpose rather than at random:
     * each pair is a big hyperlane shortcut between worthwhile systems (living worlds, notable stars) out on the
     * galaxy's far reaches; the first one opens a few jumps from where a civilisation starts, so it can be found early;
     * the pairs head in different directions and their mouths stay apart.
     */
    void addWormholesStrategic() {
        int n = this.systems.size();
        wormA = new int[0];
        wormB = new int[0];
        if (n < 60 || this.neighbors == null) return;
        int pairs = Math.max(1, Math.min(7, (int) Math.round(n / 85.0)));
        Random r = new Random(this.seed * 0x9E3779B97F4A7C15L + 1777);
        double span = 0;
        for (StarSys a : this.systems) if (!a.merged) span = Math.max(span, Math.hypot(a.x, a.y));
        // where a civilisation starts (as the game picks it), and the galaxy's hub
        StarSys home = randomHabitable(new Random(this.seed), null);
        int homeIdx = home != null ? home.index : -1;
        int hub = 0;
        double best = Double.MAX_VALUE;
        for (StarSys a : this.systems) {
            double d = Math.hypot(a.x, a.y);
            if (!a.merged && d < best) {
                best = d;
                hub = a.index;
            }
        }
        int[] fromHub = jumpsFrom(hub);
        int[] fromHome = homeIdx >= 0 ? jumpsFrom(homeIdx) : null;
        int far = 1;
        for (int d : fromHub) far = Math.max(far, d);
        // mouth candidates: real stars, not the home system or its doorstep
        ArrayList<Integer> ok = new ArrayList<>();
        for (StarSys a : this.systems) {
            if (a.merged || a.kind == 8 || isSite(a) || fromHub[a.index] < 0) continue;
            if (fromHome != null && fromHome[a.index] >= 0 && fromHome[a.index] < 3) continue;
            ok.add(a.index);
        }
        if (ok.size() < 4) return;
        // score sampled pairs: shortcut size, what's at each end, how remote the ends are
        ArrayList<double[]> cand = new ArrayList<>(); // {score, a, b, gateway}
        int samples = Math.min(ok.size(), 160);
        java.util.Collections.shuffle(ok, r);
        for (int si = 0; si < samples; si++) {
            int a = ok.get(si);
            int[] ja = jumpsFrom(a);
            StarSys sa = this.systems.get(a);
            boolean gate = fromHome != null && fromHome[a] >= 3 && fromHome[a] <= 7;
            for (int b : ok) {
                if (b == a || ja[b] < 0) continue;
                StarSys sb = this.systems.get(b);
                double ed = Math.hypot(sa.x - sb.x, sa.y - sb.y);
                if (ed < span * 0.55) continue;                       // far apart across the galaxy
                if (ja[b] < Math.max(8, far * 0.6)) continue;           // a real shortcut
                double sc = 2.5 * Math.min(ja[b], 80) / 80.0
                        + wormValue(sa) + 1.3 * wormValue(sb)            // the far end is the prize
                        + 0.8 * (fromHub[a] + fromHub[b]) / (2.0 * far)  // out on the galaxy's reaches
                        + 0.25 * r.nextDouble();
                cand.add(new double[]{sc, a, b, gate ? 1 : 0});
            }
        }
        java.util.Collections.sort(cand, new java.util.Comparator<double[]>() {
            public int compare(double[] x, double[] y) {
                return Double.compare(y[0], x[0]);
            }
        });
        ArrayList<int[]> found = new ArrayList<>();
        boolean[] used = new boolean[n];
        // the first: a gateway a few jumps from home, so the first wormhole is a discovery, not a rumour
        for (double[] c : cand) {
            if (c[3] == 1 && fits((int) c[1], (int) c[2], found, used, span)) {
                take((int) c[1], (int) c[2], found, used);
                break;
            }
        }
        for (double[] c : cand) {
            if (found.size() >= pairs) break;
            if (fits((int) c[1], (int) c[2], found, used, span)) take((int) c[1], (int) c[2], found, used);
        }
        wormA = new int[found.size()];
        wormB = new int[found.size()];
        for (int i = 0; i < found.size(); i++) {
            wormA[i] = found.get(i)[0];
            wormB[i] = found.get(i)[1]; // not a lane: a craft has to fly into the mouth to cross
        }
    }

    private void take(int a, int b, ArrayList<int[]> found, boolean[] used) {
        used[a] = used[b] = true;
        found.add(new int[]{a, b});
    }

    /** a pair fits beside the chosen ones: no shared or crowded mouths, and not running alongside another pair */
    private boolean fits(int a, int b, ArrayList<int[]> found, boolean[] used, double span) {
        if (used[a] || used[b]) return false;
        StarSys sa = this.systems.get(a), sb = this.systems.get(b);
        for (int[] f : found) {
            for (int e : f) {
                StarSys se = this.systems.get(e);
                if (Math.hypot(se.x - sa.x, se.y - sa.y) < span * 0.16 || Math.hypot(se.x - sb.x, se.y - sb.y) < span * 0.16) return false;
            }
            StarSys fa = this.systems.get(f[0]), fb = this.systems.get(f[1]);
            double ax = sb.x - sa.x, ay = sb.y - sa.y, bx = fb.x - fa.x, by = fb.y - fa.y;
            double cos = Math.abs(ax * bx + ay * by) / (Math.hypot(ax, ay) * Math.hypot(bx, by) + 1e-9);
            double mx = (sa.x + sb.x - fa.x - fb.x) / 2, my = (sa.y + sb.y - fa.y - fb.y) / 2;
            if (cos > 0.9 && Math.hypot(mx, my) < span * 0.35) return false; // a second road along the same route
        }
        return true;
    }

    /** gen 5 galaxies keep their original wormholes */
    void addWormholesV5() {
        int n = this.systems.size();
        wormA = new int[0];
        wormB = new int[0];
        if (n < 24 || this.neighbors == null) return;
        Random r = new Random(this.seed * 0x9E3779B97F4A7C15L + 777);
        int pairs = Math.min(4 + r.nextInt(2), n / 14);
        double span = 0;
        for (StarSys a : this.systems) if (!a.merged) span = Math.max(span, Math.hypot(a.x, a.y));
        boolean[] used = new boolean[n];
        ArrayList<int[]> found = new ArrayList<>();
        for (int tries = 0; tries < 400 && found.size() < pairs; tries++) {
            int a = r.nextInt(n), b = r.nextInt(n);
            if (a == b || used[a] || used[b]) continue;
            StarSys sa = this.systems.get(a), sb = this.systems.get(b);
            if (sa.merged || sb.merged || sa.kind == 8 || sb.kind == 8) continue;
            if (Math.hypot(sa.x - sb.x, sa.y - sb.y) < span * 0.7) continue; // far across the galaxy
            if (laneJumps(a, b, 5) <= 5) continue; // a real shortcut
            boolean close = false; // keep mouths apart from each other
            for (int[] f : found) for (int e : f) {
                StarSys se = this.systems.get(e);
                if (Math.hypot(se.x - sa.x, se.y - sa.y) < span * 0.18 || Math.hypot(se.x - sb.x, se.y - sb.y) < span * 0.18) close = true;
            }
            if (close) continue;
            used[a] = used[b] = true;
            found.add(new int[]{a, b});
        }
        wormA = new int[found.size()];
        wormB = new int[found.size()];
        for (int i = 0; i < found.size(); i++) {
            int a = found.get(i)[0], b = found.get(i)[1];
            wormA[i] = a;
            wormB[i] = b; // not a lane: a craft has to fly into the mouth to cross
        }
    }

    private double dist(int i, int i2) {
        StarSys starSys = this.systems.get(i);
        StarSys starSys2 = this.systems.get(i2);
        return Math.hypot(starSys.x - starSys2.x, starSys.y - starSys2.y);
    }

    private static boolean contains(int[] a, int v) {
        for (int x : a) if (x == v) return true;
        return false;
    }

    private static int find(int[] p, int a) {
        while (p[a] != a) { p[a] = p[p[a]]; a = p[a]; }
        return a;
    }

    private static void union(int[] p, int a, int b) {
        p[find(p, a)] = find(p, b);
    }

    private static long pairKey(int a, int b) {
        return a < b ? ((long) a << 32) | b : ((long) b << 32) | a;
    }

    /** no other star in the lens between a and b (lune-based beta-skeleton; the near lists hold every star that could be) */
    private boolean lensEmpty(int a, int b, double beta, int[][] near) {
        StarSys p = this.systems.get(a), q = this.systems.get(b);
        double pqx = p.x - q.x, pqy = p.y - q.y;
        double d = Math.sqrt(pqx * pqx + pqy * pqy), r = beta * d / 2 * 0.999;
        double r2 = r * r;
        double c1x = (1 - beta / 2) * p.x + (beta / 2) * q.x, c1y = (1 - beta / 2) * p.y + (beta / 2) * q.y;
        double c2x = (beta / 2) * p.x + (1 - beta / 2) * q.x, c2y = (beta / 2) * p.y + (1 - beta / 2) * q.y;
        for (int pass = 0; pass < 2; pass++) {
            for (int c : near[pass == 0 ? a : b]) {
                if (c == a || c == b) continue;
                StarSys s = this.systems.get(c);
                double dx1 = s.x - c1x, dy1 = s.y - c1y;
                if (dx1 * dx1 + dy1 * dy1 < r2) {
                    double dx2 = s.x - c2x, dy2 = s.y - c2y;
                    if (dx2 * dx2 + dy2 * dy2 < r2) return false;
                }
            }
        }
        return true;
    }

    private static boolean connected(ArrayList<int[]> arrayList, int i, int i2) {
        for (int[] iArr : arrayList) {
            if ((iArr[0] == i && iArr[1] == i2) || (iArr[0] == i2 && iArr[1] == i)) {
                return true;
            }
        }
        return false;
    }

    private boolean crosses(ArrayList<int[]> arrayList, int i, int i2) {
        StarSys starSys = this.systems.get(i);
        StarSys starSys2 = this.systems.get(i2);
        for (int[] iArr : arrayList) {
            if (iArr[0] != i && iArr[0] != i2 && iArr[1] != i && iArr[1] != i2) {
                StarSys starSys3 = this.systems.get(iArr[0]);
                StarSys starSys4 = this.systems.get(iArr[1]);
                if (segCross(starSys.x, starSys.y, starSys2.x, starSys2.y, starSys3.x, starSys3.y, starSys4.x, starSys4.y)) {
                    return true;
                }
            }
        }
        for (StarSys starSys5 : this.systems) {
            if (starSys5 != starSys && starSys5 != starSys2 && !starSys5.merged) {
                double d = starSys2.x - starSys.x;
                double d2 = starSys2.y - starSys.y;
                double d3 = ((((double) (starSys5.x - starSys.x)) * d) + (((double) (starSys5.y - starSys.y)) * d2)) / ((d * d) + (d2 * d2));
                if (d3 > 0.0d && d3 < 1.0d) {
                    double d4 = ((d * d3) + ((double) starSys.x)) - ((double) starSys5.x);
                    double d5 = ((d2 * d3) + ((double) starSys.y)) - ((double) starSys5.y);
                    if ((d4 * d4) + (d5 * d5) < 64.0d) {
                        return true;
                    }
                }
            }
        }
        return false;
    }

    private static boolean segCross(double d, double d2, double d3, double d4, double d5, double d6, double d7, double d8) {
        double dCross = ((d7 - d5) * (d2 - d6)) - ((d8 - d6) * (d - d5));
        double dCross2 = ((d7 - d5) * (d4 - d6)) - ((d8 - d6) * (d3 - d5));
        double dCross3 = ((d3 - d) * (d6 - d2)) - ((d4 - d2) * (d5 - d));
        double dCross4 = ((d3 - d) * (d8 - d2)) - ((d4 - d2) * (d7 - d));
        return (dCross > 0.0d) != (dCross2 > 0.0d) && (dCross3 > 0.0d) != (dCross4 > 0.0d);
    }

    private static double cross(double d, double d2, double d3, double d4, double d5, double d6) {
        return ((d3 - d) * (d6 - d2)) - ((d4 - d2) * (d5 - d));
    }

    /** the shortest route from a to b, by hyperlanes and wormholes (each a single jump); empty if none */
    int[] route(int a, int b) {
        return routeAvoiding(a, b, null, null);
    }

    int[] routeAvoiding(int a, int b, java.util.Set<Integer> closed) {
        return routeAvoiding(a, b, closed, null);
    }

    /** a and b are the two mouths of one wormhole */
    boolean wormHop(int a, int b) {
        return a >= 0 && wormTo(a) == b;
    }

    /** the route also uses a wormhole somewhere */
    boolean viaWorm(int[] r) {
        for (int i = 0; i + 1 < r.length; i++) if (wormHop(r[i], r[i + 1])) return true;
        return false;
    }

    /**
     * The shortest route from a to b by hyperlanes and wormholes that never enters a closed system, and never uses a
     * wormhole with a shut mouth at either end (the mouth's system itself still passes by lane); empty if none.
     */
    int[] routeAvoiding(int a, int b, java.util.Set<Integer> closed, java.util.Set<Integer> wormShut) {
        int n = systems.size();
        if (a < 0 || b < 0 || a >= n || b >= n || neighbors == null) return new int[0];
        int[] prev = new int[n];
        Arrays.fill(prev, -2);
        int[] q = new int[n];
        int h = 0, t = 0;
        q[t++] = a;
        prev[a] = -1;
        while (h < t) {
            int x = q[h++];
            if (x == b) break;
            if (x < neighbors.length && neighbors[x] != null) for (int y : neighbors[x]) {
                if (y < 0 || y >= n || prev[y] != -2 || (closed != null && closed.contains(y))) continue;
                prev[y] = x;
                q[t++] = y;
            }
            int w = wormTo(x);
            if (w >= 0 && w < n && prev[w] == -2 && (closed == null || !closed.contains(w))
                    && (wormShut == null || (!wormShut.contains(x) && !wormShut.contains(w)))) {
                prev[w] = x;
                q[t++] = w;
            }
        }
        if (prev[b] == -2) return new int[0];
        int len = 0;
        for (int i = b; i != -1; i = prev[i]) len++;
        int[] r = new int[len];
        for (int i = b, k = len - 1; i != -1; i = prev[i], k--) r[k] = i;
        return r;
    }

    /** hop counts from the `from` systems by hyperlanes and wormholes (-1: unreachable), with walls and shut mouths as in routeAvoiding */
    int[] hops(Iterable<Integer> from, int max, java.util.Set<Integer> walls, java.util.Set<Integer> wormShut) {
        int n = systems.size();
        int[] d = new int[n];
        Arrays.fill(d, -1);
        int[] q = new int[n];
        int h = 0, t = 0;
        for (int s : from) {
            if (s < 0 || s >= n || d[s] >= 0) continue;
            d[s] = 0;
            q[t++] = s;
        }
        while (h < t) {
            int x = q[h++];
            if (d[x] >= max || neighbors == null) continue;
            if (x < neighbors.length && neighbors[x] != null) for (int y : neighbors[x]) {
                if (y < 0 || y >= n || d[y] >= 0 || (walls != null && walls.contains(y))) continue;
                d[y] = d[x] + 1;
                q[t++] = y;
            }
            int w = wormTo(x);
            if (w >= 0 && w < n && d[w] < 0 && (walls == null || !walls.contains(w))
                    && (wormShut == null || (!wormShut.contains(x) && !wormShut.contains(w)))) {
                d[w] = d[x] + 1;
                q[t++] = w;
            }
        }
        return d;
    }

    static int kindColor(StarSys starSys) {
        switch (starSys.kind) {
            case 5:
                return -1511169;
            case 6:
                return -6231809;
            case 7:
                return -5213953;
            case 8:
                return -22448;
            default:
                return Body.starColor(starSys.m1);
        }
    }

    private static void buildCore(StarSys starSys) {
        double d;
        double dNextDouble;
        double d2;
        Random random = new Random(starSys.seed);
        int iNextInt = random.nextInt(3) + 3;
        double dNextDouble2 = 300.0d + (random.nextDouble() * 60.0d);
        int i = 0;
        int i2 = 1;
        while (i < iNextInt && dNextDouble2 < 1700.0d) {
            Planet planet = new Planet();
            planet.a = dNextDouble2;
            double dNextDouble3 = random.nextDouble();
            if (dNextDouble3 < 0.45d) {
                d = 1500.0d;
                dNextDouble = random.nextDouble();
                d2 = 2500.0d;
            } else if (dNextDouble3 < 0.8d) {
                d = 4000.0d;
                dNextDouble = random.nextDouble();
                d2 = 4500.0d;
            } else {
                d = 9000.0d;
                dNextDouble = random.nextDouble();
                d2 = 5000.0d;
            }
            planet.m = d + (dNextDouble * d2);
            planet.color = Body.starColor(planet.m);
            planet.name = starSys.name.replace(" A*", "") + " S" + i2;
            starSys.sStars.add(planet);
            dNextDouble2 *= 1.6d + (random.nextDouble() * 0.3d);
            i++;
            i2++;
        }
    }

    static double starRadius(int i, double d) {
        if (i == 8) {
            return Math.cbrt(d) * 0.12d;
        }
        if (i == 5) {
            return 0.09d * Math.cbrt(d);
        }
        if (i == 6) {
            return 0.035d * Math.cbrt(d);
        }
        if (i == 7) {
            return Math.cbrt(d) * 0.12d;
        }
        return Body.STAR_K * (d >= 40000.0d ? 1.33d : 1.0d) * Math.cbrt(d);
    }

    /** the star size the orbit layout was generated with, kept so planets stay where they were (0.9·cbrt) */
    /** closest a binary pair may orbit: 1.6× their touching distance, so the believable-size stars never graze */
    static double binaryGap(double m1, double m2) {
        return 1.6d * (starRadius(0, m1) + starRadius(0, m2));
    }

    static double genStarRadius(int i, double d) {
        return (i == 5 || i == 6 || i == 7 || i == 8) ? starRadius(i, d) : (d >= 40000.0d ? 1.2d : 0.9d) * Math.cbrt(d);
    }

    /** the formula the galaxy was generated with (kept so existing saves rebuild the same planets) */
    static double genHz(StarSys starSys) {
        return 150.0d * Math.pow(starSys.totalMass() / 20000.0d, 0.9d);
    }

    /** closest orbit planets are given around this star (clear of its surface, or of a binary pair) */
    static double innerOrbit(StarSys starSys) {
        double d = Math.max((genStarRadius(starSys.kind, starSys.m1) * 3.2d) + 8.0d, 22.0d);
        if (starSys.kind == 4) d = Math.max(d, starSys.sep * 3.3d);
        if (starSys.kind == 7) d = Math.max(d, 90.0d);
        if (starSys.kind == 5 || starSys.kind == 6) d = Math.max(d, 55.0d);
        return d;
    }

    /**
     * Where liquid water is possible: grows with the star's light, but for dim stars (red and orange dwarfs) and
     * binaries it starts just outside the closest safe orbit, where their living worlds actually sit.
     */
    static double habitableZone(StarSys starSys) {
        double hz = genHz(starSys);
        if (starSys.kind <= 4) {
            hz = Math.max(hz, innerOrbit(starSys) * 1.1d);
            // a homeworld widened out to hold its moons still sits in the zone: the zone follows the living world
            double bio = 0;
            for (Planet p : starSys.planets) if (p.living() && p.host < 0 && (bio == 0 || p.a < bio)) bio = p.a;
            if (bio > hz * 1.25d) hz = bio / 1.1d;
        }
        return hz;
    }

    /** the type of a world forming where any of these can, or -1 for none */
    private static int form(WorldGen by, Random random, boolean temperate, int... types) {
        return by == null || by.def.worlds().isEmpty() ? pick(random, types) : by.pick(random, temperate, types);
    }

    static void buildPlanets(StarSys starSys, int gen) {
        final WorldGen by = starSys.owner == null ? null : starSys.owner.recipe;
        int iPick;
        double dMin;
        double d;
        double d2;
        double d3;
        double dNextDouble;
        double d4;
        Random random = new Random(starSys.seed);
        double d5 = starSys.totalMass();
        boolean z = starSys.kind == 5 || starSys.kind == 6 || starSys.kind == 7;
        double dMax = Math.max((genStarRadius(starSys.kind, starSys.m1) * 3.2d) + 8.0d, 22.0d);
        if (starSys.kind == 4) {
            dMax = Math.max(dMax, starSys.sep * 3.3d);
        }
        if (starSys.kind == 7) {
            dMax = Math.max(dMax, 90.0d);
        }
        if (starSys.kind == 5 || starSys.kind == 6) {
            dMax = Math.max(dMax, 55.0d);
        }
        double dMax2 = Math.max(genHz(starSys), 1.15d * dMax);
        if (z) {
            dMax2 = (1.2d + random.nextDouble()) * dMax;
        }
        int iNextInt = by == null || by.def.planets() == null ? random.nextInt(6) + 2 : by.planetCount(random, starSys.habitable);
        if (iNextInt == 0) return;
        int iNextInt2 = random.nextInt(Math.min(iNextInt, 3));
        ArrayList arrayList = new ArrayList();
        arrayList.add(Double.valueOf(dMax2));
        double dNextDouble2 = dMax2;
        for (int i = 0; i < iNextInt2; i++) {
            dNextDouble2 /= 1.45d + (random.nextDouble() * 0.3d);
            if (dNextDouble2 < dMax) {
                break;
            }
            arrayList.add(0, Double.valueOf(dNextDouble2));
        }
        int size = arrayList.size() - 1;
        while (arrayList.size() < iNextInt) {
            dMax2 *= 1.45d + (random.nextDouble() * 0.35d);
            if (dMax2 > 1150.0d) {
                break;
            } else {
                arrayList.add(Double.valueOf(dMax2));
            }
        }
        char c = 'b';
        int i2 = 0;
        while (i2 < arrayList.size()) {
            Planet planet = new Planet();
            planet.a = ((Double) arrayList.get(i2)).doubleValue();
            char c2 = (char) (c + 1);
            planet.name = starSys.name + " " + c;
            double dMax3 = planet.a / Math.max(1.0d, genHz(starSys));
            if (i2 == size && starSys.habitable) {
                iPick = 10;
            } else if (z) {
                iPick = form(by, random, false, 0, 0, 4, 5, 1);
            } else if (i2 == size) {
                iPick = form(by, random, true, 1, 6, 0, 2, 1);
            } else if (dMax3 < 0.55d) {
                iPick = form(by, random, false, 5, 5, 0, 1);
            } else if (dMax3 < 0.9d) {
                iPick = form(by, random, false, 0, 1, 6);
            } else if (dMax3 < 1.4d) {
                iPick = form(by, random, true, 1, 2, 0, 6);
            } else {
                iPick = dMax3 < 2.3d ? form(by, random, false, 0, 4, 1, 8) : form(by, random, false, 7, 7, 8, 8, 4);
            }
            if (iPick < 0) { // the recipe leaves out everything that could form here
                i2++;
                continue;
            }
            if (iPick == 7) {
                dMin = Math.min(120.0d, (0.003d + (random.nextDouble() * 0.003d)) * d5);
                if (dMin < 15.0d) {
                    if (by != null && !by.forms(8)) { // too light a star for a gas giant, and no ice giants here
                        i2++;
                        continue;
                    }
                    iPick = 8;
                }
            } else {
                dMin = 0.0d;
            }
            if (iPick == 8) {
                double u = random.nextDouble(); // one draw sets both: small stars still get ice giants of different sizes (4-9)
                dMin = Math.min(30.0d, Math.max(4.0d + (u * 5.0d), (8.0E-4d + (u * 8.0E-4d)) * d5));
            } else if (iPick != 7) {
                switch (iPick) {
                    case 1:
                        d = 0.5d;
                        d2 = 4.0d;
                        break;
                    case 2:
                    case 6:
                        d = 2.0d;
                        d2 = 8.0d;
                        break;
                    case 3:
                    case 7:
                    case 8:
                    case Body.P_COMET /* 9 */:
                    default:
                        d = 0.2d;
                        d2 = 2.5d;
                        break;
                    case Body.P_ICE /* 4 */:
                        d = 0.3d;
                        d2 = 3.0d;
                        break;
                    case 5:
                        d = 0.3d;
                        d2 = 4.0d;
                        break;
                    case Body.P_BIO /* 10 */:
                        d = 1.5d;
                        d2 = 6.0d;
                        break;
                }
                dMin = Math.min(((d2 - d) * random.nextDouble()) + d, 0.0015d * d5);
                // super-Earths: about one rocky or living world in six is two to four times heavier (up to 1.3 across)
                if ((iPick == 1 || iPick == 2 || iPick == 3 || iPick == 5 || iPick == 6 || iPick == 10) && random.nextInt(6) == 0) {
                    dMin = Math.max(dMin, Math.min(9.0d + (random.nextDouble() * 9.0d), 0.005d * d5));
                }
            }
            planet.type = iPick;
            planet.m = dMin;
            planet.color = Body.planetColor(iPick, random);
            boolean z2 = iPick == 7 || iPick == 8;
            planet.rings = z2 && random.nextInt(3) == 0;
            double dCbrt = Math.cbrt(dMin / (3.0d * d5)) * planet.a;
            // moons start a few planet radii out and stay well inside the Hill sphere (stable past ~0.5)
            double dCbrt2 = (Body.typeK(iPick, 0.5d) * Math.cbrt(dMin) * 3.0d) + 0.6d;
            double d6 = 0.4d * dCbrt;
            boolean fam = z2 && gen >= 16;
            int iNextInt3 = fam ? (iPick == 7 ? random.nextInt(5) + 2 : random.nextInt(4) + 1) : z2 ? random.nextInt(4) + 1 : (dMin < 1.0d || random.nextInt(3) != 0) ? 0 : 1;
            int i3 = 0;
            for (double dNextDouble3 = dCbrt2; i3 < iNextInt3 && (fam || dNextDouble3 <= d6); dNextDouble3 = (fam ? 1.25d + random.nextDouble() * 0.2d : 1.5d + (random.nextDouble() * 0.3d)) * dNextDouble3) {
                Moon moon = new Moon();
                moon.d = dNextDouble3;
                if (z2) {
                    d3 = 0.004d;
                    dNextDouble = random.nextDouble();
                    d4 = 0.012d;
                } else {
                    d3 = 0.01d;
                    dNextDouble = random.nextDouble();
                    d4 = 0.04d;
                }
                moon.m = Math.min(d3 + (dNextDouble * d4), 0.01d * dMin);
                moon.type = pick(random, 0, 0, 4, 4, 5, 6);
                moon.color = Body.planetColor(moon.type, random);
                moon.name = planet.name + " " + roman(i3 + 1);
                planet.moons.add(moon);
                i3++;
            }
            starSys.planets.add(planet);
            i2++;
            c = c2;
        }
        if (by != null) by.thinMoons(starSys);
        spaceGiants(starSys, d5);
        addBelt(starSys);
    }

    /** planets innermost first (no lambdas: the app's min SDK 24 can't run them through dx) */
    static final Comparator<Planet> BY_ORBIT = new Comparator<Planet>() {
        public int compare(Planet x, Planet y) {
            return Double.compare(x.a, y.a);
        }
    };

    /** room the homeworld needs from the next world out, in mutual Hill radii: its moons sit far out in its Hill sphere */
    static final double HOME_GAP_HILL = 8.0;

    /** pushes the world just outside {@code home} (and every world beyond it) out until there is room for home's moons */
    static void spaceFrom(StarSys st, Planet home, double M) {
        ArrayList<Planet> ps = new ArrayList<>();
        for (Planet p : st.planets) if (p.host < 0) ps.add(p);
        Collections.sort(ps, BY_ORBIT);
        int i = ps.indexOf(home);
        if (i < 0 || i + 1 >= ps.size()) return;
        Planet out = ps.get(i + 1);
        double k = Math.cbrt((home.m + out.m) / (3 * M));
        if (HOME_GAP_HILL * k >= 1.9) return;
        double need = home.a * (1 + HOME_GAP_HILL * k / 2) / (1 - HOME_GAP_HILL * k / 2);
        if (out.a >= need) return;
        double f = need / out.a;
        for (int j = i + 1; j < ps.size(); j++) ps.get(j).a *= f;
    }

    /** room between neighbours: a pair with a giant in it needs this many mutual Hill radii to stay put for a long game */
    static final double GIANT_GAP_HILL = 6.0;

    /**
     * Believable giants are heavy, and the fixed 1.45–1.8× orbit ratios left some sitting barely three Hill radii
     * from a neighbour: close enough to throw it out within a few years. Push the outer world of such a pair (and
     * every world beyond it) outward until there is room.
     */
    static void spaceGiants(StarSys st, double M) { space(st, M, false); }

    /** @param all between any two worlds, not only where one is a giant */
    static void space(StarSys st, double M, boolean all) {
        ArrayList<Planet> ps = new ArrayList<>();
        for (Planet p : st.planets) if (p.host < 0) ps.add(p);
        Collections.sort(ps, BY_ORBIT);
        for (int i = 1; i < ps.size(); i++) {
            Planet in = ps.get(i - 1), out = ps.get(i);
            boolean giant = in.type == 7 || in.type == 8 || out.type == 7 || out.type == 8;
            if (!giant && !all) continue;
            double k = Math.cbrt((in.m + out.m) / (3 * M)), want = out.a;
            // out - in >= G·k·(in + out)/2, solved for out
            double need = in.a * (1 + GIANT_GAP_HILL * k / 2) / (1 - GIANT_GAP_HILL * k / 2);
            if (GIANT_GAP_HILL * k >= 1.9 || want >= need) continue;
            double f = need / want;
            for (int j = i; j < ps.size(); j++) ps.get(j).a *= f;
        }
    }

    /**
     * Phase L3: many systems keep an asteroid belt in the wide gap between their rocky worlds and their first giant
     * (the giant stirred the rocks there too much to ever build a planet). A few have one past their last rocky world
     * instead. Drawn from its own random stream, so the planets themselves never change. Stored like a notable's belt
     * ("belt/inner/outer/rocks/richness"). A notable system rebuilds its worlds, then keeps one only if it has no belt of its own.
     */
    /** rocks keep at least this many Hill radii clear of a rocky world with moons: a rock flung in from the belt's edge would knock them off */
    static final double BELT_CLEAR = 6.0;

    /** the parts of the intervals in iv that lie outside [lo, hi] */
    static ArrayList<double[]> cut(ArrayList<double[]> iv, double lo, double hi) {
        ArrayList<double[]> out = new ArrayList<>();
        for (double[] z : iv) {
            if (hi <= z[0] || lo >= z[1]) { out.add(z); continue; }
            if (lo > z[0]) out.add(new double[]{z[0], lo});
            if (hi < z[1]) out.add(new double[]{hi, z[1]});
        }
        return out;
    }

    /**
     * Fit a system's belts around its worlds as they now are: after the homeworld and its sister are placed, a belt made
     * for the old layout can run right through them. Each belt keeps the widest stretch clear of every world's feeding zone
     * (3.5 Hill radii; BELT_CLEAR for the homeworld and rocky worlds with moons), or goes if that is too thin to be a belt.
     */
    static void refitBelts(StarSys st, double M) {
        if (st.extras == null || !st.extras.contains("belt/")) return;
        StringBuilder out = new StringBuilder();
        for (String e : st.extras.split(";")) {
            String[] a = e.split("/");
            String keep = e;
            if (a[0].equals("belt") && a.length >= 4) {
                try {
                    double a1 = Double.parseDouble(a[1]), a2 = Double.parseDouble(a[2]);
                    ArrayList<double[]> iv = new ArrayList<>();
                    iv.add(new double[]{a1, a2});
                    for (Planet p : st.planets) {
                        if (p.host >= 0 || p.m < 0.3) continue;
                        double h = p.a * Math.cbrt(p.m / (3 * M));
                        boolean strict = p.living() || (p.type != 7 && p.type != 8 && !p.moons.isEmpty());
                        double z = (strict ? BELT_CLEAR : 3.5) * h;
                        iv = cut(iv, p.a - z, p.a + z);
                    }
                    double[] best = null;
                    for (double[] z : iv) if (best == null || z[1] - z[0] > best[1] - best[0]) best = z;
                    if (best == null || best[1] - best[0] < 0.15 * best[0]) keep = null;
                    else if (best[0] != a1 || best[1] != a2) {
                        StringBuilder b = new StringBuilder("belt/").append(best[0]).append('/').append(best[1]);
                        for (int i = 3; i < a.length; i++) b.append('/').append(a[i]);
                        keep = b.toString();
                    }
                } catch (NumberFormatException ignored) {
                }
            }
            if (keep == null) continue;
            if (out.length() > 0) out.append(';');
            out.append(keep);
        }
        st.extras = out.length() > 0 ? out.toString() : null;
    }

    static void addBelt(StarSys st) {
        if (st.planets.isEmpty()) return;
        Random r = new Random(st.seed * 31 + 0xB317L);
        ArrayList<Planet> ps = new ArrayList<>();
        for (Planet p : st.planets) if (p.host < 0) ps.add(p);
        Collections.sort(ps, BY_ORBIT);
        double b1 = 0, b2 = 0;
        for (int i = 0; i + 1 < ps.size(); i++) {
            Planet in = ps.get(i), out = ps.get(i + 1);
            boolean rocky = in.type != 7 && in.type != 8, giant = out.type == 7 || out.type == 8;
            if (rocky && giant && out.a / in.a >= 1.7) {
                double M = st.totalMass();
                b1 = in.a * Math.max(1.3, 1 + (BELT_CLEAR + 1) * Math.cbrt(in.m / (3 * M))); // clear of a homeworld's moons
                b2 = out.a * 0.72;
                break;
            }
        }
        boolean gap = b1 > 0 && r.nextDouble() < 0.75;
        if (!gap) { // no belt in the gap: maybe one past the last rocky world
            Planet last = ps.get(ps.size() - 1);
            if (b1 > 0 || last.type == 7 || last.type == 8 || r.nextDouble() >= 0.35) return;
            b1 = last.a * Math.max(1.45, 1 + (BELT_CLEAR + 1) * Math.cbrt(last.m / (3 * st.totalMass())));
            b2 = last.a * 2.1;
        }
        if (b2 < b1 * 1.15) return;
        int n = 30 + r.nextInt(31);
        double rich = 0.6 + r.nextDouble() * 0.8;
        String belt = "belt/" + b1 + "/" + b2 + "/" + n + "/" + Math.round(rich * 100) / 100.0;
        st.extras = st.extras == null ? belt : st.extras + ";" + belt;
    }

    /** how rich a system's asteroid belts are for miners (0: no belt); a notable's belt counts by its size */
    static double beltRich(StarSys st) {
        if (st == null || st.extras == null || !st.extras.contains("belt/")) return 0;
        double t = 0;
        for (String e : st.extras.split(";")) {
            String[] a = e.split("/");
            if (!a[0].equals("belt") || a.length < 4) continue;
            try {
                t += a.length > 4 ? Double.parseDouble(a[4]) : Math.min(1.5, Integer.parseInt(a[3]) / 60.0);
            } catch (NumberFormatException ignored) {
            }
        }
        return Math.min(2.0, t);
    }

    /**
     * Leaves out the moons a world has no room for (SimView.moonDists: clear of its surface and Roche limit, spaced by their
     * masses, inside 0.4 Hill radii), so the data and the scene agree. Special moons always stay. Run again after worlds move.
     */
    static void fitMoons(StarSys st) {
        double M = st.totalMass();
        for (Planet p : st.planets) {
            if (p.moons.isEmpty() || p.host >= 0 || p.a <= 0) continue;
            double[] ds = SimView.moonDists(SimView.sizeOf(p), p.moons, p.a * Math.cbrt(p.m / (3 * M)));
            boolean dropped = false;
            for (int i = ds.length - 1; i >= 0; i--) if (Double.isNaN(ds[i])) { p.moons.remove(i); dropped = true; }
            if (!dropped) continue;
            int k = 0; // ordinary moons are numbered in order again: b I, b II, ...
            for (Moon mo : p.moons) {
                k++;
                String pre = p.name + " ";
                if (mo.tag == 0 && mo.name.startsWith(pre) && mo.name.substring(pre.length()).matches("[IVX]+")) mo.name = pre + roman(k);
            }
        }
    }

    static String roman(int i) {
        if (i == 1) {
            return "I";
        }
        if (i == 2) {
            return "II";
        }
        if (i == 3) {
            return "III";
        }
        if (i == 4) return "IV"; if (i == 5) return "V"; if (i == 6) return "VI"; return i == 7 ? "VII" : "VIII";
    }

    private static int pick(Random random, int... iArr) {
        return iArr[random.nextInt(iArr.length)];
    }

    static String randomName(Random random) {
        StringBuilder sb = new StringBuilder();
        int iNextInt = random.nextInt(2) + 2;
        for (int i = 0; i < iNextInt; i++) {
            sb.append(SYL[random.nextInt(SYL.length)]);
        }
        sb.setCharAt(0, Character.toUpperCase(sb.charAt(0)));
        String str = NAME_END[random.nextInt(NAME_END.length)];
        return random.nextInt(3) == 0 ? "The " + ((Object) sb) + " " + str : ((Object) sb) + " " + str;
    }

    /**
     * Only used for founding a NEW civilization. Hazard stars, magnetars,
     * black holes and special systems still exist with their original worlds;
     * this never deletes a planet, edits a save, or relocates existing homes.
     */
    static boolean safeCivilizationSpawn(StarSys system) {
        return system != null && !system.merged && !system.remnant
                && !system.newborn && system.hz < 0 && system.mag < 0
                && system.special < 0 && (system.kind <= K_SUN || system.kind == K_BINARY);
    }

    /** Natural bioworld suitable for founding, without altering the solar system. */
    static Planet naturalSpawnHome(StarSys st) {
        if (!safeCivilizationSpawn(st)) return null;
        for (Planet p : st.planets)
            if (p.host < 0 && p.type == 10 && p.m > 0 && p.a > 0 && Double.isFinite(p.a)) return p;
        return null;
    }

    /** Bounded planetary seed search; changes a pristine star only after a valid preview exists. */
    static boolean seedHomeInPristineSystem(StarSys st, long key, int tries) {
        if (!safeCivilizationSpawn(st) || st.visited || st.saved != null ||
                !st.arrivals.isEmpty() || st.seedOverride || st.kind > K_BINARY) return false;
        long state = st.seed ^ key ^ 0x9E3779B97F4A7C15L;
        for (int attempt = 0; attempt < Math.min(128, tries); attempt++) {
            state += 0x9E3779B97F4A7C15L;
            long seed = state ^ (state >>> 30);
            if (applyHomeSeed(st, seed)) return true;
        }
        return false;
    }

    /** Rebuild a single system from its local seed (also used by client save loading). */
    static boolean applyHomeSeed(StarSys st, long seed) {
        if (!safeCivilizationSpawn(st) || st.kind > K_BINARY) return false;
        // Repeated state packets must not regenerate or erase an active home system.
        if (st.seedOverride) return st.seed == seed;
        StarSys preview = new StarSys();
        preview.name = st.name;
        preview.seed = seed;
        preview.kind = st.kind;
        preview.m1 = st.m1;
        preview.m2 = st.m2;
        preview.sep = st.sep;
        preview.habitable = true;
        preview.owner = st.owner; // its recipe
        buildPlanets(preview, st.owner != null ? st.owner.gen : GEN); // the rules its own galaxy was made with: older saves stay as they were
        fitMoons(preview);
        if (naturalSpawnHome(preview) == null) return false;
        st.seed = seed;
        st.seedOverride = true;
        st.habitable = true;
        st.planets.clear();
        st.planets.addAll(preview.planets);
        return true;
    }
    StarSys randomHabitable(Random random, StarSys starSys) {
        ArrayList arrayList = new ArrayList();
        for (StarSys starSys2 : this.systems) {
            if (starSys2.habitable && starSys2 != starSys && naturalSpawnHome(starSys2) != null) {
                arrayList.add(starSys2);
            }
        }
        if (arrayList.isEmpty()) {
            return null;
        }
        return (StarSys) arrayList.get(random.nextInt(arrayList.size()));
    }

    // ================= unique systems =================
    static final int S_WALTZ = 0, S_NURSERY = 1, S_DIAMOND = 2, S_EDEN = 3, S_RUINS = 4, S_PULSAR = 5, S_SWARM = 6, S_TWIN = 7, S_RELIC = 8,
            S_GLASS = 9, S_SOL = 10, NSPECIAL_RANDOM = 10,
            // more living worlds around black holes: all rare, at most 1-2 per galaxy (S_WALTZ included)
            S_HALO = 11, S_DUET = 12, S_LANTERN = 13, S_GARDEN = 14, S_SHROUD = 15;
    static final int[] BH_LIVING = {S_WALTZ, S_HALO, S_DUET, S_LANTERN, S_GARDEN, S_SHROUD};
    static final int[] NON_BH = {S_NURSERY, S_DIAMOND, S_EDEN, S_RUINS, S_PULSAR, S_SWARM, S_TWIN, S_RELIC, S_GLASS};

    static boolean bhLiving(int sp) {
        return sp == S_WALTZ || (sp >= S_HALO && sp <= S_SHROUD);
    }
    private static final String[] SPECIAL_NAMES0 = {"Black Hole Waltz", "Stellar Nursery", "Carbon Star", "Eden Pair", "Precursor Ruins", "Pulsar Forge",
            "Moon Swarm", "Twin Worlds", "Dyson Relic", "Glass Giant", "Sol",
            "Red Halo", "Twin-Sun Waltz", "Blue Lantern", "Horizon Garden", "Shrouded Sun"};
    private static final String[] SPECIAL_DESC0 = {
            "A sun-like star orbits a black hole. Time runs strangely on its living world: each settlement there speeds up all research by 30%",
            "A newborn star in a disk of planetesimals. The crust is fresh and rich: mines in this system produce twice as much",
            "A carbon-rich star with a diamond world. Mines there sell gems for credits, but nobody can live on it",
            "Two living worlds share one star. Both are lush: +50% population cap and extra fertility",
            "A world covered in the ruins of a vanished species. The first colony or mine there uncovers a hoard of science and exotics, then keeps yielding science",
            "A spinning pulsar has forged a world of strange matter. Its mines yield exotics even without the tech, but its radiation forbids settlement",
            "A giant with a swarm of moons. Mining its moons yields 50% more structurals and double volatiles",
            "A double planet: two worlds orbit each other. Settled twins earn 30% more credits and the smaller one has a full population cap",
            "An ancient Dyson swarm still circles this star. Dyson collectors built here produce double",
            "A gas giant of silicate glass clouds. Gas harvesters around it collect exotics three times as fast",
            "The cradle of humanity. Earth gives +50% population cap and +25% research speed when settled",
            "A red dwarf circles a small black hole, its living world huddled close to the dim star. Time runs strangely there: each settlement speeds up all research by 30%",
            "Two stars waltz around one black hole. The orange one warms a living world where time runs strangely: each settlement speeds up all research by 30%",
            "A blue star blazes beside a heavy black hole. Its living world bathes in hard light and bent time: each settlement speeds up all research by 30%",
            "Two sun-like stars circle a black hole, each with a living world. One bends time (+30% research per settlement), the other is lush (+50% population cap)",
            "An orange star skirts a black hole wrapped in a glowing accretion disk. Its living world feels time run slow: each settlement speeds up all research by 30%"
    };
    static final int TG_SAGE = 1, TG_NURSERY = 2, TG_DIAMOND = 3, TG_EDEN = 4, TG_RUINS = 5, TG_STRANGE = 6, TG_SWARM = 7, TG_TWIN = 8,
            TG_RELIC = 9, TG_GLASS = 10, TG_EARTH = 11,
            // sister worlds: the easy second planet every home system gets
            TG_TIDAL = 12, TG_MEADOW = 13, TG_OREVEIN = 14, TG_HARBOUR = 15, TG_GLACIER = 16, TG_GROVE = 17, TG_STARGAZE = 18;
    static final int[] SISTER_TAGS = {TG_TIDAL, TG_MEADOW, TG_OREVEIN, TG_HARBOUR, TG_GLACIER, TG_GROVE, TG_STARGAZE};

    static boolean isSister(int tag) {
        return tag >= TG_TIDAL && tag <= TG_STARGAZE;
    }

    /** ocean (2) or terran (3): settleable from day one */
    static int sisterType(int tag) {
        return tag == TG_TIDAL || tag == TG_HARBOUR ? 2 : 3;
    }
    private static final String[] TAG_NAMES0 = {"", "Time-bent world", "Nursery crust", "Diamond world", "Eden world", "Precursor ruins", "Strange-matter world",
            "Swarm moon", "Twin world", "Dyson relic", "Glass giant", "Earth",
            "Tidal sea world", "Meadow world", "Ore-veined world", "Harbour world", "Glacier world", "Garden world", "Stargazer world"};
    private static final String[] TAG_DESC0 = {"",
            "Each settlement here: +30% research speed",
            "Mines here produce double",
            "Mines produce credits · can't be settled",
            "+50% population cap, extra fertility",
            "First colony or mine: +500 science, +50 exotics, then +4 science/day",
            "Mines yield exotics without the tech · can't be settled",
            "Mines: +50% structurals, double volatiles",
            "Settled: +30% credits, full population cap",
            "Dyson collectors in this system produce double",
            "Gas harvesters here collect triple exotics",
            "+50% population cap, +25% research speed",
            "Sister world · farms grow 40% more food · no upkeep",
            "Sister world · +40% population cap · no upkeep",
            "Sister world · mines and settlers dig 60% more structurals · no upkeep",
            "Sister world · +40% credits · no upkeep",
            "Sister world · double volatiles from mines and settlers · no upkeep",
            "Sister world · rich soil, settlers feed themselves · no upkeep",
            "Sister world · +3 science/day once settled · no upkeep"};

    /** first notable system id (100 hand-designed systems, generation 4+) and first unique-world tag */
    static final int S_NOTABLE0 = 16, TG_UNIQUE0 = 19;
    static final String[] SPECIAL_NAMES = cat(SPECIAL_NAMES0, Notables.NAMES);
    static final String[] SPECIAL_DESC = cat(SPECIAL_DESC0, Notables.DESCS);
    static final String[] TAG_NAMES, TAG_DESC;
    /** the effect a tag uses (unique worlds borrow an existing effect) */
    private static final int[] TAG_EFFECT;

    static {
        int n0 = TAG_NAMES0.length, nu = Notables.UNIQUE.length;
        TAG_NAMES = java.util.Arrays.copyOf(TAG_NAMES0, n0 + nu);
        TAG_DESC = java.util.Arrays.copyOf(TAG_DESC0, n0 + nu);
        TAG_EFFECT = new int[n0 + nu];
        for (int i = 0; i < n0; i++) TAG_EFFECT[i] = i;
        String[] effNames = {"SAGE", "NURSERY", "DIAMOND", "EDEN", "RUINS", "STRANGE", "SWARM", "TWIN", "RELIC", "GLASS", "EARTH",
                "TIDAL", "MEADOW", "OREVEIN", "HARBOUR", "GLACIER", "GROVE", "STARGAZE"};
        for (int u = 0; u < nu; u++) {
            String[] e = Notables.UNIQUE[u];
            TAG_NAMES[n0 + u] = e[1];
            TAG_DESC[n0 + u] = e[2];
            int eff = 0;
            for (int k = 0; k < effNames.length; k++) if (effNames[k].equals(e[3])) eff = k + 1;
            if (eff == 0) throw new IllegalStateException("bad effect " + e[3]);
            TAG_EFFECT[n0 + u] = eff;
        }
    }

    static int effTag(int tag) {
        return tag > 0 && tag < TAG_EFFECT.length ? TAG_EFFECT[tag] : tag;
    }

    private static String[] cat(String[] a, String[] b) {
        String[] r = java.util.Arrays.copyOf(a, a.length + b.length);
        System.arraycopy(b, 0, r, a.length, b.length);
        return r;
    }

    static boolean isNotable(int sp) {
        return sp >= S_NOTABLE0;
    }

    /** a deep-space site between the arms (not a real notable: off the lane web but for one spur) */
    static boolean isHaz(StarSys s) {
        return s != null && s.hz >= 0;
    }

    /**
     * gen 8: hazard stars fill out the galaxy, in the arms and between them. Magnetars sit well clear of every ordinary
     * star, so the dead zone around one only ever covers hazard space. Unscaled coordinates.
     */
    /**
     * gen 9: how far a star sits out of its band, in arm widths (spiral and barred arms, a ring galaxy's ring); 0 for
     * shapes without bands and for the core and the bar. Unscaled coordinates.
     */
    double offBand(double x, double y) {
        double r = Math.hypot(x, y);
        switch (this.type) {
            case 0: {
                if (r < 260) return 0;
                double a = Math.atan2(y, x) - this.twist * r, step = Math.PI * 2 / this.arms;
                double d = Math.abs(Math.IEEEremainder(a, step));
                return d / 0.145d;
            }
            case 1: {
                if (r < this.barLen * 1.05) return 0;
                double a = Math.atan2(y, x) - this.barAngle - (r - this.barLen * 0.9d) * this.twist * 1.1d;
                double d = Math.abs(Math.IEEEremainder(a, Math.PI));
                return d / 0.125d;
            }
            case 3: {
                double R = Math.hypot(x, y / 0.92d);
                if (R < 300) return 0;
                return Math.abs(R - 680) / 95.0d;
            }
            default:
                return 0;
        }
    }

    /** gen 9: ordinary stars poking out between the bands: 80% of them are hazard stars instead (never a dead zone) */
    private int convertStrays(long j) {
        Random r = new Random(j * 7919 + 5);
        double tw = 0;
        for (int q = 0; q < Hazard.WEIGHT.length; q++) if (!Hazard.NOTECH[q]) tw += Hazard.WEIGHT[q];
        int n = 0;
        for (StarSys st : this.systems) {
            if (st.special >= 0 || st.kind == 8 || st.kind == 7 || st.hz >= 0 || st.index == 0) continue;
            if (offBand(st.x, st.y) < 1.6d) continue;
            if (r.nextInt(10) >= 8) continue;
            double u = r.nextDouble() * tw;
            int type = Hazard.FLARE;
            for (int q = 0; q < Hazard.WEIGHT.length; q++) {
                if (Hazard.NOTECH[q]) continue;
                u -= Hazard.WEIGHT[q];
                if (u < 0) { type = q; break; }
            }
            st.hz = type;
            if (st.habitable) this.habitableCount--;
            Hazard.make(st, new Random(st.seed ^ 0x4A2A3DL));
            n++;
        }
        return n;
    }

    private void addHazards(long j, int want, double gapNorm) {
        Random r = new Random(j * 9973 + 29);
        double gap = Math.max(9.0d, gapNorm * 0.55d);
        double maxR = 0;
        for (StarSys q : this.systems) maxR = Math.max(maxR, Math.hypot(q.x, q.y));
        double cell = Math.max(gap, Hazard.FIELD + 12);
        HashMap<Long, ArrayList<StarSys>> grid = new HashMap<>();
        for (StarSys q : this.systems) gridAdd(grid, cell, q);
        HashSet<String> names = new HashSet<>();
        for (StarSys q : this.systems) names.add(q.name);
        double[] pos = new double[3];
        double tw = 0;
        for (double w : Hazard.WEIGHT) tw += w;
        int made = 0;
        for (int k = 0; k < want; k++) {
            double u = r.nextDouble() * tw;
            int type = 0;
            for (int q = 0; q < Hazard.WEIGHT.length; q++) {
                u -= Hazard.WEIGHT[q];
                if (u < 0) { type = q; break; }
            }
            for (int t = 0; t < 120; t++) {
                double x, y;
                if (this.gen >= 9 ? r.nextInt(10) < 7 : r.nextInt(5) < 2) { // gen 9: most in the arms, a few in the gaps
                    position(r, pos, false);
                    x = pos[0];
                    y = pos[1];
                } else { // between the arms: anywhere in the disc
                    double rad = Math.sqrt(0.02 + 0.98 * r.nextDouble()) * maxR * 1.02, a = r.nextDouble() * Math.PI * 2;
                    x = Math.cos(a) * rad;
                    y = Math.sin(a) * rad;
                }
                if (Math.hypot(x, y) < 125) continue; // clear of the core
                double nOrd = nearest(grid, cell, x, y, false), nAny = nearest(grid, cell, x, y, true);
                if (nAny < gap) continue;
                if (Hazard.NOTECH[type] && nOrd < Hazard.FIELD + 10) { // a dead zone must keep clear of the lane stars
                    if (t < 100) continue;
                    type = Hazard.FLARE + r.nextInt(3);
                }
                StarSys st = new StarSys();
                st.seed = r.nextLong();
                st.index = this.systems.size();
                st.owner = this;
                st.x = st.hx = (float) x;
                st.y = st.hy = (float) y;
                String nm;
                do {
                    StringBuilder sb = new StringBuilder();
                    int sy = r.nextInt(2) + 2;
                    for (int q = 0; q < sy; q++) sb.append(SYL[r.nextInt(SYL.length)]);
                    sb.setCharAt(0, Character.toUpperCase(sb.charAt(0)));
                    if (r.nextInt(3) == 0) sb.append(' ').append(Hazard.SUFFIX[r.nextInt(Hazard.SUFFIX.length)]);
                    nm = sb.toString();
                } while (!names.add(nm));
                st.name = nm;
                st.hz = type;
                Hazard.make(st, new Random(st.seed ^ 0x4A2A3DL));
                this.systems.add(st);
                gridAdd(grid, cell, st);
                made++;
                break;
            }
        }
        this.hazCount = made;
        Magnetars.assign(this, j);
    }

    private static long cellKey(int cx, int cy) {
        return ((long) cx << 32) ^ (cy & 0xFFFFFFFFL);
    }

    private static void gridAdd(HashMap<Long, ArrayList<StarSys>> grid, double cell, StarSys q) {
        long k = cellKey((int) Math.floor(q.x / cell), (int) Math.floor(q.y / cell));
        ArrayList<StarSys> l = grid.get(k);
        if (l == null) grid.put(k, l = new ArrayList<>());
        l.add(q);
    }

    /** distance to the nearest star within two cells (or a large number): any star, or ordinary ones only */
    private static double nearest(HashMap<Long, ArrayList<StarSys>> grid, double cell, double x, double y, boolean any) {
        int cx = (int) Math.floor(x / cell), cy = (int) Math.floor(y / cell);
        double best = 1e9;
        for (int dx = -1; dx <= 1; dx++) {
            for (int dy = -1; dy <= 1; dy++) {
                ArrayList<StarSys> l = grid.get(cellKey(cx + dx, cy + dy));
                if (l == null) continue;
                for (StarSys q : l) {
                    if (!any && q.hz >= 0) continue;
                    best = Math.min(best, Math.hypot(q.x - x, q.y - y));
                }
            }
        }
        return best;
    }

    static boolean isSite(StarSys s) {
        return s != null && s.special >= S_NOTABLE0 + Notables.count();
    }

    /** the stars the lane web is built from */
    private boolean off(int i) {
        StarSys s = this.systems.get(i);
        return s.merged || isSite(s) || s.hz >= 0;
    }

    /**
     * gen 7: deep-space sites in the gaps between the arms (brown dwarfs, lone black holes, dark clouds, derelicts).
     * Unscaled coordinates; about one per 35 stars.
     */
    private void addSites(long j) {
        Random r = new Random(j * 6151 + 11);
        int base = this.systems.size();
        boolean g8 = this.gen >= 8;
        int want = g8 ? Math.max(4, Math.min(100, Math.round(base / 22.0f))) : Math.max(3, Math.min(60, Math.round(base / 35.0f)));
        ArrayList<Integer> kinds = new ArrayList<>(); // gen 8: no kind twice
        if (g8) {
            for (int q = 0; q < Notables.SITES.length; q++) kinds.add(q);
            Collections.shuffle(kinds, new Random(j * 7 + 5));
        }
        double maxR = 0;
        for (StarSys q : this.systems) maxR = Math.max(maxR, Math.hypot(q.x, q.y));
        HashSet<String> names = new HashSet<>();
        for (StarSys q : this.systems) names.add(q.name);
        ArrayList<StarSys> made = new ArrayList<>();
        for (int k = 0; k < want; k++) {
            for (int t = 0; t < 300; t++) {
                double rad = Math.sqrt(0.05 + 0.95 * r.nextDouble()) * maxR * 0.95, a = r.nextDouble() * Math.PI * 2;
                float x = (float) (Math.cos(a) * rad), y = (float) (Math.sin(a) * rad);
                double nd = 1e18;
                for (int i = 0; i < base; i++) nd = Math.min(nd, Math.hypot(this.systems.get(i).x - x, this.systems.get(i).y - y));
                if (nd < 55 || nd > 170) continue; // out in a gap, but not lost in the void
                boolean ok = true;
                for (StarSys q : made) if (Math.hypot(q.x - x, q.y - y) < 150) ok = false;
                if (!ok) continue;
                StarSys st = new StarSys();
                st.seed = r.nextLong();
                st.index = this.systems.size();
                st.owner = this;
                st.x = st.hx = x;
                st.y = st.hy = y;
                String nm;
                do {
                    StringBuilder sb = new StringBuilder();
                    int sy = r.nextInt(2) + 2;
                    for (int q = 0; q < sy; q++) sb.append(SYL[r.nextInt(SYL.length)]);
                    sb.setCharAt(0, Character.toUpperCase(sb.charAt(0)));
                    nm = sb.toString();
                } while (!names.add(nm));
                st.name = nm;
                int v = g8 ? kinds.get(made.size() % kinds.size()) : r.nextInt(Notables.FIRST_SITES);
                st.special = S_NOTABLE0 + Notables.count() + v;
                Notables.build(st, Notables.count() + v, new Random(st.seed ^ 0x51735L));
                if (Notables.brownSite(v)) st.color = 0xFFB4583A;
                st.habitable = false;
                this.systems.add(st);
                made.add(st);
                break;
            }
        }
        this.siteCount = made.size();
    }

    int siteCount;

    /** about 6% (gen 4), 8% (gen 5-6) or 10% (gen 7+) of the ordinary, uninhabited systems become notable ones (no repeats in a galaxy) */
    private void assignNotables(long j, int gen) {
        Random r = new Random(j * 7919 + 3);
        ArrayList<StarSys> cand = new ArrayList<>();
        for (StarSys st : this.systems) if (st.special < 0 && !st.habitable && st.kind != K_SMBH && st.index != 0) cand.add(st);
        Collections.shuffle(cand, r);
        ArrayList<Integer> ids = new ArrayList<>();
        for (int k = 0; k < (gen >= 7 ? Notables.count() : gen >= 5 ? Notables.FIRST_TWO_HUNDRED : Notables.FIRST_HUNDRED); k++) ids.add(k);
        Collections.shuffle(ids, r);
        int n = Math.min(Math.min(cand.size(), ids.size()), Math.max(2, Math.round(this.systems.size() * (gen >= 7 ? 0.10f : gen >= 5 ? 0.08f : 0.06f))));
        for (int i = 0; i < n; i++) {
            StarSys st = cand.get(i);
            st.special = S_NOTABLE0 + ids.get(i);
            Notables.build(st, ids.get(i), new Random(st.seed ^ 0x40AB1EL));
        }
        this.specialCount += n;
        int hab = 0;
        for (StarSys st : this.systems) if (st.habitable) hab++;
        this.habitableCount = hab;
    }

    /** for tests: put Sol into every new galaxy */
    static boolean FORCE_SOL = false;
    /** for tests: generate galaxies without unique systems */
    static boolean SPECIALS = true;
    int specialCount;

    /** turns 5-10% of the systems into unique ones; Sol has a 1 in 1000 chance per system, at most once */
    private void assignSpecials(long j) {
        Random r = new Random(j * 131 + 17);
        ArrayList<StarSys> cand = new ArrayList<>();
        for (StarSys st : this.systems) if (st.kind != K_SMBH && st.index != 0) cand.add(st);
        if (cand.isEmpty()) return;
        Collections.shuffle(cand, r);
        // the home system is picked among habitable systems: keep at least one ordinary habitable system
        StarSys keep = null;
        for (StarSys st : cand) if (st.habitable) { keep = st; break; }
        if (keep != null) cand.remove(keep);
        int n = Math.max(1, (int) Math.round(this.systems.size() * (0.05 + r.nextDouble() * 0.05)));
        n = Math.min(n, cand.size());
        int sol = -1;
        for (int i = 0; i < cand.size(); i++) {
            if (r.nextInt(1000) == 0 || (FORCE_SOL && i == 0)) { sol = i; break; }
        }
        ArrayList<Integer> bag = new ArrayList<>();
        for (int i = 0; i < n; i++) {
            if (i % NSPECIAL_RANDOM == 0) {
                ArrayList<Integer> b = new ArrayList<>();
                for (int k = 0; k < NSPECIAL_RANDOM; k++) b.add(k);
                Collections.shuffle(b, r);
                bag.addAll(b);
            }
        }
        int made = 0;
        Random rb = new Random(j * 977 + 5);
        int bhMax = this.systems.size() < 120 ? 1 : 1 + rb.nextInt(2), bhMade = 0;
        for (int i = 0; i < cand.size() && made < n; i++) {
            if (i == sol) continue;
            int sp = bag.get(made);
            StarSys st = cand.get(i);
            if (sp == S_WALTZ) {
                Random rv = new Random(st.seed ^ 0xB1ACL);
                if (bhMade >= bhMax) sp = NON_BH[rv.nextInt(NON_BH.length)]; // black-hole worlds stay rare
                else {
                    sp = BH_LIVING[rv.nextInt(BH_LIVING.length)];
                    bhMade++;
                }
            }
            buildSpecial(st, sp);
            made++;
        }
        if (sol >= 0) buildSpecial(cand.get(sol), S_SOL);
        this.specialCount = made + (sol >= 0 ? 1 : 0);
        int hab = 0;
        for (StarSys st : this.systems) if (st.habitable) hab++;
        this.habitableCount = hab;
    }

    private static Planet planet(StarSys st, String suffix, double a, double m, int type, Random r) {
        Planet p = new Planet();
        p.name = st.name + " " + suffix;
        p.a = a;
        p.m = m;
        p.type = type;
        p.color = Body.planetColor(type, r);
        st.planets.add(p);
        return p;
    }

    /** a star circling the system's black hole (planets with host = its index orbit it) */
    private static Planet companion(StarSys st, String what, double a, double m) {
        Planet comp = new Planet();
        comp.name = st.name + " " + what;
        comp.a = a;
        comp.m = m;
        comp.color = Body.starColor(m);
        st.sStars.add(comp);
        return comp;
    }

    /**
     * Habitable zone around one of the system's stars: host -1 is the centre, otherwise a companion star.
     * Around a companion the zone follows its living world (they were placed to be warm).
     */
    static double habitableZone(StarSys st, int host) {
        if (host < 0 || host >= st.sStars.size()) return habitableZone(st);
        double hz = genHzMass(st.sStars.get(host).m);
        double lo = 0, hi = 0;
        for (Planet p : st.planets) if (p.living() && p.host == host) { if (lo == 0 || p.a < lo) lo = p.a; hi = Math.max(hi, p.a); }
        if (lo > 0 && (hi > hz * 1.25d || lo < hz * 0.85d)) hz = Math.sqrt(lo * hi); // centred on its living world(s)
        return hz;
    }

    static double genHzMass(double m) {
        return 150.0d * Math.pow(m / 20000.0d, 0.9d);
    }

    private static Moon moon(Planet p, String suffix, double d, double m, int type, Random r) {
        Moon mo = new Moon();
        mo.name = p.name + " " + suffix;
        mo.d = d;
        mo.m = m;
        mo.type = type;
        mo.color = Body.planetColor(type, r);
        p.moons.add(mo);
        return mo;
    }

    static void buildSpecial(StarSys st, int sp) {
        Random r = new Random(st.seed ^ 0x51ECA1L);
        st.special = sp;
        st.planets.clear();
        st.sStars.clear();
        st.m2 = 0;
        st.sep = 0;
        st.habitable = false;
        switch (sp) {
            case S_WALTZ: {
                st.kind = K_BH;
                st.m1 = 90000 + r.nextDouble() * 30000;
                Planet comp = new Planet();
                comp.name = st.name + " Companion";
                comp.a = 380;
                comp.m = 14000;
                comp.color = Body.starColor(comp.m);
                st.sStars.add(comp);
                Planet b = planet(st, "b", 46, 4.5, 10, r);
                b.host = 0;
                b.tag = TG_SAGE;
                st.habitable = true;
                Planet d = planet(st, "c", 1450, 40, 7, r);
                moon(d, "I", 6, 0.02, 4, r);
                break;
            }
            case S_HALO: {
                st.kind = K_BH;
                st.m1 = 40000 + r.nextDouble() * 15000;
                companion(st, "Halo", 300, 4000);
                Planet b = planet(st, "b", 22, 4, 10, r);
                b.host = 0;
                b.tag = TG_SAGE;
                planet(st, "c", 700, 1.2, 4, r);
                Planet d = planet(st, "d", 1100, 30, 8, r);
                moon(d, "I", 5, 0.02, 4, r);
                st.habitable = true;
                break;
            }
            case S_DUET: {
                st.kind = K_BH;
                st.m1 = 95000 + r.nextDouble() * 20000;
                companion(st, "Ember", 600, 9000); // far enough from the hole that each sun can hold a world well clear of its surface
                companion(st, "Cinder", 1500, 4000);
                Planet b = planet(st, "b", 55, 4.5, 10, r);
                b.host = 0;
                b.tag = TG_SAGE;
                Planet c = planet(st, "c", 45, 3, 2, r);
                c.host = 1;
                st.habitable = true;
                break;
            }
            case S_LANTERN: {
                st.kind = K_BH;
                st.m1 = 120000 + r.nextDouble() * 25000;
                companion(st, "Lantern", 600, 30000);
                Planet b = planet(st, "b", 72, 5, 10, r);
                b.host = 0;
                b.tag = TG_SAGE;
                Planet c = planet(st, "c", 45, 1.5, 6, r);
                c.host = 0;
                Planet d = planet(st, "d", 1600, 50, 7, r);
                d.rings = true;
                moon(d, "I", 6, 0.03, 4, r);
                moon(d, "II", 9, 0.02, 0, r);
                st.habitable = true;
                break;
            }
            case S_GARDEN: {
                st.kind = K_BH;
                st.m1 = 75000 + r.nextDouble() * 20000;
                companion(st, "Garden", 420, 16000);
                companion(st, "Orchard", 1100, 12000);
                Planet b = planet(st, "b", 46, 4.5, 10, r);
                b.host = 0;
                b.tag = TG_SAGE;
                Planet c = planet(st, "c", 40, 4, 10, r);
                c.host = 1;
                c.tag = TG_EDEN;
                Planet d = planet(st, "d", 1900, 35, 8, r);
                moon(d, "I", 5, 0.02, 4, r);
                st.habitable = true;
                break;
            }
            case S_SHROUD: {
                st.kind = K_BH;
                st.m1 = 55000 + r.nextDouble() * 15000;
                companion(st, "Shroud", 300, 10000);
                Planet b = planet(st, "b", 30, 4.5, 10, r);
                b.host = 0;
                b.tag = TG_SAGE;
                Planet d = planet(st, "c", 1200, 40, 7, r);
                moon(d, "I", 6, 0.02, 4, r);
                st.habitable = true;
                break;
            }
            case S_NURSERY: {
                st.kind = K_SUN;
                st.m1 = 15000;
                Planet b = planet(st, "b", 150, 2.5, 5, r);
                b.tag = TG_NURSERY;
                Planet c = planet(st, "c", 250, 3.5, 0, r);
                c.tag = TG_NURSERY;
                moon(c, "I", 2.4, 0.03, 0, r).tag = TG_NURSERY;
                Planet d = planet(st, "d", 1000, 30, 7, r);
                d.tag = TG_NURSERY;
                moon(d, "I", 5, 0.02, 4, r).tag = TG_NURSERY;
                break;
            }
            case S_DIAMOND: {
                st.kind = K_ORANGE;
                st.m1 = 7000 + r.nextDouble() * 1500;
                double hz = genHz(st);
                planet(st, "b", hz * 0.5, 1.5, 5, r);
                Planet dmd = planet(st, "b2", hz * 1.0, 3.5, 0, r);
                dmd.name = st.name + " Diamond";
                dmd.color = 0xFFD6F2FF;
                dmd.tag = TG_DIAMOND;
                Planet g = planet(st, "c", hz * 2.6, 25, 7, r);
                moon(g, "I", 4.5, 0.02, 4, r);
                break;
            }
            case S_EDEN: {
                st.kind = K_SUN;
                st.m1 = 18000 + r.nextDouble() * 6000;
                double hz = genHz(st);
                planet(st, "b", hz * 0.55, 1.2, 1, r);
                Planet c = planet(st, "c", hz * 0.95, 5, 10, r);
                c.tag = TG_EDEN;
                moon(c, "I", 1.9, 0.03, 0, r);
                Planet d = planet(st, "d", hz * 1.45, 4.5, 10, r);
                d.tag = TG_EDEN;
                planet(st, "e", hz * 3.2, 35, 7, r).rings = true;
                st.habitable = true;
                break;
            }
            case S_RUINS: {
                st.kind = K_RED;
                st.m1 = 3000;
                double hz = genHz(st);
                Planet b = planet(st, "b", Math.max(55, hz * 1.6), 3, 1, r);
                b.name = st.name + " Ruins";
                b.color = 0xFFB89A6A;
                b.tag = TG_RUINS;
                moon(b, "I", 1.5, 0.02, 0, r);
                planet(st, "c", Math.max(110, hz * 3.2), 2, 4, r);
                break;
            }
            case S_PULSAR: {
                st.kind = K_NS;
                st.m1 = 9000;
                Planet b = planet(st, "b", 80, 3, 5, r);
                b.name = st.name + " Forge";
                b.color = 0xFFB070FF;
                b.tag = TG_STRANGE;
                moon(b, "I", 1.6, 0.02, 0, r);
                planet(st, "c", 170, 2, 0, r);
                break;
            }
            case S_SWARM: {
                st.kind = K_SUN;
                st.m1 = 16000;
                double hz = genHz(st);
                planet(st, "b", hz * 0.6, 1.5, 0, r);
                Planet g = planet(st, "c", hz * 6, 80, 7, r); // far enough out that five moons fit inside its Hill sphere
                String[] rn = {"I", "II", "III", "IV", "V"};
                double d = 4.5;
                int[] types = {5, 4, 0, 4, 6};
                for (int i = 0; i < 5; i++) {
                    moon(g, rn[i], d, 0.02 + r.nextDouble() * 0.02, types[i], r).tag = TG_SWARM;
                    d *= 1.33;
                }
                break;
            }
            case S_TWIN: {
                st.kind = K_SUN;
                st.m1 = 17000;
                double hz = genHz(st);
                planet(st, "b", hz * 0.55, 1.0, 6, r);
                Planet a = planet(st, "c", hz * 1.3, 6, 2, r);
                a.tag = TG_TWIN;
                Moon tw = moon(a, "Twin", 3.5, 2.0, 3, r);
                tw.tag = TG_TWIN;
                planet(st, "d", hz * 2.8, 30, 8, r);
                break;
            }
            case S_RELIC: {
                st.kind = K_SUN;
                st.m1 = 14000;
                double hz = genHz(st);
                planet(st, "b", hz * 0.8, 2, 0, r).tag = TG_RELIC;
                planet(st, "c", hz * 1.6, 2.5, 1, r).tag = TG_RELIC;
                planet(st, "d", hz * 3.4, 28, 7, r).tag = TG_RELIC;
                break;
            }
            case S_GLASS: {
                st.kind = K_BLUE;
                st.m1 = 45000;
                double hz = genHz(st);
                planet(st, "b", hz * 0.7, 2, 5, r);
                Planet g = planet(st, "c", hz * 1.6, 55, 7, r);
                g.name = st.name + " Glass";
                g.color = 0xFF9FE7E0;
                g.tag = TG_GLASS;
                g.rings = true;
                moon(g, "I", 5, 0.02, 4, r);
                break;
            }
            case S_SOL:
            default: {
                st.kind = K_SUN;
                st.m1 = 20000;
                st.name = "Sol";
                Planet me = planet(st, "", 70, 0.3, 0, r); me.name = "Mercury"; me.color = -6252400;
                Planet ve = planet(st, "", 105, 5, 6, r); ve.name = "Venus"; ve.color = -1521800;
                Planet ea = planet(st, "", 150, 6, 10, r); ea.name = "Earth"; ea.color = -13671224; ea.tag = TG_EARTH;
                Moon lu = moon(ea, "", 2.1, 0.07, 0, r); lu.name = "Moon"; lu.color = -4672340;
                Planet ma = planet(st, "", 210, 0.8, 1, r); ma.name = "Mars"; ma.color = -3647430;
                Moon ph = moon(ma, "", 1.3, 0.002, 0, r); ph.name = "Phobos";
                Planet ju = planet(st, "", 420, 60, 7, r); ju.name = "Jupiter"; ju.color = -2514842;
                String[] jm = {"Io", "Europa", "Ganymede", "Callisto"};
                double[] jd = {4, 6, 8, 11.5}, jmass = {0.01, 0.008, 0.015, 0.012};
                int[] jt = {5, 4, 0, 0};
                for (int i = 0; i < 4; i++) { Moon m = moon(ju, "", jd[i], jmass[i], jt[i], r); m.name = jm[i]; }
                Planet sa = planet(st, "", 660, 25, 7, r); sa.name = "Saturn"; sa.color = -1848178; sa.rings = true;
                Moon rh = moon(sa, "", 5, 0.005, 4, r); rh.name = "Rhea";
                Moon ti = moon(sa, "", 9, 0.03, 6, r); ti.name = "Titan";
                Planet ur = planet(st, "", 920, 8, 8, r); ur.name = "Uranus"; ur.color = -7348768; ur.rings = true;
                Moon ta = moon(ur, "", 3.5, 0.003, 4, r); ta.name = "Titania";
                Planet ne = planet(st, "", 1180, 10, 8, r); ne.name = "Neptune"; ne.color = -12952360;
                Moon tr = moon(ne, "", 4, 0.006, 4, r); tr.name = "Triton";
                st.habitable = true;
                break;
            }
        }
        st.color = kindColor(st);
    }

    /** the special tag of a body in a system (0 if none) */
    static int tagOf(StarSys st, String body) {
        if (st == null || body == null) return 0;
        for (Planet p : st.planets) {
            if (p.name.equals(body)) return p.tag;
            for (Moon m : p.moons) if (m.name.equals(body)) return m.tag;
        }
        return 0;
    }
}
