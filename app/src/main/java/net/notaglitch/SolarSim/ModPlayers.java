package net.notaglitch.SolarSim;

import java.util.ArrayList;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ConcurrentLinkedQueue;
import java.util.concurrent.atomic.AtomicInteger;
import net.notaglitch.SolarSim.mods.CrashIsolator;
import net.notaglitch.SolarSim.mods.ModManager;
import net.notaglitch.SolarSim.mods.ModNetworkImpl;
import net.notaglitch.SolarSim.mods.SimulationHost;
import net.notaglitch.solarsim.api.ModId;
import net.notaglitch.solarsim.api.event.CancellableEvent;
import net.notaglitch.solarsim.api.event.ServerEvents;
import net.notaglitch.solarsim.api.server.ModHttpClient;
import net.notaglitch.solarsim.api.server.PlayerHandle;
import net.notaglitch.solarsim.api.server.ServerHandle;
import net.notaglitch.solarsim.api.server.ServerPermission;
import net.notaglitch.solarsim.api.sim.EmpireHandle;
import net.notaglitch.solarsim.api.sim.GalaxyHandle;

/**
 * Players and the server as Java mods see them, their events, and the packets between the copies of a mod. The same for a
 * dedicated server and for a player who hosts; in single player and for the hosting player, packets stay in the game.
 */
final class ModPlayers extends PlayerHooks implements ModNetworkImpl.Sender {
    /** what a dedicated server does differently from a player who hosts */
    interface Dedicated {
        String name();
        boolean operator(Net.Peer p);
        void say(String text);
        void save();
        ModHttpClient http();
    }

    /** makes this the way players meet the mods of this manager; null takes it away */
    static void install(ModManager mm) {
        if (mm == null) {
            on = NONE;
            return;
        }
        ModPlayers p = new ModPlayers(mm);
        mm.network().setSender(p);
        on = p;
    }

    private static final int MAX_LOCAL = 1024, MAX_TEXT = 4000;
    /** messages waiting for a player before mods have to wait their turn: well before the game gives up on the connection */
    private static final int BUSY = 60;

    private record Local(String channel, String payload, boolean toServer) {}

    private final ModManager mm;
    private final Host server = new Host();
    private final Map<Net.Peer, Player> players = new IdentityHashMap<>();
    private final Player self = new Player(null);
    private final ConcurrentLinkedQueue<Local> local = new ConcurrentLinkedQueue<>();
    private final AtomicInteger waiting = new AtomicInteger();
    private final Set<String> told = ConcurrentHashMap.newKeySet();
    private volatile SimView v;
    private volatile Coop coop;
    private volatile Dedicated dedicated;
    private boolean save;

    private ModPlayers(ModManager mm) { this.mm = mm; }

    /** this is a dedicated server; its mods can have the handle from the start */
    void dedicate(SimView v, Dedicated d) {
        this.v = v;
        dedicated = d;
        mm.setServerHandle(server);
    }

    void starting() { mm.events().dispatch(new ServerEvents.ServerStartingEvent(server)); }

    // ---------------------------------------------------------------- hooks

    @Override void tick(SimView v) {
        this.v = v;
        mm.tick();
        for (int n = waiting.get(); n > 0; n--) { // what these send in turn waits for the next tick
            Local p = local.poll();
            if (p == null) break;
            waiting.decrementAndGet();
            mm.network().dispatchIncoming(p.channel, p.toServer ? Optional.of(self) : Optional.empty(), p.payload);
        }
        if (save) {
            save = false;
            if (dedicated != null) dedicated.save();
            else v.saveGame();
        }
    }

    @Override void hosting(Coop c) {
        v = c.v;
        coop = c;
        if (dedicated == null) {
            mm.setServerHandle(server);
            starting();
        }
        mm.events().dispatch(new ServerEvents.ServerStartedEvent(server));
    }

    @Override void closing(Coop c) {
        if (coop != c) return;
        mm.events().dispatch(new ServerEvents.ServerStoppingEvent(server));
        if (dedicated == null) mm.setServerHandle(null);
        players.clear();
        coop = null;
    }

    @Override String joining(Coop c, Net.Peer p) {
        if (!mm.events().has(ServerEvents.PlayerPreJoinEvent.class)) return null;
        var e = mm.events().dispatch(new ServerEvents.PlayerPreJoinEvent(p.name, account(p), ""));
        return !e.isCancelled() ? null : e.cancelReason().isBlank() ? e.kickReason() : e.cancelReason();
    }

    @Override void joined(Coop c, Net.Peer p) { mm.events().dispatch(new ServerEvents.PlayerJoinEvent(player(p), server)); }
    @Override void ready(Coop c, Net.Peer p) { mm.events().dispatch(new ServerEvents.PlayerReadyEvent(player(p), server)); }

    @Override void left(Coop c, Net.Peer p, String reason) {
        Player who = player(p);
        players.remove(p);
        mm.events().dispatch(new ServerEvents.PlayerLeaveEvent(who, server, reason));
    }

    private static String why(CancellableEvent e, String otherwise) { return e.cancelReason().isBlank() ? otherwise : e.cancelReason(); }

    @Override String chat(Coop c, Net.Peer from, String channel, String text) {
        if (!mm.events().has(ServerEvents.ChatMessageEvent.class)) return text;
        Player who = from == null ? self : player(from);
        var e = mm.events().dispatch(new ServerEvents.ChatMessageEvent(who, channel, text));
        if (e.isCancelled()) {
            if (!e.cancelReason().isBlank()) who.write(e.cancelReason());
            return null;
        }
        return ChatChannels.clean(e.message());
    }

    @Override String command(Coop c, Net.Peer from, String text) {
        if (!mm.events().has(ServerEvents.CommandExecuteEvent.class)) return null;
        var e = mm.events().dispatch(new ServerEvents.CommandExecuteEvent(from == null ? self : player(from), ChatCommands.verb(text), text));
        return e.isCancelled() ? why(e, "A mod stopped this command") : null;
    }

    /** @return the text to send, or null if a mod stopped it; {@code answer} gets the reason */
    String privateMessage(Net.Peer from, String to, String text, StringBuilder answer) {
        if (!mm.events().has(ServerEvents.PrivateMessageEvent.class)) return text;
        var e = mm.events().dispatch(new ServerEvents.PrivateMessageEvent(player(from), to, text));
        if (!e.isCancelled()) return ChatChannels.clean(e.message());
        answer.append(why(e, "A mod stopped this message"));
        return null;
    }

    @Override String run(Net.Peer from, boolean operator, String verb, String text) {
        return mm.executeCommand(verb, text, from == null ? dedicated != null ? Optional.empty() : Optional.of(self) : Optional.of(player(from)), operator);
    }

    @Override void packet(Coop c, Net.Peer from, String channel, String payload) {
        mm.network().dispatchIncoming(channel, from == null ? Optional.empty() : Optional.of(player(from)), payload);
    }

    // ---------------------------------------------------------------- packets

    /** in a game this device joined, rather than its own */
    private static boolean guest(Coop c) { return c != null && !c.net.host; }

    private void stay(String channel, String payload, boolean toServer) {
        if (waiting.incrementAndGet() > MAX_LOCAL) {
            waiting.decrementAndGet();
            return;
        }
        local.add(new Local(channel, payload, toServer));
    }

    private void out(Net.Peer p, String channel, String payload) {
        Coop c = coop;
        if (c == null || !p.alive || p.id <= 0 || !c.share.ready(p)) return;
        if (p.backlog() > BUSY) once("slow " + p.id, "Dropping mod packets to " + p.name + ", whose connection can't keep up");
        else p.send("MOD_PKT", channel + "\t" + payload);
    }

    @Override public void sendToServer(String channel, String payload) {
        SimView v = this.v;
        Coop c = v == null ? null : v.coop;
        if (guest(c)) {
            Net.Peer link = c.net.link;
            if (link == null) return;
            if (link.backlog() > BUSY) once("slow host", "Dropping mod packets to the host: more are sent than the connection can take");
            else c.net.send("MOD_PKT", channel + "\t" + payload);
        }
        else if (dedicated == null) stay(channel, payload, true);
    }

    @Override public void sendToPlayer(int seat, String channel, String payload) {
        SimView v = this.v;
        if (v != null && guest(v.coop)) return;
        if (seat == 0) {
            if (dedicated == null) stay(channel, payload, false);
            return;
        }
        Coop c = coop;
        if (c != null) for (Net.Peer p : c.net.peers) if (p.id == seat) out(p, channel, payload);
    }

    @Override public void broadcast(String channel, String payload) {
        SimView v = this.v;
        if (v != null && guest(v.coop)) return;
        Coop c = coop;
        if (c != null) for (Net.Peer p : c.net.peers) out(p, channel, payload);
        if (dedicated == null) stay(channel, payload, false);
    }

    // ---------------------------------------------------------------- handles

    private void once(String key, String message) {
        if (told.add(key)) SolarSimLog.log("Mods", "WARN", message);
    }

    /** whether the mod that is calling may do this; it is the game's own thread's business either way */
    private boolean may(ServerPermission what) {
        if (CrashIsolator.async()) throw new IllegalStateException("Players and the server can't be used from runAsync");
        String mod = CrashIsolator.current();
        if (mm.allows(mod, what)) return true;
        once(mod + " " + what, "The settings don't allow " + mod + " this: " + what.id());
        return false;
    }

    private static String account(Net.Peer p) {
        return p.nagAuthenticated && p.accountId != null ? p.accountId : p.offlineAuthenticated ? "offline:" + p.name : "";
    }

    private Player player(Net.Peer p) { return players.computeIfAbsent(p, Player::new); }

    private static String text(String s) {
        String t = s == null ? "" : s.replace('\t', ' ').replace("\r", "");
        return t.length() > MAX_TEXT ? t.substring(0, MAX_TEXT) : t;
    }

    private final class Player implements PlayerHandle {
        final Net.Peer peer;
        /** the game forgets it when they leave */
        private final String name;

        Player(Net.Peer peer) {
            this.peer = peer;
            name = peer == null ? null : peer.name;
        }

        @Override public int seatId() { return peer == null ? 0 : peer.id; }
        @Override public String accountId() { return peer == null ? "" : account(peer); }
        @Override public String displayName() {
            if (peer != null) return name;
            Coop c = coop;
            return c != null ? c.net.myName : v == null ? "Player" : v.multiplayerName();
        }
        @Override public boolean isOperator() { return peer == null || dedicated != null && dedicated.operator(peer); }
        @Override public Optional<EmpireHandle> empire() {
            if (CrashIsolator.async()) throw new IllegalStateException("The simulation can't be used from runAsync");
            Coop c = coop;
            if (c == null || !c.vsMode()) return SimulationHost.Current.empire();
            if (peer == null) return SimulationHost.Current.empire();
            VsGame.Profile p = c.vsGame == null ? null : c.vsGame.forPeer(peer);
            return p == null ? Optional.empty() : Optional.of(ModSimulation.of(mm, v, p).empire());
        }
        /** without asking whether a mod may */
        void write(String message) {
            if (peer != null) peer.send("ADMIN_FEEDBACK", text(message));
            else if (v != null && v.civView != null) v.civView.hub.system(text(message));
        }
        @Override public void sendMessage(String message) { if (may(ServerPermission.CHAT)) write(message); }
        @Override public void sendToast(String message) {
            if (!may(ServerPermission.CHAT)) return;
            String t = Net.clean(text(message).replace('\n', ' '));
            if (peer != null) peer.send("EV", t);
            else if (v != null) v.toast(t);
        }
        @Override public void sendPacket(ModId channel, byte[] payload) {
            String mod = CrashIsolator.current();
            if (mod != null) mm.network().forMod(mod).sendToPlayer(this, channel, payload);
        }
        @Override public void kick(String reason) { server.kick(this, reason); }
        @Override public boolean isReady() {
            Coop c = coop;
            return peer == null || c != null && c.share.ready(peer);
        }
        @Override public boolean isConnected() {
            Coop c = coop;
            return peer == null ? v != null && !guest(v.coop) : peer.alive && c != null && c.share.has(peer);
        }
        @Override public boolean equals(Object o) { return o instanceof Player p && p.peer == peer; }
        @Override public int hashCode() { return System.identityHashCode(peer); }
        @Override public String toString() { return displayName() + " (" + seatId() + ")"; }
    }

    private final class Host implements ServerHandle {
        @Override public String serverName() {
            Coop c = coop;
            return dedicated != null ? dedicated.name() : c == null ? "" : c.net.gameName;
        }
        @Override public String gameMode() {
            Coop c = coop;
            return c != null && c.vsMode() ? "vs" : "coop";
        }
        @Override public int maxPlayers() {
            Coop c = coop;
            return c == null ? 0 : c.net.maxPlayers;
        }
        @Override public List<PlayerHandle> players() {
            Coop c = coop;
            List<PlayerHandle> out = new ArrayList<>();
            if (CrashIsolator.async()) throw new IllegalStateException("Players can't be used from runAsync");
            if (c == null) return out;
            if (dedicated == null) out.add(self);
            for (Net.Peer p : c.net.peers) if (p.alive && c.share.has(p)) out.add(player(p));
            return List.copyOf(out);
        }
        @Override public Optional<PlayerHandle> findPlayer(String who) {
            if (who == null) return Optional.empty();
            for (PlayerHandle p : players()) if (!p.accountId().isEmpty() && p.accountId().equals(who)) return Optional.of(p);
            for (PlayerHandle p : players()) if (p.displayName().equalsIgnoreCase(who.trim())) return Optional.of(p);
            return Optional.empty();
        }
        @Override public void broadcast(String message) {
            if (!may(ServerPermission.CHAT)) return;
            if (dedicated != null) {
                dedicated.say(message);
                return;
            }
            for (PlayerHandle p : players()) ((Player) p).write(message);
        }
        @Override public void kick(PlayerHandle who, String reason) {
            Coop c = coop;
            if (may(ServerPermission.PLAYERS) && c != null && who instanceof Player p && p.peer != null) c.kick(p.peer, reason);
        }
        @Override public void ban(String who, String reason) { if (may(ServerPermission.PLAYERS) && v != null) HostBans.ban(v, coop, who, reason); }
        @Override public boolean unban(String who) { return may(ServerPermission.PLAYERS) && v != null && HostBans.unban(v, who); }
        @Override public List<String> bans() { return v == null ? List.of() : List.copyOf(HostBans.names(v)); }
        @Override public boolean isOperator(PlayerHandle who) { return who instanceof Player p && p.isOperator(); }
        @Override public boolean isDedicated() { return dedicated != null; }
        @Override public boolean allows(ServerPermission what) { return mm.allows(CrashIsolator.current(), what); }
        @Override public int speedIndex() { return v == null ? 0 : v.speedIdx; }
        @Override public void setSpeedIndex(int index) {
            if (!may(ServerPermission.TIME) || v == null) return;
            v.speedIdx = Math.max(0, Math.min(v.speeds().length - 1, index));
            if (coop != null) coop.timeChanged();
        }
        @Override public boolean isPaused() { return v != null && v.paused; }
        @Override public void setPaused(boolean paused) {
            if (!may(ServerPermission.TIME) || v == null) return;
            v.paused = paused;
            if (coop != null) coop.timeChanged();
        }
        @Override public Optional<GalaxyHandle> galaxy() { return SimulationHost.Current.galaxy(); }
        @Override public void triggerSave() { if (may(ServerPermission.SAVE)) save = true; }
        @Override public Optional<ModHttpClient> http() {
            return dedicated == null || !mm.allows(CrashIsolator.current(), ServerPermission.HTTP) ? Optional.empty() : Optional.ofNullable(dedicated.http());
        }
    }
}
