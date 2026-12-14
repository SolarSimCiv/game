package net.notaglitch.SolarSim;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.DialogInterface;
import android.os.Bundle;
import android.widget.EditText;

/* JADX INFO: loaded from: /tmp/claude-0/s/898699046461/scratchpad/tools/jadxproj/../../apk/x/classes.dex */
public class MainActivity extends Activity implements SimView.Host {
    private SimView sim;

    @Override // android.app.Activity
    protected void onCreate(final Bundle bundle) {
        super.onCreate(bundle);
        SolarSimLog.install(getFilesDir().toPath().resolve("logs"),"SolarSim Android client");
        SolarSimLog.log("Client","INFO","Starting Android Alpha "+BuildConfig.VERSION_NAME);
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
        this.sim.setHost(this);
        this.sim.platformHooks.setServices(PlatformServicesFactory.create(this)); // per store flavor: Play Games or none
        setContentView(this.sim);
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
        if (this.sim != null && this.sim.pc.key(code, e, true)) return true;
        return super.onKeyDown(code, e);
    }

    @Override // android.app.Activity
    public boolean onKeyUp(int code, android.view.KeyEvent e) {
        if (this.sim != null && this.sim.pc.key(code, e, false)) return true;
        return super.onKeyUp(code, e);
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
