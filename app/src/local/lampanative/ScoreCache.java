package local.lampanative;

import java.util.HashMap;
import java.util.Map;
import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

/**
 * The stored answers of the extra-score sources (Shikimori, KpRatings): {"key": [t, a, b(, kpId)], ...}, as the plugins keep
 * theirs in Lampa.Storage. t is when it was written, a and b what the source gives (Shikimori: score and 1 if found
 * by id; KP: КП and IMDb). No android.* here (ScoreCacheTest).
 */
final class ScoreCache {
    private ScoreCache() {}

    // kp: the Kinopoisk film id the КП/IMDb answer was found by (0: none known, and every entry written before it existed).
    record Entry(long t, double a, double b, int kp) {
        Entry(long t, double a, double b) {
            this(t, a, b, 0);
        }
    }

    // JS encodeURIComponent: a space is %20, not +.
    static String enc(String s) {
        return Url.enc(s).replace("+", "%20").replace("%21", "!").replace("%27", "'")
            .replace("%28", "(").replace("%29", ")").replace("%7E", "~");
    }

    // Unreadable entries and those older than ttl are dropped, then all but the max newest.
    static Map<String, Entry> parse(String json, long now, long ttl, int max) {
        Map<String, Entry> out = new HashMap<>();
        try {
            JSONObject o = new JSONObject(json);
            for (var it = o.keys(); it.hasNext();) {
                String k = it.next();
                JSONArray a = o.optJSONArray(k);
                if (a == null || a.length() < 3 || a.length() > 4 || now - a.optLong(0) >= ttl) continue;
                out.put(k, new Entry(a.optLong(0), a.optDouble(1), a.optDouble(2), a.optInt(3)));
            }
        } catch (JSONException e) {
            return new HashMap<>();
        }
        if (out.size() <= max) return out;
        Map<String, Entry> kept = new HashMap<>();
        out.entrySet().stream().sorted((x, y) -> Long.compare(y.getValue().t(), x.getValue().t())).limit(max)
            .forEach(e -> kept.put(e.getKey(), e.getValue()));
        return kept;
    }

    static String json(Map<String, Entry> all) {
        JSONObject o = new JSONObject();
        try {
            for (var e : all.entrySet()) {
                Entry r = e.getValue();
                JSONArray row = new JSONArray().put(r.t()).put(r.a()).put(r.b());
                o.put(e.getKey(), r.kp() > 0 ? row.put(r.kp()) : row); // a three-item row stays what it was
            }
        } catch (JSONException e) {
            return "{}"; // never: finite numbers
        }
        return o.toString();
    }

    // "8.4" for a score above 0, "" otherwise: the slot stays hidden.
    static String text(double v) {
        return v > 0 ? String.format(java.util.Locale.ROOT, "%.1f", v) : "";
    }
}
