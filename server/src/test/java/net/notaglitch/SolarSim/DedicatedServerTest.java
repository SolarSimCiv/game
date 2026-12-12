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
    static final int PORT = 47730;
    static final String RELAY = "127.0.0.1:" + PORT;
    static File data;

    @BeforeClass
    public static void relay() throws Exception {
        data = new File("build/dedicated-test-data");
        deleteTree(data);
        data.mkdirs();
        System.setProperty("solarsim.data.dir", data.getAbsolutePath());
        System.setProperty("solarsim.silent", "true");
        System.setProperty("java.awt.headless", "true");
        Thread t = new Thread(() -> {
            try {
                // the relay is in the default package: reach it by name
                Class.forName("SolarSimRelay").getMethod("main", String[].class).invoke(null, (Object) new String[]{String.valueOf(PORT), "--no-browser", "--no-upnp"});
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

    static String gameLine(String code) throws Exception {
        for (String l : list()) if (l.startsWith("GAME " + code + "|")) return l;
        return null;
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
            assertEquals("GAME " + pubCode + "|Ann'sGalaxy|Ann|2|4|31|civ|L", g);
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
        }

        boolean joined() {
            return sim.coop != null && sim.coop.started && sim.civ != null && sim.galaxy != null;
        }
    }

    interface Cond {
        boolean ok();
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
        o.name = "Test Galaxy";
        o.password = "orbit";
        o.seed = 4242;
        o.newGalaxy = true;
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
        o2.password = "orbit";
        DedicatedHost again = new DedicatedHost(o2);
        again.start();
        t0 = System.currentTimeMillis();
        while (again.code().isEmpty() && System.currentTimeMillis() - t0 < 10000) Thread.sleep(50);
        assertEquals("same room code after a restart", code, again.code());
        assertEquals("Test Galaxy", again.galaxyName());
        assertTrue("galaxy kept its progress", again.gameDays() >= host.gameDays() - 1);
        again.stop();
    }

    static void deleteTree(File f) {
        File[] kids = f.listFiles();
        if (kids != null) for (File k : kids) deleteTree(k);
        f.delete();
    }
}
