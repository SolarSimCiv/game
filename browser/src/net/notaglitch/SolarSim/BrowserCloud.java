package net.notaglitch.SolarSim;

import java.util.Map;

/**
 * Three galaxies kept on solarsim.fun for a signed-in player, below the browser's own on the Saved Games screen. Nothing
 * goes up or comes down unless the player asks. Every change names the revision the player saw, so the website refuses it
 * when another device was first. web/hal.js does the talking; only on the website, elsewhere there are no cloud saves.
 */
final class BrowserCloud {
    private BrowserCloud() {}

    /** HB.cloudState() */
    private static final int NONE = 0, SIGNED_OUT = 1, LOADING = 2, READY = 3;
    private static final int U_UP = 32000, U_SIGN = 31600, U_RETRY = 31601, U_STOP = 31602, U_LOAD = 31610, U_DEL = 31620, U_PUT = 31630, U_SWAP = 31640;

    private static int picking = -1, screen = -1;
    private static String busy;
    /** what to do with the answer to what was asked last */
    private static java.util.function.Consumer<String> then;

    private static final class Row {
        int slot;
        long size, savedAt;
        String name = "", version = "";
    }

    private static Row row(int slot) {
        for (String l : ConsoleNative.cloudList().split("\n")) {
            String[] c = l.split("\t", -1);
            if (c.length < 5 || !c[0].equals("" + slot)) continue;
            Row r = new Row();
            r.slot = slot;
            r.size = Long.parseLong(c[1]);
            r.savedAt = Long.parseLong(c[2]);
            r.version = c[3];
            r.name = c[4];
            return r;
        }
        return null;
    }

    // ---- the screen

    /** "To cloud" left of a galaxy's Download button */
    static void upload(SimView v, int slot, float r, float t) {
        float d = v.dp;
        if (ConsoleNative.cloudState() == READY && busy == null && picking < 0) v.btn(U_UP + slot, 2, BrowserSaves.UP, "To cloud", false, r - 98f * d, t, r, t + 30f * d);
    }

    /** the part below the browser's own galaxies; how much room it took */
    static float rows(SimView v, float l, float t, float r) {
        float d = v.dp, y = t, h = 64f * d, gap = 8f * d;
        int state = ConsoleNative.cloudState();
        if (state == NONE) return 0f;
        SimView.SlotInfo from = v.slotById(picking);
        if (from == null) picking = -1;
        y = v.optHead(busy != null ? busy : from != null ? "Where should " + from.name + " go?" : "Cloud saves", l, r, y + 4f * d, 32f * d) + 4f * d;
        if (state == SIGNED_OUT) {
            if (v.vis(y, 56f * d)) v.btn(U_SIGN, 11, Icons.PLUS, "Sign in for cloud saves", false, l, y, r, y + 56f * d).sub = "Keep 3 galaxies on solarsim.fun and play them anywhere";
            return y + 56f * d + gap - t;
        }
        if (state != READY) {
            if (v.vis(y, 56f * d)) v.btn(state == LOADING ? 0 : U_RETRY, 11, Icons.RESET, state == LOADING ? "Looking for your cloud saves..." : "Can't reach your cloud saves", false, l, y, r, y + 56f * d)
                    .sub = state == LOADING ? "" : "Tap to try again";
            return y + 56f * d + gap - t;
        }
        for (int i = 1; i <= 3; i++, y += h + gap) {
            Row c = row(i);
            if (c == null || !v.vis(y, h)) continue;
            boolean empty = c.size == 0;
            v.btn(0, SimView.ST_SLOT, 0, empty ? "Empty" : c.name, false, l, y, r, y + h).sub = empty ? "Cloud save " + i
                    : "Saved " + SimView.ago(System.currentTimeMillis() - c.savedAt) + " · " + c.version + " · " + Math.max(1, c.size / 1024) + " KB";
            if (busy != null) continue;
            float top = y + 14f * d, x = r - 12f * d;
            if (from != null) {
                v.btn(U_PUT + i, 2, BrowserSaves.UP, empty ? "Put here" : "Replace", empty, x - 92f * d, top, x, top + 36f * d);
                if (!empty) v.btn(U_SWAP + i, 2, BrowserSaves.BOTH, "Swap", false, x - 184f * d, top, x - 100f * d, top + 36f * d);
            } else if (!empty) {
                v.btn(U_DEL + i, 1, SimView.U_GAL_BACK, null, false, x - 36f * d, top, x, top + 36f * d);
                v.btn(U_LOAD + i, 2, BrowserSaves.DOWN, "Load", false, x - 128f * d, top, x - 44f * d, top + 36f * d);
            }
        }
        if (from != null && busy == null) {
            if (v.vis(y, 44f * d)) v.btn(U_STOP, 2, Icons.CLOSE, "Cancel", false, l, y, r, y + 44f * d);
            y += 44f * d + gap;
        }
        return y - t;
    }

    static boolean press(SimView v, int id) {
        if (id == U_SIGN) {
            ConsoleNative.cloudSignIn();
            return true;
        }
        if (id == U_RETRY) {
            ConsoleNative.cloudRefresh();
            return true;
        }
        if (id == U_STOP) {
            picking = -1;
            return true;
        }
        if (id > U_UP && id < U_UP + 200) {
            picking = id - U_UP;
            v.listScroll = 1e6f; // the screen brings it back to the last row
            return true;
        }
        if (id <= U_LOAD || id > U_SWAP + 3) return false;
        int i = id % 10, what = id - i;
        Row c = row(i);
        if (c == null || busy != null) return true;
        SimView.SlotInfo from = v.slotById(picking);
        if (what == U_LOAD) {
            if (!BrowserSaves.full(v)) ask("Loading " + c.name + "...", "get", i, "", "", t -> BrowserSaves.open(v, t));
        } else if (what == U_DEL) {
            v.showConfirm("Delete " + c.name + " from the cloud?", "This can't be undone. Galaxies in this browser stay.", "Delete", "Cancel",
                    () -> ask("Deleting...", "del", i, "", "", t -> v.toast("Deleted " + c.name + " from the cloud")), null);
        } else if (from != null && what == U_PUT) {
            if (c.size == 0) put(v, from, i);
            else v.showConfirm("Replace " + c.name + "?", "Cloud save " + i + " was saved " + ago(c.savedAt) + ". " + from.name + " in this browser was saved " + ago(from.savedAt)
                    + ". The old cloud save will be gone.", "Replace", "Cancel", () -> put(v, from, i), null);
        } else if (from != null && what == U_SWAP) {
            v.showConfirm("Swap these galaxies?", from.name + " goes to the cloud, and " + c.name + " comes to this browser.", "Swap", "Cancel", () -> swap(v, from, c), null);
        }
        return true;
    }

    private static String ago(long at) { return SimView.ago(System.currentTimeMillis() - at); }

    private static void ask(String say, String what, int slot, String info, String text, java.util.function.Consumer<String> done) {
        busy = say;
        then = done;
        ConsoleNative.cloudAsk(what, slot, info, text);
    }

    private static void put(SimView v, SimView.SlotInfo s, int to) { put(v, s.id, to, () -> v.toast(s.name + " is in the cloud"), null); }

    private static Runnable failed;

    private static void put(SimView v, int slot, int to, Runnable done, Runnable undo) {
        if (slot == v.currentSlot) v.saveGame();
        v.refreshSlots();
        SimView.SlotInfo s = v.slotById(slot);
        if (s == null) return;
        failed = undo;
        ask("Saving " + s.name + " to the cloud...", "put", to, BrowserSaves.info(s), BrowserSaves.write(v, slot), t -> {
            picking = -1;
            done.run();
        });
    }

    /** the cloud's galaxy is kept here before anything there changes, so stopping halfway leaves one too many, never one too few */
    private static void swap(SimView v, SimView.SlotInfo from, Row c) {
        ask("Loading " + c.name + "...", "get", c.slot, "", "", text -> {
            Map<String, String> f = BrowserSaves.one(text);
            if (f == null) {
                v.showConfirm("Can't swap", "The cloud save is damaged, or comes from a newer version of the game. Nothing was changed.", "OK", "Close", null, null);
                return;
            }
            int come = BrowserSaves.add(v, f, 1);
            put(v, from.id, c.slot, () -> {
                v.deleteSlot(from.id);
                v.refreshSlots();
                v.toast("Swapped " + from.name + " and " + c.name);
            }, () -> {
                v.deleteSlot(come);
                v.refreshSlots();
            });
        });
    }

    /** every frame */
    static void tick(SimView v) {
        if (v.screen != screen) { // looked up again each time the screen opens
            screen = v.screen;
            picking = -1;
            if (screen == 3 && busy == null) ConsoleNative.cloudRefresh();
        }
        if (busy == null) return;
        String a = ConsoleNative.cloudAnswer();
        if (a == null) return;
        busy = null;
        Runnable undo = failed;
        failed = null;
        if (a.startsWith("+")) {
            then.accept(a.substring(1));
            return;
        }
        if (a.startsWith("?")) { // it may have arrived after all, so a swap keeps both here
            picking = -1;
            v.showConfirm("No answer from solarsim.fun", undo != null ? "Both galaxies are kept in this browser. Check your cloud saves, then delete the one you don't need here."
                    : "Your galaxy is still in this browser. Check your cloud saves to see whether it arrived.", "OK", "Close", null, null);
            return;
        }
        if (undo != null) undo.run();
        v.showConfirm(a.startsWith("=") ? "The cloud save has changed" : "That didn't work", a.startsWith("=") ? "Another device was first. Nothing was overwritten. Look at it again before you choose."
                : a.substring(1) + " Nothing was changed.", "OK", "Close", null, null);
    }
}
