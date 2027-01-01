package net.notaglitch.SolarSim;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import net.notaglitch.SolarSim.PeopleArt.Look;
import net.notaglitch.SolarSim.mods.ModManager;
import net.notaglitch.solarsim.api.ModId;
import net.notaglitch.solarsim.api.registry.PersonDef;

/** The peoples mods describe in data/people: how one of them looks, and the shapes they add to a body, ready to draw. */
final class ModPeople {
    private ModPeople() {}

    // PersonDef's slots, kinds of shape and color names, in its order
    static final int BEHIND = 0, TAIL = 1, TORSO = 2, HEAD_BEHIND = 3, HEAD = 4, HAT = 5, FAR_ARM = 6, NEAR_ARM = 7, HAND = 8, FEET = 9;
    static final int DISC = 0, OVAL = 1, POLYGON = 2, BLOB = 3, LINE = 4, ARC = 5, LIMB = 6, GLOW = 7;
    private static final List<String> TOKENS = List.of("skin", "skin_shade", "skin_bright", "belly", "belly_shade", "mark", "mark_shade", "hair", "hair_shade", "hair_bright",
            "eye", "glow", "top", "legs", "trim", "leather", "metal", "metal2", "accent", "ink", "white");
    private static final List<String> KINDS = List.of("human", "animal", "reptile", "aquatic", "robot", "insect", "astro", "avian");
    private static final String[] ERAS = {"stone", "ancient", "medieval", "modern", "space"};

    /** one shape. token: which of {@link #TOKENS} it is painted in, or -1 for rgb */
    static final class Form {
        int form, token = -1, rgb;
        float width, from, sweep, alpha;
        boolean unlit;
        float[] at;
    }

    /** the shapes in one place of the body. detail: 0 always, 1 not at the smallest sizes, 2 only close up */
    static final class Piece {
        int slot, detail;
        boolean replace;
        float sway;
        Form[] forms;
        /** whose it is, as "variant.option", or null for everyone */
        String variant;
    }

    static final class Folk {
        PersonDef def;
        /** nothing of the game's own body is drawn */
        boolean bare;
        private Piece[] all;
        Piece[][] extras;
        private final Map<String, Piece[]> of = new HashMap<>();

        /** the shapes that one of them has */
        Piece[] parts(Look k) {
            if (def.variants().isEmpty()) return all;
            String key = k.variants == null ? "" : k.variants;
            Piece[] own = of.get(key);
            if (own != null) return own;
            java.util.Set<String> has = new java.util.HashSet<>();
            for (PersonDef.Variant v : def.variants()) has.add(v.id() + "." + v.options().get(option(k, v)).id());
            List<Piece> out = new ArrayList<>();
            for (Piece p : all) if (p.variant == null || has.contains(p.variant)) out.add(p);
            if (of.size() > 300) of.clear();
            of.put(key, own = out.toArray(new Piece[0]));
            return own;
        }

        /** what the character with that number has besides */
        Piece[] extra(int visitor) { return visitor > 0 && visitor <= extras.length ? extras[visitor - 1] : NONE; }
    }

    private static final Piece[] NONE = {};
    private static final Map<String, Folk> made = new HashMap<>();
    /** what the mods of a galaxy still being set up would bring */
    private static Map<String, PersonDef> coming = Map.of();

    static boolean replaces(Piece[] all, int slot) {
        for (Piece p : all) if (p.replace && p.slot == slot) return true;
        return false;
    }

    /** looks at the mods chosen for a new galaxy as well, until it is there; null: no more */
    static synchronized void coming(List<PersonDef> all) {
        Map<String, PersonDef> m = new HashMap<>();
        if (all != null) for (PersonDef d : all) m.put(d.id().toString(), d);
        coming = m;
    }

    /** a people's description, or null if no mod here has it */
    static synchronized PersonDef def(String id) {
        if (id == null) return null;
        PersonDef d = coming.get(id);
        if (d != null) return d;
        ModManager mm = ModManager.get();
        return mm == null || !ModId.isValid(id) ? null : mm.registries().people().get(ModId.of(id)).orElse(null);
    }

    /** every people there is to choose from */
    static synchronized List<PersonDef> all() {
        Map<String, PersonDef> m = new java.util.TreeMap<>(coming);
        ModManager mm = ModManager.get();
        if (mm != null && coming.isEmpty()) for (PersonDef d : mm.registries().people().all()) m.put(d.id().toString(), d);
        return new ArrayList<>(m.values());
    }

    /** a people's shapes, or null: then they look like the game's own body they are built on */
    static Folk folk(String id) {
        PersonDef d = def(id);
        if (d == null) return null;
        Folk f = made.get(id);
        if (f != null && f.def == d) return f;
        f = new Folk();
        f.def = d;
        f.bare = d.kind().equals("custom");
        f.all = pieces(d.parts());
        f.extras = new Piece[d.named().size()][];
        for (int i = 0; i < f.extras.length; i++) f.extras[i] = pieces(d.named().get(i).extraParts());
        made.put(id, f);
        return f;
    }

    private static Piece[] pieces(List<PersonDef.Part> parts) {
        Piece[] out = new Piece[parts.size()];
        for (int i = 0; i < out.length; i++) {
            PersonDef.Part p = parts.get(i);
            Piece to = out[i] = new Piece();
            to.slot = PersonDef.SLOTS.indexOf(p.slot());
            to.detail = PersonDef.DETAILS.indexOf(p.detail());
            to.replace = p.replace();
            to.sway = (float) p.sway();
            to.variant = p.variant();
            to.forms = new Form[p.shapes().size()];
            for (int j = 0; j < to.forms.length; j++) to.forms[j] = form(p.shapes().get(j));
        }
        return out;
    }

    static Form[] forms(List<PersonDef.Shape> all) {
        Form[] out = new Form[all.size()];
        for (int i = 0; i < out.length; i++) out[i] = form(all.get(i));
        return out;
    }

    private static Form form(PersonDef.Shape s) {
        Form f = new Form();
        f.form = switch (s.form()) {
            case DISC -> DISC; case OVAL -> OVAL; case POLYGON -> POLYGON; case BLOB -> BLOB;
            case LINE -> LINE; case ARC -> ARC; case LIMB -> LIMB; case GLOW -> GLOW;
        };
        f.token = TOKENS.indexOf(s.color());
        f.alpha = (float) s.alpha();
        if (f.token < 0) {
            long c = Long.parseLong(s.color().substring(1), 16);
            f.rgb = (int) c & 0xFFFFFF;
            if (s.color().length() == 9) f.alpha *= (c >> 24 & 255) / 255f;
        }
        f.width = (float) s.width();
        f.from = (float) s.from();
        f.sweep = (float) s.sweep();
        f.unlit = s.unlit();
        f.at = new float[s.points().size()];
        for (int i = 0; i < f.at.length; i++) f.at[i] = s.points().get(i).floatValue();
        return f;
    }

    // ---------------------------------------------------------------- variants: crowns and the like, of which each has one

    /** which option of a variant they have; the first if their look says nothing the mod knows */
    static int option(Look k, PersonDef.Variant v) {
        if (k.variants != null) for (String has : k.variants.split(","))
            if (has.startsWith(v.id() + ".")) for (int i = 0; i < v.options().size(); i++) if (has.length() == v.id().length() + 1 + v.options().get(i).id().length() && has.endsWith(v.options().get(i).id())) return i;
        return 0;
    }

    private static void options(PersonDef d, Look k, int[] is) {
        StringBuilder b = new StringBuilder();
        for (int i = 0; i < is.length; i++) {
            PersonDef.Variant v = d.variants().get(i);
            b.append(i > 0 ? "," : "").append(v.id()).append('.').append(v.options().get(is[i]).id());
        }
        k.variants = is.length == 0 ? null : b.toString();
    }

    private static int[] options(PersonDef d, Look k) {
        int[] is = new int[d.variants().size()];
        for (int i = 0; i < is.length; i++) is[i] = option(k, d.variants().get(i));
        return is;
    }

    /** gives them another option of one variant, counted from 0 */
    static void choose(Look k, int variant, int option) {
        PersonDef d = def(k.people);
        if (d == null) return;
        int[] is = options(d, k);
        is[variant] = option;
        options(d, k, is);
    }

    /** what the person with that number has of each */
    static void vary(Look k, long self) {
        PersonDef d = def(k.people);
        if (d == null || d.variants().isEmpty()) return;
        int[] is = new int[d.variants().size()];
        for (int i = 0; i < is.length; i++) {
            List<PersonDef.Option> of = d.variants().get(i).options();
            int sum = 0;
            for (PersonDef.Option o : of) sum += o.weight();
            float at = Kin.chance(self, 300 + i) * sum;
            for (int j = 0; j < of.size(); j++) {
                if (of.get(j).weight() == 0) continue;
                is[i] = j;
                if ((at -= of.get(j).weight()) < 0) break;
            }
        }
        options(d, k, is);
    }

    /** a child of two of the same people has each from one of them */
    static void inherit(Look k, Look a, Look b, long self) {
        PersonDef d = def(k.people);
        if (d == null || d.variants().isEmpty()) return;
        int[] is = options(d, a), other = options(d, b);
        for (int i = 0; i < is.length; i++) if (Kin.chance(self, 320 + i) >= 0.5f) is[i] = other[i];
        options(d, k, is);
    }

    // ---------------------------------------------------------------- one of them

    /** which of the game's bodies they are built on */
    static int kind(PersonDef d) { return Math.max(0, KINDS.indexOf(d.kind())); }

    /** the person with that number of a people, dressed for the age. Once in a while one of its characters with a name */
    static Look someone(PersonDef d, long self, int age) {
        int visitor = 0;
        for (int i = 0; i < d.named().size() && visitor == 0; i++) {
            int in = d.named().get(i).oneIn();
            if (in > 0 && Kin.chance(self, 100 + i) * in < 1) visitor = i + 1;
        }
        return visitor == 0 ? plain(d, self, age) : named(d, visitor, self, age);
    }

    /** a people's character with a name, counted from 1 */
    static Look named(PersonDef d, int which, long self, int age) {
        PersonDef.Named n = d.named().get(which - 1);
        Look k = n.look() == null ? null : Looks.read(n.look());
        if (k == null || k.of != null) k = plain(d, self, age);
        else {
            k.oli = k.molly = k.alu = false; // those are the game's own
            k.age = age;
            body(d, k);
        }
        k.people = d.id().toString();
        k.visitor = which;
        if (n.palette() != null) paint(k, n.palette());
        return k;
    }

    private static Look plain(PersonDef d, long self, int age) {
        int kind = kind(d);
        long people = d.id().toString().hashCode() * 1000003L;
        int sub = d.sub() == null ? -1 : PersonDef.SUBS_BY_KIND.get(d.kind()).indexOf(d.sub());
        Look k = Kin.anyone(kind, sub, people, self, age);
        k.people = d.id().toString();
        PersonDef.Body b = d.body();
        k.tall = (float) (b.tallMin() + (b.tallMax() - b.tallMin()) * Kin.chance(self, 200));
        k.wide = (float) (b.wideMin() + (b.wideMax() - b.wideMin()) * Kin.chance(self, 201));
        body(d, k);
        if (!d.palettes().isEmpty()) paint(k, d.palettes().get(pick(d.palettes().size(), self, 202)));
        dress(d, k, self);
        vary(k, self);
        if (PeopleArt.violet(k)) k.eye = k.eye2 = PeopleArt.LynxArt.EYES[0];
        return k;
    }

    private static void body(PersonDef d, Look k) {
        PersonDef.Body b = d.body();
        if (b.digitigrade() != null) k.digit = b.digitigrade();
        if (b.scaly() != null) k.scaly = b.scaly();
        if (b.eggs() != null) k.eggs = b.eggs();
        if (b.shoes() != null) k.shoes = b.shoes();
        if (b.extraArms() != null) k.arms = b.extraArms();
    }

    private static int pick(int n, long self, int i) { return Math.min(n - 1, (int) (Kin.chance(self, i) * n)); }
    private static <T> T pick(List<T> of, long self, int i) { return of.get(pick(of.size(), self, i)); }

    /** 0 leaves the body's own color */
    private static void paint(Look k, PersonDef.Palette p) {
        int skin = p.skin() & 0xFFFFFF, belly = p.belly() & 0xFFFFFF, mark = p.mark() & 0xFFFFFF, hair = p.hair() & 0xFFFFFF, eye = p.eye() & 0xFFFFFF, glow = p.glow() & 0xFFFFFF;
        if (k.kind == PeopleArt.ROBOT) {
            if (p.skin() != 0) k.metal = skin;
            if (p.belly() != 0) k.metal2 = belly;
            if (p.mark() != 0) k.accent = mark;
            if (p.eye() != 0) k.glow = eye;
        }
        if (p.skin() != 0) k.skin = skin;
        if (p.belly() != 0) k.belly = belly;
        if (p.mark() != 0) k.mark = mark;
        if (p.hair() != 0) k.hair = hair;
        else if (p.skin() != 0 && k.kind == PeopleArt.ANIMAL) k.hair = skin;
        if (p.eye() != 0) k.eye = k.eye2 = eye;
        if (p.glow() != 0) k.glow = glow;
        if (k.kind == PeopleArt.INSECT) {
            if (p.skin() != 0) k.wing[4] = skin;
            if (p.belly() != 0) k.wing[5] = belly;
            if (p.mark() != 0) k.wing[10] = k.wing[6] = mark;
            if (p.hair() != 0) k.wing[9] = hair;
        } else if (k.kind == PeopleArt.AVIAN) {
            int[] w = k.wing;
            if (p.skin() != 0) w[PeopleArt.BirdArt.CROWN] = w[PeopleArt.BirdArt.BACK] = w[PeopleArt.BirdArt.SHOULDER] = w[PeopleArt.BirdArt.TAILS] = skin;
            if (p.belly() != 0) w[PeopleArt.BirdArt.BREAST] = w[PeopleArt.BirdArt.THROAT] = belly;
            if (p.mark() != 0) w[PeopleArt.BirdArt.COVERT] = w[PeopleArt.BirdArt.FLIGHT] = mark;
            if (p.hair() != 0) w[PeopleArt.BirdArt.FACE] = hair;
            if (p.eye() != 0) w[PeopleArt.BirdArt.EYE] = eye;
            PeopleArt.BirdArt.settle(k);
        }
    }

    /** skin, belly, markings, hair, eyes, lights: each wherever a body of that kind keeps it */
    static void paint(Look k, int[] p) {
        k.skin = p[0]; k.belly = p[1]; k.mark = p[2]; k.hair = p[3]; k.eye = k.eye2 = p[4]; k.glow = p[5];
        if (k.kind == PeopleArt.ROBOT) { k.metal = p[0]; k.metal2 = p[1]; k.accent = p[2]; }
        if (k.kind == PeopleArt.INSECT) { k.wing[4] = p[0]; k.wing[5] = p[1]; k.wing[10] = k.wing[6] = p[2]; k.wing[9] = p[3]; }
        if (k.kind == PeopleArt.AVIAN) {
            int[] w = k.wing;
            w[PeopleArt.BirdArt.CROWN] = w[PeopleArt.BirdArt.BACK] = w[PeopleArt.BirdArt.SHOULDER] = w[PeopleArt.BirdArt.TAILS] = p[0];
            w[PeopleArt.BirdArt.BREAST] = w[PeopleArt.BirdArt.THROAT] = p[1];
            w[PeopleArt.BirdArt.COVERT] = w[PeopleArt.BirdArt.FLIGHT] = p[2];
            w[PeopleArt.BirdArt.FACE] = p[3];
            w[PeopleArt.BirdArt.EYE] = p[4];
            PeopleArt.BirdArt.settle(k);
        }
    }

    /** the clothes of their time: what the mod says for it, or for any time, or else the game's own */
    static void dress(Look k, long self) {
        PersonDef d = def(k.people);
        if (d != null) dress(d, k, self);
    }

    private static void dress(PersonDef d, Look k, long self) {
        int a = k.age;
        PersonDef.Outfit o = d.clothes().get(ERAS[a < 2 ? 0 : a < 5 ? 1 : a < 7 ? 2 : a < 8 ? 3 : 4]);
        if (o == null) o = d.clothes().get("default");
        if (o == null || k.kind == PeopleArt.ROBOT) return;
        boolean armor = false;
        if (!o.tops().isEmpty()) {
            k.bodice = PersonDef.TOPS.indexOf(pick(o.tops(), self, 210));
            armor = k.bodice == PeopleArt.LynxArt.ARMOR;
            if (k.kind == PeopleArt.ASTRO) k.style = armor ? PeopleArt.LynxArt.SOLDIER : Math.min(k.style, PeopleArt.LynxArt.RICH);
            else if (armor) k.bodice = PeopleArt.LONG; // only Astrolynx have plates of their own: the others wear a suit of metal
            if (armor && k.metal == 0) k.metal = 0x6A2490;
        }
        if (!o.bottoms().isEmpty()) k.hem = PersonDef.BOTTOMS.indexOf(pick(o.bottoms(), self, 211));
        if (!o.extras().isEmpty()) {
            k.extra = 1 << PersonDef.EXTRAS.indexOf(pick(o.extras(), self, 212));
            if (Kin.chance(self, 213) < 0.5f) k.extra |= 1 << PersonDef.EXTRAS.indexOf(pick(o.extras(), self, 214));
        }
        if (!o.items().isEmpty()) k.item = PersonDef.ITEMS.indexOf(pick(o.items(), self, 215));
        if (k.item == PeopleArt.ORBS && k.metal2 == 0) k.metal2 = 0x7A4052;
        if (!o.hats().isEmpty()) k.hat = switch (pick(o.hats(), self, 216)) { case "headband" -> 1; case "cap" -> 4; case "straw" -> 5; case "hood" -> 6; default -> 0; };
        if (!o.colors().isEmpty()) {
            k.top = pick(o.colors(), self, 217) & 0xFFFFFF;
            k.legs = pick(o.colors(), self, 218) & 0xFFFFFF;
        }
        if (armor && k.kind != PeopleArt.ASTRO) k.top = PeopleArt.mix(k.top, 0xC4CEDF, 0.65f);
        if (!o.trimColors().isEmpty()) k.trim = pick(o.trimColors(), self, 219) & 0xFFFFFF;
    }
}
