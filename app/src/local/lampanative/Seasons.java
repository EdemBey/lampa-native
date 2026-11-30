package local.lampanative;

import java.util.HashMap;
import java.util.Map;
import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

/**
 * Poster season badge, ported from plugin/seasons.js (compactSeason, getSeasonProgress, pruneSeasonCache): "S2 5/10"
 * while the last aired season is running, "S1 ✓" once all its episodes aired. No android.* here (SeasonsTest).
 */
final class Seasons {
    private Seasons() {}

    static final long TTL = 24L * 60 * 60 * 1000; // the plugin's cacheTime
    static final int MAX = 500; // and cacheMax

    // One series from TMDB tv/{id}: t written at, s season number, e last aired episode, c the season's episode count.
    // s == 0: the series has no badge.
    record Rec(long t, int s, int e, int c) {
        boolean complete() {
            return e >= c;
        }

        // null: no badge
        String label() {
            return s <= 0 ? null : complete() ? "S" + s + " ✓" : "S" + s + " " + e + "/" + c;
        }
    }

    // What the badge reads of tv/{id}: the last aired episode's season (specials, season 0, give none) and its count.
    static Rec compact(JSONObject d, long now) {
        JSONObject last = d.optJSONObject("last_episode_to_air");
        JSONArray seasons = d.optJSONArray("seasons");
        if (last == null || seasons == null) return new Rec(now, 0, 0, 0);
        int s = last.optInt("season_number", -1);
        for (int i = 0; i < seasons.length() && s > 0; i++) {
            JSONObject cur = seasons.optJSONObject(i);
            if (cur != null && cur.optInt("season_number", -1) == s) return new Rec(now, s, last.optInt("episode_number"),
                cur.optInt("episode_count"));
        }
        return new Rec(now, 0, 0, 0);
    }

    // {"id": [t, s, e, c], ...}: unreadable entries, those older than TTL and all but the MAX newest are dropped.
    static Map<Integer, Rec> parse(String json, long now) {
        Map<Integer, Rec> out = new HashMap<>();
        try {
            JSONObject o = new JSONObject(json);
            for (var it = o.keys(); it.hasNext();) {
                String k = it.next();
                JSONArray a = o.optJSONArray(k);
                if (a == null || a.length() != 4 || now - a.optLong(0) >= TTL) continue;
                out.put(Integer.parseInt(k), new Rec(a.optLong(0), a.optInt(1), a.optInt(2), a.optInt(3)));
            }
        } catch (JSONException | NumberFormatException e) {
            return new HashMap<>();
        }
        return prune(out);
    }

    static Map<Integer, Rec> prune(Map<Integer, Rec> all) {
        if (all.size() <= MAX) return all;
        Map<Integer, Rec> out = new HashMap<>();
        all.entrySet().stream().sorted((a, b) -> Long.compare(b.getValue().t(), a.getValue().t())).limit(MAX)
            .forEach(e -> out.put(e.getKey(), e.getValue()));
        return out;
    }

    static String json(Map<Integer, Rec> all) {
        JSONObject o = new JSONObject();
        try {
            for (var e : all.entrySet()) {
                Rec r = e.getValue();
                o.put(String.valueOf(e.getKey()), new JSONArray().put(r.t()).put(r.s()).put(r.e()).put(r.c()));
            }
        } catch (JSONException e) {
            return "{}"; // never: keys are numbers
        }
        return o.toString();
    }
}
