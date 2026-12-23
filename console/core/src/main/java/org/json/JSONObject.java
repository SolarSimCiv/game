package org.json;

import java.util.LinkedHashMap;
import java.util.Map;

/** Reflection-free pure-Java JSONObject supporting SolarSimCiv & Benchmark JSON payloads in TeaVM C. */
public class JSONObject {
    final LinkedHashMap<String, Object> map = new LinkedHashMap<>();

    public JSONObject() {}
    public JSONObject(String source) throws JSONException {
        if (source == null) throw new JSONException("Null JSON");
        Parser p = new Parser(source);
        Object v = p.parseValue();
        if (!(v instanceof JSONObject)) throw new JSONException("Not a JSON object");
        map.putAll(((JSONObject) v).map);
    }

    public boolean has(String key) { return key != null && map.containsKey(key); }
    public boolean isNull(String key) { return !has(key) || map.get(key) == null; }
    public int length() { return map.size(); }

    public JSONObject put(String key, Object value) throws JSONException {
        if (key == null) throw new JSONException("Null key");
        if (value == null) map.remove(key);
        else map.put(key, value);
        return this;
    }
    public JSONObject put(String key, int value) throws JSONException { return put(key, Integer.valueOf(value)); }
    public JSONObject put(String key, long value) throws JSONException { return put(key, Long.valueOf(value)); }
    public JSONObject put(String key, double value) throws JSONException {
        if (!Double.isFinite(value)) throw new JSONException("Non-finite double");
        return put(key, Double.valueOf(value));
    }
    public JSONObject put(String key, boolean value) throws JSONException { return put(key, Boolean.valueOf(value)); }

    public Object opt(String key) { return key == null ? null : map.get(key); }

    public String getString(String key) throws JSONException {
        Object v = opt(key);
        if (!(v instanceof String)) throw new JSONException("Missing string: " + key);
        return (String) v;
    }
    public String optString(String key) { return optString(key, ""); }
    public String optString(String key, String def) {
        Object v = opt(key);
        return v == null ? def : String.valueOf(v);
    }

    public boolean optBoolean(String key) { return optBoolean(key, false); }
    public boolean optBoolean(String key, boolean def) {
        Object v = opt(key);
        if (v instanceof Boolean) return ((Boolean) v).booleanValue();
        if (v instanceof String) return "true".equalsIgnoreCase((String) v);
        return def;
    }

    public int optInt(String key) { return optInt(key, 0); }
    public int optInt(String key, int def) {
        Object v = opt(key);
        if (v instanceof Number) return ((Number) v).intValue();
        if (v instanceof String) try { return Integer.parseInt((String) v); } catch (NumberFormatException ignored) {}
        return def;
    }

    public double optDouble(String key) { return optDouble(key, Double.NaN); }
    public double optDouble(String key, double def) {
        Object v = opt(key);
        if (v instanceof Number) return ((Number) v).doubleValue();
        if (v instanceof String) try { return Double.parseDouble((String) v); } catch (NumberFormatException ignored) {}
        return def;
    }

    public java.util.Iterator<String> keys() { return map.keySet().iterator(); }

    public long optLong(String key) { return optLong(key, 0L); }
    public long optLong(String key, long def) {
        Object v = opt(key);
        if (v instanceof Number) return ((Number) v).longValue();
        if (v instanceof String) try { return Long.parseLong((String) v); } catch (NumberFormatException ignored) {}
        return def;
    }

    public JSONObject optJSONObject(String key) {
        Object v = opt(key);
        return v instanceof JSONObject ? (JSONObject) v : null;
    }
    public JSONArray optJSONArray(String key) {
        Object v = opt(key);
        return v instanceof JSONArray ? (JSONArray) v : null;
    }

    @Override public String toString() {
        StringBuilder sb = new StringBuilder();
        writeTo(sb);
        return sb.toString();
    }

    void writeTo(StringBuilder sb) {
        sb.append('{');
        boolean first = true;
        for (Map.Entry<String, Object> e : map.entrySet()) {
            if (!first) sb.append(',');
            first = false;
            writeString(sb, e.getKey());
            sb.append(':');
            writeValue(sb, e.getValue());
        }
        sb.append('}');
    }

    static void writeValue(StringBuilder sb, Object v) {
        if (v == null) sb.append("null");
        else if (v instanceof String) writeString(sb, (String) v);
        else if (v instanceof Number || v instanceof Boolean) sb.append(v.toString());
        else if (v instanceof JSONObject) ((JSONObject) v).writeTo(sb);
        else if (v instanceof JSONArray) ((JSONArray) v).writeTo(sb);
        else writeString(sb, String.valueOf(v));
    }

    static void writeString(StringBuilder sb, String s) {
        sb.append('"');
        for (int i = 0; i < s.length(); i++) {
            char c = s.charAt(i);
            switch (c) {
                case '"': sb.append("\\\""); break;
                case '\\': sb.append("\\\\"); break;
                case '\b': sb.append("\\b"); break;
                case '\f': sb.append("\\f"); break;
                case '\n': sb.append("\\n"); break;
                case '\r': sb.append("\\r"); break;
                case '\t': sb.append("\\t"); break;
                default:
                    if (c < 0x20) {
                        String hex = Integer.toHexString(c);
                        sb.append("\\u0000".substring(0, 6 - hex.length())).append(hex);
                    } else sb.append(c);
            }
        }
        sb.append('"');
    }

    static final class Parser {
        private final String s;
        private int i, depth;
        Parser(String s) { this.s = s; if (s.startsWith("\uFEFF")) i = 1; } // some editors save a byte order mark first

        private void ws() {
            while (i < s.length()) {
                char c = s.charAt(i);
                if (c == ' ' || c == '\n' || c == '\r' || c == '\t') i++;
                else break;
            }
        }

        Object parseValue() throws JSONException {
            ws();
            if (i >= s.length()) throw new JSONException("Unexpected end of JSON");
            char c = s.charAt(i);
            if (c == '{' || c == '[') {
                if (++depth > 64) throw new JSONException("Nested too deeply"); // a console's stack is small
                Object v = c == '{' ? parseObject() : parseArray();
                depth--;
                return v;
            }
            if (c == '"') return parseString();
            if (c == 't' && s.startsWith("true", i)) { i += 4; return Boolean.TRUE; }
            if (c == 'f' && s.startsWith("false", i)) { i += 5; return Boolean.FALSE; }
            if (c == 'n' && s.startsWith("null", i)) { i += 4; return null; }
            if (c == '-' || (c >= '0' && c <= '9')) return parseNumber();
            throw new JSONException("Unexpected char at " + i + ": " + c);
        }

        private JSONObject parseObject() throws JSONException {
            i++; // '{'
            JSONObject obj = new JSONObject();
            ws();
            if (i < s.length() && s.charAt(i) == '}') { i++; return obj; }
            while (true) {
                ws();
                if (i >= s.length() || s.charAt(i) != '"') throw new JSONException("Expected key at " + i);
                String key = parseString();
                ws();
                if (i >= s.length() || s.charAt(i) != ':') throw new JSONException("Expected ':' at " + i);
                i++;
                obj.map.put(key, parseValue());
                ws();
                if (i >= s.length()) throw new JSONException("Unterminated object");
                char sep = s.charAt(i++);
                if (sep == '}') return obj;
                if (sep != ',') throw new JSONException("Expected ',' or '}' at " + (i - 1));
            }
        }

        private JSONArray parseArray() throws JSONException {
            i++; // '['
            JSONArray arr = new JSONArray();
            ws();
            if (i < s.length() && s.charAt(i) == ']') { i++; return arr; }
            while (true) {
                arr.items.add(parseValue());
                ws();
                if (i >= s.length()) throw new JSONException("Unterminated array");
                char sep = s.charAt(i++);
                if (sep == ']') return arr;
                if (sep != ',') throw new JSONException("Expected ',' or ']' at " + (i - 1));
            }
        }

        private String parseString() throws JSONException {
            i++; // '"'
            StringBuilder sb = new StringBuilder();
            while (i < s.length()) {
                char c = s.charAt(i++);
                if (c == '"') return sb.toString();
                if (c == '\\') {
                    if (i >= s.length()) throw new JSONException("Unterminated escape");
                    char e = s.charAt(i++);
                    switch (e) {
                        case '"': sb.append('"'); break;
                        case '\\': sb.append('\\'); break;
                        case '/': sb.append('/'); break;
                        case 'b': sb.append('\b'); break;
                        case 'f': sb.append('\f'); break;
                        case 'n': sb.append('\n'); break;
                        case 'r': sb.append('\r'); break;
                        case 't': sb.append('\t'); break;
                        case 'u':
                            if (i + 4 > s.length()) throw new JSONException("Bad \\u escape");
                            try {
                                sb.append((char) Integer.parseInt(s.substring(i, i + 4), 16));
                            } catch (NumberFormatException bad) {
                                throw new JSONException("Bad \\u escape");
                            }
                            i += 4;
                            break;
                        default: sb.append(e);
                    }
                } else sb.append(c);
            }
            throw new JSONException("Unterminated string");
        }

        private Number parseNumber() throws JSONException {
            int start = i;
            boolean isFloat = false;
            if (s.charAt(i) == '-') i++;
            while (i < s.length() && s.charAt(i) >= '0' && s.charAt(i) <= '9') i++;
            if (i < s.length() && s.charAt(i) == '.') {
                isFloat = true; i++;
                while (i < s.length() && s.charAt(i) >= '0' && s.charAt(i) <= '9') i++;
            }
            if (i < s.length() && (s.charAt(i) == 'e' || s.charAt(i) == 'E')) {
                isFloat = true; i++;
                if (i < s.length() && (s.charAt(i) == '+' || s.charAt(i) == '-')) i++;
                while (i < s.length() && s.charAt(i) >= '0' && s.charAt(i) <= '9') i++;
            }
            String num = s.substring(start, i);
            try {
                if (isFloat) return Double.valueOf(num);
                long v = Long.parseLong(num);
                return (v >= Integer.MIN_VALUE && v <= Integer.MAX_VALUE) ? Integer.valueOf((int) v) : Long.valueOf(v);
            } catch (NumberFormatException e) {
                throw new JSONException("Bad number: " + num);
            }
        }
    }
}
