package local.lampanative;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.HashMap;
import java.util.Map;
import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

/**
 * Belarusian titles: TMDB has few, and gives the original ("Entourage", an anime in Japanese) for the rest. Those are
 * named in Russian (the owner's call, 2026-12-24; Lampa leaves the original): the same address is asked in Russian, once
 * an answer and only when it has such a title. No android.* here (RuTitlesTest).
 */
final class RuTitles {
    private RuTitles() {}

    interface Read {
        byte[] get(String url) throws IOException;
    }

    // The Russian address of a Belarusian TMDB one; null for any other address.
    static String address(String url) {
        return url.startsWith(Workerless.API) && url.matches(".*[?&]language=be(&.*)?")
            ? url.replaceFirst("([?&])language=be(?=&|$)", "$1language=ru") : null;
    }

    // The answer with its untranslated titles in Russian; as it came when it has none or the Russian one doesn't come.
    static byte[] fill(String url, byte[] body, Read read) {
        String ru = address(url);
        if (ru == null) return body;
        try {
            JSONObject o = new JSONObject(new String(body, StandardCharsets.UTF_8));
            Map<String, JSONObject> lacking = new HashMap<>();
            walk(o, (key, m) -> {
                String lang = m.optString("original_language");
                if (!lang.equals("be") && !lang.equals("ru") && untranslated(m)) lacking.put(key, m);
            });
            if (lacking.isEmpty()) return body;
            Map<String, String> names = new HashMap<>();
            walk(new JSONObject(new String(read.get(ru), StandardCharsets.UTF_8)), (key, m) -> {
                String t = m.optString(field(m)).trim();
                if (!t.isEmpty()) names.put(key, t);
            });
            walk(o, (key, m) -> { // every copy of a title: a person's credits repeat them
                if (lacking.containsKey(key) && untranslated(m) && names.containsKey(key)) put(m, names.get(key));
            });
            return o.toString().getBytes(StandardCharsets.UTF_8);
        } catch (IOException | JSONException e) {
            return body;
        }
    }

    private interface Each {
        void title(String key, JSONObject m);
    }

    private static String field(JSONObject m) {
        return m.has("original_name") ? "name" : "title";
    }

    private static boolean untranslated(JSONObject m) {
        return m.optString(field(m)).equals(m.optString("original_" + field(m)));
    }

    private static void put(JSONObject m, String title) {
        try {
            m.put(field(m), title);
        } catch (JSONException e) {
            throw new IllegalStateException(e); // only a null key or a number that isn't one
        }
    }

    // Every film and series in the answer, wherever it stands (results, parts, recommendations, credits, the title itself).
    private static void walk(Object at, Each each) {
        if (at instanceof JSONArray a) {
            for (int i = 0; i < a.length(); i++) walk(a.opt(i), each);
        } else if (at instanceof JSONObject o) {
            // a cast member has an original_name too, but no original_language
            if (o.has("id") && o.has("original_language") && (o.has("original_name") || o.has("original_title"))) {
                each.title(field(o) + o.optInt("id"), o);
            }
            for (java.util.Iterator<String> k = o.keys(); k.hasNext();) {
                Object v = o.opt(k.next());
                if (v instanceof JSONObject || v instanceof JSONArray) walk(v, each);
            }
        }
    }
}
