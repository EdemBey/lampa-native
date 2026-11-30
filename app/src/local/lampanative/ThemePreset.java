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
