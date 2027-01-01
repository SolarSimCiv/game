package net.notaglitch.SolarSim;

import android.content.Context;
import android.content.SharedPreferences;
import net.notaglitch.SolarSim.mods.JvmArchiveReader;
import net.notaglitch.SolarSim.mods.JvmModBackend;
import net.notaglitch.SolarSim.mods.ModContainer;
import net.notaglitch.SolarSim.mods.ModManager;
import net.notaglitch.SolarSim.mods.SimulationHost;
import net.notaglitch.solarsim.api.ModPlatform;
import net.notaglitch.solarsim.api.server.ModHttpClient;
import net.notaglitch.solarsim.api.server.PlayerHandle;
import net.notaglitch.solarsim.api.server.ServerHandle;
import net.notaglitch.solarsim.api.sim.GalaxyHandle;

import java.util.List;
import java.util.concurrent.ConcurrentLinkedQueue;

/**
 * The relay's own game: a co-op host with no screen and no player of its own. It runs the same host code as a phone
 * that hosts (SimView + Coop), so the economy, research, events and craft all behave the same; players join it
 * through the relay and take configurable seats 1 to 256. It keeps one galaxy, saved in its data folder, and the same room code
 * across restarts, and the game pauses while nobody is connected.
 */
public final class DedicatedHost {
    public static final class Options {
        public String relay = "127.0.0.1:47620"; // the relay it hosts through (normally the one it runs beside)
        public String name;                      // galaxy name for a new galaxy, and the name in the server list
        public String password = "";
        public boolean listed = true;            // false = private: never in the server list, join with the code
        public boolean newGalaxy;                // start a new galaxy even if one is saved
        public long seed;                        // 0 = random
        public String gameMode = "vs";
        public boolean offlineRegistration = true;
        public boolean accountRequired = true; // dedicated servers default to NAG-authenticated online mode           // VS. by default; each player owns their species and colonies
        public int maxPlayers = 256;              // server capacity, distinct from four-player hosted co-op
        public boolean pauseWhenEmpty = false;
        public int speedIndex = 3;
        public int autosaveSeconds = 300;
        public int galaxyShape = 0, galaxyStars = 330, galaxyHabitable = 50;
        public int galaxyHyperlanes = 1, galaxyHazards = 30;
        public boolean galaxyReveal = false, galaxyRivals = true, galaxyNatives = true;
        /** a mod's game mode, "none" for the usual game, or empty: the ages of an installed mod that begins before space travel */
        public String galaxyScenario = "";
        public String galaxyWorldGen = "";
        public boolean fogOfWar = false;
        public boolean modsEnabled = true;
        public boolean modsPushClientMods = true;
        public int modsMaxPushMb = 32;
        public String modsDir = "";
        public String modDevDir = "";
        public String modsAllowedHttpHosts = "";
        public String modsTrustedMods = "";
        public ServerModPolicy modsPolicy = new ServerModPolicy();
        /** Only public read-only snapshots; never authenticated map sessions. */
        public java.util.function.Supplier<byte[]> publicMapSupplier;
    }

    static final long TICK_NS = 1_000_000_000L / 60;
    static final long AUTOSAVE_MS = 5 * 60_000L;

    /** Not a possible account name, so no player can pass for it. */
    static final String SERVER_NAME = "[Server]";

    final Options opt;
    final ConcurrentLinkedQueue<Runnable> posted = new ConcurrentLinkedQueue<>();
    SimView sim;
    volatile Net net;
    private volatile boolean running;
    private volatile Thread loop;
    private volatile String status = "Stopped";
    private boolean pausedForEmpty;
    private long lastSave;
    private ServerOperators serverOperators;
    private ServerChatHistory chatHistory;
    /** All private conversations belong to this server, never the public website. */
    private PrivateMessageStore privateMessages;
    /** Temporary idle-only scene routing for unattended due launch orders. */
    private int launchReturnSystem = -1, launchRemoteOrder = -1;
    private long launchRoutedFrame, lastLaunchRouteFrame;
    /** Per NAG identity; all accesses on the host game thread. */
    private final java.util.HashMap<String,Long> lastWebsiteChatAt = new java.util.HashMap<>();
    /** co-op only: token -> name of the signed-in players who have joined this galaxy; game thread only */
    private final java.util.TreeMap<String,String> coopMembers = new java.util.TreeMap<>();
    private long membersCheckedAt;
    /** Co-op operator map & Fog of War state synced to connected peers. */
    private final java.util.IdentityHashMap<Net.Peer,String> operatorMapSent =
        new java.util.IdentityHashMap<>();
    private final java.util.IdentityHashMap<Net.Peer,String> coopFogSent =
        new java.util.IdentityHashMap<>();
    private long operatorMapSentAt;
    private volatile long startedAt;

    public DedicatedHost(Options opt) {
        this.opt = opt;
    }

    /** builds the game and starts hosting it; returns once the first tick has run */
    public synchronized void start() throws Exception {
        if (running) return;
        System.setProperty("java.awt.headless", "true");
        System.setProperty("solarsim.silent", "true");
        final Exception[] err = new Exception[1];
        final java.util.concurrent.CountDownLatch ready = new java.util.concurrent.CountDownLatch(1);
        running = true;
        loop = new Thread(() -> {
            try {
                open();
            } catch (Exception e) {
                err[0] = e;
                running = false;
            }
            ready.countDown();
            if (err[0] == null) run(); // even when it was stopped at once: leaving saves the galaxy
        }, "dedicated-host");
        loop.setDaemon(true);
        loop.start();
        ready.await();
        if (err[0] != null) throw err[0];
    }

    /** on the game thread: load or create the galaxy, then host it */
    private void open() throws java.io.IOException {
        sim = new SimView(new Context());
        sim.poster = posted::add;
        sim.setHost(new SimView.Host() {
            public void editText(String a, String b, SimView.TextCallback c) {
            }

            public void editNumber(String a, String b, SimView.TextCallback c) {
            }

            public void netLock(boolean on) {
            }

            public void quit() {
            }
        });
        sim.desktopSetSize(1280, 720);
        SharedPreferences p = sim.prefs();
        int slot = p.getInt("server.slot", -1);
        sim.refreshSlots();
        if (!opt.newGalaxy && slot >= 0 && sim.slotById(slot) != null) {
            sim.loadSlot(slot);
            // never a new galaxy in its place
            if (sim.modsMissingFor != null) throw new java.io.IOException(("The galaxy " + sim.modsMissingFor).trim() + " needs its mods: " + String.join("; ", sim.modsMissing));
        }
        net.notaglitch.solarsim.api.registry.GameModeDef mode = null;
        boolean fresh = false;
        String asked = opt.galaxyScenario.trim();
        boolean auto = asked.isEmpty();
        boolean create = sim.civ == null || sim.galaxy == null;
        // a Versus galaxy that nobody has joined can still take on a mode: the mod is often added after the server first ran
        boolean unused = !create && "vs".equals(opt.gameMode) && sim.civ.modState.gameMode.isEmpty()
                && p.getString("vs." + sim.currentSlot + ".players", "").isEmpty();
        if ((create || unused) && !asked.equals("none")) {
            if (!auto) {
                mode = opt.modsEnabled ? GameModes.find(modArchives(), asked) : null;
                if (mode == null) throw new java.io.IOException("No mod on this server has the game mode " + asked);
            } else if (opt.modsEnabled) {
                var aged = GameModes.withAges(modArchives(), opt.modsPolicy.blocked);
                if (!aged.isEmpty()) mode = aged.get(0);
                if (aged.size() > 1) SolarSimLog.log("Server", "WARN", "More than one mod begins before space travel. Set galaxy.scenario to choose: "
                        + String.join(", ", aged.stream().map(d -> d.id().toString()).toList()));
            }
        }
        if (create) {
            fresh = true;
            sim.screen = 1; // from the title: a civilisation galaxy, not a sandbox
            sim.openCreate();
            if (opt.name != null && opt.name.trim().length() > 0) sim.cName = opt.name.trim();
            if (opt.seed != 0) sim.cSeed = opt.seed;
            sim.cType = opt.galaxyShape;
            sim.cStars = opt.galaxyStars;
            sim.cHab = opt.galaxyHabitable;
            sim.cLanes = opt.galaxyHyperlanes;
            sim.cHaz = opt.galaxyHazards / 10;
            sim.cReveal = opt.galaxyReveal;
            sim.cRivals = opt.galaxyRivals;
            sim.cNatives = opt.galaxyNatives;
            sim.cWorldGen = opt.galaxyWorldGen.trim();
            if (mode != null) GameModes.setup(sim, mode);
            if (!sim.cWorldGen.isEmpty()) {
                var made = opt.modsEnabled ? WorldGen.find(modArchives(), sim.cWorldGen) : null;
                if (made == null) throw new java.io.IOException("No mod on this server has the world generation " + sim.cWorldGen);
                sim.cWorldGens = java.util.List.of(made);
            }
            sim.cDirty = true;
            sim.createGalaxy();
            p.edit().putInt("server.slot", sim.currentSlot).putString("server.code", "")
                    .putString("server.coopMembers", "{}").apply();
        }
        if (sim.civ == null || sim.galaxy == null) throw new java.io.IOException("Couldn't create the server's galaxy");
        ServerGalaxyFiles.importEdits(sim); // import offline edits on restart
        java.nio.file.Path data=java.nio.file.Path.of(
            System.getProperty("solarsim.data.dir","solarsim-server-data"));
        serverOperators=new ServerOperators(data);
        chatHistory=new ServerChatHistory(data.resolve("chat-history.jsonl"));
        privateMessages=new PrivateMessageStore(data.resolve("private-conversations.json"));
        initServerMods(data);
        if (fresh) {
            WorldGen coded = WorldGen.coded(sim.galaxy); // the mods run only now: their code has its say, and people start there instead
            if (coded != sim.galaxy.recipe) {
                int first = sim.currentSlot;
                sim.cPreview = sim.galaxy.remade(coded);
                sim.cDirty = false;
                sim.createGalaxy();
                sim.deleteSlot(first);
                p.edit().putInt("server.slot", sim.currentSlot).apply();
            }
        }
        if (mode != null && auto && (GameModes.registry() == null || !GameModes.registry().gameModes().contains(mode.id()))) {
            SolarSimLog.log("Server", "WARN", "The mod with the game mode " + mode.id() + " couldn't start, so this galaxy begins in space");
            mode = null; // nobody asked for it by name: the server runs without
        }
        if (mode != null) {
            if (GameModes.registry() == null || !GameModes.registry().gameModes().contains(mode.id())) {
                if (create) p.edit().putInt("server.slot", -1).apply(); // don't come back to a galaxy that never got its mode
                throw new java.io.IOException("The mod with the game mode " + mode.id() + " couldn't start");
            }
            GameModes.begin(sim.civ, sim.galaxy, mode);
            sim.saveGame(); // it was first saved without its mode
            SolarSimLog.log("Server", "INFO", "This galaxy's game mode is " + mode.name() + " (" + mode.id() + ")"
                    + (auto ? ". To begin in space instead, set galaxy.scenario to none and start a new galaxy" : ""));
        } else if (!create && !asked.equals("none") && opt.modsEnabled && sim.civ.modState.gameMode.isEmpty()
                && !GameModes.withAges(modArchives(), opt.modsPolicy.blocked).isEmpty()) {
            SolarSimLog.log("Server", "INFO", "An installed mod begins before space travel, but people already play in this galaxy. Its ages need a new galaxy");
        }
        // the galaxy was opened before its mods. In Versus it is nobody's civilization, only the place where the players' are
        if ("vs".equals(opt.gameMode)) SimHooks.commons(sim, sim.civ);
        else sim.modsLoaded(fresh);
        if (PlayerHooks.on instanceof ModPlayers mods) mods.starting();
        loadCoopMembers();
        sim.speedIdx = opt.speedIndex;
        sim.paused = false;
        Net.relayAddr = opt.relay;
        Net.HostOptions o = new Net.HostOptions();
        o.dedicated = true;
        o.mode = opt.gameMode;
        o.accountRequired = opt.accountRequired;
        // An offline local-account password is mandatory for dedicated offline mode.
        // Ordinary peer-hosted games do not use this dedicated-server registry.
        if(!opt.accountRequired && opt.offlineRegistration)
            o.offlineAuthenticator=new OfflineAccounts(data);
        o.operatorCommands=this::playerOperatorCommand;
        o.territoryOperator=serverOperators::isOperator;
        o.territoryFogEnabled=opt.fogOfWar;
        o.maxPlayers = opt.maxPlayers;
        o.lan = false;
        o.listed = opt.listed;
        o.password = opt.password == null ? "" : opt.password;
        o.relayCode = p.getString("server.code", "");
        o.publicMapSupplier = opt.publicMapSupplier;
        net = Net.startHost("Server", opt.name != null && !opt.name.isBlank() ? opt.name : sim.galaxy.name, o);
        sim.coop = new Coop(sim, net);
        sim.coop.share.push = opt.modsPushClientMods;
        sim.coop.share.maxBytes = (long) opt.modsMaxPushMb << 20;
        sim.coop.share.packetsPerSecond = opt.modsPolicy.packetsPerSecond;
        sim.coop.share.bytesPerSecond = opt.modsPolicy.packetKbPerSecond * 1024.0;
        sim.coop.acceptedChat = this::recordAcceptedChat;
        sim.coop.privateMessageHandler = (peer,content,mutate) -> {
            if (privateMessages == null || peer == null || !peer.nagAuthenticated ||
                !VsGame.validToken(peer.token)) return "{\"error\":\"Not a Glitch authentication required\"}";
            java.util.Map<String,String> members=privateMessageMembers();
            if (!members.containsKey(peer.token))
                return "{\"error\":\"Join the galaxy with Not a Glitch first\"}";
            try {
                org.json.JSONObject response;
                if (mutate) {
                    org.json.JSONObject request=new org.json.JSONObject(content);
                    if ("send".equals(request.optString("action")) && PlayerHooks.on instanceof ModPlayers mods
                            && ChatChannels.clean(request.optString("text"))!=null) {
                        StringBuilder why=new StringBuilder();
                        String text=mods.privateMessage(peer,privateMessages.others(peer.token,request.optString("id"),members),request.optString("text"),why);
                        if(text==null)return new org.json.JSONObject().put("error",why.length()==0?"Invalid message":why.toString()).toString();
                        request.put("text",text);
                    }
                    response=privateMessages.mutate(peer.token,peer.name,request,members);
                }
                else if (content == null || content.isBlank()) response=privateMessages.list(peer.token,members);
                else if (content.matches("[0-9a-f-]{36}"))
                    response=privateMessages.read(peer.token,content,members);
                else response=new org.json.JSONObject().put("error","Invalid conversation ID");
                return response.toString();
            } catch(RuntimeException invalid) {
                return "{\"error\":\"Invalid conversation request\"}";
            }
        };
        sim.civ.craftTag = "";
        lastSave = System.currentTimeMillis();
        status = "Waiting for the relay";
        startedAt = System.currentTimeMillis();
        tickOnce();
    }

    private void run() {
        long next = System.nanoTime();
        String savedCode = sim.prefs().getString("server.code", "");
        try {
            while (running) {
                tickOnce();
                Net n = net;
                if (n != null && n.relayCode != null && !n.relayCode.equals(savedCode)) {
                    savedCode = n.relayCode;
                    sim.prefs().edit().putString("server.code", savedCode).apply();
                }
                if (System.currentTimeMillis() - lastSave > opt.autosaveSeconds * 1000L)
                    SolarSimLog.log("Server", "INFO", save() ? "Autosaved the galaxy" : "Autosave failed");
                next += TICK_NS;
                long wait = next - System.nanoTime();
                if (wait > 0) Thread.sleep(wait / 1_000_000L, (int) (wait % 1_000_000L));
                else if (wait < -TICK_NS * 30) next = System.nanoTime(); // fell far behind: don't try to catch up
            }
        } catch (InterruptedException ignored) {
        } finally {
            try { if (launchReturnSystem >= 0) restoreOriginalLaunchScene(); }
            catch (RuntimeException failure) {
                System.err.println("[scheduled-launch] Shutdown scene restore failed: " + failure);
            }
            if (sim.coop != null) PlayerHooks.on.closing(sim.coop); // before the save, so that mods can still write to it
            save();
            ModManager mods = ModManager.get();
            if (mods != null) mods.deactivateWorldMods(); // lets go of their files: a server can be stopped, changed and started again
            Net n = net;
            if (n != null) n.close();
            status = "Stopped";
        }
    }

    /** one game tick: what the joiners sent, then the simulation (the same steps as an XR host) */
    void tickOnce() {
        Runnable r;
        while ((r = posted.poll()) != null) r.run();
        Net n = net;
        int people = n == null ? 0 : n.players();
        if (people > 0 && System.currentTimeMillis() - membersCheckedAt > 1000L) {
            membersCheckedAt = System.currentTimeMillis();
            rememberCoopMembers();
        }
        if (opt.pauseWhenEmpty && people == 0 && !sim.paused) { // nobody to play for: hold the galaxy still
            sim.paused = true;
            pausedForEmpty = true;
        } else if ((!opt.pauseWhenEmpty || people > 0) && pausedForEmpty) {
            sim.paused = false;
            pausedForEmpty = false;
        }
        int kind = sim.tickSimulation();
        if (sim.coop != null && sim.coop.vsGame != null && sim.civ != null) {
            sim.coop.vsGame.tickVsRecon(sim.civ.day, sim.coop.vsGame.reconRng);
        }
        shareCoopOperatorMap(false);
        routeIdleLaunchOrders(n == null ? 0 : n.players());
        if (kind == SimView.FRAME_SYSTEM && sim.civView != null && sim.civActive()) sim.civView.updateShuttles();
        if (n != null) status = n.closed ? "Closed" : isHosted() ? "Running" : n.relayStatus.length() > 0 ? n.relayStatus : "Waiting for the relay";
    }

    /** Live-toggle Fog of War on a running dedicated host (e.g. from the server panel). */
    public void setFogOfWar(boolean enabled) {
        if (!running || loop == null) {
            opt.fogOfWar = enabled;
            if (net != null) net.territoryFogEnabled = enabled;
            return;
        }
        if (Thread.currentThread() == loop) {
            opt.fogOfWar = enabled;
            if (net != null) net.territoryFogEnabled = enabled;
            pushFogAndTerritory();
            return;
        }
        java.util.concurrent.CompletableFuture<Void> done = new java.util.concurrent.CompletableFuture<>();
        posted.add(() -> {
            try {
                opt.fogOfWar = enabled;
                if (net != null) net.territoryFogEnabled = enabled;
                pushFogAndTerritory();
                done.complete(null);
            } catch (Throwable ex) {
                done.completeExceptionally(ex);
            }
        });
        try { done.get(5, java.util.concurrent.TimeUnit.SECONDS); }
        catch (Exception ignored) { }
    }

    private void pushFogAndTerritory() {
        if (sim == null || sim.coop == null) return;
        if (sim.coop.vsGame != null) {
            sim.coop.vsGame.shareTerritory();
        } else {
            shareCoopOperatorMap(true);
        }
    }

    /** Co-op has no VS_TERR stream; send the same bot boundary data only to verified operators.
     * A de-op sends an empty packet immediately on the next refresh and revokes local map access.
     */
    private void shareCoopOperatorMap(boolean force) {
        if (net==null || sim==null || sim.civ==null || sim.galaxy==null ||
                sim.coop==null || sim.coop.vsMode() || serverOperators==null) return;
        long now=System.currentTimeMillis();
        if (!force && now-operatorMapSentAt<1000) return;
        operatorMapSentAt=now;
        StringBuilder body=new StringBuilder("OP\t1\n");
        int stars=sim.galaxy.systems.size();
        for (Civ.Rival bot : sim.civ.rivals) {
            if (bot.gone) continue;
            java.util.TreeMap<Integer,Integer> held=new java.util.TreeMap<>();
            for (Civ.RCol col : sim.civ.rcols) if (col.rival==bot.id &&
                    col.sys>=0 && col.sys<stars)
                held.put(col.sys,(int)((col.sys==bot.homeSys?
                        CivView.INF_HOME:CivView.INF_R)*10));
            if (held.isEmpty()) continue;
            body.append(Net.clean(bot.name==null?"Computer civilization":bot.name))
                .append('\t').append(bot.color).append('\t').append(bot.homeSys).append('\t');
            boolean first=true;
            for (java.util.Map.Entry<Integer,Integer> heldSys : held.entrySet()) {
                if (!first) body.append(',');
                first=false;
                body.append(heldSys.getKey()).append(':').append(heldSys.getValue());
            }
            body.append('\n');
        }
        String full=body.toString();
        for (Net.Peer peer : net.peers) {
            if (!peer.alive || peer.id<=0) continue;
            boolean op = serverOperators.isOperator(peer);
            String fogLine = (opt.fogOfWar ? 1 : 0) + "\t" + (op ? 1 : 0);
            if (!fogLine.equals(coopFogSent.get(peer))) {
                peer.send("FOG_STATE", fogLine);
                coopFogSent.put(peer, fogLine);
            }
            String allowed=op?full:"";
            if (!allowed.equals(operatorMapSent.get(peer))) {
                peer.send("OP_TERR",allowed);
                operatorMapSent.put(peer,allowed);
            }
        }
        operatorMapSent.keySet().removeIf(peer -> !peer.alive || !net.peers.contains(peer));
        coopFogSent.keySet().removeIf(peer -> !peer.alive || !net.peers.contains(peer));
    }

    /** Visit remote launch sites only while the co-op galaxy has no connected players.
     * Save both scenes before switching; NEVER overwrite the user's server configuration.
     * VS player-specific queues are not processed by the shared co-op simulation. */
    private void routeIdleLaunchOrders(int people) {
        if (sim == null || sim.galaxy == null || sim.civ == null ||
            sim.currentSystem == null || sim.coop == null || sim.coop.vsMode()) return;
        if (launchReturnSystem >= 0) {
            LaunchQueue.Plan current = null;
            for (LaunchQueue.Plan order : sim.civ.launchPlans)
                if (order.id == launchRemoteOrder) { current = order; break; }
            boolean completed = current == null || current.state != LaunchQueue.QUEUED;
            boolean timeout = sim.frame - launchRoutedFrame > 1200;
            if (!completed && people == 0 && !sim.paused && !timeout) return;
            if (timeout && current != null && current.state == LaunchQueue.QUEUED)
                LaunchQueue.finish(sim.civ, current, false, "Remote trajectory planner timed out; no resources spent");
            try { restoreOriginalLaunchScene(); }
            catch (RuntimeException failure) {
                System.err.println("[scheduled-launch] Scene restore error: " + failure);
                launchReturnSystem = launchRemoteOrder = -1;
            }
            return;
        }
        if (people != 0 || sim.paused || sim.frame - lastLaunchRouteFrame < 180 ||
            sim.civView == null || sim.civView.scheduledLaunches.busy()) return;
        LaunchQueue.Plan next = null;
        for (LaunchQueue.Plan order : sim.civ.launchPlans) {
            if (order.state != LaunchQueue.QUEUED || order.dueDay > sim.civ.day ||
                order.system == sim.currentSystem.index || order.system < 0 ||
                order.system >= sim.galaxy.systems.size()) continue;
            if (next == null || order.dueDay < next.dueDay ||
                (order.dueDay == next.dueDay && order.id < next.id)) next = order;
        }
        if (next == null) return;
        int original = sim.currentSystem.index;
        launchReturnSystem = original;
        launchRemoteOrder = next.id;
        launchRoutedFrame = lastLaunchRouteFrame = sim.frame;
        try {
            sim.storeCurrentSystem();
            sim.enterSystem(sim.galaxy.systems.get(next.system));
        } catch (RuntimeException failure) {
            System.err.println("[scheduled-launch] Unable to enter remote system: " + failure);
            try { restoreOriginalLaunchScene(); }
            catch (RuntimeException restoreFailure) {
                System.err.println("[scheduled-launch] Could not restore system: " + restoreFailure);
                launchReturnSystem = launchRemoteOrder = -1;
            }
        }
    }

    private void restoreOriginalLaunchScene() {
        if (launchReturnSystem < 0 || sim == null || sim.galaxy == null) return;
        int original = launchReturnSystem;
        launchReturnSystem = launchRemoteOrder = -1;
        lastLaunchRouteFrame = sim.frame;
        sim.storeCurrentSystem();
        if (original >= 0 && original < sim.galaxy.systems.size())
            sim.enterSystem(sim.galaxy.systems.get(original));
    }

    /** false when it couldn't be written (the reason is printed) */
    boolean save() {
        if (sim == null) return false;
        boolean ok = true;
        try {
            if (sim.coop != null && sim.coop.vsGame != null) sim.coop.vsGame.persist();
            sim.saveGame();
            ServerGalaxyFiles.export(sim, opt.gameMode);
        } catch (RuntimeException | java.io.IOException e) {
            System.out.println("Server save failed: " + e);
            ok = false;
        }
        lastSave = System.currentTimeMillis();
        return ok;
    }

    private static String territoryColor(VsGame.Profile owner) {
        // Stable player-specific map color, independent of client-controlled
        // names and without disclosing account ids or multiplayer tokens.
        int rgb=VsGame.territoryColor(owner.token)&0xffffff; // the same colour as on the players' own galaxy maps
        return String.format(java.util.Locale.ROOT,"#%06x",rgb);
    }

    /**
     * The space a civilization holds, for the map: each system and how far its influence reaches, by the same rules as
     * the game's own galaxy map (CivView.terrCivs). Outposts still being settled, crewed star bases and hazard rigs are
     * the civilization's own business, so only the people who play it see those (all).
     */
    private static java.util.Map<Integer,Float> holdings(Civ civ, boolean all, int systems) {
        java.util.TreeMap<Integer,Float> out = new java.util.TreeMap<>();
        for (Civ.Colony c : civ.colonies)
            if (all || c.settled) out.put(c.sys, c.sys == civ.homeSys ? CivView.INF_HOME : CivView.INF_R);
        if (all) {
            for (Civ.CraftRec k : civ.crafts) if (civ.baseActive(k)) out.merge(k.sys, CivView.INF_BASE, Math::max);
            for (Civ.HzRig r : civ.hzRigs) out.merge(r.sys, CivView.INF_RIG, Math::max);
        }
        out.keySet().removeIf(sys -> sys < 0 || sys >= systems);
        return out;
    }

    private static boolean charted(Civ civ, int sys) {
        return !civ.fog || sys == civ.homeSys || civ.visited.contains(sys) || civ.seen.contains(sys);
    }

    private static String hex(int color) {
        return String.format(java.util.Locale.ROOT,"#%06x",color & 0xffffff);
    }

    /** the native peoples of a system someone may look into: the ones they have met, with their standing; an operator sees all of them */
    private org.json.JSONArray natives(int sys, Civ mine, VsGame vs, boolean operator) {
        org.json.JSONArray out = new org.json.JSONArray();
        java.util.List<Natives.People> all = vs != null ? vs.natives : sim.civ == null ? java.util.List.of() : sim.civ.natives;
        for (Natives.People w : all) {
            if (w.sys != sys) continue;
            Natives.People n = mine == null ? null : Natives.byId(mine, w.id);
            boolean met = n != null && n.met;
            if (!met && !operator) continue;
            org.json.JSONObject p = new org.json.JSONObject().put("name", w.name).put("world", w.body)
                    .put("species", w.speciesName).put("age", Natives.AGES[w.stage()]).put("population", Math.round(w.pop * 10) / 10.0);
            if (met) p.put("standing", n.status == Natives.LOST && !n.ruler.isEmpty() ? "Ruled by " + n.ruler : Natives.STATUS[n.status]);
            out.put(p);
        }
        return out;
    }

    private static org.json.JSONObject region(String name, String color, float reach, boolean home, Recon.Intel intel, double day) {
        org.json.JSONObject out = new org.json.JSONObject().put("name",name).put("color",color).put("reach",reach);
        if (home) out.put("home", true);
        if (intel != null) {
            out.put("intel", intel.outdated(day) ? "outdated" : "fresh");
            out.put("surveyedDay", (int) Math.floor(intel.surveyedDay));
        }
        return out;
    }

    /** Immutable, read-only projection, constructed on the authoritative 60 Hz game thread.
     * Never exposes a Civ instance, player continuity token or unpublished enemy colonies.
     * Not a Glitch profile ids map to the very same UUID used by Net.AUTH.
     */
    /** Called only on the host game thread, after game-client sender verification. */
    private void recordAcceptedChat(ChatChannels.Packet message) {
        if (chatHistory == null || net == null) return;
        VsGame vs = sim.coop == null ? null : sim.coop.vsGame;
        String senderToken = null;
        String senderName = net.myName;
        java.util.Collection<String> audience = null;
        if (vs != null) {
            VsGame.Profile profile = vs.bySeat(message.sender);
            if (profile == null) return;
            senderToken = profile.token;
            senderName = profile.name;
            if (ChatChannels.ALLIANCE.equals(message.channel))
                audience = vs.factionTokens(profile.token);
        } else {
            if (message.sender > 0) {
                Net.Peer sender = null;
                for (Net.Peer peer : net.peers) if (peer.id == message.sender && peer.alive) {
                    sender = peer;
                    break;
                }
                if (sender == null) return;
                senderToken = sender.token;
                senderName = sender.name;
            }
            if (ChatChannels.ALLIANCE.equals(message.channel)) {
                java.util.HashSet<String> members = new java.util.HashSet<>();
                if (senderToken != null && VsGame.validToken(senderToken)) members.add(senderToken);
                for (Net.Peer peer : net.peers)
                    if (peer.alive && VsGame.validToken(peer.token)) members.add(peer.token);
                audience = members;
            }
        }
        logChat(senderName, message.channel, message.text);
        chatHistory.record(senderToken, senderName, message.channel, message.text, audience);
    }

    /** Authenticated, audience-filtered chat history for the server's own viewer. */
    public String chatHistorySnapshot(String accountId, String channel) {
        if (!running || loop == null || accountId == null || accountId.isBlank())
            return "{\"error\":\"Authentication required\"}";
        java.util.concurrent.CompletableFuture<String> answer = new java.util.concurrent.CompletableFuture<>();
        posted.add(() -> {
            try {
                if (chatHistory == null) {
                    answer.complete("{\"channel\":\"global\",\"messages\":[]}");
                    return;
                }
                String verifiedToken = NagIdentity.token(accountId);
                answer.complete(chatHistory.read(channel, verifiedToken, 100).toString());
            } catch (Throwable failure) {
                answer.complete("{\"error\":\"Chat history unavailable\"}");
            }
        });
        try { return answer.get(5, java.util.concurrent.TimeUnit.SECONDS); }
        catch (Exception unavailable) { return "{\"error\":\"Chat history unavailable\"}"; }
    }

    /** Authenticated web chat. Identity, membership, recipients and sender are decided by the game host. */
    public String postWebsiteChat(String accountId, String accountName, String channel, String text) {
        if (!running || loop == null || accountId == null || accountId.isBlank())
            return "{\"error\":\"Authentication required\"}";
        java.util.concurrent.CompletableFuture<String> answer = new java.util.concurrent.CompletableFuture<>();
        posted.add(() -> {
            try {
                String key = ChatChannels.channel(channel);
                String message = ChatChannels.clean(text);
                if (key == null || message == null || text == null ||
                    text.length() > ChatChannels.MAX_CHARS) {
                    answer.complete("{\"error\":\"Invalid chat message\"}");
                    return;
                }
                if (chatHistory == null || net == null || sim.coop == null) {
                    answer.complete("{\"error\":\"Server chat unavailable\"}");
                    return;
                }
                String token = NagIdentity.token(accountId);
                VsGame vs = sim.coop.vsGame;
                String memberName = null;
                java.util.Collection<String> audience = null;
                if (vs != null) {
                    VsGame.Profile profile = vs.profiles.get(token);
                    if (profile == null) {
                        answer.complete("{\"error\":\"Join this galaxy before posting chat\"}");
                        return;
                    }
                    memberName = profile.name;
                    if (ChatChannels.ALLIANCE.equals(key))
                        audience = vs.factionTokens(token);
                } else {
                    boolean member = coopMembers.containsKey(token);
                    memberName = coopMembers.get(token);
                    java.util.HashSet<String> members = new java.util.HashSet<>(coopMembers.keySet());
                    for (Net.Peer peer : net.peers) {
                        if (!peer.alive || !peer.nagAuthenticated) continue;
                        if (VsGame.validToken(peer.token)) members.add(peer.token);
                        if (accountId.equals(peer.accountId)) {
                            member = true;
                            memberName = peer.name;
                        }
                    }
                    if (!member) {
                        answer.complete("{\"error\":\"Join this co-op server before posting chat\"}");
                        return;
                    }
                    if (ChatChannels.ALLIANCE.equals(key)) audience = members;
                }
                String sender = ChatChannels.clean(accountName);
                if (sender == null) sender = ChatChannels.clean(memberName);
                if (sender == null) sender = "Player";
                if (sender.length() > 40) sender = sender.substring(0,40);
                long now = System.currentTimeMillis();
                Long last = lastWebsiteChatAt.get(token);
                if (last != null && now - last < 1500L) {
                    answer.complete("{\"error\":\"Please slow down\"}");
                    return;
                }
                if (!chatHistory.record(token, sender, key, message, audience)) {
                    answer.complete("{\"error\":\"Could not save this message\"}");
                    return;
                }
                logChat(sender, key, message);
                lastWebsiteChatAt.put(token, now);
                if (lastWebsiteChatAt.size() > 2048)
                    lastWebsiteChatAt.entrySet().removeIf(e -> now - e.getValue() > 120_000L);
                String wire = sender + "\t" + key + "\t" + message;
                for (Net.Peer peer : net.peers) {
                    if (!peer.alive || peer.id <= 0) continue;
                    if (ChatChannels.ALLIANCE.equals(key) && audience != null &&
                        !audience.contains(peer.token)) continue;
                    peer.send("CHAT_WEB", wire);
                }
                answer.complete(new org.json.JSONObject().put("ok",true).put("channel",key).toString());
            } catch (Throwable failure) {
                answer.complete("{\"error\":\"Unable to post server chat\"}");
            }
        });
        try { return answer.get(5, java.util.concurrent.TimeUnit.SECONDS); }
        catch (Exception unavailable) { return "{\"error\":\"Server chat unavailable\"}"; }
    }

    /** Only current VS members or NAG-authenticated co-op members may use private messages. */
    private java.util.Map<String,String> privateMessageMembers() {
        java.util.LinkedHashMap<String,String> known = new java.util.LinkedHashMap<>();
        if (sim == null || sim.coop == null || net == null) return known;
        VsGame vs = sim.coop.vsGame;
        if (vs != null) {
            for (VsGame.Profile profile : vs.profiles.values())
                if (VsGame.validToken(profile.token)) known.put(profile.token, profile.name);
        } else {
            for (Net.Peer peer : net.peers) {
                if (peer.alive && peer.nagAuthenticated && VsGame.validToken(peer.token))
                    known.put(peer.token, peer.name);
            }
        }
        return known;
    }

    /** The website authenticates the caller; the game thread decides membership. */
    public String privateMessagesSnapshot(String accountId, String conversationId) {
        if (!running || loop == null || accountId == null || accountId.isBlank())
            return "{\"error\":\"Authentication required\"}";
        java.util.concurrent.CompletableFuture<String> answer = new java.util.concurrent.CompletableFuture<>();
        posted.add(() -> {
            try {
                if (privateMessages == null) {
                    answer.complete("{\"error\":\"Private messages are unavailable\"}");
                    return;
                }
                String viewer = NagIdentity.token(accountId);
                java.util.Map<String,String> members = privateMessageMembers();
                org.json.JSONObject payload = conversationId == null || conversationId.isBlank()
                        ? privateMessages.list(viewer, members)
                        : privateMessages.read(viewer, conversationId, members);
                answer.complete(payload.toString());
            } catch (RuntimeException invalid) {
                answer.complete("{\"error\":\"Unable to read conversations\"}");
            }
        });
        try { return answer.get(5, java.util.concurrent.TimeUnit.SECONDS); }
        catch (Exception unavailable) { return "{\"error\":\"Conversations unavailable\"}"; }
    }

    /** Mutations have no sender field; NAG identity comes from the verified viewer session. */
    public String postPrivateMessage(String accountId, String accountName, org.json.JSONObject request) {
        if (!running || loop == null || accountId == null || accountId.isBlank())
            return "{\"error\":\"Authentication required\"}";
        java.util.concurrent.CompletableFuture<String> answer = new java.util.concurrent.CompletableFuture<>();
        posted.add(() -> {
            try {
                if (privateMessages == null) {
                    answer.complete("{\"error\":\"Private messages are unavailable\"}");
                    return;
                }
                String viewer = NagIdentity.token(accountId);
                answer.complete(privateMessages.mutate(viewer, accountName, request,
                        privateMessageMembers()).toString());
            } catch (RuntimeException invalid) {
                answer.complete("{\"error\":\"Invalid private conversation request\"}");
            }
        });
        try { return answer.get(5, java.util.concurrent.TimeUnit.SECONDS); }
        catch (Exception unavailable) { return "{\"error\":\"Conversations unavailable\"}"; }
    }

    public String galaxyMapSnapshot(String accountId) {
        if (!running || loop == null) return "{\"running\":false}";
        java.util.concurrent.CompletableFuture<String> answer = new java.util.concurrent.CompletableFuture<>();
        posted.add(() -> {
            try { answer.complete(buildGalaxyMapSnapshot(accountId)); }
            catch (Throwable ex) { answer.completeExceptionally(ex); }
        });
        try { return answer.get(5, java.util.concurrent.TimeUnit.SECONDS); }
        catch (Exception timeout) { return "{\"running\":false,\"error\":\"snapshot unavailable\"}"; }
    }

    private String buildGalaxyMapSnapshot(String accountId) {
        org.json.JSONObject root = new org.json.JSONObject();
        Galaxy galaxy = sim.galaxy;
        root.put("running", galaxy != null);
        if (galaxy == null) return root.toString();
        root.put("name", galaxy.name);
        root.put("day", sim.civ == null ? 0 : sim.civ.day);
        root.put("paused", sim.paused);
        root.put("playersOnline", players());
        root.put("starCount", galaxy.systems.size());
        root.put("updatedAt", System.currentTimeMillis());
        VsGame vs = sim.coop == null ? null : sim.coop.vsGame;
        VsGame.Profile me = null;
        if (accountId != null && !accountId.isBlank() && vs != null) {
            String identity = NagIdentity.token(accountId);
            me = vs.profiles.get(identity);
        }
        boolean coopMember=false;
        if(vs==null && accountId!=null && !accountId.isBlank() && net!=null)
            for(Net.Peer peer:net.peers)
                if(peer.alive && peer.nagAuthenticated && accountId.equals(peer.accountId)) {
                    coopMember=true;break;
                }
        Civ myCiv=me!=null?me.civ:(coopMember?sim.civ:null);
        root.put("signedIn", accountId != null && !accountId.isBlank());
        root.put("myCivilization", me!=null?Recon.civDisplayName(me.civ,me.name):coopMember?Recon.civDisplayName(sim.civ,"Shared civilization"):org.json.JSONObject.NULL);
        // C8.1: server-enforced visibility, not merely a browser drawing toggle.
        // Older saves and settings default this option OFF, preserving their current maps.
        // Verified website session id is passed by GalaxyMapService or ServerPanelAgent, never from URL parameters.
        boolean operatorViewer=serverOperators!=null && serverOperators.isNagOperator(accountId);
        boolean diplomaticFog = opt.fogOfWar && !operatorViewer;
        root.put("fogOfWar",opt.fogOfWar);
        root.put("operator",operatorViewer);

        java.util.HashMap<Integer,java.util.ArrayList<VsGame.Profile>> territory =
            new java.util.HashMap<>();
        java.util.HashMap<Integer,org.json.JSONArray> regions = new java.util.HashMap<>();
        int systemCount = galaxy.systems.size();
        java.util.HashSet<Integer> controlled = new java.util.HashSet<>();
        org.json.JSONArray civilizations = new org.json.JSONArray();
        double currentDay = sim.civ == null ? 0 : sim.civ.day;
        if (vs != null) {
            for (VsGame.Profile p : vs.profiles.values()) {
                for (Civ.Colony c : p.civ.colonies) {
                    if (!c.settled) continue;
                    java.util.ArrayList<VsGame.Profile> owners =
                        territory.computeIfAbsent(c.sys,k->new java.util.ArrayList<>());
                    if (!owners.contains(p)) owners.add(p);
                    if (p == me) controlled.add(c.sys);
                }
                boolean live = !diplomaticFog || vs.liveTerritoryVisible(me, p, operatorViewer);
                Recon.Intel intel = !live ? vs.activeVsIntel(me, p, currentDay) : null;
                if (!live && intel == null) continue;
                String cname = live ? Recon.civDisplayName(p.civ, p.name) : intel.name;
                String ccolor = live ? territoryColor(p) : hex(intel.color);
                int chome = live ? p.civ.homeSys : intel.homeSys;
                if (live) {
                    for (java.util.Map.Entry<Integer,Float> held : holdings(p.civ, p == me || operatorViewer, systemCount).entrySet())
                        regions.computeIfAbsent(held.getKey(),k->new org.json.JSONArray())
                            .put(region(cname, ccolor, held.getValue(), held.getKey() == chome, null, currentDay));
                } else {
                    for (java.util.Map.Entry<Integer,Integer> held : intel.holdings.entrySet()) {
                        int sys = held.getKey();
                        if (sys < 0 || sys >= systemCount) continue;
                        regions.computeIfAbsent(sys, k->new org.json.JSONArray())
                            .put(region(cname, ccolor, held.getValue() / 10f, sys == chome, intel, currentDay));
                    }
                }
                org.json.JSONObject entry = new org.json.JSONObject();
                entry.put("name", cname);
                entry.put("species", p.species);
                entry.put("online", p.peer != null && p.peer.alive);
                entry.put("mine", p == me);
                entry.put("bot", false);
                entry.put("color", ccolor);
                entry.put("colonies", p == me ? controlled.size() : org.json.JSONObject.NULL);
                if (intel != null) {
                    entry.put("intel", intel.outdated(currentDay) ? "outdated" : "fresh");
                    entry.put("surveyedDay", (int) Math.floor(intel.surveyedDay));
                }
                civilizations.put(entry);
            }
            // C8.1: bots follow the exact same Fog of War visibility rules as players.
            if (!diplomaticFog) {
                java.util.HashSet<String> botSeen = new java.util.HashSet<>();
                java.util.ArrayList<Civ> sources = new java.util.ArrayList<>();
                if (sim.civ != null) sources.add(sim.civ);
                for (VsGame.Profile owner : vs.profiles.values()) if (owner.civ != null) sources.add(owner.civ);
                for (Civ src : sources) {
                    for (Civ.Rival bot : src.rivals) {
                        if (bot.gone) continue;
                        String label = bot.name == null ? "Computer civilization" : bot.name;
                        String bcolor = hex(bot.color);
                        boolean addedBot = false;
                        for (Civ.RCol col : src.rcols) {
                            if (col.rival != bot.id || col.sys < 0 || col.sys >= systemCount) continue;
                            String id = label + "|" + bot.color + "|" + col.sys;
                            if (!botSeen.add(id)) continue;
                            addedBot = true;
                            regions.computeIfAbsent(col.sys, k->new org.json.JSONArray())
                                .put(region(label, bcolor, col.sys == bot.homeSys ? CivView.INF_HOME : CivView.INF_R, col.sys == bot.homeSys, null, currentDay));
                        }
                        if (addedBot) {
                            civilizations.put(new org.json.JSONObject()
                                .put("name", label).put("species", bot.species)
                                .put("online", false).put("mine", false).put("bot", true)
                                .put("color", bcolor).put("colonies", org.json.JSONObject.NULL));
                        }
                    }
                }
            } else if (me != null && me.civ != null) {
                for (Civ.Rival bot : me.civ.rivals) {
                    if (bot.gone) continue;
                    String label = bot.name == null ? "Computer civilization" : bot.name;
                    String bcolor = hex(bot.color);
                    if (Recon.botVisibleUnderFog(bot)) {
                        boolean any = false;
                        java.util.HashSet<Integer> theirs = new java.util.HashSet<>();
                        for (Civ.RCol col : me.civ.rcols) {
                            if (col.rival != bot.id || col.sys < 0 || col.sys >= systemCount || !charted(me.civ, col.sys) || !theirs.add(col.sys)) continue;
                            any = true;
                            regions.computeIfAbsent(col.sys, k->new org.json.JSONArray())
                                .put(region(label, bcolor, col.sys == bot.homeSys ? CivView.INF_HOME : CivView.INF_R, col.sys == bot.homeSys, null, currentDay));
                        }
                        if (any) {
                            civilizations.put(new org.json.JSONObject()
                                .put("name", label).put("species", bot.species)
                                .put("online", false).put("mine", false).put("bot", true)
                                .put("color", bcolor).put("colonies", org.json.JSONObject.NULL));
                        }
                    } else {
                        Recon.Intel intel = Recon.activeBotIntel(me.civ, bot);
                        if (intel != null && !intel.holdings.isEmpty()) {
                            for (java.util.Map.Entry<Integer,Integer> held : intel.holdings.entrySet()) {
                                int sys = held.getKey();
                                if (sys < 0 || sys >= systemCount) continue;
                                regions.computeIfAbsent(sys, k->new org.json.JSONArray())
                                    .put(region(label, bcolor, held.getValue() / 10f, sys == intel.homeSys, intel, me.civ.day));
                            }
                            civilizations.put(new org.json.JSONObject()
                                .put("name", label).put("species", bot.species)
                                .put("online", false).put("mine", false).put("bot", true)
                                .put("color", bcolor).put("colonies", org.json.JSONObject.NULL)
                                .put("intel", intel.outdated(me.civ.day) ? "outdated" : "fresh")
                                .put("surveyedDay", (int) Math.floor(intel.surveyedDay)));
                        }
                    }
                }
            }
        } else if (sim.civ != null) {
            for (Civ.Colony c : sim.civ.colonies) if (c.settled) {
                territory.computeIfAbsent(c.sys,k->new java.util.ArrayList<>());
                if(coopMember)controlled.add(c.sys);
            }
            String sharedName = Recon.civDisplayName(sim.civ, "Shared civilization");
            if (!diplomaticFog || coopMember || operatorViewer) {
                for (java.util.Map.Entry<Integer,Float> held : holdings(sim.civ, coopMember || operatorViewer, systemCount).entrySet())
                    regions.computeIfAbsent(held.getKey(),k->new org.json.JSONArray())
                        .put(region(sharedName, "#7be0a8", held.getValue(), held.getKey() == sim.civ.homeSys, null, currentDay));
                civilizations.put(new org.json.JSONObject()
                    .put("name", sharedName).put("species", sim.civ.species)
                    .put("online", players() > 0).put("mine", coopMember).put("bot", false)
                    .put("color", "#7be0a8").put("colonies", coopMember ? controlled.size() : org.json.JSONObject.NULL));
            }
            for (Civ.Rival r : sim.civ.rivals) {
                if (r.gone) continue;
                String label = r.name == null ? "Computer civilization" : r.name;
                String bcolor = hex(r.color);
                if (operatorViewer || !diplomaticFog) {
                    if (!operatorViewer && !r.met && diplomaticFog) continue;
                    boolean any = false;
                    java.util.HashSet<Integer> theirs = new java.util.HashSet<>();
                    for (Civ.RCol c : sim.civ.rcols) {
                        if (c.rival == r.id && c.sys >= 0 && c.sys < systemCount
                                && (operatorViewer || !diplomaticFog || charted(sim.civ, c.sys)) && theirs.add(c.sys)) {
                            any = true;
                            regions.computeIfAbsent(c.sys,k->new org.json.JSONArray())
                                .put(region(label, bcolor, c.sys == r.homeSys ? CivView.INF_HOME : CivView.INF_R, c.sys == r.homeSys, null, currentDay));
                        }
                    }
                    if (any) {
                        civilizations.put(new org.json.JSONObject()
                            .put("name", label).put("species", r.species)
                            .put("online", false).put("mine", false).put("bot", true)
                            .put("color", bcolor).put("colonies", org.json.JSONObject.NULL));
                    }
                } else if (coopMember) {
                    if (Recon.botVisibleUnderFog(r)) {
                        boolean any = false;
                        java.util.HashSet<Integer> theirs = new java.util.HashSet<>();
                        for (Civ.RCol c : sim.civ.rcols) {
                            if (c.rival == r.id && c.sys >= 0 && c.sys < systemCount && charted(sim.civ, c.sys) && theirs.add(c.sys)) {
                                any = true;
                                regions.computeIfAbsent(c.sys,k->new org.json.JSONArray())
                                    .put(region(label, bcolor, c.sys == r.homeSys ? CivView.INF_HOME : CivView.INF_R, c.sys == r.homeSys, null, currentDay));
                            }
                        }
                        if (any) {
                            civilizations.put(new org.json.JSONObject()
                                .put("name", label).put("species", r.species)
                                .put("online", false).put("mine", false).put("bot", true)
                                .put("color", bcolor).put("colonies", org.json.JSONObject.NULL));
                        }
                    } else {
                        Recon.Intel intel = Recon.activeBotIntel(sim.civ, r);
                        if (intel != null && !intel.holdings.isEmpty()) {
                            for (java.util.Map.Entry<Integer,Integer> held : intel.holdings.entrySet()) {
                                int sys = held.getKey();
                                if (sys < 0 || sys >= systemCount) continue;
                                regions.computeIfAbsent(sys, k->new org.json.JSONArray())
                                    .put(region(label, bcolor, held.getValue() / 10f, sys == intel.homeSys, intel, currentDay));
                            }
                            civilizations.put(new org.json.JSONObject()
                                .put("name", label).put("species", r.species)
                                .put("online", false).put("mine", false).put("bot", true)
                                .put("color", bcolor).put("colonies", org.json.JSONObject.NULL)
                                .put("intel", intel.outdated(currentDay) ? "outdated" : "fresh")
                                .put("surveyedDay", (int) Math.floor(intel.surveyedDay)));
                        }
                    }
                }
            }
        }
        org.json.JSONArray stars = new org.json.JSONArray();
        for (Galaxy.StarSys s : galaxy.systems) {
            org.json.JSONObject item = new org.json.JSONObject();
            item.put("id", s.index);
            item.put("x", s.x);
            item.put("y", s.y);
            item.put("name", s.name); // The map labels and territorial map are public.
            java.util.List<VsGame.Profile> owners = territory.get(s.index);
            org.json.JSONArray held = regions.get(s.index);
            item.put("territory",held == null ? new org.json.JSONArray() : held);
            // What anyone sees looking at the sky in the game, charted or not: a star's light, a black hole, a hazard.
            item.put("color",hex(s.color));
            if (s.kind >= 7) item.put("hole",s.kind == 8 ? 2 : 1);
            if (s.hz >= 0) item.put("hazard",s.hz == Hazard.MAGNETAR ? 2 : 1);
            if (s.merged) item.put("merged",true); // joined into another star: kept so lanes still find their ends
            item.put("owned",controlled.contains(s.index));
            // A system interior is visible only to its owner, current allies,
            // or a player who has explored it and is not at war with its owner.
            boolean own=controlled.contains(s.index);
            boolean allied=false,hostile=false;
            if (me != null && owners != null && vs != null) {
                for (VsGame.Profile owner : owners) {
                    if (owner == me) continue;
                    if (vs.alliances.contains(VsGame.key(me.token,owner.token)) &&
                            (!diplomaticFog || vs.liveTerritoryVisible(me, owner, false))) allied=true;
                    if (vs.wars.contains(VsGame.key(me.token,owner.token)) ||
                        vs.aggressions.contains(me.token+"~"+owner.token)) hostile=true;
                }
            }
            // Civ.visited is a physical-travel ledger, distinct from remote
            // survey discoveries and ally-shared fog-of-war sightings.
            boolean visited=myCiv != null && (myCiv.homeSys == s.index ||
                myCiv.visited.contains(s.index));
            boolean interior=operatorViewer || (myCiv!=null && (own || allied || (visited && !hostile)));
            item.put("known",interior);
            item.put("visibility",own?"owner":allied?"allied":operatorViewer?"operator":interior?"visited":"public");
            if (interior) {
                item.put("kind",Galaxy.kindLabel(s));
                if (s.hz >= 0) item.put("hazardName",Hazard.NAMES[s.hz]);
                item.put("habitable",s.habitable);
                org.json.JSONArray planets=new org.json.JSONArray();
                for (Galaxy.Planet p : s.planets) {
                    org.json.JSONObject planet=new org.json.JSONObject();
                    planet.put("name",p.name);
                    planet.put("orbit",p.a);
                    planet.put("type",p.type);
                    planet.put("color",p.color);
                    planet.put("rings",p.rings);
                    org.json.JSONArray moons=new org.json.JSONArray();
                    for (Galaxy.Moon m : p.moons)
                        moons.put(new org.json.JSONObject().put("name",m.name)
                            .put("orbit",m.d).put("type",m.type).put("color",m.color));
                    planet.put("moons",moons);
                    planets.put(planet);
                }
                item.put("planets",planets);
                org.json.JSONArray peoples=natives(s.index,myCiv,vs,operatorViewer);
                if (peoples.length() > 0) item.put("natives",peoples);
                if (own) {
                    org.json.JSONArray settlements=new org.json.JSONArray();
                    for (Civ.Colony c : myCiv.colonies)
                        if (c.settled && c.sys == s.index)
                            settlements.put(new org.json.JSONObject()
                                .put("body",c.body).put("population",c.pop)
                                .put("mine",c.mine).put("farm",c.farm)
                                .put("spaceport",c.port));
                    item.put("colonies",settlements);
                }
            }
            stars.put(item);
        }
        root.put("systems", stars);
        org.json.JSONArray lanes = new org.json.JSONArray();
        for (int i = 0; i < galaxy.laneCount; i++)
            lanes.put(new org.json.JSONArray().put(galaxy.laneA[i]).put(galaxy.laneB[i]));
        root.put("lanes", lanes);
        root.put("scale", galaxy.scale);
        root.put("deadZone", Hazard.field(galaxy));
        // C8.1: the web renderer uses the exact same world extents and
        // average hyperlane separation as CivView.galaxyMask().
        root.put("territoryExtent", galaxy.extent()*1.08);
        double territoryLaneSum=0;
        for (int lane=0;lane<galaxy.laneCount;lane++) {
            Galaxy.StarSys a=galaxy.systems.get(galaxy.laneA[lane]);
            Galaxy.StarSys b=galaxy.systems.get(galaxy.laneB[lane]);
            territoryLaneSum+=Math.hypot(a.x-b.x,a.y-b.y);
        }
        root.put("territoryLaneLength",galaxy.laneCount>0 ?
            territoryLaneSum/galaxy.laneCount : 60.0);
        // As in the game, finding either mouth of a wormhole shows where it leads; nobody else is told of it.
        org.json.JSONArray wormholes = new org.json.JSONArray();
        if (operatorViewer || myCiv != null)
            for (int i = 0; i < galaxy.wormA.length; i++)
                if (operatorViewer || charted(myCiv, galaxy.wormA[i]) || charted(myCiv, galaxy.wormB[i]))
                    wormholes.put(new org.json.JSONArray().put(galaxy.wormA[i]).put(galaxy.wormB[i]));
        root.put("wormholes", wormholes);
        org.json.JSONArray publicNews=new org.json.JSONArray();
        org.json.JSONArray alliances = new org.json.JSONArray(), wars = new org.json.JSONArray();
        if (vs != null) {
            for (String pair : vs.alliances) {
                String[] ids = pair.split("~", -1);
                if (ids.length == 2 && vs.profiles.containsKey(ids[0]) && vs.profiles.containsKey(ids[1]) &&
                        (!diplomaticFog || (me != null && (ids[0].equals(me.token) || ids[1].equals(me.token)) &&
                            vs.liveTerritoryVisible(vs.profiles.get(ids[0]), vs.profiles.get(ids[1]), false))))
                    { VsGame.Profile pa=vs.profiles.get(ids[0]), pb=vs.profiles.get(ids[1]);
                      String first=Recon.civDisplayName(pa.civ,pa.name),second=Recon.civDisplayName(pb.civ,pb.name);
                      alliances.put(new org.json.JSONArray().put(first).put(second));
                      publicNews.put("Current alliance: "+first+" and "+second); }
            }
            for (String pair : vs.wars) {
                String[] ids = pair.split("~", -1);
                if (ids.length == 2 && vs.profiles.containsKey(ids[0]) && vs.profiles.containsKey(ids[1]) &&
                        (!diplomaticFog || me != null && (ids[0].equals(me.token) || ids[1].equals(me.token))))
                    { VsGame.Profile pa=vs.profiles.get(ids[0]), pb=vs.profiles.get(ids[1]);
                      String first=Recon.civDisplayName(pa.civ,pa.name),second=Recon.civDisplayName(pb.civ,pb.name);
                      wars.put(new org.json.JSONArray().put(first).put(second));
                      publicNews.put("Active war: "+first+" vs "+second); }
            }
        }
        root.put("civilizations", civilizations);
        root.put("alliances", alliances);
        root.put("wars", wars);
        root.put("publicNews",publicNews);
        org.json.JSONArray news = new org.json.JSONArray();
        if (myCiv != null) {
            java.util.List<String> ownEvents = myCiv.events;
            for (int i = Math.max(0, ownEvents.size() - 15); i < ownEvents.size(); i++)
                news.put(ownEvents.get(i));
        }
        root.put("news", news); // Civ events are private to their owning account.
        return root.toString();
    }

    public void stop() {
        running = false;
        Thread t = loop;
        if (t != null && t != Thread.currentThread()) {
            t.interrupt();
            try {
                t.join(10000);
            } catch (InterruptedException ignored) {
            }
        }
    }

    public boolean isRunning() {
        return running;
    }

    public String status() {
        return status;
    }

    /** running, and its relay is holding a room open for it: only then can anyone join */
    public boolean isHosted() {
        Net n = net;
        if (!running || n == null || n.closed || n.relayCode == null || !n.relayStatus.isEmpty()) return false;
        java.net.Socket line = n.relayCtl;
        return line != null && !line.isClosed();
    }

    /** shown in public server lists (it can be switched while running) */
    public boolean isListed() {
        Net n = net;
        return n != null && n.listed;
    }

    /** Wire protocol advertised by this server's local direct-connect gateway. */
    public int protocol() { return Net.PROTO; }

    public String code() {
        Net n = net;
        return n == null || n.relayCode == null ? "" : n.relayCode;
    }

    /** Configured server display name; the saved galaxy title is a separate property. */
    public String serverName() {
        return opt.name == null ? "" : opt.name;
    }

    public String galaxyName() {
        return sim == null || sim.galaxy == null ? "" : sim.galaxy.name;
    }

    public int players() {
        Net n = net;
        return n == null ? 0 : n.players();
    }

    public boolean locked() {
        Net n = net;
        return n != null && n.password.length() > 0;
    }

    /** "id\tname" per player */
    public List<String> roster() {
        Net n = net;
        return n == null ? java.util.Collections.<String>emptyList() : n.roster();
    }

    public boolean kick(int id) {
        Net n = net;
        return n != null && n.kick(id);
    }

    /** a new password from the panel; takes effect for the next player who joins */
    public void setPassword(String pw) {
        Net n = net;
        if (n == null) return;
        n.password = pw == null ? "" : Net.clean(pw.trim());
        n.sendRelayInfo();
    }

    /** whether the game is paused because nobody is connected */
    public boolean idle() {
        return pausedForEmpty;
    }

    /** Execute administrative commands on the same thread that owns the simulation. */
    public String admin(String command) {
        if (!running || loop == null) return "game is not running";
        java.util.concurrent.CompletableFuture<String> result = new java.util.concurrent.CompletableFuture<>();
        posted.add(() -> {
            try { result.complete(adminOnGameThread(command)); }
            catch (Throwable ex) { result.complete("error: " + ex.getMessage()); }
        });
        try { return result.get(30, java.util.concurrent.TimeUnit.SECONDS); }
        catch (Exception ex) { return "admin command timed out: " + ex.getMessage(); }
    }

    /** A player cannot obtain or use operator powers from a username alone.
     * Only the local console can grant them to a verified NAG or password
     * authenticated offline account. Cheats default OFF for every new session.
     */
    private String adminOperator(String username,boolean grant){
        if(username==null||username.isBlank())return "usage: "+(grant?"op":"deop")+" <username>";
        Net.Peer match=null;
        for(Net.Peer peer:net.peers){
            if(!peer.alive || !peer.name.equalsIgnoreCase(username) ||
                ServerOperators.identity(peer)==null)continue;
            if(match!=null)return "error: ambiguous player name";
            match=peer;
        }
        try{
            if(match==null){
                if(!grant && serverOperators.revokeName(username)) {
                    pushFogAndTerritory();
                    return "Operator removed from "+username;
                }
                return "error: authenticated player not online: "+username;
            }
            String out;
            if(grant) out = serverOperators.grant(match);
            else {
                match.cheatsEnabled=false;
                out = serverOperators.revoke(match);
            }
            pushFogAndTerritory();
            return out;
        }catch(java.io.IOException e){return "error: unable to save operator permissions: "+e.getMessage();}
    }

    /** Operator commands typed in a player's own chat: {usage, what it does}. */
    static final String[][] OPERATOR_CHAT = {
            {"/cheats on|off", "your personal sandbox cheats (VS)"},
            {"/sandbox help", "sandbox resource commands"},
            {"/status", "the server's state"},
            {"/pause, /resume", "stop or restart galaxy time"},
            {"/speed <x>", "galaxy speed: 0.25 to 4"},
            {"/save, /backup", "save the galaxy, or save and back it up"},
            {"/kick <id or name> [reason]", "disconnect a player (ids: /status)"},
            {"/ban <id or name> [reason], /unban <name>, /bans", "keep players out"},
            {"/say <message>", "announce as [Server]"},
            {"/ops", "list the operators"},
            {"/alliances, /wars", "VS. diplomacy"},
            {"/war <a> <b> [alliance], /peace <a> <b>", "VS. wars between player ids"},
    };
    /** Console commands an operator may also run from chat. Granting operator, stopping
     *  and resetting the server stay with the trusted console. */
    private static final java.util.Set<String> OPERATOR_CONSOLE = java.util.Set.of(
            "status", "pause", "resume", "speed", "save", "backup", "kick", "ban", "unban", "bans", "say", "ops",
            "alliances", "wars", "war", "peace");

    /** Every "/" line a connected player types; never null for a command. */
    private String playerOperatorCommand(Net.Peer peer,String text){
        String[] fields=text.trim().split("\\s+");
        String verb=fields[0].toLowerCase(java.util.Locale.ROOT);
        String bare=verb.startsWith("/")?verb.substring(1):verb;
        boolean operator=serverOperators!=null && serverOperators.isOperator(peer);
        if(ChatCommands.isPlayerCommand(bare)){
            java.util.List<String> names=new java.util.ArrayList<>();
            for(Net.Peer other:net.peers) if(other.alive && other.id>0) names.add(other.name);
            return ChatCommands.player(bare,names,operator?OPERATOR_CHAT:null);
        }
        boolean console=OPERATOR_CONSOLE.contains(bare);
        if (bare.equals("mods")) {
            if (fields.length > 1 && fields[1].equalsIgnoreCase("reload")) {
                if (!operator) return "Permission denied: operator account required";
                return reloadMods();
            }
            return listMods();
        }
        if(!verb.equals("/cheats") && !verb.equals("/sandbox") && !console){
            String modReply = PlayerHooks.on.run(peer, operator, bare, text);
            if (modReply != null) return modReply;
            if(bare.equals("op")||bare.equals("deop")||bare.equals("stop")||bare.equals("start")||
                    bare.equals("restart")||bare.equals("reset"))
                return operator?"/"+bare+" can only be run from the server console":
                        "Permission denied: operator account required";
            return ChatCommands.unknown(bare);
        }
        if(!operator)
            return "Permission denied: operator account required";
        if(console){
            SolarSimLog.log("Server","INFO","Operator "+peer.name+" ran "+text.trim());
            return adminOnGameThread(text);
        }
        if(verb.equals("/cheats")){
            if(fields.length!=2 || (!fields[1].equalsIgnoreCase("on") &&
                !fields[1].equalsIgnoreCase("off")))
                return "Usage: /cheats on | /cheats off";
            peer.cheatsEnabled=fields[1].equalsIgnoreCase("on");
            return peer.cheatsEnabled?
                "Your personal sandbox cheats are now enabled (VS only).":
                "Your personal sandbox cheats are now disabled.";
        }
        if(!peer.cheatsEnabled)return "Enable your personal cheats first: /cheats on";
        if(fields.length==2 && fields[1].equalsIgnoreCase("help"))
            return "Sandbox: /sandbox resources <credits|food|structurals|volatiles|exotics|science> <amount>";
        if(fields.length!=4 || !fields[1].equalsIgnoreCase("resources"))
            return "Usage: /sandbox resources <resource> <amount> (or /sandbox help)";
        if(sim.coop==null||sim.coop.vsGame==null)
            return "Personal civilization resource cheats require a VS server; shared co-op resources cannot be changed.";
        VsGame.Profile profile=sim.coop.vsGame.forPeer(peer);
        if(profile==null)return "No owned civilization is available.";
        String resource=fields[2].toLowerCase(java.util.Locale.ROOT);
        int index;
        switch(resource){
            case "credits":index=Civ.CR;break;
            case "food": case "energy":index=Civ.FOOD;break;
            case "structurals":index=Civ.METAL;break;
            case "volatiles":index=Civ.FUEL;break;
            case "exotics":index=Civ.EXO;break;
            case "science":index=Civ.SCI;break;
            default:return "Unknown resource. Use /sandbox help";
        }
        long amount;
        try{amount=Long.parseLong(fields[3]);}
        catch(NumberFormatException e){return "Amount must be a whole number from 1 to 1000000";}
        if(amount<1||amount>1000000 || profile.civ.res[index]+amount>1e16)
            return "Amount must be between 1 and 1000000 and within civilization limits";
        profile.civ.res[index]+=amount;
        peer.send("CHEAT_RES",index+"\t"+amount);
        sim.coop.vsGame.persist();
        return "Granted "+amount+" "+profile.civ.resNames()[index]+
            " to your civilization. No other player was changed.";
    }

    /** Chat to everyone from the server itself, as "[Server]". */
    private String say(String text) {
        String message = ChatChannels.clean(text);
        if (message == null) return "usage: say <message>";
        if (chatHistory != null) chatHistory.record(null, SERVER_NAME, ChatChannels.GLOBAL, message, null);
        for (Net.Peer peer : net.peers)
            if (peer.alive && peer.id > 0)
                peer.send("CHAT_WEB", SERVER_NAME + "\t" + ChatChannels.GLOBAL + "\t" + message);
        return SERVER_NAME + " " + message;
    }

    /** Players' public chat shows in the console, as on other game servers. Alliance chat stays private. */
    private static void logChat(String name, String channel, String text) {
        if (ChatChannels.ALLIANCE.equals(channel)) return;
        SolarSimLog.log("Chat", "INFO", (ChatChannels.GLOBAL.equals(channel) ? "" : "[" + channel + "] ")
                + "<" + name + "> " + text);
    }

    /** Settings that take effect while players are in. Any thread. */
    public void setVisibility(boolean listed) {
        opt.listed = listed;
        Net n = net;
        if (n != null) n.setListed(listed);
    }

    public void setAutosaveSeconds(int seconds) { opt.autosaveSeconds = seconds; }

    public void setPauseWhenEmpty(boolean on) { opt.pauseWhenEmpty = on; }

    /** One connected player, for the server panel. */
    public static final class PlayerInfo {
        public final int id;
        public final String name;
        public final boolean operator;
        PlayerInfo(int id, String name, boolean operator) {
            this.id = id;
            this.name = name;
            this.operator = operator;
        }
    }

    public List<PlayerInfo> connected() {
        java.util.ArrayList<PlayerInfo> out = new java.util.ArrayList<>();
        Net n = net;
        ServerOperators ops = serverOperators;
        if (n != null) for (Net.Peer peer : n.peers)
            if (peer.alive && peer.id > 0) out.add(new PlayerInfo(peer.id, peer.name, ops != null && ops.isOperator(peer)));
        return out;
    }

    /** when this game started hosting, in System.currentTimeMillis(); 0 while stopped */
    public long startedAt() { return running ? startedAt : 0; }

    public boolean paused() { return sim != null && sim.paused; }

    /** Everyone who has a place in this galaxy, as NagIdentity tokens; null when it can't be read now. */
    public java.util.Set<String> memberTokens() {
        if (!running || loop == null) return null;
        java.util.concurrent.CompletableFuture<java.util.Set<String>> answer = new java.util.concurrent.CompletableFuture<>();
        posted.add(() -> {
            java.util.TreeSet<String> members = new java.util.TreeSet<>();
            VsGame vs = sim.coop == null ? null : sim.coop.vsGame;
            if (vs != null) {
                for (VsGame.Profile profile : vs.profiles.values())
                    if (VsGame.validToken(profile.token)) members.add(profile.token);
            } else members.addAll(coopMembers.keySet());
            answer.complete(members);
        });
        try { return answer.get(5, java.util.concurrent.TimeUnit.SECONDS); }
        catch (Exception unavailable) { return null; }
    }

    /** A co-op galaxy has no list of civilizations, so remember which signed-in accounts have played in it. */
    private void rememberCoopMembers() {
        if (net == null || sim.coop == null || sim.coop.vsGame != null) return;
        boolean changed = false;
        for (Net.Peer peer : net.peers)
            if (peer.alive && peer.id > 0 && peer.nagAuthenticated && VsGame.validToken(peer.token)
                    && !peer.name.equals(coopMembers.put(peer.token, peer.name))) changed = true;
        if (changed) sim.prefs().edit().putString("server.coopMembers",
                new org.json.JSONObject(coopMembers).toString()).apply();
    }

    private void loadCoopMembers() {
        coopMembers.clear();
        try {
            org.json.JSONObject saved = new org.json.JSONObject(sim.prefs().getString("server.coopMembers", "{}"));
            for (String token : saved.keySet()) if (VsGame.validToken(token)) coopMembers.put(token, saved.getString(token));
        } catch (RuntimeException damaged) {
            System.err.println("[chat] The list of co-op members could not be read");
        }
    }

    private String listMods() {
        ModManager mm = ModManager.get();
        if (mm == null || !opt.modsEnabled) return "Mods are disabled on this server.";
        StringBuilder sb = new StringBuilder("Active mods (").append(mm.activeMods().size()).append("):");
        for (ModContainer c : mm.activeMods()) {
            sb.append("\n- ").append(c.manifest.name()).append(" v").append(c.manifest.version())
                    .append(" [").append(c.manifest.side()).append("] ")
                    .append(c.isSigned() ? "SIGNED" : "UNSIGNED");
            if (mm.isolator().isIsolated(c.id())) sb.append(" STOPPED: ").append(mm.isolator().lastError(c.id()));
        }
        for (ModContainer c : mm.discoveredMods()) if (!mm.isActive(c.id())) sb.append("\n- ").append(c.id()).append(" is off: ").append(c.statusMessage);
        return sb.toString();
    }

    private String reloadMods() {
        ModManager mm = ModManager.get();
        if (mm == null || !opt.modsEnabled) return "Mods are disabled on this server.";
        mm.deactivateWorldMods();
        int count = mm.scanInstalledMods().size();
        mm.activateForWorldSlot(sim.currentSlot);
        sim.modsLoaded();
        if (sim.coop != null) sim.coop.share.changed();
        return "Reloaded server mods (" + mm.activeMods().size() + " active / " + count + " found).";
    }

    /** Host-only persistent policy. Approval requires the exact fingerprint shown by list. */
    private String serverOverrideCommand(String input) {
        var mm=ModManager.get();if(mm==null)return "Error: mods are disabled";
        var r=mm.registries();
        var args=input.trim().split("\\s+");
        if(args.length==3&&args[2].equals("list")){
            var out=new StringBuilder("Server override proposals:");
            var grants=r.serverOverrideGrants();
            for(var p:r.overrideProposals())out.append("\n").append(p.owner()).append(" ").append(p.key()).append(" ").append(p.fingerprint()).append(" ").append(p.description()).append(" ").append((p.owner()+"|"+p.fingerprint()).equals(grants.get(p.key()))?"[approved]":"[not approved]");
            for(var e:grants.entrySet())out.append("\nGrant: ").append(e.getKey()).append(" ").append(e.getValue());
            return out.toString();
        }
        String previous=r.serverOverridePolicyJson();boolean changed=false;
        if(args.length==6&&args[2].equals("approve")){
            for(var p:r.overrideProposals())if(p.owner().equals(args[3])&&p.key().equals(args[4])&&p.fingerprint().equals(args[5])){
                changed=r.approveServerOverride(p);break;
            }
        }else if(args.length==4&&args[2].equals("revoke"))changed=r.revokeServerOverride(args[3]);
        else return "Usage: mods override list | approve <modId> <key> <sha256> | revoke <key>";
        if(!changed)return "Error: override not found, already granted, or conflicting; revoke the existing grant first.";
        if(!sim.prefs().edit().putString("mods.serverOverridePolicy",r.serverOverridePolicyJson()).commit()){
            r.loadServerOverridePolicy(previous);return "Error: could not persist override policy";
        }
        if(sim.civ!=null&&!"vs".equals(opt.gameMode)){sim.civ.refreshMods();VanillaContent.settleStart(sim.civ);}
        return "Server override policy saved.";
    }

    private String adminOnGameThread(String input) {
        if ("mods reload".equals(input)) return reloadMods();
        if (input == null) return "empty command";
        if(input.startsWith("mods override "))return serverOverrideCommand(input);
        String[] args = input.trim().replaceFirst("^/","").split("\\s+");
        if (args.length < 1 || args[0].isBlank()) return "empty command";
        switch (args[0].toLowerCase(java.util.Locale.ROOT)) {
            case "help": return "help, say <message>, stop, start, restart, /op <username>, /deop <username>, /ops, status, players, pause, resume, speed [0.25|0.5|0.75|1|1.5|2|4], save, backup, kick <id or name> [reason], ban <id or name> [reason], unban <name>, bans, mods, alliances, wars, war <a> <b> [alliance], peace <a> <b>, reset confirm";
            case "status": return "galaxy=" + galaxyName() + " code=" + code() + " players=" + players()
                    + "/" + opt.maxPlayers + " mode=" + opt.gameMode + " paused=" + sim.paused
                    + " speed=" + SimView.CIV_SPEEDS[sim.speedIdx] + "x day=" + gameDays();
            case "players": return roster().isEmpty() ? "(no players)" : String.join("\n", roster());
            case "op":return args.length==2?adminOperator(args[1],true):"usage: /op <username>";
            case "deop":return args.length==2?adminOperator(args[1],false):"usage: /deop <username>";
            case "ops":return serverOperators==null?"(none)":
                (serverOperators.names().isEmpty()?"(none)":String.join(", ",serverOperators.names()));
            case "say": {
                String spoken = input.trim().replaceFirst("^/", "").substring(3).trim();
                return spoken.isEmpty() ? "usage: say <message>" : say(spoken);
            }
            case "pause":
                sim.paused = true;
                if (sim.coop != null) sim.coop.timeChanged();
                return "galaxy paused";
            case "resume":
                sim.paused = false;
                pausedForEmpty = false;
                if (sim.coop != null) sim.coop.timeChanged();
                return "galaxy resumed";
            case "speed":
                if (args.length != 2) return "usage: speed <0.25|0.5|0.75|1|1.5|2|4>";
                try {
                    double requested = Double.parseDouble(args[1]);
                    for (int i = 0; i < SimView.CIV_SPEEDS.length; i++)
                        if (Math.abs(SimView.CIV_SPEEDS[i] - requested) < 0.000001) {
                            sim.speedIdx = i;
                            if (sim.coop != null) sim.coop.timeChanged();
                            return "speed set to " + args[1] + "x";
                        }
                } catch (NumberFormatException ignored) { }
                return "invalid speed: use 0.25, 0.5, 0.75, 1, 1.5, 2 or 4";
            case "save":
                return save() ? "galaxy and diplomacy saved" : "error: the galaxy could not be saved, see the log";
            case "backup":
                save();
                try { return "backup created: " + backup().toAbsolutePath(); }
                catch (java.io.IOException ex) { return "backup failed: " + ex.getMessage(); }
            case "kick":
            case "ban":
            case "unban":
            case "bans":
                return sim.coop == null ? "the server is starting" : HostBans.command(sim, sim.coop, input.trim().replaceFirst("^/", ""));
            case "mods": return listMods();
            case "alliances":
                return sim.coop != null && sim.coop.vsGame != null
                        ? sim.coop.vsGame.alliancesSummary() : "not a VS. server";
            case "wars":
                return sim.coop != null && sim.coop.vsGame != null
                        ? sim.coop.vsGame.warsSummary() : "not a VS. server";
            case "war":
                if (args.length < 3 || args.length > 4) return "usage: war <player-id> <player-id> [alliance]";
                if (sim.coop == null || sim.coop.vsGame == null) return "not a VS. server";
                try {
                    return sim.coop.vsGame.declareWar(Integer.parseInt(args[1]),
                            Integer.parseInt(args[2]), args.length == 4 && args[3].equalsIgnoreCase("alliance"))
                            ? "war declared" : "war rejected: check IDs and alliance membership";
                } catch (NumberFormatException ignored) { return "invalid player IDs"; }
            case "peace":
                if (args.length != 3) return "usage: peace <player-id> <player-id>";
                if (sim.coop == null || sim.coop.vsGame == null) return "not a VS. server";
                try {
                    return sim.coop.vsGame.adminPeace(Integer.parseInt(args[1]), Integer.parseInt(args[2]))
                            ? "peace declared" : "no active war for those players";
                } catch (NumberFormatException ignored) { return "invalid player IDs"; }
            default: {
                String verb = args[0].toLowerCase(java.util.Locale.ROOT), line = input.trim();
                String reply = PlayerHooks.on.run(null, true, verb, line.startsWith("/") ? line : "/" + line);
                return reply != null ? reply : "unknown command: " + args[0] + " (use help)";
            }
        }
    }

    /** All state remains in the active data directory; backups are stored alongside it. */
    public void clearExportedGalaxy() throws java.io.IOException {
        ServerGalaxyFiles.clearExports();
    }

    public java.nio.file.Path backup() throws java.io.IOException {
        java.nio.file.Path data = java.nio.file.Path.of(System.getProperty("solarsim.data.dir")).toAbsolutePath().normalize();
        if (!java.nio.file.Files.isDirectory(data)) throw new java.io.IOException("Data directory missing: " + data);
        // The data folder is owned by the unprivileged game service, while its
        // parent may be root-owned (as on Centauri). Keep backups inside the
        // service-owned folder and exclude them from subsequent archives.
        java.nio.file.Path dest = data.resolve("backups");
        java.nio.file.Files.createDirectories(dest);
        if (java.nio.file.Files.isSymbolicLink(dest))
            throw new java.io.IOException("Backup directory may not be a symlink: " + dest);
        // Backups contain private account-registration and world files. Never expose them
        // through the default group/world-readable file permissions on Linux.
        try { java.nio.file.Files.setPosixFilePermissions(dest,
                java.nio.file.attribute.PosixFilePermissions.fromString("rwx------")); }
        catch (UnsupportedOperationException ignored) { /* Windows uses directory ACLs */ }
        String name = "galaxy-" + java.time.format.DateTimeFormatter.ofPattern("yyyyMMdd-HHmmss-SSS")
                .withZone(java.time.ZoneOffset.UTC).format(java.time.Instant.now()) + "-"
                + java.util.UUID.randomUUID().toString().substring(0, 8) + ".zip";
        java.nio.file.Path output = dest.resolve(name);
        try { java.nio.file.Files.createFile(output,
                java.nio.file.attribute.PosixFilePermissions.asFileAttribute(
                        java.nio.file.attribute.PosixFilePermissions.fromString("rw-------"))); }
        catch (UnsupportedOperationException unsupported) { java.nio.file.Files.createFile(output); }
        try (java.util.zip.ZipOutputStream zip = new java.util.zip.ZipOutputStream(
                java.nio.file.Files.newOutputStream(output, java.nio.file.StandardOpenOption.WRITE));
             java.util.stream.Stream<java.nio.file.Path> entries = java.nio.file.Files.walk(data)) {
            for (java.nio.file.Path p : (Iterable<java.nio.file.Path>) entries::iterator) {
                if (p.startsWith(dest) || !java.nio.file.Files.isRegularFile(p) ||
                        java.nio.file.Files.isSymbolicLink(p)) continue;
                String path = data.relativize(p).toString().replace('\\', '/');
                zip.putNextEntry(new java.util.zip.ZipEntry(path));
                java.nio.file.Files.copy(p, zip);
                zip.closeEntry();
            }
        } catch (java.io.IOException ex) {
            java.nio.file.Files.deleteIfExists(output);
            throw ex;
        }
        // A successful reset requires a readable, nonempty backup, never just
        // a zero-byte file that happens to exist at the destination.
        try (java.util.zip.ZipFile verify = new java.util.zip.ZipFile(output.toFile())) {
            if (!verify.entries().hasMoreElements())
                throw new java.io.IOException("Backup has no files: " + output);
        } catch (java.io.IOException ex) {
            java.nio.file.Files.deleteIfExists(output);
            throw ex;
        }
        return output;
    }

    private java.io.File modsFolder() {
        return opt.modsDir != null && !opt.modsDir.isBlank() ? new java.io.File(opt.modsDir)
                : java.nio.file.Path.of(System.getProperty("solarsim.data.dir", "solarsim-server-data")).resolve("mods").toFile();
    }

    private java.io.File[] modArchives() {
        JvmArchiveReader.install();
        java.util.List<java.io.File> all = new java.util.ArrayList<>();
        for (java.io.File dir : new java.io.File[]{modsFolder(), opt.modDevDir == null || opt.modDevDir.isBlank() ? null : new java.io.File(opt.modDevDir)}) {
            java.io.File[] in = dir == null ? null : dir.listFiles();
            if (in != null) all.addAll(java.util.Arrays.asList(in));
        }
        return all.toArray(new java.io.File[0]);
    }

    private void initServerMods(java.nio.file.Path data) {
        if (!opt.modsEnabled) return;
        JvmArchiveReader.install();
        java.io.File modsDir = modsFolder();
        java.io.File cacheDir = data.resolve("cache/server-mods").toFile();
        java.util.List<java.io.File> devDirs = new java.util.ArrayList<>();
        if (opt.modDevDir != null && !opt.modDevDir.isBlank()) devDirs.add(new java.io.File(opt.modDevDir));
        JvmModBackend backend = new JvmModBackend(
                ModPlatform.SERVER, modsDir, cacheDir, devDirs, null, null);
        ModManager mgr = new ModManager(backend);
        mgr.attachPrefs(sim.prefs(), sim.prefs());
        mgr.registries().loadServerOverridePolicy(sim.prefs().getString("mods.serverOverridePolicy",""));
        java.util.Set<String> pins = new java.util.HashSet<>();
        if (opt.modsTrustedMods != null && !opt.modsTrustedMods.isBlank()) {
            for (String p : opt.modsTrustedMods.split(",")) if (!p.isBlank()) pins.add(p.trim());
        }
        mgr.setTrustedModPins(pins);
        java.util.Set<String> allowedHosts = new java.util.HashSet<>();
        if (opt.modsAllowedHttpHosts != null && !opt.modsAllowedHttpHosts.isBlank()) {
            for (String h : opt.modsAllowedHttpHosts.split(",")) if (!h.isBlank()) allowedHosts.add(h.trim());
        }
        final ModHttpClient httpClient = allowedHosts.isEmpty()
                ? null : JvmModBackend.createServerHttpClient(allowedHosts);
        ServerModPolicy policy = opt.modsPolicy;
        mgr.setBlockedMods(policy.blocked);
        mgr.setCommandRules(policy.commands);
        mgr.setPermissions(policy::allows);
        mgr.scheduler().setLimit(policy.maxTasks);
        mgr.isolator().setBudget(policy.maxTickMs);
        ModManager.install(mgr);
        ((ModPlayers) PlayerHooks.on).dedicate(sim, new ModPlayers.Dedicated() {
            @Override public String name() { return opt.name == null || opt.name.isBlank() ? "SolarSim Server" : opt.name; }
            @Override public boolean operator(Net.Peer p) { return serverOperators != null && serverOperators.isOperator(p); }
            @Override public void say(String text) { if (net != null) DedicatedHost.this.say(text == null ? "" : text); }
            @Override public void save() { DedicatedHost.this.save(); }
            @Override public ModHttpClient http() { return httpClient; }
        });
        int found = mgr.scanInstalledMods().size();
        mgr.activateForWorldSlot(sim.currentSlot);
        SolarSimLog.log("Server", "INFO", "Mods initialized: " + mgr.activeMods().size() + " active / " + found + " discovered");
    }

    double gameDays() {
        return sim == null || sim.civ == null ? 0 : sim.civ.day;
    }
}
