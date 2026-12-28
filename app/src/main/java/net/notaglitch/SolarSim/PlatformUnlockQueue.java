package net.notaglitch.SolarSim;

import android.content.SharedPreferences;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

/**
 * Flavor-isolated persistent queue for pending achievement unlocks, incremental progress counters,
 * and best leaderboard scores earned while offline or before store sign-in completes.
 * Uses only basic SharedPreferences string/int/long primitives so it works identically on Android
 * and on Desktop's minimal FileSharedPreferences shim.
 */
public final class PlatformUnlockQueue {
    private static final int MAX_ENTRIES = 256;
    private static final String PREF_UNLOCKED_ALL = "unlocked_all";
    private static final String PREF_UNLOCKED_PENDING = "unlocked_pending";
    private static final String PREF_INC_KEYS = "inc_keys";
    private static final String PREF_INC_TOTAL_PREFIX = "inc_total.";
    private static final String PREF_INC_PENDING_PREFIX = "inc_pending.";
    private static final String PREF_SCORE_KEYS = "score_keys";
    private static final String PREF_SCORE_PENDING_PREFIX = "score_pending.";
    private static final String PREF_SCORE_BEST_PREFIX = "score_best.";

    private final SharedPreferences prefs;

    public PlatformUnlockQueue(SharedPreferences prefs) {
        this.prefs = prefs;
    }

    public static String prefsName(String providerId) {
        return "platform.queue." + PlatformServices.normalizeKey(providerId);
    }

    /** Records an unlock. Returns true if this is the first time this provider recorded it locally. */
    public synchronized boolean enqueueUnlock(String key) {
        String norm = PlatformServices.normalizeKey(key);
        if (norm.isEmpty() || prefs == null) return false;
        Set<String> all = readSet(PREF_UNLOCKED_ALL);
        boolean isNew = all.add(norm);
        Set<String> pending = readSet(PREF_UNLOCKED_PENDING);
        if (isNew && pending.size() < MAX_ENTRIES) {
            pending.add(norm);
        }
        if (isNew || pending.contains(norm)) {
            prefs.edit()
                    .putString(PREF_UNLOCKED_ALL, encodeSet(all))
                    .putString(PREF_UNLOCKED_PENDING, encodeSet(pending))
                    .apply();
        }
        return isNew;
    }

    public synchronized boolean isUnlocked(String key) {
        if (prefs == null) return false;
        return readSet(PREF_UNLOCKED_ALL).contains(PlatformServices.normalizeKey(key));
    }

    public synchronized Set<String> allUnlocked() {
        if (prefs == null) return new HashSet<>();
        return readSet(PREF_UNLOCKED_ALL);
    }

    public synchronized List<String> pendingUnlocks() {
        if (prefs == null) return new ArrayList<>();
        return new ArrayList<>(readSet(PREF_UNLOCKED_PENDING));
    }

    public synchronized void markUnlockedSent(String key) {
        if (prefs == null) return;
        String norm = PlatformServices.normalizeKey(key);
        Set<String> pending = readSet(PREF_UNLOCKED_PENDING);
        if (pending.remove(norm)) {
            prefs.edit().putString(PREF_UNLOCKED_PENDING, encodeSet(pending)).apply();
        }
    }

    /** Adds positive incremental progress and returns the new cumulative total. */
    public synchronized int addProgress(String key, int delta) {
        String norm = PlatformServices.normalizeKey(key);
        if (norm.isEmpty() || delta <= 0 || prefs == null) return progress(key);
        int total = prefs.getInt(PREF_INC_TOTAL_PREFIX + norm, 0);
        int pending = prefs.getInt(PREF_INC_PENDING_PREFIX + norm, 0);
        int newTotal = (int) Math.min(Integer.MAX_VALUE, (long) total + delta);
        int newPending = (int) Math.min(Integer.MAX_VALUE, (long) pending + delta);
        Set<String> keys = readSet(PREF_INC_KEYS);
        keys.add(norm);
        prefs.edit()
                .putString(PREF_INC_KEYS, encodeSet(keys))
                .putInt(PREF_INC_TOTAL_PREFIX + norm, newTotal)
                .putInt(PREF_INC_PENDING_PREFIX + norm, newPending)
                .apply();
        return newTotal;
    }

    public synchronized int progress(String key) {
        if (prefs == null) return 0;
        return prefs.getInt(PREF_INC_TOTAL_PREFIX + PlatformServices.normalizeKey(key), 0);
    }

    public synchronized Map<String, Integer> pendingIncrements() {
        Map<String, Integer> out = new LinkedHashMap<>();
        if (prefs == null) return out;
        for (String norm : readSet(PREF_INC_KEYS)) {
            int v = prefs.getInt(PREF_INC_PENDING_PREFIX + norm, 0);
            if (v > 0) out.put(norm, v);
        }
        return out;
    }

    public synchronized void clearPendingIncrement(String key, int sentDelta) {
        if (prefs == null || sentDelta <= 0) return;
        String norm = PlatformServices.normalizeKey(key);
        int cur = prefs.getInt(PREF_INC_PENDING_PREFIX + norm, 0);
        int rem = Math.max(0, cur - sentDelta);
        SharedPreferences.Editor ed = prefs.edit();
        if (rem == 0) ed.remove(PREF_INC_PENDING_PREFIX + norm);
        else ed.putInt(PREF_INC_PENDING_PREFIX + norm, rem);
        ed.apply();
    }

    /** Records a leaderboard score if it improves on the best known local/pending score. */
    public synchronized boolean recordScore(String boardKey, long value, boolean lowerIsBetter) {
        String norm = PlatformServices.normalizeKey(boardKey);
        if (norm.isEmpty() || prefs == null) return false;
        String bestKey = PREF_SCORE_BEST_PREFIX + norm;
        String pendKey = PREF_SCORE_PENDING_PREFIX + norm;
        boolean hasBest = prefs.contains(bestKey);
        long best = prefs.getLong(bestKey, value);
        boolean better = !hasBest || (lowerIsBetter ? value < best : value > best);
        if (!better && (prefs.contains(pendKey) || hasBest)) return false;
        Set<String> keys = readSet(PREF_SCORE_KEYS);
        keys.add(norm);
        prefs.edit()
                .putString(PREF_SCORE_KEYS, encodeSet(keys))
                .putLong(bestKey, value)
                .putLong(pendKey, value)
                .apply();
        return true;
    }

    public synchronized Map<String, Long> pendingScores() {
        Map<String, Long> out = new HashMap<>();
        if (prefs == null) return out;
        for (String norm : readSet(PREF_SCORE_KEYS)) {
            String pendKey = PREF_SCORE_PENDING_PREFIX + norm;
            if (prefs.contains(pendKey)) {
                out.put(norm, prefs.getLong(pendKey, 0L));
            }
        }
        return out;
    }

    public synchronized void markScoreSent(String boardKey, long sentValue) {
        if (prefs == null) return;
        String norm = PlatformServices.normalizeKey(boardKey);
        String pendKey = PREF_SCORE_PENDING_PREFIX + norm;
        if (prefs.contains(pendKey) && prefs.getLong(pendKey, Long.MIN_VALUE) == sentValue) {
            prefs.edit().remove(pendKey).apply();
        }
    }

    public static boolean isLowerBetterBoard(String boardKey) {
        return PlatformServices.B_ASCENSION_DAYS.equals(PlatformServices.normalizeKey(boardKey));
    }

    /** Returns a friendly display title for achievement popup banners and unmapped lists. */
    public static String displayTitle(String key) {
        if (key == null || key.isEmpty()) return "Achievement";
        String norm = PlatformServices.normalizeKey(key);
        if (norm.startsWith("goal_")) {
            try {
                int idx = Integer.parseInt(norm.substring("goal_".length()));
                if (idx >= 0 && idx < Civ.GOALS.length) {
                    return Civ.GOALS[idx];
                }
            } catch (NumberFormatException ignored) {
            }
        }
        switch (norm) {
            case "ascension_gate": return "Ascension";
            case "guidebook_entries": return "Guidebook Entries";
            case "colony_systems": return "Star Systems Colonized";
            case "coop_played": return "Better Together";
            default: break;
        }
        String tail = norm;
        for (String prefix : new String[]{"solarsim_sp_", "solarsim_coop_", "solarsim_vs_",
                "groundwork_sp_", "groundwork_coop_", "groundwork_vs_",
                "official_antimatter_frontier_sp_", "official_antimatter_frontier_coop_",
                "official_antimatter_frontier_vs_"}) {
            if (tail.startsWith(prefix)) {
                tail = tail.substring(prefix.length());
                break;
            }
        }
        String[] parts = tail.split("_");
        StringBuilder sb = new StringBuilder();
        for (String p : parts) {
            if (p.isEmpty()) continue;
            if (sb.length() > 0) sb.append(' ');
            sb.append(p.substring(0, 1).toUpperCase(Locale.ROOT)).append(p.substring(1));
        }
        return sb.length() == 0 ? key : sb.toString();
    }

    private Set<String> readSet(String key) {
        Set<String> out = new LinkedHashSet<>();
        String raw = prefs.getString(key, "");
        if (raw == null || raw.isEmpty()) return out;
        for (String part : raw.split(",")) {
            String trimmed = part.trim();
            if (!trimmed.isEmpty()) out.add(trimmed);
        }
        return out;
    }

    private static String encodeSet(Set<String> set) {
        if (set == null || set.isEmpty()) return "";
        StringBuilder sb = new StringBuilder();
        for (String s : set) {
            if (s == null || s.isEmpty()) continue;
            if (sb.length() > 0) sb.append(',');
            sb.append(s);
        }
        return sb.toString();
    }
}
