package net.notaglitch.SolarSim.mods;

import net.notaglitch.solarsim.api.ModId;
import net.notaglitch.solarsim.api.registry.RuleDef;
import net.notaglitch.solarsim.api.sim.ModifierKey;

import java.util.Collection;
import java.util.function.Consumer;

/**
 * Evaluates declarative {@code data/rules/*.json} ({@link RuleDef}) entries identically on
 * Android, Desktop, Dedicated Server, and Console/iDevice ports. Only the one who runs the galaxy ({@code act}) lets
 * rules change it; a joiner only sees the messages meant for every player.
 */
public final class RuleEngine {
    private RuleEngine() {}

    public static void evaluate(
            Collection<RuleDef> rules,
            String trigger,
            int day,
            String techId,
            String craftId,
            String speciesId,
            ModCivState state,
            boolean act,
            Consumer<String> toast,
            Consumer<String> broadcast
    ) {
        if (rules == null || rules.isEmpty() || trigger == null) return;
        String trig = trigger.trim().toLowerCase();
        for (RuleDef rule : rules) {
            if (!trig.equals(rule.trigger())) continue;
            RuleDef.Condition c = rule.condition();
            if (day < c.minDay()) continue;
            if (c.everyDays() > 0 && (day <= 0 || day % c.everyDays() != 0)) continue;
            if (c.techId() != null) {
                String req = c.techId().toString();
                if (trig.equals("tech_researched")) {
                    if (techId == null || !req.equals(techId)) continue;
                } else if (state == null || !state.unlockedTechs.contains(req)) {
                    continue;
                }
            }
            if (c.craftId() != null) {
                if (craftId == null || !c.craftId().toString().equals(craftId)) continue;
            }
            if (c.speciesId() != null) {
                if (speciesId == null) continue;
                String want = c.speciesId().toLowerCase(java.util.Locale.ROOT);
                if (!speciesId.equals(want.indexOf(':') < 0 ? "solarsim:" + want : want)) continue; // "robotic" is the game's own
            }
            for (RuleDef.Action a : rule.actions()) {
                applyAction(rule.id(), a, act ? state : null, toast, act ? broadcast : null);
            }
        }
    }

    private static void applyAction(ModId ruleId, RuleDef.Action a, ModCivState state,
                                    Consumer<String> toast, Consumer<String> broadcast) {
        switch (a.type()) {
            case "add_resource":
                if (state != null && a.targetId() != null) {
                    state.addResource(a.targetId(), a.amount());
                }
                break;
            case "add_modifier":
                if (state != null && a.modifierKey() != null) {
                    try {
                        ModifierKey mk = ModifierKey.valueOf(a.modifierKey().trim().toUpperCase());
                        state.addModifier(ruleId, mk, a.amount());
                    } catch (IllegalArgumentException ignored) {}
                }
                break;
            case "unlock_tech":
                if (state != null && a.targetId() != null) {
                    state.unlockedTechs.add(a.targetId().toString());
                }
                break;
            case "toast":
                if (toast != null && a.message() != null) toast.accept(a.message());
                break;
            case "broadcast": // only the host says it, to everyone
                if (broadcast != null && a.message() != null) broadcast.accept(a.message());
                break;
            default:
                break;
        }
    }
}
