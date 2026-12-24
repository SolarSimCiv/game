package net.notaglitch.SolarSim;

import java.util.ArrayList;
import java.util.List;
import net.notaglitch.solarsim.api.sim.ForceField;

/** What mods' force fields do to craft in free flight: the same in flight and in every predicted path. */
final class SimFields {
    private SimFields() {}

    /** the fields that count in a system now */
    static List<ForceField> in(Civ civ, int sys) {
        if (civ == null || civ.modState.fieldsNow.isEmpty()) return List.of();
        List<ForceField> out = new ArrayList<>();
        for (ForceField f : civ.modState.fieldsNow) if (f.systemId() == sys) out.add(f);
        return out;
    }

    /** adds one field's push on something at (x, y) moving at (vx, vy) to a; the body it goes with is at (bx, by) */
    static void add(ForceField f, double bx, double by, double bvx, double bvy, double x, double y, double vx, double vy, double[] a) {
        double dx = bx + f.x() - x, dy = by + f.y() - y, d2 = dx * dx + dy * dy;
        if (d2 > f.radius() * f.radius()) return;
        d2 += 0.01;
        double p = f.pull() * SimView.G / (d2 * Math.sqrt(d2));
        a[0] += dx * p - f.drag() * (vx - bvx);
        a[1] += dy * p - f.drag() * (vy - bvy);
    }

    /** on top of gravity, for the craft in the system on screen */
    static void accelerate(SimView v) {
        if (v.civ == null || v.currentSystem == null) return;
        List<ForceField> fields = in(v.civ, v.currentSystem.index);
        if (fields.isEmpty()) return;
        double[] a = new double[2];
        for (ForceField f : fields) {
            Body on = f.bodyName() == null ? null : v.civView.find(f.bodyName());
            if (f.bodyName() != null && (on == null || !on.alive)) continue;
            for (Body b : v.bodies) {
                if (b.craft == 0 || !b.alive || b.eater != null || !(b.civ instanceof Civ.CraftRec) || v.civView.railed(b)) continue;
                a[0] = a[1] = 0;
                add(f, on == null ? 0 : on.x, on == null ? 0 : on.y, on == null ? 0 : on.vx, on == null ? 0 : on.vy, b.x, b.y, b.vx, b.vy, a);
                b.ax += a[0];
                b.ay += a[1];
            }
        }
    }
}
