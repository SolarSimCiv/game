package net.notaglitch.SolarSim;

import java.util.ArrayList;
import java.util.List;
import java.util.Random;
import net.notaglitch.SolarSim.mods.GameContentRegistry;
import net.notaglitch.SolarSim.mods.ModCivState;
import net.notaglitch.solarsim.api.ModId;
import net.notaglitch.solarsim.api.registry.Effect;
import net.notaglitch.solarsim.api.registry.GameModeDef;
import net.notaglitch.solarsim.api.registry.QuestDef;
import net.notaglitch.solarsim.api.sim.ModifierKey;

/** Stories mods tell in steps (data/quests/), and what quests and events do. Only the one who runs the galaxy comes here. */
final class Quests {
    private Quests() {}

    /** every quest the mods here have, in the same order everywhere */
    static List<QuestDef> all(Civ c) {
        GameContentRegistry reg = GameModes.registry();
        if (reg == null) return List.of();
        ArrayList<QuestDef> out = new ArrayList<>();
        for (QuestDef d : reg.quests().all()) if (GameModes.here(c, d.id())) out.add(d);
        out.sort((a, b) -> a.id().toString().compareTo(b.id().toString()));
        return out;
    }

    static QuestDef def(String id) {
        GameContentRegistry reg = GameModes.registry();
        return reg == null || !ModId.isValid(id) ? null : reg.quests().get(ModId.of(id)).orElse(null);
    }

    static boolean ended(ModCivState.Quest q) { return q.stage.equals(QuestDef.DONE) || q.stage.equals(QuestDef.FAILED); }

    /** the stage a quest is in, or null: not under way, or its mod is off or has no such stage any more */
    static QuestDef.Stage stage(Civ c, QuestDef d) {
        ModCivState.Quest q = c.modState.quests.get(d.id().toString());
        return q == null ? null : d.stage(q.stage);
    }

    static double daysLeft(Civ c, QuestDef d) {
        QuestDef.Stage s = stage(c, d);
        return s == null || s.days() == 0 ? Double.POSITIVE_INFINITY : Math.max(0, c.modState.quests.get(d.id().toString()).since + s.days() - Homeland.clock(c));
    }

    /** once a day: goals met, time run out, and stories that begin */
    static void day(Civ c, Galaxy g, int day) {
        if (g == null) return;
        c.modState.vanilla = c.res;
        for (QuestDef d : all(c)) {
            ModCivState.Quest q = c.modState.quests.get(d.id().toString());
            if (q != null && !ended(q)) {
                step(c, g, d, q);
                continue;
            }
            QuestDef.Start s = d.start();
            if (s.day() < 0 || day < s.day() || q != null && (s.repeatEvery() == 0 || Homeland.clock(c) - q.since < s.repeatEvery())) continue;
            boolean ready = true;
            for (ModId a : s.after()) {
                ModCivState.Quest o = c.modState.quests.get(a.toString());
                if (o == null || !o.stage.equals(QuestDef.DONE)) ready = false;
            }
            for (GameModeDef.Condition x : s.conditions()) if (!GameModes.met(c, x)) ready = false;
            if (ready && roll(g, d.id().toString(), day) < s.chance()) start(c, g, d);
        }
        if (!Homeland.on(c)) Roles.arrivals(c, g, day);
        ModGameplay.daily(c, g, day);
    }

    static double roll(Galaxy g, String what, int day) { return new Random(g.seed * 0x9E3779B97F4A7C15L + what.hashCode() * 31L + day * 7919L).nextDouble(); }

    private static void step(Civ c, Galaxy g, QuestDef d, ModCivState.Quest q) {
        QuestDef.Stage s = d.stage(q.stage);
        if (s == null) { // the mod no longer has this stage
            go(c, g, d, q, QuestDef.FAILED);
            return;
        }
        boolean late = s.days() > 0 && Homeland.clock(c) - q.since >= s.days();
        if (s.goals().isEmpty() && s.choices().isEmpty()) {
            if (s.days() == 0 || late) over(c, g, d, q, s, s.effects(), s.next());
            return;
        }
        boolean met = !s.goals().isEmpty();
        for (GameModeDef.Condition x : s.goals()) if (!GameModes.met(c, x)) met = false;
        if (met) over(c, g, d, q, s, s.effects(), s.next());
        else if (late) over(c, g, d, q, s, s.late(), s.onLate());
    }

    /** space has been reached: stories that wait for something only the ages before it had are over, without a word */
    static void leave(Civ c) {
        for (var e : c.modState.quests.entrySet()) {
            ModCivState.Quest q = e.getValue();
            QuestDef d = ended(q) ? null : def(e.getKey());
            QuestDef.Stage s = d == null ? null : d.stage(q.stage);
            if (s == null || !s.choices().isEmpty() || s.days() > 0) continue;
            for (GameModeDef.Condition x : s.goals()) if (old(x) && !GameModes.met(c, x)) {
                q.stage = QuestDef.FAILED;
                break;
            }
        }
    }

    /** something that can only be done before space travel */
    private static boolean old(GameModeDef.Condition x) {
        switch (x.type()) {
            case "people": case "regions": case "stability": case "health": case "age": case "choice": case "country_war":
            case "tribe_met": case "tribe_unmet": case "tribe_behind":
            case "generation": case "heirs": case "partner": case "no_partner": case "partner_tribe": case "partner_country": return true;
            case "tech": return aged(x.target());
            case "building": {
                var b = PlanetMap.def(x.target().toString());
                return b != null && b.requiredTech() != null && aged(b.requiredTech());
            }
            default: return false;
        }
    }

    private static boolean aged(ModId tech) {
        GameContentRegistry reg = GameModes.registry();
        var t = reg == null || tech == null ? null : reg.techs().get(tech).orElse(null);
        return t != null && t.age() != null;
    }

    static boolean start(Civ c, Galaxy g, QuestDef d) {
        ModCivState.Quest q = c.modState.quests.get(d.id().toString());
        if (q != null && !ended(q)) return false;
        q = new ModCivState.Quest();
        c.modState.quests.put(d.id().toString(), q);
        c.events.add(Homeland.told(c, d.title()) + " begins: see " + Homeland.page(c));
        go(c, g, d, q, d.stages().get(0).id());
        return true;
    }

    /** the player picks one of the stage's choices */
    static boolean choose(Civ c, Galaxy g, QuestDef d, QuestDef.Stage s, int choice) {
        if (g == null || s == null || s != stage(c, d) || choice < 0 || choice >= s.choices().size()) return false;
        QuestDef.Choice x = s.choices().get(choice);
        over(c, g, d, c.modState.quests.get(d.id().toString()), s, x.effects(), x.next());
        return true;
    }

    private static void over(Civ c, Galaxy g, QuestDef d, ModCivState.Quest q, QuestDef.Stage s, List<Effect> effects, String next) {
        int moves = q.moves;
        for (Effect e : effects) apply(c, g, d.id(), e);
        if (q.moves == moves) go(c, g, d, q, next == null ? d.after(s) : next); // unless what it did moved it on already
    }

    /** into a stage, and on through those that are over at once. A circle of them goes on tomorrow */
    static void go(Civ c, Galaxy g, QuestDef d, ModCivState.Quest q, String next) {
        for (int n = 0; n < 64; n++) {
            q.stage = next;
            q.since = Homeland.clock(c);
            int moves = ++q.moves;
            c.hooks.quest(d.id(), next);
            if (q.moves != moves) return;
            if (ended(q)) {
                c.events.add(Homeland.told(c, d.title()) + (next.equals(QuestDef.DONE) ? " is complete" : " has failed"));
                return;
            }
            QuestDef.Stage s = d.stage(next);
            if (s == null) return;
            for (Effect e : s.begin()) apply(c, g, d.id(), e);
            if (q.moves != moves || !s.goals().isEmpty() || !s.choices().isEmpty() || s.days() > 0) return;
            for (Effect e : s.effects()) apply(c, g, d.id(), e);
            if (q.moves != moves) return;
            next = s.next() == null ? d.after(s) : s.next();
        }
    }

    // ---------------------------------------------------------------- what they do

    /** what refers to something that isn't there does nothing but say its text */
    static void apply(Civ c, Galaxy g, ModId source, Effect e) {
        GameContentRegistry reg = GameModes.registry();
        if (reg == null || g == null) return;
        c.modState.vanilla = c.res;
        if (Homeland.apply(c, e)) {
            if (!e.text().isEmpty()) c.events.add(Homeland.told(c, e.text()));
            return;
        }
        Civ.Rival r = e.target() == null ? null : Roles.from(c, e.target());
        switch (e.type()) {
            case "resource":
                if (reg.resources().contains(e.target())) c.modState.addResource(e.target(), e.amount());
                break;
            case "tech":
                ModGameplay.learn(c, e.target());
                break;
            case "modifier": {
                var mine = c.modState.modifiers.get(source.toString());
                double now = mine == null ? 1 : mine.getOrDefault(e.key(), 1.0);
                c.modState.addModifier(source, ModifierKey.valueOf(e.key()), Math.max(1e-3, Math.min(1e3, now * e.amount())));
                break;
            }
            case "warships":
                c.fleet = Math.max(0, Math.min(1e6, c.fleet + e.amount()));
                break;
            case "reputation":
                c.reputation = Math.max(0, Math.min(100, c.reputation + e.amount()));
                break;
            case "attitude":
                for (Civ.Rival o : c.rivals) if (!o.gone && (e.target() == null ? o.met : o == r)) Diplomacy.mood(o, e.amount());
                break;
            case "war":
                if (r != null) War.force(c, g, r, false);
                break;
            case "peace":
                if (r != null && r.war) War.makePeace(c, r);
                break;
            case "civilization":
                reg.civilizations().get(e.target()).ifPresent(d -> Roles.arrive(c, g, d));
                break;
            case "pirates":
                for (int i = 0; i < (int) e.amount() && c.pbase >= 0; i++) Pirates.launch(c, g);
                break;
            case "quest": {
                QuestDef q = def(e.target().toString());
                if (q != null) start(c, g, q);
                break;
            }
            case "event":
                if (c.modState.pendingEventId.isEmpty() && reg.events().contains(e.target())) {
                    c.modState.pendingEventId = e.target().toString();
                    reg.events().get(e.target()).ifPresent(d -> Homeland.speaks(c, d));
                }
                break;
            case "reveal": {
                int[] d = Rivals.bfs(g, List.of(c.homeSys), (int) e.amount());
                for (int i = 0; i < d.length; i++) if (d[i] >= 0) c.seen.add(i);
                break;
            }
            default: // message
        }
        if (!e.text().isEmpty()) c.events.add(Homeland.told(c, e.text()));
    }
}
