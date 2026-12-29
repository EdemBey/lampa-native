package local.lampanative;

import java.time.LocalDate;
import java.util.List;

/**
 * The «Русское» menu of amikdn's rus.js (https://amikdn.github.io/rus.js, initPlugin: networksMap and collections,
 * lines 30-71): twelve TMDB discover lists, each opened as Lampa's category_full. Its rows are Shelves' "rus". No android.* here (RusTest).
 */
final class Rus {
    private Rus() {}

    // The menu's title and each list's: rus.js writes them in Russian (Lang's `// rus.js` rows); these are the English ones.
    static final String TITLE = "Russian picks";

    // `today` is the plugin's new Date().toISOString().substr(0, 10), taken once when the menu is built.
    static List<Categories.Cat> collections(String today) {
        return Shelves.rows("rus", LocalDate.parse(today));
    }

    static List<Categories.Cat> collections() {
        return collections(LocalDate.now(java.time.ZoneOffset.UTC).toString()); // toISOString() is UTC
    }
}
