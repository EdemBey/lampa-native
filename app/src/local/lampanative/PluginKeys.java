package local.lampanative;

import java.util.Base64;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * The key a reference plugin carries inside its own source, decoded the way the plugin decodes it at run time
 * (rating.js, online_mod.js: both the same decodeSecret/salt pair, just a different password and byte array). Never
 * the key or the obfuscated blob itself goes into this repository: this only recognises the SHAPE of the plugin's
 * code (anchored on the surrounding tokens, not the blob's value) and runs the decode in memory. A plugin update that
 * moves the pattern makes the matching extractor return null; it never throws. No android.* here (PluginKeysTest).
 */
final class PluginKeys {
    private PluginKeys() {}

    // A key's source at run time (KpKeyLoader): what asks for it stays free of android.* for the host tests.
    interface Loader {
        String await(); // the key, off the UI thread; null: none

        void invalidate(); // the service refused it
    }

    static volatile Loader kodik; // the Kodik token's, set once at start (KpKeyLoader): without it the balancer says its token is missing

    // rating.js: headers: { 'X-API-KEY': decodeSecret([ints...], atob('...')) }
    private static final Pattern RATING_KEY = Pattern.compile(
        "'X-API-KEY'\\s*:\\s*decodeSecret\\(\\s*\\[([0-9,\\s]+)]\\s*,\\s*atob\\('([A-Za-z0-9+/=]+)'\\)\\)");

    // online_mod.js, inside the kodik() component: var token = Utils.decodeSecret([ints...], atob('...'));
    // (the same call shape names a different secret elsewhere in the file; requiring "kodik-api.com" close by is
    // what tells the two apart, not the blob's value).
    private static final Pattern KODIK_TOKEN = Pattern.compile(
        "token\\s*=\\s*Utils\\.decodeSecret\\(\\s*\\[([0-9,\\s]+)]\\s*,\\s*atob\\('([A-Za-z0-9+/=]+)'\\)\\)"
            + "[\\s\\S]{0,400}?kodik-api\\.com");

    // Lampa's own app.min.js, plain: "Получить ключ TMDB ... function key() { return '<32 hex>'; }" (TMDB v3 keys are 32 hex).
    private static final Pattern TMDB_KEY = Pattern.compile(
        "TMDB[\\s\\S]{0,80}?function key\\(\\)\\s*\\{\\s*return\\s*'([0-9a-f]{32})'");

    // online_mod.js KP get() (line 2687-2705): var kp_prox = 'https://host/'; ... request.silent(kp_prox + url, ... headers: {
    // 'X-API-KEY': Utils.decodeSecret([ints...], atob('...')) }: the proxy and the key of the retry, the first key after
    // the proxied request (the plugin's other key, for the direct request, comes before it).
    private static final Pattern KP_RETRY = Pattern.compile(
        "kp_prox\\s*=\\s*'(https://[A-Za-z0-9.-]+/)'[\\s\\S]{0,1500}?kp_prox\\s*\\+\\s*url[\\s\\S]{0,300}?"
            + "'X-API-KEY'\\s*:\\s*Utils\\.decodeSecret\\(\\s*\\[([0-9,\\s]+)]\\s*,\\s*atob\\('([A-Za-z0-9+/=]+)'\\)\\)");

    // The КП/IMDb API key rating.js carries, or null when the plugin no longer matches this shape.
    static String ratingKpKey(String pluginText) {
        return decodeMatch(RATING_KEY, pluginText, 1);
    }

    // "host key": the CORS proxy of online_mod.js's Kinopoisk retry and the second key it sends there; null when the
    // plugin no longer matches this shape. One text, as KpKeyLoader keeps one value a plugin.
    static String kpRetry(String pluginText) {
        String key = decodeMatch(KP_RETRY, pluginText, 2);
        return key == null ? null : group(KP_RETRY, pluginText, 1) + " " + key;
    }

    // The Kodik token online_mod.js carries, or null when the plugin no longer matches this shape.
    static String kodikToken(String pluginText) {
        return decodeMatch(KODIK_TOKEN, pluginText, 1);
    }

    // The TMDB key Lampa's app carries, or null when the file no longer matches this shape.
    static String tmdbKey(String appText) {
        if (appText == null) return null;
        Matcher m = TMDB_KEY.matcher(appText);
        return m.find() ? m.group(1) : null;
    }

    private static final Pattern KEY = Pattern.compile("[A-Za-z0-9_.-]{8,64}");

    private static String group(Pattern p, String text, int g) {
        Matcher m = p.matcher(text);
        return m.find() ? m.group(g) : null;
    }

    // g: the group of the ints, the password follows it.
    private static String decodeMatch(Pattern p, String text, int g) {
        if (text == null) return null;
        Matcher m = p.matcher(text);
        if (!m.find()) return null;
        try {
            int[] input = ints(m.group(g));
            String password = new String(Base64.getDecoder().decode(m.group(g + 1)), java.nio.charset.StandardCharsets.UTF_8);
            String key = decodeSecret(input, password);
            return KEY.matcher(key).matches() ? key : null; // a key goes into URLs: nothing else than a plain token
        } catch (Exception e) { // NOPMD: a garbled blob (bad base64, bad ints) is "not found", never a crash
            return null;
        }
    }

    private static int[] ints(String csv) {
        // A plain scan: split("\\s*,\\s*") backtracks quadratically on a long run of spaces.
        java.util.List<Integer> out = new java.util.ArrayList<>();
        for (int i = 0, start = 0; i <= csv.length(); i++) {
            if (i == csv.length() || csv.charAt(i) == ',') {
                out.add(Integer.parseInt(csv.substring(start, i).trim()));
                start = i + 1;
            }
        }
        return out.stream().mapToInt(Integer::intValue).toArray();
    }

    // The plugins' own salt(): a 32-bit rolling hash of the password, spread into an 11-char alphanumeric string.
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

    // The plugins' own decodeSecret(): the byte array XORed with salt("123456789" + password), repeated to length.
    private static String decodeSecret(int[] input, String password) {
        if (input.length == 0 || password == null || password.isEmpty()) return "";
        StringBuilder hash = new StringBuilder(salt("123456789" + password));
        while (hash.length() < input.length) hash.append(hash);
        StringBuilder out = new StringBuilder();
        for (int i = 0; i < input.length; i++) out.append((char) (input[i] ^ hash.charAt(i)));
        return out.toString();
    }
}
