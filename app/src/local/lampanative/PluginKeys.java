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

    // Where each key is in its file is KeyRules': the app's own shape or a plugin's (data), matched by the app's own code. What a shape
    // finds is only ever a key: where one is SENT never comes from it (KP_HOST).

    // online_mod.js KP get() (line 2687-2705): var kp_prox = 'https://host/'; ...: the proxy of the retry. It is read by this fixed
    // pattern and not by a shape, because a shape is data, and data must not decide which host the second key goes to.
    private static final Pattern KP_HOST = Pattern.compile("kp_prox\\s*=\\s*'(https://[A-Za-z0-9.-]+/)'");
    private static final Pattern TMDB_HEX = Pattern.compile("[0-9a-f]{32}");

    // The КП/IMDb API key rating.js carries, or null when the plugin no longer matches this shape.
    static String ratingKpKey(String pluginText) {
        return decodeFound(KeyRules.find(pluginText, KeyRules.rule(KeyRules.RATING).shape(), 0, null));
    }

    // "host key": the CORS proxy of online_mod.js's Kinopoisk retry and the second key it sends there; null when the
    // plugin no longer matches this shape. One text, as KpKeyLoader keeps one value a plugin.
    static String kpRetry(String pluginText) {
        if (pluginText == null) return null;
        String shape = KeyRules.rule(KeyRules.KP_RETRY).shape();
        Matcher host = KP_HOST.matcher(pluginText);
        long end = System.nanoTime() + 2_000_000_000L; // each try has a limit of its own, but there are up to 20
        for (int tries = 0; tries < 20 && System.nanoTime() < end && host.find(); tries++) { // the shape starts where a proxy is named, as one pattern did
            String[] found = KeyRules.find(pluginText, shape, host.end(), null);
            if (found == null) continue;
            String key = decodeFound(found); // the first place that matches decides, as it did
            return key == null ? null : host.group(1) + " " + key;
        }
        return null;
    }

    // The Kodik token online_mod.js carries, or null when the plugin no longer matches this shape.
    static String kodikToken(String pluginText) {
        return decodeFound(KeyRules.find(pluginText, KeyRules.rule(KeyRules.KODIK).shape(), 0, null));
    }

    // The TMDB key Lampa's app carries, or null when the file no longer matches this shape.
    static String tmdbKey(String appText) {
        String[] found = KeyRules.find(appText, KeyRules.rule(KeyRules.TMDB).shape(), 0, k -> TMDB_HEX.matcher(k).matches());
        return found == null ? null : found[0];
    }

    private static final Pattern KEY = Pattern.compile("[A-Za-z0-9_.-]{8,64}");

    // found: {ints, base64} of a shape's match.
    private static String decodeFound(String[] found) {
        if (found == null) return null;
        try {
            int[] input = ints(found[0]);
            String password = new String(Base64.getDecoder().decode(found[1]), java.nio.charset.StandardCharsets.UTF_8);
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
