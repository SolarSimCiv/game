package net.notaglitch.SolarSim;

import java.util.Arrays;

/**
 * What the active mods change in the simulation: one multiplier per modifier key, 1 (no change) without mods.
 * The same on every platform, so it depends on nothing but plain Java (the consoles have no mod SDK).
 */
public final class ModEffects {
    public static final int CREDITS = 0, FOOD = 1, STRUCTURALS = 2, VOLATILES = 3, EXOTICS = 4, SCIENCE = 5, UPKEEP = 6,
            LAUNCH_FUEL = 7, CRAFT_COST = 8, POP_CAP = 9, POP_GROWTH = 10, CRAFT_SPEED = 11, ATTACK = 12, DEFENSE = 13;

    /** the names mods use (the SDK's ModifierKey), in the order of the numbers above */
    private static final String[] KEYS = {
            "CREDITS_INCOME_MULT", "FOOD_INCOME_MULT", "STRUCTURALS_INCOME_MULT", "VOLATILES_INCOME_MULT", "EXOTICS_INCOME_MULT",
            "SCIENCE_RATE_MULT", "UPKEEP_COST_MULT", "LAUNCH_FUEL_COST_MULT", "CRAFT_COST_MULT", "POPULATION_CAP_MULT",
            "POPULATION_GROWTH_MULT", "CRAFT_SPEED_MULT", "COMBAT_ATTACK_MULT", "COMBAT_DEFENSE_MULT"};

    /** however many mods stack up, a value is never pushed further than this from normal */
    static final double MIN = 0.05, MAX = 20;

    private final double[] mult = new double[KEYS.length];

    public ModEffects() {
        clear();
    }

    public void clear() {
        Arrays.fill(mult, 1.0);
    }

    /** the factor for one of the numbers above */
    public double of(int key) {
        return Math.max(MIN, Math.min(MAX, mult[key]));
    }

    /** one more mod's factor for a modifier key; false when there is no such key or the factor makes no sense */
    public boolean multiply(String key, double factor) {
        if (key == null || !(factor >= 0) || factor > 1e6) return false; // also refuses NaN
        for (int i = 0; i < KEYS.length; i++) {
            if (KEYS[i].equals(key)) {
                mult[i] *= factor;
                return true;
            }
        }
        return false;
    }

    /** which of the game's own resources (Civ.CR..Civ.SCI) an id such as "solarsim:credits" names, or -1 */
    public static int vanillaResource(String id) {
        if (id == null || !id.startsWith("solarsim:")) return -1;
        switch (id.substring(9)) {
            case "credits": return 0;
            case "food": return 1;
            case "structurals": return 2;
            case "volatiles": return 3;
            case "exotics": return 4;
            case "science": return 5;
            default: return -1;
        }
    }
}
