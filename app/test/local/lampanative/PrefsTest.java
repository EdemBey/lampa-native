package local.lampanative;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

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
            assert CollapsRows.url("kp/1", false).equals("http://api.nextembed.ws/embed/kp/1");
            assert FanSerialsRows.embed().startsWith("http://");
            assert RezkaSite.subtitles("[A]https://a/x.vtt").get(0).url().equals("http://a/x.vtt");
        });
        assert !Prefs.playable("http://h/a");
    }

    void testFanCdnLogin() {
        assert FanCdnRows.loginForm("a b", "p&q").equals("login_name=a+b&login_password=p%26q&login=submit");
        assert FanCdnRows.formError("<div class=\"berrors-inner\">\n<b class=\"berrors-title\">Error</b> Wrong password</div>").equals("Error Wrong password");
        assert FanCdnRows.formError("<p>ok</p>") == null;
        Map<String, String> v = new LinkedHashMap<>();
        FanCdnRows.keepCookies(v, List.of("PHPSESSID=abc; path=/", "dle_user_id=7; path=/", "x=deleted; path=/", "__cf=1", "t=a=b"));
        assert FanCdnRows.cookieText(v, false).equals("dle_user_id=7; __cf=1; t=a");
        assert FanCdnRows.cookieText(v, true).equals("dle_user_id=7; t=a");
        FanCdnRows.keepCookies(v, List.of("dle_user_id=deleted"));
        assert FanCdnRows.cookieText(v, true).equals("t=a");
    }
}
