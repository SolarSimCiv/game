package net.notaglitch.SolarSim;

import android.app.Activity;
import android.os.Bundle;

public class MainActivity extends Activity implements SimView.Host {
    /** writes saves beside the game, which would stand still for it */
    private static final java.util.concurrent.Executor SAVING = java.util.concurrent.Executors.newSingleThreadExecutor(r -> {
        Thread t = new Thread(r, "saving");
        t.setDaemon(true);
        return t;
    });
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

    /** the device lines of a benchmark report: model, chip, Android version, memory and refresh rate */
    String benchmarkDeviceInfo() {
        StringBuilder sb = new StringBuilder();
        sb.append("Device: ").append(android.os.Build.MANUFACTURER).append(' ').append(android.os.Build.MODEL).append('\n');
        if (android.os.Build.VERSION.SDK_INT >= 31)
            sb.append("Chip: ").append(android.os.Build.SOC_MANUFACTURER).append(' ').append(android.os.Build.SOC_MODEL).append('\n');
        else sb.append("Chip: ").append(android.os.Build.HARDWARE).append('\n');
        sb.append("Android: ").append(android.os.Build.VERSION.RELEASE).append(" (API ").append(android.os.Build.VERSION.SDK_INT).append(")\n");
        sb.append("CPU cores: ").append(Runtime.getRuntime().availableProcessors()).append('\n');
        try {
            android.app.ActivityManager am = (android.app.ActivityManager) getSystemService(ACTIVITY_SERVICE);
            android.app.ActivityManager.MemoryInfo mi = new android.app.ActivityManager.MemoryInfo();
            am.getMemoryInfo(mi);
            sb.append("Memory: ").append(mi.totalMem / (1024 * 1024)).append(" MB, app limit ").append(am.getMemoryClass()).append(" MB\n");
        } catch (RuntimeException ignored) { }
        try {
            sb.append(String.format(java.util.Locale.US, "Refresh rate: %.0f Hz", getWindowManager().getDefaultDisplay().getRefreshRate()));
        } catch (RuntimeException ignored) { }
        return sb.toString();
    }

    @Override // android.app.Activity
    protected void onCreate(final Bundle bundle) {
        super.onCreate(bundle);
        SolarSimLog.install(new java.io.File(getFilesDir(),"logs"),"SolarSim Android client");
        SolarSimLog.log("Client","INFO","Starting Android Alpha "+BuildConfig.VERSION_NAME);
        SaveFolders.writer = SAVING;
        SaveFolders.sync = out -> out.getFD().sync();
        CrashReport.install(getApplicationContext()); // before any game code: a crash is kept and shown on the next launch
        java.io.File benchDir = getExternalFilesDir(null); // Android/data/<app>/files: reachable over USB
        Benchmark.outputDir = new java.io.File(benchDir != null ? benchDir : getFilesDir(), "benchmarks");
        Benchmark.deviceInfo = this::benchmarkDeviceInfo;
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
        this.sim.loadingScreens = !"off".equals(System.getProperty("solarsim.loadingScreens")); // off: tests that play on from the next frame
        this.sim.setHost(this);
        if (pads != null) pads.close();
        this.pads = new AndroidPads(this, this.sim);
        this.strip = new PadStrip(this, this.sim);
        this.sim.promptIme = new PromptIme();
        this.sim.platformHooks.setServices(PlatformServicesFactory.create(this)); // per store flavor: Play Games or none
        net.notaglitch.SolarSim.mods.ModManager modMgr = new net.notaglitch.SolarSim.mods.ModManager(new AndroidModBackend(this));
        modMgr.attachPrefs(this.sim.prefs(), this.sim.prefs());
        modMgr.ui().setToastHandler(msg -> runOnUiThread(() -> { if (sim != null) sim.toast(msg); }));
        net.notaglitch.SolarSim.mods.ModManager.install(modMgr);
        modMgr.scanInstalledMods();
        setContentView(this.sim);
        addContentView(this.strip, new android.widget.FrameLayout.LayoutParams(android.widget.FrameLayout.LayoutParams.MATCH_PARENT, 0, android.view.Gravity.BOTTOM));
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
    private AndroidPads pads;
    private PadStrip strip;

    /* JADX INFO: Access modifiers changed from: private */
    public void hideBars() {
        getWindow().getDecorView().setSystemUiVisibility(5894);
    }

    @Override // android.app.Activity, android.view.Window.Callback
    public void onWindowFocusChanged(boolean z) {
        super.onWindowFocusChanged(z);
        if (!z && this.sim != null) { // nothing stays held while another window has the buttons
            this.sim.pc.release();
            this.sim.pad.release();
        }
        if (z) {
            hideBars();
        }
    }

    @Override // android.app.Activity
    protected void onDestroy() {
        if (this.sim != null) this.sim.platformHooks.services().shutdown();
        if (pads != null) pads.close();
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
        SaveFolders.flushAll(); // the app may be closed any time from now on
    }

    @Override // android.app.Activity
    protected void onResume() {
        super.onResume();
        this.started = true;
        if (this.sim != null) {
            this.sim.setRunning(true);
            this.sim.platformHooks.services().onResume();
        }
    }

    @Override // android.app.Activity
    public void onBackPressed() {
        if (this.sim == null || !this.sim.onBack()) {
            super.onBackPressed();
        }
    }

    @Override // com.solarsim.SimView.Host
    public void editText(String str, String str2, final SimView.TextCallback textCallback) {
        if (sim != null) sim.showPrompt(str, str2, TextPrompt.TEXT, textCallback);
    }

    @Override // com.solarsim.SimView.Host
    public void editNumber(String str, String str2, SimView.TextCallback textCallback) {
        if (sim != null) sim.showPrompt(str, str2, TextPrompt.NUMBER, textCallback);
    }

    @Override // the chat's input line, in the game's own prompt: Send (Enter or the keyboard's action key) sends, "/" stays put
    public void chatLine(String title, String hint, String start, final SimView.TextCallback callback) {
        if (sim != null) sim.showPrompt(title, start, TextPrompt.TEXT, callback, hint, "Send", false);
    }

    private final android.graphics.RectF safe = new android.graphics.RectF();

    @Override // display cutouts and the home-gesture strip, so the chat icon is never under them
    public android.graphics.RectF safeInsets() {
        android.graphics.RectF out = screenInsets();
        if (out != null && strip != null && strip.showing()) out.bottom = 0; // the controller hints are between
        return out;
    }

    android.graphics.RectF screenInsets() {
        if (sim == null || android.os.Build.VERSION.SDK_INT < 28) return null;
        android.view.WindowInsets insets = sim.getRootWindowInsets();
        if (insets == null) return null;
        android.graphics.RectF out = safe;
        out.setEmpty();
        android.view.DisplayCutout cut = insets.getDisplayCutout();
        if (cut != null) out.set(cut.getSafeInsetLeft(), cut.getSafeInsetTop(), cut.getSafeInsetRight(), cut.getSafeInsetBottom());
        if (android.os.Build.VERSION.SDK_INT >= 29) {
            android.graphics.Insets gesture = insets.getMandatorySystemGestureInsets();
            out.bottom = Math.max(out.bottom, gesture.bottom);
        }
        return out;
    }

    @Override public void editPassword(String prompt, final SimView.TextCallback callback) {
        if (sim != null) sim.showPrompt(prompt, "", TextPrompt.PASSWORD, callback);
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

    /** The soft keyboard for the in-game TextPrompt: a hidden one-pixel EditText takes the IME (composing text,
     *  suggestions, paste, hardware keys) and mirrors every change into the prompt, which draws the box itself. */
    private final class PromptIme implements TextPrompt.Ime {
        private android.widget.EditText field;
        private TextPrompt bound;
        private boolean pushing;

        private android.widget.EditText field() {
            if (field != null) return field;
            field = new android.widget.EditText(MainActivity.this) {
                @Override protected void onSelectionChanged(int start, int end) {
                    super.onSelectionChanged(start, end);
                    if (!pushing && bound != null) bound.fromIme(getText(), start, end);
                }
            };
            field.setSingleLine(true);
            field.setAlpha(0f);
            field.setBackground(null);
            field.setCursorVisible(false);
            field.setTextSize(1);
            field.setImeOptions(android.view.inputmethod.EditorInfo.IME_ACTION_DONE
                    | android.view.inputmethod.EditorInfo.IME_FLAG_NO_EXTRACT_UI
                    | android.view.inputmethod.EditorInfo.IME_FLAG_NO_FULLSCREEN);
            field.addTextChangedListener(new android.text.TextWatcher() {
                @Override public void beforeTextChanged(CharSequence s, int a, int b, int c) { }
                @Override public void onTextChanged(CharSequence s, int a, int b, int c) { }
                @Override public void afterTextChanged(android.text.Editable s) {
                    if (!pushing && bound != null)
                        bound.fromIme(s, field.getSelectionStart(), field.getSelectionEnd());
                }
            });
            field.setOnEditorActionListener((view, action, event) -> {
                if (bound == null) return false;
                bound.ok();
                return true;
            });
            field.setOnKeyListener((view, code, event) -> {
                if (bound == null || event.getAction() != android.view.KeyEvent.ACTION_DOWN) return false;
                if (code == android.view.KeyEvent.KEYCODE_ESCAPE) { bound.cancel(); return true; }
                if (code == android.view.KeyEvent.KEYCODE_ENTER || code == android.view.KeyEvent.KEYCODE_NUMPAD_ENTER) {
                    bound.ok(); return true;
                }
                return false;
            });
            addContentView(field, new android.widget.FrameLayout.LayoutParams(1, 1));
            return field;
        }

        @Override public void open(TextPrompt p) {
            android.widget.EditText f = field();
            if (bound != p) {
                bound = p;
                f.setInputType(p.kind == TextPrompt.NUMBER ? android.text.InputType.TYPE_CLASS_NUMBER
                        : p.kind == TextPrompt.PASSWORD
                        ? android.text.InputType.TYPE_CLASS_TEXT | android.text.InputType.TYPE_TEXT_VARIATION_PASSWORD
                        : android.text.InputType.TYPE_CLASS_TEXT | android.text.InputType.TYPE_TEXT_FLAG_CAP_SENTENCES);
                update(p);
            }
            f.setVisibility(android.view.View.VISIBLE);
            f.requestFocus();
            f.post(() -> {
                android.view.inputmethod.InputMethodManager imm = (android.view.inputmethod.InputMethodManager)
                        getSystemService(INPUT_METHOD_SERVICE);
                if (imm != null && bound == p) imm.showSoftInput(f, android.view.inputmethod.InputMethodManager.SHOW_IMPLICIT);
            });
        }

        @Override public void update(TextPrompt p) {
            if (field == null || bound != p) return;
            pushing = true;
            try {
                field.setText(p.value());
                field.setSelection(p.selMin(), p.selMax());
            } finally { pushing = false; }
        }

        @Override public void close(TextPrompt p) {
            if (field == null || bound != p) return;
            bound = null;
            android.view.inputmethod.InputMethodManager imm = (android.view.inputmethod.InputMethodManager)
                    getSystemService(INPUT_METHOD_SERVICE);
            if (imm != null) imm.hideSoftInputFromWindow(field.getWindowToken(), 0);
            pushing = true;
            try { field.setText(""); } finally { pushing = false; }
            field.clearFocus();
            field.setVisibility(android.view.View.GONE);
            if (sim != null) sim.requestFocus();
            hideBars();
        }

        @Override public boolean high() { return true; }
    }

    /** Discord mobile deep links are accepted only for a validated room code and after user consent. */
    void onDiscordJoinSecret(String secret) {
        SocialJoinSecret.Decoded data = SocialJoinSecret.decode(secret);
        if (data == null || sim == null) return;
        if (pendingDiscordJoin != null) return;
        pendingDiscordJoin = secret;
        sim.showConfirm("Discord game invitation",
                "Join multiplayer galaxy " + Net.showRelay(data.roomCode)
                        + "? Your current game will be saved before switching.",
                "Join", "Cancel", () -> {
                    pendingDiscordJoin = null;
                    try { sim.saveGame(); }
                    catch (RuntimeException ex) { sim.toast("Could not save the current game"); return; }
                    sim.toTitle();
                    if (!data.relayAddr.isEmpty()) Net.relayAddr = data.relayAddr;
                    else sim.loadRelay();
                    sim.joinRelay(data.roomCode);
                }, () -> pendingDiscordJoin = null);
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

    /** a ".ssworld" opened with the game: read beside it, as it may come from the internet */
    private boolean openWorld(android.content.Intent intent) {
        android.net.Uri from = intent.getData();
        if (from == null || !android.content.Intent.ACTION_VIEW.equals(intent.getAction())
                || !"content".equals(from.getScheme()) && !"file".equals(from.getScheme())) return false;
        if ("file".equals(from.getScheme()) && String.valueOf(from.getPath()).startsWith(getFilesDir().getParent())) return true; // another app has no business there
        intent.setData(null);
        new Thread(() -> {
            byte[] file = null;
            try (java.io.InputStream in = getContentResolver().openInputStream(from)) {
                java.io.ByteArrayOutputStream out = new java.io.ByteArrayOutputStream();
                byte[] buf = new byte[16384];
                for (int n; (n = in.read(buf)) > 0 && out.size() <= WorldFiles.MAX_BYTES; ) out.write(buf, 0, n);
                if (out.size() <= WorldFiles.MAX_BYTES) file = out.toByteArray();
            } catch (java.io.IOException | RuntimeException e) {
                SolarSimLog.log("Client", "WARN", "Could not read a world file: " + e.getClass().getSimpleName());
            }
            byte[] read = file;
            runOnUiThread(() -> {
                if (sim == null) return;
                if (read == null) sim.toast("This world can't be read");
                else sim.openWorldFile(read);
            });
        }, "world-file").start();
        return true;
    }

    private void handleDiscordIntent(android.content.Intent intent) {
        if (intent == null) return;
        if (sim != null && openWorld(intent)) return;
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
        if (this.pads != null && this.pads.key(code, e, true)) return true;
        // a real keyboard, not the on-screen one; keys the game has no use for (volume, the phone's own) change nothing
        if (this.sim != null && e.getDevice() != null && !e.getDevice().isVirtual() && !Controls.keyName(Controls.canon(code)).isEmpty())
            this.sim.controls.use(Controls.KEYBOARD);
        if (this.sim != null && this.sim.pc.key(code, e, true)) return true;
        return super.onKeyDown(code, e);
    }

    @Override // android.app.Activity
    public boolean onKeyUp(int code, android.view.KeyEvent e) {
        if (this.pads != null && this.pads.key(code, e, false)) return true;
        if (this.sim != null && this.sim.pc.key(code, e, false)) return true;
        return super.onKeyUp(code, e);
    }

    @Override // android.app.Activity: controller sticks, and the mouse wheel
    public boolean dispatchGenericMotionEvent(android.view.MotionEvent e) {
        if (this.pads != null && this.pads.motion(e)) return true;
        if (this.sim != null && e.getActionMasked() == android.view.MotionEvent.ACTION_SCROLL) this.sim.controls.use(Controls.KEYBOARD);
        return super.dispatchGenericMotionEvent(e);
    }

    @Override // android.app.Activity: fingers have no keys or buttons to show, a mouse goes with the keyboard
    public boolean dispatchTouchEvent(android.view.MotionEvent e) {
        if (this.sim != null && e.getActionMasked() == android.view.MotionEvent.ACTION_DOWN)
            this.sim.controls.use(e.getToolType(0) == android.view.MotionEvent.TOOL_TYPE_MOUSE ? Controls.KEYBOARD : Controls.TOUCH);
        if (this.sim != null) {
            int what = e.getActionMasked();
            this.sim.pad.pointerHeld = what != android.view.MotionEvent.ACTION_UP && what != android.view.MotionEvent.ACTION_CANCEL;
        }
        return super.dispatchTouchEvent(e);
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
                && !"https://accounts.notaglitch.net/account.html".equals(address)
                && !Benchmark.isPageUrl(address)) return false;
        try {
            startActivity(new android.content.Intent(android.content.Intent.ACTION_VIEW,
                    android.net.Uri.parse(address)));
            return true;
        } catch (RuntimeException ignored) { return false; }
    }

    @Override
    protected void onActivityResult(int requestCode, int resultCode, android.content.Intent data) {
        super.onActivityResult(requestCode, resultCode, data);
        if (requestCode == AndroidModBackend.REQ_IMPORT_MOD && resultCode == RESULT_OK && data != null && data.getData() != null) {
            android.net.Uri uri = data.getData();
            try (java.io.InputStream is = getContentResolver().openInputStream(uri)) {
                if (is == null) return;
                java.io.ByteArrayOutputStream baos = new java.io.ByteArrayOutputStream();
                byte[] buf = new byte[8192];
                int n;
                while ((n = is.read(buf)) >= 0) baos.write(buf, 0, n);
                byte[] bytes = baos.toByteArray();
                net.notaglitch.solarsim.sandbox.ModArchiveInspector.InspectionResult res =
                        net.notaglitch.solarsim.sandbox.ModArchiveInspector.inspect(bytes, false, true);
                if (!res.passed()) {
                    String err = res.violations().isEmpty() ? "Invalid archive" : res.violations().get(0).toString();
                    if (sim != null) {
                        sim.modsUi.statusBanner = "Rejected: " + err;
                        sim.toast("Mod blocked by sandbox: " + err);
                    }
                    return;
                }
                java.io.File out = new java.io.File(new java.io.File(getFilesDir(), "mods"), res.manifest().id() + "-" + res.manifest().version() + ".ssmod");
                out.getParentFile().mkdirs();
                try (java.io.FileOutputStream fos = new java.io.FileOutputStream(out)) {
                    fos.write(bytes);
                }
                net.notaglitch.SolarSim.mods.ModManager mgr = net.notaglitch.SolarSim.mods.ModManager.get();
                if (mgr != null) mgr.scanInstalledMods();
                if (sim != null) {
                    sim.modsUi.statusBanner = "Imported " + res.manifest().name();
                    sim.toast("Imported mod: " + res.manifest().name());
                }
            } catch (Exception ex) {
                if (sim != null) sim.toast("Failed to import mod: " + ex.getMessage());
            }
        }
    }

    @Override // com.solarsim.SimView.Host
    public void quit() {
        finish();
    }
}
