package net.notaglitch.SolarSim;

/** java.util.Random exactly as the JDK has it: TeaVM's nextInt(bound) gives other numbers, and so other galaxies.
 *  The 48 bits are kept in two halves, as a browser is slow with longs. */
public final class JdkRandom extends java.util.Random {
    private int hi, lo; // 24 bits each
    private double gauss;
    private boolean haveGauss;

    public JdkRandom() { this((long) (Math.random() * (1L << 53)) ^ System.currentTimeMillis()); }
    public JdkRandom(long seed) { super(seed); setSeed(seed); }

    @Override public void setSeed(long seed) {
        int a = (int) seed, b = (int) (seed >>> 32);
        lo = (a ^ 0xECE66D) & 0xFFFFFF;
        hi = ((b << 8 | a >>> 24) ^ 0x5DE) & 0xFFFFFF;
        haveGauss = false;
    }

    @Override protected int next(int bits) {
        double p = (double) lo * 0xECE66D + 0xB; // below 2^48: exact
        int carry = (int) (p / 0x1000000);
        int l = (int) (p - carry * (double) 0x1000000);
        double q = (double) hi * 0xECE66D + (double) lo * 0x5DE + carry;
        hi = (int) (q - Math.floor(q / 0x1000000) * 0x1000000);
        lo = l;
        return bits <= 24 ? hi >>> (24 - bits) : bits == 32 ? hi << 8 | lo >>> 16 : hi << (bits - 24) | lo >>> (48 - bits);
    }

    @Override public int nextInt() { return next(32); }
    @Override public int nextInt(int bound) {
        if (bound <= 0) throw new IllegalArgumentException("bound must be positive");
        int r = next(31), m = bound - 1;
        if ((bound & m) == 0) return (int) ((double) bound * r / 0x80000000L);
        for (int u = r; u - (r = u % bound) + m < 0; u = next(31)) { }
        return r;
    }
    @Override public long nextLong() { return ((long) next(32) << 32) + next(32); }
    @Override public boolean nextBoolean() { return next(1) != 0; }
    @Override public float nextFloat() { return next(24) * 0x1p-24f; }
    @Override public double nextDouble() { return (next(26) * (double) (1 << 27) + next(27)) * 0x1p-53; }
    @Override public double nextGaussian() {
        if (haveGauss) { haveGauss = false; return gauss; }
        double a, b, s;
        do { a = 2 * nextDouble() - 1; b = 2 * nextDouble() - 1; s = a * a + b * b; } while (s >= 1 || s == 0);
        double m = StrictMath.sqrt(-2 * StrictMath.log(s) / s);
        gauss = b * m;
        haveGauss = true;
        return a * m;
    }

    /** Math.IEEEremainder: TeaVM's rounds towards zero instead of to the nearest */
    public static double remainder(double x, double y) {
        double q = x / y;
        return Double.isNaN(q) || Double.isInfinite(q) ? (Double.isInfinite(y) && !Double.isInfinite(x) ? x : Double.NaN) : x - Math.rint(q) * y;
    }
}
