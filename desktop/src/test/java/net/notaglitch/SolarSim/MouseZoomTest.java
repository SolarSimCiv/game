package net.notaglitch.SolarSim;

import android.view.MotionEvent;
import org.junit.Test;
import static org.junit.Assert.*;

/** Regression: scroll-down and scroll-up must move the camera in opposite directions. */
public final class MouseZoomTest {
    @Test public void wheelZoomChangesScaleInBothDirections() {
        SimView view = new SimView(new android.content.Context());
        view.screen = 0;
        view.follow = true;
        view.zoom = 1.0d;
        float x = 300f, y = 220f;
        PcInput input = view.pc;
        assertTrue(input.generic(MotionEvent.obtainScroll(x,y,1f)));
        assertTrue("scroll-up should zoom in",view.zoom>1.0d);
        double enlarged=view.zoom;
        assertTrue(input.generic(MotionEvent.obtainScroll(x,y,-1f)));
        assertTrue("scroll-down should zoom out",view.zoom<enlarged);
        assertEquals("inverse wheel events should round-trip",1.0d,view.zoom,0.00001);
    }
    @Test public void followedBodyRemainsCenteredDuringZoom() {
        SimView view = new SimView(new android.content.Context());
        view.screen=0;
        view.follow=true;
        view.zoom=1.0d;
        view.camX=18.0d;
        view.camY=-4.0d;
        view.pc.zoomAt(0.5f,100f,150f);
        assertEquals(0.5d,view.zoom,0.00001);
        assertEquals(18.0d,view.camX,0.00001);
        assertEquals(-4.0d,view.camY,0.00001);
    }
}
