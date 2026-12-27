package net.notaglitch.SolarSim.mods;

import java.util.ArrayList;
import java.util.List;
import net.notaglitch.SolarSim.BuildConfig;
import net.notaglitch.SolarSim.ConsoleNative;
import org.json.JSONArray;
import org.json.JSONObject;

/**
 * Non-blocking frame-polled client for {@code https://mods.solarsim.fun/v1/*}.
 * Automatically filters by the current console/iDevice platform slug.
 */
public final class ConsoleModHubClient {
    public static final String BASE_URL = "https://mods.solarsim.fun";

    public static final class RemoteMod {
        public final String slug;
        public final String name;
        public final String summary;
        public final String version;
        public final String downloadUrl;
        public final String sha256;
        public final long fileSize;
        public final boolean signed;
        public final List<String> platforms;
        /** an official add-on: only the site can say so, a mod's own file can't */
        public final boolean official;

        RemoteMod(String slug, String name, String summary, String version, String downloadUrl,
                  String sha256, long fileSize, boolean signed, List<String> platforms, boolean official) {
            this.slug = slug;
            this.name = name;
            this.summary = summary;
            this.version = version;
            this.downloadUrl = downloadUrl;
            this.sha256 = sha256;
            this.fileSize = fileSize;
            this.signed = signed;
            this.platforms = platforms;
            this.official = official;
        }
    }

    public interface SearchCallback { void done(List<RemoteMod> results, String error); }
    public interface DownloadCallback { void done(String fileName, byte[] bytes, String sha256, String error); }

    private int searchReq = -1;
    private SearchCallback searchCb;
    private int dlReq = -1;
    private RemoteMod dlMod;
    private DownloadCallback dlCb;

    public boolean isSearching() { return searchReq >= 0; }
    public boolean isDownloading() { return dlReq >= 0; }

    public void search(String platformSlug, String query, SearchCallback cb) {
        if (searchReq >= 0) { ConsoleNative.httpRelease(searchReq); searchReq = -1; }
        this.searchCb = cb;
        String url = BASE_URL + "/v1/search?platform=" + urlEnc(platformSlug) + "&limit=20"
                + "&gameVersion=" + urlEnc(BuildConfig.VERSION_NAME); // only releases that run on this version
        if (query != null && !query.trim().isEmpty()) url += "&q=" + urlEnc(query.trim());
        searchReq = ConsoleNative.httpGet(url);
        if (searchReq < 0 && cb != null) {
            this.searchCb = null;
            cb.done(new ArrayList<>(), "Network unavailable");
        }
    }

    public void download(RemoteMod mod, DownloadCallback cb) {
        if (mod == null || mod.downloadUrl == null || mod.downloadUrl.isEmpty()) {
            if (cb != null) cb.done(null, null, null, "No release available");
            return;
        }
        if (dlReq >= 0) { ConsoleNative.httpRelease(dlReq); dlReq = -1; }
        this.dlMod = mod;
        this.dlCb = cb;
        String url = mod.downloadUrl.startsWith("/") ? BASE_URL + mod.downloadUrl : mod.downloadUrl;
        if (!url.startsWith(BASE_URL + "/") || mod.sha256.length() != 64) { // only from the mod hub, and only what can be checked
            this.dlMod = null;
            this.dlCb = null;
            if (cb != null) cb.done(null, null, null, "This mod can't be downloaded here");
            return;
        }
        dlReq = ConsoleNative.httpGet(url);
        if (dlReq < 0 && cb != null) {
            this.dlCb = null;
            this.dlMod = null;
            cb.done(null, null, null, "Could not start download");
        }
    }

    public void poll() {
        if (searchReq >= 0) {
            int st = ConsoleNative.httpPollStatus(searchReq);
            if (st != 0) {
                String body = (st >= 200 && st < 300) ? ConsoleCrypto.utf8(ConsoleNative.httpPollBytes(searchReq)) : "";
                ConsoleNative.httpRelease(searchReq);
                searchReq = -1;
                SearchCallback cb = searchCb;
                searchCb = null;
                if (cb != null) {
                    if (st < 200 || st >= 300) cb.done(new ArrayList<>(), "Couldn't reach the mod list (" + st + ")");
                    else cb.done(parseHits(body), null);
                }
            }
        }
        if (dlReq >= 0) {
            int st = ConsoleNative.httpPollStatus(dlReq);
            if (st != 0) {
                byte[] bytes = (st >= 200 && st < 300) ? ConsoleNative.httpPollBytes(dlReq) : new byte[0];
                ConsoleNative.httpRelease(dlReq);
                dlReq = -1;
                RemoteMod mod = dlMod;
                DownloadCallback cb = dlCb;
                dlMod = null;
                dlCb = null;
                if (cb != null) {
                    if (st < 200 || st >= 300 || bytes.length == 0) {
                        cb.done(null, null, null, "Couldn't download it (" + st + ")");
                    } else {
                        String actualSha = ConsoleCrypto.sha256Hex(bytes);
                        if (!mod.sha256.equalsIgnoreCase(actualSha)) {
                            cb.done(null, null, null, "The download was damaged: try again");
                        } else {
                            String fname = sanitize(mod.slug + "-" + mod.version) + ".ssmod";
                            cb.done(fname, bytes, actualSha, null);
                        }
                    }
                }
            }
        }
    }

    private static List<RemoteMod> parseHits(String body) {
        List<RemoteMod> out = new ArrayList<>();
        try {
            JSONObject root = new JSONObject(body);
            JSONArray hits = root.optJSONArray("hits");
            if (hits == null) return out;
            for (int i = 0; i < hits.length(); i++) {
                JSONObject m = hits.optJSONObject(i);
                if (m == null) continue;
                JSONObject lv = m.optJSONObject("latestVersion");
                List<String> plats = new ArrayList<>();
                JSONArray pa = m.optJSONArray("platforms");
                if (pa != null) {
                    for (int j = 0; j < pa.length(); j++) plats.add(pa.optString(j, ""));
                }
                out.add(new RemoteMod(
                        m.optString("slug", ""),
                        m.optString("name", m.optString("slug", "Mod")),
                        m.optString("summary", ""),
                        lv != null ? lv.optString("version", "1.0.0") : "—",
                        lv != null ? lv.optString("downloadUrl", "") : "",
                        lv != null ? lv.optString("sha256", "") : "",
                        lv != null ? lv.optLong("fileSize", 0L) : 0L,
                        lv != null && lv.optBoolean("signed", false),
                        plats,
                        m.optBoolean("official", false)
                ));
            }
        } catch (Throwable ignored) {}
        return out;
    }

    private static String urlEnc(String s) {
        StringBuilder sb = new StringBuilder();
        byte[] b = s.getBytes(java.nio.charset.StandardCharsets.UTF_8);
        for (byte x : b) {
            int v = x & 0xFF;
            if ((v >= 'a' && v <= 'z') || (v >= 'A' && v <= 'Z') || (v >= '0' && v <= '9')
                    || v == '-' || v == '_' || v == '.' || v == '~') {
                sb.append((char) v);
            } else {
                sb.append('%');
                sb.append("0123456789ABCDEF".charAt(v >>> 4));
                sb.append("0123456789ABCDEF".charAt(v & 0x0F));
            }
        }
        return sb.toString();
    }

    private static String sanitize(String s) {
        StringBuilder sb = new StringBuilder();
        for (int i = 0; i < s.length(); i++) {
            char c = s.charAt(i);
            if ((c >= 'a' && c <= 'z') || (c >= 'A' && c <= 'Z') || (c >= '0' && c <= '9')
                    || c == '_' || c == '-' || c == '.') sb.append(c);
            else sb.append('_');
        }
        return sb.toString();
    }
}
