package net.notaglitch.SolarSim;

import android.graphics.Canvas;
import android.graphics.LinearGradient;
import android.graphics.Paint;
import android.graphics.RectF;
import android.graphics.Shader;
import android.graphics.Typeface;
import java.util.function.Consumer;

/** The game's own text prompt (TextPrompt), for a single line: the same box, colors, sizes and keys. Keep the two alike. */
final class NamePrompt {
    static final int MAX_LEN = 24;
    // SolarSimTheme's own colors
    private static final int NAVY = 0xff0a0c28, SURFACE = 0xff0d1033, CARD = 0xb8121642, BORDER = 0x735a6eaa, TEXT = 0xffffffff, MUTED_TEXT = 0xff8f9bc7,
            SOLAR = 0xffff9817, SOLAR_LIGHT = 0xffffe678, ACTION_END = 0xffc76a00;

    /** a phone's keyboard: it types into a hidden field, which is mirrored here through fromIme */
    interface Ime {
        void open(NamePrompt p);
        /** the prompt changed its own text or selection: push it into the field */
        void update(NamePrompt p);
        void close(NamePrompt p);
    }

    private final String title;
    private final Ime ime;
    private final Consumer<String> done;
    private final Runnable gone;
    final StringBuilder text = new StringBuilder();
    int caret, anchor; // the selection runs between anchor and caret
    private boolean closed;
    private int pressed = -1;
    private long blink = System.currentTimeMillis();
    private float scrollX, dp = 1;

    private static final int B_FIELD = 0, B_OK = 1, B_CANCEL = 2;
    final RectF box = new RectF(), field = new RectF(), ok = new RectF(), cancel = new RectF();
    private final Paint fill = new Paint(Paint.ANTI_ALIAS_FLAG), ink = new Paint(Paint.ANTI_ALIAS_FLAG);

    /** ime: null where keys come straight from a keyboard. gone: called once it has closed, before done */
    NamePrompt(String title, String initial, Ime ime, Consumer<String> done, Runnable gone) {
        this.title = title;
        this.ime = ime;
        this.done = done;
        this.gone = gone;
        text.append(clean(initial));
        caret = text.length(); // starts all selected
        ink.setTypeface(Typeface.DEFAULT);
    }

    // ---- editing ----
    int selMin() { return Math.min(anchor, caret); }
    int selMax() { return Math.max(anchor, caret); }
    boolean hasSelection() { return anchor != caret; }
    String value() { return text.toString(); }
    String selected() { return text.substring(selMin(), selMax()); }

    private static String clean(String s) {
        StringBuilder out = new StringBuilder(s.length());
        for (int i = 0; i < s.length(); i++) {
            char c = s.charAt(i);
            if (c == '\n' || c == '\r' || c == '\t') c = ' ';
            if (c >= 32 && c != 127) out.append(c);
        }
        return out.toString();
    }

    /** type or paste: replaces the selection */
    void insert(String s) {
        if (closed || s == null) return;
        String add = clean(s);
        int a = selMin(), b = selMax();
        text.delete(a, b);
        add = add.substring(0, Math.min(add.length(), Math.max(0, MAX_LEN - text.length())));
        text.insert(a, add);
        caret = anchor = a + add.length();
        changed(true);
    }

    void backspace() {
        if (closed) return;
        if (hasSelection()) insert("");
        else if (caret > 0) { text.deleteCharAt(caret - 1); caret = anchor = caret - 1; changed(true); }
    }

    void deleteForward() {
        if (closed) return;
        if (hasSelection()) insert("");
        else if (caret < text.length()) { text.deleteCharAt(caret); changed(true); }
    }

    void move(int to, boolean select) {
        caret = Math.max(0, Math.min(text.length(), to));
        if (!select) anchor = caret;
        changed(true);
    }

    void left(boolean select) { move(!select && hasSelection() ? selMin() : caret - 1, select); }
    void right(boolean select) { move(!select && hasSelection() ? selMax() : caret + 1, select); }
    void selectAll() { anchor = 0; caret = text.length(); changed(true); }

    /** the hidden field changed */
    void fromIme(CharSequence s, int selStart, int selEnd) {
        if (closed) return;
        text.setLength(0);
        text.append(s == null ? "" : s);
        if (text.length() > MAX_LEN) text.setLength(MAX_LEN);
        int n = text.length();
        anchor = Math.max(0, Math.min(n, selStart < 0 ? n : selStart));
        caret = Math.max(0, Math.min(n, selEnd < 0 ? n : selEnd));
        changed(false);
    }

    private void changed(boolean pushToIme) {
        blink = System.currentTimeMillis();
        if (pushToIme && ime != null) ime.update(this);
    }

    void show() { if (ime != null) ime.open(this); }

    void ok() {
        if (closed) return;
        String out = value();
        cancel();
        done.accept(out);
    }

    void cancel() {
        if (closed) return;
        closed = true;
        if (ime != null) ime.close(this);
        gone.run();
    }

    // ---- touch ----
    void down(float x, float y) {
        pressed = hit(x, y);
        if (pressed == B_FIELD) caretAt(x);
    }

    void drag(float x) {
        if (pressed != B_FIELD) return;
        int keep = anchor;
        caretAt(x);
        anchor = keep;
        changed(true);
    }

    void up(float x, float y) {
        int was = pressed;
        pressed = -1;
        if (was < 0 || was != hit(x, y)) return;
        if (was == B_OK) ok();
        else if (was == B_CANCEL) cancel();
        else show(); // brings the soft keyboard back
    }

    void release() { pressed = -1; }

    private int hit(float x, float y) {
        if (ok.contains(x, y)) return B_OK;
        if (cancel.contains(x, y)) return B_CANCEL;
        float slop = 6 * dp;
        return x >= field.left - slop && x <= field.right + slop && y >= field.top - slop && y <= field.bottom + slop ? B_FIELD : -1;
    }

    private void caretAt(float x) {
        ink.setTextSize(15 * dp);
        float rel = x - (field.left + 12 * dp) + scrollX, bestD = Float.MAX_VALUE;
        int best = 0;
        for (int i = 0; i <= text.length(); i++) {
            float d = Math.abs(ink.measureText(text.substring(0, i)) - rel);
            if (d < bestD) { bestD = d; best = i; }
        }
        caret = anchor = best;
        changed(true);
    }

    // ---- drawing ----
    /** dp: the size of a unit; safeTop: what the system's bar covers */
    void draw(Canvas c, float w, float h, float dp, float safeTop) {
        this.dp = dp;
        fill.setShader(null);
        fill.setStyle(Paint.Style.FILL);
        fill.setColor(0xBD04050F);
        c.drawRect(0, 0, w, h, fill);

        float bw = Math.min(w - 32 * dp, 460 * dp), pad = 20 * dp, titleSize = 16 * dp, lineH = titleSize * 1.3f, fieldH = 44 * dp, btnH = 42 * dp;
        boolean high = ime != null;
        float under = (high ? 12 : 22) * dp, bh = pad + lineH + 12 * dp + fieldH + under + btnH + pad, left = (w - bw) / 2;
        float top = high ? Math.max(12 * dp + safeTop, Math.min(h * 0.08f, h * 0.5f - bh)) : Math.max(12 * dp, (h - bh) / 2); // above a soft keyboard
        box.set(left, top, left + bw, top + bh);
        fill.setColor(SURFACE);
        c.drawRoundRect(box, 16 * dp, 16 * dp, fill);
        stroke(c, box, 16 * dp, BORDER, 1);

        ink.setFakeBoldText(true);
        ink.setTextSize(titleSize);
        ink.setTextAlign(Paint.Align.LEFT);
        ink.setColor(TEXT);
        c.drawText(title, left + pad, top + pad + titleSize, ink);
        ink.setFakeBoldText(false);

        float fy = top + pad + lineH + 12 * dp;
        field.set(left + pad, fy, left + bw - pad, fy + fieldH);
        fill.setColor(NAVY);
        c.drawRoundRect(field, 10 * dp, 10 * dp, fill);
        stroke(c, field, 10 * dp, SOLAR, 1.5f);
        drawField(c);

        float by = field.bottom + under;
        if (!high) {
            ink.setTextSize(11 * dp);
            ink.setColor(MUTED_TEXT);
            ink.setTextAlign(Paint.Align.LEFT);
            c.drawText("Enter to confirm \u00b7 Esc to cancel", field.left + 2 * dp, field.bottom + 15 * dp, ink);
        }
        float gap = 10 * dp, half = (bw - 2 * pad - gap) / 2;
        cancel.set(left + pad, by, left + pad + half, by + btnH);
        ok.set(cancel.right + gap, by, left + bw - pad, by + btnH);
        button(c, cancel, "Cancel", false, pressed == B_CANCEL);
        button(c, ok, "OK", true, pressed == B_OK);
    }

    private void drawField(Canvas c) {
        String shown = value();
        ink.setTextSize(15 * dp);
        ink.setTextAlign(Paint.Align.LEFT);
        float pad = 12 * dp, inner = field.width() - 2 * pad;
        float caretX = ink.measureText(shown.substring(0, Math.min(caret, shown.length())));
        // keep the caret in view when the text is wider than the field
        if (caretX - scrollX > inner) scrollX = caretX - inner;
        if (caretX - scrollX < 0) scrollX = caretX;
        scrollX = Math.max(0, Math.min(scrollX, Math.max(0, ink.measureText(shown) - inner)));
        float baseX = field.left + pad - scrollX, baseY = field.centerY() + ink.getTextSize() * 0.35f;
        c.save();
        c.clipRect(field.left + pad * 0.5f, field.top, field.right - pad * 0.5f, field.bottom);
        if (hasSelection()) {
            float a = ink.measureText(shown.substring(0, selMin())), b = ink.measureText(shown.substring(0, selMax()));
            fill.setColor(0x80468cff);
            c.drawRect(baseX + a, field.top + 9 * dp, baseX + b, field.bottom - 9 * dp, fill);
        }
        ink.setColor(TEXT);
        c.drawText(shown, baseX, baseY, ink);
        if (((System.currentTimeMillis() - blink) / 530) % 2 == 0) {
            fill.setColor(SOLAR_LIGHT);
            c.drawRect(baseX + caretX - dp, field.top + 10 * dp, baseX + caretX + dp, field.bottom - 10 * dp, fill);
        }
        c.restore();
    }

    private void button(Canvas c, RectF r, String label, boolean primary, boolean down) {
        float rad = 12 * dp;
        fill.setStyle(Paint.Style.FILL);
        if (primary) {
            fill.setColor(SOLAR); // Android fades a gradient by the see-through border color left here
            fill.setShader(new LinearGradient(r.left, r.top, r.right, r.bottom, SOLAR, ACTION_END, Shader.TileMode.CLAMP));
            c.drawRoundRect(r, rad, rad, fill);
            fill.setShader(null);
        } else {
            fill.setColor(CARD);
            c.drawRoundRect(r, rad, rad, fill);
            stroke(c, r, rad, BORDER, 1);
        }
        if (down) {
            fill.setColor(0x33ffffff);
            c.drawRoundRect(r, rad, rad, fill);
        }
        ink.setTextAlign(Paint.Align.CENTER);
        ink.setFakeBoldText(primary);
        ink.setTextSize(15 * dp);
        ink.setColor(primary ? NAVY : TEXT);
        c.drawText(label, r.centerX(), r.centerY() + ink.getTextSize() * 0.35f, ink);
        ink.setFakeBoldText(false);
    }

    private void stroke(Canvas c, RectF r, float rad, int color, float width) {
        fill.setStyle(Paint.Style.STROKE);
        fill.setStrokeWidth(width * dp);
        fill.setColor(color);
        c.drawRoundRect(r, rad, rad, fill);
        fill.setStyle(Paint.Style.FILL);
    }
}
