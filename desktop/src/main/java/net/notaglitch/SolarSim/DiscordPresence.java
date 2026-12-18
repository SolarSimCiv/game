package net.notaglitch.SolarSim;

import android.content.SharedPreferences;
import java.util.List;
import java.util.Collections;
import java.util.concurrent.Executors;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicReference;
import javax.swing.SwingUtilities;
import net.notaglitch.SolarSim.discord.DiscordBackend;
import net.notaglitch.SolarSim.discord.JoinSecretCodec;
import net.notaglitch.SolarSim.discord.LocalIpcBackend;
import net.notaglitch.SolarSim.discord.PresenceSnapshot;
import net.notaglitch.SolarSim.discord.SocialSdkBackend;

public final class DiscordPresence {
    public static final String PREF_APP_ID = "discord.appId";
    private static final long MIN_UPDATE_GAP_MS = 5000L;

    public interface JoinHandler {
        void onJoin(String relayAddr, String roomCode);
    }

    private final SimView sim;
    private final SharedPreferences prefs;
    private final String launchCommand;
    private final JoinHandler joinHandler;

    private DiscordBackend backend;
    private ScheduledExecutorService executor;
    private long appId;
    private boolean started;
    private long sessionStartMs = System.currentTimeMillis();
    private boolean wasInGame = false;
    private PresenceSnapshot lastSent;
    private long lastSentAtMs;
    private final AtomicReference<PresenceSnapshot> pendingSnapshot = new AtomicReference<>();
    private volatile List<SocialFriend> discordFriends = Collections.emptyList();
    private volatile String discordSocialStatus = "Not connected";
    private volatile String discordInviteResult;
    private long lastSocialRefresh;
    private volatile boolean autoAuthorizationAttempted;

    public DiscordPresence(SimView sim, SharedPreferences prefs, String launchCommand, JoinHandler joinHandler) {
        this.sim = sim;
        this.prefs = prefs;
        this.launchCommand = launchCommand == null ? "" : launchCommand;
        this.joinHandler = joinHandler;
    }

    public synchronized boolean start() {
        if (started) return backend != null;
        started = true;

        String prefId = prefs == null ? null : prefs.getString(PREF_APP_ID, "");
        appId = resolveAppId(
                System.getProperty("solarsim.discord.appId"),
                System.getenv("SOLARSIM_DISCORD_APP_ID"),
                BuildConfig.DISCORD_APP_ID,
                prefId
        );
        if (appId <= 0L) {
            return false;
        }

        DiscordBackend chosen = selectAndStartBackend(appId, launchCommand);
        if (chosen == null) {
            return false;
        }
        this.backend = chosen;
        // A valid encrypted Discord refresh token reconnects through the SDK
        // silently. Never prompt for authorization while restoring that session.
        if (chosen instanceof SocialSdkBackend social && social.restoringSession())
            autoAuthorizationAttempted = true;
        this.sessionStartMs = System.currentTimeMillis();
        this.wasInGame = sim != null && sim.screen == 0;

        executor = Executors.newSingleThreadScheduledExecutor(r -> {
            Thread t = new Thread(r, "discord-presence");
            t.setDaemon(true);
            return t;
        });

        executor.scheduleWithFixedDelay(this::tickCallbacks, 100, 100, TimeUnit.MILLISECONDS);
        executor.scheduleWithFixedDelay(this::requestPresenceRefresh, 200, 2000, TimeUnit.MILLISECONDS);
        // Discord is optional and independent of Not a Glitch. Start the native
        // consent screen once on guest launches when Discord's desktop client exists.
        if (chosen instanceof SocialSdkBackend && isDiscordDesktopInstalled()) {
            executor.schedule(() -> {
                if (backend != null && !autoAuthorizationAttempted) {
                    autoAuthorizationAttempted = true;
                    if (!backend.authorize()) discordSocialStatus = "Click Connect to authorize Discord";
                }
            }, 1, TimeUnit.SECONDS);
        }
        return true;
    }

    static boolean isDiscordDesktopInstalled() {
        DesktopPlatform.Os os = DesktopPlatform.current().os();
        String home = System.getProperty("user.home", ".");
        if (os == DesktopPlatform.Os.WINDOWS) {
            String local = System.getenv("LOCALAPPDATA");
            if (local != null && !local.isBlank() && new java.io.File(local, "Discord").isDirectory()) {
                return true;
            }
            return new java.io.File(System.getenv().getOrDefault("APPDATA", ""), "discord").isDirectory();
        }
        if (os == DesktopPlatform.Os.MACOS) {
            return new java.io.File("/Applications/Discord.app").isDirectory()
                    || new java.io.File(home, "Applications/Discord.app").isDirectory()
                    || new java.io.File(home, "Library/Application Support/discord").isDirectory();
        }
        if (new java.io.File(home, ".config/discord").isDirectory()
                || new java.io.File(home, ".var/app/com.discordapp.Discord").isDirectory()
                || new java.io.File(home, "snap/discord").isDirectory()) {
            return true;
        }
        for (java.nio.file.Path dir : LocalIpcBackend.unixSocketDirs()) {
            if (java.nio.file.Files.exists(dir.resolve("discord-ipc-0"))) return true;
        }
        return false;
    }

    /** Thread-safe snapshots for the shared game UI; no native calls from Swing paint callbacks. */
    public List<SocialFriend> friends() { return discordFriends; }
    public String socialStatus() { return discordSocialStatus; }
    public String inviteResult() {
        String result = discordInviteResult;
        discordInviteResult = null;
        return result;
    }

    public boolean authorize() {
        if (backend == null || executor == null || !(backend instanceof SocialSdkBackend)) return false;
        executor.execute(() -> {
            autoAuthorizationAttempted = true;
            if (!backend.authorize()) discordSocialStatus = "Discord authorization could not start";
            else discordSocialStatus = "Opening Discord authorization";
        });
        return true;
    }

    public boolean sendInvite(String userId) {
        if (backend == null || executor == null
                || !(backend instanceof SocialSdkBackend)
                || userId == null || !userId.matches("[0-9]{1,20}")
                || sim == null || !sim.hasLiveCoop() || sim.coop.net == null
                || sim.coop.net.relayCode == null
                || sim.coop.net.players() >= sim.coop.net.maxPlayers) return false;
        executor.execute(() -> {
            if (!backend.invite(userId)) discordInviteResult = "Discord invite was not sent";
        });
        return true;
    }

    public String backendName() {
        return backend == null ? "none" : backend.name();
    }

    static DiscordBackend selectAndStartBackend(long appId, String launchCommand) {
        SocialSdkBackend sdk = new SocialSdkBackend();
        if (sdk.start(appId, launchCommand)) {
            return sdk;
        }
        LocalIpcBackend ipc = new LocalIpcBackend();
        if (ipc.start(appId, launchCommand)) {
            return ipc;
        }
        return null;
    }

    static long resolveAppId(String propVal, String envVal, String buildVal, String prefVal) {
        String[] candidates = {propVal, envVal, buildVal, prefVal};
        for (String c : candidates) {
            if (c == null) continue;
            String trimmed = c.trim();
            if (trimmed.isEmpty()) continue;
            try {
                long parsed = Long.parseLong(trimmed);
                if (parsed > 0L) return parsed;
            } catch (NumberFormatException ignored) {
            }
        }
        return 0L;
    }

    private void tickCallbacks() {
        DiscordBackend b = backend;
        if (b == null) return;
        try {
            b.tick();
            String rawSecret;
            while ((rawSecret = b.pollJoinSecret()) != null) {
                JoinSecretCodec.Decoded decoded = JoinSecretCodec.decode(rawSecret);
                if (decoded != null && joinHandler != null) {
                    SwingUtilities.invokeLater(() -> joinHandler.onJoin(decoded.relayAddr, decoded.roomCode));
                }
            }
            long nowSocial = System.currentTimeMillis();
            if (nowSocial - lastSocialRefresh > 3000) {
                lastSocialRefresh = nowSocial;
                discordFriends = List.copyOf(b.friends());
                discordSocialStatus = b.socialStatus();
            }
            String notice = b.pollInviteResult();
            if (notice != null && !notice.isBlank()) discordInviteResult = notice;
            PresenceSnapshot next = pendingSnapshot.getAndSet(null);
            if (next != null) {
                long now = System.currentTimeMillis();
                if (!next.equals(lastSent) && (lastSent == null || now - lastSentAtMs >= MIN_UPDATE_GAP_MS)) {
                    b.updatePresence(next);
                    lastSent = next;
                    lastSentAtMs = now;
                } else if (!next.equals(lastSent)) {
                    // Re-queue until rate-limit window clears
                    pendingSnapshot.compareAndSet(null, next);
                }
            }
        } catch (Throwable ignored) {
        }
    }

    private void requestPresenceRefresh() {
        if (backend == null || sim == null) return;
        SwingUtilities.invokeLater(() -> {
            boolean inGame = sim.screen == 0;
            if (inGame != wasInGame) {
                wasInGame = inGame;
                sessionStartMs = System.currentTimeMillis();
            }
            pendingSnapshot.set(buildSnapshot(sim, sessionStartMs, BuildConfig.VERSION_NAME));
        });
    }

    static PresenceSnapshot buildSnapshot(SimView sim, long sessionStartMs, String versionName) {
        String verText = "SolarSimCiv " + (versionName == null || versionName.isEmpty() ? "0.8.8" : versionName);
        if (sim == null) {
            return new PresenceSnapshot("Main Menu", "Preparing to explore", sessionStartMs,
                    "app_icon", verText, null, null, null, 0, 0, false, null);
        }

        String details;
        String state;
        String smallImage = null;
        String smallText = null;
        String partyId = null;
        int partySize = 0;
        int partyMax = 0;
        boolean partyPublic = false;
        String joinSecret = null;

        switch (sim.screen) {
            case 0: {
                String galaxyName = sim.galaxy != null && sim.galaxy.name != null ? sim.galaxy.name : "Galaxy";
                String sysName = sim.currentSystem != null && sim.currentSystem.name != null
                        ? sim.currentSystem.name : galaxyName;
                if (sim.galaxyOpen) {
                    details = "Galaxy Map · " + galaxyName;
                } else if (sim.civ == null) {
                    details = "Sandbox · " + sysName;
                } else {
                    details = sysName + " · " + galaxyName;
                }

                String pausePrefix = sim.paused ? "Paused · " : "";
                Coop coop = sim.coop;
                if (coop != null && coop.net != null) {
                    int players = Math.max(1, Math.min(coop.net.maxPlayers, coop.net.players()));
                    int colonies = sim.civ != null ? sim.civ.colonies.size() : 0;
                    long day = sim.civ != null ? Math.max(0L, Math.round(sim.civ.day)) : 0L;
                    if (sim.civ != null) {
                        state = pausePrefix + "Co-op · " + colonies + (colonies == 1 ? " colony" : " colonies")
                                + " · Day " + day;
                    } else {
                        state = pausePrefix + "Co-op · " + sim.bodies.size() + " bodies";
                    }
                    smallImage = "coop";
                    smallText = (coop.vsMode() ? "VS." : "Co-op") + " (" + players + "/" + coop.net.maxPlayers + ")";
                    if (coop.net.relayCode != null) {
                        partyId = "relay-" + coop.net.relayCode;
                        partySize = players;
                        partyMax = coop.net.maxPlayers;
                        partyPublic = coop.net.host && sim.coopOpenJoin;
                        if (players < coop.net.maxPlayers) {
                            joinSecret = JoinSecretCodec.encode(Net.relayAddr, coop.net.relayCode);
                        }
                    } else {
                        partyId = "coop-" + (coop.net.code == null ? "lan" : coop.net.code);
                        partySize = players;
                        partyMax = coop.net.maxPlayers;
                    }
                } else if (sim.civ != null) {
                    int colonies = sim.civ.colonies.size();
                    long day = Math.max(0L, Math.round(sim.civ.day));
                    String pop = Civ.fmtPop(sim.civ.totalPop());
                    state = pausePrefix + colonies + (colonies == 1 ? " colony" : " colonies")
                            + " · " + pop + " · Day " + day;
                } else {
                    int bodyCount = sim.bodies.size();
                    state = pausePrefix + bodyCount + (bodyCount == 1 ? " celestial body" : " celestial bodies");
                }
                break;
            }
            case 2:
                details = "Creating a Galaxy";
                state = "Configuring star systems";
                break;
            case 3:
                details = "Saved Games";
                state = "Choosing a galaxy";
                break;
            case 4:
                details = "Options";
                state = "Configuring SolarSimCiv";
                break;
            case SimView.SCREEN_GUIDE:
                details = "Reading the Guidebook";
                state = "Studying the cosmos";
                break;
            case 1:
            default:
                details = "Main Menu";
                state = "Preparing to explore";
                break;
        }

        if (sim.screen != 0 && sim.hasLiveCoop() && sim.coop != null && sim.coop.net != null) {
            Coop coop = sim.coop;
            int players = Math.max(1, Math.min(coop.net.maxPlayers, coop.net.players()));
            details = details + " · Co-op";
            state = (coop.net.host ? "Hosting" : "In") + " co-op in background";
            smallImage = "coop";
            smallText = (coop.vsMode() ? "VS." : "Co-op") + " (" + players + "/" + coop.net.maxPlayers + ")";
            if (coop.net.relayCode != null) {
                partyId = "relay-" + coop.net.relayCode;
                partySize = players;
                partyMax = coop.net.maxPlayers;
                partyPublic = coop.net.host && sim.coopOpenJoin;
                if (players < coop.net.maxPlayers) {
                    joinSecret = JoinSecretCodec.encode(Net.relayAddr, coop.net.relayCode);
                }
            } else {
                partyId = "coop-" + (coop.net.code == null ? "lan" : coop.net.code);
                partySize = players;
                partyMax = coop.net.maxPlayers;
            }
        }

        return new PresenceSnapshot(
                details,
                state,
                sessionStartMs,
                "app_icon",
                verText,
                smallImage,
                smallText,
                partyId,
                partySize,
                partyMax,
                partyPublic,
                joinSecret
        );
    }

    public synchronized void shutdown() {
        if (executor != null) {
            executor.shutdownNow();
            executor = null;
        }
        if (backend != null) {
            try {
                backend.clearPresence();
            } catch (Throwable ignored) {
            }
            try {
                backend.shutdown();
            } catch (Throwable ignored) {
            }
            backend = null;
        }
    }
}
