package net.notaglitch.SolarSim;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;

/** Durable c7 launch-order ledger, synchronized as part of each civilization. */
final class LaunchQueue {
    static final int MAX_PLANS = 96;
    static final int QUEUED = 0, LAUNCHED = 1, CANCELLED = 2, BLOCKED = 3;
    static final String[] STATUS = {"Queued", "Launched", "Cancelled", "Blocked"};
    static final class Plan {
        int id, system, kind, state;
        String site, destination, note = "";
        double dueDay, createdDay;
    }
    private LaunchQueue() {}
    static Plan add(Civ c, int system, String site, int kind, String destination, double dueDay) {
        if (c == null || system < 0 || site == null || site.isBlank() ||
            destination == null || destination.isBlank() ||
            kind <= 0 || kind >= Civ.KIND_NAMES.length ||
            !Double.isFinite(dueDay) || !Double.isFinite(c.day) ||
            dueDay < c.day || c.launchPlans.size() >= MAX_PLANS ||
            c.launchPlanSeq >= Integer.MAX_VALUE - 1) return null;
        Plan p = new Plan();
        p.id = ++c.launchPlanSeq;
        p.system = system;
        p.site = Civ.esc(site);
        p.kind = kind;
        p.destination = Civ.esc(destination);
        p.dueDay = dueDay;
        p.createdDay = c.day;
        p.state = QUEUED;
        c.launchPlans.add(p);
        return p;
    }
    static boolean cancel(Civ c, int id) {
        if (c == null) return false;
        for (Plan p : c.launchPlans) if (p.id == id && p.state == QUEUED) {
            p.state = CANCELLED;
            return true;
        }
        return false;
    }
    static Plan next(Civ c, double currentDay) {
        if (c == null || !Double.isFinite(currentDay)) return null;
        Plan next = null;
        for (Plan p : c.launchPlans) {
            if (p.state == QUEUED && p.dueDay <= currentDay &&
                (next == null || p.dueDay < next.dueDay ||
                 (p.dueDay == next.dueDay && p.id < next.id))) next = p;
        }
        return next;
    }
    static List<Plan> pending(Civ c) {
        ArrayList<Plan> out = new ArrayList<>();
        if (c != null) for (Plan p : c.launchPlans) if (p.state == QUEUED) out.add(p);
        out.sort(Comparator.<Plan>comparingDouble(p -> p.dueDay).thenComparingInt(p -> p.id));
        return out;
    }
    static void save(Civ c, StringBuilder out) {
        out.append("launchseq\t").append(c.launchPlanSeq).append('\n');
        for (Plan p : c.launchPlans)
            out.append("launchplan\t").append(p.id).append('\t')
               .append(p.system).append('\t').append(Civ.esc(p.site)).append('\t')
               .append(p.kind).append('\t').append(Civ.esc(p.destination)).append('\t')
               .append(p.createdDay).append('\t').append(p.dueDay).append('\t')
               .append(p.state).append('\t').append(Civ.esc(p.note)).append('\n');
    }
    /** Invalid individual records do not make a complete civilization unloadable. */
    static void load(Civ c, String[] f) {
        try {
            if ("launchseq".equals(f[0])) {
                if (f.length >= 2) c.launchPlanSeq = Math.max(c.launchPlanSeq,
                        Math.max(0, Integer.parseInt(f[1])));
                return;
            }
            if (f.length < 9 || c.launchPlans.size() >= MAX_PLANS) return;
            Plan p = new Plan();
            p.id = Integer.parseInt(f[1]);
            p.system = Integer.parseInt(f[2]);
            p.site = f[3];
            p.kind = Integer.parseInt(f[4]);
            p.destination = f[5];
            p.createdDay = Double.parseDouble(f[6]);
            p.dueDay = Double.parseDouble(f[7]);
            p.state = Integer.parseInt(f[8]);
            p.note = f.length >= 10 ? f[9] : "";
            if (p.id < 1 || p.system < 0 || p.site.isBlank() ||
                p.destination.isBlank() || p.kind <= 0 ||
                p.kind >= Civ.KIND_NAMES.length || !Double.isFinite(p.dueDay) ||
                !Double.isFinite(p.createdDay) || p.state < 0 || p.state > BLOCKED) return;
            for (Plan old : c.launchPlans) if (old.id == p.id) return;
            c.launchPlans.add(p);
            c.launchPlanSeq = Math.max(c.launchPlanSeq, p.id);
        } catch (RuntimeException invalid) {
            // A malformed plan must not destroy a galaxy save.
        }
    }
}
