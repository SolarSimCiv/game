package net.notaglitch.SolarSim;

import java.nio.charset.StandardCharsets;
import org.teavm.interop.Address;
import org.teavm.interop.Import;

/**
 * Plays the console game without a screen, from a script, so its online play can be tried against real servers on a
 * Linux PC (see console/nettest/README.md). Not part of any console build.
 */
public final class ConsoleNetCheck {
    @Import(name = "hb_check_script") private static native int script(Address out, int cap);
    @Import(name = "hb_check_shot") private static native int shot(Address file);
    @Import(name = "hb_check_input") private static native void input(int kind, float a, float b);

    public static void main(String[] args) throws Exception {
        byte[] buf = new byte[4096];
        String[] lines = new String(buf, 0, script(Address.ofData(buf), buf.length), StandardCharsets.UTF_8).split(";");
        ConsoleMain.start();
        SimView sim = ConsoleMain.instance.sim;
        for (String raw : lines) {
            String[] a = raw.trim().split(" +");
            say("> " + raw.trim());
            switch (a[0]) {
                case "name": sim.prefs().edit().putString("multiplayerName", a[1]).apply(); break;
                case "relay": sim.prefs().edit().putString("relay", a[1]).apply(); break;
                case "species": sim.prefs().edit().putInt("vsSpecies", Integer.parseInt(a[1])).apply(); break;
                case "frames": frames(Integer.parseInt(a[1]) * 1000L); break;
                case "find": Net.thread("check", () -> show(Net.find(a[1], 2500))); Net.runJobs(); break;
                case "list": Net.thread("check", () -> show(Net.listRelay(a[1], 4000))); Net.runJobs(); break;
                case "private": Net.thread("check", () -> show(Net.listPrivateServer(a[1], 4000))); Net.runJobs(); break;
                case "servers": sim.findServers(); Net.runJobs(); frames(200); show(sim.servers); break;
                case "pick": sim.joinListed(sim.servers.get(Integer.parseInt(a[1]))); Net.runJobs(); break;
                case "directory": Net.thread("check", () -> {
                        try {
                            for (RelayDirectory.Entry e : RelayDirectory.fetch()) say("relay " + e.name + " at " + e.address);
                        } catch (Exception e) { say("directory failed: " + e.getMessage()); }
                    }); Net.runJobs(); break;
                case "code": { // what typing a code in Join does
                    sim.loadRelay();
                    if (a[1].matches("[0-9]{4}")) sim.joinCode(a[1]);
                    else sim.joinRelayAt(Net.relayAddr, Net.relayCodeOf(a[1]), a.length > 2 ? a[2] : "", null);
                    while (sim.searching) { ConsoleMain.frame(); Net.runJobs(); }
                    Net.runJobs();
                    break;
                }
                case "type": { // answers the box asking for text
                    long end = System.currentTimeMillis() + 10000;
                    while (sim.prompt == null && System.currentTimeMillis() < end) frames(50);
                    TextPrompt p = sim.prompt;
                    if (p == null) { say("nothing asked for text"); break; }
                    say("asked: " + p.title);
                    p.text.setLength(0);
                    p.insert(a[1]);
                    p.ok();
                    break;
                }
                case "found": say("setup menu: " + sim.vsSetup); sim.startVsCivilization(); break;
                case "new": sim.openCreate(); sim.createGalaxy(); frames(500); break;
                case "link": { // Not a Glitch sign-in with a code, as in the Social menu
                    sim.host.nagLogin();
                    long end = System.currentTimeMillis() + 20000;
                    while (!sim.host.nagSnapshot().profile.signedIn() && System.currentTimeMillis() < end) frames(50);
                    say("signed in as '" + sim.host.nagSnapshot().profile.username + "'");
                    break;
                }
                case "accounts": sim.prefs().edit().putBoolean("coopAccountOnline", true).apply(); break;
                case "host":
                    sim.prefs().edit().putString("coopGameMode", a[1]).putBoolean("coopPublic", true)
                            .putString("coopPassword", a.length > 2 ? a[2] : "").apply();
                    sim.startHosting();
                    break;
                case "shop": sim.civ.res[0] += 12345; break;
                case "rich": { // far enough along to research and launch
                    java.util.Arrays.fill(sim.civ.res, 1e6);
                    java.util.Arrays.fill(sim.civ.goals, true);
                    for (double[] m : sim.civ.matStock.values()) java.util.Arrays.fill(m, 1e6);
                    break;
                }
                case "research": { // the first technology that can be, as a tap on it does
                    for (Civ.Tech t : Civ.TECHS) if (sim.civ.canResearch(t)) {
                        say("starting " + t.name);
                        sim.civView.onUi(CivView.C_TECH + t.id);
                        break;
                    }
                    slots(sim);
                    break;
                }
                case "slots": slots(sim); break;
                case "launch": { // a station from the homeworld
                    Body home = sim.civView.find(sim.civ.homeBody);
                    Object k = sim.civView.launchWith(home, sim.civView.launchStateAt(home, new double[]{1, 0}, 0.5), Civ.K_STATION);
                    say("launched " + (k != null) + ", crafts " + sim.civ.crafts.size());
                    break;
                }
                case "chat": sim.coop.net.send("CHAT", a[1]); break;
                case "numbers": { // every number must read back as it was written
                    java.util.Random r = new java.util.Random(Long.parseLong(a[1]));
                    int bad = 0;
                    for (int i = 0; i < 20000; i++) {
                        double d = i % 4 == 0 ? r.nextInt(2000) * 0.01 : i % 4 == 1 ? r.nextDouble() : i % 4 == 2 ? (r.nextInt(9) + 1) * Math.pow(10, r.nextInt(40) - 20) : r.nextGaussian() * 1e9;
                        float f = (float) d;
                        try {
                            if (Math.abs(Double.parseDouble(Double.toString(d)) - d) <= Math.abs(d) * 1e-15
                                    && Math.abs(Float.parseFloat(Float.toString(f)) - f) <= Math.abs(f) * 1e-6f) continue;
                        } catch (RuntimeException e) { }
                        bad++;
                    }
                    say(bad + " numbers went wrong, random check " + r.nextLong() + " " + "wrap around".repeat(9).hashCode());
                    break;
                }
                case "stall": { // a game busy with something else for that long
                    long end = System.currentTimeMillis() + Integer.parseInt(a[1]) * 1000L;
                    while (System.currentTimeMillis() < end) { }
                    break;
                }
                case "mods": { // what the Mods screen lists, and whether each mod may be used
                    long t0 = System.nanoTime();
                    mods().scanInstalled(true);
                    say("checked in " + (System.nanoTime() - t0) / 1000000 + " ms, on everywhere " + mods().globalEnabledIds());
                    for (net.notaglitch.SolarSim.mods.ConsoleModManager.InstalledEntry e : mods().installedList())
                        say("  " + e.file.getName() + ": " + e.archive.id + " " + e.archive.version + (e.archive.usable() ? " OK, " : " REFUSED, ") + e.archive.statusMessage);
                    break;
                }
                case "modtoggle": mods().toggleGlobal(a[1]); break;
                case "modtap": { // presses the n-th thing on the Mods screen, as a controller would
                    frames(50);
                    java.util.List<android.graphics.RectF> t = ModHooks.uiTargets();
                    int n = Integer.parseInt(a[1]);
                    say("mods screen " + (ModHooks.isUiOpen() ? "open" : "closed") + ", " + t.size() + " targets");
                    if (n >= 0 && n < t.size()) mods().onTap(t.get(n).centerX(), t.get(n).centerY());
                    break;
                }
                case "accept": { // says yes to a server's mods, and waits until they are on
                    long end = System.currentTimeMillis() + 20000;
                    while ((sim.coop == null || !sim.coop.joinedMods.accept()) && System.currentTimeMillis() < end) frames(50);
                    frames(3000);
                    break;
                }
                case "running": { // the mods that are on, in the order they started in, and what the game last said
                    StringBuilder on = new StringBuilder();
                    for (var m : net.notaglitch.SolarSim.mods.ModManager.get().activeMods()) on.append(' ').append(m.id());
                    say("running:" + on + " | " + sim.toastText);
                    break;
                }
                case "order": sim.civView.order((Object[]) a[1].split(",")); break; // something with mod content, as its buttons do
                case "modstate": say("mods: " + mods().stateForClients() + ", income x" + sim.civ.fx.of(ModEffects.CREDITS)
                        + ", res " + java.util.Arrays.toString(sim.civ.res)); break;
                case "craft": { // a craft of that kind circling the homeworld, and the camera on it
                    Body host = null;
                    for (Body b : sim.bodies) if (b.name != null && b.name.equals(sim.civ.homeBody)) host = b;
                    double dist = host.r * 2.4, speed = SimView.circularSpeed(host.m, dist);
                    Civ.CraftRec k = new Civ.CraftRec();
                    k.sys = sim.currentSystem.index;
                    k.kind = Integer.parseInt(a[1]);
                    k.name = "Craft";
                    k.ref = k.host = host.name;
                    k.orbit = true;
                    k.rx = dist;
                    k.rvy = speed;
                    sim.civ.crafts.add(k);
                    sim.civView.spawnLive(k);
                    frames(100);
                    break;
                }
                case "overlay": sim.civView.openOverlay(Integer.parseInt(a[1])); frames(300); break;
                case "load": sim.loadSlot(Integer.parseInt(a[1])); break;
                case "save": sim.saveGame(); break;
                case "days": sim.civ.day += Integer.parseInt(a[1]); frames(100); break;
                case "shot": { // a picture of the next frame
                    byte[] file = (a[1] + "\0").getBytes(StandardCharsets.UTF_8);
                    shot(Address.ofData(file));
                    ConsoleMain.frame();
                    ConsoleMain.frame();
                    break;
                }
                case "tap": input(0, Float.parseFloat(a[1]), Float.parseFloat(a[2])); frames(150); break;
                case "press": input(1, Float.parseFloat(a[1]), 0); frames(150); break;
                case "stick": input(2, Float.parseFloat(a[1]), Float.parseFloat(a[2])); break;
                case "leave": sim.leaveCoop(); break;
                case "galcheck": {
                    long seed = Long.parseLong(a[1]);
                    int type = Integer.parseInt(a[2]);
                    int stars = Integer.parseInt(a[3]);
                    int hab = Integer.parseInt(a[4]);
                    int lanesArg = Integer.parseInt(a[5]);
                    int gen = Integer.parseInt(a[6]);
                    Galaxy g = new Galaxy("Check", seed, type, stars, hab, lanesArg, gen);
                    long hash = 1125899906842597L;
                    for (Galaxy.StarSys s : g.systems) {
                        hash = 31 * hash + (s.name == null ? 0 : s.name.hashCode());
                        hash = 31 * hash + Long.hashCode(s.seed);
                        hash = 31 * hash + s.kind;
                        hash = 31 * hash + (s.habitable ? 1 : 0);
                        for (Galaxy.Planet p : s.planets) {
                            hash = 31 * hash + (p.name == null ? 0 : p.name.hashCode());
                            hash = 31 * hash + p.type;
                        }
                    }
                    StringBuilder s16 = new StringBuilder();
                    if (g.systems.size() > 16) {
                        Galaxy.StarSys sys = g.systems.get(16);
                        s16.append(sys.name).append(" [");
                        for (int i = 0; i < sys.planets.size(); i++) {
                            if (i > 0) s16.append(", ");
                            s16.append(sys.planets.get(i).name);
                        }
                        s16.append(']');
                    }
                    String s21 = g.systems.size() > 21 ? g.systems.get(21).name : "";
                    int arms = new java.util.Random(seed).nextInt(3) + 2;
                    say("galcheck arms=" + arms + " count=" + g.systems.size()
                            + " sys16=" + s16 + " sys21=" + s21 + " hash=" + hash);
                    break;
                }
                case "gen": { // a galaxy made the way a mod makes them: gen ID SEED STARS, or gen - for the usual kind
                    var def = a[1].equals("-") ? null : net.notaglitch.SolarSim.mods.ModManager.get().previewWorldGensForSlot(-1).stream()
                            .filter(d -> d.id().toString().equals(a[1])).findFirst().orElseThrow();
                    WorldGen w = def == null ? null : WorldGen.of(def);
                    long at = System.nanoTime();
                    Galaxy g = new Galaxy("Check", Long.parseLong(a[2]), 0, Integer.parseInt(a[3]), 40, 1, Galaxy.GEN, w);
                    long ms = (System.nanoTime() - at) / 1000000;
                    boolean same = w == null || shape(g) == shape(g.remade(WorldGen.read(w.text())));
                    say("gen " + a[1] + " shape=" + shape(g) + " same=" + same + " in " + ms + " ms");
                    if (def != null) {
                        sim.openCreate();
                        sim.cStars = Integer.parseInt(a[3]);
                        while (!sim.cWorldGen.equals(a[1])) sim.cycleCreateWorldGen(1);
                    }
                    break;
                }
                case "parity": { // the parity mod's sixty days, to compare with parity/expected.txt
                    mods().toggleGlobal("parity");
                    say("missing " + mods().activateForWorldSlot(7));
                    ParityRun.run(sim);
                    break;
                }
                case "people": sim.cCustomSpecies = a[1]; break; // a mod's species, for create
                case "home": {
                    for (Galaxy.Planet h : sim.galaxy.systems.get(sim.civ.homeSys).planets) if (h.name.equals(sim.civ.homeBody))
                        say("home " + sim.civ.speciesName() + ": type " + h.type + ", colony " + sim.civ.colonies.get(0).ptype + ", farms up to " + sim.civ.maxFarm(sim.civ.colonies.get(0)) + ", living " + h.living());
                    break;
                }
                case "atlas": { // the Technology Atlas, zoomed that much at a mod's technologies
                    sim.civView.openOverlay(CivView.O_RESEARCH);
                    frames(200);
                    sim.civView.techTree.zoomAt(0.01f, sim.getWidth() / 2f, sim.getHeight() / 2f);
                    frames(200);
                    sim.civView.techTree.onUi(TechTreeMap.MOD_FOCUS);
                    sim.civView.techTree.closeCard();
                    for (int i = Integer.parseInt(a[1]); i > 0; i--) {
                        sim.civView.techTree.show(TechTreeMap.MOD_NODE);
                        sim.civView.techTree.zoomAt(1.1f, sim.getWidth() / 2f, sim.getHeight() / 2f);
                        frames(60);
                    }
                    break;
                }
                case "techs": { // the game's own technologies, this many percent of the usual size, and how long the slowest frame took
                    sim.civView.openOverlay(CivView.O_RESEARCH);
                    sim.civView.techTree.reset();
                    sim.civView.techTree.zoomAt(Integer.parseInt(a[1]) / 100f, sim.getWidth() / 2f, sim.getHeight() / 2f);
                    long slowest = 0;
                    for (int i = 0; i < 120; i++) {
                        long from = System.nanoTime();
                        frames(1);
                        slowest = Math.max(slowest, System.nanoTime() - from);
                    }
                    say("techs slowest frame " + slowest / 1000000 + " ms");
                    break;
                }
                case "create": sim.createGalaxy(); frames(500); break;
                case "day": { // that many whole days, one at a time
                    for (int i = Integer.parseInt(a[1]); i > 0; i--) {
                        sim.civ.day = Math.floor(sim.civ.day) + 1;
                        Quests.day(sim.civ, sim.galaxy, (int) sim.civ.day);
                    }
                    break;
                }
                case "story": {
                    StringBuilder s = new StringBuilder();
                    for (var q : sim.civ.modState.quests.entrySet()) s.append(' ').append(q.getKey()).append('=').append(q.getValue().stage);
                    for (Civ.Rival r : sim.civ.rivals) if (!r.def.isEmpty()) s.append(" | ").append(r.full()).append(' ').append(r.role).append(' ').append(sim.civ.rivalWorlds(r.id));
                    say("recipe " + (sim.galaxy.recipe == null ? "-" : sim.galaxy.recipe.def.id()) + " shape=" + shape(sim.galaxy) + s + ", ships " + sim.civ.fleet);
                    break;
                }
                case "state": state(sim); break;
                default: say("unknown: " + a[0]);
            }
        }
        state(sim);
        Net.stop();
        ConsoleNative.platformShutdown();
    }

    private static net.notaglitch.SolarSim.mods.ConsoleModManager mods() { return ConsoleMain.instance.mods; }

    /** what every device must agree on */
    static long shape(Galaxy g) {
        long hash = 1125899906842597L;
        for (Galaxy.StarSys s : g.systems) {
            hash = 31 * hash + s.name.hashCode();
            hash = 31 * hash + s.kind;
            for (Galaxy.Planet p : s.planets) hash = 31 * (31 * hash + p.name.hashCode()) + p.type * 9 + p.moons.size();
        }
        return hash;
    }

    private static void frames(long ms) {
        long end = System.currentTimeMillis() + ms;
        while (System.currentTimeMillis() < end) {
            ConsoleMain.frame();
            Net.runJobs();
            toasts(ConsoleMain.instance.sim);
        }
    }

    private static void slots(SimView sim) {
        say("researching " + java.util.Arrays.toString(sim.civ.slotTech) + ", crafts " + sim.civ.crafts.size() + ", science " + (long) sim.civ.res[Civ.SCI]);
    }

    private static void toasts(SimView sim) {
        for (String t : sim.toastText) say("toast: " + t);
        sim.toastText.clear();
        sim.toastTime.clear();
    }

    private static void show(java.util.List<Net.Found> found) {
        say(found.size() + " games");
        for (Net.Found g : found) say("  " + (g.addr != null ? g.addr : g.relay) + " " + g.code + " '" + g.name + "' " + g.mode
                + " " + g.players + "/" + g.max + " proto " + g.proto + (g.dedicated ? " dedicated" : "") + (g.locked ? " locked" : "") + " " + g.pingMs + " ms");
    }

    private static void state(SimView sim) {
        Coop c = sim.coop;
        Runtime rt = Runtime.getRuntime();
        say("screen " + sim.screen + (sim.galaxy == null ? "" : ", galaxy '" + sim.galaxy.name + "' of " + sim.galaxy.systems.size())
                + (sim.civ == null ? ", no civilization" : ", day " + (int) sim.civ.day + ", res0 " + (long) sim.civ.res[0] + ", planets " + sim.civ.colonies.size()));
        if (sim.civ != null) {
            String curSys = sim.currentSystem == null ? "null" : (sim.currentSystem.index + ":" + sim.currentSystem.name);
            String sel = sim.selected == null ? "null" : sim.selected.name;
            boolean owned = sim.currentSystem != null && sim.selected != null
                    && sim.civ.colony(sim.currentSystem.index, sim.selected.name) != null;
            say("homeSys=" + sim.civ.homeSys + " homeBody=" + sim.civ.homeBody
                    + " curSys=" + curSys + " selected=" + sel + " homeOwned=" + owned);
        }
        if (c == null) say("not in a game");
        else say((c.net.host ? "hosting " : "joined ") + c.net.mode + ", started " + c.started + ", id " + c.net.myId + ", code " + c.net.shareCode()
                + (c.net.host ? " / " + c.net.wifiCode() + ", relay '" + c.net.relayStatus + "'" : "") + ", players " + c.net.roster().toString().replace('\t', ':')
                + (c.net.closed ? ", CLOSED" : ""));
        toasts(sim);
        System.gc();
        say("heap " + (rt.totalMemory() - rt.freeMemory()) / 1024 + "K of " + rt.totalMemory() / 1024 + "K");
    }

    private static void say(String s) { ConsoleNative.logLine("[check] " + s); }
}
