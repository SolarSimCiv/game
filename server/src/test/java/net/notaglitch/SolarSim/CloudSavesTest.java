package net.notaglitch.SolarSim;

import static org.junit.Assert.*;

import android.content.Context;
import com.sun.net.httpserver.*;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.util.*;
import org.json.*;
import org.junit.*;
import org.junit.rules.TemporaryFolder;

/** Cloud saves as the player uses them. With CLOUD_TEST_URL set it runs against the website's own server instead of the stand-in. */
public class CloudSavesTest {
    @Rule public final TemporaryFolder tmp = new TemporaryFolder();
    private static final String TOKEN = "a".repeat(43);
    private final String address = CloudHttp.address, real = System.getenv("CLOUD_TEST_URL");
    private String data;
    private HttpServer server;
    private final byte[][] files = new byte[3][];
    private final int[] revisions = new int[3];
    private final JSONObject[] infos = new JSONObject[3];
    private volatile boolean refusePut, dropped;
    private boolean signedIn = true;
    private SimView v;

    @Before public void setUp() throws Exception {
        data = System.getProperty("solarsim.data.dir");
        System.setProperty("solarsim.data.dir", tmp.newFolder().getAbsolutePath());
        server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        server.createContext("/api/cloud-saves", this::answer);
        server.start();
        CloudHttp.address = real != null ? real : "http://127.0.0.1:" + server.getAddress().getPort() + "/api/cloud-saves";
        v = new SimView(new Context());
        v.poster = Runnable::run;
        v.desktopSetSize(1280, 720);
        v.setHost(new SimView.Host() {
            @Override public void editText(String a, String b, SimView.TextCallback c) {}
            @Override public void editNumber(String a, String b, SimView.TextCallback c) {}
            @Override public void netLock(boolean on) {}
            @Override public void quit() {}
            @Override public NagSocial.Snapshot nagSnapshot() {
                return signedIn ? new NagSocial.Snapshot(new NagSocial.Profile("alice", "Alice", ""), "", List.of(), List.of(), 0) : NagSocial.Snapshot.signedOut("");
            }
            @Override public String nagAccessToken() { return signedIn ? TOKEN : null; }
        });
        v.refreshSlots();
    }

    @After public void tearDown() {
        CloudHttp.address = address;
        server.stop(0);
        if (data == null) System.clearProperty("solarsim.data.dir"); else System.setProperty("solarsim.data.dir", data);
    }

    private JSONObject entry(int i) throws JSONException {
        JSONObject o = new JSONObject().put("slot", i + 1).put("revision", revisions[i]).put("size", files[i] == null ? 0 : files[i].length);
        return o.put("name", files[i] == null ? "" : infos[i].getString("name")).put("version", files[i] == null ? "" : infos[i].getString("game")).put("savedAt", files[i] == null ? 0 : infos[i].getLong("savedAt"));
    }

    private synchronized void answer(HttpExchange x) {
        try (x) {
            if (dropped) return;
            assertEquals("Bearer " + TOKEN, x.getRequestHeaders().getFirst("Authorization"));
            String path = x.getRequestURI().getPath().substring("/api/cloud-saves".length()), method = x.getRequestMethod();
            byte[] out;
            int code = 200;
            if (path.isEmpty()) {
                JSONArray a = new JSONArray();
                for (int i = 0; i < 3; i++) a.put(entry(i));
                out = new JSONObject().put("slots", 3).put("saves", a).toString().getBytes(StandardCharsets.UTF_8);
            } else {
                int i = Integer.parseInt(path.substring(1)) - 1;
                if (method.equals("GET")) {
                    assertEquals("revision=" + revisions[i], x.getRequestURI().getQuery());
                    out = files[i];
                } else {
                    JSONObject in = new JSONObject(new String(x.getRequestBody().readAllBytes(), StandardCharsets.UTF_8));
                    if (refusePut || in.getInt("base") != revisions[i]) {
                        code = 409;
                        out = new JSONObject().put("error", "Changed").put("save", entry(i)).toString().getBytes(StandardCharsets.UTF_8);
                    } else {
                        files[i] = method.equals("PUT") ? Base64.getDecoder().decode(in.getString("file")) : null;
                        if (files[i] != null) try (var zip = new java.util.zip.ZipInputStream(new java.io.ByteArrayInputStream(files[i]))) {
                            for (java.util.zip.ZipEntry e; (e = zip.getNextEntry()) != null; ) if (e.getName().endsWith("/world.json")) infos[i] = new JSONObject(new String(zip.readAllBytes(), StandardCharsets.UTF_8));
                        }
                        revisions[i]++;
                        out = new JSONObject().put("save", entry(i)).toString().getBytes(StandardCharsets.UTF_8);
                    }
                }
            }
            x.sendResponseHeaders(code, out.length);
            x.getResponseBody().write(out);
        } catch (Throwable e) { e.printStackTrace(); }
    }

    private int galaxy(String name) {
        v.screen = 1;
        v.openCreate();
        v.cName = name;
        v.cStars = 60;
        v.cDirty = true;
        v.createGalaxy();
        int slot = v.currentSlot;
        v.toTitle();
        v.refreshSlots();
        v.screen = 3;
        return slot;
    }

    private void press(int id) throws Exception {
        v.onScreenUi(id);
        settle();
    }

    private void settle() throws Exception {
        for (int i = 0; i < 3000 && !v.cloud.busy.isEmpty(); i++) {
            Thread.sleep(5);
            v.cloud.poll();
        }
        assertEquals("", v.cloud.busy);
    }

    private void confirm() throws Exception {
        assertNotNull("asks first", v.prompt);
        TextPrompt p = v.prompt;
        p.ok();
        settle();
    }

    private Map<String, String> values(int id) {
        Map<String, String> out = new TreeMap<>();
        for (var e : v.prefs().files(id).entrySet()) out.put(e.getKey(), new String(e.getValue(), StandardCharsets.UTF_8));
        return out;
    }

    private void empty() throws Exception {
        press(CloudSaves.U_OPEN);
        for (int i = 1; i <= 3; i++) if (!v.cloud.entries[i - 1].empty()) {
            press(CloudSaves.U_ENTRY + i);
            press(CloudSaves.U_DELETE);
            confirm();
            v.onBack();
        }
    }

    private List<String> names() { return v.slots.stream().map(s -> s.name).sorted().toList(); }

    @Test public void copiesThereAndBackWithoutLosingAnything() throws Exception {
        int id = galaxy("Andromeda");
        empty();
        Map<String, String> was = values(id);
        press(CloudSaves.U_ENTRY + 2);
        press(CloudSaves.U_LOCAL + id);
        assertEquals("", v.cloud.problem);
        assertEquals("Andromeda", v.cloud.entries[1].name);
        assertEquals(v.slotById(id).savedAt, v.cloud.entries[1].savedAt);
        press(CloudSaves.U_GET);
        assertEquals("the same one isn't added twice", 1, v.slots.size());
        v.deleteSlot(id);
        press(CloudSaves.U_GET);
        assertEquals(List.of("Andromeda"), names());
        assertEquals(was, values(v.slots.get(0).id));
        v.cloud.open = false;
        v.openSlot(v.slots.get(0).id, null);
        assertNotNull(v.civ);
    }

    @Test public void replacingAsksAndKeepsTheOneOnThisDevice() throws Exception {
        int a = galaxy("Andromeda"), b = galaxy("Bode");
        empty();
        press(CloudSaves.U_ENTRY + 1);
        press(CloudSaves.U_LOCAL + a);
        press(CloudSaves.U_LOCAL + b);
        assertEquals("nothing happens before the answer", "Andromeda", v.cloud.entries[0].name);
        confirm();
        assertEquals("Bode", v.cloud.entries[0].name);
        assertEquals(List.of("Andromeda", "Bode"), names());
    }

    @Test public void swapsAndReplacesHere() throws Exception {
        int a = galaxy("Andromeda"), b = galaxy("Bode");
        empty();
        press(CloudSaves.U_ENTRY + 3);
        press(CloudSaves.U_LOCAL + a);
        v.deleteSlot(a);
        Map<String, String> was = values(b);
        press(CloudSaves.U_SWAP);
        press(CloudSaves.U_LOCAL + b);
        confirm();
        assertEquals("", v.cloud.problem);
        assertEquals(List.of("Andromeda"), names());
        assertEquals("Bode", v.cloud.entries[2].name);
        press(CloudSaves.U_GET);
        assertEquals(List.of("Andromeda", "Bode"), names());
        int back = v.slots.stream().filter(s -> s.name.equals("Bode")).findFirst().get().id;
        assertEquals(was, values(back));
        v.prefs().edit().putString("guide." + back, "changed here").apply();
        press(CloudSaves.U_REPLACE);
        confirm();
        assertEquals(List.of("Andromeda", "Bode"), names());
        assertEquals(was, values(v.slots.stream().filter(s -> s.name.equals("Bode")).findFirst().get().id));
    }

    @Test public void nothingIsLostWhenTheCloudRefusesOrIsGone() throws Exception {
        Assume.assumeTrue(real == null);
        int a = galaxy("Andromeda"), b = galaxy("Bode");
        press(CloudSaves.U_OPEN);
        press(CloudSaves.U_ENTRY + 1);
        press(CloudSaves.U_LOCAL + a);
        v.deleteSlot(a);
        press(CloudSaves.U_SWAP);
        refusePut = true;
        press(CloudSaves.U_LOCAL + b);
        confirm();
        assertTrue(v.cloud.problem, v.cloud.problem.contains("stays here as well"));
        assertEquals("both are here and the cloud is as it was", List.of("Andromeda", "Bode"), names());
        assertEquals("Andromeda", v.cloud.entries[0].name);
        refusePut = false;
        dropped = true;
        press(CloudSaves.U_LOCAL + b);
        confirm();
        assertTrue(v.cloud.problem, v.cloud.problem.contains("can't be reached"));
        assertNull("it looks again before anything else", v.cloud.entries);
        dropped = false;
        press(CloudSaves.U_RELOAD);
        assertEquals("Andromeda", v.cloud.entries[0].name);
    }

    @Test public void anotherDeviceWasFirst() throws Exception {
        Assume.assumeTrue(real == null);
        int a = galaxy("Andromeda"), b = galaxy("Bode");
        press(CloudSaves.U_OPEN);
        press(CloudSaves.U_ENTRY + 1);
        press(CloudSaves.U_LOCAL + a);
        revisions[0]++; // from elsewhere
        press(CloudSaves.U_LOCAL + b);
        confirm();
        assertTrue(v.cloud.problem, v.cloud.problem.contains("Another device"));
        assertEquals("Andromeda", v.cloud.entries[0].name);
        press(CloudSaves.U_LOCAL + b);
        confirm();
        assertEquals("the second time knowing what is there", "Bode", v.cloud.entries[0].name);
    }

    @Test public void backGoesOneStepAndSignedOutAsksToSignIn() throws Exception {
        galaxy("Andromeda");
        empty();
        press(CloudSaves.U_ENTRY + 1);
        assertTrue(v.onBack());
        assertEquals(0, v.cloud.at);
        assertTrue(v.onBack());
        assertFalse(v.cloud.open);
        assertEquals(3, v.screen);
        signedIn = false;
        press(CloudSaves.U_OPEN);
        draw("signin");
        assertTrue(v.ui.subList(0, v.uiN).stream().anyMatch(x -> x.id == CloudSaves.U_SIGN_IN));
    }

    /** CLOUD_TEST_FILES names a folder: from-console.ssworld must open here, and for-console.ssworld is written for it */
    @Test public void travelsToAndFromTheConsoles() throws Exception {
        String dir = System.getenv("CLOUD_TEST_FILES");
        Assume.assumeTrue(dir != null);
        int id = galaxy("From a PC");
        java.nio.file.Files.write(java.nio.file.Path.of(dir, "for-console.ssworld"), WorldFiles.pack(v.prefs(), id, v.slotById(id)));
        int got = WorldFiles.add(v.prefs(), java.nio.file.Files.readAllBytes(java.nio.file.Path.of(dir, "from-console.ssworld")));
        v.refreshSlots();
        v.civ = null;
        v.openSlot(got, null);
        assertNotNull(v.civ);
        assertNotEquals(id, got);
    }

    @Test public void looks() throws Exception {
        int a = galaxy("Andromeda");
        galaxy("Bode");
        draw("saves");
        empty();
        press(CloudSaves.U_ENTRY + 1);
        draw("empty");
        press(CloudSaves.U_LOCAL + a);
        draw("one");
        v.onBack();
        draw("all");
    }

    private void draw(String name) throws Exception {
        v.toastText.clear();
        v.toastTime.clear();
        String out = System.getProperty("cloud.pictures");
        for (int[] size : new int[][]{{1280, 720}, {720, 1280}}) {
            v.desktopSetSize(size[0], size[1]);
            var image = new java.awt.image.BufferedImage(size[0], size[1], java.awt.image.BufferedImage.TYPE_INT_ARGB);
            var g = image.createGraphics();
            try { v.onDraw(new android.graphics.Canvas(g)); } finally { g.dispose(); }
            if (out != null) javax.imageio.ImageIO.write(image, "png", new java.io.File(out, "cloud-" + name + "-" + size[0] + ".png"));
        }
        v.desktopSetSize(1280, 720);
    }
}
