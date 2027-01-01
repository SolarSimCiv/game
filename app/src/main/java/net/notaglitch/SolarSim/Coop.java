package net.notaglitch.SolarSim;

import net.notaglitch.SolarSim.mods.ModManager;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.Locale;
import java.util.Map;

/**
 * Co-op play over {@link Net}: one shared civilisation.
 *
 * The host runs the economy (income, research, traders, events) and sends the whole civilisation about once a second.
 * Joiners don't run the economy; they fly their craft and act, and send what changed since the host's last copy:
 * spending and earnings as amounts (so two players spending at once both count), everything else record by record.
 * Craft are flown by whoever is watching their star system (the host first, then the lowest player number); the others
 * see that player's copy.
 */
final class Coop {
    final SimView v;
    final Net net;
    final VsGame vsGame;       // non-null for the authoritative VS host only
    final HashSet<Integer> alliedSeats = new HashSet<>();
    int incomingAllianceFrom = -1;
    final HashSet<Integer> warringSeats = new HashSet<>();
    int incomingPeaceFrom = -1;
    boolean started;          // joiner: the shared galaxy is loaded
    String welcome;           // joiner: galaxy line from the host, waiting for the first copy
    long nextSendAt;
    long nextSysSendAt;
    int seq;
    final ArrayList<Diff> pending = new ArrayList<>();
    LinkedHashMap<String, String> base;           // joiner: host state plus what was already sent
    final HashMap<Integer, Integer> viewers = new HashMap<>(); // player id -> star system on screen
    int lastHostSpeed = -1;
    boolean lastHostPaused;
    boolean lastHostAiming, hostAiming;
    int timeSeq, lastTimeSeq;
    long localTimeGraceUntil;
    boolean sysDirty;
    String lastSentSysKey = "";
    String lastGalBody = "";
    /** VS.: the other players' territory for the galaxy map: {colour, home, then sys, reach*10 pairs}, with their names */
    final ArrayList<int[]> playerTerritory = new ArrayList<>();
    final ArrayList<String> playerTerritoryNames = new ArrayList<>();
    final ArrayList<Integer> playerTerritoryIntel = new ArrayList<>();
    final ArrayList<Integer> playerTerritoryDay = new ArrayList<>();
    /** Set only by OP_TERR / FOG_STATE sent from a dedicated server. */
    boolean operatorMapView;
    boolean serverFogOfWar;
    final HashSet<Integer> chartSeats = new HashSet<>();
    int incomingChartsFrom = -1;
    final HashSet<Integer> cohabSeats = new HashSet<>();
    int incomingCohabFrom = -1;
    final HashMap<Integer, String> vsReconStatus = new HashMap<>();
    final HashMap<Integer, Boolean> vsReconBusy = new HashMap<>();
    final HashMap<Integer, String> pendingSys = new HashMap<>();
    final HashMap<Integer, String> pendingSaved = new HashMap<>();
    final HashMap<Body, double[]> bodyCorr = new HashMap<>();
    final HashMap<Body, OrbitCorr> orbitCorr = new HashMap<>();
    long lastAdvNs = 0;
    double smoothFrameScale = 1.0;
    final HashSet<String> localCraftTouched = new HashSet<>();
    final HashSet<String> localCraftDeleted = new HashSet<>();
    String status = "";
    /** host: its mods and the players */
    final ModShare share = new ModShare(this);
    /** joiner: the mods of this game */
    final JoinedMods joinedMods = new JoinedMods(this);
    private boolean opened;
    /** host, Versus: what players traded since their last state, and those who were told to go back a step */
    private final java.util.IdentityHashMap<Net.Peer, java.util.List<String>> vsDeals = new java.util.IdentityHashMap<>();
    private final java.util.IdentityHashMap<Net.Peer, Boolean> vsBack = new java.util.IdentityHashMap<>();

    static final class OrbitCorr {
        Body parent;
        double dAng, dRad, dVr, dVt;

        OrbitCorr(Body p, double a, double r, double vr, double vt) {
            parent = p;
            dAng = a;
            dRad = r;
            dVr = vr;
            dVt = vt;
        }
    }

    /** a source of time in nanoseconds; tests put a fake one in {@link #testClock} */
    interface NanoClock {
        long nanos();
    }

    /**
     * Where co-op reads the time: frame pacing, send timing and grace windows. Left null in the game, so the real clocks
     * are read exactly as before. A test sets a fake that moves a fixed step per frame drawn, so two simulated players
     * keep in step the same way however loaded the machine is; it must put back null when done.
     */
    static volatile NanoClock testClock;

    static long nowNs() {
        NanoClock c = testClock;
        return c != null ? c.nanos() : System.nanoTime();
    }

    static long nowMs() {
        NanoClock c = testClock;
        return c != null ? c.nanos() / 1_000_000L : System.currentTimeMillis();
    }

    void resetFrameClock() {
        lastAdvNs = 0;
        smoothFrameScale = 1.0;
    }

    void resetPaceWindow() {
        pace = 1.0;
        paceAccHost = 0;
        paceAccMy = 0;
        lastPaceAt = 0;
        paceDay = Double.NaN;
        ranDays = 0;
    }

    /** Scales step sizes by real wall-clock dt relative to 60 Hz so focus-loss FPS drops don't slow or rubber-band. */
    double frameScale() {
        return frameScaleAt(nowNs());
    }

    double frameScaleAt(long nowNs) {
        if (lastAdvNs == 0) {
            lastAdvNs = nowNs;
            smoothFrameScale = 1.0;
            return 1.0;
        }
        double dtSec = (nowNs - lastAdvNs) / 1e9;
        lastAdvNs = nowNs;
        if (dtSec <= 0.002 || dtSec > 0.5) {
            smoothFrameScale = 1.0;
            if (dtSec > 0.5 && !net.host && pace > 1.25) resetPaceWindow();
            return 1.0;
        }
        double raw = Math.max(0.25, Math.min(8.0, dtSec * 60.0));
        if (raw < smoothFrameScale * 0.72) {
            smoothFrameScale = raw;
            if (!net.host && pace > 1.25) resetPaceWindow();
        } else if (raw > smoothFrameScale * 1.38) {
            smoothFrameScale = raw;
        } else {
            smoothFrameScale = smoothFrameScale * 0.75 + raw * 0.25;
        }
        return smoothFrameScale;
    }

    double simRatePerSec() {
        double physScale = v.civActive() ? v.physMul() : 1.0;
        return Math.max(0.048, v.speed() * SimView.DAY * physScale);
    }

    static final class Diff {
        int seq, ctr;
        double[] res = new double[Civ.NRES];
        final ArrayList<String> sets = new ArrayList<>();
        final ArrayList<String> dels = new ArrayList<>();
        final ArrayList<String> touched = new ArrayList<>();
        /** trades, which the host's mods are asked about */
        final ArrayList<String> deals = new ArrayList<>();

        boolean empty() {
            if (!sets.isEmpty() || !dels.isEmpty() || !touched.isEmpty()) return false;
            for (double r : res) if (Math.abs(r) > 1e-9) return false;
            return true;
        }
    }

    Coop(SimView v, Net net) {
        this.v = v;
        this.net = net;
        this.vsGame = net.host && "vs".equals(net.mode) ? new VsGame(this) : null;
    }

    boolean vsMode() { return "vs".equals(net.mode); }

    void applyAllianceState(String state) {
        String[] parts = state.split("\t", -1);
        alliedSeats.clear();
        if (parts.length > 0) for (String s : parts[0].split(",")) {
            try {
                int id = Integer.parseInt(s.trim());
                if (id >= 0 && id <= Net.MAX_DEDICATED_PLAYERS) alliedSeats.add(id);
            } catch (NumberFormatException ignored) { }
        }
        incomingAllianceFrom = -1;
        if (parts.length > 1) {
            try { incomingAllianceFrom = Integer.parseInt(parts[1].trim()); }
            catch (NumberFormatException ignored) { }
        }
    }

    void applyWarState(String state) {
        String[] parts = state.split("\t", -1);
        warringSeats.clear();
        if (parts.length > 0) for (String s : parts[0].split(",")) try {
            int id = Integer.parseInt(s.trim());
            if (id >= 0 && id <= Net.MAX_DEDICATED_PLAYERS) warringSeats.add(id);
        } catch (NumberFormatException ignored) { }
        incomingPeaceFrom = -1;
        if (parts.length > 1) try { incomingPeaceFrom = Integer.parseInt(parts[1].trim()); }
        catch (NumberFormatException ignored) { }
    }

    String warActionText(int seat) {
        if (!warringSeats.contains(seat)) return "Declare war";
        return incomingPeaceFrom == seat ? "Accept peace" : "Offer peace";
    }

    void warAction(int seat, boolean allianceWar) {
        if (!vsMode() || seat < 0 || seat == net.myId) return;
        String action = warringSeats.contains(seat)
                ? incomingPeaceFrom == seat ? "PEACE_ACCEPT" : "PEACE_OFFER"
                : allianceWar ? "WAR_ALLIANCE" : "WAR_DECLARE";
        if (net.host) {
            if (vsGame == null) return;
            String no = null;
            if (action.equals("WAR_DECLARE") || action.equals("WAR_ALLIANCE"))
                no = vsGame.askedWar(0, seat, false);
            else if (action.equals("PEACE_OFFER")) no = vsGame.askedWar(0, seat, true);
            if (no != null) {
                v.toast(no);
                return;
            }
            if (action.equals("WAR_DECLARE") || action.equals("WAR_ALLIANCE"))
                vsGame.declareWar(0, seat, allianceWar);
            else if (action.equals("PEACE_OFFER")) vsGame.proposePeace(0, seat);
            else vsGame.acceptPeace(0, seat);
        } else net.send(action, Integer.toString(seat));
        v.toast(action.equals("PEACE_ACCEPT") ? "Peace response sent" :
                action.equals("PEACE_OFFER") ? "Peace offer sent" :
                allianceWar ? "Alliance war declared" : "War declared");
    }

    String allianceActionText(int seat) {
        return alliedSeats.contains(seat) ? "End alliance"
                : incomingAllianceFrom == seat ? "Accept" : "Invite";
    }

    void allianceAction(int seat) {
        if (!vsMode() || seat < 0 || seat == net.myId) return;
        String action = alliedSeats.contains(seat) ? "ALLY_BREAK"
                : incomingAllianceFrom == seat ? "ALLY_ACCEPT" : "ALLY_REQ";
        if (net.host) {
            if (vsGame == null) return;
            if (action.equals("ALLY_BREAK")) vsGame.breakAlliance(0, seat);
            else if (action.equals("ALLY_ACCEPT")) vsGame.accept(0, seat);
            else vsGame.invite(0, seat);
        } else net.send(action, String.valueOf(seat));
        v.toast(action.equals("ALLY_REQ") ? "Alliance invitation sent"
                : action.equals("ALLY_ACCEPT") ? "Alliance accepted" : "Alliance ended");
    }

    void applyTreatyState(String state) {
        String[] parts = state.split("\t", -1);
        chartSeats.clear();
        cohabSeats.clear();
        incomingChartsFrom = -1;
        incomingCohabFrom = -1;
        if (parts.length > 0) for (String s : parts[0].split(",")) try {
            int id = Integer.parseInt(s.trim());
            if (id >= 0 && id <= Net.MAX_DEDICATED_PLAYERS) chartSeats.add(id);
        } catch (NumberFormatException ignored) { }
        if (parts.length > 1) try { incomingChartsFrom = Integer.parseInt(parts[1].trim()); }
        catch (NumberFormatException ignored) { }
        if (parts.length > 2) for (String s : parts[2].split(",")) try {
            int id = Integer.parseInt(s.trim());
            if (id >= 0 && id <= Net.MAX_DEDICATED_PLAYERS) cohabSeats.add(id);
        } catch (NumberFormatException ignored) { }
        if (parts.length > 3) try { incomingCohabFrom = Integer.parseInt(parts[3].trim()); }
        catch (NumberFormatException ignored) { }
    }

    void applyReconState(String body) {
        vsReconStatus.clear();
        vsReconBusy.clear();
        if (body == null) return;
        for (String line : body.split("\n")) {
            String[] f = line.split("\t", 3);
            if (f.length < 3) continue;
            try {
                int seat = Integer.parseInt(f[0].trim());
                vsReconBusy.put(seat, "1".equals(f[1].trim()));
                vsReconStatus.put(seat, f[2]);
            } catch (NumberFormatException ignored) { }
        }
    }

    String chartsActionText(int seat) {
        return chartSeats.contains(seat) ? "End star charts"
                : incomingChartsFrom == seat ? "Accept charts (150 cr)" : "Share star charts";
    }

    void chartsAction(int seat) {
        if (!vsMode() || seat < 0 || seat == net.myId) return;
        String action = chartSeats.contains(seat) ? "CHARTS_BREAK"
                : incomingChartsFrom == seat ? "CHARTS_ACCEPT" : "CHARTS_REQ";
        if (net.host) {
            if (vsGame == null) return;
            if (action.equals("CHARTS_BREAK")) vsGame.breakCharts(0, seat);
            else if (action.equals("CHARTS_ACCEPT")) {
                if (!vsGame.acceptCharts(0, seat)) return;
            } else vsGame.offerCharts(0, seat);
        } else net.send(action, String.valueOf(seat));
        v.toast(action.equals("CHARTS_REQ") ? "Star charts offer sent"
                : action.equals("CHARTS_ACCEPT") ? "Star charts response sent" : "Star charts ended");
    }

    String cohabActionText(int seat) {
        return cohabSeats.contains(seat) ? "End cohabitation"
                : incomingCohabFrom == seat ? "Accept cohabitation" : "Offer cohabitation";
    }

    void cohabAction(int seat) {
        if (!vsMode() || seat < 0 || seat == net.myId) return;
        String action = cohabSeats.contains(seat) ? "COHAB_BREAK"
                : incomingCohabFrom == seat ? "COHAB_ACCEPT" : "COHAB_REQ";
        if (net.host) {
            if (vsGame == null) return;
            if (action.equals("COHAB_BREAK")) vsGame.breakCohab(0, seat);
            else if (action.equals("COHAB_ACCEPT")) vsGame.acceptCohab(0, seat);
            else vsGame.offerCohab(0, seat);
        } else net.send(action, String.valueOf(seat));
        v.toast(action.equals("COHAB_REQ") ? "Cohabitation offer sent"
                : action.equals("COHAB_ACCEPT") ? "Cohabitation agreed" : "Cohabitation ended");
    }

    String reconActionText(int seat) {
        if (Boolean.TRUE.equals(vsReconBusy.get(seat))) return "In progress";
        return vsReconStatus.containsKey(seat) ? "Refresh map" : "Map territory";
    }

    String reconStatusText(int seat) {
        return vsReconStatus.get(seat);
    }

    void reconAction(int seat) {
        if (!vsMode() || seat < 0 || seat == net.myId) return;
        if (net.host) {
            if (vsGame == null) return;
            String err = vsGame.launchVsRecon(0, seat);
            if (err != null) v.toast(err);
        } else {
            net.send("RECON_LAUNCH", String.valueOf(seat));
        }
    }

    boolean host() {
        return net.host;
    }

    int mySys() {
        return (v.screen == 0 || v.coop == this) && v.currentSystem != null && v.galaxy != null && v.currentSystem.owner == v.galaxy ? v.currentSystem.index : -1;
    }

    /** whether this player flies the craft in star system {@code sys} */
    boolean flies(int sys) {
        if (sys < 0) return false;
        if (net.host) return true;
        int best = Integer.MAX_VALUE;
        for (Map.Entry<Integer, Integer> e : viewers.entrySet()) if (e.getValue() == sys && e.getKey() < best) best = e.getKey();
        return best == Integer.MAX_VALUE || best >= net.myId;
    }

    String hud() {
        if (net.host) {
            int n = net.players();
            Online.Result r = net.online;
            String on = net.relayCode != null ? " · online"
                    : !net.onlineDone ? " · going online..." : r != null && r.code != null ? " · online" : " · Wi-Fi only";
            return (vsMode() ? "VS. host" : "Co-op host") + on + " · " + n + " player" + (n == 1 ? "" : "s");
        }
        String modeName = vsMode() ? "VS." : "Co-op";
        return Net.hostIsServer ? modeName + " · " + net.playerName(net.myId) + " on " + net.gameName
                : modeName + " · " + net.playerName(net.myId) + " in " + net.hostName + "'s game";
    }

    /** where the game's code is: it is kept out of the HUD and messages, so a stream or screenshot doesn't give it away */
    String codePlace() {
        return vsMode() ? "Menu > Players & Alliances" : "Menu > Players";
    }

    /** tapping the co-op bar: how friends can join. Never the code itself */
    String details() {
        if (!net.host) return vsMode()
                ? "VS. with " + net.hostName + " · each civilization has its own species, resources and research; alliances share exploration. The server code is in " + codePlace()
                : "Co-op with " + net.hostName + " · resources and research are shared. The server code is in " + codePlace() + ". Use Menu > Disconnect to leave";
        Online.Result r = net.online;
        String s = "Your codes are in " + codePlace() + ".";
        if (net.relayCode != null) return "Friends anywhere can join through your relay server. " + s;
        else if (Net.relaySocketAddr0()) s = (net.relayStatus.length() > 0 ? "Relay: " + net.relayStatus + ". " : "Connecting to the relay... ") + s;
        if (!net.onlineDone) return s + " Still checking whether friends elsewhere can join...";
        if (r == null || r.code == null) return s + " " + (r == null ? "Online play isn't available on this network" : r.status);
        return "Friends anywhere can join. " + s + (r.forwarded ? "" : " (Forward TCP port " + Net.GAME_PORT + " to this phone first.)");
    }

    // =========================================================== per frame

    /** joiner: messages put off until the host's galaxy is built here */
    private final java.util.ArrayDeque<Net.Msg> held = new java.util.ArrayDeque<>();

    private boolean awaitingGalaxy() {
        return !net.host && !started && v.worldLoad != null && v.worldLoad.joining && v.worldLoad.holding();
    }

    void poll() {
        if (net.closed) return;
        if (net.host && !opened) {
            opened = true;
            PlayerHooks.on.hosting(this);
        }
        ArrayList<Net.Msg> batch = new ArrayList<>();
        Net.Msg m;
        int guard = 0;
        while (!awaitingGalaxy() && guard++ < 50 && (m = held.isEmpty() ? net.inbox.poll() : held.poll()) != null) batch.add(m);
        int lastSnap = -1;
        HashMap<Integer, Integer> lastLiveSys = null;
        if (!net.host && started && batch.size() > 1) {
            for (int i = 0; i < batch.size(); i++) {
                Net.Msg bm = batch.get(i);
                if ("SNAP".equals(bm.type)) lastSnap = i;
                else if ("SYS".equals(bm.type)) {
                    int nl = bm.body.indexOf('\n');
                    if (nl > 0) {
                        String[] h = bm.body.substring(0, nl).split("\t", -1);
                        boolean initial = h.length > 2 && "1".equals(h[2].trim());
                        if (!initial) {
                            try {
                                int sysIdx = Integer.parseInt(h[0].trim());
                                if (lastLiveSys == null) lastLiveSys = new HashMap<>();
                                lastLiveSys.put(sysIdx, i);
                            } catch (RuntimeException ignored) {
                            }
                        }
                    }
                }
            }
        }
        for (int i = 0; i < batch.size(); i++) {
            Net.Msg bm = batch.get(i);
            if (!net.host && started) {
                if ("SNAP".equals(bm.type) && lastSnap >= 0 && i < lastSnap) continue;
                if ("SYS".equals(bm.type) && lastLiveSys != null) {
                    int nl = bm.body.indexOf('\n');
                    if (nl > 0) {
                        String[] h = bm.body.substring(0, nl).split("\t", -1);
                        boolean initial = h.length > 2 && "1".equals(h[2].trim());
                        if (!initial) {
                            try {
                                Integer latest = lastLiveSys.get(Integer.parseInt(h[0].trim()));
                                if (latest != null && i < latest) continue;
                            } catch (RuntimeException ignored) {
                            }
                        }
                    }
                }
            }
            try {
                if (net.host) hostMsg(bm);
                else joinMsg(bm);
            } catch (RuntimeException e) {
                android.util.Log.w("SolarSimCoop", "msg " + bm.type + " failed", e);
            }
            if (net.closed) return;
            if (awaitingGalaxy()) { // the rest is about a galaxy still being built
                held.addAll(batch.subList(i + 1, batch.size()));
                break;
            }
        }
        if (net.host) share.tick();
        long now = nowMs();
        if (net.host && v.civ != null && net.players() > 1) {
            if (lastHostSpeed < 0) {
                lastHostSpeed = v.speedIdx;
                lastHostPaused = v.paused;
                lastHostAiming = v.isAiming();
            } else if (v.speedIdx != lastHostSpeed || v.paused != lastHostPaused || v.isAiming() != lastHostAiming) {
                timeChanged();
            }
        }
        if (net.host && v.civ != null && vsGame != null) {
            vsGame.tickVsRecon(v.civ.day, vsGame.reconRng);
            vsGame.nativesDay(v.civ.day);
            vsGame.homes();
            vsGame.flush();
        }
        if (now >= nextSysSendAt || (sysDirty && now >= nextSysSendAt - 180)) {
            nextSysSendAt = now + 250;
            sendSystemState();
        }
        if (now < nextSendAt) return;
        if (net.host) {
            nextSendAt = now + 1000;
            dropLateSetups(now);
            if (v.civ != null) sendSnapshots();
        } else if (started && v.civ != null) {
            if (vsMode() && Homeland.on(v.civ)) { // the host has all there is to know
                nextSendAt = now + 5000;
                net.send("PING", "");
            } else if (vsMode()) {
                nextSendAt = now + 2000;
                v.civView.syncCrafts();
                if (v.civ.deals != null && !v.civ.deals.isEmpty()) {
                    net.send("VS_DEALS", String.join("\n", v.civ.deals));
                    v.civ.deals.clear();
                }
                if (ModManager.get() != null) {
                    String mods = v.civ.modState.toJson();
                    if (!mods.equals(vsModsSent)) {
                        vsModsSent = mods;
                        net.send("VS_MODS", mods);
                    }
                }
                net.send("VS_STATE", vsDone + "\n" + snapshotText());
            } else {
                nextSendAt = now + 500;
                sendDiff();
            }
        } else if (v.vsSetup || (!started && v.worldLoad != null)) { // silence for 30 seconds would count as a lost connection
            nextSendAt = now + 5000;
            net.send("PING", "");
        }
    }

    // =========================================================== host

    /** how long a new VS player may take over the setup menu: they hold a seat meanwhile */
    static final long SETUP_MS = 5 * 60_000;

    private void dropLateSetups(long now) {
        for (Net.Peer p : net.peers) {
            if (p.setupUntil <= 0 || now < p.setupUntil) continue;
            p.setupUntil = -1;
            p.send("SETUP_LATE", "");
            p.closeAfterSend();
        }
    }

    /** lets a player into the galaxy, founding their civilization if they have none here */
    private void admitPlayer(Net.Peer p) {
        VsGame.Profile vsProfile = null;
        if (vsGame != null) {
            vsProfile = vsGame.join(p);
            if (vsProfile == null) {
                p.send("FULL", "");
                p.closeAfterSend();
                return;
            }
        }
        p.send("WELCOME", p.id + "\t" + Net.PROTO + "\t" + (net.dedicated ? 1 : 0)
                + "\t" + net.mode + "\t" + Net.clean(net.myName) + "\t" + net.maxPlayers + "\n"
                + galaxyLine() + "\n" + v.galState());
        sendInitialSystems(p);
        if (vsProfile != null) vsGame.sendMods(vsProfile);
        sendSnapshot(p, vsProfile != null ? vsProfile.civ.save() : snapshotText());
        if (vsProfile != null) {
            vsGame.publishCivilizationNames();
            vsGame.shareDiscovery(vsProfile);
            vsGame.shareNatives(true);
            vsGame.publishAlliances();
            vsGame.publishTreaties();
            vsGame.publishWars();
            vsGame.publishReconState();
        }
        if (vsProfile != null) vsGame.tellHome(vsProfile);
        SolarSimLog.log("Multiplayer","INFO",p.name+" joined (mode="+net.mode+")");
        v.toast(p.name + " joined your game");
        v.civView.hub.event(p.name + " joined the game");
        Sfx.play(Sfx.ORBIT);
        net.broadcast("EV", p.name + " joined the game", p);
        net.publishRoster();
        share.joined(p);
        PlayerHooks.on.joined(this, p);
        share.offer(p);
        ModManager mm = ModManager.get();
        if (mm != null) {
            if (vsMode() && v.civ != null) p.send("MOD_POLICY", mm.registries().policyJson(v.civ.modState));
            if (!vsMode() && v.civ != null) p.send("MOD_STATE", mm.stateForClients(v.civ.modState));
        }
    }

    /** what a player says in the end, or null; their own game already shows what they typed */
    private String said(Net.Peer p, String channel, String text) {
        String said = PlayerHooks.on.chat(this, p, channel, text);
        if (said != null && !said.equals(text)) p.send("ADMIN_FEEDBACK", "Sent as: " + said);
        return said;
    }

    /** sends a player away, who is told why */
    void kick(Net.Peer p, String reason) {
        String why = reason == null ? "" : Net.clean(reason).trim();
        if (why.length() > 200) why = why.substring(0, 200);
        share.leaving(p, why.isEmpty() ? "kicked" : "kicked: " + why);
        p.send("KICK", why);
        p.closeAfterSend();
    }

    /** says something to everyone in the game. In Versus it comes with the name of whose civilization it is about */
    void everyone(String text) {
        String t = Net.clean(text);
        if (net.closed || t.isBlank()) return;
        if (net.host) net.broadcast("EV", vsMode() && !net.dedicated && v.civ != null ? Recon.civDisplayName(v.civ, net.myName) + ": " + t : t, null);
        else if (vsMode()) net.send("VS_SAY", t);
    }

    /** a guest whose host carries out what they do with mods: always in co-op, in Versus only before space travel */
    boolean asks() { return !net.host && (!vsMode() || Homeland.on(v.civ)); }

    /** guest in Versus: the host's mods are in, so this game may run them */
    boolean modsReady() { return net.host || joinedMods.isReady(); }

    /** guest in Versus: what mods added to this civilization, as the host said last (until it is taken over) and as the host was told last */
    private String vsMods, vsModsSent = "";
    private int vsDone;
    /** the civilization was founded just now, so mods set it up like a new galaxy's */
    private boolean vsFresh;
    boolean takeFresh() {
        boolean was = vsFresh;
        vsFresh = false;
        return was;
    }

    /** guest: the civilization the host has sent comes with these */
    void takeMods(Civ c) {
        if (vsMods == null || c == null) return;
        c.modState.load(vsMods);
        vsMods = null;
        c.refreshMods();
        vsModsSent = c.modState.toJson();
    }

    /** host: what came just before a player's state, which it belongs to */
    private final java.util.IdentityHashMap<Net.Peer, String> vsModsIn = new java.util.IdentityHashMap<>();

    /** guest: the host's mods changed something in this civilization */
    private void hostChange(String body) {
        int a = body.indexOf('\n'), b = body.indexOf('\n', a + 1);
        if (!vsMode() || !started || v.civ == null || a < 0 || b < 0) return;
        Diff d = parseDiff(body.substring(b + 1));
        VsGame.Change c = new VsGame.Change(d, body.substring(0, a), body.substring(a + 1, b).equals("1"));
        v.civView.syncCrafts();
        Civ tmp = changed(parse(v.civ.save(), null), null, java.util.List.of(c));
        if (tmp != null) {
            absorb(v.civ, tmp, mySys(), true, new HashSet<String>(), new HashSet<String>());
            for (Civ.CraftRec k : v.civ.crafts) for (Civ.CraftRec o : tmp.crafts) if (o != k && o.name.equals(k.name)) k.dv = o.dv;
        }
        v.civ.modState.change(c.mods);
        v.civ.refreshMods();
        v.civView.map.refresh();
        v.modsHeard();
        vsDone = Math.max(vsDone, d.seq);
    }

    /** what was done between two saves of a civilization */
    static Diff between(String before, String after) {
        LinkedHashMap<String, String> was = parse(before, null), now = parse(after, null);
        Diff d = new Diff();
        double[] a = resOf(now), b = resOf(was);
        for (int i = 0; i < Civ.NRES; i++) d.res[i] = a[i] - b[i];
        for (Map.Entry<String, String> e : now.entrySet()) if (!skip(e.getKey()) && !e.getValue().equals(was.get(e.getKey()))) d.sets.add(e.getValue());
        for (String k : was.keySet()) if (!skip(k) && !now.containsKey(k)) d.dels.add(k);
        mstockDeltas(now, was, d);
        fleetDelta(now, was, d);
        exploredDelta(now, was, d);
        return d;
    }

    /** a civilization with some changes made to it, or null if it can't be read. Its mod state isn't part of this */
    static Civ changed(LinkedHashMap<String, String> map, java.util.List<String> derived, java.util.List<VsGame.Change> changes) {
        double[] res = resOf(map);
        boolean won = false;
        for (VsGame.Change c : changes) {
            won |= c.won;
            for (String k : c.diff.dels) map.remove(k);
            for (String line : c.diff.sets) {
                if (line.startsWith("fdelta\t") || addMats(map, line)) continue;
                String k = keyOf(line), have = map.get(k);
                if (have != null && k.startsWith("craft\t")) { // it has flown on since: only its fuel can have been changed
                    String[] f = have.split("\t", -1), g = line.split("\t", -1);
                    if (f.length > 10 && g.length > 10) {
                        f[10] = g[10];
                        line = String.join("\t", f);
                    }
                }
                map.put(k, line);
            }
            for (int i = 0; i < Civ.NRES; i++) res[i] = Math.max(Math.min(0, res[i]), res[i] + c.diff.res[i]);
        }
        map.put("res", resLine(res));
        Civ out = Civ.load(join(map));
        if (out == null) return null;
        for (VsGame.Change c : changes) for (String line : c.diff.sets) if (line.startsWith("fdelta\t")) {
            double[] f = joined(out.fleet, out.fleetAvg, line);
            out.fleet = f[0];
            out.fleetAvg = f[1];
        }
        out.won |= won;
        if (derived != null) applyDerivedLines(out, derived);
        return out;
    }

    /** Versus: a player goes on from what the host has. What they send until they know was built on something else */
    void sendBack(Net.Peer p, String why, Civ from) {
        vsBack.put(p, true);
        p.send("VS_BACK", Net.clean(why) + "\n" + from.save());
    }

    void hostMsg(Net.Msg m) {
        Net.Peer p = m.from;
        if (m.type.equals("RELAY")) {
            if (net.relayCode != null && net.relayStatus.length() == 0) v.toast("Friends on any network can join now · your code is in " + codePlace());
            else if (net.relayStatus.length() > 0) v.toast("Relay server: " + net.relayStatus + " · retrying");
            return;
        }
        if (m.type.equals("ONLINE")) {
            if (net.relayCode != null) return; // the relay code is the one to share
            Online.Result r = net.online;
            if (r != null && r.code != null) v.toast("Friends anywhere can join now · your code is in " + codePlace() + (r.forwarded ? "" : ". " + r.status));
            else if (r != null) v.toast(r.status);
            return;
        }
        // not let in yet: their choice, or that they went, is all that counts
        if (p != null && p.setupUntil != 0 && !m.type.equals("VS_SETUP") && !m.type.equals("BYE") && !m.type.equals("GONE")) return;
        switch (m.type) {
            case "HELLO": {
                p.name = Net.clean(p.name).trim();
                if (p.name.isEmpty()) p.name = Hub.pname(p.id);
                if (p.name.length() > 40) p.name = p.name.substring(0, 40);
                if (p.proto != Net.PROTO) { // another version of the game: the shared save wouldn't fit
                    p.send("VERSION", String.valueOf(Net.PROTO));
                    p.closeAfterSend();
                    v.toast(p.proto < Net.PROTO ? Net.UPDATE_MSG : "A friend with a newer version tried to join · update the app to play together");
                    return;
                }
                if (v.civ == null || v.galaxy == null) {
                    p.send("FULL", "");
                    p.closeAfterSend();
                    return;
                }
                String refused = HostBans.refusal(v, p);
                if (refused == null) refused = PlayerHooks.on.joining(this, p);
                if (refused != null) {
                    SolarSimLog.log("Multiplayer", "INFO", p.name + " was turned away: " + refused);
                    kick(p, refused);
                    p.name = "left"; // nobody saw them come
                    return;
                }
                if (vsGame != null && p.canSetup && vsGame.isNew(p)) { // the first time here: they choose how to start
                    p.setupUntil = nowMs() + SETUP_MS;
                    p.send("VS_SETUP", Net.clean(v.galaxy.name) + vsGame.modSpecies());
                    return;
                }
                admitPlayer(p);
                break;
            }
            case "VS_SETUP": { // their choice, once, for this galaxy
                if (p.setupUntil <= 0) break;
                p.setupUntil = 0;
                String[] f = m.body.split("\t", -1);
                try {
                    p.species = Math.max(0, Math.min(Civ.NSPECIES - 1, Integer.parseInt(f[0].trim())));
                } catch (NumberFormatException ignored) {
                }
                p.spawnNearName = Net.spawnName(f.length > 1 ? f[1] : "");
                p.allowNearbySpawns = f.length > 2 && "1".equals(f[2].trim());
                p.modSpecies = f.length > 3 ? f[3].trim() : "";
                p.commander = f.length > 4 ? f[4] : "";
                admitPlayer(p);
                break;
            }
            case "VS_NEARBY": // changed later, from the pause menu
                if (vsGame != null && vsGame.forPeer(p) != null) p.allowNearbySpawns = "1".equals(m.body.trim());
                break;
            case "TIME": {
                if (net.dedicated || vsMode()) { timeChanged(); break; }
                String[] f = m.body.trim().split("\t", -1);
                if (f.length >= 2) {
                    try {
                        int maxSp = Math.max(0, v.speeds().length - 1);
                        int reqSpeed = Math.max(0, Math.min(maxSp, Integer.parseInt(f[0].trim())));
                        boolean reqPaused = "1".equals(f[1].trim());
                        boolean pauseChanged = reqPaused != v.paused;
                        boolean speedChanged = reqSpeed != v.speedIdx;
                        v.speedIdx = reqSpeed;
                        v.paused = reqPaused;
                        lastHostSpeed = v.speedIdx;
                        lastHostPaused = v.paused;
                        lastHostAiming = v.isAiming();
                        timeSeq++;
                        net.broadcast("TIME", v.speedIdx + "\t" + (v.paused ? 1 : 0) + "\t" + timeSeq + "\t" + p.id + "\t" + (lastHostAiming ? 1 : 0), null);
                        if (pauseChanged) v.toast(p.name + (reqPaused ? " paused the game" : " resumed the game"));
                        else if (speedChanged) v.toast(p.name + " set speed to " + v.speedLabel() + "/s");
                    } catch (NumberFormatException ignored) {
                    }
                }
                break;
            }
            case "VIEW": {
                try {
                    int sys = Integer.parseInt(m.body.trim());
                    p.sys = sys;
                    if (v.galaxy != null && sys >= 0 && sys < v.galaxy.systems.size()) {
                        if (sys == mySys()) {
                            p.send("SYS", sys + "\t" + v.simTime + "\t1\n" + v.liveBodiesText());
                        } else {
                            Galaxy.StarSys st = v.galaxy.systems.get(sys);
                            if (st.saved != null) {
                                p.send("SYS", sys + "\t" + savedSimTime(st.saved) + "\t1\n" + savedBodyLines(st.saved));
                            }
                        }
                    }
                } catch (NumberFormatException ignored) {
                }
                break;
            }
            case "SYS": {
                int nl = m.body.indexOf('\n');
                if (nl > 0 && v.galaxy != null) {
                    String[] h = m.body.substring(0, nl).split("\t", -1);
                    String bodyLines = m.body.substring(nl + 1);
                    try {
                        int sysIdx = Integer.parseInt(h[0].trim());
                        double simT = Double.parseDouble(h[1].trim());
                        int initial = h.length > 2 ? Integer.parseInt(h[2].trim()) : 0;
                        if (sysIdx >= 0 && sysIdx < v.galaxy.systems.size() && sysIdx != mySys() && isPeerDriver(p, sysIdx)) {
                            Galaxy.StarSys st = v.galaxy.systems.get(sysIdx);
                            st.saved = v.wrapSavedSystem(st, simT, bodyLines);
                            v.summarize(st);
                            for (Net.Peer o : net.peers) {
                                if (o != p && o.alive && o.id > 0 && o.sys == sysIdx) {
                                    o.send("SYS", sysIdx + "\t" + simT + "\t" + initial + "\n" + bodyLines);
                                }
                            }
                        }
                    } catch (RuntimeException ignored) {
                    }
                }
                break;
            }
            case "DM_GET":
            case "DM_POST": {
                // A verified network identity is mandatory. The request carries
                // NO account id, sender name, or authority claim.
                if (p == null || !p.nagAuthenticated || !VsGame.validToken(p.token) ||
                    (vsMode() && (vsGame == null || vsGame.forPeer(p) == null))) {
                    if (p != null) p.send("DM_RESULT",
                            "{\"error\":\"Sign in with Not a Glitch first\"}");
                    break;
                }
                if (m.body.length() > 4096) {
                    p.send("DM_RESULT","{\"error\":\"Conversation request too large\"}");
                    break;
                }
                if (privateMessageHandler == null) {
                    p.send("DM_RESULT","{\"error\":\"Private messaging requires a dedicated server\"}");
                    break;
                }
                try {
                    p.send("DM_RESULT",privateMessageHandler.apply(p,
                        "DM_GET".equals(m.type) ? m.body.trim() : m.body,
                        "DM_POST".equals(m.type)));
                } catch(RuntimeException error) {
                    p.send("DM_RESULT","{\"error\":\"Invalid conversation request\"}");
                }
                break;
            }
            case "COMMANDER": // someone from an older galaxy decides who leads them, once
                if (vsGame != null && p != null) p.send("COMMANDER", vsGame.commander(p, m.body));
                break;
            case "CIV_RENAME":
                if(vsGame!=null && p!=null) {
                    boolean accepted=vsGame.renameCiv(p,m.body);
                    p.send("CIV_RENAME_RESULT",accepted?"OK\t"+CivName.safe(m.body):
                            "Invalid civilization name");
                }
                break;
            case "VS_MODS": // part of the state that follows
                if (vsGame != null && share.has(p)) vsModsIn.put(p, m.body);
                break;
            case "VS_STATE":
                if (vsGame != null && p != null) {
                    String mods = vsModsIn.remove(p);
                    int nl = m.body.indexOf('\n');
                    if (vsBack.containsKey(p) || nl < 0) break;
                    String no = vsGame.receiveState(p, m.body.substring(nl + 1), vsDeals.remove(p), mods, Integer.parseInt(m.body.substring(0, nl).trim()));
                    if (no != null) vsGame.sendBack(vsGame.forPeer(p), no);
                }
                break;
            case "VS_SAY":
                if (vsGame != null && share.has(p) && orderly(p) && m.body.length() <= 500) {
                    VsGame.Profile who = vsGame.forPeer(p);
                    if (who == null) break;
                    String said = Net.clean(Recon.civDisplayName(who.civ, who.name) + ": " + m.body);
                    net.broadcast("EV", said, p);
                    if (!net.dedicated) v.toast(said);
                }
                break;
            case "VS_DEALS":
                if (vsGame != null && share.has(p)) {
                    java.util.List<String> deals = vsDeals.computeIfAbsent(p, k -> new ArrayList<>());
                    for (String line : m.body.split("\n")) if (deals.size() < 256) deals.add(line);
                }
                break;
            case "VS_BACK_OK":
                vsBack.remove(p);
                vsDeals.remove(p);
                break;
            case "ALLY_REQ":
            case "ALLY_ACCEPT":
            case "ALLY_BREAK":
                if (vsGame != null && p != null) {
                    try {
                        int target = Integer.parseInt(m.body.trim());
                        if (m.type.equals("ALLY_REQ")) vsGame.invite(p.id, target);
                        else if (m.type.equals("ALLY_ACCEPT")) vsGame.accept(p.id, target);
                        else vsGame.breakAlliance(p.id, target);
                    } catch (NumberFormatException ignored) { }
                }
                break;
            case "WAR_DECLARE":
            case "WAR_ALLIANCE":
            case "PEACE_OFFER":
            case "PEACE_ACCEPT":
                if (vsGame != null && p != null) try {
                    int target = Integer.parseInt(m.body.trim());
                    String no = m.type.equals("PEACE_ACCEPT") ? null : vsGame.askedWar(p.id, target, m.type.equals("PEACE_OFFER"));
                    if (no != null) {
                        p.send("EV", no);
                        break;
                    }
                    if (m.type.equals("WAR_DECLARE")) vsGame.declareWar(p.id, target, false);
                    else if (m.type.equals("WAR_ALLIANCE")) vsGame.declareWar(p.id, target, true);
                    else if (m.type.equals("PEACE_OFFER")) vsGame.proposePeace(p.id, target);
                    else vsGame.acceptPeace(p.id, target);
                } catch (NumberFormatException ignored) { }
                break;
            case "CHARTS_REQ":
            case "CHARTS_ACCEPT":
            case "CHARTS_BREAK":
                if (vsGame != null && p != null) try {
                    int target = Integer.parseInt(m.body.trim());
                    if (m.type.equals("CHARTS_REQ")) vsGame.offerCharts(p.id, target);
                    else if (m.type.equals("CHARTS_ACCEPT")) vsGame.acceptCharts(p.id, target);
                    else vsGame.breakCharts(p.id, target);
                } catch (NumberFormatException ignored) { }
                break;
            case "COHAB_REQ":
            case "COHAB_ACCEPT":
            case "COHAB_BREAK":
                if (vsGame != null && p != null) try {
                    int target = Integer.parseInt(m.body.trim());
                    if (m.type.equals("COHAB_REQ")) vsGame.offerCohab(p.id, target);
                    else if (m.type.equals("COHAB_ACCEPT")) vsGame.acceptCohab(p.id, target);
                    else vsGame.breakCohab(p.id, target);
                } catch (NumberFormatException ignored) { }
                break;
            case "RECON_LAUNCH":
                if (vsGame != null && p != null) try {
                    int target = Integer.parseInt(m.body.trim());
                    String err = vsGame.launchVsRecon(p.id, target);
                    if (err != null) p.send("EV", err);
                } catch (NumberFormatException ignored) { }
                break;
            case "DIFF": {
                if (vsGame != null) break; // shared-stockpile diffs are forbidden in VS mode
                Diff d = parseDiff(m.body);
                p.sys = sysOf(m.body);
                if (d != null) {
                    boolean craftChange = !d.touched.isEmpty();
                    if (!craftChange) {
                        for (String s : d.sets) {
                            if (s.startsWith("craft\t") || s.startsWith("col\t")) { craftChange = true; break; }
                        }
                    }
                    if (!craftChange) {
                        for (String k : d.dels) {
                            if (k.startsWith("craft\t") || k.startsWith("col\t")) { craftChange = true; break; }
                        }
                    }
                    String refused = d.empty() ? null : applyAtHost(d);
                    if (refused != null) { // nothing of it was done: the next snapshot takes it back
                        p.ack = Math.max(p.ack, d.seq);
                        p.send("EV", refused);
                        sendSnapshots();
                        nextSendAt = nowMs() + 1000;
                        break;
                    }
                    if (d.ctr > v.civ.craftCounter) v.civ.craftCounter = d.ctr;
                    p.ack = Math.max(p.ack, d.seq);
                    if (craftChange) {
                        sendSnapshots();
                        nextSendAt = nowMs() + 1000;
                    }
                }
                break;
            }
            case "POD":
                if (v.civ != null) v.civView.replay(m.body);
                net.broadcast("SEV", m.body, p);
                break;
            case "EV":
                v.toast(m.body);
                v.civView.hub.event(m.body);
                net.broadcast("EV", m.body, p);
                break;
            case "MAP": { // a joiner's building: the host checks it like one's own
                Civ of = ordersFor(p);
                String no = !orderly(p) ? null : of == null ? "Not possible here" : mapRequested(of, m.body);
                if (no != null) p.send("EV", no);
                else if (vsGame != null) vsGame.tellHome(vsGame.forPeer(p));
                break;
            }
            case "MOD_DO": // what a player does with what mods add
                if (orderly(p)) ordered(p, m.body);
                break;
            case "MOD_ACCEPT":
                share.accept(p, m.body);
                break;
            case "MOD_ACK":
                share.arrived(p);
                break;
            case "MOD_READY":
                share.saidReady(p);
                if (vsGame != null) vsGame.opened(vsGame.forPeer(p), m.body.indexOf('\t') < 0 ? "" : m.body.substring(m.body.indexOf('\t') + 1));
                break;
            case "MOD_PKT": {
                int tab = m.body.indexOf('\t');
                if (tab > 0 && share.allows(p, m.body.length())) PlayerHooks.on.packet(this, p, m.body.substring(0, tab), m.body.substring(tab + 1));
                break;
            }
            case "CHAT": {
                String message=rest(m.body);
                // The actual host Peer identity decides permissions; never trust
                // usernames or player ids embedded in the client's chat payload.
                if(ChatCommands.isCommand(message)){
                    // A command is answered to its sender alone and never relayed as chat.
                    p.send("ADMIN_FEEDBACK",runCommand(p,message));
                    break;
                }
                message = said(p, ChatChannels.GLOBAL, message);
                if (message == null) break;
                String body=p.id+"\t"+message;
                social("CHAT",body);
                net.broadcast("CHAT",body,p);
                break;
            }
            case "CHAT2": {
                ChatChannels.Packet incoming = ChatChannels.fromClient(m.body);
                if (incoming == null || p == null) break;
                if (vsMode() && vsGame != null && vsGame.forPeer(p) == null) break;
                String said = said(p, incoming.channel, incoming.text);
                if (said != null) relayChat(p.id, incoming.channel, said, p);
                break;
            }
            case "MARK": {
                String body = p.id + "\t" + rest(m.body);
                social(m.type, body);
                net.broadcast(m.type, body, p);
                break;
            }
            case "BYE":
            case "GONE":
                String went = share.left(p);
                if (went != null) PlayerHooks.on.left(this, p, went.isEmpty() ? "left" : went);
                vsDeals.remove(p);
                vsBack.remove(p);
                vsModsIn.remove(p);
                if (vsGame != null && p != null) vsGame.left(p);
                if (p.id > 0 && p.alive) p.close();
                if (p.id > 0 && p.setupUntil == 0 && !"left".equals(p.name)) { // not someone who never got past the setup menu
                    SolarSimLog.log("Multiplayer","INFO",p.name+" left the game");
                    v.toast(p.name + " left the game");
                    v.civView.hub.event(p.name + " left the game");
                    net.broadcast("EV", p.name + " left the game", p);
                    p.name = "left";
                }
                net.peers.remove(p);
                net.publishRoster();
                break;
            default:
                break;
        }
    }

    /** host: tell every player a pocket of stars was uncovered (pockets must appear in the same order everywhere) */
    /** host: inside an event already sent whole (a flare, a supernova): what it says and shows isn't sent again */
    int muted;

    /** host: an event every phone should see happen (CivView.replay on the others) */
    void shared(String line) {
        if (net.host && muted == 0 && !net.closed) net.broadcast("SEV", line, null);
    }

    /** host: the star systems the other players are looking at, so the weather reaches them too */
    HashSet<Integer> watched() {
        HashSet<Integer> out = new HashSet<>();
        if (net.host) for (Net.Peer p : net.peers) if (p.alive && p.id > 0 && p.sys >= 0) out.add(p.sys);
        return out;
    }

    void pocket(int id) {
        if (host()) net.broadcast("POCKET", String.valueOf(id), null);
    }

    String galaxyLine() {
        Galaxy g = v.galaxy;
        return Net.clean(g.name) + "\t" + g.seed + "\t" + g.type + "\t" + g.genStars + "\t" + g.habPct + "\t" + g.lanesArg + "\t" + g.gen + "\t" + v.physMul()
                + (g.recipe == null ? "" : "\t" + g.recipe.text());
    }

    String snapshotText() {
        v.civView.syncCrafts();
        Civ c = v.civ;
        StringBuilder sb = new StringBuilder(c.save());
        sb.append("~rate\t").append(csv(c.rate)).append('\t').append(csv(c.prod)).append('\t').append(csv(c.use)).append('\t').append(c.inDebt ? 1 : 0).append('\n');
        for (Civ.Colony k : c.colonies) {
            sb.append("~col\t").append(k.sys).append('\t').append(Net.clean(k.body)).append('\t').append(k.cap).append('\t').append(k.linked ? 1 : 0)
                    .append('\t').append(k.starving ? 1 : 0).append('\t').append(csv(k.net)).append('\n');
        }
        for (Civ.WorldOp w : c.ops) {
            sb.append("~op\t").append(w.sys).append('\t').append(Net.clean(w.body)).append('\t').append(w.op).append('\t').append(Net.clean(w.status))
                    .append('\t').append(csv(w.out)).append('\n');
        }
        return sb.toString();
    }

    /** Reads the other players' territory (VsGame.shareTerritory), dropping anything malformed or off the map. */
    void applyPlayerTerritory(String body) {
        playerTerritory.clear();
        playerTerritoryNames.clear();
        playerTerritoryIntel.clear();
        playerTerritoryDay.clear();
        if (body == null || v.galaxy == null) return;
        int stars = v.galaxy.systems.size(), mine = v.civ != null ? v.civ.homeSys : -1;
        for (String line : body.split("\n")) {
            String[] f = line.split("\t", -1);
            if (f.length < 4 || playerTerritory.size() >= 512) continue;
            try {
                int color = Integer.parseInt(f[1]), home = Integer.parseInt(f[2]);
                if (home == mine) continue; // yours is drawn already
                String[] pairs = f[3].split(",");
                if (pairs.length > 4096) continue;
                int[] a = new int[2 + 2 * pairs.length];
                a[0] = color | 0xFF000000;
                a[1] = home;
                int n = 2;
                for (String pair : pairs) {
                    int c = pair.indexOf(':');
                    if (c <= 0) continue;
                    int sys = Integer.parseInt(pair.substring(0, c)), reach = Integer.parseInt(pair.substring(c + 1));
                    if (sys < 0 || sys >= stars || reach <= 0 || reach > 400) continue;
                    a[n++] = sys;
                    a[n++] = reach;
                }
                if (n == 2) continue;
                int intelFlag = 0;
                int surveyedDay = 0;
                if (f.length > 4) try { intelFlag = Math.max(0, Math.min(2, Integer.parseInt(f[4].trim()))); } catch (NumberFormatException ignored) { }
                if (f.length > 5) try { surveyedDay = Math.max(0, Integer.parseInt(f[5].trim())); } catch (NumberFormatException ignored) { }
                playerTerritory.add(java.util.Arrays.copyOf(a, n));
                playerTerritoryNames.add(f[0].length() > 40 ? f[0].substring(0, 40) : f[0]);
                playerTerritoryIntel.add(intelFlag);
                playerTerritoryDay.add(surveyedDay);
            } catch (NumberFormatException ignored) { }
        }
    }

    void sendSnapshots() {
        if (net.players() <= 1 && !net.dedicated) return;
        if (vsMode()) {
            net.broadcast("VS_CLOCK", v.speedIdx + "\t" + (v.paused ? 1 : 0)
                    + "\t" + v.galTime + "\t" + v.physMul(), null);
            String gs = v.galState();
            int nl = gs.indexOf('\n');
            String gBody = nl >= 0 ? gs.substring(nl + 1) : "";
            if (!gBody.equals(lastGalBody) || !v.rogues.isEmpty()) {
                lastGalBody = gBody;
                net.broadcast("GAL", gs, null);
            }
            if (vsGame != null) {
                vsGame.shareTerritory();
                vsGame.shareNatives(false);
            }
            return;
        }
        String text = snapshotText();
        for (Net.Peer p : net.peers) if (p.alive && p.id > 0) sendSnapshot(p, text);
        String gs = v.galState();
        int nl = gs.indexOf('\n');
        String gBody = nl >= 0 ? gs.substring(nl + 1) : "";
        if (!gBody.equals(lastGalBody) || !v.rogues.isEmpty()) {
            lastGalBody = gBody;
            net.broadcast("GAL", gs, null);
        }
    }

    void sendSnapshot(Net.Peer p, String text) {
        StringBuilder vw = new StringBuilder("0:").append(mySys());
        for (Net.Peer o : net.peers) if (o.alive && o.id > 0) vw.append(',').append(o.id).append(':').append(o.sys);
        p.send("SNAP", p.ack + "\t" + vw + "\t" + v.speedIdx + "\t" + (v.paused ? 1 : 0) + "\t" + timeSeq + "\t" + (v.isAiming() ? 1 : 0) + "\t" + v.galTime + "\t" + v.physMul() + "\n" + text);
    }

    /** a player's changes go into the shared civilisation */
    /** @return why a mod here won't have it, and then nothing of the change was applied; or null */
    String applyAtHost(Diff d) {
        CivView cv = v.civView;
        cv.syncCrafts();
        LinkedHashMap<String, String> map = parse(v.civ.save(), null);
        for (String k : d.dels) map.remove(k);
        // a joiner's burn/refuel/steer on a craft this phone flies: take the joiner's new path instead of keeping ours
        HashSet<String> steer = new HashSet<>(d.touched);
        for (String line : d.sets) {
            if (line.startsWith("mdelta\t")) continue;
            String k = keyOf(line);
            String mine = map.get(k);
            if (k.startsWith("craft\t") && mine != null && (steered(mine, line) || dvChanged(mine, line))) steer.add(k.substring(6));
        }
        for (String line : d.sets) if (!addMats(map, line)) map.put(keyOf(line), line);
        Civ tmp = Civ.load(join(map));
        if (tmp == null) return null;
        String refused = askMods(v.civ, tmp, d.deals, false);
        if (refused != null) return refused;
        absorb(v.civ, tmp, mySys(), true, new HashSet<String>(), steer);
        for (int i = 0; i < Civ.NRES; i++) v.civ.res[i] += d.res[i];
        for (String line : d.sets) if (line.startsWith("fdelta\t")) {
            double[] f = joined(v.civ.fleet, v.civ.fleetAvg, line);
            v.civ.fleet = f[0];
            v.civ.fleetAvg = f[1];
        }
        return null;
    }

    /**
     * Asks the host's mods about what a player began. That player's own copy of a mod was asked already, but a console
     * can't run its code. Rivals, days and arrivals are the host's, so what is new in {@code then} is the player's doing.
     * In Versus they are the player's own, and only what a player can have begun is asked about.
     * @param deals the player's trades, as {@link Civ#deals} has them, or null
     */
    static String askMods(Civ now, Civ then, java.util.List<String> deals, boolean versus) {
        SimHooks mods = now.hooks;
        if (mods == SimHooks.NONE) return null;
        String no;
        for (int t : then.slotTech) {
            if (t < 0 || now.tech[t]) continue;
            boolean known = false;
            for (int o : now.slotTech) known |= o == t;
            if (!known && (no = mods.research(ModWatch.techId(t))) != null) return no;
        }
        if (versus) for (int t = 0; t < Math.min(now.tech.length, then.tech.length); t++) { // begun and done since the last state
            if (!then.tech[t] || now.tech[t]) continue;
            boolean known = false;
            for (int o : now.slotTech) known |= o == t;
            if (!known && (no = mods.research(ModWatch.techId(t))) != null) return no;
        }
        for (Civ.Colony k : then.colonies) {
            Civ.Colony o = now.colony(k.sys, k.body);
            if (o == null) continue;
            if (k.mine > o.mine && (no = mods.build(o, "mine", k.mine)) != null) return no;
            if (k.farm > o.farm && (no = mods.build(o, "farm", k.farm)) != null) return no;
        }
        for (Logistics.Dock k : then.docks) {
            int had = 0;
            for (Logistics.Dock o : now.docks) if (o.sys == k.sys && o.orbit == k.orbit && o.body.equals(k.body)) had = o.level;
            Civ.Colony at = now.colony(k.sys, k.body);
            if (k.level > had && at != null && (no = mods.build(at, "dockyard", k.level)) != null) return no;
        }
        if (deals != null) for (String line : deals) {
            String[] f = line.split("\t", -1);
            try {
                int res = Integer.parseInt(f[1]);
                double amount = Double.parseDouble(f[3]), credits = Double.parseDouble(f[4]);
                if (res < 0 || res >= Civ.NRES || !Double.isFinite(amount) || !Double.isFinite(credits)) continue;
                if ((no = mods.trade(f[0].isEmpty() ? null : f[0], res, f[2].equals("1"), amount, credits)) != null) return no;
            } catch (RuntimeException damaged) {
            }
        }
        HashSet<String> had = new HashSet<>();
        for (Civ.CraftRec k : now.crafts) had.add(k.name);
        for (Civ.Starship s : now.transit) had.add(s.name);
        for (Civ.CraftRec k : then.crafts)
            if (k.kind != Civ.K_MOD && !had.contains(k.name) && (no = mods.launch(ModWatch.craftId(k.kind), k.sys, k.autoTarget)) != null) return no;
        for (Civ.Starship s : then.transit)
            if (s.kind != Civ.K_STARBASE && s.hz == 0 && !had.contains(s.name) && (no = mods.launch(ModWatch.craftId(s.kind), s.from, null)) != null) return no;
        for (Civ.Rival r : then.rivals) for (Civ.Rival o : now.rivals) {
            if (o.id != r.id) continue;
            if (r.trade && !o.trade && (no = mods.treaty(o, SimHooks.TRADE)) != null) return no;
            if (r.cohab && !o.cohab && (no = mods.treaty(o, SimHooks.COHABITATION)) != null) return no;
            if (r.passage && !o.passage && (no = mods.treaty(o, SimHooks.PASSAGE)) != null) return no;
            if (o.war == r.war || versus && !(r.war && r.warAgg)) continue;
            // peace they offered was asked about when they did
            no = r.war ? mods.declareWar(o, true) : o.offer == Diplomacy.OF_PEACE ? null : mods.offerPeace(o, true);
            if (no != null) return no;
        }
        return null;
    }

    // =========================================================== joiner

    /** joiner: the host is waiting for the setup menu's answer */
    private boolean choosing;

    void joinMsg(Net.Msg m) {
        // news meant for those already playing must not reach the title screen behind the setup menu
        if (choosing) switch (m.type) {
            case "WELCOME": case "FULL": case "KICK": case "SETUP_LATE": case "BYE": case "GONE": break;
            default: return;
        }
        switch (m.type) {
            case "ROSTER":
                net.receiveRoster(m.body);
                break;
            case "CIV_NAMES":
                if(vsMode())v.receiveCivilizationNames(m.body);
                break;
            case "COMMANDER":
                if (vsMode() && v.civ != null && !m.body.isEmpty()) {
                    v.civ.commander = Commander.clean(m.body);
                    v.saveGame();
                }
                break;
            case "CIV_RENAME_RESULT":
                if(m.body.startsWith("OK\t")) {
                    String renamed=CivName.safe(m.body.substring(3));
                    if(v.civ!=null && !renamed.isEmpty()) {
                        v.civ.civName=renamed;
                        v.saveGame();
                    }
                    v.toast("Civilization renamed");
                } else v.toast(m.body);
                break;
            case "VS_TERR":
                if (vsMode()) applyPlayerTerritory(m.body);
                break;
            case "VS_NATIVES":
                if (vsMode() && v.civ != null) Natives.hear(v.civ, m.body);
                break;
            case "OP_TERR":
                if (net.remoteDedicated && !vsMode()) {
                    operatorMapView=m.body!=null && m.body.startsWith("OP\t1\n");
                    applyPlayerTerritory(operatorMapView?m.body.substring(5):"");
                }
                break;
            case "FOG_STATE":
                if (net.remoteDedicated) {
                    String[] f = m.body.split("\t", -1);
                    serverFogOfWar = f.length > 0 && "1".equals(f[0].trim());
                    operatorMapView = f.length > 1 && "1".equals(f[1].trim());
                }
                break;
            case "TREATY_STATE":
                if (vsMode()) applyTreatyState(m.body);
                break;
            case "RECON_STATE":
                if (vsMode()) applyReconState(m.body);
                break;
            case "RECON_CHARGE":
                if (vsMode() && v.civ != null) {
                    String[] f = m.body.split("\t", -1);
                    if (f.length >= 4) try {
                        double df = Double.parseDouble(f[0]);
                        double dc = Double.parseDouble(f[1]);
                        double dv = Double.parseDouble(f[2]);
                        double ds = Double.parseDouble(f[3]);
                        if (df < 0) v.civ.fleet = Math.max(0.0, v.civ.fleet + df);
                        else if (df > 0) Recon.returnShip(v.civ, v.civ.fleetAvg > 0 ? v.civ.fleetAvg : 1.0);
                        v.civ.res[Civ.CR] = Math.max(0.0, v.civ.res[Civ.CR] + dc);
                        v.civ.res[Civ.FUEL] = Math.max(0.0, v.civ.res[Civ.FUEL] + dv);
                        v.civ.res[Civ.METAL] = Math.max(0.0, v.civ.res[Civ.METAL] + ds);
                    } catch (NumberFormatException ignored) { }
                }
                break;
            case "ALLY_STATE":
                if (vsMode()) applyAllianceState(m.body);
                break;
            case "WAR_STATE":
                if (vsMode()) applyWarState(m.body);
                break;
            case "ALLY_DISCOVER":
                if (vsMode() && v.civ != null) for (String id : m.body.split(",")) {
                    try {
                        int index = Integer.parseInt(id.trim());
                        if (v.galaxy != null && index >= 0 && index < v.galaxy.systems.size())
                            v.civ.seen.add(index);
                    } catch (NumberFormatException ignored) { }
                }
                break;
            case "VS_CLOCK":
                if (vsMode() && started) {
                    String[] fields = m.body.split("\t", -1);
                    if (fields.length >= 4) try {
                        v.speedIdx = Math.max(0, Math.min(v.speeds().length - 1, Integer.parseInt(fields[0])));
                        v.paused = "1".equals(fields[1]);
                        v.orbitRate = SimView.validatedOrbitRate(Double.parseDouble(fields[3]));
                    } catch (NumberFormatException ignored) { }
                }
                break;
            case "VS_SETUP":
                if (started || welcome != null) break;
                choosing = true;
                v.openVsSetup(m.body);
                break;
            case "SETUP_LATE":
                v.toast("You took too long to choose, so your place was given up. Join again when you're ready");
                end();
                break;
            case "MOD_STATE":
                v.receiveModState(m.body);
                break;
            case "VS_HOME": { // Versus: how this player's people are, before space travel
                int nl = m.body.indexOf('\n');
                if (!vsMode() || !started || v.civ == null || nl < 0) break;
                String[] res = m.body.substring(0, nl).split(",");
                for (int i = 0; i < res.length && i < Civ.NRES; i++) v.civ.res[i] = Double.parseDouble(res[i]);
                v.receiveModState(m.body.substring(nl + 1));
                break;
            }
            case "VS_MODS": {
                int nl = m.body.indexOf('\n');
                if (!vsMode() && welcome == null || nl < 0) break;
                vsFresh |= m.body.startsWith("1\n");
                vsMods = m.body.substring(nl + 1);
                break;
            }
            case "VS_DO":
                hostChange(m.body);
                break;
            case "VS_NEWS":
                if (vsMode() && started && v.civ != null) for (String line : m.body.split("\n")) if (!line.isEmpty()) v.civ.events.add(line);
                break;
            case "MOD_POLICY": {
                ModManager mm = ModManager.get();
                if (mm != null && vsMode()) mm.registries().loadSessionPolicy(m.body);
                break;
            }
            case "MOD_OFFER":
                joinedMods.offer(m.body);
                break;
            case "MOD_CHUNK":
                joinedMods.chunk(m.body);
                break;
            case "MOD_PKT": {
                int tab = m.body.indexOf('\t');
                if (tab > 0) PlayerHooks.on.packet(this, null, m.body.substring(0, tab), m.body.substring(tab + 1));
                break;
            }
            case "WELCOME": {
                v.receiveModState(""); // whatever mods did in the galaxy before this one
                choosing = false;
                int nl = m.body.indexOf('\n');
                String[] head = m.body.substring(0, nl).split("\t", -1);
                if (head.length < 2 || !String.valueOf(Net.PROTO).equals(head[1].trim())) { // a host on an older version
                    v.toast(Net.UPDATE_MSG);
                    end();
                    break;
                }
                net.myId = Integer.parseInt(head[0]);
                net.remoteDedicated = head.length > 2 && head[2].trim().equals("1");
                Net.hostIsServer = net.remoteDedicated;
                net.mode = head.length > 3 && "vs".equals(head[3].trim()) ? "vs" : "coop";
                if (Net.hostIsServer) net.hostName = "the server";
                else if (head.length > 4 && !head[4].isBlank()) net.hostName = Net.clean(head[4]);
                // The relay's asynchronous LIST/INFO update may arrive after
                // the authenticated WELCOME. Always use the host's own capacity.
                if (head.length > 5) {
                    try {
                        int capacity = Integer.parseInt(head[5].trim());
                        int lower = net.remoteDedicated ? 1 : 2;
                        int upper = net.remoteDedicated ? Net.MAX_DEDICATED_PLAYERS : Net.MAX_HOST_PLAYERS;
                        if (capacity >= lower && capacity <= upper) net.maxPlayers = capacity;
                    } catch (NumberFormatException ignored) { }
                }
                welcome = m.body.substring(nl + 1);
                if (!started) v.loadJoinedWorld(welcome);
                break;
            }
            case "SNAP":
                snapshot(m.body);
                break;
            case "TIME": {
                String[] f = m.body.trim().split("\t", -1);
                if (f.length >= 3) {
                    try {
                        int hs = Integer.parseInt(f[0].trim());
                        boolean hp = "1".equals(f[1].trim());
                        int tseq = Integer.parseInt(f[2].trim());
                        int who = f.length > 3 ? Integer.parseInt(f[3].trim()) : 0;
                        boolean hAim = f.length > 4 && "1".equals(f[4].trim());
                        if (tseq < lastTimeSeq) break;
                        int prevSpeed = v.speedIdx;
                        boolean prevPaused = v.paused;
                        int clamped = Math.max(0, Math.min(v.speeds().length - 1, hs));
                        boolean pauseChanged = hp != prevPaused;
                        boolean speedChanged = clamped != prevSpeed;
                        lastTimeSeq = tseq;
                        localTimeGraceUntil = 0;
                        lastHostSpeed = hs;
                        lastHostPaused = hp;
                        hostAiming = hAim;
                        v.speedIdx = clamped;
                        v.paused = hp;
                        if (pauseChanged || speedChanged) {
                            paceDay = Double.NaN;
                            ranDays = 0;
                            paceAccHost = 0;
                            paceAccMy = 0;
                            lastPaceAt = 0;
                            simClockGap = Double.NaN;
                            resetFrameClock();
                        }
                        if (started && who != net.myId) {
                            String actor = who == 0 ? net.hostName : net.playerName(who);
                            if (pauseChanged) v.toast(actor + (hp ? " paused the game" : " resumed the game"));
                            else if (speedChanged) v.toast(actor + " set speed to " + v.speedLabel() + "/s");
                        }
                    } catch (NumberFormatException ignored) {
                    }
                }
                break;
            }
            case "SAVED":
                receiveSaved(m.body);
                break;
            case "SYS":
                receiveSys(m.body);
                break;
            case "GAL":
                if (started && v.galaxy != null) v.applyGalStateLive(m.body);
                break;
            case "EV":
                v.toast(m.body);
                v.civView.hub.event(m.body);
                break;
            case "DM_RESULT":
                // The client renders only snapshots explicitly sent by its host.
                if (net.remoteDedicated && started && m.body.length() <= 65535)
                    v.receiveNativeMessages(m.body);
                break;
            case "CHAT":
            case "CHAT2":
            case "MARK":
                social(m.type, m.body);
                break;
            case "VERSION": {
                int theirs = 0;
                try {
                    theirs = Integer.parseInt(m.body.trim());
                } catch (NumberFormatException ignored) {
                }
                v.toast(theirs < Net.PROTO ? Net.UPDATE_MSG : "Your friend has a newer version · update the app to join");
                end();
                break;
            }
            case "SEV": // weather and galaxy news the host rolled
                if (started) v.civView.replay(m.body);
                break;
            case "POCKET": // the host's galaxy uncovered a pocket of stars: the same one appears here
                try {
                    if (v.civView.civ != null) v.civView.uncoverPocket(Integer.parseInt(m.body.trim()), true);
                } catch (NumberFormatException ignored) {
                }
                break;
            case "KICK":
                v.toast(m.body.isBlank() ? "The host removed you from the game" : Net.clean(m.body));
                end();
                v.openTitleMenu();
                break;
            case "VS_BACK": { // the host's mods refused something of what this civilization did last
                int nl = m.body.indexOf('\n');
                Civ back = nl < 0 || !vsMode() || !started || v.civ == null ? null : Civ.load(m.body.substring(nl + 1));
                if (back != null) {
                    absorb(v.civ, back, mySys(), false, new HashSet<String>(), new HashSet<String>());
                    if (v.civ.deals != null) v.civ.deals.clear();
                    v.civ.won = back.won;
                    v.civView.wonShown &= back.won;
                    takeMods(v.civ);
                    v.civView.map.refresh();
                    v.modsHeard();
                    if (nl > 0) { // nothing to say: their people have just reached space, and this is what they start with
                        v.toast(m.body.substring(0, nl));
                        v.civView.hub.event(m.body.substring(0, nl));
                    }
                }
                net.send("VS_BACK_OK", "");
                break;
            }
            case "FULL":
                v.toast(started ? "The host closed the game" : "That server is full");
                end();
                break;
            case "NAG_REQUIRED":
                v.toast("Online Mode: a signed-in Not a Glitch account is required");
                end();
                break;
            case "CHEAT_RES": {
                // Only ever accept a resource grant from the dedicated host,
                // never from another player. Server sends it solely to the op.
                if(!net.remoteDedicated || !vsMode() || !started || v.civ==null)break;
                String[] grant=m.body.split("\\t",2);
                if(grant.length!=2)break;
                try {
                    int res=Integer.parseInt(grant[0]);
                    long amount=Long.parseLong(grant[1]);
                    if(res>=0&&res<Civ.NRES&&amount>0&&amount<=1000000 &&
                        v.civ.res[res]+amount<=1e16)
                        v.civ.res[res]+=amount;
                }catch(NumberFormatException ignored){}
                break;
            }
            case "OFFLINE_AUTHREQ": {
                String[] challenge=m.body.split("\\t",2);
                if(challenge.length!=2 || v.host==null){
                    net.link.send("OFFLINE_AUTH","");break;
                }
                final boolean register=challenge[0].equals("register");
                final String key=challenge[1];
                v.host.editPassword(register ?
                    "Create this server's offline password (8+ characters)" :
                    "Enter this server's offline account password", password->{
                    if(!register){sendOfflineSecret(key,password);return;}
                    v.host.editPassword("Confirm your new server password",confirm->{
                        if(password==null||!password.equals(confirm)){
                            v.toast("Passwords did not match. Reconnect to try again.");
                            net.link.send("OFFLINE_AUTH","");
                        }else sendOfflineSecret(key,password);
                    });
                });
                break;
            }
            case "OFFLINE_BAD_PASSWORD":
                v.toast("Offline account password incorrect, locked, or registration failed");
                end();
                break;
            case "OFFLINE_INVALID_NAME":
                v.toast("Offline usernames must be 3-24 letters, digits or underscores");
                end();
                break;
            case "CHAT_WEB": {
                // Only the dedicated host may originate website-authenticated messages.
                if (!net.remoteDedicated || !started) break;
                String[] parts = m.body.split("\t", 3);
                if (parts.length != 3) break;
                if (ChatChannels.channel(parts[1]) != null &&
                    ChatChannels.clean(parts[0]) != null &&
                    ChatChannels.clean(parts[2]) != null)
                    v.civView.hub.chatNamed(parts[0], parts[1], parts[2]);
                break;
            }
            case "ADMIN_FEEDBACK":
                // the host's answer to this player's own "/" command: shown in the chat
                v.civView.hub.system(m.body);
                break;
            case "NAG_INVALID":
                v.toast("Not a Glitch sign-in was rejected or expired; sign in again");
                end();
                break;
            case "AUTH_UNAVAILABLE":
                v.toast("Online Mode: server cannot reach Not a Glitch verification. Ask the host to check public DNS/HTTPS.");
                end();
                break;
            case "WRONGPASS":
                v.toast(v.coopPassword.length() == 0 ? "That game needs a password" : "Wrong password for that game");
                end();
                break;
            case "BYE":
                v.toast("Host stopped the server. Multiplayer save remains with the host");
                end();
                v.openTitleMenu();
                break;
            case "GONE":
                v.toast("Server or relay offline: disconnected. Your galaxy is saved only by the host");
                end();
                v.openTitleMenu();
                break;
            default:
                break;
        }
    }

    void end() {
        if (net.host) PlayerHooks.on.closing(this);
        if (net.host && vsGame != null) vsGame.persist();
        net.close();
        if (!net.host) {
            joinedMods.clear();
            if (ModManager.get() != null) {
                ModManager.get().registries().clearSessionPolicy();
                ModManager.get().unloadServerSessionMods();
            }
        }
        if (v.coop == this) v.coop = null;
        v.vsSetup = false;
        if (v.worldLoad != null && v.worldLoad.joining) v.worldLoad = null;
        v.netLock(false);
    }

    void snapshot(String body) {
        int nl = body.indexOf('\n');
        String[] h = body.substring(0, nl).split("\t", -1);
        String text = body.substring(nl + 1);
        int ack = Integer.parseInt(h[0]);
        viewers.clear();
        for (String e : h[1].split(",")) {
            String[] kv = e.split(":");
            if (kv.length == 2) viewers.put(Integer.parseInt(kv[0]), Integer.parseInt(kv[1]));
        }
        int hs = Integer.parseInt(h[2]);
        boolean hp = "1".equals(h[3]);
        int tseq = h.length > 4 ? Integer.parseInt(h[4]) : lastTimeSeq;
        boolean hAim = h.length > 5 && "1".equals(h[5]);
        double hGalTime = h.length > 6 ? Double.parseDouble(h[6]) : Double.NaN;
        double hostOrbitRate = h.length > 7 ? SimView.validatedOrbitRate(Double.parseDouble(h[7])) : SimView.PHYS_MUL;
        // The host owns orbital pacing; apply it even if the host changes it while we are connected.
        if (!started) {
            if (welcome == null) return;
            if (!v.startCoop(welcome, text)) {
                v.toast("Couldn't open the host's galaxy");
                end();
                return;
            }
            started = true;
            v.orbitRate = hostOrbitRate;
            base = parse(v.civ.save(), null);
            lastTimeSeq = tseq;
            lastHostSpeed = hs;
            lastHostPaused = hp;
            hostAiming = hAim;
            v.speedIdx = Math.max(0, Math.min(v.speeds().length - 1, hs));
            v.paused = hp;
            if (!Double.isNaN(hGalTime)) v.galTime = hGalTime;
            if (mySys() >= 0) net.send("VIEW", String.valueOf(mySys()));
            applyDerived(text);
            return;
        }
        v.orbitRate = hostOrbitRate;
        // shared clock: follow the host when it changes speed or pauses (respecting local grace window after sending TIME)
        boolean inGrace = nowMs() < localTimeGraceUntil;
        if (tseq > lastTimeSeq || (!inGrace && (v.speedIdx != hs || v.paused != hp))) {
            int clamped = Math.max(0, Math.min(v.speeds().length - 1, hs));
            if (v.speedIdx != clamped || v.paused != hp) {
                v.speedIdx = clamped;
                v.paused = hp;
                paceDay = Double.NaN;
                ranDays = 0;
                paceAccHost = 0;
                paceAccMy = 0;
                lastPaceAt = 0;
                simClockGap = Double.NaN;
                resetFrameClock();
            }
            lastTimeSeq = Math.max(lastTimeSeq, tseq);
        }
        lastHostSpeed = hs;
        lastHostPaused = hp;
        hostAiming = hAim;
        if (v.civ == null) return;
        // whatever this player did since the last diff goes out first, so this snapshot can't undo it before the host hears of it
        sendDiff(!hasLocalCraftChanges());
        for (int i = pending.size() - 1; i >= 0; i--) if (pending.get(i).seq <= ack) pending.remove(i);
        CivView cv = v.civView;
        cv.syncCrafts();
        LinkedHashMap<String, String> local = parse(v.civ.save(), null);
        ArrayList<String> der = new ArrayList<>();
        LinkedHashMap<String, String> s = parse(text, der);
        double[] res = resOf(s);
        HashSet<String> protect = new HashSet<>();
        int ctr = v.civ.craftCounter;
        for (Diff d : pending) {
            for (String k : d.dels) s.remove(k);
            for (String line : d.sets) {
                if (addMats(s, line)) continue;
                String k = keyOf(line);
                s.put(k, line);
                if (k.startsWith("craft\t")) protect.add(k.substring(6));
            }
            for (String k : d.dels) if (k.startsWith("craft\t")) protect.add(k.substring(6));
            for (int i = 0; i < Civ.NRES; i++) res[i] += d.res[i];
            ctr = Math.max(ctr, d.ctr);
        }
        // the telescope's aim stays this player's own (the tutorial is shared: everyone sees the same step)
        if (local.containsKey("scope")) s.put("scope", local.get("scope"));
        s.put("res", resLine(res));
        Civ tmp = Civ.load(join(s));
        if (tmp == null) return;
        tmp.craftCounter = Math.max(tmp.craftCounter, ctr);
        keepPace(tmp.day, hs, hp, hAim);
        int my = mySys();
        absorb(v.civ, tmp, my, flies(my), protect, new HashSet<String>());
        base = pending.isEmpty() ? s : parse(tmp.save(), null);
        applyDerivedLines(der);
    }

    void sendDiff() {
        sendDiff(false);
    }

    /**
     * @param actionsOnly leaves out craft that only flew on, and sends nothing if that is all that changed: the host
     *                    answers a craft with a snapshot at once, and answering every snapshot with a craft would never end
     */
    private void sendDiff(boolean actionsOnly) {
        CivView cv = v.civView;
        cv.syncCrafts();
        int my = mySys();
        boolean fly = flies(my);
        LinkedHashMap<String, String> local = parse(v.civ.save(), null);
        if (actionsOnly) {
            local.keySet().removeIf(k -> k.startsWith("craft\t"));
            for (Map.Entry<String, String> e : base.entrySet()) if (e.getKey().startsWith("craft\t")) local.put(e.getKey(), e.getValue());
        }
        Diff d = new Diff();
        double[] lr = resOf(local), br = resOf(base);
        for (int i = 0; i < Civ.NRES; i++) d.res[i] = lr[i] - br[i];
        for (Map.Entry<String, String> e : local.entrySet()) {
            String k = e.getKey();
            if (skip(k)) continue;
            String b = base.get(k);
            String cname = k.startsWith("craft\t") ? k.substring(6) : null;
            boolean isTouched = cname != null && localCraftTouched.contains(cname);
            if (e.getValue().equals(b) && !isTouched) continue;
            // someone else flies these, unless this player steered/launched/modified it: that order has to reach them
            if (b != null && cname != null && !fly && (craftSys(b) == my || craftSys(e.getValue()) == my)
                    && !steered(b, e.getValue()) && !dvChanged(b, e.getValue()) && !isTouched) continue;
            d.sets.add(e.getValue());
            if (isTouched) d.touched.add(cname);
        }
        for (Map.Entry<String, String> e : base.entrySet()) {
            String k = e.getKey();
            if (skip(k) || local.containsKey(k)) continue;
            String cname = k.startsWith("craft\t") ? k.substring(6) : null;
            if (cname != null && !fly && craftSys(e.getValue()) == my && !localCraftDeleted.contains(cname)) continue;
            d.dels.add(k);
        }
        mstockDeltas(local, base, d);
        fleetDelta(local, base, d);
        exploredDelta(local, base, d);
        d.ctr = v.civ.craftCounter;
        if (actionsOnly && d.empty()) return;
        if (v.civ.deals != null) {
            d.deals.addAll(v.civ.deals);
            v.civ.deals.clear();
        }
        if (!d.empty()) {
            d.seq = ++seq;
            pending.add(d);
        } else {
            d.seq = seq;
        }
        localCraftTouched.clear();
        localCraftDeleted.clear();
        net.send("DIFF", diffText(d, my));
        base = local;
    }

    // =========================================================== merging

    static boolean skip(String k) {
        return k.equals("home") || k.equals("res") || k.equals("scope") || k.equals(Civ.SAVE_TAG) || k.equals("war") || k.equals("visit") || k.equals("flyday") || k.startsWith("mstock\t");
    }

    /** the systems a player newly reached, and what their flying by hand earned: added to everyone else's */
    static void exploredDelta(LinkedHashMap<String, String> local, LinkedHashMap<String, String> base, Diff d) {
        String now = local.get("visit"), was = base.get("visit");
        if (now != null && !now.equals(was)) {
            HashSet<String> had = new HashSet<>(java.util.Arrays.asList((was == null ? "" : was).split("\t")));
            StringBuilder sb = new StringBuilder("vdelta");
            for (String s : now.split("\t")) if (!s.equals("visit") && !had.contains(s)) sb.append('\t').append(s);
            if (sb.length() > 6) d.sets.add(sb.toString());
        }
        double[] a = flownOf(local.get("flyday")), b = flownOf(base.get("flyday"));
        if (a[2] - b[2] > 1e-9) d.sets.add("flydelta\t" + a[0] + "\t" + (a[0] == b[0] ? a[1] - b[1] : a[1]) + "\t" + (a[2] - b[2]));
    }

    /** a save's {@code flyday} line: the day, what flying by hand earned that day, and altogether */
    private static double[] flownOf(String line) {
        String[] f = line == null ? new String[0] : line.split("\t", -1);
        return f.length < 4 ? new double[]{-1, 0, 0} : new double[]{Double.parseDouble(f[1]), Double.parseDouble(f[2]), Double.parseDouble(f[3])};
    }

    /** warships are shared like credits: a player's change is how many joined or left the fleet, and their strength together */
    static void fleetDelta(LinkedHashMap<String, String> local, LinkedHashMap<String, String> base, Diff d) {
        double[] a = fleetOf(local.get("war")), b = fleetOf(base.get("war"));
        double ships = a[0] - b[0], power = a[0] * a[1] - b[0] * b[1];
        if (Math.abs(ships) > 1e-9 || Math.abs(power) > 1e-9) d.sets.add("fdelta\t" + ships + "\t" + power);
    }

    /** the warships of a save's {@code war} line, and the average strength of one */
    private static double[] fleetOf(String line) {
        String[] f = line == null ? new String[0] : line.split("\t", -1);
        return new double[]{f.length > 1 ? Double.parseDouble(f[1]) : 0, f.length > 5 ? Double.parseDouble(f[5]) : 1};
    }

    /** a fleet and its average strength after an {@code fdelta} line */
    private static double[] joined(double ships, double avg, String line) {
        String[] f = line.split("\t", -1);
        double n = Math.max(0, ships + Double.parseDouble(f[1])), power = ships * avg + Double.parseDouble(f[2]);
        return new double[]{n, n < 1e-6 ? avg : Math.max(0.1, power / n)};
    }

    /** a stockpile is shared and spent from both ends, so like credits it travels as a change, not a value */
    static void mstockDeltas(LinkedHashMap<String, String> local, LinkedHashMap<String, String> base, Diff d) {
        HashSet<String> keys = new HashSet<>();
        for (String k : local.keySet()) if (k.startsWith("mstock\t")) keys.add(k);
        for (String k : base.keySet()) if (k.startsWith("mstock\t")) keys.add(k);
        for (String k : keys) {
            double[] a = matsOf(local.get(k)), b = matsOf(base.get(k));
            StringBuilder sb = new StringBuilder("mdelta\t").append(k.substring(7));
            boolean any = false;
            for (int i = 0; i < a.length; i++) {
                double dd = a[i] - b[i];
                if (Math.abs(dd) > 1e-9) any = true;
                sb.append('\t').append(dd);
            }
            if (any) d.sets.add(sb.toString());
        }
    }

    static double[] matsOf(String line) {
        double[] m = new double[Materials.NKEY];
        if (line == null) return m;
        String[] f = line.split("\t", -1);
        for (int i = 0; i < m.length && i + 2 < f.length; i++) {
            try {
                m[i] = Double.parseDouble(f[i + 2]);
            } catch (NumberFormatException ignored) {
            }
        }
        return m;
    }

    /** puts a line that is a change ({@code mdelta}, {@code fdelta}, {@code vdelta}, {@code flydelta}) into a save map; false for any other line */
    static boolean addMats(LinkedHashMap<String, String> map, String line) {
        if (line.startsWith("vdelta\t")) {
            map.put("visit", (map.containsKey("visit") ? map.get("visit") : "visit") + line.substring(6));
            return true;
        }
        if (line.startsWith("flydelta\t")) {
            double[] a = flownOf(map.get("flyday"));
            String[] f = line.split("\t", -1);
            double day = Double.parseDouble(f[1]), sum = Double.parseDouble(f[2]);
            if (day > a[0]) {
                a[0] = day;
                a[1] = sum;
            } else if (day == a[0]) a[1] += sum;
            map.put("flyday", "flyday\t" + a[0] + "\t" + a[1] + "\t" + (a[2] + Double.parseDouble(f[3])));
            return true;
        }
        if (line.startsWith("fdelta\t")) {
            String war = map.get("war");
            if (war == null) return true;
            String[] w = war.split("\t", -1);
            double[] had = fleetOf(war), f = joined(had[0], had[1], line);
            map.put("war", "war\t" + f[0] + "\t" + w[2] + "\t" + w[3] + "\t" + w[4] + "\t" + f[1]);
            return true;
        }
        if (!line.startsWith("mdelta\t")) return false;
        String[] f = line.split("\t", -1);
        String k = "mstock\t" + f[1];
        double[] m = matsOf(map.get(k));
        for (int i = 0; i < m.length && i + 2 < f.length; i++) m[i] = Math.max(0, m[i] + Double.parseDouble(f[i + 2]));
        StringBuilder sb = new StringBuilder(k);
        for (double x : m) sb.append('\t').append(x);
        map.put(k, sb.toString());
        return true;
    }

    /** a save line's identity: one per colony, craft, ship, world operation... */
    static String keyOf(String line) {
        String[] f = line.split("\t", -1);
        switch (f[0]) {
            case "col":
                return "col\t" + f[1] + "\t" + f[2];
            case "ocol":
                return "ocol\t" + f[1] + "\t" + f[2];
            case "strand":
                return "strand\t" + f[1];
            case "site": // one site per kind per system, so a guest's and the host's ids never clash
                return "site\t" + f[2] + "\t" + f[3];
            case "siteseq":
                return "siteseq";
            case "craft":
                return "craft\t" + f[3];
            case "ship":
                return "ship\t" + f[5];
            case "wop":
                return "wop\t" + f[1] + "\t" + f[2] + "\t" + f[3];
            case "study":
                return "study\t" + f[1];
            case "nova":
                return "nova\t" + f[1];
            case "collide":
                return "collide\t" + f[1];
            case "trader":
                return "trader\t" + f[1];
            case "rival":
                return "rival\t" + f[1];
            case "town":
                return "town\t" + f[1] + "\t" + f[2] + "\t" + f[6];
            case "called": // one for each thing that was renamed
                return "called" + line.substring(line.indexOf('\t', 7));
            case "zones": case "streets": // one per city
                return f[0] + "\t" + f[1] + "\t" + f[2] + "\t" + f[3];
            case "native": // their worlds never move: one line each
                return "native\t" + f[1];
            case "rcol":
                return "rcol\t" + f[2] + "\t" + f[3];
            case "hzrig":
                return "hzrig\t" + f[1];
            case "dock":
                return "dock\t" + f[1] + "\t" + f[2];
            case "vessel":
                return "vessel\t" + f[1];
            case "design": // one per design name
                return "design\t" + f[1].toLowerCase(java.util.Locale.US);
            case "rwar":
                return "rwar\t" + f[1];
            case "anom":
                return "anom\t" + f[1];
            case "mined": // one per world your people have dug into
                return "mined\t" + f[1];
            case "mstock": // one per system's stockpile
                return "mstock\t" + f[1];
            case "mdelta":
                return line;
            case "gate": // one per gate you hold
                return "gate\t" + f[1];
            case "rblock":
                return "rblock\t" + f[1];
            case "rdemand": // R1: one per rival, its demand and its record of your answers
                return "rdemand\t" + f[1];
            case "freight":
            case "smod":
            case "surv":
            case "hzc":
            case "supply": // one per convoy delivered to a front (L5)
                return line;
            case "tug": // one per world being pushed
                return f.length > 6 ? "tug\t" + f[1] + "\t" + f[6] : line;
            case "slug":
                return f.length > 5 ? "slug\t" + f[5] : line;
            case "launchplan":
                return "launchplan\t" + f[1];
            case "flown": // one per world flown to by hand (A5)
                return "flown\t" + f[1];
            case "req": // one per request: system, material, priority, source (Phase C)
                return "req\t" + f[1];
            case "load":
                return "load\t" + f[1];
            case "keep":
                return "keep\t" + f[1];
            case "rlog":
                return "rlog\t" + f[1];
            case "raider":
                return "raider\t" + f[1];
            case "rship": // C7: rival ships on the lanes
                return "rship\t" + f[1];
            case "rshipseq":
                return "rshipseq";
            case "rmega":
                return "rmega\t" + f[1];
            case "rmis":
                return "rmis\t" + f[1];
            case "rintel":
                return "rintel\t" + f[1];
            case "rcool":
                return "rcool\t" + f[1];
            default:
                return f[0];
        }
    }

    static int craftSys(String line) {
        try {
            return Integer.parseInt(line.split("\t", 3)[1]);
        } catch (RuntimeException e) {
            return -2;
        }
    }

    static LinkedHashMap<String, String> parse(String text, ArrayList<String> derived) {
        LinkedHashMap<String, String> m = new LinkedHashMap<>();
        for (String line : text.split("\n")) {
            if (line.length() == 0 || line.equals(Civ.SAVE_TAG)) continue;
            if (line.startsWith("~")) {
                if (derived != null) derived.add(line);
                continue;
            }
            m.put(keyOf(line), line);
        }
        return m;
    }

    static String join(LinkedHashMap<String, String> m) {
        StringBuilder sb = new StringBuilder(Civ.SAVE_TAG + "\n");
        for (String line : m.values()) sb.append(line).append('\n');
        return sb.toString();
    }

    static double[] resOf(LinkedHashMap<String, String> m) {
        double[] r = new double[Civ.NRES];
        String line = m.get("res");
        if (line == null) return r;
        String[] f = line.split("\t");
        for (int i = 0; i < Civ.NRES && i + 1 < f.length; i++) r[i] = Double.parseDouble(f[i + 1]);
        return r;
    }

    static String resLine(double[] r) {
        StringBuilder sb = new StringBuilder("res");
        for (double x : r) sb.append('\t').append(x);
        return sb.toString();
    }

    static String csv(double[] a) {
        StringBuilder sb = new StringBuilder();
        for (int i = 0; i < a.length; i++) sb.append(i > 0 ? "," : "").append(a[i]);
        return sb.toString();
    }

    static void csvInto(String s, double[] a) {
        String[] f = s.split(",");
        for (int i = 0; i < a.length && i < f.length; i++) a[i] = Double.parseDouble(f[i]);
    }

    static String diffText(Diff d, int sys) {
        StringBuilder sb = new StringBuilder();
        sb.append(d.seq).append('\t').append(sys).append('\t').append(d.ctr).append('\t').append(csv(d.res)).append('\n');
        for (String s : d.sets) sb.append('+').append(s).append('\n');
        for (String k : d.dels) sb.append('-').append(k.replace('\t', '\u0001')).append('\n');
        for (String t : d.touched) sb.append('!').append(t).append('\n');
        for (String t : d.deals) sb.append('?').append(t).append('\n');
        return sb.toString();
    }

    static int sysOf(String body) {
        try {
            return Integer.parseInt(body.substring(0, body.indexOf('\n')).split("\t")[1]);
        } catch (RuntimeException e) {
            return -1;
        }
    }

    static Diff parseDiff(String body) {
        String[] lines = body.split("\n");
        String[] h = lines[0].split("\t");
        Diff d = new Diff();
        d.seq = Integer.parseInt(h[0]);
        d.ctr = Integer.parseInt(h[2]);
        csvInto(h[3], d.res);
        for (int i = 1; i < lines.length; i++) {
            String l = lines[i];
            if (l.startsWith("+")) d.sets.add(l.substring(1));
            else if (l.startsWith("-")) d.dels.add(l.substring(1).replace('\u0001', '\t'));
            else if (l.startsWith("!")) d.touched.add(l.substring(1));
            else if (l.startsWith("?") && d.deals.size() < 256) d.deals.add(l.substring(1));
        }
        return d;
    }

    /** host's derived numbers (income rates, colony needs) that only its economy computes */
    void applyDerived(String text) {
        ArrayList<String> der = new ArrayList<>();
        parse(text, der);
        applyDerivedLines(der);
    }

    void applyDerivedLines(ArrayList<String> der) { applyDerivedLines(v.civ, der); }

    static void applyDerivedLines(Civ c, java.util.List<String> der) {
        HashMap<String, Civ.Colony> cols = new HashMap<>();
        for (Civ.Colony k : c.colonies) cols.put(k.sys + "\t" + k.body, k);
        for (String line : der) {
            String[] f = line.split("\t", -1);
            try {
                if (f[0].equals("~rate")) {
                    csvInto(f[1], c.rate);
                    csvInto(f[2], c.prod);
                    csvInto(f[3], c.use);
                    c.inDebt = "1".equals(f[4]);
                } else if (f[0].equals("~col")) {
                    Civ.Colony k = cols.get(f[1] + "\t" + f[2]);
                    if (k == null) continue;
                    k.cap = Double.parseDouble(f[3]);
                    k.linked = "1".equals(f[4]);
                    k.starving = "1".equals(f[5]);
                    csvInto(f[6], k.net);
                } else if (f[0].equals("~op")) {
                    for (Civ.WorldOp w : c.ops) {
                        if (w.sys == Integer.parseInt(f[1]) && w.body.equals(f[2]) && w.op == Integer.parseInt(f[3])) {
                            w.status = f[4];
                            csvInto(f[5], w.out);
                        }
                    }
                }
            } catch (RuntimeException ignored) {
            }
        }
    }

    /**
     * Copies {@code src} into the live civilisation {@code dst} in place, keeping the objects the scene points at.
     * Craft in {@code liveSys} stay as this device flies them when {@code keepLive}; {@code protect} names craft whose
     * changes haven't reached the host yet.
     */
    void absorb(Civ dst, Civ src, int liveSys, boolean keepLive, HashSet<String> protect, HashSet<String> steer) {
        CivView cv = v.civView;
        dst.homeSys = src.homeSys;
        dst.homeBody = src.homeBody;
        dst.homeType = src.homeType;
        dst.day = src.day;
        dst.won = dst.won || src.won;
        dst.craftCounter = Math.max(dst.craftCounter, src.craftCounter);
        dst.gateFed = src.gateFed;
        System.arraycopy(src.res, 0, dst.res, 0, Civ.NRES);
        System.arraycopy(src.price, 0, dst.price, 0, Civ.NRES);
        System.arraycopy(src.tech, 0, dst.tech, 0, dst.tech.length);
        System.arraycopy(src.goals, 0, dst.goals, 0, dst.goals.length);
        System.arraycopy(src.slotTech, 0, dst.slotTech, 0, dst.slotTech.length);
        System.arraycopy(src.slotLeft, 0, dst.slotLeft, 0, dst.slotLeft.length);
        System.arraycopy(src.doctrine, 0, dst.doctrine, 0, dst.doctrine.length);
        dst.reformIn = src.reformIn;
        if (!net.host) { // the host fights the wars; what players do to the fleet comes to it as changes
            dst.fleet = src.fleet;
            dst.fleetAvg = src.fleetAvg;
            dst.warWeary = src.warWeary;
            dst.worldsTaken = src.worldsTaken;
            dst.worldsLost = src.worldsLost;
            // hazard space, crowding and launch orders are the host's economy too
            dst.hzCharted.clear();
            dst.hzCharted.addAll(src.hzCharted);
            dst.hzRigs.clear();
            dst.hzRigs.addAll(src.hzRigs);
            dst.hzRoll = src.hzRoll;
            dst.crowdPool = src.crowdPool;
            dst.crowded = src.crowded;
            dst.crowdMoved = src.crowdMoved;
            dst.crowdFlow = src.crowdFlow;
            dst.launchPlans.clear();
            dst.launchPlans.addAll(src.launchPlans);
            dst.launchPlanSeq = src.launchPlanSeq;
            dst.visited.clear();
            dst.flown.clear();
        } else LaunchQueue.merge(dst, src.launchPlans);
        dst.visited.addAll(src.visited);
        for (Map.Entry<String, Double> e : src.flown.entrySet()) {
            Double had = dst.flown.get(e.getKey());
            if (had == null || had < e.getValue()) dst.flown.put(e.getKey(), e.getValue());
        }
        dst.flyDayAt = src.flyDayAt;
        dst.flyDaySum = src.flyDaySum;
        dst.flySci = src.flySci;
        if (src.civName != null && !src.civName.isEmpty()) dst.civName = src.civName;
        dst.commander = src.commander;
        dst.towns.clear();
        dst.towns.addAll(src.towns);
        dst.plans.clear();
        dst.plans.addAll(src.plans);
        dst.names.set(src.names);
        dst.infamy = src.infamy;
        dst.slugIn = src.slugIn;
        dst.atrocities = src.atrocities;
        dst.tugs.clear();
        dst.tugs.addAll(src.tugs);
        dst.slugs.clear();
        dst.slugs.addAll(src.slugs);
        dst.gates.clear();
        dst.gates.putAll(src.gates);
        dst.anomaly.clear();
        dst.anomaly.putAll(src.anomaly);
        dst.cutOff.clear();
        dst.cutOff.addAll(src.cutOff);
        dst.tollIn = src.tollIn;
        dst.tollOut = src.tollOut;
        dst.cutSeen = src.cutSeen;
        dst.tutStep = src.tutStep;
        dst.foodSupply = src.foodSupply;
        dst.unrest = src.unrest;
        dst.famine = src.famine;
        dst.famineLesson = src.famineLesson;
        dst.scopeFocus = src.scopeFocus;
        dst.scopeAng = src.scopeAng;
        // rival civilizations: only the host runs them, so its copy is the truth
        dst.rivalsPlaced = src.rivalsPlaced;
        dst.nativesOn = src.nativesOn;
        dst.nativesPlaced = src.nativesPlaced;
        dst.natives.clear();
        dst.natives.addAll(src.natives);
        dst.reputation = src.reputation;
        dst.rivals.clear();
        dst.rivals.addAll(src.rivals);
        dst.rcols.clear();
        dst.rcols.addAll(src.rcols);
        dst.reconMissions.clear();
        dst.reconMissions.addAll(src.reconMissions);
        dst.reconIntel.clear();
        dst.reconIntel.putAll(src.reconIntel);
        dst.reconCooldown.clear();
        dst.reconCooldown.putAll(src.reconCooldown);
        dst.refreshMods(); // a guest runs no days of its own: new research and changed approvals take hold here

        // colonies, keeping the objects
        HashMap<String, Civ.Colony> oldCols = new HashMap<>();
        for (Civ.Colony k : dst.colonies) oldCols.put(k.sys + "\t" + k.body, k);
        ArrayList<Civ.Colony> cols = new ArrayList<>();
        for (Civ.Colony s : src.colonies) {
            Civ.Colony k = oldCols.get(s.sys + "\t" + s.body);
            if (k == null) k = s;
            else {
                k.ptype = s.ptype;
                k.moon = s.moon;
                k.pop = s.pop;
                k.settled = s.settled;
                k.mine = s.mine;
                k.farm = s.farm;
                k.port = s.port;
                k.scope = s.scope;
                k.sysName = s.sysName;
                if (!net.host) {
                    k.dormant = s.dormant;
                    k.pol = s.pol;
                    if (s.mass > 0) k.mass = s.mass;
                    if (s.zones != null) k.zones = s.zones;
                }
                System.arraycopy(s.stock, 0, k.stock, 0, Civ.NRES);
            }
            cols.add(k);
        }
        dst.colonies.clear();
        dst.colonies.addAll(cols);

        // craft: by name
        HashMap<String, Civ.CraftRec> oldCraft = new HashMap<>();
        for (Civ.CraftRec k : dst.crafts) oldCraft.put(k.name, k);
        HashSet<String> inSrc = new HashSet<>();
        ArrayList<Civ.CraftRec> crafts = new ArrayList<>();
        ArrayList<Civ.CraftRec> spawn = new ArrayList<>();
        for (Civ.CraftRec s : src.crafts) {
            inSrc.add(s.name);
            Civ.CraftRec k = oldCraft.get(s.name);
            if (k == null) {
                crafts.add(s);
                if (s.sys == liveSys) {
                    if (s.origin != null && s.originParent == null) s.originParent = cv.parentName(s.origin);
                    spawn.add(s);
                }
                continue;
            }
            crafts.add(k);
            Body b = (Body) k.body;
            boolean live = b != null && b.alive;
            k.staff = s.staff; // crew is the host's economy
            k.modInstance = s.modInstance;
            k.inbound = s.inbound;
            boolean steered = steer.contains(k.name);
            if (protect.contains(k.name) || (keepLive && live && k.sys == liveSys && !steered)) continue;
            boolean discrete = k.sys != s.sys || k.orbit != s.orbit || k.kind != s.kind || !same(k.host, s.host);
            boolean moved = discrete || k.rx != s.rx || k.ry != s.ry || k.rvx != s.rvx || k.rvy != s.rvy;
            // someone else flies it, and this phone flies its own copy on the same physics: the host's report is only a
            // network delay behind. Keep the local craft while it is on the same path; snapping it back each snapshot
            // is what made it rubber-band
            if (live && moved && !discrete && !steered && k.sys == liveSys) {
                if (samePath(cv, b, s)) {
                    moved = false;
                } else if (cv.keplerRailed(b) && s.orbit && same(k.host, s.host)) {
                    // A locked craft is already on the host's Kepler path. The snapshot is delayed,
                    // so respawning it from that older phase yanked fast orbits backward every packet.
                    moved = false;
                } else if (!cv.railed(b) && !Double.isNaN(s.rx)) {
                    Body ref = s.ref != null ? cv.find(s.ref) : null;
                    if (ref == null) ref = cv.v.anchorBody();
                    if (ref != null) {
                        double tx = ref.x + s.rx, ty = ref.y + s.ry, tvx = ref.vx + s.rvx, tvy = ref.vy + s.rvy;
                        double err = Math.hypot(tx - b.x, ty - b.y), hr = Math.max(1.0, Math.hypot(s.rx, s.ry));
                        if (err < Math.max(6.0, 0.25 * hr)) {
                            bodyCorr.put(b, new double[]{tx - b.x, ty - b.y});
                            b.vx += (tvx - b.vx) * 0.2;
                            b.vy += (tvy - b.vy) * 0.2;
                            moved = false;
                        }
                    }
                }
            }
            k.sys = s.sys;
            k.kind = s.kind;
            k.host = s.host;
            k.orbit = s.orbit;
            k.rx = s.rx;
            k.ry = s.ry;
            k.rvx = s.rvx;
            k.rvy = s.rvy;
            k.dv = s.dv;
            k.progress = s.progress;
            k.ref = s.ref;
            k.blackout = s.blackout;
            k.origin = s.origin;
            k.originParent = s.originParent;
            k.autoTarget = s.autoTarget;
            if (live && (moved || k.sys != liveSys)) {
                cv.despawnLive(k, k.sys != liveSys);
                if (k.sys == liveSys) spawn.add(k);
            } else if (!live && k.sys == liveSys) {
                spawn.add(k);
            }
        }
        for (Civ.CraftRec k : dst.crafts) {
            if (inSrc.contains(k.name)) continue;
            if (protect.contains(k.name)) {
                crafts.add(k);
                continue;
            }
            cv.despawnLive(k, true);
        }
        dst.crafts.clear();
        dst.crafts.addAll(crafts);
        for (Civ.CraftRec k : spawn) cv.spawnLive(k);
        for (Body stale : cv.respawnOld.values()) {
            if (stale != null) {
                stale.alive = false;
                if (cv.burnCraft == stale) cv.cancelMode();
            }
        }
        cv.respawnOld.clear();

        dst.transit.clear();
        dst.transit.addAll(src.transit);
        dst.freight.clear();
        dst.freight.addAll(src.freight);
        dst.docks.clear();
        dst.docks.addAll(src.docks);
        dst.vessels.clear();
        dst.vessels.addAll(src.vessels);
        dst.vesselSeq = src.vesselSeq;
        dst.shipHull = src.shipHull;
        dst.shipWeapon = src.shipWeapon;
        dst.designs.clear();
        for (Design ds : src.designs) dst.designs.add(ds.copy());
        dst.reqs.clear();
        dst.reqs.addAll(src.reqs);
        dst.loads.clear();
        dst.loads.addAll(src.loads);
        dst.keep.clear();
        for (Map.Entry<Integer, double[]> e : src.keep.entrySet()) dst.keep.put(e.getKey(), e.getValue().clone());
        dst.loadSeq = src.loadSeq;
        dst.supplied = src.supplied;
        dst.supplyLost = src.supplyLost;
        dst.routeLog.clear();
        for (Map.Entry<String, double[]> e : src.routeLog.entrySet()) dst.routeLog.put(e.getKey(), e.getValue().clone());
        dst.pbase = src.pbase;
        dst.pbaseHp = src.pbaseHp;
        dst.pirateClock = src.pirateClock;
        dst.pirateRebuild = src.pirateRebuild;
        dst.pirateHoard = src.pirateHoard;
        dst.assaultWait = src.assaultWait;
        dst.raiderSeq = src.raiderSeq;
        dst.piratesSunk = src.piratesSunk;
        dst.piratesBases = src.piratesBases;
        dst.raiders.clear();
        dst.raiders.addAll(src.raiders);
        dst.strands.clear();
        dst.strands.addAll(src.strands);
        dst.outposts.clear();
        dst.outposts.addAll(src.outposts);
        dst.sites.clear();
        dst.sites.addAll(src.sites);
        dst.rships.clear();
        dst.rships.addAll(src.rships);
        dst.rshipSeq = Math.max(dst.rshipSeq, src.rshipSeq);
        dst.siteSeq = Math.max(dst.siteSeq, src.siteSeq);
        dst.ops.clear();
        dst.ops.addAll(src.ops);
        dst.mods.clear();
        dst.mods.addAll(src.mods);
        dst.surveyed.clear();
        dst.surveyed.addAll(src.surveyed);
        dst.matStock.clear(); // the host's economy fills the stockpiles; spends come over as changes
        for (Map.Entry<Integer, double[]> e : src.matStock.entrySet()) dst.matStock.put(e.getKey(), e.getValue().clone());
        dst.mined.clear(); // the host's economy does the digging
        for (Map.Entry<String, double[]> e : src.mined.entrySet()) dst.mined.put(e.getKey(), e.getValue().clone());
        dst.fog = src.fog;
        dst.seen.addAll(src.seen); // one player's scouting charts the map for everyone
        dst.studyDays.clear();
        dst.studyDays.putAll(src.studyDays);
        dst.novae.clear();
        dst.novae.putAll(src.novae);
        dst.collides.clear();
        for (java.util.Map.Entry<Integer, double[]> e : src.collides.entrySet()) dst.collides.put(e.getKey(), e.getValue().clone());

        // merchants, keeping the objects their flights point at
        HashMap<String, Civ.Trader> oldTr = new HashMap<>();
        for (Civ.Trader t : dst.traders) oldTr.put(t.name, t);
        ArrayList<Civ.Trader> trs = new ArrayList<>();
        for (Civ.Trader s : src.traders) {
            Civ.Trader t = oldTr.get(s.name);
            if (t == null) t = s;
            else {
                t.captain = s.captain;
                t.sys = s.sys;
                t.from = s.from;
                t.to = s.to;
                t.eta = s.eta;
                t.total = s.total;
                t.dwell = s.dwell;
                System.arraycopy(s.seen, 0, t.seen, 0, 3);
                System.arraycopy(s.seenRes, 0, t.seenRes, 0, 3);
                System.arraycopy(s.seenName, 0, t.seenName, 0, 3);
                t.bargain = s.bargain;
                t.wanted = s.wanted;
                System.arraycopy(s.stock, 0, t.stock, 0, Civ.NRES);
                System.arraycopy(s.demand, 0, t.demand, 0, Civ.NRES);
                t.offer = s.offer;
                t.landBody = s.landBody;
                t.flavor = s.flavor;
                t.seed = s.seed;
            }
            trs.add(t);
        }
        dst.traders.clear();
        dst.traders.addAll(trs);
    }

    /** the live craft b is on the path the host reports for it (radius, speed and heading close, phase within 55°) */
    static boolean samePath(CivView cv, Body b, Civ.CraftRec s) {
        Body ref = s.ref != null ? cv.find(s.ref) : null;
        if (ref == null) ref = cv.v.anchorBody();
        if (ref == null || Double.isNaN(s.rx)) return false;
        double lx = b.x - ref.x, ly = b.y - ref.y, lvx = b.vx - ref.vx, lvy = b.vy - ref.vy;
        double lr = Math.hypot(lx, ly), hr = Math.hypot(s.rx, s.ry), lv = Math.hypot(lvx, lvy), hv = Math.hypot(s.rvx, s.rvy);
        if (hr < 1e-9 || lr < 1e-9) return false;
        if (Math.abs(lr - hr) > 0.10 * hr + 0.08) return false;
        if (Math.abs(lv - hv) > 0.10 * hv + 0.02) return false;
        double lh = lx * lvy - ly * lvx, hh = s.rx * s.rvy - s.ry * s.rvx; // turning the same way round
        if (lh * hh < 0) return false;
        double cos = (lx * s.rx + ly * s.ry) / (lr * hr);
        return cos > Math.cos(Math.toRadians(55));
    }

    /**
     * The game moves a fixed step per drawn frame, so a phone that draws fewer frames runs slower than the host and
     * everything in orbit falls behind, then snaps forward at the next snapshot (stations rubber-banding). Compare
     * how far the host's calendar moved between snapshots with how far ours did, and scale our step smoothly over a window.
     */
    void keepPace(double hostDay, int hs, boolean hp, boolean hAim) {
        double md = ranDays;
        ranDays = 0;
        long now = nowMs();
        if (hp || v.paused || v.isAiming() || hAim || hs != paceSpeed || Double.isNaN(paceDay)) { // aiming slows only one phone: no reading
            paceDay = hostDay;
            paceSpeed = hs;
            paceAccHost = 0;
            paceAccMy = 0;
            lastPaceAt = now;
            return;
        }
        paceAccHost += Math.max(0, hostDay - paceDay);
        paceAccMy += md;
        paceDay = hostDay;
        if (lastPaceAt == 0) lastPaceAt = now;
        if (now - lastPaceAt < 900 || paceAccHost <= 1e-6 || paceAccMy <= 1e-6) return;
        double ratio = Math.max(0.5, Math.min(2.0, paceAccHost / paceAccMy));
        double ratePerSec = simRatePerSec();
        double errSec = Double.isNaN(simClockGap) ? 0.0 : (simClockGap / ratePerSec) - 0.05;
        if (Math.abs(errSec) > 0.05) {
            ratio *= Math.max(0.84, Math.min(1.20, 1.0 - 0.18 * errSec));
        }
        double exp = (ratio >= 0.94 && ratio <= 1.06 && Math.abs(errSec) <= 0.10) ? 0.14 : 0.42;
        pace = Math.max(0.25, Math.min(4.0, pace * Math.pow(ratio, exp)));
        paceAccHost = 0;
        paceAccMy = 0;
        lastPaceAt = now;
    }

    /** joiner: how much faster than its own frames this phone runs the game, to keep up with the host */
    double pace = 1;
    double paceDay = Double.NaN;
    /** game days this phone ran since the last snapshot */
    double ranDays;
    int paceSpeed = -1;
    double paceAccHost, paceAccMy;
    long lastPaceAt;
    double simClockGap = Double.NaN;

    /** this player launched, burned, refuelled, or deleted a craft since the last diff */
    boolean hasLocalCraftChanges() {
        if (!localCraftTouched.isEmpty() || !localCraftDeleted.isEmpty()) return true;
        if (base == null || v.civ == null) return false;
        for (Civ.CraftRec k : v.civ.crafts) {
            String b = base.get("craft\t" + Civ.esc(k.name));
            if (b == null) return true;
            String[] f = b.split("\t", -1);
            try {
                if (f.length > 10 && Math.abs(k.dv - Double.parseDouble(f[10])) > 1e-9) return true;
            } catch (NumberFormatException ignored) {
            }
        }
        return false;
    }

    /** craft line {@code now} spent dv since {@code was}: a player steered it (physics alone never spends dv) */
    static boolean steered(String was, String now) {
        String[] a = was.split("\t", -1), b = now.split("\t", -1);
        if (a.length < 11 || b.length < 11) return false;
        try {
            return Double.parseDouble(b[10]) < Double.parseDouble(a[10]) - 1e-9;
        } catch (NumberFormatException e) {
            return false;
        }
    }

    static boolean dvChanged(String was, String now) {
        String[] a = was.split("\t", -1), b = now.split("\t", -1);
        if (a.length < 11 || b.length < 11) return false;
        try {
            return Math.abs(Double.parseDouble(b[10]) - Double.parseDouble(a[10])) > 1e-9;
        } catch (NumberFormatException e) {
            return false;
        }
    }

    static boolean same(String a, String b) {
        return a == null ? b == null : a.equals(b);
    }

    // =========================================================== the Galaxy Hub: chat and pings

    /** everything after the first tab (the sender's id) */
    static String rest(String body) {
        int t = body.indexOf('\t');
        return t < 0 ? body : body.substring(t + 1);
    }

    /** a chat line or a ping from player "id\t..." reaches the hub */
    /** The host selects the sender and audience; alliance messages are never global. */
    /** Optional dedicated-server persistence listener; called only after sender verification. */
    java.util.function.Consumer<ChatChannels.Packet> acceptedChat;
    /** Dedicated host supplies a verified, persistent conversation store. */
    interface PrivateMessageHandler {
        String apply(Net.Peer authenticatedPeer,String content,boolean mutate);
    }
    PrivateMessageHandler privateMessageHandler;


    void relayChat(int sender, String channel, String message, Net.Peer except) {
        String wire = ChatChannels.hostWire(sender, channel, message);
        boolean alliance = ChatChannels.ALLIANCE.equals(channel) && vsMode();
        if (acceptedChat != null) {
            try { acceptedChat.accept(new ChatChannels.Packet(sender, channel, message)); }
            catch (RuntimeException error) {
                System.err.println("[chat-history] Failed to record game chat: " + error.getMessage());
            }
        }
        if (!alliance || vsGame != null && vsGame.sameFaction(sender, 0))
            social("CHAT2", wire);
        for (Net.Peer target : net.peers) {
            if (target == except || !target.alive || target.id <= 0) continue;
            if (alliance && (vsGame == null || !vsGame.sameFaction(sender, target.id))) continue;
            target.send("CHAT2", wire);
        }
    }

    void social(String type, String body) {
        if ("CHAT2".equals(type)) {
            ChatChannels.Packet packet = ChatChannels.fromHost(body);
            if (packet != null) v.civView.hub.chat(packet.sender, packet.channel, packet.text);
            return;
        }
        int t = body.indexOf('\t');
        if (t < 0) return;
        int who;
        try {
            who = Integer.parseInt(body.substring(0, t).trim());
        } catch (NumberFormatException e) {
            return;
        }
        String r = body.substring(t + 1);
        if (type.equals("CHAT")) {
            if (r.length() > 160) r = r.substring(0, 160);
            v.civView.hub.chat(who, r);
        } else {
            try {
                v.civView.hub.mark(who, Integer.parseInt(r.trim()));
            } catch (NumberFormatException ignored) {
            }
        }
    }

    void chat(String channel, String text) {
        if (net.closed) return;
        String key = ChatChannels.channel(channel);
        String clean = ChatChannels.clean(text);
        if (key == null || clean == null) return;
        if (ChatCommands.isCommand(clean)) {
            command(clean);
            return;
        }
        if (net.host) {
            String said = PlayerHooks.on.chat(this, null, key, clean);
            if (said != null) relayChat(net.myId, key, said, null);
        }
        else {
            v.civView.hub.chat(net.myId, key, clean);
            net.send("CHAT2", ChatChannels.clientWire(key, clean));
        }
    }

    /**
     * A "/" line typed in chat. A phone host answers its own; everyone else asks the host,
     * whose reply comes back as ADMIN_FEEDBACK and lands in the chat.
     */
    void command(String text) {
        if (net.closed) return;
        String clean = ChatChannels.clean(text);
        if (!ChatCommands.isCommand(clean)) return;
        if (net.host) v.civView.hub.system(runCommand(null, clean));
        else net.send("CHAT", net.myId + "\t" + clean);
    }

    /** The host's answer to a command from {@code peer} (null: the phone host itself). */
    String runCommand(Net.Peer peer, String text) {
        String verb = ChatCommands.verb(text);
        String stopped = PlayerHooks.on.command(this, peer, text);
        if (stopped != null) return stopped;
        if (net.dedicated && net.operatorCommands != null && peer != null) {
            String result = net.operatorCommands.execute(peer, text);
            return result != null ? result : ChatCommands.unknown(verb);
        }
        String result = null;
        if (peer == null) { // whoever hosts looks after their own game
            result = HostBans.command(v, this, text.trim().substring(1));
        }
        java.util.List<String> names = ChatCommands.names(net);
        if (peer == null) { // with the numbers that /kick and /ban take
            names.clear();
            for (String line : net.roster()) names.add(line.substring(line.indexOf('\t') + 1).trim() + (line.startsWith("0\t") ? "" : " (" + line.substring(0, line.indexOf('\t')) + ")"));
        }
        if (result == null) result = ChatCommands.player(verb, names, peer == null ? HostBans.HELP : null);
        if (result == null) result = PlayerHooks.on.run(peer, peer == null, verb, text);
        return result != null ? result : ChatCommands.unknown(verb);
    }

    void chat(String text) {
        if (net.closed) return;
        String t = Net.clean(text);
        chat(ChatChannels.GLOBAL, t);
        // Explicit channel routing above also preserves the operator command path.
    }

    private void sendOfflineSecret(String publicKey,String password){
        char[] secret=password==null?new char[0]:password.toCharArray();
        try{net.link.send("OFFLINE_AUTH",MultiplayerAccountCrypto.protectSecret(publicKey,secret));}
        catch(java.io.IOException rejected){net.link.send("OFFLINE_AUTH","");}
        finally{java.util.Arrays.fill(secret,'\0');}
    }

    /** puts a marker on star {@code sys} on every player's galaxy map */
    void mark(int sys) {
        if (net.closed) return;
        v.civView.hub.mark(net.myId, sys);
        net.send("MARK", net.myId + "\t" + sys);
    }

    /** a player's own news (orbits reached, landings) is shared with the others */
    void share(String ev) {
        if (net.closed) return;
        net.send("EV", net.host ? ev : net.playerName(net.myId) + ": " + ev);
    }

    static String fmtCode(String s) {
        return String.format(Locale.US, "%s", s);
    }

    // =========================================================== time & system sync

    void timeChanged() {
        if (net.closed) return;
        if (net.host) {
            lastHostSpeed = v.speedIdx;
            lastHostPaused = v.paused;
            lastHostAiming = v.isAiming();
            timeSeq++;
            net.broadcast("TIME", v.speedIdx + "\t" + (v.paused ? 1 : 0) + "\t" + timeSeq + "\t0\t" + (lastHostAiming ? 1 : 0), null);
        } else if (started) {
            localTimeGraceUntil = nowMs() + 2000;
            paceDay = Double.NaN;
            ranDays = 0;
            resetFrameClock();
            net.send("TIME", v.speedIdx + "\t" + (v.paused ? 1 : 0));
        }
    }

    void markSysDirty() {
        sysDirty = true;
    }

    void craftChanged(String name, boolean deleted) {
        if (net.closed || v.civ == null) return;
        if (net.host) {
            if (net.players() > 1) {
                sendSnapshots();
                nextSendAt = nowMs() + 1000;
            }
        } else if (started) {
            if (name != null) (deleted ? localCraftDeleted : localCraftTouched).add(Civ.esc(name));
            sendDiff();
            nextSendAt = nowMs() + 500;
        }
    }

    /** before a guest begins something a mod may stop: it travels by itself, so that the host can turn down just that */
    void beforeAction() {
        if (!net.host && !net.closed && started && !vsMode() && v.civ != null) sendDiff();
    }

    /** the guest began it */
    void afterAction() {
        if (!net.host && !vsMode()) stateChanged();
    }

    /** a joiner asks whoever runs the galaxy to put something on a planet map */
    void mapRequest(String what, String place, String building, double lon, double lat) {
        net.send("MAP", what + "\t" + place + "\t" + building + "\t" + lon + "\t" + lat);
    }

    /** a joiner asks whoever runs the galaxy to move a building or settlement on a planet map */
    void mapMoveRequest(String place, String building, double fromLon, double fromLat, double toLon, double toLat) {
        net.send("MAP", "move\t" + place + "\t" + building + "\t" + fromLon + "\t" + fromLat + "\t" + toLon + "\t" + toLat);
    }

    /** a player asks whoever runs the galaxy to do something with what mods add (ModOrders) */
    void order(String line) {
        if (net.closed || !started) return;
        if (!vsMode()) sendDiff(); // what they spent before this comes first
        net.send("MOD_DO", line);
    }

    /** the civilization a player gives such orders to, or null: in Versus only their own, and only before space travel */
    private Civ ordersFor(Net.Peer p) {
        if (p == null || v.civ == null || p.setupUntil != 0) return null;
        if (!vsMode()) return v.civ;
        VsGame.Profile own = vsGame == null ? null : vsGame.forPeer(p);
        if (own == null || !Homeland.on(own.civ)) return null;
        vsGame.attend(own);
        return own.civ;
    }

    private final java.util.WeakHashMap<Net.Peer, double[]> orders = new java.util.WeakHashMap<>();
    /** nobody taps faster than this */
    private boolean orderly(Net.Peer p) {
        if (p == null) return false;
        double[] left = orders.computeIfAbsent(p, k -> new double[]{40, nowMs()});
        long now = nowMs();
        left[0] = Math.min(40, left[0] + Math.max(0, now - left[1]) * 0.02);
        left[1] = now;
        if (left[0] < 1) return false;
        left[0]--;
        return true;
    }

    private void ordered(Net.Peer p, String line) {
        Civ c = ordersFor(p);
        if (c == null) {
            p.send("EV", "Not possible here");
            return;
        }
        Ages.speak(c);
        ModOrders.Answer a = ModOrders.give(v, c, line);
        Ages.speak(v.civ);
        if (!a.text.isEmpty()) p.send("EV", a.text);
        if (!a.done) return;
        if (vsMode()) {
            vsGame.tellHome(vsGame.forPeer(p));
            return;
        }
        v.civView.modChanged();
        if (a.text.isEmpty() || line.startsWith("buy\t") || line.startsWith("sell\t")) return;
        String news = p.name + ": " + a.text; // one civilization: the others hear what became of it
        v.toast(news);
        net.broadcast("EV", news, p);
    }

    /** what the host makes of such a request: why not, or null */
    String mapRequested(String body) { return vsMode() ? "Not possible here" : mapRequested(v.civ, body); }

    private String mapRequested(Civ c, String body) {
        String[] f = body.split("\t", -1);
        boolean isMove = f.length == 7 && f[0].equals("move");
        if ((!isMove && f.length != 5) || c == null || !host()) return "Not possible here";
        try {
            double lon = Double.parseDouble(f[3]), lat = Double.parseDouble(f[4]);
            int bar = f[1].indexOf('|');
            var d = f[2].matches("[a-z0-9_.-]+:[a-z0-9_./-]+") ? PlanetMap.def(f[2]) : null;
            if (d == null || d.map() == null || bar <= 0 || !Double.isFinite(lon) || !Double.isFinite(lat)) return "Not possible here";
            if (f[0].equals("upgrade")) {
                for (var p : PlanetMap.placed(c, f[1])) if (p.type.equals(f[2]) && p.lon == lon && p.lat == lat) {
                    String no = ModBuildings.upgradeBlock(c, d, p);
                    if (no == null && ModBuildings.upgrade(c, d, p) && c == v.civ) v.civView.modChanged();
                    return no;
                }
                return "It is gone";
            }
            if (vsMode() && !f[1].equals(c.modState.home.place)) return "Not possible here";
            Body b = v.bodyOf(Integer.parseInt(f[1].substring(0, bar)), f[1].substring(bar + 1));
            if (b == null) return "There is no such world";
            if (f[0].equals("demolish")) {
                PlanetMap m = PlanetMap.of(v.renderer, b);
                for (var p : PlanetMap.placed(c, f[1])) if (p.type.equals(f[2]) && p.lon == lon && p.lat == lat) {
                    String no = ModBuildings.demolish(c, d, f[1], m, p);
                    if (no == null && c == v.civ) v.civView.modChanged();
                    return no;
                }
                return "It is gone";
            }
            if (isMove) {
                double toLon = Double.parseDouble(f[5]), toLat = Double.parseDouble(f[6]);
                if (!Double.isFinite(toLon) || !Double.isFinite(toLat)) return "Not possible here";
                for (var p : PlanetMap.placed(c, f[1])) if (p.type.equals(f[2]) && p.lon == lon && p.lat == lat) {
                    String no = ModBuildings.move(c, d, f[1], v.renderer, b, p, toLon, toLat);
                    if (no == null && c == v.civ) v.civView.modChanged();
                    return no;
                }
                return "It is gone";
            }
            String no = ModBuildings.place(c, d, f[1], v.renderer, b, lon, lat);
            if (no == null && c == v.civ) v.civView.modChanged();
            return no;
        } catch (NumberFormatException bad) {
            return "Not possible here";
        }
    }

    void stateChanged() {
        if (net.closed || v.civ == null) return;
        if (net.host) {
            if (net.players() > 1) {
                sendSnapshots();
                nextSendAt = nowMs() + 1000;
            }
        } else if (started) {
            sendDiff();
            nextSendAt = nowMs() + 500;
        }
    }

    /** a hosting player's claim counts from the moment they make it: first hear who rules whom */
    void beforeNative() {
        if (net.host && vsGame != null) vsGame.shareNatives(true);
    }

    void podDropped(int sys, Body from, Body to, int payload) {
        if (net.closed || v.civ == null || from == null || to == null) return;
        String line = "pod\t" + sys + "\t" + Net.clean(from.name) + "\t" + Net.clean(to.name) + "\t" + payload + "\t" + from.x + "\t" + from.y;
        if (net.host) net.broadcast("SEV", line, null);
        else if (started) net.send("POD", line);
    }

    void onEnterSystem(int sys) {
        bodyCorr.clear();
        orbitCorr.clear();
        lastSentSysKey = "";
        simClockGap = Double.NaN;
        paceAccHost = 0;
        paceAccMy = 0;
        lastPaceAt = 0;
        resetFrameClock();
        if (net.closed) return;
        if (net.host) {
            if (sys >= 0 && net.players() > 1) {
                String payload = sys + "\t" + v.simTime + "\t1\n" + v.liveBodiesText();
                for (Net.Peer p : net.peers) {
                    if (p.alive && p.id > 0 && p.sys == sys) p.send("SYS", payload);
                }
            }
        } else if (started) {
            net.send("VIEW", String.valueOf(sys));
        }
    }

    void onSystemStored(Galaxy.StarSys st) {
        if (st == null || st.saved == null || net.closed) return;
        double simT = savedSimTime(st.saved);
        String bodyLines = savedBodyLines(st.saved);
        if (net.host) {
            if (net.players() <= 1) return;
            for (Net.Peer p : net.peers) {
                if (p.alive && p.id > 0 && p.sys == st.index) return; // a peer currently drives this system
            }
            net.broadcast("SAVED", st.index + "\t" + simT + "\n" + bodyLines, null);
        } else if (started && flies(st.index)) {
            net.send("SYS", st.index + "\t" + simT + "\t0\n" + bodyLines);
        }
    }

    boolean isPeerDriver(Net.Peer p, int sys) {
        int best = Integer.MAX_VALUE;
        for (Net.Peer o : net.peers) if (o.alive && o.id > 0 && o.sys == sys && o.id < best) best = o.id;
        return best == p.id;
    }

    static double savedSimTime(String saved) {
        if (saved == null) return 0.0d;
        int nl = saved.indexOf('\n');
        if (nl <= 0) return 0.0d;
        String[] h = saved.substring(0, nl).split("\t", -1);
        if (h.length > 1) {
            try {
                return Double.parseDouble(h[1]);
            } catch (NumberFormatException ignored) {
            }
        }
        return 0.0d;
    }

    static String savedBodyLines(String saved) {
        if (saved == null) return "";
        int nl = saved.indexOf('\n');
        return nl < 0 ? "" : saved.substring(nl + 1);
    }

    void sendInitialSystems(Net.Peer p) {
        if (v.galaxy == null) return;
        int cur = mySys();
        StringBuilder sb = new StringBuilder();
        for (Galaxy.StarSys st : v.galaxy.systems) {
            if (st.saved == null || st.index == cur) continue;
            if (sb.length() > 0) sb.append("===\n");
            sb.append(st.index).append('\t').append(savedSimTime(st.saved)).append('\n').append(savedBodyLines(st.saved));
            if (sb.charAt(sb.length() - 1) != '\n') sb.append('\n');
        }
        if (sb.length() > 0) p.send("SAVED", sb.toString());
        if (cur >= 0) p.send("SYS", cur + "\t" + v.simTime + "\t1\n" + v.liveBodiesText());
        if (v.civ != null && v.civ.homeSys >= 0 && v.civ.homeSys != cur && v.civ.homeSys < v.galaxy.systems.size()) {
            Galaxy.StarSys home = v.galaxy.systems.get(v.civ.homeSys);
            if (home.saved != null) p.send("SYS", home.index + "\t" + savedSimTime(home.saved) + "\t1\n" + savedBodyLines(home.saved));
        }
    }

    void sendSystemState() {
        if (net.closed || v.civ == null) return;
        int cur = mySys();
        if (cur < 0) {
            sysDirty = false;
            return;
        }
        if (net.host) {
            if (net.players() <= 1) return;
            boolean any = false;
            for (Net.Peer p : net.peers) if (p.alive && p.id > 0 && p.sys == cur) { any = true; break; }
            if (!any) {
                sysDirty = false;
                return;
            }
            String bodies = v.liveBodiesText();
            if (v.paused && !sysDirty && bodies.equals(lastSentSysKey)) return;
            lastSentSysKey = bodies;
            sysDirty = false;
            String payload = cur + "\t" + v.simTime + "\t0\n" + bodies;
            for (Net.Peer p : net.peers) if (p.alive && p.id > 0 && p.sys == cur) p.send("SYS", payload);
        } else if (started && flies(cur)) {
            String bodies = v.liveBodiesText();
            if (v.paused && !sysDirty && bodies.equals(lastSentSysKey)) return;
            lastSentSysKey = bodies;
            sysDirty = false;
            net.send("SYS", cur + "\t" + v.simTime + "\t0\n" + bodies);
        }
    }

    void receiveSaved(String body) {
        if (body == null || body.length() == 0) return;
        for (String block : body.split("===\n")) {
            int nl = block.indexOf('\n');
            if (nl <= 0) continue;
            String[] h = block.substring(0, nl).split("\t", -1);
            String lines = block.substring(nl + 1);
            try {
                int sysIdx = Integer.parseInt(h[0].trim());
                double simT = Double.parseDouble(h[1].trim());
                if (!started) {
                    pendingSaved.put(sysIdx, simT + "\n" + lines);
                } else if (v.galaxy != null && sysIdx >= 0 && sysIdx < v.galaxy.systems.size() && sysIdx != mySys()) {
                    Galaxy.StarSys st = v.galaxy.systems.get(sysIdx);
                    st.saved = v.wrapSavedSystem(st, simT, lines);
                    v.summarize(st);
                }
            } catch (RuntimeException ignored) {
            }
        }
    }

    void receiveSys(String body) {
        int nl = body.indexOf('\n');
        if (nl <= 0) return;
        String[] h = body.substring(0, nl).split("\t", -1);
        String bodyLines = body.substring(nl + 1);
        try {
            int sysIdx = Integer.parseInt(h[0].trim());
            double simT = Double.parseDouble(h[1].trim());
            boolean initial = h.length > 2 && "1".equals(h[2].trim());
            if (!started) {
                pendingSys.put(sysIdx, simT + "\n" + bodyLines);
            } else {
                applySystemBodies(sysIdx, simT, initial, bodyLines);
            }
        } catch (RuntimeException ignored) {
        }
    }

    void applyPendingSaved() {
        if (v.galaxy == null || pendingSaved.isEmpty()) return;
        for (Map.Entry<Integer, String> e : pendingSaved.entrySet()) {
            int sysIdx = e.getKey();
            if (sysIdx < 0 || sysIdx >= v.galaxy.systems.size()) continue;
            String val = e.getValue();
            int nl = val.indexOf('\n');
            if (nl <= 0) continue;
            try {
                double simT = Double.parseDouble(val.substring(0, nl));
                String lines = val.substring(nl + 1);
                Galaxy.StarSys st = v.galaxy.systems.get(sysIdx);
                st.saved = v.wrapSavedSystem(st, simT, lines);
                v.summarize(st);
            } catch (RuntimeException ignored) {
            }
        }
        pendingSaved.clear();
    }

    void applyPendingSys(int homeSysIdx) {
        if (v.galaxy == null || pendingSys.isEmpty()) return;
        for (Map.Entry<Integer, String> e : pendingSys.entrySet()) {
            int sysIdx = e.getKey();
            if (sysIdx < 0 || sysIdx >= v.galaxy.systems.size()) continue;
            String val = e.getValue();
            int nl = val.indexOf('\n');
            if (nl <= 0) continue;
            try {
                double simT = Double.parseDouble(val.substring(0, nl));
                String lines = val.substring(nl + 1);
                if (sysIdx == homeSysIdx) {
                    reconcileLiveBodies(simT, true, lines);
                } else {
                    Galaxy.StarSys st = v.galaxy.systems.get(sysIdx);
                    st.saved = v.wrapSavedSystem(st, simT, lines);
                    v.summarize(st);
                }
            } catch (RuntimeException ignored) {
            }
        }
        pendingSys.clear();
    }

    void applySystemBodies(int sysIdx, double srcSimTime, boolean initial, String bodyLines) {
        if (v.galaxy == null || sysIdx < 0 || sysIdx >= v.galaxy.systems.size()) return;
        if (sysIdx != mySys()) {
            Galaxy.StarSys st = v.galaxy.systems.get(sysIdx);
            st.saved = v.wrapSavedSystem(st, srcSimTime, bodyLines);
            v.summarize(st);
            return;
        }
        if (net.host) return;
        reconcileLiveBodies(srcSimTime, initial, bodyLines);
    }

    static void extrapolateBodies(ArrayList<Body> list, double dt) {
        int n = list.size();
        if (n == 0 || Math.abs(dt) <= 1e-6) return;
        double[] x = new double[n], y = new double[n], vx = new double[n], vy = new double[n];
        double[] ax = new double[n], ay = new double[n], m = new double[n];
        boolean[] active = new boolean[n], deb = new boolean[n];
        for (int i = 0; i < n; i++) {
            Body b = list.get(i);
            x[i] = b.x;
            y[i] = b.y;
            vx[i] = b.vx;
            vy[i] = b.vy;
            m[i] = b.m;
            active[i] = b.eater == null;
            deb[i] = b.debris;
        }
        double minStep2 = 4.0e-4;
        for (int i = 0; i < n; i++) {
            if (!active[i]) continue;
            for (int j = i + 1; j < n; j++) {
                if (!active[j] || (deb[i] && deb[j])) continue;
                double dx = x[j] - x[i], dy = y[j] - y[i];
                double d2 = dx * dx + dy * dy + SimView.EPS2;
                double d = Math.sqrt(d2);
                double inv = SimView.G / (d2 * d);
                ax[i] += m[j] * dx * inv;
                ay[i] += m[j] * dy * inv;
                ax[j] -= m[i] * dx * inv;
                ay[j] -= m[i] * dy * inv;
                double step2 = (4.0e-4 * d2 * d) / (SimView.G * Math.max(1e-9, m[i] + m[j]));
                if (step2 < minStep2) minStep2 = step2;
            }
        }
        double stepSz = Math.max(0.002, Math.min(0.008, Math.sqrt(minStep2)));
        int steps = Math.max(1, Math.min(256, (int) Math.ceil(Math.abs(dt) / stepSz)));
        double h = dt / steps;
        for (int s = 0; s < steps; s++) {
            for (int i = 0; i < n; i++) {
                vx[i] += 0.5 * h * ax[i];
                vy[i] += 0.5 * h * ay[i];
                x[i] += vx[i] * h;
                y[i] += vy[i] * h;
                ax[i] = 0;
                ay[i] = 0;
            }
            for (int i = 0; i < n; i++) {
                if (!active[i]) continue;
                for (int j = i + 1; j < n; j++) {
                    if (!active[j] || (deb[i] && deb[j])) continue;
                    double dx = x[j] - x[i], dy = y[j] - y[i];
                    double d2 = dx * dx + dy * dy + SimView.EPS2;
                    double inv = SimView.G / (d2 * Math.sqrt(d2));
                    ax[i] += m[j] * dx * inv;
                    ay[i] += m[j] * dy * inv;
                    ax[j] -= m[i] * dx * inv;
                    ay[j] -= m[i] * dy * inv;
                }
            }
            for (int i = 0; i < n; i++) {
                vx[i] += 0.5 * h * ax[i];
                vy[i] += 0.5 * h * ay[i];
            }
        }
        for (int i = 0; i < n; i++) {
            Body b = list.get(i);
            b.x = x[i];
            b.y = y[i];
            b.vx = vx[i];
            b.vy = vy[i];
        }
    }

    static double wrapPi(double a) {
        while (a > Math.PI) a -= 2.0 * Math.PI;
        while (a < -Math.PI) a += 2.0 * Math.PI;
        return a;
    }

    static Body findParent(ArrayList<Body> list, Body b) {
        if (b == null || !b.moon) return null;
        Body best = null;
        double bestPull = 0;
        for (int i = 0; i < list.size(); i++) {
            Body p = list.get(i);
            if (p == b || !p.alive || p.eater != null || p.craft != 0 || p.moon || p.debris || p.star) continue;
            if (p.m <= b.m * 2.0) continue;
            double dx = p.x - b.x, dy = p.y - b.y;
            double dist2 = dx * dx + dy * dy;
            if (dist2 > 3600.0) continue;
            double pull = p.m / (dist2 + SimView.EPS2);
            if (pull > bestPull) {
                bestPull = pull;
                best = p;
            }
        }
        return best;
    }

    boolean reconcileMatchedBody(Body src, Body dst, boolean hardSync, boolean initial, Body refStar,
            ArrayList<Body> srcBodies, HashMap<Body, Body> srcToDst) {
        boolean lookChanged = dst.color != src.color || dst.ptype != src.ptype || dst.stype != src.stype
                || dst.rings != src.rings || dst.magnetar != src.magnetar || dst.surf != src.surf
                || dst.star != src.star || dst.blackHole != src.blackHole;
        boolean radChanged = lookChanged || dst.m != src.m || dst.k != src.k || dst.debris != src.debris || dst.moon != src.moon;
        dst.m = src.m;
        dst.color = src.color;
        dst.star = src.star;
        dst.moon = src.moon;
        dst.debris = src.debris;
        dst.rings = src.rings;
        dst.accretes = src.accretes;
        dst.magnetar = src.magnetar;
        dst.ptype = src.ptype;
        dst.stype = src.stype;
        dst.k = src.k;
        dst.seed = src.seed;
        dst.impactor = src.impactor;
        dst.surf = src.surf;
        if (src.comp != null) dst.comp = src.comp;
        dst.flare = Math.max(dst.flare, src.flare);
        dst.feed = Math.max(dst.feed, src.feed);
        if (lookChanged) dst.look = null;
        if (radChanged) {
            dst.updateRadius();
            dst.event = null;
        }

        if (dst.moon) {
            Body srcParent = findParent(srcBodies, src);
            Body dstParent = srcParent != null ? srcToDst.get(srcParent) : null;
            if (dstParent != null && dstParent.alive) {
                double srx = src.x - srcParent.x, sry = src.y - srcParent.y;
                double srvx = src.vx - srcParent.vx, srvy = src.vy - srcParent.vy;
                double drx = dst.x - dstParent.x, dry = dst.y - dstParent.y;
                double drvx = dst.vx - dstParent.vx, drvy = dst.vy - dstParent.vy;
                double sr = Math.hypot(srx, sry), dr = Math.hypot(drx, dry);
                if (sr > 0.1 && dr > 0.1) {
                    double dAng = wrapPi(Math.atan2(sry, srx) - Math.atan2(dry, drx));
                    double dRad = sr - dr;
                    double srcVr = (srvx * srx + srvy * sry) / sr;
                    double srcVt = (-srvx * sry + srvy * srx) / sr;
                    double dstVr = (drvx * drx + drvy * dry) / dr;
                    double dstVt = (-drvx * dry + drvy * drx) / dr;
                    double dVr = srcVr - dstVr, dVt = srcVt - dstVt;
                    double velErr = Math.hypot(dVr, dVt);
                    double sv = Math.max(0.05, Math.hypot(srvx, srvy));
                    if (hardSync || Math.abs(dAng) > 0.65 || Math.abs(dRad) > 0.25 * sr || velErr > 0.35 * sv) {
                        dst.x = dstParent.x + srx;
                        dst.y = dstParent.y + sry;
                        dst.vx = dstParent.vx + srvx;
                        dst.vy = dstParent.vy + srvy;
                        orbitCorr.remove(dst);
                        bodyCorr.remove(dst);
                        if (initial) dst.clearTrail();
                    } else if (Math.abs(dAng) < 0.006 && Math.abs(dRad) < 0.004 * sr && velErr < 0.01 * sv) {
                        orbitCorr.remove(dst);
                        bodyCorr.remove(dst);
                    } else {
                        bodyCorr.remove(dst);
                        orbitCorr.put(dst, new OrbitCorr(dstParent, dAng, dRad, dVr, dVt));
                    }
                    return radChanged;
                }
            }
        }

        orbitCorr.remove(dst);
        double ex = src.x - dst.x, ey = src.y - dst.y;
        double err = Math.hypot(ex, ey);
        double refR = refStar != null ? Math.max(20.0, Math.hypot(src.x - refStar.x, src.y - refStar.y)) : 50.0;
        double verr = Math.hypot(src.vx - dst.vx, src.vy - dst.vy);
        double vMag = Math.max(0.1, Math.hypot(src.vx, src.vy));
        if (hardSync || err > Math.max(8.0 * Math.max(1.0, dst.r), 0.25 * refR)) {
            dst.x = src.x;
            dst.y = src.y;
            dst.vx = src.vx;
            dst.vy = src.vy;
            bodyCorr.remove(dst);
            if (initial) dst.clearTrail();
        } else if (err < Math.max(0.02, 0.004 * refR) && verr < 0.02 * vMag) {
            bodyCorr.remove(dst);
        } else {
            if (err > 1e-4) bodyCorr.put(dst, new double[]{ex, ey});
            else bodyCorr.remove(dst);
            if (verr > 0.02 * vMag) {
                double va = verr > 0.25 * vMag ? 0.45 : 0.08;
                dst.vx += (src.vx - dst.vx) * va;
                dst.vy += (src.vy - dst.vy) * va;
            }
        }
        return radChanged;
    }

    void reconcileLiveBodies(double srcSimTime, boolean initial, String bodyLines) {
        ArrayList<Body> srcBodies = new ArrayList<>();
        for (String line : bodyLines.split("\n")) {
            if (line.length() == 0) continue;
            Body b = SimView.parseBodyLine(line);
            if (b != null) srcBodies.add(b);
        }
        if (srcBodies.isEmpty()) return;

        boolean hardSync = initial || v.paused;
        if (!hardSync) {
            double dt = v.simTime - srcSimTime;
            simClockGap = Double.isNaN(simClockGap) ? dt : simClockGap * 0.70 + dt * 0.30;
            double ratePerSec = simRatePerSec();
            if (Math.abs(dt) <= Math.max(0.25, 1.5 * ratePerSec)) {
                extrapolateBodies(srcBodies, dt);
            } else {
                hardSync = true;
                v.simTime = srcSimTime;
                simClockGap = 0;
            }
        } else {
            v.simTime = srcSimTime;
            simClockGap = Double.NaN;
        }

        ArrayList<Body> dstNatural = new ArrayList<>();
        for (Body b : v.bodies) {
            if (b.craft == 0 && b.alive) dstNatural.add(b);
        }
        boolean[] usedDst = new boolean[dstNatural.size()];
        Body[] matchedDst = new Body[srcBodies.size()];

        // Pass 1: exact match by name and seed
        for (int si = 0; si < srcBodies.size(); si++) {
            Body src = srcBodies.get(si);
            for (int di = 0; di < dstNatural.size(); di++) {
                if (usedDst[di]) continue;
                Body dst = dstNatural.get(di);
                if (dst.seed == src.seed && same(dst.name, src.name)) {
                    usedDst[di] = true;
                    matchedDst[si] = dst;
                    break;
                }
            }
        }
        // Pass 2: non-debris match by name
        for (int si = 0; si < srcBodies.size(); si++) {
            if (matchedDst[si] != null) continue;
            Body src = srcBodies.get(si);
            if (src.debris) continue;
            for (int di = 0; di < dstNatural.size(); di++) {
                if (usedDst[di]) continue;
                Body dst = dstNatural.get(di);
                if (!dst.debris && same(dst.name, src.name)) {
                    usedDst[di] = true;
                    matchedDst[si] = dst;
                    break;
                }
            }
        }
        // Pass 3: remaining debris match nearest with same name and ptype
        for (int si = 0; si < srcBodies.size(); si++) {
            if (matchedDst[si] != null) continue;
            Body src = srcBodies.get(si);
            if (!src.debris) continue;
            int bestIdx = -1;
            double bestD = Double.MAX_VALUE;
            for (int di = 0; di < dstNatural.size(); di++) {
                if (usedDst[di]) continue;
                Body dst = dstNatural.get(di);
                if (dst.debris && dst.ptype == src.ptype && same(dst.name, src.name)) {
                    double d = Math.hypot(dst.x - src.x, dst.y - src.y);
                    if (d < bestD) {
                        bestD = d;
                        bestIdx = di;
                    }
                }
            }
            if (bestIdx >= 0) {
                usedDst[bestIdx] = true;
                matchedDst[si] = dstNatural.get(bestIdx);
            }
        }

        Body refStar = null;
        for (Body b : srcBodies) {
            if (b.star && (refStar == null || b.m > refStar.m)) refStar = b;
        }

        HashMap<Body, Body> srcToDst = new HashMap<>(srcBodies.size() * 2);
        for (int si = 0; si < srcBodies.size(); si++) {
            Body src = srcBodies.get(si);
            Body dst = matchedDst[si];
            srcToDst.put(src, dst != null ? dst : src);
        }

        boolean structuralChange = initial;
        for (int pass = 0; pass < 2; pass++) {
            boolean wantMoon = pass == 1;
            for (int si = 0; si < srcBodies.size(); si++) {
                Body src = srcBodies.get(si);
                if (src.moon != wantMoon) continue;
                Body dst = matchedDst[si];
                if (dst == null) {
                    v.bodies.add(src);
                    structuralChange = true;
                    continue;
                }
                if (reconcileMatchedBody(src, dst, hardSync, initial, refStar, srcBodies, srcToDst)) {
                    structuralChange = true;
                }
            }
        }

        for (int di = 0; di < dstNatural.size(); di++) {
            if (!usedDst[di]) {
                Body gone = dstNatural.get(di);
                bodyCorr.remove(gone);
                orbitCorr.remove(gone);
                int idx = v.bodies.indexOf(gone);
                if (idx >= 0) v.removeBody(idx);
                structuralChange = true;
            }
        }
        if (structuralChange) v.civView.computeHill();
    }

    void smoothBodies() {
        if ((bodyCorr.isEmpty() && orbitCorr.isEmpty()) || v.paused) return;
        if (!bodyCorr.isEmpty()) {
            final double bf = Math.min(0.28, 0.07 * smoothFrameScale);
            java.util.Iterator<Map.Entry<Body, double[]>> it = bodyCorr.entrySet().iterator();
            while (it.hasNext()) {
                Map.Entry<Body, double[]> e = it.next();
                Body b = e.getKey();
                if (!b.alive) {
                    it.remove();
                    continue;
                }
                double[] c = e.getValue();
                double dx = c[0] * bf, dy = c[1] * bf;
                b.x += dx;
                b.y += dy;
                if (!b.moon && !b.star && !b.debris && b.craft == 0) {
                    for (int i = 0; i < v.bodies.size(); i++) {
                        Body m = v.bodies.get(i);
                        if (m.alive && m.moon && findParent(v.bodies, m) == b) {
                            m.x += dx;
                            m.y += dy;
                        }
                    }
                }
                c[0] -= dx;
                c[1] -= dy;
                if (Math.hypot(c[0], c[1]) < 1e-4) it.remove();
            }
        }
        if (!orbitCorr.isEmpty()) {
            final double f = Math.min(0.45, 0.16 * smoothFrameScale);
            java.util.Iterator<Map.Entry<Body, OrbitCorr>> oit = orbitCorr.entrySet().iterator();
            while (oit.hasNext()) {
                Map.Entry<Body, OrbitCorr> e = oit.next();
                Body b = e.getKey();
                OrbitCorr oc = e.getValue();
                Body p = oc.parent;
                if (!b.alive || p == null || !p.alive) {
                    oit.remove();
                    continue;
                }
                double rx = b.x - p.x, ry = b.y - p.y;
                double r = Math.hypot(rx, ry);
                if (r < 1e-4) {
                    oit.remove();
                    continue;
                }
                double rvx = b.vx - p.vx, rvy = b.vy - p.vy;
                double stepAng = oc.dAng * f, stepRad = oc.dRad * f, stepVr = oc.dVr * f, stepVt = oc.dVt * f;
                double ca = Math.cos(stepAng), sa = Math.sin(stepAng);
                double nrx = rx * ca - ry * sa, nry = rx * sa + ry * ca;
                double nrvx = rvx * ca - rvy * sa, nrvy = rvx * sa + rvy * ca;
                double nr = Math.max(p.r + b.r + 0.25, r + stepRad);
                double ux = nrx / r, uy = nry / r;
                nrx = ux * nr;
                nry = uy * nr;
                nrvx += ux * stepVr - uy * stepVt;
                nrvy += uy * stepVr + ux * stepVt;
                b.x = p.x + nrx;
                b.y = p.y + nry;
                b.vx = p.vx + nrvx;
                b.vy = p.vy + nrvy;
                oc.dAng -= stepAng;
                oc.dRad -= stepRad;
                oc.dVr -= stepVr;
                oc.dVt -= stepVt;
                if (Math.abs(oc.dAng) < 1e-4 && Math.abs(oc.dRad) < 1e-4 && Math.hypot(oc.dVr, oc.dVt) < 1e-4) {
                    oit.remove();
                }
            }
        }
    }
}
