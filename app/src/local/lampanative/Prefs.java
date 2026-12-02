package local.lampanative;

import java.util.function.BiPredicate;
import java.util.function.UnaryOperator;

/**
 * The plugin's general settings (online_mod_prefer_http, online_mod_prefer_mp4) as the app keeps them; Main installs the
 * app's settings once. No android.* here: the rows parsers read it and are tested on the host.
 */
final class Prefs {
    private Prefs() {}

    static final int HTTP = 1; // fixLinkProtocol's replace_protocol: true
    static final int FULL = 2; // 'full': an http link goes back to https when HTTP is not preferred

    private static volatile BiPredicate<String, Boolean> flags = (k, d) -> d; // key, default
    private static volatile UnaryOperator<String> texts = k -> null; // null: never set

    static void install(BiPredicate<String, Boolean> flag, UnaryOperator<String> text) {
        flags = flag;
        texts = text;
    }

    // Settings → Prefer stream over HTTP. The plugin's default is "the page is not https"; the app is no page: off.
    static boolean http() {
        return flags.test("prefer_http", false);
    }

    // Settings → Prefer MP4 stream (default on, line 23467).
    static boolean mp4() {
        return flags.test("prefer_mp4", true);
    }

    static boolean flag(String key, boolean def) {
        return flags.test(key, def);
    }

    // A text setting; def when it was never set (an empty text that was set stays empty).
    static String text(String key, String def) {
        String t = texts.apply(key);
        return t == null ? def : t;
    }

    static String text(String key) {
        return text(key, "");
    }

    // Utils.fixLinkProtocol(link, prefer_http, replace_protocol) (line 2527); replace: 0 none, HTTP or FULL.
    static String fix(String link, int replace) {
        if (link == null || link.isEmpty()) return link;
        boolean http = http();
        if (link.startsWith("//")) return (http ? "http:" : "https:") + link;
        if (http && replace != 0) return link.replaceFirst("https://", "http://");
        if (!http && replace == FULL) return link.replaceFirst("http://", "https://");
        return link;
    }

    // A link the app may open: https, or http when that is what the user prefers (the app never asks for plain http otherwise).
    static boolean playable(String link) {
        return link.startsWith("https://") || http() && link.startsWith("http://");
    }
}
