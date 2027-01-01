package net.notaglitch.SolarSim;

import net.notaglitch.SolarSim.PeopleArt.Look;

/**
 * Who leads a civilization. {@link Civ#commander} holds them as {@link Looks} writes them, or nothing: then nobody has
 * decided, and the galaxy itself settles who it is, the same on every device. That may be changed once. No drawing, so
 * servers can use it.
 */
final class Commander {
    private Commander() {}

    /** the species a body belongs to: sea folk, robots, and everybody else */
    static int species(int kind) { return kind == PeopleArt.AQUATIC ? Civ.SP_AQUATIC : kind == PeopleArt.ROBOT ? Civ.SP_ROBOTIC : Civ.SP_TERRESTRIAL; }

    /** the same for a person: of one who is mixed from several, the body decides */
    static int species(Look k) { return species(k.of == null ? k.kind : k.of[PeopleArt.MixArt.BODY].kind); }

    /** the people a mod's species is made of, or null if they can have any body */
    static String people(net.notaglitch.solarsim.api.registry.SpeciesDef d) { return d == null || d.people() == null ? null : d.people().toString(); }

    /**
     * Whether someone can lead a species.
     * @param custom a mod's species, or null
     */
    static boolean suits(Look k, int species, net.notaglitch.solarsim.api.registry.SpeciesDef custom) {
        if (k == null) return false;
        if (custom != null) return people(custom) == null || people(custom).equals(k.people);
        return species(k) == species;
    }

    /** the text of a commander who can lead them, put in order, or "" */
    static String checked(String text, int species, net.notaglitch.solarsim.api.registry.SpeciesDef custom) {
        Look k = Looks.read(text);
        if (!suits(k, species, custom)) return "";
        k.child = false; // a commander is grown up
        return Looks.write(Looks.nameOf(text), k);
    }

    /** text that can be a line of a save: whatever it says can be drawn, or "" */
    static String clean(String text) {
        Look k = Looks.read(text);
        return k == null ? "" : Looks.write(Looks.nameOf(text), k);
    }

    private static String drawnFrom;
    private static Look drawn;

    /** who leads them now. Not to be changed: the same one is given again and again */
    static synchronized Look of(Civ c) {
        if (Lineage.on(c)) return Lineage.look(c);
        String from = c.commander.isEmpty() ? "?" + c.homeSys + "\t" + c.homeBody + "\t" + c.species + "\t" + c.modState.customSpeciesId + "\t" + age(c) + "\t" + (ModPeople.def(people(c.customSpecies())) != null) : c.commander;
        if (!from.equals(drawnFrom)) {
            Look k = c.commander.isEmpty() ? null : Looks.read(c.commander);
            drawn = k != null ? k : born(c.species, people(c.customSpecies()), 31L * c.homeSys + c.homeBody.hashCode(), age(c));
            drawnFrom = from;
        }
        return drawn;
    }

    /** nobody has decided yet: a civilization from before there were commanders */
    static boolean open(Civ c) { return c.commander.isEmpty(); }

    static String name(Civ c) { return Lineage.on(c) ? Lineage.head(c).name : named(c); }

    /** the one the player made */
    static String named(Civ c) { return Looks.nameOf(c.commander); }

    /** the age their clothes are from: a civilization still on its homeworld dresses as it lives */
    static int age(Civ c) { return Homeland.on(c) ? Math.max(0, Math.min(7, c.modState.home.age)) : 8; }

    /** someone who can lead a species, by the numbers */
    static Look born(int species, String people, long seed, int age) {
        var d = ModPeople.def(people);
        Look k;
        if (d != null) k = ModPeople.someone(d, seed, age);
        else {
            int[] kinds = species == Civ.SP_AQUATIC ? new int[]{PeopleArt.AQUATIC} : species == Civ.SP_ROBOTIC ? new int[]{PeopleArt.ROBOT}
                    : new int[]{PeopleArt.HUMAN, PeopleArt.ANIMAL, PeopleArt.REPTILE, PeopleArt.INSECT, PeopleArt.ASTRO, PeopleArt.AVIAN};
            k = Kin.anyone(kinds[(int) (Kin.chance(seed, 1) * kinds.length) % kinds.length], -1, seed * 31 + 7, seed, age);
        }
        k.child = false;
        return k;
    }

    /** one of their people, always the same for the same number: the commander's species, with looks that show they are related */
    static Look person(Civ c, long self) { return Kin.kin(Lineage.on(c) ? Lineage.kin(c, self) : of(c), self, age(c)); }
}
