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
        tapAction(v,2);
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
}
