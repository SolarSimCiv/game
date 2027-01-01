package net.notaglitch.SolarSim;

import net.notaglitch.SolarSim.PeopleArt.Look;

/**
 * A person as text and back: "name|part=value;part=value;…", the same words the People Creator app writes. Nothing is
 * drawn here, so servers can use it. What comes from elsewhere may say anything: {@link #read} puts every value in the
 * range that can be drawn, or gives null for what isn't a person at all.
 */
public final class Looks {
    private Looks() {}

    static final int LONGEST = 8192, NAME = 24;
    private static final String[] WORDS = {"kind", "sub", "age", "skin", "belly", "mark", "hair", "eye", "top", "legs", "trim", "leather",
            "style", "beard", "ears", "pattern", "bodice", "hem", "extra", "hat", "item", "tailItem", "head", "eyes", "crown", "body", "armA", "armB", "handA", "handB",
            "legKind", "finish", "pack", "metal", "metal2", "accent", "glow", "coat", "eye2", "van", "face", "tail", "visitor"};
    private static final String[] PARTS = {"tall", "wide", "beat", "skull", "tailWide", "tailLong", "spread"};
    private static final String[] SIGNS = {"child", "eggs", "scaly", "digit", "shoes", "oli", "molly", "tailFur", "alu", "arms", "natural"};
    /** what the regions of a mixed person have from the whole */
    private static final java.util.Set<String> SHARED = java.util.Set.of("age", "top", "legs", "trim", "leather", "bodice", "hem", "extra", "hat", "item", "visitor", "tall", "wide", "beat", "child", "shoes");
    private static final Look PLAIN = new Look();

    /** every part of a look that is not at its default */
    static String write(Look k) { return write(k, false); }

    private static String write(Look k, boolean region) {
        StringBuilder b = new StringBuilder(700);
        for (String w : WORDS) if (!(region && SHARED.contains(w)) && whole(k, w) != whole(PLAIN, w)) b.append(w).append('=').append(whole(k, w)).append(';');
        for (String w : PARTS) if (!(region && SHARED.contains(w)) && part(k, w) != part(PLAIN, w)) b.append(w).append('=').append(part(k, w)).append(';');
        for (String w : SIGNS) if (!(region && SHARED.contains(w)) && sign(k, w)) b.append(w).append("=true;");
        numbers(b, "wing", k.wing);
        numbers(b, "stuck", k.stuck);
        // whom a mixed one is made of, each a look of its own with : for = and + for ;
        if (k.of != null) for (int i = 0; i < k.of.length; i++) if (k.of[i] != null) {
            String s = write(k.of[i], true);
            b.append("of").append(i).append('=');
            for (String one : s.split(";")) { int is = one.indexOf('='); b.append(one, 0, is).append(':').append(one, is + 1, one.length()).append('+'); }
            b.setCharAt(b.length() - 1, ';');
        }
        if (k.people != null) b.append("people=").append(k.people).append(';');
        if (k.people != null && k.variants != null) b.append("variants=").append(k.variants).append(';');
        return b.length() == 0 ? "kind=0;" : b.toString();
    }

    private static void numbers(StringBuilder b, String word, int[] all) {
        if (all == null) return;
        b.append(word).append('=');
        for (int i = 0; i < all.length; i++) b.append(i > 0 ? "," : "").append(all[i]);
        b.append(';');
    }

    static String write(String name, Look k) { return name(name) + "|" + write(k); }

    /** the person in that text, with or without a name before a |, or null if there is none */
    static Look read(String s) {
        if (s == null || s.length() > LONGEST || s.indexOf('=') < 0) return null;
        Look k = new Look();
        int bar = s.indexOf('|');
        try { words(k, s.substring(bar + 1), ';', '=', false); }
        catch (NumberFormatException e) { return null; }
        return fit(k) ? k : null;
    }

    private static void words(Look k, String s, char ends, char means, boolean region) {
        for (int at = 0; at < s.length(); ) {
            int end = s.indexOf(ends, at);
            if (end < 0) end = s.length();
            int is = s.indexOf(means, at);
            if (is > at && is < end) {
                String w = s.substring(at, is).trim(), v = s.substring(is + 1, end).trim();
                int which = w.length() == 3 && w.startsWith("of") ? w.charAt(2) - '0' : -1;
                if (which >= 0 && which < PeopleArt.MixArt.REGIONS.length && !region) {
                    if (k.of == null) k.of = new Look[PeopleArt.MixArt.REGIONS.length];
                    words(k.of[which] = new Look(), v, '+', ':', true);
                } else if (!(region && w.equals("stuck"))) set(k, w, v);
            }
            at = end + 1;
        }
    }

    /** whether that is someone put together from several */
    public static boolean mixed(String s) { Look k = read(s); return k != null && k.of != null; }

    /** whether a mod can name someone after this text */
    public static boolean valid(String s) { return read(s) != null; }

    static Look copy(Look k) { return read(write(k)); }

    /** the name before the |, fit to be shown */
    static String nameOf(String s) {
        int bar = s == null ? -1 : s.indexOf('|');
        return bar < 0 ? "" : name(s.substring(0, bar));
    }

    /** letters, digits and the little marks names have, at most 24 */
    static String name(String s) {
        if (s == null) return "";
        StringBuilder b = new StringBuilder();
        for (int i = 0; i < s.length() && b.length() < NAME; i++) {
            char c = s.charAt(i);
            if (Character.isLetterOrDigit(c) || c == '\'' || c == '-' || c == '.' || c == '’' || c == ' ' && b.length() > 0 && b.charAt(b.length() - 1) != ' ') b.append(c);
        }
        return b.toString().trim();
    }

    private static void set(Look k, String w, String v) {
        if (w.equals("people")) { k.people = net.notaglitch.solarsim.api.ModId.isValid(v) ? v : null; return; }
        if (w.equals("variants")) { k.variants = variants(v) ? v : null; return; }
        if (w.equals("stuck")) {
            String[] n = v.split(",");
            int many = Math.min(n.length / PeopleArt.MixArt.EACH, PeopleArt.MixArt.MOST) * PeopleArt.MixArt.EACH;
            int[] a = new int[many];
            for (int i = 0; i < many; i++) a[i] = Integer.parseInt(n[i].trim());
            k.stuck = many == 0 ? null : a;
            return;
        }
        if (w.equals("wing")) {
            String[] n = v.split(",");
            if (n.length > 32) return;
            int[] a = new int[n.length];
            for (int i = 0; i < n.length; i++) a[i] = Integer.parseInt(n[i].trim());
            k.wing = a;
            return;
        }
        for (String s : SIGNS) if (s.equals(w)) { sign(k, w, v.equals("true")); return; }
        for (String s : PARTS) if (s.equals(w)) { part(k, w, Float.parseFloat(v)); return; }
        for (String s : WORDS) if (s.equals(w)) { whole(k, w, Integer.parseInt(v)); return; }
    }

    /** "crown.crest,tail.long": at most 8, each of 24 small letters, digits and _ */
    private static boolean variants(String s) {
        int part = 0, dots = 0, many = 1;
        if (s.isEmpty()) return false;
        for (int i = 0; i < s.length(); i++) {
            char c = s.charAt(i);
            if (c == '.' || c == ',') {
                if (part == 0 || dots != (c == '.' ? 0 : 1) || c == ',' && ++many > 8) return false;
                dots = c == '.' ? 1 : 0;
                part = 0;
            } else if (!(c >= 'a' && c <= 'z' || c >= '0' && c <= '9' || c == '_') || ++part > 24) return false;
        }
        return dots == 1 && part > 0;
    }

    private static int in(int v, int from, int to) { return Math.max(from, Math.min(to, v)); }
    private static float in(float v, float from, float to, float or) { return Float.isNaN(v) || Float.isInfinite(v) ? or : Math.max(from, Math.min(to, v)); }

    private static boolean fitMixed(Look k) {
        Look[] of = k.of;
        int[] stuck = k.stuck;
        if (of == null || of[PeopleArt.MixArt.HEAD] == null || of[PeopleArt.MixArt.BODY] == null || of[PeopleArt.MixArt.LEGS] == null) return false;
        for (int i = 0; i < of.length; i++) {
            Look d = of[i];
            if (d == null) continue;
            if (d.kind == PeopleArt.CUSTOM) { // a head without a face
                if (i != PeopleArt.MixArt.HEAD || d.sub < 0 || d.sub >= PeopleArt.MixArt.PLAIN.length) return false;
                d.of = null;
                d.stuck = null;
                d.wing = null;
                d.people = d.variants = null;
                d.kind = PeopleArt.HUMAN; // the rest is checked as anybody's
                int sub = d.sub;
                d.sub = 0;
                if (!fit(d)) return false;
                d.kind = PeopleArt.CUSTOM;
                d.sub = sub;
            } else if (!fit(d)) return false;
        }
        // the whole has the clothes, the build and the colors, and no body of its own
        k.kind = PeopleArt.HUMAN;
        k.sub = 0;
        k.people = null;
        if (!fit(k)) return false;
        k.kind = PeopleArt.CUSTOM;
        k.oli = k.molly = k.alu = k.natural = false;
        k.of = of;
        if (stuck != null) {
            int n = 0;
            for (int i = 0; i < stuck.length; i += PeopleArt.MixArt.EACH) {
                int[] s = java.util.Arrays.copyOfRange(stuck, i, i + PeopleArt.MixArt.EACH);
                if (s[PeopleArt.MixArt.PART] < 0 || s[PeopleArt.MixArt.PART] >= PeopleArt.MixArt.NAMES.length || s[PeopleArt.MixArt.PLACE] < 0 || s[PeopleArt.MixArt.PLACE] >= PeopleArt.MixArt.PLACES.length) continue; // from a newer version
                s[PeopleArt.MixArt.X] = in(s[PeopleArt.MixArt.X], -1800, 1800);
                s[PeopleArt.MixArt.Y] = in(s[PeopleArt.MixArt.Y], -2600, 1800);
                s[PeopleArt.MixArt.SIZE] = in(s[PeopleArt.MixArt.SIZE], 25, 400);
                s[PeopleArt.MixArt.TURN] = in(s[PeopleArt.MixArt.TURN], -180, 180);
                s[PeopleArt.MixArt.COLOR] = in(s[PeopleArt.MixArt.COLOR], -6, 0xFFFFFF);
                s[PeopleArt.MixArt.FLAGS] &= 7;
                System.arraycopy(s, 0, stuck, n, s.length);
                n += s.length;
            }
            k.stuck = n == 0 ? null : java.util.Arrays.copyOf(stuck, n);
        }
        PeopleArt.MixArt.settle(k);
        return true;
    }

    /** every value where it can be drawn */
    private static boolean fit(Look k) {
        if (k.kind == PeopleArt.CUSTOM) return fitMixed(k);
        k.of = null;
        k.stuck = null;
        if (k.kind < 0 || k.kind >= PeopleArt.SUBS.length || k.sub < 0 || k.sub >= PeopleArt.SUBS[k.kind].length || k.age < 0 || k.age > 8) return false;
        boolean human = k.kind == PeopleArt.HUMAN, animal = k.kind == PeopleArt.ANIMAL, astro = k.kind == PeopleArt.ASTRO, robot = k.kind == PeopleArt.ROBOT;
        k.style = in(k.style, 0, human ? 11 : 3);
        k.beard = in(k.beard, 0, 3);
        k.ears = in(k.ears, 0, 3);
        k.pattern = in(k.pattern, 0, 4);
        k.bodice = in(k.bodice, 0, astro ? PeopleArt.LynxArt.ARMOR : PeopleArt.LONG);
        k.hem = in(k.hem, 0, 4);
        k.extra &= 0x3FFF;
        k.hat = in(k.hat, 0, 6);
        k.item = in(k.item, 0, PeopleArt.ORBS);
        k.tailItem = in(k.tailItem, 0, PeopleArt.ORBS);
        k.head = in(k.head, 0, astro ? 4 : PeopleArt.R_HEADS - 1);
        k.eyes = in(k.eyes, 0, PeopleArt.R_EYES - 1);
        k.crown = in(k.crown, 0, PeopleArt.R_CROWNS - 1);
        k.body = in(k.body, 0, PeopleArt.R_BODIES - 1);
        k.armA = in(k.armA, 0, PeopleArt.R_ARMS - 1);
        k.armB = in(k.armB, 0, PeopleArt.R_ARMS - 1);
        k.handA = in(k.handA, 0, PeopleArt.R_HANDS - 1);
        k.handB = in(k.handB, 0, PeopleArt.R_HANDS - 1);
        k.legKind = in(k.legKind, 0, PeopleArt.R_LEGS - 1);
        k.finish = in(k.finish, 0, PeopleArt.R_FINISH - 1);
        k.pack = in(k.pack, 0, PeopleArt.R_PACKS - 1);
        k.coat = in(k.coat, 0, animal ? PeopleArt.FUR[k.sub].length - 1 : astro ? PeopleArt.LynxArt.FURS.length - 1
                : k.kind == PeopleArt.INSECT ? (k.sub == 1 ? PeopleArt.MothArt.FLIES : PeopleArt.MothArt.NAMES).length - 1
                : k.kind == PeopleArt.AVIAN ? PeopleArt.BirdArt.NAMES[k.sub].length - 1 : 0);
        k.face = in(k.face, -1, PeopleArt.LynxArt.MOODS.length - 1);
        k.tail = in(k.tail, -1, PeopleArt.LynxArt.TAILS.length - 1);
        k.visitor = k.people == null ? 0 : in(k.visitor, 0, 64);
        if (k.people == null) k.variants = null;
        for (String c : new String[]{"skin", "belly", "mark", "hair", "eye", "eye2", "top", "legs", "trim", "leather", "metal", "metal2", "accent", "glow"}) whole(k, c, whole(k, c) & 0xFFFFFF);
        k.tall = in(k.tall, 0.5f, 1.6f, 1);
        k.wide = in(k.wide, 0.5f, 1.8f, 1);
        k.beat = in(k.beat, 0, 100, 0);
        k.skull = in(k.skull, 0.5f, 2, 1);
        k.tailWide = in(k.tailWide, 0.5f, 1.5f, 1);
        k.tailLong = in(k.tailLong, 0.5f, 1.5f, 1);
        k.spread = in(k.spread, -1, 1, -1);
        if (k.kind == PeopleArt.REPTILE) k.eye2 = k.eye; // they always match
        k.talks = false;
        // wings and feathers
        int length = k.kind == PeopleArt.INSECT ? 11 : k.kind == PeopleArt.AVIAN ? 18 : 0;
        if (length == 0) k.wing = null;
        else {
            if (k.wing == null || k.wing.length != length) k.wing = PeopleArt.look(k.kind, k.sub, 1, 1, k.age).wing;
            int colors = 4;
            int[] w = k.wing;
            if (k.kind == PeopleArt.INSECT) { w[0] = in(w[0], 0, 5); w[1] = in(w[1], 0, 6); w[2] = in(w[2], 0, 33); w[3] = in(w[3], 0, 3); }
            else {
                w[PeopleArt.BirdArt.BEAK] = in(w[PeopleArt.BirdArt.BEAK], 0, PeopleArt.BirdArt.BEAKS.length - 1);
                w[PeopleArt.BirdArt.CREST] = in(w[PeopleArt.BirdArt.CREST], 0, PeopleArt.BirdArt.CRESTS.length - 1);
                w[PeopleArt.BirdArt.TAIL] = in(w[PeopleArt.BirdArt.TAIL], 20, 140);
                w[PeopleArt.BirdArt.MARK] = in(w[PeopleArt.BirdArt.MARK], 0, PeopleArt.BirdArt.MARKS.length - 1);
            }
            for (int i = colors; i < w.length; i++) w[i] &= 0xFFFFFF;
        }
        // there is one of each of these, and only in their own shape
        k.oli &= animal && k.sub == PeopleArt.CAT && k.coat == PeopleArt.VAN;
        k.molly &= animal && k.sub == PeopleArt.CAT && !k.oli;
        k.alu &= k.kind == PeopleArt.INSECT && k.sub == 0;
        if (robot) k.child = false;
        if (astro && k.tail < 0) PeopleArt.LynxArt.born(k); // written before tails could be chosen
        return true;
    }

    // ---- the parts by name. Written out, since the console versions can't look fields up

    private static int whole(Look k, String w) {
        return switch (w) {
            case "kind" -> k.kind; case "sub" -> k.sub; case "age" -> k.age;
            case "skin" -> k.skin; case "belly" -> k.belly; case "mark" -> k.mark; case "hair" -> k.hair; case "eye" -> k.eye;
            case "top" -> k.top; case "legs" -> k.legs; case "trim" -> k.trim; case "leather" -> k.leather;
            case "style" -> k.style; case "beard" -> k.beard; case "ears" -> k.ears; case "pattern" -> k.pattern;
            case "bodice" -> k.bodice; case "hem" -> k.hem; case "extra" -> k.extra; case "hat" -> k.hat; case "item" -> k.item; case "tailItem" -> k.tailItem;
            case "head" -> k.head; case "eyes" -> k.eyes; case "crown" -> k.crown; case "body" -> k.body;
            case "armA" -> k.armA; case "armB" -> k.armB; case "handA" -> k.handA; case "handB" -> k.handB;
            case "legKind" -> k.legKind; case "finish" -> k.finish; case "pack" -> k.pack;
            case "metal" -> k.metal; case "metal2" -> k.metal2; case "accent" -> k.accent; case "glow" -> k.glow;
            case "coat" -> k.coat; case "eye2" -> k.eye2; case "van" -> k.van; case "face" -> k.face; case "tail" -> k.tail; case "visitor" -> k.visitor;
            default -> throw new IllegalArgumentException(w);
        };
    }

    private static void whole(Look k, String w, int v) {
        switch (w) {
            case "kind" -> k.kind = v; case "sub" -> k.sub = v; case "age" -> k.age = v;
            case "skin" -> k.skin = v; case "belly" -> k.belly = v; case "mark" -> k.mark = v; case "hair" -> k.hair = v; case "eye" -> k.eye = v;
            case "top" -> k.top = v; case "legs" -> k.legs = v; case "trim" -> k.trim = v; case "leather" -> k.leather = v;
            case "style" -> k.style = v; case "beard" -> k.beard = v; case "ears" -> k.ears = v; case "pattern" -> k.pattern = v;
            case "bodice" -> k.bodice = v; case "hem" -> k.hem = v; case "extra" -> k.extra = v; case "hat" -> k.hat = v; case "item" -> k.item = v; case "tailItem" -> k.tailItem = v;
            case "head" -> k.head = v; case "eyes" -> k.eyes = v; case "crown" -> k.crown = v; case "body" -> k.body = v;
            case "armA" -> k.armA = v; case "armB" -> k.armB = v; case "handA" -> k.handA = v; case "handB" -> k.handB = v;
            case "legKind" -> k.legKind = v; case "finish" -> k.finish = v; case "pack" -> k.pack = v;
            case "metal" -> k.metal = v; case "metal2" -> k.metal2 = v; case "accent" -> k.accent = v; case "glow" -> k.glow = v;
            case "coat" -> k.coat = v; case "eye2" -> k.eye2 = v; case "van" -> k.van = v; case "face" -> k.face = v; case "tail" -> k.tail = v; case "visitor" -> k.visitor = v;
            default -> throw new IllegalArgumentException(w);
        }
    }

    private static float part(Look k, String w) {
        return switch (w) {
            case "tall" -> k.tall; case "wide" -> k.wide; case "beat" -> k.beat; case "skull" -> k.skull;
            case "tailWide" -> k.tailWide; case "tailLong" -> k.tailLong; default -> k.spread;
        };
    }

    private static void part(Look k, String w, float v) {
        switch (w) {
            case "tall" -> k.tall = v; case "wide" -> k.wide = v; case "beat" -> k.beat = v; case "skull" -> k.skull = v;
            case "tailWide" -> k.tailWide = v; case "tailLong" -> k.tailLong = v; default -> k.spread = v;
        }
    }

    private static boolean sign(Look k, String w) {
        return switch (w) {
            case "child" -> k.child; case "eggs" -> k.eggs; case "scaly" -> k.scaly; case "digit" -> k.digit; case "shoes" -> k.shoes;
            case "oli" -> k.oli; case "molly" -> k.molly; case "tailFur" -> k.tailFur; case "alu" -> k.alu; case "natural" -> k.natural; default -> k.arms;
        };
    }

    private static void sign(Look k, String w, boolean v) {
        switch (w) {
            case "child" -> k.child = v; case "eggs" -> k.eggs = v; case "scaly" -> k.scaly = v; case "digit" -> k.digit = v; case "shoes" -> k.shoes = v;
            case "oli" -> k.oli = v; case "molly" -> k.molly = v; case "tailFur" -> k.tailFur = v; case "alu" -> k.alu = v; case "natural" -> k.natural = v; default -> k.arms = v;
        }
    }
}
