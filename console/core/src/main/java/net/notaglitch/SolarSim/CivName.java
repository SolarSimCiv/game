package net.notaglitch.SolarSim;

import java.util.Locale;

/** User-editable names for civilizations without java.text.Normalizer (missing in TeaVM classlib). */
final class CivName {
    private CivName() {}

    static String safe(String raw) {
        if (raw == null) return "";
        StringBuilder clean = new StringBuilder();
        boolean priorSpace = false;
        for (int i = 0; i < raw.length(); ) {
            int ch = raw.codePointAt(i);
            i += Character.charCount(ch);
            if (ch < 0x20 || ch == 0x7F || (ch >= 0xD800 && ch <= 0xDFFF)) continue;
            if (ch == ' ' || ch == '\t' || ch == '\n' || ch == '\r') {
                if (clean.length() > 0 && !priorSpace) { clean.append(' '); priorSpace = true; }
            } else if (Character.isLetterOrDigit(ch) || ch == '-' || ch == '\'') {
                clean.appendCodePoint(ch); priorSpace = false;
            }
            if (clean.codePointCount(0, clean.length()) > 32) return "";
        }
        return clean.toString().trim();
    }

    static boolean valid(String proposed) {
        if (proposed == null || !proposed.equals(safe(proposed))) return false;
        String name = safe(proposed);
        int length = name.codePointCount(0, name.length());
        if (length < 3 || length > 32 || !Character.isLetterOrDigit(name.codePointAt(0))) return false;
        return decent(name);
    }

    /** what a world, a station or a city may be called: "" for none, null for what can't be */
    static String place(String proposed) {
        if (proposed == null) return "";
        String name = safe(proposed);
        if (!proposed.trim().equals(name)) return null;
        if (name.isEmpty()) return "";
        int length = name.codePointCount(0, name.length());
        return length >= 2 && length <= Names.LONGEST && Character.isLetterOrDigit(name.codePointAt(0)) && decent(name) ? name : null;
    }

    private static boolean decent(String name) {
        String lower = name.toLowerCase(Locale.ROOT);
        StringBuilder tokenSb = new StringBuilder();
        for (int i = 0; i < lower.length(); i++) {
            char c = lower.charAt(i);
            if (Character.isLetterOrDigit(c)) tokenSb.append(c);
        }
        String token = tokenSb.toString();
        for (String forbidden : new String[]{"fuck","shit","cunt","nigger","nigga",
                "faggot","retard","heilhitler","naziparty","whitepower",
                "rape","pedophile","porn","xxx"}) {
            if (token.contains(forbidden)) return false;
        }
        return !lower.contains("notaglitch") && !lower.contains("not a glitch") &&
                !lower.contains("admin") && !lower.contains("moderator") &&
                !lower.contains("system message");
    }
}
