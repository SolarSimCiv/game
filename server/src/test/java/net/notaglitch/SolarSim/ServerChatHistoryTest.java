package net.notaglitch.SolarSim;

import org.junit.Test;
import org.json.JSONObject;
import java.nio.file.*;
import java.util.*;
import static org.junit.Assert.*;

public class ServerChatHistoryTest {
    private static final String ALICE = "11111111-1111-1111-1111-111111111111";
    private static final String BOB = "22222222-2222-2222-2222-222222222222";
    private static final String OUTSIDER = "33333333-3333-3333-3333-333333333333";

    @Test public void survivesRestartAndProtectsAllianceMembership() throws Exception {
        Path dir = Files.createTempDirectory("ss-chat-history");
        Path file = dir.resolve("history.jsonl");
        try {
            ServerChatHistory history = new ServerChatHistory(file);
            assertTrue(history.record(ALICE, "Alice", "global", "Welcome", null));
            assertTrue(history.record(ALICE, "Alice", "trading", "Selling ore", null));
            assertTrue(history.record(ALICE, "Alice", "alliance", "Secret base", Arrays.asList(ALICE, BOB)));
            assertFalse(history.record(ALICE, "Alice", "direct", "Not a public channel", null));
            assertEquals(1, history.read("global", OUTSIDER, 10).getJSONArray("messages").length());
            assertEquals(0, history.read("alliance", OUTSIDER, 10).getJSONArray("messages").length());
            assertEquals(0, history.read("alliance", null, 10).getJSONArray("messages").length());
            ServerChatHistory restarted = new ServerChatHistory(file);
            JSONObject forBob = restarted.read("alliance", BOB, 10);
            assertEquals("Secret base", forBob.getJSONArray("messages").getJSONObject(0).getString("text"));
            assertFalse(forBob.toString().contains(ALICE));
            assertFalse(forBob.toString().contains(BOB));
            assertFalse(forBob.toString().contains("audience"));
        } finally {
            Files.deleteIfExists(file);
            Files.deleteIfExists(dir);
        }
    }

    @Test public void ignoresBrokenHistoryRecordsWithoutLosingValidData() throws Exception {
        Path dir = Files.createTempDirectory("ss-chat-recovery");
        Path file = dir.resolve("history.jsonl");
        try {
            ServerChatHistory first = new ServerChatHistory(file);
            assertTrue(first.record(ALICE, "Alice", "global", "hello", null));
            Files.writeString(file, "{broken json\n", StandardOpenOption.APPEND);
            ServerChatHistory recovered = new ServerChatHistory(file);
            assertEquals("hello", recovered.read("global", null, 20)
                    .getJSONArray("messages").getJSONObject(0).getString("text"));
        } finally {
            Files.deleteIfExists(file);
            Files.deleteIfExists(dir);
        }
    }
}
