package net.notaglitch.SolarSim;
import java.util.Random;

public final class RandomDiagnostics {
    static String sample() {
        Random r = new JavaRandom(123456789L);
        StringBuilder s = new StringBuilder();
        for (int i=0;i<8;i++)s.append(r.nextInt(1000000)).append(",");
        Random q = new Random(123456789L);
        s.append("|");
        for(int i=0;i<8;i++)s.append(q.nextLong()).append(",");
        Random z = new Random(123456789L);
        s.append("|");
        for(int i=0;i<8;i++)s.append(Double.toString(z.nextGaussian())).append(",");
        return s.toString();
    }
    public static void main(String[] args){System.out.println(sample());}
}
