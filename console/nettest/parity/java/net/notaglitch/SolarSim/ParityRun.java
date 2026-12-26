package net.notaglitch.SolarSim;

import net.notaglitch.SolarSim.mods.ModManager;

/** Sixty days of a galaxy with the parity mod, step by step the same in a JVM test and in the console game. */
final class ParityRun {
    private ParityRun() {}

    /** prints lines that begin with "[Mod:parity]" and "[parity]" */
    static void run(SimView v) {
        v.galaxy = new Galaxy("Parity", 4242, 0, 100, 50, 1);
        Galaxy.StarSys sys = null;
        Galaxy.Planet home = null;
        for (Galaxy.StarSys s : v.galaxy.systems) if (home == null && s.kind == Galaxy.K_SUN) home = CivView.ensureHome(sys = s, null, Civ.SP_TERRESTRIAL);
        Civ civ = v.civ = Civ.found(sys.index, sys.name, home.name, home.type, Civ.SP_TERRESTRIAL);
        v.currentSlot = 7;
        civ.modState.gameMode = "parity:trial";
        var registry = ModManager.get().registries();
        for (var p : registry.overrideProposals()) registry.approveOverride(civ.modState, p);
        v.modsLoaded(true);
        for (int d = 1; d <= 60; d++) {
            civ.day = d;
            ModManager.get().fireRuleTrigger("day_elapsed", d, null, null, ModWatch.speciesId(civ), civ.modState, true, s -> {}, s -> {});
            Quests.day(civ, v.galaxy, d);
            SimHooks.tick(v, civ, true);
            ModManager.get().refreshEffects(civ.modState, civ.fx, true);
            if (d % 15 == 0) System.out.println("[parity] " + d + " upkeep " + civ.hooks.upkeep(40)
                    + " kept " + new java.util.TreeMap<>(civ.modState.metadata)
                    + " streams " + new java.util.TreeMap<>(civ.modState.streams) + " techs " + new java.util.TreeSet<>(civ.modState.unlockedTechs));
        }
        SimHooks.leave(civ);
    }
}
