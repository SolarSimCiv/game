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

    /** nanoseconds a mod may take of each tick, on average; 0 for as long as it likes */
    private volatile long budget;
    private static final int TICKS = 100;
    private final Map<String, long[]> spent = new ConcurrentHashMap<>();
    private int ticks;

    public void setBudget(double millisPerTick) { budget = (long) (millisPerTick * 1e6); }

    /** once a tick, on the game's thread: stops mods that kept taking more than their share */
    void tick() {
        if (++ticks < TICKS) return;
        ticks = 0;
        long most = budget * TICKS;
        for (Map.Entry<String, long[]> e : spent.entrySet()) {
            long took = e.getValue()[0];
            e.getValue()[0] = 0;
            if (budget > 0 && took > most && !isIsolated(e.getKey())) {
                isolateImmediately(e.getKey(), "Stopped: it took " + took / TICKS / 1000 / 1000.0 + " ms of each tick, and may take " + budget / 1e6, null);
                System.err.println("[Mod:" + e.getKey() + "] " + lastError(e.getKey()));
            }
        }
    }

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
        spent.remove(modId);
    }

    public void isolateImmediately(String modId, String reason, Throwable err) {
        isolated.put(modId, Boolean.TRUE);
        lastErrors.put(modId, reason + (err != null ? ": " + err.getMessage() : ""));
    }

    public boolean runGuarded(String modId, String phase, Runnable action) {
        if (isIsolated(modId)) return false;
        String before = CURRENT.get();
        CURRENT.set(modId);
        long from = before == null && budget > 0 && !async() ? System.nanoTime() : 0; // what one mod sets off in another counts for the first
        try {
            action.run();
            errorCounts.remove(modId);
            return true;
        } catch (AbstractMethodError left) {
            // on Android, a mod built with an SDK before snapshot4 lacks the methods it could leave out
            if (!"onLoad".equals(phase)) return true;
            isolateImmediately(modId, phase + " failed", left);
            return false;
        } catch (Throwable t) {
            int n = errorCounts.merge(modId, 1, Integer::sum);
            String msg = phase + " failed (" + t.getClass().getSimpleName() + ": " + t.getMessage() + ")";
            lastErrors.put(modId, msg);
            if (t instanceof net.notaglitch.solarsim.api.script.ScriptException) System.err.println("[Mod:" + modId + "] " + phase + ": " + t.getMessage()); // it has no logger to say it with
            if (n >= MAX_CONSECUTIVE_ERRORS || "onLoad".equals(phase) || "onEnable".equals(phase)) {
                isolated.put(modId, Boolean.TRUE);
            }
            return false;
        } finally {
            if (from != 0) spent.computeIfAbsent(modId, k -> new long[1])[0] += System.nanoTime() - from;
            CURRENT.set(before);
        }
    }
}
