package local.lampanative;

class PrefsTest {
    private static void with(boolean http, Runnable body) {
        Prefs.install((k, d) -> k.equals("prefer_http") ? http : d, k -> null);
        try {
            body.run();
        } finally {
            Prefs.install((k, d) -> d, k -> null);
        }
    }

    void testDefaults() {
        assert !Prefs.http() && Prefs.mp4() && Prefs.text("x").isEmpty() && Prefs.text("x", "d").equals("d");
        assert Prefs.fix("//h/a", Prefs.HTTP).equals("https://h/a") && Prefs.fix("http://h/a", Prefs.HTTP).equals("http://h/a");
        assert Prefs.fix("http://h/a", Prefs.FULL).equals("https://h/a");
    }

    void testPreferHttp() {
        with(true, () -> {
            assert Prefs.fix("//h/a", 0).equals("http://h/a") && Prefs.fix("https://h/a", Prefs.HTTP).equals("http://h/a");
            assert Prefs.fix("https://h/a", 0).equals("https://h/a") && Prefs.playable("http://h/a");
            assert RezkaSite.subtitles("[A]https://a/x.vtt").get(0).url().equals("http://a/x.vtt");
        });
        assert !Prefs.playable("http://h/a");
    }
}
