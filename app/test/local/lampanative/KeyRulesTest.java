package local.lampanative;

import java.util.List;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import org.json.JSONObject;

// Made-up blobs only: what is compared is the text the shape takes out, never a real key.
class KeyRulesTest {
    // The regexes the shapes took the place of (PluginKeys had them): the shapes must find what they found.
    private static final Pattern RATING = Pattern.compile(
        "'X-API-KEY'\\s*:\\s*decodeSecret\\(\\s*\\[([0-9,\\s]+)]\\s*,\\s*atob\\('([A-Za-z0-9+/=]+)'\\)\\)");
    private static final Pattern KODIK = Pattern.compile(
        "token\\s*=\\s*Utils\\.decodeSecret\\(\\s*\\[([0-9,\\s]+)]\\s*,\\s*atob\\('([A-Za-z0-9+/=]+)'\\)\\)[\\s\\S]{0,400}?kodik-api\\.com");
    private static final Pattern TMDB = Pattern.compile("TMDB[\\s\\S]{0,80}?function key\\(\\)\\s*\\{\\s*return\\s*'([0-9a-f]{32})'");

    private static final String HEX = "0123456789abcdef0123456789abcdef";

    private static String[] old(Pattern p, String text) {
        Matcher m = p.matcher(text);
        if (!m.find()) return null;
        return m.groupCount() == 1 ? new String[] {m.group(1)} : new String[] {m.group(1), m.group(2)};
    }

    private static String[] now(String name, String text) {
        return KeyRules.find(text, KeyRules.rule(name).shape(), 0, name.equals(KeyRules.TMDB) ? k -> k.matches("[0-9a-f]{32}") : null);
    }

    private static void same(Pattern p, String name, String text) {
        String[] a = old(p, text), b = now(name, text);
        assert java.util.Arrays.equals(a, b) : name + ": " + java.util.Arrays.toString(a) + " / " + java.util.Arrays.toString(b) + " for " + text.length() + " chars";
    }

    private static String rating(String ints, String b64) {
        return "headers: { 'X-API-KEY': decodeSecret([" + ints + "], atob('" + b64 + "')) }";
    }

    private static String kodik(String ints, String b64) {
        return "var token = Utils.decodeSecret([" + ints + "], atob('" + b64 + "'));";
    }

    private static String tmdb(String hex) {
        return "* Получить ключ TMDB\n */\n\n function key() {\n    return '" + hex + "';\n  }";
    }

    void testTheShapesFindWhatTheRegexesFound() {
        same(RATING, KeyRules.RATING, rating("1, 2, 3", "QQ=="));
        same(RATING, KeyRules.RATING, "'X-API-KEY'\n\t:\n decodeSecret(\n [ 1 ,\n 2 ,3 ]\n ,\n atob('QUJD')\n)\n)");
        same(RATING, KeyRules.RATING, "'X-API-KEY':decodeSecret([1],atob('QQ=='))");
        same(RATING, KeyRules.RATING, "'X-API-KEY': decodeSecret([1, 2], atob('')) ");
        same(RATING, KeyRules.RATING, "'X-API-KEY': decodeSecret([1, 2], atob('QQ==') ");
        same(RATING, KeyRules.RATING, "'X-API-KEY': decodeSecret([1, a], atob('QQ=='))");
        same(RATING, KeyRules.RATING, "");
        // the neighbour with another secret comes first, and the right one after it
        same(RATING, KeyRules.RATING, "'X-API-KEY': other([9, 9], atob('Wg==')) " + rating("4, 5", "Qg=="));
        same(RATING, KeyRules.RATING, "'X-API-KEY': decodeSecret([9, 9], atob('Wg=!')) " + rating("4, 5", "Qg=="));
        // two candidates: the first
        same(RATING, KeyRules.RATING, rating("1, 2", "QQ==") + "\n" + rating("3, 4", "Qg=="));
        assert "1, 2".equals(now(KeyRules.RATING, rating("1, 2", "QQ==") + rating("3, 4", "Qg=="))[0]);
        same(KODIK, KeyRules.KODIK, kodik("1, 2, 3", "QQ==") + " /* https://kodik-api.com/search */");
        same(KODIK, KeyRules.KODIK, "function kodik() {\n token  =\n Utils.decodeSecret( [1,\n2] , atob('QQ=='))\n ; var embed = 'https://kodik-api.com/search';}");
        same(KODIK, KeyRules.KODIK, kodik("1, 2", "QQ==") + " no such host");
        // another provider's call before it, with no kodik-api.com near it, then the kodik one
        same(KODIK, KeyRules.KODIK, kodik("7, 7", "Wg==") + "x".repeat(900) + kodik("1, 2", "QQ==") + " kodik-api.com");
        same(KODIK, KeyRules.KODIK, kodik("7, 7", "Wg==") + " kodik-api.com " + kodik("1, 2", "QQ==") + " kodik-api.com");
        same(TMDB, KeyRules.TMDB, tmdb(HEX));
        same(TMDB, KeyRules.TMDB, tmdb(HEX.substring(1)));
        same(TMDB, KeyRules.TMDB, tmdb(HEX + "0"));
        same(TMDB, KeyRules.TMDB, tmdb(HEX.toUpperCase()));
        same(TMDB, KeyRules.TMDB, "function key() { return '" + HEX + "'; } // no TMDB before it");
        // a 33-character one first (no match for the regex's {32}') and a good one after it
        same(TMDB, KeyRules.TMDB, tmdb(HEX + "0") + " " + tmdb(HEX));
        same(TMDB, KeyRules.TMDB, "TMDB function key() { return 'not-hex-not-hex-not-hex-not-hex-xx'; } " + tmdb(HEX));
        assert HEX.equals(now(KeyRules.TMDB, tmdb(HEX + "0") + " " + tmdb(HEX))[0]);
    }

    // The gap is "up to 80" (TMDB), "up to 400" (Kodik): the limit itself is in, one more is out; as the regex's {0,n}
    void testTheGapsLimitsAreTheRegexes() {
        for (int n : new int[] {0, 1, 79, 80, 81, 200}) {
            same(TMDB, KeyRules.TMDB, "TMDB" + "x".repeat(n) + "function key() { return '" + HEX + "'");
            same(TMDB, KeyRules.TMDB, "TMDB" + " ".repeat(n) + "\n" + "function key() { return '" + HEX + "'");
        }
        assert now(KeyRules.TMDB, "TMDB" + "x".repeat(80) + "function key() { return '" + HEX + "'") != null;
        assert now(KeyRules.TMDB, "TMDB" + "x".repeat(81) + "function key() { return '" + HEX + "'") == null;
        for (int n : new int[] {0, 399, 400, 401, 1000}) {
            String call = "token = Utils.decodeSecret([1, 2], atob('QQ=='))";
            same(KODIK, KeyRules.KODIK, call + "y".repeat(n) + "kodik-api.com");
        }
        assert now(KeyRules.KODIK, "token = Utils.decodeSecret([1, 2], atob('QQ=='))" + "y".repeat(400) + "kodik-api.com") != null;
        assert now(KeyRules.KODIK, "token = Utils.decodeSecret([1, 2], atob('QQ=='))" + "y".repeat(401) + "kodik-api.com") == null;
        // the gap is counted from after the call, not from the next "token"
        same(KODIK, KeyRules.KODIK, "token = Utils.decodeSecret([1, 2], atob('QQ=='))" + "y".repeat(300) + "token" + "y".repeat(150) + "kodik-api.com");
    }

    void testAKeyThatIsLongerOrShorterThanTheRegexAllowsIsNone() {
        String shape = "key=<key>;";
        assert KeyRules.find("key=abcdefgh;", shape, 0, null)[0].equals("abcdefgh");
        assert KeyRules.find("key=abcdefg;", shape, 0, null) == null;
        assert KeyRules.find("key=" + "a".repeat(64) + ";", shape, 0, null)[0].length() == 64;
        assert KeyRules.find("key=" + "a".repeat(65) + ";", shape, 0, null) == null;
        assert KeyRules.find("key=ab cdefghijk;", shape, 0, null) == null;
    }

    // Where the search starts: a shape that begins with a gap is tried only there
    void testAShapeThatStartsWithAGapIsTriedWhereTheCallerSays() {
        String shape = "<10>mark <key>;";
        assert KeyRules.find("aaa mark abcdefgh;", shape, 3, null)[0].equals("abcdefgh") : "the mark is 1 away";
        String text = "xxxx" + "y".repeat(20) + "mark abcdefgh;";
        assert KeyRules.find(text, shape, 4, null) == null : "20 away";
        assert KeyRules.find(text, shape, 14, null)[0].equals("abcdefgh");
        assert KeyRules.find(text, shape, 5000, null) == null && KeyRules.find(text, shape, -5, null) == null;
    }

    void testShapesThatCantBeUsedAreRefused() {
        String ok = "abcd [<ints>] , atob('<base64>')";
        assert KeyRules.fits("rating", ok) && KeyRules.fits("tmdb", "TMDB<80>return '<key>'");
        String[] bad = {null, "", " ", "x".repeat(401),
            "abc [<ints>] , '<base64>'", // the first literal is short
            " abcd [<ints>] , '<base64>'", "<10><20>abcd [<ints>] , '<base64>'", "abcd [<ints>] , '<base64>'<10>", "abcd<10> [<ints>] , '<base64>'<5>",
            "abcd [<ints>]", "abcd '<base64>'", "abcd '<base64>' [<ints>]", "abcd [<ints><base64>]",
            "abcd [<ints>] [<ints>] '<base64>'", "abcd [<ints>] '<base64>' '<base64>'", "abcd '<key>' [<ints>] '<base64>'",
            "abcd <key>'<key>'", "abcd '<key>' '<key>'", "abcd '<key>' '<base64>'", "abcd no capture",
            "abcd <0>[<ints>] , '<base64>'", "abcd<3001>[<ints>] , '<base64>'", "abcd<99999999999>[<ints>] , '<base64>'", "abcd<-5>[<ints>] , '<base64>'",
            "abcd<>[<ints>] , '<base64>'", "abcd<foo>[<ints>] , '<base64>'", "abcd<INTS>[<ints>] , '<base64>'", "abcd [<ints] , '<base64>'",
            "abcd [ <ints>] , '<base64>'", "abcd [<ints>1] , '<base64>'", "abcd [<ints>,] , '<base64>'", "abcd [<ints> ] , '<base64>'",
            "abcd [<ints>] , '<base64>=' ", "abcd [<ints>] , '<base64>+'", "abcd '<key>-'", "abcd '<key>x'", "abcd <key> ", "abcd '<key>9'",
            "abcd\t[<ints>] , '<base64>'", "abcd\n[<ints>] , '<base64>'", "abcd [<ints>] , '<base64>'é", "abcd [<ints>] , '<base64>'\u0000"};
        for (String s : bad) assert !KeyRules.fits("rating", s) && !KeyRules.fits("tmdb", s) : s;
        assert !KeyRules.fits("rating", "TMDB<80>return '<key>'") : "the secrets' shape for a plain key's name";
        assert !KeyRules.fits("tmdb", ok) && !KeyRules.fits("kodik", "TMDB<80>return '<key>'");
        assert KeyRules.find("abcd [1] , '2'", bad[4], 0, null) == null;
    }

    // A text or a shape made to be slow: it ends within the budget, with no answer
    void testHostileShapesAndTextsEndQuickly() {
        String blob = "a".repeat(2000) + "b";
        String[] hostile = {
            "aaaa<3000>aaaa<3000>aaaa<3000>aaaa<3000>aaaa<3000>zzzz[<ints>] , atob('<base64>')",
            "aaaa<3000>a<3000>a<3000>a<3000>a<3000>a<3000>a<3000>a<3000>a<3000>a<3000>a<3000>zzzz [<ints>] , atob('<base64>')",
            "a a a a a a a a a a a a a a a a a a a a a a a a a a a a a a a a zzzz [<ints>] , atob('<base64>')"};
        String four = "aaaa".repeat(1_000_000); // 4 MB
        String spaces = ("aaaa" + " ".repeat(40)).repeat(90_000); // near 4 MB, whitespace between
        for (String shape : hostile) {
            for (String text : new String[] {four, spaces, blob.repeat(2000)}) {
                long t = System.nanoTime();
                assert KeyRules.find(text, shape, 0, null) == null : shape;
                assert System.nanoTime() - t < 3_000_000_000L : "slow: " + (System.nanoTime() - t) / 1_000_000 + " ms for " + shape;
            }
        }
        // many starts, each reading a long run of what a capture takes: bounded too
        long t = System.nanoTime();
        assert KeyRules.find(("aaaa[" + "1,".repeat(40_000)).repeat(50), "aaaa[<ints>]zz", 0, null) == null;
        assert System.nanoTime() - t < 3_000_000_000L;
        // a long run that is no key
        t = System.nanoTime();
        assert KeyRules.find("'X-API-KEY' : decodeSecret( [1" + " ".repeat(3_000_000) + ", 2] , atob('QQ=='))", KeyRules.own("rating").shape(), 0, null) == null;
        assert System.nanoTime() - t < 3_000_000_000L;
        // and the app's own shapes on a text that is nearly right again and again
        String near = "TMDB" + "x".repeat(70) + "function key() { return 'zzzz' ";
        t = System.nanoTime();
        assert KeyRules.find(near.repeat(40_000), KeyRules.own("tmdb").shape(), 0, null) == null;
        assert System.nanoTime() - t < 3_000_000_000L;
    }

    private static String data(String name, String url, String shape) throws Exception {
        return new JSONObject().put("keys", new JSONObject().put(name, new JSONObject().put("url", url).put("shape", shape))).toString();
    }

    // The app's own rules written as a plugin's data come out the same
    void testTheAppsOwnRulesAsData() throws Exception {
        JSONObject keys = new JSONObject();
        for (String n : List.of("rating", "kodik", "kp_retry", "tmdb")) {
            keys.put(n, new JSONObject().put("url", KeyRules.own(n).url()).put("shape", KeyRules.own(n).shape()));
        }
        Map<String, KeyRules.Rule> parsed = KeyRules.parse(new JSONObject().put("keys", keys).toString());
        assert parsed != null && parsed.size() == 4;
        for (String n : parsed.keySet()) assert parsed.get(n).equals(KeyRules.own(n)) : n;
        assert KeyRules.parse("{\"keys\": {}}").equals(KeyRules.parse(new JSONObject().put("keys", keys).toString())) : "a name that is left out is the app's";
        assert KeyRules.own("kodik").url().startsWith("https://edembey.github.io/") && KeyRules.own("rating").url().startsWith("https://nb557.github.io/");
    }

    void testDataThatCantBeUsedIsRefused() throws Exception {
        String shape = KeyRules.own("rating").shape(), url = "https://example.org/rating.js";
        assert KeyRules.parse(data("rating", url, shape)) != null;
        String[] bad = {null, "", "junk", "[]", "{}", "{\"keys\": []}", "{\"keys\": 1}", "{\"keys\": {\"rating\": 5}}", "{\"keys\": {\"rating\": null}}", "{\"keys\": {\"rating\": []}}",
            "{\"keys\": {\"rating\": {}}}", "{\"keys\": {\"rating\": {\"url\": \"" + url + "\"}}}", "{\"keys\": {\"rating\": {\"shape\": \"" + shape.replace("'", "\\u0027") + "\"}}}",
            "{\"keys\": {\"rating\": {\"url\": 5, \"shape\": \"x\"}}}", "{\"keys\": {\"rating\": {\"url\": null, \"shape\": null}}}"};
        for (String b : bad) assert KeyRules.parse(b) == null : b;
        for (String u : new String[] {"http://example.org/a.js", "ftp://example.org/a.js", "//example.org/a.js", "example.org/a.js", "https://user@example.org/a.js", "https://user:pw@example.org/a.js",
            "https://example.org:8443/a.js", "https://example.org:443/a.js", "https://127.0.0.1/a.js", "https://10.0.0.1/a.js", "https://1.2.3.4/a.js", "https://[::1]/a.js", "https://localhost/a.js",
            "https://intranet/a.js", "https://example.org/a.js?x=1", "https://example.org/a.js#top", "https://example.org/../a.js", "https://example.org/a/../../b.js", "https://example.org/%2e%2e/a.js",
            "https://exa%6dple.org/a.js", "https://example.org/a b.js", "https://example.org/a\\b.js", "https://-example.org/a.js", "https://example-.org/a.js", "https://example..org/a.js",
            "https://.example.org/a.js", "https://example.org./a.js", "https://example.org\n/a.js", "https://example.org/a.js\n", "https://exämple.org/a.js", "", "https://", "https:///a.js",
            "https://example.org@evil.test/a.js", "https://example.org/" + "a".repeat(200)}) {
            assert KeyRules.parse(data("rating", u, shape)) == null : u;
        }
        for (String u : new String[] {"https://example.org", "https://example.org/", "https://a.b.example.org/x/y_z-1.2/rating.js", "https://EXAMPLE.org/A.js", "https://raw.githubusercontent.com/o/r/main/a.min.js"}) {
            assert KeyRules.parse(data("rating", u, shape)) != null : u;
        }
        for (String s : new String[] {"", "abc [<ints>] , '<base64>'", "abcd '<key>'", "TMDB<80>return '<key>'", "abcd <key"}) assert KeyRules.parse(data("rating", url, s)) == null : s;
        assert KeyRules.parse(data("tmdb", url, shape)) == null : "a secret's shape for the TMDB's name";
        assert KeyRules.parse(data("kp_retry", url, KeyRules.own("kp_retry").shape())) == null : "another file would name another proxy for the key";
        assert KeyRules.parse(data("kp_retry", KeyRules.own("kp_retry").url(), "<900>kp_prox + url<300>key: [<ints>] , '<base64>'")) != null;
        // one of the names that is bad refuses the whole of it, though the others are good
        JSONObject two = new JSONObject(data("kodik", url, KeyRules.own("kodik").shape())).getJSONObject("keys").put("rating", new JSONObject().put("url", "http://example.org/").put("shape", shape));
        assert KeyRules.parse(new JSONObject().put("keys", two).toString()) == null;
        // a name the app doesn't know is let go, whatever is in it
        JSONObject extra = new JSONObject(data("rating", url, shape)).getJSONObject("keys").put("future", 5).put("other", new JSONObject().put("url", "http://x"));
        Map<String, KeyRules.Rule> r = KeyRules.parse(new JSONObject().put("keys", extra).toString());
        assert r != null && r.size() == 4 && r.get("rating").url().equals(url);
    }

    // A plugin's data takes the place of the app's for its names only; with it gone or unreadable the app's own are back
    void testAPluginsDataReplacesAndTheBuiltInsReturn() throws Exception {
        String own = KeyRules.own("rating").shape();
        try {
            KeyRules.use(List.of("junk", data("rating", "https://example.org/r.js", "newkey = <key>;")));
            assert KeyRules.rule("rating").equals(KeyRules.own("rating")) : "a key's shape is not a secret's: the data is refused";
        } finally {
            KeyRules.use(List.of());
        }
        try {
            KeyRules.use(List.of("junk", "{\"keys\": {\"rating\": 5}}", data("rating", "https://example.org/r.js", "'Api-Key' : decodeSecret( [<ints>] , atob('<base64>'))"),
                data("rating", "https://other.example.org/r.js", own)));
            assert KeyRules.rule("rating").url().equals("https://example.org/r.js") : "the first that can be used";
            assert KeyRules.rule("kodik").equals(KeyRules.own("kodik")) && KeyRules.rule("tmdb").equals(KeyRules.own("tmdb")) && KeyRules.rule("kp_retry").equals(KeyRules.own("kp_retry"));
            assert KeyRules.hash(KeyRules.rule("rating")) != KeyRules.hash(KeyRules.own("rating")) && KeyRules.hash(KeyRules.rule("kodik")) == KeyRules.hash(KeyRules.own("kodik"));
        } finally {
            KeyRules.use(List.of());
        }
        for (String n : List.of("rating", "kodik", "kp_retry", "tmdb")) assert KeyRules.rule(n).equals(KeyRules.own(n)) : n;
        try {
            KeyRules.use(List.of(data("rating", "https://example.org/r.js", own)));
            KeyRules.use(List.of("not a plugin's data"));
            assert KeyRules.rule("rating").equals(KeyRules.own("rating")) : "none that can be used: the app's own";
        } finally {
            KeyRules.use(List.of());
        }
    }

    void testTheTmdbKeysFileHasCopies() throws Exception {
        List<String> urls = KeyRules.urls("tmdb");
        assert urls.size() == 3 && urls.get(0).equals(KeyRules.own("tmdb").url()) : urls;
        assert urls.stream().map(u -> java.net.URI.create(u).getHost()).distinct().count() == 3 : "each on a host of its own";
        for (String n : List.of("rating", "kodik", "kp_retry")) assert KeyRules.urls(n).equals(List.of(KeyRules.own(n).url())) : n;
        try {
            KeyRules.use(List.of(data("tmdb", "https://example.org/app.js", KeyRules.own("tmdb").shape())));
            assert KeyRules.urls("tmdb").equals(List.of("https://example.org/app.js")) : "a plugin's address is asked alone";
            String more = data("tmdb", "https://example.org/app.js", KeyRules.own("tmdb").shape()).replace("\"url\"", "\"copies\":[\"https://example.net/a.js\"],\"url\"");
            KeyRules.use(List.of(more));
            assert KeyRules.urls("tmdb").equals(List.of("https://example.org/app.js", "https://example.net/a.js")) : "with the copies it names";
            assert KeyRules.parse(more.replace("https://example.net", "http://example.net")) == null;
        } finally {
            KeyRules.use(List.of());
        }
    }
}
