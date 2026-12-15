package net.notaglitch.SolarSim;
import org.junit.Test;
import static org.junit.Assert.*;

public class ChatChannelsTest {
    @Test public void allowsOnlyPublicOrAllianceGameChannels() {
        for (String key : ChatChannels.KEYS)
            assertEquals(key, ChatChannels.channel(key.toUpperCase(java.util.Locale.ROOT)));
        assertNull(ChatChannels.channel("dm"));
        assertNull(ChatChannels.channel("group"));
        assertNull(ChatChannels.channel("admin"));
        assertNull(ChatChannels.fromClient("dm\thello"));
        assertNull(ChatChannels.fromClient("global"));
    }
    @Test public void serverControlsSenderAndSanitizesUntrustedText() {
        ChatChannels.Packet p = ChatChannels.fromClient("alliance\t\tMegan\nHello");
        assertNotNull(p);
        assertEquals(-1, p.sender);
        assertEquals("alliance", p.channel);
        assertEquals("Megan Hello", p.text.replaceAll(" +", " "));
        ChatChannels.Packet fromServer = ChatChannels.fromHost(
                ChatChannels.hostWire(7, p.channel, p.text));
        assertNotNull(fromServer);
        assertEquals(7, fromServer.sender);
        assertEquals("alliance", fromServer.channel);
        assertNull(ChatChannels.fromHost("-1\tglobal\tbad"));
        assertNull(ChatChannels.fromHost("seven\tglobal\tbad"));
        assertNull(ChatChannels.fromClient("trading\t\t\n "));
        assertTrue(ChatChannels.clean("x".repeat(2000)).length() <= ChatChannels.MAX_CHARS);
        // Never split a Unicode surrogate pair at the message limit.
        assertEquals(511, ChatChannels.clean("a".repeat(511) + "🚀").length());
    }
}
