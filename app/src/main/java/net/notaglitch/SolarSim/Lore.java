package net.notaglitch.SolarSim;

import java.util.ArrayList;
import java.util.Random;

/* JADX INFO: loaded from: /tmp/claude-0/s/898699046461/scratchpad/tools/jadxproj/../../apk/x/classes.dex */
final class Lore {
    private static final String[] BH_DETAIL;
    private static final String[] BH_OPEN;
    private static final P[] BH_POOL;
    private static final int DARK = -5213953;
    private static final String[] DEBRIS_DETAIL;
    private static final String[] DEBRIS_OPEN;
    private static final P[] DEBRIS_POOL;
    private static final int ENERGY = -3936;
    private static final int GAS = -9824;
    private static final int GEM = -1536769;
    private static final int GOLD = -11446;
    private static final int HOT = -30134;
    private static final int ICE = -4198401;
    private static final int K_NS = 15;
    private static final int K_MAG = 16;
    private static final int K_STAR_BLUE = 13;
    private static final int K_STAR_MAIN = 12;
    private static final int K_STAR_RED = 11;
    private static final int K_WD = 14;
    private static final int LIFE = -8585296;
    private static final String[] LIFE_KINDS;
    private static final int METAL = -4668208;
    private static final int ROCK = -5728120;
    private static final String[] SMBH_DETAIL;
    private static final String[] SMBH_OPEN;
    private static final int TOXIC = -3612582;
    private static final int WATER = -10832641;
    private static final P[][] POOLS = new P[17][];
    private static final String[][] OPEN = new String[17][];
    private static final String[][] DETAIL = new String[17][];

    Lore() {
    }

    static final class Res {
        final float amount;
        final int color;
        final String name;
        /** a set text in place of the level word (real amounts: share and tonnes) */
        String label;

        Res(String str, int i, float f) {
            this.name = str;
            this.color = i;
            this.amount = f;
        }

        String level() {
            if (this.label != null) return this.label;
            if (this.amount >= 0.8f) {
                return "Rich";
            }
            if (this.amount >= 0.55f) {
                return "Abundant";
            }
            return this.amount >= 0.3f ? "Moderate" : "Trace";
        }
    }

    static final class Info {
        String desc;
        String key;
        final ArrayList<Res> res = new ArrayList<>();

        Info() {
        }
    }

    private static final class P {
        final int c;
        final String n;
        final double w;

        P(String str, int i, double d) {
            this.n = str;
            this.c = i;
            this.w = d;
        }
    }

    private static P p(String str, int i, double d) {
        return new P(str, i, d);
    }

    static {
        POOLS[0] = new P[]{p("Iron", METAL, 10.0d), p("Silicates", ROCK, 10.0d), p("Nickel", METAL, 7.0d), p("Titanium", METAL, 7.0d), p("Magnesium", METAL, 5.0d), p("Platinum", GOLD, 1.2d), p("Iridium", GEM, 0.8d)};
        OPEN[0] = new String[]{"A cratered, airless ball of rock and metal.", "A barren world of grey plains and ancient impact basins.", "A rugged world of dust-choked canyons and long-dead volcanoes.", "A small, dense world wrapped in a whisper-thin atmosphere."};
        DETAIL[0] = new String[]{"Its iron core still holds a faint magnetic field.", "Temperatures swing by hundreds of degrees between day and night.", "Meteor showers rain onto its surface almost every orbit.", "Deep fault lines suggest it was once torn by a giant impact.", "Its regolith hides veins of metal just below the surface."};
        POOLS[1] = new P[]{p("Silica sand", -1521520, 10.0d), p("Iron oxide", HOT, 8.0d), p("Lithium salts", ICE, 5.0d), p("Phosphates", ROCK, 6.0d), p("Rare earths", GEM, 2.5d), p("Sunstone", GOLD, 0.9d)};
        OPEN[1] = new String[]{"An endless sea of rust-coloured dunes under a dusty sky.", "A sun-baked world of salt flats, mesas and dry riverbeds.", "A windswept desert planet whose storms can bury mountains.", "A parched world where the last oceans dried up long ago."};
        DETAIL[1] = new String[]{"Dust storms sometimes wrap the entire planet for months.", "Ancient shorelines hint that water once flowed here.", "Glassy craters mark where lightning struck the sand.", "Ice may still hide in the shadows of its polar craters.", "Its thin air glows pink at dusk."};
        POOLS[2] = new P[]{p("Water", WATER, 10.0d), p("Sea salts", ICE, 8.0d), p("Deuterium", WATER, 5.0d), p("Manganese nodules", METAL, 4.0d), p("Methane clathrates", GAS, 3.0d), p("Abyssal pearls", GEM, 0.8d)};
        OPEN[2] = new String[]{"A world drowned beneath a single global ocean.", "Deep blue seas hundreds of kilometres deep, broken only by scattered islands.", "A storm-lashed water world of endless waves.", "A warm, misty ocean planet under thick white clouds."};
        DETAIL[2] = new String[]{"Hurricanes the size of continents circle its equator.", "Under the crushing depths, the water turns to exotic high-pressure ice.", "Hydrothermal vents boil on its sea floor.", "Its tides are raised by every passing moon.", "A few volcanic islands poke above the waves."};
        POOLS[3] = new P[]{p("Fresh water", WATER, 10.0d), p("Fertile soil", -6504352, 9.0d), p("Iron", METAL, 7.0d), p("Copper", -2060198, 5.0d), p("Fossil fuels", -7701910, 4.0d), p("Gold", GOLD, 1.2d)};
        OPEN[3] = new String[]{"An Earth-like world of continents, oceans and white clouds.", "A temperate planet of green plains, mountain ranges and shallow seas.", "A mild world with seasons, rivers and polar ice caps.", "A blue-and-green world with a breathable-looking atmosphere."};
        DETAIL[3] = new String[]{"Its plate tectonics keep the climate stable.", "Rain falls on its highlands and runs to the sea in great rivers.", "Aurora dance over its poles every night.", "It sits comfortably within its star's habitable zone.", "Its continents are slowly drifting apart."};
        POOLS[10] = new P[]{p("Biomass", LIFE, 10.0d), p("Fresh water", WATER, 9.0d), p("Exotic flora", -10821472, 7.0d), p("Rare enzymes", -24368, 4.0d), p("Medicinal spores", -3104513, 3.0d), p("Living crystal", GEM, 0.8d)};
        OPEN[10] = new String[]{"A living world, teeming with life from pole to pole.", "A lush planet whose surface is carpeted in alien vegetation.", "A vibrant world where life has reshaped land, sea and sky.", "A wet, warm planet bursting with strange ecosystems."};
        DETAIL[10] = new String[]{"At night, whole forests glow with bioluminescence.", "Its oxygen-rich air was made by billions of years of photosynthesis.", "Migrating herds cross its plains in their millions.", "Its oceans are thick with drifting plankton blooms.", "No sign of intelligent life yet, but evolution is busy here."};
        POOLS[4] = new P[]{p("Water ice", ICE, 10.0d), p("Nitrogen ice", -2561793, 7.0d), p("Ammonia", GAS, 6.0d), p("Methane ice", -5711640, 5.0d), p("Subsurface ocean", WATER, 2.5d), p("Cryo-crystals", GEM, 0.9d)};
        OPEN[4] = new String[]{"A frozen world locked under kilometres of ice.", "A pale, glittering snowball criss-crossed by cracks.", "A dark, frigid world far from its star's warmth.", "A world of ice cliffs, frost plains and frozen lakes."};
        DETAIL[4] = new String[]{"Geysers of water vapour erupt through cracks in its crust.", "A liquid ocean may hide beneath the ice shell.", "Its surface is so cold that air freezes onto the ground.", "Nitrogen glaciers slowly creep across its plains.", "Its ice is streaked with reddish organic compounds."};
        POOLS[5] = new P[]{p("Sulfur", -991136, 10.0d), p("Obsidian", -9807238, 8.0d), p("Molten metals", HOT, 7.0d), p("Thorium", -7274608, 3.0d), p("Basalt", ROCK, 6.0d), p("Diamonds", GEM, 1.0d)};
        OPEN[5] = new String[]{"A hellish world of lava seas and erupting volcanoes.", "A glowing, half-molten planet cracked by rivers of magma.", "A scorched world where rock flows like water.", "A tortured world squeezed by tides until its crust splits open."};
        DETAIL[5] = new String[]{"Its night side glows red with cooling lava.", "Volcanic plumes shoot hundreds of kilometres into space.", "It rains molten glass on its hottest days.", "Tidal heating keeps its interior boiling.", "Its crust is constantly being recycled into the mantle."};
        POOLS[6] = new P[]{p("Sulfuric acid", TOXIC, 10.0d), p("Carbon dioxide", -2568016, 8.0d), p("Chlorine", -4657040, 5.0d), p("Fluorite", -6643457, 4.0d), p("Exotic polymers", -24352, 2.0d), p("Xenon", ENERGY, 1.0d)};
        OPEN[6] = new String[]{"A world smothered in yellow clouds of acid.", "A runaway greenhouse planet, hot enough to melt lead.", "A poisonous world of corrosive rain and choking haze.", "A sickly green world wrapped in a crushing atmosphere."};
        DETAIL[6] = new String[]{"Its surface pressure would crush a submarine.", "Lightning flickers constantly inside its clouds.", "Its acid rain evaporates before it reaches the ground.", "Strange chemistry in its clouds hints at something unusual.", "Its clouds race around the planet faster than it spins."};
        POOLS[7] = new P[]{p("Hydrogen", GAS, 10.0d), p("Helium", -3880, 9.0d), p("Ammonia", -1517392, 6.0d), p("Helium-3", ENERGY, 2.5d), p("Metallic hydrogen", METAL, 1.2d), p("Organic haze", -2056096, 4.0d)};
        OPEN[7] = new String[]{"A colossal gas giant banded with storms and jet streams.", "A swirling giant of hydrogen and helium, with no solid surface.", "A huge, striped world whose storms could swallow planets.", "A massive gas giant that rules its corner of the system."};
        DETAIL[7] = new String[]{"A great storm has raged in its southern hemisphere for centuries.", "Deep inside, hydrogen is squeezed into a liquid metal.", "Its gravity shepherds comets and asteroids.", "Its powerful magnetic field traps belts of radiation.", "Its upper clouds hide a fortune in helium-3."};
        POOLS[8] = new P[]{p("Methane", -8728344, 10.0d), p("Water", WATER, 8.0d), p("Ammonia", GAS, 7.0d), p("Deuterium", ICE, 4.0d), p("Diamond rain", GEM, 1.2d), p("Hydrogen", -5952, 6.0d)};
        OPEN[8] = new String[]{"A cold blue giant of water, ammonia and methane.", "A serene-looking ice giant hiding the fastest winds in the system.", "A pale cyan giant tilted on its side.", "A deep blue world of supercold clouds and slushy oceans."};
        DETAIL[8] = new String[]{"Deep inside, the pressure may turn carbon into raining diamonds.", "Supersonic winds race through its upper atmosphere.", "Its methane clouds give it its striking colour.", "Its lopsided magnetic field wobbles as it spins.", "A dark storm drifts across its southern hemisphere."};
        POOLS[9] = new P[]{p("Water ice", ICE, 10.0d), p("Dust", ROCK, 8.0d), p("Carbon monoxide", -3088129, 5.0d), p("Organics", -2056096, 4.0d), p("Amino acids", LIFE, 1.0d)};
        OPEN[9] = new String[]{"A dirty snowball from the system's frozen outskirts.", "A small icy wanderer on a long, looping orbit.", "A primordial chunk of ice and dust, older than the planets."};
        DETAIL[9] = new String[]{"Near a star it grows a glowing tail millions of kilometres long.", "It carries water and organics that could seed young worlds.", "Each pass near its star boils away a little more of it."};
        POOLS[K_STAR_RED] = new P[]{p("Hydrogen", -25990, 10.0d), p("Helium", -8000, 8.0d), p("Flare energy", HOT, 4.0d), p("Lithium", ICE, 2.0d)};
        OPEN[K_STAR_RED] = new String[]{"A small, cool red dwarf - the most common kind of star.", "A dim red dwarf that will outlive every other star in the galaxy.", "A faint ember of a star, barely a tenth of the Sun's mass."};
        DETAIL[K_STAR_RED] = new String[]{"It burns its fuel so slowly it could shine for trillions of years.", "It sometimes erupts in violent flares.", "Its habitable zone is close in, so planets there are often tidally locked."};
        POOLS[K_STAR_MAIN] = new P[]{p("Hydrogen", GAS, 10.0d), p("Helium", -3880, 9.0d), p("Solar energy", ENERGY, 8.0d), p("Carbon", -7697782, 3.0d), p("Oxygen", WATER, 3.0d)};
        OPEN[K_STAR_MAIN] = new String[]{"A steady, middle-aged star fusing hydrogen in its core.", "A bright main-sequence star, the heart of its system.", "A warm, stable star with a generous habitable zone."};
        DETAIL[K_STAR_MAIN] = new String[]{"Dark sunspots drift slowly across its face.", "It will swell into a red giant in a few billion years.", "Its light takes minutes to reach its planets.", "Its solar wind blows a bubble around the whole system."};
        POOLS[K_STAR_BLUE] = new P[]{p("Hydrogen", -4928257, 10.0d), p("Helium", -2037505, 9.0d), p("Ultraviolet energy", -3628801, 7.0d), p("Oxygen", WATER, 4.0d), p("Neon", -34150, 3.0d), p("Silicon", ROCK, 2.0d)};
        OPEN[K_STAR_BLUE] = new String[]{"A brilliant blue giant, tens of thousands of times brighter than the Sun.", "A huge, scorching blue star that lives fast and will die young.", "A massive blue giant blasting its system with ultraviolet light."};
        DETAIL[K_STAR_BLUE] = new String[]{"It will end its life in a supernova within a few million years.", "Its fierce wind strips the atmospheres off nearby planets.", "It forges heavy elements that will one day seed new worlds."};
        POOLS[K_WD] = new P[]{p("Carbon", -6645094, 10.0d), p("Oxygen", WATER, 8.0d), p("Degenerate matter", -1511169, 6.0d), p("Crystal core", GEM, 1.5d)};
        OPEN[K_WD] = new String[]{"A white dwarf: the cooling core of a dead star, squeezed to the size of a planet.", "A dense stellar remnant, a teaspoon of which would weigh tonnes."};
        DETAIL[K_WD] = new String[]{"Its core may be slowly crystallising into a giant diamond.", "If it gains too much mass it will explode as a type Ia supernova.", "It no longer fuses anything; it is just slowly cooling down."};
        POOLS[K_NS] = new P[]{p("Neutronium", -6231809, 10.0d), p("Heavy elements", GOLD, 5.0d), p("Radio pulses", ENERGY, 7.0d), p("r-process gold", GOLD, 1.5d)};
        OPEN[K_NS] = new String[]{"A pulsar: a city-sized neutron star spinning many times a second.", "A neutron star, the crushed core left behind by a supernova."};
        DETAIL[K_NS] = new String[]{"Its beams sweep across space like a lighthouse.", "Its magnetic field is a trillion times stronger than Earth's.", "A sugar-cube of its matter would weigh as much as a mountain."};
        POOLS[K_MAG] = new P[]{p("Neutronium", 0xFFC69CFF, 10.0d), p("Magnetic flux", ENERGY, 8.0d), p("Gamma flashes", HOT, 4.0d), p("Heavy elements", GOLD, 3.0d)};
        OPEN[K_MAG] = new String[]{"A magnetar: a neutron star with a magnetic field a thousand trillion times Earth's.", "A magnetar, the most magnetic object in the universe, crushed into a ball twenty kilometres wide."};
        DETAIL[K_MAG] = new String[]{"Inside its field every circuit burns out: no craft survives near it.", "Starquakes crack its crust and unleash gamma-ray flashes seen across the galaxy.", "Its field would wipe a credit card from halfway to the Moon, and tear atoms apart up close."};
        DEBRIS_POOL = new P[]{p("Iron", METAL, 10.0d), p("Silicates", ROCK, 9.0d), p("Nickel", METAL, 5.0d), p("Rare metals", GOLD, 1.5d)};
        DEBRIS_OPEN = new String[]{"A shattered fragment from a violent collision.", "A tumbling chunk of rock blasted loose from a larger world."};
        DEBRIS_DETAIL = new String[]{"Its fresh surfaces still glint with exposed metal.", "It may fall back onto its parent, or wander for ages."};
        BH_POOL = new P[]{p("Accretion plasma", HOT, 10.0d), p("Rotational energy", DARK, 7.0d), p("Hawking radiation", ENERGY, 0.6d)};
        BH_OPEN = new String[]{"A black hole: gravity so strong that not even light escapes.", "A collapsed star, now a pit in spacetime ringed by glowing gas."};
        BH_DETAIL = new String[]{"Anything that strays into its pull zone slowly spirals in.", "Light bends around it, warping the stars behind it.", "Time itself slows near its event horizon."};
        SMBH_OPEN = new String[]{"The supermassive black hole at the heart of the galaxy, as heavy as millions of suns.", "A colossal black hole that anchors the whole galaxy's spin."};
        SMBH_DETAIL = new String[]{"A handful of stars race around it at breathtaking speed.", "When it feeds, its jets can outshine every star in the galaxy.", "Every star in the galaxy ultimately circles this point."};
        LIFE_KINDS = new String[]{"towering fungal forests", "swimming filter-feeders the size of whales", "crystalline, slow-growing plants", "flocks of gliding, leaf-winged creatures", "colonies of glowing microbes", "six-legged grazers and their predators", "floating gas-bag organisms", "reefs built by shell-making polyps", "carnivorous vines", "burrowing, worm-like hives"};
    }

    /** the materials this kind of body is rolled with (by its seed): Materials turns them into real shares */
    static ArrayList<Res> rolled(Body body) {
        return build(body, "").res;
    }

    static Info of(Body body) {
        String str = body.typeName() + "/" + body.stype + "/" + body.rings;
        if ((body.lore instanceof Info) && str.equals(((Info) body.lore).key)) {
            return (Info) body.lore;
        }
        Info infoBuild = build(body, str);
        body.lore = infoBuild;
        return infoBuild;
    }

    private static Info build(Body body, String str) {
        String[] strArr;
        String[] strArr2;
        P[] pArr;
        char c;
        int i;
        Info info = new Info();
        info.key = str;
        Random random = new Random((body.seed * (-7046029254386353131L)) + 17);
        if (body.blackHole) {
            P[] pArr2 = BH_POOL;
            strArr = body.m >= 400000.0d ? SMBH_OPEN : BH_OPEN;
            strArr2 = body.m >= 400000.0d ? SMBH_DETAIL : BH_DETAIL;
            pArr = pArr2;
        } else if (body.star) {
            if (body.stype == 1) {
                c = 14;
            } else if (body.stype == 2) {
                c = (char) (body.magnetar ? K_MAG : K_NS);
            } else if (body.m < 3500.0d) {
                c = 11;
            } else {
                c = body.m >= 40000.0d ? '\r' : '\f';
            }
            pArr = POOLS[c];
            String[] strArr3 = OPEN[c];
            strArr2 = DETAIL[c];
            strArr = strArr3;
        } else if (!body.debris || body.ptype == 9) {
            P[] pArr3 = POOLS[body.ptype];
            strArr = OPEN[body.ptype];
            strArr2 = DETAIL[body.ptype];
            pArr = pArr3;
        } else {
            P[] pArr4 = DEBRIS_POOL;
            strArr = DEBRIS_OPEN;
            strArr2 = DEBRIS_DETAIL;
            pArr = pArr4;
        }
        StringBuilder sb = new StringBuilder(strArr[random.nextInt(strArr.length)]);
        sb.append(' ').append(strArr2[random.nextInt(strArr2.length)]);
        if (!body.star && body.magnetar) sb.append(' ').append(Magnetars.worldNote(body.ptype));
        if (!body.star && body.ptype == 10) {
            sb.append(" Its dominant life: ").append(LIFE_KINDS[random.nextInt(LIFE_KINDS.length)]).append('.');
        }
        if (body.moon && !body.star) {
            sb.append(" It is a moon, bound to a larger world.");
        }
        if (body.rings) {
            sb.append(" Bright rings of ice and rock circle it.");
        }
        info.desc = sb.toString();
        info.res.add(new Res(pArr[0].n, pArr[0].c, 0.55f + (random.nextFloat() * 0.45f)));
        int iMin = Math.min(pArr.length - 1, (random.nextInt(3) == 0 ? 1 : 0) + 2);
        boolean[] zArr = new boolean[pArr.length];
        zArr[0] = true;
        for (int i2 = 0; i2 < iMin; i2++) {
            double d = 0.0d;
            for (int i3 = 1; i3 < pArr.length; i3++) {
                if (!zArr[i3]) {
                    d += pArr[i3].w;
                }
            }
            double dNextDouble = d * random.nextDouble();
            int i4 = 1;
            while (true) {
                if (i4 >= pArr.length) {
                    i = -1;
                    break;
                }
                if (!zArr[i4]) {
                    dNextDouble -= pArr[i4].w;
                    if (dNextDouble <= 0.0d) {
                        i = i4;
                        break;
                    }
                }
                i4++;
            }
            if (i < 0) {
                break;
            }
            zArr[i] = true;
            double dNextFloat = random.nextFloat();
            // how much: common materials can be plentiful, scarce ones only a little; rare metals are rare to find, but a
            // find can be a rich one (B6: before this no world could be rich in them)
            double scale = Materials.keyOf(pArr[i].n) == Materials.K_RARE ? 1.0d : pArr[i].w >= 5.0d ? 1.0d : pArr[i].w >= 2.0d ? 0.75d : 0.5d;
            info.res.add(new Res(pArr[i].n, pArr[i].c, (float) Math.min(1.0d, (scale * dNextFloat) + 0.08d)));
        }
        return info;
    }
}
