package net.notaglitch.SolarSim;

import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Immutable catalog of all 120 SolarSim Civ achievements (1 platinum + 70 base + 25 Groundwork + 24 Antimatter Frontier).
 * Generated from achievements-catalog.json so IDs, titles, descriptions, secret flags, and icon keys stay 1:1 with the website.
 */
public final class AchievementCatalog {
    public enum Pack { PLATINUM, BASE, GROUNDWORK, ANTIMATTER }
    public enum Mode { ALL, SP, COOP, VS }

    public static final String PLATINUM_ID = "solarsim:platinum";
    public static final String SECRET_ICON_KEY = "secret_locked";
    public static final int BASE_COUNT = 70;
    public static final int TOTAL_COUNT = 120;
    public static final String SECRET_TITLE = "Secret Achievement";
    public static final String SECRET_DESC = "Keep playing to discover how to unlock this achievement.";

    public static final class Entry {
        public final String id;
        public final String iconKey;
        public final String title;
        public final String description;
        public final Pack pack;
        public final Mode mode;
        public final boolean secret;
        public final boolean conditional;
        public final int progressTarget;

        Entry(String id, String iconKey, String title, String description,
              Pack pack, Mode mode, boolean secret, boolean conditional, int progressTarget) {
            this.id = id;
            this.iconKey = iconKey;
            this.title = title;
            this.description = description;
            this.pack = pack;
            this.mode = mode;
            this.secret = secret;
            this.conditional = conditional;
            this.progressTarget = progressTarget;
        }

        public String displayTitle(boolean unlocked) {
            return (secret && !unlocked) ? SECRET_TITLE : title;
        }

        public String displayDescription(boolean unlocked) {
            return (secret && !unlocked) ? SECRET_DESC : description;
        }

        public String displayIconKey(boolean unlocked) {
            return (secret && !unlocked) ? SECRET_ICON_KEY : iconKey;
        }
    }

    private static final List<Entry> ALL;
    private static final Map<String, Entry> BY_ID;

    static {
        List<Entry> list = new ArrayList<>(120);
        list.add(new Entry("solarsim:platinum", "solarsim_platinum", "Master of the Cosmos", "Unlock all 70 base-game achievements across Singleplayer, Co-op, and VS on this platform.", Pack.PLATINUM, Mode.ALL, false, false, 70));
        list.add(new Entry("solarsim:sp.orbit", "solarsim_sp_orbit", "One Small Step", "Place a station into stable orbit.", Pack.BASE, Mode.SP, false, false, 1));
        list.add(new Entry("solarsim:sp.moon_miner", "solarsim_sp_moon_miner", "Moon Miner", "Establish the first extraterrestrial mining rig.", Pack.BASE, Mode.SP, false, false, 1));
        list.add(new Entry("solarsim:sp.research", "solarsim_sp_research", "Eureka!", "Research the first standard technology.", Pack.BASE, Mode.SP, false, false, 1));
        list.add(new Entry("solarsim:sp.home_setup", "solarsim_sp_home_setup", "Home Sweet Home", "Complete the home system setup goal.", Pack.BASE, Mode.SP, false, false, 1));
        list.add(new Entry("solarsim:sp.second_planet", "solarsim_sp_second_planet", "Another Home", "Settle a second planet.", Pack.BASE, Mode.SP, false, false, 2));
        list.add(new Entry("solarsim:sp.spaceport", "solarsim_sp_spaceport", "Port Authority", "Establish a spaceport away from the homeworld.", Pack.BASE, Mode.SP, false, false, 1));
        list.add(new Entry("solarsim:sp.manual_transfer", "solarsim_sp_manual_transfer", "Master of Orbits", "Manually complete a successful interplanetary orbital transfer.", Pack.BASE, Mode.SP, false, false, 1));
        list.add(new Entry("solarsim:sp.jump_drive", "solarsim_sp_jump_drive", "Faster Than Light", "Research Jump Drive.", Pack.BASE, Mode.SP, false, false, 1));
        list.add(new Entry("solarsim:sp.interstellar_colony", "solarsim_sp_interstellar_colony", "Beyond the Heliosphere", "Establish a colony outside the home system.", Pack.BASE, Mode.SP, false, false, 1));
        list.add(new Entry("solarsim:sp.four_systems", "solarsim_sp_four_systems", "Galactic Neighborhood", "Maintain colonies in four star systems simultaneously.", Pack.BASE, Mode.SP, false, false, 4));
        list.add(new Entry("solarsim:sp.rival_contact", "solarsim_sp_rival_contact", "We Are Not Alone", "Establish contact with an AI rival civilization.", Pack.BASE, Mode.SP, false, false, 1));
        list.add(new Entry("solarsim:sp.trade_pact", "solarsim_sp_trade_pact", "Interstellar Commerce", "Establish a trade pact with an AI civilization.", Pack.BASE, Mode.SP, false, false, 1));
        list.add(new Entry("solarsim:sp.diplomacy", "solarsim_sp_diplomacy", "The Diplomat", "Maintain peaceful agreements with three distinct AI civilizations.", Pack.BASE, Mode.SP, false, false, 3));
        list.add(new Entry("solarsim:sp.demand", "solarsim_sp_demand", "Terms and Conditions", "Successfully negotiate a rival demand.", Pack.BASE, Mode.SP, false, false, 1));
        list.add(new Entry("solarsim:sp.shipment", "solarsim_sp_shipment", "Special Delivery", "Successfully deliver resources between star systems.", Pack.BASE, Mode.SP, false, false, 1));
        list.add(new Entry("solarsim:sp.population_2b", "solarsim_sp_population_2b", "Two Billion Souls", "Reach a population of 2 billion.", Pack.BASE, Mode.SP, false, false, 2000));
        list.add(new Entry("solarsim:sp.population_5b", "solarsim_sp_population_5b", "Worlds of Plenty", "Reach a population of 5 billion.", Pack.BASE, Mode.SP, false, false, 5000));
        list.add(new Entry("solarsim:sp.population_10b", "solarsim_sp_population_10b", "Ten Billion Dreams", "Reach a population of 10 billion.", Pack.BASE, Mode.SP, false, false, 10000));
        list.add(new Entry("solarsim:sp.ring_habitat", "solarsim_sp_ring_habitat", "Ring of Life", "Construct an operational Ring Habitat.", Pack.BASE, Mode.SP, false, false, 1));
        list.add(new Entry("solarsim:sp.terraform", "solarsim_sp_terraform", "A World Reborn", "Construct an operational Terraforming Array.", Pack.BASE, Mode.SP, false, false, 1));
        list.add(new Entry("solarsim:sp.dyson", "solarsim_sp_dyson", "Bottling a Star", "Construct an operational Dyson Collector.", Pack.BASE, Mode.SP, false, false, 1));
        list.add(new Entry("solarsim:sp.visit_50", "solarsim_sp_visit_50", "Cosmic Cartographer", "Physically visit 50 distinct star systems in one galaxy.", Pack.BASE, Mode.SP, false, false, 50));
        list.add(new Entry("solarsim:sp.technology_master", "solarsim_sp_technology_master", "The Sum of All Knowledge", "Complete every standard technology and its upgrades.", Pack.BASE, Mode.SP, false, false, 1));
        list.add(new Entry("solarsim:sp.ascension", "solarsim_sp_ascension", "Ascension", "Activate the Ascension Gate.", Pack.BASE, Mode.SP, false, false, 1));
        list.add(new Entry("solarsim:sp.pacifist", "solarsim_sp_pacifist", "The Pacifist", "Achieve ascension without ever declaring war or subjugating another civilization during the run.", Pack.BASE, Mode.SP, true, false, 1));
        list.add(new Entry("solarsim:coop.play", "solarsim_coop_play", "Better Together", "Participate in an active co-op game with another real player.", Pack.BASE, Mode.COOP, false, false, 1));
        list.add(new Entry("solarsim:coop.founders", "solarsim_coop_founders", "Founding Partners", "Begin a new civilization with another player.", Pack.BASE, Mode.COOP, false, false, 1));
        list.add(new Entry("solarsim:coop.research", "solarsim_coop_research", "Shared Knowledge", "Complete research initiated by two distinct players.", Pack.BASE, Mode.COOP, false, false, 2));
        list.add(new Entry("solarsim:coop.launches", "solarsim_coop_launches", "Mission Control", "Two distinct players successfully launch separate spacecraft.", Pack.BASE, Mode.COOP, false, false, 2));
        list.add(new Entry("solarsim:coop.second_planet", "solarsim_coop_second_planet", "Our Second Home", "Establish a second planetary colony together.", Pack.BASE, Mode.COOP, false, false, 2));
        list.add(new Entry("solarsim:coop.home_setup", "solarsim_coop_home_setup", "Teamwork Makes the Dream Work", "Complete the home system setup goal together.", Pack.BASE, Mode.COOP, false, false, 1));
        list.add(new Entry("solarsim:coop.roles", "solarsim_coop_roles", "Divide and Conquer", "Three distinct players perform different productive gameplay actions.", Pack.BASE, Mode.COOP, false, false, 3));
        list.add(new Entry("solarsim:coop.interstellar_colony", "solarsim_coop_interstellar_colony", "Our Place in the Universe", "Establish an interstellar colony together.", Pack.BASE, Mode.COOP, false, false, 1));
        list.add(new Entry("solarsim:coop.exploration", "solarsim_coop_exploration", "The Expedition", "Two players personally direct successful exploration of different star systems.", Pack.BASE, Mode.COOP, false, false, 2));
        list.add(new Entry("solarsim:coop.supply_network", "solarsim_coop_supply_network", "Galactic Supply Network", "Maintain active supply connections between five distinct star systems.", Pack.BASE, Mode.COOP, false, false, 5));
        list.add(new Entry("solarsim:coop.deliveries_100", "solarsim_coop_deliveries_100", "Working Together", "Complete 100 successful supply deliveries together.", Pack.BASE, Mode.COOP, false, false, 100));
        list.add(new Entry("solarsim:coop.defense", "solarsim_coop_defense", "Safety in Numbers", "Successfully defend a shared colony from an AI civilization.", Pack.BASE, Mode.COOP, false, false, 1));
        list.add(new Entry("solarsim:coop.supply_front", "solarsim_coop_supply_front", "Hold the Line", "Complete the wartime supply goal together.", Pack.BASE, Mode.COOP, false, false, 1));
        list.add(new Entry("solarsim:coop.peace", "solarsim_coop_peace", "One Voice", "Establish peace with an AI rival after a shared war.", Pack.BASE, Mode.COOP, false, false, 1));
        list.add(new Entry("solarsim:coop.population_10b", "solarsim_coop_population_10b", "A Growing Family", "Reach a shared population of 10 billion.", Pack.BASE, Mode.COOP, false, false, 10000));
        list.add(new Entry("solarsim:coop.dyson", "solarsim_coop_dyson", "Stellar Engineers", "Construct an operational Dyson Collector together.", Pack.BASE, Mode.COOP, false, false, 1));
        list.add(new Entry("solarsim:coop.technology_branch", "solarsim_coop_technology_branch", "Research Collective", "Fully research a standard technology branch together.", Pack.BASE, Mode.COOP, false, false, 1));
        list.add(new Entry("solarsim:coop.systems_25", "solarsim_coop_systems_25", "Galactic Partnership", "Maintain colonies in 25 star systems simultaneously.", Pack.BASE, Mode.COOP, false, false, 25));
        list.add(new Entry("solarsim:coop.ascension", "solarsim_coop_ascension", "Together We Ascend", "Activate the Ascension Gate in multiplayer co-op.", Pack.BASE, Mode.COOP, false, false, 1));
        list.add(new Entry("solarsim:coop.founders_ascend", "solarsim_coop_founders_ascend", "United From the Beginning", "Ascend with the original founding players having participated from the beginning through victory.", Pack.BASE, Mode.COOP, true, false, 1));
        list.add(new Entry("solarsim:vs.join", "solarsim_vs_join", "A Galaxy of Rivals", "Join an eligible multiplayer VS galaxy.", Pack.BASE, Mode.VS, false, false, 1));
        list.add(new Entry("solarsim:vs.sovereignty", "solarsim_vs_sovereignty", "Sovereignty", "Establish an independent civilization.", Pack.BASE, Mode.VS, false, false, 1));
        list.add(new Entry("solarsim:vs.nearby_spawn", "solarsim_vs_nearby_spawn", "Galactic Neighbors", "Successfully use the consenting nearby-friend spawn feature.", Pack.BASE, Mode.VS, false, false, 1));
        list.add(new Entry("solarsim:vs.expansion", "solarsim_vs_expansion", "First Expansion", "Colonize a second star system.", Pack.BASE, Mode.VS, false, false, 2));
        list.add(new Entry("solarsim:vs.contact", "solarsim_vs_contact", "First Contact", "Discover another player's civilization.", Pack.BASE, Mode.VS, false, false, 1));
        list.add(new Entry("solarsim:vs.alliance", "solarsim_vs_alliance", "A United Front", "Form an alliance with another player.", Pack.BASE, Mode.VS, false, false, 1));
        list.add(new Entry("solarsim:vs.shared_charts", "solarsim_vs_shared_charts", "Open Borders", "Establish a shared star charts agreement with another player.", Pack.BASE, Mode.VS, false, false, 1));
        list.add(new Entry("solarsim:vs.three_allies", "solarsim_vs_three_allies", "Strength in Numbers", "Be allied with three distinct player civilizations simultaneously.", Pack.BASE, Mode.VS, false, false, 3));
        list.add(new Entry("solarsim:vs.map_rival", "solarsim_vs_map_rival", "Galactic Intelligence", "Successfully use the map-territory reconnaissance mechanic on another player.", Pack.BASE, Mode.VS, false, false, 1));
        list.add(new Entry("solarsim:vs.systems_10", "solarsim_vs_systems_10", "Territorial Ambitions", "Maintain control of 10 star systems.", Pack.BASE, Mode.VS, false, false, 10));
        list.add(new Entry("solarsim:vs.credits_1m", "solarsim_vs_credits_1m", "Economic Superpower", "Accumulate 1 million credits in one's own civilization.", Pack.BASE, Mode.VS, false, false, 1000000));
        list.add(new Entry("solarsim:vs.population_25b", "solarsim_vs_population_25b", "Galactic Metropolis", "Reach a population of 25 billion.", Pack.BASE, Mode.VS, false, false, 25000));
        list.add(new Entry("solarsim:vs.ascendant_age", "solarsim_vs_ascendant_age", "Technological Supremacy", "Reach the Ascendant Age.", Pack.BASE, Mode.VS, false, false, 1));
        list.add(new Entry("solarsim:vs.defense_platforms", "solarsim_vs_defense_platforms", "Guardian of the Empire", "Operate defence platforms around five distinct colonized worlds.", Pack.BASE, Mode.VS, false, false, 5));
        list.add(new Entry("solarsim:vs.capture", "solarsim_vs_capture", "The Art of War", "Successfully capture a colony belonging to another player.", Pack.BASE, Mode.VS, false, false, 1));
        list.add(new Entry("solarsim:vs.defend", "solarsim_vs_defend", "Not Today", "Successfully defend a colony against another player's attack.", Pack.BASE, Mode.VS, false, false, 1));
        list.add(new Entry("solarsim:vs.survive_war", "solarsim_vs_survive_war", "Never Surrender", "Survive and conclude a genuine player war without losing the homeworld.", Pack.BASE, Mode.VS, false, false, 1));
        list.add(new Entry("solarsim:vs.supply_front", "solarsim_vs_supply_front", "War Machine", "Maintain a steadily supplied war front against another player.", Pack.BASE, Mode.VS, false, false, 1));
        list.add(new Entry("solarsim:vs.recapture", "solarsim_vs_recapture", "Reclaim What Was Lost", "Recapture a colony previously lost to another player.", Pack.BASE, Mode.VS, true, false, 1));
        list.add(new Entry("solarsim:vs.peace", "solarsim_vs_peace", "Peace in Our Time", "Negotiate peace with another player following a genuine war.", Pack.BASE, Mode.VS, false, false, 1));
        list.add(new Entry("solarsim:vs.alliance_365", "solarsim_vs_alliance_365", "Lasting Friendship", "Maintain the same player alliance for 365 eligible in-game days.", Pack.BASE, Mode.VS, false, false, 365));
        list.add(new Entry("solarsim:vs.coalition_50", "solarsim_vs_coalition_50", "Galactic Coalition", "Maintain an alliance whose members collectively control 50 distinct star systems.", Pack.BASE, Mode.VS, false, false, 50));
        list.add(new Entry("solarsim:vs.peaceful_25", "solarsim_vs_peaceful_25", "A Peaceful Power", "Maintain 25 colonized star systems without declaring war on another player during the run.", Pack.BASE, Mode.VS, false, false, 25));
        list.add(new Entry("solarsim:vs.ascension", "solarsim_vs_ascension", "Ascendant Empire", "Activate one's own Ascension Gate in VS.", Pack.BASE, Mode.VS, false, false, 1));
        list.add(new Entry("solarsim:vs.peaceful_ascension", "solarsim_vs_peaceful_ascension", "The Peaceful Ascendant", "Achieve ascension without declaring war on another player during the run.", Pack.BASE, Mode.VS, true, false, 1));
        list.add(new Entry("groundwork:sp.first_settlement", "groundwork_sp_first_settlement", "Humble Beginnings", "Establish the first Stone Age settlement.", Pack.GROUNDWORK, Mode.SP, false, false, 1));
        list.add(new Entry("groundwork:sp.copper", "groundwork_sp_copper", "The First Metal", "Reach the Copper Age.", Pack.GROUNDWORK, Mode.SP, false, false, 1));
        list.add(new Entry("groundwork:sp.bronze", "groundwork_sp_bronze", "Written History", "Reach the Bronze Age.", Pack.GROUNDWORK, Mode.SP, false, false, 1));
        list.add(new Entry("groundwork:sp.iron", "groundwork_sp_iron", "An Age of Iron", "Reach the Iron Age.", Pack.GROUNDWORK, Mode.SP, false, false, 1));
        list.add(new Entry("groundwork:sp.ancient", "groundwork_sp_ancient", "Wonders of Antiquity", "Reach the Ancient Age.", Pack.GROUNDWORK, Mode.SP, false, false, 1));
        list.add(new Entry("groundwork:sp.medieval", "groundwork_sp_medieval", "The Age of Kingdoms", "Reach the Medieval Age.", Pack.GROUNDWORK, Mode.SP, false, false, 1));
        list.add(new Entry("groundwork:sp.early_modern", "groundwork_sp_early_modern", "A New World", "Reach the Early Modern Age.", Pack.GROUNDWORK, Mode.SP, false, false, 1));
        list.add(new Entry("groundwork:sp.modern", "groundwork_sp_modern", "The Industrial Revolution", "Reach the Modern Age.", Pack.GROUNDWORK, Mode.SP, false, false, 1));
        list.add(new Entry("groundwork:sp.tribe_contact", "groundwork_sp_tribe_contact", "We Are Not Alone", "Discover a neighboring homeworld tribe.", Pack.GROUNDWORK, Mode.SP, false, false, 1));
        list.add(new Entry("groundwork:sp.shared_ages", "groundwork_sp_shared_ages", "Friends Through the Ages", "Share technological ages with another tribe.", Pack.GROUNDWORK, Mode.SP, false, false, 1));
        list.add(new Entry("groundwork:sp.tech_hint", "groundwork_sp_tech_hint", "Wisdom of Others", "Research a technology discounted by tribal knowledge.", Pack.GROUNDWORK, Mode.SP, false, false, 1));
        list.add(new Entry("groundwork:sp.all_tribes", "groundwork_sp_all_tribes", "United Under One Sky", "Ally with all three neighboring tribes simultaneously.", Pack.GROUNDWORK, Mode.SP, false, false, 3));
        list.add(new Entry("groundwork:sp.wonder", "groundwork_sp_wonder", "A Monument to History", "Complete a pyramid or historical wonder.", Pack.GROUNDWORK, Mode.SP, false, false, 1));
        list.add(new Entry("groundwork:sp.planetary", "groundwork_sp_planetary", "From Dust to Stars", "Complete all eight pre-space ages and enter the Planetary Age.", Pack.GROUNDWORK, Mode.SP, false, false, 8));
        list.add(new Entry("groundwork:sp.ascension", "groundwork_sp_ascension", "From Nothing to Everything", "Start in the Stone Age and ascend in the same civilization.", Pack.GROUNDWORK, Mode.SP, true, false, 1));
        list.add(new Entry("groundwork:coop.start", "groundwork_coop_start", "A Shared Beginning", "Start a Stone Age civilization together.", Pack.GROUNDWORK, Mode.COOP, false, false, 1));
        list.add(new Entry("groundwork:coop.wonder", "groundwork_coop_wonder", "Builders of History", "Collaboratively construct a historical wonder.", Pack.GROUNDWORK, Mode.COOP, false, false, 1));
        list.add(new Entry("groundwork:coop.plague", "groundwork_coop_plague", "An Enduring Society", "Survive and resolve a plague together.", Pack.GROUNDWORK, Mode.COOP, false, false, 1));
        list.add(new Entry("groundwork:coop.planetary", "groundwork_coop_planetary", "Through Every Age", "Complete all eight pre-space ages together.", Pack.GROUNDWORK, Mode.COOP, false, false, 8));
        list.add(new Entry("groundwork:coop.ascension", "groundwork_coop_ascension", "The Longest Journey", "Progress from the Stone Age to ascension together.", Pack.GROUNDWORK, Mode.COOP, true, false, 1));
        list.add(new Entry("groundwork:vs.start", "groundwork_vs_start", "Independent Origins", "Establish an independent Stone Age civilization in VS.", Pack.GROUNDWORK, Mode.VS, false, false, 1));
        list.add(new Entry("groundwork:vs.legacy", "groundwork_vs_legacy", "A Legacy of Your Own", "Enter the Planetary Age with a historical wonder's legacy bonus.", Pack.GROUNDWORK, Mode.VS, false, false, 1));
        list.add(new Entry("groundwork:vs.first_planetary", "groundwork_vs_first_planetary", "Ahead of Our Time", "Be first to reach the Planetary Age in an eligible fresh VS galaxy.", Pack.GROUNDWORK, Mode.VS, false, false, 1));
        list.add(new Entry("groundwork:vs.planetary", "groundwork_vs_planetary", "Through the Ages", "Complete all eight pre-space ages in VS.", Pack.GROUNDWORK, Mode.VS, false, false, 8));
        list.add(new Entry("groundwork:vs.ascension", "groundwork_vs_ascension", "From Tribe to Superpower", "Start in the Stone Age and achieve ascension in VS.", Pack.GROUNDWORK, Mode.VS, false, false, 1));
        list.add(new Entry("official.antimatter_frontier:sp.drives", "official_antimatter_frontier_sp_drives", "Beyond Conventional Physics", "Research Antimatter Drives through normal progression.", Pack.ANTIMATTER, Mode.SP, false, false, 1));
        list.add(new Entry("official.antimatter_frontier:sp.synthesis", "official_antimatter_frontier_sp_synthesis", "Matter Meets Antimatter", "Research Positron Synthesis.", Pack.ANTIMATTER, Mode.SP, false, false, 1));
        list.add(new Entry("official.antimatter_frontier:sp.ring", "official_antimatter_frontier_sp_ring", "Controlled Annihilation", "Complete an operational Containment Ring.", Pack.ANTIMATTER, Mode.SP, false, false, 1));
        list.add(new Entry("official.antimatter_frontier:sp.produced", "official_antimatter_frontier_sp_produced", "A Spark of Nothing", "Produce a positive quantity of antimatter via reactor production.", Pack.ANTIMATTER, Mode.SP, false, false, 1));
        list.add(new Entry("official.antimatter_frontier:sp.cruiser", "official_antimatter_frontier_sp_cruiser", "Frontier Vessel", "Successfully launch and operate an Antimatter Cruiser.", Pack.ANTIMATTER, Mode.SP, false, false, 1));
        list.add(new Entry("official.antimatter_frontier:sp.first_trap", "official_antimatter_frontier_sp_first_trap", "The First Trap", "Complete The First Trap quest, including its final choice.", Pack.ANTIMATTER, Mode.SP, false, false, 1));
        list.add(new Entry("official.antimatter_frontier:sp.null_signal", "official_antimatter_frontier_sp_null_signal", "Something Is Listening", "Complete The Null Signal quest.", Pack.ANTIMATTER, Mode.SP, true, false, 1));
        list.add(new Entry("official.antimatter_frontier:sp.prepared", "official_antimatter_frontier_sp_prepared", "Ready for the Null", "Meet the six-warship goal before The Null Signal's 90-day preparation deadline.", Pack.ANTIMATTER, Mode.SP, false, false, 6));
        list.add(new Entry("official.antimatter_frontier:sp.scholar", "official_antimatter_frontier_sp_scholar", "Master of the Frontier", "Research all twelve add-on technologies in one eligible run.", Pack.ANTIMATTER, Mode.SP, false, false, 12));
        list.add(new Entry("official.antimatter_frontier:sp.crystalline", "official_antimatter_frontier_sp_crystalline", "Crystalline Ascension", "Ascend as the Crystalline species in an eligible non-First-Light scenario.", Pack.ANTIMATTER, Mode.SP, false, false, 1));
        list.add(new Entry("official.antimatter_frontier:sp.first_light", "official_antimatter_frontier_sp_first_light", "First Light", "Win the official First Light scenario by satisfying its victory conditions before defeat.", Pack.ANTIMATTER, Mode.SP, false, false, 1));
        list.add(new Entry("official.antimatter_frontier:sp.crystal_age", "official_antimatter_frontier_sp_crystal_age", "The Crystal Age", "Win the official Crystal Age scenario via ascension.", Pack.ANTIMATTER, Mode.SP, false, false, 1));
        list.add(new Entry("official.antimatter_frontier:coop.ring", "official_antimatter_frontier_coop_ring", "A Shared Containment", "Construct an operational Containment Ring together.", Pack.ANTIMATTER, Mode.COOP, false, false, 1));
        list.add(new Entry("official.antimatter_frontier:coop.stockpile_300", "official_antimatter_frontier_coop_stockpile_300", "The Great Stockpile", "Hold 300 antimatter in the shared civilization.", Pack.ANTIMATTER, Mode.COOP, false, false, 300));
        list.add(new Entry("official.antimatter_frontier:coop.stable_reactors", "official_antimatter_frontier_coop_stable_reactors", "Keeping It Together", "Sustain 30 in-game days of active antimatter production without any reactor breach.", Pack.ANTIMATTER, Mode.COOP, false, false, 30));
        list.add(new Entry("official.antimatter_frontier:coop.quest", "official_antimatter_frontier_coop_quest", "Into the Unknown", "Complete The Null Signal with eligible participating players.", Pack.ANTIMATTER, Mode.COOP, false, false, 1));
        list.add(new Entry("official.antimatter_frontier:coop.first_light", "official_antimatter_frontier_coop_first_light", "Shared First Light", "Win First Light together.", Pack.ANTIMATTER, Mode.COOP, false, false, 1));
        list.add(new Entry("official.antimatter_frontier:coop.crystal_age", "official_antimatter_frontier_coop_crystal_age", "Crystalline Collective", "Win Crystal Age together.", Pack.ANTIMATTER, Mode.COOP, false, false, 1));
        list.add(new Entry("official.antimatter_frontier:vs.synthesis", "official_antimatter_frontier_vs_synthesis", "A New Kind of Power", "Research Positron Synthesis in one's own VS civilization.", Pack.ANTIMATTER, Mode.VS, false, true, 1));
        list.add(new Entry("official.antimatter_frontier:vs.ring", "official_antimatter_frontier_vs_ring", "Independent Containment", "Construct an operational Containment Ring in one's own territory.", Pack.ANTIMATTER, Mode.VS, false, true, 1));
        list.add(new Entry("official.antimatter_frontier:vs.stockpile_300", "official_antimatter_frontier_vs_stockpile_300", "Antimatter Superpower", "Hold 300 antimatter in one's own civilization.", Pack.ANTIMATTER, Mode.VS, false, true, 300));
        list.add(new Entry("official.antimatter_frontier:vs.cruiser", "official_antimatter_frontier_vs_cruiser", "Frontier Vanguard", "Successfully launch and operate an owned Antimatter Cruiser.", Pack.ANTIMATTER, Mode.VS, false, true, 1));
        list.add(new Entry("official.antimatter_frontier:vs.tech_master", "official_antimatter_frontier_vs_tech_master", "Knowledge Is Power", "Research all twelve add-on technologies in one's own civilization.", Pack.ANTIMATTER, Mode.VS, false, true, 12));
        list.add(new Entry("official.antimatter_frontier:vs.ascension", "official_antimatter_frontier_vs_ascension", "The Crystalline Empire", "Activate one's own Ascension Gate as Crystalline in an eligible VS galaxy.", Pack.ANTIMATTER, Mode.VS, false, true, 1));
        ALL = Collections.unmodifiableList(list);
        Map<String, Entry> map = new LinkedHashMap<>(list.size() * 2);
        for (Entry e : list) map.put(e.id, e);
        BY_ID = Collections.unmodifiableMap(map);
    }

    private AchievementCatalog() {}

    public static List<Entry> all() {
        return ALL;
    }

    public static Entry byId(String id) {
        return id == null ? null : BY_ID.get(id);
    }

    public static Entry byNormalizedKey(String normalizedKey) {
        if (normalizedKey == null || normalizedKey.isEmpty()) return null;
        String needle = normalizedKey.trim().toLowerCase(java.util.Locale.ROOT);
        for (Entry e : ALL) {
            if (e.iconKey.equalsIgnoreCase(needle) || PlatformServices.normalizeKey(e.id).equals(needle)) {
                return e;
            }
        }
        return null;
    }

    public static Entry byTitle(String title) {
        if (title == null || title.isEmpty()) return null;
        String needle = title.trim();
        for (Entry e : ALL) {
            if (e.title.equalsIgnoreCase(needle)) return e;
        }
        return null;
    }

    public static List<Entry> byPackAndMode(Pack pack, Mode mode) {
        List<Entry> out = new ArrayList<>();
        for (Entry e : ALL) {
            if (pack != null && e.pack != pack) continue;
            if (mode != null && e.mode != mode) continue;
            out.add(e);
        }
        return out;
    }

    public static List<Entry> byTab(int tab) {
        // 0: All (120), 1: SP (25 base), 2: Co-op (20 base), 3: VS (25 base), 4: Groundwork (25), 5: Antimatter (24)
        switch (tab) {
            case 1: return byPackAndMode(Pack.BASE, Mode.SP);
            case 2: return byPackAndMode(Pack.BASE, Mode.COOP);
            case 3: return byPackAndMode(Pack.BASE, Mode.VS);
            case 4: return byPackAndMode(Pack.GROUNDWORK, null);
            case 5: return byPackAndMode(Pack.ANTIMATTER, null);
            default: return ALL;
        }
    }
}
