package net.notaglitch.SolarSim;

import android.content.Context;
import android.graphics.Canvas;
import android.util.DisplayMetrics;
import android.view.MotionEvent;
import java.awt.Graphics2D;
import java.awt.image.BufferedImage;
import java.io.ByteArrayInputStream;
import java.io.File;
import java.nio.file.Files;
import net.notaglitch.SolarSim.discord.JoinSecretCodec;
import net.notaglitch.SolarSim.discord.LocalIpcBackend;
import net.notaglitch.SolarSim.discord.PresenceSnapshot;
import net.notaglitch.SolarSim.discord.SocialSdkBackend;
import org.junit.Assert;
import org.junit.BeforeClass;
import org.junit.Test;

public class DiscordPresenceTest {
    @BeforeClass
    public static void setupDataDir() throws Exception {
        File tmp = Files.createTempDirectory("solarsim-discord-test").toFile();
        tmp.deleteOnExit();
        System.setProperty("solarsim.data.dir", tmp.getAbsolutePath());
    }

    private static SimView makeView() {
        TitleGalaxy.reroll();
        DisplayMetrics dm = new DisplayMetrics();
        dm.widthPixels = 1280;
        dm.heightPixels = 720;
        dm.density = 1.0f;
        SimView.discordJoin = true;
        SimView v = new SimView(new Context(dm));
        v.desktopSetSize(1280, 720);
        return v;
    }

    private static void drawFrames(SimView v, BufferedImage img, int count) {
        Graphics2D g = img.createGraphics();
        Canvas c = new Canvas(g);
        try {
            for (int i = 0; i < count; i++) v.desktopDraw(c);
        } finally {
            g.dispose();
        }
    }

    private static void tap(SimView v, int id) {
        BufferedImage img = new BufferedImage(1280, 720, BufferedImage.TYPE_INT_ARGB);
        drawFrames(v, img, 1);
        SimView.Btn target = null;
        for (int i = 0; i < v.uiN; i++) {
            SimView.Btn b = v.ui.get(i);
            if (b.id == id) { target = b; break; }
        }
        Assert.assertNotNull("Button not found: " + id, target);
        float x = target.r.centerX(), y = target.r.centerY();
        v.onTouchEvent(MotionEvent.obtainPointer(MotionEvent.ACTION_DOWN, x, y));
        v.onTouchEvent(MotionEvent.obtainPointer(MotionEvent.ACTION_UP, x, y));
        drawFrames(v, img, 1);
    }

    @Test
    public void joinSecretRoundTripAndValidation() {
        String encoded = JoinSecretCodec.encode("http://solarsim.notaglitch.net:47620/", "xkw-92f");
        Assert.assertEquals("v1|solarsim.notaglitch.net:47620|XKW92F", encoded);

        JoinSecretCodec.Decoded d = JoinSecretCodec.decode(encoded);
        Assert.assertNotNull(d);
        Assert.assertEquals("solarsim.notaglitch.net:47620", d.relayAddr);
        Assert.assertEquals("XKW92F", d.roomCode);

        String noRelay = JoinSecretCodec.encode("", "98TNKF");
        Assert.assertEquals("v1||98TNKF", noRelay);
        JoinSecretCodec.Decoded d2 = JoinSecretCodec.decode(noRelay);
        Assert.assertNotNull(d2);
        Assert.assertEquals("", d2.relayAddr);
        Assert.assertEquals("98TNKF", d2.roomCode);

        // Reject invalid codes, ambiguous chars (0/O/1/I/L), spaces, or extra delimiters
        Assert.assertNull(JoinSecretCodec.encode("relay.example.com", "BAD01L"));
        Assert.assertNull(JoinSecretCodec.encode("bad host with spaces", "XKW92F"));
        Assert.assertNull(JoinSecretCodec.decode("v2|relay.example.com|XKW92F"));
        Assert.assertNull(JoinSecretCodec.decode("v1|relay|XKW92F|extra"));
        Assert.assertNull(JoinSecretCodec.decode("v1|relay|SHORT"));
    }

    @Test
    public void presenceSnapshotsAcrossScreensAndModes() throws Exception {
        SimView v = makeView();

        // 1. Main menu (default screen == 1)
        PresenceSnapshot menu = DiscordPresence.buildSnapshot(v, 1700000000000L, "8.6.2");
        Assert.assertEquals("Main Menu", menu.details);
        Assert.assertEquals("Preparing to explore", menu.state);
        Assert.assertEquals("app_icon", menu.largeImage);
        Assert.assertEquals("SolarSimCiv 8.6.2", menu.largeText);
        Assert.assertFalse(menu.hasParty());
        Assert.assertNull(menu.joinSecret);

        // 2. Solo Civilization in star system -> paused -> galaxy map
        BufferedImage img = new BufferedImage(1280, 720, BufferedImage.TYPE_INT_ARGB);
        drawFrames(v, img, 2);
        tap(v, SimView.U_T_NEW);
        tap(v, SimView.U_T_SINGLE);
        v.cSeed = 7919 * 7;
        v.cDirty = true;
        tap(v, SimView.U_C_CREATE);
        drawFrames(v, img, 3);
        Assert.assertEquals(0, v.screen);
        Assert.assertNotNull(v.civ);
        Assert.assertNotNull(v.galaxy);
        Assert.assertNotNull(v.currentSystem);

        PresenceSnapshot solo = DiscordPresence.buildSnapshot(v, 1700000001000L, "8.6.2");
        Assert.assertTrue(solo.details.contains(v.currentSystem.name));
        Assert.assertTrue(solo.details.contains(v.galaxy.name));
        Assert.assertTrue(solo.state.contains("colony"));
        Assert.assertTrue(solo.state.contains("Day "));
        Assert.assertFalse(solo.hasParty());

        v.paused = true;
        v.galaxyOpen = true;
        PresenceSnapshot galPaused = DiscordPresence.buildSnapshot(v, 1700000001000L, "8.6.2");
        Assert.assertTrue(galPaused.details.startsWith("Galaxy Map"));
        Assert.assertTrue(galPaused.state.startsWith("Paused"));

        // 3. Co-op hosting with relayCode exposes party & valid join secret
        java.lang.reflect.Constructor<Net> ctor = Net.class.getDeclaredConstructor(boolean.class, String.class, String.class);
        ctor.setAccessible(true);
        Net fakeNet = ctor.newInstance(true, "1234", "Player 1");
        fakeNet.relayCode = "XKW92F";
        String prevRelay = Net.relayAddr;
        Net.relayAddr = "solarsim.notaglitch.net:47620";
        v.paused = false;
        v.galaxyOpen = false;
        v.coop = new Coop(v, fakeNet);
        try {
            PresenceSnapshot coopSnap = DiscordPresence.buildSnapshot(v, 1700000002000L, "8.6.2");
            Assert.assertTrue(coopSnap.state.startsWith("Co-op"));
            Assert.assertEquals("coop", coopSnap.smallImage);
            Assert.assertTrue(coopSnap.hasParty());
            Assert.assertEquals(1, coopSnap.partySize);
            Assert.assertEquals(4, coopSnap.partyMax);
            Assert.assertFalse("Co-op host should default to Invite Only / Ask to Join", coopSnap.partyPublic);
            Assert.assertEquals("v1|solarsim.notaglitch.net:47620|XKW92F", coopSnap.joinSecret);

            v.coopOpenJoin = true;
            PresenceSnapshot openSnap = DiscordPresence.buildSnapshot(v, 1700000002000L, "8.6.2");
            Assert.assertTrue("Open setting should mark partyPublic=true", openSnap.partyPublic);

            v.screen = 1;
            PresenceSnapshot bgMenuSnap = DiscordPresence.buildSnapshot(v, 1700000002000L, "8.6.2");
            Assert.assertEquals("Main Menu · Co-op", bgMenuSnap.details);
            Assert.assertEquals("Hosting co-op in background", bgMenuSnap.state);
            Assert.assertTrue(bgMenuSnap.hasParty());
            Assert.assertEquals(1, bgMenuSnap.partySize);
            Assert.assertEquals(4, bgMenuSnap.partyMax);
            Assert.assertEquals("v1|solarsim.notaglitch.net:47620|XKW92F", bgMenuSnap.joinSecret);
            v.screen = 0;
        } finally {
            v.coopOpenJoin = false;
            Net.relayAddr = prevRelay;
            v.coop = null;
            fakeNet.close();
        }

        // 4. Verify Host menu & Create menu Discord Join toggle UI (Invite Only default -> Open -> Invite Only)
        v.toTitle();
        drawFrames(v, img, 2);
        // c7.1 exposes Multiplayer directly on the main menu.
        tap(v, SimView.U_T_MULTI);
        tap(v, SimView.U_T_HOST);
        Assert.assertFalse(v.coopOpenJoin);
        tap(v, SimView.U_T_HOST_PRIVACY);
        Assert.assertTrue(v.coopOpenJoin);
        tap(v, SimView.U_T_HOST_NEW);
        tap(v, SimView.U_C_PRIV_NEXT);
        Assert.assertFalse(v.coopOpenJoin);
        v.prefs().edit().remove("coop.openJoin").apply();
    }

    @Test
    public void localIpcFramingAndJoinParsing() throws Exception {
        PresenceSnapshot snap = new PresenceSnapshot(
                "Sol · Milky Way",
                "Co-op · 2 colonies · Day 42",
                1700000000000L,
                "app_icon",
                "SolarSimCiv 8.6.2",
                "coop",
                "Co-op (2/4)",
                "relay-XKW92F",
                2,
                4,
                false,
                "v1|solarsim.notaglitch.net|XKW92F"
        );
        String json = LocalIpcBackend.buildSetActivityJson(12345L, snap, "n1");
        Assert.assertTrue(json.contains("\"cmd\":\"SET_ACTIVITY\""));
        Assert.assertTrue(json.contains("\"pid\":12345"));
        Assert.assertTrue(json.contains("\"details\":\"Sol · Milky Way\""));
        Assert.assertTrue(json.contains("\"size\":[2,4]"));
        Assert.assertTrue(json.contains("\"privacy\":0"));
        Assert.assertTrue(json.contains("\"join\":\"v1|solarsim.notaglitch.net|XKW92F\""));
        Assert.assertTrue(json.contains("\"start\":1700000000"));

        PresenceSnapshot openSnap = new PresenceSnapshot(
                "Sol · Milky Way", "Co-op · 2 colonies · Day 42", 1700000000000L,
                "app_icon", "SolarSimCiv 8.6.2", "coop", "Co-op (2/4)",
                "relay-XKW92F", 2, 4, true, "v1|solarsim.notaglitch.net|XKW92F");
        Assert.assertTrue(LocalIpcBackend.buildSetActivityJson(12345L, openSnap, "n2").contains("\"privacy\":1"));

        byte[] frame = LocalIpcBackend.encodeFrame(LocalIpcBackend.OP_FRAME, json);
        ByteArrayInputStream in = new ByteArrayInputStream(frame);
        byte[] hdr = in.readNBytes(8);
        int op = (hdr[0] & 0xFF) | ((hdr[1] & 0xFF) << 8) | ((hdr[2] & 0xFF) << 16) | ((hdr[3] & 0xFF) << 24);
        int len = (hdr[4] & 0xFF) | ((hdr[5] & 0xFF) << 8) | ((hdr[6] & 0xFF) << 16) | ((hdr[7] & 0xFF) << 24);
        Assert.assertEquals(LocalIpcBackend.OP_FRAME, op);
        String decoded = new String(in.readNBytes(len), java.nio.charset.StandardCharsets.UTF_8);
        Assert.assertEquals(json, decoded);

        String joinEvent = "{\"cmd\":\"DISPATCH\",\"evt\":\"ACTIVITY_JOIN\",\"data\":{\"secret\":\"v1|solarsim.notaglitch.net|XKW92F\"}}";
        Assert.assertEquals("v1|solarsim.notaglitch.net|XKW92F", LocalIpcBackend.extractActivityJoinSecret(joinEvent));
        Assert.assertNull(LocalIpcBackend.extractActivityJoinSecret("{\"evt\":\"READY\"}"));
    }

    @Test
    public void appIdResolutionAndMissingAppIdStaysInactive() {
        Assert.assertEquals(111L, DiscordPresence.resolveAppId("111", "222", "333", "444"));
        Assert.assertEquals(222L, DiscordPresence.resolveAppId("", "222", "333", "444"));
        Assert.assertEquals(333L, DiscordPresence.resolveAppId(null, "bad", "333", "444"));
        Assert.assertEquals(444L, DiscordPresence.resolveAppId(null, null, "", "444"));
        Assert.assertEquals(0L, DiscordPresence.resolveAppId("", "", "", "0"));

        Assert.assertFalse("BuildConfig.DISCORD_APP_ID should be configured", BuildConfig.DISCORD_APP_ID.isEmpty());
        Assert.assertTrue(DiscordPresence.resolveAppId(null, null, BuildConfig.DISCORD_APP_ID, null) > 0L);

        String prevProp = System.getProperty("solarsim.discord.appId");
        try {
            System.clearProperty("solarsim.discord.appId");
            if (BuildConfig.DISCORD_APP_ID.isEmpty() && System.getenv("SOLARSIM_DISCORD_APP_ID") == null) {
                SimView v = makeView();
                DiscordPresence dp = new DiscordPresence(v, null, "", (r, c) -> {});
                Assert.assertFalse(dp.start());
                Assert.assertEquals("none", dp.backendName());
                dp.shutdown();
            }
        } finally {
            if (prevProp != null) System.setProperty("solarsim.discord.appId", prevProp);
        }
    }

    @Test
    public void nativeSocialSdkLoadsWhenBuilt() {
        File dir = new File("build/discord-natives");
        var target = DesktopPlatform.current();
        File partner = new File(dir, target.discordPartnerLibName());
        File shim = new File(dir, target.discordShimLibName());
        if (partner.isFile() && shim.isFile()) {
            Assert.assertTrue("Native Discord Social SDK shim library should load cleanly",
                    SocialSdkBackend.loadFromDir(dir));
        }
    }
}
