package net.notaglitch.SolarSim;

import java.util.ArrayList;

/**
 * Phase L1–L4: dockyards and the ships they send (freighters, tankers, miners for asteroid belts, escorts), and the
 * convoys they form: ships on one route that leave within a couple of days fly as a group, and a group of three or more
 * spreads the danger of belts and raiders; escorts cut it further. Plain Java (host-run, like War and Diplomacy).
 *
 * A dockyard sits on (or above) one of your worlds with a spaceport. Its level sets how many ships it can keep in
 * flight at once. A surface dockyard is cheap, but every departure pays extra fuel to climb out of the world's
 * gravity well (more on a heavier world). An orbital dockyard needs a station overhead and titanium, and its ships
 * leave for almost nothing. Ships burn fuel on every trip, scaled by their hull and the jumps flown: unlike an
 * orbiter, which pays once at launch, a working fleet is a steady fuel bill.
 *
 * Phase L5: in a war, convoys that reach the front at a steady rhythm keep it supplied (thin, steady, overflowing),
 * and a supplied front fights harder in the siege, whether you attack or defend.
 */
final class Logistics {
    private Logistics() {
    }

    // ---------------------------------------------------------------- dockyards
    static final int MAX_LEVEL = 5;
    /** ships in flight a dockyard of each level can keep going */
    static final int[] DOCK_CAP = {0, 2, 4, 7, 11, 16};
    /** fuel a hull pays to climb out of an Earth-sized gravity well (scaled by the cube root of the world's mass) */
    static final double SURFACE_LIFT = 8;

    static final class Dock {
        int sys;
        String body;
        boolean orbit;
        int level = 1;
    }

    /** credits, food, structurals, volatiles, exotics to build a level-1 dockyard or raise it to {@code level} */
    static double[] dockCost(int level, boolean orbit) {
        double f = Math.pow(1.8, level - 1);
        return orbit ? new double[]{Math.round(140 * f), 0, Math.round(200 * f), 0, 0} : new double[]{Math.round(80 * f), 0, Math.round(120 * f), 0, 0};
    }

    /** key materials (iron, titanium, silicates, rare metals, water, helium-3): an orbital dockyard is built of titanium */
    static double[] dockMats(int level, boolean orbit) {
        double f = Math.pow(1.6, level - 1);
        return orbit ? new double[]{Math.round(40 * f), Math.round(20 * f), 0, level >= 4 ? Math.round(5 * f) : 0, 0, 0}
                : new double[]{Math.round(50 * f), 0, Math.round(10 * f), 0, 0, 0};
    }

    static Dock dockAt(Civ civ, int sys, String body) {
        for (Dock d : civ.docks) if (d.sys == sys && d.body.equals(body)) return d;
        return null;
    }

    /** why a dockyard can't be built (or raised) here, or null */
    static String dockBlock(Civ civ, Civ.Colony col, boolean orbit) {
        if (!civ.tech[Civ.T_JUMP]) return "Dockyards need the Jump Drive";
        if (col == null || !col.port) return "A dockyard needs a spaceport on this world";
        Dock d = dockAt(civ, col.sys, col.body);
        if (d != null && d.level >= MAX_LEVEL) return "This dockyard is at its highest level";
        boolean o = d != null ? d.orbit : orbit;
        if (o && !civ.tech[Civ.T_SHIPYARD]) return "Orbital dockyards need the Orbital Shipyard";
        if (o && civ.stationOver(col) == null) return "An orbital dockyard needs a station in orbit";
        return null;
    }

    /** builds a dockyard on (or over) a colony, or raises the one there by a level; returns an error or null */
    static String buildDock(Civ civ, Civ.Colony col, boolean orbit) {
        String err = dockBlock(civ, col, orbit);
        if (err != null) return err;
        Dock d = dockAt(civ, col.sys, col.body);
        boolean o = d != null ? d.orbit : orbit;
        int lv = d == null ? 1 : d.level + 1;
        double[] cost = dockCost(lv, o), mats = dockMats(lv, o);
        if (!civ.afford(cost)) return civ.missing(cost, 0);
        if (!civ.affordMats(col.sys, mats)) return civ.needMats(col.sys, mats);
        civ.pay(cost, 0);
        civ.payMats(col.sys, mats);
        if (d == null) {
            d = new Dock();
            d.sys = col.sys;
            d.body = col.body;
            d.orbit = o;
            civ.docks.add(d);
        } else d.level++;
        return null;
    }

    /** ships all your dockyards together can keep in flight */
    static int capacity(Civ civ) {
        int n = 0;
        for (Dock d : civ.docks) n += DOCK_CAP[Math.max(0, Math.min(MAX_LEVEL, d.level))];
        return n;
    }

    static int inFlight(Civ civ) {
        int n = 0;
        for (Vessel s : civ.vessels) if (s.state != DOCKED) n++;
        return n;
    }

    // ---------------------------------------------------------------- ships
    static final int V_FREIGHTER = 0, V_TANKER = 1, V_MINER = 2, V_ESCORT = 3, NV = 4;
    static final String[] V_NAME = {"Freighter", "Tanker", "Miner", "Escort"};
    static final String[] V_DESC = {
            "Carries goods to one of your systems and back: each run earns trade credits, and while it runs the far system is linked into your network",
            "Hauls fuel home from your Gas Harvesters in systems your network doesn't reach",
            "Works an asteroid belt and brings home structurals, iron, titanium and a little rare metal: slow, but a belt never runs out",
            "Flies with your ships on a route and guards them: each escort in a group cuts raids and belt strikes"};
    /** build cost: credits, food, structurals, volatiles, exotics */
    static final double[][] V_COST = {{60, 0, 90, 20, 0}, {70, 0, 110, 30, 0}, {80, 0, 100, 25, 0}, {90, 0, 120, 30, 0}};
    static final double[][] V_MATS = {{30, 0, 5, 0, 0, 0}, {35, 5, 0, 0, 5, 0}, {40, 5, 5, 0, 0, 0}, {50, 15, 0, 0, 0, 0}};
    /** hull mass: what a jump (and the climb off a surface) costs in fuel */
    static final double[] V_MASS = {1.0, 1.3, 1.2, 1.1};
    /** fuel per jump for a hull of mass 1 (a run inside one system counts as half a jump) */
    static final double FUEL_PER_JUMP = 6;
    /** a freighter earns this many credits for every day of a run */
    static final double FREIGHT_CR_DAY = 2.0;
    /** fuel a harvester skims per day for a tanker to collect, and what a tanker can carry */
    static final double HARVEST_DAY = 2.5, TANKER_HOLD = 160;
    /** a miner works its belt this many days a run; per day of work and unit of belt richness it fills its hold with... */
    static final double MINE_DAYS = 6;
    /** ...structurals, then iron, titanium, silicates and rare metals */
    static final double ORE_DAY = 8, IRON_DAY = 6, TI_DAY = 2, SIL_DAY = 2, RARE_DAY = 0.3;
    /** how far a miner flies to a belt */
    static final int MINER_RANGE = 3;
    static final int DOCKED = 0, OUT = 1, BACK = 2, MINING = 3;

    // ---------------------------------------------------------------- convoys (L4)
    /** ships on one route that leave within this many days of each other fly together; 3 or more make a convoy */
    static final int CONVOY_MIN = 3;
    static final double CONVOY_WINDOW = 2;
    /** chance a ship is struck on one leg, for each belt it crosses and each system held by an enemy at war */
    static final double BELT_RISK = 0.04, RAID_RISK = 0.15;
    /** a convoy spreads the danger: each ship's chance is multiplied by this; each escort in the group cuts it again */
    static final double CONVOY_SHARE = 0.5, ESCORT_RAID = 0.6, ESCORT_BELT = 0.8, RISK_FLOOR = 0.1;
    /** days a belt strike costs: the ship limps on and its hold is lost */
    static final double STRIKE_DELAY = 3;
    /** the dice for route hazards (tests reseed it) */
    static java.util.Random rnd = new java.util.Random();

    static final class Vessel {
        String name;
        int kind;
        /** its home dockyard */
        int sys;
        String dock;
        /** the system it runs to (-1: no route, it stays docked) */
        int to = -1;
        int state = DOCKED;
        double eta, total;
        /** fuel aboard (tankers, on the way home), or ore (miners) */
        double cargo;
        int trips;
        /** last departure failed: not enough fuel, no free berth in the sky, or no route */
        String wait;
        /** waits at the dock until enough ships on its route are ready to leave as a convoy */
        boolean hold;
        /** the group it flies with this run (0: alone) */
        int convoy;
        /** struck by a rock this run: its hold is lost (a freighter earns half) */
        boolean dented;
        /** D1: the drive it flies on (Drive.AUTO: the fastest one with its fuel at the dock), and the one this run used */
        int drive = Drive.AUTO, used = Drive.CHEM;
        /** D2: its hull */
        int hull = Hull.IRON;
        /** D3: its weapon, and days left in a refit (docked, out of service) */
        int weapon = Weapon.NONE;
        double refit;
        /** sent by supply (it had no route): it carries its loads, comes home and waits for orders again */
        boolean supplyRun;
    }

    /** D2: what a run's fuel is worked out on: the kind's mass times its hull's, plus its weapon (D3) */
    static double mass(Civ civ, Vessel s) {
        return VanillaContent.vesselMass(civ, s.kind) * VanillaContent.hullMass(civ, Hull.of(s)) + VanillaContent.weaponMass(civ, Weapon.of(s));
    }

    /** D2/D3: its hold: the hull's cargo, less what its weapon takes */
    static double cargoMul(Civ civ, Vessel s) {
        return VanillaContent.hullCargo(civ, Hull.of(s)) * VanillaContent.weaponCargo(civ, Weapon.of(s));
    }

    /** D3: days a refit keeps a ship in dock */
    static final double REFIT_DAYS = 4;
    /** D3: a new hull costs this share of the kind's credits on top of its materials */
    static final double REFIT_HULL_CR = 0.25;

    /** D3: what refitting a ship to this hull and weapon costs: {cost (credits...), key materials}: each new part
     *  less half of the part it replaces */
    static double[][] refitCost(Civ civ, Vessel s, int hull, int weapon) {
        double[] cost = new double[5], mats = new double[Materials.NKEY];
        if (hull != Hull.of(s)) {
            double[] nm = Hull.mats(civ, s.kind, hull), om = Hull.mats(civ, s.kind, Hull.of(s));
            for (int i = 0; i < mats.length; i++) mats[i] += Math.max(0, nm[i] - 0.5 * om[i]);
            cost[0] += Math.round(VanillaContent.vesselCost(civ, s.kind)[0] * REFIT_HULL_CR);
        }
        if (weapon != Weapon.of(s)) {
            double[] nc = VanillaContent.weaponCost(civ, weapon), oc = VanillaContent.weaponCost(civ, Weapon.of(s));
            double[] nm = VanillaContent.weaponMaterials(civ, weapon), om = VanillaContent.weaponMaterials(civ, Weapon.of(s));
            for (int i = 0; i < cost.length; i++) cost[i] += Math.max(0, nc[i] - 0.5 * oc[i]);
            for (int i = 0; i < mats.length; i++) mats[i] += Math.max(0, nm[i] - 0.5 * om[i]);
        }
        return new double[][]{cost, mats};
    }

    /** D3: why this ship can't be refitted to these parts now, or null */
    static String refitBlock(Civ civ, Vessel s, int hull, int weapon) {
        if (s.state != DOCKED) return s.name + " is out on a run: a refit needs it docked";
        if (s.refit > 0) return s.name + " is already being refitted";
        if (hull == Hull.of(s) && weapon == Weapon.of(s)) return s.name + " already has these parts";
        if (!Hull.has(civ, hull)) return Hull.NAME[hull] + " needs " + Hull.need(hull);
        if (!Weapon.has(civ, weapon)) return "Weapons need Warships";
        return null;
    }

    /** D3: swaps a docked ship's hull and weapon; it keeps its name, route, cargo and runs, and is out of service
     *  for a few days. Returns why not, or null */
    static String refit(Civ civ, Vessel s, int hull, int weapon) {
        String err = refitBlock(civ, s, hull, weapon);
        if (err != null) return err;
        double[][] c = refitCost(civ, s, hull, weapon);
        if (!civ.afford(c[0])) return civ.missing(c[0], 0);
        if (!civ.affordMats(s.sys, c[1])) return civ.needMats(s.sys, c[1]);
        civ.pay(c[0], 0);
        civ.payMats(s.sys, c[1]);
        s.hull = hull;
        s.weapon = weapon;
        s.refit = REFIT_DAYS;
        s.wait = null;
        return null;
    }

    static String newName(Civ civ, int kind) {
        civ.vesselSeq++;
        return V_NAME[kind] + " " + civ.vesselSeq;
    }

    static String shipBlock(Civ civ, int kind) {
        if (!civ.tech[Civ.T_JUMP]) return "Ships need the Jump Drive";
        if (kind == V_MINER && !VanillaContent.vesselUnlocked(civ, kind)) return "Miners need Asteroid Tracking";
        if (kind == V_ESCORT && !VanillaContent.vesselUnlocked(civ, kind)) return "Escorts need Warships";
        if (civ.docks.isEmpty()) return "Build a dockyard first";
        return null;
    }

    /** builds a ship at a dockyard (it waits there until it is given a route) */
    static String buildShip(Civ civ, Dock d, int kind) {
        String err = shipBlock(civ, kind);
        if (err != null) return err;
        int hull = Hull.has(civ, civ.shipHull) ? civ.shipHull : Hull.IRON; // D2
        int weapon = Weapon.has(civ, civ.shipWeapon) ? civ.shipWeapon : Weapon.NONE; // D3
        return build(civ, d, kind, hull, weapon, Drive.AUTO);
    }

    /** builds a ship to a saved design at a dockyard; returns why not, or null */
    static String buildDesign(Civ civ, Dock d, Design ds) {
        if (ds == null) return "Pick a design";
        if (ds.kind == Design.WARSHIP) return "Warships are built in the War room (Diplomacy)";
        String err = shipBlock(civ, ds.kind);
        if (err == null) err = ds.block(civ);
        if (err != null) return err;
        return build(civ, d, ds.kind, ds.hull, ds.weapon, ds.drive);
    }

    private static String build(Civ civ, Dock d, int kind, int hull, int weapon, int drive) {
        double[] cost = Design.cost(civ, kind, weapon);
        if (!civ.afford(cost)) return civ.missing(cost, 0);
        double[] mats = Design.mats(civ, kind, hull, weapon);
        if (!civ.affordMats(d.sys, mats)) return civ.needMats(d.sys, mats);
        civ.pay(cost, 0);
        civ.payMats(d.sys, mats);
        Vessel s = new Vessel();
        s.kind = kind;
        s.hull = hull;
        s.weapon = weapon;
        s.drive = drive;
        s.name = newName(civ, kind);
        s.sys = d.sys;
        s.dock = d.body;
        civ.vessels.add(s);
        return null;
    }

    /** why this ship can't be refitted to a design now, or null (a drive-only change needs no refit) */
    static String refitDesignBlock(Civ civ, Vessel s, Design ds) {
        if (ds == null) return "Pick a design";
        if (ds.kind != s.kind) return "A " + Design.kindName(ds.kind).toLowerCase(java.util.Locale.US) + " design can't refit a " + V_NAME[s.kind].toLowerCase(java.util.Locale.US);
        if (ds.drive != Drive.AUTO && !Drive.has(civ, ds.drive)) return Drive.NAME[ds.drive] + " needs " + Drive.need(ds.drive);
        if (ds.hull == Hull.of(s) && ds.weapon == Weapon.of(s)) return ds.drive == s.drive ? s.name + " is already built to " + ds.name : null;
        return refitBlock(civ, s, ds.hull, ds.weapon);
    }

    /** refits a docked ship to a design of its kind: the parts as refit() prices them; a new drive setting is free */
    static String refitDesign(Civ civ, Vessel s, Design ds) {
        String err = refitDesignBlock(civ, s, ds);
        if (err != null) return err;
        if (ds.hull != Hull.of(s) || ds.weapon != Weapon.of(s)) {
            err = refit(civ, s, ds.hull, ds.weapon);
            if (err != null) return err;
        }
        s.drive = ds.drive;
        return null;
    }

    /** the systems a ship can be sent to: your colony systems (and its own); for a miner, the belts in reach */
    static ArrayList<Integer> destinations(Civ civ, Galaxy g, Vessel s) {
        ArrayList<Integer> out = new ArrayList<>();
        if (s.kind == V_MINER) {
            if (g == null) return out;
            for (Galaxy.StarSys st : g.systems) {
                if (Galaxy.beltRich(st) <= 0 || st.merged) continue;
                boolean known = st.index == s.sys || st.visited || civ.hasColonyIn(st.index);
                if (!known) continue;
                int j = jumps(civ, g, s.sys, st.index);
                if (j >= 0 && j <= MINER_RANGE) out.add(st.index);
            }
            java.util.Collections.sort(out);
            return out;
        }
        if (s.kind == V_ESCORT) { // it guards the routes your other ships from the same system fly
            for (Vessel o : civ.vessels) if (o != s && o.kind != V_ESCORT && o.sys == s.sys && o.to >= 0 && !out.contains(o.to)) out.add(o.to);
            java.util.Collections.sort(out);
            return out;
        }
        int sys = s.sys;
        for (Civ.Colony c : civ.colonies) if (!out.contains(c.sys)) out.add(c.sys);
        for (Civ.CraftRec k : civ.crafts) if (k.orbit && k.kind == Civ.K_HARVEST && !out.contains(k.sys)) out.add(k.sys);
        java.util.Collections.sort(out);
        return out;
    }

    /** jumps from a to b avoiding closed lanes (-1: no way through) */
    static int jumps(Civ civ, Galaxy g, int a, int b) {
        if (a == b) return 0;
        if (g == null) return 1;
        int[] r = War.route(g, civ, a, b);
        return r == null || r.length == 0 ? -1 : r.length - 1;
    }

    static double daysPerJump(Civ civ) {
        return civ.starshipDaysPerJump() * 0.5; // lighter hulls than colony ships
    }

    /** D1: a chemical trip one way (what a run took before drives) */
    static double legDays(Civ civ, int jumps) {
        return Drive.trip(Drive.CHEM, jumps, Drive.IN_SYS_AU);
    }

    /** the mass of a world, from the galaxy's records (1: unknown) */
    static double worldMass(Galaxy g, int sys, String body) {
        if (g == null || sys < 0 || sys >= g.systems.size()) return 4;
        for (Galaxy.Planet p : g.systems.get(sys).planets) {
            if (p.name.equals(body)) return p.m;
            for (Galaxy.Moon m : p.moons) if (m.name.equals(body)) return m.m;
        }
        return 4;
    }

    /** fuel a round trip burns: both legs (on its own drive, or a chemical one), plus the climb off the surface */
    static double tripFuel(Civ civ, Galaxy g, Vessel s, int jumps) {
        return legFuel(civ, s.drive >= 0 ? s.drive : Drive.CHEM, s, jumps) + liftFuel(civ, g, s);
    }

    /** D1: the climb off the surface for a ground dockyard: launches still burn volatiles */
    static double liftFuel(Civ civ, Galaxy g, Vessel s) {
        Dock d = dockAt(civ, s.sys, s.dock);
        if (d != null && d.orbit) return 0;
        return Math.ceil(SURFACE_LIFT * mass(civ, s) * Math.cbrt(Math.max(0.05, worldMass(g, s.sys, s.dock)) / 4.0) * Math.max(0.3, civ.keep(Civ.E_LFUEL)));
    }

    /** D1: both legs of a run on a drive, in that drive's fuel */
    static double legFuel(Civ civ, int drive, Vessel s, int jumps) {
        return Math.ceil(Drive.fuel(civ, drive, jumps, jumps <= 0 ? Drive.IN_SYS_AU : 0, 2 * mass(civ, s)));
    }

    /** fuel your harvesters have skimmed in a system your network doesn't reach (what a tanker can collect there) */
    static int harvestersOffNet(Civ civ, int sys, java.util.Set<Integer> linked) {
        if (linked.contains(sys)) return 0;
        int n = 0;
        for (Civ.CraftRec k : civ.crafts) if (k.orbit && k.kind == Civ.K_HARVEST && k.sys == sys && k.blackout <= 0) n++;
        return n;
    }

    /** one day: ships leave, arrive and come home */
    static void day(Civ civ, Galaxy g, double dt) {
        for (java.util.Iterator<Dock> it = civ.docks.iterator(); it.hasNext(); ) { // a world lost (war, collapse) takes its dockyard with it
            Dock d = it.next();
            if (civ.colony(d.sys, d.body) == null) it.remove();
        }
        supplyDay(civ, g);
        Supply.day(civ, g, dt); // Phase C: requests answered along your lines
        Pirates.day(civ, g, dt); // C4: raiders on the lanes meet your cargo
        Strand.day(civ, g, dt); // C5: dry worlds burn water and can be stranded
        Sites.day(civ, g, dt); // C6: construction sites build from what has arrived
        if (civ.vessels.isEmpty()) return;
        int cap = capacity(civ), flying = inFlight(civ);
        java.util.Set<Integer> linked = null;
        java.util.HashMap<Long, Integer> ready = new java.util.HashMap<>();
        for (Vessel s : civ.vessels)
            if (s.state == DOCKED && s.to >= 0 && dockAt(civ, s.sys, s.dock) != null) { // no method references: min SDK 24
                Integer n = ready.get(routeKey(s));
                ready.put(routeKey(s), n == null ? 1 : n + 1);
            }
        ArrayList<Vessel> lost = new ArrayList<>();
        for (Vessel s : civ.vessels) {
            if (dockAt(civ, s.sys, s.dock) == null) { // its dockyard is gone (the world was lost)
                s.wait = "Its dockyard is gone";
                if (s.state == DOCKED) continue;
            }
            if (s.state == DOCKED && s.refit > 0) { // D3: out of service
                s.refit = Math.max(0, s.refit - dt);
                s.wait = s.refit > 0 ? "Refitting · " + Supply.days(s.refit) + " left" : null;
                continue;
            }
            if (s.state == DOCKED) {
                if (s.supplyRun && !Supply.wants(civ, s)) { // what it was sent for is met (or gone): it stays home
                    s.supplyRun = false;
                    s.to = -1;
                }
                if (s.to < 0) {
                    s.wait = null;
                    continue;
                }
                int j = jumps(civ, g, s.sys, s.to);
                if (j < 0) {
                    s.wait = "Every route is closed";
                    continue;
                }
                if (s.hold && forming(civ, s) == null) {
                    Integer n = ready.get(routeKey(s));
                    if (n == null || n < CONVOY_MIN) {
                        s.wait = "Holding for a convoy · " + (n == null ? 1 : n) + " of " + CONVOY_MIN + " ships ready";
                        continue;
                    }
                }
                if (flying >= cap) {
                    s.wait = "Waiting for a berth: your dockyards can keep " + cap + " ships in flight";
                    continue;
                }
                double lift = liftFuel(civ, g, s);
                if (civ.res[Civ.FUEL] < lift) {
                    s.wait = "Waiting for fuel: the climb to orbit needs " + Civ.fmt(lift) + " volatiles";
                    continue;
                }
                // D1: the drive (its own, or the fastest with its fuel here), burning that drive's fuel from the dock's stock
                double au = j <= 0 ? Drive.IN_SYS_AU : 0;
                civ.res[Civ.FUEL] -= lift; // set aside first: a chemical drive may burn volatiles too
                int dr = Drive.pick(civ, s.drive, s.sys, j, au, 2 * mass(civ, s), -1, 0);
                if (dr < 0) {
                    civ.res[Civ.FUEL] += lift;
                    int w = s.drive >= 0 ? s.drive : Drive.CHEM;
                    double need = legFuel(civ, w, s, j);
                    String why = Drive.why(civ, w, s.sys, need);
                    s.wait = why != null ? why : "Waiting for fuel: the run needs " + Civ.fmt(need + lift);
                    if (Drive.has(civ, w)) // the system it flies from asks for its fuel: two runs' worth
                        Supply.request(civ, s.sys, Drive.FUEL_KEY[w], Supply.P_FUEL, -1, Math.ceil(2 * need), true);
                    continue;
                }
                double burn = legFuel(civ, dr, s, j);
                Drive.burn(civ, dr, s.sys, burn, -1, 0);
                civ.shipFuelUsed += burn + lift;
                s.used = dr;
                s.wait = null;
                s.state = OUT;
                s.total = Drive.trip(civ, dr, j, au);
                s.eta = s.total;
                s.dented = false;
                join(civ, s);
                Supply.board(civ, g, s); // its hold slots: supply loads for where it's going
                flying++;
            } else if (s.state == MINING) {
                s.eta -= dt;
                if (s.eta <= 0) {
                    s.state = BACK;
                    s.eta = s.total + (s.dented ? STRIKE_DELAY : 0); // a ship struck on the way out limps home
                }
            } else if (s.state == OUT) {
                s.eta -= dt;
                if (s.eta <= 0) {
                    if (strike(civ, g, s)) { // raided on the way out
                        lost.add(s);
                        flying--;
                        continue;
                    }
                    delivered(civ, g, s);
                    Supply.arrive(civ, g, s); // the loads it carried, unloaded
                    if (s.kind == V_MINER) { // at the belt: work it, then fly home
                        double rich = g != null && s.to < g.systems.size() ? Galaxy.beltRich(g.systems.get(s.to)) : 0;
                        s.cargo = rich * MINE_DAYS * cargoMul(civ, s);
                        s.state = MINING;
                        s.eta = MINE_DAYS;
                        continue;
                    }
                    if (s.kind == V_TANKER) {
                        if (linked == null) linked = civ.linkedSystems();
                        int n = harvestersOffNet(civ, s.to, linked);
                        s.cargo = Math.min(TANKER_HOLD * cargoMul(civ, s), n * HARVEST_DAY * s.total * 2);
                    }
                    s.state = BACK;
                    s.eta = s.total + (s.dented ? STRIKE_DELAY : 0); // a ship struck on the way out limps home
                }
            } else {
                s.eta -= dt;
                if (s.eta <= 0 && strike(civ, g, s)) { // raided on the way home
                    lost.add(s);
                    flying--;
                    continue;
                }
                if (s.eta <= 0) {
                    if (s.kind == V_FREIGHTER) {
                        double cr = FREIGHT_CR_DAY * s.total * 2 * (s.to == s.sys ? 0.5 : 1) * (s.dented ? 0.5 : 1) * cargoMul(civ, s);
                        civ.res[Civ.CR] += cr;
                        civ.shipIncome += cr;
                    } else if (s.kind == V_MINER) {
                        unload(civ, s);
                    } else if (s.cargo > 0) {
                        civ.res[Civ.FUEL] += s.cargo;
                        civ.shipFuelHauled += s.cargo;
                        s.cargo = 0;
                    }
                    s.trips++;
                    if (s.supplyRun) { // a supply run done: back to waiting for orders
                        s.supplyRun = false;
                        s.to = -1;
                    }
                    s.state = DOCKED;
                    s.eta = 0;
                    s.convoy = 0;
                    s.dented = false;
                    flying--;
                }
            }
        }
        civ.vessels.removeAll(lost);
    }

    static long routeKey(Vessel s) {
        return ((long) s.sys << 32) | (s.to & 0xFFFFFFFFL);
    }

    /** a group on this ship's route that left within the convoy window (it can still catch up), or null */
    static Vessel forming(Civ civ, Vessel s) {
        for (Vessel o : civ.vessels)
            if (o != s && o.state == OUT && o.sys == s.sys && o.to == s.to && o.total - o.eta <= CONVOY_WINDOW) return o;
        return null;
    }

    /** a ship just left: it joins a group on its route that left within the window, and they fly as one */
    static void join(Civ civ, Vessel s) {
        Vessel o = forming(civ, s);
        if (o == null) {
            s.convoy = 0;
            return;
        }
        if (o.convoy == 0) {
            civ.vesselSeq++;
            o.convoy = civ.vesselSeq;
        }
        s.convoy = o.convoy;
        double eta = s.eta, total = s.total;
        for (Vessel m : civ.vessels) if (m.convoy == s.convoy && m.state == OUT) { eta = Math.max(eta, m.eta); total = Math.max(total, m.total); }
        for (Vessel m : civ.vessels) if (m.convoy == s.convoy && m.state == OUT) { m.eta = eta; m.total = total; } // the group waits for its slowest
    }

    /** the ships flying with this one (itself included) */
    static int groupSize(Civ civ, Vessel s) {
        if (s.convoy == 0) return 1;
        int n = 0;
        for (Vessel m : civ.vessels) if (m.convoy == s.convoy && m.state != DOCKED) n++;
        return n;
    }

    /** D3: what the weapons flying with this ship do to its {belt, raid} chances (missiles only with a salvo to hand) */
    static double[] groupGuns(Civ civ, Vessel s) {
        double belt = 1, raid = 1;
        if (s.convoy == 0) {
            int w = Weapon.of(s);
            if (Weapon.armed(civ, w)) { belt = VanillaContent.weaponBelt(civ, w); raid = VanillaContent.weaponRaid(civ, w); }
            return new double[]{belt, raid};
        }
        for (Vessel m : civ.vessels) {
            if (m.convoy != s.convoy || m.state == DOCKED) continue;
            int w = Weapon.of(m);
            if (!Weapon.armed(civ, w)) continue;
            belt *= VanillaContent.weaponBelt(civ, w);
            raid *= VanillaContent.weaponRaid(civ, w);
        }
        return new double[]{belt, raid};
    }

    static int groupEscorts(Civ civ, Vessel s) {
        if (s.convoy == 0) return s.kind == V_ESCORT ? 1 : 0;
        int n = 0;
        for (Vessel m : civ.vessels) if (m.convoy == s.convoy && m.state != DOCKED && m.kind == V_ESCORT) n++;
        return n;
    }

    /** what a leg of this route crosses: {belts, systems held by an enemy at war} */
    static int[] exposure(Civ civ, Galaxy g, int a, int b) {
        int belts = 0, enemy = 0;
        if (g == null) return new int[]{0, 0};
        int[] path = a == b ? new int[]{a} : War.route(g, civ, a, b);
        if (path == null) return new int[]{0, 0};
        Civ.Rival foe = War.atWar(civ);
        for (int i = a == b ? 0 : 1; i < path.length; i++) {
            int sys = path[i];
            if (sys >= 0 && sys < g.systems.size() && Galaxy.beltRich(g.systems.get(sys)) > 0) belts++;
            if (foe != null) for (Civ.RCol rc : civ.rcols) if (rc.rival == foe.id && rc.sys == sys) {
                enemy++;
                break;
            }
        }
        return new int[]{belts, enemy};
    }

    /** the system on a ship's route held by the enemy at war, where its raiders strike (its destination if none) */
    static int enemyOn(Civ civ, Galaxy g, Vessel s) {
        Civ.Rival foe = War.atWar(civ);
        int[] path = g == null || s.to < 0 ? null : s.sys == s.to ? new int[]{s.sys} : War.route(g, civ, s.sys, s.to);
        if (path != null && foe != null) for (int sys : path) for (Civ.RCol rc : civ.rcols) if (rc.rival == foe.id && rc.sys == sys) return sys;
        return s.to;
    }

    /** the system on a ship's route with an asteroid belt (its destination if none) */
    static int beltOn(Galaxy g, Vessel s) {
        int[] path = g == null || s.to < 0 ? null : new int[]{s.to, s.sys};
        if (path != null) for (int sys : path) if (sys >= 0 && sys < g.systems.size() && Galaxy.beltRich(g.systems.get(sys)) > 0) return sys;
        return s.to;
    }

    /** chance this ship is {struck by a rock, raided} on one leg, flying as it is now */
    static double[] legRisk(Civ civ, Galaxy g, Vessel s) {
        int[] ex = exposure(civ, g, s.sys, s.to);
        double share = groupSize(civ, s) >= CONVOY_MIN ? CONVOY_SHARE : 1;
        int esc = groupEscorts(civ, s);
        double belt = 1 - Math.pow(1 - BELT_RISK, ex[0]), raid = 1 - Math.pow(1 - RAID_RISK, ex[1]);
        double[] gun = groupGuns(civ, s); // D3: weapons in the group
        belt *= Math.max(RISK_FLOOR, share * Math.pow(ESCORT_BELT, esc) * gun[0]) / VanillaContent.hullTough(civ, Hull.of(s)); // D2: tougher hulls
        raid *= Math.max(RISK_FLOOR, share * Math.pow(ESCORT_RAID, esc) * gun[1]) / VanillaContent.hullTough(civ, Hull.of(s));
        return new double[]{belt, raid};
    }

    /** the dice at the end of a leg: true if the ship was lost to raiders (a belt strike only delays it and empties its hold) */
    static boolean strike(Civ civ, Galaxy g, Vessel s) {
        double[] r = legRisk(civ, g, s);
        if (Weapon.of(s) == Weapon.MISSILE && r[1] > 0 && Weapon.armed(civ, Weapon.MISSILE)) { // D3: a salvo through enemy space
            civ.res[Civ.METAL] -= Weapon.AMMO_METAL;
            civ.res[Civ.FUEL] -= Weapon.AMMO_FUEL;
        }
        String where = g != null && s.to >= 0 && s.to < g.systems.size() ? g.systems.get(s.to).name : "its route";
        if (r[1] > 0 && rnd.nextDouble() < r[1]) {
            Civ.Rival foe = War.atWar(civ);
            Clash c = Clash.add(civ, enemyOn(civ, g, s), Clash.RIVAL, Clash.LOST, s, Clash.guns(civ, s, enemyOn(civ, g, s)));
            if (foe != null) c.color = foe.color;
            civ.events.add(s.name + " was lost to " + (foe != null ? foe.name : "enemy") + " raiders on the " + where + " run" + (groupSize(civ, s) < CONVOY_MIN ? " · ships in convoys, with escorts, are far safer" : ""));
            civ.shipsLost++;
            return true;
        }
        if (s.kind != V_ESCORT && r[0] > 0 && rnd.nextDouble() < r[0]) {
            boolean out = s.state == OUT;
            Clash.add(civ, beltOn(g, s), Clash.ROCK, Clash.STRUCK, s, Clash.guns(civ, s, -1));
            s.dented = true;
            if (!out) s.cargo = 0;
            civ.events.add(s.name + " was struck by a rock in a belt on the " + where + " run · " + (out ? "it limps on and will be " + Civ.fmt(STRIKE_DELAY) + " days late home" : "its hold is lost"));
            civ.shipsDented++;
        }
        return false;
    }

    /** chance a ship comes back from one round trip, flying as it would now (for the route toast) */
    static double safeRun(Civ civ, Galaxy g, Vessel s, int groupSize, int escorts) {
        int[] ex = exposure(civ, g, s.sys, s.to);
        double share = groupSize >= CONVOY_MIN ? CONVOY_SHARE : 1;
        int w = Weapon.of(s);
        double gun = Weapon.armed(civ, w) ? VanillaContent.weaponRaid(civ, w) : 1; // D3: its own weapon
        double raid = (1 - Math.pow(1 - RAID_RISK, ex[1])) * Math.max(RISK_FLOOR, share * Math.pow(ESCORT_RAID, escorts) * gun) / VanillaContent.hullTough(civ, Hull.of(s));
        return (1 - raid) * (1 - raid);
    }

    /** B4: key materials (Materials.K_*) still in miners' holds, on their way to their dockyards' stockpiles */
    static double[] inTransit(Civ civ) {
        double[] t = new double[Materials.NKEY];
        double mul = Math.max(0.3, civ.mul(Civ.E_METAL));
        for (Vessel s : civ.vessels) {
            if (s.kind != V_MINER || s.cargo <= 0) continue;
            double w = s.cargo * mul;
            t[Materials.K_IRON] += IRON_DAY * w;
            t[Materials.K_TITANIUM] += TI_DAY * w;
            t[Materials.K_SILICATES] += SIL_DAY * w;
            t[Materials.K_RARE] += RARE_DAY * w;
        }
        return t;
    }

    /** a miner's hold, unloaded at its home dockyard: structurals to the stores, key materials to the system's stockpile */
    static double[] unload(Civ civ, Vessel s) {
        double w = s.cargo * Math.max(0.3, civ.mul(Civ.E_METAL)); // better mining (metal techs) works the rocks harder
        double[] got = {ORE_DAY * w, IRON_DAY * w, TI_DAY * w, SIL_DAY * w, RARE_DAY * w};
        civ.res[Civ.METAL] += got[0];
        civ.addMat(s.sys, Materials.K_IRON, got[1]);
        civ.addMat(s.sys, Materials.K_TITANIUM, got[2]);
        civ.addMat(s.sys, Materials.K_SILICATES, got[3]);
        civ.addMat(s.sys, Materials.K_RARE, got[4]);
        civ.shipOreHauled += got[0];
        civ.shipTiHauled += got[2];
        civ.shipRareHauled += got[4];
        s.cargo = 0;
        return got;
    }

    /** systems freighter runs link into the network: {a, b} pairs of running routes */
    static ArrayList<int[]> freightLinks(Civ civ) {
        ArrayList<int[]> out = new ArrayList<>();
        for (Vessel s : civ.vessels) {
            if (s.kind != V_FREIGHTER || s.to < 0 || s.to == s.sys) continue;
            if (s.state == DOCKED && s.wait != null) continue; // stalled: nothing moves
            out.add(new int[]{s.sys, s.to});
        }
        return out;
    }

    static String status(Civ civ, Galaxy g, Vessel s) {
        String to = s.to < 0 ? null : g != null && s.to < g.systems.size() ? g.systems.get(s.to).name : "system " + s.to;
        String grp = "";
        int gs = groupSize(civ, s);
        if (gs > 1) {
            int e = groupEscorts(civ, s);
            grp = (gs >= CONVOY_MIN ? " · convoy of " : " · flying with ") + (gs >= CONVOY_MIN ? gs : gs - 1 + (gs == 2 ? " other" : " others")) + (e > 0 ? " (" + e + (e == 1 ? " escort)" : " escorts)") : "");
        }
        if (s.dented && s.state != DOCKED) grp += " · damaged";
        if (s.state == OUT) return "Flying to " + to + grp + " · " + Math.max(1, Math.round(s.eta)) + " days";
        if (s.state == MINING) return "Mining the belt at " + to + grp + " · " + Math.max(1, Math.round(s.eta)) + " days";
        if (s.state == BACK && s.kind == V_MINER) return "Coming home with ore" + (s.cargo > 0 ? " (" + Civ.fmt(s.cargo * TI_DAY) + " titanium)" : "") + " · " + Math.max(1, Math.round(s.eta)) + " days";
        if (s.state == BACK) return "Coming home" + (s.cargo > 0 ? " with " + Civ.fmt(s.cargo) + " fuel" : "") + grp + " · " + Math.max(1, Math.round(s.eta)) + " days";
        if (s.kind == V_MINER && s.to < 0) return "Docked · tap the route to pick a belt";
        if (s.to < 0) return "Docked · no route";
        return s.wait != null ? s.wait : "Ready to leave for " + to;
    }

    // ---------------------------------------------------------------- supply to a war front (L5)
    /** convoys count as supply for this many days; with none in the last {@link #SUPPLY_STALE} days the front runs thin */
    static final double SUPPLY_WINDOW = 60, SUPPLY_STALE = 30;
    static final int SUP_THIN = 0, SUP_STEADY = 1, SUP_FLOOD = 2;
    /** convoys within the window for steady and for overflowing supply */
    static final int STEADY_CONVOYS = 2, FLOOD_CONVOYS = 5;
    static final String[] SUPPLY_NAME = {"thin", "steady", "overflowing"};
    /** your side's strength at the front, by supply */
    static final double[] SUPPLY_MUL = {1, 1.2, 1.35};

    /** where convoys supply the front: the world you defend, or your settled system nearest the world you attack (-1: none) */
    static int supplyTarget(Civ civ, Galaxy g) {
        Civ.Rival r = War.atWar(civ);
        if (r == null || r.frontSys < 0) return -1;
        if (r.frontMine) return r.frontSys;
        if (g == null) return -1;
        int best = -1, bestJ = Integer.MAX_VALUE;
        java.util.HashSet<Integer> done = new java.util.HashSet<>();
        for (Civ.Colony c : civ.colonies) {
            if (!c.settled || !done.add(c.sys)) continue;
            int[] path = c.sys == r.frontSys ? new int[]{c.sys} : g.route(c.sys, r.frontSys); // through enemy space: they're the front line
            if (path == null || path.length == 0) continue;
            if (path.length - 1 < bestJ || (path.length - 1 == bestJ && c.sys < best)) {
                bestJ = path.length - 1;
                best = c.sys;
            }
        }
        return best;
    }

    /** each day: forget old deliveries and find where the front is supplied now */
    static void supplyDay(Civ civ, Galaxy g) {
        for (java.util.Iterator<double[]> it = civ.supply.iterator(); it.hasNext(); ) if (civ.day - it.next()[0] > SUPPLY_WINDOW) it.remove();
        int at = supplyTarget(civ, g);
        if (at != civ.supplyAt && civ.supplyAt >= 0 && at >= 0 && g != null && at < g.systems.size())
            civ.events.add("The front moves: convoys now supply it through " + g.systems.get(at).name);
        civ.supplyAt = at;
    }

    /** a ship reached its destination: a convoy (not miners) arriving where the front is supplied counts once */
    static void delivered(Civ civ, Galaxy g, Vessel s) {
        if (s.kind == V_MINER || s.convoy == 0 || civ.supplyAt < 0 || s.to != civ.supplyAt) return;
        if (groupSize(civ, s) < CONVOY_MIN) return;
        for (double[] e : civ.supply) if ((int) e[1] == s.convoy) return;
        int before = supplyLevel(civ);
        civ.supply.add(new double[]{civ.day, s.convoy, s.to});
        int now = supplyLevel(civ);
        if (now != before) civ.events.add("Supply to the front is " + SUPPLY_NAME[now] + " · your side fights " + Math.round((SUPPLY_MUL[now] - 1) * 100) + "% harder in the siege");
    }

    /** convoys that reached the current front within the window */
    static int convoysToFront(Civ civ) {
        if (civ.supplyAt < 0) return 0;
        int n = 0;
        for (double[] e : civ.supply) if ((int) e[2] == civ.supplyAt && civ.day - e[0] <= SUPPLY_WINDOW) n++;
        return n;
    }

    /** thin, steady or overflowing: thin with no front, too few convoys, or none for {@link #SUPPLY_STALE} days */
    static int supplyLevel(Civ civ) {
        if (civ.supplyAt < 0 || War.atWar(civ) == null) return SUP_THIN;
        int n = 0;
        double last = -1e9;
        for (double[] e : civ.supply)
            if ((int) e[2] == civ.supplyAt && civ.day - e[0] <= SUPPLY_WINDOW) {
                n++;
                last = Math.max(last, e[0]);
            }
        if (n == 0 || civ.day - last > SUPPLY_STALE) return SUP_THIN;
        return n >= FLOOD_CONVOYS ? SUP_FLOOD : n >= STEADY_CONVOYS ? SUP_STEADY : SUP_THIN;
    }

    /** your strength at this rival's front, multiplied by supply */
    static double supplyMul(Civ civ, Civ.Rival r) {
        return r == War.atWar(civ) ? SUPPLY_MUL[supplyLevel(civ)] : 1;
    }

    static String supplyText(Civ civ, Galaxy g) {
        if (civ.supplyAt < 0) return null;
        String where = g != null && civ.supplyAt < g.systems.size() ? g.systems.get(civ.supplyAt).name : "the front";
        int lv = supplyLevel(civ), n = convoysToFront(civ);
        return "Supply " + SUPPLY_NAME[lv] + " · " + n + (n == 1 ? " convoy" : " convoys") + " to " + where + " in " + Math.round(SUPPLY_WINDOW) + " days"
                + (lv == SUP_THIN ? " · send convoys of 3 or more ships there" : " · +" + Math.round((SUPPLY_MUL[lv] - 1) * 100) + "% at the front");
    }

    // ---------------------------------------------------------------- save
    static void save(Civ civ, StringBuilder sb) {
        for (Dock d : civ.docks) sb.append("dock\t").append(d.sys).append('\t').append(Civ.esc(d.body)).append('\t').append(d.orbit ? 1 : 0).append('\t').append(d.level).append('\n');
        for (Vessel s : civ.vessels)
            sb.append("vessel\t").append(Civ.esc(s.name)).append('\t').append(s.kind).append('\t').append(s.sys).append('\t').append(Civ.esc(s.dock)).append('\t').append(s.to)
                    .append('\t').append(s.state).append('\t').append(s.eta).append('\t').append(s.total).append('\t').append(s.cargo).append('\t').append(s.trips)
                    .append('\t').append(s.hold ? 1 : 0).append('\t').append(s.convoy).append('\t').append(s.dented ? 1 : 0)
                    .append('\t').append(s.drive).append('\t').append(s.used).append('\t').append(s.hull).append('\t').append(s.weapon).append('\t').append(s.refit).append('\t').append(s.supplyRun ? 1 : 0).append('\n');
        sb.append("vseq\t").append(civ.vesselSeq).append('\n');
        if (civ.shipHull != Hull.IRON) sb.append("vhull\t").append(civ.shipHull).append('\n');
        if (civ.shipWeapon != Weapon.NONE) sb.append("vweap\t").append(civ.shipWeapon).append('\n');
        Design.save(civ, sb);
        for (double[] e : civ.supply) sb.append("supply\t").append(e[0]).append('\t').append((int) e[1]).append('\t').append((int) e[2]).append('\n');
    }

    /** reads one saved line; false if it isn't a logistics line */
    static boolean load(Civ c, String[] f) {
        switch (f[0]) {
            case "dock": {
                Dock d = new Dock();
                d.sys = Integer.parseInt(f[1]);
                d.body = f[2];
                d.orbit = "1".equals(f[3]);
                d.level = Integer.parseInt(f[4]);
                c.docks.add(d);
                return true;
            }
            case "vessel": {
                Vessel s = new Vessel();
                s.name = f[1];
                s.kind = Integer.parseInt(f[2]);
                s.sys = Integer.parseInt(f[3]);
                s.dock = f[4];
                s.to = Integer.parseInt(f[5]);
                s.state = Integer.parseInt(f[6]);
                s.eta = Double.parseDouble(f[7]);
                s.total = Double.parseDouble(f[8]);
                s.cargo = Double.parseDouble(f[9]);
                s.trips = Integer.parseInt(f[10]);
                if (f.length > 13) {
                    s.hold = "1".equals(f[11]);
                    s.convoy = Integer.parseInt(f[12]);
                    s.dented = "1".equals(f[13]);
                }
                if (f.length > 15) {
                    s.drive = Integer.parseInt(f[14]);
                    s.used = Integer.parseInt(f[15]);
                }
                if (f.length > 16) s.hull = Integer.parseInt(f[16]);
                if (f.length > 18) {
                    s.weapon = Integer.parseInt(f[17]);
                    s.refit = Double.parseDouble(f[18]);
                }
                s.supplyRun = f.length > 19 && "1".equals(f[19]);
                c.vessels.add(s);
                return true;
            }
            case "supply":
                c.supply.add(new double[]{Double.parseDouble(f[1]), Integer.parseInt(f[2]), Integer.parseInt(f[3])});
                return true;
            case "vseq":
                c.vesselSeq = Integer.parseInt(f[1]);
                return true;
            case "vhull":
                c.shipHull = Integer.parseInt(f[1]);
                return true;
            case "vweap":
                c.shipWeapon = Integer.parseInt(f[1]);
                return true;
            case "design":
                return Design.load(c, f);
            default:
                return false;
        }
    }
}
