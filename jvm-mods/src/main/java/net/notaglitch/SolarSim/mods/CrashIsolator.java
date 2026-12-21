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
        }
    }
}
