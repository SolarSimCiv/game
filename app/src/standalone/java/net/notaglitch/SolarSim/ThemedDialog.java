package net.notaglitch.SolarSim;

import android.app.Activity;
import android.app.Dialog;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.view.Gravity;
import android.view.View;
import android.view.Window;
import android.widget.Button;
import android.widget.LinearLayout;
import android.widget.TextView;

/**
 * Android-only: SolarSim's own message popup, used instead of AlertDialog (whose grey system panel and
 * button bar do not match the launcher or the game). Same look as the launcher's Build information box:
 * a dark rounded card, a bold heading over a divider, and rounded buttons (the confirming one filled).
 * Standalone flavor only (the CDN updater); the game itself draws its popups in-game (TextPrompt).
 */
final class ThemedDialog {
    private static final int CARD = 0xFF191A32, DIVIDER = 0xFF504575, PURPLE = 0xFF725AC7,
            SECOND = 0xFF2A2B48, BODY = 0xFFE7E0FA;

    private ThemedDialog() {}

    /** a message with one OK button */
    static Dialog message(Activity a, String title, String message) {
        return show(a, title, message, "OK", null, null, null);
    }

    /**
     * Shows a popup. {@code onPositive} runs on the filled button; {@code onNegative} runs on the second
     * button and when the popup is dismissed with Back or a tap outside (as an AlertDialog's cancel did).
     * {@code negative} null shows a single button.
     */
    static Dialog show(Activity a, String title, String message, String positive, Runnable onPositive,
                       String negative, Runnable onNegative) {
        if (a == null || a.isFinishing() || (android.os.Build.VERSION.SDK_INT >= 17 && a.isDestroyed())) return null;
        LinearLayout content = new LinearLayout(a);
        content.setOrientation(LinearLayout.VERTICAL);
        content.setPadding(dp(a, 26), dp(a, 18), dp(a, 26), dp(a, 20));
        content.setBackground(rounded(CARD, dp(a, 18), 0));

        if (title != null && !title.isEmpty()) {
            TextView heading = text(a, title, 18, Color.WHITE, true);
            heading.setGravity(Gravity.CENTER_VERTICAL);
            LinearLayout.LayoutParams hp = new LinearLayout.LayoutParams(-1, -2);
            hp.bottomMargin = dp(a, 12);
            content.addView(heading, hp);
            View divider = new View(a);
            divider.setBackgroundColor(DIVIDER);
            LinearLayout.LayoutParams dv = new LinearLayout.LayoutParams(-1, dp(a, 1));
            dv.bottomMargin = dp(a, 15);
            content.addView(divider, dv);
        }
        if (message != null && !message.isEmpty()) {
            TextView body = text(a, message, 15, BODY, false);
            body.setLineSpacing(0, 1.15f);
            LinearLayout.LayoutParams bp = new LinearLayout.LayoutParams(-1, -2);
            bp.bottomMargin = dp(a, 20);
            content.addView(body, bp);
        }

        final Dialog dialog = new Dialog(a);
        final boolean[] answered = {false};
        LinearLayout row = new LinearLayout(a);
        row.setOrientation(LinearLayout.HORIZONTAL);
        if (negative != null) {
            Button no = button(a, negative, false);
            no.setOnClickListener(v -> { answered[0] = true; dialog.dismiss(); if (onNegative != null) onNegative.run(); });
            LinearLayout.LayoutParams np = new LinearLayout.LayoutParams(0, dp(a, 46), 1f);
            np.rightMargin = dp(a, 10);
            row.addView(no, np);
        }
        Button yes = button(a, positive == null ? "OK" : positive, true);
        yes.setOnClickListener(v -> { answered[0] = true; dialog.dismiss(); if (onPositive != null) onPositive.run(); });
        row.addView(yes, new LinearLayout.LayoutParams(0, dp(a, 46), 1f));
        content.addView(row, new LinearLayout.LayoutParams(-1, -2));

        // A plain Dialog avoids AlertDialog's rectangular inset panel and its system-drawn border.
        dialog.requestWindowFeature(Window.FEATURE_NO_TITLE);
        dialog.setContentView(content);
        dialog.setOnCancelListener(d -> { if (!answered[0] && onNegative != null) onNegative.run(); });
        dialog.setOnShowListener(ignored -> {
            Window w = dialog.getWindow();
            if (w == null) return;
            w.setBackgroundDrawableResource(android.R.color.transparent);
            int available = a.getResources().getDisplayMetrics().widthPixels - dp(a, 32);
            w.setLayout(Math.min(dp(a, 440), available), -2);
        });
        dialog.show();
        return dialog;
    }

    private static Button button(Activity a, String label, boolean primary) {
        Button b = new Button(a);
        b.setAllCaps(false);
        b.setText(label);
        b.setTextSize(14);
        b.setTypeface(Typeface.DEFAULT, Typeface.BOLD);
        b.setTextColor(Color.WHITE);
        b.setBackground(primary ? rounded(PURPLE, dp(a, 10), 0) : rounded(SECOND, dp(a, 10), DIVIDER));
        b.setStateListAnimator(null);
        return b;
    }

    private static GradientDrawable rounded(int color, float px, int stroke) {
        GradientDrawable d = new GradientDrawable();
        d.setColor(color);
        d.setCornerRadius(px);
        if (stroke != 0) d.setStroke(1, stroke);
        return d;
    }

    private static int dp(Activity a, int units) {
        return (int) (units * a.getResources().getDisplayMetrics().density + .5f);
    }

    private static TextView text(Activity a, String value, int size, int color, boolean bold) {
        TextView t = new TextView(a);
        t.setText(value);
        t.setTextColor(color);
        t.setTextSize(size);
        if (bold) t.setTypeface(Typeface.DEFAULT, Typeface.BOLD);
        return t;
    }
}
