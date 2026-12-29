package local.lampanative;

import java.time.LocalDate;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Iterator;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

/**
 * The rows of Home, of the sections (Movies, Series, TV shows, Cartoons, Anime) and of the «Русское» list: their names, order and
 * requests, as data, so a plugin of the interface (part "rows") can put others in their place with no new version of the app (the
 * owner's ask, 2026-12-29). The app's own are the same JSON in a text block, read by the same parser: one interpreter, so a plugin's
 * rows and the built-in ones can't drift apart. The data comes from someone else's plugin as often as not, so it is checked hard and
 * refused whole when one thing in it is bad. No android.* here (ShelvesTest).
 */
final class Shelves {
    private Shelves() {}

    static final String PART = "rows";

    // Home's own rows, one list per section of the side menu, and rus.js's
    static final List<String> LISTS = List.of("home", "movie", "tv", "shows", "cartoons", "anime", "rus");

    /**
     * A row: the title, TMDB's list path (empty for a CUB row), the request after "?language=" (CUB: its whole "?cat=..." query),
     * and what Categories.Cat has. genres: not empty ("movie", "tv"), it is a row per genre of MenuLists.GENRES_* (title: the genre's
     * name, {genre} in the query: its id), within: "shows" only the genres TV shows are made of, "rest" the others (Kinds says which),
     * skip: the genre ids it leaves out.
     */
    record Row(String title, String path, String query, boolean tv, boolean mixed, boolean cub, String genres, String within, String skip) {}

    /** lists: by LISTS' names; names: the words a plugin brings for the titles it adds, by language (Lang.names). */
    record Data(Map<String, List<Row>> lists, Map<String, Map<String, String>> names) {}

    static final int HOME_MAX = 20, LIST_MAX = 60, NAMES_MAX = 200, TITLE_MAX = 60, WORD_MAX = 80, QUERY_MAX = 400, LANGS_MAX = 8;

    // A TMDB list path (the key and "?language=" are added where it is read), what goes after "&name=" in a request, and a placeholder
    private static final Pattern PATH = Pattern.compile("[a-z_]+(/[a-z_]+)*"), PLACE = Pattern.compile("\\{([a-z_]+)(?:-(\\d{1,2}))?\\}"), SKIP = Pattern.compile("(\\d{1,8}(,\\d{1,8}){0,19})?"), LANG = Pattern.compile("[a-z]{2}");
    private static final String VALUE = "(?:[A-Za-z0-9_.,-]|%[0-9A-Fa-f]{2}|\\{[a-z_]+(?:-\\d{1,2})?\\})*", PAIRS = "(?:&[a-z_.]+=" + VALUE + ")*";
    private static final Pattern QUERY = Pattern.compile(PAIRS), CUB_QUERY = Pattern.compile("\\?cat=[a-z_]+" + PAIRS);
    // The app adds these itself, or they are the user's: a list can't ask for adult titles or another page
    private static final Set<String> NOT_ASKED = Set.of("api_key", "include_adult", "page", "language");

    /**
     * The app's own rows. Sources of the requests: Lampa's TMDB category() (src/utils/api/tmdb.js) for Movies and Series, with
     * Series and TV shows apart (the owner's call, 2026-12-14): discover asked with or without the shows' genres ({shows}, Kinds),
     * Popular and This week being discover's spelling of tv/popular and tv/airing_today, which take no genre; "New" is l.254-262,
     * a quality list of this year, newest first. Cartoons: category() with params.url 'movie' and genres 16 (menu.js 286-291), the
     * rows that call really asks (no upcoming, genre or comedy rows with genres set; its keyword row and the shuffled order of the
     * year rows are left out); shows.js ANIME_KW: TMDB's keyword «anime» ({anime}) is left out of every Cartoons request (the
     * owner's call, 2026-12-18); the three series rows are shows.js ContentRows.call, lx_cartoons, after the 1st, 2nd and 3rd film
     * rows, no Japanese titles. Anime: cub.js category() for url 'anime' (menu.js 278-283), its rows in order: Watching now, Top,
     * Ongoings, Popular, New this year, Last year, Worth a rewatch, Highly rated, a row per TV genre but Documentary (99) and Soap
     * opera (10766), then Golden 2000s... with a comedy row each; left out: its keyword rows and persons row, ContentRows' extras
     * and the shuffled order of the genre and year rows; Top's wide cards; the account's e-mail that url() appends. Home: the worker's
     * TMDB rows without its Netflix and JustWatch ones, series and shows two rows (the owner's ask, 2026-12-29); {tv_without} is the
     * genres the Series type leaves out (cartoons and anime have sections of their own). rus: rus.js initPlugin, networksMap and
     * collections, lines 30-71, in the order of its collections; its networks are TMDB's ids, {today} is its new Date().toISOString().
     */
    static final String JSON = """
        {"home":[
        {"title":"Today in trend","path":"trending/all/day","mixed":true},
        {"title":"Popular films","path":"movie/popular"},
        {"title":"Popular series","path":"discover/tv","query":"&sort_by=popularity.desc&without_genres={tv_without}","tv":true},
        {"title":"Popular TV shows","path":"discover/tv","query":"&sort_by=popularity.desc&with_genres={shows}","tv":true},
        {"title":"Watch in cinemas","path":"movie/upcoming"}],
        "movie":[
        {"title":"Watching now","path":"movie/now_playing"},
        {"title":"Popular","path":"movie/popular"},
        {"title":"New","path":"discover/movie","query":"&sort_by=release_date.desc&year={year}&first_air_date_year={year}&vote_average.gte=7"},
        {"genres":"movie","path":"discover/movie","query":"&with_genres={genre}"}],
        "tv":[
        {"title":"Popular","path":"discover/tv","query":"&sort_by=popularity.desc&without_genres={shows}","tv":true},
        {"title":"New","path":"discover/tv","query":"&sort_by=release_date.desc&year={year}&first_air_date_year={year}&vote_average.gte=7&without_genres={shows}","tv":true},
        {"title":"This week","path":"discover/tv","query":"&sort_by=popularity.desc&air_date.gte={today}&air_date.lte={today}&without_genres={shows}","tv":true},
        {"genres":"tv","within":"rest","path":"discover/tv","query":"&with_genres={genre}&without_genres={shows}","tv":true}],
        "shows":[
        {"title":"Popular","path":"discover/tv","query":"&sort_by=popularity.desc&with_genres={shows}","tv":true},
        {"title":"New","path":"discover/tv","query":"&sort_by=release_date.desc&year={year}&first_air_date_year={year}&vote_average.gte=7&with_genres={shows}","tv":true},
        {"title":"This week","path":"discover/tv","query":"&sort_by=popularity.desc&air_date.gte={today}&air_date.lte={today}&with_genres={shows}","tv":true},
        {"genres":"tv","within":"shows","path":"discover/tv","query":"&with_genres={genre}","tv":true}],
        "cartoons":[
        {"title":"Watching now","path":"discover/movie","query":"&with_release_type=1&with_genres=16&without_keywords={anime}"},
        {"title":"Cartoon series: popular","path":"discover/tv","query":"&sort_by=popularity.desc&with_genres=16&without_keywords={anime}&without_original_language=ja","tv":true},
        {"title":"Last year","path":"discover/movie","query":"&primary_release_year={year-1}&with_genres=16&without_keywords={anime}"},
        {"title":"Cartoon series: new","path":"discover/tv","query":"&sort_by=popularity.desc&first_air_date.gte={year-1}-01-01&with_genres=16&without_keywords={anime}&without_original_language=ja","tv":true},
        {"title":"Worth a rewatch","path":"discover/movie","query":"&primary_release_date.lte={year-2}-12-31&primary_release_date.gte={year-7}-01-01&with_genres=16&without_keywords={anime}"},
        {"title":"Cartoon series: highly rated","path":"discover/tv","query":"&sort_by=vote_average.desc&vote_count.gte=300&with_genres=16&without_keywords={anime}&without_original_language=ja","tv":true},
        {"title":"Highly rated","path":"discover/movie","query":"&primary_release_date.lte={year-2}-12-31&primary_release_date.gte={year-7}-01-01&vote_average.gte=8&vote_average.lte=9&with_genres=16&without_keywords={anime}"},
        {"title":"Golden 2000s","path":"discover/movie","query":"&primary_release_date.gte=2000-01-01&primary_release_date.lte=2005-12-31&with_genres=16&without_keywords={anime}"},
        {"title":"Hits of the 2010s","path":"discover/movie","query":"&primary_release_date.gte=2010-01-01&primary_release_date.lte=2015-12-31&with_genres=16&without_keywords={anime}"},
        {"title":"Modern Classics","path":"discover/movie","query":"&primary_release_date.gte=2015-01-01&primary_release_date.lte=2020-12-31&with_genres=16&without_keywords={anime}"}],
        "anime":[
        {"title":"Watching now","cub":true,"tv":true,"query":"?cat=anime&sort=now_playing&airdate={year}"},
        {"title":"Top","cub":true,"tv":true,"query":"?cat=anime&sort=top"},
        {"title":"Ongoings","cub":true,"tv":true,"query":"?cat=anime&sort=airing&airdate={year}"},
        {"title":"Popular","cub":true,"tv":true,"query":"?cat=anime&sort=top&airdate={year}"},
        {"title":"New this year","cub":true,"tv":true,"query":"?cat=anime&sort=now&airdate={year}"},
        {"title":"Last year","cub":true,"tv":true,"query":"?cat=anime&sort=top&airdate={year-1}"},
        {"title":"Worth a rewatch","cub":true,"tv":true,"query":"?cat=anime&sort=top&airdate={year-7}-{year-2}&vote=6-8"},
        {"title":"Highly rated","cub":true,"tv":true,"query":"?cat=anime&sort=top&airdate={year-7}-{year-2}&vote=8-10"},
        {"genres":"tv","skip":"99,10766","cub":true,"tv":true,"query":"?cat=anime&sort=top&genre={genre}"},
        {"title":"Golden 2000s","cub":true,"tv":true,"query":"?cat=anime&sort=top&airdate=2000-2005"},
        {"title":"Laughter of the 2000s","cub":true,"tv":true,"query":"?cat=anime&sort=top&airdate=2000-2005&genre=35"},
        {"title":"Hits of the 2010s","cub":true,"tv":true,"query":"?cat=anime&sort=top&airdate=2010-2015"},
        {"title":"Humor of the 2010s","cub":true,"tv":true,"query":"?cat=anime&sort=top&airdate=2010-2015&genre=35"},
        {"title":"Modern Classics","cub":true,"tv":true,"query":"?cat=anime&sort=top&airdate=2015-2020"},
        {"title":"Modern Comedies","cub":true,"tv":true,"query":"?cat=anime&sort=top&airdate=2015-2020&genre=35"}],
        "rus":[
        {"title":"Russian films","path":"discover/movie","query":"&sort_by=primary_release_date.desc&with_original_language=ru&vote_average.gte=5&vote_average.lte=9.5&primary_release_date.lte={today}"},
        {"title":"Russian series","path":"discover/tv","query":"&sort_by=first_air_date.desc&with_original_language=ru&air_date.lte={today}","tv":true},
        {"title":"Russian cartoons","path":"discover/movie","query":"&sort_by=primary_release_date.desc&vote_average.gte=5&vote_average.lte=9.5&with_genres=16&with_original_language=ru&primary_release_date.lte={today}"},
        {"title":"Start","path":"discover/tv","query":"&with_networks=2493&sort_by=first_air_date.desc&air_date.lte={today}","tv":true},
        {"title":"Premier","path":"discover/tv","query":"&with_networks=2859&sort_by=first_air_date.desc&air_date.lte={today}","tv":true},
        {"title":"KION","path":"discover/tv","query":"&with_networks=4085&sort_by=first_air_date.desc&air_date.lte={today}","tv":true},
        {"title":"IVI","path":"discover/tv","query":"&with_networks=3923&sort_by=first_air_date.desc&air_date.lte={today}","tv":true},
        {"title":"Okko","path":"discover/tv","query":"&with_networks=3871&sort_by=first_air_date.desc&air_date.lte={today}","tv":true},
        {"title":"KinoPoisk","path":"discover/tv","query":"&with_networks=3827&sort_by=first_air_date.desc&air_date.lte={today}","tv":true},
        {"title":"Wink","path":"discover/tv","query":"&with_networks=5806&sort_by=first_air_date.desc&air_date.lte={today}","tv":true},
        {"title":"STS","path":"discover/tv","query":"&with_networks=806&sort_by=first_air_date.desc&air_date.lte={today}","tv":true},
        {"title":"TNT","path":"discover/tv","query":"&with_networks=1191&sort_by=first_air_date.desc&air_date.lte={today}","tv":true}]}
        """;

    // After the patterns above and below it: parse() uses them
    private static final Data OWN = parse(JSON, null);
    private static volatile Data now = OWN;

    // The rows of the first of these plugins whose data can be read; none: the app's own. Its words for the titles go with them.
    static void use(List<String> data) {
        for (String d : data) {
            Data x = parse(d, OWN);
            if (x != null) {
                set(x);
                return;
            }
        }
        set(OWN);
    }

    private static void set(Data d) {
        now = d;
        Lang.names = d.names;
    }

    // One list of rows as requests, for `today`: a name that isn't a list is Movies' (what Categories always did with one)
    static List<Categories.Cat> rows(String list, LocalDate today) {
        List<Categories.Cat> out = new ArrayList<>();
        for (Row r : now.lists.get(now.lists.containsKey(list) ? list : "movie")) {
            if (r.genres.isEmpty()) {
                out.add(cat(r, r.title, "", today));
                continue;
            }
            String shows = Kinds.get("shows").with();
            for (String[] g : r.genres.equals("tv") ? MenuLists.GENRES_TV : MenuLists.GENRES_MOVIE) {
                boolean show = Kinds.in(shows, g[0]);
                if (Kinds.in(r.skip, g[0]) || r.within.equals("shows") && !show || r.within.equals("rest") && show) continue;
                out.add(cat(r, g[1], g[0], today));
            }
        }
        return out;
    }

    // Home's row of this title (its More tile): null for one that isn't (a saved answer may have an old name)
    static Categories.Cat home(String title, LocalDate today) {
        for (Categories.Cat c : rows("home", today)) if (c.title().equals(title)) return c;
        return null;
    }

    private static Categories.Cat cat(Row r, String title, String genre, LocalDate today) {
        return new Categories.Cat(title, r.path, fill(r.query, today, genre), r.tv, r.mixed, r.cub);
    }

    // The placeholders of a query: {year}, {year-N}, {today}, Kinds' {shows}, {tv_without}, {anime}, and a genre row's {genre}
    private static String fill(String s, LocalDate today, String genre) {
        Matcher m = PLACE.matcher(s);
        StringBuilder b = new StringBuilder();
        int at = 0;
        while (m.find()) {
            b.append(s, at, m.start());
            at = m.end();
            switch (m.group(1)) {
                case "year" -> b.append(today.getYear() - (m.group(2) == null ? 0 : Integer.parseInt(m.group(2))));
                case "today" -> b.append(today);
                case "shows" -> b.append(Kinds.shows());
                case "tv_without" -> b.append(Kinds.enc(Kinds.get("tv").without()));
                case "anime" -> b.append(Kinds.animeKeyword());
                default -> b.append(genre);
            }
        }
        return b.append(s, at, s.length()).toString();
    }

    static Data parse(String data) {
        return parse(data, OWN);
    }

    // {"home": [row...], "movie": [...], "tv": [...], "shows": [...], "cartoons": [...], "anime": [...], "rus": [...],
    // "names": {"ru": {"Title": "words"}}}; a list left out is base's. null: not such, or one thing in it is bad.
    static Data parse(String data, Data base) {
        try {
            JSONObject o = new JSONObject(data);
            Map<String, List<Row>> lists = new HashMap<>();
            for (String name : LISTS) {
                Object v = o.opt(name);
                List<Row> rows = null;
                if (v == null || v == JSONObject.NULL) rows = base == null ? null : base.lists.get(name);
                else if (v instanceof JSONArray a) rows = list(a, name.equals("home"));
                if (rows == null) return null;
                lists.put(name, rows);
            }
            Map<String, Map<String, String>> names = words(o.opt("names"));
            return names == null ? null : new Data(lists, names);
        } catch (JSONException e) {
            return null;
        }
    }

    // null: bad. Home's rows are each a request at start, and are found again by their title; the others are as many as a screen holds.
    private static List<Row> list(JSONArray a, boolean home) throws JSONException {
        List<Row> out = new ArrayList<>();
        Set<String> titles = new HashSet<>();
        int shown = 0;
        for (int i = 0; i < a.length(); i++) {
            if (!(a.get(i) instanceof JSONObject o)) return null;
            Row r = row(o, home);
            if (r == null || home && !titles.add(r.title)) return null;
            shown += r.genres.isEmpty() ? 1 : (r.genres.equals("tv") ? MenuLists.GENRES_TV : MenuLists.GENRES_MOVIE).length; // at most
            out.add(r);
        }
        return home ? (out.isEmpty() || out.size() > HOME_MAX ? null : out) : shown > LIST_MAX ? null : out;
    }

    private static Row row(JSONObject o, boolean home) {
        String title = text(o, "title"), path = text(o, "path"), query = text(o, "query"), genres = text(o, "genres"), within = text(o, "within"), skip = text(o, "skip");
        Boolean tv = flag(o, "tv"), mixed = flag(o, "mixed"), cub = flag(o, "cub");
        if (title == null || path == null || query == null || genres == null || within == null || skip == null || tv == null || mixed == null || cub == null) return null;
        boolean each = !genres.isEmpty();
        if (each ? home || !(genres.equals("tv") || genres.equals("movie")) || !title.isEmpty() || !query.contains("{genre}")
            || !(within.isEmpty() || within.equals("shows") && genres.equals("tv") || within.equals("rest") && genres.equals("tv")) || !SKIP.matcher(skip).matches()
            : !within.isEmpty() || !skip.isEmpty() || !plain(title, TITLE_MAX)) return null;
        if (query.length() > QUERY_MAX) return null;
        if (cub ? !path.isEmpty() || !CUB_QUERY.matcher(query).matches() : !PATH.matcher(path).matches() || !QUERY.matcher(query).matches()) return null;
        Set<String> asked = new HashSet<>();
        for (String p : query.split("&")) { // "?cat=anime" is the first of a CUB query: it has no name worth a look
            int eq = p.indexOf('=');
            String name = eq < 0 ? p : p.substring(0, eq), value = eq < 0 ? "" : p.substring(eq + 1);
            // twice: which of the two TMDB takes is not known, and the check below looks at one
            if (NOT_ASKED.contains(name) || eq >= 0 && !asked.add(name)) return null;
            // TmdbGuard.clean puts the adult keywords out of a discover list unless it has its own: only the app's anime one may,
            // and only among the cartoons it is for
            if (name.equals("without_keywords") && !(value.equals("{anime}") && (query + "&").contains("&with_genres=16&"))) return null;
        }
        Matcher m = PLACE.matcher(query);
        while (m.find()) {
            String n = m.group(1);
            if (!(n.equals("year") || m.group(2) == null && (n.equals("today") || n.equals("shows") || n.equals("tv_without") || n.equals("anime") || n.equals("genre") && each))) return null;
        }
        return new Row(title, path, query, tv, mixed, cub, genres, within, skip);
    }

    // A text the row has (the empty one when it hasn't); null: it is not a text
    private static String text(JSONObject o, String key) {
        Object v = o.opt(key);
        return v == null ? "" : v instanceof String s ? s : null;
    }

    private static Boolean flag(JSONObject o, String key) {
        Object v = o.opt(key);
        return v == null ? Boolean.FALSE : v instanceof Boolean b ? b : null;
    }

    // What a screen shows as a name: no control characters, a line's worth
    private static boolean plain(String s, int max) {
        if (s.trim().isEmpty() || s.length() > max) return false;
        for (int i = 0; i < s.length(); i++) {
            int t = Character.getType(s.charAt(i));
            if (Character.isISOControl(s.charAt(i)) || t == Character.FORMAT || t == Character.LINE_SEPARATOR || t == Character.PARAGRAPH_SEPARATOR) return false;
        }
        return true;
    }

    // {"uk": {"English title": "words"}}: no names is none. null: bad.
    private static Map<String, Map<String, String>> words(Object v) throws JSONException {
        if (v == null || v == JSONObject.NULL) return Map.of();
        if (!(v instanceof JSONObject o) || o.length() > LANGS_MAX) return null;
        Map<String, Map<String, String>> out = new HashMap<>();
        for (Iterator<String> codes = o.keys(); codes.hasNext(); ) {
            String code = codes.next();
            if (!LANG.matcher(code).matches() || !(o.get(code) instanceof JSONObject w) || w.length() > NAMES_MAX) return null;
            Map<String, String> one = new HashMap<>();
            for (Iterator<String> in = w.keys(); in.hasNext(); ) {
                String name = in.next();
                if (!(w.get(name) instanceof String words) || !plain(name, TITLE_MAX) || !plain(words, WORD_MAX)) return null;
                one.put(name, words);
            }
            out.put(code, one);
        }
        return out;
    }
}
