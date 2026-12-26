package local.lampanative;

/** The app's private settings as a small store of texts (a key, a token): no android.* here, so the host tests can have one. */
interface SettingsStore {
    String get(String key); // null: none

    void put(String key, String value); // null: forget it
}
