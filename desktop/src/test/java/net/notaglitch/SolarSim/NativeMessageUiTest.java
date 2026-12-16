package net.notaglitch.SolarSim;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.RectF;
import android.view.MotionEvent;
import org.junit.Test;
import java.awt.Graphics2D;
import java.awt.image.BufferedImage;
import static org.junit.Assert.*;

public class NativeMessageUiTest {
    private static SimView create() {
        SimView v = new SimView(new Context());
        v.desktopSetSize(1280,720);
        v.screen=0;
        return v;
    }
    private static void render(SimView v) {
        BufferedImage img=new BufferedImage(1280,720,BufferedImage.TYPE_INT_ARGB);
        Graphics2D graphics=img.createGraphics();
        try{v.drawNativeMessages(new Canvas(graphics));}
        finally{graphics.dispose();}
    }
    @Test public void accountAuthenticationIsRequiredToOpenInbox() {
        SimView v=create();
        v.openNativeMessages();
        assertFalse(v.nativeMessagesOpen);
    }
    @Test public void nativeInboxConsumesClicksAndEscapesWithoutMovingGame() {
        SimView v=create();
        v.nativeMessagesOpen=true;
        v.nativeMessageSnapshot=new org.json.JSONObject("{\"conversations\":[],\"players\":[]}");
        render(v);
        float zoom=(float)v.zoom;
        v.onTouchEvent(MotionEvent.obtainPointer(MotionEvent.ACTION_DOWN,1f,1f));
        v.onTouchEvent(MotionEvent.obtainPointer(MotionEvent.ACTION_UP,1f,1f));
        assertTrue("Clicking outside cannot close or activate the game",v.nativeMessagesOpen);
        assertEquals(zoom,(float)v.zoom,.0001f);
        assertTrue(v.pc.generic(MotionEvent.obtainScroll(120,120,-6f)));
        assertEquals(zoom,(float)v.zoom,.0001f);
        assertTrue(v.onBack());
        assertFalse(v.nativeMessagesOpen);
        assertEquals(0,v.screen);
    }
    @Test public void inboxRendersOnlyAccountScopedConversationSnapshots() {
        SimView v=create();
        v.nativeMessagesOpen=true;
        v.receiveNativeMessages("{\"conversations\":[{\"id\":\"11111111-1111-1111-1111-111111111111\", \"title\":\"Direct messages\",\"pending\":true}],\"players\":[]}");
        assertEquals(1,v.nativeMessageSnapshot.optJSONArray("conversations").length());
        render(v);
        RectF hit=null;
        for(int i=0;i<v.uiN;i++){
            SimView.Btn button=v.ui.get(i);
            if(button.id==SimView.U_DM_CONVO_BASE){hit=button.r;break;}
        }
        assertNotNull(hit);
        v.onTouchEvent(MotionEvent.obtainPointer(MotionEvent.ACTION_DOWN,hit.centerX(),hit.centerY()));
        v.onTouchEvent(MotionEvent.obtainPointer(MotionEvent.ACTION_UP,hit.centerX(),hit.centerY()));
        assertEquals("11111111-1111-1111-1111-111111111111",v.nativeMessageSelected);
        v.receiveNativeMessages("{\"id\":\"11111111-1111-1111-1111-111111111111\",\"title\":\"Direct messages\",\"pending\":true,\"messages\":[]}");
        assertTrue(v.nativeMessageCurrent.optBoolean("pending"));
        render(v);
        assertTrue(v.onBack());
        assertFalse(v.nativeMessagesOpen);
    }

    @Test public void unifiedInboxPresentsGalaxyChannelsAndAccountConversations() {
        SimView v=create();
        v.nativeMessagesOpen=true;
        v.nativeMessageSnapshot=new org.json.JSONObject("{\"self\":\"0123456789abcdef0123456789abcdef\","
                +"\"conversations\":[{\"id\":\"11111111-1111-1111-1111-111111111111\","
                +"\"type\":\"direct\",\"title\":\"Direct messages\","
                +"\"members\":[{\"id\":\"0123456789abcdef0123456789abcdef\",\"name\":\"Me\"},"
                +"{\"id\":\"abcdef0123456789abcdef0123456789\",\"name\":\"Other\"}]}]}");
        render(v);
        int channelCount=0,privateCount=0;
        for(int i=0;i<v.uiN;i++) {
            int id=v.ui.get(i).id;
            if(id>=SimView.U_DM_CHANNEL_BASE && id<SimView.U_DM_CHANNEL_BASE+3) {
                channelCount++;
                assertTrue("Server-specific chat is disabled outside multiplayer",v.ui.get(i).off);
            }
            if(id==SimView.U_DM_CONVO_BASE)privateCount++;
        }
        assertEquals("Global, Trading, Alliance",3,channelCount);
        assertEquals(1,privateCount);
        assertEquals("Other",SimView.nativeConversationTitle(
                v.nativeMessageSnapshot.getJSONArray("conversations").getJSONObject(0),
                "0123456789abcdef0123456789abcdef"));
    }

    @Test public void dismissingInboxInvalidatesStaleAccountResponses() {
        SimView v=create();
        v.nativeMessagesOpen=true;
        v.nativeMessagesEpoch=3;
        v.closeNativeMessages();
        assertFalse(v.nativeMessagesOpen);
        assertEquals(4L,v.nativeMessagesEpoch);
        assertEquals(-1,v.nativeMessageChannel);
    }
}
