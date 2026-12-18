package net.notaglitch.SolarSim;

import android.content.Context;
import android.graphics.Canvas;
import android.view.KeyEvent;
import android.view.MotionEvent;
import org.junit.Test;
import static org.junit.Assert.*;

public class GamePauseMenuTest {
    private static SimView view() {
        SimView v = new SimView(new Context());
        v.desktopSetSize(1280,720);
        v.screen=0;
        return v;
    }
    private static void tapAction(SimView v,int index) {
        android.graphics.RectF rect=v.gamePauseActionBounds(index);
        float x=rect.centerX(),y=rect.centerY();
        v.onTouchEvent(MotionEvent.obtainPointer(MotionEvent.ACTION_DOWN,x,y));
        v.onTouchEvent(MotionEvent.obtainPointer(MotionEvent.ACTION_UP,x,y));
    }

    @Test public void singleplayerPausesAndResumesWithoutOverridingPreviousPause() {
        SimView v=view();
        v.paused=false;
        v.openGamePauseMenu();
        assertTrue(v.gamePauseMenu);
        assertTrue(v.paused);
        assertEquals(0,v.screen);
        v.onTouchEvent(MotionEvent.obtainPointer(MotionEvent.ACTION_DOWN,1f,1f));
        v.onTouchEvent(MotionEvent.obtainPointer(MotionEvent.ACTION_UP,1f,1f));
        assertTrue("background click must not close menu",v.gamePauseMenu);
        assertTrue(v.onBack());
        assertFalse(v.gamePauseMenu);
        assertFalse("unpaused game must resume",v.paused);

        v.paused=true;
        v.openGamePauseMenu();
        tapAction(v,0);
        assertFalse(v.gamePauseMenu);
        assertTrue("pre-existing pause state must survive",v.paused);
    }

    @Test public void optionsReturnsToInGameMenu() {
        SimView v=view();
        v.openGamePauseMenu();
        tapAction(v,3); // Options, after Friends & Messages
        assertEquals(4,v.screen);
        assertFalse(v.gamePauseMenu);
        assertTrue(v.gamePauseReturnFromOptions);
        v.onBack();
        assertEquals(0,v.screen);
        assertTrue(v.gamePauseMenu);
        assertTrue(v.paused);
        tapAction(v,0);
        assertFalse(v.gamePauseMenu);
        assertFalse(v.paused);
    }

    @Test public void shortcutsAndWheelDoNotModifyBackgroundThroughMenu() {
        SimView v=view();
        v.zoom=1.0d;
        v.openGamePauseMenu();
        assertTrue(v.pc.generic(MotionEvent.obtainScroll(100,100,-4f)));
        assertEquals(1.0d,v.zoom,0.000001d);
        assertTrue(v.pc.key(KeyEvent.KEYCODE_SPACE,null,true));
        assertTrue(v.paused);
        assertTrue(v.pc.key(KeyEvent.KEYCODE_ESCAPE,null,true));
        assertFalse(v.gamePauseMenu);
        assertFalse(v.paused);
    }

    private static SimView inServer(int w,int h,boolean host,String code,String relayCode) throws Exception {
        SimView v=view();
        v.dp=h/720f; // what the window does for its height
        v.desktopSetSize(w,h);
        java.lang.reflect.Constructor<Net> made=Net.class.getDeclaredConstructor(boolean.class,String.class,String.class);
        made.setAccessible(true);
        Net net=made.newInstance(host,code,"Tester");
        net.relayCode=relayCode;
        v.galaxy=new Galaxy("CodeTest",21L,0,50,15,1,Galaxy.GEN);
        v.currentSystem=v.galaxy.systems.get(0);
        v.coop=new Coop(v,net);
        v.coop.started=true;
        return v;
    }
    private static void tap(SimView v,android.graphics.RectF r) {
        v.onTouchEvent(MotionEvent.obtainPointer(MotionEvent.ACTION_DOWN,r.centerX(),r.centerY()));
        v.onTouchEvent(MotionEvent.obtainPointer(MotionEvent.ACTION_UP,r.centerX(),r.centerY()));
    }
    private static void shot(SimView v,String name) throws Exception {
        java.awt.image.BufferedImage img=new java.awt.image.BufferedImage(v.getWidth(),v.getHeight(),java.awt.image.BufferedImage.TYPE_INT_RGB);
        v.desktopDraw(new Canvas(img.createGraphics()));
        java.io.File f=new java.io.File("build/code-shots/"+name+".png");
        f.getParentFile().mkdirs();
        javax.imageio.ImageIO.write(img,"png",f);
    }

    @Test public void serverCodeIsHiddenUntilTheEyeIsTapped() throws Exception {
        SimView v=inServer(1280,720,false,"ABCDEF",null);
        v.openGamePauseMenu();
        tapAction(v,2);
        assertTrue(v.gamePausePlayers);
        assertEquals("###-###",v.serverCodeText());
        shot(v,"hidden");
        tap(v,v.gamePauseRosterButton(3));
        assertTrue("the eye must not leave the player list",v.gamePausePlayers);
        assertEquals("ABC-DEF",v.serverCodeText());
        shot(v,"shown");
        tap(v,v.gamePauseRosterButton(3));
        assertEquals("###-###",v.serverCodeText());
        // showing it once must not leave it showing the next time
        tap(v,v.gamePauseRosterButton(3));
        tap(v,v.gamePauseRosterButton(0));
        assertFalse(v.gamePausePlayers);
        tapAction(v,2);
        assertEquals("###-###",v.serverCodeText());
    }

    @Test public void hostSeesBothCodesOnlyInThePlayerList() throws Exception {
        SimView v=inServer(1280,720,true,"4821","ABCDEF");
        assertEquals("###-###  ·  Wi-Fi ####",v.serverCodeText());
        v.codeShown=true;
        assertEquals("ABC-DEF  ·  Wi-Fi 4821",v.serverCodeText());
        for(String s:new String[]{v.coop.hud(),v.coop.details()}) {
            assertFalse(s,s.contains("ABC-DEF"));
            assertFalse(s,s.contains("4821"));
        }
        v.openGamePauseMenu();
        tapAction(v,2);
        tap(v,v.gamePauseRosterButton(3));
        shot(v,"host");
        v.closeGamePauseMenu();
        v.screen=1;v.rosterMenu=true;v.codeShown=false;
        shot(v,"title-hidden");
        v.codeShown=true;
        shot(v,"title-shown");
    }
}
