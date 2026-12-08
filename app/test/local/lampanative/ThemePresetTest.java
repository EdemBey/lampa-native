package local.lampanative;

class ThemePresetTest {
    void testStoredValuesKeepTheirPreset() {
        assert ThemePreset.of("full").equals(ThemePreset.FULL);
        assert ThemePreset.of("light").equals(ThemePreset.LIGHT);
        assert ThemePreset.of(null).equals(ThemePreset.FULL); // never set
        assert ThemePreset.of("junk").equals(ThemePreset.FULL);
    }

    void testThreeValuesRoundTrip() {
        for (String p : ThemePreset.ALL) assert ThemePreset.of(p).equals(p) : p;
    }

    void testMediumIsFullWithoutTheBillboard() {
        assert ThemePreset.chrome(ThemePreset.MEDIUM) && !ThemePreset.billboard(ThemePreset.MEDIUM);
        assert ThemePreset.chrome(ThemePreset.FULL) && ThemePreset.billboard(ThemePreset.FULL);
        assert !ThemePreset.chrome(ThemePreset.LIGHT) && !ThemePreset.billboard(ThemePreset.LIGHT);
    }

    void testLightUnsetOnTheLegacyApksAndroids() {
        assert ThemePreset.unset(23).equals(ThemePreset.LIGHT) && ThemePreset.unset(27).equals(ThemePreset.LIGHT);
        assert ThemePreset.unset(28).equals(ThemePreset.FULL) && ThemePreset.unset(34).equals(ThemePreset.FULL);
    }

    void testLabels() {
        assert ThemePreset.label("medium").equals("Medium") && ThemePreset.label("full").equals("Full")
            && ThemePreset.label("light").equals("Light");
    }
}
