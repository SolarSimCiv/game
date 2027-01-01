package net.notaglitch.SolarSim.mods;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;
import net.notaglitch.solarsim.api.ModId;
import net.notaglitch.solarsim.api.json.ModJson;

/** Life on the homeworld before space travel, as it is saved. Homeland has its rules. */
public final class HomeState {
    /** another country on the homeworld */
    public static final class Country {
        public String name = "";
        public int color;
        /** how strong it is, and what it thinks of the player: -100 to 100 */
        public double power, attitude;
        /** seconds until it would fight again after a peace */
        public double truce;
        public boolean war, trade;
        /** has no land left */
        public boolean gone;
    }

    /** another tribe on the homeworld. It is drawn, and dealt with, as the native peoples of other worlds are */
    public static final class Tribe {
        public String name = "";
        /** the region they live in */
        public int seat;
        public boolean met;
        /** 0 no dealings, 2 trading, 3 allied, as in Natives */
        public int status;
        /** what they think of the player, -100 to 100, and what that settles at by itself */
        public double mood, base;
        /** they have asked to learn from the player; and they have, so they go from age to age together */
        public boolean asked, shares;
        /** seconds until another gift counts in full */
        public double gift;
    }

    /**
     * The family that leads them. Looks aren't saved: they follow from the founder and these numbers, the same on every
     * device. Lineage has its rules.
     */
    public static final class Family {
        /** someone who is or could be of the family; who draws them is told by seed, and by the tribe or country they are from (or "") */
        public static final class Kin {
            public String name = "", from = "";
            public int seed;
            /** when a child was born, by HomeState.time */
            public double born;
        }

        /** one of those who led them, the founder first */
        public static final class Head {
            public String name = "";
            public int seed;
            /** the age they were in, and the year they began in */
            public int age;
            public double year;
            /** their partner, or null */
            public Kin with;
        }

        /** the founder, as Looks writes them, or "" while nobody has chosen */
        public String founder = "";
        public final List<Head> heads = new ArrayList<>();
        /** when the one who leads now began, and when they found their partner */
        public double since, wed;
        /** the children, which of them is to follow, and those who would like to be the partner */
        public final List<Kin> children = new ArrayList<>(), suitors = new ArrayList<>();
        public int heir;
        public long random;
        /** what follows from all this, for Lineage: to be cleared with every change */
        public transient Object drawn;

        public Head head() { return heads.get(heads.size() - 1); }

        public int seed() { return (int) (roll() * 0x7FFFFFFF); }
        /** its own chance, so that everything else goes as it would without a family */
        public double roll() {
            random += 0x9E3779B97F4A7C15L;
            return mix(random);
        }

        private static Map<String, Object> kin(Kin k) {
            Map<String, Object> m = new LinkedHashMap<>();
            m.put("name", k.name);
            m.put("seed", k.seed);
            if (!k.from.isEmpty()) m.put("from", k.from);
            if (k.born > 0) m.put("born", k.born);
            return m;
        }

        private static Kin kin(Map<String, Object> m) {
            Kin k = new Kin();
            k.name = word(m, "name", 24);
            k.from = word(m, "from", 80);
            k.seed = (int) num(m, "seed", 0, 0, Integer.MAX_VALUE);
            k.born = num(m, "born", 0, 0, 1e9);
            return k;
        }

        private static String word(Map<String, Object> m, String key, int most) {
            String s = ModJson.getString(m, key, "").replaceAll("[\\p{Cntrl}]", "");
            return s.length() > most ? s.substring(0, most) : s;
        }

        Map<String, Object> toMap() {
            Map<String, Object> o = new LinkedHashMap<>();
            o.put("founder", founder);
            List<Object> all = new ArrayList<>(), kids = new ArrayList<>(), ask = new ArrayList<>();
            for (Head x : heads) {
                Map<String, Object> m = new LinkedHashMap<>();
                m.put("name", x.name);
                m.put("seed", x.seed);
                m.put("age", x.age);
                m.put("year", x.year);
                if (x.with != null) m.put("with", kin(x.with));
                all.add(m);
            }
            o.put("heads", all);
            for (Kin k : children) kids.add(kin(k));
            for (Kin k : suitors) ask.add(kin(k));
            o.put("children", kids);
            o.put("suitors", ask);
            o.put("heir", heir);
            o.put("since", since);
            o.put("wed", wed);
            o.put("random", Long.toString(random));
            return o;
        }

        @SuppressWarnings("unchecked")
        static Family from(Map<String, Object> o) {
            if (o.isEmpty()) return null;
            Family f = new Family();
            f.founder = ModJson.getString(o, "founder", "");
            if (!f.founder.isEmpty() && !net.notaglitch.SolarSim.Looks.valid(f.founder)) f.founder = "";
            for (Object x : ModJson.getArray(o, "heads")) if (f.heads.size() < MOST && x instanceof Map<?, ?> raw) {
                var m = (Map<String, Object>) raw;
                Head h = new Head();
                h.name = word(m, "name", 24);
                h.seed = (int) num(m, "seed", 0, 0, Integer.MAX_VALUE);
                h.age = (int) num(m, "age", 0, 0, 24);
                h.year = num(m, "year", 0, -1e9, 1e9);
                var with = ModJson.getObject(m, "with");
                if (!with.isEmpty()) h.with = kin(with);
                f.heads.add(h);
            }
            if (f.heads.isEmpty()) return null;
            for (int i = 0; i < f.heads.size() - 1; i++) if (f.heads.get(i).with == null) return null; // nobody is the child of one
            for (Object x : ModJson.getArray(o, "children")) if (f.children.size() < 4 && x instanceof Map<?, ?> m) f.children.add(kin((Map<String, Object>) m));
            for (Object x : ModJson.getArray(o, "suitors")) if (f.suitors.size() < 4 && x instanceof Map<?, ?> m) f.suitors.add(kin((Map<String, Object>) m));
            f.heir = Math.max(0, Math.min(f.children.size() - 1, (int) num(o, "heir", 0, 0, 3)));
            f.since = num(o, "since", 0, 0, 1e9);
            f.wed = num(o, "wed", 0, 0, 1e9);
            try {
                f.random = Long.parseLong(ModJson.getString(o, "random", "1"));
            } catch (NumberFormatException bad) {
                f.random = 1;
            }
            return f;
        }

        /** nobody plays this long: from here on the head stays */
        public static final int MOST = 500;
    }

    /** the family, or null: their mode has none, or nothing has happened yet */
    public Family family;
    /** the homeworld, "system|body" */
    public String place = "";
    /** which of the mode's ages it is */
    public int age;
    /** seconds at normal speed, all in all and in this age */
    public double time, inAge;
    public double people, stability = 60, health = 55, army;
    /** a plague: how bad it is (0 for none), how long it still lasts, and what is done about it (Homeland.RESPONSES) */
    public double plague, plagueLeft;
    public int response;
    /** how long the people have been at the end of their patience, and whether they have overthrown their rulers */
    public double anger;
    public boolean revolt;
    /** by group: what was chosen */
    public final Map<String, String> choices = new TreeMap<>();
    /** seconds until the next change of heart */
    public double settle;
    public final List<Country> countries = new ArrayList<>();
    public final List<Tribe> tribes = new ArrayList<>();
    /** the tribes have their places, even if there was no room for any */
    public boolean peopled;
    /** which tribe the latest event was about, or -1 */
    public int speaker = -1;
    /** technologies someone has shown the player, and the share of their cost that saves */
    public final Map<String, Double> shown = new TreeMap<>();
    /** by region: -1 nobody, 0 the player, from 1 on a country */
    public int[] owner = new int[0];
    /** by region, of MapRules.DEPOSITS or null */
    public String[] deposits = new String[0];
    public long random;
    /** the stores a usual game starts with */
    public double[] start = new double[0];
    /** space has been reached: from here on this is only remembered */
    public boolean done;
    public String title = "";
    /** seconds until the next fight, border change and check of borders */
    public double battle, border;

    public double next() {
        random += 0x9E3779B97F4A7C15L;
        return mix(random);
    }

    private static double mix(long z) {
        z = (z ^ (z >>> 30)) * 0xBF58476D1CE4E5B9L;
        z = (z ^ (z >>> 27)) * 0x94D049BB133111EBL;
        return ((z ^ (z >>> 31)) >>> 11) * 0x1.0p-53;
    }

    Map<String, Object> toMap() {
        Map<String, Object> o = new LinkedHashMap<>();
        o.put("place", place);
        o.put("done", done);
        o.put("title", title);
        o.put("age", age);
        o.put("time", time);
        o.put("choices", new LinkedHashMap<>(choices));
        if (family != null) o.put("family", family.toMap());
        if (done) { // whose land was whose is remembered: they are the countries of a world that is one now
            List<Object> own = new ArrayList<>(), names = new ArrayList<>();
            for (int x : owner) own.add(x);
            for (Country c : countries) names.add(Map.of("name", c.name));
            o.put("owner", own);
            o.put("countries", names);
            return o;
        }
        o.put("inAge", inAge);
        o.put("people", people);
        o.put("stability", stability);
        o.put("health", health);
        o.put("army", army);
        o.put("plague", plague);
        o.put("plagueLeft", plagueLeft);
        o.put("response", response);
        o.put("anger", anger);
        o.put("revolt", revolt);
        o.put("settle", settle);
        o.put("battle", battle);
        o.put("border", border);
        o.put("random", Long.toString(random)); // too long for a JSON number
        List<Object> all = new ArrayList<>();
        for (Country c : countries) {
            Map<String, Object> m = new LinkedHashMap<>();
            m.put("name", c.name);
            m.put("color", c.color);
            m.put("power", c.power);
            m.put("attitude", c.attitude);
            m.put("truce", c.truce);
            m.put("war", c.war);
            m.put("trade", c.trade);
            m.put("gone", c.gone);
            all.add(m);
        }
        o.put("countries", all);
        List<Object> folk = new ArrayList<>();
        for (Tribe t : tribes) {
            Map<String, Object> m = new LinkedHashMap<>();
            m.put("name", t.name);
            m.put("seat", t.seat);
            m.put("met", t.met);
            m.put("status", t.status);
            m.put("mood", t.mood);
            m.put("base", t.base);
            m.put("asked", t.asked);
            m.put("shares", t.shares);
            m.put("gift", t.gift);
            folk.add(m);
        }
        o.put("tribes", folk);
        o.put("peopled", peopled);
        o.put("speaker", speaker);
        o.put("shown", new LinkedHashMap<>(shown));
        List<Object> own = new ArrayList<>(), dep = new ArrayList<>(), st = new ArrayList<>();
        for (int x : owner) own.add(x);
        for (String d : deposits) dep.add(d == null ? "" : d);
        for (double d : start) st.add(d);
        o.put("owner", own);
        o.put("deposits", dep);
        o.put("start", st);
        return o;
    }

    private static double num(Map<String, Object> o, String key, double usual, double min, double max) {
        double d = ModJson.getDouble(o, key, usual);
        return Double.isFinite(d) ? Math.max(min, Math.min(max, d)) : usual;
    }

    static HomeState from(Map<String, Object> o) {
        if (o.isEmpty()) return null;
        HomeState h = new HomeState();
        h.place = ModJson.getString(o, "place", "");
        if (!h.place.matches("\\d{1,9}\\|.{1,200}")) return null;
        h.done = ModJson.getBoolean(o, "done", false);
        h.title = ModJson.getString(o, "title", "");
        if (h.title.length() > 80) h.title = "";
        h.age = (int) num(o, "age", 0, 0, 24);
        h.time = num(o, "time", 0, 0, 1e9);
        for (var e : ModJson.getObject(o, "choices").entrySet())
            if (h.choices.size() < 32 && e.getValue() instanceof String s && ModId.isValid(s)) h.choices.put(e.getKey(), s);
        h.family = Family.from(ModJson.getObject(o, "family"));
        if (h.done) {
            countries(h, o);
            return h;
        }
        h.inAge = num(o, "inAge", 0, 0, 1e9);
        h.people = num(o, "people", 3, 0.5, 1e6);
        h.stability = num(o, "stability", 60, 0, 100);
        h.health = num(o, "health", 55, 0, 100);
        h.army = num(o, "army", 0, 0, 1e6);
        h.plague = num(o, "plague", 0, 0, 1);
        h.plagueLeft = num(o, "plagueLeft", 0, 0, 1e4);
        h.response = (int) num(o, "response", 0, 0, 3);
        h.anger = num(o, "anger", 0, 0, 1e4);
        h.revolt = ModJson.getBoolean(o, "revolt", false);
        h.settle = num(o, "settle", 0, 0, 1e4);
        h.battle = num(o, "battle", 0, 0, 1e4);
        h.border = num(o, "border", 0, 0, 1e4);
        try {
            h.random = Long.parseLong(ModJson.getString(o, "random", "1"));
        } catch (NumberFormatException bad) {
            h.random = 1;
        }
        countries(h, o);
        for (Object x : ModJson.getArray(o, "tribes")) {
            if (h.tribes.size() >= 6 || !(x instanceof Map<?, ?> raw)) continue;
            @SuppressWarnings("unchecked") var m = (Map<String, Object>) raw;
            Tribe t = new Tribe();
            t.name = ModJson.getString(m, "name", "");
            if (t.name.length() > 80) t.name = t.name.substring(0, 80);
            t.seat = (int) num(m, "seat", 0, 0, 999);
            t.met = ModJson.getBoolean(m, "met", false);
            t.status = (int) num(m, "status", 0, 0, 3);
            t.mood = num(m, "mood", 0, -100, 100);
            t.base = num(m, "base", 0, -100, 100);
            t.asked = ModJson.getBoolean(m, "asked", false);
            t.shares = ModJson.getBoolean(m, "shares", false);
            t.gift = num(m, "gift", 0, 0, 1e4);
            h.tribes.add(t);
        }
        h.peopled = ModJson.getBoolean(o, "peopled", false);
        h.speaker = Math.min(h.tribes.size() - 1, (int) num(o, "speaker", -1, -1, 5));
        for (var e : ModJson.getObject(o, "shown").entrySet())
            if (h.shown.size() < 500 && ModId.isValid(e.getKey()) && e.getValue() instanceof Number n && n.doubleValue() > 0 && n.doubleValue() <= 0.9) h.shown.put(e.getKey(), n.doubleValue());
        List<Object> dep = ModJson.getArray(o, "deposits"), st = ModJson.getArray(o, "start");
        h.deposits = new String[Math.min(1000, dep.size())];
        for (int i = 0; i < h.deposits.length; i++) h.deposits[i] = dep.get(i) instanceof String s && !s.isEmpty() ? s : null;
        h.start = new double[Math.min(16, st.size())];
        for (int i = 0; i < h.start.length; i++) h.start[i] = st.get(i) instanceof Number x && Double.isFinite(x.doubleValue()) ? x.doubleValue() : 0;
        return h;
    }

    /** the other countries, and whose land is whose */
    private static void countries(HomeState h, Map<String, Object> o) {
        for (Object x : ModJson.getArray(o, "countries")) {
            if (h.countries.size() >= 12 || !(x instanceof Map<?, ?> raw)) continue;
            @SuppressWarnings("unchecked") var m = (Map<String, Object>) raw;
            Country c = new Country();
            c.name = ModJson.getString(m, "name", "");
            c.color = ModJson.getInt(m, "color", 0xFFAAAAAA);
            c.power = num(m, "power", 1, 0, 1e6);
            c.attitude = num(m, "attitude", 0, -100, 100);
            c.truce = num(m, "truce", 0, 0, 1e4);
            c.war = ModJson.getBoolean(m, "war", false);
            c.trade = ModJson.getBoolean(m, "trade", false);
            c.gone = ModJson.getBoolean(m, "gone", false);
            h.countries.add(c);
        }
        List<Object> own = ModJson.getArray(o, "owner");
        h.owner = new int[Math.min(1000, own.size())];
        for (int i = 0; i < h.owner.length; i++) {
            int n = own.get(i) instanceof Number x ? x.intValue() : -1;
            h.owner[i] = n < -1 || n > h.countries.size() ? -1 : n;
        }
    }

    static HomeState copy(HomeState h) { return h == null ? null : from(ModJson.parseObject(ModJson.stringify(h.toMap()))); }
}
