package local.lampanative;

import android.content.SharedPreferences;

/** The app's private settings as a SettingsStore: Main hands it to what keeps a key or a token there (TorBoxDirect). */
final class SettingsPrefs {
    private SettingsPrefs() {}

    static SettingsStore of(SharedPreferences p) {
        return new SettingsStore() {
            @Override
            public String get(String key) {
                return p.getString(key, null);
            }

            @Override
            public void put(String key, String value) {
                if (value == null) p.edit().remove(key).apply();
                else p.edit().putString(key, value).apply();
            }
        };
    }
}
