package net.notaglitch.SolarSim.gamepad;

import org.junit.Assume;
import org.junit.Test;
import static org.junit.Assert.*;

/** A pretend controller inside SDL: the native library works on this system, from plugging in to unplugging. */
public class DesktopGamepadsTest {
    private static DesktopGamepads.Event next(DesktopGamepads pads, int what) throws Exception {
        long until = System.currentTimeMillis() + 10000;
        while (System.currentTimeMillis() < until) {
            DesktopGamepads.Event e = pads.drain();
            if (e == null) Thread.sleep(5);
            else if (e.what() == what) return e;
        }
        throw new AssertionError("nothing happened: " + what);
    }

    /** the pretend one, not a real controller that happens to be plugged in */
    private static DesktopGamepads.Event pretend(DesktopGamepads pads) throws Exception {
        DesktopGamepads.Event e;
        do e = next(pads, DesktopGamepads.CONNECTED); while (!"Pretend controller".equals(e.name()));
        return e;
    }

    @Test public void aControllerComesPressesAndGoes() throws Exception {
        boolean there = DesktopGamepads.load();
        if (Boolean.getBoolean("solarsim.gamepad.required")) assertTrue("the controller library must load here", there);
        Assume.assumeTrue("no controller library built", there);
        DesktopGamepads pads = new DesktopGamepads();
        pads.open();
        try {
            pads.later(() -> DesktopGamepads.pretendPlug(0x1234, 0x5678));
            DesktopGamepads.Event in = pretend(pads);
            assertEquals(0x12345678, in.a());
            pads.later(() -> DesktopGamepads.pretendButton(0, true));
            DesktopGamepads.Event press = next(pads, DesktopGamepads.BUTTON);
            assertEquals(in.id(), press.id());
            assertEquals(0, press.a());
            assertEquals(1, press.b());
            pads.later(() -> DesktopGamepads.pretendButton(0, false));
            assertEquals(0, next(pads, DesktopGamepads.BUTTON).b());
            pads.later(() -> DesktopGamepads.pretendAxis(1, -20000));
            DesktopGamepads.Event axis = next(pads, DesktopGamepads.AXIS);
            while (axis.a() != 1) axis = next(pads, DesktopGamepads.AXIS);
            assertTrue(axis.b() < -19000);
            pads.later(DesktopGamepads::pretendUnplug);
            assertEquals(in.id(), next(pads, DesktopGamepads.DISCONNECTED).id());
        } finally {
            pads.close();
        }
    }
}
