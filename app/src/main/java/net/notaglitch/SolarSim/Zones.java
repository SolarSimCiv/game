package net.notaglitch.SolarSim;

import java.util.Arrays;

/**
 * What the blocks of a city are for, in space and before it. A city nobody zoned follows PATTERN, which is what "balanced"
 * means: it changes no number. Every block that differs gives some of one thing and takes as much from the others.
 * A plan is a letter for each block, from the middle outward by turns to the right and the left, so that a city keeps its
 * blocks when it grows; "-" is a block nobody decided about. No drawing here.
 */
final class Zones {
    private Zones() {}

    static final int HOMES = 0, TRADE = 1, INDUSTRY = 2, FARMING = 3, LEARNING = 4, PARKS = 5, MANY = 6;
    static final String LETTERS = "HTIFLP", PATTERN = "THFHILPHTH";
    static final String[] NAMES = {"Homes", "Trade", "Industry", "Farming", "Learning", "Parks"};
    static final int[] COLORS = {0xFFF0A860, 0xFFF2D048, 0xFFC08898, 0xFF8CC850, 0xFF6CA8F0, 0xFF4CC0A0};
    /** by Street's sizes */
    private static final int[] BLOCKS = {2, 4, 6, 8, 10};
    /** what a whole city of one kind would change, less its share in a balanced one */
    static final double EFFECT = 0.1;
    /** how long a block takes to build: days, and before space travel seconds */
    static final double DAYS = 30, SECONDS = 60;

    static int blocks(int size) { return BLOCKS[size]; }

    /** which of Street's sizes a city of so many millions has */
    static int size(double people) { return people < 0.4 ? Street.VILLAGE : people < 6 ? Street.TOWN : people < 60 ? Street.CITY : Street.GREAT; }

    /** what a block is for, or -1 for one that waits: only in cities a player founded */
    static int zone(String plan, boolean founded, int block) {
        int z = block < plan.length() ? LETTERS.indexOf(plan.charAt(block)) : -1;
        return z >= 0 ? z : founded ? -1 : LETTERS.indexOf(PATTERN.charAt(block));
    }

    static boolean valid(String plan) {
        if (plan.isEmpty() || plan.length() > PATTERN.length()) return false;
        for (int i = 0; i < plan.length(); i++) if (plan.charAt(i) != '-' && LETTERS.indexOf(plan.charAt(i)) < 0) return false;
        return true;
    }

    /** nobody decided anything, or only what would be there anyway */
    static boolean balanced(String plan, boolean founded) {
        for (int i = 0; i < PATTERN.length(); i++) if (zone(plan, founded, i) != LETTERS.indexOf(PATTERN.charAt(i))) return false;
        return true;
    }

    /** how much of a block is built, 0 to 1 */
    static double built(String plan, double[] since, int block, double now, double takes) {
        if (block >= plan.length() || block >= since.length || plan.charAt(block) == '-') return 1;
        return Math.max(0, Math.min(1, (now - since[block]) / takes));
    }

    /** adds what a city's plan changes, by zone, to sum: its share of a kind beyond that of a balanced city, times by. A block counts as far as it is built */
    static void add(double[] sum, String plan, double[] since, boolean founded, int blocks, double now, double takes, double by) { add(sum, plan, since, founded, blocks, now, takes, by, null); }

    /** left: how much of each block follows the plan, where the rest was zoned lot by lot (CityGrid) */
    static void add(double[] sum, String plan, double[] since, boolean founded, int blocks, double now, double takes, double by, double[] left) {
        double[] usual = new double[MANY];
        for (int i = 0; i < blocks; i++) usual[LETTERS.indexOf(PATTERN.charAt(i))] += 1.0 / blocks;
        for (int i = 0; i < blocks; i++) {
            int z = zone(plan, founded, i);
            if (z < 0) continue;
            double k = (left == null ? by : by * left[i]) * built(plan, since, i, now, takes) / blocks;
            if (founded) for (int j = 0; j < MANY; j++) sum[j] += k * ((j == z ? 1 : 0) - usual[j]);
            else { // in the place of what was there
                sum[z] += k;
                sum[LETTERS.indexOf(PATTERN.charAt(i))] -= k;
            }
        }
    }

    /** as parts of one: 0.02 is 2% more. Null when nothing changes */
    static double[] effects(double[] sum) {
        boolean any = false;
        for (int i = 0; i < MANY; i++) {
            sum[i] = Math.max(-EFFECT, Math.min(EFFECT, sum[i] * EFFECT));
            if (Math.abs(sum[i]) < 1e-9) sum[i] = 0;
            any |= sum[i] != 0;
        }
        return any ? sum : null;
    }

    /** the changed blocks start over, the others go on. A new plan and when its blocks were begun */
    static Object[] change(String plan, double[] since, String wanted, boolean founded, double now) {
        int n = Math.max(plan.length(), wanted.length());
        StringBuilder out = new StringBuilder();
        double[] at = new double[n];
        for (int i = 0; i < n; i++) {
            char had = i < plan.length() ? plan.charAt(i) : '-', to = i < wanted.length() ? wanted.charAt(i) : had;
            int z = to == '-' ? -1 : LETTERS.indexOf(to);
            if (z == zone(plan, founded, i)) to = had; // it is that already
            out.append(to);
            at[i] = to == had ? i < since.length ? since[i] : 0 : now;
            if (to == '-') at[i] = 0;
        }
        while (out.length() > 0 && out.charAt(out.length() - 1) == '-') out.setLength(out.length() - 1);
        return new Object[]{out.toString(), Arrays.copyOf(at, out.length())};
    }

    static String describe(double[] effects, String[] what) {
        StringBuilder out = new StringBuilder();
        if (effects != null) for (int i = 0; i < MANY; i++) if (Math.abs(effects[i]) >= 0.0005)
            out.append(out.length() == 0 ? "" : " · ").append(String.format(java.util.Locale.US, "%+.1f%% ", effects[i] * 100)).append(what[i]);
        return out.length() == 0 ? "Balanced: changes nothing" : out.toString();
    }
}
