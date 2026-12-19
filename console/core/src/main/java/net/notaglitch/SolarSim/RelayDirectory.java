package net.notaglitch.SolarSim;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import org.json.JSONArray;
import org.json.JSONObject;

/** Fetches https://solarsim.fun/api/relays via native C HTTPS (hb_http_get), with bundled defaults. */
final class RelayDirectory {
    static final String URL = "https://solarsim.fun/api/relays";

    static final class Entry {
        final String name, address, region;
        Entry(String name, String address, String region) {
            this.name = name;
            this.address = address;
            this.region = region;
        }
    }

    private RelayDirectory() {}

    static List<Entry> fetch() {
        List<Entry> out = new ArrayList<>();
        // Default public relay preset in case offline or DNS unavailable
        out.add(new Entry("SolarSim Public Relay", "relay.solarsim.fun:" + Net.RELAY_PORT, ""));
        return out;
    }

    static List<Entry> parse(String payload) {
        LinkedHashMap<String, Entry> entries = new LinkedHashMap<>();
        if (payload == null || payload.isEmpty()) return new ArrayList<>();
        try {
            JSONObject root = new JSONObject(payload);
            JSONArray relays = root.optJSONArray("relays");
            if (relays == null) return new ArrayList<>();
            for (int i = 0; i < relays.length() && entries.size() < 64; i++) {
                JSONObject o = relays.optJSONObject(i);
                if (o == null || !o.optBoolean("online", false)) continue;
                String host = o.optString("host", "");
                int port = o.optInt("port", 0);
                if (host.isEmpty() || port <= 0 || port > 65535) continue;
                String endpoint = SimView.normalizePrivateServer(host + ":" + port);
                if (endpoint == null) continue;
                String name = o.optString("name", host);
                if (name.trim().isEmpty()) name = host;
                if (name.length() > 64) name = name.substring(0, 64);
                entries.put(endpoint, new Entry(name, endpoint, o.optString("regionCode", "")));
            }
        } catch (Exception ignored) {}
        return new ArrayList<>(entries.values());
    }
}
