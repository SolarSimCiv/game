package net.notaglitch.SolarSim;

import java.io.OutputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.nio.charset.StandardCharsets;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.ThreadFactory;

/**
 * One-way reporter that posts THIS platform's achievements and stats to solarsim.fun so the
 * website can display connected accounts per platform. Never pulls unlocks from other platforms.
 */
public final class AchievementWebReporter {
    interface Poster {
        boolean post(String endpoint, String bearerToken, String jsonBody);
    }

    interface Clock {
        long nowMs();
    }

    private static final String DEFAULT_ORIGIN = "https://solarsim.fun";
    private static final long MIN_REPORT_INTERVAL_MS = 15_000L;
    private static final long UNLOCK_REPORT_INTERVAL_MS = 2_000L;
    private static final long HEARTBEAT_INTERVAL_MS = 300_000L;

    private final ExecutorService executor;
    private final Poster poster;
    private final Clock clock;
    private volatile String lastSuccessSignature;
    private volatile long lastSuccessMs;
    private volatile int lastSuccessUnlockedCount = -1;
    private volatile long lastAttemptMs;
    private volatile boolean inFlight;
    private volatile boolean shutDown;

    public AchievementWebReporter() {
        this(Executors.newSingleThreadExecutor(new ThreadFactory() {
            @Override
            public Thread newThread(Runnable r) {
                Thread t = new Thread(r, "solarsim-ach-report");
                t.setDaemon(true);
                return t;
            }
        }), new Poster() {
            @Override
            public boolean post(String endpoint, String bearerToken, String jsonBody) {
                return postJson(endpoint, bearerToken, jsonBody);
            }
        }, new Clock() {
            @Override
            public long nowMs() {
                return System.currentTimeMillis();
            }
        });
    }

    AchievementWebReporter(ExecutorService executor, Poster poster, Clock clock) {
        this.executor = executor;
        this.poster = poster;
        this.clock = clock;
    }

    public static String siteOrigin() {
        String prop = System.getProperty("solarsim.site.origin");
        if (prop != null && !prop.trim().isEmpty()) {
            String trimmed = prop.trim();
            while (trimmed.endsWith("/")) trimmed = trimmed.substring(0, trimmed.length() - 1);
            return trimmed;
        }
        return DEFAULT_ORIGIN;
    }

    /**
     * Submits a one-way report if signed in to Not a Glitch and state changed (or interval passed).
     * Non-blocking and swallows all failures so the game never waits on the web API.
     */
    public void maybeReport(AchievementTracker tracker, String accessToken) {
        if (shutDown || tracker == null || accessToken == null || accessToken.trim().isEmpty()) return;
        final String sig;
        final int unlockedCount;
        synchronized (this) {
            if (shutDown || inFlight) return;
            long now = clock.nowMs();
            sig = tracker.reportSignature();
            unlockedCount = tracker.totalUnlockedCount();
            boolean changed = !sig.equals(lastSuccessSignature);
            boolean urgent = lastSuccessSignature == null || unlockedCount > lastSuccessUnlockedCount;
            if (!changed && now - lastSuccessMs < HEARTBEAT_INTERVAL_MS) return;
            long minInterval = urgent ? UNLOCK_REPORT_INTERVAL_MS : MIN_REPORT_INTERVAL_MS;
            if (lastAttemptMs > 0L && now - lastAttemptMs < minInterval) return;
            inFlight = true;
            lastAttemptMs = now;
        }
        final String platformId = tracker.platformId();
        final String payload = tracker.toReportPayload(platformId);
        final String token = accessToken.trim();
        final String endpoint = siteOrigin() + "/api/achievements/report";
        try {
            executor.execute(new Runnable() {
                @Override
                public void run() {
                    try {
                        boolean ok = poster.post(endpoint, token, payload);
                        if (ok) {
                            synchronized (AchievementWebReporter.this) {
                                lastSuccessSignature = sig;
                                lastSuccessMs = clock.nowMs();
                                lastSuccessUnlockedCount = unlockedCount;
                            }
                        }
                    } finally {
                        synchronized (AchievementWebReporter.this) {
                            inFlight = false;
                        }
                    }
                }
            });
        } catch (RuntimeException ignored) {
            synchronized (this) {
                inFlight = false;
            }
        }
    }

    static boolean postJson(String endpoint, String bearerToken, String jsonBody) {
        HttpURLConnection conn = null;
        try {
            URL url = new URL(endpoint);
            conn = (HttpURLConnection) url.openConnection();
            conn.setRequestMethod("POST");
            conn.setConnectTimeout(6000);
            conn.setReadTimeout(8000);
            conn.setDoOutput(true);
            conn.setRequestProperty("Content-Type", "application/json; charset=utf-8");
            conn.setRequestProperty("Accept", "application/json");
            conn.setRequestProperty("Authorization", "Bearer " + bearerToken);
            byte[] bytes = jsonBody.getBytes(StandardCharsets.UTF_8);
            conn.setFixedLengthStreamingMode(bytes.length);
            try (OutputStream out = conn.getOutputStream()) {
                out.write(bytes);
            }
            int code = conn.getResponseCode();
            return code >= 200 && code < 300;
        } catch (Throwable ignored) {
            return false;
        } finally {
            if (conn != null) conn.disconnect();
        }
    }

    public void shutdown() {
        shutDown = true;
        executor.shutdownNow();
    }
}
