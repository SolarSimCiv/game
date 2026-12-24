package net.notaglitch.SolarSim;

import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.RectF;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Locale;

/**
 * Frame timing for the FPS counter, and a fixed, repeatable benchmark run for finding the hardware the game
 * needs for 30 and 60 FPS.
 *
 * The run builds its own galaxy (same seed, the settings a new galaxy starts with, every system revealed, computer
 * civilizations on) and plays seven scenes with a scripted camera: the home system at normal speed, the same system
 * at the fastest speed, the home system crowded with spacecraft, the tech tree, the main menu and the whole galaxy
 * map zooming in on home. The last scene plays that map again in a galaxy of the largest size a player can pick.
 * The crowded system and the largest galaxy are stress tests: shown, but left out of the overall result. It never
 * touches the player's saves: the save slot is cleared while it runs, so saveGame() does nothing, and the test
 * galaxies are dropped when it ends.
 *
 * Every frame records two times: the gap since the last frame started (what the player sees, capped by the screen's
 * refresh rate or the desktop's 16 ms timer) and the work, the time the game spent simulating and drawing that frame
 * (on desktop this is nearly all the cost; on Android the GPU then draws the recorded frame on its own thread, which
 * shows up in the gaps instead).
 */
final class Benchmark {
    /** what the platform knows about the device (model, CPU, memory); the default is what plain Java can tell */
    static java.util.function.Supplier<String> deviceInfo = Benchmark::javaDeviceInfo;
    /** where results go: the platform sets this (app files folder on Android, the game's folder on desktop) */
    static java.io.File outputDir;
    /** called with the report when a run finishes or is cancelled (desktop --benchmark uses it to write and exit) */
    static java.util.function.Consumer<Benchmark> onFinish;

    /** the site that collects results, and the page that shows one */
    static final String UPLOAD_URL = "https://solarsim.fun/api/benchmarks", PAGE_URL = "https://solarsim.fun/benchmark?b=";
    /** sends a run's {@link #uploadJson} and returns its ID on the site: tests swap in a fake one */
    static Uploader uploader = json -> post(UPLOAD_URL, json);
    /** optional non-blocking native upload hook used by console ports (avoids spawning Java threads) */
    static java.util.function.BiConsumer<String, java.util.function.Consumer<String>> asyncUpload;
    /** true on platforms without a web browser (Wii, PS Vita, tvOS): show a link to type on a phone instead of opening a browser */
    static boolean manualShareLink;

    interface Uploader {
        String send(String json) throws java.io.IOException;
    }

    /** the clock every timing reads: tests swap in a fake one */
    static java.util.function.LongSupplier clock = System::nanoTime;

    static long now() {
        return clock.getAsLong();
    }

    static final long SEED = 7919L * 4;
    static final int S_FAST = 1, S_FLEET = 2, S_TECH = 3, S_MENU = 4, S_GALAXY = 5, S_GALAXY_MAX = 6;
    /** spacecraft in the crowded scene */
    static final int FLEET = 120;
    /** points of each scene's graph, each a quarter of a second */
    static final int POINTS = 48;
    static final String[] SCENE_KEYS = {"home", "home-fast", "fleet", "tech", "menu", "galaxy-base", "galaxy"}; // their names on the site: "galaxy" has always been the largest one
    static final float WARMUP_S = 2.5f, SCENE_S = 12f;
    static final String[] SCENES = {"Home system, normal speed", "Home system, fastest speed",
            "Stress test, " + FLEET + " spacecraft", "Tech tree", "Main menu",
            "Galaxy map, " + SimView.DEFAULT_STARS + " stars", "Stress test, " + SimView.MAX_STARS + "-star galaxy"};

    /** far more crowded than a normal game: shown, but left out of the overall result */
    static boolean stress(int scene) {
        return scene == S_FLEET || scene == S_GALAXY_MAX;
    }

    // ---- the always-on meter behind the FPS counter ----
    static final int RING = 120;
    private final long[] ringGap = new long[RING], ringWork = new long[RING];
    private int ringN, ringAt;
    private long lastStart;

    /** called at the start and end of every onDraw */
    void frame(long start, long end) {
        long gap = lastStart == 0 ? 0 : start - lastStart;
        lastStart = start;
        if (gap > 0 && gap < 2_000_000_000L) {
            ringGap[ringAt] = gap;
            ringWork[ringAt] = end - start;
            ringAt = (ringAt + 1) % RING;
            if (ringN < RING) ringN++;
        }
        if (running && gap > 0) runFrame(gap, end - start);
    }

    /** frames per second and average work over the last ~2 seconds */
    String counterText() {
        if (ringN == 0) return "-- FPS";
        long gapSum = 0, workSum = 0;
        int n = 0;
        for (int i = 0; i < ringN && gapSum < 2_000_000_000L; i++) {
            int k = (ringAt - 1 - i + RING) % RING;
            gapSum += ringGap[k];
            workSum += ringWork[k];
            n++;
        }
        double fps = n * 1e9 / Math.max(1, gapSum);
        return String.format(Locale.US, "%.0f FPS · %.1f ms", fps, workSum / 1e6 / n);
    }

    // ---- the benchmark run ----
    boolean running, cancelled;
    int scene;
    long sceneStartNs;
    private final ArrayList<long[]> samples = new ArrayList<>(); // per scene: gap, work pairs packed in a growing array
    private long[] cur = new long[4096];
    private int curN;
    final ArrayList<String> lines = new ArrayList<>();
    String report, savedTo;
    /** send this run to the site when every scene finishes (runs started from Options) */
    boolean share;
    /** how the upload is going, for the results card; null when the run is not shared */
    String shareText;
    final SceneResult[] results = new SceneResult[SCENES.length];
    int screenW, screenH;
    double baseZoom, galMinZoom, homeGx, homeGy;

    static final class SceneResult {
        String name;
        int frames;
        double avgFps, lowFps, avgWorkMs, p99WorkMs, maxFpsFromWork;
        String verdict;
        /** through the scene, per point: frames per second, and the rate of the slowest frame in it */
        double[] fps, slowest;
    }

    /** a run started by the player: its result goes to solarsim.fun and opens there. Returns false if it cannot run now */
    boolean startShared(SimView v) {
        if (!start(v)) return false;
        share = true;
        return true;
    }

    /** start a run on sim. Returns false (with a toast) if it cannot run now */
    boolean start(SimView v) {
        if (v.hasLiveCoop()) {
            v.toast("Leave co-op before running the benchmark");
            return false;
        }
        // only offered from the title screen's Options, where the last game has already been saved
        v.leaveCoop();
        screenW = v.getWidth();
        screenH = v.getHeight();
        v.currentSlot = -1; // from here on saveGame() writes nothing
        v.multiplayerGuest = false;
        v.paused = false;
        build(v, SimView.DEFAULT_STARS);
        v.toastText.clear();
        running = true;
        cancelled = share = false;
        report = savedTo = shareText = device = null;
        Arrays.fill(results, null);
        beginScene(v, 0);
        return true;
    }

    /** a new test galaxy with this many stars, its civilization and its home system */
    private void build(SimView v, int stars) {
        Galaxy g = new Galaxy("Benchmark", SEED, 0, stars, SimView.U_GEN_SHAPE_NEXT,
                Galaxy.lanesArg(1, Galaxy.HAZ_STEPS[3]));
        v.galaxy = g;
        v.galTime = 0.0d;
        v.seedDice();
        v.rogues.clear();
        v.laneSys = null;
        v.orbitRate = SimView.PHYS_MUL;
        v.lifeOnly = false;
        v.guide = new Guide();
        Galaxy.StarSys home = v.homeSystem();
        Galaxy.Planet hp = CivView.ensureHome(home, null, Civ.SP_TERRESTRIAL);
        v.civ = Civ.found(home.index, home.name, hp != null ? hp.name : home.name, hp != null ? hp.type : 10, Civ.SP_TERRESTRIAL);
        v.civ.fog = false;
        v.civ.tutStep = -1; // no tutorial card over the scene
        v.civ.seen.add(home.index);
        v.civView.civ = v.civ;
        v.civView.wonShown = true;
        v.civView.overlay = 0;
        v.loadSystem(home);
        v.screen = 0;
        v.galaxyOpen = false;
        v.menuOpen = v.helpOpen = false;
        Body hb = v.civView.find(v.civ.homeBody);
        v.selected = null;
        baseZoom = hb == null ? v.zoom : SimView.clamp((0.42d * Math.min(screenW, screenH)) / Math.max(2.5d, v.civView.focusRadius(hb)), 0.02d, 300.0d);
        v.zoom = baseZoom;
        galMinZoom = (0.46f * Math.min(screenW, screenH)) / (1000.0d * g.scale);
        v.updGalRot();
        homeGx = v.rX(home.x, home.y);
        homeGy = v.rY(home.x, home.y);
    }

    private void beginScene(SimView v, int s) {
        scene = s;
        if (s == S_GALAXY_MAX) build(v, SimView.MAX_STARS);
        sceneStartNs = now(); // after building, which takes a while on slow devices and is not part of the scene
        curN = 0;
        // the camera follows the homeworld without selecting it, so no planet card covers the view
        v.selected = null;
        v.followTarget = v.civView.find(v.civ.homeBody);
        if (s != S_FLEET) clearFleet(v);
        v.civView.overlay = CivView.O_NONE;
        v.screen = s == S_MENU ? 1 : 0;
        if (s != S_GALAXY && s != S_GALAXY_MAX) {
            v.galaxyOpen = false;
            v.follow = v.followTarget != null;
            v.speedIdx = s == S_FAST ? SimView.CIV_SPEEDS.length - 1 : SimView.CIV_SPEED_DEFAULT;
            v.zoom = baseZoom;
            if (s == S_FLEET) addFleet(v);
            if (s == S_TECH) {
                // a mid-game tree: the first half of the ages researched and lit
                for (Civ.Tech tech : Civ.TECHS) if (tech.tier <= Civ.MAX_TIER / 2 && (tech.only < 0 || tech.only == v.civ.species)) v.civ.tech[tech.id] = true;
                v.civView.researchMap = true;
                v.civView.techTree.reset();
                v.civView.overlay = CivView.O_RESEARCH;
            }
        } else {
            v.openGalaxy();
            v.gSel = null;
            v.gzoom = galMinZoom;
            v.gcx = v.gcy = 0;
            v.speedIdx = SimView.CIV_SPEED_DEFAULT;
        }
    }

    private final ArrayList<Civ.CraftRec> fleet = new ArrayList<>();
    /** satellites and stations: not the builds that change the star or the system */
    private static final int[] FLEET_KINDS = {Civ.K_STATION, Civ.K_SURVEY, Civ.K_LAB, Civ.K_RELAY, Civ.K_HARVEST, Civ.K_SPECTRAL,
            Civ.K_IMAGER, Civ.K_RINGSURV, Civ.K_RADAR, Civ.K_DEFENSE};

    /** the same random mix every run: most orbit the planets and moons, every fourth one the star */
    private void addFleet(SimView v) {
        java.util.Random rnd = new java.util.Random(SEED);
        v.civView.computeHill();
        Body star = v.anchorBody();
        ArrayList<Body> worlds = new ArrayList<>();
        for (Body b : v.bodies) if (b != star && b.craft == 0 && b.alive && roomAround(v, b)) worlds.add(b);
        for (int i = 0; i < FLEET; i++) {
            Body host = i % 4 == 0 || worlds.isEmpty() ? star : worlds.get(rnd.nextInt(worlds.size()));
            double hill = v.civView.hill.get(host), dist;
            if (host == star) dist = v.currentSystem.outerOrbit() * (0.15 + 0.95 * rnd.nextDouble());
            else dist = host.r * 1.6 + rnd.nextDouble() * (Math.min(0.4 * hill, host.r * 9) - host.r * 1.6);
            double ang = rnd.nextDouble() * Math.PI * 2, speed = SimView.circularSpeed(host.m, dist);
            Civ.CraftRec k = new Civ.CraftRec();
            k.sys = v.currentSystem.index;
            k.kind = FLEET_KINDS[rnd.nextInt(FLEET_KINDS.length)];
            k.name = "Craft " + (i + 1);
            k.ref = host.name;
            k.orbit = host != star;
            if (k.orbit) k.host = host.name;
            k.rx = Math.cos(ang) * dist;
            k.ry = Math.sin(ang) * dist;
            k.rvx = -Math.sin(ang) * speed;
            k.rvy = Math.cos(ang) * speed;
            v.civ.crafts.add(k);
            v.civView.spawnLive(k);
            fleet.add(k);
        }
    }

    private static boolean roomAround(SimView v, Body b) {
        Double hill = v.civView.hill.get(b);
        return hill != null && 0.4 * hill > b.r * 2;
    }

    private void clearFleet(SimView v) {
        for (Civ.CraftRec k : fleet) {
            v.civView.despawnLive(k, true);
            v.civ.crafts.remove(k);
        }
        fleet.clear();
    }

    /** the scripted camera, run before each benchmark frame is simulated */
    void drive(SimView v) {
        if (!running) return;
        double t = (now() - sceneStartNs) / 1e9;
        v.paused = false;
        v.toastText.clear();
        if (scene == S_TECH) { // in from the whole tree along one arm, and back out
            v.civView.techTree.fly((float) (0.5 - 0.5 * Math.cos(t * 2 * Math.PI / 8.0)));
        } else if (scene != S_GALAXY && scene != S_GALAXY_MAX) {
            // breathe out to the whole system and back in to the homeworld
            v.zoom = baseZoom * Math.pow(0.12, 0.5 - 0.5 * Math.cos(t * 2 * Math.PI / 8.0));
        } else {
            double k = Math.min(1, Math.max(0, (t - 1.0) / (WARMUP_S + SCENE_S - 2.0)));
            double e = k * k * (3 - 2 * k);
            v.gzoom = galMinZoom * Math.pow(8.0, e);
            v.gcx = homeGx * e;
            v.gcy = homeGy * e;
            v.gSel = null;
        }
    }

    private void runFrame(long gap, long work) {
        double t = (now() - sceneStartNs) / 1e9;
        if (t < WARMUP_S) return; // let caches, JIT and the first galaxy paint settle
        if (curN + 2 > cur.length) cur = Arrays.copyOf(cur, cur.length * 2);
        cur[curN++] = gap;
        cur[curN++] = work;
        if (t >= WARMUP_S + SCENE_S) pendingAdvance = true;
    }

    boolean pendingAdvance;

    /** called once per frame after drawing: moves on to the next scene, or finishes */
    void after(SimView v) {
        if (!running || !pendingAdvance) return;
        pendingAdvance = false;
        results[scene] = summarize(SCENES[scene], Arrays.copyOf(cur, curN));
        if (scene + 1 < SCENES.length) beginScene(v, scene + 1);
        else finish(v);
    }

    void cancel(SimView v) {
        if (!running) return;
        cancelled = true;
        finish(v);
    }

    private void finish(SimView v) {
        running = false;
        report = buildReport();
        savedTo = save(report);
        fleet.clear();
        v.civView.overlay = CivView.O_NONE;
        // drop the test galaxy, as starting the sandbox does: nothing of it may reach a save slot
        v.guide = new Guide();
        v.currentSlot = -1;
        v.civ = null;
        v.civView.civ = null;
        v.galaxy = null;
        v.currentSystem = null;
        v.gSel = null;
        v.galaxyOpen = false;
        v.selected = null;
        v.follow = false;
        v.preset = 0;
        v.loadPreset(0);
        v.speedIdx = 6;
        v.toastText.clear();
        v.screen = 4; // back to Options, where the run was started, with the results on top
        v.listScroll = 0;
        if (share && !cancelled) upload(v);
        if (onFinish != null) onFinish.accept(this);
    }

    // ---- sharing ----

    /** send the results in the background, then open their page. The local report stays whatever happens */
    private void upload(SimView v) {
        final String run = report, json = uploadJson();
        final Uploader to = uploader;
        shareText = "Sending anonymous results to solarsim.fun…";
        java.util.function.Consumer<String> finishUpload = id -> v.post(() -> {
            if (running || report != null && report != run) return; // another run has started since
            final String url = id == null ? null : PAGE_URL + id;
            if (isPageUrl(url)) {
                String shortUrl = url.substring("https://".length());
                shareText = manualShareLink ? "Open on phone: " + shortUrl : "Results: " + shortUrl;
                // only while the player is still where the run ended, so the browser never covers a game they started
                if (!manualShareLink && v.screen == 4 && v.host != null) v.host.openUrl(url);
            } else {
                shareText = "Could not send the results to solarsim.fun";
            }
            v.invalidate();
        });
        if (asyncUpload != null) {
            asyncUpload.accept(json, finishUpload);
            return;
        }
        Thread t = new Thread(() -> {
            String id = null;
            try {
                id = to.send(json);
            } catch (java.io.IOException | RuntimeException ignored) { }
            finishUpload.accept(id);
        }, "benchmark-upload");
        t.setDaemon(true);
        t.start();
    }

    /** true for the address of one result on the site, and nothing else */
    static boolean isPageUrl(String url) {
        if (url == null || !url.startsWith(PAGE_URL)) return false;
        String id = url.substring(PAGE_URL.length());
        if (id.length() != 12) return false;
        for (int i = 0; i < id.length(); i++) {
            char ch = id.charAt(i);
            if (!((ch >= 'a' && ch <= 'z') || (ch >= '2' && ch <= '9'))) return false;
        }
        return true;
    }

    /** everything that is sent: the version, the screen, the hardware lines of the report and the results */
    String uploadJson() {
        try {
            org.json.JSONObject o = new org.json.JSONObject(), specs = new org.json.JSONObject();
            o.put("version", BuildConfig.VERSION_NAME.replace("Alpha ", "")); // Android's name has it, the site wants the number alone
            o.put("platform", System.getProperty("java.vm.name", "").contains("Dalvik") ? "android" : "desktop");
            o.put("width", screenW);
            o.put("height", screenH);
            // TeaVM-C cannot safely compile the regex \R; split lines without regex.
            String info = deviceText();
            int lineStart = 0;
            while (lineStart < info.length()) {
                int lineEnd = info.indexOf('\n', lineStart);
                if (lineEnd < 0) lineEnd = info.length();
                String line = info.substring(lineStart, lineEnd).trim();
                int colon = line.indexOf(": ");
                if (colon > 0) specs.put(line.substring(0, colon), line.substring(colon + 2).trim());
                lineStart = lineEnd + 1;
            }
            o.put("specs", specs);
            org.json.JSONArray scenes = new org.json.JSONArray();
            for (int i = 0; i < results.length; i++) {
                SceneResult r = results[i];
                org.json.JSONObject s = new org.json.JSONObject();
                s.put("scene", SCENE_KEYS[i]);
                s.put("frames", r.frames);
                s.put("avgFps", r.avgFps);
                s.put("lowFps", r.lowFps);
                s.put("avgWorkMs", r.avgWorkMs);
                s.put("p99WorkMs", r.p99WorkMs);
                s.put("fps", rounded(r.fps));
                s.put("slowest", rounded(r.slowest));
                scenes.put(s);
            }
            o.put("scenes", scenes);
            return o.toString();
        } catch (org.json.JSONException e) {
            throw new IllegalStateException(e);
        }
    }

    static String post(String to, String json) throws java.io.IOException {
        java.net.HttpURLConnection c = (java.net.HttpURLConnection) new java.net.URL(to).openConnection();
        try {
            c.setConnectTimeout(8000);
            c.setReadTimeout(10000);
            c.setInstanceFollowRedirects(false);
            c.setRequestMethod("POST");
            c.setRequestProperty("Content-Type", "application/json; charset=utf-8");
            c.setRequestProperty("Accept", "application/json");
            c.setRequestProperty("User-Agent", "SolarSimCiv-Benchmark"); // the default names the system and its build
            c.setDoOutput(true);
            try (java.io.OutputStream out = c.getOutputStream()) {
                out.write(json.getBytes(java.nio.charset.StandardCharsets.UTF_8));
            }
            if (c.getResponseCode() != 201) throw new java.io.IOException("HTTP " + c.getResponseCode());
            try (java.io.InputStream in = c.getInputStream()) {
                byte[] buf = new byte[4096];
                int n = 0, got;
                while (n < buf.length && (got = in.read(buf, n, buf.length - n)) > 0) n += got;
                return new org.json.JSONObject(new String(buf, 0, n, java.nio.charset.StandardCharsets.UTF_8)).getString("id");
            } catch (org.json.JSONException e) {
                throw new java.io.IOException(e);
            }
        } finally {
            c.disconnect();
        }
    }

    static SceneResult summarize(String name, long[] packed) {
        SceneResult r = new SceneResult();
        r.name = name;
        int n = packed.length / 2;
        r.frames = n;
        if (n == 0) {
            r.verdict = "no frames";
            return r;
        }
        long[] gaps = new long[n], works = new long[n];
        long gapSum = 0, workSum = 0;
        for (int i = 0; i < n; i++) {
            gaps[i] = packed[2 * i];
            works[i] = packed[2 * i + 1];
            gapSum += gaps[i];
            workSum += works[i];
        }
        graph(r, gaps, (long) (SCENE_S * 1e9) / POINTS);
        Arrays.sort(gaps);
        Arrays.sort(works);
        r.avgFps = n * 1e9 / gapSum;
        long p99gap = gaps[Math.min(n - 1, (int) Math.floor(n * 0.99))];
        r.lowFps = 1e9 / p99gap;
        r.avgWorkMs = workSum / 1e6 / n;
        r.p99WorkMs = works[Math.min(n - 1, (int) Math.floor(n * 0.99))] / 1e6;
        r.maxFpsFromWork = 1000.0 / Math.max(0.01, r.avgWorkMs);
        r.verdict = verdict(r.avgFps, r.lowFps);
        return r;
    }

    /** spread the frames over the graph's points: a frame longer than a point counts in every point it covers */
    static void graph(SceneResult r, long[] gaps, long step) {
        r.fps = new double[POINTS];
        r.slowest = new double[POINTS];
        Arrays.fill(r.slowest, Double.MAX_VALUE);
        long at = 0;
        for (long gap : gaps) {
            long end = at + gap;
            for (int i = (int) (at / step); i < POINTS && i * step < end; i++) {
                r.fps[i] += (Math.min(end, (i + 1) * step) - Math.max(at, i * step)) / (double) gap;
                r.slowest[i] = Math.min(r.slowest[i], 1e9 / gap);
            }
            at = end;
        }
        for (int i = 0; i < POINTS; i++) {
            double ns = Math.min(step, at - i * step); // the last point may be cut short
            if (ns <= 0) { // frames ended before this point: carry the last rate on
                r.fps[i] = i == 0 ? 0 : r.fps[i - 1];
                r.slowest[i] = i == 0 ? 0 : r.slowest[i - 1];
            } else r.fps[i] = r.fps[i] * 1e9 / ns;
        }
    }

    private static org.json.JSONArray rounded(double[] a) throws org.json.JSONException {
        org.json.JSONArray out = new org.json.JSONArray();
        for (double d : a) out.put(Math.round(d * 10) / 10.0);
        return out;
    }

    /** a scene holds a rate when its average is near it and its slowest 1% of frames do not fall far below */
    static String verdict(double avg, double low) {
        if (avg >= 55 && low >= 45) return "60 FPS";
        if (avg >= 28 && low >= 22) return "30 FPS";
        return "below 30 FPS";
    }

    /** what the game holds in every scene but the stress tests, which are far more crowded than a normal game */
    String overall() {
        String worst = "60 FPS";
        for (SceneResult r : results) if (r == null) return cancelled ? "cancelled" : "incomplete";
        for (int i = 0; i < results.length; i++) {
            if (stress(i)) continue;
            SceneResult r = results[i];
            if (r.verdict.startsWith("below")) return "below 30 FPS";
            if (r.verdict.equals("30 FPS")) worst = "30 FPS";
        }
        return worst;
    }

    String buildReport() {
        StringBuilder sb = new StringBuilder();
        sb.append("SolarSim Civ benchmark\n");
        sb.append("Version: ").append(BuildConfig.VERSION_NAME).append('\n');
        sb.append("Date: ").append(new java.text.SimpleDateFormat("yyyy-MM-dd HH:mm", Locale.US).format(new java.util.Date())).append('\n');
        sb.append("Screen: ").append(screenW).append('x').append(screenH).append('\n');
        sb.append(deviceText()).append('\n');
        sb.append("Galaxy: seed ").append(SEED).append(", ").append(SimView.DEFAULT_STARS).append(" stars (").append(SimView.MAX_STARS).append(" in the galaxy stress test), all revealed, computer civilizations on\n\n");
        for (SceneResult r : results) {
            if (r == null) continue;
            sb.append(String.format(Locale.US, "%s: %s%n  average %.1f FPS, 1%% low %.1f FPS, %d frames%n  work per frame %.2f ms average, %.2f ms 99th percentile (about %.0f FPS uncapped)%n",
                    r.name, r.verdict, r.avgFps, r.lowFps, r.frames, r.avgWorkMs, r.p99WorkMs, r.maxFpsFromWork));
        }
        sb.append("\nResult: ").append(overall()).append('\n');
        if (cancelled) sb.append("(cancelled before every scene finished)\n");
        return sb.toString();
    }

    private String device;

    /** the platform's hardware lines, read once per run */
    private String deviceText() {
        if (device == null) {
            try {
                device = deviceInfo.get().trim();
            } catch (RuntimeException e) {
                device = javaDeviceInfo();
            }
        }
        return device;
    }

    private static String save(String report) {
        java.io.File dir = outputDir;
        if (dir == null) return null;
        try {
            dir.mkdirs();
            String stamp = new java.text.SimpleDateFormat("yyyyMMdd-HHmmss", Locale.US).format(new java.util.Date());
            java.io.File f = new java.io.File(dir, "benchmark-" + stamp + ".txt");
            try (java.io.FileOutputStream out = new java.io.FileOutputStream(f)) {
                out.write(report.getBytes(java.nio.charset.StandardCharsets.UTF_8));
            }
            return f.getAbsolutePath();
        } catch (Exception e) {
            return null;
        }
    }

    static String javaDeviceInfo() {
        Runtime rt = Runtime.getRuntime();
        return String.format(Locale.US, "System: %s %s (%s)%nCPU cores: %d%nJava: %s, max heap %d MB",
                System.getProperty("os.name", "?"), System.getProperty("os.version", ""), System.getProperty("os.arch", "?"),
                rt.availableProcessors(), System.getProperty("java.version", "?"), rt.maxMemory() / (1024 * 1024));
    }

    // ---- drawing: the banner while it runs, the results card after ----

    /** true while the results card is up; any tap closes it */
    boolean showingResults() {
        return !running && report != null;
    }

    void dismiss() {
        report = null;
    }

    void draw(SimView v, Canvas c) {
        if (running) drawBanner(v, c);
        else if (report != null) drawResults(v, c);
    }

    private void drawBanner(SimView v, Canvas c) {
        float dp = v.dp, w = v.getWidth();
        double t = (now() - sceneStartNs) / 1e9;
        String phase = t < WARMUP_S ? "warming up" : String.format(Locale.US, "%.0f s left", Math.max(0, WARMUP_S + SCENE_S - t));
        String line1 = "Benchmark " + (scene + 1) + "/" + SCENES.length + ": " + SCENES[scene];
        String line2 = phase + " · " + counterText() + " · tap or Back to cancel";
        Paint p = v.text;
        p.setTextAlign(Paint.Align.CENTER);
        float h = 54 * dp, top = 10 * dp;
        RectF r = new RectF(w / 2 - Math.min(w - 16 * dp, 420 * dp) / 2, top, w / 2 + Math.min(w - 16 * dp, 420 * dp) / 2, top + h);
        v.paint.setStyle(Paint.Style.FILL);
        v.paint.setColor(0xE0101828);
        c.drawRoundRect(r, 12 * dp, 12 * dp, v.paint);
        p.setColor(0xFFFFFFFF);
        p.setTextSize(15 * dp);
        c.drawText(line1, w / 2, top + 22 * dp, p);
        p.setColor(0xFFB8C4D8);
        p.setTextSize(12.5f * dp);
        c.drawText(line2, w / 2, top + 42 * dp, p);
        p.setTextAlign(Paint.Align.LEFT);
    }

    private void drawResults(SimView v, Canvas c) {
        float dp = v.dp, w = v.getWidth(), hgt = v.getHeight();
        ArrayList<String[]> rows = new ArrayList<>(); // text, style: h = heading, b = body, s = small
        rows.add(new String[]{cancelled ? "Benchmark cancelled" : "Benchmark: " + overall(), "h"});
        for (SceneResult r : results) {
            if (r == null) continue;
            rows.add(new String[]{r.name + ": " + r.verdict, "b"});
            rows.add(new String[]{String.format(Locale.US, "%.0f FPS average · %.0f FPS 1%% low · %.1f ms work", r.avgFps, r.lowFps, r.avgWorkMs), "s"});
        }
        if (shareText != null) rows.add(new String[]{shareText, "s"});
        rows.add(new String[]{savedTo != null ? "Saved to " + savedTo : "Could not save the report", "s"});
        rows.add(new String[]{"Tap to close", "s"});
        float cardW = Math.min(w - 24 * dp, 460 * dp), pad = 18 * dp, maxText = cardW - pad * 2;
        Paint p = v.text;
        p.setTextAlign(Paint.Align.LEFT);
        ArrayList<Object[]> out = new ArrayList<>(); // wrapped line, size, colour, step
        for (String[] row : rows) {
            float size = row[1].equals("h") ? 19 * dp : row[1].equals("b") ? 15 * dp : 12.5f * dp;
            int colour = row[1].equals("s") ? 0xFFAEBBD0 : 0xFFFFFFFF;
            p.setTextSize(size);
            StringBuilder line = new StringBuilder();
            ArrayList<String> words = new ArrayList<>();
            for (String word : row[0].split(" ")) { // a path has no spaces: split it where it must break
                while (word.length() > 1 && p.measureText(word) > maxText) {
                    int cut = word.length() - 1;
                    while (cut > 1 && p.measureText(word.substring(0, cut)) > maxText) cut--;
                    words.add(word.substring(0, cut));
                    word = word.substring(cut);
                }
                words.add(word);
            }
            for (String word : words) {
                String next = line.length() == 0 ? word : line + " " + word;
                if (line.length() > 0 && p.measureText(next) > maxText) {
                    out.add(new Object[]{line.toString(), size, colour, size * 1.35f});
                    line.setLength(0);
                    line.append(word);
                } else {
                    line.setLength(0);
                    line.append(next);
                }
            }
            out.add(new Object[]{line.toString(), size, colour, size * 1.35f + (row[1].equals("s") ? 6 * dp : 3 * dp)});
        }
        float hTot = pad * 2;
        for (Object[] o : out) hTot += (Float) o[3];
        RectF r = new RectF((w - cardW) / 2, (hgt - hTot) / 2, (w + cardW) / 2, (hgt + hTot) / 2);
        v.paint.setStyle(Paint.Style.FILL);
        v.paint.setColor(0x99000000);
        c.drawRect(0, 0, w, hgt, v.paint);
        v.paint.setColor(0xF2142034);
        c.drawRoundRect(r, 16 * dp, 16 * dp, v.paint);
        float y = r.top + pad;
        for (Object[] o : out) {
            p.setTextSize((Float) o[1]);
            p.setColor((Integer) o[2]);
            c.drawText((String) o[0], r.left + pad, y + (Float) o[1], p);
            y += (Float) o[3];
        }
    }

    /** the FPS counter: a small label in the bottom-right corner */
    void drawCounter(SimView v, Canvas c) {
        float dp = v.dp;
        Paint p = v.text;
        p.setTextSize(12 * dp);
        p.setTextAlign(Paint.Align.RIGHT);
        String s = counterText();
        float tw = p.measureText(s), x = v.getWidth() - 10 * dp, y = v.getHeight() - 12 * dp;
        v.paint.setStyle(Paint.Style.FILL);
        v.paint.setColor(0xB0000000);
        c.drawRoundRect(new RectF(x - tw - 8 * dp, y - 15 * dp, x + 6 * dp, y + 5 * dp), 6 * dp, 6 * dp, v.paint);
        p.setColor(0xFFE8F0FF);
        c.drawText(s, x, y, p);
        p.setTextAlign(Paint.Align.LEFT);
    }
}
