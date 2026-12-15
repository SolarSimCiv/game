package net.notaglitch.SolarSim;

import java.io.ByteArrayOutputStream;
import java.io.InputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/** Public directory is read-only: subscribing does not grant an endpoint trust. */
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

    private static final Pattern OBJECT = Pattern.compile("\\{([^{}]{0,4096})\\}");
    private RelayDirectory() {}

    static List<Entry> fetch() throws Exception {
        HttpURLConnection conn = (HttpURLConnection) new URL(URL).openConnection();
        conn.setConnectTimeout(5000);
        conn.setReadTimeout(7000);
        conn.setInstanceFollowRedirects(false);
        conn.setRequestProperty("Accept", "application/json");
        conn.setRequestProperty("Cache-Control", "no-cache");
        try {
            if (conn.getResponseCode() != 200) throw new java.io.IOException("Directory HTTP " + conn.getResponseCode());
            ByteArrayOutputStream out = new ByteArrayOutputStream();
            try (InputStream stream = conn.getInputStream()) {
                byte[] buf = new byte[4096];
                int size;
                while ((size = stream.read(buf)) != -1) {
                    out.write(buf, 0, size);
                    if (out.size() > 128 * 1024) throw new java.io.IOException("Relay directory is too large");
                }
            }
            return parse(new String(out.toByteArray(), StandardCharsets.UTF_8));
        } finally {
            conn.disconnect();
        }
    }

    static List<Entry> parse(String payload) {
        LinkedHashMap<String, Entry> entries = new LinkedHashMap<>();
        if (payload == null) return new ArrayList<>();
        // Only read the top-level "relays" array, not the "servers" collection.
        int key = payload.indexOf("\"relays\"");
        if (key < 0) return new ArrayList<>();
        int open = payload.indexOf('[', key + 8);
        int close = open < 0 ? -1 : payload.indexOf(']', open + 1);
        if (close < 0) return new ArrayList<>();
        Matcher m = OBJECT.matcher(payload.substring(open + 1, close));
        while (m.find() && entries.size() < 64) {
            String object = m.group(1);
            if (!Pattern.compile("\"online\"\\s*:\\s*true").matcher(object).find()) continue;
            String host = stringField(object, "host");
            String portText = intField(object, "port");
            if (host == null || portText == null) continue;
            String endpoint = SimView.normalizePrivateServer(host + ":" + portText);
            if (endpoint == null) continue;
            String name = stringField(object, "name");
            if (name == null || name.trim().isEmpty()) name = host;
            String region = stringField(object, "regionCode");
            if (region == null) region = "";
            entries.put(endpoint, new Entry(name.substring(0, Math.min(64, name.length())), endpoint, region));
        }
        return new ArrayList<>(entries.values());
    }

    private static String stringField(String object, String field) {
        Pattern p = Pattern.compile("\"" + field + "\"\\s*:\\s*\"([^\"\\\\]{0,255})\"");
        Matcher m = p.matcher(object);
        return m.find() ? m.group(1) : null;
    }

    private static String intField(String object, String field) {
        Matcher m = Pattern.compile("\"" + field + "\"\\s*:\\s*([0-9]{1,5})").matcher(object);
        return m.find() ? m.group(1) : null;
    }
}
