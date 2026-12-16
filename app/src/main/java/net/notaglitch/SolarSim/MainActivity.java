package net.notaglitch.SolarSim;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.DialogInterface;
import android.os.Bundle;
import android.widget.EditText;

/* JADX INFO: loaded from: /tmp/claude-0/s/898699046461/scratchpad/tools/jadxproj/../../apk/x/classes.dex */
public class MainActivity extends Activity implements SimView.Host {
    private SimView sim;
    private AndroidDiscordSocial discordSocial;
    private NagController nag;
    private final NagAndroidAvatar nagAvatar = new NagAndroidAvatar();
    private final NagAndroidFriends nagFriendAvatars = new NagAndroidFriends();
    private final android.os.Handler accountUiHandler =
            new android.os.Handler(android.os.Looper.getMainLooper());
    private final Runnable accountUiTick = new Runnable() {
        @Override public void run() {
            if (sim == null || nag == null) return;
            nagAvatar.update(nag.snapshot().profile.avatarUrl);
            nag.setPresenceStatus(accountRpcState());
            accountUiHandler.postDelayed(this, 2000);
        }
    };

    private String accountRpcState() {
        SimView current=sim;
        if (current == null || current.screen == 1) return "Main Menu";
        if (current.screen == 0) {
            if (current.hasLiveCoop() && current.coop != null && current.coop.net != null) {
                int players=current.coop.net.players();
                return (current.coop.vsMode() ? "VS. multiplayer" : "Co-op multiplayer")
                        + " | " + players + " players";
            }
            if (current.civ != null)
                return "In civilization | Day " + Math.round(current.civ.day);
            return "Exploring the galaxy";
        }
        if (current.screen == 2) return "Creating a Galaxy";
        if (current.screen == 3) return "Saved Games";
        if (current.screen == 4) return "Options";
        return "In SolarSim Civ";
    }
    private String installId;
    private String pendingDiscordJoin;

    SimView game() { return sim; }

    @Override // android.app.Activity
    protected void onCreate(final Bundle bundle) {
        super.onCreate(bundle);
        SolarSimLog.install(new java.io.File(getFilesDir(),"logs"),"SolarSim Android client");
        SolarSimLog.log("Client","INFO","Starting Android Alpha "+BuildConfig.VERSION_NAME);
        CrashReport.install(getApplicationContext()); // before any game code: a crash is kept and shown on the next launch
        getWindow().addFlags(128);
        String crash = CrashReport.pending(this);
        if (crash != null) {
            CrashReport.show(this, crash, new Runnable() {
                public void run() {
                    showLauncher(bundle);
                }
            });
            return;
        }
        showLauncher(bundle);
    }

    private void showLauncher(final Bundle bundle) {
        // Robolectric unit tests exercise the game view directly, without the pre-play CDN launcher.
        // Physical Android devices never use this fingerprint; release builds also disable the bypass.
        if (BuildConfig.DEBUG && "robolectric".equals(android.os.Build.FINGERPRINT)) {
            startGame(bundle);
            return;
        }
        AndroidLauncherScreen.show(this, () -> startGame(bundle));
    }

    private void startGame(Bundle bundle) {
        if (bundle == null) TitleGalaxy.reroll(); // a new galaxy behind the menu each launch
        this.sim = new SimView(this);
        this.sim.setHost(this);
        this.sim.platformHooks.setServices(PlatformServicesFactory.create(this)); // per store flavor: Play Games or none
        setContentView(this.sim);
        if (discordSocial == null) discordSocial = new AndroidDiscordSocial(this, this::game, this::onDiscordJoinSecret);
        if (nag == null) {
            android.content.SharedPreferences idPrefs = getSharedPreferences("nag.installation", MODE_PRIVATE);
            installId = idPrefs.getString("id", "");
            if (installId.isEmpty()) {
                installId = java.util.UUID.randomUUID().toString();
                idPrefs.edit().putString("id", installId).apply();
            }
            nag = new NagController(new NagAndroidStore(this), new NagController.Launcher() {
                @Override public boolean open(String url) { return openNagBrowser(url); }
                @Override public void onNotice(String message) {
                    runOnUiThread(() -> { if (sim != null) sim.toast(message); });
                }
            }, session -> runOnUiThread(() -> { SocialJoinSecret.Decoded target = NagSessionId.decode(session);
                        if (target != null) onDiscordJoinSecret(SocialJoinSecret.encode(target.relayAddr, target.roomCode));
                        else sim.toast("Unsupported or expired invitation session"); }),
                    "android", installId, BuildConfig.VERSION_NAME.replace("Alpha ", ""));
        }
        accountUiHandler.removeCallbacks(accountUiTick);
        accountUiHandler.post(accountUiTick);
        handleDiscordIntent(getIntent());
        if (this.started) this.sim.setRunning(true); // started from the crash screen: onResume has already run
        hideBars();
    }

    private boolean started;

    /* JADX INFO: Access modifiers changed from: private */
    public void hideBars() {
        getWindow().getDecorView().setSystemUiVisibility(5894);
    }

    @Override // android.app.Activity, android.view.Window.Callback
    public void onWindowFocusChanged(boolean z) {
        super.onWindowFocusChanged(z);
        if (z) {
            hideBars();
        }
    }

    @Override // android.app.Activity
    protected void onDestroy() {
        if (discordSocial != null) discordSocial.shutdown();
        if (nag != null) nag.close();
        accountUiHandler.removeCallbacks(accountUiTick);
        nagAvatar.close();
        nagFriendAvatars.close();
        Net.stop();
        netLock(false);
        super.onDestroy();
    }

    @Override // android.app.Activity
    protected void onPause() {
        super.onPause();
        this.started = false;
        if (this.sim != null) this.sim.setRunning(false);
    }

    @Override // android.app.Activity
    protected void onResume() {
        super.onResume();
        this.started = true;
        if (this.sim != null) this.sim.setRunning(true);
    }

    @Override // android.app.Activity
    public void onBackPressed() {
        if (this.sim == null || !this.sim.onBack()) {
            super.onBackPressed();
        }
    }

    @Override // com.solarsim.SimView.Host
    public void editText(String str, String str2, final SimView.TextCallback textCallback) {
        editText(str, str2, textCallback, false);
    }

    @Override // com.solarsim.SimView.Host
    public void editNumber(String str, String str2, SimView.TextCallback textCallback) {
        editText(str, str2, textCallback, true);
    }

    @Override public void editPassword(String prompt, final SimView.TextCallback callback) {
        final EditText field=new EditText(this);
        field.setInputType(android.text.InputType.TYPE_CLASS_TEXT |
                android.text.InputType.TYPE_TEXT_VARIATION_PASSWORD);
        field.setSingleLine(true);
        new AlertDialog.Builder(this).setTitle(prompt).setView(field)
                .setPositiveButton("Continue",(dialog,which)->callback.done(field.getText().toString()))
                .setNegativeButton("Cancel",(dialog,which)->callback.done(""))
                .show();
    }

    private android.net.wifi.WifiManager.MulticastLock mlock;

    @Override // com.solarsim.SimView.Host: lets Wi-Fi broadcasts (co-op codes) through while a game is hosted or joined
    public void netLock(boolean on) {
        try {
            if (on) {
                if (mlock == null) {
                    android.net.wifi.WifiManager wm = (android.net.wifi.WifiManager) getApplicationContext().getSystemService(WIFI_SERVICE);
                    if (wm == null) return;
                    mlock = wm.createMulticastLock("solarsim-coop");
                    mlock.setReferenceCounted(false);
                }
                mlock.acquire();
            } else if (mlock != null && mlock.isHeld()) {
                mlock.release();
            }
        } catch (RuntimeException ignored) {
        }
    }

    private void editText(String str, String str2, final SimView.TextCallback textCallback, boolean number) {
        final EditText editText = new EditText(this);
        editText.setInputType(number ? 2 : 8193);
        editText.setSingleLine(true);
        editText.setText(str2);
        editText.setSelectAllOnFocus(true);
        int i = (int) (20.0f * getResources().getDisplayMetrics().density);
        editText.setPadding(i, i / 2, i, i / 2);
        new AlertDialog.Builder(this).setTitle(str).setView(editText).setPositiveButton("OK", new DialogInterface.OnClickListener() { // from class: com.solarsim.MainActivity.2
            @Override // android.content.DialogInterface.OnClickListener
            public void onClick(DialogInterface dialogInterface, int i2) {
                textCallback.done(editText.getText().toString());
                MainActivity.this.hideBars();
            }
        }).setNegativeButton("Cancel", new DialogInterface.OnClickListener() { // from class: com.solarsim.MainActivity.1
            @Override // android.content.DialogInterface.OnClickListener
            public void onClick(DialogInterface dialogInterface, int i2) {
                MainActivity.this.hideBars();
            }
        }).show();
    }

    /** Discord mobile deep links are accepted only for a validated room code and after user consent. */
    void onDiscordJoinSecret(String secret) {
        SocialJoinSecret.Decoded data = SocialJoinSecret.decode(secret);
        if (data == null || sim == null) return;
        if (pendingDiscordJoin != null) return;
        pendingDiscordJoin = secret;
        new AlertDialog.Builder(this)
                .setTitle("Discord game invitation")
                .setMessage("Join multiplayer galaxy " + Net.showRelay(data.roomCode)
                        + "? Your current game will be saved before switching.")
                .setPositiveButton("Join", (dialog, which) -> {
                    pendingDiscordJoin = null;
                    try { sim.saveGame(); }
                    catch (RuntimeException ex) { sim.toast("Could not save the current game"); return; }
                    sim.toTitle();
                    if (!data.relayAddr.isEmpty()) Net.relayAddr = data.relayAddr;
                    else sim.loadRelay();
                    sim.joinRelay(data.roomCode);
                })
                .setNegativeButton("Cancel", (dialog, which) -> pendingDiscordJoin = null)
                .setOnCancelListener(dialog -> pendingDiscordJoin = null)
                .show();
    }

    private boolean openNagBrowser(String address) {
        try {
            if (address == null || !(address.startsWith(NagApi.ORIGIN + "/auth/mobile/start?")
                    || address.startsWith("https://solarsim.fun/invite.html#")))
                return false;
            startActivity(new android.content.Intent(android.content.Intent.ACTION_VIEW,
                    android.net.Uri.parse(address)).addCategory(android.content.Intent.CATEGORY_BROWSABLE));
            return true;
        } catch (RuntimeException ignored) { return false; }
    }

    private void handleDiscordIntent(android.content.Intent intent) {
        if (intent == null) return;
        android.net.Uri url = intent.getData();
        if (url != null && NagApi.CALLBACK.equals(url.getScheme() + ":" + url.getEncodedSchemeSpecificPart().split("\\?")[0])) {
            if (nag != null) nag.callback(url.toString());
            intent.setData(null);
            return;
        }
        if (url == null || !"https".equals(url.getScheme())
                || !"solarsim.fun".equals(url.getHost())
                || !"/_discord/join".equals(url.getPath())) return;
        String secret = url.getQueryParameter("secret");
        if (SocialJoinSecret.decode(secret) != null) onDiscordJoinSecret(secret);
        intent.setData(null); // Never replay the same invite after an Activity recreation.
    }

    @Override
    protected void onNewIntent(android.content.Intent intent) {
        super.onNewIntent(intent);
        setIntent(intent);
        handleDiscordIntent(intent);
    }

    @Override // android.app.Activity: PC keyboard
    public boolean onKeyDown(int code, android.view.KeyEvent e) {
        if (this.sim != null && this.sim.pc.key(code, e, true)) return true;
        return super.onKeyDown(code, e);
    }

    @Override // android.app.Activity
    public boolean onKeyUp(int code, android.view.KeyEvent e) {
        if (this.sim != null && this.sim.pc.key(code, e, false)) return true;
        return super.onKeyUp(code, e);
    }

    @Override public NagSocial.Snapshot nagSnapshot() {
        if (nag == null) return NagSocial.Snapshot.signedOut("Unavailable");
        NagSocial.Snapshot current = nag.snapshot();
        nagAvatar.update(current.profile.avatarUrl);
        return current;
    }

    @Override public boolean drawNagAvatar(android.graphics.Canvas canvas, android.graphics.RectF rect) {
        return nagAvatar.draw(canvas, rect);
    }
    @Override public boolean drawSocialFriendAvatar(
            android.graphics.Canvas canvas, android.graphics.RectF bounds, SocialFriend friend) {
        return friend != null && nagFriendAvatars.draw(canvas, bounds, friend.avatarUrl);
    }
    @Override public String nagAccessToken() {
        return nag == null ? null : nag.activeAccessToken();
    }
    @Override public boolean nagLogin() { return nag != null && nag.signIn(); }
    @Override public void nagLogout() { if (nag != null) nag.signOut(); }
    @Override public void nagSearch(String value) {
        if (nag == null) return;
        nag.find(value);
    }
    @Override public void nagAdd(String username) { if (nag != null) nag.friendRequest(username); }
    @Override public void nagAcceptFriend(String id) { if (nag != null) nag.acceptFriend(id); }
    @Override public void nagInvite(String id, String session) { if (nag != null) nag.inviteFriend(id, session); }
    @Override public void nagAcceptInvite(String id) { if (nag != null) nag.acceptInvitation(id); }
    @Override public void nagDeclineInvite(String id) { if (nag != null) nag.declineInvitation(id); }
    @Override public void nagDiscordShare(String session) { if (nag != null) nag.discordShare(session); }
    @Override public java.util.List<SocialFriend> nagSearchResults() {
        return nag == null ? java.util.Collections.emptyList() : nag.results();
    }

    @Override
    public java.util.List<SocialFriend> discordFriends() {
        return discordSocial == null ? java.util.Collections.emptyList() : discordSocial.friends();
    }

    @Override
    public String discordStatus() {
        return discordSocial == null ? "Discord Social unavailable" : discordSocial.status();
    }

    @Override
    public boolean connectDiscord() { return discordSocial != null && discordSocial.authorize(); }

    @Override
    public boolean inviteDiscord(String userId) {
        return discordSocial != null && sim != null && discordSocial.sendInvite(userId,
                sim.hasLiveCoop() && sim.coop.net.relayCode != null
                        && sim.coop.net.players() < sim.coop.net.maxPlayers);
    }

    @Override
    public boolean openUrl(String address) {
        if (!"https://solarsim.fun/friends.html".equals(address)
                && !"https://accounts.notaglitch.net/account.html".equals(address)) return false;
        try {
            startActivity(new android.content.Intent(android.content.Intent.ACTION_VIEW,
                    android.net.Uri.parse(address)));
            return true;
        } catch (RuntimeException ignored) { return false; }
    }

    @Override // com.solarsim.SimView.Host
    public void quit() {
        finish();
    }
}
