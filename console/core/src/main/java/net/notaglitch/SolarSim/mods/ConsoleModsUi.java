package net.notaglitch.SolarSim.mods;

import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.RectF;
import android.graphics.Typeface;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;

/**
 * The Mods screen of the console and Apple builds: installed mods, the online list, the mods of one galaxy, and what a
 * server asks for. Pressed by touch or pointer, or with the game's own controller focus (targets()).
 */
public final class ConsoleModsUi {
    private static final int MANAGER = 0, WORLD = 1, CONSENT = 2;

    private static final class Hit {
        final RectF r;
        final Runnable act;

        Hit(RectF r, Runnable act) {
            this.r = r;
            this.act = act;
        }
    }

    private final ConsoleModManager mgr;
    private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private List<Hit> hits = new ArrayList<>();
    public boolean open;
    private int mode, slot = -1, page, pages = 1;
    private boolean online;
    private String banner = "";
    private Runnable onClose;
    private List<ConsoleModHubClient.RemoteMod> found = new ArrayList<>();
    private String server = "";
    private List<ConsoleModManager.OfferInfo> offers = new ArrayList<>();
    private boolean canAccept;
    private Runnable accept, decline;

    ConsoleModsUi(ConsoleModManager mgr) {
        this.mgr = mgr;
    }

    void openManager() {
        show(MANAGER, null);
        online = false;
    }

    void openWorldPicker(int slot, Runnable onClose) {
        show(WORLD, onClose);
        this.slot = slot;
    }

    void openConsent(String server, List<ConsoleModManager.OfferInfo> offers, boolean canAccept, Runnable accept, Runnable decline) {
        show(CONSENT, null);
        this.server = server;
        this.offers = offers;
        this.canAccept = canAccept;
        this.accept = accept;
        this.decline = decline;
    }

    private void show(int mode, Runnable onClose) {
        this.mode = mode;
        this.onClose = onClose;
        this.page = 0;
        this.banner = "";
        this.hits = new ArrayList<>();
        this.open = true;
    }

    /** Back: for a server's request that means no */
    void close() {
        if (!open) return;
        open = false;
        Runnable then = mode == CONSENT ? decline : onClose;
        onClose = accept = decline = null;
        if (then != null) then.run();
    }

    private void accept() {
        open = false;
        Runnable then = accept;
        accept = decline = null;
        if (then != null) then.run();
    }

    List<RectF> targets() {
        List<RectF> out = new ArrayList<>();
        for (Hit h : hits) out.add(h.r);
        return out;
    }

    void onTap(float x, float y) {
        for (int i = hits.size() - 1; i >= 0; i--) {
            Hit h = hits.get(i);
            if (x >= h.r.left && x <= h.r.right && y >= h.r.top && y <= h.r.bottom) {
                h.act.run();
                return;
            }
        }
    }

    private void tab(boolean toOnline) {
        online = toOnline;
        page = 0;
        banner = "";
        if (!online || mgr.hub.isSearching()) return;
        found = new ArrayList<>();
        banner = "Getting the list of mods for " + mgr.platformLabel + "...";
        mgr.hub.search(mgr.platformSlug, "", (mods, error) -> {
            found = mods;
            banner = error != null ? error : mods.isEmpty() ? "No mods for " + mgr.platformLabel + " yet" : "";
        });
    }

    private void install(ConsoleModHubClient.RemoteMod mod) {
        if (mgr.hub.isDownloading()) return;
        if (mod.fileSize > mgr.maxTotalArchiveBytes) {
            banner = mod.name + " is too big for " + mgr.platformLabel;
            return;
        }
        banner = "Downloading " + mod.name + "...";
        mgr.hub.download(mod, (file, bytes, sha, error) -> {
            String problem = error != null ? error : mgr.installDownloaded(file, bytes);
            banner = problem != null ? problem : mod.name + " " + mod.version + " is installed and on";
        });
    }

    void draw(Canvas c, float w, float h, float d) {
        List<Hit> now = new ArrayList<>();
        paint.setShader(null);
        paint.setTextAlign(Paint.Align.LEFT);
        paint.setTypeface(Typeface.DEFAULT);
        paint.setStyle(Paint.Style.FILL);
        paint.setColor(0xE6060C18);
        c.drawRect(ModCanvasBridge.edgeL, ModCanvasBridge.edgeT, ModCanvasBridge.edgeR, ModCanvasBridge.edgeB, paint);

        float cw = Math.min(w - 28 * d, 620 * d), ch = Math.min(h - 28 * d, 440 * d);
        float x = (w - cw) / 2, y = (h - ch) / 2, in = x + 16 * d, iw = cw - 32 * d, bottom = y + ch;
        RectF card = new RectF(x, y, x + cw, bottom);
        paint.setColor(0xFF0E1B2E);
        c.drawRoundRect(card, 12 * d, 12 * d, paint);
        paint.setStyle(Paint.Style.STROKE);
        paint.setStrokeWidth(1.5f * d);
        paint.setColor(0xFF39A0FF);
        c.drawRoundRect(card, 12 * d, 12 * d, paint);
        paint.setStyle(Paint.Style.FILL);
        String title = mode == WORLD ? "Mods in this galaxy" : mode == CONSENT ? server + " uses mods" : "Mods";
        paint.setFakeBoldText(true);
        text(c, title, in, y + 28 * d, cw - 120 * d, 16 * d, 0xFFEAF4FF);
        paint.setFakeBoldText(false);

        float top = y + 44 * d;
        if (mode == CONSENT) {
            text(c, canAccept ? "They are kept in memory while you play there, then removed. Their scripts only reach the game."
                    : "You can't join: not all of them can run on " + mgr.platformLabel + ".", in, top + 8 * d, iw, 11 * d, canAccept ? 0xFF9AC5F0 : 0xFFFF8A80);
            button(c, now, in, bottom - 46 * d, 140 * d, 34 * d, "Don't join", 0xFF5A2328, d, this::close);
            if (canAccept) button(c, now, in + iw - 160 * d, bottom - 46 * d, 160 * d, 34 * d, "Use them and join", 0xFF1F6E43, d, this::accept);
        } else {
            button(c, now, in + iw - 76 * d, y + 8 * d, 76 * d, 30 * d, "Close", 0xFF223552, d, this::close);
            if (mode == MANAGER) {
                button(c, now, in, top, 92 * d, 30 * d, "Installed", online ? 0xFF223552 : 0xFF28609A, d, () -> tab(false));
                button(c, now, in + 100 * d, top, 92 * d, 30 * d, "Get mods", online ? 0xFF28609A : 0xFF223552, d, () -> tab(true));
                if (!online) button(c, now, in + 200 * d, top, 92 * d, 30 * d, "Check again", 0xFF223552, d, () -> {
                    mgr.scanInstalled(true);
                    banner = "Checked the mods in " + mgr.modsDir.getPath();
                });
                top += 24 * d;
            }
        }
        top += 16 * d;

        float rowH = 48 * d, listBottom = bottom - 52 * d;
        int fit = Math.max(1, (int) ((listBottom - top) / rowH));
        int count = mode == CONSENT ? offers.size() : mode == MANAGER && online ? found.size() : mgr.installedList().size();
        pages = Math.max(1, (count + fit - 1) / fit);
        page = Math.max(0, Math.min(pages - 1, page));
        for (int i = page * fit; i < count && i < (page + 1) * fit; i++) {
            float ry = top + (i - page * fit) * rowH;
            if (mode == CONSENT) {
                ConsoleModManager.OfferInfo o = offers.get(i);
                row(c, in, ry, iw, rowH - 6 * d, 0, o.name + " " + o.version,
                        (o.refused != null ? o.refused : o.signed ? "Signed " + o.signerFingerprint : "Not signed") + " · " + size(o.sizeBytes),
                        o.refused != null ? 0xFFFF5F56 : o.signed ? 0xFF26D07C : 0xFFFFB74D, d);
            } else if (mode == MANAGER && online) {
                ConsoleModHubClient.RemoteMod m = found.get(i);
                row(c, in, ry, iw, rowH - 6 * d, 84 * d, m.name + " " + m.version, size(m.fileSize) + " · " + m.summary, m.signed ? 0xFF26D07C : 0xFF66C8FF, d, m.official ? "Official add-on" : null);
                button(c, now, in + iw - 80 * d, ry + 6 * d, 72 * d, 30 * d, "Install", 0xFF1F6E43, d, () -> install(m));
            } else {
                ConsoleModArchive a = mgr.installedList().get(i).archive;
                Set<String> global = mgr.globalEnabledIds();
                boolean everywhere = global.contains(a.id), on = mode == WORLD ? everywhere || mgr.slotEnabledIds(slot).contains(a.id) : everywhere;
                row(c, in, ry, iw, rowH - 6 * d, 150 * d, a.name + " " + a.version, a.statusMessage, !a.usable() ? 0xFFFF5F56 : on ? 0xFF26D07C : 0xFF6C88A8, d);
                if (a.usable() && mode == WORLD && everywhere) text(c, "On everywhere", in + iw - 96 * d, ry + 25 * d, 90 * d, 11 * d, 0xFF26D07C);
                else if (a.usable()) button(c, now, in + iw - (mode == WORLD ? 72 : 146) * d, ry + 6 * d, 64 * d, 30 * d, on ? "On" : "Off", on ? 0xFF1F6E43 : 0xFF334766, d, () -> {
                    if (mode == WORLD) mgr.toggleSlotMod(slot, a.id);
                    else mgr.toggleGlobal(a.id);
                });
                if (mode == MANAGER) button(c, now, in + iw - 76 * d, ry + 6 * d, 68 * d, 30 * d, "Remove", 0xFF5A2328, d, () -> {
                    mgr.removeInstalled(a.id);
                    banner = "Removed " + a.name;
                });
            }
        }
        if (mode != CONSENT) {
            String say = !banner.isEmpty() ? banner : count == 0 && !online ? "No mods yet. Choose Get mods, or put .ssmod files in " + mgr.modsDir.getPath() : "";
            text(c, say, in, bottom - 18 * d, iw - (pages > 1 ? 180 * d : 0), 11 * d, 0xFFFFD166);
        }
        if (pages > 1) {
            float px = mode == CONSENT ? x + cw / 2 - 80 * d : in + iw - 160 * d;
            button(c, now, px, bottom - 44 * d, 46 * d, 30 * d, "<", 0xFF223552, d, () -> page--);
            text(c, (page + 1) + " / " + pages, px + 58 * d, bottom - 24 * d, 50 * d, 11 * d, 0xFFEAF4FF);
            button(c, now, px + 114 * d, bottom - 44 * d, 46 * d, 30 * d, ">", 0xFF223552, d, () -> page++);
        }
        hits = now;
    }

    private static String size(long bytes) {
        return Math.max(1, bytes / 1024) + " KB";
    }

    private void text(Canvas c, String s, float x, float y, float room, float size, int color) {
        paint.setTextSize(size);
        paint.setColor(color);
        if (paint.measureText(s) > room) {
            int n = s.length();
            while (n > 1 && paint.measureText(s.substring(0, n) + "...") > room) n--;
            s = s.substring(0, n) + "...";
        }
        c.drawText(s, x, y, paint);
    }

    private void row(Canvas c, float x, float y, float w, float h, float keep, String title, String sub, int accent, float d) {
        row(c, x, y, w, h, keep, title, sub, accent, d, null);
    }

    /** {@code badge}: a label drawn before the second line, or null */
    private void row(Canvas c, float x, float y, float w, float h, float keep, String title, String sub, int accent, float d, String badge) {
        paint.setColor(0xFF13253D);
        c.drawRoundRect(new RectF(x, y, x + w, y + h), 7 * d, 7 * d, paint);
        paint.setColor(accent);
        c.drawRect(x, y + 6 * d, x + 4 * d, y + h - 6 * d, paint);
        text(c, title, x + 12 * d, y + 17 * d, w - keep - 20 * d, 12.5f * d, 0xFFEAF4FF);
        float at = 12 * d, room = w - keep - 20 * d;
        if (badge != null) {
            paint.setTextSize(10 * d);
            float bw = paint.measureText(badge) + 12 * d;
            paint.setColor(0xFFFFD166);
            c.drawRoundRect(new RectF(x + at, y + 22 * d, x + at + bw, y + 37 * d), 7 * d, 7 * d, paint);
            text(c, badge, x + at + 6 * d, y + 33 * d, bw, 10 * d, 0xFF1A1405);
            at += bw + 6 * d;
            room -= bw + 6 * d;
        }
        text(c, sub, x + at, y + 33 * d, room, 10.5f * d, 0xFF9AC5F0);
    }

    private void button(Canvas c, List<Hit> into, float x, float y, float w, float h, String label, int color, float d, Runnable act) {
        RectF r = new RectF(x, y, x + w, y + h);
        paint.setColor(color);
        c.drawRoundRect(r, 6 * d, 6 * d, paint);
        paint.setTextSize(11.5f * d);
        paint.setColor(0xFFEAF4FF);
        paint.setTextAlign(Paint.Align.CENTER);
        c.drawText(label, x + w / 2, y + h / 2 + 4 * d, paint);
        paint.setTextAlign(Paint.Align.LEFT);
        into.add(new Hit(r, act));
    }
}
