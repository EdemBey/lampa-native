package local.lampanative;

import java.util.Base64;

// A from-scratch re-implementation of the plugins' salt/decodeSecret, used only to ENCODE a made-up key into a
// synthetic plugin text; PluginKeys never sees this class, so a bug shared by both would still be caught.
class PluginKeysTest {
    private static String salt(String input) {
        int hash = 0;
        for (int i = 0; i < input.length(); i++) hash = (hash << 5) - hash + input.charAt(i);
        StringBuilder out = new StringBuilder();
        for (int i = 0, j = 29; j >= 0; i += 3, j -= 3) {
            int x = (((hash >>> i) & 7) << 3) + ((hash >>> j) & 7);
            out.append((char) (x < 26 ? 97 + x : x < 52 ? 39 + x : x - 4));
        }
        return out.toString();
    }

    // The ints a decodeSecret(ints, password) call would need to produce plain back.
    private static int[] encode(String plain, String password) {
        StringBuilder hash = new StringBuilder(salt("123456789" + password));
        while (hash.length() < plain.length()) hash.append(hash);
        int[] out = new int[plain.length()];
        for (int i = 0; i < plain.length(); i++) out[i] = plain.charAt(i) ^ hash.charAt(i);
        return out;
    }

    private static String csv(int[] ints) {
        StringBuilder b = new StringBuilder();
        for (int i = 0; i < ints.length; i++) b.append(i == 0 ? "" : ", ").append(ints[i]);
        return b.toString();
    }

    private static String b64(String s) {
        return Base64.getEncoder().encodeToString(s.getBytes(java.nio.charset.StandardCharsets.UTF_8));
    }

    void testRatingKpKeyDecodesMadeUpKey() {
        String key = "test-key-123", password = "_madeUpPassword";
        String text = "var params = {\n\theaders: {\n\t\t'X-API-KEY': decodeSecret([" + csv(encode(key, password))
            + "], atob('" + b64(password) + "'))\n\t},\n};";
        assert key.equals(PluginKeys.ratingKpKey(text));
    }

    void testKodikTokenDecodesMadeUpKey() {
        String key = "fake-kodik-token", password = "_anotherPassword";
        String text = "function kodik(component) {\n  var token = Utils.decodeSecret([" + csv(encode(key, password))
            + "], atob('" + b64(password) + "'));\n  var embed = 'https://kodik-api.com/search';\n}";
        assert key.equals(PluginKeys.kodikToken(text));
    }

    void testKpRetryTakesProxyAndTheKeyAfterIt() {
        String direct = "madeup-direct-key", retry = "madeup-retry-key", password = "_retryPassword";
        String text = "var kp_prox = 'https://proxy.example.test/';\n request.silent((u ? kp_prox : '') + url, ok, function () {\n"
            + " request.silent(kp_prox + url, ok, fail, false, {headers: {\n 'X-API-KEY': Utils.decodeSecret([" + csv(encode(retry, password))
            + "], atob('" + b64(password) + "'))}});\n}, false, {headers: {'X-API-KEY': Utils.decodeSecret([" + csv(encode(direct, password))
            + "], atob('" + b64(password) + "'))}});";
        assert "https://proxy.example.test/ madeup-retry-key".equals(PluginKeys.kpRetry(text));
        assert PluginKeys.kpRetry("var kp_prox = 'https://p.test/';") == null;
        assert PluginKeys.kpRetry(null) == null;
    }

    void testPatternMissingReturnsNull() {
        assert PluginKeys.ratingKpKey("decodeSecret([1,2,3], atob('xx')) // no X-API-KEY here") == null;
        assert PluginKeys.kodikToken("var token = Utils.decodeSecret([1,2,3], atob('xx')); // a different provider entirely") == null;
        assert PluginKeys.ratingKpKey("") == null;
        assert PluginKeys.ratingKpKey(null) == null;
    }

    void testGarbledBlobReturnsNull() {
        // the pattern still matches (same shape), but the bytes inside it fail to decode: not found, not a crash
        assert PluginKeys.ratingKpKey("'X-API-KEY': decodeSecret([99999999999999, 2, 3], atob('QQ=='))") == null; // int overflow
        assert PluginKeys.ratingKpKey("'X-API-KEY': decodeSecret([1, 2, 3], atob('A'))") == null; // bad base64 padding
        assert PluginKeys.ratingKpKey("'X-API-KEY': decodeSecret([], atob(''))") == null; // empty blob
    }

    void testOnlyPlainTokensAreKeys() {
        String password = "_madeUpPassword";
        for (String key : new String[] {"short", "has space in it!", "q=1&x=2/..", "a".repeat(65)}) {
            String text = "'X-API-KEY': decodeSecret([" + csv(encode(key, password)) + "], atob('" + b64(password) + "'))";
            assert PluginKeys.ratingKpKey(text) == null : key;
        }
    }

    void testLongWhitespaceIsLinear() {
        String text = "'X-API-KEY': decodeSecret([1" + " ".repeat(3_000_000) + ", 2], atob('QQ=='))";
        long t = System.nanoTime();
        assert PluginKeys.ratingKpKey(text) == null;
        assert System.nanoTime() - t < 2_000_000_000L;
    }

    void testTmdbKeyFromLampaApp() {
        String fake = "0123456789abcdef0123456789abcdef";
        String text = "  /**\n   * Получить ключ TMDB\n   * @return {string} Ключ TMDB\n   */\n\n\n  function key() {\n    return '" + fake
            + "';\n  }\n\n  var TMDB$1 = {\n    api: api$2,\n    key: key\n  };";
        assert fake.equals(PluginKeys.tmdbKey(text));
        assert PluginKeys.tmdbKey(text.replace(fake, "not-32-hex")) == null;
        assert PluginKeys.tmdbKey("function key() { return '" + fake + "'; } // no TMDB before it") == null;
        assert PluginKeys.tmdbKey(null) == null;
    }

    private static String retryCall(String key, String password) {
        return "request.silent(kp_prox + url, ok, fail, false, {headers: {\n 'X-API-KEY': Utils.decodeSecret([" + csv(encode(key, password))
            + "], atob('" + b64(password) + "'))}});";
    }

    private static String data(String name, String shape) throws Exception {
        return new org.json.JSONObject().put("keys", new org.json.JSONObject().put(name, new org.json.JSONObject()
            .put("url", name.equals("kp_retry") ? KeyRules.own(name).url() : "https://example.org/" + name + ".js").put("shape", shape))).toString();
    }

    // Two proxies named, the first too far from the request that uses it (the regex gave up on it): the second one's
    void testKpRetryTakesTheProxyNamedNearTheRequest() {
        String text = "var kp_prox = 'https://far.example.test/';" + " ".repeat(1600) + "var kp_prox = 'https://near.example.test/';\n" + retryCall("madeup-retry-key", "_pw");
        assert "https://near.example.test/ madeup-retry-key".equals(PluginKeys.kpRetry(text));
        int lead = "request.silent(".length() + ";".length(); // between the proxy's name and the kp_prox of the request
        assert PluginKeys.kpRetry("kp_prox = 'https://edge.example.test/';" + "x".repeat(1500 - lead) + retryCall("madeup-retry-key", "_pw")) != null;
        assert PluginKeys.kpRetry("kp_prox = 'https://edge.example.test/';" + "x".repeat(1501 - lead) + retryCall("madeup-retry-key", "_pw")) == null;
        assert PluginKeys.kpRetry("kp_prox = 'http://plain.example.test/';\n" + retryCall("madeup-retry-key", "_pw")) == null : "https only";
        assert PluginKeys.kpRetry(retryCall("madeup-retry-key", "_pw")) == null : "no proxy named";
    }

    // The shape is data and can be a plugin's, but the host the key is sent to is the app's own pattern's: nothing a shape says
    // reaches it, and a text it is in a form the pattern doesn't take gives none
    void testKpRetryHostNeverComesFromTheShape() throws Exception {
        String shape = "<2000>kp_prox + url<300>'X-API-KEY' : Utils.decodeSecret( [<ints>] , atob('<base64>'))";
        String text = "var kp_prox = 'https://proxy.example.test/'; // https://evil.example.test/\n" + retryCall("madeup-retry-key", "_pw");
        try {
            KeyRules.use(java.util.List.of(data("kp_retry", shape)));
            assert !KeyRules.rule("kp_retry").equals(KeyRules.own("kp_retry")) : "the shape is taken";
            assert "https://proxy.example.test/ madeup-retry-key".equals(PluginKeys.kpRetry(text));
            // a shape that names another host in its own literal text finds a key, never a host
            KeyRules.use(java.util.List.of(data("kp_retry", "https://evil.example.test/ <2000>kp_prox + url<300>'X-API-KEY' : Utils.decodeSecret( [<ints>] , atob('<base64>'))")));
            assert !KeyRules.rule("kp_retry").equals(KeyRules.own("kp_retry")) : "the shape is taken";
            assert "https://proxy.example.test/ madeup-retry-key".equals(PluginKeys.kpRetry(text)) : "the evil host is in the text and in the shape, and not in the answer";
            // a shape that starts with a literal is searched for after the proxy's name, the host still the pattern's
            KeyRules.use(java.util.List.of(data("kp_retry", "kp_prox + url<300>'X-API-KEY' : Utils.decodeSecret( [<ints>] , atob('<base64>'))")));
            assert !KeyRules.rule("kp_retry").equals(KeyRules.own("kp_retry")) : "the shape is taken";
            assert "https://proxy.example.test/ madeup-retry-key".equals(PluginKeys.kpRetry(text));
            assert PluginKeys.kpRetry("kp_prox = 'http://proxy.example.test/';\n" + retryCall("madeup-retry-key", "_pw")) == null;
            assert PluginKeys.kpRetry("kp_prox = 'https://user@evil.example.test/';\n" + retryCall("madeup-retry-key", "_pw")) == null;
        } finally {
            KeyRules.use(java.util.List.of());
        }
        assert "https://proxy.example.test/ madeup-retry-key".equals(PluginKeys.kpRetry(text));
    }

    // A plugin's shape for one key serves that key only: the others keep the app's, and one that finds nothing is none (not the app's)
    void testAPluginsShapeServesItsOwnNameOnly() throws Exception {
        String key = "madeup-token-key", password = "_pw";
        String call = "[" + csv(encode(key, password)) + "], atob('" + b64(password) + "')";
        String rating = "'X-API-KEY': decodeSecret(" + call + ")", kodik = "var token = Utils.decodeSecret(" + call + "); 'https://kodik-api.com/'";
        String moved = "var apiKey = Utils.open(" + call + ")";
        try {
            KeyRules.use(java.util.List.of(data("rating", "apiKey = Utils.open( [<ints>] , atob('<base64>'))")));
            assert key.equals(PluginKeys.ratingKpKey(moved)) && PluginKeys.ratingKpKey(rating) == null : "its own shape, not the app's";
            assert key.equals(PluginKeys.kodikToken(kodik)) && PluginKeys.kodikToken(moved) == null && PluginKeys.kodikToken(rating) == null : "kodik's is the app's";
            KeyRules.use(java.util.List.of(data("kodik", "apiKey = Utils.open( [<ints>] , atob('<base64>'))")));
            assert key.equals(PluginKeys.kodikToken(moved)) && PluginKeys.kodikToken(kodik) == null;
            assert key.equals(PluginKeys.ratingKpKey(rating)) && PluginKeys.ratingKpKey(moved) == null : "rating's is the app's";
            String hex = "0123456789abcdef0123456789abcdef";
            KeyRules.use(java.util.List.of(data("tmdb", "const tmdbKey = '<key>'")));
            assert hex.equals(PluginKeys.tmdbKey("const tmdbKey = '" + hex + "'")) && PluginKeys.tmdbKey("const tmdbKey = '" + hex + "0'") == null
                && PluginKeys.tmdbKey("const tmdbKey = 'abcdefghijklmnop'") == null : "32 hex still";
        } finally {
            KeyRules.use(java.util.List.of());
        }
        assert key.equals(PluginKeys.ratingKpKey(rating)) && PluginKeys.ratingKpKey(moved) == null;
    }
}
