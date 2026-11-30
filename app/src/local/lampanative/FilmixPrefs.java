package local.lampanative;

import android.content.SharedPreferences;

/** The app's private settings as Filmix's token store: Main calls Filmix.install(FilmixPrefs.of(settings())) once. */
final class FilmixPrefs {
    private FilmixPrefs() {}

    static Filmix.Store of(SharedPreferences p) {
        return new Filmix.Store() {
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
