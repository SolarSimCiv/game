package net.notaglitch.SolarSim;

import java.io.IOException;
import java.net.URI;
import java.util.List;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.TimeUnit;

/** Backend-agnostic, non-blocking Not a Glitch social state machine. */
public final class NagController {
    public interface CredentialStore {
        String read();
        void save(String refreshToken);
        void clear();
    }
    public interface Launcher {
        boolean open(String url);
        void onNotice(String text);
    }
    public interface InvitationHandler {
        void onAcceptedSession(String sessionId);
    }

    interface Api {
        NagApi.Tokens refresh(String refreshToken) throws IOException;
        NagSocial.Snapshot snapshot(String accessToken) throws IOException;
        void connect(String accessToken, String platform, String installationId, String version) throws IOException;
        void heartbeat(String accessToken, String instanceId, String rpcStatus) throws IOException;
        void clearPresence(String accessToken, String instanceId) throws IOException;
    }

    private static final Api DEFAULT_API = new Api() {
        @Override public NagApi.Tokens refresh(String refreshToken) throws IOException {
            return NagApi.refresh(refreshToken);
        }
        @Override public NagSocial.Snapshot snapshot(String accessToken) throws IOException {
            return NagApi.snapshot(accessToken);
        }
        @Override public void connect(String accessToken, String platform, String installationId, String version) throws IOException {
            NagApi.connect(accessToken, platform, installationId, version);
        }
        @Override public void heartbeat(String accessToken, String instanceId, String rpcStatus) throws IOException {
            NagApi.heartbeat(accessToken, instanceId, rpcStatus);
        }
        @Override public void clearPresence(String accessToken, String instanceId) throws IOException {
            NagApi.clearPresence(accessToken, instanceId);
        }
    };

    private static final class SessionExpiredException extends IOException {
        final String failedCredential;
        SessionExpiredException(String failedCredential, IOException cause) {
            super(cause.getMessage(), cause);
            this.failedCredential = failedCredential;
        }
    }

    private final CredentialStore store;
    private final Launcher launcher;
    private final InvitationHandler handler;
    private final Api api;
    private final ScheduledExecutorService io;
    private volatile NagSocial.Snapshot snapshot = NagSocial.Snapshot.signedOut("Sign in to Not a Glitch");
    private volatile NagApi.Authorization pending;
    private volatile String access;
    private volatile long expiresAt;
    private volatile boolean closed;
    private volatile List<SocialFriend> results = java.util.Collections.emptyList();
    private long lastPoll;
    private final String presenceInstanceId = java.util.UUID.randomUUID().toString();
    private volatile String rpcStatus = "Main Menu";
    private final String platform, installationId, version;

    public NagController(CredentialStore store, Launcher launcher, InvitationHandler handler,
                         String platform, String installationId, String version) {
        this(store, launcher, handler, platform, installationId, version, DEFAULT_API,
                Executors.newSingleThreadScheduledExecutor(r -> {
                    Thread thread = new Thread(r, "solarsim-nag-api");
                    thread.setDaemon(true);
                    return thread;
                }));
    }

    NagController(CredentialStore store, Launcher launcher, InvitationHandler handler,
                  String platform, String installationId, String version,
                  Api api, ScheduledExecutorService io) {
        this.store = store; this.launcher = launcher; this.handler = handler;
        this.platform = platform; this.installationId = installationId; this.version = version;
        this.api = api != null ? api : DEFAULT_API;
        this.io = io;
        if (this.io != null) {
            this.io.execute(() -> {
                String stored = store.read();
                if (stored != null && !stored.isBlank()) {
                    restoreSession();
                }
            });
            // Keep short-lived access credentials refreshed even when the profile drawer is closed.
            // All HTTP traffic remains on the account IO executor, never the render thread.
            this.io.scheduleWithFixedDelay(() -> { if (!closed) sync(); }, 15, 15, TimeUnit.SECONDS);
            this.io.scheduleWithFixedDelay(() -> {
                if (closed || access == null) return;
                try { this.api.heartbeat(token(), presenceInstanceId, rpcStatus); }
                catch (IOException ignored) { /* Lease expires if Accounts is unreachable. */ }
            }, 1, 25, TimeUnit.SECONDS);
        }
    }

    public NagSocial.Snapshot snapshot() { return snapshot; }
    /** Short-lived token for the encrypted challenge handshake; never expose the refresh token. */
    public String activeAccessToken() {
        String token = access;
        return !closed && snapshot.profile.signedIn() &&
                expiresAt > System.currentTimeMillis() + 30_000 ? token : null;
    }
    public List<SocialFriend> results() { return results; }

    /** Called from the game thread; the network IO executor reads this volatile text. */
    public void setPresenceStatus(String value) {
        if (value == null || value.isBlank()) { rpcStatus = "Main Menu"; return; }
        String cleaned = value.replaceAll("[\\p{Cntrl}]", " ").trim();
        rpcStatus = cleaned.isEmpty() ? "Main Menu" : cleaned.substring(0, Math.min(128, cleaned.length()));
    }

    /** Launches the public-client PKCE flow. Redirect URI must be registered on Accounts. */
    public boolean signIn() { return signIn(NagApi.CALLBACK); }

    /** A Windows instance supplies its active localhost listener; Android uses the private URI. */
    public boolean signIn(String redirectUri) {
        if (closed || !NagApi.permittedRedirect(redirectUri)) return false;
        NagApi.Authorization auth = NagApi.authorize(redirectUri);
        pending = auth;
        snapshot = NagSocial.Snapshot.signedOut("Waiting for browser approval");
        if (!launcher.open(auth.url)) {
            pending = null;
            snapshot = NagSocial.Snapshot.signedOut("Could not open system browser");
            return false;
        }
        return true;
    }

    public boolean callback(String callbackUrl) {
        if (closed || callbackUrl == null || callbackUrl.length() > 1024) return false;
        NagApi.Authorization auth = pending;
        if (auth == null) return false;
        URI uri;
        try { uri = URI.create(callbackUrl); } catch (IllegalArgumentException ignored) { return false; }
        URI expected = URI.create(auth.redirectUri);
        if (!expected.getScheme().equals(uri.getScheme())
                || !java.util.Objects.equals(expected.getRawAuthority(), uri.getRawAuthority())
                || !java.util.Objects.equals(expected.getRawPath(), uri.getRawPath())
                || uri.getRawFragment() != null)
            return false;
        java.util.Map<String, String> params = new java.util.HashMap<>();
        if (uri.getRawQuery() == null) return false;
        for (String pair : uri.getRawQuery().split("&")) {
            String[] parts = pair.split("=", 2);
            if (parts.length == 2) try {
                params.put(java.net.URLDecoder.decode(parts[0], java.nio.charset.StandardCharsets.UTF_8),
                           java.net.URLDecoder.decode(parts[1], java.nio.charset.StandardCharsets.UTF_8));
            } catch (IllegalArgumentException ignored) { return false; }
        }
        if (!auth.state.equals(params.get("state"))) return false;
        pending = null; // one-time transaction
        if (params.containsKey("error")) {
            snapshot = NagSocial.Snapshot.signedOut("Sign-in was cancelled or declined");
            return true;
        }
        String code = params.get("code");
        if (code == null || code.isEmpty()) {
            snapshot = NagSocial.Snapshot.signedOut("Authorization did not provide a code; try again");
            return true;
        }
        snapshot = NagSocial.Snapshot.signedOut("Completing account sign-in");
        io.execute(() -> {
            NagApi.Tokens tokens;
            try {
                tokens = NagApi.exchange(code, auth.redirectUri, auth.verifier);
            } catch (IOException e) {
                // Name the failed phase without logging codes, tokens, URLs or PKCE verifiers.
                String detail = e instanceof NagApi.ApiException apiError
                        ? " (Accounts HTTP " + apiError.code + ")"
                        : e instanceof javax.net.ssl.SSLException ? " (HTTPS/TLS unavailable)"
                        : e instanceof java.net.UnknownHostException ? " (DNS unavailable)"
                        : e instanceof java.net.SocketTimeoutException ? " (Accounts timed out)"
                        : " (Accounts connection failed)";
                snapshot = NagSocial.Snapshot.signedOut("Not a Glitch sign-in failed" + detail);
                launcher.onNotice("Not a Glitch sign-in failed" + detail);
                return;
            }
            try {
                publish(tokens);
            } catch (RuntimeException error) {
                snapshot = NagSocial.Snapshot.signedOut(
                        "Not a Glitch sign-in failed (Windows encrypted storage)");
                launcher.onNotice("Not a Glitch secure token storage failed");
                return;
            }
            launcher.onNotice("Signed in to Not a Glitch");
            // Optional social registration must never undo an already-redeemed OAuth login.
            try {
                api.connect(tokens.access, platform, installationId, version);
                refreshData();
            } catch (IOException e) {
                snapshot = new NagSocial.Snapshot(tokens.profile,
                        "Signed in; social sync temporarily unavailable",
                        java.util.Collections.emptyList(), java.util.Collections.emptyList(), 0);
            }
        });
        return true;
    }

    private void publish(NagApi.Tokens token) {
        if (closed) return;
        store.save(token.refresh); // replace rotated refresh token before further requests
        access = token.access;
        expiresAt = token.expiresAt;
        snapshot = new NagSocial.Snapshot(token.profile, "Connected to Not a Glitch",
                java.util.Collections.emptyList(), java.util.Collections.emptyList(), 0);
    }

    private String token() throws IOException {
        return token(false);
    }

    private String token(boolean forceRefresh) throws IOException {
        if (!forceRefresh && access != null && expiresAt > System.currentTimeMillis() + 60000) return access;
        String credential = store.read();
        if (credential == null || credential.isEmpty()) throw new IOException("Not signed in");
        NagApi.Tokens refreshed;
        try {
            refreshed = api.refresh(credential);
        } catch (NagApi.ApiException e) {
            if (e.code != 400 && e.code != 401) throw e;
            String latest = store.read();
            if (latest != null && !latest.isEmpty() && !latest.equals(credential)) {
                credential = latest;
                try {
                    refreshed = api.refresh(credential);
                } catch (NagApi.ApiException retryErr) {
                    if (retryErr.code == 400 || retryErr.code == 401) {
                        throw new SessionExpiredException(credential, retryErr);
                    }
                    throw retryErr;
                }
            } else {
                throw new SessionExpiredException(credential, e);
            }
        }
        publish(refreshed);
        return refreshed.access;
    }

    private void restoreSession() {
        if (closed) return;
        try {
            String authorized = token();
            try { api.connect(authorized, platform, installationId, version); }
            catch (IOException ignored) { }
            try { api.heartbeat(authorized, presenceInstanceId, rpcStatus); }
            catch (IOException ignored) { }
            refreshData();
        } catch (IOException error) {
            sync();
        }
    }

    void syncNow() {
        sync();
    }

    void seedAccessForTest(String accessToken, long expiresAtMs, NagSocial.Profile profile) {
        this.access = accessToken;
        this.expiresAt = expiresAtMs;
        this.snapshot = new NagSocial.Snapshot(profile, "Connected to Not a Glitch",
                java.util.Collections.emptyList(), java.util.Collections.emptyList(), 0);
    }

    private void sync() {
        if (closed || (access == null && store.read() == null)) return;
        try { refreshData(); }
        catch (SessionExpiredException error) {
            boolean wasSignedIn = snapshot.profile.signedIn();
            access = null;
            expiresAt = 0;
            String currentStored = store.read();
            if (error.failedCredential != null && error.failedCredential.equals(currentStored)) {
                store.clear();
            }
            snapshot = NagSocial.Snapshot.signedOut("Session expired; sign in again");
            if (wasSignedIn) {
                launcher.onNotice("Not a Glitch session expired — sign in again");
            }
        }
        catch (IOException error) {
            NagSocial.Snapshot old = snapshot;
            snapshot = new NagSocial.Snapshot(old.profile, "Account connection unavailable",
                    old.friends, old.invites, old.incoming);
        }
    }

    private void refreshData() throws IOException {
        boolean usedCached = access != null && expiresAt > System.currentTimeMillis() + 60000;
        NagSocial.Snapshot loaded;
        try {
            loaded = api.snapshot(token(false));
        } catch (NagApi.ApiException e) {
            if (e.code != 401 || !usedCached) throw e;
            loaded = api.snapshot(token(true));
        }
        if (!closed) snapshot = loaded;
    }

    /** Safe for the title HUD's render loop: network work always happens on the IO thread. */
    public void poll() {
        if (closed || (!snapshot.profile.signedIn() && access == null)) return;
        long now = System.currentTimeMillis();
        if (now - lastPoll < 15000) return;
        lastPoll = now;
        io.execute(this::sync);
    }

    public void signOut() {
        if (closed) return;
        pending = null;
        io.execute(() -> {
            try {
                String authorized = token();
                try { api.clearPresence(authorized, presenceInstanceId); }
                catch (IOException ignored) { }
                NagApi.request("POST", "/api/mobile/disconnect", authorized, new org.json.JSONObject());
            } catch (IOException ignored) { }
            store.clear();
            access = null;
            expiresAt = 0;
            snapshot = NagSocial.Snapshot.signedOut("Signed out");
            results = java.util.Collections.emptyList();
            launcher.onNotice("Signed out of Not a Glitch");
        });
    }

    private interface Action { void execute(String access) throws IOException; }
    private void action(Action action) {
        if (closed) return;
        io.execute(() -> {
            try {
                action.execute(token());
                refreshData();
            } catch (Exception e) { launcher.onNotice("Not a Glitch action failed"); }
        });
    }
    public void find(String name) {
        if (closed) return;
        io.execute(() -> {
            try {
                results = java.util.List.copyOf(NagApi.search(token(), name));
                launcher.onNotice("Search: " + results.size() + " matching users");
            } catch (IOException e) { results = java.util.Collections.emptyList(); launcher.onNotice(e.getMessage()); }
        });
    }
    public void friendRequest(String username) {
        action(token -> { NagApi.requestFriend(token, username); launcher.onNotice("Friend request sent"); });
    }
    public void acceptFriend(String id) {
        action(token -> { NagApi.friendAction(token, id, "accept"); launcher.onNotice("Friend request accepted"); });
    }
    public void inviteFriend(String userId, String sessionId) {
        action(token -> { NagApi.createInvite(token, userId, sessionId); launcher.onNotice("NAG invitation sent"); });
    }
    public void acceptInvitation(String id) {
        action(token -> {
            org.json.JSONObject response = NagApi.acceptInvite(token, id, true);
            String sessionId = response.optString("sessionId", "");
            if (!NagApi.validSession(sessionId)) throw new IOException("Unsupported lobby session identifier");
            handler.onAcceptedSession(sessionId);
        });
    }
    public void declineInvitation(String id) {
        action(token -> { NagApi.acceptInvite(token, id, false); launcher.onNotice("Invitation declined"); });
    }
    public void discordShare(String sessionId) {
        action(token -> {
            org.json.JSONObject response = NagApi.createDiscordShare(token, sessionId);
            String url = response.optString("url", "");
            if (!url.startsWith("https://solarsim.fun/invite.html#"))
                throw new IOException("Invalid Discord share link");
            launcher.onNotice("Discord share link created (manual delivery)");
            if (!launcher.open(url)) launcher.onNotice("Could not open Discord share link");
        });
    }
    public void close() {
        if (closed) return;
        String authorized = activeAccessToken();
        closed = true;
        pending = null;
        if (io != null) {
            if (authorized != null) io.execute(() -> {
                try { api.clearPresence(authorized, presenceInstanceId); }
                catch (IOException ignored) { }
            });
            io.shutdown();
        }
    }
}
