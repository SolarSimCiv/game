package net.notaglitch.SolarSim;

import java.util.HashMap;
import java.util.HashSet;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import net.notaglitch.solarsim.api.ModId;
import net.notaglitch.solarsim.api.server.ServerPermission;

/** What the owner of a server lets its mods do, from the {@code mods:} section of {@code settings.yml}. */
public final class ServerModPolicy {
    /** mods that never start */
    public Set<String> blocked = Set.of();
    /** "mod permission", or "* permission" for every mod */
    private Set<String> denied = Set.of();
    /** a command, or "mod:command", and who may use it: everyone, operator or nobody */
    public Map<String, String> commands = Map.of();
    /** what the mods of one player may send */
    public int packetsPerSecond = 40, packetKbPerSecond = 512;
    /** scheduled tasks one mod can have waiting */
    public int maxTasks = 1024;
    /** how long a mod may take of each tick, on average, before it is stopped; 0 = no limit */
    public int maxTickMs;

    public boolean allows(String mod, ServerPermission what) { return !denied.contains(mod + " " + what.id()) && !denied.contains("* " + what.id()); }

    private static String[] list(String v) { return v.isBlank() ? new String[0] : v.trim().split("\\s*,\\s*"); }

    private static int number(String v, int min, int max) {
        int n = Integer.parseInt(v);
        if (n < min || n > max) throw new IllegalArgumentException("must be " + min + ".." + max);
        return n;
    }

    /**
     * Takes one setting, by its name without "mods.". False if there is none like it.
     * @throws IllegalArgumentException saying what is wrong with the value
     */
    public boolean set(String key, String v) {
        switch (key) {
            case "blocked_mods": {
                Set<String> out = new HashSet<>();
                for (String id : list(v)) {
                    if (!ModId.isValidNamespace(id)) throw new IllegalArgumentException("must be a list of mod ids: " + id);
                    out.add(id);
                }
                blocked = out;
                return true;
            }
            case "denied_permissions": {
                Set<String> out = new HashSet<>();
                for (String s : list(v)) {
                    int at = s.indexOf(':');
                    String mod = at < 0 ? "" : s.substring(0, at).trim(), what = s.substring(at + 1).trim().toLowerCase(Locale.ROOT);
                    if (!mod.equals("*") && !ModId.isValidNamespace(mod)) throw new IllegalArgumentException("must be a list like some_mod:players, *:http");
                    boolean known = false;
                    for (ServerPermission p : ServerPermission.values()) known |= p.id().equals(what);
                    if (!known) throw new IllegalArgumentException("has no permission called " + what + "; choose players, time, chat, packets, commands, save, http");
                    out.add(mod + " " + what);
                }
                denied = out;
                return true;
            }
            case "command_access": {
                Map<String, String> out = new HashMap<>();
                for (String s : list(v)) {
                    int at = s.indexOf('=');
                    String who = s.substring(at + 1).trim().toLowerCase(Locale.ROOT);
                    if (at < 1 || !Set.of("everyone", "operator", "nobody").contains(who))
                        throw new IllegalArgumentException("must be a list like gift=operator, some_mod:motd=nobody (everyone, operator or nobody)");
                    out.put(s.substring(0, at).trim().replaceFirst("^/", "").toLowerCase(Locale.ROOT), who);
                }
                commands = out;
                return true;
            }
            case "max_packets_per_second": packetsPerSecond = number(v, 1, 1000); return true;
            case "max_packet_kb_per_second": packetKbPerSecond = number(v, 1, 65536); return true;
            case "max_tasks": maxTasks = number(v, 1, 100000); return true;
            case "max_tick_ms": maxTickMs = number(v, 0, 1000); return true;
            default: return false;
        }
    }
}
