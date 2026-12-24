package net.notaglitch.SolarSim.mods;

import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Per-mod exception isolation guard. Records failures and automatically isolates/disables
 * a mod that throws during startup or exceeds the runtime error budget so the game/server stays alive.
 */
public final class CrashIsolator {
    public static final int MAX_CONSECUTIVE_ERRORS = 5;

    private final Map<String, Integer> errorCounts = new ConcurrentHashMap<>();
    private final Map<String, String> lastErrors = new ConcurrentHashMap<>();
    private final Map<String, Boolean> isolated = new ConcurrentHashMap<>();

    private static final ThreadLocal<String> CURRENT = new ThreadLocal<>();
    private static final ThreadLocal<Boolean> ASYNC = new ThreadLocal<>();

    /** the mod whose code this thread is running, or null */
    public static String current() { return CURRENT.get(); }
    /** whether this is one of the threads mods run background work on, where the simulation is out of reach */
    public static boolean async() { return ASYNC.get() != null; }
    static void markAsync() { ASYNC.set(Boolean.TRUE); }

    public boolean isIsolated(String modId) {
        return Boolean.TRUE.equals(isolated.get(modId));
    }

    public String lastError(String modId) {
        return lastErrors.get(modId);
    }

    public void reset(String modId) {
        errorCounts.remove(modId);
        lastErrors.remove(modId);
        isolated.remove(modId);
    }

    public void isolateImmediately(String modId, String reason, Throwable err) {
        isolated.put(modId, Boolean.TRUE);
        lastErrors.put(modId, reason + (err != null ? ": " + err.getMessage() : ""));
    }

    public boolean runGuarded(String modId, String phase, Runnable action) {
        if (isIsolated(modId)) return false;
        String before = CURRENT.get();
        CURRENT.set(modId);
        try {
            action.run();
            errorCounts.remove(modId);
            return true;
        } catch (Throwable t) {
            int n = errorCounts.merge(modId, 1, Integer::sum);
            String msg = phase + " failed (" + t.getClass().getSimpleName() + ": " + t.getMessage() + ")";
            lastErrors.put(modId, msg);
            if (n >= MAX_CONSECUTIVE_ERRORS || "onLoad".equals(phase) || "onEnable".equals(phase)) {
                isolated.put(modId, Boolean.TRUE);
            }
            return false;
        } finally {
            CURRENT.set(before);
        }
    }
}
