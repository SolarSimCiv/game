package net.notaglitch.SolarSim;

import android.content.SharedPreferences;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;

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
    long lastPersist;

    static final class Profile {
        final String token;
        Civ civ;
        Net.Peer peer;
        String name;
        final int species;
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

    VsGame(Coop coop) {
        this.coop = coop;
        this.v = coop.v;
        this.net = coop.net;
        this.prefix = "vs." + v.currentSlot + ".";
        if (!net.dedicated && v.civ != null)
            profiles.put(HOST, new Profile(HOST, v.civ, net.myName));
        SharedPreferences p = v.prefs();
        for (String token : p.getString(prefix + "players", "").split(",")) {
            if (!validToken(token)) continue;
            Civ saved = Civ.load(p.getString(prefix + "player." + token, null));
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

    /** what each player's map was last told of the others' territory (by seat) */
    private final HashMap<Integer, String> territorySent = new HashMap<>();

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
        StringBuilder line = new StringBuilder(Net.clean(p.name)).append('\t').append(territoryColor(p.token)).append('\t').append(p.civ.homeSys).append('\t');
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
        for (Profile me : profiles.values()) {
            boolean host = me.token.equals(HOST);
            if (!host && (me.peer == null || !me.peer.alive)) continue;
            StringBuilder text = new StringBuilder();
            for (java.util.Map.Entry<Profile, String> e : lines.entrySet())
                if (e.getKey() != me) text.append(e.getValue()).append('\n');
            int seat = me.seat();
            live.add(seat);
            String body = text.toString();
            if (body.equals(territorySent.get(seat))) continue;
            territorySent.put(seat, body);
            if (host) coop.applyPlayerTerritory(body);
            else me.peer.send("VS_TERR", body);
        }
        territorySent.keySet().retainAll(live); // a player who comes back is sent it again
    }

    Profile forPeer(Net.Peer peer) {
        if (peer == null) return null;
        Profile p = profiles.get(peer.token);
        return p != null && p.peer == peer ? p : null;
    }

    /** Allocate a unique home in this galaxy. Player species is chosen before joining. */
    private Civ found(int species, String token, String requestedFriend) {
        if (v.galaxy == null || v.galaxy.systems.isEmpty()) return null;
        HashSet<Integer> occupied = new HashSet<>();
        for (Profile p : profiles.values()) occupied.add(p.civ.homeSys);
        if (v.civ != null) occupied.add(v.civ.homeSys);
        int count = v.galaxy.systems.size();
        ArrayList<Integer> candidates = new ArrayList<>();
        // The host controls placement; a target must have explicitly opted in.
        // Existing profiles are never relocated, and other players' locations stay private.
        if (requestedFriend != null && !requestedFriend.isBlank()) {
            for (Profile friend : profiles.values()) {
                if (friend.name == null || !friend.name.equalsIgnoreCase(requestedFriend)) continue;
                boolean consent = friend.peer != null ? friend.peer.alive && friend.peer.allowNearbySpawns
                        : friend.token.equals(HOST) && !net.dedicated && v.allowVsNearbySpawns();
                if (consent) {
                    candidates.addAll(VsSpawn.choices(v.galaxy.neighbors,friend.civ.homeSys,
                            occupied,new java.security.SecureRandom()));
                }
                break;
            }
        }
        int nearbyCount = candidates.size();
        int start = Math.floorMod(token.hashCode(), count);
        for (int i = 0; i < count; i++) {
            int index = (start + i) % count;
            if (!candidates.contains(index)) candidates.add(index);
        }
        // Natural worlds first. Then, if necessary, reroll one pristine system.
        // The friend-assisted 6-12-hop area retains priority within each pass.
        for (int phase = 0; phase < 4; phase++) {
            boolean reroll = phase == 1 || phase == 3;
            boolean near = phase < 2;
            int begin = near ? 0 : nearbyCount;
            int end = near ? nearbyCount : candidates.size();
            for (int i = begin; i < end; i++) {
                int index = candidates.get(i);
                if (occupied.contains(index)) continue;
                Galaxy.StarSys star = v.galaxy.systems.get(index);
                Galaxy.Planet natural = Galaxy.naturalSpawnHome(star);
                if (natural == null && reroll && canReseed(star, occupied) &&
                        Galaxy.seedHomeInPristineSystem(star, token.hashCode(), 128))
                    natural = Galaxy.naturalSpawnHome(star);
                if (natural == null) continue;
                Galaxy.Planet prepared = CivView.ensureHome(star, natural.name, species);
                if (prepared == null) continue;
                Civ c = Civ.found(index, star.name, prepared.name, prepared.type, species);
                // A galaxy without computer civilizations has none for anyone who joins it either.
                if (v.civ != null && v.civ.rivalsPlaced && v.civ.rivals.isEmpty()) c.rivalsPlaced = true;
                c.day = v.civ != null ? v.civ.day : 0;
                c.fog = true;
                c.seen.add(index);
                return c;
            }
        }
        return null;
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

    Profile join(Net.Peer peer) {
        if (!validToken(peer.token)) return null;
        Profile p = profiles.get(peer.token);
        if (p != null && p.peer != null && p.peer.alive && p.peer != peer) return null;
        if (p == null) {
            Civ civ = found(peer.species, peer.token, peer.spawnNearName);
            if (civ == null) return null;
            p = new Profile(peer.token, civ, peer.name);
            profiles.put(peer.token, p);
            SolarSimLog.log("VS","INFO","Founded new civilization for "+peer.name+" at system "+civ.homeSys);
        }
        p.peer = peer;
        p.name = peer.name;
        peer.species = p.species;
        persist();
        return p;
    }

    void receiveState(Net.Peer sender, String text) {
        Profile p = forPeer(sender);
        if (p == null || text == null || text.length() > 2_000_000) return;
        Civ incoming = Civ.load(text);
        if (incoming == null || incoming.homeSys != p.civ.homeSys || incoming.species != p.species
                || incoming.homeBody == null || !incoming.homeBody.equals(p.civ.homeBody)
                || !Double.isFinite(incoming.day) || incoming.day + 2 < p.civ.day
                || incoming.day > p.civ.day + 10000) return;
        for (double n : incoming.res) if (!Double.isFinite(n) || n < -0.001 || n > 1e16) return;
        incoming.seen.addAll(p.civ.seen);
        incoming.visited.addAll(p.civ.visited);
        // Civilization names are host-authoritative. VS_STATE is not a rename API:
        // never accept a forged name in a client-controlled economy snapshot.
        incoming.civName=p.civ.civName;
        p.civ = incoming;
        shareDiscovery(p);
        if (System.currentTimeMillis() - lastPersist >= 30_000L) persist();
    }

    /** Authoritative rename: the caller is derived from the live authenticated peer. */
    boolean renameCiv(Net.Peer peer,String proposed) {
        Profile player=forPeer(peer);
        if(player==null || !CivName.valid(proposed))return false;
        player.civ.civName=CivName.safe(proposed);
        persist();
        publishCivilizationNames();
        return true;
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
        persist();
        publishAlliances();
        publishWars();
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
        if (sender == null || enemy == null || sender == enemy) return false;
        HashSet<String> attackers = wholeAlliance ? faction(sender.token) : new HashSet<>();
        HashSet<String> defenders = wholeAlliance ? faction(enemy.token) : new HashSet<>();
        if (!wholeAlliance) { attackers.add(sender.token); defenders.add(enemy.token); }
        if (!Collections.disjoint(attackers, defenders)) return false;
        for (String a : attackers) for (String b : defenders)
            if (alliances.contains(key(a, b))) return false;
        boolean changed = false;
        for (String a : attackers) for (String b : defenders) {
            changed |= wars.add(key(a, b));
            aggressions.add(a + "~" + b);
        }
        if (!changed) return false;
        peaceOffers.clear();
        persist();
        publishWars();
        net.broadcast("EV", Net.clean(sender.name) + (wholeAlliance ? "'s alliance" : "")
                + " declared war on " + Net.clean(enemy.name) + (wholeAlliance ? "'s alliance" : ""), null);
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
        }
        edit.putString(prefix + "players", ids.toString());
        ArrayList<String> pairs = new ArrayList<>(alliances);
        Collections.sort(pairs);
        edit.putString(prefix + "alliances", String.join(",", pairs));
        ArrayList<String> warPairs = new ArrayList<>(wars);
        Collections.sort(warPairs);
        edit.putString(prefix + "wars", String.join(",", warPairs));
        ArrayList<String> pastAttacks = new ArrayList<>(aggressions);
        Collections.sort(pastAttacks);
        edit.putString(prefix + "attacks", String.join(",", pastAttacks));
        edit.commit();
        lastPersist = System.currentTimeMillis();
    }
}
