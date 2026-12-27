package net.notaglitch.SolarSim;

import static org.junit.Assert.*;

import java.io.*;
import java.nio.charset.StandardCharsets;
import java.nio.file.*;
import java.util.*;
import java.util.concurrent.LinkedBlockingQueue;
import java.util.concurrent.TimeUnit;
import java.util.zip.ZipEntry;
import java.util.zip.ZipOutputStream;
import net.notaglitch.SolarSim.mods.JvmModBackend;
import net.notaglitch.SolarSim.mods.ModManager;
import net.notaglitch.solarsim.api.ModPlatform;
import org.junit.*;

/**
 * What mods can do in each kind of game: single player, a game one of the players hosts (co-op and Versus), and a
 * dedicated server. Every player is a process of its own, as each has its own copy of the mods.
 */
public class MultiplayerModsTest {
    private static final String MOD = """
            package com.test.mp;
            import java.nio.charset.StandardCharsets;
            import java.util.*;
            import net.notaglitch.solarsim.api.*;
            import net.notaglitch.solarsim.api.event.*;
            import net.notaglitch.solarsim.api.server.*;
            public final class MpMod implements SolarSimMod {
                final List<String> log = new ArrayList<>();
                static final ModId CH = ModId.of("mp:talk");
                static byte[] b(String s) { return s.getBytes(StandardCharsets.UTF_8); }
                String who(PlayerHandle p) { return p.seatId() + "/" + p.displayName(); }
                @Override public void onLoad(ModContext ctx) {
                    ctx.network().registerChannel(CH, (ch, from, data) -> {
                        String s = new String(data, StandardCharsets.UTF_8);
                        log.add((from.isPresent() ? "server heard " + who(from.get()) : "client heard") + " " + s);
                        if (from.isPresent()) { from.get().sendPacket(CH, b("echo " + s)); }
                    });
                    ctx.events().subscribe(ServerEvents.ServerStartingEvent.class, e -> log.add("starting " + e.server.isDedicated()));
                    ctx.events().subscribe(ServerEvents.ServerStartedEvent.class, e -> log.add("started " + e.server.gameMode()));
                    ctx.events().subscribe(ServerEvents.PlayerPreJoinEvent.class, e -> { if (e.displayName.equals("mallory")) e.deny("Not you"); });
                    ctx.events().subscribe(ServerEvents.PlayerJoinEvent.class, e -> log.add("join " + e.player.displayName() + " " + e.player.isReady()));
                    ctx.events().subscribe(ServerEvents.PlayerReadyEvent.class, e -> { log.add("ready " + e.player.displayName() + " " + e.player.isReady()); e.player.sendPacket(CH, b("welcome")); });
                    ctx.events().subscribe(ServerEvents.PlayerLeaveEvent.class, e -> log.add("leave " + e.player.displayName() + " " + e.player.isConnected() + " [" + e.reason + "]"));
                    ctx.events().subscribe(ServerEvents.ChatMessageEvent.class, e -> { if (e.message().contains("secret")) e.cancel("Shh"); else e.setMessage(e.message().replace("bad", "good")); });
                    ctx.events().subscribe(ServerEvents.PrivateMessageEvent.class, e -> { if (e.message().contains("secret")) e.cancel("Shh"); else e.setMessage(e.targetName + ": " + e.message().replace("bad", "good")); });
                    ctx.events().subscribe(ServerEvents.CommandExecuteEvent.class, e -> { if (e.commandName.equals("players")) e.cancel("Not now"); });
                    if (ctx.simulation().isPresent()) {
                        ctx.events().subscribe(net.notaglitch.solarsim.api.event.SimulationEvents.WarDeclaredEvent.class, e -> { log.add("war"); e.cancel("Keep the peace"); });
                        ctx.events().subscribe(net.notaglitch.solarsim.api.event.SimulationEvents.TechResearchStartEvent.class, e -> { log.add("ask"); if (blocked) e.cancel("Forbidden knowledge"); });
                    }
                    cmd(ctx, "log", c -> { String l = String.join(", ", log); log.clear(); return "[" + l + "]"; });
                    cmd(ctx, "say", c -> { ctx.network().sendToServer(CH, b(String.join(" ", c.args()))); return "sent"; });
                    cmd(ctx, "all", c -> { ctx.network().broadcastToAll(CH, b("everyone")); return "sent"; });
                    cmd(ctx, "other", c -> { try { ctx.network().registerChannel(ModId.of("base:x"), (a, d, e) -> {}); return "taken"; } catch (IllegalArgumentException e) { return "refused"; } });
                    cmd(ctx, "block", c -> { blocked = true; return "blocked"; });
                    cmd(ctx, "args", c -> c.sender().map(this::who).orElse("console") + " " + c.args() + " " + c.isOperator());
                    cmd(ctx, "who", c -> { ServerHandle s = c.server().orElseThrow(); StringBuilder o = new StringBuilder(s.gameMode() + " " + s.isDedicated()); for (PlayerHandle p : s.players()) o.append(" ").append(who(p)).append(p.isOperator() ? "*" : "").append(p.empire().isPresent() ? "+" : "-"); return o.toString(); });
                    cmd(ctx, "msg", c -> { ServerHandle s = c.server().orElseThrow(); s.findPlayer(c.args().get(0)).orElseThrow().sendMessage("psst"); s.findPlayer(c.args().get(0)).orElseThrow().sendToast("ding"); s.broadcast("hear ye"); return "ok"; });
                    cmd(ctx, "kick", c -> { ServerHandle s = c.server().orElseThrow(); s.kick(s.findPlayer(c.args().get(0)).orElseThrow(), "Off you go"); return "ok"; });
                    cmd(ctx, "ban", c -> { ServerHandle s = c.server().orElseThrow(); s.ban(c.args().get(0), "Cheating"); return "" + s.bans(); });
                    cmd(ctx, "pause", c -> { ServerHandle s = c.server().orElseThrow(); s.setPaused(true); boolean p = s.isPaused(); s.setPaused(false); s.triggerSave(); return p + " " + s.isPaused(); });
                    cmd(ctx, "may", c -> { ServerHandle s = c.server().orElseThrow(); return s.allows(ServerPermission.PLAYERS) + " " + s.allows(ServerPermission.TIME) + " " + s.http().isPresent(); });
                    cmd(ctx, "flood", c -> { int n = Integer.parseInt(c.args().get(0)); for (int i = 0; i < n; i++) ctx.network().sendToServer(CH, b("f")); return "ok"; });
                    cmd(ctx, "tasks", c -> { int n = 0; try { for (; n < 5000; n++) ctx.scheduler().runLater(1000000, () -> {}); } catch (IllegalStateException e) { } return "" + n; });
                    cmd(ctx, "later", c -> { ctx.scheduler().runLater(3, () -> log.add("later")); return "ok"; });
                    cmd(ctx, "fund", c -> { net.notaglitch.solarsim.api.sim.EmpireHandle e = c.server().orElseThrow().findPlayer(c.args().get(0)).orElseThrow().empire().orElseThrow(); e.setWarships(Double.parseDouble(c.args().get(1))); return "" + e.warships(); });
                    cmd(ctx, "fleet", c -> "" + ctx.simulation().orElseThrow().empire().map(e -> e.warships()).orElse(-1.0));
                    ctx.commands().register("help", "mine", c -> c.reply("mod help"));
                }
                boolean blocked;
                void cmd(ModContext ctx, String name, java.util.function.Function<CommandContext, String> f) { ctx.commands().register("mp_" + name, "", c -> c.reply(f.apply(c))); }
            }
            """;
    private static final String BASE = "package com.test.base; public final class BaseMod implements net.notaglitch.solarsim.api.SolarSimMod { @Override public void onLoad(net.notaglitch.solarsim.api.ModContext ctx) { } }";

    private static File root;
    private static File base1, base2, mp, needy;
    private final List<Game> games = new ArrayList<>();
    private ModManager old;
    private DedicatedHost server;

    private static File jar(String id, String version, String cls, String source, String more) throws Exception {
        Path dir = Files.createDirectories(root.toPath().resolve("src-" + id + version)), out = Files.createDirectories(dir.resolve("out"));
        String pack = cls.substring(0, cls.lastIndexOf('.'));
        Path src = dir.resolve(cls.substring(cls.lastIndexOf('.') + 1) + ".java");
        Files.writeString(src, source);
        assertEquals(0, javax.tools.ToolProvider.getSystemJavaCompiler().run(null, null, null, "--release", "17",
                "-cp", System.getProperty("java.class.path"), "-d", out.toString(), src.toString()));
        File file = dir.resolve(id + ".ssmod").toFile();
        try (var zip = new ZipOutputStream(new FileOutputStream(file)); var files = Files.walk(out)) {
            zip.putNextEntry(new ZipEntry("mod.json"));
            zip.write(("{\"id\":\"" + id + "\",\"name\":\"" + id + "\",\"version\":\"" + version + "\",\"apiVersion\":\"0.1.0\",\"side\":\"universal\",\"entrypoint\":\"" + cls + "\","
                    + "\"packages\":[\"" + pack + "\"],\"platforms\":[\"desktop\",\"server\",\"android\"]" + more + "}").getBytes(StandardCharsets.UTF_8));
            zip.closeEntry();
            if (id.equals("base")) { // big enough to need several pieces
                byte[] noise = new byte[700_000];
                new Random(version.hashCode()).nextBytes(noise);
                zip.putNextEntry(new ZipEntry("assets/noise.txt"));
                zip.write(Base64.getEncoder().encode(noise));
                zip.closeEntry();
            }
            for (Path p : files.filter(Files::isRegularFile).toList()) {
                zip.putNextEntry(new ZipEntry(out.relativize(p).toString().replace('\\', '/')));
                zip.write(Files.readAllBytes(p));
                zip.closeEntry();
            }
        }
        return file;
    }

    @BeforeClass public static void prepare() throws Exception {
        DedicatedServerTest.relay();
        root = new File(DedicatedServerTest.data, "mp");
        DedicatedServerTest.deleteTree(root);
        base1 = jar("base", "1.0.0", "com.test.base.BaseMod", BASE, "");
        base2 = jar("base", "2.0.0", "com.test.base.BaseMod", BASE, "");
        // "a" is before "base" and "mp" after it: the order has to come from what they need
        mp = jar("mp", "1.0.0", "com.test.mp.MpMod", MOD, ",\"dependencies\":[{\"id\":\"base\",\"version\":\">=1.0.0\"}]");
        needy = jar("aneedy", "1.0.0", "com.test.needy.NeedyMod", BASE.replace("com.test.base", "com.test.needy").replace("BaseMod", "NeedyMod"),
                ",\"dependencies\":[{\"id\":\"base\",\"version\":\"<2.0.0\"}]");
    }

    @Before public void setUp() { old = ModManager.get(); }

    @After public void tearDown() {
        for (Game g : games) g.process.destroyForcibly();
        if (server != null && server.isRunning()) server.stop();
        ModManager.install(old);
        System.setProperty("solarsim.data.dir", DedicatedServerTest.data.getAbsolutePath());
    }

    /** one player's game in a process of its own */
    private final class Game {
        final Process process;
        final Writer in;
        final File dir;
        final StringBuffer log = new StringBuffer();
        final LinkedBlockingQueue<String> answers = new LinkedBlockingQueue<>();
        volatile String state = "";

        /** @param what "single", "coop" or "vs" to host, or the code of a game to join */
        Game(String what, String name, File dir, File... mods) throws Exception {
            this.dir = dir != null ? dir : new File(root, name + System.nanoTime());
            Path into = Files.createDirectories(this.dir.toPath().resolve("mods"));
            for (File m : mods) Files.copy(m.toPath(), into.resolve(m.getName()), StandardCopyOption.REPLACE_EXISTING);
            process = new ProcessBuilder(System.getProperty("java.home") + File.separator + "bin" + File.separator + "java",
                    "-Djava.awt.headless=true", "-Dsolarsim.silent=true", "-Dsolarsim.data.dir=" + this.dir.getAbsolutePath(),
                    "-cp", System.getProperty("java.class.path"), MultiplayerModsTest.class.getName(),
                    DedicatedServerTest.RELAY, what, name, this.dir.getAbsolutePath()).redirectErrorStream(true).start();
            in = new OutputStreamWriter(process.getOutputStream());
            games.add(this);
            Thread t = new Thread(() -> {
                try (var r = new BufferedReader(new InputStreamReader(process.getInputStream()))) {
                    for (String l; (l = r.readLine()) != null; ) {
                        log.append(l).append('\n');
                        if (l.startsWith("STATE ")) state = l.substring(6);
                        if (l.startsWith("ANSWER ")) answers.add(l.substring(7));
                    }
                } catch (IOException ignored) {}
            }, "mp-" + name);
            t.setDaemon(true);
            t.start();
        }

        String ask(String line) throws Exception {
            answers.clear();
            in.write(line + "\n");
            in.flush();
            String a = answers.poll(30, TimeUnit.SECONDS);
            assertNotNull(line + "\n" + tail(), a);
            return a;
        }

        String tail() { return log.substring(Math.max(0, log.length() - 4000)); }

        Game await(String... wanted) throws Exception {
            long end = System.nanoTime() + TimeUnit.SECONDS.toNanos(60);
            for (String w : wanted) while (!state.contains(w)) {
                if (System.nanoTime() > end || !process.isAlive()) fail("wanted \"" + w + "\", last \"" + state + "\"\n" + tail());
                Thread.sleep(30);
            }
            return this;
        }

        /** the mod's log, collected until it has all of these */
        String heard(String... wanted) throws Exception {
            StringBuilder all = new StringBuilder();
            long end = System.nanoTime() + TimeUnit.SECONDS.toNanos(20);
            while (true) {
                all.append(ask("run /mp_log"));
                boolean have = true;
                for (String w : wanted) have &= all.indexOf(w) >= 0;
                if (have) return all.toString();
                if (System.nanoTime() > end) fail("wanted " + Arrays.toString(wanted) + ", heard " + all + "\n" + tail());
                Thread.sleep(50);
            }
        }

        String code() throws Exception {
            await("code=S");
            int at = state.indexOf("code=S") + 6;
            return state.substring(at, state.indexOf(' ', at));
        }

        void quit() throws Exception {
            in.write("quit\n");
            in.flush();
            assertTrue(tail(), process.waitFor(30, TimeUnit.SECONDS));
        }
    }

    @Test(timeout = 120000) public void singlePlayerIsItsOwnServer() throws Exception {
        Game g = new Game("single", "solo", null, base1, mp).await("mods=base,mp ");
        assertEquals("sent", g.ask("run /mp_say hi there"));
        g.heard("server heard 0/", "hi there", "client heard echo hi there");
        g.ask("run /mp_all");
        g.heard("client heard everyone");
        g.ask("run /mp_later");
        g.heard("later");
        assertEquals("refused", g.ask("run /mp_other"));
        assertEquals("1023", g.ask("run /mp_tasks").replace("1024", "1023"));
        assertTrue("the short name is the game's", g.ask("run /mp:help").contains("mod help"));
    }

    @Test(timeout = 240000) public void aPlayerHostsCoop() throws Exception {
        Game h = new Game("coop", "hanna", null, base1, mp).await("mods=base,mp ");
        String code = h.code();
        h.heard("starting false", "started coop");
        assertTrue(h.ask("run /mp_who"), h.ask("run /mp_who").matches("coop false 0/hanna\\*\\+"));

        Game a = new Game(code, "ann", null).await("joined=true", "asked=true", "mods= ");
        h.heard("join ann false");
        assertEquals("not a word to them before they have the mod", "ok", h.ask("run /mp_msg hanna"));
        h.ask("run /mp_all");
        a.ask("accept");
        a.await("mods=base,mp ");
        h.heard("ready ann true");
        String first = a.heard("client heard welcome");
        assertFalse(first, first.contains("everyone"));
        a.ask("run /mp_say hello  you");
        String heard = h.heard("server heard 1/ann hello");
        assertTrue(heard, heard.contains("hello you") || heard.contains("hello  you"));
        a.heard("client heard echo hello");
        h.ask("run /mp_all");
        a.heard("client heard everyone");
        h.heard("client heard everyone");

        // commands reach the host's copy with their arguments, and know who sent them
        a.ask("chat /mp_args one two");
        a.await("1/ann [one, two] false");
        h.ask("chat /mp_args three");
        h.await("0/hanna [three] true");
        a.ask("chat /players");
        a.await("Not now");
        h.ask("run /mp_msg ann");
        a.await("psst", "ding", "hear ye");

        // chat
        a.ask("chat this is bad");
        h.await("this is good");
        a.ask("chat a secret");
        a.await("Shh");
        assertFalse(h.state, h.state.contains("secret"));
        h.ask("chat my bad");
        a.await("my good");

        assertEquals("true false", h.ask("run /mp_pause"));

        // someone who already has the same files needs none sent, and only agrees
        Game b = new Game(code, "ben", null, base1, mp).await("joined=true", "asked=true");
        b.ask("accept");
        b.await("mods=base,mp ");
        h.heard("ready ben true");
        assertFalse(b.tail(), b.state.contains("chunks=1"));

        // another version of a mod, which was on, rests while they are here
        Game c = new Game(code, "cat", null, base2).await("joined=true", "asked=true");
        c.ask("enable");
        c.ask("accept");
        c.await("mods=base,mp ", "base1", "Off while you're in this game");
        c.ask("leave");
        c.await("joined=false", "mods= ");
        h.heard("leave cat false [left]");
        assertFalse(h.ask("run /mp_who").contains("cat"));

        // turned away by a mod, sent away, banned
        Game m = new Game(code, "mallory", null);
        m.await("Not you", "joined=false");
        h.ask("run /mp_kick ann");
        a.await("Off you go", "joined=false", "mods= ");
        h.heard("leave ann false [kicked: Off you go]");
        a.ask("join " + code);
        a.await("joined=true", "asked=true");
        a.ask("accept");
        a.await("mods=base,mp ");
        h.heard("ready ann true");
        assertEquals("[ben]", h.ask("run /mp_ban ben"));
        b.await("You are banned from this game: Cheating", "joined=false");
        b.ask("join " + code);
        Thread.sleep(2000);
        assertTrue(b.state, b.state.contains("joined=false"));
        h.ask("chat /unban ben");
        b.ask("join " + code);
        b.await("joined=true");
        h.ask("chat /kick ben too loud");
        b.await("too loud", "joined=false");

        // too much at once is dropped, and nobody is disconnected for it
        h.heard();
        for (int i = 0; i < 6; i++) a.ask("run /mp_flood 1000");
        Thread.sleep(1500);
        int got = h.ask("run /mp_log").split("server heard").length - 1;
        assertTrue("" + got, got >= 40 && got < 300);
        a.await("joined=true");

        // closing takes everyone home
        h.quit();
        a.await("joined=false", "mods= ");
    }

    /** the SDK's example_network, as its Gradle plugin packs it */
    @Test(timeout = 120000) public void theExampleBeaconsReachEveryone() throws Exception {
        File beacons = ExampleModsTest.archives().get("example_network");
        Game h = new Game("coop", "hanna", null, beacons).await("mods=example_network ");
        Game a = new Game(h.code(), "ann", null).await("joined=true", "asked=true");
        a.ask("accept");
        a.await("mods=example_network ");
        String one = h.ask("system 1"), two = h.ask("system 2");
        a.ask("chat /beacon " + one);
        for (Game g : List.of(h, a)) shows(g, "ann: " + one);
        h.ask("chat /beacon " + two);
        for (Game g : List.of(h, a)) shows(g, "ann: " + one + " hanna: " + two);
        a.ask("chat /beacon Nowhere at all");
        a.await("There is no such system");
        Game b = new Game(h.code(), "ben", null).await("joined=true", "asked=true");
        b.ask("accept");
        shows(b, "ann: " + one + " hanna: " + two);
        a.ask("leave");
        for (Game g : List.of(h, b)) shows(g, "hanna: " + two);
        h.quit();
    }

    private static void shows(Game g, String what) throws Exception {
        String now = "";
        for (int i = 0; i < 400; i++) {
            now = g.ask("peek example_network shown").trim();
            if (now.equals(what)) return;
            Thread.sleep(50);
        }
        fail("wanted " + what + ", shows " + now + "\n" + g.tail());
    }

    @Test(timeout = 240000) public void aPlayerHostsVersus() throws Exception {
        Game h = new Game("vs", "hanna", null, base1, mp).await("mods=base,mp ");
        String code = h.code();
        h.heard("started vs");
        Game a = new Game(code, "ann", null).await("joined=true", "asked=true");
        a.ask("accept");
        a.await("mods=base,mp ");
        h.heard("ready ann true");
        String who = h.ask("run /mp_who");
        assertTrue(who, who.startsWith("vs false 0/hanna*+") && who.contains("/ann+"));
        a.ask("run /mp_say hi");
        h.heard("server heard ", "/ann hi");

        a.ask("rich");
        Thread.sleep(3500);
        assertEquals("allowed", "started", a.ask("research 1"));
        h.heard("ask");
        a.await("researching=1");
        h.ask("run /mp_block");
        assertEquals("the player's own copy doesn't mind", "started", a.ask("research 2"));
        a.await("Forbidden knowledge", "researching=1");
        Thread.sleep(3000);
        assertTrue(a.state, a.state.contains("researching=1"));
        assertFalse(a.state, a.state.contains("researching=1,"));

        h.ask("rich");
        Thread.sleep(700);
        assertEquals("the hosting player answers to the mod as well", "Forbidden knowledge", h.ask("research 1"));
        // the hosting player's mods can change anyone's civilization, and nobody else's do
        assertEquals("7.0", h.ask("run /mp_fund hanna 7"));
        assertEquals("7.0", h.ask("run /mp_fleet"));
        assertEquals("9.0", h.ask("run /mp_fund ann 9"));
        String fleet = "";
        for (int i = 0; i < 100 && !fleet.equals("9.0"); i++) { fleet = a.ask("run /mp_fleet"); Thread.sleep(50); }
        assertEquals("9.0", fleet);
        Thread.sleep(3000);
        assertEquals("it stays", "9.0", a.ask("run /mp_fleet"));
        assertEquals("7.0", h.ask("run /mp_fleet"));
        a.ask("vswar 0");
        a.await("Keep the peace");
        h.heard("war");
        a.await("joined=true");
    }

    @Test(timeout = 240000) public void modsThatDontFit() throws Exception {
        // what a mod needs isn't there, or is the wrong version
        Game g = new Game("single", "solo", null, mp).await("mods= ", "mp:MISSING_DEPENDENCY:Needs base >=1.0.0");
        Game w = new Game("single", "wrong", null, base2, needy, mp).await("mods=base,mp ", "aneedy:MISSING_DEPENDENCY:Needs base <2.0.0, but 2.0.0 is installed");
        Game o = new Game("single", "order", null, needy, base1, mp).await("mods=base,aneedy,mp ");
        for (Game x : List.of(g, w, o)) x.quit();

        // a server that doesn't send its mods
        startServer("nopush", x -> x.modsPushClientMods = false, base1, mp);
        Game none = new Game(server.code(), "none", null);
        none.await("and doesn't send it", "joined=false");
        Game other = new Game(server.code(), "other", null, base2, mp);
        other.await("and doesn't send it", "joined=false", "mods= ");
        Game same = new Game(server.code(), "same", null, base1, mp).await("asked=true");
        same.ask("accept");
        same.await("mods=base,mp ");
    }

    private void startServer(String name, java.util.function.Consumer<DedicatedHost.Options> change, File... mods) throws Exception {
        File dir = new File(root, "server-" + name);
        Path into = Files.createDirectories(dir.toPath().resolve("mods"));
        for (File m : mods) Files.copy(m.toPath(), into.resolve(m.getName()), StandardCopyOption.REPLACE_EXISTING);
        System.setProperty("solarsim.data.dir", dir.getAbsolutePath());
        var o = new DedicatedHost.Options();
        o.relay = DedicatedServerTest.RELAY;
        o.accountRequired = false;
        o.offlineRegistration = false;
        o.name = "Mp";
        o.gameMode = "coop";
        o.seed = 4242;
        o.maxPlayers = 4;
        o.modsEnabled = true;
        o.modsDir = into.toString();
        change.accept(o);
        server = new DedicatedHost(o);
        server.start();
        for (int i = 0; i < 200 && server.code().isEmpty(); i++) Thread.sleep(50);
        assertFalse("got a room code", server.code().isEmpty());
    }

    private String console(String line) { return server.admin(line); }

    private String serverHeard(String... wanted) throws Exception {
        StringBuilder all = new StringBuilder();
        long end = System.nanoTime() + TimeUnit.SECONDS.toNanos(20);
        while (true) {
            all.append(console("mp_log"));
            boolean have = true;
            for (String w : wanted) have &= all.indexOf(w) >= 0;
            if (have) return all.toString();
            if (System.nanoTime() > end) fail("wanted " + Arrays.toString(wanted) + ", heard " + all);
            Thread.sleep(50);
        }
    }

    @Test(timeout = 240000) public void aDedicatedServerWithLimits() throws Exception {
        java.util.function.Consumer<DedicatedHost.Options> rules = o -> {
            o.modsPolicy.set("denied_permissions", "mp:time, *:http");
            o.modsPolicy.set("command_access", "mp_who=operator, mp:mp_all=nobody");
            o.modsPolicy.set("max_tasks", "10");
            o.modsPolicy.set("blocked_mods", "aneedy");
        };
        startServer("limits", rules, base1, mp, needy);
        String mods = console("mods");
        assertTrue(mods, mods.contains("aneedy is off: Blocked by this server's settings") && mods.contains("mp v1.0.0"));
        serverHeard("starting true", "started coop");
        Game a = new Game(server.code(), "ann", null).await("joined=true", "asked=true");
        a.ask("accept");
        a.await("mods=base,mp ");
        serverHeard("join ann false", "ready ann true");
        a.heard("client heard welcome");
        a.ask("run /mp_say hi");
        serverHeard("/ann hi");
        a.heard("client heard echo hi");
        assertEquals("true false false", console("mp_may"));
        assertEquals("a mod that may not touch time changes nothing", "false false", console("mp_pause"));
        assertEquals("10", console("mp_tasks"));
        assertEquals("/mp_all is turned off here", console("mp_all"));
        assertTrue(console("mp_who"), console("mp_who").matches("coop true [0-9]+/ann\\+"));
        a.ask("chat /mp_who");
        Thread.sleep(1000);
        assertFalse(a.state, a.state.contains("coop true"));
        a.ask("chat /mp_args x y");
        a.await("/ann [x, y] false");
        console("mp_msg ann");
        a.await("psst", "ding", "hear ye");
        a.ask("chat so bad");
        a.await("Sent as: so good");

        var out = new java.util.concurrent.CompletableFuture<String>();
        server.posted.add(() -> {
            var why = new StringBuilder();
            Net.Peer ann = server.sim.coop.net.peers.iterator().next();
            ModPlayers hooks = (ModPlayers) PlayerHooks.on;
            out.complete(hooks.privateMessage(ann, "ben", "too bad", why) + " " + hooks.privateMessage(ann, "ben", "a secret", why) + " " + why);
        });
        assertEquals("ben: too good null Shh", out.get(30, TimeUnit.SECONDS));

        // a ban is still there after a restart, and so is what the game had
        assertEquals("[ann]", console("mp_ban ann"));
        a.await("You are banned from this game: Cheating", "joined=false", "mods= ");
        String day = "" + (int) server.sim.civ.day;
        server.stop();
        startServer("limits", rules, base1, mp, needy);
        assertTrue("the same galaxy", server.sim.civ.day >= Integer.parseInt(day));
        assertEquals("Banned: ann", console("bans"));
        a.ask("join " + server.code());
        a.await("joined=false");
        Thread.sleep(2000);
        assertTrue(a.state, a.state.contains("joined=false"));
        assertEquals("ann may join again", console("unban ann"));
        a.ask("join " + server.code());
        a.await("joined=true", "asked=true");
        a.ask("accept");
        a.await("mods=base,mp ");
        serverHeard("ready ann true");
        assertEquals("player kicked", console("kick ann bye now"));
        a.await("bye now", "joined=false");
        serverHeard("leave ann false [kicked: bye now]");
    }

    // ---------------------------------------------------------------- a player's process

    public static void main(String[] args) throws Exception {
        File dir = new File(args[3]);
        boolean opens = args[1].equals("single") || args[1].equals("coop") || args[1].equals("vs");
        // who opens a game has its mods on; who joins one has them installed, but off
        var mm = new ModManager(new JvmModBackend(ModPlatform.DESKTOP, opens ? new File(dir, "none") : new File(dir, "mods"), new File(dir, "cache"),
                opens ? List.of(new File(dir, "mods")) : List.of(), null, null));
        ModManager.install(mm);
        ModHooks.install(new DesktopModHooks());
        mm.scanInstalledMods();
        var p = new DedicatedServerTest.Player(args[2]);
        var commands = new java.util.concurrent.ConcurrentLinkedQueue<String>();
        Thread t = new Thread(() -> {
            try (var r = new BufferedReader(new InputStreamReader(System.in))) {
                for (String l; (l = r.readLine()) != null; ) commands.add(l);
            } catch (IOException ignored) {}
            System.exit(0);
        }, "commands");
        t.setDaemon(true);
        t.start();
        SimView v = p.sim;
        v.prefs().edit().putString("multiplayerName", args[2]).apply();
        Net.relayAddr = args[0];
        if (opens) {
            v.screen = 1;
            v.openCreate();
            v.cSeed = 4242;
            v.cStars = 60;
            v.cDirty = true;
            v.createGalaxy();
            mm.activateForWorldSlot(v.currentSlot);
            v.modsLoaded(true);
            if (!args[1].equals("single")) { // as startHosting does, without opening this machine's router
                var o = new Net.HostOptions();
                o.lan = false;
                o.mode = args[1];
                o.maxPlayers = 8;
                v.coop = new Coop(v, Net.startHost(args[2], "Mp", o));
            }
        } else v.joinRelayAt(args[0], args[1], "", "Mp");
        List<String> said = new ArrayList<>();
        String last = "";
        boolean accepting = false;
        while (true) {
            if (accepting && v.coop != null && v.coop.joinedMods.accept()) accepting = false;
            for (String c; (c = commands.poll()) != null; ) {
                String[] w = c.split(" ", 2);
                String answer = "ok";
                try {
                    switch (w[0]) {
                        case "accept" -> accepting = true;
                        case "enable" -> { for (var m : mm.discoveredMods()) mm.activateMod(m, -1); }
                        case "leave" -> v.leaveCoop();
                        case "join" -> {
                            said.clear();
                            v.toastText.clear();
                            v.joinRelayAt(args[0], w[1], "", "Mp");
                        }
                        case "quit" -> {
                            if (v.coop != null) v.leaveCoop();
                            Thread.sleep(500);
                            System.exit(0);
                        }
                        case "chat" -> v.coop.chat(w[1]);
                        case "run" -> answer = PlayerHooks.on.run(null, true, ChatCommands.verb(w[1]), w[1]);
                        case "rich" -> {
                            Arrays.fill(v.civ.goals, true);
                            Arrays.fill(v.civ.res, 1e6);
                            for (double[] m : v.civ.matStock.values()) Arrays.fill(m, 1e6);
                            v.civ.tech[techs(v.civ)[0]] = true;
                            Arrays.fill(v.civ.slotTech, -1);
                        }
                        case "research" -> {
                            Civ.Tech tech = Civ.TECHS[techs(v.civ)[Integer.parseInt(w[1])]];
                            answer = v.civ.research(tech) ? "started" : v.civ.refused != null ? v.civ.refused : "refused";
                        }
                        case "system" -> answer = v.galaxy.systems.get(Integer.parseInt(w[1])).name;
                        case "peek" -> { // a field of a mod's own: its id and the name
                            String[] f = w[1].split(" ");
                            answer = "";
                            for (var m : mm.activeMods()) if (m.id().equals(f[0])) {
                                var field = m.instance.getClass().getDeclaredField(f[1]);
                                field.setAccessible(true);
                                answer = String.valueOf(field.get(m.instance));
                            }
                        }
                        case "vswar" -> v.coop.warAction(Integer.parseInt(w[1]), false);
                    }
                } catch (Throwable e) {
                    e.printStackTrace();
                    answer = "threw " + e;
                }
                System.out.println("ANSWER " + String.valueOf(answer).replace('\n', ' '));
            }
            p.tick();
            for (Object o : v.toastText) if (!said.contains(String.valueOf(o))) said.add(String.valueOf(o));
            if (v.civView != null) for (var log : List.of(v.civView.hub.feed, v.civView.hub.chatLog)) for (Hub.Feed f : new ArrayList<>(log)) if (!said.contains(f.text)) said.add(f.text);
            StringBuilder s = new StringBuilder("joined=" + p.joined() + " asked=" + ModHooks.isUiOpen() + " mods=");
            s.append(String.join(",", mm.activeMods().stream().map(net.notaglitch.SolarSim.mods.ModContainer::id).toList())).append(' ');
            mm.activeMods().stream().filter(m -> m.id().equals("base")).forEach(m -> s.append("base").append(m.manifest.version().charAt(0)).append(' '));
            for (var m : mm.discoveredMods()) if (!mm.isActive(m.id())) s.append(m.id()).append(':').append(m.status).append(':').append(m.statusMessage).append(' ');
            if (v.coop != null && v.coop.net.host && v.coop.net.relayCode != null) s.append("code=S").append(v.coop.net.relayCode).append(' ');
            if (v.civ != null) {
                int[] some = techs(v.civ);
                StringJoiner r = new StringJoiner(",");
                for (int x : v.civ.slotTech) for (int i = 0; i < some.length; i++) if (x == some[i]) r.add("" + i);
                s.append("researching=").append(r).append(' ');
            }
            s.append("said=").append(said);
            String line = s.toString().replace('\n', ' ');
            if (!line.equals(last)) System.out.println("STATE " + (last = line));
            Thread.sleep(16);
        }
    }

    private static int[] some;

    /** the technology a young civilization starts with, then two it can go on to */
    private static int[] techs(Civ any) {
        if (some != null) return some;
        Civ c = Civ.found(0, "Sol", "Earth", 10, any.species);
        Arrays.fill(c.res, 1e6);
        Arrays.fill(c.goals, true);
        int first = Arrays.stream(Civ.TECHS).filter(c::canResearch).findFirst().orElseThrow().id;
        c.tech[first] = true;
        int[] next = Arrays.stream(Civ.TECHS).filter(c::canResearch).mapToInt(x -> x.id).limit(2).toArray();
        return some = new int[]{first, next[0], next[1]};
    }
}
