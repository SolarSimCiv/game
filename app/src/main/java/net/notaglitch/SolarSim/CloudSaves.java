package net.notaglitch.SolarSim;

import android.graphics.RectF;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Base64;
import java.util.List;
import org.json.JSONArray;
import org.json.JSONObject;

/**
 * Three galaxies kept on solarsim.fun for each account, as the same .ssworld files that travel between devices. Nothing is
 * sent or fetched unless the player asks. Every change names the revision that was on screen: if another device was there
 * first the server refuses, and the player chooses again. A galaxy only leaves this device once its replacement is safe.
 */
final class CloudSaves {
    static final int SLOTS = 3, MAX_BYTES = 8 << 20;
    static final int U_OPEN = 10_000_001, U_SIGN_IN = 10_000_002, U_RELOAD = 10_000_003, U_GET = 10_000_004, U_REPLACE = 10_000_005,
            U_SWAP = 10_000_006, U_DELETE = 10_000_007, U_ENTRY = 10_000_010, U_LOCAL = 20_000_000; // U_LOCAL + a galaxy's number
    private static final long PATIENCE = 120_000;

    static final class Entry {
        int revision;
        String name = "", version = "";
        long size, savedAt;
        boolean empty() { return size == 0; }
    }

    private interface Answer { void come(int status, byte[] body); }

    private final SimView v;
    boolean open;
    /** the one that is looked at, from 1; 0 for the list of all three */
    int at;
    private boolean swapping;
    Entry[] entries;
    private String account = "";
    String problem = "", busy = "";
    private CloudHttp request;
    private Answer answer;
    private long since;

    CloudSaves(SimView v) { this.v = v; }

    // ---------------------------------------------------------------- asking

    private NagSocial.Profile profile() { return v.host == null ? NagSocial.Snapshot.signedOut("").profile : v.host.nagSnapshot().profile; }

    private void ask(String doing, String method, String path, String json, Answer then) {
        String token = v.host == null ? null : v.host.nagAccessToken();
        if (token == null) {
            problem = "Your account isn't connected right now. Try again in a moment.";
            return;
        }
        busy = doing;
        problem = "";
        answer = then;
        since = System.currentTimeMillis();
        request = CloudHttp.start(method, path, token, json);
    }

    /** every frame, also when something else is on screen */
    void poll() {
        if (request == null) return;
        int status = request.status();
        if (status == 0 && System.currentTimeMillis() - since < PATIENCE) return;
        byte[] body = status > 0 ? request.body() : new byte[0];
        request.close();
        Answer then = answer;
        request = null;
        answer = null;
        busy = "";
        then.come(status, body);
        v.invalidate();
    }

    private static JSONObject json(byte[] body) {
        try { return new JSONObject(new String(body, StandardCharsets.UTF_8)); }
        catch (Exception e) { return new JSONObject(); }
    }

    private static Entry entry(JSONObject o) {
        Entry e = new Entry();
        e.revision = o.optInt("revision");
        e.name = o.optString("name", "");
        e.version = o.optString("version", "");
        e.size = o.optLong("size");
        e.savedAt = o.optLong("savedAt");
        return e;
    }

    void reload() {
        entries = null;
        account = profile().id;
        ask("Looking at your cloud saves...", "GET", "", null, (status, body) -> {
            JSONArray list = status == 200 ? json(body).optJSONArray("saves") : null;
            if (list == null || list.length() < SLOTS) {
                problem = why(status, body);
                return;
            }
            Entry[] in = new Entry[SLOTS];
            for (int i = 0; i < SLOTS; i++) in[i] = entry(list.optJSONObject(i));
            entries = in;
        });
    }

    private static String why(int status, byte[] body) {
        if (status <= 0) return "solarsim.fun can't be reached. Your galaxies on this device are as they were.";
        if (status == 401) return "Your sign-in has run out. Please sign in again.";
        if (status == 429) return "That was a lot at once. Please wait a few minutes.";
        String said = json(body).optString("error", "");
        return status == 404 || said.isEmpty() || said.length() > 120 ? "Cloud saves aren't available right now." : said;
    }

    /** a change was refused or never answered: says so, and shows what is there now */
    private void failed(int status, byte[] body, String more) {
        String text = why(status, body);
        JSONObject now = status == 409 ? json(body).optJSONObject("save") : null;
        if (now != null) {
            entries[at - 1] = entry(now);
            text = "Another device has changed this cloud save since. This is what it is now.";
        } else if (status <= 0) entries = null; // it may have arrived all the same
        problem = more + text;
    }

    private void upload(int id, Runnable then, String more) {
        byte[] file;
        SimView.SlotInfo s = v.slotById(id);
        try {
            file = WorldFiles.pack(v.prefs(), id, s);
        } catch (java.io.IOException e) {
            problem = more + "This galaxy can't be read.";
            return;
        }
        if (file.length > MAX_BYTES) {
            problem = more + "This galaxy is too large for a cloud save.";
            return;
        }
        int slot = at;
        ask("Copying \u201c" + s.name + "\u201d to the cloud...", "PUT", "/" + slot,
                "{\"base\":" + entries[slot - 1].revision + ",\"file\":\"" + Base64.getEncoder().encodeToString(file) + "\"}", (status, body) -> {
            JSONObject now = status == 200 ? json(body).optJSONObject("save") : null;
            if (now == null) {
                failed(status, body, more);
                return;
            }
            entries[slot - 1] = entry(now);
            then.run();
        });
    }

    private interface Arrived { void as(int id); }

    private void download(Arrived then) {
        Entry e = entries[at - 1];
        ask("Copying \u201c" + e.name + "\u201d to this device...", "GET", "/" + at + "?revision=" + e.revision, null, (status, body) -> {
            if (status != 200) {
                failed(status, body, "");
                return;
            }
            int id;
            try {
                id = WorldFiles.add(v.prefs(), body);
            } catch (java.io.IOException x) {
                problem = "This galaxy can't be added. " + x.getMessage() + ".";
                return;
            }
            v.refreshSlots();
            then.as(id);
        });
    }

    // ---------------------------------------------------------------- choosing

    /** the same galaxy on this device, as it was or as it has become */
    private SimView.SlotInfo twin(Entry e) {
        SimView.SlotInfo best = null;
        for (SimView.SlotInfo s : v.slots) if (s.name.equals(e.name) && (best == null || s.savedAt > best.savedAt)) best = s;
        return best;
    }

    private static String when(long t) { return "saved " + SimView.ago(System.currentTimeMillis() - t); }

    private static String compared(long cloud, long here) { return cloud > here ? "The cloud one is newer" : cloud < here ? "The one on this device is newer" : "Both were saved at the same time"; }

    private void put(int id) {
        SimView.SlotInfo s = v.slotById(id);
        Entry e = entries[at - 1];
        if (s == null) return;
        Runnable go = () -> upload(id, () -> v.toast("\u201c" + s.name + "\u201d is in the cloud"), "");
        if (e.empty()) go.run();
        else v.showConfirm("Replace this cloud save?", "\u201c" + e.name + "\u201d in the cloud, " + when(e.savedAt) + ", will be replaced by \u201c" + s.name + "\u201d, " + when(s.savedAt)
                + ". " + compared(e.savedAt, s.savedAt) + ".", "Replace", "Cancel", go, null);
    }

    private void swap(int id) {
        SimView.SlotInfo s = v.slotById(id);
        Entry e = entries[at - 1];
        if (s == null) return;
        v.showConfirm("Swap these galaxies?", "\u201c" + e.name + "\u201d comes to this device, and \u201c" + s.name + "\u201d goes to the cloud and leaves this device.", "Swap", "Cancel", () -> download(got -> {
            swapping = false;
            if (got == id) {
                v.toast("Both are the same already");
                return;
            }
            upload(id, () -> {
                v.deleteSlot(id);
                v.refreshSlots();
                v.toast("Swapped \u201c" + e.name + "\u201d and \u201c" + s.name + "\u201d");
            }, "\u201c" + e.name + "\u201d was copied to this device, but \u201c" + s.name + "\u201d stays here as well. ");
        }), null);
    }

    boolean onUi(int i) {
        if (i == U_OPEN) {
            open = true;
            at = 0;
            swapping = false;
            v.listScroll = 0;
            if (profile().signedIn() && request == null) reload();
            return true;
        }
        if (!open || i < U_OPEN) return false;
        if (!busy.isEmpty()) return true;
        if (i == U_SIGN_IN) {
            if (!v.host.nagLogin()) v.toast("Signing in isn't available right now");
        } else if (i == U_RELOAD) reload();
        else if (entries == null) return true;
        else if (i >= U_LOCAL) {
            if (at > 0 && swapping) swap(i - U_LOCAL);
            else if (at > 0) put(i - U_LOCAL);
        } else if (i > U_ENTRY && i <= U_ENTRY + SLOTS) {
            at = i - U_ENTRY;
            problem = "";
            v.listScroll = 0;
        } else if (at > 0 && !entries[at - 1].empty()) {
            Entry e = entries[at - 1];
            SimView.SlotInfo twin = twin(e);
            if (i == U_GET) download(id -> v.toast("\u201c" + e.name + "\u201d is in your saved galaxies"));
            else if (i == U_REPLACE && twin != null) {
                v.showConfirm("Replace the one on this device?", "\u201c" + twin.name + "\u201d on this device, " + when(twin.savedAt) + ", will be replaced by the cloud one, " + when(e.savedAt) + ". "
                        + compared(e.savedAt, twin.savedAt) + ".", "Replace", "Cancel", () -> download(id -> {
                    if (id != twin.id) v.deleteSlot(twin.id);
                    v.refreshSlots();
                    v.toast("\u201c" + e.name + "\u201d now is the cloud one");
                }), null);
            } else if (i == U_SWAP) {
                swapping = true;
                v.listScroll = 0;
            } else if (i == U_DELETE) {
                int slot = at;
                v.showConfirm("Delete this cloud save?", "\u201c" + e.name + "\u201d will be gone from the cloud. Galaxies on your devices stay.", "Delete", "Cancel",
                        () -> ask("Deleting the cloud save...", "DELETE", "/" + slot, "{\"base\":" + e.revision + "}", (status, body) -> {
                    JSONObject now = status == 200 ? json(body).optJSONObject("save") : null;
                    if (now == null) failed(status, body, "");
                    else entries[slot - 1] = entry(now);
                }), null);
            }
        }
        return true;
    }

    /** true when there was a step to go back */
    boolean back() {
        if (!open) return false;
        if (!busy.isEmpty()) return true; // a galaxy is on its way: what is waiting for it must still be here
        v.listScroll = 0;
        problem = "";
        if (swapping) swapping = false;
        else if (at > 0) at = 0;
        else open = false;
        return true;
    }

    // ---------------------------------------------------------------- showing

    private float y;

    private SimView.Btn row(int id, int style, int icon, String label, String sub, boolean on, float high) {
        RectF l = v.listRect;
        float top = y, gap = 8 * v.dp;
        y += high * v.dp + gap;
        if (top + high * v.dp <= l.top || top >= l.bottom) return null;
        SimView.Btn b = v.btn(id, style, icon, label, on, l.left, top, l.right, top + high * v.dp);
        if (sub != null) b.sub = sub;
        return b;
    }

    private void text(String s) {
        for (String line : lines(s)) {
            y -= 8 * v.dp;
            row(0, SimView.ST_NOTE, 0, line, null, false, 30);
        }
        y += 6 * v.dp;
    }

    private List<String> lines(String s) {
        v.text.setTextSize(14 * v.dp);
        List<String> out = new ArrayList<>();
        StringBuilder b = new StringBuilder();
        for (String word : s.split(" ")) {
            if (b.length() > 0 && v.text.measureText(b + " " + word) > v.listRect.width() - 20 * v.dp) {
                out.add(b.toString());
                b.setLength(0);
            }
            b.append(b.length() > 0 ? " " : "").append(word);
        }
        out.add(b.toString());
        return out;
    }

    private static String size(long bytes) { return bytes < 1 << 20 ? Math.max(1, bytes >> 10) + " KB" : (bytes >> 20) + "." + (bytes >> 10) % 1024 * 10 / 1024 + " MB"; }

    private static String about(Entry e) { return e.empty() ? "Empty" : SimView.ago(System.currentTimeMillis() - e.savedAt) + (e.version.isEmpty() ? "" : " \u00b7 " + e.version) + " \u00b7 " + size(e.size); }

    void build() {
        float side = 12 * v.dp, wide = Math.min(v.getWidth() - 2 * side, 560 * v.dp), x = (v.getWidth() - wide) / 2;
        v.listRect.set(x, v.topBarH + 6 * v.dp, x + wide, v.getHeight() - side);
        y = v.listRect.top - v.listScroll + 8 * v.dp;
        NagSocial.Profile who = profile();
        if (!who.signedIn() && busy.isEmpty()) {
            entries = null;
            at = 0;
            text("Sign in to Not a Glitch to keep up to three galaxies in the cloud and open them on your other devices.");
            row(U_SIGN_IN, 11, 11, "Sign in", null, true, 56);
        } else if (!busy.isEmpty()) text(busy);
        else {
            if (!who.id.equals(account)) { // someone else has signed in
                at = 0;
                swapping = false;
                reload();
            }
            if (!problem.isEmpty()) text(problem);
            if (entries == null) row(U_RELOAD, 11, 11, "Try again", null, true, 56);
            else if (at == 0) all();
            else one(entries[at - 1]);
        }
        v.listMax = Math.max(0, y + v.listScroll - v.listRect.top - v.listRect.height());
        if (v.listScroll > v.listMax) v.listScroll = v.listMax;
    }

    private void all() {
        text("Three galaxies for your account. They are only copied when you ask.");
        for (int i = 0; i < SLOTS; i++) row(U_ENTRY + i + 1, 16, 0, entries[i].empty() ? "Cloud save " + (i + 1) : entries[i].name, about(entries[i]), false, 76);
    }

    private void one(Entry e) {
        if (!e.empty() && !swapping) {
            text("\u201c" + e.name + "\u201d \u00b7 " + about(e));
            row(U_GET, 11, SimView.U_GEN_SHAPE_NEXT, "Copy to this device", null, true, 52);
            SimView.SlotInfo twin = twin(e);
            if (twin != null) row(U_REPLACE, 11, 16, "Replace the one on this device", null, false, 52);
            if (!v.slots.isEmpty()) row(U_SWAP, 11, 16, "Swap with one on this device", null, false, 52);
            row(U_DELETE, 11, SimView.U_GAL_BACK, "Delete from the cloud", null, false, 52);
        }
        text(v.slots.isEmpty() ? "There are no galaxies on this device." : swapping ? "Which galaxy should take the place of \u201c" + e.name + "\u201d?"
                : e.empty() ? "This cloud save is empty. Choose a galaxy to copy here:" : "Or replace it with one of these:");
        for (SimView.SlotInfo s : v.slots) row(U_LOCAL + s.id, 16, 0, s.name, (s.creative ? "Creative \u00b7 " : "Civilization \u00b7 ") + SimView.ago(System.currentTimeMillis() - s.savedAt), false, 68);
    }
}
