package net.notaglitch.SolarSim;

import net.notaglitch.SolarSim.mods.HomeState;
import net.notaglitch.SolarSim.mods.ModCivState;
import net.notaglitch.SolarSim.mods.ModManager;

/**
 * Everything a player can do with what mods add, and what is built on the globe, as short lines of text. Whoever runs the galaxy carries them out: the
 * player's own game, or in multiplayer the host, who checks every one of them against its own copy of the civilization.
 */
final class ModOrders {
    private ModOrders() {}

    /** whether it was done, and what to tell the player (or "") */
    static final class Answer {
        final boolean done;
        final String text;
        Answer(boolean done, String text) {
            this.done = done;
            this.text = text == null ? "" : text;
        }
    }

    private static Answer yes(String text) { return new Answer(true, text); }
    private static Answer no(String why) { return new Answer(false, why == null ? "Not possible now" : why); }

    static String line(Object... parts) {
        StringBuilder out = new StringBuilder();
        for (Object p : parts) out.append(out.length() == 0 ? "" : "\t").append(p);
        return out.toString();
    }

    static Answer give(SimView v, Civ c, String order) {
        try {
            String[] f = order.split("\t", -1);
            c.modState.vanilla = c.res;
            return Homeland.on(c) ? atHome(v, c, v.galaxy, f) : inSpace(v, c, f);
        } catch (IllegalArgumentException | IndexOutOfBoundsException bad) { // not something this game sends
            return no("Not possible here");
        }
    }

    // ---------------------------------------------------------------- at any time

    private static Answer common(Civ c, Galaxy g, String[] f) {
        switch (f[0]) {
            case "call": { // a settlement: its name is its own
                if (!f[1].equals("settlement")) return no("Not possible here");
                String n = CivName.place(f[5]);
                if (n == null || n.isEmpty()) return no(Names.RULE);
                ModCivState.Placed is = null;
                for (var p : c.modState.placed.getOrDefault(f[2], java.util.List.of())) {
                    var d = PlanetMap.def(p.type);
                    if (d == null || d.map() == null || !d.map().settlement()) continue;
                    if (p.lon == Double.parseDouble(f[3]) && p.lat == Double.parseDouble(f[4])) is = p;
                    else if (p.name.equalsIgnoreCase(n)) return no("Another settlement is called " + n);
                }
                if (is == null) return no("It is gone");
                if (is.renamed) return no(Names.ONCE);
                if (is.name.equals(n)) return no("It is called that already");
                is.name = n;
                is.renamed = true;
                return yes("Renamed to " + n);
            }
            case "event": {
                var e = ModGameplay.pendingEvent(c);
                if (e == null || !e.id().toString().equals(f[1])) return no("That has been decided already");
                var choice = e.choices().get(Integer.parseInt(f[2]));
                String no = ModGameplay.choiceBlock(c, choice), told = Homeland.told(c, choice.outcomeText());
                return ModGameplay.chooseEvent(c, e, choice) ? yes(told) : no(no == null ? "Choice unavailable" : no);
            }
            case "quest": {
                for (var q : Quests.all(c)) if (q.id().toString().equals(f[1])) {
                    var stage = Quests.stage(c, q);
                    if (stage == null || !stage.id().equals(f[2])) return no("That has been decided already");
                    return Quests.choose(c, g, q, stage, Integer.parseInt(f[3])) ? yes("") : no("Choice unavailable");
                }
                return no("That has been decided already");
            }
            case "research": {
                for (var t : ModGameplay.techs()) if (t.id().toString().equals(f[1])) {
                    if (ModGameplay.research(c, t)) return yes("Researched " + Ages.word(t.id(), t.name()));
                    return no(c.refused != null ? c.refused : ModGameplay.researchBlock(c, t));
                }
                return no("Mod not active");
            }
            default: return no("Not possible here");
        }
    }

    // ---------------------------------------------------------------- before space travel

    private static Answer atHome(SimView v, Civ c, Galaxy g, String[] f) {
        HomeState h = c.modState.home;
        switch (f[0]) {
            case "choose": {
                for (var d : GameModes.registry().choices().all()) if (d.id().toString().equals(f[1])) {
                    String no = Homeland.chooseBlock(c, d);
                    return no == null && Homeland.choose(c, d) ? yes("") : no(no);
                }
                return no("Mod not active");
            }
            case "plague": {
                int to = Integer.parseInt(f[1]);
                if (h.plague <= 0 || to < 0 || to >= Homeland.RESPONSES.length) return no(null);
                h.response = to;
                return yes("");
            }
            case "train": {
                String no = Homeland.soldierBlock(c, 2);
                if (no != null) return no(no);
                Homeland.soldiers(c, 2);
                return yes("");
            }
            case "dismiss":
                h.army = Math.max(0, h.army - 2);
                return yes("");
            case "tribe": {
                String no = Homeland.deal(c, h.tribes.get(Integer.parseInt(f[1])), f[2]);
                return no == null ? yes("") : no(no);
            }
            case "peace": case "friends": case "gift": case "war": {
                HomeState.Country k = h.countries.get(Integer.parseInt(f[1]));
                if (k.gone) return no(k.name + " is no more");
                String no = switch (f[0]) {
                    case "peace" -> Homeland.peaceBlock(c, k);
                    case "friends" -> Homeland.tradeBlock(c, k);
                    case "gift" -> Homeland.giftBlock(c, k);
                    default -> k.war ? "You are at war" : null;
                };
                if (no != null) return no(no);
                switch (f[0]) {
                    case "peace": Homeland.peace(c, k); break;
                    case "friends": Homeland.trade(c, k); break;
                    case "gift": Homeland.gift(c, k); break;
                    default: Homeland.declare(c, k, false);
                }
                return yes("");
            }
            case "family": {
                String no = Lineage.order(c, f[1], f.length > 2 ? f[2] : "");
                return no == null ? yes("") : no(no);
            }
            case "zone": case "paint": case "road": {
                for (var p : Homeland.settlements(c)) if (p.lon == Double.parseDouble(f[1]) && p.lat == Double.parseDouble(f[2])) {
                    boolean road = f[0].equals("road");
                    String no = road ? Homeland.roads(v, c, p, f[3], f[4]) : f[0].equals("paint") ? Homeland.paint(v, c, p, f[3]) : Homeland.zone(c, p, f[3]);
                    return no == null ? yes(p.name + (road ? " has new roads" : " has new zones")) : no(no);
                }
                return no("It is gone");
            }
            default: return common(c, g, f);
        }
    }

    // ---------------------------------------------------------------- in space

    private static Answer inSpace(SimView v, Civ c, String[] f) {
        switch (f[0]) {
            case "research": {
                Answer a = common(c, v.galaxy, f);
                if (a.done) tell(v, c, "tech_researched", f[1], null);
                return a;
            }
            case "craft": {
                for (var d : ModCraft.definitions()) if (d.id().toString().equals(f[1]))
                    return ModCraft.build(c, d, c.homeSys) != null ? yes("Built " + d.name()) : no(ModCraft.buildBlock(c, d, c.homeSys));
                return no("Mod not active");
            }
            case "launch": case "travel": {
                ModCivState.Craft k = null;
                for (var x : c.modState.craft) if (x.instance.equals(f[1])) k = x;
                if (k == null) return no("It is gone");
                if (f[0].equals("travel")) return ModCraft.move(c, k, Integer.parseInt(f[2])) ? yes("") : no("Route unavailable");
                String no = k.launched ? "Launched already" : c.hooks.launch(k.type, k.system, null);
                if (no != null) return no(no);
                if (!ModCraft.launch(c, k)) return no("Requires a spaceport");
                tell(v, c, "craft_launched", null, k.type);
                v.civView.arriveLive();
                var d = ModCraft.definition(k);
                return yes("Launched " + (d == null ? k.type : d.name()));
            }
            case "building": {
                for (var d : ModBuildings.definitions()) if (d.id().toString().equals(f[1])) for (var col : c.colonies) if (ModBuildings.place(col).equals(f[2])) {
                    if (ModBuildings.build(c, d, col)) return yes(d.name() + " built on " + col.body);
                    return no(c.refused != null ? c.refused : ModBuildings.buildBlock(c, d, col));
                }
                return no("Not possible here");
            }
            case "call": {
                String no, now;
                switch (f[1]) {
                    case "world": no = Names.world(c, Integer.parseInt(f[2]), f[3], f[4]); now = c.names.in(f[3]); break;
                    case "craft": no = Names.craft(c, f[2], f[3]); now = c.names.in(f[2]); break;
                    case "city": no = Names.town(v.civView, c, Integer.parseInt(f[2]), f[3], f[4], f[5]); now = c.names.city(Integer.parseInt(f[2]), f[3], f[4]); break;
                    default: return common(c, v.galaxy, f);
                }
                return no == null ? yes("Renamed to " + now) : no(no);
            }
            case "city": { // founds one on the globe
                int sys = Integer.parseInt(f[1]);
                Civ.Colony k = c.colony(sys, f[2]);
                String no = k == null ? "Not possible here" : Cities.found(v.civView, c, k, v.bodyOf(sys, f[2]), Double.parseDouble(f[3]), Double.parseDouble(f[4]));
                return no == null ? yes(c.towns.get(c.towns.size() - 1).name + " founded on " + k.body) : no(no);
            }
            case "zone": {
                int sys = Integer.parseInt(f[1]);
                String no = Cities.zone(v.civView, c, c.colony(sys, f[2]), v.bodyOf(sys, f[2]), f[3], f[4]);
                return no == null ? yes(c.names.city(sys, f[2], f[3]) + " has new zones") : no(no);
            }
            case "paint": case "road": { // lots and roads of a city
                int sys = Integer.parseInt(f[1]);
                boolean road = f[0].equals("road");
                String no = road ? Cities.roads(v.civView, c, c.colony(sys, f[2]), v.bodyOf(sys, f[2]), f[3], f[4], f[5]) : Cities.paint(v.civView, c, c.colony(sys, f[2]), v.bodyOf(sys, f[2]), f[3], f[4]);
                return no == null ? yes(c.names.city(sys, f[2], f[3]) + (road ? " has new roads" : " has new zones")) : no(no);
            }
            case "buy": case "sell": {
                boolean buy = f[0].equals("buy");
                for (var r : ModGameplay.resources()) if (r.id().toString().equals(f[1]))
                    return !Ages.locked(c, r.id().namespace()) && ModGameplay.trade(c, r, buy, 1) ? yes((buy ? "Bought " : "Sold ") + r.displayName()) : no("Trade unavailable");
                return no("Mod not active");
            }
            default: return common(c, v.galaxy, f);
        }
    }

    /** the mods' rules hear of it, as they do of what the game does */
    private static void tell(SimView v, Civ c, String trigger, String tech, String craft) {
        ModManager mm = ModManager.get();
        if (mm == null) return;
        mm.fireRuleTrigger(trigger, (int) c.day, tech, craft, ModWatch.speciesId(c), c.modState, true, v::toast, msg -> {
            v.toast(msg);
            if (v.coop != null) v.coop.everyone(msg);
        });
    }
}
