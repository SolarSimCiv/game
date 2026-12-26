package net.notaglitch.SolarSim;

import net.notaglitch.SolarSim.mods.ModManager;

/** What only mods in Java can do, where their code can run. Every platform has the rest, in {@link ModSimulation}. */
public final class ModJava {
    private ModJava() {}

    /** null takes it away */
    public static void install(ModManager mgr) {
        ModPlayers.install(mgr);
        WorldGen.coder = mgr == null ? null : (def, g) -> ModWorldGen.run(mgr, def, g);
        ModSimulation.install(mgr);
    }
}
