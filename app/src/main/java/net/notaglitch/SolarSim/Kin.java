package net.notaglitch.SolarSim;

import net.notaglitch.SolarSim.PeopleArt.Look;

/** Who is related to whom: a commander's whole people, and the children of two parents. The same numbers always give the same person. */
final class Kin {
    private Kin() {}

    /** a steady chance, 0 to 1 */
    static float chance(long seed, int i) {
        long z = (seed + 0x632BE59BD9B4E019L * (i + 1)) * 0x9E3779B97F4A7C15L;
        z = (z ^ (z >>> 30)) * 0xBF58476D1CE4E5B9L;
        z = (z ^ (z >>> 27)) * 0x94D049BB133111EBL;
        return ((z ^ (z >>> 31)) >>> 40) / (float) (1 << 24);
    }

    /** Oli, Molly, Alu or Violet, of whom there is only one, or a mod's character with a name */
    static boolean named(Look k) { return k.oli || k.molly || k.alu || PeopleArt.violet(k) || k.visitor > 0; }

    /** a person of that body who is none of those with a name */
    static Look anyone(int kind, int sub, long world, long self, int age) {
        for (long s = self; ; s += 1000003) {
            Look k = PeopleArt.look(kind, sub, world, s, age);
            if (!named(k)) return k;
        }
    }

    /** coat, skin and all that is drawn with them, which only fit together */
    private static void coat(Look to, Look from) {
        to.coat = from.coat;
        to.skin = from.skin;
        to.belly = from.belly;
        to.mark = from.mark;
        to.hair = from.hair;
        to.van = from.van;
        to.pattern = from.pattern;
        to.wing = from.wing == null ? null : from.wing.clone();
        to.metal = from.metal;
        to.metal2 = from.metal2;
        to.finish = from.finish;
    }

    private static int near(int rgb, long seed, int i) {
        int by = (int) (chance(seed, i) * 17) - 8, out = 0;
        for (int at = 16; at >= 0; at -= 8) out |= Math.max(0, Math.min(255, (rgb >> at & 255) + by)) << at;
        return out;
    }

    /** the same people of a mod, with that people's limbs */
    private static void belong(Look k, Look to) {
        if (to.people == null) return;
        k.people = to.people;
        k.arms = to.arms;
        k.digit = to.digit;
        k.scaly = to.scaly;
        k.eggs = to.eggs;
        k.shoes = to.shoes;
    }

    /** one of the commander's people: the same body, with a coat from the commander or one of two old families, and often the same eyes, ears or build */
    static Look kin(Look boss, long self, int age) {
        if (boss.of != null) return Mixed.kin(boss, self, age);
        long people = boss.skin * 31L + boss.mark;
        Look k = anyone(boss.kind, boss.sub, people, people * 13 + self, age);
        float f = chance(self, 1);
        // a coat with a name to it is that one's alone: their people have an ordinary one of the same sort
        coat(k, f < 0.5f && !named(boss) || boss.people != null ? boss : anyone(boss.kind, boss.sub, people, people + (f < 0.5f ? 3 : f < 0.78f ? 1 : 2), age));
        if (k.kind != PeopleArt.INSECT && k.kind != PeopleArt.AVIAN || k.people != null) {
            k.skin = near(k.skin, self, 2);
            k.mark = near(k.mark, self, 3);
        }
        if (chance(self, 4) < 0.5f && k.kind != PeopleArt.AVIAN) { k.eye = boss.eye; k.eye2 = boss.eye2; } else if (k.eye2 == 0) k.eye2 = k.eye;
        k.ears = boss.ears; // a people's own
        k.glow = boss.glow;
        k.tail = boss.tail;
        k.tailFur = boss.tailFur;
        if (chance(self, 5) < 0.4f && k.hat < 2 && k.kind != PeopleArt.ASTRO) k.style = boss.style;
        if (k.kind == PeopleArt.ANIMAL && k.sub == PeopleArt.CAT && k.coat == PeopleArt.BALD) k.style = 0;
        k.wide = (k.wide + boss.wide) / 2;
        if (boss.kind == PeopleArt.ROBOT) {
            if (chance(self, 6) < 0.6f) { k.head = boss.head; k.skull = boss.skull; }
            if (chance(self, 7) < 0.6f) k.eyes = boss.eyes;
            if (chance(self, 8) < 0.5f) k.body = boss.body;
            if (chance(self, 9) < 0.5f) k.legKind = boss.legKind;
            if (chance(self, 10) < 0.5f) k.accent = boss.accent;
        }
        belong(k, boss);
        ModPeople.dress(k, self);
        ModPeople.vary(k, self);
        return plainly(k);
    }

    /**
     * The child of a and b: the body of one, and some of the other's colors, eyes, hair and build. Where the parents are of
     * different peoples it is always the body of a, whose family it is. Dressed for the age
     */
    static Look child(Look a, Look b, long self, int age) {
        if (a.of != null) return Mixed.child(a, b, self, age);
        boolean same = a.kind == b.kind && a.sub == b.sub && java.util.Objects.equals(a.people, b.people);
        Look one = !same || chance(self, 1) < 0.5f ? a : b, two = one == a ? b : a;
        Look k = anyone(one.kind, one.sub, one.skin, self, age);
        coat(k, one);
        k.eye = one.eye;
        k.eye2 = one.eye2;
        k.ears = one.ears;
        if (k.kind != PeopleArt.ASTRO) k.style = one.style;
        k.glow = one.glow;
        k.tail = one.tail;
        k.tailWide = one.tailWide;
        k.tailLong = one.tailLong;
        k.tailFur = one.tailFur;
        k.hat = 0;
        k.beard = 0;
        boolean coat = false;
        int from = 0; // at least two things from the other
        for (int i = 0; from < 2 || i < 5; i++) {
            if (chance(self, 10 + i) > 0.5f) continue;
            from++;
            switch (i % 5) {
                case 0 -> { k.eye = two.eye; k.eye2 = two.eye2 == 0 ? two.eye : two.eye2; }
                case 1 -> k.mark = same ? two.mark : PeopleArt.mix(k.mark, two.mark, 0.6f);
                case 2 -> { k.hair = two.hair; if (same && k.kind != PeopleArt.ASTRO) k.style = two.style; }
                case 3 -> { if (same && chance(self, 30) < 0.5f) { coat(k, two); coat = true; } else k.skin = PeopleArt.mix(k.skin, two.skin, 0.4f); }
                default -> { if (same) { k.ears = two.ears; k.pattern = two.pattern; } else k.belly = PeopleArt.mix(k.belly, two.belly, 0.7f); }
            }
        }
        // whoever the coat isn't from can always be seen in them too
        Look other = coat ? one : two;
        if (coat) {
            k.eye = one.eye;
            k.eye2 = one.eye2;
            k.ears = one.ears;
            if (k.kind == PeopleArt.HUMAN) k.hair = one.hair;
            if (k.kind != PeopleArt.ASTRO) k.style = one.style;
        }
        if (k.eye != other.eye || k.eye == (coat ? two : one).eye) {
            k.skin = PeopleArt.mix(k.skin, other.skin, 0.35f);
            if (k.kind == PeopleArt.ROBOT) k.metal = PeopleArt.mix(k.metal, other.metal, 0.35f);
        }
        k.tall = k.tall * 0.4f + (a.tall + b.tall) * 0.3f;
        k.wide = k.wide * 0.4f + (a.wide + b.wide) * 0.3f;
        if (one.kind == PeopleArt.ROBOT && same) {
            k.head = one.head;
            k.skull = one.skull;
            k.eyes = two.eyes;
            k.body = one.body;
            k.armA = k.armB = two.armA;
            k.legKind = one.legKind;
            k.accent = two.accent;
        }
        belong(k, one);
        ModPeople.dress(k, self);
        k.hat = 0;
        ModPeople.inherit(k, one, same ? two : one, self);
        return plainly(k);
    }

    /** the same person in the clothes of another age */
    static Look dressed(Look k, int age, long seed) {
        if (k.age == age) return k;
        if (k.of != null) return Mixed.dressed(k, age, seed);
        Look to = Looks.copy(k);
        var d = ModPeople.def(k.people);
        Look from = d != null ? ModPeople.someone(d, seed, age) : anyone(k.kind, k.sub, k.skin, seed, age);
        to.age = age;
        to.top = from.top;
        to.legs = from.legs;
        to.trim = from.trim;
        to.leather = from.leather;
        to.bodice = from.bodice;
        to.hem = from.hem;
        to.extra = from.extra;
        to.hat = from.hat;
        to.item = from.item;
        to.shoes = from.shoes;
        if (k.kind == PeopleArt.ASTRO) to.head = from.head; // visors come with their age
        return to;
    }

    /** the same person after a long life, 0 to 1: going gray, and at last with a staff. Robots only lose their shine */
    static Look aged(Look k, float by) {
        if (by <= 0) return k;
        if (k.of != null) return Mixed.aged(k, by);
        Look to = Looks.copy(k);
        int gray = 0xD8D8DC;
        if (k.kind == PeopleArt.ROBOT) {
            to.metal = PeopleArt.mix(k.metal, 0x8A6A50, 0.35f * by);
            to.metal2 = PeopleArt.mix(k.metal2, 0x8A6A50, 0.35f * by);
        } else {
            to.hair = PeopleArt.mix(k.hair, gray, 0.85f * by);
            if (k.kind != PeopleArt.HUMAN && k.kind != PeopleArt.AVIAN) {
                to.skin = PeopleArt.mix(k.skin, gray, 0.22f * by);
                to.mark = PeopleArt.mix(k.mark, gray, 0.3f * by);
            }
        }
        if (by > 0.6f) to.item = PeopleArt.STAFF;
        return to;
    }

    /** what was put together must not come out as Violet by chance */
    private static Look plainly(Look k) {
        if (k.kind == PeopleArt.REPTILE) k.eye2 = k.eye;
        if (PeopleArt.violet(k)) k.eye = k.eye2 = PeopleArt.LynxArt.EYES[0];
        return k;
    }
}
