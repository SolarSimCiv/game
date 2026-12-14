package net.notaglitch.SolarSim;
import java.util.Random;

/**
 * Matches java.util.Random.nextInt(bound) exactly, including power-of-two fast
 * paths and rejection sampling. TeaVM 0.17 implements a different bounded
 * RandomGenerator mapping, which would change seeded native galaxy layouts.
 * All OTHER Random methods are inherited verbatim.
 */
public final class JavaRandom extends Random {
    public JavaRandom() { super(); }
    public JavaRandom(long seed) { super(seed); }
    @Override public int nextInt(int bound) {
        if (bound <= 0) throw new IllegalArgumentException("bound must be positive");
        if ((bound & -bound) == bound)
            return (int) ((bound * (long) next(31)) >> 31);
        int bits, value;
        do {
            bits = next(31);
            value = bits % bound;
        } while (bits - value + (bound - 1) < 0);
        return value;
    }
}
