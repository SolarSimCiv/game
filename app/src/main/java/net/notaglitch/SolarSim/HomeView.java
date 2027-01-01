package net.notaglitch.SolarSim;

import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.RectF;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import net.notaglitch.SolarSim.mods.GameContentRegistry.BuildingDef;
import net.notaglitch.SolarSim.mods.HomeState;
import net.notaglitch.solarsim.api.registry.AgeDef;
import net.notaglitch.solarsim.api.registry.ChoiceDef;

/** What is on screen before space travel: the bars round the planet map, and the pages for building, people and countries. */
final class HomeView {
    static final int BUILD = 0, PEOPLE = 1, COUNTRIES = 2, STORY = 3, FAMILY = 4;
    static final String[] TABS = {"Build", "People", "Countries", "Story", "Family"};
    static final int C_TAB = 71000;

    private final CivView view;
    int tab;
    /** the tribe whose page is open, or -1 */
    private int talk = -1;

    /** nobody else on this world is known yet */
    static boolean alone(HomeState h) { return h.countries.isEmpty() && !Homeland.anyMet(h); }

    private String tabName(int i) { return i == COUNTRIES && Homeland.anyMet(home()) ? "Neighbors" : TABS[i]; }

    void talk(int tribe) {
        open(COUNTRIES);
        talk = tribe;
    }

    HomeView(CivView view) { this.view = view; }

    private SimView v() { return view.v; }
    private HomeState home() { return view.civ.modState.home; }

    private static final int GOLD = 0xFFF2C14E, SOFT = 0xCCFFFFFF, DIM = 0xFFB9C2D6, GOOD = 0xFF7CE38B, BAD = 0xFFFF8A80;

    // ---- round the map ----
    void draw(Canvas c, float W, float H) {
        SimView v = v();
        Civ civ = view.civ;
        HomeState h = home();
        PlanetMapView map = view.map;
        AgeDef age = Ages.now(civ);
        float dp = v.dp;
        boolean wide = W >= 900 * dp;
        float bar = wide ? 46 * dp : 84 * dp;
        Paint p = v.paint;
        p.setShader(null);
        p.setStyle(Paint.Style.FILL);
        p.setColor(0xE00B1020);
        v.drawFullWidthHeader(c, bar, p);
        p.setColor(age == null ? GOLD : age.accent());
        c.drawRect(v.edgeL(), bar, v.edgeR(), bar + 2 * dp, p);
        v.btn(0, 4, 0, null, false, 0, 0, W, bar + 2 * dp);

        float x = W - 6 * dp;
        v.btn(SimView.U_MENU_GAME, 1, 31, null, false, x - 36 * dp, 5 * dp, x, 41 * dp);
        x -= 40 * dp;
        v.btn(3, 1, Icons.PLUS, null, false, x - 32 * dp, 7 * dp, x, 39 * dp).off = v.speedIdx >= SimView.CIV_SPEEDS.length - 1;
        x -= 34 * dp;
        String speed = v.paused ? "Paused" : SimView.fmtNum(v.speed()) + "×";
        text(c, speed, x - 20 * dp, 27 * dp, 12, v.paused ? 0xFFFFC870 : 0xFFFFFFFF, true, Paint.Align.CENTER, 40 * dp);
        x -= 42 * dp;
        v.btn(2, 1, Icons.MINUS, null, false, x - 32 * dp, 7 * dp, x, 39 * dp).off = v.speedIdx <= 0;
        x -= 34 * dp;
        v.btn(1, 1, v.paused ? 11 : 10, null, v.paused, x - 34 * dp, 6 * dp, x, 40 * dp);
        x -= 40 * dp;

        float tw = Math.min(210 * dp, x - 12 * dp);
        text(c, age == null ? "Waiting for its mod" : age.name(), 12 * dp, 20 * dp, 14, 0xFFFFFFFF, true, Paint.Align.LEFT, tw);
        text(c, age == null ? civ.modState.gameMode : Homeland.date(civ) + " · " + (h.age + 1) + " of " + Ages.all(civ).size(), 12 * dp, 36 * dp, 11, age == null ? DIM : light(age.accent()), false, Paint.Align.LEFT, tw);

        Homeland.Sums s = Homeland.sums(civ);
        float l = wide ? 12 * dp + tw + 8 * dp : 8 * dp, r = wide ? x : W - 8 * dp, y = wide ? 0 : 42 * dp;
        String[] name = {"Food", "Materials", "Wealth", "Knowledge", "People", "Stability", "Health"};
        double[] have = {civ.res[Homeland.FOOD], civ.res[Homeland.MAT], civ.res[Homeland.WEALTH], civ.res[Homeland.KNOW], h.people, h.stability, h.health};
        double[] rate = {s.food - s.eaten, s.materials, s.wealth, s.knowledge, 0, 0, 0};
        int[] tint = {0xFF8BD46A, 0xFFC9A27A, 0xFFF2C94C, 0xFF7FB6FF, 0xFFE8D8C0, 0xFFD9A6FF, 0xFFFF9FA8};
        float cw = (r - l) / 7;
        for (int i = 0; i < 7; i++) {
            float a = l + i * cw + 2 * dp;
            p.setColor(tint[i]);
            c.drawRoundRect(new RectF(a, y + 8 * dp, a + 3 * dp, y + 36 * dp), 1.5f * dp, 1.5f * dp, p);
            boolean low = i >= 5 && have[i] < 30 || i < 3 && have[i] <= 0 && rate[i] < 0;
            text(c, i == 4 ? Civ.fmt(have[i]) + "/" + Civ.fmt(s.room) : i >= 5 ? String.format(Locale.US, "%.0f", have[i]) : Civ.fmt(have[i]), a + 7 * dp, y + 21 * dp, 12.5f, low ? BAD : 0xFFFFFFFF, true, Paint.Align.LEFT, cw - 10 * dp);
            String under = i < 4 && cw >= 84 * dp ? name[i] + (rate[i] < 0 ? " -" : " +") + Civ.fmt(Math.abs(rate[i])) + "/s" : i < 4 && cw < 60 * dp ? new String[]{"Food", "Mat.", "Wealth", "Know."}[i] : name[i];
            text(c, under, a + 7 * dp, y + 35 * dp, 9.5f, i < 4 && rate[i] < -0.005 ? BAD : DIM, false, Paint.Align.LEFT, cw - 10 * dp);
        }

        float top = bar + 8 * dp;
        if (age == null) {
            banner(c, W, top, "This galaxy needs the mod that adds " + civ.modState.gameMode + ". Nothing is lost: turn it on again to go on.");
            return;
        }
        var towns = settled(civ);
        if (towns.isEmpty()) {
            if (map.placing == null) map.placing = firstHome();
            if (map.placing != null) {
                banner(c, W, top, "Choose where your people settle. They will hold the land around it");
                map.placingCard(c, 0, W);
            } else banner(c, W, top, "This mod has no settlement to begin with");
            return;
        }
        if (map.placing != null) {
            map.placingCard(c, 0, W);
            return;
        }
        String warn = h.revolt ? "Revolution! Choose a new government" : h.plague > 0 ? "Plague: " + Homeland.RESPONSES[h.response] : ModGameplay.pendingEvent(civ) != null ? Homeland.told(civ, ModGameplay.pendingEvent(civ).title()) : null;
        if (warn != null) {
            float ww = Math.min(W - 20 * dp, 360 * dp), wy = top;
            SimView.Btn b = v.btn(map.act(() -> open(h.revolt || h.plague > 0 ? PEOPLE : STORY)), 2, Icons.FLAG, warn, true, W / 2 - ww / 2, wy, W / 2 + ww / 2, wy + 34 * dp);
            b.on = true;
        }
        // what the age still asks for
        float gy = top + (warn != null && !wide ? 42 * dp : 0);
        goals(c, age, gy, Math.min(230 * dp, W * 0.46f));
        float zx = W - 8 * dp, zy = gy;
        v.btn(map.act(() -> map.zoomAt(1.4f, W / 2, H / 2)), 1, Icons.PLUS, null, false, zx - 38 * dp, zy, zx, zy + 38 * dp);
        v.btn(map.act(() -> map.zoomAt(1 / 1.4f, W / 2, H / 2)), 1, Icons.MINUS, null, false, zx - 38 * dp, zy + 42 * dp, zx, zy + 80 * dp);
        map.turnButton(zx, zy + 84 * dp);

        leader(c, gy + (34 + 16 * age.goals().size()) * dp);

        if (map.chosen != null || map.region >= 0) {
            map.infoCard(c, 0, W);
            return;
        }
        int n = alone(h) ? 4 : 5, k = 0;
        float bw = Math.min(150 * dp, (W - 16 * dp - (n - 1) * 6 * dp) / n), bx = (W - n * bw - (n - 1) * 6 * dp) / 2, by = H - 48 * dp;
        p.setColor(0xC00B1020);
        c.drawRoundRect(new RectF(bx - 6 * dp, by - 6 * dp, W - bx + 6 * dp, H + 20 * dp), 14 * dp, 14 * dp, p);
        for (int i = 0; i < 6; i++) {
            if (i == COUNTRIES && alone(h) || i == 5) continue;
            final int to = i;
            boolean now = i == STORY && ModGameplay.pendingEvent(civ) != null || i == PEOPLE && (h.revolt || h.plague > 0);
            String label = i == 4 ? "Research" : tabName(i);
            v.btn(i == 4 ? CivView.C_RESEARCH : map.act(() -> open(to)), 2, bw > 104 * dp ? new int[]{Icons.HOME, Icons.CHART, Icons.FLAG, Icons.BOOK, Icons.FLASK}[i] : -1, label, now, bx + k * (bw + 6 * dp), by, bx + k * (bw + 6 * dp) + bw, by + 40 * dp);
            k++;
        }
    }

    private static List<net.notaglitch.SolarSim.mods.ModCivState.Placed> settled(Civ c) { return Homeland.settlements(c); }

    private BuildingDef firstHome() {
        for (BuildingDef d : ModBuildings.definitions()) if (d.map() != null && d.map().settlement() && ModBuildings.mapBlock(view.civ, d, home().place) == null) return d;
        return null;
    }

    private void goals(Canvas c, AgeDef age, float y, float w) {
        float dp = v().dp;
        RectF box = new RectF(8 * dp, y, 8 * dp + w, y + (26 + 16 * age.goals().size()) * dp);
        v().paint.setColor(0xB80B1020);
        c.drawRoundRect(box, 10 * dp, 10 * dp, v().paint);
        v().btn(view.map.act(() -> open(STORY)), 4, 0, null, false, box.left, box.top, box.right, box.bottom);
        text(c, "To the next age", box.left + 10 * dp, y + 16 * dp, 10.5f, light(age.accent()), true, Paint.Align.LEFT, w - 20 * dp);
        float gy = y + 32 * dp;
        for (var g : age.goals()) {
            boolean met = GameModes.met(view.civ, g);
            text(c, (met ? "✓ " : "· ") + cap(GameModes.text(g)), box.left + 10 * dp, gy, 11, met ? GOOD : SOFT, false, Paint.Align.LEFT, w - 20 * dp);
            gy += 16 * dp;
        }
    }

    /** who leads them, in a round window under what the age asks for: the way to their family. A mark shows that somebody would like to join it */
    private void leader(Canvas c, float y) {
        Civ civ = view.civ;
        if (!Lineage.on(civ)) return;
        float dp = v().dp, r = 24 * dp, x = 8 * dp + r + 2 * dp;
        y += r + 2 * dp;
        Paint p = v().paint;
        p.setColor(0xD0141A30);
        c.drawCircle(x, y, r + 2 * dp, p);
        c.save();
        clip.reset();
        clip.addCircle(x, y, r, android.graphics.Path.Direction.CW);
        c.clipPath(clip);
        CommanderView.portrait(c, p, bare(Commander.of(civ)), x - r, y - r, 2 * r, SimView.commanderTime());
        c.restore();
        p.setStyle(Paint.Style.STROKE);
        p.setStrokeWidth(2 * dp);
        p.setColor(asks(civ) ? GOLD : 0x80FFFFFF);
        c.drawCircle(x, y, r + dp, p);
        p.setStyle(Paint.Style.FILL);
        if (asks(civ)) {
            p.setColor(GOLD);
            c.drawCircle(x + r * 0.75f, y - r * 0.75f, 8 * dp, p);
            text(c, "!", x + r * 0.75f, y - r * 0.75f + 4.5f * dp, 13, 0xFF141A30, true, Paint.Align.CENTER, 14 * dp);
        }
        String name = Commander.name(civ);
        v().text.setTextSize(12 * dp);
        v().text.setFakeBoldText(true);
        float w = Math.min(130 * dp, v().text.measureText(name) + 18 * dp);
        p.setColor(0xB80B1020);
        c.drawRoundRect(new RectF(x + r + 5 * dp, y - 12 * dp, x + r + 5 * dp + w, y + 12 * dp), 12 * dp, 12 * dp, p);
        text(c, name, x + r + 14 * dp, y + 4.5f * dp, 12, 0xFFFFFFFF, true, Paint.Align.LEFT, w - 16 * dp);
        v().btn(view.map.act(() -> open(FAMILY)), 4, 0, null, false, x - r, y - r, x + r + 5 * dp + w, y + r);
    }

    private final android.graphics.Path clip = new android.graphics.Path();

    /** somebody would like to be the partner of the one who leads */
    private static boolean asks(Civ c) { return Lineage.on(c) && !Lineage.of(c).suitors.isEmpty(); }

    private void banner(Canvas c, float W, float y, String s) {
        float dp = v().dp, w = Math.min(W - 20 * dp, 620 * dp);
        v().text.setTextSize(12.5f * dp);
        ArrayList<String> ls = v().wrap(s, w - 24 * dp);
        v().paint.setColor(0xE0141A30);
        c.drawRoundRect(new RectF(W / 2 - w / 2, y, W / 2 + w / 2, y + (14 + 17 * ls.size()) * dp), 10 * dp, 10 * dp, v().paint);
        for (int i = 0; i < ls.size(); i++) text(c, ls.get(i), W / 2, y + (19 + 17 * i) * dp, 12.5f, 0xFFFFFFFF, true, Paint.Align.CENTER, w - 20 * dp);
    }

    private void text(Canvas c, String s, float x, float y, float size, int color, boolean bold, Paint.Align align, float w) {
        Paint t = v().text;
        t.setTextAlign(align);
        t.setFakeBoldText(bold);
        v().fitText(s, w, size * v().dp);
        t.setColor(color);
        c.drawText(v().ellipsize(s, w), x, y, t);
        t.setFakeBoldText(false);
    }

    private static int light(int rgb) {
        int r = (rgb >> 16) & 255, g = (rgb >> 8) & 255, b = rgb & 255;
        return 0xFF000000 | (r + 255) / 2 << 16 | (g + 255) / 2 << 8 | (b + 255) / 2;
    }

    static String cap(String s) { return s.isEmpty() ? s : Character.toUpperCase(s.charAt(0)) + s.substring(1); }

    // ---- the pages ----
    void open(int to) {
        tab = to;
        talk = -1;
        view.openOverlay(CivView.O_HOME);
    }

    private int[] tabs() {
        boolean family = Lineage.on(view.civ);
        if (alone(home())) return family ? new int[]{BUILD, PEOPLE, FAMILY, STORY} : new int[]{BUILD, PEOPLE, STORY};
        return family ? new int[]{BUILD, PEOPLE, FAMILY, COUNTRIES, STORY} : new int[]{BUILD, PEOPLE, COUNTRIES, STORY};
    }

    void strip(Canvas c, float left, float right, float y) {
        float dp = v().dp;
        int[] show = tabs();
        float w = (right - left - (show.length - 1) * 5 * dp) / show.length;
        for (int i = 0; i < show.length; i++) {
            float x = left + i * (w + 5 * dp);
            view.drawButton(c, v().btn(C_TAB + show[i], 2, -1, tabName(show[i]), tab == show[i], x, y, x + w, y + 34 * dp));
        }
    }

    /** the page beside this one */
    void beside(int d) {
        int[] show = tabs();
        for (int i = 0; i < show.length; i++) if (show[i] == tab) {
            open(show[Math.floorMod(i + d, show.length)]);
            return;
        }
        open(BUILD);
    }

    void page() {
        if (Ages.now(view.civ) == null) {
            view.text("The mod this galaxy began with is off.", 12, SOFT, false);
            return;
        }
        switch (tab) {
            case PEOPLE: people(); break;
            case COUNTRIES: countries(); break;
            case STORY: story(); break;
            case FAMILY: family(); break;
            default: build();
        }
    }

    /** what a building or choice does, in words */
    static String effects(java.util.Map<String, Double> of, boolean building) {
        StringBuilder out = new StringBuilder();
        for (String k : new String[]{"food", "materials", "wealth", "knowledge", "growth", "stability", "health", "housing", "defense"}) {
            Double x = of.get(k);
            if (x == null || x == 0) continue;
            boolean points = k.equals("stability") || k.equals("health") || building && (k.equals("defense") || k.equals("housing"));
            boolean percent = k.equals("housing") || k.equals("defense");
            String n = points ? num(x) : building && !k.equals("growth") ? num(x) + "/s" : num(percent ? x : x * 100) + "%";
            out.append(out.length() == 0 ? "" : ", ").append(x > 0 ? "+" : "").append(n).append(" ").append(k);
        }
        return out.toString();
    }

    private static String num(double x) {
        String s = String.format(Locale.US, Math.abs(x) >= 10 ? "%.0f" : Math.abs(x) >= 1 ? "%.1f" : "%.2f", x);
        while (s.indexOf('.') > 0 && (s.endsWith("0") || s.endsWith("."))) {
            boolean dot = s.endsWith(".");
            s = s.substring(0, s.length() - 1);
            if (dot) break;
        }
        return s;
    }

    static String legacy(java.util.Map<net.notaglitch.solarsim.api.sim.ModifierKey, Double> of) {
        StringBuilder out = new StringBuilder();
        for (var e : of.entrySet()) out.append(out.length() == 0 ? "" : ", ").append(String.format(Locale.US, "%+.0f%% ", (e.getValue() - 1) * 100)).append(plain(e.getKey()));
        return out.toString();
    }

    private static String plain(net.notaglitch.solarsim.api.sim.ModifierKey k) {
        return switch (k) {
            case CREDITS_INCOME_MULT -> "credits";
            case FOOD_INCOME_MULT -> "food";
            case STRUCTURALS_INCOME_MULT -> "structurals";
            case VOLATILES_INCOME_MULT -> "volatiles";
            case EXOTICS_INCOME_MULT -> "exotics";
            case SCIENCE_RATE_MULT -> "science";
            case UPKEEP_COST_MULT -> "upkeep";
            case LAUNCH_FUEL_COST_MULT -> "launch fuel";
            case CRAFT_COST_MULT -> "craft costs";
            case CRAFT_SPEED_MULT -> "craft speed";
            case POPULATION_CAP_MULT -> "room for people";
            case POPULATION_GROWTH_MULT -> "population growth";
            case COMBAT_ATTACK_MULT -> "attack";
            case COMBAT_DEFENSE_MULT -> "defense";
            default -> k.name().toLowerCase(Locale.US).replace('_', ' ');
        };
    }

    private void build() {
        Civ civ = view.civ;
        float dp = v().dp;
        ArrayList<BuildingDef> now = new ArrayList<>(), later = new ArrayList<>();
        for (BuildingDef d : ModBuildings.definitions()) {
            if (d.map() == null || Ages.locked(civ, d.id().namespace()) || Ages.block(civ, d.map().age(), d.map().lastAge()) != null) continue;
            (d.requiredTech() == null || ModGameplay.unlocked(civ, d.requiredTech()) ? now : later).add(d);
        }
        now.sort((a, b) -> a.map().settlement() != b.map().settlement() ? a.map().settlement() ? -1 : 1 : Double.compare(cost(a), cost(b)));
        for (BuildingDef d : now) {
            String no = ModBuildings.mapBlock(civ, d, home().place);
            RectF r = view.rowCard(82 * dp, 0x1A66C8FF);
            picture(r, d);
            float tx = 62 * dp, tw = r.width() - tx - 108 * dp;
            int have = ModBuildings.count(civ, d);
            view.rowText(r, Ages.word(d) + (have > 0 ? " × " + have : ""), tx, 20 * dp, 13, 0xFFFFFFFF, true, tw);
            view.rowText(r, d.description(), tx, 36 * dp, 10.5f, SOFT, false, r.width() - tx - 12 * dp);
            String does = d.map().settlement() ? "Room for people, and land" : effects(d.map().home(), true);
            if (d.map().workers() > 0) does += (does.isEmpty() ? "" : " · ") + num(d.map().workers()) + (d.map().workers() == 1 ? " worker" : " workers");
            if (!d.map().legacy().isEmpty()) does += (does.isEmpty() ? "" : " · ") + "later " + legacy(d.map().legacy());
            view.rowText(r, does, tx, 53 * dp, 10.5f, GOOD, false, r.width() - tx - 12 * dp);
            String cost = Homeland.costs(civ, d.buildCosts(), Homeland.costScale(civ, d));
            view.rowText(r, no == null || no.startsWith("Insufficient") ? "Costs " + cost : no, tx, 70 * dp, 10.5f, no == null ? DIM : 0xFFFFCA80, false, tw);
            view.obtn(view.modAction(() -> view.map.startPlacing(d)), "Place", Icons.PICK, false, no == null, r.right - 102 * dp, r.top + 42 * dp, r.right - 8 * dp, r.bottom - 8 * dp);
        }
        if (!later.isEmpty()) view.heading("After more research");
        for (BuildingDef d : later) {
            RectF r = view.rowCard(40 * dp, 0x10FFFFFF);
            view.rowText(r, Ages.word(d), 14 * dp, 17 * dp, 12, SOFT, true, r.width() - 28 * dp);
            view.rowText(r, "Requires " + ModGameplay.techName(d.requiredTech()), 14 * dp, 32 * dp, 10.5f, DIM, false, r.width() - 28 * dp);
        }
    }

    private static double cost(BuildingDef d) {
        double n = 0;
        for (double x : d.buildCosts().values()) n += x;
        return n;
    }

    private void picture(RectF r, BuildingDef d) {
        float dp = v().dp;
        var p = new net.notaglitch.SolarSim.mods.ModCivState.Placed();
        p.level = 2;
        view.map.thing(view.oc, d, p, r.left + 32 * dp, r.top + (d.map().settlement() ? 44 : 56) * dp, (d.map().settlement() ? 11 : 16) * dp, 0, 1);
    }

    private void people() {
        Civ civ = view.civ;
        HomeState h = home();
        float dp = v().dp;
        Homeland.Sums s = Homeland.sums(civ);
        view.commanderCard();
        view.text(Civ.fmt(h.people) + " people in " + Homeland.settlements(civ).size() + " of " + Homeland.settlementLimit(h) + " settlements, with room for " + Civ.fmt(s.room), 13, 0xFFFFFFFF, true);
        view.text(s.needed > s.workers ? "Your buildings need " + Civ.fmt(s.needed) + " workers and have " + Civ.fmt(s.workers) + ", so they make " + num(s.staffed * 100) + "%"
                : Civ.fmt(s.workers - s.needed) + " of " + Civ.fmt(s.workers) + " workers are free: they gather food and materials", 11.5f, s.needed > s.workers ? 0xFFFFCA80 : SOFT, false);
        gauge("Stability", h.stability, s.stability, h.stability < 18 ? "Close to revolution" : h.stability < 35 ? "Restless" : h.stability < 65 ? "Calm" : "Content");
        gauge("Health", h.health, s.health, h.health < 30 ? "Sickly" : h.health < 60 ? "Fair" : "Good");
        if (h.plague > 0) {
            view.heading("Plague");
            view.text("It lasts about " + (int) Math.ceil(h.plagueLeft) + " seconds more. What will you do?", 12, 0xFFFFCA80, false);
            String[] what = {"Costs nothing, kills the most", "Far fewer die, but trade suffers and people are unhappy", "Fewest die and it ends soonest. Costs wealth all the while", "Fewer die, and trade stops"};
            for (int i = 0; i < Homeland.RESPONSES.length; i++) {
                row(Homeland.RESPONSES[i], what[i], h.response == i ? "Chosen" : null, h.response == i ? "Chosen" : "Choose", "plague", i);
            }
        }
        for (String g : Homeland.groups(civ)) {
            boolean forced = h.revolt && g.equals("government");
            view.heading(cap(g.replace('_', ' ')) + (forced ? " · your people demand a new one" : ""));
            for (ChoiceDef d : Homeland.options(civ, g)) {
                String no = Homeland.chooseBlock(civ, d);
                boolean mine = d.id().toString().equals(h.choices.get(g));
                String does = effects(d.home(), false), after = legacy(d.legacy());
                RectF r = view.rowCard(74 * dp, mine ? 0x3066C8FF : 0x1A66C8FF);
                view.rowText(r, Ages.word(d.id(), d.name()), 14 * dp, 20 * dp, 13, 0xFFFFFFFF, true, r.width() - 130 * dp);
                view.rowText(r, d.description(), 14 * dp, 37 * dp, 10.5f, SOFT, false, r.width() - 130 * dp);
                view.rowText(r, does + (after.isEmpty() ? "" : (does.isEmpty() ? "" : " · ") + "later " + after), 14 * dp, 56 * dp, 10.5f, no == null || mine ? GOOD : DIM, false, r.width() - 130 * dp);
                view.obtn(view.modAction(() -> view.order("choose", d.id())), mine && !forced ? "Yours" : no == null ? "Choose" : no.startsWith("The last") ? "Too soon" : "Refused",
                        Icons.PICK, mine, no == null, r.right - 112 * dp, r.top + 18 * dp, r.right - 8 * dp, r.bottom - 18 * dp);
            }
        }
        view.heading("Soldiers");
        view.text(Civ.fmt(h.army) + " under arms. Altogether your strength is " + Civ.fmt(s.power), 12, SOFT, false);
        row("Train 2", "Costs " + Civ.fmt(2 * Homeland.soldierCost(h)) + " wealth, and food and wages for as long as they serve", Homeland.soldierBlock(civ, 2), "Train", "train");
        if (h.army > 0) row("Send some home", "They no longer have to be fed and paid", null, "Dismiss", "dismiss");
    }

    private void gauge(String name, double now, double goal, String word) {
        float dp = v().dp;
        RectF r = view.rowCard(40 * dp, 0x14FFFFFF);
        view.rowText(r, name + " " + num(now) + " · " + word, 14 * dp, 17 * dp, 12, 0xFFFFFFFF, true, r.width() * 0.6f);
        String to = Math.abs(goal - now) < 2 ? "Steady" : goal > now ? "Rising to " + num(Math.min(100, goal)) : "Falling to " + num(Math.max(0, goal));
        view.rowText(r, to, r.width() * 0.66f, 17 * dp, 11, goal < now - 2 ? 0xFFFFCA80 : GOOD, false, r.width() * 0.32f);
        Paint p = v().paint;
        RectF b = new RectF(r.left + 14 * dp, r.top + 26 * dp, r.right - 14 * dp, r.top + 32 * dp);
        p.setColor(0x33FFFFFF);
        view.oc.drawRoundRect(b, 3 * dp, 3 * dp, p);
        b.right = b.left + b.width() * (float) Math.max(0.01, Math.min(1, now / 100));
        p.setColor(now < 20 ? BAD : now < 45 ? GOLD : GOOD);
        view.oc.drawRoundRect(b, 3 * dp, 3 * dp, p);
    }

    /** a row with one button that gives an order (ModOrders); block says why it can't be pressed */
    private void row(String title, String text, String block, String label, Object... order) {
        float dp = v().dp;
        RectF r = view.rowCard(56 * dp, 0x1A66C8FF);
        view.rowText(r, title, 14 * dp, 21 * dp, 12.5f, 0xFFFFFFFF, true, r.width() - 136 * dp);
        view.rowText(r, block == null || block.equals("Chosen") ? text : block, 14 * dp, 40 * dp, 10.5f, block == null ? SOFT : DIM, false, r.width() - 136 * dp);
        view.obtn(view.modAction(() -> view.order(order)), label, Icons.PICK, false, block == null, r.right - 112 * dp, r.top + 10 * dp, r.right - 8 * dp, r.bottom - 10 * dp);
    }

    private void countries() {
        Civ civ = view.civ;
        HomeState h = home();
        if (talk >= 0 && talk < h.tribes.size() && h.tribes.get(talk).met) {
            tribe(talk, h.tribes.get(talk));
            return;
        }
        tribes();
        if (h.countries.isEmpty()) return;
        double mine = Homeland.sums(civ).power;
        view.text("Your strength is " + Civ.fmt(mine) + " and you hold " + Homeland.regions(h, 0) + (Homeland.regions(h, 0) == 1 ? " region" : " regions"), 12.5f, 0xFFFFFFFF, true);
        for (int i = 0; i < h.countries.size(); i++) {
            HomeState.Country k = h.countries.get(i);
            view.heading(k.name + (k.gone ? " · gone" : k.war ? " · at war" : k.trade ? " · trading" : ""));
            if (k.gone) continue;
            crowd(Lineage.country(k));
            boolean beside = Homeland.borders(view.map.map, h, i + 1, 0);
            view.text("Strength " + Civ.fmt(k.power) + " · " + Homeland.regions(h, i + 1) + (Homeland.regions(h, i + 1) == 1 ? " region · " : " regions · ") + (k.attitude > 30 ? "Friendly" : k.attitude > -10 ? "Neutral" : k.attitude > -40 ? "Wary" : "Hostile") + (beside ? " · shares a border with you" : ""),
                    11.5f, k.war ? BAD : SOFT, false);
            if (k.war) row("Make peace", "Costs " + Civ.fmt(Homeland.peaceCost(h, k)) + " wealth", Homeland.peaceBlock(civ, k), "Peace", "peace", i);
            else {
                if (!k.trade) row("Open trade", "More wealth and knowledge for you", Homeland.tradeBlock(civ, k), "Trade", "friends", i);
                row("Send gifts", "Costs " + Civ.fmt(Homeland.giftCost(h)) + " wealth. They will like you better", Homeland.giftBlock(civ, k), "Send", "gift", i);
                row("Declare war", "Battles are fought over the land along your borders", null, "War", "war", i);
            }
        }
    }

    /** the tribes you have met, as the native peoples of other worlds are listed */
    private void tribes() {
        HomeState h = home();
        if (!Homeland.anyMet(h)) return;
        float dp = v().dp;
        view.heading("Other tribes");
        for (int i = 0; i < h.tribes.size(); i++) {
            HomeState.Tribe t = h.tribes.get(i);
            if (!t.met) continue;
            final int n = i;
            int col = CivView.nativeColor(t.status);
            RectF row = view.rowCard(78 * dp, (col & 0xFFFFFF) | 0x1C000000);
            float x = portrait(row, Lineage.folk(view.civ, Lineage.tribe(t)), 6 * dp, 64 * dp), w = row.width() - x - 116 * dp;
            view.rowText(row, "The " + t.name, x, 22 * dp, 14, col, true, w);
            view.rowText(row, Homeland.ageName(view.civ, t) + (t.shares ? " · learning with you" : "") + where(t), x, 41 * dp, 11, SOFT, false, w);
            view.rowText(row, Natives.STATUS[t.status] + " · " + Civ.moodName(t.mood).toLowerCase(Locale.US), x, 60 * dp, 10.5f, 0x99FFFFFF, false, w);
            view.obtn(view.modAction(() -> talk = n), "Talk", Icons.FLAG, false, true, row.right - 112 * dp, row.top + 18 * dp, row.right - 10 * dp, row.bottom - 18 * dp);
        }
    }

    /** some of the people of a tribe or a country, side by side */
    private void crowd(String from) {
        float dp = v().dp;
        RectF r = view.rowCard(74 * dp, 0x14FFFFFF);
        if (r.bottom < view.content.top || r.top > view.content.bottom) return;
        PeopleArt.Look elder = Lineage.folk(view.civ, from);
        int n = Math.max(3, Math.min(9, (int) (r.width() / (46 * dp)))), age = Commander.age(view.civ);
        for (int i = 0; i < n; i++) {
            PeopleArt.Look k = i == n / 2 ? elder : one(from, elder, i, age);
            PeopleArt.person(view.oc, v().paint, k, r.left + 10 * dp + (r.width() - 20 * dp) * (i + 0.5f) / n, r.bottom - 8 * dp, 46 * dp, i > n / 2, 0, SimView.commanderTime() + i * 1.7f, 0, 1);
        }
        v().paint.setShader(null);
        v().paint.setStyle(Paint.Style.FILL);
        v().paint.setAlpha(255);
    }

    private final java.util.LinkedHashMap<String, PeopleArt.Look> faces = new java.util.LinkedHashMap<>();
    /** one of a tribe or country, always the same for the same number */
    PeopleArt.Look one(String from, PeopleArt.Look elder, int i, int age) {
        if (faces.size() > 160) faces.clear();
        return faces.computeIfAbsent(view.civ.homeSys + from + "|" + i + "|" + age + "|" + elder.kind + "|" + elder.skin, x -> {
            PeopleArt.Look k = Kin.kin(elder, from.hashCode() * 31L + i, age);
            k.child = i % 4 == 3 && k.kind != PeopleArt.ROBOT;
            return k;
        });
    }

    private String where(HomeState.Tribe t) {
        PlanetMap m = view.map.map;
        return m == null || t.seat >= m.name.length ? "" : " · " + m.name[t.seat];
    }

    /** one tribe: who they are, and what you can do */
    private void tribe(int i, HomeState.Tribe t) {
        Civ civ = view.civ;
        HomeState h = home();
        float dp = v().dp, x = view.content.left + 4 * dp;
        view.obtn(view.modAction(() -> talk = -1), "All neighbors", Icons.LEFT, false, true, x, view.oy, x + 196 * dp, view.oy + 36 * dp);
        view.oy += 44 * dp;
        crowd(Lineage.tribe(t));
        view.text("The " + t.name, 17, CivView.nativeColor(t.status), true);
        view.text(Homeland.ageName(civ, t) + where(t) + (t.shares ? ". They go through the ages with you." : "."), 11.5f, SOFT, false);
        view.text(Natives.STATUS[t.status] + String.format(Locale.US, " · Attitude: %s (%+.0f)", Civ.moodName(t.mood), t.mood), 12.5f, 0xFFFFFFFF, true);
        view.heading("What to do");
        if (t.status < Natives.TRADE) row("Trade", "More wealth and knowledge for you. They like you better for it", Homeland.tribeTradeBlock(civ, t), "Trade", "tribe", i, "trade");
        else if (t.status != Natives.ALLY) row("Ally", "They share more of what they have", Homeland.allyBlock(civ, t), "Ally", "tribe", i, "ally");
        if (!t.shares) row("Share your age", "They learn what you know, and go through the ages with you", Homeland.shareBlock(civ, t), "Teach", "tribe", i, "share");
        row("Send gifts", "Costs " + Civ.fmt(Homeland.tribeGift(h)) + " food." + (t.gift > 0 ? " They had gifts not long ago, so these mean less" : " They will like you better"), Homeland.tribeGiftBlock(civ, t), "Give", "tribe", i, "gift");
    }

    // ---- the family ----

    /** a row with someone's picture; the text begins at the returned place */
    private float portrait(RectF r, PeopleArt.Look k, float x, float size) {
        float dp = v().dp, y = r.centerY() - size / 2;
        if (r.bottom > view.content.top && r.top < view.content.bottom) {
            v().paint.setColor(0x26FFFFFF);
            view.oc.drawRoundRect(new RectF(r.left + x, y, r.left + x + size, y + size), 10 * dp, 10 * dp, v().paint);
            CommanderView.portrait(view.oc, v().paint, bare(k), r.left + x, y, size, SimView.commanderTime());
        }
        return x + size + 10 * dp;
    }

    private final java.util.HashMap<PeopleArt.Look, PeopleArt.Look> faced = new java.util.HashMap<>();
    /** in a picture nobody wears a visor: it is about their face */
    private PeopleArt.Look bare(PeopleArt.Look k) {
        PeopleArt.Look face = k.of == null ? k : k.of[PeopleArt.MixArt.HEAD];
        if (face.kind != PeopleArt.ASTRO || face.head == 0) return k;
        if (faced.size() > 160) faced.clear();
        return faced.computeIfAbsent(k, x -> {
            PeopleArt.Look to = Looks.copy(x);
            (to.of == null ? to : to.of[PeopleArt.MixArt.HEAD]).head = 0;
            return to;
        });
    }

    private void family() {
        Civ civ = view.civ;
        HomeState.Family f = Lineage.of(civ);
        if (!Lineage.on(civ)) {
            view.text("Your story has just begun.", 12, SOFT, false);
            return;
        }
        float dp = v().dp;
        HomeState.Family.Head h = f.head();
        int n = f.heads.size();
        double gone = Lineage.gone(civ);
        RectF r = view.rowCard(92 * dp, 0x24F2C14E);
        float x = portrait(r, Commander.of(civ), 8 * dp, 76 * dp), w = r.width() - x - 12 * dp;
        if (h.with != null) w -= 84 * dp;
        view.rowText(r, h.name, x, 26 * dp, 17, 0xFFFFFFFF, true, w);
        view.rowText(r, (n == 1 ? "Founder of the family" : ordinal(n) + " of the family") + (h.with == null ? "" : ", with " + h.with.name), x, 45 * dp, 11.5f, SOFT, false, w);
        view.rowText(r, "Leads since " + Homeland.date(h.year) + (gone < 0.25 ? " · young" : gone < Lineage.OLD ? "" : gone < 0.85 ? " · growing old" : " · very old"), x, 62 * dp, 11, DIM, false, w);
        Paint p = v().paint;
        RectF b = new RectF(r.left + x, r.top + 73 * dp, r.left + x + w, r.top + 78 * dp);
        p.setColor(0x33FFFFFF);
        view.oc.drawRoundRect(b, 2.5f * dp, 2.5f * dp, p);
        b.right = b.left + b.width() * (float) Math.max(0.01, gone);
        p.setColor(GOLD);
        view.oc.drawRoundRect(b, 2.5f * dp, 2.5f * dp, p);
        if (h.with != null) portrait(r, Lineage.look(civ, n - 1, true), r.width() - 84 * dp, 76 * dp);

        if (h.with == null) {
            view.heading("A partner for " + h.name);
            if (f.suitors.isEmpty()) view.text("Nobody has asked yet. Three people soon will.", 12, SOFT, false);
            else view.text("Their children will take after both of them. If you don't choose, the family will.", 12, SOFT, false);
            for (HomeState.Family.Kin k : f.suitors) {
                RectF s = view.rowCard(74 * dp, 0x1A66C8FF);
                float sx = portrait(s, Lineage.suitor(civ, k), 6 * dp, 62 * dp);
                view.rowText(s, k.name, sx, 31 * dp, 14, 0xFFFFFFFF, true, s.width() - sx - 120 * dp);
                view.rowText(s, cap(Lineage.from(k.from)), sx, 50 * dp, 11, SOFT, false, s.width() - sx - 120 * dp);
                view.obtn(view.modAction(() -> view.order("family", "partner", k.seed)), "Choose", Icons.PICK, false, true, s.right - 112 * dp, s.top + 18 * dp, s.right - 8 * dp, s.bottom - 18 * dp);
            }
            if (!f.suitors.isEmpty()) row("Let the family choose", "They know each other well", null, "Leave it", "family", "any");
        } else {
            view.heading(f.children.size() == 1 ? "Their child" : "Their children");
            if (f.children.isEmpty()) view.text(civ.robotic() ? "The plans for the first of them are being drawn." : "None yet.", 12, SOFT, false);
            for (int i = 0; i < f.children.size(); i++) {
                HomeState.Family.Kin k = f.children.get(i);
                boolean heir = i == f.heir, grown = Lineage.grown(civ, k);
                RectF s = view.rowCard(74 * dp, heir ? 0x24F2C14E : 0x14FFFFFF);
                float sx = portrait(s, Lineage.child(civ, k), 6 * dp, 62 * dp);
                view.rowText(s, k.name, sx, 31 * dp, 14, 0xFFFFFFFF, true, s.width() - sx - 120 * dp);
                view.rowText(s, heir ? "Will lead after " + h.name : grown ? "Grown up" : "A child", sx, 50 * dp, 11, heir ? GOLD : SOFT, false, s.width() - sx - 120 * dp);
                if (f.children.size() > 1) view.obtn(view.modAction(() -> view.order("family", "heir", k.seed)), heir ? "Heir" : "Make heir", Icons.PICK, heir, !heir, s.right - 112 * dp, s.top + 18 * dp, s.right - 8 * dp, s.bottom - 18 * dp);
            }
        }
        if (n > 1) tree();
    }

    /** all who led them, back to the founder. In the space ages too */
    void tree() {
        Civ civ = view.civ;
        HomeState.Family f = Lineage.of(civ);
        float dp = v().dp;
        boolean home = Homeland.on(civ);
        view.heading(home ? "Those who came before" : "The family that led your people here");
        Paint p = v().paint;
        for (int i = f.heads.size() - (home ? 2 : 1); i >= 0; i--) {
            HomeState.Family.Head h = f.heads.get(i);
            RectF r = view.rowCard(62 * dp, 0x10FFFFFF);
            if (r.bottom < view.content.top || r.top > view.content.bottom) continue;
            float size = 50 * dp;
            if (i > 0) { // to the one before
                p.setColor(0x80F2C14E);
                view.oc.drawRect(r.left + 30 * dp, r.bottom - 6 * dp, r.left + 32 * dp, r.bottom + 12 * dp, p);
            }
            float x = portrait(r, Lineage.look(civ, i, false), 6 * dp, size);
            if (h.with != null) x = portrait(r, Lineage.look(civ, i, true), x - 6 * dp, size);
            view.rowText(r, h.with == null ? h.name : h.name + " and " + h.with.name, x, 25 * dp, 13, 0xFFFFFFFF, true, r.width() - x - 10 * dp);
            view.rowText(r, (i == 0 ? "Founder · " : "") + "from " + Homeland.date(h.year) + (h.with == null || h.with.from.isEmpty() ? "" : " · " + h.with.name + " came " + Lineage.from(h.with.from)), x, 43 * dp, 10.5f, SOFT, false, r.width() - x - 10 * dp);
        }
    }

    private static String ordinal(int n) { return n + (n % 100 / 10 == 1 ? "th" : n % 10 == 1 ? "st" : n % 10 == 2 ? "nd" : n % 10 == 3 ? "rd" : "th"); }

    private void story() {
        AgeDef age = Ages.now(view.civ);
        view.text(age.name(), 16, light(age.accent()), true);
        view.text(age.description(), 12, SOFT, false);
        view.heading("To the next age");
        for (var g : age.goals()) {
            boolean met = GameModes.met(view.civ, g);
            view.text((met ? "✓ " : "· ") + cap(GameModes.text(g)), 12.5f, met ? GOOD : SOFT, false);
        }
        view.modEventRows();
        view.modQuestRows();
    }
}
