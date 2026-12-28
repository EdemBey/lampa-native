package local.lampanative;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;

/** The scores of plugins beside the app's own: whose labels are whose, in what order, how many fit a line. No android.* here (RatingsTest). */
final class Ratings {
    private Ratings() {}

    static final int CARD = 6, BILLBOARD = 5; // scores in a film's line and on the billboard, TMDB's among them
    private static final Set<String> OURS = Set.of("TMDB", "KP", "КП", "IMDB", "SHIKI");

    // A label the app has: a plugin can't put its own score under it (plan-interface.md §4).
    static boolean ours(String label) {
        return OURS.contains(label.toUpperCase(Locale.ROOT));
    }

    // Each plugin's scores, plugins in the order given (by id), joined; a label already there stays as the first one had it.
    static List<Film.Score> combine(List<List<Film.Score>> answers) {
        List<Film.Score> out = new ArrayList<>();
        Set<String> had = new HashSet<>();
        for (List<Film.Score> one : answers) {
            for (Film.Score s : one) if (!ours(s.label()) && had.add(s.label().toUpperCase(Locale.ROOT))) out.add(s);
        }
        return out;
    }

    // The first `max`: the plugins' scores come last, so they are what goes.
    static List<Film.Score> cap(List<Film.Score> all, int max) {
        return all.size() <= max ? all : new ArrayList<>(all.subList(0, max));
    }
}
