package net.notaglitch.SolarSim;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.IdentityHashMap;
import java.util.List;
import net.notaglitch.SolarSim.mods.ModManager;

/**
 * The host's side of giving its mods to the players: what each of them was offered and accepted, the files on their way,
 * and how much their mods may send back. A file goes out a few pieces at a time, as fast as the player confirms them, so
 * that the game's own messages are never stuck behind it.
 */
final class ModShare {
    /** pieces under way to one player; each is about 64 KB */
    private static final int WINDOW = 4;

    private static final class Line {
        List<String> offered = List.of();
        final HashSet<String> taken = new HashSet<>();
        final ArrayDeque<String> queue = new ArrayDeque<>();
        String id;
        int seq, flying, dropped;
        boolean said, ready;
        double packets, bytes;
        long at;
        String leaving = "";
    }

    /** whether players without a mod get it from here, and how big all of them together may be */
    boolean push = true;
    long maxBytes = 32L << 20;
    double packetsPerSecond = 40, bytesPerSecond = 512 * 1024;

    private final Coop coop;
    private final IdentityHashMap<Net.Peer, Line> lines = new IdentityHashMap<>();

    ModShare(Coop coop) { this.coop = coop; }

    /** whether this player is in the game, rather than still at the door */
    boolean has(Net.Peer p) { return lines.containsKey(p); }
    boolean ready(Net.Peer p) {
        Line l = lines.get(p);
        return l != null && l.ready;
    }
    List<Net.Peer> players() { return new ArrayList<>(lines.keySet()); }

    void joined(Net.Peer p) {
        Line l = new Line();
        l.packets = packetsPerSecond * 2;
        l.bytes = bytesPerSecond * 2;
        l.at = Coop.nowMs();
        lines.put(p, l);
    }

    /** why they are about to be gone */
    void leaving(Net.Peer p, String reason) {
        Line l = lines.get(p);
        if (l != null) l.leaving = reason;
    }

    /** @return why they went, or null if they had never got in */
    String left(Net.Peer p) {
        Line l = lines.remove(p);
        return l == null ? null : l.leaving;
    }

    /** tells a player which mods this game has; also when that has changed */
    void offer(Net.Peer p) {
        Line l = lines.get(p);
        if (l == null) return;
        ModManager mm = ModManager.get();
        l.offered = mm == null ? List.of() : mm.offeredIds();
        l.taken.clear();
        l.queue.clear();
        l.id = null;
        l.flying = 0;
        l.ready = false;
        l.said = l.offered.isEmpty();
        p.send("MOD_OFFER", l.offered.isEmpty() ? "[]" : mm.offersJson(push, maxBytes));
    }

    /** the host's mods are different now */
    void changed() { for (Net.Peer p : players()) offer(p); }

    /** @param body the mods they need, or "1" for all of them */
    void accept(Net.Peer p, String body) {
        Line l = lines.get(p);
        ModManager mm = ModManager.get();
        if (l == null || mm == null || !push) return;
        HashSet<String> asked = new HashSet<>();
        for (String id : body.split(",")) asked.add(id.trim());
        for (String id : l.offered) // in the order they start in
            if ((asked.contains("1") || asked.contains(id)) && mm.mayPush(id, maxBytes) && l.taken.add(id)) l.queue.add(id);
    }

    void arrived(Net.Peer p) {
        Line l = lines.get(p);
        if (l != null && l.flying > 0) l.flying--;
    }

    void saidReady(Net.Peer p) {
        Line l = lines.get(p);
        if (l != null) l.said = true;
    }

    void tick() {
        ModManager mm = ModManager.get();
        for (Net.Peer p : players()) {
            Line l = lines.get(p);
            if (l == null || !p.alive) continue;
            while (mm != null && l.flying < WINDOW && (l.id != null || !l.queue.isEmpty())) {
                if (l.id == null) {
                    l.id = l.queue.poll();
                    l.seq = 0;
                }
                String piece = mm.pushFrame(l.id, l.seq);
                if (piece == null) {
                    l.id = null;
                    continue;
                }
                l.seq++;
                l.flying++;
                if (!p.send("MOD_CHUNK", piece)) break;
            }
            if (l.said && !l.ready && l.id == null && l.queue.isEmpty()) {
                l.ready = true;
                PlayerHooks.on.ready(coop, p);
            }
        }
    }

    /** whether a packet this long from this player's mods is let through */
    boolean allows(Net.Peer p, int length) {
        Line l = lines.get(p);
        if (l == null) return false;
        long now = Coop.nowMs();
        double s = Math.max(0, now - l.at) / 1000.0;
        l.at = now;
        l.packets = Math.min(packetsPerSecond * 2, l.packets + s * packetsPerSecond);
        l.bytes = Math.min(bytesPerSecond * 2, l.bytes + s * bytesPerSecond);
        if (l.packets < 1 || l.bytes < length) {
            if (l.dropped++ % 1000 == 0) SolarSimLog.log("Mods", "WARN", "Dropping packets: the mods of " + p.name + " send more than this game allows");
            return false;
        }
        l.packets--;
        l.bytes -= length;
        return true;
    }
}
