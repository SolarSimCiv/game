package android.os;

public class SystemClock {
    private static final long START_NS = System.nanoTime();

    public static long uptimeMillis() {
        return (System.nanoTime() - START_NS) / 1_000_000L;
    }
}
