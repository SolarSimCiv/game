package net.notaglitch.SolarSim;

import android.content.SharedPreferences;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import net.notaglitch.SolarSim.mods.ModCivState;
import net.notaglitch.SolarSim.mods.ModManager;
import net.notaglitch.solarsim.api.ModId;

/**
 * VS. multiplayer: a single shared galaxy with a separate persistent civilization per identity.
 * Co-op's shared-resource diff merger is deliberately not used here.
 *
 * Alpha limitation: identity tokens are continuity identifiers, not authenticated accounts.
 * The owning client runs its economy and submits validated snapshots to the host, which persists them.
 */
final class VsGame {
    static final String HOST = "HOST";
    final Coop coop;
    final SimView v;
    final Net net;
    final String prefix;
    final LinkedHashMap<String, Profile> profiles = new LinkedHashMap<>();
    final HashSet<String> alliances = new HashSet<>();
    final HashMap<String, String> invitations = new HashMap<>();
    /** Undirected war state for pairs of distinct civilizations (persisted independently of alliances). */
    final HashSet<String> wars = new HashSet<>();
    /** Directed aggression history: attacker~defender, persisted across peace. */
    final HashSet<String> aggressions = new HashSet<>();
    /** One pending bilateral peace request per war pair; not binding until accepted. */
    final HashMap<String, String> peaceOffers = new HashMap<>();
    /** Bilateral Shared star charts treaties (undirected tokenA~tokenB, persisted). */
    final HashSet<String> sharedCharts = new HashSet<>();
    final HashMap<String, String> chartOffers = new HashMap<>();
    /** Bilateral Cohabitation treaties (undirected tokenA~tokenB, persisted). */
    final HashSet<String> cohabitations = new HashSet<>();
    final HashMap<String, String> cohabOffers = new HashMap<>();
    /** Host-authoritative Map territory missions, point-in-time intel, and cooldowns (ownerToken~targetToken). */
    final LinkedHashMap<String, Recon.Mission> vsReconMissions = new LinkedHashMap<>();
    final LinkedHashMap<String, Recon.Intel> vsReconIntel = new LinkedHashMap<>();
    final HashMap<String, Double> vsReconCooldown = new HashMap<>();
    final java.util.Random reconRng = new java.util.Random();
    double lastReconTickDay = Double.NaN;
    long lastPersist;
    /** the galaxy's native peoples as the host has them; each civilization has its own standing with them */
    final ArrayList<Natives.People> natives = new ArrayList<>();
    /** everyone's people begin before space travel here, whenever they join (Homeland) */
    final boolean ages;
    private double nativeDay = Double.NaN;
    private long nativesSent;

    static final class Profile {
        final String token;
        Civ civ;
        Net.Peer peer;
        String name;
        final int species;
        /** before space travel: the ground of their homeworld, seconds not yet run, and when they last heard from it */
        PlanetMap ground;
        double rest;
        long toldAt;
        /** the host's mods and this civilization (ModSimulation), and what their rules have been told of it */
        Object mods;
        final ModWatch watch = new ModWatch();
        /** the mods whose code can't run on this player's device, so the host runs it for them */
        java.util.Set<String> codeless = java.util.Set.of();
        /** nothing of it has come from its player yet */
        boolean fresh;
        /** what mods added to it as the player last sent it, and as it was before the host's mods changed something */
        String theirMods, modsBefore, before;
        /** changes by the host's mods that the player's own game may not have made yet */
        final ArrayList<Change> changes = new ArrayList<>();
        int seq;
        Profile(String token, Civ civ, String name) {
            this.token = token;
            this.civ = civ;
            this.name = name;
            this.species = civ.species;
        }
        int seat() {
            return token.equals(HOST) ? 0 : peer != null && peer.alive ? peer.id : -1;
        }
    }

    /** what the host's mods did to a civilization its player runs */
    static final class Change {
        final Coop.Diff diff;
        final String mods;
        final boolean won;
        Change(Coop.Diff diff, String mods, boolean won) {
            this.diff = diff;
            this.mods = mods;
            this.won = won;
        }
    }

    VsGame(Coop coop) {
        this.coop = coop;
        this.v = coop.v;
        this.net = coop.net;
        this.prefix = "vs." + v.currentSlot + ".";
        if (!net.dedicated && v.civ != null)
            profiles.put(HOST, new Profile(HOST, v.civ, net.myName));
        SharedPreferences p = v.prefs();
        ages = Homeland.on(v.civ) || p.getString(prefix + "ages", "").equals("1");
        for (String token : p.getString(prefix + "players", "").split(",")) {
            if (!validToken(token)) continue;
            Civ saved = Civ.load(p.getString(prefix + "player." + token, null));
            if (saved != null) saved.modState.load(p.getString(prefix + "mods." + token, ""));
            if (saved != null)
                profiles.put(token, new Profile(token, saved, p.getString(prefix + "name." + token, "Player")));
        }
        for (String pair : p.getString(prefix + "alliances", "").split(",")) {
            String[] ids = pair.split("~", -1);
            if (ids.length == 2 && profiles.containsKey(ids[0]) && profiles.containsKey(ids[1])
                    && !ids[0].equals(ids[1])) alliances.add(key(ids[0], ids[1]));
        }
        for (String pair : p.getString(prefix + "attacks", "").split(",")) {
            String[] ids = pair.split("~",-1);
            if (ids.length == 2 && profiles.containsKey(ids[0]) && profiles.containsKey(ids[1])
                    && !ids[0].equals(ids[1])) aggressions.add(pair);
        }
        for (String pair : p.getString(prefix + "wars", "").split(",")) {
            String[] ids = pair.split("~", -1);
            if (ids.length == 2 && profiles.containsKey(ids[0]) && profiles.containsKey(ids[1])
                    && !ids[0].equals(ids[1]) && !alliances.contains(key(ids[0], ids[1])))
                wars.add(key(ids[0], ids[1]));
        }
        for (String pair : p.getString(prefix + "charts", "").split(",")) {
            String[] ids = pair.split("~", -1);
            if (ids.length == 2 && profiles.containsKey(ids[0]) && profiles.containsKey(ids[1])
                    && !ids[0].equals(ids[1]) && !wars.contains(key(ids[0], ids[1])))
                sharedCharts.add(key(ids[0], ids[1]));
        }
        for (String pair : p.getString(prefix + "cohab", "").split(",")) {
            String[] ids = pair.split("~", -1);
            if (ids.length == 2 && profiles.containsKey(ids[0]) && profiles.containsKey(ids[1])
                    && !ids[0].equals(ids[1]) && !wars.contains(key(ids[0], ids[1])))
                cohabitations.add(key(ids[0], ids[1]));
        }
        for (String line : p.getString(prefix + "recon.missions", "").split("\n")) {
            if (line.isEmpty()) continue;
            Recon.Mission m = Recon.parseMission(line.split("\t", -1));
            if (m != null && !m.targetKey.isEmpty()) vsReconMissions.put(m.targetKey, m);
        }
        for (String line : p.getString(prefix + "recon.intel", "").split("\n")) {
            if (line.isEmpty()) continue;
            Recon.Intel in = Recon.parseIntel(line.split("\t", -1));
            if (in != null && !in.targetKey.isEmpty()) vsReconIntel.put(in.targetKey, in);
        }
        for (String line : p.getString(prefix + "recon.cooldown", "").split("\n")) {
            String[] f = line.split("\t", -1);
            if (f.length >= 2) {
                try {
                    double d = Double.parseDouble(f[1]);
                    if (d > 0) vsReconCooldown.put(f[0], d);
                } catch (NumberFormatException ignored) { }
            }
        }
        for (String line : p.getString(prefix + "natives", "").split("\n")) try {
            if (!line.isEmpty()) natives.add(Natives.read(line.split("\t", -1)));
        } catch (RuntimeException damaged) {
            SolarSimLog.log("VS", "WARN", "A native people in the save couldn't be read");
        }
        lastPersist = System.currentTimeMillis();
    }

    static boolean validToken(String id) {
        return id != null && id.matches("[0-9a-f]{8}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{12}");
    }

    static String key(String a, String b) {
        return a.compareTo(b) < 0 ? a + "~" + b : b + "~" + a;
    }

    Profile bySeat(int id) {
        if (id == 0) return net.dedicated ? null : profiles.get(HOST);
        for (Profile p : profiles.values()) if (p.seat() == id) return p;
        return null;
    }

    /** the native peoples are in the galaxy before anyone founds a civilization in it */
    private void settleNatives() {
        if (v.civ == null || v.galaxy == null || !v.civ.nativesOn) return;
        if (!v.civ.nativesPlaced) Natives.place(v.civ, v.galaxy);
        if (natives.isEmpty()) for (Natives.People n : v.civ.natives) natives.add(Natives.copy(n));
    }

    /** who rules which native people, but not this one */
    private HashMap<Integer, String> rulers(Profile but) {
        HashMap<Integer, String> out = new HashMap<>();
        for (Profile p : profiles.values()) if (p != but && p.civ != null)
            for (Natives.People n : p.civ.natives) if (n.yours()) out.put(n.id, Recon.civDisplayName(p.civ, p.name));
        return out;
    }

    /** the native peoples' days: they come on as fast as the best company they keep lets them */
    void nativesDay(double day) {
        settleNatives();
        if (Double.isNaN(nativeDay) || day < nativeDay) nativeDay = day;
        double dt = Math.min(30, day - nativeDay);
        if (dt < 1 || natives.isEmpty()) return;
        nativeDay = day;
        for (int i = natives.size() - 1; i >= 0; i--) {
            Natives.People w = natives.get(i);
            Galaxy.StarSys st = w.sys < v.galaxy.systems.size() ? v.galaxy.systems.get(w.sys) : null;
            if (st == null || st.merged || st.remnant) {
                natives.remove(i);
                continue;
            }
            int best = Natives.NEUTRAL;
            boolean beside = false;
            for (Profile p : profiles.values()) {
                Natives.People n = Natives.byId(p.civ, w.id);
                if (n != null && n.status != Natives.LOST) best = n.yours() ? n.status : best == Natives.RULED ? best : Math.max(best, n.status);
                Civ.Colony c = p.civ.colony(w.sys, w.body);
                beside |= c != null && c.settled;
            }
            Natives.grow(w, best, beside, dt);
        }
    }

    // ---- before space travel: the host runs every player's people, so that nobody's own game has a say in it ----

    private long homesAt;

    /** anyone has reached space, so the galaxy's days go by */
    boolean spaceOpen() {
        if (ages) for (Profile p : profiles.values()) if (!Homeland.on(p.civ)) return true;
        return false;
    }

    /** makes a player's people the ones Homeland is asked about */
    void attend(Profile p) {
        PlanetMap.keep = Math.max(PlanetMap.keep, Math.min(300, profiles.size() + 4));
        if (p.ground == null) p.ground = PlanetMap.of(v.renderer, v.bodyOf(p.civ.homeSys, p.civ.homeBody));
        p.civ.galaxyRef = v.galaxy;
        p.civ.modState.vanilla = p.civ.res;
        if (p.ground != null) Homeland.look(p.ground);
    }

    /** time goes by for the people of everyone who is here; those of the hosting player have the screen's clock */
    void homes() {
        if (!ages) return;
        long now = android.os.SystemClock.uptimeMillis();
        double dt = homesAt == 0 || v.paused ? 0 : Math.max(0, Math.min(250, now - homesAt)) / 1000.0;
        homesAt = now;
        boolean any = false;
        for (Profile p : new ArrayList<>(profiles.values())) {
            if (p.token.equals(HOST) || p.peer == null || !p.peer.alive || !Homeland.on(p.civ)) continue;
            p.rest = Math.min(4, p.rest + dt * v.speed());
            if (p.rest < 1) continue;
            any = true;
            attend(p);
            p.civ.day = v.civ.day; // should they reach space in this very step
            p.civ.hooks = SimHooks.player(v, p);
            ModManager mm = ModManager.get();
            if (mm != null) mm.refreshEffects(p.civ.modState, p.civ.fx, true);
            for (; p.rest >= 1 && Homeland.on(p.civ); p.rest--) Homeland.step(p.civ, v.galaxy, p.ground);
            if (Homeland.on(p.civ)) p.civ.hooks.tick();
            p.before = null; // before space travel all of it is told anyway
            if (!p.civ.events.isEmpty()) {
                StringBuilder news = new StringBuilder();
                for (String e : p.civ.events) news.append(p.civ.say(e)).append('\n');
                p.civ.events.clear();
                p.peer.send("VS_NEWS", news.toString());
            }
            if (!Homeland.on(p.civ)) reached(p);
            else if (now - p.toldAt >= 900) tellHome(p);
        }
        if (any) Ages.speak(v.civ);
    }

    /** a player's people have reached space: from here on their own game runs them, as in any Versus */
    void reached(Profile p) {
        if (net.dedicated && Homeland.on(v.civ)) v.civ.modState.home.done = true; // the galaxy itself was waiting
        p.watch.reset(p.civ);
        sendBack(p, "");
        inSpace(p);
    }

    /** everyone hears of it */
    void inSpace(Profile p) {
        persist();
        shareTerritory();
        String news = Net.clean(Recon.civDisplayName(p.civ, p.name)) + " has reached space";
        net.broadcast("EV", news, p.peer);
        if (!p.token.equals(HOST)) v.toast(news);
    }

    /** tells a player how their people are */
    void tellHome(Profile p) {
        ModManager mm = ModManager.get();
        if (!ages || p == null || p.peer == null || mm == null || !Homeland.on(p.civ)) return;
        p.toldAt = android.os.SystemClock.uptimeMillis();
        StringBuilder res = new StringBuilder();
        for (double r : p.civ.res) res.append(res.length() == 0 ? "" : ",").append(r);
        p.peer.send("VS_HOME", res + "\n" + mm.stateForClients(p.civ.modState));
    }

    /** why there can't be war between these yet, or null */
    private String peaceful(Profile... all) {
        for (Profile p : all) if (Homeland.on(p.civ)) return Recon.civDisplayName(p.civ, p.name) + " hasn't reached space yet";
        return null;
    }

    /** tells every player how the native peoples are, every few seconds */
    void shareNatives(boolean now) {
        long at = System.currentTimeMillis();
        if (natives.isEmpty() || !now && at - nativesSent < 4000) return;
        nativesSent = at;
        for (Profile p : profiles.values()) {
            if (p.civ == null || p.civ.natives.isEmpty()) continue;
            String text = Natives.facts(natives, rulers(p));
            boolean host = p.token.equals(HOST);
            if (!host && (p.peer == null || !p.peer.alive)) continue;
            if (host) {
                Natives.hear(p.civ, text);
                continue;
            }
            int news = p.civ.events.size();
            Natives.hear(p.civ, text); // the host's record of them; the news is theirs to hear
            while (p.civ.events.size() > news) p.civ.events.remove(p.civ.events.size() - 1);
            p.peer.send("VS_NATIVES", text);
        }
    }

    /** what each player's map was last told of the others' territory (by seat) */
    private final HashMap<Integer, String> territorySent = new HashMap<>();
    private final HashMap<Integer, String> fogSent = new HashMap<>();

    /**
     * A player's map colour: the same one the server's web map gives them, from their continuity token
     * (stable, and it reveals nothing about the token). Matches java.awt.Color.HSBtoRGB(hue, .66, .97).
     */
    static int territoryColor(String token) {
        float hue = Math.floorMod(token.hashCode(), 3600) / 3600f, s = .66f, b = .97f;
        float h = (hue - (float) Math.floor(hue)) * 6.0f, f = h - (float) Math.floor(h);
        float p = b * (1 - s), q = b * (1 - s * f), t = b * (1 - s * (1 - f)), r, g, bl;
        switch ((int) h) {
            case 0: r = b; g = t; bl = p; break;
            case 1: r = q; g = b; bl = p; break;
            case 2: r = p; g = b; bl = t; break;
            case 3: r = p; g = q; bl = b; break;
            case 4: r = t; g = p; bl = b; break;
            default: r = b; g = p; bl = q; break;
        }
        return 0xFF000000 | ((int) (r * 255 + .5f) << 16) | ((int) (g * 255 + .5f) << 8) | (int) (bl * 255 + .5f);
    }

    /** One player's public territory, the settled colonies the web map shows too: name, colour, home, then sys:reach*10 pairs. */
    private String territoryLine(Profile p) {
        if (p.civ == null || v.galaxy == null) return "";
        StringBuilder line = new StringBuilder(Net.clean(Recon.civDisplayName(p.civ, p.name)))
                .append('\t').append(territoryColor(p.token)).append('\t').append(p.civ.homeSys).append('\t');
        java.util.TreeMap<Integer, Integer> held = new java.util.TreeMap<>();
        for (Civ.Colony c : p.civ.colonies)
            if (c.settled && c.sys >= 0 && c.sys < v.galaxy.systems.size())
                held.put(c.sys, (int) ((c.sys == p.civ.homeSys ? CivView.INF_HOME : CivView.INF_R) * 10));
        if (held.isEmpty()) return "";
        boolean first = true;
        for (java.util.Map.Entry<Integer, Integer> e : held.entrySet()) {
            if (!first) line.append(',');
            first = false;
            line.append(e.getKey()).append(':').append(e.getValue());
        }
        return line.toString();
    }

    private String surveyedLine(Recon.Intel intel, double currentDay) {
        if (intel == null || intel.holdings.isEmpty()) return "";
        int flag = intel.outdated(currentDay) ? 2 : 1;
        return Net.clean(intel.name) + '\t' + intel.color + '\t' + intel.homeSys + '\t'
                + intel.encodeHoldings() + '\t' + flag + '\t' + (int) Math.floor(intel.surveyedDay);
    }

    boolean liveTerritoryVisible(Profile viewer, Profile target, boolean operator) {
        if (viewer == target || operator || !net.territoryFogEnabled) return true;
        if (viewer == null || target == null) return false;
        String pair = key(viewer.token, target.token);
        return sharedCharts.contains(pair) && (alliances.contains(pair) || cohabitations.contains(pair));
    }

    Recon.Intel activeVsIntel(Profile viewer, Profile target, double currentDay) {
        if (viewer == null || target == null || viewer == target) return null;
        if (!wars.contains(key(viewer.token, target.token))) return null;
        Recon.Intel intel = vsReconIntel.get(viewer.token + "~" + target.token);
        if (intel == null || intel.expired(currentDay)) return null;
        return intel;
    }

    /** Format server-known bot civilization systems using the same map territory payload as players. */
    private String botTerritoryLine(Civ botOwner, Civ.Rival bot) {
        if (botOwner==null || bot==null || bot.gone || v.galaxy==null) return "";
        java.util.TreeMap<Integer,Integer> held=new java.util.TreeMap<>();
        for (Civ.RCol col : botOwner.rcols) if (col.rival==bot.id &&
                col.sys>=0 && col.sys<v.galaxy.systems.size())
            held.put(col.sys,(int)((col.sys==bot.homeSys?
                    CivView.INF_HOME:CivView.INF_R)*10));
        if (held.isEmpty()) return "";
        StringBuilder line=new StringBuilder(Net.clean(bot.name==null?"Computer civilization":bot.name))
            .append('\t').append(bot.color).append('\t').append(bot.homeSys).append('\t');
        boolean first=true;
        for (java.util.Map.Entry<Integer,Integer> e : held.entrySet()) {
            if (!first) line.append(',');
            first=false;
            line.append(e.getKey()).append(':').append(e.getValue());
        }
        return line.toString();
    }

    /**
     * Tells every player's galaxy map where the other players are: each gets everyone's territory but their own,
     * and only when it has changed. A player-hosted game draws the joiners' territory on the host's own map too.
     */
    void shareTerritory() {
        LinkedHashMap<Profile, String> lines = new LinkedHashMap<>();
        for (Profile p : profiles.values()) {
            String line = territoryLine(p);
            if (!line.isEmpty()) lines.put(p, line);
        }
        HashSet<Integer> live = new HashSet<>();
        double currentDay = v.civ != null ? v.civ.day : 0;
        for (Profile me : profiles.values()) {
            boolean host = me.token.equals(HOST);
            if (!host && (me.peer == null || !me.peer.alive)) continue;
            // Server operator permissions use authenticated peer identities, never
            // a client-supplied boolean, username, or diplomacy menu input.
            boolean operator=net.dedicated && me.peer!=null &&
                net.territoryOperator!=null && net.territoryOperator.test(me.peer);
            int seat = me.seat();
            live.add(seat);
            String fogBody = (net.territoryFogEnabled ? 1 : 0) + "\t" + (operator ? 1 : 0);
            if (!fogBody.equals(fogSent.get(seat))) {
                fogSent.put(seat, fogBody);
                if (host) {
                    coop.serverFogOfWar = net.territoryFogEnabled;
                    coop.operatorMapView = operator;
                } else {
                    me.peer.send("FOG_STATE", fogBody);
                }
            }
            StringBuilder text = new StringBuilder();
            for (Profile other : profiles.values()) {
                if (other == me) continue;
                if (liveTerritoryVisible(me, other, operator)) {
                    String line = lines.get(other);
                    if (line != null && !line.isEmpty()) text.append(line).append("\t0\t0\n");
                } else {
                    Recon.Intel intel = activeVsIntel(me, other, currentDay);
                    if (intel != null) {
                        String line = surveyedLine(intel, currentDay);
                        if (!line.isEmpty()) text.append(line).append('\n');
                    }
                }
            }
            if (operator) {
                // Reuse the existing VS_TERR protocol. Authorized operators see
                // all bot territory even when their own civ has never explored it.
                java.util.HashSet<String> botLines=new java.util.HashSet<>();
                if (v.civ!=null) for (Civ.Rival bot : v.civ.rivals) {
                    String line=botTerritoryLine(v.civ,bot);
                    if (!line.isEmpty()) botLines.add(line);
                }
                for (Profile p : profiles.values()) if (p.civ!=null)
                    for (Civ.Rival bot : p.civ.rivals) {
                        String line=botTerritoryLine(p.civ,bot);
                        if (!line.isEmpty()) botLines.add(line);
                    }
                java.util.ArrayList<String> ordered=new java.util.ArrayList<>(botLines);
                java.util.Collections.sort(ordered);
                for (String line : ordered) text.append(line).append("\t0\t0\n");
            }
            String body = text.toString();
            if (body.equals(territorySent.get(seat))) continue;
            territorySent.put(seat, body);
            if (host) coop.applyPlayerTerritory(body);
            else me.peer.send("VS_TERR", body);
        }
        territorySent.keySet().retainAll(live); // a player who comes back is sent it again
        fogSent.keySet().retainAll(live);
    }

    Profile forPeer(Net.Peer peer) {
        if (peer == null) return null;
        Profile p = profiles.get(peer.token);
        return p != null && p.peer == peer ? p : null;
    }

    /** Allocate a unique home in this galaxy. Player species is chosen before joining. */
    private Civ found(int species, String modSpecies, String requestedFriend) {
        if (v.galaxy == null || v.galaxy.systems.isEmpty()) return null;
        HashSet<Integer> occupied = new HashSet<>();
        for (Profile p : profiles.values()) occupied.add(p.civ.homeSys);
        if (v.civ != null) occupied.add(v.civ.homeSys);
        settleNatives();
        for (Natives.People n : natives) occupied.add(n.sys);
        var mode = GameModes.of(v.civ);
        if (mode != null && mode.setup().speciesId() != null) { // the game mode has decided it for everyone
            modSpecies = mode.setup().speciesId().toString();
            for (int i = 0; i < Civ.NSPECIES; i++) if (ModWatch.speciesId(i).equals(modSpecies)) species = i;
        }
        var custom = speciesOf(modSpecies);
        if (custom != null) species = Civ.SP_TERRESTRIAL;
        int count = v.galaxy.systems.size();
        ArrayList<Integer> candidates = new ArrayList<>();
        java.util.Random random = new java.security.SecureRandom();
        // The host controls placement; a target must have explicitly opted in.
        // Existing profiles are never relocated, and other players' locations stay private.
        if (requestedFriend != null && !requestedFriend.isBlank()) {
            for (Profile friend : profiles.values()) {
                if (friend.name == null || !friend.name.equalsIgnoreCase(requestedFriend)) continue;
                boolean consent = friend.peer != null ? friend.peer.alive && friend.peer.allowNearbySpawns
                        : friend.token.equals(HOST) && !net.dedicated && v.allowVsNearbySpawns();
                if (consent) {
                    candidates.addAll(VsSpawn.choices(v.galaxy.neighbors,friend.civ.homeSys,
                            occupied,random));
                }
                break;
            }
        }
        int nearbyCount = candidates.size();
        // Anywhere in the galaxy, as a single-player start is. Starting from a place worked out from the player's identity
        // put them in the same spot of every galaxy, and on the same world each time they began again in one.
        ArrayList<Integer> anywhere = new ArrayList<>();
        for (int i = 0; i < count; i++) if (!candidates.contains(i)) anywhere.add(i);
        Collections.shuffle(anywhere, random);
        candidates.addAll(anywhere);
        // Natural worlds with room to grow first, then any natural world. Then, if necessary, reroll one pristine system.
        // The friend-assisted 6-12-hop area retains priority within each pass.
        for (int phase = 0; phase < 6; phase++) {
            boolean grow = phase % 3 == 0;
            boolean reroll = phase % 3 == 2;
            boolean near = phase < 3;
            int begin = near ? 0 : nearbyCount;
            int end = near ? nearbyCount : candidates.size();
            for (int i = begin; i < end; i++) {
                int index = candidates.get(i);
                if (occupied.contains(index)) continue;
                Galaxy.StarSys star = v.galaxy.systems.get(index);
                Galaxy.Planet natural = Galaxy.naturalSpawnHome(star);
                if (natural == null && reroll && canReseed(star, occupied) &&
                        Galaxy.seedHomeInPristineSystem(star, random.nextLong(), 128))
                    natural = Galaxy.naturalSpawnHome(star);
                if (natural == null || (grow && !VsSpawn.canExpand(v.galaxy, star, natural, occupied))) continue;
                Galaxy.Planet prepared = CivView.ensureHome(star, natural.name, species, Civ.homeTypeOf(custom));
                if (prepared == null) continue;
                Civ c = Civ.found(index, star.name, prepared.name, prepared.type, species);
                // A galaxy without computer civilizations has none for anyone who joins it either.
                if (v.civ != null && v.civ.rivalsPlaced && v.civ.rivals.isEmpty()) c.rivalsPlaced = true;
                if (v.civ != null) {
                    Natives.copyTo(v.civ, c);
                    HashMap<Integer, String> by = rulers(null);
                    for (Natives.People n : c.natives) for (Natives.People w : natives) if (w.id == n.id) Natives.start(n, w, by.get(n.id));
                }
                if (v.civ != null) VanillaContent.applyStart(c, v.civ.modState); // the host's approvals, for everyone who joins
                c.day = v.civ != null ? v.civ.day : 0;
                c.fog = true;
                c.seen.add(index);
                if (custom != null) c.modState.customSpeciesId = custom.id().toString();
                for (Profile p : profiles.values()) for (Civ.Colony k : p.civ.colonies) if (k.settled) occupied.add(k.sys);
                if (mode != null) GameModes.begin(c, v.galaxy, mode, occupied);
                if (ModManager.get() != null) ModManager.get().initializeCustomResources(c.modState);
                return c;
            }
        }
        return null;
    }

    /** a species of a mod that runs here, or null */
    private static net.notaglitch.solarsim.api.registry.SpeciesDef speciesOf(String id) {
        ModManager mm = ModManager.get();
        return mm == null || !ModId.isValid(id) ? null : mm.registries().species().get(ModId.of(id)).orElse(null);
    }

    /** the species mods offer a new player, a line each: id, name, description, whose looks they have */
    String modSpecies() {
        ModManager mm = ModManager.get();
        var mode = GameModes.of(v.civ);
        if (mm == null || mode != null && mode.setup().speciesId() != null) return "";
        StringBuilder out = new StringBuilder();
        for (var d : mm.registries().species().all()) if (!"solarsim".equals(d.id().namespace()))
            out.append('\n').append(d.id()).append('\t').append(Net.clean(d.name())).append('\t').append(Net.clean(d.description())).append('\t').append(d.people() == null ? "" : d.people().toString());
        return out.toString();
    }

    /** No existing, explored, occupied or player-modified system may be rerolled. */
    private boolean canReseed(Galaxy.StarSys star, HashSet<Integer> occupied) {
        if (star == null || !Galaxy.safeCivilizationSpawn(star) ||
                star.visited || star.saved != null || star.seedOverride ||
                !star.arrivals.isEmpty() || occupied.contains(star.index)) return false;
        for (Profile p : profiles.values())
            if (p.civ.seen.contains(star.index) || p.civ.visited.contains(star.index))
                return false;
        return v.civ == null || (!v.civ.seen.contains(star.index) &&
                !v.civ.visited.contains(star.index));
    }

    /** a player with no civilization in this galaxy yet: they choose a species and where to start before one is founded */
    boolean isNew(Net.Peer peer) {
        return validToken(peer.token) && !profiles.containsKey(peer.token);
    }

    Profile join(Net.Peer peer) {
        if (!validToken(peer.token)) return null;
        Profile p = profiles.get(peer.token);
        if (p != null && p.peer != null && p.peer.alive && p.peer != peer) return null;
        if (p == null) {
            Civ civ = found(peer.species, peer.modSpecies, peer.spawnNearName);
            if (civ == null) return null;
            civ.commander = Commander.checked(peer.commander, civ.species, civ.customSpecies()); // one who doesn't fit is chosen again later
            if (Homeland.on(civ) && !civ.commander.isEmpty()) civ.commander = Looks.write(Commander.named(civ), Kin.dressed(Looks.read(civ.commander), 0, civ.homeSys));
            p = new Profile(peer.token, civ, peer.name);
            p.fresh = true;
            profiles.put(peer.token, p);
            SolarSimLog.log("VS","INFO","Founded new civilization for "+peer.name+" at system "+civ.homeSys);
        }
        p.peer = peer;
        p.name = peer.name;
        peer.species = p.species;
        p.changes.clear();
        p.before = null;
        persist();
        return p;
    }

    /**
     * @param mods what mods added to it (ModCivState), or null if that is as it was
     * @param done the last change by the host's mods that is in it already
     * @return why the host or its mods won't have it, and then nothing changed here; or null
     */
    String receiveState(Net.Peer sender, String text, java.util.List<String> deals, String mods, int done) {
        Profile p = forPeer(sender);
        if (p == null || text == null || text.length() > 4_000_000 || mods != null && mods.length() > 4_000_000 || Homeland.on(p.civ)) return null;
        flush(p);
        p.changes.removeIf(c -> c.diff.seq <= done);
        ArrayList<String> derived = new ArrayList<>();
        LinkedHashMap<String, String> lines = Coop.parse(text, derived);
        ModManager mm = ModManager.get();
        Civ incoming = Coop.changed(lines, derived, p.changes);
        if (incoming == null || incoming.homeSys != p.civ.homeSys || incoming.species != p.species
                || incoming.homeBody == null || !incoming.homeBody.equals(p.civ.homeBody) || incoming.homeType != p.civ.homeType
                || !Double.isFinite(incoming.day) || incoming.day + 2 < p.civ.day
                || incoming.day > p.civ.day + 10000) return null;
        for (double n : incoming.res) if (!Double.isFinite(n) || n < -0.001 || n > 1e16) return null;
        incoming.galaxyRef = p.civ.galaxyRef = v.galaxy;
        if (mm == null) incoming.modState.adopt(p.civ.modState); // no mods here: what they once added is only kept
        else {
            String theirs = mods != null ? mods : p.theirMods != null ? p.theirMods : outward(p);
            incoming.modState.load(theirs);
            String odd = mods == null ? null : ModCheck.unread(theirs, incoming.modState);
            if (odd != null) return odd;
            for (Change c : p.changes) incoming.modState.change(c.mods);
            incoming.modState.keepHosts(p.civ.modState, mm::hostOnly);
            incoming.refreshMods();
            String no = ModCheck.why(v.galaxy, p.civ, incoming);
            if (no != null) {
                SolarSimLog.log("VS", "WARN", "Refused what " + p.name + " sent: " + no);
                return no;
            }
            p.theirMods = theirs;
        }
        SimHooks hooks = SimHooks.player(v, p);
        p.civ.hooks = hooks;
        String no = Coop.askMods(p.civ, incoming, deals, true);
        if (no == null) no = ModCheck.ask(hooks, p.civ, incoming);
        p.civ.hooks = SimHooks.NONE;
        if (no != null) return no;
        no = Natives.check(p.civ, incoming, Math.max(0, incoming.day - p.civ.day));
        if (no != null) return no;
        HashMap<Integer, String> rulers = rulers(p);
        for (Natives.People n : incoming.natives) {
            Natives.People o = Natives.byId(p.civ, n.id);
            if (n.yours() && !o.yours() && rulers.containsKey(n.id)) return "The " + n.name + " are ruled by " + rulers.get(n.id) + " already"; // the first claim counts
        }
        int had = p.changes.size();
        flush(p); // a mod that was asked may have done something as well
        if (p.changes.size() > had) {
            var last = p.changes.subList(had, p.changes.size());
            Civ more = Coop.changed(Coop.parse(incoming.save(), null), derived, last);
            more.modState.adopt(incoming.modState);
            for (Change c : last) more.modState.change(c.mods);
            more.galaxyRef = v.galaxy;
            more.refreshMods();
            incoming = more;
        }
        Natives.merge(natives, rulers, p.civ, incoming);
        incoming.seen.addAll(p.civ.seen);
        incoming.visited.addAll(p.civ.visited);
        // Civilization names are host-authoritative. VS_STATE is not a rename API:
        // never accept a forged name in a client-controlled economy snapshot.
        incoming.civName=p.civ.civName;
        incoming.commander = p.civ.commander; // the same goes for who leads it
        ModCivState was = p.civ.modState;
        String result = was.modeResult;
        p.civ = incoming;
        if (!incoming.modState.modeResult.equals(result)) ended(p);
        p.fresh = false;
        shareDiscovery(p);
        hostMods(p, was);
        if (System.currentTimeMillis() - lastPersist >= 30_000L) persist();
        return null;
    }

    // ---- the host's mods and everyone's civilizations

    /** whether the host runs this mod's code for the player: one their device doesn't have or can't run, or, before space travel, any */
    static boolean hostRuns(ModManager mm, Profile p, String mod) { return Homeland.on(p.civ) ? mm.shared(mod) : mm.hostOnly(mod) || p.codeless.contains(mod); }

    /** what mods added to it, as its player may see it */
    private static String outward(Profile p) {
        ModManager mm = ModManager.get();
        return mm == null ? p.civ.modState.toJson() : p.civ.modState.without(mm::hostOnly);
    }

    /** a mod of the host is about to change this civilization: its player hears of it at the next {@link #flush} */
    void touch(Profile p) {
        if (p.before != null || p.token.equals(HOST)) return;
        p.before = p.civ.save();
        p.modsBefore = outward(p);
    }

    void flush() { for (Profile p : profiles.values()) if (p.before != null) flush(p); }

    /** sends a player what the host's mods have changed in their civilization */
    private void flush(Profile p) {
        if (p.before == null) return;
        String before = p.before;
        p.before = null;
        if (p.peer == null || !p.peer.alive) return; // they get all of it when they come back
        if (Homeland.on(p.civ)) {
            tellHome(p);
            return;
        }
        String now = p.civ.save();
        Coop.Diff d = Coop.between(before, now);
        String mods = ModCivState.changes(p.modsBefore, outward(p));
        boolean won = p.civ.won && !Civ.load(before).won;
        if (d.empty() && mods.length() <= 2 && !won) return;
        d.seq = ++p.seq;
        d.ctr = p.civ.craftCounter;
        p.changes.add(new Change(d, mods, won));
        p.peer.send("VS_DO", mods + "\n" + (won ? 1 : 0) + "\n" + Coop.diffText(d, -1));
    }

    /** the mods only the host runs get to see a player's civilization as it has just arrived */
    private void hostMods(Profile p, ModCivState was) {
        ModManager mm = ModManager.get();
        if (mm == null || !mm.anyHostOnly() && p.codeless.isEmpty()) return;
        p.watch.poll(p.civ, (trigger, day, tech, craft, species) -> hostRule(mm, p, trigger, day, tech, craft, species));
        // what mods added is done by the player (ModOrders.tell), so the watch doesn't see it
        int today = (int) p.civ.day;
        String species = ModWatch.speciesId(p.civ);
        for (String id : new ArrayList<>(p.civ.modState.unlockedTechs))
            if (!was.unlockedTechs.contains(id)) hostRule(mm, p, "tech_researched", today, id, null, species);
        for (ModCivState.Craft k : new ArrayList<>(p.civ.modState.craft)) {
            boolean flew = !k.launched;
            for (ModCivState.Craft o : was.craft) flew |= o.launched && o.instance.equals(k.instance);
            if (!flew) hostRule(mm, p, "craft_launched", today, null, k.type, species);
        }
        p.civ.hooks = SimHooks.player(v, p);
        p.civ.hooks.tick();
        p.civ.hooks = SimHooks.NONE;
        flush(p);
    }

    private void hostRule(ModManager mm, Profile p, String trigger, int day, String tech, String craft, String species) {
        touch(p);
        p.civ.modState.vanilla = p.civ.res;
        mm.fireHostRules(trigger, day, tech, craft, species, p.civ.modState, mod -> Homeland.on(p.civ) ? mm.shared(mod) : mm.hostOnly(mod),
                msg -> { if (p.peer != null) p.peer.send("EV", Net.clean(msg)); }, msg -> coop.everyone(msg));
    }

    /** a player's game is up: what the mods run here have to say about that. {@code codeless}: see {@link Profile#codeless}, with commas */
    void opened(Profile p, String codeless) {
        ModManager mm = ModManager.get();
        if (mm == null || p == null) return;
        java.util.HashSet<String> not = new java.util.HashSet<>();
        for (String id : codeless.split(",")) if (mm.shared(id)) not.add(id);
        p.codeless = not;
        p.watch.reset(p.civ);
        if (!Homeland.on(p.civ) && !mm.anyHostOnly() && p.codeless.isEmpty()) return;
        hostRule(mm, p, "galaxy_loaded", (int) Math.floor(p.civ.day), null, null, ModWatch.speciesId(p.civ));
        p.civ.hooks = SimHooks.player(v, p);
        p.civ.hooks.loaded(p.fresh);
        if (!Homeland.on(p.civ)) p.civ.hooks = SimHooks.NONE;
        flush(p);
    }

    /** a player goes on from what the host has: everything mods added to it, then the rest */
    void sendBack(Profile p, String why) {
        p.changes.clear();
        p.before = null;
        sendMods(p);
        coop.sendBack(p.peer, why, p.civ);
    }

    /** what mods added to a player's civilization: it counts with the next message that brings the civilization */
    void sendMods(Profile p) {
        p.theirMods = outward(p);
        p.peer.send("VS_MODS", (p.fresh ? 1 : 0) + "\n" + p.theirMods);
    }

    /** everyone hears how a game mode ended for one of the players */
    void ended(Profile p) {
        var mode = GameModes.of(p.civ);
        if (mode == null || p.civ.modState.modeResult.isEmpty()) return;
        String news = Net.clean(Recon.civDisplayName(p.civ, p.name)) + (p.civ.modState.modeResult.equals("won") ? " has won " : " has lost ") + mode.name();
        net.broadcast("EV", news, p.peer);
        if (!p.token.equals(HOST)) v.toast(news);
        persist();
    }

    /** why the host's mods stop a player's war, or offer of peace, or null */
    String askedWar(int fromId, int toId, boolean peace) {
        Profile from = bySeat(fromId), to = bySeat(toId);
        String early = from == null || to == null || peace ? null : peaceful(from, to);
        if (early != null) return early;
        return from == null || to == null || from == to ? null : SimHooks.player(v, from).playerWar(
                Recon.civDisplayName(from.civ, from.name), Recon.civDisplayName(to.civ, to.name), peace);
    }

    /** Authoritative rename: the caller is derived from the live authenticated peer. */
    boolean renameCiv(Net.Peer peer,String proposed) {
        Profile player=forPeer(peer);
        if(player==null || !CivName.valid(proposed))return false;
        player.civ.civName=CivName.safe(proposed);
        persist();
        publishCivilizationNames();
        shareTerritory();
        return true;
    }

    /** a player whose civilization has no commander yet has chosen one. What it is from now on */
    String commander(Net.Peer peer, String proposed) {
        Profile player = forPeer(peer);
        if (player == null) return "";
        if (Commander.open(player.civ)) {
            player.civ.commander = Commander.checked(proposed, player.civ.species, player.civ.customSpecies());
            if (!Commander.open(player.civ)) persist();
        }
        return player.civ.commander;
    }

    String civilizationRoster() {
        StringBuilder out=new StringBuilder();
        for(Profile p:profiles.values()) {
            if(p.seat()<0)continue;
            if(out.length()>0)out.append('\n');
            out.append(p.seat()).append('\t').append(CivName.safe(p.civ.civName));
        }
        return out.toString();
    }

    void publishCivilizationNames() {
        if(!net.host)return;
        String names=civilizationRoster();
        net.broadcast("CIV_NAMES",names,null);
        v.receiveCivilizationNames(names); // Host is also a player.
    }

    void left(Net.Peer peer) {
        Profile p = forPeer(peer);
        if (p == null) return;
        p.peer = null;
        invitations.remove(p.token);
        chartOffers.remove(p.token);
        cohabOffers.remove(p.token);
        persist();
        publishAlliances();
        publishTreaties();
        publishWars();
        publishReconState();
        publishCivilizationNames();
    }

    boolean atWar(int a, int b) {
        Profile first = bySeat(a), second = bySeat(b);
        return first != null && second != null && wars.contains(key(first.token, second.token));
    }

    /** Connected allied members count as a faction when an alliance declares war. */
    private HashSet<String> faction(String token) {
        HashSet<String> result = new HashSet<>();
        if (!profiles.containsKey(token)) return result;
        result.add(token);
        boolean changed;
        do {
            changed = false;
            for (String pair : alliances) {
                String[] ab = pair.split("~", -1);
                if (ab.length != 2) continue;
                if (result.contains(ab[0]) && result.add(ab[1])) changed = true;
                if (result.contains(ab[1]) && result.add(ab[0])) changed = true;
            }
        } while (changed);
        return result;
    }

    boolean declareWar(int senderId, int enemyId, boolean wholeAlliance) {
        Profile sender = bySeat(senderId), enemy = bySeat(enemyId);
        if (sender == null || enemy == null || sender == enemy || peaceful(sender, enemy) != null) return false;
        HashSet<String> attackers = wholeAlliance ? faction(sender.token) : new HashSet<>();
        HashSet<String> defenders = wholeAlliance ? faction(enemy.token) : new HashSet<>();
        if (!wholeAlliance) { attackers.add(sender.token); defenders.add(enemy.token); }
        attackers.removeIf(t -> peaceful(profiles.get(t)) != null); // an ally who isn't in space yet stays out of it
        defenders.removeIf(t -> peaceful(profiles.get(t)) != null);
        if (!Collections.disjoint(attackers, defenders)) return false;
        for (String a : attackers) for (String b : defenders)
            if (alliances.contains(key(a, b))) return false;
        boolean changed = false;
        for (String a : attackers) for (String b : defenders) {
            String pair = key(a, b);
            changed |= wars.add(pair);
            aggressions.add(a + "~" + b);
            sharedCharts.remove(pair);
            cohabitations.remove(pair);
            if (b.equals(chartOffers.get(a)) || a.equals(chartOffers.get(a))) chartOffers.remove(a);
            if (a.equals(chartOffers.get(b)) || b.equals(chartOffers.get(b))) chartOffers.remove(b);
            if (b.equals(cohabOffers.get(a)) || a.equals(cohabOffers.get(a))) cohabOffers.remove(a);
            if (a.equals(cohabOffers.get(b)) || b.equals(cohabOffers.get(b))) cohabOffers.remove(b);
        }
        if (!changed) return false;
        peaceOffers.clear();
        persist();
        publishTreaties();
        publishWars();
        publishReconState();
        shareTerritory();
        net.broadcast("EV", Net.clean(Recon.civDisplayName(sender.civ, sender.name)) + (wholeAlliance ? "'s alliance" : "")
                + " declared war on " + Net.clean(Recon.civDisplayName(enemy.civ, enemy.name)) + (wholeAlliance ? "'s alliance" : ""), null);
        return true;
    }

    boolean adminPeace(int firstId, int secondId) {
        Profile first = bySeat(firstId), second = bySeat(secondId);
        if (first == null || second == null) return false;
        String pair = key(first.token, second.token);
        if (!wars.remove(pair)) return false;
        peaceOffers.remove(pair);
        persist();
        publishWars();
        publishReconState();
        shareTerritory();
        net.broadcast("EV", "Peace declared between " + Net.clean(first.name)
                + " and " + Net.clean(second.name), null);
        return true;
    }

    boolean proposePeace(int fromId, int toId) {
        Profile from = bySeat(fromId), to = bySeat(toId);
        if (from == null || to == null || !wars.contains(key(from.token, to.token))) return false;
        peaceOffers.put(key(from.token, to.token), from.token);
        publishWars();
        if (to.peer != null) to.peer.send("EV", "Peace proposal from " + Net.clean(from.name));
        if (to.token.equals(HOST)) v.toast("Peace proposal from " + Net.clean(from.name));
        return true;
    }

    boolean acceptPeace(int fromId, int toId) {
        Profile from = bySeat(fromId), to = bySeat(toId);
        if (from == null || to == null) return false;
        String pair = key(from.token, to.token);
        if (!to.token.equals(peaceOffers.get(pair))) return false;
        return adminPeace(fromId, toId);
    }

    String alliancesSummary() {
        if (alliances.isEmpty()) return "(no alliances)";
        ArrayList<String> names = new ArrayList<>();
        for (String pair : alliances) names.add(describePair(pair));
        Collections.sort(names);
        return String.join("\n", names);
    }

    String warsSummary() {
        if (wars.isEmpty()) return "(no active wars)";
        ArrayList<String> names = new ArrayList<>();
        for (String pair : wars) names.add(describePair(pair));
        Collections.sort(names);
        return String.join("\n", names);
    }

    private String describePair(String pair) {
        String[] tokens = pair.split("~", -1);
        Profile a = profiles.get(tokens[0]), b = profiles.get(tokens[1]);
        return (a == null ? tokens[0] : Net.clean(a.name)) + " vs "
                + (b == null ? tokens[1] : Net.clean(b.name));
    }

    void publishWars() {
        for (Profile member : profiles.values()) {
            if (member.seat() < 0) continue;
            StringBuilder hostileSeats = new StringBuilder();
            int proposedFrom = -1;
            for (Profile other : profiles.values()) {
                if (other == member || other.seat() < 0) continue;
                String pair = key(member.token, other.token);
                if (!wars.contains(pair)) continue;
                hostileSeats.append(other.seat()).append(',');
                if (other.token.equals(peaceOffers.get(pair))) proposedFrom = other.seat();
            }
            String state = hostileSeats.toString() + "\t" + proposedFrom;
            if (member.peer != null) member.peer.send("WAR_STATE", state);
            else if (member.token.equals(HOST)) coop.applyWarState(state);
        }
    }

    /** Host-only snapshot of the full, transitive alliance at message time. */
    HashSet<String> factionTokens(String token) {
        return new HashSet<>(faction(token));
    }

    /** Full transitive alliance component, not merely direct allied pairs. */
    boolean sameFaction(int a, int b) {
        Profile left = bySeat(a), right = bySeat(b);
        return left != null && right != null && faction(left.token).contains(right.token);
    }

    boolean allied(int a, int b) {
        Profile p = bySeat(a), q = bySeat(b);
        return p != null && q != null && alliances.contains(key(p.token, q.token));
    }

    void invite(int fromId, int toId) {
        Profile from = bySeat(fromId), to = bySeat(toId);
        if (from == null || to == null || from == to || to.seat() < 0 || allied(fromId, toId) || atWar(fromId, toId)) return;
        invitations.put(to.token, from.token);
        publishAlliances();
        if (to.peer != null) to.peer.send("EV", "Alliance invitation from " + Net.clean(from.name));
        if (to.token.equals(HOST)) v.toast("Alliance invitation from " + Net.clean(from.name));
    }

    void accept(int toId, int fromId) {
        Profile to = bySeat(toId), from = bySeat(fromId);
        if (to == null || from == null || atWar(toId, fromId) || !from.token.equals(invitations.get(to.token))) return;
        invitations.remove(to.token);
        alliances.add(key(to.token, from.token));
        SolarSimLog.log("Diplomacy","INFO","Alliance formed between "+to.name+" and "+from.name);
        shareDiscovery(to);
        shareDiscovery(from);
        persist();
        publishAlliances();
        shareTerritory();
        if (to.peer != null) to.peer.send("EV", "Alliance formed with " + Net.clean(from.name));
        if (from.peer != null) from.peer.send("EV", "Alliance formed with " + Net.clean(to.name));
        if (to.token.equals(HOST) || from.token.equals(HOST)) v.toast("Alliance formed");
    }

    void breakAlliance(int fromId, int otherId) {
        Profile from = bySeat(fromId), other = bySeat(otherId);
        if (from == null || other == null) return;
        if (alliances.remove(key(from.token, other.token))) {
            persist();
            publishAlliances();
            shareTerritory();
        }
    }

    /** Allied civilizations can share explored-star information, not their resource stockpiles. */
    void shareDiscovery(Profile changed) {
        if (changed == null) return;
        for (Profile other : profiles.values()) {
            if (other == changed || !alliances.contains(key(changed.token, other.token))) continue;
            HashSet<Integer> combined = new HashSet<>(changed.civ.seen);
            combined.addAll(other.civ.seen);
            changed.civ.seen.addAll(combined);
            other.civ.seen.addAll(combined);
            StringBuilder line = new StringBuilder();
            for (Integer index : combined) line.append(index).append(',');
            if (changed.peer != null) changed.peer.send("ALLY_DISCOVER", line.toString());
            if (other.peer != null) other.peer.send("ALLY_DISCOVER", line.toString());
        }
    }

    /** Each member gets only their own allied seat IDs and the one pending invitation. */
    void publishAlliances() {
        for (Profile member : profiles.values()) {
            if (member.seat() < 0) continue;
            StringBuilder payload = new StringBuilder();
            for (Profile other : profiles.values()) {
                if (member == other || other.seat() < 0) continue;
                if (alliances.contains(key(member.token, other.token)))
                    payload.append(other.seat()).append(',');
            }
            payload.append('\t');
            String pending = invitations.get(member.token);
            Profile sender = pending == null ? null : profiles.get(pending);
            payload.append(sender == null ? -1 : sender.seat());
            if (member.peer != null) member.peer.send("ALLY_STATE", payload.toString());
            else if (member.token.equals(HOST)) coop.applyAllianceState(payload.toString());
        }
    }

    // ---- Shared star charts & Cohabitation treaties ----

    boolean hasCharts(int a, int b) {
        Profile p = bySeat(a), q = bySeat(b);
        return p != null && q != null && sharedCharts.contains(key(p.token, q.token));
    }

    boolean hasCohab(int a, int b) {
        Profile p = bySeat(a), q = bySeat(b);
        return p != null && q != null && cohabitations.contains(key(p.token, q.token));
    }

    void offerCharts(int fromId, int toId) {
        Profile from = bySeat(fromId), to = bySeat(toId);
        if (from == null || to == null || from == to || to.seat() < 0 || hasCharts(fromId, toId) || atWar(fromId, toId)) return;
        chartOffers.put(to.token, from.token);
        publishTreaties();
        String cname = Net.clean(Recon.civDisplayName(from.civ, from.name));
        if (to.peer != null) to.peer.send("EV", "Shared star charts offer from " + cname);
        if (to.token.equals(HOST)) v.toast("Shared star charts offer from " + cname);
    }

    boolean acceptCharts(int toId, int fromId) {
        Profile to = bySeat(toId), from = bySeat(fromId);
        if (to == null || from == null || atWar(toId, fromId) || !from.token.equals(chartOffers.get(to.token))) return false;
        if (to.civ.res[Civ.CR] < Diplomacy.chartsCr(to.civ)) {
            if (to.peer != null) to.peer.send("EV", "Shared star charts needs " + Civ.fmt(Diplomacy.chartsCr(to.civ)) + " credits");
            else if (to.token.equals(HOST)) v.toast("Shared star charts needs " + Civ.fmt(Diplomacy.chartsCr(to.civ)) + " credits");
            return false;
        }
        chartOffers.remove(to.token);
        applyCharge(to, 0, -Diplomacy.chartsCr(to.civ), 0, 0);
        sharedCharts.add(key(to.token, from.token));
        revealTwoJumpCharts(to, from);
        revealTwoJumpCharts(from, to);
        persist();
        publishTreaties();
        shareTerritory();
        if (to.peer != null) to.peer.send("EV", "Star charts shared with " + Net.clean(Recon.civDisplayName(from.civ, from.name)));
        if (from.peer != null) from.peer.send("EV", "Star charts shared with " + Net.clean(Recon.civDisplayName(to.civ, to.name)));
        if (to.token.equals(HOST) || from.token.equals(HOST)) v.toast("Star charts shared");
        return true;
    }

    void breakCharts(int fromId, int otherId) {
        Profile from = bySeat(fromId), other = bySeat(otherId);
        if (from == null || other == null) return;
        if (sharedCharts.remove(key(from.token, other.token))) {
            persist();
            publishTreaties();
            shareTerritory();
        }
    }

    void offerCohab(int fromId, int toId) {
        Profile from = bySeat(fromId), to = bySeat(toId);
        if (from == null || to == null || from == to || to.seat() < 0 || hasCohab(fromId, toId) || atWar(fromId, toId)) return;
        cohabOffers.put(to.token, from.token);
        publishTreaties();
        String cname = Net.clean(Recon.civDisplayName(from.civ, from.name));
        if (to.peer != null) to.peer.send("EV", "Cohabitation treaty offer from " + cname);
        if (to.token.equals(HOST)) v.toast("Cohabitation treaty offer from " + cname);
    }

    void acceptCohab(int toId, int fromId) {
        Profile to = bySeat(toId), from = bySeat(fromId);
        if (to == null || from == null || atWar(toId, fromId) || !from.token.equals(cohabOffers.get(to.token))) return;
        cohabOffers.remove(to.token);
        cohabitations.add(key(to.token, from.token));
        persist();
        publishTreaties();
        shareTerritory();
        if (to.peer != null) to.peer.send("EV", "Cohabitation agreed with " + Net.clean(Recon.civDisplayName(from.civ, from.name)));
        if (from.peer != null) from.peer.send("EV", "Cohabitation agreed with " + Net.clean(Recon.civDisplayName(to.civ, to.name)));
        if (to.token.equals(HOST) || from.token.equals(HOST)) v.toast("Cohabitation treaty agreed");
    }

    void breakCohab(int fromId, int otherId) {
        Profile from = bySeat(fromId), other = bySeat(otherId);
        if (from == null || other == null) return;
        if (cohabitations.remove(key(from.token, other.token))) {
            persist();
            publishTreaties();
            shareTerritory();
        }
    }

    /** Reuse the existing 2-jump Shared star charts reveal when VS players share charts. */
    private void revealTwoJumpCharts(Profile receiver, Profile source) {
        if (receiver == null || source == null || v.galaxy == null || receiver.civ == null || source.civ == null) return;
        ArrayList<Integer> theirs = new ArrayList<>();
        for (Civ.Colony c : source.civ.colonies) if (c.settled) theirs.add(c.sys);
        if (theirs.isEmpty() && source.civ.homeSys >= 0) theirs.add(source.civ.homeSys);
        int[] d = Rivals.bfs(v.galaxy, theirs, 2);
        StringBuilder added = new StringBuilder();
        for (int i = 0; i < d.length; i++) {
            if (d[i] >= 0) {
                receiver.civ.seen.add(i);
                if (added.length() > 0) added.append(',');
                added.append(i);
            }
        }
        if (added.length() > 0) {
            if (receiver.peer != null) receiver.peer.send("ALLY_DISCOVER", added.toString());
            else if (receiver.token.equals(HOST) && v.civ != null) {
                for (int i = 0; i < d.length; i++) if (d[i] >= 0) v.civ.seen.add(i);
            }
        }
    }

    void publishTreaties() {
        for (Profile member : profiles.values()) {
            if (member.seat() < 0) continue;
            StringBuilder chartsCsv = new StringBuilder(), cohabCsv = new StringBuilder();
            for (Profile other : profiles.values()) {
                if (member == other || other.seat() < 0) continue;
                String pair = key(member.token, other.token);
                if (sharedCharts.contains(pair)) chartsCsv.append(other.seat()).append(',');
                if (cohabitations.contains(pair)) cohabCsv.append(other.seat()).append(',');
            }
            Profile chartFrom = chartOffers.containsKey(member.token) ? profiles.get(chartOffers.get(member.token)) : null;
            Profile cohabFrom = cohabOffers.containsKey(member.token) ? profiles.get(cohabOffers.get(member.token)) : null;
            String payload = chartsCsv + "\t" + (chartFrom == null ? -1 : chartFrom.seat())
                    + "\t" + cohabCsv + "\t" + (cohabFrom == null ? -1 : cohabFrom.seat());
            if (member.peer != null) member.peer.send("TREATY_STATE", payload);
            else if (member.token.equals(HOST)) coop.applyTreatyState(payload);
        }
    }

    // ---- VS Map territory reconnaissance ----

    private void applyCharge(Profile owner, double fleetDelta, double crDelta, double volDelta, double structDelta) {
        if (owner == null || owner.civ == null) return;
        if (fleetDelta < 0) owner.civ.fleet = Math.max(0.0, owner.civ.fleet + fleetDelta);
        else if (fleetDelta > 0) Recon.returnShip(owner.civ, owner.civ.fleetAvg > 0 ? owner.civ.fleetAvg : 1.0);
        owner.civ.res[Civ.CR] = Math.max(0.0, owner.civ.res[Civ.CR] + crDelta);
        owner.civ.res[Civ.FUEL] = Math.max(0.0, owner.civ.res[Civ.FUEL] + volDelta);
        owner.civ.res[Civ.METAL] = Math.max(0.0, owner.civ.res[Civ.METAL] + structDelta);
        if (owner.peer != null && owner.peer.alive) {
            owner.peer.send("RECON_CHARGE", fleetDelta + "\t" + crDelta + "\t" + volDelta + "\t" + structDelta);
        }
    }

    String launchVsRecon(int senderId, int targetId) {
        Profile sender = bySeat(senderId), target = bySeat(targetId);
        if (sender == null || target == null || sender == target) return "Target player not found";
        if (!wars.contains(key(sender.token, target.token))) return "Requires an active war";
        String mkey = sender.token + "~" + target.token;
        if (vsReconMissions.containsKey(mkey)) return "Recon mission already in progress";
        double cd = vsReconCooldown.getOrDefault(mkey, 0.0);
        if (cd > 0) return String.format(java.util.Locale.US, "Recon teams regrouping (%.0f days)", Math.ceil(cd));
        if (sender.civ.fleet < Recon.SHIPS_REQUIRED) return "Needs " + Recon.SHIPS_REQUIRED + " warship in your fleet";
        if (sender.civ.res[Civ.CR] < Recon.COST_CR || sender.civ.res[Civ.FUEL] < Recon.COST_VOL || sender.civ.res[Civ.METAL] < Recon.COST_STRUCT) {
            return String.format(java.util.Locale.US, "Needs %.0f cr, %.0f vol, %.0f struct", Recon.COST_CR, Recon.COST_VOL, Recon.COST_STRUCT);
        }
        ArrayList<Integer> targetSystems = new ArrayList<>(Recon.playerHoldings(target.civ, v.galaxy).keySet());
        double days = Recon.missionDays(sender.civ, v.galaxy, targetSystems);
        double shipPower = sender.civ.fleetAvg > 0 ? sender.civ.fleetAvg : 1.0;
        applyCharge(sender, -Recon.SHIPS_REQUIRED, -Recon.COST_CR, -Recon.COST_VOL, -Recon.COST_STRUCT);
        double nowDay = v.civ != null ? v.civ.day : sender.civ.day;
        Recon.Mission m = new Recon.Mission();
        m.targetKey = mkey;
        m.targetName = Recon.civDisplayName(target.civ, target.name);
        m.launchedDay = nowDay;
        m.totalDays = days;
        m.eta = days;
        m.shipPower = shipPower;
        m.stage = Recon.STAGE_SURVEY;
        vsReconMissions.put(mkey, m);
        persist();
        publishReconState();
        String msg = String.format(java.util.Locale.US, "Reconnaissance ship dispatched toward %s (%.0f days)", m.targetName, days);
        if (sender.peer != null) sender.peer.send("EV", msg);
        else if (sender.token.equals(HOST)) v.toast(msg);
        return null;
    }

    void tickVsRecon(double currentDay, java.util.Random rng) {
        if (!Double.isFinite(lastReconTickDay)) {
            lastReconTickDay = currentDay;
            return;
        }
        double dt = currentDay - lastReconTickDay;
        if (dt < 0.05) return;
        lastReconTickDay = currentDay;
        boolean changed = false;
        java.util.Iterator<java.util.Map.Entry<String, Double>> cdIt = vsReconCooldown.entrySet().iterator();
        while (cdIt.hasNext()) {
            java.util.Map.Entry<String, Double> e = cdIt.next();
            double left = e.getValue() - dt;
            if (left <= 0) { cdIt.remove(); changed = true; }
            else e.setValue(left);
        }
        java.util.Iterator<java.util.Map.Entry<String, Recon.Intel>> intIt = vsReconIntel.entrySet().iterator();
        while (intIt.hasNext()) {
            if (intIt.next().getValue().expired(currentDay)) {
                intIt.remove();
                changed = true;
            }
        }
        java.util.Iterator<java.util.Map.Entry<String, Recon.Mission>> mIt = vsReconMissions.entrySet().iterator();
        while (mIt.hasNext()) {
            Recon.Mission m = mIt.next().getValue();
            m.eta -= dt;
            if (m.eta > 0) continue;
            String[] tokens = m.targetKey.split("~", -1);
            Profile owner = tokens.length == 2 ? profiles.get(tokens[0]) : null;
            Profile target = tokens.length == 2 ? profiles.get(tokens[1]) : null;
            if (owner == null || target == null || !wars.contains(key(owner.token, target.token))) {
                if (owner != null) applyCharge(owner, +1, 0, 0, 0);
                mIt.remove();
                changed = true;
                continue;
            }
            String ownerName = Net.clean(Recon.civDisplayName(owner.civ, owner.name));
            String targetName = Net.clean(Recon.civDisplayName(target.civ, target.name));
            if (m.stage == Recon.STAGE_SURVEY) {
                double risk = Recon.interceptChance(owner.civ, Recon.vsEnemyPower(target.civ));
                if (rng.nextDouble() >= risk) {
                    java.util.TreeMap<Integer, Integer> full = Recon.playerHoldings(target.civ, v.galaxy);
                    Recon.Intel intel = new Recon.Intel();
                    intel.targetKey = m.targetKey;
                    intel.name = targetName;
                    intel.color = territoryColor(target.token);
                    intel.homeSys = target.civ.homeSys;
                    intel.surveyedDay = currentDay;
                    intel.expiresDay = currentDay + Recon.EXPIRE_DAYS;
                    intel.partial = false;
                    intel.holdings.putAll(full);
                    vsReconIntel.put(m.targetKey, intel);
                    applyCharge(owner, +1, 0, 0, 0);
                    vsReconCooldown.put(m.targetKey, Recon.COOLDOWN_DAYS);
                    mIt.remove();
                    changed = true;
                    String msg = "Reconnaissance mapped " + targetName + "'s territory";
                    if (owner.peer != null) owner.peer.send("EV", msg);
                    else if (owner.token.equals(HOST)) v.toast(msg);
                } else {
                    String alert = "Intercepted a reconnaissance ship from " + ownerName;
                    if (target.peer != null) target.peer.send("EV", alert);
                    else if (target.token.equals(HOST)) v.toast(alert);
                    if (rng.nextDouble() < Recon.DAMAGED_ESCAPE_SHARE) {
                        java.util.TreeMap<Integer, Integer> partial = Recon.snapshotHoldings(
                                Recon.playerHoldings(target.civ, v.galaxy), target.civ.homeSys, true, rng);
                        m.pendingColor = territoryColor(target.token);
                        m.pendingHomeSys = target.civ.homeSys;
                        m.pendingSurveyedDay = currentDay;
                        m.pendingHoldings = Recon.encodeHoldings(partial);
                        m.stage = Recon.STAGE_RETURNING_DAMAGED;
                        m.totalDays = Recon.DAMAGED_DELAY_DAYS;
                        m.eta = Recon.DAMAGED_DELAY_DAYS;
                        changed = true;
                        String msg = "Recon ship intercepted by " + targetName + "; returning damaged";
                        if (owner.peer != null) owner.peer.send("EV", msg);
                        else if (owner.token.equals(HOST)) v.toast(msg);
                    } else {
                        vsReconCooldown.put(m.targetKey, Recon.COOLDOWN_DAYS);
                        mIt.remove();
                        changed = true;
                        String msg = "Recon ship destroyed by " + targetName + "; survey failed";
                        if (owner.peer != null) owner.peer.send("EV", msg);
                        else if (owner.token.equals(HOST)) v.toast(msg);
                    }
                }
            } else {
                applyCharge(owner, +1, 0, 0, -Recon.REPAIR_STRUCT);
                java.util.TreeMap<Integer, Integer> partial = Recon.parseHoldings(m.pendingHoldings, v.galaxy == null ? 0 : v.galaxy.systems.size());
                if (!partial.isEmpty()) {
                    Recon.Intel intel = new Recon.Intel();
                    intel.targetKey = m.targetKey;
                    intel.name = targetName;
                    intel.color = m.pendingColor != 0 ? m.pendingColor : territoryColor(target.token);
                    intel.homeSys = m.pendingHomeSys >= 0 ? m.pendingHomeSys : target.civ.homeSys;
                    intel.surveyedDay = m.pendingSurveyedDay;
                    intel.expiresDay = m.pendingSurveyedDay + Recon.EXPIRE_DAYS;
                    intel.partial = true;
                    intel.holdings.putAll(partial);
                    vsReconIntel.put(m.targetKey, intel);
                }
                vsReconCooldown.put(m.targetKey, Recon.COOLDOWN_DAYS);
                mIt.remove();
                changed = true;
                String msg = "Damaged recon ship returned with partial " + targetName + " charts";
                if (owner.peer != null) owner.peer.send("EV", msg);
                else if (owner.token.equals(HOST)) v.toast(msg);
            }
        }
        if (changed) {
            persist();
            publishReconState();
            shareTerritory();
        }
    }

    void publishReconState() {
        double currentDay = v.civ != null ? v.civ.day : 0;
        for (Profile member : profiles.values()) {
            if (member.seat() < 0) continue;
            StringBuilder payload = new StringBuilder();
            for (Profile other : profiles.values()) {
                if (member == other || other.seat() < 0) continue;
                String mkey = member.token + "~" + other.token;
                Recon.Mission m = vsReconMissions.get(mkey);
                Recon.Intel intel = activeVsIntel(member, other, currentDay);
                double cd = vsReconCooldown.getOrDefault(mkey, 0.0);
                if (m == null && intel == null && cd <= 0) continue;
                int busy = m != null || cd > 0 ? 1 : 0;
                String label = m != null ? (m.stage == Recon.STAGE_RETURNING_DAMAGED ? "Returning damaged" : "Mapping")
                        + " (" + (int) Math.ceil(m.eta) + "d)"
                        : cd > 0 ? "Regrouping (" + (int) Math.ceil(cd) + "d)"
                        : intel.outdated(currentDay) ? "Outdated intel · Day " + (int) Math.floor(intel.surveyedDay)
                        : "Mapped · Day " + (int) Math.floor(intel.surveyedDay);
                payload.append(other.seat()).append('\t').append(busy).append('\t').append(Net.clean(label)).append('\n');
            }
            String body = payload.toString();
            if (member.peer != null) member.peer.send("RECON_STATE", body);
            else if (member.token.equals(HOST)) coop.applyReconState(body);
        }
    }

    void persist() {
        if (!net.host) return;
        SharedPreferences.Editor edit = v.prefs().edit();
        StringBuilder ids = new StringBuilder();
        for (Profile p : profiles.values()) {
            if (p.token.equals(HOST)) continue; // the hosting player's save is the normal galaxy save
            if (ids.length() > 0) ids.append(',');
            ids.append(p.token);
            edit.putString(prefix + "player." + p.token, p.civ.save());
            edit.putString(prefix + "name." + p.token, p.name);
            edit.putString(prefix + "mods." + p.token, p.civ.modState.toJson());
        }
        edit.putString(prefix + "players", ids.toString());
        if (ages) edit.putString(prefix + "ages", "1");
        ArrayList<String> pairs = new ArrayList<>(alliances);
        Collections.sort(pairs);
        edit.putString(prefix + "alliances", String.join(",", pairs));
        ArrayList<String> warPairs = new ArrayList<>(wars);
        Collections.sort(warPairs);
        edit.putString(prefix + "wars", String.join(",", warPairs));
        ArrayList<String> pastAttacks = new ArrayList<>(aggressions);
        Collections.sort(pastAttacks);
        edit.putString(prefix + "attacks", String.join(",", pastAttacks));
        ArrayList<String> chartPairs = new ArrayList<>(sharedCharts);
        Collections.sort(chartPairs);
        edit.putString(prefix + "charts", String.join(",", chartPairs));
        ArrayList<String> cohabPairs = new ArrayList<>(cohabitations);
        Collections.sort(cohabPairs);
        edit.putString(prefix + "cohab", String.join(",", cohabPairs));
        StringBuilder misSb = new StringBuilder();
        for (Recon.Mission m : vsReconMissions.values()) misSb.append(Recon.serializeMission(m)).append('\n');
        edit.putString(prefix + "recon.missions", misSb.toString());
        StringBuilder nat = new StringBuilder();
        for (Natives.People n : natives) nat.append(Natives.line(n)).append('\n');
        edit.putString(prefix + "natives", nat.toString());
        StringBuilder intSb = new StringBuilder();
        for (Recon.Intel in : vsReconIntel.values()) intSb.append(Recon.serializeIntel(in)).append('\n');
        edit.putString(prefix + "recon.intel", intSb.toString());
        StringBuilder cdSb = new StringBuilder();
        for (java.util.Map.Entry<String, Double> e : vsReconCooldown.entrySet()) {
            if (e.getValue() > 0) cdSb.append(e.getKey()).append('\t').append(e.getValue()).append('\n');
        }
        edit.putString(prefix + "recon.cooldown", cdSb.toString());
        if (v.currentSlot >= 0 && v.galaxy != null) {
            edit.putString("gstate." + v.currentSlot, v.galState());
        }
        edit.commit();
        lastPersist = System.currentTimeMillis();
    }
}
