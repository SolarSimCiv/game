package org.json;

import java.util.ArrayList;

/** Reflection-free pure-Java JSONArray for TeaVM C builds. */
public class JSONArray {
    final ArrayList<Object> items = new ArrayList<>();

    public JSONArray() {}
    public JSONArray(String source) throws JSONException {
        if (source == null) throw new JSONException("Null JSON");
        JSONObject.Parser p = new JSONObject.Parser(source);
        Object v = p.parseValue();
        if (!(v instanceof JSONArray)) throw new JSONException("Not a JSON array");
        items.addAll(((JSONArray) v).items);
    }

    public int length() { return items.size(); }
    public boolean isNull(int i) { return i < 0 || i >= items.size() || items.get(i) == null; }

    public JSONArray put(Object value) { items.add(value); return this; }
    public JSONArray put(int value) { items.add(Integer.valueOf(value)); return this; }
    public JSONArray put(long value) { items.add(Long.valueOf(value)); return this; }
    public JSONArray put(double value) { items.add(Double.valueOf(value)); return this; }
    public JSONArray put(boolean value) { items.add(Boolean.valueOf(value)); return this; }

    public Object opt(int i) { return (i < 0 || i >= items.size()) ? null : items.get(i); }
    public JSONObject optJSONObject(int i) {
        Object v = opt(i);
        return v instanceof JSONObject ? (JSONObject) v : null;
    }
    public JSONArray optJSONArray(int i) {
        Object v = opt(i);
        return v instanceof JSONArray ? (JSONArray) v : null;
    }
    public String getString(int i) throws JSONException {
        Object v = opt(i);
        if (!(v instanceof String)) throw new JSONException("Missing string: " + i);
        return (String) v;
    }
    public String optString(int i) { return optString(i, ""); }
    public String optString(int i, String def) {
        Object v = opt(i);
        return v == null ? def : String.valueOf(v);
    }

    @Override public String toString() {
        StringBuilder sb = new StringBuilder();
        writeTo(sb);
        return sb.toString();
    }

    void writeTo(StringBuilder sb) {
        sb.append('[');
        for (int i = 0; i < items.size(); i++) {
            if (i > 0) sb.append(',');
            JSONObject.writeValue(sb, items.get(i));
        }
        sb.append(']');
    }
}
