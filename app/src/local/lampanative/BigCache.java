package local.lampanative;

import android.content.SharedPreferences;

/**
 * The big cached maps (Yani's finds, КП, Shikimori, season badges) each in a preferences file of its own: a change of a
 * setting no longer rewrites them, nor they it. The text an older build kept in "settings" moves over once.
 */
final class BigCache {
    private BigCache() {}

    private static SharedPreferences file(Main m, String key) {
        return m.getSharedPreferences("cache_" + key, Main.MODE_PRIVATE);
    }

    static String read(Main m, String key) {
        SharedPreferences f = file(m, key), old = m.settings();
        String v = f.getString(key, null);
        if (v != null) return v;
        v = old.getString(key, "{}");
        if (old.contains(key)) {
            f.edit().putString(key, v).apply();
            old.edit().remove(key).apply();
        }
        return v;
    }

    static void write(Main m, String key, String json) {
        file(m, key).edit().putString(key, json).apply();
    }
}
