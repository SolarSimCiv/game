package net.notaglitch.SolarSim;

import org.json.JSONArray;
import org.json.JSONObject;
import org.json.JSONException;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.SecureRandom;
import java.util.ArrayList;
import java.util.Base64;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * SolarSim public-client OAuth + Accounts API transport.
 *
 * No client secret, Discord tokens, auth cookies, or user passwords are handled here.
 * Callers must keep the rotating refresh token in OS-protected storage.
 */
public final class NagApi {
    public static final String ORIGIN = "https://accounts.notaglitch.net";
    public static final String CLIENT = "solarsim-mobile";
    public static final String CALLBACK = "net.notaglitch.solarsim:/oauth/callback";
    private static final SecureRandom RNG = new SecureRandom();

    public static final class Authorization {
        public final String url, state, verifier, redirectUri;
        private Authorization(String url, String state, String verifier, String redirectUri) {
            this.url = url; this.state = state; this.verifier = verifier; this.redirectUri = redirectUri;
        }
    }

    public static final class Tokens {
        public final String access, refresh;
        public final long expiresAt;
        public final NagSocial.Profile profile;
        Tokens(String access, String refresh, long expiresAt, NagSocial.Profile profile) {
            this.access = access; this.refresh = refresh; this.expiresAt = expiresAt; this.profile = profile;
        }
    }

    private NagApi() { }

    static JSONObject json(String... items) throws IOException {
        if ((items.length & 1) != 0) throw new IOException("Unpaired field");
        JSONObject value = new JSONObject();
        try {
            for (int n = 0; n < items.length; n += 2) value.put(items[n], items[n+1]);
            return value;
        } catch (JSONException ex) { throw new IOException("Cannot encode API request", ex); }
    }

    private static String random(int bytes) {
        byte[] buffer = new byte[bytes]; RNG.nextBytes(buffer);
        return Base64.getUrlEncoder().withoutPadding().encodeToString(buffer);
    }

    /** Only the Android private URI or a local Windows listener within our reserved port range. */
    static boolean permittedRedirect(String redirectUri) {
        if (CALLBACK.equals(redirectUri)) return true;
        if (redirectUri == null) return false;
        try {
            java.net.URI uri = java.net.URI.create(redirectUri);
            int first = Integer.getInteger("solarsim.nag.callback.port", 47695);
            return "http".equals(uri.getScheme())
                    && "127.0.0.1".equals(uri.getHost())
                    && uri.getPort() >= first && uri.getPort() <= Math.min(65520, first + 15)
                    && "/oauth/callback".equals(uri.getRawPath())
                    && uri.getRawQuery() == null && uri.getRawFragment() == null
                    && uri.getRawUserInfo() == null;
        } catch (IllegalArgumentException ignored) { return false; }
    }

    public static Authorization authorize(String redirectUri) {
        if (!permittedRedirect(redirectUri)) throw new IllegalArgumentException("Unrecognized OAuth redirect");
        String state = random(32), verifier = random(64);
        try {
            byte[] digest = MessageDigest.getInstance("SHA-256").digest(verifier.getBytes(StandardCharsets.US_ASCII));
            String challenge = Base64.getUrlEncoder().withoutPadding().encodeToString(digest);
            String url = ORIGIN + "/auth/mobile/start?response_type=code&client_id=" + CLIENT
                    + "&redirect_uri=" + enc(redirectUri)
                    + "&code_challenge=" + enc(challenge) + "&code_challenge_method=S256"
                    + "&state=" + enc(state);
            return new Authorization(url, state, verifier, redirectUri);
        } catch (Exception exception) { throw new IllegalStateException("PKCE S256 unavailable", exception); }
    }

    public static Tokens exchange(String code, String redirectUri, String verifier) throws IOException {
        if (code == null || code.length() > 256 || !permittedRedirect(redirectUri) ||
                verifier == null || verifier.length() < 43) throw new IOException("Invalid OAuth callback");
        JSONObject payload = json("grant_type", "authorization_code", "client_id", CLIENT,
                "code", code, "redirect_uri", redirectUri, "code_verifier", verifier);
        return parseTokens(request("POST", "/api/mobile/token", null, payload));
    }

    public static Tokens refresh(String refreshToken) throws IOException {
        if (refreshToken == null || refreshToken.length() < 43) throw new IOException("Missing refresh token");
        JSONObject payload = json("grant_type", "refresh_token", "client_id", CLIENT,
                "refresh_token", refreshToken);
        return parseTokens(request("POST", "/api/mobile/token", null, payload));
    }

    static Tokens parseTokens(JSONObject payload) throws IOException {
        String access = payload.optString("access_token", "");
        String refresh = payload.optString("refresh_token", "");
        if (access.length() < 43 || refresh.length() < 43)
            throw new IOException("Invalid OAuth response");
        long lifetime = Math.max(30, Math.min(900, payload.optLong("expires_in", 900)));
        return new Tokens(access, refresh, System.currentTimeMillis() + lifetime * 1000L,
                profile(payload.optJSONObject("user")));
    }

    public static JSONObject connect(String access, String platform, String installId,
                                     String version) throws IOException {
        JSONObject payload = json("platform", platform, "installation_id", installId,
                "app_version", version);
        return request("POST", "/api/mobile/connect", access, payload);
    }

    /** A device-local, short-lived game-presence lease; activity is validated by Accounts. */
    public static void heartbeat(String access, String instanceId, String rpcStatus) throws IOException {
        if (instanceId == null || !instanceId.matches("[A-Za-z0-9_-]{8,64}"))
            throw new IOException("Invalid presence instance");
        String text = rpcStatus == null || rpcStatus.isBlank() ? "Main Menu" : rpcStatus.trim();
        if (text.length() > 128) text = text.substring(0, 128);
        request("POST", "/api/social/friends/presence", access,
                json("instanceId", instanceId, "rpcStatus", text));
    }

    public static void clearPresence(String access, String instanceId) throws IOException {
        if (instanceId == null || !instanceId.matches("[A-Za-z0-9_-]{8,64}")) return;
        request("DELETE", "/api/social/friends/presence", access,
                json("instanceId", instanceId));
    }

    public static NagSocial.Profile userInfo(String access) throws IOException {
        return profile(request("GET", "/oauth/userinfo", access, null));
    }

    public static NagSocial.Snapshot snapshot(String access) throws IOException {
        JSONObject response = request("GET", "/api/social/friends", access, null);
        List<NagSocial.Relationship> friends = new ArrayList<>();
        JSONArray list = response.optJSONArray("friends");
        if (list != null) for (int index = 0; index < list.length(); index++) {
            JSONObject record = list.optJSONObject(index);
            if (record == null) continue;
            JSONObject user = record.optJSONObject("user");
            if (user == null) continue;
            String state = record.optString("status", "none");
            String name = user.optString("username", "Unknown user");
            String id = user.optString("id", "");
            if (!id.matches("[0-9a-f]{32}")) continue;
            String shownStatus = state;
            if ("accepted".equals(state)) {
                JSONObject presence = record.optJSONObject("presence");
                String mode = presence == null ? "offline" : presence.optString("state", "offline");
                if ("online playing SolarSim".equals(mode)) {
                    String rpc = presence.optString("rpcStatus", "Main Menu");
                    shownStatus = "online playing SolarSim - " + (rpc.isBlank() ? "Main Menu" : rpc);
                } else if ("online on the web".equals(mode)) {
                    shownStatus = "online on the web";
                } else {
                    shownStatus = "offline";
                }
            }
            friends.add(new NagSocial.Relationship(new SocialFriend(id, name, shownStatus,
                    user.optString("avatarUrl", "")), state));
        }
        List<NagSocial.Invitation> invites = new ArrayList<>();
        JSONObject inviteResponse = request("GET", "/api/social/invites", access, null);
        JSONArray entries = inviteResponse.optJSONArray("invites");
        if (entries != null) for (int index = 0; index < entries.length(); index++) {
            JSONObject v = entries.optJSONObject(index);
            if (v == null) continue;
            JSONObject sender = v.optJSONObject("sender"), recipient = v.optJSONObject("recipient");
            invites.add(new NagSocial.Invitation(v.optString("id", ""),
                    v.optString("kind", ""), v.optString("status", ""),
                    sender == null ? "" : sender.optString("id", ""),
                    recipient == null ? "" : recipient.optString("id", ""),
                    v.optString("sessionId", ""), v.optLong("expiresAt", 0L)));
        }
        int incoming = 0;
        for (NagSocial.Invitation invitation : invites) {
            if ("direct".equals(invitation.kind) && "pending".equals(invitation.status)
                    && !invitation.senderId.equals(response.optJSONObject("user") == null ? "" :
                        response.optJSONObject("user").optString("id", ""))) incoming++;
        }
        return new NagSocial.Snapshot(profile(response.optJSONObject("user")),
                "Connected to Not a Glitch", friends, invites, incoming);
    }

    public static List<SocialFriend> search(String access, String query) throws IOException {
        if (query == null || !query.trim().matches("[A-Za-z0-9_.-]{2,20}"))
            throw new IOException("Search for 2–20 username characters");
        JSONObject result = request("GET", "/api/social/friends/search?q=" + enc(query.trim()), access, null);
        List<SocialFriend> users = new ArrayList<>();
        JSONArray arr = result.optJSONArray("users");
        if (arr != null) for (int i = 0; i < arr.length(); i++) {
            JSONObject user = arr.optJSONObject(i);
            if (user == null) continue;
            users.add(new SocialFriend(user.optString("id", ""), user.optString("username", ""),
                    user.optString("status", "none"), user.optString("avatarUrl", "")));
        }
        return users;
    }

    public static JSONObject requestFriend(String access, String username) throws IOException {
        if (username == null || !username.matches("[A-Za-z0-9_.-]{3,20}"))
            throw new IOException("Invalid username");
        return request("POST", "/api/social/friends/request", access,
                json("username", username));
    }

    public static JSONObject friendAction(String access, String id, String action) throws IOException {
        if (id == null || !id.matches("[0-9a-f]{32}")) throw new IOException("Invalid account ID");
        if (!"accept".equals(action) && !"block".equals(action))
            throw new IOException("Invalid action");
        return request("POST", "/api/social/friends/" + id + "/" + action, access, new JSONObject());
    }

    public static JSONObject createInvite(String access, String recipient, String sessionId) throws IOException {
        if (recipient == null || !recipient.matches("[0-9a-f]{32}") || !validSession(sessionId))
            throw new IOException("Invalid invitation");
        return request("POST", "/api/social/invites", access,
                json("userId", recipient, "sessionId", sessionId));
    }

    public static JSONObject createDiscordShare(String access, String sessionId) throws IOException {
        if (!validSession(sessionId)) throw new IOException("Invalid session ID");
        return request("POST", "/api/social/invites/discord", access,
                json("sessionId", sessionId));
    }

    public static JSONObject acceptInvite(String access, String inviteId, boolean accept) throws IOException {
        if (inviteId == null || !inviteId.matches("[0-9a-f]{32}")) throw new IOException("Invalid invite ID");
        return request("POST", "/api/social/invites/" + inviteId + (accept ? "/accept" : "/decline"),
                access, new JSONObject());
    }

    public static boolean validSession(String sessionId) {
        return sessionId != null && sessionId.length() >= 1 && sessionId.length() <= 128
                && sessionId.matches("[A-Za-z0-9_.:-]+");
    }

    public static NagSocial.Profile profile(JSONObject object) {
        return new NagSocial.Profile(object == null ? "" : object.optString("sub", object.optString("id", "")),
                object == null ? "" : object.optString("username", ""),
                object == null ? "" : object.optString("avatarUrl", ""));
    }

    /** Account-wide messages: exact NAG username lookup, no per-galaxy directory. */
    public static JSONObject messageUserByName(String access,String username) throws IOException {
        if(username==null || !username.matches("[A-Za-z0-9_.-]{3,20}"))
            throw new IOException("Invalid account username");
        return request("GET","/api/social/messages/users?q="+enc(username).replace(".","%2E"),
                access,null);
    }

    public static JSONObject request(String method, String path, String access, JSONObject payload) throws IOException {
        if (!path.startsWith("/") || path.startsWith("//") || path.contains(".."))
            throw new IOException("Invalid API route");
        HttpURLConnection connection = (HttpURLConnection) new URL(ORIGIN + path).openConnection();
        connection.setConnectTimeout(8000);
        connection.setReadTimeout(10000);
        connection.setInstanceFollowRedirects(false);
        connection.setRequestMethod(method);
        connection.setRequestProperty("Accept", "application/json");
        connection.setRequestProperty("Cache-Control", "no-store");
        if (access != null && !access.isEmpty()) connection.setRequestProperty("Authorization", "Bearer " + access);
        if (payload != null) {
            connection.setDoOutput(true);
            connection.setRequestProperty("Content-Type", "application/json; charset=utf-8");
            byte[] bytes = payload.toString().getBytes(StandardCharsets.UTF_8);
            if (bytes.length > 65536) throw new IOException("Request too large");
            try (OutputStream stream = connection.getOutputStream()) { stream.write(bytes); }
        }
        try {
            int code = connection.getResponseCode();
            if (code < 200 || code >= 300) throw new ApiException(code);
            try (InputStream stream = connection.getInputStream()) {
                byte[] bytes = readLimited(stream, 1048576);
                if (bytes.length == 0) return new JSONObject();
                try { return new JSONObject(new String(bytes, StandardCharsets.UTF_8)); }
                catch (JSONException ex) { throw new IOException("Invalid JSON response", ex); }
            }
        } finally { connection.disconnect(); }
    }

    private static byte[] readLimited(InputStream stream, int max) throws IOException {
        java.io.ByteArrayOutputStream out = new java.io.ByteArrayOutputStream();
        byte[] buf = new byte[8192]; int n;
        while ((n = stream.read(buf)) != -1) {
            if (out.size() + n > max) throw new IOException("API response too large");
            out.write(buf, 0, n);
        }
        return out.toByteArray();
    }

    private static String enc(String value) {
        try { return URLEncoder.encode(value, "UTF-8"); } catch (java.io.UnsupportedEncodingException impossible) { throw new AssertionError(impossible); }
    }

    public static final class ApiException extends IOException {
        public final int code;
        ApiException(int code) { super("Not a Glitch API returned HTTP " + code); this.code = code; }
    }
}
