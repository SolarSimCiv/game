package net.notaglitch.SolarSim;

import java.util.ArrayList;
import java.util.Comparator;

/** Executes saved launch orders on the authoritative simulation thread. */
final class ScheduledLaunchExecutor {
    private static final int ANGLES = 72, POWERS = 11, COARSE = ANGLES * POWERS;
    private static final int BUDGET = 6;
    private final CivView cv;
    private Civ owner;
    private LaunchQueue.Plan active;
    private Body source, destination;
    private int scanned, refineIndex, trial, refinementSteps;
    private double angle, power, score, stepAngle, stepPower;
    private final ArrayList<double[]> best = new ArrayList<>();

    ScheduledLaunchExecutor(CivView cv) { this.cv = cv; }

    boolean busy() { return active != null; }

    void reset() {
        owner = null; active = null; source = null; destination = null;
        best.clear(); scanned = refineIndex = trial = refinementSteps = 0;
        stepAngle = 0;
    }

    void tick() {
        SimView v = cv.v;
        Civ c = cv.civ;
        if (c == null || v.currentSystem == null || v.paused ||
            (v.coop != null && (!v.coop.net.host || v.coop.vsMode())) ||
            cv.autoPhase != 0 || cv.mode == CivView.M_LAUNCH) return;
        if (active != null && (owner != c || active.state != LaunchQueue.QUEUED ||
            active.system != v.currentSystem.index || source == null || !source.alive ||
            destination == null || !destination.alive)) reset();
        if (active == null) begin(c, LaunchQueue.nextInSystem(c, c.day, v.currentSystem.index));
        for (int n = 0; n < BUDGET && active != null; n++) {
            if (scanned < COARSE) {
                int index = scanned++;
                double a = Math.toRadians((index % ANGLES) * 5d);
                double p = .3 + .07 * (index / ANGLES);
                double s = evaluate(a, p);
                if (s < 0) { launch(a, p); return; }
                if (Double.isFinite(s) && s < 1e16) {
                    best.add(new double[] {a, p, s});
                    best.sort(Comparator.comparingDouble(x -> x[2]));
                    if (best.size() > 5) best.remove(best.size() - 1);
                }
                continue;
            }
            if (best.isEmpty() || refineIndex >= best.size()) {
                block("No reachable trajectory at the scheduled time; no resources spent");
                return;
            }
            if (stepAngle == 0) startRefinement();
            double a = angle, p = power;
            switch (trial) {
                case 0: a += stepAngle; break;
                case 1: a -= stepAngle; break;
                case 2: p += stepPower; break;
                default: p -= stepPower; break;
            }
            double s = p >= .06 && p <= 1 ? evaluate(a, p) : Double.POSITIVE_INFINITY;
            if (s < 0) { launch(a, p); return; }
            if (s < score) {
                score = s; angle = a; power = p; trial = 0;
            } else if (++trial >= 4) {
                trial = 0; stepAngle *= .5; stepPower *= .5;
            }
            if (++refinementSteps >= 80 || stepAngle < Math.toRadians(.05)) {
                refineIndex++; stepAngle = 0;
            }
        }
    }

    private void begin(Civ c, LaunchQueue.Plan plan) {
        if (plan == null) return;
        owner = c; active = plan;
        source = destination = null; scanned = refineIndex = 0;
        stepAngle = 0; best.clear();
        for (Body b : cv.launchSites())
            if (b.alive && plan.site.equals(b.name)) { source = b; break; }
        for (Body b : cv.v.bodies)
            if (b.alive && !b.star && b.craft == 0 && b.eater == null && plan.destination.equals(b.name)) {
                destination = b; break;
            }
        if (source == null || destination == null || source == destination) {
            block("Launch site or destination is no longer available"); return;
        }
        if (!c.afford(c.kindCost(plan.kind), 0)) {
            block("Insufficient resources for the scheduled launch"); return;
        }
        if (Sites.isSiteKind(plan.kind) && cv.siteBlock(plan.system, plan.kind) != null) {
            block("The required construction site is not ready"); return;
        }
        if (!Sites.isSiteKind(plan.kind) &&
            !c.affordMats(plan.system, c.kindMats(plan.kind)))
            block("Insufficient materials at the launch system");
    }

    private double evaluate(double a, double p) {
        Body keepSite = cv.autoSite, keepDest = cv.autoDest, keepAim = cv.aimTarget;
        boolean keepPrediction = cv.predOnlyTarget;
        int keepKind = cv.autoKind;
        try {
            cv.autoSite = source; cv.autoDest = destination; cv.autoKind = active.kind;
            return cv.evalAuto(a, p);
        } catch (RuntimeException failure) {
            block("Trajectory prediction failed; no resources spent");
            System.err.println("[scheduled-launch] Prediction error: " + failure);
            return Double.POSITIVE_INFINITY;
        } finally {
            cv.autoSite = keepSite; cv.autoDest = keepDest; cv.autoKind = keepKind;
            cv.aimTarget = keepAim; cv.predOnlyTarget = keepPrediction;
        }
    }

    private void startRefinement() {
        double[] candidate = best.get(refineIndex);
        angle = candidate[0]; power = candidate[1]; score = candidate[2];
        stepAngle = Math.toRadians(2.5); stepPower = .035;
        trial = refinementSteps = 0;
    }

    private void launch(double a, double p) {
        LaunchQueue.Plan plan = active;
        double[] state = cv.launchStateAt(source,
            new double[] {Math.cos(a), Math.sin(a)}, p);
        // Reserve a terminal state before entering the payment/spawn path. If
        // anything throws after charging, a restart must never charge twice.
        plan.state = LaunchQueue.LAUNCHED;
        Civ.CraftRec craft;
        try {
            craft = cv.launchWith(source, state, plan.kind, destination.name);
        } catch (RuntimeException failure) {
            plan.state = LaunchQueue.BLOCKED;
            plan.note = "Unexpected launch error; check server log and craft inventory";
            System.err.println("[scheduled-launch] Launch failed: " + failure);
            reset();
            return;
        }
        if (craft == null) {
            plan.state = LaunchQueue.QUEUED;
            block("Launch failed resource/site validation"); return;
        }
        plan.note = "Launched " + craft.name +
            " toward " + destination.name + " on day " + owner.day;
        owner.events.add("Scheduled launch: " + craft.name + " departed " +
            source.name + " toward " + destination.name);
        reset();
    }

    private void block(String message) {
        LaunchQueue.finish(owner, active, false, message);
        if (owner != null) owner.events.add("Scheduled launch blocked: " + message);
        reset();
    }
}
