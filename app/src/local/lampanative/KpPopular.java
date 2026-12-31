package local.lampanative;

import java.util.ArrayList;
import java.util.List;
import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

/**
 * What is popular in Russia: Kinopoisk's own lists (the owner's call, 2026-12-31: JustWatch has too few users there, its first film had
 * 50 votes on IMDb), as TMDB's ids in our daily mirror (github.com/EdemBey/kp-mirror, lists/ru.json). No android.* here (KpPopularTest).
 */
final class KpPopular {
    private KpPopular() {}

    private static final int PAGE = 20;

    // The mirror's file for a country; "": its lists are JustWatch's
    static String url(String country) {
        String file = Popular.source().taste().mirror().get(country);
        return file == null ? "" : Hosts.KP_LISTS.url() + file;
    }

    private static final String NEW = "&sort_by=release_date\\.desc&year=\\d+&first_air_date_year=\\d+&vote_average\\.gte=7"; // Shelves' "New"

    // The mirror's list of a row; "": the row isn't one of popularity alone (a genre, a year, a rating), TMDB's list is asked
    static String list(Categories.Cat c) {
        if (c.cub() || c.mixed()) return "";
        String q = c.query();
        if (c.path().equals("movie/popular")) return "films";
        if (c.path().equals("discover/movie")) return q.matches(NEW) ? "newFilms" : "";
        if (!c.path().equals("discover/tv")) return "";
        String kind = q.endsWith("&with_genres=" + Kinds.shows()) ? "Shows" : "Series";
        if (q.matches(NEW + "&with(out)?_genres=[^&]*")) return "new" + kind;
        if (!q.startsWith("&sort_by=popularity.desc")) return "";
        String rest = q.replace("&sort_by=popularity.desc", "").replaceAll("&air_date\\.[gl]te=[0-9-]+", "");
        if (kind.equals("Series") && !rest.matches("(&without_genres=[^&]*)?") || kind.equals("Shows") && rest.lastIndexOf('&') != 0) return "";
        return q.contains("&air_date.gte=") ? "week" + kind : kind.toLowerCase(java.util.Locale.ROOT);
    }

    /** A page of a list: TMDB's paths ("tv/1399") in Kinopoisk's order. */
    record Page(List<String> paths, boolean last) {}

    // Throws when the mirror doesn't have the list
    static Page page(String json, String list, int page) throws JSONException {
        JSONArray a = new JSONObject(json).getJSONArray(list);
        List<String> out = new ArrayList<>();
        for (int i = (page - 1) * PAGE; i < Math.min(a.length(), page * PAGE); i++) out.add((list.endsWith("ilms") ? "movie/" : "tv/") + a.getInt(i));
        return new Page(out, a.length() <= page * PAGE);
    }
}
