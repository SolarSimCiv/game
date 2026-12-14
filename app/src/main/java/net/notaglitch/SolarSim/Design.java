package net.notaglitch.SolarSim;

import java.util.ArrayList;

/**
 * Saved designs (Phase D, after D3): a named set of parts for a Logistics ship: what it does (freighter, tanker, miner,
 * escort), its hull, its weapon and its drive. The four kinds start as default designs, and an escort is just a design
 * with a railgun and no hold. The player adds, renames and removes designs; a dockyard builds from one, and a docked
 * ship of the same kind refits to one. The list is saved only once it has been made (an untouched game keeps the
 * defaults without writing them).
 */
final class Design {
    String name;
    int kind;
    int hull = Hull.IRON;
    int weapon = Weapon.NONE;
    /** Drive.AUTO: the fastest drive with its fuel at the dock */
    int drive = Drive.AUTO;

    static final int MAX = 16, NAME_LEN = 24;

    Design(String name, int kind, int hull, int weapon, int drive) {
        this.name = name;
        this.kind = kind;
        this.hull = hull;
        this.weapon = weapon;
        this.drive = drive;
    }

    Design copy() {
        return new Design(name, kind, hull, weapon, drive);
    }

    /** the defaults: one per kind, as ships were built before designs */
    static ArrayList<Design> defaults() {
        ArrayList<Design> out = new ArrayList<>();
        out.add(new Design("Freighter", Logistics.V_FREIGHTER, Hull.IRON, Weapon.NONE, Drive.AUTO));
        out.add(new Design("Tanker", Logistics.V_TANKER, Hull.IRON, Weapon.NONE, Drive.AUTO));
        out.add(new Design("Miner", Logistics.V_MINER, Hull.IRON, Weapon.NONE, Drive.AUTO));
        out.add(new Design("Escort", Logistics.V_ESCORT, Hull.IRON, Weapon.RAIL, Drive.AUTO));
        return out;
    }

    /** your designs, filled with the defaults the first time they're asked for */
    static ArrayList<Design> list(Civ civ) {
        if (civ.designs.isEmpty()) civ.designs.addAll(defaults());
        return civ.designs;
    }

    static Design find(Civ civ, String name) {
        if (name == null) return null;
        for (Design d : list(civ)) if (d.name.equalsIgnoreCase(name.trim())) return d;
        return null;
    }

    /** the designs of one kind */
    static ArrayList<Design> ofKind(Civ civ, int kind) {
        ArrayList<Design> out = new ArrayList<>();
        for (Design d : list(civ)) if (d.kind == kind) out.add(d);
        return out;
    }

    /** the design a ship was built to (same kind, hull and weapon), or null if it matches none */
    static Design of(Civ civ, Logistics.Vessel s) {
        Design loose = null;
        for (Design d : list(civ)) {
            if (d.kind != s.kind || d.hull != Hull.of(s) || d.weapon != Weapon.of(s)) continue;
            if (d.drive == s.drive) return d;
            if (loose == null) loose = d;
        }
        return loose;
    }

    // ---------------------------------------------------------------- what it is

    static boolean validParts(int kind, int hull, int weapon, int drive) {
        return kind >= 0 && kind < Logistics.NV && hull >= 0 && hull < Hull.N && weapon >= 0 && weapon < Weapon.N
                && (drive == Drive.AUTO || (drive >= 0 && drive < Drive.N));
    }

    /** why these parts can't be built yet, or null */
    static String partsBlock(Civ civ, int kind, int hull, int weapon, int drive) {
        if (!validParts(kind, hull, weapon, drive)) return "That isn't a ship design";
        if (kind == Logistics.V_MINER && !civ.tech[Civ.T_ASTTRACK]) return "Miners need Asteroid Tracking";
        if (kind == Logistics.V_ESCORT && !civ.tech[Civ.T_WARSHIP]) return "Escorts need Warships";
        if (!Hull.has(civ, hull)) return Hull.NAME[hull] + " needs " + Hull.need(hull);
        if (!Weapon.has(civ, weapon)) return "Weapons need Warships";
        if (drive != Drive.AUTO && !Drive.has(civ, drive)) return Drive.NAME[drive] + " needs " + Drive.need(drive);
        return null;
    }

    String block(Civ civ) {
        return partsBlock(civ, kind, hull, weapon, drive);
    }

    /** credits, food, structurals, volatiles, exotics to build one */
    static double[] cost(int kind, int weapon) {
        double[] c = Logistics.V_COST[kind].clone();
        for (int i = 0; i < c.length; i++) c[i] += Weapon.COST[weapon][i];
        return c;
    }

    /** key materials to build one */
    static double[] mats(Civ civ, int kind, int hull, int weapon) {
        double[] m = Hull.mats(civ, kind, hull);
        for (int i = 0; i < m.length; i++) m[i] += Weapon.MATS[weapon][i];
        return m;
    }

    double[] cost() {
        return cost(kind, weapon);
    }

    double[] mats(Civ civ) {
        return mats(civ, kind, hull, weapon);
    }

    /** its hold, toughness and mass against an unarmed iron ship of its kind */
    double cargo() {
        return kind == Logistics.V_ESCORT ? 0 : Hull.CARGO[hull] * Weapon.CARGO[weapon];
    }

    double tough() {
        return Hull.TOUGH[hull];
    }

    double mass() {
        return Logistics.V_MASS[kind] * Hull.MASS[hull] + Weapon.MASS[weapon];
    }

    /** one line for a list: "Titanium · Railgun · Fusion" */
    String parts() {
        return Hull.SHORT[hull] + " · " + Weapon.SHORT[weapon] + " · " + (drive == Drive.AUTO ? "Auto drive" : Drive.SHORT[drive]);
    }

    /** a name from the parts, unique among your designs: "Titanium railgun escort", "Composite freighter 2" */
    static String autoName(Civ civ, int kind, int hull, int weapon, int drive) {
        StringBuilder b = new StringBuilder();
        if (hull != Hull.IRON) b.append(Hull.SHORT[hull]).append(' ');
        if (weapon != Weapon.NONE) b.append(weapon == Weapon.PD ? "Armed" : Weapon.SHORT[weapon]).append(' ');
        if (drive != Drive.AUTO) b.append(Drive.SHORT[drive]).append(' ');
        b.append(Logistics.V_NAME[kind].toLowerCase(java.util.Locale.US));
        String base = b.substring(0, 1).toUpperCase(java.util.Locale.US) + b.substring(1);
        base = cleanName(base);
        if (find(civ, base) == null) return base;
        for (int n = 2; ; n++) {
            String t = cleanName(base.length() > NAME_LEN - 3 ? base.substring(0, NAME_LEN - 3) : base) + " " + n;
            if (find(civ, t) == null) return t;
        }
    }

    /** the first design of a kind (the one the build button uses when there's only one) */
    static Design firstOf(Civ civ, int kind) {
        for (Design d : list(civ)) if (d.kind == kind) return d;
        return null;
    }

    // ---------------------------------------------------------------- changing the list

    static String cleanName(String name) {
        if (name == null) return "";
        String n = Civ.esc(name).trim().replaceAll(" +", " ");
        return n.length() > NAME_LEN ? n.substring(0, NAME_LEN).trim() : n;
    }

    /** saves a new design; returns why not, or null. Parts not yet researched can't be saved */
    static String add(Civ civ, String name, int kind, int hull, int weapon, int drive) {
        String n = cleanName(name);
        if (n.isEmpty()) return "Give the design a name";
        if (find(civ, n) != null) return "You already have a design called " + n;
        if (list(civ).size() >= MAX) return "You can keep " + MAX + " designs: remove one first";
        String err = partsBlock(civ, kind, hull, weapon, drive);
        if (err != null) return err;
        civ.designs.add(new Design(n, kind, hull, weapon, drive));
        return null;
    }

    static String rename(Civ civ, Design d, String name) {
        String n = cleanName(name);
        if (n.isEmpty()) return "Give the design a name";
        Design o = find(civ, n);
        if (o != null && o != d) return "You already have a design called " + n;
        d.name = n;
        return null;
    }

    /** changes a saved design's parts (ships already built keep theirs until refitted) */
    static String change(Civ civ, Design d, int hull, int weapon, int drive) {
        String err = partsBlock(civ, d.kind, hull, weapon, drive);
        if (err != null) return err;
        d.hull = hull;
        d.weapon = weapon;
        d.drive = drive;
        return null;
    }

    /** removes a design; the last one of a kind stays, so every kind can still be built */
    static String remove(Civ civ, Design d) {
        if (!list(civ).contains(d)) return "No such design";
        if (ofKind(civ, d.kind).size() <= 1) return "Keep at least one " + Logistics.V_NAME[d.kind].toLowerCase(java.util.Locale.US) + " design";
        civ.designs.remove(d);
        return null;
    }

    // ---------------------------------------------------------------- save

    static void save(Civ civ, StringBuilder sb) {
        for (Design d : civ.designs)
            sb.append("design\t").append(Civ.esc(d.name)).append('\t').append(d.kind).append('\t').append(d.hull).append('\t').append(d.weapon)
                    .append('\t').append(d.drive).append('\n');
    }

    static boolean load(Civ c, String[] f) {
        if (!"design".equals(f[0]) || f.length < 6) return false;
        int kind = Integer.parseInt(f[2]), hull = Integer.parseInt(f[3]), weapon = Integer.parseInt(f[4]), drive = Integer.parseInt(f[5]);
        if (!validParts(kind, hull, weapon, drive)) return true;
        Design o = find0(c, f[1]);
        if (o != null) c.designs.remove(o); // a line for a name already read replaces it
        c.designs.add(new Design(f[1], kind, hull, weapon, drive));
        return true;
    }

    /** find without filling in the defaults (while loading) */
    private static Design find0(Civ c, String name) {
        for (Design d : c.designs) if (d.name.equalsIgnoreCase(name)) return d;
        return null;
    }
}
