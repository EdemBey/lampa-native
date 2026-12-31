package local.lampanative;

import java.time.LocalDate;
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

    // The rows of a section: Shelves' (data a plugin of the interface can replace, with the app's own as they were), asked for `today`.
    // Persons, Continue, upcoming-episodes and recommendation rows come from the viewer's own data and are not here.
    static List<Cat> rows(String kind, LocalDate today) {
        return Shelves.rows(kind, today);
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
    // Japanese animation (Shikimori.isAnime), Cartoons animation that is not Japanese, TV shows news, reality and talk; Movies and Series drop animation
    // when `plain` is on. null facts (TMDB did not answer): kept where nothing needs them, else dropped.
    record Facts(boolean animation, boolean japanese, boolean show) {}

    static boolean needsFacts(String kind, boolean plain) {
        return kind.equals("anime") || kind.equals("cartoons") || kind.equals("shows") || plain(kind, plain);
    }

    static boolean keeps(String kind, boolean plain, String type, Facts f) {
        switch (kind) {
            case "movie": if (!type.equals("movie")) return false; break;
            case "tv": if (!type.equals("tv")) return false; break;
            default: break;
        }
        if (kind.equals("anime")) return f != null && f.animation() && f.japanese();
        if (kind.equals("cartoons")) return f != null && f.animation() && !f.japanese();
        if (kind.equals("shows")) return f != null && type.equals("tv") && f.show();
        return f == null || !plain(kind, plain) || !f.animation();
    }

    // A TMDB details answer's facts: genre 16, original_language ja and the shows' genres.
    static Facts facts(String details) throws org.json.JSONException {
        org.json.JSONObject o = new org.json.JSONObject(details);
        org.json.JSONArray g = o.optJSONArray("genres");
        boolean drawn = false, show = false;
        for (int i = 0; g != null && i < g.length(); i++) {
            String id = g.optJSONObject(i) == null ? "" : g.optJSONObject(i).optString("id");
            drawn |= id.equals("16");
            show |= Kinds.in(Kinds.get("shows").with(), id);
        }
        return new Facts(drawn, "ja".equals(o.optString("original_language")), show);
    }

    // A card the worker or the device flagged anime is known to be both (Shikimori.flag: ja and genre 16).
    static Facts known(Home.Card c) {
        return Boolean.TRUE.equals(c.anime()) ? new Facts(true, true, false) : null;
    }

    // Home's rows that are one TMDB list (Shelves' "home") have a More; the others (Netflix, For you...) have none. null: not one
    // of them (a saved answer may have an old name).
    static Cat home(String title) {
        return home(title, LocalDate.now());
    }

    static Cat home(String title, LocalDate today) {
        return Shelves.home(title, today);
    }

    // Whether a row of `results` TMDB results (before the ones with no poster are dropped) ends in a More tile.
    static boolean hasMore(int results) {
        return results >= PAGE;
    }
}
