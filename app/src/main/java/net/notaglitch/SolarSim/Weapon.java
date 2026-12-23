package net.notaglitch.SolarSim;

/** Phase D3: the weapon slot of a Logistics ship. A weapon guards the ship and everything flying with it (point
 *  defence shoots down belt rocks, railguns and missiles beat off raiders), but it weighs (more fuel each run) and
 *  takes the room cargo would use. Missiles are spent: each leg through a system held by an enemy at war fires
 *  a salvo of structurals and volatiles, and with none to hand they don't fire. Every weapon needs Warships. */
final class Weapon {
    private Weapon() {
    }

    static final int NONE = 0, PD = 1, RAIL = 2, MISSILE = 3, N = 4;
    static final String[] NAME = {"No weapon", "Point defence", "Railgun", "Missiles"};
    static final String[] SHORT = {"Unarmed", "Point def.", "Railgun", "Missiles"};
    /** raid chance on a leg, for the ship and each ship flying with it, is multiplied by this */
    static final double[] RAID = {1, 0.85, 0.6, 0.5};
    /** belt-strike chance, likewise */
    static final double[] BELT = {1, 0.6, 1, 1};
    /** added to the ship's mass (a run's fuel) */
    static final double[] MASS = {0, 0.1, 0.3, 0.15};
    /** what it leaves of the hold: an empty slot carries cargo instead */
    static final double[] CARGO = {1, 0.9, 0.75, 0.85};
    /** a lone ship's chance of being taken by pirates is divided by this */
    static final double[] FIGHT = {1, 1.2, 2, 2.5};
    /** build cost: credits, food, structurals, volatiles, exotics */
    static final double[][] COST = {{0, 0, 0, 0, 0}, {20, 0, 15, 0, 0}, {25, 0, 30, 0, 0}, {35, 0, 20, 10, 0}};
    /** key materials (Materials.K_*) */
    static final double[][] MATS = {{0, 0, 0, 0, 0, 0}, {5, 0, 5, 0, 0, 0}, {20, 5, 0, 0, 0, 0}, {5, 5, 5, 0, 0, 0}};
    /** a missile salvo, each leg through enemy space: structurals, volatiles */
    static final double AMMO_METAL = 4, AMMO_FUEL = 4;

    static boolean has(Civ civ, int w) {
        return w == NONE || (w > 0 && w < N && (civ.tech[Civ.T_WARSHIP] || VanillaContent.weaponFree(civ, w)));
    }

    static int of(Logistics.Vessel s) {
        return s.weapon >= 0 && s.weapon < N ? s.weapon : NONE;
    }

    /** missiles fire only with a salvo to hand */
    static boolean armed(Civ civ, int w) {
        return w != MISSILE || (civ.res[Civ.METAL] >= AMMO_METAL && civ.res[Civ.FUEL] >= AMMO_FUEL);
    }

    /** the next weapon in the panel's cycle */
    static int next(Civ civ, int w) {
        for (int i = 1; i <= N; i++) {
            int c = (w + i) % N;
            if (has(civ, c)) return c;
        }
        return NONE;
    }

    private static String n(double v) {
        return Design.num(v);
    }

    private static String rest(Civ civ, int w, String ammo) {
        return " raids ×" + n(VanillaContent.weaponRaid(civ, w)) + " for its group" + ammo + " · cargo ×" + n(VanillaContent.weaponCargo(civ, w)) + " · mass +" + n(VanillaContent.weaponMass(civ, w));
    }

    static String blurb(Civ civ, int w) {
        switch (w) {
            case PD: return NAME[w] + " · belt strikes ×" + n(VanillaContent.weaponBelt(civ, w)) + " and" + rest(civ, w, "");
            case RAIL: return NAME[w] + " ·" + rest(civ, w, "");
            case MISSILE: return NAME[w] + " ·" + rest(civ, w, " · a salvo of " + (int) AMMO_METAL + " structurals and " + (int) AMMO_FUEL + " volatiles per leg in enemy space");
            default: return NAME[w] + " · full cargo";
        }
    }
}
