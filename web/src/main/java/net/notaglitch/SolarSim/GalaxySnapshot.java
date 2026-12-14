package net.notaglitch.SolarSim;

import java.util.Locale;

/**
 * A read-only snapshot of the *original* Galaxy class. Browser map viewing
 * is the initial integration test, NOT a substitute for the Civ simulation.
 */
public final class GalaxySnapshot {
    public static final int DEFAULT_STARS = 330;
    public static String generate(String name, long seed, int shape, int stars) {
        if (shape < 0 || shape >= Galaxy.TYPE_NAMES.length)
            throw new IllegalArgumentException("Unrecognized galaxy shape");
        if (stars != DEFAULT_STARS)
            throw new IllegalArgumentException("Browser galaxies must use the default 330-star size");
        if (name == null || name.length() == 0 || name.length() > 60)
            throw new IllegalArgumentException("Invalid galaxy name");
        Galaxy galaxy = new Galaxy(name, seed, shape, stars, 50, Galaxy.lanesArg(1, 30));
        return snapshot(galaxy);
    }

    public static String snapshot(Galaxy galaxy) {
        StringBuilder out = new StringBuilder(64000);
        out.append("{\"name\":");
        string(out, galaxy.name);
        out.append(",\"seed\":"); string(out, Long.toString(galaxy.seed));
        out.append(",\"shape\":"); string(out, Galaxy.TYPE_NAMES[galaxy.type]);
        out.append(",\"shapeId\":").append(galaxy.type);
        out.append(",\"stars\":[");
        for (int i=0;i<galaxy.systems.size();i++) {
            Galaxy.StarSys s = galaxy.systems.get(i);
            if (i>0)out.append(',');
            out.append("{\"i\":").append(i).append(",\"x\":").append(s.x);
            out.append(",\"y\":").append(s.y).append(",\"kind\":").append(s.kind);
            out.append(",\"name\":");string(out,s.name);
            out.append(",\"planets\":").append(s.planets.size());
            out.append(",\"moons\":").append(s.moonCount());
            out.append(",\"special\":").append(s.special);
            out.append(",\"seed\":"); string(out, Long.toString(s.seed));
            out.append(",\"color\":").append(s.color);
            out.append('}');
        }
        out.append("],\"lanes\":[");
        for (int i=0;i<galaxy.laneCount;i++){
            if(i>0)out.append(',');
            out.append('[').append(galaxy.laneA[i]).append(',').append(galaxy.laneB[i]).append(']');
        }
        out.append("]}");
        return out.toString();
    }
    private static void string(StringBuilder out, String s) {
        out.append('"');
        for (int i=0;i<s.length();i++) {
            char c=s.charAt(i);
            if(c=='\\' || c=='"'){out.append('\\').append(c);}
            else if(c<32){out.append(String.format(Locale.ROOT,"\\u%04x",(int)c));}
            else{out.append(c);}
        }
        out.append('"');
    }
    public static void main(String[] args) {
        System.out.println(generate("Parity Galaxy",123456789L,0,330));
    }
    private GalaxySnapshot() {}
}
