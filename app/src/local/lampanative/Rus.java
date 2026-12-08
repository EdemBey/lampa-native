package local.lampanative;

import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;

/**
 * The «Русское» menu of amikdn's rus.js (https://amikdn.github.io/rus.js, initPlugin: networksMap and collections,
 * lines 30-71): twelve TMDB discover lists, each opened as Lampa's category_full. No android.* here (RusTest).
 */
final class Rus {
    private Rus() {}

    // The menu's title and each list's: rus.js writes them in Russian (Lang's `// rus.js` rows); these are the English ones.
    static final String TITLE = "Russian picks";

    // rus.js networksMap: [title, TMDB network id], in the order of its collections.
    private static final String[][] NETWORKS = {{"Start", "2493"}, {"Premier", "2859"}, {"KION", "4085"}, {"IVI", "3923"},
        {"Okko", "3871"}, {"KinoPoisk", "3827"}, {"Wink", "5806"}, {"STS", "806"}, {"TNT", "1191"}};

    // `today` is the plugin's new Date().toISOString().substr(0, 10), taken once when the menu is built.
    static List<Categories.Cat> collections(String today) {
        List<Categories.Cat> out = new ArrayList<>();
        out.add(new Categories.Cat("Russian films", "discover/movie", "&sort_by=primary_release_date.desc&with_original_language=ru"
            + "&vote_average.gte=5&vote_average.lte=9.5&primary_release_date.lte=" + today, false, false));
        out.add(new Categories.Cat("Russian series", "discover/tv", "&sort_by=first_air_date.desc&with_original_language=ru"
            + "&air_date.lte=" + today, true, false));
        out.add(new Categories.Cat("Russian cartoons", "discover/movie", "&sort_by=primary_release_date.desc&vote_average.gte=5"
            + "&vote_average.lte=9.5&with_genres=16&with_original_language=ru&primary_release_date.lte=" + today, false, false));
        for (String[] n : NETWORKS) {
            out.add(new Categories.Cat(n[0], "discover/tv", "&with_networks=" + n[1] + "&sort_by=first_air_date.desc&air_date.lte="
                + today, true, false));
        }
        return out;
    }

    static List<Categories.Cat> collections() {
        return collections(LocalDate.now(java.time.ZoneOffset.UTC).toString()); // toISOString() is UTC
    }
}
