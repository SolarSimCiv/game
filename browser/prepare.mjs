// ../app and ../console/core (the console version's sources, as they are) -> gen/java (what the browser build compiles)
import fs from 'node:fs'; import path from 'node:path';
const parity = process.env.PARITY === '1', out = parity ? 'gen-parity/java' : 'gen/java', // PARITY=1: a build that only compares scripts with the other versions (parity.mjs)
   G = 'net/notaglitch/SolarSim/';
if (fs.existsSync(out)) for (const f of fs.readdirSync(out)) fs.rmSync(out + '/' + f, { recursive: true, force: true });
const skip = new Set(['MainActivity','AndroidPads','PadStrip','AndroidDiscordSocial','AndroidLauncherScreen','NagAndroidStore','NagAndroidAvatar',
  'NagAndroidFriends','DiscordAndroidTokenStore','CrashReport','Net','Online','NagApi','NagController','RelayDirectory','MultiplayerAccountCrypto',
  'CivName','NagIdentity','SolarSimLog','WorldFiles','CloudHttp'].map(n => n + '.java'));
const mine = new Set(['CloudSaves.java', 'CloudHttp.java', 'ConsoleNative.java', 'FileSharedPreferences.java', 'SaveFolders.java']); // replaced by src/
const patches = {
  [G + 'Benchmark.java']: [['static Uploader uploader = json -> post(UPLOAD_URL, json);', 'static Uploader uploader = json -> null;'],
    ['rt.availableProcessors()', '1'], ['rt.maxMemory()', '0L']],
  [G + 'Icons.java']: [['            case 0:\n                stroke();', `            case 60: case 61: case 62: // up, down, both: see BrowserSaves
                stroke();
                for (int k = i == 61 ? 1 : 0; k < (i == 60 ? 1 : 2); k++) {
                    float ax = f + (i == 62 ? (k * 2 - 1) * 0.38f * f3 : 0f), s = k == 0 ? -1f : 1f, tip = f2 + s * 0.7f * f3, w = (i == 62 ? 0.3f : 0.45f) * f3;
                    canvas.drawLine(ax, f2 - s * 0.7f * f3, ax, tip, this.p);
                    canvas.drawLine(ax, tip, ax - w, tip - s * w, this.p);
                    canvas.drawLine(ax, tip, ax + w, tip - s * w, this.p);
                }
                break;
            case 0:
                stroke();`]],
  [G + 'SimView.java']: [
    // the browser has its own cloud saves, in the list itself (BrowserCloud.java); CloudSaves.java here is empty
    [/\n            btn\(CloudSaves\.U_OPEN, [^\n]*/, ''], [/\n        if \(f6 \+ 52\.0f \* this\.dp > this\.listRect\.top\) btn\(CloudSaves\.U_OPEN, [^\n]*\n        f6 \+= 60\.0f \* this\.dp;/, ''],
    // no Quit in a browser: you close the page. The title screen and the pause menu have a fullscreen button instead
    [/float third = [\s\S]*?y, f \+ f4, y \+ f3\);/, 'btn(U_T_OPTIONS, 11, U_CARD_CLOSE, "Options", false, f, y, f + half, y + f3);\n            btn(U_T_MODS, 11, 2, "Mods", false, f + half + f5, y, f + f4, y + f3);'],
    ['        if (achievements || leaderboards) {\n            y += f3 + f5;', '        int full = ConsoleNative.fullscreenMode();\n        if (full < 2) y += f3 + f5;\n        if (full < 2) btn(U_T_QUIT, 11, full == 1 ? Icons.SHRINK : Icons.GROW, full == 1 ? "Leave fullscreen" : "Fullscreen", false, f, y, f + f4, y + f3);\n        if (achievements || leaderboards) {\n            y += f3 + f5;'],
    ['int mainRows = 1 +', 'int mainRows = (ConsoleNative.fullscreenMode() == 2 ? 1 : 2) +'], ['        if (!mods.isEmpty()) { // the mods', '        { // the mods'],
    [/btn\(U_T_OPTIONS, 11, U_CARD_CLOSE, "Options", false,\s*f, y, f \+ half, y \+ f3\)\.sub = "Sound, display";\s*btn\(U_T_QUIT[\s\S]*?"Saves first";/, 'btn(U_T_OPTIONS, 11, U_CARD_CLOSE, "Options", false, f, y, f + f4, y + f3).sub = "Sound, display";'],
    ['case "TITLE_QUIT": onScreenUi(U_T_QUIT); return true;', 'case "TITLE_QUIT": return false;'],
    [/case U_T_QUIT \/\* 504 \*\/:[\s\S]*?break;/, 'case U_T_QUIT:\n                ConsoleNative.fullscreen();\n                break;'],
    ['int[] rows = new int[n + mods];', 'int full = ConsoleNative.fullscreenMode() < 2 ? 1 : 0;\n        int[] rows = new int[n + mods + full];'], ['if (i == n - 1) for (int k = 0; k < mods; k++)', 'if (i == n - 1 && full > 0) rows[at++] = 99;\n            if (i == n - 1) for (int k = 0; k < mods; k++)'],
    ['if (rows[row] >= PAUSE_MOD) pressModEntry', 'if (rows[row] == 99) ConsoleNative.fullscreen();\n        else if (rows[row] >= PAUSE_MOD) pressModEntry'],
    ['private String gamePauseActionLabel(int action) {', 'private String gamePauseActionLabel(int action) {\n        if (action == 99) return ConsoleNative.fullscreenMode() == 1 ? "Leave Fullscreen" : "Fullscreen";'],
    ['java.net.InetSocketAddress a = Online.decode(code);', 'Net.Addr a = Online.decode(code);'],
    ['t.join(6000);', 'if (false) throw new InterruptedException();'],
    [/Net\.thread\("solar-relay-directory", \(\) -> \{\s*try \{\s*java\.util\.List<RelayDirectory\.Entry> result = RelayDirectory\.fetch\(\);/, 'RelayDirectory.fetch(result -> {'],
    [/(result\.size\(\) \+ " public relays online";\s*invalidate\(\);\s*\}\);)\s*\} catch \(Exception e\) \{/, (m, a) => a + '\n        }, () -> {'],
    [/("Directory unavailable; saved relays still available";\s*invalidate\(\);\s*\}\);)\s*\}\s*\}\);/, (m, a) => a + '\n        });'],
    [/Net\.thread\("verify-private-endpoint", \(\) -> \{\s*boolean valid = [^;]*;/, 'java.util.function.Consumer<Boolean> tried = (valid -> {'],
    [/(if \(!relay && serverMenu\) findServers\(\);\s*invalidate\(\);\s*\}\);)\s*\}\);/, (m, a) => a + '\n        });\n        if (relay) Net.probeRelay(endpoint, tried); else Net.probePrivateServer(endpoint, tried);'],
    [/Net\.thread\("net-join", new Runnable\(\) \{\s*public void run\(\) \{\s*try \{\s*final Net n = Net\.joinRelay\([\s\S]*?Couldn't reach the relay server"\);[\s\S]*?\n        \}\);/, `Net.joinRelay(relay, code, displayName, password == null ? "" : password, identity, species, accountToken, "", allowVsNearbySpawns(), n -> {
            n.hostName = "the host";
            if (gameName != null) n.gameName = gameName;
            post(() -> this.coop = new Coop(this, n));
        }, e -> post(() -> {
            netLock(false);
            toast(e.getMessage() != null ? e.getMessage() : "Couldn't reach the relay server");
        }));`],
    [/    void joinCode\(final String code\) \{[\s\S]*?\n    \}/, `    void joinCode(final String code) {
        toast("A browser can't see games on the Wi-Fi. Ask for the 6-letter code");
    }`],
    [/    void joinFound\(final Net\.Found g\) \{[\s\S]*?\n    \}/, `    void joinFound(final Net.Found g) {
        toast("A browser can't connect straight to a player. Ask for the 6-letter code");
    }`],
    [/Net\.thread\("net-list", new Runnable\(\) \{[\s\S]*?\n        \}\);/, `java.util.List<java.util.List<Net.Found>> parts = new java.util.ArrayList<>();
        java.util.LinkedHashSet<String> own = new java.util.LinkedHashSet<>(privateAddresses);
        own.removeAll(relays);
        int all = own.size() + relays.size();
        java.util.function.Consumer<java.util.List<Net.Found>> done = l -> {
            if (l != null) parts.add(l);
            if (parts.size() < all) return;
            post(() -> {
                this.searching = false;
                this.servers = mergeServers(parts);
                if (this.servers.isEmpty()) toast("No games found on the relay servers right now");
                invalidate();
            });
        };
        if (all == 0) done.accept(null);
        for (String r : own) Net.listPrivateServer(r, done);
        for (String r : relays) Net.listRelay(r, done);`],
    ['        if (this.civ == null || this.galaxy == null) return;\n        loadRelay();', '        if (this.civ == null || this.galaxy == null) return;\n        if (host == null || !host.nagSnapshot().profile.signedIn()) {\n            toast("Sign in to your Not a Glitch account to host from a browser");\n            return;\n        }\n        loadRelay();'],
    // three saves, kept by the browser: see src/.../BrowserSaves.java
    ['    void openCreate() {', '    void openCreate() {\n        if (BrowserSaves.full(this)) return;'],
    ['    void openNewGalaxy() {', '    void openNewGalaxy() {\n        if (BrowserSaves.full(this)) return;'],
    ['int i = prefs().getInt("nextSlot", 1);', 'int i = BrowserSaves.free(this);\n        ConsoleNative.keep();'],
    ['this.slots.size() + " saved galaxies"', 'BrowserSaves.count(this)'],
    ['    void onScreenUi(int i) {', '    void onScreenUi(int i) {\n        if (BrowserSaves.press(this, i)) return;'],
    ['.sub = "Your galaxies are saved automatically";', '.sub = BrowserSaves.note();\n            float cy = this.listRect.top - this.listScroll + 124.0f * this.dp;\n            cy += BrowserSaves.header(this, f2, cy, f3);\n            cy += BrowserCloud.rows(this, f2, cy, f3);\n            this.listMax = Math.max(0.0f, this.listScroll + cy - this.listRect.bottom);\n            this.listScroll = Math.min(this.listScroll, this.listMax);'],
    ['f2, (60.0f * this.dp) + this.listRect.top, f3, (116.0f * this.dp) + this.listRect.top).sub = BrowserSaves', 'f2, (60.0f * this.dp) + this.listRect.top - this.listScroll, f3, (116.0f * this.dp) + this.listRect.top - this.listScroll).sub = BrowserSaves'],
    ['        this.listMax = Math.max(0.0f, ((this.listScroll + f6) - this.listRect.top) - this.listRect.height());\n        if (this.listScroll > this.listMax) {\n            this.listScroll = this.listMax;\n        }\n    }\n\n    static String ago', '        f6 += BrowserCloud.rows(this, f2, f6, f3);\n        this.listMax = Math.max(0.0f, ((this.listScroll + f6) - this.listRect.top) - this.listRect.height());\n        if (this.listScroll > this.listMax) {\n            this.listScroll = this.listMax;\n        }\n    }\n\n    static String ago'],
    ['boolean z = jCurrentTimeMillis - this.deleteArmedAt < 4000;', 'boolean z = jCurrentTimeMillis - this.deleteArmedAt < 4000;\n        f6 += BrowserSaves.header(this, f2, f6, f3);'],
    ['float f7 = 36.0f * this.dp;', 'float f7 = 36.0f * this.dp;\n                BrowserSaves.download(this, slotInfo.id, f3 - (16.0f * this.dp) - f7, f6 + (8.0f * this.dp));'],
    [/byte\[\] file\) \{[\s\S]*?\n    \}\n/, 'byte[] file) {}\n']],
  // nothing may wait in a browser, so what waited for an answer takes it in a callback
  [G + 'Net.java']: [
    ['if (!frames.draw()) throw new IOException("Closing");', 'if (true) throw new IOException("Not in a browser");'],
    ['        while (!working && (r = jobs.poll()) != null) {', '        for (Wait w : new ArrayList<>(waits)) w.look();\n        while (!working && (r = jobs.poll()) != null) {'],
    ['    private static long now() {', `    private static final ArrayList<Wait> waits = new ArrayList<>();
    private static final class Wait {
        Until until; long end; java.util.function.Consumer<IOException> then;
        void look() {
            IOException wrong = null;
            try { if (!until.here()) { if (now() < end) return; wrong = new IOException("No answer from the relay server"); } } catch (IOException e) { wrong = e; }
            waits.remove(this);
            then.accept(wrong);
        }
    }
    /** calls back once it is here (null), or with what went wrong */
    static void when(Until until, int ms, java.util.function.Consumer<IOException> then) {
        Wait w = new Wait();
        w.until = until; w.end = now() + ms; w.then = then;
        waits.add(w);
    }

    private static long now() {`],
    [/static List<Found> listRelay\(String relay, int timeoutMs\) \{[\s\S]*?(?=    private static Found parseGame)/, `static void listRelay(String relay, java.util.function.Consumer<List<Found>> done) { list(relay, false, done); }

    static void listPrivateServer(String endpoint, java.util.function.Consumer<List<Found>> done) { list(endpoint, true, done); }

    private static void list(String relay, boolean direct, java.util.function.Consumer<List<Found>> done) {
        ArrayList<Found> out = new ArrayList<>();
        long started = now();
        int s;
        try { s = relayDial(relay, "SSCIVR1 LIST"); } catch (IOException e) { done.accept(out); return; }
        int[] n = {0};
        when(() -> {
            String l;
            while ((l = line(s)) != null) {
                if (!l.startsWith("GAME ")) return true;
                Found g = parseGame(l);
                if (g != null && (g.dedicated || !direct)) {
                    g.relay = relay.trim();
                    g.direct = direct;
                    g.pingMs = (int) Math.min(9999L, now() - started);
                    if (g.name.isEmpty()) g.name = direct ? "Private dedicated server" : "Co-op game";
                    out.add(g);
                }
                if (direct || ++n[0] >= 250) return true;
            }
            return false;
        }, 6000, e -> { ConsoleNative.sockClose(s, 0); done.accept(out); });
    }

`],
    [/static boolean probePrivateServer\([\s\S]*?(?=    private static int parseInt\()/, `static void probePrivateServer(String endpoint, java.util.function.Consumer<Boolean> done) { listPrivateServer(endpoint, l -> done.accept(!l.isEmpty())); }

    static void probeRelay(String relay, java.util.function.Consumer<Boolean> done) {
        int s;
        try { s = relayDial(relay, "SSCIVR1 LIST"); } catch (IOException e) { done.accept(false); return; }
        String[] l = new String[1];
        when(() -> (l[0] = line(s)) != null, 6000, e -> { ConsoleNative.sockClose(s, 0); done.accept(e == null && (l[0].equals("END") || l[0].startsWith("GAME "))); });
    }

`],
    [/static Net joinRelay\([\s\S]*?nearFriend, allowNearbySpawns\);\n    \}/, `static void joinRelay(String relay, String code, String myName, String password, String token, int species, String nagAccessToken, String nearFriend,
                          boolean allowNearbySpawns, java.util.function.Consumer<Net> done, java.util.function.Consumer<IOException> failed) {
        int s;
        try { s = relayDial(relay, "SSCIVR1 JOIN " + code); } catch (IOException e) { failed.accept(e); return; }
        String[] l = new String[1];
        when(() -> (l[0] = line(s)) != null, 28000, e -> { // up to 8 s to connect, then the relay gives the host 15
            if (e == null && !l[0].equals("OK")) e = new IOException(l[0].equals("NOROOM") ? "Server offline or stopped"
                    : l[0].equals("TIMEOUT") ? "Host did not respond; server offline or relay connection lost" : l[0].equals("FULL") ? "The game is full"
                    : l[0].equals("PRIVATE") ? "This relay does not allow public listing" : "Relay unavailable: " + l[0]);
            if (e != null) { ConsoleNative.sockClose(s, 0); failed.accept(e); return; }
            Found g = new Found();
            g.code = code;
            g.name = "the host's galaxy";
            g.hostName = "the host";
            done.accept(joinSocket(s, g, myName, password, token, species, nagAccessToken, nearFriend, allowNearbySpawns));
        });
    }`]],
  [G + 'RelayDirectory.java']: [[/static List<Entry> fetch\(\)[\s\S]*?(?=    static List<Entry> parse)/, `static void fetch(java.util.function.Consumer<List<Entry>> done, Runnable failed) {
        int req = ConsoleNative.httpGet(URL);
        if (req < 0) { failed.run(); return; }
        Net.when(() -> ConsoleNative.httpPollStatus(req) != 0, 30000, e -> {
            List<Entry> l = e == null && ConsoleNative.httpPollStatus(req) == 200 ? parse(ConsoleNative.httpPollBody(req)) : null;
            ConsoleNative.httpRelease(req);
            if (l == null) failed.run(); else done.accept(l);
        });
    }

`]],
  [G + 'VsGame.java']: [['new java.security.SecureRandom()', 'new java.util.Random()']],
  [G + 'ConsoleMain.java']: [
    [/while \(frame\(\)\) Net\.runJobs\(\);\n\s*instance\.shutdown\(\);\n\s*ConsoleNative\.platformShutdown\(\);/, 'ConsoleNative.loop(() -> { frame(); Net.runJobs(); BrowserSaves.tick(instance.sim); net.notaglitch.SolarSim.mods.BrowserMods.tick(instance.mods); });'],
    // mods don't name browsers yet: those made for iPhones (data and scripts, no Java) are the ones that run here
    ['new ConsoleModManager(slug, label,', 'new ConsoleModManager("ios", "the browser",'],
    ['Net.frames = ConsoleMain::frame;', '// no drawing while waiting: only the main loop may pause in a browser. //'],
    ['TitleGalaxy.reroll();', 'TitleGalaxy.fixedSeed = ConsoleNative.startSeed();\n        TitleGalaxy.reroll();'],
    ['MapLayer.direct = true;', 'MapLayer.direct = false;'], ['Globe.lean = true;', 'Globe.lean = false;'], // as on PC: pictures are quick here, shapes aren't
    ['ModPlatform.parse(slug)', 'ModPlatform.IOS'], // it has no browser yet; the iPhone's rules (no Java mods) are the same
    ['default: return "SolarSim Civ Console";', 'default: return "Browser";'],
    ['            this.sim.controls.base = Controls.TOUCH;\n            this.sim.controls.mode = Controls.TOUCH;',
     '            this.sim.controls.base = this.sim.controls.mode = ConsoleNative.touchDevice() ? Controls.TOUCH : Controls.KEYBOARD;']],
  [G + 'mods/ConsoleModManager.java']: [['        scanInstalled(false);\n    }\n\n    public void poll', '        BrowserMods.restore(modsDir);\n        scanInstalled(false);\n    }\n\n    public void poll'],
    ['before.file.delete(); // an older version of it', 'BrowserMods.drop(before.file); // an older version of it\n        BrowserMods.keep(out, bytes);'], ['return e.file.delete();', 'return BrowserMods.drop(e.file);']],
  [G + 'mods/ConsoleModsUi.java']: [['private String banner', 'String banner'], [/"Check again", 0xFF223552, d, \(\) -> \{[\s\S]*?\}\);/, '"From file", 0xFF223552, d, () -> net.notaglitch.SolarSim.ConsoleNative.fileOpen(false));'],
    ['or put .ssmod files in " + mgr.modsDir.getPath()', 'or From file for a .ssmod you have"']],
  [G + 'ModCache.java']: [['        files.put(id.toString(), f);', '        files.put(id.toString(), f);\n        ConsoleNative.filePut(f.getAbsolutePath(), data); // for the browser\'s players'], ['e.getValue().delete();', 'ConsoleNative.fileDrop(e.getValue().getAbsolutePath());\n            e.getValue().delete();']],
  [G + 'ConsolePads.java']: [['case EV_PAD_CONNECT: {', 'case 100: sim.controls.use(a); break; // what is being played with: 0 touch, 1 mouse and keys\n                case EV_PAD_CONNECT: {']],
  'android/graphics/Bitmap.java': [[/byte\[\] rgba = [\s\S]*?return new Bitmap\(ConsoleNative\.texCreateRgba\(w, h, rgba\), w, h\);/,
    'int[] px = colors != null && colors.length >= w * h ? colors : colors == null ? new int[w * h] : java.util.Arrays.copyOf(colors, w * h);\n        return new Bitmap(ConsoleNative.texCreateArgb(w, h, px), w, h);']],
  'android/graphics/Canvas.java': [['this.target = bitmap;', 'this.target = bitmap;\n        if (bitmap != null) ConsoleNative.texFresh(bitmap.handle);']],
};
let files = 0;
function walk(root, shared, dir = '') {
  for (const e of fs.readdirSync(path.join(root, dir), { withFileTypes: true })) {
    const rel = dir ? dir + '/' + e.name : e.name;
    if (e.isDirectory()) { walk(root, shared, rel); continue; }
    if (!e.name.endsWith('.java') || (shared && skip.has(e.name)) || mine.has(e.name)) continue;
    let s = fs.readFileSync(path.join(root, rel), 'utf8').replace(/\r\n/g, '\n');
    for (const [a, b] of patches[rel] || []) {
      const t = s.replace(a, typeof b === 'function' ? b : () => b);
      if (t === s) throw new Error(rel + ': not found: ' + a);
      s = a instanceof RegExp ? t : s.replaceAll(a, () => b);
    }
    // one thread only, and nothing but the main loop ever waits: locks would only make TeaVM's code slower
    s = s.replace(/\bsynchronized\s*(?=\()/g, 'if (null == ').replace(/if \(null ==\s*\(([^()]*(?:\([^()]*\))*[^()]*)\)\s*\{/g, '{').replace(/\bsynchronized\s+/g, '');
    if (s.includes('if (null == (')) throw new Error(rel + ': a lock was missed');
    // TeaVM's own two differ from Java's: galaxies would come out different from every other version's
    s = s.replace(/\bnew (java\.util\.)?Random\(/g, 'new net.notaglitch.SolarSim.JdkRandom(').replace(/\b(Math|StrictMath)\.IEEEremainder\(/g, 'net.notaglitch.SolarSim.JdkRandom.remainder(');
    s = s.replace(/(java\.util\.)?Collections\.synchronized(Map|List|Set)\(/g, '(');
    const to = path.join(out, rel); fs.mkdirSync(path.dirname(to), { recursive: true }); fs.writeFileSync(to, s); files++;
  }
}
walk('../app/src/main/java', true); walk('../console/core/src/main/java', false);
fs.writeFileSync(path.join(out, G, 'BuildConfig.java'), `package net.notaglitch.SolarSim;
public final class BuildConfig {
    public static final boolean DEBUG = false;
    public static final String APPLICATION_ID = "net.notaglitch.SolarSim", BUILD_TYPE = "release", VERSION_NAME = "${/versionName = "([^"]+)"/.exec(fs.readFileSync('../app/build.gradle.kts', 'utf8'))[1]}", DISCORD_APP_ID = "";
    public static final int VERSION_CODE = 1;
}
`);
if (parity) {
  const at = path.join(out, G), nt = '../console/nettest/parity/java/' + G + 'ParityRun.java', main = at + 'ConsoleMain.java', s = fs.readFileSync(main, 'utf8'), a = 'BrowserSaves.tick(instance.sim);'; if (!s.includes(a)) throw new Error('parity');
  fs.writeFileSync(at + 'ParityRun.java', fs.readFileSync(nt, 'utf8')); fs.writeFileSync(main, s.replace(a, a + ' if (!instance.mods.installedList().isEmpty() && instance.sim.civ == null) { System.out.println("missing " + instance.mods.activateForWorldSlot(7)); ParityRun.run(instance.sim); System.out.println("PARITY DONE"); }')); process.exit();
}
// what the page serves
fs.rmSync('web/assets', { recursive: true, force: true });
fs.cpSync('../app/src/main/assets', 'web/assets', { recursive: true });
const list = []; (function ls(d) { for (const e of fs.readdirSync('web/assets/' + d, { withFileTypes: true })) e.isDirectory() ? ls(d + e.name + '/') : list.push([d + e.name, fs.statSync('web/assets/' + d + e.name).size]); })('');
fs.writeFileSync('web/assets.json', JSON.stringify(Object.fromEntries(list)));
console.log(files + ' files, ' + list.length + ' assets');
