package local.lampanative;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

/** What one ratings plugin answered, by title: {"movie_1": [t, [[label, text, value], ...]], ...}; an empty answer is kept too. No android.* here (RatingsTest). */
final class RatingCache {
    private RatingCache() {}

    static final long TTL = 24 * 3600_000L; // a day, as KpRatings
    static final int MAX = 500;

    record Entry(long t, List<Film.Score> scores) {}

    // Unreadable entries and those older than ttl are dropped, then all but the max newest.
    static Map<String, Entry> parse(String json, long now, long ttl, int max) {
        Map<String, Entry> out = new HashMap<>();
        try {
            JSONObject o = new JSONObject(json);
            for (var it = o.keys(); it.hasNext();) {
                String k = it.next();
                JSONArray a = o.optJSONArray(k), list = a == null ? null : a.optJSONArray(1);
                if (list == null || now - a.optLong(0) >= ttl) continue;
                List<Film.Score> scores = new ArrayList<>();
                for (int i = 0; i < list.length(); i++) {
                    JSONArray s = list.optJSONArray(i);
                    if (s != null && s.length() == 3) scores.add(new Film.Score(s.optString(0), s.optString(1), s.optInt(2)));
                }
                out.put(k, new Entry(a.optLong(0), scores));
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
                JSONArray list = new JSONArray();
                for (Film.Score s : e.getValue().scores()) list.put(new JSONArray().put(s.label()).put(s.text()).put(s.score()));
                o.put(e.getKey(), new JSONArray().put(e.getValue().t()).put(list));
            }
        } catch (JSONException e) {
            return "{}"; // never: strings and numbers
        }
        return o.toString();
    }
}
