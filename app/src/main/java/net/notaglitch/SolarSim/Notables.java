package net.notaglitch.SolarSim;

import java.util.ArrayList;
import java.util.Random;

/**
 * 300 hand-designed "notable" star systems, written in a small spec language and built into galaxies (generation 4+).
 * 33 of them hold something one of a kind: a unique world or moon (with a gameplay effect) or a space object.
 *
 * Spec tokens (space separated):
 *   S<kind>:<mass>              the star (kinds as Galaxy.K_*)
 *   B:<m1>:<m2>:<sep>           a close binary pair instead (planets circle both)
 *   C<mass>@<a>                 a companion star on a wide orbit (planets with h<i> circle it)
 *   P<f>:<mass>:<type>[:opt]*   a planet at f x the habitable zone (or at distance f around companion i with h<i>)
 *        opts: m<n> moons, r rings, g<KEY> unique world, q<KEY>/<type> a unique moon, n<Name> custom name, c<hex> colour
 *   X<kind>/...                 a space object: belt/f1/f2/n, comets/n/q/Q, ring/p<i>/n, troj/p<i>/n, swarm/p<i>/n,
 *                               dust/f1/f2/n, rogue/f/e/mass/type/Name, bigcomet/q/Q/Name
 * The builder spaces planets so neighbours stay apart (mutual Hill radii) and keeps moons deep inside each Hill sphere.
 */
final class Notables {
    private Notables() {
    }

    // ---- unique worlds: name, description of the effect, which existing effect it uses, colour ----
    static final String[][] UNIQUE = {
            {"IRON", "Iron-heart world", "Mines and settlers dig 60% more structurals", "OREVEIN", "FF8D9DB4"},
            {"OPAL", "Opal ocean", "Settled: +40% credits", "HARBOUR", "FF66E0D0"},
            {"EMBER", "Ember forge", "Mines here produce double", "NURSERY", "FFFF7A3C"},
            {"AMBER", "Amber-sky giant", "Gas harvesters here collect triple exotics", "GLASS", "FFE8A85A"},
            {"SAPPH", "Sapphire giant", "Gas harvesters here collect triple exotics", "GLASS", "FF4F7DFF"},
            {"TEMPLE", "Sky-temple moon", "First colony or mine: +500 science, +50 exotics, then +4 science/day", "RUINS", "FFD9C79A"},
            {"ORCH", "Orchard world", "Rich soil, settlers feed themselves", "GROVE", ""},
            {"ARCH", "Archipelago world", "Farms grow 40% more food", "TIDAL", ""},
            {"CRYS", "Crystal-spire world", "Mines produce credits · can't be settled", "DIAMOND", "FFC8F0FF"},
            {"DEPOT", "Frozen fuel world", "Double fuel from mines and settlers", "GLACIER", "FFBFE6FF"},
            {"PARA", "Paradise world", "+50% population cap, extra fertility", "EDEN", ""},
            {"LENS", "Lensed world", "Each settlement here: +30% research speed", "SAGE", ""},
            {"ANTI", "Antimatter vents", "Mines yield exotics without the tech · can't be settled", "STRANGE", "FFB46BFF"},
            {"SING", "Singing moon", "+3 science/day once settled", "STARGAZE", "FFE6F0FF"},
            {"PLAT", "Platinum moon", "Mines and settlers dig 60% more structurals", "OREVEIN", "FFE0E4EA"},
            {"WIND", "Trade-wind world", "Settled: +40% credits", "HARBOUR", ""},
            {"HIVE", "Hive world", "+40% population cap", "MEADOW", ""},
            {"TWIN", "Captured twin", "Settled: +30% credits, full population cap", "TWIN", ""},
            {"CLEAR", "Clear-sky world", "+3 science/day once settled", "STARGAZE", ""},
            {"ARK", "Derelict ark", "First colony or mine: +500 science, +50 exotics, then +4 science/day", "RUINS", "FFB0A890"},
            {"GLOW", "Glowing sea", "Farms grow 40% more food", "TIDAL", "FF3FD9B8"},
            {"HE3", "Helium-3 moon", "Double fuel from mines and settlers", "GLACIER", "FFDDEFFF"},
            {"VAULT", "Seed-vault world", "First colony or mine: +500 science, +50 exotics, then +4 science/day", "RUINS", ""},
            {"RAIN", "Iron-rain world", "Mines: +50% structurals, double volatiles", "SWARM", "FF9C7A5C"},
            // ---- second hundred ----
            {"MIRR", "Mirror world", "+3 science/day once settled", "STARGAZE", "FFDCE3EA"},
            {"CORAL", "Coral world", "Farms grow 40% more food", "TIDAL", "FFFF8F7A"},
            {"MAGMA", "Magma ocean", "Mines here produce double", "NURSERY", "FFFF5A1F"},
            {"SPORE", "Spore world", "+40% population cap", "MEADOW", "FFB6D66A"},
            {"OBSID", "Obsidian world", "Mines produce credits · can't be settled", "DIAMOND", "FF3A3346"},
            {"GEYSER", "Geyser moon", "Double fuel from mines and settlers", "GLACIER", "FFE8F6FF"},
            {"STORM", "Storm giant", "Gas harvesters here collect triple exotics", "GLASS", "FFB48CFF"},
            {"PEARL", "Pearl moon", "Settled: +40% credits", "HARBOUR", "FFF2ECE0"},
            {"CANYON", "Canyon world", "Mines and settlers dig 60% more structurals", "OREVEIN", "FFC9774A"},
            {"FOREST", "Ancient forest", "Rich soil, settlers feed themselves", "GROVE", "FF2F8F4E"},
            {"MONO", "Monolith moon", "First colony or mine: +500 science, +50 exotics, then +4 science/day", "RUINS", "FF26262E"},
            {"BEACON", "Beacon world", "First colony or mine: +500 science, +50 exotics, then +4 science/day", "RUINS", ""},
            {"DARK", "Dark-matter moon", "Mines yield exotics without the tech · can't be settled", "STRANGE", "FF4A3A7A"},
            {"SALT", "Salt-flat world", "Mines: +50% structurals, double volatiles", "SWARM", "FFF0EBDD"},
            {"TERRACE", "Terraced world", "+50% population cap, extra fertility", "EDEN", ""},
            {"AURORA", "Aurora world", "+3 science/day once settled", "STARGAZE", "FF8FFFD0"},
            {"CHRONO", "Chrono world", "Each settlement here: +30% research speed", "SAGE", "FFB0C4FF"},
            {"SILK", "Silk-cloud giant", "Gas harvesters here collect triple exotics", "GLASS", "FFF5D7E8"},
            {"BLOOM", "Bloom sea", "Farms grow 40% more food", "TIDAL", "FF4FE0A0"},
            {"IRONM", "Iron moon", "Mines and settlers dig 60% more structurals", "OREVEIN", "FF9AA3AE"},
            // ---- third hundred ----
            {"VOLC", "Volcano-chain world", "Mines here produce double", "NURSERY", "FFE0552A"},
            {"JADE", "Jade world", "Settled: +40% credits", "HARBOUR", "FF5FBF8A"},
            {"MIST", "Mist-forest world", "Rich soil, settlers feed themselves", "GROVE", "FF7FB89A"},
            {"ICEC", "Ice-cathedral moon", "+3 science/day once settled", "STARGAZE", "FFCFE8FF"},
            {"RUBY", "Ruby world", "Mines produce credits · can't be settled", "DIAMOND", "FFD0304A"},
            {"DUNE", "Spice-dune world", "Mines: +50% structurals, double volatiles", "SWARM", "FFE0B060"},
            {"KELP", "Kelp ocean", "Farms grow 40% more food", "TIDAL", "FF2F9F6A"},
            {"COPPER", "Copper world", "Mines and settlers dig 60% more structurals", "OREVEIN", "FFC87533"},
            {"NEXUS", "Signal-nexus moon", "First colony or mine: +500 science, +50 exotics, then +4 science/day", "RUINS", "FF8AA0C0"},
            {"HALO", "Haloed world", "Each settlement here: +30% research speed", "SAGE", "FFE8D8FF"},
            {"VOID", "Void-crystal moon", "Mines yield exotics without the tech · can't be settled", "STRANGE", "FF6A4AA8"},
            {"CREST", "Wave-crest giant", "Gas harvesters here collect triple exotics", "GLASS", "FF5FA8E8"},
            {"PRAIRIE", "Endless prairie", "+40% population cap", "MEADOW", "FFC8C070"},
            {"SPRING", "Hot-spring moon", "Double fuel from mines and settlers", "GLACIER", "FFB8E0F0"},
            {"VALE", "Hidden-vale world", "+50% population cap, extra fertility", "EDEN", ""},
            {"HULK", "Derelict hulk", "First colony or mine: +500 science, +50 exotics, then +4 science/day", "RUINS", "FF8E8A80"},
            {"STATION", "Abandoned station world", "+3 science/day once settled", "STARGAZE", "FFA0A8B8"},
            {"GATE", "Ringgate moon", "First colony or mine: +500 science, +50 exotics, then +4 science/day", "RUINS", "FF9A9AA8"},
    };

    // ---- the systems: name | description | spec ----
    static final String[] SYSTEMS = {
            // ===== 33 with something one of a kind =====
            "The Anvil|A dense orange dwarf whose second world is mostly iron, its crust split by old impacts|S1:7000 P0.6:2:5 P1.0:4:0:m1:gIRON P1.7:1.5:1 P3.2:30:7:m3",
            "Opaline|A calm sun with an ocean world that shimmers like opal. Merchants pay well for anything settled there|S2:17000 P0.5:1:5 P1.0:4:2:m1:gOPAL P1.8:2:1 P3.5:45:7:r:m3 P6:18:8:m2",
            "Forgefall|A hot young star with a lava world whose molten seams pour out metal|S2:24000 P0.45:3:5:gEMBER P0.9:2:6 P1.6:1:0 P3:40:7:m2",
            "Amberlight|A gas giant with an amber sky rich in rare isotopes|S2:15000 P0.7:1:1 P1.1:3:3:m1 P2.6:60:7:r:m3:gAMBER P5:16:8:m1",
            "Sapphire Deep|A deep-blue ice giant with exotic ices in its upper clouds|S1:6000 P0.8:1:0 P1.3:2:4 P2.8:22:8:m2:gSAPPH P5.5:14:8",
            "Temple Moon|A giant whose largest moon carries a vast terraced structure no one remembers building|S2:14000 P0.6:0.8:5 P1.05:3.5:3:m1 P3.2:50:7:m2:qTEMPLE/0 P6:20:8",
            "Orchard|A gentle star with a living world covered in fruiting forests|S2:16000 P0.6:1:1 P1.0:4.5:10:m1:gORCH P1.9:1.5:0 P4:35:7:m3",
            "Sunscatter|An orange dwarf with an ocean world of a million islands|S1:7500 P0.6:0.8:5 P1.0:4:2:m2:gARCH P2.2:2:4 P4:28:7:m2",
            "Glittercrown|A blue-white star with a world of towering quartz spires|S3:48000 P0.5:3:5 P0.9:4:0:gCRYS P1.4:2:1 P3:55:7:r:m3",
            "Rimefuel|A cold system whose outer ice world is soaked in fuel ices|S1:5500 P0.7:1:1 P1.05:3:3:m1 P2:3:4:gDEPOT:m1 P4:24:8:m2",
            "Elysium|A sun-like star with a world so fertile it is almost a garden|S2:18000 P0.55:1:5 P1.0:5:10:m1:gPARA P1.8:1:1 P3.6:40:7:m2 P7:15:8",
            "The Lens|A heavy white dwarf bends light around its only world. Time runs oddly here|S5:16000 P1.4:3:0:gLENS P3:12:8:m1",
            "Voidfire|A pulsar forge whose inner world vents exotic matter|S6:12000 P1.1:2:5:gANTI P2.2:1:0 P4:20:8:m2",
            "Chorus|A giant whose icy moon hums as it flexes in the tides; astronomers love listening|S1:6500 P0.9:1:1 P1.2:3:3:m1 P2.6:45:7:r:m1:qSING/4 P5:14:8",
            "Platina|A giant whose moon gleams with platinum ore|S2:13000 P0.6:1:6 P1.0:3:3:m1 P2.8:35:7:m1:qPLAT/0 P5:18:8:m1",
            "Tradewind|A busy-looking terran world swept by steady winds, perfect for ports|S2:15500 P0.5:1:5 P1.0:4:3:m1:gWIND P2:2:1 P3.8:30:7:m3",
            "The Hive|A living world where colonies of tiny creatures build cities taller than trees|S1:8000 P0.7:1:1 P1.0:4.5:10:m1:gHIVE P2.4:1.5:4 P4.5:30:7:m2",
            "Doublet|A world with a captured companion almost as big as itself|S2:16000 P0.6:1:1 P1.0:4:3:qTWIN/3 P2.2:1.5:0 P4:40:7:m2",
            "Highsky|A dry world with the clearest skies in the sector|S2:20000 P0.6:2:5 P1.1:3:1:gCLEAR P2:1:0 P4.2:38:7:r:m2",
            "Arkhaven|A dead world with an enormous derelict ship parked as its moon|S0:2600 P1.0:3:0:qARK/0 P1.6:1:4 P3.2:18:8:m1",
            "Lanternsea|An ocean world whose plankton glow at night|S1:7000 P0.6:0.8:5 P1.0:4:2:m1:gGLOW P2:3:4 P4:26:7:m2",
            "Helion|A giant ringed by moons, one of them rich in helium-3|S2:14500 P0.7:1:1 P1.0:3:3:m1 P2.6:55:7:r:m2:qHE3/4 P5.2:20:8",
            "Vaultstar|A quiet world hiding a vault of seeds from a lost people|S1:6800 P0.6:1:5 P1.0:3.5:3:gVAULT:m1 P2:2:4 P4:24:8:m2",
            "Rustrain|A toxic world where it rains iron, and the rain is worth mining|S2:17000 P0.5:3:6:gRAIN P1.0:3:3:m1 P2:1:1 P3.8:35:7:m2",
            "The Great Belt|A wide, rich asteroid belt circles this star between its rocky and giant worlds|S2:15000 P0.6:1:0 P1.0:3.5:3:m1 P3.6:50:7:m3 P6.5:18:8 Xbelt/1.7/2.6/90",
            "Cometfall|A storm of comets dives through this system every few years|S1:6000 P0.7:1:1 P1.0:3:3:m1 P2.5:30:7:m2 Xcomets/16/0.6/5.5",
            "Moonlet Crown|A giant wrapped in a ring of thousands of tiny moonlets|S2:16000 P0.6:1:5 P1.05:3:3:m1 P2.8:60:7:m1 P5.4:15:8 Xring/p2/40",
            "Trojan Gate|Two swarms of asteroids share a giant's orbit, leading and trailing it|S1:7200 P0.7:1:1 P1.0:3:3:m1 P2.5:50:7:m2 P5:16:8 Xtroj/p2/26",
            "Ashveil|A young star still wrapped in a warm disk of dust|S2:22000 P1.0:2.5:1 P2:30:7:m1 Xdust/0.25/0.6/80",
            "Shattered Reach|What is left of a planet torn apart long ago: a dense core and a field of fragments|S1:6500 P0.65:1:5 P1.0:3:3 P1.55:1.2:0:gIRON:nCore P3.6:30:7:m2 Xbelt/1.25/2.1/70",
            "The Lattice|A giant ringed by a lattice of ancient orbital panels, still catching sunlight|S2:18000 P0.6:1:1 P1.0:3.5:3:m1 P3:45:7:m1 P6:18:8 Xswarm/p2/30",
            "Wanderhome|A captured rogue world swings through this system on a long, looping orbit|S2:15000 P0.6:1:1 P1.0:3.5:3:m1 P2.4:30:7:m2 Xrogue/7/0.45/2/4/Wanderer",
            "Greatcomet|A single enormous comet returns here on a long ellipse, its tail visible across the system|S1:6800 P0.7:1:1 P1.05:3:3:m1 P2.6:28:7:m2 P5:12:8 Xbigcomet/0.5/6/Old Faithful",

            // ===== 67 distinctive layouts =====
            "Hotfoot|A giant planet hugs its star closer than most rocky worlds dare|S2:16000 P0.3:40:7 P1.0:3:3:m1 P2:1.5:1 P4:15:8",
            "Seven Sisters|Seven rocky worlds in a tight, orderly chain around a red dwarf|S0:2400 P1.0:1:5 P1.2:1.2:1 P1.45:1.5:3 P1.75:1.3:2 P2.1:1:4 P2.5:0.8:4 P3:0.7:4",
            "Twin Giants|Two gas giants of almost equal size share this system|S2:18000 P0.6:1:1 P1.0:3:3:m1 P2.6:55:7:m3 P4.8:50:7:r:m2",
            "Iceborn|A cold star whose planets are all frozen|S0:1900 P1.2:1:4 P1.8:2:4:m1 P2.8:12:8:m2 P4.5:10:8",
            "Dust Bowl|A system of dry desert worlds|S1:7800 P0.6:1:1 P1.0:2:1:m1 P1.5:1.5:1 P2.4:1:1 P5:20:8",
            "Lonely Giant|A single gas giant and its moons are all that orbit this star|S1:6000 P2:45:7:m4",
            "Super Trio|Three super-earths, each heavier than any rocky world nearby|S2:15000 P0.7:6:0 P1.0:6:3:m1 P1.5:6:4",
            "Wide Pair|A sun-like star with a distant orange companion that has worlds of its own|S2:15000 C6000@1500 P0.6:1:1 P1.0:3:3:m1 P2:20:8 P32:1.5:1:h0 P50:2:4:h0",
            "Close Binary|Two stars orbit each other closely while their planets circle both|B:9000:6000:60 P1.1:2:1 P1.7:3:3:m1 P2.8:20:8:m2",
            "Bluefire|A blue giant scorches its inner worlds to lava|S3:52000 P0.35:2:5 P0.55:3:5 P1.0:3:1 P2.6:50:7:r:m3",
            "Ember Ring|A ring of lava worlds around a fierce white star|S2:26000 P0.35:1:5 P0.5:1.5:5 P0.7:1:5 P2.5:35:7:m2",
            "Cinder|A white dwarf, all that remains of an old star, with the scorched worlds that survived|S5:12000 P1.4:2:0 P2.4:3:0 P4:14:8",
            "Pulsar Choir|A pulsar with three small worlds that tick in time with its beam|S6:9000 P1.3:0.6:0 P2:1:0 P3:0.8:4",
            "Waterworld Pair|Two ocean planets, one warm and one cold, share an orange dwarf|S1:7000 P0.6:1:5 P1.0:4:2:m1 P1.5:3:2 P3.4:28:7:m2",
            "Moonbound|A giant with an unusually big family of moons|S2:14000 P0.6:1:1 P1.0:3:3:m1 P3:70:7:m4 P6:20:8",
            "The Ladder|Six worlds spaced evenly outward like the rungs of a ladder|S1:6500 P0.6:1:5 P0.9:1.5:1 P1.3:3:3:m1 P1.9:2:4 P2.8:1.5:4 P4.2:18:8",
            "Redcap|A red dwarf with a single living world close in|S0:3000 P1.0:4:10:m1 P1.9:1.5:4 P3.2:14:8",
            "Two Suns|Two sunlike stars dance close together, lighting a terran world beyond them|B:14000:12000:70 P1.0:4:3:m1 P1.6:2:1 P2.8:30:7:m2",
            "Gas Row|A row of four giants marching outward|S2:19000 P0.6:1:1 P1.0:3:3:m1 P2.2:40:7:m2 P3.8:55:7:r:m2 P6:20:8:m1 P9:16:8",
            "Inferno|Every planet here is hot; the coolest is a toxic greenhouse|S2:23000 P0.35:2:5 P0.55:3:6 P0.8:3:6",
            "Frostline|The habitable zone is empty; its worlds sit either too hot or frozen|S1:6000 P0.5:1:5 P2:2:4:m1 P3.2:2:4 P5:16:8",
            "Garden Twins|Two living worlds side by side around a gentle star|S2:16500 P0.55:1:1 P0.9:1.1:10 P1.22:1.1:10 P2.8:35:7:m2",
            "Long Night|A dim red dwarf with only cold, distant worlds|S0:1700 P2.4:1:4 P4:10:8:m1",
            "Bright Pair|A blue giant with a smaller companion star of its own|S3:46000 C9000@2200 P0.6:2:5 P1.0:3:1 P2.4:40:7:m2 P60:2:3:h0",
            "Clockwork|Three worlds locked in a neat orbital rhythm|S2:14000 P1.0:3:3:m1 P1.31:2:1 P1.72:2.5:4",
            "Deep Moons|An ice giant with four large moons|S1:5800 P0.8:1:1 P1.1:2:3 P3:30:8:m4",
            "Oasis|One ocean world shines in a system of deserts|S1:8000 P0.6:1:1 P1.0:3.5:2:m1 P1.5:1.5:1 P2.3:1:1 P4.5:22:7",
            "Mirage|A desert world that looks like water from orbit, beside a real ocean|S2:15000 P0.7:2:1 P1.0:3:2:m1 P2.5:30:7:m2",
            "The Fortress|A giant shields the inner worlds from comets|S2:17500 P0.6:1:5 P1.0:3.5:3:m1 P1.6:1.5:1 P2.6:75:7:r:m3",
            "Little Kingdom|A red dwarf with a crowd of small worlds|S0:2800 P1.0:0.8:1 P1.3:1:3 P1.65:0.8:0 P2.1:0.6:4 P2.7:0.6:4",
            "Ironhold|A metal-rich system: dense rocky worlds and little gas|S1:8200 P0.6:2.5:0 P1.0:4:0:m1 P1.5:3:0 P2.4:2:0",
            "Tidelock|A red dwarf whose living world always shows it the same face|S0:2200 P1.0:3.5:10 P1.6:1:0 P2.8:10:8",
            "Saltflats|Two salt-crusted desert worlds and a frozen outer world|S2:13000 P0.8:2:1 P1.2:2.5:1:m1 P2.4:2:4",
            "Old Light|An ancient white dwarf with a ring of cold, quiet worlds|S5:10000 P1.8:1:4 P3:2:4 P5:10:8",
            "Thundergiant|A massive gas giant crackles with storms bigger than worlds|S2:21000 P0.6:1:5 P1.0:3:3:m1 P2.8:80:7:m3",
            "Hearthstone|An orange dwarf with a warm terran world and a cold moonlit neighbour|S1:7400 P1.0:3.5:3:m1 P1.6:2:4:m2 P3.6:26:7:m2",
            "Starhaven|A binary pair with a living world circling both stars|B:10000:7000:65 P1.05:4:10:m1 P1.8:2:1 P3:28:7:m2",
            "Bluewater|A blue giant with an ocean world far enough out to stay wet|S3:44000 P0.5:2:5 P1.0:4:2:m1 P2.2:30:7:m2",
            "Silent Ring|Four icy worlds circle a dim red dwarf in near silence|S0:2000 P1.3:1:4 P1.9:1.5:4 P2.8:1:4 P4:12:8",
            "Grand Tack|Its giants swept the inner system clean on their way out; one lonely terran world remains|S2:18000 P1.0:3:3:m1 P4:60:7:m3 P7:25:8:m1",
            "Pebble Path|Many small rocky worlds, none bigger than a moon of a giant|S1:6000 P0.6:0.4:0 P0.85:0.5:1 P1.15:0.6:3 P1.6:0.5:4 P2.2:0.4:4",
            "Fire and Ice|A lava world and an ice world on either side of an empty habitable zone|S2:15000 P0.4:2:5 P2.4:2:4:m1 P4.5:30:7",
            "Seafarer|Three ocean worlds share an orange dwarf|S1:7600 P0.75:2:2 P1.0:3:2:m1 P1.35:2.5:2 P3.5:25:7:m2",
            "Ringworld Rise|Three ringed giants in one system|S2:20000 P0.6:1:1 P1.0:3:3:m1 P2.4:45:7:r:m2 P4:35:7:r:m2 P6.5:20:8:r",
            "Sentinel|A white dwarf watched over by one heavy giant|S5:14000 P2.2:40:7:m3",
            "Neutron Garden|A pulsar circled by a giant and its moons|S6:13000 P2.4:30:7:m3 P4:2:4",
            "Old Twins|Two old red dwarfs in a close pair with cold worlds around them|B:3000:2600:50 P1.3:1:4 P2.2:8:8:m1",
            "Far Companion|An orange dwarf with a red dwarf companion far out|S1:7000 C2500@1300 P0.7:1:1 P1.0:3:3:m1 P2.2:22:7:m2 P30:1:4:h0",
            "Venusian|Two greenhouse worlds choke under thick toxic air|S2:16000 P0.6:3:6 P0.85:4:6 P1.6:2:4 P3.5:30:7",
            "Steppe|A dry, windy world with a single big moon|S1:6800 P0.6:1:5 P1.0:3:1:m1 P2.6:24:7:m2",
            "Twinkle|A small sun with tiny bright worlds|S2:12500 P0.6:0.5:1 P1.0:1.2:3:m1 P1.5:0.6:4",
            "Abyssal|A black hole with cold rocky worlds far outside its reach|S7:70000 P1.1:2:0 P1.8:3:4 P3:30:8",
            "Heavyweights|Two super-giant planets nearly massive enough to become stars|S2:22000 P0.6:1:5 P1.0:3:3:m1 P3:90:7:m2 P6:80:7:m2",
            "Quiet Harbor|A simple, calm system with a good terran world and a giant guardian|S2:15000 P1.0:3.5:3:m1 P2:1:4 P3.8:40:7:m2",
            "Frozen Giants|Only ice giants orbit this dim star|S0:2600 P1.6:12:8:m1 P2.6:15:8:m2 P4:10:8",
            "Glasshouse|A hot, toxic inner world and a temperate ocean world beyond|S1:7300 P0.55:3:6 P1.0:3.5:2:m1 P2.5:25:7:m2",
            "Redstone|A red dwarf with three desert worlds|S0:3200 P1.0:2:1 P1.4:1.5:1 P2:1:1",
            "Highland|A terran world with high mountains and thin air, and a big ice giant",
            "Broken Chain|A chain of worlds with a gap where one is missing|S1:6400 P0.6:1:5 P0.85:1:1 P1.7:2:4 P2.4:1.5:4 P4:20:8",
            "Lighthouse|A blue giant with a single far-out terran world|S3:56000 P1.0:3.5:3:m1 P3:45:7:m2",
            "Ember Pair|A binary of two orange stars with lava worlds|B:8000:6000:60 P0.95:2:5 P1.6:2:1 P3:25:7:m2",
            "Mossworld|A red dwarf with a damp world covered in simple life|S0:3300 P1.05:3:10:m1 P1.8:1:4",
            "Crystal Cold|An ice world so cold its air freezes and falls as snow|S1:5000 P0.8:1:1 P2:2.5:4:m1 P3.6:18:8",
            "Patchwork|A system where every planet is a different kind|S2:17000 P0.45:1:5 P0.7:2:6 P1.0:3:3:m1 P1.5:1.5:1 P2.3:1:4 P3.8:30:7:m1 P6.5:15:8",
            "Long Year|Its only habitable world takes many years to circle its bright star|S3:50000 P1.0:4:3:m1 P2:2:4 P4:40:7:m3",
            "Driftwood|An orange dwarf with an ocean world and a family of small icy moons",
            "Last Light|A dying red star with one warm world left and a cold giant|S0:3400 P1.0:3:3:m1 P2.6:20:7:m2",

            // ===== second hundred: 33 with something one of a kind =====
            "Silverglass|A world so bright with reflective salt it shines like a mirror; perfect for observatories|S2:16000 P0.6:1:5 P1.0:3.5:3:m1 P1.6:2:1:gMIRR P3.4:35:7:m2",
            "Reefholm|An ocean world whose shallow seas are carpeted with coral|S1:7200 P0.6:1:1 P1.0:4:2:m1:gCORAL P2.2:2:4 P4.2:26:7:m2",
            "Moltenheart|A young world whose whole surface is a glowing magma ocean|S2:21000 P0.42:3:5:gMAGMA P0.8:2:6 P1.3:3:3:m1 P3:40:7:m2",
            "Mycelia|A living world where giant fungi grow in forests of spores|S1:7800 P0.65:1:1 P1.0:4:10:m1:gSPORE P2.2:1.5:4 P4.2:24:8:m2",
            "Blackglass|A world of black volcanic glass, sharp and gleaming|S2:19000 P0.5:2:5 P0.85:3:0:gOBSID P1.4:3:3:m1 P3.4:38:7:m2",
            "Fountain|A giant whose icy moon sprays geysers of water into space|S1:6200 P0.7:1:1 P1.05:3:3:m1 P2.6:40:7:m1:qGEYSER/4 P5:14:8",
            "Tempest|A violet gas giant churning with storms full of rare gases|S2:17000 P0.6:1:5 P1.0:3:3:m1 P2.8:65:7:r:m2:gSTORM P5.5:18:8",
            "Nacre|A giant with a pale, pearly moon that traders prize|S2:15000 P0.6:1:1 P1.0:3.5:3:m1 P2.8:45:7:m1:qPEARL/0 P5.5:16:8",
            "Rift|A red desert world cut by canyons that expose its metal veins|S1:6900 P0.6:1:5 P1.0:3:1:gCANYON:m1 P2.2:2:4 P4.4:22:7:m2",
            "Eldergrove|A living world covered in trees older than any civilization|S2:16500 P0.6:1:1 P1.0:4.5:10:m1:gFOREST P1.9:1:0 P3.8:42:7:m3",
            "The Monolith|A moon with a single black slab standing on its surface. No one knows who put it there|S1:6600 P0.7:1:1 P1.0:3:3:m1 P2.6:38:7:m1:qMONO/0 P5:14:8",
            "Lighthouse Signal|A world that has broadcast the same signal into space for a million years|S2:14000 P0.6:1:5 P1.0:3:3:gBEACON:m1 P2:1.5:4 P4:30:7:m2",
            "Shadowmoon|A giant whose dark moon is laced with strange matter|S2:18000 P0.6:1:1 P1.0:3:3:m1 P3:55:7:m1:qDARK/0 P6:20:8",
            "Saltmarch|A dry world of salt flats rich in metals and fuel salts|S1:7400 P0.6:1:5 P1.0:3:1:gSALT P1.7:2:4 P3.8:24:7:m2",
            "Hanging Gardens|A gentle world shaped into terraces by its own rivers|S2:15500 P0.6:1:1 P1.0:4:3:m1:gTERRACE P1.9:1.5:4 P3.8:36:7:m2",
            "Northlight|An icy world lit every night by brilliant auroras|S1:5600 P0.8:1:1 P1.15:3:3:m1 P1.8:2:4:gAURORA:m1 P3.6:20:8",
            "Timeslip|A world close to a pulsar where clocks drift strangely|S6:11000 P1.2:3:0:gCHRONO P2.4:1:0 P4:14:8:m1",
            "Silkveil|A pale giant wrapped in thin, silky clouds of rare gases|S1:7000 P0.7:1:1 P1.0:3:3:m1 P2.6:45:7:r:m2:gSILK P5:12:8",
            "Bloomwater|A living ocean that blooms green every spring|S2:16000 P0.6:1:5 P1.0:4:10:m1:gBLOOM P2:2:4 P4:34:7:m2",
            "Ironbound|A giant whose largest moon is a lump of nearly pure iron|S2:14500 P0.6:1:1 P1.0:3:3:m1 P2.8:50:7:m1:qIRONM/0 P5.5:15:8",
            "The Cloud|A star wrapped in a far, cold cloud of sleeping comets|S2:15000 P0.6:1:1 P1.0:3.5:3:m1 P2.5:30:7:m2 Xoort/30/6.5/8.5",
            "Wreckfield|The debris of two worlds that collided, spread along their old orbit|S1:7000 P0.6:1:5 P1.0:3:3:m1 P1.7:2:0 P3.6:25:7:m2 Xarc/p2/30",
            "Vulcan Belt|A belt of scorched little rocks circles close to this bright star|S2:22000 P1.0:3:3:m1 P2:1.5:1 P4:35:7:m2 Xbelt/0.35/0.5/50",
            "Twin Belts|Two separate asteroid belts, one inside and one outside the giant|S2:17000 P0.6:1:1 P1.0:3:3:m1 P3.2:55:7:m2 P6.5:18:8 Xbelt/1.7/2.3/45 Xbelt/4.2/5/45",
            "Hungry Dark|A small black hole wrapped in a glowing disk of infalling dust, with cold worlds far out|S7:66000 P1.1:2:0 P1.9:3:4 P3.2:28:8:m1 Xdust/0.25/0.45/70",
            "Herald|A giant with a ring of moonlets and swarms of asteroids sharing its orbit|S2:16000 P0.6:1:1 P1.0:3:3:m1 P3:60:7:m2 P6:18:8 Xring/p2/30 Xtroj/p2/20",
            "Twin Comets|Two great comets chase each other on long loops through the system|S1:6400 P0.7:1:1 P1.0:3:3:m1 P2.6:30:7:m2 Xbigcomet/0.5/5.5/Castor Xbigcomet/0.55/6/Pollux",
            "Gapped Disk|A young star whose dust disk has a clean gap where a planet is forming|S2:24000 P1.3:6:0 P3:30:7:m1 Xdust/0.4/0.8/50 Xdust/1.8/2.3/50",
            "Rogue's Rest|A captured rogue world shares this cold system with a storm of comets|S0:2800 P1.0:3:3 P1.7:1:4 P3:14:8:m1 Xrogue/6/0.4/2/4/Outcast Xcomets/10/0.7/5",
            "Glacier Crown|An ice giant circled by a ring of icy moonlets|S1:5800 P0.8:1:1 P1.1:3:3:m1 P2.8:25:8:m1 Xring/p2/35",
            "Sunfarm|Ancient panels still circle this star in a wide band, harvesting its light|S2:20000 P0.6:1:5 P1.0:3.5:3:m1 P3:40:7:m2 Xstarswarm/1.6/40",
            "Kuiper's Edge|A system with a broad belt of icy bodies beyond its last giant|S1:6000 P0.7:1:1 P1.0:3:3:m1 P2.6:28:8:m2 Xoort/40/4/5.5",
            "Splinter|A giant's moon was shattered; its fragments now trail the giant around the star|S2:15500 P0.6:1:1 P1.0:3:3:m1 P2.8:50:7:m1 P5.5:16:8 Xarc/p2/24",

            // ===== second hundred: 67 distinctive layouts =====
            "Brasshold|Two warm desert worlds under a bright star|S2:18000 P0.75:2:1 P1.1:2.5:1:m1 P3:30:7:m2",
            "Slow Waltz|A wide binary whose second star takes centuries to go around|S1:7000 C5000@1500 P0.7:1:1 P1.0:3:3:m1 P2.2:18:8 P28:1:1:h0",
            "Northstar|A blue giant with a single brave terran world and two giants|S3:47000 P1.0:3.5:3:m1 P2.2:45:7:m2 P4:30:7",
            "Cold Harbor|A cold, quiet system with an ocean world frozen at its edges|S0:2700 P1.05:3:2:m1 P1.8:1:4 P3:12:8",
            "Five Jewels|Five small worlds each a different colour|S1:6500 P0.6:0.6:5 P0.85:0.8:1 P1.2:1:2 P1.7:0.8:4 P2.4:0.6:0",
            "Duskfall|A dim orange star with a twilight world and a big cold giant|S1:4500 P1.0:3:3:m1 P2.4:30:7:m3",
            "Copperline|Rust-red rocky worlds circle a red dwarf|S0:3100 P1.0:1.5:1 P1.35:2:0 P1.8:1:1",
            "Brightwater|A sun-like star with two ocean worlds|S2:17000 P0.85:3:2 P1.2:3.5:2:m1 P3:35:7:m2",
            "Giant's Rest|A system dominated by one enormous gas giant and its eight hangers-on|S2:19000 P0.6:1:5 P2.6:95:7:m4 P5:14:8:m2",
            "Scattered Light|A white dwarf with planets thrown into wide orbits when its star died|S5:15000 P2:1.5:4 P3.5:10:8:m1 P6:8:8",
            "Lantern Trio|Three ice giants glow faintly blue around a red star|S0:3000 P1.4:10:8 P2.2:12:8:m1 P3.6:9:8",
            "Hearthfire|An orange dwarf with a toasty desert world and a temperate twin|S1:7600 P0.7:2:1 P1.0:3:3:m1 P2.6:24:7:m2",
            "Dawnreach|A young sun with rocky worlds still glowing from their formation|S2:23000 P0.4:2:5 P0.65:2:5 P1.0:3:3:m1",
            "Tidepool|A red dwarf with a living ocean world close in|S0:3200 P1.0:3.5:10:m1 P1.7:1:4 P3:10:8",
            "Glimmer|A binary of two small stars with an icy world circling both|B:5000:3500:50 P1.2:2:4:m1 P2.2:12:8",
            "Overlook|A terran world with a huge ringed giant in its sky|S2:16000 P1.0:3.5:3:m1 P1.9:70:7:r:m3",
            "Ember Road|Lava, desert, then rock: a road of worlds from hot to cold|S2:19500 P0.4:1:5 P0.6:2:1 P0.9:2:0 P1.4:1.5:0 P3:30:7",
            "Stillwater|A calm orange star with one ocean world and nothing else nearby|S1:7000 P1.0:4:2:m1 P4:18:8",
            "Thornfield|A system crowded with small icy worlds|S1:5200 P1.2:0.5:4 P1.6:0.6:4 P2.1:0.5:4 P2.8:0.6:4 P3.6:0.5:4",
            "Ringmaster|Every giant here wears rings|S2:21000 P0.6:1:1 P1.0:3:3:m1 P2.2:40:7:r:m1 P3.6:30:7:r:m1 P5.8:18:8:r",
            "Lonely Sun|A sun-like star with only one small world, far out|S2:15000 P2.4:1.5:4",
            "Ironwood|A living world with rich metal veins under its forests|S1:8000 P0.65:1:0 P1.0:4:10:m1 P1.7:2:0 P3.6:28:7:m2",
            "Westwind|A windswept terran world beside a toxic neighbour|S2:15000 P0.7:3:6 P1.0:3.5:3:m1 P2.8:30:7:m2",
            "Polaris Minor|A small, cold blue-white star system|S2:13000 P0.6:1:1 P1.0:2.5:4:m1 P2.4:20:8",
            "Bellwether|A giant guards three rocky worlds|S1:7800 P0.6:1:0 P0.9:1.5:1 P1.3:2.5:3:m1 P3:50:7:m3",
            "Glass Sea|An ocean world beside a glassy lava world|S2:18500 P0.5:2:5 P1.0:4:2:m1 P2.8:30:7",
            "Farstar|A red dwarf with one distant companion star far out in the dark|S0:2900 C1800@900 P1.0:2:1 P1.7:8:8 P22:0.8:4:h0",
            "Driftmoor|Damp, misty worlds around a dim orange star|S1:5000 P0.8:2:2 P1.15:3:2:m1 P2.6:18:8",
            "Triad|Three terran worlds close together|S2:16000 P0.85:2:3 P1.15:2:3:m1 P1.6:2:3 P3.5:30:7",
            "Deep Cold|An old white dwarf with a single frozen giant|S5:9000 P2.6:20:8:m2",
            "Gemini Path|Two stars in a close pair with two giants beyond them|B:12000:10000:65 P1.2:3:3 P2.4:40:7:m2 P4:20:8",
            "Morning Star|A bright toxic world shines close to its sun|S2:17000 P0.7:4:6 P1.0:3:3:m1 P3.4:28:7",
            "Embers of Old|A dying red star with cooling, rocky worlds|S0:1800 P1.2:1:0 P1.8:1.2:0 P2.6:0.8:4",
            "Highwater|A water world drowned so deep no land remains|S1:7000 P0.6:1:5 P1.0:5:2:m1 P2.4:22:8:m1",
            "Cradle|A gentle sun with a terran world and two protective giants|S2:15500 P1.0:3.5:3:m1 P2.4:45:7:m2 P4.2:30:7:m1",
            "Nightfall|A cold system with no warm worlds at all|S0:2100 P2:1:4 P3:8:8:m1",
            "The Wheel|Worlds spaced like spokes on a wheel, with a giant at the rim|S1:6800 P0.6:1:5 P0.9:1:1 P1.3:3:3:m1 P1.9:2:4 P3.4:40:7:m2",
            "Harrow|A pulsar with a giant that shields a small rocky world|S6:13500 P1.4:1:0 P3:35:7:m2",
            "Greenreach|A living world with a small living moon of its own|S1:8200 P0.5:1:1 P1.0:4:10:qSPORE/10 P3.4:25:7:m2",
            "Sandglass|Desert worlds on either side of a lush one|S2:16000 P0.7:2:1 P1.0:4:10:m1 P1.6:2:1 P3.6:30:7",
            "Crimson Pair|Two red dwarfs in a close pair with a rocky world around both|B:2800:2200:45 P1.3:2:0 P2.2:1:4",
            "Old Sentinel|A giant planet orbits alone at the edge of a quiet system|S1:6000 P1.0:2:1 P5:40:7:m3",
            "Starfall|A blue giant with lava worlds and one far terran world|S3:52000 P0.35:2:5 P0.55:2:5 P1.05:3:3:m1 P2.6:40:7",
            "Silver Sea|An ocean world under a silver-white star|S2:20000 P0.6:1:5 P1.0:4:2:m1 P2.2:1.5:4 P4:30:7:m2",
            "Bramble|A tangle of small worlds and one big ice giant|S1:6200 P0.6:0.5:0 P0.85:0.6:1 P1.2:1:3 P1.7:0.5:4 P3.4:22:8:m2",
            "Heartwood|A living world with a large twin moon|S2:15000 P1.0:4.5:10:m2 P2.2:1:4 P4:32:7:m2",
            "Fogbank|A toxic, foggy world and a cold ocean world|S1:7200 P0.7:3:6 P1.3:3:2:m1 P3:20:8",
            "Kingsroad|A line of three giants with a terran world inside them|S2:18500 P1.0:3:3:m1 P2.2:40:7:m2 P3.6:45:7:m1 P6:25:8",
            "Starward|A red dwarf with one warm world and a ringed ice giant|S0:3300 P1.0:3:3:m1 P2:12:8:r",
            "Hollowmoon|A giant with many small icy moons|S1:6400 P0.7:1:1 P1.0:3:3 P2.6:45:7:m4",
            "Calmwind|A sun-like star with a mild terran world and nothing threatening nearby|S2:14000 P1.0:3.5:3:m1 P3:20:8",
            "Embersea|An ocean world kept warm by its nearby orange star|S1:7600 P0.9:4:2:m1 P1.5:2:4 P3.2:24:7:m2",
            "Frostfire|A blue giant whose only worlds are far out and frozen|S3:44000 P2:2:4 P3.2:40:7:m2",
            "Watchtower|A white dwarf with one rocky world and a ringed giant|S5:13000 P1.6:1.5:0 P3:30:7:r:m2",
            "Lowland|A heavy terran world with thick air and deep valleys|S1:7400 P1.0:6:3:m1 P2.4:22:8:m1",
            "Sunspire|A bright star with a tall-mountained desert world|S2:24000 P0.7:2:1 P1.05:3:1:m1 P3.4:36:7:m2",
            "Tangle|An ice giant and gas giant locked close together|S2:17000 P0.6:1:1 P1.0:3:3:m1 P2.6:40:7:m1 P3.8:20:8:m1",
            "Pebblemoon|A small rocky world with a single, oversized moon|S1:6800 P0.6:1:1 P1.0:2.5:0:m1 P3:22:7:m2",
            "Bluefield|A blue giant with an ocean world and a lava world|S3:49000 P0.45:3:5 P1.0:4:2:m1 P2.4:35:7:m2",
            "Twilight Belt|A dim red dwarf whose worlds sit in perpetual twilight|S0:2300 P1.0:2:3 P1.5:1:1 P2.3:9:8",
            "Fieldstone|A plain rocky world with three small moons|S1:7000 P0.6:1:1 P1.0:3:0:m3 P3:22:8",
            "Quietude|A calm sun with an ocean world and an ice world|S2:15000 P1.0:3.5:2:m1 P1.7:2:4 P3.6:25:8",
            "Redwater|A rust-coloured ocean world circling a red dwarf|S0:3300 P1.0:3:2:m1 P2:10:8",
            "Thunderhead|Two massive storm giants share the outer system|S2:20000 P0.6:1:5 P1.0:3:3:m1 P3:75:7:m2 P5.4:65:7:m2",
            "Long Shadow|A red dwarf with a giant far closer than giants usually live|S0:3000 P1.0:2:3 P1.8:30:7:m2",
            "Starhold|A binary pair with two worlds in a safe wide orbit|B:11000:9000:60 P1.05:3:3:m1 P2:2:4 P3.4:30:7:m2",
            "Whisperwind|A quiet orange dwarf system with a thin-aired terran world|S1:6200 P1.0:2.5:3:m1 P2.2:18:8",

            // ===== third hundred: 33 with something one of a kind =====
            "Cinderchain|A world strung with active volcanoes from pole to pole, spilling fresh ore|S2:20000 P0.5:2:5 P0.85:3:5:gVOLC P1.3:3:3:m1 P3.2:38:7:m2",
            "Jadeholm|A green-glazed world whose stone fetches high prices across the galaxy|S1:7100 P0.6:1:1 P1.0:3.5:3:m1:gJADE P2.2:1.5:4 P4:24:7:m2",
            "Mistwood|A warm world hidden under fog, its forests dripping with fruit|S2:15500 P0.65:1:1 P1.0:4:10:m1:gMIST P2:2:4 P3.8:34:7:m2",
            "Cathedral|A giant's icy moon carved by meltwater into soaring halls of ice|S1:6300 P0.7:1:1 P1.05:3:3:m1 P2.7:42:7:m1:qICEC/4 P5:14:8",
            "Bloodstone|A deep-red world of ruby and garnet, too harsh to live on|S2:19500 P0.5:2:5 P0.85:2.5:1:gRUBY P1.35:3:3:m1 P3.4:36:7:m2",
            "Dunesea|A desert world of drifting dunes laced with metals and fuel salts|S1:7300 P0.6:1:5 P1.0:3:1:gDUNE:m1 P2:2:4 P4:26:7:m2",
            "Kelpdeep|An ocean world choked with forests of giant kelp|S2:16000 P0.6:1:5 P1.0:4:2:m1:gKELP P2.2:2:4 P4:32:7:m2",
            "Coppervale|A world streaked green and orange by copper ores|S1:7600 P0.6:1:1 P1.0:3:3:m1:gCOPPER P2.4:2:4 P4.4:22:7:m2",
            "The Nexus|A moon covered in antennae from a long-gone network, still humming|S2:15000 P0.6:1:1 P1.0:3:3:m1 P2.8:48:7:m1:qNEXUS/0 P5.5:16:8",
            "Haloworld|A terran world inside a shimmering halo of ice crystals, where the sky seems to bend time|S2:17000 P0.6:1:5 P1.0:3.5:3:m1:gHALO P2:1.5:4 P3.8:30:7:m2",
            "Voidstone|A small moon of black crystal that drinks light and leaks strange matter|S6:12500 P1.3:2:0 P3:40:7:m1:qVOID/0 P5:14:8",
            "Breakers|A blue gas giant whose bands roll like ocean waves, full of rare gases|S2:16500 P0.6:1:1 P1.0:3:3:m1 P2.8:60:7:r:m2:gCREST P5.5:18:8",
            "Wideplain|A flat, grassy living world that seems to go on forever|S1:7700 P0.6:1:1 P1.0:4:10:m1:gPRAIRIE P2.2:1.5:4 P4.2:26:7:m2",
            "Hotspring|A giant whose moon is warmed by springs that bubble up fuel-rich water|S1:6600 P0.7:1:1 P1.05:3:3:m1 P2.7:40:7:m1:qSPRING/4 P5:14:8",
            "Hidden Vale|A gentle world tucked behind a giant, overlooked by every survey until now|S2:15000 P0.6:1:1 P1.0:4:3:m1:gVALE P2.2:55:7:m2 P4.4:20:8",
            "Ringgate|A moon with a great stone ring standing on its surface, built by unknown hands|S2:14500 P0.6:1:5 P1.0:3:3:m1 P3:50:7:m1:qGATE/0 P6:18:8",
            "Broken Crown|A ring of shattered moonlets circles a giant, glittering in the sun|S2:17500 P0.6:1:1 P1.0:3:3:m1 P2.8:55:7:m1 P5.5:16:8 Xring/p2/45",
            "Stormward|Comets dive in from every side, lighting up the sky of a young world|S2:21000 P0.6:1:5 P1.0:3:3:m1 P2.6:34:7:m2 Xcomets/18/0.5/6",
            "Pebble Road|A long, thin belt of pebbles runs between the warm world and the giant|S1:6900 P0.6:1:1 P1.0:3:3:m1 P3.2:30:7:m2 Xbelt/1.6/2.1/60",
            "Dustglow|A sun-like star still ringed by the warm dust of planets that never formed|S2:18000 P0.7:2:1 P1.05:3:3:m1 P3.6:30:7 Xdust/1.7/2.5/70",
            "Hidden Moons|A giant with swarms of rocks leading and trailing it, and a ring besides|S1:7000 P0.7:1:1 P1.0:3:3:m1 P2.6:48:7:m2 Xtroj/p2/24 Xring/p2/25",
            "Wanderer's Loop|A rogue ice world caught on a looping orbit far beyond the giants|S1:6200 P0.7:1:1 P1.0:3:3:m1 P2.6:30:8:m1 Xrogue/6.5/0.5/1.5/4/Drifter",
            "Silent Panels|Ancient light-catching panels still trail a giant around the star|S2:16000 P0.6:1:1 P1.0:3.5:3:m1 P3:45:7:m1 P6:16:8 Xswarm/p2/30",
            "Icefall|A dim star wrapped in a wide band of icy bodies|S0:3200 P1.0:2.5:3:m1 P1.8:10:8 Xoort/40/3.5/5",
            "Twin Wrecks|Two shattered moons trail their giants along their orbits|S2:18000 P0.6:1:1 P1.0:3:3:m1 P2.8:45:7:m1 P5.4:30:7:m1 Xarc/p2/20 Xarc/p3/20",
            "Long Tail|A huge comet with a tail longer than the orbits of the giants|S2:15500 P0.6:1:1 P1.0:3.5:3:m1 P2.6:34:7:m2 Xbigcomet/0.4/7/Longplume",
            "Halo Belt|A belt of dark rocks girdles this system between its giants|S1:6400 P0.7:1:1 P1.0:3:3:m1 P2:24:7:m1 P5.5:18:8 Xbelt/3/3.9/60",
            "Lightmill|A swarm of ancient collectors circles close to this blazing star|S3:46000 P1.0:3:3:m1 P2.4:40:7:m2 Xstarswarm/0.6/40",
            "Glassdust|A white dwarf wrapped in the glittering dust of a shredded world|S5:12000 P1.4:1.5:0 P3:24:8 Xdust/0.25/0.5/70",
            "Comet Nest|A sleepy red star with a cloud of comets and a few loose ones falling in|S0:2900 P1.0:2.5:3:m1 P2:10:8 Xoort/30/4/6 Xcomets/8/0.6/4",
            "Grindstone|Two belts, one hot and one cold, with a warm world between|S1:7200 P1.0:3:3:m1 P2.2:1:0 P3.4:26:7:m1 Xbelt/0.45/0.65/40 Xbelt/5.6/6.6/50",
            "Shepherd|A ringed giant herds a narrow band of moonlets|S2:16500 P0.6:1:1 P1.0:3:3:m1 P2.8:50:7:r:m2 Xring/p2/35",
            "Lost Sibling|A rogue world flung out of its own system now loops through this one|S2:14000 P0.6:1:5 P1.0:3.5:3:m1 P2.4:28:7:m2 Xrogue/8/0.55/3/1/Exile",

            // ===== third hundred: 67 distinctive layouts =====
            "Amberfall|An orange dwarf whose terran world glows amber at dusk|S1:7000 P0.65:1:5 P1.0:3:3:m1 P2.6:28:7:m2",
            "Brinewatch|A salty ocean world under a pale yellow sun|S2:15500 P0.6:1:1 P1.0:4:2:m1 P2.8:40:7:m2 P5.4:16:8",
            "Cinder Twins|Two lava worlds race around a hot young star|S2:23000 P0.4:2:5 P0.6:2:5 P1.1:3:3:m1 P3:30:7",
            "Dimlight|A faint red star with a single chilly terran world|S0:2600 P1.0:2.5:3:m1 P2.2:8:8",
            "Echo Pair|Two sun-like stars in a close pair with a mild world circling both|B:13000:11000:70 P1.15:3:3:m1 P2.4:30:7:m2",
            "Fernhollow|A living world damp with ferns under an orange sun|S1:7900 P0.6:1:1 P1.0:4:10:m1 P2.4:22:8:m1",
            "Gravelpath|Small rocky worlds lined up between the sun and a giant|S2:14500 P0.5:0.6:0 P0.75:0.8:0 P1.05:2.5:3:m1 P1.5:0.7:1 P3.6:40:7:m2",
            "Highwind|A world of endless storms beside a calm neighbour|S2:16500 P0.7:3:6 P1.05:3.5:3:m1 P3:34:7:m2",
            "Icewake|A blue giant whose only warm world sits far out|S3:46000 P1.05:3:3:m1 P2:2:4 P3.6:45:7:m2",
            "Juniper|A small green world with two moons|S1:6800 P1.0:3:3:m2 P2.6:22:8:m1",
            "Kestrel|A swift little world on a tight orbit around a red dwarf|S0:3000 P1.0:2:3:m1 P1.6:1:4 P2.8:9:8",
            "Lowtide|An ocean world with a huge moon that drags its tides|S2:15000 P1.0:4:2:m1 P2.4:30:7:m2",
            "Marrow|An old white dwarf with the bare core of a world left behind|S5:11000 P1.4:1.5:0 P2.6:18:8:m1",
            "Nettle|A toxic jungle world beside a red star, and a kinder one further out|S0:3400 P0.75:2:6 P1.0:2.5:3:m1 P2:10:8",
            "Oakmere|A temperate world of lakes and forests|S2:15500 P0.6:1:1 P1.0:4:3:m1 P2:1.5:4 P4:30:7:m2",
            "Pale Harbour|A cold ocean world with a ringed giant beyond|S1:6000 P1.0:3.5:2:m1 P2.6:36:7:r:m2",
            "Quillon|A pulsar with two scorched rocks and a cold giant|S6:12000 P1.2:1:0 P1.8:1.2:0 P3.4:30:7:m2",
            "Rimefall|A frozen world and an ice giant around a dim orange star|S1:4800 P1.3:2:4:m1 P2.8:18:8:m2",
            "Saffron|A desert world tinted gold by its dust|S2:19000 P0.7:2:1:m1 P1.05:3:3:m1 P3.2:34:7",
            "Tallgrass|A living grassland world with a quiet giant neighbour|S2:15000 P1.0:4:10:m1 P2.6:38:7:m2",
            "Umbra|A system lit by a faint red star, its worlds dark and cold|S0:2200 P1.0:1.5:1 P1.8:1:4 P3:9:8",
            "Verdance|Two green worlds share the warm zone of a sun-like star|S2:16000 P0.9:3:3 P1.2:3:3:m1 P3:32:7:m2",
            "Wavecrest|An ocean world swept by the tides of its two moons|S2:16500 P1.0:4:2:m2 P2.6:30:7:m1",
            "Yarrow|A small orange star with a herb-green world|S1:6600 P1.0:3:3:m1 P2:1:4 P3.6:20:8",
            "Zenith|A bright blue-white star high above the galactic plane|S3:48000 P0.5:2:5 P1.05:3:3:m1 P2.4:40:7:m2",
            "Ashgrove|A burnt world recovering, with green returning to its valleys|S2:17500 P0.7:2:5 P1.0:3.5:3:m1 P2.8:30:7",
            "Bluehaven|A blue ocean world circling a calm orange star|S1:7400 P1.0:4:2:m1 P2.2:1:4 P4:22:7:m2",
            "Cobalt Reach|A ringed gas giant and a cobalt-blue ice giant guard a warm world|S2:15000 P0.6:1:1 P1.0:3:3:m1 P2.6:45:7:r:m2 P5:20:8:m1",
            "Dawnfield|A young living world where life has only just begun|S2:22000 P0.5:2:5 P1.0:3:10:m1 P3:30:7:m2",
            "Elderlight|An old sun with worn-down worlds|S2:13000 P0.7:1:0 P1.0:3:3:m1 P2.4:24:7:m2",
            "Foxglove|A bright red dwarf with a lush little world|S0:3500 P1.0:3:10:m1 P2:9:8",
            "Graywater|A cloudy ocean world under a dim sun|S1:5200 P1.0:3.5:2:m1 P2.4:18:8",
            "Hollowstar|A red and an orange dwarf in a close pair, with icy worlds around both|B:6000:3000:55 P1.4:2:4 P2.4:14:8:m1",
            "Inkwell|A pulsar with a single dark giant|S6:12500 P2.4:40:7:m2",
            "Jetstream|A ringed giant hangs in the sky of a terran world|S2:17000 P1.0:3:3:m1 P1.9:60:7:r:m2 P4:16:8",
            "Kindle|A hot young star with three lava worlds|S2:24000 P0.35:1.5:5 P0.5:2:5 P0.7:1.5:5 P1.2:3:3:m1",
            "Larkspur|A cheerful little system: a warm world and two small giants|S1:7000 P1.0:3:3:m1 P2.2:20:7:m1 P3.6:14:8",
            "Mooring|A safe system with a sheltered ocean world|S2:15000 P0.7:1:1 P1.0:4:2:m1 P2.4:50:7:m3",
            "Nightjar|A dark world on the edge of a dim star's warmth|S0:2400 P1.0:2:1 P1.7:1:4 P2.8:8:8",
            "Orchid|A living world bright with flowering plains|S2:16000 P0.65:1:5 P1.0:4:10:m1 P2.6:36:7:m2",
            "Pinecrest|A cold green world under an orange sun|S1:5800 P1.0:3.5:3:m1 P2:1:4 P3.4:22:8",
            "Quartz Hollow|A crystalline desert world beside a giant|S2:18500 P0.75:2:1 P1.05:3:3:m1 P2.4:40:7:m2",
            "Redfern|A red dwarf with a ruddy living world|S0:3300 P1.0:3:10:m1 P1.7:1:4",
            "Saltwind|A dry world with shallow, salty seas|S2:17000 P1.0:3:1:m1 P1.7:2:2 P3.6:32:7:m2",
            "Thistle|A thorny, toxic world and a tame terran one|S1:7200 P0.7:2:6 P1.0:3:3:m1 P2.6:24:7",
            "Underhill|A heavy world with deep caves beneath its mountains|S2:15500 P1.0:5:3:m1 P2.6:40:7:m2",
            "Vesper|An evening-star world: a bright toxic planet beside a warm one|S2:16000 P0.75:3.5:6 P1.05:3.5:3:m1 P3:28:7",
            "Willowmere|A wet, misty world of rivers and marshes|S1:7000 P1.0:3.5:2:m1 P2.4:20:8:m1",
            "Amber Pair|Two orange dwarfs in a close pair with a warm world around both|B:6500:5500:50 P1.15:3:3:m1 P2.2:16:8",
            "Blackwater|A dark ocean world around a dim star|S0:2800 P1.0:3.5:2:m1 P2:9:8",
            "Coldforge|A white dwarf whose rocky worlds still glow with old heat|S5:13500 P1.2:1:5 P1.9:1.5:0 P3.2:22:8",
            "Deepwell|A giant so heavy it nearly became a star|S2:16000 P0.6:1:1 P1.0:3:3:m1 P3:140:7:m4",
            "Emberglow|An orange dwarf with a warm desert world|S1:7800 P0.75:2:1 P1.05:3:3:m1 P3:26:7:m2",
            "Frostmere|An icy world with a frozen-over sea|S1:5600 P1.2:3:4:m1 P2.4:16:8",
            "Goldleaf|A living world that turns gold every autumn|S2:15500 P1.0:4:10:m1 P1.8:1.5:4 P3.8:30:7:m2",
            "Heronmoor|Wetlands stretch across a mild terran world|S1:6800 P1.0:3.5:3:m1 P2.6:28:7:m2",
            "Ironside|A metal-rich rocky world beside a giant|S2:17000 P0.7:2:0 P1.05:3:3:m1 P2.6:42:7:m2",
            "Lantern Bay|An ocean world lit at night by a bright moon|S2:15000 P1.0:4:2:m1 P2.2:1:0 P3.8:30:7:m2",
            "Moonfall|A world with a sky full of moons|S1:7200 P1.0:3:3:m4 P2.6:24:7:m1",
            "Nimbus|A world of clouds above a calm sun|S2:16000 P0.7:3:6 P1.0:3.5:2:m1 P3:30:7:m2",
            "Oldstone|A quiet system of weathered rocky worlds|S1:6000 P0.6:1:0 P1.0:2.5:3:m1 P1.6:1.5:0 P3:20:8",
            "Pathfinder|A lone terran world far from any neighbour|S2:15000 P1.0:3.5:3:m1",
            "Ridgeback|A mountainous world under a white star|S2:20000 P0.7:2:1 P1.0:3:3:m1 P2.6:36:7:m2",
            "Seafoam|A pale green ocean world with a ringed ice giant|S1:7000 P1.0:4:2:m1 P2.4:18:8:r",
            "Tinderbox|Dry worlds under a fierce young star|S2:23000 P0.5:2:1 P0.8:2:1 P1.15:3:3:m1 P3.2:30:7",
            "Upland|A high, cool world with thin air|S1:6500 P1.0:2.5:3:m1 P2:1:4 P3.4:20:8",
            "Wintergate|A blue giant with icy worlds and a far giant|S3:45000 P1.05:3:3:m1 P2:2:4 P3:2:4 P5:40:7:m2",
    };

    /**
     * Deep-space sites (generation 7+): lonely places in the gaps between the arms, each joined to the nearest star by one
     * dead-end lane. They are built like notables (st.special = S_NOTABLE0 + count() + v) but may repeat in a galaxy.
     */
    static final String[] SITES = {
            "Brown Dwarf|A failed star, too small to shine properly. It glows a dull red in the dark between the arms, with a few frozen worlds|S0:1100 P1.0:1:4 P1.8:6:8:m2",
            "Rogue Drift|A cold brown dwarf dragging a captured rogue world on a wide, looping orbit|S0:1000 P1.2:1.5:4 Xrogue/5/0.5/2/4/Wanderer",
            "Lone Black Hole|A black hole drifting alone between the arms, feeding on a thin disk of gas|S7:70000 Xdust/0.2/0.4/60",
            "Silent Maw|A quiet black hole whose companion star is long gone. Comets still fall toward it|S7:85000 Xdust/0.25/0.4/40 Xcomets/10/0.6/4",
            "Dark Cloud|A dim red star buried in a cold cloud of dust, hidden from the rest of the galaxy|S0:1900 P1.0:2:4 P1.9:10:8 Xdust/0.5/2.8/110",
            "Ice Shroud|A dim star wrapped in a vast cloud of icy comets, far from any neighbour|S0:2300 P1.0:2.5:1 P2:9:8 Xoort/45/2.5/4.5",
            "Derelict Fleet|The wrecks of a lost fleet drift around a white dwarf. One hulk still holds its cargo|S5:10000 P1.3:1.5:0:gHULK P2.6:18:8 Xstarswarm/1.8/36",
            "Silent Station|An abandoned station circles a lonely world between the arms. Its archives can still be read|S5:12000 P1.2:2:0:gSTATION:m1 P2.6:14:8",
            // gen 8: 300 more kinds of deep-space site, twenty families of fifteen
            "Ember Dwarf|It still glows faintly from the heat of its birth, billions of years ago|S0:1016 P1.1:1.3:4",
            "Rust Lantern|Its clouds of iron rain give it a rusty, flickering light|S0:1105 P0.9:0.6:0 P1.6:1.8:4 Xcomets/6/0.8/3",
            "Cinder Hollow|A cooling cinder with a single frozen world that never sees daylight|S0:1019 P1.0:1.7:4 P1.8:9:8:m2",
            "Smoulder|Methane storms swirl across its dim, banded face|S0:1097 P1.1:2.0:4",
            "Dusk Dwarf|It sits in permanent dusk, too faint to warm anything|S0:1197 P0.9:1.0:0 P1.6:1.1:4 Xcomets/10/0.8/3",
            "Lantern Below|A brown dwarf glowing in deep red, like a lamp at the bottom of the sea|S0:1273 Xbelt/1.4/2.0/57 P2.4:8:8",
            "Banded Ghost|Its stripes of cloud can be seen from far away, but its light cannot|S0:1259 P1.0:1.2:4 P1.8:9:8:m2",
            "Coal Star|Darker than coal, it is easier to find by its warmth than its light|S0:1159 P0.9:0.7:0 P1.6:1.2:4 Xcomets/6/0.8/3",
            "Hearthless|Its worlds are frozen solid, though the dwarf itself is warm inside|S0:1030 P1.1:1.3:4",
            "Slow Fire|It burns deuterium so slowly that it will outlive every true star|S0:1292 P1.1:2.2:4",
            "Tarnish|A tarnished copper disc with a thin ring of ice|S0:1109 Xbelt/1.4/2.0/32 P2.4:7:8",
            "Gloam|Only infrared telescopes see this dim, lonely dwarf|S0:978 P0.9:0.6:0 P1.6:1.9:4 Xcomets/8/0.8/3",
            "Murk Dwarf|Thick hazes of ammonia hide everything below its cloud tops|S0:1237 P1.0:1.5:4 P1.8:9:8:m2",
            "Ochre Drift|An ochre dwarf drifting slowly away from the arms|S0:1216 P0.9:0.6:0 P1.6:1.2:4 Xcomets/7/0.8/3",
            "Little Furnace|Small and stubborn, it keeps two icy worlds company|S0:1142 P1.0:1.7:4 P1.8:7:8:m1",
            "Thirsting Dark|A lone black hole drinking from a thin stream of gas|S7:88445 Xdust/0.29/0.51/63",
            "Quiet Well|Nothing escapes it. Most of the time, nothing comes near it either|S7:68544 Xdust/0.22/0.4/78",
            "Dead Lantern|The remains of a giant star that died long before your people were born|S7:89542 Xdust/0.25/0.45/36 Xcomets/10/0.6/4",
            "Empty Throne|A black hole sitting alone where a great blue star once ruled|S7:65219 Xdust/0.23/0.46/45",
            "Night Pool|A ring of glowing dust marks where its event horizon swallows light|S7:82935 Xcomets/13/0.7/4.7",
            "Starless Eye|Comets fall toward it from every side and never come back|S7:86344 Xcomets/14/0.7/4.8",
            "Still Depths|An old black hole, cold and silent, ringed by thin dust|S7:78009 Xcomets/13/0.7/3.7",
            "Pit of Echoes|Gravitational waves from its ancient merger still ripple out|S7:87055 Xdust/0.22/0.5/64",
            "Lens|It bends the light of distant stars into rings around it|S7:89023 Xcomets/14/0.7/3.5",
            "Hollow Crown|A crown of glowing dust circles its dark centre|S7:91352 Xdust/0.22/0.5/75",
            "Drowning Light|Light that grazes it bends right around and comes back|S7:73188 Xdust/0.22/0.56/73",
            "Undertow|Its pull reaches far: drifting comets curve toward it|S7:77712 Xdust/0.25/0.45/43 Xcomets/6/0.6/4",
            "The Long Fall|Anything that falls in takes an age to fall, as seen from outside|S7:87447 Xdust/0.25/0.45/57 Xcomets/11/0.6/4",
            "Ink Well|A black hole so quiet that it was found only by its lensing|S7:84893 Xdust/0.25/0.45/40 Xcomets/12/0.6/4",
            "Grave of Giants|Two black holes became one here, long ago|S7:86418 Xdust/0.25/0.45/56 Xcomets/7/0.6/4",
            "Long Orbit|A dim star with a world on an orbit so wide it takes millennia to come back|S0:1607 Xbelt/1.4/2.0/40 Xrogue/7.7/0.54/2.4/0/Outcast",
            "Captured Wanderer|A rogue world snared by a passing dwarf, still settling in|S0:1321 Xbelt/1.4/2.0/40 Xrogue/7.3/0.41/1.8/1/Outcast",
            "Second Chance|A frozen rogue planet found a new star to circle|S0:1690 P1.2:1.7:4 Xrogue/6.7/0.51/2.7/1/Stray",
            "Odd Couple|A red dwarf and a world far too big for it|S0:1496 Xbelt/1.4/2.0/40 Xrogue/7.8/0.55/2.9/4/Exile",
            "Prodigal|A world that left its star long ago has found its way to another|S0:1669 P1.0:0.7:0 P2.0:6:8 Xrogue/5.2/0.53/2.4/1/Vagrant",
            "Vagabond's Rest|A wanderer resting, for now, around a small red sun|S0:1894 Xbelt/1.4/2.0/40 Xrogue/6.7/0.51/2.8/4/Stray",
            "Late Arrival|The newest world here came from somewhere else entirely|S0:1544 P1.0:0.9:0 P2.0:6:8 Xrogue/6.5/0.55/2.3/1/Exile",
            "Strange Guest|Its outermost world has the wrong age and the wrong ice|S0:2164 Xbelt/1.4/2.0/40 Xrogue/6.4/0.44/1.5/1/Castaway",
            "Borrowed World|A world stolen in a close pass between two stars|S0:1606 P1.2:1.3:4 Xrogue/7.5/0.4/2.7/0/Rover",
            "Far Swing|A rogue on a long swing in and out of the dark|S0:1260 Xbelt/1.4/2.0/40 Xrogue/6.7/0.53/2.1/4/Rover",
            "Halfway Home|A red dwarf holding a stray world loosely, as if it might let go|S0:1755 Xbelt/1.4/2.0/40 Xrogue/5.3/0.53/2.5/0/Nomad",
            "Lost and Found|A wandering world caught by a cold, quiet star|S0:2180 P1.0:0.8:0 P2.0:8:8 Xrogue/7.2/0.5/2.6/1/Wanderer",
            "Ice Pilgrim|A frozen pilgrim circling a dim shrine of a star|S0:1066 P1.0:0.9:0 P2.0:8:8 Xrogue/6.4/0.43/1.7/1/Wanderer",
            "Slow Return|Its captured world comes back once every few thousand years|S0:1902 P1.0:1.0:0 P2.0:7:8 Xrogue/7.5/0.44/2.8/0/Drifter",
            "Tethered|A rogue planet barely held by the faint pull of its new star|S0:2022 Xbelt/1.4/2.0/40 Xrogue/7.9/0.42/2.6/0/Nomad",
            "Shadow Veil|A dim red star buried in a cold cloud of dust|S0:1981 P1.0:2.1:4 P2.0:11:8 Xdust/0.5/2.9/99",
            "Smoke Nursery|Dust so thick that new worlds are still gathering inside it|S0:2016 P1.0:2.5:4 P2.0:11:8 Xdust/0.5/3.0/103",
            "Ash Cloud|Fine ash drifts through this system, dimming its red star|S0:1650 P1.0:2.2:0 P2.2:12:8 Xdust/0.5/2.6/97",
            "Sootfall|A dark cloud rains dust onto its frozen worlds|S0:1514 P1.0:1.3:1 P2.1:8:8 Xdust/0.5/2.7/90",
            "Murkwater|Its star shows through the dust like a lamp through muddy water|S0:2253 P1.0:1.2:4 P2.0:11:8 Xdust/0.5/2.6/92",
            "Hidden Hearth|A warm star, hidden in a cocoon of cold dust|S0:2332 P1.0:1.5:0 P2.1:9:8 Xdust/0.5/2.6/90",
            "Dustbound|Every world here is coated in the grey dust of the cloud|S0:2390 P1.0:2.8:4 P2.0:7:8 Xdust/0.5/2.8/116",
            "Gloom Shroud|The cloud around this star blocks out the rest of the galaxy|S0:1614 P1.0:1.9:4 P1.7:11:8 Xdust/0.5/3.0/112",
            "Inkcloud|From outside, this system is just a dark smudge against the stars|S0:2111 P1.0:1.9:4 P1.8:11:8 Xdust/0.5/2.9/91",
            "Velvet Dark|A soft, dark cloud wraps a lonely red dwarf|S0:1791 P1.0:1.3:0 P1.9:7:8 Xdust/0.5/2.6/115",
            "Grey Cradle|Dust gathers into clumps here: worlds still being born|S0:2347 P1.0:2.3:0 P1.9:8:8 Xdust/0.5/2.9/115",
            "Silt Star|A star sunk in silt-like dust between the arms|S0:2313 P1.0:1.5:1 P2.0:7:8 Xdust/0.5/2.6/121",
            "Shade|A pocket of shade between the arms, hiding a quiet star|S0:1659 P1.0:2.3:0 P1.8:6:8 Xdust/0.5/2.7/122",
            "Brume|A fog of dust and frozen gas around a faint red star|S0:2344 P1.0:2.6:1 P1.9:9:8 Xdust/0.5/3.1/113",
            "Mire|A thick mire of dust, slow to move and slow to clear|S0:2132 P1.0:1.4:4 P1.9:7:8 Xdust/0.5/2.8/111",
            "Frost Halo|A dim star wrapped in a vast halo of icy comets|S0:2325 P1.0:2.7:0 P1.9:7:8 Xoort/48/2.6/4.7",
            "Snow Globe|Comets crowd around this lonely star like snow in a globe|S0:1905 P1.0:1.7:1 P2.1:8:8 Xoort/37/2.5/5.0",
            "Rime|A thin red sun surrounded by a billion frozen comets|S0:1844 P1.0:2.3:0 P2.2:6:8 Xoort/45/2.4/4.8",
            "Hoarfrost|Its outer cloud of ice glitters faintly in starlight|S0:1821 P1.0:1.4:0 P2.3:11:8 Xoort/49/2.4/4.2",
            "Winter Shell|A shell of frozen comets keeps out the rest of the galaxy|S0:2046 P1.0:2.1:1 P1.8:6:8 Xoort/54/2.6/4.5",
            "Glacier Halo|Huge comets drift slowly at the edge of this system|S0:2422 P1.0:2.0:0 P1.9:7:8 Xoort/38/2.2/4.6",
            "Snowdrift|Comets have piled up around this star over billions of years|S0:1783 P1.0:2.1:1 P1.9:6:8 Xoort/36/2.4/4.5",
            "Ice Choir|Its comets hum with faint radio from their slowly warming ice|S0:2020 P1.0:2.7:0 P1.9:9:8 Xoort/43/2.6/5.0",
            "Pale Crown|A crown of comets far wider than the star's planets|S0:1760 P1.0:2.0:4 P2.2:7:8 Xoort/52/2.8/4.8",
            "White Hush|Quiet, cold, and full of ice|S0:1759 P1.0:2.0:0 P2.2:9:8 Xoort/51/2.5/4.8",
            "Cold Bloom|Its icy halo blooms outward from a faint red heart|S0:1863 P1.0:2.8:0 P2.4:10:8 Xoort/40/2.7/4.8",
            "Frozen Lace|Long threads of comets loop around this dim star|S0:2280 P1.0:2.1:4 P2.2:9:8 Xoort/52/2.3/4.3",
            "Rimedrop|Comets fall inward from its halo now and then, trailing ice|S0:2511 P1.0:2.6:4 P2.0:6:8 Xoort/47/2.6/4.4",
            "Sleetward|An icy outpost of comets between two arms|S0:1952 P1.0:2.1:0 P2.4:9:8 Xoort/49/2.4/5.0",
            "Glimmer Shell|The shell of comets glimmers when a distant star shines through|S0:2188 P1.0:2.1:0 P1.8:8:8 Xoort/37/2.3/4.3",
            "Graveyard Fleet|The wrecks of a lost fleet drift around a white dwarf|S5:9507 P1.2:1.7:0:gHULK P2.6:15:8 Xstarswarm/1.9/33",
            "Broken Armada|Hundreds of broken ships, frozen in the battle that ended them|S5:10023 P1.4:1.0:0:gHULK P2.6:13:8 Xstarswarm/1.8/33",
            "Hulk Field|Ancient hulls drift around a cooling stellar remnant|S5:11344 P1.1:1.1:0:gHULK P2.8:16:8 Xstarswarm/1.7/27",
            "Last Stand|A fleet made its last stand here. One hulk still holds its cargo|S5:9431 P1.2:1.5:0:gHULK P2.7:13:8 Xstarswarm/1.9/28",
            "Wreck Ring|The wrecks have settled into a ring around a quiet world|S5:9113 P1.2:1.4:0:gHULK P2.9:20:8 Xstarswarm/2.0/32",
            "Iron Tide|A tide of old iron hulls rises and falls on long orbits|S5:11435 P1.1:1.4:0:gHULK P3.0:18:8 Xstarswarm/1.9/38",
            "Shipbreaker|Something tore these ships apart long ago|S5:9303 P1.4:1.2:0:gHULK P2.5:20:8 Xstarswarm/1.9/39",
            "Silent Convoy|A convoy that never reached its destination|S5:9613 P1.2:1.5:0:gHULK P2.9:17:8 Xstarswarm/2.0/31",
            "Rusting Host|A host of ships slowly rusting in the starlight|S5:9354 P1.4:1.5:0:gHULK P2.7:18:8 Xstarswarm/2.0/30",
            "Lost Expedition|An expedition from another age never left this place|S5:9558 P1.2:1.9:0:gHULK P2.8:14:8 Xstarswarm/1.7/39",
            "Ghost Squadron|Their beacons still blink, faint and unanswered|S5:9653 P1.4:1.5:0:gHULK P2.9:20:8 Xstarswarm/1.8/33",
            "Battle Scar|A scar of debris and wrecks from a war nobody remembers|S5:11911 P1.2:1.1:0:gHULK P2.7:19:8 Xstarswarm/1.8/33",
            "Cargo Drift|The cargo of a whole fleet drifts among its wrecks|S5:11993 P1.2:1.9:0:gHULK P2.4:13:8 Xstarswarm/1.6/40",
            "Abandoned Yard|An old shipyard, its half-built hulls left behind|S5:11543 P1.2:1.7:0:gHULK P2.4:16:8 Xstarswarm/2.0/37",
            "Hull Graveyard|Old hulls drift in a slow, quiet circle|S5:10516 P1.1:1.6:0:gHULK P2.8:20:8 Xstarswarm/1.8/26",
            "Quiet Archive|An abandoned station circles a lonely world. Its archives can still be read|S5:12062 P1.3:1.6:0:gSTATION:m1 P2.5:15:8",
            "Watchpost|A watch station built by someone long gone, still pointed at the arms|S0:2315 P1.3:1.7:0:gSTATION:m1 P2.9:13:8",
            "Waystation|A rest stop for travellers who no longer travel|S0:2044 P1.0:2.4:0:gSTATION:m1 P2.4:10:8",
            "Listening Post|Its dishes still listen to the galaxy, recording for no one|S0:2581 P1.1:2.0:0:gSTATION:m1 P2.5:10:8",
            "Last Lighthouse|An old beacon station, guiding ships that will never come|S0:2164 P1.3:1.7:0:gSTATION:m1 P2.8:14:8",
            "Sealed Vault|A station sealed tight. Its records survived the ages|S0:1821 P1.3:1.5:0:gSTATION:m1 P2.4:14:8",
            "Lone Observatory|A station built to watch the core from a quiet place|S0:1944 P1.4:2.1:0:gSTATION:m1 P2.4:10:8",
            "Hermitage|Someone lived here alone for a very long time|S5:12953 P1.1:1.9:0:gSTATION:m1 P3.0:14:8",
            "Relay Ruin|A ruined relay that once linked two arms|S0:2520 P1.3:2.2:0:gSTATION:m1 P2.6:17:8",
            "Frontier Depot|Supplies for a frontier that never grew|S5:12513 P1.3:2.4:0:gSTATION:m1 P2.8:18:8",
            "Old Harbour|A harbour station, its docks open to the void|S0:1887 P1.4:2.3:0:gSTATION:m1 P2.4:14:8",
            "Pilgrim Shrine|Travellers once stopped here to mark their journey|S5:11403 P1.1:1.5:0:gSTATION:m1 P2.7:16:8",
            "Silent Hub|Once busy, now silent: a hub between nowhere and nowhere|S5:12566 P1.3:2.2:0:gSTATION:m1 P2.5:18:8",
            "Research Ark|A research station whose crew left in a hurry|S0:2143 P1.2:2.1:0:gSTATION:m1 P2.9:18:8",
            "Signal Tower|A tower of antennas, still sending a single repeated message|S0:2010 P1.2:1.8:0:gSTATION:m1 P2.8:18:8",
            "Bone White|A white dwarf, the bare core of a star like the sun|S5:11385 Xbelt/1.1/1.5/66 P2.3:0.7:0 P3.2:13:8",
            "Cold Pearl|A white dwarf with a belt of rubble from worlds that came too close|S5:12632 Xbelt/1.0/1.5/59 P2.2:1.4:0 P3.5:11:7",
            "Ashen Remnant|The ash of a star, still hot, slowly cooling for ever|S5:11301 Xbelt/0.8/1.5/47 P2.0:0.9:0 P3.3:12:7",
            "Chalk Star|A tiny white star with the mass of a sun|S5:10714 Xbelt/0.9/1.4/55 P2.1:1.0:0 P3.1:10:8",
            "Diamond Heart|Its carbon core is slowly crystallising into a vast diamond|S5:12938 Xbelt/0.9/1.6/64 P2.0:1.3:0 P3.6:14:7",
            "Pale Remnant|What is left of a star that lived and died quietly|S5:11312 Xbelt/1.1/1.3/61 P2.0:0.6:0 P3.4:9:8",
            "Hollow Sun|A burned-out sun with a few surviving worlds|S5:12493 Xbelt/0.8/1.6/56 P2.0:1.3:0 P3.1:10:7",
            "Survivor's Belt|Its belt is the rubble of worlds torn apart as the star died|S5:11626 Xbelt/0.8/1.4/63 P2.0:1.2:0 P3.4:8:7",
            "Ivory Coil|Debris coils around this little white star|S5:12089 Xbelt/0.9/1.3/54 P2.1:0.9:0 P3.1:8:8",
            "Moonbone|A white dwarf as small as a world, but heavy as a sun|S5:11419 Xbelt/1.0/1.4/69 P2.2:0.7:0 P3.6:9:7",
            "Afterglow|The afterglow of a star, fading over billions of years|S5:9920 Xbelt/0.9/1.6/52 P1.9:0.8:0 P3.2:13:8",
            "Salt Star|A dense white remnant with a dusting of rocky debris|S5:10675 Xbelt/0.8/1.3/64 P2.3:1.1:0 P3.1:9:7",
            "Old Bright|Once bright, now small and white and quiet|S5:10947 Xbelt/1.0/1.5/45 P2.4:1.0:0 P3.4:9:7",
            "Frostflare|A hot white dwarf with icy worlds far out|S5:11267 Xbelt/0.9/1.3/69 P2.1:0.8:0 P3.3:12:8",
            "Cindered Court|A court of cinders around a white dwarf king|S5:11196 Xbelt/0.9/1.3/47 P2.1:0.6:0 P3.1:16:8",
            "Runaway|A blue star thrown out of its cluster, racing across the void|S3:48682 P2.4:25:7 Xdust/0.8/2.4/80",
            "Blue Arrow|A blazing star that was flung away from its birthplace|S3:48848 P2.4:21:7 Xdust/0.8/2.4/80",
            "Fugitive Light|A hot star on the run from the supernova that set it loose|S3:49940 P2.4:20:7 Xdust/0.8/2.4/80",
            "Lone Blaze|A single blue giant, far from any company|S3:47040 P2.4:17:7 Xdust/0.8/2.4/80",
            "Cast-off|Its twin exploded and threw it clear|S3:43232 Xdust/0.79/2.9/73",
            "Speeding Flame|It crosses the gap between arms faster than any other star|S3:42156 P2.4:21:7 Xdust/0.8/2.4/80",
            "Wildfire|A young, fierce star with nothing around it but dust|S3:45367 Xdust/0.63/2.6/90",
            "Bright Exile|Exiled from its cluster, it burns alone|S3:49372 P2.4:20:7 Xdust/0.8/2.4/80",
            "Bow Shock|Its fierce wind piles up a glowing arc of gas ahead of it|S3:42468 P2.4:17:7 Xdust/0.8/2.4/80",
            "Fleeing Giant|A giant blue star fleeing the arms|S3:51023 Xdust/0.66/2.1/78",
            "Sapphire Stray|A sapphire-blue stray between the arms|S3:46233 Xdust/1.0/3.2/115",
            "Comet Star|It drags a tail of gas behind it, like a comet|S3:48240 Xdust/0.69/2.6/96",
            "Hot Wanderer|Too hot for life, too fast to keep its worlds|S3:51994 Xdust/1.0/3.2/122",
            "Lonely Torch|A torch in the dark, burning out fast|S3:49398 Xdust/1.0/3.2/118",
            "Breakaway|It broke away from a tight cluster of hot stars|S3:45008 Xdust/0.83/2.4/73",
            "Twin Embers|Two brown dwarfs circling each other in the dark|B:1256:701:29 P2.5:1.6:4",
            "Dim Pair|A pair of failed stars, keeping each other company|B:1066:887:39 P1.9:1.4:4",
            "Sibling Cinders|Born together, failed together, still together|B:1198:768:35 P2.5:1.5:4",
            "Coal Twins|Two dark, warm dwarfs and a single icy world|B:1175:704:31 P2.4:1.3:4",
            "Faint Duet|Two brown dwarfs, each too faint to see the other|B:1095:723:34 P2.0:1.0:4",
            "Ember Waltz|A slow waltz of two cooling dwarfs|B:1133:849:29 P2.3:1.3:4",
            "Double Gloom|Twice the dwarfs, still almost no light|B:1076:861:31 P2.5:1.8:4",
            "Red Gemini|A matched pair of dull red dwarfs|B:1161:777:26 P2.4:1.4:4",
            "Murmur Pair|Their radio murmurs as their magnetic fields touch|B:1289:950:38 P2.5:1.7:4",
            "Shadow Twins|Two shadows circling a common point|B:1082:901:39 P1.9:1.0:4",
            "Paired Lanterns|Two dim lanterns hung in the gap between arms|B:1045:703:28 P1.9:1.5:4",
            "Ruddy Couple|An old, ruddy pair of failed stars|B:1107:868:26 P2.6:1.9:4",
            "Cinder Knot|Two dwarfs bound in a tight knot of gravity|B:1255:875:36 P2.3:1.3:4",
            "Gloam Pair|A pair of dwarfs in eternal twilight|B:1013:802:38 P2.1:1.8:4",
            "Echo Dwarfs|One dwarf seems the echo of the other|B:1010:804:32 P2.6:1.2:4",
            "Orphan Giant|A gas giant far too big for the dim red star it circles|S0:1234 P1.5:15:7:m2:r",
            "Heavy Ward|A small star guarding a huge striped world|S0:1494 P2.4:28:7:m2",
            "Mismatch|Its single giant world outweighs everything else for light years|S0:1270 P2.2:16:7:m2:r",
            "Storm Keeper|A gas giant with storms that have raged since it formed|S0:1454 P2.1:17:7:m2 P3.6:5:8",
            "Banded Lord|A huge banded giant around a tiny red star|S0:1264 P2.2:14:7:m4 P3.6:9:8",
            "Cloud Titan|A titan of clouds circling a faint sun|S0:1117 P1.8:13:7:m2",
            "Moon Harbour|A cold giant and its many moons, far from the arms|S0:1421 P1.5:24:7:m4 P3.6:6:8",
            "Grand Swirl|Its giant world is one great swirl of storms|S0:1386 P1.8:16:7:m3",
            "Amber Giant|An amber giant, warmed by its own heat more than by its star|S0:1520 P2.3:22:7:m2 P3.6:6:8",
            "Lonely King|A king of a world with no kingdom but a few moons|S0:1347 P1.9:28:7:m2 P3.6:6:8",
            "Gas Lantern|A gas giant that glows faintly with its own heat|S0:1457 P2.0:24:7:m3 P3.6:6:8",
            "Slow Giant|Its gas giant takes centuries to circle its dim star|S0:1463 P2.1:24:7:m2 P3.6:9:8",
            "Weighty One|A giant so heavy it nearly became a star itself|S0:1264 P2.3:23:7:m2 P3.6:5:8",
            "Stripe World|A world of bright and dark stripes, far from any arm|S0:1362 P2.3:29:7:m2 P3.6:8:8",
            "Ward of Moons|A dim star, a big giant, and a crowd of moons|S0:1153 P1.6:17:7:m2",
            "Comet Roost|Comets swarm around a quiet star like moths around a lamp|S5:9494 Xcomets/10/1.0/4.3 P1.2:1.2:0",
            "Tail Garden|Long comet tails bloom whenever one swings close|S0:1891 Xcomets/11/0.8/3.3 P1.0:1.0:4 P2.2:16:7",
            "Icy Swarm|A thick swarm of comets on wild, looping orbits|S0:1921 Xcomets/18/1.0/3.2 P1.0:1.4:4 P2.2:16:7",
            "Streamers|Comets streaming in and out of this small system|S0:1741 Xcomets/17/0.8/3.4 P1.2:1.0:0",
            "Hailstorm|Comets rain through this system like hail|S0:1750 Xcomets/14/0.6/3.6 P2.0:7:8",
            "Glitter Drift|Sunlight glints off a thousand passing comets|S0:1651 Xcomets/13/0.9/3.3 P1.2:1.1:0",
            "Star Moths|Comets circle the star in tight loops, like moths|S5:9695 Xcomets/11/0.7/3.8 P1.2:1.4:0",
            "Frozen Flock|A flock of comets travelling together|S0:2216 Xcomets/13/0.9/4.0 P2.0:11:8",
            "Tailwind|The star's light pushes long tails behind every comet|S0:2044 Xcomets/14/1.0/4.0 P1.2:1.0:0",
            "Ice Rain|Comets crash into its worlds now and then|S5:11334 Xcomets/12/0.6/3.5 P1.2:0.6:0",
            "Wisp Field|Faint wisps of comet tails fill the sky|S5:11828 Xcomets/17/1.0/4.5 P2.0:9:8",
            "Sparkfall|Comets fall inward in bursts, sparkling as they melt|S0:1759 Xcomets/14/0.6/4.4 P2.0:6:8",
            "Comet Choir|Dozens of comets on matching orbits|S5:10973 Xcomets/12/0.8/3.5 P1.0:1.1:4 P2.2:17:7",
            "Long Tails|The comets here have the longest tails between the arms|S0:2511 Xcomets/12/0.7/4.1 P2.0:10:8",
            "Snowball Court|A court of dirty snowballs around a dim king|S0:2358 Xcomets/13/0.9/3.3 P1.0:1.2:4 P2.2:14:7",
            "Ring Shepherd|An ice giant wearing wide, bright rings, far from any arm|S0:1626 P1.7:10:8:r:m2 Xring/p0/40",
            "Halo World|A world wrapped in a glowing halo of ice|S0:1563 P1.7:9:8:r:m1 Xring/p0/25",
            "Bright Hoops|Its ringed giant shines brighter than its star|S0:1754 P2.0:10:8:r:m1 Xring/p0/40",
            "Ring Lantern|The rings catch the starlight and glow softly|S0:2277 P2.2:12:8:r:m1 Xring/p0/35",
            "Icy Band|A broad band of ice circles its only giant|S0:1787 P2.2:8:8:r:m2 Xring/p0/40",
            "Crystal Hoop|Crystals of ice in its rings sparkle like glass|S0:1786 P2.0:12:8:r:m2 Xring/p0/30",
            "Hoopstar|A dim star whose ringed giant steals the show|S0:1547 P1.6:12:8:r:m1 Xring/p0/35",
            "Silver Belt|Rings of silver ice around a quiet blue giant world|S0:1736 P2.3:9:8:r:m1 Xring/p0/45",
            "Saddle Rings|Its rings are tilted like a saddle across the giant|S0:2210 P2.3:10:8:r:m1 Xring/p0/45",
            "Glass Halo|A halo of glassy ice and dust|S0:2104 P2.1:14:8:r:m1 Xring/p0/30",
            "Pale Hoops|Pale rings around a pale world|S0:2228 P1.8:13:8:r:m2 Xring/p0/35",
            "Dust Crown|Its rings are dusty, dark, and very wide|S0:2267 P1.7:8:8:r:m2 Xring/p0/45",
            "Gleaming Arc|An arc of rings shines across the dark|S0:2228 P1.7:14:8:r:m1 Xring/p0/35",
            "Ring Warden|A giant with more rings than any world nearby|S0:2204 P1.7:14:8:r:m1 Xring/p0/45",
            "Ice Loom|Its moons weave patterns into the rings|S0:2163 P2.0:13:8:r:m2 Xring/p0/40",
            "Trojan Camp|Rocks crowd the calm points ahead of and behind its giant|S0:2352 P2.0:21:7:m1 Xtroj/p0/16",
            "Fellow Travellers|Swarms of rock follow its giant world around|S0:1911 P1.6:12:7:m1 Xtroj/p0/16",
            "Escort|A giant escorted by two swarms of asteroids|S1:4393 P2.0:22:7:m1 Xtroj/p0/20",
            "Leading Pack|Asteroids lead the way around this lonely star|S0:2235 P1.5:12:7:m1 Xtroj/p0/24",
            "Herd|A herd of rocks grazes along its giant's orbit|S0:2503 P1.6:22:7:m1 Xtroj/p0/16",
            "Sentinels|Asteroids stand guard at its giant's calm points|S1:5110 P1.6:10:7:m1 Xtroj/p0/24",
            "Retinue|A giant and its retinue of rubble|S0:2110 P1.7:19:7:m1 Xtroj/p0/24",
            "Rock Caravan|A caravan of rocks crossing the sky with its giant|S1:4679 P1.7:20:7:m1 Xtroj/p0/20",
            "Flock of Stone|Two flocks of stone circle with its world|S0:2575 P2.2:10:7:m1 Xtroj/p0/16",
            "Following Swarm|The swarm never catches up, never falls behind|S0:2476 P1.5:18:7:m1 Xtroj/p0/24",
            "Shepherd's Rocks|Rocks held in place by an old giant|S0:2374 P1.6:18:7:m1 Xtroj/p0/16",
            "Stone Train|A train of asteroids follows its giant in single file|S1:5599 P1.7:18:7:m1 Xtroj/p0/24",
            "Twin Swarms|Two swarms, ahead and behind, mirror each other|S0:2170 P2.2:18:7:m1 Xtroj/p0/24",
            "Patient Rocks|These asteroids have waited at their posts for billions of years|S1:5675 P1.5:14:7:m1 Xtroj/p0/20",
            "Honour Guard|A giant with an honour guard of asteroids|S1:5042 P2.2:22:7:m1 Xtroj/p0/24",
            "Frozen Court|A dim star with a court of frozen worlds|S0:1674 P1.0:0.7:4:m1 P1.7:1.1:4 P2.6:8:8",
            "Iceborne|Every world here is ice, from the surface to the core|S0:1310 P1.0:1.3:4:m1 P1.5:1.8:4 P2.9:8:8",
            "Deep Winter|It has been winter here for five billion years|S0:1289 P1.0:1.3:4 P1.8:1.9:4 P2.8:9:8",
            "Silent Snow|Its worlds are buried under nitrogen snow|S0:1234 P1.0:1.3:4 P1.8:1.4:4 P3.0:6:8",
            "Cold Crown|A crown of icy worlds around a weak red star|S0:1408 P1.0:0.9:4 P1.6:2.0:4 P3.0:5:8",
            "Polar Night|A star too weak to end its worlds' long night|S0:1579 P1.0:0.7:4:m1 P1.6:1.0:4 P2.5:6:8",
            "Ice Harbour|A safe harbour of frozen worlds between the arms|S0:1220 P1.0:0.7:4 P1.6:1.2:4 P2.8:5:8",
            "Hibernation|Its worlds sleep under thick ice|S0:1308 P1.0:1.3:4:m1 P1.6:1.0:4 P2.7:6:8",
            "Glass World|Smooth sheets of ice cover its largest world|S0:1210 P1.0:0.8:4:m1 P1.6:1.5:4 P2.6:8:8",
            "Pale Garden|A garden of pale, icy worlds|S0:1714 P1.0:1.3:4:m1 P1.5:1.2:4 P2.5:8:8",
            "Winterhold|A small, cold kingdom of ice|S0:1243 P1.0:0.9:4 P1.6:1.7:4 P2.4:8:8",
            "Frost March|Icy worlds marching out in a neat line|S0:1633 P1.0:0.8:4 P1.7:1.8:4 P3.0:7:8",
            "Chill Haven|Quiet, cold, and peaceful|S0:1380 P1.0:1.3:4 P1.8:1.4:4 P2.6:6:8",
            "Sleetstone|Sleet falls on rocky worlds coated in ice|S0:1506 P1.0:0.7:4 P1.7:1.3:4 P2.5:8:8",
            "Rimeholm|A home of rime and ice|S0:1775 P1.0:1.3:4:m1 P1.6:1.0:4 P3.0:5:8",
            "Dark Lighthouse|A pulsar remnant ticking away in the dark between arms|S6:9366 Xbelt/1.8/2.8/58",
            "Clockstar|It spins hundreds of times a second, steady as a clock|S6:9503 Xbelt/1.8/2.9/62 P1.2:0.9:0 P3.6:7:8",
            "Old Beacon|A pulsar slowing down after billions of years|S6:10866 Xbelt/1.8/2.9/60",
            "Ticking Heart|A dead star's heart, still ticking|S6:9689 Xbelt/1.9/2.8/49",
            "Metronome|Its pulses keep time for the whole region|S6:8972 Xbelt/1.8/2.9/57 P1.2:0.9:0 P3.6:9:8",
            "Spinning Ash|The spinning ash of a long-gone giant|S6:10965 Xbelt/1.9/2.6/70",
            "Twin Beams|Two beams sweep the sky as it turns|S6:10213 Xbelt/2.0/3.0/58",
            "Pulse Garden|Rubble from its supernova circles it in a belt|S6:10050 Xbelt/1.9/2.7/52 P1.0:0.8:0",
            "Steady Pulse|A calm pulsar, its fury long spent|S6:10043 Xbelt/2.0/2.8/43 P1.2:1.1:0 P3.6:7:8",
            "Beacon Rock|Rocky survivors circle a gentle pulsar|S6:8902 Xbelt/1.8/2.9/58 P1.0:0.6:0",
            "Quiet Clock|A pulsar that barely flickers any more|S6:9183 Xbelt/2.0/2.6/58 P1.2:1.3:0 P3.6:9:8",
            "Strobe|Its light strobes across a ring of rubble|S6:10800 Xbelt/2.2/2.7/60",
            "Winding Down|A pulsar slowly winding down|S6:8027 Xbelt/1.9/2.9/60 P1.0:1.1:0",
            "Spindle|A spindle of a star, spinning on and on|S6:9721 Xbelt/2.0/2.7/65 P1.2:0.7:0 P3.6:7:8",
            "Starclock|Navigators of old used it as a clock|S6:8640 Xbelt/2.1/2.8/52 P1.0:1.0:0",
            "Cinder Arcs|Arcs of debris trail its giant around a cooling white dwarf|S5:11378 P1.3:1.4:0 P2.8:19:7:m1 Xarc/p1/20",
            "Broken Halo|A halo of debris broken into arcs|S5:9211 P1.1:1.2:0 P2.2:10:7:m1 Xarc/p1/20",
            "Crescent Field|Crescents of rubble follow its giant|S5:9505 P1.2:0.8:0 P2.3:20:7:m1 Xarc/p1/24",
            "Debris Arc|An arc of debris from a moon that broke up|S5:10931 P1.4:0.7:0 P2.4:17:7:m1 Xarc/p1/20",
            "Shattered Moon|A moon was torn apart here; its pieces still follow the giant|S5:9797 P1.1:1.1:0 P2.7:20:7:m1 Xarc/p1/20",
            "Sickle|A sickle-shaped arc of rock and ice|S5:9544 P1.3:1.3:0 P2.1:16:7:m1 Xarc/p1/24",
            "Arcwork|Arcs of rubble shaped by a giant's pull|S5:11073 P1.4:1.4:0 P2.0:16:7:m1 Xarc/p1/20",
            "Half Ring|A ring that never closed|S5:10817 P1.0:1.1:0 P2.2:18:7:m1 Xarc/p1/30",
            "Bow of Stone|A bow-shaped arc of stone|S5:10115 P1.1:1.0:0 P2.4:10:7:m1 Xarc/p1/20",
            "Rubble Crescent|A crescent of rubble glints in white starlight|S5:9654 P1.2:1.2:0 P2.7:10:7:m1 Xarc/p1/30",
            "Torn Veil|A veil of debris torn into arcs|S5:10536 P1.3:1.1:0 P2.5:17:7:m1 Xarc/p1/20",
            "Curved Stream|A curved stream of fragments|S5:11814 P1.2:1.2:0 P2.3:11:7:m1 Xarc/p1/30",
            "Arc Light|Its arcs catch the white light of the dwarf|S5:11099 P1.3:0.7:0 P2.2:18:7:m1 Xarc/p1/20",
            "Hook|A hook of debris that never straightens|S5:11454 P1.3:1.0:0 P2.1:20:7:m1 Xarc/p1/24",
            "Moonfall Arc|Fragments of a fallen moon, spread along an arc|S5:9284 P1.2:1.0:0 P2.5:14:7:m1 Xarc/p1/30",
            "Debris Stream|Two belts of rubble from worlds smashed long ago|S0:2272 Xbelt/0.6/1.4/62 Xbelt/2.3/2.9/61",
            "Rubble Road|A road of rubble winding around a small star|S0:1944 Xbelt/0.6/1.2/94 Xbelt/2.2/3.0/68",
            "Double Belt|Two belts of rock, an inner and an outer|S0:2259 Xbelt/0.8/1.2/76 Xbelt/2.1/2.8/50",
            "Gravel Sea|An endless sea of gravel and boulders|S0:2416 Xbelt/0.8/1.4/94 Xbelt/2.1/2.9/51",
            "Scree|Loose scree circles a dim, patient star|S0:1857 Xbelt/0.8/1.1/83 Xbelt/2.1/3.2/57",
            "Rockfall|Boulders tumble endlessly through this system|S0:2401 Xbelt/0.5/1.1/84 Xbelt/2.3/3.1/66",
            "Stone Rivers|Two rivers of stone flowing around their star|S0:2040 Xbelt/0.6/1.4/97 Xbelt/2.4/3.3/74",
            "Quarry|A quarry left by gravity, full of loose rock|S0:1765 Xbelt/0.6/1.2/61 Xbelt/2.1/2.9/80",
            "Broken Worlds|Worlds that broke apart and never came back together|S0:2369 Xbelt/0.5/1.2/99 Xbelt/2.2/3.0/70",
            "Pebble Ring|Countless pebbles in two wide rings|S0:2067 Xbelt/0.5/1.2/97 Xbelt/2.2/3.3/88",
            "Rubblestar|More rubble than star|S0:2354 Xbelt/0.5/1.2/61 Xbelt/2.0/3.1/57",
            "Grit|A gritty, dusty system of loose rock|S0:2244 Xbelt/0.6/1.2/91 Xbelt/2.3/3.2/69",
            "Shard Field|Shards of an old world circle in two bands|S0:2153 Xbelt/0.6/1.3/99 Xbelt/2.2/3.1/69",
            "Iron Gravel|Its belts are rich in iron|S0:1751 Xbelt/0.8/1.3/93 Xbelt/2.1/3.2/84",
            "Gravel Halo|A halo of gravel around a red dwarf|S0:2122 Xbelt/0.6/1.1/76 Xbelt/2.3/3.0/57",
            "Ghost Halo|A white dwarf in a halo of ice, with one great comet|S5:11673 Xoort/39/2.8/4.9 Xbigcomet/0.57/5.9/Wraith",
            "Phantom Comet|A huge comet swings past this ghostly little star|S5:10668 Xoort/48/2.5/4.1 Xbigcomet/0.43/5.9/Phantom",
            "Wraith|A faint white wraith of a star, haunted by comets|S5:10036 Xoort/33/2.6/4.8 Xbigcomet/0.52/5.9/Shade",
            "Spectre|A pale spectre with a cloud of icy followers|S5:11100 Xoort/45/2.3/4.4 Xbigcomet/0.44/6.0/Wraith",
            "Pale Visitor|One great comet visits again and again|S5:10001 Xoort/32/2.7/4.2 Xbigcomet/0.41/6.2/Phantom",
            "Lamp of Ice|An icy halo glowing around a hot white dwarf|S5:10121 Xoort/39/2.3/4.9 Xbigcomet/0.58/6.3/Phantom",
            "Haunt|Comets haunt this quiet remnant|S5:9061 Xoort/34/2.6/4.6 Xbigcomet/0.43/6.2/Haunt",
            "Shroud of Ice|Ice shrouds the remains of a sun|S5:9254 Xoort/44/2.7/5.0 Xbigcomet/0.6/6.9/Ghost",
            "Moon-White|A white dwarf with a great white comet|S5:11619 Xoort/31/2.5/4.5 Xbigcomet/0.48/5.8/Specter",
            "Ghostlight|Light from the dwarf makes its comets glow like ghosts|S5:10472 Xoort/50/2.3/4.4 Xbigcomet/0.51/6.7/Ghost",
            "Wisp Star|Wisps of ice drift around a small hot star|S5:11448 Xoort/48/2.5/4.9 Xbigcomet/0.46/6.3/Shade",
            "Fading Halo|A halo slowly fading into the dark|S5:11880 Xoort/43/2.5/4.6 Xbigcomet/0.46/6.6/Specter",
            "Spirit Ring|A ring of comets seen only by their tails|S5:9281 Xoort/43/2.6/4.3 Xbigcomet/0.51/6.6/Ghost",
            "Pale Lantern|A pale lantern ringed with frost|S5:10723 Xoort/32/2.3/4.4 Xbigcomet/0.47/6.8/Ghost",
            "Visitant|A great comet comes and goes around a remnant|S5:9190 Xoort/40/2.7/5.0 Xbigcomet/0.55/6.9/Phantom",
            "Old Ember|An old orange star, slowly cooling between the arms|S1:4747 P0.7:0.8:5 P1.3:1.4:1:m1 Xbelt/1.8/2.2/50",
            "Copper Sun|A copper-coloured star with scorched worlds|S1:5294 P0.7:0.4:5 P1.2:1.4:1:m1 Xbelt/1.8/2.2/50",
            "Amber Hearth|A warm amber star with dry, dusty worlds|S1:5445 P0.6:0.6:5 P1.1:0.9:1:m1 P2.6:11:7:m2",
            "Sunset Star|It looks like a sunset that never ends|S1:5457 P0.6:0.7:5 P1.2:1.2:1:m1 Xbelt/1.8/2.2/50",
            "Tawny Drift|A tawny star drifting quietly|S1:4086 P0.5:0.9:5 P1.1:1.6:1",
            "Dry Lantern|Its worlds are deserts, dry for billions of years|S1:4815 P0.5:0.8:5 P1.1:1.7:1",
            "Bronze Star|A bronze star and its bronze-coloured worlds|S1:4592 P0.6:0.7:5 P1.2:1.3:1:m1",
            "Glow Hollow|A warm glow in a hollow between the arms|S1:5215 P0.7:0.6:5 P1.3:1.1:1 Xbelt/1.8/2.2/50",
            "Sienna|A sienna-coloured star with a lava world close in|S1:3690 P0.7:0.7:5 P1.2:1.2:1",
            "Kiln|Its closest world is hot as a kiln|S1:4482 P0.6:0.7:5 P1.2:1.8:1",
            "Torchlight|Its light flickers on desert worlds|S1:3507 P0.7:1.0:5 P1.3:1.1:1 Xbelt/1.8/2.2/50",
            "Harvest Star|Its worlds glow gold in its light, but nothing grows|S1:5442 P0.5:0.7:5 P1.4:1.4:1:m1 Xbelt/1.8/2.2/50",
            "Ochre Hearth|An ochre star with a hearth of hot worlds|S1:5103 P0.7:0.9:5 P1.2:1.3:1:m1 Xbelt/1.8/2.2/50",
            "Dune Lantern|Dune worlds circle a gentle orange star|S1:3737 P0.5:0.8:5 P1.2:1.3:1 P2.6:12:7:m2",
            "Warmstone|Rocky worlds warmed by a patient star|S1:4724 P0.7:0.9:5 P1.2:1.1:1 Xbelt/1.8/2.2/50",
    };
    /** which sites are brown dwarfs (drawn a dull red) */
    static boolean brownSite(int v) {
        if (v == 0 || v == 1) return true;
        v -= 8;
        return v >= 0 && v < SITE_BROWN.length && SITE_BROWN[v] == 1;
    }

    /** which sites sit inside a dark dust cloud (the map tints them) */
    static boolean cloudSite(int v) {
        if (v == 4) return true;
        v -= 8;
        return v >= 0 && v < SITE_CLOUD.length && SITE_CLOUD[v] == 1;
    }

    private static final byte[] SITE_BROWN = {1,1,1,1,1,1,1,1,1,1,1,1,1,1,1,0,0,0,0,0,0,0,0,0,0,0,0,0,0,0,0,0,0,0,0,0,0,0,0,0,0,0,0,0,0,0,0,0,0,0,0,0,0,0,0,0,0,0,0,0,0,0,0,0,0,0,0,0,0,0,0,0,0,0,0,0,0,0,0,0,0,0,0,0,0,0,0,0,0,0,0,0,0,0,0,0,0,0,0,0,0,0,0,0,0,0,0,0,0,0,0,0,0,0,0,0,0,0,0,0,0,0,0,0,0,0,0,0,0,0,0,0,0,0,0,1,1,1,1,1,1,1,1,1,1,1,1,1,1,1,0,0,0,0,0,0,0,0,0,0,0,0,0,0,0,0,0,0,0,0,0,0,0,0,0,0,0,0,0,0,0,0,0,0,0,0,0,0,0,0,0,0,0,0,0,0,0,0,0,0,0,0,0,0,0,0,0,0,0,0,0,0,0,0,0,0,0,0,0,0,0,0,0,0,0,0,0,0,0,0,0,0,0,0,0,0,0,0,0,0,0,0,0,0,0,0,0,0,0,0,0,0,0,0,0,0,0,0,0,0,0,0,0,0,0,0,0,0,0,0,0,0,0,0,0,0,0,0,0,0,0,0,0,0,0,0,0,0,0,0,0,0,0,0,0,0,0,0,0,0};
    private static final byte[] SITE_CLOUD = {0,0,0,0,0,0,0,0,0,0,0,0,0,0,0,0,0,0,0,0,0,0,0,0,0,0,0,0,0,0,0,0,0,0,0,0,0,0,0,0,0,0,0,0,0,1,1,1,1,1,1,1,1,1,1,1,1,1,1,1,0,0,0,0,0,0,0,0,0,0,0,0,0,0,0,0,0,0,0,0,0,0,0,0,0,0,0,0,0,0,0,0,0,0,0,0,0,0,0,0,0,0,0,0,0,0,0,0,0,0,0,0,0,0,0,0,0,0,0,0,0,0,0,0,0,0,0,0,0,0,0,0,0,0,0,0,0,0,0,0,0,0,0,0,0,0,0,0,0,0,0,0,0,0,0,0,0,0,0,0,0,0,0,0,0,0,0,0,0,0,0,0,0,0,0,0,0,0,0,0,0,0,0,0,0,0,0,0,0,0,0,0,0,0,0,0,0,0,0,0,0,0,0,0,0,0,0,0,0,0,0,0,0,0,0,0,0,0,0,0,0,0,0,0,0,0,0,0,0,0,0,0,0,0,0,0,0,0,0,0,0,0,0,0,0,0,0,0,0,0,0,0,0,0,0,0,0,0,0,0,0,0,0,0,0,0,0,0,0,0,0,0,0,0,0,0,0,0,0,0,0,0,0,0,0,0,0,0,0,0,0,0,0,0,0,0,0,0,0,0};

    /** gen 7 galaxies pick from the first eight sites only (so their saves keep their sites) */
    static final int FIRST_SITES = 8;

    /** a few entries above have no spec (removed or merged): their layouts are below, kept separate for readability */
    static final String[][] PATCH = {
            {"Highland", "S2:15000 P0.6:1:1 P1.0:3:3:m1 P3.2:20:8:m2"},
            {"Driftwood", "S1:6600 P0.6:1:1 P1.0:3.5:2:m1 P2.6:16:8:m3"},
    };

    static final int UNIQUE_COUNT = 67; // per hundred (the third hundred adds as many again)
    /** galaxies of generation 4 use only the first hundred (so saves keep their systems) */
    static final int FIRST_HUNDRED = 100;
    /** galaxies of generation 5-6 use the first two hundred */
    static final int FIRST_TWO_HUNDRED = 200;

    static final String[] NAMES, DESCS, SPECS;

    static {
        int all = SYSTEMS.length + SITES.length;
        NAMES = new String[all];
        DESCS = new String[all];
        SPECS = new String[all];
        for (int i = 0; i < all; i++) {
            String[] f = (i < SYSTEMS.length ? SYSTEMS[i] : SITES[i - SYSTEMS.length]).split("\\|", -1);
            NAMES[i] = f[0];
            DESCS[i] = f[1];
            SPECS[i] = f.length > 2 ? f[2] : "";
            if (SPECS[i].isEmpty()) for (String[] p : PATCH) if (p[0].equals(f[0])) SPECS[i] = p[1];
        }
    }

    static int count() {
        return SYSTEMS.length;
    }

    static int uniqueIndex(String key) {
        for (int i = 0; i < UNIQUE.length; i++) if (UNIQUE[i][0].equals(key)) return i;
        throw new IllegalArgumentException("unknown unique " + key);
    }

    /** builds notable system k into st (st.special is set by the caller) */
    static void build(Galaxy.StarSys st, int k, Random r) {
        buildSpec(st, SPECS[k], r);
    }

    /** builds a system from a spec string (see SYSTEMS for the language) */
    /** a special moon's mass: a captured twin is a quarter of its world (up to 1.5), any other 0.03 */
    static double twinMass(String uMoon, double m) {
        return uMoon.startsWith("TWIN/") ? Math.min(m * 0.25, 1.5) : 0.03;
    }

    static void buildSpec(Galaxy.StarSys st, String spec, Random r) {
        String[] tok = spec.trim().split("\\s+");
        st.planets.clear();
        st.sStars.clear();
        st.m2 = 0;
        st.sep = 0;
        st.habitable = false;
        st.extras = null;
        // 1) stars
        for (String t : tok) {
            if (t.startsWith("S")) {
                String[] a = t.substring(1).split(":");
                st.kind = Integer.parseInt(a[0]);
                st.m1 = Double.parseDouble(a[1]);
            } else if (t.startsWith("B:")) {
                String[] a = t.substring(2).split(":");
                st.kind = Galaxy.K_BINARY;
                st.m1 = Double.parseDouble(a[0]);
                st.m2 = Double.parseDouble(a[1]);
                st.sep = Double.parseDouble(a[2]);
            }
        }
        st.color = Galaxy.kindColor(st);
        for (String t : tok) {
            if (!t.startsWith("C")) continue;
            String[] a = t.substring(1).split("@");
            Galaxy.Planet c = new Galaxy.Planet();
            c.m = Double.parseDouble(a[0]);
            c.a = Double.parseDouble(a[1]);
            c.color = Body.starColor(c.m);
            c.name = st.name + " " + (char) ('B' + st.sStars.size());
            st.sStars.add(c);
        }
        double hz = Galaxy.habitableZone(st); // no planets yet: the star's own zone
        double inner = Galaxy.innerOrbit(st) * 1.05;
        double M = st.totalMass(); // the central star(s) only
        // 2) planets
        char letter = 'b';
        double[] prevA = new double[1 + st.sStars.size()];
        double[] prevM = new double[1 + st.sStars.size()];
        for (String t : tok) {
            if (!t.startsWith("P")) continue;
            String[] a = t.substring(1).split(":");
            double f = Double.parseDouble(a[0]), m = Double.parseDouble(a[1]);
            int type = Integer.parseInt(a[2]);
            int host = -1, moons = 0;
            boolean rings = false;
            String uniq = null, uMoon = null, name = null;
            int color = 0;
            for (int i = 3; i < a.length; i++) {
                String o = a[i];
                if (o.isEmpty()) continue;
                switch (o.charAt(0)) {
                    case 'm': moons = Integer.parseInt(o.substring(1)); break;
                    case 'r': rings = true; break;
                    case 'g': uniq = o.substring(1); break;
                    case 'q': uMoon = o.substring(1); break;
                    case 'h': host = Integer.parseInt(o.substring(1)); break;
                    case 'n': name = o.substring(1).replace('_', ' '); break;
                    case 'c': color = (int) Long.parseLong(o.substring(1), 16); break;
                    default: break;
                }
            }
            double hostM = host >= 0 ? st.sStars.get(host).m : M;
            double dist;
            int slot = host + 1;
            if (host >= 0) {
                Galaxy.Planet cs = st.sStars.get(host);
                double hill = cs.a * Math.cbrt(cs.m / (3 * M));
                dist = Math.min(f, hill * 0.3);
                dist = Math.max(dist, Galaxy.genStarRadius(2, cs.m) * 3.2 + 8);
            } else {
                dist = Math.max(f * hz, inner);
                // never inside the star's tidal limit (SimView.tidalCheck), or the world is torn apart the moment the scene starts
                if (m >= 0.05 && M >= 30 * m) dist = Math.max(dist, 1.15 * 2.6 * Math.cbrt(M) * SimView.sizeOf(type, m) / Math.cbrt(m));
                // a world written with moons moves out (up to 3 times) until they fit inside 0.4 of its Hill sphere, rather than lose them
                int nm = moons + (uMoon != null ? 1 : 0);
                if (nm > 0) {
                    double room = 1.5 * SimView.sizeOf(type, m) * Math.pow(1.35, nm - 1), cap = dist * 3;
                    if (uMoon != null) { // a special moon's own size counts (a captured twin is nearly a world)
                        Galaxy.Moon tm = new Galaxy.Moon();
                        tm.type = Integer.parseInt(uMoon.split("/")[1]);
                        tm.m = twinMass(uMoon, m);
                        Body pb = new Body("t", 0, 0, 0, 0, m, 0, false).type(type);
                        room = Math.max(room, SimView.moonNeed(pb, tm) * 1.1 * Math.pow(1.35, nm - 1));
                    }
                    while (0.4 * dist * Math.cbrt(m / (3 * M)) < room && dist < cap) dist *= 1.04;
                }
            }
            // keep neighbours apart: at least 9 mutual Hill radii and 25% further out
            if (prevA[slot] > 0) {
                dist = Math.max(dist, prevA[slot] * 1.25);
                for (int g = 0; g < 200; g++) {
                    double rh = Math.cbrt((m + prevM[slot]) / (3 * hostM)) * (dist + prevA[slot]) / 2;
                    if (dist - prevA[slot] >= 9 * rh) break;
                    dist *= 1.03;
                }
            }
            prevA[slot] = dist;
            prevM[slot] = m;
            Galaxy.Planet p = new Galaxy.Planet();
            p.name = st.name + " " + (name != null ? name : String.valueOf(letter));
            if (name == null) letter++;
            p.a = dist;
            p.m = m;
            p.type = type;
            p.host = host;
            p.rings = rings;
            p.color = Body.planetColor(type, r);
            if (uniq != null) {
                int u = uniqueIndex(uniq);
                p.tag = Galaxy.TG_UNIQUE0 + u;
                if (!UNIQUE[u][4].isEmpty()) p.color = (int) Long.parseLong(UNIQUE[u][4], 16);
            }
            if (color != 0) p.color = color;
            // moons sit deep inside the Hill sphere, spaced outward
            double pr = 0.5 * Math.cbrt(m);
            double hill = dist * Math.cbrt(m / (3 * hostM));
            int total = moons + (uMoon != null ? 1 : 0);
            double d = pr * 2.6;
            String[] roman = {"I", "II", "III", "IV", "V", "VI"};
            for (int i = 0; i < total; i++) {
                if (d > hill * 0.4) break;
                boolean special = uMoon != null && i == 0;
                Galaxy.Moon mo = new Galaxy.Moon();
                mo.name = p.name + " " + roman[p.moons.size()];
                mo.d = d;
                if (special) {
                    String[] q = uMoon.split("/");
                    int u = uniqueIndex(q[0]);
                    mo.type = Integer.parseInt(q[1]);
                    mo.m = twinMass(uMoon, m);
                    mo.tag = Galaxy.TG_UNIQUE0 + u;
                    mo.color = UNIQUE[u][4].isEmpty() ? Body.planetColor(mo.type, r) : (int) Long.parseLong(UNIQUE[u][4], 16);
                    if (q[0].equals("TWIN")) mo.d = d = Math.min(Math.max(d, pr * 4.0), Math.max(d, hill * 0.28)); // a heavy twin stays deep in the Hill sphere
                } else {
                    mo.type = type == 7 || type == 8 ? (r.nextInt(3) == 0 ? 0 : 4) : 0;
                    mo.m = 0.004 + r.nextDouble() * 0.02;
                    mo.color = Body.planetColor(mo.type, r);
                }
                p.moons.add(mo);
                d *= 1.55;
            }
            if (type == 10) st.habitable = true;
            st.planets.add(p);
        }
        // 3) space objects: stored resolved (absolute distances, planet names) for the view to build
        StringBuilder ex = new StringBuilder();
        for (String t : tok) {
            if (!t.startsWith("X")) continue;
            String[] a = t.substring(1).split("/");
            String kind = a[0];
            if (ex.length() > 0) ex.append(';');
            switch (kind) {
                case "belt":
                case "dust":
                {
                    double b1 = Math.max(inner, Double.parseDouble(a[1]) * hz), b2 = Math.max(Double.parseDouble(a[2]) * hz, b1 * 1.2); // pushed out past the star's edge: keep it a band
                    ex.append(kind).append('/').append(b1).append('/').append(b2).append('/').append(a[3]);
                }
                    break;
                case "oort":
                    ex.append(kind).append('/').append(a[1]).append('/').append(Double.parseDouble(a[2]) * hz).append('/').append(Double.parseDouble(a[3]) * hz);
                    break;
                case "starswarm":
                    ex.append(kind).append('/').append(Double.parseDouble(a[1]) * hz).append('/').append(a[2]);
                    break;
                case "comets":
                    ex.append(kind).append('/').append(a[1]).append('/').append(Math.max(inner, Double.parseDouble(a[2]) * hz)).append('/').append(Double.parseDouble(a[3]) * hz);
                    break;
                case "bigcomet":
                    ex.append(kind).append('/').append(Math.max(inner, Double.parseDouble(a[1]) * hz)).append('/').append(Double.parseDouble(a[2]) * hz).append('/').append(st.name).append(' ').append(a[3]);
                    break;
                case "rogue": {
                    double outer = 0;
                    for (Galaxy.Planet p : st.planets) if (p.host < 0) outer = Math.max(outer, p.a);
                    double e = Double.parseDouble(a[2]);
                    double sa = Math.max(Double.parseDouble(a[1]) * hz, outer * 1.6 / (1 - e)); // perihelion stays outside the planets
                    ex.append(kind).append('/').append(sa).append('/').append(e).append('/').append(a[3]).append('/').append(a[4]).append('/').append(st.name).append(' ').append(a[5]);
                    break;
                }
                default: { // ring / troj / swarm around planet p<i>
                    int pi = Integer.parseInt(a[1].substring(1));
                    ex.append(kind).append('/').append(st.planets.get(pi).name).append('/').append(a[2]);
                    break;
                }
            }
        }
        st.extras = ex.length() > 0 ? ex.toString() : null;
        if (st.extras == null || !st.extras.contains("belt/")) Galaxy.addBelt(st); // its own worlds can still hold an ordinary belt
    }

    private static double sumComp(Galaxy.StarSys st) {
        double s = 0;
        for (Galaxy.Planet p : st.sStars) s += p.m;
        return s;
    }
}
