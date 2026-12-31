package local.lampanative;

import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

/**
 * Settings → Interface → Popular in a country (the owner's ask, 2026-12-31): the rows of Home and of the sections by what one country
 * watches, not the world (TMDB's one popularity fills TV shows with Asian ones nobody translated). For Russia a row by popularity is
 * Kinopoisk's (KpPopular); for another country JustWatch's list (Popular), its titles as TMDB has them, kept by the row's own request; films in cinemas are TMDB's for the
 * country; what JustWatch can't be asked for is TMDB's list of what can be watched there. Anime (CUB's) and «Русское» stay as they
 * are. No android.* here (CountryRowsTest).
 */
final class CountryRows {
    private CountryRows() {}

    static final String KEY = "popular_country", DEFAULT = "RU"; // "": worldwide

    // TMDB's genres → JustWatch's, which are fewer: the row's own genre is looked for in TMDB's answer (keeps). None: talk shows, news, soaps, TV films.
    private static final Map<String, String> GENRES = new HashMap<>();

    static {
        for (String g : ("28 act,12 act,10759 act,16 ani,35 cmy,80 crm,99 doc,18 drm,10751 fml,10762 fml,14 fnt,36 hst,27 hrr,10402 msc,"
            + "9648 trl,53 trl,10749 rma,878 scf,10765 scf,10764 rly,10752 war,10768 war,37 wsn").split(",")) GENRES.put(g.split(" ")[0], g.split(" ")[1]);
    }

    // What a request may have to be asked of JustWatch; any other parameter: TMDB's list
    private static final Set<String> KNOWN = Set.of("sort_by", "with_genres", "without_genres", "without_keywords", "without_original_language",
        "vote_average.gte", "vote_average.lte", "year", "first_air_date_year", "primary_release_year", "primary_release_date.gte",
        "primary_release_date.lte", "first_air_date.gte", "first_air_date.lte", "air_date.gte", "air_date.lte");

    private static final int MIN_VOTES = 5; // JustWatch puts films of its own channel, which nobody has seen, at the top

    static String now() {
        return Prefs.text(KEY, DEFAULT);
    }

    private static Map<String, String> params(String query) {
        Map<String, String> out = new HashMap<>();
        for (String p : query.split("&")) {
            int eq = p.indexOf('=');
            if (eq > 0) out.put(p.substring(0, eq), p.substring(eq + 1).replace("%7C", "|").replace("%2C", ","));
        }
        return out;
    }

    // The row as TMDB alone has it for the country
    static Categories.Cat regional(Categories.Cat c, String country) {
        if (country.isEmpty() || c.cub() || c.query().contains("with_original_language=")) return c;
        String more;
        if (c.path().startsWith("movie/") || c.query().contains("with_release_type=")) more = "&region=" + country;
        else if (c.path().startsWith("discover/")) more = "&watch_region=" + country + "&with_watch_monetization_types=flatrate%7Cfree%7Cads%7Crent%7Cbuy";
        else return c;
        return new Categories.Cat(c.title(), c.path(), c.query() + more, c.tv(), c.mixed(), false);
    }

    /** A row asked of JustWatch: p is its TMDB request. */
    record Ask(String country, boolean tv, Map<String, String> p) {
        boolean airing() {
            return p.containsKey("air_date.gte");
        }

        // More than a page where TMDB's details will drop some
        int size() {
            return airing() ? 60 : 30;
        }

        private String first(String... names) {
            for (String n : names) if (p.containsKey(n)) return p.get(n);
            return "";
        }

        private int year(String side) {
            String y = first("year", "first_air_date_year", "primary_release_year", "primary_release_date." + side, "first_air_date." + side);
            return y.isEmpty() ? 0 : Integer.parseInt(y.substring(0, 4));
        }

        String body(int page) throws JSONException {
            Set<String> with = new LinkedHashSet<>(), without = new LinkedHashSet<>();
            for (String g : first("with_genres").split("[|,]")) if (GENRES.containsKey(g)) with.add(GENRES.get(g));
            for (String g : first("without_genres").split("[|,]")) if (g.equals("16") || g.equals("10764")) without.add(GENRES.get(g)); // the same there
            return Popular.body(country, tv, page, size(), year("gte"), year("lte"), with, without);
        }

        // Whether the row's own request would have this title, by TMDB's details of it with its keywords
        boolean keeps(JSONObject m, java.time.LocalDate today) {
            if (m.optInt("vote_count") < MIN_VOTES) return false;
            Set<String> genres = ids(m.optJSONArray("genres")), words = new HashSet<>();
            JSONObject k = m.optJSONObject("keywords");
            if (k != null) words = ids(k.optJSONArray(tv ? "results" : "keywords"));
            if (m.optBoolean("adult") || any(TmdbGuard.WITHOUT.substring(TmdbGuard.WITHOUT.indexOf('=') + 1), words)) return false;
            if (p.containsKey("with_genres") && !any(p.get("with_genres"), genres)) return false;
            if (any(first("without_genres"), genres) || any(first("without_keywords"), words)) return false;
            if (m.optString("original_language").equals(first("without_original_language"))) return false;
            double v = m.optDouble("vote_average", 0);
            if (v < number("vote_average.gte", 0) || v > number("vote_average.lte", 10)) return false;
            return !airing() || airs(m, today);
        }

        private double number(String name, double none) {
            return p.containsKey(name) ? Double.parseDouble(p.get(name)) : none;
        }
    }

    static boolean airs(JSONObject m, java.time.LocalDate today) {
        return near(m.optJSONObject("last_episode_to_air"), today) || near(m.optJSONObject("next_episode_to_air"), today);
    }

    // "This week": an episode out in the past week or in the next one
    private static boolean near(JSONObject episode, java.time.LocalDate today) {
        String d = episode == null ? "" : episode.optString("air_date");
        return d.matches("\\d{4}-\\d{2}-\\d{2}") && Math.abs(java.time.LocalDate.parse(d).toEpochDay() - today.toEpochDay()) <= 7;
    }

    private static Set<String> ids(JSONArray a) {
        Set<String> out = new HashSet<>();
        for (int i = 0; a != null && i < a.length(); i++) if (a.optJSONObject(i) != null) out.add(a.optJSONObject(i).optString("id"));
        return out;
    }

    private static boolean any(String list, Set<String> has) {
        for (String x : list.split("[|,]")) if (has.contains(x)) return true;
        return false;
    }

    // null: not a list by popularity, or JustWatch doesn't have what it asks
    static Ask ask(Categories.Cat c, String country) {
        if (country.isEmpty() || country.equals(KpPopular.COUNTRY) || c.cub() || c.mixed()) return null;
        if (c.path().equals("movie/popular") || c.path().equals("tv/popular")) return new Ask(country, c.tv(), Map.of());
        if (!c.path().equals(c.tv() ? "discover/tv" : "discover/movie")) return null;
        Map<String, String> p = params(c.query());
        if (!KNOWN.containsAll(p.keySet()) || p.getOrDefault("sort_by", "").startsWith("vote_")) return null;
        if (p.containsKey("with_genres") && List.of(p.get("with_genres").split("[|,]")).stream().noneMatch(GENRES::containsKey)) return null;
        for (Map.Entry<String, String> e : p.entrySet()) {
            if (e.getKey().contains("year") && !e.getValue().matches("\\d{4}") || e.getKey().contains("date.") && !e.getValue().matches("\\d{4}-\\d{2}-\\d{2}")
                || e.getKey().startsWith("vote_average") && !e.getValue().matches("\\d{1,2}(\\.\\d{1,2})?")) return null;
        }
        return new Ask(country, c.tv(), p);
    }

    static final int SEEN = 100;

    // A foreign title, neither in English nor in the interface's language, that nobody translated or fewer than `seen` voted for: Indian films are high
    // in the lists of every country Indians live in, and among TMDB's new ones. lang: the interface's.
    static boolean unknown(JSONObject m, String country, String lang, int seen) {
        String made = m.optString("original_language"), name = m.optString("title", m.optString("name"));
        if (made.equals("en") || lang.startsWith(made) || lang.equals("be") && made.equals("ru")) return false; // Belarusians watch Russian ones too
        JSONArray from = m.optJSONArray("origin_country"); // films have it in their details alone
        for (int i = 0; from != null && i < from.length(); i++) if (from.optString(i).equals(country)) return false;
        for (java.util.Locale l : java.util.Locale.getAvailableLocales()) if (l.getCountry().equals(country) && l.getLanguage().equals(made)) return false;
        return m.optInt("vote_count") < seen || name.equals(m.optString("original_title", m.optString("original_name")));
    }

    // TMDB's details as an item of its lists, which have the genres' ids alone
    static JSONObject listed(JSONObject m) throws JSONException {
        JSONArray ids = new JSONArray();
        for (String g : ids(m.optJSONArray("genres"))) ids.put(Integer.parseInt(g));
        return m.put("genre_ids", ids);
    }
}
