package net.notaglitch.SolarSim.mods;

import net.notaglitch.solarsim.api.client.ModTexts;
import net.notaglitch.solarsim.api.json.ModJson;

import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.function.Function;

/** A mod's words, read once from its assets/lang files: the best language it has for each of them. */
final class ModTextsImpl implements ModTexts {
    private final String language;
    private final Map<String, String> words = new LinkedHashMap<>();

    /** read: an asset's text by its path */
    ModTextsImpl(Locale locale, Function<String, Optional<String>> read) {
        String lang = locale.getLanguage().toLowerCase(Locale.ROOT), country = locale.getCountry().toLowerCase(Locale.ROOT);
        if (lang.equals("iw")) lang = "he"; // the names Java and Android used to have for these
        if (lang.equals("in")) lang = "id";
        if (lang.equals("ji")) lang = "yi";
        if (lang.isEmpty()) lang = "en";
        language = country.isEmpty() ? lang : lang + "_" + country;
        Set<String> order = new LinkedHashSet<>(java.util.List.of("en", "en_us", lang, language)); // a later one wins
        if (lang.equals("en")) order = new LinkedHashSet<>(java.util.List.of("en", "en_us", language));
        for (String name : order) read.apply("lang/" + name + ".json").ifPresent(text -> {
            try {
                ModJson.parseObject(text).forEach((k, v) -> { if (v instanceof String s) words.put(k, s); });
            } catch (RuntimeException e) {
                System.err.println("[Mods] lang/" + name + ".json: " + e.getMessage());
            }
        });
    }

    @Override public String language() { return language; }
    @Override public boolean has(String key) { return words.containsKey(key); }

    @Override public String get(String key, Object... arguments) {
        String text = words.getOrDefault(key, String.valueOf(key));
        if (arguments == null || arguments.length == 0) return text;
        StringBuilder out = new StringBuilder();
        for (int i = 0; i < text.length(); i++) { // in one pass, so an argument with {1} in it stays as it is
            int end = text.charAt(i) == '{' ? text.indexOf('}', i) : -1;
            if (end > i + 1 && end <= i + 3 && text.substring(i + 1, end).chars().allMatch(c -> c >= '0' && c <= '9')) {
                int n = Integer.parseInt(text.substring(i + 1, end));
                if (n < arguments.length) {
                    out.append(arguments[n]);
                    i = end;
                    continue;
                }
            }
            out.append(text.charAt(i));
        }
        return out.toString();
    }
}
