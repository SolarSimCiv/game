package net.notaglitch.SolarSim;

/**
 * Every test starts from the game as players get it: all switches on. Robolectric runs many test classes in one JVM,
 * so a switch one test turns off would otherwise stay off for the next. A test that needs something off for a clean
 * measurement turns it off itself, after this reset.
 */
final class TestDefaults {
    private TestDefaults() {
    }

    static void reset() {
        Civ.recipesOn = true;
        CivView.flaresOn = true;
        CivView.starEventsOn = true;
        CivView.visitorsOn = true;
        CivView.collisionsOn = true;
        CivView.tradersOn = true;
        CivView.sistersOn = true;
        CivView.rivalsOn = true;
        CivView.overGuardOn = true;
        CivView.freeAim = true;
        CivView.snapEnabled = true;
        Galaxy.FORCE_SOL = false;
        Galaxy.SPECIALS = true;
        Sfx.enabled = true;
        SimView.discordJoin = false;
    }
}
