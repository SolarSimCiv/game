package net.notaglitch.SolarSim;

import java.util.ArrayList;
import java.util.List;
import java.util.Random;
import net.notaglitch.SolarSim.PeopleArt.BirdArt;
import net.notaglitch.SolarSim.PeopleArt.Look;
import net.notaglitch.SolarSim.PeopleArt.LynxArt;
import net.notaglitch.SolarSim.PeopleArt.MixArt;
import net.notaglitch.solarsim.api.registry.PersonDef;

/**
 * People put together from anyone (PeopleArt.CUSTOM): whose head, body, arms, legs, tail and back they can have, and who
 * is related to them. Nothing is drawn here, so servers can use it. The same numbers always give the same person.
 */
final class Mixed {
    private Mixed() {}

    /** the kind of a donor that is a mod's people: its sub is then where that is in {@link #folks} */
    static final int FOLK = 9;

    /** the mods' peoples that have a body to take things from */
    static List<PersonDef> folks() {
        List<PersonDef> out = new ArrayList<>();
        for (PersonDef d : ModPeople.all()) if (!d.kind().equals("custom")) out.add(d);
        return out;
    }

    // ---------------------------------------------------------------- donors: kind, sub, and for machines and Astrolynx tails which one; null for none

    private static final int A = PeopleArt.ANIMAL, R = PeopleArt.REPTILE, Q = PeopleArt.AQUATIC, M = PeopleArt.ROBOT, I = PeopleArt.INSECT, L = PeopleArt.ASTRO, V = PeopleArt.AVIAN;
    private static final int[][][] FROM = {
            heads(),
            row(M, PeopleArt.R_BODIES, new int[][]{{0, 0}, {A, PeopleArt.DOG}, {A, PeopleArt.CAT}, {A, PeopleArt.SNOW}, {A, PeopleArt.HAMSTER}, {R, PeopleArt.GECKO}, {R, PeopleArt.FROG}, {Q, PeopleArt.REEF}, {Q, PeopleArt.SEAL}, {I, 0}, {L, 0}, {V, 1}, {V, 2}}),
            arms(), arms(),
            row(M, PeopleArt.R_LEGS, new int[][]{{0, 0}, {A, PeopleArt.DOG}, {A, PeopleArt.BEAR}, {A, PeopleArt.DEER}, {A, PeopleArt.CAT}, {A, PeopleArt.SNOW}, {A, PeopleArt.HAMSTER}, {R, PeopleArt.GECKO}, {R, PeopleArt.TURTLE}, {Q, PeopleArt.REEF}, {I, 0}, {L, 0}, {V, 0}, {V, 2}}),
            row(L, LynxArt.TAILS.length, new int[][]{null, {A, PeopleArt.CAT}, {A, PeopleArt.DOG}, {A, PeopleArt.FOX}, {A, PeopleArt.WOLF}, {A, PeopleArt.RACCOON}, {A, PeopleArt.PANDA}, {A, PeopleArt.SNOW}, {A, PeopleArt.LION}, {A, PeopleArt.MOUSE}, {A, PeopleArt.RABBIT}, {A, PeopleArt.HAMSTER},
                    {R, PeopleArt.GECKO}, {R, PeopleArt.CROC}, {R, PeopleArt.CHAMELEON}, {R, PeopleArt.TURTLE}, {Q, PeopleArt.REEF}, {Q, PeopleArt.ORCA}, {I, 0}, {I, 1}, {V, 0}, {V, 1}, {V, 2}, {V, 4}}),
            packs()};

    private static int[][] row(int kind, int n, int[][] first) {
        int[][] out = new int[first.length + n][];
        for (int i = 0; i < first.length; i++) out[i] = first[i] == null ? null : new int[]{first[i][0], first[i][1], 0};
        for (int i = 0; i < n; i++) out[first.length + i] = new int[]{kind, 0, i};
        return out;
    }

    private static int[][] heads() {
        List<int[]> all = new ArrayList<>();
        for (int kind = 0; kind < PeopleArt.KINDS.length; kind++) if (kind != M) for (int sub = 0; sub < PeopleArt.SUBS[kind].length; sub++) all.add(new int[]{kind, sub});
        return row(M, PeopleArt.R_HEADS, all.toArray(new int[0][]));
    }

    private static int[][] arms() {
        return row(M, PeopleArt.R_ARMS, new int[][]{{0, 0}, {A, PeopleArt.DOG}, {A, PeopleArt.CAT}, {A, PeopleArt.SNOW}, {A, PeopleArt.HAMSTER}, {R, PeopleArt.GECKO}, {R, PeopleArt.FROG}, {Q, PeopleArt.REEF}, {Q, PeopleArt.SEAL}, {I, 0}, {L, 0}, {V, 0}, {V, 1}, {V, 2}});
    }

    private static int[][] packs() {
        int[][] all = row(M, PeopleArt.R_PACKS, new int[][]{null, {I, 0}, {I, 1}, {R, PeopleArt.TURTLE}, {Q, PeopleArt.SHARK}});
        List<int[]> out = new ArrayList<>();
        for (int[] f : all) if (f == null || f[0] != M || f[2] > 0) out.add(f);
        return out.toArray(new int[0][]);
    }

    /** whom a region can come from. species: the only one of Civ.SP_* the body may make them, or -1 */
    static List<int[]> donors(int region, List<PersonDef> folks, int species) {
        List<int[]> out = new ArrayList<>();
        for (int[] f : FROM[region]) if (f == null || region != MixArt.BODY || species < 0 || Commander.species(f[0]) == species) out.add(f);
        for (int i = 0; i < folks.size(); i++) {
            if (region == MixArt.TAIL || region == MixArt.BODY && species >= 0 && Commander.species(ModPeople.kind(folks.get(i))) != species) continue;
            boolean behind = region != MixArt.BACK;
            for (PersonDef.Part p : folks.get(i).parts()) behind |= p.slot().equals("behind");
            if (behind) out.add(new int[]{FOLK, i, 0});
        }
        if (region == MixArt.HEAD) for (int i = 0; i < MixArt.PLAIN.length; i++) out.add(new int[]{PeopleArt.CUSTOM, i, 0});
        if (region == MixArt.NEAR || region == MixArt.FAR) out.add(null);
        return out;
    }

    static final String[] R_BODY = {"Boxy", "Barrel", "Wide", "Core", "Bare frame", "Ball", "Layers", "Narrow"}, R_LEG = {"Pistons", "Heavy boots", "Springy", "One wheel", "Treads", "Hover", "Thin", "Coils"},
            R_PACK = {"Nothing", "Backpack", "Exhausts", "Cape", "Solar panels"};

    static String called(int r, int[] f, List<PersonDef> folks) {
        if (f == null) return "None";
        if (f[0] == FOLK) return folks.get(f[1]).name();
        if (f[0] == PeopleArt.CUSTOM) return MixArt.PLAIN[f[1]];
        if (f[0] == M) return r == MixArt.BODY ? R_BODY[f[2]] : r == MixArt.LEGS ? R_LEG[f[2]] : r == MixArt.BACK ? R_PACK[f[2]] : "Machine " + (f[2] + 1);
        if (f[0] == L) return r == MixArt.TAIL ? LynxArt.TAILS[f[2]] : "Astrolynx";
        if (r == MixArt.BACK) return f[0] == I ? PeopleArt.SUBS[f[0]][f[1]] + " wings" : f[0] == R ? "Shell" : "Fin";
        if (f[0] == PeopleArt.HUMAN) return "Human-like";
        return PeopleArt.SUBS[f[0]][f[1]];
    }

    private static int which(int r, Look d) {
        return switch (r) { case MixArt.HEAD -> d.head; case MixArt.BODY -> d.body; case MixArt.LEGS -> d.legKind; case MixArt.TAIL -> d.tail; case MixArt.BACK -> d.pack; default -> d.armA; };
    }

    /** whether that region is from that donor */
    static boolean is(int r, int[] f, Look d, List<PersonDef> folks) {
        if (f == null || d == null) return f == null && d == null;
        if (f[0] == FOLK) return folks.get(f[1]).id().toString().equals(d.people);
        return d.people == null && f[0] == d.kind && f[1] == d.sub && (f[0] != M && (f[0] != L || r != MixArt.TAIL) || f[2] == which(r, d));
    }

    /** one region from someone, in the person's own colors */
    static Look take(Look k, int r, int[] f, long seed, List<PersonDef> folks) {
        if (f == null) return null;
        Look d;
        if (f[0] == FOLK) d = ModPeople.someone(folks.get(f[1]), seed, k.age);
        else if (f[0] == PeopleArt.CUSTOM) { d = new Look(); d.kind = PeopleArt.CUSTOM; d.sub = f[1]; }
        else d = Kin.anyone(f[0], f[1], seed, seed * 31 + 7, k.age);
        if (f[0] == M) {
            d.head = r == MixArt.HEAD ? f[2] : 0;
            d.body = r == MixArt.BODY ? f[2] : 0;
            d.legKind = r == MixArt.LEGS ? f[2] : 0;
            d.pack = r == MixArt.BACK ? f[2] : 0;
            d.armA = r == MixArt.NEAR || r == MixArt.FAR ? f[2] : 0;
        }
        if (f[0] == L && r == MixArt.TAIL) d.tail = f[2];
        if (f[0] == L) d.metal = 0x6A2490;
        d.hat = d.visitor = 0;
        d.oli = d.molly = d.alu = false;
        paint(k, d);
        return d;
    }

    // ---------------------------------------------------------------- colors

    /** skin, belly, markings, hair, eyes and lights, wherever that body keeps them */
    static int[] colors(Look k) { return k.kind == M ? new int[]{k.metal, k.metal2, k.accent, k.accent, k.glow, k.glow} : new int[]{k.skin, k.belly, k.mark, k.hair, k.eye, k.glow}; }

    static void paint(Look k, Look d) { if (d != null && !d.natural) ModPeople.paint(d, colors(k)); }
    static void paint(Look k) { for (Look d : k.of) paint(k, d); }

    /** the colors that region's kind is born with */
    static void natural(Look k, int r, int[] f, long seed, List<PersonDef> folks) {
        Look d = k.of[r];
        if (f == null || f[0] == PeopleArt.CUSTOM) return;
        Look born = f[0] == FOLK ? ModPeople.someone(folks.get(f[1]), seed, k.age) : Kin.anyone(f[0], f[1], seed, seed * 31 + 7, k.age);
        d.skin = born.skin; d.belly = born.belly; d.mark = born.mark; d.hair = born.hair; d.eye = born.eye; d.eye2 = born.eye2; d.glow = born.glow;
        d.metal = born.metal; d.metal2 = born.metal2; d.accent = born.accent; d.coat = born.coat;
        if (born.wing != null) d.wing = born.wing.clone();
    }

    // ---------------------------------------------------------------- whole people

    /** the same person, ready to be taken apart */
    static Look of(Look was) {
        if (was.kind == PeopleArt.CUSTOM) return was.copy();
        Look k = new Look(); // with what belongs to the whole of them
        k.kind = PeopleArt.CUSTOM;
        k.age = was.age; k.child = was.child; k.tall = was.tall; k.wide = was.wide; k.beat = was.beat;
        k.skin = was.skin; k.belly = was.belly; k.mark = was.mark; k.hair = was.hair; k.eye = was.eye; k.eye2 = was.eye2; k.glow = was.glow;
        k.top = was.top; k.legs = was.legs; k.trim = was.trim; k.leather = was.leather; k.metal2 = was.metal2;
        k.bodice = was.bodice; k.hem = was.hem; k.extra = was.extra; k.hat = was.hat; k.item = was.item; k.shoes = was.shoes;
        if (was.kind == M) {
            int[] c = colors(was);
            k.skin = c[0]; k.belly = c[1]; k.mark = k.hair = c[2]; k.eye = k.eye2 = c[4];
            k.top = was.metal2; k.legs = k.trim = was.accent;
            k.leather = 0x4A3428;
            k.bodice = PeopleArt.SLEEVELESS;
            k.hem = PeopleArt.TROUSERS;
        }
        if (k.bodice > PeopleArt.LONG) k.bodice = PeopleArt.LONG;
        k.arms = was.kind == I || was.arms;
        k.of = new Look[MixArt.REGIONS.length];
        for (int i = 0; i < k.of.length; i++) { k.of[i] = was.copy(); k.of[i].visitor = 0; k.of[i].oli = k.of[i].molly = k.of[i].alu = false; }
        if (was.kind == M) { k.of[MixArt.FAR].armA = was.armB; k.of[MixArt.FAR].handA = was.handB; }
        if (was.people != null || was.kind == PeopleArt.HUMAN || was.kind == M || was.kind == R && was.sub == PeopleArt.FROG) k.of[MixArt.TAIL] = null;
        boolean back = was.people != null || was.kind == I || was.kind == R && was.sub == PeopleArt.TURTLE || was.kind == M && was.pack > 0
                || was.kind == Q && (was.sub == PeopleArt.SHARK || was.sub == PeopleArt.ORCA || was.sub == PeopleArt.DOLPHIN);
        if (!back) k.of[MixArt.BACK] = null;
        MixArt.settle(k);
        return k;
    }

    /** a surprise. species: the only one of Civ.SP_* they may be, or -1 */
    static Look surprise(Random random, int age, int species) {
        List<PersonDef> folks = folks();
        int kind = species == Civ.SP_ROBOTIC ? M : species == Civ.SP_AQUATIC ? Q : random.nextInt(4);
        long seed = random.nextLong();
        Look k = of(Kin.anyone(kind, -1, seed, seed + 1, age));
        k.child = false;
        for (int r = 0; r < k.of.length; r++) {
            List<int[]> from = donors(r, folks, species);
            int[] f = from.get(random.nextInt(from.size()));
            if (r == MixArt.HEAD) while (f[0] == PeopleArt.CUSTOM) f = from.get(random.nextInt(from.size())); // these have no face yet
            int same = random.nextInt(4);
            seed = random.nextInt();
            if (r == MixArt.FAR && same > 0) k.of[r] = k.of[MixArt.NEAR] == null ? null : k.of[MixArt.NEAR].copy();
            else k.of[r] = take(k, r, f == null && r < MixArt.TAIL ? from.get(0) : f, seed, folks);
        }
        k.arms = random.nextInt(8) == 0;
        for (int n = random.nextInt(4); n > 0; n--) {
            int p = random.nextInt(MixArt.NAMES.length);
            while (MixArt.GROUP[p] < 2) p = random.nextInt(MixArt.NAMES.length);
            k.stuck = with(k.stuck, MixArt.fresh(p));
        }
        MixArt.settle(k);
        return k;
    }

    static int[] with(int[] all, int[] one) {
        int n = all == null ? 0 : all.length;
        int[] out = new int[n + one.length];
        if (n > 0) System.arraycopy(all, 0, out, 0, n);
        System.arraycopy(one, 0, out, n, one.length);
        return out;
    }

    /** the one on Custom's tile */
    static Look face() {
        Look k = of(PeopleArt.look(A, PeopleArt.FOX, 3, 24, 8));
        k.of[MixArt.BACK] = take(k, MixArt.BACK, new int[]{I, 1, 0}, 4, List.of());
        k.stuck = with(with(null, MixArt.fresh(29)), MixArt.fresh(58));
        return k;
    }

    // ---------------------------------------------------------------- relatives: always put together alike

    /** the clothes and the build of anybody of that age */
    static void clothe(Look k, long world, long self, int age) {
        Look from = Kin.anyone(PeopleArt.HUMAN, 0, world, self, age);
        k.age = age;
        k.top = from.top; k.legs = from.legs; k.trim = from.trim; k.leather = from.leather;
        k.bodice = from.bodice; k.hem = from.hem; k.extra = from.extra; k.item = from.item; k.shoes = from.shoes;
        Look head = k.of[MixArt.HEAD];
        boolean hair = head.style == 2 || head.style == 4 || head.style == 5 || head.style == 9 || head.style == 10; // too tall for a hat
        k.hat = head.kind == PeopleArt.HUMAN && head.people == null && !hair ? from.hat : 0;
        if (head.kind == L) head.head = Kin.anyone(L, 0, world, self, age).head; // visors come with their age
    }

    private static int near(int rgb, long self, int i) {
        int by = (int) (Kin.chance(self, i) * 21) - 10, out = 0;
        for (int at = 16; at >= 0; at -= 8) out |= Math.max(0, Math.min(255, (rgb >> at & 255) + by)) << at;
        return out;
    }

    /** the same region of a relative */
    private static Look alike(Look d, long self, int age) {
        if (d == null) return null;
        if (d.kind == PeopleArt.CUSTOM) return d.copy();
        Look k = Kin.kin(d, self, age);
        k.natural = d.natural;
        k.arms = d.arms;
        if (d.kind == M) { k.head = d.head; k.eyes = d.eyes; k.crown = d.crown; k.body = d.body; k.armA = d.armA; k.handA = d.handA; k.legKind = d.legKind; k.pack = d.pack; }
        if (d.kind == V) k.spread = d.spread;
        return k;
    }

    /** the parts stuck on a relative: horns a little shorter or longer, and not every mark */
    private static int[] stuck(int[] of, long self) {
        if (of == null) return null;
        int[] out = null;
        for (int i = 0; i + MixArt.EACH <= of.length; i += MixArt.EACH) {
            if (MixArt.GROUP[of[i]] == 9 && Kin.chance(self, 400 + i) < 0.3f) continue;
            int[] one = java.util.Arrays.copyOfRange(of, i, i + MixArt.EACH);
            if (MixArt.GROUP[of[i]] > 1) one[MixArt.SIZE] = Math.max(25, Math.min(400, Math.round(one[MixArt.SIZE] * (0.88f + 0.24f * Kin.chance(self, 440 + i / MixArt.EACH)))));
            out = with(out, one);
        }
        return out;
    }

    /** one of the commander's people: put together alike, in the commander's colors or those of one of two old families */
    static Look kin(Look boss, long self, int age) {
        long people = boss.skin * 31L + boss.mark;
        Look k = boss.copy();
        k.child = false;
        for (int i = 0; i < k.of.length; i++) k.of[i] = alike(boss.of[i], self, age);
        clothe(k, people, people * 13 + self, age);
        Look build = Kin.anyone(PeopleArt.HUMAN, 0, people, people * 13 + self, age);
        k.tall = build.tall;
        k.wide = (build.wide + boss.wide) / 2;
        k.beat = build.beat;
        float f = Kin.chance(self, 1);
        if (f >= 0.5f) {
            boolean one = f < 0.78f;
            k.skin = PeopleArt.mix(boss.skin, one ? boss.mark : boss.belly, 0.38f);
            k.mark = PeopleArt.mix(boss.mark, one ? 0x181420 : boss.skin, 0.35f);
            k.hair = PeopleArt.mix(boss.hair, one ? boss.belly : boss.mark, 0.4f);
        }
        k.skin = near(k.skin, self, 2);
        k.mark = near(k.mark, self, 3);
        if (Kin.chance(self, 4) >= 0.5f) k.eye = k.eye2 = Kin.anyone(A, PeopleArt.CAT, people, self, age).eye;
        k.stuck = stuck(boss.stuck, self);
        paint(k);
        MixArt.settle(k);
        return k;
    }

    /** put together alike, but from elsewhere: in colors of their own, and strangers often with another tail */
    static Look other(Look of, long seed, int age, boolean strange) {
        Look k = kin(of, seed, age), from = Kin.anyone(A, new int[]{PeopleArt.FOX, PeopleArt.WOLF, PeopleArt.DOG, PeopleArt.RABBIT}[(int) (Kin.chance(seed, 61) * 4)], seed, seed + 5, age);
        k.skin = from.skin; k.belly = from.belly; k.mark = from.mark; k.hair = from.hair; k.eye = k.eye2 = from.eye;
        if (strange && Kin.chance(seed, 62) < 0.6f) k.of[MixArt.TAIL] = take(k, MixArt.TAIL, FROM[MixArt.TAIL][(int) (Kin.chance(seed, 63) * FROM[MixArt.TAIL].length)], seed, List.of());
        paint(k);
        MixArt.settle(k);
        return k;
    }

    /** the places of each region's parts */
    private static final int[] HOLDS = {0, 1, 2, 3, 0, -1, -1};

    /**
     * The child of a, who is mixed, and b. Each region is whole from one of them, with what is stuck on it; from b only if
     * they are mixed too. Colors are from both
     */
    static Look child(Look a, Look b, long self, int age) {
        Look k = kin(a, self, age);
        k.stuck = null;
        for (int i = 0; i < k.of.length; i++) {
            boolean theirs = b.kind == PeopleArt.CUSTOM && Kin.chance(self, 500 + i) < 0.45f;
            Look from = theirs ? b : a;
            k.of[i] = from.of[i] == null ? null : from.of[i].copy();
            if (from.stuck != null) for (int j = 0; j < from.stuck.length; j += MixArt.EACH) {
                int place = from.stuck[j + MixArt.PLACE];
                if ((i == MixArt.LEGS ? place > 3 : place == HOLDS[i] && i < MixArt.LEGS) && (k.stuck == null || k.stuck.length < MixArt.MOST * MixArt.EACH)) k.stuck = with(k.stuck, java.util.Arrays.copyOfRange(from.stuck, j, j + MixArt.EACH));
            }
        }
        int[] one = colors(a), two = colors(b), is = new int[6];
        int theirs = 0;
        for (int i = 0; i < 6; i++) { boolean take = Kin.chance(self, 520 + i) < 0.45f; is[i] = take ? two[i] : one[i]; if (take && i < 5) theirs++; }
        if (theirs == 0) is[4] = two[4];
        if (theirs == 5) is[0] = one[0];
        if (theirs < 2) is[0] = PeopleArt.mix(is[0], two[0], 0.4f);
        k.skin = is[0]; k.belly = is[1]; k.mark = is[2]; k.hair = is[3]; k.eye = k.eye2 = is[4]; k.glow = is[5];
        k.tall = k.tall * 0.4f + (a.tall + b.tall) * 0.3f;
        k.wide = k.wide * 0.4f + (a.wide + b.wide) * 0.3f;
        clothe(k, a.skin, self, age);
        k.hat = 0;
        paint(k);
        MixArt.settle(k);
        return k;
    }

    static Look dressed(Look k, int age, long seed) {
        Look to = k.copy();
        clothe(to, k.skin, seed, age);
        MixArt.settle(to);
        return to;
    }

    static Look aged(Look k, float by) {
        Look to = k.copy();
        int gray = 0xD8D8DC;
        to.hair = PeopleArt.mix(k.hair, gray, 0.85f * by);
        to.skin = PeopleArt.mix(k.skin, gray, 0.22f * by);
        to.mark = PeopleArt.mix(k.mark, gray, 0.3f * by);
        for (int i = 0; i < to.of.length; i++) if (to.of[i] != null) to.of[i] = Kin.aged(to.of[i], by);
        if (by > 0.6f) to.item = PeopleArt.STAFF;
        MixArt.settle(to);
        return to;
    }
}
