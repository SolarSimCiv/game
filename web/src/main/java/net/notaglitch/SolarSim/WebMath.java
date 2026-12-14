package net.notaglitch.SolarSim;

/**
 * Browser replacement for TeaVM 0.17.1's incorrect Math.IEEEremainder().
 * Java's IEEE remainder uses the nearest integer quotient, ties to EVEN;
 * TeaVM currently truncates its quotient toward zero.
 *
 * Only used in the TeaVM COPY of Galaxy.java; native game sources untouched.
 */
final class WebMath {
    static double ieeeRemainder(double x, double y) {
        if (!Double.isFinite(x) || Double.isNaN(y) || y == 0.0) return Double.NaN;
        if (Double.isInfinite(y)) return x;
        double q = x / y;
        if (!Double.isFinite(q)) return Double.NaN;
        double n = Math.floor(q);
        double frac = q - n;
        if (frac > 0.5 || (frac == 0.5 && n % 2.0 != 0.0)) n += 1.0;
        double r = x - n * y;
        return r == 0.0 && x < 0.0 ? -0.0 : r;
    }

    private WebMath() {}
}
