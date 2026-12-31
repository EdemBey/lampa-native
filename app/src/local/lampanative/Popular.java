package local.lampanative;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.regex.Pattern;
import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

/**
 * What is popular in one country (the Filter's "Popular in a country", the owner's ask, 2026-12-29): TMDB has one popularity for the
 * whole world, JustWatch has its own for each country, with TMDB's ids. Its API is for its own site and may change, so where it is,
 * what is asked and for which countries is data that a plugin of the interface (part "popular") can replace, and so are the rules by
 * which the rows of Home and the sections take its titles (Taste). No android.* here.
 */
final class Popular {
    private Popular() {}

    /** query: GraphQL with $c the country, $n how many, $o after how many, $f the filter; countries: codes, a space between. */
    record Source(String url, String query, String countries, Taste taste) {}

    /**
     * The rows' rules (CountryRows). genres: TMDB's genre → JustWatch's; votes: fewer on TMDB is not popular; seen: the same for a
     * foreign title; mirror: country → the file of our mirror (Hosts.KP_LISTS) that has its lists in place of JustWatch's.
     */
    record Taste(Map<String, String> genres, int votes, int seen, Map<String, String> mirror) {}

    static final String PART = "popular";
    static final int PAGE = 20, PAGES = 25; // each title is a request to TMDB: a narrow filter stops after 500
    // JustWatch's genres are fewer: the row's own is looked for in TMDB's answer (CountryRows.keeps). None: talk shows, news, soaps, TV
    // films. votes: JustWatch puts films of its own channel, which nobody has seen, at the top.
    private static final Taste TASTE = new Taste(genres("28 act,12 act,10759 act,16 ani,35 cmy,80 crm,99 doc,18 drm,10751 fml,10762 fml,14 fnt,36 hst,27 hrr,"
        + "10402 msc,9648 trl,53 trl,10749 rma,878 scf,10765 scf,10764 rly,10752 war,10768 war,37 wsn"), 5, 100, Map.of("RU", "ru.json"));
    private static final Source OWN = new Source("https://apis.justwatch.com/graphql",
        "query P($c:Country!,$n:Int!,$o:Int,$f:TitleFilter){popularTitles(country:$c,first:$n,offset:$o,sortBy:POPULAR,filter:$f)"
            + "{edges{node{content(country:$c,language:\"en\"){externalIds{tmdbId}}}}}}",
        "AD AE AG AL AO AR AT AU AZ BA BB BE BF BG BH BM BO BR BS BY BZ CA CD CH CI CL CM CO CR CU CV CY CZ DE DK DO DZ EC EE EG ES FI FJ FR GB "
            + "GF GH GI GQ GR GT GY HK HN HR HU ID IE IL IN IQ IS IT JM JO JP KE KR KW LB LC LI LT LU LV LY MA MC MD ME MG MK ML MT MU MW MX MY "
            + "MZ NE NG NI NL NO NZ OM PA PE PF PG PH PK PL PS PT PY QA RO RS RU SA SC SE SG SI SK SM SN SV TC TD TH TN TR TT TW TZ UA UG US UY "
            + "VA VE XK YE ZA ZM ZW", TASTE);
    private static volatile Source now = OWN;

    static Source source() {
        return now;
    }

    // The first of these plugins whose data can be read; none: the app's own.
    static void use(List<String> data) {
        for (String d : data) {
            Source s = parse(d);
            if (s != null) {
                now = s;
                return;
            }
        }
        now = OWN;
    }

    private static final Pattern URL = Pattern.compile("https://[A-Za-z0-9.-]+(/[A-Za-z0-9._/-]*)?"), COUNTRIES = Pattern.compile("[A-Z]{2}( [A-Z]{2})*");

    static Source parse(String data) {
        try {
            JSONObject o = new JSONObject(data);
            Taste t = taste(o);
            if (t == null) return null;
            Source s = new Source(o.getString("url"), o.getString("query"), o.getString("countries"), t);
            return URL.matcher(s.url).matches() && s.query.contains("$c") && COUNTRIES.matcher(s.countries).matches() ? s : null;
        } catch (JSONException e) {
            return null;
        }
    }

    private static final Pattern GENRES = Pattern.compile("\\d{1,8} [a-z]{3}(,\\d{1,8} [a-z]{3}){0,60}"), FILE = Pattern.compile("[a-z]{2,10}\\.json");

    private static Map<String, String> genres(String list) {
        Map<String, String> out = new HashMap<>();
        for (String g : list.split(",")) out.put(g.split(" ")[0], g.split(" ")[1]);
        return Map.copyOf(out);
    }

    // {"genres": "28 act,…", "votes": 5, "seen": 100, "mirror": {"RU": "ru.json"}}: what is left out (an older plugin) is the app's own.
    // null: one that can't be used
    private static Taste taste(JSONObject o) throws JSONException {
        String g = o.optString("genres");
        int votes = o.optInt("votes", TASTE.votes), seen = o.optInt("seen", TASTE.seen);
        if (!g.isEmpty() && !GENRES.matcher(g).matches() || votes < 0 || seen < 0) return null;
        Map<String, String> mirror = TASTE.mirror;
        if (o.has("mirror")) {
            JSONObject m = o.getJSONObject("mirror");
            mirror = new HashMap<>();
            for (java.util.Iterator<String> i = m.keys(); i.hasNext();) {
                String c = i.next();
                if (!COUNTRIES.matcher(c).matches() || c.length() != 2 || !FILE.matcher(m.getString(c)).matches()) return null;
                mirror.put(c, m.getString(c));
            }
        }
        return new Taste(g.isEmpty() ? TASTE.genres : genres(g), votes, seen, Map.copyOf(mirror));
    }

    // from, to: years, 0 any
    static String body(String country, boolean tv, int page, int from, int to) throws JSONException {
        return body(country, tv, page, PAGE, from, to, List.of(), List.of());
    }

    // with, without: JustWatch's genres; size: titles a page
    static String body(String country, boolean tv, int page, int size, int from, int to, java.util.Collection<String> with, java.util.Collection<String> without) throws JSONException {
        JSONObject f = new JSONObject().put("objectTypes", new JSONArray().put(tv ? "SHOW" : "MOVIE")), years = new JSONObject();
        if (!with.isEmpty()) f.put("genres", new JSONArray(with));
        if (!without.isEmpty()) f.put("excludeGenres", new JSONArray(without));
        if (from > 0) years.put("min", from);
        if (to > 0) years.put("max", to);
        if (years.length() > 0) f.put("releaseYear", years);
        return new JSONObject().put("query", now.query).put("variables", new JSONObject().put("c", country).put("n", size)
            .put("o", (page - 1) * size).put("f", f)).toString();
    }

    // TMDB's paths of the answer's titles ("tv/1399"), in its order; one TMDB doesn't have is left out. Throws when it is no answer.
    static List<String> paths(String json, boolean tv) throws JSONException {
        JSONArray a = new JSONObject(json).getJSONObject("data").getJSONObject("popularTitles").getJSONArray("edges");
        List<String> out = new ArrayList<>();
        for (int i = 0; i < a.length(); i++) {
            JSONObject node = a.getJSONObject(i).optJSONObject("node"), content = node == null ? null : node.optJSONObject("content");
            JSONObject ids = content == null ? null : content.optJSONObject("externalIds");
            String id = ids == null ? "" : ids.optString("tmdbId");
            String path = (tv ? "tv/" : "movie/") + id;
            if (id.matches("\\d{1,9}") && !out.contains(path)) out.add(path);
        }
        return out;
    }

    static boolean last(String json) throws JSONException {
        return new JSONObject(json).getJSONObject("data").getJSONObject("popularTitles").getJSONArray("edges").length() == 0;
    }
}
