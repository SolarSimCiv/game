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
        Sites.on = true;
        RivalSupply.on = true;
        CivView.flaresOn = true;
        CivView.starEventsOn = true;
        CivView.visitorsOn = true;
        CivView.COMET_P = 1 / 40.0;
        CivView.ROCK_P = 1 / 120.0;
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
        Supply.eventsOn = true;
        Pirates.on = true;
        Strand.on = true;
        Coop.testClock = null; // the real clock unless a test sets its own
        TitleGalaxy.fixedSeed = 1; // the same title galaxy (and so the same Create-screen shape) every run
        TitleGalaxy.roll(1);
        CivView.evAct[CivView.EV_NEWS] = CivView.ACT_NOTIFY;
        CivView.evAct[CivView.EV_WARN] = CivView.ACT_NOTIFY;
        CivView.evAct[CivView.EV_CRISIS] = CivView.ACT_NOTIFY; // tests drive the speed themselves; PacingTest checks the game's default (slow)
        CivView.evDefault[CivView.EV_CRISIS] = CivView.ACT_NOTIFY; // loadOptions at startup reads this
    }
}
