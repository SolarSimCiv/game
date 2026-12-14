package net.notaglitch.SolarSim;

import android.app.Activity;
import android.content.ClipData;
import android.content.ClipboardManager;
import android.content.Context;
import android.content.SharedPreferences;
import android.graphics.Color;
import android.view.View;
import android.widget.Button;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

import java.io.PrintWriter;
import java.io.StringWriter;

/**
 * Keeps the last crash so it can be read on the phone: when the game crashes, the error is written down before the app
 * closes, and the next launch shows it on a plain screen (no game code involved) with Copy and Continue.
 */
final class CrashReport {
    private static final String PREFS = "solarsim.crash", KEY = "last";

    private CrashReport() {
    }

    /** record any crash from now on; the system's own handler still runs afterwards */
    static void install(final Context ctx) {
        final Thread.UncaughtExceptionHandler prev = Thread.getDefaultUncaughtExceptionHandler();
        Thread.setDefaultUncaughtExceptionHandler(new Thread.UncaughtExceptionHandler() {
            public void uncaughtException(Thread t, Throwable e) {
                try {
                    StringWriter sw = new StringWriter();
                    e.printStackTrace(new PrintWriter(sw));
                    String text = "Solar Sim " + BuildConfig.VERSION_NAME + " · Android " + android.os.Build.VERSION.RELEASE
                            + " (API " + android.os.Build.VERSION.SDK_INT + ") · " + android.os.Build.MANUFACTURER + " " + android.os.Build.MODEL
                            + "\nthread: " + t.getName() + "\n\n" + sw;
                    if (text.length() > 12000) text = text.substring(0, 12000);
                    SolarSimLog.log("Crash","ERROR",text);
                    ctx.getSharedPreferences(PREFS, 0).edit().putString(KEY, text).commit();
                } catch (Throwable ignored) {
                }
                if (prev != null) prev.uncaughtException(t, e);
                else System.exit(2);
            }
        });
    }

    /** the crash the last run left behind, or null */
    static String pending(Context ctx) {
        return ctx.getSharedPreferences(PREFS, 0).getString(KEY, null);
    }

    /** show the last crash; Continue clears it and starts the game */
    static void show(final Activity a, final String text, final Runnable onContinue) {
        LinearLayout col = new LinearLayout(a);
        col.setOrientation(LinearLayout.VERTICAL);
        col.setBackgroundColor(0xFF0B0E18);
        int pad = (int) (16 * a.getResources().getDisplayMetrics().density);
        col.setPadding(pad, pad * 2, pad, pad);
        TextView head = new TextView(a);
        head.setText("Solar Sim crashed last time.\nTap Copy and paste the report to the developer, then Continue.");
        head.setTextColor(Color.WHITE);
        head.setTextSize(16);
        col.addView(head);
        LinearLayout row = new LinearLayout(a);
        row.setOrientation(LinearLayout.HORIZONTAL);
        Button copy = new Button(a);
        copy.setText("Copy report");
        copy.setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) {
                ClipboardManager cm = (ClipboardManager) a.getSystemService(Context.CLIPBOARD_SERVICE);
                if (cm != null) cm.setPrimaryClip(ClipData.newPlainText("Solar Sim crash", text));
                ((Button) v).setText("Copied");
            }
        });
        Button go = new Button(a);
        go.setText("Continue");
        go.setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) {
                SharedPreferences.Editor ed = a.getSharedPreferences(PREFS, 0).edit();
                ed.remove(KEY).commit();
                onContinue.run();
            }
        });
        row.addView(copy);
        row.addView(go);
        col.addView(row);
        ScrollView sc = new ScrollView(a);
        TextView body = new TextView(a);
        body.setText(text);
        body.setTextColor(0xFFFFB0A0);
        body.setTextSize(11);
        body.setTextIsSelectable(true);
        sc.addView(body);
        col.addView(sc, new LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, 0, 1f));
        a.setContentView(col);
    }
}
