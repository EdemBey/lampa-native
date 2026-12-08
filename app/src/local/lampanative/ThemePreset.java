package local.lampanative;

/** The three looks and what each keeps (no android: host-tested). What is stored: "full", "medium" or "light". */
final class ThemePreset {
    private ThemePreset() {}

    static final String FULL = "full", MEDIUM = "medium", LIGHT = "light";
    static final String[] ALL = {FULL, MEDIUM, LIGHT};

    // The stored value as a preset: what was kept before medium ("full", "light") stays, anything else is full.
    static String of(String stored) {
        return MEDIUM.equals(stored) ? MEDIUM : LIGHT.equals(stored) ? LIGHT : FULL;
    }

    // The preset before the user picks one: light on Android 6 to 8 (the legacy APK's boxes, the owner's call of
    // 2026-12-08: they are the weakest), full from 9.
    static String unset(int sdk) {
        return sdk < 28 ? LIGHT : FULL;
    }

    // Shadows, edges, head bar, side menu: everything but light.
    static boolean chrome(String preset) {
        return !LIGHT.equals(preset);
    }

    // Home's billboard and the backdrop behind it: full only.
    static boolean billboard(String preset) {
        return FULL.equals(preset);
    }

    static String label(String preset) {
        return MEDIUM.equals(preset) ? "Medium" : LIGHT.equals(preset) ? "Light" : "Full";
    }
}
