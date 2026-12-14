package net.notaglitch.SolarSim;

import android.content.SharedPreferences;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.AtomicMoveNotSupportedException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashSet;
import java.util.List;

/**
 * Dedicated-only, human-readable exports of the active galaxy.
 *
 * The engine's original solarsim.properties is preserved for compatibility. This directory
 * gives administrators a modifiable snapshot of each player civilization and diplomacy.
 * Edits to *.civ and diplomacy.txt are imported on the next game start; changing world.json
 * does not regenerate a world (generation lives in settings.yml).
 */
final class ServerGalaxyFiles {
    private static Path data() {
        return Path.of(System.getProperty("solarsim.data.dir", "solarsim-server-data"))
                .toAbsolutePath().normalize();
    }

    static Path galaxyFolder() { return data().resolve("galaxy"); }

    private static void atomic(Path target, String content) throws IOException {
        Files.createDirectories(target.getParent());
        Path temp = Files.createTempFile(target.getParent(), ".solarsim-", ".tmp");
        try {
            Files.writeString(temp, content, StandardCharsets.UTF_8);
            try {
                Files.move(temp, target, StandardCopyOption.REPLACE_EXISTING,
                        StandardCopyOption.ATOMIC_MOVE);
            } catch (AtomicMoveNotSupportedException ex) {
                Files.move(temp, target, StandardCopyOption.REPLACE_EXISTING);
            }
        } finally { Files.deleteIfExists(temp); }
    }

    static void importEdits(SimView sim) throws IOException {
        if (sim.currentSlot < 0) return;
        Path galaxy = galaxyFolder();
        if (!Files.isDirectory(galaxy)) return;
        SharedPreferences prefs = sim.prefs();
        String key = "vs." + sim.currentSlot + ".";
        String[] ids = prefs.getString(key + "players", "").split(",");
        HashSet<String> known = new HashSet<>();
        for (String id : ids) if (VsGame.validToken(id)) known.add(id);
        SharedPreferences.Editor edits = prefs.edit();
        for (String token : known) {
            Path civFile = galaxy.resolve("civilizations").resolve(token + ".civ");
            if (!Files.isRegularFile(civFile) || Files.size(civFile) > 2_000_000) continue;
            String candidate = Files.readString(civFile, StandardCharsets.UTF_8);
            Civ civ = Civ.load(candidate);
            if (civ != null && civ.homeSys >= 0 && civ.homeSys < sim.galaxy.systems.size()) {
                edits.putString(key + "player." + token, candidate);
            } else {
                System.err.println("Ignoring invalid administrator-edited civilization: " + token);
            }
        }
        Path diplomaticFile = galaxy.resolve("diplomacy.txt");
        if (Files.isRegularFile(diplomaticFile) && Files.size(diplomaticFile) <= 256_000) {
            ArrayList<String> alliances = new ArrayList<>(), wars = new ArrayList<>();
            for (String line : Files.readAllLines(diplomaticFile, StandardCharsets.UTF_8)) {
                String trimmed = line.trim();
                if (trimmed.isEmpty() || trimmed.startsWith("#")) continue;
                String[] words = trimmed.split("\\s+");
                if (words.length != 3) {
                    System.err.println("Ignoring invalid diplomacy line: " + trimmed);
                    continue;
                }
                boolean validA = words[1].equals(VsGame.HOST) || known.contains(words[1]);
                boolean validB = words[2].equals(VsGame.HOST) || known.contains(words[2]);
                if (!validA || !validB || words[1].equals(words[2])) continue;
                String pair = VsGame.key(words[1], words[2]);
                if (words[0].equals("alliance") && !alliances.contains(pair)) alliances.add(pair);
                else if (words[0].equals("war") && !wars.contains(pair)) wars.add(pair);
            }
            edits.putString(key + "alliances", String.join(",", alliances));
            edits.putString(key + "wars", String.join(",", wars));
        }
        if (!edits.commit()) throw new IOException("Could not import administrator-edited galaxy data");
    }

    static void export(SimView sim, String gameMode) throws IOException {
        if (sim.galaxy == null || sim.currentSlot < 0) return;
        Path folder = galaxyFolder();
        Files.createDirectories(folder);
        Galaxy g = sim.galaxy;
        String json = "{\n"
                + "  \"note\": \"Read-only live snapshot; configure new worlds using settings.yml\",\n"
                + "  \"name\": \"" + escape(g.name) + "\",\n"
                + "  \"seed\": " + g.seed + ",\n"
                + "  \"shape\": " + g.type + ",\n"
                + "  \"stars\": " + g.genStars + ",\n"
                + "  \"habitable_percentage\": " + g.habPct + ",\n"
                + "  \"hyperlanes\": " + g.lanes + ",\n"
                + "  \"hazard_percentage\": " + g.hazPct + ",\n"
                + "  \"mode\": \"" + escape(gameMode) + "\",\n"
                + "  \"slot\": " + sim.currentSlot + ",\n"
                + "  \"days\": " + (sim.civ == null ? 0 : sim.civ.day) + "\n"
                + "}\n";
        atomic(folder.resolve("world.json"), json);
        if (sim.coop == null || sim.coop.vsGame == null) return;
        VsGame vs = sim.coop.vsGame;
        Path players = folder.resolve("civilizations");
        Files.createDirectories(players);
        for (VsGame.Profile profile : vs.profiles.values()) {
            if (!VsGame.validToken(profile.token)) continue;
            atomic(players.resolve(profile.token + ".civ"), profile.civ.save());
        }
        List<String> allianceLines = new ArrayList<>(), warLines = new ArrayList<>();
        for (String key : vs.alliances) allianceLines.add("alliance " + key.replace('~', ' '));
        for (String key : vs.wars) warLines.add("war " + key.replace('~', ' '));
        Collections.sort(allianceLines);
        Collections.sort(warLines);
        StringBuilder text = new StringBuilder("# Administrator editable while the server is STOPPED.\n")
                .append("# alliance <player-uuid> <player-uuid> or war <player-uuid> <player-uuid>\n")
                .append("# Edits take effect on the next server start, after making a backup.\n");
        for (String a : allianceLines) text.append(a).append('\n');
        for (String w : warLines) text.append(w).append('\n');
        atomic(folder.resolve("diplomacy.txt"), text.toString());
    }

    private static String escape(String s) {
        if (s == null) return "";
        return s.replace("\\", "\\\\").replace("\"", "\\\"")
                .replace("\n", "\\n").replace("\r", "\\r");
    }

    static void clearExports() throws IOException {
        Path target = galaxyFolder();
        if (!Files.exists(target)) return;
        try (java.util.stream.Stream<Path> paths = Files.walk(target)) {
            List<Path> sorted = paths.sorted(java.util.Comparator.reverseOrder()).toList();
            for (Path p : sorted) {
                if (Files.isSymbolicLink(p)) throw new IOException("Refusing to reset symlink: " + p);
                Files.delete(p);
            }
        }
    }
}
