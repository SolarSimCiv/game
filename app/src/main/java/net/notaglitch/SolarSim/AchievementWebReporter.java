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
    private static final String DEFAULT_ORIGIN = "https://solarsim.fun";
    private static final long MIN_REPORT_INTERVAL_MS = 15_000L;

    private final ExecutorService executor;
    private volatile String lastSignature;
    private volatile long lastAttemptMs;
    private volatile boolean shutDown;

    public AchievementWebReporter() {
        this.executor = Executors.newSingleThreadExecutor(new ThreadFactory() {
            @Override
            public Thread newThread(Runnable r) {
                Thread t = new Thread(r, "solarsim-ach-report");
                t.setDaemon(true);
                return t;
            }
        });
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
        long now = System.currentTimeMillis();
        String sig = tracker.reportSignature();
        if (sig.equals(lastSignature) && now - lastAttemptMs < 300_000L) return;
        if (now - lastAttemptMs < MIN_REPORT_INTERVAL_MS) return;
        lastAttemptMs = now;
        lastSignature = sig;
        final String platformId = tracker.platformId();
        final String payload = tracker.toReportPayload(platformId);
        final String token = accessToken.trim();
        final String endpoint = siteOrigin() + "/api/achievements/report";
        try {
            executor.execute(new Runnable() {
                @Override
                public void run() {
                    postJson(endpoint, token, payload);
                }
            });
        } catch (RuntimeException ignored) {
            // executor shut down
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
