package net.notaglitch.SolarSim;

import static org.junit.Assert.*;

import java.io.*;
import java.nio.file.Files;
import java.util.*;
import java.util.concurrent.TimeUnit;
import net.notaglitch.SolarSim.mods.ModManager;
import org.junit.*;

/**
 * Approved overrides with a dedicated host and two players. There is one ModManager to a process, so each player
 * is a process of its own ({@link #main}), as in a real game.
 */
public class OverrideMultiplayerTest {
    private static final String KEY = "warship|solarsim:warship";
    private final List<Client> clients = new ArrayList<>();
    private DedicatedHost host;
    private ModManager old;

    @BeforeClass public static void relay() throws Exception { DedicatedServerTest.relay(); }

    @Before public void setUp() { old = ModManager.get(); }

    @After public void tearDown() {
        for (Client c : clients) c.process.destroyForcibly();
        if (host != null && host.isRunning()) host.stop();
        ModManager.install(old);
        System.setProperty("solarsim.data.dir", DedicatedServerTest.data.getAbsolutePath());
    }

    /** a player in another process, and the last thing it said of its game */
    private static final class Client {
        final Process process;
        final Writer in;
        final StringBuffer log = new StringBuffer();
        volatile String state = "";

        Client(String name, String code) throws Exception {
            File dir = new File(DedicatedServerTest.data, "client-" + name + "-" + System.nanoTime());
            assertTrue(dir.mkdirs());
            process = new ProcessBuilder(System.getProperty("java.home") + File.separator + "bin" + File.separator + "java",
                    "-Djava.awt.headless=true", "-Dsolarsim.silent=true", "-Dsolarsim.data.dir=" + dir.getAbsolutePath(),
                    "-cp", System.getProperty("java.class.path"), OverrideMultiplayerTest.class.getName(),
                    DedicatedServerTest.RELAY, code, name, dir.getAbsolutePath()).redirectErrorStream(true).start();
            in = new OutputStreamWriter(process.getOutputStream());
            Thread t = new Thread(() -> {
                try (var r = new BufferedReader(new InputStreamReader(process.getInputStream()))) {
                    for (String l; (l = r.readLine()) != null; ) {
                        log.append(l).append('\n');
                        if (l.startsWith("STATE ")) state = l.substring(6);
                    }
                } catch (IOException ignored) {}
            }, "client-" + name);
            t.setDaemon(true);
            t.start();
        }

        void say(String line) throws IOException { in.write(line + "\n"); in.flush(); }

        void await(String what, String wanted) throws Exception {
            long end = System.nanoTime() + TimeUnit.SECONDS.toNanos(60);
            while (!state.contains(wanted)) {
                if (System.nanoTime() > end || !process.isAlive()) {
                    String l = log.toString();
                    fail(what + ": wanted \"" + wanted + "\", last \"" + state + "\"\n" + l.substring(Math.max(0, l.length() - 4000)));
                }
                Thread.sleep(50);
            }
        }
    }

    private Client join(String name) throws Exception {
        var c = new Client(name, host.code());
        clients.add(c);
        return c;
    }

    private void start(String mode, File dir, boolean fresh) throws Exception {
        System.setProperty("solarsim.data.dir", dir.getAbsolutePath());
        var o = new DedicatedHost.Options();
        o.relay = DedicatedServerTest.RELAY;
        o.accountRequired = false;
        o.offlineRegistration = false;
        o.name = "Overrides";
        o.gameMode = mode;
        o.seed = 4242;
        o.newGalaxy = fresh;
        o.maxPlayers = 4;
        o.modsEnabled = true;
        o.modsDir = new File(dir, "mods").getAbsolutePath();
        host = new DedicatedHost(o);
        host.start();
        for (int i = 0; i < 200 && host.code().isEmpty(); i++) Thread.sleep(50);
        assertFalse("got a room code", host.code().isEmpty());
    }

    private static String list() { return "mods override list"; }

    private String fingerprint() { return fingerprint(KEY); }

    private String fingerprint(String key) {
        for (String l : host.admin(list()).split("\n")) if (l.startsWith("cheap " + key + " ")) return l.split(" ")[2];
        throw new AssertionError(host.admin(list()));
    }

    private void play(String mode) throws Exception {
        File dir = new File(DedicatedServerTest.data, "override-" + mode);
        DedicatedServerTest.deleteTree(dir);
        assertTrue(new File(dir, "mods").mkdirs());
        Files.write(new File(dir, "mods/cheap.ssmod").toPath(), ModRulesTest.mod(
                "mod.json", "{\"id\":\"cheap\",\"name\":\"Cheap\",\"version\":\"1.0.0\",\"apiVersion\":\"0.1.0\",\"side\":\"universal\",\"platforms\":[\"android\",\"desktop\",\"server\"]}",
                "data/overrides/warship/warship.json", "{\"target\":\"solarsim:warship\",\"properties\":{\"creditsCost\":7}}",
                "data/overrides/technology/jump.json", "{\"target\":\"" + ModWatch.techId(Civ.T_JUMP) + "\",\"properties\":{\"requires\":[]}}",
                "data/overrides/start/start.json", "{\"target\":\"solarsim:homeworld\",\"properties\":{\"credits\":1000000}}"));
        String was = "ship=" + War.SHIP_CR, now = "ship=7.0";
        start(mode, dir, true);
        Client a = join("a"), b = join("b");
        a.await("a joins", "joined=true");
        b.await("b joins", "joined=true");
        a.say("accept");
        b.say("accept");
        a.await("a has the mod", "mods=1");
        b.await("b has the mod", "mods=1");
        a.await("nothing is approved yet", was);

        String sha = fingerprint();
        assertTrue(host.admin("mods override approve cheap " + KEY + " " + "0".repeat(sha.length())).startsWith("Error"));
        a.await("another file's fingerprint approves nothing", was);
        assertEquals("Server override policy saved.", host.admin("mods override approve cheap " + KEY + " " + sha));
        a.await("a plays by the approval", now);
        b.await("b plays by the approval", now);

        // what a technology waits for, and what a civilization starts with
        String jump = "technology|" + ModWatch.techId(Civ.T_JUMP), start = VanillaContent.START_KEY;
        a.await("the game's own prerequisites and stock", "jump=" + Civ.TECHS[Civ.T_JUMP].req.length + " rich=false");
        for (String key : List.of(jump, start))
            assertEquals("Server override policy saved.", host.admin("mods override approve cheap " + key + " " + fingerprint(key)));
        // a shared young civilization gets it now; in Versus only those founded after it do
        String rich = "jump=0 rich=" + mode.equals("coop");
        a.await("a has both", rich);
        b.await("b has both", rich);

        // someone without the mod keeps the game's value: an approval is for one exact file
        Client c = join("c");
        c.await("c joins", "joined=true");
        c.await("c said no to the mod", "mods=0 " + was);
        c.say("quit");

        b.say("leave");
        b.await("b left", "joined=false");
        b.await("b's mod went with the game", "mods=0");
        b.say("join");
        b.await("b is back", "joined=true");
        b.say("accept");
        b.await("b has the approval again", "mods=1 " + now);

        assertEquals("Server override policy saved.", host.admin("mods override revoke " + KEY));
        a.await("revoked for a", was);
        b.await("revoked for b", was);
        assertEquals("Server override policy saved.", host.admin("mods override approve cheap " + KEY + " " + sha));
        a.await("approved again", now);
        a.say("quit");
        b.say("quit");
        a.process.waitFor(20, TimeUnit.SECONDS);
        b.process.waitFor(20, TimeUnit.SECONDS);

        host.stop();
        start(mode, dir, false);
        assertTrue(host.admin(list()).contains("Grant: " + KEY));
        Client d = join("d");
        d.await("d joins after the restart", "joined=true");
        d.say("accept");
        d.await("the approval outlived the restart", "mods=1 " + now);
        d.await("a new player starts with the approved stock", "jump=0 rich=true");
        d.say("quit");
    }

    @Test(timeout = 400000) public void coop() throws Exception { play("coop"); }

    @Test(timeout = 400000) public void versus() throws Exception { play("vs"); }

    /** one player: relay, room code, name, data folder; told what to do on stdin */
    public static void main(String[] args) throws Exception {
        File dir = new File(args[3]);
        var mm = new ModManager(new net.notaglitch.SolarSim.mods.JvmModBackend(net.notaglitch.solarsim.api.ModPlatform.DESKTOP,
                new File(dir, "mods"), new File(dir, "cache"), List.of(), null, null));
        ModManager.install(mm);
        // here the game takes a server's mods through ModHooks; this is what DesktopModHooks does with them
        var push = new net.notaglitch.SolarSim.mods.ModPushSession();
        ModHooks.install((ModHooks.Provider) java.lang.reflect.Proxy.newProxyInstance(ModHooks.class.getClassLoader(),
                new Class<?>[]{ModHooks.Provider.class}, (self, m, a) -> switch (m.getName()) {
                    case "receiveChunk" -> push.acceptChunk((String) a[0], mm);
                    case "onDisconnectServer" -> { push.clear(); mm.unloadServerSessionMods(); yield null; }
                    case "isUiOpen" -> false;
                    case "uiTargets", "activateForWorldSlot" -> List.of();
                    case "worldSelection", "stateForClients" -> "";
                    default -> null;
                }));
        var p = new DedicatedServerTest.Player(args[2]);
        var commands = new java.util.concurrent.ConcurrentLinkedQueue<String>();
        Thread t = new Thread(() -> {
            try (var r = new BufferedReader(new InputStreamReader(System.in))) {
                for (String l; (l = r.readLine()) != null; ) commands.add(l);
            } catch (IOException ignored) {}
            commands.add("quit");
        }, "commands");
        t.setDaemon(true);
        t.start();
        p.sim.joinRelayAt(args[0], args[1], "", "Overrides");
        String last = "";
        while (true) {
            for (String c; (c = commands.poll()) != null; ) {
                switch (c) {
                    case "accept" -> p.sim.coop.net.link.send("MOD_ACCEPT", "1");
                    case "leave" -> p.sim.leaveCoop();
                    case "join" -> p.sim.joinRelayAt(args[0], args[1], "", "Overrides");
                    case "quit" -> { if (p.sim.coop != null) p.sim.leaveCoop(); Net.stop(); System.exit(0); }
                }
            }
            p.tick();
            String s = "joined=" + p.joined() + " mods=" + mm.activeMods().size() + " ship=" + (p.sim.civ == null ? "none" : War.shipCr(p.sim.civ)
                    + " jump=" + p.sim.civ.reqOf(Civ.TECHS[Civ.T_JUMP]).length + " rich=" + (p.sim.civ.res[Civ.CR] > 5e5));
            if (!s.equals(last)) System.out.println("STATE " + (last = s));
            Thread.sleep(16);
        }
    }
}
