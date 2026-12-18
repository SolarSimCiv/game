package android.os;

public class SystemClock {
    private static final long START_NS = System.nanoTime();
    public static volatile long testClockMs = -1L;

    public static long uptimeMillis() {
        long forced = testClockMs;
        return forced >= 0L ? forced : (System.nanoTime() - START_NS) / 1_000_000L;
    }
}
