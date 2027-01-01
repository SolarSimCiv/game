package android.content;

public interface SharedPreferences {
    interface Editor {
        Editor putString(String key, String value);

        Editor putInt(String key, int value);

        Editor putLong(String key, long value);

        Editor putFloat(String key, float value);

        Editor putBoolean(String key, boolean value);

        Editor remove(String key);

        default Editor putStringSet(String key, java.util.Set<String> value) { throw new UnsupportedOperationException(); }
        Editor clear();

        boolean commit();

        void apply();
    }

    String getString(String key, String defValue);

    int getInt(String key, int defValue);

    long getLong(String key, long defValue);

    float getFloat(String key, float defValue);

    boolean getBoolean(String key, boolean defValue);

    boolean contains(String key);

    /** every value, as text here */
    default java.util.Map<String, ?> getAll() { return new java.util.HashMap<String, Object>(); }
    default java.util.Set<String> getStringSet(String key, java.util.Set<String> defValue) { return defValue; }
    interface OnSharedPreferenceChangeListener { void onSharedPreferenceChanged(SharedPreferences prefs, String key); }
    default void registerOnSharedPreferenceChangeListener(OnSharedPreferenceChangeListener l) { }
    default void unregisterOnSharedPreferenceChangeListener(OnSharedPreferenceChangeListener l) { }
    Editor edit();
}
