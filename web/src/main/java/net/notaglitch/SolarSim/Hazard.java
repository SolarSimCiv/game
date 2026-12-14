package net.notaglitch.SolarSim;
import net.notaglitch.SolarSim.JavaRandom;
// Original game hazard generation definitions and method.
final class Hazard {

    private Hazard() {
    }

    static final int MAGNETAR = 0, FLARE = 1;
    /** a magnetar's dead zone, in unscaled galaxy units */
    static final double FIELD = 45;

    static final String[] NAMES = {"Magnetar", "Flare Star", "Pulsar Graveyard", "Wolf-Rayet Star", "X-ray Binary", "Luminous Blue Variable",
            "Cataclysmic Variable", "Buried Protostar", "Carbon Star", "Shattered System", "Hypergiant", "Twin Furnace"};
    static final String[] DESCS = {
            "A neutron star whose magnetic field, a thousand trillion times Earth's, burns out every circuit nearby",
            "A restless red dwarf that throws out flares many times a day. Its scorched worlds are rich in metals",
            "A spinning pulsar sweeps its beams over the cinders of the worlds that survived its supernova",
            "A blazing star shedding its outer layers in a hurricane wind. Its giants are thick with fuel and exotic isotopes",
            "A black hole tearing a companion star apart. The infall glows hot enough to strip any hull, but the debris is priceless",
            "A giant star on the edge of tearing itself apart, wrapped in the shells of its past outbursts",
            "A white dwarf steals gas from a neighbour until it flashes into a nova. Between blasts, its worlds are open for mining",
            "A newborn star still buried in its dusty cocoon, blasting out jets of gas. Its forming giants are full of fuel",
            "A swollen red giant puffing out soot. Diamond rain falls on its worlds",
            "Worlds smashed to rubble by a passing star. Rich in ore, but the rubble never stops moving",
            "One of the largest stars in the galaxy, close to going supernova. Its radiation boils anything that lingers",
            "Two hot giants locked in a close dance, their winds colliding in a shock front between them"};
    /** what destroys craft there */
    static final String[] KILLER = {"magnetic field", "flares", "radiation beams", "stellar wind", "X-ray glare", "outbursts",
            "nova blasts", "jets", "soot storms", "drifting rubble", "radiation", "colliding winds"};
    static final int[] DANGER = {5, 2, 3, 4, 5, 4, 3, 2, 2, 3, 5, 4};
    static final double[] WEIGHT = {7, 16, 10, 8, 5, 6, 9, 12, 10, 9, 4, 7};
    static final boolean[] NOTECH = {true, false, false, false, false, false, false, false, false, false, false, false};
    static final String[][] SPECS = {
            {"S6:9000 P1.4:0.5:0 Xdust/0.3/1.1/70", "S6:10000 Xdust/0.35/1.4/90 Xbelt/2.2/2.8/40"},
            {"S0:2000 P0.6:1:5 P1.2:1.6:0 P2.6:9:7:m2", "S0:1800 P0.8:0.8:5 P1.5:2:1 Xbelt/2.2/2.8/50"},
            {"S6:11000 P0.9:0.8:0 P1.7:1.3:0 Xbelt/2.4/3.0/70", "S6:12000 P1.2:1.8:0 Xstarswarm/2.0/30"},
            {"S3:56000 P1.6:1.5:5 P3.2:16:7 Xdust/0.7/2.6/120", "S3:52000 P2.0:2.5:5:m1 Xdust/1.0/3.0/140"},
            {"S7:75000 Xdust/0.25/0.6/90 P2.4:3:5", "S7:70000 Xdust/0.3/0.5/80 Xcomets/8/0.8/3"},
            {"S3:57000 Xdust/0.8/3.0/160 P2.4:22:7:m2", "S3:55000 Xdust/0.6/2.4/150 P1.8:2:5 P3.4:16:8"},
            {"S5:12000 Xdust/0.4/1.0/70 P1.6:2:0 P3.0:12:8:m1", "S5:10000 P1.2:1.2:5 Xbelt/2.0/2.6/60"},
            {"S1:6000 Xdust/0.4/3.0/150 P1.6:3:5 P3.2:30:7", "S1:5000 Xdust/0.5/3.5/170 P2.2:12:8"},
            {"S1:8000 P1.3:3:1 P2.6:18:7:r Xbelt/1.8/2.2/50", "S1:7500 P1.0:2:1:m1 P2.2:1.4:6 P3.6:22:7:m3"},
            {"S0:2500 Xbelt/0.6/2.6/140 Xcomets/14/0.8/3 P3.0:6:8", "S1:5000 Xbelt/0.5/1.6/120 Xbelt/2.4/3.2/90 P4.0:14:7"},
            {"S3:58000 Xdust/1.2/3.8/200 P3.0:30:7", "S3:58500 Xdust/1.0/3.2/180 Xcomets/10/0.8/4"},
            {"B:30000:24000:60 P3.0:3:5 P4.5:20:7", "B:26000:20000:55 P3.2:2:6 Xdust/0.6/2.0/110"}};


static final String[] SUFFIX = {"Maw", "Furnace", "Abyss", "Scar", "Pyre", "Shroud", "Rift", "Howl", "Ember", "Crucible"};
    static void make(Galaxy.StarSys st, JavaRandom r) {
        String[] sp = SPECS[st.hz];
        Notables.buildSpec(st, sp[r.nextInt(sp.length)], r);
        st.habitable = false;
        st.special = -1;
        if (st.hz == MAGNETAR) st.color = 0xFFC69CFF;
    }
}
