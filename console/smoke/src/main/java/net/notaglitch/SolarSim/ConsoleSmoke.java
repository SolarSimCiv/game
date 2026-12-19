package net.notaglitch.SolarSim;

import java.util.ArrayList;
import java.util.Random;
import org.teavm.interop.Import;

/** Phase 0 proof-of-life: validates TeaVM 0.17.1 C -> PowerPC BE (Wii) and ARM LE (Vita). */
public final class ConsoleSmoke {
    @Import(name = "smoke_report")
    static native void report(int checksum, int gcObjects, int floatBits, int longLo, int longHi);

    public static void main(String[] args) {
        // Test IEEE-754 float/double bit reinterpretation (endianness sensitive!)
        float f = 3.1415927f;
        int fb = Float.floatToRawIntBits(f);
        double d = 2.718281828459045d;
        long db = Double.doubleToRawLongBits(d);

        // Test GC allocations & deterministic Random sequence
        Random rng = new Random(123456789L);
        int sum = 0;
        ArrayList<double[]> pool = new ArrayList<>();
        for (int i = 0; i < 4000; i++) {
            double[] vec = new double[]{rng.nextDouble(), rng.nextDouble(), rng.nextDouble()};
            sum = (sum * 31) ^ (int) Math.floor(vec[0] * 10000.0);
            if ((i & 7) == 0) pool.add(vec);
        }
        int kept = pool.size();
        long t0 = System.currentTimeMillis();
        long n0 = System.nanoTime();
        sum ^= (int) (t0 ^ n0);
        report(sum, kept, fb, (int) db, (int) (db >>> 32));
    }
}
