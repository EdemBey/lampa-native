package local.lampanative;

import java.io.IOException;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.Consumer;
import org.json.JSONArray;
import org.json.JSONObject;

/**
 * The titles the plugin searches and matches by (online_mod.js find(): select_title = the Russian title Lampa shows;
 * orig_titles = alternative_titles + original_title + original_name). The app's Film holds TMDB's English title and one
 * original, so one TMDB read in ru-RU (alternative_titles appended) gives what the plugin has. Off the UI thread only.
 * Any failure gives today's pair (the film's own name and original), never an exception. No android.* here: ExtraScores
 * hands in the fetch and the log.
 */
final class SearchTitles {
    private SearchTitles() {}

    // language/animation/seasons: what the plugin's card carries for animeSkip.isAnime/entry (original_language, genre 16,
    // seasons' episode_count by season number > 0); "" / false / empty when the TMDB read did not happen.
    record Titles(String shown, List<String> originals, String language, boolean animation, Map<Integer, Integer> seasons) {
        Titles(String shown, List<String> originals) {
            this(shown, originals, "", false, Map.of());
        }

        // animeSkip.isAnime without the balancer's ids: animation from Japan, China or Korea.
        boolean anime() {
            return animation && List.of("ja", "zh", "ko").contains(language);
        }
    }

    interface Fetch {
        String get(String url) throws IOException;
    }

    static volatile Fetch fetch; // set by ExtraScores at start
    static volatile Consumer<String> sink; // Log.i(Main.TAG, line), set by ExtraScores at start

    private static final Map<String, Titles> CACHE = new ConcurrentHashMap<>(); // per card, for the run

    // A source's pick line for the device log (no keys, no URLs): what was searched and what was taken.
    static void log(String line) {
        Consumer<String> s = sink;
        if (s != null) s.accept(line);
    }

    // type: "movie" or "tv" (the card's own); anything else (e.g. a YummyAnime OVA) skips TMDB.
    static Titles of(String type, int id, String name, String original) {
        Titles own = new Titles(name, original == null || original.isEmpty() ? List.of() : List.of(original));
        if (!"tv".equals(type) && !"movie".equals(type)) return own;
        String k = type + "_" + id;
        Titles hit = CACHE.get(k);
        if (hit != null) return hit;
        Fetch f = fetch;
        if (f == null) return own;
        try {
            String key = Workerless.key();
            if (key.isEmpty()) return own;
            Titles t = parse(f.get(Workerless.API + type + "/" + id + "?language=ru-RU&append_to_response=alternative_titles&api_key=" + key), own);
            CACHE.put(k, t);
            return t;
        } catch (Exception e) {
            return own;
        }
    }

    // The answer: shown = title (movie) or name (series); originals = the alternative titles ("results" for a series as
    // the plugin reads, "titles" for a movie), then original_title, then original_name, de-duplicated. A missing part
    // keeps the fallback's.
    static Titles parse(String body, Titles own) throws org.json.JSONException {
        JSONObject o = new JSONObject(body);
        List<String> originals = new ArrayList<>();
        JSONObject alt = o.optJSONObject("alternative_titles");
        for (String list : new String[] {"results", "titles"}) {
            JSONArray a = alt == null ? null : alt.optJSONArray(list);
            for (int i = 0; a != null && i < a.length(); i++) add(originals, a.optJSONObject(i) == null ? null : a.optJSONObject(i).opt("title"));
        }
        add(originals, o.opt("original_title"));
        add(originals, o.opt("original_name"));
        String shown = o.opt("title") instanceof String t && !t.isEmpty() ? t : o.opt("name") instanceof String n ? n : "";
        boolean animation = false;
        JSONArray genres = o.optJSONArray("genres");
        for (int i = 0; genres != null && i < genres.length(); i++) animation |= genres.optJSONObject(i) != null && genres.optJSONObject(i).optInt("id") == 16;
        Map<Integer, Integer> seasons = new java.util.HashMap<>();
        JSONArray ss = o.optJSONArray("seasons");
        for (int i = 0; ss != null && i < ss.length(); i++) {
            JSONObject s = ss.optJSONObject(i);
            if (s != null && s.optInt("season_number") > 0) seasons.put(s.optInt("season_number"), s.optInt("episode_count"));
        }
        return new Titles(shown.isEmpty() ? own.shown() : shown, originals.isEmpty() ? own.originals() : originals,
            o.optString("original_language", ""), animation, seasons);
    }

    private static void add(List<String> out, Object t) {
        if (t instanceof String s && !s.isEmpty() && !out.contains(s)) out.add(s);
    }
}
