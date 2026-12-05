package local.lampanative;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

/**
 * The worker's /person answer: an actor's page (OK on a cast photo); the name and photo come from the cast entry.
 * Tested on the Mac (PersonTest).
 */
record Person(String line, String about, List<Home.Row> rows) {

    // v: the answer's version, as Film.url's (the disk cache keeps it a day).
    static String url(int id) {
        return Home.worker + "/person/" + id + "?v=2";
    }

    static String tmdbUrl(int id) {
        return Workerless.API + "person/" + id + "?language=" + Workerless.LANG
            + "&append_to_response=combined_credits&api_key=" + Workerless.key();
    }

    /** A genre with filters: films or series, a decade ("older": before 1980), a country
     * (ISO code), a least score (60, 70, 80) and the order; "" = any. The worker's /discover, 20 a page. */
    record Filters(boolean series, String years, String country, String score, String sort) {
        static final Filters START = new Filters(false, "", "", "", "best");
        // the choices each filter's sheet offers: [value, label]
        static final String[][] YEARS = {{"", "Any"}, {"2020", "2020s"}, {"2010", "2010s"}, {"2000", "2000s"},
            {"1990", "1990s"}, {"1980", "1980s"}, {"older", "Older"}};
        static final String[] COUNTRIES = {"", "US", "GB", "FR", "DE", "IT", "ES", "SE", "DK", "KR", "JP", "IN", "RU"};
        static final String[][] SCORES = {{"", "Any"}, {"60", "60+"}, {"70", "70+"}, {"80", "80+"}};
        static final String[][] SORTS = {{"best", "Best rated"}, {"popular", "Popular"}, {"new", "Newest"}};

        String url(String genre, int page) {
            return Home.worker + "/discover/" + genre.toLowerCase(Locale.ROOT).replace(' ', '-') + "?type="
                + (series ? "tv" : "movie") + "&years=" + years + "&country=" + country + "&score=" + score + "&sort="
                + sort + "&page=" + page;
        }

        // Direct TMDB discover query when no worker is configured: supports all genres and empty ("") catalog mode.
        String tmdbUrl(String genre, int page) {
            StringBuilder q = new StringBuilder(Workerless.API).append(series ? "discover/tv" : "discover/movie")
                .append("?language=").append(Workerless.LANG).append("&include_adult=false&vote_count.gte=50");
            int gid = genreId(genre, series);
            if (gid > 0) q.append("&with_genres=").append(gid);
            String dateField = series ? "first_air_date" : "primary_release_date";
            if (years.equals("older")) {
                q.append('&').append(dateField).append(".lte=1979-12-31");
            } else if (!years.isEmpty()) {
                int y = Integer.parseInt(years);
                q.append('&').append(dateField).append(".gte=").append(y).append("-01-01&")
                    .append(dateField).append(".lte=").append(y + 9).append("-12-31");
            }
            if (!country.isEmpty()) q.append("&with_origin_country=").append(country);
            if (!score.isEmpty()) q.append("&vote_average.gte=").append(Integer.parseInt(score) / 10.0);
            String by = switch (sort) {
                case "popular" -> "popularity.desc";
                case "new" -> dateField + ".desc";
                default -> "vote_average.desc";
            };
            return q.append("&sort_by=").append(by).append("&page=").append(page).append(TmdbGuard.WITHOUT)
                .append("&api_key=").append(Workerless.key()).toString();
        }

        // TMDB's own genre lists differ for films and series (Lampa shows each kind its own list): -1 where this kind has none.
        private static int genreId(String genre, boolean tv) {
            return switch (genre) {
                case "Action" -> tv ? 10759 : 28;
                case "Adventure" -> tv ? 10759 : 12;
                case "Animation" -> 16;
                case "Comedy" -> 35;
                case "Crime" -> 80;
                case "Documentary" -> 99;
                case "Drama" -> 18;
                case "Family" -> 10751;
                case "Fantasy" -> tv ? 10765 : 14;
                case "History" -> tv ? -1 : 36;
                case "Horror" -> tv ? -1 : 27;
                case "Kids" -> tv ? 10762 : -1;
                case "Music" -> tv ? -1 : 10402;
                case "Mystery" -> 9648;
                case "Romance" -> tv ? -1 : 10749;
                case "Science fiction" -> tv ? 10765 : 878;
                case "Thriller" -> tv ? -1 : 53;
                case "War" -> tv ? 10768 : 10752;
                case "Western" -> 37;
                default -> 0;
            };
        }

        // Does this kind have the genre ("" = any: yes)? A pill without it is hidden.
        static boolean has(String genre, boolean tv) {
            return genreId(genre, tv) >= 0;
        }

        // What the page shows, in words: "Films from the 2010s scored 70 and up, best first, without what you watched".
        String line(boolean hideWatched) {
            String when = years.isEmpty() ? "" : years.equals("older") ? " before 1980" : " from the " + years + "s";
            String order = switch (sort) {
                case "popular" -> "most popular first";
                case "new" -> "newest first";
                default -> "best first";
            };
            return (series ? "Series" : "Films") + (country.isEmpty() ? "" : " made in " + country(country)) + when
                + (score.isEmpty() ? "" : " scored " + score + " and up") + ", " + order
                + (hideWatched ? ", without what you watched" : "");
        }

        static String label(String[][] choices, String value) {
            for (String[] c : choices) if (c[0].equals(value)) return c[1];
            return value;
        }

        // "GB" → "United Kingdom", "" → "Any"
        static String country(String code) {
            return code.isEmpty() ? "Any" : new Locale.Builder().setRegion(code).build().getDisplayCountry(Locale.ENGLISH);
        }
    }

    /** One /discover page: its cards and how many pages there are. */
    record Found(List<Home.Card> cards, int pages) {
        static Found parse(String json) throws JSONException {
            JSONObject o = new JSONObject(json);
            JSONArray a = o.getJSONArray("cards");
            List<Home.Card> cards = new ArrayList<>(a.length());
            for (int i = 0; i < a.length(); i++) cards.add(Home.card(a.getJSONArray(i)));
            return new Found(cards, o.getInt("pages"));
        }

        // Parses TMDB's raw /discover/{movie|tv} response into Home cards (used when Home.worker is "").
        static Found parseTmdb(String json, boolean series) throws JSONException {
            JSONObject o = new JSONObject(json);
            JSONArray a = o.optJSONArray("results");
            List<Home.Card> cards = new ArrayList<>();
            for (int i = 0; a != null && i < a.length(); i++) {
                JSONObject m = a.optJSONObject(i);
                if (m == null || Home.path(m, "poster_path").isEmpty()) continue;
                // Lampa opens a card as a series when it has original_name (app.min.js `data.original_name ? 'tv' :
                // 'movie'`): CUB's anime rows mix in films; the list's own kind only when neither field is there
                String type = m.has("original_name") ? "tv" : m.has("original_title") ? "movie" : series ? "tv" : "movie";
                cards.add(Home.Card.tmdb(m, type));
            }
            return new Found(cards, Math.min(500, Math.max(1, o.optInt("total_pages", 1))));
        }
    }

    // Rows as Home's: Best rated, Films, Series (the worker leaves out an empty one); also parses TMDB's /person/{id}.
    static Person parse(String json) throws JSONException {
        JSONObject o = new JSONObject(json);
        if (o.has("rows")) return new Person(o.getString("line"), o.getString("about"), Home.rows(o));
        String born = o.optString("birthday"), place = o.optString("place_of_birth");
        List<String> info = new ArrayList<>(2);
        if (born.length() >= 4) info.add("Born " + born.substring(0, 4));
        if (!place.isEmpty()) info.add(place);
        JSONObject cc = o.optJSONObject("combined_credits");
        JSONArray cast = cc == null ? null : cc.optJSONArray("cast");
        List<JSONObject> movies = new ArrayList<>(), tv = new ArrayList<>();
        java.util.Set<String> seen = new java.util.HashSet<>();
        for (int i = 0; cast != null && i < cast.length(); i++) {
            JSONObject m = cast.optJSONObject(i);
            if (m == null || Home.path(m, "poster_path").isEmpty() || m.optInt("vote_count") < 20) continue;
            String t = m.optString("media_type");
            if (!(t.equals("movie") || t.equals("tv")) || !seen.add(t + "_" + m.optInt("id"))) continue;
            (t.equals("tv") ? tv : movies).add(m);
        }
        java.util.Comparator<JSONObject> byPop = (a, b) -> Double.compare(b.optDouble("popularity"), a.optDouble("popularity"));
        movies.sort(byPop);
        tv.sort(byPop);
        List<Home.Row> rows = new ArrayList<>(2);
        if (!movies.isEmpty()) rows.add(new Home.Row("Films", toCards(movies, "movie")));
        if (!tv.isEmpty()) rows.add(new Home.Row("Series", toCards(tv, "tv")));
        return new Person(String.join(" · ", info), o.optString("biography").trim(), rows);
    }

    private static List<Home.Card> toCards(List<JSONObject> list, String type) {
        List<Home.Card> out = new ArrayList<>();
        for (int i = 0; i < list.size() && out.size() < 20; i++) {
            out.add(Home.Card.tmdb(list.get(i), type));
        }
        return out;
    }
}
