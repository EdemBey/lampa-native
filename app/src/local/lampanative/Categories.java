package local.lampanative;

import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;

/**
 * The rows of a section page (Movies, Series, Cartoons, Anime) and what each one's More tile opens: Lampa's TMDB
 * category() (src/utils/api/tmdb.js), and for Anime CUB's category() (src/core/api/sources/cub.js), which is where
 * Lampa's menu sends Anime (menu.js: source 'cub'). No android.* here, so it is tested on the Mac (CategoriesTest).
 */
final class Categories {
    private Categories() {}

    // The reference's line holds 20 results; more than that it adds a More card (items/line.js 100, 221).
    static final int PAGE = 20;

    // A row: its title, the TMDB path and extra query (no page, no key), films or series, films and series mixed.
    // cub: CUB's own TMDB proxy (query is its whole "?cat=..." query, no TMDB key and no path), not api.themoviedb.org.
    record Cat(String title, String path, String query, boolean tv, boolean mixed, boolean cub) {
        Cat(String title, String path, String query, boolean tv, boolean mixed) {
            this(title, path, query, tv, mixed, false);
        }

        // One page of the list, as the row and its More grid ask for it (the key is added where it is read).
        String url(int page) {
            if (cub) return Hosts.CUB_TMDB.url() + query + "&page=" + page;
            return Workerless.API + path + "?language=" + Workerless.LANG + query + "&page=" + page;
        }

        // The request itself; off the UI thread only (the TMDB key may be downloaded on first use).
        String keyed(int page) {
            return cub ? url(page) : url(page) + "&api_key=" + Workerless.key();
        }
    }

    // Lampa's cub source url(): 'https://tmdb.' + the CUB domain; its mirror cub.best is the one Hosts.CUB uses.
    static String cub() {
        return Hosts.CUB_TMDB.url();
    }

    // The sections of the side menu that are category pages: kind → what it is.
    static boolean isKind(String kind) {
        return kind.equals("movie") || kind.equals("tv") || kind.equals("cartoons") || kind.equals("anime") || kind.equals("shows");
    }

    static String title(String kind) {
        return switch (kind) {
            case "movie" -> "Movies";
            case "tv" -> "Series";
            case "cartoons" -> "Cartoons";
            case "shows" -> "TV shows";
            default -> "Anime";
        };
    }

    // Movies and Series: [Watching now (films)], Popular, New, [This week (series)], then a row per genre. Persons,
    // Continue, upcoming-episodes and recommendation rows come from the viewer's own data and are not here.
    // Series and TV shows (the owner's call, 2026-12-14: talk shows, reality and news are not series, and get their own
    // section): the same rows, TMDB's discover asked with or without the shows' genres (Kinds). Popular and This week are discover's
    // spelling of tv/popular and tv/airing_today, which take no genre.
    static List<Cat> rows(String kind, LocalDate today) {
        int year = today.getYear();
        if (kind.equals("anime")) return anime(year);
        if (kind.equals("cartoons")) return cartoons(year);
        boolean shows = kind.equals("shows"), tv = shows || kind.equals("tv");
        String type = tv ? "tv" : "movie", only = !tv ? "" : shows ? "&with_genres=" + Kinds.shows() : "&without_genres=" + Kinds.shows();
        List<Cat> out = new ArrayList<>();
        if (!tv) out.add(new Cat("Watching now", "movie/now_playing", "", false, false));
        out.add(tv ? new Cat("Popular", "discover/tv", "&sort_by=popularity.desc" + only, true, false)
            : new Cat("Popular", "movie/popular", "", false, false));
        // l.254-262: a quality list of this year, newest first
        out.add(new Cat("New", "discover/" + type, "&sort_by=release_date.desc&year=" + year + "&first_air_date_year=" + year
            + "&vote_average.gte=7" + only, tv, false));
        if (tv) out.add(new Cat("This week", "discover/tv", "&sort_by=popularity.desc&air_date.gte=" + today + "&air_date.lte=" + today + only, true, false));
        for (String[] g : tv ? MenuLists.GENRES_TV : MenuLists.GENRES_MOVIE) {
            if (tv && Kinds.in(Kinds.get("shows").with(), g[0]) != shows) continue; // a show genre's row is in TV shows only
            out.add(new Cat(g[1], "discover/" + type, "&with_genres=" + g[0] + (shows ? "" : only), tv, false));
        }
        return out;
    }

    // Cartoons: tmdb.js category() with params.url 'movie' and genres 16 (menu.js 286-291), the rows that call really asks
    // (its trending Popular row asks discover/trending/..., which TMDB has no such path for, so it is not here; no
    // upcoming, genre or comedy rows with genres set). Every request carries with_genres=16. Its keyword row (a shuffle
    // of keyword lists) and the shuffled order of the year rows are left out, as for Movies and Series.
    private static List<Cat> cartoons(int year) {
        // shows.js ANIME_KW: TMDB's keyword «anime» is left out of every Cartoons request (the owner's call, 2026-12-18)
        String g = "&with_genres=16&without_keywords=" + Kinds.animeKeyword(), d = "primary_release_date";
        String back = "&" + d + ".lte=" + (year - 2) + "-12-31&" + d + ".gte=" + (year - 7) + "-01-01";
        List<Cat> out = new ArrayList<>();
        out.add(new Cat("Watching now", "discover/movie", "&with_release_type=1" + g, false, false));
        out.add(new Cat("Last year", "discover/movie", "&primary_release_year=" + (year - 1) + g, false, false));
        out.add(new Cat("Worth a rewatch", "discover/movie", back + g, false, false));
        out.add(new Cat("Highly rated", "discover/movie", back + "&vote_average.gte=8&vote_average.lte=9" + g, false, false));
        for (int i = 0; i < YEARS.length; i++) {
            out.add(new Cat(BEST[i], "discover/movie", "&" + d + ".gte=" + YEARS[i] + "-01-01&" + d + ".lte=" + (YEARS[i] + 5)
                + "-12-31" + g, false, false));
        }
        // shows.js ContentRows.call, lx_cartoons: animated series (LampaX's Cartoons were films only), after the 1st, 2nd and
        // 3rd film rows, no Japanese titles
        String s = "&with_genres=16&without_keywords=" + Kinds.animeKeyword() + "&without_original_language=ja";
        String[][] series = {{"Cartoon series: popular", "&sort_by=popularity.desc"},
            {"Cartoon series: new", "&sort_by=popularity.desc&first_air_date.gte=" + (year - 1) + "-01-01"},
            {"Cartoon series: highly rated", "&sort_by=vote_average.desc&vote_count.gte=300"}};
        for (int i = 0; i < series.length; i++) {
            out.add(Math.min(out.size(), 1 + i * 2), new Cat(series[i][0], "discover/tv", series[i][1] + s, true, false));
        }
        return out;
    }

    // A TMDB list answer without its Japanese titles (original_language ja), as Cartoons' rows drop them (shows.js).
    static String noJapanese(String body) throws org.json.JSONException {
        org.json.JSONObject o = new org.json.JSONObject(body);
        org.json.JSONArray a = o.optJSONArray("results"), kept = new org.json.JSONArray();
        for (int i = 0; a != null && i < a.length(); i++) {
            org.json.JSONObject r = a.optJSONObject(i);
            if (r != null && !"ja".equals(r.optString("original_language"))) kept.put(r);
        }
        if (a != null) o.put("results", kept);
        return o.toString();
    }

    private static final int[] YEARS = {2000, 2010, 2015};
    private static final String[] BEST = {"Golden 2000s", "Hits of the 2010s", "Modern Classics"};
    private static final String[] COMEDY = {"Laughter of the 2000s", "Humor of the 2010s", "Modern Comedies"};

    // Anime: cub.js category() for url 'anime' (menu.js 278-283), its rows in order: Watching now, Top, Ongoings, Popular,
    // New this year, Last year, Worth a rewatch, Highly rated, a row per TV genre but Documentary and Soap opera, then
    // Golden 2000s... with a comedy row each. Left out: its keyword rows (partKeywords) and persons row (partPersons),
    // ContentRows' extras and the shuffled order of the genre and year rows; Top's wide cards; the account's e-mail
    // that url() appends (the app keeps none; CUB answers without it).
    private static List<Cat> anime(int year) {
        String air = "&airdate=" + year, top = "&sort=top", back = (year - 7) + "-" + (year - 2);
        List<Cat> out = new ArrayList<>();
        String[][] first = {{"Watching now", "&sort=now_playing" + air}, {"Top", top}, {"Ongoings", "&sort=airing" + air},
            {"Popular", top + air}, {"New this year", "&sort=now&airdate=" + year}, {"Last year", top + "&airdate=" + (year - 1)},
            {"Worth a rewatch", top + "&airdate=" + back + "&vote=6-8"}, {"Highly rated", top + "&airdate=" + back + "&vote=8-10"}};
        for (String[] r : first) out.add(cub(r[0], r[1]));
        for (String[] g : MenuLists.GENRES_TV) {
            if (!g[0].equals("99") && !g[0].equals("10766")) out.add(cub(g[1], top + "&genre=" + g[0]));
        }
        for (int i = 0; i < YEARS.length; i++) {
            String span = top + "&airdate=" + YEARS[i] + "-" + (YEARS[i] + 5);
            out.add(cub(BEST[i], span));
            out.add(cub(COMEDY[i], span + "&genre=35"));
        }
        return out;
    }

    private static Cat cub(String title, String query) {
        return new Cat(title, "", "?cat=anime" + query, true, false, true);
    }

    static List<Cat> rows(String kind) {
        return rows(kind, LocalDate.now(), Prefs.flag(PLAIN, plainByDefault));
    }

    // Settings → "Hide anime and cartoons in Movies and Series" (the owner's call, 2026-12-14): there TMDB's Animation
    // (16; anime is animation too) is dropped from every row, and Animation's own row is not shown.
    static final String PLAIN = "no_animation";
    // Its value before the user sets it: on (the owner's call, 2026-12-16; lampax-mobile has it on on phones since 2026-12-15)
    static final boolean plainByDefault = true;

    static boolean plain(String kind, boolean on) {
        return on && (kind.equals("movie") || kind.equals("tv"));
    }

    static List<Cat> rows(String kind, LocalDate today, boolean on) {
        List<Cat> out = rows(kind, today);
        if (plain(kind, on)) out.removeIf(c -> (c.query() + "&").startsWith("&with_genres=16&"));
        return out;
    }

    // A TMDB list answer without its animated results. The list endpoints (popular, now_playing) take no genre filter, so
    // it is done on the answer: the row may hold fewer than 20.
    static String noAnimation(String body) throws org.json.JSONException {
        org.json.JSONObject o = new org.json.JSONObject(body);
        org.json.JSONArray a = o.optJSONArray("results"), kept = new org.json.JSONArray();
        for (int i = 0; a != null && i < a.length(); i++) {
            org.json.JSONObject r = a.optJSONObject(i);
            org.json.JSONArray g = r == null ? null : r.optJSONArray("genre_ids");
            boolean drawn = false;
            for (int j = 0; g != null && j < g.length(); j++) drawn |= g.optInt(j) == 16;
            if (r != null && !drawn) kept.put(r);
        }
        if (a != null) o.put("results", kept);
        return o.toString();
    }

    // The rows Lampa adds to every section page (the owner's call, 2026-12-18; plugin/shows.js, ContentRows.call): the
    // ones from your own data, not TMDB; Section fills them from /mine (Continue browsing, What's new), after the filter below.
    static final String CONTINUE = "mine:continue", RELEASES = "mine:releases";

    static List<Cat> shared() {
        return List.of(new Cat("Continue browsing", CONTINUE, "", false, true), new Cat("Recent episode releases", RELEASES, "", false, true));
    }

    static boolean isShared(Cat c) {
        return c.path().equals(CONTINUE) || c.path().equals(RELEASES);
    }

    // What a section keeps of a shared row (plugin/shows.js, the `line` listener): Movies films, Series series; Anime
    // Japanese animation (Shikimori.isAnime), Cartoons animation that is not Japanese; Movies and Series drop animation
    // when `plain` is on. null facts (TMDB did not answer): kept where nothing needs them, else dropped.
    record Facts(boolean animation, boolean japanese) {}

    static boolean needsFacts(String kind, boolean plain) {
        return kind.equals("anime") || kind.equals("cartoons") || plain(kind, plain);
    }

    static boolean keeps(String kind, boolean plain, String type, Facts f) {
        switch (kind) {
            case "movie": if (!type.equals("movie")) return false; break;
            case "tv": if (!type.equals("tv")) return false; break;
            default: break;
        }
        if (kind.equals("anime")) return f != null && f.animation() && f.japanese();
        if (kind.equals("cartoons")) return f != null && f.animation() && !f.japanese();
        return f == null || !plain(kind, plain) || !f.animation();
    }

    // A TMDB details answer's facts: genre 16 and original_language ja.
    static Facts facts(String details) throws org.json.JSONException {
        org.json.JSONObject o = new org.json.JSONObject(details);
        org.json.JSONArray g = o.optJSONArray("genres");
        boolean drawn = false;
        for (int i = 0; g != null && i < g.length(); i++) drawn |= g.optJSONObject(i) != null && g.optJSONObject(i).optInt("id") == 16;
        return new Facts(drawn, "ja".equals(o.optString("original_language")));
    }

    // A card the worker or the device flagged anime is known to be both (Shikimori.flag: ja and genre 16).
    static Facts known(Home.Card c) {
        return Boolean.TRUE.equals(c.anime()) ? new Facts(true, true) : null;
    }

    // Home's rows that are one TMDB list (Workerless.HOME_ROWS) have a More; the others (Netflix, For you...) have none.
    static Cat home(String title) {
        return switch (title) {
            case "Today in trend" -> new Cat(title, "trending/all/day", "", false, true);
            case "Popular films" -> new Cat(title, "movie/popular", "", false, false);
            case "Popular series" -> new Cat(title, "discover/tv", "&sort_by=popularity.desc&without_genres=" + Kinds.enc(Kinds.get("tv").without()), true, false); // cartoons and anime have sections of their own
            case "Popular TV shows" -> new Cat(title, "discover/tv", "&sort_by=popularity.desc&with_genres=" + Kinds.shows(), true, false);
            case "Watch in cinemas" -> new Cat(title, "movie/upcoming", "", false, false);
            default -> null;
        };
    }

    // Whether a row of `results` TMDB results (before the ones with no poster are dropped) ends in a More tile.
    static boolean hasMore(int results) {
        return results >= PAGE;
    }
}
