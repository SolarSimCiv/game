package net.notaglitch.launcher;

import java.io.IOException;
import java.io.InputStream;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

/** The website's patch notes, newest first, and their Markdown as simple HTML for a JEditorPane. */
final class PatchNotes {
    static final URI PAGE = URI.create("https://solarsim.fun/patch-notes");
    private static final URI API = URI.create("https://solarsim.fun/api/patch-notes");
    private static final int MAX_BYTES = 4_000_000;

    record Note(String version, String title, String date, String markdown) {
        /** a game release, not a server-only hotfix such as 0.8.8c8.1-4 */
        boolean game() {
            return CdnUpdate.validVersion(version);
        }
    }

    private PatchNotes() {}

    static List<Note> fetch() throws IOException, InterruptedException {
        HttpClient http = HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(12)).build();
        HttpResponse<InputStream> r = http.send(HttpRequest.newBuilder(API).timeout(Duration.ofSeconds(20))
                .header("User-Agent", "SolarSimCivLauncher/" + LauncherMain.VERSION).GET().build(),
                HttpResponse.BodyHandlers.ofInputStream());
        try (InputStream in = r.body()) {
            if (r.statusCode() != 200) throw new IOException("Patch notes are unavailable (HTTP " + r.statusCode() + ")");
            byte[] bytes = in.readNBytes(MAX_BYTES + 1);
            if (bytes.length > MAX_BYTES) throw new IOException("Patch notes are too large");
            return parse(new String(bytes, StandardCharsets.UTF_8));
        }
    }

    static List<Note> parse(String json) throws IOException {
        try {
            List<Note> out = new ArrayList<>();
            JSONArray all = new JSONObject(json).getJSONArray("releases");
            for (int i = 0; i < all.length(); i++) {
                JSONObject r = all.getJSONObject(i);
                String date = r.optString("publishedAt", "");
                out.add(new Note(r.getString("version"), r.optString("title", ""),
                        date.length() >= 10 ? date.substring(0, 10) : "", r.optString("notes", "")));
            }
            return out;
        } catch (JSONException e) {
            throw new IOException("Patch notes could not be read", e);
        }
    }

    /** what to open on: the newest game release, or the newest of anything */
    static int latest(List<Note> notes) {
        for (int i = 0; i < notes.size(); i++) if (notes.get(i).game()) return i;
        return notes.isEmpty() ? -1 : 0;
    }

    // ---- Markdown: headings, lists, paragraphs, rules, code, bold, italics and links ----
    private static final Pattern HEADING = Pattern.compile("(#{1,6})\\s+(.+)"), BULLET = Pattern.compile("(\\s*)(?:[-*+]|\\d+[.)])\\s+(.+)");
    private static final Pattern RULE = Pattern.compile("\\s*(?:-{3,}|\\*{3,}|_{3,})\\s*");
    private static final Pattern CODE = Pattern.compile("`([^`]+)`"), BOLD = Pattern.compile("\\*\\*(.+?)\\*\\*");
    private static final Pattern ITALIC = Pattern.compile("(?<![*\\w])\\*([^*\\s][^*]*)\\*(?![*\\w])"), LINK = Pattern.compile("\\[([^\\]]+)]\\(([^)\\s]+)\\)");

    static String html(String markdown) {
        StringBuilder out = new StringBuilder(), para = new StringBuilder();
        boolean list = false, code = false;
        for (String line : markdown.split("\\r?\\n")) {
            if (line.strip().startsWith("```")) {
                flush(out, para);
                if (list) out.append("</ul>");
                list = false;
                out.append(code ? "</pre>" : "<pre>");
                code = !code;
                continue;
            }
            if (code) {
                out.append(escape(line)).append('\n');
                continue;
            }
            Matcher h = HEADING.matcher(line.strip()), b = BULLET.matcher(line);
            boolean rule = RULE.matcher(line).matches(), bullet = !rule && b.matches();
            // an indented line under a list item carries it on
            if (list && !bullet && !line.isBlank() && line.startsWith("  ")) {
                out.append(' ').append(inline(line.strip()));
                continue;
            }
            if (list && !bullet) {
                out.append("</ul>");
                list = false;
            }
            if (line.isBlank()) flush(out, para);
            else if (rule) {
                flush(out, para);
                out.append("<hr>");
            } else if (h.matches()) {
                flush(out, para);
                int level = Math.min(3, h.group(1).length());
                out.append("<h").append(level).append('>').append(inline(h.group(2))).append("</h").append(level).append('>');
            } else if (bullet) {
                flush(out, para);
                if (!list) out.append("<ul>");
                list = true;
                out.append("<li>").append(inline(b.group(2)));
            } else para.append(para.length() == 0 ? "" : " ").append(line.strip());
        }
        flush(out, para);
        if (list) out.append("</ul>");
        if (code) out.append("</pre>");
        return out.toString();
    }

    private static void flush(StringBuilder out, StringBuilder para) {
        if (para.length() > 0) out.append("<p>").append(inline(para.toString())).append("</p>");
        para.setLength(0);
    }

    private static String inline(String text) {
        // code first, set aside so nothing inside it is styled
        List<String> codes = new ArrayList<>();
        String s = CODE.matcher(escape(text.replace('\0', ' '))).replaceAll(m -> {
            codes.add("<code>" + m.group(1) + "</code>");
            return "\0" + (codes.size() - 1) + "\0";
        });
        s = LINK.matcher(s).replaceAll(m -> Matcher.quoteReplacement(m.group(2).startsWith("https://")
                ? "<a href=\"" + m.group(2) + "\">" + m.group(1) + "</a>" : m.group(1)));
        s = BOLD.matcher(s).replaceAll("<b>$1</b>");
        s = ITALIC.matcher(s).replaceAll("<i>$1</i>");
        for (int i = 0; i < codes.size(); i++) s = s.replace("\0" + i + "\0", codes.get(i));
        return s;
    }

    static String escape(String s) {
        return s.replace("&", "&amp;").replace("<", "&lt;").replace(">", "&gt;").replace("\"", "&quot;");
    }
}
