package local.lampanative;

import java.util.ArrayList;
import java.util.Collection;
import java.util.List;
import org.json.JSONArray;
import org.json.JSONObject;

/**
 * Shikimori's score for anime, ported from plugin/shikimori.js: which titles are anime, the name search
 * (shikimori.io/api/animes), the ±1 year filter, the 7-day cache and the 700 ms gap between requests.
 * The plugin's lookup by MAL id is not ported: no card here carries one. No android.* here (ShikimoriTest).
 */
final class Shikimori {
    private Shikimori() {}

    static final String API = "https://shikimori.io/api/animes";
    static final long TTL = 7L * 24 * 3600 * 1000;
    static final long GAP = 700; // Shikimori allows 90 requests a minute
    static final int MAX = 1000; // Lampa.Storage.cache('shikimori_rating', 1000)

    // Japanese animation: TMDB original_language "ja" and genre 16.
    static boolean isAnime(String originalLanguage, Collection<Integer> genreIds) {
        return "ja".equals(originalLanguage) && genreIds.contains(16);
    }

    // A TMDB item's flag from original_language and genre_ids (list items) or genres (details); null with neither.
    static Boolean flag(JSONObject m) {
        JSONArray g = m.optJSONArray("genre_ids"), d = m.optJSONArray("genres");
        if ((g == null && d == null) || !m.has("original_language")) return null;
        List<Integer> ids = new ArrayList<>();
        for (int i = 0; g != null && i < g.length(); i++) ids.add(g.optInt(i));
        for (int i = 0; d != null && i < d.length(); i++) ids.add(d.optJSONObject(i) == null ? 0 : d.optJSONObject(i).optInt("id"));
        return isAnime(m.optString("original_language"), ids);
    }

    // Names tried in order: the original, then the shown one, no blanks or repeats.
    static List<String> names(String original, String title) {
        List<String> out = new ArrayList<>();
        for (String n : new String[] {original, title}) {
            if (n != null && !n.isEmpty() && !out.contains(n)) out.add(n);
        }
        return out;
    }

    // A series is searched among everything but films, a film among films only.
    static String searchUrl(String name, boolean tv) {
        return API + "?limit=10&kind=" + (tv ? "!movie" : "movie") + "&search=" + ScoreCache.enc(name);
    }

    // The first hit whose year is within one of the title's (a missing year on either side passes) and whose name
    // (or Russian name) holds the searched name or is held by it: its score (0 when it has none), or -1 for no hit
    // and the next name is tried.
    static double pick(JSONArray list, int year, String searched) {
        String w = KpRatings.normalize(searched);
        for (int i = 0; list != null && i < list.length(); i++) {
            JSONObject a = list.optJSONObject(i);
            if (a == null || !alike(KpRatings.normalize(a.optString("name")), w)
                && !alike(KpRatings.normalize(a.optString("russian")), w)) continue;
            int y = yearOf(a.optString("aired_on"));
            if (year == 0 || y == 0 || Math.abs(y - year) <= 1) return score(a);
        }
        return -1;
    }

    private static boolean alike(String hit, String wanted) {
        return !hit.isEmpty() && !wanted.isEmpty() && (hit.contains(wanted) || wanted.contains(hit));
    }

    static double score(JSONObject a) {
        double s = a.optDouble("score", 0); // the API gives "8.42"; optDouble reads a string too
        return Double.isNaN(s) ? 0 : s;
    }

    static int yearOf(String date) {
        try {
            return date.length() < 4 ? 0 : Integer.parseInt(date.substring(0, 4));
        } catch (NumberFormatException e) {
            return 0;
        }
    }

    // Plugin: a hit younger than TTL answers; ms to wait before the next request, GAP after the last one ended.
    static long delay(long lastEnd, long now) {
        return Math.max(0, lastEnd + GAP - now);
    }

    // A TMDB film's/series' own JSON: its original name when it is anime (ja + genre 16), else null.
    static String animeOriginal(JSONObject tmdb, boolean tv) {
        List<Integer> ids = new ArrayList<>();
        JSONArray gs = tmdb.optJSONArray("genres");
        for (int i = 0; gs != null && i < gs.length(); i++) ids.add(gs.optJSONObject(i) == null ? 0 : gs.optJSONObject(i).optInt("id"));
        return isAnime(tmdb.optString("original_language"), ids) ? tmdb.optString(tv ? "original_name" : "original_title") : null;
    }

    // The film card's scores: TMDB's and the extras, Shikimori's taking TMDB's place (plugin default mode "shiki").
    static List<Film.Score> merge(List<Film.Score> base, List<Film.Score> extra) {
        boolean shiki = false;
        for (Film.Score s : extra) shiki |= "SHIKI".equals(s.label());
        List<Film.Score> out = new ArrayList<>();
        for (Film.Score s : base) if (!(shiki && "TMDB".equals(s.label()))) out.add(s);
        out.addAll(extra);
        return out;
    }
}
