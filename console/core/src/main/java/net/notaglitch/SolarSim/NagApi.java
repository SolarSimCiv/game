package net.notaglitch.SolarSim;

import java.io.IOException;
import java.util.ArrayList;
import java.util.List;
import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

/**
 * Console Not a Glitch API helpers (https://accounts.notaglitch.net).
 * Uses RFC 8628-style Device Authorization Grant (/api/device/code, /api/device/token, /link)
 * over the non-blocking native HAL HTTP pool (ConsoleNative.httpRequest).
 */
final class NagApi {
    static final String ORIGIN = "https://accounts.notaglitch.net";
    static final String CLIENT = "solarsim-mobile";
    static final String CALLBACK = "net.notaglitch.solarsim:/oauth/callback";
    static final String DEVICE_GRANT = "urn:ietf:params:oauth:grant-type:device_code";
    static final String LINK_DISPLAY_URL = "accounts.notaglitch.net/link";

    static final class Tokens {
        final String access, refresh;
        final long expiresAt;
        final NagSocial.Profile profile;
        Tokens(String access, String refresh, long expiresAt, NagSocial.Profile profile) {
            this.access = access;
            this.refresh = refresh;
            this.expiresAt = expiresAt;
            this.profile = profile;
        }
    }

    private NagApi() {}

    static JSONObject json(String... items) {
        JSONObject value = new JSONObject();
        try {
            for (int n = 0; n + 1 < items.length; n += 2) {
                value.put(items[n], items[n + 1]);
            }
        } catch (JSONException ignored) {}
        return value;
    }

    static Tokens parseTokens(JSONObject payload) throws IOException {
        if (payload == null) throw new IOException("Empty OAuth response");
        String access = payload.optString("access_token", "");
        String refresh = payload.optString("refresh_token", "");
        if (access.length() < 43 || refresh.length() < 43) {
            throw new IOException("Invalid OAuth response");
        }
        long lifetime = Math.max(30, Math.min(900, payload.optLong("expires_in", 900)));
        return new Tokens(access, refresh, System.currentTimeMillis() + lifetime * 1000L,
                profile(payload.optJSONObject("user")));
    }

    static NagSocial.Profile profile(JSONObject object) {
        return new NagSocial.Profile(
                object == null ? "" : object.optString("sub", object.optString("id", "")),
                object == null ? "" : object.optString("username", ""),
                object == null ? "" : object.optString("avatarUrl", ""));
    }

    static List<NagSocial.Relationship> parseFriends(JSONObject response) {
        List<NagSocial.Relationship> friends = new ArrayList<>();
        if (response == null) return friends;
        JSONArray list = response.optJSONArray("friends");
        if (list == null) return friends;
        for (int i = 0; i < list.length(); i++) {
            JSONObject record = list.optJSONObject(i);
            if (record == null) continue;
            JSONObject user = record.optJSONObject("user");
            if (user == null) continue;
            String state = record.optString("status", "none");
            String name = user.optString("username", "Unknown user");
            String id = user.optString("id", "");
            if (id.length() != 32) continue;
            String shownStatus = state;
            if ("accepted".equals(state)) {
                JSONObject presence = record.optJSONObject("presence");
                String mode = presence == null ? "offline" : presence.optString("state", "offline");
                if ("online playing SolarSim".equals(mode)) {
                    String rpc = presence.optString("rpcStatus", "Main Menu");
                    shownStatus = "online playing SolarSim - " + (rpc.isEmpty() ? "Main Menu" : rpc);
                } else if ("online on the web".equals(mode)) {
                    shownStatus = "online on the web";
                } else {
                    shownStatus = "offline";
                }
            }
            friends.add(new NagSocial.Relationship(
                    new SocialFriend(id, name, shownStatus, user.optString("avatarUrl", "")), state));
        }
        return friends;
    }

    static List<NagSocial.Invitation> parseInvites(JSONObject inviteResponse) {
        List<NagSocial.Invitation> invites = new ArrayList<>();
        if (inviteResponse == null) return invites;
        JSONArray entries = inviteResponse.optJSONArray("invites");
        if (entries == null) return invites;
        for (int i = 0; i < entries.length(); i++) {
            JSONObject v = entries.optJSONObject(i);
            if (v == null) continue;
            JSONObject sender = v.optJSONObject("sender");
            JSONObject recipient = v.optJSONObject("recipient");
            invites.add(new NagSocial.Invitation(
                    v.optString("id", ""),
                    v.optString("kind", ""),
                    v.optString("status", ""),
                    sender == null ? "" : sender.optString("id", ""),
                    recipient == null ? "" : recipient.optString("id", ""),
                    v.optString("sessionId", ""),
                    v.optLong("expiresAt", 0L)));
        }
        return invites;
    }

    static List<SocialFriend> parseSearch(JSONObject result) {
        List<SocialFriend> users = new ArrayList<>();
        if (result == null) return users;
        JSONArray arr = result.optJSONArray("users");
        if (arr == null) return users;
        for (int i = 0; i < arr.length(); i++) {
            JSONObject user = arr.optJSONObject(i);
            if (user == null) continue;
            users.add(new SocialFriend(
                    user.optString("id", ""),
                    user.optString("username", ""),
                    user.optString("status", "none"),
                    user.optString("avatarUrl", "")));
        }
        return users;
    }

    static boolean validSession(String id) {
        return id != null && id.length() >= 1 && id.length() <= 128;
    }

    static String enc(String value) {
        if (value == null) return "";
        StringBuilder sb = new StringBuilder(value.length());
        for (int i = 0; i < value.length(); i++) {
            char c = value.charAt(i);
            if ((c >= 'A' && c <= 'Z') || (c >= 'a' && c <= 'z') || (c >= '0' && c <= '9')
                    || c == '-' || c == '_' || c == '.' || c == '~') {
                sb.append(c);
            } else {
                sb.append('%');
                int b = c & 0xFF;
                sb.append(Character.toUpperCase(Character.forDigit((b >>> 4) & 0xF, 16)));
                sb.append(Character.toUpperCase(Character.forDigit(b & 0xF, 16)));
            }
        }
        return sb.toString();
    }

    // Legacy synchronous stubs for any shared callers that expect exceptions on console.
    static NagSocial.Profile userInfo(String accessToken) throws IOException {
        throw new IOException("Use NagController async calls on console");
    }

    static JSONObject request(String method, String path, String accessToken, JSONObject body) throws IOException {
        throw new IOException("Use NagController async calls on console");
    }

    static JSONObject messageUserByName(String accessToken, String username) throws IOException {
        throw new IOException("Direct messages unavailable on console");
    }
}
