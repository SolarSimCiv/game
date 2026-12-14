package net.notaglitch.SolarSim;

import android.app.Activity;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.List;
import java.util.concurrent.Executors;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.TimeUnit;

/**
 * Android / Quest Discord Social SDK bridge.
 *
 * Builds without proprietary SDK binaries by design. When an authorized local SDK is supplied
 * to Gradle, the release AAR and our C++ JNI library provide relationships and activity invites.
 * Token exchange and relationship access happen inside the Discord SDK, never on the NAG site.
 */
final class AndroidDiscordSocial {
    private final android.app.Activity owner;
    private final java.util.function.Supplier<SimView> game;
    private final java.util.function.Consumer<String> onJoin;
    private ScheduledExecutorService executor;
    private volatile boolean loaded;
    private volatile String status = "Discord Social SDK not installed in this build";
    private volatile List<SocialFriend> friends = Collections.emptyList();
    private long lastRefresh;
    private long lastPresenceRefresh;
    private String lastPresenceKey = "";
    private volatile GamePresence pendingPresence;

    private static final class GamePresence {
        final String details, state, partyId, joinSecret;
        final int players, maxPlayers;
        final boolean open;
        GamePresence(String details, String state, String partyId, String joinSecret,
                     int players, int maxPlayers, boolean open) {
            this.details = details;
            this.state = state;
            this.partyId = partyId;
            this.joinSecret = joinSecret;
            this.players = players;
            this.maxPlayers = maxPlayers;
            this.open = open;
        }
        String key() { return details + "|" + state + "|" + partyId + "|" + joinSecret
                + "|" + players + "|" + maxPlayers + "|" + open; }
    }

    /** Called on the Android UI thread to read the authoritative, current game session. */
    private void requestPresence() {
        owner.runOnUiThread(() -> {
            SimView sim = game.get();
            if (sim == null) return;
            Coop coop = sim.coop;
            if (coop == null || coop.net == null || !sim.hasLiveCoop()) {
                pendingPresence = new GamePresence("Main Menu", "Exploring the galaxy", "", "", 0, 0, false);
                return;
            }
            Net net = coop.net;
            String secret = net.relayCode == null ? null
                    : SocialJoinSecret.encode(Net.relayAddr, net.relayCode);
            if (net.players() >= net.maxPlayers) secret = null;
            pendingPresence = new GamePresence(sim.galaxy != null ? sim.galaxy.name : "Galaxy",
                    coop.vsMode() ? "VS. multiplayer" : "Co-op multiplayer",
                    secret != null ? "relay-" + net.relayCode : "",
                    secret == null ? "" : secret,
                    net.players(), net.maxPlayers, sim.coopOpenJoin);
        });
    }

    AndroidDiscordSocial(android.app.Activity owner,
                         java.util.function.Supplier<SimView> game,
                         java.util.function.Consumer<String> onJoin) {
        this.owner = owner;
        this.game = game;
        this.onJoin = onJoin;
        if (!BuildConfig.DISCORD_SOCIAL_ENABLED) return;
        try {
            Class<?> bridge = Class.forName("com.discord.socialsdk.DiscordSocialSdkInit");
            bridge.getMethod("setEngineActivity", Activity.class).invoke(null, owner);
            System.loadLibrary("discord_partner_sdk");
            System.loadLibrary("solarsim_discord_jni");
            long appId = Long.parseLong(BuildConfig.DISCORD_SOCIAL_APP_ID);
            loaded = nativeInit(appId, "");
            if (!loaded) {
                status = "Discord SDK initialization failed";
                return;
            }
            status = "Discord authorization required";
            executor = Executors.newSingleThreadScheduledExecutor(r -> {
                Thread t = new Thread(r, "solarsim-discord-android");
                t.setDaemon(true);
                return t;
            });
            executor.scheduleWithFixedDelay(this::tick, 100, 100, TimeUnit.MILLISECONDS);
        } catch (Throwable exception) {
            loaded = false;
            status = "Discord SDK failed to load: " + exception.getClass().getSimpleName();
            android.util.Log.w("SolarSimDiscord", "Discord Social integration unavailable", exception);
        }
    }

    List<SocialFriend> friends() { return friends; }
    String status() { return status; }

    boolean authorize() {
        if (!loaded || executor == null) return false;
        status = "Opening Discord authorization";
        executor.execute(() -> {
            try {
                if (!nativeAuthorize()) status = "Discord authorization could not start";
            } catch (Throwable exception) { status = "Discord authorization failed"; }
        });
        return true;
    }

    boolean sendInvite(String id, boolean roomJoinable) {
        if (!loaded || !roomJoinable || executor == null || id == null
                || !id.matches("[0-9]{1,20}")) return false;
        executor.execute(() -> {
            if (!nativeSendActivityInvite(id))
                owner.runOnUiThread(() -> { if (game.get() != null) game.get().toast("Discord invite was not sent"); });
        });
        return true;
    }

    private void tick() {
        if (!loaded) return;
        try {
            nativeRunCallbacks();
            String join;
            while ((join = nativePollJoinSecret()) != null) {
                final String invite = join;
                owner.runOnUiThread(() -> onJoin.accept(invite));
            }
            long now = System.currentTimeMillis();
            if (now - lastPresenceRefresh > 2500) {
                lastPresenceRefresh = now;
                requestPresence();
            }
            GamePresence presence = pendingPresence;
            if (presence != null && !presence.key().equals(lastPresenceKey)) {
                lastPresenceKey = presence.key();
                if (presence.partyId.isEmpty()) nativeClearPresence();
                else nativeUpdatePresence(presence.details, presence.state,
                        System.currentTimeMillis(), "app_icon", "SolarSim Civ",
                        "coop", presence.state, presence.partyId,
                        presence.players, presence.maxPlayers, presence.open,
                        presence.joinSecret);
            }
            if (now - lastRefresh > 3000) {
                lastRefresh = now;
                String text = nativeSocialStatus();
                if (text != null && !text.isBlank()) status = text;
                String[] records = nativeGetFriends();
                ArrayList<SocialFriend> fresh = new ArrayList<>();
                if (records != null) for (String row : records) {
                    String[] values = row.split("\t", -1);
                    if (values.length != 4 || !values[0].matches("[0-9]{1,20}")) continue;
                    String presenceLabel = switch (values[2]) {
                        case "0" -> "Online";
                        case "3" -> "Away";
                        case "4" -> "Do not disturb";
                        case "6" -> "Streaming";
                        default -> "Offline";
                    };
                    fresh.add(new SocialFriend(values[0], values[1], presenceLabel, values[3]));
                }
                fresh.sort(Comparator.comparing((SocialFriend f) -> f.status.equals("Offline"))
                        .thenComparing(f -> f.name, String.CASE_INSENSITIVE_ORDER));
                friends = Collections.unmodifiableList(fresh);
            }
            String result = nativePollInviteResult();
            if (result != null && !result.isBlank())
                owner.runOnUiThread(() -> { if (game.get() != null) game.get().toast(result); });
        } catch (Throwable exception) {
            status = "Discord SDK callback failed";
        }
    }

    void shutdown() {
        loaded = false;
        if (executor != null) {
            executor.shutdownNow();
            try { nativeShutdown(); } catch (Throwable ignored) { }
            executor = null;
        }
        friends = Collections.emptyList();
    }

    private static native boolean nativeInit(long appId, String launchCommand);
    private static native boolean nativeAuthorize();
    private static native void nativeUpdatePresence(String details, String state, long startEpochMs,
            String largeImage, String largeText, String smallImage, String smallText, String partyId,
            int partySize, int partyMax, boolean partyPublic, String joinSecret);
    private static native void nativeClearPresence();
    private static native void nativeRunCallbacks();
    private static native String nativePollJoinSecret();
    private static native String nativeSocialStatus();
    private static native String[] nativeGetFriends();
    private static native boolean nativeSendActivityInvite(String id);
    private static native String nativePollInviteResult();
    private static native void nativeShutdown();
}
