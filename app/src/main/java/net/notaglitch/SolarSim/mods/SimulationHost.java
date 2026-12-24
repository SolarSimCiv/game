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

    /** the one open now */
    final class Current {
        private Current() {}
        private static volatile SimulationHost host;
        public static void set(SimulationHost h) { host = h; }
        /** null when no galaxy is open, or mods have no say in it */
        public static SimulationHost get() {
            SimulationHost h = host;
            return h != null && h.open() ? h : null;
        }
        public static Optional<GalaxyHandle> galaxy() { return Optional.ofNullable(get()).map(SimulationHost::galaxy); }
        public static Optional<EmpireHandle> empire() { return Optional.ofNullable(get()).map(SimulationHost::empire); }
    }
}
