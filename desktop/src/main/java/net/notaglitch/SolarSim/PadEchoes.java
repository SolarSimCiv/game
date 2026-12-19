package net.notaglitch.SolarSim;

import java.util.ArrayDeque;
import java.util.function.LongSupplier;

/**
 * While Steam runs it can also press keys, click and scroll for whatever a controller does. The game hears the controller
 * itself, so those copies would do everything twice and keep switching to the keyboard and back. Keys and the mouse used
 * right when the controller is are taken for copies and dropped. A copy can arrive first: while the controller is in
 * charge, keys and the mouse wait a moment to see whether the controller follows.
 */
final class PadEchoes {
    static final int WAIT_MS = 120;
    private static final boolean LOG = Boolean.getBoolean("solarsim.debug.controllers");

    private final SimView sim;
    private final Runnable readPads;
    private final LongSupplier millis;
    private final ArrayDeque<Runnable> waiting = new ArrayDeque<>();
    private long until;
    private boolean replaying;

    PadEchoes(SimView sim, Runnable readPads, LongSupplier millis) {
        this.sim = sim;
        this.readPads = readPads;
        this.millis = millis;
    }

    /** true when the press, click or turn of the wheel must not be acted on now; {@code again} does it later if it was real */
    boolean hold(String what, Runnable again) {
        if (replaying) return false;
        if (waiting.isEmpty()) {
            if (sim.controls.mode != Controls.PAD) return false;
            readPads.run();
            if (sim.controls.mode != Controls.PAD) return false; // it was just unplugged
            if (sim.pad.busy()) {
                drop(what);
                return true;
            }
            until = millis.getAsLong() + WAIT_MS;
        }
        waiting.add(again);
        return true;
    }

    /** for what only ends or goes on with something: it waits behind what is waiting, and is never dropped by itself */
    boolean follow(Runnable again) {
        if (replaying || waiting.isEmpty()) return false;
        waiting.add(again);
        return true;
    }

    /** a typed character follows its key: when the controller is in charge and no key is waiting, that key was a copy */
    boolean typed(Runnable again) {
        return !replaying && (follow(again) || sim.controls.mode == Controls.PAD);
    }

    /** once a frame, after the controllers were read */
    void settle() {
        if (waiting.isEmpty()) return;
        if (sim.controls.mode == Controls.PAD && sim.pad.busy()) {
            drop(waiting.size() + " waiting");
            return;
        }
        if (millis.getAsLong() < until) return;
        replaying = true;
        try {
            for (Runnable r; (r = waiting.poll()) != null; ) r.run();
        } finally {
            replaying = false;
        }
    }

    void clear() {
        waiting.clear();
    }

    private void drop(String what) {
        waiting.clear();
        sim.pc.release(); // a real key held since before the controller took over could lose its release here
        if (LOG) System.out.println("[Controllers] ignored a copy: " + what);
    }
}
