package net.notaglitch.SolarSim.mods;

import android.graphics.RectF;
import net.notaglitch.solarsim.api.ModId;
import net.notaglitch.solarsim.api.client.ModCanvas;
import net.notaglitch.solarsim.api.client.UiLayout;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Consumer;

/**
 * One mod screen or dialog on the display: lays out what the mod describes, draws it, and turns touches, keys and the
 * controller's highlight into presses. The frame, the title and the buttons in it are the game's. The layout is made anew
 * for every frame, so elements are told apart by their ids.
 */
final class ModSurface {
    /** what the frame asks of whoever opened the surface */
    interface Owner {
        void build(UiLayout ui);
        default void background(ModCanvas c, float x, float y, float w, float h, float d) {}
        void close();
        /** the player wants the game's own screen back; only for a replacement */
        default void original() {}
        /** runs something of the mod's for a press by the player */
        void pressed(Runnable action);
        void prompt(String title, String initial, Consumer<String> done);
    }

    /** background, surface, border, text, muted text, accent, text on accent */
    static final int[] GAME = {0xFF04050F, 0xFF0D1033, 0xFF5A6EAA, 0xFFFFFFFF, 0xFFD3DCF5, 0xFFFF9817, 0xFF0A0C28};
    static final int[] CONTRAST = {0xFF000000, 0xFF000000, 0xFFFFFFFF, 0xFFFFFFFF, 0xFFFFFFFF, 0xFFFFE600, 0xFF000000};

    static final int DIALOG = 0, SCREEN = 1, REPLACEMENT = 2;
    private static final int MAX_ELEMENTS = 600, MAX_TEXT = 4000;
    private static final float BAR = 52, TARGET = 48;

    final int kind;
    final String title;
    final Owner owner;
    /** there is no way back from it, only to the original: the title screen */
    final boolean rooted;

    private interface Draw { void at(ModCanvasBridge c, float x, float y); }

    private static final class El {
        String id;
        float x, y, w, h;
        Draw draw;
        Runnable press;
        /** a slider: 0 to 1 along it, and where it is now */
        Consumer<Float> slide;
        float at, step;
        /** part of the frame, which doesn't scroll */
        boolean fixed;
    }

    private List<El> els = new ArrayList<>(), last = List.of();
    private float ox, oy, viewTop, viewBottom, viewLeft, viewRight, contentH, scroll, d = 1;
    private int[] colors = GAME;
    private ModCanvasBridge pen;
    private String focus;
    private boolean showFocus;
    // the press under way
    private String down;
    private boolean downFixed, scrolling;
    private float downX, downY, lastY;

    ModSurface(int kind, String title, boolean rooted, Owner owner) {
        this.kind = kind;
        this.title = title == null ? "" : title;
        this.rooted = rooted;
        this.owner = owner;
    }

    // ---- drawing ----
    /** insets may be null. Throws whatever the mod does */
    void draw(ModCanvasBridge pen, float w, float h, float d, int[] colors, RectF insets, boolean keyboard) {
        this.pen = pen;
        this.d = d;
        this.colors = colors;
        this.showFocus = keyboard;
        float il = insets == null ? 0 : insets.left, it = insets == null ? 0 : insets.top, ir = insets == null ? 0 : insets.right, ib = insets == null ? 0 : insets.bottom;
        els = new ArrayList<>();
        float pad = 16 * d, bar = BAR * d;
        if (kind == DIALOG) {
            float bw = Math.min(w - il - ir - 24 * d, 440 * d), room = h - it - ib - 24 * d;
            Column c = new Column(0, bw - 2 * pad);
            owner.build(c);
            contentH = c.y;
            float bh = Math.min(room, contentH + bar + pad), bx = il + (w - il - ir - bw) / 2, by = it + (h - it - ib - bh) / 2;
            pen.fillScreen(0xB0000000);
            pen.drawRoundRect(bx, by, bx + bw, by + bh, 16 * d, colors[1], true, 0);
            pen.drawRoundRect(bx, by, bx + bw, by + bh, 16 * d, colors[2], false, 1.2f * d);
            place(bx + pad, by + bar, bw - 2 * pad, bh - bar - pad);
            frame(bx, by, bw, bar);
        } else {
            pen.fillScreen(colors[0]);
            pen.inside(() -> owner.background(pen, ModCanvasBridge.edgeL, ModCanvasBridge.edgeT, ModCanvasBridge.edgeR - ModCanvasBridge.edgeL, ModCanvasBridge.edgeB - ModCanvasBridge.edgeT, d));
            float cw = Math.min(w - il - ir - 2 * pad, 760 * d);
            Column c = new Column(0, cw);
            owner.build(c);
            contentH = c.y + pad;
            place(il + (w - il - ir - cw) / 2, it + bar + 8 * d, cw, h - it - ib - bar - 8 * d);
            pen.drawRect(ModCanvasBridge.edgeL, ModCanvasBridge.edgeT, ModCanvasBridge.edgeR, it + bar, colors[1], true, 0);
            pen.drawRect(ModCanvasBridge.edgeL, it + bar - Math.max(1, d), ModCanvasBridge.edgeR, it + bar, colors[2], true, 0);
            frame(il, it, w - il - ir, bar);
        }
        scroll = Math.max(0, Math.min(scroll, maxScroll()));
        oy = viewTop - scroll;
        pen.save();
        pen.clipRect(viewLeft - 4 * d, viewTop, viewRight + 4 * d, viewBottom);
        for (El e : els) if (!e.fixed && e.y + e.h + oy >= viewTop && e.y + oy <= viewBottom) paint(e, ox, oy);
        pen.restore();
        for (El e : els) if (e.fixed) paint(e, 0, 0);
        if (maxScroll() > 1) { // how far down it is
            float vh = viewBottom - viewTop, th = Math.max(24 * d, vh * vh / contentH), ty = viewTop + (vh - th) * scroll / maxScroll();
            pen.drawRoundRect(viewRight + 5 * d, ty, viewRight + 8 * d, ty + th, 1.5f * d, colors[4], true, 0);
        }
        last = els;
    }

    private void place(float x, float y, float w, float h) {
        ox = viewLeft = x;
        viewTop = y;
        viewRight = x + w;
        viewBottom = y + h;
    }

    private void paint(El e, float x, float y) {
        if (e.draw != null) e.draw.at(pen, e.x + x, e.y + y);
        if (showFocus && e.id != null && e.id.equals(focus) && pressable(e))
            pen.drawRoundRect(e.x + x - 2 * d, e.y + y - 2 * d, e.x + x + e.w + 2 * d, e.y + y + e.h + 2 * d, 14 * d, colors[5], false, 2.5f * d);
    }

    private void frame(float x, float y, float w, float bar) {
        float right = x + w;
        if (!rooted) {
            El close = fixed("\u0000close", right - bar, y, bar, bar, owner::close);
            close.draw = (c, ex, ey) -> {
                float cx = ex + bar / 2, cy = ey + bar / 2, r = 7 * d;
                c.drawLine(cx - r, cy - r, cx + r, cy + r, colors[3], 2 * d);
                c.drawLine(cx - r, cy + r, cx + r, cy - r, colors[3], 2 * d);
            };
            right -= bar;
        }
        if (kind == REPLACEMENT) {
            String text = "Original screen";
            float bw = pen.measureText(text, 13 * d, false) + 28 * d;
            El back = fixed("\u0000original", right - bw - 4 * d, y + 6 * d, bw, bar - 12 * d, owner::original);
            back.draw = (c, ex, ey) -> {
                c.drawRoundRect(ex, ey, ex + bw, ey + bar - 12 * d, 10 * d, colors[2], false, 1.2f * d);
                c.drawText(text, ex + 14 * d, ey + (bar - 12 * d) / 2 + 4.5f * d, 13 * d, colors[3], false);
            };
            right -= bw + 8 * d;
        }
        pen.drawText(cut(title, right - x - 24 * d, 18 * d, true), x + 16 * d, y + bar / 2 + 6.5f * d, 18 * d, colors[3], true);
    }

    private El fixed(String id, float x, float y, float w, float h, Runnable press) {
        El e = new El();
        e.id = id;
        e.x = x;
        e.y = y;
        e.w = w;
        e.h = h;
        e.press = press;
        e.fixed = true;
        els.add(e);
        return e;
    }

    private float maxScroll() { return Math.max(0, contentH - (viewBottom - viewTop)); }

    // ---- text ----
    private final Map<String, List<String>> wrapped = new LinkedHashMap<>(64, 0.75f, true) {
        @Override protected boolean removeEldestEntry(Map.Entry<String, List<String>> e) { return size() > 200; }
    };

    private static String plain(String s) {
        if (s == null) return "";
        return s.length() > MAX_TEXT ? s.substring(0, MAX_TEXT) : s;
    }

    private String cut(String text, float width, float size, boolean bold) {
        String s = plain(text).replace('\n', ' ');
        if (pen.measureText(s, size, bold) <= width) return s;
        int lo = 0, hi = s.length();
        while (lo < hi) {
            int mid = (lo + hi + 1) / 2;
            if (pen.measureText(s.substring(0, mid) + "…", size, bold) <= width) lo = mid;
            else hi = mid - 1;
        }
        if (lo > 0 && Character.isHighSurrogate(s.charAt(lo - 1))) lo--;
        return s.substring(0, lo).trim() + "…";
    }

    private List<String> wrap(String text, float width, float size, boolean bold) {
        String s = plain(text);
        return wrapped.computeIfAbsent(Math.round(width) + "|" + Math.round(size * 8) + bold + "|" + s, k -> {
            List<String> out = new ArrayList<>();
            for (String para : s.split("\n", -1)) {
                String line = "";
                for (String word : para.split(" ")) {
                    String more = line.isEmpty() ? word : line + " " + word;
                    if (line.isEmpty() || pen.measureText(more, size, bold) <= width) line = more;
                    else {
                        out.add(line);
                        line = word;
                    }
                    while (line.length() > 1 && pen.measureText(line, size, bold) > width) { // one word, or a language written without spaces
                        int n = line.length() - 1;
                        while (n > 1 && pen.measureText(line.substring(0, n), size, bold) > width) n--;
                        if (n > 1 && Character.isHighSurrogate(line.charAt(n - 1))) n--;
                        out.add(line.substring(0, n));
                        line = line.substring(n);
                    }
                }
                out.add(line);
            }
            return out;
        });
    }

    // ---- layout, in pixels from the content's top left corner ----
    private final class Column implements UiLayout {
        final float x, w;
        float y;

        Column(float x, float w) {
            this.x = x;
            this.w = Math.max(1, w);
        }

        private El add(String id, float h, Draw draw) {
            if (els.size() >= MAX_ELEMENTS) throw new IllegalStateException("More than " + MAX_ELEMENTS + " elements on one screen");
            El e = new El();
            e.id = id;
            e.x = x;
            e.y = y;
            e.w = w;
            e.h = h;
            e.draw = draw;
            els.add(e);
            y += h + 8 * d;
            return e;
        }

        private El control(String id, float h, Draw draw) {
            if (id == null || id.isEmpty()) throw new IllegalArgumentException("An element that can be pressed needs an id");
            return add(id, Math.max(h, TARGET * d), draw);
        }

        private void lines(String text, float size, int color, boolean bold) {
            List<String> all = wrap(text, w, size, bold);
            float step = size * 1.35f;
            add(null, all.size() * step, (c, ex, ey) -> {
                for (int i = 0; i < all.size(); i++) c.drawText(all.get(i), ex, ey + size + i * step, size, color, bold);
            });
        }

        @Override public float widthDp() { return w / d; }
        @Override public void heading(String text) { lines(text, 18 * d, colors[3], true); }
        @Override public void text(String text) { lines(text, 14 * d, colors[3], false); }
        @Override public void caption(String text) { lines(text, 12 * d, colors[4], false); }
        @Override public void space(float dp) { y += Math.max(0, Math.min(2000, dp)) * d; }
        @Override public void divider() { add(null, Math.max(1, d), (c, ex, ey) -> c.drawRect(ex, ey, ex + w, ey + Math.max(1, d), colors[2], true, 0)); }

        @Override public void button(String id, String label, ButtonStyle style, Runnable onPress) {
            ButtonStyle s = style == null ? ButtonStyle.NORMAL : style;
            boolean sub = !s.subtitle().isEmpty();
            float h = (sub ? 58 : TARGET) * d;
            El e = control(id, h, (c, ex, ey) -> {
                boolean lit = id.equals(down) && !scrolling;
                int fill = !s.enabled() ? colors[0] : s.primary() ? colors[5] : lit ? colors[2] : colors[1];
                int ink = !s.enabled() ? colors[4] : s.primary() ? colors[6] : colors[3];
                c.drawRoundRect(ex, ey, ex + w, ey + h, 12 * d, fill, true, 0);
                if (!s.primary() || !s.enabled()) c.drawRoundRect(ex, ey, ex + w, ey + h, 12 * d, colors[2], false, 1.2f * d);
                float size = 15 * d, room = w - 24 * d;
                String text = cut(label, room, size, s.primary());
                c.drawText(text, ex + (w - c.measureText(text, size, s.primary())) / 2, ey + h / 2 + (sub ? -2 : 5) * d, size, ink, s.primary());
                if (!sub) return;
                String under = cut(s.subtitle(), room, 11.5f * d, false);
                c.drawText(under, ex + (w - c.measureText(under, 11.5f * d, false)) / 2, ey + h / 2 + 16 * d, 11.5f * d, s.primary() || !s.enabled() ? ink : colors[4], false);
            });
            if (s.enabled() && onPress != null) e.press = onPress;
        }

        @Override public void toggle(String id, String label, boolean on, Consumer<Boolean> onChange) {
            float h = TARGET * d;
            El e = control(id, h, (c, ex, ey) -> {
                c.drawText(cut(label, w - 68 * d, 14 * d, false), ex, ey + h / 2 + 5 * d, 14 * d, colors[3], false);
                float tw = 48 * d, th = 26 * d, tx = ex + w - tw - 4 * d, ty = ey + (h - th) / 2;
                c.drawRoundRect(tx, ty, tx + tw, ty + th, th / 2, on ? colors[5] : colors[0], true, 0);
                c.drawRoundRect(tx, ty, tx + tw, ty + th, th / 2, on ? colors[5] : colors[4], false, 1.5f * d);
                c.drawCircle(on ? tx + tw - th / 2 : tx + th / 2, ty + th / 2, 9 * d, on ? colors[6] : colors[4], true, 0);
            });
            if (onChange != null) e.press = () -> onChange.accept(!on);
        }

        @Override public void slider(String id, String label, float value, float min, float max, float step, Consumer<Float> onChange) {
            if (!(max > min)) throw new IllegalArgumentException("A slider needs max above min");
            float at = Math.max(0, Math.min(1, (value - min) / (max - min))), h = 56 * d;
            El e = control(id, h, (c, ex, ey) -> {
                String shown = Math.abs(value - Math.rint(value)) < 1e-4 ? String.valueOf(Math.round(value)) : String.format(java.util.Locale.US, "%.2f", value);
                float vw = c.measureText(shown, 13 * d, true);
                c.drawText(cut(label, w - vw - 16 * d, 13 * d, false), ex, ey + 16 * d, 13 * d, colors[3], false);
                c.drawText(shown, ex + w - vw, ey + 16 * d, 13 * d, colors[5], true);
                float l = ex + 12 * d, r = ex + w - 12 * d, cy = ey + 38 * d, k = l + (r - l) * at;
                c.drawRoundRect(l, cy - 3 * d, r, cy + 3 * d, 3 * d, colors[2], true, 0);
                c.drawRoundRect(l, cy - 3 * d, k, cy + 3 * d, 3 * d, colors[5], true, 0);
                c.drawCircle(k, cy, 10 * d, colors[3], true, 0);
            });
            e.at = at;
            e.step = step > 0 ? Math.min(1, step / (max - min)) : 0;
            if (onChange != null) e.slide = t -> {
                float v = min + (max - min) * Math.max(0, Math.min(1, t));
                if (step > 0) v = Math.min(max, min + Math.round((v - min) / step) * step);
                if (v != value) onChange.accept(v);
            };
        }

        @Override public void textField(String id, String label, String value, Consumer<String> onChange) {
            float h = 56 * d;
            El e = control(id, h, (c, ex, ey) -> {
                c.drawRoundRect(ex, ey, ex + w, ey + h, 10 * d, colors[0], true, 0);
                c.drawRoundRect(ex, ey, ex + w, ey + h, 10 * d, colors[2], false, 1.2f * d);
                c.drawText(cut(label, w - 24 * d, 11 * d, false), ex + 12 * d, ey + 18 * d, 11 * d, colors[4], false);
                c.drawText(cut(value, w - 24 * d, 15 * d, false), ex + 12 * d, ey + 41 * d, 15 * d, colors[3], false);
            });
            if (onChange != null) e.press = () -> owner.prompt(label, plain(value), onChange);
        }

        @Override public void progress(String label, float fraction) {
            float f = fraction > 0 ? Math.min(1, fraction) : 0;
            add(null, 34 * d, (c, ex, ey) -> {
                String shown = Math.round(f * 100) + "%";
                float vw = c.measureText(shown, 12 * d, true);
                c.drawText(cut(label, w - vw - 12 * d, 13 * d, false), ex, ey + 14 * d, 13 * d, colors[3], false);
                c.drawText(shown, ex + w - vw, ey + 14 * d, 12 * d, colors[3], true);
                c.drawRoundRect(ex, ey + 22 * d, ex + w, ey + 30 * d, 4 * d, colors[2], true, 0);
                if (f > 0) c.drawRoundRect(ex, ey + 22 * d, ex + w * f, ey + 30 * d, 4 * d, colors[5], true, 0);
            });
        }

        @Override public void image(ModId asset, float heightDp, String description) {
            float h = Math.max(1, Math.min(2000, heightDp)) * d;
            add(null, h, (c, ex, ey) -> {
                float ratio = c.ratio(asset), iw = Math.min(w, h * ratio), ih = ratio > 0 ? iw / ratio : 0;
                if (ratio > 0) c.drawImage(asset, ex + (w - iw) / 2, ey + (h - ih) / 2, ex + (w + iw) / 2, ey + (h + ih) / 2, 1);
                else c.drawText(cut(description, w, 12 * d, false), ex, ey + h / 2 + 4 * d, 12 * d, colors[4], false);
            });
        }

        @Override public void canvas(String id, float heightDp, String description, Painter painter, Runnable onTap) {
            float h = Math.max(1, Math.min(2000, heightDp)) * d;
            if (onTap != null) h = Math.max(h, TARGET * d);
            float fh = h;
            Draw draw = (c, ex, ey) -> {
                c.save();
                c.clipRect(ex, ey, ex + w, ey + fh);
                try { c.inside(() -> painter.paint(c, ex, ey, w, fh, d)); }
                finally { c.restore(); }
            };
            if (onTap == null) add(null, h, draw);
            else control(id, h, draw).press = onTap;
        }

        @Override public void card(Consumer<UiLayout> content) {
            float pad = 12 * d, top = y;
            El box = add(null, 0, null);
            Column in = new Column(x + pad, w - 2 * pad);
            in.y = top + pad;
            content.accept(in);
            float h = in.y - 8 * d + pad - top;
            box.h = h;
            box.draw = (c, ex, ey) -> {
                c.drawRoundRect(ex, ey, ex + w, ey + h, 14 * d, colors[1], true, 0);
                c.drawRoundRect(ex, ey, ex + w, ey + h, 14 * d, colors[2], false, 1.2f * d);
            };
            y = top + h + 8 * d;
        }

        @Override public void columns(float minColumnDp, List<Consumer<UiLayout>> cells) {
            float gap = 10 * d, min = Math.max(40, minColumnDp) * d;
            int per = Math.max(1, Math.min(cells.size(), (int) ((w + gap) / (min + gap))));
            float cw = (w - (per - 1) * gap) / per, top = y, tall = y;
            for (int i = 0; i < cells.size(); i++) {
                if (i > 0 && i % per == 0) top = tall;
                Column c = new Column(x + (i % per) * (cw + gap), cw);
                c.y = top;
                cells.get(i).accept(c);
                tall = Math.max(tall, c.y);
            }
            y = tall;
        }
    }

    // ---- input ----
    private static boolean pressable(El e) { return e.press != null || e.slide != null; }

    private RectF bounds(El e) {
        float x = e.fixed ? 0 : ox, y = e.fixed ? 0 : oy;
        return new RectF(e.x + x, e.y + y, e.x + x + e.w, e.y + y + e.h);
    }

    private El at(float x, float y) {
        boolean inside = y >= viewTop && y < viewBottom;
        for (int i = last.size() - 1; i >= 0; i--) {
            El e = last.get(i);
            if (pressable(e) && (e.fixed || inside) && bounds(e).contains(x, y)) return e;
        }
        return null;
    }

    private El byId(String id) {
        if (id != null) for (El e : last) if (id.equals(e.id) && pressable(e)) return e;
        return null;
    }

    private void slideTo(El e, float x) {
        RectF r = bounds(e);
        float t = (x - r.left - 12 * d) / Math.max(1, r.width() - 24 * d);
        owner.pressed(() -> e.slide.accept(t));
    }

    private void press(El e) {
        if (e.fixed) e.press.run(); // the game's own
        else owner.pressed(e.press);
    }

    /** action: MotionEvent's */
    void touch(int action, float x, float y) {
        if (action == 0) {
            El e = at(x, y);
            down = e == null ? "" : e.id;
            downFixed = e != null && e.fixed;
            downX = x;
            downY = lastY = y;
            scrolling = false;
            focus = e == null ? focus : e.id;
            if (e != null && e.slide != null) slideTo(e, x);
            return;
        }
        if (down == null) return;
        El e = byId(down);
        boolean sliding = e != null && e.slide != null;
        if (action == 2) {
            if (sliding) slideTo(e, x);
            else {
                if (!downFixed && Math.abs(y - downY) > 10 * d) scrolling = true;
                if (scrolling) scroll = Math.max(0, Math.min(maxScroll(), scroll - (y - lastY)));
                lastY = y;
            }
            return;
        }
        down = null;
        if (action == 1 && !scrolling && !sliding && e != null && e.press != null && bounds(e).contains(x, y)) press(e);
    }

    void wheel(float step) { scroll = Math.max(0, Math.min(maxScroll(), scroll - step)); }

    private List<El> pressables() {
        List<El> out = new ArrayList<>();
        for (El e : last) if (pressable(e)) out.add(e);
        return out;
    }

    /** arrows and Tab move the highlight, Enter and Space press it */
    boolean key(int key) {
        List<El> all = pressables();
        El now = byId(focus);
        switch (key) {
            case 66: case 62:
                if (now != null && now.press != null) press(now);
                return true;
            case 21: case 22:
                if (now != null && now.slide != null) {
                    nudge(now, key == 21 ? -1 : 1);
                    return true;
                }
                break;
            case 19: case 20: case 61: break;
            case 92: case 93:
                wheel((key == 92 ? 1 : -1) * 0.8f * (viewBottom - viewTop));
                return true;
            default: return false;
        }
        if (all.isEmpty()) return true;
        int i = now == null ? -1 : all.indexOf(now), n = all.size();
        El to = all.get(i < 0 ? 0 : Math.floorMod(i + (key == 19 || key == 21 ? -1 : 1), n));
        focus = to.id;
        if (!to.fixed) { // into view
            if (to.y - scroll < 0) scroll = Math.max(0, to.y - 12 * d);
            else if (to.y + to.h - scroll > viewBottom - viewTop) scroll = Math.min(maxScroll(), to.y + to.h + 12 * d - (viewBottom - viewTop));
        }
        return true;
    }

    private void nudge(El e, int dir) {
        float to = e.at + dir * Math.max(e.step, 0.05f);
        owner.pressed(() -> e.slide.accept(to));
    }

    /** what a controller can highlight: all of it where a press lands on it */
    private List<El> reachable() {
        List<El> out = new ArrayList<>();
        for (El e : pressables()) {
            RectF r = bounds(e);
            if (e.fixed || r.centerY() >= viewTop && r.centerY() < viewBottom) out.add(e);
        }
        return out;
    }

    List<RectF> targets() {
        List<RectF> out = new ArrayList<>();
        for (El e : reachable()) out.add(bounds(e));
        return out;
    }

    boolean nudge(int target, int dir) {
        List<El> all = reachable();
        if (target < 0 || target >= all.size() || all.get(target).slide == null) return false;
        nudge(all.get(target), dir);
        return true;
    }
}
