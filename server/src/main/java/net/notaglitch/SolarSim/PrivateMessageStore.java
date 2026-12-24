package net.notaglitch.SolarSim;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.*;
import java.util.*;

/**
 * NAG-identity-scoped private conversations for one dedicated galaxy.
 *
 * Stored only in the dedicated server data directory. The caller MUST obtain
 * viewer from the verified server-map OAuth session, never an HTTP body.
 * Recipients must be existing galaxy participants, and invitation recipients
 * must explicitly accept before they can read messages. Each message freezes
 * its audience at send time, so later group additions cannot read older history.
 */
final class PrivateMessageStore {
    private static final int MAX_CONVERSATIONS = 1500;
    private static final int MAX_MESSAGES = 400;
    private static final int MAX_GROUP_MEMBERS = 8;
    private static final int MAX_BYTES = 8_000_000;
    private final Path path;
    private JSONObject state;
    private final Map<String, Long> lastSendAt = new HashMap<>();
    private final Map<String, Long> lastCreateAt = new HashMap<>();

    PrivateMessageStore(Path file) throws IOException {
        path = file.toAbsolutePath().normalize();
        Files.createDirectories(path.getParent());
        if (Files.isSymbolicLink(path)) throw new IOException("Private conversation store may not be a link");
        if (Files.isRegularFile(path)) {
            if (Files.size(path) > MAX_BYTES) throw new IOException("Private conversation store exceeds safety limit");
            try {
                JSONObject loaded = new JSONObject(Files.readString(path, StandardCharsets.UTF_8));
                if (loaded.optInt("version") != 1 || loaded.optJSONArray("conversations") == null ||
                        loaded.optJSONObject("preferences") == null)
                    throw new IOException("Unsupported private conversation state");
                state = loaded;
            } catch (RuntimeException corrupt) {
                throw new IOException("Invalid private conversation data; refusing to discard history", corrupt);
            }
        } else {
            state = new JSONObject().put("version", 1)
                    .put("conversations", new JSONArray())
                    .put("preferences", new JSONObject());
        }
    }

    private static boolean token(String value) { return VsGame.validToken(value); }

    private static String cleanedName(String source) {
        String clean = ChatChannels.clean(source);
        return clean == null ? "Player" : clean.substring(0, Math.min(40, clean.length()));
    }

    private static String cleanTitle(String source) {
        String clean = ChatChannels.clean(source);
        return clean == null ? "Group conversation" : clean.substring(0, Math.min(64, clean.length()));
    }

    private static boolean contains(JSONArray list, String value) {
        if (list == null || value == null) return false;
        for (int i = 0; i < list.length(); i++)
            if (value.equals(list.optString(i))) return true;
        return false;
    }

    private static JSONArray without(JSONArray values, String remove) {
        JSONArray left = new JSONArray();
        if (values != null) for (int i = 0; i < values.length(); i++) {
            String value = values.optString(i);
            if (!remove.equals(value)) left.put(value);
        }
        return left;
    }

    private static JSONObject failed(String reason) {
        return new JSONObject().put("error", reason);
    }

    private static JSONObject settings(JSONObject all, String user) {
        JSONObject preferences = all.getJSONObject("preferences");
        JSONObject existing = preferences.optJSONObject(user);
        if (existing == null) {
            existing = new JSONObject().put("allowRequests", true).put("blocked", new JSONArray());
            preferences.put(user, existing);
        }
        return existing;
    }

    private static boolean blocked(JSONObject all, String recipient, String sender) {
        JSONObject p = all.getJSONObject("preferences").optJSONObject(recipient);
        return p != null && contains(p.optJSONArray("blocked"), sender);
    }

    private static JSONObject find(JSONObject all, String id) {
        JSONArray list = all.getJSONArray("conversations");
        for (int i = 0; i < list.length(); i++) {
            JSONObject item = list.optJSONObject(i);
            if (item != null && id.equals(item.optString("id"))) return item;
        }
        return null;
    }

    private static JSONObject publicConversation(JSONObject item, String viewer, Map<String,String> known) {
        JSONObject summary = new JSONObject()
                .put("id", item.getString("id"))
                .put("type", item.getString("type"))
                .put("title", item.getString("title"))
                .put("pending", !contains(item.getJSONArray("accepted"), viewer))
                .put("canManage", viewer.equals(item.optString("owner")));
        JSONArray members = new JSONArray();
        JSONArray all = item.getJSONArray("members");
        for (int i = 0; i < all.length(); i++) {
            String token = all.getString(i);
            members.put(new JSONObject().put("id", token)
                    .put("name", cleanedName(known.get(token)))
                    .put("accepted", contains(item.getJSONArray("accepted"), token)));
        }
        summary.put("members", members);
        return summary;
    }

    synchronized JSONObject list(String viewer, Map<String,String> known) {
        if (!token(viewer) || !known.containsKey(viewer)) return failed("Join this galaxy with Not a Glitch first");
        JSONArray chats = new JSONArray();
        JSONArray records = state.getJSONArray("conversations");
        for (int i = records.length() - 1; i >= 0; i--) {
            JSONObject conversation = records.optJSONObject(i);
            if (conversation != null && contains(conversation.getJSONArray("members"), viewer)
                    && !contains(conversation.optJSONArray("hidden"), viewer))
                chats.put(publicConversation(conversation, viewer, known));
        }
        JSONObject preferences = state.getJSONObject("preferences").optJSONObject(viewer);
        boolean allowRequests = preferences == null || preferences.optBoolean("allowRequests", true);
        JSONArray people = new JSONArray();
        for (Map.Entry<String,String> peer : known.entrySet()) {
            if (!token(peer.getKey()) || peer.getKey().equals(viewer)) continue;
            people.put(new JSONObject().put("id", peer.getKey())
                    .put("name", cleanedName(peer.getValue())));
        }
        return new JSONObject().put("conversations", chats).put("players", people)
                .put("self", viewer).put("allowRequests", allowRequests);
    }

    synchronized JSONObject read(String viewer, String id, Map<String,String> known) {
        if (!token(viewer) || !known.containsKey(viewer)) return failed("Authentication required");
        JSONObject conversation = find(state, id);
        if (conversation == null || !contains(conversation.getJSONArray("members"), viewer))
            return failed("Conversation not found");
        JSONObject response = publicConversation(conversation, viewer, known);
        JSONArray output = new JSONArray();
        if (contains(conversation.getJSONArray("accepted"), viewer)) {
            JSONArray records = conversation.getJSONArray("messages");
            for (int i = 0; i < records.length(); i++) {
                JSONObject m = records.getJSONObject(i);
                if (!contains(m.optJSONArray("audience"), viewer) ||
                        blocked(state, viewer, m.optString("by"))) continue;
                output.put(new JSONObject().put("time", m.getLong("time"))
                        .put("name", m.getString("name")).put("text", m.getString("text")));
            }
        }
        return response.put("messages", output);
    }

    /** All state mutations are transactional. No success is acknowledged until an atomic disk write. */
    /** the names of the others in a conversation */
    synchronized String others(String viewer, String id, Map<String,String> known) {
        JSONObject chat = find(state, id);
        if (chat == null || !contains(chat.getJSONArray("accepted"), viewer)) return "";
        ArrayList<String> out = new ArrayList<>();
        JSONArray in = chat.getJSONArray("accepted");
        for (int i = 0; i < in.length(); i++) if (!in.getString(i).equals(viewer)) out.add(known.getOrDefault(in.getString(i), "someone"));
        return String.join(", ", out);
    }

    synchronized JSONObject mutate(String viewer, String verifiedName, JSONObject request,
                                   Map<String,String> known) {
        if (!token(viewer) || !known.containsKey(viewer))
            return failed("Join this galaxy with Not a Glitch first");
        String action = request.optString("action", "");
        JSONObject next = new JSONObject(state.toString());
        JSONArray chats = next.getJSONArray("conversations");
        long now = System.currentTimeMillis();
        JSONObject result;
        String id = request.optString("id", "");
        JSONObject conversation = find(next, id);
        switch (action) {
            case "prefs": {
                JSONObject pref = settings(next, viewer);
                if (!request.has("allowRequests") || !(request.opt("allowRequests") instanceof Boolean))
                    return failed("Invalid message privacy setting");
                pref.put("allowRequests", request.getBoolean("allowRequests"));
                result = new JSONObject().put("ok", true);
                break;
            }
            case "block":
            case "unblock": {
                String other = request.optString("member", "");
                if (!token(other) || other.equals(viewer)) return failed("Invalid account");
                JSONObject pref = settings(next, viewer);
                JSONArray blockedList = pref.getJSONArray("blocked");
                if ("block".equals(action) && !contains(blockedList, other)) {
                    if (blockedList.length() >= 256) return failed("Block list full");
                    blockedList.put(other);
                } else if ("unblock".equals(action)) pref.put("blocked", without(blockedList, other));
                result = new JSONObject().put("ok", true);
                break;
            }
            case "create": {
                JSONArray recipients = request.optJSONArray("members");
                if (recipients == null || recipients.length() < 1 ||
                        recipients.length() >= MAX_GROUP_MEMBERS) return failed("Choose 1 to 7 players");
                LinkedHashSet<String> audience = new LinkedHashSet<>();
                audience.add(viewer);
                for (int i = 0; i < recipients.length(); i++) {
                    String member = recipients.optString(i, "");
                    if (!token(member) || !known.containsKey(member) || member.equals(viewer) ||
                            blocked(next, member, viewer)) return failed("Recipient is unavailable");
                    JSONObject p = next.getJSONObject("preferences").optJSONObject(member);
                    if (p != null && !p.optBoolean("allowRequests", true))
                        return failed("Recipient is not accepting message requests");
                    audience.add(member);
                }
                if (audience.size() != recipients.length() + 1) return failed("Duplicate recipient");
                if (chats.length() >= MAX_CONVERSATIONS) return failed("Conversation limit reached");
                long last = lastCreateAt.getOrDefault(viewer, 0L);
                if (now - last < 2000L) return failed("Please slow down");
                String kind = audience.size() == 2 ? "direct" : "group";
                JSONObject existing = null;
                if ("direct".equals(kind)) for (int i = 0; i < chats.length(); i++) {
                    JSONObject other = chats.getJSONObject(i);
                    if (!"direct".equals(other.optString("type"))) continue;
                    JSONArray current = other.getJSONArray("members");
                    if (current.length() == 2 &&
                            contains(current, viewer) && contains(current, recipients.getString(0))) existing = other;
                }
                if (existing != null) {
                    existing.put("hidden", without(existing.optJSONArray("hidden"), viewer));
                    result = new JSONObject().put("ok", true).put("id", existing.getString("id"));
                    break;
                }
                String conversationId = UUID.randomUUID().toString();
                JSONObject created = new JSONObject()
                        .put("id", conversationId).put("type", kind)
                        .put("title", "group".equals(kind) ? cleanTitle(request.optString("title")) : "Direct messages")
                        .put("owner", viewer).put("members", new JSONArray(audience))
                        .put("accepted", new JSONArray().put(viewer))
                        .put("messages", new JSONArray());
                chats.put(created);
                lastCreateAt.put(viewer, now);
                result = new JSONObject().put("ok", true).put("id", conversationId);
                break;
            }
            case "accept":
            case "decline":
            case "leave": {
                if (conversation == null || !contains(conversation.getJSONArray("members"), viewer))
                    return failed("Conversation not found");
                if ("accept".equals(action)) {
                    conversation.put("hidden", without(conversation.optJSONArray("hidden"), viewer));
                    if (!contains(conversation.getJSONArray("accepted"), viewer))
                        conversation.getJSONArray("accepted").put(viewer);
                } else if ("direct".equals(conversation.optString("type"))) {
                    // Only off this person's list: the other side keeps the history.
                    JSONArray hidden = without(conversation.optJSONArray("hidden"), viewer);
                    conversation.put("hidden", hidden.put(viewer));
                } else {
                    JSONArray members = without(conversation.getJSONArray("members"), viewer);
                    conversation.put("members", members);
                    conversation.put("accepted", without(conversation.getJSONArray("accepted"), viewer));
                    if (viewer.equals(conversation.optString("owner")) && members.length() != 0)
                        conversation.put("owner", members.getString(0));
                    if (members.length() == 0) {
                        JSONArray filtered = new JSONArray();
                        for (int i = 0; i < chats.length(); i++)
                            if (!conversation.getString("id").equals(chats.getJSONObject(i).getString("id")))
                                filtered.put(chats.getJSONObject(i));
                        next.put("conversations", filtered);
                    }
                }
                result = new JSONObject().put("ok", true);
                break;
            }
            case "invite":
            case "kick": {
                if (conversation == null || !"group".equals(conversation.optString("type"))
                        || !viewer.equals(conversation.optString("owner"))
                        || !contains(conversation.getJSONArray("accepted"), viewer))
                    return failed("Only the group owner can manage members");
                String other = request.optString("member", "");
                if (!token(other) || other.equals(viewer)) return failed("Invalid member");
                JSONArray members = conversation.getJSONArray("members");
                if ("kick".equals(action)) {
                    if (!contains(members, other)) return failed("Not a member");
                    conversation.put("members", without(members, other));
                    conversation.put("accepted", without(conversation.getJSONArray("accepted"), other));
                } else {
                    if (!known.containsKey(other) || blocked(next, other, viewer) ||
                            members.length() >= MAX_GROUP_MEMBERS ||
                            contains(members, other)) return failed("Unable to invite member");
                    JSONObject pref = next.getJSONObject("preferences").optJSONObject(other);
                    if (pref != null && !pref.optBoolean("allowRequests", true))
                        return failed("Recipient does not accept requests");
                    members.put(other);
                }
                result = new JSONObject().put("ok", true);
                break;
            }
            case "send": {
                if (conversation == null || !contains(conversation.getJSONArray("accepted"), viewer))
                    return failed("Accept the conversation before sending");
                // A direct-message invite cannot deliver content until its recipient opts in.
                if ("direct".equals(conversation.getString("type")) &&
                        conversation.getJSONArray("accepted").length() != 2)
                    return failed("The recipient has not accepted this direct message");
                String text = ChatChannels.clean(request.optString("text", ""));
                if (text == null || request.optString("text").length() > ChatChannels.MAX_CHARS)
                    return failed("Invalid message");
                long last = lastSendAt.getOrDefault(viewer, 0L);
                if (now - last < 900L) return failed("Please slow down");
                JSONArray audience = new JSONArray();
                JSONArray accepted = conversation.getJSONArray("accepted");
                for (int i = 0; i < accepted.length(); i++) {
                    String recipient = accepted.getString(i);
                    if (!blocked(next, recipient, viewer)) audience.put(recipient);
                }
                for (int i = 0; i < audience.length(); i++)
                    conversation.put("hidden", without(conversation.optJSONArray("hidden"), audience.getString(i)));
                JSONArray messages = conversation.getJSONArray("messages");
                messages.put(new JSONObject().put("time", now)
                        .put("by", viewer).put("name", cleanedName(verifiedName))
                        .put("text", text).put("audience", audience));
                while (messages.length() > MAX_MESSAGES) messages.remove(0);
                lastSendAt.put(viewer, now);
                result = new JSONObject().put("ok", true);
                break;
            }
            default: return failed("Unknown action");
        }
        try {
            persist(next);
        } catch (IOException ex) {
            System.err.println("[private-chat] Failed to persist conversation update: " + ex.getMessage());
            return failed("Could not save conversation");
        }
        state = next;
        return result;
    }

    private void persist(JSONObject next) throws IOException {
        String content = next.toString();
        if (content.getBytes(StandardCharsets.UTF_8).length > MAX_BYTES)
            throw new IOException("Private conversation history is full");
        Path temporary = path.resolveSibling(path.getFileName() + ".tmp");
        if (Files.isSymbolicLink(temporary)) throw new IOException("Unsafe temporary private-chat file");
        Files.writeString(temporary, content, StandardCharsets.UTF_8,
                StandardOpenOption.CREATE, StandardOpenOption.TRUNCATE_EXISTING);
        try {
            Files.move(temporary, path, StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.ATOMIC_MOVE);
        } catch (AtomicMoveNotSupportedException noAtomicRename) {
            Files.move(temporary, path, StandardCopyOption.REPLACE_EXISTING);
        }
    }
}
