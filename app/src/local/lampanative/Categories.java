package local.lampanative;

import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;

/**
 * The rows of a section page (Movies, Series, Cartoons, Anime) and what each one's More tile opens: Lampa's TMDB
 * category() (src/utils/api/tmdb.js 199-305). No android.* here, so it is tested on the Mac (CategoriesTest).
 */
final class Categories {
    private Categories() {}

    // The reference's line holds 20 results; more than that it adds a More card (items/line.js 100, 221).
    static final int PAGE = 20;

    // A row: its title, the TMDB path and extra query (no page, no key), films or series, films and series mixed.
    record Cat(String title, String path, String query, boolean tv, boolean mixed) {
        // One page of the list, as the row and its More grid ask for it (the key is added where it is read).
        String url(int page) {
            return Workerless.API + path + "?language=" + Workerless.LANG + query + "&page=" + page;
        }
    }

    // The sections of the side menu that are category pages: kind → what it is.
    static boolean isKind(String kind) {
        return kind.equals("movie") || kind.equals("tv") || kind.equals("cartoons") || kind.equals("anime");
    }

    static String title(String kind) {
        return switch (kind) {
            case "movie" -> "Movies";
            case "tv" -> "Series";
            case "cartoons" -> "Cartoons";
            default -> "Anime";
        };
    }

    // The rows in the reference's order: [Watching now (films)], Popular, New, [This week (series)], then, only for the
    // whole of films or series (no params.genres), a row per genre (l.270-295). Its persons, Continue, upcoming-episodes
    // and recommendation rows come from the viewer's own data and are not here. Cartoons and Anime are the same call
    // with params.genres = 16 (Animation): every row filtered by it, and no genre rows.
    static List<Cat> rows(String kind, int year) {
        boolean tv = kind.equals("tv") || kind.equals("anime");
        String type = tv ? "tv" : "movie";
        String genre = kind.equals("movie") || kind.equals("tv") ? "" : "&with_genres=16"
            + (kind.equals("anime") ? "&with_origin_country=JP" : "");
        List<Cat> out = new ArrayList<>();
        if (!tv) out.add(new Cat("Watching now", "movie/now_playing", genre, false, false));
        out.add(new Cat("Popular", type + "/popular", genre, tv, false));
        // l.254-262: a quality list of this year, newest first
        out.add(new Cat("New", "discover/" + type, "&sort_by=release_date.desc&year=" + year + "&first_air_date_year=" + year
            + "&vote_average.gte=7" + genre, tv, false));
        if (tv) out.add(new Cat("This week", "tv/airing_today", genre, true, false));
        if (genre.isEmpty()) {
            for (String[] g : tv ? MenuLists.GENRES_TV : MenuLists.GENRES_MOVIE) {
                out.add(new Cat(g[1], "discover/" + type, "&with_genres=" + g[0], tv, false));
            }
        }
        return out;
    }

    static List<Cat> rows(String kind) {
        return rows(kind, LocalDate.now().getYear());
    }

    // Home's rows that are one TMDB list (Workerless.HOME_ROWS) have a More; the worker's own (Netflix, For you...) have none.
    static Cat home(String title) {
        return switch (title) {
            case "Today in trend" -> new Cat(title, "trending/all/day", "", false, true);
            case "Popular films" -> new Cat(title, "movie/popular", "", false, false);
            case "Popular TV shows" -> new Cat(title, "tv/popular", "", true, false);
            case "Watch in cinemas" -> new Cat(title, "movie/upcoming", "", false, false);
            default -> null;
        };
    }

    // Whether a row of `results` TMDB results (before the ones with no poster are dropped) ends in a More tile.
    static boolean hasMore(int results) {
        return results >= PAGE;
    }
}
