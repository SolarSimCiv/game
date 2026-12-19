package net.notaglitch.SolarSim;

import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.RectF;
import android.view.MotionEvent;

/**
 * Compact on-screen virtual keyboard implementing TextPrompt.Ime (high() = true).
 * Used on Nintendo Wii (Wiimote IR pointer OR Classic/GameCube D-pad + A/B/+).
 * PS Vita uses native SceImeDialog and iOS/iPadOS/tvOS use native UITextField.
 */
final class ConsoleOsk implements TextPrompt.Ime {
    private static final String[] ROWS_ALPHA = {
            "1234567890",
            "QWERTYUIOP",
            "ASDFGHJKL:",
            "ZXCVBNM.-_"
    };
    private static final String[] ROWS_NUM = {
            "123",
            "456",
            "789",
            "0.-"
    };

    private TextPrompt target;
    private boolean shift = false;
    private int selRow = 1, selCol = 0;
    private final Paint bg = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint keyPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint txt = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final RectF panel = new RectF();
    private final RectF keyRect = new RectF();

    ConsoleOsk() {
        txt.setTextAlign(Paint.Align.CENTER);
    }

    boolean isOpen() { return target != null; }

    @Override public void open(TextPrompt p) {
        target = p;
        selRow = 1;
        selCol = 0;
        shift = false;
    }

    @Override public void update(TextPrompt p) {}

    @Override public void close(TextPrompt p) {
        if (target == p) target = null;
    }

    @Override public boolean high() { return true; }

    private String[] rows() {
        return target != null && target.kind == TextPrompt.NUMBER ? ROWS_NUM : ROWS_ALPHA;
    }

    boolean handlePadButton(int input, boolean down) {
        if (target == null || !down) return false;
        String[] r = rows();
        int totalRows = r.length + 1; // last row: SHIFT / SPACE / DEL / OK / CANCEL
        if (input == Controls.UP) { selRow = (selRow + totalRows - 1) % totalRows; clampCol(r); return true; }
        if (input == Controls.DOWN) { selRow = (selRow + 1) % totalRows; clampCol(r); return true; }
        if (input == Controls.LEFT) {
            int max = rowLen(r, selRow);
            selCol = (selCol + max - 1) % max;
            return true;
        }
        if (input == Controls.RIGHT) {
            int max = rowLen(r, selRow);
            selCol = (selCol + 1) % max;
            return true;
        }
        if (input == Controls.A) { pressKey(r, selRow, selCol); return true; }
        if (input == Controls.X) { target.backspace(); return true; }
        if (input == Controls.B) { target.cancel(); target = null; return true; }
        if (input == Controls.MENU) { target.ok(); target = null; return true; }
        return false;
    }

    boolean handleTouch(MotionEvent e, int W, int H) {
        if (target == null) return false;
        if (e.getActionMasked() != MotionEvent.ACTION_DOWN) return e.getY() >= H * 0.50f;
        float x = e.getX(), y = e.getY();
        layoutPanel(W, H);
        if (!panel.contains(x, y)) return false;
        String[] r = rows();
        int totalRows = r.length + 1;
        float rh = (panel.height() - 16f) / totalRows;
        int row = Math.max(0, Math.min(totalRows - 1, (int) ((y - panel.top - 8f) / rh)));
        int cols = rowLen(r, row);
        float cw = (panel.width() - 16f) / cols;
        int col = Math.max(0, Math.min(cols - 1, (int) ((x - panel.left - 8f) / cw)));
        selRow = row; selCol = col;
        pressKey(r, row, col);
        return true;
    }

    private int rowLen(String[] r, int row) {
        return row < r.length ? r[row].length() : (target != null && target.kind == TextPrompt.NUMBER ? 3 : 5);
    }

    private void clampCol(String[] r) {
        int max = rowLen(r, selRow);
        if (selCol >= max) selCol = max - 1;
    }

    private void pressKey(String[] r, int row, int col) {
        if (target == null) return;
        if (row < r.length) {
            char ch = r[row].charAt(col);
            if (!shift && ch >= 'A' && ch <= 'Z') ch = (char) (ch - 'A' + 'a');
            target.insert(String.valueOf(ch));
            return;
        }
        if (target.kind == TextPrompt.NUMBER) {
            if (col == 0) target.backspace();
            else if (col == 1) { target.ok(); target = null; }
            else { target.cancel(); target = null; }
        } else {
            switch (col) {
                case 0: shift = !shift; break;
                case 1: target.insert(" "); break;
                case 2: target.backspace(); break;
                case 3: target.ok(); target = null; break;
                default: target.cancel(); target = null; break;
            }
        }
    }

    private void layoutPanel(int W, int H) {
        float pw = Math.min(W - 24f, 680f);
        float ph = Math.min(H * 0.48f, 224f);
        panel.set((W - pw) * 0.5f, H - ph - 8f, (W + pw) * 0.5f, H - 8f);
    }

    void draw(Canvas c, int W, int H, float dp) {
        if (target == null) return;
        layoutPanel(W, H);
        bg.setStyle(Paint.Style.FILL);
        bg.setColor(0xF00B1322);
        c.drawRoundRect(panel, 10f, 10f, bg);
        bg.setStyle(Paint.Style.STROKE);
        bg.setStrokeWidth(1.5f);
        bg.setColor(0xFF3E689A);
        c.drawRoundRect(panel, 10f, 10f, bg);

        String[] r = rows();
        int totalRows = r.length + 1;
        float rh = (panel.height() - 16f) / totalRows;
        txt.setTextSize(Math.max(12f, 16f * dp));
        for (int row = 0; row < totalRows; row++) {
            int cols = rowLen(r, row);
            float cw = (panel.width() - 16f) / cols;
            for (int col = 0; col < cols; col++) {
                float x = panel.left + 8f + col * cw;
                float y = panel.top + 8f + row * rh;
                keyRect.set(x + 3f, y + 3f, x + cw - 3f, y + rh - 3f);
                boolean hi = (row == selRow && col == selCol);
                keyPaint.setStyle(Paint.Style.FILL);
                keyPaint.setColor(hi ? 0xFF2B6CB0 : 0xFF1A263D);
                c.drawRoundRect(keyRect, 5f, 5f, keyPaint);
                if (hi) {
                    keyPaint.setStyle(Paint.Style.STROKE);
                    keyPaint.setStrokeWidth(2f);
                    keyPaint.setColor(0xFFFFC14D);
                    c.drawRoundRect(keyRect, 5f, 5f, keyPaint);
                }
                String label;
                if (row < r.length) {
                    char ch = r[row].charAt(col);
                    if (!shift && ch >= 'A' && ch <= 'Z') ch = (char) (ch - 'A' + 'a');
                    label = String.valueOf(ch);
                } else if (target.kind == TextPrompt.NUMBER) {
                    label = col == 0 ? "DEL" : col == 1 ? "OK" : "CANCEL";
                } else {
                    label = col == 0 ? (shift ? "SHIFT*" : "shift") : col == 1 ? "SPACE" : col == 2 ? "DEL" : col == 3 ? "OK" : "CANCEL";
                }
                txt.setColor(hi ? 0xFFFFFFFF : 0xFFD0DCF0);
                c.drawText(label, keyRect.centerX(), keyRect.centerY() + txt.getTextSize() * 0.35f, txt);
            }
        }
    }
}
