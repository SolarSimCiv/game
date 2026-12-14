package net.notaglitch.SolarSim;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import net.notaglitch.SolarSim.JavaRandom;

// Original Android CivView's purely model-level home-system creation,
// extracted unchanged into an Android-independent browser class.
final class WebHome {
    static final double HOME_GAP=1.5, MOON_SPACING=6.0;
    static boolean sistersOn=true;
    static Galaxy.Planet ensureHome(Galaxy.StarSys s, String preferred, int species) {
        Galaxy.Planet home = null;
        for (Galaxy.Planet p : s.planets) {
            if (preferred != null && p.name.equals(preferred)) home = p;
        }
        if (home == null) for (Galaxy.Planet p : s.planets) if (p.type == 10) home = p;
        if (home == null) for (Galaxy.Planet p : s.planets) if (p.type == 3 || p.type == 2) home = p;
        if (home == null) {
            double hz = Galaxy.genHz(s);
            double best = 1e18;
            for (Galaxy.Planet p : s.planets) {
                double d = Math.abs(Math.log(p.a / hz));
                if (d < best) {
                    best = d;
                    home = p;
                }
            }
        }
        if (home == null) {
            return null;
        }
        JavaRandom r = new JavaRandom(s.seed ^ 0x5EEDL);
        if (home.type != 10) {
            home.type = 10;
            home.color = Body.planetColor(10, r);
            home.rings = false;
        }
        home.m = Math.max(3.0, Math.min(9.0, home.m < 1 ? 5.0 : home.m)); // up to a small super-Earth (r 1.04): heavier homes are hard to leave
        double M = s.totalMass();
        double pr = 0.5 * Math.cbrt(home.m);
        double ratio = Math.cbrt(home.m / (3 * M));
        // room for two moons well inside the Hill sphere (binary stars tug harder, so circle further out)
        double needA = (s.kind == 4 ? 22.0 : 17.0) * pr / ratio;
        if (home.a < needA) {
            // move the homeworld (and everything beyond it) outward so it can hold moons in stable orbits
            double oldA = home.a;
            home.a = needA;
            ArrayList<Galaxy.Planet> outer = new ArrayList<>();
            for (Galaxy.Planet p : s.planets) if (p != home && p.host < 0 && p.a >= oldA) outer.add(p);
            Collections.sort(outer, new Comparator<Galaxy.Planet>() {
                public int compare(Galaxy.Planet a, Galaxy.Planet b) {
                    return Double.compare(a.a, b.a);
                }
            });
            double prev = home.a;
            for (Galaxy.Planet p : outer) {
                p.a = Math.max(p.a, prev * (prev == home.a ? HOME_GAP : 1.35));
                prev = p.a;
            }
        }
        // keep the next planet out at a respectful distance: its pull strips the homeworld's moons
        {
            ArrayList<Galaxy.Planet> outer = new ArrayList<>();
            for (Galaxy.Planet p : s.planets) if (p != home && p.host < 0 && p.a > home.a) outer.add(p);
            Collections.sort(outer, new Comparator<Galaxy.Planet>() {
                public int compare(Galaxy.Planet a, Galaxy.Planet b) {
                    return Double.compare(a.a, b.a);
                }
            });
            double prev = home.a;
            for (Galaxy.Planet p : outer) {
                p.a = Math.max(p.a, prev * (prev == home.a ? HOME_GAP : 1.35));
                prev = p.a;
            }
        }
        double hillR = home.a * ratio;
        // moons sit deep inside the Hill sphere, where neighbours and companion stars can't pull them away
        java.util.Collections.sort(home.moons, new Comparator<Galaxy.Moon>() {
            public int compare(Galaxy.Moon a, Galaxy.Moon b) {
                return Double.compare(a.d, b.d);
            }
        });
        int nm = Math.max(2, home.moons.size());
        double[] mm = new double[nm];
        for (int i = 0; i < nm; i++) mm[i] = i < home.moons.size() && home.moons.size() >= 2 ? home.moons.get(i).m : (i == 0 ? 0.012 : 0.007);
        double[] band = moonBand(pr, hillR * (s.kind == 4 ? 0.75 : 1), home.m, mm, MOON_SPACING);
        while (home.moons.size() > band.length) home.moons.remove(home.moons.size() - 1);
        if (home.moons.size() < 2) {
            home.moons.clear();
            band = moonBand(pr, hillR * (s.kind == 4 ? 0.75 : 1), home.m, new double[]{0.012, 0.007}, MOON_SPACING); // spaced for the new moons' own masses
            for (int i = 0; i < Math.min(2, band.length); i++) {
                Galaxy.Moon m = new Galaxy.Moon();
                m.m = i == 0 ? 0.012 : 0.007;
                m.type = i == 0 ? 0 : 4;
                m.color = Body.planetColor(m.type, r);
                m.name = home.name + (i == 0 ? " I" : " II");
                home.moons.add(m);
            }
        }
        for (int i = 0; i < home.moons.size(); i++) home.moons.get(i).d = band[i];
        if (sistersOn) ensureSister(s, home, species);
        Galaxy.spaceFrom(s, home, M); // the next world out (often the new sister) must not pull home's moons away
        Galaxy.spaceGiants(s, M); // the moves above (and a new sister world) can squeeze a heavy giant against a neighbour again
        Galaxy.refitBelts(s, M); // and a belt made for the old layout can now run through home or its sister
        Galaxy.fitMoons(s); // worlds that moved in have a smaller Hill sphere: leave out the moons they can no longer hold
        return home;
    }

    static Galaxy.Planet sisterOf(Galaxy.StarSys s) {
        if (s == null) return null;
        for (Galaxy.Planet p : s.planets) if (Galaxy.isSister(p.tag)) return p;
        return null;
    }

    static void ensureSister(Galaxy.StarSys s, Galaxy.Planet home, int species) {
        if (sisterOf(s) != null) return;
        JavaRandom r = new JavaRandom(s.seed ^ 0x5157E2L);
        int[] tags = Galaxy.SISTER_TAGS;
        if (species != Civ.SP_AQUATIC) {
            ArrayList<Integer> land = new ArrayList<>();
            for (int t : tags) if (Galaxy.sisterType(t) == 3) land.add(t);
            tags = new int[land.size()];
            for (int i = 0; i < tags.length; i++) tags[i] = land.get(i);
        }
        Galaxy.Planet sis = null;
        double best = 1e18;
        // 1) an ocean or terran planet already here
        for (Galaxy.Planet p : s.planets) {
            if (p == home || p.host >= 0 || p.tag != 0 || !(p.type == 3 || (p.type == 2 && species == Civ.SP_AQUATIC))) continue;
            double d = Math.abs(Math.log(p.a / home.a));
            if (d < best) {
                best = d;
                sis = p;
            }
        }
        if (sis != null) {
            // pick an archetype that matches its surface
            ArrayList<Integer> ok = new ArrayList<>();
            for (int t : tags) if (Galaxy.sisterType(t) == sis.type) ok.add(t);
            sis.tag = ok.get(r.nextInt(ok.size()));
            return;
        }
        int tag = tags[r.nextInt(tags.length)];
        int type = Galaxy.sisterType(tag);
        // 2) the nearest rocky planet becomes habitable
        best = 1e18;
        for (Galaxy.Planet p : s.planets) {
            if (p == home || p.host >= 0 || p.tag != 0 || !Civ.solid(p.type) || p.type == 9 || p.type == 10) continue;
            double d = Math.abs(Math.log(p.a / home.a));
            if (d < Math.log(2.6) && d < best) {
                best = d;
                sis = p;
            }
        }
        if (sis != null) {
            sis.type = type;
            sis.color = Body.planetColor(type, r);
            sis.rings = false;
            sis.tag = tag;
            return;
        }
        // 3) a new small planet next door (outside the homeworld, pushing the outer planets out if needed)
        sis = new Galaxy.Planet();
        char letter = 'b';
        boolean taken = true;
        while (taken) {
            taken = false;
            for (Galaxy.Planet p : s.planets) if (p.name.equals(s.name + " " + letter)) taken = true;
            if (taken) letter++;
        }
        sis.name = s.name + " " + letter;
        sis.type = type;
        sis.tag = tag;
        sis.m = 1.2 + r.nextDouble();
        sis.color = Body.planetColor(type, r);
        Galaxy.Planet inner = null, outer = null;
        for (Galaxy.Planet p : s.planets) {
            if (p == home || p.host >= 0) continue;
            if (p.a > home.a && (outer == null || p.a < outer.a)) outer = p;
            if (p.a < home.a && (inner == null || p.a > inner.a)) inner = p;
        }
        double out = home.a * 1.55, in = home.a / 1.55;
        if (outer == null || outer.a >= out * 1.4) {
            sis.a = out;
        } else if ((inner == null || inner.a <= in / 1.4) && in > Galaxy.genHz(s) * 0.35) {
            sis.a = in;
        } else {
            sis.a = out;
            ArrayList<Galaxy.Planet> push = new ArrayList<>();
            for (Galaxy.Planet p : s.planets) if (p.host < 0 && p.a > home.a) push.add(p);
            Collections.sort(push, new Comparator<Galaxy.Planet>() {
                public int compare(Galaxy.Planet a, Galaxy.Planet b) {
                    return Double.compare(a.a, b.a);
                }
            });
            double prev = sis.a;
            for (Galaxy.Planet p : push) {
                p.a = Math.max(p.a, prev * 1.4);
                prev = p.a;
            }
        }
        int at = 0;
        while (at < s.planets.size() && s.planets.get(at).a < sis.a) at++;
        s.planets.add(at, sis);
    }

    static double[] moonBand(double pr, double hillR, double pm, double[] mm, double k) {
        double lo = Math.max(pr * 2.6, hillR * 0.11), hi = hillR * 0.4;
        ArrayList<Double> d = new ArrayList<>();
        d.add(Math.min(lo, hi));
        for (int i = 1; i < mm.length; i++) {
            double h = Math.cbrt((mm[i] + mm[i - 1]) / (3 * Math.max(1e-9, pm))) * k / 2; // half the gap, as a share of the mean distance
            double f = h < 0.9 ? Math.max(1.25, (1 + h) / (1 - h)) : 99;
            double next = d.get(i - 1) * f;
            if (next > hi) break;
            d.add(next);
        }
        double[] out = new double[d.size()];
        for (int i = 0; i < out.length; i++) out[i] = d.get(i);
        return out;
    }
}
