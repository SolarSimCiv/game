package net.notaglitch.SolarSim.mods;

import java.util.Optional;
import net.notaglitch.solarsim.api.sim.EmpireHandle;
import net.notaglitch.solarsim.api.sim.GalaxyHandle;

/** The open galaxy as mods see it. */
public interface SimulationHost {
    GalaxyHandle galaxy();
    EmpireHandle empire();
    boolean authoritative();
    /** false once the galaxy has been closed */
    boolean open();
    /** the owner of the replacement in use for a system, or null */
    String replacedBy(String systemId);
    void schedule(String mod, String task, double day, double every);
    boolean unschedule(String mod, String task);
    java.util.Map<String, Double> scheduled(String mod);
    net.notaglitch.solarsim.api.sim.SimRandom random(String mod, String stream);
    /** why a mod's metadata can't be used in this galaxy, or null */
    String stateProblem(String mod);
    /** a short message for the player, or for everyone in the game */
    void say(String text, boolean everyone);

    /** the one open now */
    final class Current {
        private Current() {}
        private static volatile SimulationHost host;
        public static void set(SimulationHost h) { host = h; }
        /** @return the one before */
        public static SimulationHost swap(SimulationHost h) {
            SimulationHost was = host;
            host = h;
            return was;
        }
        /** null when no galaxy is open, or mods have no say in it */
        public static SimulationHost get() {
            SimulationHost h = host;
            return h != null && h.open() ? h : null;
        }
        public static Optional<GalaxyHandle> galaxy() { return Optional.ofNullable(get()).map(SimulationHost::galaxy); }
        public static Optional<EmpireHandle> empire() { return Optional.ofNullable(get()).map(SimulationHost::empire); }
    }
}
