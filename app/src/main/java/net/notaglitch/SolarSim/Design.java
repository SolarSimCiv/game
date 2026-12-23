package net.notaglitch.SolarSim;

import java.util.ArrayList;

/**
 * Saved designs (Phase D, after D3): a named set of parts for a Logistics ship: what it does (freighter, tanker, miner,
 * escort), its hull, its weapon and its drive. Warships are designs too (WARSHIP): the War room builds them, and their
 * hull and weapon set how hard each one fights (power); they don't fly routes, so they have no drive. The four kinds start as default designs, and an escort is just a design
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
    /** a warship design: built in the War room, not at a dockyard. Kinds 0..NV-1 are Logistics ships */
    static final int WARSHIP = Logistics.NV, NKIND = Logistics.NV + 1;

    static String kindName(int kind) {
        return kind == WARSHIP ? "Warship" : Logistics.V_NAME[kind];
    }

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
        out.add(new Design("Warship", WARSHIP, Hull.IRON, Weapon.RAIL, Drive.AUTO)); // today's warship: power 1
        return out;
    }

    /** your designs, filled with the defaults the first time they're asked for */
    static ArrayList<Design> list(Civ civ) {
        if (civ.designs.isEmpty()) civ.designs.addAll(defaults());
        else if (!hasEveryKind(civ)) // a save from before a kind existed (warships): its default joins
            for (Design d : defaults()) {
                boolean has = false;
                for (Design o : civ.designs) if (o.kind == d.kind) has = true;
                if (!has) {
                    String n = d.name;
                    for (int i = 2; find0(civ, n) != null; i++) n = d.name + " " + i;
                    civ.designs.add(new Design(n, d.kind, d.hull, d.weapon, d.drive));
                }
            }
        return civ.designs;
    }

    private static boolean hasEveryKind(Civ civ) {
        boolean[] k = new boolean[NKIND];
        for (Design d : civ.designs) k[d.kind] = true;
        for (boolean b : k) if (!b) return false;
        return true;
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
        return kind >= 0 && kind < NKIND && (kind != WARSHIP || drive == Drive.AUTO) && hull >= 0 && hull < Hull.N && weapon >= 0 && weapon < Weapon.N
                && (drive == Drive.AUTO || (drive >= 0 && drive < Drive.N));
    }

    /** why these parts can't be built yet, or null */
    static String partsBlock(Civ civ, int kind, int hull, int weapon, int drive) {
        if (!validParts(kind, hull, weapon, drive)) return "That isn't a ship design";
        if (kind == Logistics.V_MINER && !VanillaContent.vesselUnlocked(civ, kind)) return "Miners need Asteroid Tracking";
        if (kind == Logistics.V_ESCORT && !VanillaContent.vesselUnlocked(civ, kind)) return "Escorts need Warships";
        if (kind == WARSHIP && !VanillaContent.warshipUnlocked(civ)) return "Research Warships first (Stations branch)";
        if (kind == WARSHIP && weapon == Weapon.NONE) return "A warship needs a weapon";
        if (!Hull.has(civ, hull)) return Hull.NAME[hull] + " needs " + Hull.need(hull);
        if (!Weapon.has(civ, weapon)) return "Weapons need Warships";
        if (drive != Drive.AUTO && !Drive.has(civ, drive)) return Drive.NAME[drive] + " needs " + Drive.need(drive);
        return null;
    }

    String block(Civ civ) {
        return partsBlock(civ, kind, hull, weapon, drive);
    }

    /** credits, food, structurals, volatiles, exotics to build one. A warship's base (War.SHIP_*) has the game's own railgun in it */
    static double[] cost(Civ civ, int kind, int weapon) {
        double[] w = VanillaContent.weaponCost(civ, weapon);
        if (kind == WARSHIP) {
            double[] c = {VanillaContent.warship(civ, "creditsCost", War.SHIP_CR), 0,
                    VanillaContent.warship(civ, "structuralsCost", War.SHIP_METAL), VanillaContent.warship(civ, "volatilesCost", War.SHIP_FUEL), 0};
            for (int i = 0; i < c.length; i++) c[i] = Math.max(0, c[i] + w[i] - Weapon.COST[Weapon.RAIL][i]);
            return c;
        }
        double[] c = VanillaContent.vesselCost(civ, kind);
        for (int i = 0; i < c.length; i++) c[i] += w[i];
        return c;
    }

    /** key materials to build one. An iron-frame railgun warship needs none (as warships always have); a better hull
     *  needs what it adds over iron for an escort's frame, and another weapon what it adds over a railgun */
    static double[] mats(Civ civ, int kind, int hull, int weapon) {
        double[] wm = VanillaContent.weaponMaterials(civ, weapon);
        if (kind == WARSHIP) {
            double[] h = Hull.mats(civ, Logistics.V_ESCORT, hull), iron = Hull.mats(civ, Logistics.V_ESCORT, Hull.IRON);
            double[] m = new double[h.length];
            for (int i = 0; i < m.length; i++)
                m[i] = Math.max(0, h[i] - iron[i]) + Math.max(0, wm[i] - Weapon.MATS[Weapon.RAIL][i]);
            return m;
        }
        double[] m = Hull.mats(civ, kind, hull);
        for (int i = 0; i < m.length; i++) m[i] += wm[i];
        return m;
    }

    /** how hard one warship of these parts fights: toughness × weapon, so an iron-frame railgun warship is 1 */
    static double power(Civ civ, int hull, int weapon) {
        return VanillaContent.hullTough(civ, hull) * VanillaContent.weaponStrength(civ, weapon) / Weapon.FIGHT[Weapon.RAIL];
    }

    double power(Civ civ) {
        return power(civ, hull, weapon);
    }

    /** 1, 1.4, 0.6, 1.75 */
    static String num(double v) {
        String t = String.format(java.util.Locale.US, "%.2f", v);
        return t.replaceAll("0+$", "").replaceAll("\\.$", "");
    }

    double[] cost(Civ civ) {
        return cost(civ, kind, weapon);
    }

    double[] mats(Civ civ) {
        return mats(civ, kind, hull, weapon);
    }

    /** its hold, toughness and mass against an unarmed iron ship of its kind */
    double cargo(Civ civ) {
        return kind == Logistics.V_ESCORT || kind == WARSHIP ? 0 : VanillaContent.hullCargo(civ, hull) * VanillaContent.weaponCargo(civ, weapon);
    }

    double tough(Civ civ) {
        return VanillaContent.hullTough(civ, hull);
    }

    double mass(Civ civ) {
        return VanillaContent.vesselMass(civ, kind == WARSHIP ? Logistics.V_ESCORT : kind) * VanillaContent.hullMass(civ, hull) + VanillaContent.weaponMass(civ, weapon);
    }

    /** one line for a list: "Titanium · Railgun · Fusion" */
    String parts(Civ civ) {
        if (kind == WARSHIP) return Hull.SHORT[hull] + " · " + Weapon.SHORT[weapon] + " · power " + num(power(civ));
        return Hull.SHORT[hull] + " · " + Weapon.SHORT[weapon] + " · " + (drive == Drive.AUTO ? "Auto drive" : Drive.SHORT[drive]);
    }

    /** a name from the parts, unique among your designs: "Titanium railgun escort", "Composite freighter 2" */
    static String autoName(Civ civ, int kind, int hull, int weapon, int drive) {
        StringBuilder b = new StringBuilder();
        if (hull != Hull.IRON) b.append(Hull.SHORT[hull]).append(' ');
        if (weapon != Weapon.NONE && !(kind == WARSHIP && weapon == Weapon.RAIL)) b.append(weapon == Weapon.PD ? (kind == WARSHIP ? "Point-defence" : "Armed") : Weapon.SHORT[weapon]).append(' ');
        if (drive != Drive.AUTO) b.append(Drive.SHORT[drive]).append(' ');
        b.append(kindName(kind).toLowerCase(java.util.Locale.US));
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
        if (ofKind(civ, d.kind).size() <= 1) return "Keep at least one " + kindName(d.kind).toLowerCase(java.util.Locale.US) + " design";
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
