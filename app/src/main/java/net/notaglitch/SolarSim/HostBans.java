package net.notaglitch.SolarSim;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/**
 * Who may not come back to the games hosted here. A player who signed in is known by their account; anyone else only by
 * the number their game gives itself, or by name. Kept with the host's settings, so it outlives the galaxy.
 */
final class HostBans {
    private static final String KEY = "multiplayer.bans";
    static final int MAX = 2000;

    private HostBans() {}

    /** one line for each: what they are known by, their name, and the reason */
    private static List<String[]> read(SimView v) {
        List<String[]> out = new ArrayList<>();
        for (String line : v.prefs().getString(KEY, "").split("\n")) {
            String[] f = line.split("\t", -1);
            if (f.length == 3 && !f[0].isEmpty()) out.add(f);
        }
        return out;
    }

    private static boolean write(SimView v, List<String[]> all) {
        StringBuilder b = new StringBuilder();
        for (String[] f : all) b.append(f[0]).append('\t').append(f[1]).append('\t').append(f[2]).append('\n');
        return v.prefs().edit().putString(KEY, b.toString()).commit();
    }

    private static String named(String name) { return "name:" + name.toLowerCase(Locale.ROOT); }

    static String known(Net.Peer p) {
        if (p.nagAuthenticated && p.accountId != null && !p.accountId.isEmpty()) return "nag:" + p.accountId;
        if (p.offlineAuthenticated) return "offline:" + p.name.toLowerCase(Locale.ROOT);
        return p.token == null || p.token.isEmpty() ? named(p.name) : "device:" + p.token;
    }

    private static String text(String s, int max) {
        String t = s == null ? "" : Net.clean(s).trim();
        return t.length() > max ? t.substring(0, max) : t;
    }

    /** what a banned player is told, or null */
    static String refusal(SimView v, Net.Peer p) {
        String id = known(p), name = named(p.name), account = "nag:" + p.accountId;
        for (String[] f : read(v))
            if (f[0].equals(id) || f[0].equals(name) || f[0].equals(account)) return "You are banned from this game" + (f[2].isEmpty() ? "" : ": " + f[2]);
        return null;
    }

    static Net.Peer find(Coop c, String who) {
        if (c == null || who == null) return null;
        String q = who.trim();
        for (Net.Peer p : c.net.peers) if (p.alive && p.id > 0 && (String.valueOf(p.id).equals(q) || !p.accountId.isEmpty() && p.accountId.equals(q))) return p;
        for (Net.Peer p : c.net.peers) if (p.alive && p.id > 0 && p.name.equalsIgnoreCase(q)) return p;
        return null;
    }

    /** @param who a player's number, name or account */
    static String ban(SimView v, Coop c, String who, String reason) {
        String q = text(who, 128), why = text(reason, 200);
        if (q.isEmpty()) return "Ban whom?";
        Net.Peer p = find(c, q);
        if (p == null && q.matches("[0-9]{1,3}")) return "No player has the number " + q;
        String id = p != null ? known(p) : named(q), name = p != null ? text(p.name, 40) : q;
        List<String[]> all = read(v);
        all.removeIf(f -> f[0].equals(id));
        if (all.size() >= MAX) return "The list of bans is full";
        all.add(new String[]{id, name, why});
        if (p == null && q.indexOf(' ') < 0) all.add(new String[]{"nag:" + q, name, why}); // it may have been an account
        if (!write(v, all)) return "The ban could not be saved";
        if (p != null) c.kick(p, "You are banned from this game" + (why.isEmpty() ? "" : ": " + why));
        return name + " is banned";
    }

    static boolean unban(SimView v, String who) {
        String q = text(who, 128);
        List<String[]> all = read(v);
        return !q.isEmpty() && all.removeIf(f -> f[1].equalsIgnoreCase(q) || f[0].equalsIgnoreCase(q) || f[0].equals("nag:" + q)) && write(v, all);
    }

    static List<String> names(SimView v) {
        List<String> out = new ArrayList<>();
        for (String[] f : read(v)) if (!out.contains(f[1])) out.add(f[1]);
        return out;
    }

    static final String[][] HELP = {
            {"/kick <id or name> [reason]", "disconnect a player (ids: /players)"},
            {"/ban <id or name> [reason]", "keep a player out"},
            {"/unban <name>", "let them back in"},
            {"/bans", "who is banned"},
    };

    /** the answer to one of these commands, without its "/", or null if it is something else */
    static String command(SimView v, Coop c, String text) {
        String[] f = text.trim().split("\\s+", 2);
        String rest = f.length > 1 ? f[1].trim() : "";
        switch (f[0].toLowerCase(Locale.ROOT)) {
            case "kick":
            case "ban": {
                boolean ban = f[0].equalsIgnoreCase("ban");
                if (rest.isEmpty()) return "usage: " + (ban ? "ban" : "kick") + " <id or name> [reason]";
                String who = rest, why = "";
                if (find(c, rest) == null) { // names can have spaces: the longest that is somebody here
                    int cut = -1;
                    for (int i = rest.lastIndexOf(' '); i > 0 && cut < 0; i = rest.lastIndexOf(' ', i - 1)) if (find(c, rest.substring(0, i)) != null) cut = i;
                    if (cut < 0) cut = rest.indexOf(' ');
                    if (cut > 0) {
                        who = rest.substring(0, cut);
                        why = rest.substring(cut + 1).trim();
                    }
                }
                if (ban) return ban(v, c, who, why);
                Net.Peer p = find(c, who);
                if (p == null) return "player not found";
                c.kick(p, why);
                return "player kicked";
            }
            case "unban": return rest.isEmpty() ? "usage: unban <name>" : unban(v, rest) ? rest + " may join again" : "There is no such ban";
            case "bans": return names(v).isEmpty() ? "Nobody is banned" : "Banned: " + String.join(", ", names(v));
            default: return null;
        }
    }
}
