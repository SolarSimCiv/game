package net.notaglitch.SolarSim.mods;

import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.RectF;
import android.graphics.Typeface;
import net.notaglitch.solarsim.api.ModSide;

import java.util.ArrayList;
import java.util.List;
import java.util.Set;

/**
 * In-game UI renderer and hit-tester for:
 * <ul>
 *   <li>Main Menu Mods Manager (list, enable/disable, import, signature &amp; sandbox badges)</li>
 *   <li>Hytale-style Per-Save / Per-World Mod Picker overlay</li>
 *   <li>Temporary Server-to-Client Mod Push Consent Dialog</li>
 * </ul>
 */
public final class ModsUi {
    public static final int MODE_MANAGER = 0;
    public static final int MODE_WORLD_PICKER = 1;
    public static final int MODE_SERVER_CONSENT = 2;

    private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final List<HitRect> hits = new ArrayList<>();
    private final RectF card = new RectF();

    public volatile int mode = MODE_MANAGER;
    public volatile int targetSlot = -1;
    public volatile String consentServerName = "";
    public volatile List<ModManager.OfferedMod> consentOffers = List.of();
    public volatile Runnable onConsentAccept;
    public volatile Runnable onConsentDecline;
    public volatile Runnable onClose;
    public volatile boolean open;
    public volatile String statusBanner = "";
    public volatile boolean browseOnline = false;
    public volatile List<ModRegistryClient.RemoteMod> onlineResults = List.of();
    public volatile boolean onlineLoading = false;
    private int page;

    private record HitRect(float l, float t, float r, float b, String action, String arg) {
        boolean contains(float x, float y) { return x >= l && x <= r && y >= t && y <= b; }
    }

    /** where a controller can go: everything that can be pressed */
    public List<android.graphics.RectF> targets() {
        List<android.graphics.RectF> out = new ArrayList<>();
        for (HitRect h : hits) out.add(new android.graphics.RectF(h.l, h.t, h.r, h.b));
        return out;
    }

    public void openManager(Runnable onClose) {
        this.mode = MODE_MANAGER;
        this.onClose = onClose;
        this.page = 0;
        this.open = true;
    }

    public void openWorldPicker(int slot, Runnable onClose) {
        this.mode = MODE_WORLD_PICKER;
        this.targetSlot = slot;
        this.onClose = onClose;
        this.page = 0;
        this.open = true;
    }

    public void openConsentDialog(String serverName, List<ModManager.OfferedMod> offers, Runnable accept, Runnable decline) {
        this.mode = MODE_SERVER_CONSENT;
        this.consentServerName = serverName == null ? "Server" : serverName;
        this.consentOffers = offers == null ? List.of() : List.copyOf(offers);
        this.onConsentAccept = accept;
        this.onConsentDecline = decline;
        this.page = 0;
        this.open = true;
    }

    public void close() {
        this.open = false;
        if (mode == MODE_SERVER_CONSENT) { // going back from the question says no to it
            if (onConsentDecline != null) onConsentDecline.run();
            return;
        }
        Runnable done = onClose;
        onClose = null;
        if (done != null) done.run();
    }

    /** the first row on this page of a list that has room for {@code fit}, with buttons for the other pages when there are any */
    private int firstRow(Canvas canvas, int rows, int fit, float right, float y, float d) {
        int pages = (rows + fit - 1) / fit;
        page = Math.max(0, Math.min(page, pages - 1));
        if (pages > 1) {
            drawButton(canvas, right - 136f * d, y, 36f * d, 26f * d, "<", page > 0 ? 0xFF28609A : 0xFF1B2A40, d, "page", "-1");
            drawButton(canvas, right - 36f * d, y, 36f * d, 26f * d, ">", page < pages - 1 ? 0xFF28609A : 0xFF1B2A40, d, "page", "1");
            String at = (page + 1) + " / " + pages;
            paint.setTextSize(11f * d);
            paint.setColor(0xFF9AC5F0);
            canvas.drawText(at, right - 68f * d - paint.measureText(at) * 0.5f, y + 17f * d, paint);
        }
        return page * fit;
    }

    private String cut(String text, float room) {
        if (paint.measureText(text) <= room) return text;
        int n = text.length();
        while (n > 0 && paint.measureText(text.substring(0, n)) + paint.measureText("...") > room) n--;
        return text.substring(0, n) + "...";
    }

    public void draw(Canvas canvas, float w, float h, float d) {
        if (!open) return;
        hits.clear();
        ModManager mgr = ModManager.get();

        // Backdrop
        paint.setStyle(Paint.Style.FILL);
        paint.setColor(0xD8060C18);
        canvas.drawRect(0, 0, w, h, paint);

        float cw = Math.min(w - 28f * d, 560f * d);
        float ch = Math.min(h - 40f * d, 480f * d);
        float cx = (w - cw) * 0.5f;
        float cy = (h - ch) * 0.5f;
        card.set(cx, cy, cx + cw, cy + ch);
        paint.setColor(0xFF0E1B2E);
        canvas.drawRoundRect(card, 14f * d, 14f * d, paint);
        paint.setStyle(Paint.Style.STROKE);
        paint.setStrokeWidth(1.5f * d);
        paint.setColor(0xFF39A0FF);
        canvas.drawRoundRect(card, 14f * d, 14f * d, paint);

        // Title
        String title = switch (mode) {
            case MODE_WORLD_PICKER -> "World Mods (Save Slot " + Math.max(0, targetSlot) + ")";
            case MODE_SERVER_CONSENT -> "Server Requests Temporary Mods";
            default -> "SolarSim Mods";
        };
        paint.setStyle(Paint.Style.FILL);
        paint.setTypeface(Typeface.DEFAULT);
        paint.setFakeBoldText(true);
        paint.setTextSize(17f * d);
        paint.setColor(0xFFEAF4FF);
        canvas.drawText(title, cx + 18f * d, cy + 30f * d, paint);
        paint.setFakeBoldText(false);

        // Close button (except consent uses Accept/Decline)
        if (mode != MODE_SERVER_CONSENT) {
            drawButton(canvas, cx + cw - 78f * d, cy + 12f * d, 64f * d, 28f * d, "Close", 0xFF223552, d, "close", "");
        }

        float y = cy + 52f * d;
        if (mode == MODE_SERVER_CONSENT) {
            paint.setTypeface(Typeface.DEFAULT);
            paint.setTextSize(12f * d);
            paint.setColor(0xFF9AC5F0);
            canvas.drawText(cut(consentServerName + " uses the temporary sandbox-verified mods below:", cw - 36f * d), cx + 18f * d, y + 10f * d, paint);
            y += 24f * d;
            long totalBytes = 0;
            for (ModManager.OfferedMod om : consentOffers) totalBytes += om.sizeBytes();
            int fit = Math.max(1, (int) ((cy + ch - 108f * d - y) / (52f * d)));
            int from = firstRow(canvas, consentOffers.size(), fit, cx + cw - 18f * d, cy + ch - 104f * d, d);
            for (int i = from; i < Math.min(from + fit, consentOffers.size()); i++) {
                ModManager.OfferedMod om = consentOffers.get(i);
                String badge = om.signed() ? "SIGNED " + om.signerFingerprint() : "UNSIGNED";
                String platTag = (om.platforms() == null || om.platforms().isEmpty()) ? "" : "  |  " + compactPlatformLabels(om.platforms());
                drawRow(canvas, cx + 16f * d, y, cw - 32f * d, 46f * d,
                        om.name() + " v" + om.version(),
                        badge + "  |  " + Math.max(1, om.sizeBytes() / 1024) + " KB" + platTag + "  |  Sandbox Verified",
                        om.signed() ? 0xFF26D07C : 0xFFFFB74D, d, null, null);
                y += 52f * d;
            }
            paint.setTextSize(11f * d);
            paint.setColor(0xFF8BE38B);
            canvas.drawText("Verified before running. Automatically deleted when you disconnect.", cx + 18f * d, cy + ch - 64f * d, paint);
            float bw = Math.min(178f * d, (cw - 48f * d) * 0.5f);
            drawButton(canvas, cx + 18f * d, cy + ch - 46f * d, bw, 32f * d, "Decline & Cancel", 0xFF5A2328, d, "decline", "");
            drawButton(canvas, cx + cw - 18f * d - bw, cy + ch - 46f * d, bw, 32f * d,
                    "Accept (" + Math.max(1, totalBytes / 1024) + " KB)", 0xFF1F6E43, d, "accept", "");
            return;
        }

        // Manager / World Picker toolbar
        if (mode == MODE_MANAGER) {
            float u = (cw - 32f * d) / 528f; // all five fit on a narrow phone too
            drawButton(canvas, cx + 16f * d, y, 92f * u, 30f * d, "Installed", !browseOnline ? 0xFF28609A : 0xFF223552, d, "tab_installed", "");
            drawButton(canvas, cx + 16f * d + 98f * u, y, 108f * u, 30f * d, "Browse Online", browseOnline ? 0xFF28609A : 0xFF223552, d, "tab_online", "");
            drawButton(canvas, cx + 16f * d + 212f * u, y, 122f * u, 30f * d, "Import .ssmod", 0xFF1F4E7A, d, "import", "");
            drawButton(canvas, cx + 16f * d + 340f * u, y, 84f * u, 30f * d, "Rescan", 0xFF223552, d, "rescan", "");
            drawButton(canvas, cx + 16f * d + 430f * u, y, 98f * u, 30f * d, "Open Folder", 0xFF223552, d, "folder", "");
            y += 40f * d;
        }

        if (mode == MODE_MANAGER && browseOnline) {
            if (onlineLoading) {
                paint.setTypeface(Typeface.DEFAULT);
                paint.setTextSize(13f * d);
                paint.setColor(0xFF9AC5F0);
                canvas.drawText("Loading catalog from mods.solarsim.fun...", cx + 18f * d, y + 24f * d, paint);
            } else if (onlineResults.isEmpty()) {
                paint.setTypeface(Typeface.DEFAULT);
                paint.setTextSize(13f * d);
                paint.setColor(0xFF9AB4D2);
                canvas.drawText("No online mods found (or offline).", cx + 18f * d, y + 24f * d, paint);
            } else {
                List<ModRegistryClient.RemoteMod> found = onlineResults;
                int fit = Math.max(1, (int) ((cy + ch - 34f * d - y) / (54f * d)));
                int from = firstRow(canvas, found.size(), fit, cx + cw - 16f * d, cy + ch - 32f * d, d);
                for (int i = from; i < Math.min(from + fit, found.size()); i++) {
                    ModRegistryClient.RemoteMod rm = found.get(i);
                    boolean installed = mgr != null && mgr.discoveredMods().stream().anyMatch(m -> rm.slug().equals(m.id()));
                    String plats = (rm.platforms() == null || rm.platforms().isEmpty()) ? "" : " (" + String.join(",", rm.platforms()) + ")";
                    String titleLine = rm.name() + " v" + rm.latestVersion() + " [" + rm.side() + "]" + plats;
                    String subLine = (rm.signed() ? "Signed  |  " : "") + rm.downloads() + " dl  |  " + rm.summary();
                    drawRow(canvas, cx + 16f * d, y, cw - 32f * d, 48f * d, titleLine, subLine,
                            installed ? 0xFF26D07C : 0xFF39A0FF, d,
                            installed ? "REMOVE" : "INSTALL",
                            installed ? "rm:" + rm.slug() : "in:" + rm.slug(), rm.official() ? "Official add-on" : null);
                    y += 54f * d;
                }
            }
            if (statusBanner != null && !statusBanner.isEmpty()) {
                paint.setTextSize(11f * d);
                paint.setColor(0xFFFFD166);
                canvas.drawText(cut(statusBanner, cw - 176f * d), cx + 18f * d, cy + ch - 12f * d, paint);
            }
            return;
        }

        List<ModContainer> mods = new ArrayList<>();
        if (mgr != null) for (ModContainer c : mgr.discoveredMods()) {
            if (mode != MODE_WORLD_PICKER || c.manifest == null || c.manifest.side() != ModSide.CLIENT) mods.add(c);
        }
        Set<String> enabled = mgr == null ? Set.of()
                : (mode == MODE_WORLD_PICKER ? mgr.savedModsForSlot(targetSlot) : mgr.globalEnabledClientMods());

        if (mods.isEmpty()) {
            paint.setTypeface(Typeface.DEFAULT);
            paint.setTextSize(13f * d);
            paint.setColor(0xFF9AB4D2);
            canvas.drawText("No mods installed yet. Import a .ssmod or .jar file to get started.", cx + 18f * d, y + 24f * d, paint);
        } else {
            int fit = Math.max(1, (int) ((cy + ch - 34f * d - y) / (54f * d)));
            int from = firstRow(canvas, mods.size(), fit, cx + cw - 16f * d, cy + ch - 32f * d, d);
            for (int i = from; i < Math.min(from + fit, mods.size()); i++) {
                ModContainer c = mods.get(i);
                boolean on = enabled.contains(c.id());
                String plats = c.manifest != null ? " (" + ModManager.formatPlatforms(c.manifest.platforms()) + ")" : "";
                String titleLine = (c.manifest != null ? c.manifest.name() + " v" + c.manifest.version() : c.archiveFile.getName())
                        + (c.manifest != null ? " [" + c.manifest.side() + "]" + plats : "");
                String subLine = (c.isSigned() ? "Signed " + c.inspection.signerFingerprint() : "Unsigned")
                        + "  |  " + c.status + (c.statusMessage != null ? " - " + c.statusMessage : "");
                int accent = (c.status == ModContainer.Status.REJECTED_SANDBOX
                        || c.status == ModContainer.Status.REJECTED_SIGNATURE
                        || c.status == ModContainer.Status.INCOMPATIBLE_PLATFORM
                        || c.status == ModContainer.Status.MISSING_DEPENDENCY
                        || c.status == ModContainer.Status.CRASHED)
                        ? 0xFFFF5252 : (on ? 0xFF26D07C : 0xFF6B85A6);
                drawRow(canvas, cx + 16f * d, y, cw - 32f * d, 48f * d, titleLine, subLine, accent, d,
                        on ? "ON" : "OFF", c.id());
                y += 54f * d;
            }
        }

        if (statusBanner != null && !statusBanner.isEmpty()) {
            paint.setTextSize(11f * d);
            paint.setColor(0xFFFFD166);
            canvas.drawText(cut(statusBanner, cw - 176f * d), cx + 18f * d, cy + ch - 12f * d, paint);
        }
    }

    public boolean onTap(float x, float y) {
        if (!open) return false;
        ModManager mgr = ModManager.get();
        for (HitRect hr : hits) {
            if (!hr.contains(x, y)) continue;
            switch (hr.action) {
                case "close": close(); return true;
                case "decline":
                    open = false;
                    if (onConsentDecline != null) onConsentDecline.run();
                    return true;
                case "accept":
                    open = false;
                    if (onConsentAccept != null) onConsentAccept.run();
                    return true;
                case "page":
                    page += Integer.parseInt(hr.arg);
                    return true;
                case "tab_installed":
                    browseOnline = false;
                    page = 0;
                    return true;
                case "tab_online":
                    browseOnline = true;
                    page = 0;
                    refreshOnlineCatalog();
                    return true;
                case "import":
                    if (mgr != null) mgr.backend().requestImportMod();
                    return true;
                case "folder":
                    if (mgr != null) mgr.backend().openModsFolder();
                    return true;
                case "rescan":
                    if (mgr != null) {
                        int n = mgr.scanInstalledMods().size();
                        statusBanner = "Scanned " + n + " mod archive(s).";
                    }
                    return true;
                case "toggle":
                    if (mgr != null) {
                        if (hr.arg.startsWith("in:")) {
                            String slug = hr.arg.substring(3);
                            installOnlineAsync(slug, mgr);
                            return true;
                        }
                        if (hr.arg.startsWith("rm:")) {
                            String id = hr.arg.substring(3);
                            ModRegistryClient.removeMod(id, mgr.backend().modsDir());
                            mgr.deactivateMod(id);
                            mgr.scanInstalledMods();
                            statusBanner = "Removed " + id;
                            return true;
                        }
                        if (mode == MODE_WORLD_PICKER) {
                            Set<String> set = mgr.savedModsForSlot(targetSlot);
                            if (!set.remove(hr.arg)) set.add(hr.arg);
                            mgr.setSavedModsForSlot(targetSlot, set);
                        } else {
                            boolean nowOn = !mgr.globalEnabledClientMods().contains(hr.arg);
                            mgr.setGlobalModEnabled(hr.arg, nowOn);
                        }
                    }
                    return true;
                default:
                    return true;
            }
        }
        return true; // modal eats clicks
    }

    private void refreshOnlineCatalog() {
        onlineLoading = true;
        statusBanner = "Contacting mods.solarsim.fun...";
        Thread t = new Thread(() -> {
            try {
                ModManager mm = ModManager.get();
                String plat = mm != null ? mm.backend().platform().id() : "";
                onlineResults = ModRegistryClient.search("", "", plat);
                statusBanner = "Found " + onlineResults.size() + " compatible mod(s) on mods.solarsim.fun";
            } catch (Exception e) {
                onlineResults = List.of();
                statusBanner = "Offline: " + e.getMessage();
            } finally {
                onlineLoading = false;
            }
        }, "solarsim-mods-browse");
        t.setDaemon(true);
        t.start();
    }

    private void installOnlineAsync(String slug, ModManager mgr) {
        statusBanner = "Downloading & verifying " + slug + "...";
        Thread t = new Thread(() -> {
            try {
                boolean isAndroid = mgr.backend().platform() == net.notaglitch.solarsim.api.ModPlatform.ANDROID;
                ModRegistryClient.downloadAndInstall(slug, null, mgr.backend().modsDir(), isAndroid);
                mgr.scanInstalledMods();
                statusBanner = "Installed " + slug + " (sandbox verified)";
            } catch (Exception e) {
                statusBanner = "Install failed: " + e.getMessage();
            }
        }, "solarsim-mods-install");
        t.setDaemon(true);
        t.start();
    }

    private void drawRow(Canvas c, float x, float y, float w, float h, String title, String sub, int accent, float d, String toggleLabel, String modId) {
        drawRow(c, x, y, w, h, title, sub, accent, d, toggleLabel, modId, null);
    }

    /** {@code badge}: a label drawn before the second line, or null */
    private void drawRow(Canvas c, float x, float y, float w, float h, String title, String sub, int accent, float d, String toggleLabel, String modId, String badge) {
        card.set(x, y, x + w, y + h);
        paint.setStyle(Paint.Style.FILL);
        paint.setColor(0xFF152740);
        c.drawRoundRect(card, 8f * d, 8f * d, paint);
        paint.setColor(accent);
        c.drawRect(x, y + 6f * d, x + 4f * d, y + h - 6f * d, paint);
        paint.setTypeface(Typeface.DEFAULT);
        paint.setFakeBoldText(true);
        paint.setTextSize(12.5f * d);
        paint.setColor(0xFFEAF4FF);
        float room = w - (toggleLabel != null && modId != null ? 84f : 20f) * d;
        c.drawText(cut(title, room), x + 12f * d, y + 18f * d, paint);
        paint.setFakeBoldText(false);
        paint.setTypeface(Typeface.DEFAULT);
        paint.setTextSize(10f * d);
        float at = 12f * d;
        if (badge != null) {
            float bw = paint.measureText(badge) + 12f * d;
            card.set(x + at, y + 25f * d, x + at + bw, y + 41f * d);
            paint.setColor(0xFFFFD166);
            c.drawRoundRect(card, 8f * d, 8f * d, paint);
            paint.setColor(0xFF1A1405);
            c.drawText(badge, x + at + 6f * d, y + 36.5f * d, paint);
            at += bw + 6f * d;
            room -= bw + 6f * d;
        }
        paint.setColor(0xFF9AC0E5);
        c.drawText(cut(sub, room), x + at, y + 36f * d, paint);
        if (toggleLabel != null && modId != null) {
            int btnColor = "ON".equals(toggleLabel) ? 0xFF1F6E43 : 0xFF334766;
            drawButton(c, x + w - 66f * d, y + 10f * d, 54f * d, 28f * d, toggleLabel, btnColor, d, "toggle", modId);
        }
    }

    private static String compactPlatformLabels(List<String> platforms) {
        if (platforms.size() >= 8) return "all 8 platforms";
        if (platforms.size() <= 4) return String.join(",", platforms);
        return platforms.get(0) + "," + platforms.get(1) + ",+" + (platforms.size() - 2);
    }

    private void drawButton(Canvas c, float x, float y, float w, float h, String label, int bg, float d, String action, String arg) {
        card.set(x, y, x + w, y + h);
        paint.setStyle(Paint.Style.FILL);
        paint.setColor(bg);
        c.drawRoundRect(card, 6f * d, 6f * d, paint);
        paint.setTypeface(Typeface.DEFAULT);
        paint.setFakeBoldText(true);
        paint.setTextSize(11f * d);
        paint.setColor(0xFFFFFFFF);
        float tw = paint.measureText(label);
        if (tw > w - 6f * d) { // a narrow phone
            paint.setTextSize(11f * d * (w - 6f * d) / tw);
            tw = paint.measureText(label);
        }
        c.drawText(label, x + (w - tw) * 0.5f, y + h * 0.5f + 4f * d, paint);
        paint.setFakeBoldText(false);
        hits.add(new HitRect(x, y, x + w, y + h, action, arg));
    }
}
