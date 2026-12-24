package net.notaglitch.SolarSim;

import java.nio.file.*;
import java.util.*;
import org.json.JSONArray;
import org.json.JSONObject;
import org.junit.Test;
import static org.junit.Assert.*;

public class PrivateMessageStoreTest {
    private static final String ALICE = "11111111-1111-1111-1111-111111111111";
    private static final String BOB = "22222222-2222-2222-2222-222222222222";
    private static final String CAROL = "33333333-3333-3333-3333-333333333333";
    private static final String EVE = "44444444-4444-4444-4444-444444444444";
    private static final Map<String,String> PLAYERS = Map.of(
            ALICE,"Alice",BOB,"Bob",CAROL,"Carol",EVE,"Eve");
    private static JSONObject op(String action) {
        return new JSONObject().put("action", action);
    }
    private static String create(PrivateMessageStore s, String sender, String... recipients) {
        JSONObject msg=op("create").put("members", new JSONArray(Arrays.asList(recipients)));
        JSONObject result=s.mutate(sender,PLAYERS.get(sender),msg,PLAYERS);
        assertTrue(result.toString(),result.optBoolean("ok"));
        return result.getString("id");
    }
    private static JSONObject read(PrivateMessageStore s, String sender, String id) {
        return s.read(sender,id,PLAYERS);
    }
    private static void accept(PrivateMessageStore s, String user, String id) {
        JSONObject out=s.mutate(user,PLAYERS.get(user),op("accept").put("id",id),PLAYERS);
        assertTrue(out.toString(),out.optBoolean("ok"));
    }
    private static void send(PrivateMessageStore s, String user, String id, String text) {
        JSONObject out=s.mutate(user,PLAYERS.get(user),
                op("send").put("id",id).put("text",text),PLAYERS);
        assertTrue(out.toString(),out.optBoolean("ok"));
    }

    @Test public void leavingADirectChatNeverErasesIt() throws Exception {
        Path dir=Files.createTempDirectory("solar-private-dm");
        try {
            Path file=dir.resolve("messages.json");
            PrivateMessageStore store=new PrivateMessageStore(file);
            String id=create(store,ALICE,BOB);
            accept(store,BOB,id);
            send(store,ALICE,id,"one");
            assertTrue(store.mutate(BOB,"Bob",op("leave").put("id",id),PLAYERS).optBoolean("ok"));
            store=new PrivateMessageStore(file);
            assertEquals(0,store.list(BOB,PLAYERS).getJSONArray("conversations").length());
            assertEquals(1,store.list(ALICE,PLAYERS).getJSONArray("conversations").length());
            assertEquals(1,read(store,ALICE,id).getJSONArray("messages").length());
            send(store,ALICE,id,"two");
            assertEquals(1,store.list(BOB,PLAYERS).getJSONArray("conversations").length());
            assertEquals(2,read(store,BOB,id).getJSONArray("messages").length());
            store.mutate(ALICE,"Alice",op("leave").put("id",id),PLAYERS);
            store=new PrivateMessageStore(file);
            assertEquals(id,create(store,ALICE,BOB));
            assertEquals(1,store.list(ALICE,PLAYERS).getJSONArray("conversations").length());
        } finally { cleanup(dir); }
    }

    @Test public void directMessagesRequireAcceptanceAndNeverLeakToOutsiders() throws Exception {
        Path dir=Files.createTempDirectory("solar-private-dm");
        try {
            Path file=dir.resolve("messages.json");
            PrivateMessageStore store=new PrivateMessageStore(file);
            String id=create(store,ALICE,BOB);
            assertEquals(1,store.list(BOB,PLAYERS).getJSONArray("conversations").length());
            assertTrue(read(store,BOB,id).getBoolean("pending"));
            assertEquals(0,read(store,BOB,id).getJSONArray("messages").length());
            assertTrue(read(store,EVE,id).has("error"));
            assertTrue(store.mutate(ALICE,"Alice",op("send").put("id",id).put("text","Private hello"),PLAYERS).has("error"));
            accept(store,BOB,id);
            send(store,ALICE,id,"Private hello");
            assertEquals("Private hello",read(store,BOB,id)
                    .getJSONArray("messages").getJSONObject(0).getString("text"));
            assertEquals(1,read(store,ALICE,id).getJSONArray("messages").length());
            assertTrue(read(store,EVE,id).has("error"));
            assertFalse(store.list(EVE,PLAYERS).toString().contains("Private hello"));
            PrivateMessageStore restored=new PrivateMessageStore(file);
            assertEquals("Private hello",read(restored,BOB,id)
                    .getJSONArray("messages").getJSONObject(0).getString("text"));
        } finally { cleanup(dir); }
    }

    @Test public void groupInvitesDoNotRevealHistoryBeforeAcceptance() throws Exception {
        Path dir=Files.createTempDirectory("solar-private-group");
        try {
            PrivateMessageStore store=new PrivateMessageStore(dir.resolve("messages.json"));
            String id=create(store,ALICE,BOB,CAROL);
            accept(store,BOB,id);
            send(store,ALICE,id,"Before Carol joined");
            assertTrue(read(store,CAROL,id).getBoolean("pending"));
            assertEquals(0,read(store,CAROL,id).getJSONArray("messages").length());
            accept(store,CAROL,id);
            assertEquals(0,read(store,CAROL,id).getJSONArray("messages").length());
            Thread.sleep(920);
            send(store,ALICE,id,"After Carol joined");
            assertEquals(1,read(store,CAROL,id).getJSONArray("messages").length());
            assertEquals(2,read(store,BOB,id).getJSONArray("messages").length());
            assertTrue(store.mutate(BOB,"Bob",op("invite").put("id",id).put("member",EVE),PLAYERS).has("error"));
            assertTrue(store.mutate(ALICE,"Alice",op("invite").put("id",id).put("member",EVE),PLAYERS).optBoolean("ok"));
            assertEquals(0,read(store,EVE,id).getJSONArray("messages").length());
            accept(store,EVE,id);
            assertEquals(0,read(store,EVE,id).getJSONArray("messages").length());
            String others=store.others(ALICE,id,PLAYERS);
            for (String who : new String[]{BOB,CAROL,EVE}) assertTrue(others,others.contains(PLAYERS.get(who)));
            assertFalse(others,others.contains(PLAYERS.get(ALICE)));
            assertTrue(store.mutate(ALICE,"Alice",op("kick").put("id",id).put("member",CAROL),PLAYERS).optBoolean("ok"));
            assertTrue(read(store,CAROL,id).has("error"));
        } finally { cleanup(dir); }
    }

    @Test public void preferencesBlockRequestsAndUnknownNonMembersCannotCreate() throws Exception {
        Path dir=Files.createTempDirectory("solar-private-prefs");
        try {
            PrivateMessageStore store=new PrivateMessageStore(dir.resolve("messages.json"));
            assertTrue(store.mutate(BOB,"Bob",op("prefs").put("allowRequests",false),PLAYERS).optBoolean("ok"));
            JSONObject req=op("create").put("members",new JSONArray().put(BOB));
            assertTrue(store.mutate(ALICE,"Alice",req,PLAYERS).has("error"));
            assertFalse(store.list(BOB,PLAYERS).getBoolean("allowRequests"));
            assertTrue(store.mutate(BOB,"Bob",op("prefs").put("allowRequests",true),PLAYERS).optBoolean("ok"));
            assertTrue(store.mutate(BOB,"Bob",op("block").put("member",ALICE),PLAYERS).optBoolean("ok"));
            assertTrue(store.mutate(ALICE,"Alice",req,PLAYERS).has("error"));
            assertTrue(store.mutate(BOB,"Bob",op("unblock").put("member",ALICE),PLAYERS).optBoolean("ok"));
            assertTrue(store.mutate(ALICE,"Alice",req,PLAYERS).optBoolean("ok"));
            assertTrue(store.mutate("55555555-5555-5555-5555-555555555555","Not a member",req,PLAYERS).has("error"));
            assertTrue(store.list("55555555-5555-5555-5555-555555555555",PLAYERS).has("error"));
            assertTrue(store.mutate(ALICE,"Alice",op("create").put("members",new JSONArray().put(EVE).put(EVE)),PLAYERS).has("error"));
        } finally { cleanup(dir); }
    }

    private static void cleanup(Path dir) throws Exception {
        try(java.util.stream.Stream<Path> files=Files.walk(dir)) {
            for(Path p:files.sorted(Comparator.reverseOrder()).toList()) Files.deleteIfExists(p);
        }
    }
}
