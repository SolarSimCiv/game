package net.notaglitch.SolarSim;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import android.content.Context;
import android.content.FileSharedPreferences;
import android.content.SharedPreferences;

import java.io.BufferedReader;
import java.io.File;
import java.io.InputStreamReader;
import java.io.OutputStream;
import java.net.InetSocketAddress;
import java.net.Socket;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.ConcurrentLinkedQueue;

import org.junit.AfterClass;
import org.junit.BeforeClass;
import org.junit.Test;

/**
 * The relay's server list and a dedicated game, end to end in one JVM: a relay on 47730 (its panel takes 47731),
 * the dedicated host hosting through it, and flat players (SimView on the desktop shims) finding and joining it.
 */
public class DedicatedServerTest {
    static int PORT;
    static String RELAY;
    static File data;

    @BeforeClass
    public static void relay() throws Exception {
        if (PORT != 0) { // another test class in this process started it; a second one on its port would end the process
            System.setProperty("solarsim.data.dir", data.getAbsolutePath());
            return;
        }
        // GitHub runners can already be using fixed ports; reserve a free adjacent
        // relay/panel pair instead of hard-coding 47730/47731.
        for (int attempt = 0; attempt < 40 && PORT == 0; attempt++) {
            try (java.net.ServerSocket gateway = new java.net.ServerSocket(0,0,
                    java.net.InetAddress.getByName("127.0.0.1"))) {
                int candidate=gateway.getLocalPort();
                if (candidate >= 65534) continue;
                try (java.net.ServerSocket panel=new java.net.ServerSocket(candidate+1,0,
                        java.net.InetAddress.getByName("127.0.0.1"))) {
                    PORT=candidate;
                } catch (java.io.IOException occupied) { /* try another pair */ }
            }
        }
        if (PORT == 0) throw new AssertionError("No free adjacent relay and panel ports");
        RELAY="127.0.0.1:"+PORT;
        data = new File("build/dedicated-test-data");
        deleteTree(data);
        data.mkdirs();
        System.setProperty("solarsim.data.dir", data.getAbsolutePath());
        System.setProperty("solarsim.silent", "true");
        System.setProperty("java.awt.headless", "true");
        Thread t = new Thread(() -> {
            try {
                // the relay is in the default package: reach it by name
                Class.forName("SolarSimRelay").getMethod("main", String[].class).invoke(null, (Object) new String[]{String.valueOf(PORT), "--no-browser", "--no-upnp", "--public-relay"});
            } catch (Exception e) {
                throw new RuntimeException(e);
            }
        }, "test-relay");
        t.setDaemon(true);
        t.start();
        for (int i = 0; i < 100; i++) {
            try (Socket s = new Socket()) {
                s.connect(new InetSocketAddress("127.0.0.1", PORT), 200);
                return;
            } catch (java.io.IOException e) {
                Thread.sleep(100);
            }
        }
        throw new AssertionError("relay didn't start");
    }

    @AfterClass
    public static void done() {
        Net.stop();
    }

    // ------------------------------------------------------------------ relay protocol

    /** sends one line, reads the reply lines until END (or the first line when it isn't a list) */
    static List<String> ask(Socket s, String line, boolean list) throws Exception {
        OutputStream o = s.getOutputStream();
        o.write((line + "\n").getBytes(StandardCharsets.UTF_8));
        o.flush();
        s.setSoTimeout(5000);
        BufferedReader in = new BufferedReader(new InputStreamReader(s.getInputStream(), StandardCharsets.UTF_8));
        List<String> out = new ArrayList<>();
        while (true) {
            String l = in.readLine();
            if (l == null) break;
            out.add(l);
            if (!list || l.equals("END")) break;
        }
        return out;
    }

    static List<String> list() throws Exception {
        try (Socket s = new Socket("127.0.0.1", PORT)) {
            return ask(s, "SSCIVR1 LIST", true);
        }
    }

    /** Asks the relay every two seconds, as it answers only 30 list requests a minute. */
    static boolean becomesListed(List<Player> ps, String code, boolean wanted) throws Exception {
        for (int i = 0; i < 8; i++) {
            pump(ps, 2000, () -> false);
            if ((gameLine(code) != null) == wanted) return true;
        }
        return false;
    }

    static String gameLine(String code) throws Exception {
        for (String l : list()) if (l.startsWith("GAME " + code + "|")) return l;
        return null;
    }

    @Test
    public void relayPublicRoomListingIsOptIn() throws Exception {
        Class<?> relay = Class.forName("SolarSimRelay");
        java.lang.reflect.Field mode = relay.getDeclaredField("publicRelay");
        mode.setAccessible(true);
        boolean initial = mode.getBoolean(null);
        try {
            mode.setBoolean(null, false);
            assertEquals("PRIVATE", list().get(0));
        } finally {
            mode.setBoolean(null, initial);
        }
    }

    @Test
    public void listShowsOnlyPublicRoomsWithCleanInfo() throws Exception {
        try (Socket pub = new Socket("127.0.0.1", PORT); Socket priv = new Socket("127.0.0.1", PORT); Socket old = new Socket("127.0.0.1", PORT)) {
            String pubRoom = ask(pub, "SSCIVR1 HOST PUBLIC", false).get(0);
            String privRoom = ask(priv, "SSCIVR1 HOST", false).get(0);
            assertTrue(pubRoom, pubRoom.startsWith("ROOM "));
            assertTrue(privRoom, privRoom.startsWith("ROOM "));
            String pubCode = pubRoom.substring(5), privCode = privRoom.substring(5);
            // an INFO line with a separator, a control character, an unknown key and an overlong name
            String longName = "N".repeat(200);
            pub.getOutputStream().write(("INFO name=Ann's|Galaxy\u0001\thost=Ann\tplayers=2\tmax=4\tproto=31\tmode=civ\tlocked=1\tevil=yes\n").getBytes(StandardCharsets.UTF_8));
            pub.getOutputStream().flush();
            Thread.sleep(300);
            String g = gameLine(pubCode);
            assertNotNull("public room listed", g);
            assertEquals("GAME " + pubCode + "|Ann'sGalaxy|Ann|2|4|31|civ|L|", g); // local host has no public region
            assertNull("private room not listed", gameLine(privCode));
            // names are cut short, and an old app's plain HOST with a wanted code still works
            pub.getOutputStream().write(("INFO name=" + longName + "\n").getBytes(StandardCharsets.UTF_8));
            pub.getOutputStream().flush();
            Thread.sleep(300);
            String[] f = gameLine(pubCode).substring(5).split("\\|", -1);
            assertEquals(40, f[1].length()); // SolarSimRelay.INFO_FIELD_MAX
            String oldRoom = ask(old, "SSCIVR1 HOST", false).get(0);
            assertTrue(oldRoom, oldRoom.startsWith("ROOM "));
        }
    }

    // ------------------------------------------------------------------ the dedicated game

    /** a flat player: SimView on the shims, with its own prefs file, ticked by the test thread */
    static final class Player {
        final ConcurrentLinkedQueue<Runnable> posted = new ConcurrentLinkedQueue<>();
        final SimView sim;
        /** what this player types into the next text prompt */
        volatile String answer;
        /** the first time in a VS galaxy: start at once with the chosen species, near this friend ("" = anywhere), or wait in the menu */
        String startNear = "";
        boolean holdSetup;

        Player(final String tag) {
            Context c = new Context() {
                @Override
                public SharedPreferences getSharedPreferences(String name, int mode) {
                    return FileSharedPreferences.open(tag + "-" + name);
                }
            };
            sim = new SimView(c);
            sim.poster = posted::add;
            sim.setHost(new SimView.Host() {
                public void editText(String a, String b, SimView.TextCallback cb) {
                    if (answer != null) cb.done(answer);
                }

                public void editNumber(String a, String b, SimView.TextCallback cb) {
                }

                public void netLock(boolean on) {
                }

                public void quit() {
                }
            });
            sim.desktopSetSize(1280, 720);
        }

        void tick() {
            Runnable r;
            while ((r = posted.poll()) != null) r.run();
            sim.tickSimulation();
            if (sim.vsSetup && !holdSetup) {
                sim.vsSpawnFriend = startNear;
                sim.startVsCivilization();
            }
        }

        boolean joined() {
            return sim.coop != null && sim.coop.started && sim.civ != null && sim.galaxy != null;
        }
    }

    interface Cond {
        boolean ok();
    }

    /** hyperlane jumps between two systems, or -1 */
    static int hops(int[][] lanes, int from, int to) {
        int[] d = new int[lanes.length];
        java.util.Arrays.fill(d, -1);
        java.util.ArrayDeque<Integer> q = new java.util.ArrayDeque<>();
        d[from] = 0;
        q.add(from);
        while (!q.isEmpty()) {
            int at = q.poll();
            if (at == to) return d[at];
            for (int n : lanes[at]) if (d[n] < 0) { d[n] = d[at] + 1; q.add(n); }
        }
        return -1;
    }

    static boolean pump(List<Player> ps, long ms, Cond c) throws InterruptedException {
        long end = System.currentTimeMillis() + ms;
        while (System.currentTimeMillis() < end) {
            for (Player p : ps) p.tick();
            if (c.ok()) return true;
            Thread.sleep(16);
        }
        return c.ok();
    }

    static Net.Found find(String code) {
        for (Net.Found g : Net.listRelay(RELAY, 4000)) if (g.relayCode.equals(code)) return g;
        return null;
    }

    @Test
    public void playersFindJoinAndShareADedicatedGame() throws Exception {
        DedicatedHost.Options o = new DedicatedHost.Options();
        o.relay = RELAY;
        o.accountRequired = false; o.offlineRegistration = false; // legacy offline admission test
        o.name = "Test Galaxy";
        o.password = "orbit";
        o.gameMode = "coop"; // regression verifies original shared-civilization mode
        o.seed = 4242;
        o.newGalaxy = true;
        o.maxPlayers = 4; // exercise configurable dedicated capacity at a small, fast test size
        o.pauseWhenEmpty = true; // this case verifies the optional legacy empty-room pause
        DedicatedHost host = new DedicatedHost(o);
        host.start();
        long t0 = System.currentTimeMillis();
        while (host.code().isEmpty() && System.currentTimeMillis() - t0 < 10000) Thread.sleep(50);
        final String code = host.code();
        assertTrue("got a room code", Net.isRelayCode(code));

        // 1. the browser finds it: dedicated, locked, nobody in, the current version
        Net.Found g = find(code);
        assertNotNull("listed", g);
        assertTrue(g.dedicated);
        assertTrue(g.locked);
        assertEquals(0, g.players);
        assertEquals(Net.PROTO, g.proto);
        assertEquals("Test Galaxy", g.name);
        assertEquals(4, g.max);
        Thread.sleep(500);
        assertTrue("paused while empty", host.idle());
        double idleDays = host.gameDays();

        // 2. a wrong password is refused and takes no seat
        final Player a = new Player("pa");
        List<Player> ps = new ArrayList<>();
        ps.add(a);
        a.sim.joinRelayAt(g.relay, g.relayCode, "nope", g.name);
        pump(ps, 4000, () -> false);
        assertNull("wrong password refused", a.sim.coop);
        assertEquals(0, host.players());

        // 3. the right one gets seat 1, the galaxy and the shared civilisation
        a.sim.joinRelayAt(g.relay, g.relayCode, "orbit", g.name);
        assertTrue("player A joined", pump(ps, 30000, a::joined));
        assertEquals(1, a.sim.coop.net.myId);
        assertEquals("Test Galaxy", a.sim.galaxy.name);
        assertEquals("Player 1", Hub.pname(a.sim.coop.net.myId));
        assertTrue("A sees a dedicated server", Net.hostIsServer);
        assertTrue(pump(ps, 5000, () -> host.players() == 1));
        assertEquals(1, find(code).players);

        // 4. with someone in, the galaxy runs again and the economy advances on the server
        assertTrue("unpaused for a player", pump(ps, 5000, () -> !host.idle()));
        assertTrue("server days advance", pump(ps, 20000, () -> host.gameDays() > idleDays + 0.5));
        assertTrue("A follows the server's calendar", pump(ps, 10000, () -> Math.abs(a.sim.civ.day - host.gameDays()) < 30));

        // 5. four people fit (seats 1..4); a fifth is turned away
        List<Player> more = new ArrayList<>();
        for (int i = 2; i <= 4; i++) {
            Player p = new Player("p" + i);
            more.add(p);
            ps.add(p);
            p.sim.joinRelayAt(g.relay, g.relayCode, "orbit", g.name);
        }
        assertTrue("four players in", pump(ps, 60000, () -> {
            for (Player p : more) if (!p.joined()) return false;
            return host.players() == 4;
        }));
        java.util.HashSet<Integer> seats = new java.util.HashSet<>();
        for (Player p : ps) seats.add(p.sim.coop.net.myId);
        assertEquals(new java.util.HashSet<>(java.util.Arrays.asList(1, 2, 3, 4)), seats);
        assertEquals(4, host.roster().size());
        assertTrue("client receives a live roster", pump(ps, 5000, () -> a.sim.coop.net.roster().size() == 4));
        assertEquals(4, a.sim.coop.net.maxPlayers);
        final Player e = new Player("p5");
        ps.add(e);
        e.sim.joinRelayAt(g.relay, g.relayCode, "orbit", g.name);
        pump(ps, 5000, () -> false);
        assertNull("fifth refused", e.sim.coop);
        ps.remove(e);
        assertEquals(4, host.players());

        // 6. the panel's kick sends a player away
        int kicked = more.get(2).sim.coop.net.myId;
        assertTrue(host.kick(kicked));
        assertTrue("kicked player left", pump(ps, 10000, () -> more.get(2).sim.coop == null && host.players() == 3));

        // 7. everyone leaves: it pauses again
        for (Player p : ps) if (p.sim.coop != null) p.sim.leaveCoop();
        assertTrue("empty again", pump(ps, 10000, () -> host.players() == 0));
        assertTrue("paused again", pump(ps, 5000, host::idle));

        // 8. a restart keeps the galaxy and the room code
        host.stop();
        assertFalse(host.isRunning());
        DedicatedHost.Options o2 = new DedicatedHost.Options();
        o2.relay = RELAY;
        o2.accountRequired = false; o2.offlineRegistration = false; // legacy offline admission test
        o2.password = "orbit";
        o2.gameMode = "coop";
        DedicatedHost again = new DedicatedHost(o2);
        again.start();
        t0 = System.currentTimeMillis();
        while (again.code().isEmpty() && System.currentTimeMillis() - t0 < 10000) Thread.sleep(50);
        assertEquals("same room code after a restart", code, again.code());
        assertEquals("Test Galaxy", again.galaxyName());
        assertTrue("galaxy kept its progress", again.gameDays() >= host.gameDays() - 1);
        again.stop();
    }

    @Test
    public void scheduledRemoteLaunchProcessesWhenEmptyAndRestoresOriginalScene() throws Exception {
        DedicatedHost.Options o = new DedicatedHost.Options();
        o.relay = RELAY;
        o.accountRequired = false;
        o.offlineRegistration = false;
        o.gameMode = "coop";
        o.name = "Unattended launch test";
        o.seed = 556177;
        o.newGalaxy = true;
        o.pauseWhenEmpty = false;
        DedicatedHost host = new DedicatedHost(o);
        host.start();
        try {
            java.util.concurrent.CompletableFuture<Object[]> setup =
                new java.util.concurrent.CompletableFuture<>();
            host.posted.add(() -> {
                int original = host.sim.currentSystem.index;
                Galaxy.StarSys remote = null;
                for (Galaxy.StarSys system : host.sim.galaxy.systems)
                    if (system.index != original && !system.planets.isEmpty()) {
                        remote = system; break;
                    }
                if (remote == null) {
                    setup.completeExceptionally(new AssertionError("No remote system with planets"));
                    return;
                }
                LaunchQueue.Plan order = LaunchQueue.add(host.sim.civ, remote.index,
                        "No Such Spaceport", Civ.K_SURVEY, remote.planets.get(0).name,
                        host.sim.civ.day);
                if (order == null) {
                    setup.completeExceptionally(new AssertionError("Couldn't enqueue order"));
                    return;
                }
                setup.complete(new Object[]{original, order.id, host.sim.civ.crafts.size()});
            });
            Object[] created = setup.get(5, java.util.concurrent.TimeUnit.SECONDS);
            int original = (Integer) created[0], planId = (Integer) created[1];
            int initialCrafts = (Integer) created[2];
            boolean completed = false;
            long deadline = System.currentTimeMillis() + 12000;
            while (System.currentTimeMillis() < deadline) {
                java.util.concurrent.CompletableFuture<Object[]> answer =
                    new java.util.concurrent.CompletableFuture<>();
                host.posted.add(() -> {
                    LaunchQueue.Plan order = null;
                    for (LaunchQueue.Plan p : host.sim.civ.launchPlans)
                        if (p.id == planId) { order = p; break; }
                    answer.complete(new Object[]{
                        order == null ? -1 : order.state,
                        host.sim.currentSystem.index, host.sim.civ.crafts.size(),
                        order == null ? "" : order.note
                    });
                });
                Object[] state = answer.get(3, java.util.concurrent.TimeUnit.SECONDS);
                if ((Integer)state[0] == LaunchQueue.BLOCKED &&
                    (Integer)state[1] == original) {
                    // A failed unattended launch does not spend resources or leave the
                    // host on a different star system while players reconnect.
                    assertEquals("blocked launch must not create or charge for a craft",
                            initialCrafts, ((Integer)state[2]).intValue());
                    assertTrue(((String)state[3]).contains("Launch site"));
                    completed = true;
                    break;
                }
                Thread.sleep(60);
            }
            assertTrue("remote scheduled order should run and restore the host scene", completed);
        } finally {
            host.stop();
        }
    }

    @Test
    public void galaxyMapShowsPublicTerritoryButProtectsInteriorsAndPeacefulVisitation() throws Exception {
        DedicatedHost.Options o = new DedicatedHost.Options();
        o.relay=RELAY;o.accountRequired=false;o.offlineRegistration=false;o.gameMode="vs";o.newGalaxy=true;
        o.name="Territory privacy test";o.seed=4513;
        DedicatedHost host=new DedicatedHost(o);
        host.start();
        try {
            final String alphaId="map-alpha",betaId="map-beta";
            final String alphaToken=java.util.UUID.nameUUIDFromBytes(
                ("nag:"+alphaId).getBytes(StandardCharsets.UTF_8)).toString();
            final String betaToken=java.util.UUID.nameUUIDFromBytes(
                ("nag:"+betaId).getBytes(StandardCharsets.UTF_8)).toString();
            java.util.concurrent.CompletableFuture<Integer> setup=new java.util.concurrent.CompletableFuture<>();
            host.posted.add(()->{
                try{
                    VsGame vs=host.sim.coop.vsGame;
                    assertNotNull(vs);
                    java.util.ArrayList<Galaxy.StarSys> homeCandidates=new java.util.ArrayList<>();
                    for(Galaxy.StarSys s:host.sim.galaxy.systems){
                        if(CivView.ensureHome(s,null,0)!=null)homeCandidates.add(s);
                        if(homeCandidates.size()==2)break;
                    }
                    assertEquals(2,homeCandidates.size());
                    Galaxy.StarSys a=homeCandidates.get(0),b=homeCandidates.get(1);
                    Galaxy.Planet aw=CivView.ensureHome(a,null,0);
                    Galaxy.Planet bw=CivView.ensureHome(b,null,0);
                    Civ ac=Civ.found(a.index,a.name,aw.name,aw.type,0);
                    Civ bc=Civ.found(b.index,b.name,bw.name,bw.type,0);
                    ac.fog=true;bc.fog=true;
                    ac.seen.add(b.index); // Remote sightings alone are NOT a physical visit.
                    vs.profiles.put(alphaToken,new VsGame.Profile(alphaToken,ac,"Alpha Civilization"));
                    vs.profiles.put(betaToken,new VsGame.Profile(betaToken,bc,"Beta Civilization"));
                    setup.complete(b.index);
                }catch(Throwable e){setup.completeExceptionally(e);}
            });
            int target=setup.get(15,java.util.concurrent.TimeUnit.SECONDS);
            java.util.function.Function<String,org.json.JSONObject> system=user->{
                org.json.JSONObject map=new org.json.JSONObject(host.galaxyMapSnapshot(user));
                return map.getJSONArray("systems").getJSONObject(target);
            };
            org.json.JSONObject guest=system.apply(null);
            assertFalse("Guest cannot see an occupied system interior",guest.getBoolean("known"));
            assertEquals("Beta Civilization",
                guest.getJSONArray("territory").getJSONObject(0).getString("name"));
            assertEquals("The stellar label is public",guest.getString("name"),
                host.sim.galaxy.systems.get(target).name);
            assertFalse("No planets leaked to guest",guest.has("planets"));
            assertFalse("No stellar details leaked to guest",guest.has("kind"));
            assertTrue("A star's light can be seen by anyone",guest.getString("color").matches("#[0-9a-f]{6}"));
            assertEquals("A home world reaches furthest, as on the game's map",CivView.INF_HOME,
                guest.getJSONArray("territory").getJSONObject(0).getFloat("reach"),0f);
            org.json.JSONObject unknown=system.apply("some-other-nag-account");
            assertFalse(unknown.getBoolean("known"));
            org.json.JSONObject owner=system.apply(betaId);
            assertTrue("Own civilization sees its interior",owner.getBoolean("known"));
            assertEquals("owner",owner.getString("visibility"));
            assertTrue(owner.getJSONArray("planets").length()>=1);
            assertEquals(1,owner.getJSONArray("colonies").length());
            assertFalse("Remote sightings must not reveal private orbits",
                system.apply(alphaId).getBoolean("known"));
            java.util.concurrent.CompletableFuture<Void> arrival=new java.util.concurrent.CompletableFuture<>();
            host.posted.add(()->{
                host.sim.coop.vsGame.profiles.get(alphaToken).civ.visited.add(target);
                arrival.complete(null);
            });
            arrival.get(10,java.util.concurrent.TimeUnit.SECONDS);
            org.json.JSONObject visitor=system.apply(alphaId);
            assertTrue("Peaceful physically visited layout is visible",visitor.getBoolean("known"));
            assertEquals("visited",visitor.getString("visibility"));
            assertTrue(visitor.has("planets"));
            assertFalse("Visitors do not see owner colony populations",visitor.has("colonies"));
            java.util.concurrent.CompletableFuture<Void> war=new java.util.concurrent.CompletableFuture<>();
            host.posted.add(()->{
                try{
                    VsGame v=host.sim.coop.vsGame;
                    v.wars.add(VsGame.key(alphaToken,betaToken));
                    v.aggressions.add(alphaToken+"~"+betaToken);
                    v.persist();
                    war.complete(null);
                }catch(Throwable e){war.completeExceptionally(e);}
            });
            war.get(10,java.util.concurrent.TimeUnit.SECONDS);
            assertFalse("Active invader is denied exploration-based access",
                system.apply(alphaId).getBoolean("known"));
            java.util.concurrent.CompletableFuture<Void> peace=new java.util.concurrent.CompletableFuture<>();
            host.posted.add(()->{
                try{
                    VsGame v=host.sim.coop.vsGame;
                    v.wars.clear();peace.complete(null);
                }catch(Throwable e){peace.completeExceptionally(e);}
            });
            peace.get(10,java.util.concurrent.TimeUnit.SECONDS);
            assertFalse("Historic aggressor doesn't regain access after peace",
                system.apply(alphaId).getBoolean("known"));
            java.util.concurrent.CompletableFuture<Void> alliance=new java.util.concurrent.CompletableFuture<>();
            host.posted.add(()->{
                try{
                    VsGame v=host.sim.coop.vsGame;
                    v.alliances.add(VsGame.key(alphaToken,betaToken));
                    alliance.complete(null);
                }catch(Throwable e){alliance.completeExceptionally(e);}
            });
            alliance.get(10,java.util.concurrent.TimeUnit.SECONDS);
            assertTrue("Current alliance grants interior access",
                system.apply(alphaId).getBoolean("known"));
            assertEquals("allied",system.apply(alphaId).getString("visibility"));
            assertFalse("Allies still cannot see secret colony statistics",
                system.apply(alphaId).has("colonies"));
            mapKeepsToWhatEachPlayerMayKnow(host,host.sim.coop.vsGame,betaToken,betaId);
        } finally {host.stop();}
    }

    /** outposts and rigs, and the wormholes someone found, are on their own map only; merged and hazard stars on all */
    private static void mapKeepsToWhatEachPlayerMayKnow(DedicatedHost host,VsGame vs,String token,String account) throws Exception {
        Galaxy g=host.sim.galaxy;
        java.util.concurrent.CompletableFuture<int[]> set=new java.util.concurrent.CompletableFuture<>();
        host.posted.add(()->{
            try{
                Civ civ=vs.profiles.get(token).civ;
                int[] at=new int[4]; int n=0;
                java.util.HashSet<Integer> homes=new java.util.HashSet<>();
                for(VsGame.Profile p:vs.profiles.values())homes.add(p.civ.homeSys);
                for(Galaxy.StarSys s:g.systems)
                    if(n<4&&!homes.contains(s.index)&&!s.merged&&s.hz<0&&!civ.seen.contains(s.index)&&!civ.visited.contains(s.index))at[n++]=s.index;
                Civ.Colony outpost=new Civ.Colony();outpost.sys=at[0];outpost.body="Outpost";civ.colonies.add(outpost);
                Civ.HzRig rig=new Civ.HzRig();rig.sys=at[1];civ.hzRigs.add(rig);
                g.systems.get(at[1]).hz=Hazard.MAGNETAR;
                g.systems.get(at[2]).merged=true;
                g.wormA=new int[]{civ.homeSys,at[2]};g.wormB=new int[]{at[3],at[3]};
                set.complete(at);
            }catch(Throwable e){set.completeExceptionally(e);}
        });
        int[] at=set.get(10,java.util.concurrent.TimeUnit.SECONDS);
        org.json.JSONObject guest=new org.json.JSONObject(host.galaxyMapSnapshot(null)),own=new org.json.JSONObject(host.galaxyMapSnapshot(account));
        for(int i=0;i<2;i++){
            assertEquals(0,guest.getJSONArray("systems").getJSONObject(at[i]).getJSONArray("territory").length());
            assertEquals(i==0?CivView.INF_R:CivView.INF_RIG,own.getJSONArray("systems").getJSONObject(at[i])
                .getJSONArray("territory").getJSONObject(0).getFloat("reach"),0f);
        }
        assertEquals(2,guest.getJSONArray("systems").getJSONObject(at[1]).getInt("hazard"));
        assertTrue(guest.getJSONArray("systems").getJSONObject(at[2]).getBoolean("merged"));
        assertEquals("Undiscovered wormholes stay secret",0,guest.getJSONArray("wormholes").length());
        assertEquals("Only the one whose mouth was found",1,own.getJSONArray("wormholes").length());
    }

    private static boolean mapContainsTerritory(org.json.JSONObject map,String civilization) {
        org.json.JSONArray systems=map.optJSONArray("systems");
        if (systems==null) return false;
        for (int i=0;i<systems.length();i++) {
            org.json.JSONArray territory=systems.getJSONObject(i).optJSONArray("territory");
            if (territory==null) continue;
            for (int j=0;j<territory.length();j++)
                if (civilization.equals(territory.getJSONObject(j).optString("name")))
                    return true;
        }
        return false;
    }

    @Test public void operatorSandboxRequiresVerifiedIdentityAndPersonalCheatOptIn()throws Exception{
        DedicatedHost.Options o=new DedicatedHost.Options();
        o.relay=RELAY;o.gameMode="vs";o.newGalaxy=true;
        o.accountRequired=false;o.offlineRegistration=false;
        o.fogOfWar=true;
        DedicatedHost host=new DedicatedHost(o);
        host.start();
        try(java.net.ServerSocket listener=new java.net.ServerSocket(0);
            java.net.Socket remote=new java.net.Socket("127.0.0.1",listener.getLocalPort());
            java.net.Socket accepted=listener.accept()){
            Net.Peer peer=new Net.Peer(accepted);
            peer.name="VerifiedOperator";
            peer.accountId="immutable-account-for-test";
            peer.nagAuthenticated=true;peer.id=201;
            peer.token=java.util.UUID.nameUUIDFromBytes(
                ("nag:"+peer.accountId).getBytes(StandardCharsets.UTF_8)).toString();
            java.util.concurrent.CompletableFuture<Double> initial=
                new java.util.concurrent.CompletableFuture<>();
            host.posted.add(()->{
                try{
                    host.net.peers.add(peer);
                    VsGame vs=host.sim.coop.vsGame;
                    Galaxy.StarSys home=null;
                    Galaxy.Planet planet=null;
                    for(Galaxy.StarSys star:host.sim.galaxy.systems){
                        planet=CivView.ensureHome(star,null,0);
                        if(planet!=null){home=star;break;}
                    }
                    assertNotNull(home);
                    Civ civ=Civ.found(home.index,home.name,planet.name,planet.type,0);
                    VsGame.Profile profile=new VsGame.Profile(peer.token,civ,peer.name);
                    profile.peer=peer;
                    vs.profiles.put(peer.token,profile);
                    // Another civilization and an uncharted bot are secret to a
                    // regular player when Fog of War is enabled.
                    Galaxy.StarSys otherHome=null;
                    Galaxy.Planet otherPlanet=null;
                    for (Galaxy.StarSys star:host.sim.galaxy.systems) {
                        if (star.index==home.index) continue;
                        otherPlanet=CivView.ensureHome(star,null,0);
                        if (otherPlanet!=null) {otherHome=star;break;}
                    }
                    assertNotNull(otherHome);
                    Civ other=Civ.found(otherHome.index,otherHome.name,
                        otherPlanet.name,otherPlanet.type,0);
                    for (Civ.Colony c:other.colonies) c.settled=true;
                    String otherToken=java.util.UUID.nameUUIDFromBytes(
                        "other-map-player".getBytes(StandardCharsets.UTF_8)).toString();
                    vs.profiles.put(otherToken,new VsGame.Profile(otherToken,other,"RivalPlayer"));
                    Civ.Rival bot=new Civ.Rival();
                    bot.id=991; bot.name="UnchartedBot";bot.color=0xFFBB44DD;
                    bot.homeSys=(otherHome.index+1)%host.sim.galaxy.systems.size();
                    bot.met=false;
                    other.rivals.add(bot);
                    Civ.RCol botWorld=new Civ.RCol();
                    botWorld.rival=bot.id;botWorld.sys=bot.homeSys;
                    other.rcols.add(botWorld);
                    initial.complete(civ.res[Civ.CR]);
                }catch(Throwable error){initial.completeExceptionally(error);}
            });
            double before=initial.get(15,java.util.concurrent.TimeUnit.SECONDS);
            java.util.function.Function<String,String> run=cmd->{
                java.util.concurrent.CompletableFuture<String> result=
                    new java.util.concurrent.CompletableFuture<>();
                host.posted.add(()->result.complete(host.net.operatorCommands.execute(peer,cmd)));
                try{return result.get(10,java.util.concurrent.TimeUnit.SECONDS);}
                catch(Exception e){throw new IllegalStateException(e);}
            };
            assertTrue(run.apply("/cheats on").contains("Permission denied"));
            assertFalse(peer.cheatsEnabled);
            // player commands work for everyone; operator ones are refused, unknown ones named
            String help=run.apply("/help");
            assertTrue(help,help.contains("/players"));
            assertFalse(help,help.contains("Operator:"));
            assertTrue(run.apply("/players").toLowerCase().contains("player"));
            assertTrue(run.apply("/status").contains("Permission denied"));
            assertTrue(run.apply("/pause").contains("Permission denied"));
            assertTrue(run.apply("/frobnicate").contains("Unknown command /frobnicate"));
            org.json.JSONObject beforeMap=new org.json.JSONObject(host.galaxyMapSnapshot(peer.accountId));
            assertTrue(beforeMap.getBoolean("fogOfWar"));
            assertFalse(beforeMap.getBoolean("operator"));
            assertFalse(new org.json.JSONObject(host.galaxyMapSnapshot(null)).getBoolean("operator"));
            assertFalse("Nonoperator must not see rival player or uncharted bot",
                mapContainsTerritory(beforeMap,"RivalPlayer") ||
                mapContainsTerritory(beforeMap,"UnchartedBot"));
            assertTrue(host.admin("/op VerifiedOperator").contains("Operator granted"));
            org.json.JSONObject opMap=new org.json.JSONObject(host.galaxyMapSnapshot(peer.accountId));
            assertTrue("Verified operator bypasses Fog of War",opMap.getBoolean("operator"));
            assertTrue("Operator sees all player civilizations",
                mapContainsTerritory(opMap,"RivalPlayer"));
            assertTrue("Operator sees uncharted bot civilizations",
                mapContainsTerritory(opMap,"UnchartedBot"));
            assertFalse("Native peoples someone hasn't met are secret",beforeMap.toString().contains("\"natives\""));
            assertTrue("Operator sees the native peoples",opMap.toString().contains("\"natives\""));
            java.util.concurrent.CompletableFuture<String> operatorTerritory=
                new java.util.concurrent.CompletableFuture<>();
            host.posted.add(()->{
                try{
                    VsGame vs=host.sim.coop.vsGame;
                    vs.shareTerritory();
                    java.lang.reflect.Field sent=VsGame.class.getDeclaredField("territorySent");
                    sent.setAccessible(true);
                    @SuppressWarnings("unchecked")
                    java.util.Map<Integer,String> data=
                        (java.util.Map<Integer,String>)sent.get(vs);
                    operatorTerritory.complete(data.getOrDefault(peer.id,""));
                }catch(Throwable err){operatorTerritory.completeExceptionally(err);}
            });
            String operatorInGame=operatorTerritory.get(10,java.util.concurrent.TimeUnit.SECONDS);
            assertTrue("In-game operator map includes other player",operatorInGame.contains("RivalPlayer"));
            assertTrue("In-game operator map includes bots",operatorInGame.contains("UnchartedBot"));
            // an operator gets the console's safe commands in chat, but never op, stop or reset
            assertTrue(run.apply("/help").contains("Operator:"));
            assertTrue(run.apply("/status").contains("galaxy="));
            assertTrue(run.apply("/op VerifiedOperator").contains("server console"));
            assertTrue(run.apply("/reset confirm").contains("server console"));
            assertFalse("OP must opt in after permission is granted",peer.cheatsEnabled);
            assertTrue(run.apply("/sandbox resources credits 25").contains("Enable your personal cheats"));
            assertTrue(run.apply("/cheats on").contains("enabled"));
            assertTrue(peer.cheatsEnabled);
            assertTrue(run.apply("/sandbox resources credits 25").contains("Granted 25"));
            java.util.concurrent.CompletableFuture<Double> after=
                new java.util.concurrent.CompletableFuture<>();
            host.posted.add(()->after.complete(host.sim.coop.vsGame.forPeer(peer).civ.res[Civ.CR]));
            assertEquals(before+25,after.get(10,java.util.concurrent.TimeUnit.SECONDS),.0001);
            assertTrue(run.apply("/cheats off").contains("disabled"));
            assertFalse(peer.cheatsEnabled);
            assertTrue(run.apply("/sandbox resources credits 25").contains("Enable your personal cheats"));
            assertTrue(host.admin("/deop VerifiedOperator").contains("Operator removed"));
            org.json.JSONObject afterDeop=new org.json.JSONObject(host.galaxyMapSnapshot(peer.accountId));
            assertFalse("De-op must immediately revoke website map access",afterDeop.getBoolean("operator"));
            assertFalse(mapContainsTerritory(afterDeop,"UnchartedBot"));
            assertTrue(run.apply("/cheats on").contains("Permission denied"));
            peer.close();
        }finally{host.stop();}
    }

    @Test
    public void defaultDedicatedCapacityAcceptsMoreThanFourPlayers() throws Exception {
        DedicatedHost.Options options = new DedicatedHost.Options();
        options.relay = RELAY;
        options.accountRequired = false; options.offlineRegistration = false; // legacy offline admission test
        options.name = "High Capacity Test";
        options.maxPlayers = 256;
        options.newGalaxy = true;
        DedicatedHost host = new DedicatedHost(options);
        host.start();
        try {
            assertEquals("dedicated host has 256 seats",256,host.net.maxPlayers);
            // Reset the per-IP test LIST budget: previous tests in this JVM have
            // already used the same loopback address, and production relays rate-limit
            // more than 30 LIST requests/minute. This test still verifies published INFO.
            Class<?> relayClass = Class.forName("SolarSimRelay");
            java.lang.reflect.Field asksField = relayClass.getDeclaredField("listAsks");
            asksField.setAccessible(true);
            ((java.util.Map<?,?>) asksField.get(null)).clear();
            long start = System.currentTimeMillis();
            while (host.code().isEmpty() && System.currentTimeMillis() - start < 10000)
                Thread.sleep(50);
            // Relay HOST registration can precede the first INFO capacity update;
            // poll until the published room has the configured dedicated limit.
            Net.Found room = null;
            long metadataDeadline = System.currentTimeMillis() + 20000;
            do {
                room = find(host.code());
                if (room != null && room.max == options.maxPlayers) break;
                // Allow INFO to arrive without exceeding the relay LIST rate limit.
                Thread.sleep(850);
            } while (System.currentTimeMillis() < metadataDeadline);
            assertNotNull("dedicated room listed", room);
            assertEquals("dedicated capacity published after INFO", 256, room.max);
            List<Player> clients = new ArrayList<>();
            for (int i=1; i<=5; i++) {
                Player p = new Player("capacity" + i);
                p.sim.prefs().edit().putInt("vsSpecies", i % Civ.NSPECIES).commit();
                clients.add(p);
                p.sim.joinRelayAt(room.relay, room.relayCode, "", room.name);
            }
            assertTrue("five players joined the same dedicated galaxy", pump(clients, 45000, () -> {
                if (host.players() != 5) return false;
                for (Player p:clients) if (!p.joined()) return false;
                return true;
            }));
            assertEquals(5, host.roster().size());
            assertEquals("vs", room.mode);
            assertNotNull("dedicated VS host has an independent civilization registry", host.sim.coop.vsGame);
            java.util.HashSet<Integer> homes = new java.util.HashSet<>();
            for (int k = 0; k < clients.size(); k++) {
                Civ local = clients.get(k).sim.civ;
                assertTrue("independent home system for VS. player " + k, homes.add(local.homeSys));
                assertEquals("species picked by joiner", (k + 1) % Civ.NSPECIES, local.species);
            }
            java.util.HashSet<Integer> ids = new java.util.HashSet<>();
            for (Player p:clients) {
                assertTrue(ids.add(p.sim.coop.net.myId));
                assertEquals(256, p.sim.coop.net.maxPlayers);
                assertEquals("p" + p.sim.coop.net.myId, p.sim.civ.craftTag);
            }
            assertTrue("all peers receive roster updates", pump(clients, 8000, () -> {
                for (Player p:clients) if (p.sim.coop.net.roster().size()!=5) return false;
                return true;
            }));
            Player first = clients.get(0), second = clients.get(1);
            final int a = first.sim.coop.net.myId, b = second.sim.coop.net.myId;
            first.sim.coop.allianceAction(b);
            assertTrue("alliance request delivered", pump(clients, 8000,
                    () -> second.sim.coop.incomingAllianceFrom == a));
            second.sim.coop.allianceAction(a);
            assertTrue("mutual alliance established", pump(clients, 8000,
                    () -> first.sim.coop.alliedSeats.contains(b) && second.sim.coop.alliedSeats.contains(a)));
            assertTrue("host persisted alliance", !host.sim.coop.vsGame.alliances.isEmpty());
            Player third = clients.get(2);
            final int c = third.sim.coop.net.myId;
            first.sim.coop.warAction(c, false);
            assertTrue("individual war declaration reaches the other civilization",
                    pump(clients, 8000, () -> first.sim.coop.warringSeats.contains(c)
                            && third.sim.coop.warringSeats.contains(a)));
            assertTrue("active war listed in administrator console",
                    host.admin("wars").contains(" vs "));
            first.sim.coop.warAction(c, false); // offer peace
            assertTrue("peace offer delivered", pump(clients, 8000,
                    () -> third.sim.coop.incomingPeaceFrom == a));
            third.sim.coop.warAction(a, false); // accept peace
            assertTrue("bilateral peace removes the war", pump(clients, 8000,
                    () -> !first.sim.coop.warringSeats.contains(c)
                            && !third.sim.coop.warringSeats.contains(a)));
            first.sim.coop.warAction(c, true); // both first + allied second attack
            assertTrue("alliance-wide war expands to both civilizations", pump(clients, 8000,
                    () -> second.sim.coop.warringSeats.contains(c)
                            && third.sim.coop.warringSeats.contains(a)
                            && third.sim.coop.warringSeats.contains(b)));
            assertEquals("speed set to 2x", host.admin("speed 2"));
            assertEquals(5, host.sim.speedIdx);
            assertEquals("galaxy paused", host.admin("pause"));
            assertTrue("only admin paused the dedicated galaxy", host.sim.paused);
            assertEquals("galaxy resumed", host.admin("resume"));
            assertFalse(host.sim.paused);
            assertTrue(host.admin("status").contains("mode=vs"));
            assertFalse("player roster command populated", host.admin("players").equals("(no players)"));
            assertEquals("galaxy and diplomacy saved", host.admin("save"));
            java.nio.file.Path exported = ServerGalaxyFiles.galaxyFolder();
            assertTrue("readable galaxy metadata exported", java.nio.file.Files.isRegularFile(
                    exported.resolve("world.json")));
            assertTrue("diplomacy exported", java.nio.file.Files.readString(
                    exported.resolve("diplomacy.txt")).contains("war "));
            assertTrue("editable civilization profiles exported", java.nio.file.Files.isDirectory(
                    exported.resolve("civilizations")));
            String backupResponse = host.admin("backup");
            assertTrue("safe backup command", backupResponse.startsWith("backup created: "));
            assertTrue("backup archive exists", java.nio.file.Files.isRegularFile(
                    java.nio.file.Path.of(backupResponse.substring("backup created: ".length()))));
            for (Player p:clients) if (p.sim.coop!=null) p.sim.leaveCoop();
        } finally {
            host.stop();
        }
    }

    /** a private relay lists no servers, so the code is the only way in: everyone inside can look it up and pass it on */
    /** A server can leave the galaxy to its players: no computer civilizations for the server or anyone who joins. */
    @Test
    public void aServerWithoutComputerCivilizationsGivesJoinersNone() throws Exception {
        DedicatedHost.Options o = new DedicatedHost.Options();
        o.relay = RELAY;
        o.accountRequired = false; o.offlineRegistration = false;
        o.name = "Players Only";
        o.gameMode = "vs";
        o.seed = 92;
        o.newGalaxy = true;
        o.galaxyRivals = false;
        DedicatedHost host = new DedicatedHost(o);
        host.start();
        try {
            long t0 = System.currentTimeMillis();
            while (host.code().isEmpty() && System.currentTimeMillis() - t0 < 10000) Thread.sleep(50);
            Player a = new Player("norivals");
            List<Player> ps = new ArrayList<>();
            ps.add(a);
            a.sim.joinRelayAt(RELAY, host.code(), "", null);
            assertTrue("joined", pump(ps, 30000, a::joined));
            pump(ps, 2000, () -> false); // the game runs a while: a civilization places its rivals on its first ticks
            assertTrue("the player's civilization knows there are none", a.sim.civ.rivalsPlaced);
            assertTrue("and has none", a.sim.civ.rivals.isEmpty());
            a.sim.leaveCoop();
        } finally {
            host.stop();
        }
    }

    /** galaxy.scenario: a co-op server's new galaxy plays a mod's game mode, and keeps it after a restart */
    @Test
    public void aServerPlaysAModsGameMode() throws Exception {
        java.nio.file.Path work = java.nio.file.Files.createTempDirectory("solarsim-scenario");
        java.nio.file.Path mods = java.nio.file.Files.createDirectories(work.resolve("mods"));
        String mode = "{\"id\":\"ctl:short\",\"name\":\"Short\",\"setup\":{\"stars\":60},\"start\":{\"warships\":9},\"rules\":{\"off\":[\"war\"]},\"victory\":[{\"type\":\"day\",\"amount\":100000}]}";
        String early = "{\"id\":\"ctl:early\",\"name\":\"Early\",\"home\":{\"ages\":[\"solarsim:stone\",\"solarsim:copper\"]}}";
        java.nio.file.Files.copy(ModSimulationControlTest.archive(work, 0, java.util.Map.of("data/gamemodes/short.json", mode, "data/gamemodes/early.json", early)), mods.resolve("ctl.ssmod"));
        net.notaglitch.SolarSim.mods.ModManager old = net.notaglitch.SolarSim.mods.ModManager.get();
        DedicatedHost.Options o = new DedicatedHost.Options();
        o.relay = RELAY;
        o.accountRequired = false; o.offlineRegistration = false;
        o.name = "Scenario";
        o.gameMode = "vs";
        o.seed = 93;
        o.newGalaxy = true;
        o.modsDir = mods.toString();
        o.galaxyScenario = "ctl:short";
        try {
            DedicatedHost versus = new DedicatedHost(o);
            versus.start();
            try {
                assertEquals("in Versus too", "ctl:short", versus.sim.civ.modState.gameMode);
                assertEquals(60, versus.sim.galaxy.genStars);
            } finally {
                versus.stop();
            }
            o.gameMode = "coop";
            o.galaxyScenario = "ctl:missing";
            try { new DedicatedHost(o).start(); org.junit.Assert.fail("no such mode"); } catch (java.io.IOException expected) { }
            o.galaxyScenario = "ctl:short";
            DedicatedHost host = new DedicatedHost(o);
            host.start();
            try {
                String saved = host.sim.prefs().getString("civ.mods." + host.sim.currentSlot, "");
                assertTrue("saved before the first autosave: " + saved, saved.contains("ctl:short"));
                assertEquals(60, host.sim.galaxy.genStars);
                assertEquals(9, host.sim.civ.fleet, 0.5);
                assertTrue(GameModes.off(host.sim.civ, "war"));
            } finally {
                host.stop();
            }
            o.newGalaxy = false;
            host = new DedicatedHost(o);
            host.start();
            try {
                assertEquals("ctl:short", host.sim.civ.modState.gameMode);
                assertTrue(GameModes.off(host.sim.civ, "war"));
            } finally {
                host.stop();
            }
        } finally {
            net.notaglitch.SolarSim.mods.ModManager.install(old);
        }
    }

    /** a joining player's device builds the very same galaxy from the first line it is sent */
    @Test public void aServerMakesItAndJoinersSeeTheSame() throws Exception { aServerMakesIt("coop"); }
    @Test public void aVersusServerMakesItToo() throws Exception { aServerMakesIt("vs"); }
    private void aServerMakesIt(String gameMode) throws Exception {
        java.nio.file.Path work = java.nio.file.Files.createTempDirectory("solarsim-worldgen"), mods = java.nio.file.Files.createDirectories(work.resolve("mods"));
        net.notaglitch.SolarSim.mods.ModManager old = net.notaglitch.SolarSim.mods.ModManager.get();
        java.nio.file.Files.copy(WorldAndAiTest.archive(work), mods.resolve("ai.ssmod"));
        DedicatedHost.Options o = new DedicatedHost.Options();
        o.relay = RELAY;
        o.accountRequired = false; o.offlineRegistration = false;
        o.name = "Worlds";
        o.gameMode = gameMode;
        o.seed = 93;
        o.galaxyStars = 120;
        o.newGalaxy = true;
        o.modsDir = mods.toString();
        o.galaxyWorldGen = "ai:missing";
        try { new DedicatedHost(o).start(); org.junit.Assert.fail("no such world generation"); } catch (java.io.IOException expected) { }
        o.galaxyWorldGen = "ai:coded";
        DedicatedHost host = new DedicatedHost(o);
        host.start();
        String line;
        try {
            assertFalse(host.sim.galaxy.recipe.edits.isEmpty());
            if (gameMode.equals("coop")) assertTrue(host.sim.galaxy.systems.get(host.sim.civ.homeSys).habitable);
            line = host.sim.coop.galaxyLine();
            String[] f = line.split("\t", -1);
            assertEquals(9, f.length);
            Galaxy theirs = new Galaxy(f[0], Long.parseLong(f[1]), Integer.parseInt(f[2]), Integer.parseInt(f[3]), Integer.parseInt(f[4]), Integer.parseInt(f[5]), Integer.parseInt(f[6]), WorldGen.read(f[8]));
            assertEquals(WorldAndAiTest.hash(host.sim.galaxy.remade(host.sim.galaxy.recipe)), WorldAndAiTest.hash(theirs));
        } finally {
            host.stop();
        }
        o.newGalaxy = false;
        host = new DedicatedHost(o);
        host.start();
        try {
            assertEquals("after a restart", line, host.sim.coop.galaxyLine());
        } finally {
            host.stop();
            net.notaglitch.SolarSim.mods.ModManager.install(old);
        }
    }

    static void press(SimView v, int id) {
        v.buildTitleUi();
        for (int i = 0; i < v.uiN; i++) if (v.ui.get(i).id == id && !v.ui.get(i).off) {
            v.onScreenUi(id);
            return;
        }
        throw new AssertionError("no button " + id);
    }

    /** The first join of a VS. galaxy asks for a species and a start, once; a start isn't tied to who the player is. */
    @Test
    public void vsSetupIsAskedOnceAndStartsAreRandom() throws Exception {
        DedicatedHost.Options o = new DedicatedHost.Options();
        o.relay = RELAY;
        o.accountRequired = false; o.offlineRegistration = false;
        o.name = "Setup Galaxy";
        o.gameMode = "vs";
        o.seed = 93;
        o.newGalaxy = true;
        DedicatedHost host = new DedicatedHost(o);
        host.start();
        try {
            long t0 = System.currentTimeMillis();
            while (host.code().isEmpty() && System.currentTimeMillis() - t0 < 10000) Thread.sleep(50);
            VsGame vs = host.sim.coop.vsGame;
            Player a = new Player("setup-a");
            a.holdSetup = true;
            List<Player> ps = new ArrayList<>();
            ps.add(a);
            a.sim.joinRelayAt(RELAY, host.code(), "", null);
            assertTrue("a new player gets the setup menu", pump(ps, 30000, () -> a.sim.vsSetup));
            assertEquals("Setup Galaxy", a.sim.vsSetupGalaxy);
            assertTrue("nothing is founded yet", vs.profiles.isEmpty());
            assertTrue("not in the player list yet", host.roster().isEmpty());
            int events = a.sim.civView.hub.feed.size();
            a.sim.coop.net.send("CHAT", "let me in");
            host.posted.add(() -> host.sim.coop.net.broadcast("EV", "someone did something", null));
            pump(ps, Integer.getInteger("setupHoldMs", 2000), () -> !a.sim.vsSetup);
            assertTrue("the place is kept while they choose", a.sim.vsSetup);
            assertEquals("the game's news stays out of the menu", events, a.sim.civView.hub.feed.size());
            a.sim.onBack();
            assertNull("backing out leaves the server", a.sim.coop);
            assertTrue("and gives the seat back", pump(ps, 8000, () -> host.players() == 0));

            a.sim.joinRelayAt(RELAY, host.code(), "", null);
            assertTrue("asked again", pump(ps, 30000, () -> a.sim.vsSetup));
            press(a.sim, SimView.U_T_VS_SPECIES);
            assertTrue("the commander is made here", a.sim.commanderView.open);
            a.sim.commanderView.back();
            String bolt = Looks.write("Bolt", PeopleArt.look(PeopleArt.ROBOT, 0, 1, 2, 8));
            a.sim.prefs().edit().putString("vs.commander", bolt).putInt("vsSpecies", Civ.SP_ROBOTIC).commit(); // and their body is the species
            a.sim.loadingScreens = true; // as in the apps
            press(a.sim, SimView.U_T_VS_START);
            assertNotNull("the loading screen takes over at once", a.sim.worldLoad);
            java.util.LinkedHashSet<String> stages = new java.util.LinkedHashSet<>();
            assertTrue("joined", pump(ps, 30000, () -> {
                if (a.sim.worldLoad != null) stages.add(a.sim.worldLoad.stage());
                return a.joined();
            }));
            assertNull("and goes once the galaxy is open", a.sim.worldLoad);
            assertTrue("it waited for the server's galaxy: " + stages, stages.size() >= 2);
            assertEquals(Civ.SP_ROBOTIC, a.sim.civ.species);
            assertEquals(bolt, a.sim.civ.commander);
            assertEquals("the server has them too", bolt, vs.bySeat(a.sim.coop.net.myId).civ.commander);
            int home = a.sim.civ.homeSys;
            assertEquals(home, a.sim.currentSystem.index);
            assertEquals(host.sim.galaxy.systems.get(home).name, a.sim.currentSystem.name);
            assertNotNull("homeworld selected on join", a.sim.selected);
            assertEquals("selected body is homeBody", a.sim.civ.homeBody, a.sim.selected.name);
            Civ.Colony homeCol = a.sim.civ.colony(home, a.sim.selected.name);
            assertNotNull("homeworld is owned on founding", homeCol);
            assertTrue("homeworld colony is settled", homeCol.settled);

            // spawn placement lives in the pause menu now, and the server hears of it at once
            a.sim.openGamePauseMenu();
            assertEquals(7, a.sim.gamePauseActions());
            boolean before = a.sim.allowVsNearbySpawns();
            a.sim.gamePauseAction(5);
            assertEquals(!before, a.sim.allowVsNearbySpawns());
            assertTrue("the server knows", pump(ps, 8000, () -> vs.bySeat(a.sim.coop.net.myId).peer.allowNearbySpawns == !before));
            assertTrue(a.sim.gamePauseMenu);
            a.sim.gamePauseAction(6);
            assertNull("disconnect is still the last button", a.sim.coop);
            assertTrue(pump(ps, 8000, () -> host.players() == 0));

            // coming back: no menu, the same civilization, whatever species is picked elsewhere
            a.sim.prefs().edit().putInt("vsSpecies", Civ.SP_AQUATIC).commit();
            a.sim.joinRelayAt(RELAY, host.code(), "", null);
            assertTrue("rejoined without the menu", pump(ps, 30000, a::joined));
            assertEquals(Civ.SP_ROBOTIC, a.sim.civ.species);
            assertEquals(home, a.sim.civ.homeSys);
            assertEquals("and the same commander", bolt, a.sim.civ.commander);
            // from a galaxy older than commanders: chosen once, and the server's word counts
            assertFalse(a.sim.canChooseCommander());
            a.sim.civ.commander = "";
            vs.bySeat(a.sim.coop.net.myId).civ.commander = "";
            a.sim.coop.net.send("COMMANDER", Looks.write("Wrong", PeopleArt.look(PeopleArt.HUMAN, 0, 1, 2, 8)));
            a.sim.coop.net.send("COMMANDER", bolt);
            assertTrue("kept", pump(ps, 8000, () -> bolt.equals(a.sim.civ.commander)));
            a.sim.coop.net.send("COMMANDER", Looks.write("Late", PeopleArt.look(PeopleArt.ROBOT, 0, 3, 4, 8)));
            pump(ps, 1500, () -> !bolt.equals(a.sim.civ.commander));
            assertEquals("only once", bolt, vs.bySeat(a.sim.coop.net.myId).civ.commander);
            assertEquals(home, a.sim.currentSystem.index);
            assertEquals(host.sim.galaxy.systems.get(home).name, a.sim.currentSystem.name);
            assertNotNull("homeworld selected on reconnect", a.sim.selected);
            assertEquals("selected body is homeBody on reconnect", a.sim.civ.homeBody, a.sim.selected.name);
            Civ.Colony reHomeCol = a.sim.civ.colony(home, a.sim.selected.name);
            assertNotNull("homeworld is owned on reconnect", reHomeCol);
            assertTrue("homeworld colony is settled on reconnect", reHomeCol.settled);
            a.sim.leaveCoop();
            pump(ps, 8000, () -> host.players() == 0);

            // the same player starting over many times: different homes each time, each with room to grow
            java.util.concurrent.CompletableFuture<String> done = new java.util.concurrent.CompletableFuture<>();
            host.posted.add(() -> {
                try {
                    Net.Peer peer = new Net.Peer(new Socket("127.0.0.1", PORT));
                    peer.name = "Again";
                    java.util.HashSet<Integer> homes = new java.util.HashSet<>();
                    peer.token = java.util.UUID.randomUUID().toString();
                    for (int k = 0; k < 12; k++) {
                        Civ c = vs.join(peer).civ;
                        homes.add(c.homeSys);
                        Galaxy.StarSys s = host.sim.galaxy.systems.get(c.homeSys);
                        if (!VsSpawn.canExpand(host.sim.galaxy, s, Galaxy.naturalSpawnHome(s), new java.util.HashSet<>()))
                            throw new AssertionError("no room to grow at " + s.name);
                        vs.profiles.remove(peer.token);
                    }
                    if (homes.size() < 6) throw new AssertionError("only " + homes.size() + " different homes in 12 starts");
                    done.complete("ok");
                } catch (Throwable e) {
                    done.completeExceptionally(e);
                }
            });
            assertEquals("ok", done.get(20, java.util.concurrent.TimeUnit.SECONDS));
        } finally {
            host.stop();
        }
    }

    /** What players do in a VS. galaxy: start near a friend, ally, and name their civilization. */
    @Test
    public void vsPlayersSpawnNearAFriendAllyAndRenameTheirCivilization() throws Exception {
        DedicatedHost.Options o = new DedicatedHost.Options();
        o.relay = RELAY;
        o.accountRequired = false; o.offlineRegistration = false;
        o.name = "Diplomacy Galaxy";
        o.gameMode = "vs";
        o.seed = 91;
        o.newGalaxy = true;
        o.maxPlayers = 8;
        DedicatedHost host = new DedicatedHost(o);
        host.start();
        try {
            long t0 = System.currentTimeMillis();
            while (host.code().isEmpty() && System.currentTimeMillis() - t0 < 10000) Thread.sleep(50);
            Player a = new Player("dip-a"), b = new Player("dip-b");
            a.sim.prefs().edit().putString("multiplayerName", "Andromeda").putBoolean("allowVsNearbySpawns", true).commit();
            b.sim.prefs().edit().putString("multiplayerName", "Vega").commit();
            b.startNear = "Andromeda";
            List<Player> ps = new ArrayList<>();
            ps.add(a);
            a.sim.joinRelayAt(RELAY, host.code(), "", null);
            assertTrue("first player joined", pump(ps, 30000, a::joined));
            ps.add(b);
            b.sim.joinRelayAt(RELAY, host.code(), "", null);
            assertTrue("second player joined", pump(ps, 30000, b::joined));
            int[][] lanes = host.sim.galaxy.neighbors;
            int hops = hops(lanes, a.sim.civ.homeSys, b.sim.civ.homeSys);
            assertTrue("spawned near the friend who allowed it, " + hops + " hops away", hops >= 1 && hops <= 12);
            final int ia = a.sim.coop.net.myId, ib = b.sim.coop.net.myId;
            // each player's galaxy map shows the other's territory, in the colour the web map gives them
            assertTrue("a sees b's territory", pump(ps, 8000, () -> a.sim.coop.playerTerritory.size() == 1 && a.sim.coop.playerTerritory.get(0)[1] == b.sim.civ.homeSys));
            assertTrue("b sees a's territory", pump(ps, 8000, () -> b.sim.coop.playerTerritory.size() == 1 && b.sim.coop.playerTerritory.get(0)[1] == a.sim.civ.homeSys));
            assertEquals("named after the player", "Andromeda", b.sim.coop.playerTerritoryNames.get(0));
            int[] terr = b.sim.coop.playerTerritory.get(0);
            assertEquals("the web map's colour", java.awt.Color.HSBtoRGB(Math.floorMod(host.sim.coop.vsGame.bySeat(ia).token.hashCode(), 3600) / 3600f, .66f, .97f) | 0xFF000000, terr[0]);
            boolean drawn = false;
            for (int[] cv : b.sim.civView.terrCivs()) if (cv[0] == terr[0]) drawn = true;
            assertTrue("drawn as a territory on b's map", drawn);

            a.sim.civView.onUi(CivView.C_DIP_PLAYER_ALLY + ib); // the Invite button in the Diplomacy tab
            assertTrue("invitation arrives", pump(ps, 8000, () -> b.sim.coop.incomingAllianceFrom == ia));
            b.sim.civView.onUi(CivView.C_DIP_PLAYER_ALLY + ia); // Accept
            assertTrue("both see the alliance", pump(ps, 8000,
                    () -> a.sim.coop.alliedSeats.contains(ib) && b.sim.coop.alliedSeats.contains(ia)));

            a.answer = "Andromedan Union";
            a.sim.civView.onUi(CivView.C_RENAME_CIV); // the Rename button on the Empire tab
            assertTrue("the new name reaches everyone", pump(ps, 8000,
                    () -> "Andromedan Union".equals(a.sim.civilizationName(ia))
                            && "Andromedan Union".equals(b.sim.civilizationName(ia))
                            && "Andromedan Union".equals(a.sim.civ.civName)));
            pump(ps, 3000, () -> false); // later state reports must not undo it
            assertEquals("Andromedan Union", host.sim.coop.vsGame.bySeat(ia).civ.civName);
            assertEquals("Andromedan Union", b.sim.civilizationName(ia));
            a.sim.leaveCoop();
            b.sim.leaveCoop();
        } finally {
            host.stop();
        }
    }

    @Test
    public void guestsCanPassOnTheCodeOfAPrivateServer() throws Exception {
        java.lang.reflect.Field mode = Class.forName("SolarSimRelay").getDeclaredField("publicRelay");
        mode.setAccessible(true);
        boolean initial = mode.getBoolean(null);
        mode.setBoolean(null, false);
        DedicatedHost.Options o = new DedicatedHost.Options();
        o.relay = RELAY;
        o.accountRequired = false; o.offlineRegistration = false;
        o.name = "Private Galaxy";
        o.gameMode = "vs";
        o.seed = 77;
        o.newGalaxy = true;
        o.maxPlayers = 4;
        DedicatedHost host = new DedicatedHost(o);
        host.start();
        try {
            long t0 = System.currentTimeMillis();
            while (host.code().isEmpty() && System.currentTimeMillis() - t0 < 10000) Thread.sleep(50);
            String shown = Net.showRelay(host.code());
            assertEquals("the relay lists nothing", "PRIVATE", list().get(0));
            Player a = new Player("code1");
            List<Player> ps = new ArrayList<>();
            ps.add(a);
            a.sim.joinRelayAt(RELAY, host.code(), "", null);
            assertTrue("joined by code", pump(ps, 30000, a::joined));
            assertEquals(shown, a.sim.coop.net.shareCode());
            assertEquals("no Wi-Fi code in a dedicated server", "", a.sim.coop.net.wifiCode());
            assertEquals("hidden until asked for", "###-###", a.sim.serverCodeText());
            a.sim.codeShown = true;
            assertEquals(shown, a.sim.serverCodeText());
            assertFalse(a.sim.coop.hud(), a.sim.coop.hud().contains(shown));
            assertFalse(a.sim.coop.details(), a.sim.coop.details().contains(shown));
            a.sim.leaveCoop();
        } finally {
            host.stop();
            mode.setBoolean(null, initial);
        }
    }

    @Test
    public void ownersChatAndChangeVisibilityWhileTheGameRuns() throws Exception {
        java.lang.reflect.Field mode = Class.forName("SolarSimRelay").getDeclaredField("publicRelay");
        mode.setAccessible(true);
        boolean initial = mode.getBoolean(null);
        mode.setBoolean(null, true);
        DedicatedHost.Options o = new DedicatedHost.Options();
        o.relay = RELAY;
        o.accountRequired = false; o.offlineRegistration = false;
        o.name = "Owner Galaxy";
        o.gameMode = "vs";
        o.seed = 78;
        o.newGalaxy = true;
        o.maxPlayers = 4;
        o.listed = false;
        DedicatedHost host = new DedicatedHost(o);
        long logged = SolarSimLog.count();
        host.start();
        try {
            long t0 = System.currentTimeMillis();
            while (host.code().isEmpty() && System.currentTimeMillis() - t0 < 10000) Thread.sleep(50);
            String code = host.code();
            assertNull("a private server stays out of the list", gameLine(code));
            Player a = new Player("owner1");
            List<Player> ps = new ArrayList<>();
            ps.add(a);
            a.sim.joinRelayAt(RELAY, code, "", null);
            assertTrue("joined by code", pump(ps, 30000, a::joined));
            assertEquals(1, host.connected().size());
            assertTrue(host.startedAt() >= t0 - 1000);

            assertEquals("[Server] Hello all", host.admin("/say Hello all"));
            assertTrue("chat arrives", pump(ps, 10000, () -> a.sim.civView.hub.chatLog.stream()
                    .anyMatch(f -> "[Server]".equals(f.author) && "Hello all".equals(f.text))));
            assertTrue(host.admin("say").startsWith("usage"));
            SolarSimLog.log("Test", "INFO", "a line for the panel");
            assertTrue(SolarSimLog.after(logged, 200, 100000).text.stream().anyMatch(l -> l.endsWith("a line for the panel")));

            host.setVisibility(true);
            assertTrue("public servers are listed", becomesListed(ps, code, true));
            assertTrue("players stay through the change", a.joined());
            assertEquals("the code stays the same", code, host.code());
            host.setVisibility(false);
            assertTrue("and hidden again", becomesListed(ps, code, false));
            assertTrue(pump(ps, 10000, () -> code.equals(host.code())));
            a.sim.leaveCoop();
        } finally {
            host.stop();
            mode.setBoolean(null, initial);
        }
    }

    @Test
    public void fogOfWarMatrixTreatiesVsReconAndPersistence() throws Exception {
        DedicatedHost.Options o = new DedicatedHost.Options();
        o.relay = RELAY;
        o.accountRequired = false; o.offlineRegistration = false;
        o.name = "Fog Matrix Test";
        o.gameMode = "vs";
        o.seed = 91;
        o.newGalaxy = true;
        o.maxPlayers = 8;
        o.fogOfWar = false;
        DedicatedHost host = new DedicatedHost(o);
        host.start();
        try {
            long t0 = System.currentTimeMillis();
            while (host.code().isEmpty() && System.currentTimeMillis() - t0 < 10000) Thread.sleep(50);
            String code = host.code();
            Player p1 = new Player("fog1"), p2 = new Player("fog2"), p3 = new Player("fog3");
            List<Player> ps = java.util.Arrays.asList(p1, p2, p3);
            p1.sim.joinRelayAt(RELAY, code, "", null);
            p2.sim.joinRelayAt(RELAY, code, "", null);
            p3.sim.joinRelayAt(RELAY, code, "", null);
            assertTrue("three players joined", pump(ps, 30000, () -> p1.joined() && p2.joined() && p3.joined()));

            final String acct1 = "fog-acct-1", acct2 = "fog-acct-2", acct3 = "fog-acct-3";
            java.util.concurrent.CompletableFuture<int[]> setupDone = new java.util.concurrent.CompletableFuture<>();
            host.posted.add(() -> {
                try {
                    VsGame vs = host.sim.coop.vsGame;
                    Player[] arr = {p1, p2, p3};
                    String[] accts = {acct1, acct2, acct3};
                    String[] civNames = {"Solarians", "Zephyri", "Draconis"};
                    int[] seats = new int[3];
                    for (int i = 0; i < 3; i++) {
                        int seat = arr[i].sim.coop.net.myId;
                        seats[i] = seat;
                        VsGame.Profile prof = vs.bySeat(seat);
                        assertNotNull(prof);
                        String oldToken = prof.token;
                        String newToken = NagIdentity.token(accts[i]);
                        vs.profiles.remove(oldToken);
                        VsGame.Profile updated = new VsGame.Profile(newToken, prof.civ, prof.name);
                        updated.peer = prof.peer;
                        updated.civ.civName = civNames[i];
                        updated.civ.fleet = 4;
                        updated.civ.res[Civ.CR] = 600;
                        updated.civ.res[Civ.FUEL] = 500;
                        updated.civ.res[Civ.METAL] = 500;
                        arr[i].sim.civ.civName = civNames[i];
                        arr[i].sim.civ.fleet = 4;
                        arr[i].sim.civ.res[Civ.CR] = 600;
                        arr[i].sim.civ.res[Civ.FUEL] = 500;
                        arr[i].sim.civ.res[Civ.METAL] = 500;
                        if (prof.peer != null) {
                            prof.peer.accountId = accts[i];
                            prof.peer.token = newToken;
                            prof.peer.nagAuthenticated = true;
                        }
                        vs.profiles.put(newToken, updated);
                    }
                    // Add a bot on p1 to verify bot visibility under Fog (Trade+Charts hidden; Cohab+Charts visible)
                    VsGame.Profile prof1 = vs.bySeat(seats[0]);
                    Galaxy.StarSys botHome = null;
                    for (Galaxy.StarSys star : host.sim.galaxy.systems) {
                        if (star.index != prof1.civ.homeSys) { botHome = star; break; }
                    }
                    assertNotNull(botHome);
                    Civ.Rival bot = new Civ.Rival();
                    bot.id = 777;
                    bot.name = "AetherBot";
                    bot.color = 0xFF44AAFF;
                    bot.homeSys = botHome.index;
                    bot.met = true;
                    bot.trade = true;
                    bot.charts = true;
                    bot.cohab = false;
                    prof1.civ.rivals.add(bot);
                    p1.sim.civ.rivals.add(bot);
                    Civ.RCol botCol = new Civ.RCol();
                    botCol.rival = bot.id;
                    botCol.sys = bot.homeSys;
                    prof1.civ.rcols.add(botCol);
                    p1.sim.civ.rcols.add(botCol);
                    prof1.civ.seen.add(bot.homeSys);
                    p1.sim.civ.seen.add(bot.homeSys);
                    vs.persist();
                    vs.publishCivilizationNames();
                    vs.shareTerritory();
                    setupDone.complete(seats);
                } catch (Throwable err) { setupDone.completeExceptionally(err); }
            });
            int[] seats = setupDone.get(10, java.util.concurrent.TimeUnit.SECONDS);
            final int s1 = seats[0], s2 = seats[1], s3 = seats[2];

            // Fog OFF: all civs visible using real civ names (not generic labels)
            org.json.JSONObject fogOffMap = new org.json.JSONObject(host.galaxyMapSnapshot(acct1));
            assertFalse(fogOffMap.getBoolean("fogOfWar"));
            assertTrue("Fog OFF shows Zephyri", mapContainsTerritory(fogOffMap, "Zephyri"));
            assertTrue("Fog OFF shows Draconis", mapContainsTerritory(fogOffMap, "Draconis"));
            assertTrue("Fog OFF shows AetherBot", mapContainsTerritory(fogOffMap, "AetherBot"));

            // Live toggle Fog ON
            host.setFogOfWar(true);
            assertTrue("Client receives live FOG_STATE ON", pump(ps, 8000, () -> p1.sim.coop.serverFogOfWar));
            org.json.JSONObject fogOnMap = new org.json.JSONObject(host.galaxyMapSnapshot(acct1));
            assertTrue(fogOnMap.getBoolean("fogOfWar"));
            assertTrue("Own civ always visible", mapContainsTerritory(fogOnMap, "Solarians"));
            assertFalse("Neutral p2 hidden under Fog ON", mapContainsTerritory(fogOnMap, "Zephyri"));
            assertFalse("Neutral p3 hidden under Fog ON", mapContainsTerritory(fogOnMap, "Draconis"));
            assertFalse("Bot with Trade + Charts alone hidden under Fog ON", mapContainsTerritory(fogOnMap, "AetherBot"));

            // Bot Cohabitation + Shared star charts reveals bot territory
            java.util.concurrent.CompletableFuture<Void> botCohabOn = new java.util.concurrent.CompletableFuture<>();
            host.posted.add(() -> {
                VsGame vs = host.sim.coop.vsGame;
                vs.bySeat(s1).civ.rivals.stream().filter(r -> r.id == 777).findFirst().ifPresent(r -> r.cohab = true);
                p1.sim.civ.rivals.stream().filter(r -> r.id == 777).findFirst().ifPresent(r -> r.cohab = true);
                vs.shareTerritory();
                botCohabOn.complete(null);
            });
            botCohabOn.get(10, java.util.concurrent.TimeUnit.SECONDS);
            assertTrue("Bot with Cohabitation + Shared star charts is visible",
                    mapContainsTerritory(new org.json.JSONObject(host.galaxyMapSnapshot(acct1)), "AetherBot"));

            // Player Alliance ONLY -> still hidden
            p1.sim.coop.allianceAction(s2);
            assertTrue(pump(ps, 8000, () -> p2.sim.coop.incomingAllianceFrom == s1));
            p2.sim.coop.allianceAction(s1);
            assertTrue(pump(ps, 8000, () -> p1.sim.coop.alliedSeats.contains(s2)));
            assertFalse("Alliance alone without Shared star charts must remain hidden",
                    mapContainsTerritory(new org.json.JSONObject(host.galaxyMapSnapshot(acct1)), "Zephyri"));

            // Alliance + Shared star charts -> visible in both API map and in-game playerTerritory
            p1.sim.coop.chartsAction(s2);
            assertTrue(pump(ps, 8000, () -> p2.sim.coop.incomingChartsFrom == s1));
            p2.sim.coop.chartsAction(s1);
            assertTrue("Charts accepted and p1 sees Zephyri in-game",
                    pump(ps, 8000, () -> p1.sim.coop.chartSeats.contains(s2)
                            && p1.sim.coop.playerTerritory.size() >= 1));
            assertTrue("Alliance + Shared star charts reveals Zephyri on map API",
                    mapContainsTerritory(new org.json.JSONObject(host.galaxyMapSnapshot(acct1)), "Zephyri"));

            // Cohabitation + Shared star charts (even after breaking Alliance) -> stays visible
            p1.sim.coop.cohabAction(s2);
            assertTrue(pump(ps, 8000, () -> p2.sim.coop.incomingCohabFrom == s1));
            p2.sim.coop.cohabAction(s1);
            assertTrue(pump(ps, 8000, () -> p1.sim.coop.cohabSeats.contains(s2)));
            p1.sim.coop.allianceAction(s2); // breaks Alliance
            assertTrue(pump(ps, 8000, () -> !p1.sim.coop.alliedSeats.contains(s2)));
            assertTrue("Cohabitation + Shared star charts reveals Zephyri without Alliance",
                    mapContainsTerritory(new org.json.JSONObject(host.galaxyMapSnapshot(acct1)), "Zephyri"));

            // Ending Shared star charts immediately hides territory (Cohabitation alone is insufficient)
            p1.sim.coop.chartsAction(s2);
            assertTrue(pump(ps, 8000, () -> !p1.sim.coop.chartSeats.contains(s2) && p1.sim.coop.playerTerritory.isEmpty()));
            assertFalse("Cohabitation without Shared star charts hides territory",
                    mapContainsTerritory(new org.json.JSONObject(host.galaxyMapSnapshot(acct1)), "Zephyri"));

            // War + VS Map territory reconnaissance + point-in-time snapshot + aging/expiry + persistence
            p1.sim.coop.warAction(s3, false);
            assertTrue(pump(ps, 8000, () -> p1.sim.coop.warringSeats.contains(s3)));
            assertFalse("Enemy not reconnoitered is hidden",
                    mapContainsTerritory(new org.json.JSONObject(host.galaxyMapSnapshot(acct1)), "Draconis"));

            java.util.concurrent.CompletableFuture<String> reconLaunch = new java.util.concurrent.CompletableFuture<>();
            host.posted.add(() -> {
                VsGame vs = host.sim.coop.vsGame;
                vs.tickVsRecon(host.sim.civ.day, vs.reconRng);
                reconLaunch.complete(vs.launchVsRecon(s1, s3));
            });
            assertNull("VS recon mission should launch", reconLaunch.get(10, java.util.concurrent.TimeUnit.SECONDS));

            // Advance 95 days using non-intercept random (0.99) and record new post-survey colony on p3
            java.util.concurrent.CompletableFuture<Integer> afterSurvey = new java.util.concurrent.CompletableFuture<>();
            host.posted.add(() -> {
                VsGame vs = host.sim.coop.vsGame;
                host.sim.civ.day += 95.0;
                vs.tickVsRecon(host.sim.civ.day, new java.util.Random() {
                    @Override public double nextDouble() { return 0.99; }
                });
                // Draconis expands after the recon snapshot
                VsGame.Profile p3Prof = vs.bySeat(s3);
                int p1Home = vs.bySeat(s1).civ.homeSys;
                int p2Home = vs.bySeat(s2).civ.homeSys;
                int botSys = vs.bySeat(s1).civ.rivals.stream().filter(r -> r.id == 777).findFirst().get().homeSys;
                int newSys = -1;
                for (Galaxy.StarSys star : host.sim.galaxy.systems) {
                    if (star.index != p3Prof.civ.homeSys && star.index != p1Home
                            && star.index != p2Home && star.index != botSys) {
                        newSys = star.index;
                        Civ.Colony extraCol = new Civ.Colony();
                        extraCol.sys = newSys;
                        extraCol.sysName = star.name;
                        extraCol.body = star.name + " b";
                        extraCol.settled = true;
                        p3Prof.civ.colonies.add(extraCol);
                        break;
                    }
                }
                vs.persist();
                afterSurvey.complete(newSys);
            });
            int newDraconisSys = afterSurvey.get(10, java.util.concurrent.TimeUnit.SECONDS);
            assertTrue(newDraconisSys >= 0);

            org.json.JSONObject freshReconMap = new org.json.JSONObject(host.galaxyMapSnapshot(acct1));
            assertTrue("Surveyed enemy Draconis visible", mapContainsTerritory(freshReconMap, "Draconis"));
            assertTrue("Post-survey expansion not in snapshot",
                    freshReconMap.getJSONArray("systems").getJSONObject(newDraconisSys).getJSONArray("territory").length() == 0);
            assertTrue("In-game client receives recon territory intel",
                    pump(ps, 8000, () -> !p1.sim.coop.playerTerritory.isEmpty()));

            // Verify VsGame persistence reload restores cohab + recon intel cleanly
            java.util.concurrent.CompletableFuture<Boolean> reloadCheck = new java.util.concurrent.CompletableFuture<>();
            host.posted.add(() -> {
                VsGame current = host.sim.coop.vsGame;
                VsGame reloaded = new VsGame(host.sim.coop);
                reloadCheck.complete(!reloaded.cohabitations.isEmpty() && !reloaded.vsReconIntel.isEmpty());
            });
            assertTrue("Treaties and recon intel persist", reloadCheck.get(10, java.util.concurrent.TimeUnit.SECONDS));

            // Advance +190d -> outdated
            java.util.concurrent.CompletableFuture<Void> agedOut = new java.util.concurrent.CompletableFuture<>();
            host.posted.add(() -> {
                VsGame vs = host.sim.coop.vsGame;
                host.sim.civ.day += 190.0;
                vs.tickVsRecon(host.sim.civ.day, new java.util.Random());
                agedOut.complete(null);
            });
            agedOut.get(10, java.util.concurrent.TimeUnit.SECONDS);
            org.json.JSONObject outdatedMap = new org.json.JSONObject(host.galaxyMapSnapshot(acct1));
            assertTrue(mapContainsTerritory(outdatedMap, "Draconis"));
            boolean foundOutdated = false;
            org.json.JSONArray civArr = outdatedMap.getJSONArray("civilizations");
            for (int i = 0; i < civArr.length(); i++) {
                org.json.JSONObject cobj = civArr.getJSONObject(i);
                if ("Draconis".equals(cobj.optString("name")) && "outdated".equals(cobj.optString("intel"))) {
                    foundOutdated = true;
                }
            }
            assertTrue("Recon intel marks outdated after 180d", foundOutdated);

            // Advance +365d -> expired and hidden
            java.util.concurrent.CompletableFuture<Void> expired = new java.util.concurrent.CompletableFuture<>();
            host.posted.add(() -> {
                VsGame vs = host.sim.coop.vsGame;
                host.sim.civ.day += 200.0;
                vs.tickVsRecon(host.sim.civ.day, new java.util.Random());
                expired.complete(null);
            });
            expired.get(10, java.util.concurrent.TimeUnit.SECONDS);
            assertFalse("Expired recon intel hidden at 360d",
                    mapContainsTerritory(new org.json.JSONObject(host.galaxyMapSnapshot(acct1)), "Draconis"));

            p1.sim.leaveCoop();
            p2.sim.leaveCoop();
            p3.sim.leaveCoop();
        } finally {
            host.stop();
        }
    }

    static void deleteTree(File f) {
        File[] kids = f.listFiles();
        if (kids != null) for (File k : kids) deleteTree(k);
        f.delete();
    }
}
