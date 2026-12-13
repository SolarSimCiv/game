package net.notaglitch.SolarSim;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.Intent;
import android.os.Build;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.os.SystemClock;
import android.util.Log;
import android.widget.EditText;

import java.io.File;
import java.io.FileOutputStream;
import java.io.InputStream;
import java.io.OutputStream;

/**
 * The XR host (quest and androidXr flavors): runs the same SimView as the flat game, without a window, on a
 * fixed-rate loop on the main thread. Each tick: apply XR input, tickSimulation(), pack the world snapshot for the
 * native renderer, bake a planet surface or two, and (at half rate) redraw the HUD panel. The native side renders on
 * its own thread at the headset's 72-90 Hz.
 *
 * If XR can't start (no runtime, no native library), it falls back to the flat MainActivity, which runs as a 2D panel.
 */
public class XrActivity extends Activity implements SimView.Host, XrInputBridge.Host {
    private static final String TAG = "SolarSimXR";
    private static final long TICK_MS = 16;          // ~60 Hz game ticks, like the flat view on a phone

    private SimView sim;
    private XrHudSurface hud;
    private XrWorldPacker packer;
    private XrInputBridge input;
    private final XrSpatialAudio audio = new XrSpatialAudio();
    private long handle;
    private boolean ticking;
    private int tickCount;
    private int mode = XrNative.MODE_VR_OBSERVATORY;
    private final Handler loop = new Handler(Looper.getMainLooper());
    private final Runnable tick = new Runnable() {
        public void run() {
            if (!ticking) return;
            long t0 = SystemClock.uptimeMillis();
            step();
            loop.postAtTime(this, t0 + TICK_MS);
        }
    };

    /**
     * Android XR makes hand tracking a runtime permission (Quest's is granted at install). Asked for once at start;
     * the native side keeps retrying its hand trackers, so hands appear as soon as it's granted.
     */
    private void requestHandTracking() {
        final String perm = "android.permission.HAND_TRACKING";
        if (Build.VERSION.SDK_INT < 23) return;
        try {
            String[] declared = getPackageManager().getPackageInfo(getPackageName(), android.content.pm.PackageManager.GET_PERMISSIONS).requestedPermissions;
            if (declared == null || !java.util.Arrays.asList(declared).contains(perm)) return;
            if (checkSelfPermission(perm) != android.content.pm.PackageManager.PERMISSION_GRANTED) requestPermissions(new String[]{perm}, 7);
        } catch (Exception e) {
            Log.w("SolarSimXR", "hand tracking permission: " + e);
        }
    }

    @Override
    protected void onCreate(Bundle saved) {
        super.onCreate(saved);
        requestHandTracking();
        if (!XrNative.load()) {
            Log.w(TAG, "no XR library: running flat", XrNative.loadError());
            flat();
            return;
        }
        if (saved == null) TitleGalaxy.reroll();
        getWindow().addFlags(128); // keep the screen on
        boolean low = isQuest2();
        // the HUD panel: 1600 x 1000 at 1.5 (Quest 2: 1280 x 800 at 1.2), laid out like a landscape tablet
        int hudW = low ? 1280 : 1600, hudH = low ? 800 : 1000;
        sim = new SimView(XrHudSurface.hudContext(this, low ? 1.2f : 1.5f));
        sim.setHost(this);
        sim.poster = loop::post; // no window: replies from the network threads come back through the main looper
        sim.platformHooks.setServices(PlatformServicesFactory.create(this));
        hud = new XrHudSurface(sim, hudW, hudH);
        packer = new XrWorldPacker(low);
        input = new XrInputBridge(sim, hud, this);
        int flags = low ? XrNative.CREATE_LOW_QUALITY : 0;
        if (BuildConfig.DEBUG) flags |= XrNative.CREATE_DEBUG;
        handle = XrNative.nativeCreate(this, flags, tableModel());
        if (handle == 0 || !XrNative.nativeStart(handle)) {
            Log.w(TAG, "XR didn't start: running flat");
            flat();
        }
    }

    @Override
    protected void onResume() {
        super.onResume();
        if (sim == null) return;
        sim.setRunning(true);
        ticking = true;
        loop.removeCallbacks(tick);
        loop.post(tick);
    }

    @Override
    protected void onPause() {
        super.onPause();
        if (sim == null) return;
        ticking = false;
        loop.removeCallbacks(tick);
        sim.setRunning(false);
    }

    @Override
    protected void onDestroy() {
        ticking = false;
        loop.removeCallbacks(tick);
        if (handle != 0) {
            XrNative.nativeDestroy(handle, null);
            handle = 0;
        }
        if (sim != null) {
            audio.reset();
            Net.stop();
            netLock(false);
        }
        super.onDestroy();
    }

    private void step() {
        int state = XrNative.nativeGetState(handle);
        if (state == XrNative.STATE_FAILED) {
            flat();
            return;
        }
        input.drain(handle);
        int kind = XrWorldPacker.tick(sim);
        int len = packer.pack(sim);
        XrNative.nativeSubmitWorld(handle, packer.buffer(), len);
        packer.bakeTextures(sim, handle, packer.pendingBakes() > 8 ? 2 : 1);
        if ((tickCount++ & 1) == 0) { // the HUD at 30 Hz: menus don't need more, and it saves a 4 MB copy
            hud.render(kind);
            hud.upload(handle);
        }
        audio.update(handle, sim);
        if (sim.platformHooks.services() instanceof JoinIntents) {
            String lobby = ((JoinIntents) sim.platformHooks.services()).takeJoinIntent();
            if (lobby != null) joinLobby(lobby);
        }
    }

    /** an accepted platform invite: "relay|room" */
    private void joinLobby(String lobby) {
        int bar = lobby.indexOf('|');
        if (bar <= 0 || bar == lobby.length() - 1) return;
        String relay = lobby.substring(0, bar), room = lobby.substring(bar + 1);
        if (!relay.equals(Net.relayAddr)) Net.relayAddr = relay;
        sim.joinRelay(room);
    }

    /** the war table model: assets/models/table.glb, copied out once so the native side can read it as a file */
    private String tableModel() {
        File out = new File(getFilesDir(), "table.glb");
        try (InputStream in = getAssets().open("models/table.glb")) {
            if (!out.exists() || out.length() != in.available()) {
                try (OutputStream o = new FileOutputStream(out)) {
                    byte[] b = new byte[64 * 1024];
                    for (int n; (n = in.read(b)) > 0; ) o.write(b, 0, n);
                }
            }
            return out.getAbsolutePath();
        } catch (java.io.IOException noModel) {
            return ""; // the procedural table
        }
    }

    private static boolean isQuest2() {
        String m = (Build.MODEL == null ? "" : Build.MODEL).toLowerCase(java.util.Locale.US);
        return m.contains("quest 2") || m.equals("quest") || "hollywood".equalsIgnoreCase(Build.DEVICE);
    }

    private void flat() {
        if (isFinishing()) return;
        startActivity(new Intent(this, MainActivity.class));
        finish();
    }

    // ---- XrInputBridge.Host ----

    @Override
    public void onMenuButton() {
        if (!sim.onBack()) sim.menuOpen = !sim.menuOpen; // back out of a card, or open / close the game menu
    }

    @Override
    public void onToggleAr() {
        // VR observatory -> AR on a real table -> AR free scale -> back to VR
        mode = (mode + 1) % 3;
        XrNative.nativeSetMode(handle, mode);
        sim.toast(mode == XrNative.MODE_VR_OBSERVATORY ? "Observatory" : mode == XrNative.MODE_AR_TABLETOP
                ? "Passthrough: the system sits on the table · B / Y to snap it back" : "Passthrough: grab with both hands to scale up to room size");
    }

    @Override
    public void onSession(int event) {
        if (event == XrNative.SESSION_EXIT) finish();
        else if (event == XrNative.SESSION_LOST) flat();
    }

    // ---- SimView.Host ----

    @Override
    public void editText(String title, String value, SimView.TextCallback cb) {
        editText(title, value, cb, false);
    }

    @Override
    public void editNumber(String title, String value, SimView.TextCallback cb) {
        editText(title, value, cb, true);
    }

    /** the system keyboard: Quest and Android XR show it as a panel over the scene */
    private void editText(String title, String value, final SimView.TextCallback cb, boolean number) {
        final EditText e = new EditText(this);
        e.setInputType(number ? 2 : 8193);
        e.setSingleLine(true);
        e.setText(value);
        e.setSelectAllOnFocus(true);
        new AlertDialog.Builder(this).setTitle(title).setView(e)
                .setPositiveButton("OK", (d, w) -> cb.done(e.getText().toString()))
                .setNegativeButton("Cancel", null).show();
    }

    private android.net.wifi.WifiManager.MulticastLock mlock;

    @Override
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

    @Override
    public void quit() {
        finish();
    }
}
