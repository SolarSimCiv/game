package net.notaglitch.SolarSim;

import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.view.MotionEvent;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.Robolectric;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.annotation.Config;
import org.robolectric.annotation.GraphicsMode;
import org.robolectric.shadows.ShadowLooper;
import java.io.FileOutputStream;

import static org.junit.Assert.*;

/**
 * The bottom-left chat in a real two-phone co-op game: the icon, the closed chat's floating
 * lines, opening it on Global, switching tabs, "/" commands answered only to the sender, the
 * idle fade, the galaxy map, and the social popover reached only from the pause menu.
 * Screenshots land in build/test-output/shots/chat_*.png.
 */
@RunWith(RobolectricTestRunner.class)
@Config(sdk = 35, manifest = Config.NONE, qualifiers = "w411dp-h891dp-xxhdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
public class ChatOverlayTest {
    static final String D = "build/test-output/shots/";
    SimView va, vb;
    Bitmap ba, bb;
    long t = 0;

    SimView make() {
        MainActivity a = Robolectric.buildActivity(MainActivity.class).setup().get();
        SimView v = (SimView) ((android.view.ViewGroup) a.findViewById(android.R.id.content)).getChildAt(0);
        v.measure(android.view.View.MeasureSpec.makeMeasureSpec(1080, 1073741824),
                android.view.View.MeasureSpec.makeMeasureSpec(2340, 1073741824));
        v.layout(0, 0, 1080, 2340);
        return v;
    }

    void frames(int n) {
        for (int i = 0; i < n; i++) {
            ShadowLooper.idleMainLooper();
            va.draw(new Canvas(ba));
            vb.draw(new Canvas(bb));
        }
    }

    void pump(long ms) throws Exception {
        long end = System.currentTimeMillis() + ms;
        while (System.currentTimeMillis() < end) {
            frames(1);
            Thread.sleep(15);
        }
    }

    void shot(SimView v, Bitmap b, String name) throws Exception {
        v.draw(new Canvas(b));
        new java.io.File(D).mkdirs();
        try (FileOutputStream f = new FileOutputStream(D + name + ".png")) {
            b.compress(Bitmap.CompressFormat.PNG, 100, f);
        }
    }

    void ev(SimView v, int a, float x, float y) {
        t += 16;
        MotionEvent e = MotionEvent.obtain(0, t, a, x, y, 0);
        v.onTouchEvent(e);
        e.recycle();
    }

    void touch(SimView v, android.graphics.RectF r) {
        frames(1);
        ev(v, MotionEvent.ACTION_DOWN, r.centerX(), r.centerY());
        ev(v, MotionEvent.ACTION_UP, r.centerX(), r.centerY());
        frames(1);
    }

    SimView.Btn find(SimView v, int id) {
        for (int i = 0; i < v.uiN; i++) if (v.ui.get(i).id == id) return v.ui.get(i);
        return null;
    }

    void tap(SimView v, int id) {
        frames(1);
        SimView.Btn x = find(v, id);
        if (x == null) throw new RuntimeException("no button " + id);
        ev(v, 0, x.r.centerX(), x.r.centerY());
        ev(v, 1, x.r.centerX(), x.r.centerY());
        frames(1);
    }

    static boolean logHas(Hub hub, String text) {
        for (Hub.Feed f : hub.chatLog) if (f.text != null && f.text.contains(text)) return true;
        return false;
    }

    @Test
    public void chatAtTheBottomLeft() throws Exception {
        TestDefaults.reset();
        CivView.flaresOn = false;
        CivView.tradersOn = false;
        CivView.starEventsOn = false;
        va = make();
        vb = make();
        ba = Bitmap.createBitmap(1080, 2340, Bitmap.Config.ARGB_8888);
        bb = Bitmap.createBitmap(1080, 2340, Bitmap.Config.ARGB_8888);
        frames(3);
        SimView a = va, b = vb;
        tap(a, SimView.U_T_MULTI);
        tap(a, SimView.U_T_HOST);
        tap(a, SimView.U_T_HOST_NEW);
        a.cSeed = 7919 * 4;
        a.cDirty = true;
        tap(a, SimView.U_C_CREATE);
        frames(5);
        tap(a, CivView.C_TUT_SKIP);
        a.selected = null;
        frames(2);
        b.joinCode(a.coop.net.code);
        long t0 = System.currentTimeMillis();
        while ((b.coop == null || !b.coop.started) && System.currentTimeMillis() - t0 < 20000) pump(100);
        assertTrue("joined", b.coop != null && b.coop.started);
        if (b.civ.tutStep >= 0) { b.civ.tutStep = -1; }
        b.selected = null;
        frames(3);
        Hub hb = b.civView.hub, ha = a.civView.hub;

        // the chat shows in play: an icon at the bottom left, and no chat button in the top bar
        assertTrue("chat drawn", hb.chatShown);
        assertTrue("bottom left", hb.chatIcon.left < 200 && hb.chatIcon.bottom > 2340 / 2f);
        assertTrue("touch-sized", hb.chatIcon.width() >= 44 * b.dp && hb.chatIcon.height() >= 44 * b.dp);
        assertNull("no avatar in play", find(b, SimView.U_T_SOCIAL));
        assertEquals("starts on Global", 0, hb.chatChannelIndex);

        // messages: they float above the closed chat for a while
        ha.say("Welcome! Meet me at the core");
        pump(600);
        hb.chatChannelIndex = 1;
        hb.say("Selling volatiles, anyone?");
        hb.chatChannelIndex = 0;
        pump(600);
        assertTrue(logHas(hb, "Welcome!"));
        assertTrue(logHas(ha, "Selling volatiles"));
        shot(b, bb, "chat_peek");

        // open it: Global, with the history and the input line
        touch(b, hb.chatIcon);
        assertTrue("opened", hb.floatingChatOpen);
        assertEquals(0, hb.chatChannelIndex);
        frames(2);
        shot(b, bb, "chat_open_global");

        // commands: answered to the sender only, never broadcast as chat
        hb.say("/help");
        pump(600);
        assertTrue("help answered", logHas(hb, "Commands:"));
        assertTrue(logHas(hb, "/players"));
        hb.say("/nonsense now");
        pump(600);
        assertTrue(logHas(hb, "Unknown command /nonsense"));
        assertFalse("the host never sees a command as chat", logHas(ha, "/help") || logHas(ha, "/nonsense"));
        ha.say("/players");
        pump(300);
        assertTrue("the phone host answers its own", logHas(ha, "players:"));
        frames(2);
        shot(b, bb, "chat_commands");

        // typing happens in the chat itself, as in Minecraft: no box, the input line is the field
        touch(b, hb.chatInput);
        assertTrue("typing in place", hb.typingChat());
        assertTrue("no separate box", b.prompt.inline);
        b.prompt.insert("Hello from the line");
        frames(2);
        shot(b, bb, "chat_typing_inline");
        touch(b, hb.chatTabs[0]); // a tab can be chosen mid-message
        assertTrue("still typing after choosing a tab", hb.typingChat());
        b.prompt.ok(); // Enter
        pump(600);
        assertTrue("sent", logHas(ha, "Hello from the line"));
        assertFalse("the line is put away after sending", hb.typingChat());
        // the "/" key starts a command in the line; a tap anywhere but the chat puts the line away
        touch(b, hb.chatSlash);
        assertTrue(hb.typingChat());
        assertEquals("/", b.prompt.value());
        float away = hb.chatPanel.top - 60 * b.dp;
        ev(b, MotionEvent.ACTION_DOWN, 540, away);
        ev(b, MotionEvent.ACTION_UP, 540, away);
        assertFalse("tapping away puts the line down", hb.typingChat());
        assertNull(b.prompt);
        assertFalse("nothing was sent", logHas(ha, "Unknown command /") );
        // switch tabs by touch: Trading shows the trading line
        touch(b, hb.chatTabs[1]);
        assertEquals(1, hb.chatChannelIndex);
        frames(2);
        shot(b, bb, "chat_trading_tab");

        // left alone it fades to a quarter; a touch brings it back
        hb.chatWake = android.os.SystemClock.uptimeMillis() - 20000;
        assertEquals(0.25f, hb.chatAlpha(android.os.SystemClock.uptimeMillis()), 0.01f);
        frames(1);
        shot(b, bb, "chat_faded");
        ev(b, MotionEvent.ACTION_DOWN, hb.chatPanel.centerX(), hb.chatPanel.centerY());
        ev(b, MotionEvent.ACTION_UP, hb.chatPanel.centerX(), hb.chatPanel.centerY());
        assertEquals(1f, hb.chatAlpha(android.os.SystemClock.uptimeMillis()), 0.001f);
        // a new message wakes it too
        hb.chatWake = android.os.SystemClock.uptimeMillis() - 20000;
        ha.say("Back on Global");
        pump(500);
        assertEquals(1f, hb.chatAlpha(android.os.SystemClock.uptimeMillis()), 0.001f);
        assertEquals("unread on Global while reading Trading", 1, hb.chatUnread[0]);

        // the galaxy map has the chat as well, above the galaxy card
        touch(b, hb.chatIcon); // close it
        assertFalse(hb.floatingChatOpen);
        b.openGalaxy();
        b.gSel = null;
        frames(3);
        assertTrue("chat on the galaxy map", hb.chatShown);
        assertTrue("above the galaxy card", hb.chatIcon.bottom <= b.galCard.top);
        touch(b, hb.chatIcon);
        frames(2);
        shot(b, bb, "chat_galaxy");
        touch(b, hb.chatIcon);
        b.galaxyOpen = false;
        frames(2);

        // the social popover opens from the pause menu only
        b.openGamePauseMenu();
        frames(1);
        shot(b, bb, "chat_pause_menu");
        java.lang.reflect.Method act = SimView.class.getDeclaredMethod("gamePauseAction", int.class);
        act.setAccessible(true);
        act.invoke(b, 3);
        assertTrue(b.socialMenu);
        frames(2);
        shot(b, bb, "chat_social_from_pause");
        assertTrue(b.onBack());
        assertTrue(b.gamePauseMenu);
        b.closeGamePauseMenu();

        b.toTitle();
        pump(500);
        a.toTitle();
        pump(200);
    }
}
