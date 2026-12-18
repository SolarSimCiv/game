package net.notaglitch.SolarSim;

import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.RectF;
import android.view.MotionEvent;

import java.util.ArrayList;

/**
 * The game's own text prompt: a themed box drawn on the game canvas, used for every Host.editText,
 * editNumber and editPassword instead of a native dialog. It owns the text, the caret and the selection;
 * the platform feeds it keys (desktop) or mirrors a hidden IME field into it (Android, through {@link Ime}).
 * OK calls done(text). Cancel does what each prompt did before: nothing for text and numbers, done("")
 * for passwords.
 */
final class TextPrompt {
    static final int TEXT = 0, NUMBER = 1, PASSWORD = 2, CONFIRM = 3; // CONFIRM: a message and two buttons, no field
    static final int MAX_LEN = 256;

    /** the platform's keyboard: Android shows the soft keyboard and mirrors IME edits through {@link #fromIme} */
    interface Ime {
        void open(TextPrompt p);
        /** the prompt changed its own text or selection (a tap in the field): push it into the IME field */
        void update(TextPrompt p);
        void close(TextPrompt p);
        /** the box sits in the top half, clear of a soft keyboard */
        default boolean high() { return false; }
    }

    final SimView v;
    final String title;
    final int kind;
    final SimView.TextCallback cb;
    String message, okLabel, cancelLabel; // CONFIRM's text; button labels for any kind
    String hint; // greyed in the empty field
    Runnable onCancel;
    /** typed in place, in a field its owner draws (the chat's input line): no box, nothing dimmed, and touches
     *  outside the field go on to the game */
    boolean inline;
    private boolean passing; // this touch began outside an inline field: it isn't ours
    final StringBuilder text = new StringBuilder();
    int caret, anchor; // the selection runs between anchor and caret
    private boolean closed;
    private int pressed = -1; // B_* while a finger or the mouse is down on it
    private long blink = System.currentTimeMillis();
    private float scrollX;

    static final int B_FIELD = 0, B_OK = 1, B_CANCEL = 2;
    final RectF box = new RectF(), field = new RectF(), ok = new RectF(), cancel = new RectF();
    private final Paint fill = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint ink = new Paint(Paint.ANTI_ALIAS_FLAG);

    TextPrompt(SimView v, String title, String initial, int kind, SimView.TextCallback cb) {
        this.v = v;
        this.title = title == null || title.isEmpty() ? "Enter text" : title;
        this.kind = kind;
        this.cb = cb;
        if (kind != PASSWORD && initial != null) text.append(clean(initial));
        anchor = 0;
        caret = text.length(); // starts all selected, as the old dialogs did
        try { ink.setTypeface(SolarSimTheme.font(null)); } catch (RuntimeException ignored) { }
    }

    // ---- editing ----
    int selMin() { return Math.min(anchor, caret); }
    int selMax() { return Math.max(anchor, caret); }
    boolean hasSelection() { return anchor != caret; }
    String value() { return text.toString(); }

    private String clean(String s) {
        StringBuilder out = new StringBuilder(s.length());
        for (int i = 0; i < s.length(); i++) {
            char c = s.charAt(i);
            if (c == '\n' || c == '\r' || c == '\t') c = ' ';
            if (c < 32 || c == 127) continue;
            if (kind == NUMBER && (c < '0' || c > '9')) continue;
            out.append(c);
        }
        return out.toString();
    }

    /** type or paste: replaces the selection */
    void insert(String s) {
        if (closed || s == null) return;
        String add = clean(s);
        int a = selMin(), b = selMax();
        text.delete(a, b);
        int room = MAX_LEN - text.length();
        if (add.length() > room) add = add.substring(0, Math.max(0, room));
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

    /** the selected text, for copy and cut; never a password */
    String selected() { return kind == PASSWORD ? "" : text.substring(selMin(), selMax()); }

    /** Android: the hidden IME field changed */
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
        if (pushToIme && v.promptIme != null) v.promptIme.update(this);
        v.invalidate();
    }

    // ---- open and close ----
    boolean open() { return !closed; }

    void ok() {
        if (closed) return;
        String out = value();
        close();
        if (cb != null) cb.done(out);
    }

    void cancel() {
        if (closed) return;
        close();
        if (kind == PASSWORD && cb != null) cb.done(""); // the password prompts always answered; empty means cancelled
        if (onCancel != null) onCancel.run();
    }

    /** closes without answering: another prompt replaced this one */
    void close() {
        if (closed) return;
        closed = true;
        if (v.prompt == this) v.prompt = null;
        if (v.promptIme != null) v.promptIme.close(this);
        v.invalidate();
    }

    // ---- touch ----
    boolean touch(MotionEvent e) {
        float x = e.getX(), y = e.getY();
        if (inline) { // only the field is ours
            if (e.getActionMasked() == MotionEvent.ACTION_DOWN) passing = hit(x, y) != B_FIELD;
            boolean pass = passing;
            if (e.getActionMasked() == MotionEvent.ACTION_UP || e.getActionMasked() == MotionEvent.ACTION_CANCEL) passing = false;
            if (pass) return false;
        }
        switch (e.getActionMasked()) {
            case MotionEvent.ACTION_DOWN:
                pressed = hit(x, y);
                if (pressed == B_FIELD) caretAt(x);
                break;
            case MotionEvent.ACTION_MOVE:
                if (pressed == B_FIELD) { int keep = anchor; caretAt(x); anchor = keep; changed(true); }
                break;
            case MotionEvent.ACTION_UP:
                int was = pressed;
                pressed = -1;
                if (was >= 0 && was == hit(x, y)) {
                    if (was == B_OK) ok();
                    else if (was == B_CANCEL) cancel();
                    else if (v.promptIme != null) v.promptIme.open(this); // brings the soft keyboard back
                }
                break;
            case MotionEvent.ACTION_CANCEL:
                pressed = -1;
                break;
        }
        v.invalidate();
        return true; // the prompt is modal: nothing under it takes the touch
    }

    private int hit(float x, float y) {
        if (ok.contains(x, y)) return B_OK;
        if (cancel.contains(x, y)) return B_CANCEL;
        if (kind == CONFIRM) return -1;
        float slop = 6 * v.dp;
        if (x >= field.left - slop && x <= field.right + slop && y >= field.top - slop && y <= field.bottom + slop) return B_FIELD;
        return -1;
    }

    private void caretAt(float x) {
        String shown = shown();
        float pad = 12 * v.dp;
        float rel = x - (field.left + pad) + scrollX;
        int best = 0;
        float bestD = Float.MAX_VALUE;
        for (int i = 0; i <= shown.length(); i++) {
            float d = Math.abs(ink.measureText(shown.substring(0, i)) - rel);
            if (d < bestD) { bestD = d; best = i; }
        }
        caret = anchor = best;
        changed(true);
    }

    private String shown() {
        if (kind != PASSWORD) return value();
        StringBuilder b = new StringBuilder(text.length());
        for (int i = 0; i < text.length(); i++) b.append('\u2022');
        return b.toString();
    }

    // ---- drawing ----
    /** an inline prompt in the field its owner gives it, drawn by that owner (the chat draws its input line) */
    void drawInline(Canvas c, RectF where) {
        field.set(where);
        drawField(c, v.dp);
    }

    void draw(Canvas c) {
        if (inline) return; // its owner draws it, in place
        float dp = v.dp, w = v.getWidth(), h = v.getHeight();
        if (w <= 0 || h <= 0) return;
        fill.setShader(null);
        fill.setStyle(Paint.Style.FILL);
        fill.setColor(0xBD04050F);
        c.drawRect(0, 0, w, h, fill);

        float bw = Math.min(w - 32 * dp, 460 * dp), pad = 20 * dp;
        ink.setFakeBoldText(true);
        ink.setTextSize(16 * dp);
        ArrayList<String> lines = wrap(title, bw - 2 * pad);
        while (lines.size() > 4 && ink.getTextSize() > 11 * dp) { // long titles shrink before they grow the box
            ink.setTextSize(ink.getTextSize() - dp);
            lines = wrap(title, bw - 2 * pad);
        }
        float titleSize = ink.getTextSize(), lineH = titleSize * 1.3f;
        ink.setFakeBoldText(false);
        ink.setTextSize(14 * dp);
        ArrayList<String> body = new ArrayList<>();
        if (kind == CONFIRM && message != null)
            for (String para : message.split("\n")) body.addAll(wrap(para, bw - 2 * pad));
        float bodyH = body.size() * 14 * dp * 1.4f;
        ink.setFakeBoldText(true);
        ink.setTextSize(titleSize);
        float fieldH = kind == CONFIRM ? bodyH : 44 * dp, btnH = 42 * dp;
        boolean hints = (v.promptIme == null || !v.promptIme.high()) && kind != CONFIRM;
        float bh = pad + lines.size() * lineH + 12 * dp + fieldH + (hints ? 22 * dp : 12 * dp) + btnH + pad;
        float left = (w - bw) / 2, top;
        if (v.promptIme != null && v.promptIme.high()) top = Math.max(12 * dp, Math.min(h * 0.08f, h * 0.5f - bh)); // above the soft keyboard
        else top = Math.max(12 * dp, (h - bh) / 2);
        box.set(left, top, left + bw, top + bh);
        fill.setColor(SolarSimTheme.SURFACE);
        c.drawRoundRect(box, 16 * dp, 16 * dp, fill);
        stroke(c, box, 16 * dp, SolarSimTheme.BORDER, 1);

        ink.setTextAlign(Paint.Align.LEFT);
        ink.setColor(SolarSimTheme.TEXT);
        float y = top + pad + titleSize;
        for (String line : lines) { c.drawText(line, left + pad, y, ink); y += lineH; }
        ink.setFakeBoldText(false);

        float fy = top + pad + lines.size() * lineH + 12 * dp;
        field.set(left + pad, fy, left + bw - pad, fy + fieldH);
        if (kind == CONFIRM) {
            ink.setTextSize(14 * dp);
            ink.setColor(SolarSimTheme.SECONDARY_TEXT);
            float ly = fy + 14 * dp;
            for (String line : body) { c.drawText(line, left + pad, ly, ink); ly += 14 * dp * 1.4f; }
        } else {
            fill.setColor(SolarSimTheme.NAVY);
            c.drawRoundRect(field, 10 * dp, 10 * dp, fill);
            stroke(c, field, 10 * dp, SolarSimTheme.SOLAR, 1.5f);
            drawField(c, dp);
        }

        float by = field.bottom + (hints ? 22 * dp : 12 * dp);
        if (hints) {
            ink.setTextSize(11 * dp);
            ink.setColor(SolarSimTheme.MUTED_TEXT);
            ink.setTextAlign(Paint.Align.LEFT);
            c.drawText(kind == NUMBER ? "Numbers only · Enter to confirm · Esc to cancel" : "Enter to confirm · Esc to cancel",
                    field.left + 2 * dp, field.bottom + 15 * dp, ink);
        }
        float gap = 10 * dp, half = (bw - 2 * pad - gap) / 2;
        cancel.set(left + pad, by, left + pad + half, by + btnH);
        ok.set(cancel.right + gap, by, left + bw - pad, by + btnH);
        button(c, cancel, cancelLabel != null ? cancelLabel : "Cancel", false, pressed == B_CANCEL);
        button(c, ok, okLabel != null ? okLabel : kind == PASSWORD ? "Continue" : "OK", true, pressed == B_OK);
        if (v.running && kind != CONFIRM) v.postInvalidateOnAnimation(); // the caret blinks
    }

    private void drawField(Canvas c, float dp) {
        String shown = shown();
        ink.setTextSize(15 * dp);
        ink.setTextAlign(Paint.Align.LEFT);
        float pad = 12 * dp, inner = field.width() - 2 * pad;
        float caretX = ink.measureText(shown.substring(0, Math.min(caret, shown.length())));
        // keep the caret in view when the text is wider than the field
        if (caretX - scrollX > inner) scrollX = caretX - inner;
        if (caretX - scrollX < 0) scrollX = caretX;
        float full = ink.measureText(shown);
        scrollX = Math.max(0, Math.min(scrollX, Math.max(0, full - inner)));
        float baseX = field.left + pad - scrollX, baseY = field.centerY() + ink.getTextSize() * 0.35f;
        c.save();
        c.clipRect(field.left + pad * 0.5f, field.top, field.right - pad * 0.5f, field.bottom);
        if (hasSelection()) {
            float a = ink.measureText(shown.substring(0, selMin())), b = ink.measureText(shown.substring(0, selMax()));
            fill.setColor(0x80468cff);
            c.drawRect(baseX + a, field.top + 9 * dp, baseX + b, field.bottom - 9 * dp, fill);
        }
        if (shown.isEmpty() && hint != null && !hint.isEmpty()) {
            ink.setColor(SolarSimTheme.MUTED_TEXT);
            c.drawText(hint, field.left + pad, baseY, ink);
        }
        ink.setColor(SolarSimTheme.TEXT);
        c.drawText(shown, baseX, baseY, ink);
        if (((System.currentTimeMillis() - blink) / 530) % 2 == 0) {
            fill.setColor(SolarSimTheme.SOLAR_LIGHT);
            c.drawRect(baseX + caretX - dp, field.top + 10 * dp, baseX + caretX + dp, field.bottom - 10 * dp, fill);
        }
        c.restore();
    }

    private void button(Canvas c, RectF r, String label, boolean primary, boolean down) {
        float dp = v.dp, rad = 12 * dp;
        fill.setStyle(Paint.Style.FILL);
        if (primary) {
            fill.setShader(SolarSimTheme.primary(r.left, r.top, r.right, r.bottom));
            c.drawRoundRect(r, rad, rad, fill);
            fill.setShader(null);
        } else {
            fill.setColor(SolarSimTheme.CARD);
            c.drawRoundRect(r, rad, rad, fill);
            stroke(c, r, rad, SolarSimTheme.BORDER, 1);
        }
        if (down) {
            fill.setColor(0x33ffffff);
            c.drawRoundRect(r, rad, rad, fill);
        }
        ink.setTextAlign(Paint.Align.CENTER);
        ink.setFakeBoldText(primary);
        ink.setTextSize(15 * dp);
        ink.setColor(primary ? SolarSimTheme.NAVY : SolarSimTheme.TEXT);
        c.drawText(label, r.centerX(), r.centerY() + ink.getTextSize() * 0.35f, ink);
        ink.setFakeBoldText(false);
    }

    private void stroke(Canvas c, RectF r, float rad, int color, float width) {
        fill.setStyle(Paint.Style.STROKE);
        fill.setStrokeWidth(width * v.dp);
        fill.setColor(color);
        c.drawRoundRect(r, rad, rad, fill);
        fill.setStyle(Paint.Style.FILL);
    }

    private ArrayList<String> wrap(String s, float maxW) {
        ArrayList<String> out = new ArrayList<>();
        StringBuilder line = new StringBuilder();
        for (String word : s.split(" ")) {
            String next = line.length() == 0 ? word : line + " " + word;
            if (line.length() > 0 && ink.measureText(next) > maxW) {
                out.add(line.toString());
                line.setLength(0);
                line.append(word);
            } else {
                line.setLength(0);
                line.append(next);
            }
        }
        if (line.length() > 0) out.add(line.toString());
        return out;
    }
}
