package net.notaglitch.SolarSim;

import org.json.JSONArray;
import org.json.JSONObject;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.*;
import java.util.*;

/**
 * Private append-only dedicated-server message archive. Alliance audiences are
 * captured at delivery time and NEVER included in HTTP responses.
 * All mutations happen on the authoritative server game thread.
 */
final class ServerChatHistory {
    private static final int MAX_MESSAGES = 1500;
    private static final long COMPACT_AFTER_BYTES = 4_000_000L;
    private final Path file;
    private final ArrayDeque<JSONObject> records = new ArrayDeque<>();
    private long sequence;

    ServerChatHistory(Path file) throws IOException {
        this.file = file.toAbsolutePath().normalize();
        Files.createDirectories(this.file.getParent());
        if (!Files.isRegularFile(this.file)) return;
        try (java.io.BufferedReader lines = Files.newBufferedReader(this.file, StandardCharsets.UTF_8)) {
            String line;
            while ((line = lines.readLine()) != null) {
                if (line.length() > 5000) continue;
                try {
                    JSONObject item = new JSONObject(line);
                    if (!valid(item)) continue;
                    sequence = Math.max(sequence, item.getLong("seq"));
                    records.addLast(item);
                    if (records.size() > MAX_MESSAGES) records.removeFirst();
                } catch (RuntimeException ignored) { /* skip a truncated final line */ }
            }
        }
    }

    private static boolean valid(JSONObject item) {
        String channel = item.optString("channel");
        return ("global".equals(channel) || "trading".equals(channel) || "alliance".equals(channel))
                && item.optLong("seq") > 0
                && item.optString("name").length() <= 60
                && item.optString("text").length() <= ChatChannels.MAX_CHARS
                && (!"alliance".equals(channel) || item.optJSONArray("audience") != null);
    }

    synchronized boolean record(String token, String displayName, String channel,
                                String body, Collection<String> audience) {
        String key = ChatChannels.channel(channel), clean = ChatChannels.clean(body);
        if (key == null || clean == null) return false;
        String name = displayName == null ? "Player" : ChatChannels.clean(displayName);
        if (name == null) name = "Player";
        if (name.length() > 40) name = name.substring(0, 40);
        boolean privateAlliance = "alliance".equals(key);
        JSONArray allowed = new JSONArray();
        if (privateAlliance) {
            if (audience == null || audience.isEmpty()) return false;
            for (String member : audience)
                if (member != null && member.matches("[0-9a-f-]{36}")) allowed.put(member);
            if (allowed.length() == 0) return false;
        }
        JSONObject entry = new JSONObject()
                .put("seq", ++sequence).put("time", System.currentTimeMillis())
                .put("channel", key).put("name", name).put("text", clean)
                .put("audience", allowed);
        records.addLast(entry);
        if (records.size() > MAX_MESSAGES) records.removeFirst();
        try {
            Files.writeString(file, entry.toString() + "\n", StandardCharsets.UTF_8,
                    StandardOpenOption.CREATE, StandardOpenOption.APPEND);
            if (Files.size(file) > COMPACT_AFTER_BYTES) compact();
        } catch (IOException ex) {
            System.err.println("[chat-history] Failed to persist message: " + ex.getMessage());
            return false;
        }
        return true;
    }

    private void compact() throws IOException {
        Path temporary = file.resolveSibling(file.getFileName() + ".tmp");
        StringBuilder latest = new StringBuilder();
        for (JSONObject item : records) latest.append(item).append('\n');
        Files.writeString(temporary, latest.toString(), StandardCharsets.UTF_8,
                StandardOpenOption.CREATE, StandardOpenOption.TRUNCATE_EXISTING);
        try {
            Files.move(temporary, file, StandardCopyOption.REPLACE_EXISTING,
                    StandardCopyOption.ATOMIC_MOVE);
        } catch (AtomicMoveNotSupportedException ex) {
            Files.move(temporary, file, StandardCopyOption.REPLACE_EXISTING);
        }
    }

    synchronized JSONObject read(String channel, String verifiedToken, int limit) {
        String key = ChatChannels.channel(channel);
        if (key == null) return new JSONObject().put("error", "Unknown channel");
        int cap = Math.max(1, Math.min(100, limit));
        ArrayList<JSONObject> selected = new ArrayList<>();
        Iterator<JSONObject> iterator = records.descendingIterator();
        while (iterator.hasNext() && selected.size() < cap) {
            JSONObject item = iterator.next();
            if (!key.equals(item.optString("channel"))) continue;
            if ("alliance".equals(key)) {
                if (verifiedToken == null || verifiedToken.isBlank()) continue;
                JSONArray audience = item.optJSONArray("audience");
                boolean authorized = false;
                if (audience != null) for (int i = 0; i < audience.length(); i++)
                    if (verifiedToken.equals(audience.optString(i))) { authorized = true; break; }
                if (!authorized) continue;
            }
            selected.add(new JSONObject()
                    .put("seq", item.getLong("seq"))
                    .put("time", item.getLong("time"))
                    .put("channel", key)
                    .put("name", item.getString("name"))
                    .put("text", item.getString("text")));
        }
        Collections.reverse(selected);
        return new JSONObject().put("channel", key).put("messages", new JSONArray(selected));
    }
}
