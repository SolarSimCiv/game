package net.notaglitch.SolarSim;

import android.content.Context;
import android.content.SharedPreferences;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.RectF;
import android.view.MotionEvent;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Random;
import org.json.JSONObject;

/**
 * Non-blocking frame-polled Not a Glitch controller for Wii, PS Vita, Xbox UWP, and Apple.
 * Uses accounts.notaglitch.net/link (OAuth 2.0 Device Authorization Grant) so consoles without
 * a browser show a crisp 8-character code card; iOS/iPadOS also opens the pre-filled link in Safari.
 */
final class NagController {
    private static final int K_DEVICE_CODE = 1;
    private static final int K_DEVICE_POLL = 2;
    private static final int K_REFRESH = 3;
    private static final int K_CONNECT = 4;
    private static final int K_FRIENDS = 5;
    private static final int K_INVITES = 6;
    private static final int K_HEARTBEAT = 7;
    private static final int K_SEARCH = 8;
    private static final int K_ACTION = 9;
    private static final int K_ACCEPT_INVITE = 10;
    private static final int K_LOGOUT = 11;

    private static final class PendingReq {
        final int slot;
        final int kind;
        PendingReq(int slot, int kind) { this.slot = slot; this.kind = kind; }
    }

    private final SharedPreferences prefs;
    private final String platformSlug;
    private final String deviceLabel;
    private final String appVersion;
    private final String installId;
    private final String presenceInstanceId;
    private final SimView.Host host;

    private final List<PendingReq> inflight = new ArrayList<>();
    private NagSocial.Snapshot snapshot = NagSocial.Snapshot.signedOut("Sign in to Not a Glitch");
    private List<SocialFriend> searchResults = Collections.emptyList();
    private List<NagSocial.Relationship> pendingFriends = Collections.emptyList();
    private NagSocial.Profile profile = new NagSocial.Profile("", "", "");

    private String accessToken;
    private long accessExpiresAt;
    private String rpcStatus = "Main Menu";
    private long lastSyncMs;
    private long lastHeartbeatMs;

    // Device linking state
    private boolean linking;
    private String linkDeviceCode;
    private String linkUserCode = "";
    private String linkVerifyUri = NagApi.LINK_DISPLAY_URL;
    private String linkVerifyComplete = "";
    private String linkStatus = "";
    private long linkExpiresAt;
    private long linkNextPollAt;
    private long linkPollIntervalMs = 5000L;
    private boolean linkOpenedBrowser;
    private String acceptedInviteNotice;

    // Modal overlay drawing state
    private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final RectF cardRect = new RectF();
    private final RectF codeRect = new RectF();
    private final RectF cancelBtn = new RectF();

    NagController(Context ctx, SimView.Host host, String platformSlug, String deviceLabel, String appVersion) {
        this.host = host;
        this.platformSlug = platformSlug;
        this.deviceLabel = deviceLabel;
        this.appVersion = appVersion;
        this.prefs = ctx.getSharedPreferences("nag_prefs", 0);
        String iid = prefs.getString("install_id", "");
        if (iid == null || iid.length() < 8) {
            iid = randomHex(16);
            prefs.edit().putString("install_id", iid).apply();
        }
        this.installId = iid;
        this.presenceInstanceId = "cons_" + randomHex(12);

        String savedRefresh = prefs.getString("refresh_token", "");
        if (savedRefresh != null && savedRefresh.length() >= 43) {
            snapshot = NagSocial.Snapshot.signedOut("Restoring Not a Glitch session...");
            startRefresh(savedRefresh);
        }
    }

    private static String randomHex(int bytes) {
        Random rng = new Random(System.currentTimeMillis() ^ System.nanoTime());
        StringBuilder sb = new StringBuilder(bytes * 2);
        String hex = "0123456789abcdef";
        for (int i = 0; i < bytes * 2; i++) sb.append(hex.charAt(rng.nextInt(16)));
        return sb.toString();
    }

    boolean isLinking() { return linking; }
    NagSocial.Snapshot snapshot() { return snapshot; }
    List<SocialFriend> results() { return searchResults; }

    String activeAccessToken() {
        return accessToken != null && profile.signedIn() && accessExpiresAt > System.currentTimeMillis() + 30_000L
                ? accessToken : null;
    }

    void setPresenceStatus(String value) {
        if (value == null || value.trim().isEmpty()) {
            rpcStatus = "Main Menu";
            return;
        }
        String t = value.trim();
        rpcStatus = t.length() > 128 ? t.substring(0, 128) : t;
    }

    boolean startDeviceLink() {
        if (linking) return true;
        cancelDeviceLink();
        linking = true;
        linkUserCode = "";
        linkDeviceCode = null;
        linkVerifyUri = NagApi.LINK_DISPLAY_URL;
        linkVerifyComplete = "";
        linkStatus = "Requesting link code...";
        linkExpiresAt = System.currentTimeMillis() + 600_000L;
        linkNextPollAt = 0L;
        linkPollIntervalMs = 5000L;
        linkOpenedBrowser = false;
        snapshot = NagSocial.Snapshot.signedOut("Requesting link code...");
        String body = NagApi.json("client_id", NagApi.CLIENT, "platform", platformSlug, "device_name", deviceLabel).toString();
        enqueue(K_DEVICE_CODE, "POST", NagApi.ORIGIN + "/api/device/code", null, body);
        return true;
    }

    void cancelDeviceLink() {
        linking = false;
        linkDeviceCode = null;
        linkUserCode = "";
        linkStatus = "";
        if (!profile.signedIn()) {
            snapshot = NagSocial.Snapshot.signedOut("Sign in to Not a Glitch");
        }
    }

    void signOut() {
        cancelDeviceLink();
        String tok = accessToken;
        if (tok != null) {
            enqueue(K_LOGOUT, "DELETE", NagApi.ORIGIN + "/api/social/friends/presence", tok,
                    NagApi.json("instanceId", presenceInstanceId).toString());
            enqueue(K_LOGOUT, "POST", NagApi.ORIGIN + "/api/mobile/disconnect", tok, "{}");
        }
        prefs.edit().remove("refresh_token").apply();
        accessToken = null;
        accessExpiresAt = 0;
        profile = new NagSocial.Profile("", "", "");
        searchResults = Collections.emptyList();
        pendingFriends = Collections.emptyList();
        snapshot = NagSocial.Snapshot.signedOut("Signed out");
    }

    void search(String username) {
        if (username == null || username.trim().length() < 2 || accessToken == null) return;
        enqueue(K_SEARCH, "GET", NagApi.ORIGIN + "/api/social/friends/search?q=" + NagApi.enc(username.trim()), accessToken, null);
    }

    void addFriend(String username) {
        if (username == null || username.trim().length() < 3 || accessToken == null) return;
        enqueue(K_ACTION, "POST", NagApi.ORIGIN + "/api/social/friends/request", accessToken,
                NagApi.json("username", username.trim()).toString());
    }

    void acceptFriend(String id) {
        if (id == null || id.length() != 32 || accessToken == null) return;
        enqueue(K_ACTION, "POST", NagApi.ORIGIN + "/api/social/friends/" + id + "/accept", accessToken, "{}");
    }

    void inviteFriend(String userId, String sessionId) {
        if (userId == null || userId.length() != 32 || !NagApi.validSession(sessionId) || accessToken == null) return;
        enqueue(K_ACTION, "POST", NagApi.ORIGIN + "/api/social/invites", accessToken,
                NagApi.json("userId", userId, "sessionId", sessionId).toString());
    }

    void acceptInvite(String inviteId) {
        if (inviteId == null || inviteId.length() != 32 || accessToken == null) return;
        enqueue(K_ACCEPT_INVITE, "POST", NagApi.ORIGIN + "/api/social/invites/" + inviteId + "/accept", accessToken, "{}");
    }

    void declineInvite(String inviteId) {
        if (inviteId == null || inviteId.length() != 32 || accessToken == null) return;
        enqueue(K_ACTION, "POST", NagApi.ORIGIN + "/api/social/invites/" + inviteId + "/decline", accessToken, "{}");
    }

    String pollAcceptedInvite() {
        String s = acceptedInviteNotice;
        acceptedInviteNotice = null;
        return s;
    }

    void poll(long nowMs) {
        // Poll completed HTTP requests
        for (int i = inflight.size() - 1; i >= 0; i--) {
            PendingReq r = inflight.get(i);
            int st = ConsoleNative.httpPollStatus(r.slot);
            if (st == 0) continue;
            String body = ConsoleNative.httpPollBody(r.slot);
            ConsoleNative.httpRelease(r.slot);
            inflight.remove(i);
            handleResponse(r.kind, st, body, nowMs);
        }

        // Device link polling tick
        if (linking && linkDeviceCode != null) {
            if (nowMs >= linkExpiresAt) {
                linking = false;
                linkDeviceCode = null;
                snapshot = NagSocial.Snapshot.signedOut("Link code expired — try again");
            } else if (nowMs >= linkNextPollAt && !hasInflight(K_DEVICE_POLL)) {
                linkNextPollAt = nowMs + linkPollIntervalMs;
                String req = NagApi.json(
                        "client_id", NagApi.CLIENT,
                        "grant_type", NagApi.DEVICE_GRANT,
                        "device_code", linkDeviceCode).toString();
                enqueue(K_DEVICE_POLL, "POST", NagApi.ORIGIN + "/api/device/token", null, req);
            }
        }

        // Signed-in token refresh / social sync / presence heartbeat
        if (accessToken != null && profile.signedIn()) {
            if (nowMs >= accessExpiresAt - 60_000L && !hasInflight(K_REFRESH)) {
                String rt = prefs.getString("refresh_token", "");
                if (rt != null && rt.length() >= 43) startRefresh(rt);
            } else {
                if (nowMs - lastSyncMs >= 15_000L && !hasInflight(K_FRIENDS)) {
                    lastSyncMs = nowMs;
                    enqueue(K_FRIENDS, "GET", NagApi.ORIGIN + "/api/social/friends", accessToken, null);
                }
                if (nowMs - lastHeartbeatMs >= 25_000L && !hasInflight(K_HEARTBEAT)) {
                    lastHeartbeatMs = nowMs;
                    enqueue(K_HEARTBEAT, "POST", NagApi.ORIGIN + "/api/social/friends/presence", accessToken,
                            NagApi.json("instanceId", presenceInstanceId, "rpcStatus", rpcStatus).toString());
                }
            }
        }
    }

    private void startRefresh(String refreshToken) {
        String body = NagApi.json(
                "grant_type", "refresh_token",
                "client_id", NagApi.CLIENT,
                "refresh_token", refreshToken).toString();
        enqueue(K_REFRESH, "POST", NagApi.ORIGIN + "/api/mobile/token", null, body);
    }

    private boolean hasInflight(int kind) {
        for (int i = 0; i < inflight.size(); i++) {
            if (inflight.get(i).kind == kind) return true;
        }
        return false;
    }

    private void enqueue(int kind, String method, String url, String bearer, String body) {
        int slot = ConsoleNative.httpRequest(method, url, bearer, body);
        if (slot >= 0) {
            inflight.add(new PendingReq(slot, kind));
        } else if (kind == K_DEVICE_CODE) {
            linkStatus = "Offline or HTTPS unavailable";
            snapshot = NagSocial.Snapshot.signedOut("Offline or HTTPS unavailable");
        }
    }

    private void handleResponse(int kind, int status, String body, long nowMs) {
        JSONObject obj = parseJson(body);
        switch (kind) {
            case K_DEVICE_CODE: {
                if (status >= 200 && status < 300 && obj != null) {
                    String dc = obj.optString("device_code", "");
                    String uc = obj.optString("user_code", "");
                    if (!dc.isEmpty() && !uc.isEmpty()) {
                        linkDeviceCode = dc;
                        linkUserCode = uc;
                        String uri = obj.optString("verification_uri", NagApi.ORIGIN + "/link");
                        linkVerifyUri = uri.replace("https://", "").replace("http://", "");
                        linkVerifyComplete = obj.optString("verification_uri_complete", uri + "?code=" + uc);
                        long expSec = Math.max(60, obj.optLong("expires_in", 600));
                        long ivSec = Math.max(5, obj.optLong("interval", 5));
                        linkExpiresAt = nowMs + expSec * 1000L;
                        linkPollIntervalMs = ivSec * 1000L;
                        linkNextPollAt = nowMs + linkPollIntervalMs;
                        if (ConsoleNative.hasBrowser() != 0 && !linkVerifyComplete.isEmpty()) {
                            linkOpenedBrowser = (ConsoleNative.openUrl(linkVerifyComplete) != 0);
                        }
                        linkStatus = linkOpenedBrowser
                                ? "Opened in browser — tap Allow device to finish"
                                : "Waiting for approval...";
                        snapshot = NagSocial.Snapshot.signedOut("Visit " + linkVerifyUri + " (" + linkUserCode + ")");
                        return;
                    }
                }
                linking = false;
                linkDeviceCode = null;
                snapshot = NagSocial.Snapshot.signedOut(status == -2
                        ? "HTTPS unavailable on this build"
                        : "Could not reach accounts.notaglitch.net");
                break;
            }
            case K_DEVICE_POLL: {
                if (!linking) return;
                if (status >= 200 && status < 300 && obj != null) {
                    try {
                        applyTokens(NagApi.parseTokens(obj), nowMs);
                        linking = false;
                        linkDeviceCode = null;
                        linkStatus = "";
                        enqueue(K_CONNECT, "POST", NagApi.ORIGIN + "/api/mobile/connect", accessToken,
                                NagApi.json("platform", platformSlug, "installation_id", installId, "app_version", appVersion).toString());
                        enqueue(K_FRIENDS, "GET", NagApi.ORIGIN + "/api/social/friends", accessToken, null);
                    } catch (Exception e) {
                        linking = false;
                        linkDeviceCode = null;
                        snapshot = NagSocial.Snapshot.signedOut("Invalid sign-in response");
                    }
                    return;
                }
                String err = obj == null ? "" : obj.optString("error", "");
                if ("authorization_pending".equals(err)) {
                    // keep waiting
                } else if ("slow_down".equals(err)) {
                    linkPollIntervalMs = Math.min(30_000L, linkPollIntervalMs + 5_000L);
                    linkNextPollAt = nowMs + linkPollIntervalMs;
                } else if ("access_denied".equals(err)) {
                    linking = false;
                    linkDeviceCode = null;
                    snapshot = NagSocial.Snapshot.signedOut("Device link cancelled");
                } else if ("expired_token".equals(err) || "invalid_grant".equals(err)) {
                    linking = false;
                    linkDeviceCode = null;
                    snapshot = NagSocial.Snapshot.signedOut("Link code expired — try again");
                } else if (status < 0) {
                    linkStatus = "Connection hiccup — retrying...";
                }
                break;
            }
            case K_REFRESH: {
                if (status >= 200 && status < 300 && obj != null) {
                    try {
                        applyTokens(NagApi.parseTokens(obj), nowMs);
                        enqueue(K_CONNECT, "POST", NagApi.ORIGIN + "/api/mobile/connect", accessToken,
                                NagApi.json("platform", platformSlug, "installation_id", installId, "app_version", appVersion).toString());
                        enqueue(K_FRIENDS, "GET", NagApi.ORIGIN + "/api/social/friends", accessToken, null);
                    } catch (Exception e) {
                        snapshot = NagSocial.Snapshot.signedOut("Session restore failed");
                    }
                } else if (status == 400 || status == 401) {
                    prefs.edit().remove("refresh_token").apply();
                    accessToken = null;
                    profile = new NagSocial.Profile("", "", "");
                    snapshot = NagSocial.Snapshot.signedOut("Session expired; sign in again");
                } else if (!profile.signedIn()) {
                    snapshot = NagSocial.Snapshot.signedOut("Account server unreachable");
                }
                break;
            }
            case K_FRIENDS: {
                if (status >= 200 && status < 300 && obj != null) {
                    JSONObject u = obj.optJSONObject("user");
                    if (u != null) profile = NagApi.profile(u);
                    pendingFriends = NagApi.parseFriends(obj);
                    enqueue(K_INVITES, "GET", NagApi.ORIGIN + "/api/social/invites", accessToken, null);
                } else if (status == 401) {
                    accessExpiresAt = 0; // force refresh next tick
                }
                break;
            }
            case K_INVITES: {
                if (status >= 200 && status < 300) {
                    List<NagSocial.Invitation> invites = NagApi.parseInvites(obj);
                    int incoming = 0;
                    for (int i = 0; i < invites.size(); i++) {
                        NagSocial.Invitation inv = invites.get(i);
                        if ("direct".equals(inv.kind) && "pending".equals(inv.status) && !inv.senderId.equals(profile.id)) {
                            incoming++;
                        }
                    }
                    snapshot = new NagSocial.Snapshot(profile, "Connected to Not a Glitch", pendingFriends, invites, incoming);
                }
                break;
            }
            case K_SEARCH: {
                if (status >= 200 && status < 300) {
                    searchResults = NagApi.parseSearch(obj);
                }
                break;
            }
            case K_ACTION: {
                if (status >= 200 && status < 300 && accessToken != null) {
                    enqueue(K_FRIENDS, "GET", NagApi.ORIGIN + "/api/social/friends", accessToken, null);
                }
                break;
            }
            case K_ACCEPT_INVITE: {
                if (status >= 200 && status < 300 && obj != null) {
                    String sid = obj.optString("sessionId", "");
                    if (NagApi.validSession(sid)) acceptedInviteNotice = sid;
                    if (accessToken != null) enqueue(K_FRIENDS, "GET", NagApi.ORIGIN + "/api/social/friends", accessToken, null);
                }
                break;
            }
            default:
                break;
        }
    }

    private void applyTokens(NagApi.Tokens tokens, long nowMs) {
        prefs.edit().putString("refresh_token", tokens.refresh).apply();
        accessToken = tokens.access;
        accessExpiresAt = tokens.expiresAt;
        profile = tokens.profile;
        lastSyncMs = nowMs;
        lastHeartbeatMs = 0L;
        snapshot = new NagSocial.Snapshot(profile, "Connected to Not a Glitch",
                snapshot.friends, snapshot.invites, snapshot.incoming);
    }

    private static JSONObject parseJson(String body) {
        if (body == null || body.isEmpty()) return null;
        try { return new JSONObject(body); } catch (Exception e) { return null; }
    }

    boolean handleTouch(MotionEvent ev) {
        if (!linking) return false;
        if (ev.getActionMasked() == MotionEvent.ACTION_UP) {
            if (cancelBtn.contains(ev.getX(), ev.getY())) {
                cancelDeviceLink();
            }
        }
        return true; // swallow touches while modal is open
    }

    boolean handlePadButton(int btn, boolean down) {
        if (!linking) return false;
        if (down && (btn == Controls.B || btn == Controls.MENU || btn == Controls.VIEW)) {
            cancelDeviceLink();
        }
        return true;
    }

    void drawLinkOverlay(Canvas c, int W, int H, float dp) {
        if (!linking) return;
        float cw = Math.min(W - 40f * dp, 460f * dp);
        float ch = Math.min(H - 36f * dp, 290f * dp);
        float cx = W * 0.5f, cy = H * 0.5f;
        cardRect.set(cx - cw * 0.5f, cy - ch * 0.5f, cx + cw * 0.5f, cy + ch * 0.5f);

        // Backdrop
        paint.setStyle(Paint.Style.FILL);
        paint.setColor(0xC005070E);
        c.drawRect(0, 0, W, H, paint);

        // Card
        paint.setColor(0xF0141A29);
        c.drawRoundRect(cardRect, 14f * dp, 14f * dp, paint);
        paint.setStyle(Paint.Style.STROKE);
        paint.setStrokeWidth(2f * dp);
        paint.setColor(0xFF9864DC);
        c.drawRoundRect(cardRect, 14f * dp, 14f * dp, paint);

        paint.setStyle(Paint.Style.FILL);
        paint.setTextAlign(Paint.Align.CENTER);
        paint.setFakeBoldText(true);
        paint.setColor(0xFFF3ECFF);
        paint.setTextSize(20f * dp);
        c.drawText("Link Not a Glitch Account", cx, cardRect.top + 38f * dp, paint);

        paint.setFakeBoldText(false);
        paint.setColor(0xFFB9C6DF);
        paint.setTextSize(13.5f * dp);
        c.drawText("On your phone or computer, visit:", cx, cardRect.top + 68f * dp, paint);

        paint.setFakeBoldText(true);
        paint.setColor(0xFF5CE1E6);
        paint.setTextSize(17f * dp);
        c.drawText(linkVerifyUri, cx, cardRect.top + 94f * dp, paint);

        // Big code box
        float bw = Math.min(cw - 60f * dp, 290f * dp);
        float bh = 58f * dp;
        codeRect.set(cx - bw * 0.5f, cardRect.top + 114f * dp, cx + bw * 0.5f, cardRect.top + 114f * dp + bh);
        paint.setColor(0xFF0A0F1A);
        c.drawRoundRect(codeRect, 10f * dp, 10f * dp, paint);
        paint.setStyle(Paint.Style.STROKE);
        paint.setStrokeWidth(1.8f * dp);
        paint.setColor(0xFF5CE1E6);
        c.drawRoundRect(codeRect, 10f * dp, 10f * dp, paint);

        paint.setStyle(Paint.Style.FILL);
        paint.setColor(0xFFFFFFFF);
        paint.setTextSize(linkUserCode.isEmpty() ? 16f * dp : 30f * dp);
        paint.setFakeBoldText(true);
        c.drawText(linkUserCode.isEmpty() ? "..." : linkUserCode, cx, codeRect.centerY() + 10f * dp, paint);

        // Countdown + status
        long remSec = Math.max(0L, (linkExpiresAt - System.currentTimeMillis()) / 1000L);
        String timer = String.format("Expires in %d:%02d", remSec / 60L, remSec % 60L);
        paint.setFakeBoldText(false);
        paint.setColor(0xFFD0D9EC);
        paint.setTextSize(12.5f * dp);
        c.drawText(linkStatus, cx, codeRect.bottom + 26f * dp, paint);
        paint.setColor(0xFF8C9BB8);
        paint.setTextSize(11.5f * dp);
        c.drawText(timer, cx, codeRect.bottom + 46f * dp, paint);

        // Cancel button
        float cbtnW = 140f * dp, cbtnH = 36f * dp;
        cancelBtn.set(cx - cbtnW * 0.5f, cardRect.bottom - 52f * dp, cx + cbtnW * 0.5f, cardRect.bottom - 52f * dp + cbtnH);
        paint.setColor(0xFF2B223C);
        c.drawRoundRect(cancelBtn, 8f * dp, 8f * dp, paint);
        paint.setStyle(Paint.Style.STROKE);
        paint.setStrokeWidth(1.5f * dp);
        paint.setColor(0xFF82649A);
        c.drawRoundRect(cancelBtn, 8f * dp, 8f * dp, paint);
        paint.setStyle(Paint.Style.FILL);
        paint.setColor(0xFFFFFFFF);
        paint.setTextSize(13.5f * dp);
        paint.setFakeBoldText(true);
        c.drawText("Cancel (B)", cx, cancelBtn.centerY() + 5f * dp, paint);
        paint.setTextAlign(Paint.Align.LEFT);
    }

    void close() {
        cancelDeviceLink();
        for (int i = 0; i < inflight.size(); i++) {
            ConsoleNative.httpRelease(inflight.get(i).slot);
        }
        inflight.clear();
    }
}
