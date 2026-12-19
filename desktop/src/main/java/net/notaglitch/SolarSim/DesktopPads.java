package net.notaglitch.SolarSim;

import net.notaglitch.SolarSim.gamepad.DesktopGamepads;

/** Hands what SDL's controllers do to the game's own controller input, on the UI thread. */
final class DesktopPads {
    /** SDL's buttons in its order, by position. The guide button belongs to the system */
    private static final int[] BUTTONS = {Controls.A, Controls.B, Controls.X, Controls.Y, Controls.VIEW, 0, Controls.MENU, Controls.LS, Controls.RS,
            Controls.LB, Controls.RB, Controls.UP, Controls.DOWN, Controls.LEFT, Controls.RIGHT, Controls.MISC,
            Controls.P1, Controls.P2, Controls.P3, Controls.P4, Controls.TOUCHPAD};
    /** SDL's gamepad types, for controllers of other makers that act like a known one */
    private static final String[] TYPES = {null, null, "xbox360", "xboxone", "ps3", "ps4", "ps5", "switch", "switch", "switch", "switch", null, "steam"};

    private final SimView sim;
    private final DesktopGamepads sdl = new DesktopGamepads();

    DesktopPads(SimView sim) {
        this.sim = sim;
    }

    void open() {
        sdl.open();
    }

    void close() {
        sdl.close();
    }

    /** once a frame. Without focus only comings and goings count: the player is using another window */
    void update(boolean focused) {
        for (DesktopGamepads.Event e; (e = sdl.drain()) != null; ) take(e, focused);
    }

    void take(DesktopGamepads.Event e, boolean focused) {
        switch (e.what()) {
            case DesktopGamepads.CONNECTED -> {
                int vendor = e.a() >>> 16, product = e.a() & 0xFFFF;
                String family = Controls.familyOf(vendor, product, e.name());
                boolean known = vendor == 0x045E || vendor == 0x054C || vendor == 0x057E || vendor == 0x28DE || vendor == 0x0B05;
                if (!known && family.equals("xboxseries") && e.b() >= 0 && e.b() < TYPES.length && TYPES[e.b()] != null) family = TYPES[e.b()];
                sim.pad.connect(e.id(), family, e.name());
                System.out.printf("[Controllers] %s (%04x:%04x) connected%n", e.name(), vendor, product);
            }
            case DesktopGamepads.DISCONNECTED -> sim.pad.disconnect(e.id());
            case DesktopGamepads.BUTTON -> {
                if (e.a() >= 0 && e.a() < BUTTONS.length && (focused || e.b() == 0)) sim.pad.button(e.id(), BUTTONS[e.a()], e.b() != 0);
            }
            case DesktopGamepads.AXIS -> {
                if (focused) sim.pad.axis(e.id(), e.a(), Math.max(-1f, e.b() / 32767f));
            }
            default -> { }
        }
    }
}
