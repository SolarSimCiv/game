package net.notaglitch.SolarSim;

import android.graphics.Canvas;
import android.graphics.LinearGradient;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.RadialGradient;
import android.graphics.RectF;
import android.graphics.Shader;

/**
 * The people who live on planets, all worked out from plain shapes at the size they are shown, as the ships, buildings
 * and icons are. Only drawing calls that Android, the desktop and the console shims share.
 *
 * Two numbers make a person: the world's seed settles what its people have in common (which animal, which skin tones,
 * whether they lay eggs), and the person's own seed settles the rest (coat, hair, build, clothes). The same two numbers
 * always give the same person, so nothing has to be saved. Robots share only their lights and paint.
 *
 * People stand on (0, 0), are about 20 units tall and look towards +x. Time is in seconds.
 *
 * Who is related to whom is in {@link Kin}, a look as text in {@link Looks}, and what mods add in {@link ModPeople}.
 */
final class PeopleArt {
    private PeopleArt() {}

    static final int HUMAN = 0, ANIMAL = 1, REPTILE = 2, AQUATIC = 3, ROBOT = 4, INSECT = 5, ASTRO = 6, AVIAN = 7;
    /** put together from any of the others, see MixArt; not one that worlds have */
    static final int CUSTOM = 8;
    static final String[] KINDS = {"Human-like", "Animal-like", "Reptile-like", "Aquatic", "Robotic", "Insect-like", "Astrolynx", "Avian"};
    static final String[][] SUBS = {
            {"Human-like"},
            {"Cat", "Dog", "Fox", "Wolf", "Rabbit", "Bear", "Mouse", "Deer", "Raccoon", "Goat", "Lion", "Red panda", "Hamster", "Snow leopard", "Desert fox"},
            {"Gecko", "Iguana", "Snake", "Frog", "Crocodile", "Chameleon", "Turtle", "Horned lizard", "Frilled lizard", "Newt"},
            {"Reef fish", "Shark", "Axolotl", "Angler", "Seal", "Orca", "Dolphin", "Walrus"},
            {"Robot"},
            {"Moth", "Butterfly"},
            {"Astrolynx"},
            {"Corvid", "Jay", "Parrot", "Cockatoo", "Cardinal"}};
    static final int CAT = 0, DOG = 1, FOX = 2, WOLF = 3, RABBIT = 4, BEAR = 5, MOUSE = 6, DEER = 7, RACCOON = 8, GOAT = 9, LION = 10, PANDA = 11, HAMSTER = 12, SNOW = 13, FENNEC = 14;
    static final int GECKO = 0, IGUANA = 1, SNAKE = 2, FROG = 3, CROC = 4, CHAMELEON = 5, TURTLE = 6, HORNED = 7, FRILLED = 8, NEWT = 9;
    static final int REEF = 0, SHARK = 1, AXOLOTL = 2, ANGLER = 3, SEAL = 4, ORCA = 5, DOLPHIN = 6, WALRUS = 7;

    /** what the clothes leave bare, and what hangs below the waist */
    static final int BARE = 0, ONE_SHOULDER = 1, SLEEVELESS = 2, SHORT = 3, LONG = 4;
    static final int LOIN = 0, SKIRT = 1, ROBE = 2, SHORTS = 3, TROUSERS = 4;
    /** what goes over them */
    static final int BELT = 1, BUTTONS = 2, LAPELS = 4, ZIP = 8, STRIPES = 16, CLOAK = 32, SCARF = 64, BEADS = 128, APRON = 256, FURRY = 512, SASH = 1024, VEST = 2048, BADGE = 4096, COATTAIL = 8192;
    static final int SPEAR = 1, STAFF = 2, BASKET = 3, BOOK = 4, LANTERN = 5, TABLET = 6, HAMMER = 7, JAR = 8, FLOWER = 9, FISH = 10, FRUIT = 11, SEED = 12, ORBS = 13;

    private static final int INK = 0x161C2A, WHITE = 0xF4F6FC, STEEL = 0xC4CEDF, MID = 0x7E8AA3, DARK = 0x3A4458, WOOD = 0x8A5C38, GOLD = 0xE8B84C, FIRE = 0xFF9A48;

    /** how one person looks */
    static final class Look implements Cloneable {
        int kind, sub, age;
        int skin, belly, mark, hair, eye, top, legs, trim, leather;
        int style, beard, ears, pattern, bodice, hem, extra, hat, item, tailItem;
        float tall = 1, wide = 1, beat;
        boolean child, eggs, scaly, digit, shoes;
        // robots
        int head, eyes, crown, body, armA, armB, handA, handB, legKind, finish, pack, metal, metal2, accent, glow;
        float skull = 1;
        /** a cat's or a hamster's coat, as CATS and HAMSTERS */
        int coat;
        /** the color of a cat's other eye */
        int eye2;
        /** a Turkish Van's pattern */
        int van;
        /** this one is Oli */
        boolean oli;
        /** this one is Molly */
        boolean molly;
        /** the mood an Astrolynx's visor shows, as LynxArt.MOODS; -1: dark, but for when it talks */
        int face = -1;
        /** in conversation: the only time a visor shows a face */
        boolean talks;
        /** an Astrolynx's tail, as LynxArt.TAILS, or -1 for the one it was born with; how thick and how long; whether fur hides what is in it */
        int tail = -1;
        float tailWide = 1, tailLong = 1;
        boolean tailFur;
        /** this one is Alu */
        boolean alu;
        /** a moth's wings and fur, as a row of MothArt.KINDS, or a bird's shape and feathers, as one of BirdArt.KINDS */
        int[] wing;
        /** how far its wings are held open, 0 to 1, or -1 to leave it to them */
        float spread = -1;
        /** a second, smaller pair of arms on someone who isn't an insect */
        boolean arms;
        /** the people of a mod this one belongs to (a PersonDef's id), or null; and which of its characters with a name it is, from 1, or 0 */
        String people;
        /** which of the versions their people has of some parts, as "crown.crest,tail.long", or null */
        String variants;
        int visitor;
        /** CUSTOM: whose head, body, arms, legs, tail and back these are, as MixArt's regions; null for none */
        Look[] of;
        /** CUSTOM: the parts stuck on, MixArt.EACH numbers for each */
        int[] stuck;
        /** one of those regions that keeps colors of its own */
        boolean natural;

        /** another just like it, down to its regions */
        Look copy() {
            Look k;
            try { k = (Look) clone(); } catch (CloneNotSupportedException e) { throw new IllegalStateException(e); }
            if (wing != null) k.wing = wing.clone();
            if (stuck != null) k.stuck = stuck.clone();
            if (of != null) { k.of = new Look[of.length]; for (int i = 0; i < of.length; i++) if (of[i] != null) k.of[i] = of[i].copy(); }
            return k;
        }
    }

    // ---------------------------------------------------------------- chance

    private static long state;

    static void seed(long s) {
        state = s * 0x9E3779B97F4A7C15L + 0x632BE59BD9B4E019L;
        next();
    }

    private static long next() {
        long z = state += 0x9E3779B97F4A7C15L;
        z = (z ^ (z >>> 30)) * 0xBF58476D1CE4E5B9L;
        z = (z ^ (z >>> 27)) * 0x94D049BB133111EBL;
        return z ^ (z >>> 31);
    }

    private static int roll(int n) { return (int) ((next() >>> 33) % n); }
    private static float some(float a, float b) { return a + (b - a) * ((next() >>> 40) / (float) (1 << 24)); }
    private static boolean chance(float f) { return some(0, 1) < f; }
    private static int any(int... of) { return of[roll(of.length)]; }

    /** nearly the same color */
    private static int near(int rgb, int by) {
        int l = roll(2 * by + 1) - by;
        return rgb((rgb >> 16 & 255) + l + roll(9) - 4, (rgb >> 8 & 255) + l + roll(9) - 4, (rgb & 255) + l + roll(9) - 4);
    }

    private static int rgb(int r, int g, int b) {
        return Math.max(0, Math.min(255, r)) << 16 | Math.max(0, Math.min(255, g)) << 8 | Math.max(0, Math.min(255, b));
    }

    // ---------------------------------------------------------------- who they are

    /** each people's skin: four tones that live side by side. The first are Earth's own, the rest lean to a color */
    static final int[][] SKIN = {
            {0xF2CDB0, 0xD9A27A, 0xA46C46, 0x6A412A}, {0xEFC8B4, 0xC98E6A, 0x8A5638, 0x4E3024},
            {0xBCD0E4, 0x93B0D0, 0x6A88B4, 0x465E8C}, {0xCFDCB0, 0xA9BE88, 0x7E9A64, 0x566E48}, {0xDCC6EA, 0xB89CD2, 0x8E70B0, 0x5E4880},
            {0xF4C0A8, 0xE08A70, 0xBC5C4C, 0x823A38}, {0xF6DE9E, 0xE2BC68, 0xBC9040, 0x86622C}, {0xD4D8DC, 0xA8B0B8, 0x7A848E, 0x4C545E}, {0xBFE6DC, 0x8CC8BC, 0x5C9E96, 0x386C6A}};
    static final int[] HAIR = {0x2A2024, 0x4A3024, 0x7A4C2C, 0xB0743C, 0xE2BC70, 0xB04428, 0x9A9AA2, 0xE8E6E2};
    static final int[] ODD_HAIR = {0x3C6EB4, 0x7E54B8, 0x3E9A7A, 0xD66A9A, 0xF0EEF6, 0x24406A};
    /** coat, belly, markings */
    static final int[][][] FUR = {
            {{0xE09A50, 0xF8E6CC, 0xB4602A}, {0x9A7450, 0xE2CCA8, 0x4A3222}, {0xB4B8C0, 0xEEF0F2, 0x4E525C}, {0xD0A060, 0xF6E6C8, 0x5A3A22}, {0x2E2C36, 0x46444E, 0x1C1A22}, {0xF6F2EC, 0xFFFFFF, 0xD8CEC4},
                    {0x7C8798, 0xA8B2C0, 0x5C6678}, {0xF0D0A0, 0xFFF4E2, 0xDCB078}, {0x5E3E2E, 0x8A6248, 0x3E261A}, {0x2A2A32, 0xFAF8F4, 0x1C1A22}, {0xE0924C, 0xFFFAF2, 0xB4602A}, {0xFAF8F4, 0xFFFFFF, 0x2A2830},
                    {0xFAF6F0, 0xFFFFFF, 0xDC8A44}, {0x3A2E2C, 0x6E4E3A, 0xC87838}, {0xEADCC8, 0xF6EEE0, 0x4A342A}, {0xFAEEDC, 0xFFFAF0, 0xDE8A4C}, {0x5A5862, 0xC8C8D0, 0x34323C}, {0xE4B8A4, 0xF0CCBC, 0xC48C7C}, {0xFBF6EE, 0xFFFFFF, 0xD99A64}},
            {{0xC8935A, 0xF2E0C4, 0x7C5030}, {0x4A3A34, 0xD8A468, 0x2A2020}, {0xEEE4D4, 0xFFFFFF, 0x6A5244}, {0x8A5A38, 0xF0E4D2, 0x5A3620}},
            {{0xDC6E30, 0xF8EADA, 0x3A2826}, {0xE8E8F0, 0xFFFFFF, 0xA8B0C4}, {0x565260, 0xD0C8D0, 0x2A2630}, {0xC88C50, 0xF6E6CC, 0x5A3A28}},
            {{0x7A808E, 0xDADCE2, 0x4C5260}, {0x4A4A56, 0xA4A6B2, 0x2C2C36}, {0xA08468, 0xE8DAC4, 0x5E4A3A}, {0xE4E6EC, 0xFFFFFF, 0xAAB0BE}},
            {{0xB89A7C, 0xF2E8DA, 0x7A6048}, {0xF2F0EE, 0xFFFFFF, 0xD0C4BC}, {0x6E6A74, 0xD0CCD4, 0x44404A}, {0x5A4236, 0xC8AC92, 0x38281F}},
            {{0x6E4830, 0xC09468, 0x46301F}, {0x32303A, 0xC8A880, 0x201E26}, {0xECEAE4, 0xFFFFFF, 0xC4C0B4}, {0xA87444, 0xE4C494, 0x6E4826}},
            {{0xA09AA0, 0xE6DEE0, 0x6C666E}, {0xC09A70, 0xF4E6D2, 0x806040}, {0xF0ECEA, 0xFFFFFF, 0xCCC0C0}, {0x5A5058, 0xB4A8AE, 0x3A3238}},
            {{0xB47C4C, 0xF2E2C8, 0xF8F0E0}, {0x8A5C3C, 0xE6CEAE, 0xF0E4D0}, {0xD0A070, 0xF8ECD8, 0xFFFFFF}},
            {{0x8A8A92, 0xD8D8DC, 0x2C2C34}, {0xA08C78, 0xE8DCCC, 0x3A2E28}, {0x6A6470, 0xC0BAC4, 0x221E28}},
            {{0xECE6DA, 0xFFFFFF, 0xB8AC9A}, {0x7A5C44, 0xD8C0A0, 0x4A3626}, {0x3C3A42, 0xE0DCD8, 0x26242C}, {0xC0A07C, 0xF0E4D0, 0x80644A}},
            {{0xD8A45C, 0xF6E4C0, 0x8A5228}, {0xE8D4B0, 0xFFF6E4, 0xB48C5C}, {0xC08444, 0xF0D8AC, 0x4A2C1C}},
            {{0xB8502C, 0xF8E8DA, 0x4A2420}, {0xA8623C, 0xF4DCC4, 0x3C2420}, {0xD07038, 0xFCEEE0, 0x5C2C20}},
            {{0xD8924C, 0xFFF6E8, 0x6A3E24}, {0xF2D4A0, 0xFFF8EA, 0xDDB478}, {0x8E8A90, 0xF0EEEE, 0x3C383E}, {0xC8A070, 0xFFFFFF, 0x8E6A44}, {0x94714F, 0xEFE4D4, 0x35261E}, {0xD9803C, 0xFFFAF0, 0xFFFAF0},
                    {0xF8F4EE, 0xFFFFFF, 0x2E2A32}, {0xFAF6F0, 0xFFFFFF, 0x4A3A34}, {0xFBF3E6, 0xFFFFFF, 0xD88440}, {0xF6F0E8, 0xFFFFFF, 0x7A5A48}, {0x4A4048, 0x8A7C80, 0x2C262C}, {0xB8B4BC, 0xF2F0F2, 0x7C7884}},
            {{0xC2C6CE, 0xF8F8F8, 0x3C3E48}, {0xF0F0F2, 0xFFFFFF, 0x7E828E}, {0xDCD0BC, 0xFBF6EC, 0x4E4238}, {0xE0C49C, 0xFCF4E4, 0x6A4A30}, {0x8C94A2, 0xE4E8EE, 0x2C303C}, {0x4C4E5A, 0x8C909C, 0x1E1F28}},
            {{0xECCB98, 0xFFF8EA, 0x4A342A}, {0xF6EAD4, 0xFFFFFF, 0x8A7460}, {0xB8A48C, 0xF6EEE0, 0x2E2A2C}, {0xD89A5C, 0xFCF0DC, 0x2E2424}, {0xA8957C, 0xE4D8C0, 0x2A2428}, {0xA4A8B0, 0xF2F2F0, 0x34343C}, {0xD0764A, 0xFCE8D4, 0x5A2C22}, {0x54484C, 0xA89498, 0x241E22}}};
    /** desert foxes' coats, in the order of their colors in FUR, and how long their ears are */
    static final String[] FENNECS = {"Fennec", "Pale fennec", "Kit fox", "Swift fox", "Bat-eared fox", "Silver fox", "Red sand fox", "Dusk fox"};
    private static final float[] FENNEC_EARS = {6.4f, 6.6f, 5, 4.3f, 6.2f, 4.9f, 5.4f, 5.8f};
    private static final int BATEARED = 4;
    static final String[] FENNEC_EYES = {"Dark brown", "Amber", "Honey", "Olive", "Smoky blue"};
    static final int[] FENNEC_IRIS = {0x6A4028, 0xD8842C, 0xE8B850, 0x98A04C, 0x7CA4C4};
    /** snow leopards' coats, in the order of their colors in FUR */
    static final String[] SNOWS = {"Silver", "Ghost", "Cream", "Golden", "Slate", "Midnight"};
    static final String[] SNOW_EYES = {"Pale green", "Ice blue", "Silver", "Sea green", "Pale gold"};
    static final int[] SNOW_IRIS = {0xB4D49C, 0x9CD0F0, 0xC8D0D8, 0x6CC0A4, 0xE8D07C};
    /** cats' coats, in the order of their colors in FUR */
    static final String[] CATS = {"Orange tabby", "Brown tabby", "Silver tabby", "Spotted", "Black", "White", "Blue-gray", "Cream", "Chocolate", "Tuxedo", "Ginger and white", "Black patches",
            "Calico", "Tortoiseshell", "Seal point", "Flame point", "Smoke", "Hairless", "Turkish Van"};
    static final int C_SPOTTED = 3, C_BLACK = 4, C_WHITE = 5, C_CREAM = 7, TUXEDO = 9, GINGER = 10, COW = 11, C_CALICO = 12, TORTIE = 13, SEALPOINT = 14, FLAME = 15, SMOKE = 16, BALD = 17, VAN = 18;
    static final String[] CAT_EYES = {"Copper", "Amber", "Gold", "Hazel", "Lime", "Green", "Aqua", "Blue", "Violet", "Odd eyes"};
    static final int[] CAT_IRIS = {0xC4602C, 0xE8962C, 0xF6D03C, 0xA89048, 0xB4DC4C, 0x4CB45C, 0x48C8C0, 0x4C9CEC, 0x9C80E0};
    /** how a cat's fur grows, and its ears */
    static final int TUFTED = 1, LONGHAIR = 2, FOLDED = 3;
    /** hamsters' coats, in the order of their colors in FUR */
    static final String[] HAMSTERS = {"Golden", "Cream", "Winter gray", "Desert", "Striped", "Banded", "Panda", "Spotted", "Calico", "Dark points", "Sable", "Roan"};
    private static final int GOLDEN = 0, WINTER = 2, DESERT = 3, STRIPED = 4, BANDED = 5, PATCHED = 6, SPOTTED = 7, CALICO = 8, POINTS = 9, SABLE = 10, ROAN = 11, PAW = 0xEFB0A4;
    static final int[][] SCALE = {
            {0x5EA052, 0xD8E09A, 0x34682F}, {0x3E8E7C, 0xBEE4C4, 0x1F5650}, {0x9A8A4C, 0xE8DCA6, 0x5E5228}, {0xC4683C, 0xF4D098, 0x7C3420},
            {0x4C78B0, 0xC4DCE8, 0x28446E}, {0x6E6A62, 0xCCC4B0, 0x3E3A36}, {0x8E5A94, 0xE6C8DA, 0x54305C}, {0xD8B044, 0xF8EEC0, 0x6C5020}, {0x2F6E4A, 0xB8CC84, 0x173E2C}};
    static final int[][] FISH_SKIN = {
            {0x3FA0B8, 0xD4F0E4, 0xF0884C}, {0x4C74C4, 0xD0DEF4, 0xF6D45C}, {0xE88A5C, 0xFCE6CC, 0xF8F4EE}, {0x48A88A, 0xDCF2CC, 0x24645C}, {0x8C6CC0, 0xEADAF4, 0xF09AC0}, {0xD85C70, 0xFADCD4, 0x7A2C4C}};
    private static final int[][] CLOTH = { // dyes and weaves by time: hides, plant dyes, rich dyes, today, beyond
            {0x9A7048, 0x7A5436, 0xB48C5E, 0x5E4430, 0xA88460}, {0xB8543C, 0xC89A48, 0x5C7A8C, 0xE2D6BC, 0x7C8A50, 0x8C5A78},
            {0x8E2F3C, 0x2F5288, 0x3C6E4C, 0xD8B45C, 0x5C3C70, 0xDCD2C0, 0x4A4452}, {0x3C6EB4, 0xD85450, 0x3E9A6C, 0xF0C24C, 0x4A4E5C, 0xE8EAF0, 0x8A62B4, 0xE8824C},
            {0xE4E9F4, 0x4A5A7C, 0x2C3448, 0x38A0B8, 0xD86A4C, 0x6C5CB0}};

    /** the person with a seed of their own on a world with its seed; sub -1: the world decides. Age 0 to 7 as Natives.AGES, 8 in space */
    static synchronized Look look(int kind, int sub, long world, long self, int age) {
        Look k = new Look();
        k.kind = kind;
        k.age = age;
        seed(world * 31 + kind);
        int kin = roll(1 << 20), choice = roll(SUBS[kind].length);
        k.sub = sub >= 0 ? sub : choice;
        int skins = chance(0.42f) ? roll(2) : roll(SKIN.length), ears = roll(4), mark = roll(5), tones = roll(1 << 20);
        k.glow = any(0x5ADCFF, 0xFFB84C, 0x7CF08A, 0xFF5E5E, 0xC88CFF, 0xF4F6FC);
        boolean laying = chance(0.8f);
        k.eggs = kind == REPTILE || kind == INSECT || kind == AVIAN || (kind == AQUATIC && (k.sub < SEAL ? laying : false));
        k.scaly = kind == REPTILE && k.sub != FROG && k.sub != NEWT || kind == AQUATIC && k.sub < AXOLOTL;
        seed(self * 7919 + kin);
        k.beat = some(0, 6.28f);
        k.tall = some(0.91f, 1.07f);
        k.wide = some(0.86f, 1.18f);
        if (kind == ROBOT) {
            robotLook(k);
            return k;
        }
        k.leather = near(any(0x6A4630, 0x4A3428, 0x8A6040, 0x3A3436), 8);
        k.eye = any(0x4A3020, 0x3C78B0, 0x4C9A5C, 0xC88A30, 0x8A5CC0, 0x2A2A34);
        k.pattern = roll(4);
        if (kind == ASTRO) {
            LynxArt.look(k); LynxArt.born(k);
            return k;
        }
        switch (kind) {
            case HUMAN -> {
                int tone = roll(4);
                k.skin = near(skins < 2 ? SKIN[skins][tone] : mix(SKIN[skins][tone], SKIN[roll(2)][tone], 0.36f), 5);
                k.belly = mix(k.skin, 0xD0605C, 0.35f); // lips and cheeks
                k.mark = mix(k.skin, skins < 2 ? 0xB0503C : INK, 0.4f);
                k.hair = near(skins > 1 && chance(0.6f) ? ODD_HAIR[(tones + roll(2)) % ODD_HAIR.length] : HAIR[roll(HAIR.length)], 8);
                k.style = roll(12);
                k.beard = chance(0.28f) ? 1 + roll(3) : 0;
                k.ears = skins < 2 ? 0 : ears;
                k.pattern = skins < 2 ? 0 : mark; // a people's own markings
                k.shoes = age > 1;
                k.hat = chance(0.26f) ? age < 2 ? 1 : 1 + roll(3) : 0;
                if (k.hat > 1 && (k.style == 2 || k.style == 4 || k.style == 5 || k.style == 9 || k.style == 10)) k.style = any(0, 1, 3, 7, 8); // what fits under it
            }
            case ANIMAL -> {
                k.coat = roll(FUR[k.sub].length);
                int[] f = FUR[k.sub][k.coat];
                k.skin = near(f[0], 7);
                k.belly = near(f[1], 4);
                k.mark = near(f[2], 5);
                k.hair = k.sub == LION ? k.mark : k.skin;
                k.eye = k.sub == RABBIT || k.sub == MOUSE || k.sub == DEER ? any(0x3A2620, 0x2A2028, 0x5C3426) : any(0xE0A830, 0x6CB45C, 0x5CA0D0, 0x7A4A2A);
                k.digit = k.sub != HAMSTER && k.sub != BEAR && k.sub != PANDA && k.sub != RACCOON;
                k.style = roll(4); // horns, antlers or a mane come with style 0 to 2
                k.hat = chance(0.16f) ? 1 : 0;
                if (k.sub == CAT) {
                    k.pattern = 3;
                    k.style = k.coat == BALD ? 0 : k.coat == VAN ? LONGHAIR : any(0, 0, TUFTED, LONGHAIR, LONGHAIR, FOLDED);
                    boolean point = k.coat == SEALPOINT || k.coat == FLAME;
                    catEyes(k, point ? 7 : (k.coat == C_WHITE || k.coat == VAN) && chance(0.6f) ? 7 + 2 * roll(2) : chance(0.05f) ? 9 : roll(8));
                    if (k.coat == VAN) {
                        van(k, (int) next());
                        if (roll(OLI) == 0) beOli(k); // a rare visitor
                    }
                    if (k.coat == BLUE && (Float.floatToIntBits(k.beat) * 0x9E3779B97F4A7C15L >>> 33) % MOLLY == 0) beMolly(k); // and another; not rolled, so nobody else changes
                }
                if (k.sub == FENNEC) {
                    k.pattern = k.coat == BATEARED ? 1 : 3; // dark socks
                    k.style = chance(0.1f) ? 2 : roll(2); // 1: fluffy cheeks, 2: one ear that flops
                    k.eye = FENNEC_IRIS[chance(0.45f) ? 0 : roll(FENNEC_IRIS.length)];
                    k.tall *= 0.84f;
                    k.wide *= 0.9f;
                }
                if (k.sub == SNOW) {
                    k.pattern = 3;
                    k.style = roll(2); // 1: a winter ruff
                    k.eye = k.eye2 = SNOW_IRIS[roll(SNOW_IRIS.length)];
                    k.wide *= 1.1f;
                }
                if (k.sub == HAMSTER) {
                    k.eye = chance(0.12f) ? 0x9A2C3C : 0x2A2024;
                    k.pattern = 3;
                    k.wide *= 1.26f;
                    k.tall *= 0.92f;
                }
                if (k.sub == BEAR) k.wide *= 1.2f;
                if (k.sub == MOUSE || k.sub == RABBIT) k.tall *= 0.88f;
            }
            case REPTILE -> {
                int[] f = SCALE[(tones + (chance(0.65f) ? 0 : 1 + roll(3))) % SCALE.length];
                k.skin = near(f[0], 9);
                k.belly = near(f[1], 5);
                k.mark = near(f[2], 6);
                k.eye = any(0xF2C640, 0xE87A34, 0xA4D84C, 0xE8E4D0);
                k.digit = k.sub != TURTLE && k.sub != NEWT;
                k.style = roll(3);
                if (k.sub == SNAKE) k.wide *= 0.86f;
                if (k.sub == FROG || k.sub == NEWT) k.tall *= 0.9f;
                if (k.sub == CROC) k.wide *= 1.1f;
                k.tailItem = k.sub != FROG && k.sub != TURTLE && k.sub != CROC && chance(0.55f) ? any(LANTERN, JAR, FRUIT, FLOWER, age > 1 ? BOOK : BASKET) : 0;
            }
            case INSECT -> MothArt.look(k);
            case AVIAN -> BirdArt.look(k);
            default -> {
                int[] f = FISH_SKIN[(tones + roll(3)) % FISH_SKIN.length];
                if (k.sub == SHARK) f = new int[]{any(0x6C8298, 0x54687E, 0x8A9098), 0xE8EEF0, 0x3C4C5E};
                if (k.sub == AXOLOTL) f = new int[][]{{0xF2B4BC, 0xFCE4E2, 0xE0586E}, {0x6A5C70, 0xB4A4B0, 0xC04C78}, {0xF0D88C, 0xFCF2D0, 0xE88C50}}[roll(3)];
                if (k.sub == ANGLER) f = new int[]{any(0x4A3E54, 0x3A4A5C, 0x5C3A40), 0x8A7C88, 0x241E2C};
                if (k.sub == SEAL) f = new int[][]{{0x8A8E98, 0xD4D6DA, 0x545862}, {0x5E4C44, 0xB09A88, 0x3A2E2A}, {0xE4E2DC, 0xFFFFFF, 0xA8A49C}}[roll(3)];
                if (k.sub == ORCA) f = new int[]{0x262A34, 0xF2F4F6, 0x5A6270};
                if (k.sub == DOLPHIN) f = new int[][]{{0x6C8CA8, 0xDCE8EE, 0x46627C}, {0xD8A0A8, 0xF6E0E0, 0xB0707C}, {0x4E5E74, 0xC0CCD6, 0x323E50}}[roll(3)];
                if (k.sub == WALRUS) f = new int[]{any(0x9A6A54, 0x84604E, 0xA88470), 0xD0A890, 0x5E4034};
                k.skin = near(f[0], 6);
                k.belly = near(f[1], 4);
                k.mark = near(f[2], 5);
                k.eye = k.sub >= SEAL ? 0x241E22 : any(0xF2D040, 0x2E3440, 0x78E0D8);
                k.style = roll(3);
                if (k.sub >= SEAL) k.wide *= k.sub == WALRUS ? 1.32f : 1.14f;
            }
        }
        clothes(k);
        if (kind == INSECT) k.extra &= ~(CLOAK | COATTAIL); // their wings are in the way
        if (kind == INSECT && k.sub == 0 && roll(ALU) == 0) beAlu(k); // the rarest visitor of all; rolled last, so nobody else changes
        if (k.kind == ANIMAL && k.sub == HAMSTER && chance(0.4f)) k.item = SEED;
        if (kind == REPTILE) k.eye2 = k.eye;
        return k;
    }

    /** the same hamster in another coat */
    static Look coat(Look k, int coat) {
        k.coat = coat;
        k.skin = FUR[HAMSTER][coat][0];
        k.belly = FUR[HAMSTER][coat][1];
        k.mark = FUR[HAMSTER][coat][2];
        return k;
    }

    /** the same cat in another coat, with other fur and eyes */
    static Look cat(Look k, int coat, int style, int eyes) {
        k.coat = coat;
        k.style = style;
        k.skin = FUR[CAT][coat][0];
        k.belly = FUR[CAT][coat][1];
        k.mark = FUR[CAT][coat][2];
        k.oli = k.molly = false;
        if (coat == VAN) van(k, Float.floatToIntBits(k.beat));
        return catEyes(k, eyes);
    }

    /** the same snow leopard in another coat, with other eyes and with or without a ruff */
    static Look snow(Look k, int coat, int style, int eyes) {
        k.coat = coat;
        k.style = style;
        k.skin = FUR[SNOW][coat][0];
        k.belly = FUR[SNOW][coat][1];
        k.mark = FUR[SNOW][coat][2];
        k.eye = k.eye2 = SNOW_IRIS[eyes];
        return k;
    }

    /** the same desert fox in another coat, with other eyes and ears */
    static Look fennec(Look k, int coat, int style, int eyes) {
        k.coat = coat;
        k.style = style;
        k.pattern = coat == BATEARED ? 1 : 3;
        k.skin = FUR[FENNEC][coat][0];
        k.belly = FUR[FENNEC][coat][1];
        k.mark = FUR[FENNEC][coat][2];
        k.eye = FENNEC_IRIS[eyes];
        return k;
    }

    private static boolean fennec(Look k) { return k.kind == ANIMAL && k.sub == FENNEC; }
    private static boolean snow(Look k) { return k.kind == ANIMAL && k.sub == SNOW; }

    /** Oli, a real Turkish Van: ginger over both eyes, the shoulders and a flank, a pale plume and soft green eyes */
    static Look oli(int age) { return beOli(look(ANIMAL, CAT, 9, 0x0711 + 31 * age, age)); }

    private static Look beOli(Look k) {
        cat(k, VAN, LONGHAIR, 5);
        k.oli = true;
        k.mark = k.hair = FUR[CAT][VAN][2];
        k.eye = k.eye2 = 0xC6D49A;
        k.wide = 1.12f;
        k.tall = 1;
        k.beat = 1;
        k.hat = 0;
        return k;
    }

    /** one in this many blue-gray cats is Molly */
    static final int MOLLY = 30;
    private static final int BLUE = 6;

    /** Molly, gray and white: one eye in her gray cap, the other in white, a saddle, a gray tail and a pink nose */
    static Look molly(int age) { return beMolly(look(ANIMAL, CAT, 9, 0x3011 + 31 * age, age)); }

    private static Look beMolly(Look k) {
        cat(k, BLUE, 0, 5);
        k.molly = true;
        k.skin = 0xF8F5F0;
        k.belly = 0xFFFFFF;
        k.mark = k.hair = 0x66656E;
        k.eye = k.eye2 = 0xA39448;
        k.wide = 1.1f;
        k.tall = 0.97f;
        k.beat = 1.6f;
        k.hat = 0;
        return k;
    }

    /** one in this many moths is Alu */
    static final int ALU = 50000;
    private static final int PINK = 0xE64CC4, WINE = 0x5C1648, BONE = 0xE0CDB4, CLAW = 0x2C1A32;

    /** Alu, a voidmoth: slate fur under a mauve ruff, dusky wings, and magenta that shines by itself */
    static Look alu(int age) { return beAlu(look(INSECT, 0, 9, 0x0711 + 31 * age, age)); }

    private static Look beAlu(Look k) {
        MothArt.dress(k, MothArt.MIXED);
        k.alu = true;
        k.wing = new int[]{3, 0, 16, 0, 0x525A6A, 0x7E6284, 0x6C3C54, 0x2A1A2E, 0x74607C, PINK, WINE};
        k.skin = k.wing[4];
        k.belly = k.wing[5];
        k.mark = k.wing[10];
        k.hair = k.wing[9];
        k.eye = 0x8A1464;
        k.style = 0;
        k.hat = 0;
        k.wide = 1.12f;
        k.tall = 1;
        return k;
    }

    /** one in this many Turkish Vans is Oli */
    static final int OLI = 30;
    /** Turkish Vans' markings: ginger, red, cream, black, blue, brown */
    private static final int[] VANS = {0xD99A64, 0xBE6A38, 0xEAC898, 0x34303A, 0x808A9C, 0x7A5640};

    /** a Turkish Van's own pattern: its color, head, tail and spots all come from this one number */
    static Look van(Look k, int seed) {
        k.van = seed;
        k.mark = k.hair = VANS[(int) (part(k, 0) * 7.99f) % 6]; // ginger and red are the most common
        if (part(k, 1) < 0.14f) { // tortoiseshell patches: two colors
            k.mark = VANS[3];
            k.hair = VANS[part(k, 2) < 0.5f ? 0 : 1];
        } else if (vanHead(k) == 1 && k.mark == VANS[0]) k.mark = k.hair = VANS[1]; // that face is Oli's alone
        return k;
    }

    /** a steady chance, 0 to 1, for one part of a Van's pattern */
    private static float part(Look k, int i) {
        long z = (k.van * 0x9E3779B97F4A7C15L) ^ (i + 1) * 0xBF58476D1CE4E5B9L;
        z = (z ^ (z >>> 30)) * 0x94D049BB133111EBL;
        z = (z ^ (z >>> 27)) * 0xBF58476D1CE4E5B9L;
        return ((z ^ (z >>> 31)) >>> 40 & 0xFFFF) / 65536f;
    }

    private static boolean van(Look k) { return cat(k) && k.coat == VAN && !k.oli; }
    private static int vanHead(Look k) { return (int) (part(k, 3) * 8); }
    private static int vanTail(Look k) { return (int) (part(k, 4) * 5); }
    /** heads that leave one ear white */
    private static boolean nearEar(Look k) { return k.oli || vanHead(k) != 3 && vanHead(k) != 7; }
    private static boolean farEar(Look k) { return k.oli || vanHead(k) != 2 && vanHead(k) != 7; }

    private static Look catEyes(Look k, int eyes) {
        k.eye = CAT_IRIS[eyes == 9 ? 7 : eyes];
        k.eye2 = eyes == 9 ? CAT_IRIS[1] : k.eye;
        return k;
    }

    private static boolean cat(Look k) { return k.kind == ANIMAL && k.sub == CAT; }
    private static boolean striped(Look k) { return k.coat < C_SPOTTED || k.coat == GINGER; }
    private static boolean hamster(Look k) { return k.kind == ANIMAL && k.sub == HAMSTER; }

    private static void clothes(Look k) {
        int a = k.age, era = a < 2 ? 0 : a < 5 ? 1 : a < 7 ? 2 : a < 8 ? 3 : 4;
        int[] dye = CLOTH[era];
        k.top = near(dye[roll(dye.length)], 8);
        k.legs = near(dye[roll(dye.length)], 8);
        if (far(k.top, k.skin) < 70) k.top = mix(k.top, WHITE, 0.55f); // clothes that match the skin would vanish
        if (far(k.legs, k.top) < 45) k.legs = mix(k.legs, INK, 0.45f);
        k.trim = any(GOLD, WHITE, 0xC8503C, 0x3C78A0, 0x4C9A6C);
        boolean wet = k.kind == AQUATIC;
        switch (era) {
            case 0 -> {
                k.bodice = any(BARE, ONE_SHOULDER, ONE_SHOULDER, SLEEVELESS);
                k.hem = any(LOIN, SKIRT);
                k.extra = BELT | any(0, BEADS, BEADS, FURRY, FURRY);
                k.item = any(0, 0, SPEAR, SPEAR, BASKET, wet ? FISH : STAFF);
            }
            case 1 -> {
                k.bodice = wet ? any(ONE_SHOULDER, SLEEVELESS, BARE) : any(SLEEVELESS, SHORT, SHORT, ONE_SHOULDER, LONG);
                k.hem = wet ? SKIRT : any(SKIRT, SKIRT, ROBE, TROUSERS);
                k.extra = BELT | any(0, BEADS, SASH, SASH, CLOAK, STRIPES);
                k.item = any(0, 0, SPEAR, STAFF, BASKET, JAR, wet ? FISH : HAMMER);
            }
            case 2 -> {
                k.bodice = wet ? SLEEVELESS : any(LONG, LONG, SHORT);
                k.hem = wet ? any(SKIRT, SHORTS) : any(TROUSERS, TROUSERS, ROBE, SKIRT);
                k.extra = any(VEST | BELT, BUTTONS | BELT, CLOAK | BELT, APRON, BUTTONS | COATTAIL, SCARF | BELT);
                k.item = any(0, 0, BOOK, LANTERN, STAFF, BASKET, HAMMER);
            }
            case 3 -> {
                k.bodice = any(SHORT, SHORT, LONG, LONG, wet ? SLEEVELESS : LONG);
                k.hem = wet ? SHORTS : any(TROUSERS, TROUSERS, TROUSERS, SHORTS, SKIRT);
                k.extra = any(ZIP, LAPELS, STRIPES, SCARF, BADGE, 0);
                k.item = any(0, 0, 0, TABLET, BOOK, FLOWER);
            }
            default -> {
                k.bodice = any(LONG, LONG, SHORT);
                k.hem = TROUSERS;
                k.legs = chance(0.6f) ? k.top : k.legs;
                k.extra = any(ZIP | BADGE, STRIPES | BADGE, COATTAIL | ZIP, SASH, CLOAK | BADGE) | BELT;
                k.trim = any(0x5ADCFF, 0xFFB84C, 0x7CF08A, 0xFF70A8);
                k.item = any(0, 0, TABLET, TABLET, LANTERN);
            }
        }
    }

    private static int far(int a, int b) {
        return Math.abs((a >> 16 & 255) - (b >> 16 & 255)) + Math.abs((a >> 8 & 255) - (b >> 8 & 255)) + Math.abs((a & 255) - (b & 255));
    }

    static final int R_HEADS = 10, R_EYES = 8, R_CROWNS = 8, R_BODIES = 8, R_ARMS = 5, R_HANDS = 6, R_LEGS = 8, R_FINISH = 6, R_PACKS = 5;
    static final int[] METAL = {0xE4E8F0, 0xB8C2D2, 0x8490A4, 0x545E72, 0xC89A54, 0xB87048, 0x9A6A50, 0xE8B83C, 0x4C78B0, 0xB84840, 0x4C8A68, 0x8A62A8, 0xE8824C, 0x3A3E4C};

    private static void robotLook(Look k) {
        k.head = roll(R_HEADS);
        k.eyes = roll(R_EYES);
        k.crown = roll(R_CROWNS);
        k.body = roll(R_BODIES);
        k.armA = roll(R_ARMS);
        k.armB = chance(0.75f) ? k.armA : roll(R_ARMS); // some were mended with what was at hand
        k.handA = roll(R_HANDS);
        k.handB = chance(0.55f) ? k.handA : roll(R_HANDS);
        k.legKind = roll(R_LEGS);
        k.finish = roll(R_FINISH);
        k.pack = roll(R_PACKS);
        k.metal = near(METAL[roll(METAL.length)], 8);
        k.metal2 = near(chance(0.5f) ? mix(k.metal, INK, 0.4f) : METAL[roll(METAL.length)], 6);
        if (far(k.metal, k.metal2) < 60) k.metal2 = mix(k.metal2, INK, 0.45f);
        k.accent = any(0xE8B83C, 0xD85450, 0x3C8ED0, 0x4CB07C, 0xF4F6FC, 0xE8824C);
        if (chance(0.3f)) k.glow = any(0x5ADCFF, 0xFFB84C, 0x7CF08A, 0xFF5E5E, 0xC88CFF);
        k.tall = some(0.78f, 1.14f);
        k.wide = some(0.8f, 1.3f);
        k.skull = some(0.82f, 1.26f);
    }

    // ---------------------------------------------------------------- brushes

    private static final Path path = new Path();
    private static final RectF rect = new RectF();
    private static Canvas c;
    private static Paint p;
    private static float dark, fade, px;
    /** fine: every small part; plain: too small for a face */
    private static boolean fine, plain;

    static int mix(int a, int b, float t) {
        int r = (a >> 16) & 255, g = (a >> 8) & 255, l = a & 255;
        return ((int) (r + (((b >> 16) & 255) - r) * t) << 16) | ((int) (g + (((b >> 8) & 255) - g) * t) << 8) | (int) (l + ((b & 255) - l) * t);
    }

    private static int shade(int rgb) { return mix(rgb, 0x1A1838, 0.3f); }
    private static int bright(int rgb) { return mix(rgb, 0xFFFFFF, 0.28f); }

    private static int at(int rgb, float alpha) {
        return (Math.max(0, Math.min(255, (int) (255 * alpha * fade))) << 24) | (rgb & 0xFFFFFF);
    }

    private static void paint(int rgb) { p.setColor(at(dark > 0 ? mix(rgb, 0x080C1C, 0.62f * dark) : rgb, 1)); }
    private static void glaze(int rgb, float alpha) { p.setColor(at(dark > 0 ? mix(rgb, 0x080C1C, 0.62f * dark) : rgb, alpha)); }
    /** what shines by itself */
    private static void light(int rgb, float alpha) { p.setColor(at(rgb, alpha)); }

    private static void box(int rgb, float l, float t, float r, float b) {
        paint(rgb);
        c.drawRect(l, t, r, b, p);
    }

    private static void soft(int rgb, float l, float t, float r, float b, float round) {
        paint(rgb);
        rect.set(l, t, r, b);
        c.drawRoundRect(rect, round, round, p);
    }

    private static void disc(int rgb, float x, float y, float r) {
        paint(rgb);
        c.drawCircle(x, y, r, p);
    }

    /** an oval round (x, y) */
    private static void oval(int rgb, float x, float y, float rx, float ry) {
        paint(rgb);
        rect.set(x - rx, y - ry, x + rx, y + ry);
        c.drawOval(rect, p);
    }

    private static void poly(int rgb, float... at) {
        paint(rgb);
        path.reset();
        path.moveTo(at[0], at[1]);
        for (int i = 2; i < at.length; i += 2) path.lineTo(at[i], at[i + 1]);
        path.close();
        c.drawPath(path, p);
    }

    /** a smooth closed outline through all the points */
    private static void curve(float... at) {
        int n = at.length / 2;
        path.reset();
        path.moveTo(at[0], at[1]);
        for (int i = 0; i < n; i++) {
            int a = 2 * ((i + n - 1) % n), b = 2 * i, d = 2 * ((i + 1) % n), e = 2 * ((i + 2) % n);
            path.cubicTo(at[b] + (at[d] - at[a]) / 6, at[b + 1] + (at[d + 1] - at[a + 1]) / 6, at[d] - (at[e] - at[b]) / 6, at[d + 1] - (at[e + 1] - at[b + 1]) / 6, at[d], at[d + 1]);
        }
        path.close();
        c.drawPath(path, p);
    }

    private static void blob(int rgb, float... at) {
        paint(rgb);
        curve(at);
    }

    private static void line(float x0, float y0, float x1, float y1, float w) {
        p.setStyle(Paint.Style.STROKE);
        p.setStrokeWidth(w);
        c.drawLine(x0, y0, x1, y1, p);
        p.setStyle(Paint.Style.FILL);
    }

    private static void line(int rgb, float x0, float y0, float x1, float y1, float w) {
        paint(rgb);
        line(x0, y0, x1, y1, w);
    }

    private static void arc(int rgb, float x, float y, float rx, float ry, float w, float from, float sweep) {
        paint(rgb);
        p.setStyle(Paint.Style.STROKE);
        p.setStrokeWidth(w);
        rect.set(x - rx, y - ry, x + rx, y + ry);
        c.drawArc(rect, from, sweep, false, p);
        p.setStyle(Paint.Style.FILL);
    }

    private static void glow(int rgb, float x, float y, float r, float alpha) {
        p.setColor(0xFFFFFFFF);
        p.setShader(new RadialGradient(x, y, r, new int[]{at(rgb, alpha), at(rgb, alpha * 0.35f), at(rgb, 0)}, new float[]{0, 0.45f, 1}, Shader.TileMode.CLAMP));
        c.drawCircle(x, y, r, p);
        p.setShader(null);
    }

    /** a round-ended limb that narrows from r0 to r1, lit from the left */
    private static void limb(int rgb, float x0, float y0, float r0, float x1, float y1, float r1) {
        if (!fine) {
            bone(rgb, x0, y0, r0, x1, y1, r1);
            return;
        }
        bone(shade(rgb), x0, y0, r0, x1, y1, r1);
        bone(rgb, x0 - r0 * 0.2f, y0, r0 * 0.8f, x1 - r1 * 0.2f, y1 - r1 * 0.08f, r1 * 0.8f);
    }

    private static void bone(int rgb, float x0, float y0, float r0, float x1, float y1, float r1) {
        float dx = x1 - x0, dy = y1 - y0, l = Math.max(0.001f, (float) Math.sqrt(dx * dx + dy * dy)), nx = -dy / l, ny = dx / l;
        poly(rgb, x0 + nx * r0, y0 + ny * r0, x1 + nx * r1, y1 + ny * r1, x1 - nx * r1, y1 - ny * r1, x0 - nx * r0, y0 - ny * r0);
        c.drawCircle(x0, y0, r0, p);
        c.drawCircle(x1, y1, r1, p);
    }

    /** a limb down to the foot at x1,y1, its round end kept inside the foot instead of below the sole */
    private static void shank(int rgb, float x0, float y0, float r0, float x1, float y1, float r1) {
        float dx = x1 - x0, dy = y1 - y0, l = Math.max(0.001f, (float) Math.sqrt(dx * dx + dy * dy)), u = 1 - Math.min(0.9f, Math.max(0, r1 - 0.42f) / l);
        limb(rgb, x0, y0, r0, x0 + dx * u, y0 + dy * u, r1);
    }

    /** a trouser leg, cut off straight a little above x1,y1 */
    private static void trouser(int rgb, float x0, float y0, float r0, float x1, float y1, float r1, float above) {
        float dx = x1 - x0, dy = y1 - y0, l = Math.max(0.001f, (float) Math.sqrt(dx * dx + dy * dy)), u = Math.max(0.1f, 1 - above / l), nx = -dy / l, ny = dx / l;
        x1 = x0 + dx * u;
        y1 = y0 + dy * u;
        poly(fine ? shade(rgb) : rgb, x0 + nx * r0, y0 + ny * r0, x1 + nx * r1, y1 + ny * r1, x1 - nx * r1, y1 - ny * r1, x0 - nx * r0, y0 - ny * r0);
        c.drawCircle(x0, y0, r0, p);
        if (!fine) return;
        poly(rgb, x0 + nx * r0, y0 + ny * r0, x1 + nx * r1, y1 + ny * r1, x1 - nx * r1 * 0.6f, y1 - ny * r1 * 0.6f, x0 - nx * r0 * 0.6f, y0 - ny * r0 * 0.6f);
        c.drawCircle(x0 - r0 * 0.2f, y0, r0 * 0.8f, p);
    }

    private static float sin(float degrees) { return (float) Math.sin(Math.toRadians(degrees)); }
    private static float cos(float degrees) { return (float) Math.cos(Math.toRadians(degrees)); }

    // ---------------------------------------------------------------- a person

    /** pixels: how tall a grown person of middling height is on screen. walk 0 (standing) to 1 */
    static void person(Canvas canvas, Paint paint, Look k, float x, float y, float pixels, boolean left, float walk, float time, float night, float alpha) {
        c = canvas;
        p = paint;
        dark = night;
        fade = alpha;
        float s = pixels / 20 * k.tall * (k.child ? 0.58f : 1);
        px = s * 20;
        fine = px >= 44;
        plain = px < 22;
        p.setShader(null);
        p.setStyle(Paint.Style.FILL);
        c.save();
        c.translate(x, y);
        c.scale(left ? -s : s, s);
        p.setColor(at(0, 0.3f)); // its shadow
        rect.set(-4.2f * k.wide, -0.7f, 4.4f * k.wide, 0.9f);
        c.drawOval(rect, p);
        float beat = time * 5.6f + k.beat;
        folk = k.people == null ? null : ModPeople.folk(k.people);
        if (folk != null) { most = folk.parts(k); more = folk.extra(k.visitor); }
        if (k.kind == CUSTOM && !suit) { MixArt.stand(x, y, s, left); MixArt.body(k, walk, beat, time); }
        else if (k.kind == ROBOT) RobotArt.robot(k, walk, beat, time);
        else if (suit) SuitArt.body(k, walk, beat, time);
        else body(k, walk, beat, time);
        c.restore();
    }

    /** they can't go out where there is no air as they are: machines can, and so can an Astrolynx with its visor on */
    static boolean needsSuit(Look k) {
        if (k.of != null) return needsSuit(k.of[MixArt.HEAD]) || k.of[MixArt.HEAD].kind == ROBOT && k.of[MixArt.BODY].kind != ROBOT;
        return k.kind != ROBOT && !(k.kind == ASTRO && k.head > 0 && !k.child);
    }

    /** the same person out where there is no air to breathe: in a space suit, if they need one */
    static void suited(Canvas canvas, Paint paint, Look k, float x, float y, float pixels, boolean left, float walk, float time, float night, float alpha) {
        suit = needsSuit(k);
        person(canvas, paint, k, x, y, pixels, left, walk, time, night, alpha);
        suit = false;
    }
    private static boolean suit;

    /** shapes of a mod that belong to nobody: what stands in a room */
    static void forms(Canvas canvas, Paint paint, ModPeople.Form[] all, float night) {
        c = canvas;
        p = paint;
        dark = night;
        fade = 1;
        fine = true;
        plain = false;
        p.setShader(null);
        p.setStyle(Paint.Style.FILL);
        for (ModPeople.Form f : all) shape(NOBODY, f, false);
    }
    private static final Look NOBODY = new Look();
    static {
        NOBODY.leather = 0x6A4630;
        NOBODY.trim = NOBODY.glow = NOBODY.eye = 0xFFD890;
        NOBODY.accent = 0xE8B83C;
    }

    /** what a mod adds to the one being drawn, or null */
    private static ModPeople.Folk folk;
    /** the shapes this one has of it */
    private static ModPeople.Piece[] most = {};
    /** and what it adds to this one character with a name */
    private static ModPeople.Piece[] more = {};

    /** the mod draws this part of them instead of the game */
    private static boolean own(int slot) { return folk != null && (folk.bare || ModPeople.replaces(most, slot) || ModPeople.replaces(more, slot)); }

    /** the mod's shapes for one part of the body, in the place it has now */
    private static void parts(Look k, int slot, float time, boolean far) {
        if (folk == null) return;
        parts(k, most, slot, time, far);
        parts(k, more, slot, time, far);
    }

    private static void parts(Look k, ModPeople.Piece[] all, int slot, float time, boolean far) {
        for (ModPeople.Piece m : all) {
            if (m.slot != slot || m.detail == 1 && plain || m.detail == 2 && !fine) continue;
            c.save();
            if (m.sway != 0) {
                float x = slot == ModPeople.TAIL ? -1.2f : 0, y = slot == ModPeople.TAIL ? -8 : slot == ModPeople.BEHIND || slot == ModPeople.TORSO ? -13.5f : 0;
                c.rotate(m.sway * (float) Math.sin(time * 1.7f + k.beat), x, y);
            }
            for (ModPeople.Form f : m.forms) shape(k, f, far);
            c.restore();
        }
    }

    private static void shape(Look k, ModPeople.Form f, boolean far) {
        int rgb = f.token < 0 ? f.rgb : token(k, f.token);
        if (far) rgb = shade(rgb);
        float[] a = f.at;
        float night = dark, seen = fade;
        if (f.unlit) dark = 0;
        fade *= f.alpha;
        switch (f.form) {
            case ModPeople.DISC -> disc(rgb, a[0], a[1], a[2]);
            case ModPeople.OVAL -> oval(rgb, a[0], a[1], a[2], a[3]);
            case ModPeople.POLYGON -> poly(rgb, a);
            case ModPeople.BLOB -> blob(rgb, a);
            case ModPeople.LINE -> { line(rgb, a[0], a[1], a[2], a[3], f.width); c.drawCircle(a[0], a[1], f.width / 2, p); c.drawCircle(a[2], a[3], f.width / 2, p); }
            case ModPeople.ARC -> arc(rgb, a[0], a[1], a[2], a[3], f.width, f.from, f.sweep);
            case ModPeople.LIMB -> limb(rgb, a[0], a[1], a[2], a[3], a[4], a[5]);
            default -> glow(dark > 0 ? mix(rgb, 0x080C1C, 0.62f * dark) : rgb, a[0], a[1], a[2], 1);
        }
        dark = night;
        fade = seen;
    }

    /** a color a mod asks for by name: the one this person has there */
    private static int token(Look k, int t) {
        boolean robot = k.kind == ROBOT;
        int skin = robot ? k.metal : k.skin, belly = robot ? k.metal2 : k.belly, mark = robot ? k.accent : k.mark, hair = robot ? k.accent : k.hair;
        return switch (t) {
            case 0 -> skin;
            case 1 -> shade(skin);
            case 2 -> bright(skin);
            case 3 -> belly;
            case 4 -> shade(belly);
            case 5 -> mark;
            case 6 -> shade(mark);
            case 7 -> hair;
            case 8 -> shade(hair);
            case 9 -> bright(hair);
            case 10 -> robot ? k.glow : k.eye;
            case 11 -> k.glow;
            case 12 -> robot ? k.accent : k.top;
            case 13 -> robot ? k.metal2 : k.legs;
            case 14 -> robot ? k.accent : k.trim;
            case 15 -> robot ? DARK : k.leather;
            case 16 -> robot || k.metal != 0 ? k.metal : STEEL;
            case 17 -> robot || k.metal2 != 0 ? k.metal2 : MID;
            case 18 -> robot || k.accent != 0 ? k.accent : k.trim;
            case 19 -> INK;
            default -> WHITE;
        };
    }

    /** a mod's shapes round a joint: (0, 0) is where it is and +y goes along the limb */
    private static void joint(Look k, int slot, float x, float y, float turn, float time, boolean far) {
        if (folk == null) return;
        c.save();
        c.translate(x, y);
        c.rotate(-turn);
        parts(k, slot, time, far);
        c.restore();
    }

    /** a mod's shapes in the places of the head, whose middle is (0, 0) now */
    private static void crowned(Look k, float time) {
        parts(k, ModPeople.HEAD, time, false);
        parts(k, ModPeople.HAT, time, false);
    }

    private static final float[] footA = new float[8], footB = new float[8];

    /** hip, knee, (hock,) ankle */
    private static void stride(float[] out, float x, float a, float bend, boolean digit, float length) {
        out[0] = x;
        out[1] = -8.1f;
        float a1 = digit ? a + 24 : a + bend * 0.45f, a2 = digit ? a - 36 - bend * 0.5f : a - bend, l1 = (digit ? 3.5f : 3.9f) * length, l2 = (digit ? 3.3f : 3.6f) * length;
        out[2] = out[0] + l1 * sin(a1);
        out[3] = out[1] + l1 * cos(a1);
        out[4] = out[2] + l2 * sin(a2);
        out[5] = out[3] + l2 * cos(a2);
        float a3 = a + 14 - bend * 0.4f;
        out[6] = digit ? out[4] + 1.9f * sin(a3) : out[4];
        out[7] = digit ? out[5] + 1.9f * cos(a3) : out[5];
    }

    private static void body(Look k, float walk, float beat, float time) {
        float swing = walk * (float) Math.sin(beat), lift = walk * (float) Math.cos(beat), w = k.wide;
        float hip = k.kind == ASTRO ? 1.75f : 1.15f;
        stride(footA, -hip * w, 25 * swing, 34 * Math.max(0, lift), k.digit, hamster(k) ? 0.64f : 1);
        stride(footB, hip * w, -25 * swing, 34 * Math.max(0, -lift), k.digit, hamster(k) ? 0.64f : 1);
        float down = -0.55f - Math.max(footA[7], footB[7]); // the lower foot stands on the ground
        float breath = 0.07f * (float) Math.sin(time * 1.7f + k.beat);
        c.save();
        c.translate(0, down);
        if (!own(ModPeople.BEHIND)) {
            if ((k.extra & CLOAK) != 0) {
                c.save();
                if (hamster(k)) c.scale(1.06f, 0.79f, 0, -13.8f);
                cloak(k, swing, time);
                c.restore();
            }
            if (k.kind == REPTILE && k.sub == TURTLE) shell(k);
            if (k.kind == INSECT) MothArt.wings(k, walk, time);
        }
        parts(k, ModPeople.BEHIND, time, false);
        if (k.kind != ASTRO) anyTail(k, time, walk);
        // the far arm, with what it carries
        float sh = -13.5f - breath, sx = 2.45f * w;
        boolean holds = k.item != 0 && !k.child;
        float a1 = holds ? 14 + 5 * swing : 12 + 24 * swing, a2 = holds ? 62 + 5 * swing : 18 + 28 * swing;
        float open = k.kind == AVIAN ? Math.max(0, k.spread) : 0; // wings held out wide
        if (open > 0 && !holds) { a1 += (98 + 4 * breath - a1) * open; a2 += (116 + 40 * breath - a2) * open; }
        arm(k, sx, sh, a1, a2, true, holds ? k.item : 0, time);
        if ((k.kind == INSECT || k.arms) && !own(ModPeople.FAR_ARM)) lowArm(k, sx * 0.8f, sh + 2.7f, 26 + 8 * swing, 64 + 8 * swing, true, time);
        leg(k, footB, true);
        leg(k, footA, false);
        if (k.kind == ASTRO) anyTail(k, time, walk); // over the hip, for the belly goes on into it
        if (k.kind == HUMAN || folk != null) {
            headAt(k, breath);
            if (k.kind == HUMAN && !own(ModPeople.HEAD_BEHIND) && !own(ModPeople.HEAD)) hairBehind(k);
            parts(k, ModPeople.HEAD_BEHIND, time, false);
            c.restore();
        }
        if (k.kind == AQUATIC && (k.sub == SHARK || k.sub == ORCA || k.sub == DOLPHIN) && !own(ModPeople.BEHIND)) { // the fin on their back
            poly(shade(k.skin), -1.6f * w, -13.8f, -3.4f * w, -13.3f, -6 * w, -13.9f, -4.7f * w, -11.6f, -4.4f * w, -9.4f, -1.6f * w, -9.4f);
            poly(k.skin, -1.6f * w, -13.6f, -3.4f * w, -13.1f, -5.7f * w, -13.7f, -4.1f * w, -11.6f, -3.6f * w, -10, -1.6f * w, -10);
        }
        if (own(ModPeople.TORSO)) { }
        else if (k.kind == ASTRO) LynxArt.torso(k, w, breath, swing, time);
        else torso(k, w, breath, swing);
        parts(k, ModPeople.TORSO, time, false);
        if ((k.kind == INSECT || k.arms) && !own(ModPeople.NEAR_ARM)) lowArm(k, -sx * 0.62f, sh + 2.9f, 14 - 10 * swing, 74 - 8 * swing, false, time);
        float b1 = -13 - 24 * swing, b2 = -7 - 16 * swing;
        if (open > 0) { b1 += (-98 - 4 * breath - b1) * open; b2 += (-116 - 40 * breath - b2) * open; }
        arm(k, -sx, sh, b1, b2, false, 0, time);
        headAt(k, breath);
        if (!own(ModPeople.HEAD)) head(k, time);
        crowned(k, time);
        c.restore();
        c.restore();
    }

    private static void anyTail(Look k, float time, float walk) {
        if (!own(ModPeople.TAIL)) tail(k, time, walk);
        parts(k, ModPeople.TAIL, time, false);
    }

    /** insects have a second, smaller pair of arms */
    private static void lowArm(Look k, float x, float y, float a1, float a2, boolean far, float time) {
        c.save();
        c.scale(0.76f, 0.76f, x, y);
        ModPeople.Folk was = folk;
        folk = null; // a mod's arms are the upper ones
        arm(k, x, y, a1, a2, far, 0, time);
        folk = was;
        c.restore();
    }

    /** the young have large heads */
    private static void headAt(Look k, float breath) {
        c.save();
        c.translate(0.35f, -16.9f - breath - (k.sub == SNAKE && k.kind == REPTILE ? 0.9f : 0));
        float big = (k.child ? 1.42f : 1.08f) * (hamster(k) ? 1.2f : fennec(k) ? 1.14f : 1);
        c.scale(big, big);
        if (hamster(k)) c.translate(0, -0.3f);
        if (k.child) c.translate(0, -0.7f);
    }

    private static void leg(Look k, float[] f, boolean far) {
        limbs(k, f, far);
        joint(k, ModPeople.FEET, f[6], f[7], 0, 0, far);
    }

    private static void limbs(Look k, float[] f, boolean far) {
        if (folk != null && folk.bare) return;
        boolean cloth = k.hem == TROUSERS, half = k.hem == SHORTS;
        int skin = far ? shade(k.skin) : k.skin, legs = far ? shade(k.legs) : k.legs;
        float w = 0.55f + 0.45f * k.wide, end = k.kind == HUMAN ? 0.72f : 0.8f;
        if (k.kind == AVIAN) { BirdArt.leg(k, f, far, cloth, half, legs, w); return; }
        if (k.digit) {
            limb(cloth || half ? legs : skin, f[0], f[1], 1.45f * w, f[2], f[3], 1.1f * w);
            limb(cloth ? legs : skin, f[2], f[3], 1.05f * w, f[4], f[5], 0.72f * w);
            int low = cloth && k.shoes && k.age > 3 ? legs : cat(k) ? far ? shade(catPaw(k)) : catPaw(k) : skin;
            shank(low, f[4], f[5], 0.68f * w, f[6], f[7], 0.62f * w);
            if (k.molly && !cloth && !plain) { // gray haunches
                int ink = far ? shade(k.mark) : k.mark;
                if (!half) limb(ink, f[0], f[1], 1.45f * w, f[2], f[3], 1.1f * w);
                limb(ink, f[2], f[3], 1.06f * w, f[2] + (f[4] - f[2]) * 0.4f, f[3] + (f[5] - f[3]) * 0.4f, 0.92f * w);
            }
            if (snow(k) && !cloth && !plain) for (int i = 0; i < 2; i++) rosette(k, f[2] + (f[4] - f[2]) * (0.2f + 0.45f * i) - 0.15f, f[3] + (f[5] - f[3]) * (0.2f + 0.45f * i), 0.42f, 60 * i, far);
            if (van(k) && !cloth && !plain && part(k, far ? 17 : 16) < 0.36f) {
                float u = 0.25f + 0.35f * part(k, 18), px = f[2] + (f[4] - f[2]) * u, py = f[3] + (f[5] - f[3]) * u;
                oval(far ? shade(k.mark) : k.mark, px, py, 0.72f * w, 0.95f);
            }
            if (cat(k) && !cloth && fine) bars(k, f[2], f[3], f[4], f[5], 0.8f * w, far);
        } else {
            limb(cloth || half ? legs : skin, f[0], f[1], 1.35f * w, f[2], f[3], 1.02f * w);
            if (cloth) {
                if (!k.shoes) shank(skin, f[2], f[3], 0.6f * w, f[4], f[5], 0.62f * w); // the ankle
                trouser(legs, f[2], f[3], 1.08f * w, f[4], f[5], 0.95f * w, k.shoes && k.age > 3 ? 1.1f : 0.35f);
            } else shank(skin, f[2], f[3], w, f[4], f[5], end * w);
        }
        if (k.kind == ASTRO && k.pattern == 1 && !cloth && !plain) for (int i = 0; i < 4; i++) disc(far ? shade(k.mark) : k.mark, f[2] - 0.45f + 0.7f * (i % 2), f[3] - 1.7f + 0.95f * i, 0.24f);
        if (fine && k.scaly && !cloth) for (int i = 0; i < 3; i++) disc(far ? shade(k.mark) : k.mark, f[2] + (f[4] - f[2]) * (0.2f + 0.3f * i) - 0.1f, f[3] + (f[5] - f[3]) * (0.2f + 0.3f * i), 0.24f);
        float x = f[6], y = f[7];
        if (own(ModPeople.FEET)) return;
        if (k.shoes) { // boots by most times, sandals before
            int boot = far ? shade(k.leather) : k.leather;
            if (k.age > 3) limb(boot, x, y - 1.3f, 0.92f * w, x, y - Math.max(0, 0.82f * w - 0.5f), 0.82f * w);
            blob(boot, x - 0.85f, y - 0.55f, x + 0.5f, y - 0.6f, x + 1.9f, y + 0.05f, x + 1.8f, y + 0.55f, x - 0.8f, y + 0.55f);
        } else if (k.kind == AQUATIC) { // broad webbed feet
            poly(skin, x - 0.8f, y - 0.4f, x + 0.5f, y - 0.5f, x + 2.9f, y + 0.1f, x + 2.5f, y + 0.3f, x + 2.8f, y + 0.55f, x - 0.9f, y + 0.55f);
            if (fine) for (int i = 0; i < 2; i++) line(far ? shade(k.mark) : mix(k.skin, k.mark, 0.6f), x + 0.4f, y - 0.05f + 0.1f * i, x + 2.4f, y + 0.12f + 0.28f * i, 0.13f);
        } else if (k.kind == REPTILE) {
            blob(skin, x - 0.7f, y - 0.5f, x + 0.5f, y - 0.6f, x + 1.7f, y + 0.1f, x + 1.6f, y + 0.55f, x - 0.7f, y + 0.55f);
            if (!plain) for (int i = 0; i < 3; i++) poly(k.belly, x + 0.5f + 0.6f * i, y + 0.12f, x + 1.35f + 0.6f * i, y + 0.55f, x + 0.5f + 0.6f * i, y + 0.55f);
        } else if (k.kind == ANIMAL) {
            c.save();
            if (k.sub == SNOW) c.scale(1.22f, 1.22f, x, y + 0.55f);
            int sock = k.pattern == 1 || k.sub == FOX || k.sub == PANDA || k.sub == RACCOON ? k.mark : k.pattern == 2 ? k.belly : k.skin;
            if (k.sub == DEER || k.sub == GOAT) sock = 0x3A2C28;
            if (k.sub == HAMSTER) sock = PAW;
            if (k.sub == CAT) sock = catPaw(k);
            blob(far ? shade(sock) : sock, x - 0.9f, y - 0.4f, x + 0.3f, y - 0.75f, x + 1.7f, y - 0.15f, x + 1.85f, y + 0.5f, x - 0.8f, y + 0.55f);
            if (fine) for (int i = 0; i < 2; i++) line(shade(shade(sock)), x + 0.8f + 0.5f * i, y + 0.05f, x + 0.85f + 0.5f * i, y + 0.5f, 0.14f);
            c.restore();
        } else if (k.kind == ASTRO) { // broad paws
            int paw = far ? shade(LynxArt.paw(k)) : LynxArt.paw(k);
            blob(paw, x - 1, y - 0.4f, x + 0.3f, y - 0.95f, x + 1.9f, y - 0.3f, x + 2.15f, y + 0.5f, x - 0.9f, y + 0.55f);
            if (fine) for (int i = 0; i < 2; i++) line(shade(shade(paw)), x + 0.85f + 0.55f * i, y - 0.15f, x + 0.92f + 0.55f * i, y + 0.48f, 0.15f);
        } else {
            blob(skin, x - 0.7f, y - 0.4f, x + 0.4f, y - 0.5f, x + 1.6f, y + 0.15f, x + 1.5f, y + 0.55f, x - 0.7f, y + 0.55f);
            if (k.alu && !plain) for (int i = 0; i < 2; i++) poly(CLAW, x + 0.35f + 0.75f * i, y - 0.2f + 0.2f * i, x + 1.75f + 0.75f * i, y + 0.55f, x + 0.3f + 0.75f * i, y + 0.55f);
        }
    }

    private static void arm(Look k, float x, float y, float a1, float a2, boolean far, int item, float time) {
        int slot = far ? ModPeople.FAR_ARM : ModPeople.NEAR_ARM;
        if (own(slot)) {
            if (item != 0) carried(k, item, x + 3.1f * sin(a1) + 2.9f * sin(a2) + 0.2f, y + 3.1f * cos(a1) + 2.9f * cos(a2), time);
        } else bent(k, x, y, a1, a2, far, item, time);
        if (folk == null) return;
        joint(k, slot, x, y, a1, time, far);
        joint(k, ModPeople.HAND, x + 3.1f * sin(a1) + 2.9f * sin(a2), y + 3.1f * cos(a1) + 2.9f * cos(a2), a2, time, far);
    }

    private static void bent(Look k, float x, float y, float a1, float a2, boolean far, int item, float time) {
        float w = 0.5f + 0.5f * k.wide, ex = x + 3.1f * sin(a1), ey = y + 3.1f * cos(a1), hx = ex + 2.9f * sin(a2), hy = ey + 2.9f * cos(a2);
        int fur = hamster(k) ? armFur(k, far) : cat(k) ? catArm(k, far) : k.skin, skin = far ? shade(fur) : fur, top = far ? shade(k.top) : k.top;
        int low = skin; // the forearm
        if (k.kind == AVIAN) {
            BirdArt.wing(k, x, y, ex, ey, hx, hy, a2, far, item != 0 ? 0 : Math.max(0, k.spread));
            skin = far ? shade(BirdArt.arm(k, false)) : BirdArt.arm(k, false);
            low = far ? shade(BirdArt.arm(k, true)) : BirdArt.arm(k, true);
        }
        if (item != 0) carried(k, item, hx + 0.2f, hy - (hamster(k) && (item == SPEAR || item == STAFF) ? 2.3f : 0), time);
        if (k.kind == AQUATIC && k.sub != WALRUS && k.sub != SEAL && k.bodice != LONG && !plain) // a fin along the forearm
            poly(mix(skin, k.mark, 0.6f), ex, ey, ex + (far ? 1.7f : -1.7f), ey + 0.5f, hx + (far ? 0.3f : -0.3f), hy - 0.4f);
        limb(k.bodice == LONG ? top : low, ex, ey, 0.8f * w, hx, hy, (k.bodice == LONG ? 0.72f : 0.6f) * w);
        limb(k.bodice == LONG ? top : skin, x, y, 1.02f * w, ex, ey, 0.84f * w);
        if (hamster(k) && !plain && k.bodice != LONG && (k.coat == SPOTTED || k.coat == ROAN)) for (int i = 0; i < 3; i++) disc(far ? shade(k.mark) : k.mark, x + (hx - x) * (0.3f + 0.24f * i) + (i % 2 == 0 ? -0.3f : 0.25f), y + (hy - y) * (0.3f + 0.24f * i), k.coat == ROAN ? 0.18f : 0.36f);
        if (snow(k) && !plain && k.bodice != LONG) for (int i = k.bodice == SHORT ? 2 : 0; i < 4; i++) {
            float t = (i % 2 == 0 ? 0.3f : 0.75f), fx = i < 2 ? x : ex, fy = i < 2 ? y : ey, gx = i < 2 ? ex : hx, gy = i < 2 ? ey : hy;
            rosette(k, fx + (gx - fx) * t + (i % 2 == 0 ? -0.2f : 0.18f), fy + (gy - fy) * t, i < 2 ? 0.46f : 0.36f, 70 * i, far);
        }
        if (cat(k) && (k.oli || k.molly) && !plain && (k.bodice == BARE || k.bodice == ONE_SHOULDER || k.bodice == SLEEVELESS)) limb(far ? shade(k.mark) : k.mark, x, y, 1.03f * w, x + (ex - x) * 0.5f, y + (ey - y) * 0.5f, 0.93f * w);
        if (cat(k) && fine && k.bodice != LONG) {
            bars(k, ex, ey, hx, hy, 0.62f * w, far);
            if (k.bodice != SHORT) bars(k, x, y + 0.8f, ex, ey, 0.8f * w, far);
        }
        if (van(k) && !plain) for (int i = 0; i < 2; i++) if (part(k, (far ? 12 : 10) + i) < 0.34f) { // a spot on the upper arm, one on the lower
            float u = 0.35f + 0.3f * part(k, 14 + i), px = i == 0 ? x + (ex - x) * u : ex + (hx - ex) * u, py = i == 0 ? y + (ey - y) * u : ey + (hy - ey) * u;
            int ink = i == 0 ? k.mark : k.hair;
            if (i == 0 ? k.bodice == BARE || k.bodice == ONE_SHOULDER || k.bodice == SLEEVELESS : k.bodice != LONG) limb(far ? shade(ink) : ink, px, py - 0.35f, (i == 0 ? 0.88f : 0.68f) * w, px, py + 0.35f, (i == 0 ? 0.84f : 0.66f) * w);
        }
        if (k.bodice == SHORT) limb(top, x, y, 1.12f * w, x + (ex - x) * 0.62f, y + (ey - y) * 0.62f, 1.08f * w);
        else if (k.bodice == SLEEVELESS || (k.bodice == ONE_SHOULDER && !far)) disc(top, x + (far ? -0.35f : 0.35f), y + 0.05f, 0.86f * w);
        if (fine && k.scaly && k.bodice != LONG) for (int i = 0; i < 3; i++) disc(far ? shade(k.mark) : k.mark, ex + (hx - ex) * 0.32f * i - 0.15f, ey + (hy - ey) * 0.32f * i, 0.2f);
        if (fine && k.bodice == LONG && (k.extra & STRIPES) != 0) line(k.trim, hx - 0.7f, hy - 0.75f, hx + 0.7f, hy - 0.75f, 0.4f);
        if (own(ModPeople.HAND)) return;
        if (k.kind == AVIAN) { BirdArt.hand(k, hx, hy, far); return; }
        int hand = k.kind == ANIMAL && (k.pattern == 1 || k.sub == FOX || k.sub == RACCOON || k.sub == PANDA) ? k.mark : k.kind == ANIMAL && k.pattern == 2 ? k.belly : k.skin;
        if (hamster(k)) hand = PAW;
        if (cat(k)) hand = catPaw(k);
        if (k.kind == ASTRO) hand = LynxArt.paw(k);
        if (far) hand = shade(hand);
        float big = snow(k) ? 1.08f : k.kind == ANIMAL ? 0.92f : k.kind == HUMAN ? 0.74f : 0.8f;
        disc(hand, hx, hy + 0.25f, big * w);
        if (!plain) { // a thumb for every one of them
            float out = far ? -1 : 1;
            disc(hand, hx + out * 0.72f * w, hy + 0.05f, 0.34f * w);
            if (k.kind == REPTILE && k.sub != FROG && k.sub != NEWT) for (int i = -1; i <= 1; i++) poly(k.belly, hx + 0.45f * i - 0.18f, hy + 0.8f, hx + 0.45f * i + 0.18f, hy + 0.8f, hx + 0.45f * i, hy + 1.45f);
            else if (k.alu) for (int i = -1; i <= 1; i++) poly(CLAW, hx + 0.48f * i - 0.27f, hy + 0.62f, hx + 0.48f * i + 0.27f, hy + 0.62f, hx + 0.62f * i, hy + 1.6f);
            else if (k.kind == REPTILE) for (int i = -1; i <= 1; i++) disc(hand, hx + 0.55f * i, hy + 1.05f, 0.32f);
            else if ((k.kind == ANIMAL || k.kind == ASTRO) && fine) for (int i = 0; i < 2; i++) line(shade(shade(hand)), hx - 0.25f + 0.5f * i, hy + 0.55f, hx - 0.25f + 0.5f * i, hy + 1.05f, 0.13f);
        }
    }

    private static void torso(Look k, float w, float breath, float swing) {
        float t = -14.2f - breath, sh = 2.75f * w, waist = 2.05f * w, hip = 2.35f * w;
        if (k.kind == AQUATIC && k.sub >= SEAL ) waist = 2.5f * w;
        if (hamster(k)) { waist = 3 * w; hip = 2.75f * w; }
        limb(k.skin, 0.1f, t + 0.6f, k.kind == HUMAN ? 1.05f : 1.3f, 0.3f, t - 1.4f, k.kind == HUMAN ? 1 : 1.25f); // neck
        boolean bare = k.bodice == BARE;
        int skin = bare || k.bodice == ONE_SHOULDER ? k.skin : k.top;
        blob(shade(skin), -sh, t + 0.7f, -sh * 0.5f, t, sh * 0.5f, t, sh, t + 0.7f, waist, -10.4f, hip, -7.6f, 0, -6.9f, -hip, -7.6f, -waist, -10.4f);
        blob(skin, -sh * 0.97f, t + 0.75f, -sh * 0.5f, t + 0.08f, sh * 0.3f, t + 0.1f, sh * 0.55f, t + 1.2f, waist * 0.5f, -10.4f, hip * 0.5f, -7.4f, -hip * 0.5f, -7.1f, -hip * 0.97f, -7.7f, -waist * 0.97f, -10.4f);
        if (bare || k.bodice == ONE_SHOULDER) {
            if (hamster(k)) coatOnBack(k, w, t);
            if (cat(k)) catBack(k, w, t);
            if (snow(k) && !plain) for (int i = 0; i < 8; i++) rosette(k, (i % 2 == 0 ? -1 : 1) * (i % 4 < 2 ? 1.75f : 2) * w, t + 1.3f + 0.78f * i, 0.44f, 50 * i, false);
            if (hamster(k)) blob(k.belly, -0.9f * w, t + 0.5f, 1.4f * w, t + 0.5f, 2.2f * w, -10.2f, 1.6f * w, -7.4f, -0.9f * w, -7.4f, -1.5f * w, -10.2f);
            else if (k.kind != HUMAN) blob(k.belly, -0.9f * w, t + 0.5f, 1.5f * w, t + 0.5f, 1.7f * w, -10.6f, 1.2f * w, -7.4f, -0.6f * w, -7.4f, -1 * w, -10.6f);
            if (k.kind == REPTILE && !plain && k.sub != FROG) for (int i = 0; i < 4; i++) line(shade(k.belly), -0.8f * w, t + 1.7f + 1.3f * i, 1.5f * w, t + 1.7f + 1.3f * i, 0.16f);
            if (k.kind == INSECT && !plain) for (int i = 0; i < 3; i++) line(mix(k.belly, k.skin, 0.6f), -0.95f * w, t + 3.3f + 1.2f * i, 1.6f * w, t + 3.3f + 1.2f * i, 0.42f);
            if (k.kind == AVIAN) BirdArt.chest(k, w, t);
            if (k.kind == HUMAN && fine) line(shade(k.skin), 0.4f, t + 1.6f, 0.4f, t + 3, 0.18f);
        }
        if (k.bodice == ONE_SHOULDER) blob(k.top, -sh, t + 0.6f, -sh * 0.45f, t - 0.05f, waist * 0.98f, -11.1f, hip, -7.6f, 0, -6.9f, -hip, -7.6f, -waist, -10.4f);
        c.save();
        if (hamster(k)) c.scale(1, 0.68f, 0, -8.8f);
        hem(k, w, swing);
        c.restore();
        if (fine) details(k, w, t);
        else if ((k.extra & (BELT | SASH)) != 0) box((k.extra & SASH) != 0 ? k.trim : k.leather, (hamster(k) ? -2.7f : -2.1f) * w, -9.3f, (hamster(k) ? 2.7f : 2.1f) * w, -8.4f);
        over(k, w, t, sh);
    }

    /** a fur edge, a cloak's collar, a scarf */
    private static void over(Look k, float w, float t, float sh) {
        if ((k.extra & FURRY) != 0 && k.bodice != BARE) for (int i = 0; i < 5; i++) disc(mix(k.top, WHITE, 0.45f), -2.2f * w + 1.05f * w * i, t + 0.45f + (i == 0 || i == 4 ? 0.4f : 0), 0.72f);
        if ((k.extra & CLOAK) != 0) { // its collar and clasp
            blob(k.legs, -sh * 1.05f, t + 1.1f, -sh * 0.6f, t - 0.45f, sh * 0.6f, t - 0.45f, sh * 1.05f, t + 1.1f, 0.4f, t + 0.9f);
            disc(k.trim, 0.4f, t + 0.7f, 0.46f);
        }
        if ((k.extra & SCARF) != 0) {
            soft(shade(k.trim), -1.8f, t - 0.7f, 2.1f, t + 0.7f, 0.6f);
            soft(k.trim, -1.8f, t - 0.7f, 1.4f, t + 0.45f, 0.5f);
            poly(k.trim, -1.5f, t + 0.3f, -0.3f, t + 0.3f, -0.5f, t + 3.6f, -1.6f, t + 3.4f);
        }
    }

    private static void hem(Look k, float w, float swing) {
        float hip = (hamster(k) ? 2.75f : 2.35f) * w, s = 0.9f * swing;
        int rgb = k.bodice == BARE || k.hem == LOIN ? k.legs : k.top;
        if (k.hem == LOIN) {
            box(k.leather, -hip, -8.5f, hip, -7.4f);
            poly(shade(rgb), -1.6f * w, -7.7f, 1.7f * w, -7.7f, 1.3f * w + s, -4.1f, 0.2f + s, -4.7f, -1.1f * w + s, -4);
            poly(rgb, -1.6f * w, -7.7f, 0.8f * w, -7.7f, 0.3f * w + s, -4.6f, -1.1f * w + s, -4);
        } else if (k.hem == SKIRT || k.hem == ROBE) {
            boolean robe = k.hem == ROBE;
            float b = robe ? -1.1f : -4.4f, out = (robe ? 3.3f : 3.1f) * w * (hamster(k) ? 1.08f : 1);
            blob(shade(rgb), -hip * 0.9f, -8.8f, hip * 0.9f, -8.8f, out + Math.abs(s), b - 0.3f, 0.2f + s, b + 0.25f, -out - Math.abs(s), b - 0.3f);
            poly(rgb, -hip * 0.8f, -8.8f, hip * 0.35f, -8.8f, out * 0.3f + s, b, -out * 0.86f + s * 0.4f, b - 0.15f);
            if (fine) {
                line(shade(shade(rgb)), hip * 0.4f, -7.4f, out * 0.42f + s, b - 0.2f, 0.18f);
                line(shade(rgb), -hip * 0.3f, -7.2f, -out * 0.3f + s, b - 0.1f, 0.18f);
            }
            if (!plain && (k.extra & (STRIPES | BEADS | SASH)) != 0) poly(k.trim, -out * 0.93f - Math.abs(s) * 0.6f, b - 0.95f, out * 0.93f + Math.abs(s) * 0.6f, b - 0.95f, out * 0.97f + Math.abs(s) * 0.7f, b - 0.4f, -out * 0.97f - Math.abs(s) * 0.7f, b - 0.4f);
        } else if (k.bodice == BARE) soft(k.legs, -hip, -9.2f, hip, -6.9f, 0.8f);
        else { // a shirt over trousers
            poly(shade(k.top), -hip * 0.98f, -8.2f, hip * 0.98f, -8.2f, hip, -6.8f, -hip, -6.8f);
            poly(k.top, -hip * 0.98f, -8.2f, hip * 0.45f, -8.2f, hip * 0.45f, -6.8f, -hip, -6.8f);
            if ((k.extra & COATTAIL) != 0) {
                poly(shade(k.top), hip * 0.35f, -7.6f, hip, -7.6f, hip * 1.3f + s, -3.1f, hip * 0.6f + s, -3);
                poly(k.top, -hip, -7.6f, -hip * 0.05f, -7.6f, -hip * 0.35f + s, -3, -hip * 1.3f + s, -3.1f);
            }
        }
    }

    private static void details(Look k, float w, float t) {
        int e = k.extra;
        if ((e & VEST) != 0) {
            poly(k.legs, -2.6f * w, t + 0.4f, -1.1f * w, t + 0.2f, -0.4f, -8, -2.2f * w, -7.4f, -2 * w, -10.4f);
            poly(shade(k.legs), 2.6f * w, t + 0.4f, 1.6f * w, t + 0.2f, 1.1f, -8, 2.2f * w, -7.4f, 2 * w, -10.4f);
        }
        if ((e & LAPELS) != 0) {
            poly(WHITE, -0.6f, t + 0.1f, 1.5f, t + 0.1f, 0.6f, t + 3.4f);
            poly(k.trim == WHITE ? 0xC8503C : k.trim, 0.3f, t + 0.5f, 0.85f, t + 0.5f, 0.95f, t + 2.6f, 0.6f, t + 3.2f, 0.25f, t + 2.6f);
            poly(shade(k.top), -0.9f, t + 0.1f, -0.4f, t + 0.1f, 0.6f, t + 3.6f, -1.4f, t + 1.7f);
            poly(shade(shade(k.top)), 1.8f, t + 0.1f, 1.3f, t + 0.1f, 0.6f, t + 3.6f, 2, t + 1.7f);
        }
        if ((e & BUTTONS) != 0) for (int i = 0; i < 4; i++) disc(k.trim, 0.5f, t + 1.4f + 1.35f * i, 0.26f);
        if ((e & ZIP) != 0) {
            line(shade(shade(k.top)), 0.5f, t + 0.3f, 0.5f, -7, 0.26f);
            poly(bright(k.top), -1, t - 0.2f, 0.5f, t + 1.1f, -0.9f, t + 1.2f);
            poly(k.top, 1.9f, t - 0.2f, 0.5f, t + 1.1f, 1.8f, t + 1.2f);
        }
        if ((e & STRIPES) != 0) {
            line(k.trim, -2.25f * w, t + 2.3f, 2.2f * w, t + 2.3f, 0.55f);
            line(mix(k.trim, k.top, 0.4f), -2.15f * w, t + 3.2f, 2.1f * w, t + 3.2f, 0.32f);
        }
        if ((e & APRON) != 0) {
            poly(0xECE4D2, -1.3f * w, t + 1.8f, 1.7f * w, t + 1.8f, 2 * w, -4.4f, -1.7f * w, -4.4f);
            poly(0xCFC4AE, 0.9f * w, t + 1.8f, 1.7f * w, t + 1.8f, 2 * w, -4.4f, 1.1f * w, -4.4f);
            soft(0xCFC4AE, -0.9f * w, -8, 0.7f * w, -6, 0.3f);
        }
        if ((e & BELT) != 0 && (e & APRON) == 0) {
            float r = (hamster(k) ? 2.82f : 2.15f) * w;
            box(k.leather, -r, -9.3f, r, -8.35f);
            soft(k.age > 1 ? GOLD : bright(k.leather), 0, -9.45f, 1.1f, -8.2f, 0.2f);
        }
        if ((e & SASH) != 0) {
            poly(k.trim, -2.5f * w, t + 0.3f, -1.4f * w, t - 0.05f, 2.2f * w, -9, 2.1f * w, -7.7f);
            poly(shade(k.trim), 0.9f * w, -10.7f, 2.2f * w, -9, 2.1f * w, -7.7f, 0.6f * w, -9.6f);
        }
        if ((e & BEADS) != 0) for (int i = 0; i < 7; i++) {
            float a = 150 - 20 * i;
            disc(i == 3 ? k.trim : i % 2 == 0 ? 0xEDE2C8 : 0xB4583C, 0.4f + 1.75f * cos(a), t - 0.2f + 1.7f * sin(a), i == 3 ? 0.42f : 0.27f);
        }
        if ((e & BADGE) != 0) {
            if (k.age > 7) light(k.trim, 1);
            else paint(k.trim);
            c.drawCircle(-1.3f * w, t + 1.9f, 0.42f, p);
        }
    }

    private static void cloak(Look k, float swing, float time) {
        float w = k.wide, s = 0.5f * (float) Math.sin(time * 1.4f + k.beat) - 1.2f * Math.abs(swing);
        blob(shade(shade(k.legs)), -2.7f * w, -13.8f, 2.7f * w, -13.8f, 3.4f * w, -6, 2.8f * w + s, -1.9f, -1 + s, -1.5f, -4.4f * w + s, -2.2f, -3.7f * w, -7);
        blob(shade(k.legs), -2.7f * w, -13.6f, -0.4f, -13, -1.4f + s, -2.2f, -4.1f * w + s, -2.5f, -3.5f * w, -7);
    }

    private static void shell(Look k) {
        float w = k.wide;
        c.save();
        c.translate(-1.3f, 0);
        blob(shade(k.mark), -4.3f * w, -10.6f, -3.3f * w, -13.9f, 0, -14.9f, 3.3f * w, -13.7f, 3.9f * w, -10.4f, 2.8f * w, -7, 0, -6, -3.3f * w, -7.1f);
        blob(k.mark, -4 * w, -10.6f, -3 * w, -13.5f, 0, -14.4f, 2.7f * w, -13.3f, 3.1f * w, -10.4f, 2.2f * w, -7.4f, 0, -6.6f, -3 * w, -7.5f);
        if (!plain) for (int i = 0; i < 3; i++) disc(mix(k.mark, k.belly, 0.45f), -3.1f * w + (i == 1 ? -0.3f : 0.2f), -12.5f + 2 * i, 0.7f);
        c.restore();
    }

    // ---------------------------------------------------------------- tails

    private static final float[] sx = new float[14], sy = new float[14], edge = new float[56];

    private static void tail(Look k, float time, float walk) {
        float sway = (float) Math.sin(time * (1.5f + walk) + k.beat);
        if (k.kind == ASTRO) { LynxArt.tail(k, time, walk); return; }
        if (k.kind == AVIAN) { BirdArt.tail(k, sway, walk); return; }
        if (k.kind == ANIMAL) {
            switch (k.sub) {
                case CAT -> catTail(k, sway);
                case SNOW -> snowTail(k, sway);
                case LION -> { int n = spine(k, -1.2f, -8, 200, 0.95f, 9 + 2 * sway, 10, 0.5f, 0.4f, k.skin, 0); oval(k.mark, sx[n], sy[n], 1.1f, 1.2f); }
                case MOUSE -> spine(k, -1.2f, -7.8f, 195, 0.95f, 8 + 4 * sway, 12, 0.45f, 0.16f, 0xE0A8A4, 0);
                case FOX, WOLF, RACCOON, PANDA, FENNEC -> brush(k, sway);
                case DOG -> spine(k, -1.5f, -7.8f, 190, 0.72f, 12 + 6 * sway, 9, 0.9f, 0.45f, k.skin, 0);
                case HAMSTER -> limb(PAW, -2.1f * k.wide, -7.7f, 0.42f, -2.75f * k.wide, -7.9f + 0.2f * sway, 0.3f);
                case RABBIT, BEAR, GOAT, DEER -> { disc(k.sub == RABBIT || k.sub == DEER ? shade(k.belly) : shade(k.skin), -2.6f * k.wide, -8, k.sub == RABBIT ? 1.35f : 1); disc(k.sub == RABBIT || k.sub == DEER ? k.belly : k.skin, -2.8f * k.wide, -8.2f, k.sub == RABBIT ? 1.1f : 0.8f); }
                default -> { }
            }
            return;
        }
        if (k.kind == REPTILE) {
            if (k.sub == FROG) return;
            if (k.sub == TURTLE) { poly(shade(k.skin), -2.4f, -8, -5.2f, -5.8f + 0.3f * sway, -2, -6.4f); return; }
            boolean holds = k.tailItem != 0 && !k.child;
            int n;
            if (k.sub == CROC) n = spine(k, -0.6f, -7.6f, 158, 1.02f, 6 + 1.5f * sway, 10, 2, 0.3f, k.skin, k.mark);
            else if (holds) n = spine(k, -0.6f, -7.8f, 166, 0.98f, 9.5f + 1.2f * sway, 12, 1.5f, 0.42f, k.skin, k.pattern < 2 ? k.mark : 0); // round and up, to grip
            else n = spine(k, -0.6f, -7.8f, 158, 1.05f, k.sub == CHAMELEON ? 34 + 2 * sway : 10 + 3 * sway, k.sub == CHAMELEON ? 13 : 12, 1.55f, 0.24f, k.skin, k.pattern < 2 ? k.mark : 0);
            if (holds) {
                carried(k, k.tailItem, sx[n] + (k.tailItem == LANTERN || k.tailItem == BASKET ? 0 : 0.1f), sy[n] - (k.tailItem == LANTERN ? 0 : 0.5f), time);
                arc(k.skin, sx[n], sy[n], 0.85f, 0.55f, 0.55f, 150, 250); // the tip goes round it
            }
            return;
        }
        if (k.kind == INSECT) { // the plump end of a moth, the slender one of a butterfly
            if (k.alu) { // its stripes are lit from inside
                float night = dark;
                dark *= 0.25f;
                int n = spine(k, -1.2f, -8.4f, 142, 0.7f, -3 + 2 * sway, 8, 2.35f, 0.9f, WINE, mix(WINE, PINK, 0.72f));
                for (int i = 2; i < n && !plain; i += 2) glow(PINK, sx[i], sy[i], 2.2f, 0.12f + 0.2f * night);
                dark = night;
            } else if (k.sub == 1) spine(k, -1.1f, -8.4f, 130, 0.72f, 2 + 1.5f * sway, 8, 1.8f, 0.25f, k.skin, mix(k.skin, k.belly, 0.25f));
            else             spine(k, -1.2f, -8.4f, 142, 0.7f, -3 + 2 * sway, 8, 2.25f, 0.8f, k.skin, mix(k.skin, k.belly, 0.75f));
            return;
        }
        if (k.kind == AQUATIC) {
            int n = spine(k, -0.4f, -8, 160, 1, 6 + 4 * sway, 9, 1.9f * (0.5f + 0.5f * k.wide), 0.62f, k.skin, 0);
            float a = (float) Math.toDegrees(Math.atan2(sy[n] - sy[n - 1], sx[n] - sx[n - 1]));
            c.save();
            c.translate(sx[n], sy[n]);
            c.rotate(a);
            if (k.sub >= SEAL) { // a whale's flukes, lying flat
                blob(shade(k.skin), -0.4f, 0, 0.6f, -0.8f, 2.6f, -2.5f, 2.9f, -2.3f, 2.1f, 0, 2.7f, 1.7f, 2.4f, 1.9f, 0.6f, 0.7f);
                blob(k.skin, -0.4f, -0.1f, 0.6f, -0.8f, 2.4f, -2.3f, 1.7f, -0.2f, 0.5f, 0.2f);
            } else { // a fish's fin, standing up
                poly(shade(k.mark), -0.3f, -0.4f, 3.4f, -3, 2.3f, 0, 3.2f, 2.6f, -0.3f, 0.5f);
                poly(k.mark, -0.3f, -0.4f, 3.2f, -2.7f, 2.2f, 0);
                if (fine) for (int i = -2; i <= 2; i++) line(mix(k.mark, WHITE, 0.4f), 0.4f, 0.12f * i, 2.4f, i * 0.85f, 0.12f);
            }
            c.restore();
        }
    }

    /** a tail that bends a little more at each step; returns its last point's number. Angles: 0 to +x, 90 down */
    private static int spine(Look k, float x, float y, float a, float step, float bend, int n, float r0, float r1, int rgb, int bands) {
        sx[0] = x;
        sy[0] = y;
        for (int i = 1; i <= n; i++) {
            sx[i] = sx[i - 1] + step * cos(a);
            sy[i] = Math.min(sy[i - 1] + step * sin(a), -0.2f - r1);
            a += bend * (0.4f + 1.2f * i / n);
        }
        strip(shade(rgb), n, r0, r1, 0);
        if (!plain) strip(rgb, n, r0 * 0.74f, r1 * 0.74f, 0.2f);
        if (bands != 0 && !plain) for (int i = 2; i < n; i += 2) {
            float r = (r0 + (r1 - r0) * i / n) * 0.82f;
            float dx = sx[i + 1] - sx[i - 1], dy = sy[i + 1] - sy[i - 1], l = Math.max(0.01f, (float) Math.sqrt(dx * dx + dy * dy));
            line(bands, sx[i] - dy / l * r, sy[i] + dx / l * r, sx[i] + dy / l * r, sy[i] - dx / l * r, 0.42f);
        }
        return n;
    }

    private static void strip(int rgb, int n, float r0, float r1, float up) {
        for (int i = 0; i <= n; i++) {
            int a = Math.max(0, i - 1), b = Math.min(n, i + 1);
            float dx = sx[b] - sx[a], dy = sy[b] - sy[a], l = Math.max(0.01f, (float) Math.sqrt(dx * dx + dy * dy)), r = r0 + (r1 - r0) * i / n;
            edge[2 * i] = sx[i] - dy / l * r;
            edge[2 * i + 1] = sy[i] + dx / l * r - up * r;
            int j = 2 * (2 * n + 1 - i);
            edge[j] = sx[i] + dy / l * r;
            edge[j + 1] = sy[i] - dx / l * r - up * r;
        }
        paint(rgb);
        path.reset();
        path.moveTo(edge[0], edge[1]);
        for (int i = 1; i < 2 * n + 2; i++) path.lineTo(edge[2 * i], edge[2 * i + 1]);
        path.close();
        c.drawPath(path, p);
        c.drawCircle(sx[n], sy[n] - up * r1, r1, p);
    }

    /** a bushy tail: a fox's with a pale tip, a raccoon's with rings */
    private static void brush(Look k, float sway) {
        c.save();
        c.translate(-1.4f, -8);
        c.rotate(-14 + 6 * sway);
        blob(shade(k.skin), 0.6f, -0.4f, -2, -1.5f, -5, -1.8f, -7.4f, -4.4f, -7.2f, -0.6f, -5, 1.8f, -2, 1.4f, 0.4f, 0.7f);
        blob(k.skin, 0.4f, -0.4f, -2, -1.4f, -5, -1.7f, -7.3f, -4.2f, -6.6f, -1.2f, -4.6f, 0.7f, -2, 0.6f);
        if (k.sub == RACCOON || k.sub == PANDA) {
            for (int i = 0; i < 3; i++) poly(k.mark, -1.9f - 1.6f * i, -1.35f - 0.1f * i, -2.7f - 1.6f * i, -1.5f - 0.1f * i, -2.5f - 1.6f * i, 1.5f - 0.25f * i * i * 0.4f, -1.7f - 1.6f * i, 1.3f + 0.05f * i);
        } else if (k.sub == FENNEC) {
            blob(k.mark, -6.1f, -2.4f, -7.4f, -4.4f, -7.3f, -1.2f, -6.5f, 0.1f, -6.3f, -1.1f);
            if (!plain) oval(mix(k.skin, k.mark, 0.6f), -2.3f, -0.9f, 0.75f, 0.42f); // the dark patch near its root
        } else blob(k.sub == FOX ? k.belly : k.mark, -5.6f, -2, -7.4f, -4.4f, -7.2f, -0.6f, -5.8f, 1.2f, -5.9f, -0.4f);
        c.restore();
    }

    // ---------------------------------------------------------------- heads

    private static void head(Look k, float time) {
        switch (k.kind) {
            case HUMAN -> human(k, time);
            case ANIMAL -> animal(k, time);
            case REPTILE -> reptile(k, time);
            case INSECT -> MothArt.head(k, time);
            case ASTRO -> LynxArt.head(k, time);
            case AVIAN -> BirdArt.head(k, time);
            default -> aquatic(k, time);
        }
    }

    private static boolean blinks(Look k, float time) { return ((time + k.beat * 3) % 4.3f) < 0.13f; }

    /** two eyes; at small sizes only their dark */
    private static void eyes(Look k, float x0, float x1, float y, float r, float time, boolean whites) {
        if (blinks(k, time)) {
            for (int i = 0; i < 2; i++) line(shade(shade(cat(k) && k.coat == VAN ? k.mark : k.skin)), (i == 0 ? x0 : x1) - r, y, (i == 0 ? x0 : x1) + r, y, 0.22f);
            return;
        }
        for (int i = 0; i < 2; i++) {
            float x = i == 0 ? x0 : x1, w = i == 0 ? 1 : 0.86f;
            if (!fine) { disc(INK, x, y, r * 0.85f); continue; }
            if (whites) {
                oval(0xF8F8F6, x, y, r * 1.05f * w, r * 0.95f);
                disc(k.eye, x + 0.12f, y + 0.02f, r * 0.8f);
                disc(INK, x + 0.14f, y + 0.02f, r * 0.46f);
                arc(shade(shade(k.skin)), x, y, r * 1.1f * w, r, 0.2f, 190, 160);
            } else {
                oval(INK, x, y, r * 1.08f * w, r * 1.1f);
                disc(k.eye, x + 0.06f, y + 0.05f, r * 0.82f);
                disc(INK, x + 0.1f, y + 0.02f, r * 0.5f);
            }
            light(0xFFFFFF, 0.95f);
            c.drawCircle(x - 0.08f, y - r * 0.36f, r * 0.26f, p);
        }
    }

    private static void hairBehind(Look k) {
        int hair = k.hair, low = shade(hair);
        switch (k.style) {
            case 1 -> blob(low, -2.8f, -1.5f, 0, -3, 2.5f, -1, 2.3f, 3, 1.6f, 5.4f, -2.6f, 5.6f, -3.1f, 2);
            case 3 -> blob(low, -1.8f, -2.2f, -3.6f, -2.3f, -4.7f, 0.2f, -4.2f, 3.4f, -3.4f, 4.4f, -3.2f, 1.2f, -2, -0.2f);
            case 4 -> { disc(low, 0, -0.7f, 4); disc(hair, -0.4f, -1, 3.6f); }
            case 7 -> { for (int i = 0; i < 5; i++) oval(i % 2 == 0 ? hair : low, -2.8f - 0.1f * i, 1.2f + 1.15f * i, 0.8f - 0.06f * i, 0.8f); disc(k.trim, -3.3f, 6.7f, 0.5f); }
            case 8 -> blob(low, -3, -1.2f, 0, -3.2f, 2.7f, -1, 2.7f, 1.8f, 1.6f, 2.5f, -2.6f, 2.6f, -3.2f, 1.4f);
            case 11 -> blob(low, -2.8f, -1.6f, 0, -3, 2.6f, -1, 3, 1.6f, 2.2f, 3.2f, 2.6f, 4.8f, 0, 4.4f, -2.8f, 5, -2.8f, 3.2f, -3.6f, 1.6f);
            default -> { }
        }
    }

    private static void human(Look k, float time) {
        int hair = k.hair, low = shade(hair);
        if (k.child) k = calm(k);
        // ears
        if (k.ears == 1) poly(shade(k.skin), -1.6f, -0.5f, -4, -1.9f, -2, 1.1f);
        else if (k.ears == 2) poly(shade(k.skin), -1.8f, -0.3f, -3.4f, -0.6f, -2.1f, 1.2f);
        else oval(shade(k.skin), -2.25f, 0.35f, 0.65f, 0.85f);
        blob(shade(k.skin), -2.4f, -0.8f, -1.2f, -2.7f, 1, -2.7f, 2.4f, -1, 2.35f, 0.8f, 1.5f, 2.4f, 0.5f, 2.9f, -1.1f, 2.3f, -2.2f, 0.9f);
        blob(k.skin, -2.3f, -0.8f, -1.2f, -2.6f, 0.9f, -2.6f, 2.1f, -1, 2, 0.8f, 1.2f, 2.2f, 0.3f, 2.55f, -1.1f, 2.05f, -2.1f, 0.8f);
        if (fine) switch (k.pattern) { // a people's markings
            case 1 -> { for (int i = 0; i < 3; i++) disc(k.mark, 0.75f, -1.9f + 0.42f * i, 0.18f); }
            case 2 -> { line(k.mark, -1.5f, 0.9f, -0.5f, 1.2f, 0.24f); line(k.mark, -1.45f, 1.4f, -0.6f, 1.6f, 0.24f); }
            case 3 -> { for (int i = 0; i < 5; i++) disc(k.mark, -1.2f + 0.36f * i - (i > 2 ? -0.7f : 0), 0.95f + 0.22f * (i % 2), 0.13f); }
            case 4 -> poly(k.mark, 0.4f, -2.5f, 1.1f, -2.5f, 0.75f, -0.9f);
            default -> { }
        }
        eyes(k, -0.35f, 1.4f, 0.05f, 0.52f, time, true);
        if (fine) {
            int brow = k.style == 6 ? shade(shade(k.skin)) : low;
            line(brow, -0.95f, -0.85f, 0.2f, -1, 0.26f);
            line(brow, 0.95f, -1, 1.9f, -0.85f, 0.26f);
            line(shade(k.skin), 0.75f, 0.2f, 1, 0.85f, 0.24f);
            arc(mix(k.belly, 0x6A2030, 0.35f), 0.65f, 1.3f, 0.65f, 0.45f, 0.24f, 20, 140);
        }
        if (k.beard == 1) blob(hair, -2.1f, 0.6f, -1.2f, 1.3f, 0.7f, 1.2f, 1.9f, 0.8f, 1.7f, 2.5f, 0.5f, 3.6f, -1.2f, 2.8f);
        else if (k.beard == 2) blob(hair, -0.5f, 2, 0.6f, 1.75f, 1.5f, 1.9f, 1.1f, 3, 0.7f, 4.1f, 0, 3);
        if (k.beard == 1 && fine) arc(0x7A2C34, 0.65f, 1.6f, 0.6f, 0.4f, 0.32f, 20, 140);
        if (k.beard == 3 || k.beard == 1) { line(hair, -0.4f, 1.35f, 0.7f, 1.05f, 0.42f); line(hair, 0.7f, 1.05f, 1.8f, 1.35f, 0.42f); }
        switch (k.style) { // and what lies in front
            case 0 -> cap(hair, -0.6f);
            case 1, 11 -> { cap(hair, 0); blob(hair, -2.7f, -1, -2, -1.2f, -1.9f, 1, -2.3f, 3, -3, 2.6f, -3, 1); }
            case 2 -> { disc(low, -1.2f, -3.5f, 1.35f); disc(hair, -1.4f, -3.7f, 1.05f); cap(hair, -0.4f); }
            case 3, 7 -> { cap(hair, -0.3f); if (k.style == 3) disc(k.trim, -2.1f, -1.9f, 0.55f); }
            case 4 -> { for (int i = 0; i < 6; i++) disc(i % 2 == 0 ? hair : bright(hair), -2.6f + i, -2.2f - (float) Math.sin(i * 0.63f) * 0.9f, 0.95f); }
            case 5 -> { for (int i = 0; i < 5; i++) poly(i % 2 == 0 ? hair : bright(hair), -2.4f + 0.75f * i, -1.7f - 0.35f * i + (i > 3 ? 0.5f : 0), -3.2f + 1.1f * i, -4.6f - 0.3f * (2 - Math.abs(i - 2)), -1.1f + 0.75f * i, -2.4f); }
            case 8 -> { cap(hair, 0); blob(hair, -2.9f, -1.2f, -1.7f, -1.4f, -1.6f, 1, -1.9f, 2.3f, -3, 2, -3.1f, 0.4f); blob(hair, -1.6f, -2.4f, 1.6f, -2.6f, 2.4f, -1.1f, 1, -1.2f, -0.8f, -0.9f); }
            case 9 -> { cap(hair, -0.3f); poly(hair, -2.6f, -0.6f, -4, -2.4f, -2.2f, -2.2f, -2.8f, -4.2f, -0.9f, -2.9f, -0.4f, -4.7f, 0.7f, -2.9f, 2, -3.9f, 2.4f, -1.5f); }
            case 10 -> { blob(hair, -1.8f, -2, -0.6f, -3.2f, 1, -3.1f, 1.7f, -2, 0, -2.2f); limb(hair, -0.6f, -3, 0.5f, -1.1f, -4.6f, 0.75f); disc(k.trim, -0.7f, -3.3f, 0.5f); }
            default -> { }
        }
        if (fine && k.style != 6 && k.style != 5 && k.style != 4 && k.style != 10) arc(bright(hair), -0.4f, -0.8f, 1.7f, 1.7f, 0.32f, 215, 50);
        hat(k);
    }

    /** the young of a people have no beards or hats */
    private static Look calm(Look k) {
        k.beard = 0;
        k.hat = 0;
        return k;
    }

    private static void cap(int hair, float side) {
        blob(hair, -2.55f, 0.7f + side, -2.85f, -1.2f, -1.6f, -2.95f, 0.6f, -3.25f, 2.3f, -2.1f, 2.45f, -0.9f, 1.7f, -1.65f, 0.1f, -1.8f, -1.2f, -1.1f, -1.8f, 0.2f + side);
    }

    private static void hat(Look k) {
        if (k.hat == 0 || own(ModPeople.HAT)) return;
        if (k.hat == 1 || k.kind != HUMAN) { // a headband
            line(k.trim, -2.7f, -1.2f, 2.4f, -1.45f, 0.62f);
            if (k.age < 2) { if (fine) for (int i = 0; i < 4; i++) disc(i % 2 == 0 ? 0xEDE2C8 : 0xB4583C, -1.5f + 1.05f * i, -1.3f, 0.27f); }
            else if (fine) disc(GOLD, 0.7f, -1.4f, 0.4f);
        } else if (k.hat < 4 ? k.age > 6 : k.hat == 4) { // a cap. 4 to 6: a cap, straw or a hood in any age, as mods ask for
            blob(k.trim, -2.8f, -1.1f, -2.4f, -3, 0, -3.7f, 2.1f, -2.8f, 2.4f, -1.4f);
            poly(shade(k.trim), 1.2f, -1.9f, 4.4f, -1.2f, 4.2f, -0.8f, 1.2f, -1.1f);
        } else if (k.hat == 2 || k.hat == 5) { // straw
            oval(0xB08C48, 0, -1.7f, 4.4f, 0.8f);
            oval(0xE0C070, -0.2f, -1.9f, 4.1f, 0.65f);
            blob(0xE0C070, -2.1f, -1.9f, -1.5f, -4, 1.5f, -4, 2, -1.9f);
            line(k.trim, -2, -2.3f, 1.95f, -2.3f, 0.5f);
        } else { // a hood
            blob(k.top, -3, 2.4f, -3.3f, -1, -1.6f, -3.6f, 0.8f, -3.7f, 2.6f, -2, 1.8f, -1.8f, 0, -2.2f, -1.7f, -0.8f, -1.9f, 1.2f, -1.2f, 2.9f);
        }
    }

    private static void ear(int rgb, int in, float x, float y, float turn, float h, float w, float point) {
        c.save();
        c.translate(x, y);
        c.rotate(turn);
        if (point > 0.5f) {
            poly(rgb, -w, 0.4f, -w * 0.45f, -h * 0.72f, 0, -h, w * 0.6f, -h * 0.62f, w, 0.4f);
            if (!plain) poly(in, -w * 0.5f, 0.2f, -w * 0.2f, -h * 0.6f, 0, -h * 0.8f, w * 0.35f, -h * 0.5f, w * 0.55f, 0.2f);
        } else {
            blob(rgb, -w * 0.6f, 0.5f, -w, -h * 0.5f, 0, -h, w, -h * 0.5f, w * 0.6f, 0.5f);
            if (!plain) blob(in, -w * 0.35f, 0.2f, -w * 0.58f, -h * 0.48f, 0, -h * 0.8f, w * 0.58f, -h * 0.48f, w * 0.35f, 0.2f);
        }
        c.restore();
    }

    // cats

    private static final int SOOT = 0x342C30;

    private static int catPaw(Look k) {
        return switch (k.coat) {
            case TUXEDO, GINGER -> k.belly;
            case SEALPOINT, FLAME, SMOKE -> k.mark;
            default -> k.skin;
        };
    }

    private static int catArm(Look k, boolean far) {
        return switch (k.coat) {
            case SEALPOINT, FLAME -> mix(k.skin, k.mark, 0.55f);
            case C_CALICO, COW -> far ? k.mark : k.skin;
            case TORTIE -> far ? mix(k.skin, k.mark, 0.6f) : k.skin;
            default -> k.skin;
        };
    }

    /** a tabby's stripes, or spots, across an arm or a leg */
    private static void bars(Look k, float x0, float y0, float x1, float y1, float r, boolean far) {
        if (!striped(k) && k.coat != C_SPOTTED && k.coat != TORTIE && k.coat != BALD) return;
        int ink = far ? shade(k.mark) : k.mark;
        float dx = x1 - x0, dy = y1 - y0, l = Math.max(0.01f, (float) Math.sqrt(dx * dx + dy * dy)), nx = -dy / l * r * 0.85f, ny = dx / l * r * 0.85f;
        for (int i = 0; i < 3; i++) {
            float t = 0.2f + 0.28f * i, x = x0 + dx * t, y = y0 + dy * t;
            if (k.coat == C_SPOTTED || k.coat == TORTIE) disc(ink, x + nx * (i % 2 == 0 ? 0.4f : -0.45f), y, k.coat == TORTIE ? 0.36f : 0.27f);
            else line(ink, x + nx, y + ny, x - nx * 0.3f, y - ny * 0.3f + 0.12f, k.coat == BALD ? 0.13f : 0.34f);
        }
    }

    private static void catBack(Look k, float w, float t) {
        if (plain) return;
        if (k.molly) { // a patch on the shoulders, a white band, then her saddle down both flanks
            blob(k.mark, -2.6f * w, t + 0.8f, -1.6f * w, t + 0.1f, -0.95f * w, t + 0.2f, -1.15f * w, t + 1.4f, -2.3f * w, t + 2.3f);
            blob(k.mark, 2.6f * w, t + 0.8f, 1.8f * w, t + 0.1f, 1.45f * w, t + 0.3f, 1.6f * w, t + 1.4f, 2.4f * w, t + 2);
            blob(k.mark, -2.4f * w, t + 3.4f, -1.5f * w, t + 2.7f, -0.95f * w, t + 3.7f, -1.15f * w, t + 5.4f, -1.5f * w, t + 6.6f, -2.4f * w, t + 6.4f);
            blob(k.mark, 2.4f * w, t + 3, 1.75f * w, t + 3.1f, 1.6f * w, t + 4.8f, 1.8f * w, t + 6.4f, 2.4f * w, t + 6.2f);
            return;
        }
        if (striped(k)) for (int i = 0; i < 4; i++) for (int v = -1; v <= 1; v += 2) poly(k.mark, v * 2.6f * w, t + 1.3f + 1.3f * i, v * 1.1f * w, t + 1.75f + 1.3f * i, v * 2.4f * w, t + 1.85f + 1.3f * i);
        switch (k.coat) {
            case C_SPOTTED -> { for (int i = 0; i < 8; i++) disc(k.mark, (i % 2 == 0 ? -1 : 1) * (i % 4 < 2 ? 1.5f : 2.05f) * w, t + 1.2f + 0.8f * i * 0.95f, 0.3f); }
            case COW -> { blob(k.mark, -2.5f * w, t + 1.4f, -1.2f * w, t + 1.2f, -1.2f * w, t + 3.4f, -2.2f * w, t + 3.6f); blob(k.mark, 1.6f * w, t + 3.6f, 2.2f * w, t + 3.6f, 2.1f * w, t + 5.8f, 1.5f * w, t + 5.4f); }
            case C_CALICO -> { blob(k.mark, -2.5f * w, t + 1.2f, -1.2f * w, t + 1, -1.2f * w, t + 3.2f, -2.2f * w, t + 3.4f); blob(SOOT, -2 * w, t + 4, -1.1f * w, t + 4.2f, -1.2f * w, t + 6, -2.1f * w, t + 5.8f); }
            case TORTIE -> { for (int i = 0; i < 6; i++) oval(i % 3 == 2 ? 0xE0A868 : k.mark, (i % 2 == 0 ? -1.65f : 1.9f) * w, t + 1.3f + 0.95f * i, 0.5f, 0.36f); }
            case BALD -> { for (int i = 0; i < 3; i++) for (int v = -1; v <= 1; v += 2) line(k.mark, v * 2.1f * w, t + 1.6f + 1.4f * i, v * 1.3f * w, t + 1.9f + 1.4f * i, 0.14f); }
            case VAN -> {
                if (!k.oli) { // spots down both sides, each its own size
                    for (int i = 0; i < 6; i++) {
                        if (part(k, 20 + i) > 0.42f) continue;
                        float x = (i % 2 == 0 ? -1.65f : 1.95f) * w, y = t + 1.6f + 2.1f * (i / 2) + 0.7f * part(k, 30 + i), r = 0.55f + 0.5f * part(k, 40 + i);
                        blob(i % 3 == 1 ? k.hair : k.mark, x - 0.8f * r, y - 0.5f * r, x, y - 1.2f * r, x + 0.8f * r, y - 0.6f * r, x + 0.75f * r, y + 0.7f * r, x - 0.1f, y + 1.1f * r, x - 0.85f * r, y + 0.6f * r);
                    }
                    break;
                }
                blob(k.mark, -2.6f * w, t + 0.8f, -1.3f * w, t + 0.05f, 1.6f * w, t + 0.05f, 2.6f * w, t + 0.9f, 2.2f * w, t + 2.5f, 1.2f * w, t + 1.7f, -0.8f * w, t + 1.9f, -2.2f * w, t + 2.6f);
                blob(k.mark, -2.15f * w, t + 3.7f, -1 * w, t + 3.5f, -0.8f * w, t + 5.4f, -1.5f * w, t + 6.1f, -2.2f * w, t + 5.4f);
            }
            default -> { }
        }
    }

    /** Molly's: a cat's tail whose tip begins to curl, as a pig's would */
    private static void curlyTail(Look k, float sway) {
        int n = spine(k, -1.4f, -7.6f, 180, 0.84f, 8.5f + 2 * sway, 9, 0.72f, 0.62f, k.mark, 0), steps = 15;
        float a0 = (float) Math.toDegrees(Math.atan2(sy[n] - sy[n - 1], sx[n] - sx[n - 1]));
        for (int pass = 0; pass < (plain ? 1 : 2); pass++) {
            float x = sx[n], y = sy[n], a = a0;
            for (int i = 0; i <= steps; i++) {
                float r = 0.62f - 0.2f * i / steps;
                disc(pass == 0 ? shade(k.mark) : k.mark, x, y - (pass == 0 ? 0 : 0.2f * r), pass == 0 ? r : 0.74f * r);
                a += 5 + 13f * i / steps; // tighter towards the tip
                x += 0.27f * cos(a);
                y += 0.27f * sin(a);
            }
        }
    }

    private static void catTail(Look k, float sway) {
        if (k.molly) { curlyTail(k, sway); return; }
        boolean plume = k.style == LONGHAIR;
        int fur = k.coat == SEALPOINT || k.coat == FLAME || k.coat == COW ? k.mark : k.coat == C_CALICO ? SOOT : k.coat == VAN ? k.oli ? mix(k.skin, k.mark, 0.22f) : vanTail(k) == 3 ? k.skin : k.mark : k.skin;
        float r0 = plume ? 0.95f : k.coat == BALD ? 0.42f : 0.62f, r1 = plume ? 1.25f : k.coat == BALD ? 0.2f : 0.5f;
        int n = spine(k, -1.4f, -7.6f, 172, 0.82f, 11 + 2 * sway, 11, r0, r1, fur, striped(k) || k.coat == C_SPOTTED ? k.mark : van(k) && vanTail(k) == 1 ? mix(k.mark, k.mark == VANS[3] ? WHITE : INK, 0.3f) : 0);
        int tail = van(k) ? vanTail(k) : 0; // 0 plain, 1 ringed, 2 white tip, 3 white at its root, 4 two-colored
        for (int i = 0; i <= n && tail > 1; i++) if (tail == 2 ? i >= n - 2 : tail == 3 ? i >= 5 : i > n / 2) disc(tail == 2 ? k.belly : tail == 3 ? k.mark : k.hair == k.mark ? mix(k.mark, k.belly, 0.45f) : k.hair, sx[i], sy[i], r0 + (r1 - r0) * i / n);
        if (k.coat == TUXEDO || k.coat == GINGER) for (int i = plume ? n - 1 : n; i <= n; i++) disc(k.belly, sx[i], sy[i], r1);
        if (plume && !plain) for (int i = 4; i <= n; i++) { // its long hairs
            float dx = sx[i] - sx[i - 1], dy = sy[i] - sy[i - 1], l = Math.max(0.01f, (float) Math.sqrt(dx * dx + dy * dy)), r = r0 + (r1 - r0) * i / n, v = i % 2 == 0 ? 1 : -1;
            int tuft = i >= n - 1 && (k.coat == TUXEDO || k.coat == GINGER) ? k.belly : fur;
            if (tail == 2 && i >= n - 2) tuft = k.belly;
            if (tail == 3 && i >= 5) tuft = k.mark;
            if (tail == 4 && i > n / 2) tuft = k.hair == k.mark ? mix(k.mark, k.belly, 0.45f) : k.hair;
            poly(v > 0 ? tuft : shade(tuft), sx[i - 1] - dy / l * r * 0.7f * v, sy[i - 1] + dx / l * r * 0.7f * v, sx[i] - dy / l * r * 1.2f * v + dx * 1.1f, sy[i] + dx / l * r * 1.2f * v + dy * 1.1f, sx[i] - dy / l * r * 0.3f * v + dx, sy[i] + dx / l * r * 0.3f * v + dy);
        }
        if (k.coat == TORTIE && !plain) for (int i = 3; i < n; i += 3) disc(k.mark, sx[i], sy[i], 0.42f);
    }

    /** slits by day, wide by night */
    private static void slits(Look k, float x0, float x1, float y, float r, float time) {
        if (blinks(k, time)) {
            if (fine && k.sub == CAT && (k.coat == VAN || k.molly)) for (int i = 0; i < 2; i++) arc(shade(shade(k.mark)), i == 0 ? x0 : x1, y - 0.1f, r, r * 0.55f, 0.2f, 15, 150);
            else eyes(k, x0, x1, y, r, time, false);
            return;
        }
        for (int i = 0; i < 2; i++) {
            float x = i == 0 ? x0 : x1, w = i == 0 ? 1 : 0.88f;
            int iris = i == 0 ? k.eye : k.eye2;
            if (plain) { disc(INK, x, y, r * 0.85f); continue; }
            if (!fine) { disc(INK, x, y, r * 1.02f); disc(iris, x, y, r * 0.86f); oval(INK, x, y, r * 0.26f, r * 0.8f); continue; }
            if (dark > 0) glow(iris, x, y, r * 2.4f, 0.3f * dark); // they shine by night
            paint(mix(INK, k.mark, 0.25f)); // a thin rim, drawn out at its corners
            curve(x - r * 1.16f * w, y + r * 0.02f, x - r * 0.55f * w, y - r * 0.98f, x + r * 0.55f * w, y - r * 1, x + r * 1.2f * w, y - r * 0.24f, x + r * 0.62f * w, y + r * 0.94f, x - r * 0.6f * w, y + r * 0.94f);
            // the iris keeps its own light in the dark
            p.setColor(at(mix(shade(iris), 0x080C1C, 0.3f * dark), 1));
            curve(x - r * 0.98f * w, y + r * 0.04f, x - r * 0.5f * w, y - r * 0.82f, x + r * 0.5f * w, y - r * 0.84f, x + r * 1 * w, y - r * 0.14f, x + r * 0.55f * w, y + r * 0.82f, x - r * 0.54f * w, y + r * 0.82f);
            p.setColor(at(iris, 1));
            rect.set(x - r * 0.88f * w, y - r * 0.56f, x + r * 0.9f * w, y + r * 0.8f);
            c.drawOval(rect, p);
            p.setColor(at(bright(iris), 1));
            rect.set(x - r * 0.52f * w, y + r * 0.22f, x + r * 0.52f * w, y + r * 0.74f);
            c.drawOval(rect, p);
            oval(INK, x + 0.04f, y, r * (0.2f + 0.24f * dark), r * 0.8f);
            light(0xFFFFFF, 0.95f);
            c.drawCircle(x - r * 0.36f, y - r * 0.38f, r * 0.24f, p);
        }
    }

    private static void catHead(Look k, float time) {
        int s = k.coat;
        boolean folds = false, point = s == SEALPOINT || s == FLAME, bald = s == BALD, hairy = k.style == LONGHAIR && !plain;
        int skin = k.skin, low = shade(skin), in = bald ? mix(k.belly, 0xE08A88, 0.5f) : mix(k.belly, 0xD89A94, s == C_BLACK || s == SMOKE ? 0.3f : 0.65f);
        int earA = k.molly || point || s == C_CALICO || s == TORTIE || s == COW || s == VAN && nearEar(k) ? k.mark : skin, earB = s == VAN ? farEar(k) ? k.hair : skin : k.molly || point || s == COW ? k.mark : s == C_CALICO ? SOOT : skin;
        float flick = ((time * 0.4f + k.beat) % 1f) < 0.06f ? 9 : 0, big = bald ? 1.3f : 1;
        if (hairy) { // a ruff
            int ruff = s == SMOKE || s == TUXEDO || s == GINGER || s == VAN ? k.belly : mix(skin, k.belly, 0.55f);
            for (int i = 0; i < 9; i++) {
                float a = 196 - 27 * i;
                if (s == VAN) blob(i % 2 == 0 ? ruff : mix(ruff, shade(ruff), 0.6f), 2 * cos(a - 21), 0.5f + 1.7f * sin(a - 21), 3.7f * cos(a), 0.9f + 3.1f * sin(a), 2 * cos(a + 21), 0.5f + 1.7f * sin(a + 21));
                else poly(i % 2 == 0 ? ruff : shade(ruff), 2.2f * cos(a - 17), 0.5f + 1.8f * sin(a - 17), 3.9f * cos(a + 4), 0.9f + 3.3f * sin(a + 4), 2.2f * cos(a + 17), 0.5f + 1.8f * sin(a + 17));
            }
        }
        if (k.style == FOLDED) {
            blob(earA, -2.55f, -0.7f, -2.35f, -2, -1.5f, -2.55f, -0.4f, -2.2f, -1.2f, -1.2f);
            blob(shade(earB), 0.7f, -2.25f, 1.6f, -2.55f, 2.35f, -2, 2.4f, -0.8f, 1.4f, -1.3f);
            folds = true;
        } else {
            ear(earA, in, -1.6f, -1.6f, -20 - flick, 3.1f * big, 1.25f * big, 1);
            ear(shade(earB), in, 1.4f, -1.7f, 18, 2.9f * big, 1.15f * big, 1);
            if (k.style == TUFTED && !plain) for (int v = -1; v <= 1; v += 2) { // a lynx's tips
                float x = v < 0 ? -2.65f : 2.3f, y = v < 0 ? -4.45f : -4.4f;
                poly(mix(k.mark, INK, 0.3f), x - 0.35f, y + 0.75f, x + v * 0.45f, y - 1.2f, x + 0.35f, y + 0.75f);
            }
        }
        blob(low, -2.7f, -0.4f, -1.6f, -2.35f, 1.1f, -2.4f, 2.5f, -0.7f, 2.4f, 1, 1.2f, 2.3f, -1.2f, 2.2f, -2.8f, 1.1f);
        blob(skin, -2.65f, -0.4f, -1.6f, -2.3f, 1, -2.35f, 2.2f, -0.7f, 2, 0.9f, 0.8f, 2, -1.2f, 1.95f, -2.7f, 1);
        if (!bald) poly(s == C_CALICO || s == COW ? k.belly : skin, -2.2f, 0.2f, -3.5f, 1.2f, -2.6f, 1.3f, -2.7f, 2.3f, -0.8f, 1.9f, -0.7f, 0.9f);
        if (van(k)) { // the color stays on the crown, in one of eight ways
            int head = vanHead(k), a = k.mark, b = k.hair;
            float j = 0.5f * part(k, 5), q = 0.5f * part(k, 6);
            if (head == 0) { // two caps that stop above the eyes
                blob(a, -2.2f, -0.9f - j, -1.6f, -2.3f, -0.3f, -2.4f, 0.25f, -2.1f, 0.2f, -1.3f + 0.4f * j, -1, -0.75f + j * 0.6f);
                blob(b, 1, -2.3f, 1.8f, -1.65f, 2.2f, -0.8f, 1.7f, -0.85f + q * 0.5f, 1, -1.2f);
            } else if (head == 1) { // both eyes, a narrow or a wide blaze
                blob(a, -2.4f, -0.9f, -1.6f, -2.3f, -0.4f, -2.4f, 0.45f - j, -2.1f, 0.4f - j, -0.7f, 0.1f - j, 0.4f, -0.8f, 0.9f + q, -1.9f, 0.5f + q);
                blob(b, 1.1f + q * 0.5f, -2.25f, 1.8f, -1.6f, 2.25f, -0.6f, 2.2f, 0.4f, 1.5f, 0.3f, 1.1f + q * 0.5f, -0.8f);
            } else if (head == 2) // the near side alone
                blob(a, -2.4f, -0.8f, -1.6f, -2.3f, -0.4f, -2.4f, 0.2f, -2, 0.35f, -0.8f, 0, 0.3f + j, -1, 0.6f + q, -1.9f, 0.3f);
            else if (head == 3) { // the far side, and a dot on the near
                blob(b, 0.7f - j, -2.35f, 1.7f, -1.75f, 2.25f, -0.6f, 2.2f, 0.3f, 1.5f, 0.3f, 0.9f - j * 0.5f, -0.6f);
                oval(a, -1.5f + j, -1.4f + q * 0.4f, 0.5f + 0.3f * j, 0.42f);
            } else if (head == 4) { // one cap across the crown
                blob(a, -2.3f, -0.9f, -1.6f, -2.3f, 0.2f, -2.45f, 1.7f, -1.85f, 2.2f, -0.9f, 1.3f, -1.1f - j * 0.4f, 0.6f, -1.5f + q, -0.4f, -1.05f - j * 0.4f, -1.4f, -0.6f);
                if (b != a) blob(b, 0.7f, -2.35f, 1.7f, -1.8f, 2.2f, -0.9f, 1.3f, -1.1f, 0.75f, -1.4f);
            } else if (head == 5) { // a thumbprint between the ears
                blob(a, -2.1f, -1.3f, -1.5f, -2.25f, -0.8f, -2.35f, -1, -1.5f);
                blob(b, 1.3f, -2.2f, 1.9f, -1.5f, 1.9f, -1.1f, 1.3f, -1.5f);
                oval(a, 0.3f, -1.75f, 0.42f + 0.3f * j, 0.32f + 0.3f * q);
            } else if (head == 6) { // a smudge that runs back over the cheek
                blob(a, -2.7f, -0.4f, -1.6f, -2.3f, -0.3f, -2.4f, 0.3f, -1.9f, -0.2f, -1.1f, -1.1f, -0.7f, -1.4f, 0.5f + q, -2.5f, 0.9f + q);
                blob(b, 1, -2.3f, 1.8f, -1.65f, 2.2f, -0.8f, 1.5f, -1, 0.95f, -1.5f);
            } else { // white ears and a few freckles
                float x = -1.35f + 1.3f * part(k, 8); // one larger smudge, the others strewn about it
                oval(a, x, -1.7f, 0.5f + 0.25f * j, 0.34f + 0.2f * q);
                oval(b, x + 0.85f + 0.4f * j, -1.95f + 0.3f * q, 0.24f, 0.18f);
                oval(a, x - 0.75f, -1.25f + 0.4f * j, 0.2f, 0.24f);
                if (part(k, 9) < 0.5f) oval(b, 1.6f, -1.35f - 0.3f * j, 0.26f, 0.2f);
            }
            if (!plain && part(k, 7) < 0.2f) oval(b, 0.2f, 1.5f, 0.3f, 0.22f); // a smudge by the mouth
        }
        if (k.molly) { // the near eye in gray, the far one in white under a gray brow; the blaze leans to the far side
            blob(k.mark, -2.8f, -0.4f, -1.75f, -2.45f, -0.2f, -2.52f, 0.95f, -2.45f, 0.75f, -1.8f, 0.3f, -1.1f, 0.4f, -0.2f, -0.1f, 0.45f, -1, 0.8f, -1.9f, 0.75f, -2.6f, 0.4f);
            blob(k.mark, 0.5f, -2.5f, 1.45f, -2.2f, 2.15f, -0.95f, 2.2f, -0.55f, 1.7f, -1.05f, 1.1f, -1.35f, 0.6f, -1.75f);
        }
        if (k.oli) { // color over both eyes and a white blaze between, at every size
            blob(k.mark, -2.3f, -1.1f, -1.6f, -2.3f, -0.3f, -2.4f, 0.3f, -2.1f, 0.5f, -0.9f, 0.3f, 0.2f, -0.5f, 0.85f, -1.5f, 0.7f, -1.95f, -0.1f);
            blob(k.mark, 1, -2.3f, 1.7f, -1.7f, 2.25f, -0.6f, 2.2f, 0.25f, 1.6f, 0.35f, 1.15f, -0.2f, 0.95f, -1.2f);
            if (fine) blob(mix(k.mark, k.belly, 0.28f), -1.55f, 0.1f, -0.7f, 0.25f, 0.15f, 0.2f, -0.5f, 0.75f, -1.35f, 0.6f); // paler below the eye
        }
        if (!plain) switch (s) {
            case TUXEDO, GINGER -> blob(k.belly, 0.55f, -1.9f, 0.95f, -0.9f, 1.7f, 0.3f, 2.3f, 1, 1.1f, 2.1f, -1, 1.95f, -1.6f, 1.2f, -0.2f, 0.3f, 0.35f, -0.9f);
            case COW -> { blob(k.mark, -2.6f, -0.7f, -1.5f, -2.3f, 0.3f, -2.3f, 0, -0.8f, -0.7f, 0.5f, -2, 0.5f); blob(k.mark, 1.1f, -2.3f, 2.2f, -1, 2.3f, 0.1f, 1.5f, 0.1f, 1, -1); }
            case C_CALICO -> { blob(k.mark, -2.6f, -0.6f, -1.5f, -2.3f, 0.2f, -2.3f, 0, -0.7f, -0.8f, 0.5f, -2.2f, 0.6f); blob(SOOT, 1, -2.35f, 2.2f, -0.9f, 2.3f, 0.1f, 1.4f, 0.2f, 0.9f, -1); }
            case TORTIE -> { // no two halves alike
                blob(k.mark, 0.6f, -2.3f, 1.8f, -1.8f, 2.3f, -0.4f, 2.1f, 0.8f, 0.9f, 1, 0.7f, -0.6f);
                oval(k.mark, -1.8f, -1.2f, 0.55f, 0.4f); oval(0xE0A868, -1.9f, 0.9f, 0.5f, 0.35f); oval(k.mark, -0.7f, -1.9f, 0.4f, 0.28f); oval(skin, 1.7f, -1.4f, 0.32f, 0.24f);
            }
            case SEALPOINT, FLAME -> { blob(mix(skin, k.mark, 0.45f), -1.2f, 0, 0.5f, -1.6f, 2.3f, -0.6f, 2.3f, 1, 1, 2.1f, -0.7f, 1.5f); blob(k.mark, -0.5f, 0.4f, 0.6f, -0.9f, 1.9f, -0.2f, 2.2f, 1, 1, 1.9f, -0.2f, 1.4f); }
            case C_SPOTTED -> { for (int i = 0; i < 6; i++) disc(k.mark, -1.9f + 0.75f * i, -1.3f - 0.5f * (i % 2) - (i > 1 && i < 4 ? 0.25f : 0), 0.22f); }
            case SMOKE -> blob(k.mark, -0.9f, -0.2f, 0.5f, -1.5f, 2.1f, -0.5f, 2.1f, 0.9f, 0.9f, 1.8f, -0.5f, 1.3f);
            case BALD -> { for (int i = 0; i < 3; i++) arc(k.mark, 0.5f, -1.1f - 0.36f * i, 1.1f - 0.14f * i, 0.4f, 0.14f, 200, 140); arc(k.mark, -2, 0.7f, 0.6f, 0.5f, 0.14f, 20, 120); }
            default -> { }
        }
        if (!plain && (striped(k) || s == C_SPOTTED)) { // the M on every tabby's brow
            for (int i = -1; i <= 1; i++) if (s != GINGER || i != 0) line(k.mark, 0.6f + 0.6f * i, -2.25f, 0.6f + 0.42f * i, -1.25f, 0.3f);
            line(k.mark, -2.6f, -0.1f, -1.5f, 0.1f, 0.3f);
            line(k.mark, -2.6f, 0.75f, -1.5f, 0.75f, 0.3f);
            line(k.mark, -2, -1.2f, -1.4f, -0.9f, 0.26f);
        }
        if (folds && !plain) { // each ear lies forward over the brow
            poly(shade(earA), -2.45f, -1.7f, -1.5f, -2.6f, -0.45f, -2.25f, -1.65f, -0.95f);
            poly(earA, -2.45f, -1.8f, -1.5f, -2.65f, -0.5f, -2.35f, -1.65f, -1.25f);
            poly(shade(shade(earB)), 0.75f, -2.3f, 1.6f, -2.6f, 2.4f, -1.8f, 1.75f, -0.95f);
            poly(shade(earB), 0.8f, -2.4f, 1.6f, -2.65f, 2.4f, -1.9f, 1.75f, -1.25f);
        }
        int muzzle = point || s == SMOKE ? mix(k.mark, k.belly, 0.12f) : k.belly;
        oval(shade(muzzle), 0.95f, 1.15f, 1.25f, 0.95f);
        oval(muzzle, 0.85f, 1.05f, 1.15f, 0.82f);
        if (s == COW && k.beat > 3 && !plain) disc(k.mark, 1.6f, 0.9f, 0.3f); // a beauty spot
        slits(k, -0.4f, 1.6f, -0.35f, 0.68f, time);
        boolean darkNose = !k.molly && (s == C_BLACK || s == SMOKE || s == SEALPOINT || s == 8 || s == 6 || s == TORTIE);
        oval(darkNose ? mix(k.mark, 0x181218, 0.5f) : 0xD87C80, 1.5f, 0.55f, plain ? 0.5f : 0.42f, plain ? 0.4f : 0.3f);
        if (fine) {
            int lip = far(muzzle, 0x4A3230) < 170 ? 0xD8B8B0 : 0x4A3230;
            line(lip, 1.4f, 0.85f, 1.35f, 1.2f, 0.16f);
            arc(lip, 0.92f, 1.2f, 0.44f, 0.3f, 0.17f, 10, 160);
            arc(lip, 1.72f, 1.2f, 0.36f, 0.28f, 0.17f, 10, 160);
            if (!bald) for (int i = 0; i < 2; i++) { glaze(WHITE, 0.8f); line(0.1f, 1 + 0.35f * i, -2.2f, 0.8f + 0.8f * i, 0.1f); glaze(WHITE, 0.8f); line(2, 1 + 0.35f * i, 3.9f, 0.7f + 0.8f * i, 0.1f); }
        }
        hat(k);
    }

    // snow leopards

    /** a broken ring round a darker middle */
    private static void rosette(Look k, float x, float y, float r, float turn, boolean far) {
        int ink = far ? shade(k.mark) : k.mark;
        if (!fine) { disc(ink, x, y, r * 0.6f); return; }
        disc(mix(far ? shade(k.skin) : k.skin, k.mark, 0.28f), x, y, r * 0.8f);
        for (int i = 0; i < 3; i++) arc(ink, x, y, r, r * 0.88f, r * 0.55f, turn + 120 * i, 78);
    }

    /** as long as they are tall, and thick to the end */
    private static void snowTail(Look k, float sway) {
        int n = spine(k, -1.2f, -7.6f, 166, 1.12f, 9 + 1.6f * sway, 13, 1.2f, 1.12f, k.skin, 0);
        if (plain) return;
        for (int i = 2; i <= n; i += 2) { // rings, closed towards the tip
            int a = i - 1, b = Math.min(n, i + 1);
            float dx = sx[b] - sx[a], dy = sy[b] - sy[a], l = Math.max(0.01f, (float) Math.sqrt(dx * dx + dy * dy)), nx = -dy / l * 1.02f, ny = dx / l * 1.02f;
            if (i > 5) line(k.mark, sx[i] - nx, sy[i] - ny, sx[i] + nx, sy[i] + ny, 0.72f);
            else { line(k.mark, sx[i] + nx, sy[i] + ny, sx[i] + nx * 0.25f, sy[i] + ny * 0.25f, 0.6f); line(k.mark, sx[i] - nx, sy[i] - ny, sx[i] - nx * 0.3f, sy[i] - ny * 0.3f, 0.6f); }
        }
        disc(k.mark, sx[n], sy[n], 1.05f);
    }

    private static void snowHead(Look k, float time) {
        int skin = k.skin, low = shade(skin), in = mix(k.belly, k.mark, 0.18f);
        float flick = ((time * 0.4f + k.beat) % 1f) < 0.06f ? 8 : 0;
        if (k.style == 1 && !plain) for (int i = 0; i < 9; i++) { // the winter ruff
            float a = 196 - 27 * i;
            int fur = i % 2 == 0 ? mix(skin, k.belly, 0.7f) : shade(mix(skin, k.belly, 0.7f));
            blob(fur, 2.1f * cos(a - 19), 0.5f + 1.8f * sin(a - 19), 3.9f * cos(a), 0.8f + 3.1f * sin(a), 2.1f * cos(a + 19), 0.5f + 1.8f * sin(a + 19));
        }
        // small round ears, set wide, dark behind
        ear(k.mark, in, -2, -1.35f, -42 - flick, 1.75f, 1.1f, 0);
        ear(shade(k.mark), in, 1.85f, -1.5f, 38, 1.65f, 1, 0);
        blob(low, -2.8f, -0.5f, -1.8f, -2.1f, -0.2f, -2.75f, 1.5f, -2.2f, 2.6f, -0.8f, 2.6f, 1, 1.4f, 2.4f, -1.2f, 2.35f, -3, 1.2f);
        blob(skin, -2.75f, -0.5f, -1.8f, -2.05f, -0.25f, -2.7f, 1.3f, -2.15f, 2.3f, -0.8f, 2.2f, 0.9f, 1, 2.1f, -1.2f, 2.1f, -2.9f, 1.1f);
        blob(k.belly, -3.1f, 1.1f, -1.9f, 0.7f, -0.6f, 0.9f, -0.3f, 1.9f, -1.3f, 2.35f, -2.5f, 2.1f); // the cheek
        if (!plain) {
            oval(k.belly, -0.5f, -1.15f, 0.72f, 0.42f); // pale over the eyes
            oval(k.belly, 1.7f, -1.15f, 0.62f, 0.4f);
            for (int i = 0; i < 9; i++) { // small whole spots on the brow
                int row = i / 5, at = i % 5;
                disc(k.mark, -1.45f + 0.68f * at + 0.32f * row, -1.85f - (at == 2 ? 0.18f : at == 0 || at == 4 ? -0.18f : 0.08f) + 0.4f * row - (row == 1 ? 0.02f : 0), i % 2 == 0 ? 0.21f : 0.16f);
            }
            for (int i = 0; i < 5; i++) disc(k.mark, -2.45f + 0.5f * (i % 3) + 0.2f * (i / 3), -0.55f + 0.55f * (i / 3) + 0.12f * (i % 2), 0.2f);
            line(k.mark, -2.7f, 0.85f, -1.5f, 0.75f, 0.26f);
            line(k.mark, -2.5f, 1.4f, -1.6f, 1.25f, 0.22f);
        }
        oval(shade(k.belly), 1.05f, 1.2f, 1.42f, 1.02f);
        oval(k.belly, 0.95f, 1.1f, 1.3f, 0.9f);
        blob(mix(skin, k.belly, 0.35f), 0.75f, -0.9f, 1.2f, -0.9f, 1.75f, 0.5f, 1.05f, 0.5f); // a broad nose
        slits(k, -0.4f, 1.72f, -0.35f, 0.62f, time);
        oval(k.coat == 5 ? 0x5C4448 : 0xC88088, 1.5f, 0.6f, plain ? 0.55f : 0.52f, plain ? 0.42f : 0.35f);
        if (fine) {
            line(0x4A3A3C, 1.42f, 0.95f, 1.37f, 1.3f, 0.17f);
            arc(0x4A3A3C, 0.9f, 1.3f, 0.48f, 0.32f, 0.18f, 10, 160);
            arc(0x4A3A3C, 1.78f, 1.3f, 0.4f, 0.3f, 0.18f, 10, 160);
            for (int i = 0; i < 3; i++) disc(mix(k.belly, k.mark, 0.7f), 0.1f + 0.36f * i, 0.95f + 0.2f * (i % 2), 0.09f);
            for (int i = 0; i < 2; i++) { glaze(WHITE, 0.85f); line(0, 1.05f + 0.35f * i, -2.5f, 0.8f + 0.85f * i, 0.11f); glaze(WHITE, 0.85f); line(2.1f, 1.05f + 0.35f * i, 4.2f, 0.7f + 0.85f * i, 0.11f); }
        }
        hat(k);
    }

    // desert foxes

    /** an ear as large as a face, with veins of pink and long pale hairs inside */
    private static void sail(Look k, float x, float y, float turn, float h, boolean far) {
        int back = k.coat == BATEARED ? k.mark : mix(k.skin, k.mark, 0.14f), in = mix(k.belly, 0xE8A898, 0.55f);
        if (far) { back = shade(back); in = mix(in, shade(in), 0.45f); }
        float w = h * 0.31f;
        c.save();
        c.translate(x, y);
        c.rotate(turn);
        blob(back, -w * 0.62f, 0.5f, -w * 1.08f, -h * 0.38f, -w * 0.62f, -h * 0.78f, 0, -h, w * 0.66f, -h * 0.74f, w * 1.05f, -h * 0.34f, w * 0.6f, 0.5f);
        if (!plain) {
            blob(in, -w * 0.4f, 0.3f, -w * 0.76f, -h * 0.38f, -w * 0.4f, -h * 0.72f, 0, -h * 0.87f, w * 0.44f, -h * 0.68f, w * 0.74f, -h * 0.34f, w * 0.4f, 0.3f);
            blob(mix(in, 0xC87870, 0.35f), -w * 0.1f, 0.2f, -w * 0.36f, -h * 0.4f, 0, -h * 0.74f, w * 0.4f, -h * 0.4f, w * 0.2f, 0.2f);
        }
        if (fine) for (int i = 0; i < 3; i++) poly(far ? mix(in, k.belly, 0.3f) : k.belly, -w * 0.78f + 0.25f * i, -h * 0.34f + h * 0.13f * i, -w * 0.1f + 0.12f * i, -h * 0.44f + h * 0.12f * i, -w * 0.52f + 0.2f * i, -h * 0.16f + h * 0.1f * i);
        c.restore();
    }

    /** the same ear, folded over halfway so that its tip hangs */
    private static void flop(Look k, float x, float y, float turn, float h) {
        int back = shade(k.coat == BATEARED ? k.mark : mix(k.skin, k.mark, 0.14f)), in = shade(mix(k.belly, 0xE8A898, 0.55f));
        float w = h * 0.31f;
        c.save();
        c.translate(x, y);
        c.rotate(turn);
        blob(back, -w * 0.62f, 0.5f, -w * 1.05f, -h * 0.36f, -w * 0.7f, -h * 0.56f, w * 0.75f, -h * 0.54f, w * 1.02f, -h * 0.32f, w * 0.6f, 0.5f);
        if (!plain) blob(in, -w * 0.4f, 0.3f, -w * 0.74f, -h * 0.36f, -w * 0.45f, -h * 0.5f, w * 0.5f, -h * 0.5f, w * 0.72f, -h * 0.3f, w * 0.4f, 0.3f);
        poly(shade(back), -w * 0.72f, -h * 0.5f, w * 0.95f, -h * 0.46f, w * 1.32f, -h * 0.04f);
        blob(mix(back, k.skin, k.coat == BATEARED ? 0.12f : 0.4f), -w * 0.8f, -h * 0.52f, -w * 0.3f, -h * 0.64f, w * 0.5f, -h * 0.62f, w * 1.1f, -h * 0.46f, w * 1.36f, -h * 0.1f, w * 0.7f, -h * 0.28f);
        c.restore();
    }

    private static void fennecHead(Look k, float time) {
        int s = k.coat, skin = k.skin, low = shade(skin);
        float h = FENNEC_EARS[s], listen = 3 * (float) Math.sin(time * 0.8f + k.beat), flick = ((time * 0.4f + k.beat) % 1f) < 0.06f ? 10 : 0;
        if (k.style == 2) flop(k, 1.4f, -1.5f, 30 + 0.5f * listen, h * 0.95f); // it never did stand up
        else sail(k, 1.35f, -1.5f, 27 + listen, h * 0.95f, true);
        sail(k, -1.45f, -1.4f, -28 - flick + listen * 0.6f, h, false);
        // a small round skull and pale cheeks
        blob(low, -2.55f, -0.3f, -1.6f, -2, 0.2f, -2.4f, 1.8f, -1.8f, 2.4f, -0.4f, 2, 1, 0.9f, 2, -1, 1.95f, -2.5f, 1);
        blob(skin, -2.5f, -0.3f, -1.6f, -1.95f, 0.1f, -2.35f, 1.5f, -1.75f, 2.1f, -0.4f, 1.7f, 0.9f, 0.6f, 1.8f, -1, 1.75f, -2.4f, 0.9f);
        boolean fluffy = k.style == 1;
        float puff = fluffy ? 0.7f : 0;
        poly(k.belly, -2.2f, 0.15f, -3.3f - puff, 0.8f, -2.7f - puff * 0.5f, 1.15f, -3 - puff, 1.8f + puff * 0.3f, -2 - puff * 0.3f, 1.75f, -1.9f - puff * 0.4f, 2.4f + puff * 0.4f, -0.4f, 2, -0.3f, 0.8f);
        if (fluffy && !plain) poly(shade(k.belly), 1.7f, 0.7f, 3.1f, 1.3f, 2.3f, 1.4f, 2.4f, 2.1f, 1, 1.9f);
        if (!plain) {
            if (s == BATEARED) blob(k.mark, -1.8f, -0.1f, -0.6f, -1.15f, 0.7f, -0.6f, 1.8f, -1.1f, 2.4f, -0.3f, 2, 0.5f, 0.7f, 0.3f, -0.6f, 0.6f);
            else {
                oval(mix(k.belly, WHITE, 0.4f), -0.5f, -1.15f, 0.62f, 0.36f); // pale brows
                oval(mix(k.belly, WHITE, 0.4f), 1.5f, -1.15f, 0.5f, 0.34f);
            }
            poly(mix(skin, k.mark, s == BATEARED ? 0.1f : 0.28f), 0.2f, -2.25f, 1, -2.2f, 0.85f, -0.9f, 0.6f, -0.5f, 0.4f, -0.9f);
        }
        // a fine snout
        float nx = 2.75f, ny = 0.72f;
        blob(shade(k.belly), -0.2f, 1.1f, 0.6f, 0.1f, 1.7f, 0.2f, nx, ny - 0.15f, nx + 0.1f, ny + 0.4f, 1.6f, 1.75f, 0.4f, 1.95f);
        blob(k.belly, -0.2f, 1, 0.6f, 0.1f, 1.7f, 0.2f, nx, ny - 0.15f, nx - 0.1f, ny + 0.25f, 1.5f, 1.45f, 0.4f, 1.7f);
        blob(s == BATEARED ? k.mark : skin, 0.5f, -0.5f, 1.2f, -0.45f, 2, 0.15f, nx, ny - 0.12f, 1.9f, 0.55f, 0.9f, 0.45f);
        if (fine && s != BATEARED) { // the dark line from eye to lip
            blob(mix(skin, k.mark, 0.75f), 1.65f, 0.15f, 2.1f, 0.5f, 2, 0.95f, 1.75f, 0.65f);
            blob(mix(skin, k.mark, 0.6f), 0.15f, 0.2f, 0.6f, 0.55f, 0.75f, 1, 0.35f, 0.7f);
        }
        if (dark > 0 && !plain) for (int i = 0; i < 2; i++) glow(k.eye, -0.4f + 1.9f * i, -0.3f, 1.5f, 0.45f * dark); // desert nights
        float night = dark;
        dark *= 0.15f; // they keep their own light
        eyes(k, -0.4f, 1.5f, -0.3f, 0.7f, time, false);
        dark = night;
        oval(0x241C20, nx, ny, plain ? 0.52f : 0.4f, plain ? 0.44f : 0.32f);
        if (fine) {
            glaze(WHITE, 0.55f);
            c.drawCircle(nx - 0.1f, ny - 0.12f, 0.09f, p);
            arc(0x4A3230, 1.75f, 1, 0.75f, 0.42f, 0.17f, 15, 130);
            for (int i = 0; i < 2; i++) { glaze(s == BATEARED ? WHITE : k.mark, 0.65f); line(1.5f, 0.95f + 0.25f * i, 3.5f, 1.25f + 0.55f * i, 0.09f); }
        }
        hat(k);
    }

    // hamsters

    /** which part of a coat an arm shows */
    private static int armFur(Look k, boolean far) {
        return switch (k.coat) {
            case PATCHED, POINTS -> k.mark;
            case BANDED -> k.belly;
            case CALICO -> far ? k.mark : 0x4A3A38;
            default -> k.skin;
        };
    }

    /** a bare back and sides, beside the pale belly */
    private static void coatOnBack(Look k, float w, float t) {
        if (plain) return;
        switch (k.coat) {
            case BANDED -> poly(k.belly, -2.6f * w, t + 1.4f, 2.5f * w, t + 1.4f, 2.5f * w, -9.8f, -2.5f * w, -9.8f);
            case PATCHED -> blob(k.mark, -2.6f * w, t + 0.8f, -0.6f * w, t + 0.3f, 1.5f * w, t + 0.4f, 2.6f * w, t + 0.9f, 2.2f * w, t + 2.4f, -2.2f * w, t + 2.5f);
            case SPOTTED -> { for (int i = 0; i < 4; i++) disc(k.mark, (i % 2 == 0 ? -1.75f : 2.05f) * w, t + 1.6f + 1.25f * i, 0.42f); }
            case CALICO -> { blob(k.mark, -2.5f * w, t + 1.2f, -1.2f * w, t + 1, -1.3f * w, t + 3, -2.4f * w, t + 3.2f); blob(0x4A3A38, -2.4f * w, t + 4, -1.2f * w, t + 4, -1.2f * w, t + 6, -2.3f * w, t + 5.8f); }
            case STRIPED, WINTER -> poly(k.mark, -2.3f * w, t + 0.9f, -1.7f * w, t + 0.6f, -1.75f * w, -8, -2.3f * w, -8.4f);
            case ROAN -> { for (int i = 0; i < 6; i++) disc(k.mark, (i % 2 == 0 ? -1.9f : 2) * w, t + 1.2f + 0.85f * i, 0.18f); }
            default -> { }
        }
    }

    /** a broad head that is mostly cheek. What they carry in their pouches makes some rounder still */
    private static void hamsterHead(Look k, float time) {
        int s = k.coat, dark = 0x4A3A38, skin = s == PATCHED ? k.mark : k.skin, low = shade(skin), in = mix(k.belly, PAW, 0.75f);
        int earFur = s == POINTS || s == SPOTTED || s == CALICO ? k.mark : s == WINTER || s == STRIPED ? mix(k.skin, k.mark, 0.5f) : skin;
        float flick = ((time * 0.4f + k.beat) % 1f) < 0.06f ? 9 : 0;
        boolean full = k.style == 0, eats = k.item == SEED;
        float chew = full || eats ? 0.09f * (float) Math.sin(time * 11 + k.beat) : 0, puff = (full ? 0.55f : 0) + chew;
        ear(earFur, in, -1.95f, -1.45f, -34 - flick, 2, 1.12f, 0);
        ear(shade(s == CALICO ? dark : earFur), in, 1.85f, -1.55f, 32, 1.85f, 1.02f, 0);
        if (k.style == 1 && !plain) for (int i = 0; i < 7; i++) { // the long-haired ones
            float a = 200 - 37 * i;
            poly(i % 2 == 0 ? skin : low, 2.3f * cos(a - 17), 0.6f + 1.7f * sin(a - 17), 4.3f * cos(a + 5), 1.2f + 2.7f * sin(a + 5), 2.3f * cos(a + 17), 0.6f + 1.7f * sin(a + 17));
        }
        // the head, wide below
        blob(low, -2.5f, -0.9f, -1.3f, -2.35f, 1.2f, -2.4f, 2.45f, -0.9f, 3.05f + puff, 0.9f, 1.9f, 2.4f, 0, 2.55f, -2.1f, 2.4f, -3.3f - puff, 0.9f);
        blob(skin, -2.45f, -0.9f, -1.3f, -2.3f, 1, -2.35f, 2.1f, -0.9f, 2.5f + puff, 0.8f, 1.4f, 2.1f, 0, 2.3f, -2.1f, 2.15f, -3.2f - puff, 0.85f);
        // pale pouches and muzzle
        int pale = s == SABLE ? mix(k.skin, k.belly, 0.6f) : k.belly;
        if (s != PATCHED && s != POINTS) blob(shade(pale), -3 - puff, 1.1f, -1.9f, 0.5f, -0.4f, 1, 0.8f, 0.2f, 1.9f, 0.7f, 2.75f + puff, 1.05f, 1.8f, 2.2f, 0, 2.4f, -2, 2.25f);
        if (s != PATCHED && s != POINTS) blob(pale, -3 - puff, 1.05f, -1.9f, 0.5f, -0.4f, 1, 0.8f, 0.2f, 1.7f, 0.7f, 2.3f + puff, 1, 1.4f, 1.95f, 0, 2.2f, -2, 2.05f);
        if (!plain) switch (s) {
            case GOLDEN -> { // a dark flash on each cheek
                blob(k.mark, -2.6f, -0.3f, -2, 0.1f, -1.9f, 1.3f, -2.4f, 1.7f, -2.5f, 0.7f);
                blob(shade(k.mark), 2.4f, -0.2f, 2.6f, 0.5f, 2.4f, 1.3f, 2.15f, 0.5f);
                blob(mix(k.skin, k.mark, 0.45f), -0.5f, -2.2f, 1.2f, -2.3f, 0.9f, -1.3f, 0.2f, -1.1f);
            }
            case WINTER, STRIPED -> { // a line down the head and back
                poly(k.mark, 0, -2.4f, 1.1f, -2.4f, 0.85f, -0.5f, 0.6f, -0.2f, 0.35f, -0.5f);
                if (s == STRIPED) { line(k.mark, -2.4f, -0.5f, -1.2f, -0.2f, 0.3f); line(k.mark, -2.6f, 0.3f, -1.4f, 0.4f, 0.3f); }
            }
            case DESERT -> { oval(WHITE, -0.6f, -1.45f, 0.75f, 0.42f); oval(WHITE, 1.65f, -1.45f, 0.6f, 0.4f); }
            case BANDED -> poly(k.belly, 0.1f, -2.38f, 1.1f, -2.38f, 0.95f, 0.5f, 0.3f, 0.5f);
            case PATCHED -> { // black and white
                blob(k.skin, 0.2f, -2.4f, 1.1f, -2.35f, 1.1f, -0.6f, 2.6f + puff, 0.9f, 1.4f, 2.05f, 0, 2.25f, -2, 2.1f, -3 - puff, 1.1f, -1.6f, 0.4f, 0.1f, -0.5f);
            }
            case SPOTTED -> { disc(k.mark, -1.5f, -1.2f, 0.62f); disc(k.mark, 1.6f, -1.6f, 0.45f); disc(k.mark, -2.5f, 0.7f, 0.42f); disc(k.mark, 0.3f, -2, 0.3f); disc(k.mark, -1.6f, 1.6f, 0.28f); }
            case CALICO -> { blob(k.mark, -2.35f, -0.9f, -1.2f, -2.3f, 0.2f, -2.2f, 0.3f, -0.6f, -0.7f, 0.5f, -2.2f, 0.4f); blob(dark, 1, -2.3f, 2.1f, -1, 2.3f, 0.1f, 1.4f, 0.1f, 0.9f, -1); }
            case POINTS -> blob(k.mark, -0.2f, 0.5f, 0.9f, -0.5f, 2, 0.5f, 1.9f, 1.4f, 0.9f, 1.8f, 0, 1.4f);
            case ROAN -> { for (int i = 0; i < 9; i++) disc(k.mark, -2 + 0.5f * i, -1.1f - 0.55f * (i % 3 == 1 ? 1 : 0) + 0.45f * (i % 3 == 2 ? 1 : 0), 0.17f); }
            case SABLE -> { arc(k.belly, -0.4f, -0.35f, 0.88f, 0.88f, 0.24f, 0, 360); arc(k.belly, 1.65f, -0.35f, 0.8f, 0.86f, 0.24f, 0, 360); }
            default -> { }
        }
        if (fine) { glaze(0xF08A8A, 0.35f); c.drawCircle(-1.9f, 1.1f, 0.5f, p); }
        eyes(k, -0.4f, 1.65f, -0.35f, 0.66f, time, false);
        oval(0xE08A8C, 0.95f, 0.5f, plain ? 0.45f : 0.36f, plain ? 0.36f : 0.27f);
        if (fine) {
            int lip = s == POINTS ? 0xE8C8BC : 0x5A3C38;
            line(lip, 0.95f, 0.72f, 0.95f, 1.02f, 0.14f);
            arc(lip, 0.55f, 1 + chew, 0.4f, 0.28f, 0.16f, 10, 160);
            arc(lip, 1.33f, 1 + chew, 0.36f, 0.28f, 0.16f, 10, 160);
            box(WHITE, 0.74f, 1.12f + chew, 1.14f, 1.55f + chew);
            for (int i = 0; i < 2; i++) { glaze(WHITE, 0.8f); line(-0.3f, 0.85f + 0.35f * i, -2.6f, 0.6f + 0.8f * i, 0.1f); glaze(WHITE, 0.8f); line(2, 0.85f + 0.35f * i, 4, 0.5f + 0.8f * i, 0.1f); }
        }
        if (k.style == 1 && !plain) { // and their forelock
            int lock = s == BANDED || s == PATCHED ? k.belly : s == STRIPED || s == WINTER ? k.mark : bright(skin);
            poly(lock, -0.9f, -2, -0.5f, -3.3f, 0.2f, -2.6f, 0.7f, -3.6f, 1, -2.6f, 1.8f, -3.1f, 1.5f, -1.9f, 0.9f, -1.4f, 0.4f, -1.8f, -0.2f, -1.3f);
        }
        hat(k);
    }

    private static void animal(Look k, float time) {
        if (k.sub == HAMSTER) {
            hamsterHead(k, time);
            return;
        }
        if (k.sub == FENNEC) {
            fennecHead(k, time);
            return;
        }
        if (k.sub == SNOW) {
            snowHead(k, time);
            return;
        }
        if (k.sub == CAT) {
            catHead(k, time);
            return;
        }
        int s = k.sub, pink = 0xD89A94, in = s == FOX || s == PANDA ? (s == FOX ? k.belly : WHITE) : mix(k.belly, pink, 0.6f);
        float flick = ((time * 0.4f + k.beat) % 1f) < 0.06f ? 9 : 0;
        if (s == LION && k.style < 3) {
            for (int i = 0; i < 12; i++) disc(i % 2 == 0 ? k.mark : shade(k.mark), -0.2f + 3 * cos(30 * i), 0.1f + 3.1f * sin(30 * i), 1.35f);
            disc(k.mark, -0.2f, 0, 3.4f);
        }
        if (s == DEER && k.style < 2) for (int v = -1; v <= 1; v += 2) { // antlers
            float x = v * 1.1f;
            line(0xC8AC80, x, -2, x + v * 1.3f, -4.6f, 0.5f);
            line(0xC8AC80, x + v * 1.3f, -4.6f, x + v * 0.9f, -6.8f, 0.42f);
            line(0xC8AC80, x + v * 0.75f, -3.5f, x + v * 2.6f, -4.9f, 0.36f);
            line(0xC8AC80, x + v * 1.25f, -4.8f, x + v * 2.5f, -6.4f, 0.34f);
        }
        if (s == GOAT) for (int v = -1; v <= 1; v += 2) { // horns swept back
            poly(v > 0 ? 0x8A7C68 : 0xB0A088, 0.1f + v * 0.5f, -2, 0.3f + v * 1.5f, -1.9f, -0.5f + v * 1.4f, -4.2f, -2 + v * 1.3f, -5.3f, -3.9f + v * 1.2f, -5.2f, -2.4f + v * 0.8f, -4.5f, -1.2f + v * 0.6f, -3.4f);
        }
        switch (s) { // ears
            case CAT, LION -> { boolean l = s == LION; ear(k.skin, in, -1.6f, -1.6f, -20 - flick, l ? 2 : 3.1f, l ? 1.1f : 1.25f, l ? 0 : 1); ear(shade(k.skin), in, 1.4f, -1.7f, 18, l ? 1.9f : 2.9f, l ? 1 : 1.15f, l ? 0 : 1); }
            case FOX, WOLF -> { ear(k.sub == FOX ? k.mark : k.skin, in, -1.5f, -1.5f, -16 - flick, 3.9f, 1.3f, 1); ear(shade(k.sub == FOX ? k.mark : k.skin), in, 1.4f, -1.6f, 16, 3.6f, 1.2f, 1); }
            case RABBIT -> { ear(k.skin, in, -1.1f, -1.8f, -14 - flick, 6, 0.95f, 0); if (k.style == 0) { c.save(); c.translate(1.4f, -2); c.rotate(100); ear(shade(k.skin), in, 0, 0, 0, 4, 0.9f, 0); c.restore(); } else ear(shade(k.skin), in, 1.1f, -1.9f, 12, 5.7f, 0.9f, 0); }
            case BEAR, RACCOON, PANDA -> { ear(k.skin, s == RACCOON ? k.belly : in, -1.9f, -1.5f, -30 - flick, 1.9f, 1.15f, 0); ear(shade(k.skin), s == RACCOON ? k.belly : in, 1.7f, -1.6f, 28, 1.8f, 1.05f, 0); }
            case MOUSE -> { ear(k.skin, pink, -1.9f, -1.3f, -34 - flick, 3.7f, 2, 0); ear(shade(k.skin), pink, 1.7f, -1.5f, 32, 3.4f, 1.8f, 0); }
            case DEER, GOAT -> { ear(k.skin, in, -2.1f, -0.9f, -78 - flick, 2.8f, 0.85f, 1); ear(shade(k.skin), in, 2, -1, 78, 2.5f, 0.8f, 1); }
            default -> { }
        }
        // skull and cheeks
        blob(shade(k.skin), -2.7f, -0.4f, -1.6f, -2.35f, 1.1f, -2.4f, 2.5f, -0.7f, 2.4f, 1, 1.2f, 2.3f, -1.2f, 2.2f, -2.8f, 1.1f);
        blob(k.skin, -2.65f, -0.4f, -1.6f, -2.3f, 1, -2.35f, 2.2f, -0.7f, 2, 0.9f, 0.8f, 2, -1.2f, 1.95f, -2.7f, 1);
        if (s == CAT || s == FOX || s == WOLF || s == PANDA) poly(s == CAT ? k.skin : k.belly, -2.2f, 0.2f, -3.5f, 1.2f, -2.6f, 1.3f, -2.7f, 2.3f, -0.8f, 1.9f, -0.7f, 0.9f);
        if (!plain) {
            if (s == RACCOON) { blob(k.mark, -2, 0.3f, -0.7f, -1, 0.7f, -0.4f, 2, -0.9f, 2.4f, 0.1f, 1.3f, 0.6f, -0.6f, 0.8f); }
            if (s == PANDA) { oval(k.belly, -0.5f, -1.3f, 0.6f, 0.5f); oval(k.belly, 1.5f, -1.3f, 0.5f, 0.45f); }
            if (s == DOG && k.pattern < 2) blob(k.mark, -1.6f, -0.2f, -0.6f, -1.6f, 0.4f, -0.5f, -0.3f, 0.7f);
            if (s == DEER) for (int i = 0; i < 3; i++) disc(k.mark, -1.6f + 0.55f * i, -1.4f - 0.25f * (i % 2), 0.2f);
            if (s == WOLF || s == GOAT && k.pattern == 1) poly(k.mark, 0.1f, -2.3f, 1.3f, -2.3f, 1, 0.1f, 0.5f, 0.1f);
        }
        // muzzle
        float m = switch (s) { case DOG -> 0.75f; case FOX, WOLF -> 1; case BEAR -> 0.45f; case DEER, GOAT -> 0.9f; case MOUSE -> 0.8f; case LION -> 0.35f; default -> 0; };
        float nx = 1.55f + m * 0.9f, ny = 0.55f + (s == DEER || s == GOAT ? 0.5f : 0);
        if (m > 0.7f) {
            blob(shade(s == GOAT || s == DEER ? k.skin : k.belly), -0.3f, 1.1f, 0.5f, 0, nx, ny - 0.3f, nx + 0.55f, ny + 0.4f, nx - 0.1f, ny + 1.35f, 0.5f, 2.2f);
            blob(s == GOAT || s == DEER ? k.skin : k.belly, -0.3f, 1, 0.5f, 0, nx, ny - 0.3f, nx + 0.45f, ny + 0.2f, nx - 0.3f, ny + 0.95f, 0.5f, 1.8f);
        } else { oval(shade(k.belly), 0.95f + m, 1.15f, 1.25f, 0.95f); oval(k.belly, 0.85f + m, 1.05f, 1.15f, 0.82f); }
        eyes(k, -0.35f, 1.55f, -0.35f, s == MOUSE || s == RABBIT ? 0.68f : 0.6f, time, false);
        oval(s == RABBIT || s == MOUSE || (s == CAT && k.pattern > 1) ? 0xD87C80 : 0x2C2226, nx - 0.05f, ny, plain ? 0.6f : 0.46f, plain ? 0.5f : 0.34f);
        if (fine) {
            line(0x4A3230, nx - 0.15f, ny + 0.35f, nx - 0.2f, ny + 0.75f, 0.16f);
            arc(0x4A3230, nx - 0.65f, ny + 0.68f, 0.5f, 0.32f, 0.18f, 10, 140);
            if (s == RABBIT) box(WHITE, nx - 0.45f, ny + 0.85f, nx + 0.05f, ny + 1.4f);
            if (s == CAT || s == MOUSE || s == LION || s == RABBIT) for (int i = 0; i < 2; i++) { glaze(WHITE, 0.8f); line(0.1f, 1 + 0.35f * i, -2.2f, 0.8f + 0.8f * i, 0.1f); glaze(WHITE, 0.8f); line(2, 1 + 0.35f * i, 3.9f, 0.7f + 0.8f * i, 0.1f); }
        }
        if (s == DOG) { // ears that hang, or stand
            if (k.style < 3) { blob(shade(k.mark), -1.7f, -2.2f, -3.2f, -1.6f, -3.5f, 1, -2.7f, 1.9f, -2, 0.4f); blob(shade(k.mark), 1.5f, -2.3f, 2.6f, -1.8f, 3, -0.2f, 2.5f, 0.3f, 2.1f, -0.9f); }
            else { ear(k.skin, in, -1.6f, -1.6f, -18, 3, 1.15f, 1); ear(shade(k.skin), in, 1.4f, -1.7f, 18, 2.8f, 1.05f, 1); }
        }
        if (s == GOAT && k.style < 3) poly(k.belly, nx - 1.2f, ny + 1, nx - 0.1f, ny + 1, nx - 0.7f, ny + 3.2f);
        hat(k);
    }

    private static void reptile(Look k, float time) {
        int s = k.sub, low = shade(k.skin);
        if (s == FROG || s == NEWT) {
            boolean frog = s == FROG;
            if (frog) for (int v = 0; v < 2; v++) { disc(v == 0 ? k.skin : low, -1.2f + 2.9f * v, -1.9f, 1.15f); }
            blob(low, -3, 0.4f, -2, -1.6f, 0.4f, -2.1f, 2.6f, -1.4f, 3.3f, 0.5f, 1.8f, 2, -1.6f, 2);
            blob(k.skin, -2.9f, 0.4f, -2, -1.5f, 0.2f, -2, 2.2f, -1.3f, 2.8f, 0.3f, 1.4f, 1.5f, -1.6f, 1.6f);
            blob(k.belly, -2.4f, 0.8f, 0.4f, 1, 3, 0.7f, 1.8f, 1.95f, -1.4f, 1.95f);
            if (!plain) { arc(shade(shade(k.skin)), 0.4f, -0.1f, 2.6f, 1.1f, 0.22f, 15, 150); for (int i = 0; i < 4; i++) disc(k.mark, -2 + 0.75f * i, -0.6f - 0.6f * (i % 2), 0.3f); }
            if (frog) { eyes(k, -1.1f, 1.75f, -2, 0.78f, time, false); float puff = 0.4f + 0.3f * (float) Math.sin(time * 2.2f + k.beat); oval(k.belly, 0.4f, 2.2f, 1.3f + puff, 0.6f + puff); }
            else eyes(k, -0.6f, 1.9f, -0.6f, 0.62f, time, false);
            return;
        }
        // turned halfway towards us, as everyone is: both eyes, and a snout that comes forward
        int edge = shade(low), top = mix(k.skin, WHITE, 0.1f);
        if (s == SNAKE && k.style < 2) { // a cobra's hood, spread to both sides
            blob(shade(low), -2, -1.9f, 0.4f, -2.5f, 2.6f, -1.8f, 4.1f, 0.6f, 3.9f, 3, 1.9f, 4.9f, -1.3f, 4.9f, -3.5f, 3.1f, -3.8f, 0.6f);
            blob(low, -1.9f, -1.6f, 0.3f, -2.2f, 2.3f, -1.5f, 3.6f, 0.7f, 3.4f, 2.8f, 1.6f, 4.5f, -1.2f, 4.5f, -3.2f, 2.9f, -3.4f, 0.7f);
            blob(mix(k.belly, k.mark, 0.2f), -1.2f, 1.6f, 0.5f, 1.2f, 2.1f, 1.6f, 1.9f, 3.4f, 0.9f, 4.4f, -0.5f, 4.4f, -1.3f, 3.4f);
            if (!plain) for (int i = 0; i < 4; i++) line(mix(k.belly, k.mark, 0.65f), -1 + 0.08f * i, 2.5f + 0.5f * i, 1.85f - 0.14f * i, 2.5f + 0.5f * i, 0.16f);
        }
        if (s == FRILLED) { // the frill stands all round the face
            float open = 1 + 0.05f * (float) Math.sin(time * 1.3f + k.beat);
            for (int i = 0; i < 13; i++) {
                float a = 128 + 21.85f * i, r = (i % 2 == 0 ? 4.7f : 4.35f) * open;
                int rgb = i % 2 == 0 ? 0xE0743C : 0xF0A850;
                poly(i > 8 ? shade(rgb) : rgb, 0.1f, 0.1f, 0.1f + r * cos(a), 0.1f + r * 0.94f * sin(a), 0.1f + r * cos(a + 22.3f), 0.1f + r * 0.94f * sin(a + 22.3f));
            }
        }
        if (s == IGUANA) for (int i = 0; i < 7; i++) { // spines from the brow over the back of the head
            float a = 288 - 21 * i, h = 3.5f + 0.75f * sin(180f * (i + 0.6f) / 7);
            poly(i % 2 == 0 ? k.mark : mix(k.mark, k.skin, 0.25f), 2 * cos(a - 11), 2.1f * sin(a - 11), h * cos(a - 7), h * sin(a - 7), 2 * cos(a + 11), 2.1f * sin(a + 11));
        }
        if (s == CHAMELEON) { // its tall casque
            blob(low, 2.1f, -1.4f, 0.9f, -3.4f, -1, -4.7f, -2.3f, -4.5f, -2.9f, -2.6f, -2.6f, -0.2f);
            blob(k.skin, 1.2f, -1.5f, 0.2f, -3.2f, -1.2f, -4.35f, -2.1f, -4.1f, -2.6f, -2.5f, -2.3f, -0.4f);
            if (!plain) { line(low, -1.5f, -4, 0.3f, -1.7f, 0.26f); if (fine) for (int i = 0; i < 3; i++) disc(k.mark, -1.9f + 0.35f * i, -3 + 0.6f * i, 0.18f); }
        }
        if (s == HORNED) for (int i = 0; i < 7; i++) { // a crown of horns
            float a = 186 + 28 * i, h = i == 2 || i == 4 ? 4.6f : i == 3 ? 3.7f : 3.9f;
            int horn = i > 4 ? shade(shade(k.belly)) : i % 2 == 0 ? k.belly : shade(k.belly);
            poly(horn, 0.1f + 2.2f * cos(a - 11), 2 * sin(a - 11), 0.1f + h * cos(a), h * sin(a), 0.1f + 2.2f * cos(a + 11), 2 * sin(a + 11));
        }
        if (s == IGUANA) { // the dewlap
            blob(shade(k.belly), -0.3f, 1.5f, 2, 1.5f, 1.8f, 3.1f, 1, 4, 0.3f, 3.1f);
            blob(k.belly, -0.3f, 1.4f, 1.5f, 1.4f, 1.3f, 2.8f, 0.8f, 3.6f, 0.2f, 2.8f);
        }
        // the skull
        float slim = s == SNAKE ? 0.86f : s == TURTLE ? 0.94f : s == GECKO ? 1.06f : 1, flat = s == GECKO || s == CROC ? 0.84f : s == TURTLE ? 1.04f : 0.95f;
        if (s == GECKO || s == CROC) for (int v = 1; v >= 0; v--) disc(v == 0 ? k.skin : low, v == 0 ? s == GECKO ? -1.15f : -0.9f : s == GECKO ? 1.9f : 1.6f, s == GECKO ? -1.15f : -1.75f, s == GECKO ? 1.25f : 1.02f);
        blob(low, -2.7f * slim, -0.1f, -1.8f * slim, -1.95f * flat, 0.3f, -2.45f * flat, 2.05f * slim, -1.8f * flat, 2.7f * slim, -0.1f, 2.3f * slim, 1.3f, 0.8f, 2.1f, -1.2f, 2, -2.5f * slim, 1.1f);
        blob(k.skin, -2.6f * slim, -0.1f, -1.8f * slim, -1.9f * flat, 0.2f, -2.4f * flat, 1.7f * slim, -1.75f * flat, 2.3f * slim, -0.1f, 1.8f * slim, 1.1f, 0.4f, 1.8f, -1.2f, 1.75f, -2.4f * slim, 1);
        if (s == FRILLED || s == IGUANA || s == HORNED) blob(mix(k.skin, k.belly, 0.45f), -2.35f, 0.7f, -1.2f, 0.7f, -0.3f, 1.4f, -1, 1.85f, -2, 1.6f); // a pale cheek
        if (s == IGUANA && !plain) { disc(low, -1.65f, 0.95f, 0.58f); disc(mix(k.skin, k.belly, 0.7f), -1.7f, 0.91f, 0.44f); }
        // the snout: a pale jaw below, the upper lip over it, and the mouth between them
        if (s == CROC) {
            blob(shade(k.belly), -0.5f, 1, 1.4f, 1.5f, 3.6f, 1.7f, 4.6f, 2, 4.3f, 2.8f, 3, 3, 0.9f, 2.6f, -0.7f, 1.9f);
            blob(k.belly, -0.5f, 0.9f, 1.4f, 1.4f, 3.6f, 1.6f, 4.3f, 1.95f, 3.9f, 2.5f, 2.8f, 2.65f, 0.9f, 2.3f, -0.6f, 1.7f);
            blob(low, -0.8f, 0, 0.8f, -0.9f, 2.4f, -0.5f, 3.7f, 0.2f, 4.9f, 0.7f, 5.1f, 1.6f, 4.2f, 2.15f, 2.8f, 2, 0.8f, 1.8f, -0.8f, 1.3f);
            blob(top, -0.8f, 0, 0.7f, -0.8f, 2, -0.4f, 3.3f, 0.2f, 4.4f, 0.6f, 4.5f, 1.3f, 3.7f, 1.75f, 2.5f, 1.65f, 0.7f, 1.5f, -0.8f, 1.1f);
            if (!plain) {
                for (int i = 0; i < 6; i++) { float x = -0.2f + 0.78f * i, y = 1.42f + 0.11f * i + (i == 5 ? -0.1f : 0); poly(WHITE, x - 0.26f, y, x + 0.28f, y + 0.06f, x + 0.03f, y + 0.68f); }
                for (int v = 0; v < 2; v++) { disc(low, 3.5f + 0.95f * v, 0.45f + 0.16f * v, 0.36f); disc(edge, 3.55f + 0.95f * v, 0.43f + 0.16f * v, 0.18f); }
                if (fine) for (int i = 0; i < 3; i++) line(low, 0.9f + 0.75f * i, 0.05f + 0.22f * i, 1.4f + 0.75f * i, 0.6f + 0.16f * i, 0.14f);
            }
        } else {
            float mx = s == TURTLE ? 0.95f : s == GECKO ? 0.75f : 1.05f, my = s == GECKO ? 0.75f : 0.95f, rx = s == GECKO ? 1.95f : s == IGUANA || s == FRILLED ? 1.5f : s == SNAKE ? 1.35f : s == TURTLE ? 1.15f : 1.4f, ry = s == IGUANA || s == FRILLED ? 1.12f : s == SNAKE ? 0.98f : 0.92f;
            oval(shade(k.belly), mx + 0.08f, my + 0.5f, rx * 0.98f, ry * 0.95f);
            oval(k.belly, mx - 0.08f, my + 0.42f, rx * 0.9f, ry * 0.88f);
            oval(low, mx + 0.1f, my - 0.08f, rx * 1.02f, ry * 0.92f);
            oval(top, mx - 0.06f, my - 0.14f, rx * 0.92f, ry * 0.84f);
            if (s == TURTLE) { // a beak
                blob(mix(k.belly, 0xC8A860, 0.4f), mx - 0.85f, my + 0.1f, mx + 0.05f, my - 0.5f, mx + 0.95f, my + 0.1f, mx + 0.6f, my + 0.72f, mx + 0.12f, my + 1.1f, mx - 0.45f, my + 0.7f);
                if (fine) line(edge, mx - 0.75f, my + 0.42f, mx + 0.85f, my + 0.42f, 0.15f);
            }
            if (!plain) {
                if (s != TURTLE) arc(edge, mx, my - 0.1f, rx * 0.98f, ry * 0.92f, 0.2f, 12, 156);
                for (int v = -1; v <= 1; v += 2) disc(edge, mx + 0.1f + 0.42f * v, my - (s == TURTLE ? 0.12f : 0.42f), 0.15f);
            }
            float tongue = (time * 0.55f + k.beat) % 1;
            if (!plain && tongue < 0.22f && s != TURTLE) { // tasting the air
                float t = 1.5f * sin(tongue / 0.22f * 180), x = mx + 0.35f, y = my + ry * 0.8f;
                line(0xD84A5C, x, y, x + 0.45f * t, y + t, 0.24f);
                line(0xD84A5C, x + 0.45f * t, y + t, x + 0.45f * t - 0.2f, y + t + 0.5f, 0.16f);
                line(0xD84A5C, x + 0.45f * t, y + t, x + 0.45f * t + 0.55f, y + t + 0.4f, 0.16f);
            }
        }
        if (!plain && fine) { // scales over the brow and down the cheek
            if (s != TURTLE) for (int i = 0; i < 5; i++) disc(k.mark, -0.75f + 0.55f * i, -1.62f * flat - (i == 2 ? 0.3f : i % 2 == 1 ? 0.2f : 0) + (s == CROC ? 0.75f : 0), i == 2 ? 0.22f : 0.17f);
            if (s != IGUANA) for (int i = 0; i < 4; i++) disc(k.mark, -2.05f * slim + 0.42f * (i % 2) + 0.1f * (i / 2), 0.35f + 0.5f * (i / 2) + 0.2f * (i % 2), 0.17f);
            if (s == TURTLE) for (int i = 0; i < 3; i++) line(mix(k.skin, k.belly, 0.6f), -2.2f + 0.1f * i, 0.4f + 0.42f * i, -0.9f, 0.55f + 0.38f * i, 0.17f);
        }
        if (s == GECKO && k.pattern > 1 && !plain) line(k.mark, -2.6f, 0.1f, -1.7f, -0.35f, 0.42f);
        if (s == CHAMELEON) for (int v = 1; v >= 0; v--) { // two turrets, each looking where it likes
            float x = v == 0 ? -0.75f : 2, r = v == 0 ? 1.18f : 0.98f, a = time * (v == 0 ? 0.9f : 1.3f) + k.beat * (1 + v), gx = 0.32f * (float) Math.sin(a), gy = 0.24f * (float) Math.cos(a * 0.7f);
            disc(v == 0 ? low : edge, x, -0.6f, r);
            disc(mix(v == 0 ? top : k.skin, k.belly, 0.3f), x - 0.05f, -0.66f, r * 0.84f);
            if (fine) arc(low, x + gx * 0.5f, -0.66f + gy * 0.5f, r * 0.6f, r * 0.6f, 0.13f, 0, 360);
            disc(INK, x + gx, -0.66f + gy, 0.64f);
            if (fine) { disc(k.eye, x + gx, -0.66f + gy, 0.52f); disc(INK, x + gx, -0.66f + gy, 0.29f); light(0xFFFFFF, 0.95f); c.drawCircle(x + gx - 0.12f, -0.8f + gy, 0.1f, p); }
        }
        else if (s == GECKO) slits(k, -1.1f, 1.95f, -1, 0.92f, time);
        else if (s == CROC) slits(k, -0.85f, 1.6f, -1.7f, 0.68f, time);
        else slits(k, s == SNAKE ? -0.75f : -0.65f, s == SNAKE ? 1.6f : 1.75f, s == TURTLE ? -0.5f : -0.6f, s == TURTLE ? 0.7f : 0.72f, time);
        if (!plain && (s == HORNED || s == IGUANA || s == FRILLED || s == SNAKE)) { // a stern brow, but a kind one
            line(low, -1.5f, -1.42f, -0.05f, -1.2f, 0.26f);
            line(edge, 1.15f, -1.2f, 2.3f, -1.4f, 0.24f);
        }
    }

    private static void aquatic(Look k, float time) {
        int s = k.sub, low = shade(k.skin);
        float sway = (float) Math.sin(time * 1.8f + k.beat);
        if (s == AXOLOTL) for (int v = -1; v <= 1; v += 2) for (int i = 0; i < 3; i++) { // feathery gills
            float a = (v < 0 ? 180 : 0) + v * (-34 + 26 * i) + 3 * sway;
            limb(k.mark, 1.8f * cos(a), 1.8f * sin(a), 0.42f, 4.2f * cos(a), 4.2f * sin(a), 0.18f);
            if (fine) for (int j = 0; j < 3; j++) line(bright(k.mark), (2.6f + 0.6f * j) * cos(a), (2.6f + 0.6f * j) * sin(a), (3 + 0.6f * j) * cos(a - 9), (3 + 0.6f * j) * sin(a - 9), 0.24f);
        }
        if (s == REEF) { // a fin like a crown, and fins for ears
            poly(shade(k.mark), 1.6f, -2, 0.8f, -4.6f, -1, -4.9f, -3, -3.9f, -4, -1.8f, -2.3f, -0.4f);
            poly(k.mark, 1, -2, 0.5f, -4.3f, -1, -4.6f, -2.8f, -3.7f, -2, -1);
            if (fine) for (int i = 0; i < 4; i++) line(mix(k.mark, WHITE, 0.45f), 0.4f - 0.75f * i, -2.1f + 0.3f * i, 0.4f - 1.05f * i, -4.3f + 0.45f * i, 0.16f);
        }
        if (s == ANGLER) { // its lamp
            arc(low, 1.5f, -2.6f, 2, 2.4f, 0.34f, 180, 130);
            float on = 0.75f + 0.25f * (float) Math.sin(time * 3 + k.beat);
            glow(0x8CF0D8, 2.9f, -4.4f, 2.6f, 0.75f * on);
            light(0xE4FFF4, 1);
            c.drawCircle(2.9f, -4.4f, 0.55f, p);
        }
        float n = s == DOLPHIN ? 1.7f : s == SHARK ? 1.1f : s == ORCA ? 0.7f : 0.1f;
        blob(low, -2.8f, 0, -1.8f, -2.2f, 0.8f, -2.5f, 2.3f, -1.4f, 2.6f + n * 0.4f, 0.3f, 1.7f, 1.9f, -0.4f, 2.4f, -2.4f, 1.7f);
        blob(k.skin, -2.75f, 0, -1.8f, -2.1f, 0.7f, -2.4f, 2, -1.3f, 2.1f, 0.2f, 1.2f, 1.6f, -0.4f, 2.1f, -2.3f, 1.6f);
        if (s == DOLPHIN) { blob(low, 1, 0.1f, 2.6f, 0, 4.2f, 0.6f, 4.1f, 1.2f, 2.4f, 1.6f, 0.8f, 1.7f); blob(k.belly, 0.4f, 1, 2.4f, 0.95f, 4, 1.05f, 2.4f, 1.65f, 0.2f, 2.1f, -1, 1.9f); }
        else if (s == SHARK) { blob(k.skin, 1, -1.9f, 2.4f, -1.2f, 4.1f, -0.2f, 2.6f, 0.4f, 1, 0.3f); blob(k.belly, -0.8f, 1.6f, 0.6f, 0.4f, 2.8f, 0.25f, 2.5f, 1.4f, 0.8f, 2.1f); }
        else if (s == ANGLER) blob(shade(low), -1, 0.7f, 1, 0.4f, 2.9f, 0.5f, 2.7f, 2, 0.6f, 2.5f, -0.8f, 2);
        else blob(k.belly, -1.3f, 1.4f, 0.4f, 0.4f, 2.3f, 0.5f, 2.2f, 1.4f, 0.9f, 2.1f, -0.6f, 2.1f);
        if (!plain) {
            if (s == SHARK || s == ANGLER) {
                line(0x3C2028, 0.1f, 1.15f, 2.6f, 0.85f, 0.4f);
                for (int i = 0; i < 4; i++) { poly(WHITE, 0.4f + 0.6f * i, 0.98f, 0.85f + 0.6f * i, 0.95f, 0.62f + 0.6f * i, s == ANGLER ? 1.9f : 1.5f); if (s == ANGLER) poly(WHITE, 0.6f + 0.55f * i, 1.7f, 1 + 0.55f * i, 1.65f, 0.8f + 0.55f * i, 0.9f); }
            } else if (s != WALRUS) arc(shade(shade(k.skin)), s == DOLPHIN ? 2.2f : 1.1f, 0.75f, s == DOLPHIN ? 1.5f : 0.9f, 0.6f, 0.2f, 20, 130);
            if (s < SEAL) for (int i = 0; i < 3; i++) line(s == ANGLER ? shade(low) : low, -1.7f + 0.42f * i, 0.5f, -1.9f + 0.42f * i, 1.6f, 0.2f); // gills
            if (s == ORCA) oval(k.belly, -0.9f, -0.95f, 0.95f, 0.5f);
            if (s == REEF) { if (k.style == 0) { line(k.mark, -0.5f, -2.2f, -0.7f, 1.5f, 0.5f); line(k.mark, 1.9f, -1.4f, 1.8f, 0.6f, 0.4f); } if (fine) for (int i = 0; i < 6; i++) arc(low, -2 + 0.7f * (i % 3), -1.1f + 0.6f * (i / 3), 0.3f, 0.26f, 0.14f, 0, 180); }
            if (s == SEAL && k.style > 0) for (int i = 0; i < 5; i++) disc(k.mark, -2 + 0.62f * i, -1.1f - 0.5f * (i % 2) - 0.12f * i, 0.24f);
        }
        if (s == REEF) poly(k.mark, -1.9f, -0.2f, -4, -1.2f + 0.3f * sway, -3.6f, 0.2f, -4, 1.4f + 0.2f * sway, -1.9f, 0.9f);
        if (s == ORCA) eyes(k, 0.4f, 1.8f, 0, 0.42f, time, false);
        else eyes(k, -0.4f, s == SHARK ? 1.75f : 1.6f, -0.45f, s == SEAL ? 0.78f : s == AXOLOTL || s == ANGLER ? 0.5f : 0.62f, time, s == REEF);
        if (s == SEAL || s == WALRUS) {
            if (s == WALRUS) for (int v = 0; v < 2; v++) poly(v == 0 ? 0xF4EEDC : 0xD0C8B0, 0.4f + 1.15f * v, 1.3f, 1.1f + 1.15f * v, 1.3f, 0.75f + 1.2f * v, 4.5f);
            for (int v = 0; v < 2; v++) disc(v == 0 ? k.belly : shade(k.belly), 0.6f + 1.05f * v, 0.95f, s == WALRUS ? 0.95f : 0.7f);
            oval(0x2C2226, 1.15f, 0.35f, 0.5f, 0.33f);
            if (fine) for (int i = 0; i < 3; i++) { glaze(WHITE, 0.75f); line(0.3f, 0.9f + 0.25f * i, -1.7f, 0.9f + 0.6f * i, 0.1f); glaze(WHITE, 0.75f); line(1.9f, 0.9f + 0.25f * i, 3.7f, 0.8f + 0.6f * i, 0.1f); }
        }
    }

    // ---------------------------------------------------------------- what they carry, and their young

    /** in a hand (or a tail) at (x, y) */
    private static void carried(Look k, int item, float x, float y, float time) {
        switch (item) {
            case ORBS -> LynxArt.staff(k, x, y, time);
            case SPEAR -> { line(WOOD, x - 0.5f, y + 7.2f, x + 0.6f, y - 9, 0.5f); poly(k.age < 1 ? 0x9AA0A8 : k.age < 3 ? 0xD08A4C : STEEL, x + 0.05f, y - 8.8f, x + 0.75f, y - 11.8f, x + 1.25f, y - 8.8f); if (fine) line(0xB4583C, x + 0.15f, y - 8.3f, x + 1.05f, y - 8.3f, 0.5f); }
            case STAFF -> { line(WOOD, x, y + 7, x + 0.3f, y - 7.6f, 0.6f); arc(WOOD, x + 1.2f, y - 7.6f, 1, 1, 0.5f, 180, 230); }
            case BASKET -> { arc(WOOD, x, y + 1.6f, 1.5f, 1.6f, 0.32f, 180, 180); for (int i = 0; i < 3; i++) disc(i == 1 ? 0xE0A83C : 0xC8503C, x - 0.9f + 0.9f * i, y + 1.5f, 0.6f); poly(0xB88A50, x - 1.9f, y + 1.6f, x + 1.9f, y + 1.6f, x + 1.4f, y + 3.7f, x - 1.4f, y + 3.7f); if (fine) line(0x8A6034, x - 1.7f, y + 2.5f, x + 1.7f, y + 2.5f, 0.22f); }
            case BOOK -> { soft(0xF0E8D4, x - 0.7f, y - 1.6f, x + 1.6f, y + 1.1f, 0.15f); soft(k.trim == WHITE ? 0x8E2F3C : k.trim, x - 0.9f, y - 1.7f, x + 1.2f, y + 1.2f, 0.2f); if (fine) box(GOLD, x - 0.4f, y - 1, x + 0.7f, y - 0.7f); }
            case LANTERN -> { float on = 0.85f + 0.15f * (float) Math.sin(time * 9 + k.beat); int warm = k.age > 7 ? 0x8CE8FF : 0xFFC860; glow(warm, x, y + 2, 4.4f, (0.35f + 0.45f * dark) * on); line(DARK, x, y, x, y + 0.9f, 0.3f); soft(DARK, x - 0.95f, y + 0.8f, x + 0.95f, y + 3.2f, 0.3f); light(warm, 1); c.drawRect(x - 0.6f, y + 1.2f, x + 0.6f, y + 2.8f, p); }
            case TABLET -> { soft(DARK, x - 0.6f, y - 2.1f, x + 1.5f, y + 1.2f, 0.25f); light(0x7FDCFF, 0.95f); c.drawRect(x - 0.35f, y - 1.8f, x + 1.25f, y + 0.8f, p); if (fine) { light(WHITE, 0.9f); line(x - 0.1f, y - 1.2f, x + 0.9f, y - 1.2f, 0.2f); line(x - 0.1f, y - 0.6f, x + 0.6f, y - 0.6f, 0.2f); } }
            case HAMMER -> { line(WOOD, x, y + 1.6f, x + 0.3f, y - 3.2f, 0.5f); soft(MID, x - 1, y - 4.3f, x + 1.7f, y - 2.8f, 0.2f); box(STEEL, x - 0.9f, y - 4.2f, x + 1.5f, y - 3.6f); }
            case JAR -> { blob(0xA85C38, x - 0.7f, y - 1.8f, x + 0.7f, y - 1.8f, x + 1.5f, y - 0.2f, x + 0.8f, y + 1.3f, x - 0.8f, y + 1.3f, x - 1.5f, y - 0.2f); soft(0xC87A4C, x - 0.95f, y - 2.3f, x + 0.95f, y - 1.6f, 0.2f); if (fine) line(0xF0D8A8, x - 1.35f, y - 0.4f, x + 1.35f, y - 0.4f, 0.32f); }
            case FLOWER -> { line(0x4C8A4C, x, y + 1.2f, x + 0.3f, y - 2.4f, 0.26f); for (int i = 0; i < 5; i++) disc(k.trim == GOLD ? 0xE86A8A : k.trim, x + 0.3f + 0.62f * cos(72 * i), y - 2.8f + 0.62f * sin(72 * i), 0.5f); disc(0xF6D45C, x + 0.3f, y - 2.8f, 0.42f); }
            case FISH -> { oval(0x8AA8BC, x + 0.4f, y + 1.5f, 0.85f, 1.8f); poly(0x6A889C, x + 0.4f, y + 2.8f, x - 0.6f, y + 4.3f, x + 1.4f, y + 4.3f); disc(INK, x + 0.1f, y + 0.5f, 0.18f); }
            case SEED -> { y -= 1.6f; blob(0x2E2A30, x, y - 2.4f, x + 1.25f, y - 0.2f, x + 0.7f, y + 1.3f, x - 0.7f, y + 1.3f, x - 1.25f, y - 0.2f); if (!plain) for (int i = -1; i <= 1; i++) line(0xE8E0D0, x + 0.12f * i, y - 1.8f, x + 0.58f * i, y + 1, 0.24f); }
            case FRUIT -> { disc(0xB03A34, x, y - 0.4f, 1.15f); disc(0xE05A44, x - 0.2f, y - 0.6f, 0.86f); line(0x5C4028, x, y - 1.4f, x + 0.25f, y - 2.2f, 0.24f); poly(0x5CA85C, x + 0.2f, y - 1.9f, x + 1.4f, y - 2.5f, x + 0.9f, y - 1.6f); }
            default -> { }
        }
    }

    /** the eggs of a people that lays them: in a nest on land, in clear jelly by the water. Nothing for the others */
    static void eggs(Canvas canvas, Paint paint, Look k, float x, float y, float pixels, float time, float night, float alpha) {
        if (!k.eggs) return;
        c = canvas;
        p = paint;
        dark = night;
        fade = alpha;
        fine = pixels >= 44;
        plain = pixels < 22;
        p.setShader(null);
        p.setStyle(Paint.Style.FILL);
        c.save();
        c.translate(x, y);
        c.scale(pixels / 20, pixels / 20);
        p.setColor(at(0, 0.3f));
        rect.set(-4.6f, -0.7f, 4.8f, 1);
        c.drawOval(rect, p);
        if (k.kind == INSECT) { // pearls laid on a leaf
            blob(0x4C7A3C, -4.6f, -0.2f, -2, -1.5f, 2, -1.6f, 5.2f, -0.7f, 2.2f, 0.6f, -2, 0.7f);
            blob(0x6A9C50, -4.4f, -0.3f, -2, -1.5f, 2, -1.6f, 5, -0.8f, 1.6f, 0, -2, 0.1f);
            if (!plain) line(0x9CC078, -4.2f, -0.35f, 4.8f, -0.8f, 0.14f);
            for (int i = 0; i < 12; i++) {
                float ex = (i < 6 ? -2.4f + 0.95f * i : i < 10 ? -1.5f + 0.95f * (i - 6) : -0.5f + 0.95f * (i - 10)), ey = i < 6 ? -1 : i < 10 ? -1.75f : -2.45f;
                disc(shade(mix(k.belly, k.wing[9], 0.2f)), ex, ey, 0.56f);
                if (k.alu) glow(PINK, ex, ey, 1.3f, 0.16f + 0.2f * dark);
                disc(mix(k.belly, k.wing[9], 0.12f), ex - 0.06f, ey - 0.07f, 0.45f);
                if (fine) disc(WHITE, ex - 0.18f, ey - 0.2f, 0.13f);
            }
        } else if (k.kind == AQUATIC || k.kind == REPTILE && (k.sub == FROG || k.sub == NEWT)) {
            for (int i = 0; i < 9; i++) {
                float ex = i < 4 ? -2.6f + 1.75f * i : i < 7 ? -1.8f + 1.75f * (i - 4) : -0.9f + 1.75f * (i - 7), ey = i < 4 ? -0.7f : i < 7 ? -2.1f : -3.4f;
                glaze(mix(k.belly, 0x9CE0E8, 0.5f), 0.62f);
                c.drawCircle(ex, ey, 1.1f, p);
                disc(k.kind == AQUATIC ? k.mark : k.skin, ex + 0.12f * (float) Math.sin(time * 2 + i), ey + 0.1f, 0.44f);
                light(WHITE, 0.8f);
                c.drawCircle(ex - 0.4f, ey - 0.45f, 0.2f, p);
            }
        } else {
            oval(0x6A4A2C, 0, -0.5f, 4.3f, 1.2f);
            for (int i = 0; i < 3; i++) {
                float ex = i == 2 ? 0.1f : -1.7f + 3.6f * i, ey = i == 2 ? -1.6f : -1.9f, tip = i == 2 ? 3 * (float) Math.sin(time * 9) * (((time * 0.35f + k.beat) % 1) < 0.2f ? 1 : 0) : i == 0 ? -10 : 10; // one is about to hatch
                c.save();
                c.translate(ex, ey);
                c.rotate(tip);
                int shell = k.kind != AVIAN ? mix(k.belly, WHITE, 0.45f) : k.sub == BirdArt.CORVID ? 0xA6CCC4 : k.sub == BirdArt.JAY ? 0xCCD0A4 : 0xF4F0E8, speck = k.kind != AVIAN ? k.skin : k.sub == BirdArt.PARROT || k.sub == BirdArt.COCKATOO ? 0xE2DCD0 : 0x7C6650;
                blob(shade(shell), 0, -2.2f, 1.2f, -0.6f, 1.25f, 0.9f, 0, 1.7f, -1.25f, 0.9f, -1.2f, -0.6f);
                blob(shell, -0.15f, -2.1f, 0.8f, -0.6f, 0.75f, 0.8f, -0.2f, 1.5f, -1.2f, 0.8f, -1.1f, -0.6f);
                if (!plain) for (int j = 0; j < 4; j++) disc(speck, -0.7f + 0.45f * j, -0.9f + 0.95f * (j % 3) * 0.8f, 0.22f + 0.05f * (j % 2));
                c.restore();
            }
            for (int i = 0; i < 9; i++) line(i % 2 == 0 ? 0xB08C50 : 0x8A6638, -4 + 0.9f * i, 0.1f - 0.4f * (i % 3), -2.6f + 0.8f * i, -0.8f + 0.5f * (i % 2), 0.42f);
        }
        c.restore();
    }

    // ---------------------------------------------------------------- space suits

    /** one suit for every kind of body: a sleeve for the tail, wings folded into the pack, and a helmet that leaves room for ears, horns and feelers */
    static final class SuitArt {
        private static final int CLOTH = 0xE2E7F0, RING = 0x8791A6, PACK = 0xB4BDCD, BOOT = 0x5A6478;
        /** how far heads go back, forward and up, by kind and sub, from the middle of the head */
        private static final float[][][] HEADS = {
                {{4.2f, 3.4f, 5}},
                {{3.8f, 3.7f, 5.5f}, {3.5f, 2.8f, 4.3f}, {3.3f, 2.8f, 5.2f}, {3.3f, 2.8f, 5.2f}, {3.7f, 5.2f, 7.7f}, {3.5f, 3, 3.3f}, {4.8f, 4, 4.5f}, {4.8f, 4.2f, 6.8f}, {3.5f, 3, 3.3f}, {5, 4.2f, 5.3f},
                        {4.7f, 4, 4.5f}, {3.5f, 3, 3.3f}, {4.2f, 3.8f, 3.5f}, {3.8f, 4, 3}, {5.8f, 4.7f, 7.3f}},
                {{3, 3, 2.5f}, {3.8f, 2.5f, 3.8f}, {4, 4.2f, 2.5f}, {3, 3.2f, 3.2f}, {2.8f, 5, 2.8f}, {3.2f, 2.8f, 4.8f}, {2.7f, 2.3f, 2.7f}, {3.7f, 3.7f, 4}, {4.8f, 4.8f, 4.5f}, {3, 3.2f, 2.2f}},
                {{4, 2.5f, 5}, {2.8f, 4, 2.7f}, {4.5f, 4.2f, 3}, {3, 4.8f, 6}, {2.8f, 3.5f, 2.7f}, {2.8f, 2.8f, 2.7f}, {2.8f, 4.2f, 2.7f}, {2.8f, 3.5f, 2.7f}},
                {{3, 3, 4}},
                {{5.3f, 5.3f, 6.7f}, {5.2f, 5.2f, 8.2f}},
                {{3.8f, 4, 5}},
                {{4.8f, 5.3f, 2.7f}, {3.8f, 3.8f, 5.8f}, {3.7f, 3.5f, 2.7f}, {5.5f, 3.5f, 7.2f}, {3.7f, 3.5f, 5.8f}}};
        private static final float CHIN = 3.1f;

        private static int tint(int rgb, boolean far) { return far ? shade(rgb) : rgb; }

        static void body(Look k, float walk, float beat, float time) {
            float swing = walk * (float) Math.sin(beat), lift = walk * (float) Math.cos(beat), w = k.wide, length = hamster(k) ? 0.64f : 1;
            stride(footA, -1.25f * w, 22 * swing, 30 * Math.max(0, lift), false, length);
            stride(footB, 1.25f * w, -22 * swing, 30 * Math.max(0, -lift), false, length);
            float breath = 0.07f * (float) Math.sin(time * 1.7f + k.beat);
            int mine = mix(k.top, 0xF08A3C, k.kind == ASTRO ? 0 : 0.15f); // the stripes are in the color they like to wear
            c.save();
            c.translate(0, -0.55f - Math.max(footA[7], footB[7]));
            if (k.of != null) MixArt.settle(k);
            if (k.of == null || k.of[MixArt.TAIL] != null) sleeve(k.of == null ? k : k.of[MixArt.TAIL], (float) Math.sin(time * (1.5f + walk) + k.beat));
            boolean wings = k.kind == INSECT || k.kind == AVIAN || k.of != null && k.of[MixArt.BACK] != null;
            soft(shade(PACK), -5.1f * w, wings ? -16.2f : -14.6f, -1.2f, -7.4f, 1.1f);
            soft(PACK, -4.8f * w, wings ? -15.9f : -14.3f, -1.4f, -8, 0.9f);
            if (!plain) {
                box(mine, -4.8f * w, -11.6f, -1.4f, -10.9f);
                disc(0x7CF08A, -4 * w, -9.6f, 0.32f);
            }
            float sh = -13.4f - breath, sx = 2.5f * w;
            arm(w, sx, sh, 12 + 22 * swing, 20 + 26 * swing, mine, true);
            leg(w, footB, mine, true);
            leg(w, footA, mine, false);
            blob(shade(CLOTH), -2.4f * w, -14.7f, -3.3f * w, -12.6f, -2.9f * w, -9.6f, -3 * w, -7.2f, 0, -6.6f, 3 * w, -7.2f, 3 * w, -9.6f, 3.4f * w, -12.6f, 2.4f * w, -14.7f);
            blob(CLOTH, -2.4f * w, -14.5f, -3.2f * w, -12.6f, -2.8f * w, -9.6f, -2.8f * w, -7.5f, -0.3f, -7, 2.2f * w, -7.5f, 2.1f * w, -9.6f, 2.6f * w, -12.6f, 2.1f * w, -14.5f);
            box(RING, -2.85f * w, -8.9f, 2.75f * w, -8.2f);
            if (!plain) {
                soft(PACK, -0.3f, -12.6f, 2.3f, -10.4f, 0.4f); // the panel on the chest
                disc(mine, 0.4f, -11.9f, 0.34f);
                light(0x7CE0F8, 0.95f);
                c.drawRect(1, -12.2f, 1.9f, -11.6f, p);
                box(DARK, 0.1f, -11.1f, 1.9f, -10.8f);
            }
            arm(w, -sx, sh, -12 - 22 * swing, -6 - 15 * swing, mine, false);
            head(k, breath, mine, time);
            c.restore();
        }

        private static void sleeve(Look k, float sway) {
            if (own(ModPeople.TAIL)) return;
            int bands = fine ? RING : 0;
            switch (k.kind) {
                case REPTILE -> { if (k.sub != FROG && k.sub != TURTLE) spine(k, -0.6f, -7.8f, 158, 1.02f, 9 + 3 * sway, 11, 1.7f, 0.5f, CLOTH, bands); }
                case AQUATIC -> spine(k, -0.4f, -8, 160, 1, 6 + 4 * sway, 9, 1.9f * (0.5f + 0.5f * k.wide), 0.9f, CLOTH, bands);
                case INSECT -> spine(k, -1.2f, -8.4f, 142, 0.7f, -3 + 2 * sway, 8, 2.2f, 0.8f, CLOTH, bands);
                case ASTRO -> spine(k, -1.2f, -8, 185, 1, 9 + 3 * sway, 11, 1.3f, 0.8f, CLOTH, bands);
                case ANIMAL -> {
                    boolean bushy = k.sub == FOX || k.sub == WOLF || k.sub == RACCOON || k.sub == PANDA || k.sub == FENNEC || k.sub == SNOW;
                    if (bushy || k.sub == CAT || k.sub == LION || k.sub == MOUSE || k.sub == DOG) spine(k, -1.2f, -8, 188, 0.9f, 8 + 3 * sway, 9, bushy ? 1.2f : 0.75f, bushy ? 1.5f : 0.55f, CLOTH, bands);
                }
                default -> { }
            }
        }

        private static void arm(float wide, float x, float y, float a1, float a2, int mine, boolean far) {
            float w = 0.55f + 0.5f * wide, ex = x + 3.1f * sin(a1), ey = y + 3.1f * cos(a1), hx = ex + 2.7f * sin(a2), hy = ey + 2.7f * cos(a2);
            limb(tint(CLOTH, far), ex, ey, 0.98f * w, hx, hy, 0.86f * w);
            limb(tint(CLOTH, far), x, y, 1.2f * w, ex, ey, w);
            if (!plain) {
                line(tint(RING, far), ex - 0.9f * w, ey, ex + 0.9f * w, ey, 0.4f);
                line(tint(mine, far), x + 1.5f * sin(a1) - w, y + 1.5f * cos(a1), x + 1.5f * sin(a1) + w, y + 1.5f * cos(a1), 0.55f);
            }
            disc(tint(BOOT, far), hx, hy + 0.35f, 0.95f * w);
        }

        private static void leg(float wide, float[] f, int mine, boolean far) {
            float w = 0.55f + 0.45f * wide, x = f[6], y = f[7];
            limb(tint(CLOTH, far), f[0], f[1], 1.5f * w, f[2], f[3], 1.2f * w);
            shank(tint(CLOTH, far), f[2], f[3], 1.2f * w, f[4], f[5], 1.05f * w);
            if (!plain) line(tint(RING, far), f[2] - 1.1f * w, f[3], f[2] + 1.1f * w, f[3], 0.4f);
            limb(tint(BOOT, far), x, y - 1.2f, 1.1f * w, x, y - Math.max(0, w - 0.5f), w);
            blob(tint(BOOT, far), x - 1.1f, y - 0.6f, x + 0.5f, y - 0.8f, x + 2.1f, y - 0.05f, x + 2.1f, y + 0.55f, x - 1, y + 0.55f);
            if (!plain) line(tint(mine, far), x - 1.05f * w, y - 1.9f, x + 1.05f * w, y - 1.9f, 0.4f);
        }

        private static void head(Look k, float breath, int mine, float time) {
            if (k.of != null) MixArt.enter(k.of[MixArt.HEAD]);
            boolean made = own(ModPeople.HEAD);
            float[] of = k.of != null ? MixArt.room(k) : made ? new float[]{5, 5, 6} : HEADS[k.kind][Math.min(k.sub, HEADS[k.kind].length - 1)];
            if (k.of != null) MixArt.headOn(k.of[MixArt.HEAD], breath); else headAt(k, breath);
            float less = Math.min(1, Math.min(9.6f / (of[0] + of[1]), 9 / (of[2] + CHIN))); // long ears and wide feelers: a little smaller, not a balloon
            c.scale(less, less, 0, CHIN);
            float l = -of[0] - 0.6f, r = of[1] + 0.6f, t = -of[2] - 0.7f, round = Math.min((r - l) / 2, (CHIN - t) / 2);
            light(mix(0x9CD0F0, 0x2A4468, Math.min(1, dark)), 0.38f);
            rect.set(l, t, r, CHIN + 0.4f);
            c.drawRoundRect(rect, round, round, p);
            c.save();
            c.clipRect(l, t, r, CHIN); // a beard stays in there
            if (k.of != null) {
                k.of[MixArt.HEAD].hat = 0;
                MixArt.face(k, time);
                MixArt.enter(null);
            } else {
                int hat = k.hat;
                k.hat = 0;
                if (k.kind == HUMAN && !own(ModPeople.HEAD_BEHIND) && !made) hairBehind(k);
                parts(k, ModPeople.HEAD_BEHIND, time, false);
                if (!made) PeopleArt.head(k, time);
                parts(k, ModPeople.HEAD, time, false);
                k.hat = hat;
            }
            c.restore();
            light(0xCDE8FA, 0.14f);
            rect.set(l, t, r, CHIN + 0.4f);
            c.drawRoundRect(rect, round, round, p);
            p.setStyle(Paint.Style.STROKE);
            p.setStrokeWidth(plain ? 0.6f : 0.4f);
            light(0xE4F2FC, 0.85f);
            c.drawRoundRect(rect, round, round, p);
            if (!plain) { // light on the glass
                p.setStrokeWidth(0.55f);
                light(0xFFFFFF, 0.7f);
                rect.set(l + 0.9f, t + 0.9f, l + 0.9f + 2 * round, t + 0.9f + 2 * round);
                c.drawArc(rect, 190, 55, false, p);
            }
            p.setStyle(Paint.Style.FILL);
            soft(shade(RING), -3, CHIN - 0.5f, 3, CHIN + 1, 0.6f);
            soft(mine, -2.8f, CHIN - 0.4f, 2.8f, CHIN + 0.3f, 0.4f);
            c.restore();
        }
    }

    // ---------------------------------------------------------------- mixed from any of them

    /**
     * Someone put together from anyone: each region of the body is another person's (Look.of), and parts are stuck on
     * wherever they were dropped (Look.stuck). The clothes, the build and the age are the whole person's own.
     */
    static final class MixArt {
        static final int HEAD = 0, BODY = 1, NEAR = 2, FAR = 3, LEGS = 4, TAIL = 5, BACK = 6;
        static final String[] REGIONS = {"Head", "Body", "Near arm", "Far arm", "Legs", "Tail", "Back"};
        /** heads with no face of their own, to build one on; a head's kind is then CUSTOM and this its sub */
        static final String[] PLAIN = {"Round", "Egg", "Tall", "Square", "Bean", "Wedge", "Wide"};

        /** how the numbers of each stuck part lie in Look.stuck. Places and sizes are in hundredths */
        static final int PART = 0, PLACE = 1, X = 2, Y = 3, SIZE = 4, TURN = 5, COLOR = 6, FLAGS = 7, EACH = 8, MOST = 40;
        static final int PAIR = 1, BEHIND = 2, FLIP = 4;
        /** where parts can be: on the head, the body, a forearm or a shin */
        static final String[] PLACES = {"Head", "Body", "Near arm", "Far arm", "Near leg", "Far leg"};
        /** the line a pair is mirrored at: people are seen a little from the side */
        private static final float[] AXIS = {0.55f, 0.2f, 0, 0, 0, 0};
        /** colors below 0 follow the person's own */
        static final String[] TONES = {"Skin", "Pale parts", "Markings", "Hair", "Eyes", "Glow"};

        static boolean has(Look k, int region) { return k.of != null && k.of[region] != null; }

        static int tone(Look k, int color) {
            return switch (color) { case -1 -> k.skin; case -2 -> k.belly; case -3 -> k.mark; case -4 -> k.hair; case -5 -> k.eye; case -6 -> k.glow; default -> color & 0xFFFFFF; };
        }

        /** everything they are made of wears the same clothes at the same age */
        static void settle(Look k) {
            for (int i = 0; i < k.of.length; i++) {
                Look d = k.of[i];
                if (d == null) continue;
                d.age = k.age; d.child = k.child; d.wide = k.wide; d.tall = 1; d.beat = k.beat;
                d.top = k.top; d.legs = k.legs; d.trim = k.trim; d.leather = k.leather;
                d.bodice = k.bodice == LynxArt.ARMOR && d.kind != ASTRO ? LONG : k.bodice;
                d.hem = d.kind == ASTRO && i == BODY && (k.hem == ROBE || k.hem == SHORTS) ? TROUSERS : k.hem;
                d.extra = k.extra;
                d.item = 0;
                d.shoes = k.shoes && i == LEGS;
                d.hat = i == HEAD ? k.hat : 0;
            }
        }

        private static void enter(Look d) {
            folk = d == null || d.people == null ? null : ModPeople.folk(d.people);
            if (folk != null) { most = folk.parts(d); more = folk.extra(d.visitor); }
        }

        static void body(Look k, float walk, float beat, float time) {
            settle(k);
            Look[] o = k.of;
            Look legs = o[LEGS], body = o[BODY], head = o[HEAD];
            float swing = walk * (float) Math.sin(beat), lift = walk * (float) Math.cos(beat), w = k.wide, down;
            boolean machine = legs.kind == ROBOT, digit = machine ? legs.legKind == 2 : legs.digit;
            float hip = machine ? 1.4f : legs.kind == ASTRO ? 1.75f : 1.15f, stride = machine ? 22 : 25, bend = machine ? 30 : 34, length = hamster(legs) ? 0.64f : 1;
            stride(footA, -hip * w, stride * swing, bend * Math.max(0, lift), digit, length);
            stride(footB, hip * w, -stride * swing, bend * Math.max(0, -lift), digit, length);
            if (machine && (legs.legKind == 3 || legs.legKind == 4)) down = 0.05f * (float) Math.sin(beat * 3) * walk;
            else if (machine && legs.legKind == 5) down = -0.9f + 0.35f * (float) Math.sin(time * 2.4f + k.beat);
            else down = -0.55f - Math.max(footA[7], footB[7]);
            float breath = 0.07f * (float) Math.sin(time * 1.7f + k.beat);
            c.save();
            c.translate(0, down);
            frame(1, 0, down, 1, 0);
            stuck(k, 1, true, time);
            if ((k.extra & CLOAK) != 0) cloak(k, swing, time);
            Look b = o[BACK];
            enter(b);
            if (b != null) {
                if (b.kind == ROBOT) RobotArt.pack(b, time);
                else if (b.kind == INSECT) MothArt.wings(b, walk, time);
                else if (b.kind == REPTILE) shell(b);
                else if (folk != null) parts(b, ModPeople.BEHIND, time, false);
            }
            enter(null);
            Look t = o[TAIL];
            if (t != null && t.kind != ASTRO) tail(t, time, walk);
            boolean metal = body.kind == ROBOT;
            float sh = -13.5f - breath, sx = metal ? (body.body == 4 ? 2.2f : body.body == 2 ? 3.3f : 2.9f) * w : 2.45f * w;
            boolean holds = k.item != 0 && !k.child && o[FAR] != null;
            float a1 = holds ? 14 + 5 * swing : 12 + 24 * swing, a2 = holds ? 62 + 5 * swing : 18 + 28 * swing;
            float open = o[FAR] != null && o[FAR].kind == AVIAN ? Math.max(0, o[FAR].spread) : 0;
            if (open > 0 && !holds) { a1 += (98 + 4 * breath - a1) * open; a2 += (116 + 40 * breath - a2) * open; }
            reach(k, o[FAR], sx, sh, a1, a2, true, holds ? k.item : 0, time, down);
            if (k.arms) low(o[FAR], sx * 0.8f, sh + 2.7f, 26 + 8 * swing, 64 + 8 * swing, true, time);
            enter(legs);
            if (machine) RobotArt.legs(legs, walk, time);
            else { leg(legs, footB, true); leg(legs, footA, false); }
            enter(null);
            for (int i = 1; i >= 0; i--) {
                float[] f = i == 1 ? footB : footA;
                float turn = (float) Math.toDegrees(Math.atan2(f[4] - f[2], f[5] - f[3]));
                on(k, 4 + i, f[2], f[3], turn, time, down);
            }
            if (t != null && t.kind == ASTRO) tail(t, time, walk); // over the hip
            enter(head);
            headOn(head, breath);
            if (head.kind == HUMAN && folk == null) hairBehind(head);
            parts(head, ModPeople.HEAD_BEHIND, time, false);
            enter(null);
            frame(0, headX, down + headY, headBig, 0);
            stuck(k, 0, true, time);
            c.restore();
            if (b != null && b.kind == AQUATIC) { // the fin on their back
                poly(shade(b.skin), -1.6f * w, -13.8f, -3.4f * w, -13.3f, -6 * w, -13.9f, -4.7f * w, -11.6f, -4.4f * w, -9.4f, -1.6f * w, -9.4f);
                poly(b.skin, -1.6f * w, -13.6f, -3.4f * w, -13.1f, -5.7f * w, -13.7f, -4.1f * w, -11.6f, -3.6f * w, -10, -1.6f * w, -10);
            }
            enter(body);
            if (metal) { limb(body.metal2, 0.1f, -13.4f, 1, 0.3f, -15.4f, 0.95f); RobotArt.trunk(body, w, 0, time); over(k, w, -14.2f - breath, 2.75f * w); }
            else if (body.kind == ASTRO) LynxArt.torso(body, w, breath, swing, time);
            else torso(body, w, breath, swing);
            parts(body, ModPeople.TORSO, time, false);
            enter(null);
            stuck(k, 1, false, time);
            if (k.arms) low(o[NEAR], -sx * 0.62f, sh + 2.9f, 14 - 10 * swing, 74 - 8 * swing, false, time);
            float b1 = -13 - 24 * swing, b2 = -7 - 16 * swing;
            open = o[NEAR] != null && o[NEAR].kind == AVIAN ? Math.max(0, o[NEAR].spread) : 0;
            if (open > 0) { b1 += (-98 - 4 * breath - b1) * open; b2 += (-116 - 40 * breath - b2) * open; }
            reach(k, o[NEAR], -sx, sh, b1, b2, false, 0, time, down);
            enter(head);
            headOn(head, breath);
            if (head.kind == CUSTOM) blank(head);
            else if (head.kind == ROBOT) RobotArt.head(head, time);
            else {
                head.talks = k.talks;
                if (!own(ModPeople.HEAD)) PeopleArt.head(head, time);
                head.talks = false;
            }
            crowned(head, time);
            enter(null);
            stuck(k, 0, false, time);
            c.restore();
            c.restore();
        }

        /** how far a head and what is stuck on it go back, forward and up */
        static float[] room(Look k) {
            Look d = k.of[HEAD];
            float[] of = own(ModPeople.HEAD) ? new float[]{5, 5, 6} : d.kind == CUSTOM ? new float[]{3.2f, 3.4f, 4.2f} : d.kind == ROBOT ? new float[]{4, 4, 5.8f} : SuitArt.HEADS[d.kind][Math.min(d.sub, SuitArt.HEADS[d.kind].length - 1)].clone();
            int[] s = k.stuck;
            if (s != null) for (int i = 0; i + EACH <= s.length; i += EACH) {
                if (s[i + PLACE] != 0) continue;
                float size = s[i + SIZE] / 100f, r = RADIUS[s[i]] * size * 0.8f, x = s[i + X] / 100f + (Math.abs(s[i + TURN]) < 45 ? across(s[i]) * size : 0), y = s[i + Y] / 100f + (Math.abs(s[i + TURN]) < 45 ? MIDDLE[s[i]] * size : 0);
                of[0] = Math.max(of[0], r - x);
                of[1] = Math.max(of[1], r + x);
                if ((s[i + FLAGS] & PAIR) != 0) of[0] = Math.max(of[0], r + x - 2 * AXIS[0]);
                of[2] = Math.max(of[2], r - y);
            }
            for (int i = 0; i < 3; i++) of[i] = Math.min(9, of[i]);
            return of;
        }

        /** their head alone, where headOn has put it */
        static void face(Look k, float time) {
            Look head = k.of[HEAD];
            if (head.kind == HUMAN && folk == null) hairBehind(head);
            parts(head, ModPeople.HEAD_BEHIND, time, false);
            stuck(k, 0, true, time);
            if (head.kind == CUSTOM) blank(head);
            else if (head.kind == ROBOT) RobotArt.head(head, time);
            else if (!own(ModPeople.HEAD)) PeopleArt.head(head, time);
            parts(head, ModPeople.HEAD, time, false);
            stuck(k, 0, false, time);
        }

        private static float headX, headY, headBig;

        /** as headAt and a robot's middle, and remembers where that is */
        private static void headOn(Look d, float breath) {
            boolean robot = d.kind == ROBOT;
            float up = (d.kind == REPTILE && d.sub == SNAKE ? 0.9f : 0) + (d.child ? 0.7f : 0) * 1.42f;
            headBig = robot ? d.skull * (d.child ? 1.3f : 1) : (d.child ? 1.42f : 1.08f) * (hamster(d) ? 1.2f : fennec(d) ? 1.14f : 1);
            headX = robot ? 0.2f : 0.35f;
            headY = robot ? -14.6f - breath - 2.1f * headBig : -16.9f - breath - up - (hamster(d) ? 0.3f * headBig : 0);
            c.save();
            c.translate(headX, headY);
            c.scale(headBig, headBig);
        }

        private static void reach(Look k, Look d, float x, float y, float a1, float a2, boolean far, int item, float time, float down) {
            float ex = x + 3.1f * sin(a1), ey = y + 3.1f * cos(a1);
            if (d != null) {
                enter(d);
                if (d.kind == ROBOT) {
                    if (item != 0) carried(k, item, ex + 2.9f * sin(a2) + 0.2f, ey + 2.9f * cos(a2), time);
                    RobotArt.arm(d, d.armA, d.handA, x, y, a1, a2, far, time);
                } else {
                    if (item == ORBS) d.metal2 = k.metal2;
                    arm(d, x, y, a1, a2, far, item, time);
                }
                enter(null);
            }
            on(k, far ? 3 : 2, ex, ey, a2, time, down);
        }

        private static void low(Look d, float x, float y, float a1, float a2, boolean far, float time) {
            if (d == null) return;
            c.save();
            c.scale(0.76f, 0.76f, x, y);
            enter(d);
            if (d.kind == ROBOT) RobotArt.arm(d, d.armA, d.handA, x, y, a1, a2, far, time); else arm(d, x, y, a1, a2, far, 0, time);
            enter(null);
            c.restore();
        }

        /** the parts on a limb: (0, 0) is its joint and +y goes along it */
        private static void on(Look k, int place, float x, float y, float turn, float time, float down) {
            frame(place, x, y + down, 1, -turn);
            c.save();
            c.translate(x, y);
            c.rotate(-turn);
            stuck(k, place, true, time);
            stuck(k, place, false, time);
            c.restore();
        }

        // where each place was when it was last drawn, so that parts can be picked up on the screen

        private static final float[][] made = new float[6][4], frames = new float[6][4];
        private static float madeX, madeY, madeS, standX, standY, standS;
        private static boolean madeLeft, standLeft;

        /** the one just drawn is the one on the screen; small pictures drawn after it don't count */
        static void hold() {
            for (int i = 0; i < made.length; i++) System.arraycopy(made[i], 0, frames[i], 0, 4);
            standX = madeX; standY = madeY; standS = madeS; standLeft = madeLeft;
        }

        static void stand(float x, float y, float s, boolean left) { madeX = x; madeY = y; madeS = s; madeLeft = left; }
        private static void frame(int place, float x, float y, float big, float turn) { float[] f = made[place]; f[0] = x; f[1] = y; f[2] = big; f[3] = turn; }
        static float unit(int place) { return standS * frames[place][2]; }
        static float turn(int place) { return frames[place][3]; }
        static float axis(int place) { return AXIS[place]; }

        static float[] toScreen(int place, float x, float y) {
            float[] f = frames[place];
            float bx = f[0] + f[2] * (x * cos(f[3]) - y * sin(f[3])), by = f[1] + f[2] * (x * sin(f[3]) + y * cos(f[3]));
            return new float[]{standX + (standLeft ? -standS : standS) * bx, standY + standS * by};
        }

        static float[] toPlace(int place, float sx, float sy) {
            float[] f = frames[place];
            float bx = ((sx - standX) / (standLeft ? -standS : standS) - f[0]) / f[2], by = ((sy - standY) / standS - f[1]) / f[2];
            return new float[]{bx * cos(f[3]) + by * sin(f[3]), -bx * sin(f[3]) + by * cos(f[3])};
        }

        /** the place that is under a spot of the screen, or -1: the head before the arms, the legs last */
        static int under(float sx, float sy) {
            for (int place : new int[]{0, 2, 1, 3, 4, 5}) {
                float[] at = toPlace(place, sx, sy);
                float x = at[0], y = at[1];
                if (place == 0 ? Math.hypot(x, y) < 3.6 : place == 1 ? Math.abs(x) < 2.8 && y > -15 && y < -6.5 : Math.abs(x) < 1.3 && y > -1 && y < 4.4) return place;
            }
            return -1;
        }

        private static void stuck(Look k, int place, boolean behind, float time) {
            int[] s = k.stuck;
            if (s == null) return;
            for (int i = 0; i + EACH <= s.length; i += EACH) {
                if (s[i + PLACE] != place || ((s[i + FLAGS] & BEHIND) != 0) != behind) continue;
                float x = s[i + X] / 100f, y = s[i + Y] / 100f, size = s[i + SIZE] / 100f;
                boolean flip = (s[i + FLAGS] & FLIP) != 0;
                int rgb = tone(k, s[i + COLOR]);
                if (place == 3 || place == 5) rgb = shade(rgb);
                if ((s[i + FLAGS] & PAIR) != 0) one(k, s[i + PART], 2 * AXIS[place] - x, y, size * 0.88f, -s[i + TURN], !flip, place == 0 || place == 1 ? mix(rgb, 0x1A1838, 0.12f) : rgb, time);
                one(k, s[i + PART], x, y, size, s[i + TURN], flip, rgb, time);
            }
        }

        private static void one(Look k, int part, float x, float y, float size, float turn, boolean flip, int rgb, float time) {
            c.save();
            c.translate(x, y);
            c.rotate(turn);
            c.scale(flip ? -size : size, size);
            draw(part, rgb, k, time);
            c.restore();
        }

        /** a part by itself on a tile whose middle is (x, y) */
        static void sample(Canvas canvas, Paint paint, Look k, int part, float x, float y, float room, int rgb, float time) {
            c = canvas;
            p = paint;
            dark = 0;
            fade = 1;
            fine = true;
            plain = false;
            p.setShader(null);
            p.setStyle(Paint.Style.FILL);
            float s = room / (2 * RADIUS[part]);
            c.save();
            c.translate(x - across(part) * s, y - MIDDLE[part] * s);
            c.scale(s, s);
            draw(part, rgb, k, time);
            c.restore();
        }

        /** a head without a face */
        private static void blank(Look d) {
            int s = d.skin, l = shade(s), h = bright(s);
            switch (d.sub) {
                case 1 -> { oval(l, 0.1f, -0.2f, 2.5f, 3); oval(s, -0.2f, -0.35f, 2.15f, 2.7f); }
                case 2 -> { blob(l, -2, 1.8f, -2.1f, -2.6f, -1, -4.2f, 1.1f, -4.2f, 2.2f, -2.6f, 2.1f, 1.8f, 0, 2.7f); blob(s, -1.9f, 1.6f, -2, -2.6f, -1, -4, 0.6f, -4, 1.4f, -2.6f, 1.3f, 1.7f, -0.3f, 2.5f); }
                case 3 -> { soft(l, -2.5f, -2.6f, 2.7f, 2.3f, 0.9f); soft(s, -2.5f, -2.6f, 1.8f, 2.1f, 0.8f); }
                case 4 -> { blob(l, -2.4f, 1, -2.8f, -1.6f, -1, -3.3f, 0.9f, -2.6f, 2, -1, 3.5f, 0.4f, 3, 1.9f, 0.6f, 2.4f); blob(s, -2.3f, 0.8f, -2.6f, -1.6f, -1, -3.1f, 0.6f, -2.4f, 1.4f, -0.8f, 2.7f, 0.4f, 2.3f, 1.5f, 0.3f, 2); }
                case 5 -> { blob(l, -3, -2.5f, 0, -3, 3.1f, -2.5f, 2.2f, 0.4f, 0.4f, 2.8f, -0.4f, 2.8f, -2.1f, 0.4f); blob(s, -2.9f, -2.4f, -0.4f, -2.85f, 2, -2.5f, 1.3f, 0.2f, 0, 2.5f, -0.4f, 2.6f, -2, 0.3f); }
                case 6 -> { oval(l, 0.1f, 0, 3.5f, 2.3f); oval(s, -0.3f, -0.15f, 3, 2); }
                default -> { disc(l, 0.1f, -0.2f, 2.75f); disc(s, -0.2f, -0.4f, 2.35f); }
            }
            if (!plain) oval(h, -1.1f, d.sub == 2 ? -3 : -1.7f, 0.7f, 0.4f);
        }

        // ------------------------------------------------------------ the parts

        static final String[] GROUPS = {"Eyes", "Mouths", "Ears", "Horns", "Feelers", "Fins and wings", "Fur and feathers", "Spikes and gems", "Machine", "Marks"};
        /** group, name; where it is dropped: x, y; whether it comes as a pair; its color; how far it reaches from the middle, and where that is */
        private static final Object[][] LIST = {
                {0, "Round eye", 1.65f, -0.35f, 1, -5, 0.8f, 0f}, {0, "Slit eye", 1.65f, -0.35f, 1, -5, 0.8f, 0f}, {0, "Sleepy eye", 1.65f, -0.35f, 1, -5, 0.8f, 0f}, {0, "Angry eye", 1.65f, -0.35f, 1, -5, 0.85f, 0f},
                {0, "Happy eye", 1.65f, -0.3f, 1, 0x161C2A, 0.8f, -0.1f}, {0, "Button eye", 1.65f, -0.35f, 1, 0x161C2A, 0.8f, 0f}, {0, "Big sparkle", 1.7f, -0.3f, 1, -5, 1.1f, 0f}, {0, "Many facets", 1.7f, -0.4f, 1, -5, 1.1f, 0f},
                {0, "Lamp eye", 1.65f, -0.35f, 1, -6, 1f, 0f}, {0, "Square pupil", 1.65f, -0.35f, 1, -5, 0.8f, 0f}, {0, "Star eye", 1.65f, -0.35f, 1, 0xF6D03C, 0.9f, 0f}, {0, "Eye on a stalk", 1.5f, -2, 1, -5, 1.9f, -1.4f},
                {1, "Smile", 0.7f, 1.2f, 0, 0x161C2A, 1f, 0.2f}, {1, "Open laugh", 0.7f, 1, 0, 0x5C2030, 1.1f, 0.4f}, {1, "Fangs", 0.7f, 1.1f, 0, 0x161C2A, 1.1f, 0.4f}, {1, "Toothy grin", 0.7f, 1.1f, 0, 0x161C2A, 1.2f, 0.2f},
                {1, "Beak", 1.9f, 0.7f, 0, 0xF0A83C, 1.5f, 0.2f}, {1, "Snout", 1, 1, 0, -2, 1.4f, 0f}, {1, "Tongue", 0.8f, 1.2f, 0, 0xE8788C, 1.1f, 0.6f}, {1, "Tusks", 1.6f, 1.2f, 1, 0xF4EEDC, 0.9f, -0.5f},
                {1, "Mandibles", 1.3f, 1.3f, 1, -3, 1.2f, 0.7f}, {1, "Trunk", 1.2f, 0.7f, 0, -1, 2.6f, 2f},
                {2, "Pointed ear", 2.1f, -1.6f, 1, -1, 1.8f, -0.8f}, {2, "Round ear", 2.1f, -1.7f, 1, -1, 1.3f, -0.8f}, {2, "Long ear", 1.6f, -2, 1, -1, 2.6f, -2.3f}, {2, "Floppy ear", 2.3f, -1.4f, 1, -1, 1.8f, 1.2f},
                {2, "Elf ear", 2.6f, 0, 1, -1, 1.4f, -0.4f}, {2, "Fin ear", 2.5f, -0.2f, 1, -3, 1.6f, 0f},
                {3, "Horn", 1.6f, -2, 1, 0xE8DCC0, 1.5f, -1.2f}, {3, "Curved horn", 1.7f, -1.9f, 1, 0xD8C8A4, 1.9f, -1.4f}, {3, "Ram's horn", 2.2f, -0.9f, 1, 0xC8B48C, 1.6f, 0f}, {3, "Antler", 1.4f, -2.1f, 1, 0xB08C5C, 2.4f, -2f},
                {3, "Spiral horn", 0.7f, -2.4f, 0, 0xF4E8F4, 1.9f, -1.6f}, {3, "Nub", 1.5f, -2.1f, 1, -3, 0.9f, -0.5f},
                {4, "Bulb feeler", 1.2f, -2.3f, 1, -3, 2.1f, -1.8f}, {4, "Feathery feeler", 1.2f, -2.2f, 1, -3, 2.3f, -2f}, {4, "Tentacle", 0, 1.5f, 0, -1, 2.5f, 2.2f}, {4, "Lure", 0.4f, -2.4f, 0, -6, 2.4f, -1.6f},
                {4, "Whiskers", 1.6f, 0.8f, 1, 0xF4F6FC, 1.6f, 0f}, {4, "Catfish barbel", 1.3f, 1.3f, 1, -3, 1.5f, 1.2f},
                {5, "Fin", -0.4f, -2.2f, 0, -3, 1.7f, -1.1f}, {5, "Sail", -3.4f, -11.4f, 0, -3, 2.8f, 0f}, {5, "Bat wing", 2, -12.6f, 1, -3, 4f, -1f}, {5, "Feathered wing", 2, -12.6f, 1, -2, 4f, 0f}, {5, "Dragonfly wing", 1.6f, -12.8f, 1, -6, 4.2f, -0.6f}, {5, "Leaf", 0.6f, -2.6f, 0, 0x5EA052, 1.5f, -1.2f},
                {6, "Tuft", 0.4f, -2.5f, 0, -4, 1.4f, -0.8f}, {6, "Mohawk", 0, -1.9f, 0, -4, 2.8f, -1f}, {6, "Beard", 0.7f, 2, 0, -4, 1.9f, 1f}, {6, "Mustache", 0.8f, 0.9f, 0, -4, 1.4f, 0.1f}, {6, "Plume", 0, -2.4f, 0, -4, 2.4f, -1.9f}, {6, "Fluff", 0.2f, -13.4f, 0, -2, 2.2f, 0f}, {6, "Bangs", 0.4f, -1.9f, 0, -4, 2.4f, 0.1f},
                {7, "Spike", -3.5f, -12, 0, -3, 1.3f, -0.9f}, {7, "Row of spikes", -3.5f, -11.2f, 0, -3, 3f, 0f}, {7, "Plate", -1, -11.5f, 0, -3, 1.3f, 0f}, {7, "Shard", -1.6f, -2.2f, 0, -6, 2f, -1.6f}, {7, "Shards", 0, -2.2f, 0, -6, 2.6f, -1.6f}, {7, "Gem", 0.4f, -11.6f, 0, -6, 1.1f, 0f}, {7, "Pearl", 0.6f, -1.8f, 0, 0xF6F0FF, 0.7f, 0f},
                {8, "Bolt", 2.6f, 0.4f, 1, 0x8490A4, 0.8f, 0f}, {8, "Gear", 0.3f, -11, 0, 0xC89A54, 1.4f, 0f}, {8, "Antenna", 1.2f, -2.4f, 0, -6, 2f, -1.6f}, {8, "Lens", 1.7f, -0.4f, 0, -6, 1.2f, 0f}, {8, "Vents", 0.3f, -10.6f, 0, 0x3A4458, 1.3f, 0f}, {8, "Buttons", 0.3f, -11.4f, 0, 0x3A4458, 1.4f, 0f}, {8, "Thruster", -3.8f, -11.2f, 0, 0x8490A4, 2.2f, 0.7f},
                {9, "Spot", -0.8f, -1.6f, 0, -3, 0.8f, 0f}, {9, "Spots", -0.6f, -11, 0, -3, 1.6f, 0f}, {9, "Stripes", -0.6f, -11, 0, -3, 1.6f, 0f}, {9, "Star", 0.5f, -1.8f, 0, 0xF6D03C, 1.1f, 0f}, {9, "Heart", 0.5f, -11.4f, 0, 0xE8586C, 1.1f, 0f}, {9, "Moon", 0.5f, -1.8f, 0, -6, 1.1f, 0f}, {9, "Swirl", 1.9f, 0.8f, 0, -3, 1f, 0f}, {9, "Blush", 1.9f, 0.7f, 1, 0xF08CA0, 0.9f, 0f}, {9, "Scar", 1.6f, 0, 0, 0xB05058, 1.1f, 0f}, {9, "Glow", 0.4f, -11.4f, 0, -6, 1.8f, 0f}};
        static final String[] NAMES = new String[LIST.length];
        static final int[] GROUP = new int[LIST.length];
        private static final float[] RADIUS = new float[LIST.length], MIDDLE = new float[LIST.length];
        static {
            for (int i = 0; i < LIST.length; i++) { NAMES[i] = (String) LIST[i][1]; GROUP[i] = (Integer) LIST[i][0]; RADIUS[i] = ((Number) LIST[i][6]).floatValue(); MIDDLE[i] = ((Number) LIST[i][7]).floatValue(); }
        }
        static float radius(int part) { return RADIUS[part]; }
        static float middle(int part) { return MIDDLE[part]; }
        /** and sideways, for those that grow away from where they sit */
        static float across(int part) { return switch (part) { case 25, 27 -> 0.5f; case 26 -> 0.6f; case 38 -> 1.2f; case 42, 43 -> 3.1f; case 44 -> 3; case 37 -> 0.9f; default -> 0; }; }

        /** a new part where that kind usually is */
        static int[] fresh(int part) {
            Object[] l = LIST[part];
            float x = ((Number) l[2]).floatValue(), y = ((Number) l[3]).floatValue();
            boolean back = GROUP[part] == 5 && part != 45 || part == 53 || part == 54 || part == 66;
            return new int[]{part, y < -5 ? 1 : 0, Math.round(x * 100), Math.round(y * 100), 100, part == 41 || part == 53 || part == 54 ? -90 : part == 36 ? 40 : 0, (Integer) l[5], ((Integer) l[4] == 1 ? PAIR : 0) | (back || GROUP[part] == 2 && part != 25 || part == 34 || part == 35 ? BEHIND : 0)};
        }

        private static void eye(int rgb, float r) {
            disc(INK, 0, 0, r + 0.14f);
            disc(WHITE, 0, 0, r);
            disc(rgb, 0.1f, 0.02f, r * 0.74f);
        }

        private static void shine(float r) { disc(WHITE, -0.12f, -r * 0.42f, r * 0.24f); }

        private static void lid(int rgb, float from, float to) {
            float[] at = new float[18];
            for (int i = 0; i < 9; i++) { float a = from + (to - from) * i / 8; at[2 * i] = 0.78f * cos(a); at[2 * i + 1] = 0.78f * sin(a); }
            poly(rgb, at);
        }

        /** a flat shard, one side lit */
        private static void shard(int rgb, float x, float y, float wide, float tall, float lean) {
            poly(shade(rgb), x - wide, y, x - wide * 0.9f + lean * 0.6f, y - tall * 0.7f, x + lean, y - tall, x + wide * 0.9f + lean * 0.6f, y - tall * 0.65f, x + wide, y);
            poly(rgb, x - wide, y, x - wide * 0.9f + lean * 0.6f, y - tall * 0.7f, x + lean, y - tall, x + wide * 0.1f, y);
            if (!plain) line(bright(rgb), x + wide * 0.1f, y, x + lean, y - tall, 0.1f);
        }

        private static void draw(int part, int rgb, Look k, float time) {
            int low = shade(rgb), high = bright(rgb);
            float sway = (float) Math.sin(time * 1.9f + k.beat);
            boolean shut = blinks(k, time);
            if (part < 11 && part != 4 && part != 8 && shut) { line(INK, -0.55f, 0.1f, 0.6f, 0.1f, 0.2f); return; }
            switch (part) {
                // eyes
                case 0 -> { eye(rgb, 0.62f); disc(INK, 0.12f, 0.02f, 0.26f); shine(0.62f); }
                case 1 -> { eye(rgb, 0.64f); oval(INK, 0.1f, 0, 0.12f, 0.44f); shine(0.6f); }
                case 2 -> { eye(rgb, 0.62f); disc(INK, 0.12f, 0.1f, 0.26f); lid(k.skin, 180, 360); line(INK, -0.74f, 0, 0.76f, 0, 0.16f); }
                case 3 -> { eye(rgb, 0.62f); disc(INK, 0.12f, 0.08f, 0.26f); lid(k.skin, 177, 331); line(INK, 0.8f, -0.45f, -0.8f, 0.04f, 0.2f); }
                case 4 -> arc(rgb, 0, 0.2f, 0.6f, 0.6f, 0.26f, 190, 160);
                case 5 -> { disc(rgb, 0, 0, 0.62f); disc(WHITE, -0.18f, -0.2f, 0.19f); }
                case 6 -> { disc(INK, 0, 0, 1.02f); disc(rgb, 0.04f, 0.04f, 0.86f); disc(INK, 0.06f, 0.02f, 0.5f); disc(high, 0.1f, 0.5f, 0.26f); disc(WHITE, -0.3f, -0.36f, 0.28f); disc(WHITE, 0.34f, 0.18f, 0.14f); }
                case 7 -> { oval(INK, 0, 0, 0.92f, 1.06f); oval(rgb, 0, 0, 0.8f, 0.94f); if (fine) for (int i = 0; i < 7; i++) disc(i == 0 ? high : i % 2 == 0 ? low : mix(rgb, WHITE, 0.14f), i == 0 ? 0 : 0.46f * cos(60 * i), i == 0 ? 0 : 0.54f * sin(60 * i), 0.2f); disc(WHITE, -0.3f, -0.45f, 0.16f); }
                case 8 -> { disc(INK, 0, 0, 0.72f); glow(rgb, 0, 0, 1.3f + 0.12f * sway, 0.5f); light(rgb, 1); c.drawCircle(0, 0, 0.5f, p); light(mix(rgb, WHITE, 0.7f), 1); c.drawCircle(0, 0, 0.26f, p); }
                case 9 -> { eye(rgb, 0.62f); box(INK, -0.28f, -0.12f, 0.46f, 0.14f); shine(0.62f); }
                case 10 -> { disc(INK, 0, 0, 0.78f); star(rgb, 0, 0, 0.66f); }
                case 11 -> { bone(low, 0, 0, 0.34f, 0.3f + 0.12f * sway, -2.1f, 0.26f); c.save(); c.translate(0.3f + 0.12f * sway, -2.4f); eye(rgb, 0.66f); disc(INK, 0.12f, 0, 0.28f); shine(0.62f); c.restore(); }
                // mouths
                case 12 -> arc(rgb, 0, -0.1f, 0.85f, 0.6f, 0.2f, 20, 140);
                case 13 -> { blob(INK, -1, -0.2f, 1, -0.2f, 0.7f, 0.9f, 0, 1.25f, -0.7f, 0.9f); blob(rgb, -0.85f, -0.08f, 0.85f, -0.08f, 0.58f, 0.8f, 0, 1.1f, -0.58f, 0.8f); oval(0xE8788C, 0, 0.82f, 0.42f, 0.24f); box(WHITE, -0.6f, -0.1f, 0.6f, 0.16f); }
                case 14 -> { line(rgb, -0.9f, 0, 0.95f, -0.08f, 0.2f); for (int i = -1; i <= 1; i += 2) poly(WHITE, i * 0.55f - 0.2f, 0, i * 0.55f + 0.2f, 0, i * 0.55f, 0.85f); }
                case 15 -> { soft(rgb, -1.1f, -0.35f, 1.1f, 0.6f, 0.45f); for (int i = 0; i < 5; i++) poly(WHITE, -0.9f + 0.36f * i, -0.2f, -0.54f + 0.36f * i, -0.2f, -0.72f + 0.36f * i, 0.4f); }
                case 16 -> { blob(low, -0.9f, -0.3f, 0.2f, -0.6f, 1.7f, 0.3f, 1.5f, 0.75f, 0.1f, 0.95f, -0.9f, 0.7f); blob(rgb, -0.9f, -0.3f, 0.2f, -0.55f, 1.65f, 0.3f, 0.2f, 0.32f, -0.9f, 0.3f); line(shade(low), -0.8f, 0.3f, 1.5f, 0.36f, 0.12f); disc(shade(low), 0.1f, -0.1f, 0.12f); }
                case 17 -> { oval(low, 0.1f, 0.05f, 1.35f, 1); oval(rgb, 0, -0.05f, 1.2f, 0.86f); oval(INK, 0.35f, -0.42f, 0.42f, 0.28f); line(INK, 0.35f, -0.2f, 0.3f, 0.2f, 0.13f); arc(INK, 0.3f, 0.12f, 0.5f, 0.34f, 0.14f, 20, 140); }
                case 18 -> { line(INK, -0.8f, 0, 0.8f, 0, 0.2f); blob(low, -0.42f, 0.05f, 0.42f, 0.05f, 0.44f, 1, 0, 1.4f, -0.44f, 1); blob(rgb, -0.34f, 0.05f, 0.34f, 0.05f, 0.34f, 0.95f, 0, 1.28f, -0.34f, 0.95f); line(low, 0, 0.1f, 0, 0.85f, 0.1f); }
                case 19 -> { blob(low, -0.34f, 0.15f, 0.34f, 0.15f, 0.5f, -0.7f, 0.42f, -1.4f, 0.05f, -0.8f); blob(rgb, -0.3f, 0.12f, 0.2f, 0.12f, 0.34f, -0.7f, 0.4f, -1.3f, 0, -0.75f); }
                case 20 -> { float o = 0.12f * sway; blob(low, -0.3f, 0, 0.4f, -0.1f, 0.75f + o, 0.8f, -0.1f, 1.7f, 0.15f, 0.9f); blob(rgb, -0.24f, 0, 0.25f, -0.05f, 0.58f + o, 0.8f, -0.05f, 1.55f, 0.05f, 0.85f); }
                case 21 -> { float x = 0, y = 0, a = 18; for (int i = 0; i < 8; i++) { float x1 = x + 0.62f * sin(a), y1 = y + 0.62f * cos(a), r = 0.85f - 0.06f * i; bone(i % 2 == 0 ? rgb : mix(rgb, low, 0.35f), x, y, r, x1, y1, r - 0.06f); x = x1; y = y1; a += -9 + 13 * i / 4f + 4 * sway; } }
                // ears
                case 22 -> ear(rgb, k.belly, 0, 0, 14, 2.7f, 1.8f, 1);
                case 23 -> { disc(low, 0.05f, -0.8f, 1.2f); disc(rgb, -0.06f, -0.86f, 1.08f); disc(mix(k.belly, 0xF0A0A0, 0.35f), 0.02f, -0.72f, 0.66f); }
                case 24 -> ear(rgb, k.belly, 0, 0, 8 + 2 * sway, 4.9f, 1.5f, 0.35f);
                case 25 -> { blob(low, -0.5f, -0.3f, 0.5f, -0.6f, 1.5f, 0.8f, 1.35f, 2.6f, 0.7f, 2.8f, 0.2f, 1.4f); blob(rgb, -0.45f, -0.25f, 0.4f, -0.5f, 1.25f, 0.8f, 1.1f, 2.4f, 0.65f, 2.5f, 0.15f, 1.3f); }
                case 26 -> { blob(low, -0.5f, 0.5f, -0.3f, -0.4f, 1.8f, -1.6f, 0.9f, 0.2f, 0.2f, 0.9f); blob(rgb, -0.4f, 0.42f, -0.2f, -0.3f, 1.55f, -1.4f, 0.7f, 0.15f, 0.15f, 0.7f); line(low, 0, 0.3f, 0.9f, -0.7f, 0.12f); }
                case 27 -> { poly(low, -0.3f, 0.7f, -0.3f, -0.7f, 1.4f, -1.6f, 1.1f, -0.6f, 1.7f, -0.2f, 1.1f, 0.3f, 1.3f, 1.3f); poly(mix(rgb, WHITE, 0.2f), -0.3f, 0.5f, -0.3f, -0.5f, 1.2f, -1.3f, 0.9f, -0.5f, 1.4f, -0.2f, 0.9f, 0.2f, 1.05f, 1); for (int i = -1; i <= 1; i++) line(low, -0.2f, 0.3f * i, 1.1f, 0.95f * i - 0.15f, 0.12f); }
                // horns
                case 28 -> { poly(low, -0.6f, 0.2f, 0.6f, 0.2f, 0.35f, -2.6f); poly(rgb, -0.6f, 0.2f, 0.12f, 0.2f, 0.35f, -2.6f); }
                case 29 -> { float x = 0, y = 0, a = 40; for (int i = 0; i < 7; i++) { float x1 = x + 0.55f * sin(a), y1 = y - 0.55f * cos(a), r = 0.58f - 0.075f * i; bone(i % 2 == 0 ? rgb : mix(rgb, low, 0.3f), x, y, r, x1, y1, r - 0.07f); x = x1; y = y1; a -= 14; } }
                case 30 -> { float a = 200; for (int i = 0; i < 11; i++) { float r0 = 0.95f - 0.045f * i, r1 = 0.95f - 0.045f * (i + 1), t = 0.55f - 0.04f * i; bone(i % 2 == 0 ? rgb : mix(rgb, low, 0.35f), 0.2f + r0 * cos(a), r0 * sin(a), t, 0.2f + r1 * cos(a + 34), r1 * sin(a + 34), t - 0.04f); a += 34; } }
                case 31 -> { line(low, 0, 0.1f, 0.7f, -2, 0.42f); line(rgb, 0, 0.1f, 0.6f, -2, 0.3f); line(rgb, 0.7f, -2, 0.4f, -4.1f, 0.28f); line(rgb, 0.68f, -1.9f, 1.8f, -3.3f, 0.26f); line(rgb, 0.32f, -1, 1.5f, -1.7f, 0.24f); line(rgb, 0.56f, -2.9f, -0.3f, -3.6f, 0.2f); }
                case 32 -> { poly(low, -0.5f, 0.2f, 0.5f, 0.2f, 0.2f, -3.4f); poly(rgb, -0.5f, 0.2f, 0.1f, 0.2f, 0.2f, -3.4f); for (int i = 0; i < 5; i++) line(low, -0.46f + 0.11f * i, -0.05f - 0.62f * i, 0.42f - 0.05f * i, -0.4f - 0.62f * i, 0.13f); }
                case 33 -> { disc(low, 0.04f, -0.1f, 0.56f); limb(rgb, 0, 0, 0.5f, 0, -0.7f, 0.5f); disc(high, -0.14f, -0.9f, 0.16f); }
                // feelers
                case 34 -> { float x = 0.9f + 0.25f * sway; line(low, 0, 0, 0.3f, -1.6f, 0.28f); line(low, 0.3f, -1.6f, x, -3.2f, 0.22f); disc(low, x, -3.3f, 0.5f); disc(rgb, x - 0.06f, -3.36f, 0.42f); disc(high, x - 0.16f, -3.5f, 0.14f); }
                case 35 -> { float x = 0, y = 0, a = 12; for (int i = 0; i < 9; i++) { float x1 = x + 0.46f * sin(a), y1 = y - 0.46f * cos(a), l = 0.35f + 0.75f * sin(20 + 17 * i); line(rgb, x1, y1, x1 + l * cos(a - 30), y1 + l * sin(a - 30), 0.14f); line(rgb, x1, y1, x1 - l * cos(a + 30), y1 - l * sin(a + 30), 0.14f); line(low, x, y, x1, y1, 0.2f); x = x1; y = y1; a += 5 + 1.6f * sway; } }
                case 36 -> { float x = 0, y = 0, a = 0; for (int i = 0; i < 10; i++) { float x1 = x + 0.5f * sin(a), y1 = y + 0.5f * cos(a), r = 0.6f - 0.05f * i; bone(rgb, x, y, r, x1, y1, r - 0.05f); if (fine && i % 2 == 1) disc(k.belly, x + r * 0.35f, y, r * 0.35f); x = x1; y = y1; a += 9 * (float) Math.sin(time * 1.6f + k.beat + i * 0.7f) + 4; } }
                case 37 -> { float x = 1.9f, y = -2.4f + 0.2f * sway; line(low, 0, 0, 0.3f, -2.2f, 0.24f); line(low, 0.3f, -2.2f, 1, -3.1f, 0.2f); line(low, 1, -3.1f, x, y - 0.2f, 0.16f); glow(rgb, x, y, 1.5f, 0.6f); light(mix(rgb, WHITE, 0.4f), 1); c.drawCircle(x, y, 0.42f, p); }
                case 38 -> { for (int i = -1; i <= 1; i++) line(rgb, 0, 0.22f * i, 2.4f, 0.65f * i - 0.1f + 0.1f * sway, 0.1f); }
                case 39 -> { line(rgb, 0, 0, 0.7f + 0.1f * sway, 1.2f, 0.3f); line(rgb, 0.7f + 0.1f * sway, 1.2f, 0.5f + 0.35f * sway, 2.4f, 0.2f); }
                // fins and wings
                case 40 -> { poly(low, -1.2f, 0.3f, -1.4f, -1.4f, -0.4f, -2.6f, 1.3f, 0.3f); poly(rgb, -1.1f, 0.2f, -1.3f, -1.3f, -0.4f, -2.4f, 0.4f, 0.2f); }
                case 41 -> { for (int i = -3; i < 3; i++) poly(i % 2 == 0 ? rgb : mix(rgb, low, 0.4f), 0.8f * i, 0.2f, 0.8f * (i + 1), 0.2f, 0.88f * (i + 1), -2.5f + 0.26f * (i + 1) * (i + 1), 0.88f * i, -2.5f + 0.26f * i * i); for (int i = -3; i <= 3; i++) line(low, 0.8f * i, 0.2f, 0.88f * i, -2.6f + 0.26f * i * i, 0.18f); }
                case 42 -> { c.save(); c.rotate(6 * sway); poly(low, 0, 0.6f, 0.4f, -0.4f, 3, -4.4f, 5.6f, -2.6f, 6.4f, 1.4f, 4.6f, 0.4f, 3.8f, 2.4f, 2.5f, 0.9f, 1.2f, 2.2f); poly(rgb, 0.3f, 0.4f, 3, -4.1f, 3.9f, -0.1f, 3.6f, 1.8f, 2.4f, 0.6f, 1.2f, 1.7f); line(shade(low), 0, 0, 3, -4.4f, 0.34f); line(shade(low), 3, -4.4f, 5.4f, -2.5f, 0.22f); line(shade(low), 3, -4.4f, 6.2f, 1.2f, 0.16f); line(shade(low), 3, -4.4f, 3.8f, 2.2f, 0.16f); c.restore(); }
                case 43 -> { c.save(); c.rotate(5 * sway); for (int i = 0; i < 7; i++) { float a = -44 + 20 * i, l = 6.1f - 0.55f * i; bone(i % 2 == 0 ? low : mix(rgb, low, 0.55f), 0.6f, 0, 0.75f, 0.6f + l * cos(a), l * sin(a), 0.42f); } for (int i = 0; i < 5; i++) { float a = -40 + 22 * i, l = 3.8f - 0.35f * i; bone(rgb, 0.3f, 0, 0.7f, 0.3f + l * cos(a), l * sin(a), 0.5f); } disc(high, 0.3f, -0.1f, 0.8f); c.restore(); }
                case 44 -> { c.save(); c.rotate(5 * (float) Math.sin(time * 9)); float f = fade; fade *= 0.62f; oval(rgb, 0, 0, 0.3f, 0.3f); c.save(); c.rotate(-24); oval(mix(rgb, WHITE, 0.35f), 3.1f, 0, 3.1f, 0.85f); c.restore(); c.save(); c.rotate(8); oval(mix(rgb, WHITE, 0.25f), 2.7f, 0.1f, 2.6f, 0.78f); c.restore(); fade = f; c.save(); c.rotate(-24); line(low, 0, 0, 5.9f, 0, 0.13f); c.restore(); c.save(); c.rotate(8); line(low, 0, 0, 5, 0.1f, 0.13f); c.restore(); c.restore(); }
                case 45 -> { c.save(); c.rotate(4 * sway); blob(low, 0, 0.1f, -1, -1.1f, 0.2f, -2.7f, 1.1f, -1.2f); blob(rgb, 0, 0, -0.9f, -1.1f, 0.15f, -2.5f, 0.2f, -1.1f); line(low, 0, 0.2f, 0.15f, -2.2f, 0.12f); c.restore(); }
                // fur and feathers
                case 46 -> { for (int i = -2; i <= 2; i++) { float d = i * 0.62f; poly(i % 2 == 0 ? low : rgb, d * 0.7f - 0.45f, 0.4f, d * 0.7f + 0.45f, 0.4f, d * 1.3f, -2.1f + 0.28f * i * i); } }
                case 47 -> { for (int i = 0; i < 7; i++) { float a = -168 + 25 * i, x = 2.1f * cos(a), y = 1.3f + 2 * sin(a); poly(i % 2 == 0 ? rgb : low, x - 0.75f, y + 0.4f, x + 0.75f, y + 0.3f, x + 1.4f * cos(a - 14), y + 1.8f * sin(a - 14)); } }
                case 48 -> { blob(low, -1.6f, -0.5f, 0, -0.2f, 1.6f, -0.5f, 1.3f, 1.1f, 0.2f, 2.8f, -1.2f, 1.2f); blob(rgb, -1.45f, -0.4f, 0, -0.1f, 1, -0.3f, 0.7f, 1, 0, 2.4f, -1, 1.1f); if (fine) for (int i = -1; i <= 1; i++) line(low, 0.45f * i, 0.3f, 0.25f * i, 1.7f, 0.12f); }
                case 49 -> { for (int i = -1; i <= 1; i += 2) blob(i < 0 ? rgb : low, 0, -0.2f, i * 0.7f, -0.35f, i * 1.35f, -0.4f, i * 0.8f, 0.42f, 0, 0.3f); }
                case 50 -> { for (int i = 2; i >= 0; i--) { c.save(); c.rotate(-34 + 26 * i + 3 * sway); line(low, 0, 0.2f, 0, -3.4f, 0.16f); oval(i == 1 ? rgb : mix(rgb, low, 0.4f), 0, -3.1f, 0.62f, 1.15f); disc(high, 0, -3.4f, 0.26f); c.restore(); } }
                case 51 -> { for (int i = 0; i < 6; i++) disc(low, 1.5f * cos(60 * i), 0.95f * sin(60 * i) + 0.1f, 0.85f); for (int i = 0; i < 6; i++) disc(rgb, 1.4f * cos(60 * i) - 0.1f, 0.85f * sin(60 * i) - 0.05f, 0.75f); disc(rgb, 0, 0, 1.3f); disc(high, -0.6f, -0.5f, 0.3f); }
                case 52 -> { blob(low, -2.4f, 0.3f, -2, -1.2f, 0, -1.7f, 2.1f, -1.1f, 2.3f, 0.5f); for (int i = 0; i < 5; i++) poly(i % 2 == 0 ? rgb : mix(rgb, low, 0.4f), -2.2f + 0.85f * i, -0.9f + 0.05f * i, -1.25f + 0.85f * i, -1, -1.9f + 0.95f * i, 1.4f - 0.12f * Math.abs(i - 1)); }
                // spikes and gems
                case 53 -> { poly(low, -0.7f, 0.2f, 0.7f, 0.2f, 0, -2.1f); poly(rgb, -0.7f, 0.2f, 0.1f, 0.2f, 0, -2.1f); }
                case 54 -> { for (int i = -2; i <= 2; i++) { float h = 1.9f - 0.22f * i * i; poly(low, 1.1f * i - 0.6f, 0.2f, 1.1f * i + 0.6f, 0.2f, 1.1f * i, -h); poly(rgb, 1.1f * i - 0.6f, 0.2f, 1.1f * i + 0.1f, 0.2f, 1.1f * i, -h); } }
                case 55 -> { poly(low, 0, -1.2f, 1.1f, -0.5f, 1.1f, 0.6f, 0, 1.2f, -1.1f, 0.6f, -1.1f, -0.5f); poly(rgb, 0, -1, 0.5f, -0.4f, 0.4f, 0.6f, 0, 1, -0.95f, 0.5f, -0.95f, -0.45f); line(high, -0.8f, -0.4f, 0, -0.85f, 0.14f); }
                case 56 -> shard(rgb, 0, 0.3f, 0.6f, 3.6f, 0.3f);
                case 57 -> { shard(low, -1.2f, 0.3f, 0.5f, 2.5f, -0.9f); shard(low, 1.3f, 0.3f, 0.5f, 2.7f, 0.9f); shard(rgb, 0, 0.4f, 0.65f, 4, 0.1f); shard(rgb, 0.75f, 0.4f, 0.35f, 1.6f, 0.4f); }
                case 58 -> { glow(rgb, 0, 0, 1.7f, 0.35f + 0.1f * sway); poly(low, 0, -1, 0.75f, 0, 0, 1.05f, -0.75f, 0); poly(rgb, 0, -1, 0.75f, 0, 0, 0.2f, -0.75f, 0); poly(mix(rgb, WHITE, 0.6f), 0, -0.75f, 0.25f, -0.15f, -0.4f, -0.1f); }
                case 59 -> { disc(low, 0.04f, 0.05f, 0.56f); disc(rgb, 0, 0, 0.5f); disc(WHITE, -0.16f, -0.18f, 0.17f); }
                // machine
                case 60 -> { poly(low, 0.62f, 0, 0.31f, 0.54f, -0.31f, 0.54f, -0.62f, 0, -0.31f, -0.54f, 0.31f, -0.54f); disc(rgb, 0, 0, 0.42f); line(DARK, -0.26f, 0.14f, 0.26f, -0.14f, 0.15f); }
                case 61 -> { c.save(); c.rotate(time * 24); for (int i = 0; i < 8; i++) { c.save(); c.rotate(45 * i); box(low, -0.24f, -1.25f, 0.24f, -0.7f); c.restore(); } disc(low, 0, 0, 0.98f); disc(rgb, 0, 0, 0.84f); disc(DARK, 0, 0, 0.34f); c.restore(); }
                case 62 -> { line(MID, 0, 0.2f, 0, -3, 0.28f); line(MID, -0.45f, -1.6f, 0.45f, -1.6f, 0.2f); boolean on = ((time * 0.7f + k.beat) % 1) < 0.5f; glow(rgb, 0, -3.2f, 1.2f, on ? 0.6f : 0.15f); light(rgb, on ? 1 : 0.5f); c.drawCircle(0, -3.2f, 0.42f, p); }
                case 63 -> { disc(DARK, 0, 0, 1.05f); disc(STEEL, 0, 0, 0.88f); disc(INK, 0, 0, 0.7f); light(rgb, 1); c.drawCircle(0.1f * sway, 0, 0.42f, p); light(WHITE, 1); c.drawCircle(-0.2f, -0.22f, 0.15f, p); }
                case 64 -> { soft(rgb, -1.1f, -0.9f, 1.1f, 0.9f, 0.3f); for (int i = 0; i < 4; i++) line(high, -0.75f, -0.54f + 0.36f * i, 0.75f, -0.54f + 0.36f * i, 0.16f); }
                case 65 -> { soft(rgb, -1.3f, -0.8f, 1.3f, 0.8f, 0.3f); for (int i = 0; i < 6; i++) { light(i % 3 == 0 ? 0xFF6A5C : i % 3 == 1 ? 0x7CF08A : 0xFFD666, ((time * (0.6f + 0.17f * i) + k.beat) % 1) < 0.55f ? 1 : 0.3f); c.drawCircle(-0.75f + 0.75f * (i % 3), -0.35f + 0.7f * (i / 3), 0.23f, p); } }
                case 66 -> { soft(low, -0.8f, -1.4f, 0.8f, 1, 0.5f); soft(rgb, -0.8f, -1.4f, 0.3f, 0.9f, 0.5f); poly(DARK, -0.55f, 1, 0.55f, 1, 0.8f, 1.6f, -0.8f, 1.6f); float l = 1 + 0.2f * (float) Math.sin(time * 23); glow(0xFF9A48, 0, 2.1f, 1.3f, 0.6f); light(0xFFC45C, 0.9f); path.reset(); path.moveTo(-0.5f, 1.6f); path.lineTo(0.5f, 1.6f); path.lineTo(0, 1.6f + 1.2f * l); path.close(); c.drawPath(path, p); }
                // marks
                case 67 -> disc(rgb, 0, 0, 0.62f);
                case 68 -> { disc(rgb, -0.8f, -0.6f, 0.5f); disc(rgb, 0.5f, -0.9f, 0.36f); disc(rgb, 0.1f, 0.3f, 0.58f); disc(rgb, -0.9f, 0.9f, 0.32f); disc(rgb, 1, 0.9f, 0.42f); }
                case 69 -> { for (int i = 0; i < 3; i++) poly(rgb, -1.4f, -0.95f + 0.8f * i, 0.4f, -1.15f + 0.8f * i, 1.3f, -0.8f + 0.8f * i, 0.4f, -0.72f + 0.8f * i, -1.4f, -0.55f + 0.8f * i); }
                case 70 -> star(rgb, 0, 0, 1);
                case 71 -> { disc(rgb, -0.42f, -0.3f, 0.5f); disc(rgb, 0.42f, -0.3f, 0.5f); poly(rgb, -0.88f, -0.1f, 0.88f, -0.1f, 0, 1); }
                case 72 -> { path.reset(); for (int i = 0; i <= 10; i++) { float a = 50 + 26 * i; if (i == 0) path.moveTo(0.95f * cos(a), 0.95f * sin(a)); else path.lineTo(0.95f * cos(a), 0.95f * sin(a)); } for (int i = 10; i >= 0; i--) { float a = 62 + 23.6f * i; path.lineTo(0.42f + 0.72f * cos(a), 0.72f * sin(a)); } path.close(); paint(rgb); c.drawPath(path, p); }
                case 73 -> { float px = 0, py = 0; for (int i = 1; i <= 16; i++) { float r = 0.055f * i, x = r * cos(48 * i), y = r * sin(48 * i); line(rgb, px, py, x, y, 0.2f); px = x; py = y; } }
                case 74 -> { float f = fade; fade *= 0.55f; oval(rgb, 0, 0, 0.75f, 0.42f); fade = f; }
                case 75 -> { line(rgb, -0.35f, -0.9f, 0.35f, 0.9f, 0.2f); for (int i = -1; i <= 1; i++) line(rgb, -0.3f + 0.2f * i, 0.5f * i + 0.08f, 0.3f + 0.2f * i, 0.5f * i - 0.08f, 0.13f); }
                default -> { glow(rgb, 0, 0, 1.8f, 0.6f + 0.15f * sway); glow(mix(rgb, WHITE, 0.6f), 0, 0, 0.7f, 0.9f); }
            }
        }

        private static void star(int rgb, float x, float y, float r) {
            paint(rgb);
            path.reset();
            for (int i = 0; i < 10; i++) { float a = -90 + 36 * i, q = i % 2 == 0 ? r : r * 0.45f; if (i == 0) path.moveTo(x + q * cos(a), y + q * sin(a)); else path.lineTo(x + q * cos(a), y + q * sin(a)); }
            path.close();
            c.drawPath(path, p);
        }
    }

    // ---------------------------------------------------------------- robots

    /** robots are put together from parts that all fit each other */
    private static final class RobotArt {
        static void plate(int rgb, float l, float t, float r, float b, float round) {
            soft(shade(rgb), l, t, r, b, round);
            if (plain) return;
            soft(rgb, l, t, l + (r - l) * 0.68f, b - (b - t) * 0.08f, round * 0.8f);
            soft(bright(rgb), l + (r - l) * 0.08f, t + (b - t) * 0.07f, l + (r - l) * 0.5f, t + (b - t) * 0.2f, round * 0.3f);
        }

        static void robot(Look k, float walk, float beat, float time) {
            float swing = walk * (float) Math.sin(beat), lift = walk * (float) Math.cos(beat), w = k.wide, hum = 0.06f * (float) Math.sin(time * 3 + k.beat);
            float down;
            if (k.legKind == 3 || k.legKind == 4) down = 0.05f * (float) Math.sin(beat * 3) * walk;
            else if (k.legKind == 5) down = -0.9f + 0.35f * (float) Math.sin(time * 2.4f + k.beat);
            else {
                stride(footA, -1.4f * w, 22 * swing, 30 * Math.max(0, lift), k.legKind == 2, 1);
                stride(footB, 1.4f * w, -22 * swing, 30 * Math.max(0, -lift), k.legKind == 2, 1);
                down = -0.55f - Math.max(footA[7], footB[7]);
            }
            c.save();
            c.translate(0, down);
            if (!own(ModPeople.BEHIND)) pack(k, time);
            parts(k, ModPeople.BEHIND, time, false);
            parts(k, ModPeople.TAIL, time, false);
            float sh = -13.2f - hum, sx = (k.body == 4 ? 2.2f : k.body == 2 ? 3.3f : 2.9f) * w;
            arm(k, k.armB, k.handB, sx, sh, 13 + 20 * swing, 24 + 24 * swing, true, time);
            legs(k, walk, time);
            if (folk != null) {
                boolean walks = k.legKind < 3 || k.legKind > 5;
                for (int i = 0; i < 2; i++) joint(k, ModPeople.FEET, walks ? (i == 0 ? footB : footA)[6] : i == 0 ? 1.4f * w : -1.4f * w, walks ? (i == 0 ? footB : footA)[7] : -0.6f, 0, time, i == 0);
                middle(k, hum);
                parts(k, ModPeople.HEAD_BEHIND, time, false);
                c.restore();
            }
            if (!own(ModPeople.TORSO)) trunk(k, w, hum, time);
            parts(k, ModPeople.TORSO, time, false);
            arm(k, k.armA, k.handA, -sx, sh, -14 - 20 * swing, -6 - 14 * swing, false, time);
            middle(k, hum);
            if (!own(ModPeople.HEAD)) head(k, time);
            crowned(k, time);
            c.restore();
            c.restore();
        }

        /** (0, 0) in the middle of its head */
        private static void middle(Look k, float hum) {
            c.save();
            c.translate(0.2f, -14.6f - hum * 2);
            c.scale(k.skull, k.skull);
            c.translate(0, -2.1f);
        }

        static void legs(Look k, float walk, float time) {
            float w = k.wide;
            int m = k.metal, d = k.metal2;
            switch (k.legKind) {
                case 3 -> { // one wheel, on a fork
                    float turn = walk * time * 260;
                    limb(d, 0, -8, 1.1f, 0, -3, 0.8f);
                    disc(INK, 0, -2.4f, 2.4f);
                    disc(DARK, 0, -2.4f, 1.75f);
                    disc(m, 0, -2.4f, 1);
                    if (!plain) for (int i = 0; i < 4; i++) line(MID, cos(turn + 90 * i) * 0.8f, -2.4f + sin(turn + 90 * i) * 0.8f, cos(turn + 90 * i) * 1.7f, -2.4f + sin(turn + 90 * i) * 1.7f, 0.34f);
                    plate(d, -1.4f, -5.6f, 1.6f, -4.4f, 0.4f);
                }
                case 4 -> { // treads
                    limb(d, 0, -8, 1.4f, 0, -4, 1.6f);
                    soft(INK, -4 * w, -4.3f, 4 * w, 0, 2);
                    soft(DARK, -3.6f * w, -3.8f, 3.6f * w, -0.5f, 1.6f);
                    for (int i = 0; i < 3; i++) { disc(m, -2.4f * w + 2.4f * w * i, -2.15f, 1); disc(shade(m), -2.4f * w + 2.4f * w * i, -2.15f, 0.42f); }
                    if (fine) for (int i = 0; i < 7; i++) { float o = (i + walk * time * 3 % 1) / 7 * 6.4f * w - 3.2f * w; box(MID, o, -4.45f, o + 0.4f, -4); box(MID, -o, -0.3f, -o + 0.4f, 0.1f); }
                }
                case 5 -> { // it floats
                    float on = 0.8f + 0.2f * (float) Math.sin(time * 14);
                    glow(k.glow, 0, -2.4f, 4.4f, 0.6f * on);
                    poly(shade(d), -2.2f * w, -7.6f, 2.2f * w, -7.6f, 1.2f, -3.6f, -1.2f, -3.6f);
                    poly(d, -2.2f * w, -7.6f, 0.6f, -7.6f, 0.3f, -3.6f, -1.2f, -3.6f);
                    light(k.glow, 0.9f);
                    rect.set(-1.3f, -4, 1.3f, -3);
                    c.drawOval(rect, p);
                    for (int i = 0; i < 2; i++) { light(k.glow, 0.5f - 0.2f * i); line(-1 + 0.3f * i, -2.2f + 0.9f * i, 1 - 0.3f * i, -2.2f + 0.9f * i, 0.3f); }
                }
                default -> { step(k, footB, true); step(k, footA, false); }
            }
        }

        static void step(Look k, float[] f, boolean far) {
            int m = far ? shade(k.metal) : k.metal, d = far ? shade(k.metal2) : k.metal2;
            float x = f[6], y = f[7];
            switch (k.legKind) {
                case 0 -> { limb(d, f[0], f[1], 0.95f, f[2], f[3], 0.8f); limb(far ? MID : STEEL, f[2], f[3], 0.42f, f[4], f[5], 0.42f); limb(m, f[2], f[3], 0.85f, (f[2] + f[4]) / 2, (f[3] + f[5]) / 2, 0.75f); }
                case 1 -> { limb(d, f[0], f[1], 1.1f, f[2], f[3], 0.9f); limb(m, f[2], f[3] + 0.4f, 1.15f, f[4], f[5], 1.5f); }
                case 2 -> { limb(m, f[0], f[1], 1.4f, f[2], f[3], 0.9f); limb(d, f[2], f[3], 0.7f, f[4], f[5], 0.55f); limb(m, f[4], f[5], 0.6f, f[6], f[7], 0.5f); disc(DARK, f[4], f[5], 0.5f); }
                case 6 -> { line(far ? DARK : MID, f[0], f[1], f[2], f[3], 0.6f); line(far ? DARK : MID, f[2], f[3], f[4], f[5], 0.6f); }
                default -> { for (int i = 0; i < 7; i++) { float t = (i % 4) / 3.5f; int a = i < 4 ? 0 : 2; oval(i % 2 == 0 ? m : d, f[a] + (f[a + 2] - f[a]) * t, f[a + 1] + (f[a + 3] - f[a + 1]) * t + 0.3f, 1.05f, 0.75f); } }
            }
            if (k.legKind != 7) disc(far ? DARK : k.legKind == 1 ? k.accent : MID, f[2], f[3], k.legKind == 6 ? 0.6f : 0.72f);
            if (k.legKind == 2) { poly(d, x - 0.7f, y - 0.4f, x + 1.9f, y + 0.2f, x + 1.9f, y + 0.55f, x - 0.8f, y + 0.55f); poly(m, x - 0.8f, y + 0.55f, x - 1.5f, y + 0.55f, x - 0.3f, y - 0.4f); }
            else if (k.legKind == 6) blob(m, x - 1.3f, y + 0.55f, x - 0.9f, y - 0.8f, x + 0.9f, y - 1, x + 2.2f, y + 0.55f);
            else { soft(shade(m), x - 1.1f, y - 0.6f, x + 1.9f, y + 0.55f, 0.35f); soft(m, x - 1.1f, y - 0.6f, x + 1.2f, y + 0.2f, 0.3f); }
        }

        static void arm(Look k, int kind, int hand, float x, float y, float a1, float a2, boolean far, float time) {
            int slot = far ? ModPeople.FAR_ARM : ModPeople.NEAR_ARM;
            if (!own(slot)) bent(k, kind, hand, x, y, a1, a2, far, time);
            if (folk == null) return;
            joint(k, slot, x, y, a1, time, far);
            joint(k, ModPeople.HAND, x + 3.1f * sin(a1) + 2.8f * sin(a2), y + 3.1f * cos(a1) + 2.8f * cos(a2), a2, time, far);
        }

        private static void bent(Look k, int kind, int hand, float x, float y, float a1, float a2, boolean far, float time) {
            float ex = x + 3.1f * sin(a1), ey = y + 3.1f * cos(a1), hx = ex + 2.8f * sin(a2), hy = ey + 2.8f * cos(a2);
            int m = far ? shade(k.metal) : k.metal, d = far ? shade(k.metal2) : k.metal2;
            switch (kind) {
                case 0 -> { limb(d, x, y, 0.75f, ex, ey, 0.65f); limb(m, ex, ey, 0.85f, hx, hy, 0.95f); disc(MID, ex, ey, 0.6f); }
                case 1 -> { line(far ? DARK : STEEL, x, y, ex, ey, 0.62f); line(far ? DARK : STEEL, ex, ey, hx, hy, 0.62f); limb(m, x, y, 0.8f, x + (ex - x) * 0.5f, y + (ey - y) * 0.5f, 0.75f); limb(m, ex, ey, 0.75f, ex + (hx - ex) * 0.5f, ey + (hy - ey) * 0.5f, 0.7f); }
                case 2 -> { for (int i = 0; i < 8; i++) { float t = (i % 4) / 4f; oval(i % 2 == 0 ? m : d, i < 4 ? x + (ex - x) * t : ex + (hx - ex) * t, i < 4 ? y + (ey - y) * t : ey + (hy - ey) * t, 0.85f, 0.6f); } }
                case 3 -> { limb(d, x, y, 0.55f, ex, ey, 0.5f); limb(m, ex, ey - 0.3f, 1.15f, hx, hy, 1.3f); if (fine) line(k.accent, ex - 0.8f, ey + 0.9f, ex + 0.9f, ey + 0.9f, 0.4f); }
                default -> { p.setStyle(Paint.Style.STROKE); p.setStrokeWidth(0.62f); paint(far ? DARK : MID); path.reset(); path.moveTo(x, y); path.quadTo(ex + (far ? 1.4f : -1.4f), ey, hx, hy); c.drawPath(path, p); p.setStyle(Paint.Style.FILL); disc(d, hx, hy - 0.3f, 0.72f); }
            }
            // shoulders
            if (k.finish == 1 || k.finish == 4) { blob(shade(k.accent), x - 1.5f, y + 0.7f, x - 1.1f, y - 1.2f, x + 1.1f, y - 1.2f, x + 1.5f, y + 0.7f); if (!plain) blob(far ? shade(k.accent) : k.accent, x - 1.4f, y + 0.5f, x - 1, y - 1.1f, x + 0.5f, y - 1.1f, x + 0.6f, y + 0.5f); }
            else disc(d, x, y, 0.95f);
            if (own(ModPeople.HAND)) return;
            hy += 0.4f;
            int steel = far ? MID : STEEL;
            switch (hand) {
                case 0 -> { disc(d, hx, hy, 0.7f); line(steel, hx - 0.4f, hy, hx - 0.8f, hy + 1.5f, 0.42f); line(steel, hx + 0.4f, hy, hx + 0.8f, hy + 1.5f, 0.42f); line(steel, hx - 0.8f, hy + 1.4f, hx - 0.25f, hy + 2, 0.38f); line(steel, hx + 0.8f, hy + 1.4f, hx + 0.25f, hy + 2, 0.38f); }
                case 1 -> { soft(d, hx - 0.8f, hy - 0.5f, hx + 0.8f, hy + 0.8f, 0.3f); for (int i = 0; i < 3; i++) box(steel, hx - 0.75f + 0.55f * i, hy + 0.7f, hx - 0.35f + 0.55f * i, hy + 1.7f); line(steel, hx + (far ? -0.7f : 0.7f), hy, hx + (far ? -1.3f : 1.3f), hy + 0.7f, 0.4f); }
                case 2 -> { soft(d, hx - 0.8f, hy - 0.6f, hx + 0.8f, hy + 0.3f, 0.2f); poly(steel, hx - 0.7f, hy + 0.3f, hx + 0.7f, hy + 0.3f, hx, hy + 2.6f); if (fine) for (int i = 0; i < 3; i++) line(DARK, hx - 0.5f + 0.16f * i, hy + 0.6f + 0.6f * i, hx + 0.5f - 0.16f * i, hy + 0.85f + 0.6f * i, 0.16f); }
                case 3 -> { glow(k.glow, hx, hy + 1, 2.4f, 0.4f + 0.3f * dark); soft(d, hx - 0.9f, hy - 0.5f, hx + 0.9f, hy + 0.6f, 0.3f); light(k.glow, 1); rect.set(hx - 0.7f, hy + 0.4f, hx + 0.7f, hy + 1.1f); c.drawOval(rect, p); }
                case 4 -> { arc(0xD04C48, hx, hy + 1.1f, 0.85f, 1, 0.6f, 150, 240); box(STEEL, hx - 1.15f, hy + 1.5f, hx - 0.55f, hy + 2.1f); box(STEEL, hx + 0.55f, hy + 1.5f, hx + 1.15f, hy + 2.1f); }
                default -> { disc(shade(k.accent), hx, hy + 0.5f, 1.05f); disc(far ? shade(k.accent) : k.accent, hx - 0.18f, hy + 0.35f, 0.82f); }
            }
        }

        static void trunk(Look k, float w, float hum, float time) {
            int m = k.metal, d = k.metal2;
            float t = -14.4f - hum;
            line(DARK, 0.1f, t + 0.6f, 0.2f, t - 1.4f, 1.5f); // neck
            if (fine) for (int i = 0; i < 3; i++) line(MID, -0.6f, t - 1 + 0.5f * i, 0.9f, t - 1 + 0.5f * i, 0.16f);
            boolean legs = k.legKind != 3 && k.legKind != 4 && k.legKind != 5;
            if (legs) plate(d, -2.1f * w, -8.9f, 2.1f * w, -7, 0.6f);
            switch (k.body) {
                case 0 -> plate(m, -2.7f * w, t, 2.7f * w, -8, 0.5f);
                case 1 -> { blob(shade(m), -2.3f * w, t, 2.3f * w, t, 3.1f * w, -11, 2.2f * w, -7.7f, -2.2f * w, -7.7f, -3.1f * w, -11); blob(m, -2.2f * w, t + 0.1f, 0.6f * w, t + 0.1f, 1 * w, -11, 0.6f * w, -7.9f, -2.1f * w, -7.9f, -3 * w, -11); line(d, -3 * w, -12.4f, 3 * w, -12.4f, 0.4f); line(d, -3 * w, -9.4f, 3 * w, -9.4f, 0.4f); }
                case 2 -> { poly(shade(m), -3.4f * w, t, 3.4f * w, t, 1.6f * w, -8, -1.6f * w, -8); poly(m, -3.4f * w, t, 0.8f * w, t, 0.4f * w, -8, -1.6f * w, -8); poly(bright(m), -3.1f * w, t + 0.25f, 0.3f * w, t + 0.25f, 0.2f * w, t + 0.9f, -2.8f * w, t + 0.9f); }
                case 3 -> { // a glass tank with something alight in it
                    plate(d, -2.5f * w, t, 2.5f * w, -8, 1);
                    glaze(0x0C1C2C, 1);
                    rect.set(-1.8f * w, t + 0.9f, 1.8f * w, -8.9f);
                    c.drawRoundRect(rect, 1, 1, p);
                    glow(k.glow, 0, -11.4f, 2.7f, 0.9f);
                    light(mix(k.glow, WHITE, 0.6f), 1);
                    c.drawCircle(0, -11.4f + 0.25f * (float) Math.sin(time * 2 + k.beat), 0.72f, p);
                    glaze(WHITE, 0.4f);
                    line(-1.3f * w, t + 1.5f, -1.3f * w, -10, 0.3f);
                }
                case 4 -> { // bare frame
                    line(DARK, 0, t, 0, -7.6f, 1.2f);
                    for (int i = 0; i < 4; i++) { float r = (2.4f - 0.3f * i) * w; arc(i % 2 == 0 ? m : shade(m), 0, t + 1 + 1.45f * i, r, 0.75f, 0.62f, 0, 360); }
                    light(k.glow, 0.6f + 0.4f * (float) Math.sin(time * 4 + k.beat));
                    c.drawCircle(0, t + 2.2f, 0.7f, p);
                }
                case 5 -> { disc(shade(m), 0, -11.1f, 3.4f); disc(m, -0.4f, -11.4f, 2.85f); if (!plain) { oval(bright(m), -1.2f, -12.9f, 1, 0.6f); line(d, -3.3f, -10.7f, 3.3f, -10.7f, 0.42f); } }
                case 6 -> { for (int i = 0; i < 4; i++) plate(i % 2 == 0 ? m : d, (-2.8f + 0.28f * i) * w, t + 1.62f * i, (2.8f - 0.28f * i) * w, t + 1.5f + 1.62f * i, 0.6f); }
                default -> { plate(d, -1.9f * w, t + 0.6f, 1.9f * w, -8, 0.4f); poly(shade(m), -3 * w, t, 3 * w, t, 2.5f * w, -11, 0.3f, -9.9f, -2.5f * w, -11); poly(m, -3 * w, t, 0.3f, t, 0.3f, -9.9f, -2.5f * w, -11); }
            }
            if (plain) { if (k.finish > 0) box(k.accent, -1.6f * w, -11.6f, 1.6f * w, -10.7f); return; }
            if (k.body == 3 || k.body == 4) return;
            switch (k.finish) { // what is painted or fitted on its chest
                case 0 -> { light(k.glow, 0.55f + 0.45f * (float) Math.sin(time * 2.6f + k.beat)); c.drawCircle(0.3f, -11.6f, 0.75f, p); arc(d, 0.3f, -11.6f, 1.05f, 1.05f, 0.34f, 0, 360); }
                case 1 -> { box(k.accent, -0.2f * w, t + 0.2f, 0.7f * w, -8.1f); box(k.accent, 1 * w, t + 0.2f, 1.3f * w, -8.1f); }
                case 2 -> { soft(DARK, -1.7f * w, -12.9f, 1.5f * w, -10.6f, 0.25f); for (int i = 0; i < 6; i++) { light(i % 3 == 0 ? 0xFF6A5C : i % 3 == 1 ? 0x7CF08A : 0xFFD666, ((time * (0.6f + 0.17f * i) + k.beat) % 1) < 0.55f ? 1 : 0.3f); c.drawCircle((-1.1f + 1 * (i % 3)) * w, -12.3f + 1.1f * (i / 3), 0.3f, p); } }
                case 3 -> { for (int i = 0; i < 4; i++) { int r = 0x9A5432; oval(r, (-1.8f + 1.15f * i) * w, -12.8f + 1.7f * ((i * 7) % 3), 0.55f, 0.36f); line(r, (-1.8f + 1.15f * i) * w, -12.8f + 1.7f * ((i * 7) % 3), (-1.75f + 1.15f * i) * w, -11.7f + 1.7f * ((i * 7) % 3), 0.22f); } }
                case 4 -> { for (int i = 0; i < 4; i++) poly(i % 2 == 0 ? 0xF0C040 : INK, (-1.8f + 0.9f * i) * w, -10, (-0.9f + 0.9f * i) * w, -10, (-1.2f + 0.9f * i) * w, -8.9f, (-2.1f + 0.9f * i) * w, -8.9f); }
                default -> { for (int i = 0; i < 4; i++) line(shade(shade(m)), -1.2f * w, -12.6f + 0.75f * i, 1.4f * w, -12.6f + 0.75f * i, 0.3f); }
            }
        }

        static void pack(Look k, float time) {
            float w = k.wide;
            switch (k.pack) {
                case 1 -> { plate(k.metal2, -4 * w, -14, -1.5f * w, -8.6f, 0.6f); light(k.glow, ((time * 0.8f + k.beat) % 1) < 0.5f ? 1 : 0.3f); c.drawCircle(-3.5f * w, -14.4f, 0.4f, p); }
                case 2 -> { for (int v = 0; v < 2; v++) { plate(MID, (-4.4f + 5.8f * v) * w, -15.6f, (-3 + 5.8f * v) * w, -9, 0.6f); for (int i = 0; i < 2; i++) { float t = (time * 0.6f + 0.5f * i + v * 0.3f) % 1; glaze(0xB0B8C8, 0.4f * (1 - t)); c.drawCircle((-3.7f + 5.8f * v) * w - t, -16 - 3 * t, 0.5f + 0.8f * t, p); } } }
                case 3 -> { float s = 0.5f * (float) Math.sin(time * 1.4f + k.beat); blob(shade(k.accent), -2.6f * w, -13.8f, 2.4f * w, -13.8f, 3 * w, -6, 2 * w + s, -3, -3.8f * w + s, -2.8f, -3.4f * w, -8); }
                case 4 -> { poly(shade(PANEL), 2 * w, -13.6f, 6.4f, -16.4f, 6.8f, -13.8f, 2.4f * w, -11.4f); poly(PANEL, -2 * w, -13.6f, -6.4f, -16.4f, -6.8f, -13.8f, -2.4f * w, -11.4f); if (fine) { line(0x9CC4F4, -4.1f, -15, -4.5f, -12.6f, 0.16f); line(0x9CC4F4, 4.1f, -15, 4.5f, -12.6f, 0.16f); } }
                default -> { }
            }
        }

        private static final int PANEL = 0x3568C8;

        static void head(Look k, float time) {
            int m = k.metal, d = k.metal2;
            crown(k, time);
            switch (k.head) {
                case 0 -> plate(m, -2.5f, -2.2f, 2.6f, 2.1f, 0.5f);
                case 1 -> { blob(shade(m), -2.6f, 1.6f, -2.5f, -0.6f, 0, -2.9f, 2.5f, -0.6f, 2.6f, 1.6f); blob(m, -2.5f, 1.5f, -2.4f, -0.6f, -0.2f, -2.75f, 1.4f, -1, 1.5f, 1.5f); box(d, -2.7f, 1, 2.7f, 1.9f); }
                case 2 -> { plate(m, -1.7f, -2.8f, 1.9f, 2.2f, 0.8f); box(d, -1.7f, -2, 1.9f, -1.6f); }
                case 3 -> { disc(shade(m), 0, -0.2f, 2.6f); disc(m, -0.3f, -0.5f, 2.15f); }
                case 4 -> { plate(m, -3.1f, -2.5f, 3.2f, 1.9f, 0.7f); soft(0x0C141E, -2.4f, -1.9f, 2.6f, 1.3f, 0.5f); }
                case 5 -> { poly(shade(m), -2.7f, -1.6f, 0.6f, -2.5f, 3.6f, 0.2f, 2.4f, 1.8f, -2.3f, 1.8f); poly(m, -2.7f, -1.6f, 0.6f, -2.5f, 1.6f, 0.2f, 0.6f, 1.8f, -2.3f, 1.8f); }
                case 6 -> { blob(shade(m), -2.4f, -1, -1.3f, -3.1f, 1.3f, -3.1f, 2.5f, -1, 1.7f, 0.9f, 1.4f, 2.2f, -1.1f, 2.2f, -1.7f, 0.9f); blob(m, -2.3f, -1, -1.3f, -3, 0.7f, -3, 1.5f, -1, 0.8f, 2, -1.1f, 2, -1.6f, 0.8f); }
                case 7 -> { plate(m, -2.6f, -1.6f, 1.2f, 1.3f, 0.5f); plate(d, 1, -1.3f, 2.7f, 1, 0.3f); }
                case 8 -> { poly(shade(m), -1.8f, -2.4f, 1.9f, -2.4f, 2.8f, 2, -2.7f, 2); poly(m, -1.8f, -2.4f, 0.7f, -2.4f, 1, 2, -2.7f, 2); box(d, -2.8f, 1.5f, 2.9f, 2.2f); }
                default -> { plate(m, -2.3f, -2.3f, 2.5f, 0.6f, 1.1f); plate(d, -1.6f, 0.9f, 2, 2, 0.4f); }
            }
            float x = k.head == 7 ? 1.75f : 0.5f, y = k.head == 9 ? -0.8f : -0.35f, blink = blinks(k, time) ? 0.2f : 1;
            if (!plain && k.head != 4 && (k.eyes == 0 || k.eyes == 6)) soft(INK, x - 2, y - 0.75f, x + 1.9f, y + 0.75f, 0.6f);
            if (dark > 0) glow(k.glow, x, y, 3, 0.35f * dark);
            light(k.glow, blink);
            switch (k.head == 7 ? 1 : k.eyes) {
                case 0 -> c.drawRect(x - 1.6f, y - 0.32f, x + 1.5f, y + 0.32f, p); // visor
                case 1 -> { disc(INK, x, y, 1.12f); light(k.glow, blink); c.drawCircle(x, y, 0.8f, p); light(WHITE, blink); c.drawCircle(x - 0.2f, y - 0.25f, 0.28f, p); }
                case 2 -> pair(k, x, y, 0.62f, blink);
                case 3 -> { for (int i = 0; i < 3; i++) { disc(INK, x - 1.2f + 1.2f * i, y + (i == 1 ? -0.6f : 0.2f), 0.55f); light(k.glow, blink); c.drawCircle(x - 1.2f + 1.2f * i, y + (i == 1 ? -0.6f : 0.2f), 0.4f, p); } }
                case 4 -> { c.drawRect(x - 1.3f, y - 0.5f, x - 0.5f, y + 0.5f, p); c.drawRect(x + 0.5f, y - 0.5f, x + 1.3f, y + 0.5f, p); }
                case 5 -> { p.setStyle(Paint.Style.STROKE); p.setStrokeWidth(0.36f); for (int v = -1; v <= 1; v += 2) { rect.set(x + v * 0.95f - 0.55f, y - 0.4f, x + v * 0.95f + 0.55f, y + 0.8f); c.drawArc(rect, 180, 180, false, p); } p.setStyle(Paint.Style.FILL); } // happy
                case 6 -> { float s = 1.15f * (float) Math.sin(time * 2.2f + k.beat); light(k.glow, 0.35f); c.drawRect(x - 1.7f, y - 0.14f, x + 1.6f, y + 0.14f, p); light(k.glow, 1); c.drawRect(x + s - 0.5f, y - 0.36f, x + s + 0.5f, y + 0.36f, p); }
                default -> { pair(k, x - 0.2f, y, 0.85f, blink); disc(MID, x + 0.75f, y, 0.18f); } // one eye larger
            }
            if (!plain && k.head != 7 && k.head != 5) switch ((k.crown + k.finish) % 4) { // a mouth, or a grille
                case 0 -> { for (int i = 0; i < 4; i++) line(k.head == 4 ? k.glow : INK, x - 0.9f + 0.6f * i, 0.85f, x - 0.9f + 0.6f * i, 1.4f, 0.24f); }
                case 1 -> line(k.head == 4 ? k.glow : INK, x - 0.8f, 1.05f, x + 0.9f, 1.05f, 0.28f);
                case 2 -> arc(k.head == 4 ? k.glow : INK, x, 0.6f, 0.8f, 0.6f, 0.26f, 20, 140);
                default -> { }
            }
        }

        static void pair(Look k, float x, float y, float r, float blink) {
            for (int v = -1; v <= 1; v += 2) {
                float s = v < 0 ? r : Math.min(r, 0.62f);
                disc(INK, x + v * 0.98f, y, s + 0.17f);
                light(k.glow, blink);
                c.drawCircle(x + v * 0.98f, y, s, p);
            }
        }

        static void crown(Look k, float time) {
            int d = k.metal2;
            boolean on = ((time * 0.7f + k.beat) % 1) < 0.5f;
            switch (k.crown) {
                case 1 -> { line(MID, 0, -2, -0.3f, -5, 0.32f); light(k.glow, on ? 1 : 0.4f); c.drawCircle(-0.3f, -5.1f, 0.55f, p); }
                case 2 -> { for (int v = -1; v <= 1; v += 2) { line(MID, v * 1.2f, -1.8f, v * 2.3f, -4.7f, 0.3f); disc(k.accent, v * 2.3f, -4.7f, 0.42f); } }
                case 3 -> { line(MID, -0.9f, -2, -1.3f, -3.9f, 0.4f); c.save(); c.translate(-1.3f, -4.2f); c.rotate(-30 + 18 * (float) Math.sin(time * 0.8f + k.beat)); blob(shade(STEEL), -1.7f, -0.7f, 0, 0.5f, 1.7f, -0.7f, 0, -0.3f); line(MID, 0, 0, 0, -1.4f, 0.2f); disc(k.accent, 0, -1.5f, 0.28f); c.restore(); }
                case 4 -> { poly(shade(k.accent), 1.4f, -1.9f, -0.4f, -4.4f, -2.9f, -4, -2.2f, -1); poly(k.accent, 0.5f, -1.9f, -0.6f, -4.2f, -2.8f, -3.9f, -2.2f, -1.2f); }
                case 5 -> { for (int v = -1; v <= 1; v += 2) { disc(shade(d), v * 2.7f, -0.2f, 1); disc(k.accent, v * 2.8f, -0.2f, 0.55f); } }
                case 6 -> { glow(0xFF8A48, 0, -3, 2.2f, on ? 0.6f : 0.15f); soft(DARK, -1, -2.9f, 1, -2, 0.2f); light(0xFF8A48, on ? 1 : 0.5f); rect.set(-0.75f, -3.7f, 0.75f, -2.3f); c.drawOval(rect, p); }
                case 7 -> { for (int v = -1; v <= 1; v += 2) poly(v < 0 ? d : shade(d), v * 1.4f, -1.7f, v * 2.5f, -1.2f, v * 3, -4.2f); }
                default -> { }
            }
        }
    }

    // ---------------------------------------------------------------- insects

    /**
     * Moths: fluffy, with feathers for antennae, four arms and two pairs of patterned wings. A wing is an outline from
     * its root round to its root again; every band is that outline drawn smaller, so it follows the wing's own edge, and
     * every spot is placed by how far round and how far out it sits. So any pattern fits any shape.
     */
    static final class MothArt {
        static final String[] NAMES = {"Sheep moth", "Cecropia", "Io", "Polyphemus", "Rosy maple", "Luna", "Comet", "Emperor", "Death's-head", "Garden tiger",
                "Giant leopard", "Elephant hawk", "Red underwing", "Bella", "Bee hawk", "Silk moth", "Atlas", "Cinnabar", "Brimstone", "One of a kind"};
        static final int MIXED = 19;
        /** forewing, hindwing, pattern, antennae, fur, belly, then the wings: ground, margin, pale, bright, dark */
        private static final int[][] KINDS = {
                {3, 0, 0, 0, 0xE6A436, 0xF8DC98, 0x241F28, 0xF4B83C, 0xF0A48C, 0xE4567A, 0x141018},
                {1, 0, 1, 0, 0xC8442C, 0xF4E8DE, 0x62504A, 0xD8C0A0, 0xFAF0E6, 0xDC5430, 0x2A2228},
                {0, 0, 2, 0, 0xEEB02E, 0xFBE49C, 0xF6D044, 0xE4AC30, 0xFFF4D0, 0xE0685C, 0x1C1A24},
                {1, 0, 3, 0, 0xB08E62, 0xEADAB8, 0xC2A278, 0xDAC4A0, 0xE8B4CC, 0x5C84C0, 0x2E2630},
                {0, 0, 4, 1, 0xF6D048, 0xFFF0B0, 0xF8E078, 0xFFF2C0, 0xFBC8DC, 0xE070A8, 0xB04880},
                {0, 1, 5, 0, 0xF0EEE0, 0xFFFFFF, 0xAEDC9C, 0xD4EEBC, 0xF8F4D0, 0x8A3450, 0x4C3A48},
                {0, 1, 5, 0, 0xE4B238, 0xF8E4A4, 0xF0CA44, 0xF6E07C, 0xFFF2C0, 0xAC462C, 0x5A2A24},
                {0, 3, 6, 0, 0xD4CCC4, 0xFFFFFF, 0xB4AAA8, 0x857C84, 0xF6F0EA, 0xC86848, 0x2C262E},
                {2, 2, 7, 2, 0x54443C, 0xE8B444, 0x42343A, 0x8A5E3C, 0xD8C8A8, 0xECB23C, 0x1E181C},
                {3, 0, 8, 1, 0x8E4C30, 0xEE8C5C, 0x5E4034, 0xF8F0E0, 0xFFFFFF, 0xE85C30, 0x20283C},
                {3, 0, 9, 2, 0xF2F0EC, 0xFFFFFF, 0xF6F4F0, 0xD6D4DA, 0xFFFFFF, 0x4C6CA8, 0x22222C},
                {2, 2, 10, 2, 0xB2A258, 0xF2C4CC, 0xB6A65E, 0xE88CA4, 0xF8D0D8, 0xDC5C84, 0x3A2630},
                {3, 3, 11, 2, 0x8C8684, 0xD8D2CC, 0x9C9690, 0x625E60, 0xECE6DE, 0xE24C34, 0x26222A},
                {3, 0, 12, 2, 0xF2E4D4, 0xFFFFFF, 0xF09048, 0xF8F0E4, 0xFFFFFF, 0xF28CA0, 0x26222A},
                {2, 2, 13, 2, 0xC6B444, 0xF6EEB4, 0xC4E0EA, 0x5E3A2A, 0xFFFFFF, 0x94442E, 0x2A2024},
                {0, 0, 14, 0, 0xF4F0E8, 0xFFFFFF, 0xF6F1E6, 0xE2D6C0, 0xFFFFFF, 0xD4C09C, 0x9A8A76},
                {1, 0, 1, 0, 0xB4562C, 0xF2DCBC, 0xB45C32, 0xE4B068, 0xFBF0DC, 0x7E3222, 0x3A2420},
                {3, 0, 15, 2, 0x3A3540, 0x7A7480, 0x3C3842, 0x2A2630, 0xF08C8C, 0xDC3A40, 0x1C1A22},
                {0, 3, 14, 2, 0xF0D644, 0xFFF6B8, 0xF6E25C, 0xE0BE38, 0xFFF6C0, 0xB8683C, 0x7A5234}};
        static final String[] FLIES = {"Blue morpho", "Tiger swallowtail", "Pipevine swallowtail", "Zebra swallowtail", "Monarch", "Zebra longwing", "Malachite", "Buckeye", "Painted lady", "Orange-barred sulphur",
                "Orangetip", "Checkered white", "Purple hairstreak", "Blue copper", "American copper", "Red-spotted purple", "Tortoiseshell", "Crimson patch", "White peacock", "Bluewing", "Wood satyr", "Daggerwing", "Comma", "Rusty-tipped page", "One of a kind"};
        static final int FLY_MIXED = 24;
        /** butterflies, laid out as KINDS */
        private static final int[][] FLY = {
                {4, 4, 20, 3, 0x3E4C74, 0x9CD0F4, 0x2A96F0, 0x1A1C2C, 0xF4F6FC, 0xD8603C, 0x12141F},
                {4, 5, 21, 3, 0xE2C048, 0xFFF0B0, 0xF8D84C, 0x24202A, 0xFFF0A8, 0xE8703C, 0x1C1A22},
                {4, 5, 28, 3, 0x3A4664, 0x8CC4E4, 0x223254, 0x1A2238, 0xF0F4FA, 0x38A0D0, 0x141A2A},
                {4, 5, 31, 3, 0xDCDAD6, 0xFFFFFF, 0xF6F4EE, 0x24222C, 0xFFFFFF, 0xD83C48, 0x22202A},
                {4, 4, 22, 3, 0x4A4044, 0xF6E2D0, 0xF08A30, 0x1E1A20, 0xFFFFFF, 0xF8B050, 0x1A161C},
                {5, 6, 23, 3, 0x44403C, 0xF4ECB0, 0x241F24, 0x1A161A, 0xF6F0A8, 0xE0584C, 0x161216},
                {4, 3, 24, 3, 0x66603C, 0xD4ECA4, 0x3A2E24, 0x2A2018, 0xD8F0A0, 0x84CC48, 0x241C16},
                {4, 4, 25, 3, 0xA07850, 0xECD4B0, 0xA0764C, 0x6E4E34, 0xF4E4C4, 0xE87838, 0x2C2024},
                {4, 4, 29, 3, 0xB87848, 0xF6DEC4, 0xEE9850, 0x3A2A28, 0xFFFFFF, 0xDC6C34, 0x2A2022},
                {4, 4, 26, 3, 0xE8CC50, 0xFFF6C0, 0xFAE450, 0xF0C838, 0xFFF8C0, 0xF09030, 0x8A6A30},
                {4, 4, 26, 3, 0xE4DFCE, 0xFFFFFF, 0xF8F4E4, 0xD8D4C0, 0xFFFFFF, 0xF49A38, 0x4A423A},
                {4, 4, 27, 3, 0xCDCED6, 0xFFFFFF, 0xFAFAFA, 0x9A9DAA, 0xFFFFFF, 0x7C808C, 0x3A3C48},
                {4, 5, 28, 3, 0x7660A0, 0xE4D6F4, 0x3E3056, 0x2A2038, 0xE8DCF8, 0x8C5CE0, 0x1E1828},
                {4, 4, 20, 3, 0x7084BC, 0xDCE8FC, 0x7CA4F4, 0x4C5C98, 0xFFFFFF, 0xC4D4FC, 0x34406C},
                {4, 3, 29, 3, 0x8C7060, 0xF0E0D0, 0xF07C2C, 0x4A3C3C, 0xF8D8B0, 0xE8602C, 0x2A2226},
                {4, 3, 28, 3, 0x3E4A70, 0xA0C4E8, 0x242C50, 0x181C34, 0xB0D8F4, 0x4C80DC, 0x14162A},
                {4, 3, 30, 3, 0x6A4E3E, 0xF4D09C, 0x3E2C2A, 0x241C20, 0xFCD890, 0xF07030, 0x1E181A},
                {4, 4, 28, 3, 0x583A38, 0xF4B8A8, 0x322224, 0x201618, 0xFFFFFF, 0xE4442E, 0x1A1214},
                {4, 3, 25, 3, 0xC4BCB4, 0xFFFFFF, 0xECE8E4, 0xC89860, 0xFFFFFF, 0xE8A050, 0x3C3438},
                {4, 4, 31, 3, 0x3E4878, 0xACD0F4, 0x5CA4E8, 0x1C1E34, 0xFFFFFF, 0x3C5CC0, 0x181A2C},
                {4, 4, 25, 3, 0x98846C, 0xE4D4BC, 0xA48E70, 0x7C684E, 0xF0E4C8, 0xC8A870, 0x2C2420},
                {4, 1, 32, 3, 0xC87838, 0xF8DCB0, 0xEE9038, 0xB85020, 0xFCD898, 0xD86828, 0x3A2418},
                {4, 3, 29, 3, 0xB0683C, 0xF0CCA0, 0xDC7C34, 0x6A4030, 0xF8D0A0, 0xC05C28, 0x30201C},
                {4, 3, 33, 3, 0x7A4E3A, 0xF6DCBE, 0x4E322C, 0xEC8E3C, 0xFFF4E4, 0xF2A860, 0x2A1C1A}};
        private static final int[] FLY_EYES = {0x2A2430, 0x2C4C6E, 0x2E5C48, 0x6A3C24, 0x54347A, 0x7A2C44};

        private static final int[] EYES = {0x2A2430, 0x2A2430, 0x4A2A34, 0x2C3E4E, 0x3E2E58, 0x5A3420};

        static void look(Look k) {
            if (k.sub == 1) {
                dress(k, chance(0.62f) ? roll(FLY_MIXED) : FLY_MIXED);
                k.eye = FLY_EYES[roll(FLY_EYES.length)];
                k.style = roll(3); // the marks on its face
                k.hat = chance(0.12f) ? 1 : 0;
                k.wide *= 0.9f;
                k.digit = false;
                return;
            }
            dress(k, chance(0.62f) ? roll(MIXED) : MIXED);
            k.eye = EYES[roll(EYES.length)];
            k.style = roll(3); // how thick its ruff is
            k.hat = chance(0.12f) ? 1 : 0;
            k.wide *= 1.04f;
            k.tall *= 0.94f;
            k.digit = false;
        }

        /** the same moth with another kind's wings and fur */
        static Look dress(Look k, int kind) {
            k.coat = kind;
            k.alu = false;
            if (k.sub == 1) {
                k.wing = FLY[kind < FLY_MIXED ? kind : roll(FLY_MIXED)].clone();
                if (kind == FLY_MIXED) {
                    int[] shape = FLY[roll(FLY_MIXED)], pattern = FLY[roll(FLY_MIXED)];
                    while (pattern[2] == k.wing[2]) pattern = FLY[roll(FLY_MIXED)];
                    k.wing[0] = shape[0];
                    k.wing[1] = any(shape[1], 1, 3, 4, 5, 6);
                    k.wing[2] = pattern[2];
                }
            } else if (kind < MIXED) k.wing = KINDS[kind].clone();
            else { // shape, pattern and colors from three different kinds
                k.wing = KINDS[roll(MIXED)].clone();
                int[] shape = KINDS[roll(MIXED)], pattern = KINDS[roll(MIXED)];
                while (pattern[2] == k.wing[2]) pattern = KINDS[roll(MIXED)];
                k.wing[0] = shape[0];
                k.wing[1] = shape[1];
                k.wing[2] = pattern[2];
                k.wing[3] = roll(3);
            }
            for (int i = 4; i < 11; i++) k.wing[i] = near(k.wing[i], 4);
            k.skin = k.wing[4];
            k.belly = k.wing[5];
            k.mark = k.wing[10];
            k.hair = k.wing[9];
            return k;
        }

        private static final float[][] FORE = {
                {0, 0, -3.4f, -3.2f, -7.2f, -5.2f, -9.6f, -5, -10, -2.6f, -8.2f, 0.6f, -4.4f, 2.3f},
                {0, 0, -3.4f, -3.6f, -7.2f, -5.7f, -10.2f, -5.6f, -11, -3.8f, -9.4f, -1.9f, -7.8f, 0.8f, -4.2f, 2.3f},
                {0, 0, -4, -3.6f, -7.8f, -6, -10.8f, -6.9f, -9.6f, -4, -6.8f, -0.6f, -3.4f, 1.4f},
                {0, 0, -4, -2.6f, -8.2f, -4.2f, -10.2f, -3.7f, -9.6f, -1.1f, -7.2f, 1.5f, -3.8f, 2.3f},
                {0, 0, -2.8f, -4.2f, -6.2f, -7, -9, -7.6f, -9.7f, -5.8f, -8.6f, -2.2f, -6.8f, 0.9f, -3.6f, 1.7f},
                {0, 0, -4.2f, -3.4f, -8.4f, -5.2f, -11.2f, -5, -11.3f, -3.3f, -8.2f, -0.6f, -3.8f, 1.2f}};
        private static final float[][] HIND = {
                {0, 0, -3.6f, -0.6f, -6.7f, 1, -7.4f, 3.8f, -5.6f, 6.2f, -2.8f, 6.5f, -0.7f, 4},
                {0, 0, -3.6f, -0.4f, -6.2f, 1.4f, -6.3f, 4.2f, -5.4f, 6.6f, -5.7f, 9, -7.2f, 11, -5.7f, 11.3f, -4, 9.2f, -3.3f, 6.6f, -1.8f, 5.4f, -0.4f, 3},
                {0, 0, -3.3f, -0.8f, -5.8f, 0.7f, -5.7f, 2.8f, -3.6f, 4.1f, -1.3f, 3.5f},
                {0, 0, -3.4f, -0.5f, -6, 0.6f, -6.3f, 1.8f, -7.2f, 2.5f, -6.6f, 3.6f, -7, 4.7f, -5.8f, 5.2f, -5.5f, 6.4f, -4.2f, 6.1f, -3.3f, 7, -2.2f, 6, -0.7f, 4},
                {0, 0, -3.8f, -0.9f, -6.9f, 0.5f, -8, 3.2f, -7.1f, 6, -4.6f, 7.6f, -1.9f, 7, -0.5f, 4},
                {0, 0, -3.8f, -0.9f, -6.7f, 0.5f, -7.5f, 3, -6.7f, 5.4f, -6.2f, 7, -6.9f, 9.2f, -6.1f, 9.9f, -5.1f, 8.9f, -4.6f, 7.3f, -3, 7.2f, -1.3f, 6.4f, -0.4f, 3.6f},
                {0, 0, -3.8f, -0.8f, -7.4f, 0, -8.6f, 1.6f, -7.6f, 3.6f, -4.8f, 4.8f, -2, 4.7f, -0.5f, 3}};
        private static final float[] small = new float[28];

        private static float[] o;
        private static boolean behind;
        private static float qx, qy;

        private static int tint(int rgb) { return behind ? mix(rgb, shade(rgb), 0.75f) : rgb; }

        /** the wing's outline at a part of its size */
        private static void layer(int rgb, float f) {
            float[] a = o.length == small.length ? small : new float[o.length];
            for (int i = 0; i < o.length; i++) a[i] = o[i] * f;
            blob(tint(rgb), a);
        }

        /** a place on the wing: u 0 at the leading edge to 1 at the trailing one, r 0 at the root to 1 at the margin */
        private static void place(float u, float r) {
            int n = o.length / 2 - 2;
            float at = 1 + u * n;
            int i = Math.min(n, (int) at);
            float t = at - i;
            qx = (o[2 * i] + (o[2 * i + 2] - o[2 * i]) * t) * r;
            qy = (o[2 * i + 1] + (o[2 * i + 3] - o[2 * i + 1]) * t) * r;
        }

        /** a stretch of a line across the wing, heavier at its beginning */
        private static void part(int rgb, float r, float w, float u0, float u1) {
            place(u0, r);
            for (int i = 1; i <= 5; i++) {
                float x = qx, y = qy;
                place(u0 + (u1 - u0) * i / 5, r);
                line(tint(rgb), x, y, qx, qy, w * (1.15f - 0.13f * i));
                c.drawCircle(qx, qy, w * (1.15f - 0.13f * i) / 2, p);
            }
        }

        /** a row of spots along the margin */
        private static void row(int rgb, float r, int n, float size) {
            if (!plain) for (int i = 0; i < n; i++) dot(rgb, 0.24f + 0.68f * (i + 0.5f) / n, r, size);
        }

        private static void dot(int rgb, float u, float r, float size) {
            place(u, r);
            disc(tint(rgb), qx, qy, size);
        }

        /** a long mark that lies along the wing's veins */
        private static void streak(int rgb, float u, float r0, float r1, float w) {
            place(u, r0);
            float x0 = qx, y0 = qy;
            place(u, r1);
            float dx = qx - x0, dy = qy - y0, l = Math.max(0.01f, (float) Math.sqrt(dx * dx + dy * dy)), nx = -dy / l * w, ny = dx / l * w;
            blob(tint(rgb), x0, y0, x0 + dx * 0.4f + nx, y0 + dy * 0.4f + ny, qx + nx * 0.7f, qy + ny * 0.7f, qx - nx * 0.7f, qy - ny * 0.7f, x0 + dx * 0.4f - nx, y0 + dy * 0.4f - ny);
        }

        /** a line across the wing, straight or in waves */
        private static void band(int rgb, float r, float w, float wave) {
            int n = wave == 0 ? 8 : 16;
            place(0.1f, r);
            for (int i = 1; i <= n; i++) {
                float x = qx, y = qy;
                place(0.1f + 0.86f * i / n, r + (i % 2 == 0 ? 0 : wave));
                line(tint(rgb), x, y, qx, qy, w);
                if (w > 0.4f) c.drawCircle(qx, qy, w / 2, p);
            }
        }

        private static void eye(int ring, int fill, int middle, float u, float r, float size) {
            place(u, r);
            disc(tint(ring), qx, qy, size);
            disc(tint(fill), qx, qy, size * 0.76f);
            if (plain) return;
            disc(tint(middle), qx + size * 0.08f, qy + size * 0.1f, size * 0.34f);
            if (fine) disc(tint(0xF8F8FF), qx - size * 0.26f, qy - size * 0.3f, size * 0.15f);
        }

        /** both pairs, behind the body: slowly fanned while they stand, held closer as they walk */
        static void wings(Look k, float walk, float time) {
            if (k.sub == 1) {
                raised(k, walk, time);
                return;
            }
            float fan = 0.5f + 0.5f * (float) Math.sin(time * 2.8f + k.beat), open = k.spread >= 0 ? k.spread : (k.alu ? 0.1f + 0.14f * fan : 0.42f + 0.16f * fan) * (1 - 0.45f * walk) + 0.05f * walk * (float) Math.sin(time * 11.2f + k.beat);
            for (int side = 1; side >= 0; side--) {
                behind = side == 1;
                c.save();
                c.translate(side == 1 ? 1.1f : -0.9f, -12.9f);
                float size = k.child ? 0.68f : 1.16f, narrow = 0.72f + 0.28f * open;
                c.scale((side == 1 ? -0.84f : 1) * size * narrow, size);
                c.save();
                c.translate(-0.2f, 1.2f);
                boolean tails = k.wing[1] == 1;
                c.rotate((tails ? -10 : -24) * (1 - open));
                if (tails) c.scale(0.9f, 0.86f);
                o = HIND[k.wing[1]];
                pattern(k.wing, false);
                c.restore();
                c.rotate(-66 * (1 - open));
                o = FORE[k.wing[0]];
                pattern(k.wing, true);
                c.restore();
            }
        }

        /** a butterfly holds its wings up, and opens and closes them as it stands; as it walks they beat a little */
        private static void raised(Look k, float walk, float time) {
            float beat = (float) Math.sin(time * 2.8f + k.beat), open = k.spread >= 0 ? k.spread : (0.62f + 0.3f * beat) * (1 - walk) + walk * (0.5f + 0.2f * (float) Math.sin(time * 5.6f + k.beat));
            sheen = open;
            for (int side = 1; side >= 0; side--) {
                behind = side == 1;
                c.save();
                c.translate(side == 1 ? 1 : -0.8f, -12.6f);
                float size = k.child ? 0.68f : 1.14f, narrow = 0.5f + 0.5f * open;
                c.scale((side == 1 ? -0.86f : 1) * size * narrow, size);
                c.save();
                c.translate(-0.2f, 1);
                c.rotate(12 * (1 - open));
                o = HIND[k.wing[1]];
                pattern(k.wing, false);
                c.restore();
                c.rotate(17 * (1 - open));
                o = FORE[k.wing[0]];
                pattern(k.wing, true);
                c.restore();
            }
        }

        /** how far open the wings are, which moves the light on the ones that shine */
        private static float sheen;

        private static void butterfly(int[] w, boolean fore) {
            int ground = w[6], margin = w[7], pale = w[8], hot = w[9], ink = w[10], blue = 0x4C8CDC;
            switch (w[2]) {
                case 20 -> { // all sheen inside a dark edge
                    layer(margin, 1);
                    layer(mix(ground, ink, 0.3f), 0.86f);
                    layer(ground, 0.82f);
                    layer(mix(ground, 0x6CDCFF, 0.35f), 0.6f);
                    layer(mix(ground, ink, 0.25f), 0.24f);
                    if (!plain) streak(mix(ground, WHITE, 0.55f), 0.25f + 0.5f * sheen, 0.25f, 0.76f, 0.42f);
                    row(pale, 0.93f, 7, 0.17f);
                    if (!fore) row(hot, 0.87f, 4, 0.17f);
                }
                case 21 -> { // a tiger's stripes
                    layer(margin, 1);
                    layer(ground, 0.8f);
                    row(pale, 0.9f, fore ? 7 : 5, fore ? 0.32f : 0.36f);
                    if (fore) {
                        for (int i = 0; i < 4; i++) { // from the front edge back, each longer than the last
                            float f = 0.8f - 0.18f * i, x = o[4] * f, y = o[5] * f;
                            place(0.72f, f * 0.8f);
                            float reach = 0.42f + 0.19f * i, ex = x + (qx - x) * reach, ey = y + (qy - y) * reach;
                            poly(tint(ink), x - 0.5f, y - 0.42f, x + 0.42f, y + 0.36f, ex + 0.16f, ey + 0.05f, ex - 0.16f, ey - 0.05f);
                        }
                    } else {
                        row(mix(blue, ink, 0.15f), 0.77f, 4, 0.5f);
                        part(ink, 0.36f, 0.6f, 0.1f, 0.8f);
                        dot(hot, 0.88f, 0.78f, 0.55f);
                        dot(hot, 0.16f, 0.78f, 0.45f);
                    }
                }
                case 22 -> { // stained glass
                    layer(ink, 1);
                    layer(ground, 0.82f);
                    layer(mix(ground, hot, 0.6f), 0.5f);
                    if (fore) { part(ink, 0.76f, 1.3f, 0.12f, 0.42f); if (!plain) for (int i = 0; i < 3; i++) dot(hot, 0.2f + 0.1f * i, 0.76f, 0.34f); }
                    if (!plain) for (int i = 0; i < 6; i++) { place(0.14f + 0.15f * i, 0.86f); line(tint(ink), 0, 0, qx, qy, 0.32f); }
                    if (!plain) part(ink, 0.42f, 0.3f, 0.2f, 0.85f);
                    row(pale, 0.95f, 9, 0.17f);
                    row(pale, 0.87f, 8, 0.2f);
                }
                case 23 -> { // long bars
                    layer(ink, 1);
                    layer(ground, 0.94f);
                    if (fore) {
                        streak(pale, 0.72f, 0.08f, 0.8f, 0.36f);
                        streak(pale, 0.4f, 0.4f, 0.72f, 0.42f);
                        streak(pale, 0.3f, 0.74f, 0.92f, 0.36f);
                    } else {
                        part(pale, 0.42f, 1.05f, 0.12f, 0.9f);
                        row(pale, 0.82f, 8, 0.24f);
                        dot(hot, 0.94f, 0.3f, 0.3f);
                    }
                }
                case 24 -> { // windows of green
                    layer(margin, 1);
                    layer(ground, 0.94f);
                    for (int i = 0; i < 5; i++) streak(i % 2 == 0 ? hot : mix(hot, pale, 0.35f), 0.2f + 0.165f * i, fore ? 0.52f : 0.2f, 0.74f, fore ? 0.52f : 0.6f);
                    if (fore) for (int i = 0; i < 3; i++) streak(hot, 0.26f + 0.27f * i, 0.12f, 0.44f, 0.46f);
                    row(mix(hot, pale, 0.4f), 0.86f, 6, 0.27f);
                }
                case 25 -> { // eyes that stare back
                    layer(margin, 1);
                    if (fine) band(pale, 0.95f, 0.14f, 0.02f);
                    layer(mix(ground, pale, 0.35f), 0.88f);
                    layer(ground, 0.82f);
                    if (fore) {
                        part(hot, 0.34f, 0.5f, 0.1f, 0.4f);
                        part(hot, 0.5f, 0.5f, 0.1f, 0.36f);
                        if (!plain) part(pale, 0.7f, 0.85f, 0.14f, 0.5f);
                        eye(hot, ink, blue, 0.68f, 0.68f, 0.95f);
                        eye(pale, ink, blue, 0.34f, 0.76f, 0.5f);
                    } else {
                        if (!plain) band(hot, 0.86f, 0.4f, 0);
                        eye(hot, ink, 0xB070C0, 0.34f, 0.6f, 1.25f);
                        eye(pale, ink, blue, 0.72f, 0.64f, 0.85f);
                    }
                }
                case 26 -> { // colored tips
                    layer(fore ? ink : margin, 1);
                    layer(ground, 0.95f);
                    if (fore) {
                        blobAt(ink, 0.12f, 0.6f, 0.96f);
                        blobAt(hot, 0.15f, 0.55f, 0.9f);
                        dot(ink, 0.36f, 0.5f, 0.3f);
                    } else {
                        layer(mix(ground, hot, 0.45f), 0.95f);
                        layer(ground, 0.76f);
                    }
                    if (!plain) layer(mix(ground, WHITE, 0.3f), 0.4f);
                }
                case 27 -> { // ink on paper
                    layer(ink, 1);
                    layer(ground, 0.96f);
                    if (!plain) for (int i = 0; i < 6; i++) streak(fore ? ink : margin, 0.18f + 0.14f * i, 0.8f, 0.95f, 0.5f);
                    if (fore) { part(ink, 0.5f, 0.95f, 0.14f, 0.36f); dot(margin, 0.5f, 0.68f, 0.5f); dot(margin, 0.74f, 0.66f, 0.45f); }
                    layer(mix(ground, margin, 0.4f), 0.22f);
                }
                case 28 -> { // a glow in the dark
                    layer(ink, 1);
                    layer(margin, 0.95f);
                    layer(ground, 0.86f);
                    layer(mix(ground, hot, 0.55f), fore ? 0.62f : 0.8f);
                    layer(hot, fore ? 0.54f : 0.72f);
                    layer(mix(ground, hot, 0.35f), 0.26f);
                    if (!plain) streak(mix(hot, WHITE, 0.5f), 0.25f + 0.5f * sheen, 0.28f, fore ? 0.5f : 0.68f, 0.36f);
                    row(pale, 0.9f, 7, 0.22f);
                    if (fore) row(mix(pale, hot, 0.4f), 0.76f, 5, 0.2f);
                }
                case 29 -> { // freckled
                    layer(ink, 1);
                    layer(margin, 0.96f);
                    layer(ground, 0.84f);
                    layer(mix(ground, hot, 0.55f), 0.42f);
                    if (fore) {
                        blobAt(margin, 0.13f, 0.42f, 0.92f);
                        row(pale, 0.9f, 3, 0.2f);
                        if (!plain) for (int i = 0; i < 3; i++) dot(pale, 0.18f + 0.09f * i, 0.76f, 0.3f);
                        part(ink, 0.48f, 0.55f, 0.12f, 0.34f);
                        for (int i = 0; i < 4; i++) dot(ink, 0.48f + 0.13f * i, i % 2 == 0 ? 0.62f : 0.46f, 0.36f);
                    } else {
                        for (int i = 0; i < 5; i++) dot(ink, 0.2f + 0.15f * i, 0.68f, 0.32f);
                        dot(ink, 0.4f, 0.4f, 0.34f);
                        row(hot, 0.89f, 5, 0.22f);
                    }
                }
                case 30 -> { // embers round the edge
                    layer(ink, 1);
                    if (!plain) row(blue, 0.95f, 8, 0.16f);
                    layer(hot, 0.89f);
                    layer(pale, 0.72f);
                    layer(ground, 0.66f);
                    if (fore) { dot(hot, 0.26f, 0.48f, 0.55f); dot(hot, 0.3f, 0.26f, 0.42f); dot(pale, 0.17f, 0.8f, 0.3f); }
                    layer(mix(ground, hot, 0.2f), 0.2f);
                }
                case 31 -> { // bands across
                    layer(margin, 1);
                    layer(ground, 0.9f);
                    if (fore) {
                        band(margin, 0.76f, 0.6f, 0);
                        band(margin, 0.54f, 0.65f, 0);
                        band(margin, 0.32f, 0.6f, 0);
                        row(pale, 0.95f, 6, 0.16f);
                    } else {
                        band(margin, 0.7f, 0.75f, 0);
                        part(margin, 0.4f, 0.65f, 0.1f, 0.9f);
                        dot(hot, 0.9f, 0.58f, 0.55f);
                        dot(blue, 0.68f, 0.82f, 0.32f);
                        dot(blue, 0.52f, 0.84f, 0.32f);
                    }
                }
                case 32 -> { // pinstripes
                    layer(margin, 1);
                    layer(ground, 0.92f);
                    layer(mix(ground, pale, 0.3f), 0.55f);
                    for (int i = 0; i < 3; i++) band(ink, 0.3f + 0.22f * i, 0.2f, 0);
                    if (!fore) { dot(ink, 0.8f, 0.76f, 0.36f); if (!plain) dot(blue, 0.8f, 0.76f, 0.18f); }
                }
                default -> { // dipped in rust
                    layer(ink, 1);
                    layer(margin, 0.96f);
                    if (fore) layer(hot, 0.84f);
                    layer(pale, fore ? 0.66f : 0.92f);
                    layer(ground, fore ? 0.61f : 0.86f);
                    layer(mix(ground, margin, 0.25f), 0.34f);
                    if (!plain && !fore) band(margin, 0.74f, 0.24f, 0.02f);
                }
            }
            if (fine && w[2] != 22) veins(mix(ground, ink, 0.6f), 0.11f);
        }

        /** a patch over the outer corner of the wing */
        private static void blobAt(int rgb, float u0, float u1, float r) {
            place(u0, r * 0.66f);
            float ax = qx, ay = qy;
            place(u0 + 0.02f, r);
            float bx = qx, by = qy;
            place((u0 + u1) / 2, r);
            float dx = qx, dy = qy;
            place(u1, r);
            float ex = qx, ey = qy;
            place((u0 + u1) / 2, r * 0.66f);
            blob(tint(rgb), ax, ay, bx, by, dx, dy, ex, ey, qx, qy);
        }

        private static void pattern(int[] w, boolean fore) {
            if (w[2] >= 20) {
                butterfly(w, fore);
                return;
            }
            int ground = w[6], margin = w[7], pale = w[8], hot = w[9], ink = w[10];
            if (w[2] == 13) { // clear as glass, but for the edges
                layer(margin, 1);
                paint(tint(ground));
                glaze(tint(mix(ground, WHITE, 0.35f)), 0.92f);
                float[] a = new float[o.length];
                for (int i = 0; i < o.length; i++) a[i] = o[i] * 0.86f + (i % 2 == 0 ? -0.35f : fore ? -0.05f : 0.22f);
                curve(a);
                layer(hot, 0.3f);
                veins(margin, 0.16f);
                return;
            }
            switch (w[2]) {
                case 0 -> {
                    layer(ink, 1);
                    layer(ground, 0.95f);
                    if (fore) {
                        for (int i = 0; i < 4; i++) streak(i % 2 == 0 ? hot : mix(hot, margin, 0.35f), 0.2f + 0.2f * i, 0.16f + 0.03f * i, 0.42f, 0.44f);
                        for (int i = 0; i < 5; i++) streak(i == 2 ? margin : mix(hot, margin, 0.15f + 0.12f * i), 0.27f + 0.15f * i, 0.52f, 0.7f, 0.46f);
                        if (!plain) for (int i = 0; i < 6; i++) streak(mix(pale, hot, 0.25f), 0.28f + 0.125f * i, 0.8f, 0.91f, 0.3f);
                    } else {
                        layer(margin, 0.84f);
                        layer(ground, 0.6f);
                        layer(margin, 0.5f);
                        if (!plain) for (int i = 0; i < 6; i++) streak(ground, 0.22f + 0.13f * i, 0.72f, 0.9f, 0.2f);
                    }
                }
                case 1 -> {
                    layer(margin, 1);
                    if (fine) band(ink, 0.92f, 0.13f, 0.03f);
                    layer(mix(ground, ink, 0.35f), 0.86f);
                    layer(pale, 0.8f);
                    layer(hot, 0.77f);
                    layer(ground, 0.69f);
                    layer(mix(ground, hot, 0.75f), 0.3f);
                    layer(mix(hot, pale, 0.2f), 0.16f);
                    float u = fore ? 0.5f : 0.45f; // a half moon
                    streak(ink, u, 0.38f, 0.64f, 0.72f);
                    streak(hot, u, 0.41f, 0.62f, 0.56f);
                    streak(pale, u, 0.44f, 0.6f, 0.34f);
                    if (fore) eye(pale, ink, 0x6C8CC8, 0.36f, 0.88f, 0.6f);
                }
                case 2 -> {
                    layer(margin, 1);
                    layer(ground, 0.96f);
                    if (fore) {
                        if (!plain) band(mix(hot, ink, 0.35f), 0.76f, 0.24f, 0.035f);
                        if (!plain) band(mix(margin, ink, 0.25f), 0.38f, 0.2f, 0.06f);
                        dot(mix(hot, ink, 0.4f), 0.36f, 0.56f, 0.5f);
                        dot(mix(ground, hot, 0.4f), 0.4f, 0.57f, 0.24f);
                    } else {
                        layer(hot, 0.88f);
                        layer(ground, 0.79f);
                        band(ink, 0.7f, 0.3f, 0);
                        layer(hot, 0.34f);
                        eye(ink, mix(ink, 0x4C6CA8, 0.35f), WHITE, 0.45f, 0.5f, 1.5f);
                    }
                }
                case 3 -> {
                    layer(margin, 1);
                    layer(pale, 0.86f);
                    layer(ink, 0.82f);
                    layer(ground, 0.77f);
                    layer(mix(ground, margin, 0.6f), 0.42f);
                    if (!plain) band(mix(hot, pale, 0.6f), 0.3f, 0.26f, 0.02f);
                    if (fore) {
                        eye(ink, 0xF0C83C, mix(margin, WHITE, 0.4f), 0.44f, 0.54f, 0.62f);
                        dot(ink, 0.36f, 0.93f, 0.34f);
                    } else {
                        place(0.45f, 0.47f);
                        oval(tint(ink), qx, qy, 1.3f, 1.65f);
                        oval(tint(hot), qx, qy - 0.25f, 0.95f, 1.15f);
                        disc(tint(0xF0C83C), qx, qy + 0.5f, 0.72f);
                        if (!plain) disc(tint(ink), qx, qy + 0.5f, 0.34f);
                    }
                }
                case 4 -> {
                    layer(hot, 1);
                    layer(fore ? ground : pale, 0.76f);
                    if (fine) band(mix(ground, WHITE, 0.4f), 0.75f, 0.3f, 0.03f);
                    layer(fore ? hot : margin, fore ? 0.42f : 0.6f);
                    if (fore) layer(mix(hot, pale, 0.35f), 0.2f);
                }
                case 5 -> {
                    layer(fore ? margin : hot, 1);
                    layer(ground, fore ? 0.97f : 0.95f);
                    layer(margin, 0.74f);
                    layer(ground, 0.7f);
                    if (fore) for (int i = 1; i < 3; i++) line(tint(hot), o[2 * i - 2], o[2 * i - 1], o[2 * i], o[2 * i + 1], 0.62f); // the dark front edge
                    if (fore) line(tint(hot), o[4], o[5], o[6], o[7], 0.5f);
                    eye(hot, pale, ink, fore ? 0.4f : 0.3f, 0.52f, fore ? 0.72f : 0.85f);
                }
                case 6 -> {
                    layer(pale, 1);
                    if (!plain) band(margin, 0.9f, 0.34f, 0.03f);
                    layer(margin, 0.82f);
                    layer(pale, 0.76f);
                    layer(ground, 0.7f);
                    layer(pale, 0.34f);
                    layer(margin, 0.26f);
                    eye(hot, pale, ink, 0.45f, 0.52f, fore ? 1.3f : 1.4f);
                    place(0.45f, 0.52f);
                    disc(tint(ink), qx, qy, 0.78f);
                    if (fine) disc(tint(WHITE), qx - 0.25f, qy - 0.28f, 0.2f);
                }
                case 7 -> {
                    if (fore) {
                        layer(ink, 1);
                        layer(ground, 0.95f);
                        layer(margin, 0.74f);
                        layer(ground, 0.68f);
                        if (!plain) { band(pale, 0.84f, 0.18f, 0.05f); band(mix(margin, hot, 0.4f), 0.48f, 0.3f, 0.06f); }
                        dot(pale, 0.4f, 0.58f, 0.3f);
                    } else {
                        layer(hot, 1);
                        layer(ink, 0.88f);
                        layer(hot, 0.76f);
                        layer(ink, 0.56f);
                        layer(hot, 0.48f);
                    }
                }
                case 8 -> {
                    if (fore) {
                        layer(margin, 1);
                        float[][] at = {{0.2f, 0.3f, 1}, {0.75f, 0.36f, 0.85f}, {0.3f, 0.62f, 1.15f}, {0.62f, 0.62f, 1}, {0.88f, 0.66f, 0.7f}, {0.34f, 0.88f, 0.85f}, {0.54f, 0.88f, 0.75f}, {0.75f, 0.9f, 0.6f}};
                        for (float[] a : at) { place(a[0], a[1]); blob(tint(ground), qx - a[2], qy - 0.3f, qx - 0.1f, qy - 0.85f * a[2], qx + 0.95f * a[2], qy - 0.2f, qx + 0.5f * a[2], qy + 0.7f * a[2], qx - 0.6f * a[2], qy + 0.75f * a[2]); }
                    } else {
                        layer(mix(hot, pale, 0.45f), 1);
                        layer(hot, 0.95f);
                        for (int i = 0; i < 5; i++) {
                            float u = i < 3 ? 0.25f + 0.25f * i : 0.36f + 0.3f * (i - 3), r = i < 3 ? 0.76f : 0.44f;
                            dot(ink, u, r, i < 3 ? 0.88f : 0.7f);
                            if (!plain) dot(mix(ink, 0x5C80D0, 0.5f), u, r, 0.36f);
                        }
                    }
                }
                case 9 -> {
                    layer(margin, 1);
                    layer(ground, 0.96f);
                    for (int row = 0; row < 3; row++) for (int i = 0; i < 3 + row; i++) {
                        float u = 0.2f + 0.68f * (i + 0.5f) / (3 + row), r = 0.36f + 0.25f * row, size = fore ? 0.56f : 0.4f;
                        dot(ink, u, r, size);
                        if (fore && !plain && (i + row) % 4 != 3) dot(row == 0 ? hot : ground, u, r, size * 0.52f);
                    }
                }
                case 10 -> {
                    if (fore) {
                        layer(hot, 1);
                        layer(ground, 0.93f);
                        streak(hot, 0.62f, 0.1f, 0.92f, 0.62f);
                        streak(margin, 0.36f, 0.2f, 0.9f, 0.36f);
                        if (!plain) streak(pale, 0.86f, 0.1f, 0.88f, 0.26f);
                    } else {
                        layer(pale, 1);
                        layer(hot, 0.93f);
                        layer(ink, 0.55f);
                    }
                }
                case 11 -> {
                    if (fore) {
                        layer(margin, 1);
                        layer(ground, 0.95f);
                        layer(mix(ground, pale, 0.5f), 0.62f);
                        layer(mix(ground, margin, 0.35f), 0.42f);
                        if (!plain) { band(ink, 0.8f, 0.22f, 0.06f); band(margin, 0.6f, 0.26f, 0.07f); band(ink, 0.36f, 0.2f, 0.07f); }
                        dot(margin, 0.42f, 0.52f, 0.46f);
                        if (!plain) dot(pale, 0.42f, 0.52f, 0.22f);
                    } else {
                        layer(pale, 1);
                        layer(ink, 0.93f);
                        layer(hot, 0.72f);
                        layer(ink, 0.5f);
                        layer(hot, 0.38f);
                    }
                }
                case 12 -> {
                    layer(ink, 1);
                    layer(fore ? ground : hot, 0.94f);
                    if (fore) for (int row = 0; row < 3; row++) {
                        if (!plain) band(margin, 0.34f + 0.24f * row, 0.95f, 0);
                        for (int i = 0; i < 3 + row; i++) dot(ink, 0.2f + 0.7f * (i + 0.5f) / (3 + row), 0.34f + 0.24f * row, 0.28f);
                    } else {
                        layer(mix(hot, pale, 0.3f), 0.5f);
                        for (int i = 0; i < 3; i++) dot(ink, 0.25f + 0.22f * i, 0.9f, 0.55f);
                    }
                }
                case 16 -> { // dusk, with a hem of light
                    float night = dark;
                    dark *= 0.1f;
                    layer(fore ? hot : mix(pale, hot, 0.55f), 1);
                    dark *= 4;
                    layer(mix(ground, hot, 0.4f), 0.95f);
                    dark = night;
                    if (fore) {
                        layer(mix(ground, hot, 0.14f), 0.88f);
                        layer(ground, 0.78f);
                        layer(mix(ground, margin, 0.45f), 0.6f);
                        layer(margin, 0.4f);
                    } else {
                        layer(mix(pale, hot, 0.12f), 0.92f);
                        layer(pale, 0.76f);
                    }
                    if (!plain) for (int i = 0; i < 3; i++) {
                        place(0.3f + 0.2f * i, 0.93f);
                        glow(hot, qx, qy, 2.6f, 0.1f + 0.2f * night);
                    }
                    if (fine) veins(mix(ground, ink, 0.6f), 0.09f);
                    return;
                }
                case 15 -> {
                    if (fore) {
                        layer(margin, 1);
                        layer(ground, 0.94f);
                        streak(hot, 0.16f, 0.14f, 0.9f, 0.42f);
                        streak(hot, 0.92f, 0.2f, 0.86f, 0.26f);
                        dot(hot, 0.5f, 0.84f, 0.62f);
                        dot(hot, 0.72f, 0.84f, 0.54f);
                    } else {
                        layer(ground, 1);
                        layer(hot, 0.92f);
                    }
                }
                default -> {
                    layer(margin, 1);
                    layer(ground, 0.95f);
                    if (!plain) { band(mix(margin, hot, 0.5f), 0.72f, 0.24f, fore ? 0.02f : 0); band(mix(margin, hot, 0.3f), 0.4f, 0.2f, 0.02f); }
                    dot(hot, 0.42f, 0.55f, 0.36f);
                    if (fore && !plain) streak(mix(ground, hot, 0.7f), 0.34f, 0.84f, 0.95f, 0.5f);
                }
            }
            if (fine) veins(mix(ground, ink, 0.45f), 0.09f);
        }

        private static void veins(int rgb, float w) {
            if (plain) return;
            for (int i = 0; i < 6; i++) {
                place(0.2f + 0.13f * i, 0.94f);
                glaze(tint(rgb), 0.5f);
                line(qx * 0.14f, qy * 0.14f, qx, qy, w);
            }
        }

        /** a feather, or a hawk moth's slender hook */
        private static void antenna(Look k, float x, float y, float turn, boolean far) {
            int rib = far ? shade(mix(k.skin, k.mark, 0.35f)) : mix(k.skin, k.mark, 0.35f), comb = mix(rib, k.mark, 0.5f);
            c.save();
            c.translate(x, y);
            c.rotate(turn);
            if (k.alu) { // broad as leaves, brightest at the tips
                float night = dark;
                dark *= 0.2f;
                int base = far ? shade(WINE) : WINE, tip = far ? mix(PINK, WINE, 0.3f) : PINK;
                if (turn < 0) c.scale(-1, 1); // both arch outward and down
                blob(mix(base, tip, 0.25f), 0, 0, -0.75f, -1.5f, -0.75f, -3, 0.1f, -4.5f, 1.5f, -5.5f, 3.1f, -5.7f, 2.3f, -4.2f, 1.6f, -2.7f, 0.85f, -1.2f);
                blob(mix(base, tip, 0.62f), 0.3f, -2.2f, -0.8f, -2.7f, 0.1f, -4.5f, 1.5f, -5.5f, 3.1f, -5.7f, 2.3f, -4.2f, 1.7f, -2.9f);
                blob(tip, 0.75f, -3.6f, -0.1f, -4.2f, 1.5f, -5.5f, 3.1f, -5.7f, 2.2f, -4.05f);
                float qx0 = 0, qy0 = 0;
                for (int i = 1; i <= 7; i++) { // the shaft, with a rib to each side
                    float t = i / 7.4f, bx = 3.1f * t * t, by = -8 * t + 2.3f * t * t, r = 0.95f * (float) Math.sin(Math.PI * Math.min(1, t * 0.95f));
                    if (fine && i < 7) {
                        int vein = mix(base, bright(tip), 0.4f + 0.1f * i);
                        line(vein, bx, by, bx - r * 0.75f, by - 0.62f * r, 0.13f);
                        line(vein, bx, by, bx + r * 0.95f, by - 0.3f * r, 0.13f);
                    }
                    line(CLAW, qx0, qy0, bx, by, plain ? 0.3f : 0.17f);
                    qx0 = bx;
                    qy0 = by;
                }
                if (!plain) glow(PINK, 1.5f, -4.5f, 2.6f, 0.14f + 0.26f * night);
                dark = night;
            } else if (k.wing[3] == 3) { // a butterfly's, straight, with a knob
                line(comb, 0, 0, 0, -5.4f, plain ? 0.42f : 0.2f);
                oval(comb, 0, -5.6f, 0.36f, 0.66f);
                if (fine) oval(mix(k.belly, k.wing[9], 0.35f), 0, -5.95f, 0.2f, 0.26f);
            } else if (k.wing[3] == 2) {
                float px0 = 0, py0 = 0;
                for (int i = 1; i <= 6; i++) {
                    float ex = 0.055f * i * i * (turn < 0 ? -1 : 1) * 0.8f, ey = -0.82f * i;
                    line(comb, px0, py0, ex, ey, plain ? 0.5f : 0.22f + 0.05f * i);
                    px0 = ex;
                    py0 = ey;
                }
                disc(comb, px0, py0, 0.3f);
            } else {
                float w = k.wing[3] == 0 ? 1.35f : 0.8f, h = k.wing[3] == 0 ? 5 : 4.6f;
                if (!fine) blob(comb, 0, 0, -w * 0.9f, -h * 0.4f, -w * 0.5f, -h * 0.8f, 0, -h, w * 0.5f, -h * 0.8f, w * 0.9f, -h * 0.4f);
                else {
                    glaze(comb, 0.45f);
                    curve(0, -0.2f, -w * 0.9f, -h * 0.4f, -w * 0.6f, -h * 0.78f, 0, -h, w * 0.6f, -h * 0.78f, w * 0.9f, -h * 0.4f);
                    for (int i = 1; i < 11; i++) { // its comb
                        float t = i / 11f, r = w * (float) Math.sin(Math.PI * Math.pow(t, 0.8)) * 1.06f;
                        line(comb, 0, -h * t, -r, -h * t - 0.5f, 0.15f);
                        line(comb, 0, -h * t, r, -h * t - 0.5f, 0.15f);
                    }
                }
                line(rib, 0, 0, 0, -h, plain ? 0.4f : 0.24f);
            }
            c.restore();
        }

        /** Alu's eyes: square spirals over pale lashes, with a spot above each */
        private static void aluEyes(float time) {
            float night = dark, pulse = 0.85f + 0.15f * (float) Math.sin(time * 2.8f);
            for (int i = 0; i < 2; i++) {
                float x = i == 0 ? -0.65f : 1.62f, w = i == 0 ? 1.02f : 0.74f, y = 0.05f, out = i == 0 ? -1 : 1;
                if (plain) { light(mix(WINE, PINK, 0.8f), 1); c.drawCircle(x, y, 0.85f, p); continue; }
                glow(PINK, x, y, 2.5f, (0.42f + 0.33f * night) * pulse);
                dark = night * 0.45f;
                oval(BONE, x - out * 0.1f, y - 1.72f, w * 0.34f, 0.42f);
                poly(BONE, x + out * w * 0.7f, y + 0.55f, x + out * w * 1.42f, y - 0.95f, x + out * w * 1.12f, y + 0.5f);
                oval(BONE, x + out * 0.04f, y + 0.12f, w * 1.06f, 1.09f);
                for (int j = 0; j < 3; j++) { // lashes
                    float a = 90 - out * (52 - 44 * j), lx = x + w * cos(a), ly = y + 0.15f + 1.02f * sin(a);
                    poly(BONE, lx - 0.12f, ly - 0.05f, lx + 0.12f, ly - 0.05f, lx + 0.55f * cos(a), ly + 0.5f * sin(a));
                }
                dark = 0;
                oval(CLAW, x, y, w, 1.08f);
                oval(0x8A1464, x, y + 0.03f, w * 0.88f, 0.96f);
                blob(mix(0x8A1464, PINK, 0.75f), x - w * 0.76f, y + 0.42f, x, y + 0.62f, x + w * 0.76f, y + 0.42f, x + w * 0.42f, y + 0.86f, x, y + 0.97f, x - w * 0.42f, y + 0.86f);
                if (fine) { // the spiral, from the middle out
                    float ax = x - 0.06f, ay = y - 0.08f;
                    for (int j = 1; j < 8; j++) {
                        float l = 0.235f * ((j + 1) / 2), bx = ax + (j % 4 == 1 ? l * w : j % 4 == 3 ? -l * w : 0), by = ay + (j % 4 == 2 ? l : j % 4 == 0 ? -l : 0);
                        line(0xFF6CD4, ax, ay, bx, by, 0.1f);
                        c.drawCircle(bx, by, 0.05f, p);
                        ax = bx;
                        ay = by;
                    }
                } else disc(0xFF6CD4, x, y, 0.3f);
                oval(0xFFE4FA, x - w * 0.42f, y + 0.5f, 0.24f, 0.15f);
                dark = night;
            }
        }

        static void head(Look k, float time) {
            int skin = k.skin, low = shade(skin), ruff = mix(skin, k.belly, 0.6f);
            boolean fly = k.sub == 1;
            float stir = 4 * (float) Math.sin(time * 2.8f + k.beat), thick = 1 + 0.1f * k.style;
            for (int i = 0; i < (plain ? 1 : 11); i++) { // the ruff they are proud of
                if (plain) { oval(ruff, -0.2f, 2.3f, fly ? 2.4f : 3.1f, fly ? 1.1f : 1.5f); break; }
                float a = 206 - 23 * i, far = fly ? i % 2 == 0 ? 3 : 2.7f : (i % 2 == 0 ? 4.3f : 3.8f) * thick;
                blob(i % 2 == 0 ? ruff : mix(ruff, shade(ruff), 0.55f), 2 * cos(a - 20), 1.2f + 1.3f * sin(a - 20), far * cos(a), 1.3f + far * 0.72f * sin(a), 2 * cos(a + 20), 1.2f + 1.3f * sin(a + 20));
            }
            if (k.alu && !plain) glow(PINK, 0.3f, 2.2f, 3.4f, 0.3f + 0.15f * dark); // its eyes light the ruff
            antenna(k, 1.1f, -1.9f, (k.alu ? 38 : 30) + stir, true);
            antenna(k, -0.9f, -1.9f, (k.alu ? -38 : -30) + stir * 0.7f, false);
            blob(low, -2.6f, -0.2f, -1.7f, -2.1f, 0.2f, -2.6f, 1.9f, -1.9f, 2.6f, -0.2f, 2.1f, 1.5f, 0.6f, 2.3f, -1.4f, 2, -2.5f, 1);
            blob(skin, -2.55f, -0.2f, -1.7f, -2.05f, 0.1f, -2.55f, 1.6f, -1.85f, 2.2f, -0.2f, 1.7f, 1.3f, 0.4f, 2, -1.4f, 1.8f, -2.45f, 0.9f);
            if (k.alu) { // a shaggy mane down the back of its head
                if (!plain) blob(ruff, -2.7f, 1.6f, -3.5f, 1.1f, -2.75f, 0.6f, -3.45f, -0.35f, -2.55f, -0.6f, -2.9f, -1.8f, -1.75f, -1.7f, -1.85f, -2.9f, -0.75f, -2.4f, -1.5f, -1.2f, -1.9f, 0.4f);
            } else if (!plain) {
                if (!fly) poly(skin, -2.3f, 0.3f, -3.1f, 1, -2.4f, 1.1f, -2.6f, 1.9f, -0.9f, 1.7f); // its cheek
                blob(mix(skin, k.belly, 0.65f), 0.1f, 0.7f, 1, 0.3f, 2, 0.8f, 1.7f, 1.7f, 0.6f, 1.9f, -0.1f, 1.4f);
                if (fly) { // painted marks
                    if (k.style == 0) { oval(k.belly, 0.35f, -1.75f, 0.3f, 0.5f); disc(k.belly, -1.3f, -1.65f, 0.24f); disc(k.belly, 1.45f, -1.6f, 0.2f); }
                    else if (k.style == 1) { poly(k.belly, 0.25f, -2.4f, 0.75f, -2.35f, 0.62f, 0.2f, 0.42f, 0.2f); }
                    else for (int i = 0; i < 4; i++) disc(i % 2 == 0 ? k.belly : mix(k.wing[9], k.belly, 0.25f), -1.35f + 0.85f * i, -1.65f - (i == 1 || i == 2 ? 0.35f : 0), 0.22f);
                } else poly(mix(skin, k.belly, 0.5f), -0.7f, -2.35f, -0.1f, -3.2f, 0.3f, -2.5f, 0.9f, -3, 1.1f, -2.2f, 0.4f, -1.5f); // a tuft
            }
            if (k.alu) {
                aluEyes(time + k.beat);
                hat(k);
                return;
            }
            for (int i = 0; i < 2; i++) { // great dark eyes that never close
                float x = i == 0 ? -0.65f : 1.62f, w = i == 0 ? 0.95f : 0.76f, y = -0.25f;
                if (plain) { disc(INK, x, y, 0.8f); continue; }
                if (dark > 0) glow(0xFF9C50, x, y, 2, 0.4f * dark);
                oval(mix(INK, k.eye, 0.3f), x, y, w, 1.12f);
                oval(mix(k.eye, WHITE, 0.08f), x, y + 0.08f, w * 0.84f, 0.96f);
                p.setColor(at(mix(mix(k.eye, WHITE, 0.32f), 0xFFA050, 0.7f * dark), 1));
                rect.set(x - w * 0.55f, y + 0.3f, x + w * 0.55f, y + 0.88f);
                c.drawOval(rect, p);
                light(0xFFFFFF, 0.95f);
                c.drawCircle(x - w * 0.3f, y - 0.42f, 0.27f, p);
                if (fine) c.drawCircle(x + w * 0.3f, y - 0.1f, 0.12f, p);
            }
            if (fine) {
                arc(shade(shade(mix(skin, k.mark, 0.3f))), 1.05f, 1.05f, 0.5f, 0.38f, 0.18f, 15, 150);
                glaze(0xF08C8C, 0.4f);
                c.drawCircle(-1.2f, 1.1f, 0.42f, p);
                if (fly) { // its drinking tongue, rolled up
                    int roll = shade(shade(skin));
                    arc(roll, 1.85f, 1.95f, 0.46f, 0.46f, 0.17f, 190, 300);
                    arc(roll, 1.9f, 1.95f, 0.2f, 0.2f, 0.15f, 60, 280);
                }
            }
            hat(k);
        }
    }

    // ---------------------------------------------------------------- birds

    /**
     * Birds. Their arms are their wings: long feathers hang from the whole arm, with a taloned hand at the end of it.
     * What a kind looks like is one row of KINDS, copied into Look.wing, so all of it can be mixed and changed.
     */
    static final class BirdArt {
        static final int CORVID = 0, JAY = 1, PARROT = 2, COCKATOO = 3, CARDINAL = 4;
        static final String[][] NAMES = {
                {"Raven", "Carrion crow", "Hooded crow", "Jackdaw", "Rook", "Magpie", "Chough", "One of a kind"},
                {"Blue jay", "Eurasian jay", "Steller's jay", "Green jay", "One of a kind"},
                {"Scarlet macaw", "Blue-and-gold macaw", "Spix's macaw", "Hyacinth macaw", "Blue-fronted amazon", "Pale-headed rosella", "African grey", "Budgerigar", "One of a kind"},
                {"Pink cockatoo", "Sulphur-crested", "Galah", "Black cockatoo", "Cockatiel", "One of a kind"},
                {"Northern cardinal", "Rosy cardinal", "Desert cardinal", "Golden cardinal", "One of a kind"}};
        static final String[] BEAKS = {"Heavy", "Straight", "Short", "Curved", "Hooked", "Small hook", "Cone"};
        static final String[] CRESTS = {"None", "Pointed", "Tall point", "Fan", "Plumes", "Soft", "Wisps"};
        static final String[] MARKS = {"Plain", "Collar and bars", "Mustache and bars", "Silver nape", "Bare beak", "Bare cheeks", "Colored brow", "Scalloped", "Cheek spots", "Mask", "Barred tail", "Eye rings"};
        private static final int NONE = 0, COLLAR = 1, MUSTACHE = 2, NAPE = 3, ROOK = 4, MACAW = 5, BROW = 6, SCALLOP = 7, SPOTS = 8, MASK = 9, BAND = 10, RINGS = 11;
        /** where each part is in Look.wing */
        static final int BEAK = 0, CREST = 1, TAIL = 2, MARK = 3, CROWN = 4, BACK = 5, FACE = 6, THROAT = 7, BREAST = 8, SHOULDER = 9, COVERT = 10, FLIGHT = 11, TAILS = 12, BILL = 13, BILL2 = 14, FEET = 15, ACCENT = 16, EYE = 17;
        /** beak, crest, tail's length in tenths, marks, then the colors as above */
        private static final int[][][] KINDS = {{
                {0, 0, 70, 0, 0x33364C, 0x303348, 0x33364C, 0x3A3E5A, 0x373B55, 0x383E60, 0x434A74, 0x2C3050, 0x2E3148, 0x4A4F60, 0x34384A, 0x34343F, 0x6466A8, 0x8A6A4C},
                {1, 0, 66, 0, 0x2C3444, 0x2A3242, 0x2C3444, 0x303A4E, 0x303A4C, 0x32405A, 0x3C5272, 0x28344C, 0x283246, 0x414858, 0x2E3442, 0x32343E, 0x5C82AC, 0x7C5C44},
                {1, 0, 66, 0, 0x2C2F3C, 0xB2B0AE, 0x2C2F3C, 0x2C2F3C, 0xCAC8C4, 0x343848, 0x3E4356, 0x2A2D3C, 0x2C2F3E, 0x434855, 0x30333E, 0x34353E, 0x6A7490, 0x7C5C44},
                {2, 0, 58, 3, 0x2E3342, 0x3C4354, 0x2E3342, 0x3A4050, 0x4A5060, 0x3C465C, 0x4A5876, 0x2E374C, 0x303848, 0x3E4350, 0x2C303A, 0x34353E, 0xBCC4CC, 0xDCEAF0},
                {1, 0, 64, 4, 0x34304A, 0x322E46, 0x34304A, 0x3C3858, 0x383450, 0x3E3862, 0x4C4478, 0x302C4C, 0x302C48, 0xC0BAB6, 0x9A9494, 0x3A3640, 0x7C6CB0, 0x7C5C44},
                {1, 0, 104, 0, 0x282C3A, 0x2A2E3E, 0x282C3A, 0x282C3A, 0xF2F2F0, 0xF4F4F2, 0x2E88CC, 0x20609C, 0x1E7C80, 0x3A3E4A, 0x2A2D38, 0x34353E, 0x48B0A0, 0x6A4A3A},
                {3, 0, 60, 0, 0x2A2E3A, 0x2A2E3C, 0x2A2E3A, 0x303644, 0x303646, 0x323C50, 0x3C4C66, 0x283044, 0x2A3042, 0xE43A2C, 0xB82C28, 0xDC3C30, 0x5C7CA0, 0x7C5C44}
            }, {
                {2, 1, 90, 1, 0x5C88D2, 0x7492D0, 0xF0F2F6, 0xF4F5F8, 0xE4E4EA, 0x6C8ED2, 0x4CA0E8, 0x2E68BC, 0x3C92DC, 0x465062, 0x333A48, 0x3E414E, 0x1E2234, 0x5A3A2C},
                {2, 5, 70, 2, 0xCC9074, 0xC08468, 0xD09A7E, 0xF4EEE6, 0xD6A488, 0xBC8064, 0x4CA8E0, 0x2C2834, 0x2C2834, 0x3E3C44, 0x2E2C34, 0xB08870, 0x242230, 0xB4D4E8},
                {2, 2, 84, 10, 0x2A2C3C, 0x2C5CA8, 0x2E3044, 0x343C5C, 0x3C74C4, 0x3468B8, 0x3C88D8, 0x2450A0, 0x2C64B8, 0x3A3E4A, 0x2A2D38, 0x34353E, 0x1C2238, 0x6A4A3A},
                {2, 5, 84, 0, 0x3C74D8, 0x4CA450, 0x3C74D8, 0x24262E, 0xC4DC64, 0x4CA450, 0x5CB85C, 0x358848, 0x3C9A60, 0x34363E, 0x26282E, 0x6A6058, 0xF2D84C, 0xF0DC5C}
            }, {
                {4, 0, 112, 5, 0xE43E2A, 0xD83426, 0xF6EAE2, 0xE43E2A, 0xE4402C, 0xDC3828, 0xF8C830, 0x2C66C0, 0xD4362A, 0xEEDCC4, 0x2C2A32, 0x5A545E, 0x2C66C0, 0xEEE6B0},
                {4, 0, 112, 5, 0x3AACC4, 0x38A6C6, 0xF4ECE8, 0xF9B024, 0xF9B024, 0x40AAC6, 0x3698D2, 0x2662BC, 0x2C74C8, 0x3A3A44, 0x2A2A32, 0x5A545E, 0x62B454, 0xE8E4A8},
                {4, 0, 104, 11, 0xA8CAD6, 0x34A6D8, 0xC4D8DE, 0x7CBCD0, 0x44B8DC, 0x2C8CDC, 0x2478D6, 0x1C58B0, 0x2068C4, 0x34363E, 0x26282E, 0x5A5A64, 0x5A6470, 0xE8E4C8},
                {4, 0, 112, 11, 0x2C54D0, 0x2A4EC4, 0x2C54D0, 0x3460DC, 0x3460DC, 0x2A4EC4, 0x3864DC, 0x223C9C, 0x2646B4, 0x34343E, 0x26262E, 0x4A4852, 0xF8D430, 0x4A3428},
                {5, 0, 50, 6, 0x62AE48, 0x56A042, 0xF4DC50, 0x68B860, 0x7CC058, 0xF4D040, 0x4C9A48, 0x2F7A44, 0x4E9C48, 0x565662, 0x3E3E48, 0x7A7882, 0x68CCD0, 0xEC8A30},
                {5, 0, 104, 7, 0xF6E45C, 0xE8CC40, 0xFAF6EC, 0xF8F6F2, 0x90C4EE, 0x5C70D4, 0x6C84DC, 0x4C4A94, 0x3C70CC, 0xEAE2D6, 0xC8C0B8, 0x7A7480, 0x2A2838, 0x4A3428},
                {4, 0, 48, 5, 0x969CA8, 0x8C929E, 0xECEEF0, 0xAEB4BE, 0xB4BAC4, 0x8A909C, 0x9CA2AE, 0x5E6472, 0xD83434, 0x34343C, 0x26262C, 0x6A6A74, 0xD83434, 0xF2E8A0},
                {5, 0, 88, 8, 0xF6E858, 0xD8D44C, 0xF8EC64, 0xF8EC64, 0x7CD44C, 0xC8D050, 0xA4B44C, 0x4C5C4C, 0x2C5CA8, 0xD8C480, 0xB8A468, 0x8C94A8, 0x3C5CC4, 0x2A2A32}
            }, {
                {5, 3, 56, 0, 0xFBEFEA, 0xFAF2F0, 0xF8C4BC, 0xF8BCB2, 0xF8C8C0, 0xFCF6F4, 0xF6EAE8, 0xE8DCDC, 0xF6ECEA, 0xEAE2D8, 0xCCC4BC, 0x948E98, 0xF0502C, 0x5A2E2C},
                {5, 4, 56, 0, 0xFAFAF6, 0xF6F6F2, 0xFCFCF8, 0xFAFAF4, 0xFCFCF8, 0xF8F8F4, 0xF2F2EC, 0xE4E6E4, 0xF4F4E4, 0x40404A, 0x30303A, 0x5A5A64, 0xF8DC34, 0x3A2A28},
                {5, 5, 52, 0, 0xFAD8D6, 0xB2B8C4, 0xEE869C, 0xEC7C94, 0xEA7A92, 0xB4BAC6, 0xC4CAD4, 0x7C8494, 0x949CAC, 0xE4DCD0, 0xC4BCB4, 0x8A8890, 0xFCE4E0, 0x5A2A2E},
                {5, 4, 72, 10, 0x34343E, 0x30303A, 0x383842, 0x3A3A46, 0x3A3A46, 0x363642, 0x42424E, 0x2A2A34, 0x2E2E38, 0x5C5C68, 0x44444E, 0x44444E, 0xE8402C, 0x7A5A44},
                {5, 6, 96, 8, 0xF6E068, 0x9AA0AC, 0xF8E674, 0xF4E890, 0xB0B6C0, 0xF4F4F4, 0xA4AAB6, 0x6C7282, 0x7C8494, 0xA8A4A8, 0x8A8690, 0xB49C98, 0xF08038, 0x4A2E28}
            }, {
                {6, 2, 82, 9, 0xE83A2A, 0xCC3028, 0xF0442E, 0xEC3C2C, 0xEC402E, 0xD2342A, 0xBC3634, 0x923440, 0xC8322C, 0xF88050, 0xD8623C, 0x8A4C48, 0x26222C, 0x4A2C24},
                {6, 2, 82, 9, 0xD87054, 0xB08C70, 0xDCB48C, 0xDCB48C, 0xE0BC94, 0xB48A70, 0xC4604C, 0x96504C, 0xC05C4C, 0xF48A54, 0xD46C44, 0x8A5C50, 0x6A5450, 0x4A2C24},
                {6, 2, 84, 9, 0xC84450, 0x9A9CA8, 0xB4B4BC, 0xC84450, 0xC8C6CA, 0x9A9CA8, 0xA84C58, 0x74707E, 0x8C4C5C, 0xF6D460, 0xD0AC48, 0x8A7468, 0xB43444, 0x4A2C24},
                {6, 2, 82, 9, 0xF6BC34, 0xE0A02C, 0xF8C840, 0xF8C43C, 0xF8CC50, 0xE8A830, 0xD8942C, 0xA8702C, 0xE09C30, 0xF89058, 0xD87040, 0x9A6C4C, 0x2C2630, 0x4A2C24}
            }};

        static void look(Look k) {
            int n = NAMES[k.sub].length;
            int kind = chance(0.1f) ? n - 1 : roll(n - 1); // the last is a mixture
            k.style = roll(3);
            k.hat = 0;
            dress(k, kind);
            k.digit = true;
            if (k.sub == PARROT && k.coat == 7) k.tall *= 0.88f;
            if (k.sub == COCKATOO) k.wide *= 1.06f;
            if (k.sub == CORVID && k.coat == 0) { k.tall *= 1.05f; k.wide *= 1.06f; }
            if (k.wing[CREST] == 0) k.hat = chance(0.14f) ? 1 : 0;
        }

        /** the same bird in another kind's feathers */
        static void dress(Look k, int kind) {
            k.coat = kind;
            int[][] of = KINDS[k.sub];
            int[] w = of[kind < of.length ? kind : roll(of.length)].clone();
            if (kind >= of.length) { // its family's shape in some other bird's colors
                int f = roll(KINDS.length);
                int[] a = KINDS[f][roll(KINDS[f].length)], b = KINDS[f][roll(KINDS[f].length)];
                for (int i = CROWN; i <= ACCENT; i++) if (i < BILL || i > FEET || chance(0.4f)) w[i] = (i == COVERT || i == TAILS || i == ACCENT ? b : a)[i];
                if (k.sub != PARROT) w[MARK] = any(NONE, NONE, COLLAR, SCALLOP, BAND, w[MARK]);
            }
            for (int i = CROWN; i <= TAILS; i++) w[i] = near(w[i], 3);
            k.wing = w;
            settle(k);
        }

        /** the rest of a person goes by these */
        static void settle(Look k) {
            int[] w = k.wing;
            k.skin = w[BACK];
            k.belly = w[BREAST];
            k.mark = w[ACCENT];
            k.hair = w[CROWN];
            k.eye = k.eye2 = w[EYE];
        }

        /** large enough on screen for each feather to have an edge */
        private static boolean rich() { return px >= 100; }
        private static boolean barred(int[] w) { return w[MARK] == COLLAR || w[MARK] == MUSTACHE; }

        /** one feather from (x, y); a: which way, as the arms' angles: 0 is down, 90 to the right */
        private static void feather(int rgb, float x, float y, float a, float l, float r) {
            float dx = sin(a), dy = cos(a), nx = dy, ny = -dx;
            blob(rgb, x, y, x + dx * l * 0.35f + nx * r * 0.85f, y + dy * l * 0.35f + ny * r * 0.85f, x + dx * l * 0.8f + nx * r * 0.9f, y + dy * l * 0.8f + ny * r * 0.9f, x + dx * l, y + dy * l,
                    x + dx * l * 0.8f - nx * r * 0.9f, y + dy * l * 0.8f - ny * r * 0.9f, x + dx * l * 0.35f - nx * r * 0.85f, y + dy * l * 0.35f - ny * r * 0.85f);
        }

        /** a narrow one that ends in a point */
        private static void hackle(int rgb, float x, float y, float a, float l, float r) {
            float dx = sin(a), dy = cos(a), nx = dy, ny = -dx;
            poly(rgb, x + nx * r * 0.7f, y + ny * r * 0.7f, x + dx * l * 0.45f + nx * r, y + dy * l * 0.45f + ny * r, x + dx * l * 0.75f + nx * r * 0.7f, y + dy * l * 0.75f + ny * r * 0.7f, x + dx * l, y + dy * l,
                    x + dx * l * 0.75f - nx * r * 0.7f, y + dy * l * 0.75f - ny * r * 0.7f, x + dx * l * 0.45f - nx * r, y + dy * l * 0.45f - ny * r, x - nx * r * 0.7f, y - ny * r * 0.7f);
        }

        /** bars across that feather, from f to g of its length */
        private static void bars(int rgb, float x, float y, float a, float l, float r, int n, float f, float g) {
            float dx = sin(a), dy = cos(a);
            for (int i = 0; i < n; i++) {
                float t = (f + (g - f) * i / Math.max(1, n - 1)) * l;
                line(rgb, x + dx * t + dy * r, y + dy * t - dx * r, x + dx * t - dy * r, y + dy * t + dx * r, 0.24f);
            }
        }

        /** the feathers of one arm, behind it: shoulder, elbow, wrist. open: 0 hanging, 1 held out wide */
        static void wing(Look k, float x, float y, float ex, float ey, float hx, float hy, float a2, boolean far, float open) {
            int[] w = k.wing;
            int flight = far ? shade(w[FLIGHT]) : w[FLIGHT], covert = far ? shade(w[COVERT]) : w[COVERT];
            float side = far ? 1 : -1, root = side * (4 + 6 * open) - (1 - open) * 7, tip = a2 * (0.35f + 0.65f * open) - (1 - open) * (far ? 0 : 9), back = -0.45f * (1 - open);
            if (plain) {
                float dx = sin((root + tip) / 2), dy = cos((root + tip) / 2), l = 4.6f + open;
                poly(flight, x + back, y + 1, ex, ey, hx, hy, hx + l * sin(tip), hy + l * cos(tip) * 0.8f, ex + l * dx, ey + l * dy);
                poly(covert, x + back, y + 0.6f, ex, ey, hx, hy, hx + l * 0.45f * sin(tip), hy + l * 0.4f * cos(tip), ex + l * 0.55f * dx, ey + l * 0.55f * dy);
                return;
            }
            for (int layer = 0; layer < 2; layer++) {
                int n = rich() ? 8 - layer : 5;
                for (int i = 0; i < n; i++) {
                    int j = open > 0.4f ? i : n - 1 - i; // hanging, those nearest the body lie on top
                    float t = (j + 0.5f) / n, u = t * 2, fx = (u < 1 ? x + (ex - x) * u : ex + (hx - ex) * (u - 1)) + back * (layer == 0 ? 1.3f : 0.8f), fy = u < 1 ? y + (ey - y) * u : ey + (hy - ey) * (u - 1);
                    float a = root + (tip - root) * (float) Math.pow(t, 1.25), l = layer == 0 ? 3.7f + (1.4f + 2.1f * open) * t : 2 + 0.9f * t + 0.3f * open, r = (layer == 0 ? 0.72f + 0.12f * open : 0.66f) * (rich() ? 1 : 1.35f);
                    if (layer == 0) l *= 1 - 0.22f * (1 - open) * (1 - t);
                    int rgb = layer == 0 ? flight : covert;
                    if (layer == 0 && w[MARK] == MUSTACHE && j > 1 && j < 5) rgb = far ? shade(WHITE) : WHITE; // a jay's white panel
                    if (rich()) feather(shade(rgb), fx, fy, a, l, r);
                    else if (j % 2 == 1) rgb = mix(rgb, shade(rgb), 0.4f);
                    feather(j % 2 == 0 ? rgb : mix(rgb, bright(rgb), 0.3f), fx - 0.1f, fy, a, l * 0.95f, r * 0.8f);
                    if (fine && layer == 1 && barred(w)) {
                        bars(far ? shade(w[ACCENT]) : w[ACCENT], fx, fy, a, l, r * 0.68f, 3, 0.35f, 0.78f);
                        if (w[MARK] == COLLAR) feather(far ? shade(WHITE) : WHITE, fx + l * 0.82f * sin(a), fy + l * 0.82f * cos(a), a, 0.5f, r * 0.62f);
                    } else if (fine && layer == 0 && open > 0.2f) line(shade(rgb), fx + 0.4f * l * sin(a), fy + 0.4f * l * cos(a), fx + 0.93f * l * sin(a), fy + 0.93f * l * cos(a), 0.1f);
                }
            }
        }

        /** the arm itself, where no sleeve covers it */
        static int arm(Look k, boolean fore) { return fore ? mix(k.wing[SHOULDER], k.wing[COVERT], 0.55f) : k.wing[SHOULDER]; }

        static void hand(Look k, float x, float y, boolean far) {
            int rgb = far ? shade(k.wing[FEET]) : k.wing[FEET], claw = shade(shade(k.wing[FEET]));
            float out = far ? -1 : 1;
            disc(rgb, x, y + 0.2f, 0.62f);
            if (plain) return;
            limb(rgb, x, y + 0.1f, 0.3f, x + out * 0.95f, y + 0.55f, 0.24f);
            poly(claw, x + out * 0.8f, y + 0.4f, x + out * 1.1f, y + 0.6f, x + out * 1.15f, y + 1.25f);
            for (int i = -1; i <= 1; i++) {
                limb(rgb, x + 0.32f * i, y + 0.35f, 0.3f, x + 0.5f * i, y + 1.25f, 0.24f);
                poly(claw, x + 0.5f * i - 0.22f, y + 1.3f, x + 0.5f * i + 0.22f, y + 1.3f, x + 0.55f * i - out * 0.08f, y + 1.95f);
            }
        }

        /** hip, knee, hock, ankle: a feathered thigh on a thin, scaly shank */
        static void leg(Look k, float[] f, boolean far, boolean cloth, boolean half, int legs, float w) {
            int skin = far ? shade(k.skin) : k.skin, feet = far ? shade(k.wing[FEET]) : k.wing[FEET], claw = shade(shade(feet));
            float mx = f[2] + (f[4] - f[2]) * 0.5f, my = f[3] + (f[5] - f[3]) * 0.5f;
            limb(feet, f[2], f[3], 0.6f, f[4], f[5], 0.5f);
            limb(feet, f[4], f[5], 0.52f, f[6], f[7], 0.44f);
            if (cloth) limb(legs, f[2], f[3], 1.05f * w, f[4], f[5], 0.8f * w);
            else {
                limb(skin, f[2], f[3], 1.08f * w, mx, my, 0.66f * w);
                if (!plain) for (int i = -1; i <= 1; i++) feather(i < 1 ? skin : shade(skin), mx + 0.4f * i * w, my - 0.2f, 8 * i, 1.25f, 0.34f);
            }
            limb(cloth || half ? legs : skin, f[0], f[1], 1.5f * w, f[2], f[3], (cloth || half ? 1.1f : 1.2f) * w);
            if (fine) for (int i = 0; i < 3; i++) line(claw, f[4] + (f[6] - f[4]) * 0.3f * i - 0.32f, f[5] + (f[7] - f[5]) * 0.3f * i, f[4] + (f[6] - f[4]) * 0.3f * i + 0.3f, f[5] + (f[7] - f[5]) * 0.3f * i, 0.12f);
            if (own(ModPeople.FEET)) return;
            float x = f[6], y = f[7];
            if (plain) { poly(feet, x - 1, y + 0.55f, x, y - 0.3f, x + 2.3f, y + 0.55f); return; }
            bone(feet, x, y, 0.4f, x - 1, y + 0.3f, 0.22f);
            poly(claw, x - 0.9f, y + 0.1f, x - 1.65f, y + 0.55f, x - 0.9f, y + 0.5f);
            for (int i = 0; i < 3; i++) {
                float tx = x + (i == 0 ? 1.7f : i == 1 ? 1.95f : 1.2f), ty = y + (i == 0 ? 0.02f : i == 1 ? 0.24f : 0.42f);
                int toe = i == 0 ? shade(feet) : feet;
                bone(toe, x + 0.1f, y, 0.4f, tx, ty, 0.25f);
                poly(claw, tx + 0.05f, ty - 0.22f, tx + 0.8f, ty + 0.24f, tx + 0.05f, ty + 0.2f);
            }
        }

        static void tail(Look k, float sway, float walk) {
            int[] w = k.wing;
            float len = w[TAIL] / 10f, x = -1.3f * k.wide, y = -8.2f;
            if (plain) { feather(w[TAILS], x, y, -58 + 2 * sway, len, 0.9f); return; }
            for (int i = 0; i < 6; i++) { // the longest in the middle, on top
                int o = i < 2 ? i * 5 : i < 4 ? 1 + (i - 2) * 3 : 2 + (i - 4);
                float a = -58 + (o - 2.5f) * 5.2f + (1.6f + 0.3f * o) * sway + 3 * walk * sway, l = len * (1 - 0.045f * Math.abs(o - 2.5f) * Math.abs(o - 2.5f)), r = 0.68f;
                int rgb = o == 0 || o == 5 ? mix(w[TAILS], w[FLIGHT], 0.45f) : w[TAILS];
                if (o == 0 && (w[MARK] == COLLAR || w[MARK] == SCALLOP)) rgb = WHITE;
                if (o == 0 && k.sub == JAY && w[MARK] == NONE) rgb = w[ACCENT];
                if (rich()) feather(shade(rgb), x, y, a, l, r);
                else if (o % 2 == 0) rgb = mix(rgb, shade(rgb), 0.4f);
                feather(rgb, x, y - 0.08f, a, l * 0.96f, r * (rich() ? 0.76f : 1));
                if (w[MARK] == BAND) { // a broad band of color, or a jay's thin bars
                    if (k.sub == JAY) { if (fine) bars(w[ACCENT], x, y, a, l, r * 0.6f, 6, 0.35f, 0.9f); }
                    else feather(w[ACCENT], x + l * 0.45f * sin(a), y + l * 0.45f * cos(a), a, l * 0.34f, r * 0.72f);
                } else if (w[MARK] == COLLAR && fine) bars(w[ACCENT], x, y, a, l, r * 0.6f, 6, 0.35f, 0.9f);
                else if (fine) line(shade(rgb), x + l * 0.3f * sin(a), y + l * 0.3f * cos(a), x + l * 0.92f * sin(a), y + l * 0.92f * cos(a), 0.12f);
            }
        }

        /** feathers on a bare chest */
        static void chest(Look k, float w, float t) {
            if (!rich() && !(fine && k.wing[MARK] == SCALLOP)) return;
            boolean scallop = k.wing[MARK] == SCALLOP;
            for (int r = 0; r < 5; r++) for (int i = 0; i < 4; i++) {
                float x = (-0.95f + 0.72f * i + (r % 2) * 0.34f) * w, y = t + 1.9f + 1.12f * r;
                if (rich()) arc(mix(k.belly, shade(k.belly), 0.6f), x, y, 0.36f * w, 0.42f, 0.13f, 10, 160);
            }
            if (fine) for (int r = 0; r < 4; r++) for (int i = 0; i < 2; i++) arc(scallop ? k.wing[ACCENT] : shade(k.skin), (-2.15f + 0.6f * i) * w, t + 1.6f + 1.15f * r + 0.5f * i, 0.32f, 0.42f, scallop ? 0.26f : 0.14f, 10, 160);
        }

        // -------------------------------------------------------- heads

        private static void crest(Look k, float time) {
            int[] w = k.wing;
            float up = 1 - 0.28f * k.style + 0.05f * (float) Math.sin(time * 1.1f + k.beat); // how high it is held
            switch (w[CREST]) {
                case 1, 2 -> { // a jay's and a cardinal's
                    float h = w[CREST] == 2 ? 5.7f : 5.1f, bx = -3.1f + 1.1f * up, by = -h * (0.72f + 0.28f * up);
                    blob(shade(w[CROWN]), 1.9f, -1.5f, 1, -2.9f, -0.5f, -3.9f, bx, by, -2.3f, -3.1f, -2.6f, -1, -1, -0.8f);
                    blob(w[CROWN], 1.5f, -1.6f, 0.6f, -2.8f, -0.7f, -3.7f, bx + 0.1f, by + 0.15f, -2, -3, -2.3f, -1.1f, -1, -0.9f);
                    if (fine) for (int i = 0; i < 3; i++) line(shade(w[CROWN]), 0.6f - 0.7f * i, -2.2f + 0.1f * i, bx + 1.3f - 0.25f * i, by + 1.3f + 0.35f * i, 0.16f);
                }
                case 3 -> { // the pink cockatoo's sunrise
                    for (int i = 0; i < 8; i++) {
                        float a = 232 - (12 + 15.5f * up) * (i - 1.2f) * 0.8f, l = (5.4f - 0.17f * Math.abs(i - 3)) * (0.86f + 0.14f * up), x = 0.95f - 0.3f * i, y = -1.35f - 0.16f * Math.min(i, 7 - i);
                        a = 180 - 24 * up + (i * (8 + 6.5f * up)); // from the brow to the back of the head
                        a = 360 - a;
                        int[] band = {w[CROWN], w[ACCENT], 0xFAD050, w[ACCENT]};
                        float[] to = {1, 0.76f, 0.56f, 0.38f};
                        for (int j = 0; j < 4; j++) {
                            if (j > 0 && plain) break;
                            if (j == 0) feather(shade(band[0]), x, y, a, l * 1.02f, 0.72f);
                            feather(band[j], x, y, a, l * to[j], 0.6f);
                        }
                        if (plain) feather(w[ACCENT], x, y, a, l * 0.7f, 0.6f);
                    }
                }
                case 4 -> { // long plumes that curl forward
                    int rgb = k.sub == COCKATOO && w[MARK] == BAND ? w[CROWN] : w[ACCENT];
                    for (int i = 0; i < 6; i++) {
                        float a = 214 + 14 * i * (0.5f + 0.5f * up) + 16 * (1 - up), l = 4.9f - 0.3f * Math.abs(i - 2), x = 0.6f - 0.42f * i, y = -1.7f, mx = x + l * 0.6f * sin(a), my = y + l * 0.6f * cos(a);
                        limb(i % 2 == 0 ? rgb : mix(rgb, shade(rgb), 0.35f), x, y, 0.5f, mx, my, 0.42f);
                        limb(i % 2 == 0 ? rgb : mix(rgb, shade(rgb), 0.35f), mx, my, 0.42f, mx + l * 0.4f * sin(a - 34), my + l * 0.4f * cos(a - 34), 0.12f);
                    }
                }
                case 5 -> { // a soft cap
                    for (int i = 0; i < 5; i++) feather(i % 2 == 0 ? w[CROWN] : mix(w[CROWN], shade(w[CROWN]), 0.35f), 0.9f - 0.6f * i, -1.6f, 200 + 13 * i, 1.9f + 0.5f * up, 0.62f);
                }
                case 6 -> { // a few thin wisps
                    for (int i = 0; i < 4; i++) {
                        float a = 204 + (8 + 5 * up) * i, l = 4.8f - 0.5f * i, x = 0.4f - 0.35f * i, mx = x + l * 0.55f * sin(a), my = -1.8f + l * 0.55f * cos(a);
                        limb(i % 2 == 0 ? w[CROWN] : shade(w[CROWN]), x, -1.8f, 0.34f, mx, my, 0.26f);
                        limb(i % 2 == 0 ? w[CROWN] : shade(w[CROWN]), mx, my, 0.26f, mx + l * 0.45f * sin(a + 26), my + l * 0.45f * cos(a + 26), 0.09f);
                    }
                }
                default -> { }
            }
        }

        static void head(Look k, float time) {
            int[] w = k.wing;
            int crown = w[CROWN], low = shade(crown), face = w[FACE], throat = w[THROAT];
            int hood = w[MARK] == NAPE ? w[ACCENT] : crown;
            boolean corvid = k.sub == CORVID;
            // hackles round the neck, longest on ravens
            float shag = corvid ? 1 + 0.12f * k.style : 0.84f;
            if (plain) oval(throat, 0, 2.1f, 2.4f, 1.3f);
            else for (int layer = 0; layer < 2; layer++) for (int i = 0; i < 8 - layer; i++) { // two rows of narrow, pointed ones
                int n = 8 - layer, o = i % 2 == 0 ? i / 2 : n - 1 - i / 2; // from the sides to the middle
                float e = o - (n - 1) / 2f, a = 15 * e * (1 - 0.1f * layer), l = (layer == 0 ? 3.7f - 0.2f * Math.abs(e) : 2.7f - 0.14f * Math.abs(e)) * shag, x = 0.05f + 0.52f * e, y = 0.95f - 0.09f * Math.abs(e);
                int rgb = Math.abs(e) > 2.6f ? mix(throat, k.skin, 0.6f) : throat;
                if (layer == 0) rgb = mix(rgb, shade(rgb), 0.45f);
                else if (o % 2 == 0) rgb = mix(rgb, bright(rgb), 0.3f);
                if (rich()) hackle(mix(rgb, shade(rgb), 0.75f), x, y, a, l, 0.62f);
                hackle(rgb, x - 0.06f, y, a, l * 0.93f, rich() ? 0.47f : 0.62f);
            }
            if (corvid && k.style == 2 && !plain) for (int i = 0; i < 4; i++) { // plumes that fall like hair
                feather(shade(hood), -1.5f - 0.3f * i, -1.2f + 0.5f * i, -16 - 7 * i, 5.4f - 0.55f * i, 0.72f);
                feather(i % 2 == 0 ? hood : mix(hood, w[ACCENT], 0.25f), -1.55f - 0.3f * i, -1.2f + 0.5f * i, -16 - 7 * i, 5.1f - 0.55f * i, 0.54f);
            }
            crest(k, time);
            blob(low, -2.7f, -0.2f, -1.8f, -2.1f, 0.2f, -2.6f, 2, -1.9f, 2.65f, -0.2f, 2.1f, 1.4f, 0.6f, 2.2f, -1.4f, 2, -2.6f, 1);
            blob(hood, -2.65f, -0.2f, -1.8f, -2.05f, 0.1f, -2.55f, 1.7f, -1.85f, 2.3f, -0.2f, 1.7f, 1.2f, 0.4f, 1.95f, -1.4f, 1.8f, -2.5f, 0.9f);
            if (w[MARK] == NAPE) blob(crown, -0.9f, -0.4f, -0.9f, -1.9f, 0.3f, -2.5f, 1.7f, -1.85f, 2.35f, -0.2f, 1.7f, 1.3f, 0.4f, 2, -0.6f, 1.5f);
            if (corvid && fine) { arc(mix(crown, w[ACCENT], 0.6f), -0.3f, -0.2f, 2, 1.85f, 0.3f, 205, 62); arc(mix(crown, w[ACCENT], 0.4f), -0.3f, 0, 1.7f, 1.4f, 0.22f, 190, 50); }
            // the face
            if (!plain || face != crown) {
                blob(face, -1.55f, 0.7f, -1.45f, -0.6f, -0.5f, -1.35f, 0.5f, -1.05f, 1.5f, -1.4f, 2.35f, -0.4f, 2.1f, 0.9f, 1.2f, 1.7f, -0.2f, 1.9f, -1.2f, 1.6f);
                if (fine && face != crown) for (int i = 0; i < 4; i++) poly(face, -1.3f + 0.05f * i, 0.1f + 0.4f * i, -2 + 0.14f * i, 0.6f + 0.42f * i, -1.2f + 0.1f * i, 0.65f + 0.4f * i);
            }
            if (!plain) marks(k, face);
            eyes(k, time);
            beak(k, time);
            if (k.hat > 0 && w[CREST] == 0) PeopleArt.hat(k);
        }

        private static void marks(Look k, int face) {
            int[] w = k.wing;
            int ink = w[ACCENT];
            switch (w[MARK]) {
                case COLLAR -> { // a black line round the cheek, and through the eyes
                    arc(ink, -0.05f, 0.1f, 2.4f, 2.1f, 0.46f, 72, 118);
                    line(ink, -1.6f, -0.65f, -0.3f, -0.4f, 0.36f);
                    poly(ink, 0.05f, -0.5f, 0.45f, -1.05f, 1.15f, -0.95f, 1.2f, 0.2f, 0.1f, 0.2f);
                    line(ink, 1.5f, -0.4f, 2.35f, -0.65f, 0.3f);
                }
                case MUSTACHE -> {
                    limb(ink, 0.3f, 1.2f, 0.42f, -0.5f, 2.2f, 0.34f);
                    if (fine) for (int i = 0; i < 5; i++) { line(WHITE, -1.2f + 0.6f * i, -2.2f - (i == 2 || i == 3 ? 0.35f : 0), -1.05f + 0.55f * i, -1.4f, 0.24f); line(ink, -0.95f + 0.6f * i, -2.2f - (i == 2 ? 0.3f : 0.1f), -0.85f + 0.55f * i, -1.5f, 0.14f); }
                }
                case MACAW -> { // bare cheeks, with fine lines of feathers
                    if (fine) for (int i = 0; i < 4; i++) arc(mix(face, w[BREAST], 0.55f), -0.7f, -0.2f, 0.95f + 0.2f * i, 0.95f + 0.28f * i, 0.11f, 60, 95);
                    if (k.coat == 1 && k.sub == PARROT) arc(0x2A2830, -0.05f, 0.3f, 1.75f, 1.75f, 0.55f, 50, 125);
                    if (k.coat == 1 && k.sub == PARROT) blob(w[ACCENT], 0, -1.35f, 0.4f, -2.2f, 1.6f, -1.9f, 1.8f, -1.35f, 0.9f, -0.9f);
                }
                case BROW -> blob(w[ACCENT], -0.35f, -1.05f, -0.2f, -2.2f, 0.8f, -2.4f, 1.9f, -1.75f, 2, -1.15f, 1.4f, -0.6f, 0.8f, 0.4f, 0.3f, -0.5f);
                case SCALLOP -> { if (fine) for (int i = 0; i < 6; i++) arc(ink, -2.1f + 0.4f * (i % 3), -0.4f + 0.75f * (i / 3) - 0.35f * (i % 3), 0.28f, 0.32f, 0.2f, 20, 150); }
                case SPOTS -> {
                    if (k.sub == COCKATOO) { disc(w[ACCENT], -1.25f, 0.95f, 0.66f); return; }
                    if (k.sub == PARROT) {
                        if (fine) for (int i = 0; i < 4; i++) arc(0x34343C, -0.4f, -0.1f, 1.7f + 0.2f * i, 1.7f + 0.2f * i, 0.13f, 185, 75);
                        oval(w[ACCENT], -0.95f, 1.35f, 0.5f, 0.34f);
                        for (int i = 0; i < 3; i++) disc(0x2A2A34, -0.5f + 0.75f * i, 2.1f + (i == 1 ? 0.2f : 0), 0.22f);
                    } else disc(w[ACCENT], -1.3f, 0.9f, 0.55f);
                }
                case MASK -> blob(ink, -0.25f, 0, 0.3f, -0.8f, 1, -0.55f, 1.6f, -0.85f, 2.3f, -0.1f, 2.2f, 1.4f, 1.1f, 2.9f, -0.5f, 1.7f);
                default -> { }
            }
        }

        private static void eyes(Look k, float time) {
            int[] w = k.wing;
            float x0 = -0.72f, x1 = 1.72f, y = -0.45f, r = 0.66f;
            int around = w[MARK] == MASK ? w[ACCENT] : w[FACE];
            boolean dim = far(around, INK) < 230;
            if (!fine) { for (int i = 0; i < 2; i++) { if (dim) disc(mix(around, WHITE, 0.6f), i == 0 ? x0 : x1, y, r * 1.1f); disc(INK, i == 0 ? x0 : x1, y, r * 0.8f); } return; }
            boolean shut = blinks(k, time);
            for (int i = 0; i < 2 && !shut; i++) { // a pale rim, so dark eyes show in dark feathers
                int rim = w[MARK] == RINGS ? w[ACCENT] : dim ? mix(around, WHITE, 0.24f) : mix(around, shade(around), 0.5f);
                float wide = w[MARK] == RINGS ? 1.4f : 1.27f;
                oval(rim, i == 0 ? x0 : x1, y, r * wide * (i == 0 ? 1 : 0.86f), r * wide);
            }
            if (shut) { if (w[MARK] == MASK) around = w[FACE]; for (int i = 0; i < 2; i++) { oval(around, i == 0 ? x0 : x1, y, r * (i == 0 ? 1.1f : 0.95f), r * 1.1f); line(shade(shade(around)), (i == 0 ? x0 : x1) - r, y + 0.1f, (i == 0 ? x0 : x1) + r, y + 0.1f, 0.2f); } return; }
            PeopleArt.eyes(k, x0, x1, y, r, time, false);
            if (k.sub == CORVID || k.sub == JAY) { // a knowing brow
                int lid = mix(around, shade(around), 0.4f);
                poly(lid, x0 - 0.95f, y - 0.75f, x0 + 0.85f, y - 0.42f, x0 + 0.75f, y - 0.95f, x0 - 0.5f, y - 1.2f);
                poly(lid, x1 - 0.65f, y - 0.42f, x1 + 0.75f, y - 0.72f, x1 + 0.4f, y - 1.1f, x1 - 0.55f, y - 0.95f);
            }
        }

        private static void beak(Look k, float time) {
            int[] w = k.wing;
            int top = w[BILL], low = shade(top), under = w[BILL2], lit = mix(top, WHITE, 0.22f), slit = shade(shade(low));
            float say = 0.35f * Math.max(0, (float) Math.sin(time * 1.3f + k.beat * 2) - 0.86f) / 0.14f; // now and then it opens
            switch (w[BEAK]) {
                case 4, 5 -> { // a parrot's: the ridge rises between the eyes and hooks down over the lower half
                    c.save();
                    if (w[BEAK] == 5) c.scale(0.76f, 0.76f, 1.05f, 0.1f);
                    blob(shade(under), -0.1f, 1.5f + say, 1, 1.2f + say, 2.1f, 1.5f + say, 1.9f, 2.5f + say, 1.1f, 2.95f + say, 0.1f, 2.5f + say);
                    blob(under, -0.05f, 1.45f + say, 0.9f, 1.2f + say, 1.7f, 1.5f + say, 1.5f, 2.3f + say, 0.9f, 2.7f + say, 0.15f, 2.3f + say);
                    blob(low, -0.5f, 0.6f, 0, -0.55f, 1.1f, -1, 2.3f, -0.45f, 2.95f, 0.8f, 2.8f, 2, 2.1f, 3.2f, 1.75f, 2.1f, 0.6f, 1.75f, -0.35f, 1.5f);
                    blob(top, -0.45f, 0.6f, 0, -0.5f, 1, -0.95f, 1.95f, -0.45f, 2.45f, 0.7f, 2.4f, 1.8f, 2.02f, 2.9f, 1.55f, 1.85f, 0.5f, 1.55f, -0.3f, 1.35f);
                    if (!plain) {
                        blob(mix(w[FACE], low, 0.35f), -0.05f, -0.3f, 0.3f, -0.85f, 1.05f, -1.1f, 1.85f, -0.75f, 2.15f, -0.3f, 1.1f, -0.45f); // the cere
                        for (int v = 0; v < 2; v++) disc(slit, 0.6f + 0.95f * v, -0.66f, 0.15f);
                        if (fine) arc(lit, 0.9f, 0.9f, 1.05f, 1.45f, 0.22f, 285, 60);
                        if (fine && k.sub == PARROT && far(top, under) > 200) blob(under, 2.36f, 1.75f, 2.72f, 1.6f, 2.6f, 2.35f, 2.1f, 3.2f, 1.8f, 2.4f); // a dark tip
                    }
                    c.restore();
                }
                case 6 -> { // a cone for cracking seeds
                    blob(shade(under), 0.2f, 1 + say, 1.6f, 1 + say, 3, 1.25f + say, 1.9f, 2 + say, 0.7f, 1.95f + say);
                    blob(low, -0.05f, 0.7f, 0.5f, -0.35f, 1.4f, -0.6f, 2.5f, 0.1f, 3.6f, 1.25f, 2.4f, 1.35f, 1.1f, 1.5f, 0.1f, 1.25f);
                    blob(top, 0, 0.7f, 0.5f, -0.3f, 1.3f, -0.55f, 2.2f, 0.05f, 3.3f, 1.1f, 2.2f, 1.1f, 1, 1.2f, 0.15f, 1.05f);
                    if (fine) { line(slit, 0.2f, 1.32f, 1.1f, 1.45f, 0.14f); line(slit, 1.1f, 1.45f, 3.4f, 1.25f, 0.14f); line(lit, 1.1f, -0.2f, 2.2f, 0.5f, 0.24f); }
                }
                default -> { // a crow's, straight and strong
                    float l = w[BEAK] == 0 ? 5.5f : w[BEAK] == 1 ? 4.9f : w[BEAK] == 2 ? 3.9f : 5.2f, h = w[BEAK] == 0 ? 1.12f : w[BEAK] == 1 ? 1 : w[BEAK] == 2 ? 0.86f : 0.66f, bend = w[BEAK] == 3 ? 1.1f : w[BEAK] == 0 ? 0.5f : 0.2f, y = 0.75f;
                    blob(shade(under), 0.2f, y + 0.4f + say, 1.6f, y + 0.55f * h + say, l * 0.88f, y + 0.55f + bend * 0.75f + say * 1.6f, l * 0.6f, y + 1 * h + bend * 0.35f + say, 1, y + 1.2f * h + say, 0.2f, y + 1 * h + say);
                    blob(low, -0.15f, y + 0.1f, 0.4f, y - 0.85f * h, 1.4f, y - 1.05f * h, l * 0.62f, y - 0.62f * h + bend * 0.12f, l * 0.92f, y + 0.12f + bend * 0.6f, l, y + 0.7f + bend, l * 0.82f, y + 0.55f + bend * 0.62f, l * 0.5f, y + 0.55f * h + bend * 0.15f, 1, y + 0.65f * h, 0, y + 0.55f * h);
                    blob(top, -0.1f, y + 0.05f, 0.4f, y - 0.8f * h, 1.3f, y - 1 * h, l * 0.6f, y - 0.55f * h + bend * 0.12f, l * 0.88f, y + 0.12f + bend * 0.55f, l * 0.94f, y + 0.45f + bend * 0.85f, l * 0.74f, y + 0.3f + bend * 0.5f, l * 0.45f, y + 0.25f * h + bend * 0.1f, 1, y + 0.35f * h, 0, y + 0.35f * h);
                    if (!plain) {
                        if (w[MARK] == ROOK) blob(mix(top, w[FACE], 0.25f), -0.45f, y + 0.3f, 0, y - 0.9f, 1, y - 1.25f, 1.9f, y - 0.75f, 1.5f, y + 0.3f, 1.2f, y + 1.1f, 0.1f, y + 1.1f); // no feathers there
                        else if (w[BEAK] != 3) for (int i = 0; i < 3; i++) feather(i == 1 ? w[MARK] == COLLAR ? w[ACCENT] : mix(w[FACE], shade(w[FACE]), 0.3f) : w[MARK] == COLLAR ? w[ACCENT] : w[FACE], 0.35f + 0.35f * i, y - 1.05f * h + 0.05f, 52 + 8 * i, w[BEAK] == 0 ? 1.9f : 1.4f, 0.26f); // bristles over the nostrils
                        if (fine) { line(lit, 1.8f, y - 0.62f * h, l * 0.72f, y - 0.22f * h + bend * 0.2f, 0.2f); disc(slit, 1.75f, y - 0.1f, 0.13f); }
                    }
                }
            }
        }
    }

    // ---------------------------------------------------------------- the Astrolynx

    /** this many worlds for each one that belongs to the Astrolynx */
    static final int RARE_PEOPLE = 10000;

    /** which people a world has: nearly always one of the seven common kinds, once in a great while the Astrolynx */
    static int species(long world) {
        seed(world * 0x5851F42DL + 0x41535452);
        if (roll(RARE_PEOPLE) == 0) return ASTRO;
        int kind = roll(7);
        return kind == ASTRO ? AVIAN : kind;
    }

    /** Violet: lilac fur, purple armor lit with cyan, a round black visor and a staff with an orb at each end */
    static Look violet(int age) {
        Look k = look(ASTRO, 0, 9, 0x0711, age);
        int[] f = LynxArt.FURS[0];
        k.coat = 0;
        k.skin = f[0]; k.belly = f[1]; k.mark = f[2];
        k.pattern = 0;
        k.ears = 0;
        k.beard = 0;
        k.eye = k.eye2 = LynxArt.PURPLE;
        k.wide = 1;
        k.tall = 1;
        k.beat = 1;
        k.style = LynxArt.SOLDIER;
        k.bodice = LynxArt.ARMOR;
        k.hem = LOIN;
        k.extra = 0;
        k.hat = 0;
        k.item = ORBS;
        k.metal = 0x6A2490;
        k.metal2 = 0x7A4052;
        k.accent = 0x62D4F4;
        k.glow = 0xF0B4FF;
        k.hair = 0xC45CF0;
        k.head = LynxArt.visorOf(age);
        k.tail = LynxArt.THICK;
        k.tailWide = k.tailLong = 1;
        k.tailFur = false;
        return k;
    }

    /** Violet's fur with Violet's eyes: nobody else has both */
    static boolean violet(Look k) { return k.kind == ASTRO && k.coat == 0 && k.eye == LynxArt.PURPLE; }

    /**
     * The Astrolynx: cats with a clear, soft belly. Under the chest their fur melts into it, and what drifts inside,
     * the color of their fur, does the work of organs. They had machines long before anyone else: soldiers and the
     * rich have worn visors since the middle ages, masks of dark glass that show a face only while they talk to someone.
     */
    static final class LynxArt {
        static final String[] FUR_NAMES = {"Violet", "Orchid", "Periwinkle", "Sky", "Teal", "Mint", "Lime", "Honey", "Apricot", "Coral", "Rose", "Silver", "Snow", "Midnight", "Cocoa", "Plum"};
        /** fur, its pale parts, its dark marks */
        static final int[][] FURS = {{0xDE8CEA, 0xF6D6FC, 0x8A3CA4}, {0xC65CC8, 0xF4C8F0, 0x6C2478}, {0x8C94F0, 0xDCE0FF, 0x444CA8}, {0x6CBCF0, 0xDCF2FF, 0x2C6CA4}, {0x3CB4AC, 0xC8F2E8, 0x1C6468}, {0x8CE0B4, 0xE4FCEC, 0x3C8C6C},
                {0xB0D85C, 0xF0FACC, 0x5C8430}, {0xF0C04C, 0xFFF2CC, 0x9C6420}, {0xF4A468, 0xFFE8D0, 0xA0522C}, {0xF07468, 0xFFDCD2, 0x9C3440}, {0xF08CB0, 0xFFE0EA, 0xA43C68}, {0xB4BCCC, 0xF2F4FA, 0x5C6480},
                {0xF0F0F8, 0xFFFFFF, 0x9CA0BC}, {0x4C5490, 0xB4BCE8, 0x242850}, {0xA07458, 0xECD4BC, 0x583828}, {0x7C4C94, 0xD8B8E4, 0x40204C}};
        static final int PURPLE = 0x5C1CA8;
        static final int[] EYES = {0xF2D040, 0xA4E05C, 0x6CD8E8, 0xF49C48, 0xE88CE0, 0xD8E4F8, PURPLE};
        static final int[] LIGHTS = {0x7CE8FF, 0xFFFFFF, 0xF0B4FF, 0x8CF4A8, 0xFFC45C, 0xFF9CB4};
        static final int COMMON = 0, RICH = 1, SOLDIER = 2, ARMOR = 5;
        /** what a visor is, always one shell of dark glass round the whole face and muzzle: loose, in flat panes and a heavy frame at first, at last close and smooth */
        static final int BOX = 1, CASE = 2, SCREEN = 3, GLASS = 4;
        static final String[] MOODS = {"Calm", "Happy", "Wink", "Surprised", "Angry", "Sad", "In love", "Sleepy", "Playful", "Curious", "Alert", "Switched off"};
        static final int OFF = 11;
        /** the faces on the first visors, in lamps; the last two are for speaking: calm with its mouth open, happy with it shut */
        private static final String[][] LAMPS = {
                {"#.......#", "##.....##", "##.....##", "....#....", "..#.#.#..", "...#.#..."},
                {".#.....#.", "#.#...#.#", ".........", "....#....", "..#####..", "...###..."},
                {"#........", "##.......", "##.....##", "....#....", "..#.#.#..", "...#.#..."},
                {"##.....##", "##.....##", "##.....##", "....#....", "...###...", "...###..."},
                {"#.......#", "##.....##", ".##...##.", "....#....", "...###...", "..#...#.."},
                {".##...##.", "##.....##", "#.......#", "....#....", "...#.#...", "..#...#.."},
                {"#.#...#.#", "###...###", ".#.....#.", "....#....", "..#.#.#..", "...#.#..."},
                {".........", "#.#...#.#", ".#.....#.", "....#....", ".........", "....#...."},
                {"#........", "##.....#.", "##....#.#", "....#....", "..#.#.#..", "...###..."},
                {"#......##", "##.....##", "##.....##", "....#....", "..#.#....", "...#....."},
                {"##.....##", "##.....##", ".........", "....#....", "..#####..", "..#.#.#.."},
                {"#.......#", "##.....##", "##.....##", "....#....", "..#####..", "...###..."},
                {".#.....#.", "#.#...#.#", ".........", "....#....", "..#.#.#..", "...#.#..."}};

        static int visorOf(int age) { return age < 5 ? 0 : age == 5 ? BOX : age == 6 ? CASE : age == 7 ? SCREEN : GLASS; }

        static void look(Look k) {
            k.coat = roll(FURS.length);
            int[] f = FURS[k.coat];
            k.skin = near(f[0], 6);
            k.belly = near(f[1], 3);
            k.mark = near(f[2], 5);
            k.eye = k.eye2 = EYES[roll(EYES.length)];
            k.pattern = any(0, 0, 1, 1, 2, 3, 4); // plain, spots, dark points, pale mask and socks, stripes
            k.ears = chance(0.6f) ? 1 : 0; // a lynx's tufts
            k.beard = chance(0.5f) ? 1 : 0; // long cheeks
            float rank = some(0, 1);
            k.style = rank < 0.55f ? COMMON : rank < 0.75f ? RICH : SOLDIER;
            k.glow = k.age == 5 ? any(0xFFB84C, 0xFFB84C, 0x7CF090) : LIGHTS[roll(LIGHTS.length)];
            k.accent = any(0x62D4F4, 0x62D4F4, 0xFFC45C, 0x7CF0A8, 0xFF7C94);
            k.metal2 = any(0x7A4052, 0x7A5436, 0x5C4A58, 0x8C6A48);
            k.hair = any(k.skin, 0xC45CF0, 0x62D4F4, 0xFFC45C, 0x7CF0A8);
            k.face = -1;
            k.head = k.style == COMMON ? 0 : visorOf(k.age);
            int a = k.age, era = a < 2 ? 0 : a < 5 ? 1 : a < 7 ? 2 : a < 8 ? 3 : 4;
            int[] dye = CLOTH[era];
            k.top = near(dye[roll(dye.length)], 8);
            k.legs = near(dye[roll(dye.length)], 8);
            if (far(k.top, k.skin) < 70) k.top = mix(k.top, far(WHITE, k.skin) < 120 ? INK : WHITE, 0.55f);
            if (far(k.legs, k.top) < 45) k.legs = mix(k.legs, INK, 0.45f);
            k.trim = k.style == RICH ? GOLD : any(GOLD, WHITE, 0xC8503C, 0x3C78A0, 0x4C9A6C);
            k.bodice = a < 2 ? any(BARE, ONE_SHOULDER, SLEEVELESS) : a < 5 ? any(ONE_SHOULDER, SLEEVELESS, SHORT) : any(SHORT, LONG, LONG);
            k.hem = a < 2 ? any(LOIN, SKIRT) : a < 7 ? any(SKIRT, SKIRT, TROUSERS) : any(LOIN, TROUSERS, TROUSERS);
            k.extra = a < 2 ? any(0, BEADS, FURRY) : a < 5 ? any(0, BEADS, STRIPES, CLOAK) : any(0, STRIPES, BADGE, SCARF, CLOAK);
            if (k.style == RICH) k.extra |= a < 7 ? CLOAK : BADGE;
            k.item = any(0, 0, ORBS, ORBS, a < 5 ? BASKET : TABLET, a < 2 ? FRUIT : BOOK);
            if (k.style == SOLDIER) {
                k.bodice = ARMOR;
                k.hem = any(LOIN, LOIN, SKIRT);
                k.extra = chance(0.2f) ? CLOAK : 0;
                k.item = chance(0.8f) ? ORBS : 0;
                k.metal = a < 2 ? near(0x8A6040, 8) : a < 3 ? near(0xC08048, 6) : a < 7 ? any(0x8C94A8, 0xB08C50, 0x5C6480) : any(0x6A2490, 0x2C4C8C, 0x2C6C64, 0x8C2C4C, 0x3A4058, 0xDCE0EC);
                if (far(k.metal, k.skin) < 70) k.metal = shade(shade(k.metal));
            }
        }

        static int paw(Look k) { return k.pattern == 2 ? mix(k.skin, k.mark, 0.7f) : k.pattern == 3 ? k.belly : k.skin; }

        // the clear tail: the belly goes on into it

        static final String[] TAILS = {"Slender", "Curled", "Plume", "Bobtail", "Thick"};
        static final int SLENDER = 0, CURLED = 1, PLUME = 2, BOBTAIL = 3, THICK = 4;
        private static final int MOST = 22;
        private static final float[] tx = new float[MOST + 1], ty = new float[MOST + 1], tr = new float[MOST + 1], ux = new float[MOST + 1], uy = new float[MOST + 1];
        private static int tn;

        /** the tail it was born with. Not rolled, so that nothing else about anybody changes */
        static void born(Look k) {
            long z = (Float.floatToIntBits(k.beat) * 31L + k.skin) * 0x9E3779B97F4A7C15L;
            z = (z ^ z >>> 30) * 0xBF58476D1CE4E5B9L;
            z = (z ^ z >>> 27) * 0x94D049BB133111EBL;
            z ^= z >>> 31;
            int a = (int) (z & 0xFF);
            k.tail = a < 90 ? SLENDER : a < 135 ? CURLED : a < 190 ? PLUME : a < 220 ? BOBTAIL : THICK;
            k.tailWide = 0.85f + 0.35f * (z >> 8 & 0xFF) / 255;
            k.tailLong = 0.82f + 0.32f * (z >> 16 & 0xFF) / 255;
            k.tailFur = (z >> 24 & 0xFF) < 10; // hardly anyone's
        }

        /** where it goes: points along its middle, how thick it is there and which way its upper side is */
        private static void lay(Look k, float time, float walk) {
            int kind = k.tail;
            float sway = (float) Math.sin((walk > 0 ? 2.8f : 1.4f) * time + k.beat), w = k.wide;
            float a = kind == SLENDER ? 164 : kind == CURLED ? 176 : kind == PLUME ? 172 : kind == BOBTAIL ? 196 : 187;
            float turn = kind == SLENDER ? 118 + 16 * sway : kind == CURLED ? 325 + 18 * sway : kind == PLUME ? 88 + 14 * sway : kind == BOBTAIL ? 24 + 14 * sway : -58 + 9 * sway;
            float length = (kind == SLENDER ? 13 : kind == CURLED ? 15 : kind == PLUME ? 12.5f : kind == BOBTAIL ? 6.4f : 13) * k.tailLong;
            tn = plain ? 9 : fine ? MOST : 14;
            float x = -1.1f * w, y = kind == THICK ? -9 : -8.8f, step = length / tn;
            for (int i = 0; i <= tn; i++) {
                float t = i / (float) tn, root = Math.max(0, 1 - t / (kind == BOBTAIL ? 0.5f : 0.3f));
                float r = kind == SLENDER ? 0.74f - 0.2f * t : kind == CURLED ? 0.86f - 0.38f * t : kind == PLUME ? 0.72f + 0.72f * sin(180 * (float) Math.pow(t, 1.35f)) - 0.12f * t : kind == BOBTAIL ? 1.12f - 0.22f * t : 2.25f * (1 - t) + 0.6f * t + 0.3f * sin(180 * t);
                r *= k.tailWide;
                tr[i] = r + Math.max(0, 1.75f - r) * root * root; // as wide as the hips where it begins
                tx[i] = x;
                ty[i] = Math.min(y, -0.15f - tr[i]);
                x += step * cos(a);
                y += step * sin(a);
                a += turn / tn * (kind == CURLED ? 0.25f + 1.5f * t : 0.4f + 1.2f * t);
            }
            for (int i = 0; i <= tn; i++) {
                int b = Math.max(0, i - 1), d = Math.min(tn, i + 1);
                float dx = tx[d] - tx[b], dy = ty[d] - ty[b], l = Math.max(0.01f, (float) Math.sqrt(dx * dx + dy * dy));
                ux[i] = -dy / l;
                uy[i] = dx / l;
            }
        }

        private static float side(float[] at, float[] up, float t, float of) { // of: 1 its upper side, -1 its lower
            float f = Math.max(0, Math.min(tn - 0.001f, t * tn));
            int i = (int) f;
            f -= i;
            return at[i] + (at[i + 1] - at[i]) * f + of * (up[i] * tr[i] * (1 - f) + up[i + 1] * tr[i + 1] * f);
        }

        /** the part of it between two heights, -1 to 1, from t0 to t1 of its length */
        private static void along(float t0, float t1, float low, float high, boolean tip) {
            path.reset();
            int n = Math.max(2, Math.round((t1 - t0) * tn));
            for (int i = 0; i <= n; i++) {
                float t = t0 + (t1 - t0) * i / n;
                if (i == 0) path.moveTo(side(tx, ux, t, high), side(ty, uy, t, high)); else path.lineTo(side(tx, ux, t, high), side(ty, uy, t, high));
            }
            if (tip) { // round at its end
                float r = tr[tn] * high, fx = uy[tn], fy = -ux[tn]; // onward
                for (int i = 1; i < 6; i++) path.lineTo(tx[tn] + r * (ux[tn] * cos(30 * i) + fx * sin(30 * i)), ty[tn] + r * (uy[tn] * cos(30 * i) + fy * sin(30 * i)));
            }
            for (int i = n; i >= 0; i--) { float t = t0 + (t1 - t0) * i / n; path.lineTo(side(tx, ux, t, low), side(ty, uy, t, low)); }
            path.close();
            c.drawPath(path, p);
        }

        /** what has settled in it: along its lower side, and all of its tip */
        private static void settled(Look k, float less, float time) {
            path.reset();
            int n = tn;
            for (int i = 0; i <= n; i++) {
                float t = i / (float) n, up = Math.min(1, Math.max(0, (t - 0.72f) / 0.2f));
                float h = -0.42f + 0.1f * (float) Math.sin(9 * t + 1.4f * time + k.beat) + (1.42f - less) * up * up * (3 - 2 * up) - less;
                if (i == 0) path.moveTo(side(tx, ux, t, h), side(ty, uy, t, h)); else path.lineTo(side(tx, ux, t, h), side(ty, uy, t, h));
            }
            float r = tr[n] * (1 - less), fx = uy[n], fy = -ux[n];
            for (int i = 1; i < 6; i++) path.lineTo(tx[n] + r * (ux[n] * cos(30 * i) + fx * sin(30 * i)), ty[n] + r * (uy[n] * cos(30 * i) + fy * sin(30 * i)));
            for (int i = n; i >= 0; i--) path.lineTo(side(tx, ux, i / (float) n, less - 1), side(ty, uy, i / (float) n, less - 1));
            path.close();
            c.drawPath(path, p);
        }

        static void tail(Look k, float time, float walk) {
            if (k.tail < 0) born(k);
            lay(k, time, walk);
            float night = dark;
            if (k.tailFur) {
                paint(shade(k.skin));
                along(0, 1, -1, 1, true);
                paint(k.skin);
                if (!plain) along(0, 1, -0.45f, 0.94f, true);
                if (k.pattern == 2 || k.tail == BOBTAIL) { paint(k.mark); along(0.72f, 1, -1, 1, true); }
            } else {
                int deep = mix(k.skin, 0x1C0C40, 0.74f), rim = mix(k.skin, deep, 0.38f);
                glaze(deep, 0.84f);
                along(0, 1, -1, 1, true);
                dark = night * 0.5f;
                if (!plain) {
                    glaze(mix(deep, k.skin, 0.35f), 0.5f);
                    along(0, 0.97f, -0.5f, 0.86f, false);
                }
                paint(plain ? k.skin : rim);
                settled(k, 0, time);
                if (!plain) { paint(k.skin); settled(k, 0.13f, time); }
                int many = plain ? 2 : k.tail == BOBTAIL ? 2 : k.tail == THICK ? 6 : 5;
                for (int i = 0; i < many; i++) { // adrift, each to and fro along its own stretch
                    float a = 0.7f * time + k.beat + 2.3f * i, t = 0.2f + 0.56f * (i + 0.5f) / many + 0.22f / many * (float) Math.sin(a), up = 0.18f + 0.2f * (float) Math.sin(1.4f * time + 1.9f * i);
                    float r = side(tr, NONE, t, 0) * (i % 2 == 0 ? 0.52f : 0.4f), x = side(tx, ux, t, up), y = side(ty, uy, t, up);
                    if (plain) { disc(k.skin, x, y, r); continue; }
                    float wide = 1 + 0.16f * (float) Math.cos(a);
                    drift(rim, x, y, r * wide, r / wide, a, i);
                    drift(k.skin, x - 0.03f, y - 0.03f, r * wide * 0.82f, r / wide * 0.8f, a, i);
                    if (fine) oval(mix(k.skin, WHITE, 0.4f), x - r * 0.32f, y - r * 0.36f, r * 0.24f, r * 0.15f);
                }
                dark = night;
                if (!plain) { // light on its upper side
                    glaze(k.belly, 0.36f);
                    along(0.2f, 0.93f, 0.72f, 0.9f, false);
                    glaze(WHITE, 0.55f);
                    along(0.42f, 0.6f, 0.62f, 0.78f, false);
                    along(0.63f, 0.67f, 0.62f, 0.78f, false);
                }
            }
            if (plain) return;
            if (k.pattern == 4) for (int i = 0; i < 4; i++) { glaze(k.mark, 0.85f); along(0.34f + 0.15f * i, 0.39f + 0.15f * i, -0.1f, 1, false); } // stripes over the back of it
            if (k.pattern == 1) for (int i = 0; i < 5; i++) { float t = 0.32f + 0.13f * i; disc(k.mark, side(tx, ux, t, 0.62f), side(ty, uy, t, 0.62f), 0.2f * side(tr, NONE, t, 0) + 0.06f); }
            if (k.bodice == ARMOR && !k.child) plates(k);
            else if (k.style == RICH && k.tail != BOBTAIL) for (int i = 0; i < 2; i++) { // a pair of rings
                paint(shade(k.trim));
                along(0.5f + 0.1f * i, 0.55f + 0.1f * i, -1.1f, 1.1f, false);
                paint(k.trim);
                along(0.5f + 0.1f * i, 0.55f + 0.1f * i, -0.3f, 1.1f, false);
            }
        }

        private static final float[] NONE = new float[MOST + 1];

        /** a soldier's guards: over the back of the tail, each narrow below, with light along its hind edge */
        private static void plates(Look k) {
            int many = k.tail == BOBTAIL ? 1 : 3;
            for (int i = 0; i < many; i++) {
                float t = k.tail == BOBTAIL ? 0.55f : 0.36f + 0.19f * i, half = (k.tail == BOBTAIL ? 0.17f : k.tail == THICK ? 0.086f : 0.066f) - 0.009f * i, m = t + half * 0.35f;
                if (k.age > 4) {
                    light(k.accent, 0.95f);
                    guard(t + half * 0.34f, m + half * 0.26f, half * 1.02f, 0.76f, 1.13f);
                }
                paint(shade(k.metal));
                guard(t, m, half, 0.8f, 1.2f);
                paint(k.metal);
                guard(t - half * 0.08f, m, half * 0.84f, 0.62f, 1.16f);
                if (fine) { paint(bright(k.metal)); along(t - half * 0.78f, t + half * 0.7f, 0.98f, 1.14f, false); }
            }
        }

        private static void guard(float t, float m, float half, float down, float up) {
            curve(side(tx, ux, t - half, up * 0.8f), side(ty, uy, t - half, up * 0.8f), side(tx, ux, t - half * 0.7f, up), side(ty, uy, t - half * 0.7f, up), side(tx, ux, t + half * 0.7f, up), side(ty, uy, t + half * 0.7f, up),
                    side(tx, ux, t + half, up * 0.8f), side(ty, uy, t + half, up * 0.8f), side(tx, ux, m + half * 0.42f, -down * 0.8f), side(ty, uy, m + half * 0.42f, -down * 0.8f), side(tx, ux, m, -down), side(ty, uy, m, -down),
                    side(tx, ux, m - half * 0.42f, -down * 0.8f), side(ty, uy, m - half * 0.42f, -down * 0.8f));
        }

        // the clear belly

        private static float room(float y, float w) { // how wide it is inside at this height
            float d = (y + 9.2f) / 3.45f;
            return y < -9.2f ? 2.25f * w : 2.28f * w * (float) Math.sqrt(Math.max(0, 1 - d * d));
        }

        private static void belly(Look k, float w, float swing, float time) {
            int deep = mix(k.skin, 0x1C0C40, 0.74f);
            float wob = (float) Math.sin(time * 2.8f + k.beat), night = dark, give = 0.022f * wob + 0.05f * Math.abs(swing);
            c.save();
            c.translate(0.05f * w, -11);
            c.rotate(-3 * swing);
            c.scale(1 + give, 1 - give); // soft: it settles with every step
            c.translate(0, 11);
            glaze(deep, 0.8f);
            curve(-1.95f * w, -11.6f, -2.32f * w, -10, -2.36f * w, -8.3f, -1.75f * w, -6.6f, 0, -5.85f, 1.75f * w, -6.6f, 2.36f * w, -8.3f, 2.32f * w, -10, 1.95f * w, -11.6f);
            dark = night * 0.5f; // what lives in it shines a little
            if (!plain) {
                glaze(mix(deep, k.skin, 0.35f), 0.55f);
                curve(-1.8f * w, -11.4f, -2.1f * w, -9.8f, -2.1f * w, -8.3f, -1.5f * w, -7, -0.2f * w, -6.9f, 0.8f * w, -8.1f, 1.1f * w, -9.8f, 0.9f * w, -11.4f);
            }
            int rim = mix(k.skin, deep, 0.38f);
            float level = 0.1f * (float) Math.sin(1.4f * time + k.beat);
            blob(rim, -1.72f * w, -7.1f - level, -0.7f * w, -6.95f, 0.5f * w, -7.15f, 1.72f * w, -7.05f + level, 1.4f * w, -6.5f, 0, -6.02f, -1.4f * w, -6.5f); // what has settled
            if (!plain) blob(k.skin, -1.5f * w, -6.98f - level, -0.7f * w, -6.8f, 0.4f * w, -7, 1.35f * w, -6.92f + level, 0.9f * w, -6.5f, -0.2f * w, -6.24f, -1.2f * w, -6.52f);
            for (int i = 0; i < (plain ? 3 : 5); i++) { // shapeless, each on its own slow way up and down
                float a = 0.7f * time + k.beat + 2.5f * i, y = -9.15f + (1.25f - 0.12f * i) * (float) Math.sin(a), move = Math.abs((float) Math.cos(a)), size = i == 0 ? 0.82f : i == 1 ? 0.72f : i == 2 ? 0.64f : i == 3 ? 0.5f : 0.4f;
                float rx = size * w * (1.3f - 0.4f * move), ry = size * (0.74f + 0.3f * move), edge = room(y + ry * 0.7f, w) - 0.22f;
                float home = i == 0 ? -1.15f : i == 1 ? 1.2f : i == 2 ? 0.1f : i == 3 ? -0.55f : 0.7f, x = home * w + 0.2f * (float) Math.sin(1.4f * time + 2 * i);
                x = Math.max(rx - edge, Math.min(edge - rx, x));
                if (plain) { oval(k.skin, x, y, rx, ry); continue; }
                drift(rim, x, y, rx, ry, a, i);
                drift(k.skin, x - 0.05f, y - 0.05f, rx * 0.84f, ry * 0.82f, a, i);
                if (fine) oval(mix(k.skin, WHITE, 0.4f), x - rx * 0.34f, y - ry * 0.4f, rx * 0.24f, ry * 0.15f);
            }
            dark = night;
            if (!plain) { // light along the outside
                glaze(k.belly, 0.4f);
                curve(-2.14f * w, -10.2f, -2.22f * w, -9, -2.08f * w, -7.9f, -1.6f * w, -7, -1.86f * w, -8, -1.96f * w, -9);
                glaze(WHITE, 0.55f);
                curve(1.72f * w, -9.9f, 1.92f * w, -9.8f, 1.9f * w, -8.7f, 1.74f * w, -8.6f);
            }
            if (k.bodice != ARMOR && k.bodice != BARE) { // the fur of the chest melts into it
                int fur = dark > 0 ? mix(k.skin, 0x080C1C, 0.62f * dark) : k.skin;
                p.setColor(0xFFFFFFFF);
                p.setShader(new LinearGradient(0, -11, 0, -8.7f, new int[]{at(fur, 1), at(fur, 0.55f), at(fur, 0)}, new float[]{0, 0.45f, 1}, Shader.TileMode.CLAMP));
                curve(-1.95f * w, -11.8f, -2.32f * w, -10, -2.34f * w, -8.6f, 0, -8.5f, 2.34f * w, -8.6f, 2.32f * w, -10, 1.95f * w, -11.8f);
                p.setShader(null);
            }
            c.restore();
        }

        private static void drift(int rgb, float x, float y, float rx, float ry, float a, int i) {
            float[] at = new float[16];
            for (int j = 0; j < 8; j++) {
                float turn = (float) (Math.PI / 4 * j), r = 1 + 0.15f * (float) Math.sin(2 * turn + a + i) + 0.09f * (float) Math.sin(3 * turn - 2 * a + i);
                at[2 * j] = x + rx * r * (float) Math.cos(turn);
                at[2 * j + 1] = y + ry * r * (float) Math.sin(turn);
            }
            blob(rgb, at);
        }

        /** fur that is solid at the chest and gone a little way down */
        private static void melt(int rgb, float... at) {
            int fur = dark > 0 ? mix(rgb, 0x080C1C, 0.62f * dark) : rgb;
            p.setColor(0xFFFFFFFF);
            p.setShader(new LinearGradient(0, -11.5f, 0, -8.7f, new int[]{PeopleArt.at(fur, 1), PeopleArt.at(fur, 0.6f), PeopleArt.at(fur, 0)}, new float[]{0, 0.45f, 1}, Shader.TileMode.CLAMP));
            curve(at);
            p.setShader(null);
        }

        static void torso(Look k, float w, float breath, float swing, float time) {
            float t = -14.2f - breath, sh = 2.75f * w, low = -10.7f;
            boolean armor = k.bodice == ARMOR;
            int suit = 0x8C8698, neck = armor && k.age > 5 ? suit : k.skin;
            belly(k, w, swing, time);
            if (k.hem == SKIRT) for (int i = 0; i < 2; i++) { // cloth at each hip, clear of the belly
                float d = i == 0 ? -1 : 1, s = 0.7f * swing;
                int rgb = armor ? k.metal : k.legs;
                poly(i == 0 ? rgb : shade(rgb), d * 1.95f * w, -9.6f, d * 2.75f * w, -8.9f, d * 3.5f * w + s, -4.6f, d * 2.05f * w + s, -4.3f, d * 1.7f * w, -7.2f);
                if (!plain) line(armor ? k.accent : k.trim, d * 3.45f * w + s, -5, d * 2.02f * w + s, -4.7f, 0.42f);
            }
            limb(neck, 0.1f, t + 0.6f, 1.3f, 0.3f, t - 1.4f, 1.25f);
            boolean bare = k.bodice == BARE || k.bodice == ONE_SHOULDER;
            int skin = armor ? k.age > 5 ? suit : k.leather : bare ? k.skin : k.top;
            if (k.bodice == BARE) {
                melt(shade(skin), -sh, t + 0.7f, -sh * 0.5f, t, sh * 0.5f, t, sh, t + 0.7f, 2.34f * w, -11.4f, 2.32f * w, -10, 2.34f * w, -8.6f, 0, -8.6f, -2.34f * w, -8.6f, -2.32f * w, -10, -2.34f * w, -11.4f);
                melt(skin, -sh * 0.97f, t + 0.75f, -sh * 0.5f, t + 0.08f, sh * 0.3f, t + 0.1f, sh * 0.55f, t + 1.2f, 1.1f * w, -11.2f, 1.2f * w, -8.6f, -2.3f * w, -8.6f, -2.28f * w, -10, -2.3f * w, -11.4f);
            } else {
                blob(shade(skin), -sh, t + 0.7f, -sh * 0.5f, t, sh * 0.5f, t, sh, t + 0.7f, 2.34f * w, low - 1, 2.05f * w, low, 0, low + 0.3f, -2.05f * w, low, -2.34f * w, low - 1);
                blob(skin, -sh * 0.97f, t + 0.75f, -sh * 0.5f, t + 0.08f, sh * 0.3f, t + 0.1f, sh * 0.55f, t + 1.2f, 0.95f * w, low - 0.6f, 0.7f * w, low + 0.2f, -2 * w, low - 0.05f, -2.28f * w, low - 1);
            }
            if (bare) {
                if (!plain) { // a pale chest
                    poly(k.belly, -1 * w, t + 0.5f, 1.6f * w, t + 0.5f, 1.4f * w, t + 1.7f, 0.95f * w, t + 1.6f, 0.4f * w, t + 2.9f, -0.1f * w, t + 1.9f, -0.65f * w, t + 2);
                    if (k.pattern == 1) for (int i = 0; i < 4; i++) disc(k.mark, (i % 2 == 0 ? -1.75f : 2) * w + 0.1f * i, t + 1.3f + 0.42f * i, 0.24f);
                }
            }
            if (k.bodice == ONE_SHOULDER) poly(k.top, -sh, t + 0.6f, -sh * 0.45f, t - 0.05f, 2.15f * w, low - 1, 2 * w, low + 0.15f, -2 * w, low + 0.15f, -2.3f * w, low - 1);
            if (armor) {
                int m = k.metal;
                poly(shade(m), -2.3f * w, t + 0.25f, 2.35f * w, t + 0.25f, 1.9f * w, t + 1.9f, 0.4f * w, t + 3.3f, -1.5f * w, t + 2);
                poly(m, -2.3f * w, t + 0.25f, 0.9f * w, t + 0.25f, 0.5f * w, t + 3.2f, -1.5f * w, t + 2);
                blob(bright(m), -1.6f, t + 0.1f, -1.2f, t - 0.55f, 0.3f, t - 0.3f, 1.8f, t - 0.55f, 2.1f, t + 0.1f, 0.4f, t + 0.7f);
                blob(suit == neck ? shade(suit) : k.skin, -1.2f, t - 0.1f, -0.9f, t - 0.8f, 1.5f, t - 0.8f, 1.7f, t - 0.1f, 0.4f, t + 0.35f);
                if (!plain) {
                    if (k.age > 4) light(k.accent, 0.95f); else paint(bright(m));
                    line(-1.85f * w, t + 0.95f, 0.35f * w, t + 1.85f, 0.2f);
                    line(0.35f * w, t + 1.85f, 2 * w, t + 0.95f, 0.2f);
                }
            } else if (fine) {
                int keep = k.extra;
                k.extra &= BEADS | STRIPES | BADGE;
                details(k, w, t);
                k.extra = keep;
                if (k.bodice == LONG) { line(shade(shade(k.top)), 0.5f, t + 0.3f, 0.5f, low + 0.1f, 0.22f); poly(bright(k.top), -1, t - 0.2f, 0.5f, t + 1.1f, -0.9f, t + 1.2f); poly(k.top, 1.9f, t - 0.2f, 0.5f, t + 1.1f, 1.8f, t + 1.2f); }
                if (!bare) line(k.trim, -1.9f * w, low - 0.05f, 1.9f * w, low - 0.05f, 0.3f);
            }
            over(k, w, t, sh);
            if (armor) { // the plate on the far shoulder
                float x = 2.65f * w, y = t + 0.6f;
                poly(shade(k.metal), x - 0.7f, y - 1, x + 0.9f, y - 0.5f, x + 1.5f, y + 1.4f, x + 0.9f, y + 2.6f, x - 0.5f, y + 1.8f);
                poly(k.metal, x - 0.7f, y - 1, x + 0.5f, y - 0.6f, x + 0.8f, y + 1.8f, x - 0.5f, y + 1.6f);
                if (!plain && k.age > 4) { light(k.accent, 1); line(x + 0.95f, y - 0.35f, x + 1.42f, y + 1.35f, 0.24f); line(x + 1.42f, y + 1.35f, x + 0.92f, y + 2.45f, 0.24f); glow(k.accent, x + 1.3f, y + 1.2f, 1.7f, 0.16f + 0.24f * dark); }
            }
        }

        // the staff

        private static void hook(Look k, float x, float y, float turn, float size, float time) {
            int wood = k.metal2, orb = k.hair;
            float on = k.age < 3 ? 0 : 0.8f + 0.2f * (float) Math.sin(time * 2.8f + k.beat);
            c.save();
            c.translate(x, y);
            c.rotate(turn);
            c.scale(size, size);
            if (on > 0) glow(orb, -1.2f, -1.75f, 2.6f, (0.28f + 0.4f * dark) * on);
            poly(shade(shade(wood)), -0.46f, 0.5f, -0.66f, -0.9f, 0.05f, -2.2f, 0, -2.75f, -1.7f, -2.6f, -2.2f, -1.9f, -2.15f, -3.1f, -1.6f, -3.75f, 0.2f, -3.9f, 1.55f, -4.9f, 1.35f, -2.9f, 0.62f, -0.9f, 0.46f, 0.5f);
            poly(wood, -0.3f, 0.5f, -0.46f, -0.85f, 0.25f, -2.2f, 0.15f, -2.95f, -1.75f, -2.8f, -1.98f, -2.5f, -1.95f, -3.05f, -1.5f, -3.55f, 0.3f, -3.7f, 1.3f, -4.4f, 1.1f, -2.9f, 0.42f, -0.9f, 0.3f, 0.5f);
            if (fine) { int grain = shade(shade(wood)); line(grain, -0.05f, 0.2f, -0.1f, -0.9f, 0.12f); line(grain, 0.15f, -1.1f, 0.65f, -2.4f, 0.12f); line(grain, -1.2f, -3.2f, 0.4f, -3.3f, 0.12f); }
            float night = dark;
            if (on > 0) dark *= 0.15f;
            disc(shade(orb), -1.2f, -1.75f, 0.92f);
            disc(on > 0 ? orb : mix(orb, 0x8A8494, 0.45f), -1.28f, -1.82f, 0.74f);
            if (!plain) oval(mix(orb, WHITE, 0.75f), -1.5f, -2.1f, 0.22f, 0.16f);
            dark = night;
            c.restore();
        }

        static void staff(Look k, float x, float y, float time) {
            int wood = k.metal2;
            c.save();
            if (k.head > 0 && !k.child) c.rotate(7, x, y); // held clear of the visor
            hook(k, x - 0.15f, y + 6.1f, 180, 0.7f, time);
            hook(k, x + 0.1f, y - 5.4f, 0, 1, time);
            poly(shade(shade(wood)), x - 0.38f, y - 5.6f, x + 0.58f, y - 5.6f, x + 0.45f, y - 2.6f, x + 0.62f, y, x + 0.35f, y + 3.2f, x + 0.2f, y + 6.3f, x - 0.5f, y + 6.3f, x - 0.42f, y + 3, x - 0.28f, y, x - 0.5f, y - 2.8f);
            poly(wood, x - 0.2f, y - 5.6f, x + 0.4f, y - 5.6f, x + 0.28f, y - 2.6f, x + 0.44f, y, x + 0.18f, y + 3.2f, x + 0.04f, y + 6.3f, x - 0.34f, y + 6.3f, x - 0.25f, y + 3, x - 0.1f, y, x - 0.33f, y - 2.8f);
            if (fine) for (int i = 0; i < 3; i++) line(shade(shade(wood)), x + 0.05f, y - 4.6f + 3 * i, x + 0.12f, y - 3.2f + 3 * i, 0.13f);
            c.restore();
        }

        // the head

        private static void ear(Look k, float x, float y, float turn, float h, float w, boolean far) {
            int fur = k.pattern == 2 ? mix(k.skin, k.mark, 0.7f) : k.skin, in = mix(k.belly, 0xA49CB0, 0.4f);
            if (far) fur = shade(fur);
            c.save();
            c.translate(x, y);
            c.rotate(turn);
            if (!plain && !far) poly(k.belly, -w * 1.12f, 0.4f, -w * 0.58f, -h * 0.72f, 0, -h * 1.05f, 0.2f, -h * 0.9f, -w * 0.4f, 0.4f);
            poly(fur, -w, 0.4f, -w * 0.45f, -h * 0.72f, 0, -h, w * 0.6f, -h * 0.62f, w, 0.4f);
            if (!plain) poly(in, -w * 0.5f, 0.2f, -w * 0.2f, -h * 0.6f, 0, -h * 0.78f, w * 0.35f, -h * 0.5f, w * 0.55f, 0.2f);
            if (k.ears == 1) { // a lynx's tuft
                poly(k.mark, -w * 0.3f, -h * 0.78f, -0.12f, -h - 1.05f, 0.05f, -h - 0.5f, 0.3f, -h - 0.95f, w * 0.38f, -h * 0.74f);
            }
            c.restore();
        }

        static void head(Look k, float time) {
            int visor = k.child ? 0 : k.head, skin = k.skin, low = shade(skin);
            boolean hood = visor >= SCREEN && k.style == SOLDIER;
            float flick = ((time * 0.4f + k.beat) % 1f) < 0.05f ? 9 : 0;
            ear(k, 1.75f, -1.6f, 24, 2.5f, 1.05f, true);
            ear(k, -1.75f, -1.45f, -20 - flick, 2.75f, 1.2f, false);
            if (!hood) { // cheeks
                float l = k.beard == 1 ? 1 : 0.5f;
                int fur = k.pattern == 3 ? k.belly : mix(skin, k.belly, 0.45f);
                poly(shade(fur), 2, 0.2f, 2.7f + 0.5f * l, 1.3f + 0.4f * l, 2.35f, 1.5f, 2.3f + 0.4f * l, 2.2f + 0.6f * l, 1.2f, 2.1f);
                poly(fur, -2.5f, -0.1f, -3.1f - 0.7f * l, 1.1f + 0.2f * l, -2.8f, 1.3f, -2.9f - 0.6f * l, 2.2f + 0.3f * l, -2.1f, 2, -1.8f - 0.2f * l, 2.8f + 0.5f * l, -0.8f, 2.1f);
            }
            blob(low, -2.8f, -0.4f, -1.8f, -2.1f, -0.2f, -2.75f, 1.5f, -2.2f, 2.6f, -0.8f, 2.55f, 0.9f, 1.4f, 2.3f, -1.2f, 2.25f, -2.8f, 1);
            blob(skin, -2.75f, -0.4f, -1.8f, -2.05f, -0.25f, -2.7f, 1.3f, -2.15f, 2.3f, -0.8f, 2.2f, 0.8f, 1, 2, -1.2f, 2, -2.7f, 0.9f);
            if (visor == 0) face(k, time);
            else {
                if (!plain && k.pattern == 1) for (int i = 0; i < 3; i++) disc(k.mark, -2 + 0.55f * i, -1.2f - 0.4f * i, 0.2f);
                visor(k, visor, hood, time);
            }
        }

        private static void face(Look k, float time) {
            int skin = k.skin;
            if (!plain) {
                if (k.pattern == 1) for (int i = 0; i < 7; i++) disc(k.mark, -1.45f + 0.62f * (i % 5) + 0.3f * (i / 5), -1.9f + 0.42f * (i / 5) - (i == 2 ? 0.2f : i == 1 || i == 3 ? 0.1f : 0), i % 2 == 0 ? 0.2f : 0.15f);
                if (k.pattern == 4) {
                    for (int i = 0; i < 3; i++) poly(k.mark, -0.75f + 0.75f * i, -2.45f + 0.1f * Math.abs(i - 1), -0.35f + 0.75f * i, -2.5f + 0.1f * Math.abs(i - 1), -0.3f + 0.55f * i, -1.35f);
                    for (int i = 0; i < 2; i++) poly(k.mark, -2.75f, 0.05f + 0.7f * i, -2.7f, 0.4f + 0.7f * i, -1.65f, 0.35f + 0.55f * i);
                }
                if (k.pattern == 2) blob(mix(skin, k.mark, 0.6f), -0.9f, -0.9f, 0.7f, -1.5f, 2.2f, -0.9f, 2.4f, 0.8f, 1.2f, 1.9f, -0.5f, 1.5f);
                if (k.pattern == 3) blob(k.belly, -1.5f, -0.9f, -0.4f, -1.6f, 0.7f, -0.9f, 1.8f, -1.55f, 2.35f, -0.6f, 2.1f, 1, 1, 1.95f, -1.1f, 1.8f);
                if (k.pattern < 2) { oval(k.belly, -0.5f, -1.15f, 0.62f, 0.36f); oval(k.belly, 1.68f, -1.15f, 0.52f, 0.34f); }
            }
            oval(shade(k.belly), 1.02f, 1.2f, 1.34f, 0.92f);
            oval(k.belly, 0.92f, 1.12f, 1.22f, 0.8f);
            slits(k, -0.45f, 1.7f, -0.25f, 0.7f, time);
            int nose = mix(k.mark, 0xE07C98, 0.55f);
            poly(nose, 1, 0.42f, 1.9f, 0.42f, 1.46f, 0.92f);
            if (fine) {
                int ink = shade(shade(k.mark));
                line(ink, 1.44f, 0.9f, 1.4f, 1.22f, 0.15f);
                arc(ink, 0.98f, 1.2f, 0.44f, 0.32f, 0.16f, 10, 160);
                arc(ink, 1.82f, 1.2f, 0.4f, 0.3f, 0.16f, 10, 160);
                for (int i = 0; i < 2; i++) { glaze(WHITE, 0.85f); line(0, 1.05f + 0.35f * i, -2.6f, 0.75f + 0.8f * i, 0.1f); glaze(WHITE, 0.85f); line(2.2f, 1.05f + 0.35f * i, 4.2f, 0.65f + 0.8f * i, 0.1f); }
            }
        }

        // visors

        private static void visor(Look k, int kind, boolean hood, float time) {
            int m = k.style == SOLDIER ? k.metal : k.age < 7 ? 0xB88C48 : mix(k.top, 0x3A3C50, 0.35f), glass = 0x0E0B18;
            boolean flat = kind <= CASE;
            float loose = kind == BOX ? 1 : kind == CASE ? 0.65f : kind == SCREEN ? 0.35f : 0; // the older, the further off the face
            float in = kind == BOX ? 0.83f : kind == CASE ? 0.88f : 1;
            if (hood) {
                blob(k.belly, -2.98f, -0.3f, -2, -2.2f, -0.7f, -2.84f, 0, -2.3f, 0.2f, 2, -0.9f, 2.62f, -2.6f, 1.4f); // light along its edge
                blob(shade(m), -2.85f, -0.3f, -1.85f, -2.1f, -0.2f, -2.95f, 1.8f, -2.7f, 2.7f, -0.8f, 2.6f, 1.1f, 1.4f, 2.6f, -0.9f, 2.6f, -2.6f, 1.2f);
                blob(m, -2.8f, -0.3f, -1.8f, -2, -0.2f, -2.85f, 1, -2.6f, 0.6f, 2.2f, -0.9f, 2.45f, -2.5f, 1.1f);
            } else if (!plain) { // straps
                int strap = flat ? shade(k.leather) : shade(m);
                line(strap, -2.75f, -0.7f, -1.2f, -0.95f, 0.5f);
                line(strap, -2.65f, 0.95f, -1.2f, 0.9f, 0.45f);
            }
            if (flat) {
                shell(shade(shade(m)), loose, 1, kind == BOX ? -0.6f : -0.35f, true); // its thick side
                facets(m, loose, in);
                shell(shade(shade(shade(m))), loose, in + 0.015f, 0, true);
                shell(glass, loose, in - 0.03f, 0, true);
            } else {
                shell(shade(m), loose, 1.06f, -0.42f, false); // the band it sits in
                shell(m, loose, 1.05f, -0.2f, false);
                shell(shade(shade(m)), loose, 1.03f, 0, false);
                shell(glass, loose, 0.99f, 0, false);
            }
            mood(k, flat, 0.62f, 0, flat ? 0.98f : 1, time);
            if (!plain) { // what the glass mirrors: the sky along its ridge, a paler side below the crease, a streak on the brow
                float z = (flat ? in - 0.03f : 0.97f) * (1 + 0.04f * loose);
                glaze(0x8C94D8, 0.34f);
                pane(flat, z, 0.5f, -2.42f, 1.2f, -2.2f, 1.95f, -1.7f, 2.75f, -0.7f, 3.3f, 0.35f, 3.3f, 0.75f, 2.95f, 0.72f, 2.35f, -0.5f, 1.5f, -1.6f);
                glaze(0xB4A8C8, 0.1f);
                pane(flat, z, -1.95f, 0.1f, 0.6f, 0.75f, 2.7f, 0.98f, 3.3f, 0.85f, 3.25f, 1.5f, 2.75f, 2.12f, 1.4f, 2.2f, -0.3f, 1.98f, -1.6f, 1.45f);
                glaze(WHITE, 0.4f);
                pane(flat, z, -1.55f, -0.95f, -1.15f, -1.75f, -0.5f, -2.2f, -0.2f, -2.18f, -0.8f, -1.65f, -1.32f, -0.85f);
            }
            if (fine && kind == BOX) for (int i = 0; i < SHELL.length; i += 2) disc(bright(m), edge(i, loose, 0.92f), edge(i + 1, loose, 0.92f), 0.16f); // rivets
            if (!plain) { // the round light on its cheek
                int ring = hood ? k.skin : m;
                float x = flat ? -2.05f : -1.95f, y = 1;
                oval(shade(shade(ring)), x + 0.1f, y + 0.05f, 0.98f, 1.2f);
                oval(ring, x, y, 0.92f, 1.13f);
                if (flat) { oval(shade(ring), x, y, 0.62f, 0.78f); if (fine) disc(bright(ring), x, y, 0.18f); }
                else {
                    boolean on = k.talks || k.face >= 0 && k.face != OFF;
                    float night = dark;
                    if (on) { glow(k.accent, x, y, 1.9f, 0.3f); dark = 0; }
                    oval(on ? k.accent : mix(k.accent, 0x2A2838, 0.55f), x, y, 0.66f, 0.84f);
                    oval(on ? mix(k.accent, WHITE, 0.55f) : mix(k.accent, 0x2A2838, 0.35f), x - 0.08f, y - 0.1f, 0.4f, 0.54f);
                    dark = night;
                }
            }
        }

        /** a visor's outline: one sweep from the brow down to the tip of the nose, a blunt front, a flat underside, back to the near cheek */
        private static final float[] SHELL = {-0.8f, -2.5f, 0.75f, -2.65f, 2, -1.9f, 2.95f, -0.75f, 3.6f, 0.45f, 3.6f, 1.55f, 2.95f, 2.35f, 1.4f, 2.45f, -0.3f, 2.2f, -1.85f, 1.65f, -2.35f, 0, -1.8f, -1.65f};
        /** the first ones: roomier, in flat panes */
        private static final float[] FIRST = {-0.45f, -2.95f, 1.15f, -2.95f, 2.35f, -1.95f, 3.2f, -0.7f, 3.9f, 0.4f, 3.9f, 1.75f, 3.15f, 2.7f, 1.4f, 2.7f, -0.4f, 2.65f, -2.05f, 1.6f, -2.35f, -0.6f, -1.5f, -2.1f};

        private static float edge(int i, float loose, float size) {
            float mid = i % 2 == 0 ? 0.65f : 0;
            return mid + (SHELL[i] + (FIRST[i] - SHELL[i]) * loose - mid) * size;
        }

        private static void shell(int rgb, float loose, float size, float dx, boolean flat) {
            float[] all = new float[SHELL.length];
            for (int i = 0; i < all.length; i++) all[i] = edge(i, loose, size) + (i % 2 == 0 ? dx : 0);
            if (flat) poly(rgb, all);
            else blob(rgb, all);
        }

        /** the flat plates of its frame, each catching the light its own way */
        private static void facets(int rgb, float loose, float in) {
            shell(rgb, loose, 1, 0, true);
            if (plain) return;
            int up = bright(rgb), low = shade(rgb), n = SHELL.length;
            int[] tone = {up, mix(rgb, up, 0.4f), low, mix(rgb, low, 0.4f), low, shade(low), shade(low), low, mix(rgb, low, 0.5f), rgb, mix(rgb, up, 0.3f), mix(rgb, up, 0.7f)};
            for (int i = 0; i < n; i += 2) {
                int j = (i + 2) % n;
                poly(tone[i / 2], edge(i, loose, 1), edge(i + 1, loose, 1), edge(j, loose, 1), edge(j + 1, loose, 1), edge(j, loose, in), edge(j + 1, loose, in), edge(i, loose, in), edge(i + 1, loose, in));
            }
        }

        /** a reflection in the glass, in the paint already set */
        private static void pane(boolean flat, float size, float... to) {
            for (int i = 0; i < to.length; i++) { float mid = i % 2 == 0 ? 0.65f : 0; to[i] = mid + (to[i] - mid) * size; }
            if (!flat) { curve(to); return; }
            path.reset();
            path.moveTo(to[0], to[1]);
            for (int i = 2; i < to.length; i += 2) path.lineTo(to[i], to[i + 1]);
            path.close();
            c.drawPath(path, p);
        }

        /** the cat's face a visor shows while its wearer talks to someone; dark at any other time, unless it is told a mood */
        private static void mood(Look k, boolean lamps, float x, float y, float s, float time) {
            if (k.face < 0 && !k.talks || k.face == OFF) return;
            float turn = time / 4.488f + k.beat, part = turn - (float) Math.floor(turn);
            int m = k.face, rgb = k.glow;
            if (m < 0) {
                int n = (int) Math.floor(turn) * 7 + (int) (k.beat * 100);
                m = new int[]{0, 1, 0, 2, 8, 0, 3, 1, 9, 1, 0, 6, 1, 5, 4, 0}[(n * 5 & 0x7FFFFFFF) % 16];
            }
            boolean open = k.talks && Math.sin(time * 8.4f + k.beat) > 0; // its mouth moves as it speaks
            float night = dark;
            dark = 0;
            glow(rgb, x, y, 2.2f * s, 0.13f + 0.2f * night);
            if (plain) {
                disc(rgb, x - 1.05f * s, y - 0.45f, 0.52f * s);
                disc(rgb, x + 1.05f * s, y - 0.45f, 0.44f * s);
            } else if (k.face < 0 && part < 0.025f) line(rgb, x - 1.3f * s, y, x + 1.3f * s, y, 0.22f); // it changes
            else if (lamps) {
                float d = 0.385f * s;
                String[] rows = LAMPS[k.talks && m == 0 && open ? 11 : k.talks && m == 1 && !open ? 12 : m];
                for (int r = 0; r < 6; r++) for (int i = 0; i < 9; i++) if (rows[r].charAt(i) == '#') {
                    float lx = x + (i - 4.6f + (r < 3 ? 0 : 2)) * d, ly = y + (r - 3.2f + (r < 3 ? 0 : 1.4f)) * d * 1.05f; // the muzzle is further forward
                    box(rgb, lx, ly, lx + d * (fine ? 0.86f : 1), ly + d * (fine ? 0.9f : 1.05f));
                }
            } else {
                c.save();
                c.translate(x + 0.02f, y - 0.1f);
                c.scale(s, s);
                drawn(m, rgb, open);
                c.restore();
            }
            dark = night;
        }

        /** a cat's eye: pointed at its outer corner, with a slit of dark glass. lid cuts it off along a slope */
        private static void look(int rgb, float x, float y, float w, float h, float out, float slit) {
            blob(rgb, x - out * w, y + h * 0.12f, x - out * w * 0.45f, y - h * 0.82f, x + out * w * 0.5f, y - h * 0.92f, x + out * w * 1.12f, y - h * 0.42f, x + out * w * 0.66f, y + h * 0.7f, x - out * w * 0.35f, y + h * 0.82f);
            oval(mix(rgb, WHITE, 0.45f), x, y + h * 0.42f, w * 0.42f, h * 0.2f);
            oval(0x0E0B18, x, y - h * 0.04f, slit, h * 0.7f);
        }

        /** the same eye narrowed: its lid falls towards the nose in anger, away from it in sorrow */
        private static void slant(int rgb, float x, float y, float w, float h, float out, boolean angry) {
            if (angry) blob(rgb, x + out * w * 1.12f, y - h * 0.72f, x + out * w * 0.8f, y + h * 0.5f, x, y + h * 0.84f, x - out * w * 0.8f, y + h * 0.5f, x - out * w * 0.85f, y + h * 0.12f);
            else blob(rgb, x + out * w * 1.08f, y + h * 0.3f, x + out * w * 0.55f, y + h * 0.8f, x - out * w * 0.4f, y + h * 0.82f, x - out * w * 0.88f, y + h * 0.1f, x - out * w * 0.66f, y - h * 0.62f);
            oval(0x0E0B18, x, y + h * 0.28f, angry ? 0.09f : 0.17f, h * 0.38f);
        }

        /** one eye of the face, round (0, 0): out is -1 for the near one, 1 for the far one */
        private static void eye(int m, int rgb, int out) {
            boolean near = out < 0;
            float w = 0.24f;
            switch (m) {
                case 1 -> arc(rgb, 0, 0.2f, 0.52f, 0.62f, w, 195, 150);
                case 2, 8 -> { if (near) look(rgb, 0, 0, 0.6f, 0.66f, out, m == 2 ? 0.13f : 0.24f); else arc(rgb, 0, 0.2f, 0.5f, 0.56f, w, 195, 150); }
                case 3 -> look(rgb, 0, -0.08f, 0.64f, 0.82f, out, 0.3f);
                case 4, 5 -> slant(rgb, 0, 0, 0.6f, 0.66f, out, m == 4);
                case 6 -> { disc(rgb, -0.26f, -0.16f, 0.32f); disc(rgb, 0.26f, -0.16f, 0.32f); poly(rgb, -0.56f, -0.04f, 0.56f, -0.04f, 0, 0.64f); }
                case 7 -> arc(rgb, 0, -0.05f, 0.5f, 0.34f, w, 15, 150);
                case 9 -> { look(rgb, 0, near ? 0.05f : -0.1f, 0.6f, near ? 0.56f : 0.8f, out, 0.23f); arc(rgb, 0, near ? -0.5f : -0.92f, 0.5f, 0.3f, 0.14f, 200, 130); }
                case 10 -> look(rgb, 0, 0, 0.66f, 0.76f, out, 0.08f);
                default -> look(rgb, 0, 0, 0.6f, 0.66f, out, 0.14f);
            }
        }

        /** the face, bent round the glass: the near eye wide, the far one narrow, nose and mouth out on the muzzle */
        private static void drawn(int m, int rgb, boolean open) {
            for (int i = 0; i < 2; i++) {
                c.save();
                c.translate(i == 0 ? -0.95f : 1.22f, i == 0 ? -0.5f : -0.52f);
                c.scale(i == 0 ? 1.2f : 0.76f, i == 0 ? 1.08f : 1);
                eye(m, rgb, i == 0 ? -1 : 1);
                c.restore();
            }
            if (m == 7) for (int i = 0; i < 2; i++) { float x = 0.1f + 0.48f * i, q = -1.25f - 0.4f * i, z = 0.15f + 0.05f * i; line(rgb, x - z, q - z, x + z, q - z, 0.11f); line(rgb, x + z, q - z, x - z, q + z, 0.11f); line(rgb, x - z, q + z, x + z, q + z, 0.11f); }
            c.save();
            c.translate(1.72f, 0.2f);
            c.scale(0.92f, 1);
            muzzle(m, rgb, open);
            c.restore();
            if (px > 600) { // up close it is made of small lamps
                lamps(-1.75f, -1.2f, -0.2f, 0.25f);
                lamps(0.68f, -1.2f, 1.75f, 0.22f);
                lamps(-0.95f, 0.42f, 2.7f, 1.95f);
            }
        }

        /** the dark lines between a screen's lamps */
        private static void lamps(float l, float t, float r, float b) {
            float d = 0.17f;
            for (float x = (float) Math.ceil(l / d) * d; x < r; x += d) { glaze(0x0E0B18, 0.55f); c.drawRect(x, t, x + 0.04f, b, p); }
            for (float y = (float) Math.ceil(t / d) * d; y < b; y += d) { glaze(0x0E0B18, 0.55f); c.drawRect(l, y, r, y + 0.04f, p); }
        }

        /** nose and mouth at the tip; the mouth runs back along the side, as far as the cheek */
        private static void muzzle(int m, int rgb, boolean open) {
            float t = 0.23f, my = 1.04f;
            poly(rgb, -0.32f, 0.36f, 0.3f, 0.36f, 0, 0.72f);
            line(rgb, 0, 0.66f, 0, my, t * 0.85f);
            if (m == 5) { arc(rgb, 0, my + 0.4f, 0.48f, 0.36f, t, 205, 130); back(rgb, t, -0.44f, my + 0.27f, -1.1f, my + 0.12f, -2.1f, my + 0.5f); }
            else if (m == 3) oval(rgb, 0, my + 0.34f, 0.3f, 0.36f);
            else if (m == 4 || m == 10) {
                arc(rgb, 0, my + 0.4f, 0.56f, 0.36f, t, 190, 160);
                poly(rgb, -0.42f, my + 0.22f, -0.2f, my + 0.12f, -0.28f, my + 0.56f);
                poly(rgb, 0.42f, my + 0.22f, 0.2f, my + 0.12f, 0.28f, my + 0.56f);
                back(rgb, t, -0.55f, my + 0.36f, -0.95f, my + 0.02f, -1.45f, my + 0.4f, -2.5f, my - 0.1f);
            } else {
                arc(rgb, -0.34f, my, 0.34f, 0.36f, t, 0, 165);
                arc(rgb, 0.3f, my, 0.3f, 0.34f, t, 15, 165);
                if (m == 8) blob(rgb, -0.2f, my + 0.26f, 0.2f, my + 0.26f, 0.22f, my + 0.6f, 0, my + 0.74f, -0.22f, my + 0.6f);
                else if (open) oval(rgb, 0, my + 0.46f, 0.26f, 0.24f);
                float up = m == 1 || m == 8 || m == 6 ? 0.24f : m == 7 ? -0.2f : 0;
                back(rgb, t, -0.68f, my + 0.04f, -1.12f, my + 0.42f, -1.85f, my + 0.26f, -2.75f, my - 0.18f - up);
            }
            float lift = m == 1 || m == 8 ? -0.08f : m == 5 ? 0.12f : 0;
            for (int i = 0; i < 2; i++) { // whiskers
                line(rgb, -0.8f, 0.42f + 0.25f * i, -1.65f, 0.08f + 0.37f * i + lift, 0.14f);
                line(rgb, 0.66f, 0.56f + 0.26f * i, 1.02f, 0.48f + 0.32f * i + lift, 0.12f);
            }
        }

        private static void back(int rgb, float t, float... to) {
            for (int i = 0; i + 3 < to.length; i += 2) line(rgb, to[i], to[i + 1], to[i + 2], to[i + 3], t);
        }
    }
}
