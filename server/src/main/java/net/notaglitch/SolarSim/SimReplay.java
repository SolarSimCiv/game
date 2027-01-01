package net.notaglitch.SolarSim;

import android.content.Context;
import java.io.File;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.MessageDigest;
import java.util.*;
import net.notaglitch.SolarSim.mods.JvmModBackend;
import net.notaglitch.SolarSim.mods.ModManager;
import net.notaglitch.solarsim.api.ModPlatform;
import net.notaglitch.solarsim.api.json.ModJson;

/**
 * A recorded stretch of a galaxy: the save it started from, the commands given on the way and a fingerprint of the whole
 * simulation at the end of every day. Playing it again from the same save has to give the same fingerprints; the first day that
 * differs is where a mod (or the game) stopped being deterministic. Nobody plays while it runs: what a player does with the
 * mouse isn't part of a recording, only commands are.
 */
public final class SimReplay {
    public static final int FORMAT = 1, MAX_DAYS = 10_000;

    /** something typed at the console, so many days after the start */
    public record Command(double day, String line) {}

    private final Map<String, String> start = new TreeMap<>(), mods = new TreeMap<>();
    private final List<Command> commands = new ArrayList<>();
    private final List<String> days = new ArrayList<>();
    private int slot, speed;

    public int days() { return days.size(); }
    public Map<String, String> mods() { return Collections.unmodifiableMap(mods); }

    /** plays a server's (or the desktop game's) saved galaxy on for some days, in a copy: the save itself isn't touched */
    public static SimReplay record(File save, int slot, File modsDir, int days, int speed, List<Command> commands) throws IOException {
        if (days < 1 || days > MAX_DAYS) throw new IllegalArgumentException("Days: 1 to " + MAX_DAYS);
        if (speed < 0 || speed >= SimView.CIV_SPEEDS.length) throw new IllegalArgumentException("Speed: 0 to " + (SimView.CIV_SPEEDS.length - 1));
        Properties all = new Properties();
        try (var in = Files.newBufferedReader(save.toPath(), StandardCharsets.UTF_8)) { all.load(in); }
        SimReplay r = new SimReplay();
        r.slot = slot < 0 ? Integer.parseInt(all.getProperty("server.slot", "-1")) : slot;
        for (var e : SaveFolders.peek(new File(save.getAbsoluteFile().getParentFile(), "saves"), r.slot).entrySet()) all.setProperty(e.getKey(), e.getValue());
        // only this galaxy's own part of the save: never passwords, codes or accounts
        for (String k : all.stringPropertyNames()) if (k.matches("[A-Za-z.]+\\." + r.slot + "(\\.\\d+)?") && !k.startsWith("server.")) r.start.put(k, all.getProperty(k));
        if (!r.start.containsKey("civ." + r.slot)) throw new IOException("There's no saved galaxy there");
        r.speed = speed;
        r.commands.addAll(commands);
        r.commands.sort(Comparator.comparingDouble(Command::day));
        r.days.addAll(r.play(modsDir, days, r.mods));
        return r;
    }

    /** plays it again. What came of it, in words; {@code differs[0]} is the first day that wasn't the same, or 0 */
    public String check(File modsDir, int[] differs) throws IOException {
        Map<String, String> with = new TreeMap<>();
        List<String> again = play(modsDir, days.size(), with);
        differs[0] = 0;
        for (int i = 0; i < days.size() && differs[0] == 0; i++) if (!days.get(i).equals(again.get(i))) differs[0] = i + 1;
        String note = with.equals(mods) ? "" : " It was recorded with the mods " + mods + " and played with " + with + ".";
        return differs[0] == 0 ? "The same on all " + days.size() + " days." + note : "Day " + differs[0] + " of " + days.size() + " came out differently." + note;
    }

    private List<String> play(File modsDir, int count, Map<String, String> with) throws IOException {
        Path dir = Files.createTempDirectory("solarsim-replay");
        String dataDir = System.getProperty("solarsim.data.dir");
        ModManager before = ModManager.get();
        System.setProperty("solarsim.data.dir", dir.toString());
        SimView v = null;
        try {
            v = new SimView(new Context());
            v.poster = Runnable::run;
            v.desktopSetSize(1280, 720);
            var edit = v.prefs().edit();
            for (var e : start.entrySet()) edit.putString(e.getKey(), e.getValue());
            edit.putString("slots", "" + slot).commit();
            ModManager mm = new ModManager(new JvmModBackend(ModPlatform.SERVER, modsDir, dir.resolve("cache").toFile(), List.of(), null, null));
            mm.attachPrefs(v.prefs(), v.prefs());
            ModManager.install(mm);
            mm.scanInstalledMods();
            v.refreshSlots();
            v.loadSlot(slot);
            if (v.modsMissingFor != null) throw new IOException("This galaxy needs its mods: " + String.join("; ", v.modsMissing));
            if (v.civ == null || v.galaxy == null) throw new IOException("This galaxy was saved by another version of the game");
            for (var c : mm.activeMods()) with.put(c.id(), c.manifest.version());
            v.civ.craftTag = "";
            v.speedIdx = speed;
            v.paused = false;
            Logistics.rnd.setSeed(v.galaxy.seed);
            List<String> out = new ArrayList<>();
            double from = v.civ.day;
            int next = 0;
            for (long idle = 0; out.size() < count; ) {
                while (next < commands.size() && v.civ.day - from >= commands.get(next).day()) {
                    String line = commands.get(next++).line();
                    mm.executeCommand(line.split(" ")[0], line, Optional.empty(), true);
                }
                double was = v.civ.day;
                v.tickSimulation();
                mm.tick();
                if (v.civ.day <= was && ++idle > 10_000) throw new IOException("The galaxy stands still");
                if (v.civ.day > was) idle = 0;
                if (Math.floor(v.civ.day - from) > out.size()) out.add(fingerprint(v));
            }
            return out;
        } finally {
            if (v != null) SimHooks.leave(v.civ);
            ModManager mine = ModManager.get();
            if (mine != null && mine != before) mine.deactivateWorldMods();
            ModManager.install(before);
            if (dataDir == null) System.clearProperty("solarsim.data.dir");
            else System.setProperty("solarsim.data.dir", dataDir);
            try (var files = Files.walk(dir)) {
                for (Path p : files.sorted(Comparator.reverseOrder()).toList()) p.toFile().delete();
            }
        }
    }

    /** of everything that is simulated: the empire, what mods keep, and where every body is, to the last digit */
    private static String fingerprint(SimView v) {
        StringBuilder b = new StringBuilder(v.civ.save()).append('\n').append(v.civ.modState.toJson());
        for (Body o : v.bodies) for (double x : new double[]{o.x, o.y, o.vx, o.vy, o.m}) b.append('\n').append(Long.toHexString(Double.doubleToLongBits(x)));
        try {
            return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(b.toString().getBytes(StandardCharsets.UTF_8)), 0, 12);
        } catch (java.security.NoSuchAlgorithmException impossible) {
            throw new IllegalStateException(impossible);
        }
    }

    public String toJson() {
        Map<String, Object> o = new LinkedHashMap<>();
        o.put("format", FORMAT);
        o.put("save", Civ.SAVE_TAG);
        o.put("slot", slot);
        o.put("speed", speed);
        o.put("mods", mods);
        List<Object> said = new ArrayList<>();
        for (Command c : commands) said.add(Map.of("day", c.day(), "line", c.line()));
        o.put("commands", said);
        o.put("days", days);
        o.put("start", start);
        return ModJson.stringify(o);
    }

    public static SimReplay parse(String json) {
        Map<String, Object> o = ModJson.parseObject(json);
        if (ModJson.getInt(o, "format", 0) != FORMAT) throw new IllegalArgumentException("Not a recording this version can play");
        if (!Civ.SAVE_TAG.equals(ModJson.getString(o, "save", ""))) throw new IllegalArgumentException("Recorded with another version of the game");
        SimReplay r = new SimReplay();
        r.slot = ModJson.getInt(o, "slot", 0);
        r.speed = Math.max(0, Math.min(SimView.CIV_SPEEDS.length - 1, ModJson.getInt(o, "speed", SimView.CIV_SPEED_DEFAULT)));
        for (var e : ModJson.getObject(o, "mods").entrySet()) r.mods.put(e.getKey(), String.valueOf(e.getValue()));
        for (var e : ModJson.getObject(o, "start").entrySet()) r.start.put(e.getKey(), String.valueOf(e.getValue()));
        for (Object d : ModJson.getArray(o, "days")) r.days.add(String.valueOf(d));
        for (Object c : ModJson.getArray(o, "commands")) if (c instanceof Map<?, ?> m && m.get("day") instanceof Number day) r.commands.add(new Command(day.doubleValue(), String.valueOf(m.get("line"))));
        if (r.days.isEmpty() || r.days.size() > MAX_DAYS) throw new IllegalArgumentException("A recording has 1 to " + MAX_DAYS + " days");
        return r;
    }

    /** "replay record FILE" and "replay check FILE"; the exit code */
    public static int main(String[] a, Path data, java.io.PrintStream out) {
        try {
            return run(a, data, out);
        } catch (java.nio.file.NoSuchFileException e) {
            out.println("Not found: " + e.getMessage());
        } catch (IOException | IllegalArgumentException e) {
            out.println("That didn't work: " + e.getMessage());
        }
        return 2;
    }

    private static int run(String[] a, Path data, java.io.PrintStream out) throws IOException {
        String usage = "replay record FILE [--data DIR] [--days N] [--speed 0-6] [--slot N] [--at DAY \"COMMAND\"]...\nreplay check FILE [--data DIR]";
        if (a.length < 3 || !a[1].equals("record") && !a[1].equals("check")) {
            out.println(usage);
            return 2;
        }
        int days = 30, speed = SimView.CIV_SPEED_DEFAULT, slot = -1;
        List<Command> commands = new ArrayList<>();
        for (int i = 3; i < a.length; i++) {
            if (i + (a[i].equals("--at") ? 2 : 1) >= a.length) {
                out.println(usage);
                return 2;
            }
            switch (a[i]) {
                case "--data": data = Path.of(a[++i]); break;
                case "--days": days = Integer.parseInt(a[++i]); break;
                case "--speed": speed = Integer.parseInt(a[++i]); break;
                case "--slot": slot = Integer.parseInt(a[++i]); break;
                case "--at": commands.add(new Command(Double.parseDouble(a[i + 1]), a[i + 2])); i += 2; break;
                default: out.println(usage); return 2;
            }
        }
        File mods = data.resolve("mods").toFile();
        if (a[1].equals("record")) {
            SimReplay r = record(data.resolve(SAVE_FILE).toFile(), slot, mods, days, speed, commands);
            Files.writeString(Path.of(a[2]), r.toJson());
            out.println("Recorded " + r.days() + " days with the mods " + r.mods());
            return 0;
        }
        int[] differs = new int[1];
        out.println(parse(Files.readString(Path.of(a[2]))).check(mods, differs));
        return differs[0] == 0 ? 0 : 1;
    }

    static final String SAVE_FILE = "solarsim.properties";
}
