package net.notaglitch.SolarSim.discord;

import java.io.File;
import java.net.URI;
import java.security.CodeSource;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.Comparator;
import java.util.Collections;
import net.notaglitch.SolarSim.DesktopPlatform;
import net.notaglitch.SolarSim.SocialFriend;
import net.notaglitch.SolarSim.NagWindowsStore;

public final class SocialSdkBackend implements DiscordBackend {
    private static volatile boolean loadAttempted = false;
    private static volatile boolean loaded = false;
    private static volatile String loadedDir = null;

    private boolean active = false;
    // Per-OS-user keyring/DPAPI/AES-GCM vault, independent of Not a Glitch.
    private final NagWindowsStore discordVault = new NagWindowsStore("discord");
    private boolean restoringSession;
    private volatile boolean secureSaveFailed;

    public static boolean isNativeAvailable() {
        return ensureLoaded();
    }

    public static String loadedDirectory() {
        ensureLoaded();
        return loadedDir;
    }

    public static synchronized boolean ensureLoaded() {
        if (loadAttempted) return loaded;
        loadAttempted = true;
        if (!DesktopPlatform.current().supportsDiscordSocialSdk()) {
            return false;
        }
        for (File dir : candidateDirs()) {
            if (tryLoadFromDir(dir)) {
                loaded = true;
                loadedDir = dir.getAbsolutePath();
                return true;
            }
        }
        return false;
    }

    public static synchronized boolean loadFromDir(File dir) {
        if (loaded) return true;
        if (tryLoadFromDir(dir)) {
            loadAttempted = true;
            loaded = true;
            loadedDir = dir.getAbsolutePath();
            return true;
        }
        return false;
    }

    private static boolean tryLoadFromDir(File dir) {
        if (dir == null || !dir.isDirectory()) return false;
        DesktopPlatform.Target target = DesktopPlatform.current();
        File partner = new File(dir, target.discordPartnerLibName());
        File shim = new File(dir, target.discordShimLibName());
        if (!partner.isFile() || !shim.isFile()) return false;
        try {
            System.load(partner.getAbsolutePath());
            System.load(shim.getAbsolutePath());
            return true;
        } catch (Throwable t) {
            System.err.println("[DiscordSDK] Failed to load native libraries from " + dir + ": " + t);
            return false;
        }
    }

    private static List<File> candidateDirs() {
        List<File> dirs = new ArrayList<>();
        String propDir = System.getProperty("solarsim.discord.nativeDir");
        if (propDir != null && !propDir.isBlank()) {
            dirs.add(new File(propDir.trim()));
        }
        Optional<String> cmd = ProcessHandle.current().info().command();
        if (cmd.isPresent()) {
            File exeDir = new File(cmd.get()).getParentFile();
            if (exeDir != null) {
                dirs.add(exeDir);
                dirs.add(new File(exeDir, "app"));
                File parent = exeDir.getParentFile();
                if (parent != null) {
                    dirs.add(new File(parent, "app"));
                    dirs.add(new File(parent, "Frameworks"));
                    dirs.add(new File(parent, "lib/app"));
                }
                dirs.add(new File(exeDir, "lib/app"));
            }
        }
        try {
            CodeSource cs = SocialSdkBackend.class.getProtectionDomain().getCodeSource();
            if (cs != null && cs.getLocation() != null) {
                URI uri = cs.getLocation().toURI();
                if ("file".equalsIgnoreCase(uri.getScheme())) {
                    File loc = new File(uri);
                    File base = loc.isDirectory() ? loc : loc.getParentFile();
                    if (base != null) {
                        dirs.add(base);
                        if (base.getParentFile() != null) dirs.add(base.getParentFile());
                    }
                }
            }
        } catch (Throwable ignored) {
        }
        String userDir = System.getProperty("user.dir", ".");
        dirs.add(new File(userDir));
        dirs.add(new File(userDir, "desktop/build/discord-natives"));
        dirs.add(new File(userDir, "build/discord-natives"));
        return dirs;
    }

    @Override
    public String name() {
        return "Discord Social SDK";
    }

    @Override
    public boolean start(long appId, String launchCommand) {
        if (appId <= 0 || !ensureLoaded()) return false;
        try {
            String savedRefresh = discordVault.read();
            restoringSession = savedRefresh != null && !savedRefresh.isBlank();
            active = nativeInit(appId, launchCommand == null ? "" : launchCommand,
                    restoringSession ? savedRefresh : "");
            return active;
        } catch (Throwable t) {
            System.err.println("[DiscordSDK] nativeInit failed: " + t);
            active = false;
            return false;
        }
    }

    public boolean restoringSession() { return restoringSession; }

    @Override
    public void updatePresence(PresenceSnapshot s) {
        if (!active || s == null) return;
        try {
            nativeUpdatePresence(
                    s.details,
                    s.state,
                    s.startEpochMs,
                    s.largeImage,
                    s.largeText,
                    s.smallImage,
                    s.smallText,
                    s.partyId,
                    s.partySize,
                    s.partyMax,
                    s.partyPublic,
                    s.joinSecret
            );
        } catch (Throwable ignored) {
        }
    }

    @Override
    public void clearPresence() {
        if (!active) return;
        try {
            nativeClearPresence();
        } catch (Throwable ignored) {
        }
    }

    @Override
    public void tick() {
        if (!active) return;
        try {
            nativeRunCallbacks();
            // Refresh-token rotation invalidates the previous secret. Save each
            // successful rotation immediately; never write access tokens to disk.
            String refreshed = nativeTakeRefreshToken();
            if (refreshed != null && !refreshed.isBlank()) {
                try {
                    discordVault.save(refreshed);
                    secureSaveFailed = false;
                } catch (RuntimeException error) {
                    secureSaveFailed = true;
                    System.err.println("[DiscordSDK] Secure credential storage unavailable (" +
                            error.getClass().getSimpleName() + ")");
                }
            }
        } catch (Throwable ignored) {
        }
    }

    @Override
    public String pollJoinSecret() {
        if (!active) return null;
        try {
            return nativePollJoinSecret();
        } catch (Throwable ignored) {
            return null;
        }
    }

    @Override
    public boolean authorize() {
        if (!active) return false;
        try { return nativeAuthorize(); } catch (Throwable ignored) { return false; }
    }

    @Override
    public List<SocialFriend> friends() {
        if (!active) return Collections.emptyList();
        try {
            String[] records = nativeGetFriends();
            if (records == null) return Collections.emptyList();
            ArrayList<SocialFriend> parsed = new ArrayList<>();
            for (String record : records) {
                String[] fields = record.split("\\t", -1);
                if (fields.length < 4 || !fields[0].matches("[0-9]{1,20}")) continue;
                String status = switch (fields[2]) {
                    case "0" -> "Online";
                    case "3" -> "Away";
                    case "4" -> "Do not disturb";
                    case "6" -> "Streaming";
                    default -> "Offline";
                };
                parsed.add(new SocialFriend(fields[0], fields[1], status, fields[3]));
            }
            parsed.sort(Comparator.comparing((SocialFriend f) -> f.status.equals("Offline"))
                    .thenComparing(f -> f.name, String.CASE_INSENSITIVE_ORDER));
            return Collections.unmodifiableList(parsed);
        } catch (Throwable t) { return Collections.emptyList(); }
    }

    @Override
    public String socialStatus() {
        if (!active) return "Discord SDK inactive";
        if (secureSaveFailed) return "Discord connected, but encrypted session storage failed";
        try { return nativeSocialStatus(); } catch (Throwable ignored) { return "Discord unavailable"; }
    }

    @Override
    public boolean invite(String id) {
        if (!active || id == null || !id.matches("[0-9]{1,20}")) return false;
        try { return nativeSendActivityInvite(id); } catch (Throwable ignored) { return false; }
    }

    @Override
    public String pollInviteResult() {
        if (!active) return null;
        try { return nativePollInviteResult(); } catch (Throwable ignored) { return null; }
    }

    @Override
    public void shutdown() {
        if (!active) return;
        active = false;
        try {
            nativeShutdown();
        } catch (Throwable ignored) {
        }
    }

    private static native boolean nativeInit(long appId, String launchCommand, String storedRefresh);
    private static native boolean nativeAuthorize();
    private static native String nativeSocialStatus();
    private static native String[] nativeGetFriends();
    private static native boolean nativeSendActivityInvite(String userId);
    private static native String nativePollInviteResult();

    private static native void nativeUpdatePresence(
            String details,
            String state,
            long startEpochMs,
            String largeImage,
            String largeText,
            String smallImage,
            String smallText,
            String partyId,
            int partySize,
            int partyMax,
            boolean partyPublic,
            String joinSecret);

    private static native void nativeClearPresence();

    private static native void nativeRunCallbacks();
    private static native String nativeTakeRefreshToken();

    private static native String nativePollJoinSecret();

    private static native void nativeShutdown();
}
