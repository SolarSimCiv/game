package net.notaglitch.SolarSim;

import static org.junit.Assert.*;

import android.graphics.RectF;
import android.view.KeyEvent;
import android.view.MotionEvent;
import java.awt.image.BufferedImage;
import java.io.ByteArrayOutputStream;
import java.io.File;
import java.nio.charset.StandardCharsets;
import java.nio.file.*;
import java.util.List;
import java.util.Optional;
import java.util.zip.*;
import net.notaglitch.SolarSim.mods.*;
import org.junit.*;

/** A real Java mod's screens, dialogs, menu buttons, theme, words and input actions, through the sandbox and the game's own input. */
public class ModScreensTest {
    private static final int W = 1280, H = 720;
    private static final String MOD = """
            package com.test.scr;
            import java.util.*;
            import net.notaglitch.solarsim.api.*;
            import net.notaglitch.solarsim.api.client.*;
            import net.notaglitch.solarsim.api.event.ClientEvents;
            public class ScrMod implements SolarSimMod {
                ModUi ui; ModTexts t; ClientHandle client; final Map<String, Object> log = new TreeMap<>();
                boolean on, broken, veto, eat; float speed = 3; String name = "Nova"; int presses, backs;
                static ModId id(String p) { return ModId.of("scrmod:" + p); }
                void count(String k) { log.merge(k, 1, (a, b) -> (Integer) a + (Integer) b); }
                final CustomScreen lab = new CustomScreen() {
                    public ModId id() { return ScrMod.id("lab"); }
                    public String title() { return t.get("lab.title"); }
                    public void onOpen() { count("open"); }
                    public void onClose() { count("close"); }
                    public boolean onBack() { if (backs > 0) { backs--; count("back"); return true; } return false; }
                    public void renderBackground(ModCanvas c, float l, float y, float w, float h, float d) {
                        c.save(); c.translate(3, 3); c.save(); // left open on purpose
                        c.drawCircle(w * 0.8f, h * 0.5f, 200 * d, 0xFF10204A, true, 0);
                    }
                    public void build(UiLayout u) {
                        if (broken) throw new IllegalStateException("broken");
                        log.put("wide", !u.compact());
                        u.heading(t.get("lab.head", name, 7));
                        u.text("A long line of text that a phone held upright can't show in one go, so the game wraps it over as many lines as it takes to be read, whatever the width of the screen is.");
                        u.columns(200, List.of(
                            c -> c.card(k -> { k.caption("Left card"); k.progress("Charge", 0.4f); }),
                            c -> c.card(k -> { k.caption("Right card"); k.image(ScrMod.id("logo.png"), 40, "Logo"); })));
                        u.button("go", "Fire", UiLayout.ButtonStyle.PRIMARY.withSubtitle("Uses 5 energy"), () -> presses++);
                        u.toggle("tog", "Auto fire", on, v -> on = v);
                        u.slider("spd", "Speed", speed, 0, 10, 1, v -> speed = v);
                        u.textField("nam", "Name", name, v -> name = v);
                        u.button("dlg", "Ask", () -> ui.showDialog(ModDialog.confirm(ScrMod.id("ask"), "Really?", "This can't be undone.", "Do it", () -> count("yes"), "Cancel")));
                        u.button("off", "Unavailable", UiLayout.ButtonStyle.DISABLED, () -> count("disabled"));
                        u.canvas("art", 60, "A chart", (c, x, y, w, h, d) -> { c.save(); c.drawRect(x - 900, y, x + w + 900, y + h, 0xFF46E08A, true, 0); }, () -> count("art"));
                        for (int i = 0; i < 12; i++) { int n = i; u.button("row" + i, "Row " + i, () -> log.put("row", n)); }
                    }
                };
                final CustomScreen home = new CustomScreen() {
                    public ModId id() { return ScrMod.id("home"); }
                    public String title() { return "Replaced"; }
                    public Transition transition() { return Transition.SLIDE; }
                    public void onOpen() { count("homeOpen"); }
                    public void onClose() { count("homeClose"); }
                    public void build(UiLayout u) {
                        if (broken) throw new IllegalStateException("broken");
                        u.button("opt", "Settings", () -> log.put("pressed", ui.pressMenuItem(GameMenuItem.TITLE_OPTIONS)));
                        u.button("lab", "Lab", () -> ui.openScreen(lab));
                    }
                };
                static boolean refused(Runnable r) { try { r.run(); return false; } catch (IllegalArgumentException e) { return true; } }
                @Override public void onLoad(ModContext ctx) {
                    client = ctx.client().orElseThrow(); ui = client.ui(); t = client.texts();
                    log.put("text", t.get("greet", "A{1}", "B") + "|" + t.get("no.such") + "|" + t.has("greet"));
                    log.put("refused", refused(() -> ui.hideMenuItem(GameMenuItem.TITLE_MODS)) && refused(() -> ui.replaceScreen(GameScreen.GAME, lab))
                        && refused(() -> ui.addMenuButton(new ModMenuButton(ModId.of("other:x"), GameScreen.TITLE, "x", "", () -> {})))
                        && refused(() -> new ModTheme(ScrMod.id("bad"), 0xFF000000, 0xFF000000, 0, 0xFF333333, 0xFFFFFFFF, 0xFFFFFFFF, 0xFF000000)));
                    for (GameScreen s : List.of(GameScreen.TITLE, GameScreen.PAUSE, GameScreen.OPTIONS, GameScreen.GAME))
                        ui.addMenuButton(new ModMenuButton(ScrMod.id("b_" + s.name().toLowerCase()), s, "Lab " + s.name().charAt(0), "From a mod", () -> ui.openScreen(lab)));
                    ui.registerInput(new ModInputAction(ScrMod.id("ping"), "Ping", ModInputAction.Scope.BOTH, ModKeys.function(9), ModInputAction.PadButton.P1, true, () -> count("down"), () -> count("up")));
                    ui.registerInput(new ModInputAction(ScrMod.id("clash"), "Clash", ModInputAction.Scope.MAPS, ModKeys.SPACE, null, false, () -> count("clash"), null));
                    ctx.events().subscribe(ClientEvents.ScreenOpeningEvent.class, e -> { log.put("opening", e.from + ">" + e.to); if (veto) e.cancel(); });
                    ctx.events().subscribe(ClientEvents.InputKeyEvent.class, e -> { if (eat) e.cancel(); });
                    ctx.commands().register("r", "Report", c -> c.reply(log + " presses=" + presses + " on=" + on + " speed=" + speed + " name=" + name + " at=" + ui.currentGameScreen()
                        + " rm=" + client.accessibility().reduceMotion() + " sneaky=" + ui.pressMenuItem(GameMenuItem.TITLE_OPTIONS)));
                    ctx.commands().register("open", "", c -> ui.openScreen(lab));
                    ctx.commands().register("replace", "", c -> { ui.replaceScreen(GameScreen.TITLE, home); ui.replaceScreen(GameScreen.RESEARCH, lab); });
                    ctx.commands().register("hide", "", c -> { ui.hideMenuItem(GameMenuItem.TITLE_MULTIPLAYER); ui.hideMenuItem(GameMenuItem.TAB_SUPPLY); ui.hideMenuItem(GameMenuItem.PAUSE_GALAXY); });
                    ctx.commands().register("theme", "", c -> ui.setTheme(new ModTheme(ScrMod.id("t"), 0xFF102018, 0xFF183028, 0xFF4A8068, 0xFFFFFFFF, 0xFFC8E0D4, 0xFF6EF0B0, 0xFF06140E)));
                    ctx.commands().register("brk", "", c -> broken = !broken);
                    ctx.commands().register("veto", "", c -> veto = !veto);
                    ctx.commands().register("eat", "", c -> eat = !eat);
                    ctx.commands().register("backs", "", c -> backs = 1);
                    ctx.commands().register("go", "", c -> log.put("went", ui.openGameScreen(GameScreen.TITLE) + "," + ui.openGameScreen(GameScreen.EMPIRE)));
                }
            }
            """;

    private ModManager old, mm;
    private SimView v;
    private java.util.Locale locale;
    private BufferedImage img = new BufferedImage(W, H, BufferedImage.TYPE_INT_ARGB);

    @Before public void setUp() throws Exception {
        locale = java.util.Locale.getDefault();
        java.util.Locale.setDefault(java.util.Locale.GERMANY);
        Path dir = Files.createTempDirectory("mod-scr"), src = Files.createDirectories(dir.resolve("src/com/test/scr")).resolve("ScrMod.java"), out = Files.createDirectories(dir.resolve("out"));
        Files.writeString(src, MOD);
        assertEquals(0, javax.tools.ToolProvider.getSystemJavaCompiler().run(null, null, null, "--release", "17",
                "-cp", System.getProperty("java.class.path"), "-d", out.toString(), src.toString()));
        Path dev = Files.createDirectories(dir.resolve("dev"));
        try (var zip = new ZipOutputStream(Files.newOutputStream(dev.resolve("scrmod.ssmod"))); var files = Files.walk(out)) {
            put(zip, "mod.json", ("{\"id\":\"scrmod\",\"name\":\"Scr\",\"version\":\"1.0.0\",\"apiVersion\":\"0.1.0\",\"side\":\"client\",\"entrypoint\":\"com.test.scr.ScrMod\","
                    + "\"packages\":[\"com.test.scr\"],\"platforms\":[\"desktop\"]}").getBytes(StandardCharsets.UTF_8));
            put(zip, "assets/lang/en_us.json", "{\"lab.title\":\"Laboratory\",\"lab.head\":\"Welcome {0}, level {1}\",\"greet\":\"Hello {0} {1}\"}".getBytes(StandardCharsets.UTF_8));
            put(zip, "assets/lang/de.json", "{\"lab.title\":\"Labor\",\"greet\":\"Hallo {0} {1}\"}".getBytes(StandardCharsets.UTF_8));
            var logo = new BufferedImage(64, 32, BufferedImage.TYPE_INT_ARGB);
            for (int x = 0; x < 64; x++) for (int y = 0; y < 32; y++) logo.setRGB(x, y, 0xFFE040FB);
            var png = new ByteArrayOutputStream();
            javax.imageio.ImageIO.write(logo, "png", png);
            put(zip, "assets/logo.png", png.toByteArray());
            for (Path p : files.filter(Files::isRegularFile).toList()) put(zip, out.relativize(p).toString().replace('\\', '/'), Files.readAllBytes(p));
        }
        old = ModManager.get();
        mm = new ModManager(new JvmModBackend(net.notaglitch.solarsim.api.ModPlatform.DESKTOP, Files.createDirectories(dir.resolve("mods")).toFile(),
                dir.resolve("cache").toFile(), List.of(dev.toFile()), null, null));
        ModManager.install(mm);
        mm.scanInstalledMods();
        v = new SimView(new android.content.Context());
        v.desktopSetSize(W, H);
        v.reduceMotion = true;
        v.controls.loadMods(""); // whatever an earlier run chose
        assertEquals(1, v.screen);
        frame(null);
        frame(null);
        assertEquals("a client mod runs on the title screen", 1, mm.activeMods().size());
    }

    private static void put(ZipOutputStream zip, String name, byte[] data) throws Exception {
        zip.putNextEntry(new ZipEntry(name));
        zip.write(data);
        zip.closeEntry();
    }

    @After public void tearDown() {
        mm.deactivateMod("scrmod");
        SolarSimTheme.apply(null);
        ModManager.install(old);
        java.util.Locale.setDefault(locale);
    }

    private void frame(String shot) throws Exception {
        var g = img.createGraphics();
        g.setClip(0, 0, img.getWidth(), img.getHeight());
        try { v.draw(new android.graphics.Canvas(g)); } finally { g.dispose(); }
        if (shot == null) return;
        var f = new File("build/code-shots/" + shot + ".png");
        f.getParentFile().mkdirs();
        javax.imageio.ImageIO.write(img, "png", f);
    }

    private void touch(int action, float x, float y) { v.onTouchEvent(MotionEvent.obtainPointer(action, x, y)); }

    private void tap(float x, float y) throws Exception {
        touch(MotionEvent.ACTION_DOWN, x, y);
        touch(MotionEvent.ACTION_UP, x, y);
        frame(null);
    }

    private void tap(RectF r) throws Exception { tap(r.centerX(), r.centerY()); }

    private void key(int code) throws Exception {
        v.pc.key(code, new KeyEvent(0), true);
        v.pc.key(code, new KeyEvent(0), false);
        frame(null);
    }

    private String run(String command) { return mm.executeCommand(command, "/" + command, Optional.empty(), true); }

    private void has(String part) { String r = run("r"); assertTrue(part + " in " + r, r.contains(part)); }

    private SimView.Btn button(String label) {
        for (int i = v.uiN - 1; i >= 0; i--) if (label.equals(v.ui.get(i).label)) return v.ui.get(i);
        return null;
    }

    private int count(int argb) {
        int n = 0;
        for (int x = 0; x < img.getWidth(); x++) for (int y = 0; y < img.getHeight(); y++) if (img.getRGB(x, y) == argb) n++;
        return n;
    }

    private void startGame() throws Exception {
        v.openCreate();
        v.onScreenUi(SimView.U_C_CREATE);
        for (int i = 0; i < 600 && (v.civ == null || v.worldLoad != null || v.screen != 0); i++) { frame(null); Thread.sleep(5); }
        assertNotNull(v.civ);
        if (mm.activeMods().isEmpty()) for (ModContainer c : mm.scanInstalledMods()) mm.activateMod(c, 1);
        frame(null);
        v.selected = null; // its card is where the tabs go
        frame(null);
        has("at=GAME");
    }

    /** order of what can be pressed on the lab: go, tog, spd, nam, dlg, art, rows, then the frame's close */
    @Test public void aScreenLaysOutAndAnswersToTouch() throws Exception {
        has("text=Hallo A{1} B|no.such|true");
        has("refused=true");
        has("sneaky=false");
        SimView.Btn b = button("Lab T");
        assertNotNull(b);
        tap(b.r);
        frame("mod-screen-lab");
        has("open=1");
        has("rm=true");
        has("wide=true");
        assertTrue("the picture is drawn", count(0xFFE040FB) > 500);
        List<RectF> at = ModScreen.targets();
        tap(at.get(0));
        has("presses=1");
        tap(at.get(1));
        has("on=true");
        RectF s = ModScreen.targets().get(2);
        touch(MotionEvent.ACTION_DOWN, s.left + 20, s.centerY());
        frame(null);
        touch(MotionEvent.ACTION_MOVE, s.right - 2, s.centerY());
        touch(MotionEvent.ACTION_UP, s.right - 2, s.centerY());
        frame(null);
        has("speed=10.0");
        tap(ModScreen.targets().get(3));
        assertNotNull("the game's own prompt", v.prompt);
        frame("mod-screen-prompt");
        v.onBack();
        assertNull(v.prompt);
        assertTrue(ModScreen.surface());
        // a drag scrolls, and presses nothing
        float before = ModScreen.targets().get(0).top;
        touch(MotionEvent.ACTION_DOWN, W / 2f, 600);
        touch(MotionEvent.ACTION_MOVE, W / 2f, 400);
        touch(MotionEvent.ACTION_MOVE, W / 2f, 200);
        touch(MotionEvent.ACTION_UP, W / 2f, 200);
        frame("mod-screen-scrolled");
        assertNotEquals(before, ModScreen.targets().get(0).top, 1);
        has("presses=1");
        run("backs");
        v.onBack();
        assertTrue("the mod took this one", ModScreen.surface());
        v.onBack();
        assertFalse(ModScreen.surface());
        has("close=1");
        assertEquals(1, v.screen);
        // a phone held upright
        v.desktopSetSize(400, 860);
        img = new BufferedImage(400, 860, BufferedImage.TYPE_INT_ARGB);
        run("open");
        frame(null);
        frame("mod-screen-lab-phone");
        has("wide=false");
        for (RectF r : ModScreen.targets()) assertTrue("big enough to press: " + r.height(), r.height() >= 47 * v.dp || r.width() >= 47 * v.dp);
    }

    @Test public void keysControllersDialogsAndActions() throws Exception {
        run("open");
        frame(null);
        v.controls.use(Controls.KEYBOARD);
        frame(null);
        key(ModKeysLike.TAB);
        key(ModKeysLike.ENTER);
        has("presses=1");
        key(ModKeysLike.DOWN);
        key(ModKeysLike.DOWN);
        key(ModKeysLike.RIGHT);
        has("speed=4.0");
        frame("mod-screen-keys");
        key(139); // F9
        has("down=1");
        has("up=1");
        key(ModKeysLike.DOWN);
        key(ModKeysLike.DOWN);
        key(ModKeysLike.ENTER);
        frame("mod-dialog");
        List<RectF> at = ModScreen.targets();
        assertEquals("two buttons and close", 3, at.size());
        tap(at.get(0));
        has("yes=1");
        run("open");
        v.pad.connect(1, "xbox", "Test");
        v.controls.use(Controls.PAD);
        frame(null);
        for (int i = 0; i < 2; i++) { v.pad.button(1, Controls.DOWN, true); v.pad.button(1, Controls.DOWN, false); frame(null); }
        frame("mod-screen-pad");
        v.pad.button(1, Controls.P1, true);
        v.pad.button(1, Controls.P1, false);
        has("down=2");
        v.pad.button(1, Controls.B, true);
        v.pad.button(1, Controls.B, false);
        frame(null);
        assertFalse("B goes back", ModScreen.surface());
        // the controls page
        v.controls.use(Controls.KEYBOARD);
        v.screen = 4;
        v.showKeys = true;
        frame(null);
        ModScreen.Input ping = ModScreen.inputs().get(0), clash = ModScreen.inputs().get(1);
        assertEquals(139, v.controls.modInput(ping, false));
        assertEquals("the game's own Space comes first", 0, v.controls.modInput(clash, false));
        v.controls.onUi(Controls.U_MOD_SLOT + 1);
        assertTrue(v.controls.asking());
        v.controls.answer(39, false); // K
        if (v.controls.modInput(clash, false) != 39) { v.controls.onUi(Controls.U_MOD_SLOT + 1); v.controls.answer(131 + 8, false); }
        assertNotEquals(0, v.controls.modInput(clash, false));
        String saved = v.controls.saveMods();
        assertTrue(saved, saved.startsWith("scrmod:clash="));
        v.controls.loadMods(saved);
        assertEquals(saved, v.controls.saveMods());
        for (int i = 0; i < 60; i++) v.pc.wheel(W / 2f, H / 2f, -3);
        frame(null);
        frame("mod-controls-page");
        v.controls.use(Controls.TOUCH);
    }

    @Test public void theTitleScreenCanBeReplacedAndTheGamesOwnComesBack() throws Exception {
        run("hide");
        frame("mod-title-hidden");
        assertNull(button("Multiplayer"));
        assertNotNull(button("Singleplayer"));
        run("theme");
        frame(null);
        frame("mod-title-theme");
        assertEquals(0xFF6EF0B0, SolarSimTheme.SOLAR);
        run("replace");
        frame(null);
        frame("mod-title-replaced");
        has("homeOpen=1");
        List<RectF> at = ModScreen.targets();
        assertEquals("two buttons and the original", 3, at.size());
        tap(at.get(0));
        has("pressed=true");
        assertEquals("the game's own Options", 4, v.screen);
        assertFalse(ModScreen.surface());
        frame("mod-options-theme");
        v.onBack();
        frame(null);
        assertTrue(ModScreen.surface());
        tap(ModScreen.targets().get(2));
        assertFalse("the original", ModScreen.surface());
        assertNotNull(button("Singleplayer"));
        v.onScreenUi(SimView.U_T_OPTIONS);
        frame(null);
        v.onBack();
        frame(null);
        assertTrue("and the mod's again after going elsewhere", ModScreen.surface());
        run("brk");
        frame(null);
        frame(null);
        assertFalse("a screen that fails gives the game's back", ModScreen.surface());
        run("brk");
        run("veto");
        v.onScreenUi(SimView.U_T_SAVES);
        frame(null);
        has("opening=TITLE>SAVES");
        assertEquals("cancelled", 1, v.screen);
        frame(null);
        mm.deactivateMod("scrmod");
        frame(null);
        assertFalse(ModScreen.surface());
        assertNotNull("back after unloading", button("Multiplayer"));
        assertNull(button("Lab T"));
        assertEquals(0xffff9817, SolarSimTheme.SOLAR);
        assertTrue(ModScreen.inputs().isEmpty());
    }

    @Test public void menusTabsAndActionsInAGame() throws Exception {
        startGame();
        frame("mod-game-tabs");
        assertNotNull("a tab of its own", button("Lab G"));
        run("go");
        frame(null);
        has("went=false,true");
        has("at=EMPIRE");
        frame("mod-empire-tabs");
        tap(button("Lab G").r);
        assertTrue(ModScreen.surface());
        v.onBack();
        frame(null);
        has("at=EMPIRE");
        run("hide");
        frame(null);
        for (int i = 0; i < v.uiN; i++) assertNotEquals("the Supply tab", CivView.C_UTAB + 2, v.ui.get(i).id);
        run("replace");
        v.civView.openTab(3);
        frame(null);
        assertTrue("Research is the mod's", ModScreen.surface());
        frame("mod-research-replaced");
        List<RectF> at = ModScreen.targets();
        tap(at.get(at.size() - 2)); // close
        frame(null);
        has("at=GAME");
        run("veto");
        v.civView.openTab(1);
        frame(null);
        has("at=GAME");
        run("veto");
        // the touch button, and an action that is let go because something opened over it
        frame("mod-touch-button");
        touch(MotionEvent.ACTION_DOWN, 10 * v.dp + 20, H / 2f + 20);
        has("down=1");
        run("open");
        frame(null);
        has("up=1");
        touch(MotionEvent.ACTION_UP, 10 * v.dp + 20, H / 2f + 20);
        v.onBack();
        frame(null);
        run("eat");
        boolean paused = v.paused;
        key(ModKeysLike.SPACE);
        assertEquals("a cancelled key does nothing", paused, v.paused);
        run("eat");
        key(ModKeysLike.SPACE);
        assertNotEquals(paused, v.paused);
        // the pause menu
        v.openGamePauseMenu();
        frame(null);
        frame("mod-pause");
        assertEquals("Galaxy hidden, one of the mod's added", 6, v.gamePauseActions());
        int row = v.gamePauseActions() - 2;
        tap(v.gamePauseActionBounds(row));
        assertTrue(ModScreen.surface());
        v.onBack();
        frame(null);
        has("at=PAUSE");
        mm.deactivateMod("scrmod");
        frame(null);
        assertEquals(6, v.gamePauseActions());
        assertTrue(v.gamePauseMenu);
    }

    /** Puts the screen in front before the start or past the end of its transition, however slowly this computer draws. */
    private void transition(boolean over) throws Exception {
        Object screens = field(mm.ui(), "screens"), front = field(screens, "lastFront");
        var since = front.getClass().getDeclaredField("since");
        since.setAccessible(true);
        since.setLong(front, over ? 0 : System.currentTimeMillis() + 60_000);
    }

    private static Object field(Object of, String name) throws Exception {
        var f = of.getClass().getDeclaredField(name);
        f.setAccessible(true);
        return f.get(of);
    }

    @Test public void transitionsContrastAndABrokenStart() throws Exception {
        int accent = 0xFFFF9817, yellow = 0xFFFFE600;
        v.reduceMotion = false;
        run("open");
        frame(null);
        transition(false);
        frame("mod-screen-fading");
        int early = count(accent);
        transition(true);
        frame(null);
        assertTrue("fades in: " + early + " then " + count(accent), early < 500 && count(accent) > 10000);
        v.highContrast = true;
        frame("mod-screen-contrast");
        assertEquals(0, count(accent));
        assertTrue(count(yellow) > 10000);
        v.highContrast = false;
        v.onBack();
        run("replace");
        frame(null); // it slides in from the right
        transition(false);
        frame("mod-screen-sliding");
        assertTrue(ModScreen.surface());
        transition(true);
        frame(null);
        // a start that never finished: the mods are left out once, and tried again after that
        var prefs = new android.content.Context().getSharedPreferences("mod-start-test", 0);
        prefs.edit().clear().putInt("mods.menu.starting", 1).commit();
        mm.attachPrefs(prefs, null);
        mm.deactivateMod("scrmod");
        assertTrue(mm.refreshMenuMods());
        assertTrue(mm.activeMods().isEmpty());
        assertFalse(mm.refreshMenuMods());
        assertEquals(1, mm.activeMods().size());
        assertEquals("until the title screen has been up for a while", 1, prefs.getInt("mods.menu.starting", 0));
    }

    private static final class ModKeysLike { static final int SPACE = 62, TAB = 61, ENTER = 66, DOWN = 20, RIGHT = 22; }
}
