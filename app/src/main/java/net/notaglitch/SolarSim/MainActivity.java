package net.notaglitch.SolarSim;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.DialogInterface;
import android.os.Bundle;
import android.widget.EditText;

public class MainActivity extends Activity implements SimView.Host {
    /** writes saves beside the game, which would stand still for it */
    private static final java.util.concurrent.Executor SAVING = java.util.concurrent.Executors.newSingleThreadExecutor(r -> {
        Thread t = new Thread(r, "saving");
        t.setDaemon(true);
        return t;
    });
    private SimView sim;

    @Override // android.app.Activity
    protected void onCreate(final Bundle bundle) {
        super.onCreate(bundle);
        SolarSimLog.install(new java.io.File(getFilesDir(),"logs"),"SolarSim Android client");
        SolarSimLog.log("Client","INFO","Starting Android Alpha "+BuildConfig.VERSION_NAME);
        SaveFolders.writer = SAVING;
        SaveFolders.sync = out -> out.getFD().sync();
        CrashReport.install(getApplicationContext()); // before any game code: a crash is kept and shown on the next launch
        getWindow().addFlags(128);
        String crash = CrashReport.pending(this);
        if (crash != null) {
            CrashReport.show(this, crash, new Runnable() {
                public void run() {
                    startGame(bundle);
                }
            });
            return;
        }
        startGame(bundle);
    }

    private void startGame(Bundle bundle) {
        if (bundle == null) TitleGalaxy.reroll(); // a new galaxy behind the menu each launch
        this.sim = new SimView(this);
        this.sim.loadingScreens = !"off".equals(System.getProperty("solarsim.loadingScreens")); // off: tests that play on from the next frame
        this.sim.setHost(this);
        if (pads != null) pads.close();
        this.pads = new AndroidPads(this, this.sim);
        this.strip = new PadStrip(this, this.sim);
        this.sim.platformHooks.setServices(PlatformServicesFactory.create(this)); // per store flavor: Play Games or none
        setContentView(this.sim);
        addContentView(this.strip, new android.widget.FrameLayout.LayoutParams(android.widget.FrameLayout.LayoutParams.MATCH_PARENT, 0, android.view.Gravity.BOTTOM));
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
        if (pads != null) pads.close();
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

    /** no cutouts are asked for here */
    android.graphics.RectF screenInsets() {
        return null;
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

    @Override // com.solarsim.SimView.Host
    public void quit() {
        finish();
    }
}
