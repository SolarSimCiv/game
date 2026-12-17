package net.notaglitch.launcher;

import org.json.JSONArray;
import org.json.JSONObject;
import org.junit.Test;
import static org.junit.Assert.*;

public class LauncherMessagesTest {
    @Test public void recipientsRequireDistinctExactNames() {
        assertEquals(1, LauncherMessages.recipients("AlicePilot").size());
        assertEquals(2, LauncherMessages.recipients("AlicePilot,BobPilot").size());
        assertTrue(LauncherMessages.recipients("AlicePilot,alicepilot").isEmpty());
        assertTrue(LauncherMessages.recipients("AlicePilot,").isEmpty());
        assertTrue(LauncherMessages.recipients("../secret").isEmpty());
        assertTrue(LauncherMessages.recipients("a").isEmpty());
        assertTrue(LauncherMessages.recipients(null).isEmpty());
        assertTrue(LauncherMessages.recipients("a1,a2,a3,a4,a5,a6,a7,a8").isEmpty());
    }

    @Test public void onlyBackendConversationIdsAreAccepted() {
        assertTrue(LauncherMessages.validConversation("550e8400-e29b-41d4-a716-446655440000"));
        assertFalse(LauncherMessages.validConversation("550e8400-e29b-41d4-a716-446655440000?evil"));
        assertFalse(LauncherMessages.validConversation("../../../etc"));
        assertFalse(LauncherMessages.validConversation(""));
        assertFalse(LauncherMessages.validConversation(null));
    }

    @Test public void directAndGroupConversationsUseCorrectTitles() {
        JSONArray members=new JSONArray()
            .put(new JSONObject().put("id","self").put("name","Myself"))
            .put(new JSONObject().put("id","other").put("name","SecondPilot"));
        JSONObject direct=new JSONObject().put("type","direct").put("members",members);
        assertEquals("SecondPilot",LauncherMessages.conversationTitle(direct,"self"));
        JSONObject group=new JSONObject().put("type","group").put("title","Allied pilots");
        assertEquals("Allied pilots",LauncherMessages.conversationTitle(group,"self"));
        group.put("title","<html><img src=\"https://invalid.example/spy\">");
        assertTrue(LauncherMessages.conversationTitle(group,"self").startsWith(" <html>"));
    }

    @Test public void unloadedInboxIsNotShownAsEmpty() {
        assertTrue(LauncherMessages.emptyText(null).startsWith("Loading"));
        assertEquals("No conversations yet.",LauncherMessages.emptyText(new JSONArray()));
    }

    @Test public void messageHistoryIsTextNotHtml() {
        assertEquals("No messages yet.",LauncherMessages.historyText(new JSONArray()));
        JSONArray messages=new JSONArray()
            .put(new JSONObject().put("name","Alice").put("text","Hello"))
            .put(new JSONObject().put("name","Bob").put("text","<script>alert(1)</script>"));
        assertEquals("Alice:\nHello\n\nBob:\n<script>alert(1)</script>",
                     LauncherMessages.historyText(messages));
    }
}
